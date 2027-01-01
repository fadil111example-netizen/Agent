package com.nexus.agent.ui

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

data class Palette(val id: String, val name: String, val light: Color, val dark: Color, val accent: Color)

val Palettes = listOf(
    Palette("nebula", "Nebula", Color(0xFF6D28D9), Color(0xFFC4B5FD), Color(0xFFF472B6)),
    Palette("cyber", "Cyber", Color(0xFF0E7490), Color(0xFF67E8F9), Color(0xFFA3E635)),
    Palette("aurora", "Aurora", Color(0xFF5B3DF5), Color(0xFFB8A4FF), Color(0xFF22D3EE)),
    Palette("ocean", "Ocean", Color(0xFF0B6BCB), Color(0xFF8CC4FF), Color(0xFF2DD4BF)),
    Palette("emerald", "Emerald", Color(0xFF0F8F5F), Color(0xFF7BE0B0), Color(0xFFFACC15)),
    Palette("sunset", "Sunset", Color(0xFFD9480F), Color(0xFFFFB38A), Color(0xFFF472B6)),
    Palette("rose", "Rose", Color(0xFFC2185B), Color(0xFFFFA6C9), Color(0xFFA78BFA)),
    Palette("mono", "Mono", Color(0xFF2B2F3A), Color(0xFFD7DAE3), Color(0xFF94A3B8)),
)

fun paletteOf(id: String): Palette = Palettes.firstOrNull { it.id == id } ?: Palettes.first { it.id == "aurora" }

/** Warna semantik di luar skema Material (status). */
object NxColors {
    val Ok = Color(0xFF22C55E)
    val Warn = Color(0xFFF59E0B)
    val Danger = Color(0xFFEF4444)
}

fun buildScheme(p: Palette, dark: Boolean, amoled: Boolean): ColorScheme {
    return if (dark) {
        val bg = if (amoled) Color.Black else Color(0xFF090A11)
        val surf = if (amoled) Color(0xFF07070A) else Color(0xFF0F1119)
        darkColorScheme(
            primary = p.dark,
            onPrimary = Color(0xFF110E26),
            primaryContainer = lerp(bg, p.dark, 0.22f),
            onPrimaryContainer = Color(0xFFF4F1FF),
            secondary = p.accent,
            onSecondary = Color(0xFF05141A),
            secondaryContainer = lerp(bg, p.accent, 0.20f),
            onSecondaryContainer = Color(0xFFF0FDFF),
            tertiary = lerp(p.dark, p.accent, 0.5f),
            onTertiary = Color(0xFF101010),
            background = bg,
            onBackground = Color(0xFFEAEBF3),
            surface = surf,
            onSurface = Color(0xFFEAEBF3),
            surfaceVariant = Color(0xFF1B1E2B),
            onSurfaceVariant = Color(0xFFA7ACC0),
            surfaceContainerLowest = bg,
            surfaceContainerLow = surf,
            surfaceContainer = Color(0xFF151823),
            surfaceContainerHigh = Color(0xFF1C2030),
            surfaceContainerHighest = Color(0xFF252A3D),
            outline = Color(0xFF50556B),
            outlineVariant = Color(0xFF252839),
            error = Color(0xFFFF8A80),
            onError = Color(0xFF2D0A07),
            errorContainer = Color(0xFF45201D),
            onErrorContainer = Color(0xFFFFDAD6),
        )
    } else {
        val bg = Color(0xFFF3F4FA)
        lightColorScheme(
            primary = p.light,
            onPrimary = Color.White,
            primaryContainer = lerp(Color.White, p.light, 0.12f),
            onPrimaryContainer = lerp(Color.Black, p.light, 0.75f),
            secondary = lerp(p.accent, Color.Black, 0.25f),
            onSecondary = Color.White,
            secondaryContainer = lerp(Color.White, p.accent, 0.18f),
            onSecondaryContainer = Color(0xFF0B1B1F),
            tertiary = lerp(p.light, p.accent, 0.5f),
            onTertiary = Color.White,
            background = bg,
            onBackground = Color(0xFF14151C),
            surface = Color.White,
            onSurface = Color(0xFF14151C),
            surfaceVariant = Color(0xFFE9ECF5),
            onSurfaceVariant = Color(0xFF585C70),
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = Color(0xFFFAFAFD),
            surfaceContainer = Color.White,
            surfaceContainerHigh = Color(0xFFEFF1F8),
            surfaceContainerHighest = Color(0xFFE4E7F2),
            outline = Color(0xFF8E94A8),
            outlineVariant = Color(0xFFE2E5F0),
            error = Color(0xFFBA1A1A),
            errorContainer = Color(0xFFFFDAD6),
            onErrorContainer = Color(0xFF410002),
        )
    }
}

private val NxShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(30.dp),
)

/** Tipografi lebih rapat supaya muat banyak di layar HP kecil tanpa terasa sesak. */
private val NxTypography: Typography = Typography().let { d ->
    d.copy(
        headlineMedium = d.headlineMedium.copy(fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.4).sp),
        headlineSmall = d.headlineSmall.copy(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.2).sp),
        titleLarge = d.titleLarge.copy(fontSize = 19.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold),
        titleMedium = d.titleMedium.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
        titleSmall = d.titleSmall.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
        bodyLarge = d.bodyLarge.copy(fontSize = 15.sp, lineHeight = 22.sp),
        bodyMedium = d.bodyMedium.copy(fontSize = 14.sp, lineHeight = 21.sp),
        bodySmall = d.bodySmall.copy(fontSize = 12.5.sp, lineHeight = 18.sp),
        labelLarge = d.labelLarge.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
        labelMedium = d.labelMedium.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
        labelSmall = d.labelSmall.copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium),
    )
}

@Composable
fun brandBrush(): Brush {
    val cs = MaterialTheme.colorScheme
    return Brush.linearGradient(listOf(cs.primary, cs.tertiary, cs.secondary))
}

/** true bila skema aktif gelap (dipakai untuk menyesuaikan kontras dekorasi). */
@Composable
fun isDarkScheme(): Boolean = MaterialTheme.colorScheme.background.red < 0.5f

@Composable
fun NexusTheme(
    paletteId: String,
    darkMode: String,
    lightIconsOverride: Boolean = false,
    content: @Composable () -> Unit,
) {
    val dark = when (darkMode) {
        "light" -> false
        "dark", "amoled" -> true
        else -> isSystemInDarkTheme()
    }
    val scheme = buildScheme(paletteOf(paletteId), dark, darkMode == "amoled")
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                val lightBars = !dark && !lightIconsOverride
                controller.isAppearanceLightStatusBars = lightBars
                controller.isAppearanceLightNavigationBars = lightBars
            }
        }
    }
    MaterialTheme(colorScheme = scheme, shapes = NxShapes, typography = NxTypography, content = content)
}
