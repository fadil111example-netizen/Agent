package com.nexus.agent.studio

import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.nexus.agent.Graph
import com.nexus.agent.studio.core.Paths
import com.nexus.agent.studio.core.sha1
import java.io.File

data class TrashItem(val dir: File, val original: String, val name: String, val time: Long)

data class Snapshot(val file: File, val time: Long, val size: Long)

/** Operasi file manager: salin, pindah, tempat sampah, riwayat lokal, impor, bagikan. Panggil dari Dispatchers.IO. */
object FileOps {
    const val TRASH = ".nexus-trash"

    fun uniqueName(dir: File, name: String): File {
        var target = File(dir, name)
        if (!target.exists()) return target
        val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
        var i = 2
        while (target.exists()) target = File(dir, name.substring(0, dot) + "-${i++}" + name.substring(dot))
        return target
    }

    fun paste(root: File, sources: List<File>, destDir: File, move: Boolean): List<Pair<File, File>> {
        require(destDir.isDirectory && (destDir.canonicalFile == root.canonicalFile || Paths.inside(root, destDir))) { "Tujuan di luar proyek" }
        return sources.map { src ->
            require(src.exists()) { "${src.name} sudah tidak ada" }
            require(destDir.canonicalFile != src.canonicalFile && !(src.isDirectory && Paths.inside(src, destDir))) {
                "Folder tidak bisa dipindah ke dalam dirinya sendiri"
            }
            if (move && src.parentFile?.canonicalFile == destDir.canonicalFile) return@map src to src
            val target = uniqueName(destDir, src.name)
            if (move) {
                if (!src.renameTo(target)) {
                    check(src.copyRecursively(target)) { "Gagal memindahkan ${src.name}" }
                    src.deleteRecursively()
                }
            } else check(src.copyRecursively(target)) { "Gagal menyalin ${src.name}" }
            src to target
        }
    }

    fun duplicate(file: File): File {
        val target = uniqueName(file.parentFile!!, file.name)
        check(file.copyRecursively(target)) { "Gagal menduplikat" }
        return target
    }

    // ------------------------------------------------------------------ tempat sampah

    fun trash(root: File, file: File) {
        require(Paths.inside(root, file)) { "Di luar proyek" }
        val slot = File(root, "$TRASH/${System.currentTimeMillis()}-${System.nanoTime() % 100000}")
        check(slot.mkdirs()) { "Tidak bisa membuat tempat sampah" }
        File(slot, "origin.txt").writeText(Paths.relative(root, file))
        val dest = File(slot, "data")
        if (!file.renameTo(dest)) {
            check(file.copyRecursively(dest)) { "Gagal memindahkan ke tempat sampah" }
            file.deleteRecursively()
        }
    }

    fun trashItems(root: File): List<TrashItem> = File(root, TRASH).listFiles().orEmpty().mapNotNull { slot ->
        val origin = File(slot, "origin.txt").takeIf { it.isFile }?.readText() ?: return@mapNotNull null
        TrashItem(slot, origin, origin.substringAfterLast('/'), slot.name.substringBefore('-').toLongOrNull() ?: 0)
    }.sortedByDescending { it.time }

    fun restore(root: File, item: TrashItem): File {
        val wanted = Paths.resolve(root, item.original)
        wanted.parentFile?.mkdirs()
        val target = uniqueName(wanted.parentFile!!, wanted.name)
        val data = File(item.dir, "data")
        if (!data.renameTo(target)) {
            check(data.copyRecursively(target)) { "Gagal memulihkan" }
        }
        item.dir.deleteRecursively()
        return target
    }

    fun emptyTrash(root: File) {
        File(root, TRASH).deleteRecursively()
    }

    // ------------------------------------------------------------------ riwayat lokal

    private fun historyDir(file: File) = File(Graph.app.filesDir, "studio/history/" + sha1(file.absolutePath.toByteArray()))

    /** Simpan isi lama sebelum ditimpa (maks 20 versi, berkas ≤ 1 MB). */
    fun remember(file: File) {
        if (!file.isFile || file.length() > 1_000_000) return
        val dir = historyDir(file).apply { mkdirs() }
        val old = dir.listFiles().orEmpty().sortedBy { it.name }
        val bytes = file.readBytes()
        if (old.lastOrNull()?.let { it.length() == bytes.size.toLong() && it.readBytes().contentEquals(bytes) } == true) return
        File(dir, System.currentTimeMillis().toString()).writeBytes(bytes)
        old.dropLast(19).forEach { it.delete() }
    }

    fun history(file: File): List<Snapshot> = historyDir(file).listFiles().orEmpty()
        .map { Snapshot(it, it.name.toLongOrNull() ?: 0, it.length()) }
        .sortedByDescending { it.time }

    // ------------------------------------------------------------------ impor, bagikan, info

    fun import(uris: List<Uri>, destDir: File): Int {
        var n = 0
        for (uri in uris) {
            val resolver = Graph.app.contentResolver
            val raw = runCatching {
                resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) it.getString(0) else null
                }
            }.getOrNull() ?: "impor-$n"
            val name = raw.substringAfterLast('/').replace('\\', '_').takeIf { it != "." && it != ".." && it.isNotBlank() } ?: "impor-$n"
            val target = uniqueName(destDir, name)
            resolver.openInputStream(uri).use { input ->
                requireNotNull(input) { "Berkas tidak bisa dibuka" }
                target.outputStream().use { input.copyTo(it) }
            }
            n++
        }
        return n
    }

    fun share(file: File) {
        val ctx = Graph.app
        require(file.isFile) { "Hanya berkas yang bisa dibagikan" }
        require(file.length() <= 200L * 1024 * 1024) { "Berkas terlalu besar untuk dibagikan" }
        val copy = File(ctx.cacheDir, "apk/share/${file.name}").apply { parentFile?.mkdirs() }
        file.copyTo(copy, overwrite = true)
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", copy)
        val send = Intent(Intent.ACTION_SEND).setType("*/*").putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(send, "Bagikan ${file.name}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun size(file: File): Pair<Long, Int> {
        if (file.isFile) return file.length() to 1
        var bytes = 0L
        var count = 0
        file.walkTopDown().onEnter { it == file || it.canonicalFile == it.absoluteFile || it.name != "node_modules" }
            .filter { it.isFile }.take(50_000).forEach {
                bytes += it.length()
                count++
            }
        return bytes to count
    }

    fun humanSize(bytes: Long): String = when {
        bytes >= 1L shl 30 -> "%.1f GB".format(bytes / (1L shl 30).toDouble())
        bytes >= 1L shl 20 -> "%.1f MB".format(bytes / (1L shl 20).toDouble())
        bytes >= 1024 -> "%.0f KB".format(bytes / 1024.0)
        else -> "$bytes B"
    }
}
