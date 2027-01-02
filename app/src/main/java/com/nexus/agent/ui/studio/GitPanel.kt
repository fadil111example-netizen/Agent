package com.nexus.agent.ui.studio

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nexus.agent.linux.LinuxManager
import com.nexus.agent.studio.Artifact
import com.nexus.agent.studio.Builder
import com.nexus.agent.studio.Git
import com.nexus.agent.studio.GitHubActions
import com.nexus.agent.studio.Run
import com.nexus.agent.studio.RunJob
import com.nexus.agent.studio.TokenVault
import com.nexus.agent.studio.Workflow
import com.nexus.agent.studio.core.GitCommit
import com.nexus.agent.studio.core.GitFile
import com.nexus.agent.studio.core.GitParse
import com.nexus.agent.studio.core.GitStatus
import com.nexus.agent.ui.NxColors
import com.nexus.agent.ui.NxTextField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class GitTab(val title: String) { CHANGES("Perubahan"), LOG("Log"), BRANCH("Cabang"), ACTIONS("Actions") }

@Composable
fun GitPanel(vm: StudioViewModel) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val busy by LinuxManager.busy.collectAsState()
    var version by remember { mutableIntStateOf(0) }
    var tab by remember { mutableStateOf(GitTab.CHANGES) }
    var status by remember { mutableStateOf<GitStatus?>(null) }
    var error by remember { mutableStateOf("") }
    var commits by remember { mutableStateOf<List<GitCommit>>(emptyList()) }
    var branches by remember { mutableStateOf<List<String>>(emptyList()) }
    var working by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var newBranch by remember { mutableStateOf("") }
    var remote by remember { mutableStateOf("") }
    var output by remember { mutableStateOf<Pair<String, String>?>(null) }
    var discard by remember { mutableStateOf<GitFile?>(null) }
    var merge by remember { mutableStateOf<String?>(null) }

    val available = remember(version, busy) { Git.available() }
    val isRepo = remember(version, busy) { Git.isRepo(vm.root) }

    LaunchedEffect(version, busy, tab) {
        if (!available || !isRepo || busy != null) return@LaunchedEffect
        working = true
        Git.status(vm.root).onSuccess { status = it; error = "" }.onFailure { error = it.message.orEmpty().take(600) }
        if (tab == GitTab.LOG) commits = Git.log(vm.root)
        if (tab == GitTab.BRANCH) branches = Git.branches(vm.root)
        working = false
    }

    /** Jalankan perintah git, tampilkan keluaran bila gagal, lalu segarkan. */
    fun git(vararg args: String, auth: Boolean = false, show: Boolean = false, title: String = "git ${args.first()}") {
        scope.launch {
            if (!vm.saveAll()) return@launch
            working = true
            val r = Git.run(vm.root, *args, auth = auth, timeoutSec = if (auth) 600 else 120)
            working = false
            if (!r.ok || show) output = title to r.output.ifBlank { if (r.ok) "Selesai" else "Gagal (kode ${r.code})" }
            else vm.say("$title selesai")
            version++
            vm.syncExternal()
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
        if (working) LinearProgressIndicator(Modifier.fillMaxWidth())
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            GitTab.entries.forEach { t -> FilterChip(tab == t, { tab = t }, { Text(t.title) }, Modifier.padding(end = 6.dp)) }
            TextButton(onClick = { version++ }) { Text("Segarkan") }
        }
        if (tab == GitTab.ACTIONS) {
            ActionsView(vm, status?.branch ?: Git.branchOf(vm.root) ?: "main")
            return@Column
        }
        if (!available) {
            Text("Git belum ada di Linux lokal. Pemasangan masuk antrean tugas (butuh internet).", Modifier.padding(vertical = 8.dp))
            Button(onClick = { Git.install(); vm.panel = Panel.OUTPUT }) { Text("Pasang Git") }
            return@Column
        }
        if (!isRepo) {
            Text("Proyek ini belum menjadi repositori Git.", Modifier.padding(vertical = 8.dp))
            Button(onClick = { git("init", "-b", "main", title = "git init") }) { Text("git init") }
            return@Column
        }
        status?.let { s ->
            Text(
                "⎇ ${s.branch}" + (if (s.upstream.isNotEmpty()) " → ${s.upstream}" else "") +
                    (if (s.ahead > 0) " ↑${s.ahead}" else "") + (if (s.behind > 0) " ↓${s.behind}" else ""),
                style = MaterialTheme.typography.labelLarge, color = cs.primary,
            )
        }
        if (error.isNotEmpty()) Text(error, color = NxColors.Danger, style = MaterialTheme.typography.bodySmall)
        when (tab) {
            GitTab.CHANGES -> LazyColumn(Modifier.weight(1f)) {
                item {
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        TextButton(onClick = { git("add", "-A", title = "Stage semua") }) { Text("Stage semua") }
                        TextButton(onClick = { git("pull", "--no-rebase", auth = true, show = true) }) { Text("Pull") }
                        TextButton(onClick = { git("push", "-u", "origin", "HEAD", auth = true, show = true) }) { Text("Push") }
                        TextButton(onClick = { git("stash", "push", "-u", title = "Stash") }) { Text("Stash") }
                        TextButton(onClick = { git("stash", "pop", title = "Stash pop") }) { Text("Pop") }
                    }
                }
                val files = status?.files.orEmpty()
                if (files.isEmpty()) item { Text("Tidak ada perubahan.", Modifier.padding(vertical = 8.dp)) }
                items(files, key = { it.path }) { f ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = f.staged && !f.unstaged,
                            onCheckedChange = { on ->
                                if (on) git("add", "-A", "--", f.path, title = "Stage")
                                else if (f.index == 'A') git("rm", "--cached", "-r", "-q", "--", f.path, title = "Unstage")
                                else git("reset", "-q", "HEAD", "--", f.path, title = "Unstage")
                            },
                            enabled = !f.conflicted,
                        )
                        Text(
                            "${if (f.conflicted) "‼" else "${f.index}${f.work}".trim()}  ${f.path}",
                            Modifier.weight(1f).clickable {
                                scope.launch {
                                    val r = if (f.untracked) {
                                        withContext(Dispatchers.IO) {
                                            com.nexus.agent.studio.GitResult(0, runCatching {
                                                File(vm.root, f.path).readText().take(20_000).lines().joinToString("\n") { "+$it" }
                                            }.getOrDefault("(biner)"))
                                        }
                                    } else Git.run(vm.root, "diff", "HEAD", "--", f.path)
                                    output = f.path to r.output.ifBlank { "Tidak ada perbedaan teks." }
                                }
                            }.padding(vertical = 12.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (f.conflicted) NxColors.Danger else cs.onSurface,
                        )
                        if (f.conflicted) {
                            TextButton(onClick = { vm.open(File(vm.root, f.path)) }) { Text("Edit") }
                        }
                        if (!f.untracked) TextButton(onClick = { discard = f }) { Text(if (f.conflicted) "Pilih" else "Buang") }
                    }
                }
                item {
                    NxTextField(message, { message = it }, "Pesan commit", singleLine = false)
                    Button(
                        enabled = message.isNotBlank() && status?.files?.any { it.staged } == true && status?.files?.none { it.conflicted } == true,
                        onClick = {
                            git("commit", "-m", message.trim(), title = "Commit")
                            message = ""
                        },
                    ) { Text("Commit berkas yang di-stage") }
                }
            }
            GitTab.LOG -> LazyColumn(Modifier.weight(1f)) {
                if (commits.isEmpty()) item { Text("Belum ada commit.") }
                items(commits) { c ->
                    Column(
                        Modifier.fillMaxWidth().clickable {
                            scope.launch { output = c.hash to Git.run(vm.root, "show", "--stat", "-p", c.hash).output.take(30_000) }
                        }.padding(vertical = 8.dp),
                    ) {
                        Text(c.subject, style = MaterialTheme.typography.bodySmall)
                        Text("${c.hash} · ${c.author} · ${c.date} ${c.refs}", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                    }
                }
            }
            GitTab.BRANCH -> LazyColumn(Modifier.weight(1f)) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        NxTextField(newBranch, { newBranch = it }, "Cabang baru", Modifier.weight(1f))
                        TextButton(enabled = GitParse.validBranch(newBranch), onClick = {
                            git("checkout", "-b", newBranch, title = "Buat cabang")
                            newBranch = ""
                        }) { Text("Buat") }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        NxTextField(remote, { remote = it }, "URL remote origin (https)", Modifier.weight(1f))
                        TextButton(enabled = remote.startsWith("https://") && '@' !in remote, onClick = {
                            scope.launch {
                                val add = Git.run(vm.root, "remote", "add", "origin", remote.trim())
                                val r = if (add.ok) add else Git.run(vm.root, "remote", "set-url", "origin", remote.trim())
                                vm.say(if (r.ok) "Remote disimpan" else r.output)
                                remote = ""
                            }
                        }) { Text("Simpan") }
                    }
                }
                items(branches) { b ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(b, Modifier.weight(1f), color = if (b == status?.branch) cs.primary else cs.onSurface)
                        if (b != status?.branch && GitParse.validBranch(b)) {
                            TextButton(onClick = {
                                if (b.startsWith("origin/")) git("checkout", "--track", b, title = "Checkout")
                                else git("checkout", b, title = "Checkout")
                            }) { Text("Checkout") }
                            TextButton(onClick = { merge = b }) { Text("Merge") }
                        }
                    }
                }
            }
            GitTab.ACTIONS -> Unit
        }
    }

    output?.let { (title, text) ->
        AlertDialog(
            onDismissRequest = { output = null },
            title = { Text(title) },
            text = { Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) { DiffText(text) } },
            confirmButton = { TextButton(onClick = { output = null }) { Text("Tutup") } },
        )
    }
    discard?.let { f ->
        if (f.conflicted) {
            AlertDialog(
                onDismissRequest = { discard = null },
                title = { Text("Selesaikan konflik") },
                text = { Text("${f.path}\nPilih versi untuk semua blok konflik, atau tutup dan edit manual.") },
                confirmButton = {
                    Row {
                        listOf("ours" to "Milik saya", "theirs" to "Milik mereka", "both" to "Keduanya").forEach { (id, label) ->
                            TextButton(onClick = {
                                discard = null
                                scope.launch {
                                    if (!vm.saveAll()) return@launch
                                    val done = withContext(Dispatchers.IO) {
                                        runCatching {
                                            val file = File(vm.root, f.path)
                                            val text = file.readText()
                                            check(GitParse.hasConflictMarkers(text)) { "Tidak ada penanda konflik di berkas ini" }
                                            com.nexus.agent.studio.FileOps.remember(file)
                                            file.writeText(GitParse.resolveConflicts(text, id))
                                        }
                                    }
                                    done.onSuccess { git("add", "--", f.path, title = "Konflik diselesaikan") }
                                        .onFailure { vm.say(it.message ?: "Gagal") }
                                }
                            }) { Text(label) }
                        }
                    }
                },
            )
        } else {
            ConfirmDialog("Buang perubahan?", "${f.path} dikembalikan ke commit terakhir. Perubahan hilang.", "Buang", onDismiss = { discard = null }) {
                git("checkout", "HEAD", "--", f.path, title = "Buang perubahan")
            }
        }
    }
    merge?.let { b ->
        ConfirmDialog("Merge $b?", "Gabungkan $b ke ${status?.branch}.", "Merge", onDismiss = { merge = null }) { git("merge", "--no-edit", b, show = true) }
    }
}

@Composable
private fun ActionsView(vm: StudioViewModel, branch: String) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val repo = remember { Git.githubRepo(vm.root) }
    var workflows by remember { mutableStateOf<List<Workflow>>(emptyList()) }
    var runs by remember { mutableStateOf<List<Run>>(emptyList()) }
    var selected by remember { mutableStateOf<Run?>(null) }
    var jobs by remember { mutableStateOf<List<RunJob>>(emptyList()) }
    var artifacts by remember { mutableStateOf<List<Artifact>>(emptyList()) }
    var log by remember { mutableStateOf<String?>(null) }
    var apks by remember { mutableStateOf<List<File>>(emptyList()) }
    var working by remember { mutableStateOf(false) }

    if (repo == null) {
        Text("Remote GitHub tidak ditemukan. Atur remote origin di tab Cabang.", Modifier.padding(vertical = 8.dp))
        return
    }
    if (!TokenVault.has()) {
        Text("Isi token GitHub (izin Actions) di Pengaturan Studio.", Modifier.padding(vertical = 8.dp))
        return
    }
    val api = remember { GitHubActions(repo.first, repo.second) }

    fun <T> call(block: () -> T, done: (T) -> Unit) {
        scope.launch {
            working = true
            withContext(Dispatchers.IO) { runCatching(block) }.onSuccess(done).onFailure { vm.say(it.message ?: "GitHub gagal") }
            working = false
        }
    }

    fun refresh() = call({ api.workflows() to api.runs() }) {
        workflows = it.first
        runs = it.second
    }
    LaunchedEffect(Unit) { refresh() }

    if (working) LinearProgressIndicator(Modifier.fillMaxWidth())
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${repo.first}/${repo.second} · $branch", Modifier.weight(1f), color = cs.primary)
                TextButton(onClick = { refresh() }) { Text("Segarkan") }
            }
        }
        items(workflows) { w ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(w.name, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { call({ api.dispatch(w.id, branch) }) { vm.say("Workflow dijalankan; tekan Segarkan sebentar lagi") } }) { Text("Jalankan") }
            }
        }
        items(runs) { r ->
            Column(
                Modifier.fillMaxWidth().clickable {
                    selected = r
                    apks = emptyList()
                    call({ api.jobs(r.id) to api.artifacts(r.id) }) {
                        jobs = it.first
                        artifacts = it.second
                    }
                }.padding(vertical = 8.dp),
            ) {
                val state = r.conclusion.ifBlank { r.status }
                Text(
                    "#${r.number} ${r.name} · ${r.branch} · $state",
                    style = MaterialTheme.typography.bodySmall,
                    color = when (state) { "success" -> NxColors.Ok; "failure" -> NxColors.Danger; else -> NxColors.Warn },
                )
            }
        }
    }
    selected?.let { r ->
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text("Run #${r.number}") },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    if (working) LinearProgressIndicator(Modifier.fillMaxWidth())
                    jobs.forEach { j ->
                        TextButton(onClick = { call({ api.log(j.id) }) { log = it } }) { Text("Log: ${j.name} · ${j.conclusion.ifBlank { j.status }}") }
                    }
                    artifacts.forEach { a ->
                        TextButton(enabled = !a.expired && !working, onClick = {
                            call({ api.downloadApks(a, File(vm.root, ".nexus-out/actions-${r.number}")) }) {
                                apks = it
                                vm.say(if (it.isEmpty()) "Artifact tidak berisi APK" else "${it.size} APK diunduh")
                            }
                        }) { Text("Unduh ${a.name}") }
                    }
                    apks.forEach { f -> Button(onClick = { Builder.installApk(f)?.let(vm::say) }) { Text("Pasang ${f.name}") } }
                }
            },
            confirmButton = { TextButton(onClick = { selected = null }) { Text("Tutup") } },
        )
    }
    log?.let { text ->
        AlertDialog(
            onDismissRequest = { log = null },
            title = { Text("Log job") },
            text = { Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) { DiffText(text.lines().takeLast(500).joinToString("\n")) } },
            confirmButton = { TextButton(onClick = { log = null }) { Text("Tutup") } },
        )
    }
}
