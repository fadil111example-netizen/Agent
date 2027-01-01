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
import androidx.compose.material.icons.rounded.DeleteOutline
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.nexus.agent.linux.LinuxEnv
import com.nexus.agent.linux.LinuxManager
import com.nexus.agent.studio.Builder
import com.nexus.agent.studio.ProjectTemplate
import com.nexus.agent.studio.Studio
import com.nexus.agent.studio.StudioProject
import com.nexus.agent.studio.Toolchain
import com.nexus.agent.ui.EmptyState
import com.nexus.agent.ui.FolderPickerDialog
import com.nexus.agent.ui.IconBadge
import com.nexus.agent.ui.NxCard
import com.nexus.agent.ui.NxColors
import com.nexus.agent.ui.NxSheet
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
                                else { Builder.installToolchain(Toolchain.essentials); onToolchain() }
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
        item { SectionTitle("Proyek", Icons.Rounded.Build) }
        val list = projects
        if (list != null && list.isEmpty()) {
            item { EmptyState(Icons.Rounded.Code, "Belum ada proyek", "Buat dari template, impor ZIP, atau clone dari Git.") }
        }
        items(list.orEmpty(), key = { it.dir.path }) { p ->
            NxCard(onClick = { onOpen(p.dir) }) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Rounded.Code)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(p.modified)),
                            style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant,
                        )
                    }
                    Tag(p.kind)
                    IconButton(onClick = { deleting = p }) { Icon(Icons.Rounded.DeleteOutline, "Hapus", tint = cs.onSurfaceVariant) }
                }
            }
        }
    }

    if (creating) {
        NewProjectSheet(onDismiss = { creating = false }) { t, name, pkg ->
            Studio.create(t, name, pkg)
                .onSuccess { creating = false; version++; onOpen(it) }
                .onFailure { onMessage(it.message ?: "Gagal membuat proyek") }
        }
    }
    if (cloning) {
        var url by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { cloning = false },
            title = { Text("Clone repository Git") },
            text = { NxTextField(url, { url = it }, "URL https", placeholder = "https://github.com/user/repo.git") },
            confirmButton = {
                TextButton(enabled = url.startsWith("https://"), onClick = {
                    cloning = false
                    if (cloneRepo(url.trim(), onMessage)) onToolchain()
                }) { Text("Clone") }
            },
            dismissButton = { TextButton(onClick = { cloning = false }) { Text("Batal") } },
        )
    }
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
            if (Studio.delete(p.dir)) version++ else onMessage("Folder ini tidak bisa dihapus dari sini")
        }
    }
}

private fun cloneRepo(url: String, onMessage: (String) -> Unit): Boolean {
    val name = Studio.safeName(url.trimEnd('/').substringAfterLast('/').removeSuffix(".git")).ifBlank { "repo" }
    val target = File(Studio.root(), name)
    if (target.exists()) {
        onMessage("Folder $name sudah ada")
        return false
    }
    val started = LinuxManager.runTask("git clone $name") { sink ->
        if (!LinuxEnv.isInstalled() && !LinuxEnv.installBase(sink)) return@runTask false
        val path = LinuxEnv.canonical(target.absolutePath)
        val parent = LinuxEnv.canonical(Studio.root().absolutePath)
        // Clone di penyimpanan Linux dulu, lalu salin: /sdcard tidak mendukung semua operasi git.
        val cmd = "rm -rf /tmp/nx-clone && git clone --depth 1 -- ${Builder.quote(url)} /tmp/nx-clone && " +
            "mkdir -p ${Builder.quote(path)} && cp -r /tmp/nx-clone/. ${Builder.quote(path)}/ && rm -rf /tmp/nx-clone"
        LinuxEnv.exec(cmd, binds = LinuxEnv.bindsFor(parent), timeoutSec = 900) { sink.line(it.take(300)) } == 0
    }
    if (!started) onMessage("Tugas lain sedang berjalan")
    return started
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

@Composable
private fun NewProjectSheet(onDismiss: () -> Unit, onCreate: (ProjectTemplate, String, String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    var selected by remember { mutableStateOf(Studio.templates.first()) }
    var name by remember { mutableStateOf("AplikasiSaya") }
    var pkg by remember { mutableStateOf("com.contoh.aplikasi") }
    NxSheet(
        onDismiss = onDismiss,
        title = "Proyek baru",
        subtitle = "Pilih bahasa / framework",
        icon = Icons.Rounded.Add,
        footer = {
            androidx.compose.material3.Button(onClick = { onCreate(selected, name, pkg.trim()) }, modifier = Modifier.fillMaxWidth()) { Text("Buat proyek") }
        },
    ) {
        NxTextField(name, { name = it }, "Nama proyek")
        if (selected.android) NxTextField(pkg, { pkg = it }, "Nama paket")
        Studio.templates.forEach { t ->
            NxCard(onClick = { selected = t }) {
                Row(
                    Modifier.background(if (t == selected) cs.primaryContainer else Color.Transparent).padding(12.dp).fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(t.title, style = MaterialTheme.typography.titleSmall)
                        Text(t.desc, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    }
                    if (t == selected) Text("✓", color = cs.primary, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
