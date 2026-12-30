package com.example.parser

import com.example.media.MediaVaultItem
import com.example.media.MediaVaultRepository
import com.example.model.AspectRatioMode
import com.example.model.BarFill
import com.example.model.BeatBreak
import com.example.model.BeatPunch
import com.example.model.BeatSynthConfig
import com.example.model.BeatSynthPreset
import com.example.model.CardTheme
import com.example.model.CommentaryStyle
import com.example.model.InstrumentVoice
import com.example.model.MemeArtStyle
import com.example.model.MemeOverlayStyle
import com.example.model.PipCorner
import com.example.model.PostClipMemeZoomStyle
import com.example.model.ProjectMode
import com.example.model.RankingBgmVibe
import com.example.model.RankingFlashStyle
import com.example.model.RankingFocusCallout
import com.example.model.RankingFocusCalloutType
import com.example.model.RankingImpactFx
import com.example.model.RankingItem
import com.example.model.RankingMemeOverlay
import com.example.model.RankingOrder
import com.example.model.RankingPostClipMeme
import com.example.model.RankingSfxEvent
import com.example.model.RankingStyle
import com.example.model.ReactionLayout
import com.example.model.RecapColorPreset
import com.example.model.RecapFitMode
import com.example.model.RecapFraming
import com.example.model.RecapScene
import com.example.model.RhymeLine
import com.example.model.RhymeMode
import com.example.model.RhymePage
import com.example.model.RhymePopup
import com.example.model.RhymeProject
import com.example.model.RhymeVideoFilter
import com.example.model.TimeRangeSec
import com.example.render.HostAccessory
import com.example.render.HostAction
import com.example.render.HostArchetype
import com.example.render.HostStage
import com.example.render.HostTheme
import com.example.render.RankingTimelineHelper
import com.example.render.RankingTimelinePlan
import com.example.render.ViewportTexture
import com.example.util.ActionTraceLogger
import com.example.util.TraceTag
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import kotlin.math.roundToLong

sealed class JsonImportResult {
    data class Success(
        val projects: List<RhymeProject>,
        val warnings: List<String> = emptyList()
    ) : JsonImportResult()
    data class Error(val message: String) : JsonImportResult()
}

object RhymeJsonParser {

    fun parseTimeToMs(value: Any?): Long? = TimestampParser.parseTimeToMs(value)
    fun parseTimeStringToMs(raw: String): Long? = TimestampParser.parseTimeStringToMs(raw)
    fun formatMsToTimestamp(ms: Long): String = TimestampParser.formatMsToTimestamp(ms)

    fun stripCodeFences(input: String): String {
        var trimmed = input.trim()
        if (trimmed.startsWith("```")) {
            val firstNewline = trimmed.indexOf('\n')
            trimmed = if (firstNewline != -1) {
                trimmed.substring(firstNewline + 1)
            } else {
                trimmed.removePrefix("```json").removePrefix("```")
            }
        }
        if (trimmed.endsWith("```")) {
            trimmed = trimmed.substring(0, trimmed.length - 3)
        }
        return trimmed.trim()
    }

    fun aiSchemaForMode(mode: ProjectMode): String = when (mode) {
        ProjectMode.RHYME_CHECK -> """
{
  "mode": "rhyme_check",
  "media": "loonie_vs_tipsy.mp4",
  "emcee": "LOONIE",
  "title": "Round 1 · Multi Scheme",
  "badge": "RHYME CHECK",
  "brand_handle": "@rhymecheckph",
  "count_label": "RHYMED SYLS",
  "rhyme_mode": "full_scheme",
  "show_legend": true,
  "show_scheme_rail": true,
  "show_rhyme_arcs": false,
  "visual_preroll_ms": -65,
  "card_theme": "light",
  "clip_start": "08:05.2",
  "clip_end": "08:52.8",
  "split_ratio": 0.54,
  "video_zoom": 1.15,
  "video_offset_x": 0.0,
  "video_offset_y": 0.0,
  "font_scale": 1.0,
  "hook_banner": "WAIT FOR THE {SYLLABLE_COUNT}-SYL SCHEME",
  "outro_cta": "{SYLLABLE_COUNT} RHYMED SYLS · FOLLOW FOR MORE",
  "optional_intro_narration": "",
  "voice_rescue": true,
  "voice_gain_db": 0.0,
  "beat": "",
  "beat_bpm": 92.0,
  "beat_speed": 1.0,
  "beat_offset_ms": 0,
  "beat_volume": 0.48,
  "beat_boost_db": 4.0,
  "sfx_level": 0.80,
  "loop_tail_fade": true,
  "beat_ducking": true,
  "beat_breaks": [
    { "start": 8.0, "end": 9.5, "resume_at": 0.0, "sfx": "SUB_BASS_IMPACT", "fx": "tape_stop" }
  ],
  "beat_synth": {
    "preset": "manila_underground_92",
    "bpm": 92.0,
    "swing": 0.57,
    "bars": 4,
    "vinyl_crackle": 0.12,
    "lofi_grit": 0.16,
    "sidechain_duck": 0.55,
    "snare_reverb": 0.22,
    "bass_glide_ms": 15.0,
    "beat_punch": "heavy",
    "instrument_voice": "rhodes",
    "reentry_fx": true,
    "kick": "x..o..x.x..o....",
    "snare": "....x.......x..o",
    "hat": "x.o.x.o.x.o.x.o.",
    "open_hat": "..............o.",
    "bar_fills": [
      { "bar": 4, "snare": "....x.......xxxx" }
    ],
    "bass_notes": ["F2", "", "Eb2", "C2", "Bb1", "", "C2", ""],
    "chords": ["Fm7", "Ebmaj7", "Dbmaj7", "C7"],
    "kick_sample": "",
    "snare_sample": "",
    "hat_sample": "",
    "open_hat_sample": ""
  },
  "video_filter": "clean",
  "haymaker_shake": true,
  "haymaker_sfx": "SUB_BASS_IMPACT",
  "pages": [
    {
      "start": 0.0,
      "end": 24.0,
      "lines": [
        { "start": 0.4, "end": 3.1, "haymaker": false, "text": "Akala nila [1@0.95]ma[/1][2@1.10]ga[/2][3@1.28]ling[/3], iba ang [1@2.15]pa[/1][2@2.32]ni[/2][3@2.50]ngin[/3]" }
      ]
    }
  ],
  "popups": [
    {
      "popup_img": "reference_photo.png",
      "popup_title": "PUNCHLINE EXPLAINER",
      "popup_sub": "Double meaning wordplay reference",
      "start_sec": 1.2,
      "end_sec": 4.0
    }
  ]
}
        """.trimIndent()
        ProjectMode.MOVIE_RECAP -> """
{
  "mode": "movie_recap",
  "media": "thriller_movie_2025.mp4",
  "bgm": "tense_ambient.mp3",
  "title": "Ang Nakatagong Lihim sa Lumang Bahay",
  "aspect_ratio": "9:16",
  "framing": "letterbox_dark",
  "color_preset": "clean",
  "captions_enabled": true,
  "fit_mode": "trim",
  "bgm_volume": 0.12,
  "scenes": [
    {
      "scene_id": 1,
      "clip_start": "00:04:12.0",
      "clip_end": "00:04:16.5",
      "zoom": 1.08,
      "mirror": false,
      "narration": "Akala ni Elena ay ordinaryong bahay lang ang nabili nila, hanggang sa makita niya ang kandado sa ilalim ng hagdan."
    }
  ]
}
        """.trimIndent()
        ProjectMode.RANKING -> """
{
  "mode": "ranking",
  "style": "side_list",
  "order": "custom_order",
  "total_slots": 6,
  "title_line1": "Ranking the Funniest",
  "title_line2": "[#FACC15]Football[/] [#EF4444]Moments[/] 💀",
  "flash_ms": 180,
  "flash_style": "white_bloom",
  "flash_sfx": "SUB_BASS_IMPACT",
  "flash_sfx_volume": 0.80,
  "sfx_cut_on_transition": true,
  "center_pop_intro": true,
  "show_empty_rank_slots": true,
  "clean_minimal_frame": false,
  "brand_watermark": "@YourHandle",
  "auto_procedural_bgm": false,
  "bgm_vibe": "default",
  "bgm": "AUTO_VAULT",
  "bgm_volume": 0.16,
  "sfx_volume": 0.75,
  "items": [
    {
      "slot": 1,
      "label": "Suiii",
      "color": "#EF4444",
      "media": "clip_01.mp4",
      "clip_start": 0.0,
      "clip_end": 4.2,
      "clip_volume": 1.0,
      "impact_fx": "zoom_punch",
      "white_intro_card": true,
      "white_card_duration_ms": 1100,
      "white_card_words": "WAIT FOR THIS ENDING",
      "clip_caption": "He really thought he scored 😭",
      "clip_caption_2": "UNTIL VAR CHECKED 💀",
      "clip_caption_2_offset": 2.4,
      "climax_bw_drop": true,
      "climax_bw_duration": 0.65,
      "climax_emoji": "💀",
      "highlight_beat_sec": 2.4,
      "focus_callout": { "type": "circle", "x": 0.52, "y": 0.44, "start": 0.0, "end": 1.4, "color": "#EF4444" },
      "meme_overlays": [
        { "prompt": "shocked dog staring at camera", "style": "ghost_blend", "offset": 1.8, "duration": 1.1, "opacity": 0.55 }
      ],
      "bleep_ranges": [
        { "start": 1.2, "end": 1.6 }
      ],
      "sfx": "WHOOSH_CUT",
      "sfx_offset": 0.0,
      "commentary": ""
    },
    {
      "slot": 6,
      "label": "Foot Save❌\nFace Save✅",
      "color": "#4ADE80",
      "media": "clip_02.mp4",
      "clip_start": 2.0,
      "clip_end": 6.2,
      "clip_volume": 1.0,
      "impact_fx": "micro_shake",
      "sfx_events": [
        { "sfx": "i-got-this.mp3", "offset": 0.2, "volume": 0.85 },
        { "sfx": "POP_CALLOUT", "offset": 2.1, "volume": 0.90 }
      ],
      "commentary": ""
    }
  ]
}
        """.trimIndent()
        ProjectMode.REACTION -> """
{
  "mode": "reaction",
  "title": "GRABE TONG PLOT TWIST!",
  "layout": "split_screen",
  "split_ratio": 0.50,
  "swap_positions": false,
  "pip_corner": "BOTTOM_RIGHT",
  "pip_scale": 0.34,
  "source_clip_start": "05:10.0",
  "source_clip_end": "05:55.0",
  "reactor_start": "00:02.4",
  "source_volume": 0.35,
  "reactor_volume": 1.0,
  "source_zoom": 1.05,
  "reactor_zoom": 1.10
}
        """.trimIndent()
    }

    fun detectEpisodeCount(rawInput: String): Int {
        val cleaned = stripCodeFences(rawInput)
        if (cleaned.isEmpty()) return 0
        return try {
            when (val root = JSONTokener(cleaned).nextValue()) {
                is JSONArray -> (0 until root.length()).count { root.optJSONObject(it) != null }
                is JSONObject -> {
                    val ep = root.optJSONArray("episodes")
                    if (ep != null) (0 until ep.length()).count { ep.optJSONObject(it) != null } else 1
                }
                else -> 0
            }
        } catch (_: Exception) {
            0
        }
    }

    fun parseJson(
        rawInput: String,
        existingVideoUri: String? = null,
        existingVideoLabel: String? = null
    ): JsonImportResult {
        val cleaned = stripCodeFences(rawInput)
        if (cleaned.isEmpty()) {
            ActionTraceLogger.log(TraceTag.JSON_PARSE, "Rejected empty JSON input.")
            return JsonImportResult.Error("JSON input is empty.")
        }
        return try {
            val tokener = JSONTokener(cleaned)
            val root = tokener.nextValue()
            val objects = when (root) {
                is JSONObject -> {
                    val episodes = root.optJSONArray("episodes")
                    if (episodes != null) {
                        if (episodes.length() == 0) {
                            ActionTraceLogger.log(TraceTag.JSON_PARSE, "episodes[] array is empty.")
                            return JsonImportResult.Error("JSON 'episodes' array contains no projects.")
                        }
                        (0 until episodes.length()).map { idx ->
                            episodes.optJSONObject(idx)
                                ?: return JsonImportResult.Error("Episode #$idx in 'episodes' array is not an object.")
                        }
                    } else {
                        listOf(root)
                    }
                }
                is JSONArray -> {
                    if (root.length() == 0) return JsonImportResult.Error("JSON array contains no projects.")
                    (0 until root.length()).map { idx ->
                        root.optJSONObject(idx)
                            ?: return JsonImportResult.Error("Item #$idx in JSON array is not an object.")
                    }
                }
                else -> return JsonImportResult.Error("Root JSON must be an object {...}, { \"episodes\": [...] }, or array [...].")
            }

            val warnings = mutableListOf<String>()
            val parsed = objects.mapIndexed { idx, obj ->
                parseSingleProject(obj, idx, existingVideoUri, existingVideoLabel, warnings)
            }
            val distinctWarnings = warnings.distinct()
            ActionTraceLogger.log(
                TraceTag.JSON_PARSE,
                "Parsed ${parsed.size} project(s) [modes=${parsed.joinToString { it.mode.jsonValue }}], warnings=${distinctWarnings.size}"
            )
            distinctWarnings.forEach { w ->
                ActionTraceLogger.log(TraceTag.JSON_PARSE, "Warning: $w")
            }
            JsonImportResult.Success(parsed, distinctWarnings)
        } catch (e: Exception) {
            val msg = "Invalid JSON: ${e.message ?: "Syntax error"}"
            ActionTraceLogger.log(TraceTag.JSON_PARSE, msg)
            JsonImportResult.Error(msg)
        }
    }

    private fun parseSingleProject(
        obj: JSONObject,
        index: Int,
        existingVideoUri: String?,
        existingVideoLabel: String?,
        warnings: MutableList<String>
    ): RhymeProject {
        val inferredMode = when {
            obj.has("mode") -> ProjectMode.fromJson(obj.optString("mode"))
            obj.has("scenes") -> ProjectMode.MOVIE_RECAP
            obj.has("items") || obj.has("clips") -> ProjectMode.RANKING
            obj.has("source_clip_start") || obj.has("reactor_start") -> ProjectMode.REACTION
            else -> ProjectMode.RHYME_CHECK
        }
        collectStrictKeyWarnings(obj, inferredMode, index, warnings)

        val title = obj.optString("title", "ViralCut Project ${index + 1}").ifBlank { "ViralCut Project" }
        val watermark = obj.optString("watermark", "")
        val mediaFilename = obj.optString("media", "").trim().takeIf { it.isNotEmpty() }
        val bgmFilename = obj.optString("bgm", "").trim().takeIf { it.isNotEmpty() }
        val sfxFilename = obj.optString("sfx", "").trim().takeIf { it.isNotEmpty() }

        val baseProject = when (inferredMode) {
            ProjectMode.RHYME_CHECK -> parseRhymeCheck(obj, index, title, watermark, existingVideoUri, existingVideoLabel, warnings)
            ProjectMode.MOVIE_RECAP -> parseMovieRecap(obj, title, watermark, existingVideoUri, existingVideoLabel, warnings)
            ProjectMode.RANKING -> parseRanking(obj, title, watermark, existingVideoUri, existingVideoLabel, warnings)
            ProjectMode.REACTION -> parseReaction(obj, title, watermark, existingVideoUri, existingVideoLabel, warnings)
        }
        return baseProject.copy(
            mediaFilename = mediaFilename,
            bgmFilename = bgmFilename,
            sfxFilename = sfxFilename
        )
    }

    private fun collectStrictKeyWarnings(
        obj: JSONObject,
        mode: ProjectMode,
        index: Int,
        warnings: MutableList<String>
    ) {
        val prefix = if (index > 0) "Episode #${index + 1}: " else ""
        when (mode) {
            ProjectMode.RANKING -> {
                if (obj.has("clips") && !obj.has("items")) {
                    warnings += "${prefix}Found \"clips\" instead of \"items\" — rename \"clips\" to \"items\" for Ranking mode."
                }
                if (obj.has("clean_minimal_frame") && obj.opt("clean_minimal_frame") !is Boolean) {
                    warnings += "${prefix}\"clean_minimal_frame\" should be a boolean (true/false) — defaulted to false."
                }
                if (obj.has("kinetic_bottom_captions") && !obj.isNull("kinetic_bottom_captions") && obj.opt("kinetic_bottom_captions") !is Boolean) {
                    warnings += "${prefix}\"kinetic_bottom_captions\" should be a boolean (true/false)."
                }
                if (obj.has("bgm_vibe")) {
                    val rawVibe = obj.optString("bgm_vibe", "").trim().lowercase()
                    val validVibes = RankingBgmVibe.entries.map { it.jsonValue }.toSet()
                    if (rawVibe.isNotEmpty() && rawVibe !in validVibes) {
                        warnings += "${prefix}Unknown bgm_vibe \"$rawVibe\" — defaulted to \"default\"."
                    }
                }
                val itemsArr = obj.optJSONArray("items")
                if (itemsArr == null || itemsArr.length() == 0) {
                    warnings += "${prefix}Ranking \"items\" array is missing or empty (playback defaults to 0.5s)."
                } else {
                    for (i in 0 until itemsArr.length()) {
                        val it = itemsArr.optJSONObject(i) ?: continue
                        if ((it.has("start") || it.has("end")) && (!it.has("clip_start") || !it.has("clip_end"))) {
                            warnings += "${prefix}Item #${i + 1} uses \"start\"/\"end\" instead of \"clip_start\"/\"clip_end\"."
                            break
                        }
                    }
                    for (i in 0 until itemsArr.length()) {
                        val it = itemsArr.optJSONObject(i) ?: continue
                        val startMsRaw = parseTimeToMs(it.opt("clip_start")) ?: 0L
                        val endMsRaw = parseTimeToMs(it.opt("clip_end")) ?: (startMsRaw + 4200L)
                        val clipDurSecRaw = ((endMsRaw.coerceAtLeast(startMsRaw + 500L) - startMsRaw) / 1000.0).toFloat()
                        val slotLabel = it.optInt("slot", i + 1)

                        if (it.has("sfx_offset")) {
                            val sfxOff = it.optDouble("sfx_offset", 0.0).toFloat()
                            if (sfxOff > clipDurSecRaw + 0.001f) {
                                warnings += "${prefix}Slot #$slotLabel sfx_offset (${String.format("%.2f", sfxOff)}s) exceeds clip duration (${String.format("%.2f", clipDurSecRaw)}s)."
                            }
                        }
                        val evArr = it.optJSONArray("sfx_events")
                        if (evArr != null) {
                            for (evIdx in 0 until evArr.length()) {
                                val ev = evArr.optJSONObject(evIdx) ?: continue
                                val evOff = ev.optDouble("offset", 0.0).toFloat()
                                if (evOff > clipDurSecRaw + 0.001f) {
                                    warnings += "${prefix}Slot #$slotLabel sfx_events[$evIdx].offset (${String.format("%.2f", evOff)}s) exceeds clip duration (${String.format("%.2f", clipDurSecRaw)}s)."
                                }
                            }
                        }
                        if (it.has("highlight_beat_sec") && !it.isNull("highlight_beat_sec")) {
                            val beatSec = it.optDouble("highlight_beat_sec", -1.0).toFloat()
                            if (beatSec > clipDurSecRaw + 0.001f) {
                                warnings += "${prefix}Slot #$slotLabel highlight_beat_sec (${String.format("%.2f", beatSec)}s) exceeds clip duration (${String.format("%.2f", clipDurSecRaw)}s)."
                            }
                        }
                        if (it.has("focus_callout") && !it.isNull("focus_callout")) {
                            val fc = it.optJSONObject("focus_callout")
                            if (fc == null) {
                                warnings += "${prefix}Item #${i + 1} \"focus_callout\" must be a JSON object."
                            } else {
                                val rawType = fc.optString("type", "circle").trim().lowercase()
                                if (rawType !in setOf("circle", "arrow", "question")) {
                                    warnings += "${prefix}Item #${i + 1} focus_callout.type \"$rawType\" unknown — defaulted to \"circle\"."
                                }
                                val fx = fc.optDouble("x", 0.5)
                                val fy = fc.optDouble("y", 0.5)
                                if (fx < 0.0 || fx > 1.0 || fy < 0.0 || fy > 1.0) {
                                    warnings += "${prefix}Item #${i + 1} focus_callout coordinates clamped to 0.0..1.0."
                                }
                                val fStart = fc.optDouble("start", 0.0)
                                val fEnd = fc.optDouble("end", fStart + 1.5)
                                if (fEnd <= fStart) {
                                    warnings += "${prefix}Item #${i + 1} focus_callout end <= start — auto-extended."
                                }
                                if (fStart > clipDurSecRaw + 0.001) {
                                    warnings += "${prefix}Slot #$slotLabel focus_callout.start (${String.format("%.2f", fStart)}s) exceeds clip duration (${String.format("%.2f", clipDurSecRaw)}s)."
                                }
                            }
                        }
                        if (it.has("post_clip_meme") && !it.isNull("post_clip_meme")) {
                            val pm = it.optJSONObject("post_clip_meme")
                            if (pm == null) {
                                warnings += "${prefix}Item #${i + 1} \"post_clip_meme\" must be a JSON object."
                            } else {
                                val rawZoom = pm.optString("zoom_style", "punch_in").trim().lowercase()
                                if (rawZoom.isNotEmpty() && rawZoom !in setOf("punch_in", "shake_pop")) {
                                    warnings += "${prefix}Item #${i + 1} post_clip_meme.zoom_style \"$rawZoom\" unknown — defaulted to \"punch_in\"."
                                }
                            }
                        }
                    }
                }
            }
            ProjectMode.MOVIE_RECAP -> {
                if ((obj.has("items") || obj.has("clips")) && !obj.has("scenes")) {
                    warnings += "${prefix}Movie Recap expects \"scenes\" array (not \"items\" or \"clips\")."
                }
                val scenesArr = obj.optJSONArray("scenes")
                if (scenesArr == null || scenesArr.length() == 0) {
                    warnings += "${prefix}Movie Recap \"scenes\" array is missing or empty."
                }
            }
            ProjectMode.RHYME_CHECK -> {
                if (obj.has("bars") && !obj.has("pages") && !obj.has("lines")) {
                    warnings += "${prefix}Found \"bars\" instead of \"pages\" or \"lines\" for Rhyme Check."
                }
                val pagesArr = obj.optJSONArray("pages")
                val linesArr = obj.optJSONArray("lines")
                val totalLines = (0 until (pagesArr?.length() ?: 0)).sumOf {
                    pagesArr?.optJSONObject(it)?.optJSONArray("lines")?.length() ?: 0
                } + (linesArr?.length() ?: 0)
                if (totalLines == 0) {
                    warnings += "${prefix}No lyric \"lines\" found inside \"pages\"."
                }
                if (obj.has("beat_speed")) {
                    val rawSpd = obj.optDouble("beat_speed", 1.0)
                    if (rawSpd < 0.85 || rawSpd > 1.15) {
                        warnings += "${prefix}beat_speed (${String.format("%.2f", rawSpd)}) clamped to safe range 0.85–1.15."
                    }
                }
                if (obj.has("beat_offset_ms")) {
                    val rawOff = obj.optLong("beat_offset_ms", 0L)
                    if (rawOff < -2000L || rawOff > 2000L) {
                        warnings += "${prefix}beat_offset_ms (${rawOff}ms) clamped to -2000..2000ms."
                    }
                }
                val breaksArr = obj.optJSONArray("beat_breaks")
                if (breaksArr != null) {
                    for (i in 0 until breaksArr.length()) {
                        val bObj = breaksArr.optJSONObject(i) ?: continue
                        val bStart = (parseTimeToMs(bObj.opt("start") ?: bObj.opt("start_sec")) ?: -1L) / 1000.0
                        val bEnd = (parseTimeToMs(bObj.opt("end") ?: bObj.opt("end_sec")) ?: -1L) / 1000.0
                        if (bStart < 0.0 || bEnd <= bStart) {
                            warnings += "${prefix}beat_breaks[${i}] has end <= start (ignored)."
                        }
                    }
                }
                if (obj.has("video_filter")) {
                    val rawFilter = obj.optString("video_filter", "clean").trim().lowercase()
                    if (rawFilter.isNotEmpty() && rawFilter !in setOf("clean", "cypher_dark", "noir")) {
                        warnings += "${prefix}Unknown video_filter \"$rawFilter\" — defaulted to \"clean\"."
                    }
                }
                val synthObj = obj.optJSONObject("beat_synth")
                if (synthObj != null) {
                    if (synthObj.has("bpm")) {
                        val rawBpm = synthObj.optDouble("bpm", 90.0)
                        if (rawBpm < 65.0 || rawBpm > 170.0) {
                            warnings += "${prefix}beat_synth.bpm (${String.format("%.1f", rawBpm)}) clamped to 65–170 BPM."
                        }
                    }
                    if (synthObj.has("bars")) {
                        val rawBars = synthObj.optInt("bars", 4)
                        if (rawBars < 1 || rawBars > 8) {
                            warnings += "${prefix}beat_synth.bars ($rawBars) clamped to 1–8 bars."
                        }
                    }
                }
            }
            ProjectMode.REACTION -> {
                if (obj.has("clip_start") && !obj.has("source_clip_start")) {
                    warnings += "${prefix}Reaction expects \"source_clip_start\"/\"source_clip_end\" instead of \"clip_start\"."
                }
            }
        }
    }

    private fun parseRhymeCheck(
        obj: JSONObject,
        index: Int,
        title: String,
        watermark: String,
        existingVideoUri: String?,
        existingVideoLabel: String?,
        warnings: MutableList<String>
    ): RhymeProject {
        val emcee = obj.optString("emcee", "EMCEE ${index + 1}").ifBlank { "EMCEE" }
        val badge = obj.optString("badge", "RHYME CHECK").ifBlank { "RHYME CHECK" }
        val brandHandle = obj.optString("brand_handle", "").trim()
        val cardTheme = CardTheme.fromJson(obj.optString("card_theme", "light"))

        val clipStartMs = parseTimeToMs(obj.opt("clip_start")) ?: 0L
        val rawClipEnd = parseTimeToMs(obj.opt("clip_end"))

        val splitRatio = obj.optDouble("split_ratio", 0.58).toFloat().coerceIn(0.50f, 0.65f)
        val videoZoom = obj.optDouble("video_zoom", 1.15).toFloat().coerceIn(1.0f, 2.2f)
        val videoOffsetX = obj.optDouble("video_offset_x", 0.0).toFloat().coerceIn(-0.5f, 0.5f)
        val videoOffsetY = obj.optDouble("video_offset_y", 0.0).toFloat().coerceIn(-0.5f, 0.5f)
        val fontScale = obj.optDouble("font_scale", 1.0).toFloat().coerceIn(0.8f, 1.3f)
        val audioStartMs = parseTimeToMs(obj.opt("audio_start")) ?: 0L
        val introNarration = obj.optString("optional_intro_narration", "")
        val hookBanner = obj.optString("hook_banner", "").trim()
        val outroCta = obj.optString("outro_cta", "").trim()
        val popupSfxEnabled = obj.optBoolean("popup_sfx", true)

        val beatFilename = obj.optString("beat", "").trim()
        val beatBpm = obj.optDouble("beat_bpm", 0.0).toFloat().coerceIn(0f, 300f)
        val beatSpeed = obj.optDouble("beat_speed", 1.0).toFloat().coerceIn(0.85f, 1.15f)
        val beatOffsetMs = obj.optLong("beat_offset_ms", 0L).coerceIn(-2000L, 2000L)
        val beatVolume = obj.optDouble("beat_volume", 0.48).toFloat().coerceIn(0f, 1.0f)
        val beatDucking = obj.optBoolean("beat_ducking", true)
        val countLabel = obj.optString("count_label", "RHYMED SYLS").trim().ifBlank { "RHYMED SYLS" }
        val rhymeMode = RhymeMode.fromJson(obj.optString("rhyme_mode", ""))
        val showLegend = obj.optBoolean("show_legend", true)
        val visualPrerollMs = obj.optInt("visual_preroll_ms", -65).coerceIn(-120, 0)
        val showSchemeRail = obj.optBoolean("show_scheme_rail", true)
        val showRhymeArcs = obj.optBoolean("show_rhyme_arcs", false)
        val voiceRescue = obj.optBoolean("voice_rescue", true)
        val voiceGainDb = obj.optDouble("voice_gain_db", 0.0).toFloat().coerceIn(-6f, 6f)
        val beatBoostDb = obj.optDouble("beat_boost_db", 4.0).toFloat().coerceIn(0f, 12f)
        val sfxLevel = obj.optDouble("sfx_level", 0.80).toFloat().coerceIn(0f, 1.0f)
        val loopTailFade = obj.optBoolean("loop_tail_fade", true)
        val beatBreaks = mutableListOf<BeatBreak>()
        val breaksArr = obj.optJSONArray("beat_breaks")
        if (breaksArr != null) {
            for (i in 0 until breaksArr.length()) {
                val bObj = breaksArr.optJSONObject(i) ?: continue
                val bStartMs = parseTimeToMs(bObj.opt("start") ?: bObj.opt("start_sec")) ?: continue
                val bEndMs = parseTimeToMs(bObj.opt("end") ?: bObj.opt("end_sec")) ?: continue
                val bStartSec = bStartMs / 1000.0
                val bEndSec = bEndMs / 1000.0
                if (bEndSec > bStartSec) {
                    val resumeSec = obj.optDoubleOrNullFrom(bObj, "resume_at")?.coerceAtLeast(0.0)
                        ?: ((parseTimeToMs(bObj.opt("resume_at")) ?: 0L) / 1000.0).coerceAtLeast(0.0)
                    val sfxCue = bObj.optString("sfx", "").trim()
                    val fxRaw = bObj.optString("fx", "fade").trim().lowercase()
                    val breakFx = if (fxRaw == "tape_stop") "tape_stop" else "fade"
                    beatBreaks += BeatBreak(
                        startSec = bStartSec,
                        endSec = bEndSec,
                        resumeAtSec = resumeSec,
                        sfx = sfxCue,
                        fx = breakFx
                    )
                }
            }
        }
        val sortedBeatBreaks = beatBreaks.sortedBy { it.startSec }
        val beatSynth = parseBeatSynth(obj.optJSONObject("beat_synth"), beatBpm)
        val videoFilter = RhymeVideoFilter.fromJson(obj.optString("video_filter", "clean"))
        val haymakerShake = obj.optBoolean("haymaker_shake", true)
        val haymakerSfx = obj.optString("haymaker_sfx", "").trim()

        val pages = mutableListOf<RhymePage>()
        val extractedPopups = mutableListOf<RhymePopup>()
        val pagesArray = obj.optJSONArray("pages")
        if (pagesArray != null) {
            for (pIdx in 0 until pagesArray.length()) {
                val pObj = pagesArray.optJSONObject(pIdx) ?: continue
                val pageStartSec = (parseTimeToMs(pObj.opt("start")) ?: 0L) / 1000.0
                val linesArr = pObj.optJSONArray("lines")
                val lines = parseLinesArray(linesArr)
                extractedPopups += extractInlinePopups(linesArr)
                val fallbackPageEnd = lines.maxOfOrNull { it.endSec } ?: (pageStartSec + 10.0)
                val pageEndSec = (parseTimeToMs(pObj.opt("end"))?.div(1000.0)) ?: fallbackPageEnd
                pages += RhymePage(
                    startSec = pageStartSec,
                    endSec = pageEndSec.coerceAtLeast(pageStartSec + 0.5),
                    lines = lines
                )
            }
        } else {
            val rootLines = obj.optJSONArray("lines")
            if (rootLines != null) {
                val lines = parseLinesArray(rootLines)
                extractedPopups += extractInlinePopups(rootLines)
                val minStart = (lines.minOfOrNull { it.startSec } ?: 0.0).coerceAtMost(0.0)
                val maxEnd = lines.maxOfOrNull { it.endSec }
                    ?: rawClipEnd?.let { ((it - clipStartMs).coerceAtLeast(500L) / 1000.0) }
                    ?: 20.0
                pages += RhymePage(
                    startSec = minStart,
                    endSec = maxEnd.coerceAtLeast(minStart + 0.5),
                    lines = lines
                )
            }
        }

        val popupsArray = obj.optJSONArray("popups")
        if (popupsArray != null) {
            for (i in 0 until popupsArray.length()) {
                val popObj = popupsArray.optJSONObject(i) ?: continue
                val startSec = (parseTimeToMs(popObj.opt("start_sec") ?: popObj.opt("start")) ?: 0L) / 1000.0
                val endSec = (parseTimeToMs(popObj.opt("end_sec") ?: popObj.opt("end")) ?: ((startSec + 3.0) * 1000.0).roundToLong()) / 1000.0
                val imgName = (popObj.optString("popup_img", "").ifBlank {
                    popObj.optString("image", "").ifBlank { popObj.optString("media", "") }
                }).trim().takeIf { it.isNotEmpty() }
                val popTitle = popObj.optString("popup_title", popObj.optString("title", "")).trim()
                val popSub = popObj.optString("popup_sub", popObj.optString("subtitle", "")).trim()
                if (imgName != null || popTitle.isNotBlank() || popSub.isNotBlank()) {
                    extractedPopups += RhymePopup(
                        title = popTitle,
                        subtitle = popSub,
                        imageFilename = imgName,
                        startSec = startSec,
                        endSec = endSec.coerceAtLeast(startSec + 0.3)
                    )
                }
            }
        }

        val maxPageEndMs = ((pages.maxOfOrNull { it.endSec } ?: 26.0) * 1000.0).roundToLong()
        val rawComputedEnd = rawClipEnd ?: (clipStartMs + maxPageEndMs)
        val clipEndMs = rawComputedEnd.coerceAtLeast(clipStartMs + 500L)
        if (rawComputedEnd < clipStartMs + 500L) {
            val clampMsg = "Rhyme Check clip_end (${rawComputedEnd}ms) clamped to ${clipEndMs}ms."
            ActionTraceLogger.log(TraceTag.DURATION_CLAMP, clampMsg)
            warnings += clampMsg
        }

        val parsedProject = RhymeProject(
            mode = ProjectMode.RHYME_CHECK,
            emcee = emcee,
            title = title,
            badge = badge,
            watermark = watermark,
            brandHandle = brandHandle,
            cardTheme = cardTheme,
            clipStartMs = clipStartMs,
            clipEndMs = clipEndMs,
            splitRatio = splitRatio,
            videoZoom = videoZoom,
            videoOffsetX = videoOffsetX,
            videoOffsetY = videoOffsetY,
            fontScale = fontScale,
            optionalIntroNarration = introNarration,
            hookBanner = hookBanner,
            outroCta = outroCta,
            popupSfxEnabled = popupSfxEnabled,
            beatFilename = beatFilename,
            beatBpm = beatBpm,
            beatSpeed = beatSpeed,
            beatOffsetMs = beatOffsetMs,
            beatVolume = beatVolume,
            beatDucking = beatDucking,
            beatBreaks = sortedBeatBreaks,
            beatSynth = beatSynth,
            videoFilter = videoFilter,
            haymakerShake = haymakerShake,
            haymakerSfx = haymakerSfx,
            countLabel = countLabel,
            rhymeMode = rhymeMode,
            showLegend = showLegend,
            visualPrerollMs = visualPrerollMs,
            showSchemeRail = showSchemeRail,
            showRhymeArcs = showRhymeArcs,
            voiceRescue = voiceRescue,
            voiceGainDb = voiceGainDb,
            beatBoostDb = beatBoostDb,
            sfxLevel = sfxLevel,
            loopTailFade = loopTailFade,
            sourceVideoUri = existingVideoUri,
            sourceVideoLabel = existingVideoLabel,
            audioStartMs = audioStartMs,
            pages = pages,
            popups = extractedPopups
        )
        warnings += RhymeTextParser.validateRhymePreFlight(parsedProject)
        return parsedProject
    }

    private fun parseBeatSynth(synthObj: JSONObject?, fallbackRootBpm: Float): BeatSynthConfig? {
        if (synthObj == null) return null
        val presetRaw = synthObj.optString("preset", "").trim()
        if (presetRaw.equals("off", ignoreCase = true) || presetRaw.equals("none", ignoreCase = true)) {
            return null
        }
        val presetEnum = BeatSynthPreset.fromJson(presetRaw)
        val isTrapPreset = presetEnum == BeatSynthPreset.HARD_TRAP || presetEnum == BeatSynthPreset.CHOPPER_DARK
        val defaultBpm = presetEnum?.defaultBpm
            ?: if (fallbackRootBpm in 65f..170f) fallbackRootBpm else 90f
        val bpm = if (synthObj.has("bpm")) {
            synthObj.optDouble("bpm", defaultBpm.toDouble()).toFloat().coerceIn(65f, 170f)
        } else {
            defaultBpm.coerceIn(65f, 170f)
        }
        val defaultSwing = presetEnum?.defaultSwing ?: 0.56f
        val swing = synthObj.optDouble("swing", defaultSwing.toDouble()).toFloat().coerceIn(0.50f, 0.65f)
        val bars = synthObj.optInt("bars", 4).coerceIn(1, 8)
        val vinylCrackle = synthObj.optDouble("vinyl_crackle", 0.12).toFloat().coerceIn(0.0f, 0.4f)
        val defaultGrit = presetEnum?.defaultGrit ?: if (isTrapPreset) 0.05f else 0.15f
        val lofiGrit = synthObj.optDouble("lofi_grit", defaultGrit.toDouble()).toFloat().coerceIn(0.0f, 0.5f)
        val sidechainDuck = synthObj.optDouble("sidechain_duck", 0.55).toFloat().coerceIn(0.0f, 0.85f)
        val snareReverb = synthObj.optDouble("snare_reverb", 0.22).toFloat().coerceIn(0.0f, 0.5f)
        val defaultGlide = presetEnum?.defaultBassGlideMs ?: if (isTrapPreset) 90f else 0f
        val bassGlideMs = synthObj.optDouble("bass_glide_ms", defaultGlide.toDouble()).toFloat().coerceIn(0f, 250f)

        val kick = synthObj.optString("kick", "").trim().ifBlank { presetEnum?.defaultKick ?: "" }
        val snare = synthObj.optString("snare", "").trim().ifBlank { presetEnum?.defaultSnare ?: "" }
        val hat = synthObj.optString("hat", "").trim().ifBlank { presetEnum?.defaultHat ?: "" }
        val openHat = synthObj.optString("open_hat", "").trim().ifBlank { presetEnum?.defaultOpenHat ?: "" }

        val barFillsList = mutableListOf<BarFill>()
        val fillsArr = synthObj.optJSONArray("bar_fills")
        if (fillsArr != null) {
            for (i in 0 until fillsArr.length()) {
                val fObj = fillsArr.optJSONObject(i) ?: continue
                val barNum = fObj.optInt("bar", 0)
                if (barNum in 1..8) {
                    barFillsList += BarFill(
                        bar = barNum,
                        kick = fObj.optString("kick", "").trim(),
                        snare = fObj.optString("snare", "").trim(),
                        hat = fObj.optString("hat", "").trim(),
                        openHat = fObj.optString("open_hat", "").trim()
                    )
                }
            }
        }

        val bassNotesList = mutableListOf<String>()
        val bassArr = synthObj.optJSONArray("bass_notes")
        if (bassArr != null) {
            for (i in 0 until bassArr.length()) {
                bassNotesList += bassArr.optString(i, "").trim()
            }
        }
        val finalBass = if (bassNotesList.isNotEmpty()) bassNotesList else presetEnum?.defaultBassNotes.orEmpty()

        val chordsList = mutableListOf<String>()
        val chordsArr = synthObj.optJSONArray("chords")
        if (chordsArr != null) {
            for (i in 0 until chordsArr.length()) {
                chordsList += chordsArr.optString(i, "").trim()
            }
        }
        val finalChords = if (chordsList.isNotEmpty()) chordsList else presetEnum?.defaultChords.orEmpty()
        val defaultPunch = presetEnum?.defaultPunch ?: BeatPunch.NORMAL
        val beatPunch = if (synthObj.has("beat_punch")) {
            BeatPunch.fromJson(synthObj.optString("beat_punch", defaultPunch.jsonValue))
        } else {
            defaultPunch
        }
        val instrumentVoice = InstrumentVoice.fromJson(synthObj.optString("instrument_voice", ""))
        val cowbell = synthObj.optString("cowbell", "").trim().ifBlank { presetEnum?.defaultCowbell ?: "" }
        val reentryFx = synthObj.optBoolean("reentry_fx", true)

        return BeatSynthConfig(
            preset = presetEnum?.jsonValue ?: presetRaw,
            bpm = bpm,
            swing = swing,
            bars = bars,
            vinylCrackle = vinylCrackle,
            lofiGrit = lofiGrit,
            sidechainDuck = sidechainDuck,
            snareReverb = snareReverb,
            bassGlideMs = bassGlideMs,
            kick = kick,
            snare = snare,
            hat = hat,
            openHat = openHat,
            barFills = barFillsList,
            bassNotes = finalBass,
            chords = finalChords,
            kickSample = synthObj.optString("kick_sample", "").trim(),
            snareSample = synthObj.optString("snare_sample", "").trim(),
            hatSample = synthObj.optString("hat_sample", "").trim(),
            openHatSample = synthObj.optString("open_hat_sample", "").trim(),
            beatPunch = beatPunch,
            instrumentVoice = instrumentVoice,
            cowbell = cowbell,
            reentryFx = reentryFx
        )
    }

    private fun JSONObject.optDoubleOrNullFrom(target: JSONObject, key: String): Double? {
        if (!target.has(key) || target.isNull(key)) return null
        val v = target.opt(key)
        return when (v) {
            is Number -> v.toDouble()
            is String -> parseTimeToMs(v)?.div(1000.0)
            else -> null
        }
    }

    private fun extractInlinePopups(linesArray: JSONArray?): List<RhymePopup> {
        if (linesArray == null) return emptyList()
        val out = mutableListOf<RhymePopup>()
        for (i in 0 until linesArray.length()) {
            val lObj = linesArray.optJSONObject(i) ?: continue
            val img = lObj.optString("popup_img", "").trim().takeIf { it.isNotEmpty() }
            val popTitle = lObj.optString("popup_title", "").trim()
            val popSub = lObj.optString("popup_sub", "").trim()
            if (img != null || popTitle.isNotBlank() || popSub.isNotBlank()) {
                val s = (parseTimeToMs(lObj.opt("start")) ?: 0L) / 1000.0
                val e = (parseTimeToMs(lObj.opt("end")) ?: ((s + 2.5) * 1000.0).roundToLong()) / 1000.0
                out += RhymePopup(
                    title = popTitle,
                    subtitle = popSub,
                    imageFilename = img,
                    startSec = s,
                    endSec = e.coerceAtLeast(s + 0.3)
                )
            }
        }
        return out
    }

    private fun parseMovieRecap(
        obj: JSONObject,
        title: String,
        watermark: String,
        existingVideoUri: String?,
        existingVideoLabel: String?,
        warnings: MutableList<String>
    ): RhymeProject {
        val aspectRatio = AspectRatioMode.fromJson(obj.optString("aspect_ratio", "9:16"))
        val framing = RecapFraming.fromJson(obj.optString("framing", "letterbox_dark"))
        val colorPreset = RecapColorPreset.fromJson(obj.optString("color_preset", "clean"))
        val captionsEnabled = obj.optBoolean("captions_enabled", true)
        val fitMode = RecapFitMode.fromJson(obj.optString("fit_mode", "trim"))
        val bgmVolume = obj.optDouble("bgm_volume", 0.14).toFloat().coerceIn(0f, 0.40f)
        val sfxVolume = obj.optDouble("sfx_volume", 0.75).toFloat().coerceIn(0f, 1.0f)

        val scenesArray = obj.optJSONArray("scenes") ?: JSONArray()
        val scenes = mutableListOf<RecapScene>()
        for (i in 0 until scenesArray.length()) {
            val sObj = scenesArray.optJSONObject(i) ?: continue
            val startMs = parseTimeToMs(sObj.opt("clip_start")) ?: 0L
            val parsedEnd = parseTimeToMs(sObj.opt("clip_end")) ?: (startMs + 4500L)
            val endMs = parsedEnd.coerceAtLeast(startMs + 500L)
            if (parsedEnd < startMs + 500L) {
                ActionTraceLogger.log(TraceTag.DURATION_CLAMP, "Recap scene #${i + 1} clip_end clamped from ${parsedEnd}ms to ${endMs}ms.")
                warnings += "Scene #${i + 1} clip_end was shorter than 0.5s and clamped."
            }
            scenes += RecapScene(
                sceneId = sObj.optInt("scene_id", i + 1),
                clipStartMs = startMs,
                clipEndMs = endMs,
                fittedClipEndMs = endMs,
                zoom = sObj.optDouble("zoom", 1.08).toFloat().coerceIn(1.0f, 2.2f),
                mirror = sObj.optBoolean("mirror", false),
                narration = sObj.optString("narration", ""),
                sfxCue = sObj.optString("sfx", "").trim().takeIf { it.isNotEmpty() },
                sfxOffsetSec = sObj.optDouble("sfx_offset", 0.0).toFloat().coerceAtLeast(0f)
            )
        }

        return RhymeProject(
            mode = ProjectMode.MOVIE_RECAP,
            title = title,
            watermark = watermark,
            sourceVideoUri = existingVideoUri,
            sourceVideoLabel = existingVideoLabel,
            recapAspectRatio = aspectRatio,
            recapFraming = framing,
            recapColorPreset = colorPreset,
            recapCaptionsEnabled = captionsEnabled,
            recapFitMode = fitMode,
            bgmVolume = bgmVolume,
            sfxVolume = sfxVolume,
            scenes = scenes
        )
    }

    private fun parseRanking(
        obj: JSONObject,
        title: String,
        watermark: String,
        existingVideoUri: String?,
        existingVideoLabel: String?,
        warnings: MutableList<String>
    ): RhymeProject {
        val style = RankingStyle.fromJson(obj.optString("style", "side_list"))
        val order = RankingOrder.fromJson(obj.optString("order", "custom_order"))
        val commentaryStyle = CommentaryStyle.fromJson(obj.optString("commentary_style", "duck_over_clip"))
        val itemsArray = obj.optJSONArray("items") ?: JSONArray()
        val palette = listOf("#EF4444", "#FDE047", "#22D3EE", "#4ADE80", "#FB923C", "#F472B6")
        val items = mutableListOf<RankingItem>()
        for (i in 0 until itemsArray.length()) {
            val itObj = itemsArray.optJSONObject(i) ?: continue
            val startMs = parseTimeToMs(itObj.opt("clip_start")) ?: 0L
            val parsedEnd = parseTimeToMs(itObj.opt("clip_end")) ?: (startMs + 4200L)
            val endMs = parsedEnd.coerceAtLeast(startMs + 500L)
            if (parsedEnd < startMs + 500L) {
                ActionTraceLogger.log(TraceTag.DURATION_CLAMP, "Ranking item #${i + 1} clip_end clamped to ${endMs}ms.")
                warnings += "Ranking item #${i + 1} duration clamped to minimum 0.5s."
            }
            val clipDurSec = ((endMs - startMs) / 1000.0).toFloat().coerceAtLeast(0.5f)
            val slotNumber = when {
                itObj.has("slot") -> itObj.optInt("slot", i + 1)
                itObj.has("rank") -> itObj.optInt("rank", itemsArray.length() - i)
                else -> i + 1
            }.coerceIn(1, 10)
            val colorHex = itObj.optString("color", palette[i % palette.size]).ifBlank { palette[i % palette.size] }

            val sfxEventsList = mutableListOf<RankingSfxEvent>()
            val eventsArr = itObj.optJSONArray("sfx_events")
            if (eventsArr != null) {
                for (evIdx in 0 until eventsArr.length()) {
                    val evObj = eventsArr.optJSONObject(evIdx) ?: continue
                    val cue = evObj.optString("sfx", "").trim()
                    if (cue.isEmpty()) continue
                    val offset = evObj.optDouble("offset", 0.0).toFloat().coerceIn(0f, clipDurSec)
                    val evVol = if (evObj.has("volume") && !evObj.isNull("volume")) {
                        evObj.optDouble("volume", 0.75).toFloat().coerceIn(0f, 1f)
                    } else null
                    sfxEventsList += RankingSfxEvent(
                        sfxCue = cue,
                        offsetSec = offset,
                        volume = evVol
                    )
                }
            }

            val bleepList = mutableListOf<TimeRangeSec>()
            val bleepArr = itObj.optJSONArray("bleep_ranges")
            if (bleepArr != null) {
                for (bIdx in 0 until bleepArr.length()) {
                    val bObj = bleepArr.optJSONObject(bIdx) ?: continue
                    val bStart = (parseTimeToMs(bObj.opt("start") ?: bObj.opt("start_sec")) ?: continue) / 1000.0
                    val bEndRaw = (parseTimeToMs(bObj.opt("end") ?: bObj.opt("end_sec")) ?: continue) / 1000.0
                    val clampedStart = bStart.coerceIn(0.0, clipDurSec.toDouble())
                    val clampedEnd = bEndRaw.coerceIn(clampedStart + 0.08, clipDurSec.toDouble())
                    if (clampedEnd > clampedStart) {
                        bleepList += TimeRangeSec(clampedStart, clampedEnd)
                    }
                }
            }

            val impactFx = RankingImpactFx.fromJson(itObj.optString("impact_fx", "none"))
            val mascotAction = HostAction.fromJsonOrNull(itObj.optString("mascot_action", ""))
            val mascotActionPunchline = HostAction.fromJsonOrNull(itObj.optString("mascot_action_punchline", ""))
            val mascotAccessory = HostAccessory.fromJsonOrNull(itObj.optString("mascot_accessory", ""))
            val highlightBeatSec = if (itObj.has("highlight_beat_sec") && !itObj.isNull("highlight_beat_sec")) {
                val rawBeat = itObj.optDouble("highlight_beat_sec", -1.0).toFloat()
                if (rawBeat >= 0f) rawBeat.coerceIn(0f, clipDurSec) else -1f
            } else -1f
            val flipH = itObj.optBoolean("flip_h", false)
            val whiteIntroCard = itObj.optBoolean("white_intro_card", false)
            val whiteCardSyncTts = itObj.optBoolean("white_card_sync_tts", true)
            val whiteCardDurationMs = itObj.optInt("white_card_duration_ms", 1200).coerceIn(700, 2800)
            val whiteCardWords = itObj.optString("white_card_words", "").trim()
            val clipCaption = itObj.optString("clip_caption", "").trim()
            val clipCaption2 = itObj.optString("clip_caption_2", "").trim()
            val clipCaption2OffsetSec = if (itObj.has("clip_caption_2_offset") && !itObj.isNull("clip_caption_2_offset")) {
                val rawCapOff = itObj.optDouble("clip_caption_2_offset", -1.0).toFloat()
                if (rawCapOff >= 0f) rawCapOff.coerceIn(0f, clipDurSec) else -1f
            } else -1f
            val climaxBwDrop = itObj.optBoolean("climax_bw_drop", false)
            val climaxBwDurationSec = itObj.optDouble("climax_bw_duration", 0.65).toFloat().coerceIn(0.25f, 2.0f)
            val climaxEmoji = itObj.optString("climax_emoji", "💀").ifBlank { "💀" }

            val memeOverlaysList = mutableListOf<RankingMemeOverlay>()
            val memesArr = itObj.optJSONArray("meme_overlays")
            if (memesArr != null) {
                for (mIdx in 0 until memesArr.length()) {
                    val mObj = memesArr.optJSONObject(mIdx) ?: continue
                    val mImg = mObj.optString("img", "").trim()
                    val mPrompt = mObj.optString("prompt", "").trim()
                    val mStyle = MemeOverlayStyle.fromJson(mObj.optString("style", "ghost_blend"))
                    if (mImg.isBlank() && mPrompt.isBlank() && mStyle != MemeOverlayStyle.HOST_CUTAWAY_POP) {
                        continue
                    }
                    val mOffset = mObj.optDouble("offset", 0.0).toFloat().coerceIn(0f, clipDurSec)
                    val mDuration = mObj.optDouble("duration", 1.0).toFloat().coerceIn(0.2f, clipDurSec)
                    val mOpacity = mObj.optDouble("opacity", 0.55).toFloat().coerceIn(0.35f, 0.75f)
                    val mArtStyle = MemeArtStyle.fromJson(mObj.optString("art_style", "auto"))
                    memeOverlaysList += RankingMemeOverlay(
                        img = mImg,
                        prompt = mPrompt,
                        style = mStyle,
                        offsetSec = mOffset,
                        durationSec = mDuration,
                        opacity = mOpacity,
                        artStyle = mArtStyle
                    )
                }
            }

            val postClipMemeObj = itObj.optJSONObject("post_clip_meme")
            val postClipMeme = if (postClipMemeObj != null) {
                val pmImg = postClipMemeObj.optString("img", "").trim()
                val pmPrompt = postClipMemeObj.optString("prompt", "").trim()
                val pmDur = postClipMemeObj.optDouble("duration", 1.0).toFloat().coerceIn(0.5f, 2.0f)
                val pmSfx = postClipMemeObj.optString("sfx", "").trim()
                val pmSfxVol = postClipMemeObj.optDouble("sfx_volume", 0.85).toFloat().coerceIn(0f, 1f)
                val pmZoom = PostClipMemeZoomStyle.fromJson(postClipMemeObj.optString("zoom_style", "punch_in"))
                val pmArtStyle = MemeArtStyle.fromJson(postClipMemeObj.optString("art_style", "auto"))
                RankingPostClipMeme(
                    img = pmImg,
                    prompt = pmPrompt,
                    durationSec = pmDur,
                    sfx = pmSfx,
                    sfxVolume = pmSfxVol,
                    zoomStyle = pmZoom,
                    artStyle = pmArtStyle
                )
            } else null

            val focusCalloutObj = itObj.optJSONObject("focus_callout")
            val focusCallout = if (focusCalloutObj != null) {
                val fcType = RankingFocusCalloutType.fromJson(focusCalloutObj.optString("type", "circle"))
                val fcX = focusCalloutObj.optDouble("x", 0.5).toFloat().coerceIn(0f, 1f)
                val fcY = focusCalloutObj.optDouble("y", 0.5).toFloat().coerceIn(0f, 1f)
                val fcStart = focusCalloutObj.optDouble("start", 0.0).toFloat().coerceIn(0f, (clipDurSec - 0.15f).coerceAtLeast(0f))
                val rawEnd = focusCalloutObj.optDouble("end", (fcStart + 1.5).toDouble()).toFloat()
                val fcEnd = rawEnd.coerceIn((fcStart + 0.15f).coerceAtMost(clipDurSec), clipDurSec)
                val fcColor = focusCalloutObj.optString("color", "#EF4444").trim().ifBlank { "#EF4444" }
                val fcRadius = focusCalloutObj.optDouble("radius", 0.14).toFloat().coerceIn(0.03f, 0.45f)
                val fcRx = focusCalloutObj.optDouble("rx", 0.0).toFloat().coerceIn(0f, 0.45f)
                val fcRy = focusCalloutObj.optDouble("ry", 0.0).toFloat().coerceIn(0f, 0.45f)
                val fcAngle = focusCalloutObj.optDouble("angle", 45.0).toFloat()
                val fcStroke = focusCalloutObj.optDouble("stroke_width", 10.0).toFloat().coerceIn(2f, 32f)
                RankingFocusCallout(
                    type = fcType,
                    x = fcX,
                    y = fcY,
                    startSec = fcStart,
                    endSec = fcEnd,
                    colorHex = fcColor,
                    radius = fcRadius,
                    rx = fcRx,
                    ry = fcRy,
                    angle = fcAngle,
                    strokeWidth = fcStroke
                )
            } else null

            val captionY = itObj.optDouble("caption_y", 0.215).toFloat().coerceIn(0.175f, 0.775f)
            val cropX = itObj.optDouble("crop_x", 0.5).toFloat().coerceIn(0.0f, 1.0f)
            val cropZoom = itObj.optDouble("crop_zoom", 1.0).toFloat().coerceIn(1.0f, 1.4f)
            val itemVideoColorBoost: Boolean? = if (
                itObj.has("video_color_boost") &&
                !itObj.isNull("video_color_boost") &&
                itObj.opt("video_color_boost") is Boolean
            ) {
                itObj.optBoolean("video_color_boost")
            } else null

            items += RankingItem(
                rank = slotNumber,
                label = itObj.optString("label", "Highlight #${i + 1}"),
                colorHex = colorHex,
                sourceIndex = itObj.optInt("source_index", 0),
                mediaFilename = itObj.optString("media", "").trim().takeIf { it.isNotEmpty() },
                videoUri = existingVideoUri,
                videoLabel = existingVideoLabel,
                clipStartMs = startMs,
                clipEndMs = endMs,
                clipVolume = itObj.optDouble("clip_volume", 1.0).toFloat().coerceIn(0f, 1f),
                zoom = itObj.optDouble("zoom", 1.08).toFloat().coerceIn(1.0f, 2.2f),
                offsetY = itObj.optDouble("offset_y", 0.0).toFloat().coerceIn(-0.5f, 0.5f),
                sfxCue = itObj.optString("sfx", "").trim().takeIf { it.isNotEmpty() },
                sfxOffsetSec = itObj.optDouble("sfx_offset", 0.0).toFloat().coerceIn(0f, clipDurSec),
                sfxEvents = sfxEventsList,
                impactFx = impactFx,
                bleepRanges = bleepList,
                commentary = itObj.optString("commentary", ""),
                mascotAction = mascotAction,
                mascotActionPunchline = mascotActionPunchline,
                mascotAccessory = mascotAccessory,
                highlightBeatSec = highlightBeatSec,
                flipH = flipH,
                whiteIntroCard = whiteIntroCard,
                whiteCardSyncTts = whiteCardSyncTts,
                whiteCardDurationMs = whiteCardDurationMs,
                whiteCardWords = whiteCardWords,
                clipCaption = clipCaption,
                clipCaption2 = clipCaption2,
                clipCaption2OffsetSec = clipCaption2OffsetSec,
                climaxBwDrop = climaxBwDrop,
                climaxBwDurationSec = climaxBwDurationSec,
                climaxEmoji = climaxEmoji,
                memeOverlays = memeOverlaysList,
                postClipMeme = postClipMeme,
                focusCallout = focusCallout,
                captionY = captionY,
                cropX = cropX,
                cropZoom = cropZoom,
                videoColorBoost = itemVideoColorBoost
            )
        }
        val maxSlot = items.maxOfOrNull { it.rank } ?: 6
        val totalSlots = obj.optInt("total_slots", maxOf(maxSlot, items.size).coerceIn(1, 10)).coerceIn(1, 10)
        val line1 = obj.optString("title_line1", title)
        val line2 = obj.optString("title_line2", "")
        val rawFlashMs = obj.optInt("flash_ms", 180)
        val flashMs = rawFlashMs.coerceIn(0, 350)
        if (rawFlashMs != flashMs) {
            ActionTraceLogger.log(TraceTag.DURATION_CLAMP, "flash_ms clamped from $rawFlashMs to $flashMs.")
        }
        val flashSfx = obj.optString("flash_sfx", "").trim()
        val flashSfxVolume = obj.optDouble("flash_sfx_volume", 0.80).toFloat().coerceIn(0f, 1.0f)
        val sfxCutOnTransition = obj.optBoolean("sfx_cut_on_transition", true)
        val centerPopIntro = obj.optBoolean("center_pop_intro", true)
        val showCommentaryCaptions = obj.optBoolean("show_commentary_captions", true)
        val bgmVolume = obj.optDouble("bgm_volume", 0.16).toFloat().coerceIn(0f, 0.40f)
        val sfxVolume = obj.optDouble("sfx_volume", 0.75).toFloat().coerceIn(0f, 1.0f)
        val hostMascotEnabled = obj.optBoolean("host_mascot_enabled", false)
        val hostArchetype = HostArchetype.fromJson(obj.optString("host_archetype", ""))
        val hostTheme = HostTheme.fromJsonOrNull(obj.optString("host_theme", ""))
        val hostStage = HostStage.fromJsonOrNull(obj.optString("host_stage", ""))
        val heavyEditPolish = obj.optBoolean("heavy_edit_polish", false)
        val hostRoamingEnabled = obj.optBoolean("host_roaming_enabled", false)
        val autoTeaserEnabled = obj.optBoolean("auto_teaser_enabled", false)
        val freezeSpotlightEnabled = obj.optBoolean("freeze_spotlight_enabled", false)
        val cardTakeoverEnabled = obj.optBoolean("card_takeover_enabled", false)
        val viewportTexture = ViewportTexture.fromJson(obj.optString("viewport_texture", ""))
        val autoProceduralBgm = obj.optBoolean("auto_procedural_bgm", false)
        val stripExportMetadata = obj.optBoolean("strip_export_metadata", true)
        val clipAudioPitch = obj.optDouble("clip_audio_pitch", 1.0).toFloat().coerceIn(0.85f, 1.15f)
        val clipPitchAutoVary = obj.optBoolean("clip_pitch_auto_vary", false)
        val clipPlaybackSpeed = obj.optDouble("clip_playback_speed", 1.0).toFloat().coerceIn(1.0f, 1.08f)
        val clipAntiMusicEq = obj.optBoolean("clip_anti_music_eq", false)
        val visualShieldEnabled = obj.optBoolean("visual_shield_enabled", false)
        val flashStyle = RankingFlashStyle.fromJson(obj.optString("flash_style", "black"))
        val showEmptyRankSlots = obj.optBoolean("show_empty_rank_slots", false)
        val cleanMinimalFrame = obj.optBoolean("clean_minimal_frame", false)
        val kineticBottomCaptions: Boolean? = if (
            obj.has("kinetic_bottom_captions") &&
            !obj.isNull("kinetic_bottom_captions") &&
            obj.opt("kinetic_bottom_captions") is Boolean
        ) {
            obj.optBoolean("kinetic_bottom_captions")
        } else {
            null
        }
        val bgmVibe = RankingBgmVibe.fromJson(obj.optString("bgm_vibe", "default"))
        val brandWatermark = obj.optString("brand_watermark", "").trim()
        val rawBgm = obj.optString("bgm", "").trim()
        val autoVaultBgm = rawBgm.equals("AUTO_VAULT", ignoreCase = true) ||
            obj.optBoolean("auto_vault_bgm", false)
        val ttsSpeed = obj.optDouble("tts_speed", 1.12).toFloat().coerceIn(0.85f, 1.35f)
        val allowProceduralBgmFallback = obj.optBoolean("allow_procedural_bgm_fallback", true)
        val videoColorBoost = obj.optBoolean("video_color_boost", false)

        return RhymeProject(
            mode = ProjectMode.RANKING,
            title = if (obj.has("title")) title else listOf(line1, ColorSpanTextParser.stripTags(line2)).filter { it.isNotBlank() }.joinToString(" "),
            watermark = watermark,
            sourceVideoUri = existingVideoUri,
            sourceVideoLabel = existingVideoLabel,
            bgmVolume = bgmVolume,
            sfxVolume = sfxVolume,
            rankingStyle = style,
            rankingTotalSlots = totalSlots,
            rankingTitleLine1 = line1,
            rankingTitleLine2 = line2,
            rankingFlashMs = flashMs,
            rankingFlashSfx = flashSfx,
            rankingFlashSfxVolume = flashSfxVolume,
            rankingSfxCutOnTransition = sfxCutOnTransition,
            rankingCenterPopIntro = centerPopIntro,
            rankingOrder = order,
            rankingCommentaryStyle = commentaryStyle,
            showCommentaryCaptions = showCommentaryCaptions,
            hostMascotEnabled = hostMascotEnabled,
            hostArchetype = hostArchetype,
            hostTheme = hostTheme,
            hostStage = hostStage,
            heavyEditPolish = heavyEditPolish,
            hostRoamingEnabled = hostRoamingEnabled,
            autoTeaserEnabled = autoTeaserEnabled,
            freezeSpotlightEnabled = freezeSpotlightEnabled,
            cardTakeoverEnabled = cardTakeoverEnabled,
            viewportTexture = viewportTexture,
            autoProceduralBgm = autoProceduralBgm,
            stripExportMetadata = stripExportMetadata,
            clipAudioPitch = clipAudioPitch,
            clipPitchAutoVary = clipPitchAutoVary,
            clipPlaybackSpeed = clipPlaybackSpeed,
            clipAntiMusicEq = clipAntiMusicEq,
            visualShieldEnabled = visualShieldEnabled,
            flashStyle = flashStyle,
            showEmptyRankSlots = showEmptyRankSlots,
            cleanMinimalFrame = cleanMinimalFrame,
            kineticBottomCaptions = kineticBottomCaptions,
            bgmVibe = bgmVibe,
            brandWatermark = brandWatermark,
            autoVaultBgm = autoVaultBgm,
            ttsSpeed = ttsSpeed,
            allowProceduralBgmFallback = allowProceduralBgmFallback,
            videoColorBoost = videoColorBoost,
            rankingItems = items
        )
    }

    private fun parseReaction(
        obj: JSONObject,
        title: String,
        watermark: String,
        existingVideoUri: String?,
        existingVideoLabel: String?,
        warnings: MutableList<String>
    ): RhymeProject {
        val layout = ReactionLayout.fromJson(obj.optString("layout", "split_screen"))
        val splitRatio = obj.optDouble("split_ratio", 0.50).toFloat().coerceIn(0.40f, 0.60f)
        val swapPositions = obj.optBoolean("swap_positions", false)
        val pipCorner = PipCorner.fromJson(obj.optString("pip_corner", "BOTTOM_RIGHT"))
        val pipScale = obj.optDouble("pip_scale", 0.34).toFloat().coerceIn(0.25f, 0.45f)
        val srcStart = parseTimeToMs(obj.opt("source_clip_start")) ?: 0L
        val parsedEnd = parseTimeToMs(obj.opt("source_clip_end")) ?: (srcStart + 20_000L)
        val srcEnd = parsedEnd.coerceAtLeast(srcStart + 500L)
        if (parsedEnd < srcStart + 500L) {
            ActionTraceLogger.log(TraceTag.DURATION_CLAMP, "Reaction source_clip_end clamped to ${srcEnd}ms.")
            warnings += "Reaction source_clip_end clamped to minimum 0.5s."
        }
        val reactorStart = parseTimeToMs(obj.opt("reactor_start")) ?: 0L

        return RhymeProject(
            mode = ProjectMode.REACTION,
            title = title,
            watermark = watermark,
            sourceVideoUri = existingVideoUri,
            sourceVideoLabel = existingVideoLabel,
            reactionLayout = layout,
            reactionSplitRatio = splitRatio,
            swapPositions = swapPositions,
            pipCorner = pipCorner,
            pipScale = pipScale,
            sourceClipStartMs = srcStart,
            sourceClipEndMs = srcEnd,
            reactorStartMs = reactorStart,
            sourceVolume = obj.optDouble("source_volume", 0.35).toFloat().coerceIn(0f, 1f),
            reactorVolume = obj.optDouble("reactor_volume", 1.0).toFloat().coerceIn(0f, 1f),
            sourceZoom = obj.optDouble("source_zoom", 1.05).toFloat().coerceIn(1.0f, 2.2f),
            sourceOffsetY = obj.optDouble("source_offset_y", 0.0).toFloat().coerceIn(-0.5f, 0.5f),
            reactorZoom = obj.optDouble("reactor_zoom", 1.10).toFloat().coerceIn(1.0f, 2.2f),
            reactorOffsetY = obj.optDouble("reactor_offset_y", 0.0).toFloat().coerceIn(-0.5f, 0.5f)
        )
    }

    private fun parseLinesArray(linesArray: JSONArray?): List<RhymeLine> {
        if (linesArray == null) return emptyList()
        val lines = mutableListOf<RhymeLine>()
        for (lIdx in 0 until linesArray.length()) {
            val lObj = linesArray.optJSONObject(lIdx) ?: continue
            val lStartSec = (parseTimeToMs(lObj.opt("start")) ?: 0L) / 1000.0
            val lEndSec = (parseTimeToMs(lObj.opt("end")) ?: ((lStartSec + 2.5) * 1000.0).roundToLong()) / 1000.0
            val text = lObj.optString("text", "")
            val isHaymaker = lObj.optBoolean("haymaker", false)
            val tokens = RhymeTextParser.parseLine(text, lStartSec, lEndSec)
            lines += RhymeLine(
                startSec = lStartSec,
                endSec = lEndSec.coerceAtLeast(lStartSec + 0.1),
                rawText = text,
                tokens = tokens,
                isHaymaker = isHaymaker
            )
        }
        return lines
    }

    fun toJsonObject(project: RhymeProject): JSONObject {
        return JSONObject().apply {
            put("mode", project.mode.jsonValue)
            put("title", project.title)
            if (project.watermark.isNotBlank()) put("watermark", project.watermark)
            val resolvedMedia = project.mediaFilename ?: project.sourceVideoLabel
            if (!resolvedMedia.isNullOrBlank()) put("media", resolvedMedia)
            val resolvedBgm = project.bgmFilename ?: project.bgmLabel
            if (!resolvedBgm.isNullOrBlank()) put("bgm", resolvedBgm)
            if (!project.sfxFilename.isNullOrBlank()) put("sfx", project.sfxFilename)

            when (project.mode) {
                ProjectMode.RHYME_CHECK -> {
                    put("emcee", project.emcee)
                    put("badge", project.badge)
                    if (project.brandHandle.isNotBlank()) put("brand_handle", project.brandHandle)
                    put("card_theme", project.cardTheme.jsonValue)
                    put("clip_start", formatMsToTimestamp(project.clipStartMs))
                    put("clip_end", formatMsToTimestamp(project.clipEndMs))
                    put("split_ratio", (project.splitRatio * 100).roundToLong() / 100.0)
                    put("video_zoom", (project.videoZoom * 100).roundToLong() / 100.0)
                    put("video_offset_x", (project.videoOffsetX * 100).roundToLong() / 100.0)
                    put("video_offset_y", (project.videoOffsetY * 100).roundToLong() / 100.0)
                    put("font_scale", (project.fontScale * 100).roundToLong() / 100.0)
                    if (project.optionalIntroNarration.isNotBlank()) {
                        put("optional_intro_narration", project.optionalIntroNarration)
                    }
                    if (project.hookBanner.isNotBlank()) {
                        put("hook_banner", project.hookBanner)
                    }
                    if (project.outroCta.isNotBlank()) {
                        put("outro_cta", project.outroCta)
                    }
                    if (!project.popupSfxEnabled) {
                        put("popup_sfx", false)
                    }
                    if (project.audioStartMs > 0L) {
                        put("audio_start", formatMsToTimestamp(project.audioStartMs))
                    }
                    val resolvedBeatName = if (project.beatFilename.isNotBlank()) {
                        project.beatFilename
                    } else if (project.beatSynth == null) {
                        project.beatLabel.orEmpty()
                    } else {
                        ""
                    }
                    if (resolvedBeatName.isNotBlank()) {
                        put("beat", resolvedBeatName)
                    }
                    if (project.beatBpm > 0f) {
                        put("beat_bpm", (project.beatBpm * 10).roundToLong() / 10.0)
                    }
                    if (kotlin.math.abs(project.beatSpeed - 1.0f) > 0.001f) {
                        put("beat_speed", (project.beatSpeed * 1000).roundToLong() / 1000.0)
                    }
                    if (project.beatOffsetMs != 0L) {
                        put("beat_offset_ms", project.beatOffsetMs)
                    }
                    if (project.countLabel != "RHYMED SYLS") {
                        put("count_label", project.countLabel)
                    }
                    project.rhymeMode?.let { put("rhyme_mode", it.jsonValue) }
                    if (!project.showLegend) {
                        put("show_legend", false)
                    }
                    if (project.visualPrerollMs != -65) {
                        put("visual_preroll_ms", project.visualPrerollMs)
                    }
                    if (!project.showSchemeRail) {
                        put("show_scheme_rail", false)
                    }
                    if (project.showRhymeArcs) {
                        put("show_rhyme_arcs", true)
                    }
                    if (!project.voiceRescue) {
                        put("voice_rescue", false)
                    }
                    if (kotlin.math.abs(project.voiceGainDb) > 0.05f) {
                        put("voice_gain_db", (project.voiceGainDb * 10).roundToLong() / 10.0)
                    }
                    if (kotlin.math.abs(project.beatBoostDb - 4.0f) > 0.05f) {
                        put("beat_boost_db", (project.beatBoostDb * 10).roundToLong() / 10.0)
                    }
                    if (kotlin.math.abs(project.sfxLevel - 0.80f) > 0.005f) {
                        put("sfx_level", (project.sfxLevel * 100).roundToLong() / 100.0)
                    }
                    if (!project.loopTailFade) {
                        put("loop_tail_fade", false)
                    }
                    if (resolvedBeatName.isNotBlank() || project.beatSynth != null || kotlin.math.abs(project.beatVolume - 0.48f) > 0.005f) {
                        put("beat_volume", (project.beatVolume * 100).roundToLong() / 100.0)
                    }
                    if (!project.beatDucking) {
                        put("beat_ducking", false)
                    }
                    if (project.beatBreaks.isNotEmpty()) {
                        val breaksJson = JSONArray()
                        for (brk in project.beatBreaks) {
                            breaksJson.put(JSONObject().apply {
                                put("start", (brk.startSec * 100).roundToLong() / 100.0)
                                put("end", (brk.endSec * 100).roundToLong() / 100.0)
                                if (brk.resumeAtSec > 0.001) {
                                    put("resume_at", (brk.resumeAtSec * 100).roundToLong() / 100.0)
                                }
                                if (brk.sfx.isNotBlank()) {
                                    put("sfx", brk.sfx)
                                }
                                if (brk.isTapeStop) {
                                    put("fx", "tape_stop")
                                }
                            })
                        }
                        put("beat_breaks", breaksJson)
                    }
                    project.beatSynth?.let { bs ->
                        put("beat_synth", JSONObject().apply {
                            if (bs.preset.isNotBlank()) put("preset", bs.preset)
                            put("bpm", (bs.effectiveBpm * 10).roundToLong() / 10.0)
                            put("swing", (bs.swing * 1000).roundToLong() / 1000.0)
                            put("bars", bs.bars.coerceIn(1, 8))
                            put("vinyl_crackle", (bs.vinylCrackle * 1000).roundToLong() / 1000.0)
                            put("lofi_grit", (bs.lofiGrit * 1000).roundToLong() / 1000.0)
                            put("sidechain_duck", (bs.sidechainDuck * 1000).roundToLong() / 1000.0)
                            put("snare_reverb", (bs.snareReverb * 1000).roundToLong() / 1000.0)
                            put("bass_glide_ms", (bs.bassGlideMs * 10).roundToLong() / 10.0)
                            put("beat_punch", bs.beatPunch.jsonValue)
                            bs.instrumentVoice?.let { put("instrument_voice", it.jsonValue) }
                            if (bs.cowbell.isNotBlank()) put("cowbell", bs.cowbell)
                            if (!bs.reentryFx) put("reentry_fx", false)
                            if (bs.kick.isNotBlank()) put("kick", bs.kick)
                            if (bs.snare.isNotBlank()) put("snare", bs.snare)
                            if (bs.hat.isNotBlank()) put("hat", bs.hat)
                            if (bs.openHat.isNotBlank()) put("open_hat", bs.openHat)
                            if (bs.barFills.isNotEmpty()) {
                                val fillsArr = JSONArray()
                                bs.barFills.forEach { fill ->
                                    fillsArr.put(JSONObject().apply {
                                        put("bar", fill.bar)
                                        if (fill.kick.isNotBlank()) put("kick", fill.kick)
                                        if (fill.snare.isNotBlank()) put("snare", fill.snare)
                                        if (fill.hat.isNotBlank()) put("hat", fill.hat)
                                        if (fill.openHat.isNotBlank()) put("open_hat", fill.openHat)
                                    })
                                }
                                put("bar_fills", fillsArr)
                            }
                            if (bs.bassNotes.isNotEmpty()) {
                                put("bass_notes", JSONArray(bs.bassNotes))
                            }
                            if (bs.chords.isNotEmpty()) {
                                put("chords", JSONArray(bs.chords))
                            }
                            if (bs.kickSample.isNotBlank()) put("kick_sample", bs.kickSample)
                            if (bs.snareSample.isNotBlank()) put("snare_sample", bs.snareSample)
                            if (bs.hatSample.isNotBlank()) put("hat_sample", bs.hatSample)
                            if (bs.openHatSample.isNotBlank()) put("open_hat_sample", bs.openHatSample)
                        })
                    }
                    if (project.videoFilter != RhymeVideoFilter.CLEAN) {
                        put("video_filter", project.videoFilter.jsonValue)
                    }
                    if (!project.haymakerShake) {
                        put("haymaker_shake", false)
                    }
                    if (project.haymakerSfx.isNotBlank()) {
                        put("haymaker_sfx", project.haymakerSfx)
                    }
                    val pagesJson = JSONArray()
                    for (page in project.pages) {
                        val pObj = JSONObject()
                        pObj.put("start", page.startSec)
                        pObj.put("end", page.endSec)
                        val linesJson = JSONArray()
                        for (line in page.lines) {
                            linesJson.put(JSONObject().apply {
                                put("start", line.startSec)
                                put("end", line.endSec)
                                put("text", line.rawText)
                                if (line.isHaymaker) put("haymaker", true)
                            })
                        }
                        pObj.put("lines", linesJson)
                        pagesJson.put(pObj)
                    }
                    put("pages", pagesJson)
                    if (project.popups.isNotEmpty()) {
                        val popupsJson = JSONArray()
                        for (popup in project.popups) {
                            popupsJson.put(JSONObject().apply {
                                if (!popup.imageFilename.isNullOrBlank()) put("popup_img", popup.imageFilename)
                                if (popup.title.isNotBlank()) put("popup_title", popup.title)
                                if (popup.subtitle.isNotBlank()) put("popup_sub", popup.subtitle)
                                put("start_sec", popup.startSec)
                                put("end_sec", popup.endSec)
                            })
                        }
                        put("popups", popupsJson)
                    }
                }
                ProjectMode.MOVIE_RECAP -> {
                    put("aspect_ratio", project.recapAspectRatio.jsonValue)
                    put("framing", project.recapFraming.jsonValue)
                    put("color_preset", project.recapColorPreset.jsonValue)
                    put("captions_enabled", project.recapCaptionsEnabled)
                    put("fit_mode", project.recapFitMode.jsonValue)
                    put("bgm_volume", (project.bgmVolume * 100).roundToLong() / 100.0)
                    put("sfx_volume", (project.sfxVolume * 100).roundToLong() / 100.0)
                    val arr = JSONArray()
                    project.scenes.forEach { scene ->
                        arr.put(JSONObject().apply {
                            put("scene_id", scene.sceneId)
                            put("clip_start", formatMsToTimestamp(scene.clipStartMs))
                            put("clip_end", formatMsToTimestamp(scene.clipEndMs))
                            put("zoom", (scene.zoom * 100).roundToLong() / 100.0)
                            put("mirror", scene.mirror)
                            put("narration", scene.narration)
                            if (!scene.sfxCue.isNullOrBlank()) {
                                put("sfx", scene.sfxCue)
                                put("sfx_offset", (scene.sfxOffsetSec * 100).roundToLong() / 100.0)
                            }
                        })
                    }
                    put("scenes", arr)
                }
                ProjectMode.RANKING -> {
                    put("style", project.rankingStyle.jsonValue)
                    put("order", project.rankingOrder.jsonValue)
                    put("total_slots", project.rankingTotalSlots)
                    put("title_line1", project.rankingTitleLine1)
                    put("title_line2", project.rankingTitleLine2)
                    put("flash_ms", project.rankingFlashMs)
                    if (project.rankingFlashSfx.isNotBlank()) {
                        put("flash_sfx", project.rankingFlashSfx)
                        put("flash_sfx_volume", (project.rankingFlashSfxVolume * 100).roundToLong() / 100.0)
                    }
                    put("sfx_cut_on_transition", project.rankingSfxCutOnTransition)
                    put("center_pop_intro", project.rankingCenterPopIntro)
                    put("commentary_style", project.rankingCommentaryStyle.jsonValue)
                    put("bgm_volume", (project.bgmVolume * 100).roundToLong() / 100.0)
                    put("sfx_volume", (project.sfxVolume * 100).roundToLong() / 100.0)
                    if (project.hostMascotEnabled) {
                        put("host_mascot_enabled", true)
                    }
                    if (project.hostMascotEnabled || project.hostArchetype != HostArchetype.REAPER_ILLUMINATI) {
                        put("host_archetype", project.hostArchetype.jsonValue)
                    }
                    project.hostTheme?.let { put("host_theme", it.jsonValue) }
                    project.hostStage?.let { put("host_stage", it.jsonValue) }
                    if (project.heavyEditPolish) {
                        put("heavy_edit_polish", true)
                    }
                    if (project.hostRoamingEnabled) {
                        put("host_roaming_enabled", true)
                    }
                    if (project.autoTeaserEnabled) {
                        put("auto_teaser_enabled", true)
                    }
                    if (project.freezeSpotlightEnabled) {
                        put("freeze_spotlight_enabled", true)
                    }
                    if (project.cardTakeoverEnabled) {
                        put("card_takeover_enabled", true)
                    }
                    if (project.viewportTexture != ViewportTexture.NONE) {
                        put("viewport_texture", project.viewportTexture.jsonValue)
                    }
                    if (project.autoProceduralBgm) {
                        put("auto_procedural_bgm", true)
                    }
                    if (!project.stripExportMetadata) {
                        put("strip_export_metadata", false)
                    }
                    if (kotlin.math.abs(project.clipAudioPitch - 1.0f) > 0.001f) {
                        put("clip_audio_pitch", (project.clipAudioPitch * 1000).roundToLong() / 1000.0)
                    }
                    if (project.clipPitchAutoVary) {
                        put("clip_pitch_auto_vary", true)
                    }
                    if (kotlin.math.abs(project.clipPlaybackSpeed - 1.0f) > 0.001f) {
                        put("clip_playback_speed", (project.clipPlaybackSpeed * 1000).roundToLong() / 1000.0)
                    }
                    if (project.clipAntiMusicEq) {
                        put("clip_anti_music_eq", true)
                    }
                    if (project.visualShieldEnabled) {
                        put("visual_shield_enabled", true)
                    }
                    if (project.flashStyle != RankingFlashStyle.BLACK) {
                        put("flash_style", project.flashStyle.jsonValue)
                    }
                    if (project.showEmptyRankSlots) {
                        put("show_empty_rank_slots", true)
                    }
                    if (project.cleanMinimalFrame) {
                        put("clean_minimal_frame", true)
                    }
                    project.kineticBottomCaptions?.let {
                        put("kinetic_bottom_captions", it)
                    }
                    if (project.bgmVibe != RankingBgmVibe.DEFAULT) {
                        put("bgm_vibe", project.bgmVibe.jsonValue)
                    }
                    if (project.brandWatermark.isNotBlank()) {
                        put("brand_watermark", project.brandWatermark)
                    }
                    if (project.usesAutoVaultBgm && (project.bgmFilename.isNullOrBlank() || project.bgmFilename.equals("AUTO_VAULT", ignoreCase = true))) {
                        put("bgm", "AUTO_VAULT")
                    }
                    if (kotlin.math.abs(project.ttsSpeed - 1.12f) > 0.005f) {
                        put("tts_speed", (project.ttsSpeed * 100).roundToLong() / 100.0)
                    }
                    if (!project.allowProceduralBgmFallback) {
                        put("allow_procedural_bgm_fallback", false)
                    }
                    if (project.videoColorBoost) {
                        put("video_color_boost", true)
                    }
                    if (!project.showCommentaryCaptions) {
                        put("show_commentary_captions", false)
                    }
                    val arr = JSONArray()
                    project.rankingItems.forEach { item ->
                        arr.put(JSONObject().apply {
                            put("slot", item.rank)
                            put("label", item.label)
                            put("color", item.colorHex)
                            if (!item.mediaFilename.isNullOrBlank()) put("media", item.mediaFilename)
                            put("source_index", item.sourceIndex)
                            put("clip_start", formatMsToTimestamp(item.clipStartMs))
                            put("clip_end", formatMsToTimestamp(item.clipEndMs))
                            put("clip_volume", (item.clipVolume * 100).roundToLong() / 100.0)
                            put("zoom", (item.zoom * 100).roundToLong() / 100.0)
                            put("offset_y", (item.offsetY * 100).roundToLong() / 100.0)
                            if (item.impactFx != RankingImpactFx.NONE) {
                                put("impact_fx", item.impactFx.jsonValue)
                            }
                            if (item.bleepRanges.isNotEmpty()) {
                                val bleepArr = JSONArray()
                                item.bleepRanges.forEach { br ->
                                    bleepArr.put(JSONObject().apply {
                                        put("start", (br.startSec * 100).roundToLong() / 100.0)
                                        put("end", (br.endSec * 100).roundToLong() / 100.0)
                                    })
                                }
                                put("bleep_ranges", bleepArr)
                            }
                            if (item.sfxEvents.isNotEmpty()) {
                                val evArr = JSONArray()
                                item.sfxEvents.forEach { ev ->
                                    if (ev.sfxCue.isNotBlank()) {
                                        evArr.put(JSONObject().apply {
                                            put("sfx", ev.sfxCue)
                                            put("offset", (ev.offsetSec * 100).roundToLong() / 100.0)
                                            if (ev.volume != null) {
                                                put("volume", (ev.volume * 100).roundToLong() / 100.0)
                                            }
                                        })
                                    }
                                }
                                put("sfx_events", evArr)
                            }
                            if (!item.sfxCue.isNullOrBlank()) {
                                put("sfx", item.sfxCue)
                                put("sfx_offset", (item.sfxOffsetSec * 100).roundToLong() / 100.0)
                            }
                            if (item.commentary.isNotBlank()) put("commentary", item.commentary)
                            item.mascotAction?.let { put("mascot_action", it.jsonValue) }
                            item.mascotActionPunchline?.let { put("mascot_action_punchline", it.jsonValue) }
                            item.mascotAccessory?.let { put("mascot_accessory", it.jsonValue) }
                            if (item.highlightBeatSec >= 0f) {
                                put("highlight_beat_sec", (item.highlightBeatSec * 100).roundToLong() / 100.0)
                            }
                            if (item.flipH) {
                                put("flip_h", true)
                            }
                            if (item.whiteIntroCard) {
                                put("white_intro_card", true)
                                if (!item.whiteCardSyncTts) put("white_card_sync_tts", false)
                                put("white_card_duration_ms", item.whiteCardDurationMs.coerceIn(700, 2800))
                                if (item.whiteCardWords.isNotBlank()) put("white_card_words", item.whiteCardWords)
                            }
                            if (item.clipCaption.isNotBlank()) put("clip_caption", item.clipCaption)
                            if (item.clipCaption2.isNotBlank()) put("clip_caption_2", item.clipCaption2)
                            if (item.clipCaption2OffsetSec >= 0f) {
                                put("clip_caption_2_offset", (item.clipCaption2OffsetSec * 100).roundToLong() / 100.0)
                            }
                            if (item.climaxBwDrop) {
                                put("climax_bw_drop", true)
                                put("climax_bw_duration", (item.climaxBwDurationSec * 100).roundToLong() / 100.0)
                                if (item.climaxEmoji != "💀") put("climax_emoji", item.climaxEmoji)
                            }
                            item.focusCallout?.let { fc ->
                                put("focus_callout", JSONObject().apply {
                                    put("type", fc.type.jsonValue)
                                    put("x", (fc.x * 1000).roundToLong() / 1000.0)
                                    put("y", (fc.y * 1000).roundToLong() / 1000.0)
                                    put("start", (fc.startSec * 100).roundToLong() / 100.0)
                                    put("end", (fc.endSec * 100).roundToLong() / 100.0)
                                    put("color", fc.colorHex)
                                    put("radius", (fc.radius * 1000).roundToLong() / 1000.0)
                                    if (fc.rx > 0.001f) put("rx", (fc.rx * 1000).roundToLong() / 1000.0)
                                    if (fc.ry > 0.001f) put("ry", (fc.ry * 1000).roundToLong() / 1000.0)
                                    put("angle", (fc.angle * 10).roundToLong() / 10.0)
                                    put("stroke_width", (fc.strokeWidth * 10).roundToLong() / 10.0)
                                })
                            }
                            item.postClipMeme?.let { pm ->
                                put("post_clip_meme", JSONObject().apply {
                                    if (pm.img.isNotBlank()) put("img", pm.img)
                                    if (pm.prompt.isNotBlank()) put("prompt", pm.prompt)
                                    put("duration", (pm.durationSec * 100).roundToLong() / 100.0)
                                    if (pm.sfx.isNotBlank()) {
                                        put("sfx", pm.sfx)
                                        put("sfx_volume", (pm.sfxVolume * 100).roundToLong() / 100.0)
                                    }
                                    if (pm.zoomStyle != PostClipMemeZoomStyle.PUNCH_IN) {
                                        put("zoom_style", pm.zoomStyle.jsonValue)
                                    }
                                    if (pm.artStyle != MemeArtStyle.AUTO) {
                                        put("art_style", pm.artStyle.jsonValue)
                                    }
                                })
                            }
                            if (kotlin.math.abs(item.captionY - 0.215f) > 0.001f) {
                                put("caption_y", (item.captionY * 1000).roundToLong() / 1000.0)
                            }
                            if (kotlin.math.abs(item.cropX - 0.5f) > 0.001f) {
                                put("crop_x", (item.cropX * 1000).roundToLong() / 1000.0)
                            }
                            if (kotlin.math.abs(item.cropZoom - 1.0f) > 0.001f) {
                                put("crop_zoom", (item.cropZoom * 1000).roundToLong() / 1000.0)
                            }
                            item.videoColorBoost?.let { put("video_color_boost", it) }
                            if (item.memeOverlays.isNotEmpty()) {
                                val memeArr = JSONArray()
                                item.memeOverlays.forEach { mo ->
                                    memeArr.put(JSONObject().apply {
                                        if (mo.img.isNotBlank()) put("img", mo.img)
                                        if (mo.prompt.isNotBlank()) put("prompt", mo.prompt)
                                        put("style", mo.style.jsonValue)
                                        put("offset", (mo.offsetSec * 100).roundToLong() / 100.0)
                                        put("duration", (mo.durationSec * 100).roundToLong() / 100.0)
                                        put("opacity", (mo.opacity * 100).roundToLong() / 100.0)
                                        if (mo.artStyle != MemeArtStyle.AUTO) {
                                            put("art_style", mo.artStyle.jsonValue)
                                        }
                                    })
                                }
                                put("meme_overlays", memeArr)
                            }
                        })
                    }
                    put("items", arr)
                }
                ProjectMode.REACTION -> {
                    put("layout", project.reactionLayout.jsonValue)
                    put("split_ratio", (project.reactionSplitRatio * 100).roundToLong() / 100.0)
                    put("swap_positions", project.swapPositions)
                    put("pip_corner", project.pipCorner.jsonValue)
                    put("pip_scale", (project.pipScale * 100).roundToLong() / 100.0)
                    put("source_clip_start", formatMsToTimestamp(project.sourceClipStartMs))
                    put("source_clip_end", formatMsToTimestamp(project.sourceClipEndMs))
                    put("reactor_start", formatMsToTimestamp(project.reactorStartMs))
                    put("source_volume", (project.sourceVolume * 100).roundToLong() / 100.0)
                    put("reactor_volume", (project.reactorVolume * 100).roundToLong() / 100.0)
                    put("source_zoom", (project.sourceZoom * 100).roundToLong() / 100.0)
                    put("reactor_zoom", (project.reactorZoom * 100).roundToLong() / 100.0)
                }
            }
        }
    }

    fun toPrettyJson(project: RhymeProject): String = toJsonObject(project).toString(2)

    /**
     * V3.8 Module 6: Non-blocking Pre-Flight Diagnostics for Ranking Mode.
     */
    fun validateRankingPreflight(
        project: RhymeProject,
        vaultItems: List<MediaVaultItem> = emptyList()
    ): List<String> {
        if (project.mode != ProjectMode.RANKING) return emptyList()
        val warnings = mutableListOf<String>()

        // 1. BGM Fallback Warning
        if (project.usesAutoVaultBgm && MediaVaultRepository.resolveRankingBgmTracks(vaultItems).isEmpty()) {
            warnings += if (project.allowProceduralBgmFallback) {
                "BGM Fallback: \"bgm\": \"AUTO_VAULT\" is active, but 0 tracks were found in Vault RankingBGM folder — audio will use procedural BGM fallback."
            } else {
                "BGM Muted: \"bgm\": \"AUTO_VAULT\" is active with 0 Vault RankingBGM tracks and procedural fallback disabled."
            }
        }

        val ordered = RankingTimelineHelper.orderedItems(project)
        for (i in ordered.indices) {
            val item = ordered[i]
            val clipDurMs = item.clipDurationMs
            val clipDurSec = clipDurMs / 1000.0f

            // 2. Dead-Air Stack Warning
            if (i < ordered.lastIndex) {
                val postMeme = item.postClipMeme
                val nextItem = ordered[i + 1]
                if (postMeme != null && nextItem.whiteIntroCard) {
                    val postMs = (postMeme.durationSec.coerceIn(0.5f, 2.0f) * 1000f).roundToLong()
                    val nextPhaseAMs = RankingTimelinePlan.resolvePhaseADurationMs(
                        item = nextItem,
                        displayOrderIndex = i + 1,
                        autoTeaserEnabled = project.autoTeaserEnabled,
                        ttsSpeed = project.ttsSpeed
                    )
                    val combinedMs = postMs + nextPhaseAMs
                    if (combinedMs > 2200L) {
                        warnings += "Dead-Air Stack: Slot #${item.rank} post-clip meme (${postMs}ms) + Slot #${nextItem.rank} white intro (${nextPhaseAMs}ms) = ${String.format("%.1f", combinedMs / 1000f)}s (> 2.2s)."
                    }
                }
            }

            // 3. Short clip_caption_2 Warning
            if (item.clipCaption2.isNotBlank() && item.clipCaption2OffsetSec >= 0f) {
                val offsetMs = (item.clipCaption2OffsetSec * 1000f).roundToLong()
                val remainingMs = clipDurMs - offsetMs
                if (remainingMs < 1000L) {
                    val extra = if (remainingMs < 550L) " (auto-suppressed < 0.55s)" else ""
                    warnings += "Short Caption 2: Slot #${item.rank} clip_caption_2 has only ${remainingMs.coerceAtLeast(0L)}ms remaining (< 1.0s)$extra."
                }
            }

            // 4. Out-of-Bounds Timing Warning
            if (item.sfxOffsetSec > clipDurSec + 0.001f) {
                warnings += "Out-of-Bounds Timing: Slot #${item.rank} sfx_offset (${String.format("%.2f", item.sfxOffsetSec)}s) exceeds clip duration (${String.format("%.2f", clipDurSec)}s)."
            }
            item.sfxEvents.forEachIndexed { evIdx, ev ->
                if (ev.offsetSec > clipDurSec + 0.001f) {
                    warnings += "Out-of-Bounds Timing: Slot #${item.rank} sfx_events[$evIdx].offset (${String.format("%.2f", ev.offsetSec)}s) exceeds clip duration (${String.format("%.2f", clipDurSec)}s)."
                }
            }
            if (item.highlightBeatSec > clipDurSec + 0.001f) {
                warnings += "Out-of-Bounds Timing: Slot #${item.rank} highlight_beat_sec (${String.format("%.2f", item.highlightBeatSec)}s) exceeds clip duration (${String.format("%.2f", clipDurSec)}s)."
            }
            item.focusCallout?.let { fc ->
                if (fc.startSec > clipDurSec + 0.001f) {
                    warnings += "Out-of-Bounds Timing: Slot #${item.rank} focus_callout.start (${String.format("%.2f", fc.startSec)}s) exceeds clip duration (${String.format("%.2f", clipDurSec)}s)."
                }
            }

            // 5. Short Clip Payoff Warning
            if (clipDurMs < 2500L) {
                warnings += "Short Clip Payoff: Slot #${item.rank} (${item.label}) is ${clipDurMs}ms (< 2.5s), which may feel rushed."
            }
        }
        return warnings.distinct()
    }
}

object RhymeTemplates {

    data class TemplatePreset(
        val id: String,
        val mode: ProjectMode,
        val name: String,
        val subtitle: String,
        val json: String
    )

    val presets: List<TemplatePreset> = listOf(
        TemplatePreset(
            id = "fliptop_multis",
            mode = ProjectMode.RHYME_CHECK,
            name = "Sample Tagalog Multis",
            subtitle = "10-bar Tagalog battle scheme · @sec precision",
            json = """
{
  "mode": "rhyme_check",
  "emcee": "LOONIE",
  "title": "Round 1 · Multisyllabic Scheme",
  "badge": "RHYME CHECK",
  "card_theme": "light",
  "clip_start": "00:00.0",
  "clip_end": "00:26.0",
  "split_ratio": 0.58,
  "video_zoom": 1.15,
  "video_offset_x": 0.0,
  "video_offset_y": 0.0,
  "font_scale": 1.0,
  "pages": [
    {
      "start": 0.0,
      "end": 26.0,
      "lines": [
        {
          "start": 0.4,
          "end": 3.0,
          "text": "Akala nila [1@0.95]ma[/1][2@1.10]ga[/2][3@1.28]ling[/3], iba ang [1@2.10]pa[/1][2@2.28]ni[/2][3@2.46]ngin[/3]"
        },
        {
          "start": 3.0,
          "end": 5.6,
          "text": "Bawat [4]ka[/4][5]la[/5][6]wa[/6][7]kan[/7], galing sa [4]ka[/4][5]wa[/5][7]lan[/7]"
        },
        {
          "start": 5.6,
          "end": 8.2,
          "text": "Hindi [1]ma[/1][2]ka[/2][3]lim[/3]utan ang [1]ta[/1][2]ma[/2][3]ng di[/3]in"
        },
        {
          "start": 8.2,
          "end": 10.8,
          "text": "Sa [4]pa[/4][5]ma[/5][6]ma[/6][7]ra[/7]an na [4]na[/4][5]ka[/5][6]sa[/6][7]nay[/7] na"
        },
        {
          "start": 10.8,
          "end": 13.4,
          "text": "Laging [8]ba[/8][9]la[/9][10]ka[/10]d sa [8]ka[/8][9]la[/9][10]ba[/10]n ang tugma"
        },
        {
          "start": 13.4,
          "end": 16.0,
          "text": "Pati [8]ha[/8][9]la[/9][10]ga[/10] ng [8]pa[/8][9]na[/9][10]ta[/10] ay buo na"
        },
        {
          "start": 16.0,
          "end": 18.6,
          "text": "Walang [11]ma[/11][12]ka[/12][1]pig[/1]il sa [11]pa[/11][12]ki[/12][1]kin[/1]ig"
        },
        {
          "start": 18.6,
          "end": 21.4,
          "text": "Bawat [11]pa[/11][12]la[/12][1]sig[/1] ay [11]ma[/11][12]la[/12][1]mig[/1] sa tinig"
        },
        {
          "start": 21.4,
          "end": 25.0,
          "text": "Kaya [2]sa[/2][3]lin[/3] ng [4]ka[/4][5]ra[/5][6]na[/6][7]san[/7], [8]wa[/8][9]la[/9]ng [10]ka[/10][11]pan[/11][12]tay[/12]"
        }
      ]
    }
  ]
}
            """.trimIndent()
        ),
        TemplatePreset(
            id = "movie_recap_sample",
            mode = ProjectMode.MOVIE_RECAP,
            name = "Sample Movie Recap",
            subtitle = "3 auto-cut thriller scenes with narration",
            json = """
{
  "mode": "movie_recap",
  "title": "Ang Nakatagong Lihim sa Lumang Bahay",
  "aspect_ratio": "9:16",
  "framing": "letterbox_dark",
  "captions_enabled": true,
  "bgm_volume": 0.12,
  "scenes": [
    {
      "scene_id": 1,
      "clip_start": "00:00:02.0",
      "clip_end": "00:00:07.0",
      "zoom": 1.08,
      "mirror": false,
      "narration": "Akala ni Elena ay ordinaryong bahay lang ang nabili nila, hanggang sa makita niya ang kandado sa ilalim ng hagdan."
    },
    {
      "scene_id": 2,
      "clip_start": "00:00:10.0",
      "clip_end": "00:00:15.2",
      "zoom": 1.12,
      "mirror": false,
      "narration": "Pagbukas ng pinto, bumungad ang lumang talaarawan na nakapangalan sa kanya dalawampung taon na ang nakakaraan."
    },
    {
      "scene_id": 3,
      "clip_start": "00:00:18.0",
      "clip_end": "00:00:23.0",
      "zoom": 1.10,
      "mirror": true,
      "narration": "Dito niya napagtanto na hindi aksidente ang pagbabalik nila sa probinsyang ito."
    }
  ]
}
            """.trimIndent()
        ),
        TemplatePreset(
            id = "ranking_sample",
            mode = ProjectMode.RANKING,
            name = "Sample Blind Football Ranking",
            subtitle = "Blind custom reveal [1, 6, 2, 5, 4, 3] · SFX + Flash Cuts",
            json = """
{
  "mode": "ranking",
  "style": "side_list",
  "order": "custom_order",
  "total_slots": 6,
  "title_line1": "Ranking the Funniest",
  "title_line2": "[#FACC15]Football[/] [#EF4444]Moments[/] 💀",
  "flash_ms": 180,
  "center_pop_intro": true,
  "bgm_volume": 0.16,
  "sfx_volume": 0.75,
  "items": [
    {
      "slot": 1,
      "label": "Suiii",
      "color": "#EF4444",
      "clip_start": "00:02.0",
      "clip_end": "00:06.0",
      "clip_volume": 1.0,
      "sfx": "WHOOSH_CUT",
      "sfx_offset": 0.0,
      "commentary": ""
    },
    {
      "slot": 6,
      "label": "Foot Save❌\nFace Save✅",
      "color": "#4ADE80",
      "clip_start": "00:08.0",
      "clip_end": "00:12.2",
      "clip_volume": 1.0,
      "sfx": "POP_CALLOUT",
      "sfx_offset": 1.2,
      "commentary": ""
    },
    {
      "slot": 2,
      "label": "Referee Slip 😭",
      "color": "#22D3EE",
      "clip_start": "00:14.0",
      "clip_end": "00:18.0",
      "clip_volume": 1.0,
      "sfx": "DING_SUCCESS",
      "sfx_offset": 0.5,
      "commentary": ""
    },
    {
      "slot": 5,
      "label": "VAR Check 💀",
      "color": "#FDE047",
      "clip_start": "00:19.0",
      "clip_end": "00:23.0",
      "clip_volume": 1.0,
      "sfx": "BUZZ_ERROR",
      "sfx_offset": 1.0,
      "commentary": ""
    },
    {
      "slot": 4,
      "label": "Dummy Free Kick",
      "color": "#FB923C",
      "clip_start": "00:24.0",
      "clip_end": "00:28.0",
      "clip_volume": 1.0,
      "sfx": "POP_CALLOUT",
      "sfx_offset": 0.4,
      "commentary": ""
    },
    {
      "slot": 3,
      "label": "Goalie Assist 🔥",
      "color": "#F472B6",
      "clip_start": "00:29.0",
      "clip_end": "00:33.5",
      "clip_volume": 1.0,
      "sfx": "DRAMATIC_BOOM",
      "sfx_offset": 0.2,
      "commentary": ""
    }
  ]
}
            """.trimIndent()
        ),
        TemplatePreset(
            id = "reaction_sample",
            mode = ProjectMode.REACTION,
            name = "Sample Reaction Split",
            subtitle = "Split-screen 50/50 with synced reactor clip",
            json = """
{
  "mode": "reaction",
  "title": "GRABE TONG PLOT TWIST!",
  "layout": "split_screen",
  "split_ratio": 0.50,
  "swap_positions": false,
  "pip_corner": "BOTTOM_RIGHT",
  "pip_scale": 0.34,
  "source_clip_start": "00:05.0",
  "source_clip_end": "00:25.0",
  "reactor_start": "00:01.2",
  "source_volume": 0.35,
  "reactor_volume": 1.0,
  "source_zoom": 1.05,
  "reactor_zoom": 1.10
}
            """.trimIndent()
        )
    )

    fun defaultProjectForMode(mode: ProjectMode): RhymeProject {
        val preset = presets.firstOrNull { it.mode == mode } ?: presets.first()
        return when (val res = RhymeJsonParser.parseJson(preset.json)) {
            is JsonImportResult.Success -> res.projects.first()
            is JsonImportResult.Error -> RhymeProject(mode = mode)
        }
    }

    fun defaultProject(): RhymeProject = defaultProjectForMode(ProjectMode.RHYME_CHECK)
}
