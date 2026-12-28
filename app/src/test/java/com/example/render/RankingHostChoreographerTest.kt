package com.example.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.test.core.app.ApplicationProvider
import com.example.audio.FreesoundSfxRepository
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RankingHostChoreographerTest {

    @Test
    fun legacyRankingJsonDefaultsAreBackwardCompatibleAndOptionalFieldsRoundTrip() {
        val legacyJson = """
            {
              "mode": "ranking",
              "title_line1": "Funniest",
              "title_line2": "Moments",
              "items": [
                { "slot": 1, "label": "Moment 1", "clip_start": 0.0, "clip_end": 3.5 }
              ]
            }
        """.trimIndent()

        val legacyParsed = RhymeJsonParser.parseJson(legacyJson) as JsonImportResult.Success
        val legacy = legacyParsed.projects.first()
        assertTrue(legacy.showCommentaryCaptions)
        assertFalse(legacy.hostMascotEnabled)
        assertFalse(legacy.heavyEditPolish)
        assertEquals(HostArchetype.REAPER_ILLUMINATI, legacy.hostArchetype)
        assertNull(legacy.hostTheme)
        assertNull(legacy.hostStage)
        assertNull(legacy.rankingItems.first().mascotAction)
        assertNull(legacy.rankingItems.first().mascotActionPunchline)
        assertNull(legacy.rankingItems.first().mascotAccessory)
        assertTrue(legacy.rankingItems.first().highlightBeatSec < 0f)

        val optInJson = """
            {
              "mode": "ranking",
              "title_line1": "Top Fails",
              "title_line2": "2026",
              "host_mascot_enabled": true,
              "host_archetype": "pharaoh_anubis",
              "host_theme": "royal_gold",
              "host_stage": "portal_vortex",
              "heavy_edit_polish": true,
              "items": [
                {
                  "slot": 1,
                  "label": "Gate Crash",
                  "clip_start": 0.0,
                  "clip_end": 4.0,
                  "mascot_action": "sip_mug",
                  "mascot_action_punchline": "rip_tombstone",
                  "mascot_accessory": "gold_crown",
                  "highlight_beat_sec": 2.15
                }
              ]
            }
        """.trimIndent()

        val optInParsed = RhymeJsonParser.parseJson(optInJson) as JsonImportResult.Success
        val project = optInParsed.projects.first()
        assertTrue(project.hostMascotEnabled)
        assertTrue(project.heavyEditPolish)
        assertEquals(HostArchetype.PHARAOH_ANUBIS, project.hostArchetype)
        assertEquals(HostTheme.ROYAL_GOLD, project.hostTheme)
        assertEquals(HostStage.PORTAL_VORTEX, project.hostStage)
        val item = project.rankingItems.first()
        assertEquals(HostAction.SIP_MUG, item.mascotAction)
        assertEquals(HostAction.RIP_TOMBSTONE, item.mascotActionPunchline)
        assertEquals(HostAccessory.GOLD_CROWN, item.mascotAccessory)
        assertEquals(2.15f, item.highlightBeatSec, 0.01f)

        val roundTripped = RhymeJsonParser.parseJson(RhymeJsonParser.toPrettyJson(project)) as JsonImportResult.Success
        val rt = roundTripped.projects.first()
        assertEquals(project.hostMascotEnabled, rt.hostMascotEnabled)
        assertEquals(project.hostArchetype, rt.hostArchetype)
        assertEquals(project.hostTheme, rt.hostTheme)
        assertEquals(project.hostStage, rt.hostStage)
        assertEquals(project.heavyEditPolish, rt.heavyEditPolish)
        assertEquals(item.mascotAction, rt.rankingItems.first().mascotAction)
        assertEquals(item.mascotActionPunchline, rt.rankingItems.first().mascotActionPunchline)
        assertEquals(item.mascotAccessory, rt.rankingItems.first().mascotAccessory)
        assertEquals(2.15f, rt.rankingItems.first().highlightBeatSec, 0.01f)
    }

    @Test
    fun allFiveHostArchetypesAndHeavyEditPersistInBrandPresets() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = StudioPreferencesRepository(context)

        val presets = HostArchetype.entries.mapIndexed { idx, archetype ->
            BrandPreset(
                id = "preset_${archetype.jsonValue}",
                name = "Host ${archetype.label}",
                watermark = "@Channel$idx",
                fontScale = 1.0f,
                cardTheme = CardTheme.DARK,
                bitrate = ExportBitrate.MBPS_12,
                hostMascotEnabled = true,
                hostArchetype = archetype,
                hostTheme = HostTheme.entries[idx % HostTheme.entries.size],
                hostStage = HostStage.entries[idx % HostStage.entries.size],
                heavyEditPolish = (idx % 2 == 0)
            )
        }

        repo.saveBrandPresets(presets)
        val loaded = repo.settingsFlow.first().brandPresets

        assertEquals(6, loaded.size)
        assertTrue(loaded.any { it.hostArchetype == HostArchetype.DONUT_MAN })
        HostArchetype.entries.forEachIndexed { idx, archetype ->
            val p = loaded[idx]
            assertTrue(p.hostMascotEnabled)
            assertEquals(archetype, p.hostArchetype)
            assertEquals(HostTheme.entries[idx % HostTheme.entries.size], p.hostTheme)
            assertEquals(HostStage.entries[idx % HostStage.entries.size], p.hostStage)
            assertEquals(idx % 2 == 0, p.heavyEditPolish)
        }
    }

    @Test
    fun choreographerIsDeterministicVariesByTitleAndPreventsBackToBackRepeatsAcrossSevenClips() {
        val sevenItems = listOf(
            RankingItem(rank = 7, label = "Opening Roast", commentary = "Wait till you see this opener", clipStartMs = 0L, clipEndMs = 3500L),
            RankingItem(rank = 6, label = "DIY Chainsaw Polish", commentary = "Mechanic tries crazy gate fix", clipStartMs = 0L, clipEndMs = 4000L),
            RankingItem(rank = 5, label = "Glitch in Mirror?", commentary = "Why did the reflection freeze?", clipStartMs = 0L, clipEndMs = 3800L),
            RankingItem(rank = 4, label = "Epic Fail Crash 💀", commentary = "Total disaster RIP", clipStartMs = 0L, clipEndMs = 4200L),
            RankingItem(rank = 3, label = "Weird Secret Glitch", commentary = "Hidden matrix error", clipStartMs = 0L, clipEndMs = 3600L, impactFx = RankingImpactFx.MICRO_SHAKE),
            RankingItem(rank = 2, label = "Another Wreck 😭", commentary = "Huge miss at the finish", clipStartMs = 0L, clipEndMs = 3900L),
            RankingItem(rank = 1, label = "#1 Goat Save", commentary = "Unbelievable 10 out of 10!", clipStartMs = 0L, clipEndMs = 4500L, highlightBeatSec = 2.4f)
        )

        val projA1 = RhymeProject(
            mode = ProjectMode.RANKING,
            rankingTitleLine1 = "Wildest Internet",
            rankingTitleLine2 = "Moments Ever",
            hostMascotEnabled = true,
            heavyEditPolish = true,
            rankingItems = sevenItems
        )
        val projA2 = projA1.copy()

        val slotsA = RankingTimelineHelper.buildTimeline(projA1)
        val epA1 = RankingHostChoreographer.planEpisode(projA1, slotsA)
        val epA2 = RankingHostChoreographer.planEpisode(projA2, slotsA)

        // Determinism check
        assertEquals(epA1, epA2)
        assertEquals(7, epA1.clips.size)

        // Zero back-to-back repeats across all 7 clips
        for (i in 0 until epA1.clips.size) {
            val cur = epA1.clips[i]
            assertNotEquals("Clip $i setup must differ from punchline", cur.setupAction, cur.punchlineAction)
            if (i + 1 < epA1.clips.size) {
                val next = epA1.clips[i + 1]
                assertNotEquals("Back-to-back setup repeat at $i -> ${i + 1}", cur.setupAction, next.setupAction)
                assertNotEquals("Back-to-back punchline repeat at $i -> ${i + 1}", cur.punchlineAction, next.punchlineAction)
                assertNotEquals("Back-to-back accessory repeat at $i -> ${i + 1}", cur.accessory, next.accessory)
            }
        }

        // Camera profile variety across 7 clips
        assertTrue(epA1.clips.map { it.cameraMotion }.toSet().size >= 2)

        // Auto theme/stage varies across distinct episode titles
        val distinctPairs = listOf(
            "Wildest Internet" to "Moments Ever",
            "Funniest Football" to "Bloopers",
            "Top Scary" to "Glitches",
            "Crazy DIY" to "Inventions"
        ).map { (l1, l2) ->
            val p = projA1.copy(rankingTitleLine1 = l1, rankingTitleLine2 = l2)
            RankingHostChoreographer.resolveTheme(p) to RankingHostChoreographer.resolveStage(p)
        }.toSet()
        assertTrue("Expected distinct auto themes/stages across titles, got $distinctPairs", distinctPairs.size >= 2)
    }

    @Test
    fun ttsLipSyncRmsAndBounceScaleStayStrictlyBounded() {
        // Out-of-bounds timings return 0f
        assertEquals(0f, RankingHostChoreographer.computeTtsLipSyncRms(listOf(0.5f, 0.8f), -10L, 1000L, 0), 0.0001f)
        assertEquals(0f, RankingHostChoreographer.computeTtsLipSyncRms(listOf(0.5f, 0.8f), 1000L, 1000L, 0), 0.0001f)
        assertEquals(0f, RankingHostChoreographer.computeTtsLipSyncRms(listOf(0.5f, 0.8f), 100L, 0L, 0), 0.0001f)

        // Empty envelope fallback stays in [0f, 1f]
        for (ms in 0L..2000L step 75L) {
            val rms = RankingHostChoreographer.computeTtsLipSyncRms(emptyList(), ms, 2000L, 2)
            assertTrue(rms.isFinite() && rms in 0f..1f)
        }

        // Dirty envelope with NaN / negative / >1f values stays strictly clamped
        val dirtyEnv = listOf(-0.5f, Float.NaN, 1.8f, 0.42f, Float.POSITIVE_INFINITY)
        for (ms in 0L..1999L step 50L) {
            val rms = RankingHostChoreographer.computeTtsLipSyncRms(dirtyEnv, ms, 2000L, 0)
            assertTrue("Expected finite RMS in 0..1, got $rms", rms.isFinite() && rms in 0f..1f)
            val bounce = RankingHostChoreographer.computeBounceScale(rms)
            assertTrue("Expected bounce in 1.0..1.05, got $bounce", bounce.isFinite() && bounce in 1.0f..1.05f)
        }

        // Bounce bounds on extreme inputs
        assertEquals(1.0f, RankingHostChoreographer.computeBounceScale(Float.NaN), 0.0001f)
        assertEquals(1.0f, RankingHostChoreographer.computeBounceScale(-3f), 0.0001f)
        assertEquals(1.05f, RankingHostChoreographer.computeBounceScale(5f), 0.0001f)
    }

    @Test
    fun viralCutCanvasDrawerRendersAllFiveArchetypesAndHeavyEditWithoutErrors() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val drawer = ViralCutCanvasDrawer(context)

        val baseProject = RhymeProject(
            mode = ProjectMode.RANKING,
            rankingTitleLine1 = "Top 5 Crazy",
            rankingTitleLine2 = "[#FACC15]Plays[/]",
            rankingCenterPopIntro = false,
            hostMascotEnabled = true,
            heavyEditPolish = true,
            rankingItems = listOf(
                RankingItem(
                    rank = 1,
                    label = "Buzzer Beater",
                    clipStartMs = 0L,
                    clipEndMs = 4000L,
                    commentary = "Insane game winner!",
                    commentaryTtsPath = "/cache/fake_tts.mp3",
                    commentaryDurationMs = 2500L,
                    commentaryEnvelope = listOf(0.1f, 0.6f, 0.95f, 0.4f, 0.8f),
                    highlightBeatSec = 1.8f
                )
            )
        )

        HostArchetype.entries.forEach { archetype ->
            val project = baseProject.copy(hostArchetype = archetype)
            val bmp = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(bmp)
                // Draw at setup beat, punchline beat, and with captions hidden
                drawer.draw(canvas, 1080, 1920, 450L, project, clearBottomToTransparent = true)
                drawer.draw(canvas, 1080, 1920, 1850L, project.copy(showCommentaryCaptions = false), clearBottomToTransparent = true)
                val shadow = Shadows.shadowOf(canvas)
                assertTrue("Expected canvas draw calls for ${archetype.name}", shadow.pathPaintHistoryCount > 0)
            } finally {
                bmp.recycle()
            }
        }
    }

    @Test
    fun sideListSlot7StaysStrictlyAboveHostAndTallHeadgearOn1080x1920() {
        val geo7 = RankingLayoutHelper.computeSideListGeometry(
            totalSlots = 7,
            width = 1080,
            height = 1920,
            hostMascotEnabled = true
        )
        val hostBounds = RankingHostDrawer.computeHostOuterBounds(width = 1080, height = 1920)

        assertTrue(
            "Expected slot 7 ink bottom (${geo7.maxSideListInkBottomY}) strictly above host headroom top (${hostBounds.headroomTopY})",
            geo7.maxSideListInkBottomY < hostBounds.headroomTopY
        )
        assertTrue(
            "Expected slot 7 ink bottom (${geo7.maxSideListInkBottomY}) strictly above host stage top (${hostBounds.stageTop})",
            geo7.maxSideListInkBottomY < hostBounds.stageTop
        )
        assertTrue(
            "Expected host stage bottom (${hostBounds.stageBottom}) safely above bottom 20% deadzone (${1920f * 0.80f})",
            hostBounds.stageBottom <= 1920f * 0.80f
        )

        // Render 7-slot Ranking with tall headgear (ANUBIS + TIN_FOIL_HAT / GOLD_CROWN), center_pop_intro, and heavy-edit beat burst
        val context = ApplicationProvider.getApplicationContext<Context>()
        val drawer = ViralCutCanvasDrawer(context)
        val sevenItems = (7 downTo 1).mapIndexed { idx, slotNum ->
            RankingItem(
                rank = slotNum,
                label = "Rank #$slotNum\nTwo Line",
                clipStartMs = 0L,
                clipEndMs = 3500L,
                mascotAccessory = if (idx % 2 == 0) HostAccessory.TIN_FOIL_HAT else HostAccessory.GOLD_CROWN,
                highlightBeatSec = 1.5f
            )
        }
        val project = RhymeProject(
            mode = ProjectMode.RANKING,
            rankingTotalSlots = 7,
            rankingCenterPopIntro = true,
            hostMascotEnabled = true,
            hostArchetype = HostArchetype.PHARAOH_ANUBIS,
            heavyEditPolish = true,
            rankingItems = sevenItems
        )
        val bmp = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bmp)
            drawer.draw(canvas, 1080, 1920, 1_550L, project, clearBottomToTransparent = true)
            assertTrue(Shadows.shadowOf(canvas).pathPaintHistoryCount > 0)
        } finally {
            bmp.recycle()
        }
    }

    @Test
    fun proceduralTensionRiserSynthesisProducesFiniteBoundedPcm() {
        val pcm = FreesoundSfxRepository.synthesizeCuePcm16("TENSION_RISER", sampleRate = 44100)
        assertTrue("Expected non-empty riser PCM buffer", pcm.size > 20_000)

        var maxAbsNorm = 0f
        var sumSq = 0.0
        for (s in pcm) {
            val norm = s.toFloat() / 32767f
            assertTrue("Expected finite normalized sample, got $norm", norm.isFinite())
            assertTrue("Expected sample in -1f..1f, got $norm", norm in -1f..1f)
            val absVal = kotlin.math.abs(norm)
            if (absVal > maxAbsNorm) maxAbsNorm = absVal
            sumSq += (norm * norm)
        }
        val rms = kotlin.math.sqrt(sumSq / pcm.size)
        assertTrue("Expected audible riser swell energy, got rms=$rms, peak=$maxAbsNorm", rms > 0.04 && maxAbsNorm > 0.25f)
        // Crisp tail fade near zero at the very end to avoid clicks
        assertTrue("Expected quiet tail fade, got last sample=${pcm.last()}", kotlin.math.abs(pcm.last().toInt()) < 400)
    }

    @Test
    fun donutManJsonParsesPersistsInBrandPresetsAndPassesChoreographer() {
        val donutJson = """
            {
              "mode": "ranking",
              "title_line1": "Funniest",
              "title_line2": "Fails",
              "host_mascot_enabled": true,
              "host_archetype": "donut_man",
              "host_theme": "signature",
              "host_stage": "shadow_floating",
              "heavy_edit_polish": true,
              "items": [
                { "slot": 7, "label": "Glazed Slip", "clip_start": 0.0, "clip_end": 3.0, "mascot_action": "signature_weapon_spin", "mascot_accessory": "gold_crown" },
                { "slot": 6, "label": "Sprinkle Crash", "clip_start": 0.0, "clip_end": 3.0 },
                { "slot": 5, "label": "Frosting Drop", "clip_start": 0.0, "clip_end": 3.0 },
                { "slot": 4, "label": "Baker Spin", "clip_start": 0.0, "clip_end": 3.0 },
                { "slot": 3, "label": "Donut Dunk", "clip_start": 0.0, "clip_end": 3.0 },
                { "slot": 2, "label": "Sugar Rush", "clip_start": 0.0, "clip_end": 3.0 },
                { "slot": 1, "label": "Rolling Pin #1", "clip_start": 0.0, "clip_end": 3.5, "highlight_beat_sec": 1.6 }
              ]
            }
        """.trimIndent()

        val parsed = RhymeJsonParser.parseJson(donutJson) as JsonImportResult.Success
        val project = parsed.projects.first()
        assertEquals(HostArchetype.DONUT_MAN, project.hostArchetype)
        assertEquals("donut_man", project.hostArchetype.jsonValue)
        assertEquals("Donut Man", project.hostArchetype.label)
        assertEquals("Rolling Pin", project.hostArchetype.signaturePropLabel)
        assertTrue(project.hostMascotEnabled)

        val roundTrip = RhymeJsonParser.parseJson(RhymeJsonParser.toPrettyJson(project)) as JsonImportResult.Success
        assertEquals(HostArchetype.DONUT_MAN, roundTrip.projects.first().hostArchetype)

        val slots = RankingTimelineHelper.buildTimeline(project)
        val ep1 = RankingHostChoreographer.planEpisode(project, slots)
        val ep2 = RankingHostChoreographer.planEpisode(project.copy(), slots)
        assertEquals(ep1, ep2)
        assertEquals(7, ep1.clips.size)
        for (i in 0 until ep1.clips.size - 1) {
            assertNotEquals(ep1.clips[i].setupAction, ep1.clips[i + 1].setupAction)
            assertNotEquals(ep1.clips[i].punchlineAction, ep1.clips[i + 1].punchlineAction)
            assertNotEquals(ep1.clips[i].accessory, ep1.clips[i + 1].accessory)
        }
    }

    @Test
    fun donutManWithTallHeadgearClearsSideListSlot7AcrossAllThemesAndActions() {
        val geo7 = RankingLayoutHelper.computeSideListGeometry(
            totalSlots = 7,
            width = 1080,
            height = 1920,
            hostMascotEnabled = true
        )
        val hostBounds = RankingHostDrawer.computeHostOuterBounds(width = 1080, height = 1920)
        assertTrue(
            "Expected slot 7 ink bottom (${geo7.maxSideListInkBottomY}) strictly above host headroom top (${hostBounds.headroomTopY})",
            geo7.maxSideListInkBottomY < hostBounds.headroomTopY
        )

        val context = ApplicationProvider.getApplicationContext<Context>()
        val drawer = ViralCutCanvasDrawer(context)
        val sevenItems = (7 downTo 1).mapIndexed { idx, slotNum ->
            RankingItem(
                rank = slotNum,
                label = "Donut #$slotNum",
                clipStartMs = 0L,
                clipEndMs = 3500L,
                commentary = "Check out this glazed masterpiece!",
                commentaryTtsPath = "/cache/donut_tts.mp3",
                commentaryDurationMs = 2400L,
                commentaryEnvelope = listOf(0.2f, 0.85f, 0.95f, 0.55f, 0.9f),
                mascotAction = HostAction.SIGNATURE_WEAPON_SPIN,
                mascotActionPunchline = HostAction.entries[idx % HostAction.entries.size],
                mascotAccessory = if (idx % 2 == 0) HostAccessory.GOLD_CROWN else HostAccessory.TIN_FOIL_HAT,
                highlightBeatSec = 1.4f
            )
        }

        HostTheme.entries.forEach { theme ->
            HostStage.entries.forEach { stage ->
                val project = RhymeProject(
                    mode = ProjectMode.RANKING,
                    rankingTotalSlots = 7,
                    rankingTitleLine1 = "Sweetest",
                    rankingTitleLine2 = "Clips",
                    hostMascotEnabled = true,
                    hostArchetype = HostArchetype.DONUT_MAN,
                    hostTheme = theme,
                    hostStage = stage,
                    heavyEditPolish = true,
                    rankingItems = sevenItems
                )
                val bmp = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
                try {
                    val canvas = Canvas(bmp)
                    // Draw during active TTS lip-sync + signature rolling pin spin
                    drawer.draw(canvas, 1080, 1920, 650L, project, clearBottomToTransparent = true)
                    // Draw during punchline beat burst
                    drawer.draw(canvas, 1080, 1920, 1450L, project, clearBottomToTransparent = true)
                    assertTrue(
                        "Expected draw calls for DONUT_MAN theme=${theme.name} stage=${stage.name}",
                        Shadows.shadowOf(canvas).pathPaintHistoryCount > 0
                    )
                } finally {
                    bmp.recycle()
                }
            }
        }
    }
}
