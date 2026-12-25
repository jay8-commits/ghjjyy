package com.example

import com.example.audio.FreesoundSfxRepository
import com.example.export.SrtExporter
import com.example.media.MediaVaultItem
import com.example.media.MediaVaultRepository
import com.example.media.VaultMediaType
import com.example.model.CardTheme
import com.example.model.PipCorner
import com.example.model.ProjectMode
import com.example.model.RankingItem
import com.example.model.RankingOrder
import com.example.model.RecapFitMode
import com.example.model.RecapScene
import com.example.model.RhymeLine
import com.example.model.RhymePage
import com.example.model.RhymeProject
import com.example.parser.ColorSpanTextParser
import com.example.parser.JsonImportResult
import com.example.parser.MovieRecapDurationFitter
import com.example.parser.RhymeJsonParser
import com.example.parser.RhymeTextParser
import com.example.render.RankingTimelineHelper
import com.example.render.ReactionLayoutHelper
import com.example.tts.TtsSilenceTrimmer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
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
            MediaVaultItem("content://2", "Bruh.mp3", VaultMediaType.AUDIO, 1_200L)
        )
        assertNotNull(MediaVaultRepository.findByFilename(vault, "moviefull.mp4", VaultMediaType.VIDEO))
        assertEquals("Bruh.mp3", MediaVaultRepository.findByFilename(vault, "bruh.mp3", VaultMediaType.AUDIO)?.displayName)
        assertNull(MediaVaultRepository.findByFilename(vault, "bruh.mp3", VaultMediaType.VIDEO))
    }
}

