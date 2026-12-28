package com.eric.zradio

import com.eric.zradio.replay.ReplayProgressPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplayProgressPolicyTest {
    @Test
    fun expiresAfter48Hours() {
        val now = 1_800_000_000_000L
        assertFalse(ReplayProgressPolicy.isExpired(now - ReplayProgressPolicy.TTL_MS + 1, now))
        assertTrue(ReplayProgressPolicy.isExpired(now - ReplayProgressPolicy.TTL_MS, now))
        assertTrue(ReplayProgressPolicy.isExpired(0L, now))
    }

    @Test
    fun onlyRemembersMeaningfulPositions() {
        assertFalse(ReplayProgressPolicy.shouldRemember(2_999L, 3_600_000L))
        assertTrue(ReplayProgressPolicy.shouldRemember(3_000L, 3_600_000L))
        assertTrue(ReplayProgressPolicy.shouldRemember(3_550_000L, 3_600_000L))
        assertFalse(ReplayProgressPolicy.shouldRemember(3_595_000L, 3_600_000L))
        assertEquals(30_000L, ReplayProgressPolicy.validResume(30_000L, 3_600_000L))
        assertNull(ReplayProgressPolicy.validResume(1_000L, 3_600_000L))
        assertNull(ReplayProgressPolicy.validResume(3_598_000L, 3_600_000L))
    }
}
