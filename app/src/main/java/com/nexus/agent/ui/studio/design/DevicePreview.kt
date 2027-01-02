package com.nexus.agent.ui.studio.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexus.agent.studio.template.PreviewKind

private val Screen = Color(0xFFF6F7FB)
private val Ink = Color(0xFFB9BECB)
private val Soft = Color(0xFFDDE0E9)

@Composable
private fun Bar(width: Dp, height: Dp = 4.dp, color: Color = Ink) {
    Box(Modifier.width(width).height(height).clip(RoundedCornerShape(2.dp)).background(color))
}

@Composable
private fun Dot(size: Dp, color: Color = Ink) {
    Box(Modifier.size(size).clip(CircleShape).background(color))
}

@Composable
private fun AppBar(accent: Color, leading: Boolean = false) {
    Row(Modifier.fillMaxWidth().height(20.dp).background(accent).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (leading) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) { repeat(3) { Bar(8.dp, 1.5.dp, Color.White) } }
            Box(Modifier.width(6.dp))
        }
        Bar(34.dp, 4.dp, Color.White)
    }
}

@Composable
private fun Rows(count: Int, accent: Color, trailingSwitch: Boolean = false, avatar: Boolean = true) {
    repeat(count) { i ->
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (avatar) {
                Dot(10.dp, Soft)
                Box(Modifier.width(5.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Bar(if (i % 2 == 0) 40.dp else 32.dp)
                Bar(if (i % 2 == 0) 28.dp else 36.dp, 3.dp, Soft)
            }
            if (trailingSwitch) {
                Box(Modifier.width(14.dp).height(8.dp).clip(CircleShape).background(if (i == 0) accent else Soft))
            }
        }
    }
}

@Composable
private fun ColumnScope.Center(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.weight(1f).fillMaxWidth().padding(horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        content = content,
    )
}

@Composable
private fun Pill(accent: Color, width: Dp = 44.dp) {
    Box(Modifier.width(width).height(12.dp).clip(CircleShape).background(accent))
}

@Composable
private fun InputBox() {
    Box(Modifier.fillMaxWidth().height(13.dp).border(1.dp, Ink, RoundedCornerShape(3.dp)))
}

@Composable
private fun Terminal(lines: List<String>) {
    Column(Modifier.fillMaxSize().background(Color(0xFF101216)).padding(6.dp)) {
        lines.forEach { Text(it, color = Color(0xFF8FD69F), fontSize = 7.sp, lineHeight = 10.sp, fontFamily = FontFamily.Monospace, maxLines = 1) }
    }
}

/** Layar HP mini yang digambar dengan Compose sesuai jenis template. */
@Composable
fun PhonePreview(kind: PreviewKind, label: String, width: Dp = 92.dp) {
    val c = Sx.colors
    val accent = c.accent
    Column(
        Modifier.width(width).height(width * 1.72f).clip(RoundedCornerShape(12.dp))
            .border(2.dp, if (c.dark) Color(0xFF4A505C) else Color(0xFF9AA0AD), RoundedCornerShape(12.dp))
            .background(Screen).padding(2.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(7.dp), contentAlignment = Alignment.Center) { Bar(18.dp, 3.dp, Color(0xFF6C7180)) }
        when (kind) {
            PreviewKind.NONE -> Center { Box(Modifier.size(34.dp).border(1.dp, Ink, RoundedCornerShape(6.dp))) }
            PreviewKind.EMPTY -> Center { Bar(46.dp, 6.dp); Pill(accent) }
            PreviewKind.VIEWS -> { AppBar(accent); Center { Bar(50.dp); Bar(36.dp, 4.dp, Soft) } }
            PreviewKind.BOTTOM_NAV -> {
                Center { Bar(40.dp, 6.dp) }
                Row(Modifier.fillMaxWidth().height(22.dp).background(Soft), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    Dot(9.dp, accent); Dot(9.dp); Dot(9.dp)
                }
            }
            PreviewKind.DRAWER -> Row(Modifier.weight(1f).fillMaxWidth()) {
                Column(Modifier.fillMaxHeight().width(width * 0.62f).background(Color.White)) {
                    Box(Modifier.fillMaxWidth().height(26.dp).background(accent))
                    Rows(4, accent)
                }
                Box(Modifier.fillMaxSize().background(Color(0x66000000)))
            }
            PreviewKind.TABS -> {
                AppBar(accent)
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    repeat(3) { i ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Bar(18.dp, 4.dp, if (i == 0) accent else Ink)
                            Bar(22.dp, 2.dp, if (i == 0) accent else Color.Transparent)
                        }
                    }
                }
                Center { Bar(40.dp, 6.dp, Soft) }
            }
            PreviewKind.SETTINGS -> { AppBar(accent); Rows(5, accent, trailingSwitch = true, avatar = false) }
            PreviewKind.LOGIN -> Center { Dot(22.dp, Soft); InputBox(); InputBox(); Pill(accent, 60.dp) }
            PreviewKind.LIST_DETAIL -> { AppBar(accent); Rows(5, accent) }
            PreviewKind.MVVM -> Center { Bar(30.dp, 14.dp, Soft); Pill(accent); Bar(26.dp) }
            PreviewKind.ROOM -> { AppBar(accent); Column(Modifier.padding(6.dp)) { InputBox() }; Pill(accent, 30.dp); Rows(3, accent, avatar = false) }
            PreviewKind.NETWORK -> {
                AppBar(accent)
                Box(Modifier.fillMaxWidth().padding(4.dp), contentAlignment = Alignment.Center) { Box(Modifier.size(12.dp).border(2.dp, accent, CircleShape)) }
                Rows(4, accent)
            }
            PreviewKind.MODULES -> Center {
                Box(Modifier.width(52.dp).height(26.dp).clip(RoundedCornerShape(4.dp)).background(accent))
                Bar(2.dp, 10.dp)
                Box(Modifier.width(52.dp).height(26.dp).clip(RoundedCornerShape(4.dp)).background(Soft))
            }
            PreviewKind.LIBRARY -> Center {
                Text("{ }", color = accent, fontSize = 22.sp, fontFamily = FontFamily.Monospace)
                Bar(40.dp); Bar(30.dp, 4.dp, Soft)
            }
            PreviewKind.NATIVE -> { AppBar(accent); Center { Text("C++", color = accent, fontSize = 20.sp, fontFamily = FontFamily.Monospace); Bar(40.dp) } }
            PreviewKind.CONSOLE -> Terminal(listOf("$ run $label", "Halo!", "> _"))
            PreviewKind.WEB -> {
                Box(Modifier.fillMaxWidth().padding(4.dp).height(10.dp).clip(CircleShape).background(Soft))
                Center { Bar(52.dp, 7.dp); Bar(44.dp, 4.dp, Soft); Pill(accent, 34.dp) }
            }
        }
    }
}
