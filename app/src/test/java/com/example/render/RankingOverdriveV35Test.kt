package com.example.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.test.core.app.ApplicationProvider
import com.example.audio.RankingProceduralBgm
import com.example.data.StudioPreferencesRepository
import com.example.model.BrandPreset
import com.example.model.CardTheme
import com.example.model.ExportBitrate
import com.example.model.ProjectMode
import com.example.model.RankingImpactFx
import com.example.model.RankingItem
import com.example.model.RhymeProject
import com.example.parser.JsonImportResult
import com.example.parser.RhymeJsonParser
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RankingOverdriveV35Test {

    private fun buildSevenClips(): List<RankingItem> = listOf(
        RankingItem(rank = 7, label = "Opening Roast", commentary = "Wait till you see this opener", clipStartMs = 0L, clipEndMs = 3500L),
        RankingItem(rank = 6, label = "DIY Fail", commentary = "Mechanic tries crazy gate fix", clipStartMs = 0L, clipEndMs = 4000L),
        RankingItem(rank = 5, label = "Glitch Mirror", commentary = "Why did the reflection freeze?", clipStartMs = 0L, clipEndMs = 3800L),
        RankingItem(rank = 4, label = "Epic Crash", commentary = "Total disaster RIP", clipStartMs = 0L, clipEndMs = 4200L),
        RankingItem(rank = 3, label = "Matrix Glitch", commentary = "Hidden error bro", clipStartMs = 0L, clipEndMs = 3600L, impactFx = RankingImpactFx.MICRO_SHAKE),
        RankingItem(rank = 2, label = "Huge Miss", commentary = "No way nope!", clipStartMs = 0L, clipEndMs = 3900L),
        RankingItem(rank = 1, label = "#1 Goat Save", commentary = "Peak 10 out of 10!", clipStartMs = 0L, clipEndMs = 4500L, highlightBeatSec = 2.4f)
    )

    @Test
    fun timelinePlanMatchesLegacyExactlyWhenV35DisabledAndPlansTeaserAndFreezeWhenEnabled() {
        val items = buildSevenClips()
        val legacyProject = RhymeProject(
            mode = ProjectMode.RANKING,
            rankingTitleLine1 = "Wildest Internet",
            rankingTitleLine2 = "Moments Ever",
            rankingFlashMs = 180,
            autoTeaserEnabled = false,
            freezeSpotlightEnabled = false,
            rankingItems = items
        )

        val legacySlots = RankingTimelineHelper.buildTimeline(legacyProject)
        val planOff = RankingTimelinePlan.build(legacyProject)
        assertNull(planOff.teaserSegment)
        assertEquals(legacySlots.size, planOff.slots.size)
        for (i in legacySlots.indices) {
            assertEquals(legacySlots[i].slotStartMs, planOff.slots[i].slotStartMs)
            assertEquals(legacySlots[i].slotEndMs, planOff.slots[i].slotEndMs)
            assertFalse(planOff.slots[i].hasFreezeHold)
        }
        assertEquals(legacySlots.last().slotEndMs, planOff.totalDurationMs)

        val overdriveProject = legacyProject.copy(
            autoTeaserEnabled = true,
            freezeSpotlightEnabled = true,
            cardTakeoverEnabled = true
        )
        val planOn = RankingTimelinePlan.build(overdriveProject)
        val teaser = planOn.teaserSegment
        assertNotNull(teaser)
        assertEquals(RankingSegmentType.TEASER_FLASH, teaser!!.type)
        assertEquals(0L, teaser.outputStartMs)
        assertEquals(RankingTimelinePlan.TEASER_DURATION_MS, teaser.durationMs)
        assertEquals(teaser.outputEndMs, planOn.slots.first().flashStartMs)

        val freezeSlots = planOn.slots.filter { it.hasFreezeHold }
        assertTrue("Expected 1-2 freeze slots, got ${freezeSlots.size}", freezeSlots.size in 1..2)
        freezeSlots.forEach { slot ->
            assertTrue(
                "Expected freeze duration in 950..1150ms, got ${slot.freezeHoldDurationMs}",
                slot.freezeHoldDurationMs in 950L..1150L
            )
            // Verify source clip elapsed pauses cleanly across freeze window and resumes linearly
            val beforeFreeze = RankingTimelinePlan.mapOutputMsToSourceClipElapsedMs(slot, slot.freezeOutputStartMs - 50L)
            val atFreezeStart = RankingTimelinePlan.mapOutputMsToSourceClipElapsedMs(slot, slot.freezeOutputStartMs)
            val midFreeze = RankingTimelinePlan.mapOutputMsToSourceClipElapsedMs(slot, slot.freezeOutputStartMs + 400L)
            val afterFreeze = RankingTimelinePlan.mapOutputMsToSourceClipElapsedMs(slot, slot.freezeOutputEndMs + 100L)
            assertTrue(beforeFreeze < atFreezeStart)
            assertEquals(slot.freezeSourceRelMs, atFreezeStart)
            assertEquals(slot.freezeSourceRelMs, midFreeze)
            assertEquals(slot.freezeSourceRelMs + 100L, afterFreeze)
        }

        val expectedExtraMs = teaser.durationMs + freezeSlots.sumOf { it.freezeHoldDurationMs }
        assertEquals(planOff.totalDurationMs + expectedExtraMs, planOn.totalDurationMs)
    }

    @Test
    fun allRoamAnchorsStayInsideSafeZonesAcrossNonTakeoverScaleTiersOn1080x1920() {
        val geo7 = RankingLayoutHelper.computeSideListGeometry(
            totalSlots = 7,
            width = 1080,
            height = 1920,
            hostMascotEnabled = true
        )
        val nonTakeoverAnchors = RankingHostChoreographer.SAFE_ROAM_ANCHORS
        val nonTakeoverTiers = listOf(
            HostScaleTier.WATCH,
            HostScaleTier.ROAST,
            HostScaleTier.PUNCHLINE_POP,
            HostScaleTier.CLIMAX_HERO
        )

        nonTakeoverAnchors.forEach { anchor ->
            nonTakeoverTiers.forEach { tier ->
                val bounds = RankingHostDrawer.computeRoamOuterBounds(
                    width = 1080,
                    height = 1920,
                    centerXNorm = anchor.centerXNorm,
                    centerYNorm = anchor.centerYNorm,
                    roamScale = tier.multiplier,
                    isTakeover = false,
                    sideListBottomY = geo7.maxSideListInkBottomY
                )
                assertTrue(
                    "Anchor $anchor tier $tier violated right rail: ${bounds.stageRight}",
                    bounds.stageRight <= 925f
                )
                assertTrue(
                    "Anchor $anchor tier $tier violated top header clearance: ${bounds.headroomTopY}",
                    bounds.headroomTopY >= 368f
                )
                assertTrue(
                    "Anchor $anchor tier $tier violated bottom deadzone: ${bounds.stageBottom}",
                    bounds.stageBottom <= 1520f
                )
                if (bounds.stageLeft < 540f) {
                    assertTrue(
                        "Left-half anchor $anchor tier $tier overlapped side_list slot 7 (${geo7.maxSideListInkBottomY} vs ${bounds.headroomTopY})",
                        bounds.headroomTopY >= geo7.maxSideListInkBottomY
                    )
                }
            }
        }
    }

    @Test
    fun choreographerPreventsBackToBackRepeatsForAnchorsTransitionsAndStampsAcrossSevenClips() {
        val project = RhymeProject(
            mode = ProjectMode.RANKING,
            rankingTitleLine1 = "Wildest Fails",
            rankingTitleLine2 = "V3.5 Overdrive",
            hostMascotEnabled = true,
            heavyEditPolish = true,
            hostRoamingEnabled = true,
            autoTeaserEnabled = true,
            freezeSpotlightEnabled = true,
            cardTakeoverEnabled = true,
            rankingItems = buildSevenClips()
        )
        val slots = RankingTimelinePlan.build(project).slots
        val ep1 = RankingHostChoreographer.planEpisode(project, slots)
        val ep2 = RankingHostChoreographer.planEpisode(project.copy(), slots)
        assertEquals(ep1, ep2)
        assertEquals(7, ep1.clips.size)

        for (i in ep1.clips.indices) {
            val cur = ep1.clips[i]
            assertEquals("Clip $i must hold single corner anchor for in-place punchline pop", cur.setupAnchor, cur.punchlineAnchor)
            if (i + 1 < ep1.clips.size) {
                val next = ep1.clips[i + 1]
                assertNotEquals("Back-to-back setup anchor repeat at $i", cur.setupAnchor, next.setupAnchor)
                assertNotEquals("Back-to-back punchline anchor repeat at $i", cur.punchlineAnchor, next.punchlineAnchor)
                assertNotEquals("Back-to-back cut transition repeat at $i", cur.cutTransition, next.cutTransition)
                assertNotEquals("Back-to-back kinetic stamp repeat at $i", cur.kineticStamp, next.kineticStamp)
            }
        }
    }

    @Test
    fun streamingProceduralBgmFoleyAndVocalChainDspProduceFiniteBoundedSignalEnergy() {
        val buf = ShortArray(RankingProceduralBgm.STREAM_CHUNK_FRAMES * RankingProceduralBgm.CHANNELS)
        RankingProceduralBgm.generateChunkStereoPcm16(
            startFrame = 0L,
            frames = RankingProceduralBgm.STREAM_CHUNK_FRAMES,
            outStereoBuf = buf,
            seed = 1337
        )
        var bgmSumSq = 0.0
        for (s in buf) {
            val n = s.toDouble() / 32767.0
            assertTrue(n.isFinite() && n in -1.0..1.0)
            bgmSumSq += n * n
        }
        val bgmRms = sqrt(bgmSumSq / buf.size)
        assertTrue("Expected audible procedural BGM energy, got rms=$bgmRms", bgmRms > 0.02)

        // Determinism across chunk boundaries
        val chunkA = ShortArray(2048 * 2)
        val chunkB = ShortArray(2048 * 2)
        RankingProceduralBgm.generateChunkStereoPcm16(4096L, 2048, chunkA, seed = 42, bpm = 112f)
        RankingProceduralBgm.generateChunkStereoPcm16(4096L, 2048, chunkB, seed = 42, bpm = 112f)
        assertTrue(chunkA.contentEquals(chunkB))

        // Micro-foley cues
        listOf(
            RankingProceduralBgm.synthesizeRoamWhoosh48kStereo(),
            RankingProceduralBgm.synthesizePunchlinePop48kStereo(),
            RankingProceduralBgm.synthesizeFreezeStop48kStereo()
        ).forEach { pcm ->
            assertTrue(pcm.isNotEmpty())
            var peak = 0
            for (s in pcm) {
                val a = abs(s.toInt())
                if (a > peak) peak = a
            }
            assertTrue("Expected audible foley peak, got $peak", peak > 2_000)
        }

        // Vocal Chain DSP preserves signal cleanly without NaNs or runaway gain
        val dsp = RankingProceduralBgm.RankingVocalChainDsp(48_000)
        val vocalFrames = 4_000
        val vocalBuf = ShortArray(vocalFrames * 2)
        for (f in 0 until vocalFrames) {
            val v = (sin(2.0 * PI * 3000.0 * f / 48_000.0) * 14_000.0).toInt().toShort()
            vocalBuf[f * 2] = v
            vocalBuf[f * 2 + 1] = v
        }
        dsp.processStereoShortsInPlace(vocalBuf, vocalFrames)
        var maxOut = 0
        for (s in vocalBuf) {
            val a = abs(s.toInt())
            if (a > maxOut) maxOut = a
        }
        assertTrue("Expected processed vocal energy within limiter bounds, got maxOut=$maxOut", maxOut in 10_000..32_767)
    }

    @Test
    fun v35JsonBackwardCompatBrandPresetsAndOverdriveRenderParityWorkCleanly() = runBlocking {
        // 1. Legacy JSON omits all V3.5 flags -> defaults strictly false / NONE
        val legacyJson = """
            {
              "mode": "ranking",
              "title_line1": "Classic",
              "title_line2": "Ranking",
              "items": [{ "slot": 1, "label": "Item 1", "clip_start": 0.0, "clip_end": 3.0 }]
            }
        """.trimIndent()
        val legacy = (RhymeJsonParser.parseJson(legacyJson) as JsonImportResult.Success).projects.first()
        assertTrue(legacy.showCommentaryCaptions)
        assertFalse(legacy.hostRoamingEnabled)
        assertFalse(legacy.autoTeaserEnabled)
        assertFalse(legacy.freezeSpotlightEnabled)
        assertFalse(legacy.cardTakeoverEnabled)
        assertEquals(ViewportTexture.NONE, legacy.viewportTexture)
        assertFalse(legacy.autoProceduralBgm)

        // 2. Opt-in V3.5 JSON round-trips cleanly
        val v35Json = """
            {
              "mode": "ranking",
              "title_line1": "Overdrive",
              "title_line2": "Test",
              "host_mascot_enabled": true,
              "host_archetype": "donut_man",
              "heavy_edit_polish": true,
              "host_roaming_enabled": true,
              "auto_teaser_enabled": true,
              "freeze_spotlight_enabled": true,
              "card_takeover_enabled": true,
              "viewport_texture": "floating_embers",
              "auto_procedural_bgm": true,
              "items": [
                { "slot": 2, "label": "Setup", "clip_start": 0.0, "clip_end": 3.2 },
                { "slot": 1, "label": "Climax", "clip_start": 0.0, "clip_end": 3.8, "highlight_beat_sec": 2.0 }
              ]
            }
        """.trimIndent()
        val v35 = (RhymeJsonParser.parseJson(v35Json) as JsonImportResult.Success).projects.first()
        assertTrue(v35.hostRoamingEnabled)
        assertTrue(v35.autoTeaserEnabled)
        assertTrue(v35.freezeSpotlightEnabled)
        assertTrue(v35.cardTakeoverEnabled)
        assertEquals(ViewportTexture.FLOATING_EMBERS, v35.viewportTexture)
        assertTrue(v35.autoProceduralBgm)

        val roundTripped = (RhymeJsonParser.parseJson(RhymeJsonParser.toPrettyJson(v35)) as JsonImportResult.Success).projects.first()
        assertEquals(v35.hostRoamingEnabled, roundTripped.hostRoamingEnabled)
        assertEquals(v35.autoTeaserEnabled, roundTripped.autoTeaserEnabled)
        assertEquals(v35.freezeSpotlightEnabled, roundTripped.freezeSpotlightEnabled)
        assertEquals(v35.cardTakeoverEnabled, roundTripped.cardTakeoverEnabled)
        assertEquals(v35.viewportTexture, roundTripped.viewportTexture)
        assertEquals(v35.autoProceduralBgm, roundTripped.autoProceduralBgm)

        // 3. BrandPreset DataStore persistence round-trip
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = StudioPreferencesRepository(context)
        repo.saveBrandPresets(
            listOf(
                BrandPreset(
                    id = "v35_test",
                    name = "V3.5 Overdrive",
                    watermark = "@Overdrive",
                    fontScale = 1.0f,
                    cardTheme = CardTheme.DARK,
                    bitrate = ExportBitrate.MBPS_12,
                    hostMascotEnabled = true,
                    hostArchetype = HostArchetype.DONUT_MAN,
                    heavyEditPolish = true,
                    hostRoamingEnabled = true,
                    autoTeaserEnabled = true,
                    freezeSpotlightEnabled = true,
                    cardTakeoverEnabled = true,
                    viewportTexture = ViewportTexture.CYBER_SCANLINES,
                    autoProceduralBgm = true
                )
            )
        )
        val loaded = repo.settingsFlow.first().brandPresets.first()
        assertTrue(loaded.hostRoamingEnabled)
        assertTrue(loaded.autoTeaserEnabled)
        assertTrue(loaded.freezeSpotlightEnabled)
        assertTrue(loaded.cardTakeoverEnabled)
        assertEquals(ViewportTexture.CYBER_SCANLINES, loaded.viewportTexture)
        assertTrue(loaded.autoProceduralBgm)

        // 4. Canvas drawer renders teaser, freeze hold, roaming & takeover without errors
        val drawer = ViralCutCanvasDrawer(context)
        val plan = RankingTimelinePlan.build(v35)
        val bmp = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bmp)
            drawer.draw(canvas, 1080, 1920, 350L, v35, clearBottomToTransparent = true)
            val freezeSlot = plan.slots.first { it.hasFreezeHold }
            drawer.draw(canvas, 1080, 1920, freezeSlot.freezeOutputStartMs + 250L, v35, clearBottomToTransparent = true)
            drawer.draw(canvas, 1080, 1920, freezeSlot.freezeOutputStartMs + 250L, v35.copy(showCommentaryCaptions = false), clearBottomToTransparent = true)
            assertTrue(Shadows.shadowOf(canvas).pathPaintHistoryCount > 0)
        } finally {
            bmp.recycle()
        }
    }
}
