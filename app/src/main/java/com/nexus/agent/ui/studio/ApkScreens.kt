package com.nexus.agent.ui.studio

import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nexus.agent.linux.LinuxManager
import com.nexus.agent.studio.ApkInfo
import com.nexus.agent.studio.ApkLab
import com.nexus.agent.studio.Builder
import com.nexus.agent.studio.Toolchain
import com.nexus.agent.ui.EmptyState
import com.nexus.agent.ui.IconBadge
import com.nexus.agent.ui.NxCard
import com.nexus.agent.ui.NxTextField
import com.nexus.agent.ui.ScreenHeader
import com.nexus.agent.ui.SectionTitle
import com.nexus.agent.ui.SegmentedChoice
import com.nexus.agent.ui.isDarkScheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Daftar APK yang sudah dibuka + tombol pilih berkas. */
@Composable
fun ApkListScreen(pad: PaddingValues, state: LazyListState, onOpen: (File) -> Unit, onMessage: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    var importing by remember { mutableStateOf(false) }
    val files by produceState(emptyList<File>(), version) { value = withContext(Dispatchers.IO) { ApkLab.imported() } }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            importing = true
            withContext(Dispatchers.IO) { ApkLab.importApk(uri) }
                .onSuccess { version++; onOpen(it) }
                .onFailure { onMessage("Gagal membuka: ${it.message}") }
            importing = false
        }
    }
    LazyColumn(
        state = state,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 14.dp, end = 14.dp,
            top = pad.calculateTopPadding() + 6.dp, bottom = pad.calculateBottomPadding() + 10.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { ScreenHeader("APK Lab", "Bongkar · edit smali & XML · rakit ulang", Icons.Rounded.Android) }
        item {
            Button(
                onClick = { picker.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream")) },
                enabled = !importing,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.UploadFile, null)
                Text(if (importing) "  Menyalin…" else "  Buka file APK")
            }
            Text(
                "Gunakan hanya pada aplikasi milik Anda atau yang Anda berwenang menganalisisnya.",
                style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp),
            )
        }
        if (files.isEmpty()) item { EmptyState(Icons.Rounded.Android, "Belum ada APK", "Pilih berkas APK, atau pakai \"Buka dengan… Nexus\" dari file manager.") }
        items(files, key = { it.path }) { f ->
            NxCard(onClick = { onOpen(f) }) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Rounded.Android)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(f.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(Formatter.formatShortFileSize(ctx, f.length()), style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                    }
                    IconButton(onClick = { if (f.delete()) version++ }) { Icon(Icons.Rounded.DeleteOutline, "Hapus", tint = cs.onSurfaceVariant) }
                }
            }
        }
    }
}

private val detailTabs = listOf("info" to "Info", "files" to "Berkas", "classes" to "Kelas", "tools" to "Bongkar")

@Composable
fun ApkDetailScreen(path: String, onBack: () -> Unit, onWorkspace: (File) -> Unit, onToolchain: () -> Unit, onMessage: (String) -> Unit) {
    val apk = remember(path) { File(path) }
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableStateOf("info") }
    var filter by rememberSaveable { mutableStateOf("") }
    var viewing by remember { mutableStateOf<Pair<String, String>?>(null) }
    val info by produceState<Result<ApkInfo>?>(null, path) { value = withContext(Dispatchers.IO) { ApkLab.inspect(apk) } }
    val busy by LinuxManager.busy.collectAsState()

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Kembali") }
            val i = info?.getOrNull()
            ScreenHeader(i?.label ?: apk.name, i?.packageName ?: "Membaca APK…", Icons.Rounded.Android, Modifier.weight(1f))
        }
        SegmentedChoice(detailTabs, tab, Modifier.padding(horizontal = 14.dp)) { tab = it; filter = "" }
        val data = info?.getOrNull()
        if (data == null) {
            Text(
                info?.exceptionOrNull()?.let { "APK tidak bisa dibaca: ${it.message}" } ?: "Memeriksa…",
                Modifier.padding(20.dp),
            )
        } else when (tab) {
            "info" -> LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                item {
                    NxCard {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            listOf(
                                "Versi" to "${data.versionName} (${data.versionCode})",
                                "SDK" to "min ${data.minSdk} · target ${data.targetSdk}",
                                "Ukuran" to Formatter.formatFileSize(ctx, apk.length()),
                                "ABI native" to data.abis.joinToString().ifBlank { "tidak ada" },
                                "DEX" to data.dexFiles.size.toString(),
                                "Sertifikat SHA-256" to data.certSha256.ifBlank { "tidak terbaca" },
                            ).forEach { (k, v) ->
                                Text(k, style = MaterialTheme.typography.labelSmall, color = cs.primary)
                                Text(v, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                listOf(
                    "Izin" to data.permissions, "Activity" to data.activities, "Service" to data.services, "Receiver" to data.receivers,
                ).forEach { (title, values) ->
                    if (values.isNotEmpty()) {
                        item { SectionTitle("$title (${values.size})") }
                        items(values) { Text(it, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace) }
                    }
                }
            }
            "files" -> {
                NxTextField(filter, { filter = it }, "Cari berkas", Modifier.padding(horizontal = 14.dp))
                val shown = remember(filter, data) { data.entries.filter { it.name.contains(filter, true) } }
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) {
                    items(shown) { e ->
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                scope.launch {
                                    withContext(Dispatchers.IO) { ApkLab.readText(apk, e.name) }
                                        .onSuccess { viewing = e.name to it }
                                        .onFailure { onMessage(it.message ?: "Tidak bisa dibaca") }
                                }
                            }.padding(vertical = 9.dp),
                        ) {
                            Text(e.name, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                            Text(Formatter.formatShortFileSize(ctx, e.size), style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                        }
                    }
                }
            }
            "classes" -> {
                val classes by produceState<Result<List<String>>?>(null, data) { value = withContext(Dispatchers.IO) { ApkLab.classes(apk, data.dexFiles) } }
                NxTextField(filter, { filter = it }, "Cari kelas", Modifier.padding(horizontal = 14.dp))
                val all = classes?.getOrNull()
                val shown = remember(filter, all) { all.orEmpty().filter { it.contains(filter, true) } }
                Text(
                    when {
                        classes == null -> "Membaca DEX…"
                        all == null -> "Gagal: ${classes?.exceptionOrNull()?.message}"
                        else -> "${shown.size} dari ${all.size} kelas"
                    },
                    Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium,
                )
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 16.dp)) {
                    items(shown) { Text(it, fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.padding(vertical = 4.dp)) }
                }
            }
            else -> {
                val installed by produceState(false, busy) { value = withContext(Dispatchers.IO) { Toolchain.installed("apklab") } }
                var version by remember { mutableIntStateOf(0) }
                val outputs by produceState(emptyList<Pair<String, File>>(), busy, version) {
                    value = withContext(Dispatchers.IO) {
                        listOf("smali", "full", "res", "java").map { it to ApkLab.outputDir(apk, it) }.filter { it.second.isDirectory }
                    }
                }
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!installed) item {
                        Button(onClick = { Builder.installToolchain(listOf("apklab")); onToolchain() }, enabled = busy == null, modifier = Modifier.fillMaxWidth()) {
                            Text("Pasang APK Lab (apktool + JADX)")
                        }
                    }
                    listOf(
                        Triple("smali", "Smali (disarankan)", "Edit kode saja; paling andal dirakit ulang"),
                        Triple("full", "Smali + Resource", "Edit juga layout, string, manifest"),
                        Triple("res", "Resource saja", "XML, gambar, manifest tanpa smali"),
                        Triple("java", "Java (JADX)", "Untuk membaca logika; tidak bisa dirakit ulang"),
                    ).forEach { (mode, title, desc) ->
                        item {
                            NxCard {
                                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(title, style = MaterialTheme.typography.titleSmall)
                                        Text(desc, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                                    }
                                    OutlinedButton(
                                        enabled = installed && busy == null,
                                        onClick = {
                                            // Hasil lama berisi suntingan pengguna tidak ditimpa diam-diam.
                                            if (outputs.any { it.first == mode }) onMessage("Sudah ada hasil $mode. Hapus dulu di bawah bila ingin mengulang.")
                                            else if (!ApkLab.decompile(apk, mode)) onMessage("Tugas lain sedang berjalan")
                                        },
                                    ) { Text("Bongkar") }
                                }
                            }
                        }
                    }
                    if (outputs.isNotEmpty()) item { SectionTitle("Hasil") }
                    items(outputs) { (mode, dir) ->
                        NxCard(onClick = { if (busy == null) onWorkspace(dir) else onMessage("Tunggu tugas selesai") }) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("Buka di editor · $mode", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                                IconButton(enabled = busy == null, onClick = { scope.launch { withContext(Dispatchers.IO) { dir.deleteRecursively() }; version++ } }) {
                                    Icon(Icons.Rounded.DeleteOutline, "Hapus hasil")
                                }
                            }
                        }
                    }
                }
                TaskConsole(logHeight = 120.dp, onMessage = onMessage)
            }
        }
    }

    viewing?.let { (name, text) ->
        Dialog(onDismissRequest = { viewing = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(Modifier.fillMaxSize().padding(8.dp)) {
                Column {
                    Row(Modifier.padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 2)
                        IconButton(onClick = { viewing = null }) { Icon(Icons.Rounded.Close, "Tutup") }
                    }
                    val colors = if (isDarkScheme()) DarkCode else LightCode
                    val lines = remember(text) { text.split('\n') }
                    LazyColumn(Modifier.fillMaxSize().background(cs.surfaceContainerLow).horizontalScroll(rememberScrollState()).padding(10.dp)) {
                        items(lines.size) { i ->
                            Text(highlight(lines[i].take(2000), langOf(name), colors), fontFamily = FontFamily.Monospace, fontSize = 11.sp, softWrap = false)
                        }
                    }
                }
            }
        }
    }
}
