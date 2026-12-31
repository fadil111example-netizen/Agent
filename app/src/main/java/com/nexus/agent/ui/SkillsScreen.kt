package com.nexus.agent.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexus.agent.data.Skill
import com.nexus.agent.data.SkillCatalog

@Composable
fun SkillsScreen(
    vm: AppViewModel,
    pad: PaddingValues,
    listState: LazyListState = rememberLazyListState(),
) {
    val data by vm.data.collectAsState()
    var editing by remember { mutableStateOf<Skill?>(null) }
    var creating by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Skill?>(null) }
    val cs = MaterialTheme.colorScheme
    val activeCount = data.skills.count { it.enabled }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp,
            top = pad.calculateTopPadding() + 8.dp,
            bottom = pad.calculateBottomPadding() + 4.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "header") {
            ScreenHeader(
                title = "Skill",
                subtitle = "$activeCount aktif dari ${data.skills.size}",
                icon = Icons.Rounded.AutoAwesome,
            ) {
                IconButton(onClick = { importing = true }) { Icon(Icons.Rounded.Download, "Impor dari URL") }
                FilledTonalButton(
                    onClick = { creating = true },
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    modifier = Modifier.height(40.dp),
                ) {
                    Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Skill", fontWeight = FontWeight.Bold)
                }
            }
        }
        item(key = "info") {
            Text(
                "Instruksi khusus yang otomatis ditambahkan ke system prompt agen saat skill aktif.",
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
        item(key = "pack") {
            Button(onClick = { vm.installSkillPack() }, modifier = Modifier.fillMaxWidth()) {
                Text("Pasang paket skill Nexus")
            }
        }
        if (data.skills.isEmpty()) {
            item(key = "empty") {
                NxCard {
                    EmptyState(Icons.Rounded.AutoAwesome, "Belum ada skill", "Tambahkan sendiri, impor SKILL.md dari URL, atau pilih dari katalog di bawah.")
                }
            }
        }
        items(data.skills, key = { it.id }, contentType = { "skill" }) { s ->
            NxCard {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Rounded.AutoAwesome, size = 40)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(s.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (s.description.isNotBlank()) {
                                Text(
                                    s.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Switch(checked = s.enabled, onCheckedChange = { vm.toggleSkill(s.id, it) })
                    }
                    Text(
                        s.instructions,
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Tag(if (s.source == "custom") "Buatan sendiri" else if (s.source == "katalog") "Katalog" else "Impor")
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = { editing = s }, modifier = Modifier.size(40.dp)) {
                            Icon(Icons.Rounded.Edit, "Edit", modifier = Modifier.size(20.dp))
                        }
                        IconButton(onClick = { deleting = s }, modifier = Modifier.size(40.dp)) {
                            Icon(Icons.Rounded.Delete, "Hapus", tint = cs.error, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
        item(key = "catalog-title") { SectionTitle("Katalog skill", Icons.Rounded.AutoAwesome) }
        items(SkillCatalog, key = { it.name }, contentType = { "catalog" }) { t ->
            val added = data.skills.any { it.name == t.name }
            NxCard {
                Row(Modifier.padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(t.name, style = MaterialTheme.typography.titleSmall)
                        Text(t.description, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    }
                    Spacer(Modifier.width(8.dp))
                    if (added) {
                        Tag("Ditambahkan", icon = Icons.Rounded.Check, container = cs.primaryContainer, content = cs.primary)
                    } else {
                        OutlinedButton(
                            onClick = { vm.saveSkill(Skill(name = t.name, description = t.description, instructions = t.instructions, source = "katalog")) },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier.height(36.dp),
                        ) { Text("Tambah") }
                    }
                }
            }
        }
    }

    if (creating) SkillSheet(null, { creating = false }) { vm.saveSkill(it); creating = false }
    editing?.let { s -> SkillSheet(s, { editing = null }) { vm.saveSkill(it); editing = null } }
    deleting?.let { s ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Hapus skill?") },
            text = { Text("\"${s.name}\" akan dihapus dari perangkat ini.") },
            confirmButton = {
                TextButton(onClick = { vm.deleteSkill(s.id); deleting = null }) { Text("Hapus", color = cs.error) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Batal") } },
        )
    }
    if (importing) {
        var url by remember { mutableStateOf("") }
        NxSheet(
            onDismiss = { importing = false },
            title = "Impor skill dari URL",
            subtitle = "SKILL.md dengan front-matter name & description",
            icon = Icons.Rounded.Download,
            footer = {
                Button(
                    enabled = url.trim().startsWith("http"),
                    onClick = { vm.importSkill(url); importing = false },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(18.dp),
                ) { Text("Impor", fontWeight = FontWeight.Bold) }
            },
        ) {
            NxTextField(url, { url = it }, "URL SKILL.md / teks", placeholder = "https://github.com/…/SKILL.md", keyboardType = KeyboardType.Uri)
            Text(
                "Mendukung front-matter (name, description). Tautan GitHub /blob/ otomatis diubah ke raw.",
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SkillSheet(initial: Skill?, onDismiss: () -> Unit, onSave: (Skill) -> Unit) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var desc by remember { mutableStateOf(initial?.description ?: "") }
    var body by remember { mutableStateOf(initial?.instructions ?: "") }
    NxSheet(
        onDismiss = onDismiss,
        title = if (initial == null) "Tambah skill" else "Edit skill",
        subtitle = "Instruksi tambahan untuk agen",
        icon = Icons.Rounded.AutoAwesome,
        footer = {
            Button(
                enabled = name.isNotBlank() && body.isNotBlank(),
                onClick = {
                    onSave(
                        (initial ?: Skill(name = "", instructions = "")).copy(
                            name = name.trim(), description = desc.trim(), instructions = body.trim(),
                        ),
                    )
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(18.dp),
            ) { Text("Simpan skill", fontWeight = FontWeight.Bold) }
        },
    ) {
        NxTextField(name, { name = it }, "Nama")
        NxTextField(desc, { desc = it }, "Deskripsi singkat")
        NxTextField(
            body, { body = it }, "Instruksi",
            singleLine = false, minLines = 5, maxLines = 12,
            placeholder = "Kapan dan bagaimana agen harus bertindak…",
        )
    }
}
