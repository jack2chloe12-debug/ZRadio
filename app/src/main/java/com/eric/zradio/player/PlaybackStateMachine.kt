package com.eric.zradio.player

import com.eric.zradio.model.PlaybackSnapshot
import com.eric.zradio.model.PlaybackStatus
import com.eric.zradio.model.RouteMetrics
import com.eric.zradio.model.Station
import com.eric.zradio.model.StreamLine

sealed interface PlaybackEvent {
    data class StartProbing(val station: Station, val candidateCount: Int) : PlaybackEvent
    data class StartBuffering(val station: Station, val lineIndex: Int, val line: StreamLine, val latencyMs: Long?) : PlaybackEvent
    data class PlayerReadyPlaying(val bufferedMs: Long) : PlaybackEvent
    data class PlayerBuffering(val bufferedMs: Long) : PlaybackEvent
    data object UserPaused : PlaybackEvent
    data object SystemPaused : PlaybackEvent
    data class Failover(val fromLine: Int, val toLine: Int, val toStream: StreamLine, val reason: String) : PlaybackEvent
    data class ScheduleReconnect(val attempt: Int, val delaySec: Int) : PlaybackEvent
    data class FatalError(val message: String) : PlaybackEvent
    data class MetricsTick(
        val bufferedMs: Long,
        val listenedSec: Long,
        val sleepRemainingSec: Long,
        val audioLevel: Float,
        val autoGainDb: Float,
        val totalGainDb: Float
    ) : PlaybackEvent
    data object ClearNotice : PlaybackEvent
    data object Stopped : PlaybackEvent
}

/**
 * Pure MVI state reducer for ZRadio 2.0 playback state.
 * Guarantees deterministic, exhaustive state transitions without legacy boolean races.
 */
object PlaybackStateReducer {

    fun reduce(current: PlaybackSnapshot, event: PlaybackEvent): PlaybackSnapshot = when (event) {
        is PlaybackEvent.StartProbing -> current.copy(
            station = event.station,
            status = PlaybackStatus.Probing(event.candidateCount),
            listenedSec = if (current.station?.id == event.station.id) current.listenedSec else 0L,
            failoverNotice = null
        )

        is PlaybackEvent.StartBuffering -> current.copy(
            station = event.station,
            status = PlaybackStatus.Buffering(0L),
            route = RouteMetrics(
                lineIndex = event.lineIndex,
                lineCount = event.station.lines.size,
                url = event.line.url,
                protocol = event.line.protocol,
                clusterId = event.line.clusterId,
                clusterLabel = event.line.clusterLabel,
                latencyMs = event.latencyMs,
                bufferedMs = 0L
            ),
            listenedSec = if (current.station?.id == event.station.id) current.listenedSec else 0L
        )

        is PlaybackEvent.PlayerReadyPlaying -> current.copy(
            status = PlaybackStatus.Playing(event.bufferedMs),
            route = current.route.copy(bufferedMs = event.bufferedMs)
        )

        is PlaybackEvent.PlayerBuffering -> {
            if (current.status is PlaybackStatus.Paused || current.status is PlaybackStatus.Idle) {
                current
            } else {
                current.copy(
                    status = PlaybackStatus.Buffering(event.bufferedMs),
                    route = current.route.copy(bufferedMs = event.bufferedMs)
                )
            }
        }

        PlaybackEvent.UserPaused, PlaybackEvent.SystemPaused -> current.copy(
            status = PlaybackStatus.Paused,
            audioLevel = 0f
        )

        is PlaybackEvent.Failover -> current.copy(
            status = PlaybackStatus.Buffering(0L),
            route = current.route.copy(
                lineIndex = event.toLine,
                url = event.toStream.url,
                protocol = event.toStream.protocol,
                clusterId = event.toStream.clusterId,
                clusterLabel = event.toStream.clusterLabel,
                bufferedMs = 0L
            ),
            failoverNotice = "已自动切换至线路 ${event.toLine + 1}（${event.toStream.protocol.badge} · ${event.toStream.clusterLabel}）"
        )

        is PlaybackEvent.ScheduleReconnect -> current.copy(
            status = PlaybackStatus.Reconnecting(event.attempt, event.delaySec),
            audioLevel = 0f
        )

        is PlaybackEvent.FatalError -> current.copy(
            status = PlaybackStatus.Error(event.message),
            audioLevel = 0f
        )

        is PlaybackEvent.MetricsTick -> {
            val updatedStatus = when (current.status) {
                is PlaybackStatus.Playing -> PlaybackStatus.Playing(event.bufferedMs)
                is PlaybackStatus.Buffering -> PlaybackStatus.Buffering(event.bufferedMs)
                else -> current.status
            }
            current.copy(
                status = updatedStatus,
                route = current.route.copy(bufferedMs = event.bufferedMs),
                listenedSec = event.listenedSec,
                sleepRemainingSec = event.sleepRemainingSec,
                audioLevel = if (updatedStatus is PlaybackStatus.Playing) event.audioLevel else 0f,
                autoGainDb = event.autoGainDb,
                totalGainDb = event.totalGainDb
            )
        }

        PlaybackEvent.ClearNotice -> current.copy(failoverNotice = null)

        PlaybackEvent.Stopped -> current.copy(
            status = PlaybackStatus.Idle,
            audioLevel = 0f,
            failoverNotice = null
        )
    }
}
