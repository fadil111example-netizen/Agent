package com.nexus.agent.ui.studio

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexus.agent.ui.isDarkScheme

private val symbols = listOf("⇥", "{", "}", "(", ")", "[", "]", ";", "=", "\"", "'", "<", ">", "/", ".", ",", ":", "_", "+", "-", "*", "!", "&", "|", "?", "@", "$", "#")

@Composable
fun CodeEditor(doc: EditorDocument, fontSize: Int, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val colors = if (isDarkScheme()) DarkCode else LightCode
    val transformation = remember(doc.file.path, colors) { CodeTransformation(langOf(doc.file.name), colors) }
    val style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = fontSize.sp, lineHeight = (fontSize * 1.5f).sp, color = cs.onBackground)
    val vertical = rememberScrollState()
    val horizontal = rememberScrollState()
    val linePx = with(LocalDensity.current) { (fontSize * 1.5f).sp.toPx() }

    LaunchedEffect(doc.scrollTo, doc.page) {
        val line = doc.scrollTo ?: return@LaunchedEffect
        vertical.animateScrollTo(((line - 4) * linePx).toInt().coerceAtLeast(0))
        horizontal.scrollTo(0)
        doc.scrollTo = null
    }
    LaunchedEffect(doc.file.path, doc.page) { if (doc.scrollTo == null) vertical.scrollTo(0) }

    Column(modifier) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val minWidth = maxWidth
            Row(Modifier.fillMaxSize().verticalScroll(vertical)) {
                val count = doc.value.text.count { it == '\n' } + 1
                val first = doc.firstLineNumber
                val numbers = remember(count, first) { (first until first + count).joinToString("\n") }
                Text(
                    numbers,
                    style = style.copy(color = cs.onSurfaceVariant.copy(alpha = 0.5f), textAlign = TextAlign.End),
                    softWrap = false,
                    modifier = Modifier.background(cs.surfaceContainer).widthIn(min = 38.dp).padding(horizontal = 6.dp, vertical = 8.dp),
                )
                Row(Modifier.weight(1f).horizontalScroll(horizontal)) {
                    BasicTextField(
                        value = doc.value,
                        onValueChange = doc::edit,
                        textStyle = style,
                        cursorBrush = SolidColor(cs.primary),
                        visualTransformation = transformation,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.None,
                            autoCorrectEnabled = false,
                            keyboardType = KeyboardType.Ascii,
                        ),
                        modifier = Modifier.widthIn(min = minWidth - 50.dp).padding(start = 10.dp, end = 48.dp, top = 8.dp, bottom = 80.dp),
                    )
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().background(cs.surfaceContainerHigh).horizontalScroll(rememberScrollState()),
        ) {
            listOf("↶" to doc.canUndo, "↷" to doc.canRedo).forEach { (label, enabled) ->
                Text(
                    label,
                    style = style.copy(fontSize = 20.sp, textAlign = TextAlign.Center, color = if (enabled) cs.primary else cs.outline),
                    modifier = Modifier
                        .clickable(enabled = enabled, onClickLabel = if (label == "↶") "Urungkan" else "Ulangi") {
                            if (label == "↶") doc.undo() else doc.redo()
                        }
                        .widthIn(min = 44.dp)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                )
            }
            symbols.forEach { s ->
                Text(
                    s,
                    style = style.copy(fontSize = 16.sp, textAlign = TextAlign.Center),
                    modifier = Modifier
                        .clickable { doc.insert(if (s == "⇥") "    " else s) }
                        .widthIn(min = 40.dp)
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                )
            }
        }
    }
}
