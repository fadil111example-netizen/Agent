package com.nexus.agent.ui.studio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Construction
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.nexus.agent.studio.FileOps
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.TextButton
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nexus.agent.linux.LinuxEnv
import com.nexus.agent.linux.LinuxManager
import com.nexus.agent.studio.Builder
import com.nexus.agent.studio.Toolchain
import com.nexus.agent.ui.NxCard
import com.nexus.agent.ui.NxColors
import com.nexus.agent.ui.ScreenHeader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun ToolchainScreen(onBack: () -> Unit, onMessage: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val busy by LinuxManager.busy.collectAsState()
    val rev by LinuxManager.rev.collectAsState()
    var removing by remember { mutableStateOf<String?>(null) }
    val used by produceState(emptyMap<String, Long>(), busy, rev) {
        Toolchain.components.forEach { c ->
            val bytes = withContext(Dispatchers.IO) { Toolchain.paths(c.id).filter { it.exists() }.sumOf { FileOps.size(it).first } }
            if (bytes > 0) value = value + (c.id to bytes)
        }
    }
    val free = remember(busy, rev) { com.nexus.agent.Graph.app.filesDir.usableSpace }
    val status by produceState(emptyMap<String, Boolean>(), busy, rev) {
        value = withContext(Dispatchers.IO) { Toolchain.components.associate { it.id to Toolchain.installed(it.id) } }
    }

    fun install(ids: List<String>) {
        when {
            !LinuxEnv.prootReady() -> onMessage("proot tidak ada di APK ini. Build ulang APK dengan internet aktif.")
            else -> {
                Builder.queueToolchain(ids)
                if (busy != null) onMessage("Ditambahkan ke antrean")
            }
        }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Kembali") }
            ScreenHeader("Toolchain", "JDK · SDK · NDK · Gradle", Icons.Rounded.Construction, Modifier.weight(1f))
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Button(onClick = { install(Toolchain.essentials + "apklab") }, modifier = Modifier.fillMaxWidth()) {
                    Text("Pasang paket lengkap Android + APK Lab")
                }
                Text(
                    "Butuh internet stabil dan ruang kosong ± 2,5 GB (± 4 GB bila dengan NDK). Colok charger. Ruang kosong sekarang: ${FileOps.humanSize(free)}. Unduhan yang terputus dilanjutkan saat dipasang lagi.",
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp),
                )
                OutlinedButton(onClick = { Toolchain.cleanBuildCache() }) { Text("Bersihkan cache build") }
            }
            items(Toolchain.components, key = { it.id }) { c ->
                val ok = status[c.id] == true
                NxCard {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(c.title, style = MaterialTheme.typography.titleSmall)
                            Text("${c.desc} · ${c.size}", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                            used[c.id]?.let { Text("Terpakai: ${FileOps.humanSize(it)}", style = MaterialTheme.typography.labelSmall, color = cs.primary) }
                            if (ok) {
                                Row {
                                    TextButton(onClick = { install(listOf(c.id)) }) { Text("Perbaiki") }
                                    if (c.id != "python") TextButton(onClick = { removing = c.id }) { Text("Hapus") }
                                }
                            }
                        }
                        if (ok) {
                            Icon(Icons.Rounded.CheckCircle, "Terpasang", tint = NxColors.Ok)
                        } else {
                            OutlinedButton(onClick = { install(listOf(c.id)) }) { Text("Pasang") }
                        }
                    }
                }
            }
        }
        TaskConsole(logHeight = 170.dp, onMessage = onMessage)
    }
    removing?.let { id ->
        ConfirmDialog("Hapus komponen $id?", "Bisa dipasang lagi kapan saja.", onDismiss = { removing = null }) { Toolchain.remove(id) }
    }
}
