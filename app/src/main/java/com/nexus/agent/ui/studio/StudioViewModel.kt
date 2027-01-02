package com.nexus.agent.ui.studio

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nexus.agent.Graph
import com.nexus.agent.studio.Builder
import com.nexus.agent.studio.FileOps
import com.nexus.agent.studio.StudioStore
import com.nexus.agent.studio.TabState
import com.nexus.agent.studio.WorkspaceSession
import com.nexus.agent.studio.core.CodeOps
import com.nexus.agent.studio.core.DraftStore
import com.nexus.agent.studio.core.Lang
import com.nexus.agent.studio.core.Paths
import com.nexus.agent.studio.core.SaveOutcome
import com.nexus.agent.studio.core.Search
import com.nexus.agent.studio.core.Symbol
import com.nexus.agent.studio.core.TextDocument
import com.nexus.agent.ui.studio.editor.EditorController
import com.nexus.agent.ui.studio.editor.replaceAllText
import io.github.rosemoe.sora.text.Content
import io.github.rosemoe.sora.text.ContentListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** Satu tab: dokumen di disk + buffer editor (riwayat undo ikut di dalam [content]). */
@Stable
class EditorTab(val doc: TextDocument, val content: Content, state: TabState) {
    var path by mutableStateOf(state.path)
    var dirty by mutableStateOf(false)
    var pinned by mutableStateOf(state.pinned)
    var line = state.line
    var column = state.column
    var scrollY = state.scrollY
    /** Naik tiap isi berubah. */
    var version by mutableIntStateOf(0)
    val name get() = path.substringAfterLast('/')
    val lang get() = Lang.of(name)
}

data class TreeNode(val file: File, val depth: Int, val isDir: Boolean)

data class Conflict(val tab: EditorTab, val diskText: String?)

enum class Panel(val title: String) {
    OUTPUT("Build"), LOGS("Logs"), PROBLEMS("Problems"), TERMINAL("Terminal"), GIT("Git"), AI("AI"), OUTLINE("Outline")
}

class StudioViewModel : ViewModel() {
    lateinit var root: File
        private set
    private var ready = false

    val editor = EditorController()
    val tabs = mutableStateListOf<EditorTab>()
    var activePath by mutableStateOf("")
        private set
    val active: EditorTab? get() = tabs.firstOrNull { it.path == activePath }

    var tree by mutableStateOf<List<TreeNode>>(emptyList())
        private set
    var expanded by mutableStateOf(emptySet<String>())
        private set
    var treeVersion by mutableIntStateOf(0)
        private set
    var conflict by mutableStateOf<Conflict?>(null)
    var panel by mutableStateOf<Panel?>(null)
    var jdk by mutableIntStateOf(17)
    var gradleTask by mutableStateOf("")
    /** Baris yang harus dilompati setelah editor menampilkan tab. */
    var pendingJump by mutableStateOf<Pair<String, Int>?>(null)
    var projectSymbols by mutableStateOf<List<Pair<File, Symbol>>>(emptyList())
        private set
    var symbolNames: Set<String> = emptySet()
        private set
    var projectFiles by mutableStateOf<List<File>>(emptyList())
        private set
    var loading by mutableStateOf(true)
        private set
    var recentFiles by mutableStateOf<List<String>>(emptyList())
        private set
    /** Naik tiap kali berkas berhasil disimpan (memicu pemeriksaan sync). */
    var savedTick by mutableIntStateOf(0)
        private set

    val messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    fun say(text: String) {
        messages.tryEmit(text)
    }

    private val drafts by lazy { DraftStore(File(Graph.app.filesDir, "studio/drafts")) }
    private val saveLock = Mutex()
    private var autosave: Job? = null

    fun relative(f: File) = Paths.relative(root, f)
    fun relative(path: String) = Paths.relative(root, File(path))

    fun init(rootPath: String) {
        if (ready) return
        ready = true
        root = File(rootPath)
        val session = StudioStore.state.value.sessions[rootPath] ?: WorkspaceSession()
        expanded = session.expanded.toSet()
        jdk = session.jdk
        gradleTask = session.task
        recentFiles = session.recentFiles
        val firstOpen = StudioStore.state.value.sessions[rootPath] == null
        StudioStore.touchRecent(rootPath)
        viewModelScope.launch {
            for (state in session.tabs) load(state)
            if (firstOpen && tabs.isEmpty()) {
                withContext(Dispatchers.IO) { findEntryFile() }?.let { open(it) }
            }
            activePath = session.active.takeIf { a -> tabs.any { it.path == a } } ?: activePath.ifEmpty { tabs.lastOrNull()?.path.orEmpty() }
            loading = false
        }
        refreshTree()
        indexProject()
    }

    /** Berkas utama yang dibuka otomatis saat proyek pertama kali dibuka. */
    private fun findEntryFile(): File? {
        val names = listOf("MainActivity.kt", "MainActivity.java", "Main.kt", "Main.java", "main.py", "index.js", "index.html", "main.cpp", "TextUtil.kt", "TextUtil.java")
        val found = root.walkTopDown().maxDepth(12)
            .onEnter { it == root || (it.name != "build" && !it.name.startsWith(".")) }
            .filter { it.isFile && it.name in names }.take(50).toList()
        return found.minByOrNull { names.indexOf(it.name) }
    }

    // ------------------------------------------------------------------ pohon & indeks

    fun refreshTree() {
        treeVersion++
        val open = expanded
        val hidden = StudioStore.state.value.prefs.showHidden
        viewModelScope.launch {
            tree = withContext(Dispatchers.IO) { mutableListOf<TreeNode>().also { flatten(root, open, hidden, 0, it) } }
        }
    }

    private fun flatten(dir: File, open: Set<String>, hidden: Boolean, depth: Int, out: MutableList<TreeNode>) {
        val kids = dir.listFiles().orEmpty().map { it to it.isDirectory }
            .sortedWith(compareBy<Pair<File, Boolean>> { !it.second }.thenBy { it.first.name.lowercase() })
        for ((k, isDir) in kids) {
            if (out.size >= 4000) return
            if (k.name.endsWith(".nxtmp") || k.name == FileOps.TRASH) continue
            if (!hidden && k.name.startsWith(".")) continue
            out += TreeNode(k, depth, isDir)
            if (isDir && k.path in open) flatten(k, open, hidden, depth + 1, out)
        }
    }

    fun toggleFolder(path: String) {
        expanded = if (path in expanded) expanded - path else expanded + path
        refreshTree()
    }

    fun expandTo(file: File) {
        var p = file.parentFile
        val add = mutableSetOf<String>()
        while (p != null && p.path.startsWith(root.path) && p != root) {
            add += p.path
            p = p.parentFile
        }
        expanded = expanded + add
        refreshTree()
    }

    fun indexProject() {
        viewModelScope.launch {
            val (files, symbols) = withContext(Dispatchers.IO) {
                val files = Search.projectFiles(root, 2_000_000).take(6000).toList()
                val symbols = mutableListOf<Pair<File, Symbol>>()
                var bytes = 0L
                for (f in files) {
                    val lang = Lang.of(f.name)
                    if (lang == Lang.PLAIN || lang == Lang.JSON || f.length() > 400_000) continue
                    bytes += f.length()
                    if (bytes > 8_000_000 || symbols.size > 8000) break
                    runCatching { CodeOps.outline(f.readText(), lang).forEach { symbols += f to it } }
                }
                files to symbols
            }
            projectFiles = files
            projectSymbols = symbols
            symbolNames = symbols.mapTo(HashSet()) { it.second.name }
        }
    }

    // ------------------------------------------------------------------ tab

    private suspend fun load(state: TabState): EditorTab? {
        tabs.firstOrNull { it.path == state.path }?.let { return it }
        val file = File(state.path)
        val loaded = withContext(Dispatchers.IO) {
            TextDocument.open(file).map { doc -> doc to drafts.read(state.path) }
        }
        val (doc, draft) = loaded.getOrElse {
            if (file.exists()) say(it.message ?: "Tidak bisa membuka berkas")
            return null
        }
        // Bisa saja tab yang sama sudah dibuka selagi menunggu I/O.
        tabs.firstOrNull { it.path == state.path }?.let { return it }
        val content = Content(draft?.text ?: doc.text).apply { setMaxUndoStackSize(500) }
        val tab = EditorTab(doc, content, state)
        if (draft != null && draft.text != doc.text) {
            tab.dirty = true
            // Draf dibuat dari versi disk yang berbeda: jangan timpa diam-diam.
            if (draft.baseHash != doc.baseHash) {
                doc.rebase(draft.baseHash)
                conflict = Conflict(tab, doc.text)
            } else say("Suntingan yang belum disimpan dipulihkan: ${tab.name}")
        }
        content.addContentListener(object : ContentListener {
            override fun beforeReplace(content: Content) = Unit
            override fun afterInsert(content: Content, startLine: Int, startColumn: Int, endLine: Int, endColumn: Int, insertedContent: CharSequence) = changed(tab)
            override fun afterDelete(content: Content, startLine: Int, startColumn: Int, endLine: Int, endColumn: Int, deletedContent: CharSequence) = changed(tab)
        })
        tabs.add(tab)
        return tab
    }

    private fun changed(tab: EditorTab) {
        tab.dirty = true
        tab.version++
        autosave?.cancel()
        autosave = viewModelScope.launch {
            delay(1200)
            writeDrafts()
        }
    }

    fun open(file: File, line: Int? = null) {
        viewModelScope.launch {
            val tab = load(TabState(file.absolutePath)) ?: return@launch
            activePath = tab.path
            recentFiles = (listOf(tab.path) + recentFiles).distinct().take(12)
            if (line != null) pendingJump = tab.path to line
            persist()
        }
    }

    fun select(tab: EditorTab) {
        activePath = tab.path
        persist()
    }

    private fun remove(tab: EditorTab) {
        val index = tabs.indexOf(tab)
        if (index < 0) return
        tabs.removeAt(index)
        if (activePath == tab.path) activePath = tabs.getOrNull(index.coerceAtMost(tabs.size - 1))?.path.orEmpty()
        if (conflict?.tab == tab) conflict = null
        persist()
    }

    /** Tutup tab; disimpan dulu, dan tetap terbuka bila ada konflik/gagal. */
    fun close(tab: EditorTab) {
        viewModelScope.launch {
            if (!save(tab)) return@launch
            drafts.delete(tab.path)
            remove(tab)
        }
    }

    fun closeOthers(keep: EditorTab) = tabs.toList().filter { it != keep && !it.pinned }.forEach(::close)
    fun closeAll() = tabs.toList().filter { !it.pinned }.forEach(::close)

    fun togglePin(tab: EditorTab) {
        tab.pinned = !tab.pinned
        val sorted = tabs.sortedByDescending { it.pinned }
        tabs.clear()
        tabs.addAll(sorted)
        persist()
    }

    // ------------------------------------------------------------------ simpan

    suspend fun save(tab: EditorTab, force: Boolean = false): Boolean = saveLock.withLock {
        if (!tab.dirty && !force) return@withLock true
        val text = tab.content.toString()
        val version = tab.version
        val outcome = withContext(Dispatchers.IO) {
            if (text != tab.doc.text) runCatching { FileOps.remember(tab.doc.file) }
            tab.doc.save(text, force)
        }
        when (outcome) {
            is SaveOutcome.Saved -> {
                savedTick++
                if (tab.version == version) {
                    tab.dirty = false
                    withContext(Dispatchers.IO) { drafts.delete(tab.path) }
                }
                true
            }
            is SaveOutcome.Conflict -> {
                activePath = tab.path
                conflict = Conflict(tab, outcome.diskText)
                false
            }
            is SaveOutcome.Failed -> {
                say("Gagal menyimpan ${tab.name}: ${outcome.message}")
                false
            }
        }
    }

    suspend fun saveAll(): Boolean {
        var ok = true
        for (t in tabs.toList()) if (!save(t)) ok = false
        return ok
    }

    fun saveAllAsync(then: () -> Unit = {}) {
        viewModelScope.launch { if (saveAll()) then() }
    }

    /** Konflik: ambil isi disk (bisa diurungkan) atau pertahankan isi editor. */
    fun resolveConflict(useDisk: Boolean) {
        val c = conflict ?: return
        conflict = null
        viewModelScope.launch {
            if (useDisk) {
                if (!c.tab.doc.file.isFile) {
                    drafts.delete(c.tab.path)
                    remove(c.tab)
                    return@launch
                }
                val text = withContext(Dispatchers.IO) { c.tab.doc.reload() }
                if (text != c.tab.content.toString()) c.tab.content.replaceAllText(text)
                c.tab.dirty = false
                drafts.delete(c.tab.path)
            } else save(c.tab, force = true)
        }
    }

    /** Dipanggil saat layar aktif lagi / tugas selesai: agen atau build mungkin mengubah berkas. */
    fun syncExternal() {
        viewModelScope.launch {
            saveLock.withLock {
                for (tab in tabs.toList()) {
                    val changed = withContext(Dispatchers.IO) { tab.doc.changedOnDisk() }
                    if (!changed) continue
                    if (!tab.doc.file.isFile) {
                        if (!tab.dirty) remove(tab) else conflict = Conflict(tab, null)
                    } else if (!tab.dirty) {
                        val text = withContext(Dispatchers.IO) { tab.doc.reload() }
                        if (text != tab.content.toString()) tab.content.replaceAllText(text)
                        tab.dirty = false
                    } else if (conflict == null) {
                        conflict = Conflict(tab, withContext(Dispatchers.IO) { tab.doc.diskText() })
                    }
                }
            }
            refreshTree()
        }
    }

    private fun writeDrafts() {
        val dirty = tabs.filter { it.dirty }.map { Triple(it.path, it.doc.baseHash, it.content.toString()) }
        Graph.scope.launch(Dispatchers.IO) { dirty.forEach { runCatching { drafts.write(it.first, it.second, it.third) } } }
    }

    fun persist() {
        if (!ready) return
        val session = WorkspaceSession(
            tabs = tabs.map { TabState(it.path, it.line, it.column, it.scrollY, it.pinned) },
            active = activePath,
            expanded = expanded.toList(),
            jdk = jdk,
            task = gradleTask,
            recentFiles = recentFiles,
        )
        StudioStore.update { it.copy(sessions = it.sessions + (root.absolutePath to session)) }
    }

    /** Aplikasi ke latar: draf selalu ditulis; simpan ke berkas bila autosave aktif. */
    fun onStop() {
        writeDrafts()
        persist()
        if (StudioStore.state.value.prefs.autoSave) viewModelScope.launch { saveAll() }
    }

    override fun onCleared() {
        if (ready) {
            writeDrafts()
            persist()
        }
    }

    // ------------------------------------------------------------------ operasi berkas

    private fun fileOp(done: String? = null, block: () -> Unit) {
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching(block) }
            r.onSuccess { done?.let(::say) }.onFailure { say(it.message ?: "Operasi gagal") }
            refreshTree()
            indexProject()
        }
    }

    fun create(dir: File, name: String, folder: Boolean) {
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val f = Paths.resolve(root, Paths.relative(root, File(dir, name)))
                    require(!f.exists()) { "Sudah ada" }
                    if (folder) check(f.mkdirs()) { "Gagal membuat folder" }
                    else {
                        f.parentFile?.mkdirs()
                        check(f.createNewFile()) { "Gagal membuat berkas" }
                    }
                    f
                }
            }
            r.onSuccess {
                expandTo(it)
                if (!folder) open(it)
            }.onFailure { say(it.message ?: "Gagal") }
        }
    }

    /** Tab yang terdampak ikut pindah ke path baru (isi & undo tetap). */
    private fun retarget(from: String, to: String) {
        tabs.forEach { t ->
            val next = Paths.remap(t.path, from, to)
            if (next != t.path) {
                drafts.delete(t.path)
                if (activePath == t.path) activePath = next
                t.path = next
                t.doc.file = File(next)
            }
        }
        expanded = expanded.map { Paths.remap(it, from, to) }.toSet()
        StudioStore.remap(from, to)
    }

    fun rename(file: File, name: String) {
        if (name.contains('/') || name == ".." || name == "." || name.isBlank()) return say("Nama tidak valid")
        val target = File(file.parentFile, name)
        viewModelScope.launch {
            if (!saveAll()) return@launch
            if (target.exists() && !target.name.equals(file.name, true)) return@launch say("Nama sudah dipakai")
            val ok = withContext(Dispatchers.IO) { file.renameTo(target) }
            if (!ok) return@launch say("Gagal mengganti nama")
            retarget(file.absolutePath, target.absolutePath)
            persist()
            refreshTree()
            indexProject()
        }
    }

    fun paste(sources: List<File>, dest: File, move: Boolean) {
        viewModelScope.launch {
            if (!saveAll()) return@launch
            val r = withContext(Dispatchers.IO) { runCatching { FileOps.paste(root, sources, dest, move) } }
            r.onSuccess { pairs ->
                if (move) pairs.forEach { (from, to) -> if (from != to) retarget(from.absolutePath, to.absolutePath) }
                say(if (move) "Dipindahkan" else "Disalin")
            }.onFailure { say(it.message ?: "Gagal") }
            expandTo(File(dest, "x"))
            persist()
            indexProject()
        }
    }

    fun duplicate(file: File) = fileOp("Diduplikat") { FileOps.duplicate(file) }

    fun delete(files: List<File>) {
        viewModelScope.launch {
            saveAll()
            for (f in files) {
                tabs.toList().filter { it.path == f.absolutePath || it.path.startsWith(f.absolutePath + "/") }.forEach {
                    drafts.delete(it.path)
                    remove(it)
                }
            }
            fileOp("Dipindahkan ke tempat sampah") { files.filter { it.exists() }.forEach { FileOps.trash(root, it) } }
        }
    }

    fun restoreSnapshot(tab: EditorTab, snapshot: File) {
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) { snapshot.readText().replace("\r\n", "\n") }
            tab.content.replaceAllText(text)
            say("Versi lama dimuat; simpan untuk menerapkan (bisa diurungkan)")
        }
    }

    // ------------------------------------------------------------------ build

    fun build(action: String) {
        saveAllAsync {
            if (!Builder.validAction(action)) return@saveAllAsync say("Nama tugas Gradle tidak sah")
            Builder.start(root, action, jdk)
            panel = Panel.OUTPUT
        }
    }
}
