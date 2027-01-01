package com.nexus.agent.ui.studio

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import java.io.File

/**
 * Isi satu berkas yang sedang diedit. Berkas besar dibagi per halaman agar editor tetap lancar;
 * penyimpanan selalu menulis seluruh berkas (atomik) dengan gaya akhir baris aslinya.
 */
class EditorDocument private constructor(
    val file: File,
    private val lines: MutableList<String>,
    private val crlf: Boolean,
) {
    var page by mutableIntStateOf(0)
        private set
    var value by mutableStateOf(TextFieldValue(""))
        private set
    var dirty by mutableStateOf(false)
        private set
    var pageCount by mutableIntStateOf(1)
        private set
    /** Baris (0-based, relatif halaman) yang perlu digulir ke layar. */
    var scrollTo by mutableStateOf<Int?>(null)

    private var pageLines = 0
    private val undoStack = ArrayDeque<TextFieldValue>()
    private val redoStack = ArrayDeque<TextFieldValue>()
    private var lastSnapshot = 0L
    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set
    private var diskStamp = file.lastModified()

    val firstLineNumber: Int get() = page * PAGE + 1

    init {
        loadPage(0)
    }

    private fun loadPage(p: Int) {
        pageCount = ((lines.size + PAGE - 1) / PAGE).coerceAtLeast(1)
        page = p.coerceIn(0, pageCount - 1)
        val from = page * PAGE
        val slice = lines.subList(from, minOf(from + PAGE, lines.size))
        pageLines = slice.size
        value = TextFieldValue(slice.joinToString("\n"))
        undoStack.clear()
        redoStack.clear()
        flags()
    }

    /** Gabungkan isi halaman aktif kembali ke daftar baris. */
    private fun commit() {
        val from = page * PAGE
        val slice = lines.subList(from, minOf(from + pageLines, lines.size))
        val fresh = value.text.split('\n')
        slice.clear()
        lines.addAll(from, fresh)
        pageLines = fresh.size
    }

    fun goToPage(p: Int) {
        commit()
        loadPage(p)
    }

    fun fullText(): String {
        commit()
        pageCount = ((lines.size + PAGE - 1) / PAGE).coerceAtLeast(1)
        return lines.joinToString("\n")
    }

    private fun flags() {
        canUndo = undoStack.isNotEmpty()
        canRedo = redoStack.isNotEmpty()
    }

    fun edit(next: TextFieldValue) {
        var v = next
        val old = value
        if (v.text != old.text) {
            v = autoIndent(old, v)
            val now = System.currentTimeMillis()
            if (now - lastSnapshot > 700 || undoStack.isEmpty()) {
                undoStack.addLast(old)
                if (undoStack.size > 80) undoStack.removeFirst()
            }
            lastSnapshot = now
            redoStack.clear()
            dirty = true
        }
        value = v
        flags()
    }

    private fun autoIndent(old: TextFieldValue, new: TextFieldValue): TextFieldValue {
        val cursor = new.selection.start
        if (new.text.length != old.text.length + 1 || cursor < 1 || new.text[cursor - 1] != '\n') return new
        val prevStart = new.text.lastIndexOf('\n', cursor - 2) + 1
        val prev = new.text.substring(prevStart, cursor - 1)
        var indent = prev.takeWhile { it == ' ' || it == '\t' }
        if (prev.trimEnd().endsWith("{") || prev.trimEnd().endsWith("(") || prev.trimEnd().endsWith(":") && file.name.endsWith(".py")) indent += "    "
        if (indent.isEmpty()) return new
        return TextFieldValue(new.text.substring(0, cursor) + indent + new.text.substring(cursor), TextRange(cursor + indent.length))
    }

    fun insert(s: String) {
        val v = value
        val a = v.selection.min
        val b = v.selection.max
        lastSnapshot = 0
        edit(TextFieldValue(v.text.substring(0, a) + s + v.text.substring(b), TextRange(a + s.length)))
    }

    fun undo() {
        val prev = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(value)
        value = prev
        dirty = true
        lastSnapshot = 0
        flags()
    }

    fun redo() {
        val next = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(value)
        value = next
        dirty = true
        flags()
    }

    fun goToLine(line: Int) {
        val index = (line - 1).coerceIn(0, (lines.size - 1).coerceAtLeast(0))
        if (index / PAGE != page) goToPage(index / PAGE)
        val local = index - page * PAGE
        var offset = 0
        val t = value.text
        repeat(local) {
            val n = t.indexOf('\n', offset)
            if (n >= 0) offset = n + 1
        }
        val end = t.indexOf('\n', offset).let { if (it < 0) t.length else it }
        value = value.copy(selection = TextRange(offset, end))
        scrollTo = local
    }

    /** Cari maju dari posisi kursor (melingkar, lintas halaman). */
    fun find(query: String): Boolean {
        if (query.isEmpty()) return false
        commit()
        val startLine = page * PAGE + value.text.substring(0, value.selection.min).count { it == '\n' }
        var at = value.text.indexOf(query, value.selection.max, ignoreCase = true)
        if (at < 0) {
            val other = (1..lines.size).asSequence()
                .map { (startLine + it) % lines.size }
                .firstOrNull { it / PAGE != page && lines[it].contains(query, ignoreCase = true) }
            if (other != null) {
                loadPage(other / PAGE)
                at = lines.subList(page * PAGE, other).sumOf { it.length + 1 } + lines[other].indexOf(query, ignoreCase = true)
            } else {
                at = value.text.indexOf(query, ignoreCase = true)
            }
        }
        if (at < 0) return false
        value = value.copy(selection = TextRange(at, at + query.length))
        scrollTo = value.text.substring(0, at).count { it == '\n' }
        return true
    }

    fun replaceAll(query: String, replacement: String): Int {
        if (query.isEmpty()) return 0
        val all = fullText()
        val count = Regex(Regex.escape(query), RegexOption.IGNORE_CASE).findAll(all).count()
        if (count > 0) {
            val updated = all.replace(query, replacement, ignoreCase = true)
            lines.clear()
            lines.addAll(updated.split('\n'))
            loadPage(page)
            dirty = true
        }
        return count
    }

    fun save(): Result<Unit> = runCatching {
        if (!dirty) return@runCatching
        var text = fullText()
        if (crlf) text = text.replace("\n", "\r\n")
        val tmp = File(file.parentFile, ".${file.name}.nxtmp")
        tmp.writeText(text)
        if (!tmp.renameTo(file)) {
            file.writeText(text)
            tmp.delete()
        }
        diskStamp = file.lastModified()
        dirty = false
    }

    /** Muat ulang bila berkas diubah pihak lain (mis. agen AI) dan tidak ada suntingan tertunda. */
    fun refreshFromDisk() {
        if (dirty || !file.isFile || file.lastModified() == diskStamp) return
        runCatching {
            val text = file.readText().replace("\r\n", "\n")
            lines.clear()
            lines.addAll(text.split('\n'))
            diskStamp = file.lastModified()
            loadPage(page)
        }
    }

    companion object {
        const val PAGE = 700
        private const val MAX_BYTES = 6L * 1024 * 1024

        fun open(file: File): Result<EditorDocument> = runCatching {
            require(file.isFile) { "Berkas tidak ditemukan" }
            require(file.length() <= MAX_BYTES) { "Berkas terlalu besar untuk editor (maks 6 MB)" }
            val bytes = file.readBytes()
            require(bytes.take(8000).none { it == 0.toByte() }) { "Berkas biner tidak bisa diedit sebagai teks" }
            val text = String(bytes, Charsets.UTF_8)
            require(!text.contains('\uFFFD')) { "Berkas bukan teks UTF-8; tidak dibuka agar isinya tidak rusak" }
            val crlf = text.contains("\r\n")
            val clean = if (crlf) text.replace("\r\n", "\n") else text
            require(clean.split('\n', limit = 2000).none { it.length > 20_000 }) { "Baris terlalu panjang untuk editor" }
            EditorDocument(file, clean.split('\n').toMutableList(), crlf)
        }
    }
}
