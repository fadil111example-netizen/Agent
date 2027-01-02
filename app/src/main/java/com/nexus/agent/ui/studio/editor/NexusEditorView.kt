package com.nexus.agent.ui.studio.editor

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.KeyEvent
import io.github.rosemoe.sora.widget.CodeEditor
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme

data class EditorTheme(
    val id: String,
    val title: String,
    val dark: Boolean,
    val bg: Long,
    val text: Long,
    val gutter: Long,
    val lineNumber: Long,
    val currentLine: Long,
    val selection: Long,
    val cursor: Long,
    val keyword: Long,
    val string: Long,
    val comment: Long,
    val number: Long,
    val type: Long,
    val function: Long,
    val tag: Long,
    val attr: Long,
)

object EditorThemes {
    val all = listOf(
        EditorTheme("dark", "Gelap", true, 0xFF0F1119, 0xFFE4E6F0, 0xFF151824, 0xFF5C6278, 0xFF191C29, 0x55818CF8, 0xFFF9A8D4,
            0xFFC792EA, 0xFFC3E88D, 0xFF6B7394, 0xFFF78C6C, 0xFF7FDBFF, 0xFF82AAFF, 0xFFFF7A93, 0xFFFFCB6B),
        EditorTheme("amoled", "AMOLED", true, 0xFF000000, 0xFFEAEBF3, 0xFF050507, 0xFF50556A, 0xFF101116, 0x55818CF8, 0xFFF9A8D4,
            0xFFC792EA, 0xFFC3E88D, 0xFF666E8C, 0xFFF78C6C, 0xFF7FDBFF, 0xFF82AAFF, 0xFFFF7A93, 0xFFFFCB6B),
        EditorTheme("light", "Terang", false, 0xFFFCFCFE, 0xFF1D2030, 0xFFF0F1F6, 0xFF9298AC, 0xFFF1F3FA, 0x406366F1, 0xFFC2185B,
            0xFF7C3AED, 0xFF15803D, 0xFF7A8194, 0xFFC2410C, 0xFF0369A1, 0xFF1D4ED8, 0xFFBE123C, 0xFF92400E),
        EditorTheme("contrast", "Kontras tinggi", true, 0xFF000000, 0xFFFFFFFF, 0xFF000000, 0xFFBBBBBB, 0xFF1F1F1F, 0x8800B7FF, 0xFFFFFF00,
            0xFFFF80FF, 0xFF7CFF7C, 0xFFB8B8B8, 0xFFFFB347, 0xFF66E0FF, 0xFF8FB8FF, 0xFFFF7070, 0xFFFFE066),
    )

    fun of(id: String, systemDark: Boolean): EditorTheme =
        all.firstOrNull { it.id == id } ?: all.first { it.id == if (systemDark) "amoled" else "light" }
}

class NexusScheme(t: EditorTheme) : EditorColorScheme(t.dark) {
    init {
        fun set(id: Int, c: Long) = setColor(id, c.toInt())
        set(WHOLE_BACKGROUND, t.bg)
        set(TEXT_NORMAL, t.text)
        set(LINE_NUMBER_BACKGROUND, t.gutter)
        set(LINE_NUMBER, t.lineNumber)
        set(LINE_NUMBER_CURRENT, t.text)
        set(LINE_DIVIDER, t.gutter)
        set(CURRENT_LINE, t.currentLine)
        set(SELECTED_TEXT_BACKGROUND, t.selection)
        set(SELECTION_INSERT, t.cursor)
        set(SELECTION_HANDLE, t.cursor)
        set(KEYWORD, t.keyword)
        set(LITERAL, t.string)
        set(COMMENT, t.comment)
        set(ATTRIBUTE_VALUE, t.number)
        set(IDENTIFIER_NAME, t.type)
        set(FUNCTION_NAME, t.function)
        set(ANNOTATION, t.attr)
        set(HTML_TAG, t.tag)
        set(ATTRIBUTE_NAME, t.attr)
        set(OPERATOR, t.text)
        set(COMPLETION_WND_BACKGROUND, t.gutter)
        set(COMPLETION_WND_TEXT_PRIMARY, t.text)
        set(COMPLETION_WND_TEXT_SECONDARY, t.lineNumber)
        set(COMPLETION_WND_ITEM_CURRENT, t.currentLine)
        set(BLOCK_LINE, t.currentLine)
        set(BLOCK_LINE_CURRENT, t.lineNumber)
        set(PROBLEM_ERROR, 0xFFEF4444)
        set(PROBLEM_WARNING, 0xFFF59E0B)
        set(HIGHLIGHTED_DELIMITERS_FOREGROUND, t.cursor)
    }
}

enum class Shortcut { SAVE, UNDO, REDO, FIND, OPEN_FILE, COMMENT, SEARCH_PROJECT, PALETTE, DUPLICATE }

/** Editor sora dengan pintasan keyboard fisik dan titik penanda di gutter. */
@SuppressLint("ViewConstructor")
class NexusEditorView(context: Context) : CodeEditor(context) {
    var onShortcut: ((Shortcut) -> Unit)? = null

    /** baris (0-based) → warna penanda. */
    var marks: Map<Int, Int> = emptyMap()
        set(value) {
            field = value
            invalidate()
        }

    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (marks.isEmpty()) return
        val lines = text.lineCount
        val radius = 3.2f * resources.displayMetrics.density
        for ((line, color) in marks) {
            if (line < 0 || line >= lines) continue
            val y = getCharOffsetY(line, 0) - rowHeight / 2f
            if (y < -rowHeight || y > height + rowHeight) continue
            dot.color = color
            canvas.drawCircle(radius + 1f, y, radius, dot)
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (event.isCtrlPressed) {
            val shift = event.isShiftPressed
            val s = when (keyCode) {
                KeyEvent.KEYCODE_S -> Shortcut.SAVE
                KeyEvent.KEYCODE_Z -> if (shift) Shortcut.REDO else Shortcut.UNDO
                KeyEvent.KEYCODE_Y -> Shortcut.REDO
                KeyEvent.KEYCODE_F -> if (shift) Shortcut.SEARCH_PROJECT else Shortcut.FIND
                KeyEvent.KEYCODE_P -> if (shift) Shortcut.PALETTE else Shortcut.OPEN_FILE
                KeyEvent.KEYCODE_SLASH -> Shortcut.COMMENT
                KeyEvent.KEYCODE_D -> Shortcut.DUPLICATE
                else -> null
            }
            if (s != null) {
                onShortcut?.invoke(s)
                return true
            }
        }
        if (keyCode == KeyEvent.KEYCODE_TAB && isEditable) {
            if (event.isShiftPressed) unindentSelection() else indentOrCommitTab()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }
}
