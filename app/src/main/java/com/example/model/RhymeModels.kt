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

enum class MemeArtStyle(
    val jsonValue: String,
    val label: String,
    val promptFragment: String
) {
    AUTO(
        jsonValue = "auto",
        label = "Auto Rotate",
        promptFragment = ""
    ),
    ANIME_SHOCK(
        jsonValue = "anime_shock",
        label = "Anime Shock",
        promptFragment = "dramatic anime keyframe reaction, intense speed lines, exaggerated wide shocked eyes, bold cel-shaded shadows, expressive comic emotion"
    ),
    CLAYMATION(
        jsonValue = "claymation",
        label = "Claymation",
        promptFragment = "handcrafted stop-motion claymation diorama character, tactile sculpted clay texture, studio rim lighting, goofy astonished expression"
    ),
    OIL_PAINTING(
        jsonValue = "oil_painting",
        label = "Classical Oil",
        promptFragment = "dramatic baroque classical oil painting portrait, rich impasto brushstrokes, museum chiaroscuro lighting, deeply bewildered noble expression"
    ),
    CURSED_FISHEYE(
        jsonValue = "cursed_fisheye",
        label = "Cursed Fisheye",
        promptFragment = "hilarious ultra-wide 8mm fisheye lens close-up reaction photography, absurd exaggerated facial expression, dramatic flash lighting, sharp focus"
    ),
    COMIC_POP(
        jsonValue = "comic_pop",
        label = "Comic Pop",
        promptFragment = "bold retro pop-art comic illustration, crisp black ink outlines, vivid halftone color blocks, dramatic reaction pose"
    ),
    SURREAL_COLLAGE(
        jsonValue = "surreal_collage",
        label = "Surreal Collage",
        promptFragment = "bizarre surrealist absurdist studio photography collage, unexpected comedic props, vibrant contrasting colors, high detail"
    ),
    GOOFY_3D(
        jsonValue = "3d_goofy",
        label = "Goofy 3D",
        promptFragment = "expressive 3D animated vinyl toy character render, oversized cartoon eyes, studio subsurface scattering lighting, exaggerated comedy reaction"
    ),
    PIXEL_RETRO(
        jsonValue = "pixel_retro",
        label = "16-Bit Pixel",
        promptFragment = "crisp detailed 16-bit retro arcade portrait illustration, expressive pixel shading, dramatic boss-fight reaction frame"
    );

    companion object {
        val NAMED_STYLES: List<MemeArtStyle> by lazy { entries.filter { it != AUTO } }

        fun fromJson(value: String?): MemeArtStyle {
            val norm = value?.trim()?.lowercase() ?: return AUTO
            return entries.firstOrNull { it.jsonValue == norm } ?: AUTO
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
    val artStyle: MemeArtStyle = MemeArtStyle.AUTO,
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
    val artStyle: MemeArtStyle = MemeArtStyle.AUTO,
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

enum class RhymeBucket(val jsonValue: String, val label: String) {
    EXACT("exact", "Exact"),
    SLANT("slant", "Slant"),
    HOLORIME("holorime", "Phrase"),
    CALLBACK("callback", "Callback")
}

enum class RhymeMode(val jsonValue: String, val label: String) {
    STRICT("strict", "STRICT"),
    FULL_SCHEME("full_scheme", "FULL SCHEME");

    companion object {
        fun fromJson(value: String?): RhymeMode? {
            val norm = value?.trim()?.lowercase()?.replace(' ', '_') ?: return null
            if (norm.isEmpty()) return null
            return entries.firstOrNull { it.jsonValue == norm }
        }
    }
}

enum class BeatPunch(val jsonValue: String, val label: String) {
    NORMAL("normal", "Normal"),
    HEAVY("heavy", "Heavy"),
    BOOM("boom", "Boom");

    companion object {
        fun fromJson(value: String?): BeatPunch {
            return entries.firstOrNull { it.jsonValue.equals(value?.trim(), ignoreCase = true) }
                ?: NORMAL
        }
    }
}

enum class InstrumentVoice(val jsonValue: String, val label: String) {
    RHODES("rhodes", "Warm Rhodes"),
    ELECTRIC_PIANO("electric_piano", "Electric Piano"),
    LOFI_BELL("lofi_bell", "Lo-Fi Bell"),
    DARK_PAD("dark_pad", "Dark Pad"),
    BRASS_STAB("brass_stab", "Brass Stab"),
    CHOIR_PAD("choir_pad", "Choir Pad"),
    PLUCK_GUITAR("pluck_guitar", "Pluck Guitar"),
    STRING_ENSEMBLE("string_ensemble", "Strings"),
    SYNTH_LEAD("synth_lead", "Synth Lead"),
    ORGAN_CHORD("organ_chord", "Organ Chord"),
    GLOCKENSPIEL("glockenspiel", "Glockenspiel"),
    DETUNED_SAW("detuned_saw", "Rage Saw");

    companion object {
        fun fromJson(value: String?): InstrumentVoice? {
            val norm = value?.trim()?.lowercase()?.replace(' ', '_') ?: return null
            if (norm.isEmpty()) return null
            return entries.firstOrNull { it.jsonValue == norm }
        }
    }
}

data class AudioSpectrumFrame(
    val lowBand: Float = 0f,
    val midVoice: Float = 0f,
    val bins: List<Float> = emptyList()
)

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
    val defaultChords: List<String>,
    val defaultInstrumentVoice: InstrumentVoice = InstrumentVoice.RHODES,
    val defaultCowbell: String = "",
    val defaultPunch: BeatPunch = BeatPunch.NORMAL
) {
    MANILA_UNDERGROUND_92(
        jsonValue = "manila_underground_92",
        label = "Manila 92",
        defaultBpm = 92f,
        defaultSwing = 0.57f,
        defaultGrit = 0.16f,
        defaultBassGlideMs = 15f,
        defaultKick = "x..o..x.x..o....",
        defaultSnare = "....x.......x..o",
        defaultHat = "x.o.x.o.x.o.x.o.",
        defaultOpenHat = "..............o.",
        defaultBassNotes = listOf("F2", "", "Eb2", "C2", "Bb1", "", "C2", ""),
        defaultChords = listOf("Fm7", "Ebmaj7", "Dbmaj7", "C7"),
        defaultInstrumentVoice = InstrumentVoice.RHODES,
        defaultPunch = BeatPunch.HEAVY
    ),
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
        defaultChords = listOf("Cm7", "Abmaj7", "Fm7", "G7"),
        defaultInstrumentVoice = InstrumentVoice.DARK_PAD,
        defaultPunch = BeatPunch.HEAVY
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
        defaultChords = listOf("Dm7", "Gm7", "Am7", "Dm7"),
        defaultInstrumentVoice = InstrumentVoice.ELECTRIC_PIANO,
        defaultPunch = BeatPunch.NORMAL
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
        defaultChords = listOf("Em", "Cmaj7", "Am", "B7"),
        defaultInstrumentVoice = InstrumentVoice.BRASS_STAB,
        defaultPunch = BeatPunch.BOOM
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
        defaultChords = listOf("C#m", "A", "F#m7", "G#7"),
        defaultInstrumentVoice = InstrumentVoice.SYNTH_LEAD,
        defaultPunch = BeatPunch.HEAVY
    ),
    OLD_SCHOOL_CYPHA_94(
        jsonValue = "old_school_cypha_94",
        label = "Cypha 94",
        defaultBpm = 94f,
        defaultSwing = 0.58f,
        defaultGrit = 0.14f,
        defaultBassGlideMs = 0f,
        defaultKick = "x..x....x.o.....",
        defaultSnare = "....x.......x...",
        defaultHat = "xoxoxoxoxoxoxoxo",
        defaultOpenHat = "......o.......o.",
        defaultBassNotes = listOf("A1", "", "C2", "", "E2", "", "G1", ""),
        defaultChords = listOf("Am7", "Dm7", "Fmaj7", "E7"),
        defaultInstrumentVoice = InstrumentVoice.ORGAN_CHORD,
        defaultPunch = BeatPunch.HEAVY
    ),
    DRILL_MANILA_142(
        jsonValue = "drill_manila_142",
        label = "Drill 142",
        defaultBpm = 142f,
        defaultSwing = 0.52f,
        defaultGrit = 0.10f,
        defaultBassGlideMs = 115f,
        defaultKick = "x..x......x..o..",
        defaultSnare = "......x......x..",
        defaultHat = "x.ox.ox.ox.oxx.o",
        defaultOpenHat = "....o.......o...",
        defaultBassNotes = listOf("F1", "", "F1->Ab1", "", "C2->G1", "", "Db2->C2", ""),
        defaultChords = listOf("Fm", "Dbmaj7", "Bbm7", "C7"),
        defaultInstrumentVoice = InstrumentVoice.CHOIR_PAD,
        defaultPunch = BeatPunch.BOOM
    ),
    WESTCOAST_GFUNK_96(
        jsonValue = "westcoast_gfunk_96",
        label = "G-Funk 96",
        defaultBpm = 96f,
        defaultSwing = 0.55f,
        defaultGrit = 0.06f,
        defaultBassGlideMs = 45f,
        defaultKick = "x.......x.x.....",
        defaultSnare = "....x.......x...",
        defaultHat = "x.o.x.o.x.o.x.o.",
        defaultOpenHat = "......o.......o.",
        defaultBassNotes = listOf("G1", "", "Bb1", "C2", "D2", "", "F2->G1", ""),
        defaultChords = listOf("Gm7", "Cm7", "Ebmaj7", "D7"),
        defaultInstrumentVoice = InstrumentVoice.SYNTH_LEAD,
        defaultPunch = BeatPunch.NORMAL
    ),
    LOFI_DUSTY_84(
        jsonValue = "lofi_dusty_84",
        label = "Lo-Fi 84",
        defaultBpm = 84f,
        defaultSwing = 0.59f,
        defaultGrit = 0.28f,
        defaultBassGlideMs = 0f,
        defaultKick = "x.....o.x..o....",
        defaultSnare = "....x.......x...",
        defaultHat = "x.o.o.x.x.o.o.x.",
        defaultOpenHat = "..............o.",
        defaultBassNotes = listOf("E2", "", "B1", "", "C#2", "", "A1", ""),
        defaultChords = listOf("Emaj7", "C#m7", "Amaj7", "B7"),
        defaultInstrumentVoice = InstrumentVoice.LOFI_BELL,
        defaultPunch = BeatPunch.NORMAL
    ),
    MEMPHIS_PHONK_130(
        jsonValue = "memphis_phonk_130",
        label = "Phonk 130",
        defaultBpm = 130f,
        defaultSwing = 0.51f,
        defaultGrit = 0.24f,
        defaultBassGlideMs = 60f,
        defaultKick = "x..x..x...x..x..",
        defaultSnare = "........x.......",
        defaultHat = "xxxxoxxxoxxxoxxo",
        defaultOpenHat = "......o.......o.",
        defaultBassNotes = listOf("D1", "", "F1", "", "Bb1", "", "A1->D1", ""),
        defaultChords = listOf("Dm", "Bbmaj7", "Gm7", "A7"),
        defaultInstrumentVoice = InstrumentVoice.GLOCKENSPIEL,
        defaultCowbell = "x.o.x.o.x.x.o.o.",
        defaultPunch = BeatPunch.BOOM
    ),
    SOUL_CHOP_88(
        jsonValue = "soul_chop_88",
        label = "Soul 88",
        defaultBpm = 88f,
        defaultSwing = 0.57f,
        defaultGrit = 0.14f,
        defaultBassGlideMs = 0f,
        defaultKick = "x.o.....x.x..o..",
        defaultSnare = "....x.......x...",
        defaultHat = "x.o.x.o.x.o.x.o.",
        defaultOpenHat = "......o.......o.",
        defaultBassNotes = listOf("Ab1", "", "Bb1", "", "C2", "", "Eb2", ""),
        defaultChords = listOf("Abmaj7", "Fm7", "Bbm7", "Eb7"),
        defaultInstrumentVoice = InstrumentVoice.STRING_ENSEMBLE,
        defaultPunch = BeatPunch.HEAVY
    ),
    DOUBLETIME_RAGE_152(
        jsonValue = "doubletime_rage_152",
        label = "Rage 152",
        defaultBpm = 152f,
        defaultSwing = 0.50f,
        defaultGrit = 0.12f,
        defaultBassGlideMs = 80f,
        defaultKick = "x..x..x...x.x...",
        defaultSnare = "........x.......",
        defaultHat = "xxxxxxxxxxxxxxxx",
        defaultOpenHat = "....o.......o...",
        defaultBassNotes = listOf("C1", "", "C1->Eb1", "", "G1", "", "F1->C1", ""),
        defaultChords = listOf("Cm", "Abmaj7", "Eb", "G7"),
        defaultInstrumentVoice = InstrumentVoice.DETUNED_SAW,
        defaultPunch = BeatPunch.BOOM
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
    val openHatSample: String = "",
    val beatPunch: BeatPunch = BeatPunch.NORMAL,
    val instrumentVoice: InstrumentVoice? = null,
    val cowbell: String = "",
    val reentryFx: Boolean = true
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

    val resolvedInstrumentVoice: InstrumentVoice
        get() = instrumentVoice ?: presetEnum?.defaultInstrumentVoice ?: InstrumentVoice.RHODES

    val resolvedCowbell: String
        get() = cowbell.ifBlank { presetEnum?.defaultCowbell ?: "" }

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
                chords = preset.defaultChords,
                beatPunch = preset.defaultPunch,
                instrumentVoice = preset.defaultInstrumentVoice,
                cowbell = preset.defaultCowbell,
                reentryFx = true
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
    val kineticBottomCaptions: Boolean? = null,
    val ttsSpeed: Float = 1.12f,
    val allowProceduralBgmFallback: Boolean = true,
    val videoColorBoost: Boolean = false,
    val countLabel: String = "RHYMED SYLS",
    val rhymeMode: RhymeMode? = null,
    val beatSynthPreset: String = "",
    val beatVolume: Float = 0.48f,
    val voiceRescue: Boolean = true,
    val brandHandle: String = RhymeProject.DEFAULT_RHYME_BRAND_HANDLE
)

data class RhymeCountSummary(
    val exactHits: Int = 0,
    val slantHits: Int = 0,
    val holorimeHits: Int = 0,
    val callbackHits: Int = 0,
    val multiGroups: Int = 0
) {
    val totalHits: Int get() = exactHits + slantHits + holorimeHits + callbackHits
    val hasExact: Boolean get() = exactHits > 0
    val hasSlant: Boolean get() = slantHits > 0
    val hasHolorime: Boolean get() = holorimeHits > 0
    val hasCallback: Boolean get() = callbackHits > 0

    fun formatPlaceholders(template: String): String {
        if (template.isEmpty()) return template
        return template
            .replace("{SYLLABLE_COUNT}", exactHits.toString())
            .replace("{SLANT_COUNT}", slantHits.toString())
            .replace("{CALLBACK_COUNT}", callbackHits.toString())
            .replace("{HOLORIME_COUNT}", holorimeHits.toString())
            .replace("{TOTAL_HITS}", totalHits.toString())
            .replace("{MULTI_COUNT}", multiGroups.toString())
    }
}

data class RhymeToken(
    val text: String,
    val groupIndex: Int? = null,
    val triggerMs: Long = -1L,
    val hasExplicitTimestamp: Boolean = false,
    val isWhitespace: Boolean = false,
    val wordGroupId: Int = 0,
    val bucket: RhymeBucket = RhymeBucket.EXACT,
    val tagInstanceId: Int = 0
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
    val focusCallout: RankingFocusCallout? = null,
    val captionY: Float = 0.215f,
    val cropX: Float = 0.5f,
    val cropZoom: Float = 1.0f,
    val videoColorBoost: Boolean? = null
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

    companion object {
        const val DEFAULT_CAPTION_Y = 0.215f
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
    val brandHandle: String = "",
    val persistentBrandHandle: String = DEFAULT_RHYME_BRAND_HANDLE,
    val lockBrandHandle: Boolean = true,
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
    val beatVolume: Float = 0.48f,
    val beatDucking: Boolean = true,
    val beatBreaks: List<BeatBreak> = emptyList(),
    val beatSynth: BeatSynthConfig? = null,
    val videoFilter: RhymeVideoFilter = RhymeVideoFilter.CLEAN,
    val haymakerShake: Boolean = true,
    val haymakerSfx: String = "",
    val audioEnvelope: List<Float> = emptyList(),
    val spectrumEnvelope: List<AudioSpectrumFrame> = emptyList(),
    val countLabel: String = "RHYMED SYLS",
    val rhymeMode: RhymeMode? = null,
    val showLegend: Boolean = true,
    val visualPrerollMs: Int = -65,
    val showSchemeRail: Boolean = true,
    val showRhymeArcs: Boolean = false,
    val voiceRescue: Boolean = true,
    val voiceGainDb: Float = 0.0f,
    val beatBoostDb: Float = 4.0f,
    val sfxLevel: Float = 0.80f,
    val loopTailFade: Boolean = true,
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
    val ttsSpeed: Float = 1.12f,
    val allowProceduralBgmFallback: Boolean = true,
    val videoColorBoost: Boolean = false,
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

    fun effectiveVideoColorBoost(item: RankingItem): Boolean =
        item.videoColorBoost ?: videoColorBoost

    fun computeRhymeCountSummary(upToMs: Long? = null): RhymeCountSummary {
        var exact = 0
        var slant = 0
        var holorime = 0
        var callback = 0
        val seenHolorimeInstances = HashSet<Long>()
        val groupSet = HashSet<Int>()
        for (pIdx in pages.indices) {
            val page = pages[pIdx]
            for (lIdx in page.lines.indices) {
                val line = page.lines[lIdx]
                for (tok in line.tokens) {
                    val g = tok.groupIndex ?: continue
                    if (tok.isWhitespace) continue
                    if (upToMs != null && (tok.triggerMs < 0L || tok.triggerMs > upToMs)) continue
                    groupSet += g
                    when (tok.bucket) {
                        RhymeBucket.EXACT -> exact++
                        RhymeBucket.SLANT -> slant++
                        RhymeBucket.CALLBACK -> callback++
                        RhymeBucket.HOLORIME -> {
                            val key = (pIdx.toLong() shl 32) or (lIdx.toLong() shl 16) or (tok.tagInstanceId.toLong() and 0xFFFFL)
                            if (tok.tagInstanceId <= 0 || seenHolorimeInstances.add(key)) {
                                holorime++
                            }
                        }
                    }
                }
            }
        }
        return RhymeCountSummary(
            exactHits = exact,
            slantHits = slant,
            holorimeHits = holorime,
            callbackHits = callback,
            multiGroups = groupSet.size
        )
    }

    fun resolveFormattedHookBanner(): String =
        computeRhymeCountSummary(upToMs = null).formatPlaceholders(hookBanner)

    fun resolveFormattedOutroCta(): String =
        computeRhymeCountSummary(upToMs = null).formatPlaceholders(outroCta)

    fun formatUploadCaptionWithLegend(): String {
        val summary = computeRhymeCountSummary(upToMs = null)
        val cleanEmcee = emcee.trim().ifBlank { "MC" }
        val cleanHandle = resolveRhymeEqualizerHandle()
        val firstLine = "$cleanEmcee · ${title.trim().ifBlank { "Rhyme Breakdown" }} (${summary.exactHits} ${countLabel.ifBlank { "RHYMED SYLS" }})"
        val secondLine = buildString {
            append("${summary.multiGroups} Rhyme Groups")
            if (summary.slantHits > 0) append(" · +${summary.slantHits} Slant")
            if (summary.holorimeHits > 0) append(" · ${summary.holorimeHits} Phrase")
            if (summary.callbackHits > 0) append(" · +${summary.callbackHits} Callback")
        }
        val legendLine = buildList {
            if (summary.hasExact) add("■ Exact")
            if (summary.hasSlant) add("▢ Slant")
            if (summary.hasHolorime) add("▬ Phrase")
            if (summary.hasCallback) add("↺ Callback")
        }.joinToString(" · ")
        val tags = "#FlipTop #TagalogRap #RhymeCheck #BarsPH $cleanHandle"
        return buildString {
            appendLine(firstLine)
            appendLine(secondLine)
            if (legendLine.isNotEmpty()) appendLine("Key: $legendLine")
            append(tags)
        }
    }

    fun resolveRhymeEqualizerHandle(): String = resolveRhymeEqualizerHandle(
        jsonBrandHandle = brandHandle,
        savedBrandHandle = persistentBrandHandle,
        lockBrandHandle = lockBrandHandle,
        watermark = watermark,
        emcee = emcee
    )

    companion object {
        const val DEFAULT_RHYME_BRAND_HANDLE = "@rhymecheckph"

        fun resolveRhymeEqualizerHandle(
            jsonBrandHandle: String,
            savedBrandHandle: String,
            lockBrandHandle: Boolean,
            watermark: String,
            emcee: String
        ): String {
            val jsonOverride = jsonBrandHandle.trim()
            if (jsonOverride.isNotEmpty()) return jsonOverride

            val saved = savedBrandHandle.trim()
            if (lockBrandHandle && saved.isNotEmpty()) {
                return saved
            }

            if (!lockBrandHandle) {
                val wm = watermark.trim()
                if (wm.isNotEmpty()) return wm
            }

            val slug = emcee.trim().lowercase().replace(Regex("[^a-z0-9_]+"), "")
            return if (slug.isNotBlank()) "@$slug · RHYME FLOW" else "@emcee · RHYME FLOW"
        }
    }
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
