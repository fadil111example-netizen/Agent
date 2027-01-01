package com.nexus.agent.studio

import com.nexus.agent.agent.AgentTool
import com.nexus.agent.agent.objSchema
import com.nexus.agent.data.ChatSession
import com.nexus.agent.linux.LinuxEnv
import com.nexus.agent.linux.LinuxManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.io.File

/** Tool agen untuk toolchain, build proyek, dan APK Lab. */
object StudioTools {
    private fun JsonObject.str(key: String): String = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()

    fun tools(session: ChatSession?): List<AgentTool> = listOf(
        AgentTool(
            "toolchain_status", "Status toolchain",
            "Status JDK, Android SDK, Gradle, NDK, CMake, dan APK Lab di perangkat. Panggil sebelum build atau analisis APK.",
            objSchema(emptyMap()), "builtin", true, "baca", 30_000,
        ) { Toolchain.statusText() },
        AgentTool(
            "toolchain_install", "Pasang toolchain",
            "Memasang komponen toolchain di latar belakang (selalu butuh persetujuan). components dipisah spasi: " +
                Toolchain.components.joinToString(" ") { it.id },
            objSchema(mapOf("components" to "mis. \"jdk17 sdk gradle\"")), "builtin", false, "shell", 60_000,
        ) { args ->
            val ids = args.str("components").split(Regex("[\\s,]+")).filter { id -> Toolchain.components.any { it.id == id } }
            when {
                ids.isEmpty() -> "Tidak ada id komponen yang valid."
                Builder.installToolchain(ids) -> "Pemasangan ${ids.joinToString()} dimulai. Progres tampil di Studio → Toolchain; tunggu sampai selesai."
                else -> "Ada tugas lain berjalan (${LinuxManager.busy.value}). Coba lagi nanti."
            }
        },
        AgentTool(
            "build_project", "Build proyek",
            "Membangun/menjalankan proyek (Gradle Android, Kotlin, Java, Python, Node, C++) dan mengembalikan error beserta file:baris. " +
                "Setelah memperbaiki error, panggil lagi sampai sukses.",
            objSchema(
                mapOf(
                    "action" to "debug (default) | release | run | clean",
                    "path" to "Folder proyek; kosong = folder sesi",
                    "jdk" to "17 (default) atau 21",
                ),
                emptyList(),
            ),
            "builtin", false, "shell", 1_900_000,
        ) { args -> build(session, args) },
        AgentTool(
            "apk_decompile", "Dekompilasi APK",
            "Mendekompilasi APK. mode=smali (hanya kode, paling aman dirakit ulang), full (smali+resource), res, atau java (JADX, hanya baca). " +
                "Mengembalikan folder hasil yang bisa dibaca/diedit dengan tool file.",
            objSchema(mapOf("apk" to "Path file .apk", "mode" to "smali | full | res | java"), listOf("apk")),
            "builtin", false, "shell", 900_000,
        ) { args ->
            val apk = File(args.str("apk"))
            val mode = args.str("mode").ifBlank { "smali" }
            if (!apk.isFile) return@AgentTool "APK tidak ditemukan: ${apk.path}"
            if (mode !in setOf("smali", "full", "res", "java")) return@AgentTool "mode tidak dikenal"
            if (!Toolchain.installed("apklab")) return@AgentTool "APK Lab belum dipasang. Minta izin lalu toolchain_install components=apklab."
            val out = ApkLab.outputDir(apk, mode).apply { parentFile?.mkdirs() }
            val args2 = if (mode == "java") listOf("java", canon(apk), canon(out)) else listOf("decode", canon(apk), canon(out), mode)
            script(args2, listOf(apk, ApkLab.dir)) + "\nFolder hasil: ${out.absolutePath}"
        },
        AgentTool(
            "apk_rebuild", "Rakit ulang APK",
            "Merakit folder hasil apktool (berisi apktool.yml) menjadi APK yang sudah di-zipalign dan ditandatangani.",
            objSchema(mapOf("dir" to "Folder hasil apk_decompile")), "builtin", false, "shell", 900_000,
        ) { args ->
            val folder = File(args.str("dir"))
            if (!File(folder, "apktool.yml").isFile) return@AgentTool "Bukan folder hasil apktool: ${folder.path}"
            if (!Toolchain.installed("apklab")) return@AgentTool "APK Lab belum dipasang."
            val out = ApkLab.signedOutput(folder).apply { parentFile?.mkdirs() }
            script(listOf("rebuild", canon(folder), canon(out)), listOf(folder, ApkLab.dir))
        },
    )

    private fun canon(f: File) = LinuxEnv.canonical(f.absolutePath)

    private suspend fun script(args: List<String>, paths: List<File>): String = runInterruptible(Dispatchers.IO) {
        val log = ArrayDeque<String>()
        val rc = ApkLab.script(args, paths, 880) { synchronized(log) { log.addLast(it.take(300)); if (log.size > 60) log.removeFirst() } }
        "Kode keluar $rc\n" + synchronized(log) { log.joinToString("\n") }
    }

    private suspend fun build(session: ChatSession?, args: JsonObject): String {
        if (!LinuxEnv.isInstalled()) return "Linux belum terpasang. Minta izin lalu toolchain_install components=\"jdk17 sdk gradle\"."
        val path = args.str("path").ifBlank { LinuxManager.sessionFolder(session) }
        val project = File(path)
        if (!project.isDirectory) return "Folder tidak ditemukan: $path"
        val action = args.str("action").ifBlank { "debug" }
        if (action !in setOf("debug", "release", "run", "clean")) return "action tidak dikenal"
        val jdk = if (args.str("jdk") == "21") 21 else 17
        LinuxManager.busy.value?.let { return "Ada tugas lain berjalan ($it). Tunggu sampai selesai lalu coba lagi." }
        val r = runInterruptible(Dispatchers.IO) { Builder.run(project, action, jdk, 1800) {} }
        return buildString {
            appendLine(if (r.success) "BUILD SUKSES (${r.seconds} dtk)" else "BUILD GAGAL (${r.seconds} dtk)")
            r.apks.forEach { appendLine("APK: $it") }
            r.problems.filter { !it.warning }.take(20).forEach { appendLine("${it.file}:${it.line}: ${it.message}") }
            if (!r.success || r.apks.isEmpty()) appendLine("--- log ---\n${r.tail}")
        }
    }
}
