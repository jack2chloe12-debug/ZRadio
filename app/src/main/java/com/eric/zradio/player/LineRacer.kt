package com.eric.zradio.player

import com.eric.zradio.diag.DiagLogger
import com.eric.zradio.model.StreamLine
import com.eric.zradio.model.StreamProtocol
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/**
 * Concurrent multi-cluster Happy-Eyeballs line racer (<= 600ms typical winner).
 *
 * Uses non-blocking OkHttp Call.enqueue + suspendCancellableCoroutine so losing probes
 * abort their sockets in 0ms without ever blocking coroutineScope exit.
 */
class LineRacer(
    baseClient: OkHttpClient,
    private val circuitBreaker: ClusterCircuitBreaker
) {
    data class RaceResult(
        val lineIndex: Int,
        val line: StreamLine,
        val latencyMs: Long?,
        val fromCache: Boolean = false
    )

    private data class CachedProbe(val latencyMs: Long, val timestampMs: Long)

    private val probeClient: OkHttpClient = baseClient.newBuilder()
        .connectTimeout(2000, TimeUnit.MILLISECONDS)
        .readTimeout(2000, TimeUnit.MILLISECONDS)
        .callTimeout(2500, TimeUnit.MILLISECONDS)
        .build()

    private val cache = ConcurrentHashMap<String, CachedProbe>()

    suspend fun selectBestLine(
        lines: List<StreamLine>,
        forcedIndex: Int? = null
    ): RaceResult {
        require(lines.isNotEmpty()) { "Station has no lines" }
        if (forcedIndex != null && forcedIndex in lines.indices) {
            val line = lines[forcedIndex]
            return RaceResult(forcedIndex, line, cachedLatency(line.url), fromCache = true)
        }
        if (lines.size == 1) {
            return RaceResult(0, lines[0], cachedLatency(lines[0].url), fromCache = true)
        }

        val primary = lines[0]
        val primaryCache = cachedLatency(primary.url)
        if (primary.protocol == StreamProtocol.HLS &&
            !circuitBreaker.isTripped(primary.clusterId) &&
            primaryCache != null && primaryCache <= 600L
        ) {
            return RaceResult(0, primary, primaryCache, fromCache = true)
        }

        val candidates = pickDistinctClusterCandidates(lines, maxCandidates = 3)
        if (candidates.size == 1) {
            val (idx, line) = candidates[0]
            return RaceResult(idx, line, cachedLatency(line.url), fromCache = false)
        }

        return withContext(Dispatchers.IO) {
            val winner = raceCandidates(candidates)
            if (winner != null) {
                DiagLogger.log("RACE", "winner=L${winner.lineIndex + 1}[${winner.line.protocol.badge}/${winner.line.clusterLabel}] ${winner.latencyMs}ms (from ${candidates.size} clusters)")
                winner
            } else {
                val (idx, line) = candidates.first()
                DiagLogger.log("RACE", "timeout ${RACE_BUDGET_MS}ms -> fallback L${idx + 1}[${line.clusterLabel}]")
                RaceResult(idx, line, null, fromCache = false)
            }
        }
    }

    private fun pickDistinctClusterCandidates(
        lines: List<StreamLine>,
        maxCandidates: Int
    ): List<Pair<Int, StreamLine>> {
        val seenClusters = HashSet<String>()
        val healthy = mutableListOf<Pair<Int, StreamLine>>()
        for (i in lines.indices) {
            val line = lines[i]
            if (!circuitBreaker.isTripped(line.clusterId) && seenClusters.add(line.clusterId)) {
                healthy.add(i to line)
                if (healthy.size >= maxCandidates) break
            }
        }
        if (healthy.isNotEmpty()) return healthy
        for (i in lines.indices) {
            val line = lines[i]
            if (seenClusters.add(line.clusterId)) {
                healthy.add(i to line)
                if (healthy.size >= maxCandidates) break
            }
        }
        return healthy
    }

    private suspend fun raceCandidates(
        candidates: List<Pair<Int, StreamLine>>
    ): RaceResult? = coroutineScope {
        val ch = Channel<RaceResult?>(candidates.size)
        val jobs = candidates.map { (idx, line) ->
            launch {
                val res = probeSingleAsync(idx, line)
                ch.trySend(res)
            }
        }
        var bestProgressive: RaceResult? = null
        var winner: RaceResult? = null
        val start = System.currentTimeMillis()
        var received = 0
        try {
            val hasHlsCandidate = candidates.any { it.second.protocol == StreamProtocol.HLS }
            while (received < candidates.size) {
                val elapsed = System.currentTimeMillis() - start
                val remaining = (RACE_BUDGET_MS - elapsed).coerceAtLeast(1L)
                val waitBudget = if (bestProgressive != null && hasHlsCandidate) {
                    minOf(remaining, 250L)
                } else {
                    remaining
                }
                val item = withTimeoutOrNull(waitBudget) { ch.receive() }
                if (item == null) {
                    if (bestProgressive != null) {
                        winner = bestProgressive
                        break
                    }
                    if (System.currentTimeMillis() - start >= RACE_BUDGET_MS) break
                    received++
                    continue
                }
                received++
                if (item.line.protocol == StreamProtocol.HLS) {
                    winner = item
                    break
                } else if (bestProgressive == null) {
                    bestProgressive = item
                    if (!hasHlsCandidate) {
                        winner = item
                        break
                    }
                }
            }
        } finally {
            // Instant non-blocking cancellation of all remaining probes
            jobs.forEach { it.cancel() }
            ch.close()
        }
        winner ?: bestProgressive
    }

    private suspend fun probeSingleAsync(index: Int, line: StreamLine): RaceResult? =
        suspendCancellableCoroutine { cont ->
            val t0 = System.currentTimeMillis()
            val req = Request.Builder()
                .url(line.url)
                .header("User-Agent", USER_AGENT)
                .get()
                .build()
            val call = probeClient.newCall(req)
            cont.invokeOnCancellation {
                call.cancel()
            }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (!cont.isActive) return
                    if (!call.isCanceled()) {
                        DiagLogger.log("PROBE_FAIL", "L${index + 1}[${line.clusterId}] ${e.javaClass.simpleName}: ${e.message?.take(60)}")
                    }
                    cont.resume(null)
                }

                override fun onResponse(call: Call, response: Response) {
                    var result: RaceResult? = null
                    try {
                        response.use { resp ->
                            if (!resp.isSuccessful) {
                                if (resp.code in listOf(401, 403, 404, 410)) {
                                    circuitBreaker.recordFailure(line.clusterId, immediateTrip = true)
                                }
                                DiagLogger.log("PROBE_FAIL", "L${index + 1}[${line.clusterId}] HTTP ${resp.code}")
                                return@use
                            }
                            val source = resp.body.source()
                            val hasData = source.request(64)
                            val buf = source.buffer.clone()
                            val previewBytes = minOf(buf.size, 256L).toInt()
                            val preview = if (previewBytes > 0) buf.readUtf8(previewBytes.toLong()).trim() else ""
                            call.cancel()
                            if (!hasData && preview.isEmpty()) return@use
                            val low = preview.lowercase()
                            if (low.startsWith("<!doctype") || low.startsWith("<html")) return@use
                            if (line.protocol == StreamProtocol.HLS && !preview.contains("#EXTM3U")) return@use

                            val ms = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
                            cache[line.url] = CachedProbe(ms, System.currentTimeMillis())
                            circuitBreaker.recordLatency(line.clusterId, ms)
                            result = RaceResult(index, line, ms, fromCache = false)
                        }
                    } catch (ce: CancellationException) {
                        call.cancel()
                        throw ce
                    } catch (_: Throwable) {
                        call.cancel()
                    }
                    if (cont.isActive) cont.resume(result)
                }
            })
        }

    fun cachedLatency(url: String): Long? {
        val c = cache[url] ?: return null
        return if (System.currentTimeMillis() - c.timestampMs <= CACHE_TTL_MS) c.latencyMs else null
    }

    fun clearCache() {
        cache.clear()
    }

    companion object {
        const val USER_AGENT = "ZRadio/2.0 (Android)"
        private const val RACE_BUDGET_MS = 1000L
        private const val CACHE_TTL_MS = 5L * 60L * 1000L
    }
}
