package com.nexus.agent.ui.studio

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nexus.agent.linux.LinuxEnv
import com.nexus.agent.linux.LinuxManager
import com.nexus.agent.studio.ApkLab
import com.nexus.agent.studio.BuildResult
import com.nexus.agent.studio.BuildTracker
import com.nexus.agent.studio.Builder
import com.nexus.agent.studio.RunController
import com.nexus.agent.studio.RunPhase
import com.nexus.agent.studio.Studio
import com.nexus.agent.studio.StudioStore
import com.nexus.agent.studio.TaskQueue
import com.nexus.agent.studio.TaskStatus
import com.nexus.agent.studio.Toolchain
import com.nexus.agent.studio.core.CodeOps
import com.nexus.agent.studio.core.Lang
import com.nexus.agent.studio.core.Paths
import com.nexus.agent.studio.core.Search
import com.nexus.agent.studio.sync.Diagnosis
import com.nexus.agent.studio.sync.GradleFiles
import com.nexus.agent.studio.sync.SyncFix
import com.nexus.agent.studio.sync.SyncManager
import com.nexus.agent.studio.sync.SyncState
import com.nexus.agent.studio.sync.SyncStatus
import com.nexus.agent.terminal.TerminalActivity
import com.nexus.agent.ui.AppViewModel
import com.nexus.agent.ui.MarkdownText
import com.nexus.agent.ui.studio.design.ProgressStrip
import com.nexus.agent.ui.studio.design.Sd
import com.nexus.agent.ui.studio.design.StatusBar
import com.nexus.agent.ui.studio.design.StudioButton
import com.nexus.agent.ui.studio.design.StudioDivider
import com.nexus.agent.ui.studio.design.StudioIconButton
import com.nexus.agent.ui.studio.design.StudioTheme
import com.nexus.agent.ui.studio.design.StudioTopBar
import com.nexus.agent.ui.studio.design.Sx
import com.nexus.agent.ui.studio.design.ToolWindow
import com.nexus.agent.ui.studio.design.VerticalLine
import com.nexus.agent.ui.studio.design.fileVisual
import com.nexus.agent.ui.studio.editor.Shortcut
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class Pop { PALETTE, FILES, SYMBOLS, GOTO, TASK, TASK_CUSTOM, SETTINGS, GUIDE, DEPS }

@Composable
fun WorkspaceScreen(
    rootPath: String,
    app: AppViewModel,
    onBack: () -> Unit,
    onAskAi: (project: File, prompt: String) -> Unit,
    onOpenChat: (String) -> Unit,
    onMessage: (String) -> Unit,
) = StudioTheme {
    Workspace(rootPath, app, onBack, onAskAi, onOpenChat, onMessage)
}

@Composable
private fun Workspace(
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
    val c = Sx.colors
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val data by StudioStore.state.collectAsState()
    val prefs = data.prefs
    val busy by LinuxManager.busy.collectAsState()
    val last by Builder.last.collectAsState()
    val result: BuildResult? = last?.takeIf { it.project == vm.root.absolutePath }
    val syncStates by SyncManager.states.collectAsState()
    val sync = syncStates[vm.root.absolutePath] ?: SyncState()
    val model = sync.model
    val runState by RunController.state.collectAsState()
    val tasks by TaskQueue.tasks.collectAsState()
    val buildNodes by BuildTracker.tasks.collectAsState()
    val tab = vm.active
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val ime = WindowInsets.isImeVisible

    var pop by remember { mutableStateOf<Pop?>(null) }
    var menu by remember { mutableStateOf(false) }
    var findOpen by rememberSaveable { mutableStateOf(false) }
    var cursorLine by remember { mutableIntStateOf(0) }
    var cursorColumn by remember { mutableIntStateOf(0) }
    var panelHeight by rememberSaveable { mutableFloatStateOf(300f) }
    var panelMax by rememberSaveable { mutableStateOf(false) }
    var panelFocused by remember { mutableStateOf(false) }
    var drawerTool by rememberSaveable { mutableStateOf(DrawerTool.PROJECT) }
    var sideOpen by rememberSaveable { mutableStateOf(true) }
    var bannerHidden by remember(sync.stale, sync.status) { mutableStateOf(false) }
    var preview by remember { mutableStateOf<File?>(null) }
    var markdown by remember { mutableStateOf<String?>(null) }
    var javaView by remember { mutableStateOf<String?>(null) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val isApk = remember(vm.treeVersion) { File(vm.root, "apktool.yml").isFile }
    val kind = remember(vm.treeVersion) { Studio.detectKind(vm.root) }
    val isWeb = kind == "Web"
    val isGradle = remember(vm.treeVersion) { GradleFiles.isGradleProject(vm.root) }
    val selected = remember(model, data.variants, data.activeModule) { VariantStore.selected(vm.root, model) }
    val simpleVariant = data.variants[vm.root.absolutePath + "|"] ?: "debug"
    val variantName = selected?.second?.name ?: simpleVariant
    val variantOptions = selected?.first?.variants?.map { it.name } ?: if (kind == "Android") listOf("debug", "release") else emptyList()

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

    fun openPanel(panel: Panel) {
        vm.panel = panel
    }

    fun openDrawer(tool: DrawerTool) {
        drawerTool = tool
        sideOpen = true
        scope.launch { drawer.open() }
    }

    fun rebuildApk() = vm.saveAllAsync {
        if (ApkLab.rebuild(vm.root)) openPanel(Panel.LOGS) else onMessage("Tugas lain sedang berjalan")
    }

    fun variantAction(): String? = selected?.let { (module, variant) -> "variant:${module.dir}|${variant.outputDir}|${variant.assembleTask}" }

    fun buildVariant() {
        val action = variantAction() ?: return vm.build(if (kind == "Android") simpleVariant else "debug")
        vm.build(action)
    }

    fun run() {
        val command = interactiveCommand()
        when {
            isApk -> rebuildApk()
            isWeb -> vm.saveAllAsync { preview = File(vm.root, "index.html") }
            command != null && !isGradle -> openTerminal(command)
            else -> vm.saveAllAsync {
                val action = variantAction()
                when {
                    action != null -> {
                        RunController.run(vm.root, action, vm.jdk)
                        openPanel(Panel.OUTPUT)
                    }
                    kind == "Android" -> {
                        RunController.run(vm.root, if (simpleVariant == "release") "release" else "run", vm.jdk)
                        openPanel(Panel.OUTPUT)
                    }
                    else -> scope.launch {
                        // Program konsol Gradle yang meminta input harus lewat terminal.
                        val interactive = isGradle && withContext(Dispatchers.IO) {
                            Search.projectFiles(vm.root, 300_000)
                                .filter { it.extension == "kt" || it.extension == "java" }.take(200)
                                .any { CodeOps.needsInput(it.readText()) }
                        }
                        if (interactive) {
                            val scripts = withContext(Dispatchers.IO) { Builder.installScripts() }
                            openTerminal("bash $scripts/nx-build.sh ${Builder.quote(LinuxEnv.canonical(vm.root.absolutePath))} run ${vm.jdk}")
                        } else vm.build("run")
                    }
                }
            }
        }
    }

    val running = runState.active && runState.project == vm.root.absolutePath
    val stoppable = running || (busy != null && !sync.active)
    fun stop() {
        if (running) RunController.stop()
        else {
            val task = tasks.lastOrNull { it.status == TaskStatus.RUNNING }
            if (task != null) TaskQueue.cancel(task.id) else LinuxManager.cancel()
        }
    }

    fun syncNow() = vm.saveAllAsync { SyncManager.start(vm.root, vm.jdk) }

    fun applyFix(d: Diagnosis) {
        fun installThenSync(ids: List<String>) {
            Builder.queueToolchain(ids)
            SyncManager.start(vm.root, vm.jdk)
        }
        when (d.fix) {
            SyncFix.RETRY -> syncNow()
            SyncFix.INSTALL_TOOLCHAIN -> installThenSync(Toolchain.essentials)
            SyncFix.INSTALL_SDK -> installThenSync(listOf("sdk"))
            SyncFix.INSTALL_NDK -> installThenSync(listOf("ndk", "cmake"))
            SyncFix.USE_JDK17 -> {
                vm.jdk = 17
                vm.persist()
                syncNow()
            }
            SyncFix.USE_JDK21 -> {
                vm.jdk = 21
                vm.persist()
                if (Toolchain.installed("jdk21")) syncNow() else installThenSync(listOf("jdk21"))
            }
            SyncFix.SET_GRADLE_VERSION -> SyncManager.setGradleVersion(vm.root, d.argument, vm.jdk)
            SyncFix.OPEN_FILE -> {
                val f = File(d.argument)
                if (f.isFile && Paths.inside(vm.root, f)) vm.open(f, d.line) else onMessage("Berkas di luar proyek: ${f.name}")
            }
        }
    }

    fun goToDefinition() {
        val t = vm.active ?: return
        val word = vm.editor.selectedText().ifBlank { CodeOps.wordAt(t.content.getLine(vm.editor.line()), vm.editor.column()) }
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

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) scope.launch {
            vm.saveAll()
            withContext(Dispatchers.IO) { Studio.exportZip(vm.root, uri) }
                .onSuccess { onMessage("$it berkas diekspor") }
                .onFailure { onMessage("Ekspor gagal: ${it.message}") }
        }
    }

    fun commands(): List<PaletteItem> = buildList {
        fun cmd(title: String, hint: String = "", action: () -> Unit) = add(PaletteItem(title, hint, action))
        cmd("Buka berkas cepat", "Ctrl+P") { vm.indexProject(); pop = Pop.FILES }
        cmd("Simpan semua", "Ctrl+S") { vm.saveAllAsync { onMessage("Tersimpan") } }
        cmd("Jalankan proyek") { run() }
        if (isGradle) cmd("Sync proyek dengan Gradle") { syncNow() }
        if (isApk) {
            cmd("Rakit ulang + tanda tangan APK") { rebuildApk() }
            val signed = ApkLab.signedOutput(vm.root)
            if (signed.isFile) cmd("Pasang APK hasil rakitan") { Builder.installApk(signed)?.let(onMessage) }
        } else {
            cmd("Build varian terpilih", variantName) { buildVariant(); openPanel(Panel.OUTPUT) }
            cmd("Build APK debug") { vm.build("debug") }
            cmd("Build APK release") { vm.build("release") }
            cmd("Bersihkan build") { vm.build("clean") }
            cmd("Jalankan tugas Gradle…", vm.gradleTask) { pop = Pop.TASK }
            cmd("Ganti JDK", "sekarang JDK ${vm.jdk}") { vm.jdk = if (vm.jdk == 17) 21 else 17; vm.persist() }
            cmd("Dependensi (Maven)") { pop = Pop.DEPS }
        }
        cmd("Jalankan di terminal interaktif") { openTerminal(interactiveCommand()) }
        cmd("Cari & ganti di berkas", "Ctrl+F") { findOpen = true }
        cmd("Cari di seluruh proyek", "Ctrl+Shift+F") { openDrawer(DrawerTool.SEARCH) }
        cmd("Ke baris…") { pop = Pop.GOTO }
        cmd("Lompat ke simbol proyek") { vm.indexProject(); pop = Pop.SYMBOLS }
        cmd("Ke definisi") { goToDefinition() }
        cmd("Outline & penanda") { openPanel(Panel.OUTLINE) }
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
        cmd("Git") { openPanel(Panel.GIT) }
        cmd("AI: panel asisten") { openPanel(Panel.AI) }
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
            Shortcut.SEARCH_PROJECT -> openDrawer(DrawerTool.SEARCH)
            Shortcut.PALETTE -> pop = Pop.PALETTE
            Shortcut.DUPLICATE -> vm.editor.duplicateLine()
        }
    }

    LaunchedEffect(Unit) { vm.messages.collect { onMessage(it) } }
    LaunchedEffect(Unit) {
        val auto = StudioStore.state.value.prefs.autoSync
        withContext(Dispatchers.IO) { SyncManager.open(vm.root, vm.jdk, auto) }
    }
    LaunchedEffect(vm.savedTick, busy) { withContext(Dispatchers.IO) { SyncManager.checkStale(vm.root) } }
    LaunchedEffect(busy) { if (busy == null) vm.syncExternal() }
    LaunchedEffect(busy != null || sync.active) {
        while (busy != null || sync.active) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    LaunchedEffect(Unit) {
        if (!StudioStore.state.value.prefs.guideShown) {
            StudioStore.prefs { it.copy(guideShown = true) }
            pop = Pop.GUIDE
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.onStop() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        vm.syncExternal()
        RunController.onResume()
    }

    // Drawer memakai tombol back lebih dulu daripada navigasi.
    BackHandler {
        when {
            drawer.isOpen -> scope.launch { drawer.close() }
            findOpen -> findOpen = false
            vm.panel != null -> vm.panel = null
            else -> back()
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(c.bg)) {
        val wide = maxWidth >= 600.dp
        val veryWide = maxWidth >= 900.dp
        val screenHeight = maxHeight.value
        val drawerWidth = (maxWidth - 40.dp).coerceAtMost(340.dp)

        @Composable
        fun drawerContent(modifier: Modifier) {
            StudioDrawer(
                vm = vm,
                tool = drawerTool,
                onTool = { drawerTool = it },
                model = model,
                syncing = sync.active,
                onSync = { syncNow() },
                onOpenFile = { vm.open(it); scope.launch { drawer.close() } },
                onAddDependency = { pop = Pop.DEPS },
                modifier = modifier,
            )
        }

        ModalNavigationDrawer(
            drawerState = drawer,
            // Geser hanya untuk menutup, supaya tidak bentrok dengan gulir horizontal editor.
            gesturesEnabled = drawer.isOpen,
            drawerContent = {
                ModalDrawerSheet(Modifier.width(drawerWidth), drawerShape = RoundedCornerShape(0.dp), drawerContainerColor = c.panel) {
                    if (!wide) drawerContent(Modifier.fillMaxSize().imePadding())
                }
            },
        ) {
            Column(Modifier.fillMaxSize().background(c.panel).statusBarsPadding().imePadding().navigationBarsPadding()) {
                // ---------------------------------------------------------- bilah atas
                StudioTopBar(
                    title = vm.root.name,
                    subtitle = if (ime) null else selected?.first?.path ?: kind,
                    height = if (ime) Sd.topBarCompact else Sd.topBar,
                    leading = {
                        StudioIconButton(
                            Icons.Rounded.Menu, "Buka drawer proyek",
                            { if (wide) sideOpen = !sideOpen else scope.launch { drawer.open() } },
                        )
                    },
                    onTitle = { vm.indexProject(); pop = Pop.FILES },
                    actions = {
                        if (!ime && variantOptions.isNotEmpty()) {
                            VariantChip(variantName, variantOptions) { name ->
                                val module = selected?.first?.path.orEmpty()
                                VariantStore.setVariant(vm.root, module, name)
                            }
                        }
                        if (stoppable) StudioIconButton(Icons.Rounded.Stop, "Stop", { stop() }, tint = c.error)
                        else StudioIconButton(Icons.Rounded.PlayArrow, if (isApk) "Rakit ulang APK" else "Run", { run() }, tint = c.ok, enabled = !sync.active)
                        if (isGradle) {
                            if (sync.active) StudioIconButton(Icons.Rounded.Close, "Batalkan sync", { SyncManager.cancel(vm.root) }, tint = c.warn)
                            else StudioIconButton(Icons.Rounded.Sync, "Sync proyek", { syncNow() }, tint = if (sync.stale) c.warn else c.text)
                        }
                        Box {
                            StudioIconButton(Icons.Rounded.MoreVert, "Menu", { menu = true })
                            DropdownMenu(menu, { menu = false }) {
                                @Composable
                                fun item(label: String, action: () -> Unit) =
                                    DropdownMenuItem(text = { Text(label) }, onClick = { menu = false; action() })
                                item("Simpan semua") { vm.saveAllAsync { onMessage("Tersimpan") } }
                                item("Buka berkas cepat") { vm.indexProject(); pop = Pop.FILES }
                                item("Cari & ganti") { findOpen = true }
                                item("Perintah…") { pop = Pop.PALETTE }
                                if (!isApk && isGradle) {
                                    item("Build tanpa pasang") { buildVariant(); openPanel(Panel.OUTPUT) }
                                    item("Bersihkan build") { vm.build("clean") }
                                    item("Tugas Gradle…") { pop = Pop.TASK }
                                }
                                item("Terminal penuh") { openTerminal(null) }
                                item("Outline") { openPanel(Panel.OUTLINE) }
                                item("Ekspor proyek (ZIP)") { exporter.launch("${vm.root.name}.zip") }
                                item("Pengaturan Studio") { pop = Pop.SETTINGS }
                                item("Tutup proyek") { back() }
                            }
                        }
                    },
                )

                // ---------------------------------------------------------- progres & banner
                val task = tasks.lastOrNull { it.status == TaskStatus.RUNNING }
                val since = if (sync.status == SyncStatus.RUNNING) sync.startedAt else task?.startedAt ?: 0L
                val elapsed = if (since > 0) ((now - since) / 1000).coerceAtLeast(0).let { "%d:%02d".format(it / 60, it % 60) } else ""
                val p = sync.progress
                ProgressStrip(
                    visible = sync.active || busy != null,
                    stage = when {
                        sync.status == SyncStatus.QUEUED -> "Menunggu antrean"
                        sync.active -> "${p.stage.title} ${p.stage.ordinal + 1}/5"
                        else -> "Berjalan"
                    },
                    detail = if (sync.active) p.file.ifEmpty { p.detail }
                    else buildNodes.lastOrNull { it.status == "RUNNING" }?.path ?: busy.orEmpty(),
                    trailing = elapsed,
                    onClick = { openPanel(if (sync.active) Panel.LOGS else Panel.OUTPUT) },
                )
                val diagnosis = sync.diagnosis
                if (!ime && isGradle && !sync.active && !bannerHidden) {
                    if (sync.status == SyncStatus.FAILED && diagnosis != null) {
                        Banner(diagnosis.title, diagnosis.explanation, diagnosis.fix.label, c.error, { applyFix(diagnosis) }, { bannerHidden = true }) {
                            openPanel(Panel.LOGS)
                        }
                    } else if (sync.stale) {
                        Banner(
                            if (model == null) "Proyek belum di-sync" else "Berkas Gradle berubah",
                            "Sync agar varian, dependensi, dan tree diperbarui.", "Sync Now", c.warn,
                            { syncNow() }, { bannerHidden = true },
                        )
                    }
                }

                // ---------------------------------------------------------- isi
                val showPanel = vm.panel != null && !veryWide
                // Keyboard untuk editor: panel disembunyikan (tinggi 0, isinya tetap hidup).
                val panelHidden = ime && !panelFocused
                val panelFull = showPanel && !panelHidden && (panelMax || ime)

                Row(if (panelFull) Modifier.fillMaxWidth().height(0.dp) else Modifier.weight(1f).fillMaxWidth()) {
                    if (wide && sideOpen) {
                        drawerContent(Modifier.width(300.dp).fillMaxHeight())
                        VerticalLine(Modifier.fillMaxHeight())
                    }
                    Column(Modifier.weight(1f).fillMaxHeight().background(c.bg)) {
                        if (vm.tabs.isNotEmpty()) EditorTabs(vm)
                        if (findOpen && tab != null) FindBar(vm, tab, onClose = { findOpen = false })
                        if (tab == null) {
                            EmptyEditor(
                                vm,
                                onFiles = { vm.indexProject(); pop = Pop.FILES },
                                onTree = { openDrawer(DrawerTool.PROJECT) },
                                onCommands = { pop = Pop.PALETTE },
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                            )
                        } else {
                            EditorPane(
                                vm, tab, prefs,
                                problems = result?.problems.orEmpty(),
                                bookmarks = data.bookmarks[tab.path].orEmpty(),
                                onCursor = { l, col -> cursorLine = l; cursorColumn = col },
                                onShortcut = ::shortcut,
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                            )
                            SymbolBar(vm, tab, prefs.haptics)
                        }
                    }
                    if (veryWide && vm.panel != null) {
                        VerticalLine(Modifier.fillMaxHeight())
                        ToolWindow(vm.panel?.title.orEmpty(), Modifier.width(400.dp).fillMaxHeight(), onClose = { vm.panel = null }) {
                            PanelContent(vm, ai, app, result, onOpenChat, ::openTerminal)
                        }
                    }
                }

                // ---------------------------------------------------------- tool window bawah
                if (showPanel) {
                    val density = LocalDensity.current.density
                    val max = (screenHeight - 200f).coerceAtLeast(160f)
                    ToolWindow(
                        title = vm.panel?.title.orEmpty(),
                        modifier = (if (panelHidden) Modifier.height(0.dp)
                        else if (panelFull) Modifier.weight(1f)
                        else Modifier.height(panelHeight.coerceIn(140f, max).dp))
                            .fillMaxWidth()
                            .onFocusChanged { panelFocused = it.hasFocus },
                        headerModifier = Modifier.pointerInput(max) {
                            detectVerticalDragGestures { change, dy ->
                                change.consume()
                                panelHeight = (panelHeight - dy / density).coerceIn(140f, max)
                            }
                        },
                        onClose = { vm.panel = null; panelFocused = false },
                        actions = {
                            StudioIconButton(
                                if (panelMax) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.KeyboardArrowUp,
                                if (panelMax) "Perkecil panel" else "Buka penuh",
                                { panelMax = !panelMax }, size = 32.dp, tint = c.dim,
                            )
                        },
                    ) {
                        PanelContent(vm, ai, app, result, onOpenChat, ::openTerminal)
                    }
                }

                // ---------------------------------------------------------- status + tombol tool window
                if (!ime) {
                    StatusBar {
                        Text(
                            if (tab != null) "Ln ${cursorLine + 1}:${cursorColumn + 1}" else "",
                            Modifier.weight(1f).clickable(enabled = tab != null) { pop = Pop.GOTO }.padding(horizontal = Sd.s),
                            style = MaterialTheme.typography.labelMedium, color = c.dim, maxLines = 1,
                        )
                        val errors = result?.problems?.count { !it.warning } ?: 0
                        val problems = result?.problems?.size ?: 0

                        @Composable
                        fun tool(panel: Panel, icon: androidx.compose.ui.graphics.vector.ImageVector, badge: String? = null) {
                            StudioIconButton(
                                icon, panel.title, { vm.panel = if (vm.panel == panel) null else panel },
                                selected = vm.panel == panel, badge = badge, tint = c.dim,
                            )
                        }
                        tool(Panel.OUTPUT, Icons.Rounded.Build, if (result != null && !result.success) "!" else null)
                        tool(Panel.LOGS, Icons.Rounded.Description, if (sync.status == SyncStatus.FAILED) "!" else null)
                        tool(Panel.PROBLEMS, Icons.Rounded.ErrorOutline, (if (errors > 0) errors else problems).takeIf { it > 0 }?.toString())
                        tool(Panel.TERMINAL, Icons.Rounded.Terminal)
                        tool(Panel.GIT, Icons.Rounded.AccountTree)
                        tool(Panel.AI, Icons.Rounded.AutoAwesome)
                    }
                }
            }
        }
    }

    // -------------------------------------------------------------- dialog
    vm.conflict?.let { conflict ->
        var showDiff by remember(conflict) { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { vm.conflict = null },
            title = { Text("${conflict.tab.name} berubah di disk") },
            text = {
                Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                    Text(
                        if (conflict.diskText == null) "Berkas dihapus oleh proses lain (mis. agen AI)."
                        else "Berkas diubah oleh proses lain (mis. agen AI) dan Anda juga punya suntingan yang belum disimpan.",
                    )
                    if (showDiff) {
                        val diff = remember(conflict) {
                            val disk = conflict.diskText.orEmpty()
                            com.nexus.agent.studio.core.Diff.hunks(disk, conflict.tab.content.toString()).joinToString("\n@@\n") { h ->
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
        Pop.TASK -> {
            // Daftar task berasal dari hasil sync.
            val fromSync = model?.modules.orEmpty().flatMap { m ->
                m.tasks.map { t -> if (m.path == ":") ":$t" else "${m.path}:$t" }
            }
            Palette(
                "Tugas Gradle",
                listOf(PaletteItem("Ketik nama tugas…", vm.gradleTask) { pop = Pop.TASK_CUSTOM }) +
                    fromSync.map { name ->
                        PaletteItem(name) {
                            vm.gradleTask = name
                            vm.persist()
                            vm.build("task:$name")
                        }
                    },
            ) { if (pop == Pop.TASK) pop = null }
        }
        Pop.TASK_CUSTOM -> InputDialog("Tugas Gradle", "mis. assembleDebug, bundleRelease", vm.gradleTask, "Jalankan", onDismiss = { pop = null }) {
            vm.gradleTask = it
            vm.persist()
            vm.build("task:$it")
        }
        Pop.SETTINGS -> StudioSettingsSheet(onDismiss = { if (pop == Pop.SETTINGS) pop = null }) { pop = Pop.GUIDE }
        Pop.GUIDE -> GuideDialog { pop = null }
        Pop.DEPS -> DependencyDialog(vm) {
            pop = null
            scope.launch(Dispatchers.IO) { SyncManager.checkStale(vm.root) }
        }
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
                factory = { context -> previewWebView(context, vm.root, f) },
                onRelease = {
                    it.stopLoading()
                    it.destroy()
                },
            )
        }
    }
}

@Composable
private fun VariantChip(value: String, options: List<String>, onSelect: (String) -> Unit) {
    val c = Sx.colors
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.clip(RoundedCornerShape(Sd.radiusS)).border(Sd.line, c.line, RoundedCornerShape(Sd.radiusS))
                .clickable(onClickLabel = "Pilih Build Variant") { open = true }.heightIn(min = 30.dp).widthIn(max = 100.dp).padding(start = Sd.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(value, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelMedium, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Rounded.ArrowDropDown, null, Modifier.size(18.dp), tint = c.dim)
        }
        DropdownMenu(open, { open = false }) {
            options.forEach { o -> DropdownMenuItem(text = { Text(o) }, onClick = { open = false; onSelect(o) }) }
        }
    }
}

@Composable
private fun Banner(
    title: String,
    message: String,
    action: String,
    color: androidx.compose.ui.graphics.Color,
    onAction: () -> Unit,
    onDismiss: () -> Unit,
    onLog: (() -> Unit)? = null,
) {
    val c = Sx.colors
    Column(Modifier.fillMaxWidth().background(c.raised)) {
        Row(Modifier.padding(start = Sd.m, top = Sd.xs, bottom = Sd.xs), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(color))
            Column(Modifier.weight(1f).padding(horizontal = Sd.s)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = c.text)
                Text(message, style = MaterialTheme.typography.labelMedium, color = c.dim)
                Row(Modifier.padding(top = Sd.xs), horizontalArrangement = Arrangement.spacedBy(Sd.s)) {
                    StudioButton(action, onAction, primary = true)
                    if (onLog != null) StudioButton("Log", onLog)
                }
            }
            StudioIconButton(Icons.Rounded.Close, "Sembunyikan", onDismiss, size = 32.dp, tint = c.dim)
        }
        StudioDivider()
    }
}

@Composable
private fun EditorTabs(vm: StudioViewModel) {
    val c = Sx.colors
    var menuFor by remember { mutableStateOf<EditorTab?>(null) }
    Column(Modifier.fillMaxWidth().background(c.panel)) {
        Row(Modifier.fillMaxWidth().height(Sd.tab).horizontalScroll(rememberScrollState())) {
            vm.tabs.forEach { t ->
                val on = t.path == vm.activePath
                val visual = fileVisual(t.name)
                Box {
                    Row(
                        Modifier.height(Sd.tab).background(if (on) c.bg else c.panel)
                            .drawBehind {
                                if (on) {
                                    val h = 2.dp.toPx()
                                    drawRect(c.accent, Offset(0f, size.height - h), Size(size.width, h))
                                }
                            }
                            .combinedClickable(onClick = { vm.select(t) }, onLongClick = { menuFor = t }, onLongClickLabel = "Menu tab")
                            .padding(start = Sd.s),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(if (t.pinned) Icons.Rounded.PushPin else visual.icon, null, Modifier.size(14.dp), tint = visual.color)
                        Text(t.name, Modifier.padding(start = 5.dp), style = MaterialTheme.typography.labelLarge, color = if (on) c.text else c.dim, maxLines = 1)
                        // Penanda belum disimpan.
                        if (t.dirty) Box(Modifier.padding(start = 5.dp).size(7.dp).clip(CircleShape).background(c.accent))
                        Box(
                            Modifier.size(width = 30.dp, height = Sd.tab).clickable(onClickLabel = "Tutup tab") { vm.close(t) },
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Rounded.Close, "Tutup ${t.name}", Modifier.size(13.dp), tint = c.dim) }
                    }
                    if (menuFor == t) {
                        DropdownMenu(true, { menuFor = null }) {
                            DropdownMenuItem(text = { Text(if (t.pinned) "Lepas sematan" else "Sematkan") }, onClick = { menuFor = null; vm.togglePin(t) })
                            DropdownMenuItem(text = { Text("Tutup") }, onClick = { menuFor = null; vm.close(t) })
                            DropdownMenuItem(text = { Text("Tutup lainnya") }, onClick = { menuFor = null; vm.closeOthers(t) })
                            DropdownMenuItem(text = { Text("Tutup semua") }, onClick = { menuFor = null; vm.closeAll() })
                        }
                    }
                }
            }
        }
        StudioDivider()
    }
}

@Composable
private fun EmptyEditor(
    vm: StudioViewModel,
    onFiles: () -> Unit,
    onTree: () -> Unit,
    onCommands: () -> Unit,
    modifier: Modifier,
) {
    val c = Sx.colors
    val recent = remember(vm.recentFiles, vm.treeVersion) { vm.recentFiles.map(::File).filter { it.isFile }.take(8) }
    Column(modifier.verticalScroll(rememberScrollState()).padding(Sd.xl), verticalArrangement = Arrangement.spacedBy(Sd.s)) {
        if (vm.loading) {
            Text("Memuat…", color = c.dim)
            return@Column
        }
        Text("Tidak ada berkas terbuka", style = MaterialTheme.typography.titleMedium, color = c.text)
        listOf(
            Triple("Buka berkas cepat", "Ctrl+P", onFiles),
            Triple("Tampilkan tree proyek", "☰", onTree),
            Triple("Semua perintah", "Ctrl+Shift+P", onCommands),
        ).forEach { (label, key, action) ->
            Row(Modifier.fillMaxWidth().clickable(onClick = action).heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = c.accent)
                Text(key, style = MaterialTheme.typography.labelMedium, color = c.dim)
            }
        }
        if (recent.isNotEmpty()) {
            Text("BERKAS TERAKHIR", style = MaterialTheme.typography.labelMedium, color = c.dim)
            recent.forEach { f ->
                val visual = fileVisual(f.name)
                Row(Modifier.fillMaxWidth().clickable { vm.open(f) }.heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(visual.icon, null, Modifier.size(16.dp), tint = visual.color)
                    Text(f.name, Modifier.padding(horizontal = Sd.s), style = MaterialTheme.typography.bodySmall, color = c.text, maxLines = 1)
                    Text(vm.relative(f).substringBeforeLast('/', ""), style = MaterialTheme.typography.labelSmall, color = c.dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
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
        Panel.OUTPUT -> BuildPanel(vm, result) { r ->
            vm.panel = Panel.AI
            ai.send(app, vm, "Build proyek ini gagal. Baca errornya, perbaiki kode sumbernya, lalu jalankan build_project sampai sukses.\n```\n${r.tail.takeLast(4000)}\n```")
        }
        Panel.LOGS -> LogsPanel(vm)
        Panel.PROBLEMS -> ProblemsPanel(vm, result?.problems.orEmpty())
        Panel.TERMINAL -> TerminalPanel(vm, onTerminal)
        Panel.GIT -> GitPanel(vm)
        Panel.AI -> AiPanel(vm, ai, app, result, onOpenChat)
        Panel.OUTLINE -> OutlinePanel(vm)
        null -> Unit
    }
}
