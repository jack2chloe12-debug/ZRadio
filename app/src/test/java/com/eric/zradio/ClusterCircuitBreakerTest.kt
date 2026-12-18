package com.eric.zradio

import com.eric.zradio.data.CdnClusterClassifier
import com.eric.zradio.player.ClusterCircuitBreaker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClusterCircuitBreakerTest {

    @Test
    fun tripsAfterTwoFailuresAndRecoversAfter15MinuteCooldown() {
        var now = 1_000_000L
        val cb = ClusterCircuitBreaker(clockMs = { now })

        assertFalse(cb.isTripped("qingting-mp3-elb"))
        assertFalse(cb.recordFailure("qingting-mp3-elb", immediateTrip = false))
        assertFalse(cb.isTripped("qingting-mp3-elb"))

        now += 15_000L
        assertTrue(cb.recordFailure("qingting-mp3-elb", immediateTrip = false))
        assertTrue(cb.isTripped("qingting-mp3-elb"))

        // Still cooling down at 14m 59s
        now += 14L * 60L * 1000L + 59_000L
        assertTrue(cb.isTripped("qingting-mp3-elb"))

        // Cooldown expires at 15m 01s
        now += 2_000L
        assertFalse(cb.isTripped("qingting-mp3-elb"))
    }

    @Test
    fun failoverSkipsSameClusterAliasesAndPicksHealthyCluster() {
        var now = 10_000L
        val cb = ClusterCircuitBreaker(clockMs = { now })

        val lines = listOf(
            CdnClusterClassifier.classify("https://lhttp.qtfm.cn/live/4848/64k.mp3"),
            CdnClusterClassifier.classify("http://lhttp.qingting.fm/live/4848/64k.mp3"),
            CdnClusterClassifier.classify("http://ls.qingting.fm/live/4848.m3u8"),
            CdnClusterClassifier.classify("https://live.xmcdn.com/live/256/64.m3u8")
        )

        // Trip qingting-mp3-elb
        cb.recordFailure("qingting-mp3-elb", immediateTrip = true)

        // Failing over from index 0 MUST skip index 1 (same ELB alias!) and jump to index 2 (qingting-hls)
        val next = cb.selectNextFailoverLine(lines, currentLineIndex = 0, triedIndices = setOf(0))
        assertEquals(2, next)

        // If index 2 also trips, must jump to index 3 (ximalaya-hls)
        cb.recordFailure("qingting-hls", immediateTrip = true)
        val next2 = cb.selectNextFailoverLine(lines, currentLineIndex = 2, triedIndices = setOf(0, 2))
        assertEquals(3, next2)
    }

    @Test
    fun recordSuccessClearsPriorFailures() {
        val cb = ClusterCircuitBreaker(clockMs = { 100_000L })
        cb.recordFailure("ximalaya-hls", immediateTrip = true)
        assertTrue(cb.isTripped("ximalaya-hls"))
        cb.recordSuccess("ximalaya-hls")
        assertFalse(cb.isTripped("ximalaya-hls"))
        assertEquals(0, cb.healthOf("ximalaya-hls").recentFailures)
    }
}
