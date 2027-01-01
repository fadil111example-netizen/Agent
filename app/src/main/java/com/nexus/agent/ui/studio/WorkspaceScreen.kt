package com.nexus.agent.ui.studio

import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.nexus.agent.linux.LinuxManager
import com.nexus.agent.studio.ApkLab
import com.nexus.agent.studio.BuildResult
import com.nexus.agent.studio.Builder
import com.nexus.agent.studio.Problem
import com.nexus.agent.studio.Studio
import com.nexus.agent.ui.NxTextField
import com.nexus.agent.ui.brandBrush
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private data class Node(val file: File, val depth: Int, val isDir: Boolean)

private data class Hit(val file: File, val line: Int, val text: String)

private fun flatten(dir: File, expanded: Set<String>, depth: Int, out: MutableList<Node>) {
    val kids = dir.listFiles().orEmpty().sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase() })
    for (k in kids) {
        if (out.size >= 4000 || k.name.endsWith(".nxtmp")) continue
        val isDir = k.isDirectory
        out += Node(k, depth, isDir)
        if (isDir && k.path in expanded) flatten(k, expanded, depth + 1, out)
    }
}

private val skipDirs = setOf("build", ".gradle", ".git", ".cxx", "node_modules", ".nexus-out")

private fun searchProject(root: File, query: String): List<Hit> {
    val hits = mutableListOf<Hit>()
    root.walkTopDown()
        .onEnter { it == root || it.name !in skipDirs }
        .filter { it.isFile && it.length() < 1_000_000 }
        .takeWhile { hits.size < 200 }
        .forEach { f ->
            runCatching {
                f.useLines { lines ->
                    lines.forEachIndexed { i, l ->
                        if (hits.size < 200 && l.contains(query, ignoreCase = true)) hits += Hit(f, i + 1, l.trim().take(160))
                    }
                }
            }
        }
    return hits
}

@Composable
fun WorkspaceScreen(
    rootPath: String,
    onBack: () -> Unit,
    onAskAi: (project: File, prompt: String) -> Unit,
    onMessage: (String) -> Unit,
) {
    val root = remember(rootPath) { File(rootPath) }
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()

    var tree by remember { mutableStateOf<List<Node>>(emptyList()) }
    var expanded by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var treeVersion by remember { mutableIntStateOf(0) }
    var showTree by rememberSaveable { mutableStateOf(true) }
    var showConsole by rememberSaveable { mutableStateOf(false) }
    var openPaths by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var activePath by rememberSaveable { mutableStateOf("") }
    val docs = remember { mutableMapOf<String, EditorDocument>() }
    var doc by remember { mutableStateOf<EditorDocument?>(null) }

    var menu by remember { mutableStateOf(false) }
    var nodeMenu by remember { mutableStateOf<Node?>(null) }
    var newIn by remember { mutableStateOf<Pair<File, Boolean>?>(null) }
    var renaming by remember { mutableStateOf<File?>(null) }
    var deleting by remember { mutableStateOf<File?>(null) }
    var findOpen by remember { mutableStateOf(false) }
    var findText by remember { mutableStateOf("") }
    var replaceText by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var gotoLine by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<File?>(null) }
    var javaView by remember { mutableStateOf<String?>(null) }
    var jdk by rememberSaveable { mutableIntStateOf(17) }
    var fontSize by rememberSaveable { mutableIntStateOf(13) }

    val busy by LinuxManager.busy.collectAsState()
    val last by Builder.last.collectAsState()
    val result: BuildResult? = last?.takeIf { it.project == root.absolutePath }
    val isApk = remember(treeVersion) { File(root, "apktool.yml").isFile }

    fun rel(f: File) = f.absolutePath.removePrefix(root.absolutePath).trimStart('/')

    fun saveAll(): Boolean {
        var ok = true
        docs.values.forEach { d -> d.save().onFailure { ok = false; onMessage("Gagal menyimpan ${d.file.name}: ${it.message}") } }
        return ok
    }

    fun open(file: File, line: Int? = null, narrow: Boolean = true) {
        scope.launch {
            val existing = docs[file.absolutePath]
            val loaded = existing?.let { Result.success(it) } ?: withContext(Dispatchers.IO) { EditorDocument.open(file) }
            loaded.onSuccess {
                it.refreshFromDisk()
                docs[file.absolutePath] = it
                if (file.absolutePath !in openPaths) openPaths = (openPaths + file.absolutePath).takeLast(12)
                activePath = file.absolutePath
                doc = it
                if (line != null) it.goToLine(line)
                if (narrow) showTree = false
            }.onFailure { onMessage(it.message ?: "Tidak bisa membuka berkas") }
        }
    }

    fun close(path: String) {
        docs[path]?.save()?.onFailure { onMessage("Gagal menyimpan: ${it.message}"); return }
        docs.remove(path)
        openPaths = openPaths - path
        if (activePath == path) {
            activePath = ""
            doc = null
            openPaths.lastOrNull()?.let { open(File(it)) } ?: run { showTree = true }
        }
    }

    fun build(action: String) {
        if (!saveAll()) return
        if (Builder.start(root, action, jdk)) showConsole = true else onMessage("Tugas lain sedang berjalan")
    }

    fun rebuildApk() {
        if (!saveAll()) return
        if (ApkLab.rebuild(root)) showConsole = true else onMessage("Tugas lain sedang berjalan")
    }

    LaunchedEffect(treeVersion, expanded, busy) {
        tree = withContext(Dispatchers.IO) { mutableListOf<Node>().also { flatten(root, expanded.toSet(), 0, it) } }
        // Berkas mungkin diubah agen atau build: segarkan yang tidak sedang disunting.
        docs.values.forEach { it.refreshFromDisk() }
    }
    LaunchedEffect(Unit) {
        if (activePath.isNotBlank()) open(File(activePath))
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { saveAll() }
    // Navigasi lain (mis. APK dibuka dari luar) tidak boleh membuang suntingan.
    DisposableEffect(Unit) { onDispose { docs.values.forEach { it.save() } } }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { treeVersion++ }
    BackHandler { if (saveAll()) onBack() }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) scope.launch {
            saveAll()
            withContext(Dispatchers.IO) { Studio.exportZip(root, uri) }
                .onSuccess { onMessage("$it berkas diekspor") }
                .onFailure { onMessage("Ekspor gagal: ${it.message}") }
        }
    }

    Column(Modifier.fillMaxSize().background(cs.background).statusBarsPadding().imePadding().navigationBarsPadding()) {
        // ---------------------------------------------------------- bilah atas
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { if (saveAll()) onBack() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Kembali") }
            IconButton(onClick = { showTree = !showTree }) { Icon(Icons.Rounded.AccountTree, "Pohon berkas", tint = if (showTree) cs.primary else cs.onSurfaceVariant) }
            Column(Modifier.weight(1f)) {
                Text(root.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(doc?.let { rel(it.file) } ?: "Pilih berkas", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = { if (saveAll()) onMessage("Tersimpan") }, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Rounded.Save, "Simpan", tint = if (doc?.dirty == true) cs.primary else cs.onSurfaceVariant)
            }
            IconButton(onClick = { showConsole = !showConsole }, modifier = Modifier.size(36.dp)) { Icon(Icons.Rounded.Terminal, "Konsol") }
            Box(
                Modifier.padding(start = 4.dp).size(38.dp).clip(RoundedCornerShape(13.dp)).background(brandBrush())
                    .clickable {
                        val page = File(root, "index.html")
                        when {
                            isApk -> rebuildApk()
                            // Proyek web tidak perlu Linux: langsung pratinjau.
                            Studio.detectKind(root) == "Web" -> { saveAll(); preview = page }
                            else -> build("run")
                        }
                    },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.PlayArrow, if (isApk) "Rakit ulang APK" else "Jalankan", tint = cs.onPrimary) }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "Menu") }
                DropdownMenu(menu, { menu = false }) {
                    @Composable
                    fun item(label: String, action: () -> Unit) = DropdownMenuItem(text = { Text(label) }, onClick = { menu = false; action() })
                    if (isApk) {
                        item("Rakit ulang + tanda tangan APK") { rebuildApk() }
                        val signed = ApkLab.signedOutput(root)
                        if (signed.isFile) item("Pasang APK hasil rakitan") { Builder.installApk(signed)?.let(onMessage) }
                    } else {
                        item("Build APK debug") { build("debug") }
                        item("Build APK release") { build("release") }
                        item("Bersihkan build") { build("clean") }
                        item("JDK $jdk (ketuk untuk ganti)") { jdk = if (jdk == 17) 21 else 17 }
                    }
                    HorizontalDivider()
                    item("Cari & ganti di berkas") { findOpen = !findOpen }
                    item("Cari di seluruh proyek") { searching = true }
                    item("Ke baris…") { gotoLine = true }
                    item("Perbesar huruf") { fontSize = (fontSize + 1).coerceAtMost(22) }
                    item("Perkecil huruf") { fontSize = (fontSize - 1).coerceAtLeast(9) }
                    val current = doc
                    if (current != null && current.file.name.endsWith(".smali")) {
                        item("Smali → Java") {
                            saveAll()
                            onMessage("Mengonversi ke Java…")
                            scope.launch {
                                withContext(Dispatchers.IO) { ApkLab.smaliToJava(current.file) }
                                    .onSuccess { javaView = it }
                                    .onFailure { onMessage(it.message ?: "Konversi gagal") }
                            }
                        }
                    }
                    if (current != null && (current.file.name.endsWith(".html") || current.file.name.endsWith(".svg"))) {
                        item("Pratinjau") { saveAll(); preview = current.file }
                    }
                    HorizontalDivider()
                    item("Tanya AI tentang proyek ini") {
                        saveAll()
                        val focus = doc?.let { " Fokus pada berkas ${rel(it.file)}." }.orEmpty()
                        onAskAi(root, "Pelajari struktur proyek ini lalu jelaskan secara ringkas dan sarankan perbaikan.$focus")
                    }
                    item("Ekspor proyek (ZIP)") { exporter.launch("${root.name}.zip") }
                }
            }
        }

        // ---------------------------------------------------------- tab berkas
        if (openPaths.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp)) {
                openPaths.forEach { p ->
                    val on = p == activePath
                    Row(
                        Modifier.padding(end = 4.dp).clip(RoundedCornerShape(10.dp))
                            .background(if (on) cs.primaryContainer else cs.surfaceContainer)
                            .clickable { open(File(p)) }.padding(start = 10.dp, top = 5.dp, bottom = 5.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text((if (docs[p]?.dirty == true) "● " else "") + File(p).name, style = MaterialTheme.typography.labelMedium, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
                        Icon(Icons.Rounded.Close, "Tutup", Modifier.padding(start = 4.dp).size(16.dp).clickable { close(p) })
                    }
                }
            }
        }

        // ---------------------------------------------------------- cari & ganti
        val current = doc
        if (findOpen && current != null) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    NxTextField(findText, { findText = it }, "Cari")
                    NxTextField(replaceText, { replaceText = it }, "Ganti dengan")
                }
                Column {
                    TextButton(onClick = { if (!current.find(findText)) onMessage("Tidak ditemukan") }) { Text("Berikutnya") }
                    TextButton(onClick = { onMessage("${current.replaceAll(findText, replaceText)} diganti") }) { Text("Ganti semua") }
                }
                IconButton(onClick = { findOpen = false }) { Icon(Icons.Rounded.Close, "Tutup") }
            }
        }

        // ---------------------------------------------------------- isi
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val wide = maxWidth > 600.dp
            Row(Modifier.fillMaxSize()) {
                if (showTree) {
                    LazyColumn((if (wide) Modifier.width(260.dp) else Modifier.fillMaxWidth()).fillMaxHeight().background(cs.surfaceContainerLow)) {
                        item {
                            Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("BERKAS", style = MaterialTheme.typography.labelMedium, color = cs.primary, modifier = Modifier.weight(1f))
                                TextButton(onClick = { newIn = root to false }) { Text("+ Berkas") }
                                TextButton(onClick = { newIn = root to true }) { Text("+ Folder") }
                                IconButton(onClick = { searching = true }) { Icon(Icons.Rounded.Search, "Cari") }
                            }
                        }
                        items(tree, key = { it.file.path }) { n ->
                            val opened = n.file.path in expanded
                            Box {
                                Row(
                                    Modifier.fillMaxWidth()
                                        .background(if (n.file.path == activePath) cs.primaryContainer else cs.surfaceContainerLow)
                                        .combinedClickable(
                                            onClick = {
                                                if (n.isDir) expanded = if (opened) expanded - n.file.path else expanded + n.file.path
                                                else open(n.file, narrow = !wide)
                                            },
                                            onLongClick = { nodeMenu = n },
                                        )
                                        .padding(start = (10 + n.depth * 14).dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        if (!n.isDir) Icons.AutoMirrored.Rounded.InsertDriveFile else if (opened) Icons.Rounded.FolderOpen else Icons.Rounded.Folder,
                                        null,
                                        Modifier.size(17.dp),
                                        tint = if (n.isDir) cs.primary else cs.onSurfaceVariant,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(n.file.name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                DropdownMenu(nodeMenu?.file == n.file, { nodeMenu = null }) {
                                    if (n.isDir) {
                                        DropdownMenuItem(text = { Text("Berkas baru") }, onClick = { nodeMenu = null; newIn = n.file to false })
                                        DropdownMenuItem(text = { Text("Folder baru") }, onClick = { nodeMenu = null; newIn = n.file to true })
                                    }
                                    DropdownMenuItem(text = { Text("Ganti nama") }, onClick = { nodeMenu = null; renaming = n.file })
                                    DropdownMenuItem(text = { Text("Hapus") }, onClick = { nodeMenu = null; deleting = n.file })
                                }
                            }
                        }
                    }
                }
                if (!showTree || wide) {
                    val d = doc
                    if (d == null) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            TextButton(onClick = { showTree = true }) { Text("Pilih berkas dari pohon proyek") }
                        }
                    } else {
                        Column(Modifier.fillMaxSize()) {
                            if (d.pageCount > 1) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    TextButton(onClick = { d.goToPage(d.page - 1) }, enabled = d.page > 0) { Text("‹ Sebelumnya") }
                                    Text("Halaman ${d.page + 1}/${d.pageCount}", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                                    TextButton(onClick = { d.goToPage(d.page + 1) }, enabled = d.page < d.pageCount - 1) { Text("Berikutnya ›") }
                                }
                            }
                            CodeEditor(d, fontSize, Modifier.fillMaxSize())
                        }
                    }
                }
            }
        }

        if (showConsole) {
            TaskConsole(
                logHeight = 150.dp,
                result = result,
                onProblem = { p: Problem ->
                    val f = File(p.file)
                    // Hanya berkas di dalam proyek yang dibuka dari daftar error.
                    if (f.isFile && f.absolutePath.startsWith(root.absolutePath)) { showConsole = false; open(f, p.line) }
                    else onMessage("Berkas di luar proyek: ${f.name}")
                },
                onFix = { r ->
                    saveAll()
                    onAskAi(
                        root,
                        "Build proyek ini gagal. Baca errornya, perbaiki kode sumbernya, lalu jalankan build_project sampai sukses.\n\n```\n${r.tail.takeLast(4000)}\n```",
                    )
                },
                onMessage = onMessage,
                onClose = { showConsole = false },
            )
        }
    }

    // -------------------------------------------------------------- dialog
    newIn?.let { (dir, folder) ->
        InputDialog(if (folder) "Folder baru" else "Berkas baru", "Nama (boleh dengan subfolder)", onDismiss = { newIn = null }) { name ->
            val f = File(dir, name)
            runCatching {
                require(f.canonicalPath.startsWith(root.canonicalPath + File.separator)) { "Di luar proyek" }
                require(!f.exists()) { "Sudah ada" }
                if (folder) check(f.mkdirs()) { "Gagal membuat folder" } else { f.parentFile?.mkdirs(); check(f.createNewFile()) { "Gagal membuat berkas" } }
            }.onSuccess {
                expanded = (expanded + dir.path).distinct()
                treeVersion++
                if (!folder) open(f)
            }.onFailure { onMessage(it.message ?: "Gagal") }
        }
    }
    renaming?.let { f ->
        InputDialog("Ganti nama", "Nama baru", f.name, onDismiss = { renaming = null }) { name ->
            val target = File(f.parentFile, name)
            if (name.contains('/') || name == ".." || target.exists()) {
                onMessage("Nama tidak valid atau sudah dipakai")
            } else {
                saveAll()
                val affected = openPaths.filter { it == f.path || it.startsWith(f.path + "/") }
                if (f.renameTo(target)) {
                    affected.forEach { docs.remove(it) }
                    openPaths = openPaths - affected.toSet()
                    if (activePath in affected) { activePath = ""; doc = null }
                    treeVersion++
                } else onMessage("Gagal mengganti nama")
            }
        }
    }
    deleting?.let { f ->
        ConfirmDialog("Hapus ${f.name}?", "Tindakan ini tidak bisa dibatalkan.", onDismiss = { deleting = null }) {
            val affected = openPaths.filter { it == f.path || it.startsWith(f.path + "/") }
            affected.forEach { docs.remove(it) }
            openPaths = openPaths - affected.toSet()
            if (activePath in affected) { activePath = ""; doc = null }
            if (!f.deleteRecursively()) onMessage("Sebagian tidak bisa dihapus")
            treeVersion++
        }
    }
    if (gotoLine) {
        InputDialog("Ke baris", "Nomor baris", onDismiss = { gotoLine = false }) { s -> s.toIntOrNull()?.let { doc?.goToLine(it) } }
    }
    if (searching) {
        var query by remember { mutableStateOf("") }
        var hits by remember { mutableStateOf<List<Hit>>(emptyList()) }
        var working by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { searching = false },
            title = { Text("Cari di proyek") },
            text = {
                Column {
                    NxTextField(query, { query = it }, "Teks yang dicari")
                    if (working) Text("Mencari…", style = MaterialTheme.typography.bodySmall)
                    LazyColumn(Modifier.heightIn(max = 340.dp)) {
                        items(hits) { h ->
                            Column(Modifier.fillMaxWidth().clickable { searching = false; open(h.file, h.line) }.padding(vertical = 6.dp)) {
                                Text("${rel(h.file)}:${h.line}", style = MaterialTheme.typography.labelMedium, color = cs.primary)
                                Text(h.text, fontFamily = FontFamily.Monospace, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = query.length >= 2 && !working,
                    onClick = {
                        saveAll()
                        working = true
                        scope.launch {
                            hits = withContext(Dispatchers.IO) { searchProject(root, query) }
                            working = false
                            if (hits.isEmpty()) onMessage("Tidak ada hasil")
                        }
                    },
                ) { Text("Cari") }
            },
            dismissButton = { TextButton(onClick = { searching = false }) { Text("Tutup") } },
        )
    }
    javaView?.let { code ->
        FullDialog("Smali → Java", onClose = { javaView = null }) {
            val colors = if (com.nexus.agent.ui.isDarkScheme()) DarkCode else LightCode
            val lines = remember(code) { code.split('\n') }
            LazyColumn(Modifier.fillMaxSize().horizontalScroll(rememberScrollState()).padding(10.dp)) {
                items(lines.size) { i -> Text(highlight(lines[i], Lang.JAVA, colors), fontFamily = FontFamily.Monospace, fontSize = 12.sp, softWrap = false) }
            }
        }
    }
    preview?.let { f ->
        FullDialog(f.name, onClose = { preview = null }) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { c ->
                    WebView(c).apply {
                        settings.javaScriptEnabled = true
                        settings.allowFileAccess = true
                        settings.domStorageEnabled = true
                        loadUrl(android.net.Uri.fromFile(f).toString())
                    }
                },
                onRelease = { it.destroy() },
            )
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
