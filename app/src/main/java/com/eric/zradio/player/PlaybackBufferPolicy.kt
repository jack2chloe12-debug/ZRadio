package com.eric.zradio.player

/**
 * Pure buffering & STR-wake policies for cold start and head-unit resume stability.
 *
 * Design invariants:
 * 1. Rebuffer threshold is strictly capped <= 3000ms so 1x progressive live streams never deadlock.
 * 2. AudioTrack hardware PCM buffer toggle uses a 600ms..1000ms sweet spot (2.4x..4x Media3 default)
 *    while keeping normal startMs >= 2500ms so AudioTrack never drains ExoPlayer's upstream queue.
 * 3. HLS targetOffsetMs is intentionally NOT overridden so Media3 preserves the playlist's natural
 *    3x targetDuration (18~30s) live cushion.
 * 4. STR wake detection NEVER interrupts an actively playing or recently receiving stream.
 */
object PlaybackBufferPolicy {

    const val COLD_START_GUARD_MS = 20_000L
    const val WAKE_GUARD_MS = 20_000L
    const val STR_DEEP_SLEEP_THRESHOLD_MS = 15_000L
    const val ACTIVE_WAKE_STALL_MS = 3_000L
    const val LONG_PAUSE_RESET_MS = 30_000L
    const val MAX_REBUFFER_MS = 3_000L
    const val TIME_UNSET = Long.MIN_VALUE + 1L

    data class AudioTrackBufferProfile(
        val minPcmBufferDurationUs: Int,
        val maxPcmBufferDurationUs: Int,
        val pcmBufferMultiplicationFactor: Int
    )

    enum class ResumeResetReason {
        NONE,
        STR_SLEEP,
        LONG_PAUSE
    }

    fun audioTrackProfile(largeAudioBuffer: Boolean): AudioTrackBufferProfile = if (largeAudioBuffer) {
        // 600ms..1000ms PCM hardware ring buffer absorbs cold-boot/STR CPU spikes without starving upstream queue.
        AudioTrackBufferProfile(
            minPcmBufferDurationUs = 600_000,
            maxPcmBufferDurationUs = 1_000_000,
            pcmBufferMultiplicationFactor = 4
        )
    } else {
        // Media3 DefaultAudioTrackBufferSizeProvider defaults.
        AudioTrackBufferProfile(
            minPcmBufferDurationUs = 250_000,
            maxPcmBufferDurationUs = 750_000,
            pcmBufferMultiplicationFactor = 4
        )
    }

    fun requiredStartBufferMs(
        carMode: Boolean,
        largeAudioBuffer: Boolean,
        coldOrWakeGuard: Boolean,
        rebuffering: Boolean
    ): Long {
        if (rebuffering) {
            val ms = if (carMode || largeAudioBuffer) 3_000L else 2_400L
            return ms.coerceAtMost(MAX_REBUFFER_MS)
        }
        if (coldOrWakeGuard) {
            return when {
                carMode -> 3_600L
                largeAudioBuffer -> 3_000L
                else -> 2_400L
            }
        }
        return if (carMode || largeAudioBuffer) 2_500L else 1_800L
    }

    /**
     * Mirrors Media3 DefaultLoadControl's live-window safety cap: never require more startup
     * buffer than half of the active targetLiveOffsetUs.
     */
    fun effectiveStartBufferUs(requiredMs: Long, targetLiveOffsetUs: Long): Long {
        val baseUs = requiredMs * 1_000L
        if (targetLiveOffsetUs == TIME_UNSET || targetLiveOffsetUs <= 0L) return baseUs
        return minOf(targetLiveOffsetUs / 2L, baseUs)
    }

    /**
     * Computes actual deep-sleep / STR duration between two clock snapshots.
     * On Android, SystemClock.elapsedRealtime() keeps advancing during STR/deep sleep
     * while SystemClock.uptimeMillis() pauses, so delta of (elapsed - uptime) isolates sleep time
     * without being fooled by NTP wall-clock jumps.
     */
    fun deepSleepDeltaMs(
        prevElapsedMs: Long,
        prevUptimeMs: Long,
        nowElapsedMs: Long,
        nowUptimeMs: Long
    ): Long {
        if (prevElapsedMs <= 0L || prevUptimeMs <= 0L) return 0L
        val prevSleep = prevElapsedMs - prevUptimeMs
        val nowSleep = nowElapsedMs - nowUptimeMs
        return (nowSleep - prevSleep).coerceAtLeast(0L)
    }

    fun evaluateResumeReset(
        pausedElapsedMs: Long,
        nowElapsedMs: Long,
        deepSleepDeltaMs: Long,
        pendingWakeReset: Boolean = false
    ): ResumeResetReason {
        if (pendingWakeReset || deepSleepDeltaMs >= STR_DEEP_SLEEP_THRESHOLD_MS) return ResumeResetReason.STR_SLEEP
        if (pausedElapsedMs > 0L && nowElapsedMs - pausedElapsedMs >= LONG_PAUSE_RESET_MS) {
            return ResumeResetReason.LONG_PAUSE
        }
        return ResumeResetReason.NONE
    }

    /**
     * Only auto-reconnect after STR wake when playback was actively intended (playWhenReady && !userPaused)
     * AND actually stalled (!isPlaying && no bytes for >= ACTIVE_WAKE_STALL_MS).
     * Never interrupts a healthy playing stream or a focus-paused stream.
     */
    fun shouldReconnectActiveOnWake(
        deepSleepDeltaMs: Long,
        playWhenReady: Boolean,
        isPlaying: Boolean,
        userPaused: Boolean,
        msSinceLastByte: Long
    ): Boolean {
        if (deepSleepDeltaMs < STR_DEEP_SLEEP_THRESHOLD_MS) return false
        if (userPaused || !playWhenReady || isPlaying) return false
        return msSinceLastByte >= ACTIVE_WAKE_STALL_MS
    }
}
