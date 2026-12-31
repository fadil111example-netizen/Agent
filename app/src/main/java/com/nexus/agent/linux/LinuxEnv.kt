package com.nexus.agent.linux

import android.system.Os
import com.nexus.agent.Graph
import com.nexus.agent.net.Http
import okhttp3.Request
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.nio.file.Files
import java.nio.file.Paths
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Penerima progres: persen (0-100) dan baris log. */
class Sink(val pct: (Int) -> Unit = {}, val line: (String) -> Unit = {})

/**
 * Linux lokal di dalam aplikasi: Ubuntu base rootfs + proot (libproot.so di nativeLibraryDir).
 * Ubuntu hanyalah JEMBATAN untuk memasang & menjalankan alat; kerja nyata ada di folder sesi (di-bind).
 */
object LinuxEnv {
    private val ctx get() = Graph.app
    val base: File get() = File(ctx.filesDir, "linux").also { it.mkdirs() }
    val root: File get() = File(base, "rootfs")
    private val tmpDir: File get() = File(ctx.cacheDir, "proot-tmp").also { it.mkdirs() }
    private val nativeDir: String get() = ctx.applicationInfo.nativeLibraryDir
    private val prootBin get() = File(nativeDir, "libproot.so")
    private val loaderBin get() = File(nativeDir, "libproot_loader.so")
    private val marker get() = File(base, ".installed")

    fun prootReady() = prootBin.exists() && loaderBin.exists()

    fun isInstalled() = marker.exists() && File(root, "usr/bin/bash").exists()

    // ------------------------------------------------------------------ path & bind

    /** Samakan /sdcard, /storage/self/primary → /storage/emulated/0. */
    fun canonical(p: String): String {
        val s = p.trim().trimEnd('/')
        for (pre in listOf("/storage/self/primary", "/sdcard", "/storage/emulated/0")) {
            if (s == pre || s.startsWith("$pre/")) return "/storage/emulated/0" + s.removePrefix(pre)
        }
        return s
    }

    /** Spesifikasi `-b` untuk satu path (folder atau berkas): path asli + alias /sdcard. Seluruh penyimpanan TIDAK pernah di-bind. */
    fun bindsFor(path: String): List<String> {
        val c = canonical(path)
        if (c.isBlank()) return emptyList()
        val internal = c.startsWith(ctx.filesDir.path)
        if (internal) return listOf(c)
        val rel = c.removePrefix("/storage/emulated/0")
        if (!c.startsWith("/storage/emulated/0/") || rel.isBlank()) return emptyList()
        return listOf(c, "$c:/sdcard$rel", "$c:/storage/self/primary$rel")
    }

    // ------------------------------------------------------------------ eksekusi

    private fun ensureFakes(): List<String> {
        val d = File(root, "proc/.nx-fake").also { it.mkdirs() }
        val specs = mutableListOf<String>()
        fun need(name: String, content: String) {
            val readable = runCatching { File("/proc/$name").readText(); true }.getOrDefault(false)
            if (!readable) {
                val f = File(d, name)
                if (!f.exists()) f.writeText(content)
                specs += "${f.path}:/proc/$name"
            }
        }
        need("loadavg", "0.12 0.07 0.02 2/165 765\n")
        need("uptime", "5400.00 5000.00\n")
        need("version", "Linux version 6.2.1-nexus (proot) #1 SMP PREEMPT\n")
        need("vmstat", "nr_free_pages 1\n")
        need("stat", "cpu  1957 0 2877 93280 262 342 254 87 0 0\ncpu0 31 0 226 12027 82 10 4 9 0 0\nintr 0\nctxt 0\nbtime 1700000000\nprocesses 1\nprocs_running 1\nprocs_blocked 0\n")
        return specs
    }

    /** JDK terbaru yang ada di rootfs (path versi Linux-nya), atau null bila belum ada. */
    private fun javaHome(): String? = listOf("usr/lib/jvm", "opt/tools").flatMap { base ->
        File(root, base).listFiles().orEmpty().mapNotNull { d ->
            val version = Regex("(?:java-|jdk-)(\\d+)(?:-openjdk.*)?").matchEntire(d.name)?.groupValues?.get(1)?.toIntOrNull()
            if (version != null && File(d, "bin/javac").exists()) version to "/$base/${d.name}" else null
        }
    }.maxByOrNull { it.first }?.second

    /** Ghidra tetap bawaan; tanpa ini REA menganggap "ambiguous" bila dua decompiler aktif. */
    private fun kunaEnv(): List<String> =
        if (File(root, "opt/kuna/kuna").exists()) listOf("REA_KUNA_COMMAND=/opt/kuna/kuna", "REA_ANALYSIS_PROVIDER=ghidra")
        else emptyList()

    private val guestPath: String
        get() = listOfNotNull(
            javaHome()?.let { "$it/bin" },
            "/root/.local/bin", "/usr/local/sbin", "/usr/local/bin", "/usr/sbin", "/usr/bin", "/sbin", "/bin",
            "/opt/tools/ghidra/support",
        ).joinToString(":")

    /** Variabel untuk shell login (/etc/profile menimpa PATH) dan nama grup Android agar `groups` tidak protes. */
    fun prepareRuntime() {
        if (!isInstalled()) return
        runCatching { writeChromiumLauncher() }
        runCatching {
            val java = javaHome()?.let { "export JAVA_HOME=$it\n" }.orEmpty()
            File(root, "etc/profile.d").mkdirs()
            File(root, "etc/profile.d/nexus.sh").writeText(
                java + kunaEnv().joinToString("") { "export $it\n" } + "export GHIDRA_INSTALL_DIR=/opt/tools/ghidra\nexport PLAYWRIGHT_BROWSERS_PATH=/opt/playwright\n" +
                    "export PATH=$guestPath\n[ -s /root/.nvm/nvm.sh ] && . /root/.nvm/nvm.sh >/dev/null 2>&1\ntrue\n",
            )
            val group = File(root, "etc/group")
            val known = group.readLines().mapNotNull { it.split(':').getOrNull(2) }.toSet()
            val mine = File("/proc/self/status").readLines().firstOrNull { it.startsWith("Groups:") }
                ?.removePrefix("Groups:")?.trim()?.split(Regex("\\s+")).orEmpty()
            val missing = mine.filter { it.toLongOrNull() != null && it !in known }
            if (missing.isNotEmpty()) group.appendText(missing.joinToString("") { "android_$it:x:$it:\n" })
        }
    }

    /** Chromium di proot hanya bisa jalan tanpa sandbox. Peluncur ditulis ulang agar argumennya selalu benar. */
    private fun writeChromiumLauncher() {
        val chrome = File(root, "opt/playwright").walkTopDown().maxDepth(3).firstOrNull {
            it.name == "chrome" && it.isFile && it.parentFile?.name?.startsWith("chrome-linux") == true
        } ?: return
        val guest = "/" + chrome.relativeTo(root).path
        val script = "#!/bin/sh\nexec \"" + guest + "\" --no-sandbox --disable-setuid-sandbox --disable-dev-shm-usage " +
            "--disable-gpu --no-zygote --headless=new \"\$@\"\n"
        listOf("chromium", "chromium-browser", "google-chrome").forEach { name ->
            val launcher = File(root, "usr/local/bin/" + name)
            if (!launcher.exists() || launcher.readText() != script) {
                launcher.writeText(script)
                launcher.setExecutable(true, false)
            }
        }
    }

    fun prootArgs(binds: List<String>, cwd: String, inner: List<String>): List<String> {
        val a = mutableListOf(prootBin.path, "--kill-on-exit", "--link2symlink", "-0", "-r", root.path)
        val fixed = listOf(
            "/dev", "/dev/urandom:/dev/random", "/proc", "/proc/self/fd:/dev/fd",
            "/sys", "${File(root, "tmp").path}:/dev/shm",
        )
        (fixed + ensureFakes() + binds).forEach { a += "-b"; a += it }
        a += listOf(
            "-w", cwd, "/usr/bin/env", "-i", "HOME=/root", "USER=root", "LOGNAME=root", "SHELL=/bin/bash",
            "LANG=C.UTF-8", "TERM=xterm-256color", "TMPDIR=/tmp", "DEBIAN_FRONTEND=noninteractive", "NEXUS_IN_LINUX=1",
            "PATH=$guestPath",
            "GHIDRA_INSTALL_DIR=/opt/tools/ghidra", "PLAYWRIGHT_BROWSERS_PATH=/opt/playwright", "CHROME_PATH=/usr/local/bin/chromium",
        )
        javaHome()?.let { a += "JAVA_HOME=$it" }
        a += kunaEnv()
        a += inner
        return a
    }

    private fun builder(args: List<String>): ProcessBuilder {
        val pb = ProcessBuilder(args)
        pb.environment().apply {
            remove("LD_PRELOAD")
            put("PROOT_TMP_DIR", tmpDir.path)
            put("PROOT_LOADER", loaderBin.path)
        }
        pb.redirectErrorStream(true)
        return pb
    }

    /** Jalankan perintah bash di Linux; keluaran per baris ke [onLine]. timeoutSec 0 = tanpa batas. */
    fun exec(
        command: String,
        cwd: String = "/root",
        binds: List<String> = emptyList(),
        timeoutSec: Long = 0,
        onLine: (String) -> Unit,
    ): Int {
        // Penanda unik yang diwarisi semua proses anak, supaya Stop/timeout bisa mematikan seluruhnya.
        prepareRuntime()
        val job = "NEXUS_JOB=" + UUID.randomUUID()
        val p = builder(prootArgs(binds, cwd, listOf(job, "/bin/bash", "-c", command))).start()
        try {
            val reader = Thread { runCatching { p.inputStream.bufferedReader().forEachLine(onLine) } }.also { it.start() }
            val done = if (timeoutSec > 0) p.waitFor(timeoutSec, TimeUnit.SECONDS) else { p.waitFor(); true }
            if (!done) {
                killJob(job, p)
                reader.join(2000)
                onLine("[waktu habis setelah ${timeoutSec} detik]")
                return 124
            }
            reader.join(3000)
            return p.exitValue()
        } catch (e: InterruptedException) {
            // Tombol Stop: runInterruptible meng-interrupt thread ini.
            killJob(job, p)
            throw e
        }
    }

    private fun killJob(job: String, proot: Process) {
        File("/proc").listFiles()?.forEach { dir ->
            val pid = dir.name.toIntOrNull() ?: return@forEach
            val env = runCatching { File(dir, "environ").readText() }.getOrNull() ?: return@forEach
            if (env.split('\u0000').contains(job)) runCatching { android.os.Process.killProcess(pid) }
        }
        proot.destroyForcibly()
    }

    /** Environment sisi Android untuk menjalankan proot (dipakai juga oleh Terminal). */
    fun hostEnv(): Array<String> {
        val env = HashMap(System.getenv())
        env.remove("LD_PRELOAD")
        env["PROOT_TMP_DIR"] = tmpDir.path
        env["PROOT_LOADER"] = loaderBin.path
        return env.map { "${it.key}=${it.value}" }.toTypedArray()
    }

    /** Proses panjang (server bridge): keluaran ke berkas log. */
    fun spawn(command: String, cwd: String, binds: List<String>, logFile: File): Process {
        val pb = builder(prootArgs(binds, cwd, listOf("/bin/bash", "-c", command)))
        pb.redirectOutput(ProcessBuilder.Redirect.appendTo(logFile))
        return pb.start()
    }

    // ------------------------------------------------------------------ pemasangan Ubuntu

    private fun httpText(url: String): String? = runCatching {
        Http.client.newCall(Request.Builder().url(url).build()).execute().use { if (it.isSuccessful) it.body?.string() else null }
    }.getOrNull()

    private fun verKey(v: String): Int {
        val p = v.split('.').mapNotNull { it.toIntOrNull() }
        return (p.getOrElse(0) { 0 }) * 10000 + (p.getOrElse(1) { 0 }) * 100 + p.getOrElse(2) { 0 }
    }

    /** Rootfs Ubuntu 24.04 LTS arm64 (point release terbaru) + berkas SHA256SUMS-nya. */
    private fun latestUbuntu(): Triple<String, String, String>? {
        val idx = httpText("https://cdimage.ubuntu.com/ubuntu-base/releases/") ?: return null
        val vers = Regex("href=\"(\\d{2}\\.04(?:\\.\\d+)?)/\"").findAll(idx).map { it.groupValues[1] }
            .filter { it == "24.04" || it.startsWith("24.04.") }.toList()
        val ver = vers.maxByOrNull { verKey(it) } ?: "24.04"
        val rel = "https://cdimage.ubuntu.com/ubuntu-base/releases/$ver/release"
        val listing = httpText("$rel/") ?: return null
        val file = Regex("ubuntu-base-[0-9.]+-base-arm64\\.tar\\.gz").findAll(listing).map { it.value }.distinct()
            .maxByOrNull { verKey(it.removePrefix("ubuntu-base-").substringBefore("-base")) } ?: return null
        return Triple("$rel/$file", "$rel/SHA256SUMS", file)
    }

    private fun download(url: String, out: File, pct: (Int) -> Unit): Boolean = runCatching {
        Http.client.newCall(Request.Builder().url(url).build()).execute().use { r ->
            val body = r.body
            if (!r.isSuccessful || body == null) return@use false
            val total = body.contentLength()
            var got = 0L
            var last = -1
            body.byteStream().use { i ->
                out.outputStream().use { o ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = i.read(buf)
                        if (n < 0) break
                        o.write(buf, 0, n)
                        got += n
                        if (total > 0) {
                            val p = (got * 100 / total).toInt()
                            if (p != last) { last = p; pct(p) }
                        }
                    }
                }
            }
            true
        }
    }.getOrDefault(false)

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { i -> val b = ByteArray(64 * 1024); while (true) { val n = i.read(b); if (n < 0) break; md.update(b, 0, n) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun extractTarGz(tgz: File, dest: File, onLine: (String) -> Unit) {
        dest.mkdirs()
        val destPath = dest.toPath().toAbsolutePath().normalize()
        var n = 0
        TarArchiveInputStream(GzipCompressorInputStream(BufferedInputStream(tgz.inputStream()))).use { tin ->
            while (true) {
                val e = tin.nextTarEntry ?: break
                val name = e.name.removePrefix("./").trimEnd('/')
                if (name.isEmpty() || name.startsWith("dev/")) continue
                val outPath = destPath.resolve(name).normalize()
                if (!outPath.startsWith(destPath)) continue
                val out = outPath.toFile()
                when {
                    e.isDirectory -> out.mkdirs()
                    e.isSymbolicLink -> {
                        out.parentFile?.mkdirs()
                        Files.deleteIfExists(outPath)
                        Files.createSymbolicLink(outPath, Paths.get(e.linkName))
                    }
                    e.isLink -> {
                        val t = destPath.resolve(e.linkName.removePrefix("./")).normalize().toFile()
                        out.parentFile?.mkdirs()
                        if (t.exists()) t.copyTo(out, true)
                    }
                    e.isFile -> {
                        out.parentFile?.mkdirs()
                        out.outputStream().use { tin.copyTo(it) }
                    }
                    else -> continue
                }
                if (!e.isSymbolicLink && out.exists()) {
                    val extra = if (e.isDirectory) 0x1C0 else 0x180
                    runCatching { Os.chmod(out.path, (e.mode and 0xFFF) or extra) }
                }
                if (++n % 3000 == 0) onLine("  … $n berkas diekstrak")
            }
        }
    }

    fun installBase(sink: Sink): Boolean {
        if (!prootReady()) {
            sink.line("GAGAL: proot tidak ada di APK (tugas build fetchProot belum berhasil mengunduhnya).")
            return false
        }
        sink.pct(2); sink.line("▶ Mencari rilis Ubuntu 24.04 LTS")
        val (url, sumsUrl, fileName) = latestUbuntu() ?: run {
            sink.line("GAGAL: tidak bisa menemukan rootfs Ubuntu (cek internet)."); return false
        }
        val tgz = File(ctx.cacheDir, fileName)
        sink.line("▶ Mengunduh $fileName")
        var shown = -10
        if (!download(url, tgz) { p -> sink.pct(3 + p * 25 / 100); if (p - shown >= 10) { shown = p; sink.line("  unduhan $p%") } }) {
            sink.line("GAGAL: unduhan rootfs gagal."); return false
        }
        sink.pct(29); sink.line("▶ Memverifikasi SHA-256")
        val sums = httpText(sumsUrl).orEmpty()
        val want = Regex("([0-9a-f]{64})\\s+\\*?${Regex.escape(fileName)}").find(sums)?.groupValues?.get(1)
        if (want == null) {
            sink.line("PERINGATAN: checksum tidak ditemukan, melanjutkan tanpa verifikasi.")
        } else if (!sha256(tgz).equals(want, true)) {
            tgz.delete(); sink.line("GAGAL: SHA-256 tidak cocok. Coba lagi."); return false
        }
        sink.pct(32); sink.line("▶ Mengekstrak rootfs (beberapa menit)")
        removeRootfs()
        extractTarGz(tgz, root, sink.line)
        tgz.delete()
        sink.pct(60); sink.line("▶ Mengatur Linux (DNS, apt, hosts)")
        File(root, "etc/resolv.conf").writeText("nameserver 8.8.8.8\nnameserver 1.1.1.1\n")
        File(root, "etc/hosts").writeText("127.0.0.1 localhost\n::1 localhost\n")
        File(root, "etc/apt/apt.conf.d").mkdirs()
        File(root, "etc/apt/apt.conf.d/99nexus").writeText(
            "APT::Sandbox::User \"root\";\nAcquire::Retries \"3\";\nDpkg::Options { \"--force-unsafe-io\"; };\n",
        )
        File(root, "usr/sbin").mkdirs()
        File(root, "usr/sbin/policy-rc.d").also { it.writeText("#!/bin/sh\nexit 101\n"); it.setExecutable(true, false) }
        File(root, "tmp").mkdirs()
        sink.pct(65); sink.line("▶ Memasang paket dasar (apt)")
        var apt = 65
        val rc = exec(
            "apt-get update && apt-get install -y --no-install-recommends ca-certificates curl git xz-utils unzip zip jq procps locales",
        ) { l -> sink.line(l.take(300)); if (apt < 95) { apt++; sink.pct(apt) } }
        if (rc != 0) { sink.line("GAGAL: apt dasar gagal (kode $rc)."); return false }
        marker.writeText(System.currentTimeMillis().toString())
        sink.pct(100)
        return true
    }

    fun removeRootfs() {
        runCatching {
            ProcessBuilder("/system/bin/sh", "-c", "chmod -R u+rwX '${root.path}' 2>/dev/null; rm -rf '${root.path}'")
                .redirectErrorStream(true).start().also { it.inputStream.readBytes() }.waitFor()
        }
    }

    fun removeAll() {
        runCatching {
            ProcessBuilder("/system/bin/sh", "-c", "chmod -R u+rwX '${base.path}' 2>/dev/null; rm -rf '${base.path}'")
                .redirectErrorStream(true).start().also { it.inputStream.readBytes() }.waitFor()
        }
    }

    fun sizeMb(): Long = runCatching {
        val out = ProcessBuilder("/system/bin/sh", "-c", "du -sk '${base.path}' 2>/dev/null").redirectErrorStream(true)
            .start().let { p -> p.inputStream.bufferedReader().readText().also { p.waitFor() } }
        (out.trim().split(Regex("\\s+")).firstOrNull()?.toLongOrNull() ?: 0L) / 1024
    }.getOrDefault(0L)
}
