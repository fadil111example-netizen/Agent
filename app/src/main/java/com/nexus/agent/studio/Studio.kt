package com.nexus.agent.studio

import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.OpenableColumns
import com.nexus.agent.Graph
import com.nexus.agent.linux.LinuxEnv
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class ProjectTemplate(val id: String, val title: String, val desc: String, val android: Boolean)

data class StudioProject(val name: String, val dir: File, val kind: String, val modified: Long)

/** Manajemen proyek Studio: lokasi, template, impor/ekspor. */
object Studio {
    val templates = listOf(
        ProjectTemplate("compose", "Jetpack Compose", "Android · Kotlin · Material 3", true),
        ProjectTemplate("xml-kotlin", "XML Views (Kotlin)", "Android · layout XML", true),
        ProjectTemplate("xml-java", "XML Views (Java)", "Android · Java klasik", true),
        ProjectTemplate("mvvm-compose", "MVVM Compose", "Android · ViewModel + StateFlow + Repository", true),
        ProjectTemplate("room", "Room Database", "Android · Compose + Room (KSP)", true),
        ProjectTemplate("retrofit", "Retrofit", "Android · Compose + REST API", true),
        ProjectTemplate("multi-module", "Multi-module", "Android · modul app + core", true),
        ProjectTemplate("library", "Android Library", "Pustaka AAR + unit test", true),
        ProjectTemplate("ndk-cpp", "NDK C++", "Android · JNI + CMake (butuh NDK)", true),
        ProjectTemplate("kotlin-console", "Kotlin", "Program konsol (Gradle)", false),
        ProjectTemplate("java-console", "Java", "Program konsol satu berkas", false),
        ProjectTemplate("python", "Python", "Skrip main.py", false),
        ProjectTemplate("node", "Node.js", "Skrip index.js", false),
        ProjectTemplate("cpp", "C++", "Program konsol g++", false),
        ProjectTemplate("web", "Web", "HTML · CSS · JS dengan pratinjau", false),
    )

    /** Penyimpanan bersama bila izinnya ada (terlihat dari file manager), selain itu folder privat. */
    fun root(): File {
        val ctx = Graph.app
        val shared = hasAllFiles()
        val dir = if (shared) File(Environment.getExternalStorageDirectory(), "NexusProjects") else File(ctx.filesDir, "projects")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun hasAllFiles(): Boolean = Build.VERSION.SDK_INT >= 30 && runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)

    private fun roots(): List<File> = listOf(root(), File(Graph.app.filesDir, "projects")).distinct()

    fun list(): List<StudioProject> = roots()
        .flatMap { it.listFiles().orEmpty().toList() }
        .filter { it.isDirectory && !it.name.startsWith(".") }
        .map { StudioProject(it.name, it, detectKind(it), it.lastModified()) }
        .sortedByDescending { it.modified }

    fun detectKind(dir: File): String {
        fun has(p: String) = File(dir, p).exists()
        return when {
            has("apktool.yml") -> "APK (smali)"
            has("app/src/main/AndroidManifest.xml") -> "Android"
            has("settings.gradle.kts") || has("settings.gradle") || has("build.gradle.kts") || has("build.gradle") -> "Gradle"
            has("main.py") -> "Python"
            has("index.js") || has("package.json") -> "Node"
            has("Main.java") -> "Java"
            has("main.cpp") -> "C++"
            has("index.html") -> "Web"
            has("sources") -> "Java (JADX)"
            else -> "Folder"
        }
    }

    fun safeName(raw: String): String =
        raw.trim().replace(Regex("[^A-Za-z0-9 _.-]"), "").replace(Regex("\\s+"), "-").trim('.', '-').take(48)

    private val packagePattern = Regex("[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*)+")

    fun validPackage(p: String): Boolean = packagePattern.matches(p) &&
        p.split('.').none { it in setOf("new", "class", "int", "package", "public", "default", "native", "do", "if", "for") }

    fun sdkError(minSdk: String, targetSdk: String): Pair<String?, String?> {
        val min = minSdk.toIntOrNull()
        val target = targetSdk.toIntOrNull()
        val minError = if (min == null || min !in 21..34) "Isi 21–34" else null
        val targetError = when {
            target == null || target !in 21..35 -> "Isi 21–35"
            min != null && target < min -> "Harus ≥ minSdk"
            else -> null
        }
        return minError to targetError
    }

    fun nameError(raw: String): String? {
        val name = safeName(raw)
        return when {
            name.isBlank() -> "Nama tidak boleh kosong"
            File(root(), name).exists() -> "Proyek \"$name\" sudah ada"
            else -> null
        }
    }

    fun create(template: ProjectTemplate, rawName: String, pkg: String, minSdk: Int = 24, targetSdk: Int = 34): Result<File> = runCatching {
        val name = safeName(rawName)
        require(name.isNotBlank()) { "Nama proyek tidak boleh kosong" }
        require(!template.android || validPackage(pkg)) { "Nama paket tidak valid (contoh: com.contoh.app)" }
        val dir = File(root(), name)
        require(!dir.exists()) { "Proyek \"$name\" sudah ada" }
        val jni = pkg.split('.').joinToString("_") { it.replace("_", "_1") }
        copyTemplate("templates/${template.id}", dir) { text ->
            text.replace("__NAME__", name).replace("__PKG__", pkg).replace("__JNI__", jni)
                .replace("__MINSDK__", minSdk.toString())
                .replace("__TARGETSDK__", targetSdk.toString())
                .replace("__COMPILESDK__", maxOf(34, targetSdk).toString())
        }
        // Folder penanda "pkgdir" diganti struktur paket yang sebenarnya.
        dir.walkTopDown().filter { it.isDirectory && it.name == "pkgdir" }.toList().forEach { marker ->
            val target = File(marker.parentFile, pkg.replace('.', '/')).apply { mkdirs() }
            marker.listFiles().orEmpty().forEach { it.renameTo(File(target, it.name)) }
            marker.delete()
        }
        if (template.android) File(dir, ".gitignore").writeText("build/\n.gradle/\nlocal.properties\n.nexus-out/\n.nexus-trash/\n")
        dir
    }

    /** Ganti nama folder proyek (hanya di dalam akar proyek). */
    fun rename(dir: File, raw: String): Result<File> = runCatching {
        require(isManaged(dir)) { "Folder ini tidak dikelola Studio" }
        val name = safeName(raw)
        require(name.isNotBlank()) { "Nama tidak boleh kosong" }
        val target = File(dir.parentFile, name)
        require(!target.exists()) { "Nama sudah dipakai" }
        check(dir.renameTo(target)) { "Gagal mengganti nama" }
        StudioStore.remap(dir.absolutePath, target.absolutePath)
        target
    }

    fun duplicate(dir: File): Result<File> = runCatching {
        var target = File(root(), dir.name + "-salinan")
        var i = 2
        while (target.exists()) target = File(root(), "${dir.name}-salinan-${i++}")
        try {
            dir.walkTopDown().onEnter { it == dir || it.name !in setOf("build", ".gradle", ".cxx", ".nexus-out", ".nexus-trash") }
                .filter { it.isFile }.forEach { f -> f.copyTo(File(target, f.relativeTo(dir).path)) }
            target.mkdirs()
        } catch (e: Throwable) {
            target.deleteRecursively()
            throw e
        }
        target
    }

    fun isManaged(dir: File): Boolean = roots().any { dir.canonicalFile.parentFile == it.canonicalFile }

    private fun copyTemplate(asset: String, dest: File, transform: (String) -> String) {
        val am = Graph.app.assets
        val kids = am.list(asset).orEmpty()
        if (kids.isEmpty()) {
            dest.parentFile?.mkdirs()
            val text = am.open(asset).bufferedReader().use { it.readText() }
            dest.writeText(transform(text))
        } else {
            dest.mkdirs()
            kids.forEach { copyTemplate("$asset/$it", File(dest, it), transform) }
        }
    }

    fun delete(dir: File): Boolean {
        // Hanya folder di dalam akar proyek yang boleh dihapus dari sini.
        val ok = roots().any { dir.canonicalFile.parentFile == it.canonicalFile }
        return ok && dir.deleteRecursively()
    }

    // ------------------------------------------------------------------ zip

    private fun displayName(uri: Uri): String? = runCatching {
        Graph.app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    }.getOrNull()

    fun importZip(uri: Uri): Result<File> = runCatching {
        val rawName = displayName(uri) ?: "impor"
        val name = safeName(rawName.removeSuffix(".zip")).ifBlank { "impor" }
        var dir = File(root(), name)
        var i = 2
        while (dir.exists()) dir = File(root(), "$name-${i++}")
        val base = dir.apply { mkdirs() }.canonicalPath + File.separator
        var total = 0L
        var count = 0
        try {
            Graph.app.contentResolver.openInputStream(uri).use { input ->
                requireNotNull(input) { "Berkas tidak bisa dibuka" }
                ZipInputStream(input.buffered()).use { zip ->
                    while (true) {
                        val e = zip.nextEntry ?: break
                        val out = File(dir, e.name)
                        // Cegah "zip slip": entri tidak boleh keluar dari folder proyek.
                        require(out.canonicalPath.startsWith(base)) { "Entri ZIP berbahaya: ${e.name}" }
                        require(++count <= 60_000) { "ZIP berisi terlalu banyak berkas" }
                        if (e.isDirectory) {
                            out.mkdirs()
                        } else {
                            out.parentFile?.mkdirs()
                            out.outputStream().use { o ->
                                val buf = ByteArray(64 * 1024)
                                while (true) {
                                    val n = zip.read(buf)
                                    if (n < 0) break
                                    total += n
                                    require(total <= 2_000_000_000L) { "ZIP terlalu besar" }
                                    o.write(buf, 0, n)
                                }
                            }
                        }
                    }
                }
            }
            require(count > 0) { "ZIP kosong atau rusak" }
        } catch (e: Throwable) {
            dir.deleteRecursively()
            throw e
        }
        // ZIP dari GitHub punya satu folder pembungkus: naikkan isinya.
        val kids = dir.listFiles().orEmpty()
        if (kids.size == 1 && kids[0].isDirectory) {
            val inner = File(dir, ".unwrap-${System.nanoTime()}")
            if (kids[0].renameTo(inner)) {
                inner.listFiles().orEmpty().forEach { it.renameTo(File(dir, it.name)) }
                inner.delete()
            }
        }
        dir
    }

    fun exportZip(dir: File, uri: Uri): Result<Int> = runCatching {
        var n = 0
        Graph.app.contentResolver.openOutputStream(uri).use { out ->
            requireNotNull(out) { "Tujuan tidak bisa ditulis" }
            ZipOutputStream(out.buffered()).use { zip ->
                dir.walkTopDown()
                    // Hasil build & cache dilewati; paket sumber bernama "build" di dalam src tetap ikut.
                    .onEnter { it == dir || it.name !in setOf("build", ".gradle", ".cxx", ".git", ".nexus-out", ".nexus-trash") || it.path.contains("/src/") }
                    // Symlink yang menunjuk ke luar proyek tidak ikut diekspor.
                    .filter { it.isFile && it.name != "local.properties" && com.nexus.agent.studio.core.Paths.inside(dir, it) }
                    .forEach { f ->
                        zip.putNextEntry(ZipEntry(f.relativeTo(dir).invariantSeparatorsPath))
                        f.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                        n++
                    }
            }
        }
        n
    }
}

// ---------------------------------------------------------------------- toolchain

data class ToolComponent(val id: String, val title: String, val desc: String, val size: String)

object Toolchain {
    val components = listOf(
        ToolComponent("jdk17", "OpenJDK 17", "Wajib untuk Gradle & Android", "± 250 MB"),
        ToolComponent("sdk", "Android SDK 34 + 35", "Platform, build-tools 34, aapt2 arm64", "± 500 MB"),
        ToolComponent("gradle", "Gradle 8.9", "Versi lain diunduh otomatis sesuai wrapper", "± 180 MB"),
        ToolComponent("jdk21", "OpenJDK 21", "Opsional, untuk proyek yang memintanya", "± 260 MB"),
        ToolComponent("ndk", "NDK 28.2.13676358", "Kode C/C++ (r28c arm64)", "± 900 MB"),
        ToolComponent("cmake", "CMake + Ninja + g++", "Build native", "± 250 MB"),
        ToolComponent("apklab", "APK Lab", "apktool, JADX, zipalign, apksigner", "± 200 MB"),
        ToolComponent("python", "Python 3", "Menjalankan proyek Python", "± 100 MB"),
        ToolComponent("node", "Node.js", "Menjalankan proyek JavaScript", "± 200 MB"),
    )

    /** Paket minimum untuk membangun APK Android. */
    val essentials = listOf("jdk17", "sdk", "gradle")

    private fun rootfs(path: String) = File(LinuxEnv.root, path)

    private fun jdk(v: Int) = rootfs("usr/lib/jvm").listFiles().orEmpty()
        .any { it.name.startsWith("java-$v-openjdk") && File(it, "bin/javac").exists() }

    /** Perkiraan kebutuhan ruang (MB) untuk pemeriksaan sebelum memasang. */
    fun sizeMb(id: String): Int = components.firstOrNull { it.id == id }?.size?.filter { it.isDigit() }?.toIntOrNull() ?: 200

    /** Lokasi komponen di rootfs (kosong = paket apt). */
    fun paths(id: String): List<File> = when (id) {
        "sdk" -> listOf("opt/android-sdk/platforms", "opt/android-sdk/build-tools", "opt/android-tools")
        "gradle" -> listOf("opt/gradle")
        "ndk" -> listOf("opt/android-sdk/ndk")
        "apklab" -> listOf("opt/apklab")
        "jdk17" -> listOf("usr/lib/jvm/java-17-openjdk-arm64")
        "jdk21" -> listOf("usr/lib/jvm/java-21-openjdk-arm64")
        else -> emptyList()
    }.map { rootfs(it) }

    private val aptPackages = mapOf(
        "jdk17" to "openjdk-17-jdk-headless openjdk-17-jre-headless",
        "jdk21" to "openjdk-21-jdk-headless openjdk-21-jre-headless",
        "cmake" to "cmake ninja-build",
        "python" to "",
        "node" to "nodejs npm",
    )

    /** Hapus komponen lewat antrean. Python tidak dihapus karena dipakai sistem. */
    fun remove(id: String) {
        val apt = aptPackages[id]
        val cmd = when {
            id == "python" -> return
            apt != null -> "apt-get purge -y $apt && apt-get autoremove -y"
            id == "sdk" -> "rm -rf /opt/android-sdk/platforms /opt/android-sdk/build-tools /opt/android-tools"
            id == "gradle" -> "rm -rf /opt/gradle"
            id == "ndk" -> "rm -rf /opt/android-sdk/ndk"
            id == "apklab" -> "rm -rf /opt/apklab"
            else -> return
        }
        TaskQueue.enqueue("Menghapus komponen $id") { sink -> LinuxEnv.exec(cmd) { sink.line(it.take(300)) } == 0 }
    }

    fun cleanBuildCache() {
        TaskQueue.enqueue("Membersihkan cache build") { sink ->
            sink.line("Menghapus cache Gradle, salinan kerja build, dan unduhan apt")
            LinuxEnv.exec("rm -rf /root/nexus-build /root/.gradle/caches /root/.gradle/daemon; apt-get clean") { sink.line(it.take(300)) } == 0
        }
    }

    fun installed(id: String): Boolean = LinuxEnv.isInstalled() && when (id) {
        "jdk17" -> jdk(17)
        "jdk21" -> jdk(21)
        "sdk" -> rootfs("opt/android-sdk/platforms/android-34/android.jar").exists() && rootfs("opt/android-tools/aapt2").exists()
        "gradle" -> rootfs("opt/gradle/gradle-8.9/bin/gradle").exists()
        "ndk" -> rootfs("opt/android-sdk/ndk/28.2.13676358/source.properties").exists()
        "cmake" -> rootfs("usr/bin/cmake").exists() && rootfs("usr/bin/ninja").exists()
        "apklab" -> rootfs("opt/apklab/apktool.jar").exists() && rootfs("opt/apklab/jadx/bin/jadx").exists() &&
            rootfs("opt/android-tools/zipalign").exists()
        "python" -> rootfs("usr/bin/python3").exists()
        "node" -> rootfs("usr/bin/node").exists()
        else -> false
    }

    fun statusText(): String = buildString {
        appendLine("Linux lokal: " + if (LinuxEnv.isInstalled()) "terpasang" else "BELUM terpasang")
        components.forEach { appendLine("- ${it.title} (id=${it.id}): " + if (installed(it.id)) "terpasang" else "belum") }
    }
}
