package com.example.audio

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import com.example.model.AudioSpectrumFrame
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Lightweight precomputed RMS amplitude & 60 Hz 8-band spectrum analyzer for Rhyme Check's
 * Layer 2 audio-reactive equalizer, waveform scrubber, and audio tail-spike detector.
 */
object AudioEnvelopeExtractor {

    const val DEFAULT_BIN_COUNT = 96
    const val SPECTRUM_FPS = 60
    const val MAX_SPECTRUM_FRAMES = 54_000 // Up to 15 min @ 60 Hz

    // 8 log-spaced analysis frequencies covering sub/kick (75..140 Hz), vocal (280..3400 Hz), air (6.8 kHz)
    private val BAND_FREQS_HZ = doubleArrayOf(75.0, 140.0, 280.0, 550.0, 1050.0, 2100.0, 3400.0, 6800.0)

    data class ClipAnalysisResult(
        val rmsEnvelope: List<Float> = emptyList(),
        val spectrum60Hz: List<AudioSpectrumFrame> = emptyList(),
        val hasTailSpike: Boolean = false
    )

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
            norm[i] = sqrt(ratio.toDouble()).toFloat().coerceIn(0.04f, 1f)
        }
        return norm.toList()
    }

    /**
     * Pure-Kotlin 60 Hz 8-band Goertzel spectrum analyzer over interleaved PCM16.
     * Populates `lowBand` (40–160 Hz kick/808), `midVoice` (300–3400 Hz vocals), and 8 frequency bins.
     */
    fun computeSpectrumEnvelope60Hz(
        interleavedPcm: ShortArray,
        sampleRate: Int = 48_000,
        channels: Int = 2,
        durationMs: Long = ((interleavedPcm.size / channels.coerceAtLeast(1)) * 1000L) / sampleRate.coerceAtLeast(1)
    ): List<AudioSpectrumFrame> {
        val safeChannels = channels.coerceAtLeast(1)
        val safeRate = sampleRate.coerceAtLeast(8_000)
        val totalFrames = interleavedPcm.size / safeChannels
        if (totalFrames <= 0 || durationMs <= 0L) return emptyList()

        val frameCount = ((durationMs.coerceAtLeast(100L) * SPECTRUM_FPS) / 1000L)
            .toInt()
            .coerceIn(1, MAX_SPECTRUM_FRAMES)
        val rawBands = Array(frameCount) { FloatArray(8) }
        val maxPerBand = FloatArray(8) { 0.0001f }

        // Precompute Goertzel coefficients for 8 frequencies at effective subsampled rate
        val coeffs = DoubleArray(8) { b ->
            val omega = (2.0 * PI * BAND_FREQS_HZ[b]) / safeRate.toDouble()
            2.0 * cos(omega)
        }

        val scratchWindow = 160
        for (sIdx in 0 until frameCount) {
            val startPcm = ((sIdx.toLong() * totalFrames) / frameCount).toInt().coerceIn(0, totalFrames - 1)
            val endPcm = (((sIdx + 1L) * totalFrames) / frameCount).toInt().coerceIn(startPcm + 1, totalFrames)
            val winLen = minOf(scratchWindow, endPcm - startPcm).coerceAtLeast(8)
            for (b in 0 until 8) {
                val c = coeffs[b]
                var s1 = 0.0
                var s2 = 0.0
                for (n in 0 until winLen) {
                    val pcmIdx = (startPcm + n) * safeChannels
                    var mono = 0.0
                    for (ch in 0 until safeChannels) {
                        mono += interleavedPcm[pcmIdx + ch] / 32768.0
                    }
                    mono /= safeChannels
                    val s0 = mono + c * s1 - s2
                    s2 = s1
                    s1 = s0
                }
                val power = (s1 * s1 + s2 * s2 - c * s1 * s2).coerceAtLeast(0.0)
                val mag = sqrt(power).toFloat() / winLen.toFloat()
                rawBands[sIdx][b] = mag
                if (mag > maxPerBand[b]) maxPerBand[b] = mag
            }
        }

        return normalizeSpectrumFrames(rawBands, maxPerBand)
    }

    fun detectTailSpikeFromSpectrum(spectrum60Hz: List<AudioSpectrumFrame>): Boolean {
        if (spectrum60Hz.size < 24) return false
        val tailFrames = minOf(48, spectrum60Hz.size) // ~0.8s @ 60 Hz
        val startTail = spectrum60Hz.size - tailFrames
        var tailPeak = 0f
        var tailEndAvg = 0f
        val veryEndFrames = minOf(12, tailFrames)
        for (i in startTail until spectrum60Hz.size) {
            val mid = spectrum60Hz[i].midVoice
            if (mid > tailPeak) tailPeak = mid
            if (i >= spectrum60Hz.size - veryEndFrames) {
                tailEndAvg += mid
            }
        }
        tailEndAvg /= veryEndFrames.toFloat().coerceAtLeast(1f)
        var bodyAvg = 0f
        for (i in 0 until startTail) {
            bodyAvg += spectrum60Hz[i].midVoice
        }
        bodyAvg /= startTail.toFloat().coerceAtLeast(1f)
        return tailPeak > max(0.36f, bodyAvg * 1.18f) && tailEndAvg > 0.28f
    }

    private fun normalizeSpectrumFrames(
        rawBands: Array<FloatArray>,
        maxPerBand: FloatArray
    ): List<AudioSpectrumFrame> {
        val globalPeak = maxPerBand.maxOrNull()?.coerceAtLeast(0.0001f) ?: 0.0001f
        if (globalPeak <= 0.00015f) return emptyList()
        val smoothBands = FloatArray(8)
        return List(rawBands.size) { i ->
            val bins = List(8) { b ->
                val normPeak = max(maxPerBand[b] * 0.72f + globalPeak * 0.28f, 0.0001f)
                val target = sqrt((rawBands[i][b] / normPeak).coerceIn(0f, 1f).toDouble()).toFloat()
                // Exponential rise fast / smooth decay so bars bounce cleanly without flicker
                val alpha = if (target > smoothBands[b]) 0.58f else 0.24f
                smoothBands[b] = smoothBands[b] + (target - smoothBands[b]) * alpha
                smoothBands[b].coerceIn(0.05f, 1f)
            }
            val lowBand = ((bins[0] * 0.62f) + (bins[1] * 0.38f)).coerceIn(0f, 1f)
            val midVoice = ((bins[2] + bins[3] + bins[4] + bins[5] + bins[6]) / 5f).coerceIn(0f, 1f)
            AudioSpectrumFrame(
                lowBand = lowBand,
                midVoice = midVoice,
                bins = bins
            )
        }
    }

    suspend fun extractClipEnvelope(
        context: Context,
        uri: Uri,
        clipStartMs: Long,
        clipEndMs: Long,
        binCount: Int = DEFAULT_BIN_COUNT
    ): List<Float> = extractClipAnalysis(context, uri, clipStartMs, clipEndMs, binCount).rmsEnvelope

    suspend fun extractWaveformPeaks(
        context: Context,
        uri: Uri,
        clipStartMs: Long,
        clipEndMs: Long,
        binCount: Int = 240
    ): List<Float> = extractClipAnalysis(context, uri, clipStartMs, clipEndMs, binCount).rmsEnvelope

    suspend fun extractClipAnalysis(
        context: Context,
        uri: Uri,
        clipStartMs: Long,
        clipEndMs: Long,
        rmsBinCount: Int = DEFAULT_BIN_COUNT
    ): ClipAnalysisResult = withContext(Dispatchers.IO) {
        val safeStart = clipStartMs.coerceAtLeast(0L)
        val safeEnd = clipEndMs.coerceAtLeast(safeStart + 500L)
        val boundedEnd = minOf(safeEnd, safeStart + 900_000L)
        val spanMs = boundedEnd - safeStart
        val stride = when {
            spanMs > 300_000L -> 16
            spanMs > 90_000L -> 8
            else -> 4
        }
        val specFrameCount = ((spanMs * SPECTRUM_FPS) / 1000L).toInt().coerceIn(8, MAX_SPECTRUM_FRAMES)

        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            if (uri.scheme == "file") {
                val wavFile = uri.path?.let { File(it) }
                if (wavFile != null) {
                    val wavRes = extractWavAnalysisStreaming(wavFile, safeStart, boundedEnd, rmsBinCount, specFrameCount, stride)
                    if (wavRes.rmsEnvelope.isNotEmpty()) return@withContext wavRes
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
            if (audioTrackIdx == -1 || format == null) return@withContext ClipAnalysisResult()
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return@withContext ClipAnalysisResult()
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

            val binSumSq = DoubleArray(rmsBinCount)
            val binCounts = IntArray(rmsBinCount)

            // Streaming 8-band 2-pole resonator state for real-time 60 Hz band accumulation
            val bandFilters = createStreamBandFilters(sampleRate)
            val specSumSq = Array(specFrameCount) { DoubleArray(8) }
            val specCounts = IntArray(specFrameCount)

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
                            val nextRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            if (nextRate != sampleRate) {
                                sampleRate = nextRate
                                bandFilters.indices.forEach { b ->
                                    bandFilters[b] = StreamBandPass.create(BAND_FREQS_HZ[b].toFloat(), q = 1.4f, sampleRate = sampleRate)
                                }
                            }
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

                                if (isFloat) {
                                    val fb = outBuf.order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
                                    for (fIdx in 0 until totalFrames) {
                                        val framePts = pts + fIdx * frameDurUs
                                        val base = fIdx * channels
                                        var mono = 0.0
                                        for (ch in 0 until channels) {
                                            mono += fb.get(base + ch).toDouble()
                                        }
                                        mono /= channels
                                        val mFloat = mono.toFloat()
                                        if (framePts in startUs..endUs) {
                                            val specIdx = (((framePts - startUs) * specFrameCount) / spanUs).toInt()
                                                .coerceIn(0, specFrameCount - 1)
                                            for (b in 0 until 8) {
                                                val bp = bandFilters[b].process(mFloat)
                                                specSumSq[specIdx][b] += bp * bp.toDouble()
                                            }
                                            specCounts[specIdx]++
                                            if (fIdx % stride == 0) {
                                                val bin = (((framePts - startUs) * rmsBinCount) / spanUs).toInt()
                                                    .coerceIn(0, rmsBinCount - 1)
                                                binSumSq[bin] += mono * mono
                                                binCounts[bin]++
                                            }
                                        } else {
                                            for (b in 0 until 8) bandFilters[b].process(mFloat)
                                        }
                                    }
                                } else {
                                    val sb = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                                    for (fIdx in 0 until totalFrames) {
                                        val framePts = pts + fIdx * frameDurUs
                                        val base = fIdx * channels
                                        var mono = 0.0
                                        for (ch in 0 until channels) {
                                            mono += sb.get(base + ch) / 32768.0
                                        }
                                        mono /= channels
                                        val mFloat = mono.toFloat()
                                        if (framePts in startUs..endUs) {
                                            val specIdx = (((framePts - startUs) * specFrameCount) / spanUs).toInt()
                                                .coerceIn(0, specFrameCount - 1)
                                            for (b in 0 until 8) {
                                                val bp = bandFilters[b].process(mFloat)
                                                specSumSq[specIdx][b] += bp * bp.toDouble()
                                            }
                                            specCounts[specIdx]++
                                            if (fIdx % stride == 0) {
                                                val bin = (((framePts - startUs) * rmsBinCount) / spanUs).toInt()
                                                    .coerceIn(0, rmsBinCount - 1)
                                                binSumSq[bin] += mono * mono
                                                binCounts[bin]++
                                            }
                                        } else {
                                            for (b in 0 until 8) bandFilters[b].process(mFloat)
                                        }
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

            val rmsEnv = normalizeBins(binSumSq, binCounts, rmsBinCount)
            val spectrum = buildSpectrumFromAccumulators(specSumSq, specCounts)
            ClipAnalysisResult(
                rmsEnvelope = rmsEnv,
                spectrum60Hz = spectrum,
                hasTailSpike = detectTailSpikeFromSpectrum(spectrum)
            )
        } catch (_: Exception) {
            ClipAnalysisResult()
        } finally {
            try { codec?.stop() } catch (_: Exception) {}
            try { codec?.release() } catch (_: Exception) {}
            try { extractor.release() } catch (_: Exception) {}
        }
    }

    private fun buildSpectrumFromAccumulators(
        specSumSq: Array<DoubleArray>,
        specCounts: IntArray
    ): List<AudioSpectrumFrame> {
        val rawBands = Array(specSumSq.size) { FloatArray(8) }
        val maxPerBand = FloatArray(8) { 0.0001f }
        for (i in specSumSq.indices) {
            val c = specCounts[i]
            if (c <= 0) continue
            for (b in 0 until 8) {
                val rms = sqrt(specSumSq[i][b] / c.toDouble()).toFloat()
                rawBands[i][b] = rms
                if (rms > maxPerBand[b]) maxPerBand[b] = rms
            }
        }
        return normalizeSpectrumFrames(rawBands, maxPerBand)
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

    private fun extractWavAnalysisStreaming(
        file: File,
        startMs: Long,
        endMs: Long,
        rmsBinCount: Int,
        specFrameCount: Int,
        stride: Int
    ): ClipAnalysisResult {
        if (!file.exists() || !file.isFile || file.length() < 44L) return ClipAnalysisResult()
        return try {
            RandomAccessFile(file, "r").use { raf ->
                val hdr12 = ByteArray(12)
                if (raf.read(hdr12) != 12) return ClipAnalysisResult()
                if (String(hdr12, 0, 4, Charsets.US_ASCII) != "RIFF" ||
                    String(hdr12, 8, 4, Charsets.US_ASCII) != "WAVE"
                ) return ClipAnalysisResult()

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
                    val size = ByteBuffer.wrap(chunkHdr, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
                    val bodyStart = raf.filePointer
                    when (id) {
                        "fmt " -> {
                            if (size >= 16L) {
                                val fmtBytes = ByteArray(16)
                                if (raf.read(fmtBytes) != 16) return ClipAnalysisResult()
                                val bb = ByteBuffer.wrap(fmtBytes).order(ByteOrder.LITTLE_ENDIAN)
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
                    return ClipAnalysisResult()
                }

                val bytesPerFrame = channels * 2L
                val totalFileFrames = dataSize / bytesPerFrame
                val startFrame = ((startMs * sampleRate) / 1000L).coerceIn(0L, totalFileFrames)
                val endFrame = ((endMs * sampleRate) / 1000L).coerceIn(startFrame + 1L, totalFileFrames)
                val spanFrames = (endFrame - startFrame).coerceAtLeast(1L)

                raf.seek(dataOffset + startFrame * bytesPerFrame)
                val binSumSq = DoubleArray(rmsBinCount)
                val binCounts = IntArray(rmsBinCount)
                val bandFilters = createStreamBandFilters(sampleRate)
                val specSumSq = Array(specFrameCount) { DoubleArray(8) }
                val specCounts = IntArray(specFrameCount)

                val chunkBuf = ByteArray(minOf(4_096 * channels * 2, 32_768))
                var cursorFrame = startFrame

                while (cursorFrame < endFrame) {
                    val maxFramesThisRead = minOf(chunkBuf.size / (channels * 2), (endFrame - cursorFrame).toInt())
                    val toReadBytes = maxFramesThisRead * channels * 2
                    val readBytes = raf.read(chunkBuf, 0, toReadBytes)
                    if (readBytes <= 0) break
                    val framesRead = readBytes / (channels * 2)
                    if (framesRead <= 0) break

                    val sb = ByteBuffer.wrap(chunkBuf, 0, framesRead * channels * 2)
                        .order(ByteOrder.LITTLE_ENDIAN)
                        .asShortBuffer()
                    for (f in 0 until framesRead) {
                        val relFrame = (cursorFrame - startFrame) + f
                        val base = f * channels
                        var mono = 0.0
                        for (ch in 0 until channels) {
                            mono += sb.get(base + ch) / 32768.0
                        }
                        mono /= channels
                        val mFloat = mono.toFloat()
                        val specIdx = ((relFrame * specFrameCount) / spanFrames).toInt().coerceIn(0, specFrameCount - 1)
                        for (b in 0 until 8) {
                            val bp = bandFilters[b].process(mFloat)
                            specSumSq[specIdx][b] += bp * bp.toDouble()
                        }
                        specCounts[specIdx]++
                        if (f % stride == 0) {
                            val bin = ((relFrame * rmsBinCount) / spanFrames).toInt().coerceIn(0, rmsBinCount - 1)
                            binSumSq[bin] += mono * mono
                            binCounts[bin]++
                        }
                    }
                    cursorFrame += framesRead
                }
                val rmsEnv = normalizeBins(binSumSq, binCounts, rmsBinCount)
                val spectrum = buildSpectrumFromAccumulators(specSumSq, specCounts)
                ClipAnalysisResult(
                    rmsEnvelope = rmsEnv,
                    spectrum60Hz = spectrum,
                    hasTailSpike = detectTailSpikeFromSpectrum(spectrum)
                )
            }
        } catch (_: Exception) {
            ClipAnalysisResult()
        }
    }

    private fun createStreamBandFilters(sampleRate: Int): Array<StreamBandPass> {
        return Array(8) { b ->
            StreamBandPass.create(BAND_FREQS_HZ[b].toFloat(), q = 1.4f, sampleRate = sampleRate)
        }
    }

    private class StreamBandPass(
        private val b0: Float,
        private val b2: Float,
        private val a1: Float,
        private val a2: Float
    ) {
        private var x1 = 0f
        private var x2 = 0f
        private var y1 = 0f
        private var y2 = 0f

        fun process(x: Float): Float {
            val raw = b0 * x + b2 * x2 - a1 * y1 - a2 * y2
            val y = if (raw.isFinite()) raw else 0f
            x2 = x1
            x1 = x
            y2 = y1
            y1 = y
            return y
        }

        companion object {
            fun create(freqHz: Float, q: Float, sampleRate: Int): StreamBandPass {
                val safeRate = sampleRate.coerceAtLeast(8_000).toDouble()
                val clampedFreq = freqHz.toDouble().coerceIn(30.0, safeRate * 0.42)
                val w0 = (2.0 * PI * clampedFreq) / safeRate
                val alpha = kotlin.math.sin(w0) / (2.0 * q.toDouble())
                val a0 = 1.0 + alpha
                val b0 = alpha / a0
                val b2 = -alpha / a0
                val a1 = (-2.0 * cos(w0)) / a0
                val a2 = (1.0 - alpha) / a0
                return StreamBandPass(b0.toFloat(), b2.toFloat(), a1.toFloat(), a2.toFloat())
            }
        }
    }
}
