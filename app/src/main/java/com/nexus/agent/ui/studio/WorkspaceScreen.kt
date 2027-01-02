package com.nexus.agent.ui.studio

import android.content.Intent
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nexus.agent.linux.LinuxEnv
import com.nexus.agent.linux.LinuxManager
import com.nexus.agent.studio.ApkLab
import com.nexus.agent.studio.BuildResult
import com.nexus.agent.studio.Builder
import com.nexus.agent.studio.Studio
import com.nexus.agent.studio.StudioStore
import com.nexus.agent.studio.core.Lang
import com.nexus.agent.studio.core.Search
import com.nexus.agent.studio.core.SearchOptions
import com.nexus.agent.terminal.TerminalActivity
import com.nexus.agent.ui.AppViewModel
import com.nexus.agent.ui.MarkdownText
import com.nexus.agent.ui.NxTextField
import com.nexus.agent.ui.brandBrush
import com.nexus.agent.ui.studio.editor.Shortcut
import com.nexus.agent.ui.studio.editor.replaceAllText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class Pop { PALETTE, FILES, SYMBOLS, GOTO, TASK, SETTINGS, GUIDE, DEPS }

@Composable
fun WorkspaceScreen(
    rootPath: String,
    app: AppViewModel,
    onBack: () -> Unit,
    onAskAi: (project: File, prompt: String) -> Unit,
    onOpenChat: (String) -> Unit,
    onMessage: (String) -> Unit,
) {
    val vm: StudioViewModel = viewModel(key = "studio:$rootPath")
    val ai: AiState = viewModel(key = "ai:$rootPath")
    remember(vm) { vm.init(rootPath) }
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val data by StudioStore.state.collectAsState()
    val prefs = data.prefs
    val busy by LinuxManager.busy.collectAsState()
    val last by Builder.last.collectAsState()
    val result: BuildResult? = last?.takeIf { it.project == vm.root.absolutePath }
    val tab = vm.active
    val drawer = rememberDrawerState(DrawerValue.Closed)

    var pop by remember { mutableStateOf<Pop?>(null) }
    var menu by remember { mutableStateOf(false) }
    var tabMenu by remember { mutableStateOf<EditorTab?>(null) }
    var findOpen by rememberSaveable { mutableStateOf(false) }
    var cursorLine by remember { mutableIntStateOf(0) }
    var cursorColumn by remember { mutableIntStateOf(0) }
    var panelHeight by rememberSaveable { mutableFloatStateOf(280f) }
    var treeWide by rememberSaveable { mutableStateOf(true) }
    var preview by remember { mutableStateOf<File?>(null) }
    var markdown by remember { mutableStateOf<String?>(null) }
    var javaView by remember { mutableStateOf<String?>(null) }

    val isApk = remember(vm.treeVersion) { File(vm.root, "apktool.yml").isFile }
    val isWeb = remember(vm.treeVersion) { Studio.detectKind(vm.root) == "Web" }

    fun back() = vm.saveAllAsync(onBack)

    fun openTerminal(command: String?) {
        if (!LinuxEnv.isInstalled()) return onMessage("Linux belum terpasang (Studio → Toolchain)")
        vm.saveAllAsync {
            ctx.startActivity(
                Intent(ctx, TerminalActivity::class.java)
                    .putExtra(TerminalActivity.EXTRA_CWD, vm.root.absolutePath)
                    .apply { if (command != null) putExtra(TerminalActivity.EXTRA_RUN, command) },
            )
        }
    }

    /** Perintah untuk menjalankan proyek konsol di terminal (agar input() tidak menggantung). */
    fun interactiveCommand(): String? = when {
        File(vm.root, "main.py").isFile -> "python3 main.py"
        File(vm.root, "index.js").isFile -> "node index.js"
        File(vm.root, "Main.java").isFile -> "java Main.java"
        File(vm.root, "main.cpp").isFile -> "g++ -std=c++17 -O2 main.cpp -o /tmp/nx-run && /tmp/nx-run"
        else -> null
    }

    fun rebuildApk() = vm.saveAllAsync {
        if (ApkLab.rebuild(vm.root)) vm.panel = Panel.OUTPUT else onMessage("Tugas lain sedang berjalan")
    }

    fun run() {
        val gradle = File(vm.root, "settings.gradle.kts").exists() || File(vm.root, "settings.gradle").exists()
        val command = interactiveCommand()
        when {
            isApk -> rebuildApk()
            isWeb -> vm.saveAllAsync { preview = File(vm.root, "index.html") }
            command != null && !gradle -> openTerminal(command)
            else -> vm.saveAllAsync {
                scope.launch {
                    // Program konsol Gradle yang meminta input harus lewat terminal.
                    val interactive = gradle && withContext(Dispatchers.IO) {
                        Studio.detectKind(vm.root) != "Android" && Search.projectFiles(vm.root, 300_000)
                            .filter { it.extension == "kt" || it.extension == "java" }.take(200)
                            .any { com.nexus.agent.studio.core.CodeOps.needsInput(it.readText()) }
                    }
                    if (interactive) {
                        val scripts = withContext(Dispatchers.IO) { Builder.installScripts() }
                        openTerminal("bash $scripts/nx-build.sh ${Builder.quote(LinuxEnv.canonical(vm.root.absolutePath))} run ${vm.jdk}")
                    } else vm.build("run")
                }
            }
        }
    }

    fun goToDefinition() {
        val t = vm.active ?: return
        val word = vm.editor.selectedText().ifBlank {
            com.nexus.agent.studio.core.CodeOps.wordAt(t.content.getLine(vm.editor.line()), vm.editor.column())
        }
        val hits = vm.projectSymbols.filter { it.second.name == word }
        when {
            word.isBlank() -> onMessage("Letakkan kursor pada sebuah nama")
            hits.isEmpty() -> onMessage("Definisi \"$word\" tidak ditemukan di proyek")
            else -> vm.open(hits.first().first, hits.first().second.line)
        }
    }

    fun showPreview() {
        val t = vm.active ?: return
        if (t.lang == Lang.MARKDOWN) markdown = t.content.toString()
        else vm.saveAllAsync { preview = t.doc.file }
    }

    fun commands(): List<PaletteItem> = buildList {
        fun cmd(title: String, hint: String = "", action: () -> Unit) = add(PaletteItem(title, hint, action))
        cmd("Buka berkas cepat", "Ctrl+P") { vm.indexProject(); pop = Pop.FILES }
        cmd("Simpan semua", "Ctrl+S") { vm.saveAllAsync { onMessage("Tersimpan") } }
        cmd("Jalankan proyek") { run() }
        if (isApk) {
            cmd("Rakit ulang + tanda tangan APK") { rebuildApk() }
            val signed = ApkLab.signedOutput(vm.root)
            if (signed.isFile) cmd("Pasang APK hasil rakitan") { Builder.installApk(signed)?.let(onMessage) }
        } else {
            cmd("Build APK debug") { vm.build("debug") }
            cmd("Build APK release") { vm.build("release") }
            cmd("Bersihkan build") { vm.build("clean") }
            cmd("Jalankan tugas Gradle…", vm.gradleTask) { pop = Pop.TASK }
            cmd("Ganti JDK", "sekarang JDK ${vm.jdk}") { vm.jdk = if (vm.jdk == 17) 21 else 17; vm.persist() }
            cmd("Dependensi (Maven)") { pop = Pop.DEPS }
        }
        cmd("Jalankan di terminal interaktif") { openTerminal(interactiveCommand()) }
        cmd("Cari & ganti di berkas", "Ctrl+F") { findOpen = true }
        cmd("Cari di seluruh proyek", "Ctrl+Shift+F") { vm.panel = Panel.SEARCH }
        cmd("Ke baris…") { pop = Pop.GOTO }
        cmd("Lompat ke simbol proyek") { vm.indexProject(); pop = Pop.SYMBOLS }
        cmd("Ke definisi") { goToDefinition() }
        cmd("Outline & penanda") { vm.panel = Panel.OUTLINE }
        if (tab != null) {
            cmd("Tandai / hapus penanda baris") { StudioStore.toggleBookmark(tab.path, vm.editor.line()) }
            cmd("Komentari / buka komentar", "Ctrl+/") { vm.editor.toggleComment(tab.lang) }
            cmd("Duplikat baris", "Ctrl+D") { vm.editor.duplicateLine() }
            cmd("Hapus baris") { vm.editor.deleteLines() }
            cmd("Pindahkan baris ke atas") { vm.editor.moveLines(false) }
            cmd("Pindahkan baris ke bawah") { vm.editor.moveLines(true) }
            cmd("Indentasi seleksi") { vm.editor.indent() }
            cmd("Kurangi indentasi") { vm.editor.unindent() }
            cmd("Pilih blok") { vm.editor.selectBlock() }
            if (tab.lang in setOf(Lang.MARKDOWN, Lang.HTML) || tab.name.endsWith(".svg")) cmd("Pratinjau") { showPreview() }
            if (tab.name.endsWith(".smali")) cmd("Smali → Java") {
                vm.saveAllAsync {
                    onMessage("Mengonversi ke Java…")
                    scope.launch {
                        withContext(Dispatchers.IO) { ApkLab.smaliToJava(tab.doc.file) }
                            .onSuccess { javaView = it }
                            .onFailure { onMessage(it.message ?: "Konversi gagal") }
                    }
                }
            }
        }
        cmd("Bungkus baris (word wrap)") { StudioStore.prefs { it.copy(wordWrap = !it.wordWrap) } }
        cmd("Perbesar huruf") { StudioStore.prefs { it.copy(fontSize = (it.fontSize + 1).coerceAtMost(28)) } }
        cmd("Perkecil huruf") { StudioStore.prefs { it.copy(fontSize = (it.fontSize - 1).coerceAtLeast(8)) } }
        cmd("Git") { vm.panel = Panel.GIT }
        cmd("AI: panel asisten") { vm.panel = Panel.AI }
        cmd("Tanya AI tentang proyek ini (chat)") {
            vm.saveAllAsync {
                val focus = vm.active?.let { " Fokus pada berkas ${vm.relative(it.path)}." }.orEmpty()
                onAskAi(vm.root, "Pelajari struktur proyek ini lalu jelaskan secara ringkas dan sarankan perbaikan.$focus")
            }
        }
        cmd("Pengaturan Studio") { pop = Pop.SETTINGS }
        cmd("Panduan singkat") { pop = Pop.GUIDE }
    }

    fun shortcut(s: Shortcut) {
        when (s) {
            Shortcut.SAVE -> vm.saveAllAsync { onMessage("Tersimpan") }
            Shortcut.UNDO -> vm.editor.undo()
            Shortcut.REDO -> vm.editor.redo()
            Shortcut.FIND -> findOpen = true
            Shortcut.OPEN_FILE -> pop = Pop.FILES
            Shortcut.COMMENT -> vm.active?.let { vm.editor.toggleComment(it.lang) }
            Shortcut.SEARCH_PROJECT -> vm.panel = Panel.SEARCH
            Shortcut.PALETTE -> pop = Pop.PALETTE
            Shortcut.DUPLICATE -> vm.editor.duplicateLine()
        }
    }

    LaunchedEffect(Unit) {
        vm.messages.collect { onMessage(it) }
    }
    LaunchedEffect(busy) { if (busy == null) vm.syncExternal() }
    LaunchedEffect(Unit) {
        if (!StudioStore.state.value.prefs.guideShown) {
            StudioStore.prefs { it.copy(guideShown = true) }
            pop = Pop.GUIDE
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.onStop() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.syncExternal() }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) scope.launch {
            vm.saveAll()
            withContext(Dispatchers.IO) { Studio.exportZip(vm.root, uri) }
                .onSuccess { onMessage("$it berkas diekspor") }
                .onFailure { onMessage("Ekspor gagal: ${it.message}") }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(cs.background)) {
        val wide = maxWidth >= 600.dp
        val veryWide = maxWidth >= 900.dp
        val screenHeight = maxHeight.value

        ModalNavigationDrawer(
            drawerState = drawer,
            // Geser hanya untuk menutup, supaya tidak bentrok dengan gulir horizontal editor.
            gesturesEnabled = drawer.isOpen,
            drawerContent = {
                ModalDrawerSheet(Modifier.width(300.dp)) {
                    if (!wide) {
                        FileTree(vm, onOpenFile = { vm.open(it); scope.launch { drawer.close() } }, modifier = Modifier.fillMaxSize())
                    }
                }
            },
        ) {
            Column(Modifier.fillMaxSize().statusBarsPadding().imePadding().navigationBarsPadding()) {
                // ---------------------------------------------------------- bilah atas
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { back() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Kembali") }
                    IconButton(onClick = { if (wide) treeWide = !treeWide else scope.launch { drawer.open() } }) {
                        Icon(Icons.Rounded.AccountTree, "Pohon berkas", tint = cs.primary)
                    }
                    Column(Modifier.weight(1f).clickable(onClickLabel = "Buka berkas cepat") { vm.indexProject(); pop = Pop.FILES }) {
                        Text(vm.root.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            tab?.let { vm.relative(it.path).replace("/", " › ") } ?: "Pilih berkas",
                            style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (tab?.dirty == true) {
                        IconButton(onClick = { vm.saveAllAsync { onMessage("Tersimpan") } }) { Icon(Icons.Rounded.Save, "Simpan", tint = cs.primary) }
                    }
                    Box(
                        Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).background(brandBrush()).clickable { run() },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Rounded.PlayArrow, if (isApk) "Rakit ulang APK" else "Jalankan", tint = cs.onPrimary) }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "Menu") }
                        DropdownMenu(menu, { menu = false }) {
                            @Composable
                            fun item(label: String, action: () -> Unit) =
                                DropdownMenuItem(text = { Text(label) }, onClick = { menu = false; action() })
                            item("Perintah…") { pop = Pop.PALETTE }
                            item("Buka berkas cepat") { vm.indexProject(); pop = Pop.FILES }
                            item("Cari & ganti") { findOpen = true }
                            if (!isApk) {
                                item("Build APK debug") { vm.build("debug") }
                                item("Build APK release") { vm.build("release") }
                                item("Tugas Gradle…") { pop = Pop.TASK }
                            }
                            item("Git") { vm.panel = Panel.GIT }
                            item("Ekspor proyek (ZIP)") { exporter.launch("${vm.root.name}.zip") }
                            item("Pengaturan Studio") { pop = Pop.SETTINGS }
                        }
                    }
                }

                // ---------------------------------------------------------- tab berkas
                if (vm.tabs.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp)) {
                        vm.tabs.forEach { t ->
                            val on = t.path == vm.activePath
                            Box {
                                Row(
                                    Modifier.padding(end = 4.dp).clip(RoundedCornerShape(12.dp))
                                        .background(if (on) cs.primaryContainer else cs.surfaceContainer)
                                        .combinedClickable(onClick = { vm.select(t) }, onLongClick = { tabMenu = t }, onLongClickLabel = "Menu tab")
                                        .heightIn(min = 44.dp).padding(start = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (t.pinned) Icon(Icons.Rounded.PushPin, "Disematkan", Modifier.size(12.dp))
                                    Text(
                                        (if (t.dirty) "● " else "") + t.name,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                                    )
                                    Box(
                                        Modifier.size(40.dp).clickable(onClickLabel = "Tutup tab") { vm.close(t) },
                                        contentAlignment = Alignment.Center,
                                    ) { Icon(Icons.Rounded.Close, "Tutup ${t.name}", Modifier.size(16.dp)) }
                                }
                                if (tabMenu == t) {
                                    DropdownMenu(true, { tabMenu = null }) {
                                        DropdownMenuItem(text = { Text(if (t.pinned) "Lepas sematan" else "Sematkan") }, onClick = { tabMenu = null; vm.togglePin(t) })
                                        DropdownMenuItem(text = { Text("Tutup") }, onClick = { tabMenu = null; vm.close(t) })
                                        DropdownMenuItem(text = { Text("Tutup lainnya") }, onClick = { tabMenu = null; vm.closeOthers(t) })
                                        DropdownMenuItem(text = { Text("Tutup semua") }, onClick = { tabMenu = null; vm.closeAll() })
                                    }
                                }
                            }
                        }
                    }
                }

                if (findOpen && tab != null) FindBar(vm, tab, onClose = { findOpen = false })

                // ---------------------------------------------------------- isi
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    if (wide && treeWide) {
                        FileTree(vm, onOpenFile = { vm.open(it) }, modifier = Modifier.width(250.dp).fillMaxHeight())
                    }
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        if (tab == null) {
                            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                if (vm.loading) Text("Memuat…") else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    TextButton(onClick = { if (wide) treeWide = true else scope.launch { drawer.open() } }) { Text("Buka pohon berkas") }
                                    TextButton(onClick = { vm.indexProject(); pop = Pop.FILES }) { Text("Cari berkas (Ctrl+P)") }
                                    TextButton(onClick = { pop = Pop.PALETTE }) { Text("Semua perintah") }
                                }
                            }
                        } else {
                            EditorPane(
                                vm, tab, prefs,
                                problems = result?.problems.orEmpty(),
                                bookmarks = data.bookmarks[tab.path].orEmpty(),
                                onCursor = { l, c -> cursorLine = l; cursorColumn = c },
                                onShortcut = ::shortcut,
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                            )
                            SymbolBar(vm, tab, prefs.haptics)
                        }
                    }
                    if (veryWide && vm.panel != null) {
                        Surface(Modifier.width(380.dp).fillMaxHeight(), color = cs.surfaceContainerLow) {
                            PanelContent(vm, ai, app, result, onOpenChat, ::openTerminal)
                        }
                    }
                }

                // ---------------------------------------------------------- panel bawah
                AnimatedVisibility(visible = !veryWide && vm.panel != null) {
                    val density = LocalDensity.current.density
                    Surface(color = cs.surfaceContainerLow, shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)) {
                        Column(Modifier.fillMaxWidth().height(panelHeight.coerceIn(140f, (screenHeight * 0.7f).coerceAtLeast(160f)).dp)) {
                            Box(
                                Modifier.fillMaxWidth().height(24.dp)
                                    .semantics { contentDescription = "Tarik untuk mengubah tinggi panel" }
                                    .pointerInput(Unit) {
                                        detectVerticalDragGestures { change, dy ->
                                            change.consume()
                                            panelHeight = (panelHeight - dy / density).coerceIn(140f, 620f)
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) { Box(Modifier.width(48.dp).height(5.dp).clip(RoundedCornerShape(3.dp)).background(cs.outline)) }
                            Box(Modifier.weight(1f)) { PanelContent(vm, ai, app, result, onOpenChat, ::openTerminal) }
                        }
                    }
                }

                // ---------------------------------------------------------- bilah status
                Row(
                    Modifier.fillMaxWidth().background(cs.surfaceContainer).horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (tab != null) {
                        TextButton(onClick = { pop = Pop.GOTO }) { Text("${cursorLine + 1}:${cursorColumn + 1} · ${tab.lang.title}") }
                    }
                    val errors = result?.problems?.count { !it.warning } ?: 0
                    Panel.entries.forEach { p ->
                        val label = if (p == Panel.PROBLEMS && errors > 0) "${p.title} ($errors)" else p.title
                        FilterChip(vm.panel == p, { vm.panel = if (vm.panel == p) null else p }, { Text(label) }, Modifier.padding(end = 4.dp))
                    }
                }
            }
        }
    }

    BackHandler {
        when {
            drawer.isOpen -> scope.launch { drawer.close() }
            findOpen -> findOpen = false
            vm.panel != null -> vm.panel = null
            else -> back()
        }
    }

    // -------------------------------------------------------------- dialog
    vm.conflict?.let { c ->
        var showDiff by remember(c) { mutableStateOf(false) }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { vm.conflict = null },
            title = { Text("${c.tab.name} berubah di disk") },
            text = {
                Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                    Text(
                        if (c.diskText == null) "Berkas dihapus oleh proses lain (mis. agen AI)."
                        else "Berkas diubah oleh proses lain (mis. agen AI) dan Anda juga punya suntingan yang belum disimpan.",
                    )
                    if (showDiff) {
                        val diff = remember(c) {
                            val disk = c.diskText.orEmpty()
                            com.nexus.agent.studio.core.Diff.hunks(disk, c.tab.content.toString()).joinToString("\n@@\n") { h ->
                                com.nexus.agent.studio.core.Diff.view(disk, h).joinToString("\n") { "${it.kind} ${it.text}" }
                            }
                        }
                        Text("- versi disk   + versi saya", style = MaterialTheme.typography.labelSmall)
                        DiffText(diff)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { vm.resolveConflict(false) }) { Text("Pakai versi saya") } },
            dismissButton = {
                Row {
                    TextButton(onClick = { vm.resolveConflict(true) }) { Text("Pakai versi disk") }
                    TextButton(onClick = { showDiff = !showDiff }) { Text("Lihat diff") }
                }
            },
        )
    }

    when (pop) {
        Pop.PALETTE -> Palette("Perintah", commands()) { if (pop == Pop.PALETTE) pop = null }
        Pop.FILES -> Palette(
            "Buka berkas",
            vm.projectFiles.map { f -> PaletteItem(vm.relative(f)) { vm.open(f) } },
        ) { pop = null }
        Pop.SYMBOLS -> Palette(
            "Simbol proyek",
            vm.projectSymbols.map { (f, s) -> PaletteItem(s.name, "${s.kind} · ${vm.relative(f)}:${s.line}") { vm.open(f, s.line) } },
        ) { pop = null }
        Pop.GOTO -> InputDialog("Ke baris", "Nomor baris", onDismiss = { pop = null }) { s -> s.toIntOrNull()?.let { vm.editor.goTo(it - 1) } }
        Pop.TASK -> InputDialog("Tugas Gradle", "mis. assembleDebug, :app:testDebugUnitTest, bundleRelease", vm.gradleTask, "Jalankan", onDismiss = { pop = null }) {
            vm.gradleTask = it
            vm.persist()
            vm.build("task:$it")
        }
        Pop.SETTINGS -> StudioSettingsSheet(onDismiss = { if (pop == Pop.SETTINGS) pop = null }) { pop = Pop.GUIDE }
        Pop.GUIDE -> GuideDialog { pop = null }
        Pop.DEPS -> DependencyDialog(vm) { pop = null }
        null -> Unit
    }

    javaView?.let { code ->
        FullDialog("Smali → Java", onClose = { javaView = null }) {
            val colors = if (com.nexus.agent.ui.isDarkScheme()) DarkCode else LightCode
            val lines = remember(code) { code.split('\n') }
            androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize().horizontalScroll(rememberScrollState()).padding(10.dp)) {
                items(lines.size) { i ->
                    Text(highlight(lines[i], com.nexus.agent.ui.studio.Lang.JAVA, colors), fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, softWrap = false)
                }
            }
        }
    }
    markdown?.let { text ->
        FullDialog("Pratinjau Markdown", onClose = { markdown = null }) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) { MarkdownText(text.take(60_000)) }
        }
    }
    preview?.let { f ->
        FullDialog(f.name, onClose = { preview = null }) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { c -> previewWebView(c, vm.root, f) },
                onRelease = {
                    it.stopLoading()
                    it.destroy()
                },
            )
        }
    }
}

/**
 * WebView pratinjau yang dikunci: berkas proyek disajikan lewat origin semu, tanpa akses file://
 * maupun content://, dan tidak bisa keluar dari folder proyek (penting untuk proyek hasil clone).
 */
private fun previewWebView(context: android.content.Context, root: File, page: File): WebView = WebView(context).apply {
    val host = "preview.nexus.invalid"
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
    settings.allowFileAccess = false
    settings.allowContentAccess = false
    webViewClient = object : WebViewClient() {
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            val url = request.url
            if (url.host != host) return null
            val file = File(root, url.path.orEmpty().trimStart('/'))
            val hidden = url.pathSegments.any { it.startsWith(".") }
            if (hidden || !file.isFile || !com.nexus.agent.studio.core.Paths.inside(root, file)) {
                return WebResourceResponse("text/plain", "utf-8", 404, "Not Found", emptyMap(), "".byteInputStream())
            }
            val mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase())
                ?: if (file.extension == "js" || file.extension == "mjs") "text/javascript" else "application/octet-stream"
            return WebResourceResponse(mime, "utf-8", file.inputStream())
        }

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = request.url.host != host
    }
    val path = com.nexus.agent.studio.core.Paths.relative(root, page).split('/').joinToString("/") { android.net.Uri.encode(it) }
    loadUrl("https://$host/$path")
}

@Composable
private fun PanelContent(
    vm: StudioViewModel,
    ai: AiState,
    app: AppViewModel,
    result: BuildResult?,
    onOpenChat: (String) -> Unit,
    onTerminal: (String?) -> Unit,
) {
    when (vm.panel) {
        Panel.OUTPUT -> OutputPanel(vm, result) { r ->
            vm.panel = Panel.AI
            ai.send(app, vm, "Build proyek ini gagal. Baca errornya, perbaiki kode sumbernya, lalu jalankan build_project sampai sukses.\n```\n${r.tail.takeLast(4000)}\n```")
        }
        Panel.PROBLEMS -> ProblemsPanel(vm, result?.problems.orEmpty())
        Panel.TERMINAL -> TerminalPanel(vm, onTerminal)
        Panel.SEARCH -> SearchPanel(vm)
        Panel.GIT -> GitPanel(vm)
        Panel.AI -> AiPanel(vm, ai, app, result, onOpenChat)
        Panel.OUTLINE -> OutlinePanel(vm)
        null -> Unit
    }
}

@Composable
private fun FindBar(vm: StudioViewModel, tab: EditorTab, onClose: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    var query by rememberSaveable { mutableStateOf("") }
    var replacement by rememberSaveable { mutableStateOf("") }
    var options by remember { mutableStateOf(SearchOptions()) }
    val matches = remember(query, options, tab, tab.version) {
        Search.pattern(query, options)?.let { Search.matches(tab.content.toString(), it) }.orEmpty()
    }
    var index by remember(query, options, tab) { mutableIntStateOf(-1) }

    fun jump(forward: Boolean) {
        if (matches.isEmpty()) return
        index = if (forward) {
            matches.indexOfFirst { it.first >= vm.editor.endOffset() }.let { if (it < 0) 0 else it }
        } else {
            matches.indexOfLast { it.last < vm.editor.offset() }.let { if (it < 0) matches.lastIndex else it }
        }
        vm.editor.select(matches[index].first, matches[index].last + 1)
    }

    Column(Modifier.fillMaxWidth().background(cs.surfaceContainerLow).padding(horizontal = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            NxTextField(query, { query = it }, "Cari", Modifier.weight(1f))
            Text(
                if (query.isEmpty()) "" else if (Search.pattern(query, options) == null) "regex?" else "${index + 1}/${matches.size}",
                Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.labelMedium,
            )
            IconButton(onClick = { jump(false) }) { Icon(Icons.Rounded.KeyboardArrowUp, "Sebelumnya") }
            IconButton(onClick = { jump(true) }) { Icon(Icons.Rounded.KeyboardArrowDown, "Berikutnya") }
            IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Tutup pencarian") }
        }
        NxTextField(replacement, { replacement = it }, "Ganti dengan")
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(options.matchCase, { options = options.copy(matchCase = !options.matchCase) }, { Text("Aa") }, Modifier.padding(end = 4.dp))
            FilterChip(options.wholeWord, { options = options.copy(wholeWord = !options.wholeWord) }, { Text("Kata") }, Modifier.padding(end = 4.dp))
            FilterChip(options.regex, { options = options.copy(regex = !options.regex) }, { Text(".*") })
            TextButton(enabled = matches.isNotEmpty(), onClick = {
                val regex = Search.pattern(query, options) ?: return@TextButton
                val selected = vm.editor.selectedText()
                if (selected.isNotEmpty() && regex.matches(selected)) {
                    runCatching { Search.replaceAll(selected, regex, replacement, options).first }
                        .onSuccess { vm.editor.insert(it) }
                        .onFailure { vm.say(it.message ?: "Gagal") }
                }
                jump(true)
            }) { Text("Ganti") }
            TextButton(enabled = matches.isNotEmpty(), onClick = {
                val regex = Search.pattern(query, options) ?: return@TextButton
                runCatching { Search.replaceAll(tab.content.toString(), regex, replacement, options) }
                    .onSuccess { (text, count) ->
                        // Satu operasi pada buffer → satu kali urungkan.
                        tab.content.replaceAllText(text)
                        vm.say("$count diganti")
                    }
                    .onFailure { vm.say(it.message ?: "Gagal") }
            }) { Text("Ganti semua") }
        }
    }
}

@Composable
private fun FullDialog(title: String, onClose: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize().padding(8.dp), shape = RoundedCornerShape(20.dp)) {
            Column {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Tutup") }
                }
                content()
            }
        }
    }
}
