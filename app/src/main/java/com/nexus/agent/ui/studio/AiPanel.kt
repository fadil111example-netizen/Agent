package com.nexus.agent.ui.studio

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nexus.agent.Graph
import com.nexus.agent.data.MODE_BUILD
import com.nexus.agent.studio.BuildResult
import com.nexus.agent.studio.Builder
import com.nexus.agent.studio.Checkpoint
import com.nexus.agent.studio.ReviewFile
import com.nexus.agent.studio.StudioStore
import com.nexus.agent.studio.core.Diff
import com.nexus.agent.studio.core.Fuzzy
import com.nexus.agent.studio.core.sha1
import com.nexus.agent.ui.AppViewModel
import com.nexus.agent.ui.MarkdownText
import com.nexus.agent.ui.NxTextField
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Status panel AI: checkpoint, daftar perubahan, dan mode otomatis. */
class AiState : ViewModel() {
    var changes by mutableStateOf<List<ReviewFile>>(emptyList())
    var autoStatus by mutableStateOf("")
    var autoJob by mutableStateOf<Job?>(null)
    var sessionId by mutableStateOf("")

    private fun checkpoint(root: File) = Checkpoint(root, File(Graph.app.filesDir, "studio/checkpoint/" + sha1(root.absolutePath.toByteArray())))

    private fun session(app: AppViewModel, root: File): String {
        val existing = app.data.value.sessions.firstOrNull { it.projectPath == root.absolutePath && it.mode == MODE_BUILD }
        val id = existing?.id ?: app.newSession(root.absolutePath, root.name, MODE_BUILD)
        Graph.engine.strictSessions.add(id)
        sessionId = id
        return id
    }

    /** Checkpoint dibuat sekali sampai pengguna meninjau perubahan, agar rollback mencakup semuanya. */
    private suspend fun ensureCheckpoint(root: File) = withContext(Dispatchers.IO) {
        val c = checkpoint(root)
        if (!c.exists || c.changes().isEmpty()) c.create()
    }

    fun refresh(root: File) {
        viewModelScope.launch { changes = withContext(Dispatchers.IO) { checkpoint(root).changes() } }
    }

    fun send(app: AppViewModel, vm: StudioViewModel, prompt: String) {
        viewModelScope.launch {
            if (!vm.saveAll()) return@launch vm.say("Selesaikan konflik penyimpanan dulu")
            val id = session(app, vm.root)
            if (id in app.running.value) return@launch vm.say("Agen masih bekerja")
            ensureCheckpoint(vm.root)
            app.send(id, prompt)
        }
    }

    fun review(root: File, change: ReviewFile, accepted: Set<Int>, vm: StudioViewModel) {
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val c = checkpoint(root)
                    c.apply(change, accepted)
                }
            }
            r.onFailure { vm.say(it.message ?: "Gagal") }.onSuccess { vm.say("Pilihan diterapkan") }
            changes = changes.filter { it.path != change.path }
            vm.syncExternal()
        }
    }

    fun rollback(vm: StudioViewModel) {
        viewModelScope.launch {
            if (!vm.saveAll()) return@launch
            val r = withContext(Dispatchers.IO) { runCatching { checkpoint(vm.root).rollback() } }
            r.onSuccess { vm.say("$it berkas dikembalikan") }.onFailure { vm.say(it.message ?: "Rollback gagal") }
            changes = emptyList()
            vm.syncExternal()
        }
    }

    fun acceptAll(root: File) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { checkpoint(root).discard() }
            changes = emptyList()
        }
    }

    /** Build → baca error → minta AI memperbaiki → build lagi, dibatasi jumlah percobaan. */
    fun autoFix(app: AppViewModel, vm: StudioViewModel) {
        if (autoJob?.isActive == true) return
        val limit = StudioStore.state.value.prefs.autoFixAttempts.coerceIn(1, 8)
        autoJob = viewModelScope.launch {
            try {
                if (!vm.saveAll()) return@launch
                ensureCheckpoint(vm.root)
                for (attempt in 1..limit + 1) {
                    autoStatus = "Build percobaan $attempt…"
                    val done = CompletableDeferred<BuildResult?>()
                    Builder.start(vm.root, "debug", vm.jdk) { done.complete(it) }
                    val result = done.await()
                    if (result == null) {
                        autoStatus = "Dihentikan: build dibatalkan atau Linux belum siap"
                        return@launch
                    }
                    if (result.success) {
                        autoStatus = "✔ Build sukses pada percobaan $attempt"
                        return@launch
                    }
                    if (attempt > limit) break
                    autoStatus = "AI memperbaiki ($attempt/$limit)…"
                    val id = session(app, vm.root)
                    if (id in app.running.value) {
                        autoStatus = "Dihentikan: agen sedang mengerjakan hal lain"
                        return@launch
                    }
                    val errors = result.problems.filter { !it.warning }.take(15).joinToString("\n") { "${it.file}:${it.line}: ${it.message}" }
                    app.send(
                        id,
                        "Build gagal. Perbaiki kode sumbernya saja (jangan jalankan build, Studio yang akan membangun ulang).\n" +
                            "```\n$errors\n---\n${result.tail.takeLast(3000)}\n```",
                    )
                    delay(500)
                    app.running.first { id !in it }
                    vm.syncExternal()
                    val last = app.data.value.sessions.firstOrNull { it.id == id }?.messages?.lastOrNull()
                    if (last?.isError == true) {
                        autoStatus = "Dihentikan: provider AI error"
                        return@launch
                    }
                }
                autoStatus = "✖ Masih gagal setelah $limit perbaikan"
            } finally {
                changes = withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) { checkpoint(vm.root).changes() }
                vm.syncExternal()
            }
        }
    }

    fun stop(app: AppViewModel) {
        val auto = autoJob?.isActive == true
        autoJob?.cancel()
        if (sessionId.isNotEmpty()) app.stop(sessionId)
        if (auto) {
            com.nexus.agent.linux.LinuxManager.cancel()
            autoStatus = "Dihentikan"
        }
    }
}

@Composable
fun AiPanel(vm: StudioViewModel, ai: AiState, app: AppViewModel, result: BuildResult?, onOpenChat: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val data by app.data.collectAsState()
    val running by app.running.collectAsState()
    var input by remember { mutableStateOf("") }
    var withFile by remember { mutableStateOf(true) }
    var withBuild by remember { mutableStateOf(false) }
    var reviewing by remember { mutableStateOf<ReviewFile?>(null) }
    var confirmRollback by remember { mutableStateOf(false) }
    val session = data.sessions.firstOrNull { it.projectPath == vm.root.absolutePath && it.mode == MODE_BUILD }
    val busy = session?.id in running
    val messages = session?.messages.orEmpty().filter { (it.role == "user" || it.role == "assistant" || it.role == "notice") && it.content.isNotBlank() }.takeLast(30)
    val list = rememberLazyListState()

    LaunchedEffect(session?.id) { session?.id?.let { ai.sessionId = it; Graph.engine.strictSessions.add(it) } }
    LaunchedEffect(busy) {
        if (!busy) {
            ai.refresh(vm.root)
            vm.syncExternal()
        }
    }
    LaunchedEffect(messages.size) { if (messages.isNotEmpty()) list.scrollToItem(messages.size - 1) }

    suspend fun context(request: String): String = buildString {
        append(request)
        val tab = vm.active
        val selection = vm.editor.selectedText()
        if (tab != null && (withFile || selection.isNotEmpty())) {
            append("\n\n[Konteks] Berkas aktif: ${vm.relative(tab.path)} (kursor baris ${vm.editor.line() + 1})")
            if (selection.isNotEmpty()) append("\nSeleksi:\n```\n${selection.take(6000)}\n```")
        }
        // @nama → lampirkan isi berkas yang paling cocok.
        Regex("@([\\w./-]+)").findAll(request).take(4).forEach { m ->
            val file = Fuzzy.rank(m.groupValues[1], vm.projectFiles, 1) { vm.relative(it) }.firstOrNull()
            if (file != null && file.length() < 60_000) {
                val content = withContext(Dispatchers.IO) { runCatching { file.readText() }.getOrDefault("") }
                append("\n\n[Berkas ${vm.relative(file)}]\n```\n${content.take(12_000)}\n```")
            }
        }
        if (withBuild && result != null) append("\n\n[Hasil build ${if (result.success) "sukses" else "gagal"}]\n```\n${result.tail.takeLast(3000)}\n```")
    }

    fun send(request: String) {
        if (request.isBlank()) return
        scope.launch { ai.send(app, vm, context(request)) }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            listOf(
                "Jelaskan" to "Jelaskan kode yang diseleksi (atau berkas aktif) dengan ringkas. Jangan mengubah berkas.",
                "Perbaiki" to "Temukan dan perbaiki bug pada kode yang diseleksi (atau berkas aktif).",
                "Refactor" to "Refactor kode yang diseleksi (atau berkas aktif) agar lebih bersih tanpa mengubah perilaku.",
                "Buat test" to "Buat unit test untuk kode yang diseleksi (atau berkas aktif) di folder test proyek.",
                "Dokumentasi" to "Tambahkan dokumentasi/komentar yang berguna pada kode yang diseleksi (atau berkas aktif).",
            ).forEach { (label, prompt) ->
                AssistChip(onClick = { send(prompt) }, label = { Text(label) }, enabled = !busy, modifier = Modifier.padding(end = 6.dp))
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(withFile, { withFile = it })
            Text("File aktif", style = MaterialTheme.typography.labelMedium)
            Checkbox(withBuild, { withBuild = it })
            Text("Hasil build", style = MaterialTheme.typography.labelMedium)
            if (ai.autoJob?.isActive == true || busy) TextButton(onClick = { ai.stop(app) }) { Text("■ Stop") }
            else TextButton(onClick = { ai.autoFix(app, vm) }) { Text("Auto build & perbaiki") }
            session?.let { s -> TextButton(onClick = { onOpenChat(s.id) }) { Text("Buka chat penuh") } }
        }
        if (ai.autoStatus.isNotEmpty()) Text(ai.autoStatus, style = MaterialTheme.typography.labelMedium, color = cs.primary)
        if (ai.changes.isNotEmpty() && !busy) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${ai.changes.size} berkas berubah", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                TextButton(onClick = { ai.acceptAll(vm.root) }) { Text("Terima semua") }
                TextButton(onClick = { confirmRollback = true }) { Text("Rollback") }
            }
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                ai.changes.forEach { c ->
                    AssistChip(onClick = { reviewing = c }, label = { Text("${c.path.substringAfterLast('/')} · ${c.kind}") }, modifier = Modifier.padding(end = 6.dp))
                }
            }
        }
        LazyColumn(Modifier.weight(1f), state = list) {
            if (messages.isEmpty()) item { Text("Tanya tentang kode ini. Gunakan @nama-berkas untuk melampirkan berkas.", color = cs.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp)) }
            items(messages, key = { it.id }) { m ->
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 3.dp)
                        .background(if (m.role == "user") cs.primaryContainer else cs.surfaceContainer, RoundedCornerShape(12.dp)).padding(8.dp),
                ) {
                    if (m.role == "user") Text(m.content.substringBefore("\n\n["), style = MaterialTheme.typography.bodySmall)
                    else MarkdownText(m.content)
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            NxTextField(input, { input = it }, "Pesan ke AI (@berkas)", Modifier.weight(1f), singleLine = false)
            TextButton(enabled = input.isNotBlank() && !busy, onClick = { send(input); input = "" }) { Text("Kirim") }
        }
        val at = Regex("@([\\w./-]*)$").find(input)
        DropdownMenu(at != null && at.groupValues[1].isNotEmpty(), { }, properties = androidx.compose.ui.window.PopupProperties(focusable = false)) {
            Fuzzy.rank(at?.groupValues?.get(1).orEmpty(), vm.projectFiles, 5) { vm.relative(it) }.forEach { f ->
                DropdownMenuItem(text = { Text(vm.relative(f)) }, onClick = { input = input.substring(0, at!!.range.first) + "@" + vm.relative(f) + " " })
            }
        }
    }

    if (confirmRollback) {
        ConfirmDialog(
            "Rollback ${ai.changes.size} berkas?",
            "Kembali ke keadaan sebelum AI bekerja, termasuk suntingan Anda pada berkas tersebut sesudahnya (versi sekarang tersimpan di Riwayat lokal).",
            "Rollback",
            onDismiss = { confirmRollback = false },
        ) { ai.rollback(vm) }
    }
    reviewing?.let { change ->
        var accepted by remember(change) { mutableStateOf(change.hunks.indices.toSet()) }
        AlertDialog(
            onDismissRequest = { reviewing = null },
            title = { Text("${change.path} · ${change.kind}") },
            text = {
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(change.hunks.size) { i ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(i in accepted, { on -> accepted = if (on) accepted + i else accepted - i })
                            Text("Blok ${i + 1} · baris ${change.hunks[i].bStart + 1}", style = MaterialTheme.typography.labelMedium)
                        }
                        val text = remember(change, i) {
                            Diff.view(change.before.orEmpty(), change.hunks[i]).joinToString("\n") { "${it.kind} ${it.text}" }.take(6000)
                        }
                        DiffText(text)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { reviewing = null; ai.review(vm.root, change, accepted, vm) }) {
                    Text("Terapkan (${accepted.size}/${change.hunks.size})")
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { reviewing = null; ai.review(vm.root, change, emptySet(), vm) }) { Text("Tolak berkas") }
                    TextButton(onClick = { reviewing = null }) { Text("Tutup") }
                }
            },
        )
    }
}
