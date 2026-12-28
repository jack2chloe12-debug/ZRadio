package com.eric.zradio.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Media3 real-time loudness normalizer + soft-knee peak limiter + live audio level meter.
 * Normalizes every radio station around -18 dBFS RMS so switching stations never blasts
 * or whispers, while emitting a smoothed 0..1 level for the Compose live waveform.
 */
@OptIn(UnstableApi::class)
class LoudnessProcessor : BaseAudioProcessor() {

    @Volatile var enabled: Boolean = true
    @Volatile var offsetDb: Float = 0f
    @Volatile var pendingSeedDb: Float = Float.NaN
    @Volatile var autoGainDb: Float = 0f
        private set
    @Volatile var appliedGainDb: Float = 0f
        private set
    @Volatile var learnedGainDb: Float = 0f
        private set
    @Volatile var hasLearnedGain: Boolean = false
        private set
    @Volatile var currentLevel: Float = 0f
        private set

    private var channels = 2
    private var sampleRate = 44100
    private var windowSamples = 4410
    private var windowLeft = 4410
    private var sumSquares = 0.0
    private var windowPeak = 0f
    private var rampGain = 1f
    private var gainStep = 0f
    private var configured = false
    private var chunkBuf = ShortArray(CHUNK_SHORTS)

    fun seedGainDb(db: Float) {
        val clamped = db.coerceIn(AUTO_MIN_DB, AUTO_MAX_DB)
        autoGainDb = clamped
        val total = (clamped + offsetDb).coerceIn(TOTAL_MIN_DB, TOTAL_MAX_DB)
        rampGain = dbToLinear(total)
        appliedGainDb = total
        gainStep = 0f
        windowLeft = windowSamples
    }

    fun resetState() {
        autoGainDb = 0f
        appliedGainDb = 0f
        learnedGainDb = 0f
        hasLearnedGain = false
        currentLevel = 0f
        rampGain = 1f
        gainStep = 0f
        sumSquares = 0.0
        windowPeak = 0f
        windowLeft = windowSamples
    }

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            configured = false
            return AudioFormat.NOT_SET
        }
        channels = inputAudioFormat.channelCount.coerceAtLeast(1)
        sampleRate = inputAudioFormat.sampleRate.coerceAtLeast(8000)
        val frames = (sampleRate / 20).coerceAtLeast(256)
        windowSamples = frames * channels
        windowLeft = windowSamples
        configured = true
        return inputAudioFormat
    }

    override fun onFlush() {
        val seed = pendingSeedDb
        resetState()
        if (!seed.isNaN()) {
            seedGainDb(seed)
            pendingSeedDb = Float.NaN
        }
    }

    override fun onReset() {
        resetState()
        configured = false
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining < 2) return
        if ((remaining and 1) != 0) {
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }
        val out = replaceOutputBuffer(remaining)
        if (!configured) {
            out.put(inputBuffer)
            out.flip()
            return
        }

        val samples = remaining ushr 1
        if (!enabled) {
            // Bulk pass-through copy + decimated RMS sampling to minimize CPU load on head units.
            val startPos = inputBuffer.position()
            var sq = 0.0
            var count = 0
            var idx = 0
            while (idx < samples) {
                val v = inputBuffer.getShort(startPos + (idx shl 1)) * INV_32768
                sq += v * v
                count++
                idx += BYPASS_RMS_STRIDE
            }
            out.put(inputBuffer)
            val rms = sqrt(sq / count.coerceAtLeast(1)).toFloat()
            currentLevel = (currentLevel * 0.6f + (rms * 3.2f).coerceIn(0f, 1f) * 0.4f)
            appliedGainDb = 0f
            out.flip()
            return
        }

        val inShorts = inputBuffer.asShortBuffer()
        val outShorts = out.asShortBuffer()
        val buf = chunkBuf

        var left = windowLeft
        var ramp = rampGain
        var step = gainStep
        var remainingSamples = samples

        while (remainingSamples > 0) {
            val n = minOf(remainingSamples, buf.size)
            inShorts.get(buf, 0, n)
            for (i in 0 until n) {
                if (left <= 0) {
                    val nextTotal = computeNextTotalGainDb()
                    val nextLinear = dbToLinear(nextTotal)
                    step = (nextLinear - ramp) / windowSamples.toFloat()
                    sumSquares = 0.0
                    windowPeak = 0f
                    left = windowSamples
                }
                ramp += step
                val value = buf[i] * INV_32768
                val mag = abs(value)
                sumSquares += (value * value).toDouble()
                if (mag > windowPeak) windowPeak = mag

                var scaled = value * ramp
                val absScaled = abs(scaled)
                if (absScaled > PEAK_CEILING) {
                    val over = ((absScaled - PEAK_CEILING) * INV_HEADROOM).coerceAtMost(1f)
                    val limited = PEAK_CEILING + HEADROOM * (over / (1f + over))
                    scaled = if (scaled < 0f) -limited else limited
                }
                val clamped = scaled.coerceIn(-1f, 1f)
                buf[i] = (clamped * 32767f).roundToInt().toShort()
                left--
            }
            outShorts.put(buf, 0, n)
            remainingSamples -= n
        }

        inputBuffer.position(inputBuffer.limit())
        out.position(0)
        out.limit(remaining)

        windowLeft = left
        rampGain = ramp
        gainStep = step
        appliedGainDb = linearToDb(ramp)
        learnedGainDb = learnedGainDb + (autoGainDb - learnedGainDb) * 0.02f
        hasLearnedGain = true
    }

    private fun computeNextTotalGainDb(): Float {
        val rms = sqrt(sumSquares / windowSamples.coerceAtLeast(1))
        currentLevel = (currentLevel * 0.55f + (rms.toFloat() * 3.6f).coerceIn(0f, 1f) * 0.45f)
        if (rms > 1e-7) {
            val rmsDb = (20.0 * log10(rms)).toFloat()
            if (rmsDb > SILENCE_RMS_DB) {
                val wanted = (TARGET_RMS_DB - rmsDb).coerceIn(AUTO_MIN_DB, AUTO_MAX_DB)
                val coeff = if (wanted < autoGainDb) ATTACK else RELEASE
                autoGainDb += (wanted - autoGainDb) * coeff
            }
        }
        var total = autoGainDb + offsetDb
        if (windowPeak > 0.0001f) {
            val headroom = (20.0 * log10((PEAK_CEILING / windowPeak).toDouble())).toFloat()
            val cap = headroom + OFFSET_HEADROOM_DB
            if (total > cap) total = cap
        }
        return total.coerceIn(TOTAL_MIN_DB, TOTAL_MAX_DB)
    }

    companion object {
        private const val TARGET_RMS_DB = -18f
        private const val AUTO_MAX_DB = 12f
        private const val AUTO_MIN_DB = -24f
        private const val TOTAL_MAX_DB = 18f
        private const val TOTAL_MIN_DB = -30f
        private const val SILENCE_RMS_DB = -52f
        private const val PEAK_CEILING = 0.95f
        private const val HEADROOM = 1f - PEAK_CEILING
        private const val INV_HEADROOM = 1f / HEADROOM
        private const val INV_32768 = 1f / 32768f
        private const val CHUNK_SHORTS = 2048
        private const val BYPASS_RMS_STRIDE = 8
        private const val OFFSET_HEADROOM_DB = 9f
        private const val ATTACK = 0.35f
        private const val RELEASE = 0.08f

        private fun dbToLinear(db: Float): Float = 10.0.pow(db / 20.0).toFloat()
        private fun linearToDb(linear: Float): Float =
            if (linear <= 0.0001f) TOTAL_MIN_DB else (20.0 * log10(linear.toDouble())).toFloat()
    }
}
