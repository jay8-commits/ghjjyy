package com.example.audio

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteOrder
import kotlin.math.sqrt

/**
 * Lightweight precomputed RMS amplitude envelope extractor for Rhyme Check's Layer 2
 * audio-reactive equalizer strip. Uses MediaExtractor + MediaCodec bounded sampling on IO
 * without duplicating source files.
 */
object AudioEnvelopeExtractor {

    const val DEFAULT_BIN_COUNT = 96

    fun computeRmsEnvelope(
        interleavedPcm: ShortArray,
        channels: Int = 2,
        binCount: Int = DEFAULT_BIN_COUNT
    ): List<Float> {
        val safeChannels = channels.coerceAtLeast(1)
        val totalFrames = interleavedPcm.size / safeChannels
        if (totalFrames <= 0 || binCount <= 0) return emptyList()

        val rawRms = FloatArray(binCount)
        var maxRms = 0.0001f

        for (bin in 0 until binCount) {
            val startFrame = ((bin.toLong() * totalFrames) / binCount).toInt()
            val endFrame = (((bin + 1L) * totalFrames) / binCount).toInt().coerceAtLeast(startFrame + 1)
                .coerceAtMost(totalFrames)
            var sumSq = 0.0
            var count = 0
            // Stride by max 1..8 frames for speed while keeping accurate RMS shape
            val step = ((endFrame - startFrame) / 128).coerceAtLeast(1)
            var f = startFrame
            while (f < endFrame) {
                var mono = 0.0
                val base = f * safeChannels
                for (ch in 0 until safeChannels) {
                    mono += interleavedPcm[base + ch] / 32768.0
                }
                mono /= safeChannels
                sumSq += mono * mono
                count++
                f += step
            }
            val rms = if (count > 0) sqrt(sumSq / count).toFloat() else 0f
            rawRms[bin] = rms
            if (rms > maxRms) maxRms = rms
        }

        val norm = FloatArray(binCount)
        for (i in 0 until binCount) {
            val ratio = (rawRms[i] / maxRms).coerceIn(0f, 1f)
            // Gentle perceptual curve so quiet vocal phrases still animate clearly
            norm[i] = sqrt(ratio.toDouble()).toFloat().coerceIn(0.04f, 1f)
        }
        return norm.toList()
    }

    suspend fun extractClipEnvelope(
        context: Context,
        uri: Uri,
        clipStartMs: Long,
        clipEndMs: Long,
        binCount: Int = DEFAULT_BIN_COUNT
    ): List<Float> = withContext(Dispatchers.IO) {
        val safeStart = clipStartMs.coerceAtLeast(0L)
        val safeEnd = clipEndMs.coerceAtLeast(safeStart + 500L)
        // Cap decode span at 90s for fast thumbnail-speed waveform analysis
        val boundedEnd = minOf(safeEnd, safeStart + 90_000L)

        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            var audioTrackIdx = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    audioTrackIdx = i
                    format = f
                    break
                }
            }
            if (audioTrackIdx == -1 || format == null) return@withContext emptyList()
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return@withContext emptyList()
            extractor.selectTrack(audioTrackIdx)

            val startUs = safeStart * 1000L
            val endUs = boundedEnd * 1000L
            if (startUs > 0L) {
                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            }

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            var sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) format.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 44_100
            var channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 2
            var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT

            val binSumSq = DoubleArray(binCount)
            val binCounts = IntArray(binCount)
            val spanUs = (endUs - startUs).coerceAtLeast(500_000L)
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            val timeoutUs = 8_000L

            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(timeoutUs)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val sampleSize = extractor.readSampleData(inBuf, 0)
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                val pts = extractor.sampleTime
                                codec.queueInputBuffer(inIdx, 0, sampleSize, pts, 0)
                                extractor.advance()
                                if (pts > endUs + 150_000L) {
                                    inputDone = true
                                }
                            }
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(info, timeoutUs)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = codec.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            pcmEncoding = outFmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        }
                    }
                    outIdx >= 0 -> {
                        if (info.size > 0) {
                            val outBuf = codec.getOutputBuffer(outIdx)
                            if (outBuf != null) {
                                outBuf.position(info.offset)
                                outBuf.limit(info.offset + info.size)
                                val pts = info.presentationTimeUs
                                val frameDurUs = 1_000_000L / sampleRate.coerceAtLeast(1)
                                val isFloat = pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT
                                val sampleBytes = if (isFloat) 4 else 2
                                val totalFrames = (info.size / sampleBytes) / channels
                                // Subsample every 4th frame directly into bin accumulators (zero giant ShortArray alloc)
                                val stride = 4
                                if (isFloat) {
                                    val fb = outBuf.order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
                                    var fIdx = 0
                                    while (fIdx < totalFrames) {
                                        val framePts = pts + fIdx * frameDurUs
                                        if (framePts in startUs..endUs) {
                                            val bin = (((framePts - startUs) * binCount) / spanUs).toInt().coerceIn(0, binCount - 1)
                                            val base = fIdx * channels
                                            var mono = 0.0
                                            for (ch in 0 until channels) {
                                                mono += fb.get(base + ch).toDouble()
                                            }
                                            mono /= channels
                                            binSumSq[bin] += mono * mono
                                            binCounts[bin]++
                                        }
                                        fIdx += stride
                                    }
                                } else {
                                    val sb = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                                    var fIdx = 0
                                    while (fIdx < totalFrames) {
                                        val framePts = pts + fIdx * frameDurUs
                                        if (framePts in startUs..endUs) {
                                            val bin = (((framePts - startUs) * binCount) / spanUs).toInt().coerceIn(0, binCount - 1)
                                            val base = fIdx * channels
                                            var mono = 0.0
                                            for (ch in 0 until channels) {
                                                mono += sb.get(base + ch) / 32768.0
                                            }
                                            mono /= channels
                                            binSumSq[bin] += mono * mono
                                            binCounts[bin]++
                                        }
                                        fIdx += stride
                                    }
                                }
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0 || info.presentationTimeUs >= endUs) {
                            outputDone = true
                        }
                    }
                }
            }

            val rawRms = FloatArray(binCount)
            var maxRms = 0.0001f
            for (i in 0 until binCount) {
                val rms = if (binCounts[i] > 0) sqrt(binSumSq[i] / binCounts[i]).toFloat() else 0f
                rawRms[i] = rms
                if (rms > maxRms) maxRms = rms
            }
            if (maxRms <= 0.0002f) return@withContext emptyList()
            List(binCount) { i ->
                val ratio = (rawRms[i] / maxRms).coerceIn(0f, 1f)
                sqrt(ratio.toDouble()).toFloat().coerceIn(0.05f, 1f)
            }
        } catch (_: Exception) {
            emptyList()
        } finally {
            try { codec?.stop() } catch (_: Exception) {}
            try { codec?.release() } catch (_: Exception) {}
            try { extractor.release() } catch (_: Exception) {}
        }
    }
}
