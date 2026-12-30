package com.example.tts

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Pure Kotlin 16-bit PCM silence trimmer & RIFF WAV encoder.
 * Trims leading and trailing audio below [thresholdDbfs] (default -42.0 dBFS)
 * while preserving a crisp [padMs] breathing pad (default 35 ms).
 */
object TtsSilenceTrimmer {

    const val DEFAULT_THRESHOLD_DBFS = -42.0
    const val DEFAULT_PAD_MS = 35
    const val DEFAULT_TARGET_RMS_DBFS = -16.0
    const val PEAK_LIMIT_CEILING_PCM16 = 29_204

    fun dbfsToAmplitude(dbfs: Double): Int {
        val ratio = 10.0.pow(dbfs / 20.0)
        return (32767.0 * ratio).roundToInt().coerceIn(1, 32767)
    }

    /**
     * Normalizes speech/narration PCM16 RMS loudness to [targetDbfs] (~ -16 dBFS) while
     * soft-limiting any peaks to [peakCeiling] (29,204 = -1.0 dBTP).
     */
    fun normalizeRmsPcm16(
        samples: ShortArray,
        targetDbfs: Double = DEFAULT_TARGET_RMS_DBFS,
        peakCeiling: Int = PEAK_LIMIT_CEILING_PCM16
    ): ShortArray {
        if (samples.isEmpty()) return samples
        var sumSq = 0.0
        var activeCount = 0
        val noiseFloor = 128
        for (s in samples) {
            val v = s.toDouble()
            if (abs(v) >= noiseFloor) {
                sumSq += v * v
                activeCount++
            }
        }
        if (activeCount == 0) {
            for (s in samples) {
                val v = s.toDouble()
                sumSq += v * v
            }
            activeCount = samples.size
        }
        val currentRms = kotlin.math.sqrt(sumSq / activeCount.coerceAtLeast(1))
        if (currentRms < 1.0) return samples
        val targetRms = 32767.0 * 10.0.pow(targetDbfs / 20.0)
        val gain = (targetRms / currentRms).coerceIn(0.45, 3.5)
        val out = ShortArray(samples.size)
        val ceilF = peakCeiling.toDouble()
        val softThresh = ceilF * 0.88
        val knee = (ceilF - softThresh).coerceAtLeast(1.0)
        for (i in samples.indices) {
            val scaled = samples[i] * gain
            val absS = abs(scaled)
            val limited = if (absS <= softThresh) {
                scaled
            } else {
                val excess = (absS - softThresh) / knee
                val compressed = softThresh + knee * kotlin.math.tanh(excess)
                if (scaled >= 0.0) compressed else -compressed
            }
            out[i] = limited.roundToInt().coerceIn(-peakCeiling, peakCeiling).toShort()
        }
        return out
    }

    /**
     * Trims leading and trailing silence from interleaved 16-bit PCM samples.
     * Preserves at least [padMs] before the first active frame and after the last active frame.
     */
    fun trimSilencePcm16(
        samples: ShortArray,
        sampleRate: Int,
        channels: Int,
        thresholdDbfs: Double = DEFAULT_THRESHOLD_DBFS,
        padMs: Int = DEFAULT_PAD_MS
    ): ShortArray {
        if (samples.isEmpty() || sampleRate <= 0 || channels <= 0) return samples
        val totalFrames = samples.size / channels
        if (totalFrames <= 0) return samples

        val thresholdAmp = dbfsToAmplitude(thresholdDbfs)

        var firstActiveFrame = -1
        var lastActiveFrame = -1

        for (frame in 0 until totalFrames) {
            val base = frame * channels
            var framePeak = 0
            for (ch in 0 until channels) {
                val amp = abs(samples[base + ch].toInt())
                if (amp > framePeak) framePeak = amp
            }
            if (framePeak >= thresholdAmp) {
                if (firstActiveFrame == -1) firstActiveFrame = frame
                lastActiveFrame = frame
            }
        }

        if (firstActiveFrame == -1 || lastActiveFrame == -1) {
            // Audio is completely silent; keep minimal 120ms pad or original if shorter
            val minSamples = ((sampleRate * 120L) / 1000L).toInt().coerceAtMost(totalFrames) * channels
            return samples.copyOf(minSamples.coerceAtLeast(0))
        }

        val padFrames = ((sampleRate.toLong() * padMs.coerceAtLeast(0)) / 1000L).toInt()
        val startFrame = (firstActiveFrame - padFrames).coerceIn(0, totalFrames - 1)
        val endFrameInclusive = (lastActiveFrame + padFrames).coerceIn(startFrame, totalFrames - 1)

        val startIdx = startFrame * channels
        val endIdxExclusive = ((endFrameInclusive + 1) * channels).coerceAtMost(samples.size)
        return samples.copyOfRange(startIdx, endIdxExclusive)
    }

    fun writeWavFile(
        outputFile: File,
        samples: ShortArray,
        sampleRate: Int,
        channels: Int
    ) {
        val bytes = encodeWavBytes(samples, sampleRate, channels)
        outputFile.writeBytes(bytes)
    }

    fun encodeWavBytes(
        samples: ShortArray,
        sampleRate: Int,
        channels: Int
    ): ByteArray {
        val dataSize = samples.size * 2
        val totalSize = 44 + dataSize
        val byteRate = sampleRate * channels * 2
        val blockAlign = channels * 2

        val buffer = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)
        // RIFF header
        buffer.put("RIFF".toByteArray(Charsets.US_ASCII))
        buffer.putInt(36 + dataSize)
        buffer.put("WAVE".toByteArray(Charsets.US_ASCII))
        // fmt subchunk
        buffer.put("fmt ".toByteArray(Charsets.US_ASCII))
        buffer.putInt(16) // PCM chunk size
        buffer.putShort(1.toShort()) // AudioFormat = 1 (PCM)
        buffer.putShort(channels.toShort())
        buffer.putInt(sampleRate)
        buffer.putInt(byteRate)
        buffer.putShort(blockAlign.toShort())
        buffer.putShort(16.toShort()) // BitsPerSample
        // data subchunk
        buffer.put("data".toByteArray(Charsets.US_ASCII))
        buffer.putInt(dataSize)
        for (s in samples) {
            buffer.putShort(s)
        }
        return buffer.array()
    }

    fun pcmBytesToShortArray(pcmBytes: ByteArray): ShortArray {
        val count = pcmBytes.size / 2
        val out = ShortArray(count)
        ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(out)
        return out
    }
}
