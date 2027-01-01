package com.nexus.agent.ui.studio

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexus.agent.linux.LinuxManager
import com.nexus.agent.studio.BuildResult
import com.nexus.agent.studio.Builder
import com.nexus.agent.studio.Problem
import com.nexus.agent.ui.NxColors
import com.nexus.agent.ui.copyToClipboard
import java.io.File

/** Panel log tugas Linux (build, pemasangan, dekompilasi) dengan hasil terstruktur. */
@Composable
fun TaskConsole(
    modifier: Modifier = Modifier,
    logHeight: Dp = 180.dp,
    result: BuildResult? = null,
    onProblem: ((Problem) -> Unit)? = null,
    onFix: ((BuildResult) -> Unit)? = null,
    onMessage: (String) -> Unit = {},
    onClose: (() -> Unit)? = null,
) {
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    val log by LinuxManager.log.collectAsState()
    val busy by LinuxManager.busy.collectAsState()
    val progress by LinuxManager.progress.collectAsState()
    val list = rememberLazyListState()
    LaunchedEffect(log.size, log.lastOrNull()) { if (log.isNotEmpty()) list.scrollToItem(log.lastIndex) }

    Surface(modifier.fillMaxWidth(), color = cs.surfaceContainerLow, shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val title = busy ?: when {
                    result == null -> "Konsol"
                    result.success -> "✔ Sukses · ${result.seconds} dtk"
                    else -> "✖ Gagal · ${result.problems.count { !it.warning }} error"
                }
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    color = when {
                        busy != null || result == null -> cs.onSurface
                        result.success -> NxColors.Ok
                        else -> NxColors.Danger
                    },
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                if (busy != null) IconButton(onClick = { LinuxManager.cancel() }) { Icon(Icons.Rounded.Stop, "Batalkan", tint = NxColors.Danger) }
                IconButton(onClick = { copyToClipboard(ctx, log.joinToString("\n")); onMessage("Log disalin") }) { Icon(Icons.Rounded.ContentCopy, "Salin log") }
                if (onClose != null) IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Tutup konsol") }
            }
            if (busy != null) {
                if (progress > 0) LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
                else LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            if (result != null && busy == null) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    result.apks.forEach { path ->
                        Button(onClick = { Builder.installApk(File(path))?.let(onMessage) }) {
                            Icon(Icons.Rounded.InstallMobile, null)
                            Text("  Pasang ${File(path).name}")
                        }
                    }
                    if (!result.success && onFix != null) {
                        OutlinedButton(onClick = { onFix(result) }) {
                            Icon(Icons.Rounded.AutoAwesome, null)
                            Text("  Perbaiki dengan AI")
                        }
                    }
                }
                val problems = result.problems
                if (problems.isNotEmpty() && onProblem != null) {
                    LazyColumn(Modifier.heightIn(max = 110.dp)) {
                        items(problems.size) { i ->
                            val p = problems[i]
                            Text(
                                "${if (p.warning) "⚠" else "✖"} ${File(p.file).name}:${p.line}  ${p.message}",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (p.warning) NxColors.Warn else NxColors.Danger,
                                fontWeight = FontWeight.Medium,
                                maxLines = 2,
                                modifier = Modifier.fillMaxWidth().clickable { onProblem(p) }.padding(vertical = 5.dp),
                            )
                        }
                    }
                }
            }
            LazyColumn(
                state = list,
                modifier = Modifier.fillMaxWidth().heightIn(max = logHeight).background(cs.background, RoundedCornerShape(12.dp)).padding(8.dp),
            ) {
                if (log.isEmpty()) item { Text("Belum ada keluaran.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant) }
                items(log) { line ->
                    Text(line, fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp, color = cs.onSurfaceVariant)
                }
            }
        }
    }
}
