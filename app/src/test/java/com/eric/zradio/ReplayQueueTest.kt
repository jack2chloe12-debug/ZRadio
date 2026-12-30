package com.eric.zradio

import com.eric.zradio.replay.ReplayAudioKind
import com.eric.zradio.replay.ReplayEpisode
import com.eric.zradio.replay.ReplayPlatform
import com.eric.zradio.replay.ReplayQueue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReplayQueueTest {
    private fun ep(id: String, day: String, start: Long, end: Long, title: String = id, platform: ReplayPlatform = ReplayPlatform.XIMALAYA) =
        ReplayEpisode(id, "ximalaya:1", platform, title, day, "07:00–07:30", start, end, "https://example.com/$id", ReplayAudioKind.HLS)

    @Test fun nextAndPreviousFollowSameDayListOrder() {
        val a = ep("a", "今天", 300, 400)
        val b = ep("b", "今天", 200, 300)
        val c = ep("c", "今天", 100, 200)
        val other = ep("d", "昨天", 50, 100)
        val list = listOf(other, c, a, b)
        assertEquals("c", ReplayQueue.next(list, b)?.key)
        assertEquals("a", ReplayQueue.previous(list, b)?.key)
        assertNull(ReplayQueue.next(list, c))
        assertNull(ReplayQueue.previous(list, a))
        assertNull(ReplayQueue.next(list, other))
    }

    @Test fun matchAlternativePrefersOverlappingSlotOnSameDay() {
        val target = ep("t", "今天", 1_000, 2_000, "新闻")
        val wrongDay = ep("w", "昨天", 1_000, 2_000, "新闻")
        val overlap = ep("o", "今天", 1_200, 2_300, "别的标题", ReplayPlatform.QINGTING)
        val titleOnly = ep("n", "今天", 5_000, 6_000, "新闻", ReplayPlatform.QINGTING)
        assertEquals("o", ReplayQueue.matchAlternative(target, listOf(wrongDay, titleOnly, overlap))?.key)
    }

    @Test fun matchAlternativeFallsBackToSameTitleOrNearbyStart() {
        val target = ep("t", "今天", 1_000, 2_000, "新闻")
        val sameTitle = ep("s", "今天", 9_000, 10_000, "新闻", ReplayPlatform.QINGTING)
        assertEquals("s", ReplayQueue.matchAlternative(target, listOf(sameTitle))?.key)
        val nearby = ep("n", "今天", 1_100, 2_100, "x", ReplayPlatform.QINGTING)
        assertEquals("n", ReplayQueue.matchAlternative(target, listOf(nearby))?.key)
        assertNull(ReplayQueue.matchAlternative(target, listOf(ep("f", "今天", 50_000_000, 60_000_000, "x"))))
    }
}
