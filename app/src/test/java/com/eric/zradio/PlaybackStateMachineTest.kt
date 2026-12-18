package com.eric.zradio

import com.eric.zradio.data.CdnClusterClassifier
import com.eric.zradio.model.PlaybackSnapshot
import com.eric.zradio.model.PlaybackStatus
import com.eric.zradio.model.Station
import com.eric.zradio.player.PlaybackEvent
import com.eric.zradio.player.PlaybackStateReducer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackStateMachineTest {

    private val station = Station(
        id = 533,
        name = "广州新闻电台",
        lines = listOf(
            CdnClusterClassifier.classify("https://live.xmcdn.com/live/256/64.m3u8"),
            CdnClusterClassifier.classify("http://ls.qingting.fm/live/4848.m3u8")
        )
    )

    @Test
    fun fullLifecycleTransitionsAreDeterministic() {
        var s = PlaybackSnapshot()
        assertEquals(PlaybackStatus.Idle, s.status)

        s = PlaybackStateReducer.reduce(s, PlaybackEvent.StartProbing(station, 2))
        assertTrue(s.status is PlaybackStatus.Probing)
        assertTrue(s.isActive)

        s = PlaybackStateReducer.reduce(s, PlaybackEvent.StartBuffering(station, 0, station.lines[0], 95L))
        assertTrue(s.status is PlaybackStatus.Buffering)
        assertEquals(95L, s.route.latencyMs)

        s = PlaybackStateReducer.reduce(s, PlaybackEvent.PlayerReadyPlaying(18_000L))
        assertEquals(PlaybackStatus.Playing(18_000L), s.status)

        // Failover updates route cleanly and posts notice
        s = PlaybackStateReducer.reduce(s, PlaybackEvent.Failover(0, 1, station.lines[1], "timeout"))
        assertEquals(1, s.route.lineIndex)
        assertNotNull(s.failoverNotice)

        // User pause MUST NOT be clobbered by stray PlayerBuffering callback
        s = PlaybackStateReducer.reduce(s, PlaybackEvent.UserPaused)
        assertEquals(PlaybackStatus.Paused, s.status)
        assertFalse(s.isActive)

        s = PlaybackStateReducer.reduce(s, PlaybackEvent.PlayerBuffering(500L))
        assertEquals(PlaybackStatus.Paused, s.status)

        s = PlaybackStateReducer.reduce(s, PlaybackEvent.ClearNotice)
        assertNull(s.failoverNotice)
    }

    @Test
    fun metricsTickZeroesAudioLevelWhenPaused() {
        var s = PlaybackSnapshot(station = station, status = PlaybackStatus.Paused)
        s = PlaybackStateReducer.reduce(
            s,
            PlaybackEvent.MetricsTick(
                bufferedMs = 5000L,
                listenedSec = 42L,
                sleepRemainingSec = 600L,
                audioLevel = 0.85f,
                autoGainDb = -2.0f,
                totalGainDb = -2.0f
            )
        )
        assertEquals(0f, s.audioLevel, 0.0001f)
        assertEquals(42L, s.listenedSec)
        assertEquals(600L, s.sleepRemainingSec)
    }
}
