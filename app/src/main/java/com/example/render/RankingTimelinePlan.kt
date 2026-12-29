package com.example.render

import com.example.model.CommentaryStyle
import com.example.model.ProjectMode
import com.example.model.RankingImpactFx
import com.example.model.RankingItem
import com.example.model.RhymeProject

enum class RankingSegmentType {
    TEASER_FLASH,
    VIDEO_CLIP,
    FREEZE_HOLD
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
    val hasIntroHoldPrefix: Boolean = false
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
 * Unified deterministic timeline disruptor planner shared identically across 60fps Compose Preview,
 * Media3 Transformer Export, and OfflineAudioPreMixer.
 *
 * Strictly backward-compatible: when [RhymeProject.autoTeaserEnabled] and
 * [RhymeProject.freezeSpotlightEnabled] are false, generates zero teasers/freeze holds and matches
 * V3.0–V3.4 slot timestamps millisecond-for-millisecond.
 */
object RankingTimelinePlan {

    const val TEASER_DURATION_MS = 850L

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

            val hasTts = !item.commentaryTtsPath.isNullOrBlank() && item.commentaryDurationMs > 0L
            val introDur = if (project.rankingCommentaryStyle == CommentaryStyle.INTRO_BEFORE_CLIP && hasTts) {
                item.commentaryDurationMs
            } else {
                0L
            }
            val clipStart = slotStart + introDur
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

            val slotEnd = clipStart + clipOutputDur + freezeHoldMs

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
                clipPlaybackSpeed = clipSpeed
            )
            slots += slot

            if (shouldFreeze) {
                // Segment A: [clipStart .. freezeOutStart]
                segments += RankingTimelineSegment(
                    segmentIndex = segments.size,
                    type = RankingSegmentType.VIDEO_CLIP,
                    slotIndex = idx,
                    item = item,
                    outputStartMs = clipStart,
                    outputEndMs = freezeOutStart,
                    sourceStartMs = srcClipStart,
                    sourceEndMs = srcClipStart + freezeRelMs,
                    clipElapsedStartMs = 0L,
                    freezeSourceRelMs = freezeRelMs,
                    hasIntroHoldPrefix = introDur > 0L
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
                    hasIntroHoldPrefix = false
                )
                // Segment C: Remainder [freezeOutEnd .. slotEnd]
                val remOutDur = (clipOutputDur - freezeOutRelMs).coerceAtLeast(100L)
                segments += RankingTimelineSegment(
                    segmentIndex = segments.size,
                    type = RankingSegmentType.VIDEO_CLIP,
                    slotIndex = idx,
                    item = item,
                    outputStartMs = freezeOutEnd,
                    outputEndMs = freezeOutEnd + remOutDur,
                    sourceStartMs = srcClipStart + freezeRelMs,
                    sourceEndMs = srcClipEnd,
                    clipElapsedStartMs = freezeRelMs,
                    freezeSourceRelMs = -1L,
                    hasIntroHoldPrefix = false
                )
            } else {
                segments += RankingTimelineSegment(
                    segmentIndex = segments.size,
                    type = RankingSegmentType.VIDEO_CLIP,
                    slotIndex = idx,
                    item = item,
                    outputStartMs = clipStart,
                    outputEndMs = slotEnd,
                    sourceStartMs = srcClipStart,
                    sourceEndMs = srcClipEnd,
                    clipElapsedStartMs = 0L,
                    freezeSourceRelMs = -1L,
                    hasIntroHoldPrefix = introDur > 0L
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

    fun isInFreezeHold(slot: RankingSlot?, relativeTimeMs: Long): Boolean {
        if (slot == null || !slot.hasFreezeHold) return false
        return relativeTimeMs >= slot.freezeOutputStartMs && relativeTimeMs < slot.freezeOutputEndMs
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
