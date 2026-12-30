package com.nexus.agent.linux

import com.nexus.agent.agent.AgentTool
import com.nexus.agent.agent.ToolDenied
import com.nexus.agent.agent.objSchema
import com.nexus.agent.data.ChatSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Tool agen untuk Linux lokal: status, eksekusi (terkurung folder sesi), dan permintaan pasang/aktifkan (selalu minta izin). */
object LinuxTools {
    /** Pemasangan paket dilarang lewat shell: harus lewat linux_package supaya pengguna yang memutuskan. */
    val installPattern = Regex(
        "\\b(apt|apt-get|aptitude|dpkg|pip3?|pipx|npm|yarn|pnpm|cargo|gem|go)\\s+(-\\S+\\s+)*(install|add|i|get)\\b|" +
            "\\b(wget|curl)\\b[^|;&]*(\\s-o\\s|\\s-O\\b|--output|>\\s*\\S)",
    )

    private fun JsonObject.str(key: String): String = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()

    fun guard(command: String) {
        if (installPattern.containsMatchIn(command)) {
            throw ToolDenied(
                "Pemasangan/pengunduhan paket lewat shell diblokir. Untuk alat yang terdaftar gunakan linux_package; " +
                    "untuk alat lain minta izin pengguna dulu dan jelaskan alat serta ukurannya.",
            )
        }
    }

    fun tools(session: ChatSession?): List<AgentTool> {
        return listOf(
            AgentTool(
                "linux_status", "Status Linux & alat",
                "Daftar Linux lokal dan paket alat (REA/Ghidra/JADX, alat tambahan, Craft Anything): terpasang/aktif/nonaktif dan LOKASINYA. " +
                    "Panggil ini SEBELUM menyimpulkan sebuah alat tidak ada.",
                objSchema(emptyMap()), "builtin", true, "baca", 30_000,
            ) { _ -> LinuxManager.statusText() },
            AgentTool(
                "linux_exec", "Perintah Linux",
                "Menjalankan perintah bash di Linux lokal (Ubuntu proot). Direktori kerja = folder sesi; hanya folder sesi dan path yang disebut pengguna yang terlihat. " +
                    "Kerjakan LANGSUNG di folder sesi (hasil ke sub-folder .nexus-work/), jangan menyalin target ke /root atau /opt. Tidak boleh memasang paket.",
                objSchema(
                    mapOf("command" to "Perintah bash", "timeout" to "Batas waktu detik (default 120, maks 1800)"),
                    listOf("command"),
                ), "builtin", false, "shell", 1_900_000,
            ) { args -> runExec(session, args) },
            AgentTool(
                "linux_package", "Pasang/aktifkan alat",
                "Meminta pemasangan atau pengaktifan paket alat. SELALU butuh persetujuan pengguna. action=install|enable dengan id=linux|rea|extras|craft, atau action=apt dengan packages=nama paket Ubuntu dipisah spasi. " +
                    "Pemasangan berjalan di latar belakang (progres tampil di tab MCP); beri tahu pengguna lalu tunggu.",
                objSchema(
                    mapOf("action" to "install, enable, atau apt", "id" to "linux | rea | extras | craft", "packages" to "Untuk action=apt: nama paket dipisah spasi"),
                    listOf("action"),
                ),
                "builtin", false, "shell", 60_000,
            ) { args -> requestPackage(args) },
        )
    }

    private suspend fun runExec(session: ChatSession?, args: JsonObject): String {
        val cmd = args.str("command")
        if (cmd.isBlank()) return "Perintah kosong."
        if (!LinuxEnv.isInstalled()) {
            return "Linux lokal belum terpasang. Jelaskan ke pengguna lalu minta izin memasangnya lewat linux_package(action=install, id=linux)."
        }
        guard(cmd)
        val timeout = (args.str("timeout").toLongOrNull() ?: 120L).coerceIn(5L, 1800L)
        val binds = LinuxManager.sessionBinds(session)
        val cwd = LinuxEnv.canonical(LinuxManager.sessionFolder(session))
        return runInterruptible(Dispatchers.IO) {
            val sb = StringBuilder()
            val rc = LinuxEnv.exec(cmd, cwd, binds, timeout) { if (sb.length < 14_000) sb.appendLine(it) }
            "Kode keluar $rc\n" + sb.toString().take(14_000)
        }
    }

    private fun requestPackage(args: JsonObject): String {
        val action = args.str("action").lowercase()
        val id = args.str("id").lowercase()
        if (LinuxManager.busy.value != null) return "Ada tugas lain berjalan (${LinuxManager.busy.value}). Tunggu sampai selesai."
        if (action == "apt") {
            if (!LinuxEnv.isInstalled()) return "Linux belum terpasang. Minta izin memasangnya dulu (id=linux)."
            val names = args.str("packages").split(Regex("[\\s,]+")).filter { it.isNotBlank() }
            val valid = Regex("[a-z0-9][a-z0-9+.-]*[a-z0-9+]")
            if (names.isEmpty() || names.size > 30 || names.any { !valid.matches(it) }) return "Nama paket tidak valid."
            LinuxManager.installApt(names)
            return "Pemasangan apt dimulai di latar belakang: ${names.joinToString(" ")}. Progres tampil di tab MCP; tunggu sampai selesai."
        }
        if (id == "linux") {
            if (action != "install") return "Untuk id=linux hanya action=install."
            if (LinuxEnv.isInstalled()) return "Linux sudah terpasang."
            LinuxManager.installBase()
            return "Pemasangan Linux dimulai di latar belakang. Minta pengguna membuka tab MCP untuk melihat progres, lalu tunggu kabar darinya."
        }
        if (LinuxManager.packages.none { it.id == id }) return "id tidak dikenal. Pilihan: linux, rea, extras, craft."
        if (!LinuxEnv.isInstalled()) return "Linux belum terpasang. Minta izin memasangnya dulu (id=linux)."
        return when (action) {
            "install" -> when (LinuxManager.state(id)) {
                LinuxManager.PkgState.NOT_INSTALLED -> {
                    LinuxManager.installPackage(id)
                    "Pemasangan $id dimulai di latar belakang (20–40 menit untuk REA). Minta pengguna membuka tab MCP untuk melihat progres."
                }
                LinuxManager.PkgState.DISABLED -> "Sudah terpasang tetapi NONAKTIF. Gunakan action=enable."
                LinuxManager.PkgState.ENABLED -> "Sudah terpasang dan aktif."
            }
            "enable" -> when (LinuxManager.state(id)) {
                LinuxManager.PkgState.NOT_INSTALLED -> "Belum terpasang. Gunakan action=install."
                LinuxManager.PkgState.ENABLED -> "Sudah aktif."
                LinuxManager.PkgState.DISABLED -> {
                    LinuxManager.setEnabled(id, true)
                    "Paket $id diaktifkan. Tool-nya tersedia mulai langkah berikutnya."
                }
            }
            else -> "action harus install atau enable."
        }
    }
}
