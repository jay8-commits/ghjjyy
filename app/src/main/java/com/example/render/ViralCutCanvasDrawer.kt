package com.example.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.Rect
import android.graphics.RectF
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
import com.example.model.RhymeLine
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
        val listX = 48f * scale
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
    private val haymakerBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val haymakerBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val haymakerGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val eqBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val countdownTrackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val countdownFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val layer3VignettePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val vinylDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val clearPaint = Paint().apply {
        xfermode = android.graphics.PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    }

    private var cachedVignetteKey: String = ""

    private val cardRect = RectF()
    private val pillRect = RectF()
    private val markerRect = RectF()
    private val popupCardRect = RectF()
    private val popupThumbRect = RectF()
    private val popupSrcRect = Rect()
    private val trackRect = RectF()
    private val scoreboardRect = RectF()
    private val haymakerRect = RectF()
    private val eqBarRect = RectF()
    private val countdownRect = RectF()
    private val popupClipPath = Path()
    private val popupIconPath = Path()
    private val pillPath = Path()
    private val pillRadii = FloatArray(8)
    private val eqBarWeights = floatArrayOf(
        0.52f, 0.78f, 0.96f, 0.68f, 1.00f, 0.84f,
        0.62f, 0.92f, 0.74f, 0.88f, 0.56f, 0.72f
    )

    private var lastEmojiShadowScale = -1f

    private data class VisualLine(
        val sourceLine: RhymeLine,
        val words: List<RhymeWordUnit>,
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
        val spaceWidthPx: Float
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
        val headerTop = 66f * scale

        var totalTaggedSyllables = 0
        var triggeredTaggedSyllables = 0
        var lastMultiTriggerMs = -1L
        for (pg in project.pages) {
            for (ln in pg.lines) {
                for (tok in ln.tokens) {
                    if (tok.groupIndex != null) {
                        totalTaggedSyllables++
                        if (tok.triggerMs >= 0L && lyricTimeMs >= tok.triggerMs) {
                            triggeredTaggedSyllables++
                            if (tok.triggerMs > lastMultiTriggerMs) {
                                lastMultiTriggerMs = tok.triggerMs
                            }
                        }
                    }
                }
            }
        }

        // Top-Right Bold MULTI Scoreboard Box/Pill with 120ms scale-pop (1.0x -> 1.14x -> 1.0x)
        val popElapsed = if (lastMultiTriggerMs >= 0L) (lyricTimeMs - lastMultiTriggerMs) else -1L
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

        val scoreLabel = "MULTIS"
        scoreboardLabelPaint.typeface = jetBrainsMonoBold
        scoreboardLabelPaint.textSize = 17f * scale
        scoreboardLabelPaint.color = 0xFFFACC15.toInt()
        val labelW = scoreboardLabelPaint.measureText(scoreLabel)
        val labelFm = scoreboardLabelPaint.fontMetrics

        val liveNumStr = triggeredTaggedSyllables.toString()
        val totalNumStr = if (totalTaggedSyllables > 0) "/$totalTaggedSyllables" else ""
        scoreboardNumberPaint.typeface = spaceGroteskBold
        scoreboardNumberPaint.textSize = 46f * scale
        scoreboardNumberPaint.color = if (triggeredTaggedSyllables > 0) 0xFFFDE047.toInt() else 0xFFF8FAFC.toInt()
        val liveNumW = scoreboardNumberPaint.measureText(liveNumStr)
        val numFm = scoreboardNumberPaint.fontMetrics

        scoreboardTotalPaint.typeface = jetBrainsMonoBold
        scoreboardTotalPaint.textSize = 22f * scale
        scoreboardTotalPaint.color = 0xFF94A3B8.toInt()
        val totalNumW = if (totalNumStr.isNotEmpty()) scoreboardTotalPaint.measureText(totalNumStr) else 0f

        val numRowW = liveNumW + (if (totalNumW > 0f) 4f * scale + totalNumW else 0f)
        val scoreBoxW = maxOf(158f * scale, maxOf(labelW, numRowW) + 40f * scale)
        val scoreBoxH = 110f * scale
        val scoreRight = width - padRight
        val scoreLeft = scoreRight - scoreBoxW
        scoreboardRect.set(scoreLeft, headerTop, scoreRight, headerTop + scoreBoxH)

        scoreboardBgPaint.color = 0xFF121826.toInt()
        scoreboardBorderPaint.color = if (popElapsed in 0L..180L || triggeredTaggedSyllables > 0) {
            0xFFFACC15.toInt()
        } else {
            0xFF2B354B.toInt()
        }
        scoreboardBorderPaint.strokeWidth = (if (popElapsed in 0L..120L) 3f else 2f) * scale
        canvas.drawRoundRect(scoreboardRect, 20f * scale, 20f * scale, scoreboardBgPaint)
        canvas.drawRoundRect(scoreboardRect, 20f * scale, 20f * scale, scoreboardBorderPaint)

        val labelBaseline = scoreboardRect.top + 14f * scale - labelFm.ascent
        canvas.drawText(scoreLabel, scoreboardRect.centerX() - labelW / 2f, labelBaseline, scoreboardLabelPaint)

        val numRowLeft = scoreboardRect.centerX() - numRowW / 2f
        val numBaseline = scoreboardRect.bottom - 18f * scale - numFm.descent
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

        // Top-Left Emcee Name + Compact RHYME CHECK Badge + Optional Beat Pill + Battle Title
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

        val maxTitleWidth = (leftBlockRight - padLeft).coerceAtLeast(160f * scale)
        titlePaint.typeface = plusJakartaMedium
        titlePaint.textSize = 24f * scale
        titlePaint.color = 0xFF94A3B8.toInt()
        val titleText = ellipsize(project.title, titlePaint, maxTitleWidth)
        val titleBaseline = emceeBaseline + 38f * scale
        canvas.drawText(titleText, padLeft, titleBaseline, titlePaint)

        // Full-Verse Accumulating Rhyme Highlighter Card inside Layer 1 (no duplicate Page X/Y pill)
        val cardTop = 204f * scale
        val cardBottom = (layer1Bottom - 16f * scale).coerceAtLeast(cardTop + 120f * scale)
        val cardLeft = padLeft
        val cardRight = width - padRight
        cardRect.set(cardLeft, cardTop, cardRight, cardBottom)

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
            drawPageContent(
                canvas = canvas,
                cardRect = cardRect,
                scale = scale,
                fontScale = project.fontScale.coerceIn(0.8f, 1.3f),
                page = activePage,
                relativeTimeMs = lyricTimeMs,
                isLightCard = isLightCard,
                showActiveUnderline = project.showActiveUnderline,
                pageAlpha = pageAlpha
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

        val openingHookText = project.hookBanner.trim().ifBlank {
            if (totalTaggedSyllables > 0) "🔥 $totalTaggedSyllables MULTIS · ${project.emcee.ifBlank { "EMCEE" }}" else ""
        }
        val showOpeningHook = activePopup == null && relativeTimeMs < 2_000L && openingHookText.isNotBlank()

        val outroStartMs = (clipDur - 2_500L).coerceAtLeast(2_000L)
        val outroText = project.outroCta.trim().ifBlank {
            "TOTAL MULTIS: $totalTaggedSyllables 🔥 · Sino susunod?"
        }
        val showOutroCta = activePopup == null && !showOpeningHook && clipDur > 2_500L && relativeTimeMs >= outroStartMs

        val (idleAlpha, cardAlpha, cardStartMs, cardEndMs) = when {
            activePopup != null -> {
                val (idleA, cardA) = computeNonOverlappingFade(lyricTimeMs, activePopup.startMs, activePopup.endMs)
                Quadruple(idleA, cardA, activePopup.startMs, activePopup.endMs)
            }
            showOpeningHook -> {
                val hookEnd = minOf(2_000L, clipDur)
                val (idleA, cardA) = computeNonOverlappingFade(relativeTimeMs, 0L, hookEnd)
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
                    slideOffsetY = slideOffsetY
                )
                showOpeningHook -> drawLayer2BannerCard(
                    canvas = canvas,
                    width = width,
                    bandTop = bandTop,
                    bandBottom = bandBottom,
                    scale = scale,
                    pillLabel = "OPENING HOOK",
                    headline = openingHookText,
                    accentColor = 0xFFFACC15.toInt(),
                    progressRemaining = ((cardEndMs - relativeTimeMs).toFloat() / (cardEndMs - cardStartMs).coerceAtLeast(1L)).coerceIn(0f, 1f),
                    alphaFactor = cardAlpha,
                    slideOffsetY = slideOffsetY
                )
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
                    slideOffsetY = slideOffsetY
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
        for (i in eqBarWeights.indices) {
            val phaseOsc = (0.72f + 0.28f * kotlin.math.sin(tSec * 12.0 + i * 0.85).toFloat())
            val beatBoost = if (i < 6) kickPulse * 0.34f + snarePulse * 0.08f else snarePulse * 0.30f + kickPulse * 0.12f
            val barFrac = (amp * eqBarWeights[i] * phaseOsc + beatBoost).coerceIn(0.12f, 1f)
            val barH = eqMinH + (eqMaxH - eqMinH) * barFrac
            eqBarRect.set(
                eqX,
                topRowCenterY - barH / 2f,
                eqX + eqBarW,
                topRowCenterY + barH / 2f
            )
            val barColor = if (i % 3 == 0) 0xFF22D3EE.toInt() else 0xFFFACC15.toInt()
            eqBarPaint.color = applyAlpha(barColor, alphaFactor * (0.65f + 0.35f * barFrac))
            canvas.drawRoundRect(eqBarRect, eqBarW / 2f, eqBarW / 2f, eqBarPaint)
            eqX += eqBarW + eqGap
        }

        val handleText = project.watermark.trim().ifBlank {
            val slug = project.emcee.trim().lowercase().replace(Regex("[^a-z0-9_]+"), "")
            if (slug.isNotBlank()) "@$slug · RHYME FLOW" else "@viralcut · RHYME FLOW"
        }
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
        slideOffsetY: Float
    ) {
        val cardLeft = 32f * scale
        val cardRight = width - 32f * scale
        val cardTop = bandTop + 16f * scale + slideOffsetY
        val cardBottom = bandBottom - 16f * scale + slideOffsetY
        if (cardBottom - cardTop < 90f * scale) return

        popupCardRect.set(cardLeft, cardTop, cardRight, cardBottom)
        popupBgPaint.color = 0xFF111827.toInt() // Strictly opaque card surface -> zero bleed-through
        popupBorderPaint.color = applyAlpha(accentColor, alphaFactor)
        popupBorderPaint.strokeWidth = 2.5f * scale
        val cardRadius = 22f * scale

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

        badgePaint.typeface = jetBrainsMonoBold
        badgePaint.textSize = 17f * scale
        val pTextW = badgePaint.measureText(pillLabel)
        val pPadH = 12f * scale
        pillRect.set(contentLeft, cursorY, (contentLeft + pTextW + pPadH * 2f).coerceAtMost(contentRight), cursorY + pillH)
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
        slideOffsetY: Float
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

        // Check resolved image from Vault (never reload per frame; cached Bitmap; hide slot if blank or unavailable)
        val bmp = if (!popup.imageFilename.isNullOrBlank()) {
            popup.imageUri?.let { resolveOrDecodePopupBitmap(it) }?.takeIf { !it.isRecycled }
        } else {
            null
        }

        val textLeft: Float
        if (bmp != null) {
            val thumbSize = (160f * scale).coerceAtMost((cardBottom - cardTop) - 28f * scale)
            val thumbLeft = cardLeft + 22f * scale
            val thumbTop = (cardTop + cardBottom - thumbSize) / 2f
            popupThumbRect.set(thumbLeft, thumbTop, thumbLeft + thumbSize, thumbTop + thumbSize)

            // Center-crop square source rect so portrait/landscape Vault images never stretch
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
            popupIconPath.addRoundRect(popupThumbRect, 18f * scale, 18f * scale, Path.Direction.CW)
            canvas.save()
            canvas.clipPath(popupIconPath)
            canvas.drawBitmap(bmp, popupSrcRect, popupThumbRect, popupBitmapPaint)
            canvas.restore()

            pillBorderPaint.color = applyAlpha(0xFF475569.toInt(), alphaFactor)
            pillBorderPaint.strokeWidth = 1.5f * scale
            canvas.drawRoundRect(popupThumbRect, 18f * scale, 18f * scale, pillBorderPaint)

            textLeft = popupThumbRect.right + 22f * scale
        } else {
            // No image (or blank popup_img): hide thumbnail completely and expand across full card width
            textLeft = cardLeft + 26f * scale
        }

        val textRight = cardRight - 24f * scale
        val textMaxW = (textRight - textLeft).coerceAtLeast(140f * scale)

        // Prepare Pill + Title + 2-3 line wrapped Subtitle, then vertically center the whole stack inside card
        val pillH = 28f * scale
        val gapAfterPill = 8f * scale
        val gapAfterTitle = 6f * scale

        val heading = popup.title.ifBlank {
            popup.imageFilename?.substringBeforeLast('.')?.replace('_', ' ') ?: "Punchline Reference"
        }
        popupTitlePaint.typeface = spaceGroteskBold
        var titleSize = 35f * scale // 34sp-38sp target
        while (titleSize > 29f * scale) {
            popupTitlePaint.textSize = titleSize
            if (popupTitlePaint.measureText(heading) <= textMaxW) break
            titleSize -= 1.5f * scale
        }
        popupTitlePaint.textSize = titleSize
        val fittedHeading = ellipsize(heading, popupTitlePaint, textMaxW)
        val titleFm = popupTitlePaint.fontMetrics
        val titleH = titleFm.descent - titleFm.ascent

        val subText = popup.subtitle.trim()
        popupSubPaint.typeface = plusJakartaMedium
        popupSubPaint.textSize = 27f * scale // 26sp-30sp target
        val wrappedSub = if (subText.isNotEmpty()) wrapPlainText(subText, popupSubPaint, textMaxW).take(3) else emptyList()
        val subFm = popupSubPaint.fontMetrics
        val subLineH = (subFm.descent - subFm.ascent) + 3f * scale
        val subBlockH = if (wrappedSub.isEmpty()) 0f else (wrappedSub.size * subLineH + gapAfterTitle)

        val totalStackH = pillH + gapAfterPill + titleH + subBlockH
        val availableCardH = (cardBottom - cardTop) - 8f * scale
        var cursorY = cardTop + ((availableCardH - totalStackH).coerceAtLeast(14f * scale)) / 2f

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

        val pillLabel = "PUNCHLINE EXPLAINER"
        badgePaint.typeface = jetBrainsMonoBold
        badgePaint.textSize = 17f * scale
        val pillTextW = badgePaint.measureText(pillLabel)
        val pillPadH = 12f * scale
        pillRect.set(pillLeft, cursorY, (pillLeft + pillTextW + pillPadH * 2f).coerceAtMost(textRight), cursorY + pillH)
        pillBgPaint.color = applyAlpha(0xFFFACC15.toInt(), alphaFactor)
        canvas.drawRoundRect(pillRect, pillH / 2f, pillH / 2f, pillBgPaint)
        badgePaint.color = applyAlpha(0xFF0F172A.toInt(), alphaFactor)
        val bFm = badgePaint.fontMetrics
        canvas.drawText(
            pillLabel,
            pillRect.left + pillPadH,
            pillRect.centerY() - (bFm.ascent + bFm.descent) / 2f,
            badgePaint
        )

        cursorY += pillH + gapAfterPill

        // 2) Bold Title (34sp-38sp, color-safe emoji runs)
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

        // 3) 2-3 Line Auto-Wrapped Subtitle (26sp-30sp, color-safe emoji runs)
        if (wrappedSub.isNotEmpty()) {
            val subColor = applyAlpha(0xFFE2E8F0.toInt(), alphaFactor)
            for (line in wrappedSub) {
                val subBaseline = cursorY - subFm.ascent
                drawPlainRunsWithEmoji(
                    canvas = canvas,
                    text = line,
                    startX = textLeft,
                    baselineY = subBaseline,
                    textPaint = popupSubPaint,
                    textColor = subColor,
                    alphaFactor = alphaFactor
                )
                cursorY += subLineH
            }
        }

        // 4) Sleek bottom countdown bar showing remaining popup duration
        val totalPopupDur = (popup.endMs - popup.startMs).coerceAtLeast(1L).toFloat()
        val remainingFrac = ((popup.endMs - lyricTimeMs).toFloat() / totalPopupDur).coerceIn(0f, 1f)
        val countdownH = (6f * scale).coerceAtLeast(3.5f)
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
            val uri = Uri.parse(uriString)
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
                    relativeTimeMs = relativeTimeMs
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
                autoTeaserEnabled = project.autoTeaserEnabled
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
        val fadeMs = 140f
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
        pageAlpha: Float
    ) {
        val innerPadH = 38f * scale
        val innerPadTop = 24f * scale
        val innerPadBottom = 24f * scale
        val contentWidth = (cardRect.width() - innerPadH * 2f).coerceAtLeast(100f)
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
        // Symmetrical vertical centering inside Layer 1 card
        val startTop = cardRect.top + innerPadTop + (verticalSlack * 0.50f)

        canvas.save()
        canvas.clipRect(cardRect.left + 8f * scale, cardRect.top + 8f * scale, cardRect.right - 8f * scale, cardRect.bottom - 8f * scale)

        val padV = (layout.fontSizePx * 0.12f)
        val padH = (layout.fontSizePx * 0.10f)
        val cornerR = (layout.fontSizePx * 0.22f)

        var runningTop = startTop
        var activeBlockTop = -1f
        var activeBlockBottom = -1f
        var activeLineIsHaymaker = false
        val lineTops = FloatArray(layout.visualLines.size)
        for (idx in layout.visualLines.indices) {
            val vl = layout.visualLines[idx]
            if (idx > 0 && vl.isFirstVisualLineOfBar) {
                runningTop += layout.interBarGapPx
            }
            lineTops[idx] = runningTop
            val isBarActiveNow = relativeTimeMs >= vl.sourceLine.startMs && relativeTimeMs < vl.sourceLine.endMs
            if (isBarActiveNow) {
                if (activeBlockTop < 0f) {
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
                    cardRect.left + 14f * scale,
                    activeBlockTop - 4f * scale,
                    cardRect.right - 14f * scale,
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

                val barLeft = cardRect.left + 18f * scale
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
                val barWidth = (6f * scale).coerceAtLeast(4f)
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
                val barLeft = cardRect.left + 18f * scale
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

        layout.visualLines.forEachIndexed { visualIdx, vLine ->
            val lineTop = lineTops[visualIdx]
            val baselineY = lineTop + (layout.intraLineHeightPx - textBoxHeight) / 2f - fm.ascent

            val isBarActive = relativeTimeMs >= vLine.sourceLine.startMs && relativeTimeMs < vLine.sourceLine.endMs
            val isBarFinished = relativeTimeMs >= vLine.sourceLine.endMs
            val focusAlpha = when {
                isBarActive -> 1.0f
                isBarFinished -> 0.85f
                else -> 0.45f
            }
            val effectiveAlpha = (pageAlpha * focusAlpha).coerceIn(0.12f, 1.0f)

            lyricPaint.color = applyAlpha(baseTextColor, effectiveAlpha)

            var cursorX = cardRect.left + innerPadH

            var totalLineWidth = 0f
            for (word in vLine.words) {
                totalLineWidth += if (word.isWhitespace) layout.spaceWidthPx else lyricPaint.measureText(word.fullWord)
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

            for (word in vLine.words) {
                if (word.isWhitespace) {
                    cursorX += layout.spaceWidthPx
                    continue
                }

                val wordWidth = lyricPaint.measureText(word.fullWord)

                // Draw merged-seam highlight pills strictly aligned to glyph advance widths
                for (tIdx in word.tokens.indices) {
                    val token = word.tokens[tIdx]
                    val group = token.groupIndex ?: continue
                    if (token.triggerMs < 0L || relativeTimeMs < token.triggerMs) continue

                    val elapsed = (relativeTimeMs - token.triggerMs).coerceIn(0L, 120L)
                    val progress = elapsed / 120f
                    val ease = 1f - (1f - progress) * (1f - progress) * (1f - progress)

                    val cStart = word.tokenCharStarts[tIdx]
                    val cEnd = word.tokenCharEnds[tIdx]
                    val xStart = cursorX + if (cStart == 0) 0f else lyricPaint.measureText(word.fullWord, 0, cStart)
                    val xEnd = cursorX + lyricPaint.measureText(word.fullWord, 0, cEnd)

                    val prevActive = tIdx > 0 &&
                        word.tokens[tIdx - 1].groupIndex != null &&
                        word.tokens[tIdx - 1].triggerMs in 0L..relativeTimeMs
                    val nextActive = tIdx < word.tokens.lastIndex &&
                        word.tokens[tIdx + 1].groupIndex != null &&
                        word.tokens[tIdx + 1].triggerMs in 0L..relativeTimeMs

                    val leftExpand = when {
                        prevActive -> 0f // Flush seam with zero collision
                        tIdx == 0 -> padH
                        else -> 1.5f * scale // Minimal non-colliding edge after plain prefix inside word
                    }
                    val rightExpand = when {
                        nextActive -> 0f // Flush seam with zero collision
                        tIdx == word.tokens.lastIndex -> padH
                        else -> 1.5f * scale
                    }

                    val rawTop = baselineY + fm.ascent - padV
                    val rawBottom = baselineY + fm.descent + padV * 0.65f
                    val centerY = (rawTop + rawBottom) / 2f
                    val halfH = ((rawBottom - rawTop) / 2f) * (0.85f + 0.15f * ease)

                    markerRect.set(
                        xStart - leftExpand,
                        centerY - halfH,
                        xEnd + rightExpand,
                        centerY + halfH
                    )

                    val baseColor = RhymeColors.colorIntForGroup(group, isDarkCard = !isLightCard)
                    markerPaint.color = applyAlpha(baseColor, ease * effectiveAlpha)

                    val rLeft = if (prevActive) 0f else cornerR
                    val rRight = if (nextActive) 0f else cornerR
                    pillRadii[0] = rLeft; pillRadii[1] = rLeft
                    pillRadii[2] = rRight; pillRadii[3] = rRight
                    pillRadii[4] = rRight; pillRadii[5] = rRight
                    pillRadii[6] = rLeft; pillRadii[7] = rLeft
                    pillPath.rewind()
                    pillPath.addRoundRect(markerRect, pillRadii, Path.Direction.CW)
                    canvas.drawPath(pillPath, markerPaint)
                }

                // Draw base word with full kerning
                canvas.drawText(word.fullWord, cursorX, baselineY, lyricPaint)

                // Re-ink every active highlighted syllable on BOTH Light and Dark cards using luminance contrast
                for (tIdx in word.tokens.indices) {
                    val token = word.tokens[tIdx]
                    val group = token.groupIndex ?: continue
                    if (token.triggerMs < 0L || relativeTimeMs < token.triggerMs) continue

                    val elapsed = (relativeTimeMs - token.triggerMs).coerceIn(0L, 120L)
                    val progress = elapsed / 120f
                    val ease = 1f - (1f - progress) * (1f - progress) * (1f - progress)

                    val baseColor = RhymeColors.colorIntForGroup(group, isDarkCard = !isLightCard)
                    val contrastInk = RhymeColors.contrastInkForPill(baseColor)
                    lyricHighlightInkPaint.color = applyAlpha(contrastInk, effectiveAlpha * ease)

                    val cStart = word.tokenCharStarts[tIdx]
                    val cEnd = word.tokenCharEnds[tIdx]
                    val xStart = cursorX + if (cStart == 0) 0f else lyricPaint.measureText(word.fullWord, 0, cStart)
                    val xEnd = cursorX + lyricPaint.measureText(word.fullWord, 0, cEnd)

                    val prevActive = tIdx > 0 &&
                        word.tokens[tIdx - 1].groupIndex != null &&
                        word.tokens[tIdx - 1].triggerMs in 0L..relativeTimeMs
                    val nextActive = tIdx < word.tokens.lastIndex &&
                        word.tokens[tIdx + 1].groupIndex != null &&
                        word.tokens[tIdx + 1].triggerMs in 0L..relativeTimeMs

                    val clipL = xStart - if (prevActive) 0f else 1f
                    val clipR = xEnd + if (nextActive) 0f else 1f

                    canvas.save()
                    canvas.clipRect(clipL, baselineY + fm.ascent - padV, clipR, baselineY + fm.descent + padV)
                    canvas.drawText(word.fullWord, cursorX, baselineY, lyricHighlightInkPaint)
                    canvas.restore()
                }

                cursorX += wordWidth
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
            val wrapped = wrapLines(rawWordLines, contentWidth, spaceWidth)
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
                    spaceWidthPx = spaceWidth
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
        val finalLayout = bestLayout ?: MeasuredPageLayout(
            pageId = page.id,
            cardWidth = contentWidth,
            cardHeight = contentHeight,
            fontSizePx = minSize,
            intraLineHeightPx = fallbackIntraH,
            interBarGapPx = interBarGapPx,
            visualLines = wrapLines(rawWordLines, contentWidth, lyricPaint.measureText(" ")),
            spaceWidthPx = lyricPaint.measureText(" ")
        )
        cachedLayoutKey = signature
        cachedLayout = finalLayout
        return finalLayout
    }

    private fun wrapLines(
        rawWordLines: List<Pair<RhymeLine, List<RhymeWordUnit>>>,
        maxWidth: Float,
        spaceWidth: Float
    ): List<VisualLine> {
        val result = mutableListOf<VisualLine>()
        for ((line, units) in rawWordLines) {
            if (units.isEmpty()) {
                result += VisualLine(line, emptyList(), isFirstVisualLineOfBar = true)
                continue
            }

            val barRows = mutableListOf<MutableList<RhymeWordUnit>>()
            var currentRow = mutableListOf<RhymeWordUnit>()
            var currentWidth = 0f

            for (unit in units) {
                if (unit.isWhitespace) {
                    if (currentRow.isNotEmpty()) {
                        currentRow += unit
                        currentWidth += spaceWidth
                    }
                    continue
                }
                val unitWidth = lyricPaint.measureText(unit.fullWord)
                if (currentRow.isNotEmpty() && currentWidth + unitWidth > maxWidth) {
                    while (currentRow.isNotEmpty() && currentRow.last().isWhitespace) {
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
            while (currentRow.isNotEmpty() && currentRow.last().isWhitespace) {
                currentRow.removeAt(currentRow.lastIndex)
            }
            if (currentRow.isNotEmpty() || barRows.isEmpty()) {
                barRows += currentRow
            }

            // Orphan-word protection: pull preceding word down when last row has a single short word and both fit
            if (barRows.size >= 2) {
                val lastRow = barRows.last()
                val prevRow = barRows[barRows.lastIndex - 1]
                val lastWords = lastRow.filter { !it.isWhitespace }
                val prevWords = prevRow.filter { !it.isWhitespace }
                if (lastWords.size == 1 && lastWords[0].fullWord.length <= 10 && prevWords.size >= 3) {
                    val lastWordIdxInPrev = prevRow.indexOfLast { !it.isWhitespace }
                    if (lastWordIdxInPrev > 0) {
                        val movedWord = prevRow[lastWordIdxInPrev]
                        val newLastWidth = lyricPaint.measureText(movedWord.fullWord) + spaceWidth +
                            lyricPaint.measureText(lastWords[0].fullWord)
                        if (newLastWidth <= maxWidth) {
                            prevRow.subList(lastWordIdxInPrev, prevRow.size).clear()
                            while (prevRow.isNotEmpty() && prevRow.last().isWhitespace) {
                                prevRow.removeAt(prevRow.lastIndex)
                            }
                            lastRow.add(0, RhymeWordUnit(" ", isWhitespace = true, tokens = emptyList(), tokenCharStarts = IntArray(0), tokenCharEnds = IntArray(0)))
                            lastRow.add(0, movedWord)
                        }
                    }
                }
            }

            barRows.forEachIndexed { idx, rowWords ->
                result += VisualLine(
                    sourceLine = line,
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
