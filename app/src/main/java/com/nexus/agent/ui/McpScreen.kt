package com.nexus.agent.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Terminal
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexus.agent.agent.ReaToolSets
import com.nexus.agent.data.McpServer
import com.nexus.agent.data.TOOL_MODE_COMPACT
import com.nexus.agent.data.TOOL_MODE_FULL
import com.nexus.agent.net.BridgeDoctor

private const val REA_INSTALL_CMD =
    "curl -fsSL https://raw.githubusercontent.com/fadil111example-netizen/enhance-coding-agent-capabilities/main/rea-bridge/install.sh | bash"

private const val REA_START_CMD = "~/nexus-bridge/nexus-bridge.sh start"

/** Alternatif tanpa bridge Nexus: supergateway dengan CORS, health check, dan sesi aktif. */
private const val REA_BRIDGE_CMD =
    "npx -y supergateway --stdio \"rea mcp\" --outputTransport streamableHttp --host 127.0.0.1 --port 8000 " +
        "--cors --healthEndpoint /healthz --stateful --sessionTimeout 1800000 < /dev/null"

@Composable
fun McpScreen(
    vm: AppViewModel,
    pad: PaddingValues,
    listState: LazyListState = rememberLazyListState(),
) {
    val data by vm.data.collectAsState()
    val tests by vm.mcpTests.collectAsState()
    var editing by remember { mutableStateOf<McpServer?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<McpServer?>(null) }

    val servers = data.mcpServers.filter { !it.isRea }
    val totalTools = data.mcpServers.filter { it.enabled }.sumOf { it.tools.size }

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
                title = "MCP",
                subtitle = "${data.mcpServers.size} server · $totalTools tool aktif",
                icon = Icons.Rounded.Hub,
            ) {
                FilledTonalButton(
                    onClick = { creating = true },
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    modifier = Modifier.height(40.dp),
                ) {
                    Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Server", fontWeight = FontWeight.Bold)
                }
            }
        }
        item(key = "linux") { LinuxCard(vm) }
        item(key = "rea") {
            val rev by com.nexus.agent.linux.LinuxManager.rev.collectAsState()
            // Kartu bridge manual (URL) hanya muncul bila Linux lokal belum dipasang.
            if (!remember(rev) { com.nexus.agent.linux.LinuxEnv.isInstalled() }) ReaCard(vm)
        }
        item(key = "custom-title") { SectionTitle("Server MCP lain", Icons.Rounded.Hub) }
        if (servers.isEmpty()) {
            item(key = "empty") {
                NxCard {
                    EmptyState(Icons.Rounded.Hub, "Belum ada MCP server", "Tambahkan nama, URL (Streamable HTTP), dan header opsional seperti Authorization.")
                }
            }
        }
        items(servers, key = { it.id }, contentType = { "mcp" }) { s ->
            McpCard(
                s = s,
                test = tests[s.id],
                onRefresh = { vm.refreshMcp(s.id) },
                onTest = { vm.testMcp(s.id) },
                onToggle = { vm.toggleMcp(s.id, it) },
                onPolicy = { vm.setMcpPolicy(s.id, it) },
                onToggleTool = { name -> vm.toggleMcpTool(s.id, name) },
                onSelectAll = { vm.selectAllMcpTools(s.id) },
                onClearTools = { vm.clearMcpTools(s.id) },
                onEdit = { editing = s },
                onDelete = { deleting = s },
            )
        }
    }

    if (creating) McpSheet(null, { creating = false }) { vm.saveMcp(it); creating = false }
    editing?.let { s -> McpSheet(s, { editing = null }) { vm.saveMcp(it); editing = null } }
    deleting?.let { s ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Hapus MCP server?") },
            text = { Text("\"${s.name}\" akan dihapus. Tool-nya tidak lagi tersedia untuk agen.") },
            confirmButton = {
                TextButton(onClick = { vm.deleteMcp(s.id); deleting = null }) {
                    Text("Hapus", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Batal") } },
        )
    }
}

// ------------------------------------------------------------------ server biasa

@Composable
private fun McpCard(
    s: McpServer,
    test: McpTestResult?,
    onRefresh: () -> Unit,
    onTest: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onPolicy: (String) -> Unit,
    onToggleTool: (String) -> Unit,
    onSelectAll: () -> Unit,
    onClearTools: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    var open by remember(s.id) { mutableStateOf(false) }
    val cs = MaterialTheme.colorScheme
    NxCard {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDot(s.status)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(s.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        s.url,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Switch(checked = s.enabled, onCheckedChange = onToggle)
            }
            val statusText = when (s.status) {
                "ok" -> "Tersambung · ${s.tools.size} tool" + if (s.lastLatency > 0) " · ${s.lastLatency} ms" else ""
                "checking" -> "Memeriksa…"
                "error" -> "Gagal: ${s.error}"
                else -> "Belum diperiksa"
            }
            Text(
                statusText,
                style = MaterialTheme.typography.bodySmall,
                color = if (s.status == "error") cs.error else cs.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            test?.let { t ->
                Text(
                    if (t.ok) "Tes OK · ${t.message}" else "Tes gagal · ${t.message}",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (t.ok) NxColors.Ok else cs.error,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (s.tools.isNotEmpty()) {
                Text("Tool yang dikirim ke agen", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                SegmentedChoice(
                    listOf("" to "Otomatis", "all" to "Semua", "selected" to "Pilih"),
                    if (s.toolPolicy in setOf("all", "selected")) s.toolPolicy else "",
                ) { onPolicy(it) }
                if (s.toolPolicy == "selected") {
                    val chosen = s.selectedTools.count { name -> s.tools.any { it.name == name } }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "$chosen dari ${s.tools.size} tool dipilih",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (chosen == 0) cs.error else cs.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onSelectAll) { Text("Semua") }
                        TextButton(onClick = onClearTools) { Text("Kosongkan") }
                    }
                    if (chosen == 0) {
                        Text(
                            "Belum ada tool dipilih — agen tidak akan menerima tool dari server ini.",
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.error,
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        s.tools.take(120).forEach { t ->
                            ToolPickerRow(tool = t, selected = t.name in s.selectedTools, onToggle = { onToggleTool(t.name) })
                        }
                    }
                } else {
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { open = !open }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(if (open) "Sembunyikan daftar tool" else "Lihat daftar tool", style = MaterialTheme.typography.labelLarge, color = cs.primary)
                        Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = cs.primary, modifier = Modifier.size(18.dp))
                    }
                    if (open) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            s.tools.take(80).forEach { t ->
                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(cs.surfaceContainerHighest.copy(alpha = 0.5f))
                                        .padding(10.dp),
                                ) {
                                    Text(t.name, style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace))
                                    if (t.description.isNotBlank()) {
                                        Text(
                                            t.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = cs.onSurfaceVariant,
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                            if (s.tools.size > 80) {
                                Text("…dan ${s.tools.size - 80} tool lainnya", style = MaterialTheme.typography.labelSmall, color = cs.outline)
                            }
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onRefresh, contentPadding = PaddingValues(horizontal = 10.dp)) {
                    Icon(Icons.Rounded.Refresh, null, Modifier.size(17.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Muat ulang")
                }
                TextButton(onClick = onTest, contentPadding = PaddingValues(horizontal = 10.dp)) {
                    Icon(Icons.Rounded.Science, null, Modifier.size(17.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Tes")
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
private fun McpSheet(initial: McpServer?, onDismiss: () -> Unit, onSave: (McpServer) -> Unit) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var url by remember { mutableStateOf(initial?.url ?: "") }
    var headers by remember { mutableStateOf(initial?.headers ?: "") }
    val urlOk = url.trim().startsWith("http://") || url.trim().startsWith("https://")
    NxSheet(
        onDismiss = onDismiss,
        title = if (initial == null) "Tambah MCP server" else "Edit MCP server",
        subtitle = "Model Context Protocol · Streamable HTTP",
        icon = Icons.Rounded.Hub,
        footer = {
            Button(
                enabled = name.isNotBlank() && urlOk,
                onClick = {
                    onSave((initial ?: McpServer()).copy(name = name.trim(), url = url.trim(), headers = headers.trim()))
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(18.dp),
            ) { Text("Simpan server", fontWeight = FontWeight.Bold) }
        },
    ) {
        NxTextField(name, { name = it }, "Nama", placeholder = "mis. github")
        NxTextField(url, { url = it }, "URL", placeholder = "https://host/mcp", keyboardType = KeyboardType.Uri)
        if (url.isNotBlank() && !urlOk) {
            Text("URL harus diawali http:// atau https://", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
        }
        NxTextField(
            headers, { headers = it }, "Header (opsional)",
            placeholder = "Authorization: Bearer …",
            singleLine = false, minLines = 2, mono = true,
        )
        Text(
            "Satu header per baris (Nama: nilai). Baris tanpa ':' dianggap token Bearer.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ------------------------------------------------------------------ REA

@Composable
private fun ReaCard(vm: AppViewModel) {
    val data by vm.data.collectAsState()
    val steps by vm.reaSteps.collectAsState()
    val busy by vm.reaBusy.collectAsState()
    val uri = LocalUriHandler.current
    val cs = MaterialTheme.colorScheme
    val rea = data.mcpServers.firstOrNull { it.isRea }
    val ready = rea != null && rea.status == "ok" && rea.tools.isNotEmpty()
    var endpoint by remember(data.reaEndpoint) { mutableStateOf(data.reaEndpoint) }
    var headers by remember(data.reaHeaders) { mutableStateOf(data.reaHeaders) }
    var guideOpen by remember { mutableStateOf(!ready) }
    var toolsOpen by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    LaunchedEffect(rea?.id) { if (rea != null) vm.checkDoctor() }

    NxCard {
        Column {
            // Hero ringkas
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(brandBrush())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(Color.White.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Rounded.Terminal, null, tint = cs.onPrimary, modifier = Modifier.size(19.dp)) }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("REA · Ghidra", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = cs.onPrimary)
                        Text(
                            "Reverse Engineer Anything lewat MCP",
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onPrimary.copy(alpha = 0.85f),
                        )
                    }
                    val label = when {
                        ready -> "Siap · ${rea?.tools?.size}"
                        rea?.status == "error" -> "Error"
                        rea != null -> "Terdaftar"
                        else -> "Belum dipasang"
                    }
                    Text(
                        label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = cs.onPrimary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.22f))
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
                Text(
                    "Analisis binary, APK, dan library native (.so) dengan dekompilasi Ghidra dan bukti nyata dari tool.",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onPrimary.copy(alpha = 0.9f),
                )
            }

            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ReaHealthPanel(vm, endpoint, headers)

                NxTextField(endpoint, { endpoint = it }, "Endpoint REA MCP", placeholder = "http://127.0.0.1:8000/mcp", keyboardType = KeyboardType.Uri, mono = true)
                NxTextField(headers, { headers = it }, "Header (opsional)", placeholder = "Authorization: Bearer …", mono = true)

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { vm.installRea(endpoint, headers) },
                        enabled = !busy,
                        modifier = Modifier.weight(1f).height(48.dp),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = cs.onPrimary)
                        else Icon(Icons.Rounded.Science, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (rea == null) "Pasang & siapkan" else "Cek kesiapan", maxLines = 1)
                    }
                    if (rea != null) {
                        OutlinedButton(
                            onClick = { confirmRemove = true },
                            modifier = Modifier.height(48.dp),
                            shape = RoundedCornerShape(16.dp),
                        ) { Icon(Icons.Rounded.Delete, "Hapus REA", tint = cs.error) }
                    }
                }

                if (steps.isNotEmpty()) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(cs.surfaceContainerHighest.copy(alpha = 0.5f))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        steps.forEach { st ->
                            Row(verticalAlignment = Alignment.Top) {
                                when (st.status) {
                                    "ok" -> Icon(Icons.Rounded.CheckCircle, null, tint = NxColors.Ok, modifier = Modifier.size(19.dp))
                                    "error" -> Icon(Icons.Rounded.Error, null, tint = cs.error, modifier = Modifier.size(19.dp))
                                    "running" -> CircularProgressIndicator(Modifier.size(17.dp), strokeWidth = 2.dp)
                                    else -> Icon(Icons.Rounded.RadioButtonUnchecked, null, tint = cs.outline, modifier = Modifier.size(19.dp))
                                }
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(st.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                    if (st.detail.isNotBlank()) {
                                        Text(
                                            st.detail,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (st.status == "error") cs.error else cs.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (ready && rea != null) {
                    ReaToolModePanel(
                        mode = data.settings.reaToolMode,
                        total = rea.tools.size,
                        essential = rea.tools.count { ReaToolSets.isEssential(it.name) },
                        onMode = { vm.setReaToolMode(it) },
                    )
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { toolsOpen = !toolsOpen }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Tool REA tersedia (${rea.tools.size})", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        Icon(if (toolsOpen) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                    }
                    if (toolsOpen) FlowChips(rea.tools.map { it.name }.take(60), onClick = {})
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Aktifkan REA untuk agen", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        Switch(checked = rea.enabled, onCheckedChange = { vm.toggleMcp(rea.id, it) })
                    }
                }

                // Panduan pemasangan (bisa dilipat)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { guideOpen = !guideOpen }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Panduan pemasangan", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Icon(if (guideOpen) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                }
                if (guideOpen) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        GuideStep(1, "Pasang Nexus Bridge + Ghidra di Debian", "Installer memasang Node 22, JDK, REA, Ghidra (compile decompiler native ARM64), dan Nexus Bridge. Pertama kali bisa 10–30 menit. Bridge mengirim ping tiap 15 dtk agar analisis lama tidak timeout.")
                        CopyableCommand("Di dalam Debian (sekali saja)", REA_INSTALL_CMD)
                        GuideStep(2, "Jalankan bridge", "Di Debian proot. Gunakan 'termux-wake-lock' di Termux agar tidak dimatikan Android. Agar /sdcard terlihat dari Debian: proot-distro login debian --bind /sdcard:/sdcard")
                        CopyableCommand("Start bridge", REA_START_CMD)
                        GuideStep(3, "Hubungkan aplikasi", "Endpoint: http://127.0.0.1:8000/mcp (Termux di HP yang sama) atau http://IP-PC:8000/mcp. Tekan \"Pasang & siapkan\". Cek cepat: minta agen memanggil debian_info dan debian_storage_check.")
                        GuideStep(4, "Alternatif: supergateway", "Bila tetap memakai supergateway, pakai perintah ini. Tool debian_* hanya ada di Nexus Bridge.")
                        CopyableCommand("Supergateway", REA_BRIDGE_CMD)
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { uri.openUri("https://rea.tools/get-started/") }) {
                        Text("rea.tools"); Spacer(Modifier.width(4.dp)); Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(14.dp))
                    }
                    TextButton(onClick = { uri.openUri("https://github.com/morluto/rea") }) {
                        Text("GitHub"); Spacer(Modifier.width(4.dp)); Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(14.dp))
                    }
                }
                Text(
                    "REA hanya untuk riset yang sah: software milik sendiri atau yang Anda berwenang menganalisisnya.",
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant,
                )
            }
        }
    }

    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("Hapus REA?") },
            text = { Text("Registrasi server REA dihapus dari daftar MCP. Bridge di Termux tidak terpengaruh.") },
            confirmButton = {
                TextButton(onClick = { vm.removeRea(); confirmRemove = false }) { Text("Hapus", color = cs.error) }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Batal") } },
        )
    }
}

@Composable
private fun GuideStep(n: Int, title: String, body: String) {
    val cs = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.Top) {
        Box(
            Modifier
                .size(24.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(cs.primaryContainer),
            contentAlignment = Alignment.Center,
        ) { Text("$n", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = cs.primary) }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(body, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        }
    }
}

// ------------------------------------------------------------------ status sistem & mode tool

@Composable
private fun statusColor(status: String?): Color = when (status) {
    "ok" -> NxColors.Ok
    "warn" -> NxColors.Warn
    "error" -> MaterialTheme.colorScheme.error
    else -> MaterialTheme.colorScheme.outline
}

/** Status terburuk dari beberapa pemeriksaan: error > warn > ok. null bila tidak ada data. */
private fun worst(d: BridgeDoctor?, vararg ids: String): String? {
    val list = ids.mapNotNull { d?.check(it)?.status }
    return when {
        list.isEmpty() -> null
        list.any { it == "error" } -> "error"
        list.any { it == "warn" } -> "warn"
        else -> "ok"
    }
}

@Composable
private fun HealthTile(label: String, status: String?, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val c = statusColor(status)
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(c.copy(alpha = 0.12f))
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(c))
        Text(label, style = MaterialTheme.typography.labelLarge, color = cs.onSurface, maxLines = 1)
        Text(
            when (status) {
                "ok" -> "Siap"
                "warn" -> "Peringatan"
                "error" -> "Masalah"
                else -> "—"
            },
            style = MaterialTheme.typography.labelSmall,
            color = cs.onSurfaceVariant,
        )
    }
}

/** Indikator hijau/kuning/merah untuk Bridge, REA, dan Ghidra (+ Java & decompiler native) dari `/doctor`. */
@Composable
private fun ReaHealthPanel(vm: AppViewModel, endpoint: String, headers: String) {
    val st by vm.doctor.collectAsState()
    val cs = MaterialTheme.colorScheme
    val d = st.doctor
    var detailOpen by remember { mutableStateOf(false) }
    val bridge = if (d != null) "ok" else if (st.error.isNotBlank()) "error" else null
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Status sistem", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            if (st.loading) {
                CircularProgressIndicator(Modifier.size(18.dp).padding(end = 0.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
            } else {
                TextButton(onClick = { vm.checkDoctor(endpoint, headers) }, contentPadding = PaddingValues(horizontal = 10.dp)) {
                    Icon(Icons.Rounded.Refresh, null, Modifier.size(17.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Periksa")
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HealthTile("Bridge", bridge, Modifier.weight(1f))
            HealthTile("REA", worst(d, "node", "rea", "jadx"), Modifier.weight(1f))
            HealthTile("Ghidra", worst(d, "java", "ghidra", "decompiler"), Modifier.weight(1f))
        }
        if (st.error.isNotBlank()) {
            Text("Bridge tidak terjangkau: ${st.error}", style = MaterialTheme.typography.bodySmall, color = cs.error)
        }
        if (d != null) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { detailOpen = !detailOpen }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Detail pemeriksaan (${d.checks.size})", style = MaterialTheme.typography.labelLarge, color = cs.primary, modifier = Modifier.weight(1f))
                Icon(if (detailOpen) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = cs.primary, modifier = Modifier.size(18.dp))
            }
            if (detailOpen) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    d.checks.filter { it.id != "bridge" }.forEach { c ->
                        Row(verticalAlignment = Alignment.Top) {
                            Box(Modifier.padding(top = 5.dp).size(8.dp).clip(CircleShape).background(statusColor(c.status)))
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(c.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                if (c.detail.isNotBlank()) {
                                    Text(
                                        c.detail,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (c.status == "error") cs.error else cs.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (d.fix.isNotEmpty() && worst(d, "node", "rea", "java", "ghidra", "decompiler") != "ok") {
                Text("Cara memperbaiki", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                d.fix.take(6).forEach { f ->
                    Text(
                        "→ $f",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = cs.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** Pilihan Tool Mode: Compact (tool RE esensial) vs Full (semua tool REA/Ghidra). */
@Composable
private fun ReaToolModePanel(mode: String, total: Int, essential: Int, onMode: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Mode tool untuk agen", style = MaterialTheme.typography.titleSmall)
        SegmentedChoice(
            listOf(TOOL_MODE_COMPACT to "Compact · esensial", TOOL_MODE_FULL to "Full · semua"),
            if (mode == TOOL_MODE_FULL) TOOL_MODE_FULL else TOOL_MODE_COMPACT,
        ) { onMode(it) }
        Text(
            if (mode == TOOL_MODE_FULL) {
                "Semua $total tool dikirim ke model. Lengkap, tetapi memakan banyak token dan bisa membingungkan model."
            } else {
                "Hanya $essential dari $total tool dikirim: buka binary/APK, daftar fungsi & simbol, dekompilasi Ghidra, disassembly, " +
                    "string & xref, manifest/DEX. Lebih cepat, akurat, dan hemat token."
            },
            style = MaterialTheme.typography.bodySmall,
            color = cs.onSurfaceVariant,
        )
    }
}
