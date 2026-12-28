package com.eric.zradio.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.eric.zradio.model.AccentStyle
import com.eric.zradio.model.ThemeMode

data class RadioPalette(
    val bg: Color,
    val bgBottom: Color,
    val well: Color,
    val surface: Color,
    val surfaceBottom: Color,
    val surfaceElevated: Color,
    val card: Color,
    val cardBottom: Color,
    val cardActive: Color,
    val cardActiveBottom: Color,
    val accent: Color,
    val accentHi: Color,
    val accentSoft: Color,
    val btnTop: Color,
    val btnBottom: Color,
    val onAccent: Color,
    val emerald: Color,
    val emeraldSoft: Color,
    val coral: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textDim: Color,
    val border: Color,
    val rimTop: Color,
    val tick: Color,
    val tickMajor: Color,
    val chipBg: Color,
    val isDark: Boolean,
    val style: AccentStyle
) {
    // Backward-compatible aliases so existing dialogs & components inherit active accent seamlessly.
    val amber: Color get() = accent
    val amberSoft: Color get() = accentSoft
}

fun resolveRadioPalette(dark: Boolean, style: AccentStyle): RadioPalette = when (style) {
    AccentStyle.FROST_INDIGO -> if (dark) {
        RadioPalette(
            bg = Color(0xFF0D1119),
            bgBottom = Color(0xFF0A0D14),
            well = Color(0xFF0F131C),
            surface = Color(0xFF151A25),
            surfaceBottom = Color(0xFF121721),
            surfaceElevated = Color(0xFF1A202E),
            card = Color(0xFF1B2130),
            cardBottom = Color(0xFF161C29),
            cardActive = Color(0xFF1E263B),
            cardActiveBottom = Color(0xFF182033),
            accent = Color(0xFF81A1FF),
            accentHi = Color(0xFFAFC4FF),
            accentSoft = Color(0x2681A1FF),
            btnTop = Color(0xFF6485EB),
            btnBottom = Color(0xFF506FD6),
            onAccent = Color(0xFFFFFFFF),
            emerald = Color(0xFF34D399),
            emeraldSoft = Color(0x2234D399),
            coral = Color(0xFFF87171),
            textPrimary = Color(0xFFF1F5FB),
            textSecondary = Color(0xFF98A6BC),
            textDim = Color(0xFF77859B),
            border = Color(0x14FFFFFF),
            rimTop = Color(0x22FFFFFF),
            tick = Color(0x3DFFFFFF),
            tickMajor = Color(0x7AFFFFFF),
            chipBg = Color(0x0DFFFFFF),
            isDark = true,
            style = style
        )
    } else {
        RadioPalette(
            bg = Color(0xFFE7EEF6),
            bgBottom = Color(0xFFEEF3FA),
            well = Color(0xFFE5ECF5),
            surface = Color(0xFFF8FAFE),
            surfaceBottom = Color(0xFFF2F6FC),
            surfaceElevated = Color(0xFFFFFFFF),
            card = Color(0xFFFFFFFF),
            cardBottom = Color(0xFFFAFBFD),
            cardActive = Color(0xFFF0F4FE),
            cardActiveBottom = Color(0xFFE7EDFC),
            accent = Color(0xFF4663CC),
            accentHi = Color(0xFF7894F2),
            accentSoft = Color(0x1C4663CC),
            btnTop = Color(0xFF5977DE),
            btnBottom = Color(0xFF4460C7),
            onAccent = Color(0xFFFFFFFF),
            emerald = Color(0xFF059669),
            emeraldSoft = Color(0x1E059669),
            coral = Color(0xFFDC2626),
            textPrimary = Color(0xFF121F33),
            textSecondary = Color(0xFF3E4F68),
            textDim = Color(0xFF5D6E87),
            border = Color(0x16121F33),
            rimTop = Color(0xF5FFFFFF),
            tick = Color(0x38121F33),
            tickMajor = Color(0x70121F33),
            chipBg = Color(0x0C121F33),
            isDark = false,
            style = style
        )
    }

    AccentStyle.GLACIER_CYAN -> if (dark) {
        RadioPalette(
            bg = Color(0xFF0B1017),
            bgBottom = Color(0xFF090D13),
            well = Color(0xFF0D121A),
            surface = Color(0xFF131A24),
            surfaceBottom = Color(0xFF10161F),
            surfaceElevated = Color(0xFF17212E),
            card = Color(0xFF182230),
            cardBottom = Color(0xFF141C28),
            cardActive = Color(0xFF162736),
            cardActiveBottom = Color(0xFF12212E),
            accent = Color(0xFF38BDF8),
            accentHi = Color(0xFF7DD3FC),
            accentSoft = Color(0x2438BDF8),
            btnTop = Color(0xFF2BA9E0),
            btnBottom = Color(0xFF1E8FC4),
            onAccent = Color(0xFFFFFFFF),
            emerald = Color(0xFF34D399),
            emeraldSoft = Color(0x2234D399),
            coral = Color(0xFFF87171),
            textPrimary = Color(0xFFF1F6FB),
            textSecondary = Color(0xFF94A6BA),
            textDim = Color(0xFF72849A),
            border = Color(0x14FFFFFF),
            rimTop = Color(0x22FFFFFF),
            tick = Color(0x3DFFFFFF),
            tickMajor = Color(0x7AFFFFFF),
            chipBg = Color(0x0DFFFFFF),
            isDark = true,
            style = style
        )
    } else {
        RadioPalette(
            bg = Color(0xFFE6EFF6),
            bgBottom = Color(0xFFEEF5FA),
            well = Color(0xFFE3EDF5),
            surface = Color(0xFFF7FBFE),
            surfaceBottom = Color(0xFFF0F6FB),
            surfaceElevated = Color(0xFFFFFFFF),
            card = Color(0xFFFFFFFF),
            cardBottom = Color(0xFFF9FCFE),
            cardActive = Color(0xFFEEF7FD),
            cardActiveBottom = Color(0xFFE4F2FB),
            accent = Color(0xFF0284C7),
            accentHi = Color(0xFF38BDF8),
            accentSoft = Color(0x1C0284C7),
            btnTop = Color(0xFF0EA5E9),
            btnBottom = Color(0xFF0284C7),
            onAccent = Color(0xFFFFFFFF),
            emerald = Color(0xFF059669),
            emeraldSoft = Color(0x1E059669),
            coral = Color(0xFFDC2626),
            textPrimary = Color(0xFF102133),
            textSecondary = Color(0xFF3B5066),
            textDim = Color(0xFF5B7087),
            border = Color(0x16102133),
            rimTop = Color(0xF5FFFFFF),
            tick = Color(0x38102133),
            tickMajor = Color(0x70102133),
            chipBg = Color(0x0C102133),
            isDark = false,
            style = style
        )
    }

    AccentStyle.AURORA_TEAL -> if (dark) {
        RadioPalette(
            bg = Color(0xFF0B1014),
            bgBottom = Color(0xFF090D11),
            well = Color(0xFF0D1318),
            surface = Color(0xFF131B21),
            surfaceBottom = Color(0xFF10171C),
            surfaceElevated = Color(0xFF17222A),
            card = Color(0xFF18232B),
            cardBottom = Color(0xFF141D24),
            cardActive = Color(0xFF15282F),
            cardActiveBottom = Color(0xFF112127),
            accent = Color(0xFF2ECAD8),
            accentHi = Color(0xFF7CE6F0),
            accentSoft = Color(0x242ECAD8),
            btnTop = Color(0xFF23B1BE),
            btnBottom = Color(0xFF1995A1),
            onAccent = Color(0xFFFFFFFF),
            emerald = Color(0xFF34D399),
            emeraldSoft = Color(0x2234D399),
            coral = Color(0xFFF87171),
            textPrimary = Color(0xFFF0F7F9),
            textSecondary = Color(0xFF91A7B0),
            textDim = Color(0xFF6F8690),
            border = Color(0x14FFFFFF),
            rimTop = Color(0x22FFFFFF),
            tick = Color(0x3DFFFFFF),
            tickMajor = Color(0x7AFFFFFF),
            chipBg = Color(0x0DFFFFFF),
            isDark = true,
            style = style
        )
    } else {
        RadioPalette(
            bg = Color(0xFFE6F0F2),
            bgBottom = Color(0xFFEEF6F7),
            well = Color(0xFFE3EEF0),
            surface = Color(0xFFF7FCFC),
            surfaceBottom = Color(0xFFF0F7F8),
            surfaceElevated = Color(0xFFFFFFFF),
            card = Color(0xFFFFFFFF),
            cardBottom = Color(0xFFF9FCFC),
            cardActive = Color(0xFFECF8F9),
            cardActiveBottom = Color(0xFFE1F3F5),
            accent = Color(0xFF0D8A99),
            accentHi = Color(0xFF2ECAD8),
            accentSoft = Color(0x1C0D8A99),
            btnTop = Color(0xFF179EAD),
            btnBottom = Color(0xFF0D8594),
            onAccent = Color(0xFFFFFFFF),
            emerald = Color(0xFF059669),
            emeraldSoft = Color(0x1E059669),
            coral = Color(0xFFDC2626),
            textPrimary = Color(0xFF102329),
            textSecondary = Color(0xFF3A535C),
            textDim = Color(0xFF5A737C),
            border = Color(0x16102329),
            rimTop = Color(0xF5FFFFFF),
            tick = Color(0x38102329),
            tickMajor = Color(0x70102329),
            chipBg = Color(0x0C102329),
            isDark = false,
            style = style
        )
    }

    AccentStyle.WARM_AMBER -> if (dark) {
        RadioPalette(
            bg = Color(0xFF0E0F12),
            bgBottom = Color(0xFF111317),
            well = Color(0xFF111216),
            surface = Color(0xFF17191E),
            surfaceBottom = Color(0xFF13151A),
            surfaceElevated = Color(0xFF1D1F25),
            card = Color(0xFF1E2026),
            cardBottom = Color(0xFF191B20),
            cardActive = Color(0xFF29241D),
            cardActiveBottom = Color(0xFF221E18),
            accent = Color(0xFFE5A03C),
            accentHi = Color(0xFFF3C376),
            accentSoft = Color(0x26E5A03C),
            btnTop = Color(0xFFDC9632),
            btnBottom = Color(0xFFC47F20),
            onAccent = Color(0xFF1B1204),
            emerald = Color(0xFF34D399),
            emeraldSoft = Color(0x2234D399),
            coral = Color(0xFFF87171),
            textPrimary = Color(0xFFF3EFE8),
            textSecondary = Color(0xFFA59E92),
            textDim = Color(0xFF817A70),
            border = Color(0x14FFFFFF),
            rimTop = Color(0x24FFF4E0),
            tick = Color(0x3DFFFFFF),
            tickMajor = Color(0x7AFFFFFF),
            chipBg = Color(0x0DFFFFFF),
            isDark = true,
            style = style
        )
    } else {
        RadioPalette(
            bg = Color(0xFFEEEAE3),
            bgBottom = Color(0xFFF3F0EA),
            well = Color(0xFFEAE5DC),
            surface = Color(0xFFFCFBF8),
            surfaceBottom = Color(0xFFF6F3EC),
            surfaceElevated = Color(0xFFFFFFFF),
            card = Color(0xFFFFFFFF),
            cardBottom = Color(0xFFFDFBF7),
            cardActive = Color(0xFFFDF5E8),
            cardActiveBottom = Color(0xFFF8ECD9),
            accent = Color(0xFFC26D27),
            accentHi = Color(0xFFE5A03C),
            accentSoft = Color(0x1EC26D27),
            btnTop = Color(0xFFD27B2F),
            btnBottom = Color(0xFFBA651F),
            onAccent = Color(0xFFFFFFFF),
            emerald = Color(0xFF059669),
            emeraldSoft = Color(0x1E059669),
            coral = Color(0xFFDC2626),
            textPrimary = Color(0xFF282018),
            textSecondary = Color(0xFF5D5043),
            textDim = Color(0xFF7D6F61),
            border = Color(0x18282018),
            rimTop = Color(0xF5FFFFFF),
            tick = Color(0x38282018),
            tickMajor = Color(0x70282018),
            chipBg = Color(0x0C282018),
            isDark = false,
            style = style
        )
    }
}

fun accentPreviewColor(style: AccentStyle, dark: Boolean): Color =
    resolveRadioPalette(dark, style).accent

val DarkRadioPalette: RadioPalette = resolveRadioPalette(dark = true, style = AccentStyle.FROST_INDIGO)
val LightRadioPalette: RadioPalette = resolveRadioPalette(dark = false, style = AccentStyle.FROST_INDIGO)

val LocalRadioPalette = staticCompositionLocalOf { DarkRadioPalette }

@Composable
fun ZRadioTheme(
    themeMode: ThemeMode,
    accentStyle: AccentStyle = AccentStyle.FROST_INDIGO,
    content: @Composable () -> Unit
) {
    val dark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val target = resolveRadioPalette(dark = dark, style = accentStyle)
    val spec = tween<Color>(durationMillis = 360)
    val bg by animateColorAsState(target.bg, spec, label = "bg")
    val bgBottom by animateColorAsState(target.bgBottom, spec, label = "bgB")
    val well by animateColorAsState(target.well, spec, label = "well")
    val surface by animateColorAsState(target.surface, spec, label = "surf")
    val surfaceBottom by animateColorAsState(target.surfaceBottom, spec, label = "surfB")
    val card by animateColorAsState(target.card, spec, label = "card")
    val cardBottom by animateColorAsState(target.cardBottom, spec, label = "cardB")
    val cardActive by animateColorAsState(target.cardActive, spec, label = "cardA")
    val cardActiveBottom by animateColorAsState(target.cardActiveBottom, spec, label = "cardAB")
    val accent by animateColorAsState(target.accent, spec, label = "acc")
    val accentHi by animateColorAsState(target.accentHi, spec, label = "accHi")
    val accentSoft by animateColorAsState(target.accentSoft, spec, label = "accS")
    val btnTop by animateColorAsState(target.btnTop, spec, label = "btnT")
    val btnBottom by animateColorAsState(target.btnBottom, spec, label = "btnB")
    val textPrimary by animateColorAsState(target.textPrimary, spec, label = "t1")
    val textSecondary by animateColorAsState(target.textSecondary, spec, label = "t2")

    val animated = target.copy(
        bg = bg,
        bgBottom = bgBottom,
        well = well,
        surface = surface,
        surfaceBottom = surfaceBottom,
        card = card,
        cardBottom = cardBottom,
        cardActive = cardActive,
        cardActiveBottom = cardActiveBottom,
        accent = accent,
        accentHi = accentHi,
        accentSoft = accentSoft,
        btnTop = btnTop,
        btnBottom = btnBottom,
        textPrimary = textPrimary,
        textSecondary = textSecondary
    )

    val m3Scheme = if (dark) {
        darkColorScheme(
            primary = animated.accent,
            onPrimary = animated.onAccent,
            secondary = animated.emerald,
            background = animated.bg,
            surface = animated.surface,
            surfaceVariant = animated.card,
            onBackground = animated.textPrimary,
            onSurface = animated.textPrimary,
            onSurfaceVariant = animated.textSecondary,
            error = animated.coral
        )
    } else {
        lightColorScheme(
            primary = animated.accent,
            onPrimary = animated.onAccent,
            secondary = animated.emerald,
            background = animated.bg,
            surface = animated.surface,
            surfaceVariant = animated.surfaceElevated,
            onBackground = animated.textPrimary,
            onSurface = animated.textPrimary,
            onSurfaceVariant = animated.textSecondary,
            error = animated.coral
        )
    }

    CompositionLocalProvider(LocalRadioPalette provides animated) {
        MaterialTheme(colorScheme = m3Scheme, content = content)
    }
}
