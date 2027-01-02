package com.nexus.agent.ui.studio.design

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Jarak, tinggi bilah, dan radius khusus Studio. */
object Sd {
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 24.dp

    val radiusS = 6.dp
    val radiusM = 8.dp
    val radiusL = 12.dp

    val topBar = 48.dp
    val topBarCompact = 40.dp
    val tab = 36.dp
    val toolStrip = 44.dp
    val rail = 48.dp
    val line = 1.dp

    const val ANIM = 180
}

/** Lapisan warna IDE: latar < panel < terangkat < menu. Aksen mengikuti tema aplikasi. */
data class StudioColors(
    val bg: Color,
    val panel: Color,
    val raised: Color,
    val overlay: Color,
    val line: Color,
    val text: Color,
    val dim: Color,
    val accent: Color,
    val onAccent: Color,
    val accentSoft: Color,
    val ok: Color,
    val warn: Color,
    val error: Color,
    val dark: Boolean,
)

private val Fallback = StudioColors(
    Color(0xFF131418), Color(0xFF191B20), Color(0xFF21242B), Color(0xFF2A2E37), Color(0xFF2E323B),
    Color(0xFFDFE1E6), Color(0xFF8D929E), Color(0xFF8CC4FF), Color.Black, Color(0xFF223043),
    Color(0xFF57C27A), Color(0xFFE3A53A), Color(0xFFE8625B), true,
)

val LocalStudioColors = staticCompositionLocalOf { Fallback }

object Sx {
    val colors: StudioColors
        @Composable @ReadOnlyComposable
        get() = LocalStudioColors.current

    val mono = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.5.sp, lineHeight = 16.sp)
}

private val StudioShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(Sd.radiusS),
    medium = RoundedCornerShape(Sd.radiusM),
    large = RoundedCornerShape(10.dp),
    extraLarge = RoundedCornerShape(Sd.radiusL),
)

private fun studioType(base: Typography) = base.copy(
    titleLarge = base.titleLarge.copy(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
    titleMedium = base.titleMedium.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = base.titleSmall.copy(fontSize = 13.5.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
    bodyMedium = base.bodyMedium.copy(fontSize = 13.sp, lineHeight = 19.sp),
    bodySmall = base.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = base.labelLarge.copy(fontSize = 12.5.sp, lineHeight = 16.sp),
    labelMedium = base.labelMedium.copy(fontSize = 11.5.sp, lineHeight = 15.sp),
    labelSmall = base.labelSmall.copy(fontSize = 10.5.sp, lineHeight = 13.sp),
)

/** Membungkus seluruh layar Studio; panel Material lama otomatis ikut memakai lapisan baru. */
@Composable
fun StudioTheme(content: @Composable () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val dark = cs.background.luminance() < 0.5f
    val amoled = cs.background == Color.Black
    val accent = cs.primary
    val bg = when {
        amoled -> Color.Black
        dark -> Color(0xFF131418)
        else -> Color(0xFFF7F8FA)
    }
    val panel = when {
        amoled -> Color(0xFF0A0A0C)
        dark -> Color(0xFF1A1C21)
        else -> Color(0xFFFFFFFF)
    }
    val raised = when {
        amoled -> Color(0xFF131418)
        dark -> Color(0xFF23262D)
        else -> Color(0xFFEEF0F4)
    }
    val overlay = when {
        amoled -> Color(0xFF1B1D22)
        dark -> Color(0xFF2C3039)
        else -> Color(0xFFE3E6EC)
    }
    val line = when {
        amoled -> Color(0xFF202228)
        dark -> Color(0xFF30343D)
        else -> Color(0xFFDBDEE5)
    }
    val text = if (dark) Color(0xFFDFE1E6) else Color(0xFF1C1E23)
    val dim = if (dark) Color(0xFF949AA6) else Color(0xFF5E6370)
    val colors = StudioColors(
        bg = bg, panel = panel, raised = raised, overlay = overlay, line = line, text = text, dim = dim,
        accent = accent, onAccent = cs.onPrimary,
        accentSoft = lerp(panel, accent, if (dark) 0.22f else 0.14f),
        ok = if (dark) Color(0xFF57C27A) else Color(0xFF1E8E4A),
        warn = if (dark) Color(0xFFE3A53A) else Color(0xFFA66A00),
        error = if (dark) Color(0xFFE8625B) else Color(0xFFC3362E),
        dark = dark,
    )
    CompositionLocalProvider(LocalStudioColors provides colors) {
        MaterialTheme(
            colorScheme = cs.copy(
                background = bg, onBackground = text, surface = panel, onSurface = text,
                surfaceVariant = raised, onSurfaceVariant = dim,
                surfaceContainerLowest = bg, surfaceContainerLow = panel, surfaceContainer = raised,
                surfaceContainerHigh = raised, surfaceContainerHighest = overlay,
                outlineVariant = line, primaryContainer = colors.accentSoft, onPrimaryContainer = text,
            ),
            shapes = StudioShapes,
            typography = studioType(MaterialTheme.typography),
            content = content,
        )
    }
}
