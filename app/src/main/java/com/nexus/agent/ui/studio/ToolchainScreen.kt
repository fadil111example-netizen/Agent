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
    val status by produceState(emptyMap<String, Boolean>(), busy, rev) {
        value = withContext(Dispatchers.IO) { Toolchain.components.associate { it.id to Toolchain.installed(it.id) } }
    }

    fun install(ids: List<String>) {
        when {
            !LinuxEnv.prootReady() -> onMessage("proot tidak ada di APK ini. Build ulang APK dengan internet aktif.")
            !Builder.installToolchain(ids) -> onMessage("Tugas lain sedang berjalan")
        }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Kembali") }
            ScreenHeader("Toolchain", "JDK · SDK · NDK · Gradle", Icons.Rounded.Construction, Modifier.weight(1f))
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Button(onClick = { install(Toolchain.essentials + "apklab") }, enabled = busy == null, modifier = Modifier.fillMaxWidth()) {
                    Text("Pasang paket lengkap Android + APK Lab")
                }
                Text(
                    "Butuh internet stabil dan ruang kosong ± 2,5 GB (± 4 GB bila dengan NDK). Colok charger.",
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp),
                )
            }
            items(Toolchain.components, key = { it.id }) { c ->
                val ok = status[c.id] == true
                NxCard {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(c.title, style = MaterialTheme.typography.titleSmall)
                            Text("${c.desc} · ${c.size}", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        }
                        if (ok) {
                            Icon(Icons.Rounded.CheckCircle, "Terpasang", tint = NxColors.Ok)
                        } else {
                            OutlinedButton(onClick = { install(listOf(c.id)) }, enabled = busy == null) { Text("Pasang") }
                        }
                    }
                }
            }
        }
        TaskConsole(logHeight = 170.dp, onMessage = onMessage)
    }
}
