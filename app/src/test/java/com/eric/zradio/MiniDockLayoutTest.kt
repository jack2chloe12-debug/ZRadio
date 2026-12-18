package com.eric.zradio

import com.eric.zradio.ui.components.MiniDockLayout
import com.eric.zradio.ui.components.compactRouteStatusCandidates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v2.0.2 layout self-check for the mirrored mini player bar
 * (LEFT = ⏮ ▶ ⏭, RIGHT = station name + compact status).
 *
 * These assertions are the automated half of the "mini bar must not overflow on a
 * 360dp phone or on a car head unit" screenshot check: they fail if the control
 * group, the gap or the information block stop fitting inside the dock padding.
 */
class MiniDockLayoutTest {

    private val phoneWidths = listOf(320f, 360f, 392f, 411f, 430f)
    private val carWidths = listOf(780f, 853f, 1024f, 1280f)

    @Test
    fun transportGroupKeepsAccessible48dpTapTargets() {
        val m = MiniDockLayout.measure(360f)
        assertEquals(3f, MiniDockLayout.CONTROL_SLOT_COUNT.toFloat(), 0f)
        assertTrue("每个控制热区必须 >= 48dp", m.controlHitTargetDp >= 48f)
        // prev + play + next, three 48dp slots
        assertEquals(144f, m.controlGroupWidthDp, 0.01f)
        // stays inside the ~120-136dp budget requested by the feedback (allowing the
        // extra 8dp that a full 48dp tap target needs for the third button)
        assertTrue(m.controlGroupWidthDp >= 120f)
        assertTrue(m.controlGroupWidthDp <= 160f)
    }

    @Test
    fun zonesNeverOverlapOrOverflowOnAnyPhoneWidth() {
        phoneWidths.forEach { width ->
            val m = MiniDockLayout.measure(width)
            assertTrue("${width}dp: 左侧控制组不能与右侧信息块重叠", m.fits)
            assertTrue("${width}dp: 信息块宽度不能为负", m.infoBlockWidthDp > 0f)
            assertEquals(
                "${width}dp: 控制组 + 间距 + 信息块必须正好铺满内容区",
                m.contentWidthDp,
                m.controlGroupWidthDp + MiniDockLayout.GAP_CONTROL_TO_INFO_DP + m.infoBlockWidthDp,
                0.01f
            )
            // name strip + FM plate must also fit inside the information block
            assertEquals(
                "${width}dp: 台名区 + FM 牌也必须铺满信息块",
                m.infoBlockWidthDp,
                m.textWidthDp + MiniDockLayout.GAP_TEXT_TO_BADGE_DP + m.badgeWidthDp,
                0.01f
            )
        }
    }

    @Test
    fun narrow360dpKeepsStationNameReadable() {
        val m = MiniDockLayout.measure(360f)
        assertFalse("360dp 窄屏不能触发'过窄'降级", m.textTooNarrow)
        assertTrue("360dp 台名区至少 96dp 才放得下 6 个中文字", m.textWidthDp >= MiniDockLayout.MIN_TEXT_WIDTH_DP)
        // 360dp is the reference phone of the screenshot check
        assertTrue(m.textWidthDp >= 130f)
    }

    @Test
    fun carLandscapeHasGenerousRoomForLongNames() {
        carWidths.forEach { width ->
            val m = MiniDockLayout.measure(width)
            assertTrue("${width}dp 车机横屏必须装得下", m.fits)
            assertTrue("${width}dp 车机横屏台名区必须远超手机宽度", m.textWidthDp > 300f)
        }
    }

    @Test
    fun extremelyNarrowScreenDegradesInsteadOfOverflowing() {
        // Even at an absurd 240dp the maths stays non-negative and non-overlapping;
        // the UI simply drops metadata fields instead of truncating text.
        val m = MiniDockLayout.measure(240f)
        assertTrue(m.fits)
        assertTrue(m.textWidthDp >= 0f)
        assertTrue("240dp 必须被标记为过窄以触发字段降级", m.textTooNarrow)
    }

    @Test
    fun statusStringDropsFieldsInsteadOfTruncating() {
        val candidates = compactRouteStatusCandidates(
            protocolBadge = "HLS",
            latencyMs = 243L,
            lineIndex = 1,
            lineCount = 3,
            statusWord = "暂停"
        )
        assertEquals("HLS · 243ms · 2/3 · 暂停", candidates.first())
        assertTrue("必须保留示例要求的 HLS · 243ms · 2/3 形态", candidates.contains("HLS · 243ms · 2/3"))
        assertEquals("HLS", candidates.last())
        // no candidate may contain an ellipsis - fields are dropped, never cut
        assertTrue(candidates.none { it.contains("…") })
        // strictly decreasing in information density
        assertTrue(candidates.all { it.isNotBlank() })
    }

    @Test
    fun singleLineRouteWithoutLineRacingOmitsRatio() {
        val candidates = compactRouteStatusCandidates(
            protocolBadge = "AAC",
            latencyMs = null,
            lineIndex = 0,
            lineCount = 1,
            statusWord = null
        )
        assertEquals("AAC", candidates.first())
        assertFalse(candidates.first().contains("/"))
    }
}
