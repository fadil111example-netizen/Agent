package com.nexus.agent.studio

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.nexus.agent.Graph
import com.nexus.agent.linux.LinuxEnv
import com.nexus.agent.linux.LinuxManager
import com.nexus.agent.linux.Sink
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

data class BuildResult(
    val project: String,
    val action: String,
    val success: Boolean,
    val apks: List<String>,
    val problems: List<Problem>,
    val tail: String,
    val seconds: Long,
)

/** Menjalankan build & pemasangan toolchain di Linux lokal. Log tampil lewat [LinuxManager.log]. */
object Builder {
    val last = MutableStateFlow<BuildResult?>(null)

    /** Salin skrip nx-*.sh dari aset ke rootfs; kembalikan folder versi Linux-nya. */
    fun installScripts(): String {
        val dir = File(LinuxEnv.root, "opt/nexus-src").apply { mkdirs() }
        synchronized(this) {
            listOf("nx-toolchain.sh", "nx-build.sh", "nx-apk.sh", "apt-repair.sh", "nx-sync.gradle", "nx-events.gradle").forEach { name ->
                val bytes = Graph.app.assets.open("linux/$name").use { it.readBytes() }
                val target = File(dir, name)
                // Jangan menimpa skrip yang mungkin sedang dijalankan bila isinya sama.
                if (!target.isFile || !target.readBytes().contentEquals(bytes)) target.writeBytes(bytes)
            }
        }
        return "/opt/nexus-src"
    }

    fun quote(s: String) = "'" + s.replace("'", "'\\''") + "'"

    private val progress = Regex("##PROGRESS (\\d{1,3})\\|(.*)")

    /** Pasang beberapa komponen sekaligus; Linux dasar dipasang otomatis bila belum ada. */
    fun installToolchain(ids: List<String>): Boolean {
        val wanted = ids.distinct()
        if (wanted.isEmpty()) return false
        return LinuxManager.runTask("Memasang toolchain: ${wanted.joinToString()}") { installBlock(wanted, it) }
    }

    /** Versi antrean untuk UI: menunggu giliran, tidak ditolak. */
    fun queueToolchain(ids: List<String>) {
        val wanted = ids.distinct()
        if (wanted.isEmpty()) return
        TaskQueue.enqueue("Memasang toolchain: ${wanted.joinToString()}") { installBlock(wanted, it) }
    }

    private fun installBlock(wanted: List<String>, sink: Sink): Boolean {
        val free = Graph.app.filesDir.usableSpace / (1024 * 1024)
        val need = wanted.filterNot { Toolchain.installed(it) }.sumOf { Toolchain.sizeMb(it) } + if (LinuxEnv.isInstalled()) 0 else 600
        if (need > 0 && free < need + 300) {
            sink.line("GAGAL: ruang kosong ${free} MB, dibutuhkan sekitar ${need + 300} MB. Kosongkan penyimpanan lalu ulangi.")
            return false
        }
        if (!LinuxEnv.isInstalled() && !LinuxEnv.installBase(sink)) return false
        val dir = installScripts()
        sink.line("▶ Menyiapkan apt")
        LinuxEnv.exec("bash $dir/apt-repair.sh") { sink.line(it.take(300)) }
        wanted.forEachIndexed { index, id ->
            val from = index * 100 / wanted.size
            val span = 100 / wanted.size
            sink.line("▶ Komponen ${index + 1}/${wanted.size}: $id")
            val rc = LinuxEnv.exec("bash $dir/nx-toolchain.sh ${quote(id)}") { raw ->
                val m = progress.matchEntire(raw.trim())
                if (m != null) {
                    sink.pct(from + m.groupValues[1].toInt() * span / 100)
                    sink.line("▶ " + m.groupValues[2])
                } else {
                    sink.line(raw.take(300))
                }
            }
            if (rc != 0) {
                sink.line("GAGAL: komponen $id berhenti (kode $rc). Periksa internet & ruang penyimpanan, lalu ulangi (unduhan dilanjutkan).")
                return false
            }
        }
        return true
    }

    // ------------------------------------------------------------------ build

    fun parseProblems(lines: List<String>, projectDir: String? = null): List<Problem> = ProblemParser.parse(lines, projectDir)

    /** Satu build pada satu waktu, baik dari UI maupun dari tool agen. */
    private val buildLock = java.util.concurrent.locks.ReentrantLock()

    private val taskName = Regex("[A-Za-z0-9_:\\-]{1,120}")

    /** Kunci yang sama dipakai build dan sync: hanya satu proses Gradle pada satu waktu. */
    fun <T> locked(block: () -> T): T {
        buildLock.lockInterruptibly()
        try {
            return block()
        } finally {
            buildLock.unlock()
        }
    }

    private val variantAction = Regex("variant:[A-Za-z0-9_./\\-]{0,120}\\|[A-Za-z0-9_/]{1,120}\\|:[A-Za-z0-9_:\\-]{1,120}")

    fun validAction(action: String): Boolean = action in setOf("debug", "release", "run", "clean") ||
        (variantAction.matches(action) && ".." !in action) ||
        (action.startsWith("task:") && taskName.matches(action.removePrefix("task:")) && !action.removePrefix("task:").startsWith("-"))

    fun canRun(): Boolean = LinuxEnv.isInstalled()

    /**
     * Build proyek secara sinkron (dipanggil dari thread IO). [onLine] menerima tiap baris log.
     * Dipakai oleh UI (lewat [start]) dan oleh tool agen.
     */
    fun run(project: File, action: String, jdk: Int, timeoutSec: Long, onLine: (String) -> Unit): BuildResult {
        require(validAction(action)) { "Aksi/tugas build tidak sah: $action" }
        buildLock.lockInterruptibly()
        try {
            val startedAt = System.currentTimeMillis()
            val lines = ArrayDeque<String>()
            val apks = mutableListOf<String>()
            val path = LinuxEnv.canonical(project.absolutePath)
            val dir = installScripts()
            BuildTracker.project.value = project.absolutePath
            BuildTracker.tasks.value = emptyList()
            val rc = LinuxEnv.exec(
                "bash $dir/nx-build.sh ${quote(path)} ${quote(action)} $jdk",
                cwd = path,
                binds = LinuxEnv.bindsFor(path),
                timeoutSec = timeoutSec,
            ) { raw ->
                val line = raw.take(1000)
                if (BuildTreeParser.isMarker(line)) {
                    BuildTracker.tasks.value = BuildTreeParser.apply(BuildTracker.tasks.value, line)
                    return@exec
                }
                if (line.startsWith("##APK ")) apks += line.removePrefix("##APK ").trim()
                synchronized(lines) {
                    lines.addLast(line)
                    if (lines.size > 1500) lines.removeFirst()
                }
                onLine(line)
            }
            BuildTracker.tasks.value = BuildTreeParser.finish(BuildTracker.tasks.value)
            val all = synchronized(lines) { lines.toList() }
            val result = BuildResult(
                project = project.absolutePath,
                action = action,
                success = rc == 0,
                apks = apks,
                problems = parseProblems(all, path),
                tail = all.takeLast(120).joinToString("\n").takeLast(9000),
                seconds = (System.currentTimeMillis() - startedAt) / 1000,
            )
            last.value = result
            StudioStore.addHistory(
                BuildRecord(result.project, action, result.success, result.seconds, result.problems.count { !it.warning }, startedAt),
            )
            return result
        } finally {
            buildLock.unlock()
        }
    }

    /** Masukkan build ke antrean; [onDone] dipanggil dengan hasilnya (null bila dibatalkan). */
    fun start(project: File, action: String, jdk: Int, onDone: ((BuildResult?) -> Unit)? = null): Long {
        var result: BuildResult? = null
        last.value = null
        return TaskQueue.enqueue(
            "Build ${project.name} (${action.substringAfterLast('|')})",
            onDone = {
                result?.let { BuildNotifier.show(project.name, it) }
                onDone?.invoke(result)
            },
        ) { sink: Sink ->
            if (!LinuxEnv.isInstalled()) {
                sink.line("GAGAL: Linux belum terpasang. Buka Studio → Toolchain.")
                return@enqueue false
            }
            val r = run(project, action, jdk, 0) { sink.line(it) }
            result = r
            sink.line("Durasi: ${r.seconds} detik")
            r.success
        }
    }

    // ------------------------------------------------------------------ pasang APK

    /** Buka penginstal sistem. Mengembalikan pesan bila pengguna perlu melakukan sesuatu dulu. */
    fun installApk(apk: File): String? {
        val ctx = Graph.app
        if (!apk.isFile) return "APK tidak ditemukan"
        return runCatching {
            if (Build.VERSION.SDK_INT >= 26 && !ctx.packageManager.canRequestPackageInstalls()) {
                ctx.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
                return "Aktifkan \"Izinkan dari sumber ini\", lalu ketuk Pasang lagi"
            }
            val copy = File(ctx.cacheDir, "apk/${apk.name}").apply { parentFile?.mkdirs() }
            apk.copyTo(copy, overwrite = true)
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", copy)
            ctx.startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            null
        }.getOrElse { "Tidak bisa membuka penginstal: ${it.message}" }
    }
}
