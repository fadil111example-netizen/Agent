package com.nexus.agent.studio

import com.nexus.agent.studio.core.Diff
import com.nexus.agent.studio.core.Hunk
import com.nexus.agent.studio.core.Paths
import com.nexus.agent.studio.core.Search
import java.io.File

data class ReviewFile(val path: String, val before: String?, val after: String?, val hunks: List<Hunk>) {
    val kind get() = when {
        before == null -> "baru"
        after == null -> "dihapus"
        else -> "diubah"
    }
}

/**
 * Salinan berkas teks proyek sebelum AI bekerja, untuk diff, terima/tolak per blok, dan rollback.
 * Disimpan di penyimpanan privat sehingga tetap ada setelah proses dimatikan.
 */
class Checkpoint(private val root: File, private val dir: File) {
    val exists get() = File(dir, "index.txt").isFile

    private fun currentFiles(): List<File> {
        var total = 0L
        return Search.projectFiles(root, 600_000).take(4000).filter {
            total += it.length()
            total <= 30_000_000
        }.toList()
    }

    private fun read(f: File): String? = runCatching { f.readText() }.getOrNull()?.takeIf { '\u0000' !in it && '\uFFFD' !in it }

    fun create() {
        dir.deleteRecursively()
        val files = File(dir, "files")
        val index = StringBuilder()
        val saved = HashSet<String>()
        for (f in currentFiles()) {
            if (read(f) == null) continue
            val rel = Paths.relative(root, f)
            saved += rel
            val copy = File(files, rel)
            copy.parentFile?.mkdirs()
            f.copyTo(copy, overwrite = true)
            index.appendLine(rel)
        }
        dir.mkdirs()
        File(dir, "index.txt").writeText(index.toString())
        // Berkas yang sudah ada tetapi tidak disalin (besar/biner) tidak boleh dianggap "baru" lalu terhapus.
        val skipped = Search.projectFiles(root, Long.MAX_VALUE).map { Paths.relative(root, it) }.filter { it !in saved }
        File(dir, "skipped.txt").writeText(skipped.joinToString("\n"))
    }

    /** Keputusan untuk satu berkas sudah diambil: isi sekarang menjadi dasar baru. */
    private fun settle(path: String) {
        val index = File(dir, "index.txt")
        val entries = index.readLines().filter { it.isNotEmpty() && it != path }.toMutableList()
        val current = File(root, path)
        val copy = File(dir, "files/$path")
        if (current.isFile) {
            copy.parentFile?.mkdirs()
            current.copyTo(copy, overwrite = true)
            entries += path
        } else copy.delete()
        index.writeText(entries.joinToString("\n", postfix = "\n"))
    }

    fun changes(): List<ReviewFile> {
        if (!exists) return emptyList()
        val saved = File(dir, "index.txt").readLines().filter { it.isNotEmpty() }.toSet()
        val skipped = File(dir, "skipped.txt").takeIf { it.isFile }?.readLines()?.toSet().orEmpty()
        val now = currentFiles().filterNot { Paths.relative(root, it) in skipped }.associateBy { Paths.relative(root, it) }
        val out = mutableListOf<ReviewFile>()
        for (rel in (saved + now.keys).sorted()) {
            val before = if (rel in saved) read(File(dir, "files/$rel")) else null
            val file = File(root, rel)
            // Berkas yang sekarang terlalu besar tetap dibandingkan bila sebelumnya tercatat.
            val after = if (file.isFile) read(file) else null
            if (before == null && (after == null || rel in saved)) continue
            if (before == after) continue
            out += ReviewFile(rel, before, after, Diff.hunks(before.orEmpty(), after.orEmpty()))
        }
        return out
    }

    /** Pertahankan hanya blok di [accepted]; sisanya kembali ke isi checkpoint. */
    fun apply(change: ReviewFile, accepted: Set<Int>) {
        val file = Paths.resolve(root, change.path)
        val current = if (file.isFile) file.readText() else null
        val all = accepted.size == change.hunks.size && accepted.isNotEmpty()
        if (!all) {
            // Jangan menimpa suntingan yang dibuat setelah daftar ini dimuat.
            check(current == change.after) { "${change.path} sudah berubah lagi; muat ulang daftar perubahan" }
            runCatching { FileOps.remember(file) }
            when {
                change.before == null -> if (accepted.isEmpty()) file.delete()
                change.after == null -> if (accepted.isEmpty()) Paths.atomicWrite(file, change.before.toByteArray())
                accepted.isEmpty() -> Paths.atomicWrite(file, change.before.toByteArray())
                else -> Paths.atomicWrite(file, Diff.apply(change.before, change.hunks, accepted).toByteArray())
            }
        }
        settle(change.path)
    }

    fun rollback(): Int {
        val list = changes()
        list.forEach { apply(it, emptySet()) }
        return list.size
    }

    fun discard() {
        dir.deleteRecursively()
    }
}
