package com.example.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.model.AspectRatioMode
import com.example.model.CardTheme
import com.example.model.CommentaryStyle
import com.example.model.PipCorner
import com.example.model.ProjectMode
import com.example.model.RankingFlashStyle
import com.example.model.RankingImpactFx
import com.example.model.RankingItem
import com.example.model.RankingOrder
import com.example.model.RankingStyle
import com.example.model.ReactionLayout
import com.example.model.RecapColorPreset
import com.example.model.RecapFraming
import com.example.model.RecapScene
import com.example.model.RhymeBucket
import com.example.model.RhymeCountSummary
import com.example.model.RhymeLine
import com.example.model.RhymeMode
import com.example.model.RhymePage
import com.example.model.RhymePopup
import com.example.model.RhymeProject
import com.example.model.RhymeToken
import com.example.model.RhymeVideoFilter
import com.example.parser.ColorSpanTextParser
import com.example.parser.EmojiRunSplitter
import com.example.parser.MovieRecapDurationFitter
import com.example.ui.theme.RhymeColors
import kotlin.math.roundToInt

data class RankingSlot(
    val displayOrderIndex: Int,
    val item: RankingItem,
    val flashStartMs: Long,
    val slotStartMs: Long,
    val clipStartMs: Long,
    val slotEndMs: Long,
    val freezeOutputStartMs: Long = -1L,
    val freezeOutputEndMs: Long = -1L,
    val freezeSourceRelMs: Long = -1L,
    val clipPlaybackSpeed: Float = 1.0f,
    val phaseADurationMs: Long = 0L,
    val phaseBEndMs: Long = slotEndMs,
    val phaseCDurationMs: Long = 0L
) {
    val hasIntroHold: Boolean get() = phaseADurationMs == 0L && clipStartMs > slotStartMs
    val hasFlash: Boolean get() = slotStartMs > flashStartMs
    val hasFreezeHold: Boolean get() = freezeOutputStartMs >= 0L && freezeOutputEndMs > freezeOutputStartMs
    val freezeHoldDurationMs: Long get() = if (hasFreezeHold) (freezeOutputEndMs - freezeOutputStartMs) else 0L
    val hasWhiteIntroPhase: Boolean get() = phaseADurationMs > 0L
    val hasPostClipMemePhase: Boolean get() = phaseCDurationMs > 0L
    val phaseCStartMs: Long get() = phaseBEndMs
}

object RankingTimelineHelper {

    fun orderedItems(project: RhymeProject): List<RankingItem> {
        return when (project.rankingOrder) {
            RankingOrder.TOP_DOWN -> project.rankingItems.sortedBy { it.rank }
            RankingOrder.COUNTDOWN -> project.rankingItems.sortedByDescending { it.rank }
            RankingOrder.CUSTOM_ORDER -> project.rankingItems // Preserve blind / custom array order
        }
    }

    fun buildTimeline(project: RhymeProject): List<RankingSlot> {
        return RankingTimelinePlan.build(project).slots
    }

    fun resolveActiveSlot(slots: List<RankingSlot>, relativeTimeMs: Long): RankingSlot? {
        if (slots.isEmpty()) return null
        return slots.firstOrNull { relativeTimeMs >= it.flashStartMs && relativeTimeMs < it.slotEndMs }
            ?: if (relativeTimeMs < slots.first().flashStartMs) slots.first() else slots.last()
    }

    fun isInBlackFlash(slot: RankingSlot?, relativeTimeMs: Long): Boolean {
        if (slot == null || !slot.hasFlash) return false
        return relativeTimeMs >= slot.flashStartMs && relativeTimeMs < slot.slotStartMs
    }

    fun isRankRevealed(slot: RankingSlot, relativeTimeMs: Long): Boolean {
        return relativeTimeMs >= slot.slotStartMs
    }

    data class RankingImpactTransform(
        val scale: Float = 1.0f,
        val translateXPx: Float = 0.0f,
        val translateYPx: Float = 0.0f,
        val rotationDeg: Float = 0.0f
    )

    fun computeImpactTransform(
        project: RhymeProject,
        slots: List<RankingSlot>,
        relativeTimeMs: Long,
        viewportWidthPx: Float = 1080f
    ): RankingImpactTransform {
        if (project.mode != ProjectMode.RANKING || slots.isEmpty()) return RankingImpactTransform()
        val activeSlot = resolveActiveSlot(slots, relativeTimeMs) ?: return RankingImpactTransform()
        if (relativeTimeMs < activeSlot.flashStartMs) return RankingImpactTransform()
        if (isInBlackFlash(activeSlot, relativeTimeMs)) return RankingImpactTransform()
        val fx = activeSlot.item.impactFx
        if (fx == RankingImpactFx.NONE) return RankingImpactTransform()

        val primaryOffsetSec = activeSlot.item.resolvedSfxEvents(project.sfxVolume).firstOrNull()?.offsetSec
            ?: activeSlot.item.sfxOffsetSec
        val offsetMs = (primaryOffsetSec * 1000.0).toLong().coerceIn(0L, activeSlot.item.clipDurationMs)
        val sourceClipElapsed = RankingTimelinePlan.mapOutputMsToSourceClipElapsedMs(activeSlot, relativeTimeMs)
        val elapsedSinceBeat = if (relativeTimeMs < activeSlot.clipStartMs) -1L else sourceClipElapsed - offsetMs
        return computeImpactTransformForOffset(
            fx = fx,
            elapsedMs = elapsedSinceBeat,
            viewportWidthPx = viewportWidthPx
        )
    }

    fun computeCombinedRankingTransform(
        project: RhymeProject,
        slots: List<RankingSlot>,
        relativeTimeMs: Long,
        viewportWidthPx: Float = 1080f
    ): RankingImpactTransform {
        val timeline = RankingTimelinePlan.build(project)
        val inTeaser = RankingTimelinePlan.isInTeaserFlash(timeline, relativeTimeMs)
        if (inTeaser) {
            return RankingImpactTransform(scale = 1.08f, translateXPx = 0f, translateYPx = 0f, rotationDeg = -1.5f)
        }
        val impact = computeImpactTransform(project, slots, relativeTimeMs, viewportWidthPx)
        val activeSlot = resolveActiveSlot(slots, relativeTimeMs)
        val inBlackFlash = isInBlackFlash(activeSlot, relativeTimeMs)
        if (activeSlot != null && (
                RankingTimelinePlan.isInWhiteCardIntroPhase(activeSlot, relativeTimeMs, project.autoTeaserEnabled) ||
                RankingTimelinePlan.isInPostClipMemePhase(activeSlot, relativeTimeMs)
            )
        ) {
            return RankingImpactTransform()
        }
        val climaxBwWindow = if (!inBlackFlash &&
            activeSlot != null &&
            RankingTimelinePlan.isInClimaxBwDrop(activeSlot, relativeTimeMs, project.sfxVolume)
        ) {
            RankingTimelinePlan.resolveClimaxBwWindowMs(activeSlot.item, project.sfxVolume)
        } else {
            null
        }
        val climaxBwClipElapsed = if (climaxBwWindow != null && activeSlot != null) {
            RankingTimelinePlan.mapOutputMsToSourceClipElapsedMs(activeSlot, relativeTimeMs)
        } else {
            0L
        }
        val climaxBwShake = if (climaxBwWindow != null) {
            computeClimaxBwMicroShake(
                elapsedInBwMs = (climaxBwClipElapsed - climaxBwWindow.first).coerceAtLeast(0L),
                viewportWidthPx = viewportWidthPx
            )
        } else {
            RankingImpactTransform()
        }
        val climaxBwZoom = if (climaxBwWindow != null) {
            val bwDur = (climaxBwWindow.last - climaxBwWindow.first).coerceAtLeast(1L).toFloat()
            val bwProg = ((climaxBwClipElapsed - climaxBwWindow.first).toFloat() / bwDur).coerceIn(0f, 1f)
            1.0f + 0.07f * bwProg
        } else {
            1.0f
        }

        val v35Visual = project.autoTeaserEnabled || project.freezeSpotlightEnabled ||
            project.cardTakeoverEnabled || project.hostRoamingEnabled || project.viewportTexture != ViewportTexture.NONE
        if ((!project.heavyEditPolish && !v35Visual) || project.mode != ProjectMode.RANKING || slots.isEmpty()) {
            return RankingImpactTransform(
                scale = impact.scale * climaxBwZoom,
                translateXPx = impact.translateXPx + climaxBwShake.translateXPx,
                translateYPx = impact.translateYPx + climaxBwShake.translateYPx,
                rotationDeg = impact.rotationDeg + climaxBwShake.rotationDeg
            )
        }
        if (activeSlot == null || inBlackFlash) return impact
        val episode = RankingHostChoreographer.planEpisode(project, slots)
        val clipChoreo = episode.clips.getOrNull(activeSlot.displayOrderIndex) ?: return impact
        val sourceElapsed = if (relativeTimeMs < activeSlot.clipStartMs) {
            -1L
        } else {
            RankingTimelinePlan.mapOutputMsToSourceClipElapsedMs(activeSlot, relativeTimeMs)
        }
        val cam = if (project.heavyEditPolish || v35Visual) {
            RankingHostChoreographer.computeHeavyEditClipTransform(
                profile = clipChoreo.cameraMotion,
                clipElapsedMs = sourceElapsed,
                clipDurationMs = activeSlot.item.clipDurationMs,
                highlightBeatOffsetMs = clipChoreo.highlightBeatOffsetMs,
                viewportWidthPx = viewportWidthPx,
                v35Overdrive = v35Visual,
                cutTransition = clipChoreo.cutTransition,
                slotIndex = activeSlot.displayOrderIndex,
                hasTeaser = timeline.teaserSegment != null
            )
        } else {
            HeavyEditCameraTransform()
        }
        // Subtle zoom-focus pull during FREEZE_HOLD & subtle floating comic card margins on Takeover
        val freezeBoost = if (RankingTimelinePlan.isInFreezeHold(activeSlot, relativeTimeMs)) 1.08f else 1.0f
        val takeover = !project.cleanMinimalFrame && RankingTimelinePlan.isCardTakeoverActive(project, activeSlot, relativeTimeMs)
        val takeoverScale = if (takeover) 0.86f else 1.0f
        val takeoverTilt = if (takeover) {
            if (activeSlot.displayOrderIndex % 2 == 0) -2.2f else 2.2f
        } else 0f
        return RankingImpactTransform(
            scale = impact.scale * cam.scale * freezeBoost * takeoverScale * climaxBwZoom,
            translateXPx = impact.translateXPx + cam.translateXPx + climaxBwShake.translateXPx,
            translateYPx = impact.translateYPx + cam.translateYPx + climaxBwShake.translateYPx,
            rotationDeg = cam.rotationDeg + takeoverTilt + climaxBwShake.rotationDeg
        )
    }

    fun computeClimaxBwMicroShake(
        elapsedInBwMs: Long,
        viewportWidthPx: Float = 1080f
    ): RankingImpactTransform {
        if (elapsedInBwMs !in 0L until 260L) return RankingImpactTransform()
        val p = (elapsedInBwMs / 260f).coerceIn(0f, 1f)
        val damp = (1f - p) * (1f - p)
        val scale = (viewportWidthPx / 1080f).coerceAtLeast(0.1f)
        val amp = 10f * scale * damp
        val tx = (amp * kotlin.math.sin(p * Math.PI * 5.0)).toFloat()
        val ty = (amp * 0.7f * kotlin.math.cos(p * Math.PI * 4.0)).toFloat()
        val rot = 1.6f * damp * kotlin.math.sin(p * Math.PI * 4.0).toFloat()
        return RankingImpactTransform(translateXPx = tx, translateYPx = ty, rotationDeg = rot)
    }

    fun computeImpactTransformForOffset(
        fx: RankingImpactFx,
        elapsedMs: Long,
        viewportWidthPx: Float = 1080f
    ): RankingImpactTransform {
        if (fx == RankingImpactFx.NONE || elapsedMs < 0L || elapsedMs >= 160L) {
            return RankingImpactTransform()
        }
        val progress = (elapsedMs / 160f).coerceIn(0f, 1f)
        return when (fx) {
            RankingImpactFx.NONE -> RankingImpactTransform()
            RankingImpactFx.ZOOM_PUNCH -> {
                val bell = if (progress < 0.28f) {
                    val u = progress / 0.28f
                    1f - (1f - u) * (1f - u)
                } else {
                    val u = (progress - 0.28f) / 0.72f
                    val inv = 1f - u
                    inv * inv
                }
                RankingImpactTransform(scale = 1.0f + 0.06f * bell.coerceIn(0f, 1f))
            }
            RankingImpactFx.MICRO_SHAKE -> {
                val widthScale = (viewportWidthPx / 1080f).coerceAtLeast(0.1f)
                val damp = 1.0f - progress
                val maxAmpPx = 8f * widthScale * damp
                val tx = (maxAmpPx * kotlin.math.sin(progress * Math.PI * 4.0)).toFloat()
                val ty = (maxAmpPx * 0.65f * kotlin.math.cos(progress * Math.PI * 3.0)).toFloat()
                RankingImpactTransform(translateXPx = tx, translateYPx = ty)
            }
        }
    }
}

object RankingLayoutHelper {

    const val RANKING_TOP_BAR_HEIGHT = 350f
    const val RANKING_CLEAN_TOP_BAR_HEIGHT = 340f

    fun computeTopBarHeight(
        width: Int,
        height: Int,
        cleanMinimalFrame: Boolean = false
    ): Float {
        val scale = width / 1080f
        val baseH = if (cleanMinimalFrame) RANKING_CLEAN_TOP_BAR_HEIGHT else RANKING_TOP_BAR_HEIGHT
        return (baseH * scale).coerceAtMost(height * 0.22f)
    }

    fun computeVideoViewportRect(
        width: Int,
        height: Int,
        cleanMinimalFrame: Boolean = false
    ): RectF {
        val top = computeTopBarHeight(width, height, cleanMinimalFrame)
        return RectF(0f, top, width.toFloat(), height.toFloat())
    }

    data class SideListGeometry(
        val listX: Float,
        val listTop: Float,
        val listBottom: Float,
        val rowSpacing: Float,
        val numberTextSize: Float,
        val labelTextSize: Float,
        val maxSideListInkBottomY: Float,
        val centerPopCenterY: Float,
        val centerPopMaxWidth: Float,
        val centerPopCenterX: Float = 0f
    )

    fun computeSideListGeometry(
        totalSlots: Int,
        width: Int,
        height: Int,
        hostMascotEnabled: Boolean = false,
        cleanMinimalFrame: Boolean = false
    ): SideListGeometry {
        val safeSlots = totalSlots.coerceIn(1, 10)
        val scale = width / 1080f
        val listX = width * 0.055f
        // Reference clean layout lowers 1..N list to 33%..68% to open an unobstructed upper-center band for clip_caption
        val listTop = if (cleanMinimalFrame) height * 0.33f else 382f * scale
        val listBottom = if (cleanMinimalFrame) height * 0.68f else 1040f * scale
        val rowSpacing = if (cleanMinimalFrame) {
            ((listBottom - listTop) / safeSlots.toFloat()).coerceIn(64f * scale, 136f * scale)
        } else {
            ((listBottom - listTop) / safeSlots.toFloat()).coerceIn(60f * scale, 126f * scale)
        }
        val numberTextSize = (rowSpacing * 0.42f).coerceIn(26f * scale, if (cleanMinimalFrame) 46f * scale else 44f * scale)
        val labelTextSize = (rowSpacing * 0.37f).coerceIn(22f * scale, if (cleanMinimalFrame) 42f * scale else 40f * scale)
        val lastYCenter = listTop + (safeSlots - 1) * rowSpacing + rowSpacing * 0.45f
        val maxTwoLineBottom = lastYCenter - (labelTextSize * 1.05f * 0.35f) + (labelTextSize * 1.08f) + labelTextSize * 0.30f
        return SideListGeometry(
            listX = listX,
            listTop = listTop,
            listBottom = listBottom,
            rowSpacing = rowSpacing,
            numberTextSize = numberTextSize,
            labelTextSize = labelTextSize,
            maxSideListInkBottomY = maxTwoLineBottom,
            centerPopCenterY = if (hostMascotEnabled) height * 0.59f else height * 0.65f,
            centerPopMaxWidth = if (hostMascotEnabled) {
                (width * 0.66f).coerceAtLeast(180f)
            } else {
                (width - 160f * scale).coerceAtLeast(200f)
            },
            centerPopCenterX = if (hostMascotEnabled) width * 0.59f else width / 2f
        )
    }
}

object ReactionLayoutHelper {

    data class NormalizedRect(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float
    )

    fun computePipNormalizedRect(corner: PipCorner, pipScale: Float): NormalizedRect {
        val w = pipScale.coerceIn(0.25f, 0.45f)
        val h = w * 0.72f
        val marginX = 0.045f
        val marginTop = 0.135f
        val marginBottom = 0.075f
        val left = when (corner) {
            PipCorner.TOP_LEFT, PipCorner.BOTTOM_LEFT -> marginX
            PipCorner.TOP_RIGHT, PipCorner.BOTTOM_RIGHT -> 1f - marginX - w
        }
        val top = when (corner) {
            PipCorner.TOP_LEFT, PipCorner.TOP_RIGHT -> marginTop
            PipCorner.BOTTOM_LEFT, PipCorner.BOTTOM_RIGHT -> 1f - marginBottom - h
        }
        return NormalizedRect(left, top, left + w, top + h)
    }
}

object RhymeCheckLayoutHelper {

    const val REF_WIDTH = 1080f
    const val REF_HEIGHT = 1920f
    const val LAYER_2_HEIGHT_PX = 240f
    const val MIN_SPLIT_RATIO = 0.48f
    const val MAX_SPLIT_RATIO = 0.56f

    data class LayerBounds(
        val width: Float,
        val height: Float,
        val scale: Float,
        val layer1Top: Float,
        val layer1Bottom: Float,
        val layer2Top: Float,
        val layer2Bottom: Float,
        val layer3Top: Float,
        val layer3Bottom: Float
    ) {
        val layer1Fraction: Float get() = (layer1Bottom / height).coerceIn(0.45f, 0.58f)
        val layer2Fraction: Float get() = ((layer2Bottom - layer2Top) / height).coerceIn(0.05f, 0.25f)
        val layer3TopFraction: Float get() = (layer3Top / height).coerceIn(0.55f, 0.75f)
        val layer3Fraction: Float get() = ((layer3Bottom - layer3Top) / height).coerceIn(0.25f, 0.50f)
    }

    fun computeBounds(splitRatio: Float, width: Int, height: Int): LayerBounds {
        val safeW = width.coerceAtLeast(1).toFloat()
        val safeH = height.coerceAtLeast(1).toFloat()
        val scale = safeW / REF_WIDTH
        val bandH = (LAYER_2_HEIGHT_PX * scale).coerceAtMost(safeH * 0.20f)
        val minVideoH = safeH * 0.315f // Preserves 16:9 FlipTop/MV framing without crushing faces
        val maxLayer1Bottom = (safeH - bandH - minVideoH).coerceAtLeast(safeH * 0.45f)
        val clampedRatio = splitRatio.coerceIn(MIN_SPLIT_RATIO, MAX_SPLIT_RATIO)
        val layer1Bottom = (safeH * clampedRatio).coerceIn(safeH * MIN_SPLIT_RATIO, maxLayer1Bottom)
        val layer2Top = layer1Bottom
        val layer2Bottom = (layer2Top + bandH).coerceAtMost(safeH - minVideoH)
        return LayerBounds(
            width = safeW,
            height = safeH,
            scale = scale,
            layer1Top = 0f,
            layer1Bottom = layer1Bottom,
            layer2Top = layer2Top,
            layer2Bottom = layer2Bottom,
            layer3Top = layer2Bottom,
            layer3Bottom = safeH
        )
    }

    fun computeNormalized(splitRatio: Float): LayerBounds =
        computeBounds(splitRatio, REF_WIDTH.toInt(), REF_HEIGHT.toInt())

    fun computeHaymakerPunchFactor(project: RhymeProject, relativeTimeMs: Long): Float {
        if (project.mode != ProjectMode.RHYME_CHECK) return 1.0f
        val introOffsetMs = if (!project.optionalIntroTtsPath.isNullOrBlank() && project.optionalIntroDurationMs > 0L) {
            project.optionalIntroDurationMs
        } else {
            0L
        }
        val lyricTimeMs = (relativeTimeMs - introOffsetMs).coerceAtLeast(0L)
        for (page in project.pages) {
            for (line in page.lines) {
                if (line.isHaymaker && lyricTimeMs >= line.startMs && lyricTimeMs < line.endMs) {
                    val dur = (line.endMs - line.startMs).coerceAtLeast(1L).toFloat()
                    val progress = ((lyricTimeMs - line.startMs).toFloat() / dur).coerceIn(0f, 1f)
                    val bell = if (progress < 0.28f) {
                        val u = progress / 0.28f
                        1f - (1f - u) * (1f - u)
                    } else {
                        val u = (progress - 0.28f) / 0.72f
                        val inv = 1f - u
                        inv * inv
                    }
                    return 1f + 0.07f * bell.coerceIn(0f, 1f)
                }
            }
        }
        return 1.0f
    }

    fun computeHaymakerShake(
        project: RhymeProject,
        relativeTimeMs: Long,
        viewportWidthPx: Float = REF_WIDTH
    ): Pair<Float, Float> {
        if (project.mode != ProjectMode.RHYME_CHECK || !project.haymakerShake) return 0f to 0f
        val introOffsetMs = if (!project.optionalIntroTtsPath.isNullOrBlank() && project.optionalIntroDurationMs > 0L) {
            project.optionalIntroDurationMs
        } else {
            0L
        }
        val lyricTimeMs = (relativeTimeMs - introOffsetMs).coerceAtLeast(0L)
        for (page in project.pages) {
            for (line in page.lines) {
                if (line.isHaymaker && lyricTimeMs >= line.startMs && lyricTimeMs < line.endMs) {
                    val elapsed = lyricTimeMs - line.startMs
                    if (elapsed in 0L until 120L) {
                        val progress = (elapsed / 120f).coerceIn(0f, 1f)
                        val widthScale = (viewportWidthPx / REF_WIDTH).coerceAtLeast(0.1f)
                        val damp = 1f - progress
                        val maxAmpPx = 7f * widthScale * damp
                        val tx = (maxAmpPx * kotlin.math.sin(progress * Math.PI * 4.0)).toFloat()
                        val ty = (maxAmpPx * 0.65f * kotlin.math.cos(progress * Math.PI * 3.0)).toFloat()
                        return tx to ty
                    }
                    return 0f to 0f
                }
            }
        }
        return 0f to 0f
    }

    fun computePillPopScale(dtSec: Float): Float {
        if (dtSec < 0f || dtSec > 0.16f) return 1.0f
        return if (dtSec <= 0.08f) {
            val u = (dtSec / 0.08f).coerceIn(0f, 1f)
            val ease = 1f - (1f - u) * (1f - u)
            0.92f + (1.06f - 0.92f) * ease
        } else {
            val u = ((dtSec - 0.08f) / 0.08f).coerceIn(0f, 1f)
            val ease = u * u * (3f - 2f * u)
            1.06f + (1.00f - 1.06f) * ease
        }
    }

    fun computePillGlowAlpha(dtSec: Float): Float {
        if (dtSec < 0f || dtSec >= 0.28f) return 0f
        return if (dtSec <= 0.05f) {
            0.45f * (dtSec / 0.05f)
        } else {
            val u = ((dtSec - 0.05f) / 0.23f).coerceIn(0f, 1f)
            0.45f * (1f - u) * (1f - u)
        }
    }

    fun computeLineFocusAlpha(
        lyricTimeMs: Long,
        lineStartMs: Long,
        lineEndMs: Long,
        isActiveLine: Boolean
    ): Float {
        if (isActiveLine) return 1.0f
        if (lyricTimeMs < lineStartMs) return 0.88f
        val elapsedMs = (lyricTimeMs - lineEndMs).coerceIn(0L, 180L)
        val p = elapsedMs / 180f
        val ease = p * p * (3f - 2f * p)
        return (1.0f - (1.0f - 0.58f) * ease).coerceIn(0.58f, 1.0f)
    }

    data class HaymakerEdgeGlow(val colorArgb: Int, val alpha: Float)

    fun computeHaymakerEdgeGlow(
        project: RhymeProject,
        relativeTimeMs: Long
    ): HaymakerEdgeGlow? {
        if (project.mode != ProjectMode.RHYME_CHECK) return null
        val introOffsetMs = if (!project.optionalIntroTtsPath.isNullOrBlank() && project.optionalIntroDurationMs > 0L) {
            project.optionalIntroDurationMs
        } else {
            0L
        }
        val lyricTimeMs = (relativeTimeMs - introOffsetMs).coerceAtLeast(0L)
        var bestElapsed = Long.MAX_VALUE
        for (page in project.pages) {
            for (line in page.lines) {
                if (!line.isHaymaker) continue
                val impactMs = line.tokens
                    .lastOrNull { it.groupIndex != null && !it.isWhitespace && it.triggerMs >= 0L }
                    ?.triggerMs ?: line.startMs
                if (lyricTimeMs >= impactMs) {
                    val elapsed = lyricTimeMs - impactMs
                    if (elapsed in 0L..450L && elapsed < bestElapsed) {
                        bestElapsed = elapsed
                    }
                }
            }
        }
        if (bestElapsed == Long.MAX_VALUE) return null
        val progress = (bestElapsed / 450f).coerceIn(0f, 1f)
        val intensity = if (progress < 0.125f) {
            progress / 0.125f
        } else {
            val decay = ((progress - 0.125f) / 0.875f).coerceIn(0f, 1f)
            (1f - decay) * (1f - decay)
        }.coerceIn(0f, 1f)
        if (intensity <= 0.005f) return null

        val gold = 0xFFFACC15.toInt()
        val crimson = 0xFFDC2626.toInt()
        val r0 = (gold ushr 16) and 0xFF
        val g0 = (gold ushr 8) and 0xFF
        val b0 = gold and 0xFF
        val r1 = (crimson ushr 16) and 0xFF
        val g1 = (crimson ushr 8) and 0xFF
        val b1 = crimson and 0xFF
        val r = (r0 + ((r1 - r0) * progress)).roundToInt().coerceIn(0, 255)
        val g = (g0 + ((g1 - g0) * progress)).roundToInt().coerceIn(0, 255)
        val b = (b0 + ((b1 - b0) * progress)).roundToInt().coerceIn(0, 255)
        val blendedColor = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        return HaymakerEdgeGlow(colorArgb = blendedColor, alpha = intensity)
    }
}

data class RhymeWordUnit(
    val fullWord: String,
    val isWhitespace: Boolean,
    val tokens: List<RhymeToken>,
    val tokenCharStarts: IntArray,
    val tokenCharEnds: IntArray
)

object RhymeWordUnitBuilder {

    fun buildAtomicWordUnits(tokens: List<RhymeToken>): List<RhymeWordUnit> {
        if (tokens.isEmpty()) return emptyList()
        val result = mutableListOf<RhymeWordUnit>()
        val pendingWordTokens = mutableListOf<RhymeToken>()

        fun flushWord() {
            if (pendingWordTokens.isEmpty()) return
            val sb = StringBuilder()
            val starts = IntArray(pendingWordTokens.size)
            val ends = IntArray(pendingWordTokens.size)
            for (i in pendingWordTokens.indices) {
                starts[i] = sb.length
                sb.append(pendingWordTokens[i].text)
                ends[i] = sb.length
            }
            result += RhymeWordUnit(
                fullWord = sb.toString(),
                isWhitespace = false,
                tokens = pendingWordTokens.toList(),
                tokenCharStarts = starts,
                tokenCharEnds = ends
            )
            pendingWordTokens.clear()
        }

        fun emitWhitespaceIfNeeded() {
            if (result.isNotEmpty() && !result.last().isWhitespace) {
                result += RhymeWordUnit(
                    fullWord = " ",
                    isWhitespace = true,
                    tokens = emptyList(),
                    tokenCharStarts = IntArray(0),
                    tokenCharEnds = IntArray(0)
                )
            }
        }

        for (tok in tokens) {
            if (tok.isWhitespace || tok.text.all { it.isWhitespace() }) {
                flushWord()
                emitWhitespaceIfNeeded()
                continue
            }
            if (!tok.text.any { it.isWhitespace() }) {
                pendingWordTokens += tok
                continue
            }
            var i = 0
            val txt = tok.text
            while (i < txt.length) {
                if (txt[i].isWhitespace()) {
                    while (i < txt.length && txt[i].isWhitespace()) i++
                    flushWord()
                    emitWhitespaceIfNeeded()
                } else {
                    var j = i + 1
                    while (j < txt.length && !txt[j].isWhitespace()) j++
                    pendingWordTokens += tok.copy(text = txt.substring(i, j))
                    i = j
                }
            }
        }
        flushWord()
        return result
    }

    internal data class MeasuredTokenSpan(
        val token: RhymeToken,
        val charStart: Int,
        val charEnd: Int,
        val textStartOffsetX: Float,
        val textWidth: Float,
        val pillLeftOffsetX: Float,
        val pillRightOffsetX: Float,
        val isPill: Boolean,
        val isStrokedPill: Boolean,
        val strokeHalfPx: Float
    )

    internal data class MeasuredWordUnit(
        val source: RhymeWordUnit,
        val totalAdvanceWidth: Float,
        val hasAnyPill: Boolean,
        val spans: List<MeasuredTokenSpan>
    )

    internal fun measureWordUnit(
        word: RhymeWordUnit,
        paint: Paint,
        scale: Float,
        padH: Float,
        spaceWidthPx: Float
    ): MeasuredWordUnit {
        if (word.isWhitespace) {
            return MeasuredWordUnit(
                source = word,
                totalAdvanceWidth = spaceWidthPx,
                hasAnyPill = false,
                spans = emptyList()
            )
        }
        val hasAnyPill = word.tokens.any { it.groupIndex != null && it.bucket != RhymeBucket.HOLORIME }
        if (!hasAnyPill) {
            val fullW = paint.measureText(word.fullWord)
            val spans = word.tokens.indices.map { tIdx ->
                val cStart = word.tokenCharStarts[tIdx]
                val cEnd = word.tokenCharEnds[tIdx]
                val x0 = if (cStart == 0) 0f else paint.measureText(word.fullWord, 0, cStart)
                val x1 = paint.measureText(word.fullWord, 0, cEnd)
                MeasuredTokenSpan(
                    token = word.tokens[tIdx],
                    charStart = cStart,
                    charEnd = cEnd,
                    textStartOffsetX = x0,
                    textWidth = (x1 - x0).coerceAtLeast(0f),
                    pillLeftOffsetX = x0,
                    pillRightOffsetX = x1,
                    isPill = false,
                    isStrokedPill = false,
                    strokeHalfPx = 0f
                )
            }
            return MeasuredWordUnit(
                source = word,
                totalAdvanceWidth = fullW,
                hasAnyPill = false,
                spans = spans
            )
        }

        val strokeWidthPx = (2.4f * scale).coerceAtLeast(1.0f)
        val strokeHalf = strokeWidthPx * 0.5f
        val outerWordMargin = (0.5f * scale).coerceAtLeast(0.25f)
        val intraTagGap = (2.5f * scale).coerceAtLeast(1.0f)
        val solidSeamGap = (2.0f * scale).coerceAtLeast(0.8f)
        val outlineSeamGap = (2.8f * scale).coerceAtLeast(1.2f)
        val seamInnerPad = (padH * 0.36f).coerceAtLeast(1.2f * scale)
        val adjacentUntaggedInnerPad = (padH * 0.85f).coerceAtLeast(2.0f * scale)

        val spans = ArrayList<MeasuredTokenSpan>(word.tokens.size)
        var x = 0f
        for (tIdx in word.tokens.indices) {
            val tok = word.tokens[tIdx]
            val tokW = paint.measureText(tok.text)
            val isPill = tok.groupIndex != null && tok.bucket != RhymeBucket.HOLORIME
            val prevTok = if (tIdx > 0) word.tokens[tIdx - 1] else null
            val nextTok = if (tIdx < word.tokens.lastIndex) word.tokens[tIdx + 1] else null
            val nextIsPill = nextTok != null && nextTok.groupIndex != null && nextTok.bucket != RhymeBucket.HOLORIME
            val prevIsPill = prevTok != null && prevTok.groupIndex != null && prevTok.bucket != RhymeBucket.HOLORIME

            if (!isPill) {
                val textX = x
                x += tokW
                if (nextIsPill) {
                    x += intraTagGap
                }
                spans += MeasuredTokenSpan(
                    token = tok,
                    charStart = word.tokenCharStarts[tIdx],
                    charEnd = word.tokenCharEnds[tIdx],
                    textStartOffsetX = textX,
                    textWidth = tokW,
                    pillLeftOffsetX = textX,
                    pillRightOffsetX = textX + tokW,
                    isPill = false,
                    isStrokedPill = false,
                    strokeHalfPx = 0f
                )
            } else {
                val isStroked = tok.bucket == RhymeBucket.SLANT || tok.bucket == RhymeBucket.CALLBACK
                val myStrokeHalf = if (isStroked) strokeHalf else 0f
                val startEdgeMargin = if (tIdx == 0) outerWordMargin else 0f
                val pillLeft = x + startEdgeMargin + myStrokeHalf
                val innerPadL = when {
                    prevIsPill -> seamInnerPad
                    prevTok != null -> adjacentUntaggedInnerPad
                    else -> padH
                }
                val innerPadR = when {
                    nextIsPill -> seamInnerPad
                    nextTok != null -> adjacentUntaggedInnerPad
                    else -> padH
                }
                val textX = pillLeft + innerPadL
                val pillRight = textX + tokW + innerPadR
                val pillOuterRight = pillRight + myStrokeHalf
                x = when {
                    nextIsPill -> {
                        val isOutlineSeam = tok.bucket != RhymeBucket.EXACT || nextTok!!.bucket != RhymeBucket.EXACT
                        pillOuterRight + if (isOutlineSeam) outlineSeamGap else solidSeamGap
                    }
                    nextTok != null -> pillOuterRight + intraTagGap
                    else -> pillOuterRight + outerWordMargin
                }
                spans += MeasuredTokenSpan(
                    token = tok,
                    charStart = word.tokenCharStarts[tIdx],
                    charEnd = word.tokenCharEnds[tIdx],
                    textStartOffsetX = textX,
                    textWidth = tokW,
                    pillLeftOffsetX = pillLeft,
                    pillRightOffsetX = pillRight,
                    isPill = true,
                    isStrokedPill = isStroked,
                    strokeHalfPx = myStrokeHalf
                )
            }
        }
        return MeasuredWordUnit(
            source = word,
            totalAdvanceWidth = x,
            hasAnyPill = true,
            spans = spans
        )
    }
}

/**
 * Single shared WYSIWYG Canvas renderer used identically by:
 * 1) The 60fps Jetpack Compose preview Canvas overlay
 * 2) Media3 Transformer's hardware CanvasOverlay during MP4 export
 *
 * Supports all 4 ViralCut Studio modes:
 * - [ProjectMode.RHYME_CHECK]
 * - [ProjectMode.MOVIE_RECAP]
 * - [ProjectMode.RANKING]
 * - [ProjectMode.REACTION]
 */
class ViralCutCanvasDrawer(context: Context) {

    private val appContext: Context = context.applicationContext

    private val spaceGroteskBold: Typeface =
        Typeface.create(
            ResourcesCompat.getFont(context, R.font.space_grotesk) ?: Typeface.DEFAULT_BOLD,
            Typeface.BOLD
        )

    private val plusJakartaMedium: Typeface =
        Typeface.create(
            ResourcesCompat.getFont(context, R.font.plus_jakarta_sans) ?: Typeface.DEFAULT,
            Typeface.NORMAL
        )

    private val plusJakartaBold: Typeface =
        Typeface.create(
            ResourcesCompat.getFont(context, R.font.plus_jakarta_sans) ?: Typeface.DEFAULT_BOLD,
            Typeface.BOLD
        )

    private val jetBrainsMonoBold: Typeface =
        Typeface.create(
            ResourcesCompat.getFont(context, R.font.jetbrains_mono) ?: Typeface.MONOSPACE,
            Typeface.BOLD
        )

    private val archivoBlack: Typeface =
        ResourcesCompat.getFont(context, R.font.archivo_black) ?: Typeface.DEFAULT_BOLD

    private val montserratBold: Typeface =
        Typeface.create(
            ResourcesCompat.getFont(context, R.font.montserrat) ?: Typeface.DEFAULT_BOLD,
            Typeface.BOLD
        )

    private val rankingHostDrawer = RankingHostDrawer(spaceGroteskBold)
    private val rankingHeavyFxDrawer = RankingHeavyFxDrawer(archivoBlack)
    private val rankingV36FxDrawer = RankingV36FxDrawer(
        displayBoldTypeface = archivoBlack,
        captionBoldTypeface = archivoBlack,
        watermarkBoldTypeface = montserratBold
    )
    @Volatile
    private var predecodedMemeBitmaps: Map<String, Bitmap> = emptyMap()
    private val emptyRankFallbackPalette = intArrayOf(
        0xFFEF4444.toInt(),
        0xFFFACC15.toInt(),
        0xFF38BDF8.toInt(),
        0xFF4ADE80.toInt(),
        0xFFC084FC.toInt(),
        0xFFFB923C.toInt()
    )

    fun setPredecodedMemeBitmaps(bitmaps: Map<String, Bitmap>) {
        predecodedMemeBitmaps = bitmaps
    }

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val cardBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val pillBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val pillBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val emceePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val watermarkPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val lyricPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val lyricHighlightInkPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val markerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val underlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val activeAccentBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val progressAccentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val emptyHintPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val emojiPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val popupBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val popupBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val popupTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val popupSubPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val popupBitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val scoreboardBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val scoreboardBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val scoreboardLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val scoreboardNumberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { fontFeatureSettings = "tnum" }
    private val scoreboardTotalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { fontFeatureSettings = "tnum" }
    private val pillGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val haymakerBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val haymakerBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val haymakerGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val haymakerEdgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val eqBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val eqGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val countdownTrackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val countdownFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val layer3VignettePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val vinylDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val ambientHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val slantStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val callbackStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val callbackBadgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val holorimeBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val callbackBadgePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val schemeRailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val schemePillBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val schemeBadgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val legendTextPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val legendGlyphPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rhymeArcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val bannerSheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val grainPaint: Paint by lazy {
        val size = 128
        val pixels = IntArray(size * size)
        var seed = 0x51A7F00D
        for (i in pixels.indices) {
            seed = seed * 1664525 + 1013904223
            val luma = (seed ushr 24) and 0xFF
            pixels[i] = (0xFF shl 24) or (luma shl 16) or (luma shl 8) or luma
        }
        val tile = Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
        Paint().apply {
            shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            alpha = 9 // ~3.5% opacity static 35mm grain
            isFilterBitmap = false
        }
    }
    private val clearPaint = Paint().apply {
        xfermode = android.graphics.PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    }

    private var cachedVignetteKey: String = ""
    private var cachedHaloKey: String = ""
    private var cachedSheenWidth: Float = -1f
    private var cachedCallbackDashScale: Float = -1f

    private val cardRect = RectF()
    private val pillRect = RectF()
    private val markerRect = RectF()
    private val callbackBadgeRect = RectF()
    private val pillGlowRect = RectF()
    private val popupCardRect = RectF()
    private val popupThumbRect = RectF()
    private val popupSrcRect = Rect()
    private val trackRect = RectF()
    private val scoreboardRect = RectF()
    private val haymakerRect = RectF()
    private val haymakerEdgeRect = RectF()
    private val eqBarRect = RectF()
    private val countdownRect = RectF()
    private val subBadgeRect = RectF()
    private val railRect = RectF()
    private val schemePillRect = RectF()
    private val holorimeRect = RectF()
    private val sheenRect = RectF()
    private val popupClipPath = Path()
    private val popupIconPath = Path()
    private val pillPath = Path()
    private val arcPath = Path()
    private val pillRadii = FloatArray(8)
    private val eqBarWeights = floatArrayOf(
        0.52f, 0.78f, 0.96f, 0.68f, 1.00f, 0.84f,
        0.62f, 0.92f, 0.74f, 0.88f, 0.56f, 0.72f
    )
    private val interpolatedBins = FloatArray(8)
    private val arcGroupIds = IntArray(256)
    private val arcX = FloatArray(256)
    private val arcY = FloatArray(256)
    private val arcTriggerMs = LongArray(256)
    private var schemeLineGroupMap = IntArray(32)
    private var schemeDistinctGroups = IntArray(32)

    private var lastEmojiShadowScale = -1f

    private data class VisualLine(
        val sourceLine: RhymeLine,
        val sourceLineIndex: Int,
        val words: List<RhymeWordUnitBuilder.MeasuredWordUnit>,
        val isFirstVisualLineOfBar: Boolean
    )

    private data class MeasuredPageLayout(
        val pageId: String,
        val cardWidth: Float,
        val cardHeight: Float,
        val fontSizePx: Float,
        val intraLineHeightPx: Float,
        val interBarGapPx: Float,
        val visualLines: List<VisualLine>,
        val spaceWidthPx: Float,
        val padHPx: Float
    )

    private var cachedLayoutKey: String = ""
    private var cachedLayout: MeasuredPageLayout? = null
    private val popupBitmapCache = object : LinkedHashMap<String, Bitmap?>(12, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap?>?): Boolean {
            return size > 10
        }
    }

    fun draw(
        canvas: Canvas,
        width: Int,
        height: Int,
        relativeTimeMs: Long,
        project: RhymeProject,
        clearBottomToTransparent: Boolean
    ) {
        if (width <= 0 || height <= 0) return

        if (clearBottomToTransparent) {
            canvas.drawColor(android.graphics.Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        }

        when (project.mode) {
            ProjectMode.RHYME_CHECK -> drawRhymeCheck(canvas, width, height, relativeTimeMs, project)
            ProjectMode.MOVIE_RECAP -> drawMovieRecap(canvas, width, height, relativeTimeMs, project, clearBottomToTransparent)
            ProjectMode.RANKING -> drawRanking(canvas, width, height, relativeTimeMs, project)
            ProjectMode.REACTION -> drawReaction(canvas, width, height, relativeTimeMs, project)
        }
    }

    private fun drawRhymeCheck(
        canvas: Canvas,
        width: Int,
        height: Int,
        relativeTimeMs: Long,
        project: RhymeProject
    ) {
        val bounds = RhymeCheckLayoutHelper.computeBounds(project.splitRatio, width, height)
        val scale = bounds.scale
        val layer1Bottom = bounds.layer1Bottom
        val layer2Top = bounds.layer2Top
        val layer2Bottom = bounds.layer2Bottom
        val layer3Top = bounds.layer3Top

        val introOffsetMs = if (!project.optionalIntroTtsPath.isNullOrBlank() && project.optionalIntroDurationMs > 0L) {
            project.optionalIntroDurationMs
        } else {
            0L
        }
        val lyricTimeMs = (relativeTimeMs - introOffsetMs).coerceAtLeast(0L)

        val tEffectiveMs = lyricTimeMs - project.visualPrerollMs.coerceIn(-120, 0)

        if (kotlin.math.abs(lastEmojiShadowScale - scale) > 0.01f) {
            lastEmojiShadowScale = scale
            emojiPaint.setShadowLayer(4f * scale, 0f, 2f * scale, 0xCC000000.toInt())
        }

        // LAYER 1: Outer Background (#0A0C10)
        bgPaint.color = 0xFF0A0C10.toInt()
        canvas.drawRect(0f, 0f, width.toFloat(), layer1Bottom, bgPaint)

        // Header Block (Y = 66..196 scaled)
        val padLeft = 48f * scale
        val padRight = 48f * scale
        val headerTop = 62f * scale

        val liveSummary = project.computeRhymeCountSummary(upToMs = tEffectiveMs)
        val totalSummary = project.computeRhymeCountSummary(upToMs = null)
        val totalTaggedSyllables = totalSummary.totalHits

        var lastMultiTriggerMs = -1L
        var activeGroupId = -1
        var prevGroupId = -1
        for (pg in project.pages) {
            for (ln in pg.lines) {
                for (tok in ln.tokens) {
                    val g = tok.groupIndex ?: continue
                    if (tok.triggerMs >= 0L && tEffectiveMs >= tok.triggerMs) {
                        if (tok.triggerMs >= lastMultiTriggerMs) {
                            if (g != activeGroupId) prevGroupId = activeGroupId
                            activeGroupId = g
                            lastMultiTriggerMs = tok.triggerMs
                        }
                    }
                }
            }
        }

        // Top-Right Dual-Counter Scoreboard Box/Pill with 120ms scale-pop (1.0x -> 1.14x -> 1.0x)
        val popElapsed = if (lastMultiTriggerMs >= 0L) (tEffectiveMs - lastMultiTriggerMs) else -1L
        val scoreboardPop = if (popElapsed in 0L..120L) {
            val t = popElapsed / 120f
            if (t < 0.35f) {
                1f + 0.14f * (t / 0.35f)
            } else {
                val u = (1f - (t - 0.35f) / 0.65f).coerceIn(0f, 1f)
                1f + 0.14f * (u * u)
            }
        } else {
            1f
        }

        val scoreLabel = project.countLabel.ifBlank { "RHYMED SYLS" }.uppercase()
        scoreboardLabelPaint.typeface = jetBrainsMonoBold
        scoreboardLabelPaint.textSize = 15.5f * scale
        scoreboardLabelPaint.color = 0xFFFACC15.toInt()
        val labelW = scoreboardLabelPaint.measureText(scoreLabel)
        val labelFm = scoreboardLabelPaint.fontMetrics

        val exactTotal = totalSummary.exactHits
        val exactActive = liveSummary.exactHits.coerceIn(0, exactTotal)
        val slantTotal = totalSummary.slantHits
        val slantActive = liveSummary.slantHits.coerceIn(0, slantTotal)
        val holorimeTotal = totalSummary.holorimeHits
        val holorimeActive = liveSummary.holorimeHits.coerceIn(0, holorimeTotal)
        val callbackTotal = totalSummary.callbackHits
        val callbackActive = liveSummary.callbackHits.coerceIn(0, callbackTotal)

        val useTotalFallback = exactTotal == 0 && totalSummary.totalHits > 0
        val primaryLive = if (useTotalFallback) liveSummary.totalHits.coerceIn(0, totalSummary.totalHits) else exactActive
        val primaryTotal = if (useTotalFallback) totalSummary.totalHits else exactTotal
        val liveNumStr = primaryLive.toString()
        val totalNumStr = if (primaryTotal > 0) "/$primaryTotal" else ""
        scoreboardNumberPaint.typeface = spaceGroteskBold
        scoreboardNumberPaint.textSize = 44f * scale
        scoreboardNumberPaint.color = if (primaryLive > 0 || liveSummary.totalHits > 0) 0xFFFDE047.toInt() else 0xFFF8FAFC.toInt()
        val liveNumW = scoreboardNumberPaint.measureText(liveNumStr)
        val numFm = scoreboardNumberPaint.fontMetrics

        scoreboardTotalPaint.typeface = jetBrainsMonoBold
        scoreboardTotalPaint.textSize = 21f * scale
        scoreboardTotalPaint.color = 0xFF94A3B8.toInt()
        val totalNumW = if (totalNumStr.isNotEmpty()) scoreboardTotalPaint.measureText(totalNumStr) else 0f

        val hasSlantSub = slantTotal > 0 && slantActive > 0
        val hasHolorimeSub = holorimeTotal > 0 && !useTotalFallback && holorimeActive > 0
        val hasCallbackSub = callbackTotal > 0 && callbackActive > 0
        val showSubRow = slantTotal > 0 || (holorimeTotal > 0 && !useTotalFallback) || callbackTotal > 0
        val subRowText = buildString {
            if (slantTotal > 0) append("+$slantActive SLANT")
            if (holorimeTotal > 0 && !useTotalFallback) {
                if (isNotEmpty()) append(" ")
                append("+$holorimeActive PHRASE")
            }
            if (callbackTotal > 0) {
                if (isNotEmpty()) append(" ")
                append("+$callbackActive ↺")
            }
        }
        badgePaint.typeface = jetBrainsMonoBold
        badgePaint.textSize = 13.5f * scale
        val subRowW = if (showSubRow) badgePaint.measureText(subRowText) else 0f

        val numRowW = liveNumW + (if (totalNumW > 0f) 4f * scale + totalNumW else 0f)
        val scoreBoxW = maxOf(166f * scale, maxOf(labelW, numRowW, subRowW) + 36f * scale)
        val scoreBoxH = if (showSubRow) 122f * scale else 108f * scale
        val scoreRight = width - padRight
        val scoreLeft = scoreRight - scoreBoxW
        scoreboardRect.set(scoreLeft, headerTop, scoreRight, headerTop + scoreBoxH)

        scoreboardBgPaint.color = 0xFF121826.toInt()
        scoreboardBorderPaint.color = if (popElapsed in 0L..180L || liveSummary.totalHits > 0) {
            0xFFFACC15.toInt()
        } else {
            0xFF2B354B.toInt()
        }
        scoreboardBorderPaint.strokeWidth = (if (popElapsed in 0L..120L) 3f else 2f) * scale
        canvas.drawRoundRect(scoreboardRect, 20f * scale, 20f * scale, scoreboardBgPaint)
        canvas.drawRoundRect(scoreboardRect, 20f * scale, 20f * scale, scoreboardBorderPaint)

        val labelBaseline = scoreboardRect.top + 12f * scale - labelFm.ascent
        canvas.drawText(scoreLabel, scoreboardRect.centerX() - labelW / 2f, labelBaseline, scoreboardLabelPaint)

        val numRowLeft = scoreboardRect.centerX() - numRowW / 2f
        val numBottomOffset = if (showSubRow) 32f * scale else 16f * scale
        val numBaseline = scoreboardRect.bottom - numBottomOffset - numFm.descent
        val popPivotX = numRowLeft + liveNumW / 2f
        val popPivotY = numBaseline + (numFm.ascent + numFm.descent) / 2f

        canvas.save()
        canvas.scale(scoreboardPop, scoreboardPop, popPivotX, popPivotY)
        canvas.drawText(liveNumStr, numRowLeft, numBaseline, scoreboardNumberPaint)
        canvas.restore()

        if (totalNumStr.isNotEmpty()) {
            canvas.drawText(
                totalNumStr,
                numRowLeft + liveNumW + 4f * scale,
                numBaseline - 2f * scale,
                scoreboardTotalPaint
            )
        }

        if (showSubRow) {
            badgePaint.typeface = jetBrainsMonoBold
            badgePaint.textSize = 13.5f * scale
            badgePaint.color = if (hasSlantSub || hasHolorimeSub || hasCallbackSub) 0xFF38BDF8.toInt() else 0xFF64748B.toInt()
            val subFm = badgePaint.fontMetrics
            val subBaseline = scoreboardRect.bottom - 10f * scale - subFm.descent
            canvas.drawText(subRowText, scoreboardRect.centerX() - subRowW / 2f, subBaseline, badgePaint)
        }

        // Top-Left Emcee Name + Compact RHYME CHECK Badge + Optional Beat Pill + Mode Tag + Battle Title
        val leftBlockRight = scoreboardRect.left - 20f * scale
        val badgeText = project.badge.ifBlank { "RHYME CHECK" }.uppercase()
        badgePaint.typeface = jetBrainsMonoBold
        badgePaint.textSize = 17f * scale
        badgePaint.color = 0xFFFDE047.toInt()
        val badgeTextW = badgePaint.measureText(badgeText)
        val badgePadH = 14f * scale
        val badgePillH = 34f * scale
        val badgePillW = badgeTextW + badgePadH * 2f
        val badgeGap = 12f * scale

        val showBeatPill = project.hasBeatConfig
        val effBeatBpm = project.effectiveBeatBpm
        val beatText = if (effBeatBpm > 0f) "${effBeatBpm.roundToInt()} BPM" else "BEAT"
        val beatTextW = if (showBeatPill) {
            badgePaint.textSize = 15.5f * scale
            badgePaint.measureText(beatText)
        } else {
            0f
        }
        val beatPadH = 11f * scale
        val beatDotRadius = 6.5f * scale
        val beatDotGap = 7f * scale
        val beatPillW = if (showBeatPill) beatPadH + beatDotRadius * 2f + beatDotGap + beatTextW + beatPadH else 0f
        val beatGap = if (showBeatPill) 8f * scale else 0f
        val pillsTotalW = badgePillW + beatGap + beatPillW

        val maxEmceeWidth = (leftBlockRight - padLeft - pillsTotalW - badgeGap).coerceAtLeast(100f * scale)
        emceePaint.typeface = spaceGroteskBold
        emceePaint.textSize = 44f * scale
        emceePaint.color = 0xFFF8FAFC.toInt()
        val emceeText = ellipsize(project.emcee.ifBlank { "EMCEE" }, emceePaint, maxEmceeWidth)
        val emceeW = emceePaint.measureText(emceeText)
        val emceeMetrics = emceePaint.fontMetrics
        val emceeBaseline = headerTop + 6f * scale - emceeMetrics.ascent
        canvas.drawText(emceeText, padLeft, emceeBaseline, emceePaint)

        val badgeLeft = (padLeft + emceeW + badgeGap).coerceAtMost(leftBlockRight - pillsTotalW)
        val emceeCapCenterY = emceeBaseline + emceeMetrics.ascent * 0.42f
        pillRect.set(
            badgeLeft,
            emceeCapCenterY - badgePillH / 2f,
            badgeLeft + badgePillW,
            emceeCapCenterY + badgePillH / 2f
        )
        pillBgPaint.color = 0xFF161B26.toInt()
        pillBorderPaint.color = 0xFFFDE047.toInt()
        pillBorderPaint.strokeWidth = 1.8f * scale
        canvas.drawRoundRect(pillRect, badgePillH / 2f, badgePillH / 2f, pillBgPaint)
        canvas.drawRoundRect(pillRect, badgePillH / 2f, badgePillH / 2f, pillBorderPaint)
        badgePaint.textSize = 17f * scale
        badgePaint.color = 0xFFFDE047.toInt()
        val badgeMetrics = badgePaint.fontMetrics
        canvas.drawText(
            badgeText,
            pillRect.left + badgePadH,
            pillRect.centerY() - (badgeMetrics.ascent + badgeMetrics.descent) / 2f,
            badgePaint
        )

        if (showBeatPill) {
            val beatLeft = pillRect.right + beatGap
            if (beatLeft + beatPillW <= leftBlockRight + 4f * scale) {
                val beatPillH = 32f * scale
                pillRect.set(
                    beatLeft,
                    emceeCapCenterY - beatPillH / 2f,
                    beatLeft + beatPillW,
                    emceeCapCenterY + beatPillH / 2f
                )
                pillBgPaint.color = 0xFF0F172A.toInt()
                pillBorderPaint.color = 0xFF38BDF8.toInt()
                pillBorderPaint.strokeWidth = 1.6f * scale
                canvas.drawRoundRect(pillRect, beatPillH / 2f, beatPillH / 2f, pillBgPaint)
                canvas.drawRoundRect(pillRect, beatPillH / 2f, beatPillH / 2f, pillBorderPaint)

                val dotCx = pillRect.left + beatPadH + beatDotRadius
                val dotCy = pillRect.centerY()
                vinylDotPaint.color = 0xFF38BDF8.toInt()
                canvas.drawCircle(dotCx, dotCy, beatDotRadius, vinylDotPaint)
                vinylDotPaint.color = 0xFF0F172A.toInt()
                canvas.drawCircle(dotCx, dotCy, 2.2f * scale, vinylDotPaint)

                badgePaint.textSize = 15.5f * scale
                badgePaint.color = 0xFFE0F2FE.toInt()
                val beatMetrics = badgePaint.fontMetrics
                canvas.drawText(
                    beatText,
                    dotCx + beatDotRadius + beatDotGap,
                    pillRect.centerY() - (beatMetrics.ascent + beatMetrics.descent) / 2f,
                    badgePaint
                )
            }
        }

        // Second Header Row: Battle Title + Active RhymeMode Tag (STRICT vs FULL SCHEME)
        val effectiveRhymeMode = project.rhymeMode ?: if (
            totalSummary.hasSlant || totalSummary.hasHolorime || totalSummary.hasCallback || totalSummary.multiGroups > 1
        ) {
            RhymeMode.FULL_SCHEME
        } else {
            RhymeMode.STRICT
        }
        val modeTagText = effectiveRhymeMode.label
        badgePaint.typeface = jetBrainsMonoBold
        badgePaint.textSize = 13.5f * scale
        val modeTagW = badgePaint.measureText(modeTagText) + 18f * scale
        val modeTagH = 24f * scale
        val titleBaseline = emceeBaseline + 38f * scale
        val titleRightLimit = leftBlockRight - modeTagW - 12f * scale
        val maxTitleWidth = (titleRightLimit - padLeft).coerceAtLeast(120f * scale)
        titlePaint.typeface = plusJakartaMedium
        titlePaint.textSize = 24f * scale
        titlePaint.color = 0xFF94A3B8.toInt()
        val titleText = ellipsize(project.title, titlePaint, maxTitleWidth)
        canvas.drawText(titleText, padLeft, titleBaseline, titlePaint)

        val titleFm = titlePaint.fontMetrics
        val modeCenterY = titleBaseline + (titleFm.ascent + titleFm.descent) / 2f
        subBadgeRect.set(
            leftBlockRight - modeTagW,
            modeCenterY - modeTagH / 2f,
            leftBlockRight,
            modeCenterY + modeTagH / 2f
        )
        pillBgPaint.color = if (effectiveRhymeMode == RhymeMode.FULL_SCHEME) 0xFF172554.toInt() else 0xFF1E293B.toInt()
        pillBorderPaint.color = if (effectiveRhymeMode == RhymeMode.FULL_SCHEME) 0xFF38BDF8.toInt() else 0xFF475569.toInt()
        pillBorderPaint.strokeWidth = 1.4f * scale
        canvas.drawRoundRect(subBadgeRect, 8f * scale, 8f * scale, pillBgPaint)
        canvas.drawRoundRect(subBadgeRect, 8f * scale, 8f * scale, pillBorderPaint)
        badgePaint.color = if (effectiveRhymeMode == RhymeMode.FULL_SCHEME) 0xFF7DD3FC.toInt() else 0xFFCBD5E1.toInt()
        val modeFm = badgePaint.fontMetrics
        canvas.drawText(
            modeTagText,
            subBadgeRect.left + 9f * scale,
            subBadgeRect.centerY() - (modeFm.ascent + modeFm.descent) / 2f,
            badgePaint
        )

        // Optional Micro-Legend Strip below header (shows only active bucket glyphs present in project)
        val hasAnyLegendGlyph = project.showLegend && totalSummary.totalHits > 0
        val legendTopY = maxOf(titleBaseline + 14f * scale, scoreboardRect.bottom + 4f * scale)
        if (hasAnyLegendGlyph) {
            drawMicroLegendStrip(
                canvas = canvas,
                left = padLeft,
                right = width - padRight,
                topY = legendTopY,
                scale = scale,
                summary = totalSummary
            )
        }

        // Full-Verse Accumulating Rhyme Highlighter Card inside Layer 1
        val cardTop = if (hasAnyLegendGlyph) legendTopY + 28f * scale else maxOf(202f * scale, scoreboardRect.bottom + 14f * scale)
        val cardBottom = (layer1Bottom - 16f * scale).coerceAtLeast(cardTop + 120f * scale)
        val cardLeft = padLeft
        val cardRight = width - padRight
        cardRect.set(cardLeft, cardTop, cardRight, cardBottom)

        // Subtle Radial Ambient Halo behind Lyric Card (~14% alpha smoothly shifting to active rhyme group color)
        if (activeGroupId >= 0) {
            val targetCol = RhymeColors.colorIntForGroup(activeGroupId)
            val prevCol = if (prevGroupId >= 0) RhymeColors.colorIntForGroup(prevGroupId) else targetCol
            val blendT = if (lastMultiTriggerMs >= 0L) ((tEffectiveMs - lastMultiTriggerMs) / 260f).coerceIn(0f, 1f) else 1f
            val haloColor = blendArgbColor(prevCol, targetCol, blendT)
            val cx = cardRect.centerX()
            val cy = cardRect.centerY()
            val radius = maxOf(cardRect.width(), cardRect.height()) * 0.68f
            val haloKey = "${cx.roundToInt()}_${cy.roundToInt()}_${radius.roundToInt()}_${haloColor}"
            if (cachedHaloKey != haloKey) {
                cachedHaloKey = haloKey
                ambientHaloPaint.shader = RadialGradient(
                    cx,
                    cy,
                    radius,
                    intArrayOf(applyAlpha(haloColor, 0.14f), applyAlpha(haloColor, 0.05f), 0x00000000),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.save()
            canvas.clipRect(0f, 0f, width.toFloat(), layer1Bottom)
            canvas.drawCircle(cx, cy, radius, ambientHaloPaint)
            canvas.restore()
        }

        val isLightCard = project.cardTheme == CardTheme.LIGHT
        cardPaint.color = if (isLightCard) 0xFFEAEAEA.toInt() else 0xFF141821.toInt()
        cardBorderPaint.color = if (isLightCard) 0xFFD4D4D8.toInt() else 0xFF283044.toInt()
        cardBorderPaint.strokeWidth = 2f * scale
        val cardRadius = 26f * scale
        canvas.drawRoundRect(cardRect, cardRadius, cardRadius, cardPaint)
        canvas.drawRoundRect(cardRect, cardRadius, cardRadius, cardBorderPaint)

        val activePage = resolveActivePage(project.pages, lyricTimeMs)
        val totalPages = project.pages.size.coerceAtLeast(1)
        val activePageIndex = if (activePage != null) project.pages.indexOfFirst { it.id == activePage.id }.coerceAtLeast(0) else 0

        if (activePage == null || activePage.lines.isEmpty()) {
            emptyHintPaint.typeface = plusJakartaMedium
            emptyHintPaint.textSize = 30f * scale
            emptyHintPaint.color = if (isLightCard) 0xFF64748B.toInt() else 0xFF94A3B8.toInt()
            val msg = "Add lyric lines or paste Rhyme JSON"
            val msgW = emptyHintPaint.measureText(msg)
            canvas.drawText(msg, cardRect.centerX() - msgW / 2f, cardRect.centerY(), emptyHintPaint)
        } else {
            val pageAlpha = computePageFadeAlpha(activePage, project.pages, lyricTimeMs)
            val enterT = ((lyricTimeMs - activePage.startMs) / 180f).coerceIn(0f, 1f)
            val invEnter = 1f - enterT
            val pageSlideY = (invEnter * invEnter * invEnter) * (24f * scale)
            drawPageContent(
                canvas = canvas,
                cardRect = cardRect,
                scale = scale,
                fontScale = project.fontScale.coerceIn(0.8f, 1.3f),
                page = activePage,
                relativeTimeMs = tEffectiveMs,
                isLightCard = isLightCard,
                showActiveUnderline = project.showActiveUnderline,
                showSchemeRail = project.showSchemeRail,
                showRhymeArcs = project.showRhymeArcs,
                pageAlpha = pageAlpha,
                pageSlideY = pageSlideY
            )
        }

        // LAYER 2: Dedicated 240px Middle Explainer / Hook / Outro / Audio-Reactive Strip
        drawLayer2ExplainerBand(
            canvas = canvas,
            width = width,
            bandTop = layer2Top,
            bandBottom = layer2Bottom,
            scale = scale,
            project = project,
            relativeTimeMs = relativeTimeMs,
            lyricTimeMs = lyricTimeMs,
            activePage = activePage,
            activePageIndex = activePageIndex,
            totalPages = totalPages,
            totalTaggedSyllables = totalTaggedSyllables
        )

        // Subtle static 35mm film grain over Layer 1 + Layer 2 (~3.5% opacity)
        canvas.drawRect(0f, 0f, width.toFloat(), layer2Bottom, grainPaint)

        // LAYER 3: Optional Cypher / Noir subtle viewport vignette (never touches Layer 1 or Layer 2)
        if (project.videoFilter != RhymeVideoFilter.CLEAN) {
            drawLayer3Vignette(
                canvas = canvas,
                width = width.toFloat(),
                layer3Top = layer3Top,
                height = height.toFloat(),
                filter = project.videoFilter
            )
        }

        // LAYER 3: Haymaker gold -> crimson inner edge glow pulse (fades cleanly over 0.40s)
        drawLayer3HaymakerEdgeGlow(
            canvas = canvas,
            width = width.toFloat(),
            layer3Top = layer3Top,
            height = height.toFloat(),
            scale = scale,
            project = project,
            relativeTimeMs = relativeTimeMs
        )

        // Optional ElevenLabs Intro Hook caption near bottom of Layer 3 when active
        if (introOffsetMs > 0L && relativeTimeMs < introOffsetMs && project.optionalIntroNarration.isNotBlank()) {
            drawBottomCaptionPill(
                canvas = canvas,
                width = width,
                centerY = layer3Top + (height - layer3Top) * 0.78f,
                scale = scale,
                text = project.optionalIntroNarration,
                accentColor = 0xFFFDE047.toInt()
            )
        }
    }

    private fun blendArgbColor(c0: Int, c1: Int, t: Float): Int {
        val f = t.coerceIn(0f, 1f)
        val a = (((c0 ushr 24) and 0xFF) + ((((c1 ushr 24) and 0xFF) - ((c0 ushr 24) and 0xFF)) * f)).roundToInt().coerceIn(0, 255)
        val r = (((c0 ushr 16) and 0xFF) + ((((c1 ushr 16) and 0xFF) - ((c0 ushr 16) and 0xFF)) * f)).roundToInt().coerceIn(0, 255)
        val g = (((c0 ushr 8) and 0xFF) + ((((c1 ushr 8) and 0xFF) - ((c0 ushr 8) and 0xFF)) * f)).roundToInt().coerceIn(0, 255)
        val b = ((c0 and 0xFF) + (((c1 and 0xFF) - (c0 and 0xFF)) * f)).roundToInt().coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun drawMicroLegendStrip(
        canvas: Canvas,
        left: Float,
        right: Float,
        topY: Float,
        scale: Float,
        summary: RhymeCountSummary
    ) {
        legendTextPaint.typeface = jetBrainsMonoBold
        legendTextPaint.textSize = 15.5f * scale
        legendTextPaint.color = 0xFF94A3B8.toInt()
        legendGlyphPaint.textSize = 15.5f * scale
        legendGlyphPaint.typeface = jetBrainsMonoBold

        val fm = legendTextPaint.fontMetrics
        val baseline = topY - fm.ascent
        val centerY = baseline + (fm.ascent + fm.descent) / 2f
        val boxSz = 12f * scale
        val gapAfterGlyph = 6f * scale
        val itemGap = 18f * scale
        var cursorX = left

        fun drawLegendItem(label: String, color: Int, kind: Int) {
            if (cursorX > right - 60f * scale) return
            when (kind) {
                0 -> { // Exact solid square
                    markerPaint.color = color
                    subBadgeRect.set(cursorX, centerY - boxSz / 2f, cursorX + boxSz, centerY + boxSz / 2f)
                    canvas.drawRoundRect(subBadgeRect, 3f * scale, 3f * scale, markerPaint)
                    cursorX += boxSz + gapAfterGlyph
                }
                1 -> { // Slant hollow square
                    slantStrokePaint.color = color
                    slantStrokePaint.strokeWidth = 2f * scale
                    subBadgeRect.set(cursorX, centerY - boxSz / 2f, cursorX + boxSz, centerY + boxSz / 2f)
                    canvas.drawRoundRect(subBadgeRect, 3f * scale, 3f * scale, slantStrokePaint)
                    cursorX += boxSz + gapAfterGlyph
                }
                2 -> { // Holorime bar
                    holorimeBarPaint.color = color
                    subBadgeRect.set(cursorX, centerY - 2f * scale, cursorX + boxSz * 1.2f, centerY + 2f * scale)
                    canvas.drawRoundRect(subBadgeRect, 2f * scale, 2f * scale, holorimeBarPaint)
                    cursorX += boxSz * 1.2f + gapAfterGlyph
                }
                else -> { // Callback ↺
                    legendGlyphPaint.color = color
                    canvas.drawText("↺", cursorX, baseline, legendGlyphPaint)
                    cursorX += legendGlyphPaint.measureText("↺") + gapAfterGlyph * 0.7f
                }
            }
            canvas.drawText(label, cursorX, baseline, legendTextPaint)
            cursorX += legendTextPaint.measureText(label) + itemGap
        }

        if (summary.hasExact) drawLegendItem("Exact", 0xFFFACC15.toInt(), 0)
        if (summary.hasSlant) drawLegendItem("Slant", 0xFF22D3EE.toInt(), 1)
        if (summary.hasHolorime) drawLegendItem("Phrase", 0xFFA78BFA.toInt(), 2)
        if (summary.hasCallback) drawLegendItem("Callback", 0xFFF472B6.toInt(), 3)
    }

    private fun drawLayer3HaymakerEdgeGlow(
        canvas: Canvas,
        width: Float,
        layer3Top: Float,
        height: Float,
        scale: Float,
        project: RhymeProject,
        relativeTimeMs: Long
    ) {
        val glow = RhymeCheckLayoutHelper.computeHaymakerEdgeGlow(project, relativeTimeMs) ?: return
        if (height <= layer3Top + 4f) return
        canvas.save()
        canvas.clipRect(0f, layer3Top, width, height)

        // 3 concentric glowing inner border strokes inside Layer 3 viewport (zero allocations)
        val haloInset = 24f * scale
        haymakerEdgeRect.set(haloInset, layer3Top + haloInset, width - haloInset, height - haloInset)
        haymakerEdgePaint.strokeWidth = (28f * scale).coerceAtLeast(6f)
        haymakerEdgePaint.color = applyAlpha(glow.colorArgb, glow.alpha * 0.28f)
        canvas.drawRect(haymakerEdgeRect, haymakerEdgePaint)

        val midInset = 11f * scale
        haymakerEdgeRect.set(midInset, layer3Top + midInset, width - midInset, height - midInset)
        haymakerEdgePaint.strokeWidth = (16f * scale).coerceAtLeast(4f)
        haymakerEdgePaint.color = applyAlpha(glow.colorArgb, glow.alpha * 0.55f)
        canvas.drawRect(haymakerEdgeRect, haymakerEdgePaint)

        val rimInset = 4f * scale
        haymakerEdgeRect.set(rimInset, layer3Top + rimInset, width - rimInset, height - rimInset)
        haymakerEdgePaint.strokeWidth = (8f * scale).coerceAtLeast(3f)
        haymakerEdgePaint.color = applyAlpha(glow.colorArgb, glow.alpha * 0.96f)
        canvas.drawRect(haymakerEdgeRect, haymakerEdgePaint)

        canvas.restore()
    }

    private fun drawLayer3Vignette(
        canvas: Canvas,
        width: Float,
        layer3Top: Float,
        height: Float,
        filter: RhymeVideoFilter
    ) {
        val vpH = (height - layer3Top).coerceAtLeast(1f)
        val cx = width * 0.5f
        val cy = layer3Top + vpH * 0.48f
        val radius = maxOf(width * 0.68f, vpH * 0.85f)
        val key = "${width.roundToInt()}x${vpH.roundToInt()}@${layer3Top.roundToInt()}_${filter.name}"
        if (cachedVignetteKey != key) {
            cachedVignetteKey = key
            val edgeAlpha = if (filter == RhymeVideoFilter.NOIR) 0x82000000.toInt() else 0x70000000.toInt()
            val midAlpha = if (filter == RhymeVideoFilter.NOIR) 0x18000000 else 0x12000000
            layer3VignettePaint.shader = android.graphics.RadialGradient(
                cx,
                cy,
                radius,
                intArrayOf(0x00000000, midAlpha, edgeAlpha),
                floatArrayOf(0.45f, 0.76f, 1.0f),
                android.graphics.Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, layer3Top, width, height, layer3VignettePaint)
    }

    private fun computeNonOverlappingFade(
        timeMs: Long,
        startMs: Long,
        endMs: Long,
        transitionMs: Float = 180f
    ): Pair<Float, Float> {
        val enterT = ((timeMs - startMs).toFloat() / transitionMs).coerceIn(0f, 1f)
        val exitT = ((endMs - timeMs).toFloat() / transitionMs).coerceIn(0f, 1f)
        val rawT = minOf(enterT, exitT)
        // Strictly sequential: idle fades 1->0 across [0..0.40], card fades 0->1 across [0.40..1.0]
        val idleAlpha = (1f - (rawT / 0.40f)).coerceIn(0f, 1f)
        val cardProgress = ((rawT - 0.40f) / 0.60f).coerceIn(0f, 1f)
        val cardAlpha = 1f - (1f - cardProgress) * (1f - cardProgress) * (1f - cardProgress)
        return idleAlpha to cardAlpha
    }

    private fun drawLayer2ExplainerBand(
        canvas: Canvas,
        width: Int,
        bandTop: Float,
        bandBottom: Float,
        scale: Float,
        project: RhymeProject,
        relativeTimeMs: Long,
        lyricTimeMs: Long,
        activePage: RhymePage?,
        activePageIndex: Int,
        totalPages: Int,
        totalTaggedSyllables: Int
    ) {
        // Solid backdrop behind Layer 2 so video never leaks through in Media3 or Preview
        bgPaint.color = 0xFF0A0C10.toInt()
        canvas.drawRect(0f, bandTop, width.toFloat(), bandBottom, bgPaint)

        // Top & bottom subtle hairline boundaries
        val hairlineH = (2f * scale).coerceAtLeast(1.5f)
        dividerPaint.color = 0xFF1E293B.toInt()
        canvas.drawRect(0f, bandTop, width.toFloat(), bandTop + hairlineH, dividerPaint)
        canvas.drawRect(0f, bandBottom - hairlineH, width.toFloat(), bandBottom, dividerPaint)

        val clipDur = project.clipDurationMs.coerceAtLeast(500L)
        val activePopup = project.popups.firstOrNull { pop ->
            lyricTimeMs >= pop.startMs && lyricTimeMs < pop.endMs
        }

        val resolvedHook = project.resolveFormattedHookBanner().trim()
        val openingHookText = resolvedHook.ifBlank {
            if (totalTaggedSyllables > 0) "🔥 $totalTaggedSyllables MULTIS · ${project.emcee.ifBlank { "EMCEE" }}" else ""
        }
        val showOpeningHook = activePopup == null && relativeTimeMs < 2_050L && openingHookText.isNotBlank()

        val outroStartMs = (clipDur - 2_500L).coerceAtLeast(2_050L)
        val resolvedOutro = project.resolveFormattedOutroCta().trim()
        val outroText = resolvedOutro.ifBlank {
            "TOTAL MULTIS: $totalTaggedSyllables 🔥 · Sino susunod?"
        }
        val showOutroCta = activePopup == null && !showOpeningHook && clipDur > 2_500L && relativeTimeMs >= outroStartMs

        val (idleAlpha, cardAlpha, cardStartMs, cardEndMs) = when {
            activePopup != null -> {
                val (idleA, cardA) = computeNonOverlappingFade(lyricTimeMs, activePopup.startMs, activePopup.endMs)
                Quadruple(idleA, cardA, activePopup.startMs, activePopup.endMs)
            }
            showOpeningHook -> {
                val hookEnd = minOf(2_050L, clipDur)
                val (idleA, cardA) = computeNonOverlappingFade(relativeTimeMs, 0L, hookEnd, transitionMs = 260f)
                Quadruple(idleA, cardA, 0L, hookEnd)
            }
            showOutroCta -> {
                val (idleA, cardA) = computeNonOverlappingFade(relativeTimeMs, outroStartMs, clipDur)
                Quadruple(idleA, cardA, outroStartMs, clipDur)
            }
            else -> Quadruple(1f, 0f, 0L, 0L)
        }

        canvas.save()
        canvas.clipRect(0f, bandTop + hairlineH, width.toFloat(), bandBottom - hairlineH)

        if (idleAlpha > 0.01f) {
            drawLayer2IdleStrip(
                canvas = canvas,
                width = width,
                bandTop = bandTop,
                bandBottom = bandBottom,
                scale = scale,
                project = project,
                relativeTimeMs = relativeTimeMs,
                lyricTimeMs = lyricTimeMs,
                activePage = activePage,
                activePageIndex = activePageIndex,
                totalPages = totalPages,
                alphaFactor = idleAlpha
            )
        }

        if (cardAlpha > 0.01f) {
            val slideOffsetY = (1f - cardAlpha) * (16f * scale)
            val handleText = project.resolveRhymeEqualizerHandle()
            when {
                activePopup != null -> drawRhymeExplainerCard(
                    canvas = canvas,
                    width = width,
                    bandTop = bandTop,
                    bandBottom = bandBottom,
                    scale = scale,
                    popup = activePopup,
                    lyricTimeMs = lyricTimeMs,
                    alphaFactor = cardAlpha,
                    slideOffsetY = slideOffsetY,
                    brandHandleText = handleText
                )
                showOpeningHook -> {
                    // Kinetic opening scale 0.88 -> 1.04 -> 1.00 over 0.22s + smooth fade-out at 1.75..2.05s
                    val hookScale = when {
                        relativeTimeMs < 110L -> {
                            val u = (relativeTimeMs / 110f).coerceIn(0f, 1f)
                            val ease = 1f - (1f - u) * (1f - u)
                            0.88f + (1.04f - 0.88f) * ease
                        }
                        relativeTimeMs < 220L -> {
                            val u = ((relativeTimeMs - 110L) / 110f).coerceIn(0f, 1f)
                            1.04f + (1.00f - 1.04f) * u
                        }
                        else -> 1.0f
                    }
                    val tailFade = if (relativeTimeMs >= 1_750L) {
                        (1f - (relativeTimeMs - 1_750L) / 300f).coerceIn(0f, 1f)
                    } else 1f
                    val sheenFrac = if (relativeTimeMs in 220L..920L) {
                        ((relativeTimeMs - 220L) / 700f).coerceIn(0f, 1f)
                    } else -1f
                    drawLayer2BannerCard(
                        canvas = canvas,
                        width = width,
                        bandTop = bandTop,
                        bandBottom = bandBottom,
                        scale = scale,
                        pillLabel = "OPENING HOOK",
                        headline = openingHookText,
                        accentColor = 0xFFFACC15.toInt(),
                        progressRemaining = ((cardEndMs - relativeTimeMs).toFloat() / (cardEndMs - cardStartMs).coerceAtLeast(1L)).coerceIn(0f, 1f),
                        alphaFactor = (cardAlpha * tailFade).coerceIn(0f, 1f),
                        slideOffsetY = slideOffsetY,
                        bannerScale = hookScale,
                        sheenProgress = sheenFrac,
                        brandHandleText = handleText
                    )
                }
                showOutroCta -> drawLayer2BannerCard(
                    canvas = canvas,
                    width = width,
                    bandTop = bandTop,
                    bandBottom = bandBottom,
                    scale = scale,
                    pillLabel = "ROUND SUMMARY",
                    headline = outroText,
                    accentColor = 0xFFFB923C.toInt(),
                    progressRemaining = ((cardEndMs - relativeTimeMs).toFloat() / (cardEndMs - cardStartMs).coerceAtLeast(1L)).coerceIn(0f, 1f),
                    alphaFactor = cardAlpha,
                    slideOffsetY = slideOffsetY,
                    bannerScale = 1f,
                    sheenProgress = -1f,
                    brandHandleText = handleText
                )
            }
        }

        canvas.restore()
    }

    private data class Quadruple(
        val idleAlpha: Float,
        val cardAlpha: Float,
        val startMs: Long,
        val endMs: Long
    )

    private fun sampleClipAmplitude(
        project: RhymeProject,
        relativeTimeMs: Long,
        clipDurationMs: Long,
        isLineActiveNow: Boolean
    ): Float {
        val env = project.audioEnvelope
        if (env.isNotEmpty() && clipDurationMs > 0L) {
            val pos = ((relativeTimeMs.toFloat() / clipDurationMs.toFloat()).coerceIn(0f, 1f)) * (env.size - 1)
            val idx0 = pos.toInt().coerceIn(0, env.lastIndex)
            val idx1 = (idx0 + 1).coerceIn(0, env.lastIndex)
            val frac = pos - idx0
            return (env[idx0] + (env[idx1] - env[idx0]) * frac).coerceIn(0.05f, 1f)
        }
        // Smooth deterministic cadence fallback for Preview before extraction or in tests
        val tSec = relativeTimeMs / 1000.0
        val wave = 0.5 + 0.35 * kotlin.math.sin(tSec * 9.5) + 0.15 * kotlin.math.cos(tSec * 19.0)
        val cadenceBoost = if (isLineActiveNow) 0.92f else 0.42f
        return (wave.toFloat().coerceIn(0.15f, 1f) * cadenceBoost).coerceIn(0.08f, 1f)
    }

    private fun drawLayer2IdleStrip(
        canvas: Canvas,
        width: Int,
        bandTop: Float,
        bandBottom: Float,
        scale: Float,
        project: RhymeProject,
        relativeTimeMs: Long,
        lyricTimeMs: Long,
        activePage: RhymePage?,
        activePageIndex: Int,
        totalPages: Int,
        alphaFactor: Float
    ) {
        val cardLeft = 32f * scale
        val cardRight = width - 32f * scale
        val stripTop = bandTop + 24f * scale
        val stripBottom = bandBottom - 24f * scale
        popupCardRect.set(cardLeft, stripTop, cardRight, stripBottom)

        popupBgPaint.color = applyAlpha(0xFF101520.toInt(), alphaFactor)
        popupBorderPaint.color = applyAlpha(0xFF1F2937.toInt(), alphaFactor)
        popupBorderPaint.strokeWidth = 1.5f * scale
        val radius = 20f * scale
        canvas.drawRoundRect(popupCardRect, radius, radius, popupBgPaint)
        canvas.drawRoundRect(popupCardRect, radius, radius, popupBorderPaint)

        val innerPadH = 26f * scale
        val contentLeft = cardLeft + innerPadH
        val contentRight = cardRight - innerPadH
        val topRowCenterY = stripTop + (stripBottom - stripTop) * 0.35f

        // Right-aligned PAGE X/Y pill
        val pageLabel = "PAGE ${activePageIndex + 1}/$totalPages"
        badgePaint.typeface = jetBrainsMonoBold
        badgePaint.textSize = 20f * scale
        badgePaint.color = applyAlpha(0xFFFDE047.toInt(), alphaFactor)
        val pageW = badgePaint.measureText(pageLabel)
        val pPadH = 14f * scale
        val pH = 36f * scale
        val pLeft = contentRight - pageW - pPadH * 2f
        pillRect.set(pLeft, topRowCenterY - pH / 2f, contentRight, topRowCenterY + pH / 2f)
        pillBgPaint.color = applyAlpha(0xFF1E293B.toInt(), alphaFactor)
        canvas.drawRoundRect(pillRect, 12f * scale, 12f * scale, pillBgPaint)
        val pFm = badgePaint.fontMetrics
        canvas.drawText(
            pageLabel,
            pillRect.left + pPadH,
            pillRect.centerY() - (pFm.ascent + pFm.descent) / 2f,
            badgePaint
        )

        // Left side: Audio-reactive equalizer bars + Channel handle / brand tag (no redundant battle title)
        val clipDur = project.clipDurationMs.coerceAtLeast(1L)
        val isLineActiveNow = activePage?.lines?.any { lyricTimeMs >= it.startMs && lyricTimeMs < it.endMs } == true
        val amp = sampleClipAmplitude(project, relativeTimeMs, clipDur, isLineActiveNow)
        val tSec = relativeTimeMs / 1000.0

        // Beat-Grid Kick/Snare Pulse (zero-allocation scalar math; skipped when muted by BeatBreak)
        var kickPulse = 0f
        var snarePulse = 0f
        val effBpm = project.effectiveBeatBpm
        if (project.hasBeatConfig && effBpm > 0f) {
            val lyricSec = lyricTimeMs / 1000.0
            var mutedByBreak = false
            for (bIdx in project.beatBreaks.indices) {
                val brk = project.beatBreaks[bIdx]
                if (brk.endSec > brk.startSec && lyricSec >= brk.startSec && lyricSec < brk.endSec) {
                    mutedByBreak = true
                    break
                }
            }
            if (!mutedByBreak) {
                val beatPeriodSec = 60.0 / (effBpm * project.beatSpeed.coerceIn(0.85f, 1.15f)).toDouble()
                val beatTimeSec = (lyricTimeMs - project.beatOffsetMs.coerceIn(-2000L, 2000L)) / 1000.0
                if (beatTimeSec >= 0.0 && beatPeriodSec > 0.1) {
                    val beatPos = beatTimeSec / beatPeriodSec
                    val beatFloor = kotlin.math.floor(beatPos)
                    val beatFrac = (beatPos - beatFloor).toFloat()
                    val beatInBar = ((beatFloor.toInt() % 4) + 4) % 4
                    val decayEnv = kotlin.math.exp(-beatFrac * 6.5).toFloat()
                    if (beatInBar == 0 || beatInBar == 2) {
                        kickPulse = decayEnv
                    } else {
                        snarePulse = decayEnv
                    }
                }
            }
        }

        val eqBarW = 5f * scale
        val eqGap = 4.5f * scale
        val eqMaxH = 34f * scale
        val eqMinH = 7f * scale
        var eqX = contentLeft

        val spectrum = project.spectrumEnvelope
        val hasSpectrum = spectrum.isNotEmpty()
        var specLowBand = kickPulse
        var specMidVoice = amp
        if (hasSpectrum) {
            val fPos = ((relativeTimeMs / 1000f) * 60f).coerceIn(0f, (spectrum.size - 1).toFloat())
            val i0 = fPos.toInt().coerceIn(0, spectrum.lastIndex)
            val i1 = (i0 + 1).coerceIn(0, spectrum.lastIndex)
            val frac = fPos - i0
            val f0 = spectrum[i0]
            val f1 = spectrum[i1]
            specLowBand = (f0.lowBand + (f1.lowBand - f0.lowBand) * frac).coerceIn(0f, 1f)
            specMidVoice = (f0.midVoice + (f1.midVoice - f0.midVoice) * frac).coerceIn(0f, 1f)
            for (b in 0 until 8) {
                val b0 = f0.bins.getOrElse(b) { specMidVoice }
                val b1 = f1.bins.getOrElse(b) { specMidVoice }
                interpolatedBins[b] = (b0 + (b1 - b0) * frac).coerceIn(0.05f, 1f)
            }
        }
        val effectiveKickGlow = maxOf(kickPulse, if (hasSpectrum) specLowBand else 0f)

        for (i in eqBarWeights.indices) {
            val barFrac = if (hasSpectrum) {
                val binPos = (i.toFloat() / (eqBarWeights.size - 1).coerceAtLeast(1)) * 7f
                val b0 = binPos.toInt().coerceIn(0, 7)
                val b1 = (b0 + 1).coerceIn(0, 7)
                val bf = binPos - b0
                val rawBin = interpolatedBins[b0] + (interpolatedBins[b1] - interpolatedBins[b0]) * bf
                val lowKickBoost = if (i < 4) effectiveKickGlow * 0.28f else snarePulse * 0.14f
                (rawBin * 0.88f + specMidVoice * 0.14f + lowKickBoost).coerceIn(0.12f, 1f)
            } else {
                val phaseOsc = (0.72f + 0.28f * kotlin.math.sin(tSec * 12.0 + i * 0.85).toFloat())
                val beatBoost = if (i < 6) kickPulse * 0.34f + snarePulse * 0.08f else snarePulse * 0.30f + kickPulse * 0.12f
                (amp * eqBarWeights[i] * phaseOsc + beatBoost).coerceIn(0.12f, 1f)
            }
            val barH = eqMinH + (eqMaxH - eqMinH) * barFrac
            eqBarRect.set(
                eqX,
                topRowCenterY - barH / 2f,
                eqX + eqBarW,
                topRowCenterY + barH / 2f
            )
            val barColor = if (i % 3 == 0) 0xFF22D3EE.toInt() else 0xFFFACC15.toInt()
            if (effectiveKickGlow > 0.32f && i < 6) {
                eqGlowPaint.color = applyAlpha(barColor, alphaFactor * (effectiveKickGlow - 0.32f) * 0.48f)
                pillGlowRect.set(
                    eqBarRect.left - 2.5f * scale,
                    eqBarRect.top - 3f * scale,
                    eqBarRect.right + 2.5f * scale,
                    eqBarRect.bottom + 3f * scale
                )
                canvas.drawRoundRect(pillGlowRect, (eqBarW + 5f * scale) / 2f, (eqBarW + 5f * scale) / 2f, eqGlowPaint)
            }
            eqBarPaint.color = applyAlpha(barColor, alphaFactor * (0.65f + 0.35f * barFrac))
            canvas.drawRoundRect(eqBarRect, eqBarW / 2f, eqBarW / 2f, eqBarPaint)
            eqX += eqBarW + eqGap
        }

        val handleText = project.resolveRhymeEqualizerHandle()
        watermarkPaint.typeface = plusJakartaBold
        watermarkPaint.textSize = 22f * scale
        watermarkPaint.color = applyAlpha(0xFFCBD5E1.toInt(), alphaFactor)
        val tagStart = eqX + 12f * scale
        val maxTagW = (pLeft - 16f * scale - tagStart).coerceAtLeast(80f * scale)
        val fittedTag = ellipsize(handleText, watermarkPaint, maxTagW)
        val wmFm = watermarkPaint.fontMetrics
        canvas.drawText(
            fittedTag,
            tagStart,
            topRowCenterY - (wmFm.ascent + wmFm.descent) / 2f,
            watermarkPaint
        )

        // Bottom row: time label + thin progress track
        val bottomRowCenterY = stripTop + (stripBottom - stripTop) * 0.74f
        val clampedTime = relativeTimeMs.coerceIn(0L, clipDur)
        val timeText = "${formatShortTime(clampedTime)} / ${formatShortTime(clipDur)}"
        badgePaint.typeface = jetBrainsMonoBold
        badgePaint.textSize = 18f * scale
        badgePaint.color = applyAlpha(0xFF94A3B8.toInt(), alphaFactor)
        val timeW = badgePaint.measureText(timeText)
        val timeFm = badgePaint.fontMetrics
        canvas.drawText(
            timeText,
            contentRight - timeW,
            bottomRowCenterY - (timeFm.ascent + timeFm.descent) / 2f,
            badgePaint
        )

        val trackLeft = contentLeft
        val trackRight = (contentRight - timeW - 18f * scale).coerceAtLeast(trackLeft + 80f * scale)
        val trackH = (8f * scale).coerceAtLeast(4f)
        val trackTop = bottomRowCenterY - trackH / 2f
        trackRect.set(trackLeft, trackTop, trackRight, trackTop + trackH)
        pillBgPaint.color = applyAlpha(0xFF1E293B.toInt(), alphaFactor)
        canvas.drawRoundRect(trackRect, trackH / 2f, trackH / 2f, pillBgPaint)

        val progressFrac = (clampedTime.toFloat() / clipDur.toFloat()).coerceIn(0f, 1f)
        val fillRight = (trackLeft + (trackRight - trackLeft) * progressFrac).coerceAtLeast(trackLeft + trackH)
        trackRect.set(trackLeft, trackTop, minOf(trackRight, fillRight), trackTop + trackH)
        progressAccentPaint.color = applyAlpha(0xFFFDE047.toInt(), alphaFactor)
        canvas.drawRoundRect(trackRect, trackH / 2f, trackH / 2f, progressAccentPaint)
    }

    private fun drawLayer2BannerCard(
        canvas: Canvas,
        width: Int,
        bandTop: Float,
        bandBottom: Float,
        scale: Float,
        pillLabel: String,
        headline: String,
        accentColor: Int,
        progressRemaining: Float,
        alphaFactor: Float,
        slideOffsetY: Float,
        bannerScale: Float = 1f,
        sheenProgress: Float = -1f,
        brandHandleText: String = ""
    ) {
        val cardLeft = 32f * scale
        val cardRight = width - 32f * scale
        val cardTop = bandTop + 16f * scale + slideOffsetY
        val cardBottom = bandBottom - 16f * scale + slideOffsetY
        if (cardBottom - cardTop < 90f * scale) return

        popupCardRect.set(cardLeft, cardTop, cardRight, cardBottom)
        popupBgPaint.color = applyAlpha(0xFF111827.toInt(), alphaFactor)
        popupBorderPaint.color = applyAlpha(accentColor, alphaFactor)
        popupBorderPaint.strokeWidth = 2.5f * scale
        val cardRadius = 22f * scale

        canvas.save()
        if (kotlin.math.abs(bannerScale - 1f) > 0.002f) {
            canvas.scale(bannerScale, bannerScale, popupCardRect.centerX(), popupCardRect.centerY())
        }

        popupClipPath.rewind()
        popupClipPath.addRoundRect(popupCardRect, cardRadius, cardRadius, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(popupClipPath)
        canvas.drawRect(popupCardRect, popupBgPaint)

        val contentLeft = cardLeft + 28f * scale
        val contentRight = cardRight - 28f * scale
        val maxTextW = (contentRight - contentLeft).coerceAtLeast(160f * scale)

        val pillH = 28f * scale
        val gapAfterPill = 10f * scale
        popupTitlePaint.typeface = spaceGroteskBold
        var titleSize = 37f * scale
        while (titleSize > 26f * scale) {
            popupTitlePaint.textSize = titleSize
            if (popupTitlePaint.measureText(headline) <= maxTextW) break
            titleSize -= 1.5f * scale
        }
        popupTitlePaint.textSize = titleSize
        val fittedHeadline = ellipsize(headline, popupTitlePaint, maxTextW)
        val titleFm = popupTitlePaint.fontMetrics
        val titleH = titleFm.descent - titleFm.ascent

        val totalStackH = pillH + gapAfterPill + titleH
        val availableH = (cardBottom - cardTop) - 10f * scale
        var cursorY = cardTop + ((availableH - totalStackH).coerceAtLeast(12f * scale)) / 2f

        var pillMaxRight = contentRight
        if (brandHandleText.isNotBlank()) {
            watermarkPaint.typeface = plusJakartaBold
            watermarkPaint.textSize = 16.5f * scale
            watermarkPaint.color = applyAlpha(0xFF94A3B8.toInt(), alphaFactor * 0.80f)
            val wmFitted = ellipsize(brandHandleText, watermarkPaint, maxTextW * 0.42f)
            val wmW = watermarkPaint.measureText(wmFitted)
            val wmFm = watermarkPaint.fontMetrics
            val wmCenterY = cursorY + pillH / 2f
            canvas.drawText(
                wmFitted,
                contentRight - wmW,
                wmCenterY - (wmFm.ascent + wmFm.descent) / 2f,
                watermarkPaint
            )
            pillMaxRight = (contentRight - wmW - 12f * scale).coerceAtLeast(contentLeft + 80f * scale)
        }

        badgePaint.typeface = jetBrainsMonoBold
        badgePaint.textSize = 17f * scale
        val pTextW = badgePaint.measureText(pillLabel)
        val pPadH = 12f * scale
        pillRect.set(contentLeft, cursorY, (contentLeft + pTextW + pPadH * 2f).coerceAtMost(pillMaxRight), cursorY + pillH)
        pillBgPaint.color = applyAlpha(accentColor, alphaFactor)
        canvas.drawRoundRect(pillRect, pillH / 2f, pillH / 2f, pillBgPaint)
        badgePaint.color = applyAlpha(0xFF0F172A.toInt(), alphaFactor)
        val bFm = badgePaint.fontMetrics
        canvas.drawText(
            pillLabel,
            pillRect.left + pPadH,
            pillRect.centerY() - (bFm.ascent + bFm.descent) / 2f,
            badgePaint
        )

        cursorY += pillH + gapAfterPill
        val titleBaseline = cursorY - titleFm.ascent
        drawPlainRunsWithEmoji(
            canvas = canvas,
            text = fittedHeadline,
            startX = contentLeft,
            baselineY = titleBaseline,
            textPaint = popupTitlePaint,
            textColor = applyAlpha(0xFFF8FAFC.toInt(), alphaFactor),
            alphaFactor = alphaFactor
        )

        // Angled white sheen sweep across Opening Hook banner
        if (sheenProgress in 0f..1f) {
            val sheenW = 140f * scale
            if (kotlin.math.abs(cachedSheenWidth - sheenW) > 1f) {
                cachedSheenWidth = sheenW
                bannerSheenPaint.shader = LinearGradient(
                    0f,
                    0f,
                    sheenW,
                    0f,
                    intArrayOf(0x00FFFFFF, 0x38FFFFFF, 0x00FFFFFF),
                    floatArrayOf(0f, 0.5f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            val sweepX = (cardLeft - sheenW * 1.4f) + ((cardRight - cardLeft) + sheenW * 2.8f) * sheenProgress
            canvas.save()
            canvas.translate(sweepX, cardTop - 20f * scale)
            canvas.rotate(18f)
            sheenRect.set(0f, 0f, sheenW, (cardBottom - cardTop) * 1.8f)
            canvas.drawRect(sheenRect, bannerSheenPaint)
            canvas.restore()
        }

        // Bottom remaining duration bar
        val barH = (5.5f * scale).coerceAtLeast(3f)
        countdownRect.set(cardLeft, cardBottom - barH, cardRight, cardBottom)
        countdownTrackPaint.color = applyAlpha(0xFF1E293B.toInt(), alphaFactor)
        canvas.drawRect(countdownRect, countdownTrackPaint)
        countdownRect.set(cardLeft, cardBottom - barH, cardLeft + (cardRight - cardLeft) * progressRemaining.coerceIn(0f, 1f), cardBottom)
        countdownFillPaint.color = applyAlpha(accentColor, alphaFactor)
        canvas.drawRect(countdownRect, countdownFillPaint)

        canvas.restore()
        canvas.drawRoundRect(popupCardRect, cardRadius, cardRadius, popupBorderPaint)
        canvas.restore()
    }

    private fun drawRhymeExplainerCard(
        canvas: Canvas,
        width: Int,
        bandTop: Float,
        bandBottom: Float,
        scale: Float,
        popup: RhymePopup,
        lyricTimeMs: Long,
        alphaFactor: Float,
        slideOffsetY: Float,
        brandHandleText: String = ""
    ) {
        val cardLeft = 32f * scale
        val cardRight = width - 32f * scale
        val cardTop = bandTop + 14f * scale + slideOffsetY
        val cardBottom = bandBottom - 14f * scale + slideOffsetY
        if (cardBottom - cardTop < 90f * scale) return

        popupCardRect.set(cardLeft, cardTop, cardRight, cardBottom)
        popupBgPaint.color = 0xFF111827.toInt() // Strictly opaque surface -> zero bleed-through
        popupBorderPaint.color = applyAlpha(0xFFFACC15.toInt(), alphaFactor)
        popupBorderPaint.strokeWidth = 2.5f * scale
        val cardRadius = 22f * scale

        popupClipPath.rewind()
        popupClipPath.addRoundRect(popupCardRect, cardRadius, cardRadius, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(popupClipPath)
        canvas.drawRect(popupCardRect, popupBgPaint)

        // Check resolved image from Vault/local path (never reload per frame; cached Bitmap; hide slot if blank/unavailable)
        val bmp = if (!popup.imageFilename.isNullOrBlank()) {
            popup.imageUri?.let { resolveOrDecodePopupBitmap(it) }?.takeIf { !it.isRecycled }
        } else {
            null
        }

        val countdownH = (6f * scale).coerceAtLeast(3.5f)
        val textLeft: Float
        if (bmp != null) {
            val thumbSize = (148f * scale).coerceAtMost((cardBottom - countdownH - cardTop) - 20f * scale)
            val thumbRadius = 16f * scale
            val thumbLeft = cardLeft + 22f * scale
            val usableTop = cardTop + 4f * scale
            val usableBottom = cardBottom - countdownH - 4f * scale
            val thumbTop = (usableTop + usableBottom - thumbSize) / 2f
            popupThumbRect.set(thumbLeft, thumbTop, thumbLeft + thumbSize, thumbTop + thumbSize)

            // CENTER_CROP square source rect so portrait/landscape images never stretch
            val bw = bmp.width
            val bh = bmp.height
            if (bw > bh) {
                val xOff = (bw - bh) / 2
                popupSrcRect.set(xOff, 0, xOff + bh, bh)
            } else {
                val yOff = (bh - bw) / 2
                popupSrcRect.set(0, yOff, bw, yOff + bw)
            }

            popupBitmapPaint.alpha = (alphaFactor * 255f).roundToInt().coerceIn(0, 255)
            popupIconPath.rewind()
            popupIconPath.addRoundRect(popupThumbRect, thumbRadius, thumbRadius, Path.Direction.CW)
            canvas.save()
            canvas.clipPath(popupIconPath)
            canvas.drawBitmap(bmp, popupSrcRect, popupThumbRect, popupBitmapPaint)
            canvas.restore()

            // Crisp 2.5px #FACC15 outer + subtle white highlight border
            pillBorderPaint.color = applyAlpha(0xFFFACC15.toInt(), alphaFactor)
            pillBorderPaint.strokeWidth = (2.5f * scale).coerceAtLeast(1.5f)
            canvas.drawRoundRect(popupThumbRect, thumbRadius, thumbRadius, pillBorderPaint)

            val innerInset = (1.5f * scale).coerceAtLeast(1f)
            pillRect.set(
                popupThumbRect.left + innerInset,
                popupThumbRect.top + innerInset,
                popupThumbRect.right - innerInset,
                popupThumbRect.bottom - innerInset
            )
            pillBorderPaint.color = applyAlpha(0xAAFFFFFF.toInt(), alphaFactor)
            pillBorderPaint.strokeWidth = (1f * scale).coerceAtLeast(0.75f)
            canvas.drawRoundRect(pillRect, (thumbRadius - innerInset).coerceAtLeast(2f), (thumbRadius - innerInset).coerceAtLeast(2f), pillBorderPaint)

            textLeft = popupThumbRect.right + 20f * scale
        } else {
            // No image (or blank popup_img): hide thumbnail completely and expand across full card width
            textLeft = cardLeft + 26f * scale
        }

        val textRight = cardRight - 22f * scale
        val textMaxW = (textRight - textLeft).coerceAtLeast(140f * scale)

        // Prepare Pill + Title + wrapped Subtitle cleanly fitting above the bottom countdown bar
        val pillH = 26f * scale
        val gapAfterPill = 7f * scale
        val gapAfterTitle = 5f * scale
        val maxContentBottom = cardBottom - countdownH - 8f * scale
        val availableCardH = (maxContentBottom - (cardTop + 8f * scale)).coerceAtLeast(60f * scale)

        val heading = popup.title.ifBlank {
            popup.imageFilename?.substringBeforeLast('.')?.replace('_', ' ') ?: "Punchline Reference"
        }.replace("->", "→")
        popupTitlePaint.typeface = spaceGroteskBold
        var titleSize = 34f * scale
        while (titleSize > 25f * scale) {
            popupTitlePaint.textSize = titleSize
            if (popupTitlePaint.measureText(heading) <= textMaxW) break
            titleSize -= 1.5f * scale
        }
        popupTitlePaint.textSize = titleSize
        val fittedHeading = ellipsize(heading, popupTitlePaint, textMaxW)
        val titleFm = popupTitlePaint.fontMetrics
        val titleH = titleFm.descent - titleFm.ascent

        val subText = popup.subtitle.trim().replace("->", "→")
        popupSubPaint.typeface = plusJakartaMedium
        var subSize = 25f * scale
        var wrappedSub = if (subText.isNotEmpty()) wrapPlainText(subText, popupSubPaint.apply { textSize = subSize }, textMaxW) else emptyList()
        while (wrappedSub.size > 2 && subSize > 21f * scale) {
            subSize -= 2f * scale
            popupSubPaint.textSize = subSize
            wrappedSub = wrapPlainText(subText, popupSubPaint, textMaxW)
        }
        popupSubPaint.textSize = subSize
        val subFm = popupSubPaint.fontMetrics
        val subLineH = (subFm.descent - subFm.ascent) + 2f * scale
        val maxSubLines = (((availableCardH - pillH - gapAfterPill - titleH - gapAfterTitle) / subLineH).toInt())
            .coerceIn(0, 3)
        wrappedSub = if (maxSubLines > 0) wrappedSub.take(maxSubLines) else emptyList()
        val subBlockH = if (wrappedSub.isEmpty()) 0f else (wrappedSub.size * subLineH + gapAfterTitle)

        val totalStackH = pillH + gapAfterPill + titleH + subBlockH
        var cursorY = (cardTop + 8f * scale) + ((availableCardH - totalStackH).coerceAtLeast(0f)) / 2f

        // 1) Optional subtle accent icon (when no thumbnail) + PUNCHLINE EXPLAINER pill
        var pillLeft = textLeft
        if (bmp == null) {
            val iconSize = pillH
            val iconCenterX = textLeft + iconSize / 2f
            val iconCenterY = cursorY + iconSize / 2f
            markerPaint.color = applyAlpha(0x33FACC15.toInt(), alphaFactor)
            canvas.drawCircle(iconCenterX, iconCenterY, iconSize / 2f, markerPaint)
            val r = iconSize * 0.28f
            popupIconPath.rewind()
            popupIconPath.moveTo(iconCenterX + r * 0.20f, iconCenterY - r * 1.10f)
            popupIconPath.lineTo(iconCenterX - r * 0.65f, iconCenterY + r * 0.10f)
            popupIconPath.lineTo(iconCenterX + r * 0.05f, iconCenterY + r * 0.10f)
            popupIconPath.lineTo(iconCenterX - r * 0.20f, iconCenterY + r * 1.10f)
            popupIconPath.lineTo(iconCenterX + r * 0.65f, iconCenterY - r * 0.10f)
            popupIconPath.lineTo(iconCenterX - r * 0.05f, iconCenterY - r * 0.10f)
            popupIconPath.close()
            markerPaint.color = applyAlpha(0xFFFACC15.toInt(), alphaFactor)
            canvas.drawPath(popupIconPath, markerPaint)
            pillLeft = textLeft + iconSize + 10f * scale
        }

        var pillMaxRight = textRight
        if (brandHandleText.isNotBlank()) {
            watermarkPaint.typeface = plusJakartaBold
            watermarkPaint.textSize = 15.5f * scale
            watermarkPaint.color = applyAlpha(0xFF94A3B8.toInt(), alphaFactor * 0.80f)
            val wmFitted = ellipsize(brandHandleText, watermarkPaint, (textMaxW * 0.42f).coerceAtLeast(60f * scale))
            val wmW = watermarkPaint.measureText(wmFitted)
            val wmFm = watermarkPaint.fontMetrics
            val wmCenterY = cursorY + pillH / 2f
            canvas.drawText(
                wmFitted,
                textRight - wmW,
                wmCenterY - (wmFm.ascent + wmFm.descent) / 2f,
                watermarkPaint
            )
            pillMaxRight = (textRight - wmW - 10f * scale).coerceAtLeast(pillLeft + 70f * scale)
        }

        val pillLabel = "PUNCHLINE EXPLAINER"
        badgePaint.typeface = jetBrainsMonoBold
        badgePaint.textSize = 16f * scale
        val pillTextW = badgePaint.measureText(pillLabel)
        val pillPadH = 12f * scale
        pillRect.set(pillLeft, cursorY, (pillLeft + pillTextW + pillPadH * 2f).coerceAtMost(pillMaxRight), cursorY + pillH)
        pillBgPaint.color = applyAlpha(0xFFFACC15.toInt(), alphaFactor)
        canvas.drawRoundRect(pillRect, pillH / 2f, pillH / 2f, pillBgPaint)
        badgePaint.color = applyAlpha(0xFF0F172A.toInt(), alphaFactor)
        val bFm = badgePaint.fontMetrics
        val fittedPillLabel = ellipsize(pillLabel, badgePaint, (pillRect.width() - pillPadH * 2f).coerceAtLeast(24f * scale))
        canvas.drawText(
            fittedPillLabel,
            pillRect.left + pillPadH,
            pillRect.centerY() - (bFm.ascent + bFm.descent) / 2f,
            badgePaint
        )

        cursorY += pillH + gapAfterPill

        // 2) Bold Title (color-safe emoji runs)
        val titleBaseline = cursorY - titleFm.ascent
        drawPlainRunsWithEmoji(
            canvas = canvas,
            text = fittedHeading,
            startX = textLeft,
            baselineY = titleBaseline,
            textPaint = popupTitlePaint,
            textColor = applyAlpha(0xFFF8FAFC.toInt(), alphaFactor),
            alphaFactor = alphaFactor
        )
        cursorY += titleH + gapAfterTitle

        // 3) Wrapped Subtitle cleanly contained above bottom countdown bar (color-safe emoji runs)
        if (wrappedSub.isNotEmpty()) {
            val subColor = applyAlpha(0xFFE2E8F0.toInt(), alphaFactor)
            for (line in wrappedSub) {
                val subBaseline = cursorY - subFm.ascent
                if (subBaseline + subFm.descent <= maxContentBottom + 2f * scale) {
                    drawPlainRunsWithEmoji(
                        canvas = canvas,
                        text = line,
                        startX = textLeft,
                        baselineY = subBaseline,
                        textPaint = popupSubPaint,
                        textColor = subColor,
                        alphaFactor = alphaFactor
                    )
                }
                cursorY += subLineH
            }
        }

        // 4) Sleek bottom countdown bar showing remaining popup duration
        val totalPopupDur = (popup.endMs - popup.startMs).coerceAtLeast(1L).toFloat()
        val remainingFrac = ((popup.endMs - lyricTimeMs).toFloat() / totalPopupDur).coerceIn(0f, 1f)
        countdownRect.set(cardLeft, cardBottom - countdownH, cardRight, cardBottom)
        countdownTrackPaint.color = applyAlpha(0xFF1E293B.toInt(), alphaFactor)
        canvas.drawRect(countdownRect, countdownTrackPaint)
        countdownRect.set(cardLeft, cardBottom - countdownH, cardLeft + (cardRight - cardLeft) * remainingFrac, cardBottom)
        countdownFillPaint.color = applyAlpha(0xFFFACC15.toInt(), alphaFactor)
        canvas.drawRect(countdownRect, countdownFillPaint)

        canvas.restore()
        canvas.drawRoundRect(popupCardRect, cardRadius, cardRadius, popupBorderPaint)
    }

    private fun drawPlainRunsWithEmoji(
        canvas: Canvas,
        text: String,
        startX: Float,
        baselineY: Float,
        textPaint: Paint,
        textColor: Int,
        alphaFactor: Float
    ) {
        if (!EmojiRunSplitter.containsEmoji(text)) {
            textPaint.color = textColor
            canvas.drawText(text, startX, baselineY, textPaint)
            return
        }
        emojiPaint.typeface = textPaint.typeface
        emojiPaint.textSize = textPaint.textSize
        var x = startX
        for (run in EmojiRunSplitter.splitRuns(text)) {
            if (run.isEmoji) {
                emojiPaint.color = applyAlpha(0xFFFFFFFF.toInt(), alphaFactor)
                canvas.drawText(run.text, x, baselineY, emojiPaint)
                x += emojiPaint.measureText(run.text)
            } else {
                textPaint.color = textColor
                canvas.drawText(run.text, x, baselineY, textPaint)
                x += textPaint.measureText(run.text)
            }
        }
    }

    private fun formatShortTime(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val mins = totalSec / 60L
        val secs = totalSec % 60L
        return String.format(java.util.Locale.US, "%02d:%02d", mins, secs)
    }

    private fun resolveOrDecodePopupBitmap(uriString: String): Bitmap? {
        if (popupBitmapCache.containsKey(uriString)) {
            return popupBitmapCache[uriString]
        }
        val decoded = try {
            val uri = if (uriString.startsWith("/")) {
                Uri.fromFile(java.io.File(uriString))
            } else {
                Uri.parse(uriString)
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            appContext.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            var inSample = 1
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
            while (maxDim / inSample > 320) {
                inSample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = inSample.coerceAtLeast(1) }
            appContext.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            }
        } catch (_: Exception) {
            null
        }
        popupBitmapCache[uriString] = decoded
        return decoded
    }

    private fun drawMovieRecap(
        canvas: Canvas,
        width: Int,
        height: Int,
        relativeTimeMs: Long,
        project: RhymeProject,
        clearBottomToTransparent: Boolean
    ) {
        val uiScale = minOf(width, height) / 1080f
        val isVertical = project.outputAspectRatio == AspectRatioMode.VERTICAL_9_16

        if (isVertical && project.recapFraming == RecapFraming.LETTERBOX_DARK) {
            val videoH = width * (9f / 16f)
            val topBarBottom = ((height - videoH) / 2f).coerceAtLeast(0f)
            val bottomBarTop = (topBarBottom + videoH).coerceAtMost(height.toFloat())
            bgPaint.color = 0xFF0A0C10.toInt()
            canvas.drawRect(0f, 0f, width.toFloat(), topBarBottom, bgPaint)
            canvas.drawRect(0f, bottomBarTop, width.toFloat(), height.toFloat(), bgPaint)

            if (clearBottomToTransparent) {
                canvas.drawRect(0f, topBarBottom, width.toFloat(), bottomBarTop, clearPaint)
            }

            if (!clearBottomToTransparent) {
                when (project.recapColorPreset) {
                    RecapColorPreset.CLEAN -> Unit
                    RecapColorPreset.CINEMATIC_WARM -> {
                        bgPaint.color = 0x22D97706.toInt()
                        canvas.drawRect(0f, topBarBottom, width.toFloat(), bottomBarTop, bgPaint)
                    }
                    RecapColorPreset.NOIR -> {
                        bgPaint.color = 0x440F172A.toInt()
                        canvas.drawRect(0f, topBarBottom, width.toFloat(), bottomBarTop, bgPaint)
                    }
                }
            }

            dividerPaint.color = 0xFF1F2636.toInt()
            canvas.drawRect(0f, topBarBottom - 2f * uiScale, width.toFloat(), topBarBottom, dividerPaint)
            canvas.drawRect(0f, bottomBarTop, width.toFloat(), bottomBarTop + 2f * uiScale, dividerPaint)
        } else if (!clearBottomToTransparent && project.recapColorPreset != RecapColorPreset.CLEAN) {
            bgPaint.color = if (project.recapColorPreset == RecapColorPreset.CINEMATIC_WARM) 0x22D97706.toInt() else 0x440F172A.toInt()
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)
        }

        // Top safe hook title & badge
        val topPad = if (isVertical) 105f * uiScale else 44f * uiScale
        val padH = 48f * uiScale
        if (project.title.isNotBlank()) {
            emceePaint.typeface = spaceGroteskBold
            emceePaint.textSize = if (isVertical) 40f * uiScale else 36f * uiScale
            emceePaint.color = 0xFFF8FAFC.toInt()
            val maxW = width - padH * 2f
            val headline = ellipsize(project.title.uppercase(), emceePaint, maxW)
            val headlineW = emceePaint.measureText(headline)
            val fm = emceePaint.fontMetrics
            val boxH = (fm.descent - fm.ascent) + 26f * uiScale
            val left = (width - headlineW) / 2f - 24f * uiScale
            val right = (width + headlineW) / 2f + 24f * uiScale
            pillRect.set(left.coerceAtLeast(padH), topPad, right.coerceAtMost(width - padH), topPad + boxH)
            pillBgPaint.color = 0xCC0A0C10.toInt()
            pillBorderPaint.color = 0xFF22D3EE.toInt()
            pillBorderPaint.strokeWidth = 2f * uiScale
            canvas.drawRoundRect(pillRect, 18f * uiScale, 18f * uiScale, pillBgPaint)
            canvas.drawRoundRect(pillRect, 18f * uiScale, 18f * uiScale, pillBorderPaint)
            val baseline = pillRect.centerY() - (fm.ascent + fm.descent) / 2f
            canvas.drawText(headline, pillRect.centerX() - headlineW / 2f, baseline, emceePaint)
        }

        if (project.watermark.isNotBlank()) {
            watermarkPaint.typeface = plusJakartaMedium
            watermarkPaint.textSize = 22f * uiScale
            watermarkPaint.color = 0xCCCBD5E1.toInt()
            val wmW = watermarkPaint.measureText(project.watermark)
            canvas.drawText(project.watermark, width - padH - wmW, topPad - 12f * uiScale, watermarkPaint)
        }

        // Resolve active scene and draw burned-in bottom-safe captions
        if (project.recapCaptionsEnabled) {
            val activeSceneInfo = resolveActiveRecapScene(project.scenes, relativeTimeMs)
            if (activeSceneInfo != null) {
                val (scene, offsetInSceneMs) = activeSceneInfo
                val chunks = MovieRecapDurationFitter.buildTimedCaptionChunks(
                    narration = scene.narration,
                    durationMs = scene.activeDurationMs
                )
                val activeChunk = chunks.firstOrNull { (s, e, _) ->
                    offsetInSceneMs >= s && offsetInSceneMs < e
                } ?: chunks.lastOrNull()
                if (activeChunk != null && activeChunk.third.isNotBlank()) {
                    val captionCenterY = if (isVertical) height * 0.77f else height * 0.84f
                    drawBottomCaptionPill(
                        canvas = canvas,
                        width = width,
                        centerY = captionCenterY,
                        scale = uiScale,
                        text = activeChunk.third,
                        accentColor = 0xFFFDE047.toInt()
                    )
                }
            }
        }

        val clipDur = project.clipDurationMs.coerceAtLeast(1L)
        val frac = (relativeTimeMs.toFloat() / clipDur.toFloat()).coerceIn(0f, 1f)
        progressAccentPaint.color = 0xFF22D3EE.toInt()
        canvas.drawRect(0f, height - 6f * uiScale, width * frac, height.toFloat(), progressAccentPaint)
    }

    private fun resolveActiveRecapScene(
        scenes: List<RecapScene>,
        relativeTimeMs: Long
    ): Pair<RecapScene, Long>? {
        if (scenes.isEmpty()) return null
        var cursor = 0L
        for (scene in scenes) {
            val dur = scene.activeDurationMs
            if (relativeTimeMs >= cursor && relativeTimeMs < cursor + dur) {
                return scene to (relativeTimeMs - cursor)
            }
            cursor += dur
        }
        val last = scenes.last()
        return last to (last.activeDurationMs - 1L).coerceAtLeast(0L)
    }

    private fun drawRanking(
        canvas: Canvas,
        width: Int,
        height: Int,
        relativeTimeMs: Long,
        project: RhymeProject
    ) {
        val scale = width / 1080f
        val headerBottom = RankingLayoutHelper.computeTopBarHeight(width, height, project.cleanMinimalFrame)

        val timeline = RankingTimelinePlan.build(project)
        val slots = timeline.slots
        val inTeaser = RankingTimelinePlan.isInTeaserFlash(timeline, relativeTimeMs)
        val activeSlot = if (inTeaser) null else RankingTimelineHelper.resolveActiveSlot(slots, relativeTimeMs)
        val isBlackFlash = activeSlot != null && RankingTimelineHelper.isInBlackFlash(activeSlot, relativeTimeMs)
        val inFreeze = RankingTimelinePlan.isInFreezeHold(activeSlot, relativeTimeMs)
        val whiteIntroCardActive = !inTeaser && !isBlackFlash &&
            RankingTimelinePlan.isInWhiteCardIntroPhase(activeSlot, relativeTimeMs, project.autoTeaserEnabled)
        val inPostClipMeme = !inTeaser && !isBlackFlash && !whiteIntroCardActive &&
            RankingTimelinePlan.isInPostClipMemePhase(activeSlot, relativeTimeMs)
        val isInPhaseB = activeSlot != null && RankingTimelinePlan.isInPhaseBClip(activeSlot, relativeTimeMs)
        val clipElapsed = if (isInPhaseB && activeSlot != null) {
            RankingTimelinePlan.mapOutputMsToSourceClipElapsedMs(activeSlot, relativeTimeMs)
        } else {
            -1L
        }
        val cutawayFullActive = !inTeaser && !isBlackFlash && !whiteIntroCardActive && !inPostClipMeme &&
            activeSlot != null && clipElapsed >= 0L &&
            RankingV36FxDrawer.isCutawayFullActive(activeSlot, clipElapsed)
        val climaxBwWindow = if (!inTeaser && !isBlackFlash && !inPostClipMeme && activeSlot != null) {
            RankingTimelinePlan.resolveClimaxBwWindowMs(activeSlot.item, project.sfxVolume)
        } else {
            null
        }
        val totalSlotsForLayout = maxOf(
            project.rankingTotalSlots,
            slots.maxOfOrNull { it.item.rank } ?: 1
        ).coerceIn(1, 10)
        val sideGeo = RankingLayoutHelper.computeSideListGeometry(
            totalSlots = totalSlotsForLayout,
            width = width,
            height = height,
            hostMascotEnabled = project.hostMascotEnabled,
            cleanMinimalFrame = project.cleanMinimalFrame
        )
        val sideListRightX = sideGeo.listX + 270f * scale
        val v35OverdriveActive = project.autoTeaserEnabled ||
            project.freezeSpotlightEnabled ||
            project.cardTakeoverEnabled ||
            project.hostRoamingEnabled ||
            project.viewportTexture != ViewportTexture.NONE

        val episode = if (project.heavyEditPolish || project.hostMascotEnabled || v35OverdriveActive ||
            (activeSlot != null && (activeSlot.item.memeOverlays.isNotEmpty() || activeSlot.item.postClipMeme != null))
        ) {
            rankingHostDrawer.resolveEpisode(project, slots)
        } else {
            null
        }
        val activeTheme = episode?.theme ?: HostTheme.SIGNATURE
        val activeClipChoreo = if (activeSlot != null && episode != null) {
            episode.clips.getOrNull(activeSlot.displayOrderIndex)
        } else {
            null
        }

        // LAYER 1: Video Viewport Overlays strictly inside Y = headerBottom..1920
        if (inTeaser && timeline.teaserSegment != null) {
            rankingHeavyFxDrawer.drawTeaserColdOpenOverlay(
                canvas = canvas,
                width = width,
                height = height,
                headerBottom = headerBottom,
                teaserSeg = timeline.teaserSegment,
                theme = activeTheme,
                relativeTimeMs = relativeTimeMs
            )
        } else if (isBlackFlash) {
            bgPaint.color = if (project.flashStyle == RankingFlashStyle.WHITE_BLOOM) {
                0xFFFFFFFF.toInt()
            } else {
                0xFF000000.toInt()
            }
            canvas.drawRect(0f, headerBottom, width.toFloat(), height.toFloat(), bgPaint)
        } else if (inPostClipMeme && activeSlot != null) {
            // Phase C: 100% opaque center-cropped Post-Clip Reaction Image filling ONLY video viewport (Top Bar & 1..N list remain ON TOP)
            rankingV36FxDrawer.drawPostClipMemeOverlay(
                canvas = canvas,
                width = width,
                height = height,
                headerBottom = headerBottom,
                slot = activeSlot,
                relativeTimeMs = relativeTimeMs,
                predecodedBitmaps = predecodedMemeBitmaps,
                theme = activeTheme
            )
        } else if (!whiteIntroCardActive) {
            // Layer 1b: V3.6 Vault / Cloudflare AI Meme Overlays strictly BELOW Top Bar, 1..N list, clip_caption & Host
            if (activeSlot != null && clipElapsed >= 0L) {
                val hostOnRight = project.hostMascotEnabled && project.hostRoamingEnabled &&
                    ((activeClipChoreo?.setupAnchor?.centerXNorm ?: 0f) > 0.5f)
                rankingV36FxDrawer.drawMemeOverlays(
                    canvas = canvas,
                    width = width,
                    height = height,
                    headerBottom = headerBottom,
                    slot = activeSlot,
                    clipElapsedMs = clipElapsed,
                    sideListRightX = if (project.rankingStyle == RankingStyle.SIDE_LIST) sideListRightX else 48f * scale,
                    hostOnRightSide = hostOnRight,
                    predecodedBitmaps = predecodedMemeBitmaps,
                    theme = activeTheme,
                    relativeTimeMs = relativeTimeMs
                )
            }

            if (project.heavyEditPolish) {
                rankingHostDrawer.drawHeavyEditViewportOverlay(
                    canvas = canvas,
                    width = width,
                    height = height,
                    headerBottom = headerBottom,
                    project = project,
                    slots = slots,
                    relativeTimeMs = relativeTimeMs,
                    cleanMinimalFrame = project.cleanMinimalFrame
                )
            }
            if ((project.heavyEditPolish || v35OverdriveActive) && activeSlot != null && activeClipChoreo != null) {
                val effectiveBeatOffsetMs = activeClipChoreo.highlightBeatOffsetMs.takeIf { it >= 0L }
                    ?: if (activeSlot.item.impactFx != RankingImpactFx.NONE || v35OverdriveActive) {
                        activeClipChoreo.punchlineBeatOffsetMs
                    } else {
                        -1L
                    }
                rankingHeavyFxDrawer.drawProCutAndChromaticOverlay(
                    canvas = canvas,
                    width = width,
                    height = height,
                    headerBottom = headerBottom,
                    clipElapsedMs = clipElapsed.coerceAtLeast(0L),
                    cutTransition = activeClipChoreo.cutTransition,
                    highlightBeatOffsetMs = effectiveBeatOffsetMs,
                    theme = activeTheme,
                    slotIndex = activeSlot.displayOrderIndex,
                    hasTeaser = timeline.teaserSegment != null,
                    heavyEditOrOverdrive = project.heavyEditPolish || v35OverdriveActive,
                    cleanMinimalFrame = project.cleanMinimalFrame
                )
            }
            if (project.viewportTexture != ViewportTexture.NONE) {
                rankingHeavyFxDrawer.drawViewportTexture(
                    canvas = canvas,
                    width = width,
                    height = height,
                    headerBottom = headerBottom,
                    texture = project.viewportTexture,
                    theme = activeTheme,
                    relativeTimeMs = relativeTimeMs
                )
            }
            if (project.visualShieldEnabled && project.viewportTexture != ViewportTexture.FILM_GRAIN) {
                rankingHeavyFxDrawer.drawVisualShieldMicroGrain(
                    canvas = canvas,
                    width = width,
                    height = height,
                    headerBottom = headerBottom,
                    relativeTimeMs = relativeTimeMs
                )
            }

            // V3.6 White Bloom exposure flash on transitions & climax beats
            rankingV36FxDrawer.drawWhiteBloomFlash(
                canvas = canvas,
                width = width,
                height = height,
                headerBottom = headerBottom,
                slot = activeSlot,
                clipElapsedMs = clipElapsed,
                flashStyle = project.flashStyle,
                climaxBwWindow = climaxBwWindow,
                hasTeaser = timeline.teaserSegment != null
            )

            // LAYER 2: Floating Card Takeover Backdrop (drawn BELOW spotlight, host, top bar & rank list)
            if (!project.cleanMinimalFrame && v35OverdriveActive && activeSlot != null && !inFreeze &&
                rankingHeavyFxDrawer.isFloatingCardTakeoverWindow(project, slots, activeSlot, relativeTimeMs)
            ) {
                rankingHeavyFxDrawer.drawFloatingCardTakeoverBackdrop(
                    canvas = canvas,
                    width = width,
                    height = height,
                    headerBottom = headerBottom,
                    theme = activeTheme,
                    slotIndex = activeSlot.displayOrderIndex,
                    relativeTimeMs = relativeTimeMs
                )
            }

            // LAYER 3: Freeze-Frame Spotlight Dimmer + Crisp Clear Hole (drawn BELOW host, top bar & rank list)
            if (v35OverdriveActive && inFreeze && activeSlot != null) {
                rankingHeavyFxDrawer.drawFreezeSpotlightOverlay(
                    canvas = canvas,
                    width = width,
                    height = height,
                    headerBottom = headerBottom,
                    slot = activeSlot,
                    theme = activeTheme,
                    relativeTimeMs = relativeTimeMs
                )
            }
        }

        // LAYER 4: Focus Callout + Climax B&W Emoji Pop + Host Mascot + Kinetic Comic Stamps + Kinetic Bottom Captions + Watermark + Commentary
        if (!inTeaser && !isBlackFlash && !whiteIntroCardActive) {
            if (!inPostClipMeme && !cutawayFullActive && activeSlot != null && clipElapsed >= 0L) {
                rankingV36FxDrawer.drawFocusCallout(
                    canvas = canvas,
                    width = width,
                    height = height,
                    headerBottom = headerBottom,
                    slot = activeSlot,
                    clipElapsedMs = clipElapsed,
                    cleanMinimalFrame = project.cleanMinimalFrame
                )
            }

            if (!inPostClipMeme) {
                rankingV36FxDrawer.drawClimaxBwEmojiPop(
                    canvas = canvas,
                    width = width,
                    height = height,
                    headerBottom = headerBottom,
                    slot = activeSlot,
                    clipElapsedMs = clipElapsed,
                    climaxBwWindow = climaxBwWindow
                )

                rankingHostDrawer.drawHost(
                    canvas = canvas,
                    width = width,
                    height = height,
                    relativeTimeMs = relativeTimeMs,
                    project = project,
                    slots = slots
                )
            }

            if (!inPostClipMeme &&
                (v35OverdriveActive || project.heavyEditPolish) &&
                project.showCommentaryCaptions &&
                activeSlot != null &&
                activeClipChoreo != null &&
                !cutawayFullActive &&
                isInPhaseB &&
                (v35OverdriveActive || activeSlot.item.highlightBeatSec >= 0f || activeSlot.item.impactFx != RankingImpactFx.NONE)
            ) {
                val stampBeatMs = activeClipChoreo.highlightBeatOffsetMs.takeIf { it >= 0L }
                    ?: activeClipChoreo.punchlineBeatOffsetMs
                val resolvedHostAnchor = if (project.hostRoamingEnabled) activeClipChoreo.setupAnchor else HostAnchor.LOWER_LEFT_CORNER
                rankingHeavyFxDrawer.drawKineticComicStamp(
                    canvas = canvas,
                    width = width,
                    height = height,
                    headerBottom = headerBottom,
                    stamp = activeClipChoreo.kineticStamp,
                    clipElapsedMs = clipElapsed.coerceAtLeast(0L),
                    punchlineBeatMs = stampBeatMs,
                    theme = activeTheme,
                    slotIndex = activeSlot.displayOrderIndex,
                    hostAnchor = resolvedHostAnchor
                )
            }

            val showKineticBottom = !inPostClipMeme &&
                !cutawayFullActive &&
                activeSlot != null &&
                !activeSlot.item.whiteIntroCard &&
                project.effectiveKineticBottomCaptions &&
                isInPhaseB &&
                activeSlot.item.commentary.isNotBlank()
            if (showKineticBottom) {
                rankingV36FxDrawer.drawKineticBottomCaptions(
                    canvas = canvas,
                    width = width,
                    height = height,
                    slot = activeSlot,
                    relativeTimeMs = relativeTimeMs,
                    ttsSpeed = project.ttsSpeed,
                    clipElapsedMs = clipElapsed
                )
            }

            if (project.brandWatermark.isNotBlank()) {
                rankingV36FxDrawer.drawBrandWatermark(
                    canvas = canvas,
                    width = width,
                    height = height,
                    watermarkText = project.brandWatermark
                )
            }

            if (activeSlot != null && !inPostClipMeme && !showKineticBottom) {
                if (activeSlot.hasIntroHold && relativeTimeMs < activeSlot.clipStartMs) {
                    val msg = "#${activeSlot.item.rank} · ${activeSlot.item.label.replace('\n', ' ')}"
                    drawBottomCaptionPill(
                        canvas = canvas,
                        width = width,
                        centerY = height * 0.80f,
                        scale = scale,
                        text = msg,
                        accentColor = 0xFFFACC15.toInt()
                    )
                } else if (project.showCommentaryCaptions &&
                    activeSlot.item.commentary.isNotBlank() &&
                    isInPhaseB &&
                    relativeTimeMs < activeSlot.clipStartMs + activeSlot.item.commentaryDurationMs.coerceAtLeast(2500L) + activeSlot.freezeHoldDurationMs
                ) {
                    drawBottomCaptionPill(
                        canvas = canvas,
                        width = width,
                        centerY = height * 0.82f,
                        scale = scale,
                        text = activeSlot.item.commentary,
                        accentColor = 0xFF38BDF8.toInt()
                    )
                }
            }
        }

        // LAYER 5: Solid Opaque #000000 Top Header Bar (0..350px) + Clipped Living Grid (0..344px) + Title (16..334px) + Flush Progress Bar (344..350px)
        bgPaint.shader = null
        bgPaint.color = 0xFF000000.toInt()
        canvas.drawRect(0f, 0f, width.toFloat(), headerBottom, bgPaint)

        val progressBarH = if (v35OverdriveActive) 6f * scale else 5f * scale
        val gridBottom = (headerBottom - progressBarH).coerceAtLeast(0f)
        if (v35OverdriveActive && !project.cleanMinimalFrame) {
            rankingHeavyFxDrawer.drawLivingHeaderBackground(
                canvas = canvas,
                width = width,
                headerBottom = gridBottom,
                theme = activeTheme,
                relativeTimeMs = relativeTimeMs
            )
        }

        // Centered 2-line multi-color heavy display title inside pure #000000 Top Header
        val line1Raw = project.rankingTitleLine1.ifBlank { project.title }
        val line2Raw = project.rankingTitleLine2
        val chunkyMinimal = project.cleanMinimalFrame
        val maxTitleW = if (chunkyMinimal) width - 64f * scale else width - 88f * scale
        val titleTopY = 16f * scale
        val titleBottomY = (headerBottom - 16f * scale).coerceAtLeast(titleTopY + 80f * scale)
        val availHeaderH = titleBottomY - titleTopY
        val titleMult = if (chunkyMinimal) 1.18f else 1.04f
        val baseTitleSize = if (line2Raw.isNotBlank()) {
            (availHeaderH * 0.195f * titleMult).coerceIn(36f * scale, if (chunkyMinimal) 72f * scale else 62f * scale)
        } else {
            (availHeaderH * 0.25f * titleMult).coerceIn(42f * scale, if (chunkyMinimal) 80f * scale else 68f * scale)
        }
        val headerCenterY = (titleTopY + titleBottomY) * 0.5f
        val line1BaselineY = if (line2Raw.isNotBlank()) {
            headerCenterY - baseTitleSize * (if (chunkyMinimal) 0.16f else 0.22f)
        } else {
            headerCenterY + baseTitleSize * 0.34f
        }
        val line2BaselineY = headerCenterY + baseTitleSize * (if (chunkyMinimal) 0.88f else 0.96f)

        if (line1Raw.isNotBlank()) {
            drawCenteredMultiColorSpans(
                canvas = canvas,
                rawText = line1Raw,
                centerX = width / 2f,
                baselineY = line1BaselineY,
                maxWidth = maxTitleW,
                baseTextSize = baseTitleSize,
                typeface = archivoBlack,
                defaultColor = 0xFFFFFFFF.toInt(),
                strokeWidthPx = 0f,
                heavyBold = false
            )
        }
        if (line2Raw.isNotBlank()) {
            drawCenteredMultiColorSpans(
                canvas = canvas,
                rawText = line2Raw,
                centerX = width / 2f,
                baselineY = line2BaselineY,
                maxWidth = maxTitleW,
                baseTextSize = baseTitleSize,
                typeface = archivoBlack,
                defaultColor = 0xFFFACC15.toInt(),
                strokeWidthPx = 0f,
                heavyBold = false
            )
        }

        if (project.watermark.isNotBlank()) {
            watermarkPaint.typeface = plusJakartaMedium
            watermarkPaint.textSize = 20f * scale
            watermarkPaint.color = 0xCCE2E8F0.toInt()
            val wmW = watermarkPaint.measureText(project.watermark)
            canvas.drawText(project.watermark, width - 44f * scale - wmW, headerBottom - 14f * scale, watermarkPaint)
        }

        // Completely HIDE progress bar underneath Top Header when clean_minimal_frame == true
        if (!project.cleanMinimalFrame) {
            val clipDur = project.clipDurationMs.coerceAtLeast(1L)
            val frac = (relativeTimeMs.toFloat() / clipDur.toFloat()).coerceIn(0f, 1f)
            if (v35OverdriveActive) {
                rankingHeavyFxDrawer.drawNeonProgressBar(
                    canvas = canvas,
                    width = width,
                    headerBottom = headerBottom,
                    frac = frac,
                    theme = activeTheme,
                    scale = scale
                )
            } else {
                progressAccentPaint.color = 0xFFFDE047.toInt()
                canvas.drawRect(0f, headerBottom - progressBarH, width * frac, headerBottom, progressAccentPaint)
            }
        }

        // LAYER 6: Rank Side List (1.–N.) + Center Pop / Level Callout + Floating One-Liner clip_caption
        val slotByNumber = slots.associateBy { it.item.rank }
        val totalSlots = totalSlotsForLayout

        if (!inTeaser && !whiteIntroCardActive) {
            if (project.rankingStyle == RankingStyle.SIDE_LIST) {
                val listX = sideGeo.listX
                val listTop = sideGeo.listTop
                val rowSpacing = sideGeo.rowSpacing
                val numberTextSize = sideGeo.numberTextSize
                val labelTextSize = sideGeo.labelTextSize
                val numStrokeW = (numberTextSize * 0.22f).coerceIn(5.5f * scale, 11f * scale)
                val labelStrokeW = (labelTextSize * 0.22f).coerceIn(5f * scale, 9.5f * scale)

                for (slotNum in 1..totalSlots) {
                    val matchingSlot = slotByNumber[slotNum]
                    val revealed = matchingSlot != null && RankingTimelineHelper.isRankRevealed(matchingSlot, relativeTimeMs)
                    val isActive = matchingSlot != null && activeSlot?.item?.id == matchingSlot.item.id && revealed
                    val yCenter = listTop + (slotNum - 1) * rowSpacing + rowSpacing * 0.45f

                    val slotPopScale = if (v35OverdriveActive && isActive && matchingSlot != null) {
                        val elapsedReveal = (relativeTimeMs - matchingSlot.slotStartMs).coerceIn(0L, 240L)
                        if (elapsedReveal < 220L) {
                            val p = elapsedReveal / 220f
                            1f + 0.16f * kotlin.math.sin(p * Math.PI).toFloat()
                        } else 1f
                    } else 1f

                    if (slotPopScale != 1f) {
                        canvas.save()
                        canvas.translate(listX + 80f * scale, yCenter)
                        canvas.scale(slotPopScale, slotPopScale)
                        canvas.translate(-(listX + 80f * scale), -yCenter)
                    }

                    val fallbackSlotColor = emptyRankFallbackPalette[(slotNum - 1) % emptyRankFallbackPalette.size]
                    val numColor = when {
                        revealed && matchingSlot != null -> ColorSpanTextParser.parseHexColor(matchingSlot.item.colorHex, 0xFFFDE047.toInt())
                        project.showEmptyRankSlots -> if (matchingSlot != null) {
                            ColorSpanTextParser.parseHexColor(matchingSlot.item.colorHex, fallbackSlotColor)
                        } else {
                            fallbackSlotColor
                        }
                        else -> 0xFFFFFFFF.toInt()
                    }
                    val numStr = "$slotNum."
                    drawStrokedText(
                        canvas = canvas,
                        text = numStr,
                        x = listX,
                        baselineY = yCenter,
                        textSize = numberTextSize,
                        typeface = archivoBlack,
                        fillColor = if (isActive) 0xFFFFFFFF.toInt() else numColor,
                        strokeColor = 0xFF000000.toInt(),
                        strokeWidthPx = numStrokeW
                    )

                    if (revealed && matchingSlot != null) {
                        lyricPaint.typeface = archivoBlack
                        lyricPaint.textSize = numberTextSize
                        val numWidth = lyricPaint.measureText(numStr)
                        val labelX = listX + numWidth + 14f * scale
                        val maxLabelW = (width - 130f * scale - labelX).coerceAtLeast(120f)
                        val labelColor = ColorSpanTextParser.parseHexColor(matchingSlot.item.colorHex, 0xFFFDE047.toInt())
                        val subLines = matchingSlot.item.label.split('\n').take(2)
                        val subOffset = if (subLines.size > 1) labelTextSize * 1.05f else 0f
                        val startSubY = yCenter - (subOffset * 0.35f)
                        subLines.forEachIndexed { lineIdx, rawSub ->
                            val spacedSub = formatRankLabelSpacing(rawSub.trim())
                            lyricPaint.typeface = montserratBold
                            lyricPaint.textSize = labelTextSize
                            val trimmedSub = ellipsize(spacedSub, lyricPaint, maxLabelW)
                            drawStrokedText(
                                canvas = canvas,
                                text = trimmedSub,
                                x = labelX,
                                baselineY = startSubY + lineIdx * (labelTextSize * 1.08f),
                                textSize = labelTextSize,
                                typeface = montserratBold,
                                fillColor = labelColor,
                                strokeColor = 0xFF000000.toInt(),
                                strokeWidthPx = labelStrokeW
                            )
                        }
                    }

                    if (slotPopScale != 1f) {
                        canvas.restore()
                    }
                }

                if (project.rankingCenterPopIntro &&
                    activeSlot != null &&
                    RankingTimelineHelper.isRankRevealed(activeSlot, relativeTimeMs) &&
                    relativeTimeMs < activeSlot.slotStartMs + 600L
                ) {
                    val popProgress = ((relativeTimeMs - activeSlot.slotStartMs) / 600f).coerceIn(0f, 1f)
                    val popAlpha = if (popProgress > 0.75f) (1f - (popProgress - 0.75f) / 0.25f) else 1f
                    val popColor = ColorSpanTextParser.parseHexColor(activeSlot.item.colorHex, 0xFFFDE047.toInt())
                    val popText = "#${activeSlot.item.rank}  ${activeSlot.item.label.replace('\n', ' ').trim()}"
                    val maxPopW = sideGeo.centerPopMaxWidth
                    val initialPopSize = if (project.hostMascotEnabled) 46f * scale else 52f * scale
                    val wrappedInitial = wrapPlainText(popText, spaceGroteskBoldPaint(initialPopSize), maxPopW)
                    val popTextSize = if (wrappedInitial.size > 1) {
                        if (project.hostMascotEnabled) 38f * scale else 44f * scale
                    } else {
                        initialPopSize
                    }
                    val popLines = wrapPlainText(popText, spaceGroteskBoldPaint(popTextSize), maxPopW).take(3)
                    val lineStep = popTextSize * 1.14f
                    val popCenterY = sideGeo.centerPopCenterY
                    val popCenterX = sideGeo.centerPopCenterX
                    val firstBaselineY = popCenterY - ((popLines.size - 1) * lineStep) / 2f + popTextSize * 0.35f
                    popLines.forEachIndexed { lineIdx, lineText ->
                        drawCenteredStrokedText(
                            canvas = canvas,
                            text = lineText,
                            centerX = popCenterX,
                            baselineY = firstBaselineY + lineIdx * lineStep,
                            textSize = popTextSize,
                            typeface = spaceGroteskBold,
                            fillColor = applyAlpha(popColor, popAlpha),
                            strokeColor = applyAlpha(0xFF000000.toInt(), popAlpha),
                            strokeWidthPx = 12f * scale
                        )
                    }
                }
            } else {
                if (activeSlot != null && !isBlackFlash) {
                    val colorInt = ColorSpanTextParser.parseHexColor(activeSlot.item.colorHex, 0xFFFDE047.toInt())
                    val callout = "Level. ${activeSlot.item.rank}"
                    drawCenteredStrokedText(
                        canvas = canvas,
                        text = callout,
                        centerX = width / 2f,
                        baselineY = 450f * scale,
                        textSize = 72f * scale,
                        typeface = spaceGroteskBold,
                        fillColor = colorInt,
                        strokeColor = 0xFF000000.toInt(),
                        strokeWidthPx = 14f * scale
                    )
                    val sub = activeSlot.item.label.replace('\n', ' ')
                    if (sub.isNotBlank()) {
                        drawCenteredStrokedText(
                            canvas = canvas,
                            text = ellipsize(sub, spaceGroteskBoldPaint(42f * scale), width - 140f * scale),
                            centerX = width / 2f,
                            baselineY = 516f * scale,
                            textSize = 42f * scale,
                            typeface = plusJakartaBold,
                            fillColor = 0xFFFFFFFF.toInt(),
                            strokeColor = 0xFF000000.toInt(),
                            strokeWidthPx = 11f * scale
                        )
                    }
                }
            }

            // V3.6 Floating One-Liner Meme Hook (hidden during CUTAWAY_FULL and Phase C post_clip_meme)
            if (activeSlot != null && !isBlackFlash && !cutawayFullActive && !inPostClipMeme && isInPhaseB) {
                rankingV36FxDrawer.drawClipCaption(
                    canvas = canvas,
                    width = width,
                    height = height,
                    headerBottom = headerBottom,
                    slot = activeSlot,
                    clipElapsedMs = clipElapsed.coerceAtLeast(0L),
                    sideListVisible = project.rankingStyle == RankingStyle.SIDE_LIST,
                    sideListRightX = sideListRightX,
                    cleanMinimalFrame = project.cleanMinimalFrame
                )
            }
        }

        // LAYER 7 (TOPMOST): White-Screen Kinetic Word-Pop Transition (covers Top Bar & 1..N list)
        if (whiteIntroCardActive && activeSlot != null) {
            rankingV36FxDrawer.drawWhiteIntroCardOverlay(
                canvas = canvas,
                width = width,
                height = height,
                slot = activeSlot,
                relativeTimeMs = relativeTimeMs,
                autoTeaserEnabled = project.autoTeaserEnabled,
                ttsSpeed = project.ttsSpeed
            )
        }
    }

    private fun spaceGroteskBoldPaint(sizePx: Float): Paint {
        lyricHighlightInkPaint.typeface = spaceGroteskBold
        lyricHighlightInkPaint.textSize = sizePx
        return lyricHighlightInkPaint
    }

    private fun drawCenteredMultiColorSpans(
        canvas: Canvas,
        rawText: String,
        centerX: Float,
        baselineY: Float,
        maxWidth: Float,
        baseTextSize: Float,
        typeface: Typeface,
        defaultColor: Int,
        strokeWidthPx: Float,
        heavyBold: Boolean = false
    ) {
        val shadowScale = (baseTextSize / 54f).coerceIn(0.4f, 2.0f)
        if (kotlin.math.abs(lastEmojiShadowScale - shadowScale) > 0.05f) {
            lastEmojiShadowScale = shadowScale
            emojiPaint.setShadowLayer(4f * shadowScale, 0f, 2f * shadowScale, 0xCC000000.toInt())
        }
        val spans = ColorSpanTextParser.parse(rawText, defaultColor)
        if (spans.isEmpty()) return
        val fullPlain = spans.joinToString("") { it.text }
        var fittedSize = baseTextSize
        lyricPaint.typeface = typeface
        lyricPaint.isFakeBoldText = heavyBold
        strokeTextPaint.isFakeBoldText = heavyBold
        while (fittedSize > baseTextSize * 0.55f) {
            lyricPaint.textSize = fittedSize
            if (lyricPaint.measureText(fullPlain) <= maxWidth) break
            fittedSize -= baseTextSize * 0.06f
        }
        lyricPaint.textSize = fittedSize
        emojiPaint.typeface = typeface
        emojiPaint.textSize = fittedSize
        val totalW = lyricPaint.measureText(fullPlain)
        var cursorX = centerX - totalW / 2f

        for (span in spans) {
            val runs = EmojiRunSplitter.splitRuns(span.text)
            for (run in runs) {
                if (run.isEmoji) {
                    val alpha = (span.colorInt ushr 24) and 0xFF
                    emojiPaint.color = (alpha shl 24) or 0x00FFFFFF
                    canvas.drawText(run.text, cursorX, baselineY, emojiPaint)
                    cursorX += emojiPaint.measureText(run.text)
                } else {
                    if (strokeWidthPx > 0f) {
                        strokeTextPaint.typeface = typeface
                        strokeTextPaint.textSize = fittedSize
                        strokeTextPaint.color = 0xFF000000.toInt()
                        strokeTextPaint.strokeWidth = strokeWidthPx
                        canvas.drawText(run.text, cursorX, baselineY, strokeTextPaint)
                    }
                    lyricPaint.color = span.colorInt
                    canvas.drawText(run.text, cursorX, baselineY, lyricPaint)
                    cursorX += lyricPaint.measureText(run.text)
                }
            }
        }
        lyricPaint.isFakeBoldText = false
        strokeTextPaint.isFakeBoldText = false
    }

    private fun formatRankLabelSpacing(raw: String): String {
        if (raw.isEmpty()) return raw
        val runs = EmojiRunSplitter.splitRuns(raw)
        if (runs.size <= 1) return raw
        val sb = StringBuilder(raw.length + 4)
        for (i in runs.indices) {
            val run = runs[i]
            if (run.isEmoji && sb.isNotEmpty() && !sb.last().isWhitespace()) {
                sb.append(' ')
            }
            if (!run.isEmoji && i > 0 && runs[i - 1].isEmoji && run.text.isNotEmpty() && !run.text.first().isWhitespace()) {
                sb.append(' ')
            }
            sb.append(run.text)
        }
        return sb.toString()
    }

    private fun drawStrokedText(
        canvas: Canvas,
        text: String,
        x: Float,
        baselineY: Float,
        textSize: Float,
        typeface: Typeface,
        fillColor: Int,
        strokeColor: Int,
        strokeWidthPx: Float
    ) {
        val runs = EmojiRunSplitter.splitRuns(text)
        strokeTextPaint.typeface = typeface
        strokeTextPaint.textSize = textSize
        strokeTextPaint.color = strokeColor
        strokeTextPaint.strokeWidth = strokeWidthPx
        strokeTextPaint.isFakeBoldText = false

        lyricPaint.typeface = typeface
        lyricPaint.textSize = textSize
        lyricPaint.color = fillColor
        lyricPaint.isFakeBoldText = false

        emojiPaint.typeface = typeface
        emojiPaint.textSize = textSize
        val fillAlpha = ((fillColor ushr 24) and 0xFF)
        emojiPaint.color = (fillAlpha shl 24) or 0x00FFFFFF

        val emojiGap = textSize * 0.08f
        var cursorX = x
        for (i in runs.indices) {
            val run = runs[i]
            if (run.isEmoji) {
                if (i > 0) cursorX += emojiGap
                canvas.drawText(run.text, cursorX, baselineY, emojiPaint)
                cursorX += emojiPaint.measureText(run.text)
                if (i + 1 < runs.size) cursorX += emojiGap
            } else {
                if (strokeWidthPx > 0f) {
                    canvas.drawText(run.text, cursorX, baselineY, strokeTextPaint)
                }
                canvas.drawText(run.text, cursorX, baselineY, lyricPaint)
                cursorX += lyricPaint.measureText(run.text)
            }
        }
    }

    private fun drawCenteredStrokedText(
        canvas: Canvas,
        text: String,
        centerX: Float,
        baselineY: Float,
        textSize: Float,
        typeface: Typeface,
        fillColor: Int,
        strokeColor: Int,
        strokeWidthPx: Float
    ) {
        lyricPaint.typeface = typeface
        lyricPaint.textSize = textSize
        val w = lyricPaint.measureText(text)
        drawStrokedText(
            canvas = canvas,
            text = text,
            x = centerX - w / 2f,
            baselineY = baselineY,
            textSize = textSize,
            typeface = typeface,
            fillColor = fillColor,
            strokeColor = strokeColor,
            strokeWidthPx = strokeWidthPx
        )
    }

    private fun drawReaction(
        canvas: Canvas,
        width: Int,
        height: Int,
        relativeTimeMs: Long,
        project: RhymeProject
    ) {
        val scale = width / 1080f
        val padH = 44f * scale

        if (project.reactionLayout == ReactionLayout.SPLIT_SCREEN) {
            val splitRatio = project.reactionSplitRatio.coerceIn(0.40f, 0.60f)
            val splitY = height * splitRatio
            dividerPaint.color = 0xFF0A0C10.toInt()
            canvas.drawRect(0f, splitY - 5f * scale, width.toFloat(), splitY + 5f * scale, dividerPaint)

            val clipDur = project.clipDurationMs.coerceAtLeast(1L)
            val frac = (relativeTimeMs.toFloat() / clipDur.toFloat()).coerceIn(0f, 1f)
            progressAccentPaint.color = 0xFFFDE047.toInt()
            canvas.drawRect(0f, splitY - 3f * scale, width * frac, splitY + 3f * scale, progressAccentPaint)

            val topLabel = if (project.swapPositions) "REACTOR" else "SOURCE"
            val bottomLabel = if (project.swapPositions) "SOURCE" else "REACTOR"
            drawCornerMicroBadge(canvas, padH, splitY - 46f * scale, topLabel, scale, 0xFF22D3EE.toInt())
            drawCornerMicroBadge(canvas, padH, splitY + 14f * scale, bottomLabel, scale, 0xFFFDE047.toInt())
        } else {
            val pipRectNorm = ReactionLayoutHelper.computePipNormalizedRect(project.pipCorner, project.pipScale)
            cardRect.set(
                pipRectNorm.left * width,
                pipRectNorm.top * height,
                pipRectNorm.right * width,
                pipRectNorm.bottom * height
            )
            cardBorderPaint.color = 0xFFFDE047.toInt()
            cardBorderPaint.strokeWidth = 5f * scale
            canvas.drawRoundRect(cardRect, 18f * scale, 18f * scale, cardBorderPaint)

            val clipDur = project.clipDurationMs.coerceAtLeast(1L)
            val frac = (relativeTimeMs.toFloat() / clipDur.toFloat()).coerceIn(0f, 1f)
            progressAccentPaint.color = 0xFFFDE047.toInt()
            canvas.drawRect(0f, height - 6f * scale, width * frac, height.toFloat(), progressAccentPaint)
        }

        // Top Safe Hook Title Banner (supports inline [#HEX]...[/] multi-color tags)
        if (project.title.isNotBlank()) {
            val bannerTop = 86f * scale
            val plainTitle = ColorSpanTextParser.stripTags(project.title).uppercase()
            emceePaint.typeface = spaceGroteskBold
            emceePaint.textSize = 40f * scale
            val maxW = width - padH * 2f
            val headline = ellipsize(plainTitle, emceePaint, maxW - 36f * scale)
            val hw = emceePaint.measureText(headline)
            val fm = emceePaint.fontMetrics
            val boxH = (fm.descent - fm.ascent) + 28f * scale
            pillRect.set(
                (width - hw) / 2f - 24f * scale,
                bannerTop,
                (width + hw) / 2f + 24f * scale,
                bannerTop + boxH
            )
            pillBgPaint.color = 0xD90A0C10.toInt()
            pillBorderPaint.color = 0xFFFDE047.toInt()
            pillBorderPaint.strokeWidth = 2f * scale
            canvas.drawRoundRect(pillRect, 18f * scale, 18f * scale, pillBgPaint)
            canvas.drawRoundRect(pillRect, 18f * scale, 18f * scale, pillBorderPaint)
            val baseline = pillRect.centerY() - (fm.ascent + fm.descent) / 2f
            drawCenteredMultiColorSpans(
                canvas = canvas,
                rawText = project.title.uppercase(),
                centerX = pillRect.centerX(),
                baselineY = baseline,
                maxWidth = maxW - 36f * scale,
                baseTextSize = 40f * scale,
                typeface = spaceGroteskBold,
                defaultColor = 0xFFF8FAFC.toInt(),
                strokeWidthPx = 0f
            )
        }

        if (project.watermark.isNotBlank()) {
            watermarkPaint.typeface = plusJakartaMedium
            watermarkPaint.textSize = 20f * scale
            watermarkPaint.color = 0xCCE2E8F0.toInt()
            val wmW = watermarkPaint.measureText(project.watermark)
            canvas.drawText(project.watermark, width - padH - wmW, height - 30f * scale, watermarkPaint)
        }
    }

    private fun drawCornerMicroBadge(
        canvas: Canvas,
        left: Float,
        top: Float,
        text: String,
        scale: Float,
        accentColor: Int
    ) {
        badgePaint.typeface = jetBrainsMonoBold
        badgePaint.textSize = 18f * scale
        badgePaint.color = accentColor
        val w = badgePaint.measureText(text)
        pillRect.set(left, top, left + w + 20f * scale, top + 32f * scale)
        pillBgPaint.color = 0xCC0A0C10.toInt()
        canvas.drawRoundRect(pillRect, 8f * scale, 8f * scale, pillBgPaint)
        val fm = badgePaint.fontMetrics
        val baseline = pillRect.centerY() - (fm.ascent + fm.descent) / 2f
        canvas.drawText(text, left + 10f * scale, baseline, badgePaint)
    }

    private fun drawBottomCaptionPill(
        canvas: Canvas,
        width: Int,
        centerY: Float,
        scale: Float,
        text: String,
        accentColor: Int
    ) {
        val padH = 56f * scale
        val maxTextW = (width - padH * 2f - 40f * scale).coerceAtLeast(160f)
        lyricPaint.typeface = plusJakartaBold
        lyricPaint.textSize = 36f * scale
        lyricPaint.color = 0xFFF8FAFC.toInt()

        val wrappedLines = wrapPlainText(text, lyricPaint, maxTextW).take(3)
        if (wrappedLines.isEmpty()) return

        val fm = lyricPaint.fontMetrics
        val lineH = (fm.descent - fm.ascent) + 8f * scale
        val maxLineW = wrappedLines.maxOf { lyricPaint.measureText(it) }
        val boxW = maxLineW + 44f * scale
        val boxH = wrappedLines.size * lineH + 28f * scale

        cardRect.set(
            (width - boxW) / 2f,
            centerY - boxH / 2f,
            (width + boxW) / 2f,
            centerY + boxH / 2f
        )
        cardPaint.color = 0xE60A0C10.toInt()
        cardBorderPaint.color = accentColor
        cardBorderPaint.strokeWidth = 2.5f * scale
        canvas.drawRoundRect(cardRect, 18f * scale, 18f * scale, cardPaint)
        canvas.drawRoundRect(cardRect, 18f * scale, 18f * scale, cardBorderPaint)

        var yTop = cardRect.top + 14f * scale
        for (line in wrappedLines) {
            val lw = lyricPaint.measureText(line)
            val baseline = yTop - fm.ascent
            canvas.drawText(line, cardRect.centerX() - lw / 2f, baseline, lyricPaint)
            yTop += lineH
        }
    }

    private fun wrapPlainText(text: String, paint: Paint, maxWidth: Float): List<String> {
        val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        val lines = mutableListOf<String>()
        val cur = StringBuilder()
        for (w in words) {
            val candidate = if (cur.isEmpty()) w else "$cur $w"
            if (cur.isNotEmpty() && paint.measureText(candidate) > maxWidth) {
                lines += cur.toString()
                cur.clear()
                cur.append(w)
            } else {
                if (cur.isNotEmpty()) cur.append(' ')
                cur.append(w)
            }
        }
        if (cur.isNotEmpty()) lines += cur.toString()
        return lines
    }

    private fun resolveActivePage(pages: List<RhymePage>, relativeTimeMs: Long): RhymePage? {
        if (pages.isEmpty()) return null
        for (page in pages) {
            if (relativeTimeMs >= page.startMs && relativeTimeMs < page.endMs) {
                return page
            }
        }
        return if (relativeTimeMs < pages.first().startMs) pages.first() else pages.last()
    }

    private fun computePageFadeAlpha(page: RhymePage, allPages: List<RhymePage>, relativeTimeMs: Long): Float {
        if (allPages.size <= 1) return 1f
        val fadeMs = 180f
        val pageIndex = allPages.indexOfFirst { it.id == page.id }
        val inAlpha = if (pageIndex > 0) {
            ((relativeTimeMs - page.startMs).toFloat() / fadeMs).coerceIn(0f, 1f)
        } else 1f
        val outAlpha = if (pageIndex in 0 until allPages.lastIndex) {
            ((page.endMs - relativeTimeMs).toFloat() / fadeMs).coerceIn(0f, 1f)
        } else 1f
        return minOf(inAlpha, outAlpha).coerceIn(0.15f, 1f)
    }

    private fun drawPageContent(
        canvas: Canvas,
        cardRect: RectF,
        scale: Float,
        fontScale: Float,
        page: RhymePage,
        relativeTimeMs: Long,
        isLightCard: Boolean,
        showActiveUnderline: Boolean,
        showSchemeRail: Boolean,
        showRhymeArcs: Boolean,
        pageAlpha: Float,
        pageSlideY: Float = 0f
    ) {
        val innerPadLeft = if (showSchemeRail) 84f * scale else 38f * scale
        val innerPadRight = 36f * scale
        val innerPadTop = 24f * scale
        val innerPadBottom = 24f * scale
        val contentWidth = (cardRect.width() - innerPadLeft - innerPadRight).coerceAtLeast(100f)
        val contentHeight = (cardRect.height() - innerPadTop - innerPadBottom).coerceAtLeast(80f)

        val layout = getOrMeasurePageLayout(page, contentWidth, contentHeight, scale, fontScale)

        val baseTextColor = if (isLightCard) 0xFF111111.toInt() else 0xFFF8FAFC.toInt()

        lyricPaint.typeface = plusJakartaBold
        lyricPaint.textSize = layout.fontSizePx
        lyricHighlightInkPaint.typeface = plusJakartaBold
        lyricHighlightInkPaint.textSize = layout.fontSizePx

        val fm = lyricPaint.fontMetrics
        val textBoxHeight = fm.descent - fm.ascent
        val gapCount = layout.visualLines.drop(1).count { it.isFirstVisualLineOfBar }
        val totalContentHeight = (layout.visualLines.size * layout.intraLineHeightPx) + (gapCount * layout.interBarGapPx)
        val verticalSlack = (contentHeight - totalContentHeight).coerceAtLeast(0f)
        // Symmetrical vertical centering inside Layer 1 card + 0.18s subtle vertical slide-in
        val startTop = cardRect.top + innerPadTop + (verticalSlack * 0.50f) + pageSlideY

        canvas.save()
        canvas.clipRect(cardRect.left + 8f * scale, cardRect.top + 8f * scale, cardRect.right - 8f * scale, cardRect.bottom - 8f * scale)

        val padV = (layout.fontSizePx * 0.12f)
        val cornerR = (layout.fontSizePx * 0.22f).coerceIn(9f * scale, 13f * scale)
        val innerSeamR = (3f * scale).coerceAtLeast(1.2f)
        val pillStrokeW = (2.4f * scale).coerceAtLeast(1.0f)

        var runningTop = startTop
        var activeBlockTop = -1f
        var activeBlockBottom = -1f
        var activeLineIsHaymaker = false
        var activeSourceIdx = -1
        val lineTops = FloatArray(layout.visualLines.size)
        val isLineActiveFlags = BooleanArray(layout.visualLines.size)
        for (idx in layout.visualLines.indices) {
            val vl = layout.visualLines[idx]
            if (idx > 0 && vl.isFirstVisualLineOfBar) {
                runningTop += layout.interBarGapPx
            }
            lineTops[idx] = runningTop
            val sourceIdx = vl.sourceLineIndex
            val nextStartMs = if (sourceIdx >= 0 && sourceIdx < page.lines.lastIndex) {
                page.lines[sourceIdx + 1].startMs
            } else {
                Long.MAX_VALUE
            }
            val isLastLineOfPage = sourceIdx == page.lines.lastIndex
            val holdAfterLineEnd = isLastLineOfPage || (vl.sourceLine.isHaymaker && relativeTimeMs < nextStartMs)
            val isBarActiveNow = relativeTimeMs >= vl.sourceLine.startMs &&
                (relativeTimeMs < vl.sourceLine.endMs || holdAfterLineEnd)
            isLineActiveFlags[idx] = isBarActiveNow
            if (isBarActiveNow) {
                if (sourceIdx != activeSourceIdx) {
                    activeSourceIdx = sourceIdx
                    activeBlockTop = runningTop
                    activeLineIsHaymaker = vl.sourceLine.isHaymaker
                }
                activeBlockBottom = runningTop + layout.intraLineHeightPx
            }
            runningTop += layout.intraLineHeightPx
        }

        // Active bar left indicator (with gold/ember glow + elevated border for Haymaker lines)
        if (activeBlockTop >= 0f && activeBlockBottom > activeBlockTop) {
            if (activeLineIsHaymaker) {
                haymakerRect.set(
                    cardRect.left + 10f * scale,
                    activeBlockTop - 4f * scale,
                    cardRect.right - 10f * scale,
                    activeBlockBottom + 4f * scale
                )
                haymakerBgPaint.color = applyAlpha(
                    if (isLightCard) 0x22D97706.toInt() else 0x26F59E0B.toInt(),
                    pageAlpha
                )
                haymakerBorderPaint.color = applyAlpha(
                    if (isLightCard) 0xFFD97706.toInt() else 0xFFFBBF24.toInt(),
                    pageAlpha
                )
                haymakerBorderPaint.strokeWidth = 2.0f * scale
                canvas.drawRoundRect(haymakerRect, 14f * scale, 14f * scale, haymakerBgPaint)
                canvas.drawRoundRect(haymakerRect, 14f * scale, 14f * scale, haymakerBorderPaint)

                val barLeft = cardRect.left + 13f * scale
                val glowPad = 4f * scale
                haymakerGlowPaint.color = applyAlpha(0x55F97316.toInt(), pageAlpha)
                canvas.drawRoundRect(
                    barLeft - glowPad,
                    activeBlockTop,
                    barLeft + 6f * scale + glowPad,
                    activeBlockBottom,
                    6f * scale,
                    6f * scale,
                    haymakerGlowPaint
                )

                activeAccentBarPaint.color = applyAlpha(0xFFF59E0B.toInt(), pageAlpha)
                val barWidth = (5.5f * scale).coerceAtLeast(4f)
                canvas.drawRoundRect(
                    barLeft,
                    activeBlockTop + 2f * scale,
                    barLeft + barWidth,
                    activeBlockBottom - 2f * scale,
                    barWidth / 2f,
                    barWidth / 2f,
                    activeAccentBarPaint
                )
            } else {
                activeAccentBarPaint.color = applyAlpha(
                    if (isLightCard) 0xFF0F172A.toInt() else 0xFFFDE047.toInt(),
                    pageAlpha
                )
                val barLeft = cardRect.left + 13f * scale
                val barWidth = (4.5f * scale).coerceAtLeast(3f)
                canvas.drawRoundRect(
                    barLeft,
                    activeBlockTop + 3f * scale,
                    barLeft + barWidth,
                    activeBlockBottom - 3f * scale,
                    barWidth / 2f,
                    barWidth / 2f,
                    activeAccentBarPaint
                )
            }
        }

        // Scheme Rail A/B/C/D mapping per bar on current page (drawn above haymaker tint, zero allocations)
        if (showSchemeRail) {
            if (page.lines.size > schemeLineGroupMap.size) {
                schemeLineGroupMap = IntArray(page.lines.size)
                schemeDistinctGroups = IntArray(page.lines.size)
            }
            var distinctSchemeCount = 0
            for (bIdx in page.lines.indices) {
                val endGroup = page.lines[bIdx].tokens.lastOrNull { it.groupIndex != null }?.groupIndex ?: -1
                var letterIdx = -1
                if (endGroup >= 0) {
                    for (d in 0 until distinctSchemeCount) {
                        if (schemeDistinctGroups[d] == endGroup) {
                            letterIdx = d
                            break
                        }
                    }
                    if (letterIdx < 0 && distinctSchemeCount < schemeDistinctGroups.size) {
                        letterIdx = distinctSchemeCount
                        schemeDistinctGroups[distinctSchemeCount] = endGroup
                        distinctSchemeCount++
                    }
                }
                schemeLineGroupMap[bIdx] = letterIdx
            }

            schemeBadgeTextPaint.typeface = jetBrainsMonoBold
            schemeBadgeTextPaint.textSize = (13f * scale).coerceAtLeast(9f)
            val sFm = schemeBadgeTextPaint.fontMetrics
            var vIdx = 0
            while (vIdx < layout.visualLines.size) {
                val vl = layout.visualLines[vIdx]
                val barTop = lineTops[vIdx]
                var lastV = vIdx
                while (lastV + 1 < layout.visualLines.size && !layout.visualLines[lastV + 1].isFirstVisualLineOfBar) {
                    lastV++
                }
                val barBottom = lineTops[lastV] + layout.intraLineHeightPx
                val barIndex = vl.sourceLineIndex
                val letterIdx = if (barIndex in 0 until schemeLineGroupMap.size) schemeLineGroupMap[barIndex] else -1
                if (letterIdx >= 0) {
                    val groupCol = RhymeColors.colorIntForGroup(schemeDistinctGroups[letterIdx])
                    val isActiveRail = isLineActiveFlags[vIdx]
                    val railAlpha = if (isActiveRail) 1.0f else 0.72f
                    val badgeAlpha = if (isActiveRail) 0.98f else 0.80f
                    val railW = (4f * scale).coerceAtLeast(2.5f)
                    val railX = cardRect.left + 46f * scale
                    railRect.set(railX, barTop + 5f * scale, railX + railW, barBottom - 5f * scale)
                    schemeRailPaint.color = applyAlpha(groupCol, pageAlpha * railAlpha)
                    canvas.drawRoundRect(railRect, railW / 2f, railW / 2f, schemeRailPaint)

                    val letterChar = ('A' + (letterIdx % 26)).toString()
                    val pillW = (19f * scale).coerceAtLeast(11f)
                    val pillH = (19f * scale).coerceAtLeast(11f)
                    val pillX = railX - pillW - 5f * scale
                    val firstCenterY = barTop + layout.intraLineHeightPx * 0.5f
                    schemePillRect.set(pillX, firstCenterY - pillH / 2f, pillX + pillW, firstCenterY + pillH / 2f)
                    schemePillBgPaint.color = applyAlpha(groupCol, pageAlpha * badgeAlpha)
                    canvas.drawRoundRect(schemePillRect, 5f * scale, 5f * scale, schemePillBgPaint)
                    slantStrokePaint.color = applyAlpha(blendArgbColor(groupCol, 0xFF000000.toInt(), 0.25f), pageAlpha * badgeAlpha)
                    slantStrokePaint.strokeWidth = (1.1f * scale).coerceAtLeast(0.8f)
                    canvas.drawRoundRect(schemePillRect, 5f * scale, 5f * scale, slantStrokePaint)
                    schemeBadgeTextPaint.color = applyAlpha(RhymeColors.contrastInkForPill(groupCol), pageAlpha * badgeAlpha)
                    val lw = schemeBadgeTextPaint.measureText(letterChar)
                    canvas.drawText(
                        letterChar,
                        schemePillRect.centerX() - lw / 2f,
                        schemePillRect.centerY() - (sFm.ascent + sFm.descent) / 2f,
                        schemeBadgeTextPaint
                    )
                }
                vIdx = lastV + 1
            }
        }

        var arcCount = 0

        layout.visualLines.forEachIndexed { visualIdx, vLine ->
            val lineTop = lineTops[visualIdx]
            val baselineY = lineTop + (layout.intraLineHeightPx - textBoxHeight) / 2f - fm.ascent

            val isBarActive = isLineActiveFlags[visualIdx]
            val isFinishedLine = !isBarActive && relativeTimeMs >= vLine.sourceLine.endMs
            val focusAlpha = RhymeCheckLayoutHelper.computeLineFocusAlpha(
                lyricTimeMs = relativeTimeMs,
                lineStartMs = vLine.sourceLine.startMs,
                lineEndMs = vLine.sourceLine.endMs,
                isActiveLine = isBarActive
            )
            val effectiveAlpha = (pageAlpha * focusAlpha).coerceIn(0.12f, 1.0f)
            val solidPillBgAlpha = (pageAlpha * maxOf(focusAlpha, 0.92f)).coerceIn(0.12f, 1.0f)
            val solidPillInkAlpha = pageAlpha.coerceIn(0.12f, 1.0f)
            val outlinePillAlpha = (pageAlpha * maxOf(focusAlpha, 0.80f)).coerceIn(0.12f, 1.0f)
            val holorimeAlpha = (pageAlpha * maxOf(focusAlpha, 0.78f)).coerceIn(0.12f, 1.0f)

            lyricPaint.color = applyAlpha(baseTextColor, effectiveAlpha)

            val lineStartX = cardRect.left + innerPadLeft
            var cursorX = lineStartX

            var totalLineWidth = 0f
            for (word in vLine.words) {
                totalLineWidth += word.totalAdvanceWidth
            }

            if (showActiveUnderline && isBarActive && totalLineWidth > 0f) {
                val uColor = if (vLine.sourceLine.isHaymaker) {
                    if (isLightCard) 0x55D97706.toInt() else 0x66F59E0B.toInt()
                } else {
                    if (isLightCard) 0x33111111 else 0x44FDE047
                }
                underlinePaint.color = applyAlpha(uColor, effectiveAlpha)
                val underlineY = baselineY + fm.descent + (2f * scale)
                canvas.drawRoundRect(
                    cursorX,
                    underlineY,
                    cursorX + totalLineWidth,
                    underlineY + (3f * scale).coerceAtLeast(2f),
                    2f * scale,
                    2f * scale,
                    underlinePaint
                )
            }

            // Pass A: Unbroken Holorime (phrase) underline spans across words + internal spaces sharing tagInstanceId
            var holorimeOpen = false
            var holorimeGroup = -1
            var holorimeInstanceId = 0
            var holorimeStartX = 0f
            var holorimeEndX = 0f
            var holorimeTriggerMs = -1L
            val holorimeBarY = baselineY + fm.descent + (3f * scale)
            val holorimeBarH = (4f * scale).coerceAtLeast(2.5f)
            val tickH = (4.5f * scale).coerceAtLeast(3f)
            val tickW = (2.5f * scale).coerceAtLeast(1.5f)

            fun flushHolorimeSpan(hasFollowingContinuation: Boolean) {
                if (!holorimeOpen || holorimeEndX <= holorimeStartX) {
                    holorimeOpen = false
                    return
                }
                val hCol = RhymeColors.colorIntForGroup(holorimeGroup)
                val dtSec = ((relativeTimeMs - holorimeTriggerMs).coerceAtLeast(0L)) / 1000f
                val glowBoost = if (dtSec < 0.28f) 0.55f else 0.28f
                holorimeBarPaint.color = applyAlpha(hCol, holorimeAlpha * glowBoost)
                holorimeRect.set(holorimeStartX - 2f * scale, holorimeBarY - 2f * scale, holorimeEndX + 2f * scale, holorimeBarY + holorimeBarH + 2f * scale)
                canvas.drawRoundRect(holorimeRect, 3f * scale, 3f * scale, holorimeBarPaint)

                holorimeBarPaint.color = applyAlpha(hCol, holorimeAlpha)
                holorimeRect.set(holorimeStartX, holorimeBarY, holorimeEndX, holorimeBarY + holorimeBarH)
                canvas.drawRoundRect(holorimeRect, holorimeBarH / 2f, holorimeBarH / 2f, holorimeBarPaint)
                // Start & end upward ticks
                canvas.drawRect(holorimeStartX, holorimeBarY - tickH, holorimeStartX + tickW, holorimeBarY + holorimeBarH, holorimeBarPaint)
                if (!hasFollowingContinuation) {
                    canvas.drawRect(holorimeEndX - tickW, holorimeBarY - tickH, holorimeEndX, holorimeBarY + holorimeBarH, holorimeBarPaint)
                }
                holorimeOpen = false
            }

            var holorimeCursorX = lineStartX
            for (wIdx in vLine.words.indices) {
                val mWord = vLine.words[wIdx]
                if (mWord.source.isWhitespace) {
                    val nextWord = vLine.words.getOrNull(wIdx + 1)
                    val nextFirst = nextWord?.spans?.firstOrNull()?.token
                    val bridgesSpan = holorimeOpen &&
                        nextFirst != null &&
                        nextFirst.bucket == RhymeBucket.HOLORIME &&
                        nextFirst.groupIndex == holorimeGroup &&
                        holorimeInstanceId > 0 &&
                        nextFirst.tagInstanceId == holorimeInstanceId &&
                        nextFirst.triggerMs >= 0L &&
                        relativeTimeMs >= nextFirst.triggerMs
                    holorimeCursorX += mWord.totalAdvanceWidth
                    if (bridgesSpan) {
                        holorimeEndX = holorimeCursorX
                    } else {
                        flushHolorimeSpan(hasFollowingContinuation = false)
                    }
                    continue
                }
                for (span in mWord.spans) {
                    val tok = span.token
                    val x0 = holorimeCursorX + span.textStartOffsetX
                    val x1 = x0 + span.textWidth
                    val isHoloTriggered = tok.bucket == RhymeBucket.HOLORIME &&
                        tok.groupIndex != null &&
                        tok.triggerMs >= 0L &&
                        relativeTimeMs >= tok.triggerMs
                    if (isHoloTriggered) {
                        val grp = tok.groupIndex!!
                        val inst = tok.tagInstanceId
                        val continuesExisting = holorimeOpen &&
                            grp == holorimeGroup &&
                            inst > 0 &&
                            inst == holorimeInstanceId
                        if (continuesExisting) {
                            holorimeEndX = x1
                        } else {
                            flushHolorimeSpan(hasFollowingContinuation = false)
                            holorimeOpen = true
                            holorimeGroup = grp
                            holorimeInstanceId = inst
                            holorimeStartX = x0
                            holorimeEndX = x1
                            holorimeTriggerMs = tok.triggerMs
                        }
                    } else {
                        flushHolorimeSpan(hasFollowingContinuation = false)
                    }
                }
                holorimeCursorX += mWord.totalAdvanceWidth
            }
            flushHolorimeSpan(hasFollowingContinuation = false)

            // Pass B: Word-level highlight pills (EXACT / SLANT / CALLBACK) + deterministic zero-shift text + rhyme arc anchors
            for (mWord in vLine.words) {
                if (mWord.source.isWhitespace) {
                    cursorX += mWord.totalAdvanceWidth
                    continue
                }

                val rawTop = baselineY + fm.ascent - padV
                val rawBottom = baselineY + fm.descent + padV * 0.65f

                // 1) Draw active pill boxes/borders/badges & record arc anchors using unified span coordinates
                for (sIdx in mWord.spans.indices) {
                    val span = mWord.spans[sIdx]
                    val token = span.token
                    val group = token.groupIndex ?: continue
                    if (token.triggerMs < 0L || relativeTimeMs < token.triggerMs) continue

                    val pillL = cursorX + span.pillLeftOffsetX
                    val pillR = cursorX + span.pillRightOffsetX

                    if (showRhymeArcs && arcCount < arcGroupIds.size) {
                        arcGroupIds[arcCount] = group
                        arcX[arcCount] = (pillL + pillR) * 0.5f
                        arcY[arcCount] = rawTop
                        arcTriggerMs[arcCount] = token.triggerMs
                        arcCount++
                    }

                    // HOLORIME uses unbroken underline bar drawn in Pass A (no box pill)
                    if (!span.isPill) continue

                    val dtMs = relativeTimeMs - token.triggerMs
                    val dtSec = dtMs / 1000f
                    val pillScale = RhymeCheckLayoutHelper.computePillPopScale(dtSec)
                    val glowAlpha = RhymeCheckLayoutHelper.computePillGlowAlpha(dtSec)

                    val prevSpan = if (sIdx > 0) mWord.spans[sIdx - 1] else null
                    val nextSpan = if (sIdx < mWord.spans.lastIndex) mWord.spans[sIdx + 1] else null
                    val prevActive = prevSpan != null && prevSpan.isPill && prevSpan.token.triggerMs in 0L..relativeTimeMs
                    val nextActive = nextSpan != null && nextSpan.isPill && nextSpan.token.triggerMs in 0L..relativeTimeMs

                    markerRect.set(pillL, rawTop, pillR, rawBottom)
                    val pillCx = markerRect.centerX()
                    val pillCy = markerRect.centerY()

                    val baseColor = RhymeColors.colorIntForGroup(group)
                    val rLeft = if (prevActive) innerSeamR else cornerR
                    val rRight = if (nextActive) innerSeamR else cornerR
                    pillRadii[0] = rLeft; pillRadii[1] = rLeft
                    pillRadii[2] = rRight; pillRadii[3] = rRight
                    pillRadii[4] = rRight; pillRadii[5] = rRight
                    pillRadii[6] = rLeft; pillRadii[7] = rLeft

                    if (glowAlpha > 0.005f) {
                        val spreadOuter = 7f * scale * pillScale
                        val glowCorner = cornerR + spreadOuter * 0.6f
                        pillGlowRect.set(
                            markerRect.left - spreadOuter,
                            markerRect.top - spreadOuter,
                            markerRect.right + spreadOuter,
                            markerRect.bottom + spreadOuter
                        )
                        pillGlowPaint.color = applyAlpha(baseColor, glowAlpha * 0.42f * solidPillBgAlpha)
                        canvas.drawRoundRect(pillGlowRect, glowCorner, glowCorner, pillGlowPaint)

                        val spreadInner = 3.5f * scale * pillScale
                        val glowCornerInner = cornerR + spreadInner * 0.6f
                        pillGlowRect.set(
                            markerRect.left - spreadInner,
                            markerRect.top - spreadInner,
                            markerRect.right + spreadInner,
                            markerRect.bottom + spreadInner
                        )
                        pillGlowPaint.color = applyAlpha(baseColor, glowAlpha * 0.72f * solidPillBgAlpha)
                        canvas.drawRoundRect(pillGlowRect, glowCornerInner, glowCornerInner, pillGlowPaint)
                    }

                    pillPath.rewind()
                    pillPath.addRoundRect(markerRect, pillRadii, Path.Direction.CW)

                    val needScale = kotlin.math.abs(pillScale - 1f) > 0.002f
                    if (needScale) {
                        canvas.save()
                        canvas.scale(pillScale, pillScale, pillCx, pillCy)
                    }

                    when (token.bucket) {
                        RhymeBucket.EXACT -> {
                            val pillColor = if (isFinishedLine) {
                                blendArgbColor(baseColor, 0xFF000000.toInt(), 0.10f)
                            } else {
                                baseColor
                            }
                            markerPaint.color = applyAlpha(pillColor, solidPillBgAlpha)
                            canvas.drawPath(pillPath, markerPaint)
                        }
                        RhymeBucket.SLANT -> {
                            markerPaint.color = applyAlpha(blendArgbColor(0xFF0F172A.toInt(), baseColor, 0.16f), outlinePillAlpha)
                            canvas.drawPath(pillPath, markerPaint)
                            slantStrokePaint.color = applyAlpha(baseColor, outlinePillAlpha)
                            slantStrokePaint.strokeWidth = pillStrokeW
                            canvas.drawPath(pillPath, slantStrokePaint)
                        }
                        RhymeBucket.CALLBACK -> {
                            if (kotlin.math.abs(cachedCallbackDashScale - scale) > 0.01f) {
                                cachedCallbackDashScale = scale
                                val dotOn = (3.5f * scale).coerceAtLeast(2.5f)
                                val dotOff = (4.5f * scale).coerceAtLeast(3f)
                                callbackStrokePaint.pathEffect = DashPathEffect(floatArrayOf(dotOn, dotOff), 0f)
                            }
                            val cbBase = if (isLightCard) 0xFF1E293B.toInt() else 0xFF0F172A.toInt()
                            markerPaint.color = applyAlpha(blendArgbColor(cbBase, baseColor, 0.22f), outlinePillAlpha)
                            canvas.drawPath(pillPath, markerPaint)
                            callbackStrokePaint.color = applyAlpha(baseColor, outlinePillAlpha)
                            callbackStrokePaint.strokeWidth = pillStrokeW
                            canvas.drawPath(pillPath, callbackStrokePaint)

                            // Crisp readable 14-16px ↺ superscript badge inside a dark backing pill at top-right corner
                            val nextSameInstance = nextActive &&
                                nextSpan!!.token.bucket == RhymeBucket.CALLBACK &&
                                token.tagInstanceId > 0 &&
                                nextSpan.token.tagInstanceId == token.tagInstanceId
                            if (!nextSameInstance) {
                                val glyphSp = (layout.fontSizePx * 0.36f).coerceIn(14f * scale, 16f * scale)
                                val badgeW = maxOf(glyphSp * 1.35f, 20f * scale)
                                val badgeH = maxOf(glyphSp * 1.22f, 18f * scale)
                                val badgeRight = if (nextActive) {
                                    (markerRect.right + 1f * scale).coerceAtLeast(markerRect.left + badgeW)
                                } else {
                                    (markerRect.right + badgeW * 0.22f).coerceAtLeast(markerRect.left + badgeW)
                                }
                                val badgeTop = markerRect.top - badgeH * 0.42f
                                callbackBadgeRect.set(
                                    badgeRight - badgeW,
                                    badgeTop,
                                    badgeRight,
                                    badgeTop + badgeH
                                )
                                callbackBadgeBgPaint.color = applyAlpha(0xFF090D16.toInt(), maxOf(outlinePillAlpha, 0.94f) * pageAlpha)
                                canvas.drawRoundRect(callbackBadgeRect, 6f * scale, 6f * scale, callbackBadgeBgPaint)
                                slantStrokePaint.color = applyAlpha(baseColor, outlinePillAlpha)
                                slantStrokePaint.strokeWidth = (1.5f * scale).coerceAtLeast(1.2f)
                                canvas.drawRoundRect(callbackBadgeRect, 6f * scale, 6f * scale, slantStrokePaint)

                                callbackBadgePaint.typeface = jetBrainsMonoBold
                                callbackBadgePaint.textSize = glyphSp
                                callbackBadgePaint.color = applyAlpha(blendArgbColor(baseColor, 0xFFFFFFFF.toInt(), 0.25f), outlinePillAlpha)
                                val cbFm = callbackBadgePaint.fontMetrics
                                val cw = callbackBadgePaint.measureText("↺")
                                canvas.drawText(
                                    "↺",
                                    callbackBadgeRect.centerX() - cw / 2f,
                                    callbackBadgeRect.centerY() - (cbFm.ascent + cbFm.descent) / 2f,
                                    callbackBadgePaint
                                )
                            }
                        }
                        RhymeBucket.HOLORIME -> Unit
                    }

                    if (needScale) {
                        canvas.restore()
                    }
                }

                // 2) Draw text at the exact unified layout offsets (zero horizontal shift before/after pill activation)
                if (!mWord.hasAnyPill) {
                    canvas.drawText(mWord.source.fullWord, cursorX, baselineY, lyricPaint)
                } else {
                    for (span in mWord.spans) {
                        val token = span.token
                        val textX = cursorX + span.textStartOffsetX
                        val group = token.groupIndex
                        val isTriggered = span.isPill && group != null && token.triggerMs in 0L..relativeTimeMs
                        if (!isTriggered || group == null) {
                            canvas.drawText(token.text, textX, baselineY, lyricPaint)
                        } else {
                            val baseColor = RhymeColors.colorIntForGroup(group)
                            val contrastInk = when (token.bucket) {
                                RhymeBucket.EXACT -> RhymeColors.contrastInkForPill(baseColor)
                                RhymeBucket.SLANT, RhymeBucket.CALLBACK -> 0xFFF8FAFC.toInt()
                                RhymeBucket.HOLORIME -> baseTextColor
                            }
                            val inkAlpha = when (token.bucket) {
                                RhymeBucket.EXACT -> solidPillInkAlpha
                                RhymeBucket.SLANT, RhymeBucket.CALLBACK -> outlinePillAlpha
                                RhymeBucket.HOLORIME -> effectiveAlpha
                            }
                            lyricHighlightInkPaint.color = applyAlpha(contrastInk, inkAlpha)

                            val dtSec = (relativeTimeMs - token.triggerMs) / 1000f
                            val pillScale = RhymeCheckLayoutHelper.computePillPopScale(dtSec)
                            if (kotlin.math.abs(pillScale - 1f) > 0.002f) {
                                val pillCx = cursorX + (span.pillLeftOffsetX + span.pillRightOffsetX) * 0.5f
                                val pillCy = (rawTop + rawBottom) * 0.5f
                                canvas.save()
                                canvas.scale(pillScale, pillScale, pillCx, pillCy)
                                canvas.drawText(token.text, textX, baselineY, lyricHighlightInkPaint)
                                canvas.restore()
                            } else {
                                canvas.drawText(token.text, textX, baselineY, lyricHighlightInkPaint)
                            }
                        }
                    }
                }

                cursorX += mWord.totalAdvanceWidth
            }
        }

        // Optional Toggleable Connector Arcs linking matching active pills cleanly (22% opacity, 0.55s fade)
        if (showRhymeArcs && arcCount > 1) {
            rhymeArcPaint.strokeWidth = (2f * scale).coerceAtLeast(1.5f)
            for (i in 1 until arcCount) {
                val dt = relativeTimeMs - arcTriggerMs[i]
                if (dt !in 0L..550L) continue
                val targetGroup = arcGroupIds[i]
                var prevIdx = -1
                for (j in i - 1 downTo 0) {
                    if (arcGroupIds[j] == targetGroup) {
                        prevIdx = j
                        break
                    }
                }
                if (prevIdx < 0) continue
                val fade = (1f - dt / 550f).coerceIn(0f, 1f)
                val arcCol = RhymeColors.colorIntForGroup(targetGroup)
                rhymeArcPaint.color = applyAlpha(arcCol, 0.22f * fade * pageAlpha)
                val x0 = arcX[prevIdx]
                val y0 = arcY[prevIdx]
                val x1 = arcX[i]
                val y1 = arcY[i]
                val ctrlX = (x0 + x1) * 0.5f
                val ctrlY = minOf(y0, y1) - (24f * scale)
                arcPath.rewind()
                arcPath.moveTo(x0, y0)
                arcPath.quadTo(ctrlX, ctrlY, x1, y1)
                canvas.drawPath(arcPath, rhymeArcPaint)
            }
        }

        canvas.restore()
    }

    private fun getOrMeasurePageLayout(
        page: RhymePage,
        contentWidth: Float,
        contentHeight: Float,
        scale: Float,
        fontScale: Float
    ): MeasuredPageLayout {
        val signature = buildString {
            append(page.id).append('|')
            append(contentWidth.roundToInt()).append('x').append(contentHeight.roundToInt()).append('|')
            append((fontScale * 100).roundToInt()).append('|')
            append((scale * 100).roundToInt()).append('|')
            page.lines.forEach { append(it.rawText).append('\n') }
        }
        val existing = cachedLayout
        if (existing != null && cachedLayoutKey == signature) {
            return existing
        }

        val rawWordLines: List<Pair<RhymeLine, List<RhymeWordUnit>>> = page.lines.map { line ->
            line to RhymeWordUnitBuilder.buildAtomicWordUnits(line.tokens)
        }

        lyricPaint.typeface = plusJakartaBold
        // Per-page auto-scale ceiling: scale up cleanly on 6-7 bar or fewer-line pages
        val dynamicBaseSp = when {
            page.lines.size <= 4 -> 54f
            page.lines.size <= 7 -> 50f
            else -> 44f
        }
        val upperBound = (dynamicBaseSp * scale * fontScale).coerceIn(26f * scale, 60f * scale)
        val minSize = 20f * scale
        val preferredMin = 28f * scale
        val interBarGapPx = 15f * scale
        val extraIntraPillPad = 6f * scale
        val fitTargetHeight = contentHeight * 0.95f
        var bestLayout: MeasuredPageLayout? = null

        var candidate = upperBound
        while (candidate >= minSize) {
            lyricPaint.textSize = candidate
            val cFm = lyricPaint.fontMetrics
            val pillSpan = (cFm.descent - cFm.ascent) + (candidate * 0.12f) * 1.65f
            val intraLineHeight = maxOf(candidate * 1.36f, pillSpan + extraIntraPillPad)
            val spaceWidth = lyricPaint.measureText(" ")
            val padH = (candidate * 0.105f).coerceAtLeast(2.5f * scale)
            val measuredWordLines = rawWordLines.mapIndexed { barIdx, (line, units) ->
                val measuredWords = units.map { unit ->
                    RhymeWordUnitBuilder.measureWordUnit(unit, lyricPaint, scale, padH, spaceWidth)
                }
                Triple(line, barIdx, measuredWords)
            }
            val wrapped = wrapLines(measuredWordLines, contentWidth, spaceWidth)
            val gapCount = wrapped.drop(1).count { it.isFirstVisualLineOfBar }
            val totalH = (wrapped.size * intraLineHeight) + (gapCount * interBarGapPx)
            if (totalH <= fitTargetHeight || candidate <= minSize) {
                bestLayout = MeasuredPageLayout(
                    pageId = page.id,
                    cardWidth = contentWidth,
                    cardHeight = contentHeight,
                    fontSizePx = candidate,
                    intraLineHeightPx = intraLineHeight,
                    interBarGapPx = interBarGapPx,
                    visualLines = wrapped,
                    spaceWidthPx = spaceWidth,
                    padHPx = padH
                )
                break
            }
            candidate -= if (candidate > preferredMin) 1.5f * scale else 1.25f * scale
        }

        val minFm = run {
            lyricPaint.textSize = minSize
            lyricPaint.fontMetrics
        }
        val minPillSpan = (minFm.descent - minFm.ascent) + (minSize * 0.12f) * 1.65f
        val fallbackIntraH = maxOf(minSize * 1.36f, minPillSpan + extraIntraPillPad)
        val fallbackSpaceW = lyricPaint.measureText(" ")
        val fallbackPadH = (minSize * 0.105f).coerceAtLeast(3.5f * scale)
        val finalLayout = bestLayout ?: run {
            val fallbackMeasured = rawWordLines.mapIndexed { barIdx, (line, units) ->
                val measuredWords = units.map { unit ->
                    RhymeWordUnitBuilder.measureWordUnit(unit, lyricPaint, scale, fallbackPadH, fallbackSpaceW)
                }
                Triple(line, barIdx, measuredWords)
            }
            MeasuredPageLayout(
                pageId = page.id,
                cardWidth = contentWidth,
                cardHeight = contentHeight,
                fontSizePx = minSize,
                intraLineHeightPx = fallbackIntraH,
                interBarGapPx = interBarGapPx,
                visualLines = wrapLines(fallbackMeasured, contentWidth, fallbackSpaceW),
                spaceWidthPx = fallbackSpaceW,
                padHPx = fallbackPadH
            )
        }
        cachedLayoutKey = signature
        cachedLayout = finalLayout
        return finalLayout
    }

    private fun wrapLines(
        measuredWordLines: List<Triple<RhymeLine, Int, List<RhymeWordUnitBuilder.MeasuredWordUnit>>>,
        maxWidth: Float,
        spaceWidth: Float
    ): List<VisualLine> {
        val result = mutableListOf<VisualLine>()
        for ((line, barIdx, units) in measuredWordLines) {
            if (units.isEmpty()) {
                result += VisualLine(line, barIdx, emptyList(), isFirstVisualLineOfBar = true)
                continue
            }

            val barRows = mutableListOf<MutableList<RhymeWordUnitBuilder.MeasuredWordUnit>>()
            var currentRow = mutableListOf<RhymeWordUnitBuilder.MeasuredWordUnit>()
            var currentWidth = 0f

            for (unit in units) {
                if (unit.source.isWhitespace) {
                    if (currentRow.isNotEmpty()) {
                        currentRow += unit
                        currentWidth += unit.totalAdvanceWidth
                    }
                    continue
                }
                val unitWidth = unit.totalAdvanceWidth
                if (currentRow.isNotEmpty() && currentWidth + unitWidth > maxWidth) {
                    while (currentRow.isNotEmpty() && currentRow.last().source.isWhitespace) {
                        currentRow.removeAt(currentRow.lastIndex)
                    }
                    barRows += currentRow
                    currentRow = mutableListOf(unit)
                    currentWidth = unitWidth
                } else {
                    currentRow += unit
                    currentWidth += unitWidth
                }
            }
            while (currentRow.isNotEmpty() && currentRow.last().source.isWhitespace) {
                currentRow.removeAt(currentRow.lastIndex)
            }
            if (currentRow.isNotEmpty() || barRows.isEmpty()) {
                barRows += currentRow
            }

            // Orphan-word protection: pull preceding word down when last row has a single short word and both fit
            if (barRows.size >= 2) {
                val lastRow = barRows.last()
                val prevRow = barRows[barRows.lastIndex - 1]
                val lastWords = lastRow.filter { !it.source.isWhitespace }
                val prevWords = prevRow.filter { !it.source.isWhitespace }
                if (lastWords.size == 1 && lastWords[0].source.fullWord.length <= 10 && prevWords.size >= 3) {
                    val lastWordIdxInPrev = prevRow.indexOfLast { !it.source.isWhitespace }
                    if (lastWordIdxInPrev > 0) {
                        val movedWord = prevRow[lastWordIdxInPrev]
                        val newLastWidth = movedWord.totalAdvanceWidth + spaceWidth + lastWords[0].totalAdvanceWidth
                        if (newLastWidth <= maxWidth) {
                            prevRow.subList(lastWordIdxInPrev, prevRow.size).clear()
                            while (prevRow.isNotEmpty() && prevRow.last().source.isWhitespace) {
                                prevRow.removeAt(prevRow.lastIndex)
                            }
                            val spaceUnit = RhymeWordUnit(" ", isWhitespace = true, tokens = emptyList(), tokenCharStarts = IntArray(0), tokenCharEnds = IntArray(0))
                            lastRow.add(
                                0,
                                RhymeWordUnitBuilder.MeasuredWordUnit(
                                    source = spaceUnit,
                                    totalAdvanceWidth = spaceWidth,
                                    hasAnyPill = false,
                                    spans = emptyList()
                                )
                            )
                            lastRow.add(0, movedWord)
                        }
                    }
                }
            }

            barRows.forEachIndexed { idx, rowWords ->
                result += VisualLine(
                    sourceLine = line,
                    sourceLineIndex = barIdx,
                    words = rowWords,
                    isFirstVisualLineOfBar = idx == 0
                )
            }
        }
        return result
    }

    private fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 1 && paint.measureText(text.substring(0, end) + "…") > maxWidth) {
            end--
        }
        return text.substring(0, end) + "…"
    }

    private fun applyAlpha(argb: Int, alphaFactor: Float): Int {
        val a = (((argb ushr 24) and 0xFF) * alphaFactor.coerceIn(0f, 1f)).roundToInt().coerceIn(0, 255)
        return (a shl 24) or (argb and 0x00FFFFFF)
    }
}
