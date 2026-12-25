package com.example.export

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/**
 * Hardware-friendly PCM 16-bit audio gain processor supporting constant volume scaling
 * (for BGM mixing and dual-track Reaction balancing) as well as optional timed ducking
 * (`duck_over_clip` in Ranking mode).
 */
@OptIn(UnstableApi::class)
class GainAudioProcessor(
    private val gain: Float = 1.0f,
    private val duckedGain: Float = gain,
    private val duckEndMs: Long = 0L
) : BaseAudioProcessor() {

    private var processedFrames: Long = 0L

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val sampleRate = inputAudioFormat.sampleRate.coerceAtLeast(1)
        val channels = inputAudioFormat.channelCount.coerceAtLeast(1)
        val bytesPerFrame = (channels * 2).coerceAtLeast(2)
        val frameCount = remaining / bytesPerFrame
        val out = replaceOutputBuffer(remaining)

        val currentMs = (processedFrames * 1000L) / sampleRate
        val activeGain = if (duckEndMs > 0L && currentMs < duckEndMs) {
            duckedGain.coerceIn(0f, 2f)
        } else {
            gain.coerceIn(0f, 2f)
        }

        if (activeGain == 1.0f) {
            out.put(inputBuffer)
        } else {
            val sampleCount = remaining / 2
            for (i in 0 until sampleCount) {
                val sample = inputBuffer.short
                val scaled = (sample * activeGain).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                out.putShort(scaled.toShort())
            }
            val leftover = remaining % 2
            for (i in 0 until leftover) {
                out.put(inputBuffer.get())
            }
        }

        processedFrames += frameCount
        out.flip()
    }

    override fun onFlush() {
        processedFrames = 0L
    }

    override fun onReset() {
        processedFrames = 0L
    }
}
