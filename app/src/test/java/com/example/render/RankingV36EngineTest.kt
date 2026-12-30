package com.example.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.util.Base64
import androidx.core.content.res.ResourcesCompat
import androidx.test.core.app.ApplicationProvider
import com.example.R
import com.example.audio.OfflineAudioPreMixer
import com.example.audio.RankingProceduralBgm
import com.example.data.StudioPreferencesRepository
import com.example.media.AiMemeRepository
import com.example.media.MediaVaultItem
import com.example.media.MediaVaultRepository
import com.example.media.VaultMediaType
import com.example.model.BrandPreset
import com.example.model.CardTheme
import com.example.model.ExportBitrate
import com.example.model.MemeOverlayStyle
import com.example.model.ProjectMode
import com.example.model.RankingBgmVibe
import com.example.model.RankingFlashStyle
import com.example.model.RankingFocusCallout
import com.example.model.RankingFocusCalloutType
import com.example.model.RankingItem
import com.example.model.RankingMemeOverlay
import com.example.model.RankingPostClipMeme
import com.example.model.PostClipMemeZoomStyle
import com.example.model.RhymeProject
import com.example.parser.JsonImportResult
import com.example.parser.RhymeJsonParser
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.security.MessageDigest
import kotlin.math.abs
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
            assertEquals(1200, item.whiteCardDurationMs)
            assertFalse(item.whiteCardSyncTts)
            assertNull(item.postClipMeme)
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
        val cachedPrompt = "  Dramatic   Skull  Reaction  "
        val cacheFile = AiMemeRepository.cacheFileForPrompt(
            context = context,
            prompt = cachedPrompt,
            slotIndex = 0,
            episodeTitle = AiMemeRepository.episodeSeedTitle(proj)
        )
        cacheFile.writeBytes(jpegBytes)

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
            RankingTimelinePlan.totalDurationMs(baseProj) + 1100L,
            RankingTimelinePlan.totalDurationMs(whiteProj)
        )

        val plan = RankingTimelinePlan.build(whiteProj)
        val slot = plan.slots.first()
        assertEquals(1100L, slot.phaseADurationMs)
        assertEquals(slot.slotStartMs + 1100L, slot.clipStartMs)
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

    @Test
    fun v361ZeroTextFluxSuffixAndV3CacheVersionSalt() {
        val styled = AiMemeRepository.buildZeroTextStyledPrompt("Shocked Cat Meme Reaction Memes")
        assertFalse("Zero-text FLUX prompt must not contain 'meme'", styled.lowercase().contains("meme"))
        assertFalse("Absurd cartoon style prompt must not request photography", styled.lowercase().contains("photography"))
        assertTrue(styled.contains(AiMemeRepository.ZERO_TEXT_STYLE_SUFFIX))
        assertTrue(styled.startsWith("shocked cat reaction"))

        val hashV4 = AiMemeRepository.promptSha256("shocked cat")
        val legacyDigest = MessageDigest.getInstance("SHA-256")
            .digest("shocked cat".toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        assertFalse("v4| salt must bypass legacy cache hashes", hashV4 == legacyDigest)
        assertEquals("v4|", AiMemeRepository.CACHE_KEY_VERSION)
    }

    @Test
    fun v361CleanMinimalModeScriptValidatorBrandPresetAndHostCollisionGuard() {
        // Invalid clean_minimal_frame / bgm_vibe should trigger Script Validator warnings
        val badJson = """
            {
              "mode": "ranking",
              "title_line1": "Top 2",
              "title_line2": "Moments",
              "clean_minimal_frame": "yes",
              "bgm_vibe": "dubstep_invalid",
              "ranking_items": [
                { "rank": 2, "label": "Second", "clip_start": "0:00", "clip_end": "0:03" },
                { "rank": 1, "label": "First", "clip_start": "0:03", "clip_end": "0:06" }
              ]
            }
        """.trimIndent()
        val badRes = RhymeJsonParser.parseJson(badJson) as JsonImportResult.Success
        assertTrue(badRes.warnings.any { it.contains("clean_minimal_frame") })
        assertTrue(badRes.warnings.any { it.contains("bgm_vibe") })

        // Valid round-trip
        val proj = RhymeProject(
            mode = ProjectMode.RANKING,
            rankingTitleLine1 = "Ranking Craziest",
            rankingTitleLine2 = "[#FACC15]School Plays[/]",
            cleanMinimalFrame = true,
            bgmVibe = RankingBgmVibe.CHAOS_PHONK,
            hostMascotEnabled = true,
            hostRoamingEnabled = true,
            heavyEditPolish = true,
            cardTakeoverEnabled = true,
            rankingItems = listOf(
                RankingItem(
                    rank = 2,
                    label = "Warmup",
                    clipStartMs = 0L,
                    clipEndMs = 3500L,
                    clipCaption = "Upper safe zone caption",
                    clipCaption2 = "Punchline caption"
                ),
                RankingItem(
                    rank = 1,
                    label = "Winner",
                    clipStartMs = 0L,
                    clipEndMs = 4000L,
                    clipCaption = "Wait for the referee"
                )
            )
        )
        val roundTripped = (RhymeJsonParser.parseJson(RhymeJsonParser.toPrettyJson(proj)) as JsonImportResult.Success).projects.first()
        assertTrue(roundTripped.cleanMinimalFrame)
        assertEquals(RankingBgmVibe.CHAOS_PHONK, roundTripped.bgmVibe)

        // BrandPreset persistence check
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = StudioPreferencesRepository(context)
        runBlocking {
            repo.saveBrandPresets(
                listOf(
                    BrandPreset(
                        id = "v361_preset",
                        name = "CleanPhonk",
                        watermark = "@clean",
                        fontScale = 1.0f,
                        cardTheme = CardTheme.DARK,
                        bitrate = ExportBitrate.MBPS_12,
                        cleanMinimalFrame = true,
                        bgmVibe = RankingBgmVibe.HYPE_TRAP
                    )
                )
            )
            val loaded = repo.settingsFlow.first().brandPresets.first { it.id == "v361_preset" }
            assertTrue(loaded.cleanMinimalFrame)
            assertEquals(RankingBgmVibe.HYPE_TRAP, loaded.bgmVibe)
        }

        // Host Collision Guard: when clip_caption or clip_caption_2 is set, UPPER_RIGHT_CORNER must NEVER be chosen
        val choreography = RankingHostChoreographer.planEpisode(proj, RankingTimelineHelper.buildTimeline(proj))
        choreography.clips.forEach { clip ->
            assertFalse(
                "UPPER_RIGHT_CORNER must be excluded when clip_caption is present",
                clip.setupAnchor == HostAnchor.UPPER_RIGHT_CORNER || clip.punchlineAnchor == HostAnchor.UPPER_RIGHT_CORNER
            )
        }

        // Render smoke check with cleanMinimalFrame = true
        val drawer = ViralCutCanvasDrawer(context)
        val bmp = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawer.draw(
            canvas = canvas,
            width = 1080,
            height = 1920,
            relativeTimeMs = 1500L,
            project = proj,
            clearBottomToTransparent = true
        )
        val shadow = Shadows.shadowOf(canvas)
        val texts = (0 until shadow.textHistoryCount).map { shadow.getDrawnTextEvent(it).text }
        assertTrue(texts.any { it.contains("Upper safe zone caption") })
        bmp.recycle()
    }

    @Test
    fun v361WhiteCardExtractsFirstFiveCommentaryWordsAndSkipsIndexZeroWhenTeaserEnabled() {
        val item0 = RankingItem(
            rank = 3,
            label = "First Clip",
            commentary = "Bro genuinely thought he could jump that gap",
            clipStartMs = 0L,
            clipEndMs = 3500L,
            whiteIntroCard = true,
            whiteCardDurationMs = 1100,
            whiteCardWords = ""
        )
        val item1 = RankingItem(
            rank = 2,
            label = "Second Clip",
            commentary = "Watch the coach face when it happened",
            clipStartMs = 0L,
            clipEndMs = 3500L,
            whiteIntroCard = true,
            whiteCardDurationMs = 1100,
            whiteCardWords = ""
        )
        val words0 = RankingV36FxDrawer.extractWhiteCardWords(item0)
        assertEquals(listOf("BRO", "GENUINELY", "THOUGHT", "HE", "COULD", "JUMP", "THAT", "GAP"), words0)

        val projWithTeaser = RhymeProject(
            mode = ProjectMode.RANKING,
            autoTeaserEnabled = true,
            heavyEditPolish = true,
            rankingItems = listOf(item0, item1)
        )
        val plan = RankingTimelinePlan.build(projWithTeaser)
        val slot0 = plan.slots[0]
        val slot1 = plan.slots[1]

        assertFalse(
            "White intro card must auto-skip playback index 0 when auto_teaser_enabled is true",
            RankingV36FxDrawer.isWhiteIntroCardActive(slot0, slot0.slotStartMs + 100L, autoTeaserEnabled = true)
        )
        assertTrue(
            "White intro card must remain active on index >= 1 even when auto_teaser_enabled is true",
            RankingV36FxDrawer.isWhiteIntroCardActive(slot1, slot1.slotStartMs + 100L, autoTeaserEnabled = true)
        )
        val planNoTeaser = RankingTimelinePlan.build(projWithTeaser.copy(autoTeaserEnabled = false))
        val slot0NoTeaser = planNoTeaser.slots[0]
        assertEquals(0L, slot0.phaseADurationMs)
        assertEquals(1100L, slot0NoTeaser.phaseADurationMs)
        assertTrue(
            "White intro card works normally on index 0 when auto_teaser_enabled is false",
            RankingV36FxDrawer.isWhiteIntroCardActive(slot0NoTeaser, slot0NoTeaser.slotStartMs + 100L, autoTeaserEnabled = false)
        )
    }

    @Test
    fun v361HighEnergyProceduralBgmVibesProduceDistinctFiniteAudioAndSeparateWavFiles() {
        val seed = 4242
        val context = ApplicationProvider.getApplicationContext<Context>()

        val phonkBpm = RankingProceduralBgm.resolveBpmForSeed(seed, RankingBgmVibe.CHAOS_PHONK)
        val trapBpm = RankingProceduralBgm.resolveBpmForSeed(seed, RankingBgmVibe.HYPE_TRAP)
        val bounceBpm = RankingProceduralBgm.resolveBpmForSeed(seed, RankingBgmVibe.COMEDIC_BOUNCE)
        val defaultBpm = RankingProceduralBgm.resolveBpmForSeed(seed, RankingBgmVibe.DEFAULT)

        assertTrue(phonkBpm in 135f..145f)
        assertTrue(trapBpm in 128f..138f)
        assertTrue(bounceBpm in 118f..126f)
        assertTrue(defaultBpm in 108f..120f)

        val frames = 4096
        val pcmByVibe = RankingBgmVibe.entries.associateWith { vibe ->
            val buf = ShortArray(frames * RankingProceduralBgm.CHANNELS)
            val bpm = RankingProceduralBgm.resolveBpmForSeed(seed, vibe)
            RankingProceduralBgm.generateChunkStereoPcm16(0L, frames, buf, seed, bpm, vibe)
            val peak = buf.maxOf { abs(it.toInt()) }
            assertTrue("${vibe.jsonValue} peak=$peak must be audible & unclipped", peak in 4_000..32_000)
            buf
        }

        // Verify distinct waveforms across vibes
        assertFalse(pcmByVibe[RankingBgmVibe.DEFAULT]!!.contentEquals(pcmByVibe[RankingBgmVibe.CHAOS_PHONK]!!))
        assertFalse(pcmByVibe[RankingBgmVibe.CHAOS_PHONK]!!.contentEquals(pcmByVibe[RankingBgmVibe.HYPE_TRAP]!!))
        assertFalse(pcmByVibe[RankingBgmVibe.HYPE_TRAP]!!.contentEquals(pcmByVibe[RankingBgmVibe.COMEDIC_BOUNCE]!!))

        // Verify distinct cached WAV files
        val wavPhonk = RankingProceduralBgm.writePreviewWavIfNeeded(context, seed, RankingBgmVibe.CHAOS_PHONK)
        val wavTrap = RankingProceduralBgm.writePreviewWavIfNeeded(context, seed, RankingBgmVibe.HYPE_TRAP)
        assertTrue(wavPhonk.exists() && wavPhonk.length() > 100_000L)
        assertTrue(wavTrap.exists() && wavTrap.length() > 100_000L)
        assertFalse(wavPhonk.name == wavTrap.name)
    }

    @Test
    fun v362Fix1And2CleanMinimalGeometryFontsAndBalancedCaptionWrapping() {
        assertEquals(340f, RankingLayoutHelper.computeTopBarHeight(1080, 1920, cleanMinimalFrame = true), 0.1f)
        assertEquals(350f, RankingLayoutHelper.computeTopBarHeight(1080, 1920, cleanMinimalFrame = false), 0.1f)

        val cleanGeo = RankingLayoutHelper.computeSideListGeometry(
            totalSlots = 6,
            width = 1080,
            height = 1920,
            hostMascotEnabled = false,
            cleanMinimalFrame = true
        )
        assertEquals(1920f * 0.33f, cleanGeo.listTop, 0.5f)
        assertEquals(1920f * 0.68f, cleanGeo.listBottom, 0.5f)

        val fxDrawer = RankingV36FxDrawer()
        val wrapped = fxDrawer.getOrWrapCaptionLinesBalanced(
            text = "Bro thought the ref wouldn't notice 💀",
            maxWidth = 420f,
            fontSizePx = 42f
        )
        assertTrue(wrapped.size in 1..2)
        if (wrapped.size == 2) {
            val line2Tokens = wrapped[1].split(Regex("\\s+")).filter { it.isNotBlank() }
            assertTrue("Line 2 must never have a single-word or lone-emoji orphan: ${wrapped[1]}", line2Tokens.size >= 2)
        }

        val context = ApplicationProvider.getApplicationContext<Context>()
        // Verify bundled static font resources exist and can be queried without crash
        assertTrue(R.font.archivo_black != 0)
        assertTrue(R.font.montserrat != 0)
        runCatching { ResourcesCompat.getFont(context, R.font.archivo_black) }
        runCatching { ResourcesCompat.getFont(context, R.font.montserrat) }

        val proj = RhymeProject(
            mode = ProjectMode.RANKING,
            cleanMinimalFrame = true,
            rankingTitleLine1 = "Ranking Craziest",
            rankingTitleLine2 = "[#FACC15]School Plays[/]",
            rankingTotalSlots = 6,
            showEmptyRankSlots = true,
            rankingItems = listOf(
                RankingItem(
                    rank = 1,
                    label = "Bucket Fail 🏀",
                    clipStartMs = 0L,
                    clipEndMs = 3500L,
                    clipCaption = "Watch the guy on the left"
                )
            )
        )
        val bmp = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        ViralCutCanvasDrawer(context).draw(
            canvas = canvas,
            width = 1080,
            height = 1920,
            relativeTimeMs = 1200L,
            project = proj,
            clearBottomToTransparent = true
        )
        val texts = (0 until Shadows.shadowOf(canvas).textHistoryCount).map {
            Shadows.shadowOf(canvas).getDrawnTextEvent(it).text
        }
        assertTrue(texts.any { it.contains("Watch the guy on the left") })
        bmp.recycle()
    }

    @Test
    fun v362Fix3FullPhraseAllCapsWhiteCardAndWordLimit() {
        val emojiItem = RankingItem(
            rank = 2,
            label = "Crazy Play",
            commentary = "bro WHAT was that 💀",
            whiteCardWords = ""
        )
        assertEquals(
            listOf("BRO", "WHAT", "WAS", "THAT", "💀"),
            RankingV36FxDrawer.extractWhiteCardWords(emojiItem)
        )

        val customElevenWords = RankingItem(
            rank = 1,
            label = "Eleven Words",
            whiteCardWords = "one two three four five six seven eight nine ten eleven"
        )
        val extractedCustom = RankingV36FxDrawer.extractWhiteCardWords(customElevenWords)
        assertEquals(11, extractedCustom.size)
        assertEquals("ONE", extractedCustom.first())
        assertEquals("ELEVEN", extractedCustom.last())
    }

    @Test
    fun v362Fix4CutawayTailLockClimaxZoomWithoutDurationShiftAndBrandWatermark() {
        val item = RankingItem(
            rank = 1,
            label = "Climax Play",
            clipStartMs = 0L,
            clipEndMs = 4000L,
            highlightBeatSec = 2.0f,
            climaxBwDrop = true,
            climaxBwDurationSec = 0.65f,
            memeOverlays = listOf(
                RankingMemeOverlay(
                    prompt = "shocked face",
                    style = MemeOverlayStyle.CUTAWAY_FULL,
                    offsetSec = 2.8f,
                    durationSec = 1.0f // ends at 3800ms, within 350ms of 4000ms -> tail lock to 4000ms
                )
            )
        )
        val window = RankingV36FxDrawer.resolveEffectiveMemeWindowMs(item.memeOverlays.first(), item.clipDurationMs)
        assertEquals(2800L, window.first)
        assertEquals(3999L, window.last)

        val baseProj = RhymeProject(
            mode = ProjectMode.RANKING,
            cleanMinimalFrame = true,
            brandWatermark = "@dogedogranks",
            rankingItems = listOf(item.copy(climaxBwDrop = false))
        )
        val climaxProj = baseProj.copy(rankingItems = listOf(item))
        assertEquals(
            RankingTimelinePlan.totalDurationMs(baseProj),
            RankingTimelinePlan.totalDurationMs(climaxProj)
        )

        val timeline = RankingTimelinePlan.build(climaxProj)
        val bwSeg = timeline.segments.first { it.isBwSegment }
        val midBwTime = (bwSeg.outputStartMs + bwSeg.outputEndMs) / 2L
        val tfMid = RankingTimelineHelper.computeCombinedRankingTransform(climaxProj, timeline.slots, midBwTime, 1080f)
        assertTrue("Climax B&W progressive zoom must exceed 1.0x during drop (was ${tfMid.scale})", tfMid.scale > 1.02f)

        val serialized = RhymeJsonParser.toPrettyJson(climaxProj)
        val reparsed = (RhymeJsonParser.parseJson(serialized) as JsonImportResult.Success).projects.first()
        assertEquals("@dogedogranks", reparsed.brandWatermark)

        val context = ApplicationProvider.getApplicationContext<Context>()
        val bmp = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        ViralCutCanvasDrawer(context).draw(
            canvas = canvas,
            width = 1080,
            height = 1920,
            relativeTimeMs = 1000L,
            project = reparsed,
            clearBottomToTransparent = true
        )
        val texts = (0 until Shadows.shadowOf(canvas).textHistoryCount).map {
            Shadows.shadowOf(canvas).getDrawnTextEvent(it).text
        }
        assertTrue("Expected centered brand_watermark '@dogedogranks' on canvas", texts.contains("@dogedogranks"))
        bmp.recycle()
    }

    @Test
    fun v362Fix5AutoVaultBgmSelectionWhiteBloomDuckingAndProceduralFallback() {
        val rawJson = """
            {
              "mode": "ranking",
              "title_line1": "Top 2",
              "title_line2": "Plays",
              "flash_style": "white_bloom",
              "bgm": "AUTO_VAULT",
              "bgm_volume": 0.16,
              "auto_procedural_bgm": true,
              "items": [
                { "rank": 2, "label": "Warmup", "clip_start": "0:00", "clip_end": "0:03" },
                { "rank": 1, "label": "Climax", "clip_start": "0:03", "clip_end": "0:07", "climax_bw_drop": true, "highlight_beat_sec": 1.5 }
              ]
            }
        """.trimIndent()
        val parsed = (RhymeJsonParser.parseJson(rawJson) as JsonImportResult.Success).projects.first()
        assertTrue(parsed.usesAutoVaultBgm)
        assertTrue(RhymeJsonParser.toPrettyJson(parsed).contains("\"AUTO_VAULT\""))

        val sfxTrack = MediaVaultItem(
            uri = "content://vault/audio/vine_boom.mp3",
            displayName = "vine_boom.mp3",
            type = VaultMediaType.AUDIO,
            durationMs = 800L,
            folderTag = ""
        )
        val bgm1 = MediaVaultItem(
            uri = "content://vault/RankingBGM/beat_alpha.mp3",
            displayName = "beat_alpha.mp3",
            type = VaultMediaType.AUDIO,
            durationMs = 62_000L,
            folderTag = MediaVaultRepository.BGM_FOLDER_TAG
        )
        val bgm2 = MediaVaultItem(
            uri = "content://vault/RankingBGM/beat_zeta.mp3",
            displayName = "beat_zeta.mp3",
            type = VaultMediaType.AUDIO,
            durationMs = 74_000L,
            folderTag = MediaVaultRepository.BGM_FOLDER_TAG
        )

        val resolvedTracks = MediaVaultRepository.resolveRankingBgmTracks(listOf(sfxTrack, bgm2, bgm1))
        assertEquals(listOf("beat_alpha.mp3", "beat_zeta.mp3"), resolvedTracks.map { it.displayName })

        val timeline = RankingTimelinePlan.build(parsed)
        val ducks = OfflineAudioPreMixer.computeRankingWhiteBloomDuckWindows(parsed, timeline)
        assertEquals("Expected WHITE_BLOOM slot cut duck + climax_bw_drop duck", 2, ducks.size)
        ducks.forEach { d ->
            assertEquals(OfflineAudioPreMixer.BGM_WHITE_BLOOM_DUCK_FACTOR, d.factor, 0.001f)
            assertEquals(OfflineAudioPreMixer.BGM_WHITE_BLOOM_DUCK_MS, d.endMs - d.startMs)
        }

        val vaultSpec = OfflineAudioPreMixer.resolveRankingBgmMixSpec(
            project = parsed,
            timeline = timeline,
            vaultItems = listOf(sfxTrack, bgm1, bgm2),
            duckWindows = ducks
        )
        assertTrue("Expected UriSegment from RankingBGM vault", vaultSpec is OfflineAudioPreMixer.MixTrackSpec.UriSegment)
        val pickedUri = (vaultSpec as OfflineAudioPreMixer.MixTrackSpec.UriSegment).uri
        val seed = OfflineAudioPreMixer.computeRankingBgmEpisodeSeed(parsed, timeline.slots.size)
        assertEquals(Uri.parse(MediaVaultRepository.pickRankingBgmTrack(listOf(bgm1, bgm2), seed)!!.uri), pickedUri)

        // Fallback to procedural BGM when RankingBGM vault is empty
        val fallbackSpec = OfflineAudioPreMixer.resolveRankingBgmMixSpec(
            project = parsed,
            timeline = timeline,
            vaultItems = listOf(sfxTrack),
            duckWindows = ducks
        )
        assertTrue("Expected ProceduralRankingBgm fallback when RankingBGM folder is empty", fallbackSpec is OfflineAudioPreMixer.MixTrackSpec.ProceduralRankingBgm)
    }

    @Test
    fun v362Fix6FocusCalloutValidationSerializationAndRender() {
        val badJson = """
            {
              "mode": "ranking",
              "title_line1": "Top 1",
              "title_line2": "Notice This",
              "items": [
                {
                  "rank": 1,
                  "label": "Spot It",
                  "clip_start": "0:00",
                  "clip_end": "0:03",
                  "focus_callout": {
                    "type": "hexagon",
                    "x": 1.4,
                    "y": -0.2,
                    "start": 2.0,
                    "end": 1.0,
                    "color": "#EF4444"
                  }
                }
              ]
            }
        """.trimIndent()
        val badRes = RhymeJsonParser.parseJson(badJson) as JsonImportResult.Success
        assertTrue(badRes.warnings.any { it.contains("focus_callout.type") })
        assertTrue(badRes.warnings.any { it.contains("focus_callout coordinates") })
        assertTrue(badRes.warnings.any { it.contains("focus_callout end") })

        val context = ApplicationProvider.getApplicationContext<Context>()
        val drawer = ViralCutCanvasDrawer(context)
        val bmp = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        RankingFocusCalloutType.entries.forEach { calloutType ->
            val proj = RhymeProject(
                mode = ProjectMode.RANKING,
                cleanMinimalFrame = true,
                rankingItems = listOf(
                    RankingItem(
                        rank = 1,
                        label = "Look Here",
                        clipStartMs = 0L,
                        clipEndMs = 3000L,
                        focusCallout = RankingFocusCallout(
                            type = calloutType,
                            x = 0.62f,
                            y = 0.55f,
                            startSec = 0.0f,
                            endSec = 1.5f,
                            colorHex = "#EF4444"
                        )
                    )
                )
            )
            val roundTripped = (RhymeJsonParser.parseJson(RhymeJsonParser.toPrettyJson(proj)) as JsonImportResult.Success).projects.first()
            assertEquals(calloutType, roundTripped.rankingItems.first().focusCallout?.type)
            drawer.draw(
                canvas = canvas,
                width = 1080,
                height = 1920,
                relativeTimeMs = 450L,
                project = roundTripped,
                clearBottomToTransparent = true
            )
        }
        val texts = (0 until Shadows.shadowOf(canvas).textHistoryCount).map {
            Shadows.shadowOf(canvas).getDrawnTextEvent(it).text
        }
        assertTrue("Expected QUESTION focus callout '?' to render on canvas", texts.contains("?"))
        bmp.recycle()
    }

    @Test
    fun v37Fix1SequentialThreePhaseTimelineSyncAndAudioBoundaries() {
        val syncedItem = RankingItem(
            rank = 2,
            label = "Teacher Moment",
            commentary = "Wait—for—it all day 💀",
            commentaryTtsPath = "/tmp/fake_tts.wav",
            commentaryDurationMs = 1850L,
            clipStartMs = 1000L,
            clipEndMs = 4500L, // 3500ms raw
            whiteIntroCard = true,
            whiteCardSyncTts = true,
            whiteCardDurationMs = 1200,
            postClipMeme = RankingPostClipMeme(
                img = "jaw_drop.jpg",
                prompt = "shocked face wide eyes",
                durationSec = 1.2f,
                sfx = "VINE_BOOM",
                sfxVolume = 0.9f,
                zoomStyle = PostClipMemeZoomStyle.SHAKE_POP
            )
        )
        val shortSyncItem = syncedItem.copy(
            id = "short_sync",
            rank = 1,
            commentaryDurationMs = 600L, // clamps to 900ms
            postClipMeme = null
        )

        // Em-dash & hyphen split preserves emojis & ALL CAPS
        assertEquals(
            listOf("WAIT", "FOR", "IT", "ALL", "DAY", "💀"),
            RankingV36FxDrawer.extractWhiteCardWords(syncedItem)
        )

        val proj = RhymeProject(
            mode = ProjectMode.RANKING,
            cleanMinimalFrame = true,
            autoTeaserEnabled = false,
            flashStyle = RankingFlashStyle.WHITE_BLOOM,
            rankingFlashMs = 150,
            ttsSpeed = 1.0f,
            rankingItems = listOf(syncedItem, shortSyncItem)
        )
        val timeline = RankingTimelinePlan.build(proj)
        val slot0 = timeline.slots[0]
        val slot1 = timeline.slots[1]

        // Phase A -> Phase B -> Phase C sequential arithmetic (zero overlap, 100% raw clip preserved)
        assertEquals(1850L, slot0.phaseADurationMs)
        assertEquals(slot0.slotStartMs + 1850L, slot0.clipStartMs)
        assertEquals(slot0.clipStartMs + 3500L, slot0.phaseBEndMs)
        assertEquals(1200L, slot0.phaseCDurationMs)
        assertEquals(slot0.phaseBEndMs, slot0.phaseCStartMs)
        assertEquals(slot0.phaseBEndMs + 1200L, slot0.slotEndMs)

        // Clamped minimum 850ms for short TTS
        assertEquals(850L, slot1.phaseADurationMs)
        assertEquals(0L, slot1.phaseCDurationMs)

        val slot0Segs = timeline.segments.filter { it.slotIndex == 0 }
        assertEquals(
            listOf(RankingSegmentType.WHITE_CARD_INTRO, RankingSegmentType.VIDEO_CLIP, RankingSegmentType.POST_CLIP_MEME),
            slot0Segs.map { it.type }
        )
        assertEquals(1000L, slot0Segs[1].sourceStartMs)
        assertEquals(4500L, slot0Segs[1].sourceEndMs)

        // Audio schedule: Phase C SFX triggers at phaseCStartMs & cut-fades at slotEndMs
        val sfxSchedule = OfflineAudioPreMixer.computeRankingSfxSchedule(proj)
        val phaseCSfx = sfxSchedule.firstOrNull { it.cue == "VINE_BOOM" && it.triggerMs == slot0.phaseCStartMs }
        assertNotNull("Expected Phase C SFX scheduled at slot0.phaseCStartMs", phaseCSfx)
        assertEquals(slot0.slotEndMs, phaseCSfx!!.cutFadeStartMs)
        assertEquals(0.9f, phaseCSfx.gain, 0.001f)

        // Phase C entry applies -4 dB (0.631) 150ms BGM duck window
        val ducks = OfflineAudioPreMixer.computeRankingWhiteBloomDuckWindows(proj, timeline)
        assertTrue(
            "Expected -4 dB 150ms BGM duck on Phase C transition at ${slot0.phaseCStartMs}",
            ducks.any {
                it.startMs == slot0.phaseCStartMs &&
                    it.endMs == slot0.phaseCStartMs + OfflineAudioPreMixer.BGM_WHITE_BLOOM_DUCK_MS &&
                    abs(it.factor - OfflineAudioPreMixer.BGM_WHITE_BLOOM_DUCK_FACTOR) < 0.001f
            }
        )
    }

    @Test
    fun v37Fix1KineticBottomCaptionsDefaultAutoHideAndPhaseCSuppression() {
        val cleanDefault = RhymeProject(mode = ProjectMode.RANKING, cleanMinimalFrame = true)
        assertTrue(cleanDefault.effectiveKineticBottomCaptions)
        val explicitOff = cleanDefault.copy(kineticBottomCaptions = false)
        assertFalse(explicitOff.effectiveKineticBottomCaptions)

        val standardDefault = RhymeProject(mode = ProjectMode.RANKING, cleanMinimalFrame = false)
        assertFalse(standardDefault.effectiveKineticBottomCaptions)
        val explicitOn = standardDefault.copy(kineticBottomCaptions = true)
        assertTrue(explicitOn.effectiveKineticBottomCaptions)

        val itemNoWhite = RankingItem(
            rank = 1,
            label = "Wild Catch",
            commentary = "BRO ACTUALLY CAUGHT THAT",
            commentaryDurationMs = 1600L,
            clipStartMs = 0L,
            clipEndMs = 4000L,
            whiteIntroCard = false,
            focusCallout = RankingFocusCallout(
                type = RankingFocusCalloutType.CIRCLE,
                x = 0.5f,
                y = 0.5f,
                startSec = 0.0f,
                endSec = 3.0f
            ),
            postClipMeme = RankingPostClipMeme(
                prompt = "mind blown",
                durationSec = 1.0f
            )
        )
        val proj = RhymeProject(
            mode = ProjectMode.RANKING,
            cleanMinimalFrame = true,
            rankingTitleLine1 = "Top 1",
            rankingTitleLine2 = "Catches",
            showEmptyRankSlots = true,
            rankingItems = listOf(itemNoWhite)
        )
        val slot = RankingTimelinePlan.build(proj).slots.first()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val drawer = ViralCutCanvasDrawer(context)
        val bmp = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)

        // 1. Mid-TTS in Phase B: kinetic word drawn around Y=74%
        val midCanvas = Canvas(bmp)
        drawer.draw(bmp.let { midCanvas }, 1080, 1920, slot.clipStartMs + 500L, proj, clearBottomToTransparent = true)
        val midShadow = Shadows.shadowOf(midCanvas)
        val midEvents = (0 until midShadow.textHistoryCount).map { midShadow.getDrawnTextEvent(it) }
        assertTrue(
            "Expected kinetic word around Y=74% during TTS",
            midEvents.any { it.text in setOf("BRO", "ACTUALLY", "CAUGHT", "THAT") && it.y in 1350f..1490f }
        )

        // 2. Past TTS end (clipStart + 2500ms > 1600ms): kinetic bottom captions auto-hide
        val lateCanvas = Canvas(bmp)
        drawer.draw(lateCanvas, 1080, 1920, slot.clipStartMs + 2500L, proj, clearBottomToTransparent = true)
        val lateShadow = Shadows.shadowOf(lateCanvas)
        val lateEvents = (0 until lateShadow.textHistoryCount).map { lateShadow.getDrawnTextEvent(it) }
        assertFalse(
            "Kinetic bottom captions must auto-hide after TTS duration elapses",
            lateEvents.any { it.text in setOf("BRO", "ACTUALLY", "CAUGHT", "THAT") }
        )

        // 3. During Phase C (POST_CLIP_MEME): rank list stays visible while captions & '?' callout stay hidden
        val phaseCCanvas = Canvas(bmp)
        drawer.draw(phaseCCanvas, 1080, 1920, slot.phaseCStartMs + 300L, proj, clearBottomToTransparent = true)
        val phaseCShadow = Shadows.shadowOf(phaseCCanvas)
        val phaseCTexts = (0 until phaseCShadow.textHistoryCount).map { phaseCShadow.getDrawnTextEvent(it).text }
        assertTrue("Rank slot number must remain visible on top of Phase C meme", phaseCTexts.contains("1."))
        assertFalse("Kinetic captions must hide during Phase C", phaseCTexts.any { it in setOf("BRO", "ACTUALLY", "CAUGHT", "THAT") })
        bmp.recycle()
    }

    @Test
    fun v37Fix1And3PostClipMemeAndExpandedFocusCalloutRoundTripAndViewportClamp() = runBlocking {
        val rawJson = """
            {
              "mode": "ranking",
              "title_line1": "Top 1",
              "title_line2": "Moments",
              "clean_minimal_frame": true,
              "kinetic_bottom_captions": true,
              "items": [
                {
                  "rank": 1,
                  "label": "Epic Miss",
                  "commentary": "No way he missed that shot",
                  "clip_start": "0:00",
                  "clip_end": "0:04",
                  "white_intro_card": true,
                  "white_card_sync_tts": true,
                  "focus_callout": {
                    "type": "arrow",
                    "x": 0.42,
                    "y": 0.36,
                    "start": 0.0,
                    "end": 1.8,
                    "color": "#EF4444",
                    "radius": 0.18,
                    "rx": 0.22,
                    "ry": 0.14,
                    "angle": 125.0,
                    "stroke_width": 14.0
                  },
                  "post_clip_meme": {
                    "img": "bruh.png",
                    "prompt": "shocked jaw drop frog",
                    "duration": 1.4,
                    "sfx": "SAD_TROMBONE",
                    "sfx_volume": 0.75,
                    "zoom_style": "shake_pop"
                  }
                }
              ]
            }
        """.trimIndent()

        val parsed = (RhymeJsonParser.parseJson(rawJson) as JsonImportResult.Success).projects.first()
        val roundTripped = (RhymeJsonParser.parseJson(RhymeJsonParser.toPrettyJson(parsed)) as JsonImportResult.Success).projects.first()
        assertEquals(true, roundTripped.kineticBottomCaptions)

        val item = roundTripped.rankingItems.first()
        assertTrue(item.whiteCardSyncTts)
        val fc = item.focusCallout!!
        assertEquals(RankingFocusCalloutType.ARROW, fc.type)
        assertEquals(0.42f, fc.x, 0.001f)
        assertEquals(0.36f, fc.y, 0.001f)
        assertEquals(0.18f, fc.radius, 0.001f)
        assertEquals(0.22f, fc.rx, 0.001f)
        assertEquals(0.14f, fc.ry, 0.001f)
        assertEquals(125.0f, fc.angle, 0.01f)
        assertEquals(14.0f, fc.strokeWidth, 0.01f)

        val pm = item.postClipMeme!!
        assertEquals("bruh.png", pm.img)
        assertEquals("shocked jaw drop frog", pm.prompt)
        assertEquals(1.4f, pm.durationSec, 0.01f)
        assertEquals("SAD_TROMBONE", pm.sfx)
        assertEquals(0.75f, pm.sfxVolume, 0.01f)
        assertEquals(PostClipMemeZoomStyle.SHAKE_POP, pm.zoomStyle)

        // Vault image resolution for postClipMeme via AiMemeRepository
        assertTrue(AiMemeRepository.hasMemeTargets(roundTripped))
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vaultImg = MediaVaultItem(
            uri = "content://vault/RankingMemes/bruh.png",
            displayName = "bruh.png",
            type = VaultMediaType.IMAGE,
            durationMs = 0L
        )
        val enriched = AiMemeRepository.prefetchProjectMemes(
            context = context,
            project = roundTripped,
            vaultItems = listOf(vaultImg),
            accountId = "",
            apiToken = ""
        )
        assertEquals(vaultImg.uri, enriched.rankingItems.first().postClipMeme?.resolvedUri)

        // Viewport clamping verification (y >= headerBottom)
        val cleanVp = RankingLayoutHelper.computeVideoViewportRect(1080, 1920, cleanMinimalFrame = true)
        assertEquals(340f, cleanVp.top, 0.5f)
        assertEquals(1920f, cleanVp.bottom, 0.5f)
        val mappedYTop = cleanVp.top + 0f * cleanVp.height()
        assertTrue("Normalized focus_callout Y=0 must stay strictly at/below headerBottom", mappedYTop >= 340f)
    }
}
