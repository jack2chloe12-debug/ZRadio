package com.eric.zradio.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.ParserException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.source.BehindLiveWindowException
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import java.io.FileNotFoundException

/**
 * Media3 LoadErrorHandlingPolicy tailored separately for HLS vs progressive live radio:
 * - Fatal HTTP codes (400/401/403/404/410), TLS errors, ParserException and BehindLiveWindowException
 *   fail immediately so RadioEngine can snap to live edge or switch CDN cluster without delay.
 * - Transient network blips retry briefly inside Media3 (up to 3x for HLS segments; 1x for progressive
 *   streams so a broken ELB fails over quickly instead of hanging in silence).
 */
@OptIn(UnstableApi::class)
class LiveErrorPolicy(
    private val isHls: Boolean,
    private val carMode: Boolean
) : DefaultLoadErrorHandlingPolicy() {

    private val backoffMs = longArrayOf(300L, 900L, 1800L, 3000L)

    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        val ex = loadErrorInfo.exception
        if (isFatalForQuickFailover(ex)) return C.TIME_UNSET
        val maxRetries = getMinimumLoadableRetryCount(loadErrorInfo.mediaLoadData.dataType)
        if (loadErrorInfo.errorCount > maxRetries) return C.TIME_UNSET
        val idx = (loadErrorInfo.errorCount - 1).coerceIn(0, backoffMs.lastIndex)
        return backoffMs[idx]
    }

    override fun getMinimumLoadableRetryCount(dataType: Int): Int = when {
        isHls -> if (carMode) 4 else 3
        else -> if (carMode) 2 else 1
    }

    companion object {
        fun isBehindLiveWindow(error: Throwable?): Boolean {
            var cur = error
            var guard = 0
            while (cur != null && guard++ < 12) {
                if (cur is BehindLiveWindowException) return true
                cur = cur.cause
            }
            return false
        }

        fun isFatalForQuickFailover(error: Throwable?): Boolean {
            var cur = error
            var guard = 0
            while (cur != null && guard++ < 12) {
                if (cur is BehindLiveWindowException ||
                    cur is ParserException ||
                    cur is FileNotFoundException ||
                    cur is HttpDataSource.CleartextNotPermittedException
                ) {
                    return true
                }
                if (cur is HttpDataSource.InvalidResponseCodeException) {
                    if (cur.responseCode in listOf(400, 401, 403, 404, 410)) return true
                }
                val name = cur.javaClass.name
                if (name.contains("SSLHandshakeException") ||
                    name.contains("CertPathValidatorException") ||
                    name.contains("CertificateException")
                ) {
                    return true
                }
                cur = cur.cause
            }
            return false
        }
    }
}
