package com.nexus.agent.ui.studio

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.nexus.agent.linux.LinuxManager
import com.nexus.agent.studio.AppLauncher
import com.nexus.agent.studio.BuildResult
import com.nexus.agent.studio.BuildTracker
import com.nexus.agent.studio.Builder
import com.nexus.agent.studio.FileOps
import com.nexus.agent.studio.Problem
import com.nexus.agent.studio.RunController
import com.nexus.agent.studio.StudioStore
import com.nexus.agent.studio.TaskNode
import com.nexus.agent.studio.core.Paths
import com.nexus.agent.studio.sync.SyncManager
import com.nexus.agent.studio.sync.SyncStage
import com.nexus.agent.studio.sync.SyncStatus
import com.nexus.agent.ui.copyToClipboard
import com.nexus.agent.ui.studio.design.SegmentedChip
import com.nexus.agent.ui.studio.design.StudioButton
import com.nexus.agent.ui.studio.design.StudioDivider
import com.nexus.agent.ui.studio.design.Sd
import com.nexus.agent.ui.studio.design.Sx
import java.io.File
import java.text.DateFormat
import java.util.Date

private fun shareApk(ctx: Context, apk: File): String? = runCatching {
    val copy = File(ctx.cacheDir, "apk/${apk.name}").apply { parentFile?.mkdirs() }
    apk.copyTo(copy, overwrite = true)
    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", copy)
    val send = Intent(Intent.ACTION_SEND)
        .setType("application/vnd.android.package-archive")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(send, "Bagikan APK").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    null
}.getOrElse { "Tidak bisa membagikan: ${it.message}" }

private fun duration(ms: Long) = if (ms < 1000) "$ms ms" else "%.1f dtk".format(ms / 1000.0)

private fun openProblem(vm: StudioViewModel, p: Problem) {
    val f = File(p.file)
    // Hanya berkas di dalam proyek yang dibuka dari daftar error.
    if (f.isFile && Paths.inside(vm.root, f)) vm.open(f, p.line) else vm.say("Berkas di luar proyek: ${f.name}")
}

/** Panel Build: hasil, error yang bisa diketuk, pohon task, APK, dan riwayat. */
@Composable
fun BuildPanel(vm: StudioViewModel, result: BuildResult?, onFix: (BuildResult) -> Unit) {
    val c = Sx.colors
    val ctx = LocalContext.current
    val nodes by BuildTracker.tasks.collectAsState()
    val owner by BuildTracker.project.collectAsState()
    val busy by LinuxManager.busy.collectAsState()
    val data by StudioStore.state.collectAsState()
    val run by RunController.state.collectAsState()
    var view by remember { mutableStateOf("Task") }
    var closed by remember { mutableStateOf(emptySet<String>()) }
    val mine = if (owner == vm.root.absolutePath) nodes else emptyList()

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Sd.s, vertical = Sd.xs), verticalAlignment = Alignment.CenterVertically) {
            SegmentedChip(listOf("Task", "Riwayat"), view, { view = it })
            val title = when {
                busy != null -> busy.orEmpty()
                result == null -> ""
                result.success -> "Sukses · ${result.seconds} dtk"
                else -> "Gagal · ${result.problems.count { !it.warning }} error · ${result.seconds} dtk"
            }
            Text(
                title, Modifier.weight(1f).padding(horizontal = Sd.s), style = MaterialTheme.typography.labelMedium,
                color = if (busy != null || result == null) c.dim else if (result.success) c.ok else c.error,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (run.project == vm.root.absolutePath && run.message.isNotEmpty()) {
            Text(run.message, Modifier.padding(horizontal = Sd.m), style = MaterialTheme.typography.labelMedium, color = c.dim)
        }
        StudioDivider()
        if (view == "Riwayat") {
            val history = data.history.filter { it.project == vm.root.absolutePath }
            LazyColumn(Modifier.fillMaxSize()) {
                if (history.isEmpty()) item { Text("Belum ada riwayat build.", Modifier.padding(Sd.m), color = c.dim) }
                items(history) { r ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = Sd.m, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (r.success) Icons.Rounded.CheckCircle else Icons.Rounded.Error, null, Modifier.size(16.dp), tint = if (r.success) c.ok else c.error)
                        Text(r.action.substringAfterLast('|'), Modifier.weight(1f).padding(horizontal = Sd.s), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${r.seconds} dtk · " + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(r.time)),
                            style = MaterialTheme.typography.labelSmall, color = c.dim,
                        )
                    }
                }
            }
            return@Column
        }
        LazyColumn(Modifier.fillMaxSize()) {
            if (result != null && busy == null) {
                items(result.apks) { path ->
                    val apk = File(path)
                    Column(Modifier.fillMaxWidth().padding(horizontal = Sd.m, vertical = Sd.xs)) {
                        Text("${apk.name} · ${FileOps.humanSize(apk.length())}", style = MaterialTheme.typography.titleSmall)
                        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = Sd.xs), horizontalArrangement = Arrangement.spacedBy(Sd.s)) {
                            StudioButton("Pasang", { Builder.installApk(apk)?.let(vm::say) }, primary = true)
                            StudioButton("Buka", { AppLauncher.open(apk)?.let(vm::say) })
                            StudioButton("Bagikan", { shareApk(ctx, apk)?.let(vm::say) })
                        }
                    }
                }
                items(result.problems) { p ->
                    Row(Modifier.fillMaxWidth().clickable { openProblem(vm, p) }.padding(horizontal = Sd.m, vertical = 6.dp)) {
                        Icon(
                            if (p.warning) Icons.Rounded.Warning else Icons.Rounded.Error, null, Modifier.size(16.dp),
                            tint = if (p.warning) c.warn else c.error,
                        )
                        Column(Modifier.padding(start = Sd.s)) {
                            Text(p.message, style = MaterialTheme.typography.bodySmall)
                            Text("${File(p.file).name}:${p.line}", style = MaterialTheme.typography.labelSmall, color = c.accent)
                            if (p.hint.isNotEmpty()) Text(p.hint, style = MaterialTheme.typography.labelSmall, color = c.dim)
                        }
                    }
                }
                if (!result.success) {
                    item { StudioButton("Perbaiki dengan AI", { onFix(result) }, Modifier.padding(horizontal = Sd.m, vertical = Sd.xs)) }
                }
            }
            mine.groupBy { it.module }.forEach { (module, list) ->
                val open = module !in closed
                item(key = "m$module") {
                    Row(
                        Modifier.fillMaxWidth().clickable { closed = if (open) closed + module else closed - module }
                            .heightIn(min = 32.dp).padding(horizontal = Sd.s),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(if (open) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.KeyboardArrowRight, null, tint = c.dim)
                        TaskIcon(
                            when {
                                list.any { it.status == "FAILED" } -> "FAILED"
                                list.any { it.status == "RUNNING" } -> "RUNNING"
                                else -> "OK"
                            },
                        )
                        Text(if (module == ":") "proyek" else module, Modifier.weight(1f).padding(horizontal = Sd.s), style = MaterialTheme.typography.titleSmall)
                        Text("${list.size} task · ${duration(list.sumOf { it.millis })}", style = MaterialTheme.typography.labelSmall, color = c.dim)
                    }
                }
                if (open) items(list, key = { it.path }) { TaskRow(it) }
            }
            if (mine.isEmpty() && result == null) {
                item { Text("Belum ada build pada sesi ini. Tekan Run untuk memulai.", Modifier.padding(Sd.m), color = c.dim) }
            }
        }
    }
}

@Composable
private fun TaskIcon(status: String) {
    val c = Sx.colors
    when (status) {
        "RUNNING" -> CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
        "FAILED" -> Icon(Icons.Rounded.Error, "Gagal", Modifier.size(15.dp), tint = c.error)
        "OK" -> Icon(Icons.Rounded.CheckCircle, "Sukses", Modifier.size(15.dp), tint = c.ok)
        else -> Icon(Icons.Rounded.RemoveCircleOutline, status, Modifier.size(15.dp), tint = c.dim)
    }
}

@Composable
private fun TaskRow(node: TaskNode) {
    val c = Sx.colors
    Row(Modifier.fillMaxWidth().padding(start = 44.dp, end = Sd.s, top = 3.dp, bottom = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        TaskIcon(node.status)
        Text(node.name, Modifier.weight(1f).padding(horizontal = Sd.s), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            when (node.status) {
                "RUNNING" -> "berjalan"
                "OK", "FAILED" -> duration(node.millis)
                else -> node.status.lowercase()
            },
            style = MaterialTheme.typography.labelSmall, color = c.dim,
        )
    }
}

/** Panel Logs: keluaran mentah tugas Linux / sync terakhir. */
@Composable
fun LogsPanel(vm: StudioViewModel) {
    val c = Sx.colors
    val ctx = LocalContext.current
    val taskLog by LinuxManager.log.collectAsState()
    val syncStates by SyncManager.states.collectAsState()
    val sync = syncStates[vm.root.absolutePath]
    var source by remember { mutableStateOf(if (sync?.status == SyncStatus.FAILED) "Sync" else "Tugas") }
    val log = if (source == "Sync") sync?.log.orEmpty() else taskLog
    val list = rememberLazyListState()
    LaunchedEffect(log.size) { if (log.isNotEmpty()) list.scrollToItem(log.lastIndex) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Sd.s, vertical = Sd.xs), verticalAlignment = Alignment.CenterVertically) {
            SegmentedChip(listOf("Tugas", "Sync"), source, { source = it })
            Text(
                if (source == "Sync" && sync != null && sync.progress.downloaded > 0) {
                    "${sync.progress.downloaded} berkas diunduh · ${SyncStage.entries.indexOf(sync.progress.stage) + 1}/${SyncStage.entries.size}"
                } else "",
                Modifier.weight(1f).padding(horizontal = Sd.s), style = MaterialTheme.typography.labelSmall, color = c.dim,
            )
            StudioButton("Salin", { copyToClipboard(ctx, log.joinToString("\n")); vm.say("Log disalin") })
        }
        StudioDivider()
        LazyColumn(state = list, modifier = Modifier.fillMaxSize().padding(horizontal = Sd.s)) {
            if (log.isEmpty()) item { Text("Belum ada keluaran.", Modifier.padding(Sd.s), color = c.dim) }
            items(log) { Text(it, style = Sx.mono, color = c.dim) }
        }
    }
}
