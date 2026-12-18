package com.eric.zradio.player

import com.eric.zradio.model.StreamLine
import java.util.concurrent.ConcurrentHashMap

/**
 * Per-CDN-cluster sliding-window circuit breaker with 15-minute cooldown.
 *
 * When a cluster (e.g. "qingting-mp3-elb") suffers repeated stalls or fatal errors within
 * [failureWindowMs], the breaker trips for [cooldownMs] (15 min) so failover skips every
 * alias of that cluster and routes straight to an independent healthy CDN cluster.
 */
class ClusterCircuitBreaker(
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    val cooldownMs: Long = DEFAULT_COOLDOWN_MS,
    val failureWindowMs: Long = DEFAULT_FAILURE_WINDOW_MS,
    val failuresToTrip: Int = DEFAULT_FAILURES_TO_TRIP
) {

    data class ClusterHealth(
        val clusterId: String,
        val recentFailures: Int,
        val trippedUntilMs: Long,
        val avgLatencyMs: Long?
    ) {
        fun isTripped(nowMs: Long): Boolean = nowMs < trippedUntilMs
        fun cooldownRemainingSec(nowMs: Long): Long =
            ((trippedUntilMs - nowMs).coerceAtLeast(0L) + 999L) / 1000L
    }

    private class MutableRecord {
        val failureTimestamps = ArrayDeque<Long>()
        var trippedUntilMs: Long = 0L
        var ewmaLatencyMs: Double? = null
    }

    private val records = ConcurrentHashMap<String, MutableRecord>()

    fun recordLatency(clusterId: String, latencyMs: Long) {
        if (clusterId.isBlank() || latencyMs < 0L) return
        val rec = records.getOrPut(clusterId) { MutableRecord() }
        synchronized(rec) {
            rec.ewmaLatencyMs = rec.ewmaLatencyMs?.let { it * 0.65 + latencyMs * 0.35 } ?: latencyMs.toDouble()
        }
    }

    fun recordSuccess(clusterId: String) {
        if (clusterId.isBlank()) return
        val rec = records[clusterId] ?: return
        synchronized(rec) {
            rec.failureTimestamps.clear()
            rec.trippedUntilMs = 0L
        }
    }

    /**
     * Records a failure or stall on [clusterId].
     * @param immediateTrip true for fatal errors (404/403/parser/dead socket on startup)
     * @return true if the cluster is now tripped (in cooldown)
     */
    fun recordFailure(clusterId: String, immediateTrip: Boolean = false): Boolean {
        if (clusterId.isBlank()) return false
        val now = clockMs()
        val rec = records.getOrPut(clusterId) { MutableRecord() }
        synchronized(rec) {
            pruneOld(rec, now)
            rec.failureTimestamps.addLast(now)
            if (immediateTrip || rec.failureTimestamps.size >= failuresToTrip) {
                rec.trippedUntilMs = now + cooldownMs
                return true
            }
            return now < rec.trippedUntilMs
        }
    }

    fun isTripped(clusterId: String): Boolean {
        val rec = records[clusterId] ?: return false
        val now = clockMs()
        synchronized(rec) {
            if (rec.trippedUntilMs > 0L && now >= rec.trippedUntilMs) {
                // Cooldown expired: allow half-open probe
                rec.trippedUntilMs = 0L
                rec.failureTimestamps.clear()
                return false
            }
            return now < rec.trippedUntilMs
        }
    }

    fun healthOf(clusterId: String): ClusterHealth {
        val now = clockMs()
        val rec = records[clusterId] ?: return ClusterHealth(clusterId, 0, 0L, null)
        synchronized(rec) {
            pruneOld(rec, now)
            val until = if (now >= rec.trippedUntilMs) 0L else rec.trippedUntilMs
            return ClusterHealth(
                clusterId = clusterId,
                recentFailures = rec.failureTimestamps.size,
                trippedUntilMs = until,
                avgLatencyMs = rec.ewmaLatencyMs?.toLong()
            )
        }
    }

    /**
     * Picks the best next line from a different non-tripped cluster than [currentClusterId].
     * Falls back to any untried line if all clusters are tripped.
     */
    fun selectNextFailoverLine(
        lines: List<StreamLine>,
        currentLineIndex: Int,
        triedIndices: Set<Int>
    ): Int? {
        if (lines.size <= 1) return null
        val currentCluster = lines.getOrNull(currentLineIndex)?.clusterId
        // Pass 1: untried line on a DIFFERENT, NON-TRIPPED cluster
        for (i in lines.indices) {
            if (i in triedIndices) continue
            val line = lines[i]
            if (line.clusterId != currentCluster && !isTripped(line.clusterId)) {
                return i
            }
        }
        // Pass 2: any untried line on a NON-TRIPPED cluster
        for (i in lines.indices) {
            if (i in triedIndices) continue
            if (!isTripped(lines[i].clusterId)) return i
        }
        // Pass 3: any untried line on a DIFFERENT cluster (even if cooling down)
        for (i in lines.indices) {
            if (i in triedIndices) continue
            if (lines[i].clusterId != currentCluster) return i
        }
        // Pass 4: any untried line
        for (i in lines.indices) {
            if (i !in triedIndices) return i
        }
        return null
    }

    fun resetAll() {
        records.clear()
    }

    private fun pruneOld(rec: MutableRecord, now: Long) {
        while (rec.failureTimestamps.isNotEmpty() && now - rec.failureTimestamps.first() > failureWindowMs) {
            rec.failureTimestamps.removeFirst()
        }
    }

    companion object {
        const val DEFAULT_COOLDOWN_MS = 15L * 60L * 1000L
        const val DEFAULT_FAILURE_WINDOW_MS = 3L * 60L * 1000L
        const val DEFAULT_FAILURES_TO_TRIP = 2
    }
}
