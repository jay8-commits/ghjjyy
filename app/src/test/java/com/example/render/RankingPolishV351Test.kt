package com.example.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.MediaMetadataRetriever
import androidx.test.core.app.ApplicationProvider
import com.example.audio.OfflineAudioPreMixer
import com.example.audio.RankingProceduralBgm
import com.example.export.ViralCutTransformerExporter
import com.example.model.ProjectMode
import com.example.model.RankingImpactFx
import com.example.model.RankingItem
import com.example.model.RankingSfxEvent
import com.example.model.RankingStyle
import com.example.model.RhymeProject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.sqrt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RankingPolishV351Test {

    @Test
    fun freezeTimestampMathAndOptionClosestExtractionPriority() {
        val highlightItem = RankingItem(
            rank = 2,
            label = "Big Crash",
            clipStartMs = 12_500L,
            clipEndMs = 16_500L,
            highlightBeatSec = 2.15f
        )
        assertEquals(2_150L, RankingTimelinePlan.resolveFreezeLocalMs(highlightItem, sfxVolume = 0.8f))

        val sfxAnchoredItem = RankingItem(
            rank = 3,
            label = "Late Whiff",
            clipStartMs = 5_000L,
            clipEndMs = 9_000L,
            highlightBeatSec = -1f,
            sfxEvents = listOf(RankingSfxEvent(offsetSec = 1.6f, sfxCue = "BOOM"))
        )
        assertEquals(1_600L, RankingTimelinePlan.resolveFreezeLocalMs(sfxAnchoredItem, sfxVolume = 0.8f))

        val clampItem = RankingItem(
            rank = 4,
            label = "Edge Hit",
            clipStartMs = 0L,
            clipEndMs = 1_500L,
            highlightBeatSec = 1.48f
        )
        assertEquals(1_150L, RankingTimelinePlan.resolveFreezeLocalMs(clampItem, sfxVolume = 0.8f))

        assertEquals(14_650_000L, ViralCutTransformerExporter.computeFreezeFrameTimestampUs(12_500L, 2_150L))

        val requestedOptions = mutableListOf<Int>()
        val closestBmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        val syncBmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        try {
            val chosen = ViralCutTransformerExporter.extractFreezeBitmapWithClosestPriority(
                timeUs = 14_650_000L,
                getFrameWithOption = { _, option ->
                    requestedOptions += option
                    if (option == MediaMetadataRetriever.OPTION_CLOSEST) closestBmp else syncBmp
                }
            )
            assertEquals(listOf(MediaMetadataRetriever.OPTION_CLOSEST), requestedOptions)
            assertTrue(chosen === closestBmp)

            // Fallback order when OPTION_CLOSEST fails: scaled CLOSEST -> OPTION_CLOSEST_SYNC
            requestedOptions.clear()
            var scaledClosestCalled = false
            val fallbackChosen = ViralCutTransformerExporter.extractFreezeBitmapWithClosestPriority(
                timeUs = 14_650_000L,
                getFrameWithOption = { _, option ->
                    requestedOptions += option
                    if (option == MediaMetadataRetriever.OPTION_CLOSEST_SYNC) syncBmp else null
                },
                getScaledClosest = { _, option, w, h ->
                    assertEquals(MediaMetadataRetriever.OPTION_CLOSEST, option)
                    assertEquals(1080, w)
                    assertEquals(1920, h)
                    scaledClosestCalled = true
                    null
                }
            )
            assertTrue(scaledClosestCalled)
            assertEquals(
                listOf(MediaMetadataRetriever.OPTION_CLOSEST, MediaMetadataRetriever.OPTION_CLOSEST_SYNC),
                requestedOptions
            )
            assertTrue(fallbackChosen === syncBmp)
        } finally {
            closestBmp.recycle()
            syncBmp.recycle()
        }
    }

    @Test
    fun freezeSpotlightCircleNeverIntersectsDockedHostAcrossAllFreezeSlots() {
        val items = (7 downTo 1).map { rank ->
            RankingItem(
                rank = rank,
                label = "Slot #$rank",
                clipStartMs = 0L,
                clipEndMs = 3_500L,
                highlightBeatSec = 1.7f
            )
        }
        val project = RhymeProject(
            mode = ProjectMode.RANKING,
            rankingTotalSlots = 7,
            rankingTitleLine1 = "Top Crashes",
            rankingTitleLine2 = "2026",
            hostMascotEnabled = true,
            hostRoamingEnabled = true,
            freezeSpotlightEnabled = true,
            heavyEditPolish = true,
            autoTeaserEnabled = true,
            rankingItems = items
        )
        val timeline = RankingTimelinePlan.build(project)
        val episode = RankingHostChoreographer.planEpisode(project, timeline.slots)
        val sideGeo = RankingLayoutHelper.computeSideListGeometry(7, 1080, 1920, hostMascotEnabled = true)
        val spot = RankingHeavyFxDrawer.computeSpotlightCircle(1080, 1920, 350f)
        val freezeSlots = timeline.slots.filter { it.hasFreezeHold }
        assertTrue("Expected at least one freeze slot", freezeSlots.isNotEmpty())

        val state = HostFrameState()
        for (slot in freezeSlots) {
            val probeMs = slot.freezeOutputStartMs + 250L
            RankingHostChoreographer.evaluateFrameInto(project, timeline.slots, episode, probeMs, state)
            assertTrue(state.visible)
            assertTrue(state.inFreezeHold)
            assertFalse("Host takeover must stay off during FREEZE_HOLD", state.takeoverActive)

            val bounds = RankingHostDrawer.computeRoamOuterBounds(
                width = 1080,
                height = 1920,
                centerXNorm = state.roamCenterXNorm,
                centerYNorm = state.roamScale.let { state.roamCenterYNorm },
                roamScale = state.roamScale,
                isTakeover = state.takeoverActive,
                sideListBottomY = sideGeo.maxSideListInkBottomY
            )
            val nearestX = spot.centerX.coerceIn(bounds.stageLeft, bounds.stageRight)
            val nearestY = spot.centerY.coerceIn(bounds.headroomTopY, bounds.stageBottom)
            val dist = hypot((spot.centerX - nearestX).toDouble(), (spot.centerY - nearestY).toDouble())
            assertTrue(
                "Docked host rect [${bounds.stageLeft}..${bounds.stageRight}, ${bounds.headroomTopY}..${bounds.stageBottom}] " +
                    "must not intersect spotlight (${spot.centerX},${spot.centerY} r=${spot.radius}), dist=$dist",
                dist > spot.radius.toDouble()
            )
        }
    }

    @Test
    fun cardTakeoverOnlyFiresOnClip0IntroAndNum1ClimaxAndNeverInFreeze() {
        val items = (5 downTo 1).map { rank ->
            RankingItem(
                rank = rank,
                label = "Rank $rank",
                clipStartMs = 0L,
                clipEndMs = 4_000L,
                highlightBeatSec = 2.0f
            )
        }
        val project = RhymeProject(
            mode = ProjectMode.RANKING,
            rankingTotalSlots = 5,
            cardTakeoverEnabled = true,
            freezeSpotlightEnabled = true,
            heavyEditPolish = true,
            rankingItems = items
        )
        val timeline = RankingTimelinePlan.build(project)
        val slots = timeline.slots

        // Clip 0 (rank 5): active only inside 0..750ms
        val clip0 = slots[0]
        assertTrue(RankingTimelinePlan.isCardTakeoverActive(project, clip0, clip0.clipStartMs + 250L))
        assertFalse(RankingTimelinePlan.isCardTakeoverActive(project, clip0, clip0.clipStartMs + 850L))

        // Mid-rank clips (#4, #3, #2): never active
        for (i in 1 until slots.lastIndex) {
            val mid = slots[i]
            assertFalse(RankingTimelinePlan.isCardTakeoverActive(project, mid, mid.clipStartMs + 150L))
            assertFalse(RankingTimelinePlan.isCardTakeoverActive(project, mid, mid.clipStartMs + 2_200L))
        }

        // #1 clip: disabled during freeze, active on climax after freeze
        val num1 = slots.last()
        assertEquals(1, num1.item.rank)
        assertTrue(num1.hasFreezeHold)
        assertFalse(RankingTimelinePlan.isCardTakeoverActive(project, num1, num1.freezeOutputStartMs + 200L))
        assertTrue(RankingTimelinePlan.isCardTakeoverActive(project, num1, num1.slotEndMs - 250L))
    }

    @Test
    fun sevenClipEpisodeHasZeroAccessoryRepeatsAcrossMultipleSeeds() {
        val titles = listOf(
            "Top Gaming" to "Clutches",
            "Wildest Gym" to "Fails",
            "Crazy Dashcam" to "Saves",
            "Funniest Cat" to "Jumps",
            "Cooking Disasters" to "Live",
            "Unbelievable" to "Referees"
        )
        val items = (7 downTo 1).map { rank ->
            RankingItem(
                rank = rank,
                label = "Clip #$rank",
                clipStartMs = 0L,
                clipEndMs = 3_200L,
                mascotAccessory = null
            )
        }
        for ((l1, l2) in titles) {
            val project = RhymeProject(
                mode = ProjectMode.RANKING,
                rankingTotalSlots = 7,
                rankingTitleLine1 = l1,
                rankingTitleLine2 = l2,
                hostMascotEnabled = true,
                rankingItems = items
            )
            val slots = RankingTimelineHelper.buildTimeline(project)
            val episode = RankingHostChoreographer.planEpisode(project, slots)
            val accessories = episode.clips.map { it.accessory }
            assertEquals("Expected 7 distinct accessories for $l1 $l2, got $accessories", 7, accessories.toSet().size)
            assertFalse("Auto accessory deck should not pick NONE", HostAccessory.NONE in accessories)
        }
    }

    @Test
    fun allFivePerimeterRoamingAnchorsStayOutsideCenterFocalZoneAndSafeMargins() {
        assertEquals(5, RankingHostChoreographer.SAFE_ROAM_ANCHORS.size)
        val sideGeo = RankingLayoutHelper.computeSideListGeometry(7, 1080, 1920, hostMascotEnabled = true)
        val tiers = listOf(HostScaleTier.WATCH, HostScaleTier.ROAST, HostScaleTier.PUNCHLINE_POP)

        for (anchor in RankingHostChoreographer.SAFE_ROAM_ANCHORS) {
            assertFalse(anchor == HostAnchor.HERO_CENTER_TAKEOVER)
            for (tier in tiers) {
                val bounds = RankingHostDrawer.computeRoamOuterBounds(
                    width = 1080,
                    height = 1920,
                    centerXNorm = anchor.centerXNorm,
                    centerYNorm = anchor.centerYNorm,
                    roamScale = tier.multiplier,
                    isTakeover = false,
                    sideListBottomY = sideGeo.maxSideListInkBottomY
                )
                assertTrue("Right rail overlap for $anchor/$tier: ${bounds.stageRight}", bounds.stageRight <= 1080f * 0.85f)
                assertTrue("Bottom deadzone overlap for $anchor/$tier: ${bounds.stageBottom}", bounds.stageBottom <= 1920f * 0.80f)
                assertTrue("Top header overlap for $anchor/$tier: ${bounds.headroomTopY}", bounds.headroomTopY >= 360f)

                val centerX = (bounds.stageLeft + bounds.stageRight) * 0.5f
                val centerY = (bounds.stageTop + bounds.stageBottom) * 0.5f
                val insideCenterFocal = centerX in 310f..770f && centerY in 560f..1300f
                assertFalse(
                    "Roam anchor $anchor ($tier) center ($centerX, $centerY) entered center focal zone!",
                    insideCenterFocal
                )
            }
        }
    }

    @Test
    fun proceduralBgmIsAudibleAboveMinus30DbfsAndSfxDuckAndTtsTailFadeWork() {
        // 1. Measure mixed BGM level at default bgmVolume = 0.14f
        val bgmFrames = RankingProceduralBgm.SAMPLE_RATE * 2
        val rawBgm = ShortArray(bgmFrames * RankingProceduralBgm.CHANNELS)
        RankingProceduralBgm.generateChunkStereoPcm16(
            startFrame = 0L,
            frames = bgmFrames,
            outStereoBuf = rawBgm,
            seed = 123456
        )
        val rawRmsDb = computeStereoRmsDbfs(rawBgm)
        assertTrue("Expected raw procedural BGM RMS > -20 dBFS, got $rawRmsDb dBFS", rawRmsDb > -20.0)

        val wavFile = File.createTempFile("bgm_mix_test_", ".wav")
        try {
            val ok = OfflineAudioPreMixer.writeMixedWavStreaming(
                outputFile = wavFile,
                totalDurationMs = 2_000L,
                events = listOf(
                    OfflineAudioPreMixer.PcmMixEvent(
                        startMs = 0L,
                        pcm48kStereo = rawBgm,
                        gain = 0.14f,
                        loopToEnd = true
                    )
                )
            )
            assertTrue(ok)
            val mixedShorts = OfflineAudioPreMixer.mixEventsToPcm16(
                totalDurationMs = 2_000L,
                events = listOf(
                    OfflineAudioPreMixer.PcmMixEvent(
                        startMs = 0L,
                        pcm48kStereo = rawBgm,
                        gain = 0.14f,
                        loopToEnd = true
                    )
                )
            )
            val mixedDb = computeStereoRmsDbfs(mixedShorts)
            assertTrue("Expected mixed auto-BGM RMS > -30 dBFS at 0.14f gain, got $mixedDb dBFS", mixedDb > -30.0)
        } finally {
            wavFile.delete()
        }

        // 2. Verify -3.5 dB SFX ducking during TTS windows when SFX gain >= 0.40f
        val ttsWin = listOf(
            OfflineAudioPreMixer.DuckWindow(
                startMs = 0L,
                endMs = 1_000L,
                factor = OfflineAudioPreMixer.SFX_TTS_DUCK_FACTOR,
                rampMs = 10
            )
        )
        assertTrue(OfflineAudioPreMixer.resolveSfxDuckWindows(0.8f, ttsWin).isNotEmpty())
        assertTrue(OfflineAudioPreMixer.resolveSfxDuckWindows(0.25f, ttsWin).isEmpty())

        val tone = ShortArray(48_000 * 2) { 10_000.toShort() } // 1s constant stereo
        val unduckedSfx = OfflineAudioPreMixer.mixEventsToPcm16(
            totalDurationMs = 1_000L,
            events = listOf(OfflineAudioPreMixer.PcmMixEvent(0L, tone, gain = 0.8f))
        )
        val duckedSfx = OfflineAudioPreMixer.mixEventsToPcm16(
            totalDurationMs = 1_000L,
            events = listOf(OfflineAudioPreMixer.PcmMixEvent(0L, tone, gain = 0.8f, duckWindows = ttsWin))
        )
        val ratio = computeStereoRmsLinear(duckedSfx) / computeStereoRmsLinear(unduckedSfx)
        assertEquals(OfflineAudioPreMixer.SFX_TTS_DUCK_FACTOR.toDouble(), ratio, 0.03)

        // 3. Verify 80ms TTS tail fade helper & end attenuation
        val fadeStart = OfflineAudioPreMixer.computeTtsTailFadeStartMs(
            ttsStartMs = 200L,
            ttsDurationMs = 900L,
            slotEndMs = 1_000L
        )
        assertEquals(920L, fadeStart)
        val fadedTts = OfflineAudioPreMixer.mixEventsToPcm16(
            totalDurationMs = 1_100L,
            events = listOf(
                OfflineAudioPreMixer.PcmMixEvent(
                    startMs = 0L,
                    pcm48kStereo = tone,
                    gain = 1.0f,
                    cutFadeStartMs = 920L,
                    cutFadeDurationMs = OfflineAudioPreMixer.TTS_TAIL_FADE_MS
                )
            )
        )
        // At 500ms (~frame 24_000) full gain; at 999ms (~frame 47_952) attenuated near zero
        assertTrue(abs(fadedTts[24_000 * 2].toInt()) > 9_000)
        assertTrue(abs(fadedTts[47_952 * 2].toInt()) < 300)
    }

    @Test
    fun teaserFlashSuppressesSideListAndHeavyEditSuppressesBlackFlash() {
        val items = listOf(
            RankingItem(rank = 3, label = "Bronze", clipStartMs = 0L, clipEndMs = 2_500L),
            RankingItem(rank = 2, label = "Silver", clipStartMs = 0L, clipEndMs = 2_500L),
            RankingItem(rank = 1, label = "Gold", clipStartMs = 0L, clipEndMs = 3_000L, highlightBeatSec = 1.6f)
        )
        val project = RhymeProject(
            mode = ProjectMode.RANKING,
            rankingTotalSlots = 3,
            rankingTitleLine1 = "Teaser Check",
            rankingTitleLine2 = "Test",
            rankingStyle = RankingStyle.SIDE_LIST,
            rankingFlashMs = 180,
            heavyEditPolish = true,
            autoTeaserEnabled = true,
            rankingItems = items
        )
        val timeline = RankingTimelinePlan.build(project)
        assertTrue(timeline.teaserSegment != null)
        assertTrue("Expected zero inter-clip black flash when heavyEditPolish = true", timeline.slots.none { it.hasFlash })

        val context = ApplicationProvider.getApplicationContext<Context>()
        val drawer = ViralCutCanvasDrawer(context)
        val bmp = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bmp)
            drawer.draw(canvas, 1080, 1920, 220L, project, clearBottomToTransparent = true)
            val shadow = Shadows.shadowOf(canvas)
            val drawnTexts = (0 until shadow.textHistoryCount).map { shadow.getDrawnTextEvent(it).text }
            assertTrue("Expected teaser impact banner text", drawnTexts.any { it.contains("WAIT FOR #1") })
            assertFalse("SIDE_LIST slot numbers must not draw during TEASER_FLASH", drawnTexts.any { it == "1." || it == "2." || it == "3." })
        } finally {
            bmp.recycle()
        }
    }

    @Test
    fun allSixArchetypesAndAllTwentyActionsDrawCleanlyWithRoaming() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val drawer = ViralCutCanvasDrawer(context)
        val actions = HostAction.entries

        HostArchetype.entries.forEachIndexed { archIdx, archetype ->
            actions.chunked(2).forEachIndexed { chunkIdx, pair ->
                val setup = pair[0]
                val punch = pair.getOrElse(1) { HostAction.POINT_UP }
                val project = RhymeProject(
                    mode = ProjectMode.RANKING,
                    rankingTotalSlots = 5,
                    rankingTitleLine1 = "Mascot Smoke",
                    rankingTitleLine2 = "${archetype.label} $chunkIdx",
                    hostMascotEnabled = true,
                    hostArchetype = archetype,
                    hostRoamingEnabled = true,
                    heavyEditPolish = true,
                    rankingItems = listOf(
                        RankingItem(
                            rank = 1,
                            label = "Action Pair",
                            clipStartMs = 0L,
                            clipEndMs = 3_200L,
                            mascotAction = setup,
                            mascotActionPunchline = punch,
                            mascotAccessory = HostAccessory.entries[(archIdx + chunkIdx) % HostAccessory.entries.size],
                            highlightBeatSec = 1.6f
                        )
                    )
                )
                val bmp = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
                try {
                    val canvas = Canvas(bmp)
                    drawer.draw(canvas, 1080, 1920, 450L, project, clearBottomToTransparent = true)
                    drawer.draw(canvas, 1080, 1920, 1_900L, project, clearBottomToTransparent = true)
                    assertTrue(Shadows.shadowOf(canvas).pathPaintHistoryCount > 0)
                } finally {
                    bmp.recycle()
                }
            }
        }
    }

    private fun computeStereoRmsLinear(pcm: ShortArray): Double {
        if (pcm.isEmpty()) return 0.0
        var sumSq = 0.0
        for (s in pcm) {
            val norm = s.toDouble() / 32767.0
            sumSq += norm * norm
        }
        return sqrt(sumSq / pcm.size)
    }

    private fun computeStereoRmsDbfs(pcm: ShortArray): Double {
        val rms = computeStereoRmsLinear(pcm).coerceAtLeast(1e-9)
        return 20.0 * log10(rms)
    }
}
