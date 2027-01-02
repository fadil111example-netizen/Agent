package com.nexus.agent.ui.studio

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexus.agent.linux.LinuxEnv
import com.nexus.agent.linux.LinuxManager
import com.nexus.agent.studio.AppLauncher
import com.nexus.agent.studio.BuildResult
import com.nexus.agent.studio.Builder
import com.nexus.agent.studio.Problem
import com.nexus.agent.studio.StudioStore
import com.nexus.agent.studio.TaskQueue
import com.nexus.agent.studio.TaskStatus
import com.nexus.agent.studio.core.CodeOps
import com.nexus.agent.studio.core.FileChange
import com.nexus.agent.studio.core.Search
import com.nexus.agent.studio.core.SearchHit
import com.nexus.agent.studio.core.SearchOptions
import com.nexus.agent.ui.NxColors
import com.nexus.agent.ui.NxTextField
import com.nexus.agent.ui.copyToClipboard
import com.nexus.agent.ui.studio.editor.replaceAllText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

@Composable
fun OutputPanel(vm: StudioViewModel, result: BuildResult?, onFix: (BuildResult) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    val log by LinuxManager.log.collectAsState()
    val busy by LinuxManager.busy.collectAsState()
    val progress by LinuxManager.progress.collectAsState()
    val tasks by TaskQueue.tasks.collectAsState()
    val data by StudioStore.state.collectAsState()
    val list = rememberLazyListState()
    var showHistory by remember { mutableStateOf(false) }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(busy) {
        while (busy != null) {
            now = System.currentTimeMillis()
            kotlinx.coroutines.delay(1000)
        }
    }
    LaunchedEffect(log.size) { if (log.isNotEmpty()) list.scrollToItem(log.lastIndex) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            val running = tasks.lastOrNull { it.status == TaskStatus.RUNNING }
            val title = when {
                busy != null -> "⏳ $busy" + (running?.let { " · ${(now - it.startedAt).coerceAtLeast(0) / 1000} dtk" } ?: "")
                result != null && result.success -> "✔ Sukses · ${result.seconds} dtk"
                result != null -> "✖ Gagal · ${result.problems.count { !it.warning }} error"
                else -> "Siap"
            }
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                color = if (busy == null && result != null) (if (result.success) NxColors.Ok else NxColors.Danger) else cs.onSurface,
            )
            if (busy != null) IconButton(onClick = { LinuxManager.cancel() }) { Icon(Icons.Rounded.Stop, "Batalkan tugas", tint = NxColors.Danger) }
            IconButton(onClick = { copyToClipboard(ctx, log.joinToString("\n")); vm.say("Log disalin") }) { Icon(Icons.Rounded.ContentCopy, "Salin log") }
            TextButton(onClick = { showHistory = true }) { Text("Riwayat") }
        }
        if (busy != null) {
            if (progress > 0) LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
            else LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        tasks.filter { it.status == TaskStatus.QUEUED }.forEach { t ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Antre: ${t.name}", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, maxLines = 1)
                TextButton(onClick = { TaskQueue.cancel(t.id) }) { Text("Batal") }
            }
        }
        if (result != null && busy == null) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                result.apks.forEach { path ->
                    Button(onClick = { Builder.installApk(File(path))?.let(vm::say) }) { Text("Pasang ${File(path).name}") }
                    OutlinedButton(onClick = { AppLauncher.open(File(path))?.let(vm::say) }) { Text("Buka aplikasi") }
                }
                if (!result.success) OutlinedButton(onClick = { onFix(result) }) { Text("Perbaiki dengan AI") }
            }
            if (result.apks.isNotEmpty()) {
                Text(
                    "Logcat aplikasi lain tidak bisa dibaca dari sini: Android membatasi izin READ_LOGS untuk aplikasi sistem/ADB.",
                    Modifier.padding(horizontal = 12.dp),
                    style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant,
                )
            }
        }
        LazyColumn(state = list, modifier = Modifier.weight(1f).fillMaxWidth().background(cs.background).padding(8.dp)) {
            if (log.isEmpty()) item { Text("Belum ada keluaran. Tekan ▶ untuk menjalankan.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant) }
            items(log) { Text(it, fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp, color = cs.onSurfaceVariant) }
        }
    }
    if (showHistory) {
        val history = data.history.filter { it.project == vm.root.absolutePath }
        AlertDialog(
            onDismissRequest = { showHistory = false },
            title = { Text("Riwayat build") },
            text = {
                LazyColumn {
                    if (history.isEmpty()) item { Text("Belum ada riwayat.") }
                    items(history) { r ->
                        Text(
                            "${if (r.success) "✔" else "✖"} ${r.action} · ${r.seconds} dtk · ${r.errors} error\n" +
                                DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(r.time)),
                            Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            color = if (r.success) NxColors.Ok else NxColors.Danger,
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showHistory = false }) { Text("Tutup") } },
        )
    }
}

@Composable
fun ProblemsPanel(vm: StudioViewModel, problems: List<Problem>) {
    val cs = MaterialTheme.colorScheme
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        if (problems.isEmpty()) item { Text("Tidak ada error atau warning dari build terakhir.", Modifier.padding(vertical = 12.dp), color = cs.onSurfaceVariant) }
        items(problems) { p ->
            Column(
                Modifier.fillMaxWidth().clickable {
                    val f = File(p.file)
                    // Hanya berkas di dalam proyek yang dibuka dari daftar error.
                    if (f.isFile && com.nexus.agent.studio.core.Paths.inside(vm.root, f)) vm.open(f, p.line)
                    else vm.say("Berkas di luar proyek: ${f.name}")
                }.padding(vertical = 8.dp),
            ) {
                Text(
                    "${if (p.warning) "⚠" else "✖"} ${File(p.file).name}:${p.line}  ${p.message}",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (p.warning) NxColors.Warn else NxColors.Danger,
                )
                if (p.hint.isNotEmpty()) Text("💡 ${p.hint}", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
            }
        }
    }
}

/** Perintah sekali jalan di folder proyek; program interaktif memakai terminal penuh. */
@Composable
fun TerminalPanel(vm: StudioViewModel, onInteractive: (String?) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var command by remember { mutableStateOf("") }
    var output by remember { mutableStateOf(emptyList<String>()) }
    var job by remember { mutableStateOf<Job?>(null) }
    val list = rememberLazyListState()
    LaunchedEffect(output.size) { if (output.isNotEmpty()) list.scrollToItem(output.lastIndex) }

    fun run() {
        val cmd = command.trim()
        if (cmd.isEmpty() || job?.isActive == true) return
        if (!LinuxEnv.isInstalled()) return vm.say("Linux belum terpasang (Studio → Toolchain)")
        command = ""
        output = (output + "$ $cmd").takeLast(1000)
        job = scope.launch {
            val path = LinuxEnv.canonical(vm.root.absolutePath)
            val buffer = java.util.concurrent.ConcurrentLinkedQueue<String>()
            val pump = launch {
                while (true) {
                    kotlinx.coroutines.delay(150)
                    val batch = generateSequence { buffer.poll() }.toList()
                    if (batch.isNotEmpty()) output = (output + batch).takeLast(1000)
                }
            }
            try {
                val rc = runInterruptible(Dispatchers.IO) {
                    // stdin ditutup supaya program yang meminta input tidak menggantung.
                    LinuxEnv.exec("{ $cmd\n} </dev/null 2>&1", cwd = path, binds = LinuxEnv.bindsFor(path), timeoutSec = 600) {
                        buffer.add(it.take(500))
                    }
                }
                buffer.add("[keluar: $rc]")
            } finally {
                pump.cancel()
                output = (output + generateSequence { buffer.poll() }.toList()).takeLast(1000)
                vm.syncExternal()
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            NxTextField(command, { command = it }, "Perintah di folder proyek", Modifier.weight(1f))
            if (job?.isActive == true) IconButton(onClick = { job?.cancel() }) { Icon(Icons.Rounded.Stop, "Hentikan", tint = NxColors.Danger) }
            else TextButton(onClick = { run() }) { Text("Jalankan") }
        }
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            TextButton(onClick = { onInteractive(null) }) { Text("Terminal interaktif di proyek") }
            TextButton(onClick = { output = emptyList() }) { Text("Bersihkan") }
        }
        LazyColumn(state = list, modifier = Modifier.weight(1f).fillMaxWidth()) {
            items(output) { Text(it, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = cs.onSurfaceVariant) }
        }
    }
}

@Composable
fun SearchPanel(vm: StudioViewModel) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var replacement by remember { mutableStateOf("") }
    var options by remember { mutableStateOf(SearchOptions()) }
    var hits by remember { mutableStateOf<List<SearchHit>>(emptyList()) }
    var status by remember { mutableStateOf("") }
    var job by remember { mutableStateOf<Job?>(null) }
    var preview by remember { mutableStateOf<List<FileChange>?>(null) }
    var excluded by remember { mutableStateOf(emptySet<String>()) }

    fun start(replace: Boolean) {
        val regex = Search.pattern(query, options) ?: run {
            status = if (query.isEmpty()) "Isi teks yang dicari" else "Regex tidak sah"
            return
        }
        job?.cancel()
        job = scope.launch {
            status = "Mencari…"
            if (!vm.saveAll()) {
                status = "Selesaikan konflik penyimpanan dulu"
                return@launch
            }
            if (replace) {
                val r = withContext(Dispatchers.IO) { runCatching { Search.previewReplace(vm.root, regex, replacement, options) } }
                r.onSuccess {
                    excluded = emptySet()
                    preview = it
                    status = if (it.isEmpty()) "Tidak ada yang cocok" else ""
                }.onFailure { status = it.message ?: "Gagal" }
            } else {
                hits = runInterruptible(Dispatchers.IO) { Search.project(vm.root, regex) }
                status = if (hits.isEmpty()) "Tidak ada hasil" else "${hits.size} hasil"
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                NxTextField(query, { query = it }, "Cari di seluruh proyek")
                NxTextField(replacement, { replacement = it }, "Ganti dengan")
            }
            Column {
                TextButton(onClick = { start(false) }) { Text("Cari") }
                TextButton(onClick = { start(true) }) { Text("Pratinjau ganti") }
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(options.matchCase, { options = options.copy(matchCase = !options.matchCase) }, { Text("Aa") })
            FilterChip(options.wholeWord, { options = options.copy(wholeWord = !options.wholeWord) }, { Text("Kata utuh") })
            FilterChip(options.regex, { options = options.copy(regex = !options.regex) }, { Text(".* Regex") })
            Text(status, style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
        }
        LazyColumn(Modifier.weight(1f)) {
            items(hits) { h ->
                Column(Modifier.fillMaxWidth().clickable { vm.open(h.file, h.line) }.padding(vertical = 8.dp)) {
                    Text("${vm.relative(h.file)}:${h.line}", style = MaterialTheme.typography.labelMedium, color = cs.primary)
                    Text(h.text, fontFamily = FontFamily.Monospace, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }

    preview?.takeIf { it.isNotEmpty() }?.let { changes ->
        val chosen = changes.filter { it.file.path !in excluded }
        AlertDialog(
            onDismissRequest = { preview = null },
            title = { Text("Ganti ${chosen.sumOf { it.count }} di ${chosen.size} berkas") },
            text = {
                LazyColumn {
                    items(changes) { c ->
                        Column(Modifier.fillMaxWidth()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(c.file.path !in excluded, { on -> excluded = if (on) excluded - c.file.path else excluded + c.file.path })
                                Text("${vm.relative(c.file)} (${c.count})", style = MaterialTheme.typography.labelMedium)
                            }
                            val sample = remember(c) {
                                val hunks = com.nexus.agent.studio.core.Diff.hunks(c.before, c.after)
                                hunks.take(2).joinToString("\n") { h ->
                                    com.nexus.agent.studio.core.Diff.view(c.before, h, 0).take(6).joinToString("\n") { "${it.kind} ${it.text.take(100)}" }
                                }
                            }
                            DiffText(sample)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = chosen.isNotEmpty(), onClick = {
                    preview = null
                    scope.launch {
                        var done = 0
                        val openPaths = vm.tabs.associateBy { it.path }
                        for (c in chosen) {
                            val tab = openPaths[c.file.absolutePath]
                            if (tab != null) {
                                // Berkas terbuka: ubah lewat buffer agar bisa diurungkan.
                                if (tab.content.toString() == c.before.replace("\r\n", "\n")) {
                                    tab.content.replaceAllText(c.after.replace("\r\n", "\n"))
                                    if (vm.save(tab)) done++
                                }
                            } else {
                                done += withContext(Dispatchers.IO) {
                                    if (runCatching { c.file.readText() }.getOrNull() == c.before) {
                                        com.nexus.agent.studio.FileOps.remember(c.file)
                                        com.nexus.agent.studio.core.Paths.atomicWrite(c.file, c.after.toByteArray())
                                        1
                                    } else 0
                                }
                            }
                        }
                        status = "$done berkas diubah" + if (done < chosen.size) " · ${chosen.size - done} dilewati karena sudah berubah" else ""
                        hits = emptyList()
                    }
                }) { Text("Ganti") }
            },
            dismissButton = { TextButton(onClick = { preview = null }) { Text("Batal") } },
        )
    }
}

@Composable
fun OutlinePanel(vm: StudioViewModel) {
    val cs = MaterialTheme.colorScheme
    val tab = vm.active
    val data by StudioStore.state.collectAsState()
    val symbols = remember(tab, tab?.version) { tab?.let { CodeOps.outline(it.content.toString(), it.lang) }.orEmpty() }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        if (tab == null) item { Text("Buka berkas untuk melihat outline.", Modifier.padding(vertical = 12.dp)) }
        val marks = tab?.let { data.bookmarks[it.path] }.orEmpty()
        if (marks.isNotEmpty()) item { Text("PENANDA", style = MaterialTheme.typography.labelMedium, color = cs.primary) }
        items(marks) { line ->
            Row(Modifier.fillMaxWidth().clickable { vm.editor.goTo(line) }, verticalAlignment = Alignment.CenterVertically) {
                Text("🔖 Baris ${line + 1}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                IconButton(onClick = { StudioStore.toggleBookmark(tab!!.path, line) }) { Icon(Icons.Rounded.Close, "Hapus penanda") }
            }
        }
        if (symbols.isNotEmpty()) item { Text("SIMBOL", style = MaterialTheme.typography.labelMedium, color = cs.primary, modifier = Modifier.padding(top = 8.dp)) }
        items(symbols) { s ->
            Text(
                "${"   ".repeat(s.depth.coerceAtMost(6))}${s.kind}  ${s.name}  :${s.line}",
                Modifier.fillMaxWidth().clickable { vm.editor.goTo(s.line - 1) }.padding(vertical = 10.dp),
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
