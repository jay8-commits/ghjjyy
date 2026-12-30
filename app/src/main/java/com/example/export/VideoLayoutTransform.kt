package com.example.export

import android.graphics.Matrix
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.OverlaySettings
import androidx.media3.common.VideoCompositorSettings
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Contrast
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.Presentation
import androidx.media3.effect.RgbAdjustment
import androidx.media3.effect.RgbFilter
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.effect.StaticOverlaySettings
import com.example.model.AspectRatioMode
import com.example.model.RankingImpactFx
import com.example.model.ReactionLayout
import com.example.model.RecapColorPreset
import com.example.model.RecapFraming
import com.example.model.RhymeProject
import com.example.model.RhymeVideoFilter
import com.example.render.CameraMotionProfile
import com.example.render.HeavyCutTransition
import com.example.render.HostTheme
import com.example.render.RankingHostChoreographer
import com.example.render.RankingLayoutHelper
import com.example.render.RankingTimelineHelper
import com.example.render.RankingTimelinePlan
import com.example.render.ReactionLayoutHelper
import com.example.render.RhymeCheckLayoutHelper
import kotlin.math.max
import kotlin.math.min

@OptIn(UnstableApi::class)
object VideoLayoutTransform {

    const val EXPORT_WIDTH = 1080
    const val EXPORT_HEIGHT = 1920

    fun createPresentation(aspectRatio: AspectRatioMode = AspectRatioMode.VERTICAL_9_16): Presentation {
        return Presentation.createForWidthAndHeight(
            aspectRatio.width,
            aspectRatio.height,
            Presentation.LAYOUT_SCALE_TO_FIT
        )
    }

    fun createBottomZoneMatrix(
        project: RhymeProject,
        sourceVideoWidth: Int,
        sourceVideoHeight: Int
    ): Effect {
        val bounds = RhymeCheckLayoutHelper.computeNormalized(project.splitRatio)
        val layer3TopFrac = bounds.layer3TopFraction
        val layer3Frac = bounds.layer3Fraction
        val bottomViewportHeight = EXPORT_HEIGHT * layer3Frac

        val safeW = sourceVideoWidth.coerceAtLeast(16).toFloat()
        val safeH = sourceVideoHeight.coerceAtLeast(16).toFloat()
        val fitScale = min(EXPORT_WIDTH.toFloat() / safeW, EXPORT_HEIGHT.toFloat() / safeH)
        val fittedW = safeW * fitScale
        val fittedH = safeH * fitScale

        val fillScale = max(EXPORT_WIDTH.toFloat() / fittedW, bottomViewportHeight / fittedH)
        val baseScale = fillScale * project.videoZoom.coerceIn(1.0f, 2.2f)

        val translateX = project.videoOffsetX.coerceIn(-0.5f, 0.5f) * 2f
        val translateY = -layer3TopFrac - (project.videoOffsetY.coerceIn(-0.5f, 0.5f) * 2f * layer3Frac)

        return MatrixTransformation { presentationTimeUs ->
            val relMs = (presentationTimeUs / 1000L).coerceAtLeast(0L)
            val punchScale = RhymeCheckLayoutHelper.computeHaymakerPunchFactor(project, relMs)
            val (shakeXPx, shakeYPx) = RhymeCheckLayoutHelper.computeHaymakerShake(
                project = project,
                relativeTimeMs = relMs,
                viewportWidthPx = EXPORT_WIDTH.toFloat()
            )
            val totalScale = baseScale * punchScale
            val txNorm = translateX + (shakeXPx / (EXPORT_WIDTH.toFloat() * 0.5f))
            val tyNorm = translateY - (shakeYPx / (EXPORT_HEIGHT.toFloat() * 0.5f))
            Matrix().apply {
                postScale(totalScale, totalScale)
                postTranslate(txNorm, tyNorm)
            }
        }
    }

    fun createRhymeVideoFilterEffects(filter: RhymeVideoFilter): List<Effect> {
        return when (filter) {
            RhymeVideoFilter.CLEAN -> emptyList()
            RhymeVideoFilter.CYPHER_DARK -> listOf(
                Contrast(0.18f),
                RgbAdjustment.Builder()
                    .setRedScale(0.92f)
                    .setGreenScale(0.96f)
                    .setBlueScale(1.06f)
                    .build()
            )
            RhymeVideoFilter.NOIR -> listOf(
                RgbFilter.createGrayscaleFilter(),
                Contrast(0.24f)
            )
        }
    }

    fun createRecapVideoEffects(
        project: RhymeProject,
        zoom: Float,
        mirror: Boolean,
        sourceVideoWidth: Int,
        sourceVideoHeight: Int
    ): List<Effect> {
        val outAspect = project.outputAspectRatio
        val outW = outAspect.width.toFloat()
        val outH = outAspect.height.toFloat()
        val presentation = createPresentation(outAspect)

        val safeW = sourceVideoWidth.coerceAtLeast(16).toFloat()
        val safeH = sourceVideoHeight.coerceAtLeast(16).toFloat()
        val fitScale = min(outW / safeW, outH / safeH)
        val fittedW = safeW * fitScale
        val fittedH = safeH * fitScale

        val targetScale = if (outAspect == AspectRatioMode.VERTICAL_9_16 && project.recapFraming == RecapFraming.CENTER_CROP) {
            max(outW / fittedW, outH / fittedH) * zoom.coerceIn(1.0f, 2.2f)
        } else {
            // Letterbox Dark (9:16) or 16:9 widescreen
            val letterboxH = if (outAspect == AspectRatioMode.VERTICAL_9_16) outW * (9f / 16f) else outH
            max(outW / fittedW, letterboxH / fittedH) * zoom.coerceIn(1.0f, 2.2f)
        }

        val effects = mutableListOf<Effect>(presentation)
        if (mirror) {
            effects += ScaleAndRotateTransformation.Builder().setScale(-1f, 1f).build()
        }
        effects += MatrixTransformation { _ ->
            Matrix().apply {
                postScale(targetScale, targetScale)
            }
        }
        effects += createRecapColorEffects(project.recapColorPreset)
        return effects
    }

    fun createRecapColorEffects(preset: RecapColorPreset): List<Effect> {
        return when (preset) {
            RecapColorPreset.CLEAN -> emptyList()
            RecapColorPreset.CINEMATIC_WARM -> listOf(
                Contrast(0.18f),
                RgbAdjustment.Builder()
                    .setRedScale(1.08f)
                    .setGreenScale(1.01f)
                    .setBlueScale(0.88f)
                    .build()
            )
            RecapColorPreset.NOIR -> listOf(
                RgbFilter.createGrayscaleFilter(),
                Contrast(0.28f)
            )
        }
    }

    fun createFullFrameCropEffects(
        zoom: Float,
        offsetY: Float,
        sourceVideoWidth: Int,
        sourceVideoHeight: Int
    ): List<Effect> {
        val outW = EXPORT_WIDTH.toFloat()
        val outH = EXPORT_HEIGHT.toFloat()
        val safeW = sourceVideoWidth.coerceAtLeast(16).toFloat()
        val safeH = sourceVideoHeight.coerceAtLeast(16).toFloat()
        val fitScale = min(outW / safeW, outH / safeH)
        val fillScale = max(outW / (safeW * fitScale), outH / (safeH * fitScale))
        val totalScale = fillScale * zoom.coerceIn(1.0f, 2.2f)
        val ty = offsetY.coerceIn(-0.5f, 0.5f) * 2f

        return listOf(
            createPresentation(AspectRatioMode.VERTICAL_9_16),
            MatrixTransformation { _ ->
                Matrix().apply {
                    postScale(totalScale, totalScale)
                    postTranslate(0f, ty)
                }
            }
        )
    }

    fun computeRankingHorizontalPanNorm(
        zoom: Float,
        cropX: Float,
        cropZoom: Float,
        visualShieldEnabled: Boolean
    ): Float {
        val combinedUserZoom = zoom.coerceIn(1.0f, 2.2f) * cropZoom.coerceIn(1.0f, 1.4f)
        val shieldCropScale = if (visualShieldEnabled) 1.08f else 1.0f
        val safeScaleMargin = ((combinedUserZoom * shieldCropScale) - 1.0f).coerceIn(0f, 0.45f)
        return (0.5f - cropX.coerceIn(0f, 1f)) * 2f * safeScaleMargin
    }

    fun createRankingClipEffects(
        zoom: Float,
        offsetY: Float,
        sourceVideoWidth: Int,
        sourceVideoHeight: Int,
        impactFx: RankingImpactFx = RankingImpactFx.NONE,
        impactBeatOffsetMs: Long = 0L,
        heavyEditPolish: Boolean = false,
        cameraMotion: CameraMotionProfile = CameraMotionProfile.SETTLE_PUSH,
        clipDurationMs: Long = 4500L,
        highlightBeatOffsetMs: Long = -1L,
        theme: HostTheme? = null,
        segmentClipOffsetMs: Long = 0L,
        v35Overdrive: Boolean = false,
        cutTransition: HeavyCutTransition = HeavyCutTransition.WHITE_IMPACT_FLASH,
        slotIndex: Int = 0,
        isFreezeSegment: Boolean = false,
        isTeaserSegment: Boolean = false,
        cardTakeoverEnabled: Boolean = false,
        rankingItem: com.example.model.RankingItem? = null,
        hasTeaser: Boolean = false,
        flipH: Boolean = false,
        visualShieldEnabled: Boolean = false,
        visualShieldWarmTint: Boolean = true,
        isClimaxBw: Boolean = false,
        cleanMinimalFrame: Boolean = false,
        climaxBwDurationMs: Long = 0L,
        cropX: Float = 0.5f,
        cropZoom: Float = 1.0f,
        videoColorBoost: Boolean = false
    ): List<Effect> {
        val topBarPx = if (cleanMinimalFrame) {
            RankingLayoutHelper.RANKING_CLEAN_TOP_BAR_HEIGHT
        } else {
            RankingLayoutHelper.RANKING_TOP_BAR_HEIGHT
        }
        val topHeaderFrac = topBarPx / EXPORT_HEIGHT.toFloat()
        val bottomViewportHeight = EXPORT_HEIGHT * (1f - topHeaderFrac)

        val safeW = sourceVideoWidth.coerceAtLeast(16).toFloat()
        val safeH = sourceVideoHeight.coerceAtLeast(16).toFloat()
        val fitScale = min(EXPORT_WIDTH.toFloat() / safeW, EXPORT_HEIGHT.toFloat() / safeH)
        val fittedW = safeW * fitScale
        val fittedH = safeH * fitScale

        val fillScale = max(EXPORT_WIDTH.toFloat() / fittedW, bottomViewportHeight / fittedH)
        val shieldCropScale = if (visualShieldEnabled) 1.08f else 1.0f
        val clampedZoom = zoom.coerceIn(1.0f, 2.2f)
        val clampedCropZoom = cropZoom.coerceIn(1.0f, 1.4f)
        val baseScale = fillScale * clampedZoom * clampedCropZoom * shieldCropScale
        val baseTranslateX = computeRankingHorizontalPanNorm(
            zoom = clampedZoom,
            cropX = cropX,
            cropZoom = clampedCropZoom,
            visualShieldEnabled = visualShieldEnabled
        )
        val baseTranslateY = -topHeaderFrac - (offsetY.coerceIn(-0.5f, 0.5f) * 2f * (1f - topHeaderFrac))

        val effects = mutableListOf<Effect>(
            createPresentation(AspectRatioMode.VERTICAL_9_16)
        )
        if (flipH) {
            effects += ScaleAndRotateTransformation.Builder()
                .setScale(-1f, 1f)
                .build()
        }
        effects += MatrixTransformation { presentationTimeUs ->
            if (isTeaserSegment) {
                Matrix().apply {
                    postScale(baseScale * 1.08f, baseScale * 1.08f)
                    postScale(1f, EXPORT_HEIGHT.toFloat() / EXPORT_WIDTH.toFloat())
                    postRotate(1.5f) // -1.5 deg clockwise in Y-up NDC
                    postScale(1f, EXPORT_WIDTH.toFloat() / EXPORT_HEIGHT.toFloat())
                    postTranslate(baseTranslateX, baseTranslateY)
                }
            } else {
                val itemLocalMs = (presentationTimeUs / 1000L).coerceAtLeast(0L)
                val sourceElapsedMs = if (isFreezeSegment) segmentClipOffsetMs else segmentClipOffsetMs + itemLocalMs
                val impact = RankingTimelineHelper.computeImpactTransformForOffset(
                    fx = impactFx,
                    elapsedMs = sourceElapsedMs - impactBeatOffsetMs,
                    viewportWidthPx = EXPORT_WIDTH.toFloat()
                )
                val heavy = if (heavyEditPolish || v35Overdrive) {
                    RankingHostChoreographer.computeHeavyEditClipTransform(
                        profile = cameraMotion,
                        clipElapsedMs = sourceElapsedMs,
                        clipDurationMs = clipDurationMs,
                        highlightBeatOffsetMs = highlightBeatOffsetMs,
                        viewportWidthPx = EXPORT_WIDTH.toFloat(),
                        v35Overdrive = v35Overdrive,
                        cutTransition = cutTransition,
                        slotIndex = slotIndex,
                        hasTeaser = hasTeaser
                    )
                } else {
                    null
                }
                val freezeBoost = if (isFreezeSegment) 1.08f else 1.0f
                val takeover = !cleanMinimalFrame && cardTakeoverEnabled && rankingItem != null &&
                    RankingTimelinePlan.isCardTakeoverClipWindow(
                        item = rankingItem,
                        displayOrderIndex = slotIndex,
                        clipElapsedMs = sourceElapsedMs,
                        isInFreeze = isFreezeSegment
                    )
                val takeoverScale = if (takeover) 0.86f else 1.0f
                val takeoverTilt = if (takeover) {
                    if (slotIndex % 2 == 0) -2.2f else 2.2f
                } else 0f

                val bwShake = if (isClimaxBw) {
                    RankingTimelineHelper.computeClimaxBwMicroShake(
                        elapsedInBwMs = itemLocalMs,
                        viewportWidthPx = EXPORT_WIDTH.toFloat()
                    )
                } else {
                    RankingTimelineHelper.RankingImpactTransform()
                }
                val climaxBwZoom = if (isClimaxBw && climaxBwDurationMs > 0L) {
                    val bwProg = (itemLocalMs.toFloat() / climaxBwDurationMs.toFloat()).coerceIn(0f, 1f)
                    1.0f + 0.07f * bwProg
                } else {
                    1.0f
                }
                val totalScale = baseScale * impact.scale * (heavy?.scale ?: 1.0f) * freezeBoost * takeoverScale * climaxBwZoom
                val rotDeg = (heavy?.rotationDeg ?: 0f) + takeoverTilt + bwShake.rotationDeg
                val txPx = impact.translateXPx + (heavy?.translateXPx ?: 0f) + bwShake.translateXPx
                val tyPx = impact.translateYPx + (heavy?.translateYPx ?: 0f) + bwShake.translateYPx
                val txNorm = baseTranslateX + (txPx / (EXPORT_WIDTH.toFloat() * 0.5f))
                val tyNorm = baseTranslateY - (tyPx / (EXPORT_HEIGHT.toFloat() * 0.5f))
                Matrix().apply {
                    postScale(totalScale, totalScale)
                    if (kotlin.math.abs(rotDeg) > 0.01f) {
                        postScale(1f, EXPORT_HEIGHT.toFloat() / EXPORT_WIDTH.toFloat())
                        postRotate(-rotDeg)
                        postScale(1f, EXPORT_WIDTH.toFloat() / EXPORT_HEIGHT.toFloat())
                    }
                    postTranslate(txNorm, tyNorm)
                }
            }
        }
        val hasThemeGrade = (heavyEditPolish || v35Overdrive) && theme != null
        if (isClimaxBw) {
            effects += RgbFilter.createGrayscaleFilter()
            effects += Contrast(0.26f)
        } else {
            if (hasThemeGrade && theme != null) {
                effects += Contrast(0.10f)
                effects += RgbAdjustment.Builder()
                    .setRedScale(theme.redScale)
                    .setGreenScale(theme.greenScale)
                    .setBlueScale(theme.blueScale)
                    .build()
            }
            if (visualShieldEnabled) {
                if (!hasThemeGrade) {
                    effects += Contrast(0.06f)
                    effects += RgbAdjustment.Builder()
                        .setRedScale(if (visualShieldWarmTint) 1.03f else 0.97f)
                        .setGreenScale(1.00f)
                        .setBlueScale(if (visualShieldWarmTint) 0.96f else 1.03f)
                        .build()
                }
                effects += HslAdjustment.Builder()
                    .adjustSaturation(5f)
                    .build()
            }
            if (videoColorBoost) {
                // Highlight-safe contrast (+0.05) + saturation (+8) with ZERO additive brightness offset
                effects += Contrast(0.05f)
                effects += HslAdjustment.Builder()
                    .adjustSaturation(8f)
                    .build()
            }
        }
        return effects
    }

    fun createReactionCompositorSettings(project: RhymeProject): VideoCompositorSettings {
        return object : VideoCompositorSettings {
            override fun getOutputSize(inputSizes: List<Size>): Size {
                return Size(EXPORT_WIDTH, EXPORT_HEIGHT)
            }

            override fun getOverlaySettings(inputId: Int, presentationTimeUs: Long): OverlaySettings {
                // inputId 0 = Source video sequence, inputId 1 = Reactor video sequence
                val isSource = (inputId == 0)
                return if (project.reactionLayout == ReactionLayout.SPLIT_SCREEN) {
                    val split = project.reactionSplitRatio.coerceIn(0.40f, 0.60f)
                    val topFrac = split
                    val bottomFrac = 1f - split
                    val placeOnTop = if (project.swapPositions) !isSource else isSource

                    if (placeOnTop) {
                        val centerY = 1f - topFrac
                        StaticOverlaySettings.Builder()
                            .setScale(1f, topFrac)
                            .setOverlayFrameAnchor(0f, 0f)
                            .setBackgroundFrameAnchor(0f, centerY)
                            .build()
                    } else {
                        val centerY = -1f + bottomFrac
                        StaticOverlaySettings.Builder()
                            .setScale(1f, bottomFrac)
                            .setOverlayFrameAnchor(0f, 0f)
                            .setBackgroundFrameAnchor(0f, centerY)
                            .build()
                    }
                } else {
                    // PiP: Source is full background (inputId 0), Reactor is corner PiP (inputId 1)
                    if (isSource) {
                        StaticOverlaySettings.Builder()
                            .setScale(1f, 1f)
                            .setOverlayFrameAnchor(0f, 0f)
                            .setBackgroundFrameAnchor(0f, 0f)
                            .build()
                    } else {
                        val pip = ReactionLayoutHelper.computePipNormalizedRect(project.pipCorner, project.pipScale)
                        val scaleX = pip.right - pip.left
                        val scaleY = pip.bottom - pip.top
                        val centerXNorm = ((pip.left + pip.right) * 0.5f) * 2f - 1f
                        val centerYNorm = 1f - ((pip.top + pip.bottom) * 0.5f) * 2f
                        StaticOverlaySettings.Builder()
                            .setScale(scaleX, scaleY)
                            .setOverlayFrameAnchor(0f, 0f)
                            .setBackgroundFrameAnchor(centerXNorm, centerYNorm)
                            .build()
                    }
                }
            }
        }
    }
}
