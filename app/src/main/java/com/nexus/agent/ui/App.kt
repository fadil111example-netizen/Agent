package com.nexus.agent.ui

import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Code
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.nexus.agent.studio.ApkLab
import com.nexus.agent.ui.studio.ApkDetailScreen
import com.nexus.agent.ui.studio.ApkListScreen
import com.nexus.agent.ui.studio.StudioScreen
import com.nexus.agent.ui.studio.ToolchainScreen
import com.nexus.agent.ui.studio.WorkspaceScreen
import java.io.File
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.nexus.agent.Graph
import com.nexus.agent.agent.ApprovalResult
import com.nexus.agent.voice.SpeakState

private data class TabItem(val label: String, val icon: ImageVector)

private val Tabs = listOf(
    TabItem("Agen", Icons.Rounded.ChatBubble),
    TabItem("Studio", Icons.Rounded.Code),
    TabItem("APK", Icons.Rounded.Android),
    TabItem("Hub", Icons.Rounded.Hub),
    TabItem("Atur", Icons.Rounded.Settings),
)

private val NavHeight = 64.dp
private val NavMargin = 10.dp

@Composable
fun NexusRoot(vm: AppViewModel) {
    val data by vm.data.collectAsState()
    var splash by remember { mutableStateOf(!SplashGate.done) }
    NexusTheme(data.settings.palette, data.settings.darkMode, lightIconsOverride = splash) {
        Crossfade(
            targetState = splash,
            animationSpec = tween(380),
            label = "splash",
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) { showSplash ->
            if (showSplash) {
                SplashScreen(onFinished = {
                    SplashGate.done = true
                    splash = false
                })
            } else {
                AppContent(vm)
            }
        }
    }
}

@Composable
private fun AppContent(vm: AppViewModel) {
    val nav = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.events.collect { snackbar.showSnackbar(it) } }

    // APK yang dibuka lewat "Buka dengan…" langsung ditampilkan.
    val pendingApk by ApkLab.pending.collectAsState()
    LaunchedEffect(pendingApk) {
        val p = pendingApk ?: return@LaunchedEffect
        ApkLab.pending.value = null
        nav.navigate("apk/${Uri.encode(p)}") { launchSingleTop = true }
    }

    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .auroraBackground(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary),
    ) {
        NavHost(
            navController = nav,
            startDestination = "main",
            enterTransition = { slideInHorizontally(tween(240)) { it / 8 } + fadeIn(tween(240)) },
            exitTransition = { fadeOut(tween(140)) },
            popEnterTransition = { fadeIn(tween(200)) },
            popExitTransition = { slideOutHorizontally(tween(220)) { it / 8 } + fadeOut(tween(180)) },
        ) {
            composable("main") {
                MainTabs(
                    vm,
                    onOpenChat = { nav.navigate("chat/$it") },
                    onOpenWorkspace = { nav.navigate("workspace/${Uri.encode(it.absolutePath)}") },
                    onOpenApk = { nav.navigate("apk/${Uri.encode(it.absolutePath)}") },
                    onToolchain = { nav.navigate("toolchain") },
                )
            }
            composable("toolchain") {
                ToolchainScreen(onBack = { nav.popBackStack() }, onMessage = vm::toast)
            }
            composable("workspace/{path}", arguments = listOf(navArgument("path") { type = NavType.StringType })) { entry ->
                WorkspaceScreen(
                    rootPath = entry.arguments?.getString("path").orEmpty(),
                    app = vm,
                    onOpenChat = { nav.navigate("chat/$it") },
                    onBack = { nav.popBackStack() },
                    onMessage = vm::toast,
                    onAskAi = { project, prompt ->
                        val id = vm.askAboutProject(project, prompt)
                        nav.navigate("chat/$id")
                    },
                )
            }
            composable("apk/{path}", arguments = listOf(navArgument("path") { type = NavType.StringType })) { entry ->
                ApkDetailScreen(
                    path = entry.arguments?.getString("path").orEmpty(),
                    onBack = { nav.popBackStack() },
                    onWorkspace = { nav.navigate("workspace/${Uri.encode(it.absolutePath)}") },
                    onToolchain = { nav.navigate("toolchain") },
                    onMessage = vm::toast,
                )
            }
            composable(
                "chat/{id}",
                arguments = listOf(navArgument("id") { type = NavType.StringType }),
            ) { entry ->
                val id = entry.arguments?.getString("id").orEmpty()
                ChatScreen(vm, id, onBack = { nav.popBackStack() })
            }
        }
        // Snackbar di atas layar: tidak pernah menutupi navigasi bawah maupun kolom chat.
        SnackbarHost(
            snackbar,
            Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 8.dp),
        ) { data ->
            Snackbar(
                data,
                shape = RoundedCornerShape(16.dp),
                containerColor = MaterialTheme.colorScheme.inverseSurface,
                contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            )
        }
        ApprovalSheet(vm)
    }
    }
}

@Composable
private fun MainTabs(
    vm: AppViewModel,
    onOpenChat: (String) -> Unit,
    onOpenWorkspace: (File) -> Unit,
    onOpenApk: (File) -> Unit,
    onToolchain: () -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var hub by rememberSaveable { mutableStateOf("provider") }
    val studioState = rememberLazyListState()
    val apkState = rememberLazyListState()
    // Posisi scroll tiap tab dipertahankan saat berpindah tab (tidak lompat ke atas).
    val sessionsState = rememberLazyListState()
    val providersState = rememberLazyListState()
    val mcpState = rememberLazyListState()
    val skillsState = rememberLazyListState()
    val settingsState = rememberLazyListState()

    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bottomSpace: Dp = navInset + NavHeight + NavMargin * 2
    val pad = PaddingValues(top = top, bottom = bottomSpace)

    val speaker = Graph.speaker
    val speakState by speaker.state.collectAsState()
    val speakProgress by speaker.progress.collectAsState()
    val speakText by speaker.text.collectAsState()

    Box(Modifier.fillMaxSize()) {
        Crossfade(targetState = tab, animationSpec = tween(220), label = "tabs") { t ->
            when (t) {
                0 -> SessionsScreen(vm, pad, onOpenChat, sessionsState, onNavigateTab = { old ->
                    // Indeks lama dari layar Sesi: 1 Provider, 2 MCP, 3 Skill, 4 Atur.
                    when (old) {
                        1 -> { hub = "provider"; tab = 3 }
                        2 -> { hub = "mcp"; tab = 3 }
                        3 -> { hub = "skill"; tab = 3 }
                        else -> tab = 4
                    }
                })
                1 -> StudioScreen(pad, studioState, onOpenWorkspace, onToolchain, vm::toast)
                2 -> ApkListScreen(pad, apkState, onOpenApk, vm::toast)
                3 -> Box(Modifier.fillMaxSize()) {
                    val hubPad = PaddingValues(top = top + 52.dp, bottom = bottomSpace)
                    when (hub) {
                        "mcp" -> McpScreen(vm, hubPad, mcpState)
                        "skill" -> SkillsScreen(vm, hubPad, skillsState)
                        else -> ProvidersScreen(vm, hubPad, providersState)
                    }
                    SegmentedChoice(
                        listOf("provider" to "Provider", "mcp" to "MCP", "skill" to "Skill"),
                        hub,
                        Modifier
                            .background(MaterialTheme.colorScheme.background)
                            .padding(top = top + 6.dp, start = 14.dp, end = 14.dp, bottom = 4.dp),
                    ) { hub = it }
                }
                else -> SettingsScreen(vm, pad, settingsState)
            }
        }

        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (speakState != SpeakState.IDLE) {
                VoiceMiniPlayer(
                    state = speakState,
                    progress = speakProgress,
                    text = speakText,
                    onPause = { speaker.pause() },
                    onResume = { speaker.resume() },
                    onStop = { speaker.stop() },
                    onRestart = { speaker.restart() },
                    modifier = Modifier.padding(horizontal = 14.dp),
                )
            }
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { FloatingNavBar(tab) { tab = it } }
            Box(Modifier.height(navInset + NavMargin))
        }
    }
}

/** Navigasi bawah mengambang: kapsul kaca dengan pil gradasi yang meluncur ke tab aktif. */
@Composable
private fun FloatingNavBar(selected: Int, onSelect: (Int) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    Surface(
        shape = RoundedCornerShape(30.dp),
        color = cs.surfaceContainerHigh.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, Brush.horizontalGradient(listOf(cs.primary.copy(0.45f), cs.outlineVariant, cs.secondary.copy(0.45f)))),
        shadowElevation = 16.dp,
        modifier = Modifier
            .padding(horizontal = 14.dp)
            .widthIn(max = 520.dp)
            .fillMaxWidth()
            .height(NavHeight),
    ) {
        BoxWithConstraints(Modifier.padding(6.dp)) {
            val item = maxWidth / Tabs.size
            val x by animateDpAsState(item * selected, spring(dampingRatio = 0.72f, stiffness = 420f), label = "nav")
            Box(
                Modifier
                    .offset { IntOffset(x.roundToPx(), 0) }
                    .width(item)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(24.dp))
                    .background(brandBrush()),
            )
            Row(Modifier.fillMaxSize()) {
                Tabs.forEachIndexed { i, t ->
                    val tint by animateColorAsState(if (i == selected) cs.onPrimary else cs.onSurfaceVariant, label = "tint")
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) {
                                if (i != selected) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(i)
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(t.icon, t.label, tint = tint, modifier = Modifier.size(22.dp))
                        Text(
                            t.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (i == selected) FontWeight.Bold else FontWeight.Medium,
                            color = tint,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

/** Permintaan izin tool dari agen, sebagai lembar bawah yang ringkas. */
@Composable
private fun ApprovalSheet(vm: AppViewModel) {
    val req by vm.approval.collectAsState()
    val r = req ?: return
    val cs = MaterialTheme.colorScheme
    val outside = r.outsideFolder
    NxSheet(
        onDismiss = { vm.resolveApproval(ApprovalResult.DENY) },
        title = if (outside) "Akses di luar folder proyek?" else "Izinkan tool ini?",
        subtitle = if (outside) "Agen ingin menyentuh path di luar folder sesi" else "Agen meminta izin untuk menjalankan tool",
        icon = Icons.Rounded.Shield,
        footer = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { vm.resolveApproval(ApprovalResult.DENY) },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = RoundedCornerShape(16.dp),
                    ) { Text("Tolak") }
                    Button(
                        onClick = { vm.resolveApproval(ApprovalResult.ALLOW_ONCE) },
                        modifier = Modifier.weight(1.4f).heightIn(min = 48.dp),
                        shape = RoundedCornerShape(16.dp),
                    ) { Text("Izinkan sekali", fontWeight = FontWeight.Bold) }
                }
                TextButton(
                    onClick = { vm.resolveApproval(ApprovalResult.ALWAYS) },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (outside) "Izinkan folder ini untuk sesi ini" else "Selalu izinkan di sesi ini") }
            }
        },
    ) {
        if (outside) {
            Text(
                r.target.ifBlank { "?" },
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                color = cs.tertiary,
            )
        } else {
            Text(
                r.tool.key,
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
                color = cs.primary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Tag("Sumber: ${r.tool.source}")
                Tag(
                    when (r.tool.category) {
                        "shell" -> "menjalankan perintah"
                        "tulis" -> "mengubah file"
                        "jaringan" -> "akses jaringan"
                        "mcp" -> "tool MCP"
                        else -> "membaca"
                    },
                    container = cs.primaryContainer,
                    content = cs.primary,
                )
            }
        }
        if (r.reason.isNotBlank()) {
            Text(r.reason, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        }
        if (r.tool.description.isNotBlank() && !outside) {
            Text(r.tool.description.take(200), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        }
        Text("Argumen", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 170.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(cs.surfaceContainerHighest.copy(alpha = 0.7f))
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
        ) {
            Text(
                r.args.ifBlank { "{}" },
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            )
        }
        Text(
            "Tip: aktifkan \"Auto izinkan semua\" di Pengaturan bila tidak ingin ditanya terus.",
            style = MaterialTheme.typography.labelSmall,
            color = cs.outline,
        )
    }
}

/** Dua pendar lembut di sudut layar; murah digambar karena hanya gradasi radial. */
private fun Modifier.auroraBackground(a: Color, b: Color): Modifier = drawBehind {
    val r = size.width * 0.95f
    if (r <= 0f) return@drawBehind
    drawCircle(Brush.radialGradient(listOf(a.copy(alpha = 0.13f), Color.Transparent), Offset(0f, 0f), r), r, Offset(0f, 0f))
    val c = Offset(size.width, size.height * 0.72f)
    drawCircle(Brush.radialGradient(listOf(b.copy(alpha = 0.09f), Color.Transparent), c, r), r, c)
}
