package com.eric.zradio

import com.eric.zradio.data.FavoritesReorder
import com.eric.zradio.model.Station
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FavoritesAndQueueOrderTest {

    @Test
    fun reorderMoveAndPinToTopWorkDeterministically() {
        val initial = listOf(101, 202, 303, 404, 505)

        // Move index 3 -> index 1
        assertEquals(listOf(101, 404, 202, 303, 505), FavoritesReorder.move(initial, 3, 1))

        // Move by id up & down with bounds clamping
        assertEquals(listOf(202, 101, 303, 404, 505), FavoritesReorder.moveById(initial, 202, -1))
        assertEquals(initial, FavoritesReorder.moveById(initial, 101, -1))
        assertEquals(initial, FavoritesReorder.moveById(initial, 505, +1))

        // Pin to top
        assertEquals(listOf(505, 101, 202, 303, 404), FavoritesReorder.pinToTop(initial, 505))
        assertEquals(initial, FavoritesReorder.pinToTop(initial, 101))
    }

    @Test
    fun queueStrictlyFollowsCustomFavoritesOrderWhenEnabledOrInFavoritesTab() {
        val all = listOf(
            Station(id = 1, name = "A"),
            Station(id = 2, name = "B"),
            Station(id = 3, name = "C"),
            Station(id = 4, name = "D")
        )
        val customFavOrder = listOf(4, 2, 1)

        val qInFavTab = FavoritesReorder.resolveQueue(
            allStations = all,
            visibleStations = all,
            favorites = customFavOrder,
            cycleFavoritesOnly = false,
            inFavoritesTab = true
        )
        assertEquals(listOf(4, 2, 1), qInFavTab.map { it.id })

        val qCycleFavOnly = FavoritesReorder.resolveQueue(
            allStations = all,
            visibleStations = listOf(all[2]),
            favorites = customFavOrder,
            cycleFavoritesOnly = true,
            inFavoritesTab = false
        )
        assertEquals(listOf(4, 2, 1), qCycleFavOnly.map { it.id })
    }

    @Test
    fun stationBadgeParsesFmAmFrequenciesAndDistinctShortNames() {
        val fm = Station(id = 222, name = "广东珠江经济台", frequency = "FM 97.4")
        val fmBadge = fm.badgeInfo()
        assertTrue(fmBadge.isFrequency)
        assertEquals("FM", fmBadge.topLabel)
        assertEquals("97.4", fmBadge.mainText)

        val noSpace = Station(id = 533, name = "广州新闻电台", frequency = "FM96.2")
        val noSpaceBadge = noSpace.badgeInfo()
        assertTrue(noSpaceBadge.isFrequency)
        assertEquals("96.2", noSpaceBadge.mainText)

        val noFreq = Station(id = 999, name = "广东音乐之声", frequency = "")
        val textBadge = noFreq.badgeInfo()
        assertFalse(textBadge.isFrequency)
        assertEquals("音乐", textBadge.mainText)
    }
}
