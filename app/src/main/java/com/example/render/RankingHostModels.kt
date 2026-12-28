package com.example.render

enum class HostArchetype(
    val jsonValue: String,
    val label: String,
    val signaturePropLabel: String
) {
    REAPER_ILLUMINATI("reaper_illuminati", "Reaper", "Golden Scythe"),
    CYBER_MECH("cyber_mech", "Cyber Mech", "Energy Baton"),
    NOIR_DETECTIVE("noir_detective", "Noir", "Cane Spin"),
    PHARAOH_ANUBIS("pharaoh_anubis", "Anubis", "Ankh Staff"),
    STREET_ALIEN("street_alien", "Alien", "Ray Blaster"),
    DONUT_MAN("donut_man", "Donut Man", "Rolling Pin");

    companion object {
        fun fromJson(value: String?): HostArchetype {
            val norm = value?.trim()?.lowercase() ?: return REAPER_ILLUMINATI
            return entries.firstOrNull { it.jsonValue == norm || it.name.equals(norm, ignoreCase = true) }
                ?: REAPER_ILLUMINATI
        }
    }
}

enum class HostTheme(
    val jsonValue: String,
    val label: String,
    val primaryColor: Int,
    val accentColor: Int,
    val glowColor: Int,
    val trimColor: Int,
    val backdropTintColor: Int,
    val redScale: Float,
    val greenScale: Float,
    val blueScale: Float
) {
    SIGNATURE(
        jsonValue = "signature",
        label = "Signature",
        primaryColor = 0xFF141923.toInt(),
        accentColor = 0xFFFACC15.toInt(),
        glowColor = 0x99FACC15.toInt(),
        trimColor = 0xFFEAB308.toInt(),
        backdropTintColor = 0x22FACC15,
        redScale = 1.02f,
        greenScale = 1.00f,
        blueScale = 0.96f
    ),
    CYBER_NEON(
        jsonValue = "cyber_neon",
        label = "Cyber Neon",
        primaryColor = 0xFF0F172A.toInt(),
        accentColor = 0xFF22D3EE.toInt(),
        glowColor = 0x9922D3EE.toInt(),
        trimColor = 0xFFA855F7.toInt(),
        backdropTintColor = 0x2422D3EE,
        redScale = 0.94f,
        greenScale = 1.02f,
        blueScale = 1.08f
    ),
    CRIMSON_EMBER(
        jsonValue = "crimson_ember",
        label = "Crimson Ember",
        primaryColor = 0xFF1F1014.toInt(),
        accentColor = 0xFFEF4444.toInt(),
        glowColor = 0x99FB923C.toInt(),
        trimColor = 0xFFF97316.toInt(),
        backdropTintColor = 0x24EF4444,
        redScale = 1.08f,
        greenScale = 0.95f,
        blueScale = 0.90f
    ),
    ROYAL_GOLD(
        jsonValue = "royal_gold",
        label = "Royal Gold",
        primaryColor = 0xFF1C160C.toInt(),
        accentColor = 0xFFFDE047.toInt(),
        glowColor = 0x99F59E0B.toInt(),
        trimColor = 0xFFD97706.toInt(),
        backdropTintColor = 0x24F59E0B,
        redScale = 1.06f,
        greenScale = 1.01f,
        blueScale = 0.88f
    ),
    TOXIC_ACID(
        jsonValue = "toxic_acid",
        label = "Toxic Acid",
        primaryColor = 0xFF0D1B14.toInt(),
        accentColor = 0xFF4ADE80.toInt(),
        glowColor = 0x99A3E635.toInt(),
        trimColor = 0xFF84CC16.toInt(),
        backdropTintColor = 0x244ADE80,
        redScale = 0.93f,
        greenScale = 1.07f,
        blueScale = 0.94f
    ),
    FROST_NOIR(
        jsonValue = "frost_noir",
        label = "Frost Noir",
        primaryColor = 0xFF111827.toInt(),
        accentColor = 0xFF93C5FD.toInt(),
        glowColor = 0x9960A5FA.toInt(),
        trimColor = 0xFFCBD5E1.toInt(),
        backdropTintColor = 0x2293C5FD,
        redScale = 0.92f,
        greenScale = 0.98f,
        blueScale = 1.09f
    );

    companion object {
        fun fromJsonOrNull(value: String?): HostTheme? {
            val norm = value?.trim()?.lowercase() ?: return null
            if (norm.isEmpty() || norm == "auto") return null
            return entries.firstOrNull { it.jsonValue == norm || it.name.equals(norm, ignoreCase = true) }
        }
    }
}

enum class HostStage(val jsonValue: String, val label: String) {
    PORTAL_VORTEX("portal_vortex", "Portal Vortex"),
    STUDIO_DESK("studio_desk", "Studio Desk"),
    CRT_MONITOR("crt_monitor", "CRT Monitor"),
    COMIC_PANEL("comic_panel", "Comic Panel"),
    SHADOW_FLOATING("shadow_floating", "Shadow Float");

    companion object {
        fun fromJsonOrNull(value: String?): HostStage? {
            val norm = value?.trim()?.lowercase() ?: return null
            if (norm.isEmpty() || norm == "auto") return null
            return entries.firstOrNull { it.jsonValue == norm || it.name.equals(norm, ignoreCase = true) }
        }
    }
}

enum class HostAccessory(val jsonValue: String, val label: String) {
    NONE("none", "None"),
    GOLD_CROWN("gold_crown", "Gold Crown"),
    SHADES_DEALWITHIT("shades_dealwithit", "Deal Shades"),
    HEADSET_GAMER("headset_gamer", "Gamer Headset"),
    TIN_FOIL_HAT("tin_foil_hat", "Tin Foil Hat"),
    HARD_HAT("hard_hat", "Hard Hat"),
    HALO_BROKEN("halo_broken", "Broken Halo"),
    MONOCLE_GOLD("monocle_gold", "Gold Monocle"),
    DEVIL_HORNS("devil_horns", "Devil Horns"),
    BANDANA_RED("bandana_red", "Red Bandana");

    companion object {
        fun fromJsonOrNull(value: String?): HostAccessory? {
            val norm = value?.trim()?.lowercase() ?: return null
            if (norm.isEmpty() || norm == "auto") return null
            return entries.firstOrNull { it.jsonValue == norm || it.name.equals(norm, ignoreCase = true) }
        }
    }
}

enum class HostAction(val jsonValue: String, val label: String) {
    MIC_ROAST("mic_roast", "Mic Roast"),
    POINT_UP("point_up", "Point Up"),
    POPCORN_EAT("popcorn_eat", "Popcorn Eat"),
    SIP_MUG("sip_mug", "Sip Mug"),
    DETECTIVE_GLASS("detective_glass", "Detective Glass"),
    FACEPALM("facepalm", "Facepalm"),
    CLOAK_HIDE("cloak_hide", "Cloak Hide"),
    SHRUG_WTF("shrug_wtf", "Shrug WTF"),
    MIND_BLOWN("mind_blown", "Mind Blown"),
    LASER_EYES("laser_eyes", "Laser Eyes"),
    LAUGH_CRY("laugh_cry", "Laugh Cry"),
    SIGNATURE_WEAPON_SPIN("signature_weapon_spin", "Weapon Spin"),
    JUDGE_ZERO("judge_zero", "Judge 0/10"),
    JUDGE_TEN("judge_ten", "Judge 10/10"),
    CAMERA_FLASH("camera_flash", "Camera Flash"),
    SLOW_CLAP("slow_clap", "Slow Clap"),
    BRAIN_EXIT("brain_exit", "Brain Exit"),
    RIP_TOMBSTONE("rip_tombstone", "RIP Stone"),
    ALARM_SIREN("alarm_siren", "Alarm Siren"),
    NOTEPAD_WRITE("notepad_write", "Notepad Write");

    companion object {
        fun fromJsonOrNull(value: String?): HostAction? {
            val norm = value?.trim()?.lowercase() ?: return null
            if (norm.isEmpty() || norm == "auto") return null
            return entries.firstOrNull { it.jsonValue == norm || it.name.equals(norm, ignoreCase = true) }
        }
    }
}

enum class HostEntryStunt {
    PEEK_UP,
    SLIDE_LEFT,
    POP_SPRING,
    SWOOP_TILT
}

enum class HostPosture {
    NORMAL,
    LEAN_IN,
    DUTCH_TILT
}

enum class CameraMotionProfile {
    SETTLE_PUSH,
    SLOW_PULL_OUT,
    HORIZ_DRIFT
}

/**
 * V3.5.1 dynamic roaming perimeter-only safe-zone anchors (non-takeover anchors hug outer edges,
 * stay outside center focal zone X=310..770 Y=560..1300, and respect Y>350 header, side_list 1..7,
 * X<=915 right UI rail, and Y<=1536 bottom deadzone).
 */
enum class HostAnchor(
    val centerXNorm: Float,
    val centerYNorm: Float,
    val defaultTiltDeg: Float
) {
    LOWER_LEFT_SAFE(0.145f, 0.730f, 2.5f),
    UPPER_RIGHT_CORNER(0.765f, 0.250f, -5.5f),
    LOWER_RIGHT_CORNER(0.765f, 0.730f, -4.5f),
    MID_RIGHT_EDGE_PEEK(0.790f, 0.505f, -9.0f),
    BOTTOM_LEFT_CORNER(0.195f, 0.742f, 3.5f),
    HERO_CENTER_TAKEOVER(0.495f, 0.720f, 0f)
}

enum class HostScaleTier(val multiplier: Float) {
    WATCH(1.0f),
    ROAST(1.35f),
    PUNCHLINE_POP(1.85f),
    CLIMAX_HERO(2.15f)
}

enum class HeavyCutTransition(val jsonValue: String, val label: String) {
    WHIP_PAN_SLIDE("whip_pan_slide", "Whip Pan"),
    CRASH_ZOOM_CUT("crash_zoom_cut", "Crash Zoom"),
    RGB_GLITCH_CUT("rgb_glitch_cut", "RGB Glitch"),
    WHITE_IMPACT_FLASH("white_impact_flash", "Impact Flash")
}

enum class ViewportTexture(val jsonValue: String, val label: String) {
    NONE("none", "None"),
    FILM_GRAIN("film_grain", "Film Grain"),
    FLOATING_EMBERS("floating_embers", "Embers"),
    CYBER_SCANLINES("cyber_scanlines", "Scanlines"),
    COMIC_HALFTONE("comic_halftone", "Halftone"),
    LENS_DUST("lens_dust", "Lens Dust");

    companion object {
        fun fromJson(value: String?): ViewportTexture {
            val norm = value?.trim()?.lowercase() ?: return NONE
            return entries.firstOrNull { it.jsonValue == norm || it.name.equals(norm, ignoreCase = true) }
                ?: NONE
        }
    }
}

enum class KineticStampType(val defaultText: String) {
    ZERO_OUT_OF_TEN("0/10!"),
    FAIL("FAIL!"),
    WHY("WHY?!"),
    NOPE("NOPE!"),
    BRO("BRO?!"),
    RIP("RIP!"),
    PEAK("PEAK!"),
    RED_ARC("")
}

/**
 * Mutable preallocated frame state updated in-place once per frame inside RankingHostChoreographer
 * to enforce zero per-frame allocations during 60fps Preview & Media3 Transformer Export.
 */
class HostFrameState {
    var visible: Boolean = false
    var archetype: HostArchetype = HostArchetype.REAPER_ILLUMINATI
    var theme: HostTheme = HostTheme.SIGNATURE
    var stage: HostStage = HostStage.PORTAL_VORTEX
    var accessory: HostAccessory = HostAccessory.NONE
    var setupAction: HostAction = HostAction.MIC_ROAST
    var punchlineAction: HostAction = HostAction.POINT_UP
    var activeAction: HostAction = HostAction.MIC_ROAST
    var actionBlend: Float = 0f
    var entryStunt: HostEntryStunt = HostEntryStunt.PEEK_UP
    var entryProgress: Float = 1f
    var posture: HostPosture = HostPosture.NORMAL
    var mouthOpenness: Float = 0f
    var bounceScale: Float = 1.0f
    var breathOffsetNorm: Float = 0f
    var blinkAmount: Float = 0f
    var timeSec: Float = 0f
    var clipProgress: Float = 0f
    var slotIndex: Int = 0

    // V3.5 dynamic roaming & takeover fields
    var activeAnchor: HostAnchor = HostAnchor.LOWER_LEFT_SAFE
    var scaleTier: HostScaleTier = HostScaleTier.WATCH
    var roamCenterXNorm: Float = HostAnchor.LOWER_LEFT_SAFE.centerXNorm
    var roamCenterYNorm: Float = HostAnchor.LOWER_LEFT_SAFE.centerYNorm
    var roamScale: Float = 1.0f
    var roamTiltDeg: Float = 0f
    var takeoverActive: Boolean = false
    var inFreezeHold: Boolean = false
}
