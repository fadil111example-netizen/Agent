package com.nexus.agent.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.Intent
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.platform.LocalContext
import com.nexus.agent.terminal.TerminalActivity
import com.nexus.agent.linux.LinuxEnv
import com.nexus.agent.linux.LinuxManager

/** Kartu Linux lokal: pasang sekali klik, aktif/nonaktif, bersihkan, hapus, dan log progres seperti terminal. */
@Composable
fun LinuxCard(vm: AppViewModel) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val data by vm.data.collectAsState()
    val provider = data.providers.firstOrNull { it.id == data.settings.activeProviderId && it.enabled }
        ?: data.providers.firstOrNull { it.enabled }
    val clipboard = LocalClipboardManager.current
    val busy by LinuxManager.busy.collectAsState()
    val progress by LinuxManager.progress.collectAsState()
    val log by LinuxManager.log.collectAsState()
    val rev by LinuxManager.rev.collectAsState()
    LaunchedEffect(Unit) { vm.bindLinux() }
    val installed = remember(rev) { LinuxEnv.isInstalled() }
    var confirm by remember { mutableStateOf<String?>(null) }

    NxCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Linux lokal (Ubuntu · proot)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                "Ubuntu di dalam aplikasi ini hanya jembatan untuk memasang alat. Kerja nyata berlangsung di folder sesi yang kamu izinkan.",
                style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
            )
            if (!LinuxEnv.prootReady()) {
                Text("proot tidak ada di APK ini. Build ulang agar tugas fetchProot mengunduhnya.", color = cs.error, style = MaterialTheme.typography.bodySmall)
            }
            if (!installed) {
                Button(onClick = { LinuxManager.installBase() }, enabled = busy == null && LinuxEnv.prootReady(), modifier = Modifier.fillMaxWidth()) {
                    Text("Pasang Linux (± 300 MB)")
                }
            } else {
                Button(onClick = { context.startActivity(Intent(context, TerminalActivity::class.java)) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Buka Terminal")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { LinuxManager.clean() }, enabled = busy == null) { Text("Bersihkan cache") }
                    OutlinedButton(onClick = { confirm = "all" }, enabled = busy == null) { Text("Hapus Linux") }
                }
                LinuxManager.packages.forEach { p ->
                    val st = LinuxManager.state(p.id)
                    val installedPkg = st != LinuxManager.PkgState.NOT_INSTALLED
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(Modifier.weight(1f)) {
                                Text(p.title, fontWeight = FontWeight.SemiBold)
                                Text(p.desc + " · " + p.size, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                                Text(
                                    when (st) {
                                        LinuxManager.PkgState.ENABLED -> "Aktif"
                                        LinuxManager.PkgState.DISABLED -> "Terpasang · nonaktif"
                                        LinuxManager.PkgState.NOT_INSTALLED -> "Belum terpasang"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (st == LinuxManager.PkgState.ENABLED) cs.primary else cs.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = st == LinuxManager.PkgState.ENABLED,
                                onCheckedChange = { LinuxManager.setEnabled(p.id, it) },
                                enabled = installedPkg && busy == null,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!installedPkg) {
                                Button(onClick = { LinuxManager.installPackage(p.id) }, enabled = busy == null) { Text("Install") }
                            } else {
                                OutlinedButton(onClick = { confirm = p.id }, enabled = busy == null) { Text("Uninstall") }
                                Button(onClick = { LinuxManager.installPackage(p.id) }, enabled = busy == null) { Text("Pasang ulang") }
                            }
                        }
                        if (p.id == "craft" && installedPkg) {
                            OutlinedButton(onClick = { provider?.let { LinuxManager.connectCraftAi(it) } }, enabled = busy == null && provider != null) {
                                Text(if (provider == null) "Tambah provider dulu" else "Hubungkan AI: ${provider.name}")
                            }
                        }
                    }
                }
            }
            if (busy != null) {
                Text(busy.orEmpty(), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
            }
            if (log.isNotEmpty()) {
                OutlinedButton(onClick = { clipboard.setText(AnnotatedString(log.joinToString("\n").takeLast(100_000))) }) {
                    Text("Salin log")
                }
                Column(Modifier.fillMaxWidth().heightIn(max = 240.dp).verticalScroll(rememberScrollState(Int.MAX_VALUE))) {
                    SelectionContainer {
                        Text(
                            log.takeLast(200).joinToString("\n"),
                            fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = cs.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    confirm?.let { target ->
        val all = target == "all"
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(if (all) "Hapus Linux?" else "Uninstall paket?") },
            text = {
                Text(
                    if (all) "Seluruh Linux dan SEMUA alat di dalamnya dihapus. Folder proyekmu di penyimpanan tidak tersentuh."
                    else "Paket ini dihapus dari Linux. Folder proyekmu tidak tersentuh. (Untuk sekadar menghemat baterai, matikan saja saklarnya.)",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    if (all) LinuxManager.removeAll() else LinuxManager.uninstallPackage(target)
                }) { Text("Hapus") }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Batal") } },
        )
    }
}
