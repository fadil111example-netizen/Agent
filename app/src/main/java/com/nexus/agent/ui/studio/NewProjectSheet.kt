package com.nexus.agent.ui.studio

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.ViewModule
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.nexus.agent.studio.ProjectTemplate
import com.nexus.agent.studio.Studio
import com.nexus.agent.ui.IconBadge
import com.nexus.agent.ui.NxCard
import com.nexus.agent.ui.NxColors
import com.nexus.agent.ui.NxSheet
import com.nexus.agent.ui.NxTextField

private fun templateIcon(id: String): ImageVector = when (id) {
    "room" -> Icons.Rounded.Storage
    "retrofit" -> Icons.Rounded.Dns
    "multi-module", "library" -> Icons.Rounded.ViewModule
    "ndk-cpp", "cpp" -> Icons.Rounded.Memory
    "web" -> Icons.Rounded.Language
    "python", "node", "java-console", "kotlin-console" -> Icons.Rounded.Terminal
    "compose", "mvvm-compose", "xml-kotlin", "xml-java" -> Icons.Rounded.Android
    else -> Icons.Rounded.Code
}

/** Wizard dua langkah: pilih template, lalu isi detail dengan validasi per kolom. */
@Composable
fun NewProjectSheet(onDismiss: () -> Unit, onCreate: (ProjectTemplate, String, String, Int, Int) -> Unit) {
    val cs = MaterialTheme.colorScheme
    var selectedId by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("AplikasiSaya") }
    var pkg by rememberSaveable { mutableStateOf("com.contoh.aplikasi") }
    var minSdk by rememberSaveable { mutableStateOf("24") }
    var targetSdk by rememberSaveable { mutableStateOf("34") }
    val selected = Studio.templates.firstOrNull { it.id == selectedId }

    val nameError = remember(name) { Studio.nameError(name) }
    val pkgError = if (selected?.android == true && !Studio.validPackage(pkg.trim())) "Contoh: com.contoh.app (huruf kecil)" else null
    val (minError, targetError) = if (selected?.android == true) Studio.sdkError(minSdk, targetSdk) else null to null
    val valid = selected != null && nameError == null && pkgError == null && minError == null && targetError == null

    @Composable
    fun error(text: String?) {
        if (text != null) Text(text, color = NxColors.Danger, style = MaterialTheme.typography.labelMedium)
    }

    NxSheet(
        onDismiss = onDismiss,
        title = "Proyek baru",
        subtitle = if (selected == null) "Langkah 1/2 · pilih template" else "Langkah 2/2 · ${selected.title}",
        icon = Icons.Rounded.Add,
        footer = selected?.let { t ->
            {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { selectedId = "" }) { Text("Kembali") }
                    Button(
                        enabled = valid,
                        onClick = { onCreate(t, name, pkg.trim(), minSdk.toIntOrNull() ?: 24, targetSdk.toIntOrNull() ?: 34) },
                        modifier = Modifier.weight(1f),
                    ) { Text("Buat proyek") }
                }
            }
        },
    ) {
        if (selected == null) {
            NxTextField(query, { query = it }, "Cari template")
            val shown = Studio.templates.filter { query.isBlank() || (it.title + " " + it.desc).contains(query.trim(), true) }
            if (shown.isEmpty()) Text("Tidak ada template yang cocok.")
            shown.forEach { t ->
                NxCard(onClick = { selectedId = t.id }) {
                    Row(Modifier.background(Color.Transparent).padding(12.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(templateIcon(t.id))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(t.title, style = MaterialTheme.typography.titleSmall)
                            Text(t.desc, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        }
                    }
                }
            }
        } else {
            NxTextField(name, { name = it }, "Nama proyek")
            error(nameError)
            if (selected.android) {
                NxTextField(pkg, { pkg = it }, "Nama paket")
                error(pkgError)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        NxTextField(minSdk, { minSdk = it.filter(Char::isDigit).take(2) }, "minSdk")
                        error(minError)
                    }
                    Column(Modifier.weight(1f)) {
                        NxTextField(targetSdk, { targetSdk = it.filter(Char::isDigit).take(2) }, "targetSdk")
                        error(targetError)
                    }
                }
            }
        }
    }
}
