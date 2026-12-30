package com.nexus.agent.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexus.agent.agent.AgentPhase
import com.nexus.agent.data.Attachment
import com.nexus.agent.data.ChatMessage
import com.nexus.agent.data.McpTool
import com.nexus.agent.data.ToolCall
import com.nexus.agent.voice.SpeakProgress
import com.nexus.agent.voice.SpeakState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Label pendek penyebab error untuk ditampilkan di dekat pesan. */
fun errorLabel(code: String): String = when (code) {
    "timeout" -> "Batas waktu"
    "connect" -> "Tidak tersambung"
    "dns" -> "Alamat tidak ditemukan"
    "tls" -> "TLS gagal"
    "socket" -> "Koneksi terputus"
    "io" -> "Jaringan"
    "auth" -> "API key"
    "notfound" -> "URL/model salah"
    "toolarge" -> "Terlalu besar"
    "vision" -> "Butuh model vision"
    "limit" -> "Limit kuota"
    "server" -> "Server provider"
    "noprovider" -> "Belum ada provider"
    "" -> "Gagal"
    else -> code
}

fun humanSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> String.format(java.util.Locale.US, "%.0f KB", bytes / 1024.0)
    else -> String.format(java.util.Locale.US, "%.1f MB", bytes / 1048576.0)
}

// ------------------------------------------------------------------ lampiran

/** Decode gambar dengan sampling agar hemat memori dan tidak memblokir UI. */
private fun decodeSampled(path: String, targetPx: Int): ImageBitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    var sample = 1
    val longest = maxOf(bounds.outWidth, bounds.outHeight)
    while (longest / (sample * 2) >= targetPx) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    BitmapFactory.decodeFile(path, opts)?.asImageBitmap()
}.getOrNull()

@Composable
fun AttachmentThumb(a: Attachment, size: Int = 64) {
    val px = with(LocalDensity.current) { size.dp.roundToPx() }
    val bitmap by produceState<ImageBitmap?>(null, a.path, px) {
        value = withContext(Dispatchers.IO) { decodeSampled(a.path, px) }
    }
    Box(
        Modifier
            .size(size.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(bmp, a.name, Modifier.size(size.dp), contentScale = ContentScale.Crop)
        } else {
            Icon(Icons.Rounded.Image, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size((size / 2.5f).dp))
        }
    }
}

/** Pratinjau lampiran yang menunggu dikirim; tiap item bisa dihapus. */
@Composable
fun PendingAttachments(list: List<Attachment>, onRemove: (Attachment) -> Unit) {
    if (list.isEmpty()) return
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(start = 12.dp, end = 12.dp, top = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        list.forEach { a ->
            Box {
                if (a.kind == "image") {
                    AttachmentThumb(a, 60)
                } else {
                    Column(
                        Modifier
                            .size(width = 120.dp, height = 60.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(cs.surfaceContainerHighest)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Icon(Icons.Rounded.Description, null, tint = cs.primary, modifier = Modifier.size(16.dp))
                        Text(a.name, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(humanSize(a.size), style = MaterialTheme.typography.labelSmall, color = cs.outline)
                    }
                }
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(3.dp)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(cs.inverseSurface.copy(alpha = 0.85f))
                        .clickable { onRemove(a) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Close, "Hapus lampiran", tint = cs.inverseOnSurface, modifier = Modifier.size(13.dp))
                }
            }
        }
    }
}

/** Lampiran yang sudah terkirim di dalam bubble pengguna. */
@Composable
fun MessageAttachments(list: List<Attachment>) {
    if (list.isEmpty()) return
    Row(
        Modifier
            .padding(top = 8.dp)
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        list.take(6).forEach { a ->
            if (a.kind == "image") {
                AttachmentThumb(a, 56)
            } else {
                Row(
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White.copy(alpha = 0.2f))
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Description, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        a.name,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 120.dp),
                    )
                }
            }
        }
    }
}

// ------------------------------------------------------------------ bubble

/** Bubble pengguna: lebar mengikuti isi dan tidak pernah melebihi ±86% lebar layar. */
@Composable
fun UserBubble(m: ChatMessage) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Spacer(Modifier.weight(0.14f))
        Box(
            Modifier
                .weight(0.86f, fill = false)
                .clip(RoundedCornerShape(20.dp, 20.dp, 5.dp, 20.dp))
                .background(brandBrush())
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Column {
                if (m.content.isNotBlank()) {
                    SelectionContainer {
                        Text(
                            m.content,
                            color = cs.onPrimary,
                            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                        )
                    }
                }
                MessageAttachments(m.attachments)
            }
        }
    }
}

/**
 * Indikator fase agen yang ringan: satu spinner + label + detail (tanpa animasi berlapis).
 */
@Composable
fun AgentProgress(phase: AgentPhase?, step: Int = 0) {
    val cs = MaterialTheme.colorScheme
    val label = phase?.label ?: "Agen sedang berpikir…"
    val detail = phase?.detail.orEmpty()
    val kind = phase?.kind ?: "think"
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = cs.surfaceContainer,
        border = BorderStroke(1.dp, cs.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Row(
                Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(34.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(34.dp),
                        strokeWidth = 2.5.dp,
                        color = cs.primary,
                        trackColor = cs.primaryContainer,
                    )
                    Icon(
                        when (kind) {
                            "tool" -> Icons.Rounded.Build
                            "write" -> Icons.Rounded.Edit
                            "review" -> Icons.Rounded.Visibility
                            "connect" -> Icons.Rounded.Link
                            else -> Icons.Rounded.Psychology
                        },
                        null,
                        tint = cs.primary,
                        modifier = Modifier.size(15.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (detail.isNotBlank()) {
                        Text(
                            detail,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = cs.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (step > 0) Tag("Langkah $step")
            }
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = cs.primary,
                trackColor = Color.Transparent,
            )
        }
    }
}

/**
 * Pemutar suara mini: progres, putar/jeda, ulang dari awal, dan berhenti.
 * Berhenti menyimpan posisi — memutar lagi akan melanjutkan.
 */
@Composable
fun VoiceMiniPlayer(
    state: SpeakState,
    progress: SpeakProgress,
    text: String,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onRestart: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state == SpeakState.IDLE) return
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = cs.primaryContainer,
        border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.25f)),
        shadowElevation = 4.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column {
            Row(
                Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.VolumeUp, null, tint = cs.primary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        if (state == SpeakState.PAUSED) "Dijeda" else "Membacakan…",
                        style = MaterialTheme.typography.labelLarge,
                        color = cs.onPrimaryContainer,
                    )
                    if (text.isNotBlank()) {
                        Text(
                            text.replace("\n", " "),
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onPrimaryContainer.copy(alpha = 0.7f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                IconButton(onClick = if (state == SpeakState.PAUSED) onResume else onPause, modifier = Modifier.size(38.dp)) {
                    Icon(
                        if (state == SpeakState.PAUSED) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        if (state == SpeakState.PAUSED) "Lanjutkan" else "Jeda",
                        tint = cs.primary,
                    )
                }
                IconButton(onClick = onRestart, modifier = Modifier.size(38.dp)) {
                    Icon(Icons.Rounded.Replay, "Ulangi dari awal", tint = cs.onPrimaryContainer)
                }
                IconButton(onClick = onStop, modifier = Modifier.size(38.dp)) {
                    Icon(Icons.Rounded.Stop, "Berhenti", tint = cs.error)
                }
            }
            LinearProgressIndicator(
                progress = { progress.fraction },
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = cs.primary,
                trackColor = Color.Transparent,
            )
        }
    }
}

@Composable
fun AssistantBubble(
    m: ChatMessage,
    canRegenerate: Boolean,
    voiceOn: Boolean,
    speakingState: SpeakState,
    hasBookmark: Boolean,
    onRegenerate: () -> Unit,
    onSpeak: () -> Unit,
    onPauseSpeak: () -> Unit = {},
    onResumeSpeak: () -> Unit = {},
    onStopSpeak: () -> Unit = {},
    onRetry: () -> Unit = {},
) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .padding(top = 2.dp)
                .size(28.dp)
                .clip(CircleShape)
                .background(brandBrush()),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.AutoAwesome, null, tint = cs.onPrimary, modifier = Modifier.size(15.dp)) }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    m.providerName ?: "Nexus",
                    style = MaterialTheme.typography.labelMedium,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (m.isError && m.errorCode.isNotBlank()) {
                    Spacer(Modifier.width(8.dp))
                    Tag(errorLabel(m.errorCode), container = cs.errorContainer, content = cs.onErrorContainer)
                }
            }
            Surface(
                shape = RoundedCornerShape(5.dp, 20.dp, 20.dp, 20.dp),
                color = if (m.isError) cs.errorContainer else cs.surfaceContainer,
                border = BorderStroke(1.dp, if (m.isError) cs.error.copy(alpha = 0.35f) else cs.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (m.reasoning.isNotBlank()) ReasoningBlock(m.reasoning, m.streaming && m.content.isBlank())
                    if (m.content.isNotBlank()) {
                        SelectionContainer {
                            MarkdownText(
                                m.content,
                                color = if (m.isError) cs.onErrorContainer else cs.onSurface,
                                streaming = m.streaming,
                            )
                        }
                    } else if (m.streaming && m.reasoning.isBlank()) {
                        TypingDots(Modifier.padding(vertical = 4.dp))
                    }
                    m.toolCalls.forEach { ToolCallChip(it) }
                    if (m.isError && m.id.isNotBlank()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Button(onClick = onRetry, shape = RoundedCornerShape(14.dp)) {
                                Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Coba lagi")
                            }
                            TextButton(onClick = { copyToClipboard(ctx, m.content) }) { Text("Salin pesan") }
                        }
                    }
                }
            }
            if (!m.streaming && m.content.isNotBlank() && !m.isError) {
                Row(horizontalArrangement = Arrangement.spacedBy(0.dp), verticalAlignment = Alignment.CenterVertically) {
                    SmallAction(Icons.Rounded.ContentCopy, "Salin") { copyToClipboard(ctx, m.content) }
                    if (voiceOn) {
                        when (speakingState) {
                            SpeakState.SPEAKING -> {
                                SmallAction(Icons.Rounded.Pause, "Jeda bacaan", onPauseSpeak)
                                SmallAction(Icons.Rounded.Stop, "Berhenti", onStopSpeak)
                            }
                            SpeakState.PAUSED -> {
                                SmallAction(Icons.Rounded.PlayArrow, "Lanjutkan bacaan", onResumeSpeak)
                                SmallAction(Icons.Rounded.Stop, "Berhenti", onStopSpeak)
                            }
                            SpeakState.IDLE -> {
                                // Bila pernah dihentikan di tengah: tombol ini melanjutkan, bukan mengulang.
                                SmallAction(
                                    if (hasBookmark) Icons.Rounded.PlayArrow else Icons.Rounded.VolumeUp,
                                    if (hasBookmark) "Lanjutkan membaca" else "Bacakan",
                                    onSpeak,
                                )
                                if (hasBookmark) Tag("lanjut dari terakhir", container = cs.primaryContainer, content = cs.primary)
                            }
                        }
                    }
                    if (canRegenerate) SmallAction(Icons.Rounded.Refresh, "Ulangi", onRegenerate)
                }
            }
        }
    }
}

@Composable
fun SmallAction(icon: ImageVector, desc: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(34.dp)) {
        Icon(icon, desc, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
    }
}

@Composable
fun ReasoningBlock(text: String, thinking: Boolean) {
    var open by remember { mutableStateOf(false) }
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(cs.surfaceContainerHighest.copy(alpha = 0.6f))
            .clickable { open = !open }
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Psychology, null, tint = cs.primary, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                if (thinking) "Sedang berpikir…" else "Proses berpikir",
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.weight(1f),
            )
            Icon(
                if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                null,
                tint = cs.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
        if (open || thinking) {
            Text(
                text.trim().let { if (it.length > 6000 && !open) it.takeLast(600) else it.take(12000) },
                style = MaterialTheme.typography.bodySmall.copy(fontStyle = FontStyle.Italic),
                color = cs.onSurfaceVariant,
                maxLines = if (open) Int.MAX_VALUE else 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
fun ToolCallChip(call: ToolCall) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(cs.primaryContainer.copy(alpha = 0.55f))
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Build, null, tint = cs.primary, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                call.name,
                style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace),
                color = cs.onPrimaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                call.arguments.take(300),
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = cs.onPrimaryContainer.copy(alpha = 0.7f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Hasil tool yang ringkas; ketuk untuk membuka (dibatasi agar layout tetap ringan). */
@Composable
fun ToolResultCard(m: ChatMessage) {
    var open by remember { mutableStateOf(false) }
    val cs = MaterialTheme.colorScheme
    val body = if (open) m.content.take(6000) else m.content.take(260)
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, if (m.isError) cs.error.copy(alpha = 0.5f) else cs.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 36.dp),
    ) {
        Column(
            Modifier
                .clickable { open = !open }
                .padding(horizontal = 11.dp, vertical = 9.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (m.isError) Icons.Rounded.Error else Icons.Rounded.CheckCircle,
                    null,
                    tint = if (m.isError) cs.error else NxColors.Ok,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "${m.toolName ?: "tool"} · ${if (m.isError) "gagal" else "selesai"}",
                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Icon(
                    if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    null,
                    tint = cs.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
            if (body.isNotBlank()) {
                Text(
                    body,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.5.sp, lineHeight = 16.sp),
                    color = cs.onSurfaceVariant,
                    maxLines = if (open) Int.MAX_VALUE else 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}

@Composable
fun NoticePill(text: String) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.secondaryContainer)
                .padding(horizontal = 14.dp, vertical = 6.dp),
        )
    }
}

@Composable
fun ToolPickerRow(tool: McpTool, selected: Boolean, onToggle: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) cs.primaryContainer.copy(alpha = 0.6f) else cs.surfaceContainerHighest.copy(alpha = 0.5f))
            .clickable(onClick = onToggle)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
            null,
            tint = if (selected) cs.primary else cs.outline,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                tool.name,
                style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (tool.description.isNotBlank()) {
                Text(
                    tool.description,
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
