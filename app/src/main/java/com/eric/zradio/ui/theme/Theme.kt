package com.eric.zradio.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.eric.zradio.model.ThemeMode

data class RadioPalette(
    val bg: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val card: Color,
    val cardActive: Color,
    val amber: Color,
    val amberSoft: Color,
    val emerald: Color,
    val emeraldSoft: Color,
    val coral: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val border: Color,
    val isDark: Boolean
)

val DarkRadioPalette = RadioPalette(
    bg = Color(0xFF080C12),
    surface = Color(0xFF0F1622),
    surfaceElevated = Color(0xFF151F2E),
    card = Color(0xFF131C2B),
    cardActive = Color(0xFF1C293D),
    amber = Color(0xFFF5A524),
    amberSoft = Color(0x26F5A524),
    emerald = Color(0xFF34D399),
    emeraldSoft = Color(0x2434D399),
    coral = Color(0xFFF87171),
    textPrimary = Color(0xFFF1F5F9),
    textSecondary = Color(0xFF8DA0B8),
    border = Color(0xFF233146),
    isDark = true
)

val LightRadioPalette = RadioPalette(
    bg = Color(0xFFF6F4EE),
    surface = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFEDE9DF),
    card = Color(0xFFFFFFFF),
    cardActive = Color(0xFFFFF7E6),
    amber = Color(0xFFC87600),
    amberSoft = Color(0x22C87600),
    emerald = Color(0xFF059669),
    emeraldSoft = Color(0x20059669),
    coral = Color(0xFFDC2626),
    textPrimary = Color(0xFF111827),
    textSecondary = Color(0xFF5B6778),
    border = Color(0xFFE2DDD1),
    isDark = false
)

val LocalRadioPalette = staticCompositionLocalOf { DarkRadioPalette }

private val DarkM3 = darkColorScheme(
    primary = DarkRadioPalette.amber,
    onPrimary = Color(0xFF1A1100),
    secondary = DarkRadioPalette.emerald,
    background = DarkRadioPalette.bg,
    surface = DarkRadioPalette.surface,
    surfaceVariant = DarkRadioPalette.card,
    onBackground = DarkRadioPalette.textPrimary,
    onSurface = DarkRadioPalette.textPrimary,
    onSurfaceVariant = DarkRadioPalette.textSecondary,
    error = DarkRadioPalette.coral
)

private val LightM3 = lightColorScheme(
    primary = LightRadioPalette.amber,
    onPrimary = Color.White,
    secondary = LightRadioPalette.emerald,
    background = LightRadioPalette.bg,
    surface = LightRadioPalette.surface,
    surfaceVariant = LightRadioPalette.surfaceElevated,
    onBackground = LightRadioPalette.textPrimary,
    onSurface = LightRadioPalette.textPrimary,
    onSurfaceVariant = LightRadioPalette.textSecondary,
    error = LightRadioPalette.coral
)

@Composable
fun ZRadioTheme(
    themeMode: ThemeMode,
    content: @Composable () -> Unit
) {
    val dark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val palette = if (dark) DarkRadioPalette else LightRadioPalette
    CompositionLocalProvider(LocalRadioPalette provides palette) {
        MaterialTheme(
            colorScheme = if (dark) DarkM3 else LightM3,
            content = content
        )
    }
}
