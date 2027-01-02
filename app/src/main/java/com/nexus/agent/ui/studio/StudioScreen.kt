package com.nexus.agent.ui.studio

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.nexus.agent.linux.LinuxEnv
import com.nexus.agent.linux.LinuxManager
import com.nexus.agent.studio.Builder
import com.nexus.agent.studio.FileOps
import com.nexus.agent.studio.Git
import com.nexus.agent.studio.Studio
import com.nexus.agent.studio.StudioProject
import com.nexus.agent.studio.StudioStore
import com.nexus.agent.studio.TaskQueue
import com.nexus.agent.studio.TaskStatus
import com.nexus.agent.studio.Toolchain
import com.nexus.agent.ui.FolderPickerDialog
import com.nexus.agent.ui.studio.design.ProjectCard
import com.nexus.agent.ui.studio.design.Sd
import com.nexus.agent.ui.studio.design.SegmentedChip
import com.nexus.agent.ui.studio.design.StudioButton
import com.nexus.agent.ui.studio.design.StudioDivider
import com.nexus.agent.ui.studio.design.StudioEmptyState
import com.nexus.agent.ui.studio.design.StudioField
import com.nexus.agent.ui.studio.design.StudioIconButton
import com.nexus.agent.ui.studio.design.StudioTheme
import com.nexus.agent.ui.studio.design.Sx
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private fun requestAllFiles(ctx: Context) {
    if (Build.VERSION.SDK_INT < 30) return
    runCatching {
        ctx.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${ctx.packageName}")))
    }.onFailure { runCatching { ctx.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) } }
}

private val sorts = listOf("Terakhir" to "recent", "Nama" to "name", "Diubah" to "modified", "Ukuran" to "size")

/** Home Studio ("Welcome"). */
@Composable
fun StudioScreen(
    pad: PaddingValues,
    state: LazyListState,
    onOpen: (File) -> Unit,
    onToolchain: () -> Unit,
    onMessage: (String) -> Unit,
) = StudioTheme {
    val c = Sx.colors
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    val busy by LinuxManager.busy.collectAsState()
    val data by StudioStore.state.collectAsState()
    val tasks by TaskQueue.tasks.collectAsState()
    val projects by produceState<List<StudioProject>?>(null, version, busy) { value = withContext(Dispatchers.IO) { Studio.list() } }
    val missing by produceState<List<String>?>(null, version, busy) {
        value = withContext(Dispatchers.IO) { Toolchain.essentials.filterNot { Toolchain.installed(it) } }
    }
    val branches by produceState(emptyMap<String, String>(), projects) {
        value = withContext(Dispatchers.IO) { projects.orEmpty().mapNotNull { p -> Git.branchOf(p.dir)?.let { p.dir.path to it } }.toMap() }
    }
    val sizes by produceState(emptyMap<String, Long>(), projects, data.sort) {
        if (data.sort == "size") value = withContext(Dispatchers.IO) { projects.orEmpty().associate { it.dir.path to FileOps.size(it.dir).first } }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { version++ }

    var searching by rememberSaveable { mutableStateOf(false) }
    var sorting by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var creating by rememberSaveable { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var cloning by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    var guide by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<StudioProject?>(null) }
    var deleting by remember { mutableStateOf<StudioProject?>(null) }
    var exporting by remember { mutableStateOf<File?>(null) }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val dir = exporting
        if (uri != null && dir != null) scope.launch {
            withContext(Dispatchers.IO) { Studio.exportZip(dir, uri) }
                .onSuccess { onMessage("$it berkas diekspor") }
                .onFailure { onMessage("Ekspor gagal: ${it.message}") }
        }
    }
    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            onMessage("Mengimpor ZIP…")
            withContext(Dispatchers.IO) { Studio.importZip(uri) }
                .onSuccess { version++; onOpen(it) }
                .onFailure { onMessage("Impor gagal: ${it.message}") }
        }
    }

    fun projectOp(block: () -> Result<File>) {
        scope.launch {
            withContext(Dispatchers.IO) { block() }.onSuccess { version++ }.onFailure { onMessage(it.message ?: "Gagal") }
        }
    }

    fun installToolchain() {
        if (!LinuxEnv.prootReady()) onMessage("proot tidak ada di APK ini. Build ulang APK dengan internet aktif.")
        else {
            Builder.queueToolchain(Toolchain.essentials)
            onToolchain()
        }
    }

    Box(Modifier.fillMaxSize().background(c.bg)) {
        LazyColumn(
            state = state,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding() + Sd.m),
        ) {
            item(key = "header") {
                Row(Modifier.fillMaxWidth().padding(start = Sd.l, end = Sd.s, top = Sd.s), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Nexus Studio", style = MaterialTheme.typography.titleLarge, color = c.text)
                        Text("Selamat datang", style = MaterialTheme.typography.labelMedium, color = c.dim)
                    }
                    StudioIconButton(Icons.Rounded.Settings, "Pengaturan Studio", { settings = true })
                }
            }
            item(key = "toolchain") {
                val lack = missing
                val color = when {
                    lack == null -> c.dim
                    lack.isEmpty() -> c.ok
                    else -> c.warn
                }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = Sd.m, vertical = Sd.xs).clip(RoundedCornerShape(Sd.radiusM))
                        .background(c.panel).border(Sd.line, c.line, RoundedCornerShape(Sd.radiusM))
                        .clickable(onClick = onToolchain).heightIn(min = 40.dp).padding(horizontal = Sd.m),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(color))
                    Text(
                        when {
                            busy != null -> busy.orEmpty()
                            lack == null -> "Memeriksa toolchain…"
                            lack.isEmpty() -> "Toolchain siap · JDK, Android SDK, Gradle"
                            else -> "Toolchain belum lengkap: ${lack.joinToString()}"
                        },
                        Modifier.weight(1f).padding(horizontal = Sd.s), style = MaterialTheme.typography.labelLarge, color = c.text,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    if (busy == null && !lack.isNullOrEmpty()) TextButton(onClick = { installToolchain() }) { Text("Pasang") }
                    else Icon(Icons.Rounded.ChevronRight, "Kelola toolchain", tint = c.dim)
                }
            }
            items(tasks.filter { it.status == TaskStatus.RUNNING || it.status == TaskStatus.QUEUED }, key = { "task${it.id}" }) { t ->
                Row(Modifier.fillMaxWidth().padding(horizontal = Sd.l), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        (if (t.status == TaskStatus.RUNNING) "Berjalan: " else "Antre: ") + t.name,
                        Modifier.weight(1f).clickable(onClick = onToolchain), style = MaterialTheme.typography.labelMedium,
                        color = c.dim, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    TextButton(onClick = { TaskQueue.cancel(t.id) }) { Text("Batal") }
                }
            }
            item(key = "actions") {
                Column(Modifier.padding(horizontal = Sd.m, vertical = Sd.s), verticalArrangement = Arrangement.spacedBy(Sd.s)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(Sd.s)) {
                        ActionTile("Proyek Baru", "Dari template", Icons.Rounded.Add, Modifier.weight(1f)) { creating = true }
                        ActionTile("Buka", "Folder proyek", Icons.Rounded.FolderOpen, Modifier.weight(1f)) { picking = true }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(Sd.s)) {
                        ActionTile("Clone Git", "Dari URL https", Icons.Rounded.Download, Modifier.weight(1f)) { cloning = true }
                        ActionTile("Impor ZIP", "Arsip proyek", Icons.Rounded.FolderZip, Modifier.weight(1f)) {
                            zipPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
                        }
                    }
                }
            }
            if (Build.VERSION.SDK_INT >= 30 && !Studio.hasAllFiles()) {
                item(key = "storage") {
                    Text(
                        "Proyek disimpan privat. Ketuk untuk memberi Akses semua file (/sdcard/NexusProjects).",
                        Modifier.fillMaxWidth().clickable { requestAllFiles(ctx) }.padding(horizontal = Sd.l, vertical = Sd.s),
                        style = MaterialTheme.typography.labelMedium, color = c.warn,
                    )
                }
            }
            item(key = "recentHeader") {
                Row(Modifier.fillMaxWidth().padding(start = Sd.l, end = Sd.s), verticalAlignment = Alignment.CenterVertically) {
                    Text("PROYEK TERBARU", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = c.dim)
                    StudioIconButton(Icons.Rounded.Search, "Cari proyek", { searching = !searching; if (!searching) query = "" }, selected = searching, tint = c.dim)
                    StudioIconButton(Icons.AutoMirrored.Rounded.Sort, "Urutkan", { sorting = !sorting }, selected = sorting, tint = c.dim)
                }
                AnimatedVisibility(searching) {
                    StudioField(query, { query = it }, "Cari nama proyek", Modifier.padding(horizontal = Sd.m))
                }
                AnimatedVisibility(sorting) {
                    SegmentedChip(
                        sorts.map { it.first }, sorts.firstOrNull { it.second == data.sort }?.first ?: "Terakhir",
                        { label -> StudioStore.update { d -> d.copy(sort = sorts.first { it.first == label }.second) } },
                        Modifier.padding(horizontal = Sd.m, vertical = Sd.xs),
                    )
                }
                StudioDivider()
            }
            val all = projects
            if (all == null) item(key = "loading") { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            val list = all.orEmpty()
                .filter { query.isBlank() || it.name.contains(query.trim(), true) }
                .sortedWith(
                    compareByDescending<StudioProject> { it.dir.path in data.pinned }.then(
                        when (data.sort) {
                            "name" -> compareBy { it.name.lowercase() }
                            "modified" -> compareByDescending { it.modified }
                            "size" -> compareByDescending { sizes[it.dir.path] ?: 0L }
                            else -> compareByDescending { data.recent[it.dir.path] ?: 0L }
                        },
                    ),
                )
            if (all != null && list.isEmpty()) {
                item(key = "empty") {
                    StudioEmptyState(
                        Icons.Rounded.Code,
                        if (all.isEmpty()) "Belum ada proyek" else "Tidak ada yang cocok",
                        if (all.isEmpty()) "Buat dari template, impor ZIP, atau clone dari Git." else "Ubah kata pencarian.",
                        Modifier.fillMaxWidth(),
                    )
                }
            }
            items(list, key = { it.dir.path }) { p ->
                val pinned = p.dir.path in data.pinned
                ProjectCard(
                    name = p.name,
                    path = p.dir.path.replace("/storage/emulated/0", "~sdcard"),
                    kind = p.kind,
                    branch = branches[p.dir.path],
                    time = DateUtils.getRelativeTimeSpanString(data.recent[p.dir.path] ?: p.modified).toString() +
                        (sizes[p.dir.path]?.let { " · " + FileOps.humanSize(it) } ?: ""),
                    pinned = pinned,
                    onClick = { StudioStore.touchRecent(p.dir.path); onOpen(p.dir) },
                    menu = listOf(
                        "Buka" to { onOpen(p.dir) },
                        (if (pinned) "Lepas pin" else "Pin") to { StudioStore.togglePin(p.dir.path) },
                        "Ganti nama" to { renaming = p },
                        "Duplikat" to { onMessage("Menduplikat…"); projectOp { Studio.duplicate(p.dir) } },
                        "Ekspor ZIP" to { exporting = p.dir; exporter.launch("${p.name}.zip") },
                        "Hapus" to { deleting = p },
                    ),
                )
                StudioDivider()
            }
        }
    }

    if (creating) {
        NewProjectScreen(
            onDismiss = { creating = false },
            working = working,
            onCreate = { spec, parent ->
                working = true
                scope.launch {
                    withContext(Dispatchers.IO) { Studio.create(spec, parent) }
                        .onSuccess { creating = false; version++; StudioStore.touchRecent(it.absolutePath); onOpen(it) }
                        .onFailure { onMessage(it.message ?: "Gagal membuat proyek") }
                    working = false
                }
            },
        )
    }
    if (cloning) {
        var url by remember { mutableStateOf("") }
        var branch by remember { mutableStateOf("") }
        var shallow by remember { mutableStateOf(true) }
        val name = Studio.safeName(url.trim().trimEnd('/').substringAfterLast('/').removeSuffix(".git")).ifBlank { "repo" }
        val valid = url.trim().startsWith("https://") && '@' !in url
        AlertDialog(
            onDismissRequest = { cloning = false },
            title = { Text("Clone repositori Git") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Sd.s)) {
                    StudioField(url, { url = it }, "URL https://", support = "Folder: $name")
                    StudioField(branch, { branch = it }, "Branch (opsional)")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(shallow, { shallow = it })
                        Text("Dangkal (50 commit terakhir)")
                    }
                    Text("Repo privat memakai token di Pengaturan Studio.", style = MaterialTheme.typography.labelSmall)
                }
            },
            confirmButton = {
                TextButton(enabled = valid, onClick = {
                    cloning = false
                    val target = File(Studio.root(), name)
                    if (target.exists()) onMessage("Folder $name sudah ada")
                    else {
                        Git.clone(url.trim(), branch.trim(), shallow, target) { dir ->
                            onMessage(if (dir != null) "Clone ${dir.name} selesai" else "Clone gagal, lihat log di Toolchain")
                            version++
                        }
                        onMessage("Clone dimulai…")
                    }
                }) { Text("Clone") }
            },
            dismissButton = { TextButton(onClick = { cloning = false }) { Text("Batal") } },
        )
    }
    renaming?.let { p ->
        InputDialog("Ganti nama proyek", "Nama baru", p.name, onDismiss = { renaming = null }) { n -> projectOp { Studio.rename(p.dir, n) } }
    }
    deleting?.let { p ->
        ConfirmDialog("Hapus ${p.name}?", "Seluruh berkas proyek akan dihapus permanen.", onDismiss = { deleting = null }) {
            scope.launch {
                if (withContext(Dispatchers.IO) { Studio.delete(p.dir) }) version++ else onMessage("Folder ini tidak bisa dihapus dari sini")
            }
        }
    }
    if (settings) StudioSettingsSheet(onDismiss = { settings = false }) { guide = true }
    if (guide) GuideDialog { guide = false }
    if (picking) {
        FolderPickerDialog(
            initial = Studio.root().path,
            onDismiss = { picking = false },
            onPick = { picking = false; StudioStore.touchRecent(it); onOpen(File(it)) },
            onRequestAccess = { requestAllFiles(ctx) },
        )
    }
    val lack = missing
    if (!data.prefs.onboarded && lack != null) {
        OnboardingDialog(
            missing = lack,
            onInstall = { StudioStore.prefs { it.copy(onboarded = true) }; installToolchain() },
            onDismiss = { StudioStore.prefs { it.copy(onboarded = true) } },
        )
    }
}

@Composable
private fun ActionTile(title: String, hint: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    val c = Sx.colors
    Row(
        modifier.clip(RoundedCornerShape(Sd.radiusM)).background(c.panel).border(Sd.line, c.line, RoundedCornerShape(Sd.radiusM))
            .clickable(onClick = onClick).heightIn(min = 56.dp).padding(horizontal = Sd.m, vertical = Sd.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = c.accent)
        Column(Modifier.padding(start = Sd.s)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(hint, style = MaterialTheme.typography.labelSmall, color = c.dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Pemeriksaan pertama kali: toolchain, ruang penyimpanan, RAM. */
@Composable
private fun OnboardingDialog(missing: List<String>, onInstall: () -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val c = Sx.colors
    val freeGb = remember { ctx.filesDir.usableSpace / 1_073_741_824.0 }
    val ramGb = remember {
        val info = ActivityManager.MemoryInfo()
        (ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(info)
        info.totalMem / 1_073_741_824.0
    }

    @Composable
    fun check(ok: Boolean, title: String, detail: String) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(if (ok) c.ok else c.warn))
            Column(Modifier.padding(start = Sd.s)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = c.dim)
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Siapkan Studio") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Sd.m)) {
                check(missing.isEmpty(), "Toolchain", if (missing.isEmpty()) "Terpasang." else "Belum ada: ${missing.joinToString()}")
                check(
                    freeGb >= 5, "Ruang kosong %.1f GB".format(freeGb),
                    if (freeGb >= 5) "Cukup untuk SDK dan cache Gradle." else "Disarankan minimal 5 GB.",
                )
                check(
                    ramGb >= 5.5, "RAM %.1f GB".format(ramGb),
                    if (ramGb >= 5.5) "Cukup untuk build Compose." else "Build besar bisa kehabisan memori; tutup aplikasi lain saat build.",
                )
            }
        },
        confirmButton = {
            if (missing.isNotEmpty()) StudioButton("Pasang toolchain", onInstall, primary = true)
            else TextButton(onClick = onDismiss) { Text("Mulai") }
        },
        dismissButton = { if (missing.isNotEmpty()) TextButton(onClick = onDismiss) { Text("Nanti") } },
    )
}
