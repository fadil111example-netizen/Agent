package com.nexus.agent.ui.studio

import android.content.Intent
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nexus.agent.linux.LinuxEnv
import com.nexus.agent.linux.LinuxManager
import com.nexus.agent.studio.ApkLab
import com.nexus.agent.studio.BuildResult
import com.nexus.agent.studio.Builder
import com.nexus.agent.studio.Studio
import com.nexus.agent.studio.StudioStore
import com.nexus.agent.studio.core.Lang
import com.nexus.agent.studio.core.Search
import com.nexus.agent.studio.core.SearchOptions
import com.nexus.agent.terminal.TerminalActivity
import com.nexus.agent.ui.AppViewModel
import com.nexus.agent.ui.MarkdownText
import com.nexus.agent.ui.NxTextField
import com.nexus.agent.ui.brandBrush
import com.nexus.agent.ui.studio.editor.Shortcut
import com.nexus.agent.ui.studio.editor.replaceAllText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * WebView pratinjau yang dikunci: berkas proyek disajikan lewat origin semu, tanpa akses file://
 * maupun content://, dan tidak bisa keluar dari folder proyek (penting untuk proyek hasil clone).
 */
internal fun previewWebView(context: android.content.Context, root: File, page: File): WebView = WebView(context).apply {
    val host = "preview.nexus.invalid"
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
    settings.allowFileAccess = false
    settings.allowContentAccess = false
    webViewClient = object : WebViewClient() {
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            val url = request.url
            if (url.host != host) return null
            val file = File(root, url.path.orEmpty().trimStart('/'))
            val hidden = url.pathSegments.any { it.startsWith(".") }
            if (hidden || !file.isFile || !com.nexus.agent.studio.core.Paths.inside(root, file)) {
                return WebResourceResponse("text/plain", "utf-8", 404, "Not Found", emptyMap(), "".byteInputStream())
            }
            val mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase())
                ?: if (file.extension == "js" || file.extension == "mjs") "text/javascript" else "application/octet-stream"
            return WebResourceResponse(mime, "utf-8", file.inputStream())
        }

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = request.url.host != host
    }
    val path = com.nexus.agent.studio.core.Paths.relative(root, page).split('/').joinToString("/") { android.net.Uri.encode(it) }
    loadUrl("https://$host/$path")
}

@Composable
internal fun FindBar(vm: StudioViewModel, tab: EditorTab, onClose: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    var query by rememberSaveable { mutableStateOf("") }
    var replacement by rememberSaveable { mutableStateOf("") }
    var options by remember { mutableStateOf(SearchOptions()) }
    val matches = remember(query, options, tab, tab.version) {
        Search.pattern(query, options)?.let { Search.matches(tab.content.toString(), it) }.orEmpty()
    }
    var index by remember(query, options, tab) { mutableIntStateOf(-1) }

    fun jump(forward: Boolean) {
        if (matches.isEmpty()) return
        index = if (forward) {
            matches.indexOfFirst { it.first >= vm.editor.endOffset() }.let { if (it < 0) 0 else it }
        } else {
            matches.indexOfLast { it.last < vm.editor.offset() }.let { if (it < 0) matches.lastIndex else it }
        }
        vm.editor.select(matches[index].first, matches[index].last + 1)
    }

    Column(Modifier.fillMaxWidth().background(cs.surfaceContainerLow).padding(horizontal = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            NxTextField(query, { query = it }, "Cari", Modifier.weight(1f))
            Text(
                if (query.isEmpty()) "" else if (Search.pattern(query, options) == null) "regex?" else "${index + 1}/${matches.size}",
                Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.labelMedium,
            )
            IconButton(onClick = { jump(false) }) { Icon(Icons.Rounded.KeyboardArrowUp, "Sebelumnya") }
            IconButton(onClick = { jump(true) }) { Icon(Icons.Rounded.KeyboardArrowDown, "Berikutnya") }
            IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Tutup pencarian") }
        }
        NxTextField(replacement, { replacement = it }, "Ganti dengan")
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(options.matchCase, { options = options.copy(matchCase = !options.matchCase) }, { Text("Aa") }, Modifier.padding(end = 4.dp))
            FilterChip(options.wholeWord, { options = options.copy(wholeWord = !options.wholeWord) }, { Text("Kata") }, Modifier.padding(end = 4.dp))
            FilterChip(options.regex, { options = options.copy(regex = !options.regex) }, { Text(".*") })
            TextButton(enabled = matches.isNotEmpty(), onClick = {
                val regex = Search.pattern(query, options) ?: return@TextButton
                val selected = vm.editor.selectedText()
                if (selected.isNotEmpty() && regex.matches(selected)) {
                    runCatching { Search.replaceAll(selected, regex, replacement, options).first }
                        .onSuccess { vm.editor.insert(it) }
                        .onFailure { vm.say(it.message ?: "Gagal") }
                }
                jump(true)
            }) { Text("Ganti") }
            TextButton(enabled = matches.isNotEmpty(), onClick = {
                val regex = Search.pattern(query, options) ?: return@TextButton
                runCatching { Search.replaceAll(tab.content.toString(), regex, replacement, options) }
                    .onSuccess { (text, count) ->
                        // Satu operasi pada buffer → satu kali urungkan.
                        tab.content.replaceAllText(text)
                        vm.say("$count diganti")
                    }
                    .onFailure { vm.say(it.message ?: "Gagal") }
            }) { Text("Ganti semua") }
        }
    }
}

@Composable
internal fun FullDialog(title: String, onClose: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize().padding(8.dp), shape = RoundedCornerShape(12.dp)) {
            Column {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Tutup") }
                }
                content()
            }
        }
    }
}
