package com.example.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.RectF
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.MatrixTransformation
import androidx.test.core.app.ApplicationProvider
import com.example.audio.OfflineAudioPreMixer
import com.example.audio.RankingProceduralBgm
import com.example.export.VideoLayoutTransform
import com.example.model.ProjectMode
import com.example.model.RankingItem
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
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RankingPolishV352Test {

    @OptIn(UnstableApi::class)
    @Test
    fun topBar350AndVideoViewportLockAreConsistentAndRankTextDrawsOnTopOfSpotlightAndHost() {
        assertEquals(350f, RankingLayoutHelper.RANKING_TOP_BAR_HEIGHT, 0.001f)
        assertEquals(350f, RankingLayoutHelper.computeTopBarHeight(1080, 1920), 0.001f)
        assertEquals(
            RectF(0f, 350f, 1080f, 1920f),
            RankingLayoutHelper.computeVideoViewportRect(1080, 1920)
        )
        val effects = VideoLayoutTransform.createRankingClipEffects(
            zoom = 1.0f,
            offsetY = 0f,
            sourceVideoWidth = 1080,
            sourceVideoHeight = 1920
        )
        val matrixTx = effects.filterIsInstance<MatrixTransformation>().last()
        val vals = FloatArray(9)
        matrixTx.getMatrix(0L).getValues(vals)
        assertEquals(-(350f / 1920f), vals[Matrix.MTRANS_Y], 0.001f)

        val items = (7 downTo 1).map { rank ->
            RankingItem(
                rank = rank,
                label = "Rank Item #$rank",
                clipStartMs = 0L,
                clipEndMs = 3_600L,
                highlightBeatSec = 1.8f
            )
        }
        val project = RhymeProject(
            mode = ProjectMode.RANKING,
            rankingTotalSlots = 7,
            rankingTitleLine1 = "Top Crashes",
            rankingTitleLine2 = "Lock Down",
            rankingStyle = RankingStyle.SIDE_LIST,
            hostMascotEnabled = true,
            hostRoamingEnabled = true,
            heavyEditPolish = true,
            autoTeaserEnabled = true,
            freezeSpotlightEnabled = true,
            cardTakeoverEnabled = true,
            rankingItems = items
        )
        val timeline = RankingTimelinePlan.build(project)
        val freezeSlot = timeline.slots.first { it.hasFreezeHold }

        val context = ApplicationProvider.getApplicationContext<Context>()
        val drawer = ViralCutCanvasDrawer(context)
        val bmp = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bmp)
            drawer.draw(
                canvas = canvas,
                width = 1080,
                height = 1920,
                relativeTimeMs = freezeSlot.freezeOutputStartMs + 250L,
                project = project,
                clearBottomToTransparent = true
            )
            val shadow = Shadows.shadowOf(canvas)
            val drawnTexts = (0 until shadow.textHistoryCount).map { shadow.getDrawnTextEvent(it).text }

            // Side-list rank numbers + active label + title lines must all be drawn cleanly
            assertTrue(drawnTexts.any { it.contains("Top Crashes", ignoreCase = true) })
            assertTrue(drawnTexts.any { it == "1." })
            assertTrue(drawnTexts.any { it == "7." })

            // Rank numbers ("7.", "1.") are drawn AFTER bottom caption / stamp / title in Layer 6
            val lastRankIdx = (0 until shadow.textHistoryCount)
                .last { shadow.getDrawnTextEvent(it).text == "1." }
            val titleIdx = (0 until shadow.textHistoryCount)
                .first { shadow.getDrawnTextEvent(it).text.contains("Top Crashes", ignoreCase = true) }
            assertTrue(
                "Rank list text ($lastRankIdx) must be drawn after top bar title ($titleIdx)",
                lastRankIdx > titleIdx
            )
        } finally {
            bmp.recycle()
        }
    }

    @Test
    fun allFourOuterCornerAnchorsStayStrictlyOutsideCenterFocalZoneAndWithinBoundsAtMaxScale() {
        assertEquals(4, HostAnchor.entries.size)
        assertEquals(HostAnchor.entries, RankingHostChoreographer.SAFE_ROAM_ANCHORS)
        assertEquals(1.50f, HostScaleTier.CLIMAX_HERO.multiplier, 0.001f)

        val sideGeo = RankingLayoutHelper.computeSideListGeometry(7, 1080, 1920, hostMascotEnabled = true)
        val allTiers = HostScaleTier.entries

        for (anchor in HostAnchor.entries) {
            for (tier in allTiers) {
                val bounds = RankingHostDrawer.computeRoamOuterBounds(
                    width = 1080,
                    height = 1920,
                    centerXNorm = anchor.centerXNorm,
                    centerYNorm = anchor.centerYNorm,
                    roamScale = tier.multiplier,
                    isTakeover = false,
                    sideListBottomY = sideGeo.maxSideListInkBottomY
                )
                assertTrue("Top header overlap for $anchor/$tier: ${bounds.headroomTopY}", bounds.headroomTopY >= 368f)
                assertTrue("Right rail overlap for $anchor/$tier: ${bounds.stageRight}", bounds.stageRight <= 925f)
                assertTrue("Bottom deadzone overlap for $anchor/$tier: ${bounds.stageBottom}", bounds.stageBottom <= 1520f)

                val centerX = (bounds.stageLeft + bounds.stageRight) * 0.5f
                val centerY = (bounds.stageTop + bounds.stageBottom) * 0.5f

                if (anchor == HostAnchor.LOWER_LEFT_CORNER || anchor == HostAnchor.BOTTOM_LEFT_CORNER) {
                    assertTrue("Left corner $anchor/$tier exceeded X=270: ${bounds.stageRight}", bounds.stageRight < 270f)
                    assertTrue(
                        "Left corner $anchor/$tier overlapped side_list slot 7: ${bounds.headroomTopY} vs ${sideGeo.maxSideListInkBottomY}",
                        bounds.headroomTopY >= sideGeo.maxSideListInkBottomY
                    )
                } else {
                    assertTrue("Right corner $anchor/$tier centerX <= 810: $centerX", centerX > 810f)
                    if (anchor == HostAnchor.UPPER_RIGHT_CORNER) {
                        assertTrue("Upper right $tier centerY >= 520: $centerY", centerY < 520f)
                    } else {
                        assertTrue("Lower right $tier centerY <= 1360: $centerY", centerY > 1360f)
                    }
                }

                val insideCentralZone = centerX in 270f..810f && centerY in 520f..1360f
                assertFalse("Anchor $anchor/$tier entered central focal zone ($centerX, $centerY)", insideCentralZone)
            }
        }
    }

    @Test
    fun spotlightCircleClearsSideListAndFreezeDockedHostAndAllTransitionsRenderCleanly() {
        val spot = RankingHeavyFxDrawer.computeSpotlightCircle(1080, 1920, 350f)
        assertEquals(635f, spot.centerX, 0.5f)
        assertEquals(980f, spot.centerY, 0.5f)
        assertEquals(250f, spot.radius, 0.5f)

        // Zero intersection with side_list (X <= 340f)
        assertTrue(
            "Spotlight left edge ${spot.centerX - spot.radius} must clear side_list right edge 340f",
            spot.centerX - spot.radius > 340f
        )

        val sideGeo = RankingLayoutHelper.computeSideListGeometry(7, 1080, 1920, hostMascotEnabled = true)
        val freezeBounds = RankingHostDrawer.computeRoamOuterBounds(
            width = 1080,
            height = 1920,
            centerXNorm = HostAnchor.LOWER_LEFT_CORNER.centerXNorm,
            centerYNorm = HostAnchor.LOWER_LEFT_CORNER.centerYNorm,
            roamScale = HostScaleTier.PUNCHLINE_POP.multiplier,
            isTakeover = false,
            sideListBottomY = sideGeo.maxSideListInkBottomY
        )
        val nearX = spot.centerX.coerceIn(freezeBounds.stageLeft, freezeBounds.stageRight)
        val nearY = spot.centerY.coerceIn(freezeBounds.headroomTopY, freezeBounds.stageBottom)
        val dist = hypot((spot.centerX - nearX).toDouble(), (spot.centerY - nearY).toDouble())
        assertTrue("Spotlight must not intersect freeze docked host (dist=$dist)", dist > spot.radius.toDouble())

        // Verify evaluateFrameInto keeps takeoverActive = false and roamScale <= 1.50f on #1 climax
        val num1Item = RankingItem(rank = 1, label = "Climax", clipStartMs = 0L, clipEndMs = 4_000L, highlightBeatSec = 2.0f)
        val project = RhymeProject(
            mode = ProjectMode.RANKING,
            rankingTotalSlots = 4,
            rankingTitleLine1 = "V3.5.2",
            rankingTitleLine2 = "Audit",
            hostMascotEnabled = true,
            hostArchetype = HostArchetype.DONUT_MAN,
            hostRoamingEnabled = true,
            heavyEditPolish = true,
            autoTeaserEnabled = true,
            freezeSpotlightEnabled = true,
            cardTakeoverEnabled = true,
            rankingItems = listOf(
                RankingItem(rank = 4, label = "Opener", clipStartMs = 0L, clipEndMs = 3_000L, mascotAction = HostAction.FACEPALM),
                RankingItem(rank = 3, label = "Hide", clipStartMs = 0L, clipEndMs = 3_000L, mascotAction = HostAction.CLOAK_HIDE),
                RankingItem(rank = 2, label = "Roast", clipStartMs = 0L, clipEndMs = 3_000L),
                num1Item
            )
        )
        val slots = RankingTimelinePlan.build(project).slots
        val episode = RankingHostChoreographer.planEpisode(project, slots)
        val state = HostFrameState()
        val num1Slot = slots.last()
        RankingHostChoreographer.evaluateFrameInto(project, slots, episode, num1Slot.slotEndMs - 200L, state)
        assertTrue(state.visible)
        assertFalse(state.takeoverActive)
        assertTrue(state.roamScale in 1.0f..1.50f)

        // Smoke-draw all cut transitions, comic stamp window, FACEPALM, CLOAK_HIDE on DONUT_MAN
        val context = ApplicationProvider.getApplicationContext<Context>()
        val drawer = ViralCutCanvasDrawer(context)
        val bmp = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bmp)
            slots.forEach { slot ->
                drawer.draw(canvas, 1080, 1920, slot.clipStartMs + 80L, project, clearBottomToTransparent = true)
                drawer.draw(canvas, 1080, 1920, slot.clipStartMs + 220L, project, clearBottomToTransparent = true)
            }
            assertTrue(Shadows.shadowOf(canvas).pathPaintHistoryCount > 0)
        } finally {
            bmp.recycle()
        }
    }

    @Test
    fun ttsSpeedFitTimeScalesOverlongTtsWithinSlotAndAttenuatesFreezeFoley() {
        // 1. Overlong 4.0s TTS vs 3.4s clip window -> compresses cleanly via SonicAudioProcessor
        val ttsDurMs = 4_000L
        val slotWinMs = 3_400L
        val fit = OfflineAudioPreMixer.computeTtsSpeedFit(ttsDurMs, slotWinMs)
        assertTrue("Expected speed-up > 1.0f, got ${fit.speed}", fit.speed in 1.05f..1.28f)
        assertTrue("Expected fitted duration <= slot window, got ${fit.fittedDurationMs}", fit.fittedDurationMs <= slotWinMs)

        val inFrames = (OfflineAudioPreMixer.TARGET_SAMPLE_RATE * (ttsDurMs / 1000.0)).toInt()
        val srcPcm = ShortArray(inFrames * OfflineAudioPreMixer.TARGET_CHANNELS)
        for (f in 0 until inFrames) {
            val v = (sin(2.0 * PI * 440.0 * f / OfflineAudioPreMixer.TARGET_SAMPLE_RATE.toDouble()) * 14_000.0).toInt().toShort()
            srcPcm[f * 2] = v
            srcPcm[f * 2 + 1] = v
        }

        val scaledPcm = OfflineAudioPreMixer.timeScaleStereoPcm16(
            pcm48kStereo = srcPcm,
            speed = fit.speed,
            sampleRate = OfflineAudioPreMixer.TARGET_SAMPLE_RATE
        )
        val outFrames = scaledPcm.size / OfflineAudioPreMixer.TARGET_CHANNELS
        val outDurationMs = (outFrames * 1000.0) / OfflineAudioPreMixer.TARGET_SAMPLE_RATE
        assertTrue("Expected scaled TTS duration ($outDurationMs ms) <= ${slotWinMs + 60} ms", outDurationMs <= slotWinMs + 60.0)
        assertTrue("Expected compressed duration meaningfully shorter than 4000ms, got $outDurationMs", outDurationMs < 3_600.0)

        var sumSq = 0.0
        var maxSample = 0
        for (s in scaledPcm) {
            val a = abs(s.toInt())
            if (a > maxSample) maxSample = a
            val n = s.toDouble() / 32767.0
            sumSq += n * n
        }
        val rms = sqrt(sumSq / scaledPcm.size)
        assertTrue("Expected finite audible scaled PCM, rms=$rms max=$maxSample", rms > 0.10 && maxSample <= 32_767)

        // Short TTS within (availableWindowMs - 220ms) stays untouched at 1.0x
        val noFit = OfflineAudioPreMixer.computeTtsSpeedFit(ttsDurationMs = 2_200L, availableWindowMs = 3_500L)
        assertEquals(1.0f, noFit.speed, 0.0001f)
        assertEquals(2_200L, noFit.fittedDurationMs)

        // 2. Freeze foley schedule uses attenuated <= 0.10f (-20 dB) gain with isFreezeFoley flag
        val project = RhymeProject(
            mode = ProjectMode.RANKING,
            rankingTotalSlots = 3,
            freezeSpotlightEnabled = true,
            sfxVolume = 1.0f,
            rankingItems = listOf(
                RankingItem(rank = 3, label = "A", clipStartMs = 0L, clipEndMs = 3_000L),
                RankingItem(rank = 2, label = "B", clipStartMs = 0L, clipEndMs = 3_000L),
                RankingItem(rank = 1, label = "C", clipStartMs = 0L, clipEndMs = 3_500L, highlightBeatSec = 1.7f)
            )
        )
        val schedule = OfflineAudioPreMixer.computeRankingSfxSchedule(project)
        val freezeCues = schedule.filter { it.isFreezeFoley }
        assertTrue("Expected at least one freeze foley cue", freezeCues.isNotEmpty())
        freezeCues.forEach { cue ->
            assertTrue("Freeze foley gain must be <= 0.10f (-20 dB), got ${cue.gain}", cue.gain <= 0.1001f)
        }

        // Verify raw freeze stop PCM also streams cleanly to WAV at attenuated gain
        val rawFreeze = RankingProceduralBgm.synthesizeFreezeStop48kStereo()
        val wavOut = File.createTempFile("freeze_foley_", ".wav")
        try {
            val ok = OfflineAudioPreMixer.writeMixedWavStreaming(
                outputFile = wavOut,
                totalDurationMs = 1_500L,
                events = listOf(
                    OfflineAudioPreMixer.PcmMixEvent(
                        startMs = 200L,
                        pcm48kStereo = rawFreeze,
                        gain = 0.10f,
                        duckWindows = listOf(
                            OfflineAudioPreMixer.DuckWindow(0L, 1_500L, OfflineAudioPreMixer.BGM_TTS_DUCK_FACTOR, 15)
                        )
                    )
                )
            )
            assertTrue(ok)
        } finally {
            wavOut.delete()
        }
    }
}
