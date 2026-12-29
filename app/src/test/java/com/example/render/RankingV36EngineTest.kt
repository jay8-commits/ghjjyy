package com.example.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import com.example.data.StudioPreferencesRepository
import com.example.media.AiMemeRepository
import com.example.model.BrandPreset
import com.example.model.CardTheme
import com.example.model.ExportBitrate
import com.example.model.MemeOverlayStyle
import com.example.model.ProjectMode
import com.example.model.RankingFlashStyle
import com.example.model.RankingItem
import com.example.model.RankingMemeOverlay
import com.example.model.RhymeProject
import com.example.parser.JsonImportResult
import com.example.parser.RhymeJsonParser
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RankingV36EngineTest {

    @Test
    fun legacyV352RankingJsonParsesWithSafeV36Defaults() {
        val legacyJson = """
            {
              "mode": "ranking",
              "title_line1": "Top 3",
              "title_line2": "Best Plays",
              "total_slots": 3,
              "flash_ms": 180,
              "show_commentary_captions": true,
              "ranking_items": [
                { "rank": 3, "label": "Bronze Play", "clip_start": "0:00.0", "clip_end": "0:03.0", "color": "#38BDF8" },
                { "rank": 2, "label": "Silver Play", "clip_start": "0:04.0", "clip_end": "0:07.5", "color": "#FACC15" },
                { "rank": 1, "label": "Gold Play", "clip_start": "0:08.0", "clip_end": "0:12.0", "color": "#EF4444" }
              ]
            }
        """.trimIndent()

        val result = RhymeJsonParser.parseJson(legacyJson)
        assertTrue(result is JsonImportResult.Success)
        val project = (result as JsonImportResult.Success).projects.first()

        assertEquals(RankingFlashStyle.BLACK, project.flashStyle)
        assertFalse(project.showEmptyRankSlots)
        project.rankingItems.forEach { item ->
            assertFalse(item.whiteIntroCard)
            assertEquals(1100, item.whiteCardDurationMs)
            assertEquals("", item.whiteCardWords)
            assertEquals("", item.clipCaption)
            assertEquals("", item.clipCaption2)
            assertEquals(-1f, item.clipCaption2OffsetSec, 0.001f)
            assertFalse(item.climaxBwDrop)
            assertTrue(item.memeOverlays.isEmpty())
        }
    }

    @Test
    fun v36RankingJsonAndBrandPresetRoundTripPreservesAllFields() {
        val v36Project = RhymeProject(
            mode = ProjectMode.RANKING,
            title = "V3.6 Meme Engine",
            rankingTitleLine1 = "Ranking Craziest",
            rankingTitleLine2 = "[#FACC15]School Moments[/]",
            rankingTotalSlots = 3,
            flashStyle = RankingFlashStyle.WHITE_BLOOM,
            showEmptyRankSlots = true,
            rankingItems = listOf(
                RankingItem(
                    rank = 2,
                    label = "Teacher Walked In",
                    clipStartMs = 0L,
                    clipEndMs = 4000L,
                    highlightBeatSec = 2.2f,
                    whiteIntroCard = true,
                    whiteCardDurationMs = 1250,
                    whiteCardWords = "WAIT FOR THE END",
                    clipCaption = "He really said that",
                    clipCaption2 = "Teacher heard EVERYTHING 💀",
                    clipCaption2OffsetSec = -1f,
                    climaxBwDrop = true,
                    climaxBwDurationSec = 0.70f,
                    climaxEmoji = "🤯",
                    memeOverlays = listOf(
                        RankingMemeOverlay(
                            img = "shocked_cat.png",
                            prompt = "shocked cat wide eyes",
                            style = MemeOverlayStyle.STICKER_POP,
                            offsetSec = 1.2f,
                            durationSec = 1.1f,
                            opacity = 0.65f
                        ),
                        RankingMemeOverlay(
                            style = MemeOverlayStyle.HOST_CUTAWAY_POP,
                            offsetSec = 2.6f,
                            durationSec = 0.8f
                        )
                    )
                )
            )
        )

        val serialized = RhymeJsonParser.toPrettyJson(v36Project)
        val reparsedResult = RhymeJsonParser.parseJson(serialized)
        assertTrue(reparsedResult is JsonImportResult.Success)
        val reparsed = (reparsedResult as JsonImportResult.Success).projects.first()

        assertEquals(RankingFlashStyle.WHITE_BLOOM, reparsed.flashStyle)
        assertTrue(reparsed.showEmptyRankSlots)
        val item = reparsed.rankingItems.first()
        assertTrue(item.whiteIntroCard)
        assertEquals(1250, item.whiteCardDurationMs)
        assertEquals("WAIT FOR THE END", item.whiteCardWords)
        assertEquals("He really said that", item.clipCaption)
        assertEquals("Teacher heard EVERYTHING 💀", item.clipCaption2)
        assertTrue(item.climaxBwDrop)
        assertEquals(0.70f, item.climaxBwDurationSec, 0.01f)
        assertEquals("🤯", item.climaxEmoji)
        assertEquals(2, item.memeOverlays.size)
        assertEquals(MemeOverlayStyle.STICKER_POP, item.memeOverlays[0].style)
        assertEquals("shocked_cat.png", item.memeOverlays[0].img)
        assertEquals(MemeOverlayStyle.HOST_CUTAWAY_POP, item.memeOverlays[1].style)

        // BrandPreset DataStore serialization check
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = StudioPreferencesRepository(context)
        runBlocking {
            repo.saveBrandPresets(
                listOf(
                    BrandPreset(
                        id = "v36_preset",
                        name = "DOGEDOG",
                        watermark = "@dogedog",
                        fontScale = 1.0f,
                        cardTheme = CardTheme.DARK,
                        bitrate = ExportBitrate.MBPS_12,
                        flashStyle = RankingFlashStyle.WHITE_BLOOM,
                        showEmptyRankSlots = true
                    )
                )
            )
            val loaded = repo.settingsFlow.first().brandPresets.first { it.id == "v36_preset" }
            assertEquals(RankingFlashStyle.WHITE_BLOOM, loaded.flashStyle)
            assertTrue(loaded.showEmptyRankSlots)
        }
    }

    @Test
    fun aiMemeRepositoryHandlesCachingDecodingPredecodingAndLayer3Fallback() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        AiMemeRepository.clearCache(context)

        // 1. Verify Cloudflare JSON base64 + raw image payload decoding
        val sampleBmp = Bitmap.createBitmap(1600, 900, Bitmap.Config.ARGB_8888)
        sampleBmp.eraseColor(Color.MAGENTA)
        val jpegBytes = ByteArrayOutputStream().use { out ->
            sampleBmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
            out.toByteArray()
        }
        sampleBmp.recycle()

        val b64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
        val cfJsonBytes = """{"success":true,"result":{"image":"$b64"}}""".toByteArray(Charsets.UTF_8)
        val decodedJson = AiMemeRepository.decodeImageBytesFromResponse(cfJsonBytes, "application/json")
        assertNotNull(decodedJson)
        assertTrue(decodedJson!!.size > 100)

        val decodedRaw = AiMemeRepository.decodeImageBytesFromResponse(jpegBytes, "image/jpeg")
        assertNotNull(decodedRaw)
        assertEquals(jpegBytes.size, decodedRaw!!.size)

        // 2. Write a cached meme for normalized prompt & verify cache hit + <=720px pre-decode
        val cachedPrompt = "  Dramatic   Skull  Reaction  "
        val cacheFile = AiMemeRepository.cacheFileForPrompt(context, cachedPrompt)
        cacheFile.writeBytes(jpegBytes)

        val proj = RhymeProject(
            mode = ProjectMode.RANKING,
            rankingItems = listOf(
                RankingItem(
                    rank = 1,
                    label = "Cached + Fallback",
                    clipStartMs = 0L,
                    clipEndMs = 4000L,
                    memeOverlays = listOf(
                        RankingMemeOverlay(
                            id = "ov_cached",
                            prompt = "dramatic skull reaction",
                            style = MemeOverlayStyle.GHOST_BLEND,
                            offsetSec = 0.5f,
                            durationSec = 1.0f
                        ),
                        RankingMemeOverlay(
                            id = "ov_offline",
                            prompt = "uncached prompt with no token",
                            style = MemeOverlayStyle.CUTAWAY_FULL,
                            offsetSec = 2.0f,
                            durationSec = 1.0f
                        )
                    )
                )
            )
        )

        val prefetched = AiMemeRepository.prefetchProjectMemes(
            context = context,
            project = proj,
            vaultItems = emptyList(),
            accountId = "",
            apiToken = ""
        )
        val overlays = prefetched.rankingItems.first().memeOverlays
        assertNotNull("Cached prompt should resolve without network/credentials", overlays[0].resolvedUri)
        assertNull("Uncached prompt without credentials must cleanly fall back to Layer 3", overlays[1].resolvedUri)

        val bitmaps = AiMemeRepository.predecodeMemeBitmaps(context, prefetched)
        val predecoded = bitmaps[overlays[0].resolvedUri]
        assertNotNull(predecoded)
        assertTrue(
            "Pre-decoded bitmap width (${predecoded!!.width}) must be <= 720px",
            predecoded.width <= AiMemeRepository.MAX_PREDECODED_WIDTH_PX
        )
        predecoded.recycle()

        val freed = AiMemeRepository.clearCache(context)
        assertTrue(freed > 0L)
        assertEquals(0 to 0L, AiMemeRepository.getCacheStats(context))
    }

    @Test
    fun whiteIntroCardPreservesSlotDurationAndCoversTopmostFrameOpaqueWhite() {
        val baseItem = RankingItem(
            rank = 1,
            label = "Crazy Finish",
            commentary = "Wait until the last second!",
            clipStartMs = 0L,
            clipEndMs = 3500L,
            whiteIntroCard = false
        )
        val whiteItem = baseItem.copy(
            whiteIntroCard = true,
            whiteCardDurationMs = 1100,
            whiteCardWords = "WAIT FOR IT"
        )

        val baseProj = RhymeProject(mode = ProjectMode.RANKING, rankingItems = listOf(baseItem))
        val whiteProj = baseProj.copy(rankingItems = listOf(whiteItem))

        assertEquals(
            RankingTimelinePlan.totalDurationMs(baseProj),
            RankingTimelinePlan.totalDurationMs(whiteProj)
        )

        val plan = RankingTimelinePlan.build(whiteProj)
        val slot = plan.slots.first()
        assertTrue(RankingV36FxDrawer.isWhiteIntroCardActive(slot, slot.slotStartMs + 100L))
        assertFalse(RankingV36FxDrawer.isWhiteIntroCardActive(slot, slot.slotStartMs + 1200L))

        val context = ApplicationProvider.getApplicationContext<Context>()
        val drawer = ViralCutCanvasDrawer(context)
        val outBmp = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(outBmp)
        drawer.draw(
            canvas = canvas,
            width = 1080,
            height = 1920,
            relativeTimeMs = slot.slotStartMs + 100L,
            project = whiteProj,
            clearBottomToTransparent = true
        )
        // TOPMOST #FFFFFF white-card kinetic word must draw AFTER top bar & rank list
        val shadow = Shadows.shadowOf(canvas)
        val drawnTexts = (0 until shadow.textHistoryCount).map { shadow.getDrawnTextEvent(it).text }
        assertTrue("Expected white-card kinetic word 'WAIT' to be drawn", drawnTexts.contains("WAIT"))
        assertEquals("White-card word must be drawn TOPMOST over top bar and rank list", "WAIT", drawnTexts.last())

        // After whiteCardDurationMs elapses, normal ranking frame draws without white-card word
        val postCanvas = Canvas(outBmp)
        drawer.draw(
            canvas = postCanvas,
            width = 1080,
            height = 1920,
            relativeTimeMs = slot.slotStartMs + 1200L,
            project = whiteProj,
            clearBottomToTransparent = true
        )
        val postShadow = Shadows.shadowOf(postCanvas)
        val postTexts = (0 until postShadow.textHistoryCount).map { postShadow.getDrawnTextEvent(it).text }
        assertTrue("Expected rank slot '1.' after white intro card ends", postTexts.any { it == "1." })
        assertFalse("White-card word 'WAIT' should no longer draw after 1100ms", postTexts.contains("WAIT"))
        outBmp.recycle()
    }

    @Test
    fun climaxBwDropSplitsTimelineSegmentsDeterministicallyAndRendersAllV36LayersSafely() {
        val proj = RhymeProject(
            mode = ProjectMode.RANKING,
            rankingTitleLine1 = "Ranking Wildest",
            rankingTitleLine2 = "Moments 💀",
            rankingTotalSlots = 4,
            rankingFlashMs = 180,
            flashStyle = RankingFlashStyle.WHITE_BLOOM,
            showEmptyRankSlots = true,
            showCommentaryCaptions = false,
            hostMascotEnabled = true,
            heavyEditPolish = true,
            rankingItems = listOf(
                RankingItem(
                    rank = 2,
                    label = "Warmup Fail",
                    clipStartMs = 0L,
                    clipEndMs = 3000L,
                    clipCaption = "Watch the guy in red",
                    clipCaption2 = "NO WAY 😭",
                    clipCaption2OffsetSec = 1.4f,
                    memeOverlays = listOf(
                        RankingMemeOverlay(
                            prompt = "shocked reaction",
                            style = MemeOverlayStyle.HOST_CUTAWAY_POP,
                            offsetSec = 0.8f,
                            durationSec = 0.7f
                        )
                    )
                ),
                RankingItem(
                    rank = 1,
                    label = "Climax Drop",
                    clipStartMs = 0L,
                    clipEndMs = 4500L,
                    highlightBeatSec = 2.0f,
                    climaxBwDrop = true,
                    climaxBwDurationSec = 0.65f,
                    climaxEmoji = "💀",
                    clipCaption = "Bro thought he had it",
                    clipCaption2 = "INSTANT REGRET 💀",
                    memeOverlays = listOf(
                        RankingMemeOverlay(
                            prompt = "skull laughing meme",
                            style = MemeOverlayStyle.STICKER_POP,
                            offsetSec = 0.4f,
                            durationSec = 0.9f
                        )
                    )
                )
            )
        )

        val timeline = RankingTimelinePlan.build(proj)
        val bwSegs = timeline.segments.filter { it.isBwSegment }
        assertEquals("Expected exactly 1 B&W split segment on Rank #1", 1, bwSegs.size)
        val bwSeg = bwSegs.first()
        assertEquals(1, bwSeg.slotIndex)
        assertTrue(bwSeg.durationMs in 550L..750L)

        val slot1 = timeline.slots[1]
        assertTrue(RankingTimelinePlan.isInClimaxBwDrop(slot1, (bwSeg.outputStartMs + bwSeg.outputEndMs) / 2L))
        assertFalse(RankingTimelinePlan.isInClimaxBwDrop(slot1, bwSeg.outputStartMs - 120L))

        val context = ApplicationProvider.getApplicationContext<Context>()
        val drawer = ViralCutCanvasDrawer(context)
        val outBmp = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(outBmp)
        // Render at transition flash (WHITE_BLOOM), host cutaway pop, and B&W climax emoji pop
        listOf(
            timeline.slots[0].slotStartMs + 900L,
            slot1.flashStartMs + 40L,
            (bwSeg.outputStartMs + bwSeg.outputEndMs) / 2L
        ).forEach { t ->
            drawer.draw(
                canvas = canvas,
                width = 1080,
                height = 1920,
                relativeTimeMs = t,
                project = proj,
                clearBottomToTransparent = true
            )
        }
        outBmp.recycle()
    }
}
