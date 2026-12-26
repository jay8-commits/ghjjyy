package com.example.audio

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import com.example.media.MediaVaultItem
import com.example.model.CommentaryStyle
import com.example.model.ProjectMode
import com.example.model.RhymeProject
import com.example.render.RankingTimelineHelper
import com.example.tts.TtsSilenceTrimmer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.tanh

/**
 * Offline 48kHz Stereo 16-bit PCM Audio Pre-Mixer.
 *
 * Normalizes disparate audio sources (22.05kHz/44.1kHz ElevenLabs TTS, Freesound MP3/WAV SFX,
 * BGM loops, and clipped MP4 video audio tracks) to a single 48,000 Hz stereo RIFF WAV master
 * track prior to Media3 Composition muxing, preventing sample-rate drift and multi-track
 * timestamp desync.
 */
object OfflineAudioPreMixer {

    const val TARGET_SAMPLE_RATE = 48_000
    const val TARGET_CHANNELS = 2
    private const val SOFT_CLIP_THRESHOLD = 28_000f

    data class DuckWindow(
        val startMs: Long,
        val endMs: Long,
        val factor: Float = 0.25f
    )

    data class PcmMixEvent(
        val startMs: Long,
        val pcm48kStereo: ShortArray,
        val gain: Float = 1.0f,
        val loopToEnd: Boolean = false,
        val duckWindows: List<DuckWindow> = emptyList()
    )

    /**
     * Pure Kotlin linear resampler + channel normalizer to 48,000 Hz stereo interleaved 16-bit PCM.
     */
    fun resampleTo48kStereoPcm16(
        samples: ShortArray,
        srcRate: Int,
        srcChannels: Int
    ): ShortArray {
        if (samples.isEmpty() || srcRate <= 0 || srcChannels <= 0) return ShortArray(0)
        val inFrames = samples.size / srcChannels
        if (inFrames <= 0) return ShortArray(0)

        if (srcRate == TARGET_SAMPLE_RATE && srcChannels == TARGET_CHANNELS) {
            return samples
        }

        val outFrames = if (srcRate == TARGET_SAMPLE_RATE) {
            inFrames
        } else {
            ((inFrames.toDouble() * TARGET_SAMPLE_RATE.toDouble()) / srcRate.toDouble())
                .roundToInt()
                .coerceAtLeast(1)
        }
        val out = ShortArray(outFrames * TARGET_CHANNELS)
        val step = srcRate.toDouble() / TARGET_SAMPLE_RATE.toDouble()

        for (outIdx in 0 until outFrames) {
            val srcPos = if (srcRate == TARGET_SAMPLE_RATE) outIdx.toDouble() else outIdx * step
            val i0 = srcPos.toInt().coerceIn(0, inFrames - 1)
            val i1 = (i0 + 1).coerceIn(0, inFrames - 1)
            val frac = (srcPos - i0).toFloat()

            val base0 = i0 * srcChannels
            val base1 = i1 * srcChannels

            val l0: Float
            val r0: Float
            val l1: Float
            val r1: Float
            if (srcChannels == 1) {
                val v0 = samples[base0].toFloat()
                val v1 = samples[base1].toFloat()
                l0 = v0; r0 = v0
                l1 = v1; r1 = v1
            } else {
                l0 = samples[base0].toFloat()
                r0 = samples[base0 + 1].toFloat()
                l1 = samples[base1].toFloat()
                r1 = samples[base1 + 1].toFloat()
            }

            val left = (l0 + (l1 - l0) * frac).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            val right = (r0 + (r1 - r0) * frac).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            val outBase = outIdx * 2
            out[outBase] = left.toShort()
            out[outBase + 1] = right.toShort()
        }
        return out
    }

    /**
     * Mixes timed 48kHz stereo PCM events with gain, loop-to-end, ducking envelopes, and soft limiting.
     */
    fun mixEventsToPcm16(
        totalDurationMs: Long,
        events: List<PcmMixEvent>
    ): ShortArray {
        val totalFrames = ((totalDurationMs.coerceAtLeast(100L) * TARGET_SAMPLE_RATE) / 1000L)
            .toInt()
            .coerceAtLeast(1)
        val accum = FloatArray(totalFrames * TARGET_CHANNELS)

        mixChunkRange(
            chunkStartFrame = 0,
            chunkFrames = totalFrames,
            totalFrames = totalFrames,
            events = events,
            outAccum = accum
        )

        val out = ShortArray(accum.size)
        for (i in accum.indices) {
            out[i] = softLimitSample(accum[i])
        }
        return out
    }

    private fun mixChunkRange(
        chunkStartFrame: Int,
        chunkFrames: Int,
        totalFrames: Int,
        events: List<PcmMixEvent>,
        outAccum: FloatArray
    ) {
        outAccum.fill(0f)
        val chunkEndFrame = chunkStartFrame + chunkFrames
        val rampFrames = (TARGET_SAMPLE_RATE * 0.025).toInt().coerceAtLeast(1) // 25ms duck ramp

        for (ev in events) {
            if (ev.pcm48kStereo.size < 2 || ev.gain <= 0.0001f) continue
            val evFrames = ev.pcm48kStereo.size / TARGET_CHANNELS
            val evStartFrame = ((ev.startMs.coerceAtLeast(0L) * TARGET_SAMPLE_RATE) / 1000L).toInt()
            if (evStartFrame >= chunkEndFrame) continue
            val evEndFrame = if (ev.loopToEnd) totalFrames else minOf(totalFrames, evStartFrame + evFrames)
            if (evEndFrame <= chunkStartFrame) continue

            val fStart = maxOf(chunkStartFrame, evStartFrame)
            val fEnd = minOf(chunkEndFrame, evEndFrame)

            for (f in fStart until fEnd) {
                var duck = 1.0f
                if (ev.duckWindows.isNotEmpty()) {
                    val fMs = (f * 1000L) / TARGET_SAMPLE_RATE
                    for (dw in ev.duckWindows) {
                        if (fMs in dw.startMs until dw.endMs) {
                            duck = minOf(duck, dw.factor)
                        } else {
                            // Smooth fade back near edges
                            val dwStartFrame = ((dw.startMs * TARGET_SAMPLE_RATE) / 1000L).toInt()
                            val dwEndFrame = ((dw.endMs * TARGET_SAMPLE_RATE) / 1000L).toInt()
                            if (f in (dwStartFrame - rampFrames) until dwStartFrame) {
                                val t = (dwStartFrame - f).toFloat() / rampFrames.toFloat()
                                duck = minOf(duck, dw.factor + (1f - dw.factor) * t)
                            } else if (f in dwEndFrame until (dwEndFrame + rampFrames)) {
                                val t = (f - dwEndFrame).toFloat() / rampFrames.toFloat()
                                duck = minOf(duck, dw.factor + (1f - dw.factor) * t)
                            }
                        }
                    }
                }
                val gain = ev.gain * duck
                val relFrame = (f - evStartFrame) % evFrames
                val srcIdx = relFrame * 2
                val dstIdx = (f - chunkStartFrame) * 2
                outAccum[dstIdx] += ev.pcm48kStereo[srcIdx] * gain
                outAccum[dstIdx + 1] += ev.pcm48kStereo[srcIdx + 1] * gain
            }
        }
    }

    private fun softLimitSample(v: Float): Short {
        val limited = if (abs(v) <= SOFT_CLIP_THRESHOLD) {
            v
        } else {
            val excess = (abs(v) - SOFT_CLIP_THRESHOLD) / (32767f - SOFT_CLIP_THRESHOLD)
            val shaped = SOFT_CLIP_THRESHOLD + (32767f - SOFT_CLIP_THRESHOLD) * tanh(excess.toDouble()).toFloat()
            if (v >= 0f) shaped else -shaped
        }
        return limited.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
    }

    /**
     * Streams mixed PCM into a standard 48kHz stereo 16-bit RIFF WAV file in 2-second chunks
     * to keep memory flat regardless of total timeline length.
     */
    fun writeMixedWavStreaming(
        outputFile: File,
        totalDurationMs: Long,
        events: List<PcmMixEvent>
    ): Boolean {
        return try {
            val totalFrames = ((totalDurationMs.coerceAtLeast(100L) * TARGET_SAMPLE_RATE) / 1000L)
                .toInt()
                .coerceAtLeast(1)
            val dataBytes = totalFrames * TARGET_CHANNELS * 2
            val header = TtsSilenceTrimmer.encodeWavBytes(ShortArray(0), TARGET_SAMPLE_RATE, TARGET_CHANNELS)
            // Patch RIFF + data sizes in header before streaming
            ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN).apply {
                putInt(4, 36 + dataBytes)
                putInt(40, dataBytes)
            }

            val chunkSizeFrames = TARGET_SAMPLE_RATE * 2 // 2-second chunk (~750 KB FloatArray)
            val accum = FloatArray(chunkSizeFrames * TARGET_CHANNELS)
            val byteBuf = ByteBuffer.allocate(chunkSizeFrames * TARGET_CHANNELS * 2).order(ByteOrder.LITTLE_ENDIAN)

            BufferedOutputStream(FileOutputStream(outputFile), 64 * 1024).use { bos ->
                bos.write(header)
                var frameCursor = 0
                while (frameCursor < totalFrames) {
                    val count = minOf(chunkSizeFrames, totalFrames - frameCursor)
                    mixChunkRange(
                        chunkStartFrame = frameCursor,
                        chunkFrames = count,
                        totalFrames = totalFrames,
                        events = events,
                        outAccum = accum
                    )
                    byteBuf.clear()
                    val sampleCount = count * TARGET_CHANNELS
                    for (i in 0 until sampleCount) {
                        byteBuf.putShort(softLimitSample(accum[i]))
                    }
                    bos.write(byteBuf.array(), 0, sampleCount * 2)
                    frameCursor += count
                }
                bos.flush()
            }
            outputFile.exists() && outputFile.length() > 44L
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Decodes a clipped audio range `[clipStartMs..clipEndMs]` from any SAF/file URI to 48kHz stereo PCM16.
     */
    fun decodeUriSegmentTo48kStereo(
        context: Context,
        uri: Uri,
        clipStartMs: Long = 0L,
        clipEndMs: Long = -1L
    ): ShortArray? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        return try {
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
            if (audioTrackIdx == -1 || format == null) return null
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            extractor.selectTrack(audioTrackIdx)

            val startUs = (clipStartMs.coerceAtLeast(0L)) * 1000L
            val endUs = if (clipEndMs > clipStartMs) clipEndMs * 1000L else Long.MAX_VALUE
            if (startUs > 0L) {
                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            }

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            var sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) format.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 44_100
            var channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 2
            var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT

            val collected = ArrayList<Short>(sampleRate * channels * 4)
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            val timeoutUs = 10_000L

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
                                if (pts > endUs + 200_000L) {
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
                            channels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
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
                                val frameDurUs = (1_000_000L / sampleRate.coerceAtLeast(1))
                                val sampleBytes = if (pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT) 4 else 2
                                val totalSamplesInBuf = info.size / sampleBytes
                                val totalFramesInBuf = totalSamplesInBuf / channels.coerceAtLeast(1)

                                if (pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT) {
                                    val fb = outBuf.order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
                                    for (fIdx in 0 until totalFramesInBuf) {
                                        val framePts = pts + fIdx * frameDurUs
                                        val inRange = framePts >= startUs && framePts <= endUs
                                        for (ch in 0 until channels) {
                                            val s = (fb.get() * 32767f).roundToInt()
                                                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                                            if (inRange) collected.add(s)
                                        }
                                    }
                                } else {
                                    val sb = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                                    for (fIdx in 0 until totalFramesInBuf) {
                                        val framePts = pts + fIdx * frameDurUs
                                        val inRange = framePts >= startUs && framePts <= endUs
                                        for (ch in 0 until channels) {
                                            val s = sb.get()
                                            if (inRange) collected.add(s)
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

            if (collected.isEmpty()) return null
            val raw = ShortArray(collected.size) { collected[it] }
            resampleTo48kStereoPcm16(raw, sampleRate, channels)
        } catch (_: Exception) {
            null
        } finally {
            try { codec?.stop() } catch (_: Exception) {}
            try { codec?.release() } catch (_: Exception) {}
            try { extractor.release() } catch (_: Exception) {}
        }
    }

    /**
     * Pre-mixes a project's audio tracks into a single 48kHz stereo WAV file in `cacheDir`,
     * or returns null for simple pass-through Rhyme Check clips (original audio only).
     */
    suspend fun premixProjectAudio(
        context: Context,
        project: RhymeProject,
        defaultVideoUri: Uri,
        vaultItems: List<MediaVaultItem>,
        freesoundApiKey: String
    ): File? = withContext(Dispatchers.IO) {
        val events = mutableListOf<PcmMixEvent>()
        val totalDurationMs = project.clipDurationMs.coerceAtLeast(500L)

        when (project.mode) {
            ProjectMode.RHYME_CHECK -> {
                val introPath = project.optionalIntroTtsPath
                val introDur = project.optionalIntroDurationMs
                val hasIntro = !introPath.isNullOrBlank() && introDur > 0L && File(introPath).exists()
                val useCustom = project.useReplacementAudio && !project.replacementAudioUri.isNullOrBlank()
                val hasPopupSfx = project.popupSfxEnabled && project.popups.isNotEmpty()
                if (!hasIntro && !useCustom && !hasPopupSfx) {
                    return@withContext null // Keep zero-decode pass-through for single original video audio
                }

                val mainOffsetMs = if (hasIntro) introDur else 0L
                val mainDurMs = (project.clipEndMs - project.clipStartMs).coerceAtLeast(500L)
                val mainUri = if (useCustom) Uri.parse(project.replacementAudioUri) else defaultVideoUri
                val mainStart = if (useCustom) project.audioStartMs.coerceAtLeast(0L) else project.clipStartMs.coerceAtLeast(0L)
                val mainPcm = decodeUriSegmentTo48kStereo(context, mainUri, mainStart, mainStart + mainDurMs)

                // Guard: if we only woke up for popup SFX and main video audio could not be decoded, fall back to pass-through rather than stripping vocals
                if (!hasIntro && !useCustom && mainPcm == null) {
                    return@withContext null
                }

                if (hasIntro) {
                    decodeUriSegmentTo48kStereo(context, Uri.fromFile(File(introPath)))?.let { pcm ->
                        events += PcmMixEvent(startMs = 0L, pcm48kStereo = pcm, gain = 1.0f)
                    }
                }
                if (mainPcm != null) {
                    events += PcmMixEvent(startMs = mainOffsetMs, pcm48kStereo = mainPcm, gain = 1.0f)
                }

                if (hasPopupSfx) {
                    val resolvedPop = FreesoundSfxRepository.resolveSfx(context, "POP_CALLOUT", vaultItems, freesoundApiKey)
                    if (resolvedPop != null) {
                        val popPcm = decodeUriSegmentTo48kStereo(context, resolvedPop.uri)
                        if (popPcm != null) {
                            // Subtle ~-16 dB (0.16 linear) callout pop at each popup start timestamp
                            for (pop in project.popups) {
                                events += PcmMixEvent(
                                    startMs = (mainOffsetMs + pop.startMs).coerceAtLeast(0L),
                                    pcm48kStereo = popPcm,
                                    gain = 0.16f
                                )
                            }
                        }
                    }
                }
            }

            ProjectMode.MOVIE_RECAP -> {
                val duckWindows = mutableListOf<DuckWindow>()
                var cursorMs = 0L
                for (scene in project.scenes) {
                    val dur = scene.activeDurationMs
                    val ttsFile = scene.ttsAudioPath?.let { File(it) }?.takeIf { it.exists() }
                    if (ttsFile != null && scene.ttsDurationMs > 0L) {
                        decodeUriSegmentTo48kStereo(context, Uri.fromFile(ttsFile))?.let { pcm ->
                            events += PcmMixEvent(startMs = cursorMs, pcm48kStereo = pcm, gain = 1.0f)
                            duckWindows += DuckWindow(cursorMs, cursorMs + scene.ttsDurationMs, 0.65f)
                        }
                    }
                    if (project.sfxVolume > 0.005f && !scene.sfxCue.isNullOrBlank()) {
                        val resolved = FreesoundSfxRepository.resolveSfx(context, scene.sfxCue, vaultItems, freesoundApiKey)
                        val sfxUri = resolved?.uri ?: scene.sfxUri?.let { Uri.parse(it) }
                        if (sfxUri != null) {
                            decodeUriSegmentTo48kStereo(context, sfxUri)?.let { sfxPcm ->
                                val triggerMs = (cursorMs + (scene.sfxOffsetSec * 1000.0).toLong()).coerceAtLeast(0L)
                                events += PcmMixEvent(startMs = triggerMs, pcm48kStereo = sfxPcm, gain = project.sfxVolume.coerceIn(0f, 1f))
                            }
                        }
                    }
                    cursorMs += dur
                }
                val bgmUriStr = project.bgmUri
                if (!bgmUriStr.isNullOrBlank() && project.bgmVolume > 0.005f) {
                    decodeUriSegmentTo48kStereo(context, Uri.parse(bgmUriStr))?.let { bgmPcm ->
                        events += PcmMixEvent(
                            startMs = 0L,
                            pcm48kStereo = bgmPcm,
                            gain = project.bgmVolume.coerceIn(0f, 0.45f),
                            loopToEnd = true,
                            duckWindows = duckWindows
                        )
                    }
                }
            }

            ProjectMode.RANKING -> {
                val slots = RankingTimelineHelper.buildTimeline(project)
                val bgmDuckWindows = mutableListOf<DuckWindow>()
                for (slot in slots) {
                    val item = slot.item
                    val itemUri = item.videoUri?.let { Uri.parse(it) } ?: defaultVideoUri
                    val ttsFile = item.commentaryTtsPath?.let { File(it) }?.takeIf { it.exists() }
                    val hasTts = ttsFile != null && item.commentaryDurationMs > 0L

                    val clipDuck = if (hasTts && project.rankingCommentaryStyle == CommentaryStyle.DUCK_OVER_CLIP) {
                        listOf(DuckWindow(slot.clipStartMs, slot.clipStartMs + item.commentaryDurationMs, 0.25f))
                    } else {
                        emptyList()
                    }
                    if (item.clipVolume > 0.005f) {
                        decodeUriSegmentTo48kStereo(
                            context = context,
                            uri = itemUri,
                            clipStartMs = item.clipStartMs.coerceAtLeast(0L),
                            clipEndMs = item.clipEndMs.coerceAtLeast(item.clipStartMs + 500L)
                        )?.let { clipPcm ->
                            events += PcmMixEvent(
                                startMs = slot.clipStartMs,
                                pcm48kStereo = clipPcm,
                                gain = item.clipVolume.coerceIn(0f, 1f),
                                duckWindows = clipDuck
                            )
                        }
                    }

                    if (hasTts && ttsFile != null) {
                        decodeUriSegmentTo48kStereo(context, Uri.fromFile(ttsFile))?.let { ttsPcm ->
                            events += PcmMixEvent(startMs = slot.slotStartMs, pcm48kStereo = ttsPcm, gain = 1.0f)
                            bgmDuckWindows += DuckWindow(slot.slotStartMs, slot.slotStartMs + item.commentaryDurationMs, 0.65f)
                        }
                    }

                    if (project.sfxVolume > 0.005f && !item.sfxCue.isNullOrBlank()) {
                        val resolved = FreesoundSfxRepository.resolveSfx(context, item.sfxCue, vaultItems, freesoundApiKey)
                        val sfxUri = resolved?.uri ?: item.sfxUri?.let { Uri.parse(it) }
                        if (sfxUri != null) {
                            decodeUriSegmentTo48kStereo(context, sfxUri)?.let { sfxPcm ->
                                val triggerMs = (slot.clipStartMs + (item.sfxOffsetSec * 1000.0).toLong()).coerceAtLeast(0L)
                                events += PcmMixEvent(startMs = triggerMs, pcm48kStereo = sfxPcm, gain = project.sfxVolume.coerceIn(0f, 1f))
                            }
                        }
                    }
                }
                val bgmUriStr = project.bgmUri
                if (!bgmUriStr.isNullOrBlank() && project.bgmVolume > 0.005f) {
                    decodeUriSegmentTo48kStereo(context, Uri.parse(bgmUriStr))?.let { bgmPcm ->
                        events += PcmMixEvent(
                            startMs = 0L,
                            pcm48kStereo = bgmPcm,
                            gain = project.bgmVolume.coerceIn(0f, 0.45f),
                            loopToEnd = true,
                            duckWindows = bgmDuckWindows
                        )
                    }
                }
            }

            ProjectMode.REACTION -> {
                val clipDurMs = (project.sourceClipEndMs - project.sourceClipStartMs).coerceAtLeast(500L)
                if (project.sourceVolume > 0.005f) {
                    val sStart = project.sourceClipStartMs.coerceAtLeast(0L)
                    decodeUriSegmentTo48kStereo(context, defaultVideoUri, sStart, sStart + clipDurMs)?.let { srcPcm ->
                        events += PcmMixEvent(startMs = 0L, pcm48kStereo = srcPcm, gain = project.sourceVolume.coerceIn(0f, 1f))
                    }
                }
                if (project.reactorVolume > 0.005f) {
                    val reactorUri = project.reactorVideoUri?.let { Uri.parse(it) } ?: defaultVideoUri
                    val rStart = project.reactorStartMs.coerceAtLeast(0L)
                    decodeUriSegmentTo48kStereo(context, reactorUri, rStart, rStart + clipDurMs)?.let { rPcm ->
                        events += PcmMixEvent(startMs = 0L, pcm48kStereo = rPcm, gain = project.reactorVolume.coerceIn(0f, 1f))
                    }
                }
            }
        }

        if (events.isEmpty()) return@withContext null

        val outFile = File(context.cacheDir, "premix_${project.id}_${System.currentTimeMillis()}.wav")
        if (writeMixedWavStreaming(outFile, totalDurationMs, events)) {
            outFile
        } else {
            outFile.delete()
            null
        }
    }
}
