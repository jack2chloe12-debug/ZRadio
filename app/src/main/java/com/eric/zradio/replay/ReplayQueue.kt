package com.eric.zradio.replay

import kotlin.math.abs

/** 回放队列的纯计算：按当天列表（界面同一顺序，最新在前）取上一段/下一段，并为换源找同一段节目。 */
object ReplayQueue {
    fun orderedSameDay(episodes: List<ReplayEpisode>, episode: ReplayEpisode): List<ReplayEpisode> =
        episodes.filter { it.dayLabel == episode.dayLabel }.sortedByDescending { it.startMs }

    fun next(episodes: List<ReplayEpisode>, current: ReplayEpisode): ReplayEpisode? {
        val ordered = orderedSameDay(episodes, current)
        val index = ordered.indexOfFirst { it.key == current.key }
        return if (index >= 0) ordered.getOrNull(index + 1) else null
    }

    fun previous(episodes: List<ReplayEpisode>, current: ReplayEpisode): ReplayEpisode? {
        val ordered = orderedSameDay(episodes, current)
        val index = ordered.indexOfFirst { it.key == current.key }
        return if (index > 0) ordered.getOrNull(index - 1) else null
    }

    /** 换源后按同一时段重叠找节目；无重叠时才用完全同名、最后是最近开始时间的候选。 */
    fun matchAlternative(target: ReplayEpisode, candidates: List<ReplayEpisode>): ReplayEpisode? {
        val sameDay = candidates.filter { it.dayLabel == target.dayLabel }
        if (sameDay.isEmpty()) return null
        val overlap = sameDay.maxByOrNull { overlapMs(target, it) }
        if (overlap != null && overlapMs(target, overlap) > 0L) return overlap
        val sameTitle = sameDay.filter { it.title == target.title }.minByOrNull { abs(it.startMs - target.startMs) }
        if (sameTitle != null) return sameTitle
        return sameDay.minByOrNull { abs(it.startMs - target.startMs) }?.takeIf { abs(it.startMs - target.startMs) <= 10 * 60_000L }
    }

    private fun overlapMs(a: ReplayEpisode, b: ReplayEpisode): Long =
        (minOf(a.endMs, b.endMs) - maxOf(a.startMs, b.startMs)).coerceAtLeast(0L)
}
