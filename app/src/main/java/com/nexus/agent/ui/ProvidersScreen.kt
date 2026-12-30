package com.nexus.agent.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexus.agent.data.Provider
import com.nexus.agent.data.newId
import com.nexus.agent.net.OpenAiClient
import kotlinx.coroutines.launch

private data class Preset(val name: String, val url: String)

private val Presets = listOf(
    Preset("OpenAI", "https://api.openai.com/v1"),
    Preset("OpenRouter", "https://openrouter.ai/api/v1"),
    Preset("Groq", "https://api.groq.com/openai/v1"),
    Preset("DeepSeek", "https://api.deepseek.com/v1"),
    Preset("Together", "https://api.together.xyz/v1"),
    Preset("Mistral", "https://api.mistral.ai/v1"),
    Preset("Gemini", "https://generativelanguage.googleapis.com/v1beta/openai"),
    Preset("xAI", "https://api.x.ai/v1"),
    Preset("Ollama", "http://127.0.0.1:11434/v1"),
    Preset("LM Studio", "http://127.0.0.1:1234/v1"),
)

@Composable
fun ProvidersScreen(
    vm: AppViewModel,
    pad: PaddingValues,
    listState: LazyListState = rememberLazyListState(),
) {
    val data by vm.data.collectAsState()
    var editing by remember { mutableStateOf<Provider?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Provider?>(null) }
    val cs = MaterialTheme.colorScheme
    val active = data.providers.firstOrNull { it.id == data.settings.activeProviderId }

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
                title = "Provider",
                subtitle = active?.let { "Aktif: ${it.name}" } ?: "${data.providers.size} endpoint",
                icon = Icons.Rounded.Cloud,
            ) {
                FilledTonalButton(
                    onClick = { creating = true },
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    modifier = Modifier.height(40.dp),
                ) {
                    Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Tambah", fontWeight = FontWeight.Bold)
                }
            }
        }
        item(key = "info") {
            Text(
                "Endpoint OpenAI-compatible (/v1/chat/completions). Aktifkan Auto-switch di Pengaturan agar agen pindah otomatis saat limit tercapai.",
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
        if (data.providers.isEmpty()) {
            item(key = "empty") {
                NxCard {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        EmptyState(
                            Icons.Rounded.Cloud, "Belum ada provider",
                            "Tambahkan endpoint (nama, URL, model, API key) lalu ambil daftar model secara otomatis.",
                        )
                        Button(
                            onClick = { creating = true },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.padding(bottom = 20.dp),
                        ) { Text("Tambah provider pertama") }
                    }
                }
            }
        }
        items(data.providers, key = { it.id }, contentType = { "provider" }) { p ->
            val isActive = p.id == data.settings.activeProviderId
            ProviderCard(
                p = p,
                isActive = isActive,
                onUse = { vm.setActiveProvider(p.id) },
                onToggle = { vm.toggleProvider(p.id, it) },
                onEdit = { editing = p },
                onDelete = { deleting = p },
            )
        }
    }

    if (creating) {
        ProviderSheet(initial = null, onDismiss = { creating = false }, onSave = { vm.saveProvider(it); creating = false })
    }
    editing?.let { p ->
        ProviderSheet(initial = p, onDismiss = { editing = null }, onSave = { vm.saveProvider(it); editing = null })
    }
    deleting?.let { p ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Hapus provider?") },
            text = { Text("\"${p.name}\" akan dihapus dari perangkat ini.") },
            confirmButton = {
                TextButton(onClick = { vm.deleteProvider(p.id); deleting = null }) {
                    Text("Hapus", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Batal") } },
        )
    }
}

@Composable
private fun ProviderCard(
    p: Provider,
    isActive: Boolean,
    onUse: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = cs.surfaceContainer,
        border = BorderStroke(if (isActive) 1.5.dp else 1.dp, if (isActive) cs.primary.copy(alpha = 0.7f) else cs.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (isActive) brandBrush() else androidx.compose.ui.graphics.Brush.linearGradient(listOf(cs.primaryContainer, cs.primaryContainer))),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        p.name.trim().take(1).uppercase().ifBlank { "P" },
                        style = MaterialTheme.typography.titleMedium,
                        color = if (isActive) cs.onPrimary else cs.primary,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            p.name,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (isActive) {
                            Spacer(Modifier.width(8.dp))
                            Tag("AKTIF", container = cs.primary, content = cs.onPrimary)
                        }
                    }
                    Text(
                        OpenAiClient.normalizeBase(p.baseUrl),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Switch(checked = p.enabled, onCheckedChange = onToggle)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Tag(p.model.ifBlank { "model belum dipilih" }, container = cs.primaryContainer, content = cs.primary)
                Tag("${p.models.size} model")
                Tag(
                    if (p.apiKey.isBlank()) "tanpa key" else "••••" + p.apiKey.takeLast(4),
                    icon = Icons.Rounded.Key,
                )
                Tag(if (p.supportsVision) "Vision" else "No vision")
                Tag(if (p.supportsTools) "Tools" else "No tools")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!isActive) {
                    FilledTonalButton(
                        onClick = onUse,
                        enabled = p.enabled,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                        modifier = Modifier.height(38.dp),
                    ) {
                        Icon(Icons.Rounded.Check, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Gunakan")
                    }
                } else {
                    Text("Sedang dipakai", style = MaterialTheme.typography.labelMedium, color = cs.primary)
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onEdit, modifier = Modifier.size(40.dp)) { Icon(Icons.Rounded.Edit, "Edit", modifier = Modifier.size(20.dp)) }
                IconButton(onClick = onDelete, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Rounded.Delete, "Hapus", tint = cs.error, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun ProviderSheet(initial: Provider?, onDismiss: () -> Unit, onSave: (Provider) -> Unit) {
    val scope = rememberCoroutineScope()
    val cs = MaterialTheme.colorScheme
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var url by remember { mutableStateOf(initial?.baseUrl ?: "") }
    var key by remember { mutableStateOf(initial?.apiKey ?: "") }
    var model by remember { mutableStateOf(initial?.model ?: "") }
    var models by remember { mutableStateOf(initial?.models ?: emptyList()) }
    var tools by remember { mutableStateOf(initial?.supportsTools ?: true) }
    var vision by remember { mutableStateOf(initial?.supportsVision ?: true) }
    var filter by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    fun draft() = Provider(
        id = initial?.id ?: newId(),
        name = name.trim(),
        baseUrl = url.trim(),
        apiKey = key.trim(),
        model = model.trim(),
        models = models,
        enabled = initial?.enabled ?: true,
        supportsTools = tools,
        supportsVision = vision,
    )

    val urlOk = url.isBlank() || url.trim().startsWith("http://") || url.trim().startsWith("https://")

    NxSheet(
        onDismiss = onDismiss,
        title = if (initial == null) "Tambah provider" else "Edit provider",
        subtitle = "OpenAI Compatible (v1)",
        icon = Icons.Rounded.Cloud,
        footer = {
            Button(
                onClick = { onSave(draft()) },
                enabled = name.isNotBlank() && url.isNotBlank() && urlOk,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(18.dp),
            ) { Text("Simpan provider", fontWeight = FontWeight.Bold) }
        },
    ) {
        if (initial == null) {
            Text("Preset cepat", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Presets.forEach { pr ->
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (name == pr.name) cs.primary else cs.surfaceContainerHighest.copy(alpha = 0.8f))
                            .clickable {
                                name = pr.name
                                url = pr.url
                                if (pr.name == "Ollama" || pr.name == "LM Studio") key = ""
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    ) {
                        Text(
                            pr.name,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (name == pr.name) cs.onPrimary else cs.onSurface,
                        )
                    }
                }
            }
        }

        NxTextField(name, { name = it }, "Nama", placeholder = "mis. OpenRouter")
        NxTextField(url, { url = it }, "Base URL / endpoint", placeholder = "https://api.openai.com/v1", keyboardType = KeyboardType.Uri)
        if (url.isNotBlank()) {
            Text(
                if (urlOk) "→ ${OpenAiClient.normalizeBase(url)}/chat/completions" else "URL harus diawali http:// atau https://",
                style = MaterialTheme.typography.labelSmall,
                color = if (urlOk) cs.primary else cs.error,
            )
        }
        NxTextField(key, { key = it }, "API key", secret = true, placeholder = "sk-… (kosongkan untuk server lokal)")

        ToggleRow("Tool calling", "Matikan bila model/server menolak parameter tools.", tools) { tools = it }
        ToggleRow("Dukungan gambar (vision)", "Kirim lampiran gambar ke model. Matikan bila model menolak gambar.", vision) { vision = it }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                enabled = url.isNotBlank() && urlOk && !loading,
                onClick = {
                    scope.launch {
                        loading = true
                        message = null
                        try {
                            val list = OpenAiClient.fetchModels(draft())
                            models = list
                            if (model.isBlank() && list.isNotEmpty()) model = list.first()
                            message = true to "${list.size} model ditemukan"
                        } catch (e: Exception) {
                            message = false to (e.message ?: e.toString())
                        } finally {
                            loading = false
                        }
                    }
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f).height(46.dp),
            ) {
                if (loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = cs.onPrimary)
                else Icon(Icons.Rounded.Download, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Ambil model")
            }
            OutlinedButton(
                enabled = url.isNotBlank() && urlOk && model.isNotBlank() && !testing,
                onClick = {
                    scope.launch {
                        testing = true
                        message = null
                        try {
                            val reply = OpenAiClient.test(draft())
                            message = true to "Koneksi OK — balasan: $reply"
                        } catch (e: Exception) {
                            message = false to (e.message ?: e.toString())
                        } finally {
                            testing = false
                        }
                    }
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f).height(46.dp),
            ) {
                if (testing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else Icon(Icons.Rounded.Science, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Tes koneksi")
            }
        }

        message?.let { (ok, text) ->
            Text(
                text,
                style = MaterialTheme.typography.bodySmall,
                color = if (ok) NxColors.Ok else cs.onErrorContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (ok) NxColors.Ok.copy(alpha = 0.12f) else cs.errorContainer)
                    .padding(12.dp),
            )
        }

        if (models.isNotEmpty()) {
            NxTextField(filter, { filter = it }, "Cari model (${models.size})")
            Box(Modifier.heightIn(max = 170.dp).verticalScroll(rememberScrollState())) {
                FlowChips(
                    models.filter { filter.isBlank() || it.contains(filter, true) }.take(60),
                    onClick = { model = it },
                    selected = model,
                )
            }
        }
        NxTextField(model, { model = it }, "Model", placeholder = "mis. gpt-4o-mini", mono = true)
    }
}
