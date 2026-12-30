package com.example.render

import com.example.model.CommentaryStyle
import com.example.model.ProjectMode
import com.example.model.RankingImpactFx
import com.example.model.RankingItem
import com.example.model.RhymeProject

enum class RankingSegmentType {
    TEASER_FLASH,
    WHITE_CARD_INTRO,
    VIDEO_CLIP,
    FREEZE_HOLD,
    POST_CLIP_MEME
}

data class RankingTimelineSegment(
    val segmentIndex: Int,
    val type: RankingSegmentType,
    val slotIndex: Int,
    val item: RankingItem,
    val outputStartMs: Long,
    val outputEndMs: Long,
    val sourceStartMs: Long,
    val sourceEndMs: Long,
    val clipElapsedStartMs: Long,
    val freezeSourceRelMs: Long = -1L,
    val hasIntroHoldPrefix: Boolean = false,
    val isBwSegment: Boolean = false
) {
    val durationMs: Long get() = (outputEndMs - outputStartMs).coerceAtLeast(0L)
}

data class RankingTimeline(
    val teaserSegment: RankingTimelineSegment?,
    val slots: List<RankingSlot>,
    val segments: List<RankingTimelineSegment>,
    val totalDurationMs: Long
)

/**
 * Unified deterministic timeline planner shared identically across 60fps Compose Preview,
 * Media3 Transformer Export, and OfflineAudioPreMixer.
 *
 * V3.7 supports strictly sequential, non-overlapping 3-phase per-item timelines:
 *   Phase A (WHITE_CARD_INTRO) -> Phase B (100% raw VIDEO_CLIP + FREEZE_HOLD) -> Phase C (POST_CLIP_MEME)
 * while remaining 100% backward-compatible with legacy V3.0–V3.6.2 scripts when Phase A / Phase C are absent.
 */
object RankingTimelinePlan {

    const val TEASER_DURATION_MS = 850L
    const val MIN_PHASE_A_TTS_SYNC_MS = 850L
    const val MAX_PHASE_A_TTS_SYNC_MS = 2200L
    private val WORD_SPLIT_REGEX = Regex("[\\s\\u2014\\u2013]+")

    fun resolvePhaseADurationMs(
        item: RankingItem,
        displayOrderIndex: Int = 1,
        autoTeaserEnabled: Boolean = false,
        ttsSpeed: Float = 1.12f
    ): Long {
        if (!item.whiteIntroCard) return 0L
        if (autoTeaserEnabled && displayOrderIndex == 0) return 0L
        val safeSpeed = ttsSpeed.coerceIn(0.85f, 1.35f)
        return if (item.whiteCardSyncTts && item.commentaryDurationMs > 0L) {
            kotlin.math.round(item.commentaryDurationMs / safeSpeed.toDouble())
                .toLong()
                .coerceIn(MIN_PHASE_A_TTS_SYNC_MS, MAX_PHASE_A_TTS_SYNC_MS)
        } else {
            item.whiteCardDurationMs.coerceIn(700, 2800).toLong()
        }
    }

    fun resolvePhaseCDurationMs(item: RankingItem): Long {
        val pm = item.postClipMeme ?: return 0L
        return kotlin.math.round(pm.durationSec.coerceIn(0.5f, 2.0f) * 1000.0).toLong().coerceIn(500L, 2000L)
    }

    fun scaleTtsDurationMs(commentaryDurationMs: Long, ttsSpeed: Float): Long {
        if (commentaryDurationMs <= 0L) return 0L
        val safeSpeed = ttsSpeed.coerceIn(0.85f, 1.35f)
        return kotlin.math.round(commentaryDurationMs / safeSpeed.toDouble()).toLong().coerceAtLeast(150L)
    }

    fun tokenizeSpokenWords(text: String): List<String> {
        if (text.isBlank()) return emptyList()
        return text.trim().split(WORD_SPLIT_REGEX).filter { it.isNotEmpty() }
    }

    fun computeWordWeight(word: String): Int {
        var letters = 0
        var punctuationPause = 0
        for (i in 0 until word.length) {
            val ch = word[i]
            if (ch.isLetterOrDigit()) {
                letters++
            } else if (ch == ',') {
                punctuationPause += 3
            } else if (ch == '.' || ch == '!' || ch == '?') {
                punctuationPause += 5
            }
        }
        return maxOf(2, letters) + punctuationPause
    }

    /**
     * Distributes [totalDurationMs] across [words] proportionally to spoken length and punctuation pause weights.
     */
    fun computeWeightedWordTimings(
        words: List<String>,
        totalDurationMs: Long
    ): List<LongRange> {
        if (words.isEmpty() || totalDurationMs <= 0L) return emptyList()
        val ends = LongArray(words.size)
        val count = fillWeightedWordEndTimes(words, totalDurationMs, ends)
        val out = ArrayList<LongRange>(count)
        var start = 0L
        for (i in 0 until count) {
            val end = ends[i]
            out += start..end
            start = end
        }
        return out
    }

    /**
     * Zero-allocation-friendly helper that fills cumulative word end timestamps into [outEndsMs] (truncated at outEndsMs.size).
     */
    fun fillWeightedWordEndTimes(
        words: List<String>,
        totalDurationMs: Long,
        outEndsMs: LongArray
    ): Int {
        val count = minOf(words.size, outEndsMs.size)
        if (count <= 0 || totalDurationMs <= 0L) return 0
        var totalWeight = 0L
        for (i in 0 until count) {
            totalWeight += computeWordWeight(words[i]).toLong()
        }
        if (totalWeight <= 0L) totalWeight = count.toLong()
        var accumWeight = 0L
        var prevEnd = 0L
        for (i in 0 until count) {
            accumWeight += computeWordWeight(words[i]).toLong()
            val endMs = if (i == count - 1) {
                totalDurationMs
            } else {
                kotlin.math.round(totalDurationMs * (accumWeight.toDouble() / totalWeight.toDouble()))
                    .toLong()
                    .coerceIn(prevEnd, totalDurationMs)
            }
            outEndsMs[i] = endMs
            prevEnd = endMs
        }
        return count
    }

    fun activeWordIndexAt(elapsedMs: Long, endsMs: LongArray, wordCount: Int): Int {
        if (wordCount <= 0) return 0
        val clamped = elapsedMs.coerceAtLeast(0L)
        for (i in 0 until wordCount) {
            if (clamped < endsMs[i]) return i
        }
        return wordCount - 1
    }

    fun build(project: RhymeProject): RankingTimeline {
        val ordered = RankingTimelineHelper.orderedItems(project)
        if (ordered.isEmpty()) {
            return RankingTimeline(
                teaserSegment = null,
                slots = emptyList(),
                segments = emptyList(),
                totalDurationMs = 500L
            )
        }

        val seed = RankingHostChoreographer.seedFromTitle(project.rankingTitleLine1, project.rankingTitleLine2)
        val flashMs = project.rankingFlashMs.toLong().coerceIn(0L, 350L)
        val clipSpeed = project.clipPlaybackSpeed.coerceIn(1.0f, 1.08f)
        val segments = mutableListOf<RankingTimelineSegment>()
        var cursorMs = 0L

        // 1. Optional 850ms Cold-Open Peak Teaser Flash pulled deterministically from #1 clip
        val teaserSegment: RankingTimelineSegment? = if (project.autoTeaserEnabled) {
            val peakItem = ordered.firstOrNull { it.rank == 1 } ?: ordered.last()
            val clipDur = peakItem.clipDurationMs
            val teaserSrcDur = minOf(TEASER_DURATION_MS, clipDur).coerceAtLeast(450L)
            val teaserOutDur = scaleOutputDurationMs(teaserSrcDur, clipSpeed)
            val peakRelMs = if (peakItem.highlightBeatSec >= 0f) {
                (peakItem.highlightBeatSec * 1000.0).toLong().coerceIn(0L, clipDur)
            } else {
                (clipDur * 0.58).toLong().coerceIn(0L, clipDur)
            }
            val teaserRelStart = (peakRelMs - 500L).coerceIn(0L, (clipDur - teaserSrcDur).coerceAtLeast(0L))
            val srcStart = peakItem.clipStartMs.coerceAtLeast(0L) + teaserRelStart
            val seg = RankingTimelineSegment(
                segmentIndex = segments.size,
                type = RankingSegmentType.TEASER_FLASH,
                slotIndex = -1,
                item = peakItem,
                outputStartMs = 0L,
                outputEndMs = teaserOutDur,
                sourceStartMs = srcStart,
                sourceEndMs = srcStart + teaserSrcDur,
                clipElapsedStartMs = teaserRelStart
            )
            segments += seg
            cursorMs = teaserOutDur
            seg
        } else {
            null
        }

        // 2. Deterministic Freeze-Spotlight slot selection (only when freezeSpotlightEnabled = true)
        val freezeSlotIndices: Set<Int> = if (project.freezeSpotlightEnabled) {
            selectFreezeSlotIndices(ordered, seed)
        } else {
            emptySet()
        }

        val slots = ArrayList<RankingSlot>(ordered.size)

        for (idx in ordered.indices) {
            val item = ordered[idx]
            val flashStart = cursorMs
            val slotFlash = if (idx > 0 && !project.heavyEditPolish && flashMs > 0L) flashMs else 0L
            val slotStart = flashStart + slotFlash

            val phaseADurMs = resolvePhaseADurationMs(item, idx, project.autoTeaserEnabled, project.ttsSpeed)
            val hasTts = !item.commentaryTtsPath.isNullOrBlank() && item.commentaryDurationMs > 0L
            val introDur = if (
                phaseADurMs == 0L &&
                project.rankingCommentaryStyle == CommentaryStyle.INTRO_BEFORE_CLIP &&
                hasTts
            ) {
                scaleTtsDurationMs(item.commentaryDurationMs, project.ttsSpeed)
            } else {
                0L
            }
            val clipStart = slotStart + phaseADurMs + introDur
            val clipSourceDur = item.clipDurationMs
            val clipOutputDur = scaleOutputDurationMs(clipSourceDur, clipSpeed)
            val srcClipStart = item.clipStartMs.coerceAtLeast(0L)
            val srcClipEnd = item.clipEndMs.coerceAtLeast(srcClipStart + 500L)

            val shouldFreeze = idx in freezeSlotIndices && clipSourceDur >= 1_100L
            val freezeRelMs: Long
            val freezeOutRelMs: Long
            val freezeHoldMs: Long
            val freezeOutStart: Long
            val freezeOutEnd: Long

            if (shouldFreeze) {
                freezeRelMs = resolveFreezeLocalMs(item, project.sfxVolume)
                freezeOutRelMs = scaleOffsetMsForSpeed(freezeRelMs, clipSpeed)
                    .coerceIn(250L, (clipOutputDur - 200L).coerceAtLeast(250L))
                freezeHoldMs = 950L + ((seed + idx * 73) % 201).toLong() // deterministic 950..1150ms (unscaled)
                freezeOutStart = clipStart + freezeOutRelMs
                freezeOutEnd = freezeOutStart + freezeHoldMs
            } else {
                freezeRelMs = -1L
                freezeOutRelMs = -1L
                freezeHoldMs = 0L
                freezeOutStart = -1L
                freezeOutEnd = -1L
            }

            val phaseBEnd = clipStart + clipOutputDur + freezeHoldMs
            val phaseCDurMs = resolvePhaseCDurationMs(item)
            val slotEnd = phaseBEnd + phaseCDurMs

            val slot = RankingSlot(
                displayOrderIndex = idx,
                item = item,
                flashStartMs = flashStart,
                slotStartMs = slotStart,
                clipStartMs = clipStart,
                slotEndMs = slotEnd,
                freezeOutputStartMs = freezeOutStart,
                freezeOutputEndMs = freezeOutEnd,
                freezeSourceRelMs = freezeRelMs,
                clipPlaybackSpeed = clipSpeed,
                phaseADurationMs = phaseADurMs,
                phaseBEndMs = phaseBEnd,
                phaseCDurationMs = phaseCDurMs
            )
            slots += slot

            // Phase A: White Intro Card segment (strictly before Phase B clip starts)
            if (phaseADurMs > 0L) {
                segments += RankingTimelineSegment(
                    segmentIndex = segments.size,
                    type = RankingSegmentType.WHITE_CARD_INTRO,
                    slotIndex = idx,
                    item = item,
                    outputStartMs = slotStart,
                    outputEndMs = slotStart + phaseADurMs,
                    sourceStartMs = srcClipStart,
                    sourceEndMs = srcClipStart,
                    clipElapsedStartMs = 0L
                )
            }

            // Phase B: 100% Full Raw Clip (with optional Freeze-Spotlight & Climax B&W Drop)
            val bwWindow = resolveClimaxBwWindowMs(item, project.sfxVolume)
            if (shouldFreeze) {
                // Segment A: [clipStart .. freezeOutStart]
                appendClipSegmentsWithBw(
                    out = segments,
                    slotIndex = idx,
                    item = item,
                    outputStartMs = clipStart,
                    outputEndMs = freezeOutStart,
                    srcClipStart = srcClipStart,
                    relStartMs = 0L,
                    relEndMs = freezeRelMs,
                    freezeSourceRelMs = freezeRelMs,
                    hasIntroHoldPrefix = introDur > 0L,
                    clipSpeed = clipSpeed,
                    bwWindow = bwWindow
                )
                // Segment B: Static FREEZE_HOLD [freezeOutStart .. freezeOutEnd] (never time-scaled)
                segments += RankingTimelineSegment(
                    segmentIndex = segments.size,
                    type = RankingSegmentType.FREEZE_HOLD,
                    slotIndex = idx,
                    item = item,
                    outputStartMs = freezeOutStart,
                    outputEndMs = freezeOutEnd,
                    sourceStartMs = srcClipStart + freezeRelMs,
                    sourceEndMs = srcClipStart + freezeRelMs,
                    clipElapsedStartMs = freezeRelMs,
                    freezeSourceRelMs = freezeRelMs,
                    hasIntroHoldPrefix = false,
                    isBwSegment = bwWindow != null && freezeRelMs in bwWindow
                )
                // Segment C: Remainder [freezeOutEnd .. phaseBEnd]
                val remOutDur = (clipOutputDur - freezeOutRelMs).coerceAtLeast(100L)
                appendClipSegmentsWithBw(
                    out = segments,
                    slotIndex = idx,
                    item = item,
                    outputStartMs = freezeOutEnd,
                    outputEndMs = freezeOutEnd + remOutDur,
                    srcClipStart = srcClipStart,
                    relStartMs = freezeRelMs,
                    relEndMs = clipSourceDur,
                    freezeSourceRelMs = -1L,
                    hasIntroHoldPrefix = false,
                    clipSpeed = clipSpeed,
                    bwWindow = bwWindow
                )
            } else {
                appendClipSegmentsWithBw(
                    out = segments,
                    slotIndex = idx,
                    item = item,
                    outputStartMs = clipStart,
                    outputEndMs = phaseBEnd,
                    srcClipStart = srcClipStart,
                    relStartMs = 0L,
                    relEndMs = clipSourceDur,
                    freezeSourceRelMs = -1L,
                    hasIntroHoldPrefix = introDur > 0L,
                    clipSpeed = clipSpeed,
                    bwWindow = bwWindow
                )
            }

            // Phase C: Post-Clip Funny Reaction Image (strictly after Phase B ends)
            if (phaseCDurMs > 0L) {
                segments += RankingTimelineSegment(
                    segmentIndex = segments.size,
                    type = RankingSegmentType.POST_CLIP_MEME,
                    slotIndex = idx,
                    item = item,
                    outputStartMs = phaseBEnd,
                    outputEndMs = slotEnd,
                    sourceStartMs = srcClipEnd,
                    sourceEndMs = srcClipEnd,
                    clipElapsedStartMs = clipSourceDur
                )
            }

            cursorMs = slotEnd
        }

        return RankingTimeline(
            teaserSegment = teaserSegment,
            slots = slots,
            segments = segments,
            totalDurationMs = cursorMs.coerceAtLeast(500L)
        )
    }

    fun scaleOutputDurationMs(sourceDurationMs: Long, clipPlaybackSpeed: Float): Long {
        val speed = clipPlaybackSpeed.coerceIn(1.0f, 1.08f)
        return if (speed <= 1.001f) {
            sourceDurationMs
        } else {
            kotlin.math.round(sourceDurationMs / speed.toDouble()).toLong().coerceAtLeast(300L)
        }
    }

    fun scaleOffsetMsForSpeed(sourceOffsetMs: Long, clipPlaybackSpeed: Float): Long {
        val speed = clipPlaybackSpeed.coerceIn(1.0f, 1.08f)
        val clamped = sourceOffsetMs.coerceAtLeast(0L)
        return if (speed <= 1.001f) {
            clamped
        } else {
            kotlin.math.round(clamped / speed.toDouble()).toLong().coerceAtLeast(0L)
        }
    }

    fun resolveFreezeLocalMs(item: RankingItem, sfxVolume: Float): Long {
        val clipDur = item.clipDurationMs
        val maxRel = (clipDur - 350L).coerceAtLeast(400L)
        val primarySfxSec = item.resolvedSfxEvents(sfxVolume).firstOrNull()?.offsetSec ?: item.sfxOffsetSec
        val targetFreezeRel = when {
            item.highlightBeatSec >= 0f -> (item.highlightBeatSec * 1000.0).toLong()
            primarySfxSec > 0f -> (primarySfxSec * 1000.0).toLong()
            else -> (clipDur * 0.58).toLong()
        }
        return targetFreezeRel.coerceIn(400L, maxRel)
    }

    fun totalDurationMs(project: RhymeProject): Long {
        if (project.mode != ProjectMode.RANKING) return 500L
        return build(project).totalDurationMs
    }

    fun isInTeaserFlash(timeline: RankingTimeline, relativeTimeMs: Long): Boolean {
        val t = timeline.teaserSegment ?: return false
        return relativeTimeMs >= t.outputStartMs && relativeTimeMs < t.outputEndMs
    }

    fun isInWhiteCardIntroPhase(
        slot: RankingSlot?,
        relativeTimeMs: Long,
        autoTeaserEnabled: Boolean = false
    ): Boolean {
        if (slot == null || !slot.hasWhiteIntroPhase) return false
        if (autoTeaserEnabled && slot.displayOrderIndex == 0) return false
        return relativeTimeMs >= slot.slotStartMs && relativeTimeMs < (slot.slotStartMs + slot.phaseADurationMs)
    }

    fun isInPhaseBClip(slot: RankingSlot?, relativeTimeMs: Long): Boolean {
        if (slot == null) return false
        return relativeTimeMs >= slot.clipStartMs && relativeTimeMs < slot.phaseBEndMs
    }

    fun isInPostClipMemePhase(slot: RankingSlot?, relativeTimeMs: Long): Boolean {
        if (slot == null || !slot.hasPostClipMemePhase) return false
        return relativeTimeMs >= slot.phaseBEndMs && relativeTimeMs < slot.slotEndMs
    }

    fun isInFreezeHold(slot: RankingSlot?, relativeTimeMs: Long): Boolean {
        if (slot == null || !slot.hasFreezeHold) return false
        return relativeTimeMs >= slot.freezeOutputStartMs && relativeTimeMs < slot.freezeOutputEndMs
    }

    fun resolveClimaxBwWindowMs(item: RankingItem, sfxVolume: Float = 0.75f): LongRange? {
        if (!item.climaxBwDrop || item.clipDurationMs < 500L) return null
        val clipDur = item.clipDurationMs
        val primarySfxSec = item.resolvedSfxEvents(sfxVolume).firstOrNull()?.offsetSec ?: item.sfxOffsetSec
        val anchorMs = when {
            item.highlightBeatSec >= 0f -> (item.highlightBeatSec * 1000.0).toLong()
            primarySfxSec > 0f -> (primarySfxSec * 1000.0).toLong()
            else -> (clipDur * 0.58).toLong()
        }.coerceIn(0L, (clipDur - 200L).coerceAtLeast(0L))
        val bwDurMs = (item.climaxBwDurationSec.coerceIn(0.2f, 2.5f) * 1000.0).toLong().coerceAtLeast(200L)
        val startMs = anchorMs.coerceIn(0L, (clipDur - 150L).coerceAtLeast(0L))
        val endMs = (startMs + bwDurMs).coerceAtMost(clipDur)
        return if (endMs > startMs) startMs..endMs else null
    }

    fun isInClimaxBwDrop(
        slot: RankingSlot?,
        relativeTimeMs: Long,
        sfxVolume: Float = 0.75f
    ): Boolean {
        if (slot == null || !slot.item.climaxBwDrop) return false
        if (relativeTimeMs < slot.clipStartMs || relativeTimeMs >= slot.phaseBEndMs) return false
        val window = resolveClimaxBwWindowMs(slot.item, sfxVolume) ?: return false
        val clipElapsed = mapOutputMsToSourceClipElapsedMs(slot, relativeTimeMs)
        return clipElapsed in window
    }

    private fun appendClipSegmentsWithBw(
        out: MutableList<RankingTimelineSegment>,
        slotIndex: Int,
        item: RankingItem,
        outputStartMs: Long,
        outputEndMs: Long,
        srcClipStart: Long,
        relStartMs: Long,
        relEndMs: Long,
        freezeSourceRelMs: Long,
        hasIntroHoldPrefix: Boolean,
        clipSpeed: Float,
        bwWindow: LongRange?
    ) {
        val totalSrc = (relEndMs - relStartMs).coerceAtLeast(1L)
        val totalOut = (outputEndMs - outputStartMs).coerceAtLeast(1L)
        if (bwWindow == null || relEndMs <= bwWindow.first || relStartMs >= bwWindow.last) {
            out += RankingTimelineSegment(
                segmentIndex = out.size,
                type = RankingSegmentType.VIDEO_CLIP,
                slotIndex = slotIndex,
                item = item,
                outputStartMs = outputStartMs,
                outputEndMs = outputEndMs,
                sourceStartMs = srcClipStart + relStartMs,
                sourceEndMs = srcClipStart + relEndMs,
                clipElapsedStartMs = relStartMs,
                freezeSourceRelMs = freezeSourceRelMs,
                hasIntroHoldPrefix = hasIntroHoldPrefix,
                isBwSegment = false
            )
            return
        }

        // Snap edges < 80ms so every clipped piece satisfies Media3 Transformer minimum clip duration
        var splitStart = bwWindow.first.coerceIn(relStartMs, relEndMs)
        var splitEnd = bwWindow.last.coerceIn(splitStart, relEndMs)
        if (splitStart - relStartMs in 1L until 80L) splitStart = relStartMs
        if (relEndMs - splitEnd in 1L until 80L) splitEnd = relEndMs
        if (splitEnd - splitStart < 80L) {
            out += RankingTimelineSegment(
                segmentIndex = out.size,
                type = RankingSegmentType.VIDEO_CLIP,
                slotIndex = slotIndex,
                item = item,
                outputStartMs = outputStartMs,
                outputEndMs = outputEndMs,
                sourceStartMs = srcClipStart + relStartMs,
                sourceEndMs = srcClipStart + relEndMs,
                clipElapsedStartMs = relStartMs,
                freezeSourceRelMs = freezeSourceRelMs,
                hasIntroHoldPrefix = hasIntroHoldPrefix,
                isBwSegment = false
            )
            return
        }

        var outCursor = outputStartMs
        var first = true
        fun pushPiece(pRelStart: Long, pRelEnd: Long, bw: Boolean, isLast: Boolean) {
            if (pRelEnd <= pRelStart) return
            val pieceOutEnd = if (isLast) {
                outputEndMs
            } else {
                val frac = (pRelEnd - pRelStart).toDouble() / totalSrc.toDouble()
                val est = outCursor + kotlin.math.round(totalOut * frac).toLong().coerceAtLeast(80L)
                est.coerceAtMost(outputEndMs - 80L).coerceAtLeast(outCursor + 80L)
            }
            out += RankingTimelineSegment(
                segmentIndex = out.size,
                type = RankingSegmentType.VIDEO_CLIP,
                slotIndex = slotIndex,
                item = item,
                outputStartMs = outCursor,
                outputEndMs = pieceOutEnd,
                sourceStartMs = srcClipStart + pRelStart,
                sourceEndMs = srcClipStart + pRelEnd,
                clipElapsedStartMs = pRelStart,
                freezeSourceRelMs = if (pRelEnd == freezeSourceRelMs) freezeSourceRelMs else -1L,
                hasIntroHoldPrefix = if (first) hasIntroHoldPrefix else false,
                isBwSegment = bw
            )
            outCursor = pieceOutEnd
            first = false
        }

        val hasPost = splitEnd < relEndMs
        if (splitStart > relStartMs) {
            pushPiece(relStartMs, splitStart, bw = false, isLast = false)
        }
        pushPiece(splitStart, splitEnd, bw = true, isLast = !hasPost)
        if (hasPost) {
            pushPiece(splitEnd, relEndMs, bw = false, isLast = true)
        }
    }

    fun mapOutputMsToSourceClipElapsedMs(slot: RankingSlot, outputMs: Long): Long {
        val speed = slot.clipPlaybackSpeed.coerceIn(1.0f, 1.08f)
        val outRel = when {
            !slot.hasFreezeHold -> (outputMs - slot.clipStartMs).coerceAtLeast(0L)
            outputMs < slot.freezeOutputStartMs -> (outputMs - slot.clipStartMs).coerceAtLeast(0L)
            outputMs < slot.freezeOutputEndMs -> return slot.freezeSourceRelMs
            else -> (outputMs - slot.clipStartMs - slot.freezeHoldDurationMs).coerceAtLeast(0L)
        }
        val mapped = if (speed <= 1.001f) {
            outRel
        } else {
            kotlin.math.round(outRel * speed.toDouble()).toLong()
        }
        return mapped.coerceIn(0L, slot.item.clipDurationMs)
    }

    fun isCardTakeoverClipWindow(
        item: RankingItem,
        displayOrderIndex: Int,
        clipElapsedMs: Long,
        isInFreeze: Boolean
    ): Boolean {
        if (isInFreeze || clipElapsedMs < 0L) return false
        if (displayOrderIndex == 0 && clipElapsedMs in 0L until 750L) {
            return true
        }
        if (item.rank == 1) {
            val clipDur = item.clipDurationMs.coerceAtLeast(500L)
            val climaxStartMs = if (item.highlightBeatSec >= 0f) {
                ((item.highlightBeatSec * 1000.0).toLong() - 650L)
                    .coerceIn(0L, (clipDur - 250L).coerceAtLeast(0L))
            } else {
                (clipDur * 0.48).toLong().coerceAtLeast(350L)
            }
            return clipElapsedMs >= climaxStartMs
        }
        return false
    }

    fun isCardTakeoverActive(
        project: RhymeProject,
        activeSlot: RankingSlot?,
        relativeTimeMs: Long
    ): Boolean {
        if (!project.cardTakeoverEnabled || activeSlot == null) return false
        if (relativeTimeMs < activeSlot.clipStartMs) return false
        if (RankingTimelineHelper.isInBlackFlash(activeSlot, relativeTimeMs)) return false
        val inFreeze = isInFreezeHold(activeSlot, relativeTimeMs)
        val clipElapsed = mapOutputMsToSourceClipElapsedMs(activeSlot, relativeTimeMs)
        return isCardTakeoverClipWindow(
            item = activeSlot.item,
            displayOrderIndex = activeSlot.displayOrderIndex,
            clipElapsedMs = clipElapsed,
            isInFreeze = inFreeze
        )
    }

    private fun selectFreezeSlotIndices(ordered: List<RankingItem>, seed: Int): Set<Int> {
        if (ordered.isEmpty()) return emptySet()
        val chosen = linkedSetOf<Int>()
        val num1Idx = ordered.indexOfFirst { it.rank == 1 }.takeIf { it >= 0 } ?: ordered.lastIndex
        chosen += num1Idx

        if (ordered.size >= 5) {
            val midCandidates = (1 until ordered.lastIndex).filter { it != num1Idx && ordered[it].clipDurationMs >= 1_100L }
            if (midCandidates.isNotEmpty()) {
                val impactPick = midCandidates.firstOrNull {
                    ordered[it].impactFx != RankingImpactFx.NONE || ordered[it].highlightBeatSec >= 0f
                }
                chosen += impactPick ?: midCandidates[seed % midCandidates.size]
            }
        }
        return chosen
    }
}
