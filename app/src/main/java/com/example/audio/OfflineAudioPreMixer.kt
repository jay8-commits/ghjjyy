package com.example.audio

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.example.media.MediaVaultItem
import com.example.media.MediaVaultRepository
import com.example.media.VaultMediaType
import com.example.model.BeatBreak
import com.example.model.CommentaryStyle
import com.example.model.ProjectMode
import com.example.model.RankingBgmVibe
import com.example.model.RankingFlashStyle
import com.example.model.RhymeProject
import com.example.render.RankingHostChoreographer
import com.example.render.RankingTimeline
import com.example.render.RankingTimelineHelper
import com.example.render.RankingTimelinePlan
import com.example.tts.TtsSilenceTrimmer
import com.example.util.ActionTraceLogger
import com.example.util.TraceTag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Offline 48kHz Stereo 16-bit PCM Audio Pre-Mixer (Bounded-Memory Streaming).
 *
 * Streams decoded & resampled PCM tracks chunk-by-chunk (8,192 stereo frames ≈ 32 KB) directly
 * into a 48,000 Hz stereo 16-bit RIFF WAV master track via [BufferedOutputStream] +
 * [RandomAccessFile] header patching, keeping peak heap usage flat (< 15 MB) even on 15+ minute
 * videos and multi-track timelines.
 */
object OfflineAudioPreMixer {

    const val TARGET_SAMPLE_RATE = 48_000
    const val TARGET_CHANNELS = 2
    const val STREAM_CHUNK_FRAMES = 8_192
    private const val RING_CAPACITY_FRAMES = 16_384
    private const val SOFT_CLIP_THRESHOLD = 26_200f
    internal const val MASTER_PEAK_CEILING = 29_204 // -1.0 dBTP
    private const val MAX_DIRECT_SFX_DURATION_MS = 10_000L
    internal const val CLIP_TTS_DUCK_FACTOR = 0.355f // -9.0 dB
    internal const val BGM_TTS_DUCK_FACTOR = 0.63f // -4.0 dB
    internal const val BGM_POST_MEME_SFX_DUCK_FACTOR = 0.501f // -6.0 dB
    internal const val BGM_WHITE_BLOOM_DUCK_FACTOR = 0.631f // -4.0 dB
    internal const val BGM_WHITE_BLOOM_DUCK_MS = 150L
    internal const val SFX_TTS_DUCK_FACTOR = 0.668f // -3.5 dB
    internal const val LOUD_SFX_DUCK_THRESHOLD = 0.40f
    internal const val TTS_TAIL_FADE_MS = 80L

    data class DuckWindow(
        val startMs: Long,
        val endMs: Long,
        val factor: Float = 0.25f,
        val rampMs: Int = 25
    )

    internal fun computeTtsTailFadeStartMs(ttsStartMs: Long, ttsDurationMs: Long, slotEndMs: Long): Long {
        val rawEnd = ttsStartMs + ttsDurationMs.coerceAtLeast(0L)
        val clampedEnd = minOf(rawEnd, slotEndMs.coerceAtLeast(ttsStartMs))
        return (clampedEnd - TTS_TAIL_FADE_MS).coerceAtLeast(ttsStartMs)
    }

    internal fun resolveSfxDuckWindows(sfxGain: Float, ttsWindows: List<DuckWindow>): List<DuckWindow> {
        return if (sfxGain >= LOUD_SFX_DUCK_THRESHOLD && ttsWindows.isNotEmpty()) ttsWindows else emptyList()
    }

    data class PcmMixEvent(
        val startMs: Long,
        val pcm48kStereo: ShortArray,
        val gain: Float = 1.0f,
        val loopToEnd: Boolean = false,
        val duckWindows: List<DuckWindow> = emptyList(),
        val cutFadeStartMs: Long? = null,
        val cutFadeDurationMs: Long = 120L
    )

    data class TtsSpeedFit(
        val speed: Float,
        val fittedDurationMs: Long
    )

    internal fun computeTtsSpeedFit(
        ttsDurationMs: Long,
        availableWindowMs: Long,
        baseSpeed: Float = 1.0f
    ): TtsSpeedFit {
        val safeBase = baseSpeed.coerceIn(0.85f, 1.35f)
        if (ttsDurationMs <= 0L) {
            return TtsSpeedFit(safeBase, 0L)
        }
        val baseScaledDurMs = kotlin.math.round(ttsDurationMs.toDouble() / safeBase.toDouble())
            .toLong()
            .coerceAtLeast(1L)
        if (availableWindowMs <= 220L || baseScaledDurMs <= availableWindowMs - 220L) {
            return TtsSpeedFit(safeBase, baseScaledDurMs)
        }
        val targetDurMs = (availableWindowMs - 80L).coerceAtLeast(250L)
        val rawSpeed = ttsDurationMs.toFloat() / targetDurMs.toFloat()
        val maxFitSpeed = maxOf(safeBase, 1.28f)
        val clampedSpeed = rawSpeed.coerceIn(safeBase, maxFitSpeed)
        val effectiveDurMs = (ttsDurationMs.toDouble() / clampedSpeed.toDouble()).toLong()
            .coerceIn(1L, availableWindowMs.coerceAtLeast(1L))
        return TtsSpeedFit(clampedSpeed, effectiveDurMs)
    }

    @OptIn(UnstableApi::class)
    internal fun timeScaleStereoPcm16(
        pcm48kStereo: ShortArray,
        speed: Float,
        pitch: Float = 1.0f,
        sampleRate: Int = TARGET_SAMPLE_RATE
    ): ShortArray {
        val clampedSpeed = speed.coerceIn(0.85f, 1.35f)
        val clampedPitch = pitch.coerceIn(0.80f, 1.25f)
        if (pcm48kStereo.isEmpty() || (abs(clampedSpeed - 1.0f) <= 0.001f && abs(clampedPitch - 1.0f) <= 0.001f)) {
            return pcm48kStereo.copyOf()
        }
        val sonic = SonicAudioProcessor().apply {
            setSpeed(clampedSpeed)
            setPitch(clampedPitch)
            configure(AudioProcessor.AudioFormat(sampleRate, TARGET_CHANNELS, C.ENCODING_PCM_16BIT))
            flush(AudioProcessor.StreamMetadata.DEFAULT)
        }
        val totalFrames = pcm48kStereo.size / TARGET_CHANNELS
        val chunkFrames = STREAM_CHUNK_FRAMES
        val inBuf = ByteBuffer.allocateDirect(chunkFrames * TARGET_CHANNELS * 2).order(ByteOrder.nativeOrder())
        val outChunks = mutableListOf<ShortArray>()
        var totalOutSamples = 0
        fun drain() {
            while (true) {
                val out = sonic.getOutput()
                if (!out.hasRemaining()) break
                val samples = out.remaining() / 2
                if (samples <= 0) {
                    out.position(out.limit())
                    break
                }
                val arr = ShortArray(samples)
                out.asShortBuffer().get(arr)
                out.position(out.limit())
                outChunks += arr
                totalOutSamples += samples
            }
        }
        try {
            var cursor = 0
            while (cursor < totalFrames) {
                val n = minOf(chunkFrames, totalFrames - cursor)
                inBuf.clear()
                inBuf.asShortBuffer().put(pcm48kStereo, cursor * TARGET_CHANNELS, n * TARGET_CHANNELS)
                inBuf.limit(n * TARGET_CHANNELS * 2)
                sonic.queueInput(inBuf)
                drain()
                cursor += n
            }
            sonic.queueEndOfStream()
            drain()
        } finally {
            try {
                sonic.reset()
            } catch (_: Exception) {
            }
        }
        val result = ShortArray(totalOutSamples)
        var pos = 0
        for (chunk in outChunks) {
            System.arraycopy(chunk, 0, result, pos, chunk.size)
            pos += chunk.size
        }
        return result
    }

    internal fun pitchShiftStereoPcm16(
        pcm48kStereo: ShortArray,
        pitch: Float,
        sampleRate: Int = TARGET_SAMPLE_RATE
    ): ShortArray = timeScaleStereoPcm16(
        pcm48kStereo = pcm48kStereo,
        speed = 1.0f,
        pitch = pitch.coerceIn(0.85f, 1.15f),
        sampleRate = sampleRate
    )

    internal fun applyAntiMusicEqStereoPcm16(
        pcm48kStereo: ShortArray,
        sampleRate: Int = TARGET_SAMPLE_RATE
    ): ShortArray {
        if (pcm48kStereo.isEmpty()) return ShortArray(0)
        val out = pcm48kStereo.copyOf()
        val frames = out.size / TARGET_CHANNELS
        if (frames <= 0) return out
        val hpf = StereoBiquadFilter.createHighPass(140f, 0.707f, sampleRate)
        val lpf = StereoBiquadFilter.createLowPass(6000f, 0.707f, sampleRate)
        hpf.processStereoShortsInPlace(out, frames)
        lpf.processStereoShortsInPlace(out, frames)
        return out
    }

    fun resolveRankingClipPitch(project: RhymeProject, clipIndex: Int): Float {
        if (!project.clipPitchAutoVary) {
            return project.clipAudioPitch.coerceIn(0.85f, 1.15f)
        }
        val seed = RankingHostChoreographer.seedFromTitle(project.rankingTitleLine1, project.rankingTitleLine2)
        return if (((seed + clipIndex) and 1) == 0) 0.97f else 1.03f
    }

    internal fun computeRankingBgmEpisodeSeed(project: RhymeProject, slotCount: Int): Long {
        val baseSeed = RankingHostChoreographer.seedFromTitle(
            project.rankingTitleLine1,
            project.rankingTitleLine2
        ).toLong()
        return baseSeed + (slotCount.toLong() * 131L)
    }

    internal fun computeRankingWhiteBloomDuckWindows(
        project: RhymeProject,
        timeline: RankingTimeline
    ): List<DuckWindow> {
        val out = mutableListOf<DuckWindow>()
        val clipSpeed = project.clipPlaybackSpeed.coerceIn(1.0f, 1.08f)
        for (slot in timeline.slots) {
            if (project.flashStyle == RankingFlashStyle.WHITE_BLOOM &&
                (slot.displayOrderIndex > 0 || timeline.teaserSegment != null)
            ) {
                val startMs = slot.flashStartMs.coerceAtLeast(0L)
                out += DuckWindow(
                    startMs = startMs,
                    endMs = startMs + BGM_WHITE_BLOOM_DUCK_MS,
                    factor = BGM_WHITE_BLOOM_DUCK_FACTOR,
                    rampMs = 20
                )
            }
            if (slot.item.climaxBwDrop) {
                val bwWindow = RankingTimelinePlan.resolveClimaxBwWindowMs(slot.item, project.sfxVolume)
                if (bwWindow != null) {
                    val bwOutOffset = RankingTimelinePlan.scaleOffsetMsForSpeed(bwWindow.first, clipSpeed)
                    val freezeShift = if (slot.hasFreezeHold && bwWindow.first >= slot.freezeSourceRelMs) {
                        slot.freezeHoldDurationMs
                    } else {
                        0L
                    }
                    val entryMs = (slot.clipStartMs + bwOutOffset + freezeShift).coerceAtLeast(0L)
                    out += DuckWindow(
                        startMs = entryMs,
                        endMs = entryMs + BGM_WHITE_BLOOM_DUCK_MS,
                        factor = BGM_WHITE_BLOOM_DUCK_FACTOR,
                        rampMs = 20
                    )
                }
            }
            if (slot.hasPostClipMemePhase) {
                val phaseCStart = slot.phaseCStartMs.coerceAtLeast(0L)
                out += DuckWindow(
                    startMs = phaseCStart,
                    endMs = phaseCStart + BGM_WHITE_BLOOM_DUCK_MS,
                    factor = BGM_WHITE_BLOOM_DUCK_FACTOR,
                    rampMs = 20
                )
            }
        }
        return out
    }

    internal fun resolveRankingBgmMixSpec(
        project: RhymeProject,
        timeline: RankingTimeline,
        vaultItems: List<MediaVaultItem>,
        duckWindows: List<DuckWindow>
    ): MixTrackSpec? {
        if (project.bgmVolume <= 0.005f) return null
        val explicitBgmUriStr = project.bgmUri?.takeIf { it.isNotBlank() }
        if (explicitBgmUriStr != null) {
            return MixTrackSpec.UriSegment(
                uri = Uri.parse(explicitBgmUriStr),
                startMs = 0L,
                gain = project.bgmVolume.coerceIn(0f, 0.45f),
                loopToEnd = true,
                duckWindows = duckWindows
            )
        }
        val titleSeed = RankingHostChoreographer.seedFromTitle(
            project.rankingTitleLine1,
            project.rankingTitleLine2
        )
        if (project.usesAutoVaultBgm) {
            val bgmSeed = computeRankingBgmEpisodeSeed(project, timeline.slots.size)
            val vaultBgm = MediaVaultRepository.pickRankingBgmTrack(vaultItems, bgmSeed)
            if (vaultBgm != null) {
                return MixTrackSpec.UriSegment(
                    uri = Uri.parse(vaultBgm.uri),
                    startMs = 0L,
                    gain = project.bgmVolume.coerceIn(0f, 0.45f),
                    loopToEnd = true,
                    duckWindows = duckWindows
                )
            }
            if (!project.allowProceduralBgmFallback) {
                return null
            }
            val autoGain = project.bgmVolume.coerceIn(0.05f, 0.30f)
            return MixTrackSpec.ProceduralRankingBgm(
                seed = titleSeed,
                vibe = project.bgmVibe,
                startMs = 0L,
                gain = autoGain,
                loopToEnd = true,
                duckWindows = duckWindows
            )
        }
        if (project.autoProceduralBgm) {
            val autoGain = project.bgmVolume.coerceIn(0.05f, 0.30f)
            return MixTrackSpec.ProceduralRankingBgm(
                seed = titleSeed,
                vibe = project.bgmVibe,
                startMs = 0L,
                gain = autoGain,
                loopToEnd = true,
                duckWindows = duckWindows
            )
        }
        return null
    }

    data class ScheduledRankingSfx(
        val triggerMs: Long,
        val cue: String,
        val gain: Float,
        val fallbackUri: String? = null,
        val isFlashTransition: Boolean = false,
        val cutFadeStartMs: Long? = null,
        val isFreezeFoley: Boolean = false
    )

    fun computeRankingSfxSchedule(project: RhymeProject): List<ScheduledRankingSfx> {
        val timeline = RankingTimelinePlan.build(project)
        val slots = timeline.slots
        if (slots.isEmpty()) return emptyList()
        val out = mutableListOf<ScheduledRankingSfx>()

        if (timeline.teaserSegment != null) {
            val teaserGain = (project.rankingFlashSfxVolume.takeIf { it > 0.05f } ?: 0.55f) * 0.72f
            out += ScheduledRankingSfx(
                triggerMs = 0L,
                cue = "TENSION_RISER",
                gain = teaserGain.coerceIn(0.15f, 0.70f),
                isFlashTransition = true,
                cutFadeStartMs = timeline.teaserSegment.outputEndMs
            )
        }

        val flashCue = project.rankingFlashSfx.trim()
        val flashVol = project.rankingFlashSfxVolume.coerceIn(0f, 1f)
        val emitFlash = slots.size >= 2 && flashCue.isNotEmpty() && flashVol > 0.005f

        for (slot in slots) {
            if (emitFlash && (slot.displayOrderIndex > 0 || timeline.teaserSegment != null)) {
                out += ScheduledRankingSfx(
                    triggerMs = slot.flashStartMs.coerceAtLeast(0L),
                    cue = flashCue,
                    gain = flashVol,
                    isFlashTransition = true,
                    cutFadeStartMs = null
                )
            }
            if (slot.hasFreezeHold && project.sfxVolume > 0.005f) {
                out += ScheduledRankingSfx(
                    triggerMs = slot.freezeOutputStartMs.coerceAtLeast(0L),
                    cue = "WHOOSH_CUT",
                    gain = (0.10f * project.sfxVolume.coerceIn(0.5f, 1f)).coerceIn(0.05f, 0.10f),
                    isFlashTransition = false,
                    cutFadeStartMs = slot.freezeOutputEndMs,
                    isFreezeFoley = true
                )
            }
            val nextSlot = slots.getOrNull(slot.displayOrderIndex + 1)
            val clipCutFadeMs = if (project.rankingSfxCutOnTransition) {
                when {
                    slot.hasPostClipMemePhase -> slot.phaseBEndMs.coerceAtLeast(0L)
                    nextSlot != null -> nextSlot.flashStartMs.coerceAtLeast(0L)
                    else -> null
                }
            } else {
                null
            }
            val item = slot.item
            val events = item.resolvedSfxEvents(project.sfxVolume)
            for (ev in events) {
                val effectiveVol = (ev.volume ?: project.sfxVolume).coerceIn(0f, 1f)
                val cue = ev.sfxCue.trim()
                if (effectiveVol > 0.005f && cue.isNotEmpty()) {
                    val rawOffsetMs = (ev.offsetSec * 1000.0).toLong().coerceIn(0L, item.clipDurationMs)
                    val outOffsetMs = RankingTimelinePlan.scaleOffsetMsForSpeed(rawOffsetMs, project.clipPlaybackSpeed)
                    val mappedOffsetMs = if (slot.hasFreezeHold && rawOffsetMs >= slot.freezeSourceRelMs) {
                        outOffsetMs + slot.freezeHoldDurationMs
                    } else {
                        outOffsetMs
                    }
                    val triggerMs = (slot.clipStartMs + mappedOffsetMs).coerceAtLeast(0L)
                    out += ScheduledRankingSfx(
                        triggerMs = triggerMs,
                        cue = cue,
                        gain = effectiveVol,
                        fallbackUri = if (item.sfxEvents.isEmpty()) item.sfxUri else null,
                        isFlashTransition = false,
                        cutFadeStartMs = clipCutFadeMs
                    )
                }
            }
            val pm = item.postClipMeme
            if (slot.hasPostClipMemePhase && pm != null) {
                val pmCue = pm.sfx.trim()
                val pmVol = pm.sfxVolume.coerceIn(0f, 1f)
                if (pmCue.isNotEmpty() && pmVol > 0.005f) {
                    out += ScheduledRankingSfx(
                        triggerMs = slot.phaseCStartMs.coerceAtLeast(0L),
                        cue = pmCue,
                        gain = pmVol,
                        isFlashTransition = false,
                        cutFadeStartMs = slot.slotEndMs
                    )
                }
            }
        }
        return out
    }

    sealed class MixTrackSpec {
        abstract val startMs: Long
        abstract val gain: Float
        abstract val loopToEnd: Boolean
        abstract val duckWindows: List<DuckWindow>
        abstract val cutFadeStartMs: Long?
        abstract val cutFadeDurationMs: Long
        open val edgeFadeMs: Int get() = 0

        data class PcmArray(
            override val startMs: Long,
            val pcm48kStereo: ShortArray,
            override val gain: Float = 1.0f,
            override val loopToEnd: Boolean = false,
            override val duckWindows: List<DuckWindow> = emptyList(),
            override val cutFadeStartMs: Long? = null,
            override val cutFadeDurationMs: Long = 120L,
            override val edgeFadeMs: Int = 0
        ) : MixTrackSpec()

        data class UriSegment(
            val uri: Uri,
            override val startMs: Long,
            val clipStartMs: Long = 0L,
            val clipEndMs: Long = -1L,
            override val gain: Float = 1.0f,
            override val loopToEnd: Boolean = false,
            override val duckWindows: List<DuckWindow> = emptyList(),
            override val cutFadeStartMs: Long? = null,
            override val cutFadeDurationMs: Long = 120L,
            val highPass90Hz: Boolean = false,
            val vocalChainDsp: Boolean = false,
            val rhymeVocalRescue: Boolean = false,
            val playbackSpeed: Float = 1.0f,
            val pitch: Float = 1.0f,
            val antiMusicEq140To6k: Boolean = false,
            override val edgeFadeMs: Int = 0
        ) : MixTrackSpec()

        data class BeatTrack(
            val uri: Uri? = null,
            val pcm48kStereo: ShortArray? = null,
            override val startMs: Long = 0L,
            val beatDurationMs: Long = 0L,
            val beatSpeed: Float = 1.0f,
            val beatOffsetMs: Long = 0L,
            override val gain: Float = 0.48f,
            val beatDucking: Boolean = true,
            val beatBreaks: List<BeatBreak> = emptyList(),
            val loopTailFade: Boolean = false,
            override val loopToEnd: Boolean = true,
            override val duckWindows: List<DuckWindow> = emptyList(),
            override val cutFadeStartMs: Long? = null,
            override val cutFadeDurationMs: Long = 120L,
            override val edgeFadeMs: Int = 0
        ) : MixTrackSpec()

        data class ProceduralRankingBgm(
            val seed: Int,
            val vibe: RankingBgmVibe = RankingBgmVibe.DEFAULT,
            val bpm: Float = RankingProceduralBgm.resolveBpmForSeed(seed, vibe),
            override val startMs: Long = 0L,
            override val gain: Float = 0.09f,
            override val loopToEnd: Boolean = true,
            override val duckWindows: List<DuckWindow> = emptyList(),
            override val cutFadeStartMs: Long? = null,
            override val cutFadeDurationMs: Long = 120L,
            override val edgeFadeMs: Int = 0
        ) : MixTrackSpec()
    }

    /**
     * Pure Kotlin linear resampler + channel normalizer to 48,000 Hz stereo interleaved 16-bit PCM
     * for small bounded primitive buffers.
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
     * Mixes small in-memory 48kHz stereo PCM events with gain, loop-to-end, ducking envelopes,
     * and soft limiting (intended for short timelines and unit tests).
     */
    fun mixEventsToPcm16(
        totalDurationMs: Long,
        events: List<PcmMixEvent>
    ): ShortArray {
        val totalFrames = ((totalDurationMs.coerceAtLeast(100L) * TARGET_SAMPLE_RATE) / 1000L)
            .toInt()
            .coerceAtLeast(1)
        val accum = FloatArray(totalFrames * TARGET_CHANNELS)
        val chunkRead = ShortArray(minOf(totalFrames, STREAM_CHUNK_FRAMES) * TARGET_CHANNELS)

        var cursor = 0
        while (cursor < totalFrames) {
            val count = minOf(STREAM_CHUNK_FRAMES, totalFrames - cursor)
            val chunkEnd = cursor + count
            for (ev in events) {
                if (ev.pcm48kStereo.size < 2 || ev.gain <= 0.0001f) continue
                val evFrames = ev.pcm48kStereo.size / TARGET_CHANNELS
                val evStartFrame = ((ev.startMs.coerceAtLeast(0L) * TARGET_SAMPLE_RATE) / 1000L).toInt()
                if (evStartFrame >= chunkEnd) continue
                val rawEndFrame = if (ev.loopToEnd) totalFrames else minOf(totalFrames, evStartFrame + evFrames)
                val evEndFrame = if (ev.cutFadeStartMs != null) {
                    val cutEndFrame = (((ev.cutFadeStartMs + ev.cutFadeDurationMs.coerceAtLeast(0L)) * TARGET_SAMPLE_RATE) / 1000L).toInt()
                    minOf(rawEndFrame, cutEndFrame)
                } else {
                    rawEndFrame
                }
                if (evEndFrame <= cursor) continue

                val fStart = maxOf(cursor, evStartFrame)
                val fEnd = minOf(chunkEnd, evEndFrame)
                val len = fEnd - fStart
                for (i in 0 until len) {
                    val relFrame = ((fStart - evStartFrame) + i) % evFrames
                    chunkRead[i * 2] = ev.pcm48kStereo[relFrame * 2]
                    chunkRead[i * 2 + 1] = ev.pcm48kStereo[relFrame * 2 + 1]
                }
                accumulateTrackChunk(
                    srcStereo = chunkRead,
                    srcFrames = len,
                    timelineStartFrame = fStart.toLong(),
                    chunkOffsetFrames = fStart,
                    gain = ev.gain,
                    duckWindows = ev.duckWindows,
                    cutFadeStartMs = ev.cutFadeStartMs,
                    cutFadeDurationMs = ev.cutFadeDurationMs,
                    outAccum = accum
                )
            }
            cursor += count
        }

        val out = ShortArray(accum.size)
        for (i in accum.indices) {
            out[i] = softLimitSample(accum[i])
        }
        return out
    }

    private fun accumulateTrackChunk(
        srcStereo: ShortArray,
        srcFrames: Int,
        timelineStartFrame: Long,
        chunkOffsetFrames: Int,
        gain: Float,
        duckWindows: List<DuckWindow>,
        cutFadeStartMs: Long? = null,
        cutFadeDurationMs: Long = 120L,
        outAccum: FloatArray,
        trackStartFrame: Long = 0L,
        trackEndFrame: Long = Long.MAX_VALUE,
        edgeFadeMs: Int = 0
    ) {
        val hasDuck = duckWindows.isNotEmpty()
        val hasCutFade = cutFadeStartMs != null
        val cutStartFrame = if (cutFadeStartMs != null) (cutFadeStartMs.coerceAtLeast(0L) * TARGET_SAMPLE_RATE) / 1000L else 0L
        val cutDurFrames = ((cutFadeDurationMs.coerceAtLeast(1L) * TARGET_SAMPLE_RATE) / 1000L).coerceAtLeast(1L)
        val hasEdgeFade = edgeFadeMs > 0 && trackEndFrame > trackStartFrame
        val edgeFadeFrames = if (hasEdgeFade) {
            minOf(
                ((edgeFadeMs.toLong() * TARGET_SAMPLE_RATE) / 1000L).coerceAtLeast(1L),
                ((trackEndFrame - trackStartFrame) / 2L).coerceAtLeast(1L)
            )
        } else 0L
        for (i in 0 until srcFrames) {
            val f = timelineStartFrame + i
            var duck = 1.0f
            if (hasDuck) {
                val fMs = (f * 1000L) / TARGET_SAMPLE_RATE
                for (dw in duckWindows) {
                    if (fMs in dw.startMs until dw.endMs) {
                        duck = minOf(duck, dw.factor)
                    } else {
                        val dwRampFrames = (TARGET_SAMPLE_RATE * (dw.rampMs.coerceIn(1, 500) / 1000.0)).toLong().coerceAtLeast(1L)
                        val dwStartFrame = (dw.startMs * TARGET_SAMPLE_RATE) / 1000L
                        val dwEndFrame = (dw.endMs * TARGET_SAMPLE_RATE) / 1000L
                        if (f in (dwStartFrame - dwRampFrames) until dwStartFrame) {
                            val t = (dwStartFrame - f).toFloat() / dwRampFrames.toFloat()
                            duck = minOf(duck, dw.factor + (1f - dw.factor) * t)
                        } else if (f in dwEndFrame until (dwEndFrame + dwRampFrames)) {
                            val t = (f - dwEndFrame).toFloat() / dwRampFrames.toFloat()
                            duck = minOf(duck, dw.factor + (1f - dw.factor) * t)
                        }
                    }
                }
            }
            var cutMultiplier = 1.0f
            if (hasCutFade) {
                cutMultiplier = when {
                    f >= cutStartFrame + cutDurFrames -> 0.0f
                    f >= cutStartFrame -> (1.0f - ((f - cutStartFrame).toFloat() / cutDurFrames.toFloat())).coerceIn(0f, 1f)
                    else -> 1.0f
                }
            }
            var edgeMultiplier = 1.0f
            if (hasEdgeFade) {
                val fromStart = f - trackStartFrame
                val fromEnd = (trackEndFrame - 1L) - f
                if (fromStart in 0L until edgeFadeFrames) {
                    edgeMultiplier = minOf(edgeMultiplier, (fromStart + 1L).toFloat() / edgeFadeFrames.toFloat())
                }
                if (fromEnd in 0L until edgeFadeFrames) {
                    edgeMultiplier = minOf(edgeMultiplier, (fromEnd + 1L).toFloat() / edgeFadeFrames.toFloat())
                }
            }
            val effectiveGain = gain * duck * cutMultiplier * edgeMultiplier
            val srcIdx = i * 2
            val dstIdx = (chunkOffsetFrames + i) * 2
            outAccum[dstIdx] += srcStereo[srcIdx] * effectiveGain
            outAccum[dstIdx + 1] += srcStereo[srcIdx + 1] * effectiveGain
        }
    }

    internal fun softLimitSample(v: Float): Short {
        val ceiling = MASTER_PEAK_CEILING.toFloat()
        val limited = if (abs(v) <= SOFT_CLIP_THRESHOLD) {
            v
        } else {
            val excess = (abs(v) - SOFT_CLIP_THRESHOLD) / (ceiling - SOFT_CLIP_THRESHOLD)
            val shaped = SOFT_CLIP_THRESHOLD + (ceiling - SOFT_CLIP_THRESHOLD) * tanh(excess.toDouble()).toFloat()
            if (v >= 0f) shaped else -shaped
        }
        return limited.roundToInt().coerceIn(-MASTER_PEAK_CEILING, MASTER_PEAK_CEILING).toShort()
    }

    /**
     * Streams mixed PCM events into a standard 48kHz stereo 16-bit RIFF WAV file in small
     * fixed chunks (`8,192` stereo frames) and patches header sizes via [RandomAccessFile].
     */
    fun writeMixedWavStreaming(
        outputFile: File,
        totalDurationMs: Long,
        events: List<PcmMixEvent>
    ): Boolean {
        val tracks = events.map {
            MixTrackSpec.PcmArray(
                startMs = it.startMs,
                pcm48kStereo = it.pcm48kStereo,
                gain = it.gain,
                loopToEnd = it.loopToEnd,
                duckWindows = it.duckWindows,
                cutFadeStartMs = it.cutFadeStartMs,
                cutFadeDurationMs = it.cutFadeDurationMs
            )
        }
        return streamMixTracksToWav(
            context = null,
            outputFile = outputFile,
            totalDurationMs = totalDurationMs,
            tracks = tracks
        )
    }

    /**
     * Core bounded-memory streaming mixer. Opens URI decoders lazily only while each track
     * overlaps the current 8,192-frame output window, closes completed decoders immediately,
     * accumulates in primitive [FloatArray], and patches RIFF/data sizes with [RandomAccessFile].
     */
    fun streamMixTracksToWav(
        context: Context?,
        outputFile: File,
        totalDurationMs: Long,
        tracks: List<MixTrackSpec>,
        requireTrackIndexSuccess: Int = -1,
        normalizeLoudnessLufs: Float? = null
    ): Boolean {
        if (tracks.isEmpty()) return false
        val totalFrames = ((totalDurationMs.coerceAtLeast(100L) * TARGET_SAMPLE_RATE) / 1000L)
            .coerceAtLeast(1L)

        val activeReaders = arrayOfNulls<StreamingPcm48kReader>(tracks.size)
        val activeSonicAdapters = arrayOfNulls<StreamingSonicSegmentAdapter>(tracks.size)
        val activeSegmentHpfs = arrayOfNulls<StereoBiquadFilter>(tracks.size)
        val activeSegmentAntiMusicHpfs = arrayOfNulls<StereoBiquadFilter>(tracks.size)
        val activeSegmentAntiMusicLpfs = arrayOfNulls<StereoBiquadFilter>(tracks.size)
        val activeVocalChains = arrayOfNulls<RankingProceduralBgm.RankingVocalChainDsp>(tracks.size)
        val activeRhymeVocalRescues = arrayOfNulls<RhymeVocalRescueDsp>(tracks.size)
        val activeBeatStreams = arrayOfNulls<StreamingBeatTrackSource>(tracks.size)
        val trackExhausted = BooleanArray(tracks.size)
        val decodedFramesPerTrack = LongArray(tracks.size)

        val accum = FloatArray(STREAM_CHUNK_FRAMES * TARGET_CHANNELS)
        val readScratch = ShortArray(STREAM_CHUNK_FRAMES * TARGET_CHANNELS)
        val writeBytes = ByteArray(STREAM_CHUNK_FRAMES * TARGET_CHANNELS * 2)

        var totalDataBytes = 0L
        return try {
            outputFile.parentFile?.let { if (!it.exists()) it.mkdirs() }
            val placeholderHeader = TtsSilenceTrimmer.encodeWavBytes(ShortArray(0), TARGET_SAMPLE_RATE, TARGET_CHANNELS)

            BufferedOutputStream(FileOutputStream(outputFile), 64 * 1024).use { bos ->
                bos.write(placeholderHeader)

                var frameCursor = 0L
                while (frameCursor < totalFrames) {
                    val chunkFrames = minOf(STREAM_CHUNK_FRAMES.toLong(), totalFrames - frameCursor).toInt()
                    val chunkEndFrame = frameCursor + chunkFrames
                    val sampleCount = chunkFrames * TARGET_CHANNELS
                    accum.fill(0f, 0, sampleCount)

                    for (idx in tracks.indices) {
                        val spec = tracks[idx]
                        if (spec.gain <= 0.0001f || trackExhausted[idx]) continue

                        val evStartFrame = (spec.startMs.coerceAtLeast(0L) * TARGET_SAMPLE_RATE) / 1000L
                        if (chunkEndFrame <= evStartFrame) continue

                        val rawEndFrame: Long = when (spec) {
                            is MixTrackSpec.PcmArray -> {
                                val arrFrames = (spec.pcm48kStereo.size / TARGET_CHANNELS).toLong()
                                if (arrFrames <= 0L) 0L
                                else if (spec.loopToEnd) totalFrames
                                else minOf(totalFrames, evStartFrame + arrFrames)
                            }
                            is MixTrackSpec.UriSegment -> {
                                if (spec.loopToEnd || spec.clipEndMs <= spec.clipStartMs) totalFrames
                                else {
                                    val rawDurFrames = ((spec.clipEndMs - spec.clipStartMs) * TARGET_SAMPLE_RATE) / 1000L
                                    val scaledDurFrames = if (abs(spec.playbackSpeed - 1.0f) > 0.001f) {
                                        (rawDurFrames.toDouble() / spec.playbackSpeed.coerceIn(0.85f, 1.35f).toDouble())
                                            .toLong().coerceAtLeast(1L)
                                    } else {
                                        rawDurFrames
                                    }
                                    minOf(totalFrames, evStartFrame + scaledDurFrames)
                                }
                            }
                            is MixTrackSpec.BeatTrack -> totalFrames
                            is MixTrackSpec.ProceduralRankingBgm -> totalFrames
                        }
                        val cutStartMsVal = spec.cutFadeStartMs
                        val evEndFrame: Long = if (cutStartMsVal != null) {
                            val cutEndFrame = ((cutStartMsVal.coerceAtLeast(0L) + spec.cutFadeDurationMs.coerceAtLeast(0L)) * TARGET_SAMPLE_RATE) / 1000L
                            minOf(rawEndFrame, cutEndFrame)
                        } else {
                            rawEndFrame
                        }

                        if (frameCursor >= evEndFrame) {
                            activeSonicAdapters[idx]?.close()
                            activeSonicAdapters[idx] = null
                            activeReaders[idx]?.close()
                            activeReaders[idx] = null
                            activeBeatStreams[idx]?.close()
                            activeBeatStreams[idx] = null
                            trackExhausted[idx] = true
                            continue
                        }

                        val fStart = maxOf(frameCursor, evStartFrame)
                        val fEnd = minOf(chunkEndFrame, evEndFrame)
                        val framesNeeded = (fEnd - fStart).toInt()
                        if (framesNeeded <= 0) continue
                        val chunkOffsetFrames = (fStart - frameCursor).toInt()

                        if (spec is MixTrackSpec.BeatTrack) {
                            val beatSrc = activeBeatStreams[idx] ?: run {
                                val opened = StreamingBeatTrackSource.open(
                                    context = context,
                                    spec = spec,
                                    clipTotalFrames = (totalFrames - evStartFrame).coerceAtLeast(1L)
                                )
                                if (opened == null) {
                                    trackExhausted[idx] = true
                                    null
                                } else {
                                    activeBeatStreams[idx] = opened
                                    opened
                                }
                            }
                            if (beatSrc != null) {
                                val got = beatSrc.mixIntoChunk(
                                    clipStartFrame = fStart - evStartFrame,
                                    framesNeeded = framesNeeded,
                                    chunkOffsetFrames = chunkOffsetFrames,
                                    outAccum = accum
                                )
                                decodedFramesPerTrack[idx] += got.toLong()
                            }
                            continue
                        }

                        val framesRead = when (spec) {
                            is MixTrackSpec.PcmArray -> {
                                val arrFrames = spec.pcm48kStereo.size / TARGET_CHANNELS
                                if (arrFrames <= 0) {
                                    0
                                } else {
                                    for (i in 0 until framesNeeded) {
                                        val relFrame = (((fStart - evStartFrame) + i) % arrFrames).toInt()
                                        readScratch[i * 2] = spec.pcm48kStereo[relFrame * 2]
                                        readScratch[i * 2 + 1] = spec.pcm48kStereo[relFrame * 2 + 1]
                                    }
                                    framesNeeded
                                }
                            }
                            is MixTrackSpec.UriSegment -> {
                                val useSonic = abs(spec.playbackSpeed - 1.0f) > 0.001f || abs(spec.pitch - 1.0f) > 0.001f
                                val reader = activeReaders[idx] ?: run {
                                    val opened = StreamingPcm48kReader.open(
                                        context = context,
                                        uri = spec.uri,
                                        clipStartMs = spec.clipStartMs,
                                        clipEndMs = spec.clipEndMs,
                                        loopToEnd = spec.loopToEnd
                                    )
                                    if (opened == null) {
                                        trackExhausted[idx] = true
                                        null
                                    } else {
                                        activeReaders[idx] = opened
                                        if (useSonic) {
                                            activeSonicAdapters[idx] = StreamingSonicSegmentAdapter(
                                                reader = opened,
                                                rawSpeed = spec.playbackSpeed,
                                                rawPitch = spec.pitch
                                            )
                                        }
                                        opened
                                    }
                                }
                                if (reader == null) {
                                    0
                                } else {
                                    val sonicAdapter = activeSonicAdapters[idx]
                                    val got = if (sonicAdapter != null) {
                                        sonicAdapter.readFrames(readScratch, framesNeeded)
                                    } else {
                                        reader.readFrames(readScratch, 0, framesNeeded)
                                    }
                                    if (got > 0) {
                                        if (spec.vocalChainDsp) {
                                            val chain = activeVocalChains[idx]
                                                ?: RankingProceduralBgm.RankingVocalChainDsp(TARGET_SAMPLE_RATE).also {
                                                    activeVocalChains[idx] = it
                                                }
                                            chain.processStereoShortsInPlace(readScratch, got)
                                        } else if (spec.rhymeVocalRescue) {
                                            val rescue = activeRhymeVocalRescues[idx]
                                                ?: RhymeVocalRescueDsp(TARGET_SAMPLE_RATE).also {
                                                    activeRhymeVocalRescues[idx] = it
                                                }
                                            rescue.processStereoShortsInPlace(readScratch, got)
                                        } else if (spec.antiMusicEq140To6k) {
                                            val hpf = activeSegmentAntiMusicHpfs[idx]
                                                ?: StereoBiquadFilter.createHighPass(140f, 0.707f).also {
                                                    activeSegmentAntiMusicHpfs[idx] = it
                                                }
                                            val lpf = activeSegmentAntiMusicLpfs[idx]
                                                ?: StereoBiquadFilter.createLowPass(6000f, 0.707f).also {
                                                    activeSegmentAntiMusicLpfs[idx] = it
                                                }
                                            hpf.processStereoShortsInPlace(readScratch, got)
                                            lpf.processStereoShortsInPlace(readScratch, got)
                                        } else if (spec.highPass90Hz) {
                                            val hpf = activeSegmentHpfs[idx]
                                                ?: StereoBiquadFilter.createHighPass(90f, 0.707f).also {
                                                    activeSegmentHpfs[idx] = it
                                                }
                                            hpf.processStereoShortsInPlace(readScratch, got)
                                        }
                                    }
                                    val exhausted = sonicAdapter?.isExhausted ?: reader.isExhausted
                                    if (got < framesNeeded && exhausted) {
                                        sonicAdapter?.close()
                                        activeSonicAdapters[idx] = null
                                        reader.close()
                                        activeReaders[idx] = null
                                        trackExhausted[idx] = true
                                    }
                                    got
                                }
                            }
                            is MixTrackSpec.ProceduralRankingBgm -> {
                                RankingProceduralBgm.generateChunkStereoPcm16(
                                    startFrame = fStart - evStartFrame,
                                    frames = framesNeeded,
                                    outStereoBuf = readScratch,
                                    seed = spec.seed,
                                    bpm = spec.bpm,
                                    vibe = spec.vibe
                                )
                                framesNeeded
                            }
                            is MixTrackSpec.BeatTrack -> 0
                        }

                        if (framesRead > 0) {
                            decodedFramesPerTrack[idx] += framesRead.toLong()
                            accumulateTrackChunk(
                                srcStereo = readScratch,
                                srcFrames = framesRead,
                                timelineStartFrame = fStart,
                                chunkOffsetFrames = chunkOffsetFrames,
                                gain = spec.gain,
                                duckWindows = spec.duckWindows,
                                cutFadeStartMs = spec.cutFadeStartMs,
                                cutFadeDurationMs = spec.cutFadeDurationMs,
                                outAccum = accum,
                                trackStartFrame = evStartFrame,
                                trackEndFrame = evEndFrame,
                                edgeFadeMs = spec.edgeFadeMs
                            )
                        }

                        if (fEnd >= evEndFrame && !spec.loopToEnd) {
                            activeSonicAdapters[idx]?.close()
                            activeSonicAdapters[idx] = null
                            activeReaders[idx]?.close()
                            activeReaders[idx] = null
                            trackExhausted[idx] = true
                        }
                    }

                    for (i in 0 until sampleCount) {
                        val s = softLimitSample(accum[i]).toInt()
                        val bIdx = i * 2
                        writeBytes[bIdx] = (s and 0xFF).toByte()
                        writeBytes[bIdx + 1] = ((s ushr 8) and 0xFF).toByte()
                    }
                    bos.write(writeBytes, 0, sampleCount * 2)
                    totalDataBytes += (sampleCount * 2).toLong()
                    frameCursor += chunkFrames
                }
                bos.flush()
            }

            if (requireTrackIndexSuccess in tracks.indices && decodedFramesPerTrack[requireTrackIndexSuccess] <= 0L) {
                return false
            }
            if (totalDataBytes <= 0L) return false

            patchWavHeaderSizes(outputFile, totalDataBytes)
            if (normalizeLoudnessLufs != null && outputFile.exists() && outputFile.length() > 44L) {
                normalizeWavMasterBus(
                    wavFile = outputFile,
                    targetLufs = normalizeLoudnessLufs.toDouble(),
                    peakCeilingNorm = 0.89125f
                )
            }
            outputFile.exists() && outputFile.length() > 44L
        } catch (_: Exception) {
            false
        } finally {
            for (i in activeSonicAdapters.indices) {
                try {
                    activeSonicAdapters[i]?.close()
                } catch (_: Exception) {
                }
                activeSonicAdapters[i] = null
            }
            for (i in activeReaders.indices) {
                try {
                    activeReaders[i]?.close()
                } catch (_: Exception) {
                }
                activeReaders[i] = null
            }
            for (i in activeBeatStreams.indices) {
                try {
                    activeBeatStreams[i]?.close()
                } catch (_: Exception) {
                }
                activeBeatStreams[i] = null
            }
        }
    }

    /**
     * Patches the RIFF chunk size (offset 4) and `data` subchunk size (offset 40) in-place
     * via [RandomAccessFile] after streaming finishes.
     */
    private fun patchWavHeaderSizes(wavFile: File, dataBytes: Long) {
        val safeDataSize = dataBytes.coerceIn(0L, Int.MAX_VALUE.toLong() - 36L).toInt()
        val riffSize = 36 + safeDataSize
        val leBuf = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
        RandomAccessFile(wavFile, "rw").use { raf ->
            leBuf.clear()
            leBuf.putInt(riffSize)
            raf.seek(4L)
            raf.write(leBuf.array())

            leBuf.clear()
            leBuf.putInt(safeDataSize)
            raf.seek(40L)
            raf.write(leBuf.array())
        }
    }

    /**
     * Decodes a clipped short audio segment `[clipStartMs..clipEndMs]` into a bounded primitive
     * 48kHz stereo [ShortArray] using fixed-size chunk reads (zero boxed lists).
     * Intended strictly for short SFX cues (<= [maxDurationMs], default 10s). Long clips should
     * always stream through [MixTrackSpec.UriSegment] or [decodeUriSegmentToWavFile].
     */
    fun decodeUriSegmentTo48kStereo(
        context: Context,
        uri: Uri,
        clipStartMs: Long = 0L,
        clipEndMs: Long = -1L,
        maxDurationMs: Long = MAX_DIRECT_SFX_DURATION_MS
    ): ShortArray? {
        val reader = StreamingPcm48kReader.open(
            context = context,
            uri = uri,
            clipStartMs = clipStartMs,
            clipEndMs = clipEndMs,
            loopToEnd = false
        ) ?: return null

        val maxFramesCap = ((maxDurationMs.coerceIn(100L, 30_000L) * TARGET_SAMPLE_RATE) / 1000L).toInt()
        val maxSamplesCap = maxFramesCap * TARGET_CHANNELS
        val chunkBuf = ShortArray(STREAM_CHUNK_FRAMES * TARGET_CHANNELS)
        var outBuf = ShortArray(minOf(maxSamplesCap, STREAM_CHUNK_FRAMES * TARGET_CHANNELS))
        var outSampleCount = 0

        return try {
            while (!reader.isExhausted && outSampleCount < maxSamplesCap) {
                val remainingFrames = (maxSamplesCap - outSampleCount) / TARGET_CHANNELS
                val toRead = minOf(STREAM_CHUNK_FRAMES, remainingFrames)
                if (toRead <= 0) break
                val got = reader.readFrames(chunkBuf, 0, toRead)
                if (got <= 0) break
                val gotSamples = got * TARGET_CHANNELS
                if (outSampleCount + gotSamples > outBuf.size) {
                    val nextCap = minOf(maxSamplesCap, maxOf(outBuf.size * 2, outSampleCount + gotSamples))
                    outBuf = outBuf.copyOf(nextCap)
                }
                System.arraycopy(chunkBuf, 0, outBuf, outSampleCount, gotSamples)
                outSampleCount += gotSamples
            }
            if (outSampleCount <= 0) null
            else if (outSampleCount == outBuf.size) outBuf
            else outBuf.copyOf(outSampleCount)
        } catch (_: Exception) {
            null
        } finally {
            reader.close()
        }
    }

    /**
     * Streams a URI audio range directly to a 48kHz stereo 16-bit RIFF WAV file on disk in
     * 8,192-frame chunks without retaining the clip in RAM. Returns total stereo frames written.
     */
    fun decodeUriSegmentToWavFile(
        context: Context?,
        uri: Uri,
        outputWavFile: File,
        clipStartMs: Long = 0L,
        clipEndMs: Long = -1L
    ): Long {
        val reader = StreamingPcm48kReader.open(
            context = context,
            uri = uri,
            clipStartMs = clipStartMs,
            clipEndMs = clipEndMs,
            loopToEnd = false
        ) ?: return 0L

        val chunkBuf = ShortArray(STREAM_CHUNK_FRAMES * TARGET_CHANNELS)
        val writeBytes = ByteArray(STREAM_CHUNK_FRAMES * TARGET_CHANNELS * 2)
        var totalFramesWritten = 0L

        return try {
            outputWavFile.parentFile?.let { if (!it.exists()) it.mkdirs() }
            val placeholderHeader = TtsSilenceTrimmer.encodeWavBytes(ShortArray(0), TARGET_SAMPLE_RATE, TARGET_CHANNELS)
            BufferedOutputStream(FileOutputStream(outputWavFile), 64 * 1024).use { bos ->
                bos.write(placeholderHeader)
                while (!reader.isExhausted) {
                    val got = reader.readFrames(chunkBuf, 0, STREAM_CHUNK_FRAMES)
                    if (got <= 0) break
                    val samples = got * TARGET_CHANNELS
                    for (i in 0 until samples) {
                        val s = chunkBuf[i].toInt()
                        writeBytes[i * 2] = (s and 0xFF).toByte()
                        writeBytes[i * 2 + 1] = ((s ushr 8) and 0xFF).toByte()
                    }
                    bos.write(writeBytes, 0, samples * 2)
                    totalFramesWritten += got.toLong()
                }
                bos.flush()
            }
            if (totalFramesWritten <= 0L) {
                outputWavFile.delete()
                0L
            } else {
                patchWavHeaderSizes(outputWavFile, totalFramesWritten * TARGET_CHANNELS * 2L)
                totalFramesWritten
            }
        } catch (_: Exception) {
            outputWavFile.delete()
            0L
        } finally {
            reader.close()
        }
    }

    private fun hasDecodableAudioTrack(context: Context, uri: Uri): Boolean {
        if (uri.scheme == "file") {
            val f = uri.path?.let { File(it) }
            if (f != null && parseWavInfo(f) != null) return true
        }
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, uri, null)
            for (i in 0 until extractor.trackCount) {
                val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) return true
            }
            false
        } catch (_: Exception) {
            false
        } finally {
            try {
                extractor.release()
            } catch (_: Exception) {
            }
        }
    }

    /**
     * Pre-mixes a project's audio tracks chunk-by-chunk into a single 48kHz stereo WAV file in
     * `cacheDir`, or returns null for simple pass-through Rhyme Check clips (original audio only).
     */
    suspend fun premixProjectAudio(
        context: Context,
        project: RhymeProject,
        defaultVideoUri: Uri,
        vaultItems: List<MediaVaultItem>,
        freesoundApiKey: String
    ): File? = withContext(Dispatchers.IO) {
        val tracks = mutableListOf<MixTrackSpec>()
        val sfxCache = HashMap<String, ShortArray>()
        var requiredTrackIdx = -1
        val totalDurationMs = project.clipDurationMs.coerceAtLeast(500L)

        fun loadSmallSfx(uri: Uri): ShortArray? {
            val key = uri.toString()
            sfxCache[key]?.let { return it }
            val pcm = decodeUriSegmentTo48kStereo(
                context = context,
                uri = uri,
                clipStartMs = 0L,
                clipEndMs = 6_000L,
                maxDurationMs = 6_000L
            )
            if (pcm != null) sfxCache[key] = pcm
            return pcm
        }

        when (project.mode) {
            ProjectMode.RHYME_CHECK -> {
                val introPath = project.optionalIntroTtsPath
                val introDur = project.optionalIntroDurationMs
                val hasIntro = !introPath.isNullOrBlank() && introDur > 0L && File(introPath).exists()
                val useCustom = project.useReplacementAudio && !project.replacementAudioUri.isNullOrBlank()
                val hasPopupSfx = project.popupSfxEnabled && project.popups.isNotEmpty()
                val beatUri: Uri? = when {
                    project.beatFilename.isNotBlank() -> project.beatUri?.let { Uri.parse(it) }
                    !project.beatUri.isNullOrBlank() && project.beatSynth == null -> Uri.parse(project.beatUri)
                    project.beatSynth != null -> {
                        val synth = ProceduralBeatSynthesizer.synthesizeOrGetCached(
                            context = context,
                            config = project.beatSynth,
                            vaultItems = vaultItems
                        )
                        Uri.fromFile(synth.file)
                    }
                    else -> null
                }
                val hasBeat = beatUri != null && project.beatVolume > 0.005f
                val haymakerLines = project.pages.flatMap { it.lines }.filter { it.isHaymaker }
                val hasHaymakerSfx = project.haymakerSfx.isNotBlank() && haymakerLines.isNotEmpty()
                val breakSfxList = if (hasBeat) project.beatBreaks.filter { it.sfx.isNotBlank() } else emptyList()
                val sfxScale = project.sfxLevel.coerceIn(0f, 1f)
                val voiceDb = project.voiceGainDb.coerceIn(-12f, 12f)
                val voiceGainLinear = 10.0.pow(voiceDb / 20.0).toFloat()
                val beatBoostDb = project.beatBoostDb.coerceIn(0f, 12f)
                val beatGainLinear = (project.beatVolume.coerceIn(0f, 1f) * 10.0.pow(beatBoostDb / 20.0).toFloat())
                    .coerceIn(0f, 3.0f)

                if (!hasIntro && !useCustom && !hasPopupSfx && !hasBeat && !hasHaymakerSfx &&
                    !project.voiceRescue && abs(voiceDb) < 0.05f
                ) {
                    return@withContext null // Keep zero-decode pass-through for bare original audio
                }

                val mainOffsetMs = if (hasIntro) introDur else 0L
                val mainDurMs = (project.clipEndMs - project.clipStartMs).coerceAtLeast(500L)
                val mainUri = if (useCustom) Uri.parse(project.replacementAudioUri) else defaultVideoUri
                val mainStart = if (useCustom) project.audioStartMs.coerceAtLeast(0L) else project.clipStartMs.coerceAtLeast(0L)
                val mainHasAudio = hasDecodableAudioTrack(context, mainUri)

                // Guard: if main source video has no decodable audio track and there is no intro/custom/beat,
                // keep pass-through rather than failing mix.
                if (!hasIntro && !useCustom && !hasBeat && !mainHasAudio) {
                    return@withContext null
                }

                if (hasIntro) {
                    tracks += MixTrackSpec.UriSegment(
                        uri = Uri.fromFile(File(introPath)),
                        startMs = 0L,
                        gain = 1.0f
                    )
                }

                if (mainHasAudio || useCustom) {
                    requiredTrackIdx = tracks.size
                    tracks += MixTrackSpec.UriSegment(
                        uri = mainUri,
                        startMs = mainOffsetMs,
                        clipStartMs = mainStart,
                        clipEndMs = mainStart + mainDurMs,
                        gain = voiceGainLinear,
                        highPass90Hz = hasBeat && !project.voiceRescue,
                        rhymeVocalRescue = project.voiceRescue,
                        edgeFadeMs = 15
                    )
                }

                // Append BeatTrack right after vocal tracks so `accum` holds vocal energy for dynamic EQ ducking
                if (hasBeat && beatUri != null) {
                    val resolvedBeatDurMs = project.beatDurationMs.takeIf { it > 0L }
                        ?: resolveAudioDurationMs(context, beatUri)
                    tracks += MixTrackSpec.BeatTrack(
                        uri = beatUri,
                        startMs = mainOffsetMs,
                        beatDurationMs = resolvedBeatDurMs,
                        beatSpeed = project.beatSpeed.coerceIn(0.85f, 1.15f),
                        beatOffsetMs = project.beatOffsetMs.coerceIn(-2000L, 2000L),
                        gain = beatGainLinear,
                        beatDucking = project.beatDucking,
                        beatBreaks = project.beatBreaks,
                        loopTailFade = project.loopTailFade
                    )
                }

                if (hasPopupSfx && sfxScale > 0.005f) {
                    val resolvedPop = FreesoundSfxRepository.resolveSfx(context, "POP_CALLOUT", vaultItems, freesoundApiKey)
                    if (resolvedPop != null) {
                        val popPcm = loadSmallSfx(resolvedPop.uri)
                        if (popPcm != null) {
                            for (pop in project.popups) {
                                tracks += MixTrackSpec.PcmArray(
                                    startMs = (mainOffsetMs + pop.startMs).coerceAtLeast(0L),
                                    pcm48kStereo = popPcm,
                                    gain = (0.20f * sfxScale).coerceIn(0f, 1f)
                                )
                            }
                        }
                    }
                }

                if (hasHaymakerSfx && sfxScale > 0.005f) {
                    val resolvedHm = FreesoundSfxRepository.resolveSfx(context, project.haymakerSfx, vaultItems, freesoundApiKey)
                    if (resolvedHm != null) {
                        val hmPcm = loadSmallSfx(resolvedHm.uri)
                        if (hmPcm != null) {
                            for (line in haymakerLines) {
                                tracks += MixTrackSpec.PcmArray(
                                    startMs = (mainOffsetMs + line.startMs).coerceAtLeast(0L),
                                    pcm48kStereo = hmPcm,
                                    gain = (0.95f * sfxScale).coerceIn(0f, 1f)
                                )
                            }
                        }
                    }
                }

                if (breakSfxList.isNotEmpty() && sfxScale > 0.005f) {
                    for (brk in breakSfxList) {
                        val resolvedBrk = FreesoundSfxRepository.resolveSfx(context, brk.sfx, vaultItems, freesoundApiKey)
                        if (resolvedBrk != null) {
                            loadSmallSfx(resolvedBrk.uri)?.let { brkPcm ->
                                tracks += MixTrackSpec.PcmArray(
                                    startMs = (mainOffsetMs + brk.startMs).coerceAtLeast(0L),
                                    pcm48kStereo = brkPcm,
                                    gain = (1.0f * sfxScale).coerceIn(0f, 1f)
                                )
                            }
                        }
                    }
                }

                val reentryFxEnabled = hasBeat && (project.beatSynth?.reentryFx ?: true) && sfxScale > 0.005f
                if (reentryFxEnabled && project.beatBreaks.isNotEmpty()) {
                    val riserPcm = ProceduralBeatSynthesizer.synthesizeReentryRiser48kStereo(450L)
                    val crashPcm = ProceduralBeatSynthesizer.synthesizeBeat1Crash48kStereo()
                    for (brk in project.beatBreaks) {
                        if (brk.endSec > brk.startSec) {
                            val reentryMs = mainOffsetMs + brk.endMs
                            val riserStartMs = (reentryMs - 450L).coerceAtLeast(mainOffsetMs)
                            tracks += MixTrackSpec.PcmArray(
                                startMs = riserStartMs,
                                pcm48kStereo = riserPcm,
                                gain = (0.62f * sfxScale).coerceIn(0f, 0.85f)
                            )
                            tracks += MixTrackSpec.PcmArray(
                                startMs = reentryMs.coerceAtLeast(0L),
                                pcm48kStereo = crashPcm,
                                gain = (0.68f * sfxScale).coerceIn(0f, 0.90f)
                            )
                        }
                    }
                }

                if (hasBeat || hasHaymakerSfx || breakSfxList.isNotEmpty() || project.voiceRescue) {
                    ActionTraceLogger.log(
                        TraceTag.AUDIO_EXPORT,
                        "Rhyme Check premix: beat=${project.beatFilename.ifBlank { project.beatLabel.orEmpty().ifBlank { "none" } }}, boost=+${beatBoostDb}dB, rescue=${project.voiceRescue}, voiceDb=$voiceDb, sfx=${(sfxScale * 100).roundToInt()}%"
                    )
                }
            }

            ProjectMode.MOVIE_RECAP -> {
                val duckWindows = mutableListOf<DuckWindow>()
                var cursorMs = 0L
                for (scene in project.scenes) {
                    val dur = scene.activeDurationMs
                    val ttsFile = scene.ttsAudioPath?.let { File(it) }?.takeIf { it.exists() }
                    if (ttsFile != null && scene.ttsDurationMs > 0L) {
                        tracks += MixTrackSpec.UriSegment(
                            uri = Uri.fromFile(ttsFile),
                            startMs = cursorMs,
                            clipStartMs = 0L,
                            clipEndMs = scene.ttsDurationMs,
                            gain = 1.0f
                        )
                        duckWindows += DuckWindow(cursorMs, cursorMs + scene.ttsDurationMs, 0.65f)
                    }
                    if (project.sfxVolume > 0.005f && !scene.sfxCue.isNullOrBlank()) {
                        val resolved = FreesoundSfxRepository.resolveSfx(context, scene.sfxCue, vaultItems, freesoundApiKey)
                        val sfxUri = resolved?.uri ?: scene.sfxUri?.let { Uri.parse(it) }
                        if (sfxUri != null) {
                            loadSmallSfx(sfxUri)?.let { sfxPcm ->
                                val triggerMs = (cursorMs + (scene.sfxOffsetSec * 1000.0).toLong()).coerceAtLeast(0L)
                                tracks += MixTrackSpec.PcmArray(
                                    startMs = triggerMs,
                                    pcm48kStereo = sfxPcm,
                                    gain = project.sfxVolume.coerceIn(0f, 1f)
                                )
                            }
                        }
                    }
                    cursorMs += dur
                }
                val bgmUriStr = project.bgmUri
                if (!bgmUriStr.isNullOrBlank() && project.bgmVolume > 0.005f) {
                    tracks += MixTrackSpec.UriSegment(
                        uri = Uri.parse(bgmUriStr),
                        startMs = 0L,
                        gain = project.bgmVolume.coerceIn(0f, 0.45f),
                        loopToEnd = true,
                        duckWindows = duckWindows
                    )
                }
            }

            ProjectMode.RANKING -> {
                val timeline = RankingTimelinePlan.build(project)
                val slots = timeline.slots
                val bgmDuckWindows = mutableListOf<DuckWindow>()
                val ttsDuckWindows = mutableListOf<DuckWindow>()
                var totalBleepsCount = 0
                val vaultCensorBeepUri = MediaVaultRepository.findByFilename(
                    vaultItems, "censor-beep-1.mp3", VaultMediaType.AUDIO
                )?.let { Uri.parse(it.uri) }
                val vaultBeepBasePcm = vaultCensorBeepUri?.let { loadSmallSfx(it) }

                val isV35Overdrive = project.heavyEditPolish ||
                    project.autoProceduralBgm ||
                    project.freezeSpotlightEnabled ||
                    project.cardTakeoverEnabled ||
                    project.autoTeaserEnabled ||
                    project.hostRoamingEnabled
                val episodeSeed = RankingHostChoreographer.seedFromTitle(
                    project.rankingTitleLine1,
                    project.rankingTitleLine2
                )
                val episodeChoreo = if (isV35Overdrive || project.hostMascotEnabled) {
                    RankingHostChoreographer.planEpisode(project, slots)
                } else {
                    null
                }
                val roamWhooshPcm = if (project.hostRoamingEnabled && project.hostMascotEnabled) {
                    RankingProceduralBgm.synthesizeRoamWhoosh48kStereo()
                } else null
                val punchPopPcm = if (project.hostRoamingEnabled && project.hostMascotEnabled) {
                    RankingProceduralBgm.synthesizePunchlinePop48kStereo()
                } else null
                val freezeStopPcm = if (project.freezeSpotlightEnabled) {
                    RankingProceduralBgm.synthesizeFreezeStop48kStereo()
                } else null

                val clipSpeed = project.clipPlaybackSpeed.coerceIn(1.0f, 1.08f)
                for (slot in slots) {
                    val item = slot.item
                    val itemUri = item.videoUri?.let { Uri.parse(it) } ?: defaultVideoUri
                    val ttsFile = item.commentaryTtsPath?.let { File(it) }?.takeIf { it.exists() }
                    val hasTts = ttsFile != null && item.commentaryDurationMs > 0L

                    val ttsStartMs = if (slot.hasWhiteIntroPhase || project.rankingCommentaryStyle == CommentaryStyle.INTRO_BEFORE_CLIP) {
                        slot.slotStartMs
                    } else {
                        slot.clipStartMs
                    }
                    val availTtsWindowMs = (slot.phaseBEndMs - ttsStartMs).coerceAtLeast(250L)
                    val ttsFit = if (hasTts) {
                        computeTtsSpeedFit(
                            ttsDurationMs = item.commentaryDurationMs,
                            availableWindowMs = availTtsWindowMs,
                            baseSpeed = project.ttsSpeed
                        )
                    } else {
                        TtsSpeedFit(1.0f, 0L)
                    }
                    val ttsEndMs = ttsStartMs + ttsFit.fittedDurationMs
                    val clipDuck = mutableListOf<DuckWindow>()
                    if (hasTts && project.rankingCommentaryStyle == CommentaryStyle.DUCK_OVER_CLIP) {
                        val duckStart = maxOf(slot.clipStartMs, ttsStartMs)
                        val duckEnd = minOf(slot.phaseBEndMs, ttsEndMs)
                        if (duckEnd > duckStart) {
                            clipDuck += DuckWindow(duckStart, duckEnd, CLIP_TTS_DUCK_FACTOR, rampMs = 80)
                        }
                    }
                    for (bleep in item.bleepRanges) {
                        val bStartRelMs = (bleep.startSec * 1000.0).toLong().coerceAtLeast(0L)
                        val bEndRelMs = (bleep.endSec * 1000.0).toLong().coerceAtMost(item.clipDurationMs)
                        if (bEndRelMs > bStartRelMs + 40L) {
                            val outStartRelMs = RankingTimelinePlan.scaleOffsetMsForSpeed(bStartRelMs, clipSpeed)
                            val outEndRelMs = RankingTimelinePlan.scaleOffsetMsForSpeed(bEndRelMs, clipSpeed)
                            val shiftStartMs = if (slot.hasFreezeHold && bStartRelMs >= slot.freezeSourceRelMs) {
                                outStartRelMs + slot.freezeHoldDurationMs
                            } else outStartRelMs
                            val shiftEndMs = if (slot.hasFreezeHold && bEndRelMs >= slot.freezeSourceRelMs) {
                                outEndRelMs + slot.freezeHoldDurationMs
                            } else outEndRelMs
                            val absStartMs = slot.clipStartMs + shiftStartMs
                            val absEndMs = (slot.clipStartMs + shiftEndMs).coerceAtMost(slot.phaseBEndMs)
                            val durMs = (absEndMs - absStartMs).coerceAtLeast(60L)
                            clipDuck += DuckWindow(
                                startMs = absStartMs,
                                endMs = absEndMs,
                                factor = 0.0f,
                                rampMs = 15
                            )
                            val beepPcm = if (vaultBeepBasePcm != null && vaultBeepBasePcm.size >= 4) {
                                trimOrLoopStereoPcm16(vaultBeepBasePcm, durMs)
                            } else {
                                FreesoundSfxRepository.synthesizeCensorBeep48kStereoPcm16(durMs)
                            }
                            tracks += MixTrackSpec.PcmArray(
                                startMs = absStartMs,
                                pcm48kStereo = beepPcm,
                                gain = 0.72f
                            )
                            totalBleepsCount++
                        }
                    }

                    if (item.clipVolume > 0.005f) {
                        val baseStartMs = item.clipStartMs.coerceAtLeast(0L)
                        val baseEndMs = item.clipEndMs.coerceAtLeast(baseStartMs + 500L)
                        val clipPitch = resolveRankingClipPitch(project, slot.displayOrderIndex)
                        if (slot.hasFreezeHold) {
                            tracks += MixTrackSpec.UriSegment(
                                uri = itemUri,
                                startMs = slot.clipStartMs,
                                clipStartMs = baseStartMs,
                                clipEndMs = baseStartMs + slot.freezeSourceRelMs,
                                gain = item.clipVolume.coerceIn(0f, 1f),
                                duckWindows = clipDuck,
                                playbackSpeed = clipSpeed,
                                pitch = clipPitch,
                                antiMusicEq140To6k = project.clipAntiMusicEq,
                                edgeFadeMs = 20
                            )
                            tracks += MixTrackSpec.UriSegment(
                                uri = itemUri,
                                startMs = slot.freezeOutputEndMs,
                                clipStartMs = baseStartMs + slot.freezeSourceRelMs,
                                clipEndMs = baseEndMs,
                                gain = item.clipVolume.coerceIn(0f, 1f),
                                duckWindows = clipDuck,
                                playbackSpeed = clipSpeed,
                                pitch = clipPitch,
                                antiMusicEq140To6k = project.clipAntiMusicEq,
                                edgeFadeMs = 20
                            )
                        } else {
                            tracks += MixTrackSpec.UriSegment(
                                uri = itemUri,
                                startMs = slot.clipStartMs,
                                clipStartMs = baseStartMs,
                                clipEndMs = baseEndMs,
                                gain = item.clipVolume.coerceIn(0f, 1f),
                                duckWindows = clipDuck,
                                playbackSpeed = clipSpeed,
                                pitch = clipPitch,
                                antiMusicEq140To6k = project.clipAntiMusicEq,
                                edgeFadeMs = 20
                            )
                        }
                    }

                    if (hasTts) {
                        val ttsCutFadeStartMs = computeTtsTailFadeStartMs(
                            ttsStartMs = ttsStartMs,
                            ttsDurationMs = ttsFit.fittedDurationMs,
                            slotEndMs = slot.phaseBEndMs
                        )
                        tracks += MixTrackSpec.UriSegment(
                            uri = Uri.fromFile(ttsFile),
                            startMs = ttsStartMs,
                            clipStartMs = 0L,
                            clipEndMs = item.commentaryDurationMs,
                            gain = 1.0f,
                            cutFadeStartMs = ttsCutFadeStartMs,
                            cutFadeDurationMs = TTS_TAIL_FADE_MS,
                            vocalChainDsp = isV35Overdrive,
                            playbackSpeed = ttsFit.speed,
                            edgeFadeMs = 20
                        )
                        val duckFactor = if (project.autoProceduralBgm) BGM_TTS_DUCK_FACTOR else 0.65f
                        bgmDuckWindows += DuckWindow(ttsStartMs, ttsEndMs, duckFactor)
                        ttsDuckWindows += DuckWindow(
                            startMs = ttsStartMs,
                            endMs = ttsEndMs,
                            factor = SFX_TTS_DUCK_FACTOR,
                            rampMs = 20
                        )
                    }

                    if (slot.hasPostClipMemePhase && !item.postClipMeme?.sfx.isNullOrBlank()) {
                        val cStart = slot.phaseCStartMs.coerceAtLeast(0L)
                        val cEnd = slot.slotEndMs.coerceAtLeast(cStart + 100L)
                        bgmDuckWindows += DuckWindow(
                            startMs = cStart,
                            endMs = cEnd,
                            factor = BGM_POST_MEME_SFX_DUCK_FACTOR,
                            rampMs = 50
                        )
                    }

                    if (freezeStopPcm != null && slot.hasFreezeHold) {
                        val freezeTtsDucks = ttsDuckWindows.map {
                            it.copy(factor = (it.factor * 0.63f).coerceIn(0.15f, 1.0f))
                        }
                        tracks += MixTrackSpec.PcmArray(
                            startMs = slot.freezeOutputStartMs.coerceAtLeast(0L),
                            pcm48kStereo = freezeStopPcm,
                            gain = 0.10f,
                            duckWindows = freezeTtsDucks,
                            edgeFadeMs = 20
                        )
                    }

                    if (roamWhooshPcm != null && punchPopPcm != null) {
                        val clipChoreo = episodeChoreo?.clips?.getOrNull(slot.displayOrderIndex)
                        val punchOffset = clipChoreo?.punchlineBeatOffsetMs ?: (item.clipDurationMs * 0.55).toLong()
                        val outPunchOffset = RankingTimelinePlan.scaleOffsetMsForSpeed(punchOffset, clipSpeed)
                        val mappedPunch = if (slot.hasFreezeHold && punchOffset >= slot.freezeSourceRelMs) {
                            outPunchOffset + slot.freezeHoldDurationMs
                        } else {
                            outPunchOffset
                        }
                        val whooshMs = (slot.clipStartMs + mappedPunch).coerceIn(slot.clipStartMs, slot.phaseBEndMs)
                        tracks += MixTrackSpec.PcmArray(
                            startMs = whooshMs,
                            pcm48kStereo = roamWhooshPcm,
                            gain = 0.16f,
                            edgeFadeMs = 20
                        )
                        tracks += MixTrackSpec.PcmArray(
                            startMs = (whooshMs + 35L).coerceAtMost(slot.phaseBEndMs),
                            pcm48kStereo = punchPopPcm,
                            gain = 0.18f,
                            edgeFadeMs = 20
                        )
                    }
                }
                val resolvedCueUriCache = HashMap<String, Uri?>()
                val scheduledSfx = computeRankingSfxSchedule(project)
                val freezeFoleyDucks = ttsDuckWindows.map {
                    it.copy(factor = (it.factor * 0.63f).coerceIn(0.15f, 1.0f))
                }
                for (sfxEvent in scheduledSfx) {
                    val cacheKey = "${sfxEvent.cue}|${sfxEvent.fallbackUri.orEmpty()}"
                    val sfxUri = resolvedCueUriCache.getOrPut(cacheKey) {
                        FreesoundSfxRepository.resolveSfx(context, sfxEvent.cue, vaultItems, freesoundApiKey)?.uri
                            ?: sfxEvent.fallbackUri?.let { Uri.parse(it) }
                    }
                    if (sfxUri != null) {
                        loadSmallSfx(sfxUri)?.let { sfxPcm ->
                            tracks += MixTrackSpec.PcmArray(
                                startMs = sfxEvent.triggerMs,
                                pcm48kStereo = sfxPcm,
                                gain = sfxEvent.gain,
                                duckWindows = if (sfxEvent.isFreezeFoley) freezeFoleyDucks else resolveSfxDuckWindows(sfxEvent.gain, ttsDuckWindows),
                                cutFadeStartMs = sfxEvent.cutFadeStartMs,
                                cutFadeDurationMs = 120L,
                                edgeFadeMs = 20
                            )
                        }
                    }
                }
                bgmDuckWindows += computeRankingWhiteBloomDuckWindows(project, timeline)
                val resolvedBgmSpec = resolveRankingBgmMixSpec(
                    project = project,
                    timeline = timeline,
                    vaultItems = vaultItems,
                    duckWindows = bgmDuckWindows
                )
                if (resolvedBgmSpec != null) {
                    tracks += resolvedBgmSpec
                }
                val bgmDesc = when (resolvedBgmSpec) {
                    is MixTrackSpec.UriSegment -> if (project.usesAutoVaultBgm && project.bgmUri.isNullOrBlank()) "autoVault" else "uri"
                    is MixTrackSpec.ProceduralRankingBgm -> "procedural"
                    else -> "none"
                }
                ActionTraceLogger.log(
                    TraceTag.AUDIO_EXPORT,
                    "Ranking premix prepared: ${slots.size} clips (teaser=${timeline.teaserSegment != null}), ${scheduledSfx.size} SFX cues, $totalBleepsCount bleeps, bgm=$bgmDesc."
                )
            }

            ProjectMode.REACTION -> {
                val clipDurMs = (project.sourceClipEndMs - project.sourceClipStartMs).coerceAtLeast(500L)
                if (project.sourceVolume > 0.005f) {
                    val sStart = project.sourceClipStartMs.coerceAtLeast(0L)
                    tracks += MixTrackSpec.UriSegment(
                        uri = defaultVideoUri,
                        startMs = 0L,
                        clipStartMs = sStart,
                        clipEndMs = sStart + clipDurMs,
                        gain = project.sourceVolume.coerceIn(0f, 1f)
                    )
                }
                if (project.reactorVolume > 0.005f) {
                    val reactorUri = project.reactorVideoUri?.let { Uri.parse(it) } ?: defaultVideoUri
                    val rStart = project.reactorStartMs.coerceAtLeast(0L)
                    tracks += MixTrackSpec.UriSegment(
                        uri = reactorUri,
                        startMs = 0L,
                        clipStartMs = rStart,
                        clipEndMs = rStart + clipDurMs,
                        gain = project.reactorVolume.coerceIn(0f, 1f)
                    )
                }
            }
        }

        if (tracks.isEmpty()) return@withContext null

        val guardIdx = if (project.mode == ProjectMode.RHYME_CHECK &&
            (project.optionalIntroTtsPath.isNullOrBlank() || project.optionalIntroDurationMs <= 0L) &&
            !(project.useReplacementAudio && !project.replacementAudioUri.isNullOrBlank())
        ) {
            requiredTrackIdx
        } else {
            -1
        }

        val outFile = File(context.cacheDir, "premix_${project.id}_${System.currentTimeMillis()}.wav")
        val ok = streamMixTracksToWav(
            context = context,
            outputFile = outFile,
            totalDurationMs = totalDurationMs,
            tracks = tracks,
            requireTrackIndexSuccess = guardIdx,
            normalizeLoudnessLufs = if (project.mode == ProjectMode.RHYME_CHECK) -14.0f else null
        )
        if (ok) {
            ActionTraceLogger.log(
                TraceTag.AUDIO_EXPORT,
                "48kHz stereo WAV premixed (${outFile.length() / 1024} KB) for ${project.mode.label}"
            )
            outFile
        } else {
            ActionTraceLogger.log(
                TraceTag.AUDIO_EXPORT,
                "48kHz stereo WAV premix failed; falling back to pipeline audio."
            )
            outFile.delete()
            null
        }
    }

    /**
     * Fits a decoded stereo 48kHz PCM clip (such as `censor-beep-1.mp3`) to exact [durationMs]
     * with smooth 15ms edge fades.
     */
    fun trimOrLoopStereoPcm16(srcStereo: ShortArray, durationMs: Long): ShortArray {
        val srcFrames = srcStereo.size / TARGET_CHANNELS
        if (srcFrames <= 0) return ShortArray(0)
        val targetFrames = ((durationMs.coerceIn(40L, 15_000L) * TARGET_SAMPLE_RATE) / 1000L).toInt().coerceAtLeast(1)
        val rampFrames = ((TARGET_SAMPLE_RATE * 15L) / 1000L).toInt().coerceIn(1, targetFrames / 2 + 1)
        val out = ShortArray(targetFrames * TARGET_CHANNELS)
        for (f in 0 until targetFrames) {
            val sIdx = (f % srcFrames) * 2
            val attack = if (f < rampFrames) f.toFloat() / rampFrames.toFloat() else 1f
            val release = if (targetFrames - 1 - f < rampFrames) (targetFrames - 1 - f).toFloat() / rampFrames.toFloat() else 1f
            val env = minOf(attack, release)
            out[f * 2] = (srcStereo[sIdx] * env).roundToInt().coerceIn(-32767, 32767).toShort()
            out[f * 2 + 1] = (srcStereo[sIdx + 1] * env).roundToInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    // ---------------------------------------------------------------------------------------------
    // Streaming PCM16 -> 48kHz Stereo Ring Reader (Zero full-clip buffering, ~96 KB footprint)
    // ---------------------------------------------------------------------------------------------

    private data class WavStreamInfo(
        val file: File,
        val sampleRate: Int,
        val channels: Int,
        val dataOffset: Long,
        val dataSizeBytes: Long
    )

    private fun parseWavInfo(file: File): WavStreamInfo? {
        if (!file.exists() || !file.isFile || file.length() < 44L) return null
        return try {
            RandomAccessFile(file, "r").use { raf ->
                val header12 = ByteArray(12)
                if (raf.read(header12) != 12) return null
                if (String(header12, 0, 4, Charsets.US_ASCII) != "RIFF") return null
                if (String(header12, 8, 4, Charsets.US_ASCII) != "WAVE") return null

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
                                if (raf.read(fmtBytes) != 16) return null
                                val bb = ByteBuffer.wrap(fmtBytes).order(ByteOrder.LITTLE_ENDIAN)
                                audioFormat = bb.short.toInt() and 0xFFFF
                                channels = bb.short.toInt() and 0xFFFF
                                sampleRate = bb.int
                                bb.int // byteRate
                                bb.short // blockAlign
                                bitsPerSample = bb.short.toInt() and 0xFFFF
                            }
                            raf.seek(bodyStart + size + (size and 1L))
                        }
                        "data" -> {
                            dataOffset = bodyStart
                            dataSize = minOf(size, (raf.length() - bodyStart).coerceAtLeast(0L))
                            break
                        }
                        else -> {
                            raf.seek(bodyStart + size + (size and 1L))
                        }
                    }
                }

                if (audioFormat == 1 && bitsPerSample == 16 && channels >= 1 && sampleRate > 0 && dataOffset >= 0L && dataSize > 0L) {
                    WavStreamInfo(file, sampleRate, channels, dataOffset, dataSize)
                } else {
                    null
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private class StreamingPcm48kReader private constructor(
        private val context: Context?,
        private val uri: Uri,
        private val clipStartMs: Long,
        private val clipEndMs: Long,
        private val loopToEnd: Boolean,
        private val wavInfo: WavStreamInfo?,
        private var extractor: MediaExtractor?,
        private var codec: MediaCodec?,
        private var srcSampleRate: Int,
        private var srcChannels: Int
    ) : Closeable {

        private val ring = ShortArray(RING_CAPACITY_FRAMES * TARGET_CHANNELS)
        private var ringHead = 0
        private var ringSizeFrames = 0

        // Resampler continuity across chunk boundaries
        private var resamplerStep = srcSampleRate.toDouble() / TARGET_SAMPLE_RATE.toDouble()
        private var srcPos = 0.0
        private var hasTailFrame = false
        private var tailL = 0f
        private var tailR = 0f

        // Reusable single-buffer staging (holds at most one decoded chunk at a time)
        private var pendingStereo = ShortArray(STREAM_CHUNK_FRAMES * TARGET_CHANNELS)
        private var pendingFrames = 0
        private var pendingStartOffset = 0 // 0 if fresh, 1 if slot 0 is carried tail frame
        private var pendingIsTailPass = false

        // MediaCodec / WAV state
        private var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT
        private var startUs = clipStartMs.coerceAtLeast(0L) * 1000L
        private val endUs = if (clipEndMs > clipStartMs) clipEndMs * 1000L else Long.MAX_VALUE
        private val bufferInfo = MediaCodec.BufferInfo()
        private var inputDone = false
        private var outputDone = false
        private var streamEosReached = false
        private var framesDecodedThisPass = 0L

        // WAV direct file reader state
        private var wavRaf: RandomAccessFile? = null
        private var wavBytesScratch = ByteArray(4_096 * 4)
        private var wavBytesRemaining = 0L
        private val wavStartByteOffset: Long = if (wavInfo != null) {
            val bytesPerFrame = wavInfo.channels * 2L
            val startFrames = (clipStartMs.coerceAtLeast(0L) * wavInfo.sampleRate) / 1000L
            (startFrames * bytesPerFrame).coerceAtMost(wavInfo.dataSizeBytes)
        } else 0L
        private val wavMaxBytesToRead: Long = if (wavInfo != null) {
            val avail = (wavInfo.dataSizeBytes - wavStartByteOffset).coerceAtLeast(0L)
            if (clipEndMs > clipStartMs) {
                val durFrames = ((clipEndMs - clipStartMs) * wavInfo.sampleRate) / 1000L
                minOf(avail, durFrames * wavInfo.channels * 2L)
            } else {
                avail
            }
        } else 0L

        var isExhausted: Boolean = false
            private set

        init {
            if (wavInfo != null) {
                wavRaf = RandomAccessFile(wavInfo.file, "r").apply {
                    seek(wavInfo.dataOffset + wavStartByteOffset)
                }
                wavBytesRemaining = wavMaxBytesToRead
            }
        }

        fun seekToMs(targetMs: Long) {
            val safeMs = targetMs.coerceAtLeast(0L)
            ringHead = 0
            ringSizeFrames = 0
            srcPos = 0.0
            hasTailFrame = false
            tailL = 0f
            tailR = 0f
            pendingFrames = 0
            pendingStartOffset = 0
            pendingIsTailPass = false
            isExhausted = false
            streamEosReached = false
            framesDecodedThisPass = 0L

            if (wavRaf != null && wavInfo != null) {
                val bytesPerFrame = wavInfo.channels * 2L
                val startFrames = (safeMs * wavInfo.sampleRate) / 1000L
                val byteOff = (startFrames * bytesPerFrame).coerceAtMost(wavInfo.dataSizeBytes)
                wavRaf?.seek(wavInfo.dataOffset + byteOff)
                wavBytesRemaining = (wavInfo.dataSizeBytes - byteOff).coerceAtLeast(0L)
            } else if (extractor != null && codec != null) {
                startUs = safeMs * 1000L
                try {
                    extractor?.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                    codec?.flush()
                    inputDone = false
                    outputDone = false
                } catch (_: Exception) {
                    streamEosReached = true
                    isExhausted = true
                }
            }
        }

        fun readFrames(dstStereo: ShortArray, dstOffsetFrames: Int, maxFrames: Int): Int {
            if (isExhausted || maxFrames <= 0) return 0
            while (ringSizeFrames < maxFrames && !streamEosReached) {
                if (pendingFrames > 0) {
                    drainPendingIntoRing()
                }
                if (ringSizeFrames >= RING_CAPACITY_FRAMES || ringSizeFrames >= maxFrames) break
                if (pendingFrames == 0) {
                    pullNextDecodedBlock()
                }
            }
            if (pendingFrames > 0 && ringSizeFrames < maxFrames) {
                drainPendingIntoRing()
            }

            val avail = minOf(maxFrames, ringSizeFrames)
            if (avail > 0) {
                val firstPart = minOf(avail, RING_CAPACITY_FRAMES - ringHead)
                System.arraycopy(
                    ring,
                    ringHead * TARGET_CHANNELS,
                    dstStereo,
                    dstOffsetFrames * TARGET_CHANNELS,
                    firstPart * TARGET_CHANNELS
                )
                val secondPart = avail - firstPart
                if (secondPart > 0) {
                    System.arraycopy(
                        ring,
                        0,
                        dstStereo,
                        (dstOffsetFrames + firstPart) * TARGET_CHANNELS,
                        secondPart * TARGET_CHANNELS
                    )
                }
                ringHead = (ringHead + avail) % RING_CAPACITY_FRAMES
                ringSizeFrames -= avail
            }
            if (streamEosReached && ringSizeFrames == 0 && pendingFrames == 0) {
                isExhausted = true
            }
            return avail
        }

        private fun pushFrameToRing(l: Short, r: Short) {
            val writeSlot = ((ringHead + ringSizeFrames) % RING_CAPACITY_FRAMES) * TARGET_CHANNELS
            ring[writeSlot] = l
            ring[writeSlot + 1] = r
            ringSizeFrames++
        }

        private fun drainPendingIntoRing() {
            val count = pendingFrames
            if (count <= 0) return

            if (srcSampleRate == TARGET_SAMPLE_RATE) {
                // 1:1 sample-rate copy into ring
                var idx = pendingStartOffset
                while (idx < count && ringSizeFrames < RING_CAPACITY_FRAMES) {
                    val base = idx * 2
                    pushFrameToRing(pendingStereo[base], pendingStereo[base + 1])
                    idx++
                }
                val consumed = idx
                val remaining = count - consumed
                if (remaining > 0) {
                    System.arraycopy(pendingStereo, consumed * 2, pendingStereo, 0, remaining * 2)
                    pendingFrames = remaining
                    pendingStartOffset = 0
                } else {
                    pendingFrames = 0
                    pendingStartOffset = 0
                }
                return
            }

            // Linear interpolation between adjacent frames; stop at count - 1 unless EOS tail pass
            val limitPos = if (pendingIsTailPass) count.toDouble() else (count - 1).toDouble()
            while (srcPos < limitPos && ringSizeFrames < RING_CAPACITY_FRAMES) {
                val i0 = srcPos.toInt().coerceIn(0, count - 1)
                val i1 = (i0 + 1).coerceIn(0, count - 1)
                val frac = (srcPos - i0).toFloat()
                val base0 = i0 * 2
                val base1 = i1 * 2
                val l0 = pendingStereo[base0].toFloat()
                val r0 = pendingStereo[base0 + 1].toFloat()
                val l1 = pendingStereo[base1].toFloat()
                val r1 = pendingStereo[base1 + 1].toFloat()
                val left = (l0 + (l1 - l0) * frac).roundToInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                val right = (r0 + (r1 - r0) * frac).roundToInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                pushFrameToRing(left, right)
                srcPos += resamplerStep
            }

            if (ringSizeFrames >= RING_CAPACITY_FRAMES && srcPos < limitPos) {
                // Ring filled mid-buffer; keep remaining unconsumed part from floor(srcPos)
                val dropFrames = srcPos.toInt().coerceIn(0, count - 1)
                if (dropFrames > 0) {
                    val keep = count - dropFrames
                    System.arraycopy(pendingStereo, dropFrames * 2, pendingStereo, 0, keep * 2)
                    pendingFrames = keep
                    pendingStartOffset = 0
                    srcPos -= dropFrames.toDouble()
                }
            } else {
                // Finished this pending block; carry the final frame across boundary
                if (!pendingIsTailPass && count >= 1) {
                    val lastBase = (count - 1) * 2
                    tailL = pendingStereo[lastBase].toFloat()
                    tailR = pendingStereo[lastBase + 1].toFloat()
                    hasTailFrame = true
                    srcPos -= (count - 1).toDouble()
                    if (srcPos < 0.0) srcPos = 0.0
                } else {
                    hasTailFrame = false
                }
                pendingFrames = 0
                pendingStartOffset = 0
            }
        }

        private fun preparePendingCapacity(totalStereoFramesNeeded: Int) {
            val neededShorts = totalStereoFramesNeeded * TARGET_CHANNELS
            if (pendingStereo.size < neededShorts) {
                pendingStereo = ShortArray(neededShorts)
            }
        }

        private fun pullNextDecodedBlock() {
            if (wavRaf != null && wavInfo != null) {
                pullNextWavBlock(wavRaf!!, wavInfo)
            } else {
                pullNextCodecBlock()
            }
        }

        private fun pullNextWavBlock(raf: RandomAccessFile, info: WavStreamInfo) {
            if (wavBytesRemaining <= 0L) {
                handleEndOfStreamPass {
                    wavRaf?.seek(info.dataOffset + wavStartByteOffset)
                    wavBytesRemaining = wavMaxBytesToRead
                }
                return
            }

            val bytesPerFrame = info.channels * 2
            val maxReadBytes = minOf(wavBytesRemaining, 4_096L * bytesPerFrame).toInt()
            if (wavBytesScratch.size < maxReadBytes) {
                wavBytesScratch = ByteArray(maxReadBytes)
            }
            val bytesRead = raf.read(wavBytesScratch, 0, maxReadBytes)
            if (bytesRead <= 0) {
                wavBytesRemaining = 0L
                handleEndOfStreamPass {
                    wavRaf?.seek(info.dataOffset + wavStartByteOffset)
                    wavBytesRemaining = wavMaxBytesToRead
                }
                return
            }
            wavBytesRemaining -= bytesRead.toLong()
            val framesRead = bytesRead / bytesPerFrame
            if (framesRead <= 0) return

            framesDecodedThisPass += framesRead.toLong()
            val carry = if (hasTailFrame && srcSampleRate != TARGET_SAMPLE_RATE) 1 else 0
            preparePendingCapacity(framesRead + carry)
            var outOffset = 0
            if (carry == 1) {
                pendingStereo[0] = tailL.roundToInt().toShort()
                pendingStereo[1] = tailR.roundToInt().toShort()
                outOffset = 1
                pendingStartOffset = 1
            } else {
                pendingStartOffset = 0
            }

            val sb = ByteBuffer.wrap(wavBytesScratch, 0, framesRead * bytesPerFrame)
                .order(ByteOrder.LITTLE_ENDIAN)
                .asShortBuffer()
            if (info.channels == 1) {
                for (f in 0 until framesRead) {
                    val v = sb.get()
                    val dst = (outOffset + f) * 2
                    pendingStereo[dst] = v
                    pendingStereo[dst + 1] = v
                }
            } else {
                for (f in 0 until framesRead) {
                    val l = sb.get()
                    val r = sb.get()
                    for (ch in 2 until info.channels) sb.get()
                    val dst = (outOffset + f) * 2
                    pendingStereo[dst] = l
                    pendingStereo[dst + 1] = r
                }
            }
            pendingFrames = outOffset + framesRead
            pendingIsTailPass = wavBytesRemaining <= 0L && !loopToEnd
        }

        private fun pullNextCodecBlock() {
            val c = codec ?: run {
                streamEosReached = true
                return
            }
            val ex = extractor ?: run {
                streamEosReached = true
                return
            }
            val timeoutUs = 8_000L
            var idleRetries = 0

            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = c.dequeueInputBuffer(timeoutUs)
                    if (inIdx >= 0) {
                        val inBuf = c.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val sampleSize = ex.readSampleData(inBuf, 0)
                            if (sampleSize < 0) {
                                c.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                val pts = ex.sampleTime
                                if (pts > endUs + 200_000L) {
                                    c.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                    inputDone = true
                                } else {
                                    c.queueInputBuffer(inIdx, 0, sampleSize, pts, 0)
                                    ex.advance()
                                }
                            }
                        }
                    }
                }

                val outIdx = c.dequeueOutputBuffer(bufferInfo, timeoutUs)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = c.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            srcSampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(1)
                            resamplerStep = srcSampleRate.toDouble() / TARGET_SAMPLE_RATE.toDouble()
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            srcChannels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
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
                        var extractedFrames = 0
                        if (bufferInfo.size > 0) {
                            val outBuf = c.getOutputBuffer(outIdx)
                            if (outBuf != null) {
                                outBuf.position(bufferInfo.offset)
                                outBuf.limit(bufferInfo.offset + bufferInfo.size)
                                val pts = bufferInfo.presentationTimeUs
                                val frameDurUs = 1_000_000L / srcSampleRate.coerceAtLeast(1)
                                val isFloat = pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT
                                val sampleBytes = if (isFloat) 4 else 2
                                val chCount = srcChannels.coerceAtLeast(1)
                                val totalFramesInBuf = (bufferInfo.size / sampleBytes) / chCount

                                // Count frames in [startUs .. endUs) first so allocation stays minimal
                                var validFrames = 0
                                for (fIdx in 0 until totalFramesInBuf) {
                                    val fPts = pts + fIdx * frameDurUs
                                    if (fPts in startUs until endUs) validFrames++
                                }

                                if (validFrames > 0) {
                                    val carry = if (hasTailFrame && srcSampleRate != TARGET_SAMPLE_RATE) 1 else 0
                                    preparePendingCapacity(validFrames + carry)
                                    var writeOffset = 0
                                    if (carry == 1) {
                                        pendingStereo[0] = tailL.roundToInt().toShort()
                                        pendingStereo[1] = tailR.roundToInt().toShort()
                                        writeOffset = 1
                                        pendingStartOffset = 1
                                    } else {
                                        pendingStartOffset = 0
                                    }

                                    if (isFloat) {
                                        val fb = outBuf.order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
                                        for (fIdx in 0 until totalFramesInBuf) {
                                            val fPts = pts + fIdx * frameDurUs
                                            val inRange = fPts in startUs until endUs
                                            var l = 0.toShort()
                                            var r = 0.toShort()
                                            for (ch in 0 until chCount) {
                                                val s = (fb.get() * 32767f).roundToInt()
                                                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                                                if (ch == 0) l = s
                                                else if (ch == 1) r = s
                                            }
                                            if (chCount == 1) r = l
                                            if (inRange) {
                                                val dst = (writeOffset + extractedFrames) * 2
                                                pendingStereo[dst] = l
                                                pendingStereo[dst + 1] = r
                                                extractedFrames++
                                            }
                                        }
                                    } else {
                                        val sb = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                                        for (fIdx in 0 until totalFramesInBuf) {
                                            val fPts = pts + fIdx * frameDurUs
                                            val inRange = fPts in startUs until endUs
                                            var l = 0.toShort()
                                            var r = 0.toShort()
                                            for (ch in 0 until chCount) {
                                                val s = sb.get()
                                                if (ch == 0) l = s
                                                else if (ch == 1) r = s
                                            }
                                            if (chCount == 1) r = l
                                            if (inRange) {
                                                val dst = (writeOffset + extractedFrames) * 2
                                                pendingStereo[dst] = l
                                                pendingStereo[dst + 1] = r
                                                extractedFrames++
                                            }
                                        }
                                    }
                                    pendingFrames = writeOffset + extractedFrames
                                    framesDecodedThisPass += extractedFrames.toLong()
                                }
                            }
                        }
                        c.releaseOutputBuffer(outIdx, false)
                        val reachedEos = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0 ||
                            bufferInfo.presentationTimeUs >= endUs
                        if (reachedEos) {
                            outputDone = true
                            pendingIsTailPass = !loopToEnd
                        }
                        if (extractedFrames > 0) return
                    }
                }
            }

            if (outputDone) {
                handleEndOfStreamPass {
                    try {
                        ex.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                        c.flush()
                        inputDone = false
                        outputDone = false
                    } catch (_: Exception) {
                        streamEosReached = true
                    }
                }
            }
        }

        private inline fun handleEndOfStreamPass(onRewind: () -> Unit) {
            if (loopToEnd && framesDecodedThisPass > 0L) {
                framesDecodedThisPass = 0L
                hasTailFrame = false
                srcPos = 0.0
                onRewind()
            } else {
                // Flush the single carried tail frame if resampling without looping
                if (hasTailFrame && srcSampleRate != TARGET_SAMPLE_RATE && pendingFrames == 0) {
                    preparePendingCapacity(1)
                    pendingStereo[0] = tailL.roundToInt().toShort()
                    pendingStereo[1] = tailR.roundToInt().toShort()
                    pendingFrames = 1
                    pendingStartOffset = 0
                    pendingIsTailPass = true
                    hasTailFrame = false
                }
                streamEosReached = true
            }
        }

        override fun close() {
            try { wavRaf?.close() } catch (_: Exception) {}
            wavRaf = null
            try { codec?.stop() } catch (_: Exception) {}
            try { codec?.release() } catch (_: Exception) {}
            codec = null
            try { extractor?.release() } catch (_: Exception) {}
            extractor = null
        }

        companion object {
            fun open(
                context: Context?,
                uri: Uri,
                clipStartMs: Long,
                clipEndMs: Long,
                loopToEnd: Boolean
            ): StreamingPcm48kReader? {
                if (uri.scheme == "file") {
                    val file = uri.path?.let { File(it) }
                    if (file != null) {
                        val wavInfo = parseWavInfo(file)
                        if (wavInfo != null) {
                            return StreamingPcm48kReader(
                                context = context,
                                uri = uri,
                                clipStartMs = clipStartMs,
                                clipEndMs = clipEndMs,
                                loopToEnd = loopToEnd,
                                wavInfo = wavInfo,
                                extractor = null,
                                codec = null,
                                srcSampleRate = wavInfo.sampleRate,
                                srcChannels = wavInfo.channels
                            )
                        }
                    }
                }

                if (context == null) return null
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
                    if (audioTrackIdx == -1 || format == null) {
                        extractor.release()
                        return null
                    }
                    val mime = format.getString(MediaFormat.KEY_MIME) ?: run {
                        extractor.release()
                        return null
                    }
                    extractor.selectTrack(audioTrackIdx)

                    val startUs = clipStartMs.coerceAtLeast(0L) * 1000L
                    if (startUs > 0L) {
                        extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                    }

                    codec = MediaCodec.createDecoderByType(mime)
                    codec.configure(format, null, null, 0)
                    codec.start()

                    val rate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        format.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(1)
                    } else 44_100
                    val channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                    } else 2

                    StreamingPcm48kReader(
                        context = context,
                        uri = uri,
                        clipStartMs = clipStartMs,
                        clipEndMs = clipEndMs,
                        loopToEnd = loopToEnd,
                        wavInfo = null,
                        extractor = extractor,
                        codec = codec,
                        srcSampleRate = rate,
                        srcChannels = channels
                    )
                } catch (_: Exception) {
                    try { codec?.stop() } catch (_: Exception) {}
                    try { codec?.release() } catch (_: Exception) {}
                    try { extractor.release() } catch (_: Exception) {}
                    null
                }
            }
        }
    }

    private fun resolveAudioDurationMs(context: Context, uri: Uri): Long {
        if (uri.scheme == "file") {
            uri.path?.let { File(it) }?.let { file ->
                parseWavInfo(file)?.let { wav ->
                    val bytesPerSec = wav.sampleRate.toDouble() * wav.channels.toDouble() * 2.0
                    if (bytesPerSec > 0.0) {
                        return ((wav.dataSizeBytes.toDouble() / bytesPerSec) * 1000.0).toLong().coerceAtLeast(0L)
                    }
                }
            }
        }
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, uri, null)
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/") && fmt.containsKey(MediaFormat.KEY_DURATION)) {
                    return (fmt.getLong(MediaFormat.KEY_DURATION) / 1000L).coerceAtLeast(0L)
                }
            }
            0L
        } catch (_: Exception) {
            0L
        } finally {
            try { extractor.release() } catch (_: Exception) {}
        }
    }

    /**
     * Bounded-memory streaming Beat track reader with [SonicAudioProcessor] pitch-preserved tempo
     * stretch, [BeatTimelineCalculator] breaks/phase resets, and vocal-priority RMS auto-ducking.
     */
    @OptIn(UnstableApi::class)
    private class StreamingBeatTrackSource private constructor(
        private val spec: MixTrackSpec.BeatTrack,
        private val beatDurationMs: Long,
        private var reader: StreamingPcm48kReader?,
        private val directPcm: ShortArray?,
        private val clipTotalFrames: Long = Long.MAX_VALUE
    ) : Closeable {

        private val speed = spec.beatSpeed.coerceIn(0.85f, 1.15f)
        private val useSonic = abs(speed - 1.0f) > 0.001f
        private val sonic: SonicAudioProcessor? = if (useSonic) {
            SonicAudioProcessor().apply {
                setSpeed(speed)
                setPitch(1.0f)
                configure(AudioProcessor.AudioFormat(TARGET_SAMPLE_RATE, TARGET_CHANNELS, C.ENCODING_PCM_16BIT))
                flush(AudioProcessor.StreamMetadata.DEFAULT)
            }
        } else null

        private val directTotalFrames = (directPcm?.size ?: 0) / TARGET_CHANNELS
        private var directCursorFrame = 0

        private val srcScratch = ShortArray(STREAM_CHUNK_FRAMES * TARGET_CHANNELS)
        private val beatScratch = ShortArray(STREAM_CHUNK_FRAMES * TARGET_CHANNELS)
        private val eqCarveScratch = ShortArray(STREAM_CHUNK_FRAMES * TARGET_CHANNELS)
        private val sonicInputByteBuf: ByteBuffer? = if (useSonic) {
            ByteBuffer.allocateDirect(STREAM_CHUNK_FRAMES * TARGET_CHANNELS * 2).order(ByteOrder.nativeOrder())
        } else null

        // Small bounded FIFO for SonicAudioProcessor output frames (~16,384 stereo frames)
        private var sonicOutRing = ShortArray(RING_CAPACITY_FRAMES * TARGET_CHANNELS)
        private var sonicOutHead = 0
        private var sonicOutFrames = 0

        private var lastCompletedBreaks = 0
        private var wasMutedByBreak = false
        private var currentDuckGain = 1.0f
        private var initializedPhase = false
        private val tailFadeFrames = (TARGET_SAMPLE_RATE * 0.25).toLong().coerceAtLeast(1L)

        // Base -3 dB @ 2000 Hz + dynamic presence pocket -4.5 dB @ 2400 Hz (Q=1.1) driven by vocal ducking
        private val vocalPocketEq: StereoBiquadFilter? = if (spec.beatDucking) {
            StereoBiquadFilter.createPeakingEq(freqHz = 2_000f, q = 1.0f, gainDb = -3.0f)
        } else null
        private val dynamicPresenceBell: StereoBiquadFilter? = if (spec.beatDucking) {
            StereoBiquadFilter.createPeakingEq(freqHz = 2_400f, q = 1.1f, gainDb = -4.5f)
        } else null

        // Bounded staging buffer for 280ms vinyl tape-stop pitch/speed-down resampling (zero per-frame alloc)
        private val tapeSrcBuf = ShortArray(STREAM_CHUNK_FRAMES * TARGET_CHANNELS)
        private var tapeAvailFrames = 0
        private var tapeReadPos = 0.0
        private var tapeActive = false

        init {
            val initPosSec = BeatTimelineCalculator.evaluate(
                clipTimeSec = 0.0,
                beatDurationSec = beatDurationMs / 1000.0,
                beatSpeed = speed,
                beatOffsetMs = spec.beatOffsetMs,
                beatBreaks = spec.beatBreaks
            ).beatSourcePosSec
            seekSourceToMs((initPosSec * 1000.0).toLong())
            initializedPhase = true
        }

        private fun seekSourceToMs(posMs: Long) {
            val wrappedMs = if (beatDurationMs > 0L) {
                ((posMs % beatDurationMs) + beatDurationMs) % beatDurationMs
            } else {
                posMs.coerceAtLeast(0L)
            }
            if (directPcm != null && directTotalFrames > 0) {
                val targetFrame = ((wrappedMs * TARGET_SAMPLE_RATE) / 1000L).toInt().coerceIn(0, directTotalFrames - 1)
                directCursorFrame = targetFrame
            } else {
                reader?.seekToMs(wrappedMs)
            }
            sonic?.flush(AudioProcessor.StreamMetadata.DEFAULT)
            sonicOutHead = 0
            sonicOutFrames = 0
            tapeActive = false
            tapeAvailFrames = 0
            tapeReadPos = 0.0
        }

        fun mixIntoChunk(
            clipStartFrame: Long,
            framesNeeded: Int,
            chunkOffsetFrames: Int,
            outAccum: FloatArray
        ): Int {
            if (framesNeeded <= 0) return 0
            val beatDurSec = beatDurationMs / 1000.0
            val sortedBreaks = if (spec.beatBreaks.size <= 1) {
                spec.beatBreaks.filter { it.endSec > it.startSec }
            } else {
                spec.beatBreaks.filter { it.endSec > it.startSec }.sortedBy { it.startSec }
            }

            // Compute frame-level RMS ducking multiplier curve ahead of mixing
            var processed = 0
            while (processed < framesNeeded) {
                val curFrame = clipStartFrame + processed
                val curTimeSec = curFrame.toDouble() / TARGET_SAMPLE_RATE.toDouble()
                val state = BeatTimelineCalculator.evaluate(
                    clipTimeSec = curTimeSec,
                    beatDurationSec = beatDurSec,
                    beatSpeed = speed,
                    beatOffsetMs = spec.beatOffsetMs,
                    beatBreaks = sortedBreaks
                )

                // Trigger phase reset cleanly whenever a BeatBreak just completed
                if (initializedPhase && state.completedBreakCount > lastCompletedBreaks) {
                    val lastBrk = sortedBreaks[state.completedBreakCount - 1]
                    lastCompletedBreaks = state.completedBreakCount
                    val resumePosMs = (lastBrk.resumeAtSec.coerceAtLeast(0.0) * 1000.0).toLong()
                    seekSourceToMs(resumePosMs)
                }

                // Determine contiguous sub-span up to the next BeatBreak boundary (tape_stop start, break start, break end)
                var spanFrames = framesNeeded - processed
                for (brk in sortedBreaks) {
                    val endFrame = (brk.endSec * TARGET_SAMPLE_RATE.toDouble()).toLong()
                    if (endFrame > curFrame && endFrame < curFrame + spanFrames) {
                        spanFrames = (endFrame - curFrame).toInt().coerceAtLeast(1)
                    }
                    val startFrame = (brk.startSec * TARGET_SAMPLE_RATE.toDouble()).toLong()
                    if (startFrame > curFrame && startFrame < curFrame + spanFrames) {
                        spanFrames = (startFrame - curFrame).toInt().coerceAtLeast(1)
                    }
                    if (brk.isTapeStop && brk.startSec > 0.005) {
                        val tapeWindow = minOf(BeatTimelineCalculator.TAPE_STOP_WINDOW_SEC, brk.startSec)
                        val tapeFrame = ((brk.startSec - tapeWindow) * TARGET_SAMPLE_RATE.toDouble()).toLong()
                        if (tapeFrame > curFrame && tapeFrame < curFrame + spanFrames) {
                            spanFrames = (tapeFrame - curFrame).toInt().coerceAtLeast(1)
                        }
                    }
                }

                if (state.isMutedByBreak) {
                    wasMutedByBreak = true
                    tapeActive = false
                    tapeAvailFrames = 0
                    tapeReadPos = 0.0
                    // Decay ducking envelope smoothly during silent break
                    updateDuckOnly(chunkOffsetFrames + processed, spanFrames, outAccum)
                    processed += spanFrames
                    continue
                }
                wasMutedByBreak = false

                val got = if (state.isTapeStopping) {
                    readTapeStopFrames(beatScratch, spanFrames, curFrame, beatDurSec, sortedBreaks)
                } else {
                    tapeActive = false
                    tapeAvailFrames = 0
                    tapeReadPos = 0.0
                    readStretchedFrames(beatScratch, spanFrames)
                }
                if (got <= 0) {
                    processed += spanFrames
                    continue
                }

                vocalPocketEq?.processStereoShortsInPlace(beatScratch, got)
                if (dynamicPresenceBell != null) {
                    System.arraycopy(beatScratch, 0, eqCarveScratch, 0, got * TARGET_CHANNELS)
                    dynamicPresenceBell.processStereoShortsInPlace(eqCarveScratch, got)
                }

                // Mix into accum in 240-frame (5ms) RMS sub-windows with smooth attack/release + frequency-aware ducking
                val rmsWindow = 240
                var subOffset = 0
                while (subOffset < got) {
                    val winFrames = minOf(rmsWindow, got - subOffset)
                    val targetDuck = if (spec.beatDucking) {
                        val vocalRms = computeAccumRms(
                            accum = outAccum,
                            offsetFrames = chunkOffsetFrames + processed + subOffset,
                            frames = winFrames
                        )
                        if (vocalRms > 0.028f) 0.72f else 1.0f
                    } else {
                        1.0f
                    }

                    val dtMs = (winFrames * 1000f) / TARGET_SAMPLE_RATE.toFloat()
                    val alpha = if (targetDuck < currentDuckGain) {
                        1f - exp((-dtMs / 30f).toDouble()).toFloat() // ~30ms attack
                    } else {
                        1f - exp((-dtMs / 180f).toDouble()).toFloat() // ~180ms release
                    }
                    val startDuck = currentDuckGain
                    val endDuck = startDuck + (targetDuck - startDuck) * alpha.coerceIn(0f, 1f)
                    currentDuckGain = endDuck

                    for (f in 0 until winFrames) {
                        val frameIdxInSpan = subOffset + f
                        val absBeatFrame = curFrame + frameIdxInSpan
                        val frameTimeSec = absBeatFrame.toDouble() / TARGET_SAMPLE_RATE.toDouble()
                        val bGain = BeatTimelineCalculator.evaluate(
                            clipTimeSec = frameTimeSec,
                            beatDurationSec = beatDurSec,
                            beatSpeed = speed,
                            beatOffsetMs = spec.beatOffsetMs,
                            beatBreaks = sortedBreaks
                        ).breakGain
                        val frac = if (winFrames <= 1) 1f else f.toFloat() / (winFrames - 1).toFloat()
                        val duckVal = startDuck + (endDuck - startDuck) * frac
                        val duckDepth = if (dynamicPresenceBell != null) {
                            ((1.0f - duckVal) / (1.0f - 0.72f)).coerceIn(0f, 1f)
                        } else 0f
                        val tailMult = if (spec.loopTailFade && clipTotalFrames > tailFadeFrames && absBeatFrame >= clipTotalFrames - tailFadeFrames) {
                            ((clipTotalFrames - 1L - absBeatFrame).coerceAtLeast(0L).toFloat() / tailFadeFrames.toFloat()).coerceIn(0f, 1f)
                        } else 1f
                        val effGain = spec.gain * bGain * duckVal * tailMult

                        val srcIdx = frameIdxInSpan * 2
                        val dstIdx = (chunkOffsetFrames + processed + frameIdxInSpan) * 2
                        if (duckDepth > 0.01f) {
                            val sL = beatScratch[srcIdx] + (eqCarveScratch[srcIdx] - beatScratch[srcIdx]) * duckDepth
                            val sR = beatScratch[srcIdx + 1] + (eqCarveScratch[srcIdx + 1] - beatScratch[srcIdx + 1]) * duckDepth
                            outAccum[dstIdx] += sL * effGain
                            outAccum[dstIdx + 1] += sR * effGain
                        } else {
                            outAccum[dstIdx] += beatScratch[srcIdx] * effGain
                            outAccum[dstIdx + 1] += beatScratch[srcIdx + 1] * effGain
                        }
                    }
                    subOffset += winFrames
                }
                processed += got
            }
            return framesNeeded
        }

        private fun readTapeStopFrames(
            dst: ShortArray,
            framesNeeded: Int,
            curFrame: Long,
            beatDurSec: Double,
            sortedBreaks: List<BeatBreak>
        ): Int {
            if (!tapeActive) {
                tapeActive = true
                tapeAvailFrames = 0
                tapeReadPos = 0.0
            }
            for (f in 0 until framesNeeded) {
                val floorPos = tapeReadPos.toInt()
                if (floorPos + 2 >= tapeAvailFrames) {
                    val keep = (tapeAvailFrames - floorPos).coerceAtLeast(0)
                    if (keep > 0 && floorPos > 0) {
                        System.arraycopy(tapeSrcBuf, floorPos * 2, tapeSrcBuf, 0, keep * 2)
                    }
                    tapeAvailFrames = keep
                    tapeReadPos -= floorPos.toDouble()
                    val space = STREAM_CHUNK_FRAMES - tapeAvailFrames
                    if (space > 0) {
                        val pulled = readStretchedIntoOffset(tapeSrcBuf, tapeAvailFrames, space)
                        tapeAvailFrames += pulled
                    }
                }
                if (tapeAvailFrames <= 0) {
                    dst[f * 2] = 0
                    dst[f * 2 + 1] = 0
                } else {
                    val i0 = tapeReadPos.toInt().coerceIn(0, tapeAvailFrames - 1)
                    val i1 = (i0 + 1).coerceIn(0, tapeAvailFrames - 1)
                    val frac = (tapeReadPos - i0).toFloat().coerceIn(0f, 1f)
                    val l = tapeSrcBuf[i0 * 2] + (tapeSrcBuf[i1 * 2] - tapeSrcBuf[i0 * 2]) * frac
                    val r = tapeSrcBuf[i0 * 2 + 1] + (tapeSrcBuf[i1 * 2 + 1] - tapeSrcBuf[i0 * 2 + 1]) * frac
                    dst[f * 2] = l.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                    dst[f * 2 + 1] = r.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                }
                val frameTimeSec = (curFrame + f).toDouble() / TARGET_SAMPLE_RATE.toDouble()
                val factor = BeatTimelineCalculator.evaluate(
                    clipTimeSec = frameTimeSec,
                    beatDurationSec = beatDurSec,
                    beatSpeed = speed,
                    beatOffsetMs = spec.beatOffsetMs,
                    beatBreaks = sortedBreaks
                ).tapeStopSpeedFactor.coerceIn(0.05f, 1.0f)
                tapeReadPos += factor.toDouble()
            }
            return framesNeeded
        }

        private fun readStretchedIntoOffset(dst: ShortArray, dstOffsetFrames: Int, maxFrames: Int): Int {
            val got = readStretchedFrames(srcScratch, minOf(maxFrames, STREAM_CHUNK_FRAMES))
            if (got > 0) {
                System.arraycopy(srcScratch, 0, dst, dstOffsetFrames * 2, got * 2)
            }
            return got
        }

        private fun updateDuckOnly(chunkOffsetFrames: Int, spanFrames: Int, outAccum: FloatArray) {
            val rmsWindow = 240
            var subOffset = 0
            while (subOffset < spanFrames) {
                val winFrames = minOf(rmsWindow, spanFrames - subOffset)
                val targetDuck = if (spec.beatDucking) {
                    val vocalRms = computeAccumRms(outAccum, chunkOffsetFrames + subOffset, winFrames)
                    if (vocalRms > 0.028f) 0.72f else 1.0f
                } else 1.0f
                val dtMs = (winFrames * 1000f) / TARGET_SAMPLE_RATE.toFloat()
                val alpha = if (targetDuck < currentDuckGain) {
                    1f - exp((-dtMs / 30f).toDouble()).toFloat()
                } else {
                    1f - exp((-dtMs / 180f).toDouble()).toFloat()
                }
                currentDuckGain += (targetDuck - currentDuckGain) * alpha.coerceIn(0f, 1f)
                subOffset += winFrames
            }
        }

        private fun computeAccumRms(accum: FloatArray, offsetFrames: Int, frames: Int): Float {
            if (frames <= 0) return 0f
            var sumSq = 0.0
            for (i in 0 until frames) {
                val idx = (offsetFrames + i) * 2
                val monoNorm = ((accum[idx] + accum[idx + 1]) * 0.5) / 32767.0
                sumSq += monoNorm * monoNorm
            }
            return sqrt(sumSq / frames.toDouble()).toFloat()
        }

        private fun readRawBeatPass(dst: ShortArray, maxFrames: Int): Pair<Int, Boolean> {
            if (directPcm != null && directTotalFrames > 0) {
                val avail = minOf(maxFrames, directTotalFrames - directCursorFrame)
                if (avail > 0) {
                    System.arraycopy(directPcm, directCursorFrame * 2, dst, 0, avail * 2)
                    directCursorFrame += avail
                }
                val hitEof = directCursorFrame >= directTotalFrames
                return avail to hitEof
            }
            val r = reader ?: return 0 to true
            val got = r.readFrames(dst, 0, maxFrames)
            return got to r.isExhausted
        }

        private fun rewindToLoopStart() {
            if (directPcm != null) {
                directCursorFrame = 0
            } else {
                reader?.seekToMs(0L)
            }
        }

        private fun pushSonicOutFrames(buf: ShortArray, frames: Int) {
            if (frames <= 0) return
            if (sonicOutFrames + frames > sonicOutRing.size / 2) {
                // Re-compact ring or grow modestly if Sonic bursts slightly
                val newCapFrames = maxOf((sonicOutRing.size / 2) * 2, sonicOutFrames + frames)
                val next = ShortArray(newCapFrames * 2)
                for (i in 0 until sonicOutFrames) {
                    val slot = ((sonicOutHead + i) % (sonicOutRing.size / 2)) * 2
                    next[i * 2] = sonicOutRing[slot]
                    next[i * 2 + 1] = sonicOutRing[slot + 1]
                }
                sonicOutRing = next
                sonicOutHead = 0
            }
            val capFrames = sonicOutRing.size / 2
            for (i in 0 until frames) {
                val slot = ((sonicOutHead + sonicOutFrames + i) % capFrames) * 2
                sonicOutRing[slot] = buf[i * 2]
                sonicOutRing[slot + 1] = buf[i * 2 + 1]
            }
            sonicOutFrames += frames
        }

        private fun drainSonicProcessor() {
            val s = sonic ?: return
            while (true) {
                val outBuf = s.getOutput()
                if (!outBuf.hasRemaining()) break
                val outSamples = outBuf.remaining() / 2
                val outFrames = outSamples / TARGET_CHANNELS
                if (outFrames <= 0) {
                    outBuf.position(outBuf.limit())
                    break
                }
                val temp = ShortArray(outFrames * TARGET_CHANNELS)
                outBuf.asShortBuffer().get(temp)
                outBuf.position(outBuf.limit())
                pushSonicOutFrames(temp, outFrames)
            }
        }

        private fun readStretchedFrames(dst: ShortArray, framesNeeded: Int): Int {
            val s = sonic
            if (s == null || !s.isActive) {
                // Bit-exact pass-through with seamless loop wraparound
                var filled = 0
                var guardLoops = 0
                while (filled < framesNeeded && guardLoops < 8) {
                    val (got, hitEof) = readRawBeatPass(srcScratch, framesNeeded - filled)
                    if (got > 0) {
                        System.arraycopy(srcScratch, 0, dst, filled * 2, got * 2)
                        filled += got
                    }
                    if (hitEof) {
                        rewindToLoopStart()
                        guardLoops++
                        if (got == 0 && guardLoops > 1) break
                    } else if (got == 0) {
                        break
                    }
                }
                return filled
            }

            // SonicAudioProcessor tempo-stretch loop, flushing cleanly on every loop wraparound
            var guard = 0
            while (sonicOutFrames < framesNeeded && guard < 32) {
                guard++
                val (got, hitEof) = readRawBeatPass(srcScratch, STREAM_CHUNK_FRAMES)
                if (got > 0) {
                    val inBuf = sonicInputByteBuf!!
                    inBuf.clear()
                    inBuf.asShortBuffer().put(srcScratch, 0, got * TARGET_CHANNELS)
                    inBuf.limit(got * TARGET_CHANNELS * 2)
                    s.queueInput(inBuf)
                    drainSonicProcessor()
                }
                if (hitEof) {
                    s.queueEndOfStream()
                    drainSonicProcessor()
                    s.flush(AudioProcessor.StreamMetadata.DEFAULT)
                    rewindToLoopStart()
                    if (got == 0 && guard > 2) break
                } else if (got == 0) {
                    break
                }
            }

            val avail = minOf(framesNeeded, sonicOutFrames)
            if (avail > 0) {
                val capFrames = sonicOutRing.size / 2
                for (i in 0 until avail) {
                    val slot = ((sonicOutHead + i) % capFrames) * 2
                    dst[i * 2] = sonicOutRing[slot]
                    dst[i * 2 + 1] = sonicOutRing[slot + 1]
                }
                sonicOutHead = (sonicOutHead + avail) % capFrames
                sonicOutFrames -= avail
            }
            return avail
        }

        override fun close() {
            try { sonic?.reset() } catch (_: Exception) {}
            try { reader?.close() } catch (_: Exception) {}
            reader = null
        }

        companion object {
            fun open(
                context: Context?,
                spec: MixTrackSpec.BeatTrack,
                clipTotalFrames: Long = Long.MAX_VALUE
            ): StreamingBeatTrackSource? {
                val pcm = spec.pcm48kStereo
                if (pcm != null && pcm.size >= 2) {
                    val durMs = spec.beatDurationMs.takeIf { it > 0L }
                        ?: ((pcm.size / TARGET_CHANNELS) * 1000L) / TARGET_SAMPLE_RATE
                    return StreamingBeatTrackSource(spec, durMs, reader = null, directPcm = pcm, clipTotalFrames = clipTotalFrames)
                }
                val uri = spec.uri ?: return null
                val reader = StreamingPcm48kReader.open(
                    context = context,
                    uri = uri,
                    clipStartMs = 0L,
                    clipEndMs = -1L,
                    loopToEnd = false
                ) ?: return null
                val durMs = spec.beatDurationMs.takeIf { it > 0L }
                    ?: context?.let { resolveAudioDurationMs(it, uri) }
                    ?: 0L
                return StreamingBeatTrackSource(spec, durMs, reader = reader, directPcm = null, clipTotalFrames = clipTotalFrames)
            }
        }
    }

    /**
     * Bounded-memory streaming [SonicAudioProcessor] adapter for pitch-preserved TTS speed-fit.
     * Preallocates fixed 48kHz scratch and ring buffers cleanly under the <15 MB ceiling.
     */
    @OptIn(UnstableApi::class)
    private class StreamingSonicSegmentAdapter(
        private val reader: StreamingPcm48kReader,
        rawSpeed: Float,
        rawPitch: Float = 1.0f
    ) : Closeable {
        private val speed = rawSpeed.coerceIn(0.85f, 1.35f)
        private val pitch = rawPitch.coerceIn(0.80f, 1.25f)
        private val sonic = SonicAudioProcessor().apply {
            setSpeed(speed)
            setPitch(pitch)
            configure(AudioProcessor.AudioFormat(TARGET_SAMPLE_RATE, TARGET_CHANNELS, C.ENCODING_PCM_16BIT))
            flush(AudioProcessor.StreamMetadata.DEFAULT)
        }
        private val srcScratch = ShortArray(STREAM_CHUNK_FRAMES * TARGET_CHANNELS)
        private val inByteBuf = ByteBuffer.allocateDirect(STREAM_CHUNK_FRAMES * TARGET_CHANNELS * 2).order(ByteOrder.nativeOrder())
        private var outRing = ShortArray(RING_CAPACITY_FRAMES * TARGET_CHANNELS)
        private var ringHead = 0
        private var ringFrames = 0
        private var eosSent = false

        val isExhausted: Boolean
            get() = reader.isExhausted && eosSent && ringFrames <= 0

        private fun pushOutFrames(buf: ShortArray, frames: Int) {
            if (frames <= 0) return
            val curCap = outRing.size / TARGET_CHANNELS
            if (ringFrames + frames > curCap) {
                val nextCap = maxOf(curCap * 2, ringFrames + frames)
                val next = ShortArray(nextCap * TARGET_CHANNELS)
                for (i in 0 until ringFrames) {
                    val slot = ((ringHead + i) % curCap) * 2
                    next[i * 2] = outRing[slot]
                    next[i * 2 + 1] = outRing[slot + 1]
                }
                outRing = next
                ringHead = 0
            }
            val cap = outRing.size / TARGET_CHANNELS
            for (i in 0 until frames) {
                val slot = ((ringHead + ringFrames + i) % cap) * 2
                outRing[slot] = buf[i * 2]
                outRing[slot + 1] = buf[i * 2 + 1]
            }
            ringFrames += frames
        }

        private fun drainSonic() {
            while (true) {
                val outBuf = sonic.getOutput()
                if (!outBuf.hasRemaining()) break
                val samples = outBuf.remaining() / 2
                val frames = samples / TARGET_CHANNELS
                if (frames <= 0) {
                    outBuf.position(outBuf.limit())
                    break
                }
                val tmp = ShortArray(frames * TARGET_CHANNELS)
                outBuf.asShortBuffer().get(tmp)
                outBuf.position(outBuf.limit())
                pushOutFrames(tmp, frames)
            }
        }

        fun readFrames(dst: ShortArray, framesNeeded: Int): Int {
            var guard = 0
            while (ringFrames < framesNeeded && !eosSent && guard < 24) {
                guard++
                val got = if (!reader.isExhausted) reader.readFrames(srcScratch, 0, STREAM_CHUNK_FRAMES) else 0
                if (got > 0) {
                    inByteBuf.clear()
                    inByteBuf.asShortBuffer().put(srcScratch, 0, got * TARGET_CHANNELS)
                    inByteBuf.limit(got * TARGET_CHANNELS * 2)
                    sonic.queueInput(inByteBuf)
                    drainSonic()
                }
                if (reader.isExhausted) {
                    sonic.queueEndOfStream()
                    drainSonic()
                    eosSent = true
                } else if (got == 0) {
                    break
                }
            }
            val avail = minOf(framesNeeded, ringFrames)
            if (avail > 0) {
                val cap = outRing.size / TARGET_CHANNELS
                for (i in 0 until avail) {
                    val slot = ((ringHead + i) % cap) * 2
                    dst[i * 2] = outRing[slot]
                    dst[i * 2 + 1] = outRing[slot + 1]
                }
                ringHead = (ringHead + avail) % cap
                ringFrames -= avail
            }
            return avail
        }

        override fun close() {
            try {
                sonic.reset()
            } catch (_: Exception) {
            }
        }
    }

    /**
     * Stateful zero-allocation stereo biquad IIR filter (RBJ cookbook coefficients @ 48 kHz)
     * for Vocal-Pocket EQ (90 Hz HPF on Rhyme vocals + -3 dB @ 2 kHz peaking cut on BeatTrack).
     */
    private class StereoBiquadFilter(
        private val b0: Float,
        private val b1: Float,
        private val b2: Float,
        private val a1: Float,
        private val a2: Float
    ) {
        private var x1L = 0f
        private var x2L = 0f
        private var y1L = 0f
        private var y2L = 0f

        private var x1R = 0f
        private var x2R = 0f
        private var y1R = 0f
        private var y2R = 0f

        fun processStereoShortsInPlace(stereoBuf: ShortArray, frames: Int) {
            for (f in 0 until frames) {
                val idx = f * 2
                val xL = stereoBuf[idx].toFloat()
                val rawYL = b0 * xL + b1 * x1L + b2 * x2L - a1 * y1L - a2 * y2L
                val yL = if (rawYL.isFinite()) rawYL else 0f
                x2L = x1L; x1L = xL
                y2L = y1L; y1L = yL

                val xR = stereoBuf[idx + 1].toFloat()
                val rawYR = b0 * xR + b1 * x1R + b2 * x2R - a1 * y1R - a2 * y2R
                val yR = if (rawYR.isFinite()) rawYR else 0f
                x2R = x1R; x1R = xR
                y2R = y1R; y1R = yR

                stereoBuf[idx] = yL.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                stereoBuf[idx + 1] = yR.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
        }

        companion object {
            fun createHighPass(freqHz: Float, q: Float, sampleRate: Int = TARGET_SAMPLE_RATE): StereoBiquadFilter {
                val w0 = (2.0 * PI * freqHz) / sampleRate.toDouble()
                val cosW0 = cos(w0)
                val alpha = sin(w0) / (2.0 * q.toDouble())
                val a0 = 1.0 + alpha
                val b0 = ((1.0 + cosW0) * 0.5) / a0
                val b1 = (-(1.0 + cosW0)) / a0
                val b2 = b0
                val a1 = (-2.0 * cosW0) / a0
                val a2 = (1.0 - alpha) / a0
                return StereoBiquadFilter(b0.toFloat(), b1.toFloat(), b2.toFloat(), a1.toFloat(), a2.toFloat())
            }

            fun createLowPass(freqHz: Float, q: Float, sampleRate: Int = TARGET_SAMPLE_RATE): StereoBiquadFilter {
                val w0 = (2.0 * PI * freqHz) / sampleRate.toDouble()
                val cosW0 = cos(w0)
                val alpha = sin(w0) / (2.0 * q.toDouble())
                val a0 = 1.0 + alpha
                val b0 = ((1.0 - cosW0) * 0.5) / a0
                val b1 = (1.0 - cosW0) / a0
                val b2 = b0
                val a1 = (-2.0 * cosW0) / a0
                val a2 = (1.0 - alpha) / a0
                return StereoBiquadFilter(b0.toFloat(), b1.toFloat(), b2.toFloat(), a1.toFloat(), a2.toFloat())
            }

            fun createPeakingEq(freqHz: Float, q: Float, gainDb: Float, sampleRate: Int = TARGET_SAMPLE_RATE): StereoBiquadFilter {
                val amp = 10.0.pow(gainDb / 40.0)
                val w0 = (2.0 * PI * freqHz) / sampleRate.toDouble()
                val cosW0 = cos(w0)
                val alpha = sin(w0) / (2.0 * q.toDouble())
                val a0 = 1.0 + alpha / amp
                val b0 = (1.0 + alpha * amp) / a0
                val b1 = (-2.0 * cosW0) / a0
                val b2 = (1.0 - alpha * amp) / a0
                val a1 = (-2.0 * cosW0) / a0
                val a2 = (1.0 - alpha / amp) / a0
                return StereoBiquadFilter(b0.toFloat(), b1.toFloat(), b2.toFloat(), a1.toFloat(), a2.toFloat())
            }
        }
    }

    /**
     * FlipTop live battle vocal rescue chain (zero per-frame allocations @ 48 kHz):
     * 85 Hz HPF + -2.5 dB @ 280 Hz mud cut + +3.0 dB @ 3.2 kHz presence + 3:1 leveler @ -18 dBFS (8ms/120ms).
     */
    internal class RhymeVocalRescueDsp(sampleRate: Int = TARGET_SAMPLE_RATE) {
        private val hpf85 = StereoBiquadFilter.createHighPass(85f, 0.707f, sampleRate)
        private val mud280 = StereoBiquadFilter.createPeakingEq(280f, 1.2f, -2.5f, sampleRate)
        private val pres3k2 = StereoBiquadFilter.createPeakingEq(3_200f, 1.0f, +3.0f, sampleRate)
        private val atkCoeff = exp(-1.0 / (sampleRate * 0.008)).toFloat()
        private val relCoeff = exp(-1.0 / (sampleRate * 0.120)).toFloat()
        private val thresholdNorm = 10.0.pow(-18.0 / 20.0).toFloat() // 0.12589f
        private var env = 0f

        fun processStereoShortsInPlace(stereoBuf: ShortArray, frames: Int) {
            if (frames <= 0) return
            hpf85.processStereoShortsInPlace(stereoBuf, frames)
            mud280.processStereoShortsInPlace(stereoBuf, frames)
            pres3k2.processStereoShortsInPlace(stereoBuf, frames)
            for (f in 0 until frames) {
                val idx = f * 2
                val l = stereoBuf[idx] / 32_768f
                val r = stereoBuf[idx + 1] / 32_768f
                val peak = maxOf(abs(l), abs(r))
                env = if (peak > env) {
                    atkCoeff * env + (1f - atkCoeff) * peak
                } else {
                    relCoeff * env + (1f - relCoeff) * peak
                }
                val compGain = if (env > thresholdNorm) {
                    val overDb = 20.0 * kotlin.math.log10((env / thresholdNorm).toDouble())
                    val reducedDb = overDb * (1.0 - (1.0 / 3.0))
                    10.0.pow(-reducedDb / 20.0).toFloat()
                } else 1.0f
                val makeup = 1.18f
                val g = compGain * makeup
                stereoBuf[idx] = (tanh((l * g * 1.02).toDouble()) * 31_000.0)
                    .roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                stereoBuf[idx + 1] = (tanh((r * g * 1.02).toDouble()) * 31_000.0)
                    .roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
        }
    }

    /**
     * Streaming two-pass loudness & peak normalizer for RIFF WAV master bus.
     * Targets [targetLufs] (default -14.0 LUFS) with soft-knee limiting under [peakCeilingNorm] (-1.0 dBFS).
     */
    internal fun normalizeWavMasterBus(
        wavFile: File,
        targetLufs: Double = -14.0,
        peakCeilingNorm: Float = 0.89125f
    ): Boolean {
        val info = parseWavInfo(wavFile) ?: return false
        if (info.dataSizeBytes < 64L || info.channels <= 0) return false
        val bytesBuf = ByteArray(STREAM_CHUNK_FRAMES * info.channels * 2)
        var sumSq = 0.0
        var totalSamples = 0L
        var peakNorm = 0f

        RandomAccessFile(wavFile, "r").use { raf ->
            raf.seek(info.dataOffset)
            var rem = info.dataSizeBytes
            while (rem > 0L) {
                val toRead = minOf(bytesBuf.size.toLong(), rem).toInt()
                val read = raf.read(bytesBuf, 0, toRead)
                if (read <= 0) break
                val samples = read / 2
                val sb = ByteBuffer.wrap(bytesBuf, 0, samples * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                for (i in 0 until samples) {
                    val v = abs(sb.get(i) / 32_768f)
                    if (v > peakNorm) peakNorm = v
                    sumSq += v * v.toDouble()
                }
                totalSamples += samples
                rem -= read.toLong()
            }
        }
        if (totalSamples <= 0L || peakNorm <= 0.0005f) return false
        val meanSq = sumSq / totalSamples.toDouble()
        if (meanSq <= 1e-8) return false
        val estLufs = -0.691 + 10.0 * kotlin.math.log10(meanSq)
        val desiredGain = 10.0.pow((targetLufs - estLufs) / 20.0).toFloat().coerceIn(0.35f, 3.2f)
        if (abs(desiredGain - 1.0f) < 0.03f && peakNorm <= peakCeilingNorm) return true

        val ceilingShorts = (peakCeilingNorm * 32_767f).coerceIn(1000f, 32_500f)
        val kneeStart = ceilingShorts * 0.88f

        RandomAccessFile(wavFile, "rw").use { raf ->
            var offset = info.dataOffset
            var rem = info.dataSizeBytes
            while (rem > 0L) {
                val toRead = minOf(bytesBuf.size.toLong(), rem).toInt()
                raf.seek(offset)
                val read = raf.read(bytesBuf, 0, toRead)
                if (read <= 0) break
                val samples = read / 2
                val bb = ByteBuffer.wrap(bytesBuf, 0, samples * 2).order(ByteOrder.LITTLE_ENDIAN)
                val sb = bb.asShortBuffer()
                for (i in 0 until samples) {
                    val raw = sb.get(i) * desiredGain
                    val absR = abs(raw)
                    val shaped = if (absR <= kneeStart) {
                        raw
                    } else {
                        val excess = (absR - kneeStart) / (ceilingShorts - kneeStart).coerceAtLeast(1f)
                        val lim = kneeStart + (ceilingShorts - kneeStart) * tanh(excess.toDouble()).toFloat()
                        if (raw >= 0f) lim else -lim
                    }
                    sb.put(i, shaped.roundToInt().coerceIn(-ceilingShorts.toInt(), ceilingShorts.toInt()).toShort())
                }
                raf.seek(offset)
                raf.write(bytesBuf, 0, samples * 2)
                offset += read.toLong()
                rem -= read.toLong()
            }
        }
        return true
    }
}
