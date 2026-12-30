package com.example.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.data.StudioPreferencesRepository
import com.example.model.AudioSpectrumFrame
import com.example.model.BeatBreak
import com.example.model.CardTheme
import com.example.model.RhymeBucket
import com.example.model.RhymeLine
import com.example.model.RhymeMode
import com.example.model.RhymePage
import com.example.model.RhymePopup
import com.example.model.RhymeProject
import com.example.parser.JsonImportResult
import com.example.parser.RhymeJsonParser
import com.example.parser.RhymeTextParser
import com.example.ui.theme.RhymeColors
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RhymeCheckPolishTest {

    @Test
    fun brandHandleResolutionFollowsPriorityAndPersistsLock() = runBlocking {
        // Priority 1: Non-empty JSON brand_handle overrides saved handle
        val jsonWithOverride = """
            {
              "mode": "rhyme_check",
              "title": "Test Battle",
              "emcee": "Tipsy D",
              "brand_handle": "@customhandle",
              "clip_start": 0.0,
              "clip_end": 10.0,
              "pages": [
                {
                  "start": 0.0,
                  "end": 10.0,
                  "lines": [
                    { "start": 0.5, "end": 3.0, "text": "Unang [1@1.00]bara[/1]" }
                  ]
                }
              ]
            }
        """.trimIndent()
        val res1 = RhymeJsonParser.parseJson(jsonWithOverride) as JsonImportResult.Success
        val proj1 = res1.projects.first()
        assertEquals("@customhandle", proj1.brandHandle)
        assertEquals("@customhandle", proj1.resolveRhymeEqualizerHandle())
        assertTrue(RhymeJsonParser.toPrettyJson(proj1).contains("\"brand_handle\": \"@customhandle\""))

        // Priority 2: Empty JSON brand_handle keeps locked saved handle even when emcee changes
        val jsonWithoutOverride = """
            {
              "mode": "rhyme_check",
              "title": "New Emcee Battle",
              "emcee": "Mhot",
              "clip_start": 0.0,
              "clip_end": 10.0,
              "pages": [
                {
                  "start": 0.0,
                  "end": 10.0,
                  "lines": [
                    { "start": 0.5, "end": 3.0, "text": "Bagong [2@1.00]linya[/2]" }
                  ]
                }
              ]
            }
        """.trimIndent()
        val res2 = RhymeJsonParser.parseJson(jsonWithoutOverride) as JsonImportResult.Success
        val proj2 = res2.projects.first().copy(
            persistentBrandHandle = RhymeProject.DEFAULT_RHYME_BRAND_HANDLE,
            lockBrandHandle = true
        )
        assertEquals("@rhymecheckph", proj2.resolveRhymeEqualizerHandle())

        // Priority 3: Explicitly clearing saved handle falls back to @emcee · RHYME FLOW
        val cleared = proj2.copy(persistentBrandHandle = "")
        assertEquals("@mhot · RHYME FLOW", cleared.resolveRhymeEqualizerHandle())

        // Unlocking without watermark also falls back to @emcee · RHYME FLOW
        val unlocked = proj2.copy(lockBrandHandle = false, watermark = "")
        assertEquals("@mhot · RHYME FLOW", unlocked.resolveRhymeEqualizerHandle())

        // DataStore persistence defaults & saves cleanly
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = StudioPreferencesRepository(context)
        val initialSettings = repo.settingsFlow.first()
        assertEquals("@rhymecheckph", initialSettings.brandHandle)
        assertTrue(initialSettings.lockBrandHandle)

        repo.saveBrandHandleSettings("@mychannel", false)
        val updatedSettings = repo.settingsFlow.first()
        assertEquals("@mychannel", updatedSettings.brandHandle)
        assertFalse(updatedSettings.lockBrandHandle)
    }

    @Test
    fun pillPopInGlowAndLineFocusCurvesAreDeterministic() {
        // Unhighlighted before trigger
        assertEquals(1.0f, RhymeCheckLayoutHelper.computePillPopScale(-0.10f), 0.001f)
        assertEquals(0.0f, RhymeCheckLayoutHelper.computePillGlowAlpha(-0.10f), 0.001f)

        // Pop-in scale: 0.92 -> 1.06 (0.08s) -> 1.00 (0.16s+)
        assertEquals(0.92f, RhymeCheckLayoutHelper.computePillPopScale(0.00f), 0.005f)
        assertEquals(1.06f, RhymeCheckLayoutHelper.computePillPopScale(0.08f), 0.005f)
        assertEquals(1.00f, RhymeCheckLayoutHelper.computePillPopScale(0.16f), 0.005f)
        assertEquals(1.00f, RhymeCheckLayoutHelper.computePillPopScale(0.90f), 0.001f)

        // Outer glow: ramps to 0.45 and decays to 0.0 by 0.28s
        assertEquals(0.45f, RhymeCheckLayoutHelper.computePillGlowAlpha(0.05f), 0.01f)
        assertTrue(RhymeCheckLayoutHelper.computePillGlowAlpha(0.16f) in 0.1f..0.44f)
        assertEquals(0.0f, RhymeCheckLayoutHelper.computePillGlowAlpha(0.28f), 0.001f)

        // Line focus dimming: active = 1.0, upcoming = 0.88, finished eases -> 0.58 over 0.18s
        assertEquals(1.00f, RhymeCheckLayoutHelper.computeLineFocusAlpha(1500L, 1000L, 3000L, isActiveLine = true), 0.001f)
        assertEquals(0.88f, RhymeCheckLayoutHelper.computeLineFocusAlpha(500L, 1000L, 3000L, isActiveLine = false), 0.001f)
        val midFade = RhymeCheckLayoutHelper.computeLineFocusAlpha(3090L, 1000L, 3000L, isActiveLine = false)
        assertTrue("Expected eased alpha between 0.58 and 1.0, got $midFade", midFade in 0.59f..0.99f)
        assertEquals(0.58f, RhymeCheckLayoutHelper.computeLineFocusAlpha(3200L, 1000L, 3000L, isActiveLine = false), 0.001f)
    }

    @Test
    fun haymakerEdgeGlowAndExplainerThumbnailRenderWithoutErrors() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val thumbFile = File(context.cacheDir, "test_explainer_thumb.png")
        val thumbBmp = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
        thumbBmp.eraseColor(0xFFEF4444.toInt())
        FileOutputStream(thumbFile).use { out ->
            thumbBmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        thumbBmp.recycle()

        val hayLine = RhymeLine(
            startSec = 1.0,
            endSec = 4.0,
            rawText = "Matinding [1@1.50]hay[/1][2@2.00]maker[/2] dito",
            tokens = RhymeTextParser.parseLine("Matinding [1@1.50]hay[/1][2@2.00]maker[/2] dito", 1.0, 4.0),
            isHaymaker = true
        )
        val popupWithImg = RhymePopup(
            title = "DOUBLE ENTENDRE",
            subtitle = "References two meanings cleanly in the punchline bar for crowd reaction.",
            imageUri = Uri.fromFile(thumbFile).toString(),
            startSec = 1.2,
            endSec = 4.2
        )
        val popupWithoutImg = RhymePopup(
            title = "TEXT ONLY EXPLAINER",
            subtitle = "Full width layout with zero empty placeholder box.",
            imageFilename = null,
            imageUri = null,
            startSec = 4.5,
            endSec = 7.0
        )
        val project = RhymeProject(
            emcee = "LOONIE",
            title = "Test Haymaker",
            cardTheme = CardTheme.DARK,
            clipStartMs = 0L,
            clipEndMs = 8000L,
            pages = listOf(RhymePage(startSec = 0.0, endSec = 8.0, lines = listOf(hayLine))),
            popups = listOf(popupWithImg, popupWithoutImg)
        )

        // Verify Haymaker edge glow triggers on final tagged syllable (2000L) over 0..0.45s window
        org.junit.Assert.assertNull(RhymeCheckLayoutHelper.computeHaymakerEdgeGlow(project, 1050L))
        val startGlow = RhymeCheckLayoutHelper.computeHaymakerEdgeGlow(project, 2010L)
        org.junit.Assert.assertNotNull(startGlow)
        assertTrue("Expected 10ms ramp alpha in 0.14..0.24, got ${startGlow?.alpha}", (startGlow?.alpha ?: 0f) in 0.14f..0.24f)
        val peakGlow = RhymeCheckLayoutHelper.computeHaymakerEdgeGlow(project, 2056L)
        org.junit.Assert.assertNotNull(peakGlow)
        assertTrue("Expected peak alpha > 0.9 at 2056L, got ${peakGlow?.alpha}", (peakGlow?.alpha ?: 0f) > 0.9f)
        val endGlow = RhymeCheckLayoutHelper.computeHaymakerEdgeGlow(project, 2460L)
        org.junit.Assert.assertNull(endGlow)

        val drawer = ViralCutCanvasDrawer(context)
        val canvasBitmap = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(canvasBitmap)

        // Frame 1: Haymaker glow active + pop-in + explainer card with image
        drawer.draw(canvas, 1080, 1920, 1550L, project, false)
        // Frame 2: Explainer card without image + settled pill
        drawer.draw(canvas, 1080, 1920, 5000L, project, false)

        canvasBitmap.recycle()
        thumbFile.delete()
    }

    @Test
    fun pageNudgeWithinBoundsAndTailTrimPreserveMonotonicTimingAndClamping() {
        val rawLine = "Sabay [1@1.20]ba[/1][2@1.35]lik[/2] [3@1.80]tugma[/3]"
        val page = RhymePage(
            startSec = 1.0,
            endSec = 5.0,
            lines = listOf(
                RhymeLine(
                    startSec = 1.1,
                    endSec = 4.6,
                    rawText = rawLine,
                    tokens = RhymeTextParser.parseLine(rawLine, 1.1, 4.6)
                )
            )
        )

        // Nudging forward past page.endSec clamps line & tags within [1.0..5.0] and stays monotonic
        val nudgedForward = RhymeTextParser.nudgePageWithinBounds(page, 1.0)
        val lFwd = nudgedForward.lines.first()
        assertTrue(lFwd.startSec >= 1.0 && lFwd.endSec <= 5.0)
        val fwdTimes = lFwd.tokens.mapNotNull { t -> t.triggerMs.takeIf { it >= 0L } }
        assertEquals(3, fwdTimes.size)
        assertTrue(fwdTimes[0] < fwdTimes[1] && fwdTimes[1] < fwdTimes[2])
        assertTrue(fwdTimes.last() <= 5000L)

        // Nudging backward clamps cleanly at page.startSec = 1.0 while staying monotonic
        val nudgedBack = RhymeTextParser.nudgePageWithinBounds(page, -2.0)
        val lBack = nudgedBack.lines.first()
        assertEquals(1.0, lBack.startSec, 0.01)
        val backTimes = lBack.tokens.mapNotNull { t -> t.triggerMs.takeIf { it >= 0L } }
        assertEquals(3, backTimes.size)
        assertTrue(backTimes.first() >= 1000L)
        assertTrue(backTimes[0] < backTimes[1] && backTimes[1] < backTimes[2])

        // Tail trim clamps clipEndMs, pages[last].end, beat_breaks[i].end, and popups[last].end_sec (>= 0.2s clearance)
        val proj = RhymeProject(
            clipStartMs = 0L,
            clipEndMs = 10_000L,
            pages = listOf(
                RhymePage(
                    startSec = 0.0,
                    endSec = 10.0,
                    lines = listOf(
                        RhymeLine(
                            startSec = 7.0,
                            endSec = 9.8,
                            rawText = "Last [1@9.50]bar[/1]",
                            tokens = RhymeTextParser.parseLine("Last [1@9.50]bar[/1]", 7.0, 9.8)
                        )
                    )
                )
            ),
            beatBreaks = listOf(
                BeatBreak(startSec = 8.0, endSec = 9.9, sfx = "BOOM")
            ),
            popups = listOf(
                RhymePopup(title = "Last Popup", subtitle = "Sub", startSec = 7.5, endSec = 9.7)
            )
        )

        val trimmed = RhymeTextParser.trimRhymeClipTail(proj, -1500L)
        assertEquals(8500L, trimmed.clipEndMs)
        assertEquals(8.5, trimmed.pages.last().endSec, 0.01)
        assertTrue(trimmed.pages.last().lines.first().endSec <= 8.5)
        assertEquals(8.5, trimmed.beatBreaks.first().endSec, 0.01)
        assertTrue(trimmed.popups.last().endSec <= 8.3 + 0.001)
    }

    @Test
    fun fourBucketTagParsingCountSummaryAndUploadCaptionWorkTogether() {
        val raw = "Matindi ang [1@1.00]ka[/1][2@1.20]la[/2][3~@1.45]wan[/3~] [h4@1.80]sa dilim[/h4] [1+@2.20]ulitin[/1+]"
        val tokens = RhymeTextParser.parseLine(raw, 0.5, 3.5)
        val tagged = tokens.filter { it.groupIndex != null && !it.isWhitespace }
        assertEquals(RhymeBucket.EXACT, tagged[0].bucket)
        assertEquals(RhymeBucket.EXACT, tagged[1].bucket)
        assertEquals(RhymeBucket.SLANT, tagged[2].bucket)
        assertEquals(RhymeBucket.HOLORIME, tagged[3].bucket)
        assertEquals(RhymeBucket.HOLORIME, tagged[4].bucket)
        assertEquals(tagged[3].tagInstanceId, tagged[4].tagInstanceId)
        assertEquals(RhymeBucket.CALLBACK, tagged[5].bucket)

        val project = RhymeProject(
            emcee = "Tipsy D",
            title = "Round 1 Breakdown",
            countLabel = "MULTI-SYLS",
            hookBanner = "{SYLLABLE_COUNT} EXACT | {TOTAL_HITS} TOTAL | {MULTI_COUNT} GROUPS | {SLANT_COUNT} SLANT | {HOLORIME_COUNT} PHRASE | {CALLBACK_COUNT} CALLBACK",
            outroCta = "Total hits: {TOTAL_HITS}",
            pages = listOf(
                RhymePage(
                    startSec = 0.0,
                    endSec = 4.0,
                    lines = listOf(RhymeLine(startSec = 0.5, endSec = 3.5, rawText = raw, tokens = tokens))
                )
            )
        )
        val summary = project.computeRhymeCountSummary()
        assertEquals(2, summary.exactHits)
        assertEquals(1, summary.slantHits)
        assertEquals(1, summary.holorimeHits)
        assertEquals(1, summary.callbackHits)
        assertEquals(5, summary.totalHits)
        assertEquals(4, summary.multiGroups)

        val resolvedHook = project.resolveFormattedHookBanner()
        assertEquals("2 EXACT | 5 TOTAL | 4 GROUPS | 1 SLANT | 1 PHRASE | 1 CALLBACK", resolvedHook)
        assertEquals("Total hits: 5", project.resolveFormattedOutroCta())

        val caption = project.formatUploadCaptionWithLegend()
        assertTrue(caption.contains("Tipsy D · Round 1 Breakdown (2 MULTI-SYLS)"))
        assertTrue(caption.contains("■ Exact"))
        assertTrue(caption.contains("▢ Slant"))
        assertTrue(caption.contains("▬ Phrase"))
        assertTrue(caption.contains("↺ Callback"))
        assertTrue(caption.contains("@rhymecheckph"))
    }

    @Test
    fun monotonicPillSnapAndPreFlightValidatorCatchErrorsCleanly() {
        val raw = "Unang [1@1.00]sa[/1][2@1.40]bay[/2][3@1.80]an[/3]"
        val snapped = RhymeTextParser.snapPillTimestampMonotonic(
            rawText = raw,
            targetTagOrdinal = 1,
            timestampSec = 1.95, // past tag #3 @1.80 -> pushes #3 safely forward <= 2.50
            lineStartSec = 0.5,
            lineEndSec = 2.5
        )
        val snappedTokens = RhymeTextParser.parseLine(snapped, 0.5, 2.5).filter { it.groupIndex != null }
        assertEquals(3, snappedTokens.size)
        assertEquals(1950L, snappedTokens[1].triggerMs)
        assertTrue(snappedTokens[0].triggerMs < snappedTokens[1].triggerMs)
        assertTrue(snappedTokens[1].triggerMs < snappedTokens[2].triggerMs)
        assertTrue(snappedTokens[2].triggerMs <= 2500L)

        // Pre-flight catches orphan tag, non-monotonic @sec, page gap > 0.3s, >7 colors, and static hook mismatch
        val badLine = "Unclosed [1@2.00]ba[/1] [2@1.50]ra[/2] [9]orphan"
        val colorLine = "[1]a[/1][2]b[/2][3]c[/3][4]d[/4][5]e[/5][6]f[/6][7]g[/7][8]h[/8]"
        val proj = RhymeProject(
            clipStartMs = 0L,
            clipEndMs = 8_000L,
            hookBanner = "99 RHYMED SYLS IN 8 SECONDS!",
            pages = listOf(
                RhymePage(
                    startSec = 0.0,
                    endSec = 3.0,
                    lines = listOf(
                        RhymeLine(startSec = 0.4, endSec = 1.5, rawText = badLine, tokens = RhymeTextParser.parseLine(badLine, 0.4, 1.5)),
                        RhymeLine(startSec = 1.6, endSec = 2.8, rawText = colorLine, tokens = RhymeTextParser.parseLine(colorLine, 1.6, 2.8))
                    )
                ),
                RhymePage(
                    startSec = 3.8, // 0.8s gap
                    endSec = 7.8,
                    lines = emptyList()
                )
            )
        )
        val warnings = RhymeTextParser.validateRhymePreFlight(proj, audioTailSpikeDetected = true)
        assertTrue(warnings.any { it.contains("Page gap", ignoreCase = true) })
        assertTrue(warnings.any { it.contains("non-monotonic", ignoreCase = true) })
        assertTrue(warnings.any { it.contains("unclosed", ignoreCase = true) || it.contains("orphan", ignoreCase = true) })
        assertTrue(warnings.any { it.contains("colors", ignoreCase = true) })
        assertTrue(warnings.any { it.contains("hook_banner", ignoreCase = true) })
        assertTrue(warnings.any { it.contains("tail", ignoreCase = true) || it.contains("spike", ignoreCase = true) })
    }

    @Test
    fun wordUnitBuilderAndPass2VisualEngineRenderWithoutErrors() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val rawLine1 = "ka[1@0.80]la[/1][2@1.00]wa[/2][3~@1.20]kan[/3~]"
        val rawLine2 = "[h1@1.80]walang hanggan[/h1] [1+@2.20]kanan[/1+]"
        val page = RhymePage(
            startSec = 0.0,
            endSec = 5.0,
            lines = listOf(
                RhymeLine(startSec = 0.6, endSec = 1.6, rawText = rawLine1, tokens = RhymeTextParser.parseLine(rawLine1, 0.6, 1.6)),
                RhymeLine(startSec = 1.6, endSec = 3.2, rawText = rawLine2, tokens = RhymeTextParser.parseLine(rawLine2, 1.6, 3.2))
            )
        )
        val units = RhymeWordUnitBuilder.buildAtomicWordUnits(page.lines[0].tokens)
        assertEquals(1, units.size)
        assertEquals("kalawakan", units.first().fullWord)
        assertEquals(4, units.first().tokens.size)

        val spectrum = List(300) { idx ->
            AudioSpectrumFrame(
                lowBand = if (idx % 15 == 0) 0.92f else 0.30f,
                midVoice = 0.65f,
                bins = listOf(0.8f, 0.6f, 0.7f, 0.5f, 0.6f, 0.4f, 0.5f, 0.3f)
            )
        }
        val project = RhymeProject(
            emcee = "LOONIE",
            title = "V3.9 Polish Check",
            rhymeMode = RhymeMode.FULL_SCHEME,
            showLegend = true,
            showSchemeRail = true,
            showRhymeArcs = true,
            hookBanner = "{exact_count} EXACT | {total_count} TOTAL",
            pages = listOf(page),
            spectrumEnvelope = spectrum,
            clipStartMs = 0L,
            clipEndMs = 5_000L
        )
        val drawer = ViralCutCanvasDrawer(context)
        val bmp = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawer.draw(canvas, 1080, 1920, 450L, project, false) // Kinetic opening hook active
        drawer.draw(canvas, 1080, 1920, 2300L, project, false) // Connectors + scheme rail + 60Hz EQ + 4-bucket pills
        bmp.recycle()
    }

    @Test
    fun callbackCounterParityAdjacentCallbackPillsAndHaymakerHoldRenderCleanly() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val raw1 = "Unang [1@0.60]ta[/1][2@0.90]ma[/2]"
        val raw2 = "Tapos [9+@1.20]se[/9+][10+@1.50]ven[/10+] [3~@1.80]slant[/3~]"
        val line1 = RhymeLine(startSec = 0.4, endSec = 1.1, rawText = raw1, tokens = RhymeTextParser.parseLine(raw1, 0.4, 1.1))
        val line2 = RhymeLine(
            startSec = 1.1,
            endSec = 2.0,
            rawText = raw2,
            tokens = RhymeTextParser.parseLine(raw2, 1.1, 2.0),
            isHaymaker = true
        )
        val page = RhymePage(startSec = 0.0, endSec = 4.5, lines = listOf(line1, line2))
        val project = RhymeProject(
            emcee = "Tipsy D",
            title = "Callback Parity",
            brandHandle = "@rhymecheckph",
            showLegend = true,
            showSchemeRail = true,
            hookBanner = "{TOTAL_HITS} TOTAL",
            pages = listOf(page),
            popups = listOf(
                RhymePopup(title = "PUNCHLINE EXPLAINER", subtitle = "Closing haymaker stays lit during crowd pause.", startSec = 2.1, endSec = 3.8)
            ),
            clipStartMs = 0L,
            clipEndMs = 4500L
        )

        val total = project.computeRhymeCountSummary()
        assertEquals(2, total.exactHits)
        assertEquals(1, total.slantHits)
        assertEquals(0, total.holorimeHits)
        assertEquals(2, total.callbackHits)
        assertEquals(5, total.totalHits)
        assertEquals(total.totalHits, total.exactHits + total.slantHits + total.holorimeHits + total.callbackHits)

        val at1300 = project.computeRhymeCountSummary(1300L)
        assertEquals(2, at1300.exactHits)
        assertEquals(1, at1300.callbackHits)
        assertEquals(0, at1300.slantHits)

        val at1900 = project.computeRhymeCountSummary(1900L)
        assertEquals(2, at1900.callbackHits)
        assertEquals(1, at1900.slantHits)

        val drawer = ViralCutCanvasDrawer(context)
        val bmp = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawer.draw(canvas, 1080, 1920, 1550L, project, false) // Active adjacent [9+][10+] callback seam + scheme rail
        drawer.draw(canvas, 1080, 1920, 2600L, project, false) // Closing haymaker hold + finished line1 + explainer @rhymecheckph watermark
        bmp.recycle()
    }

    @Test
    fun unifiedWordRunLayoutPreservesSpacesPreventsOverlapsAndRendersPagesOneToFour() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 44f
        }
        val spaceW = paint.measureText(" ")
        val padH = 44f * 0.105f

        // 1) "I [1]mean[/1] [2]saktong[/2]" keeps whitespace tokens intact and reserves pill padding
        val lineA = RhymeTextParser.parseLine("I [1@1.00]mean[/1] [2@1.20]saktong[/2]", 0.5, 2.0)
        val unitsA = RhymeWordUnitBuilder.buildAtomicWordUnits(lineA)
        assertEquals(5, unitsA.size)
        assertTrue(unitsA[1].isWhitespace && unitsA[3].isWhitespace)
        val measuredA = unitsA.map { RhymeWordUnitBuilder.measureWordUnit(it, paint, 1.0f, padH, spaceW) }
        val meanSpan = measuredA[2].spans.first()
        assertTrue("Pill left must stay >= 0 inside its own advance box", meanSpan.pillLeftOffsetX >= 0f)
        assertTrue("Text must start inside reserved left padding", meanSpan.textStartOffsetX >= meanSpan.pillLeftOffsetX + padH - 0.1f)
        assertTrue("Total advance must include right padding", measuredA[2].totalAdvanceWidth > meanSpan.pillRightOffsetX)

        // 2) "thir[9+]teen[/9+]" keeps outer left stroke strictly after "thir"
        val lineB = RhymeTextParser.parseLine("thir[9+@1.20]teen[/9+]", 0.5, 2.0)
        val unitB = RhymeWordUnitBuilder.buildAtomicWordUnits(lineB).first()
        val measuredB = RhymeWordUnitBuilder.measureWordUnit(unitB, paint, 1.0f, padH, spaceW)
        val spanThir = measuredB.spans[0]
        val spanTeen = measuredB.spans[1]
        val teenOuterLeft = spanTeen.pillLeftOffsetX - spanTeen.strokeHalfPx
        assertTrue(
            "Expected 'teen' outer left border ($teenOuterLeft) > 'thir' end (${spanThir.textWidth})",
            teenOuterLeft >= spanThir.textWidth + 2.0f
        )

        // 3) "[9+]se[/9+][10+]ven[/10+]" has >= 2.5px clear outer-border separation
        val lineC = RhymeTextParser.parseLine("[9+@1.20]se[/9+][10+@1.50]ven[/10+]", 0.5, 2.0)
        val unitC = RhymeWordUnitBuilder.buildAtomicWordUnits(lineC).first()
        val measuredC = RhymeWordUnitBuilder.measureWordUnit(unitC, paint, 1.0f, padH, spaceW)
        val seSpan = measuredC.spans[0]
        val venSpan = measuredC.spans[1]
        val borderGap = (venSpan.pillLeftOffsetX - venSpan.strokeHalfPx) - (seSpan.pillRightOffsetX + seSpan.strokeHalfPx)
        assertTrue("Expected 2-3px clean inner separation between [9+]se and [10+]ven borders, got $borderGap", borderGap >= 2.5f)

        // 4) Pages 1-4 Scheme Rail A/B/C + Light/Dark themes + bucket counter isolation
        val p1 = RhymePage(startSec = 0.0, endSec = 2.0, lines = listOf(RhymeLine(startSec = 0.2, endSec = 1.8, rawText = "Unang [1@0.8]ba[/1]", tokens = RhymeTextParser.parseLine("Unang [1@0.8]ba[/1]", 0.2, 1.8))))
        val p2 = RhymePage(startSec = 2.0, endSec = 4.0, lines = listOf(RhymeLine(startSec = 2.2, endSec = 3.8, rawText = "Ikalawang [2@2.8]ka[/2]", tokens = RhymeTextParser.parseLine("Ikalawang [2@2.8]ka[/2]", 2.2, 3.8))))
        val p3 = RhymePage(startSec = 4.0, endSec = 6.0, lines = listOf(RhymeLine(startSec = 4.2, endSec = 5.8, rawText = "Ikatlong [3~@4.8]la[/3~]", tokens = RhymeTextParser.parseLine("Ikatlong [3~@4.8]la[/3~]", 4.2, 5.8))))
        val p4Raw = "I [1@6.2]mean[/1] [2@6.5]saktong[/2] [9+@6.8]se[/9+][10+@7.1]ven[/10+] [4~@7.4]think[/4~]"
        val p4 = RhymePage(startSec = 6.0, endSec = 9.0, lines = listOf(RhymeLine(startSec = 6.1, endSec = 8.8, rawText = p4Raw, tokens = RhymeTextParser.parseLine(p4Raw, 6.1, 8.8), isHaymaker = true)))

        val project = RhymeProject(
            emcee = "LOONIE",
            title = "4-Page Parity",
            cardTheme = CardTheme.LIGHT,
            showSchemeRail = true,
            showLegend = true,
            pages = listOf(p1, p2, p3, p4),
            clipStartMs = 0L,
            clipEndMs = 9000L
        )
        val total = project.computeRhymeCountSummary()
        val endLive = project.computeRhymeCountSummary(9000L)
        assertEquals(4, total.exactHits)
        assertEquals(2, total.slantHits)
        assertEquals(2, total.callbackHits)
        assertTrue(endLive.exactHits <= total.exactHits)
        assertEquals(total.callbackHits, endLive.callbackHits)

        val drawer = ViralCutCanvasDrawer(context)
        val bmp = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawer.draw(canvas, 1080, 1920, 1000L, project, false) // Page 1
        drawer.draw(canvas, 1080, 1920, 3000L, project, false) // Page 2
        drawer.draw(canvas, 1080, 1920, 5000L, project, false) // Page 3
        drawer.draw(canvas, 1080, 1920, 6100L, project, false) // Page 4 before activation
        drawer.draw(canvas, 1080, 1920, 7600L, project, false) // Page 4 after activation
        bmp.recycle()
    }
}
