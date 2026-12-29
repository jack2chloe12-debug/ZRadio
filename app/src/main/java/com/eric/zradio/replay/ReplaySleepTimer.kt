package com.eric.zradio.replay

/** 回放定时关闭的纯计算：时间基准为 unix ms，便于单测。 */
object ReplaySleepTimer {
    const val FADE_WINDOW_MS: Long = 5_000L

    fun endAt(nowMs: Long, minutes: Int): Long = if (minutes <= 0) 0L else nowMs + minutes * 60_000L

    fun remainingSec(endAtMs: Long, nowMs: Long): Long {
        if (endAtMs <= 0L) return 0L
        val left = endAtMs - nowMs
        return if (left <= 0L) 0L else (left + 999L) / 1000L
    }

    fun isExpired(endAtMs: Long, nowMs: Long): Boolean = endAtMs > 0L && nowMs >= endAtMs

    /** 结束前 5 秒线性降低音量，其余时间保持 1.0；返回 null 表示不在淡出窗口。 */
    fun fadeVolume(endAtMs: Long, nowMs: Long): Float? {
        if (endAtMs <= 0L) return null
        val left = endAtMs - nowMs
        if (left <= 0L || left > FADE_WINDOW_MS) return null
        return (left / FADE_WINDOW_MS.toFloat()).coerceIn(0.05f, 1f)
    }
}
