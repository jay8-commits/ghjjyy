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
        // Support up to 15 minutes with adaptive subsampling stride while keeping ~1KB bin buffers
        val boundedEnd = minOf(safeEnd, safeStart + 900_000L)
        val spanMs = boundedEnd - safeStart
        val stride = when {
            spanMs > 300_000L -> 16
            spanMs > 90_000L -> 8
            else -> 4
        }

        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            if (uri.scheme == "file") {
                val wavFile = uri.path?.let { java.io.File(it) }
                if (wavFile != null) {
                    val wavEnv = extractWavEnvelopeStreaming(wavFile, safeStart, boundedEnd, binCount, stride)
                    if (wavEnv.isNotEmpty()) return@withContext wavEnv
                }
            }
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
            var idleRetries = 0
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
                                if (pts > endUs + 150_000L) {
                                    codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                    inputDone = true
                                } else {
                                    codec.queueInputBuffer(inIdx, 0, sampleSize, pts, 0)
                                    extractor.advance()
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
                    outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        idleRetries++
                        if (inputDone && idleRetries > 250) {
                            outputDone = true
                        }
                    }
                    outIdx >= 0 -> {
                        idleRetries = 0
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
                                // Subsample directly into fixed bin accumulators (zero PCM list/full-clip buffer)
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

            normalizeBins(binSumSq, binCounts, binCount)
        } catch (_: Exception) {
            emptyList()
        } finally {
            try { codec?.stop() } catch (_: Exception) {}
            try { codec?.release() } catch (_: Exception) {}
            try { extractor.release() } catch (_: Exception) {}
        }
    }

    private fun normalizeBins(binSumSq: DoubleArray, binCounts: IntArray, binCount: Int): List<Float> {
        val rawRms = FloatArray(binCount)
        var maxRms = 0.0001f
        for (i in 0 until binCount) {
            val rms = if (binCounts[i] > 0) sqrt(binSumSq[i] / binCounts[i]).toFloat() else 0f
            rawRms[i] = rms
            if (rms > maxRms) maxRms = rms
        }
        if (maxRms <= 0.0002f) return emptyList()
        return List(binCount) { i ->
            val ratio = (rawRms[i] / maxRms).coerceIn(0f, 1f)
            sqrt(ratio.toDouble()).toFloat().coerceIn(0.05f, 1f)
        }
    }

    private fun extractWavEnvelopeStreaming(
        file: java.io.File,
        startMs: Long,
        endMs: Long,
        binCount: Int,
        stride: Int
    ): List<Float> {
        if (!file.exists() || !file.isFile || file.length() < 44L) return emptyList()
        return try {
            java.io.RandomAccessFile(file, "r").use { raf ->
                val hdr12 = ByteArray(12)
                if (raf.read(hdr12) != 12) return emptyList()
                if (String(hdr12, 0, 4, Charsets.US_ASCII) != "RIFF" ||
                    String(hdr12, 8, 4, Charsets.US_ASCII) != "WAVE"
                ) return emptyList()

                var sampleRate = 0
                var channels = 0
                var audioFormat = 0
                var bitsPerSample = 0
                var dataOffset = -1L
                var dataSize = 0L

                val chunkHdr = ByteArray(8)
                while (raf.filePointer + 8L <= raf.length()) {
                    if (raf.read(chunkHdr) != 8) break
                    val id = String(chunkHdr, 0, 4, Charsets.US_ASCII)
                    val size = java.nio.ByteBuffer.wrap(chunkHdr, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
                    val bodyStart = raf.filePointer
                    when (id) {
                        "fmt " -> {
                            if (size >= 16L) {
                                val fmtBytes = ByteArray(16)
                                if (raf.read(fmtBytes) != 16) return emptyList()
                                val bb = java.nio.ByteBuffer.wrap(fmtBytes).order(ByteOrder.LITTLE_ENDIAN)
                                audioFormat = bb.short.toInt() and 0xFFFF
                                channels = bb.short.toInt() and 0xFFFF
                                sampleRate = bb.int
                                bb.int
                                bb.short
                                bitsPerSample = bb.short.toInt() and 0xFFFF
                            }
                            raf.seek(bodyStart + size + (size and 1L))
                        }
                        "data" -> {
                            dataOffset = bodyStart
                            dataSize = minOf(size, (raf.length() - bodyStart).coerceAtLeast(0L))
                            break
                        }
                        else -> raf.seek(bodyStart + size + (size and 1L))
                    }
                }
                if (audioFormat != 1 || bitsPerSample != 16 || channels <= 0 || sampleRate <= 0 || dataOffset < 0L || dataSize <= 0L) {
                    return emptyList()
                }

                val bytesPerFrame = channels * 2L
                val totalFileFrames = dataSize / bytesPerFrame
                val startFrame = ((startMs * sampleRate) / 1000L).coerceIn(0L, totalFileFrames)
                val endFrame = ((endMs * sampleRate) / 1000L).coerceIn(startFrame + 1L, totalFileFrames)
                val spanFrames = (endFrame - startFrame).coerceAtLeast(1L)

                raf.seek(dataOffset + startFrame * bytesPerFrame)
                val binSumSq = DoubleArray(binCount)
                val binCounts = IntArray(binCount)
                val chunkBuf = ByteArray(minOf(4_096 * channels * 2, 32_768))
                var cursorFrame = startFrame

                while (cursorFrame < endFrame) {
                    val maxFramesThisRead = minOf(chunkBuf.size / (channels * 2), (endFrame - cursorFrame).toInt())
                    val toReadBytes = maxFramesThisRead * channels * 2
                    val readBytes = raf.read(chunkBuf, 0, toReadBytes)
                    if (readBytes <= 0) break
                    val framesRead = readBytes / (channels * 2)
                    if (framesRead <= 0) break

                    val sb = java.nio.ByteBuffer.wrap(chunkBuf, 0, framesRead * channels * 2)
                        .order(ByteOrder.LITTLE_ENDIAN)
                        .asShortBuffer()
                    var f = 0
                    while (f < framesRead) {
                        val relFrame = (cursorFrame - startFrame) + f
                        val bin = ((relFrame * binCount) / spanFrames).toInt().coerceIn(0, binCount - 1)
                        val base = f * channels
                        var mono = 0.0
                        for (ch in 0 until channels) {
                            mono += sb.get(base + ch) / 32768.0
                        }
                        mono /= channels
                        binSumSq[bin] += mono * mono
                        binCounts[bin]++
                        f += stride
                    }
                    cursorFrame += framesRead
                }
                normalizeBins(binSumSq, binCounts, binCount)
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
