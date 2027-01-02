package com.nexus.agent.ui.studio.design

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector

data class FileVisual(val icon: ImageVector, val color: Color)

/** Ikon berwarna per jenis berkas, dipakai tree, tab, dan daftar berkas terakhir. */
fun fileVisual(name: String, isDir: Boolean = false): FileVisual {
    if (isDir) return FileVisual(Icons.Rounded.Folder, Color(0xFF8C9BB5))
    val n = name.lowercase()
    val ext = n.substringAfterLast('.', "")
    return when {
        n == "androidmanifest.xml" -> FileVisual(Icons.Rounded.Android, Color(0xFF57C27A))
        n.endsWith(".gradle.kts") || ext == "gradle" || ext == "toml" -> FileVisual(Icons.Rounded.Settings, Color(0xFF4FB6AC))
        ext == "kt" || ext == "kts" -> FileVisual(Icons.Rounded.Code, Color(0xFFA97BFF))
        ext == "java" -> FileVisual(Icons.Rounded.Coffee, Color(0xFFE08A3C))
        ext == "xml" || ext == "html" -> FileVisual(Icons.Rounded.Code, Color(0xFFE5704B))
        ext == "json" || ext == "yaml" || ext == "yml" -> FileVisual(Icons.Rounded.DataObject, Color(0xFFD7B84A))
        ext in setOf("c", "cpp", "cc", "h", "hpp", "so") || n == "cmakelists.txt" -> FileVisual(Icons.Rounded.Memory, Color(0xFF5C9CE6))
        ext in setOf("png", "jpg", "jpeg", "webp", "gif", "svg") -> FileVisual(Icons.Rounded.Image, Color(0xFF53B8C9))
        ext in setOf("sh", "py", "js", "ts", "mjs") -> FileVisual(Icons.Rounded.Terminal, Color(0xFF9CC15A))
        else -> FileVisual(Icons.Rounded.Description, Color(0xFF9298A5))
    }
}
