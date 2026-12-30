package com.example.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Contrast
import androidx.media3.effect.HslAdjustment
import androidx.test.core.app.ApplicationProvider
import com.example.audio.OfflineAudioPreMixer
import com.example.export.VideoLayoutTransform
import com.example.media.AiMemeRepository
import com.example.media.MediaVaultItem
import com.example.media.VaultMediaType
import com.example.model.MemeArtStyle
import com.example.model.MemeOverlayStyle
import com.example.model.ProjectMode
import com.example.model.RankingFocusCallout
import com.example.model.RankingFocusCalloutType
import com.example.model.RankingItem
import com.example.model.RankingMemeOverlay
import com.example.model.RankingPostClipMeme
import com.example.model.RhymeProject
import com.example.parser.JsonImportResult
import com.example.parser.RhymeJsonParser
import com.example.tts.TtsSilenceTrimmer
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject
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
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class RankingV38EngineTest {

    @Test
    fun module1ArtStyleAutoRotationV4CacheKeyPortraitRetryAndRegenerate() = runBlocking {
        val pool = MemeArtStyle.NAMED_STYLES
        assertEquals(8, pool.size)

        // Auto rotation resolves deterministically across consecutive slots
        val resolvedStyles = (0 until pool.size).map { slot ->
            AiMemeRepository.resolveEffectiveArtStyle(MemeArtStyle.AUTO, slotIndex = slot, episodeTitle = "Top Plays")
        }
        assertEquals("8 sequential slots should cover all 8 distinct art styles", pool.toSet(), resolvedStyles.toSet())
        assertEquals(
            AiMemeRepository.resolveEffectiveArtStyle(MemeArtStyle.CLAYMATION, slotIndex = 3, episodeTitle = "X"),
            MemeArtStyle.CLAYMATION
        )

        // v4| cache salt distinguishes styles
        val hashClay = AiMemeRepository.promptSha256("jaw drop", MemeArtStyle.CLAYMATION)
        val hashPixel = AiMemeRepository.promptSha256("jaw drop", MemeArtStyle.PIXEL_RETRO)
        assertFalse(hashClay == hashPixel)
        assertEquals("v4|", AiMemeRepository.CACHE_KEY_VERSION)

        val context = ApplicationProvider.getApplicationContext<Context>()
        AiMemeRepository.clearCache(context)

        // Verify portrait 768x1024 payload + 429 retry + 400 dimension fallback
        val fakePng = ByteArray(128) { idx -> (idx % 120 + 1).toByte() }
        val capturedBodies = mutableListOf<JSONObject>()
        var callCount = 0
        val retryThenFallbackClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val req = chain.request()
                val buf = Buffer()
                req.body?.writeTo(buf)
                val bodyJson = JSONObject(buf.readUtf8())
                capturedBodies += bodyJson
                callCount++
                when (callCount) {
                    1 -> Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(429)
                        .message("Too Many Requests")
                        .body("""{"errors":[{"message":"rate limited"}]}""".toResponseBody("application/json".toMediaType()))
                        .build()
                    else -> Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .header("Content-Type", "image/png")
                        .body(fakePng.toResponseBody("image/png".toMediaType()))
                        .build()
                }
            })
            .build()

        val firstRes = AiMemeRepository.fetchOrGetCachedMeme(
            context = context,
            prompt = "shocked cat",
            accountId = "acct123",
            apiToken = "tok123",
            client = retryThenFallbackClient,
            artStyle = MemeArtStyle.GOOFY_3D,
            retryDelayMs = 0L
        )
        assertTrue(firstRes.isSuccess)
        assertEquals(2, callCount)
        assertEquals(768, capturedBodies[0].getInt("width"))
        assertEquals(1024, capturedBodies[0].getInt("height"))

        // HTTP 400 dimension validation falls back cleanly without width/height
        var fallbackCalls = 0
        val fallbackPayloads = mutableListOf<JSONObject>()
        val dimFallbackClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val req = chain.request()
                val buf = Buffer()
                req.body?.writeTo(buf)
                fallbackPayloads += JSONObject(buf.readUtf8())
                fallbackCalls++
                if (fallbackCalls == 1) {
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(400)
                        .message("Bad Request")
                        .body("""{"errors":[{"message":"width validation error"}]}""".toResponseBody("application/json".toMediaType()))
                        .build()
                } else {
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .header("Content-Type", "image/png")
                        .body(fakePng.toResponseBody("image/png".toMediaType()))
                        .build()
                }
            })
            .build()

        val fallbackRes = AiMemeRepository.fetchOrGetCachedMeme(
            context = context,
            prompt = "dramatic zoom frog",
            accountId = "acct123",
            apiToken = "tok123",
            client = dimFallbackClient,
            artStyle = MemeArtStyle.OIL_PAINTING,
            retryDelayMs = 0L
        )
        assertTrue(fallbackRes.isSuccess)
        assertEquals(2, fallbackCalls)
        assertTrue(fallbackPayloads[0].has("width"))
        assertFalse("Fallback retry must omit width/height on validation 400", fallbackPayloads[1].has("width"))

        // regenerateMemeImage deletes existing cached file and forces fresh seed request
        val seedsSeen = mutableListOf<Int>()
        val regenClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val req = chain.request()
                val buf = Buffer()
                req.body?.writeTo(buf)
                val obj = JSONObject(buf.readUtf8())
                if (obj.has("seed")) seedsSeen += obj.getInt("seed")
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .header("Content-Type", "image/png")
                    .body(ByteArray(140) { 42 }.toResponseBody("image/png".toMediaType()))
                    .build()
            })
            .build()
        val regenRes = AiMemeRepository.regenerateMemeImage(
            context = context,
            prompt = "shocked cat",
            artStyle = MemeArtStyle.GOOFY_3D,
            accountId = "acct123",
            apiToken = "tok123",
            client = regenClient,
            retryDelayMs = 0L
        )
        assertTrue(regenRes.isSuccess)
        assertEquals(1, seedsSeen.size)
        assertEquals(140L, regenRes.getOrNull()!!.length())
    }

    @Test
    fun module2TtsTrim35MsRmsNormalizationSpeedAndWeightedWordTimings() {
        assertEquals(35, TtsSilenceTrimmer.DEFAULT_PAD_MS)
        val sr = 16_000
        val totalFrames = sr // 1.0s
        val silentWithBurst = ShortArray(totalFrames)
        for (i in (sr / 4) until (sr / 2)) {
            silentWithBurst[i] = (6000.0 * sin(2.0 * Math.PI * 440.0 * i / sr)).roundToInt().toShort()
        }
        val trimmed = TtsSilenceTrimmer.trimSilencePcm16(silentWithBurst, sr, 1)
        val expectedMinFrames = (sr / 4) + 2 * ((sr * 35) / 1000)
        assertTrue("Trimmed length ${trimmed.size} should preserve ~35ms pads", trimmed.size in (expectedMinFrames - 16)..(expectedMinFrames + 16))

        // Quiet speech normalized upward toward -16 dBFS, loud speech peak clamped <= 29,204
        val quiet = ShortArray(4000) { i -> (800.0 * sin(i * 0.1)).roundToInt().toShort() }
        val normalizedQuiet = TtsSilenceTrimmer.normalizeRmsPcm16(quiet)
        val rmsAfter = sqrt(normalizedQuiet.map { it.toDouble() * it.toDouble() }.average())
        assertTrue("RMS should rise significantly from ~565 toward ~5190, got $rmsAfter", rmsAfter > 1800.0)

        val hot = ShortArray(4000) { i -> if (i % 2 == 0) 32000 else -32000 }
        val limitedHot = TtsSilenceTrimmer.normalizeRmsPcm16(hot)
        assertTrue("Peak must respect -1.0 dBTP ceiling (29,204)", limitedHot.maxOf { abs(it.toInt()) } <= TtsSilenceTrimmer.PEAK_LIMIT_CEILING_PCM16)

        // Weighted word timings allocate longer windows to punctuation & long words
        val words = RankingTimelinePlan.tokenizeSpokenWords("Go! Unbelievable")
        assertEquals(2, words.size)
        val ranges = RankingTimelinePlan.computeWeightedWordTimings(words, 2000L)
        assertEquals(2, ranges.size)
        assertEquals(0L, ranges[0].first)
        assertEquals(2000L, ranges[1].last)
        val ends = LongArray(2)
        val count = RankingTimelinePlan.fillWeightedWordEndTimes(words, 2000L, ends)
        assertEquals(2, count)
        assertEquals(ranges[0].last, ends[0])
        assertEquals(ranges[1].last, ends[1])
        assertEquals(0, RankingTimelinePlan.activeWordIndexAt(10L, ends, count))
        assertEquals(1, RankingTimelinePlan.activeWordIndexAt(ends[0] + 10L, ends, count))

        // Speed 1.12f fits inside available clip window cleanly
        val fit = OfflineAudioPreMixer.computeTtsSpeedFit(2000L, availableWindowMs = 3000L, baseSpeed = 1.12f)
        assertEquals(1.12f, fit.speed, 0.001f)
        assertEquals(1786L, fit.fittedDurationMs)
    }

    @Test
    fun module3SafeZonesCaptionsFocusNudgeWatermarkAndSideListMargin() {
        val cleanGeom = RankingLayoutHelper.computeSideListGeometry(5, 1080, 1920, cleanMinimalFrame = true)
        assertEquals(1080f * 0.055f, cleanGeom.listX, 0.5f)

        val itemLowFocus = RankingItem(
            rank = 1,
            label = "Clutch",
            commentary = "WHAT A SAVE",
            commentaryDurationMs = 1500L,
            clipStartMs = 0L,
            clipEndMs = 4000L,
            whiteIntroCard = false,
            clipCaption = "WAIT",
            clipCaption2 = "TOO LATE",
            clipCaption2OffsetSec = 3.7f, // only 300ms remaining -> auto-suppressed (< 550ms)
            captionY = 0.25f,
            focusCallout = RankingFocusCallout(
                type = RankingFocusCalloutType.CIRCLE,
                x = 0.5f,
                y = 0.72f, // collides with bottom kinetic caption zone > 0.62f
                startSec = 0f,
                endSec = 2f
            )
        )
        val proj = RhymeProject(
            mode = ProjectMode.RANKING,
            cleanMinimalFrame = true,
            brandWatermark = "@ViralCut",
            rankingItems = listOf(itemLowFocus)
        )
        val slot = RankingTimelinePlan.build(proj).slots.first()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val drawer = ViralCutCanvasDrawer(context)
        val bmp = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)

        // Late offset >= 3700ms suppresses clip_caption_2
        val canvasLate = Canvas(bmp)
        drawer.draw(canvasLate, 1080, 1920, slot.clipStartMs + 3750L, proj, clearBottomToTransparent = true)
        val lateShadow = Shadows.shadowOf(canvasLate)
        val lateTexts = (0 until lateShadow.textHistoryCount).map { lateShadow.getDrawnTextEvent(it).text }
        assertFalse("clip_caption_2 with <550ms left must be auto-suppressed", lateTexts.contains("TOO LATE"))

        // Early kinetic word should nudge up to ~62% height (1190px) when focusCallout.y > 0.62f, and watermark stays <= 0.79f (<= 1525px)
        val canvasMid = Canvas(bmp)
        drawer.draw(canvasMid, 1080, 1920, slot.clipStartMs + 200L, proj, clearBottomToTransparent = true)
        val midShadow = Shadows.shadowOf(canvasMid)
        val midEvents = (0 until midShadow.textHistoryCount).map { midShadow.getDrawnTextEvent(it) }
        val kineticEv = midEvents.firstOrNull { it.text in setOf("WHAT", "A", "SAVE") }
        assertNotNull("Expected kinetic caption drawn during early TTS", kineticEv)
        assertTrue("Expected collision guard nudge near Y=0.62 (~1190px), got ${kineticEv!!.y}", kineticEv.y in 1120f..1270f)

        val wmEvents = midEvents.filter { it.text == "@ViralCut" }
        assertTrue("Expected stroke + fill passes for watermark", wmEvents.size >= 2)
        assertTrue("Watermark Y (${wmEvents.first().y}) must sit safely above 80% Reels danger zone", wmEvents.first().y <= 1920f * 0.80f)
        bmp.recycle()
    }

    @OptIn(UnstableApi::class)
    @Test
    fun module4VideoColorBoostAndCropPanParity() {
        val baseProj = RhymeProject(
            mode = ProjectMode.RANKING,
            videoColorBoost = false,
            rankingItems = listOf(
                RankingItem(rank = 1, label = "A", videoColorBoost = null),
                RankingItem(rank = 2, label = "B", videoColorBoost = true)
            )
        )
        assertFalse(baseProj.effectiveVideoColorBoost(baseProj.rankingItems[0]))
        assertTrue(baseProj.effectiveVideoColorBoost(baseProj.rankingItems[1]))

        val boostProj = baseProj.copy(videoColorBoost = true, rankingItems = listOf(RankingItem(rank = 1, label = "C", videoColorBoost = false)))
        assertFalse("Explicit item override=false must override root videoColorBoost=true", boostProj.effectiveVideoColorBoost(boostProj.rankingItems[0]))

        val effectsNoBoost = VideoLayoutTransform.createRankingClipEffects(
            zoom = 1.0f,
            offsetY = 0f,
            sourceVideoWidth = 1920,
            sourceVideoHeight = 1080,
            videoColorBoost = false
        )
        assertFalse(effectsNoBoost.any { it is Contrast || it is HslAdjustment })

        val effectsBoost = VideoLayoutTransform.createRankingClipEffects(
            zoom = 1.0f,
            offsetY = 0f,
            sourceVideoWidth = 1920,
            sourceVideoHeight = 1080,
            videoColorBoost = true
        )
        assertTrue("videoColorBoost must append Contrast", effectsBoost.any { it is Contrast })
        assertTrue("videoColorBoost must append HslAdjustment", effectsBoost.any { it is HslAdjustment })

        // Crop pan bounds
        assertEquals(0f, VideoLayoutTransform.computeRankingHorizontalPanNorm(1.0f, 0.0f, 1.0f, false), 0.0001f)
        val panLeft = VideoLayoutTransform.computeRankingHorizontalPanNorm(1.0f, 0.0f, 1.25f, false)
        val panRight = VideoLayoutTransform.computeRankingHorizontalPanNorm(1.0f, 1.0f, 1.25f, false)
        assertTrue("cropX=0 pans positive NDC X, got $panLeft", panLeft > 0.1f)
        assertTrue("cropX=1 pans negative NDC X, got $panRight", panRight < -0.1f)
        assertEquals(-panLeft, panRight, 0.0001f)
    }

    @Test
    fun module5AudioMixHygieneDuckingLimiterEdgeFadeAndBgmFallback() {
        // BGM fallback disabled + empty vault -> returns null
        val noFallbackProj = RhymeProject(
            mode = ProjectMode.RANKING,
            autoVaultBgm = true,
            allowProceduralBgmFallback = false,
            bgmVolume = 0.20f,
            rankingItems = listOf(RankingItem(rank = 1, label = "Test", clipStartMs = 0L, clipEndMs = 3000L))
        )
        val tl = RankingTimelinePlan.build(noFallbackProj)
        val bgmDisabled = OfflineAudioPreMixer.resolveRankingBgmMixSpec(noFallbackProj, tl, emptyList(), emptyList())
        assertNull("BGM must mute when AUTO_VAULT has 0 tracks and allowProceduralBgmFallback=false", bgmDisabled)

        val bgmEnabled = OfflineAudioPreMixer.resolveRankingBgmMixSpec(noFallbackProj.copy(allowProceduralBgmFallback = true), tl, emptyList(), emptyList())
        assertTrue(bgmEnabled is OfflineAudioPreMixer.MixTrackSpec.ProceduralRankingBgm)

        // Constant duck factors & -1.0 dBTP limiter
        assertEquals(0.355f, OfflineAudioPreMixer.CLIP_TTS_DUCK_FACTOR, 0.001f)
        assertEquals(0.501f, OfflineAudioPreMixer.BGM_POST_MEME_SFX_DUCK_FACTOR, 0.001f)
        assertEquals(29_204, OfflineAudioPreMixer.MASTER_PEAK_CEILING)
        assertEquals(29_204, OfflineAudioPreMixer.softLimitSample(95_000f).toInt())
        assertEquals(-29_204, OfflineAudioPreMixer.softLimitSample(-95_000f).toInt())

        // 20ms edge fade-in/out ramps cleanly from ~0 and tapers out smoothly via streamMixTracksToWav
        val ones = ShortArray(4800 * 2) { 10_000 } // 100ms at 48kHz stereo
        val wavFile = File.createTempFile("v38_edge_fade", ".wav")
        try {
            val ok = OfflineAudioPreMixer.streamMixTracksToWav(
                context = null,
                outputFile = wavFile,
                totalDurationMs = 100L,
                tracks = listOf(
                    OfflineAudioPreMixer.MixTrackSpec.PcmArray(
                        startMs = 0L,
                        pcm48kStereo = ones,
                        gain = 1.0f,
                        edgeFadeMs = 20
                    )
                )
            )
            assertTrue(ok)
            val wavBytes = wavFile.readBytes()
            val mixedSamples = TtsSilenceTrimmer.pcmBytesToShortArray(wavBytes.copyOfRange(44, wavBytes.size))
            assertTrue("First sample must be attenuated by 20ms fade-in", mixedSamples[0].toInt() < 50)
            assertEquals("Mid-clip sample must reach full level", 10_000, mixedSamples[2400 * 2].toInt())
            assertTrue("Last sample must taper near zero by 20ms fade-out", mixedSamples[4799 * 2].toInt() < 50)
        } finally {
            wavFile.delete()
        }
    }

    @Test
    fun module6And7PreflightDiagnosticsAndV38JsonRoundTripBackwardCompat() {
        val warnProj = RhymeProject(
            mode = ProjectMode.RANKING,
            autoVaultBgm = true,
            allowProceduralBgmFallback = true,
            ttsSpeed = 1.0f,
            rankingItems = listOf(
                RankingItem(
                    rank = 2,
                    label = "Fast",
                    clipStartMs = 0L,
                    clipEndMs = 2000L, // < 2.5s (Warning 5)
                    clipCaption2 = "Too Late",
                    clipCaption2OffsetSec = 1.7f, // < 1.0s & < 0.55s remaining (Warning 3)
                    sfxOffsetSec = 2.6f, // > 2.0s (Warning 4)
                    postClipMeme = RankingPostClipMeme(prompt = "lol", durationSec = 1.2f)
                ),
                RankingItem(
                    rank = 1,
                    label = "Next",
                    clipStartMs = 2000L,
                    clipEndMs = 6000L,
                    whiteIntroCard = true,
                    whiteCardDurationMs = 1500 // 1200 + 1500 = 2700ms > 2200ms (Warning 2)
                )
            )
        )
        val warnings = RhymeJsonParser.validateRankingPreflight(warnProj, vaultItems = emptyList())
        assertTrue("Expected BGM fallback warning", warnings.any { it.startsWith("BGM Fallback:") })
        assertTrue("Expected Dead-Air Stack warning", warnings.any { it.startsWith("Dead-Air Stack:") })
        assertTrue("Expected Short Caption 2 warning", warnings.any { it.startsWith("Short Caption 2:") })
        assertTrue("Expected Out-of-Bounds Timing warning", warnings.any { it.startsWith("Out-of-Bounds Timing:") })
        assertTrue("Expected Short Clip Payoff warning", warnings.any { it.startsWith("Short Clip Payoff:") })

        // Clean project produces 0 warnings
        val cleanProj = RhymeProject(
            mode = ProjectMode.RANKING,
            autoVaultBgm = true,
            rankingItems = listOf(
                RankingItem(rank = 1, label = "Clean", clipStartMs = 0L, clipEndMs = 4000L)
            )
        )
        val cleanWarnings = RhymeJsonParser.validateRankingPreflight(
            cleanProj,
            vaultItems = listOf(
                MediaVaultItem(
                    uri = "content://bgm/track.mp3",
                    displayName = "RankingBGM_beat.mp3",
                    type = VaultMediaType.AUDIO,
                    durationMs = 30_000L,
                    folderTag = "RankingBGM"
                )
            )
        )
        assertTrue("Expected 0 warnings on clean project, got $cleanWarnings", cleanWarnings.isEmpty())

        // V3.8 JSON round-trip & safe legacy defaults
        val v38Json = """
            {
              "mode": "ranking",
              "tts_speed": 1.24,
              "allow_procedural_bgm_fallback": false,
              "video_color_boost": true,
              "items": [
                {
                  "rank": 1,
                  "label": "Hero",
                  "clip_start": "0:00",
                  "clip_end": "0:04",
                  "caption_y": 0.30,
                  "crop_x": 0.75,
                  "crop_zoom": 1.22,
                  "video_color_boost": false,
                  "meme_overlays": [
                    { "prompt": "goblin", "offset": 0.5, "duration": 1.0, "style": "sticker_pop", "art_style": "pixel_retro" }
                  ],
                  "post_clip_meme": { "prompt": "frog", "duration": 1.0, "art_style": "claymation" }
                }
              ]
            }
        """.trimIndent()
        val parsed = (RhymeJsonParser.parseJson(v38Json) as JsonImportResult.Success).projects.first()
        val roundTripped = (RhymeJsonParser.parseJson(RhymeJsonParser.toPrettyJson(parsed)) as JsonImportResult.Success).projects.first()
        assertEquals(1.24f, roundTripped.ttsSpeed, 0.001f)
        assertFalse(roundTripped.allowProceduralBgmFallback)
        assertTrue(roundTripped.videoColorBoost)
        val it0 = roundTripped.rankingItems.first()
        assertEquals(0.30f, it0.captionY, 0.001f)
        assertEquals(0.75f, it0.cropX, 0.001f)
        assertEquals(1.22f, it0.cropZoom, 0.001f)
        assertEquals(false, it0.videoColorBoost)
        assertEquals(MemeArtStyle.PIXEL_RETRO, it0.memeOverlays.first().artStyle)
        assertEquals(MemeArtStyle.CLAYMATION, it0.postClipMeme!!.artStyle)

        // Legacy V3.5 JSON without V3.8 fields preserves safe defaults
        val legacyJson = """
            {
              "mode": "ranking",
              "items": [ { "rank": 1, "label": "Old", "clip_start": "0:00", "clip_end": "0:03" } ]
            }
        """.trimIndent()
        val legacy = (RhymeJsonParser.parseJson(legacyJson) as JsonImportResult.Success).projects.first()
        assertEquals(1.12f, legacy.ttsSpeed, 0.001f)
        assertTrue(legacy.allowProceduralBgmFallback)
        assertFalse(legacy.videoColorBoost)
        assertEquals(0.215f, legacy.rankingItems.first().captionY, 0.001f)
        assertEquals(0.5f, legacy.rankingItems.first().cropX, 0.001f)
        assertEquals(1.0f, legacy.rankingItems.first().cropZoom, 0.001f)
        assertNull(legacy.rankingItems.first().videoColorBoost)
    }
}
