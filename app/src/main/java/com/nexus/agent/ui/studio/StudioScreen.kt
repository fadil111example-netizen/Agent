package com.nexus.agent.ui.studio

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.nexus.agent.linux.LinuxEnv
import com.nexus.agent.linux.LinuxManager
import com.nexus.agent.studio.Builder
import com.nexus.agent.studio.Studio
import com.nexus.agent.studio.StudioProject
import com.nexus.agent.studio.Toolchain
import com.nexus.agent.ui.EmptyState
import com.nexus.agent.ui.FolderPickerDialog
import com.nexus.agent.ui.IconBadge
import com.nexus.agent.ui.NxCard
import com.nexus.agent.ui.NxColors
import com.nexus.agent.ui.NxTextField
import com.nexus.agent.ui.ScreenHeader
import com.nexus.agent.ui.SectionTitle
import com.nexus.agent.ui.Tag
import com.nexus.agent.ui.brandBrush
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.saveable.rememberSaveable
import com.nexus.agent.studio.FileOps
import com.nexus.agent.studio.Git
import com.nexus.agent.studio.StudioStore
import com.nexus.agent.studio.TaskQueue
import com.nexus.agent.studio.TaskStatus
import com.nexus.agent.studio.core.GitParse

private fun requestAllFiles(ctx: android.content.Context) {
    if (Build.VERSION.SDK_INT < 30) return
    runCatching {
        ctx.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${ctx.packageName}")))
    }.onFailure { runCatching { ctx.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) } }
}

@Composable
fun StudioScreen(
    pad: PaddingValues,
    state: LazyListState,
    onOpen: (File) -> Unit,
    onToolchain: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    val busy by LinuxManager.busy.collectAsState()
    val projects by produceState<List<StudioProject>?>(null, version, busy) { value = withContext(Dispatchers.IO) { Studio.list() } }
    val ready by produceState(false, version, busy) { value = withContext(Dispatchers.IO) { Toolchain.essentials.all { Toolchain.installed(it) } } }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { version++ }

    val data by StudioStore.state.collectAsState()
    val tasks by TaskQueue.tasks.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("Semua") }
    var menuFor by remember { mutableStateOf<String?>(null) }
    var renaming by remember { mutableStateOf<StudioProject?>(null) }
    var exporting by remember { mutableStateOf<File?>(null) }
    var settings by remember { mutableStateOf(false) }
    var guide by remember { mutableStateOf(false) }
    val sizes by produceState(emptyMap<String, Long>(), projects) {
        val found = mutableMapOf<String, Long>()
        projects.orEmpty().forEach { p ->
            found[p.dir.path] = withContext(Dispatchers.IO) { FileOps.size(p.dir).first }
            value = found.toMap()
        }
    }
    val branches by produceState(emptyMap<String, String>(), projects) {
        value = withContext(Dispatchers.IO) { projects.orEmpty().mapNotNull { p -> Git.branchOf(p.dir)?.let { p.dir.path to it } }.toMap() }
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val dir = exporting
        if (uri != null && dir != null) scope.launch {
            withContext(Dispatchers.IO) { Studio.exportZip(dir, uri) }
                .onSuccess { onMessage("$it berkas diekspor") }
                .onFailure { onMessage("Ekspor gagal: ${it.message}") }
        }
    }
    fun projectOp(block: () -> Result<File>) {
        scope.launch {
            withContext(Dispatchers.IO) { block() }.onSuccess { version++ }.onFailure { onMessage(it.message ?: "Gagal") }
        }
    }

    var creating by remember { mutableStateOf(false) }
    var cloning by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<StudioProject?>(null) }

    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            onMessage("Mengimpor ZIP…")
            withContext(Dispatchers.IO) { Studio.importZip(uri) }
                .onSuccess { version++; onOpen(it) }
                .onFailure { onMessage("Impor gagal: ${it.message}") }
        }
    }

    LazyColumn(
        state = state,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 14.dp, end = 14.dp,
            top = pad.calculateTopPadding() + 6.dp, bottom = pad.calculateBottomPadding() + 10.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            ScreenHeader("Studio", "Tulis, build, dan jalankan kode di HP", Icons.Rounded.Code)
        }
        item {
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(brandBrush()).padding(18.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        if (ready) "Toolchain siap ⚡" else "Siapkan toolchain build",
                        style = MaterialTheme.typography.titleLarge, color = cs.onPrimary,
                    )
                    Text(
                        if (ready) "JDK 17 · Android SDK · Gradle aktif. Buat proyek lalu tekan ▶."
                        else "Sekali ketuk: Linux, JDK 17, Android SDK 34/35, dan Gradle dipasang otomatis.",
                        style = MaterialTheme.typography.bodySmall, color = cs.onPrimary.copy(alpha = 0.85f),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!ready && busy == null) {
                            TextButton(onClick = {
                                if (!LinuxEnv.prootReady()) onMessage("proot tidak ada di APK ini. Build ulang APK dengan internet aktif.")
                                else { Builder.queueToolchain(Toolchain.essentials); onToolchain() }
                            }) { Text("Pasang sekarang", color = cs.onPrimary, fontWeight = FontWeight.Bold) }
                        }
                        TextButton(onClick = onToolchain) { Text(if (busy != null) "Lihat progres" else "Kelola komponen", color = cs.onPrimary) }
                    }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Action("Baru", Icons.Rounded.Add, Modifier.weight(1f)) { creating = true }
                Action("ZIP", Icons.Rounded.FolderZip, Modifier.weight(1f)) {
                    zipPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
                }
                Action("Git", Icons.Rounded.Download, Modifier.weight(1f)) { cloning = true }
                Action("Buka", Icons.Rounded.FolderOpen, Modifier.weight(1f)) { picking = true }
            }
        }
        if (Build.VERSION.SDK_INT >= 30 && !Studio.hasAllFiles()) {
            item {
                NxCard(onClick = { requestAllFiles(ctx) }) {
                    Text(
                        "Proyek kini disimpan privat di dalam aplikasi. Ketuk untuk memberi \"Akses semua file\" agar tersimpan di /sdcard/NexusProjects.",
                        Modifier.padding(14.dp), style = MaterialTheme.typography.bodySmall, color = NxColors.Warn,
                    )
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionTitle("Proyek", Icons.Rounded.Build, Modifier.weight(1f))
                TextButton(onClick = { guide = true }) { Text("Panduan") }
                IconButton(onClick = { settings = true }) { Icon(Icons.Rounded.Settings, "Pengaturan Studio") }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                NxTextField(query, { query = it }, "Cari proyek")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("recent" to "Terakhir dibuka", "name" to "Nama", "modified" to "Diubah", "size" to "Ukuran").forEach { (id, label) ->
                        FilterChip(data.sort == id, { StudioStore.update { it.copy(sort = id) } }, { Text(label) })
                    }
                }
                val kinds = listOf("Semua") + projects.orEmpty().map { it.kind }.distinct()
                if (kinds.size > 2) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        kinds.forEach { k -> FilterChip(filter == k, { filter = k }, { Text(k) }) }
                    }
                }
                if (projects != null && sizes.size == projects?.size && sizes.isNotEmpty()) {
                    Text(
                        "Pemakaian: ${FileOps.humanSize(sizes.values.sum())} · kosong ${FileOps.humanSize(Studio.root().usableSpace)}",
                        style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant,
                    )
                }
                tasks.lastOrNull { it.status == TaskStatus.RUNNING }?.let { t ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("⏳ ${t.name}", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        TextButton(onClick = onToolchain) { Text("Lihat") }
                        TextButton(onClick = { TaskQueue.cancel(t.id) }) { Text("Batal") }
                    }
                }
            }
        }
        val all = projects
        if (all == null) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        val list = all?.filter { (query.isBlank() || it.name.contains(query.trim(), true)) && (filter == "Semua" || it.kind == filter) }
            ?.sortedWith(
                compareByDescending<StudioProject> { it.dir.path in data.pinned }.then(
                    when (data.sort) {
                        "name" -> compareBy { it.name.lowercase() }
                        "modified" -> compareByDescending { it.modified }
                        "size" -> compareByDescending { sizes[it.dir.path] ?: 0L }
                        else -> compareByDescending { data.recent[it.dir.path] ?: 0L }
                    },
                ),
            )
        if (all != null && all.isEmpty()) {
            item { EmptyState(Icons.Rounded.Code, "Belum ada proyek", "Buat dari template, impor ZIP, atau clone dari Git.") }
        } else if (list != null && list.isEmpty()) {
            item { EmptyState(Icons.Rounded.Code, "Tidak ada yang cocok", "Ubah kata pencarian atau filter.") }
        }
        items(list.orEmpty(), key = { it.dir.path }) { p ->
            NxCard(onClick = { StudioStore.touchRecent(p.dir.path); onOpen(p.dir) }) {
                Row(Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(if (p.dir.path in data.pinned) Icons.Rounded.PushPin else Icons.Rounded.Code)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val opened = data.recent[p.dir.path]
                        Text(
                            (if (opened != null) "Dibuka " else "Diubah ") +
                                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(opened ?: p.modified)) +
                                (sizes[p.dir.path]?.let { " · " + FileOps.humanSize(it) } ?: ""),
                            style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant,
                        )
                        branches[p.dir.path]?.let { Text("⎇ $it", style = MaterialTheme.typography.labelSmall, color = cs.primary) }
                    }
                    Tag(p.kind)
                    Box {
                        IconButton(onClick = { menuFor = p.dir.path }) { Icon(Icons.Rounded.MoreVert, "Menu proyek ${p.name}") }
                        DropdownMenu(menuFor == p.dir.path, { menuFor = null }) {
                            @Composable
                            fun item(label: String, action: () -> Unit) =
                                DropdownMenuItem(text = { Text(label) }, onClick = { menuFor = null; action() })
                            item(if (p.dir.path in data.pinned) "Lepas pin" else "Pin") { StudioStore.togglePin(p.dir.path) }
                            item("Ganti nama") { renaming = p }
                            item("Duplikat") { onMessage("Menduplikat…"); projectOp { Studio.duplicate(p.dir) } }
                            item("Ekspor ZIP") { exporting = p.dir; exporter.launch("${p.name}.zip") }
                            item("Hapus") { deleting = p }
                        }
                    }
                }
            }
        }
    }

    if (creating) {
        NewProjectSheet(onDismiss = { creating = false }) { t, name, pkg, min, target ->
            scope.launch {
                withContext(Dispatchers.IO) { Studio.create(t, name, pkg, min, target) }
                    .onSuccess { creating = false; version++; onOpen(it) }
                    .onFailure { onMessage(it.message ?: "Gagal membuat proyek") }
            }
        }
    }
    if (cloning) {
        var url by remember { mutableStateOf("") }
        var branch by remember { mutableStateOf("") }
        var shallow by remember { mutableStateOf(true) }
        val name = Studio.safeName(url.trim().trimEnd('/').substringAfterLast('/').removeSuffix(".git")).ifBlank { "repo" }
        val valid = url.startsWith("https://") && '@' !in url && (branch.isBlank() || GitParse.validBranch(branch.trim()))
        AlertDialog(
            onDismissRequest = { cloning = false },
            title = { Text("Clone repository Git") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    NxTextField(url, { url = it }, "URL https", placeholder = "https://github.com/user/repo.git")
                    NxTextField(branch, { branch = it }, "Branch (kosong = bawaan)")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(shallow, { shallow = it })
                        Text("Dangkal (50 commit terakhir, lebih cepat)")
                    }
                    Text(
                        "Repo privat memakai token di Pengaturan Studio (jangan taruh token di URL).",
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            },
            confirmButton = {
                TextButton(enabled = valid, onClick = {
                    cloning = false
                    val target = File(Studio.root(), name)
                    if (target.exists()) onMessage("Folder $name sudah ada")
                    else {
                        Git.clone(url.trim(), branch.trim(), shallow, target) { dir ->
                            onMessage(if (dir != null) "Clone ${dir.name} selesai" else "Clone gagal, lihat log")
                        }
                        onToolchain()
                    }
                }) { Text("Clone") }
            },
            dismissButton = { TextButton(onClick = { cloning = false }) { Text("Batal") } },
        )
    }
    renaming?.let { p ->
        InputDialog("Ganti nama proyek", "Nama baru", p.name, onDismiss = { renaming = null }) { n -> projectOp { Studio.rename(p.dir, n) } }
    }
    if (settings) StudioSettingsSheet(onDismiss = { settings = false }) { guide = true }
    if (guide) GuideDialog { guide = false }
    if (picking) {
        FolderPickerDialog(
            initial = Studio.root().path,
            onDismiss = { picking = false },
            onPick = { picking = false; onOpen(File(it)) },
            onRequestAccess = { requestAllFiles(ctx) },
        )
    }
    deleting?.let { p ->
        ConfirmDialog("Hapus ${p.name}?", "Seluruh berkas proyek akan dihapus permanen.", onDismiss = { deleting = null }) {
            scope.launch {
                if (withContext(Dispatchers.IO) { Studio.delete(p.dir) }) version++ else onMessage("Folder ini tidak bisa dihapus dari sini")
            }
        }
    }
}

@Composable
private fun Action(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = modifier, shape = RoundedCornerShape(18.dp), contentPadding = PaddingValues(vertical = 10.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null, Modifier.size(22.dp))
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }
}

