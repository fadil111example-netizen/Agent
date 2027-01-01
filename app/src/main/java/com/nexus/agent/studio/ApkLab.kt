package com.nexus.agent.studio

import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import com.nexus.agent.Graph
import com.nexus.agent.linux.LinuxEnv
import com.nexus.agent.linux.LinuxManager
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile

data class ApkEntry(val name: String, val size: Long)

data class ApkInfo(
    val file: File,
    val label: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val minSdk: Int,
    val targetSdk: Int,
    val permissions: List<String>,
    val activities: List<String>,
    val services: List<String>,
    val receivers: List<String>,
    val certSha256: String,
    val abis: List<String>,
    val dexFiles: List<String>,
    val entries: List<ApkEntry>,
)

/** APK Lab: inspeksi langsung (tanpa Linux) + dekompilasi/rakit ulang lewat apktool & JADX. */
object ApkLab {
    /** Path APK yang baru diimpor dari "Buka dengan…" dan menunggu ditampilkan. */
    val pending = MutableStateFlow<String?>(null)

    val dir: File get() = File(Studio.root(), ".apklab").apply { mkdirs() }
    private val imports: File get() = File(dir, "apk").apply { mkdirs() }

    fun imported(): List<File> = imports.listFiles().orEmpty().filter { it.isFile && it.name.endsWith(".apk", true) }
        .sortedByDescending { it.lastModified() }

    private fun displayName(uri: Uri): String = runCatching {
        Graph.app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: "aplikasi.apk"

    /** Salin APK pilihan pengguna ke ruang kerja (panggil di thread IO). */
    fun importApk(uri: Uri): Result<File> = runCatching {
        val base = Studio.safeName(displayName(uri).removeSuffix(".apk")).ifBlank { "aplikasi" }
        val out = File(imports, "$base.apk")
        val tmp = File(imports, "$base.apk.part")
        try {
            Graph.app.contentResolver.openInputStream(uri).use { input ->
                requireNotNull(input) { "Berkas tidak bisa dibuka" }
                tmp.outputStream().use { input.copyTo(it, 256 * 1024) }
            }
            ZipFile(tmp).use { z -> require(z.getEntry("AndroidManifest.xml") != null) { "Berkas ini bukan APK" } }
            out.delete()
            check(tmp.renameTo(out)) { "Gagal menyimpan APK" }
        } finally {
            tmp.delete()
        }
        out
    }

    @Suppress("DEPRECATION")
    fun inspect(file: File): Result<ApkInfo> = runCatching {
        val pm = Graph.app.packageManager
        val certFlag = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val flags = PackageManager.GET_PERMISSIONS or PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES or
            PackageManager.GET_RECEIVERS or certFlag
        val p = pm.getPackageArchiveInfo(file.path, flags)
        val app = p?.applicationInfo?.also { it.sourceDir = file.path; it.publicSourceDir = file.path }
        val signatures = if (Build.VERSION.SDK_INT >= 28) p?.signingInfo?.apkContentsSigners else p?.signatures
        val cert = signatures?.firstOrNull()?.let { s ->
            MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString(":") { "%02X".format(it) }
        }.orEmpty()
        val entries = ZipFile(file).use { z -> z.entries().asSequence().filter { !it.isDirectory }.map { ApkEntry(it.name, it.size) }.toList() }
        // PackageManager bisa gagal (APK split/rusak/SDK lebih baru): baca langsung dari manifest biner.
        val manifest = if (p == null) runCatching { readText(file, "AndroidManifest.xml").getOrThrow() }.getOrDefault("") else ""
        fun attr(name: String) = Regex("[\\s:]$name=\"([^\"]*)\"").find(manifest)?.groupValues?.get(1)
        fun declared(tag: String) = Regex("<$tag\\s[^>]*?android:name=\"([^\"]*)\"").findAll(manifest).map { it.groupValues[1] }.toList()
        ApkInfo(
            file = file,
            label = app?.let { runCatching { pm.getApplicationLabel(it).toString() }.getOrNull() } ?: file.nameWithoutExtension,
            packageName = p?.packageName ?: attr("package") ?: "(tidak terbaca)",
            versionName = p?.versionName ?: attr("versionName").orEmpty(),
            versionCode = p?.let { if (Build.VERSION.SDK_INT >= 28) it.longVersionCode else it.versionCode.toLong() } ?: attr("versionCode")?.toLongOrNull() ?: 0L,
            minSdk = app?.minSdkVersion ?: attr("minSdkVersion")?.toIntOrNull() ?: 0,
            targetSdk = app?.targetSdkVersion ?: attr("targetSdkVersion")?.toIntOrNull() ?: 0,
            permissions = p?.requestedPermissions?.toList() ?: declared("uses-permission"),
            activities = p?.activities?.map { it.name } ?: declared("activity"),
            services = p?.services?.map { it.name } ?: declared("service"),
            receivers = p?.receivers?.map { it.name } ?: declared("receiver"),
            certSha256 = cert,
            abis = entries.mapNotNull { Regex("^lib/([^/]+)/").find(it.name)?.groupValues?.get(1) }.distinct(),
            dexFiles = entries.map { it.name }.filter { it.matches(Regex("classes\\d*\\.dex")) }.sorted(),
            entries = entries.sortedBy { it.name },
        )
    }

    private fun readEntry(apk: File, name: String, limit: Int): ByteArray = ZipFile(apk).use { z ->
        val e = requireNotNull(z.getEntry(name)) { "Entri tidak ada: $name" }
        require(e.size <= limit) { "Berkas terlalu besar untuk ditampilkan (${e.size / 1024} KB)" }
        z.getInputStream(e).use { it.readBytes() }
    }

    /** Isi entri sebagai teks: XML biner didekode, berkas biner ditampilkan sebagai hex. */
    fun readText(apk: File, name: String): Result<String> = runCatching {
        val bytes = readEntry(apk, name, 12 * 1024 * 1024)
        when {
            AxmlDecoder.isBinaryXml(bytes) -> AxmlDecoder.decode(bytes)
            bytes.take(4000).none { it == 0.toByte() } -> String(bytes, Charsets.UTF_8).take(200_000)
            else -> hex(bytes.copyOf(minOf(bytes.size, 4096)))
        }
    }

    fun classes(apk: File, dex: List<String>): Result<List<String>> = runCatching {
        dex.flatMap { DexReader.classNames(readEntry(apk, it, 64 * 1024 * 1024)) }.sorted()
    }

    private fun hex(b: ByteArray) = b.toList().chunked(16).mapIndexed { i, row ->
        "%06x  ".format(i * 16) + row.joinToString(" ") { "%02x".format(it) }.padEnd(48) + " " +
            row.joinToString("") { val c = it.toInt() and 0xff; if (c in 32..126) c.toChar().toString() else "." }
    }.joinToString("\n")

    // ------------------------------------------------------------------ dekompilasi / rakit ulang

    fun outputDir(apk: File, mode: String) = File(dir, "work/${apk.nameWithoutExtension}-$mode")

    fun signedOutput(decoded: File) = File(dir, "out/${decoded.name}-signed.apk")

    /** Jalankan nx-apk.sh (thread IO). Dipakai UI dan tool agen. */
    fun script(args: List<String>, paths: List<File>, timeoutSec: Long, onLine: (String) -> Unit): Int {
        val scripts = Builder.installScripts()
        val binds = paths.flatMap { LinuxEnv.bindsFor(it.absolutePath) }.distinct()
        val cmd = "bash $scripts/nx-apk.sh " + args.joinToString(" ") { Builder.quote(it) }
        return LinuxEnv.exec(cmd, binds = binds, timeoutSec = timeoutSec, onLine = onLine)
    }

    private fun canon(f: File) = LinuxEnv.canonical(f.absolutePath)

    /** mode: smali | full | res | java */
    fun decompile(apk: File, mode: String): Boolean {
        val out = outputDir(apk, mode).apply { parentFile?.mkdirs() }
        return LinuxManager.runTask("Dekompilasi ${apk.name} ($mode)") { sink ->
            if (!Toolchain.installed("apklab")) { sink.line("GAGAL: APK Lab belum dipasang."); return@runTask false }
            val args = if (mode == "java") listOf("java", canon(apk), canon(out)) else listOf("decode", canon(apk), canon(out), mode)
            script(args, listOf(Studio.root(), dir), 0) { sink.line(it.take(400)) } == 0
        }
    }

    fun rebuild(decoded: File): Boolean {
        val out = signedOutput(decoded).apply { parentFile?.mkdirs() }
        out.delete()
        return LinuxManager.runTask("Rakit ulang ${decoded.name}") { sink ->
            if (!Toolchain.installed("apklab")) { sink.line("GAGAL: APK Lab belum dipasang."); return@runTask false }
            script(listOf("rebuild", canon(decoded), canon(out)), listOf(decoded, dir), 0) { sink.line(it.take(400)) } == 0 && out.isFile
        }
    }

    /** Ubah satu berkas smali menjadi Java (thread IO). */
    fun smaliToJava(smali: File): Result<String> = runCatching {
        check(Toolchain.installed("apklab")) { "Pasang APK Lab dulu (Studio → Toolchain)" }
        val out = File(Graph.app.filesDir, "smali2java")
        var java = ""
        val log = StringBuilder()
        script(listOf("smali2java", canon(smali), out.absolutePath), listOf(smali, Graph.app.filesDir), 120) {
            if (it.startsWith("##JAVA ")) java = it.removePrefix("##JAVA ").trim() else log.appendLine(it)
        }
        check(java.isNotBlank() && File(java).isFile) { log.toString().takeLast(600).ifBlank { "Konversi gagal" } }
        File(java).readText()
    }
}
