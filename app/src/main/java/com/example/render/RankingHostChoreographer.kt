package com.example.render

import com.example.model.CommentaryStyle
import com.example.model.ProjectMode
import com.example.model.RankingImpactFx
import com.example.model.RankingItem
import com.example.model.RhymeProject
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

data class ClipChoreography(
    val slotIndex: Int,
    val setupAction: HostAction,
    val punchlineAction: HostAction,
    val accessory: HostAccessory,
    val punchlineBeatOffsetMs: Long,
    val highlightBeatOffsetMs: Long,
    val entryStunt: HostEntryStunt,
    val posture: HostPosture,
    val cameraMotion: CameraMotionProfile,
    val setupAnchor: HostAnchor = HostAnchor.LOWER_LEFT_SAFE,
    val punchlineAnchor: HostAnchor = HostAnchor.LOWER_LEFT_SAFE,
    val setupScaleTier: HostScaleTier = HostScaleTier.WATCH,
    val punchlineScaleTier: HostScaleTier = HostScaleTier.WATCH,
    val cutTransition: HeavyCutTransition = HeavyCutTransition.WHITE_IMPACT_FLASH,
    val kineticStamp: KineticStampType = KineticStampType.PEAK
)

data class EpisodeChoreography(
    val seed: Int,
    val theme: HostTheme,
    val stage: HostStage,
    val clips: List<ClipChoreography>
)

data class HeavyEditCameraTransform(
    val scale: Float = 1.0f,
    val translateXPx: Float = 0.0f,
    val translateYPx: Float = 0.0f,
    val rotationDeg: Float = 0.0f,
    val vignettePulse: Float = 0.0f,
    val dutchKickStrength: Float = 0.0f
)

object RankingHostChoreographer {

    private val OPENING_ACCESSORIES = listOf(
        HostAccessory.HEADSET_GAMER,
        HostAccessory.SHADES_DEALWITHIT,
        HostAccessory.MONOCLE_GOLD,
        HostAccessory.BANDANA_RED
    )
    private val TOP_RANK_ACCESSORIES = listOf(
        HostAccessory.GOLD_CROWN,
        HostAccessory.DEVIL_HORNS,
        HostAccessory.SHADES_DEALWITHIT
    )
    private val DIY_ACCESSORIES = listOf(
        HostAccessory.HARD_HAT,
        HostAccessory.SHADES_DEALWITHIT,
        HostAccessory.BANDANA_RED
    )
    private val MYSTERY_ACCESSORIES = listOf(
        HostAccessory.TIN_FOIL_HAT,
        HostAccessory.MONOCLE_GOLD,
        HostAccessory.SHADES_DEALWITHIT
    )
    private val FAIL_ACCESSORIES = listOf(
        HostAccessory.HALO_BROKEN,
        HostAccessory.BANDANA_RED,
        HostAccessory.DEVIL_HORNS
    )
    private val ALL_FALLBACK_ACCESSORIES = listOf(
        HostAccessory.HEADSET_GAMER,
        HostAccessory.SHADES_DEALWITHIT,
        HostAccessory.MONOCLE_GOLD,
        HostAccessory.BANDANA_RED,
        HostAccessory.GOLD_CROWN,
        HostAccessory.HARD_HAT,
        HostAccessory.TIN_FOIL_HAT,
        HostAccessory.HALO_BROKEN,
        HostAccessory.DEVIL_HORNS,
        HostAccessory.NONE
    )

    private val ALL_ACTIONS = HostAction.entries

    val SAFE_ROAM_ANCHORS = listOf(
        HostAnchor.LOWER_LEFT_SAFE,
        HostAnchor.UPPER_RIGHT_CORNER,
        HostAnchor.LOWER_RIGHT_CORNER,
        HostAnchor.MID_RIGHT_EDGE_PEEK,
        HostAnchor.BOTTOM_LEFT_CORNER
    )

    private val DECK_ACCESSORIES = HostAccessory.entries.filter { it != HostAccessory.NONE }

    private val ALL_TRANSITIONS = HeavyCutTransition.entries
    private val ALL_STAMPS = KineticStampType.entries

    /**
     * Deterministic FNV-1a 32-bit hash over title_line1 + title_line2 so themes, stages,
     * and anti-repeat fallbacks match frame-for-frame between Preview and Export.
     */
    fun seedFromTitle(titleLine1: String, titleLine2: String): Int {
        val raw = "${titleLine1.trim()}|${titleLine2.trim()}"
        var hash = 0x811C9DC5.toInt()
        for (i in raw.indices) {
            hash = hash xor raw[i].code
            hash *= 0x01000193
        }
        return hash and 0x7FFFFFFF
    }

    fun resolveTheme(project: RhymeProject): HostTheme {
        project.hostTheme?.let { return it }
        val seed = seedFromTitle(project.rankingTitleLine1, project.rankingTitleLine2)
        val themes = HostTheme.entries
        return themes[seed % themes.size]
    }

    fun resolveStage(project: RhymeProject): HostStage {
        project.hostStage?.let { return it }
        val seed = seedFromTitle(project.rankingTitleLine1, project.rankingTitleLine2)
        val mixed = ((seed ushr 3) xor (seed * 31)) and 0x7FFFFFFF
        return when (mixed % 8) {
            0 -> HostStage.PORTAL_VORTEX
            1 -> HostStage.STUDIO_DESK
            else -> HostStage.SHADOW_FLOATING
        }
    }

    fun planEpisode(project: RhymeProject, slots: List<RankingSlot>): EpisodeChoreography {
        val seed = seedFromTitle(project.rankingTitleLine1, project.rankingTitleLine2)
        val theme = resolveTheme(project)
        val stage = resolveStage(project)
        val entryStunts = HostEntryStunt.entries
        val postures = HostPosture.entries
        val camProfiles = CameraMotionProfile.entries

        val accessoryDeck = buildShuffledAccessoryDeck(seed)

        var prevSetup: HostAction? = null
        var prevPunchline: HostAction? = null
        var prevAccessory: HostAccessory? = null
        var prevSetupAnchor: HostAnchor? = null
        var prevPunchAnchor: HostAnchor? = null
        var prevTransition: HeavyCutTransition? = null
        var prevStamp: KineticStampType? = null

        val planned = ArrayList<ClipChoreography>(slots.size)
        for (idx in slots.indices) {
            val slot = slots[idx]
            val item = slot.item
            val clipSeed = ((seed xor (idx * 7919 + item.rank * 131)) and 0x7FFFFFFF)
            val contextText = "${item.label} ${item.commentary}".lowercase()

            val deckPick = accessoryDeck[idx % accessoryDeck.size].let { cand ->
                if (cand == prevAccessory) accessoryDeck[(idx + 1) % accessoryDeck.size] else cand
            }
            val accessory = item.mascotAccessory ?: deckPick

            val setupAction = item.mascotAction ?: pickUniqueSetupAction(
                item = item,
                slotIndex = idx,
                contextText = contextText,
                clipSeed = clipSeed,
                prevSetup = prevSetup,
                prevPunchline = prevPunchline
            )

            val punchlineAction = item.mascotActionPunchline ?: pickUniquePunchlineAction(
                item = item,
                contextText = contextText,
                clipSeed = clipSeed,
                setupAction = setupAction,
                prevPunchline = prevPunchline
            )

            val primarySfxOffsetSec = item.resolvedSfxEvents(project.sfxVolume).firstOrNull()?.offsetSec
                ?: item.sfxOffsetSec
            val highlightBeatMs = if (item.highlightBeatSec >= 0f) {
                (item.highlightBeatSec * 1000.0).toLong().coerceIn(0L, item.clipDurationMs)
            } else {
                -1L
            }
            val punchlineBeatMs = when {
                highlightBeatMs >= 0L -> highlightBeatMs
                primarySfxOffsetSec > 0.6f -> (primarySfxOffsetSec * 1000.0).toLong()
                    .coerceIn(250L, item.clipDurationMs)
                else -> (item.clipDurationMs * 0.55).toLong().coerceIn(250L, item.clipDurationMs)
            }

            val setupAnchor = pickUniqueAnchor(
                clipSeed = clipSeed + idx,
                disallowedA = prevSetupAnchor,
                disallowedB = prevPunchAnchor,
                preferLeftForIdxZero = (idx == 0)
            )
            val punchlineAnchor = pickUniqueAnchor(
                clipSeed = (clipSeed ushr 2) + idx + 3,
                disallowedA = setupAnchor,
                disallowedB = prevPunchAnchor,
                preferLeftForIdxZero = false
            )
            val setupScaleTier = if (idx % 2 == 1) HostScaleTier.ROAST else HostScaleTier.WATCH
            val punchlineScaleTier = when {
                item.rank == 1 -> HostScaleTier.PUNCHLINE_POP
                slot.hasFreezeHold || item.impactFx != RankingImpactFx.NONE -> HostScaleTier.PUNCHLINE_POP
                else -> HostScaleTier.ROAST
            }
            val cutTransition = pickUniqueTransition(clipSeed, prevTransition)
            val kineticStamp = pickUniqueStamp(item, contextText, clipSeed, prevStamp)

            val entryStunt = entryStunts[(clipSeed + idx) % entryStunts.size]
            val posture = postures[((clipSeed ushr 4) + idx) % postures.size]
            val camProfile = camProfiles[((clipSeed ushr 2) + idx) % camProfiles.size]

            planned += ClipChoreography(
                slotIndex = idx,
                setupAction = setupAction,
                punchlineAction = punchlineAction,
                accessory = accessory,
                punchlineBeatOffsetMs = punchlineBeatMs,
                highlightBeatOffsetMs = highlightBeatMs,
                entryStunt = entryStunt,
                posture = posture,
                cameraMotion = camProfile,
                setupAnchor = setupAnchor,
                punchlineAnchor = punchlineAnchor,
                setupScaleTier = setupScaleTier,
                punchlineScaleTier = punchlineScaleTier,
                cutTransition = cutTransition,
                kineticStamp = kineticStamp
            )

            prevSetup = setupAction
            prevPunchline = punchlineAction
            prevAccessory = accessory
            prevSetupAnchor = setupAnchor
            prevPunchAnchor = punchlineAnchor
            prevTransition = cutTransition
            prevStamp = kineticStamp
        }

        return EpisodeChoreography(
            seed = seed,
            theme = theme,
            stage = stage,
            clips = planned
        )
    }

    fun buildShuffledAccessoryDeck(seed: Int): List<HostAccessory> {
        val list = DECK_ACCESSORIES.toMutableList()
        var state = (seed.toLong() * 6364136223846793005L + 1442695040888963407L)
        for (i in list.lastIndex downTo 1) {
            state = state * 6364136223846793005L + 1442695040888963407L
            val j = (((state ushr 32) and 0x7FFFFFFFL) % (i + 1).toLong()).toInt()
            val tmp = list[i]
            list[i] = list[j]
            list[j] = tmp
        }
        return list
    }

    private fun pickUniqueAnchor(
        clipSeed: Int,
        disallowedA: HostAnchor?,
        disallowedB: HostAnchor?,
        preferLeftForIdxZero: Boolean
    ): HostAnchor {
        if (preferLeftForIdxZero && disallowedA != HostAnchor.LOWER_LEFT_SAFE) {
            return HostAnchor.LOWER_LEFT_SAFE
        }
        val pool = SAFE_ROAM_ANCHORS
        val rot = abs(clipSeed) % pool.size
        for (i in pool.indices) {
            val cand = pool[(rot + i) % pool.size]
            if (cand != disallowedA && cand != disallowedB) return cand
        }
        for (i in pool.indices) {
            val cand = pool[(rot + i) % pool.size]
            if (cand != disallowedA) return cand
        }
        return HostAnchor.LOWER_RIGHT_CORNER
    }

    private fun pickUniqueTransition(
        clipSeed: Int,
        prevTransition: HeavyCutTransition?
    ): HeavyCutTransition {
        val rot = abs(clipSeed ushr 3) % ALL_TRANSITIONS.size
        for (i in ALL_TRANSITIONS.indices) {
            val cand = ALL_TRANSITIONS[(rot + i) % ALL_TRANSITIONS.size]
            if (cand != prevTransition) return cand
        }
        return HeavyCutTransition.WHITE_IMPACT_FLASH
    }

    private fun pickUniqueStamp(
        item: RankingItem,
        contextText: String,
        clipSeed: Int,
        prevStamp: KineticStampType?
    ): KineticStampType {
        val preferred = when {
            item.rank == 1 -> listOf(KineticStampType.PEAK, KineticStampType.BRO, KineticStampType.RED_ARC)
            isFailContext(contextText) -> listOf(KineticStampType.ZERO_OUT_OF_TEN, KineticStampType.FAIL, KineticStampType.RIP, KineticStampType.NOPE)
            isMysteryContext(contextText) -> listOf(KineticStampType.WHY, KineticStampType.BRO, KineticStampType.RED_ARC)
            else -> listOf(KineticStampType.BRO, KineticStampType.NOPE, KineticStampType.WHY, KineticStampType.PEAK, KineticStampType.RED_ARC)
        }
        val rot = abs(clipSeed ushr 2) % preferred.size
        for (i in preferred.indices) {
            val cand = preferred[(rot + i) % preferred.size]
            if (cand != prevStamp) return cand
        }
        val allRot = abs(clipSeed) % ALL_STAMPS.size
        for (i in ALL_STAMPS.indices) {
            val cand = ALL_STAMPS[(allRot + i) % ALL_STAMPS.size]
            if (cand != prevStamp) return cand
        }
        return KineticStampType.PEAK
    }

    private fun isDiyContext(text: String): Boolean {
        return text.contains("diy") || text.contains("polish") || text.contains("chainsaw") ||
            text.contains("gate") || text.contains("fix") || text.contains("build") ||
            text.contains("tool") || text.contains("hack") || text.contains("car") ||
            text.contains("mechanic")
    }

    private fun isMysteryContext(text: String): Boolean {
        return text.contains("glitch") || text.contains("mirror") || text.contains("why") ||
            text.contains("?") || text.contains("secret") || text.contains("weird") ||
            text.contains("matrix") || text.contains("sus") || text.contains("hidden")
    }

    private fun isFailContext(text: String): Boolean {
        return text.contains("fail") || text.contains("rip") || text.contains("💀") ||
            text.contains("😭") || text.contains("crash") || text.contains("wreck") ||
            text.contains("oof") || text.contains("miss") || text.contains("0/10") ||
            text.contains("disaster")
    }

    private fun pickUniqueAccessory(
        item: RankingItem,
        contextText: String,
        clipSeed: Int,
        prevAccessory: HostAccessory?
    ): HostAccessory {
        val preferred = when {
            item.rank == 1 -> TOP_RANK_ACCESSORIES
            isDiyContext(contextText) -> DIY_ACCESSORIES
            isMysteryContext(contextText) -> MYSTERY_ACCESSORIES
            isFailContext(contextText) -> FAIL_ACCESSORIES
            else -> OPENING_ACCESSORIES
        }
        val poolSize = preferred.size
        val rot = clipSeed % poolSize
        for (i in 0 until poolSize) {
            val cand = preferred[(rot + i) % poolSize]
            if (cand != prevAccessory) return cand
        }
        val allSize = ALL_FALLBACK_ACCESSORIES.size
        val allRot = clipSeed % allSize
        for (i in 0 until allSize) {
            val cand = ALL_FALLBACK_ACCESSORIES[(allRot + i) % allSize]
            if (cand != prevAccessory) return cand
        }
        return HostAccessory.NONE
    }

    private fun pickUniqueSetupAction(
        item: RankingItem,
        slotIndex: Int,
        contextText: String,
        clipSeed: Int,
        prevSetup: HostAction?,
        prevPunchline: HostAction?
    ): HostAction {
        val preferred = when {
            item.rank == 1 -> listOf(HostAction.POINT_UP, HostAction.MIC_ROAST, HostAction.JUDGE_TEN)
            isDiyContext(contextText) -> listOf(HostAction.NOTEPAD_WRITE, HostAction.POINT_UP, HostAction.SIP_MUG)
            isMysteryContext(contextText) -> listOf(HostAction.DETECTIVE_GLASS, HostAction.CLOAK_HIDE, HostAction.SHRUG_WTF)
            isFailContext(contextText) -> listOf(HostAction.POPCORN_EAT, HostAction.SIP_MUG, HostAction.CLOAK_HIDE)
            slotIndex == 0 -> listOf(HostAction.MIC_ROAST, HostAction.POINT_UP, HostAction.POPCORN_EAT)
            else -> listOf(HostAction.MIC_ROAST, HostAction.POPCORN_EAT, HostAction.SIP_MUG, HostAction.NOTEPAD_WRITE, HostAction.POINT_UP)
        }
        val rot = clipSeed % preferred.size
        for (i in preferred.indices) {
            val cand = preferred[(rot + i) % preferred.size]
            if (cand != prevSetup && cand != prevPunchline) return cand
        }
        val allRot = clipSeed % ALL_ACTIONS.size
        for (i in ALL_ACTIONS.indices) {
            val cand = ALL_ACTIONS[(allRot + i) % ALL_ACTIONS.size]
            if (cand != prevSetup && cand != prevPunchline) return cand
        }
        for (i in ALL_ACTIONS.indices) {
            val cand = ALL_ACTIONS[(allRot + i) % ALL_ACTIONS.size]
            if (cand != prevSetup) return cand
        }
        return HostAction.MIC_ROAST
    }

    private fun pickUniquePunchlineAction(
        item: RankingItem,
        contextText: String,
        clipSeed: Int,
        setupAction: HostAction,
        prevPunchline: HostAction?
    ): HostAction {
        val preferred = when {
            item.rank == 1 -> listOf(HostAction.SIGNATURE_WEAPON_SPIN, HostAction.LASER_EYES, HostAction.JUDGE_TEN)
            isDiyContext(contextText) -> listOf(HostAction.ALARM_SIREN, HostAction.FACEPALM, HostAction.SLOW_CLAP)
            isMysteryContext(contextText) -> listOf(HostAction.BRAIN_EXIT, HostAction.MIND_BLOWN, HostAction.DETECTIVE_GLASS)
            isFailContext(contextText) -> listOf(HostAction.RIP_TOMBSTONE, HostAction.LAUGH_CRY, HostAction.JUDGE_ZERO)
            item.impactFx != RankingImpactFx.NONE -> listOf(HostAction.LASER_EYES, HostAction.MIND_BLOWN, HostAction.CAMERA_FLASH, HostAction.SIGNATURE_WEAPON_SPIN)
            else -> listOf(HostAction.SLOW_CLAP, HostAction.CAMERA_FLASH, HostAction.SHRUG_WTF, HostAction.MIC_ROAST, HostAction.POINT_UP)
        }
        val rot = (clipSeed ushr 1) % preferred.size
        for (i in preferred.indices) {
            val cand = preferred[(rot + i) % preferred.size]
            if (cand != setupAction && cand != prevPunchline) return cand
        }
        val allRot = (clipSeed ushr 1) % ALL_ACTIONS.size
        for (i in ALL_ACTIONS.indices) {
            val cand = ALL_ACTIONS[(allRot + i) % ALL_ACTIONS.size]
            if (cand != setupAction && cand != prevPunchline) return cand
        }
        for (i in ALL_ACTIONS.indices) {
            val cand = ALL_ACTIONS[(allRot + i) % ALL_ACTIONS.size]
            if (cand != setupAction) return cand
        }
        return HostAction.POINT_UP
    }

    fun computeTtsLipSyncRms(
        envelope: List<Float>,
        ttsElapsedMs: Long,
        ttsDurationMs: Long,
        slotIndex: Int
    ): Float {
        if (ttsDurationMs <= 0L || ttsElapsedMs < 0L || ttsElapsedMs >= ttsDurationMs) {
            return 0f
        }
        if (envelope.isEmpty()) {
            val t = ttsElapsedMs / 1000.0
            val cadence = (0.45 + 0.45 * abs(sin(t * 11.5 + slotIndex * 1.3))).toFloat()
            return if (cadence.isFinite()) cadence.coerceIn(0f, 1f) else 0f
        }
        if (envelope.size == 1) {
            val v = envelope[0]
            return if (v.isFinite()) v.coerceIn(0f, 1f) else 0f
        }
        val frac = (ttsElapsedMs.toFloat() / ttsDurationMs.toFloat()).coerceIn(0f, 1f)
        val pos = frac * (envelope.size - 1).toFloat()
        val idx0 = pos.toInt().coerceIn(0, envelope.lastIndex)
        val idx1 = (idx0 + 1).coerceAtMost(envelope.lastIndex)
        val alpha = (pos - idx0).coerceIn(0f, 1f)
        val v0 = envelope[idx0].let { if (it.isFinite()) it else 0f }
        val v1 = envelope[idx1].let { if (it.isFinite()) it else 0f }
        val interp = v0 + (v1 - v0) * alpha
        return if (interp.isFinite()) interp.coerceIn(0f, 1f) else 0f
    }

    fun computeBounceScale(mouthOpenness: Float): Float {
        val safeOpen = if (mouthOpenness.isFinite()) mouthOpenness.coerceIn(0f, 1f) else 0f
        return (1.0f + 0.05f * safeOpen).coerceIn(1.0f, 1.05f)
    }

    private fun easeOutBack(t: Float): Float {
        val u = t.coerceIn(0f, 1f) - 1f
        val c1 = 1.70158f
        val c3 = c1 + 1f
        return (1f + c3 * u * u * u + c1 * u * u).coerceIn(0f, 1.15f)
    }

    fun evaluateFrameInto(
        project: RhymeProject,
        slots: List<RankingSlot>,
        episode: EpisodeChoreography,
        relativeTimeMs: Long,
        out: HostFrameState
    ) {
        if (project.mode != ProjectMode.RANKING || !project.hostMascotEnabled || slots.isEmpty()) {
            out.visible = false
            out.mouthOpenness = 0f
            out.bounceScale = 1.0f
            out.takeoverActive = false
            out.inFreezeHold = false
            return
        }
        // During cold-open TEASER_FLASH before slot 0 flashStartMs, hide mascot so flash cuts clean
        if (relativeTimeMs < slots.first().flashStartMs) {
            out.visible = false
            out.mouthOpenness = 0f
            out.bounceScale = 1.0f
            out.takeoverActive = false
            out.inFreezeHold = false
            return
        }
        val activeSlot = RankingTimelineHelper.resolveActiveSlot(slots, relativeTimeMs)
        if (activeSlot == null || RankingTimelineHelper.isInBlackFlash(activeSlot, relativeTimeMs)) {
            out.visible = false
            out.mouthOpenness = 0f
            out.bounceScale = 1.0f
            out.takeoverActive = false
            out.inFreezeHold = false
            return
        }

        val clipIdx = activeSlot.displayOrderIndex.coerceIn(0, (episode.clips.size - 1).coerceAtLeast(0))
        val clipChoreo = episode.clips.getOrNull(clipIdx)
        val item = activeSlot.item
        val inFreeze = RankingTimelinePlan.isInFreezeHold(activeSlot, relativeTimeMs)

        val slotElapsedMs = (relativeTimeMs - activeSlot.slotStartMs).coerceAtLeast(0L)
        val sourceClipElapsedMs = if (relativeTimeMs < activeSlot.clipStartMs) {
            0L
        } else {
            RankingTimelinePlan.mapOutputMsToSourceClipElapsedMs(activeSlot, relativeTimeMs)
        }
        val clipDurMs = item.clipDurationMs.coerceAtLeast(500L)

        // Entry stunt over first 220ms of slot
        val rawEntry = (slotElapsedMs / 220f).coerceIn(0f, 1f)
        val entryInv = 1f - rawEntry
        val entryProgress = 1f - entryInv * entryInv * entryInv

        // 2-beat arc: Setup -> Punchline at punchlineBeatOffsetMs with 140ms spring switch
        val beatStartMs = clipChoreo?.punchlineBeatOffsetMs ?: (clipDurMs * 0.55).toLong()
        val actionBlend = if (relativeTimeMs < activeSlot.clipStartMs) {
            0f
        } else {
            ((sourceClipElapsedMs - beatStartMs).toFloat() / 140f).coerceIn(0f, 1f)
        }

        // TTS Lip-sync RMS (output-timeline continuous so commentary continues cleanly across freeze holds)
        val hasTts = !item.commentaryTtsPath.isNullOrBlank() && item.commentaryDurationMs > 0L
        val ttsStartMs = if (project.rankingCommentaryStyle == CommentaryStyle.INTRO_BEFORE_CLIP) {
            activeSlot.slotStartMs
        } else {
            activeSlot.clipStartMs
        }
        val ttsElapsedMs = relativeTimeMs - ttsStartMs
        val mouthOpenness = if (hasTts) {
            computeTtsLipSyncRms(
                envelope = item.commentaryEnvelope,
                ttsElapsedMs = ttsElapsedMs,
                ttsDurationMs = item.commentaryDurationMs,
                slotIndex = clipIdx
            )
        } else {
            0f
        }

        val timeSec = (relativeTimeMs.coerceAtLeast(0L) / 1000.0).toFloat()
        val breath = sin(timeSec.toDouble() * 2.4 + clipIdx * 0.7).toFloat()

        // Periodic blink every ~3.4s for 130ms
        val blinkPeriodMs = 3400L
        val blinkPhaseMs = (relativeTimeMs + clipIdx * 530L) % blinkPeriodMs
        val blink = if (blinkPhaseMs in 0L..130L) {
            sin((blinkPhaseMs / 130.0) * PI).toFloat().coerceIn(0f, 1f)
        } else {
            0f
        }

        // V3.5 Dynamic Roaming Engine (opt-in via hostRoamingEnabled)
        if (project.hostRoamingEnabled && clipChoreo != null) {
            val setupAnchor = clipChoreo.setupAnchor
            val punchAnchor = clipChoreo.punchlineAnchor
            val roamElapsedMs = if (relativeTimeMs < activeSlot.clipStartMs) 0L else sourceClipElapsedMs - beatStartMs
            val roamT = (roamElapsedMs / 240f).coerceIn(0f, 1f)
            val roamEase = easeOutBack(roamT).coerceIn(0f, 1.06f)

            if (inFreeze) {
                // During FREEZE_HOLD, dock host strictly outside the spotlight circle (lower-left or lower-right corner)
                val dockAnchor = if (clipIdx % 2 == 0) HostAnchor.LOWER_LEFT_SAFE else HostAnchor.LOWER_RIGHT_CORNER
                out.roamCenterXNorm = dockAnchor.centerXNorm
                out.roamCenterYNorm = 0.742f
                out.roamScale = 1.50f
                out.roamTiltDeg = if (clipIdx % 2 == 0) 6.5f else -6.5f
                out.takeoverActive = false
                out.activeAnchor = dockAnchor
                out.scaleTier = HostScaleTier.ROAST
            } else {
                // Brief <=420ms Climax Hero lower-third takeover ONLY on #1 climax punchline
                val takeoverProgress = if (
                    item.rank == 1 &&
                    relativeTimeMs >= activeSlot.clipStartMs &&
                    roamElapsedMs in 0L until 420L
                ) {
                    val p = (roamElapsedMs / 420f).coerceIn(0f, 1f)
                    sin(p * PI).toFloat().coerceIn(0f, 1f)
                } else {
                    0f
                }

                val baseX = setupAnchor.centerXNorm + (punchAnchor.centerXNorm - setupAnchor.centerXNorm) * roamEase
                val baseY = setupAnchor.centerYNorm + (punchAnchor.centerYNorm - setupAnchor.centerYNorm) * roamEase -
                    (sin(roamT.coerceIn(0f, 1f) * PI).toFloat() * 0.045f) // 240ms parabolic hop arc
                val baseScale = clipChoreo.setupScaleTier.multiplier +
                    (clipChoreo.punchlineScaleTier.multiplier - clipChoreo.setupScaleTier.multiplier) * roamEase
                val baseTilt = setupAnchor.defaultTiltDeg + (punchAnchor.defaultTiltDeg - setupAnchor.defaultTiltDeg) * roamEase

                val takeoverWeight = if (takeoverProgress > 0.05f) {
                    (takeoverProgress * 1.45f).coerceIn(0f, 1f)
                } else 0f

                out.roamCenterXNorm = baseX + (HostAnchor.HERO_CENTER_TAKEOVER.centerXNorm - baseX) * takeoverWeight
                out.roamCenterYNorm = baseY + (HostAnchor.HERO_CENTER_TAKEOVER.centerYNorm - baseY) * takeoverWeight
                out.roamScale = baseScale + (HostScaleTier.CLIMAX_HERO.multiplier - baseScale) * takeoverWeight
                out.roamTiltDeg = baseTilt * (1f - takeoverWeight)
                out.takeoverActive = takeoverWeight > 0.25f
                out.activeAnchor = when {
                    out.takeoverActive -> HostAnchor.HERO_CENTER_TAKEOVER
                    roamT >= 0.5f -> punchAnchor
                    else -> setupAnchor
                }
                out.scaleTier = when {
                    out.takeoverActive -> HostScaleTier.CLIMAX_HERO
                    roamT >= 0.5f -> clipChoreo.punchlineScaleTier
                    else -> clipChoreo.setupScaleTier
                }
            }
        } else if (inFreeze && project.freezeSpotlightEnabled) {
            val dockAnchor = if (clipIdx % 2 == 0) HostAnchor.LOWER_LEFT_SAFE else HostAnchor.LOWER_RIGHT_CORNER
            out.activeAnchor = dockAnchor
            out.scaleTier = HostScaleTier.ROAST
            out.roamCenterXNorm = dockAnchor.centerXNorm
            out.roamCenterYNorm = 0.742f
            out.roamScale = 1.45f
            out.roamTiltDeg = if (clipIdx % 2 == 0) 5.5f else -5.5f
            out.takeoverActive = false
        } else {
            out.activeAnchor = HostAnchor.LOWER_LEFT_SAFE
            out.scaleTier = HostScaleTier.WATCH
            out.roamCenterXNorm = HostAnchor.LOWER_LEFT_SAFE.centerXNorm
            out.roamCenterYNorm = HostAnchor.LOWER_LEFT_SAFE.centerYNorm
            out.roamScale = 1.0f
            out.roamTiltDeg = 0f
            out.takeoverActive = false
        }

        out.visible = true
        out.archetype = project.hostArchetype
        out.theme = episode.theme
        out.stage = episode.stage
        out.accessory = clipChoreo?.accessory ?: HostAccessory.NONE
        out.setupAction = clipChoreo?.setupAction ?: HostAction.MIC_ROAST
        out.punchlineAction = clipChoreo?.punchlineAction ?: HostAction.POINT_UP
        out.activeAction = if (actionBlend >= 0.5f) out.punchlineAction else out.setupAction
        out.actionBlend = actionBlend
        out.entryStunt = clipChoreo?.entryStunt ?: HostEntryStunt.PEEK_UP
        out.entryProgress = entryProgress
        out.posture = clipChoreo?.posture ?: HostPosture.NORMAL
        out.mouthOpenness = mouthOpenness
        out.bounceScale = computeBounceScale(mouthOpenness)
        out.breathOffsetNorm = breath
        out.blinkAmount = blink
        out.timeSec = timeSec
        out.clipProgress = (sourceClipElapsedMs.toFloat() / clipDurMs.toFloat()).coerceIn(0f, 1f)
        out.slotIndex = clipIdx
        out.inFreezeHold = inFreeze
    }

    fun computeHeavyEditClipTransform(
        profile: CameraMotionProfile,
        clipElapsedMs: Long,
        clipDurationMs: Long,
        highlightBeatOffsetMs: Long,
        viewportWidthPx: Float = 1080f,
        v35Overdrive: Boolean = false,
        cutTransition: HeavyCutTransition = HeavyCutTransition.WHITE_IMPACT_FLASH,
        slotIndex: Int = 0,
        hasTeaser: Boolean = false
    ): HeavyEditCameraTransform {
        val safeDur = clipDurationMs.coerceAtLeast(500L)
        if (clipElapsedMs < 0L) {
            return HeavyEditCameraTransform()
        }
        val tNorm = (clipElapsedMs.toFloat() / safeDur.toFloat()).coerceIn(0f, 1f)

        // Snappy 180ms cut-settle + deterministic 200ms HeavyCutTransition on cuts
        var settleScale = if (clipElapsedMs < 180L) {
            val u = (clipElapsedMs / 180f).coerceIn(0f, 1f)
            val easeOut = 1f - (1f - u) * (1f - u)
            1.12f - 0.09f * easeOut
        } else {
            1.03f
        }
        var cutOffsetXPx = 0f
        if ((slotIndex > 0 || hasTeaser || v35Overdrive) && clipElapsedMs < 200L) {
            val u = (clipElapsedMs / 200f).coerceIn(0f, 1f)
            val inv = (1f - u) * (1f - u)
            when (cutTransition) {
                HeavyCutTransition.CRASH_ZOOM_CUT -> settleScale = 1.03f + 0.20f * inv
                HeavyCutTransition.WHIP_PAN_SLIDE -> {
                    val dir = if (slotIndex % 2 == 0) 1f else -1f
                    cutOffsetXPx = dir * viewportWidthPx * 0.22f * inv
                }
                else -> Unit
            }
        }

        // Per-clip varied camera motion
        var motionScale = 1.0f
        var driftXPx = 0.0f
        when (profile) {
            CameraMotionProfile.SETTLE_PUSH -> {
                motionScale = 1.0f + 0.04f * tNorm
            }
            CameraMotionProfile.SLOW_PULL_OUT -> {
                motionScale = 1.05f - 0.04f * tNorm
            }
            CameraMotionProfile.HORIZ_DRIFT -> {
                motionScale = 1.015f
                driftXPx = viewportWidthPx * 0.025f * (tNorm * 2f - 1f)
            }
        }

        // 220ms micro-zoom + edge-vignette + ±3° decaying Dutch-tilt shake on beat
        var beatScale = 1.0f
        var beatPulse = 0.0f
        var dutchKickDeg = 0.0f
        if (highlightBeatOffsetMs >= 0L) {
            val beatElapsed = clipElapsedMs - highlightBeatOffsetMs
            if (beatElapsed in 0L until 220L) {
                val p = (beatElapsed / 220f).coerceIn(0f, 1f)
                val decay = (1f - p) * (1f - p)
                val bell = sin(p * PI).toFloat().coerceIn(0f, 1f)
                beatScale = 1.0f + 0.055f * bell
                beatPulse = bell
                val dir = if (slotIndex % 2 == 0) -1f else 1f
                val osc = cos(p * PI * 3.0).toFloat()
                dutchKickDeg = dir * 3.0f * decay * osc
            }
        }

        // Organic dual-sine handheld sway when V3.5 Overdrive is enabled
        var swayX = 0f
        var swayY = 0f
        var swayRotDeg = 0f
        if (v35Overdrive) {
            val sec = clipElapsedMs / 1000.0 + slotIndex * 0.85
            swayX = (sin(sec * 1.45) * 4.5 + cos(sec * 2.35) * 2.0).toFloat() * (viewportWidthPx / 1080f)
            swayY = (cos(sec * 1.15) * 3.5 + sin(sec * 2.05) * 1.8).toFloat() * (viewportWidthPx / 1080f)
            swayRotDeg = (sin(sec * 1.05) * 0.65).toFloat()
        }

        val combinedScale = (settleScale * motionScale * beatScale).coerceIn(1.0f, 1.32f)
        return HeavyEditCameraTransform(
            scale = combinedScale,
            translateXPx = driftXPx + cutOffsetXPx + swayX,
            translateYPx = swayY,
            rotationDeg = swayRotDeg + dutchKickDeg,
            vignettePulse = beatPulse,
            dutchKickStrength = beatPulse
        )
    }
}

