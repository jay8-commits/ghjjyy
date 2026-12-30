package com.example.audio

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.model.BarFill
import com.example.model.BeatSynthConfig
import com.example.model.BeatSynthPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProceduralBeatSynthesizerTest {

    private fun readAllStereoPcm16(wavFile: File): ShortArray {
        val bytes = wavFile.readBytes()
        assertTrue("WAV too small: ${bytes.size}", bytes.size > 44)
        assertEquals("RIFF", String(bytes, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(bytes, 8, 4, Charsets.US_ASCII))
        val hdr = ByteBuffer.wrap(bytes, 0, 44).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(1, hdr.getShort(20).toInt() and 0xFFFF)
        assertEquals(2, hdr.getShort(22).toInt() and 0xFFFF)
        assertEquals(48_000, hdr.getInt(24))
        assertEquals(16, hdr.getShort(34).toInt() and 0xFFFF)
        val dataBytes = hdr.getInt(40)
        assertEquals(bytes.size - 44, dataBytes)

        val sb = ByteBuffer.wrap(bytes, 44, dataBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val out = ShortArray(dataBytes / 2)
        sb.get(out)
        return out
    }

    @Test
    fun allFourStudioPresetsSynthesizeValidExactLength48kStereoWavFiles() {
        val tempDir = Files.createTempDirectory("synth_presets_").toFile()
        try {
            for (preset in BeatSynthPreset.entries) {
                val cfg = BeatSynthConfig.fromPreset(preset).copy(bars = 2)
                val outFile = File(tempDir, "${preset.jsonValue}.wav")
                val durMs = ProceduralBeatSynthesizer.synthesizeToWavFile(outFile, cfg)

                val expectedMs = ((2.0 * 4.0 * 60.0 / cfg.effectiveBpm.toDouble()) * 1000.0).roundToInt().toLong()
                assertTrue(
                    "Preset ${preset.jsonValue} duration mismatch: expected ~$expectedMs ms, got $durMs ms",
                    abs(durMs - expectedMs) <= 2L
                )

                val pcm = readAllStereoPcm16(outFile)
                var sumSq = 0.0
                var maxAbs = 0
                for (s in pcm) {
                    val v = s.toInt()
                    maxAbs = maxOf(maxAbs, abs(v))
                    sumSq += (v / 32768.0) * (v / 32768.0)
                }
                val rms = sqrt(sumSq / pcm.size.toDouble())
                assertTrue("Preset ${preset.jsonValue} too quiet: rms=$rms", rms > 0.03)
                assertTrue("Preset ${preset.jsonValue} peak too low: $maxAbs", maxAbs > 3_000)
                assertTrue("Preset ${preset.jsonValue} clipped past 16-bit max", maxAbs <= 32_767)
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun customPatternsBarFillsBassGlideReverbAndHybridSamplesRenderCleanly() {
        val tempDir = Files.createTempDirectory("synth_custom_").toFile()
        try {
            val baseConfig = BeatSynthConfig(
                preset = "",
                bpm = 120f,
                swing = 0.56f,
                bars = 2,
                vinylCrackle = 0.15f,
                lofiGrit = 0.25f,
                sidechainDuck = 0.65f,
                snareReverb = 0.35f,
                bassGlideMs = 110f,
                kick = "x.......x.......",
                snare = "....x.......x...",
                hat = "x.o.x.o.x.o.x.o.",
                openHat = "............o...",
                barFills = listOf(
                    BarFill(bar = 2, kick = "x..x..x.x.x.x...", snare = "....x....xxx.xxx")
                ),
                bassNotes = listOf("C2", "C2->G#1", "F1", ""),
                chords = listOf("Cm7", "G7"),
                kickSample = "missing_kick.wav" // unresolved -> seamless DSP fallback
            )

            val noReverbFile = File(tempDir, "no_reverb.wav")
            val withReverbFile = File(tempDir, "with_reverb.wav")
            ProceduralBeatSynthesizer.synthesizeToWavFile(noReverbFile, baseConfig.copy(snareReverb = 0f))
            ProceduralBeatSynthesizer.synthesizeToWavFile(withReverbFile, baseConfig)

            val pcmDry = readAllStereoPcm16(noReverbFile)
            val pcmWet = readAllStereoPcm16(withReverbFile)
            assertEquals(pcmDry.size, pcmWet.size)

            // Verify Schroeder snare reverb measurably alters stereo/tail signal after bar 1 snare hit
            var reverbDiffAccum = 0.0
            for (i in pcmDry.indices) {
                reverbDiffAccum += abs(pcmWet[i] - pcmDry[i]).toDouble()
            }
            val avgDiff = reverbDiffAccum / pcmDry.size.toDouble()
            assertTrue("Expected audible Schroeder reverb contribution, avgDiff=$avgDiff", avgDiff > 20.0)

            // Verify hybrid custom sample override mixes cleanly without crashing
            val customKick = ShortArray(4_800 * 2) { idx ->
                val f = idx / 2
                if (f < 2_400) 20_000 else 0
            }
            val hybridFile = File(tempDir, "hybrid_kit.wav")
            ProceduralBeatSynthesizer.synthesizeToWavFile(
                outputFile = hybridFile,
                config = baseConfig,
                customSamples = mapOf("kick" to customKick)
            )
            val pcmHybrid = readAllStereoPcm16(hybridFile)
            assertTrue(pcmHybrid.isNotEmpty())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun synthesizeOrGetCachedUsesSha256DiskCacheAcrossCalls() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        File(context.cacheDir, "synth_beats").deleteRecursively()

        val cfg = BeatSynthConfig.fromPreset(BeatSynthPreset.CLASSIC_BOOMBAP).copy(bars = 1)
        val first = ProceduralBeatSynthesizer.synthesizeOrGetCached(context, cfg)
        assertFalse("First synthesis should not be cached", first.fromCache)
        assertTrue(first.file.exists() && first.file.length() > 44L)
        assertEquals(90f, first.bpm, 0.01f)

        val second = ProceduralBeatSynthesizer.synthesizeOrGetCached(context, cfg)
        assertTrue("Second synthesis with identical config should hit SHA-256 disk cache", second.fromCache)
        assertEquals(first.file.absolutePath, second.file.absolutePath)
        assertEquals(first.durationMs, second.durationMs)
    }

    @Test
    fun auditionClipMatchesFourSecondLengthAndVoicesAffectWaveform() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cfgRhodes = BeatSynthConfig.fromPreset(BeatSynthPreset.MANILA_UNDERGROUND_92).copy(
            beatPunch = com.example.model.BeatPunch.HEAVY,
            instrumentVoice = com.example.model.InstrumentVoice.RHODES,
            reentryFx = true
        )
        val cfgBrass = cfgRhodes.copy(
            beatPunch = com.example.model.BeatPunch.BOOM,
            instrumentVoice = com.example.model.InstrumentVoice.BRASS_STAB
        )

        val audition = ProceduralBeatSynthesizer.synthesizeAuditionClip(context, cfgRhodes, durationSec = 4.0f)
        assertTrue(audition.exists() && audition.length() > 44L)
        val pcmAudition = readAllStereoPcm16(audition)
        assertTrue("Expected ~4s @ 48kHz stereo, got ${pcmAudition.size / 2} frames", (pcmAudition.size / 2) in 190_000..192_000)

        val rhodesRes = ProceduralBeatSynthesizer.synthesizeOrGetCached(context, cfgRhodes)
        val brassRes = ProceduralBeatSynthesizer.synthesizeOrGetCached(context, cfgBrass)
        assertFalse(rhodesRes.file.absolutePath == brassRes.file.absolutePath)
        val pcmA = readAllStereoPcm16(rhodesRes.file)
        val pcmB = readAllStereoPcm16(brassRes.file)
        var diffSum = 0L
        for (i in 0 until minOf(pcmA.size, pcmB.size)) {
            diffSum += abs(pcmA[i] - pcmB[i]).toLong()
        }
        assertTrue("Expected different InstrumentVoice/BeatPunch timbres, diffSum=$diffSum", diffSum > 50_000L)
    }
}
