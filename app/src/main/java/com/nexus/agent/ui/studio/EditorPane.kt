package com.nexus.agent.ui.studio

import android.graphics.Typeface
import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.nexus.agent.studio.EditorPrefs
import com.nexus.agent.studio.Problem
import com.nexus.agent.studio.StudioStore
import com.nexus.agent.ui.isDarkScheme
import com.nexus.agent.ui.studio.editor.EditorTheme
import com.nexus.agent.ui.studio.editor.EditorThemes
import com.nexus.agent.ui.studio.editor.NexusEditorView
import com.nexus.agent.ui.studio.editor.NexusLanguage
import com.nexus.agent.ui.studio.editor.NexusScheme
import com.nexus.agent.ui.studio.editor.Shortcut
import io.github.rosemoe.sora.event.SelectionChangeEvent
import io.github.rosemoe.sora.lang.diagnostic.DiagnosticRegion
import io.github.rosemoe.sora.lang.diagnostic.DiagnosticsContainer
import io.github.rosemoe.sora.widget.SelectionMovement

private class Holder {
    var shown: EditorTab? = null
    var lang: String = ""
    var theme: String = ""
    var prefs: EditorPrefs? = null
    var diagnosticsKey: Any? = null
}

private fun typeface(id: String): Typeface = when (id) {
    "serif" -> Typeface.create("serif-monospace", Typeface.NORMAL)
    "medium" -> Typeface.create("sans-serif-medium", Typeface.NORMAL)
    else -> Typeface.MONOSPACE
}

private fun remember(view: NexusEditorView, tab: EditorTab) {
    tab.line = view.cursor.leftLine
    tab.column = view.cursor.leftColumn
    tab.scrollY = view.offsetY
}

@Composable
fun EditorPane(
    vm: StudioViewModel,
    tab: EditorTab,
    prefs: EditorPrefs,
    problems: List<Problem>,
    bookmarks: List<Int>,
    onCursor: (Int, Int) -> Unit,
    onShortcut: (Shortcut) -> Unit,
    modifier: Modifier = Modifier,
) {
    val theme: EditorTheme = EditorThemes.of(prefs.theme, isDarkScheme())
    val holder = remember { Holder() }
    val mine = problems.filter { it.file == tab.path || it.file.endsWith("/" + vm.relative(tab.path)) }

    AndroidView(
        modifier = modifier.semantics { contentDescription = "Editor kode ${tab.name}" },
        factory = { context ->
            NexusEditorView(context).apply {
                setScalable(true)
                setPinLineNumber(true)
                setHighlightBracketPair(true)
                setBlockLineEnabled(true)
                setCursorAnimationEnabled(false)
                vm.editor.view = this
                subscribeEvent(SelectionChangeEvent::class.java) { _, _ -> onCursor(cursor.leftLine, cursor.leftColumn) }
            }
        },
        update = { view ->
            view.onShortcut = onShortcut
            vm.editor.view = view
            val old = holder.prefs
            if (old == null || old.fontSize != prefs.fontSize) view.setTextSize(prefs.fontSize.toFloat())
            if (old == null || old.font != prefs.font) {
                view.typefaceText = typeface(prefs.font)
                view.typefaceLineNumber = typeface(prefs.font)
            }
            // Hanya saat berubah: setter ini menata ulang seluruh teks.
            if (old == null || old.wordWrap != prefs.wordWrap) view.isWordwrap = prefs.wordWrap
            if (old == null || old.tabSize != prefs.tabSize) view.tabWidth = prefs.tabSize
            if (old == null || old.lineNumbers != prefs.lineNumbers) view.isLineNumberEnabled = prefs.lineNumbers
            if (holder.theme != theme.id) {
                view.colorScheme = NexusScheme(theme)
                holder.theme = theme.id
            }
            val switched = holder.shown !== tab
            val languageKey = tab.lang.name + prefs.tabSize
            if (switched) {
                holder.shown?.let { remember(view, it) }
                val line = tab.line
                val column = tab.column
                val scroll = tab.scrollY
                holder.shown = tab
                view.setText(tab.content, true, null)
                holder.diagnosticsKey = null
                view.post {
                    if (holder.shown !== tab) return@post
                    val l = line.coerceIn(0, view.text.lineCount - 1)
                    view.setSelection(l, column.coerceIn(0, view.text.getColumnCount(l)), false)
                    view.scroller.startScroll(view.offsetX, view.offsetY, -view.offsetX, scroll - view.offsetY, 0)
                    view.invalidate()
                    onCursor(l, view.cursor.leftColumn)
                }
            }
            if (switched || holder.lang != languageKey) {
                view.setEditorLanguage(NexusLanguage(tab.lang, prefs.tabSize, { vm.symbolNames }))
                holder.lang = languageKey
            }
            holder.prefs = prefs

            val key = listOf(tab.path, mine, bookmarks, tab.version)
            if (holder.diagnosticsKey != key) {
                holder.diagnosticsKey = key
                val text = view.text
                val container = DiagnosticsContainer()
                val marks = HashMap<Int, Int>()
                bookmarks.forEach { marks[it] = 0xFF38BDF8.toInt() }
                mine.forEach { p ->
                    val line = p.line - 1
                    if (line in 0 until text.lineCount) {
                        val start = text.getCharIndex(line, 0)
                        val length = text.getColumnCount(line)
                        marks[line] = if (p.warning) 0xFFF59E0B.toInt() else 0xFFEF4444.toInt()
                        if (length > 0) {
                            container.addDiagnostic(
                                DiagnosticRegion(
                                    start, start + length,
                                    if (p.warning) DiagnosticRegion.SEVERITY_WARNING else DiagnosticRegion.SEVERITY_ERROR,
                                ),
                            )
                        }
                    }
                }
                view.diagnostics = container
                view.marks = marks
            }
        },
        onRelease = { view ->
            holder.shown?.let { remember(view, it) }
            holder.shown = null
            // Simpan ukuran huruf hasil cubit-zoom.
            @Suppress("DEPRECATION")
            val zoomed = Math.round(view.textSizePx / view.resources.displayMetrics.scaledDensity)
            if (holder.prefs != null && zoomed != holder.prefs?.fontSize) StudioStore.prefs { it.copy(fontSize = zoomed.coerceIn(8, 28)) }
            // Lepaskan buffer tab agar view lama tidak tertahan sebagai pendengar.
            view.setText("")
            view.release()
            if (vm.editor.view === view) vm.editor.view = null
        },
    )

    LaunchedEffect(vm.pendingJump, tab) {
        val jump = vm.pendingJump ?: return@LaunchedEffect
        if (jump.first != tab.path) return@LaunchedEffect
        // Tunggu editor memasang buffer tab ini.
        kotlinx.coroutines.delay(120)
        vm.editor.goTo(jump.second - 1)
        vm.pendingJump = null
    }
}

/** Bilah simbol: simbol utama di depan; panah, urungkan, dan alat baris bisa digeser. */
@Composable
fun SymbolBar(vm: StudioViewModel, tab: EditorTab, haptics: Boolean) {
    val cs = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val e = vm.editor

    @Composable
    fun key(label: String, description: String, action: () -> Unit) {
        Box(
            Modifier
                .clickable(onClickLabel = description) {
                    if (haptics) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    action()
                }
                .semantics { contentDescription = description }
                .defaultMinSize(minWidth = 36.dp, minHeight = 40.dp)
                .padding(horizontal = 6.dp),
            contentAlignment = Alignment.Center,
        ) { Text(label, fontFamily = FontFamily.Monospace, fontSize = if (label.length > 2) 12.sp else 16.sp, color = cs.onSurface) }
    }

    val first = listOf("{", "}", "(", ")", ";", "=", ".", "\"", "<", ">")
    Row(Modifier.fillMaxWidth().background(cs.surfaceContainer).horizontalScroll(rememberScrollState())) {
        first.forEach { s -> key(s, "Sisipkan $s") { e.insert(s) } }
        key("⇥", "Tab") { e.insert("\t") }
        key("←", "Kursor kiri") { e.move(SelectionMovement.LEFT) }
        key("→", "Kursor kanan") { e.move(SelectionMovement.RIGHT) }
        key("↑", "Kursor atas") { e.move(SelectionMovement.UP) }
        key("↓", "Kursor bawah") { e.move(SelectionMovement.DOWN) }
        key("↶", "Urungkan") { e.undo() }
        key("↷", "Ulangi") { e.redo() }
        tab.lang.symbolBar.filter { it !in first && it != "⇥" }.forEach { s -> key(s, "Sisipkan $s") { e.insert(s) } }
        key("⇤", "Shift Tab, kurangi indentasi") { e.unindent() }
        key("Home", "Awal baris") { e.move(SelectionMovement.LINE_START) }
        key("End", "Akhir baris") { e.move(SelectionMovement.LINE_END) }
        key("//", "Komentari baris") { e.toggleComment(tab.lang) }
        key("Semua", "Pilih semua") { e.selectAll() }
        key("Kata", "Pilih kata") { e.selectWord() }
        key("Blok", "Pilih blok") { e.selectBlock() }
        key("Salin", "Salin") { e.copy() }
        key("Tempel", "Tempel") { e.paste() }
        key("Potong", "Potong") { e.cut() }
        key("Dupl", "Duplikat baris") { e.duplicateLine() }
        key("▲baris", "Pindahkan baris ke atas") { e.moveLines(false) }
        key("▼baris", "Pindahkan baris ke bawah") { e.moveLines(true) }
        key("✕baris", "Hapus baris") { e.deleteLines() }
    }
}
