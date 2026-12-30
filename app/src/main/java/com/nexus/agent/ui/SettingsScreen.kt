package com.nexus.agent.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.nexus.agent.agent.ToolRegistry
import com.nexus.agent.data.CustomCommand
import com.nexus.agent.data.DEFAULT_MCP_TIMEOUT_SEC
import com.nexus.agent.data.DEFAULT_SYSTEM_PROMPT
import com.nexus.agent.data.FileAccess
import com.nexus.agent.data.MIN_MCP_TIMEOUT_SEC
import com.nexus.agent.data.MODE_BUILD
import com.nexus.agent.data.MODE_PLAN
import com.nexus.agent.data.TOOL_MODE_COMPACT
import com.nexus.agent.data.TOOL_MODE_FULL
import com.nexus.agent.data.hasAllFilesAccess

@Composable
fun SettingsScreen(
    vm: AppViewModel,
    pad: PaddingValues,
    listState: LazyListState = rememberLazyListState(),
) {
    val data by vm.data.collectAsState()
    val s = data.settings
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    var addRule by remember { mutableStateOf(false) }
    var editPrompt by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var editCommand by remember { mutableStateOf<CustomCommand?>(null) }
    var newCommand by remember { mutableStateOf(false) }
    var accessOk by remember { mutableStateOf(hasAllFilesAccess()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { accessOk = hasAllFilesAccess() }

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
            ScreenHeader("Pengaturan", "Tampilan, agen, izin, dan suara", Icons.Rounded.Settings)
        }

        // ------------------------------------------------ tema
        item(key = "t-theme") { SectionTitle("Tampilan", Icons.Rounded.Palette) }
        item(key = "theme") {
            NxCard {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Warna aksen", style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Palettes.forEach { p ->
                            val selected = p.id == s.palette
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.clickable { vm.settings { it.copy(palette = p.id) } },
                            ) {
                                Box(
                                    Modifier
                                        .size(46.dp)
                                        .clip(CircleShape)
                                        .background(Brush.linearGradient(listOf(p.light, p.accent)))
                                        .then(if (selected) Modifier.border(3.dp, cs.onSurface, CircleShape) else Modifier),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (selected) Icon(Icons.Rounded.Check, null, tint = Color.White)
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    p.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) cs.primary else cs.onSurfaceVariant,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                )
                            }
                        }
                    }
                    Text("Mode tema", style = MaterialTheme.typography.titleSmall)
                    SegmentedChoice(
                        listOf("system" to "Sistem", "light" to "Terang", "dark" to "Gelap", "amoled" to "AMOLED"),
                        s.darkMode,
                    ) { v -> vm.settings { it.copy(darkMode = v) } }
                }
            }
        }

        // ------------------------------------------------ agen
        item(key = "t-agent") { SectionTitle("Agen", Icons.Rounded.Psychology) }
        item(key = "agent") {
            NxCard {
                Column {
                    ChoiceRow(
                        Icons.Rounded.Psychology, "Reasoning effort",
                        "Auto = tidak mengirim parameter. Low/Medium/High dikirim sebagai reasoning_effort.",
                        listOf("auto" to "Auto", "low" to "Low", "medium" to "Medium", "high" to "High"),
                        s.reasoningEffort,
                    ) { v -> vm.settings { it.copy(reasoningEffort = v) } }
                    RowDivider()
                    SwitchRow(
                        "Auto switch saat limit",
                        "Jika provider kena limit/kuota/server error, otomatis pindah ke provider aktif berikutnya.",
                        s.autoSwitch, Icons.Rounded.SwapHoriz,
                    ) { v -> vm.settings { it.copy(autoSwitch = v) } }
                    RowDivider()
                    ChoiceRow(
                        Icons.Rounded.Tune, "Maksimum langkah agen",
                        "Batas putaran tool-calling per permintaan.",
                        listOf("10" to "10", "25" to "25", "40" to "40", "80" to "80", "150" to "150"),
                        s.maxSteps.toString(),
                    ) { v -> vm.settings { it.copy(maxSteps = v.toIntOrNull() ?: 40) } }
                    RowDivider()
                    NavRow(Icons.Rounded.Edit, "System prompt", s.systemPrompt) { editPrompt = true }
                    RowDivider()
                    ChoiceRow(
                        Icons.Rounded.Tune, "Mode sesi baru",
                        "Build = akses penuh (baca, tulis, shell). Plan = hanya membaca.",
                        listOf(MODE_BUILD to "Build", MODE_PLAN to "Plan"),
                        s.defaultMode,
                    ) { v -> vm.settings { it.copy(defaultMode = v) } }
                    RowDivider()
                    ChoiceRow(
                        Icons.Rounded.Tune, "Tool MCP relevan",
                        "Maks. tool MCP non-REA per langkah (mode otomatis). Tool bawaan dan seluruh tool REA selalu dikirim.",
                        listOf("8" to "8", "16" to "16", "24" to "24", "48" to "48", "100" to "100"),
                        s.mcpRelevance.toString(),
                    ) { v -> vm.settings { it.copy(mcpRelevance = v.toIntOrNull() ?: 24) } }
                    RowDivider()
                    ChoiceRow(
                        Icons.Rounded.Tune, "Batas waktu tool MCP",
                        "Satu panggilan tool REA/Ghidra bisa 1–4 menit, jadi minimal 5 menit. Bridge mengirim ping tiap 15 dtk.",
                        listOf("300" to "5 mnt", "600" to "10 mnt", "900" to "15 mnt", "1800" to "30 mnt", "3600" to "60 mnt"),
                        s.mcpTimeoutSec.toString(),
                    ) { v ->
                        vm.settings { it.copy(mcpTimeoutSec = (v.toIntOrNull() ?: DEFAULT_MCP_TIMEOUT_SEC).coerceAtLeast(MIN_MCP_TIMEOUT_SEC)) }
                    }
                    RowDivider()
                    ChoiceRow(
                        Icons.Rounded.Tune, "Mode tool REA / Ghidra",
                        "Compact = tool Reverse Engineering esensial (hemat token). Full = seluruh 280+ tool REA.",
                        listOf(TOOL_MODE_COMPACT to "Compact", TOOL_MODE_FULL to "Full"),
                        if (s.reaToolMode == TOOL_MODE_FULL) TOOL_MODE_FULL else TOOL_MODE_COMPACT,
                    ) { v -> vm.setReaToolMode(v) }
                    RowDivider()
                    SwitchRow(
                        "Panduan Reverse Engineering",
                        "Sisipkan alur APK → .so → Ghidra → close_binary ke system prompt saat tool REA tersedia.",
                        s.reBuiltinSkill, Icons.Rounded.Psychology,
                    ) { v -> vm.settings { it.copy(reBuiltinSkill = v) } }
                }
            }
        }

        // ------------------------------------------------ izin
        item(key = "t-perm") { SectionTitle("Izin & keamanan", Icons.Rounded.Security) }
        item(key = "perm") {
            NxCard {
                Column {
                    SwitchRow(
                        "Auto izinkan semua",
                        "Aktif = semua tool jalan tanpa konfirmasi. Mati = selalu tanya sebelum menulis, menghapus, atau shell.",
                        s.autoAllowAll, Icons.Rounded.Bolt,
                    ) { v -> vm.settings { it.copy(autoAllowAll = v) } }
                    RowDivider()
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconBadge(Icons.Rounded.Folder)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Akses semua file", style = MaterialTheme.typography.titleSmall)
                            Text(
                                if (accessOk) "Diizinkan — tool bisa membaca/menulis folder proyek di mana saja."
                                else "Belum diizinkan — tool hanya bisa menyentuh folder privat aplikasi.",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (accessOk) cs.onSurfaceVariant else cs.error,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = {
                                FileAccess.openSettings(ctx)
                                accessOk = hasAllFilesAccess()
                            },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier.height(36.dp),
                        ) { Text(if (accessOk) "Atur" else "Izinkan") }
                    }
                }
            }
        }
        item(key = "rules") {
            NxCard {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Rounded.Shield)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Permission rules", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Cocokkan nama tool (boleh wildcard *). Prioritas: deny > ask > allow.",
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant,
                            )
                        }
                    }
                    if (data.rules.isEmpty()) {
                        Text("Belum ada rule.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    }
                    data.rules.forEach { r ->
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(cs.surfaceContainerHighest.copy(alpha = 0.5f))
                                .padding(start = 12.dp, top = 4.dp, bottom = 10.dp, end = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    r.pattern,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold),
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Switch(checked = r.enabled, onCheckedChange = { vm.updateRule(r.copy(enabled = it)) })
                                IconButton(onClick = { vm.deleteRule(r.id) }, modifier = Modifier.size(40.dp)) {
                                    Icon(Icons.Rounded.Delete, "Hapus", tint = cs.error, modifier = Modifier.size(20.dp))
                                }
                            }
                            SegmentedChoice(
                                listOf("allow" to "Allow", "ask" to "Ask", "deny" to "Deny"),
                                r.action,
                                modifier = Modifier.padding(end = 8.dp),
                            ) { vm.updateRule(r.copy(action = it)) }
                        }
                    }
                    FilledTonalButton(onClick = { addRule = true }, shape = RoundedCornerShape(14.dp)) {
                        Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Tambah rule")
                    }
                }
            }
        }

        // ------------------------------------------------ custom commands
        item(key = "t-cmd") { SectionTitle("Perintah cepat", Icons.Rounded.Terminal) }
        item(key = "cmd") {
            NxCard {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Ketik /nama di kolom chat untuk menjalankan prompt siap pakai. Sisa teks setelah nama ditambahkan sebagai permintaan tambahan.",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                    if (data.commands.isEmpty()) {
                        Text("Belum ada command.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    }
                    data.commands.forEach { c ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(cs.surfaceContainerHighest.copy(alpha = 0.5f))
                                .padding(start = 12.dp, top = 4.dp, bottom = 4.dp, end = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    c.name,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (c.description.isNotBlank()) {
                                    Text(
                                        c.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = cs.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Switch(checked = c.enabled, onCheckedChange = { vm.toggleCommand(c.id, it) })
                            IconButton(onClick = { editCommand = c }, modifier = Modifier.size(40.dp)) {
                                Icon(Icons.Rounded.Edit, "Edit command", modifier = Modifier.size(20.dp))
                            }
                            IconButton(onClick = { vm.deleteCommand(c.id) }, modifier = Modifier.size(40.dp)) {
                                Icon(Icons.Rounded.Delete, "Hapus command", tint = cs.error, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { newCommand = true }, shape = RoundedCornerShape(14.dp)) {
                            Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Tambah")
                        }
                        OutlinedButton(onClick = { vm.resetCommands() }, shape = RoundedCornerShape(14.dp)) { Text("Reset bawaan") }
                    }
                }
            }
        }

        // ------------------------------------------------ background & voice
        item(key = "t-bg") { SectionTitle("Latar belakang & suara", Icons.Rounded.Mic) }
        item(key = "bg") {
            NxCard {
                Column {
                    SwitchRow(
                        "Background work",
                        "Agen tetap bekerja saat aplikasi ditutup/di latar belakang (foreground service + notifikasi).",
                        s.backgroundWork, Icons.Rounded.Sync,
                    ) { v -> vm.settings { it.copy(backgroundWork = v) } }
                    RowDivider()
                    SwitchRow(
                        "Tahan CPU & Wi-Fi saat tool berjalan",
                        "WakeLock + WifiLock ringan selama tool (mis. dekompilasi Ghidra) berjalan agar koneksi localhost ke Termux tidak diputus Android.",
                        s.keepAwakeOnTools, Icons.Rounded.Sync,
                    ) { v -> vm.settings { it.copy(keepAwakeOnTools = v) } }
                    RowDivider()
                    SwitchRow(
                        "Voice input",
                        "Tampilkan tombol mikrofon untuk mendikte pesan (speech-to-text).",
                        s.voiceEnabled, Icons.Rounded.Mic,
                    ) { v -> vm.settings { it.copy(voiceEnabled = v) } }
                    RowDivider()
                    SwitchRow(
                        "Bacakan jawaban",
                        "Jawaban agen dibacakan otomatis. Berhenti lalu putar lagi akan melanjutkan dari posisi terakhir.",
                        s.voiceReply, Icons.Rounded.VolumeUp,
                    ) { v -> vm.settings { it.copy(voiceReply = v) } }
                }
            }
        }

        // ------------------------------------------------ data
        item(key = "t-data") { SectionTitle("Data", Icons.Rounded.Lock) }
        item(key = "data") {
            NxCard {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StatBox("Sesi", data.sessions.size.toString(), Modifier.weight(1f))
                        StatBox("Provider", data.providers.size.toString(), Modifier.weight(1f))
                        StatBox("MCP", data.mcpServers.size.toString(), Modifier.weight(1f))
                        StatBox("Skill", data.skills.size.toString(), Modifier.weight(1f))
                    }
                    Text(
                        "Semua data (termasuk API key) disimpan lokal di penyimpanan privat aplikasi.",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                    OutlinedButton(onClick = { confirmClear = true }, shape = RoundedCornerShape(14.dp)) {
                        Icon(Icons.Rounded.Delete, null, Modifier.size(18.dp), tint = cs.error)
                        Spacer(Modifier.width(8.dp))
                        Text("Hapus semua sesi", color = cs.error)
                    }
                }
            }
        }
        item(key = "about") {
            Text(
                "Nexus Agent · Kotlin + Jetpack Compose",
                style = MaterialTheme.typography.labelSmall,
                color = cs.outline,
                modifier = Modifier.padding(top = 4.dp, start = 4.dp),
            )
        }
    }

    if (addRule) {
        var pattern by remember { mutableStateOf("") }
        var action by remember { mutableStateOf("ask") }
        val toolKeys = remember(data.mcpServers) { ToolRegistry.build(data, ctx, session = null, query = "").map { it.key } }
        NxSheet(
            onDismiss = { addRule = false },
            title = "Tambah permission rule",
            subtitle = "Atur izin per nama tool",
            icon = Icons.Rounded.Shield,
            footer = {
                Button(
                    enabled = pattern.isNotBlank(),
                    onClick = { vm.addRule(pattern, action); addRule = false },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(18.dp),
                ) { Text("Tambah rule", fontWeight = FontWeight.Bold) }
            },
        ) {
            NxTextField(pattern, { pattern = it }, "Pola nama tool", placeholder = "mis. workspace_* atau REA__*", mono = true)
            SegmentedChoice(listOf("allow" to "Allow", "ask" to "Ask", "deny" to "Deny"), action) { action = it }
            Text("Tool tersedia (ketuk untuk memakai)", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
            FlowChips(toolKeys.take(40), onClick = { pattern = it })
        }
    }

    if (editPrompt) {
        var text by remember { mutableStateOf(s.systemPrompt) }
        NxSheet(
            onDismiss = { editPrompt = false },
            title = "System prompt",
            subtitle = "Instruksi dasar agen",
            icon = Icons.Rounded.Edit,
            footer = {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { text = DEFAULT_SYSTEM_PROMPT },
                        modifier = Modifier.weight(1f).height(52.dp),
                        shape = RoundedCornerShape(18.dp),
                    ) { Text("Reset") }
                    Button(
                        onClick = { vm.settings { it.copy(systemPrompt = text) }; editPrompt = false },
                        modifier = Modifier.weight(1.5f).height(52.dp),
                        shape = RoundedCornerShape(18.dp),
                    ) { Text("Simpan", fontWeight = FontWeight.Bold) }
                }
            },
        ) {
            NxTextField(text, { text = it }, "Instruksi dasar agen", singleLine = false, minLines = 8, maxLines = 16)
        }
    }

    if (newCommand) {
        CommandSheet(initial = null, onDismiss = { newCommand = false }) { c ->
            vm.saveCommand(c)
            newCommand = false
        }
    }
    editCommand?.let { c ->
        CommandSheet(initial = c, onDismiss = { editCommand = null }) { updated ->
            vm.saveCommand(updated)
            editCommand = null
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Hapus semua sesi?") },
            text = { Text("Seluruh riwayat percakapan akan dihapus permanen.") },
            confirmButton = {
                TextButton(onClick = { vm.clearAllSessions(); confirmClear = false }) { Text("Hapus", color = cs.error) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Batal") } },
        )
    }
}

// ------------------------------------------------------------------ komponen pengaturan

@Composable
private fun RowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 64.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
    )
}

/** Baris pengaturan dengan pilihan segmented di bawah judul — selalu muat tanpa scroll. */
@Composable
private fun ChoiceRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    Column(Modifier.padding(horizontal = 14.dp, vertical = 11.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            IconBadge(icon)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        SegmentedChoice(options, selected, onSelect = onSelect)
    }
}

@Composable
private fun NavRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(icon)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun StatBox(label: String, value: String, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(cs.surfaceContainerHighest.copy(alpha = 0.5f))
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, style = MaterialTheme.typography.titleLarge, color = cs.primary)
        Text(label, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
    }
}

@Composable
private fun CommandSheet(initial: CustomCommand?, onDismiss: () -> Unit, onSave: (CustomCommand) -> Unit) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var description by remember { mutableStateOf(initial?.description ?: "") }
    var prompt by remember { mutableStateOf(initial?.prompt ?: "") }
    NxSheet(
        onDismiss = onDismiss,
        title = if (initial == null) "Tambah command" else "Edit command",
        subtitle = "Prompt siap pakai dari kolom chat",
        icon = Icons.Rounded.Terminal,
        footer = {
            Button(
                enabled = name.isNotBlank() && prompt.isNotBlank(),
                onClick = {
                    onSave(
                        (initial ?: CustomCommand()).copy(
                            name = name.trim(),
                            description = description.trim(),
                            prompt = prompt.trim(),
                        ),
                    )
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(18.dp),
            ) { Text("Simpan command", fontWeight = FontWeight.Bold) }
        },
    ) {
        NxTextField(name, { name = it }, "Nama command", placeholder = "/contoh", mono = true)
        NxTextField(description, { description = it }, "Deskripsi singkat", placeholder = "Muncul di saran saat mengetik /")
        NxTextField(
            prompt, { prompt = it }, "Prompt",
            placeholder = "Instruksi yang dikirim ke agen",
            singleLine = false, minLines = 4, maxLines = 10,
        )
        Text(
            "Nama otomatis diawali '/' dan ditulis huruf kecil tanpa spasi.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
