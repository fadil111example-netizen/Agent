package com.nexus.agent.ui.studio

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexus.agent.studio.FileOps
import com.nexus.agent.studio.Snapshot
import com.nexus.agent.studio.StudioStore
import com.nexus.agent.studio.TrashItem
import com.nexus.agent.studio.core.Diff
import com.nexus.agent.ui.copyToClipboard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

fun fileIcon(name: String): Pair<ImageVector, Color> = when (name.substringAfterLast('.', "").lowercase()) {
    "kt", "kts" -> Icons.Rounded.Code to Color(0xFFA78BFA)
    "java" -> Icons.Rounded.Code to Color(0xFFF59E0B)
    "xml", "html", "htm", "svg" -> Icons.Rounded.Code to Color(0xFF34D399)
    "gradle", "toml", "properties" -> Icons.Rounded.Build to Color(0xFF22D3EE)
    "json", "yml", "yaml" -> Icons.Rounded.DataObject to Color(0xFFFACC15)
    "md", "txt" -> Icons.Rounded.Description to Color(0xFF94A3B8)
    "png", "jpg", "jpeg", "webp", "gif" -> Icons.Rounded.Image to Color(0xFFF472B6)
    "apk" -> Icons.Rounded.Android to Color(0xFF22C55E)
    "zip", "jar", "aar", "gz" -> Icons.Rounded.Archive to Color(0xFFFB923C)
    "sh" -> Icons.Rounded.Terminal to Color(0xFF4ADE80)
    "py", "js", "ts", "c", "cpp", "h", "css", "smali" -> Icons.Rounded.Code to Color(0xFF60A5FA)
    else -> Icons.AutoMirrored.Rounded.InsertDriveFile to Color(0xFF94A3B8)
}

private val imageTypes = setOf("png", "jpg", "jpeg", "webp", "gif")

private data class Clip(val files: List<File>, val move: Boolean)

@Composable
fun FileTree(vm: StudioViewModel, onOpenFile: (File) -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val data by StudioStore.state.collectAsState()
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var clip by remember { mutableStateOf<Clip?>(null) }
    var menuFor by remember { mutableStateOf<String?>(null) }
    var headerMenu by remember { mutableStateOf(false) }
    var newIn by remember { mutableStateOf<Pair<File, Boolean>?>(null) }
    var renaming by remember { mutableStateOf<File?>(null) }
    var deleting by remember { mutableStateOf<List<File>?>(null) }
    var info by remember { mutableStateOf<File?>(null) }
    var image by remember { mutableStateOf<File?>(null) }
    var history by remember { mutableStateOf<File?>(null) }
    var trash by remember { mutableStateOf(false) }
    var importInto by remember { mutableStateOf<File?>(null) }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val dest = importInto ?: vm.root
        if (uris.isNotEmpty()) scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { FileOps.import(uris, dest) } }
            r.onSuccess { vm.say("$it berkas diimpor") }.onFailure { vm.say("Impor gagal: ${it.message}") }
            vm.expandTo(File(dest, "x"))
        }
    }

    BackHandler(enabled = selected.isNotEmpty()) { selected = emptySet() }

    fun files() = selected.map(::File)

    Column(modifier.background(cs.surfaceContainerLow)) {
        if (selected.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().background(cs.primaryContainer).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { selected = emptySet() }) { Icon(Icons.Rounded.Close, "Batal pilih") }
                Text("${selected.size} dipilih", style = MaterialTheme.typography.labelLarge)
                TextButton(onClick = { clip = Clip(files(), false); selected = emptySet() }) { Text("Salin") }
                TextButton(onClick = { clip = Clip(files(), true); selected = emptySet() }) { Text("Potong") }
                TextButton(onClick = { deleting = files() }) { Text("Hapus") }
            }
        } else {
            Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("BERKAS", style = MaterialTheme.typography.labelMedium, color = cs.primary, modifier = Modifier.weight(1f))
                IconButton(onClick = { newIn = vm.root to false }) { Icon(Icons.Rounded.NoteAdd, "Berkas baru") }
                IconButton(onClick = { newIn = vm.root to true }) { Icon(Icons.Rounded.Folder, "Folder baru") }
                IconButton(onClick = { importInto = vm.root; importer.launch(arrayOf("*/*")) }) { Icon(Icons.Rounded.FileDownload, "Impor berkas") }
                Box {
                    IconButton(onClick = { headerMenu = true }) { Icon(Icons.Rounded.MoreVert, "Menu berkas") }
                    DropdownMenu(headerMenu, { headerMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("Tampilkan berkas tersembunyi") },
                            trailingIcon = { if (data.prefs.showHidden) Icon(Icons.Rounded.Check, null) },
                            onClick = { headerMenu = false; StudioStore.prefs { it.copy(showHidden = !it.showHidden) }; vm.refreshTree() },
                        )
                        DropdownMenuItem(text = { Text("Tempat sampah") }, leadingIcon = { Icon(Icons.Rounded.Delete, null) }, onClick = { headerMenu = false; trash = true })
                        DropdownMenuItem(text = { Text("Segarkan") }, onClick = { headerMenu = false; vm.refreshTree(); vm.indexProject() })
                    }
                }
            }
        }
        clip?.let { c ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${c.files.size} item siap ${if (c.move) "dipindah" else "disalin"}", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall)
                TextButton(onClick = { vm.paste(c.files, vm.root, c.move); clip = null }) { Text("Tempel di akar") }
                IconButton(onClick = { clip = null }) { Icon(Icons.Rounded.Close, "Batalkan tempel") }
            }
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(vm.tree, key = { it.file.path }) { n ->
                val path = n.file.path
                val opened = path in vm.expanded
                val picked = path in selected
                val (icon, tint) = if (n.isDir) (if (opened) Icons.Rounded.FolderOpen else Icons.Rounded.Folder) to cs.primary else fileIcon(n.file.name)
                Row(
                    Modifier.fillMaxWidth()
                        .background(if (picked) cs.secondaryContainer else if (path == vm.activePath) cs.primaryContainer else Color.Transparent)
                        .combinedClickable(
                            onClickLabel = if (n.isDir) "Buka folder" else "Buka berkas",
                            onLongClickLabel = "Menu",
                            onClick = {
                                when {
                                    selected.isNotEmpty() -> selected = if (picked) selected - path else selected + path
                                    n.isDir -> vm.toggleFolder(path)
                                    n.file.extension.lowercase() in imageTypes -> image = n.file
                                    else -> onOpenFile(n.file)
                                }
                            },
                            onLongClick = { menuFor = path },
                        )
                        .heightIn(min = 48.dp)
                        .padding(start = (10 + n.depth * 14).dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (selected.isNotEmpty()) Checkbox(picked, { selected = if (picked) selected - path else selected + path })
                    Icon(icon, null, Modifier.size(18.dp), tint = tint)
                    Spacer(Modifier.width(8.dp))
                    Text(n.file.name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (menuFor == path) {
                        DropdownMenu(true, { menuFor = null }) {
                            @Composable
                            fun item(label: String, action: () -> Unit) =
                                DropdownMenuItem(text = { Text(label) }, onClick = { menuFor = null; action() })
                            if (n.isDir) {
                                item("Berkas baru") { newIn = n.file to false }
                                item("Folder baru") { newIn = n.file to true }
                                item("Impor ke sini") { importInto = n.file; importer.launch(arrayOf("*/*")) }
                                clip?.let { c -> item("Tempel di sini") { vm.paste(c.files, n.file, c.move); clip = null } }
                            } else {
                                item("Buka sebagai teks") { onOpenFile(n.file) }
                                item("Bagikan") { runCatching { FileOps.share(n.file) }.onFailure { vm.say(it.message ?: "Gagal") } }
                                item("Riwayat lokal") { history = n.file }
                            }
                            item("Pilih beberapa") { selected = setOf(path) }
                            item("Salin") { clip = Clip(listOf(n.file), false) }
                            item("Potong") { clip = Clip(listOf(n.file), true) }
                            item("Duplikat") { vm.duplicate(n.file) }
                            item("Ganti nama") { renaming = n.file }
                            item("Salin path") { copyToClipboard(com.nexus.agent.Graph.app, vm.relative(n.file)); vm.say("Path disalin") }
                            item("Info") { info = n.file }
                            item("Hapus") { deleting = listOf(n.file) }
                        }
                    }
                }
            }
        }
    }

    newIn?.let { (dir, folder) ->
        InputDialog(if (folder) "Folder baru" else "Berkas baru", "Nama (boleh dengan subfolder)", onDismiss = { newIn = null }) { vm.create(dir, it, folder) }
    }
    renaming?.let { f -> InputDialog("Ganti nama", "Nama baru", f.name, onDismiss = { renaming = null }) { vm.rename(f, it) } }
    deleting?.let { list ->
        ConfirmDialog(
            "Hapus ${if (list.size == 1) list[0].name else "${list.size} item"}?",
            "Dipindahkan ke tempat sampah proyek dan bisa dipulihkan.",
            onDismiss = { deleting = null },
        ) {
            vm.delete(list)
            selected = emptySet()
        }
    }
    info?.let { f ->
        val size by produceState("Menghitung…", f) {
            value = withContext(Dispatchers.IO) {
                val (bytes, count) = FileOps.size(f)
                FileOps.humanSize(bytes) + if (f.isDirectory) " · $count berkas" else ""
            }
        }
        AlertDialog(
            onDismissRequest = { info = null },
            title = { Text(f.name) },
            text = {
                Text(
                    "Lokasi: ${f.absolutePath}\nUkuran: $size\nDiubah: " +
                        DateFormat.getDateTimeInstance().format(Date(f.lastModified())),
                )
            },
            confirmButton = { TextButton(onClick = { info = null }) { Text("Tutup") } },
        )
    }
    image?.let { f ->
        val bitmap by produceState<android.graphics.Bitmap?>(null, f) {
            value = withContext(Dispatchers.IO) {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(f.path, bounds)
                var sample = 1
                while (bounds.outWidth / sample > 1600 || bounds.outHeight / sample > 1600) sample *= 2
                BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample })
            }
        }
        AlertDialog(
            onDismissRequest = { image = null },
            title = { Text(f.name) },
            text = {
                val b = bitmap
                if (b == null) Text("Memuat pratinjau…")
                else Image(b.asImageBitmap(), f.name, Modifier.fillMaxWidth().heightIn(max = 420.dp), contentScale = ContentScale.Fit)
            },
            confirmButton = { TextButton(onClick = { image = null }) { Text("Tutup") } },
        )
    }
    history?.let { f ->
        val list by produceState(emptyList<Snapshot>(), f) { value = withContext(Dispatchers.IO) { FileOps.history(f) } }
        var view by remember { mutableStateOf<Snapshot?>(null) }
        AlertDialog(
            onDismissRequest = { history = null },
            title = { Text("Riwayat ${f.name}") },
            text = {
                val shown = view
                if (shown == null) {
                    LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        if (list.isEmpty()) item { Text("Belum ada versi lama. Versi dicatat setiap kali berkas disimpan.") }
                        items(list) { s ->
                            Text(
                                DateFormat.getDateTimeInstance().format(Date(s.time)) + " · " + FileOps.humanSize(s.size),
                                Modifier.fillMaxWidth().clickable { view = s }.padding(vertical = 14.dp),
                            )
                        }
                    }
                } else {
                    val diff by produceState("Membandingkan…", shown) {
                        value = withContext(Dispatchers.IO) {
                            val old = shown.file.readText().replace("\r\n", "\n")
                            val now = if (f.isFile) f.readText().replace("\r\n", "\n") else ""
                            Diff.hunks(old, now).joinToString("\n⋯\n") { h ->
                                Diff.view(old, h).joinToString("\n") { "${it.kind} ${it.text}" }
                            }.ifEmpty { "Sama dengan versi sekarang." }.take(20_000)
                        }
                    }
                    Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) { DiffText(diff) }
                }
            },
            confirmButton = {
                view?.let { s ->
                    TextButton(onClick = {
                        history = null
                        scope.launch {
                            onOpenFile(f)
                            kotlinx.coroutines.delay(300)
                            vm.tabs.firstOrNull { it.path == f.absolutePath }?.let { vm.restoreSnapshot(it, s.file) }
                        }
                    }) { Text("Pulihkan versi ini") }
                }
            },
            dismissButton = { TextButton(onClick = { if (view != null) view = null else history = null }) { Text(if (view != null) "Kembali" else "Tutup") } },
        )
    }
    if (trash) {
        var version by remember { mutableStateOf(0) }
        val items by produceState(emptyList<TrashItem>(), version) { value = withContext(Dispatchers.IO) { FileOps.trashItems(vm.root) } }
        AlertDialog(
            onDismissRequest = { trash = false },
            title = { Text("Tempat sampah") },
            text = {
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    if (items.isEmpty()) item { Text("Kosong.") }
                    items(items, key = { it.dir.path }) { t ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(t.original, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                            TextButton(onClick = {
                                scope.launch {
                                    withContext(Dispatchers.IO) { runCatching { FileOps.restore(vm.root, t) } }
                                        .onSuccess { vm.say("Dipulihkan"); vm.expandTo(it) }
                                        .onFailure { vm.say(it.message ?: "Gagal") }
                                    version++
                                }
                            }) { Text("Pulihkan") }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = items.isNotEmpty(), onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) { FileOps.emptyTrash(vm.root) }
                        version++
                    }
                }) { Text("Kosongkan permanen") }
            },
            dismissButton = { TextButton(onClick = { trash = false }) { Text("Tutup") } },
        )
    }
}

/** Diff berwarna: + hijau, - merah, @@ biru. */
@Composable
fun DiffText(diff: String, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        diff.lineSequence().take(800).forEach { line ->
            val color = when {
                line.startsWith("+") -> Color(0xFF22C55E)
                line.startsWith("-") -> Color(0xFFEF4444)
                line.startsWith("@@") -> cs.primary
                else -> cs.onSurfaceVariant
            }
            Text(
                line.ifEmpty { " " },
                color = color,
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                style = MaterialTheme.typography.labelSmall,
                softWrap = false,
            )
        }
    }
}
