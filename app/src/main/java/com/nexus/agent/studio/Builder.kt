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

data class Problem(val file: String, val line: Int, val message: String, val warning: Boolean = false)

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
        listOf("nx-toolchain.sh", "nx-build.sh", "nx-apk.sh", "apt-repair.sh").forEach { name ->
            Graph.app.assets.open("linux/$name").use { input -> File(dir, name).outputStream().use { input.copyTo(it) } }
        }
        return "/opt/nexus-src"
    }

    fun quote(s: String) = "'" + s.replace("'", "'\\''") + "'"

    private val progress = Regex("##PROGRESS (\\d{1,3})\\|(.*)")

    /** Pasang beberapa komponen sekaligus; Linux dasar dipasang otomatis bila belum ada. */
    fun installToolchain(ids: List<String>): Boolean {
        val wanted = ids.distinct()
        if (wanted.isEmpty()) return false
        return LinuxManager.runTask("Memasang toolchain: ${wanted.joinToString()}") { sink ->
            if (!LinuxEnv.isInstalled() && !LinuxEnv.installBase(sink)) return@runTask false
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
                    sink.line("GAGAL: komponen $id berhenti (kode $rc). Periksa internet & ruang penyimpanan, lalu ulangi.")
                    return@runTask false
                }
            }
            true
        }
    }

    // ------------------------------------------------------------------ build

    private val kotlinError = Regex("^([ew]): (?:file://)?(/[^:]+):(\\d+)(?::\\d+)?:? (.*)")
    private val javacError = Regex("^(/[^:]+\\.(?:java|kt|xml|cpp|c|h|hpp|kts|gradle)):(\\d+)(?::\\d+)?: ?(error|warning|fatal error)?:? ?(.*)")
    private val aaptError = Regex("^ERROR:\\s*(/[^:]+):(\\d+)(?::\\d+)?:? (.*)")

    fun parseProblems(lines: List<String>): List<Problem> {
        val out = LinkedHashSet<Problem>()
        for (raw in lines) {
            val l = raw.trim()
            kotlinError.find(l)?.let {
                val (kind, file, line, msg) = it.destructured
                out += Problem(file.replace("%20", " "), line.toInt(), msg, kind == "w")
            } ?: aaptError.find(l)?.let {
                val (file, line, msg) = it.destructured
                out += Problem(file, line.toInt(), msg)
            } ?: javacError.find(l)?.let {
                val (file, line, kind, msg) = it.destructured
                out += Problem(file, line.toInt(), msg, kind == "warning")
            }
        }
        return out.sortedBy { it.warning }.take(100)
    }

    fun canRun(): Boolean = LinuxEnv.isInstalled()

    /**
     * Build proyek secara sinkron (dipanggil dari thread IO). [onLine] menerima tiap baris log.
     * Dipakai oleh UI (lewat [start]) dan oleh tool agen.
     */
    fun run(project: File, action: String, jdk: Int, timeoutSec: Long, onLine: (String) -> Unit): BuildResult {
        val startedAt = System.currentTimeMillis()
        val lines = ArrayDeque<String>()
        val apks = mutableListOf<String>()
        val path = LinuxEnv.canonical(project.absolutePath)
        val dir = installScripts()
        val rc = LinuxEnv.exec(
            "bash $dir/nx-build.sh ${quote(path)} ${quote(action)} $jdk",
            cwd = path,
            binds = LinuxEnv.bindsFor(path),
            timeoutSec = timeoutSec,
        ) { raw ->
            val line = raw.take(1000)
            if (line.startsWith("##APK ")) apks += line.removePrefix("##APK ").trim()
            synchronized(lines) {
                lines.addLast(line)
                if (lines.size > 1500) lines.removeFirst()
            }
            onLine(line)
        }
        val all = synchronized(lines) { lines.toList() }
        val result = BuildResult(
            project = project.absolutePath,
            action = action,
            success = rc == 0,
            apks = apks,
            problems = parseProblems(all),
            tail = all.takeLast(120).joinToString("\n").takeLast(9000),
            seconds = (System.currentTimeMillis() - startedAt) / 1000,
        )
        last.value = result
        return result
    }

    fun start(project: File, action: String, jdk: Int): Boolean {
        if (LinuxManager.busy.value != null) return false
        last.value = null
        return LinuxManager.runTask("Build ${project.name} ($action)") { sink: Sink ->
            if (!LinuxEnv.isInstalled()) {
                sink.line("GAGAL: Linux belum terpasang. Buka Studio → Toolchain.")
                return@runTask false
            }
            val r = run(project, action, jdk, 0) { sink.line(it) }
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
