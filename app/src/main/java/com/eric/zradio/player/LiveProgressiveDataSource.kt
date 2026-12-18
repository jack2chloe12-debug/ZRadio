package com.eric.zradio.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Passive telemetry + Range-stripping wrapper around Media3's OkHttpDataSource.
 *
 * Key design invariants:
 * 1. NEVER closes the delegate from another thread (eliminates the v1.13.5 NPE class forever).
 * 2. When [progressiveLive] is true and ExoPlayer retries a dropped live MP3/AAC stream with
 *    `dataSpec.position > 0`, resets position to `0` and length to `C.LENGTH_UNSET` so the
 *    server never receives a nonsensical `Range: bytes=134950-` header (which live servers like
 *    Qingting ignore by returning HTTP 200 with unaligned frames).
 * 3. Passively counts received bytes & last-byte timestamp for non-destructive stall telemetry.
 */
@OptIn(UnstableApi::class)
class LiveProgressiveDataSource(
    private val delegate: DataSource,
    private val progressiveLive: Boolean,
    private val stats: TransferStats = TransferStats()
) : DataSource {

    class TransferStats {
        val bytesReadTotal = AtomicLong(0L)
        val lastByteAtMs = AtomicLong(0L)
        val activeOpens = AtomicInteger(0)

        fun reset(nowMs: Long = System.currentTimeMillis()) {
            bytesReadTotal.set(0L)
            lastByteAtMs.set(nowMs)
        }
    }

    private var openCounted = false

    override fun addTransferListener(transferListener: TransferListener) {
        delegate.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val sanitized = sanitizeDataSpec(dataSpec, progressiveLive)
        if (!openCounted) {
            openCounted = true
            stats.activeOpens.incrementAndGet()
        }
        return try {
            val len = delegate.open(sanitized)
            stats.lastByteAtMs.set(System.currentTimeMillis())
            len
        } catch (e: IOException) {
            releaseOpenCount()
            throw e
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val n = delegate.read(buffer, offset, length)
        if (n > 0) {
            stats.bytesReadTotal.addAndGet(n.toLong())
            stats.lastByteAtMs.set(System.currentTimeMillis())
        }
        return n
    }

    override fun getUri(): Uri? = delegate.uri

    override fun getResponseHeaders(): Map<String, List<String>> = delegate.responseHeaders

    override fun close() {
        releaseOpenCount()
        delegate.close()
    }

    private fun releaseOpenCount() {
        if (openCounted) {
            openCounted = false
            stats.activeOpens.updateAndGet { cur -> if (cur > 0) cur - 1 else 0 }
        }
    }

    class Factory(
        private val delegateFactory: DataSource.Factory,
        private val progressiveLive: Boolean,
        private val stats: TransferStats
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource =
            LiveProgressiveDataSource(delegateFactory.createDataSource(), progressiveLive, stats)
    }

    companion object {
        data class SanitizedValues(
            val position: Long,
            val length: Long,
            val headers: Map<String, String>
        )

        fun sanitizeValues(
            position: Long,
            length: Long,
            headers: Map<String, String>,
            progressiveLive: Boolean
        ): SanitizedValues {
            if (!progressiveLive) return SanitizedValues(position, length, headers)
            val cleanedHeaders = headers.filterKeys { !it.equals("Range", ignoreCase = true) }
            return SanitizedValues(
                position = 0L,
                length = C.LENGTH_UNSET.toLong(),
                headers = cleanedHeaders
            )
        }

        /**
         * Pure function: strips byte-range offset & explicit Range request header
         * on infinite live progressive streams so reconnects always start cleanly at live edge.
         */
        fun sanitizeDataSpec(dataSpec: DataSpec, progressiveLive: Boolean): DataSpec {
            if (!progressiveLive) return dataSpec
            val hasRangeHeader = dataSpec.httpRequestHeaders.keys.any { it.equals("Range", ignoreCase = true) }
            if (dataSpec.position == 0L && dataSpec.length == C.LENGTH_UNSET.toLong() && !hasRangeHeader) {
                return dataSpec
            }
            val cleaned = sanitizeValues(dataSpec.position, dataSpec.length, dataSpec.httpRequestHeaders, true)
            return dataSpec.buildUpon()
                .setPosition(cleaned.position)
                .setLength(cleaned.length)
                .setHttpRequestHeaders(cleaned.headers)
                .build()
        }
    }
}

/**
 * Belt-and-suspenders OkHttp interceptor: strips any `Range` header on non-HLS live audio
 * endpoints (`.mp3`, `.aac`, Revma, shoutcast) so no HTTP layer ever sends Range to a live stream.
 */
class LiveRangeStripInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val req = chain.request()
        val path = req.url.encodedPath.lowercase()
        val isHlsAsset = path.endsWith(".m3u8") || path.endsWith(".ts") || path.endsWith(".m4s")
        if (!isHlsAsset && req.header("Range") != null) {
            val cleaned = req.newBuilder().removeHeader("Range").build()
            return chain.proceed(cleaned)
        }
        return chain.proceed(req)
    }
}
