package com.eric.zradio

import com.eric.zradio.model.CarModeOption
import com.eric.zradio.model.StationTab
import com.eric.zradio.ui.RadioUiState
import com.eric.zradio.ui.components.computeListScrollPlan
import com.eric.zradio.ui.components.isItemFullyVisible
import com.eric.zradio.ui.components.resolveListTabForExternalSkip
import com.eric.zradio.ui.components.shouldSuppressStationFollow
import com.eric.zradio.ui.theme.resolveRadioPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CarModeAndListSyncTest {

    @Test
    fun initialUiStateIsMarkedPrefsNotLoadedSoDefaultAutoCannotFlashCarLayout() {
        val initial = RadioUiState(isHardwareCar = true)
        assertFalse(initial.prefsLoaded)
        assertEquals(CarModeOption.AUTO, initial.prefs.carModeOption)

        val loaded = initial.copy(prefsLoaded = true)
        assertTrue(loaded.prefsLoaded)
    }

    @Test
    fun dockDividerUsesNativeSoftBorderWithoutHighAlphaOverride() {
        val light = resolveRadioPalette(dark = false, style = com.eric.zradio.model.AccentStyle.FROST_INDIGO)
        val dark = resolveRadioPalette(dark = true, style = com.eric.zradio.model.AccentStyle.FROST_INDIGO)
        // palette.border is intentionally subtle (<20% alpha). Overriding alpha to 0.85f made a harsh black line.
        assertTrue(light.border.alpha < 0.20f)
        assertTrue(dark.border.alpha < 0.20f)
        assertTrue(light.border.copy(alpha = 0.85f).alpha > 0.8f)
    }

    @Test
    fun externalSkipInVisibleListKeepsCurrentTab() {
        assertNull(
            resolveListTabForExternalSkip(
                playingId = 2, visibleIds = listOf(1, 2, 3), selectedTab = StationTab.ALL,
                cycleFavoritesOnly = false, favoriteIds = listOf(1)
            )
        )
    }

    @Test
    fun externalSkipToFavoriteOutsideCategoryTabSwitchesToFavoritesQueue() {
        assertEquals(
            StationTab.FAVORITES,
            resolveListTabForExternalSkip(
                playingId = 99, visibleIds = listOf(1, 2, 3), selectedTab = StationTab.ALL,
                cycleFavoritesOnly = true, favoriteIds = listOf(10, 99, 20)
            )
        )
        assertNull(
            resolveListTabForExternalSkip(
                playingId = 99, visibleIds = listOf(10, 99, 20), selectedTab = StationTab.FAVORITES,
                cycleFavoritesOnly = true, favoriteIds = listOf(10, 99, 20)
            )
        )
    }

    @Test
    fun nonEmptyUserFilterIsNeverOverriddenWhenSkipLeavesVisibleList() {
        // Non-favorites queue follows visibleStations; non-empty filter (e.g. user search) stays untouched.
        assertNull(
            resolveListTabForExternalSkip(
                playingId = 888, visibleIds = listOf(1, 2, 3), selectedTab = StationTab.ALL,
                cycleFavoritesOnly = false, favoriteIds = emptyList()
            )
        )
    }

    @Test
    fun emptyVisibleListWithPlayingStationReturnsToAllTab() {
        assertEquals(
            StationTab.ALL,
            resolveListTabForExternalSkip(
                playingId = 42, visibleIds = emptyList(), selectedTab = StationTab.CUSTOM,
                cycleFavoritesOnly = false, favoriteIds = emptyList()
            )
        )
        assertNull(
            resolveListTabForExternalSkip(
                playingId = 42, visibleIds = emptyList(), selectedTab = StationTab.ALL,
                cycleFavoritesOnly = false, favoriteIds = emptyList()
            )
        )
    }

    @Test
    fun scrollOnlyWhenItemIsNotFullyVisibleInViewport() {
        // Fully inside [0, 500]
        assertTrue(isItemFullyVisible(100, 64, 0, 500))
        assertTrue(isItemFullyVisible(0, 64, 0, 500))
        assertTrue(isItemFullyVisible(436, 64, 0, 500))
        // Partially clipped at top or bottom -> needs scroll
        assertFalse(isItemFullyVisible(440, 64, 0, 500))
        assertFalse(isItemFullyVisible(-10, 64, 0, 500))
        // Off-screen (not composed yet) -> needs scroll
        assertFalse(isItemFullyVisible(null, null, 0, 500))
    }

    @Test
    fun scrollPlanAnchorsActiveStationAtSecondRowForDialLikePaging() {
        // Near jump: directly animate so row index 17 sits at top slot 1 (second visible row).
        val near = computeListScrollPlan(playingIndex = 17, totalCount = 100, firstVisibleIndex = 10)
        assertEquals(null, near?.snapToIndex)
        assertEquals(16, near?.animateToIndex)

        // Top of list clamped to 0
        val firstItem = computeListScrollPlan(playingIndex = 0, totalCount = 100, firstVisibleIndex = 5)
        assertEquals(0, firstItem?.animateToIndex)

        // Far jump (index 120 from top 0): snap near target then animate final rows for reliable paging.
        val far = computeListScrollPlan(playingIndex = 120, totalCount = 495, firstVisibleIndex = 0)
        assertEquals(116, far?.snapToIndex)
        assertEquals(119, far?.animateToIndex)

        // Already resting at target anchor slot -> no redundant scroll
        assertEquals(null, computeListScrollPlan(playingIndex = 10, totalCount = 50, firstVisibleIndex = 9))
        // Invalid indices -> null
        assertEquals(null, computeListScrollPlan(playingIndex = -1, totalCount = 50, firstVisibleIndex = 0))
        assertEquals(null, computeListScrollPlan(playingIndex = 0, totalCount = 0, firstVisibleIndex = 0))
    }

    @Test
    fun favoritesBrowsingWithLongPressGestureEnabledDoesNotSuppressFollow() {
        // Normal favorites list: reorderModeEnabled=false, draggingId=null -> must scroll (even though canDragReorder=true).
        assertFalse(shouldSuppressStationFollow(reorderModeEnabled = false, draggingId = null))
        // Explicit sort mode or active finger drag -> pause auto-scroll.
        assertTrue(shouldSuppressStationFollow(reorderModeEnabled = true, draggingId = null))
        assertTrue(shouldSuppressStationFollow(reorderModeEnabled = false, draggingId = 55))
    }
}
