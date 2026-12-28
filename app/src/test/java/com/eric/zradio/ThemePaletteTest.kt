package com.eric.zradio

import com.eric.zradio.model.AccentStyle
import com.eric.zradio.ui.theme.DarkRadioPalette
import com.eric.zradio.ui.theme.resolveRadioPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemePaletteTest {

    @Test
    fun defaultPaletteIsFrostIndigo() {
        assertEquals(AccentStyle.FROST_INDIGO, DarkRadioPalette.style)
        assertEquals(DarkRadioPalette.accent, DarkRadioPalette.amber)
        assertEquals(DarkRadioPalette.accentSoft, DarkRadioPalette.amberSoft)
    }

    @Test
    fun allFourAccentStylesResolveDistinctDarkAndLightPalettes() {
        val darkAccents = AccentStyle.entries.map { resolveRadioPalette(dark = true, style = it).accent }.toSet()
        val lightAccents = AccentStyle.entries.map { resolveRadioPalette(dark = false, style = it).accent }.toSet()
        assertEquals(4, darkAccents.size)
        assertEquals(4, lightAccents.size)

        for (style in AccentStyle.entries) {
            val d = resolveRadioPalette(dark = true, style = style)
            val l = resolveRadioPalette(dark = false, style = style)
            assertTrue(d.isDark)
            assertFalse(l.isDark)
            assertNotEquals(d.bg, l.bg)
            assertNotEquals(d.accent, l.accent)
            assertNotEquals(d.textPrimary, d.bg)
            assertNotEquals(l.textPrimary, l.bg)
        }
    }
}
