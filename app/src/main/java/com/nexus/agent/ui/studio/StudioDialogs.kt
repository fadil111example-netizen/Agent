package com.nexus.agent.ui.studio

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.nexus.agent.studio.Maven
import com.nexus.agent.studio.StudioStore
import com.nexus.agent.studio.TokenVault
import com.nexus.agent.studio.core.Coordinate
import com.nexus.agent.studio.core.Deps
import com.nexus.agent.studio.core.Fuzzy
import com.nexus.agent.studio.core.Paths
import com.nexus.agent.ui.NxSheet
import com.nexus.agent.ui.NxTextField
import com.nexus.agent.ui.studio.editor.EditorThemes
import com.nexus.agent.ui.studio.editor.replaceAllText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class PaletteItem(val title: String, val subtitle: String = "", val action: () -> Unit)

/** Command palette / buka berkas cepat / lompat ke simbol, semuanya pencarian fuzzy. */
@Composable
fun Palette(title: String, items: List<PaletteItem>, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val shown = remember(query, items) { Fuzzy.rank(query, items, 80) { it.title } }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(150)
        runCatching { focus.requestFocus() }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                NxTextField(query, { query = it }, "Ketik untuk mencari")
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(shown) { item ->
                        Column(Modifier.fillMaxWidth().clickable { onDismiss(); item.action() }.heightIn(min = 48.dp).padding(vertical = 8.dp)) {
                            Text(item.title, style = MaterialTheme.typography.bodyMedium)
                            if (item.subtitle.isNotEmpty()) {
                                Text(item.subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Tutup") } },
    )
}

@Composable
private fun <T> Choices(label: String, options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    Text(label, style = MaterialTheme.typography.labelLarge)
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        options.forEach { (value, title) -> FilterChip(value == selected, { onSelect(value) }, { Text(title) }, Modifier.padding(end = 6.dp)) }
    }
}

@Composable
private fun Toggle(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!value) }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Checkbox(value, onChange)
    }
}

@Composable
fun StudioSettingsSheet(onDismiss: () -> Unit, onGuide: () -> Unit) {
    val data by StudioStore.state.collectAsState()
    val p = data.prefs
    var token by remember { mutableStateOf("") }
    var hasToken by remember { mutableStateOf(TokenVault.has()) }
    NxSheet(onDismiss = onDismiss, title = "Pengaturan Studio", subtitle = "Editor, Git, dan AI", icon = Icons.Rounded.Settings) {
        Choices("Tema editor", listOf("auto" to "Ikut sistem") + EditorThemes.all.map { it.id to it.title }, p.theme) { v -> StudioStore.prefs { it.copy(theme = v) } }
        Choices("Font", listOf("mono" to "Monospace", "serif" to "Serif mono", "medium" to "Sans medium"), p.font) { v -> StudioStore.prefs { it.copy(font = v) } }
        Choices("Ukuran huruf", listOf(10, 12, 13, 14, 16, 18, 22).map { it to "$it" }, p.fontSize) { v -> StudioStore.prefs { it.copy(fontSize = v) } }
        Choices("Lebar tab", listOf(2, 4, 8).map { it to "$it" }, p.tabSize) { v -> StudioStore.prefs { it.copy(tabSize = v) } }
        Toggle("Bungkus baris (word wrap)", p.wordWrap) { v -> StudioStore.prefs { it.copy(wordWrap = v) } }
        Toggle("Nomor baris", p.lineNumbers) { v -> StudioStore.prefs { it.copy(lineNumbers = v) } }
        Toggle("Simpan otomatis saat keluar aplikasi", p.autoSave) { v -> StudioStore.prefs { it.copy(autoSave = v) } }
        Toggle("Sync proyek otomatis saat dibuka", p.autoSync) { v -> StudioStore.prefs { it.copy(autoSync = v) } }
        Toggle("Getar ringan", p.haptics) { v -> StudioStore.prefs { it.copy(haptics = v) } }
        Choices("Batas percobaan mode otomatis AI", listOf(1, 2, 3, 5).map { it to "$it" }, p.autoFixAttempts) { v -> StudioStore.prefs { it.copy(autoFixAttempts = v) } }
        NxTextField(p.gitName, { v -> StudioStore.prefs { it.copy(gitName = v) } }, "Nama penulis Git")
        NxTextField(p.gitEmail, { v -> StudioStore.prefs { it.copy(gitEmail = v) } }, "Email penulis Git")
        androidx.compose.material3.OutlinedTextField(
            value = token,
            onValueChange = { token = it },
            label = { Text(if (hasToken) "Token GitHub tersimpan (isi untuk mengganti)" else "Token GitHub") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )
        Row {
            TextButton(enabled = token.isNotBlank(), onClick = {
                runCatching { TokenVault.set(token) }
                token = ""
                hasToken = TokenVault.has()
            }) { Text("Simpan token (terenkripsi)") }
            TextButton(enabled = hasToken, onClick = { TokenVault.clear(); hasToken = false }) { Text("Hapus token") }
        }
        TextButton(onClick = { onDismiss(); onGuide() }) { Text("Lihat panduan singkat") }
    }
}

@Composable
fun GuideDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Panduan singkat Studio") },
        text = {
            Text(
                "• Ikon pohon (kiri atas): buka daftar berkas. Tekan lama berkas untuk menu.\n" +
                    "• Tekan lama tab untuk sematkan atau tutup lainnya.\n" +
                    "• ▶ menjalankan proyek; hasil & error ada di panel bawah.\n" +
                    "• Bilah status membuka panel: Output, Problems, Terminal, Cari, Git, AI, Outline.\n" +
                    "• Menu ⋮ → Perintah… untuk semua fitur.\n" +
                    "• Keyboard fisik: Ctrl+S, Z, Y, F, P, /, D, Ctrl+Shift+F, Ctrl+Shift+P.\n" +
                    "• Program yang meminta input dijalankan di terminal interaktif.",
            )
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Mengerti") } },
    )
}

private data class Declared(val coordinate: Coordinate, val latest: String)

/** Cari pustaka di Maven, tambahkan ke Gradle / version catalog, dan cek pembaruan. */
@Composable
fun DependencyDialog(vm: StudioViewModel, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Coordinate>>(emptyList()) }
    var updates by remember { mutableStateOf<List<Declared>>(emptyList()) }
    var status by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    var configuration by remember { mutableStateOf("implementation") }
    var useCatalog by remember { mutableStateOf(File(vm.root, "gradle/libs.versions.toml").isFile) }
    var builds by remember { mutableStateOf(emptyList<File>()) }
    var target by remember { mutableStateOf<File?>(null) }
    LaunchedEffect(Unit) {
        builds = withContext(Dispatchers.IO) {
            vm.root.walkTopDown().maxDepth(3).onEnter { it == vm.root || (it.name != "build" && !it.name.startsWith(".")) }
                .filter { it.name == "build.gradle.kts" || it.name == "build.gradle" }
                .sortedBy { if (it.parentFile?.name == "app") 0 else 1 }.toList()
        }
        target = builds.firstOrNull()
    }

    /** Ubah berkas lewat buffer bila terbuka, supaya bisa diurungkan. */
    suspend fun rewrite(file: File, transform: (String) -> String) {
        check(vm.saveAll()) { "Selesaikan konflik penyimpanan dulu" }
        val tab = vm.tabs.firstOrNull { it.path == file.absolutePath }
        if (tab != null) {
            tab.content.replaceAllText(transform(tab.content.toString()))
            check(vm.save(tab)) { "Gagal menyimpan ${file.name}" }
        } else withContext(Dispatchers.IO) {
            val old = file.readText()
            val new = transform(old)
            com.nexus.agent.studio.FileOps.remember(file)
            Paths.atomicWrite(file, new.toByteArray())
        }
    }

    fun add(c: Coordinate) {
        val file = target ?: return
        scope.launch {
            runCatching {
                var statement = c.toString()
                if (useCatalog) {
                    val catalog = File(vm.root, "gradle/libs.versions.toml")
                    var accessor = ""
                    rewrite(catalog) { text -> Deps.addToCatalog(text, c).also { accessor = it.second }.first }
                    rewrite(file) { Deps.insertLine(it, "$configuration($accessor)") }
                    statement = accessor
                } else rewrite(file) { Deps.add(it, c, configuration, file.name.endsWith(".kts")) }
                statement
            }.onSuccess { status = "Ditambahkan: $it" }.onFailure { status = it.message ?: "Gagal" }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Dependensi") },
        text = {
            LazyColumn(Modifier.heightIn(max = 460.dp)) {
                item {
                    if (builds.isEmpty()) Text("Proyek ini tidak punya berkas build.gradle.")
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        builds.forEach { f -> FilterChip(f == target, { target = f }, { Text(vm.relative(f)) }, Modifier.padding(end = 6.dp)) }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        listOf("implementation", "api", "testImplementation", "ksp").forEach { c ->
                            FilterChip(configuration == c, { configuration = c }, { Text(c) }, Modifier.padding(end = 6.dp))
                        }
                    }
                    if (File(vm.root, "gradle/libs.versions.toml").isFile) Toggle("Pakai version catalog", useCatalog) { useCatalog = it }
                    NxTextField(query, { query = it }, "Nama pustaka atau grup:artefak")
                    Row {
                        TextButton(enabled = query.length > 2 && !working, onClick = {
                            scope.launch {
                                working = true
                                withContext(Dispatchers.IO) { runCatching { Maven.search(query.trim()) } }
                                    .onSuccess { results = it; status = if (it.isEmpty()) "Tidak ditemukan (untuk androidx pakai grup:artefak)" else "" }
                                    .onFailure { status = it.message ?: "Pencarian gagal" }
                                working = false
                            }
                        }) { Text("Cari") }
                        TextButton(enabled = target != null && !working, onClick = {
                            val file = target ?: return@TextButton
                            scope.launch {
                                working = true
                                val found = withContext(Dispatchers.IO) {
                                    Deps.declared(file.readText()).take(40).mapNotNull { c ->
                                        val latest = runCatching { Maven.latest(c.group, c.artifact) }.getOrNull()
                                        latest?.takeIf { Deps.compareVersions(it, c.version) > 0 }?.let { Declared(c, it) }
                                    }
                                }
                                updates = found
                                status = if (found.isEmpty()) "Tidak ada pembaruan untuk deklarasi langsung di berkas ini" else "${found.size} pembaruan"
                                working = false
                            }
                        }) { Text("Cek pembaruan") }
                    }
                    if (working) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (status.isNotEmpty()) Text(status, style = MaterialTheme.typography.labelMedium)
                }
                items(updates) { u ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${u.coordinate.artifact} ${u.coordinate.version} → ${u.latest}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = {
                            val file = target ?: return@TextButton
                            scope.launch {
                                runCatching { rewrite(file) { it.replace(u.coordinate.toString(), u.coordinate.copy(version = u.latest).toString()) } }
                                    .onSuccess { updates = updates - u }
                                    .onFailure { status = it.message ?: "Gagal" }
                            }
                        }) { Text("Perbarui") }
                    }
                }
                items(results) { c ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(c.toString(), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        TextButton(enabled = target != null, onClick = { add(c) }) { Text("Tambah") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Tutup") } },
    )
}
