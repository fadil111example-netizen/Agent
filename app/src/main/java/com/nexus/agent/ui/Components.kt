package com.nexus.agent.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

fun copyToClipboard(ctx: Context, text: String, label: String = "Nexus") {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

// ------------------------------------------------------------------ kartu & header

/** Kartu dasar: sudut 20dp, garis tipis, tanpa elevasi (ringan saat scroll). */
@Composable
fun NxCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    if (onClick == null) {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            color = cs.surfaceContainer.copy(alpha = 0.94f),
            border = BorderStroke(1.dp, cs.outlineVariant),
            content = content,
        )
    } else {
        Surface(
            onClick = onClick,
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            color = cs.surfaceContainer,
            border = BorderStroke(1.dp, cs.outlineVariant),
            content = content,
        )
    }
}

/** Header halaman yang ringkas: ikon gradasi, judul, subjudul, dan aksi di kanan. */
@Composable
fun ScreenHeader(
    title: String,
    subtitle: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(brandBrush()),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = cs.onPrimary, modifier = Modifier.size(22.dp)) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp), content = actions)
    }
}

@Composable
fun SectionTitle(text: String, icon: ImageVector? = null, modifier: Modifier = Modifier) {
    Row(modifier.padding(start = 4.dp, top = 10.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.1.sp,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
fun IconBadge(icon: ImageVector, modifier: Modifier = Modifier, size: Int = 38) {
    Box(
        modifier
            .size(size.dp)
            .clip(RoundedCornerShape((size * 0.34f).dp))
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size((size * 0.52f).dp))
    }
}

/** Label kecil berbentuk kapsul. */
@Composable
fun Tag(
    text: String,
    modifier: Modifier = Modifier,
    container: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    content: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    icon: ImageVector? = null,
) {
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(container)
            .padding(horizontal = 9.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = content, modifier = Modifier.size(12.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(text, style = MaterialTheme.typography.labelSmall, color = content, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    icon: ImageVector,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(icon)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(10.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
fun StatusDot(status: String, modifier: Modifier = Modifier) {
    val color = when (status) {
        "ok" -> NxColors.Ok
        "error" -> NxColors.Danger
        "checking" -> NxColors.Warn
        else -> MaterialTheme.colorScheme.outline
    }
    val alpha = if (status == "checking") {
        val t = rememberInfiniteTransition(label = "dot")
        t.animateFloat(0.3f, 1f, infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "a").value
    } else 1f
    Box(modifier.size(10.dp).alpha(alpha).clip(CircleShape).background(color))
}

// ------------------------------------------------------------------ input

@Composable
fun NxTextField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else 8,
    secret: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    mono: Boolean = false,
) {
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        placeholder = if (placeholder.isNotEmpty()) ({ Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) }) else null,
        singleLine = singleLine,
        minLines = minLines,
        maxLines = maxLines,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        visualTransformation = if (secret && !visible) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = if (secret) KeyboardType.Password else keyboardType),
        textStyle = if (mono) MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace) else MaterialTheme.typography.bodyLarge,
        trailingIcon = if (secret) ({
            IconButton(onClick = { visible = !visible }) {
                Icon(if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, null)
            }
        }) else null,
    )
}

/**
 * Pilihan segmented: tiap opsi berbagi lebar sama sehingga selalu muat di layar
 * (tanpa scroll horizontal) pada ukuran HP apa pun.
 */
@Composable
fun SegmentedChoice(
    options: List<Pair<String, String>>,
    selected: String,
    modifier: Modifier = Modifier,
    onSelect: (String) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(cs.surfaceContainerHighest.copy(alpha = 0.7f))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        options.forEach { (value, label) ->
            val on = value == selected
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(11.dp))
                    .background(if (on) cs.primary else Color.Transparent)
                    .clickable { onSelect(value) }
                    .padding(vertical = 8.dp, horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                    color = if (on) cs.onPrimary else cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** Kompatibilitas: pilihan opsi dengan tampilan segmented. */
@Composable
fun ChipRow(options: List<Pair<String, String>>, selected: String, modifier: Modifier = Modifier, onSelect: (String) -> Unit) {
    SegmentedChoice(options, selected, modifier, onSelect)
}

@Composable
fun EmptyState(icon: ImageVector, title: String, subtitle: String, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp, vertical = 26.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(cs.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = cs.primary, modifier = Modifier.size(30.dp))
        }
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(
            subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = cs.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun TypingDots(modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "typing")
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(3) { i ->
            val a = t.animateFloat(
                0.25f, 1f,
                infiniteRepeatable(tween(520, delayMillis = i * 160), RepeatMode.Reverse),
                label = "d$i",
            )
            Box(
                Modifier
                    .size(7.dp)
                    .graphicsLayer { alpha = a.value }
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
            )
        }
    }
}

@Composable
fun CopyableCommand(label: String, command: String, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(cs.surfaceContainerHighest.copy(alpha = 0.8f))
                .padding(start = 12.dp, top = 2.dp, bottom = 2.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                command,
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                softWrap = false,
            )
            IconButton(onClick = { copyToClipboard(ctx, command) }) {
                Icon(Icons.Rounded.ContentCopy, "Salin", modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
fun FlowChips(items: List<String>, onClick: (String) -> Unit, selected: String? = null) {
    val cs = MaterialTheme.colorScheme
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach { item ->
            val on = item == selected
            Box(
                Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (on) cs.primary else cs.surfaceContainerHighest.copy(alpha = 0.8f))
                    .clickable { onClick(item) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Text(
                    item,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (on) cs.onPrimary else cs.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

// ------------------------------------------------------------------ sheet

/**
 * Lembar bawah standar untuk semua formulir: header, isi yang bisa di-scroll, dan footer tetap.
 * Tidak pernah melebihi tinggi layar dan ikut naik saat keyboard muncul.
 */
@Composable
fun NxSheet(
    onDismiss: () -> Unit,
    title: String,
    subtitle: String = "",
    icon: ImageVector? = null,
    footer: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = cs.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(Modifier.fillMaxWidth().imePadding()) {
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 2.dp)) {
                    if (icon != null) {
                        IconBadge(icon, size = 40)
                        Spacer(Modifier.width(12.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.titleLarge)
                        if (subtitle.isNotBlank()) {
                            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        }
                    }
                }
                content()
                Spacer(Modifier.height(4.dp))
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
            ) { footer?.invoke() ?: Spacer(Modifier.height(6.dp)) }
        }
    }
}

// ------------------------------------------------------------------ util performa

/**
 * Meredam pembaruan teks yang sangat cepat (streaming token) agar parsing markdown
 * dan layout tidak dijalankan di setiap token. Saat [active] false teks langsung final.
 */
@Composable
fun throttledText(text: String, active: Boolean, intervalMs: Long = 90): String {
    var shown by remember { mutableStateOf(text) }
    val latest by rememberUpdatedState(text)
    LaunchedEffect(active) {
        if (active) {
            while (true) {
                delay(intervalMs)
                if (shown != latest) shown = latest
            }
        } else {
            shown = latest
        }
    }
    return if (active) shown else text
}

// ------------------------------------------------------------------ Markdown

sealed interface MdBlock {
    data class Code(val lang: String, val code: String) : MdBlock
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Para(val text: String) : MdBlock
    data class Item(val marker: String, val text: String, val indent: Int) : MdBlock
    data class Quote(val text: String) : MdBlock
    data object Rule : MdBlock
}

private val headingRe = Regex("^(#{1,4})\\s+(.*)$")
private val bulletRe = Regex("^(\\s*)[-*•]\\s+(.*)$")
private val numberedRe = Regex("^(\\s*)(\\d+)[.)]\\s+(.*)$")
private val ruleRe = Regex("^(-{3,}|\\*{3,}|_{3,})$")

fun parseMarkdown(src: String): List<MdBlock> {
    val out = mutableListOf<MdBlock>()
    val para = StringBuilder()
    fun flush() {
        if (para.isNotBlank()) out += MdBlock.Para(para.toString().trim())
        para.clear()
    }
    var inCode = false
    var lang = ""
    val code = StringBuilder()
    for (line in src.lines()) {
        val t = line.trimStart()
        if (t.startsWith("```")) {
            if (inCode) {
                out += MdBlock.Code(lang, code.toString().trimEnd('\n'))
                code.clear()
                inCode = false
            } else {
                flush()
                inCode = true
                lang = t.removePrefix("```").trim()
            }
            continue
        }
        if (inCode) {
            code.append(line).append('\n')
            continue
        }
        val h = headingRe.find(line)
        val b = bulletRe.find(line)
        val n = numberedRe.find(line)
        when {
            line.isBlank() -> flush()
            h != null -> {
                flush()
                out += MdBlock.Heading(h.groupValues[1].length, h.groupValues[2])
            }
            ruleRe.matches(line.trim()) -> {
                flush()
                out += MdBlock.Rule
            }
            b != null -> {
                flush()
                out += MdBlock.Item("•", b.groupValues[2], b.groupValues[1].length / 2)
            }
            n != null -> {
                flush()
                out += MdBlock.Item(n.groupValues[2] + ".", n.groupValues[3], n.groupValues[1].length / 2)
            }
            t.startsWith(">") -> {
                flush()
                out += MdBlock.Quote(t.removePrefix(">").trim())
            }
            else -> {
                if (para.isNotEmpty()) para.append('\n')
                para.append(line)
            }
        }
    }
    if (inCode) out += MdBlock.Code(lang, code.toString().trimEnd('\n'))
    flush()
    return out
}

private val inlineRe = Regex("(\\*\\*(.+?)\\*\\*)|(`([^`\\n]+)`)|(\\*(?!\\s)([^*\\n]+?)(?<!\\s)\\*)|(\\[([^\\]]+)]\\(([^)]+)\\))")

fun inlineMarkdown(text: String, codeBg: Color, link: Color): AnnotatedString = buildAnnotatedString {
    var last = 0
    for (m in inlineRe.findAll(text)) {
        append(text.substring(last, m.range.first))
        when {
            m.groups[2] != null -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(m.groupValues[2]) }
            m.groups[4] != null -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg, fontSize = 13.sp)) {
                append(" " + m.groupValues[4] + " ")
            }
            m.groups[6] != null -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(m.groupValues[6]) }
            else -> withStyle(SpanStyle(color = link, fontWeight = FontWeight.Medium)) { append(m.groupValues[8]) }
        }
        last = m.range.last + 1
    }
    append(text.substring(last))
}

@Composable
fun CodeBlock(lang: String, code: String) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(cs.surfaceContainerHighest.copy(alpha = 0.55f)),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(cs.surfaceContainerHighest)
                .padding(start = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                lang.ifBlank { "kode" },
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { copyToClipboard(ctx, code) }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.ContentCopy, "Salin", modifier = Modifier.size(15.dp))
            }
        }
        Text(
            code,
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(12.dp),
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, lineHeight = 18.sp),
            softWrap = false,
        )
    }
}

/**
 * Render markdown. Parsing di-cache per teks; saat [streaming] teks diperbarui paling cepat
 * ±11x/detik supaya scroll dan input tetap mulus.
 */
@Composable
fun MarkdownText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
    streaming: Boolean = false,
) {
    val shown = throttledText(text, streaming)
    val blocks = remember(shown) { parseMarkdown(shown) }
    val cs = MaterialTheme.colorScheme
    val codeBg = cs.surfaceContainerHighest
    val link = cs.primary
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        blocks.forEach { b ->
            when (b) {
                is MdBlock.Code -> CodeBlock(b.lang, b.code)
                is MdBlock.Heading -> Text(
                    remember(b.text, codeBg, link) { inlineMarkdown(b.text, codeBg, link) },
                    style = when (b.level) {
                        1 -> MaterialTheme.typography.titleLarge
                        2 -> MaterialTheme.typography.titleMedium
                        else -> MaterialTheme.typography.titleSmall
                    },
                    fontWeight = FontWeight.Bold,
                    color = color,
                )
                is MdBlock.Para -> Text(
                    remember(b.text, codeBg, link) { inlineMarkdown(b.text, codeBg, link) },
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                    color = color,
                )
                is MdBlock.Item -> Row(Modifier.padding(start = (b.indent * 14).dp)) {
                    Text(b.marker, color = cs.primary, fontWeight = FontWeight.Bold, modifier = Modifier.width(22.dp))
                    Text(
                        remember(b.text, codeBg, link) { inlineMarkdown(b.text, codeBg, link) },
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                        color = color,
                        modifier = Modifier.weight(1f),
                    )
                }
                is MdBlock.Quote -> Row(Modifier.height(IntrinsicSize.Min)) {
                    Box(
                        Modifier
                            .width(3.dp)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(50))
                            .background(cs.primary),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        remember(b.text, codeBg, link) { inlineMarkdown(b.text, codeBg, link) },
                        style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                        color = cs.onSurfaceVariant,
                    )
                }
                MdBlock.Rule -> Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(cs.outlineVariant),
                )
            }
        }
    }
}
