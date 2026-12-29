package com.eric.zradio

import com.eric.zradio.replay.ReplaySleepTimer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplaySleepTimerTest {
    @Test
    fun zeroOrNegativeMinutesCancels() {
        assertEquals(0L, ReplaySleepTimer.endAt(1_000_000L, 0))
        assertEquals(0L, ReplaySleepTimer.endAt(1_000_000L, -5))
        assertEquals(0L, ReplaySleepTimer.remainingSec(0L, 1_000_000L))
    }

    @Test
    fun countdownRoundsUpAndExpiresAtDeadline() {
        val start = 1_800_000_000_000L
        val end = ReplaySleepTimer.endAt(start, 15)
        assertEquals(start + 15 * 60_000L, end)
        assertEquals(900L, ReplaySleepTimer.remainingSec(end, start))
        assertEquals(1L, ReplaySleepTimer.remainingSec(end, end - 1L))
        assertEquals(0L, ReplaySleepTimer.remainingSec(end, end))
        assertFalse(ReplaySleepTimer.isExpired(end, end - 1L))
        assertTrue(ReplaySleepTimer.isExpired(end, end))
        assertTrue(ReplaySleepTimer.isExpired(end, end + 1_000L))
    }

    @Test
    fun fadesLinearlyOnlyInLastFiveSeconds() {
        val end = 5_000_000L
        assertNull(ReplaySleepTimer.fadeVolume(0L, end))
        assertNull(ReplaySleepTimer.fadeVolume(end, end - 5_001L))
        assertEquals(1f, ReplaySleepTimer.fadeVolume(end, end - 5_000L)!!, 0.001f)
        assertEquals(0.5f, ReplaySleepTimer.fadeVolume(end, end - 2_500L)!!, 0.001f)
        assertEquals(0.05f, ReplaySleepTimer.fadeVolume(end, end - 100L)!!, 0.001f)
        assertNull(ReplaySleepTimer.fadeVolume(end, end))
    }
}
