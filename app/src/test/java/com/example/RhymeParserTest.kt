package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.test.core.app.ApplicationProvider
import com.example.audio.AudioEnvelopeExtractor
import com.example.audio.BeatTimelineCalculator
import com.example.audio.FreesoundSfxRepository
import com.example.audio.OfflineAudioPreMixer
import com.example.export.SrtExporter
import com.example.media.MediaVaultItem
import com.example.media.MediaVaultRepository
import com.example.media.VaultMediaType
import com.example.model.BeatBreak
import com.example.model.BeatSynthPreset
import com.example.model.CardTheme
import com.example.model.PipCorner
import com.example.model.ProjectMode
import com.example.model.RankingImpactFx
import com.example.model.RankingItem
import com.example.model.RankingOrder
import com.example.model.RankingSfxEvent
import com.example.model.RankingStyle
import com.example.model.RecapFitMode
import com.example.model.RecapScene
import com.example.model.RhymeLine
import com.example.model.RhymePage
import com.example.model.RhymeProject
import com.example.model.RhymeToken
import com.example.model.RhymeVideoFilter
import com.example.model.TimeRangeSec
import com.example.parser.ColorSpanTextParser
import com.example.parser.EmojiRunSplitter
import com.example.parser.JsonImportResult
import com.example.parser.MovieRecapDurationFitter
import com.example.parser.RhymeJsonParser
import com.example.parser.RhymeTextParser
import com.example.render.RankingLayoutHelper
import com.example.render.RankingTimelineHelper
import com.example.render.ReactionLayoutHelper
import com.example.render.RhymeCheckLayoutHelper
import com.example.render.RhymeWordUnitBuilder
import com.example.render.ViralCutCanvasDrawer
import com.example.tts.TtsSilenceTrimmer
import com.example.ui.theme.RhymeColors
import com.example.util.ActionTraceLogger
import com.example.util.TraceTag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RhymeParserTest {

    @Test
    fun multiColorSingleWordPreservesWordGroupIdAndText() {
        val tokens = RhymeTextParser.parseLine(
            rawText = "ka[1@0.95]la[/1][2@1.10]wa[/2][3@1.28]kan[/3] sa gabi",
            lineStartSec = 0.5,
            lineEndSec = 3.0
        )

        val nonSpace = tokens.filter { !it.isWhitespace }
        val firstWordTokens = nonSpace.take(4)
        assertEquals(listOf("ka", "la", "wa", "kan"), firstWordTokens.map { it.text })
        assertEquals(1, firstWordTokens.map { it.wordGroupId }.distinct().size)

        assertEquals(-1L, firstWordTokens[0].triggerMs)
        assertEquals(950L, firstWordTokens[1].triggerMs)
        assertEquals(1100L, firstWordTokens[2].triggerMs)
        assertEquals(1280L, firstWordTokens[3].triggerMs)
        assertTrue(firstWordTokens[1].hasExplicitTimestamp)
        assertFalse(firstWordTokens[0].hasExplicitTimestamp)
    }

    @Test
    fun barLevelAutoInterpolationProducesIncreasingTimestamps() {
        val tokens = RhymeTextParser.parseLine(
            rawText = "Bawat [1]ka[/1][2]la[/2][3]wa[/3][4]kan[/4], galing sa [1]ka[/1][2]wa[/2][4]lan[/4]",
            lineStartSec = 3.0,
            lineEndSec = 6.0
        )
        val tagged = tokens.filter { it.groupIndex != null }
        assertEquals(7, tagged.size)
        for (i in 1 until tagged.size) {
            assertTrue(
                "Expected monotonic triggerMs at $i",
                tagged[i].triggerMs >= tagged[i - 1].triggerMs
            )
            assertTrue(tagged[i].triggerMs in 3000L..6000L)
        }
    }

    @Test
    fun tapStampAndNudgeUpdateExplicitSyllableTiming() {
        val raw = "Bawat [1]ka[/1][2]la[/2][3]wa[/3]"
        val stamped = RhymeTextParser.stampTaggedSyllable(raw, targetTagOrdinal = 1, timestampSec = 4.25)
        assertEquals("Bawat [1]ka[/1][2@4.25]la[/2][3]wa[/3]", stamped)

        val line = RhymeLine(
            startSec = 3.0,
            endSec = 6.0,
            rawText = stamped,
            tokens = RhymeTextParser.parseLine(stamped, 3.0, 6.0)
        )
        val nudged = RhymeTextParser.shiftLineTimestamps(line, -0.10)
        assertEquals(2.90, nudged.startSec, 0.001)
        assertEquals(5.90, nudged.endSec, 0.001)
        assertTrue(nudged.rawText.contains("[2@4.15]la[/2]"))
    }

    @Test
    fun jsonParserStripsMarkdownFencesAndSupportsFlatLinesAndTimeStringsAndBatchArray() {
        val fencedBatch = """
            ```json
            [
              {
                "emcee": "LOONIE",
                "title": "Round 1",
                "card_theme": "dark",
                "clip_start": "08:05.2",
                "clip_end": "08:52.8",
                "split_ratio": 0.60,
                "video_zoom": 1.3,
                "font_scale": 1.1,
                "pages": [
                  {
                    "start": 0.0,
                    "end": 10.0,
                    "lines": [
                      { "start": 0.4, "end": 3.1, "text": "[1@0.95]ma[/1][2@1.10]ga[/2][3@1.28]ling[/3]" }
                    ]
                  }
                ]
              },
              {
                "emcee": "TIPS",
                "clip_start": 540.5,
                "clip_end": 570.0,
                "lines": [
                  { "start": 0.5, "end": 3.5, "text": "Flat [1]lines[/1] shorthand" }
                ]
              }
            ]
            ```
        """.trimIndent()

        val result = RhymeJsonParser.parseJson(fencedBatch)
        assertTrue(result is JsonImportResult.Success)
        val projects = (result as JsonImportResult.Success).projects
        assertEquals(2, projects.size)

        val first = projects[0]
        assertEquals("LOONIE", first.emcee)
        assertEquals(CardTheme.DARK, first.cardTheme)
        assertEquals(485_200L, first.clipStartMs)
        assertEquals(532_800L, first.clipEndMs)
        assertEquals(0.60f, first.splitRatio, 0.001f)
        assertEquals(1.3f, first.videoZoom, 0.001f)
        assertEquals(1.1f, first.fontScale, 0.001f)

        val second = projects[1]
        assertEquals("TIPS", second.emcee)
        assertEquals(540_500L, second.clipStartMs)
        assertEquals(570_000L, second.clipEndMs)
        assertEquals(1, second.pages.size)
        assertEquals(1, second.pages.first().lines.size)
    }

    @Test
    fun timestampParserHandlesHoursMinutesSecondsAndNumeric() {
        assertEquals(3_723_500L, RhymeJsonParser.parseTimeStringToMs("01:02:03.5"))
        assertEquals(485_200L, RhymeJsonParser.parseTimeStringToMs("08:05.2"))
        assertEquals(12_340L, RhymeJsonParser.parseTimeStringToMs("12.34"))
        assertNull(RhymeJsonParser.parseTimeStringToMs("not_a_timestamp"))
    }

    @Test
    fun ttsSilenceTrimmerTrimsBelowMinus42DbfsPreservingPadAndEncodesRiffWav() {
        val sampleRate = 1000
        val channels = 1
        // 500ms silence + 300ms loud signal + 500ms silence = 1300 samples
        val samples = ShortArray(1300) { idx ->
            when {
                idx < 500 -> 10 // well below -42 dBFS (~260)
                idx < 800 -> 12000
                else -> 12
            }
        }
        val trimmed = TtsSilenceTrimmer.trimSilencePcm16(
            samples = samples,
            sampleRate = sampleRate,
            channels = channels,
            thresholdDbfs = -42.0,
            padMs = 60
        )
        // Active frames 500..799 + 60 frames pad before & after => 440..859 = 420 samples
        assertEquals(420, trimmed.size)
        assertEquals(12000.toShort(), trimmed[60])

        val wav = TtsSilenceTrimmer.encodeWavBytes(trimmed, sampleRate = 44100, channels = 1)
        assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(wav, 8, 4, Charsets.US_ASCII))
        assertEquals(44 + trimmed.size * 2, wav.size)
    }

    @Test
    fun movieRecapDurationFitterHandlesTrimSpeedAndMonetizationThreshold() {
        val baseScene = RecapScene(
            sceneId = 1,
            clipStartMs = 10_000L,
            clipEndMs = 14_000L, // 4000ms raw
            narration = "Tumalon siya sa bubong."
        )
        val trimmed = MovieRecapDurationFitter.fitSceneToTts(
            scene = baseScene,
            ttsDurationMs = 3_200L,
            fitMode = RecapFitMode.TRIM,
            sourceVideoDurationMs = 60_000L
        )
        assertEquals(13_200L, trimmed.fittedClipEndMs)
        assertEquals(1.0f, trimmed.playbackSpeed, 0.001f)
        assertFalse(trimmed.exceedsMonetizationThreshold)

        val sped = MovieRecapDurationFitter.fitSceneToTts(
            scene = baseScene,
            ttsDurationMs = 6_500L,
            fitMode = RecapFitMode.SPEED,
            sourceVideoDurationMs = 60_000L
        )
        // rawClipDur (4000) / tts (6500) = 0.615 -> clamped to 0.85f
        assertEquals(0.85f, sped.playbackSpeed, 0.001f)
        assertTrue(sped.exceedsMonetizationThreshold)
    }

    @Test
    fun rankingTimelineHelperHandlesOrdersAndBlackFlashTiming() {
        val items = listOf(1, 6, 2, 5, 4, 3).map { r ->
            RankingItem(rank = r, label = "Clip $r", clipStartMs = 0L, clipEndMs = 3_000L)
        }
        val base = RhymeProject(
            mode = ProjectMode.RANKING,
            rankingFlashMs = 180,
            rankingItems = items
        )

        val customSlots = RankingTimelineHelper.buildTimeline(base.copy(rankingOrder = RankingOrder.CUSTOM_ORDER))
        assertEquals(listOf(1, 6, 2, 5, 4, 3), customSlots.map { it.item.rank })
        // First slot has 0ms flash; second slot starts with 180ms flash at 3000..3180
        assertFalse(customSlots[0].hasFlash)
        assertTrue(customSlots[1].hasFlash)
        assertEquals(3_000L, customSlots[1].flashStartMs)
        assertEquals(3_180L, customSlots[1].slotStartMs)
        assertTrue(RankingTimelineHelper.isInBlackFlash(customSlots[1], 3_050L))
        assertFalse(RankingTimelineHelper.isRankRevealed(customSlots[1], 3_050L))
        assertFalse(RankingTimelineHelper.isInBlackFlash(customSlots[1], 3_200L))
        assertTrue(RankingTimelineHelper.isRankRevealed(customSlots[1], 3_200L))

        val topDown = RankingTimelineHelper.buildTimeline(base.copy(rankingOrder = RankingOrder.TOP_DOWN))
        assertEquals(listOf(1, 2, 3, 4, 5, 6), topDown.map { it.item.rank })

        val countdown = RankingTimelineHelper.buildTimeline(base.copy(rankingOrder = RankingOrder.COUNTDOWN))
        assertEquals(listOf(6, 5, 4, 3, 2, 1), countdown.map { it.item.rank })
    }

    @Test
    fun colorSpanParserAndSfxSynthProduceValidOutputs() {
        val spans = ColorSpanTextParser.parse("[#FACC15]Swimming Pool[/] [#EF4444]Moments[/] 💀")
        assertEquals(4, spans.size)
        assertEquals("Swimming Pool", spans[0].text)
        assertEquals(0xFFFACC15.toInt(), spans[0].colorInt)
        assertEquals(" ", spans[1].text)
        assertEquals("Moments", spans[2].text)
        assertEquals(0xFFEF4444.toInt(), spans[2].colorInt)

        val cues = listOf("WHOOSH_CUT", "SUB_BASS_IMPACT", "POP_CALLOUT")
        for (cue in cues) {
            val pcm = FreesoundSfxRepository.synthesizeCuePcm16(cue)
            assertTrue("Expected non-empty waveform for $cue", pcm.size > 1000)
            val peak = pcm.maxOf { abs(it.toInt()) }
            assertTrue("Expected audible peak for $cue, was $peak", peak > 1000)
        }
    }

    @Test
    fun reactionLayoutHelperComputesAndClampsAllPipCorners() {
        val tl = ReactionLayoutHelper.computePipNormalizedRect(PipCorner.TOP_LEFT, 0.10f) // clamped 0.25f
        val tr = ReactionLayoutHelper.computePipNormalizedRect(PipCorner.TOP_RIGHT, 0.80f) // clamped 0.45f
        val bl = ReactionLayoutHelper.computePipNormalizedRect(PipCorner.BOTTOM_LEFT, 0.34f)
        val br = ReactionLayoutHelper.computePipNormalizedRect(PipCorner.BOTTOM_RIGHT, 0.34f)

        assertEquals(0.25f, tl.right - tl.left, 0.001f)
        assertEquals(0.45f, tr.right - tr.left, 0.001f)
        assertTrue(tl.left < tr.left)
        assertTrue(tl.top < bl.top)
        assertTrue(bl.left < br.left)
        assertEquals(bl.top, br.top, 0.001f)
    }

    @Test
    fun srtExporterAndVaultLookupProduceExpectedResults() {
        val line = RhymeLine(
            startSec = 1.0,
            endSec = 3.5,
            rawText = "Unang [1]lin[/1][2]ya[/2]",
            tokens = RhymeTextParser.parseLine("Unang [1]lin[/1][2]ya[/2]", 1.0, 3.5)
        )
        val rhymeSrt = SrtExporter.generateSrt(
            RhymeProject(
                mode = ProjectMode.RHYME_CHECK,
                pages = listOf(RhymePage(startSec = 0.0, endSec = 5.0, lines = listOf(line)))
            )
        )
        assertTrue(rhymeSrt.contains("00:00:01,000 --> 00:00:03,500"))
        assertTrue(rhymeSrt.contains("Unang linya"))

        val recapSrt = SrtExporter.generateSrt(
            RhymeProject(
                mode = ProjectMode.MOVIE_RECAP,
                scenes = listOf(RecapScene(sceneId = 1, clipStartMs = 0L, clipEndMs = 3_000L, narration = "Nagtago ang bida."))
            )
        )
        assertTrue(recapSrt.contains("Nagtago ang bida."))

        val rankSrt = SrtExporter.generateSrt(
            RhymeProject(
                mode = ProjectMode.RANKING,
                rankingItems = listOf(RankingItem(rank = 1, label = "Goal", clipStartMs = 0L, clipEndMs = 2_000L))
            )
        )
        assertTrue(rankSrt.contains("#1 Goal"))

        val vault = listOf(
            MediaVaultItem("content://1", "MovieFull.mp4", VaultMediaType.VIDEO, 60_000L),
            MediaVaultItem("content://2", "Bruh.mp3", VaultMediaType.AUDIO, 1_200L),
            MediaVaultItem("content://3", "Aegis_Shield.PNG", VaultMediaType.IMAGE, 0L, 640, 640)
        )
        assertNotNull(MediaVaultRepository.findByFilename(vault, "moviefull.mp4", VaultMediaType.VIDEO))
        assertEquals("Bruh.mp3", MediaVaultRepository.findByFilename(vault, "bruh.mp3", VaultMediaType.AUDIO)?.displayName)
        assertNull(MediaVaultRepository.findByFilename(vault, "bruh.mp3", VaultMediaType.VIDEO))
        assertEquals("Aegis_Shield.PNG", MediaVaultRepository.findByFilename(vault, "aegis_shield.png", VaultMediaType.IMAGE)?.displayName)
        assertNull(MediaVaultRepository.findByFilename(vault, "aegis_shield.png", VaultMediaType.VIDEO))
    }

    @Test
    fun emojiRunSplitterSeparatesPlainTextAndComplexEmojiClusters() {
        val runs = EmojiRunSplitter.splitRuns("Foot Save❌ Face Save✅ 💀🔥")
        assertEquals(6, runs.size)
        assertEquals(EmojiRunSplitter.TextRun("Foot Save", isEmoji = false), runs[0])
        assertEquals(EmojiRunSplitter.TextRun("❌", isEmoji = true), runs[1])
        assertEquals(EmojiRunSplitter.TextRun(" Face Save", isEmoji = false), runs[2])
        assertEquals(EmojiRunSplitter.TextRun("✅", isEmoji = true), runs[3])
        assertEquals(EmojiRunSplitter.TextRun(" ", isEmoji = false), runs[4])
        assertEquals(EmojiRunSplitter.TextRun("💀🔥", isEmoji = true), runs[5])

        val keycapRuns = EmojiRunSplitter.splitRuns("1️⃣ Win")
        assertEquals(2, keycapRuns.size)
        assertTrue(keycapRuns[0].isEmoji)
        assertEquals("1️⃣", keycapRuns[0].text)
        assertFalse(keycapRuns[1].isEmoji)
        assertEquals(" Win", keycapRuns[1].text)

        val zwjRuns = EmojiRunSplitter.splitRuns("👨‍👩‍👧 Family")
        assertEquals(2, zwjRuns.size)
        assertTrue(zwjRuns[0].isEmoji)
        assertEquals("👨‍👩‍👧", zwjRuns[0].text)
        assertFalse(zwjRuns[1].isEmoji)
    }

    @Test
    fun rhymePopupJsonParsesBothTopLevelArrayAndInlineLinePopupsAndRoundTrips() {
        val raw = """
            {
              "mode": "rhyme_check",
              "emcee": "BLKD",
              "title": "Isabuhay",
              "popups": [
                {
                  "popup_img": "Aegis_Shield.png",
                  "popup_title": "Aegis Reference",
                  "popup_sub": "Double-meaning Greek shield & Filipino band",
                  "start_sec": 2.0,
                  "end_sec": 5.5
                }
              ],
              "lines": [
                {
                  "start": 1.0,
                  "end": 3.0,
                  "text": "Hawak ang [1]pa[/1][2]na[/2][3]s[/3] at kalasag",
                  "popup_img": "kalasag.jpg",
                  "popup_title": "Kalasag",
                  "popup_sub": "Ancient Filipino shield"
                }
              ]
            }
        """.trimIndent()

        val result = RhymeJsonParser.parseJson(raw)
        assertTrue(result is JsonImportResult.Success)
        val project = (result as JsonImportResult.Success).projects.first()
        assertEquals(2, project.popups.size)
        assertEquals("kalasag.jpg", project.popups[0].imageFilename)
        assertEquals(1.0, project.popups[0].startSec, 0.001)
        assertEquals(3.0, project.popups[0].endSec, 0.001)
        assertEquals("Aegis_Shield.png", project.popups[1].imageFilename)
        assertEquals(2.0, project.popups[1].startSec, 0.001)
        assertEquals(5.5, project.popups[1].endSec, 0.001)

        val reserialized = RhymeJsonParser.toPrettyJson(project)
        val reparsed = RhymeJsonParser.parseJson(reserialized)
        assertTrue(reparsed is JsonImportResult.Success)
        assertEquals(2, (reparsed as JsonImportResult.Success).projects.first().popups.size)
    }

    @Test
    fun offlineAudioPreMixerResamplesAndAppliesDuckingAndSoftLimiter() {
        // 0.5 seconds of 22,050 Hz mono -> should produce 24,000 stereo frames = 48,000 shorts
        val mono22k = ShortArray(11_025) { 8_000 }
        val resampled = OfflineAudioPreMixer.resampleTo48kStereoPcm16(mono22k, srcRate = 22_050, srcChannels = 1)
        assertEquals(48_000, resampled.size)
        assertTrue(resampled[1000] in 7_900..8_100)
        assertEquals(resampled[1000], resampled[1001]) // mono duplicated equally to L/R

        // Mix loud constant track (0..1000ms) with a duck window at 200..600ms (factor 0.2f)
        val bgmFrames = ShortArray(48_000 * 2) { 20_000 }
        val mixed = OfflineAudioPreMixer.mixEventsToPcm16(
            totalDurationMs = 1_000L,
            events = listOf(
                OfflineAudioPreMixer.PcmMixEvent(
                    startMs = 0L,
                    pcm48kStereo = bgmFrames,
                    gain = 1.0f,
                    duckWindows = listOf(OfflineAudioPreMixer.DuckWindow(200L, 600L, factor = 0.2f))
                )
            )
        )
        // Frame at 100ms (un-ducked): ~20,000; Frame at 400ms (ducked 0.2x): ~4,000
        val unDuckedSample = mixed[(4_800) * 2].toInt()
        val duckedSample = mixed[(19_200) * 2].toInt()
        assertTrue("Expected un-ducked sample ~20000, got $unDuckedSample", unDuckedSample in 19_000..21_000)
        assertTrue("Expected ducked sample ~4000, got $duckedSample", duckedSample in 3_500..4_500)
    }

    @Test
    fun pageShiftBy200MsMovesLineAndTagTimestampsCleanly() {
        val raw = "Sample [1@1.00]bar[/1] at [2@1.50]sync[/2]"
        val line = RhymeLine(
            startSec = 0.80,
            endSec = 2.40,
            rawText = raw,
            tokens = RhymeTextParser.parseLine(raw, 0.80, 2.40)
        )
        val shifted = RhymeTextParser.shiftLineTimestamps(line, 0.20)
        assertEquals(1.00, shifted.startSec, 0.001)
        assertEquals(2.60, shifted.endSec, 0.001)
        assertTrue(shifted.rawText.contains("[1@1.20]bar[/1]"))
        assertTrue(shifted.rawText.contains("[2@1.70]sync[/2]"))
    }

    @Test
    fun rhymeCheckThreeLayerGeometryMatches1080x1920StackWithoutOverlap() {
        val bounds = com.example.render.RhymeCheckLayoutHelper.computeBounds(0.54f, 1080, 1920)
        assertEquals(0f, bounds.layer1Top, 0.001f)
        assertEquals(1036.8f, bounds.layer1Bottom, 0.1f)
        assertEquals(bounds.layer1Bottom, bounds.layer2Top, 0.001f)
        assertEquals(240f, bounds.layer2Bottom - bounds.layer2Top, 0.1f)
        assertEquals(bounds.layer2Bottom, bounds.layer3Top, 0.001f)
        assertEquals(643.2f, bounds.layer3Bottom - bounds.layer3Top, 0.1f)
        assertTrue((bounds.layer3Bottom - bounds.layer3Top) >= 604.8f)
    }

    @Test
    fun rhymeCheckThreeLayerGeometryClampsExtremeSplitRatiosSafely() {
        val lowBounds = com.example.render.RhymeCheckLayoutHelper.computeBounds(0.30f, 1080, 1920)
        assertEquals(1920f * 0.48f, lowBounds.layer1Bottom, 0.1f)
        assertEquals(240f, lowBounds.layer2Bottom - lowBounds.layer2Top, 0.1f)
        assertEquals(lowBounds.layer1Bottom, lowBounds.layer2Top, 0.001f)
        assertEquals(lowBounds.layer2Bottom, lowBounds.layer3Top, 0.001f)

        val highBounds = com.example.render.RhymeCheckLayoutHelper.computeBounds(0.65f, 1080, 1920)
        assertEquals(1920f * 0.56f, highBounds.layer1Bottom, 0.1f)
        assertEquals(240f, highBounds.layer2Bottom - highBounds.layer2Top, 0.1f)
        assertEquals(highBounds.layer1Bottom, highBounds.layer2Top, 0.001f)
        assertEquals(highBounds.layer2Bottom, highBounds.layer3Top, 0.001f)
        assertTrue((highBounds.layer3Bottom - highBounds.layer3Top) >= 604.8f)
    }

    @Test
    fun atomicWordUnitsKeepMidWordTaggedSyllablesIndivisible() {
        val raw = "ka[7@1.20]yong[/7] [1@1.50]mag[/1][2@1.65]rap[/2]"
        val tokens = RhymeTextParser.parseLine(raw, 1.0, 2.2)
        // Even if tokens have varied group IDs, space-delimited words stay single atomic units
        val units = RhymeWordUnitBuilder.buildAtomicWordUnits(tokens)
        val wordUnits = units.filter { !it.isWhitespace }
        assertEquals(2, wordUnits.size)
        assertEquals("kayong", wordUnits[0].fullWord)
        assertEquals(2, wordUnits[0].tokens.size)
        assertEquals("magrap", wordUnits[1].fullWord)
        assertEquals(2, wordUnits[1].tokens.size)

        // Also verify zeroed wordGroupIds don't split embedded whitespace-free tokens
        val syntheticTokens = listOf(
            RhymeToken(text = "ka", groupIndex = null, triggerMs = 1000L, wordGroupId = 0),
            RhymeToken(text = "yong", groupIndex = 7, triggerMs = 1200L, wordGroupId = 0),
            RhymeToken(text = " ", groupIndex = null, triggerMs = 1200L, isWhitespace = true, wordGroupId = 0),
            RhymeToken(text = "buhay", groupIndex = 3, triggerMs = 1400L, wordGroupId = 0)
        )
        val syntheticWords = RhymeWordUnitBuilder.buildAtomicWordUnits(syntheticTokens).filter { !it.isWhitespace }
        assertEquals(listOf("kayong", "buhay"), syntheticWords.map { it.fullWord })
    }

    @Test
    fun rhymeColorsContrastInkSelectsAccessibleForegroundForLightAndDarkPills() {
        // Dark pill backgrounds -> white ink
        assertEquals(0xFFFFFFFF.toInt(), RhymeColors.contrastInkForPill(RhymeColors.colorIntForGroup(11, isDarkCard = true))) // Deep Navy
        assertEquals(0xFFFFFFFF.toInt(), RhymeColors.contrastInkForPill(RhymeColors.colorIntForGroup(8, isDarkCard = true)))  // Royal Blue
        assertEquals(0xFFFFFFFF.toInt(), RhymeColors.contrastInkForPill(RhymeColors.colorIntForGroup(9, isDarkCard = true)))  // Deep Indigo
        assertEquals(0xFFFFFFFF.toInt(), RhymeColors.contrastInkForPill(RhymeColors.colorIntForGroup(5, isDarkCard = true)))  // Vivid Purple
        assertEquals(0xFFFFFFFF.toInt(), RhymeColors.contrastInkForPill(RhymeColors.colorIntForGroup(3, isDarkCard = true)))  // Crimson

        // Bright pill backgrounds -> deep charcoal ink (#111827)
        assertEquals(0xFF111827.toInt(), RhymeColors.contrastInkForPill(RhymeColors.colorIntForGroup(1, isDarkCard = true)))  // Electric Gold
        assertEquals(0xFF111827.toInt(), RhymeColors.contrastInkForPill(RhymeColors.colorIntForGroup(2, isDarkCard = true)))  // Electric Cyan
        assertEquals(0xFF111827.toInt(), RhymeColors.contrastInkForPill(RhymeColors.colorIntForGroup(4, isDarkCard = true)))  // Lime
        assertEquals(0xFF111827.toInt(), RhymeColors.contrastInkForPill(RhymeColors.colorIntForGroup(7, isDarkCard = true)))  // Hot Pink
        assertEquals(0xFF111827.toInt(), RhymeColors.contrastInkForPill(RhymeColors.colorIntForGroup(6, isDarkCard = true)))  // Orange

        // Light card palette stays #111827 for pastel/bright markers
        for (g in 1..12) {
            assertEquals(0xFF111827.toInt(), RhymeColors.contrastInkForPill(RhymeColors.colorIntForGroup(g, isDarkCard = false)))
        }
    }

    @Test
    fun rhymeCheckJsonSupportsOptionalPolishFieldsAndBackwardsCompatibility() {
        val legacyJson = """
            {
              "mode": "rhyme_check",
              "title": "Loonie vs Tipsy D",
              "emcee": "Loonie",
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
        val legacyRes = RhymeJsonParser.parseJson(legacyJson)
        assertTrue(legacyRes is JsonImportResult.Success)
        val legacyProj = (legacyRes as JsonImportResult.Success).projects.first()
        assertEquals("", legacyProj.hookBanner)
        assertEquals("", legacyProj.outroCta)
        assertTrue(legacyProj.popupSfxEnabled)
        assertFalse(legacyProj.pages.first().lines.first().isHaymaker)

        val upgradedJson = """
            {
              "mode": "rhyme_check",
              "title": "Loonie vs Tipsy D",
              "emcee": "Loonie",
              "hook_banner": "16-BAR MULTI STREAK",
              "outro_cta": "Sino panalo sa round na to?",
              "popup_sfx": false,
              "clip_start": 0.0,
              "clip_end": 10.0,
              "pages": [
                {
                  "start": 0.0,
                  "end": 10.0,
                  "lines": [
                    { "start": 0.5, "end": 3.0, "text": "Haymaker [1@1.20]punch[/1]", "haymaker": true }
                  ]
                }
              ]
            }
        """.trimIndent()
        val upgradedRes = RhymeJsonParser.parseJson(upgradedJson)
        assertTrue(upgradedRes is JsonImportResult.Success)
        val upgradedProj = (upgradedRes as JsonImportResult.Success).projects.first()
        assertEquals("16-BAR MULTI STREAK", upgradedProj.hookBanner)
        assertEquals("Sino panalo sa round na to?", upgradedProj.outroCta)
        assertFalse(upgradedProj.popupSfxEnabled)
        assertTrue(upgradedProj.pages.first().lines.first().isHaymaker)

        // Round-trip serialization preserves new optional fields cleanly
        val reParsed = RhymeJsonParser.parseJson(RhymeJsonParser.toPrettyJson(upgradedProj))
        assertTrue(reParsed is JsonImportResult.Success)
        val roundTripped = (reParsed as JsonImportResult.Success).projects.first()
        assertEquals("16-BAR MULTI STREAK", roundTripped.hookBanner)
        assertEquals("Sino panalo sa round na to?", roundTripped.outroCta)
        assertFalse(roundTripped.popupSfxEnabled)
        assertTrue(roundTripped.pages.first().lines.first().isHaymaker)
    }

    @Test
    fun haymakerZoomPunchFactorPeaksDuringHaymakerBarAndReturnsToOneOutside() {
        val project = RhymeProject(
            mode = ProjectMode.RHYME_CHECK,
            pages = listOf(
                RhymePage(
                    startSec = 0.0,
                    endSec = 5.0,
                    lines = listOf(
                        RhymeLine(
                            startSec = 0.0,
                            endSec = 2.0,
                            rawText = "Setup bar",
                            tokens = RhymeTextParser.parseLine("Setup bar", 0.0, 2.0),
                            isHaymaker = false
                        ),
                        RhymeLine(
                            startSec = 2.0,
                            endSec = 4.0,
                            rawText = "Haymaker bar",
                            tokens = RhymeTextParser.parseLine("Haymaker bar", 2.0, 4.0),
                            isHaymaker = true
                        )
                    )
                )
            )
        )
        assertEquals(1.0f, RhymeCheckLayoutHelper.computeHaymakerPunchFactor(project, 1_000L), 0.0001f)
        val peakFactor = RhymeCheckLayoutHelper.computeHaymakerPunchFactor(project, 2_560L) // 28% into [2000..4000]
        assertTrue("Expected zoom punch peak ~1.07f, got $peakFactor", peakFactor in 1.06f..1.071f)
        assertEquals(1.0f, RhymeCheckLayoutHelper.computeHaymakerPunchFactor(project, 4_100L), 0.0001f)
    }

    @Test
    fun audioEnvelopeExtractorDistinguishesQuietAndLoudSegments() {
        val totalFrames = 48_000 // 1s @ 48kHz stereo
        val pcm = ShortArray(totalFrames * 2)
        for (f in 0 until totalFrames) {
            val amp = if (f < totalFrames / 2) 1_000 else 24_000
            val s = (if ((f / 20) % 2 == 0) amp else -amp).toShort()
            pcm[f * 2] = s
            pcm[f * 2 + 1] = s
        }
        val env = AudioEnvelopeExtractor.computeRmsEnvelope(pcm, channels = 2, binCount = 24)
        assertEquals(24, env.size)
        val quietAvg = env.take(10).average()
        val loudAvg = env.takeLast(10).average()
        assertTrue("Loud segment ($loudAvg) should exceed quiet segment ($quietAvg)", loudAvg > quietAvg * 2.5)
        assertTrue(env.all { it in 0.0f..1.0f })
    }

    @Test
    fun rankingJsonSupportsLegacySfxAndFlashSfxAndLayeredSfxEventsWithRoundTrip() {
        val legacyRaw = """
            {
              "mode": "ranking",
              "title": "Top 2 Moments",
              "sfx_volume": 0.65,
              "flash_ms": 150,
              "items": [
                {
                  "rank": 2,
                  "label": "Nice Save",
                  "clip_start": 0.0,
                  "clip_end": 3.0,
                  "sfx": "WHOOSH_CUT",
                  "sfx_offset": 0.4
                }
              ]
            }
        """.trimIndent()

        val legacyRes = RhymeJsonParser.parseJson(legacyRaw)
        assertTrue(legacyRes is JsonImportResult.Success)
        val legacyProj = (legacyRes as JsonImportResult.Success).projects.first()
        assertEquals("", legacyProj.rankingFlashSfx)
        assertEquals(0.80f, legacyProj.rankingFlashSfxVolume, 0.001f)
        val legacyItem = legacyProj.rankingItems.first()
        assertTrue(legacyItem.sfxEvents.isEmpty())
        val legacyResolved = legacyItem.resolvedSfxEvents(legacyProj.sfxVolume)
        assertEquals(1, legacyResolved.size)
        assertEquals("WHOOSH_CUT", legacyResolved[0].sfxCue)
        assertEquals(0.4f, legacyResolved[0].offsetSec, 0.001f)
        assertEquals(0.65f, legacyResolved[0].volume ?: 0f, 0.001f)

        val upgradedRaw = """
            {
              "mode": "ranking",
              "title": "Top Moments",
              "sfx_volume": 0.72,
              "flash_ms": 160,
              "flash_sfx": "SUB_BASS_IMPACT",
              "flash_sfx_volume": 0.88,
              "items": [
                {
                  "rank": 2,
                  "label": "Double Impact 💀",
                  "clip_start": 0.0,
                  "clip_end": 3.0,
                  "sfx_events": [
                    { "sfx": "WHOOSH_CUT", "offset": 0.0, "volume": 0.90 },
                    { "sfx": "POP_CALLOUT", "offset": 1.25 },
                    { "sfx": "DRAMATIC_BOOM", "offset": 9.5, "volume": 0.50 }
                  ]
                }
              ]
            }
        """.trimIndent()

        val upgradedRes = RhymeJsonParser.parseJson(upgradedRaw)
        assertTrue(upgradedRes is JsonImportResult.Success)
        val upgradedProj = (upgradedRes as JsonImportResult.Success).projects.first()
        assertEquals("SUB_BASS_IMPACT", upgradedProj.rankingFlashSfx)
        assertEquals(0.88f, upgradedProj.rankingFlashSfxVolume, 0.001f)

        val item = upgradedProj.rankingItems.first()
        assertEquals(3, item.sfxEvents.size)
        assertEquals("WHOOSH_CUT", item.sfxEvents[0].sfxCue)
        assertEquals(0.90f, item.sfxEvents[0].volume ?: 0f, 0.001f)
        assertNull(item.sfxEvents[1].volume) // Inherits root sfx_volume at mix/preview time
        assertEquals(3.0f, item.sfxEvents[2].offsetSec, 0.001f) // Clamped to clipDurationMs (3.0s)

        val roundTrip = RhymeJsonParser.parseJson(RhymeJsonParser.toPrettyJson(upgradedProj))
        assertTrue(roundTrip is JsonImportResult.Success)
        val rtProj = (roundTrip as JsonImportResult.Success).projects.first()
        assertEquals("SUB_BASS_IMPACT", rtProj.rankingFlashSfx)
        assertEquals(0.88f, rtProj.rankingFlashSfxVolume, 0.001f)
        assertEquals(3, rtProj.rankingItems.first().sfxEvents.size)
        assertNull(rtProj.rankingItems.first().sfxEvents[1].volume)

        val schema = RhymeJsonParser.aiSchemaForMode(ProjectMode.RANKING)
        assertTrue(schema.contains("\"flash_sfx\""))
        assertTrue(schema.contains("\"flash_sfx_volume\""))
        assertTrue(schema.contains("\"sfx_events\""))
    }

    @Test
    fun rankingSfxSchedulerFiresFlashSfxAtCutBoundariesOnlyAndLayersAllItemEvents() {
        val project = RhymeProject(
            mode = ProjectMode.RANKING,
            rankingOrder = RankingOrder.CUSTOM_ORDER,
            rankingFlashMs = 150,
            rankingFlashSfx = "SUB_BASS_IMPACT",
            rankingFlashSfxVolume = 0.85f,
            sfxVolume = 0.60f,
            rankingItems = listOf(
                RankingItem(
                    rank = 2,
                    label = "Slot 2",
                    clipStartMs = 0L,
                    clipEndMs = 3_000L,
                    sfxEvents = listOf(
                        RankingSfxEvent("WHOOSH_CUT", offsetSec = 0.2f, volume = 0.90f),
                        RankingSfxEvent("POP_CALLOUT", offsetSec = 1.5f, volume = null)
                    )
                ),
                RankingItem(
                    rank = 1,
                    label = "Slot 1",
                    clipStartMs = 0L,
                    clipEndMs = 4_000L,
                    sfxCue = "DING_SUCCESS",
                    sfxOffsetSec = 0.5f
                )
            )
        )

        val schedule = OfflineAudioPreMixer.computeRankingSfxSchedule(project)
        val flashEvents = schedule.filter { it.isFlashTransition }
        // Only fires at cut boundary between clip 0 and clip 1 (never at 0ms before clip 0)
        assertEquals(1, flashEvents.size)
        assertEquals(3_000L, flashEvents[0].triggerMs)
        assertEquals("SUB_BASS_IMPACT", flashEvents[0].cue)
        assertEquals(0.85f, flashEvents[0].gain, 0.001f)

        val itemEvents = schedule.filter { !it.isFlashTransition }
        assertEquals(3, itemEvents.size)
        assertEquals(200L, itemEvents[0].triggerMs)
        assertEquals(0.90f, itemEvents[0].gain, 0.001f)
        assertEquals(1_500L, itemEvents[1].triggerMs)
        assertEquals(0.60f, itemEvents[1].gain, 0.001f) // inherited root sfx_volume
        // Clip 1 starts at 3000ms flash + 150ms flashMs = 3150ms; +500ms offset = 3650ms
        assertEquals(3_650L, itemEvents[2].triggerMs)
        assertEquals("DING_SUCCESS", itemEvents[2].cue)

        // Single-item project must NOT emit flash_sfx
        val singleItemSchedule = OfflineAudioPreMixer.computeRankingSfxSchedule(
            project.copy(rankingItems = project.rankingItems.take(1))
        )
        assertTrue(singleItemSchedule.none { it.isFlashTransition })
    }

    @Test
    fun rankingDrawerRenders10SideListItemsAndCenterPopIntroWithoutOverlap() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val drawer = ViralCutCanvasDrawer(context)
        val items = (1..10).map { r ->
            RankingItem(
                rank = r,
                label = if (r == 10) "Tenth Place\nTwo Lines 💀" else "Moment #$r 🔥",
                clipStartMs = 0L,
                clipEndMs = 2_000L
            )
        }
        val project = RhymeProject(
            mode = ProjectMode.RANKING,
            rankingStyle = RankingStyle.SIDE_LIST,
            rankingOrder = RankingOrder.TOP_DOWN,
            rankingTotalSlots = 10,
            rankingCenterPopIntro = true,
            rankingTitleLine1 = "TOP 10 MOMENTS",
            rankingTitleLine2 = "[#FACC15]VIRAL EDITION[/]",
            rankingItems = items
        )
        val geo10 = RankingLayoutHelper.computeSideListGeometry(totalSlots = 10, width = 1080, height = 1920)
        // Center pop sits at ~65% (between 62% and 68% = 1190..1305)
        assertTrue(geo10.centerPopCenterY in (1920f * 0.62f)..(1920f * 0.68f))
        // Even with 10 slots and 2-line labels, side_list ink ends well above the 62% center-pop band
        assertTrue(
            "Expected 10-slot side_list bottom (${geo10.maxSideListInkBottomY}) above center-pop zone (${1920f * 0.60f})",
            geo10.maxSideListInkBottomY < 1920f * 0.60f
        )

        val bmp = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bmp)
            val slot10StartMs = RankingTimelineHelper.buildTimeline(project).last().slotStartMs
            drawer.draw(
                canvas = canvas,
                width = 1080,
                height = 1920,
                relativeTimeMs = slot10StartMs + 120L,
                project = project,
                clearBottomToTransparent = true
            )
        } finally {
            bmp.recycle()
        }
    }

    @Test
    fun multiEpisodeJsonWrapperParsesAllEpisodesAndDetectsCount() {
        ActionTraceLogger.clear()
        val raw = """
            {
              "episodes": [
                {
                  "mode": "ranking",
                  "title": "Episode 1",
                  "items": [
                    { "rank": 2, "label": "Clip A", "clip_start": 0.0, "clip_end": 3.0 },
                    { "rank": 1, "label": "Clip B", "clip_start": 3.0, "clip_end": 6.0 }
                  ]
                },
                {
                  "mode": "rhyme_check",
                  "emcee": "Loonie",
                  "title": "Episode 2",
                  "clip_start": 0.0,
                  "clip_end": 5.0,
                  "lines": [
                    { "start": 0.5, "end": 2.5, "text": "Test [1@1.00]rhyme[/1]" }
                  ]
                }
              ]
            }
        """.trimIndent()
        assertEquals(2, RhymeJsonParser.detectEpisodeCount(raw))
        val res = RhymeJsonParser.parseJson(raw)
        assertTrue(res is JsonImportResult.Success)
        val projects = (res as JsonImportResult.Success).projects
        assertEquals(2, projects.size)
        assertEquals("Episode 1", projects[0].title)
        assertEquals(ProjectMode.RANKING, projects[0].mode)
        assertEquals("Episode 2", projects[1].title)
        assertEquals(ProjectMode.RHYME_CHECK, projects[1].mode)
        assertTrue(ActionTraceLogger.entries.value.any { it.tag == TraceTag.JSON_PARSE })
    }

    @Test
    fun strictJsonKeyValidatorFlagsCommonMistakesAndClampedDurations() {
        ActionTraceLogger.clear()
        val badRankingRaw = """
            {
              "mode": "ranking",
              "title": "Typo Check",
              "clips": [
                { "rank": 1, "label": "Only Clip", "clip_start": 0.0, "clip_end": 2.0 }
              ]
            }
        """.trimIndent()
        val rankRes = RhymeJsonParser.parseJson(badRankingRaw)
        assertTrue(rankRes is JsonImportResult.Success)
        val rankSuccess = rankRes as JsonImportResult.Success
        assertTrue(
            "Expected strict validator hint for 'clips' vs 'items'",
            rankSuccess.warnings.any { it.contains("clips", ignoreCase = true) && it.contains("items", ignoreCase = true) }
        )

        val clampedRankingRaw = """
            {
              "mode": "ranking",
              "title": "Clamped Check",
              "items": [
                { "rank": 1, "label": "Inverted Clip", "clip_start": 5.0, "clip_end": 2.0 }
              ]
            }
        """.trimIndent()
        val clampedRes = RhymeJsonParser.parseJson(clampedRankingRaw) as JsonImportResult.Success
        assertTrue(
            "Expected clamped duration warning",
            clampedRes.warnings.any { it.contains("clamp", ignoreCase = true) }
        )
        assertTrue(ActionTraceLogger.entries.value.any { it.tag == TraceTag.DURATION_CLAMP })

        val badRhymeRaw = """
            {
              "mode": "rhyme_check",
              "emcee": "Emcee",
              "clip_start": 0.0,
              "clip_end": 6.0,
              "bars": [
                { "text": "Missing start and end" }
              ]
            }
        """.trimIndent()
        val rhymeRes = RhymeJsonParser.parseJson(badRhymeRaw)
        assertTrue(rhymeRes is JsonImportResult.Success)
        val rhymeWarnings = (rhymeRes as JsonImportResult.Success).warnings
        assertTrue(
            "Expected validator hint for 'bars' vs 'lines'",
            rhymeWarnings.any { it.contains("bars", ignoreCase = true) && it.contains("lines", ignoreCase = true) }
        )
    }

    @Test
    fun rankingCreatorUpgradeFieldsParseAndRoundTripSafely() {
        val raw = """
            {
              "mode": "ranking",
              "title": "Creator Upgrades",
              "sfx_cut_on_transition": false,
              "flash_ms": 150,
              "items": [
                {
                  "rank": 2,
                  "label": "Big Hit",
                  "clip_start": 0.0,
                  "clip_end": 4.0,
                  "sfx": "SUB_BASS_IMPACT",
                  "sfx_offset": 0.5,
                  "impact_fx": "zoom_punch",
                  "bleep_ranges": [
                    { "start": 1.1, "end": 1.6 }
                  ]
                },
                {
                  "rank": 1,
                  "label": "Shaker",
                  "clip_start": 0.0,
                  "clip_end": 3.0,
                  "impact_fx": "micro_shake"
                }
              ]
            }
        """.trimIndent()

        val res = RhymeJsonParser.parseJson(raw)
        assertTrue(res is JsonImportResult.Success)
        val proj = (res as JsonImportResult.Success).projects.first()
        assertFalse(proj.rankingSfxCutOnTransition)
        assertEquals(RankingImpactFx.ZOOM_PUNCH, proj.rankingItems[0].impactFx)
        assertEquals(1, proj.rankingItems[0].bleepRanges.size)
        assertEquals(1.1, proj.rankingItems[0].bleepRanges[0].startSec, 0.001)
        assertEquals(1.6, proj.rankingItems[0].bleepRanges[0].endSec, 0.001)
        assertEquals(RankingImpactFx.MICRO_SHAKE, proj.rankingItems[1].impactFx)
        assertTrue(proj.rankingItems[1].bleepRanges.isEmpty())

        val reparsed = RhymeJsonParser.parseJson(RhymeJsonParser.toPrettyJson(proj))
        assertTrue(reparsed is JsonImportResult.Success)
        val rt = (reparsed as JsonImportResult.Success).projects.first()
        assertFalse(rt.rankingSfxCutOnTransition)
        assertEquals(RankingImpactFx.ZOOM_PUNCH, rt.rankingItems[0].impactFx)
        assertEquals(1, rt.rankingItems[0].bleepRanges.size)
        assertEquals(RankingImpactFx.MICRO_SHAKE, rt.rankingItems[1].impactFx)
    }

    @Test
    fun rankingImpactTransformComputesZoomPunchAndMicroShakeInside160msWindow() {
        val zoomAtPeak = RankingTimelineHelper.computeImpactTransformForOffset(RankingImpactFx.ZOOM_PUNCH, 44L)
        assertTrue("Expected zoom punch scale > 1.04 inside 160ms beat, was ${zoomAtPeak.scale}", zoomAtPeak.scale > 1.04f)
        val zoomAfter = RankingTimelineHelper.computeImpactTransformForOffset(RankingImpactFx.ZOOM_PUNCH, 200L)
        assertEquals(1.0f, zoomAfter.scale, 0.0001f)

        val shakeInside = RankingTimelineHelper.computeImpactTransformForOffset(RankingImpactFx.MICRO_SHAKE, 25L, 1080f)
        assertTrue(
            "Expected non-zero shake translation inside 160ms beat",
            abs(shakeInside.translateXPx) > 0.5f || abs(shakeInside.translateYPx) > 0.5f
        )
        val shakeAfter = RankingTimelineHelper.computeImpactTransformForOffset(RankingImpactFx.MICRO_SHAKE, 180L, 1080f)
        assertEquals(0f, shakeAfter.translateXPx, 0.0001f)
        assertEquals(0f, shakeAfter.translateYPx, 0.0001f)
    }

    @Test
    fun rhymeCheckBeatAndVisualFxJsonParsesClampsSortsAndRoundTrips() {
        val raw = """
            {
              "mode": "rhyme_check",
              "emcee": "ABRA",
              "title": "Round 1",
              "clip_start": 0.0,
              "clip_end": 12.0,
              "beat": "BoomBap_90bpm.mp3",
              "beat_bpm": 90.0,
              "beat_speed": 1.35,
              "beat_offset_ms": -2500,
              "beat_volume": 0.45,
              "beat_ducking": false,
              "video_filter": "cypher_dark",
              "haymaker_shake": false,
              "haymaker_sfx": "SUB_BASS_IMPACT",
              "beat_breaks": [
                { "start": 6.0, "end": 7.5, "resume_at": 1.2, "sfx": "WHOOSH_CUT" },
                { "start": 2.0, "end": 3.5, "resume_at": 0.0 },
                { "start": 8.0, "end": 7.5 }
              ],
              "lines": [
                { "start": 1.0, "end": 3.0, "text": "Unang [1@1.20]bara[/1]", "haymaker": true }
              ]
            }
        """.trimIndent()

        val res = RhymeJsonParser.parseJson(raw)
        assertTrue(res is JsonImportResult.Success)
        val success = res as JsonImportResult.Success
        val proj = success.projects.first()

        assertEquals("BoomBap_90bpm.mp3", proj.beatFilename)
        assertEquals(90.0f, proj.beatBpm, 0.01f)
        assertEquals(1.15f, proj.beatSpeed, 0.001f) // clamped
        assertEquals(-2000L, proj.beatOffsetMs) // clamped
        assertEquals(0.45f, proj.beatVolume, 0.001f)
        assertFalse(proj.beatDucking)
        assertEquals(RhymeVideoFilter.CYPHER_DARK, proj.videoFilter)
        assertFalse(proj.haymakerShake)
        assertEquals("SUB_BASS_IMPACT", proj.haymakerSfx)

        // Sorted ascending, invalid end <= start ignored
        assertEquals(2, proj.beatBreaks.size)
        assertEquals(2.0, proj.beatBreaks[0].startSec, 0.001)
        assertEquals(6.0, proj.beatBreaks[1].startSec, 0.001)
        assertEquals(1.2, proj.beatBreaks[1].resumeAtSec, 0.001)
        assertEquals("WHOOSH_CUT", proj.beatBreaks[1].sfx)

        assertTrue(success.warnings.any { it.contains("beat_speed", ignoreCase = true) })
        assertTrue(success.warnings.any { it.contains("beat_offset_ms", ignoreCase = true) })
        assertTrue(success.warnings.any { it.contains("beat_breaks", ignoreCase = true) })

        val roundTrip = RhymeJsonParser.parseJson(RhymeJsonParser.toPrettyJson(proj))
        assertTrue(roundTrip is JsonImportResult.Success)
        val rt = (roundTrip as JsonImportResult.Success).projects.first()
        assertEquals("BoomBap_90bpm.mp3", rt.beatFilename)
        assertEquals(RhymeVideoFilter.CYPHER_DARK, rt.videoFilter)
        assertFalse(rt.haymakerShake)
        assertEquals("SUB_BASS_IMPACT", rt.haymakerSfx)
        assertEquals(2, rt.beatBreaks.size)
    }

    @Test
    fun beatTimelineCalculatorComputesOffsetSpeedFadeMuteAndResumeReset() {
        val breaks = listOf(
            com.example.model.BeatBreak(startSec = 2.0, endSec = 3.5, resumeAtSec = 0.8)
        )
        // Before break at 1.0s with +200ms initial offset and 1.1x speed over 4.0s beat: 0.2 + (1.0 * 1.1) = 1.30s
        val pre = BeatTimelineCalculator.evaluate(
            clipTimeSec = 1.0,
            beatDurationSec = 4.0,
            beatSpeed = 1.1f,
            beatOffsetMs = 200L,
            beatBreaks = breaks
        )
        assertFalse(pre.isMutedByBreak)
        assertEquals(1.0f, pre.breakGain, 0.001f)
        assertEquals(1.30, pre.beatSourcePosSec, 0.005)
        assertEquals(0, pre.completedBreakCount)

        // Mid fade-out ramp at 1.975s (~50% gain just before 2.0s drop)
        val fadeOut = BeatTimelineCalculator.evaluate(1.975, 4.0, 1.0f, 0L, breaks)
        assertTrue("Expected partial fade-out gain, got ${fadeOut.breakGain}", fadeOut.breakGain in 0.40f..0.60f)

        // Deep inside break at 2.75s -> muted
        val muted = BeatTimelineCalculator.evaluate(2.75, 4.0, 1.0f, 0L, breaks)
        assertTrue(muted.isMutedByBreak)
        assertEquals(0.0f, muted.breakGain, 0.001f)

        // Fade-in just after end (3.525s) -> completedBreakCount = 1, position resumed from resumeAtSec = 0.8 + 0.025 = 0.825
        val resumed = BeatTimelineCalculator.evaluate(3.525, 4.0, 1.0f, 0L, breaks)
        assertFalse(resumed.isMutedByBreak)
        assertEquals(1, resumed.completedBreakCount)
        assertEquals(0.825, resumed.beatSourcePosSec, 0.005)
        assertTrue(resumed.breakGain in 0.40f..0.60f)

        // Circular drift across 4000ms wrap boundary: 3990ms vs 10ms = 20ms drift
        assertEquals(20L, BeatTimelineCalculator.circularDriftMs(3990L, 10L, 4000L))
    }

    @Test
    fun rhymeCheckHaymakerShakeAndBeatPillRenderCleanly() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val drawer = ViralCutCanvasDrawer(context)
        val project = RhymeProject(
            mode = ProjectMode.RHYME_CHECK,
            emcee = "BLKD",
            title = "Cypher Round",
            beatFilename = "BoomBap.mp3",
            beatBpm = 92f,
            videoFilter = RhymeVideoFilter.CYPHER_DARK,
            haymakerShake = true,
            pages = listOf(
                RhymePage(
                    startSec = 0.0,
                    endSec = 5.0,
                    lines = listOf(
                        RhymeLine(
                            startSec = 1.0,
                            endSec = 3.0,
                            rawText = "Haymaker [1@1.20]bar[/1]",
                            tokens = RhymeTextParser.parseLine("Haymaker [1@1.20]bar[/1]", 1.0, 3.0),
                            isHaymaker = true
                        )
                    )
                )
            )
        )
        val (sx, sy) = RhymeCheckLayoutHelper.computeHaymakerShake(project, 1_030L, 1080f)
        assertTrue("Expected non-zero shake during first 120ms", abs(sx) > 0.2f || abs(sy) > 0.2f)
        assertEquals(0f to 0f, RhymeCheckLayoutHelper.computeHaymakerShake(project.copy(haymakerShake = false), 1_030L, 1080f))
        assertEquals(0f to 0f, RhymeCheckLayoutHelper.computeHaymakerShake(project, 1_250L, 1080f))

        val bmp = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bmp)
            drawer.draw(canvas, 1080, 1920, 1_030L, project, clearBottomToTransparent = true)
            drawer.draw(canvas, 1080, 1920, 1_030L, project.copy(videoFilter = RhymeVideoFilter.NOIR), clearBottomToTransparent = true)
        } finally {
            bmp.recycle()
        }
    }

    @Test
    fun rhymeCheckBeatSynthAndTapeStopJsonParsesClampsAndRoundTripsWithoutLeakingLabel() {
        val raw = """
            {
              "mode": "rhyme_check",
              "emcee": "LOONIE",
              "title": "Synth Beat Check",
              "clip_start": 0.0,
              "clip_end": 16.0,
              "beat_volume": 0.34,
              "beat_ducking": true,
              "beat_breaks": [
                { "start": 4.0, "end": 5.5, "resume_at": 0.0, "sfx": "WHOOSH_CUT", "fx": "tape_stop" }
              ],
              "beat_synth": {
                "preset": "griselda_boombap",
                "bpm": 200.0,
                "swing": 0.58,
                "bars": 12,
                "vinyl_crackle": 0.14,
                "lofi_grit": 0.20,
                "sidechain_duck": 0.60,
                "snare_reverb": 0.25,
                "bass_glide_ms": 80.0,
                "kick": "x..o....x.x..o..",
                "snare": "....x.......x...",
                "hat": "x.o.x.o.x.o.x.o.",
                "bar_fills": [
                  { "bar": 4, "snare": "....x....xxx.xxx" }
                ],
                "bass_notes": ["C2", "C2->G#1", "F1", ""],
                "chords": ["Cm7", "Abmaj7", "Fm7", "G7"],
                "snare_sample": "gritty_snare.wav"
              },
              "lines": [
                { "start": 1.0, "end": 3.5, "text": "Multis [1@1.30]galaw[/1] sa beat" }
              ]
            }
        """.trimIndent()

        val res = RhymeJsonParser.parseJson(raw)
        assertTrue(res is JsonImportResult.Success)
        val success = res as JsonImportResult.Success
        val proj = success.projects.first().copy(beatLabel = "Synth · Griselda 86")

        assertEquals("", proj.beatFilename)
        assertTrue(proj.hasBeatConfig)
        assertNotNull(proj.beatSynth)
        val synth = proj.beatSynth!!
        assertEquals(BeatSynthPreset.GRISELDA_BOOMBAP, synth.presetEnum)
        assertEquals(170f, synth.bpm, 0.01f) // clamped from 200
        assertEquals(8, synth.bars) // clamped from 12
        assertEquals(1, synth.barFills.size)
        assertEquals(4, synth.barFills[0].bar)
        assertEquals("gritty_snare.wav", synth.snareSample)
        assertEquals("tape_stop", proj.beatBreaks.first().fx)
        assertTrue(proj.beatBreaks.first().isTapeStop)
        assertEquals(170f, proj.effectiveBeatBpm, 0.01f)

        assertTrue(success.warnings.any { it.contains("beat_synth.bpm", ignoreCase = true) })
        assertTrue(success.warnings.any { it.contains("beat_synth.bars", ignoreCase = true) })

        // Round-trip serialization must NOT leak UI beatLabel into "beat" when beatSynth != null
        val pretty = RhymeJsonParser.toPrettyJson(proj)
        assertFalse("UI label must not leak into JSON beat field", pretty.contains("Synth · Griselda 86"))

        val reparsed = RhymeJsonParser.parseJson(pretty)
        assertTrue(reparsed is JsonImportResult.Success)
        val rt = (reparsed as JsonImportResult.Success).projects.first()
        assertEquals("", rt.beatFilename)
        assertNotNull(rt.beatSynth)
        assertEquals("tape_stop", rt.beatBreaks.first().fx)
        assertEquals("gritty_snare.wav", rt.beatSynth!!.snareSample)

        // Schema doc check
        val schema = RhymeJsonParser.aiSchemaForMode(ProjectMode.RHYME_CHECK)
        assertTrue(schema.contains("\"beat_synth\""))
        assertTrue(schema.contains("\"tape_stop\""))
        assertTrue(schema.contains("\"bar_fills\""))
    }

    @Test
    fun tapeStopTimelineDeceleratesIntoBreakAndCanvasDrawerRendersSynthBeatPulse() {
        val breaks = listOf(
            BeatBreak(startSec = 2.0, endSec = 3.5, resumeAtSec = 0.0, fx = "tape_stop")
        )
        // Before 280ms tape-stop window (1.5s): normal speed, full gain
        val normal = BeatTimelineCalculator.evaluate(1.50, 4.0, 1.0f, 0L, breaks)
        assertFalse(normal.isTapeStopping)
        assertEquals(1.0f, normal.tapeStopSpeedFactor, 0.001f)
        assertEquals(1.0f, normal.breakGain, 0.001f)

        // Inside tape-stop deceleration zone (1.86s -> halfway through 280ms ramp, outside 40ms tail fade)
        val midSlow = BeatTimelineCalculator.evaluate(1.86, 4.0, 1.0f, 0L, breaks)
        assertTrue(midSlow.isTapeStopping)
        assertTrue("Expected slowed speed < 0.85f, got ${midSlow.tapeStopSpeedFactor}", midSlow.tapeStopSpeedFactor in 0.10f..0.85f)
        assertEquals(1.0f, midSlow.breakGain, 0.001f)

        // Inside 40ms tail fade right before 2.0s (1.98s -> speed very low + gain fading)
        val tailSlow = BeatTimelineCalculator.evaluate(1.98, 4.0, 1.0f, 0L, breaks)
        assertTrue(tailSlow.isTapeStopping)
        assertTrue(tailSlow.tapeStopSpeedFactor < midSlow.tapeStopSpeedFactor)
        assertTrue("Expected tail fade gain < 0.7f, got ${tailSlow.breakGain}", tailSlow.breakGain < 0.7f)

        // Inside break [2.0..3.5): muted
        val muted = BeatTimelineCalculator.evaluate(2.50, 4.0, 1.0f, 0L, breaks)
        assertTrue(muted.isMutedByBreak)
        assertEquals(0f, muted.breakGain, 0.001f)

        // Draw Canvas with BeatSynth active & verify clean execution across kick & break frames
        val context = ApplicationProvider.getApplicationContext<Context>()
        val drawer = ViralCutCanvasDrawer(context)
        val synthProj = RhymeProject(
            mode = ProjectMode.RHYME_CHECK,
            emcee = "BLKD",
            title = "Beat Grid Pulse",
            beatSynth = com.example.model.BeatSynthConfig.fromPreset(BeatSynthPreset.CLASSIC_BOOMBAP),
            beatBreaks = breaks,
            pages = listOf(
                RhymePage(
                    startSec = 0.0,
                    endSec = 5.0,
                    lines = listOf(
                        RhymeLine(
                            startSec = 0.2,
                            endSec = 4.0,
                            rawText = "Bar [1@0.60]pulse[/1]",
                            tokens = RhymeTextParser.parseLine("Bar [1@0.60]pulse[/1]", 0.2, 4.0)
                        )
                    )
                )
            )
        )
        val bmp = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bmp)
            drawer.draw(canvas, 1080, 1920, 667L, synthProj, clearBottomToTransparent = true)
            drawer.draw(canvas, 1080, 1920, 2_500L, synthProj, clearBottomToTransparent = true)
        } finally {
            bmp.recycle()
        }
    }

    @Test
    fun rankingShowCommentaryCaptionsDefaultsTrueAndSuppressesCaptionBoxWithoutAffectingTtsState() {
        // 1. Default model and parsed Ranking JSON default showCommentaryCaptions to true
        assertTrue(RhymeProject().showCommentaryCaptions)
        val raw = """
            {
              "mode": "ranking",
              "title_line1": "Top Plays",
              "title_line2": "2026",
              "commentary_style": "duck_over_clip",
              "items": [
                {
                  "rank": 1,
                  "label": "Clutch Shot",
                  "clip_start": 0.0,
                  "clip_end": 4.0,
                  "commentary": "Unbelievable buzzer beater from deep!"
                }
              ]
            }
        """.trimIndent()
        val parsed = RhymeJsonParser.parseJson(raw) as JsonImportResult.Success
        val baseProj = parsed.projects.first()
        assertTrue(baseProj.showCommentaryCaptions)

        // Attach generated TTS state to the item
        val ttsProjOn = baseProj.copy(
            rankingCenterPopIntro = false,
            rankingItems = baseProj.rankingItems.map {
                it.copy(
                    commentaryTtsPath = "/cache/tts_rank1.mp3",
                    commentaryDurationMs = 2_400L
                )
            }
        )
        val ttsProjOff = ttsProjOn.copy(showCommentaryCaptions = false)

        // TTS playback & ducking metadata remain untouched when captions are hidden
        val slotsOn = RankingTimelineHelper.buildTimeline(ttsProjOn)
        val slotsOff = RankingTimelineHelper.buildTimeline(ttsProjOff)
        assertEquals(slotsOn.size, slotsOff.size)
        assertEquals(ttsProjOn.rankingCommentaryStyle, ttsProjOff.rankingCommentaryStyle)
        assertEquals("/cache/tts_rank1.mp3", slotsOff.first().item.commentaryTtsPath)
        assertEquals(2_400L, slotsOff.first().item.commentaryDurationMs)

        // 2. Verify ViralCutCanvasDrawer draws bottom caption pill when true and skips it when false
        val context = ApplicationProvider.getApplicationContext<Context>()
        val drawer = ViralCutCanvasDrawer(context)
        val bmpOn = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
        val bmpOff = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
        try {
            val canvasOn = Canvas(bmpOn)
            val canvasOff = Canvas(bmpOff)
            drawer.draw(canvasOn, 1080, 1920, 1_000L, ttsProjOn, clearBottomToTransparent = true)
            drawer.draw(canvasOff, 1080, 1920, 1_000L, ttsProjOff, clearBottomToTransparent = true)

            val shadowOn = org.robolectric.Shadows.shadowOf(canvasOn)
            val shadowOff = org.robolectric.Shadows.shadowOf(canvasOff)
            val drawnTextsOn = (0 until shadowOn.textHistoryCount).map { shadowOn.getDrawnTextEvent(it).text }
            val drawnTextsOff = (0 until shadowOff.textHistoryCount).map { shadowOff.getDrawnTextEvent(it).text }

            assertTrue(
                "Expected commentary text to be drawn when showCommentaryCaptions=true, got $drawnTextsOn",
                drawnTextsOn.any { it.contains("Unbelievable") || it.contains("buzzer") }
            )
            assertFalse(
                "Expected commentary text to be suppressed when showCommentaryCaptions=false, got $drawnTextsOff",
                drawnTextsOff.any { it.contains("Unbelievable") || it.contains("buzzer") }
            )
            assertTrue(
                "Expected fewer roundRect draws when bottom commentary box is suppressed",
                shadowOff.roundRectPaintHistoryCount < shadowOn.roundRectPaintHistoryCount
            )
        } finally {
            bmpOn.recycle()
            bmpOff.recycle()
        }
    }
}
