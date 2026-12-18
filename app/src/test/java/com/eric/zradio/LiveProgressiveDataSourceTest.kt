package com.eric.zradio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import com.eric.zradio.player.LiveProgressiveDataSource
import com.eric.zradio.player.LiveRangeStripInterceptor
import okhttp3.Call
import okhttp3.Connection
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

@OptIn(UnstableApi::class)
class LiveProgressiveDataSourceTest {

    @Test
    fun progressiveLiveStripsPositionAndRangeHeaderOnRetry() {
        val sanitized = LiveProgressiveDataSource.sanitizeValues(
            position = 134_950L,
            length = 65_536L,
            headers = mapOf("Range" to "bytes=134950-", "X-Keep" to "yes"),
            progressiveLive = true
        )

        assertEquals(0L, sanitized.position)
        assertEquals(C.LENGTH_UNSET.toLong(), sanitized.length)
        assertFalse(sanitized.headers.keys.any { it.equals("Range", ignoreCase = true) })
        assertEquals("yes", sanitized.headers["X-Keep"])
    }

    @Test
    fun hlsSegmentPreservesByteRangeAndHeaders() {
        val untouched = LiveProgressiveDataSource.sanitizeValues(
            position = 4096L,
            length = 8192L,
            headers = mapOf("Range" to "bytes=4096-12287"),
            progressiveLive = false
        )

        assertEquals(4096L, untouched.position)
        assertEquals(8192L, untouched.length)
        assertTrue(untouched.headers.containsKey("Range"))
    }

    @Test
    fun okHttpInterceptorStripsRangeOnMp3LiveButKeepsOnHlsTs() {
        val interceptor = LiveRangeStripInterceptor()
        var capturedMp3: Request? = null
        var capturedHls: Request? = null

        val mp3Req = Request.Builder()
            .url("http://lhttp.qingting.fm/live/4848/64k.mp3")
            .header("Range", "bytes=134950-")
            .header("User-Agent", "ZRadio/2.0")
            .build()
        interceptor.intercept(fakeChain(mp3Req) { capturedMp3 = it })
        assertNull(capturedMp3?.header("Range"))
        assertEquals("ZRadio/2.0", capturedMp3?.header("User-Agent"))

        val tsReq = Request.Builder()
            .url("https://ngcdn002.cnr.cn/live/zgzs/300488.ts")
            .header("Range", "bytes=0-65535")
            .build()
        interceptor.intercept(fakeChain(tsReq) { capturedHls = it })
        assertEquals("bytes=0-65535", capturedHls?.header("Range"))
    }

    private fun fakeChain(req: Request, onProceed: (Request) -> Unit): Interceptor.Chain =
        object : Interceptor.Chain {
            override fun request(): Request = req
            override fun proceed(request: Request): Response {
                onProceed(request)
                return Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(ByteArray(0).toResponseBody(null))
                    .build()
            }
            override fun connection(): Connection? = null
            override fun call(): Call = throw UnsupportedOperationException()
            override fun connectTimeoutMillis(): Int = 6000
            override fun withConnectTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
            override fun readTimeoutMillis(): Int = 12000
            override fun withReadTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
            override fun writeTimeoutMillis(): Int = 10000
            override fun withWriteTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
        }
}
