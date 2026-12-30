package com.eric.zradio.replay

import android.content.Context

/** 回放断点策略：只记忆「还值得续」的位置，超过 48 小时过期（回听窗口只有昨天/今天）。 */
object ReplayProgressPolicy {
    const val TTL_MS: Long = 48L * 60L * 60L * 1000L
    const val MIN_SAVE_MS: Long = 3_000L
    const val END_GUARD_MS: Long = 5_000L

    fun isExpired(savedAtMs: Long, nowMs: Long): Boolean = savedAtMs <= 0L || nowMs - savedAtMs >= TTL_MS

    fun shouldRemember(positionMs: Long, durationMs: Long): Boolean {
        if (positionMs < MIN_SAVE_MS) return false
        if (durationMs > 0L && positionMs >= durationMs - END_GUARD_MS) return false
        return true
    }

    fun validResume(savedPositionMs: Long, durationMs: Long): Long? {
        if (savedPositionMs < MIN_SAVE_MS) return null
        if (durationMs > 0L && savedPositionMs >= durationMs - END_GUARD_MS) return null
        return savedPositionMs
    }
}

/** 进程被杀/锁屏后仍保留的断点：SharedPreferences 小表，episodeKey -> (position, savedAt)。 */
data class ReplayProgressPoint(val positionMs: Long, val savedAtMs: Long)

class ReplayProgressStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    init { prune(System.currentTimeMillis()) }

    fun loadPoint(episodeKey: String, durationMs: Long, nowMs: Long = System.currentTimeMillis()): ReplayProgressPoint? {
        val savedAt = prefs.getLong(TS_PREFIX + episodeKey, 0L)
        val pos = prefs.getLong(POS_PREFIX + episodeKey, -1L)
        if (savedAt <= 0L || pos < 0L) return null
        if (ReplayProgressPolicy.isExpired(savedAt, nowMs)) { clear(episodeKey); return null }
        val valid = ReplayProgressPolicy.validResume(pos, durationMs) ?: return null
        return ReplayProgressPoint(valid, savedAt)
    }

    fun load(episodeKey: String, durationMs: Long, nowMs: Long = System.currentTimeMillis()): Long? =
        loadPoint(episodeKey, durationMs, nowMs)?.positionMs

    fun save(episodeKey: String, positionMs: Long, durationMs: Long, nowMs: Long = System.currentTimeMillis()) {
        if (!ReplayProgressPolicy.shouldRemember(positionMs, durationMs)) { clear(episodeKey); return }
        prefs.edit()
            .putLong(POS_PREFIX + episodeKey, positionMs)
            .putLong(TS_PREFIX + episodeKey, nowMs)
            .apply()
    }

    fun clear(episodeKey: String) {
        prefs.edit().remove(POS_PREFIX + episodeKey).remove(TS_PREFIX + episodeKey).apply()
    }

    fun prune(nowMs: Long) {
        val expired = prefs.all.entries.filter { (k, v) -> k.startsWith(TS_PREFIX) && v is Long && ReplayProgressPolicy.isExpired(v, nowMs) }
        if (expired.isEmpty()) return
        val e = prefs.edit()
        expired.forEach { (k, _) -> e.remove(k); e.remove(POS_PREFIX + k.removePrefix(TS_PREFIX)) }
        e.apply()
    }

    private companion object {
        const val PREFS_NAME = "zradio_replay_progress"
        const val POS_PREFIX = "pos:"
        const val TS_PREFIX = "at:"
    }
}
