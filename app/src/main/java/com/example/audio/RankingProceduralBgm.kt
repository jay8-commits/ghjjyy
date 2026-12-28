package com.example.audio

import android.content.Context
import com.example.tts.TtsSilenceTrimmer
import java.io.BufferedOutputStream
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
import kotlin.math.tanh

/**
 * Bounded-memory (zero per-chunk allocation) V3.5 Ranking Audio Overdrive utilities:
 * 1) Deterministic procedural chill-trap / quirky Ranking BGM bed (streaming chunk generator + WAV cache)
 * 2) Subtle pre-synthesized micro-foley cues (roam whoosh, punchline pop, freeze vinyl-stop)
 * 3) Studio Vocal Chain DSP (90 Hz HPF + +2.5 dB @ 3 kHz presence EQ + soft tanh limiter)
 */
object RankingProceduralBgm {

    const val SAMPLE_RATE = 48_000
    const val CHANNELS = 2
    const val STREAM_CHUNK_FRAMES = 8_192

    // Minor pentatonic bass & pluck frequencies (Hz) across 4 tonal keys
    private val ROOT_NOTES_HZ = floatArrayOf(55.0f, 61.74f, 65.41f, 73.42f) // A1, B1, C2, D2
    private val CHORD_SEMITONES = intArrayOf(0, 8, 10, 7) // i - VI - VII - v

    fun resolveBpmForSeed(seed: Int): Float {
        val bpms = floatArrayOf(108f, 112f, 116f, 120f)
        return bpms[abs(seed) % bpms.size]
    }

    /**
     * Pure deterministic 48kHz stereo chunk generator with ZERO heap allocations inside the loop.
     * Supports arbitrary continuous [startFrame] offsets across 8,192-frame streaming passes.
     */
    fun generateChunkStereoPcm16(
        startFrame: Long,
        frames: Int,
        outStereoBuf: ShortArray,
        seed: Int,
        bpm: Float = resolveBpmForSeed(seed)
    ) {
        if (frames <= 0 || outStereoBuf.size < frames * CHANNELS) return
        val safeBpm = bpm.coerceIn(90f, 140f).toDouble()
        val framesPerBeat = (SAMPLE_RATE.toDouble() * 60.0) / safeBpm
        val framesPerStep = framesPerBeat * 0.25 // 16th-note grid
        val totalLoopFrames = (framesPerBeat * 16.0).roundToInt().coerceAtLeast(SAMPLE_RATE * 4) // 4 bars

        val rootHz = ROOT_NOTES_HZ[abs(seed) % ROOT_NOTES_HZ.size].toDouble()
        val patternVariant = abs(seed ushr 4) % 3

        for (i in 0 until frames) {
            val absFrame = startFrame + i
            val loopFrame = ((absFrame % totalLoopFrames) + totalLoopFrames) % totalLoopFrames
            val stepFloat = loopFrame.toDouble() / framesPerStep
            val stepIdx = stepFloat.toInt() % 64 // 4 bars * 16 steps
            val barIdx = stepIdx / 16
            val stepInBar = stepIdx % 16
            val stepElapsedSec = ((stepFloat - stepFloat.toInt()) * framesPerStep) / SAMPLE_RATE.toDouble()

            // Bar-level harmonic transpose
            val chordSemi = CHORD_SEMITONES[barIdx % CHORD_SEMITONES.size]
            val chordRatio = 2.0.pow(chordSemi / 12.0)

            var mono = 0.0
            var side = 0.0

            // 1. Warm Punchy Kick (steps 0, 6, 10, plus variant syncopation on 14)
            val hasKick = when (patternVariant) {
                0 -> stepInBar == 0 || stepInBar == 6 || stepInBar == 10
                1 -> stepInBar == 0 || stepInBar == 3 || stepInBar == 10 || (barIdx % 2 == 1 && stepInBar == 14)
                else -> stepInBar == 0 || stepInBar == 6 || stepInBar == 8 || stepInBar == 14
            }
            if (hasKick && stepElapsedSec < 0.25) {
                val kickPhase = 2.0 * PI * (46.0 * stepElapsedSec + (105.0 / 34.0) * (1.0 - exp(-34.0 * stepElapsedSec)))
                val kickEnv = exp(-12.5 * stepElapsedSec) * (1.0 - exp(-420.0 * stepElapsedSec))
                mono += sin(kickPhase) * kickEnv * 0.48
            }

            // 2. Soft Snappy Rim / Clap on beats 2 & 4 (steps 4 & 12)
            if ((stepInBar == 4 || stepInBar == 12) && stepElapsedSec < 0.14) {
                val rimEnv = exp(-26.0 * stepElapsedSec)
                val body = sin(2.0 * PI * 365.0 * stepElapsedSec) * 0.55 +
                    sin(2.0 * PI * 740.0 * stepElapsedSec) * 0.25
                val h = hashNoise(absFrame * 31L + 7L)
                val snap = (body + h * 0.42) * rimEnv * 0.26
                mono += snap
                side += h * rimEnv * 0.06
            }

            // 3. Crisp Chill-Trap Hi-Hat on odd/even 16ths
            val hasHat = (stepInBar % 2 == 0) || (patternVariant != 0 && stepInBar == 15)
            if (hasHat && stepElapsedSec < 0.055) {
                val hatEnv = exp(-68.0 * stepElapsedSec)
                val n0 = hashNoise(absFrame)
                val n1 = hashNoise(absFrame - 1L)
                val hpNoise = (n0 - n1) * 0.5 // 1-pole differentiator for bright hat shimmer
                val hatSample = hpNoise * hatEnv * (if (stepInBar % 4 == 2) 0.16 else 0.09)
                mono += hatSample
                side += hatSample * (if (stepInBar % 2 == 0) 0.35 else -0.35)
            }

            // 4. Warm 808 Sub Bass following bar chord root
            val subStartStep = if (stepInBar < 6) 0 else if (stepInBar < 10) 6 else 10
            val subElapsedFrames = loopFrame - (barIdx * 16 + subStartStep) * framesPerStep
            val subSec = (subElapsedFrames / SAMPLE_RATE.toDouble()).coerceAtLeast(0.0)
            if (subSec < 0.72) {
                val bassHz = rootHz * chordRatio
                val subEnv = exp(-2.6 * subSec) * (1.0 - exp(-90.0 * subSec))
                val subWave = sin(2.0 * PI * bassHz * subSec) + 0.20 * sin(4.0 * PI * bassHz * subSec)
                mono += subWave * subEnv * 0.36
            }

            // 5. Continuous Warm Lo-Fi / Trap Pad Chord Bed (keeps bed present between transients)
            val loopSec = loopFrame.toDouble() / SAMPLE_RATE.toDouble()
            val padRootHz = rootHz * 4.0 * chordRatio
            val padSwell = 0.78 + 0.22 * sin(2.0 * PI * 0.5 * loopSec)
            val padTriad = sin(2.0 * PI * padRootHz * loopSec) * 0.58 +
                sin(2.0 * PI * (padRootHz * 1.1892) * loopSec) * 0.32 +
                sin(2.0 * PI * (padRootHz * 1.4983) * loopSec) * 0.30
            mono += padTriad * padSwell * 0.18
            side += sin(2.0 * PI * (padRootHz * 1.4983) * loopSec) * 0.05

            // 6. Playful Warm Pluck Chord Stab (steps 2, 7, 11, 14)
            val hasPluck = stepInBar == 2 || stepInBar == 7 || stepInBar == 11 || stepInBar == 14
            if (hasPluck && stepElapsedSec < 0.34) {
                val pluckInterval = when (stepInBar) {
                    2 -> 12
                    7 -> 15 // minor 3rd + oct
                    11 -> 19 // 5th + oct
                    else -> 14
                }
                val pluckHz = rootHz * 4.0 * chordRatio * 2.0.pow(pluckInterval / 12.0)
                val pEnv = exp(-8.5 * stepElapsedSec) * (1.0 - exp(-320.0 * stepElapsedSec))
                val pWave = sin(2.0 * PI * pluckHz * stepElapsedSec) * 0.65 +
                    sin(2.0 * PI * pluckHz * 2.0 * stepElapsedSec) * 0.22 * exp(-18.0 * stepElapsedSec)
                mono += pWave * pEnv * 0.24
                side += pWave * pEnv * (if (stepInBar % 2 == 0) 0.11 else -0.11)
            }

            val left = tanh((mono + side) * 1.62) * 30_000.0
            val right = tanh((mono - side) * 1.62) * 30_000.0
            val outIdx = i * 2
            outStereoBuf[outIdx] = left.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            outStereoBuf[outIdx + 1] = right.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    /**
     * Writes (or returns cached) 4-bar looping WAV in `context.cacheDir/ranking_bgm/`
     * via fixed 8,192-frame streaming chunks for ExoPlayer preview playback.
     */
    fun writePreviewWavIfNeeded(context: Context, seed: Int): File {
        val dir = File(context.cacheDir, "ranking_bgm").apply { if (!exists()) mkdirs() }
        val bpm = resolveBpmForSeed(seed)
        val framesPerBeat = (SAMPLE_RATE.toDouble() * 60.0) / bpm.toDouble()
        val totalFrames = (framesPerBeat * 16.0).roundToInt().coerceAtLeast(SAMPLE_RATE * 4)
        val file = File(dir, "ranking_bgm_v35_${seed}_${bpm.toInt()}.wav")
        if (file.exists() && file.length() > 44L + totalFrames * CHANNELS * 2L * 0.9) {
            return file
        }

        val chunkBuf = ShortArray(STREAM_CHUNK_FRAMES * CHANNELS)
        val writeBytes = ByteArray(STREAM_CHUNK_FRAMES * CHANNELS * 2)
        val placeholderHeader = TtsSilenceTrimmer.encodeWavBytes(ShortArray(0), SAMPLE_RATE, CHANNELS)

        BufferedOutputStream(FileOutputStream(file), 64 * 1024).use { bos ->
            bos.write(placeholderHeader)
            var cursor = 0
            while (cursor < totalFrames) {
                val count = minOf(STREAM_CHUNK_FRAMES, totalFrames - cursor)
                generateChunkStereoPcm16(
                    startFrame = cursor.toLong(),
                    frames = count,
                    outStereoBuf = chunkBuf,
                    seed = seed,
                    bpm = bpm
                )
                val samples = count * CHANNELS
                for (i in 0 until samples) {
                    val s = chunkBuf[i].toInt()
                    writeBytes[i * 2] = (s and 0xFF).toByte()
                    writeBytes[i * 2 + 1] = ((s ushr 8) and 0xFF).toByte()
                }
                bos.write(writeBytes, 0, samples * 2)
                cursor += count
            }
            bos.flush()
        }

        val dataBytes = totalFrames.toLong() * CHANNELS * 2L
        val riffSize = 36 + dataBytes.toInt()
        val leBuf = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
        RandomAccessFile(file, "rw").use { raf ->
            leBuf.clear()
            leBuf.putInt(riffSize)
            raf.seek(4L)
            raf.write(leBuf.array())
            leBuf.clear()
            leBuf.putInt(dataBytes.toInt())
            raf.seek(40L)
            raf.write(leBuf.array())
        }
        return file
    }

    /** Cached 48kHz stereo micro-foley WAV in cacheDir/ranking_bgm for 60fps live preview playback. */
    fun writeMicroFoleyWavIfNeeded(context: Context, cueKey: String): File {
        val dir = File(context.cacheDir, "ranking_bgm").apply { if (!exists()) mkdirs() }
        val file = File(dir, "foley_${cueKey.lowercase()}.wav")
        if (file.exists() && file.length() > 64L) return file
        val pcm = when (cueKey) {
            "ROAM_WHOOSH" -> synthesizeRoamWhoosh48kStereo()
            "PUNCH_POP" -> synthesizePunchlinePop48kStereo()
            else -> synthesizeFreezeStop48kStereo()
        }
        TtsSilenceTrimmer.writeWavFile(file, pcm, sampleRate = SAMPLE_RATE, channels = CHANNELS)
        return file
    }

    /** Subtle 165ms air whoosh micro-foley for Mascot roaming hops (~48kHz stereo). */
    fun synthesizeRoamWhoosh48kStereo(): ShortArray {
        val frames = (SAMPLE_RATE * 0.165).roundToInt()
        val out = ShortArray(frames * CHANNELS)
        var lp = 0.0
        for (i in 0 until frames) {
            val t = i.toDouble() / frames.toDouble()
            val env = sin(PI * t).pow(1.4)
            val white = hashNoise(i.toLong() + 101L)
            val alpha = 0.06 + 0.30 * sin(PI * t)
            lp += alpha * (white - lp)
            val sample = (lp * env * 18_500.0).roundToInt().coerceIn(-32767, 32767).toShort()
            out[i * 2] = sample
            out[i * 2 + 1] = (sample * 0.96).roundToInt().toShort()
        }
        return out
    }

    /** Crisp 90ms pop micro-foley for Punchline pop & Kinetic Comic Stamps (~48kHz stereo). */
    fun synthesizePunchlinePop48kStereo(): ShortArray {
        val frames = (SAMPLE_RATE * 0.09).roundToInt()
        val out = ShortArray(frames * CHANNELS)
        var phase = 0.0
        for (i in 0 until frames) {
            val tSec = i.toDouble() / SAMPLE_RATE.toDouble()
            val freq = 340.0 + 460.0 * exp(-55.0 * tSec)
            phase += 2.0 * PI * freq / SAMPLE_RATE.toDouble()
            val env = exp(-36.0 * tSec) * (1.0 - exp(-600.0 * tSec))
            val sample = (sin(phase) * env * 23_000.0).roundToInt().coerceIn(-32767, 32767).toShort()
            out[i * 2] = sample
            out[i * 2 + 1] = sample
        }
        return out
    }

    /** Dramatic 360ms Freeze-Frame record/vinyl-stop micro-foley (~48kHz stereo). */
    fun synthesizeFreezeStop48kStereo(): ShortArray {
        val frames = (SAMPLE_RATE * 0.36).roundToInt()
        val out = ShortArray(frames * CHANNELS)
        var phase = 0.0
        for (i in 0 until frames) {
            val t = i.toDouble() / frames.toDouble()
            val tSec = i.toDouble() / SAMPLE_RATE.toDouble()
            val downPitch = 280.0 * (1.0 - 0.85 * t) + 32.0
            phase += 2.0 * PI * downPitch / SAMPLE_RATE.toDouble()
            val env = (1.0 - t).pow(0.75) * (1.0 - exp(-220.0 * tSec))
            val sub = sin(phase) * 0.72 + sin(phase * 2.0) * 0.22
            val grit = hashNoise(i.toLong() * 17L) * 0.14 * (1.0 - t)
            val s = ((sub + grit) * env * 25_000.0).roundToInt().coerceIn(-32767, 32767).toShort()
            out[i * 2] = s
            out[i * 2 + 1] = s
        }
        return out
    }

    private fun hashNoise(n: Long): Double {
        var x = n * 747796405L + 2891336453L
        x = ((x ushr ((x ushr 59).toInt() + 5)) xor x) * 277803737L
        x = (x ushr 22) xor x
        val norm = ((x and 0xFFFFL).toDouble() / 32767.5) - 1.0
        return norm.coerceIn(-1.0, 1.0)
    }

    /**
     * Stateful zero-allocation studio vocal chain for ElevenLabs Ranking TTS tracks:
     * 1) 90 Hz High-Pass Filter (cuts low-end rumble)
     * 2) +2.5 dB @ 3,000 Hz Presence Peaking EQ (crisp speech clarity over BGM & SFX)
     * 3) Gentle tanh vocal saturator / ceiling limiter
     */
    class RankingVocalChainDsp(sampleRate: Int = SAMPLE_RATE) {
        private val hpfB0: Float
        private val hpfB1: Float
        private val hpfB2: Float
        private val hpfA1: Float
        private val hpfA2: Float

        private val eqB0: Float
        private val eqB1: Float
        private val eqB2: Float
        private val eqA1: Float
        private val eqA2: Float

        private var hx1L = 0f; private var hx2L = 0f; private var hy1L = 0f; private var hy2L = 0f
        private var hx1R = 0f; private var hx2R = 0f; private var hy1R = 0f; private var hy2R = 0f
        private var ex1L = 0f; private var ex2L = 0f; private var ey1L = 0f; private var ey2L = 0f
        private var ex1R = 0f; private var ex2R = 0f; private var ey1R = 0f; private var ey2R = 0f

        init {
            // 90 Hz Butterworth HPF
            val w0H = (2.0 * PI * 90.0) / sampleRate.toDouble()
            val cosH = cos(w0H)
            val alphaH = sin(w0H) / (2.0 * 0.707)
            val ha0 = 1.0 + alphaH
            hpfB0 = (((1.0 + cosH) * 0.5) / ha0).toFloat()
            hpfB1 = ((-(1.0 + cosH)) / ha0).toFloat()
            hpfB2 = hpfB0
            hpfA1 = ((-2.0 * cosH) / ha0).toFloat()
            hpfA2 = ((1.0 - alphaH) / ha0).toFloat()

            // +2.5 dB @ 3,000 Hz Peaking EQ
            val amp = 10.0.pow(2.5 / 40.0)
            val w0E = (2.0 * PI * 3000.0) / sampleRate.toDouble()
            val cosE = cos(w0E)
            val alphaE = sin(w0E) / (2.0 * 1.1)
            val ea0 = 1.0 + alphaE / amp
            eqB0 = ((1.0 + alphaE * amp) / ea0).toFloat()
            eqB1 = ((-2.0 * cosE) / ea0).toFloat()
            eqB2 = ((1.0 - alphaE * amp) / ea0).toFloat()
            eqA1 = ((-2.0 * cosE) / ea0).toFloat()
            eqA2 = ((1.0 - alphaE / amp) / ea0).toFloat()
        }

        fun processStereoShortsInPlace(stereoBuf: ShortArray, frames: Int) {
            val safeFrames = minOf(frames, stereoBuf.size / 2)
            for (f in 0 until safeFrames) {
                val idx = f * 2

                // Left channel
                val xL = stereoBuf[idx].toFloat()
                val hL = sanitize(hpfB0 * xL + hpfB1 * hx1L + hpfB2 * hx2L - hpfA1 * hy1L - hpfA2 * hy2L)
                hx2L = hx1L; hx1L = xL; hy2L = hy1L; hy1L = hL

                val eL = sanitize(eqB0 * hL + eqB1 * ex1L + eqB2 * ex2L - eqA1 * ey1L - eqA2 * ey2L)
                ex2L = ex1L; ex1L = hL; ey2L = ey1L; ey1L = eL

                // Right channel
                val xR = stereoBuf[idx + 1].toFloat()
                val hR = sanitize(hpfB0 * xR + hpfB1 * hx1R + hpfB2 * hx2R - hpfA1 * hy1R - hpfA2 * hy2R)
                hx2R = hx1R; hx1R = xR; hy2R = hy1R; hy1R = hR

                val eR = sanitize(eqB0 * hR + eqB1 * ex1R + eqB2 * ex2R - eqA1 * ey1R - eqA2 * ey2R)
                ex2R = ex1R; ex1R = hR; ey2R = ey1R; ey1R = eR

                // Soft tanh vocal ceiling
                val outL = (tanh((eL / 30_000f).toDouble()) * 30_000.0).roundToInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                val outR = (tanh((eR / 30_000f).toDouble()) * 30_000.0).roundToInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                stereoBuf[idx] = outL.toShort()
                stereoBuf[idx + 1] = outR.toShort()
            }
        }

        private fun sanitize(v: Float): Float = if (v.isFinite()) v else 0f
    }
}
