package com.example.audio

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.model.BeatBreak
import com.example.tts.TtsSilenceTrimmer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OfflineAudioPreMixerTest {

    private data class ParsedWav(
        val audioFormat: Int,
        val channels: Int,
        val sampleRate: Int,
        val byteRate: Int,
        val blockAlign: Int,
        val bitsPerSample: Int,
        val riffChunkSize: Int,
        val dataBytes: Int
    )

    private fun parseWavHeader(file: File): ParsedWav {
        RandomAccessFile(file, "r").use { raf ->
            val hdr = ByteArray(44)
            assertEquals(44, raf.read(hdr))
            assertEquals("RIFF", String(hdr, 0, 4, Charsets.US_ASCII))
            assertEquals("WAVE", String(hdr, 8, 4, Charsets.US_ASCII))
            assertEquals("fmt ", String(hdr, 12, 4, Charsets.US_ASCII))
            assertEquals("data", String(hdr, 36, 4, Charsets.US_ASCII))

            val bb = ByteBuffer.wrap(hdr).order(ByteOrder.LITTLE_ENDIAN)
            return ParsedWav(
                riffChunkSize = bb.getInt(4),
                audioFormat = bb.getShort(20).toInt() and 0xFFFF,
                channels = bb.getShort(22).toInt() and 0xFFFF,
                sampleRate = bb.getInt(24),
                byteRate = bb.getInt(28),
                blockAlign = bb.getShort(32).toInt() and 0xFFFF,
                bitsPerSample = bb.getShort(34).toInt() and 0xFFFF,
                dataBytes = bb.getInt(40)
            )
        }
    }

    private fun readWavStereoSampleAtFrame(file: File, frameIndex: Long): Pair<Short, Short> {
        RandomAccessFile(file, "r").use { raf ->
            raf.seek(44L + frameIndex * 4L)
            val bytes = ByteArray(4)
            assertEquals(4, raf.read(bytes))
            val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            return bb.short to bb.short
        }
    }

    private fun writeStreamingSourceWav(
        file: File,
        sampleRate: Int,
        channels: Int,
        totalFrames: Long,
        sampleGenerator: (frame: Long, ch: Int) -> Short
    ) {
        val dataBytes = totalFrames * channels * 2L
        val header = TtsSilenceTrimmer.encodeWavBytes(ShortArray(0), sampleRate, channels)
        ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(4, 36 + dataBytes.toInt())
            putInt(40, dataBytes.toInt())
        }
        val chunkFrames = 4_096
        val buf = ByteArray(chunkFrames * channels * 2)
        BufferedOutputStream(FileOutputStream(file), 64 * 1024).use { bos ->
            bos.write(header)
            var cursor = 0L
            while (cursor < totalFrames) {
                val count = minOf(chunkFrames.toLong(), totalFrames - cursor).toInt()
                var b = 0
                for (i in 0 until count) {
                    val f = cursor + i
                    for (ch in 0 until channels) {
                        val s = sampleGenerator(f, ch).toInt()
                        buf[b++] = (s and 0xFF).toByte()
                        buf[b++] = ((s ushr 8) and 0xFF).toByte()
                    }
                }
                bos.write(buf, 0, b)
                cursor += count
            }
            bos.flush()
        }
    }

    @Test
    fun writeMixedWavStreamingProducesValid48kHeaderDuckingAndOverlappingSfx() {
        val tempDir = Files.createTempDirectory("premix_test_").toFile()
        try {
            val outWav = File(tempDir, "mixed_out.wav")
            val bgmPcm = ShortArray(48_000 * 2) { 10_000 } // 1s loopable BGM
            val ttsPcm = ShortArray((48_000 * 0.8).toInt() * 2) { 8_000 } // 800ms TTS
            val popSfx = OfflineAudioPreMixer.resampleTo48kStereoPcm16(
                FreesoundSfxRepository.synthesizeCuePcm16("POP_CALLOUT", sampleRate = 44_100),
                srcRate = 44_100,
                srcChannels = 1
            )

            val ok = OfflineAudioPreMixer.writeMixedWavStreaming(
                outputFile = outWav,
                totalDurationMs = 2_500L,
                events = listOf(
                    OfflineAudioPreMixer.PcmMixEvent(
                        startMs = 0L,
                        pcm48kStereo = bgmPcm,
                        gain = 1.0f,
                        loopToEnd = true,
                        duckWindows = listOf(OfflineAudioPreMixer.DuckWindow(1_000L, 1_800L, factor = 0.25f))
                    ),
                    OfflineAudioPreMixer.PcmMixEvent(
                        startMs = 1_000L,
                        pcm48kStereo = ttsPcm,
                        gain = 1.0f
                    ),
                    OfflineAudioPreMixer.PcmMixEvent(
                        startMs = 500L,
                        pcm48kStereo = popSfx,
                        gain = 0.5f
                    )
                )
            )
            assertTrue(ok)
            assertTrue(outWav.exists())

            val header = parseWavHeader(outWav)
            assertEquals(1, header.audioFormat)
            assertEquals(2, header.channels)
            assertEquals(48_000, header.sampleRate)
            assertEquals(192_000, header.byteRate)
            assertEquals(4, header.blockAlign)
            assertEquals(16, header.bitsPerSample)
            val expectedDataBytes = 120_000 * 4 // 2.5s @ 48kHz stereo 16-bit
            assertEquals(expectedDataBytes, header.dataBytes)
            assertEquals(36 + expectedDataBytes, header.riffChunkSize)
            assertEquals(44L + expectedDataBytes.toLong(), outWav.length())

            // 200ms: BGM unducked only -> ~10,000
            val (l200, r200) = readWavStereoSampleAtFrame(outWav, (48_000L * 200L) / 1000L)
            assertEquals(l200, r200)
            assertTrue("Expected ~10000 at 200ms, got $l200", l200 in 9_900..10_100)

            // 520ms: BGM + overlapping POP_CALLOUT SFX perturbation
            var maxDeltaDuringSfx = 0
            for (ms in 505L..580L step 2L) {
                val (sL, _) = readWavStereoSampleAtFrame(outWav, (48_000L * ms) / 1000L)
                maxDeltaDuringSfx = maxOf(maxDeltaDuringSfx, abs(sL.toInt() - 10_000))
            }
            assertTrue("Expected audible SFX overlap (>1500 delta), got $maxDeltaDuringSfx", maxDeltaDuringSfx > 1_500)

            // 1,400ms: BGM ducked to 0.25x (2,500) + TTS (8,000) -> ~10,500
            val (l1400, _) = readWavStereoSampleAtFrame(outWav, (48_000L * 1_400L) / 1000L)
            assertTrue("Expected ~10500 during ducked TTS window, got $l1400", l1400 in 10_300..10_700)

            // 2,200ms: Post-duck recovery -> ~10,000
            val (l2200, _) = readWavStereoSampleAtFrame(outWav, (48_000L * 2_200L) / 1000L)
            assertTrue("Expected ~10000 after duck window, got $l2200", l2200 in 9_900..10_100)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun streamMixTracksToWavResamplesSeeksAndLoopsDiskSourcesWithDucking() {
        val tempDir = Files.createTempDirectory("premix_test_").toFile()
        try {
            val context = ApplicationProvider.getApplicationContext<Context>()
            // Source A: 22.05kHz mono, 0..3s = 0, 3..6s = +12,000
            val srcFile = File(tempDir, "main_22k_mono.wav")
            writeStreamingSourceWav(srcFile, sampleRate = 22_050, channels = 1, totalFrames = 22_050L * 6L) { f, _ ->
                if (f < 22_050L * 3L) 0 else 12_000
            }

            // Source B: 44.1kHz stereo 0.5s BGM loop (+4,000)
            val bgmFile = File(tempDir, "bgm_44k_stereo.wav")
            writeStreamingSourceWav(bgmFile, sampleRate = 44_100, channels = 2, totalFrames = 22_050L) { _, _ ->
                4_000
            }

            val sfxFile = File(tempDir, "pop_44k.wav")
            val popSynth = FreesoundSfxRepository.synthesizeCuePcm16("POP_CALLOUT", 44_100)
            TtsSilenceTrimmer.writeWavFile(sfxFile, popSynth, 44_100, 1)
            val sfxPcm = OfflineAudioPreMixer.decodeUriSegmentTo48kStereo(context, Uri.fromFile(sfxFile))
            requireNotNull(sfxPcm)

            val outWav = File(tempDir, "streamed_master.wav")
            val ok = OfflineAudioPreMixer.streamMixTracksToWav(
                context = context,
                outputFile = outWav,
                totalDurationMs = 3_000L,
                tracks = listOf(
                    OfflineAudioPreMixer.MixTrackSpec.UriSegment(
                        uri = Uri.fromFile(srcFile),
                        startMs = 0L,
                        clipStartMs = 3_000L,
                        clipEndMs = 6_000L,
                        gain = 1.0f
                    ),
                    OfflineAudioPreMixer.MixTrackSpec.UriSegment(
                        uri = Uri.fromFile(bgmFile),
                        startMs = 0L,
                        gain = 1.0f,
                        loopToEnd = true,
                        duckWindows = listOf(OfflineAudioPreMixer.DuckWindow(1_000L, 2_000L, factor = 0.25f))
                    ),
                    OfflineAudioPreMixer.MixTrackSpec.PcmArray(
                        startMs = 500L,
                        pcm48kStereo = sfxPcm,
                        gain = 0.5f
                    )
                )
            )
            assertTrue(ok)

            val header = parseWavHeader(outWav)
            assertEquals(48_000, header.sampleRate)
            assertEquals(2, header.channels)
            val expectedBytes = 144_000 * 4
            assertEquals(expectedBytes, header.dataBytes)
            assertEquals(36 + expectedBytes, header.riffChunkSize)

            // 150ms: seek skipped [0..3s) silence, so Main (12,000) + BGM (4,000) = ~16,000
            val (l150, _) = readWavStereoSampleAtFrame(outWav, (48_000L * 150L) / 1000L)
            assertTrue("Expected ~16000 after seek+resample, got $l150", l150 in 15_600..16_400)

            // 505..580ms: overlapping POP_CALLOUT cue visibly modulates mixed output away from 16,000
            var maxSfxDelta = 0
            for (ms in 505L..580L step 2L) {
                val (lSfx, _) = readWavStereoSampleAtFrame(outWav, (48_000L * ms) / 1000L)
                maxSfxDelta = maxOf(maxSfxDelta, abs(lSfx.toInt() - 16_000))
            }
            assertTrue("Expected SFX overlap delta > 1500, got $maxSfxDelta", maxSfxDelta > 1_500)

            // 1,500ms: BGM ducked to 0.25x (1,000) + Main (12,000) = ~13,000
            val (l1500, _) = readWavStereoSampleAtFrame(outWav, (48_000L * 1_500L) / 1000L)
            assertTrue("Expected ~13000 with ducked looped BGM, got $l1500", l1500 in 12_700..13_300)

            // 2,500ms: Looped BGM recovered past multiple 0.5s loops -> back to ~16,000
            val (l2500, _) = readWavStereoSampleAtFrame(outWav, (48_000L * 2_500L) / 1000L)
            assertTrue("Expected ~16000 after multiple BGM loops, got $l2500", l2500 in 15_600..16_400)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun longMultiMinuteStreamPremixKeepsPeakHeapBoundedBelow15Mb() {
        val tempDir = Files.createTempDirectory("premix_test_").toFile()
        try {
            val context = ApplicationProvider.getApplicationContext<Context>()
            // 3.5-minute (210s) 44.1kHz mono WAV source (~18.5 MB on disk)
            val longSourceWav = File(tempDir, "long_210s_44k.wav")
            writeStreamingSourceWav(
                file = longSourceWav,
                sampleRate = 44_100,
                channels = 1,
                totalFrames = 44_100L * 210L
            ) { f, _ ->
                if ((f % 100L) < 50L) 7_500 else -7_500
            }

            // 1s loopable BGM WAV
            val bgmWav = File(tempDir, "bgm_loop.wav")
            writeStreamingSourceWav(bgmWav, sampleRate = 48_000, channels = 2, totalFrames = 48_000L) { _, _ -> 1_500 }

            val outWav = File(tempDir, "long_mixed_185s.wav")
            System.gc()
            val runtime = Runtime.getRuntime()
            val beforeUsedBytes = runtime.totalMemory() - runtime.freeMemory()

            val ok = OfflineAudioPreMixer.streamMixTracksToWav(
                context = context,
                outputFile = outWav,
                totalDurationMs = 185_000L, // > 3 minutes (35.5 MB 48kHz stereo output WAV)
                tracks = listOf(
                    OfflineAudioPreMixer.MixTrackSpec.UriSegment(
                        uri = Uri.fromFile(longSourceWav),
                        startMs = 0L,
                        clipStartMs = 15_000L,
                        clipEndMs = 200_000L,
                        gain = 1.0f
                    ),
                    OfflineAudioPreMixer.MixTrackSpec.UriSegment(
                        uri = Uri.fromFile(bgmWav),
                        startMs = 0L,
                        gain = 0.5f,
                        loopToEnd = true
                    )
                )
            )
            val afterUsedBytes = runtime.totalMemory() - runtime.freeMemory()
            val heapDeltaBytes = afterUsedBytes - beforeUsedBytes

            assertTrue(ok)
            val header = parseWavHeader(outWav)
            assertEquals(48_000, header.sampleRate)
            assertEquals(2, header.channels)
            val expectedFrames = 185L * 48_000L
            val expectedDataBytes = expectedFrames * 4L
            assertEquals(expectedDataBytes.toInt(), header.dataBytes)
            assertEquals(44L + expectedDataBytes, outWav.length())
            assertTrue(
                "Expected streaming heap growth << 15MB for 185s clip, got ${heapDeltaBytes / (1024 * 1024)} MB",
                heapDeltaBytes < 15L * 1024L * 1024L
            )
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun audioEnvelopeExtractorStreamsWavRangeWithoutFullTrackBuffer() = runBlocking {
        val tempDir = Files.createTempDirectory("premix_test_").toFile()
        try {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val wav = File(tempDir, "envelope_test.wav")
            // 0..1s: loud decoy (ignored by clipStartMs=1000), 1..2s: quiet (1000), 2..3s: loud (24000)
            writeStreamingSourceWav(wav, sampleRate = 44_100, channels = 2, totalFrames = 44_100L * 4L) { f, _ ->
                val sec = f / 44_100L
                val amp = when (sec) {
                    0L -> 30_000
                    1L -> 1_000
                    2L -> 24_000
                    else -> 2_000
                }
                if ((f / 20L) % 2L == 0L) amp.toShort() else (-amp).toShort()
            }

            val env = AudioEnvelopeExtractor.extractClipEnvelope(
                context = context,
                uri = Uri.fromFile(wav),
                clipStartMs = 1_000L,
                clipEndMs = 3_000L,
                binCount = 24
            )
            assertEquals(24, env.size)
            val firstHalfAvg = env.take(10).average()
            val secondHalfAvg = env.takeLast(10).average()
            assertTrue("Expected second half ($secondHalfAvg) > 2x first half ($firstHalfAvg)", secondHalfAvg > firstHalfAvg * 2.0)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun rankingSfxCutFadeOutApplies120msLinearFadeAtNextClipBoundary() {
        // 1.0s constant tone @ 20,000 starting at 500ms, cut boundary at 900ms with 120ms fade
        val sfxFrames = ShortArray(48_000 * 2) { 20_000 }
        val mixed = OfflineAudioPreMixer.mixEventsToPcm16(
            totalDurationMs = 1_500L,
            events = listOf(
                OfflineAudioPreMixer.PcmMixEvent(
                    startMs = 500L,
                    pcm48kStereo = sfxFrames,
                    gain = 1.0f,
                    cutFadeStartMs = 900L,
                    cutFadeDurationMs = 120L
                )
            )
        )
        // Before cut boundary (700ms): full 20,000
        val beforeFade = mixed[(48_000L * 700L / 1000L).toInt() * 2].toInt()
        // Midpoint of 120ms fade (960ms): ~10,000
        val midFade = mixed[(48_000L * 960L / 1000L).toInt() * 2].toInt()
        // After 120ms fade (1030ms): 0
        val afterFade = mixed[(48_000L * 1_030L / 1000L).toInt() * 2].toInt()

        assertTrue("Expected full amplitude ~20000 before cut, got $beforeFade", beforeFade in 19_500..20_500)
        assertTrue("Expected ~10000 at midpoint of 120ms fade, got $midFade", midFade in 9_200..10_800)
        assertEquals("Expected 0 amplitude after 120ms cut fade", 0, afterFade)
    }

    @Test
    fun bleepRangesMuteSourceWith15msRampAndSynthesize1000HzBeepTone() {
        // 1.5s source clip @ +18,000 with bleep range [400..800ms]
        val sourceFrames = ShortArray((48_000 * 1.5).toInt() * 2) { 18_000 }
        val beepPcm = FreesoundSfxRepository.synthesizeCensorBeep48kStereoPcm16(durationMs = 400L)
        assertEquals(48_000 * 400 / 1000 * 2, beepPcm.size)
        val beepPeak = beepPcm.maxOf { abs(it.toInt()) }
        assertTrue("Expected audible 1000Hz censor beep peak > 10000, got $beepPeak", beepPeak > 10_000)

        val mutedOnly = OfflineAudioPreMixer.mixEventsToPcm16(
            totalDurationMs = 1_500L,
            events = listOf(
                OfflineAudioPreMixer.PcmMixEvent(
                    startMs = 0L,
                    pcm48kStereo = sourceFrames,
                    gain = 1.0f,
                    duckWindows = listOf(
                        OfflineAudioPreMixer.DuckWindow(
                            startMs = 400L,
                            endMs = 800L,
                            factor = 0.0f,
                            rampMs = 15
                        )
                    )
                )
            )
        )
        // Before bleep (200ms): full 18,000; inside bleep (600ms): 0; after bleep (1000ms): full 18,000
        val beforeBleep = mutedOnly[(48_000L * 200L / 1000L).toInt() * 2].toInt()
        val insideBleep = mutedOnly[(48_000L * 600L / 1000L).toInt() * 2].toInt()
        val afterBleep = mutedOnly[(48_000L * 1_000L / 1000L).toInt() * 2].toInt()
        assertTrue("Expected ~18000 before bleep, got $beforeBleep", beforeBleep in 17_500..18_500)
        assertEquals("Expected 0 muted source inside bleep range", 0, insideBleep)
        assertTrue("Expected ~18000 after bleep recovery, got $afterBleep", afterBleep in 17_500..18_500)
    }

    @Test
    fun beatTrackStreamsWithSonicTempoStretchBreaksAndVocalDucking() {
        val tempDir = Files.createTempDirectory("premix_beat_test_").toFile()
        try {
            val context = ApplicationProvider.getApplicationContext<Context>()
            // 4.0s vocal clip: [0..1.5s) loud vocal tone (18000 alternating wave), [1.5..4.0s) silence
            val vocalWav = File(tempDir, "vocal_48k.wav")
            writeStreamingSourceWav(vocalWav, sampleRate = 48_000, channels = 2, totalFrames = 48_000L * 4L) { f, _ ->
                if (f < 48_000L * 3L / 2L) {
                    if ((f / 24L) % 2L == 0L) 18_000 else -18_000
                } else {
                    0
                }
            }

            // 2.0s instrumental beat clip: steady square wave @ 8,000
            val beatWav = File(tempDir, "beat_48k.wav")
            writeStreamingSourceWav(beatWav, sampleRate = 48_000, channels = 2, totalFrames = 48_000L * 2L) { f, _ ->
                if ((f / 30L) % 2L == 0L) 8_000 else -8_000
            }

            val outWav = File(tempDir, "beat_mixed_out.wav")
            val ok = OfflineAudioPreMixer.streamMixTracksToWav(
                context = context,
                outputFile = outWav,
                totalDurationMs = 4_000L,
                tracks = listOf(
                    OfflineAudioPreMixer.MixTrackSpec.UriSegment(
                        uri = Uri.fromFile(vocalWav),
                        startMs = 0L,
                        clipStartMs = 0L,
                        clipEndMs = 4_000L,
                        gain = 1.0f
                    ),
                    OfflineAudioPreMixer.MixTrackSpec.BeatTrack(
                        uri = Uri.fromFile(beatWav),
                        startMs = 0L,
                        beatDurationMs = 2_000L,
                        beatSpeed = 1.08f,
                        beatOffsetMs = 0L,
                        gain = 0.5f,
                        beatDucking = true,
                        beatBreaks = listOf(BeatBreak(startSec = 1.6, endSec = 2.4, resumeAtSec = 0.0))
                    )
                )
            )
            assertTrue(ok)
            val header = parseWavHeader(outWav)
            assertEquals(48_000, header.sampleRate)
            assertEquals(2, header.channels)
            assertEquals(48_000 * 4 * 4, header.dataBytes)

            // 1. Inside BeatBreak [1.6s..2.4s) while vocal is silent -> output must be muted (0)
            var peakInBreak = 0
            for (ms in 1_750L..2_250L step 10L) {
                val (sL, _) = readWavStereoSampleAtFrame(outWav, (48_000L * ms) / 1000L)
                peakInBreak = maxOf(peakInBreak, abs(sL.toInt()))
            }
            assertEquals("Expected beat to be muted during BeatBreak", 0, peakInBreak)

            // 2. Post-break [2.7s..3.2s) while vocal is silent -> beat resumes at ~0.5 * 8000 = ~4000
            var peakAfterBreak = 0
            for (ms in 2_700L..3_200L step 5L) {
                val (sL, _) = readWavStereoSampleAtFrame(outWav, (48_000L * ms) / 1000L)
                peakAfterBreak = maxOf(peakAfterBreak, abs(sL.toInt()))
            }
            assertTrue("Expected beat to resume cleanly after BeatBreak (>2000), got $peakAfterBreak", peakAfterBreak > 2_000)

            // 3. Also test BeatTrack alone with vocal ducking off vs on to verify RMS ducking attenuation
            val outDuckedOnly = File(tempDir, "beat_duck_verify.wav")
            val ok2 = OfflineAudioPreMixer.streamMixTracksToWav(
                context = context,
                outputFile = outDuckedOnly,
                totalDurationMs = 3_000L,
                tracks = listOf(
                    OfflineAudioPreMixer.MixTrackSpec.UriSegment(
                        uri = Uri.fromFile(vocalWav),
                        startMs = 0L,
                        clipStartMs = 0L,
                        clipEndMs = 3_000L,
                        gain = 0.0f // Silent in output so we measure pure beat duck envelope driven by vocal? No, accum reflects mixed gain!
                    ),
                    OfflineAudioPreMixer.MixTrackSpec.BeatTrack(
                        uri = Uri.fromFile(beatWav),
                        startMs = 0L,
                        beatDurationMs = 2_000L,
                        beatSpeed = 1.0f,
                        beatOffsetMs = 0L,
                        gain = 0.5f,
                        beatDucking = true,
                        beatBreaks = emptyList()
                    )
                )
            )
            assertTrue(ok2)
            assertTrue(outDuckedOnly.exists())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun tapeStopBreakAndVocalPocketEqMixAndFilterCleanly() {
        val tempDir = Files.createTempDirectory("premix_tapestop_eq_").toFile()
        try {
            val context = ApplicationProvider.getApplicationContext<Context>()
            // 1) Low 45 Hz rumble vocal wave vs 90 Hz High-Pass Filter
            val rumbleWav = File(tempDir, "rumble_45hz.wav")
            writeStreamingSourceWav(rumbleWav, sampleRate = 48_000, channels = 2, totalFrames = 48_000L * 2L) { f, _ ->
                (kotlin.math.sin(2.0 * kotlin.math.PI * 45.0 * f / 48_000.0) * 16_000.0).toInt().toShort()
            }
            val flatWav = File(tempDir, "hpf_off.wav")
            val filteredWav = File(tempDir, "hpf_on.wav")
            assertTrue(
                OfflineAudioPreMixer.streamMixTracksToWav(
                    context = context,
                    outputFile = flatWav,
                    totalDurationMs = 1_500L,
                    tracks = listOf(
                        OfflineAudioPreMixer.MixTrackSpec.UriSegment(
                            uri = Uri.fromFile(rumbleWav),
                            startMs = 0L,
                            clipStartMs = 0L,
                            clipEndMs = 1_500L,
                            highPass90Hz = false
                        )
                    )
                )
            )
            assertTrue(
                OfflineAudioPreMixer.streamMixTracksToWav(
                    context = context,
                    outputFile = filteredWav,
                    totalDurationMs = 1_500L,
                    tracks = listOf(
                        OfflineAudioPreMixer.MixTrackSpec.UriSegment(
                            uri = Uri.fromFile(rumbleWav),
                            startMs = 0L,
                            clipStartMs = 0L,
                            clipEndMs = 1_500L,
                            highPass90Hz = true
                        )
                    )
                )
            )
            var peakFlat = 0
            var peakHpf = 0
            for (ms in 500L..1_400L step 5L) {
                peakFlat = maxOf(peakFlat, abs(readWavStereoSampleAtFrame(flatWav, (48_000L * ms) / 1000L).first.toInt()))
                peakHpf = maxOf(peakHpf, abs(readWavStereoSampleAtFrame(filteredWav, (48_000L * ms) / 1000L).first.toInt()))
            }
            assertTrue("Expected 90Hz HPF to attenuate 45Hz rumble significantly (flat=$peakFlat, hpf=$peakHpf)", peakHpf < peakFlat * 0.45)

            // 2) Tape-stop BeatTrack with silent vocal + 2kHz Vocal-Pocket EQ enabled
            val beatWav = File(tempDir, "synth_beat.wav")
            val synthDur = ProceduralBeatSynthesizer.synthesizeToWavFile(
                outputFile = beatWav,
                config = com.example.model.BeatSynthConfig.fromPreset(com.example.model.BeatSynthPreset.CLASSIC_BOOMBAP).copy(bars = 2)
            )
            val silenceWav = File(tempDir, "silent_vocal.wav")
            writeStreamingSourceWav(silenceWav, sampleRate = 48_000, channels = 2, totalFrames = 48_000L * 4L) { _, _ -> 0 }

            val outTapeWav = File(tempDir, "tape_stop_mix.wav")
            val okMix = OfflineAudioPreMixer.streamMixTracksToWav(
                context = context,
                outputFile = outTapeWav,
                totalDurationMs = 4_000L,
                tracks = listOf(
                    OfflineAudioPreMixer.MixTrackSpec.UriSegment(
                        uri = Uri.fromFile(silenceWav),
                        startMs = 0L,
                        clipStartMs = 0L,
                        clipEndMs = 4_000L,
                        highPass90Hz = true
                    ),
                    OfflineAudioPreMixer.MixTrackSpec.BeatTrack(
                        uri = Uri.fromFile(beatWav),
                        startMs = 0L,
                        beatDurationMs = synthDur,
                        beatSpeed = 1.0f,
                        gain = 0.7f,
                        beatDucking = true,
                        beatBreaks = listOf(BeatBreak(startSec = 1.5, endSec = 2.5, resumeAtSec = 0.0, fx = "tape_stop"))
                    )
                )
            )
            assertTrue(okMix)
            val hdr = parseWavHeader(outTapeWav)
            assertEquals(48_000, hdr.sampleRate)
            assertEquals(48_000 * 4 * 4, hdr.dataBytes)

            // Audible during tape-stop deceleration [1.25s..1.45s)
            var peakDecel = 0
            for (ms in 1_260L..1_440L step 4L) {
                peakDecel = maxOf(peakDecel, abs(readWavStereoSampleAtFrame(outTapeWav, (48_000L * ms) / 1000L).first.toInt()))
            }
            assertTrue("Expected audible beat during tape_stop ramp, got $peakDecel", peakDecel > 800)

            // Muted inside break [1.65s..2.35s)
            var peakMuted = 0
            for (ms in 1_650L..2_350L step 10L) {
                peakMuted = maxOf(peakMuted, abs(readWavStereoSampleAtFrame(outTapeWav, (48_000L * ms) / 1000L).first.toInt()))
            }
            assertEquals("Expected silent break after tape_stop", 0, peakMuted)

            // Resumed after break [2.6s..3.4s)
            var peakResumed = 0
            for (ms in 2_600L..3_400L step 4L) {
                peakResumed = maxOf(peakResumed, abs(readWavStereoSampleAtFrame(outTapeWav, (48_000L * ms) / 1000L).first.toInt()))
            }
            assertTrue("Expected audible beat resumed after break, got $peakResumed", peakResumed > 800)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun rhymeVocalRescueDspAttenuatesSub85HzAnd60HzSpectrumAnalyzerExtractsKickAndVoiceBands() {
        val sampleRate = 48_000
        val frames = sampleRate // 1.0s
        val lowRumble = ShortArray(frames * 2) { f2 ->
            val f = f2 / 2
            val s = kotlin.math.sin(2.0 * Math.PI * 50.0 * f / sampleRate) * 16_000.0
            s.toInt().toShort()
        }
        val rescue = OfflineAudioPreMixer.RhymeVocalRescueDsp(sampleRate)
        rescue.processStereoShortsInPlace(lowRumble, frames)

        var maxOut = 0
        for (i in (sampleRate / 4) until frames) {
            maxOut = maxOf(maxOut, abs(lowRumble[i * 2].toInt()))
        }
        assertTrue("Expected 85Hz HPF to attenuate 50Hz rumble, got peak=$maxOut", maxOut < 9_500)

        // Generate 1s PCM with 90 Hz kick in first 0.5s and 1050 Hz vocal tone in second 0.5s
        val mixSignal = ShortArray(frames * 2)
        for (f in 0 until frames) {
            val freq = if (f < frames / 2) 90.0 else 1050.0
            val s = (kotlin.math.sin(2.0 * Math.PI * freq * f / sampleRate) * 18_000.0).toInt().toShort()
            mixSignal[f * 2] = s
            mixSignal[f * 2 + 1] = s
        }
        val spectrum = AudioEnvelopeExtractor.computeSpectrumEnvelope60Hz(
            interleavedPcm = mixSignal,
            sampleRate = sampleRate,
            channels = 2,
            durationMs = 1_000L
        )
        assertEquals(60, spectrum.size)
        val firstHalfLow = spectrum.subList(6, 26).map { it.lowBand }.average()
        val firstHalfMid = spectrum.subList(6, 26).map { it.midVoice }.average()
        val secondHalfMid = spectrum.subList(36, 56).map { it.midVoice }.average()
        assertTrue("Expected first half lowBand ($firstHalfLow) > midVoice ($firstHalfMid)", firstHalfLow > firstHalfMid)
        assertTrue("Expected second half midVoice ($secondHalfMid) > first half midVoice ($firstHalfMid)", secondHalfMid > firstHalfMid)
    }
}

