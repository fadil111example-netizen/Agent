package com.nexus.agent.ui

import android.os.Environment
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexus.agent.data.hasAllFilesAccess
import java.io.File

/** Folder yang umum dipakai sebagai proyek di perangkat Android. */
fun commonProjectDirs(): List<File> {
    val ext = Environment.getExternalStorageDirectory()
    val candidates = listOf(
        File(ext, "ruangkerja"),
        File(ext, "Documents"),
        File(ext, "Download"),
        File(ext, "Projects"),
        File(ext, "Android"),
        ext,
    )
    return candidates.filter { it.isDirectory }.distinctBy { it.absolutePath }
}

/**
 * Pemilih folder berbentuk lembar bawah: menelusuri folder di penyimpanan perangkat,
 * dengan pintasan ke folder umum dan tombol naik satu tingkat.
 */
@Composable
fun FolderPickerDialog(
    initial: String,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
    onRequestAccess: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val start = remember(initial) {
        val f = initial.trim().let { if (it.isEmpty()) null else File(it) }
        when {
            f != null && f.isDirectory -> f
            else -> commonProjectDirs().firstOrNull() ?: Environment.getExternalStorageDirectory()
        }
    }
    var current by remember { mutableStateOf(start) }
    val canAccess = hasAllFilesAccess()
    val shortcuts = remember { commonProjectDirs() }
    val dirs = remember(current) {
        runCatching {
            current.listFiles()?.filter { it.isDirectory && !it.name.startsWith(".") }
                ?.sortedBy { it.name.lowercase() } ?: emptyList()
        }.getOrDefault(emptyList())
    }

    NxSheet(
        onDismiss = onDismiss,
        title = "Pilih folder",
        subtitle = "Telusuri penyimpanan perangkat",
        icon = Icons.Rounded.FolderOpen,
        footer = {
            Button(
                onClick = { onPick(current.absolutePath) },
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(16.dp),
            ) {
                Icon(Icons.Rounded.FolderOpen, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Pilih folder ini", fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
            }
        },
    ) {
        if (!canAccess) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(cs.errorContainer)
                    .padding(12.dp),
            ) {
                Text(
                    "Akses semua file belum aktif. Sebagian folder mungkin tidak terlihat sampai izin diberikan.",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onErrorContainer,
                )
                TextButton(onClick = onRequestAccess) { Text("Beri izin akses semua file") }
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(cs.surfaceContainerHighest.copy(alpha = 0.7f))
                .padding(start = 4.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { current.parentFile?.let { current = it } }, enabled = current.parentFile != null) {
                Icon(Icons.Rounded.ArrowUpward, "Naik")
            }
            Text(
                current.absolutePath,
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        if (shortcuts.isNotEmpty()) {
            FlowChips(shortcuts.map { it.name }.distinct(), onClick = { name ->
                shortcuts.firstOrNull { it.name == name }?.let { current = it }
            })
        }
        if (dirs.isEmpty()) {
            Text(
                "Tidak ada sub-folder (atau folder tidak dapat dibaca).",
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                dirs.take(300).forEach { d ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { current = d }
                            .padding(horizontal = 8.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.Folder, null, tint = cs.primary, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(d.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
