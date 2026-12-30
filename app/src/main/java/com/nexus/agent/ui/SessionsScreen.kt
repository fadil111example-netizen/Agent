package com.nexus.agent.ui

import android.text.format.DateUtils
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.nexus.agent.data.ChatSession
import com.nexus.agent.data.FileAccess
import com.nexus.agent.data.MODE_BUILD
import com.nexus.agent.data.MODE_PLAN
import com.nexus.agent.data.hasAllFilesAccess
import java.io.File

@Composable
fun SessionsScreen(
    vm: AppViewModel,
    pad: PaddingValues,
    onOpen: (String) -> Unit,
    listState: LazyListState = rememberLazyListState(),
    onNavigateTab: (Int) -> Unit = {},
) {
    val data by vm.data.collectAsState()
    val running by vm.running.collectAsState()
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("all") }
    var renaming by remember { mutableStateOf<ChatSession?>(null) }
    var deleting by remember { mutableStateOf<ChatSession?>(null) }
    var creating by remember { mutableStateOf(false) }

    val sessions = remember(data.sessions, query, filter) {
        data.sessions
            .asSequence()
            .filter {
                when (filter) {
                    "pin" -> it.pinned
                    "build" -> it.mode != MODE_PLAN
                    "plan" -> it.mode == MODE_PLAN
                    else -> true
                }
            }
            .filter {
                query.isBlank() || it.title.contains(query, true) || it.projectName.contains(query, true) ||
                    it.messages.takeLast(40).any { m -> m.role != "tool" && m.content.contains(query, true) }
            }
            .sortedWith(compareByDescending<ChatSession> { it.pinned }.thenByDescending { it.updatedAt })
            .toList()
    }

    val active = data.providers.firstOrNull { it.id == data.settings.activeProviderId }
    val mcpTools = data.mcpServers.filter { it.enabled }.sumOf { it.tools.size }
    val skills = data.skills.count { it.enabled }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp,
            top = pad.calculateTopPadding() + 8.dp,
            bottom = pad.calculateBottomPadding() + 4.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "header") {
            ScreenHeader(
                title = "Sesi",
                subtitle = if (running.isNotEmpty()) "${data.sessions.size} percakapan · ${running.size} berjalan" else "${data.sessions.size} percakapan",
                icon = Icons.Rounded.ChatBubble,
            ) {
                FilledTonalButton(
                    onClick = { creating = true },
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    modifier = Modifier.height(40.dp),
                ) {
                    Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Baru", fontWeight = FontWeight.Bold)
                }
            }
        }
        item(key = "strip") {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                StatChip(Icons.Rounded.Cloud, active?.let { "${it.name} · ${it.model.ifBlank { "pilih model" }}" } ?: "Belum ada provider", primary = active != null) {
                    onNavigateTab(1)
                }
                StatChip(Icons.Rounded.Psychology, "Reasoning ${data.settings.reasoningEffort}") { onNavigateTab(4) }
                StatChip(Icons.Rounded.Hub, "$mcpTools tool MCP") { onNavigateTab(2) }
                StatChip(Icons.Rounded.AutoAwesome, "$skills skill") { onNavigateTab(3) }
                if (data.settings.autoSwitch) StatChip(Icons.Rounded.Bolt, "Auto-switch") { onNavigateTab(4) }
            }
        }
        if (data.providers.isEmpty()) {
            item(key = "onboard") {
                NxCard(onClick = { onNavigateTab(1) }) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Rounded.Cloud, size = 42)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Hubungkan provider AI dulu", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Tambahkan endpoint OpenAI-compatible agar agen bisa menjawab.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
        item(key = "search") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SearchField(query, { query = it }, "Cari sesi, proyek, atau isi pesan…")
                SegmentedChoice(
                    listOf("all" to "Semua", "pin" to "Disematkan", "build" to "Build", "plan" to "Plan"),
                    filter,
                ) { filter = it }
            }
        }
        if (sessions.isEmpty()) {
            item(key = "empty") {
                EmptyState(
                    Icons.Rounded.ChatBubble,
                    if (query.isBlank() && filter == "all") "Belum ada sesi" else "Tidak ditemukan",
                    if (query.isBlank() && filter == "all") "Mulai sesi baru, pilih folder proyek, lalu minta agen mengerjakan sesuatu." else "Coba kata kunci atau filter lain.",
                )
            }
        }
        items(sessions, key = { it.id }, contentType = { "session" }) { s ->
            SessionCard(
                s = s,
                isRunning = s.id in running,
                onClick = { onOpen(s.id) },
                onPin = { vm.togglePin(s.id) },
                onRename = { renaming = s },
                onDelete = { deleting = s },
                onResetPermission = { vm.clearSessionPermissions(s.id) },
                onAllowAll = { vm.allowAllForSession(s.id) },
                onToggleMode = { vm.setMode(s.id, if (s.mode == MODE_PLAN) MODE_BUILD else MODE_PLAN) },
            )
        }
    }

    if (creating) {
        NewSessionSheet(
            vm = vm,
            onDismiss = { creating = false },
            onStart = { id ->
                creating = false
                onOpen(id)
            },
        )
    }

    renaming?.let { s ->
        var text by remember(s.id) { mutableStateOf(s.title) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Ganti nama sesi") },
            text = { NxTextField(text, { text = it }, "Judul") },
            confirmButton = {
                TextButton(onClick = {
                    vm.renameSession(s.id, text)
                    renaming = null
                }) { Text("Simpan") }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Batal") } },
        )
    }

    deleting?.let { s ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Hapus sesi?") },
            text = { Text("\"${s.title}\" dan seluruh riwayatnya akan dihapus permanen.") },
            confirmButton = {
                TextButton(onClick = { vm.deleteSession(s.id); deleting = null }) {
                    Text("Hapus", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Batal") } },
        )
    }
}

// ------------------------------------------------------------------ komponen

@Composable
private fun StatChip(icon: ImageVector, text: String, primary: Boolean = false, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (primary) cs.primaryContainer else cs.surfaceContainer,
        border = BorderStroke(1.dp, if (primary) cs.primary.copy(alpha = 0.25f) else cs.outlineVariant),
    ) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = cs.primary, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
            Text(text, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Kolom pencarian ringkas berbentuk kapsul. */
@Composable
fun SearchField(value: String, onChange: (String) -> Unit, placeholder: String) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(cs.surfaceContainer)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Search, null, tint = cs.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text(
                    placeholder,
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = cs.onSurface),
                cursorBrush = SolidColor(cs.primary),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty()) {
            IconButton(onClick = { onChange("") }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.Close, "Hapus", modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun SessionCard(
    s: ChatSession,
    isRunning: Boolean,
    onClick: () -> Unit,
    onPin: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onResetPermission: () -> Unit,
    onAllowAll: () -> Unit,
    onToggleMode: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val cs = MaterialTheme.colorScheme
    val last = remember(s.messages.size, s.updatedAt) { s.messages.lastOrNull { it.role == "assistant" || it.role == "user" } }
    val count = remember(s.messages.size) { s.messages.count { it.role == "user" || it.role == "assistant" } }
    val whenText = remember(s.updatedAt) {
        DateUtils.getRelativeTimeSpanString(s.updatedAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
    }
    NxCard(onClick = onClick) {
        Row(
            Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 2.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(if (s.pinned) brandBrush() else androidx.compose.ui.graphics.Brush.linearGradient(listOf(cs.primaryContainer, cs.primaryContainer))),
                contentAlignment = Alignment.Center,
            ) {
                if (s.pinned) {
                    Icon(Icons.Rounded.PushPin, null, tint = cs.onPrimary, modifier = Modifier.size(20.dp))
                } else {
                    Text(
                        s.title.trim().take(1).uppercase().ifBlank { "S" },
                        style = MaterialTheme.typography.titleMedium,
                        color = cs.primary,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        s.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (isRunning) {
                        Spacer(Modifier.width(8.dp))
                        CircularProgressIndicator(Modifier.size(13.dp), strokeWidth = 2.dp)
                    }
                }
                Text(
                    last?.content?.replace("\n", " ")?.ifBlank { if (last.attachments.isNotEmpty()) "(lampiran)" else "…" } ?: "Belum ada pesan",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 2.dp),
                ) {
                    Tag(
                        if (s.mode == MODE_PLAN) "PLAN" else "BUILD",
                        container = if (s.mode == MODE_PLAN) cs.tertiary.copy(alpha = 0.18f) else cs.primaryContainer,
                        content = if (s.mode == MODE_PLAN) cs.tertiary else cs.primary,
                    )
                    if (s.projectName.isNotBlank() || s.projectPath.isNotBlank()) {
                        Tag(
                            s.projectName.ifBlank { File(s.projectPath).name },
                            icon = Icons.Rounded.FolderOpen,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    Text(
                        "$whenText · $count",
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.outline,
                        maxLines = 1,
                    )
                }
            }
            Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.size(40.dp)) { Icon(Icons.Rounded.MoreVert, "Menu") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(if (s.pinned) "Lepas sematan" else "Sematkan") }, onClick = { menu = false; onPin() })
                    DropdownMenuItem(
                        text = { Text(if (s.mode == MODE_PLAN) "Ubah ke mode Build" else "Ubah ke mode Plan") },
                        onClick = { menu = false; onToggleMode() },
                    )
                    DropdownMenuItem(text = { Text("Ganti nama") }, onClick = { menu = false; onRename() })
                    DropdownMenuItem(text = { Text("Izinkan semua tool sesi ini") }, onClick = { menu = false; onAllowAll() })
                    DropdownMenuItem(text = { Text("Reset izin sesi") }, onClick = { menu = false; onResetPermission() })
                    DropdownMenuItem(text = { Text("Hapus", color = cs.error) }, onClick = { menu = false; onDelete() })
                }
            }
        }
    }
}

/** Lembar "Sesi baru": folder proyek, nama, mode agen, dan opsi menyalin dari proyek lain. */
@Composable
private fun NewSessionSheet(vm: AppViewModel, onDismiss: () -> Unit, onStart: (String) -> Unit) {
    val data by vm.data.collectAsState()
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    var path by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf(data.settings.defaultMode.ifBlank { MODE_BUILD }) }
    var copyFrom by remember { mutableStateOf<ChatSession?>(null) }
    var copyMenu by remember { mutableStateOf(false) }
    var pickingFolder by remember { mutableStateOf(false) }
    var manualPath by remember { mutableStateOf(false) }
    var accessOk by remember { mutableStateOf(hasAllFilesAccess()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { accessOk = hasAllFilesAccess() }

    val existingFolder = remember(path) { path.isNotBlank() && File(path.trim()).isDirectory }
    val sources = remember(data.sessions) { data.sessions.filter { it.projectPath.isNotBlank() && File(it.projectPath).isDirectory } }

    if (pickingFolder) {
        FolderPickerDialog(
            initial = path,
            onDismiss = { pickingFolder = false },
            onPick = { picked ->
                path = picked
                if (name.isBlank()) name = File(picked).name
                pickingFolder = false
            },
            onRequestAccess = {
                FileAccess.openSettings(ctx)
                accessOk = hasAllFilesAccess()
            },
        )
    }

    NxSheet(
        onDismiss = onDismiss,
        title = "Sesi baru",
        subtitle = "Pilih folder kerja untuk agen",
        icon = Icons.Rounded.AutoAwesome,
        footer = {
            Button(
                onClick = {
                    val id = vm.newSession(
                        projectPath = path,
                        projectName = name,
                        mode = mode,
                        copyFromSessionId = copyFrom?.id,
                    )
                    onStart(id)
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(18.dp),
            ) { Text("Mulai sesi", fontWeight = FontWeight.Bold) }
        },
    ) {
        Text(
            "Semua tool file dan shell agen berjalan di folder proyek. Path di luarnya akan meminta izin. Folder boleh dikosongkan.",
            style = MaterialTheme.typography.bodySmall,
            color = cs.onSurfaceVariant,
        )
        if (!accessOk) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(cs.errorContainer)
                    .padding(12.dp),
            ) {
                Text(
                    "Izin \"Akses semua file\" belum aktif — folder di penyimpanan bersama mungkin tidak terbaca.",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onErrorContainer,
                )
                TextButton(onClick = {
                    FileAccess.openSettings(ctx)
                    accessOk = hasAllFilesAccess()
                }) { Text("Beri izin akses semua file") }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(
                onClick = { pickingFolder = true },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f).height(46.dp),
            ) {
                Icon(Icons.Rounded.FolderOpen, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Telusuri folder")
            }
            TextButton(onClick = { manualPath = !manualPath }) { Text(if (manualPath) "Sembunyikan" else "Ketik path") }
        }
        if (manualPath || path.isNotBlank()) {
            NxTextField(
                path,
                {
                    path = it
                    if (name.isBlank()) runCatching { File(it.trim()).name }.getOrNull()?.let { n -> if (n.isNotBlank()) name = n }
                },
                "Path folder",
                placeholder = "/storage/emulated/0/ruangkerja/proyek",
                mono = true,
            )
        }
        if (path.isNotBlank()) {
            Text(
                if (existingFolder) "✓ Folder ditemukan." else "Folder belum ada — akan dibuat saat agen menulis file.",
                style = MaterialTheme.typography.labelSmall,
                color = if (existingFolder) NxColors.Ok else cs.onSurfaceVariant,
            )
        }
        NxTextField(name, { name = it }, "Nama proyek", placeholder = "mis. Nexus Agent Android")

        Text("Mode agen", style = MaterialTheme.typography.titleSmall)
        SegmentedChoice(listOf(MODE_BUILD to "Build · akses penuh", MODE_PLAN to "Plan · hanya baca"), mode) { mode = it }

        Text("Salin dari proyek lain (opsional)", style = MaterialTheme.typography.titleSmall)
        Box {
            OutlinedButton(
                onClick = { copyMenu = true },
                shape = RoundedCornerShape(14.dp),
                enabled = sources.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().height(46.dp),
            ) {
                Text(
                    copyFrom?.let { it.projectName.ifBlank { File(it.projectPath).name } }
                        ?: if (sources.isEmpty()) "Belum ada proyek lain" else "Tidak menyalin",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(16.dp))
            }
            DropdownMenu(expanded = copyMenu, onDismissRequest = { copyMenu = false }) {
                DropdownMenuItem(text = { Text("Tidak menyalin") }, onClick = { copyMenu = false; copyFrom = null })
                sources.forEach { s ->
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(s.projectName.ifBlank { File(s.projectPath).name }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    s.projectPath,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = cs.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        },
                        onClick = { copyMenu = false; copyFrom = s },
                    )
                }
            }
        }
        if (copyFrom != null) {
            Text(
                "Isi folder proyek sumber disalin ke folder baru (kecuali build, .git, node_modules).",
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant,
            )
        }
    }
}
