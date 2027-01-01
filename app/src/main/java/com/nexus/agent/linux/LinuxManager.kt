package com.nexus.agent.linux

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import com.nexus.agent.Graph
import com.nexus.agent.agent.ProjectFs
import com.nexus.agent.data.ChatSession
import com.nexus.agent.data.Provider
import com.nexus.agent.net.OpenAiClient
import com.nexus.agent.terminal.TerminalSessions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Pengelola paket alat (REA/Ghidra/JADX, alat tambahan, Craft Anything), status aktif/nonaktif, bridge, dan aturan agen. */
object LinuxManager {
    const val BRIDGE_URL = "http://127.0.0.1:8000/mcp"

    enum class PkgState { NOT_INSTALLED, ENABLED, DISABLED }

    data class Pkg(val id: String, val title: String, val desc: String, val size: String, val where: String)

    val packages = listOf(
        Pkg("rea", "REA · Ghidra · JADX", "Analisis biner/APK/.so (dekompilasi Ghidra, JADX, REA lewat MCP).", "± 2–3 GB",
            "/root/nexus-bridge, /opt/tools/ghidra, /opt/tools/jadx"),
        Pkg("extras", "Alat tambahan", "rizin, gdb, lldb, apktool, jadx, apksigner, vineflower, ILSpy, Chromium, frida, binwalk, tshark, rtl_433, dll.", "± 3 GB",
            "/usr/bin, /usr/local/bin"),
        Pkg("craft", "Craft Anything", "CLI studi cara kerja software (mode Deep memakai Ghidra).", "± 100 MB",
            "/opt/craft-anything, /usr/local/bin/craft-anything-cli"),
    )

    private val ctx get() = Graph.app
    private val stateDir: File get() = File(ctx.filesDir, "linux-state").also { it.mkdirs() }

    /** Naik tiap ada perubahan status, supaya UI menyegarkan diri. */
    val rev = MutableStateFlow(0)
    val log = MutableStateFlow<List<String>>(emptyList())
    val busy = MutableStateFlow<String?>(null)
    val progress = MutableStateFlow(0)

    /** Dipanggil setelah tugas selesai (mis. mendaftarkan server REA ke daftar MCP). */
    var onChanged: (suspend () -> Unit)? = null

    fun state(id: String): PkgState = when {
        !File(stateDir, "$id.installed").exists() -> PkgState.NOT_INSTALLED
        File(stateDir, "$id.disabled").exists() -> PkgState.DISABLED
        else -> PkgState.ENABLED
    }

    fun isEnabled(id: String) = state(id) == PkgState.ENABLED

    fun baseInstalled() = LinuxEnv.isInstalled()

    private fun bump() { rev.value = rev.value + 1 }

    private val ansi = Regex("\u001B\\[[;?0-9]*[a-zA-Z]")

    private fun push(line: String) {
        val l = line.replace(ansi, "").trimEnd()
        if (l.isEmpty()) return
        log.value = (log.value + l).takeLast(2000)
    }

    private val progressLine = Regex("##PROGRESS (\\d{1,3})\\|(.*)")

    private val sink = Sink(pct = { progress.value = it.coerceIn(0, 100) }, line = { push(it) })

    // ------------------------------------------------------------------ tugas latar belakang

    private var job: Job? = null

    /** Mulai tugas latar belakang. false = masih ada tugas lain (tidak dijalankan). */
    fun runTask(name: String, block: (Sink) -> Boolean): Boolean {
        synchronized(this) {
            if (busy.value != null) return false
            busy.value = name
        }
        progress.value = 0
        log.value = emptyList()
        job = Graph.scope.launch(Dispatchers.IO) {
            val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
            val wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "nexus:linux")
            runCatching { wl.acquire(3 * 60 * 60 * 1000L) }
            var ok = false
            var cancelled = false
            try {
                // runInterruptible: Batalkan meng-interrupt thread sehingga proses Linux ikut dimatikan.
                ok = runInterruptible { block(sink) }
            } catch (e: CancellationException) {
                cancelled = true
            } catch (e: Throwable) {
                push("GAGAL: ${e.message}")
            } finally {
                runCatching { if (wl.isHeld) wl.release() }
                push(if (cancelled) "■ Dibatalkan: $name" else if (ok) "✔ Selesai: $name" else "✖ Gagal: $name (lihat log di atas)")
                if (ok) progress.value = 100
                busy.value = null
                bump()
            }
            runCatching { onChanged?.invoke() }
        }
        return true
    }

    fun cancel() {
        job?.cancel()
    }

    private fun copyAssetDir(path: String, dest: File) {
        val am = ctx.assets
        val kids = am.list(path) ?: emptyArray()
        if (kids.isEmpty()) {
            dest.parentFile?.mkdirs()
            am.open(path).use { i -> dest.outputStream().use { i.copyTo(it) } }
        } else {
            dest.mkdirs()
            kids.forEach { copyAssetDir("$path/$it", File(dest, it)) }
        }
    }

    /** Progres skrip pemasang: "##PROGRESS n|pesan" (persen pasti) atau baris "▶ ..." (bertahap). */
    private fun execInstall(cmd: String, from: Int): Int {
        var p = from
        return LinuxEnv.exec(cmd) { raw ->
            val l = raw.replace(ansi, "")
            val m = progressLine.matchEntire(l.trim())
            if (m != null) {
                p = maxOf(p, m.groupValues[1].toInt().coerceAtMost(99))
                progress.value = p
                push("▶ " + m.groupValues[2].take(300))
            } else {
                if (l.startsWith("▶")) { p = maxOf(p, (p + 6).coerceAtMost(94)); progress.value = p }
                push(l.take(300))
            }
        }
    }

    fun installBase(): Boolean = runTask("Memasang Linux (Ubuntu proot)") { LinuxEnv.installBase(it) }

    /** Paket apt bebas (hanya setelah pengguna menyetujui). Nama sudah divalidasi pemanggil. */
    fun installApt(names: List<String>): Boolean = runTask("apt install ${names.joinToString(" ")}") { s ->
        if (!LinuxEnv.isInstalled()) { s.line("Pasang Linux dulu."); return@runTask false }
        var pct = 10
        s.pct(pct); s.line("▶ Memasang: ${names.joinToString(" ")}")
        val src = File(LinuxEnv.root, "opt/nexus-src").also { it.mkdirs() }
        copyAssetDir("linux/apt-repair.sh", File(src, "apt-repair.sh"))
        val rc = LinuxEnv.exec("bash /opt/nexus-src/apt-repair.sh; apt-get update && apt-get install -y -- ${names.joinToString(" ")}") {
            push(it.take(300))
            if (pct < 95) s.pct(++pct)
        }
        if (rc != 0) s.line("GAGAL: apt berhenti (kode $rc).")
        rc == 0
    }

    /** Daftarkan provider aplikasi sebagai AI backend Craft Anything. Kunci dikirim lewat stdin, tidak lewat argumen/log. */
    fun connectCraftAi(provider: Provider): Boolean = runTask("Menghubungkan AI ke Craft Anything") { s ->
        if (state("craft") == PkgState.NOT_INSTALLED) { s.line("Pasang Craft Anything dulu."); return@runTask false }
        fun q(v: String) = "'" + v.replace("'", "'\\''") + "'"
        val keyFile = File(LinuxEnv.root, "root/.nexus-ai-key")
        try {
            val key = provider.apiKey.trim()
            keyFile.writeText(key)
            keyFile.setReadable(false, false)
            keyFile.setReadable(true, true)
            val model = provider.model.trim().let { if (it.isEmpty()) "" else " --model ${q(it)}" }
            val keyArg = if (key.isEmpty()) "" else " --key-stdin < /root/.nexus-ai-key"
            val cmd = "craft-anything-cli ai remove Nexus >/dev/null 2>&1; " +
                "craft-anything-cli ai add Nexus --kind openai_compatible --base-url ${q(OpenAiClient.normalizeBase(provider.baseUrl))}" +
                "$model$keyArg && craft-anything-cli ai test Nexus"
            s.pct(20); s.line("▶ Mendaftarkan ${provider.name} (${provider.model})")
            val rc = LinuxEnv.exec(cmd, timeoutSec = 180) { push(it.take(300)) }
            if (rc != 0) s.line("GAGAL: cek alamat, model, dan kunci di tab Provider (kode $rc).")
            rc == 0
        } finally {
            keyFile.delete()
        }
    }

    fun installPackage(id: String) {
        val pkg = packages.firstOrNull { it.id == id } ?: return
        runTask("Memasang ${pkg.title}") { s ->
            if (!LinuxEnv.isInstalled()) { s.line("Pasang Linux dulu."); return@runTask false }
            val src = File(LinuxEnv.root, "opt/nexus-src").also { it.mkdirs() }
            listOf("apt-repair.sh", "nexus-doctor.sh").forEach { copyAssetDir("linux/$it", File(src, it)) }
            val (cmd, verify) = when (id) {
                "rea" -> {
                    copyAssetDir("linux/rea-bridge", File(src, "rea-bridge"))
                    "NEXUS_AUTOSTART=0 bash /opt/nexus-src/rea-bridge/install.sh" to "test -f /root/nexus-bridge/nexus-bridge.mjs"
                }
                "extras" -> {
                    copyAssetDir("linux/extras-inner.sh", File(src, "extras-inner.sh"))
                    "bash /opt/nexus-src/extras-inner.sh" to "for t in gdb objdump apktool jadx apksigner; do command -v \$t >/dev/null || exit 1; done"
                }
                else -> {
                    copyAssetDir("linux/craft-inner.sh", File(src, "craft-inner.sh"))
                    "bash /opt/nexus-src/craft-inner.sh" to "test -x /usr/local/bin/craft-anything-cli"
                }
            }
            s.pct(5); s.line("▶ Menjalankan pemasang di Linux (bisa 20–40 menit; colok charger, jangan tutup aplikasi)")
            val rc = execInstall("bash /opt/nexus-src/apt-repair.sh; $cmd", 5)
            if (rc != 0) { s.line("GAGAL: pemasang berhenti (kode $rc)."); return@runTask false }
            if (LinuxEnv.exec(verify, onLine = {}) != 0) { s.line("GAGAL: hasil pemasangan tidak lolos verifikasi."); return@runTask false }
            stopBridge() // bridge dinyalakan ulang saat dipakai, dengan variabel alat yang baru
            File(stateDir, "$id.installed").writeText("1")
            File(stateDir, "$id.disabled").delete()
            true
        }
    }

    fun uninstallPackage(id: String) {
        val pkg = packages.firstOrNull { it.id == id } ?: return
        runTask("Menghapus ${pkg.title}") { s ->
            if (id == "rea") stopBridge()
            val cmd = when (id) {
                "rea" -> "pkill -f nexus-bridge.mjs 2>/dev/null; rm -rf /root/nexus-bridge /opt/tools/ghidra /opt/tools/jadx /opt/nexus-src/rea-bridge /root/.gradle /root/.cache; " +
                    "npm rm -g rea-agents >/dev/null 2>&1; sed -i '/# >>> nexus-bridge >>>/,/# <<< nexus-bridge <<</d' /root/.bashrc; true"
                "extras" -> "rm -rf /root/.acs-extras /opt/rizin* /usr/local/bin/rz* /usr/local/bin/rizin* /etc/ld.so.conf.d/rizin.conf /opt/jadx-cli /opt/apktool /opt/vineflower /opt/dotnet-tools /opt/playwright " +
                    "/opt/kuna /usr/local/bin/kuna /usr/local/bin/jadx /usr/local/bin/apktool /usr/local/bin/vineflower /usr/local/bin/ilspycmd /usr/local/bin/chromium /opt/nexus-src/extras-inner.sh; " +
                    "apt-get purge -y lldb rtl-433 dotnet-sdk-8.0 gdb wabt tshark sigrok-cli binwalk apktool apksigner zipalign adb android-tools-adb >/dev/null 2>&1; apt-get autoremove -y >/dev/null 2>&1; apt-get clean; true"
                else -> "rm -rf /opt/craft-anything* /usr/local/bin/craft-anything-cli /root/.acs-craft /opt/nexus-src/craft-inner.sh; true"
            }
            s.pct(10); s.line("▶ Menghapus berkas ${pkg.title}")
            if (LinuxEnv.isInstalled()) LinuxEnv.exec(cmd) { push(it.take(200)) }
            File(stateDir, "$id.installed").delete()
            File(stateDir, "$id.disabled").delete()
            true
        }
    }

    /** Aktif/nonaktif HANYA mengubah penanda (tidak menghapus apa pun). Nonaktif REA mematikan bridge untuk hemat baterai. */
    fun setEnabled(id: String, on: Boolean) {
        if (state(id) == PkgState.NOT_INSTALLED) return
        val f = File(stateDir, "$id.disabled")
        if (on) f.delete() else f.writeText("1")
        if (id == "rea" && !on) stopBridge()
        bump()
        Graph.scope.launch(Dispatchers.IO) { runCatching { onChanged?.invoke() } }
    }

    fun clean(): Boolean = runTask("Merapikan penyimpanan Linux") { s ->
        if (!LinuxEnv.isInstalled()) { s.line("Linux belum terpasang."); return@runTask false }
        val before = LinuxEnv.sizeMb()
        s.line("Ukuran sebelum: $before MB")
        LinuxEnv.exec(
            "apt-get clean; rm -rf /var/lib/apt/lists/* /var/cache/apt/archives/*.deb /root/.gradle/caches /root/.gradle/daemon /root/.gradle/native " +
                "/root/.cache /root/.npm/_cacache /tmp/* /opt/tools/*.zip /opt/nexus-work 2>/dev/null; true",
        ) { push(it.take(200)) }
        val after = LinuxEnv.sizeMb()
        s.line("Ukuran sesudah: $after MB (hemat ${(before - after).coerceAtLeast(0)} MB)")
        true
    }

    fun removeAll(): Boolean = runTask("Menghapus Linux lokal") { s ->
        stopBridge()
        Handler(Looper.getMainLooper()).post { TerminalSessions.closeAll() }
        s.line("▶ Menghapus seluruh Linux dan semua alat di dalamnya")
        LinuxEnv.removeAll()
        stateDir.listFiles()?.forEach { it.delete() }
        true
    }

    // ------------------------------------------------------------------ bridge REA

    @Volatile private var bridge: Process? = null
    @Volatile private var bridgeKey = ""
    private val lock = Any()

    fun bridgeUp(): Boolean = try {
        val c = URL("http://127.0.0.1:8000/healthz").openConnection() as HttpURLConnection
        c.connectTimeout = 1500
        c.readTimeout = 2500
        val ok = c.responseCode in 200..299
        c.disconnect()
        ok
    } catch (_: Throwable) {
        false
    }

    /** Nyalakan bridge dengan akses HANYA ke folder yang diizinkan sesi. Bind berubah → bridge dimulai ulang. */
    fun ensureBridge(binds: List<String>): Boolean {
        return synchronized(lock) {
            val key = binds.sorted().joinToString("|")
            if (bridgeUp() && key == bridgeKey) return true
            if (!isEnabled("rea") || !LinuxEnv.isInstalled()) return false
            if (bridgeUp() || bridge?.isAlive == true) { stopBridge(); Thread.sleep(800) }
            bridgeKey = key
            bridge = LinuxEnv.spawn("bash /root/nexus-bridge/nexus-bridge.sh fg", "/root", binds, File(LinuxEnv.base, "bridge.log"))
            repeat(90) {
                if (bridgeUp()) return true
                if (bridge?.isAlive != true) return false
                Thread.sleep(1000)
            }
            false
        }
    }

    fun stopBridge() {
        synchronized(lock) {
            runCatching { bridge?.destroy() }
            bridge = null
            bridgeKey = ""
        }
    }

    // ------------------------------------------------------------------ sesi: folder, bind, aturan agen

    fun sessionFolder(session: ChatSession?): String {
        val raw = session?.projectPath.orEmpty()
        return if (raw.isBlank()) ProjectFs.sandbox(ctx).path else LinuxEnv.canonical(raw)
    }

    /** Hanya folder sesi + path yang DISEBUT pengguna di chat yang boleh dijangkau Linux. */
    fun sessionBinds(session: ChatSession?): List<String> {
        val set = linkedSetOf<String>()
        fun add(p: String) {
            val c = LinuxEnv.canonical(p)
            if (c.isNotBlank() && File(c).exists()) set += LinuxEnv.bindsFor(c)
        }
        add(sessionFolder(session))
        val re = Regex("(?:/sdcard|/storage/emulated/0|/storage/self/primary)/[^\\s\"'`<>|]+")
        session?.messages?.filter { it.role == "user" }?.forEach { m ->
            re.findAll(m.content).forEach { add(it.value.trimEnd('.', ',', ';', ')', ':')) }
        }
        return set.toList()
    }

    fun statusText(): String {
        val sb = StringBuilder()
        sb.appendLine("Linux lokal (Ubuntu proot): " + if (LinuxEnv.isInstalled()) "TERPASANG" else "BELUM TERPASANG")
        packages.forEach { p ->
            val st = when (state(p.id)) {
                PkgState.ENABLED -> "AKTIF"
                PkgState.DISABLED -> "TERPASANG tapi NONAKTIF"
                PkgState.NOT_INSTALLED -> "BELUM TERPASANG"
            }
            sb.appendLine("- ${p.id}: ${p.title} — $st. Lokasi: ${p.where}")
        }
        sb.appendLine("Tool REA muncul sebagai REA__* hanya bila paket 'rea' AKTIF. Alat lain dijalankan lewat linux_exec.")
        return sb.toString().trim()
    }

    fun agentRules(session: ChatSession?): String {
        val folder = sessionFolder(session)
        return "\n\n# Linux lokal & alat analisis (WAJIB DIPATUHI)\n" +
            "- Linux (Ubuntu proot) hanyalah JEMBATAN untuk memasang & menjalankan alat. Kerja nyata dilakukan LANGSUNG di folder sesi: $folder\n" +
            "- Jalankan alat dengan linux_exec (direktori kerja otomatis = folder sesi). Taruh hasil/berkas sementara di sub-folder folder sesi (mis. .nexus-work/). " +
            "JANGAN menyalin target ke /root, /opt, /tmp atau home Linux, dan jangan membuat folder kerja di luar folder sesi.\n" +
            "- Di luar folder sesi hanya path yang DISEBUT pengguna di chat yang bisa dijangkau. Jangan mencoba menembus folder lain.\n" +
            "- DILARANG memasang paket lewat linux_exec/debian_exec (apt, pip, npm, wget/curl unduhan). Untuk alat di daftar gunakan linux_package; " +
            "alat di luar daftar: jelaskan alat + perkiraan ukuran, lalu gunakan linux_package(action=apt, packages=...) yang meminta persetujuan pengguna.\n" +
            "- Kuna hanya dipakai bila diminta: open_binary dengan provider_id=kuna. Bawaan tetap Ghidra.\n" +
            "- Untuk mengecek alat yang benar-benar tersedia, jalankan `nexus-doctor` lewat linux_exec; jangan menebak.\n" +
            "- Sebelum menyimpulkan 'alat tidak ada', panggil linux_status dan baca daftar. Alat NONAKTIF/BELUM TERPASANG: jelaskan, lalu minta izin lewat linux_package " +
            "(action=enable atau install). Bila pengguna menolak: hentikan atau lanjut dengan tool bawaan Android; JANGAN ulangi permintaan.\n" +
            "- Bersihkan sampah (zip/tar/unduhan/hasil dekompilasi yang tak dibutuhkan) setelah selesai; hasil akhir tinggalkan di folder sesi.\n\n" +
            "Status alat saat ini:\n" + statusText()
    }
}
