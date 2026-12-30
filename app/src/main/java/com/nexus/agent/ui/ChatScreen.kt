package com.nexus.agent.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Summarize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.nexus.agent.Graph
import com.nexus.agent.agent.AgentPhase
import com.nexus.agent.data.Attachment
import com.nexus.agent.data.ChatMessage
import com.nexus.agent.data.ChatSession
import com.nexus.agent.data.MODE_BUILD
import com.nexus.agent.data.MODE_PLAN
import com.nexus.agent.data.Provider
import com.nexus.agent.voice.SpeakState
import com.nexus.agent.voice.VoiceController
import com.nexus.agent.voice.rememberVoice
import kotlinx.coroutines.launch
import java.io.File

private data class Suggestion(val icon: ImageVector, val title: String, val prompt: String)

private val Suggestions = listOf(
    Suggestion(Icons.Rounded.Search, "Jelajahi proyek", "Analisis folder proyek ini dan jelaskan strukturnya"),
    Suggestion(Icons.Rounded.BugReport, "Cari bug", "Cari bug di proyek ini lalu tunjukkan perbaikannya"),
    Suggestion(Icons.Rounded.Bolt, "Diagnosis", "Jalankan diagnosis proyek dan laporkan temuannya"),
    Suggestion(Icons.Rounded.Summarize, "Buat README", "Buat file README.md berisi cara menjalankan proyek"),
)

@Composable
fun ChatScreen(vm: AppViewModel, sessionId: String, onBack: () -> Unit) {
    val data by vm.data.collectAsState()
    val running by vm.running.collectAsState()
    val phase by vm.phase.collectAsState()
    val session = data.sessions.firstOrNull { it.id == sessionId }
    if (session == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val isRunning = sessionId in running
    val myPhase = phase?.takeIf { it.sessionId == sessionId || it.sessionId.isBlank() }
    val provider = data.providers.firstOrNull { it.id == data.settings.activeProviderId }
    val cs = MaterialTheme.colorScheme
    val imeVisible = WindowInsets.isImeVisible

    // Berhenti membacakan saat meninggalkan chat; posisi tersimpan sehingga bisa dilanjutkan.
    DisposableEffect(Unit) { onDispose { Graph.speaker.stop() } }

    Column(
        Modifier
            .fillMaxSize()
            .background(cs.background),
    ) {
        ChatTopBar(vm, session, isRunning, myPhase, onBack)
        StorageBanner(session)
        // Strip konteks disembunyikan saat keyboard terbuka agar ruang baca maksimal.
        if (!imeVisible) {
            ContextStrip(vm, session, provider, data.providers, data.settings.reasoningEffort)
        }
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            ChatMessages(
                vm = vm,
                session = session,
                isRunning = isRunning,
                phase = myPhase,
                hasProvider = provider != null,
            )
        }
        ChatVoiceBar()
        Composer(
            vm = vm,
            sessionId = sessionId,
            isRunning = isRunning,
            provider = provider,
            voiceEnabled = data.settings.voiceEnabled,
        )
    }
}

// ------------------------------------------------------------------ top bar

@Composable
private fun ChatTopBar(vm: AppViewModel, session: ChatSession, isRunning: Boolean, phase: AgentPhase?, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var editingProject by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf("") }
    val msgCount = remember(session.messages.size) { session.messages.count { it.role == "user" || it.role == "assistant" } }
    val sessionId = session.id

    Column(
        Modifier
            .fillMaxWidth()
            .background(cs.surface)
            .statusBarsPadding(),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(58.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Kembali") }
            Box(
                Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(brandBrush()),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (session.projectPath.isNotBlank()) Icons.Rounded.FolderOpen else Icons.Rounded.AutoAwesome,
                    null,
                    tint = cs.onPrimary,
                    modifier = Modifier.size(19.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(session.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (session.mode == MODE_PLAN) "PLAN" else "BUILD",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (session.mode == MODE_PLAN) cs.tertiary else cs.primary,
                    )
                    Text(
                        "  ·  " + when {
                            isRunning -> phase?.label ?: "Agen bekerja…"
                            session.projectName.isNotBlank() -> session.projectName
                            else -> "$msgCount pesan"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isRunning) cs.primary else cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "Menu") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Ganti nama") }, onClick = { menu = false; renaming = true })
                    DropdownMenuItem(text = { Text("Atur folder proyek") }, onClick = { menu = false; editingProject = true })
                    DropdownMenuItem(
                        text = { Text(if (session.mode == MODE_PLAN) "Ubah ke mode Build" else "Ubah ke mode Plan") },
                        onClick = { menu = false; vm.setMode(sessionId, if (session.mode == MODE_PLAN) MODE_BUILD else MODE_PLAN) },
                    )
                    DropdownMenuItem(text = { Text("Izinkan semua tool sesi ini") }, onClick = { menu = false; vm.allowAllForSession(sessionId) })
                    DropdownMenuItem(text = { Text("Reset izin sesi") }, onClick = { menu = false; vm.clearSessionPermissions(sessionId) })
                    DropdownMenuItem(text = { Text("Salin percakapan") }, onClick = {
                        menu = false
                        val txt = session.messages.filter { it.role == "user" || it.role == "assistant" }
                            .joinToString("\n\n") { (if (it.role == "user") "Anda: " else "Agen: ") + it.content }
                        copyToClipboard(ctx, txt)
                        vm.toast("Percakapan disalin")
                    })
                    DropdownMenuItem(text = { Text("Bersihkan pesan") }, onClick = { menu = false; confirm = "clear" })
                    DropdownMenuItem(
                        text = { Text("Hapus sesi", color = cs.error) },
                        onClick = { menu = false; confirm = "delete" },
                    )
                }
            }
        }
        if (isRunning) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = cs.primary,
                trackColor = Color.Transparent,
            )
        } else {
            Box(Modifier.fillMaxWidth().height(1.dp).background(cs.outlineVariant))
        }
    }

    if (renaming) {
        var text by remember { mutableStateOf(session.title) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Ganti nama sesi") },
            text = { NxTextField(text, { text = it }, "Judul") },
            confirmButton = {
                TextButton(onClick = {
                    vm.renameSession(sessionId, text)
                    renaming = false
                }) { Text("Simpan") }
            },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text("Batal") } },
        )
    }
    if (editingProject) ProjectSheet(session, vm) { editingProject = false }
    if (confirm.isNotEmpty()) {
        val isDelete = confirm == "delete"
        AlertDialog(
            onDismissRequest = { confirm = "" },
            title = { Text(if (isDelete) "Hapus sesi ini?" else "Bersihkan semua pesan?") },
            text = { Text(if (isDelete) "Sesi dan seluruh riwayatnya dihapus permanen." else "Riwayat percakapan sesi ini akan dihapus. Pengaturan sesi tetap.") },
            confirmButton = {
                TextButton(onClick = {
                    if (isDelete) {
                        vm.deleteSession(sessionId)
                        confirm = ""
                        onBack()
                    } else {
                        vm.clearSession(sessionId)
                        confirm = ""
                    }
                }) { Text(if (isDelete) "Hapus" else "Bersihkan", color = cs.error) }
            },
            dismissButton = { TextButton(onClick = { confirm = "" }) { Text("Batal") } },
        )
    }
}

// ------------------------------------------------------------------ strip konteks

@Composable
private fun ContextStrip(
    vm: AppViewModel,
    session: ChatSession,
    provider: Provider?,
    providers: List<Provider>,
    effort: String,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        ContextChip(Icons.Rounded.Cloud, provider?.name ?: "Pilih provider") { dismiss ->
            if (providers.none { it.enabled }) DropdownMenuItem(text = { Text("Belum ada provider aktif") }, onClick = dismiss)
            providers.filter { it.enabled }.forEach { p ->
                DropdownMenuItem(
                    text = { Text(p.name + if (p.id == provider?.id) "  ✓" else "") },
                    onClick = { dismiss(); vm.setActiveProvider(p.id) },
                )
            }
        }
        ContextChip(Icons.Rounded.Memory, provider?.model?.ifBlank { "Pilih model" } ?: "Model") { dismiss ->
            val models = provider?.models.orEmpty().ifEmpty { listOfNotNull(provider?.model?.ifBlank { null }) }
            if (models.isEmpty()) DropdownMenuItem(text = { Text("Ambil model di tab Provider") }, onClick = dismiss)
            models.take(60).forEach { m ->
                DropdownMenuItem(
                    text = { Text(m + if (m == provider?.model) "  ✓" else "", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    onClick = { dismiss(); provider?.let { vm.setProviderModel(it.id, m) } },
                )
            }
        }
        ContextChip(Icons.Rounded.Bolt, if (session.mode == MODE_PLAN) "Plan" else "Build", highlight = session.mode == MODE_PLAN) { dismiss ->
            DropdownMenuItem(
                text = { Text("Build · akses penuh" + if (session.mode != MODE_PLAN) "  ✓" else "") },
                onClick = { dismiss(); vm.setMode(session.id, MODE_BUILD) },
            )
            DropdownMenuItem(
                text = { Text("Plan · hanya baca" + if (session.mode == MODE_PLAN) "  ✓" else "") },
                onClick = { dismiss(); vm.setMode(session.id, MODE_PLAN) },
            )
        }
        ContextChip(Icons.Rounded.Psychology, "Reasoning " + effort.replaceFirstChar { it.uppercase() }) { dismiss ->
            listOf("auto", "low", "medium", "high").forEach { e ->
                DropdownMenuItem(
                    text = { Text(e.replaceFirstChar { it.uppercase() } + if (e == effort) "  ✓" else "") },
                    onClick = { dismiss(); vm.settings { it.copy(reasoningEffort = e) } },
                )
            }
        }
    }
}

@Composable
private fun ContextChip(
    icon: ImageVector,
    label: String,
    highlight: Boolean = false,
    menu: @Composable androidx.compose.foundation.layout.ColumnScope.(() -> Unit) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier
                .height(32.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (highlight) cs.tertiary.copy(alpha = 0.18f) else cs.surfaceContainerHigh)
                .clickable { open = true }
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, null, tint = if (highlight) cs.tertiary else cs.primary, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 150.dp),
            )
            Spacer(Modifier.width(2.dp))
            Icon(Icons.Rounded.ExpandMore, null, tint = cs.onSurfaceVariant, modifier = Modifier.size(14.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            menu { open = false }
        }
    }
}

// ------------------------------------------------------------------ daftar pesan

@Composable
private fun ChatMessages(
    vm: AppViewModel,
    session: ChatSession,
    isRunning: Boolean,
    phase: AgentPhase?,
    hasProvider: Boolean,
) {
    val sessionId = session.id
    val msgs = session.messages
    val listState = rememberLazyListState()
    val speaker = Graph.speaker
    val speakState by speaker.state.collectAsState()
    val speakOwner by speaker.activeId.collectAsState()
    val resumeOwner by speaker.resumeOwner.collectAsState()

    // Indeks 0 = paling bawah (reverseLayout). Item 0 yang tumbuh saat streaming melebar ke atas,
    // jadi tidak perlu memaksa scroll di setiap token.
    val atBottom by remember { derivedStateOf { listState.firstVisibleItemIndex <= 0 && listState.firstVisibleItemScrollOffset < 160 } }
    val lastRole = msgs.lastOrNull()?.role
    LaunchedEffect(msgs.size) {
        if (msgs.isNotEmpty() && (lastRole == "user" || atBottom)) runCatching { listState.animateScrollToItem(0) }
    }
    LaunchedEffect(isRunning) {
        if (isRunning && atBottom) runCatching { listState.scrollToItem(0) }
    }

    val reversed = remember(msgs) { msgs.asReversed() }
    val lastAssistantId = remember(msgs) { msgs.lastOrNull { it.role == "assistant" && !it.isError }?.id }

    Box(Modifier.fillMaxSize()) {
        if (msgs.isEmpty() && !isRunning) {
            EmptyChat(session, hasProvider) { text ->
                if (!hasProvider) vm.toast("Belum ada provider aktif. Tambahkan di tab Provider.") else vm.send(sessionId, text)
            }
        } else {
            LazyColumn(
                state = listState,
                reverseLayout = true,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (isRunning) {
                    item(key = "progress", contentType = "progress") {
                        val last = msgs.lastOrNull()
                        val streamingWithContent = last != null && last.role == "assistant" && last.streaming &&
                            (last.content.isNotBlank() || last.reasoning.isNotBlank())
                        if (!streamingWithContent) AgentProgress(phase, phase?.step ?: 0)
                    }
                }
                items(reversed, key = { it.id }, contentType = { it.role }) { m ->
                    MessageItem(
                        m = m,
                        canRegenerate = m.id == lastAssistantId && !isRunning,
                        speakingState = if (speakOwner == m.id) speakState else SpeakState.IDLE,
                        hasBookmark = resumeOwner == m.id && speakOwner != m.id,
                        onRegenerate = { vm.regenerate(sessionId) },
                        onRetry = { vm.retry(sessionId) },
                        speaker = speaker,
                    )
                }
            }
        }
        AnimatedVisibility(
            visible = !atBottom && msgs.isNotEmpty(),
            enter = fadeIn() + scaleIn(),
            exit = fadeOut() + scaleOut(),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 14.dp, bottom = 10.dp),
        ) {
            val scopeState = listState
            val scope = rememberCoroutineScope()
            Surface(
                onClick = { scope.launch { runCatching { scopeState.animateScrollToItem(0) } } },
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shadowElevation = 6.dp,
                modifier = Modifier.size(40.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.KeyboardArrowDown, "Ke pesan terbaru", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
private fun MessageItem(
    m: ChatMessage,
    canRegenerate: Boolean,
    speakingState: SpeakState,
    hasBookmark: Boolean,
    onRegenerate: () -> Unit,
    onRetry: () -> Unit,
    speaker: com.nexus.agent.voice.Speaker,
) {
    when (m.role) {
        "user" -> UserBubble(m)
        "assistant" -> AssistantBubble(
            m = m,
            canRegenerate = canRegenerate,
            voiceOn = true,
            speakingState = speakingState,
            hasBookmark = hasBookmark,
            onRegenerate = onRegenerate,
            onSpeak = { speaker.speak(m.content, m.id) },
            onPauseSpeak = { speaker.pause() },
            onResumeSpeak = { speaker.resume() },
            onStopSpeak = { speaker.stop() },
            onRetry = onRetry,
        )
        "tool" -> ToolResultCard(m)
        else -> NoticePill(m.content)
    }
}

/** Pemutar mini di atas komposer; mengumpulkan state suara sendiri agar tidak merekomposisi layar lain. */
@Composable
private fun ChatVoiceBar() {
    val speaker = Graph.speaker
    val state by speaker.state.collectAsState()
    val progress by speaker.progress.collectAsState()
    val text by speaker.text.collectAsState()
    if (state == SpeakState.IDLE) return
    VoiceMiniPlayer(
        state = state,
        progress = progress,
        text = text,
        onPause = { speaker.pause() },
        onResume = { speaker.resume() },
        onStop = { speaker.stop() },
        onRestart = { speaker.restart() },
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
    )
}

// ------------------------------------------------------------------ komposer

@Composable
private fun Composer(
    vm: AppViewModel,
    sessionId: String,
    isRunning: Boolean,
    provider: Provider?,
    voiceEnabled: Boolean,
) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    var input by rememberSaveable(sessionId) { mutableStateOf("") }
    var voiceBase by remember { mutableStateOf("") }
    var attachMenu by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<List<Attachment>>(emptyList()) }
    var cameraFile by remember { mutableStateOf<File?>(null) }
    val data by vm.data.collectAsState()

    val voice = rememberVoice { text, _ -> input = (voiceBase + " " + text).trim() }

    fun add(list: List<Attachment>) {
        if (list.isEmpty()) return
        pending = (pending + list).distinctBy { it.id }
    }

    val pickImages = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(6),
    ) { uris: List<Uri> -> vm.importAttachments(uris) { add(it) } }

    val pickFiles = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris: List<Uri> -> vm.importAttachments(uris) { add(it) } }

    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = cameraFile
        cameraFile = null
        if (ok && f != null) vm.importCameraImage(f) { a -> if (a != null) add(listOf(a)) }
        else f?.let { runCatching { it.delete() } }
    }

    fun launchCamera() {
        val dir = File(ctx.cacheDir, "kamera").also { runCatching { it.mkdirs() } }
        val f = File(dir, "foto_${System.currentTimeMillis()}.jpg")
        val uri = runCatching {
            FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", f)
        }.getOrNull()
        if (uri == null) {
            vm.toast("Kamera tidak bisa dibuka: FileProvider belum siap")
            return
        }
        cameraFile = f
        runCatching { takePicture.launch(uri) }.onFailure {
            vm.toast("Kamera tidak tersedia di perangkat ini")
            cameraFile = null
        }
    }

    val hasImagePending = pending.any { it.kind == "image" }
    val visionOk = provider?.supportsVision ?: true
    val commandMatches = remember(input, data.commands) { vm.matchCommands(input) }
    val canSend = input.isNotBlank() || pending.isNotEmpty()

    fun doSend() {
        val text = vm.expandCommand(input).trim()
        if (text.isEmpty() && pending.isEmpty()) return
        if (provider == null) {
            vm.toast("Belum ada provider aktif. Tambahkan di tab Provider.")
            return
        }
        if (hasImagePending && !visionOk) {
            vm.toast("Model ${provider.model.ifBlank { "ini" }} ditandai tidak mendukung gambar. Aktifkan vision di tab Provider atau ganti model.")
            return
        }
        if (isRunning) return
        if (voice.listening.value) voice.toggle()
        vm.send(sessionId, text, pending)
        input = ""
        pending = emptyList()
    }

    Surface(
        color = cs.surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        border = BorderStroke(1.dp, cs.outlineVariant),
        shadowElevation = 8.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier
                .imePadding()
                .navigationBarsPadding(),
        ) {
            PendingAttachments(pending) { a ->
                pending = pending.filterNot { it.id == a.id }
                vm.deleteAttachmentFile(a)
            }
            if (hasImagePending && !visionOk) {
                Text(
                    "Model ${provider?.model ?: "aktif"} ditandai tidak mendukung gambar. Ganti model atau aktifkan vision di tab Provider.",
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.error,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            // Saran command saat mengetik "/"
            if (commandMatches.isNotEmpty() && input.startsWith("/")) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    commandMatches.forEach { c ->
                        Column(
                            Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(cs.primaryContainer)
                                .clickable { input = c.name + " " }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text(c.name, style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace), color = cs.primary)
                            if (c.description.isNotBlank()) {
                                Text(
                                    c.description,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.onPrimaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 200.dp),
                                )
                            }
                        }
                    }
                }
            }

            Row(
                Modifier.padding(start = 6.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box {
                    IconButton(onClick = { attachMenu = true }, modifier = Modifier.size(44.dp)) {
                        Icon(Icons.Rounded.Add, "Lampiran", tint = cs.primary)
                    }
                    DropdownMenu(expanded = attachMenu, onDismissRequest = { attachMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("Gambar dari galeri") },
                            leadingIcon = { Icon(Icons.Rounded.Image, null) },
                            onClick = {
                                attachMenu = false
                                pickImages.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Ambil foto") },
                            leadingIcon = { Icon(Icons.Rounded.CameraAlt, null) },
                            onClick = { attachMenu = false; launchCamera() },
                        )
                        DropdownMenuItem(
                            text = { Text("Pilih file apa saja") },
                            leadingIcon = { Icon(Icons.Rounded.Description, null) },
                            onClick = { attachMenu = false; pickFiles.launch(arrayOf("*/*")) },
                        )
                    }
                }
                Box(
                    Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(cs.surfaceContainerHigh)
                        .padding(horizontal = 16.dp, vertical = 11.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (input.isEmpty()) {
                        Text(
                            if (voice.listening.value) "Mendengarkan…" else "Tanya agen, atau ketik / untuk command",
                            style = MaterialTheme.typography.bodyMedium,
                            color = cs.onSurfaceVariant.copy(alpha = 0.7f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = input,
                        onValueChange = { input = it },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = cs.onSurface),
                        cursorBrush = SolidColor(cs.primary),
                        maxLines = 6,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (voiceEnabled) {
                    MicButton(voice) {
                        if (!voice.listening.value) {
                            voiceBase = input
                            Graph.speaker.pause()
                        }
                        voice.toggle()
                    }
                }
                val sendActive = isRunning || canSend
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                isRunning -> androidx.compose.ui.graphics.Brush.linearGradient(listOf(cs.error, cs.error))
                                canSend -> brandBrush()
                                else -> androidx.compose.ui.graphics.Brush.linearGradient(listOf(cs.surfaceContainerHighest, cs.surfaceContainerHighest))
                            },
                        )
                        .clickable { if (isRunning) vm.stop(sessionId) else doSend() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (isRunning) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.Send,
                        if (isRunning) "Berhenti" else "Kirim",
                        tint = if (isRunning) cs.onError else if (sendActive) cs.onPrimary else cs.onSurfaceVariant,
                        modifier = Modifier.size(21.dp),
                    )
                }
            }
        }
    }
}

/** Tombol mikrofon dengan cincin yang membesar mengikuti volume suara. */
@Composable
private fun MicButton(voice: VoiceController, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val listening = voice.listening.value
    Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
        if (listening) {
            Box(
                Modifier
                    .size(44.dp)
                    .scale(1f + voice.level.value * 0.3f)
                    .background(cs.error.copy(alpha = 0.22f), CircleShape),
            )
        }
        Box(
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(if (listening) cs.error else cs.surfaceContainerHigh)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.Mic,
                "Suara",
                tint = if (listening) cs.onError else cs.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

// ------------------------------------------------------------------ dialog proyek

/** Lembar untuk mengubah folder & nama proyek sesi yang sudah ada. */
@Composable
private fun ProjectSheet(session: ChatSession, vm: AppViewModel, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var path by remember(session.id) { mutableStateOf(session.projectPath) }
    var name by remember(session.id) { mutableStateOf(session.projectName) }
    var picking by remember { mutableStateOf(false) }

    if (picking) {
        FolderPickerDialog(
            initial = path,
            onDismiss = { picking = false },
            onPick = { p ->
                path = p
                if (name.isBlank()) name = File(p).name
                picking = false
            },
            onRequestAccess = { com.nexus.agent.data.FileAccess.openSettings(ctx) },
        )
    }

    NxSheet(
        onDismiss = onDismiss,
        title = "Folder proyek",
        subtitle = "Semua tool file/shell berjalan di folder ini",
        icon = Icons.Rounded.FolderOpen,
        footer = {
            Button(
                onClick = {
                    vm.updateSessionProject(session.id, path, name)
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(16.dp),
            ) { Text("Simpan", fontWeight = FontWeight.Bold) }
        },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = { picking = true }, shape = RoundedCornerShape(14.dp)) {
                Icon(Icons.Rounded.FolderOpen, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Telusuri")
            }
            if (path.isNotBlank()) {
                TextButton(onClick = { vm.allowAllForSession(session.id) }) { Text("Izinkan akses luar folder") }
            }
        }
        NxTextField(path, { path = it }, "Path folder", mono = true)
        NxTextField(name, { name = it }, "Nama proyek")
    }
}

// ------------------------------------------------------------------ kosong

@Composable
private fun EmptyChat(session: ChatSession, hasProvider: Boolean, onSuggestion: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier
                .size(68.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(brandBrush()),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.AutoAwesome, null, tint = cs.onPrimary, modifier = Modifier.size(34.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text(
            if (session.projectName.isNotBlank()) "Mulai di ${session.projectName}" else "Apa yang ingin Anda kerjakan?",
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        if (session.projectPath.isNotBlank()) {
            Text(
                session.projectPath,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = cs.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
        }
        Text(
            when {
                !hasProvider -> "Belum ada provider. Buka tab Provider untuk menambahkan endpoint OpenAI-compatible."
                session.mode == MODE_PLAN -> "Mode Plan: agen hanya membaca dan menyusun rencana."
                else -> "Mode Build: agen bisa membaca, menulis, dan menjalankan shell di folder proyek."
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (hasProvider) cs.onSurfaceVariant else cs.error,
            textAlign = TextAlign.Center,
        )
        if (hasProvider) {
            Spacer(Modifier.height(18.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Suggestions.forEach { s ->
                    Surface(
                        onClick = { onSuggestion(s.prompt) },
                        shape = RoundedCornerShape(16.dp),
                        color = cs.surfaceContainer,
                        border = BorderStroke(1.dp, cs.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            IconBadge(s.icon, size = 34)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(s.title, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    s.prompt,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
