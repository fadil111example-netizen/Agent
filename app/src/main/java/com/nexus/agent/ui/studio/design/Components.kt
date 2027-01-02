package com.nexus.agent.ui.studio.design

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun StudioDivider(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(Sd.line).background(Sx.colors.line))
}

@Composable
fun VerticalLine(modifier: Modifier = Modifier) {
    Box(modifier.width(Sd.line).background(Sx.colors.line))
}

@Composable
fun StudioIconButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Sx.colors.text,
    size: Dp = 40.dp,
    enabled: Boolean = true,
    selected: Boolean = false,
    badge: String? = null,
) {
    val c = Sx.colors
    val bg by animateColorAsState(if (selected) c.accentSoft else Color.Transparent, tween(Sd.ANIM), label = "bg")
    Box(
        modifier.size(size).clip(RoundedCornerShape(Sd.radiusM)).background(bg)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, Modifier.size(20.dp).alpha(if (enabled) 1f else 0.38f), tint = if (selected) c.accent else tint)
        if (badge != null) {
            Text(
                badge,
                Modifier.align(Alignment.TopEnd).offset(x = (-1).dp, y = 2.dp)
                    .clip(CircleShape).background(c.error).padding(horizontal = 4.dp),
                color = Color.White, fontSize = 9.sp, lineHeight = 12.sp, maxLines = 1,
            )
        }
    }
}

/** Bilah atas IDE: tombol kiri, judul dua baris, lalu aksi. Muat di lebar 360–390 dp. */
@Composable
fun StudioTopBar(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    height: Dp = Sd.topBar,
    leading: @Composable RowScope.() -> Unit = {},
    onTitle: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val c = Sx.colors
    Column(modifier.fillMaxWidth().background(c.panel)) {
        Row(Modifier.fillMaxWidth().height(height).padding(horizontal = Sd.xs), verticalAlignment = Alignment.CenterVertically) {
            leading()
            Column(
                Modifier.weight(1f).then(if (onTitle != null) Modifier.clickable(onClick = onTitle) else Modifier)
                    .padding(horizontal = Sd.xs),
            ) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle != null) {
                    Text(subtitle, style = MaterialTheme.typography.labelSmall, color = c.dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            actions()
        }
        StudioDivider()
    }
}

/** Bingkai panel bawah / samping: kepala 34 dp + isi. */
@Composable
fun ToolWindow(
    title: String,
    modifier: Modifier = Modifier,
    headerModifier: Modifier = Modifier,
    onClose: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = Sx.colors
    Column(modifier.background(c.panel)) {
        StudioDivider()
        Row(headerModifier.fillMaxWidth().height(34.dp).padding(start = Sd.m, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                title.uppercase(), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold, color = c.dim, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            actions()
            if (onClose != null) StudioIconButton(Icons.Rounded.Close, "Tutup panel", onClose, size = 32.dp, tint = c.dim)
        }
        StudioDivider()
        content()
    }
}

/** Satu baris gabungan status + tombol tool window. */
@Composable
fun StatusBar(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val c = Sx.colors
    Column(modifier.fillMaxWidth().background(c.panel)) {
        StudioDivider()
        Row(
            Modifier.fillMaxWidth().height(Sd.toolStrip).padding(horizontal = Sd.xs),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

/** Garis progres tipis + teks tahap. [progress] null = indeterminate (total tidak diketahui). */
@Composable
fun ProgressStrip(visible: Boolean, stage: String, detail: String, trailing: String, progress: Float? = null, onClick: () -> Unit = {}) {
    val c = Sx.colors
    AnimatedVisibility(visible) {
        Column(Modifier.fillMaxWidth().background(c.panel).clickable(onClick = onClick)) {
            if (progress == null) {
                LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp), color = c.accent, trackColor = c.line)
            } else {
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(2.dp), color = c.accent, trackColor = c.line)
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = Sd.m, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stage, style = MaterialTheme.typography.labelMedium, color = c.text, maxLines = 1)
                Text(
                    detail, Modifier.weight(1f).padding(horizontal = Sd.s), style = MaterialTheme.typography.labelSmall,
                    color = c.dim, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(trailing, style = MaterialTheme.typography.labelSmall, color = c.dim, maxLines = 1)
            }
            StudioDivider()
        }
    }
}

@Composable
fun SegmentedChip(options: List<String>, selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    val c = Sx.colors
    Row(
        modifier.horizontalScroll(rememberScrollState()).clip(RoundedCornerShape(Sd.radiusM))
            .background(c.raised).padding(2.dp),
    ) {
        options.forEach { o ->
            val on = o == selected
            Box(
                Modifier.clip(RoundedCornerShape(Sd.radiusS)).background(if (on) c.accentSoft else Color.Transparent)
                    .clickable(role = Role.Tab) { onSelect(o) }.heightIn(min = 32.dp).padding(horizontal = Sd.m),
                contentAlignment = Alignment.Center,
            ) {
                Text(o, style = MaterialTheme.typography.labelLarge, color = if (on) c.accent else c.dim, maxLines = 1)
            }
        }
    }
}

@Composable
fun StudioButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    val c = Sx.colors
    val fg = if (primary) c.onAccent else c.text
    Row(
        modifier.alpha(if (enabled) 1f else 0.4f).clip(RoundedCornerShape(Sd.radiusS))
            .background(if (primary) c.accent else c.raised)
            .border(Sd.line, if (primary) c.accent else c.line, RoundedCornerShape(Sd.radiusS))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 40.dp).padding(horizontal = Sd.m),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(18.dp), tint = fg)
            Spacer(Modifier.width(6.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun StudioField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    error: String? = null,
    support: String? = null,
    number: Boolean = false,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = true,
        isError = error != null,
        supportingText = (error ?: support)?.let { t -> { Text(t) } },
        keyboardOptions = if (number) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions.Default,
        textStyle = MaterialTheme.typography.bodyMedium,
        shape = RoundedCornerShape(Sd.radiusM),
    )
}

/** Kotak pilihan (dropdown) dengan label kecil di atas nilai. */
@Composable
fun StudioDropdown(
    label: String,
    value: String,
    options: List<String>,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Sx.colors
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(Sd.radiusM)).border(Sd.line, c.line, RoundedCornerShape(Sd.radiusM))
                .clickable { open = true }.padding(horizontal = Sd.m, vertical = Sd.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = c.dim)
                Text(value, style = MaterialTheme.typography.bodyMedium, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Rounded.ArrowDropDown, null, tint = c.dim)
        }
        DropdownMenu(open, { open = false }, Modifier.heightIn(max = 360.dp)) {
            options.forEachIndexed { i, o ->
                DropdownMenuItem(text = { Text(o) }, onClick = { open = false; onSelect(i) })
            }
        }
    }
}

@Composable
fun StudioEmptyState(
    icon: ImageVector,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actions: @Composable ColumnScope.() -> Unit = {},
) {
    val c = Sx.colors
    Column(modifier.padding(Sd.xl), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Sd.s)) {
        Icon(icon, null, Modifier.size(36.dp), tint = c.dim)
        Text(title, style = MaterialTheme.typography.titleSmall, color = c.text)
        if (message.isNotEmpty()) Text(message, style = MaterialTheme.typography.bodySmall, color = c.dim)
        actions()
    }
}

@Composable
fun SheetHeader(title: String, subtitle: String, onClose: () -> Unit, leading: @Composable RowScope.() -> Unit = {}) {
    StudioTopBar(
        title = title, subtitle = subtitle, leading = leading,
        actions = { StudioIconButton(Icons.Rounded.Close, "Tutup", onClose) },
    )
}

/** Ikon huruf berwarna; warna diturunkan dari nama agar konsisten. */
@Composable
fun LetterIcon(name: String, size: Dp = 36.dp) {
    val palette = listOf(0xFF3D7BD9, 0xFF2E9E6B, 0xFFB4652A, 0xFF8A5BC7, 0xFFC24E6B, 0xFF2A8C99, 0xFF7A8A2E)
    val color = Color(palette[(name.hashCode() and 0x7fffffff) % palette.size])
    Box(Modifier.size(size).clip(RoundedCornerShape(Sd.radiusM)).background(color), contentAlignment = Alignment.Center) {
        Text(name.take(1).uppercase().ifEmpty { "?" }, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
    }
}

@Composable
fun SmallTag(text: String, color: Color = Sx.colors.dim) {
    Text(
        text,
        Modifier.border(Sd.line, color.copy(alpha = 0.45f), RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 1.dp),
        style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1,
    )
}

@Composable
fun ProjectCard(
    name: String,
    path: String,
    kind: String,
    branch: String?,
    time: String,
    pinned: Boolean,
    onClick: () -> Unit,
    menu: List<Pair<String, () -> Unit>>,
) {
    val c = Sx.colors
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = Sd.m, top = Sd.s, bottom = Sd.s, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LetterIcon(name)
        Column(Modifier.weight(1f).padding(start = Sd.m)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    name, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleSmall, color = c.text,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (pinned) Icon(Icons.Rounded.PushPin, "Disematkan", Modifier.padding(start = 4.dp).size(12.dp), tint = c.accent)
            }
            Text(path, style = MaterialTheme.typography.labelSmall, color = c.dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(Modifier.padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                SmallTag(kind)
                if (branch != null) {
                    Box(Modifier.widthIn(max = 120.dp)) { SmallTag("⑂ $branch", c.accent) }
                }
                Text(time, style = MaterialTheme.typography.labelSmall, color = c.dim, maxLines = 1)
            }
        }
        Box {
            StudioIconButton(Icons.Rounded.MoreVert, "Menu proyek $name", { open = true }, tint = c.dim)
            DropdownMenu(open, { open = false }) {
                menu.forEach { (label, action) -> DropdownMenuItem(text = { Text(label) }, onClick = { open = false; action() }) }
            }
        }
    }
}

@Composable
fun TemplateCard(title: String, subtitle: String, selected: Boolean, onClick: () -> Unit, preview: @Composable () -> Unit) {
    val c = Sx.colors
    val border by animateColorAsState(if (selected) c.accent else c.line, tween(Sd.ANIM), label = "border")
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Sd.radiusL)).background(if (selected) c.accentSoft else c.panel)
            .border(BorderStroke(if (selected) 2.dp else Sd.line, border), RoundedCornerShape(Sd.radiusL))
            .clickable(role = Role.RadioButton, onClick = onClick).padding(Sd.s),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        preview()
        Text(title, Modifier.padding(top = Sd.s), style = MaterialTheme.typography.titleSmall, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(subtitle, style = MaterialTheme.typography.labelSmall, color = c.dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
