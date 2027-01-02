package com.nexus.agent.studio.core

import java.io.File
import java.security.MessageDigest

/** Hasil penyimpanan dokumen. Konflik = berkas di disk berubah sejak terakhir dibaca editor. */
sealed class SaveOutcome {
    object Saved : SaveOutcome()
    data class Conflict(val diskText: String?) : SaveOutcome()
    data class Failed(val message: String) : SaveOutcome()
}

fun sha1(text: ByteArray): String = MessageDigest.getInstance("SHA-1").digest(text).joinToString("") { "%02x".format(it) }

object Paths {
    /** True bila [file] berada di dalam [root] (symlink & ".." sudah diselesaikan). */
    fun inside(root: File, file: File): Boolean {
        val base = root.canonicalFile.path.trimEnd(File.separatorChar) + File.separator
        return file.canonicalFile.path.startsWith(base)
    }

    /** Selesaikan path relatif di dalam root; lempar bila keluar dari root. */
    fun resolve(root: File, relative: String): File {
        require(relative.isNotBlank()) { "Nama tidak boleh kosong" }
        val f = File(root, relative)
        require(inside(root, f)) { "Lokasi di luar proyek: $relative" }
        return f
    }

    fun relative(root: File, file: File): String = file.absolutePath.removePrefix(root.absolutePath).trimStart('/')

    /** Petakan path lama ke baru setelah berkas/folder diganti nama atau dipindah. */
    fun remap(path: String, from: String, to: String): String = when {
        path == from -> to
        path.startsWith("$from/") -> to + path.substring(from.length)
        else -> path
    }

    fun atomicWrite(file: File, bytes: ByteArray) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, ".${file.name}.nxtmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(file)) {
            file.writeBytes(bytes)
            tmp.delete()
        }
    }
}

/**
 * Keadaan satu berkas teks terhadap disk. Teks editor selalu memakai "\n";
 * akhiran CRLF dikembalikan saat menyimpan. Konflik dideteksi lewat hash isi, bukan jam berkas.
 */
class TextDocument private constructor(file: File, var text: String, var crlf: Boolean, var baseHash: String) {
    var file: File = file
    private var stamp = file.lastModified()
    private var size = file.length()

    /** True bila isi di disk berbeda dari yang terakhir dibaca/ditulis editor. */
    fun changedOnDisk(): Boolean {
        if (!file.isFile) return true
        val m = file.lastModified()
        val s = file.length()
        // Jalur cepat: jam & ukuran sama dan jam tidak terlalu baru.
        if (m == stamp && s == size && System.currentTimeMillis() - m > 3000) return false
        val changed = sha1(file.readBytes()) != baseHash
        if (!changed) {
            stamp = m
            size = s
        }
        return changed
    }

    /** Pakai dasar lain (mis. dari draf lama) sehingga penyimpanan berikutnya memeriksa ulang isi disk. */
    fun rebase(hash: String) {
        baseHash = hash
        stamp = -1
    }

    fun diskText(): String? = if (file.isFile) runCatching { file.readText().replace("\r\n", "\n") }.getOrNull() else null

    /** Baca ulang dari disk dan jadikan dasar baru. */
    fun reload(): String {
        val bytes = file.readBytes()
        val raw = String(bytes, Charsets.UTF_8)
        crlf = raw.contains("\r\n")
        text = raw.replace("\r\n", "\n")
        baseHash = sha1(bytes)
        stamp = file.lastModified()
        size = file.length()
        return text
    }

    fun save(content: String, force: Boolean = false): SaveOutcome = try {
        if (!force && changedOnDisk()) {
            val disk = diskText()
            if (disk == content) {
                reload()
                SaveOutcome.Saved
            } else SaveOutcome.Conflict(disk)
        } else {
            val bytes = (if (crlf) content.replace("\n", "\r\n") else content).toByteArray(Charsets.UTF_8)
            Paths.atomicWrite(file, bytes)
            text = content
            baseHash = sha1(bytes)
            stamp = file.lastModified()
            size = file.length()
            SaveOutcome.Saved
        }
    } catch (e: Exception) {
        SaveOutcome.Failed(e.message ?: e.javaClass.simpleName)
    }

    companion object {
        const val MAX_BYTES = 8L * 1024 * 1024

        fun open(file: File): Result<TextDocument> = runCatching {
            require(file.isFile) { "Berkas tidak ditemukan" }
            require(file.length() <= MAX_BYTES) { "Berkas terlalu besar untuk editor (maks 8 MB)" }
            val bytes = file.readBytes()
            require(bytes.take(8000).none { it == 0.toByte() }) { "Berkas biner tidak bisa diedit sebagai teks" }
            val raw = String(bytes, Charsets.UTF_8)
            require(!raw.contains('\uFFFD')) { "Berkas bukan teks UTF-8; tidak dibuka agar isinya tidak rusak" }
            TextDocument(file, raw.replace("\r\n", "\n"), raw.contains("\r\n"), sha1(bytes))
        }
    }
}

/** Draf suntingan yang belum disimpan, agar tidak hilang bila proses dimatikan sistem. */
class DraftStore(private val dir: File) {
    data class Draft(val path: String, val baseHash: String, val text: String)

    private fun fileFor(path: String) = File(dir, sha1(path.toByteArray()) + ".draft")

    fun write(path: String, baseHash: String, text: String) {
        Paths.atomicWrite(fileFor(path), "$path\n$baseHash\n$text".toByteArray(Charsets.UTF_8))
    }

    fun read(path: String): Draft? = runCatching {
        val f = fileFor(path)
        if (!f.isFile) return null
        val parts = f.readText().split('\n', limit = 3)
        if (parts.size < 3 || parts[0] != path) null else Draft(parts[0], parts[1], parts[2])
    }.getOrNull()

    fun delete(path: String) {
        fileFor(path).delete()
    }
}
