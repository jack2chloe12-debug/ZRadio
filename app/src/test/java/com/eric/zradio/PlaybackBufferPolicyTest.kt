package com.eric.zradio

import androidx.media3.common.C
import com.eric.zradio.player.PlaybackBufferPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackBufferPolicyTest {

    @Test
    fun audioTrackProfileUsesSweetSpotWhenToggleEnabled() {
        val large = PlaybackBufferPolicy.audioTrackProfile(largeAudioBuffer = true)
        val normal = PlaybackBufferPolicy.audioTrackProfile(largeAudioBuffer = false)
        assertEquals(600_000, large.minPcmBufferDurationUs)
        assertEquals(1_000_000, large.maxPcmBufferDurationUs)
        assertEquals(250_000, normal.minPcmBufferDurationUs)
        assertEquals(750_000, normal.maxPcmBufferDurationUs)
    }

    @Test
    fun rebufferThresholdNeverExceeds3000msSafetyCap() {
        for (car in listOf(false, true)) {
            for (large in listOf(false, true)) {
                for (guard in listOf(false, true)) {
                    val ms = PlaybackBufferPolicy.requiredStartBufferMs(car, large, guard, rebuffering = true)
                    assertTrue("rebuffer ms=$ms exceeded 3000", ms <= PlaybackBufferPolicy.MAX_REBUFFER_MS)
                }
            }
        }
    }

    @Test
    fun startBufferKeepsHeadroomAboveLargeAudioTrackAndRelaxesAfterGuard() {
        assertEquals(3_600L, PlaybackBufferPolicy.requiredStartBufferMs(carMode = true, largeAudioBuffer = true, coldOrWakeGuard = true, rebuffering = false))
        assertEquals(3_000L, PlaybackBufferPolicy.requiredStartBufferMs(carMode = false, largeAudioBuffer = true, coldOrWakeGuard = true, rebuffering = false))
        // Even after guard expires, largeAudioBuffer keeps >= 2500ms (>= 1.5s above 1000ms AudioTrack max)
        assertEquals(2_500L, PlaybackBufferPolicy.requiredStartBufferMs(carMode = false, largeAudioBuffer = true, coldOrWakeGuard = false, rebuffering = false))
        assertEquals(2_500L, PlaybackBufferPolicy.requiredStartBufferMs(carMode = true, largeAudioBuffer = false, coldOrWakeGuard = false, rebuffering = false))
        assertEquals(1_800L, PlaybackBufferPolicy.requiredStartBufferMs(carMode = false, largeAudioBuffer = false, coldOrWakeGuard = false, rebuffering = false))
    }

    @Test
    fun effectiveStartBufferRespectsHalfTargetLiveOffsetCap() {
        assertEquals(C.TIME_UNSET, PlaybackBufferPolicy.TIME_UNSET)
        // Unset live offset keeps full requiredMs
        assertEquals(3_600_000L, PlaybackBufferPolicy.effectiveStartBufferUs(3_600L, C.TIME_UNSET))
        // Short live window (5s) caps startup threshold to 2.5s instead of stalling
        assertEquals(2_500_000L, PlaybackBufferPolicy.effectiveStartBufferUs(3_600L, 5_000_000L))
        // Wide natural HLS live window (18s) keeps requiredMs (3.6s < 9s)
        assertEquals(3_600_000L, PlaybackBufferPolicy.effectiveStartBufferUs(3_600L, 18_000_000L))
    }

    @Test
    fun deepSleepDeltaRequires15sForStrAndIgnoresBriefDoze() {
        val briefSleep = PlaybackBufferPolicy.deepSleepDeltaMs(
            prevElapsedMs = 10_000L, prevUptimeMs = 10_000L,
            nowElapsedMs = 20_000L, nowUptimeMs = 12_000L
        )
        assertEquals(8_000L, briefSleep)
        assertEquals(
            PlaybackBufferPolicy.ResumeResetReason.NONE,
            PlaybackBufferPolicy.evaluateResumeReset(pausedElapsedMs = 18_000L, nowElapsedMs = 20_000L, deepSleepDeltaMs = briefSleep)
        )

        val strSleep = PlaybackBufferPolicy.deepSleepDeltaMs(
            prevElapsedMs = 10_000L, prevUptimeMs = 10_000L,
            nowElapsedMs = 130_000L, nowUptimeMs = 12_000L
        )
        assertEquals(118_000L, strSleep)
        assertEquals(
            PlaybackBufferPolicy.ResumeResetReason.STR_SLEEP,
            PlaybackBufferPolicy.evaluateResumeReset(pausedElapsedMs = 128_000L, nowElapsedMs = 130_000L, deepSleepDeltaMs = strSleep)
        )
        assertEquals(
            PlaybackBufferPolicy.ResumeResetReason.STR_SLEEP,
            PlaybackBufferPolicy.evaluateResumeReset(pausedElapsedMs = 128_000L, nowElapsedMs = 130_000L, deepSleepDeltaMs = 0L, pendingWakeReset = true)
        )
        assertEquals(
            PlaybackBufferPolicy.ResumeResetReason.LONG_PAUSE,
            PlaybackBufferPolicy.evaluateResumeReset(pausedElapsedMs = 10_000L, nowElapsedMs = 45_000L, deepSleepDeltaMs = 0L)
        )
    }

    @Test
    fun activeWakeReconnectNeverInterruptsHealthyOrFocusPausedPlayback() {
        // Healthy playing audio must NEVER be killed on wake
        assertFalse(PlaybackBufferPolicy.shouldReconnectActiveOnWake(deepSleepDeltaMs = 60_000L, playWhenReady = true, isPlaying = true, userPaused = false, msSinceLastByte = 5_000L))
        // Focus-paused audio (playWhenReady = false) must NEVER auto-start on wake
        assertFalse(PlaybackBufferPolicy.shouldReconnectActiveOnWake(deepSleepDeltaMs = 60_000L, playWhenReady = false, isPlaying = false, userPaused = false, msSinceLastByte = 5_000L))
        // User-paused audio must NEVER auto-start
        assertFalse(PlaybackBufferPolicy.shouldReconnectActiveOnWake(deepSleepDeltaMs = 60_000L, playWhenReady = true, isPlaying = false, userPaused = true, msSinceLastByte = 5_000L))
        // Stream receiving bytes recently must NOT be killed
        assertFalse(PlaybackBufferPolicy.shouldReconnectActiveOnWake(deepSleepDeltaMs = 60_000L, playWhenReady = true, isPlaying = false, userPaused = false, msSinceLastByte = 1_500L))
        // Short sleep (< 15s) must NOT trigger wake reset
        assertFalse(PlaybackBufferPolicy.shouldReconnectActiveOnWake(deepSleepDeltaMs = 10_000L, playWhenReady = true, isPlaying = false, userPaused = false, msSinceLastByte = 5_000L))
        // Real STR wake + stalled active intent DOES reconnect
        assertTrue(PlaybackBufferPolicy.shouldReconnectActiveOnWake(deepSleepDeltaMs = 60_000L, playWhenReady = true, isPlaying = false, userPaused = false, msSinceLastByte = 4_000L))
    }
}
