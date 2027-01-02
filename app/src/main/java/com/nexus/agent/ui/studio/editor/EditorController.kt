package com.nexus.agent.ui.studio.editor

import com.nexus.agent.studio.core.CodeOps
import com.nexus.agent.studio.core.Lang
import io.github.rosemoe.sora.text.Content
import io.github.rosemoe.sora.widget.SelectionMovement

/** Jembatan perintah UI → editor yang sedang tampil. */
class EditorController {
    var view: NexusEditorView? = null

    val hasSelection: Boolean get() = view?.cursor?.isSelected == true

    fun selectedText(): String {
        val v = view ?: return ""
        val c = v.cursor
        return if (c.isSelected) v.text.substring(c.left, c.right) else ""
    }

    fun line(): Int = view?.cursor?.leftLine ?: 0
    fun column(): Int = view?.cursor?.leftColumn ?: 0

    fun goTo(line: Int, column: Int = 0) {
        val v = view ?: return
        val l = line.coerceIn(0, v.text.lineCount - 1)
        val col = column.coerceIn(0, v.text.getColumnCount(l))
        v.setSelection(l, col)
        v.ensurePositionVisible(l, col)
    }

    /** Pilih rentang berdasarkan offset karakter. */
    fun select(start: Int, end: Int) {
        val v = view ?: return
        val len = v.text.length
        val a = v.text.indexer.getCharPosition(start.coerceIn(0, len))
        val b = v.text.indexer.getCharPosition(end.coerceIn(0, len))
        v.setSelectionRegion(a.line, a.column, b.line, b.column)
        v.ensurePositionVisible(a.line, a.column)
    }

    fun offset(): Int = view?.cursor?.left ?: 0
    fun endOffset(): Int = view?.cursor?.right ?: 0

    fun insert(text: String) {
        val v = view ?: return
        if (!v.isEditable) return
        if (text == "\t") v.indentOrCommitTab() else v.commitText(text, false)
    }

    fun indent() = view?.indentSelection()
    fun unindent() = view?.unindentSelection()
    fun undo() {
        view?.takeIf { it.canUndo() }?.undo()
    }

    fun redo() {
        view?.takeIf { it.canRedo() }?.redo()
    }

    fun move(m: SelectionMovement) = view?.moveSelection(m)
    fun selectAll() = view?.selectAll()
    fun selectWord() = view?.selectCurrentWord()
    fun copy() = view?.copyText()
    fun paste() = view?.pasteText()
    fun cut() = view?.cutText()
    fun duplicateLine() = view?.duplicateLine()

    private fun selectedLines(v: NexusEditorView): IntRange {
        val c = v.cursor
        var last = c.rightLine
        if (last > c.leftLine && c.rightColumn == 0) last--
        return c.leftLine..last
    }

    private fun replaceLines(t: Content, range: IntRange, lines: List<String>) {
        t.replace(range.first, 0, range.last, t.getColumnCount(range.last), lines.joinToString("\n"))
    }

    private fun linesOf(t: Content, r: IntRange) = r.map { t.getLine(it).toString() }

    fun toggleComment(lang: Lang) {
        val v = view ?: return
        val r = selectedLines(v)
        replaceLines(v.text, r, CodeOps.toggleComment(linesOf(v.text, r), lang))
    }

    fun deleteLines() {
        val v = view ?: return
        val t = v.text
        val r = selectedLines(v)
        when {
            r.last < t.lineCount - 1 -> t.delete(r.first, 0, r.last + 1, 0)
            r.first > 0 -> t.delete(r.first - 1, t.getColumnCount(r.first - 1), r.last, t.getColumnCount(r.last))
            else -> t.delete(0, 0, r.last, t.getColumnCount(r.last))
        }
    }

    fun moveLines(down: Boolean) {
        val v = view ?: return
        val t = v.text
        val r = selectedLines(v)
        if (down && r.last >= t.lineCount - 1 || !down && r.first == 0) return
        val column = v.cursor.leftColumn
        val whole = if (down) r.first..r.last + 1 else r.first - 1..r.last
        val lines = linesOf(t, whole)
        val moved = if (down) listOf(lines.last()) + lines.dropLast(1) else lines.drop(1) + lines.first()
        replaceLines(t, whole, moved)
        goTo(r.first + if (down) 1 else -1, column)
    }

    /** Pilih blok { } terdekat yang melingkupi kursor. */
    fun selectBlock() {
        val v = view ?: return
        val s = v.text.toString()
        var depth = 0
        var open = v.cursor.left - 1
        while (open >= 0) {
            if (s[open] == '}') depth++
            else if (s[open] == '{') {
                if (depth == 0) break
                depth--
            }
            open--
        }
        if (open < 0) return
        var close = open + 1
        depth = 0
        while (close < s.length) {
            if (s[close] == '{') depth++
            else if (s[close] == '}') {
                if (depth == 0) break
                depth--
            }
            close++
        }
        select(open, (close + 1).coerceAtMost(s.length))
    }
}

/** Ganti seluruh isi tanpa memutus riwayat undo (satu langkah urungkan). */
fun Content.replaceAllText(text: String) {
    val last = lineCount - 1
    replace(0, 0, last, getColumnCount(last), text)
}
