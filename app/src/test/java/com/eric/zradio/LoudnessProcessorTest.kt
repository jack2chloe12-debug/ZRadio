package com.eric.zradio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import com.eric.zradio.player.LoudnessProcessor
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

class LoudnessProcessorTest {

    private fun makePcmBuffer(samples: ShortArray): ByteBuffer {
        val bb = ByteBuffer.allocateDirect(samples.size * 2).order(ByteOrder.nativeOrder())
        for (s in samples) bb.putShort(s)
        bb.flip()
        return bb
    }

    @Test
    fun bypassModePreservesExactPcmBytesAndComputesLevel() {
        val proc = LoudnessProcessor().apply { enabled = false }
        proc.configure(AudioFormat(44_100, 2, C.ENCODING_PCM_16BIT))
        proc.flush()

        val inputShorts = ShortArray(3000) { i -> if (i % 2 == 0) 8000 else -8000 }
        val input = makePcmBuffer(inputShorts)
        proc.queueInput(input)
        assertEquals(0, input.remaining())

        val out = proc.output
        assertEquals(inputShorts.size * 2, out.remaining())
        val actual = ShortArray(inputShorts.size) { out.short }
        assertArrayEquals(inputShorts, actual)
        assertTrue("expected positive RMS level", proc.currentLevel > 0.05f)
        assertEquals(0f, proc.appliedGainDb, 0.001f)
    }

    @Test
    fun enabledChunkedProcessingMatchesLengthAndSoftLimitsHotPeaks() {
        val proc = LoudnessProcessor().apply {
            enabled = true
            offsetDb = 6f
            seedGainDb(6f)
        }
        proc.configure(AudioFormat(44_100, 2, C.ENCODING_PCM_16BIT))
        proc.flush()

        // Exceed CHUNK_SHORTS (2048) to verify multi-chunk loop boundaries
        val inputShorts = ShortArray(5000) { i -> if (i % 2 == 0) 24000 else -24000 }
        val input = makePcmBuffer(inputShorts)
        proc.queueInput(input)
        assertEquals(0, input.remaining())

        val out = proc.output
        assertEquals(inputShorts.size * 2, out.remaining())
        var maxAbs = 0
        while (out.hasRemaining()) {
            val s = abs(out.short.toInt())
            if (s > maxAbs) maxAbs = s
        }
        assertTrue("output should be audible", maxAbs > 20_000)
        assertTrue("soft limiter should prevent hard clipping overflow", maxAbs <= 32_767)
        assertTrue(proc.hasLearnedGain)
    }
}
