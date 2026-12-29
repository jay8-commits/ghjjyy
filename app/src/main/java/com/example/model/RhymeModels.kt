package com.example.model

import com.example.render.HostAccessory
import com.example.render.HostAction
import com.example.render.HostArchetype
import com.example.render.HostStage
import com.example.render.HostTheme
import com.example.render.ViewportTexture
import java.util.UUID

enum class ProjectMode(val jsonValue: String, val label: String) {
    RHYME_CHECK("rhyme_check", "Rhyme Check"),
    MOVIE_RECAP("movie_recap", "Movie Recap"),
    RANKING("ranking", "Ranking"),
    REACTION("reaction", "Reaction");

    companion object {
        fun fromJson(value: String?): ProjectMode {
            return entries.firstOrNull { it.jsonValue.equals(value?.trim(), ignoreCase = true) }
                ?: RHYME_CHECK
        }
    }
}

enum class AspectRatioMode(val jsonValue: String, val label: String, val width: Int, val height: Int) {
    VERTICAL_9_16("9:16", "9:16 Vertical", 1080, 1920),
    WIDESCREEN_16_9("16:9", "16:9 Widescreen", 1920, 1080);

    companion object {
        fun fromJson(value: String?): AspectRatioMode {
            return entries.firstOrNull { it.jsonValue.equals(value?.trim(), ignoreCase = true) }
                ?: VERTICAL_9_16
        }
    }
}

enum class RecapFraming(val jsonValue: String, val label: String) {
    CENTER_CROP("center_crop", "Clean Center-Crop"),
    LETTERBOX_DARK("letterbox_dark", "Letterbox Dark");

    companion object {
        fun fromJson(value: String?): RecapFraming {
            return entries.firstOrNull { it.jsonValue.equals(value?.trim(), ignoreCase = true) }
                ?: LETTERBOX_DARK
        }
    }
}

enum class RecapFitMode(val jsonValue: String, val label: String) {
    TRIM("trim", "Auto-Fit Clip End"),
    SPEED("speed", "Speed Fit (0.85×–1.20×)");

    companion object {
        fun fromJson(value: String?): RecapFitMode {
            return entries.firstOrNull { it.jsonValue.equals(value?.trim(), ignoreCase = true) }
                ?: TRIM
        }
    }
}

enum class RankingStyle(val jsonValue: String, val label: String) {
    SIDE_LIST("side_list", "Side List"),
    LEVEL_CALLOUT("level_callout", "Level Callout");

    companion object {
        fun fromJson(value: String?): RankingStyle {
            return entries.firstOrNull { it.jsonValue.equals(value?.trim(), ignoreCase = true) }
                ?: SIDE_LIST
        }
    }
}

enum class RankingOrder(val jsonValue: String, val label: String) {
    TOP_DOWN("top_down", "Top Down (1 → N)"),
    COUNTDOWN("countdown", "Countdown (N → 1)"),
    CUSTOM_ORDER("custom_order", "Blind / Custom");

    companion object {
        fun fromJson(value: String?): RankingOrder {
            val normalized = value?.trim()?.lowercase()
            if (normalized == "count_up") return TOP_DOWN
            return entries.firstOrNull { it.jsonValue == normalized } ?: CUSTOM_ORDER
        }
    }
}

enum class CommentaryStyle(val jsonValue: String, val label: String) {
    DUCK_OVER_CLIP("duck_over_clip", "Duck Clip Audio (25%)"),
    INTRO_BEFORE_CLIP("intro_before_clip", "Intro Hold Before Clip");

    companion object {
        fun fromJson(value: String?): CommentaryStyle {
            return entries.firstOrNull { it.jsonValue.equals(value?.trim(), ignoreCase = true) }
                ?: DUCK_OVER_CLIP
        }
    }
}

enum class ReactionLayout(val jsonValue: String, val label: String) {
    SPLIT_SCREEN("split_screen", "Split Screen"),
    PIP("pip", "Picture-in-Picture");

    companion object {
        fun fromJson(value: String?): ReactionLayout {
            return entries.firstOrNull { it.jsonValue.equals(value?.trim(), ignoreCase = true) }
                ?: SPLIT_SCREEN
        }
    }
}

enum class PipCorner(val jsonValue: String, val label: String) {
    TOP_LEFT("TOP_LEFT", "Top Left"),
    TOP_RIGHT("TOP_RIGHT", "Top Right"),
    BOTTOM_LEFT("BOTTOM_LEFT", "Bottom Left"),
    BOTTOM_RIGHT("BOTTOM_RIGHT", "Bottom Right");

    companion object {
        fun fromJson(value: String?): PipCorner {
            return entries.firstOrNull { it.jsonValue.equals(value?.trim(), ignoreCase = true) }
                ?: BOTTOM_RIGHT
        }
    }
}

enum class CardTheme(val jsonValue: String, val label: String) {
    LIGHT("light", "Paper Gray"),
    DARK("dark", "Dark Studio");

    companion object {
        fun fromJson(value: String?): CardTheme {
            return entries.firstOrNull { it.jsonValue.equals(value?.trim(), ignoreCase = true) } ?: LIGHT
        }
    }
}

enum class ExportBitrate(val bps: Int, val label: String) {
    MBPS_8(8_000_000, "8M"),
    MBPS_12(12_000_000, "12M"),
    MBPS_16(16_000_000, "16M")
}

enum class ExportFrameRate(val fps: Int, val label: String) {
    FPS_30(30, "30 fps"),
    FPS_60(60, "60 fps")
}

enum class TapSyncMode(val label: String) {
    BAR("Stamp Next Bar"),
    SYLLABLE("Stamp Next Syllable")
}

enum class RecapColorPreset(val jsonValue: String, val label: String) {
    CLEAN("clean", "Clean"),
    CINEMATIC_WARM("cinematic_warm", "Warm"),
    NOIR("noir", "Noir");

    companion object {
        fun fromJson(value: String?): RecapColorPreset {
            return entries.firstOrNull { it.jsonValue.equals(value?.trim(), ignoreCase = true) }
                ?: CLEAN
        }
    }
}

enum class ThemeMode(val label: String) {
    DARK_STUDIO("Dark Studio"),
    LIGHT_CLEAN("Light Clean"),
    SYSTEM("System")
}

enum class SafeZonePlatform(val label: String) {
    OFF("Off"),
    YOUTUBE_SHORTS("YT Shorts"),
    TIKTOK("TikTok"),
    INSTAGRAM_REELS("Reels")
}

enum class RankingImpactFx(val jsonValue: String, val label: String) {
    NONE("none", "None"),
    ZOOM_PUNCH("zoom_punch", "Zoom Punch"),
    MICRO_SHAKE("micro_shake", "Micro Shake");

    companion object {
        fun fromJson(value: String?): RankingImpactFx {
            return entries.firstOrNull { it.jsonValue.equals(value?.trim(), ignoreCase = true) }
                ?: NONE
        }
    }
}

enum class RankingFlashStyle(val jsonValue: String, val label: String) {
    BLACK("black", "Black Cut"),
    WHITE_BLOOM("white_bloom", "White Bloom");

    companion object {
        fun fromJson(value: String?): RankingFlashStyle {
            return entries.firstOrNull { it.jsonValue.equals(value?.trim(), ignoreCase = true) }
                ?: BLACK
        }
    }
}

enum class RankingBgmVibe(val jsonValue: String, val label: String) {
    DEFAULT("default", "Chill Default"),
    CHAOS_PHONK("chaos_phonk", "Chaos Phonk"),
    HYPE_TRAP("hype_trap", "Hype Trap"),
    COMEDIC_BOUNCE("comedic_bounce", "Comedic Bounce");

    companion object {
        fun fromJson(value: String?): RankingBgmVibe {
            val norm = value?.trim()?.lowercase() ?: return DEFAULT
            return entries.firstOrNull { it.jsonValue == norm } ?: DEFAULT
        }
    }
}

enum class MemeOverlayStyle(val jsonValue: String, val label: String) {
    GHOST_BLEND("ghost_blend", "Ghost Blend"),
    CUTAWAY_FULL("cutaway_full", "Full Cutaway"),
    STICKER_POP("sticker_pop", "Sticker Pop"),
    HOST_CUTAWAY_POP("host_cutaway_pop", "Host Cutaway Pop");

    companion object {
        fun fromJson(value: String?): MemeOverlayStyle {
            return entries.firstOrNull { it.jsonValue.equals(value?.trim(), ignoreCase = true) }
                ?: GHOST_BLEND
        }
    }
}

data class RankingMemeOverlay(
    val id: String = UUID.randomUUID().toString(),
    val img: String = "",
    val prompt: String = "",
    val style: MemeOverlayStyle = MemeOverlayStyle.GHOST_BLEND,
    val offsetSec: Float = 0.0f,
    val durationSec: Float = 1.0f,
    val opacity: Float = 0.55f,
    val resolvedUri: String? = null
)

enum class PostClipMemeZoomStyle(val jsonValue: String, val label: String) {
    PUNCH_IN("punch_in", "Punch In"),
    SHAKE_POP("shake_pop", "Shake Pop");

    companion object {
        fun fromJson(value: String?): PostClipMemeZoomStyle {
            return entries.firstOrNull { it.jsonValue.equals(value?.trim(), ignoreCase = true) }
                ?: PUNCH_IN
        }
    }
}

data class RankingPostClipMeme(
    val img: String = "",
    val prompt: String = "",
    val durationSec: Float = 1.0f,
    val sfx: String = "",
    val sfxVolume: Float = 0.85f,
    val zoomStyle: PostClipMemeZoomStyle = PostClipMemeZoomStyle.PUNCH_IN,
    val resolvedUri: String? = null
)

enum class RankingFocusCalloutType(val jsonValue: String, val label: String) {
    CIRCLE("circle", "Circle Ring"),
    ARROW("arrow", "Pointer Arrow"),
    QUESTION("question", "Question Mark ?");

    companion object {
        fun fromJson(value: String?): RankingFocusCalloutType {
            return entries.firstOrNull { it.jsonValue.equals(value?.trim(), ignoreCase = true) }
                ?: CIRCLE
        }
    }
}

data class RankingFocusCallout(
    val type: RankingFocusCalloutType = RankingFocusCalloutType.CIRCLE,
    val x: Float = 0.5f,
    val y: Float = 0.5f,
    val startSec: Float = 0.0f,
    val endSec: Float = 1.5f,
    val colorHex: String = "#EF4444",
    val radius: Float = 0.14f,
    val rx: Float = 0.0f,
    val ry: Float = 0.0f,
    val angle: Float = 45.0f,
    val strokeWidth: Float = 10.0f
)

enum class RhymeVideoFilter(val jsonValue: String, val label: String) {
    CLEAN("clean", "Clean"),
    CYPHER_DARK("cypher_dark", "Cypher Dark"),
    NOIR("noir", "Noir");

    companion object {
        fun fromJson(value: String?): RhymeVideoFilter {
            return entries.firstOrNull { it.jsonValue.equals(value?.trim(), ignoreCase = true) }
                ?: CLEAN
        }
    }
}

data class TimeRangeSec(
    val startSec: Double,
    val endSec: Double
) {
    val startMs: Long get() = (startSec * 1000.0).toLong().coerceAtLeast(0L)
    val endMs: Long get() = (endSec * 1000.0).toLong().coerceAtLeast(startMs + 80L)
}

data class BeatBreak(
    val id: String = UUID.randomUUID().toString(),
    val startSec: Double = 0.0,
    val endSec: Double = 0.0,
    val resumeAtSec: Double = 0.0,
    val sfx: String = "",
    val fx: String = "fade"
) {
    val startMs: Long get() = (startSec * 1000.0).toLong().coerceAtLeast(0L)
    val endMs: Long get() = (endSec * 1000.0).toLong().coerceAtLeast(startMs)
    val resumeAtMs: Long get() = (resumeAtSec * 1000.0).toLong().coerceAtLeast(0L)
    val isTapeStop: Boolean get() = fx.equals("tape_stop", ignoreCase = true)
}

enum class BeatSynthPreset(
    val jsonValue: String,
    val label: String,
    val defaultBpm: Float,
    val defaultSwing: Float,
    val defaultGrit: Float,
    val defaultBassGlideMs: Float,
    val defaultKick: String,
    val defaultSnare: String,
    val defaultHat: String,
    val defaultOpenHat: String,
    val defaultBassNotes: List<String>,
    val defaultChords: List<String>
) {
    GRISELDA_BOOMBAP(
        jsonValue = "griselda_boombap",
        label = "Griselda 86",
        defaultBpm = 86f,
        defaultSwing = 0.56f,
        defaultGrit = 0.22f,
        defaultBassGlideMs = 0f,
        defaultKick = "x..o....x.x..o..",
        defaultSnare = "....x.......x...",
        defaultHat = "x.o.x.o.x.o.x.o.",
        defaultOpenHat = "............o...",
        defaultBassNotes = listOf("C2", "", "Ab1", "", "F1", "", "G1", ""),
        defaultChords = listOf("Cm7", "Abmaj7", "Fm7", "G7")
    ),
    CLASSIC_BOOMBAP(
        jsonValue = "classic_boombap",
        label = "Boom Bap 90",
        defaultBpm = 90f,
        defaultSwing = 0.56f,
        defaultGrit = 0.15f,
        defaultBassGlideMs = 0f,
        defaultKick = "x..o....x.x.....",
        defaultSnare = "....x.......x..o",
        defaultHat = "x.o.x.o.x.o.x.o.",
        defaultOpenHat = "......o.......o.",
        defaultBassNotes = listOf("D2", "", "F2", "G2", "A1", "", "C2", ""),
        defaultChords = listOf("Dm7", "Gm7", "Am7", "Dm7")
    ),
    HARD_TRAP(
        jsonValue = "hard_trap",
        label = "Trap 136",
        defaultBpm = 136f,
        defaultSwing = 0.50f,
        defaultGrit = 0.05f,
        defaultBassGlideMs = 90f,
        defaultKick = "x.....x...x.....",
        defaultSnare = "........x.......",
        defaultHat = "xoxoxoxoxxoxoxox",
        defaultOpenHat = "......x.......x.",
        defaultBassNotes = listOf("E1", "", "E1->G1", "", "C2", "", "B1->E1", ""),
        defaultChords = listOf("Em", "Cmaj7", "Am", "B7")
    ),
    CHOPPER_DARK(
        jsonValue = "chopper_dark",
        label = "Chopper 140",
        defaultBpm = 140f,
        defaultSwing = 0.50f,
        defaultGrit = 0.08f,
        defaultBassGlideMs = 90f,
        defaultKick = "x..x..x...x..x..",
        defaultSnare = "........x.......",
        defaultHat = "xxxoxxxoxxxoxxxx",
        defaultOpenHat = "....o.......o...",
        defaultBassNotes = listOf("C#2", "", "A1->B1", "", "F#1", "", "G#1", ""),
        defaultChords = listOf("C#m", "A", "F#m7", "G#7")
    );

    companion object {
        fun fromJson(value: String?): BeatSynthPreset? {
            val norm = value?.trim()?.lowercase() ?: return null
            if (norm.isEmpty() || norm == "off" || norm == "none") return null
            return entries.firstOrNull { it.jsonValue == norm }
        }
    }
}

data class BarFill(
    val bar: Int,
    val kick: String = "",
    val snare: String = "",
    val hat: String = "",
    val openHat: String = ""
)

data class BeatSynthConfig(
    val preset: String = "",
    val bpm: Float = 90f,
    val swing: Float = 0.56f,
    val bars: Int = 4,
    val vinylCrackle: Float = 0.12f,
    val lofiGrit: Float = 0.15f,
    val sidechainDuck: Float = 0.55f,
    val snareReverb: Float = 0.22f,
    val bassGlideMs: Float = 0f,
    val kick: String = "",
    val snare: String = "",
    val hat: String = "",
    val openHat: String = "",
    val barFills: List<BarFill> = emptyList(),
    val bassNotes: List<String> = emptyList(),
    val chords: List<String> = emptyList(),
    val kickSample: String = "",
    val snareSample: String = "",
    val hatSample: String = "",
    val openHatSample: String = ""
) {
    val presetEnum: BeatSynthPreset? get() = BeatSynthPreset.fromJson(preset)

    val effectiveBpm: Float
        get() = (if (bpm > 0f) bpm else presetEnum?.defaultBpm ?: 90f).coerceIn(65f, 170f)

    val resolvedKick: String
        get() = kick.ifBlank { presetEnum?.defaultKick ?: BeatSynthPreset.CLASSIC_BOOMBAP.defaultKick }

    val resolvedSnare: String
        get() = snare.ifBlank { presetEnum?.defaultSnare ?: BeatSynthPreset.CLASSIC_BOOMBAP.defaultSnare }

    val resolvedHat: String
        get() = hat.ifBlank { presetEnum?.defaultHat ?: BeatSynthPreset.CLASSIC_BOOMBAP.defaultHat }

    val resolvedOpenHat: String
        get() = openHat.ifBlank { presetEnum?.defaultOpenHat ?: "" }

    val resolvedBassNotes: List<String>
        get() = bassNotes.ifEmpty { presetEnum?.defaultBassNotes ?: emptyList() }

    val resolvedChords: List<String>
        get() = chords.ifEmpty { presetEnum?.defaultChords ?: emptyList() }

    val sampleFilenames: List<String>
        get() = listOf(kickSample, snareSample, hatSample, openHatSample)
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    companion object {
        fun fromPreset(preset: BeatSynthPreset): BeatSynthConfig {
            return BeatSynthConfig(
                preset = preset.jsonValue,
                bpm = preset.defaultBpm,
                swing = preset.defaultSwing,
                bars = 4,
                vinylCrackle = 0.12f,
                lofiGrit = preset.defaultGrit,
                sidechainDuck = 0.55f,
                snareReverb = 0.22f,
                bassGlideMs = preset.defaultBassGlideMs,
                kick = preset.defaultKick,
                snare = preset.defaultSnare,
                hat = preset.defaultHat,
                openHat = preset.defaultOpenHat,
                bassNotes = preset.defaultBassNotes,
                chords = preset.defaultChords
            )
        }
    }
}

data class BrandPreset(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val watermark: String,
    val fontScale: Float = 1.0f,
    val cardTheme: CardTheme = CardTheme.LIGHT,
    val bitrate: ExportBitrate = ExportBitrate.MBPS_12,
    val hostMascotEnabled: Boolean = false,
    val hostArchetype: HostArchetype = HostArchetype.REAPER_ILLUMINATI,
    val hostTheme: HostTheme? = null,
    val hostStage: HostStage? = null,
    val heavyEditPolish: Boolean = false,
    val hostRoamingEnabled: Boolean = false,
    val autoTeaserEnabled: Boolean = false,
    val freezeSpotlightEnabled: Boolean = false,
    val cardTakeoverEnabled: Boolean = false,
    val viewportTexture: ViewportTexture = ViewportTexture.NONE,
    val autoProceduralBgm: Boolean = false,
    val stripExportMetadata: Boolean = true,
    val clipAudioPitch: Float = 1.0f,
    val clipPitchAutoVary: Boolean = false,
    val clipPlaybackSpeed: Float = 1.0f,
    val clipAntiMusicEq: Boolean = false,
    val visualShieldEnabled: Boolean = false,
    val flashStyle: RankingFlashStyle = RankingFlashStyle.BLACK,
    val showEmptyRankSlots: Boolean = false,
    val cleanMinimalFrame: Boolean = false,
    val bgmVibe: RankingBgmVibe = RankingBgmVibe.DEFAULT,
    val brandWatermark: String = "",
    val autoVaultBgm: Boolean = false,
    val kineticBottomCaptions: Boolean? = null
)

data class RhymeToken(
    val text: String,
    val groupIndex: Int? = null,
    val triggerMs: Long = -1L,
    val hasExplicitTimestamp: Boolean = false,
    val isWhitespace: Boolean = false,
    val wordGroupId: Int = 0
)

data class RhymeLine(
    val id: String = UUID.randomUUID().toString(),
    val startSec: Double,
    val endSec: Double,
    val rawText: String,
    val tokens: List<RhymeToken>,
    val isHaymaker: Boolean = false
) {
    val startMs: Long get() = (startSec * 1000.0).toLong().coerceAtLeast(0L)
    val endMs: Long get() = (endSec * 1000.0).toLong().coerceAtLeast(startMs)
}

data class RhymePage(
    val id: String = UUID.randomUUID().toString(),
    val startSec: Double,
    val endSec: Double,
    val lines: List<RhymeLine>
) {
    val startMs: Long get() = (startSec * 1000.0).toLong().coerceAtLeast(0L)
    val endMs: Long get() = (endSec * 1000.0).toLong().coerceAtLeast(startMs)
}

data class RecapScene(
    val id: String = UUID.randomUUID().toString(),
    val sceneId: Int = 1,
    val clipStartMs: Long = 0L,
    val clipEndMs: Long = 4500L,
    val zoom: Float = 1.08f,
    val mirror: Boolean = false,
    val narration: String = "",
    val ttsAudioPath: String? = null,
    val ttsDurationMs: Long = 0L,
    val fittedClipEndMs: Long = 4500L,
    val playbackSpeed: Float = 1.0f,
    val sfxCue: String? = null,
    val sfxUri: String? = null,
    val sfxOffsetSec: Float = 0.0f
) {
    val activeDurationMs: Long
        get() = if (ttsDurationMs > 0L) ttsDurationMs else (clipEndMs - clipStartMs).coerceAtLeast(500L)

    val exceedsMonetizationThreshold: Boolean
        get() = activeDurationMs > 6_000L
}

data class RankingSfxEvent(
    val sfxCue: String,
    val offsetSec: Float = 0.0f,
    val volume: Float? = null // null inherits root sfx_volume
)

data class RankingItem(
    val id: String = UUID.randomUUID().toString(),
    val rank: Int = 1,
    val label: String = "Rank Item",
    val colorHex: String = "#FDE047",
    val sourceIndex: Int = 0,
    val mediaFilename: String? = null,
    val videoUri: String? = null,
    val videoLabel: String? = null,
    val clipStartMs: Long = 0L,
    val clipEndMs: Long = 4500L,
    val clipVolume: Float = 1.0f,
    val zoom: Float = 1.08f,
    val offsetY: Float = 0.0f,
    val sfxCue: String? = null,
    val sfxUri: String? = null,
    val sfxOffsetSec: Float = 0.0f,
    val sfxEvents: List<RankingSfxEvent> = emptyList(),
    val impactFx: RankingImpactFx = RankingImpactFx.NONE,
    val bleepRanges: List<TimeRangeSec> = emptyList(),
    val commentary: String = "",
    val commentaryTtsPath: String? = null,
    val commentaryDurationMs: Long = 0L,
    val commentaryEnvelope: List<Float> = emptyList(),
    val mascotAction: HostAction? = null,
    val mascotActionPunchline: HostAction? = null,
    val mascotAccessory: HostAccessory? = null,
    val highlightBeatSec: Float = -1f,
    val flipH: Boolean = false,
    val whiteIntroCard: Boolean = false,
    val whiteCardSyncTts: Boolean = true,
    val whiteCardDurationMs: Int = 1200,
    val whiteCardWords: String = "",
    val clipCaption: String = "",
    val clipCaption2: String = "",
    val clipCaption2OffsetSec: Float = -1f,
    val climaxBwDrop: Boolean = false,
    val climaxBwDurationSec: Float = 0.65f,
    val climaxEmoji: String = "💀",
    val memeOverlays: List<RankingMemeOverlay> = emptyList(),
    val postClipMeme: RankingPostClipMeme? = null,
    val focusCallout: RankingFocusCallout? = null
) {
    val clipDurationMs: Long
        get() = (clipEndMs - clipStartMs).coerceAtLeast(500L)

    fun effectiveRawDurationMs(playbackSpeed: Float): Long {
        val speed = playbackSpeed.coerceIn(1.0f, 1.08f)
        return if (speed <= 1.001f) {
            clipDurationMs
        } else {
            kotlin.math.round(clipDurationMs / speed.toDouble()).toLong().coerceAtLeast(300L)
        }
    }

    fun resolvedSfxEvents(defaultVolume: Float): List<RankingSfxEvent> {
        val multi = sfxEvents.filter { it.sfxCue.isNotBlank() }
        if (multi.isNotEmpty()) return multi
        val legacy = sfxCue?.trim()?.takeIf { it.isNotEmpty() } ?: return emptyList()
        return listOf(
            RankingSfxEvent(
                sfxCue = legacy,
                offsetSec = sfxOffsetSec,
                volume = defaultVolume
            )
        )
    }
}

data class RhymePopup(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "",
    val subtitle: String = "",
    val imageFilename: String? = null,
    val imageUri: String? = null,
    val startSec: Double = 0.0,
    val endSec: Double = 3.0
) {
    val startMs: Long get() = (startSec * 1000.0).toLong().coerceAtLeast(0L)
    val endMs: Long get() = (endSec * 1000.0).toLong().coerceAtLeast(startMs + 200L)
}

data class RhymeProject(
    val id: String = UUID.randomUUID().toString(),
    val mode: ProjectMode = ProjectMode.RHYME_CHECK,
    val emcee: String = "LOONIE",
    val title: String = "Round 1 · Multisyllabic Scheme",
    val badge: String = "RHYME CHECK",
    val watermark: String = "",
    val cardTheme: CardTheme = CardTheme.LIGHT,
    val clipStartMs: Long = 0L,
    val clipEndMs: Long = 26_000L,
    val splitRatio: Float = 0.54f,
    val videoZoom: Float = 1.0f,
    val videoOffsetX: Float = 0.0f,
    val videoOffsetY: Float = 0.0f,
    val fontScale: Float = 1.0f,
    val sourceVideoUri: String? = null,
    val sourceVideoLabel: String? = null,
    val sourceVideoDurationMs: Long = 0L,
    val mediaFilename: String? = null,
    val bgmFilename: String? = null,
    val sfxFilename: String? = null,
    val missingMediaWarnings: List<String> = emptyList(),
    val replacementAudioUri: String? = null,
    val replacementAudioLabel: String? = null,
    val useReplacementAudio: Boolean = false,
    val audioStartMs: Long = 0L,
    val showActiveUnderline: Boolean = true,
    val optionalIntroNarration: String = "",
    val optionalIntroTtsPath: String? = null,
    val optionalIntroDurationMs: Long = 0L,
    val hookBanner: String = "",
    val outroCta: String = "",
    val popupSfxEnabled: Boolean = true,
    val beatFilename: String = "",
    val beatUri: String? = null,
    val beatLabel: String? = null,
    val beatDurationMs: Long = 0L,
    val beatBpm: Float = 0f,
    val beatSpeed: Float = 1.0f,
    val beatOffsetMs: Long = 0L,
    val beatVolume: Float = 0.32f,
    val beatDucking: Boolean = true,
    val beatBreaks: List<BeatBreak> = emptyList(),
    val beatSynth: BeatSynthConfig? = null,
    val videoFilter: RhymeVideoFilter = RhymeVideoFilter.CLEAN,
    val haymakerShake: Boolean = true,
    val haymakerSfx: String = "",
    val audioEnvelope: List<Float> = emptyList(),
    val pages: List<RhymePage> = emptyList(),
    val popups: List<RhymePopup> = emptyList(),

    // Mode 2: Movie Recap
    val recapAspectRatio: AspectRatioMode = AspectRatioMode.VERTICAL_9_16,
    val recapFraming: RecapFraming = RecapFraming.LETTERBOX_DARK,
    val recapColorPreset: RecapColorPreset = RecapColorPreset.CLEAN,
    val recapCaptionsEnabled: Boolean = true,
    val recapFitMode: RecapFitMode = RecapFitMode.TRIM,
    val bgmUri: String? = null,
    val bgmLabel: String? = null,
    val bgmVolume: Float = 0.14f,
    val sfxVolume: Float = 0.75f,
    val scenes: List<RecapScene> = emptyList(),

    // Mode 3: Ranking
    val rankingStyle: RankingStyle = RankingStyle.SIDE_LIST,
    val rankingTotalSlots: Int = 6,
    val rankingTitleLine1: String = "Ranking the Funniest",
    val rankingTitleLine2: String = "[#FACC15]Football[/] [#EF4444]Moments[/] 💀",
    val rankingFlashMs: Int = 180,
    val rankingFlashSfx: String = "",
    val rankingFlashSfxVolume: Float = 0.80f,
    val rankingSfxCutOnTransition: Boolean = true,
    val rankingCenterPopIntro: Boolean = true,
    val rankingOrder: RankingOrder = RankingOrder.CUSTOM_ORDER,
    val rankingCommentaryStyle: CommentaryStyle = CommentaryStyle.DUCK_OVER_CLIP,
    val showCommentaryCaptions: Boolean = true,
    val hostMascotEnabled: Boolean = false,
    val hostArchetype: HostArchetype = HostArchetype.REAPER_ILLUMINATI,
    val hostTheme: HostTheme? = null,
    val hostStage: HostStage? = null,
    val heavyEditPolish: Boolean = false,
    val hostRoamingEnabled: Boolean = false,
    val autoTeaserEnabled: Boolean = false,
    val freezeSpotlightEnabled: Boolean = false,
    val cardTakeoverEnabled: Boolean = false,
    val viewportTexture: ViewportTexture = ViewportTexture.NONE,
    val autoProceduralBgm: Boolean = false,
    val stripExportMetadata: Boolean = true,
    val clipAudioPitch: Float = 1.0f,
    val clipPitchAutoVary: Boolean = false,
    val clipPlaybackSpeed: Float = 1.0f,
    val clipAntiMusicEq: Boolean = false,
    val visualShieldEnabled: Boolean = false,
    val flashStyle: RankingFlashStyle = RankingFlashStyle.BLACK,
    val showEmptyRankSlots: Boolean = false,
    val cleanMinimalFrame: Boolean = false,
    val kineticBottomCaptions: Boolean? = null,
    val bgmVibe: RankingBgmVibe = RankingBgmVibe.DEFAULT,
    val brandWatermark: String = "",
    val autoVaultBgm: Boolean = false,
    val rankingAccentColor: Int = 0xFFFDE047.toInt(),
    val rankingItems: List<RankingItem> = emptyList(),

    // Mode 4: Reaction
    val reactionLayout: ReactionLayout = ReactionLayout.SPLIT_SCREEN,
    val reactionSplitRatio: Float = 0.50f,
    val swapPositions: Boolean = false,
    val pipCorner: PipCorner = PipCorner.BOTTOM_RIGHT,
    val pipScale: Float = 0.34f,
    val sourceClipStartMs: Long = 0L,
    val sourceClipEndMs: Long = 20_000L,
    val reactorVideoUri: String? = null,
    val reactorVideoLabel: String? = null,
    val reactorVideoDurationMs: Long = 0L,
    val reactorStartMs: Long = 0L,
    val sourceVolume: Float = 0.35f,
    val reactorVolume: Float = 1.0f,
    val sourceZoom: Float = 1.05f,
    val sourceOffsetY: Float = 0.0f,
    val reactorZoom: Float = 1.10f,
    val reactorOffsetY: Float = 0.0f
) {
    val clipDurationMs: Long
        get() = when (mode) {
            ProjectMode.RHYME_CHECK -> (clipEndMs - clipStartMs).coerceAtLeast(500L) +
                (if (optionalIntroTtsPath != null && optionalIntroDurationMs > 0L) optionalIntroDurationMs else 0L)
            ProjectMode.MOVIE_RECAP -> scenes.sumOf { it.activeDurationMs }.coerceAtLeast(500L)
            ProjectMode.RANKING -> com.example.render.RankingTimelinePlan.totalDurationMs(this)
            ProjectMode.REACTION -> (sourceClipEndMs - sourceClipStartMs).coerceAtLeast(500L)
        }

    val hasBeatConfig: Boolean
        get() = beatFilename.isNotBlank() || !beatUri.isNullOrBlank() || beatSynth != null

    val effectiveBeatBpm: Float
        get() = if (beatBpm > 0f) beatBpm else beatSynth?.effectiveBpm ?: 0f

    val outputAspectRatio: AspectRatioMode
        get() = if (mode == ProjectMode.MOVIE_RECAP) recapAspectRatio else AspectRatioMode.VERTICAL_9_16

    val usesAutoVaultBgm: Boolean
        get() = autoVaultBgm || bgmFilename.equals("AUTO_VAULT", ignoreCase = true)

    val effectiveKineticBottomCaptions: Boolean
        get() = kineticBottomCaptions ?: cleanMinimalFrame
}

enum class BatchExportStatus {
    PENDING,
    EXPORTING,
    COMPLETED,
    FAILED,
    CANCELLED
}

data class BatchQueueItem(
    val id: String = UUID.randomUUID().toString(),
    val project: RhymeProject,
    val status: BatchExportStatus = BatchExportStatus.PENDING,
    val progress: Int = 0,
    val outputUri: String? = null,
    val outputDisplayName: String? = null,
    val errorMessage: String? = null
)

data class ExportedVideoItem(
    val uri: String,
    val displayName: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val dateAddedSec: Long,
    val width: Int,
    val height: Int
)
