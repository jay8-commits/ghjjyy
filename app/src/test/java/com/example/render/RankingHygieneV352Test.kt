package com.example.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.Metadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.container.MdtaMetadataEntry
import androidx.media3.container.Mp4LocationData
import androidx.media3.container.Mp4OrientationData
import androidx.media3.container.Mp4TimestampData
import androidx.media3.container.XmpData
import androidx.media3.effect.Contrast
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.RgbAdjustment
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.muxer.BufferInfo
import androidx.media3.muxer.Muxer
import androidx.test.core.app.ApplicationProvider
import com.example.audio.OfflineAudioPreMixer
import com.example.data.StudioPreferencesRepository
import com.example.export.CleanMetadataMuxer
import com.example.export.CleanMetadataMuxerFactory
import com.example.export.ExportMetadataSanitizer
import com.example.export.VideoLayoutTransform
import com.example.model.BrandPreset
import com.example.model.CardTheme
import com.example.model.ExportBitrate
import com.example.model.ProjectMode
import com.example.model.RankingItem
import com.example.model.RankingSfxEvent
import com.example.model.RhymeProject
import com.example.parser.JsonImportResult
import com.example.parser.RhymeJsonParser
import com.google.common.collect.ImmutableList
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RankingHygieneV352Test {

    @OptIn(UnstableApi::class)
    private class RecordingFakeMuxer : Muxer {
        val addedMetadata = mutableListOf<Metadata.Entry>()
        var closed = false

        override fun addTrack(format: Format): Int = 0
        override fun writeSampleData(trackIndex: Int, data: ByteBuffer, bufferInfo: BufferInfo) = Unit
        override fun addMetadataEntry(metadataEntry: Metadata.Entry) {
            addedMetadata += metadataEntry
        }
        override fun close() {
            closed = true
        }
    }

    @OptIn(UnstableApi::class)
    @Test
    fun cleanMetadataMuxerStripsIdentifyingEntriesAndPreservesStructuralOnes() {
        val delegateMuxer = RecordingFakeMuxer()
        val fakeFactory = object : Muxer.Factory {
            override fun create(path: String): Muxer = delegateMuxer
            override fun getSupportedSampleMimeTypes(trackType: Int): ImmutableList<String> =
                ImmutableList.of("video/avc", "audio/mp4a-latm")
            override fun supportsWritingNegativeTimestampsInEditList(): Boolean = true
        }

        val cleanFactory = CleanMetadataMuxerFactory(fakeFactory)
        val muxer = cleanFactory.create("/tmp/clean_test.mp4") as CleanMetadataMuxer

        val orientation = Mp4OrientationData(90)
        val captureFps = MdtaMetadataEntry(
            MdtaMetadataEntry.KEY_ANDROID_CAPTURE_FPS,
            byteArrayOf(0x42, 0x70, 0x00, 0x00),
            MdtaMetadataEntry.TYPE_INDICATOR_FLOAT32
        )
        val auxTracks = MdtaMetadataEntry(
            "auxiliary.tracks.map",
            byteArrayOf(0, 1, 2),
            MdtaMetadataEntry.TYPE_INDICATOR_RESERVED
        )
        val timestamp = Mp4TimestampData(3_800_000_000L, 3_800_000_000L)
        val location = Mp4LocationData(14.5995f, 120.9842f)
        val xmp = XmpData(byteArrayOf(1, 2, 3, 4))
        val softwareMdta = MdtaMetadataEntry(
            "com.apple.quicktime.software",
            "Lavf60.3.100".toByteArray(),
            MdtaMetadataEntry.TYPE_INDICATOR_STRING
        )
        val androidVerMdta = MdtaMetadataEntry(
            "com.android.version",
            "15".toByteArray(),
            MdtaMetadataEntry.TYPE_INDICATOR_STRING
        )

        assertFalse(ExportMetadataSanitizer.shouldStrip(orientation))
        assertFalse(ExportMetadataSanitizer.shouldStrip(captureFps))
        assertFalse(ExportMetadataSanitizer.shouldStrip(auxTracks))
        assertTrue(ExportMetadataSanitizer.shouldStrip(timestamp))
        assertTrue(ExportMetadataSanitizer.shouldStrip(location))
        assertTrue(ExportMetadataSanitizer.shouldStrip(xmp))
        assertTrue(ExportMetadataSanitizer.shouldStrip(softwareMdta))
        assertTrue(ExportMetadataSanitizer.shouldStrip(androidVerMdta))

        listOf(
            orientation,
            captureFps,
            auxTracks,
            timestamp,
            location,
            xmp,
            softwareMdta,
            androidVerMdta
        ).forEach { muxer.addMetadataEntry(it) }
        muxer.close()

        assertTrue(delegateMuxer.closed)
        assertEquals(3, muxer.preservedEntryCount)
        assertEquals(5, muxer.strippedEntryCount)
        assertEquals(listOf(orientation, captureFps, auxTracks), delegateMuxer.addedMetadata)
    }

    @Test
    fun rankingTimelinePlanScalesTeaserAndClipDurationsWithSpeedAndPreservesLegacy1xParity() {
        val items = listOf(
            RankingItem(
                rank = 3,
                label = "Three",
                clipStartMs = 1_000L,
                clipEndMs = 4_000L,
                sfxEvents = listOf(RankingSfxEvent("POP_CALLOUT", offsetSec = 1.05f))
            ),
            RankingItem(
                rank = 2,
                label = "Two",
                clipStartMs = 2_000L,
                clipEndMs = 6_000L,
                highlightBeatSec = 2.0f
            ),
            RankingItem(
                rank = 1,
                label = "One",
                clipStartMs = 5_000L,
                clipEndMs = 10_000L,
                highlightBeatSec = 2.5f
            )
        )

        val baseProject = RhymeProject(
            mode = ProjectMode.RANKING,
            rankingTotalSlots = 3,
            rankingTitleLine1 = "Speed",
            rankingTitleLine2 = "Test",
            autoTeaserEnabled = true,
            freezeSpotlightEnabled = true,
            rankingFlashMs = 180,
            clipPlaybackSpeed = 1.0f,
            rankingItems = items
        )
        val fastProject = baseProject.copy(clipPlaybackSpeed = 1.05f)

        val basePlan = RankingTimelinePlan.build(baseProject)
        val fastPlan = RankingTimelinePlan.build(fastProject)

        // 1.0x vs 1.05x teaser scaling (~850ms -> ~810ms), while source trim remains identical
        assertEquals(850L, basePlan.teaserSegment!!.durationMs)
        assertEquals(810L, fastPlan.teaserSegment!!.durationMs)
        assertEquals(basePlan.teaserSegment.sourceStartMs, fastPlan.teaserSegment.sourceStartMs)
        assertEquals(basePlan.teaserSegment.sourceEndMs, fastPlan.teaserSegment.sourceEndMs)

        // Source trim timestamps stay unchanged; Freeze hold duration stays unscaled (950..1150ms)
        val baseFreezeSlot = basePlan.slots.first { it.hasFreezeHold }
        val fastFreezeSlot = fastPlan.slots.first { it.hasFreezeHold }
        assertEquals(baseFreezeSlot.freezeHoldDurationMs, fastFreezeSlot.freezeHoldDurationMs)
        assertTrue(fastFreezeSlot.freezeHoldDurationMs in 950L..1150L)
        assertEquals(baseFreezeSlot.freezeSourceRelMs, fastFreezeSlot.freezeSourceRelMs)

        // First clip 3000ms source -> ~2857ms output at 1.05x; SFX offset 1050ms -> 1000ms
        assertEquals(3_000L, basePlan.slots[0].slotEndMs - basePlan.slots[0].clipStartMs)
        assertEquals(2_857L, fastPlan.slots[0].slotEndMs - fastPlan.slots[0].clipStartMs)
        val scheduleFast = OfflineAudioPreMixer.computeRankingSfxSchedule(fastProject)
        val slot0Pop = scheduleFast.first { it.cue == "POP_CALLOUT" }
        assertTrue(
            "Expected scaled POP_CALLOUT near ${fastPlan.slots[0].clipStartMs + 1_000L}, got ${slot0Pop.triggerMs}",
            abs(slot0Pop.triggerMs - (fastPlan.slots[0].clipStartMs + 1_000L)) <= 2L
        )

        // Mapping output elapsed -> source elapsed recovers freeze point cleanly
        val midFreezeOutMs = fastFreezeSlot.freezeOutputStartMs + 250L
        assertEquals(
            fastFreezeSlot.freezeSourceRelMs,
            RankingTimelinePlan.mapOutputMsToSourceClipElapsedMs(fastFreezeSlot, midFreezeOutMs)
        )

        // Raw-duration badge helper & 1.0x legacy parity (disabling V3.5 flags matches base)
        assertEquals(6_000L, RankingItem(clipStartMs = 0L, clipEndMs = 6_000L).effectiveRawDurationMs(1.0f))
        assertTrue(RankingItem(clipStartMs = 0L, clipEndMs = 5_700L).effectiveRawDurationMs(1.06f) <= 5_500L)
        val legacyProject = baseProject.copy(autoTeaserEnabled = false, freezeSpotlightEnabled = false)
        val legacySlots = RankingTimelineHelper.buildTimeline(legacyProject)
        assertEquals(0L, legacySlots[0].slotStartMs)
        assertEquals(3_000L, legacySlots[0].slotEndMs)
    }

    @Test
    fun offlineAudioPreMixerPitchShiftAntiMusicEqAndAutoVaryWorkCleanly() {
        val sr = OfflineAudioPreMixer.TARGET_SAMPLE_RATE
        val durationSec = 1.0
        val frames = (sr * durationSec).toInt()
        val tone1k = ShortArray(frames * 2)
        val subBass55Hz = ShortArray(frames * 2)
        val hi9500Hz = ShortArray(frames * 2)

        for (f in 0 until frames) {
            val s1k = (sin(2.0 * PI * 1_000.0 * f / sr) * 14_000.0).toInt().toShort()
            val s55 = (sin(2.0 * PI * 55.0 * f / sr) * 14_000.0).toInt().toShort()
            val s95 = (sin(2.0 * PI * 9_500.0 * f / sr) * 14_000.0).toInt().toShort()
            tone1k[f * 2] = s1k
            tone1k[f * 2 + 1] = s1k
            subBass55Hz[f * 2] = s55
            subBass55Hz[f * 2 + 1] = s55
            hi9500Hz[f * 2] = s95
            hi9500Hz[f * 2 + 1] = s95
        }

        // Pitch-only (+4% & -4%) keeps output frame length within +-5% of input
        val pitchedUp = OfflineAudioPreMixer.pitchShiftStereoPcm16(tone1k, pitch = 1.04f, sampleRate = sr)
        val pitchedDown = OfflineAudioPreMixer.pitchShiftStereoPcm16(tone1k, pitch = 0.96f, sampleRate = sr)
        assertTrue(pitchedUp.size in (tone1k.size * 95 / 100)..(tone1k.size * 105 / 100))
        assertTrue(pitchedDown.size in (tone1k.size * 95 / 100)..(tone1k.size * 105 / 100))
        assertTrue(rmsOf(pitchedUp) > 0.10)
        assertTrue(rmsOf(pitchedDown) > 0.10)

        // Speed 1.06x shortens duration cleanly (~94.3% of input)
        val spedUp = OfflineAudioPreMixer.timeScaleStereoPcm16(tone1k, speed = 1.06f, pitch = 1.0f, sampleRate = sr)
        assertTrue(
            "Expected 1.06x sped-up sample count (${spedUp.size}) < 96% of input (${tone1k.size})",
            spedUp.size < tone1k.size * 96 / 100
        )

        // Anti-Music EQ passes 1kHz speech band and attenuates 55Hz sub-bass & 9.5kHz highs
        val eq1k = OfflineAudioPreMixer.applyAntiMusicEqStereoPcm16(tone1k, sampleRate = sr)
        val eq55 = OfflineAudioPreMixer.applyAntiMusicEqStereoPcm16(subBass55Hz, sampleRate = sr)
        val eq95 = OfflineAudioPreMixer.applyAntiMusicEqStereoPcm16(hi9500Hz, sampleRate = sr)

        val rms1k = rmsOf(eq1k)
        val rms55 = rmsOf(eq55)
        val rms95 = rmsOf(eq95)
        assertTrue("Expected 1kHz band preserved (rms=$rms1k)", rms1k > 0.20)
        assertTrue("Expected 55Hz attenuated vs 1kHz ($rms55 vs $rms1k)", rms55 < rms1k * 0.45)
        assertTrue("Expected 9.5kHz attenuated vs 1kHz ($rms95 vs $rms1k)", rms95 < rms1k * 0.65)

        // Auto-Vary deterministically alternates 0.97f and 1.03f per clipIndex
        val fixedProj = RhymeProject(mode = ProjectMode.RANKING, clipAudioPitch = 0.94f, clipPitchAutoVary = false)
        assertEquals(0.94f, OfflineAudioPreMixer.resolveRankingClipPitch(fixedProj, 0), 0.0001f)
        assertEquals(0.94f, OfflineAudioPreMixer.resolveRankingClipPitch(fixedProj, 1), 0.0001f)

        val autoProj = RhymeProject(
            mode = ProjectMode.RANKING,
            rankingTitleLine1 = "Top",
            rankingTitleLine2 = "Fails",
            clipPitchAutoVary = true
        )
        val p0 = OfflineAudioPreMixer.resolveRankingClipPitch(autoProj, 0)
        val p1 = OfflineAudioPreMixer.resolveRankingClipPitch(autoProj, 1)
        assertTrue((p0 == 0.97f && p1 == 1.03f) || (p0 == 1.03f && p1 == 0.97f))
        assertEquals(p0, OfflineAudioPreMixer.resolveRankingClipPitch(autoProj, 2), 0.0001f)
    }

    @OptIn(UnstableApi::class)
    @Test
    fun visualShieldAndFlipHProduceExpectedMedia3EffectsAndDrawMicroGrainWithoutCrash() {
        val effects = VideoLayoutTransform.createRankingClipEffects(
            zoom = 1.0f,
            offsetY = 0f,
            sourceVideoWidth = 1080,
            sourceVideoHeight = 1920,
            flipH = true,
            visualShieldEnabled = true,
            visualShieldWarmTint = true
        )
        assertTrue(effects.any { it is ScaleAndRotateTransformation })
        assertTrue(effects.any { it is MatrixTransformation })
        assertTrue(effects.any { it is Contrast })
        assertTrue(effects.any { it is RgbAdjustment })
        assertTrue(effects.any { it is HslAdjustment })

        val context = ApplicationProvider.getApplicationContext<Context>()
        val drawer = ViralCutCanvasDrawer(context)
        val project = RhymeProject(
            mode = ProjectMode.RANKING,
            visualShieldEnabled = true,
            rankingItems = listOf(RankingItem(rank = 1, label = "Shielded", clipStartMs = 0L, clipEndMs = 3_000L, flipH = true))
        )
        val bmp = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
        try {
            drawer.draw(Canvas(bmp), 1080, 1920, 500L, project, clearBottomToTransparent = true)
        } finally {
            bmp.recycle()
        }
    }

    @Test
    fun jsonParserAndBrandPresetRoundTripV352HygieneFieldsAndPreserveLegacyDefaults() {
        val v352Json = """
            {
              "mode": "ranking",
              "title": "Top 3 Test",
              "title_line1": "Top 3",
              "title_line2": "Shielded",
              "strip_export_metadata": false,
              "clip_audio_pitch": 1.04,
              "clip_pitch_auto_vary": true,
              "clip_playback_speed": 1.06,
              "clip_anti_music_eq": true,
              "visual_shield_enabled": true,
              "items": [
                {
                  "rank": 1,
                  "label": "Winner",
                  "clip_start": "00:01.000",
                  "clip_end": "00:05.000",
                  "flip_h": true
                }
              ]
            }
        """.trimIndent()

        val parsed = (RhymeJsonParser.parseJson(v352Json) as JsonImportResult.Success).projects.single()
        assertFalse(parsed.stripExportMetadata)
        assertEquals(1.04f, parsed.clipAudioPitch, 0.001f)
        assertTrue(parsed.clipPitchAutoVary)
        assertEquals(1.06f, parsed.clipPlaybackSpeed, 0.001f)
        assertTrue(parsed.clipAntiMusicEq)
        assertTrue(parsed.visualShieldEnabled)
        assertTrue(parsed.rankingItems.single().flipH)

        val serialized = RhymeJsonParser.toJsonObject(parsed).toString()
        val reparsed = (RhymeJsonParser.parseJson(serialized) as JsonImportResult.Success).projects.single()
        assertEquals(parsed.stripExportMetadata, reparsed.stripExportMetadata)
        assertEquals(parsed.clipAudioPitch, reparsed.clipAudioPitch, 0.001f)
        assertEquals(parsed.clipPitchAutoVary, reparsed.clipPitchAutoVary)
        assertEquals(parsed.clipPlaybackSpeed, reparsed.clipPlaybackSpeed, 0.001f)
        assertEquals(parsed.clipAntiMusicEq, reparsed.clipAntiMusicEq)
        assertEquals(parsed.visualShieldEnabled, reparsed.visualShieldEnabled)
        assertEquals(parsed.rankingItems.single().flipH, reparsed.rankingItems.single().flipH)

        // Legacy V3.0 Ranking JSON defaults: strip_export_metadata=true, all shields OFF/1.0x
        val legacyJson = """
            {
              "mode": "ranking",
              "title": "Legacy",
              "items": [{ "rank": 1, "label": "Old", "clip_start": "00:00.000", "clip_end": "00:04.000" }]
            }
        """.trimIndent()
        val legacy = (RhymeJsonParser.parseJson(legacyJson) as JsonImportResult.Success).projects.single()
        assertTrue(legacy.stripExportMetadata)
        assertEquals(1.0f, legacy.clipAudioPitch, 0.001f)
        assertFalse(legacy.clipPitchAutoVary)
        assertEquals(1.0f, legacy.clipPlaybackSpeed, 0.001f)
        assertFalse(legacy.clipAntiMusicEq)
        assertFalse(legacy.visualShieldEnabled)
        assertFalse(legacy.rankingItems.single().flipH)

        // BrandPreset DataStore round-trip
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = StudioPreferencesRepository(context)
        val savedPreset = BrandPreset(
            id = "shield_channel",
            name = "Shield Channel",
            watermark = "@ShieldCH",
            fontScale = 1.0f,
            cardTheme = CardTheme.DARK,
            bitrate = ExportBitrate.MBPS_12,
            stripExportMetadata = false,
            clipAudioPitch = 0.96f,
            clipPitchAutoVary = true,
            clipPlaybackSpeed = 1.05f,
            clipAntiMusicEq = true,
            visualShieldEnabled = true
        )
        runBlocking {
            repo.saveStripExportMetadata(false)
            repo.saveBrandPresets(listOf(savedPreset))
            val loadedSettings = repo.settingsFlow.first()
            assertFalse(loadedSettings.stripExportMetadata)
            val loadedPreset = loadedSettings.brandPresets.single()
            assertFalse(loadedPreset.stripExportMetadata)
            assertEquals(0.96f, loadedPreset.clipAudioPitch, 0.001f)
            assertTrue(loadedPreset.clipPitchAutoVary)
            assertEquals(1.05f, loadedPreset.clipPlaybackSpeed, 0.001f)
            assertTrue(loadedPreset.clipAntiMusicEq)
            assertTrue(loadedPreset.visualShieldEnabled)
        }
    }

    private fun rmsOf(pcm: ShortArray): Double {
        if (pcm.isEmpty()) return 0.0
        var sum = 0.0
        for (s in pcm) {
            val n = s.toDouble() / 32767.0
            sum += n * n
        }
        return sqrt(sum / pcm.size)
    }
}
