package com.example.audio

import android.content.Context
import android.net.Uri
import com.example.media.MediaVaultItem
import com.example.media.MediaVaultRepository
import com.example.media.VaultMediaType
import com.example.model.BeatPunch
import com.example.model.BeatSynthConfig
import com.example.model.InstrumentVoice
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Pure-Kotlin Heavyweight Studio Beat Maker & Hybrid One-Shot Synthesizer (V3.9 Studio Engine).
 *
 * Streams 48 kHz 16-bit stereo PCM WAV directly to disk in 8,192-frame chunks (< 1 MB heap)
 * with SHA-256 disk caching in `cacheDir/synth_beats/`. Supports 12 presets, swung 16-step patterns,
 * 5th cowbell lane, 1-based `bar_fills`, 12 `InstrumentVoice` timbres, parallel drum compression
 * (6ms/80ms, 4:1, 40% wet), harmonic bass exciter (110–300 Hz), `BeatPunch` tape saturation,
 * deterministic humanization (±10% vel, ±5–8ms hats), 8-bar turnaround, re-entry riser/crash FX,
 * and streaming loudness normalization (-10.0 LUFS / -0.8 dBFS ceiling).
 */
object ProceduralBeatSynthesizer {

    const val SAMPLE_RATE = 48_000
    const val CHANNELS = 2
    const val STREAM_CHUNK_FRAMES = 8_192
    private const val MAX_CUSTOM_SAMPLE_FRAMES = 120_000 // 2.5s @ 48kHz max per one-shot
    private const val TWO_PI = 2.0 * PI
    private const val SYNTH_PEAK_CEILING = 29_884f // -0.8 dBFS
    private const val TARGET_SYNTH_LUFS = -10.0

    data class SynthBeatResult(
        val file: File,
        val durationMs: Long,
        val bpm: Float,
        val fromCache: Boolean
    )

    fun computeConfigHash(
        config: BeatSynthConfig,
        sampleSignatures: String = ""
    ): String {
        val normalized = buildString {
            append("v5|")
            append(config.preset.trim().lowercase()).append('|')
            append((config.effectiveBpm * 100f).roundToInt()).append('|')
            append((config.swing.coerceIn(0.50f, 0.65f) * 1000f).roundToInt()).append('|')
            append(config.bars.coerceIn(1, 8)).append('|')
            append((config.vinylCrackle.coerceIn(0f, 0.4f) * 1000f).roundToInt()).append('|')
            append((config.lofiGrit.coerceIn(0f, 0.5f) * 1000f).roundToInt()).append('|')
            append((config.sidechainDuck.coerceIn(0f, 0.85f) * 1000f).roundToInt()).append('|')
            append((config.snareReverb.coerceIn(0f, 0.5f) * 1000f).roundToInt()).append('|')
            append((config.bassGlideMs.coerceIn(0f, 250f) * 10f).roundToInt()).append('|')
            append(config.beatPunch.jsonValue).append('|')
            append(config.resolvedInstrumentVoice.jsonValue).append('|')
            append(config.resolvedCowbell).append('|')
            append(config.reentryFx).append('|')
            append(config.resolvedKick).append('|')
            append(config.resolvedSnare).append('|')
            append(config.resolvedHat).append('|')
            append(config.resolvedOpenHat).append('|')
            config.barFills.sortedBy { it.bar }.forEach { fill ->
                append(fill.bar).append(':').append(fill.kick).append('/')
                    .append(fill.snare).append('/').append(fill.hat).append('/')
                    .append(fill.openHat).append(';')
            }
            append('|')
            append(config.resolvedBassNotes.joinToString(",")).append('|')
            append(config.resolvedChords.joinToString(",")).append('|')
            append(config.kickSample).append('|')
            append(config.snareSample).append('|')
            append(config.hatSample).append('|')
            append(config.openHatSample).append('|')
            append(sampleSignatures)
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(normalized.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(32)
    }

    fun synthesizeOrGetCached(
        context: Context,
        config: BeatSynthConfig,
        vaultItems: List<MediaVaultItem> = emptyList()
    ): SynthBeatResult {
        val bpm = config.effectiveBpm
        val resolvedSamples = HashMap<String, MediaVaultItem>()
        val sigBuilder = StringBuilder()

        fun inspectSampleSlot(slotKey: String, filename: String) {
            val trimmed = filename.trim()
            if (trimmed.isEmpty()) return
            val item = MediaVaultRepository.findByFilename(vaultItems, trimmed, VaultMediaType.AUDIO)
            if (item != null) {
                resolvedSamples[slotKey] = item
                sigBuilder.append(slotKey).append('=').append(item.uri)
                    .append('#').append(item.durationMs).append(';')
            } else {
                sigBuilder.append(slotKey).append("=dsp;")
            }
        }

        inspectSampleSlot("kick", config.kickSample)
        inspectSampleSlot("snare", config.snareSample)
        inspectSampleSlot("hat", config.hatSample)
        inspectSampleSlot("open_hat", config.openHatSample)

        val hash = computeConfigHash(config, sigBuilder.toString())
        val cacheDir = File(context.cacheDir, "synth_beats").apply { if (!exists()) mkdirs() }
        val targetFile = File(cacheDir, "$hash.wav")

        if (targetFile.exists() && targetFile.length() > 44L) {
            val dataBytes = targetFile.length() - 44L
            val durMs = ((dataBytes * 1000L) / (SAMPLE_RATE * CHANNELS * 2L)).coerceAtLeast(100L)
            return SynthBeatResult(
                file = targetFile,
                durationMs = durMs,
                bpm = bpm,
                fromCache = true
            )
        }

        val customPcm = HashMap<String, ShortArray>()
        for ((slotKey, item) in resolvedSamples) {
            val decoded = OfflineAudioPreMixer.decodeUriSegmentTo48kStereo(
                context = context,
                uri = Uri.parse(item.uri),
                clipStartMs = 0L,
                clipEndMs = 2_500L,
                maxDurationMs = 2_500L
            )
            if (decoded != null && decoded.size >= 4) {
                customPcm[slotKey] = decoded
            }
        }

        val tmpFile = File(cacheDir, "$hash.tmp_${System.nanoTime()}.wav")
        val durationMs = synthesizeToWavFile(
            outputFile = tmpFile,
            config = config,
            customSamples = customPcm,
            seed = hash.take(12).toLongOrNull(16) ?: 0x5EEDBEEFL
        )
        if (targetFile.exists()) targetFile.delete()
        if (!tmpFile.renameTo(targetFile)) {
            tmpFile.copyTo(targetFile, overwrite = true)
            tmpFile.delete()
        }
        return SynthBeatResult(
            file = targetFile,
            durationMs = durationMs,
            bpm = bpm,
            fromCache = false
        )
    }

    /**
     * Generates/retrieves a 4-second solo audition WAV clip for `"Audition Beat (Solo 4s)"` button.
     */
    fun synthesizeAuditionClip(
        context: Context,
        config: BeatSynthConfig,
        vaultItems: List<MediaVaultItem> = emptyList(),
        durationSec: Float = 4.0f
    ): File {
        val full = synthesizeOrGetCached(context, config, vaultItems)
        val cacheDir = File(context.cacheDir, "synth_beats").apply { if (!exists()) mkdirs() }
        val targetDurFrames = (durationSec.coerceIn(1f, 8f) * SAMPLE_RATE).roundToInt()
        val auditionFile = File(cacheDir, "audition_${full.file.nameWithoutExtension}_${targetDurFrames}.wav")
        if (auditionFile.exists() && auditionFile.length() > 44L) return auditionFile

        val fullDataBytes = (full.file.length() - 44L).coerceAtLeast(0L)
        val fullFrames = (fullDataBytes / (CHANNELS * 2L)).toInt().coerceAtLeast(1)
        val outFrames = minOf(targetDurFrames, fullFrames)
        val fadeFrames = minOf(1200, outFrames / 8).coerceAtLeast(1)

        RandomAccessFile(full.file, "r").use { raf ->
            raf.seek(44L)
            val dataBytes = outFrames.toLong() * CHANNELS * 2L
            BufferedOutputStream(FileOutputStream(auditionFile), 32 * 1024).use { bos ->
                bos.write(buildWavHeaderBytes(dataBytes))
                val buf = ByteArray(STREAM_CHUNK_FRAMES * CHANNELS * 2)
                var remaining = outFrames
                var cursor = 0
                while (remaining > 0) {
                    val toFrames = minOf(STREAM_CHUNK_FRAMES, remaining)
                    val read = raf.read(buf, 0, toFrames * CHANNELS * 2)
                    if (read <= 0) break
                    val gotFrames = read / (CHANNELS * 2)
                    val sb = ByteBuffer.wrap(buf, 0, gotFrames * CHANNELS * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                    for (f in 0 until gotFrames) {
                        val absF = cursor + f
                        val env = when {
                            absF < fadeFrames -> absF.toFloat() / fadeFrames.toFloat()
                            outFrames - 1 - absF < fadeFrames -> (outFrames - 1 - absF).toFloat() / fadeFrames.toFloat()
                            else -> 1f
                        }
                        if (env < 0.999f) {
                            val l = (sb.get(f * 2) * env).roundToInt().toShort()
                            val r = (sb.get(f * 2 + 1) * env).roundToInt().toShort()
                            sb.put(f * 2, l)
                            sb.put(f * 2 + 1, r)
                        }
                    }
                    bos.write(buf, 0, gotFrames * CHANNELS * 2)
                    remaining -= gotFrames
                    cursor += gotFrames
                }
                bos.flush()
            }
        }
        return auditionFile
    }

    /**
     * Synthesizes a 0.45s stereo air riser swell for `beat_breaks` re-entry FX.
     */
    fun synthesizeReentryRiser48kStereo(durationMs: Long = 450L): ShortArray {
        val totalFrames = ((durationMs.coerceIn(150L, 1200L) * SAMPLE_RATE) / 1000L).toInt().coerceAtLeast(1)
        val out = ShortArray(totalFrames * CHANNELS)
        var rng = 0x517cc1b727220a95L
        var lp = 0f
        var hpPrev = 0f
        var hpState = 0f
        for (f in 0 until totalFrames) {
            val t = f.toFloat() / totalFrames.toFloat()
            val env = (0.08f + 0.92f * (t * t)) * if (totalFrames - 1 - f < 320) {
                ((totalFrames - 1 - f).toFloat() / 320f).coerceIn(0f, 1f)
            } else 1f
            rng = rng xor (rng shl 13); rng = rng xor (rng ushr 7); rng = rng xor (rng shl 17)
            val white = ((rng ushr 40).toInt() / 16777216f) * 2f - 1f
            val cutoff = 420f + 4800f * (t * t)
            val lpAlpha = (TWO_PI * cutoff / (TWO_PI * cutoff + SAMPLE_RATE)).toFloat().coerceIn(0.02f, 0.72f)
            hpState = 0.94f * (hpState + white - hpPrev)
            hpPrev = white
            lp += lpAlpha * (hpState - lp)
            val sample = (tanh((lp * env * 1.45f).toDouble()) * 24_000.0).roundToInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            out[f * 2] = sample
            out[f * 2 + 1] = (sample * 0.95f).roundToInt().toShort()
        }
        return out
    }

    /**
     * Synthesizes a crisp Beat-1 crash hit for `beat_breaks` re-entry drop.
     */
    fun synthesizeBeat1Crash48kStereo(): ShortArray {
        val totalFrames = (SAMPLE_RATE * 0.95).roundToInt()
        val out = ShortArray(totalFrames * CHANNELS)
        val freqs = doubleArrayOf(312.0, 468.0, 651.0, 914.0, 1280.0)
        var rng = 0x7A93B2C1L
        var prevHp = 0f
        for (f in 0 until totalFrames) {
            val tSec = f.toDouble() / SAMPLE_RATE
            var metal = 0f
            for (k in freqs.indices) {
                metal += (if (sin(TWO_PI * freqs[k] * tSec) >= 0.0) 1f else -1f) * 0.14f
            }
            rng = rng xor (rng shl 13); rng = rng xor (rng ushr 7); rng = rng xor (rng shl 17)
            val white = ((rng ushr 40).toInt() / 16777216f) * 2f - 1f
            val raw = metal * 0.42f + white * 0.58f
            val hp = raw - prevHp * 0.86f
            prevHp = raw
            val attack = if (tSec < 0.004) (tSec / 0.004).toFloat() else 1f
            val env = attack * exp(-tSec / 0.24).toFloat()
            val v = (tanh((hp * env * 1.25f).toDouble()) * 23_500.0).roundToInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            out[f * 2] = v
            out[f * 2 + 1] = v
        }
        return out
    }

    /**
     * Synthesizes the beat loop and streams it directly to a 48 kHz 16-bit stereo RIFF WAV
     * file in 8,192-frame chunks, followed by streaming LUFS + ceiling normalization.
     */
    fun synthesizeToWavFile(
        outputFile: File,
        config: BeatSynthConfig,
        customSamples: Map<String, ShortArray> = emptyMap(),
        seed: Long = 0x5EEDBEEFL
    ): Long {
        val bpm = config.effectiveBpm.toDouble()
        val bars = config.bars.coerceIn(1, 8)
        val swing = config.swing.coerceIn(0.50f, 0.65f).toDouble()
        val vinylAmount = config.vinylCrackle.coerceIn(0f, 0.4f)
        val gritAmount = config.lofiGrit.coerceIn(0f, 0.5f)
        val sidechainAmount = config.sidechainDuck.coerceIn(0f, 0.85f)
        val reverbAmount = config.snareReverb.coerceIn(0f, 0.5f)
        val bassGlideMs = config.bassGlideMs.coerceIn(0f, 250f)
        val instrumentVoice = config.resolvedInstrumentVoice
        val beatPunch = config.beatPunch

        val totalBeats = bars * 4.0
        val totalFrames = ((totalBeats * 60.0 / bpm) * SAMPLE_RATE).roundToInt().coerceAtLeast(SAMPLE_RATE / 4)

        // Layered drum kits (custom Vault one-shot or punch-calibrated DSP)
        val kickKit = prepareDrumKitSample(customSamples["kick"], 0.90f) ?: synthesizeDspKick(beatPunch)
        val snareKit = prepareDrumKitSample(customSamples["snare"], 0.86f) ?: synthesizeDspSnare()
        val hatKit = prepareDrumKitSample(customSamples["hat"], 0.56f) ?: synthesizeDspHat(isOpen = false)
        val openHatKit = prepareDrumKitSample(customSamples["open_hat"], 0.64f) ?: synthesizeDspHat(isOpen = true)
        val cowbellKit = if (config.resolvedCowbell.isNotBlank()) synthesizeDspCowbell() else FloatArray(0)

        // Swung + humanized step event schedule
        val triggers = buildDrumTriggers(config, bars, totalFrames, swing, seed)
        var nextTriggerIdx = 0

        val bassEvents = buildBassTimeline(config.resolvedBassNotes, totalFrames, bassGlideMs)
        val chordEvents = buildChordTimeline(config.resolvedChords, bars, totalFrames)

        val maxVoices = 28
        val activeVoices = ArrayList<ActiveDrumVoice>(maxVoices)

        val reverb = if (reverbAmount > 0.001f) StereoSchroederReverb() else null
        val chordCutoffHz = when (instrumentVoice) {
            InstrumentVoice.DARK_PAD, InstrumentVoice.CHOIR_PAD -> 1150f
            InstrumentVoice.BRASS_STAB, InstrumentVoice.DETUNED_SAW, InstrumentVoice.SYNTH_LEAD -> 2200f
            InstrumentVoice.GLOCKENSPIEL, InstrumentVoice.LOFI_BELL -> 2200f
            else -> 1850f
        }
        val chordLpfL = OnePoleLowPass(chordCutoffHz)
        val chordLpfR = OnePoleLowPass(chordCutoffHz)
        val bassHp = OnePoleLowPass(110f)
        val bassLp = OnePoleLowPass(300f)

        // Parallel drum compressor state (6ms attack / 80ms release, 4:1 ratio, 40% wet)
        var drumCompEnv = 0f
        val drumCompAtk = exp(-1.0 / (SAMPLE_RATE * 0.006)).toFloat()
        val drumCompRel = exp(-1.0 / (SAMPLE_RATE * 0.080)).toFloat()

        // Deterministic PRNG for vinyl crackle + analog shimmer
        var rng = (seed xor 0x9E3779B97F4A7C15UL.toLong()).let { if (it == 0L) 123456789L else it }
        fun nextRandFloat(): Float {
            rng = rng xor (rng shl 13)
            rng = rng xor (rng ushr 7)
            rng = rng xor (rng shl 17)
            return ((rng ushr 40).toInt() / 16777216f) * 2f - 1f
        }

        // Streaming state across chunks
        var sidechainEnv = 0f
        val sidechainDecay = exp(-1.0 / (SAMPLE_RATE * 0.140)).toFloat()
        var bassPhase = 0.0
        var bassEnv = 0f
        val bassAttackStep = 1f / (SAMPLE_RATE * 0.007f)
        val bassReleaseStep = 1f / (SAMPLE_RATE * 0.025f)
        var lastBassSlotIdx = -1
        var currentBassFreq = 55.0

        val chordPhases = DoubleArray(4)
        val chordDetunePhases = DoubleArray(4)
        var lastChordSlotIdx = -1
        var crackleHp = 0f
        var cracklePopEnv = 0f
        var gritHoldCounter = 0
        var gritHoldL = 0f
        var gritHoldR = 0f
        val gritHoldPeriod = 1 + (gritAmount * 4.5f).roundToInt()

        val punchDrive = when (beatPunch) {
            BeatPunch.NORMAL -> 1.05
            BeatPunch.HEAVY -> 1.32
            BeatPunch.BOOM -> 1.58
        }

        val writeBytes = ByteArray(STREAM_CHUNK_FRAMES * CHANNELS * 2)
        var totalDataBytes = 0L

        outputFile.parentFile?.let { if (!it.exists()) it.mkdirs() }
        BufferedOutputStream(FileOutputStream(outputFile), 64 * 1024).use { bos ->
            bos.write(buildWavHeaderBytes(0L))

            var frameCursor = 0
            while (frameCursor < totalFrames) {
                val chunkFrames = minOf(STREAM_CHUNK_FRAMES, totalFrames - frameCursor)
                for (i in 0 until chunkFrames) {
                    val f = frameCursor + i

                    while (nextTriggerIdx < triggers.size && triggers[nextTriggerIdx].frame <= f) {
                        val trig = triggers[nextTriggerIdx++]
                        val kitBuf = when (trig.lane) {
                            DrumLane.KICK -> kickKit
                            DrumLane.SNARE -> snareKit
                            DrumLane.HAT -> hatKit
                            DrumLane.OPEN_HAT -> openHatKit
                            DrumLane.COWBELL -> cowbellKit
                        }
                        if (kitBuf.size < 2) continue
                        if (trig.lane == DrumLane.KICK) {
                            sidechainEnv = 1.0f
                        }
                        if (trig.lane == DrumLane.HAT) {
                            for (vIdx in activeVoices.indices) {
                                if (activeVoices[vIdx].lane == DrumLane.OPEN_HAT) {
                                    activeVoices[vIdx].choking = true
                                }
                            }
                        }
                        if (activeVoices.size >= maxVoices) {
                            activeVoices.removeAt(0)
                        }
                        activeVoices.add(
                            ActiveDrumVoice(
                                lane = trig.lane,
                                pcm = kitBuf,
                                totalFrames = kitBuf.size / 2,
                                gain = trig.velocity
                            )
                        )
                    }

                    // Mix dry drum voices + snare reverb bus
                    var drumL = 0f
                    var drumR = 0f
                    var snareWetInL = 0f
                    var snareWetInR = 0f

                    var vIdx = activeVoices.size - 1
                    while (vIdx >= 0) {
                        val voice = activeVoices[vIdx]
                        val pos = voice.posFrames
                        if (pos >= voice.totalFrames || voice.gain <= 0.001f) {
                            activeVoices.removeAt(vIdx)
                            vIdx--
                            continue
                        }
                        val sIdx = pos * 2
                        val env = if (voice.choking) {
                            voice.chokeEnv *= 0.96f
                            voice.chokeEnv
                        } else 1f
                        val g = voice.gain * env
                        val sl = voice.pcm[sIdx] * g
                        val sr = voice.pcm[sIdx + 1] * g
                        drumL += sl
                        drumR += sr
                        if (voice.lane == DrumLane.SNARE) {
                            snareWetInL += sl
                            snareWetInR += sr
                        }
                        voice.posFrames = pos + 1
                        if (voice.choking && voice.chokeEnv < 0.01f) {
                            activeVoices.removeAt(vIdx)
                        }
                        vIdx--
                    }

                    // Parallel drum bus compression (6ms atk / 80ms rel, 4:1 above 0.25 threshold, 40% wet blend)
                    val drumPeak = max(abs(drumL), abs(drumR))
                    drumCompEnv = if (drumPeak > drumCompEnv) {
                        drumCompAtk * drumCompEnv + (1f - drumCompAtk) * drumPeak
                    } else {
                        drumCompRel * drumCompEnv + (1f - drumCompRel) * drumPeak
                    }
                    val compGain = if (drumCompEnv > 0.25f) {
                        val compressed = 0.25f + (drumCompEnv - 0.25f) * 0.25f
                        (compressed / drumCompEnv) * 1.45f
                    } else {
                        1.45f
                    }
                    drumL = drumL * 0.60f + tanh((drumL * compGain).toDouble()).toFloat() * 0.40f
                    drumR = drumR * 0.60f + tanh((drumR * compGain).toDouble()).toFloat() * 0.40f

                    if (reverb != null) {
                        reverb.processSample(snareWetInL, snareWetInR)
                        drumL += reverb.outL * reverbAmount * 0.85f
                        drumR += reverb.outR * reverbAmount * 0.85f
                    }

                    // Update sidechain envelope
                    sidechainEnv *= sidechainDecay
                    val scDuckGain = (1.0f - sidechainAmount * sidechainEnv).coerceIn(0.14f, 1.0f)

                    // Bass synthesis (808/Sub + 110-300 Hz harmonic bass exciter for small speakers)
                    var bassSample = 0f
                    if (bassEvents.isNotEmpty()) {
                        val slotIdx = ((f.toLong() * bassEvents.size) / totalFrames).toInt()
                            .coerceIn(0, bassEvents.lastIndex)
                        val slot = bassEvents[slotIdx]
                        if (slotIdx != lastBassSlotIdx) {
                            if (slot.active && (lastBassSlotIdx == -1 || slot.explicitGlide)) {
                                currentBassFreq = slot.startHz
                            }
                            lastBassSlotIdx = slotIdx
                        }
                        if (slot.active) {
                            val localProgress = if (slot.frameCount > 0) {
                                ((f - slot.startFrame).toFloat() / slot.frameCount.toFloat()).coerceIn(0f, 1f)
                            } else 1f
                            val desiredFreq = if (slot.explicitGlide) {
                                if (localProgress < 0.35f) {
                                    slot.startHz
                                } else {
                                    val gT = ((localProgress - 0.35f) / 0.65f).coerceIn(0f, 1f)
                                    slot.startHz * (slot.endHz / slot.startHz).pow(gT.toDouble())
                                }
                            } else {
                                slot.endHz
                            }
                            if (bassGlideMs > 1f) {
                                val coeff = 1.0 - exp(-1.0 / (SAMPLE_RATE * (bassGlideMs / 1000.0) * 0.35))
                                currentBassFreq += (desiredFreq - currentBassFreq) * coeff
                            } else {
                                currentBassFreq = desiredFreq
                            }
                            bassPhase += (TWO_PI * currentBassFreq) / SAMPLE_RATE
                            if (bassPhase >= TWO_PI) bassPhase -= TWO_PI
                            bassEnv = (bassEnv + bassAttackStep).coerceAtMost(1.0f)
                            val fund = sin(bassPhase).toFloat()
                            val harm2 = sin(bassPhase * 2.0).toFloat() * 0.22f
                            val harm3 = sin(bassPhase * 3.0).toFloat() * 0.08f
                            val rawSub = fund + harm2 + harm3
                            // Harmonic exciter isolating 110–300 Hz band for crisp midrange bass translation
                            val midBass = bassLp.process(rawSub - bassHp.process(rawSub))
                            val excited = tanh((midBass * 2.4).toDouble()).toFloat() * 0.22f
                            val tailFade = if (slot.frameCount - (f - slot.startFrame) < 600) {
                                ((slot.frameCount - (f - slot.startFrame)).toFloat() / 600f).coerceIn(0f, 1f)
                            } else 1f
                            val punchMult = when (beatPunch) {
                                BeatPunch.NORMAL -> 0.34f
                                BeatPunch.HEAVY -> 0.38f
                                BeatPunch.BOOM -> 0.44f
                            }
                            bassSample = (tanh((rawSub * 1.35).toDouble()).toFloat() + excited) *
                                punchMult * bassEnv * tailFade * scDuckGain
                        } else {
                            bassEnv = (bassEnv - bassReleaseStep).coerceAtLeast(0f)
                            if (bassEnv > 0.0005f) {
                                bassPhase += (TWO_PI * currentBassFreq) / SAMPLE_RATE
                                if (bassPhase >= TWO_PI) bassPhase -= TWO_PI
                                bassSample = sin(bassPhase).toFloat() * 0.30f * bassEnv * scDuckGain
                            }
                        }
                    }

                    // 12-Voice Melodic/Chord Bus
                    var chordL = 0f
                    var chordR = 0f
                    if (chordEvents.isNotEmpty()) {
                        val cSlotIdx = if (chordEvents.size >= bars) {
                            ((f.toLong() * chordEvents.size) / totalFrames).toInt()
                                .coerceIn(0, chordEvents.lastIndex)
                        } else {
                            val barIdx = ((f.toLong() * bars) / totalFrames).toInt().coerceIn(0, bars - 1)
                            barIdx % chordEvents.size
                        }
                        val cSlot = chordEvents[cSlotIdx]
                        if (cSlotIdx != lastChordSlotIdx) {
                            lastChordSlotIdx = cSlotIdx
                        }
                        val freqs = cSlot.freqs
                        if (freqs.isNotEmpty()) {
                            val slotSpan = (totalFrames / maxOf(bars, chordEvents.size)).coerceAtLeast(1)
                            val posInSlot = f % slotSpan
                            val cEnv = computeInstrumentEnvelope(instrumentVoice, posInSlot, slotSpan)
                            var sumL = 0f
                            var sumR = 0f
                            val voiceGain = (0.145f * 0.7079f) / sqrt(freqs.size.toFloat())
                            val slotSec = posInSlot.toDouble() / SAMPLE_RATE
                            for (v in freqs.indices) {
                                val freq = freqs[v]
                                val p = chordPhases[v] + (TWO_PI * freq) / SAMPLE_RATE
                                chordPhases[v] = if (p >= TWO_PI) p - TWO_PI else p
                                val dp = chordDetunePhases[v] + (TWO_PI * freq * 1.006) / SAMPLE_RATE
                                chordDetunePhases[v] = if (dp >= TWO_PI) dp - TWO_PI else dp
                                val tone = synthesizeInstrumentVoice(instrumentVoice, p, dp, slotSec)
                                val panR = 0.34f + (v.toFloat() / maxOf(1, freqs.size - 1)) * 0.32f
                                val panL = 1.0f - panR
                                sumL += tone * voiceGain * panL
                                sumR += tone * voiceGain * panR
                            }
                            chordL = chordLpfL.process(sumL) * cEnv * scDuckGain
                            chordR = chordLpfR.process(sumR) * cEnv * scDuckGain
                        }
                    }

                    var mixL = drumL + chordL
                    var mixR = drumR + chordR

                    // Lo-Fi Grit (sample-hold + warm saturation)
                    if (gritAmount > 0.002f) {
                        if (gritHoldCounter <= 0) {
                            gritHoldL = mixL
                            gritHoldR = mixR
                            gritHoldCounter = gritHoldPeriod
                        }
                        gritHoldCounter--
                        val crushedL = mixL + (gritHoldL - mixL) * (gritAmount * 0.85f)
                        val crushedR = mixR + (gritHoldR - mixR) * (gritAmount * 0.85f)
                        val drive = 1.0 + gritAmount * 2.4
                        mixL = (tanh(crushedL * drive) / drive).toFloat()
                        mixR = (tanh(crushedR * drive) / drive).toFloat()
                    }

                    mixL += bassSample
                    mixR += bassSample

                    // Vinyl Crackle + Dusty Analog Noise Floor
                    if (vinylAmount > 0.002f) {
                        val n = nextRandFloat()
                        crackleHp = 0.92f * crackleHp + 0.08f * n
                        val dustHiss = (n - crackleHp) * 0.020f * (vinylAmount / 0.4f)
                        if (abs(n) > 0.9965f && cracklePopEnv < 0.02f) {
                            cracklePopEnv = (0.16f + abs(n) * 0.14f) * (vinylAmount / 0.4f)
                        } else {
                            cracklePopEnv *= 0.84f
                        }
                        val crackle = dustHiss + cracklePopEnv * if (n > 0f) 1f else -0.7f
                        mixL += crackle
                        mixR += crackle * 0.88f
                    }

                    // Warm Punch Tape Saturation + Soft Limiter
                    val safeL = if (mixL.isFinite()) (tanh(mixL * punchDrive) / tanh(punchDrive)).toFloat() else 0f
                    val safeR = if (mixR.isFinite()) (tanh(mixR * punchDrive) / tanh(punchDrive)).toFloat() else 0f
                    val sL = (safeL * 29_500f).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    val sR = (safeR * 29_500f).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())

                    val bIdx = i * 4
                    writeBytes[bIdx] = (sL and 0xFF).toByte()
                    writeBytes[bIdx + 1] = ((sL ushr 8) and 0xFF).toByte()
                    writeBytes[bIdx + 2] = (sR and 0xFF).toByte()
                    writeBytes[bIdx + 3] = ((sR ushr 8) and 0xFF).toByte()
                }
                val chunkBytes = chunkFrames * CHANNELS * 2
                bos.write(writeBytes, 0, chunkBytes)
                totalDataBytes += chunkBytes.toLong()
                frameCursor += chunkFrames
            }
            bos.flush()
        }

        patchWavHeaderSizes(outputFile, totalDataBytes)
        normalizeWavLoudnessInPlace(outputFile, targetLufs = TARGET_SYNTH_LUFS, peakCeiling = SYNTH_PEAK_CEILING)
        return ((totalFrames * 1000L) / SAMPLE_RATE.toLong()).coerceAtLeast(100L)
    }

    private fun computeInstrumentEnvelope(voice: InstrumentVoice, posInSlot: Int, slotSpan: Int): Float {
        val tSec = posInSlot.toFloat() / SAMPLE_RATE.toFloat()
        val fadeIn = when (voice) {
            InstrumentVoice.DARK_PAD, InstrumentVoice.CHOIR_PAD, InstrumentVoice.STRING_ENSEMBLE -> minOf(9_600, slotSpan / 3)
            else -> minOf(600, slotSpan / 6)
        }.coerceAtLeast(1)
        val fadeOut = minOf(1_400, slotSpan / 4).coerceAtLeast(1)
        val edge = when {
            posInSlot < fadeIn -> posInSlot.toFloat() / fadeIn.toFloat()
            slotSpan - posInSlot < fadeOut -> (slotSpan - posInSlot).toFloat() / fadeOut.toFloat()
            else -> 1.0f
        }
        val shape = when (voice) {
            InstrumentVoice.PLUCK_GUITAR -> exp((-tSec / 0.38).coerceAtMost(8.0)).toFloat().coerceAtLeast(0.15f)
            InstrumentVoice.LOFI_BELL, InstrumentVoice.GLOCKENSPIEL -> exp((-tSec / 0.52).coerceAtMost(8.0)).toFloat().coerceAtLeast(0.12f)
            InstrumentVoice.BRASS_STAB -> exp((-tSec / 0.45).coerceAtMost(8.0)).toFloat().coerceAtLeast(0.28f)
            else -> 1.0f
        }
        return (edge * shape).coerceIn(0f, 1f)
    }

    private fun synthesizeInstrumentVoice(
        voice: InstrumentVoice,
        p: Double,
        dp: Double,
        tSec: Double
    ): Float {
        return when (voice) {
            InstrumentVoice.RHODES -> {
                val chime = sin(p * 4.0).toFloat() * 0.12f * exp(-tSec * 6.0).toFloat()
                sin(p).toFloat() + 0.24f * sin(p * 2.0).toFloat() + chime
            }
            InstrumentVoice.ELECTRIC_PIANO -> {
                sin(p).toFloat() * 0.85f + sin(p * 2.0).toFloat() * 0.28f + sin(p * 3.0).toFloat() * 0.10f
            }
            InstrumentVoice.LOFI_BELL, InstrumentVoice.GLOCKENSPIEL -> {
                sin(p).toFloat() * 0.72f + sin(p * 2.4).toFloat() * 0.32f * exp(-tSec * 5.0).toFloat()
            }
            InstrumentVoice.DARK_PAD -> {
                (sin(p).toFloat() + sin(dp).toFloat()) * 0.52f + sin(p * 0.5).toFloat() * 0.24f
            }
            InstrumentVoice.BRASS_STAB -> {
                val saw = (sin(p) + 0.5 * sin(p * 2.0) + 0.33 * sin(p * 3.0) + 0.2 * sin(p * 4.0)).toFloat()
                tanh((saw * 1.15).toDouble()).toFloat() * 0.72f
            }
            InstrumentVoice.CHOIR_PAD -> {
                (sin(p).toFloat() * 0.55f + sin(dp).toFloat() * 0.45f + sin(p * 2.0).toFloat() * 0.12f)
            }
            InstrumentVoice.PLUCK_GUITAR -> {
                (sin(p).toFloat() + 0.40f * sin(p * 2.0).toFloat() * exp(-tSec * 7.0).toFloat() + 0.18f * sin(p * 3.0).toFloat() * exp(-tSec * 10.0).toFloat())
            }
            InstrumentVoice.STRING_ENSEMBLE -> {
                (sin(p).toFloat() * 0.5f + sin(dp).toFloat() * 0.5f + 0.22f * sin(p * 2.0).toFloat())
            }
            InstrumentVoice.SYNTH_LEAD -> {
                val sq = if (sin(p) >= 0.0) 0.55f else -0.55f
                (sq * 0.38f + sin(p).toFloat() * 0.65f + sin(dp).toFloat() * 0.30f)
            }
            InstrumentVoice.ORGAN_CHORD -> {
                (sin(p).toFloat() * 0.55f + sin(p * 2.0).toFloat() * 0.35f + sin(p * 4.0).toFloat() * 0.18f)
            }
            InstrumentVoice.DETUNED_SAW -> {
                val sawA = (((p / TWO_PI) % 1.0) * 2.0 - 1.0).toFloat()
                val sawB = (((dp / TWO_PI) % 1.0) * 2.0 - 1.0).toFloat()
                (sawA + sawB) * 0.38f + sin(p * 0.5).toFloat() * 0.25f
            }
        }
    }

    /**
     * Streaming two-pass integrated RMS/LUFS & true-peak limiter normalizer on 48kHz stereo 16-bit WAV.
     * Targets `-10.0 LUFS` (~`-10.0 dBFS` RMS approximation) with `-0.8 dBFS` (`29,884`) ceiling.
     */
    internal fun normalizeWavLoudnessInPlace(
        wavFile: File,
        targetLufs: Double = TARGET_SYNTH_LUFS,
        peakCeiling: Float = SYNTH_PEAK_CEILING
    ) {
        if (!wavFile.exists() || wavFile.length() <= 44L) return
        val dataBytes = (wavFile.length() - 44L).coerceAtLeast(0L)
        val totalFrames = (dataBytes / (CHANNELS * 2L)).toInt()
        if (totalFrames <= 0) return

        val buf = ByteArray(STREAM_CHUNK_FRAMES * CHANNELS * 2)
        var sumSq = 0.0
        var peakAbs = 1.0f

        RandomAccessFile(wavFile, "rw").use { raf ->
            raf.seek(44L)
            var leftFrames = totalFrames
            while (leftFrames > 0) {
                val wantBytes = minOf(STREAM_CHUNK_FRAMES, leftFrames) * CHANNELS * 2
                val read = raf.read(buf, 0, wantBytes)
                if (read <= 0) break
                val sb = ByteBuffer.wrap(buf, 0, read).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                val n = read / 2
                for (i in 0 until n) {
                    val v = sb.get(i).toFloat()
                    val norm = v / 32_768.0
                    sumSq += norm * norm
                    val av = abs(v)
                    if (av > peakAbs) peakAbs = av
                }
                leftFrames -= read / (CHANNELS * 2)
            }

            val totalSamples = totalFrames.toDouble() * CHANNELS.toDouble()
            val rmsNorm = sqrt((sumSq / totalSamples.coerceAtLeast(1.0)).coerceAtLeast(1e-10))
            val currentLufsApprox = 20.0 * log10(rmsNorm) - 0.691
            val desiredGain = 10.0.pow((targetLufs - currentLufsApprox) / 20.0).toFloat().coerceIn(0.45f, 3.5f)
            val maxLinearGain = (peakCeiling / peakAbs).coerceAtMost(3.5f)
            // Keep desired LUFS push, relying on soft ceiling clamp above `peakCeiling`
            val effectiveGain = minOf(desiredGain, maxLinearGain * 1.18f)

            if (abs(effectiveGain - 1.0f) <= 0.02f && peakAbs <= peakCeiling) {
                return
            }

            raf.seek(44L)
            var posOffset = 44L
            var remFrames = totalFrames
            while (remFrames > 0) {
                val wantBytes = minOf(STREAM_CHUNK_FRAMES, remFrames) * CHANNELS * 2
                val read = raf.read(buf, 0, wantBytes)
                if (read <= 0) break
                val sb = ByteBuffer.wrap(buf, 0, read).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                val n = read / 2
                for (i in 0 until n) {
                    val scaled = sb.get(i) * effectiveGain
                    val limited = if (abs(scaled) <= peakCeiling * 0.88f) {
                        scaled
                    } else {
                        val knee = peakCeiling * 0.88f
                        val over = (abs(scaled) - knee) / (peakCeiling - knee)
                        val shaped = knee + (peakCeiling - knee) * tanh(over.toDouble()).toFloat()
                        if (scaled >= 0f) shaped else -shaped
                    }
                    sb.put(i, limited.roundToInt().coerceIn(-peakCeiling.roundToInt(), peakCeiling.roundToInt()).toShort())
                }
                raf.seek(posOffset)
                raf.write(buf, 0, read)
                posOffset += read
                remFrames -= read / (CHANNELS * 2)
            }
        }
    }

    private enum class DrumLane { KICK, SNARE, HAT, OPEN_HAT, COWBELL }

    private data class DrumTrigger(
        val frame: Int,
        val lane: DrumLane,
        val velocity: Float
    )

    private class ActiveDrumVoice(
        val lane: DrumLane,
        val pcm: FloatArray,
        val totalFrames: Int,
        val gain: Float,
        var posFrames: Int = 0,
        var choking: Boolean = false,
        var chokeEnv: Float = 1.0f
    )

    private data class BassSlot(
        val startFrame: Int,
        val frameCount: Int,
        val active: Boolean,
        val startHz: Double,
        val endHz: Double,
        val explicitGlide: Boolean
    )

    private data class ChordSlot(
        val freqs: DoubleArray
    )

    private class OnePoleLowPass(cutoffHz: Float) {
        private val alpha = (TWO_PI * cutoffHz / SAMPLE_RATE).let { dt -> (dt / (1.0 + dt)).toFloat() }
        private var z = 0f
        fun process(x: Float): Float {
            z += alpha * (x - z)
            return z
        }
    }

    private class StereoSchroederReverb {
        private val combDelaysL = intArrayOf(1557, 1617, 1491, 1422)
        private val combDelaysR = intArrayOf(1580, 1640, 1514, 1445)
        private val combBufsL = Array(4) { FloatArray(combDelaysL[it]) }
        private val combBufsR = Array(4) { FloatArray(combDelaysR[it]) }
        private val combIdxL = IntArray(4)
        private val combIdxR = IntArray(4)
        private val combDampL = FloatArray(4)
        private val combDampR = FloatArray(4)

        private val apDelaysL = intArrayOf(225, 341)
        private val apDelaysR = intArrayOf(248, 364)
        private val apBufsL = Array(2) { FloatArray(apDelaysL[it]) }
        private val apBufsR = Array(2) { FloatArray(apDelaysR[it]) }
        private val apIdxL = IntArray(2)
        private val apIdxR = IntArray(2)

        var outL = 0f
            private set
        var outR = 0f
            private set

        fun processSample(inL: Float, inR: Float) {
            val mono = (inL + inR) * 0.25f
            var accL = 0f
            var accR = 0f
            val feedback = 0.78f
            val damp = 0.35f

            for (c in 0 until 4) {
                val iL = combIdxL[c]
                val yL = combBufsL[c][iL]
                combDampL[c] = yL * (1f - damp) + combDampL[c] * damp
                combBufsL[c][iL] = mono + combDampL[c] * feedback
                combIdxL[c] = if (iL + 1 >= combDelaysL[c]) 0 else iL + 1
                accL += yL

                val iR = combIdxR[c]
                val yR = combBufsR[c][iR]
                combDampR[c] = yR * (1f - damp) + combDampR[c] * damp
                combBufsR[c][iR] = mono + combDampR[c] * feedback
                combIdxR[c] = if (iR + 1 >= combDelaysR[c]) 0 else iR + 1
                accR += yR
            }

            var yL = accL * 0.25f
            var yR = accR * 0.25f
            for (a in 0 until 2) {
                val iL = apIdxL[a]
                val bL = apBufsL[a][iL]
                val vL = yL + bL * 0.5f
                apBufsL[a][iL] = vL
                yL = bL - vL * 0.5f
                apIdxL[a] = if (iL + 1 >= apDelaysL[a]) 0 else iL + 1

                val iR = apIdxR[a]
                val bR = apBufsR[a][iR]
                val vR = yR + bR * 0.5f
                apBufsR[a][iR] = vR
                yR = bR - vR * 0.5f
                apIdxR[a] = if (iR + 1 >= apDelaysR[a]) 0 else iR + 1
            }
            outL = yL
            outR = yR
        }
    }

    private fun prepareDrumKitSample(raw: ShortArray?, scale: Float): FloatArray? {
        if (raw == null || raw.size < 4) return null
        val frames = minOf(raw.size / 2, MAX_CUSTOM_SAMPLE_FRAMES)
        val out = FloatArray(frames * 2)
        for (i in 0 until frames * 2) {
            out[i] = (raw[i] / 32_768f) * scale
        }
        return out
    }

    private fun synthesizeDspKick(punch: BeatPunch): FloatArray {
        val tailDecay = when (punch) {
            BeatPunch.NORMAL -> 0.125
            BeatPunch.HEAVY -> 0.155
            BeatPunch.BOOM -> 0.215
        }
        val frames = (SAMPLE_RATE * 0.45).roundToInt()
        val out = FloatArray(frames * 2)
        var phase = 0.0
        for (f in 0 until frames) {
            val t = f.toDouble() / SAMPLE_RATE
            val pitchEnv = exp(-t / 0.022)
            val freq = 46.0 + 116.0 * pitchEnv
            phase += (TWO_PI * freq) / SAMPLE_RATE
            val bodyEnv = exp(-t / tailDecay)
            val click = if (t < 0.0045) (1.0 - t / 0.0045) * 0.38 * sin(TWO_PI * 2100.0 * t) else 0.0
            val subBoost = when (punch) {
                BeatPunch.NORMAL -> 1.45
                BeatPunch.HEAVY -> 1.65
                BeatPunch.BOOM -> 1.85
            }
            val sample = (tanh((sin(phase) * subBoost + click) * bodyEnv) * 0.88).toFloat()
            out[f * 2] = sample
            out[f * 2 + 1] = sample
        }
        return out
    }

    private fun synthesizeDspSnare(): FloatArray {
        val frames = (SAMPLE_RATE * 0.34).roundToInt()
        val out = FloatArray(frames * 2)
        var phase = 0.0
        var rng = 0x13572468L
        var hpState = 0f
        var lpState = 0f
        for (f in 0 until frames) {
            val t = f.toDouble() / SAMPLE_RATE
            val freq = 152.0 + 58.0 * exp(-t / 0.018)
            phase += (TWO_PI * freq) / SAMPLE_RATE
            val body = sin(phase).toFloat() * exp(-t / 0.055).toFloat() * 0.58f

            rng = rng xor (rng shl 13)
            rng = rng xor (rng ushr 7)
            rng = rng xor (rng shl 17)
            val white = ((rng ushr 40).toInt() / 16777216f) * 2f - 1f
            hpState = 0.86f * (hpState + white) * 0.5f
            val hpf = white - hpState
            lpState += 0.44f * (hpf - lpState)
            val noiseEnv = exp(-t / 0.095).toFloat()
            val crack = if (t < 0.006) (1.0 - t / 0.006).toFloat() * 0.28f * white else 0f
            val snare = tanh(((body + lpState * noiseEnv * 0.88f + crack) * 1.15f).toDouble()).toFloat() * 0.80f
            out[f * 2] = snare
            out[f * 2 + 1] = snare * 0.96f + lpState * noiseEnv * 0.03f
        }
        return out
    }

    private fun synthesizeDspHat(isOpen: Boolean): FloatArray {
        val dur = if (isOpen) 0.42 else 0.085
        val frames = (SAMPLE_RATE * dur).roundToInt()
        val out = FloatArray(frames * 2)
        val freqs = doubleArrayOf(296.0, 442.0, 628.0, 811.0, 1084.0)
        var rng = 0x24681357L
        var prev = 0f
        val decaySec = if (isOpen) 0.14 else 0.022
        for (f in 0 until frames) {
            val t = f.toDouble() / SAMPLE_RATE
            var metal = 0f
            for (k in freqs.indices) {
                val sq = if (sin(TWO_PI * freqs[k] * t) >= 0.0) 1f else -1f
                metal += sq * 0.14f
            }
            rng = rng xor (rng shl 13)
            rng = rng xor (rng ushr 7)
            rng = rng xor (rng shl 17)
            val white = ((rng ushr 40).toInt() / 16777216f) * 2f - 1f
            val raw = metal * 0.45f + white * 0.55f
            val hp = raw - prev * 0.88f
            prev = raw
            val env = exp(-t / decaySec).toFloat()
            val s = hp * env * (if (isOpen) 0.46f else 0.42f)
            out[f * 2] = s
            out[f * 2 + 1] = s
        }
        return out
    }

    private fun synthesizeDspCowbell(): FloatArray {
        val frames = (SAMPLE_RATE * 0.22).roundToInt()
        val out = FloatArray(frames * 2)
        var lp = 0f
        var hp = 0f
        var prev = 0f
        for (f in 0 until frames) {
            val t = f.toDouble() / SAMPLE_RATE
            val sq1 = if (sin(TWO_PI * 540.0 * t) >= 0.0) 1f else -1f
            val sq2 = if (sin(TWO_PI * 800.0 * t) >= 0.0) 1f else -1f
            val raw = (sq1 + sq2) * 0.45f
            hp = 0.90f * (hp + raw - prev)
            prev = raw
            lp += 0.28f * (hp - lp)
            val env = exp(-t / 0.065).toFloat()
            val sample = tanh((lp * env * 1.4f).toDouble()).toFloat() * 0.52f
            out[f * 2] = sample
            out[f * 2 + 1] = sample * 0.94f
        }
        return out
    }

    private fun buildDrumTriggers(
        config: BeatSynthConfig,
        bars: Int,
        totalFrames: Int,
        swing: Double,
        seed: Long
    ): List<DrumTrigger> {
        val out = ArrayList<DrumTrigger>(bars * 28)
        val totalBeats = bars * 4.0
        val defaultKick = config.resolvedKick
        val defaultSnare = config.resolvedSnare
        val defaultHat = config.resolvedHat
        val defaultOpenHat = config.resolvedOpenHat
        val defaultCowbell = config.resolvedCowbell

        var prng = (seed xor 0x6A09E667F3BCC909L).let { if (it == 0L) 987654321L else it }
        fun nextSignedUnit(): Float {
            prng = prng xor (prng shl 13)
            prng = prng xor (prng ushr 7)
            prng = prng xor (prng shl 17)
            return ((prng ushr 40).toInt() / 16777216f) * 2f - 1f
        }

        for (barIdx in 0 until bars) {
            val fill = config.barFills.firstOrNull { it.bar == barIdx + 1 }
            val kickPat = fill?.kick?.takeIf { it.isNotBlank() } ?: defaultKick
            val snarePat = fill?.snare?.takeIf { it.isNotBlank() } ?: defaultSnare
            val hatPat = fill?.hat?.takeIf { it.isNotBlank() } ?: defaultHat
            val openPat = fill?.openHat?.takeIf { it.isNotBlank() } ?: defaultOpenHat
            val isTurnaroundBar = (barIdx == bars - 1) && (bars >= 4)

            for (step in 0 until 16) {
                val pairIdx = step / 2
                val stepBeat = if (step % 2 == 0) {
                    barIdx * 4.0 + pairIdx * 0.5
                } else {
                    barIdx * 4.0 + pairIdx * 0.5 + (swing * 0.5)
                }
                val baseFrame = ((stepBeat / totalBeats) * totalFrames).roundToInt().coerceIn(0, totalFrames - 1)

                // Deterministic ±10% velocity humanization and ±5–8ms hi-hat pocket jitter
                stepVelocity(kickPat, step)?.let { vel ->
                    val humanVel = (vel * (1.0f + nextSignedUnit() * 0.08f)).coerceIn(0.25f, 1.10f)
                    out.add(DrumTrigger(baseFrame, DrumLane.KICK, humanVel))
                }
                stepVelocity(snarePat, step)?.let { vel ->
                    val humanVel = (vel * (1.0f + nextSignedUnit() * 0.10f)).coerceIn(0.25f, 1.10f)
                    val snareJitter = if (vel < 0.7f) (nextSignedUnit() * (SAMPLE_RATE * 0.006f)).roundToInt() else 0
                    out.add(DrumTrigger((baseFrame + snareJitter).coerceIn(0, totalFrames - 1), DrumLane.SNARE, humanVel))
                }
                stepVelocity(hatPat, step)?.let { vel ->
                    val humanVel = (vel * (1.0f + nextSignedUnit() * 0.10f)).coerceIn(0.20f, 1.05f)
                    val hatJitter = (nextSignedUnit() * (SAMPLE_RATE * 0.0065f)).roundToInt() // ±6.5ms
                    out.add(DrumTrigger((baseFrame + hatJitter).coerceIn(0, totalFrames - 1), DrumLane.HAT, humanVel))
                }
                val openVel = stepVelocity(openPat, step)
                    ?: if (isTurnaroundBar && step == 14) 0.55f else null
                openVel?.let { vel ->
                    val humanVel = (vel * (1.0f + nextSignedUnit() * 0.08f)).coerceIn(0.20f, 1.05f)
                    out.add(DrumTrigger(baseFrame, DrumLane.OPEN_HAT, humanVel))
                }
                if (defaultCowbell.isNotBlank()) {
                    stepVelocity(defaultCowbell, step)?.let { vel ->
                        val humanVel = (vel * (1.0f + nextSignedUnit() * 0.08f)).coerceIn(0.20f, 1.05f)
                        out.add(DrumTrigger(baseFrame, DrumLane.COWBELL, humanVel))
                    }
                }
            }
        }
        out.sortBy { it.frame }
        return out
    }

    private fun stepVelocity(pattern: String, step: Int): Float? {
        if (pattern.isBlank()) return null
        val ch = pattern[step % pattern.length]
        return when (ch) {
            'x', 'X' -> 1.0f
            'o', 'O' -> 0.45f
            else -> null
        }
    }

    private fun buildBassTimeline(
        bassNotes: List<String>,
        totalFrames: Int,
        @Suppress("UNUSED_PARAMETER") bassGlideMs: Float
    ): List<BassSlot> {
        if (bassNotes.isEmpty()) return emptyList()
        val out = ArrayList<BassSlot>(bassNotes.size)
        for (i in bassNotes.indices) {
            val raw = bassNotes[i].trim()
            val startF = ((i.toLong() * totalFrames) / bassNotes.size).toInt()
            val endF = (((i + 1).toLong() * totalFrames) / bassNotes.size).toInt()
            val count = (endF - startF).coerceAtLeast(1)
            if (raw.isEmpty() || raw == "-" || raw.equals("rest", ignoreCase = true)) {
                out.add(BassSlot(startF, count, active = false, startHz = 55.0, endHz = 55.0, explicitGlide = false))
            } else if (raw.contains("->")) {
                val parts = raw.split("->", limit = 2)
                val fromHz = parseNoteToHz(parts[0]) ?: 55.0
                val toHz = parseNoteToHz(parts[1]) ?: fromHz
                out.add(BassSlot(startF, count, active = true, startHz = fromHz, endHz = toHz, explicitGlide = true))
            } else {
                val hz = parseNoteToHz(raw)
                if (hz != null) {
                    out.add(BassSlot(startF, count, active = true, startHz = hz, endHz = hz, explicitGlide = false))
                } else {
                    out.add(BassSlot(startF, count, active = false, startHz = 55.0, endHz = 55.0, explicitGlide = false))
                }
            }
        }
        return out
    }

    private fun buildChordTimeline(
        chords: List<String>,
        @Suppress("UNUSED_PARAMETER") bars: Int,
        @Suppress("UNUSED_PARAMETER") totalFrames: Int
    ): List<ChordSlot> {
        if (chords.isEmpty()) return emptyList()
        return chords.map { symbol ->
            ChordSlot(parseChordToHz(symbol))
        }
    }

    internal fun parseNoteToHz(note: String): Double? {
        val trimmed = note.trim()
        if (trimmed.isEmpty()) return null
        val match = Regex("""^([A-Ga-g])([#b]?)(-?\d)$""").matchEntire(trimmed) ?: return null
        val letter = match.groupValues[1].uppercase()
        val accidental = match.groupValues[2]
        val octave = match.groupValues[3].toIntOrNull() ?: return null
        val baseSemi = when (letter) {
            "C" -> 0
            "D" -> 2
            "E" -> 4
            "F" -> 5
            "G" -> 7
            "A" -> 9
            "B" -> 11
            else -> return null
        }
        val accOffset = when (accidental) {
            "#" -> 1
            "b" -> -1
            else -> 0
        }
        val midi = (octave + 1) * 12 + baseSemi + accOffset
        return 440.0 * 2.0.pow((midi - 69) / 12.0)
    }

    private fun parseChordToHz(chord: String): DoubleArray {
        val trimmed = chord.trim()
        if (trimmed.isEmpty()) return DoubleArray(0)
        val match = Regex("""^([A-Ga-g])([#b]?)(.*)$""").matchEntire(trimmed) ?: return DoubleArray(0)
        val rootStr = match.groupValues[1].uppercase() + match.groupValues[2]
        val rootHz = parseNoteToHz("${rootStr}3") ?: return DoubleArray(0)
        val quality = match.groupValues[3].trim().lowercase()
        val intervals = when {
            quality.startsWith("maj7") -> intArrayOf(0, 4, 7, 11)
            quality.startsWith("m7") || quality.startsWith("min7") -> intArrayOf(0, 3, 7, 10)
            quality.startsWith("m") || quality.startsWith("min") -> intArrayOf(0, 3, 7)
            quality.startsWith("7") -> intArrayOf(0, 4, 7, 10)
            quality.startsWith("dim") -> intArrayOf(0, 3, 6)
            quality.startsWith("sus2") -> intArrayOf(0, 2, 7)
            quality.startsWith("sus4") -> intArrayOf(0, 5, 7)
            else -> intArrayOf(0, 4, 7)
        }
        return DoubleArray(intervals.size) { idx ->
            rootHz * 2.0.pow(intervals[idx] / 12.0)
        }
    }

    private fun buildWavHeaderBytes(dataBytes: Long): ByteArray {
        val safeData = dataBytes.coerceIn(0L, Int.MAX_VALUE.toLong() - 36L).toInt()
        val byteRate = SAMPLE_RATE * CHANNELS * 2
        val blockAlign = CHANNELS * 2
        return ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(36 + safeData)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1.toShort()) // PCM
            putShort(CHANNELS.toShort())
            putInt(SAMPLE_RATE)
            putInt(byteRate)
            putShort(blockAlign.toShort())
            putShort(16.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(safeData)
        }.array()
    }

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
}
