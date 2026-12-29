package com.example.render

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.example.model.RhymeProject
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Zero-allocation 2.5D procedural Canvas vector renderer for ViralCut Studio Ranking Mode.
 * All Paint, Path, RectF, Shader, and particle/speed-line arrays are preallocated once per instance.
 */
class RankingHostDrawer(
    private val displayBoldTypeface: Typeface = Typeface.DEFAULT_BOLD
) {

    data class HostOuterBounds(
        val stageLeft: Float,
        val stageTop: Float,
        val stageRight: Float,
        val stageBottom: Float,
        val headroomTopY: Float
    )

    companion object {
        private const val SPEED_LINE_COUNT = 28

        fun computeHostOuterBounds(width: Int, height: Int): HostOuterBounds {
            val scale = width / 1080f
            val stageW = width * 0.195f
            val stageH = stageW * 1.08f
            val stageLeft = width * 0.028f
            val stageBottom = height * 0.775f
            val stageTop = stageBottom - stageH
            val headroomTopY = (stageTop - 28f * scale).coerceAtLeast(height * 0.61f)
            return HostOuterBounds(
                stageLeft = stageLeft,
                stageTop = stageTop,
                stageRight = stageLeft + stageW,
                stageBottom = stageBottom,
                headroomTopY = headroomTopY
            )
        }

        /**
         * Computes strictly clamped outer-corner safe-zone bounds for any [HostAnchor] and
         * [HostScaleTier] (respecting Y>367 header, X<=915 right UI rail, Y<=1520 bottom 20%
         * deadzone, side_list slot 7 on the left half, and keeping outside center X=270..810 Y=520..1360).
         */
        fun computeRoamOuterBounds(
            width: Int,
            height: Int,
            centerXNorm: Float,
            centerYNorm: Float,
            roamScale: Float,
            isTakeover: Boolean,
            sideListBottomY: Float = height * 0.545f
        ): HostOuterBounds {
            val scale = width / 1080f
            val baseStageW = width * 0.128f
            val baseStageH = baseStageW * 1.08f
            val minX = 18f * scale
            val maxRightX = 915f * scale
            val minTopY = 368f * scale
            val maxBottomY = (1520f * (height / 1920f)).coerceAtMost(height * 0.795f)

            val clampedMult = roamScale.coerceIn(0.85f, 1.50f)
            val stageW = baseStageW * clampedMult
            val stageH = baseStageH * clampedMult

            val headroomEst = 26f * scale * clampedMult.coerceAtMost(1.35f)
            val isLeftCorner = centerXNorm < 0.50f

            var left = (centerXNorm * width) - stageW * 0.5f
            var top = (centerYNorm * height) - stageH * 0.5f

            if (isLeftCorner) {
                left = left.coerceIn(minX, (268f * scale - stageW).coerceAtLeast(minX))
                val minLeftTop = maxOf(minTopY + headroomEst, sideListBottomY + headroomEst + 14f * scale)
                top = top.coerceIn(minLeftTop, (maxBottomY - stageH).coerceAtLeast(minLeftTop))
            } else {
                left = left.coerceIn((maxRightX - stageW).coerceAtLeast(minX), (maxRightX - stageW).coerceAtLeast(minX))
                val minRightTop = minTopY + headroomEst
                if (centerYNorm < 0.50f) {
                    val maxUpperTop = (518f * (height / 1920f) - stageH * 0.5f).coerceAtLeast(minRightTop)
                    top = top.coerceIn(minRightTop, maxUpperTop)
                } else {
                    val minLowerTop = (1362f * (height / 1920f) - stageH * 0.5f).coerceAtLeast(minRightTop)
                    top = top.coerceIn(minLowerTop, (maxBottomY - stageH).coerceAtLeast(minLowerTop))
                }
            }

            val stageRight = left + stageW
            val stageBottom = top + stageH
            val headroomMin = if (isLeftCorner) {
                maxOf(minTopY, sideListBottomY + 14f * scale)
            } else {
                minTopY
            }
            val headroomTopY = (top - headroomEst).coerceAtLeast(headroomMin)

            return HostOuterBounds(
                stageLeft = left,
                stageTop = top,
                stageRight = stageRight,
                stageBottom = stageBottom,
                headroomTopY = headroomTopY
            )
        }
    }

    private val frameState = HostFrameState()

    // Preallocated paints
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val stickerRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val detailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val vignettePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = displayBoldTypeface
        textAlign = Paint.Align.CENTER
    }

    // Preallocated geometry containers
    private val stageRect = RectF()
    private val innerStageRect = RectF()
    private val tempRect = RectF()
    private val tempRect2 = RectF()
    private val eqRect = RectF()
    private val headPath = Path()
    private val bodyPath = Path()
    private val shadePath = Path()
    private val rimPath = Path()
    private val detailPath = Path()
    private val accessoryPath = Path()
    private val propPath = Path()
    private val armPath = Path()
    private val speedLinePath = Path()
    private val armPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }

    // Preallocated particle, sprinkle & speed-line arrays (zero draw-time allocations)
    private val partX = FloatArray(12)
    private val partY = FloatArray(12)
    private val donutSprinkleNormX = floatArrayOf(-0.62f, -0.34f, -0.05f, 0.24f, -0.48f, -0.14f, 0.14f)
    private val donutSprinkleNormY = floatArrayOf(-0.46f, -0.66f, -0.74f, -0.62f, -0.26f, -0.42f, -0.32f)
    private val donutSprinkleAngles = floatArrayOf(-32f, 24f, -14f, 38f, 44f, -42f, 18f)
    private val donutSprinkleColors = intArrayOf(
        0xFFFACC15.toInt(),
        0xFF38BDF8.toInt(),
        0xFFFFFFFF.toInt(),
        0xFF4ADE80.toInt(),
        0xFFFB923C.toInt(),
        0xFFF472B6.toInt(),
        0xFFA855F7.toInt()
    )
    private val speedLineAngles = FloatArray(SPEED_LINE_COUNT)
    private val speedLineInnerFrac = FloatArray(SPEED_LINE_COUNT)
    private val speedLineHalfAng = FloatArray(SPEED_LINE_COUNT)

    // Cached episode choreography
    private var cachedChoreoHash: Int = 0
    private var cachedEpisode: EpisodeChoreography? = null

    // Cached shaders using primitive invalidation keys (zero String allocations per frame)
    private var cachedStageGlowW: Int = -1
    private var cachedStageGlowThemeOrd: Int = -1
    private var cachedStageGlowShader: RadialGradient? = null

    private var cachedVignetteW: Int = -1
    private var cachedVignetteH: Int = -1
    private var cachedVignetteHeader: Int = -1
    private var cachedVignetteThemeOrd: Int = -1
    private var cachedVignetteShader: RadialGradient? = null

    private var cachedBackdropW: Int = -1
    private var cachedBackdropH: Int = -1
    private var cachedBackdropThemeOrd: Int = -1
    private var cachedBackdropShader: LinearGradient? = null

    init {
        for (i in 0 until SPEED_LINE_COUNT) {
            val baseAng = (i.toFloat() / SPEED_LINE_COUNT.toFloat()) * (2f * PI.toFloat())
            val jitter = (((i * 37) % 11) - 5) * 0.014f
            speedLineAngles[i] = baseAng + jitter
            speedLineInnerFrac[i] = 0.56f + ((i * 19) % 7) * 0.032f
            speedLineHalfAng[i] = 0.012f + ((i * 13) % 4) * 0.0045f
        }
    }

    fun resolveEpisode(project: RhymeProject, slots: List<RankingSlot>): EpisodeChoreography {
        var h = 17
        h = 31 * h + project.id.hashCode()
        h = 31 * h + project.rankingTitleLine1.hashCode()
        h = 31 * h + project.rankingTitleLine2.hashCode()
        h = 31 * h + project.rankingOrder.ordinal
        h = 31 * h + project.rankingFlashMs
        h = 31 * h + project.rankingCommentaryStyle.ordinal
        h = 31 * h + (project.hostTheme?.ordinal ?: -1)
        h = 31 * h + (project.hostStage?.ordinal ?: -1)
        h = 31 * h + (if (project.freezeSpotlightEnabled) 1 else 0)
        h = 31 * h + slots.size
        for (i in slots.indices) {
            val it = slots[i].item
            h = 31 * h + it.id.hashCode()
            h = 31 * h + it.rank
            h = 31 * h + it.impactFx.ordinal
            h = 31 * h + (it.mascotAction?.ordinal ?: -1)
            h = 31 * h + (it.mascotActionPunchline?.ordinal ?: -1)
            h = 31 * h + (it.mascotAccessory?.ordinal ?: -1)
            h = 31 * h + java.lang.Float.floatToRawIntBits(it.highlightBeatSec)
            h = 31 * h + it.label.hashCode()
            h = 31 * h + it.commentary.hashCode()
        }
        val existing = cachedEpisode
        if (existing != null && cachedChoreoHash == h) {
            return existing
        }
        val planned = RankingHostChoreographer.planEpisode(project, slots)
        cachedChoreoHash = h
        cachedEpisode = planned
        return planned
    }

    fun drawHeavyEditViewportOverlay(
        canvas: Canvas,
        width: Int,
        height: Int,
        headerBottom: Float,
        project: RhymeProject,
        slots: List<RankingSlot>,
        relativeTimeMs: Long,
        cleanMinimalFrame: Boolean = false
    ) {
        if (!project.heavyEditPolish || cleanMinimalFrame) return
        val episode = resolveEpisode(project, slots)
        val activeSlot = RankingTimelineHelper.resolveActiveSlot(slots, relativeTimeMs)
        val isBlackFlash = RankingTimelineHelper.isInBlackFlash(activeSlot, relativeTimeMs)
        if (activeSlot == null || isBlackFlash) return

        val clipChoreo = episode.clips.getOrNull(activeSlot.displayOrderIndex)
        val cam = if (clipChoreo != null) {
            RankingHostChoreographer.computeHeavyEditClipTransform(
                profile = clipChoreo.cameraMotion,
                clipElapsedMs = relativeTimeMs - activeSlot.clipStartMs,
                clipDurationMs = activeSlot.item.clipDurationMs,
                highlightBeatOffsetMs = clipChoreo.highlightBeatOffsetMs,
                viewportWidthPx = width.toFloat()
            )
        } else {
            HeavyEditCameraTransform()
        }

        val scale = width / 1080f
        val cx = width * 0.5f
        val cy = headerBottom + (height - headerBottom) * 0.5f
        val radius = maxOf(width.toFloat(), height - headerBottom) * 0.68f
        val theme = episode.theme
        val headerInt = headerBottom.toInt()
        if (cachedVignetteShader == null ||
            cachedVignetteW != width ||
            cachedVignetteH != height ||
            cachedVignetteHeader != headerInt ||
            cachedVignetteThemeOrd != theme.ordinal
        ) {
            cachedVignetteW = width
            cachedVignetteH = height
            cachedVignetteHeader = headerInt
            cachedVignetteThemeOrd = theme.ordinal
            cachedVignetteShader = RadialGradient(
                cx,
                cy,
                radius.coerceAtLeast(32f),
                intArrayOf(0x00000000, applyAlpha(theme.primaryColor, 0.16f), 0x8A000000.toInt()),
                floatArrayOf(0.45f, 0.78f, 1.0f),
                Shader.TileMode.CLAMP
            )
        }
        vignettePaint.shader = cachedVignetteShader
        vignettePaint.alpha = (205 + (cam.vignettePulse * 50f).toInt()).coerceIn(0, 255)
        canvas.drawRect(0f, headerBottom, width.toFloat(), height.toFloat(), vignettePaint)
        vignettePaint.shader = null
        vignettePaint.alpha = 255

        // 220ms punchline beat impact burst: radial manga speed-lines + brief contrast/vignette flash
        val pulse = cam.vignettePulse
        if (pulse > 0.01f) {
            canvas.save()
            canvas.clipRect(0f, headerBottom, width.toFloat(), height.toFloat())

            // Crisp brief contrast flash across viewport
            fillPaint.shader = null
            fillPaint.color = applyAlpha(0xFFFFFFFF.toInt(), pulse * 0.14f)
            canvas.drawRect(0f, headerBottom, width.toFloat(), height.toFloat(), fillPaint)

            // Radial manga speed-lines around viewport edges (zero per-frame allocations)
            val outerR = maxOf(width.toFloat(), height - headerBottom) * 0.92f
            val baseInnerR = minOf(width.toFloat(), height - headerBottom) * 0.60f
            val rotOffset = activeSlot.displayOrderIndex * 0.27f
            fillPaint.color = applyAlpha(0xFFF8FAFC.toInt(), (0.28f + 0.52f * pulse).coerceIn(0f, 0.85f))
            for (i in 0 until SPEED_LINE_COUNT) {
                val ang = speedLineAngles[i] + rotOffset
                val innerR = baseInnerR * (speedLineInnerFrac[i] + (1f - pulse) * 0.16f)
                val halfA = speedLineHalfAng[i] * (0.65f + 0.65f * pulse)
                val ix = cx + cos(ang) * innerR
                val iy = cy + sin(ang) * innerR
                val ox1 = cx + cos(ang - halfA) * outerR
                val oy1 = cy + sin(ang - halfA) * outerR
                val ox2 = cx + cos(ang + halfA) * outerR
                val oy2 = cy + sin(ang + halfA) * outerR
                speedLinePath.reset()
                speedLinePath.moveTo(ix, iy)
                speedLinePath.lineTo(ox1, oy1)
                speedLinePath.lineTo(ox2, oy2)
                speedLinePath.close()
                canvas.drawPath(speedLinePath, fillPaint)
            }

            if (!cleanMinimalFrame) {
                // Crisp outer edge vignette accent border pulse
                strokePaint.shader = null
                strokePaint.color = applyAlpha(theme.accentColor, pulse * 0.52f)
                strokePaint.strokeWidth = (6f + 7f * pulse) * scale
                canvas.drawRect(0f, headerBottom, width.toFloat(), height.toFloat(), strokePaint)
            }
            canvas.restore()
        }
    }

    fun drawHost(
        canvas: Canvas,
        width: Int,
        height: Int,
        relativeTimeMs: Long,
        project: RhymeProject,
        slots: List<RankingSlot>
    ) {
        val activeSlot = RankingTimelineHelper.resolveActiveSlot(slots, relativeTimeMs)
        val isBlackFlash = activeSlot != null && RankingTimelineHelper.isInBlackFlash(activeSlot, relativeTimeMs)
        val inTeaser = relativeTimeMs < (slots.firstOrNull()?.flashStartMs ?: 0L)
        if (!inTeaser && !isBlackFlash && activeSlot != null) {
            if (RankingTimelinePlan.isInWhiteCardIntroPhase(activeSlot, relativeTimeMs, project.autoTeaserEnabled)) return
            if (RankingTimelinePlan.isInPostClipMemePhase(activeSlot, relativeTimeMs)) return
        }
        val clipElapsedMs = if (activeSlot != null && relativeTimeMs >= activeSlot.clipStartMs) {
            RankingTimelinePlan.mapOutputMsToSourceClipElapsedMs(activeSlot, relativeTimeMs)
        } else {
            -1L
        }
        // Auto-hide 2.5D Host Mascot during full cutaway memes or climax B&W drop
        if (!inTeaser && !isBlackFlash && activeSlot != null && clipElapsedMs >= 0L) {
            if (RankingV36FxDrawer.isCutawayFullActive(activeSlot, clipElapsedMs)) return
            if (RankingTimelinePlan.isInClimaxBwDrop(activeSlot, relativeTimeMs, project.sfxVolume)) return
        }
        val cutawayProgress = if (!inTeaser && !isBlackFlash && activeSlot != null && clipElapsedMs >= 0L) {
            RankingV36FxDrawer.computeHostCutawayPopProgress(activeSlot, clipElapsedMs)
        } else {
            -1f
        }
        val cutawayActive = cutawayProgress >= 0f
        if (!project.hostMascotEnabled && !cutawayActive) return

        val episode = resolveEpisode(project, slots)
        RankingHostChoreographer.evaluateFrameInto(
            project = project,
            slots = slots,
            episode = episode,
            relativeTimeMs = relativeTimeMs,
            out = frameState,
            forceVisible = cutawayActive
        )
        if (!frameState.visible) return

        val scale = width / 1080f
        val outer = if (cutawayActive) {
            val spring = if (cutawayProgress < 0.25f) {
                0.78f + 0.34f * (cutawayProgress / 0.25f)
            } else if (cutawayProgress > 0.80f) {
                1.12f - 0.14f * ((cutawayProgress - 0.80f) / 0.20f)
            } else {
                1.12f - 0.06f * ((cutawayProgress - 0.25f) / 0.55f)
            }
            val stageW = width * 0.33f * spring
            val stageH = stageW * 1.08f
            val minLeft = width * 0.38f
            val cx = (width * 0.61f).coerceIn(minLeft + stageW * 0.5f, width * 0.90f - stageW * 0.5f)
            val cy = (height * 0.59f).coerceIn(390f * scale + stageH * 0.55f, height * 0.80f - stageH * 0.5f)
            HostOuterBounds(
                stageLeft = cx - stageW * 0.5f,
                stageTop = cy - stageH * 0.5f,
                stageRight = cx + stageW * 0.5f,
                stageBottom = cy + stageH * 0.5f,
                headroomTopY = (cy - stageH * 0.5f - 36f * scale).coerceAtLeast(368f * scale)
            )
        } else if (project.hostRoamingEnabled) {
            val sideGeo = RankingLayoutHelper.computeSideListGeometry(
                totalSlots = project.rankingTotalSlots.coerceAtLeast(slots.size),
                width = width,
                height = height,
                hostMascotEnabled = true,
                cleanMinimalFrame = project.cleanMinimalFrame
            )
            computeRoamOuterBounds(
                width = width,
                height = height,
                centerXNorm = frameState.roamCenterXNorm,
                centerYNorm = frameState.roamCenterYNorm,
                roamScale = frameState.roamScale,
                isTakeover = frameState.takeoverActive,
                sideListBottomY = sideGeo.maxSideListInkBottomY
            )
        } else {
            computeHostOuterBounds(width, height)
        }
        val stageW = outer.stageRight - outer.stageLeft
        val stageH = outer.stageBottom - outer.stageTop
        stageRect.set(outer.stageLeft, outer.stageTop, outer.stageRight, outer.stageBottom)

        val cx = stageRect.centerX()
        val cy = stageRect.centerY()

        // Entry stunt transform
        val invEntry = 1f - frameState.entryProgress
        var entryTx = 0f
        var entryTy = 0f
        var entryScale = 1f
        var entryRot = 0f
        when (frameState.entryStunt) {
            HostEntryStunt.PEEK_UP -> entryTy = invEntry * stageH * 0.55f
            HostEntryStunt.SLIDE_LEFT -> entryTx = -invEntry * stageW * 0.75f
            HostEntryStunt.POP_SPRING -> {
                val spring = if (frameState.entryProgress < 0.75f) {
                    (frameState.entryProgress / 0.75f) * 1.07f
                } else {
                    1.07f - ((frameState.entryProgress - 0.75f) / 0.25f) * 0.07f
                }
                entryScale = spring.coerceIn(0.25f, 1.08f)
            }
            HostEntryStunt.SWOOP_TILT -> {
                entryTy = invEntry * stageH * 0.35f
                entryRot = -invEntry * 14f
            }
        }

        // Posture tilt & zoom (kept compact so headroom clamp never clips tall headgear)
        var postureScale = 1f
        var postureRot = 0f
        when (frameState.posture) {
            HostPosture.NORMAL -> Unit
            HostPosture.LEAN_IN -> postureScale = 1.045f
            HostPosture.DUTCH_TILT -> postureRot = if (frameState.slotIndex % 2 == 0) -3.2f else 3.2f
        }

        // Subtle 2.5D parallax shifts
        val pX = sin(frameState.timeSec.toDouble() * 1.3 + frameState.slotIndex).toFloat() * 3.5f * scale
        val pY = frameState.breathOffsetNorm * 3.0f * scale

        canvas.save()
        canvas.translate(cx + entryTx, cy + entryTy)
        canvas.rotate(entryRot + postureRot + frameState.roamTiltDeg)
        canvas.scale(entryScale * postureScale, entryScale * postureScale)
        canvas.translate(-cx, -cy)

        // 1. Draw 2.5D Stage Diorama (background layer)
        drawStageBackdrop(canvas, stageRect, scale, frameState, pX * 0.4f, pY * 0.3f)

        // Strict top headroom clamp safely below side_list slot 7 and above bottom 20% deadzone
        canvas.save()
        val clipTop = outer.headroomTopY
        tempRect.set(
            stageRect.left - 18f * scale,
            clipTop,
            stageRect.right + 44f * scale,
            stageRect.bottom + 14f * scale
        )
        canvas.clipRect(tempRect)

        val charCenterX = stageRect.centerX() + pX * 0.55f
        val charAnchorY = stageRect.bottom - 12f * scale
        val headR = stageW * 0.215f
        val torsoW = stageW * 0.56f
        val torsoH = stageH * 0.39f
        val bounce = frameState.bounceScale

        // Speaking bounce anchored around bust base
        canvas.save()
        canvas.translate(charCenterX, charAnchorY)
        canvas.scale(bounce, bounce)
        canvas.translate(-charCenterX, -charAnchorY)

        val torsoTopY = charAnchorY - torsoH + pY * 0.45f
        val headCy = torsoTopY - headR * 0.74f + pY * 0.75f

        // 2. Archetype Torso + Cel Shading + Chest Emblem (curved hem prevents chopped trapezoid look)
        drawArchetypeTorso(
            canvas = canvas,
            cx = charCenterX,
            topY = torsoTopY,
            bottomY = charAnchorY - 2f * scale,
            torsoW = torsoW,
            scale = scale,
            state = frameState
        )

        // 3. Archetype Sculpted Cubic Bezier Head + Clear Lip-Sync Jaw/Mouth/LEDs
        drawArchetypeHead(
            canvas = canvas,
            cx = charCenterX + pX * 0.35f,
            cy = headCy,
            r = headR,
            scale = scale,
            state = frameState
        )

        // 4. Procedural Accessory Overlay matched cleanly inside headroom bounds
        drawAccessoryOverlay(
            canvas = canvas,
            cx = charCenterX + pX * 0.35f,
            cy = headCy,
            r = headR,
            scale = scale,
            state = frameState
        )

        // 5. Unobstructed 2.5D Action Hands & Enlarged Vector Props
        drawActionHandsAndProps(
            canvas = canvas,
            cx = charCenterX + pX * 0.8f,
            torsoTopY = torsoTopY,
            headCy = headCy,
            headR = headR,
            torsoW = torsoW,
            scale = scale,
            state = frameState
        )

        canvas.restore() // speaking bounce
        canvas.restore() // headroom clip

        // 6. Stage foreground rim
        drawStageForegroundRim(canvas, stageRect, scale, frameState)

        canvas.restore() // entry/posture
    }

    private fun drawStageBackdrop(
        canvas: Canvas,
        bounds: RectF,
        scale: Float,
        state: HostFrameState,
        pX: Float,
        pY: Float
    ) {
        val theme = state.theme
        val bw = bounds.width().toInt()
        val bh = bounds.height().toInt()
        if (cachedBackdropShader == null ||
            cachedBackdropW != bw ||
            cachedBackdropH != bh ||
            cachedBackdropThemeOrd != theme.ordinal
        ) {
            cachedBackdropW = bw
            cachedBackdropH = bh
            cachedBackdropThemeOrd = theme.ordinal
            cachedBackdropShader = LinearGradient(
                bounds.left, bounds.top, bounds.left, bounds.bottom,
                applyAlpha(theme.primaryColor, 0.65f),
                0xA5080C14.toInt(),
                Shader.TileMode.CLAMP
            )
        }
        if (cachedStageGlowShader == null ||
            cachedStageGlowW != bw ||
            cachedStageGlowThemeOrd != theme.ordinal
        ) {
            cachedStageGlowW = bw
            cachedStageGlowThemeOrd = theme.ordinal
            cachedStageGlowShader = RadialGradient(
                bounds.centerX(), bounds.centerY(), bounds.width() * 0.62f,
                intArrayOf(applyAlpha(theme.accentColor, 0.30f), 0x00000000),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
        }

        when (state.stage) {
            HostStage.PORTAL_VORTEX -> {
                val r = bounds.width() * 0.45f
                val cx = bounds.centerX() + pX
                val cy = bounds.centerY() + 6f * scale + pY
                glowPaint.shader = cachedStageGlowShader
                canvas.drawCircle(cx, cy, r * 1.15f, glowPaint)
                glowPaint.shader = null

                fillPaint.color = 0xA5090D16.toInt()
                canvas.drawCircle(cx, cy, r * 0.86f, fillPaint)

                canvas.save()
                canvas.rotate(state.timeSec * 38f, cx, cy)
                strokePaint.color = theme.accentColor
                strokePaint.strokeWidth = 3.2f * scale
                canvas.drawCircle(cx, cy, r * 0.86f, strokePaint)
                for (i in 0 until 6) {
                    val ang = (i * 60f) * (PI.toFloat() / 180f)
                    val x1 = cx + cos(ang) * r * 0.70f
                    val y1 = cy + sin(ang) * r * 0.70f
                    val x2 = cx + cos(ang) * r * 0.92f
                    val y2 = cy + sin(ang) * r * 0.92f
                    canvas.drawLine(x1, y1, x2, y2, strokePaint)
                }
                canvas.restore()

                canvas.save()
                canvas.rotate(-state.timeSec * 52f, cx, cy)
                strokePaint.color = theme.trimColor
                strokePaint.strokeWidth = 2f * scale
                tempRect.set(cx - r * 0.66f, cy - r * 0.66f, cx + r * 0.66f, cy + r * 0.66f)
                canvas.drawArc(tempRect, 0f, 110f, false, strokePaint)
                canvas.drawArc(tempRect, 180f, 110f, false, strokePaint)
                canvas.restore()
            }
            HostStage.STUDIO_DESK -> {
                innerStageRect.set(
                    bounds.left + 8f * scale,
                    bounds.top + 10f * scale,
                    bounds.right - 8f * scale,
                    bounds.bottom
                )
                fillPaint.shader = cachedBackdropShader
                canvas.drawRoundRect(innerStageRect, 18f * scale, 18f * scale, fillPaint)
                fillPaint.shader = null
                strokePaint.color = applyAlpha(theme.accentColor, 0.45f)
                strokePaint.strokeWidth = 1.6f * scale
                canvas.drawRoundRect(innerStageRect, 18f * scale, 18f * scale, strokePaint)

                val eqCount = 6
                val barW = (innerStageRect.width() - 28f * scale) / (eqCount * 1.6f)
                val baseLineY = innerStageRect.bottom - 44f * scale
                for (i in 0 until eqCount) {
                    val bx = innerStageRect.left + 14f * scale + i * barW * 1.6f
                    val wave = 0.25f + 0.75f * abs(sin(state.timeSec * 6.5 + i * 0.9)).toFloat()
                    val hFrac = (0.18f + state.mouthOpenness * 0.85f * wave).coerceIn(0.12f, 1f)
                    val bhBar = 48f * scale * hFrac
                    eqRect.set(bx, baseLineY - bhBar, bx + barW, baseLineY)
                    detailPaint.color = applyAlpha(theme.accentColor, 0.48f)
                    canvas.drawRoundRect(eqRect, 3f * scale, 3f * scale, detailPaint)
                }
            }
            HostStage.CRT_MONITOR -> {
                innerStageRect.set(
                    bounds.left + 10f * scale,
                    bounds.top + 10f * scale,
                    bounds.right - 10f * scale,
                    bounds.bottom - 4f * scale
                )
                fillPaint.shader = cachedBackdropShader
                canvas.drawRoundRect(innerStageRect, 16f * scale, 16f * scale, fillPaint)
                fillPaint.shader = null

                // Crisp diagonal CRT glass reflection sheen (zero stray horizontal lines)
                strokePaint.color = applyAlpha(0xFFFFFFFF.toInt(), 0.14f)
                strokePaint.strokeWidth = 3f * scale
                canvas.drawLine(
                    innerStageRect.left + 16f * scale,
                    innerStageRect.top + 32f * scale,
                    innerStageRect.left + 38f * scale,
                    innerStageRect.top + 14f * scale,
                    strokePaint
                )
            }
            HostStage.COMIC_PANEL -> {
                innerStageRect.set(
                    bounds.left + 8f * scale,
                    bounds.top + 10f * scale,
                    bounds.right - 8f * scale,
                    bounds.bottom - 2f * scale
                )
                canvas.save()
                canvas.rotate(-2.8f, innerStageRect.centerX(), innerStageRect.centerY())
                fillPaint.color = 0x77000000
                tempRect.set(
                    innerStageRect.left + 6f * scale,
                    innerStageRect.top + 6f * scale,
                    innerStageRect.right + 6f * scale,
                    innerStageRect.bottom + 6f * scale
                )
                canvas.drawRoundRect(tempRect, 10f * scale, 10f * scale, fillPaint)

                fillPaint.shader = cachedBackdropShader
                canvas.drawRoundRect(innerStageRect, 10f * scale, 10f * scale, fillPaint)
                fillPaint.shader = null

                detailPaint.color = applyAlpha(theme.accentColor, 0.34f)
                for (rIdx in 0 until 3) {
                    for (cIdx in 0 until 3) {
                        val dotR = (3.8f - rIdx * 0.7f) * scale
                        canvas.drawCircle(
                            innerStageRect.left + (12f + cIdx * 11f) * scale,
                            innerStageRect.top + (12f + rIdx * 11f) * scale,
                            dotR,
                            detailPaint
                        )
                    }
                }
                canvas.restore()
            }
            HostStage.SHADOW_FLOATING -> {
                // Crisp floating cutout aesthetic: soft subtle aura + floating shadow oval, ZERO opaque rectangle
                glowPaint.shader = cachedStageGlowShader
                canvas.drawCircle(bounds.centerX(), bounds.centerY() - 6f * scale, bounds.width() * 0.44f, glowPaint)
                glowPaint.shader = null

                fillPaint.color = 0x9905070B.toInt()
                tempRect.set(
                    bounds.left + bounds.width() * 0.16f,
                    bounds.bottom - 20f * scale,
                    bounds.right - bounds.width() * 0.16f,
                    bounds.bottom - 1f * scale
                )
                canvas.drawOval(tempRect, fillPaint)
                strokePaint.color = applyAlpha(theme.accentColor, 0.78f)
                strokePaint.strokeWidth = 2.4f * scale
                canvas.drawArc(tempRect, 12f, 156f, false, strokePaint)
            }
        }
    }

    private fun drawStageForegroundRim(
        canvas: Canvas,
        bounds: RectF,
        scale: Float,
        state: HostFrameState
    ) {
        val theme = state.theme
        when (state.stage) {
            HostStage.STUDIO_DESK -> {
                innerStageRect.set(
                    bounds.left + 6f * scale,
                    bounds.bottom - 26f * scale,
                    bounds.right - 6f * scale,
                    bounds.bottom
                )
                fillPaint.color = 0xC4161D2A.toInt()
                canvas.drawRoundRect(innerStageRect, 10f * scale, 10f * scale, fillPaint)
                strokePaint.color = theme.accentColor
                strokePaint.strokeWidth = 2.4f * scale
                canvas.drawLine(innerStageRect.left + 8f * scale, innerStageRect.top, innerStageRect.right - 8f * scale, innerStageRect.top, strokePaint)

                val micX = innerStageRect.right - 26f * scale
                val micY = bounds.bottom - 44f * scale
                strokePaint.color = 0xFF94A3B8.toInt()
                strokePaint.strokeWidth = 2.8f * scale
                canvas.drawLine(innerStageRect.right - 14f * scale, innerStageRect.top, micX, micY + 10f * scale, strokePaint)
                fillPaint.color = 0xFF334155.toInt()
                canvas.drawRoundRect(micX - 6f * scale, micY - 10f * scale, micX + 6f * scale, micY + 7f * scale, 5f * scale, 5f * scale, fillPaint)
                strokePaint.color = theme.accentColor
                strokePaint.strokeWidth = 1.6f * scale
                canvas.drawRoundRect(micX - 6f * scale, micY - 10f * scale, micX + 6f * scale, micY + 7f * scale, 5f * scale, 5f * scale, strokePaint)
            }
            HostStage.CRT_MONITOR -> {
                innerStageRect.set(
                    bounds.left + 10f * scale,
                    bounds.top + 10f * scale,
                    bounds.right - 10f * scale,
                    bounds.bottom - 4f * scale
                )
                strokePaint.color = 0xCC334155.toInt()
                strokePaint.strokeWidth = 5f * scale
                canvas.drawRoundRect(innerStageRect, 16f * scale, 16f * scale, strokePaint)
                strokePaint.color = theme.accentColor
                strokePaint.strokeWidth = 2f * scale
                canvas.drawRoundRect(innerStageRect, 16f * scale, 16f * scale, strokePaint)

                val recOn = sin(state.timeSec * 4.5) > -0.2
                fillPaint.color = if (recOn) 0xFFEF4444.toInt() else 0x55EF4444
                canvas.drawCircle(innerStageRect.right - 16f * scale, innerStageRect.top + 16f * scale, 4.5f * scale, fillPaint)
            }
            HostStage.COMIC_PANEL -> {
                innerStageRect.set(
                    bounds.left + 8f * scale,
                    bounds.top + 10f * scale,
                    bounds.right - 8f * scale,
                    bounds.bottom - 2f * scale
                )
                canvas.save()
                canvas.rotate(-2.8f, innerStageRect.centerX(), innerStageRect.centerY())
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 5f * scale
                canvas.drawRoundRect(innerStageRect, 10f * scale, 10f * scale, strokePaint)
                strokePaint.color = theme.accentColor
                strokePaint.strokeWidth = 2f * scale
                canvas.drawRoundRect(innerStageRect, 10f * scale, 10f * scale, strokePaint)
                canvas.restore()
            }
            HostStage.PORTAL_VORTEX, HostStage.SHADOW_FLOATING -> Unit
        }
    }

    private fun maybeDrawStickerContour(canvas: Canvas, path: Path, scale: Float, state: HostFrameState) {
        if (state.stage == HostStage.SHADOW_FLOATING) {
            stickerRimPaint.color = 0xEEFFFFFF.toInt()
            stickerRimPaint.strokeWidth = 11.5f * scale
            canvas.drawPath(path, stickerRimPaint)
            stickerRimPaint.color = applyAlpha(state.theme.accentColor, 0.72f)
            stickerRimPaint.strokeWidth = 7.5f * scale
            canvas.drawPath(path, stickerRimPaint)
        }
    }

    private fun drawArchetypeTorso(
        canvas: Canvas,
        cx: Float,
        topY: Float,
        bottomY: Float,
        torsoW: Float,
        scale: Float,
        state: HostFrameState
    ) {
        val theme = state.theme
        val halfW = torsoW * 0.5f
        val inkW = 5.4f * scale
        val h = bottomY - topY

        when (state.archetype) {
            HostArchetype.REAPER_ILLUMINATI -> {
                // Sculpted draped cloak silhouette with rounded curved hem (no hard trapezoid bottom)
                bodyPath.reset()
                bodyPath.moveTo(cx - halfW * 1.00f, bottomY - 4f * scale)
                bodyPath.cubicTo(
                    cx - halfW * 0.98f, topY + h * 0.35f,
                    cx - halfW * 0.78f, topY + 2f * scale,
                    cx - halfW * 0.38f, topY
                )
                bodyPath.lineTo(cx + halfW * 0.38f, topY)
                bodyPath.cubicTo(
                    cx + halfW * 0.78f, topY + 2f * scale,
                    cx + halfW * 0.98f, topY + h * 0.35f,
                    cx + halfW * 1.00f, bottomY - 4f * scale
                )
                bodyPath.quadTo(cx, bottomY + 7f * scale, cx - halfW * 1.00f, bottomY - 4f * scale)
                bodyPath.close()

                maybeDrawStickerContour(canvas, bodyPath, scale, state)
                fillPaint.color = 0xFF141926.toInt()
                canvas.drawPath(bodyPath, fillPaint)

                // Cel-shaded left shadow cloak fold
                shadePath.reset()
                shadePath.moveTo(cx - halfW * 1.04f, bottomY)
                shadePath.cubicTo(
                    cx - halfW * 0.98f, topY + h * 0.35f,
                    cx - halfW * 0.74f, topY + 4f * scale,
                    cx - halfW * 0.34f, topY
                )
                shadePath.lineTo(cx - halfW * 0.14f, topY + h * 0.32f)
                shadePath.cubicTo(
                    cx - halfW * 0.42f, topY + h * 0.62f,
                    cx - halfW * 0.56f, topY + h * 0.85f,
                    cx - halfW * 0.48f, bottomY
                )
                shadePath.close()
                shadowPaint.color = 0xFF090C12.toInt()
                canvas.drawPath(shadePath, shadowPaint)

                // Crisp rim highlight on right shoulder
                rimPath.reset()
                rimPath.moveTo(cx + halfW * 0.42f, topY + 4f * scale)
                rimPath.cubicTo(
                    cx + halfW * 0.75f, topY + 8f * scale,
                    cx + halfW * 0.92f, topY + h * 0.32f,
                    cx + halfW * 0.95f, bottomY - 12f * scale
                )
                strokePaint.color = applyAlpha(theme.trimColor, 0.55f)
                strokePaint.strokeWidth = 3f * scale
                canvas.drawPath(rimPath, strokePaint)

                // Outer comic ink outline
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = inkW
                canvas.drawPath(bodyPath, strokePaint)

                // Refined beveled Illuminati pyramid chest emblem
                val pyrTop = topY + h * 0.24f
                val pyrBot = topY + h * 0.78f
                val pyrHalf = torsoW * 0.21f
                detailPath.reset()
                detailPath.moveTo(cx, pyrTop)
                detailPath.lineTo(cx - pyrHalf, pyrBot)
                detailPath.lineTo(cx + pyrHalf, pyrBot)
                detailPath.close()
                fillPaint.color = theme.accentColor
                canvas.drawPath(detailPath, fillPaint)

                // Left pyramid shadow facet
                shadePath.reset()
                shadePath.moveTo(cx, pyrTop)
                shadePath.lineTo(cx - pyrHalf, pyrBot)
                shadePath.lineTo(cx, pyrBot)
                shadePath.close()
                shadowPaint.color = applyAlpha(0xFF000000.toInt(), 0.20f)
                canvas.drawPath(shadePath, shadowPaint)

                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 2.6f * scale
                canvas.drawPath(detailPath, strokePaint)

                val eyeY = (pyrTop + pyrBot) * 0.58f
                fillPaint.color = 0xFFFFFFFF.toInt()
                canvas.drawOval(cx - pyrHalf * 0.44f, eyeY - 4.8f * scale, cx + pyrHalf * 0.44f, eyeY + 4.8f * scale, fillPaint)
                fillPaint.color = 0xFF0B0E14.toInt()
                canvas.drawCircle(cx, eyeY, 2.9f * scale, fillPaint)
            }
            HostArchetype.CYBER_MECH -> {
                // Sculpted cyber armor chest with beveled pauldrons
                bodyPath.reset()
                bodyPath.moveTo(cx - halfW * 0.92f, bottomY - 4f * scale)
                bodyPath.cubicTo(
                    cx - halfW * 1.08f, topY + h * 0.45f,
                    cx - halfW * 1.06f, topY + 14f * scale,
                    cx - halfW * 0.44f, topY - 4f * scale
                )
                bodyPath.lineTo(cx + halfW * 0.44f, topY - 4f * scale)
                bodyPath.cubicTo(
                    cx + halfW * 1.06f, topY + 14f * scale,
                    cx + halfW * 1.08f, topY + h * 0.45f,
                    cx + halfW * 0.92f, bottomY - 4f * scale
                )
                bodyPath.quadTo(cx, bottomY + 7f * scale, cx - halfW * 0.92f, bottomY - 4f * scale)
                bodyPath.close()

                maybeDrawStickerContour(canvas, bodyPath, scale, state)
                fillPaint.color = 0xFF283548.toInt()
                canvas.drawPath(bodyPath, fillPaint)

                // Cel-shadow left armor plate
                shadePath.reset()
                shadePath.moveTo(cx - halfW * 0.95f, bottomY)
                shadePath.lineTo(cx - halfW * 1.06f, topY + 14f * scale)
                shadePath.lineTo(cx - halfW * 0.44f, topY - 2f * scale)
                shadePath.lineTo(cx - halfW * 0.10f, bottomY)
                shadePath.close()
                shadowPaint.color = 0xFF161F2E.toInt()
                canvas.drawPath(shadePath, shadowPaint)

                // Specular rim highlight on right pauldron
                strokePaint.color = applyAlpha(theme.accentColor, 0.85f)
                strokePaint.strokeWidth = 3f * scale
                canvas.drawLine(cx + halfW * 0.46f, topY, cx + halfW * 1.02f, topY + 18f * scale, strokePaint)

                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = inkW
                canvas.drawPath(bodyPath, strokePaint)

                // Hexagonal chest reactor core
                val coreY = topY + h * 0.44f
                val coreR = torsoW * 0.14f
                glowPaint.color = theme.glowColor
                canvas.drawCircle(cx, coreY, coreR * 1.55f, glowPaint)
                detailPath.reset()
                for (i in 0 until 6) {
                    val a = (i * 60f - 30f) * (PI.toFloat() / 180f)
                    val px = cx + cos(a) * coreR
                    val py = coreY + sin(a) * coreR
                    if (i == 0) detailPath.moveTo(px, py) else detailPath.lineTo(px, py)
                }
                detailPath.close()
                fillPaint.color = theme.accentColor
                canvas.drawPath(detailPath, fillPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 2.4f * scale
                canvas.drawPath(detailPath, strokePaint)
                fillPaint.color = 0xFFFFFFFF.toInt()
                canvas.drawCircle(cx, coreY, coreR * 0.42f, fillPaint)
            }
            HostArchetype.NOIR_DETECTIVE -> {
                // Sculpted trench coat + popped upturned collar lapels
                bodyPath.reset()
                bodyPath.moveTo(cx - halfW * 0.94f, bottomY - 4f * scale)
                bodyPath.cubicTo(
                    cx - halfW * 0.96f, topY + h * 0.45f,
                    cx - halfW * 0.88f, topY + 10f * scale,
                    cx - halfW * 0.56f, topY - 12f * scale
                )
                bodyPath.lineTo(cx, topY + 16f * scale)
                bodyPath.lineTo(cx + halfW * 0.56f, topY - 12f * scale)
                bodyPath.cubicTo(
                    cx + halfW * 0.88f, topY + 10f * scale,
                    cx + halfW * 0.96f, topY + h * 0.45f,
                    cx + halfW * 0.94f, bottomY - 4f * scale
                )
                bodyPath.quadTo(cx, bottomY + 7f * scale, cx - halfW * 0.94f, bottomY - 4f * scale)
                bodyPath.close()

                maybeDrawStickerContour(canvas, bodyPath, scale, state)
                fillPaint.color = 0xFF3A322C.toInt()
                canvas.drawPath(bodyPath, fillPaint)

                // Cel-shaded shadow on left coat panel
                shadePath.reset()
                shadePath.moveTo(cx - halfW, bottomY)
                shadePath.lineTo(cx - halfW * 0.88f, topY + 10f * scale)
                shadePath.lineTo(cx - halfW * 0.54f, topY - 10f * scale)
                shadePath.lineTo(cx - halfW * 0.06f, topY + 20f * scale)
                shadePath.lineTo(cx - halfW * 0.14f, bottomY)
                shadePath.close()
                shadowPaint.color = 0xFF221D19.toInt()
                canvas.drawPath(shadePath, shadowPaint)

                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = inkW
                canvas.drawPath(bodyPath, strokePaint)

                // Inner crisp shirt + tie
                detailPath.reset()
                detailPath.moveTo(cx - halfW * 0.26f, topY + 2f * scale)
                detailPath.lineTo(cx + halfW * 0.26f, topY + 2f * scale)
                detailPath.lineTo(cx, topY + 38f * scale)
                detailPath.close()
                fillPaint.color = 0xFFE2E8F0.toInt()
                canvas.drawPath(detailPath, fillPaint)
                strokePaint.strokeWidth = 2.4f * scale
                canvas.drawPath(detailPath, strokePaint)

                // Tie
                detailPath.reset()
                detailPath.moveTo(cx - 4f * scale, topY + 6f * scale)
                detailPath.lineTo(cx + 4f * scale, topY + 6f * scale)
                detailPath.lineTo(cx + 6f * scale, topY + 32f * scale)
                detailPath.lineTo(cx, topY + 42f * scale)
                detailPath.lineTo(cx - 6f * scale, topY + 32f * scale)
                detailPath.close()
                fillPaint.color = theme.accentColor
                canvas.drawPath(detailPath, fillPaint)

                // Brass lapel badge
                fillPaint.color = 0xFFFACC15.toInt()
                canvas.drawCircle(cx + halfW * 0.44f, topY + 30f * scale, 6.8f * scale, fillPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 2f * scale
                canvas.drawCircle(cx + halfW * 0.44f, topY + 30f * scale, 6.8f * scale, strokePaint)
            }
            HostArchetype.PHARAOH_ANUBIS -> {
                bodyPath.reset()
                bodyPath.moveTo(cx - halfW * 0.92f, bottomY - 4f * scale)
                bodyPath.cubicTo(
                    cx - halfW * 0.90f, topY + h * 0.40f,
                    cx - halfW * 0.78f, topY + 8f * scale,
                    cx - halfW * 0.36f, topY
                )
                bodyPath.lineTo(cx + halfW * 0.36f, topY)
                bodyPath.cubicTo(
                    cx + halfW * 0.78f, topY + 8f * scale,
                    cx + halfW * 0.90f, topY + h * 0.40f,
                    cx + halfW * 0.92f, bottomY - 4f * scale
                )
                bodyPath.quadTo(cx, bottomY + 7f * scale, cx - halfW * 0.92f, bottomY - 4f * scale)
                bodyPath.close()

                maybeDrawStickerContour(canvas, bodyPath, scale, state)
                fillPaint.color = 0xFF171C2B.toInt()
                canvas.drawPath(bodyPath, fillPaint)

                // Cel-shaded shadow side
                shadePath.reset()
                shadePath.moveTo(cx - halfW * 0.95f, bottomY)
                shadePath.lineTo(cx - halfW * 0.80f, topY + 10f * scale)
                shadePath.lineTo(cx - halfW * 0.36f, topY)
                shadePath.lineTo(cx - halfW * 0.12f, bottomY)
                shadePath.close()
                shadowPaint.color = 0xFF0B0E17.toInt()
                canvas.drawPath(shadePath, shadowPaint)

                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = inkW
                canvas.drawPath(bodyPath, strokePaint)

                // Layered Usekh beaded pharaoh collar
                tempRect.set(cx - halfW * 0.70f, topY - 4f * scale, cx + halfW * 0.70f, topY + 46f * scale)
                fillPaint.color = 0xFFF59E0B.toInt()
                canvas.drawArc(tempRect, 0f, 180f, true, fillPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 2.6f * scale
                canvas.drawArc(tempRect, 0f, 180f, true, strokePaint)
                tempRect.inset(8f * scale, 6f * scale)
                fillPaint.color = theme.accentColor
                canvas.drawArc(tempRect, 0f, 180f, true, fillPaint)
                tempRect.inset(8f * scale, 6f * scale)
                fillPaint.color = 0xFF1D4ED8.toInt()
                canvas.drawArc(tempRect, 0f, 180f, true, fillPaint)
            }
            HostArchetype.STREET_ALIEN -> {
                // Sculpted streetwear hoodie with soft shoulder folds
                bodyPath.reset()
                bodyPath.moveTo(cx - halfW * 0.98f, bottomY - 4f * scale)
                bodyPath.cubicTo(
                    cx - halfW * 1.00f, topY + h * 0.38f,
                    cx - halfW * 0.86f, topY + 4f * scale,
                    cx - halfW * 0.46f, topY
                )
                bodyPath.lineTo(cx + halfW * 0.46f, topY)
                bodyPath.cubicTo(
                    cx + halfW * 0.86f, topY + 4f * scale,
                    cx + halfW * 1.00f, topY + h * 0.38f,
                    cx + halfW * 0.98f, bottomY - 4f * scale
                )
                bodyPath.quadTo(cx, bottomY + 7f * scale, cx - halfW * 0.98f, bottomY - 4f * scale)
                bodyPath.close()

                maybeDrawStickerContour(canvas, bodyPath, scale, state)
                fillPaint.color = theme.primaryColor
                canvas.drawPath(bodyPath, fillPaint)

                // Cel-shaded left hoodie shadow
                shadePath.reset()
                shadePath.moveTo(cx - halfW * 1.03f, bottomY)
                shadePath.cubicTo(
                    cx - halfW * 1.02f, topY + h * 0.38f,
                    cx - halfW * 0.86f, topY + 4f * scale,
                    cx - halfW * 0.46f, topY
                )
                shadePath.lineTo(cx - halfW * 0.16f, bottomY)
                shadePath.close()
                shadowPaint.color = applyAlpha(0xFF000000.toInt(), 0.32f)
                canvas.drawPath(shadePath, shadowPaint)

                // Rim highlight on right sleeve
                strokePaint.color = applyAlpha(theme.accentColor, 0.72f)
                strokePaint.strokeWidth = 3f * scale
                canvas.drawLine(cx + halfW * 0.48f, topY + 4f * scale, cx + halfW * 0.90f, topY + h * 0.45f, strokePaint)

                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = inkW
                canvas.drawPath(bodyPath, strokePaint)

                // Sculpted hoodie collar ring + drawstrings
                strokePaint.color = 0xFFF8FAFC.toInt()
                strokePaint.strokeWidth = 3f * scale
                canvas.drawLine(cx - 10f * scale, topY + 6f * scale, cx - 12f * scale, topY + 34f * scale, strokePaint)
                canvas.drawLine(cx + 10f * scale, topY + 6f * scale, cx + 12f * scale, topY + 34f * scale, strokePaint)
                fillPaint.color = theme.accentColor
                canvas.drawCircle(cx + halfW * 0.38f, topY + 28f * scale, 6.8f * scale, fillPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 2f * scale
                canvas.drawCircle(cx + halfW * 0.38f, topY + 28f * scale, 6.8f * scale, strokePaint)
            }
            HostArchetype.DONUT_MAN -> {
                // Stylized streetwear hoodie / varsity collar shoulders with 2.5D curved folds
                bodyPath.reset()
                bodyPath.moveTo(cx - halfW * 0.98f, bottomY - 4f * scale)
                bodyPath.cubicTo(
                    cx - halfW * 1.00f, topY + h * 0.34f,
                    cx - halfW * 0.84f, topY + 2f * scale,
                    cx - halfW * 0.44f, topY
                )
                bodyPath.lineTo(cx + halfW * 0.44f, topY)
                bodyPath.cubicTo(
                    cx + halfW * 0.84f, topY + 2f * scale,
                    cx + halfW * 1.00f, topY + h * 0.34f,
                    cx + halfW * 0.98f, bottomY - 4f * scale
                )
                bodyPath.quadTo(cx, bottomY + 7f * scale, cx - halfW * 0.98f, bottomY - 4f * scale)
                bodyPath.close()

                maybeDrawStickerContour(canvas, bodyPath, scale, state)
                fillPaint.color = theme.primaryColor
                canvas.drawPath(bodyPath, fillPaint)

                // Cel-shaded left torso & sleeve shadow
                shadePath.reset()
                shadePath.moveTo(cx - halfW * 1.04f, bottomY)
                shadePath.cubicTo(
                    cx - halfW * 1.02f, topY + h * 0.34f,
                    cx - halfW * 0.82f, topY + 2f * scale,
                    cx - halfW * 0.44f, topY
                )
                shadePath.lineTo(cx - halfW * 0.14f, bottomY)
                shadePath.close()
                shadowPaint.color = applyAlpha(0xFF000000.toInt(), 0.34f)
                canvas.drawPath(shadePath, shadowPaint)

                // Varsity rib collar V-trim
                detailPath.reset()
                detailPath.moveTo(cx - halfW * 0.44f, topY)
                detailPath.quadTo(cx, topY + 26f * scale, cx + halfW * 0.44f, topY)
                strokePaint.color = donutGlazeBaseColor(theme)
                strokePaint.strokeWidth = 7f * scale
                canvas.drawPath(detailPath, strokePaint)
                strokePaint.color = 0xFFF8FAFC.toInt()
                strokePaint.strokeWidth = 2.6f * scale
                canvas.drawPath(detailPath, strokePaint)

                // Crisp rim highlight on right shoulder
                strokePaint.color = applyAlpha(donutGlazeBaseColor(theme), 0.75f)
                strokePaint.strokeWidth = 3f * scale
                canvas.drawLine(cx + halfW * 0.48f, topY + 5f * scale, cx + halfW * 0.90f, topY + h * 0.44f, strokePaint)

                // Comic ink outer contour
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = inkW
                canvas.drawPath(bodyPath, strokePaint)

                // Hoodie drawstrings + mini glazed donut varsity chest patch
                strokePaint.color = 0xFFF8FAFC.toInt()
                strokePaint.strokeWidth = 2.8f * scale
                canvas.drawLine(cx - 10f * scale, topY + 12f * scale, cx - 12f * scale, topY + 38f * scale, strokePaint)
                canvas.drawLine(cx + 10f * scale, topY + 12f * scale, cx + 12f * scale, topY + 38f * scale, strokePaint)

                val badgeX = cx + halfW * 0.36f
                val badgeY = topY + 31f * scale
                fillPaint.color = 0xFFD99B52.toInt()
                canvas.drawCircle(badgeX, badgeY, 8.2f * scale, fillPaint)
                fillPaint.color = donutGlazeBaseColor(theme)
                canvas.drawArc(badgeX - 8.2f * scale, badgeY - 8.2f * scale, badgeX + 8.2f * scale, badgeY + 8.2f * scale, 180f, 180f, true, fillPaint)
                fillPaint.color = theme.primaryColor
                canvas.drawCircle(badgeX, badgeY, 2.5f * scale, fillPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 2f * scale
                canvas.drawCircle(badgeX, badgeY, 8.2f * scale, strokePaint)
            }
        }
    }

    private fun drawArchetypeHead(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        scale: Float,
        state: HostFrameState
    ) {
        val theme = state.theme
        val open = state.mouthOpenness
        val eyeScaleY = (1f - state.blinkAmount * 0.88f).coerceIn(0.08f, 1f)
        val isLaser = state.activeAction == HostAction.LASER_EYES
        val inkW = 5.2f * scale

        when (state.archetype) {
            HostArchetype.REAPER_ILLUMINATI -> {
                // Layered reaper cowl / hood with cubic drapery folds
                headPath.reset()
                headPath.moveTo(cx, cy - r * 1.44f)
                headPath.cubicTo(
                    cx + r * 0.88f, cy - r * 1.24f,
                    cx + r * 1.38f, cy - r * 0.38f,
                    cx + r * 1.22f, cy + r * 1.04f
                )
                headPath.lineTo(cx - r * 1.22f, cy + r * 1.04f)
                headPath.cubicTo(
                    cx - r * 1.38f, cy - r * 0.38f,
                    cx - r * 0.88f, cy - r * 1.24f,
                    cx, cy - r * 1.44f
                )
                headPath.close()

                maybeDrawStickerContour(canvas, headPath, scale, state)
                fillPaint.color = 0xFF121722.toInt()
                canvas.drawPath(headPath, fillPaint)

                // Hood inner drapery shadow
                shadePath.reset()
                shadePath.moveTo(cx, cy - r * 1.28f)
                shadePath.cubicTo(
                    cx + r * 0.92f, cy - r * 0.92f,
                    cx + r * 0.95f, cy + r * 0.30f,
                    cx + r * 0.88f, cy + r * 0.98f
                )
                shadePath.lineTo(cx - r * 0.88f, cy + r * 0.98f)
                shadePath.cubicTo(
                    cx - r * 0.95f, cy + r * 0.30f,
                    cx - r * 0.92f, cy - r * 0.92f,
                    cx, cy - r * 1.28f
                )
                shadePath.close()
                shadowPaint.color = 0xFF05070B.toInt()
                canvas.drawPath(shadePath, shadowPaint)

                // Hood rim highlight + comic ink outline
                strokePaint.color = theme.trimColor
                strokePaint.strokeWidth = 2.8f * scale
                canvas.drawLine(cx + r * 0.20f, cy - r * 1.34f, cx + r * 0.92f, cy - r * 0.72f, strokePaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = inkW
                canvas.drawPath(headPath, strokePaint)

                // Hinged lower jaw dropping by amplified TTS RMS openness
                val jawDrop = open * r * 0.40f
                detailPath.reset()
                detailPath.moveTo(cx - r * 0.48f, cy + r * 0.26f + jawDrop)
                detailPath.cubicTo(
                    cx - r * 0.46f, cy + r * 0.76f + jawDrop,
                    cx - r * 0.24f, cy + r * 0.94f + jawDrop,
                    cx, cy + r * 0.94f + jawDrop
                )
                detailPath.cubicTo(
                    cx + r * 0.24f, cy + r * 0.94f + jawDrop,
                    cx + r * 0.46f, cy + r * 0.76f + jawDrop,
                    cx + r * 0.48f, cy + r * 0.26f + jawDrop
                )
                detailPath.close()
                fillPaint.color = 0xFFE2E8F0.toInt()
                canvas.drawPath(detailPath, fillPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 3.2f * scale
                canvas.drawPath(detailPath, strokePaint)

                // Lower jaw teeth
                strokePaint.color = 0xFF1E293B.toInt()
                strokePaint.strokeWidth = 2.1f * scale
                for (t in -2..2) {
                    val tx = cx + t * r * 0.13f
                    canvas.drawLine(tx, cy + r * 0.28f + jawDrop, tx, cy + r * 0.40f + jawDrop, strokePaint)
                }

                // Deep dark mouth cavity when jaw opens
                if (open > 0.05f) {
                    fillPaint.color = 0xFF04060A.toInt()
                    canvas.drawRect(cx - r * 0.38f, cy + r * 0.30f, cx + r * 0.38f, cy + r * 0.42f + jawDrop * 0.94f, fillPaint)
                }

                // Sculpted skull cranium with cheekbones & tapered maxilla
                detailPath.reset()
                detailPath.moveTo(cx, cy - r * 0.88f)
                detailPath.cubicTo(
                    cx + r * 0.74f, cy - r * 0.88f,
                    cx + r * 0.94f, cy - r * 0.32f,
                    cx + r * 0.82f, cy + r * 0.04f
                )
                detailPath.cubicTo(
                    cx + r * 0.76f, cy + r * 0.24f,
                    cx + r * 0.54f, cy + r * 0.22f,
                    cx + r * 0.48f, cy + r * 0.44f
                )
                detailPath.lineTo(cx - r * 0.48f, cy + r * 0.44f)
                detailPath.cubicTo(
                    cx - r * 0.54f, cy + r * 0.22f,
                    cx - r * 0.76f, cy + r * 0.24f,
                    cx - r * 0.82f, cy + r * 0.04f
                )
                detailPath.cubicTo(
                    cx - r * 0.94f, cy - r * 0.32f,
                    cx - r * 0.74f, cy - r * 0.88f,
                    cx, cy - r * 0.88f
                )
                detailPath.close()
                fillPaint.color = 0xFFF8FAFC.toInt()
                canvas.drawPath(detailPath, fillPaint)

                // Cel-shaded shadow along left temple & cheekbone
                shadePath.reset()
                shadePath.moveTo(cx, cy - r * 0.88f)
                shadePath.cubicTo(
                    cx - r * 0.74f, cy - r * 0.88f,
                    cx - r * 0.94f, cy - r * 0.32f,
                    cx - r * 0.82f, cy + r * 0.04f
                )
                shadePath.lineTo(cx - r * 0.48f, cy + r * 0.44f)
                shadePath.lineTo(cx - r * 0.34f, cy + r * 0.38f)
                shadePath.cubicTo(
                    cx - r * 0.58f, cy - r * 0.24f,
                    cx - r * 0.44f, cy - r * 0.72f,
                    cx, cy - r * 0.88f
                )
                shadePath.close()
                shadowPaint.color = 0xFFCBD5E1.toInt()
                canvas.drawPath(shadePath, shadowPaint)

                // Crisp comic ink outline on cranium
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 3.8f * scale
                canvas.drawPath(detailPath, strokePaint)

                // Upper skull teeth ticks
                strokePaint.color = 0xFF0F172A.toInt()
                strokePaint.strokeWidth = 2.2f * scale
                for (t in -2..2) {
                    val tx = cx + t * r * 0.14f
                    canvas.drawLine(tx, cy + r * 0.28f, tx, cy + r * 0.44f, strokePaint)
                }

                // Carved inverted-heart nasal cavity
                propPath.reset()
                propPath.moveTo(cx, cy + r * 0.02f)
                propPath.lineTo(cx - r * 0.11f, cy + r * 0.22f)
                propPath.lineTo(cx + r * 0.11f, cy + r * 0.22f)
                propPath.close()
                fillPaint.color = 0xFF0B0E14.toInt()
                canvas.drawPath(propPath, fillPaint)

                // Glowing eye sockets + floating brows
                val eyeY = cy - r * 0.16f
                val eyeXOff = r * 0.34f
                canvas.save()
                canvas.scale(1f, eyeScaleY, cx, eyeY)
                fillPaint.color = 0xFF0B0E14.toInt()
                canvas.drawOval(cx - eyeXOff - r * 0.22f, eyeY - r * 0.19f, cx - eyeXOff + r * 0.22f, eyeY + r * 0.19f, fillPaint)
                canvas.drawOval(cx + eyeXOff - r * 0.22f, eyeY - r * 0.19f, cx + eyeXOff + r * 0.22f, eyeY + r * 0.19f, fillPaint)
                fillPaint.color = if (isLaser) 0xFFEF4444.toInt() else theme.accentColor
                canvas.drawCircle(cx - eyeXOff, eyeY, r * 0.105f, fillPaint)
                canvas.drawCircle(cx + eyeXOff, eyeY, r * 0.105f, fillPaint)
                canvas.restore()

                strokePaint.color = theme.accentColor
                strokePaint.strokeWidth = 3.6f * scale
                canvas.drawLine(cx - r * 0.58f, cy - r * 0.48f, cx - r * 0.15f, cy - r * 0.36f, strokePaint)
                canvas.drawLine(cx + r * 0.58f, cy - r * 0.48f, cx + r * 0.15f, cy - r * 0.36f, strokePaint)
            }
            HostArchetype.CYBER_MECH -> {
                // Sculpted side comms antennae
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 6f * scale
                canvas.drawLine(cx - r * 0.94f, cy - r * 0.2f, cx - r * 1.10f, cy - r * 1.14f, strokePaint)
                canvas.drawLine(cx + r * 0.94f, cy - r * 0.2f, cx + r * 1.10f, cy - r * 1.14f, strokePaint)
                strokePaint.color = theme.trimColor
                strokePaint.strokeWidth = 3f * scale
                canvas.drawLine(cx - r * 0.94f, cy - r * 0.2f, cx - r * 1.10f, cy - r * 1.14f, strokePaint)
                canvas.drawLine(cx + r * 0.94f, cy - r * 0.2f, cx + r * 1.10f, cy - r * 1.14f, strokePaint)
                fillPaint.color = theme.accentColor
                canvas.drawCircle(cx - r * 1.10f, cy - r * 1.16f, 5.2f * scale, fillPaint)
                canvas.drawCircle(cx + r * 1.10f, cy - r * 1.16f, 5.2f * scale, fillPaint)

                // Sculpted multi-bevel mecha helmet
                headPath.reset()
                headPath.moveTo(cx - r * 0.66f, cy - r * 0.98f)
                headPath.cubicTo(
                    cx - r * 0.25f, cy - r * 1.08f,
                    cx + r * 0.25f, cy - r * 1.08f,
                    cx + r * 0.66f, cy - r * 0.98f
                )
                headPath.cubicTo(
                    cx + r * 1.02f, cy - r * 0.68f,
                    cx + r * 1.04f, cy - r * 0.08f,
                    cx + r * 0.88f, cy + r * 0.56f
                )
                headPath.lineTo(cx + r * 0.52f, cy + r * 0.96f)
                headPath.lineTo(cx - r * 0.52f, cy + r * 0.96f)
                headPath.lineTo(cx - r * 0.88f, cy + r * 0.56f)
                headPath.cubicTo(
                    cx - r * 1.04f, cy - r * 0.08f,
                    cx - r * 1.02f, cy - r * 0.68f,
                    cx - r * 0.66f, cy - r * 0.98f
                )
                headPath.close()

                maybeDrawStickerContour(canvas, headPath, scale, state)
                fillPaint.color = 0xFF3B495E.toInt()
                canvas.drawPath(headPath, fillPaint)

                // Cel-shadow left helmet cheek
                shadePath.reset()
                shadePath.moveTo(cx - r * 0.66f, cy - r * 0.98f)
                shadePath.lineTo(cx - r * 0.24f, cy - r * 1.03f)
                shadePath.lineTo(cx - r * 0.28f, cy + r * 0.96f)
                shadePath.lineTo(cx - r * 0.52f, cy + r * 0.96f)
                shadePath.lineTo(cx - r * 0.88f, cy + r * 0.56f)
                shadePath.cubicTo(
                    cx - r * 1.04f, cy - r * 0.08f,
                    cx - r * 1.02f, cy - r * 0.68f,
                    cx - r * 0.66f, cy - r * 0.98f
                )
                shadePath.close()
                shadowPaint.color = 0xFF1E293B.toInt()
                canvas.drawPath(shadePath, shadowPaint)

                // Helmet rim highlight
                strokePaint.color = applyAlpha(0xFFFFFFFF.toInt(), 0.50f)
                strokePaint.strokeWidth = 2.6f * scale
                canvas.drawLine(cx + r * 0.22f, cy - r * 0.94f, cx + r * 0.72f, cy - r * 0.76f, strokePaint)

                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = inkW
                canvas.drawPath(headPath, strokePaint)

                // Glowing curved LED Visor
                detailPath.reset()
                detailPath.moveTo(cx - r * 0.78f, cy - r * 0.42f)
                detailPath.cubicTo(
                    cx - r * 0.30f, cy - r * 0.52f,
                    cx + r * 0.30f, cy - r * 0.52f,
                    cx + r * 0.78f, cy - r * 0.42f
                )
                detailPath.lineTo(cx + r * 0.72f, cy + r * 0.06f)
                detailPath.cubicTo(
                    cx + r * 0.25f, cy + r * 0.14f,
                    cx - r * 0.25f, cy + r * 0.14f,
                    cx - r * 0.72f, cy + r * 0.06f
                )
                detailPath.close()
                fillPaint.color = 0xFF060A12.toInt()
                canvas.drawPath(detailPath, fillPaint)
                strokePaint.color = theme.accentColor
                strokePaint.strokeWidth = 2.4f * scale
                canvas.drawPath(detailPath, strokePaint)

                val eyeY = cy - r * 0.18f
                val pixW = r * 0.21f
                val pixH = r * 0.18f * eyeScaleY
                fillPaint.color = if (isLaser) 0xFFEF4444.toInt() else theme.accentColor
                canvas.drawRoundRect(cx - r * 0.42f - pixW * 0.5f, eyeY - pixH, cx - r * 0.42f + pixW * 0.5f, eyeY + pixH, 3f * scale, 3f * scale, fillPaint)
                canvas.drawRoundRect(cx + r * 0.42f - pixW * 0.5f, eyeY - pixH, cx + r * 0.42f + pixW * 0.5f, eyeY + pixH, 3f * scale, 3f * scale, fillPaint)

                // Amplified 5-bar LED mouth equalizer
                val barCount = 5
                val totalMouthW = r * 0.98f
                val step = totalMouthW / barCount
                val mouthCy = cy + r * 0.52f
                for (b in 0 until barCount) {
                    val distWeight = 1f - (abs(b - 2) * 0.16f)
                    val barH = (4f * scale + open * r * 0.48f * distWeight).coerceIn(3.5f * scale, r * 0.52f)
                    val bx = cx - totalMouthW * 0.5f + b * step + step * 0.14f
                    eqRect.set(bx, mouthCy - barH * 0.5f, bx + step * 0.72f, mouthCy + barH * 0.5f)
                    fillPaint.color = theme.accentColor
                    canvas.drawRoundRect(eqRect, 2.5f * scale, 2.5f * scale, fillPaint)
                }
            }
            HostArchetype.NOIR_DETECTIVE -> {
                // Sculpted jaw & cheekbone silhouette
                headPath.reset()
                headPath.moveTo(cx, cy - r * 0.86f)
                headPath.cubicTo(
                    cx + r * 0.82f, cy - r * 0.86f,
                    cx + r * 0.94f, cy - r * 0.16f,
                    cx + r * 0.74f, cy + r * 0.46f
                )
                headPath.cubicTo(
                    cx + r * 0.56f, cy + r * 0.86f,
                    cx + r * 0.24f, cy + r * 0.94f,
                    cx, cy + r * 0.94f
                )
                headPath.cubicTo(
                    cx - r * 0.24f, cy + r * 0.94f,
                    cx - r * 0.56f, cy + r * 0.86f,
                    cx - r * 0.74f, cy + r * 0.46f
                )
                headPath.cubicTo(
                    cx - r * 0.94f, cy - r * 0.16f,
                    cx - r * 0.82f, cy - r * 0.86f,
                    cx, cy - r * 0.86f
                )
                headPath.close()

                maybeDrawStickerContour(canvas, headPath, scale, state)
                fillPaint.color = 0xFF2B313D.toInt()
                canvas.drawPath(headPath, fillPaint)

                // Strong noir cel-shadow across left half of face
                shadePath.reset()
                shadePath.moveTo(cx, cy - r * 0.86f)
                shadePath.cubicTo(
                    cx - r * 0.82f, cy - r * 0.86f,
                    cx - r * 0.94f, cy - r * 0.16f,
                    cx - r * 0.74f, cy + r * 0.46f
                )
                shadePath.cubicTo(
                    cx - r * 0.56f, cy + r * 0.86f,
                    cx - r * 0.24f, cy + r * 0.94f,
                    cx, cy + r * 0.94f
                )
                shadePath.lineTo(cx - r * 0.08f, cy + r * 0.10f)
                shadePath.close()
                shadowPaint.color = 0xFF151921.toInt()
                canvas.drawPath(shadePath, shadowPaint)

                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = inkW
                canvas.drawPath(headPath, strokePaint)

                // Tilted sculpted fedora hat
                canvas.save()
                canvas.rotate(-7f, cx, cy - r * 0.55f)
                detailPath.reset()
                detailPath.moveTo(cx - r * 0.72f, cy - r * 0.48f)
                detailPath.cubicTo(
                    cx - r * 0.60f, cy - r * 1.05f,
                    cx - r * 0.40f, cy - r * 1.30f,
                    cx - r * 0.22f, cy - r * 1.26f
                )
                detailPath.quadTo(cx, cy - r * 1.18f, cx + r * 0.22f, cy - r * 1.26f)
                detailPath.cubicTo(
                    cx + r * 0.42f, cy - r * 1.28f,
                    cx + r * 0.62f, cy - r * 1.02f,
                    cx + r * 0.72f, cy - r * 0.48f
                )
                detailPath.close()
                fillPaint.color = 0xFF1E1A17.toInt()
                canvas.drawPath(detailPath, fillPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 3.6f * scale
                canvas.drawPath(detailPath, strokePaint)

                fillPaint.color = theme.accentColor
                canvas.drawRect(cx - r * 0.66f, cy - r * 0.62f, cx + r * 0.66f, cy - r * 0.46f, fillPaint)

                fillPaint.color = 0xFF14110F.toInt()
                tempRect.set(cx - r * 1.26f, cy - r * 0.52f, cx + r * 1.26f, cy - r * 0.28f)
                canvas.drawOval(tempRect, fillPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 3.4f * scale
                canvas.drawOval(tempRect, strokePaint)
                canvas.restore()

                // Sharp glowing angled spectacles + lens glint
                val eyeY = cy - r * 0.04f
                fillPaint.color = if (isLaser) 0xFFEF4444.toInt() else theme.accentColor
                canvas.save()
                canvas.scale(1f, eyeScaleY, cx, eyeY)
                detailPath.reset()
                detailPath.moveTo(cx - r * 0.64f, eyeY - r * 0.14f)
                detailPath.lineTo(cx - r * 0.10f, eyeY - r * 0.03f)
                detailPath.lineTo(cx - r * 0.18f, eyeY + r * 0.17f)
                detailPath.lineTo(cx - r * 0.60f, eyeY + r * 0.11f)
                detailPath.close()
                canvas.drawPath(detailPath, fillPaint)
                detailPath.reset()
                detailPath.moveTo(cx + r * 0.64f, eyeY - r * 0.14f)
                detailPath.lineTo(cx + r * 0.10f, eyeY - r * 0.03f)
                detailPath.lineTo(cx + r * 0.18f, eyeY + r * 0.17f)
                detailPath.lineTo(cx + r * 0.60f, eyeY + r * 0.11f)
                detailPath.close()
                canvas.drawPath(detailPath, fillPaint)
                canvas.restore()

                // Amplified expressive noir mouth
                val mouthY = cy + r * 0.46f
                val mouthH = (4f * scale + open * r * 0.42f).coerceIn(3.5f * scale, r * 0.46f)
                fillPaint.color = 0xFF05070B.toInt()
                tempRect.set(cx - r * 0.36f, mouthY - mouthH * 0.45f, cx + r * 0.36f, mouthY + mouthH * 0.55f)
                canvas.drawRoundRect(tempRect, 6f * scale, 6f * scale, fillPaint)
                strokePaint.color = 0xFFF8FAFC.toInt()
                strokePaint.strokeWidth = 2.2f * scale
                canvas.drawLine(cx - r * 0.28f, mouthY, cx + r * 0.28f, mouthY - (1f - open) * 3f * scale, strokePaint)
            }
            HostArchetype.PHARAOH_ANUBIS -> {
                // Tall sculpted jackal ears (kept within headroom clamp!)
                detailPath.reset()
                detailPath.moveTo(cx - r * 0.58f, cy - r * 0.42f)
                detailPath.cubicTo(
                    cx - r * 0.72f, cy - r * 1.10f,
                    cx - r * 0.80f, cy - r * 1.44f,
                    cx - r * 0.68f, cy - r * 1.60f
                )
                detailPath.cubicTo(
                    cx - r * 0.42f, cy - r * 1.38f,
                    cx - r * 0.26f, cy - r * 1.02f,
                    cx - r * 0.18f, cy - r * 0.72f
                )
                detailPath.close()
                maybeDrawStickerContour(canvas, detailPath, scale, state)
                fillPaint.color = 0xFF101520.toInt()
                canvas.drawPath(detailPath, fillPaint)
                strokePaint.color = 0xFFF59E0B.toInt()
                strokePaint.strokeWidth = 3f * scale
                canvas.drawPath(detailPath, strokePaint)

                // Inner gold ear canal
                propPath.reset()
                propPath.moveTo(cx - r * 0.50f, cy - r * 0.60f)
                propPath.lineTo(cx - r * 0.62f, cy - r * 1.36f)
                propPath.lineTo(cx - r * 0.30f, cy - r * 0.82f)
                propPath.close()
                fillPaint.color = 0x44F59E0B
                canvas.drawPath(propPath, fillPaint)

                detailPath.reset()
                detailPath.moveTo(cx + r * 0.58f, cy - r * 0.42f)
                detailPath.cubicTo(
                    cx + r * 0.72f, cy - r * 1.10f,
                    cx + r * 0.80f, cy - r * 1.44f,
                    cx + r * 0.68f, cy - r * 1.60f
                )
                detailPath.cubicTo(
                    cx + r * 0.42f, cy - r * 1.38f,
                    cx + r * 0.26f, cy - r * 1.02f,
                    cx + r * 0.18f, cy - r * 0.72f
                )
                detailPath.close()
                maybeDrawStickerContour(canvas, detailPath, scale, state)
                fillPaint.color = 0xFF101520.toInt()
                canvas.drawPath(detailPath, fillPaint)
                strokePaint.color = 0xFFF59E0B.toInt()
                strokePaint.strokeWidth = 3f * scale
                canvas.drawPath(detailPath, strokePaint)

                propPath.reset()
                propPath.moveTo(cx + r * 0.50f, cy - r * 0.60f)
                propPath.lineTo(cx + r * 0.62f, cy - r * 1.36f)
                propPath.lineTo(cx + r * 0.30f, cy - r * 0.82f)
                propPath.close()
                fillPaint.color = 0x44F59E0B
                canvas.drawPath(propPath, fillPaint)

                // Sculpted Nemes headdress side flaps with gold-and-lapis bands
                detailPath.reset()
                detailPath.moveTo(cx - r * 0.72f, cy - r * 0.58f)
                detailPath.cubicTo(
                    cx - r * 1.16f, cy - r * 0.10f,
                    cx - r * 1.24f, cy + r * 0.58f,
                    cx - r * 1.12f, cy + r * 0.98f
                )
                detailPath.lineTo(cx - r * 0.52f, cy + r * 0.98f)
                detailPath.close()
                fillPaint.color = 0xFF1E3A8A.toInt()
                canvas.drawPath(detailPath, fillPaint)
                strokePaint.color = 0xFFF59E0B.toInt()
                strokePaint.strokeWidth = 2.6f * scale
                canvas.drawPath(detailPath, strokePaint)

                detailPath.reset()
                detailPath.moveTo(cx + r * 0.72f, cy - r * 0.58f)
                detailPath.cubicTo(
                    cx + r * 1.16f, cy - r * 0.10f,
                    cx + r * 1.24f, cy + r * 0.58f,
                    cx + r * 1.12f, cy + r * 0.98f
                )
                detailPath.lineTo(cx + r * 0.52f, cy + r * 0.98f)
                detailPath.close()
                fillPaint.color = 0xFF1E3A8A.toInt()
                canvas.drawPath(detailPath, fillPaint)
                canvas.drawPath(detailPath, strokePaint)

                // Hinged jackal lower jaw
                val jawDrop = open * r * 0.36f
                detailPath.reset()
                detailPath.moveTo(cx - r * 0.38f, cy + r * 0.28f + jawDrop)
                detailPath.lineTo(cx + r * 0.38f, cy + r * 0.28f + jawDrop)
                detailPath.lineTo(cx + r * 0.22f, cy + r * 0.98f + jawDrop)
                detailPath.lineTo(cx - r * 0.22f, cy + r * 0.98f + jawDrop)
                detailPath.close()
                fillPaint.color = 0xFF1E293B.toInt()
                canvas.drawPath(detailPath, fillPaint)
                strokePaint.color = 0xFFF59E0B.toInt()
                strokePaint.strokeWidth = 2.6f * scale
                canvas.drawPath(detailPath, strokePaint)

                if (open > 0.05f) {
                    fillPaint.color = 0xFF04060A.toInt()
                    canvas.drawRect(cx - r * 0.28f, cy + r * 0.32f, cx + r * 0.28f, cy + r * 0.42f + jawDrop * 0.92f, fillPaint)
                }

                // Sculpted obsidian mask head
                headPath.reset()
                headPath.moveTo(cx, cy - r * 0.90f)
                headPath.cubicTo(
                    cx + r * 0.72f, cy - r * 0.78f,
                    cx + r * 0.86f, cy - r * 0.24f,
                    cx + r * 0.68f, cy + r * 0.14f
                )
                headPath.lineTo(cx + r * 0.48f, cy + r * 0.44f)
                headPath.lineTo(cx - r * 0.48f, cy + r * 0.44f)
                headPath.lineTo(cx - r * 0.68f, cy + r * 0.14f)
                headPath.cubicTo(
                    cx - r * 0.86f, cy - r * 0.24f,
                    cx - r * 0.72f, cy - r * 0.78f,
                    cx, cy - r * 0.90f
                )
                headPath.close()
                maybeDrawStickerContour(canvas, headPath, scale, state)
                fillPaint.color = 0xFF111622.toInt()
                canvas.drawPath(headPath, fillPaint)

                strokePaint.color = 0xFFF59E0B.toInt()
                strokePaint.strokeWidth = 3.4f * scale
                canvas.drawPath(headPath, strokePaint)

                val eyeY = cy - r * 0.14f
                fillPaint.color = if (isLaser) 0xFFEF4444.toInt() else theme.accentColor
                canvas.save()
                canvas.scale(1f, eyeScaleY, cx, eyeY)
                canvas.drawOval(cx - r * 0.54f, eyeY - r * 0.12f, cx - r * 0.14f, eyeY + r * 0.09f, fillPaint)
                canvas.drawOval(cx + r * 0.14f, eyeY - r * 0.12f, cx + r * 0.54f, eyeY + r * 0.09f, fillPaint)
                canvas.restore()
            }
            HostArchetype.STREET_ALIEN -> {
                // Curved bouncy antenna
                detailPath.reset()
                detailPath.moveTo(cx, cy - r * 0.86f)
                detailPath.quadTo(cx + r * 0.04f, cy - r * 1.12f, cx + r * 0.22f, cy - r * 1.24f)
                strokePaint.color = 0xFF052E16.toInt()
                strokePaint.strokeWidth = 5.4f * scale
                canvas.drawPath(detailPath, strokePaint)
                strokePaint.color = 0xFF86EFAC.toInt()
                strokePaint.strokeWidth = 2.8f * scale
                canvas.drawPath(detailPath, strokePaint)
                fillPaint.color = theme.accentColor
                canvas.drawCircle(cx + r * 0.24f, cy - r * 1.26f, 6.8f * scale, fillPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 2f * scale
                canvas.drawCircle(cx + r * 0.24f, cy - r * 1.26f, 6.8f * scale, strokePaint)

                // Sculpted classic alien cranium
                headPath.reset()
                headPath.moveTo(cx, cy - r * 0.92f)
                headPath.cubicTo(
                    cx + r * 1.14f, cy - r * 0.92f,
                    cx + r * 1.00f, cy + r * 0.28f,
                    cx, cy + r * 0.92f
                )
                headPath.cubicTo(
                    cx - r * 1.00f, cy + r * 0.28f,
                    cx - r * 1.14f, cy - r * 0.92f,
                    cx, cy - r * 0.92f
                )
                headPath.close()

                maybeDrawStickerContour(canvas, headPath, scale, state)
                fillPaint.color = 0xFF4ADE80.toInt()
                canvas.drawPath(headPath, fillPaint)

                // Cel-shaded shadow along left temple & jaw
                shadePath.reset()
                shadePath.moveTo(cx, cy - r * 0.92f)
                shadePath.cubicTo(
                    cx - r * 1.14f, cy - r * 0.92f,
                    cx - r * 1.00f, cy + r * 0.28f,
                    cx, cy + r * 0.92f
                )
                shadePath.cubicTo(
                    cx - r * 0.56f, cy + r * 0.16f,
                    cx - r * 0.62f, cy - r * 0.68f,
                    cx, cy - r * 0.92f
                )
                shadePath.close()
                shadowPaint.color = 0xFF22C55E.toInt()
                canvas.drawPath(shadePath, shadowPaint)

                // Crisp rim specular highlight
                highlightPaint.color = 0x99BBF7D0.toInt()
                canvas.drawOval(cx + r * 0.18f, cy - r * 0.72f, cx + r * 0.62f, cy - r * 0.44f, highlightPaint)

                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = inkW
                canvas.drawPath(headPath, strokePaint)

                // Oversized tilted dark almond eyes with dual neon highlights
                val eyeY = cy - r * 0.12f
                canvas.save()
                canvas.scale(1f, eyeScaleY, cx, eyeY)

                canvas.save()
                canvas.rotate(-22f, cx - r * 0.36f, eyeY)
                fillPaint.color = 0xFF070A0F.toInt()
                canvas.drawOval(cx - r * 0.62f, eyeY - r * 0.23f, cx - r * 0.10f, eyeY + r * 0.23f, fillPaint)
                fillPaint.color = if (isLaser) 0xFFEF4444.toInt() else theme.accentColor
                canvas.drawCircle(cx - r * 0.44f, eyeY - r * 0.06f, 4.8f * scale, fillPaint)
                fillPaint.color = 0xFFFFFFFF.toInt()
                canvas.drawCircle(cx - r * 0.28f, eyeY + r * 0.08f, 2.2f * scale, fillPaint)
                canvas.restore()

                canvas.save()
                canvas.rotate(22f, cx + r * 0.36f, eyeY)
                fillPaint.color = 0xFF070A0F.toInt()
                canvas.drawOval(cx + r * 0.10f, eyeY - r * 0.23f, cx + r * 0.62f, eyeY + r * 0.23f, fillPaint)
                fillPaint.color = if (isLaser) 0xFFEF4444.toInt() else theme.accentColor
                canvas.drawCircle(cx + r * 0.28f, eyeY - r * 0.06f, 4.8f * scale, fillPaint)
                fillPaint.color = 0xFFFFFFFF.toInt()
                canvas.drawCircle(cx + r * 0.44f, eyeY + r * 0.08f, 2.2f * scale, fillPaint)
                canvas.restore()
                canvas.restore()

                // Expressive amplified alien mouth driven by TTS RMS
                val mouthY = cy + r * 0.50f
                val mouthH = (4f * scale + open * r * 0.42f).coerceIn(3.5f * scale, r * 0.46f)
                fillPaint.color = 0xFF052E16.toInt()
                tempRect.set(cx - r * 0.32f, mouthY - mouthH * 0.5f, cx + r * 0.32f, mouthY + mouthH * 0.5f)
                canvas.drawOval(tempRect, fillPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 2.2f * scale
                canvas.drawOval(tempRect, strokePaint)
            }
            HostArchetype.DONUT_MAN -> {
                val glazeBase = donutGlazeBaseColor(theme)
                val glazeShadow = donutGlazeShadowColor(theme)
                val glazeHighlight = donutGlazeHighlightColor(theme)

                // Sculpted plump glazed donut contour with playful scalloped bite mark on upper-right rim
                headPath.reset()
                headPath.moveTo(cx, cy - r * 0.90f)
                headPath.cubicTo(
                    cx + r * 0.28f, cy - r * 0.90f,
                    cx + r * 0.48f, cy - r * 0.80f,
                    cx + r * 0.52f, cy - r * 0.72f
                )
                // Scalloped bite notch #1 (top-right rim)
                headPath.quadTo(
                    cx + r * 0.44f, cy - r * 0.50f,
                    cx + r * 0.70f, cy - r * 0.46f
                )
                // Scalloped bite notch #2 (outer-right rim)
                headPath.quadTo(
                    cx + r * 0.68f, cy - r * 0.22f,
                    cx + r * 0.96f, cy - r * 0.16f
                )
                headPath.cubicTo(
                    cx + r * 1.08f, cy + r * 0.28f,
                    cx + r * 0.76f, cy + r * 0.92f,
                    cx, cy + r * 0.92f
                )
                headPath.cubicTo(
                    cx - r * 0.80f, cy + r * 0.92f,
                    cx - r * 1.10f, cy + r * 0.36f,
                    cx - r * 1.04f, cy - r * 0.14f
                )
                headPath.cubicTo(
                    cx - r * 0.98f, cy - r * 0.64f,
                    cx - r * 0.54f, cy - r * 0.90f,
                    cx, cy - r * 0.90f
                )
                headPath.close()

                maybeDrawStickerContour(canvas, headPath, scale, state)
                fillPaint.color = 0xFFD99B52.toInt()
                canvas.drawPath(headPath, fillPaint)

                // Cel-shaded toasted lower-left dough crescent
                shadePath.reset()
                shadePath.moveTo(cx - r * 1.03f, cy - r * 0.14f)
                shadePath.cubicTo(
                    cx - r * 1.08f, cy + r * 0.36f,
                    cx - r * 0.78f, cy + r * 0.92f,
                    cx, cy + r * 0.92f
                )
                shadePath.cubicTo(
                    cx + r * 0.26f, cy + r * 0.92f,
                    cx + r * 0.42f, cy + r * 0.86f,
                    cx + r * 0.46f, cy + r * 0.80f
                )
                shadePath.cubicTo(
                    cx - r * 0.36f, cy + r * 0.74f,
                    cx - r * 0.84f, cy + r * 0.28f,
                    cx - r * 0.88f, cy - r * 0.14f
                )
                shadePath.close()
                shadowPaint.color = 0xFFB4742E.toInt()
                canvas.drawPath(shadePath, shadowPaint)

                // Soft crumb texture & warm dough highlight along lower-right curve
                highlightPaint.color = 0x66FDE68A
                canvas.drawOval(cx + r * 0.44f, cy + r * 0.24f, cx + r * 0.86f, cy + r * 0.56f, highlightPaint)
                fillPaint.color = 0xFFEBC082.toInt()
                canvas.drawCircle(cx + r * 0.62f, cy - r * 0.44f, 3.2f * scale, fillPaint)
                canvas.drawCircle(cx + r * 0.78f, cy - r * 0.24f, 2.8f * scale, fillPaint)

                // Wavy dripping frosting glaze along upper half (clamped inside bite notch)
                detailPath.reset()
                detailPath.moveTo(cx, cy - r * 0.90f)
                detailPath.cubicTo(
                    cx + r * 0.28f, cy - r * 0.90f,
                    cx + r * 0.48f, cy - r * 0.80f,
                    cx + r * 0.52f, cy - r * 0.72f
                )
                detailPath.quadTo(
                    cx + r * 0.44f, cy - r * 0.50f,
                    cx + r * 0.70f, cy - r * 0.46f
                )
                detailPath.quadTo(
                    cx + r * 0.68f, cy - r * 0.22f,
                    cx + r * 0.96f, cy - r * 0.16f
                )
                detailPath.cubicTo(
                    cx + r * 0.90f, cy + r * 0.04f,
                    cx + r * 0.72f, cy + r * 0.10f,
                    cx + r * 0.64f, cy - r * 0.04f
                )
                detailPath.cubicTo(
                    cx + r * 0.54f, cy - r * 0.20f,
                    cx + r * 0.40f, cy + r * 0.14f,
                    cx + r * 0.26f, cy + r * 0.02f
                )
                detailPath.cubicTo(
                    cx + r * 0.14f, cy - r * 0.12f,
                    cx + r * 0.02f, cy + r * 0.06f,
                    cx - r * 0.12f, cy - r * 0.04f
                )
                detailPath.cubicTo(
                    cx - r * 0.24f, cy - r * 0.14f,
                    cx - r * 0.40f, cy + r * 0.16f,
                    cx - r * 0.56f, cy + r * 0.02f
                )
                detailPath.cubicTo(
                    cx - r * 0.70f, cy - r * 0.12f,
                    cx - r * 0.86f, cy + r * 0.12f,
                    cx - r * 1.02f, cy - r * 0.10f
                )
                detailPath.cubicTo(
                    cx - r * 0.98f, cy - r * 0.62f,
                    cx - r * 0.54f, cy - r * 0.90f,
                    cx, cy - r * 0.90f
                )
                detailPath.close()

                fillPaint.color = glazeBase
                canvas.drawPath(detailPath, fillPaint)

                // Cel-shaded shadow along lower drip edge + frosted left rim
                rimPath.reset()
                rimPath.moveTo(cx - r * 1.02f, cy - r * 0.10f)
                rimPath.cubicTo(
                    cx - r * 0.86f, cy + r * 0.12f,
                    cx - r * 0.70f, cy - r * 0.12f,
                    cx - r * 0.56f, cy + r * 0.02f
                )
                rimPath.cubicTo(
                    cx - r * 0.40f, cy + r * 0.16f,
                    cx - r * 0.24f, cy - r * 0.14f,
                    cx - r * 0.12f, cy - r * 0.04f
                )
                rimPath.cubicTo(
                    cx + r * 0.02f, cy + r * 0.06f,
                    cx + r * 0.14f, cy - r * 0.12f,
                    cx + r * 0.26f, cy + r * 0.02f
                )
                rimPath.cubicTo(
                    cx + r * 0.40f, cy + r * 0.14f,
                    cx + r * 0.54f, cy - r * 0.20f,
                    cx + r * 0.64f, cy - r * 0.04f
                )
                rimPath.cubicTo(
                    cx + r * 0.72f, cy + r * 0.10f,
                    cx + r * 0.90f, cy + r * 0.04f,
                    cx + r * 0.96f, cy - r * 0.16f
                )
                strokePaint.color = glazeShadow
                strokePaint.strokeWidth = 6.5f * scale
                canvas.drawPath(rimPath, strokePaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 3.2f * scale
                canvas.drawPath(rimPath, strokePaint)

                // Glossy glaze specular highlight curve on crown
                highlightPaint.color = glazeHighlight
                canvas.save()
                canvas.rotate(-22f, cx - r * 0.36f, cy - r * 0.58f)
                canvas.drawOval(cx - r * 0.62f, cy - r * 0.68f, cx - r * 0.10f, cy - r * 0.48f, highlightPaint)
                canvas.restore()

                // Preallocated colorful diagonal sprinkles (zero draw-time allocations)
                val spHalf = 5.4f * scale
                for (i in donutSprinkleNormX.indices) {
                    val sx = cx + donutSprinkleNormX[i] * r
                    val sy = cy + donutSprinkleNormY[i] * r
                    val angRad = donutSprinkleAngles[i] * (PI.toFloat() / 180f)
                    val dx = cos(angRad) * spHalf
                    val dy = sin(angRad) * spHalf
                    strokePaint.color = 0xFF000000.toInt()
                    strokePaint.strokeWidth = 5.8f * scale
                    canvas.drawLine(sx - dx, sy - dy, sx + dx, sy + dy, strokePaint)
                    strokePaint.color = donutSprinkleColors[i]
                    strokePaint.strokeWidth = 3.4f * scale
                    canvas.drawLine(sx - dx, sy - dy, sx + dx, sy + dy, strokePaint)
                }

                // Crisp outer comic ink outline around full bitten donut silhouette
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = inkW
                canvas.drawPath(headPath, strokePaint)

                // Shaded central donut hole nestled cleanly between eyes and mouth
                val holeCy = cy + r * 0.11f
                tempRect.set(cx - r * 0.16f, holeCy - r * 0.11f, cx + r * 0.16f, holeCy + r * 0.11f)
                fillPaint.color = 0xFF8C5319.toInt()
                canvas.drawOval(
                    tempRect.left - 3.5f * scale,
                    tempRect.top - 3.5f * scale,
                    tempRect.right + 3.5f * scale,
                    tempRect.bottom + 3.5f * scale,
                    fillPaint
                )
                fillPaint.color = 0xFF141824.toInt()
                canvas.drawOval(tempRect, fillPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 3.4f * scale
                canvas.drawOval(tempRect, strokePaint)

                // Glossy cartoon eyes with deterministic blink + mood eyebrows
                val eyeY = cy - r * 0.14f
                val eyeSep = r * 0.36f
                val eyeRx = r * 0.16f
                val eyeRy = r * 0.20f

                canvas.save()
                canvas.scale(1f, eyeScaleY, cx, eyeY)
                fillPaint.color = 0xFFFFFFFF.toInt()
                canvas.drawOval(cx - eyeSep - eyeRx, eyeY - eyeRy, cx - eyeSep + eyeRx, eyeY + eyeRy, fillPaint)
                canvas.drawOval(cx + eyeSep - eyeRx, eyeY - eyeRy, cx + eyeSep + eyeRx, eyeY + eyeRy, fillPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 3.2f * scale
                canvas.drawOval(cx - eyeSep - eyeRx, eyeY - eyeRy, cx - eyeSep + eyeRx, eyeY + eyeRy, strokePaint)
                canvas.drawOval(cx + eyeSep - eyeRx, eyeY - eyeRy, cx + eyeSep + eyeRx, eyeY + eyeRy, strokePaint)

                // Pupils + glossy catchlights
                fillPaint.color = if (isLaser) 0xFFEF4444.toInt() else 0xFF0F172A.toInt()
                canvas.drawCircle(cx - eyeSep + 2f * scale, eyeY + 1f * scale, r * 0.088f, fillPaint)
                canvas.drawCircle(cx + eyeSep - 2f * scale, eyeY + 1f * scale, r * 0.088f, fillPaint)
                fillPaint.color = 0xFFFFFFFF.toInt()
                canvas.drawCircle(cx - eyeSep - 1.5f * scale, eyeY - 3.2f * scale, r * 0.036f, fillPaint)
                canvas.drawCircle(cx + eyeSep - 4.5f * scale, eyeY - 3.2f * scale, r * 0.036f, fillPaint)
                canvas.restore()

                // Expressive mood-reactive comic eyebrows
                val isRoast = isLaser || state.activeAction == HostAction.MIC_ROAST || state.activeAction == HostAction.JUDGE_ZERO
                val isShock = state.activeAction == HostAction.SHRUG_WTF || state.activeAction == HostAction.MIND_BLOWN
                val browLift = if (isShock) 6f * scale else 0f
                val innerDelta = if (isRoast) 6f * scale else if (isShock) -3f * scale else 0f
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 4.2f * scale
                canvas.drawLine(
                    cx - eyeSep - eyeRx * 0.9f, eyeY - eyeRy - 6f * scale - browLift,
                    cx - eyeSep + eyeRx * 0.8f, eyeY - eyeRy - 6f * scale - browLift + innerDelta,
                    strokePaint
                )
                canvas.drawLine(
                    cx + eyeSep - eyeRx * 0.8f, eyeY - eyeRy - 6f * scale - browLift + innerDelta,
                    cx + eyeSep + eyeRx * 0.9f, eyeY - eyeRy - 6f * scale - browLift,
                    strokePaint
                )

                // Wide animated lower-rim cartoon mouth driven by TTS RMS (zero prop overlap)
                val mouthY = cy + r * 0.50f
                val mouthHalfW = r * 0.40f
                if (open < 0.08f) {
                    detailPath.reset()
                    detailPath.moveTo(cx - mouthHalfW * 0.82f, mouthY - 2f * scale)
                    detailPath.quadTo(cx, mouthY + 11f * scale, cx + mouthHalfW * 0.82f, mouthY - 2f * scale)
                    strokePaint.color = 0xFF000000.toInt()
                    strokePaint.strokeWidth = 3.8f * scale
                    canvas.drawPath(detailPath, strokePaint)
                } else {
                    val mouthH = (5f * scale + open * r * 0.40f).coerceIn(5f * scale, r * 0.44f)
                    val mTop = mouthY - mouthH * 0.38f
                    val mBot = mouthY + mouthH * 0.62f
                    detailPath.reset()
                    detailPath.moveTo(cx - mouthHalfW, mTop + 3f * scale)
                    detailPath.quadTo(cx, mTop - 5f * scale, cx + mouthHalfW, mTop + 3f * scale)
                    detailPath.cubicTo(
                        cx + mouthHalfW * 0.88f, mBot + 6f * scale,
                        cx - mouthHalfW * 0.88f, mBot + 6f * scale,
                        cx - mouthHalfW, mTop + 3f * scale
                    )
                    detailPath.close()

                    fillPaint.color = 0xFF3B0718.toInt()
                    canvas.drawPath(detailPath, fillPaint)

                    // Cartoon pink tongue inside lower mouth
                    if (mouthH > 11f * scale) {
                        fillPaint.color = 0xFFFB7185.toInt()
                        canvas.drawOval(
                            cx - mouthHalfW * 0.52f,
                            mBot - mouthH * 0.36f,
                            cx + mouthHalfW * 0.52f,
                            mBot + 1f * scale,
                            fillPaint
                        )
                    }

                    // Crisp white upper teeth strip
                    fillPaint.color = 0xFFFFFFFF.toInt()
                    canvas.drawRoundRect(
                        cx - mouthHalfW * 0.72f,
                        mTop,
                        cx + mouthHalfW * 0.72f,
                        mTop + (mouthH * 0.28f).coerceAtMost(9f * scale),
                        3f * scale,
                        3f * scale,
                        fillPaint
                    )

                    strokePaint.color = 0xFF000000.toInt()
                    strokePaint.strokeWidth = 3.2f * scale
                    canvas.drawPath(detailPath, strokePaint)
                }
            }
        }
    }

    private fun drawAccessoryOverlay(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        scale: Float,
        state: HostFrameState
    ) {
        val acc = state.accessory
        if (acc == HostAccessory.NONE) return
        val topAnchorY = when (state.archetype) {
            HostArchetype.NOIR_DETECTIVE -> cy - r * 1.10f
            HostArchetype.PHARAOH_ANUBIS -> cy - r * 0.88f
            HostArchetype.DONUT_MAN -> cy - r * 0.90f
            else -> cy - r * 0.88f
        }

        when (acc) {
            HostAccessory.NONE -> Unit
            HostAccessory.GOLD_CROWN -> {
                accessoryPath.reset()
                accessoryPath.moveTo(cx - r * 0.58f, topAnchorY + 6f * scale)
                accessoryPath.lineTo(cx - r * 0.66f, topAnchorY - r * 0.46f)
                accessoryPath.lineTo(cx - r * 0.28f, topAnchorY - r * 0.16f)
                accessoryPath.lineTo(cx, topAnchorY - r * 0.56f)
                accessoryPath.lineTo(cx + r * 0.28f, topAnchorY - r * 0.16f)
                accessoryPath.lineTo(cx + r * 0.66f, topAnchorY - r * 0.46f)
                accessoryPath.lineTo(cx + r * 0.58f, topAnchorY + 6f * scale)
                accessoryPath.close()
                fillPaint.color = 0xFFFACC15.toInt()
                canvas.drawPath(accessoryPath, fillPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 3f * scale
                canvas.drawPath(accessoryPath, strokePaint)
                fillPaint.color = 0xFFEF4444.toInt()
                canvas.drawCircle(cx, topAnchorY - r * 0.14f, 4.2f * scale, fillPaint)
            }
            HostAccessory.SHADES_DEALWITHIT -> {
                val eyeY = cy - r * 0.12f
                fillPaint.color = 0xFF05070B.toInt()
                canvas.drawRect(cx - r * 0.72f, eyeY - r * 0.16f, cx - r * 0.08f, eyeY + r * 0.14f, fillPaint)
                canvas.drawRect(cx + r * 0.08f, eyeY - r * 0.16f, cx + r * 0.72f, eyeY + r * 0.14f, fillPaint)
                canvas.drawRect(cx - r * 0.10f, eyeY - r * 0.12f, cx + r * 0.10f, eyeY - r * 0.04f, fillPaint)
                fillPaint.color = 0xFFFFFFFF.toInt()
                canvas.drawRect(cx - r * 0.56f, eyeY - r * 0.08f, cx - r * 0.44f, eyeY - r * 0.02f, fillPaint)
                canvas.drawRect(cx + r * 0.24f, eyeY - r * 0.08f, cx + r * 0.36f, eyeY - r * 0.02f, fillPaint)
            }
            HostAccessory.HEADSET_GAMER -> {
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 7f * scale
                tempRect.set(cx - r * 0.96f, cy - r * 0.98f, cx + r * 0.96f, cy + r * 0.20f)
                canvas.drawArc(tempRect, 195f, 150f, false, strokePaint)
                strokePaint.color = state.theme.accentColor
                strokePaint.strokeWidth = 4.2f * scale
                canvas.drawArc(tempRect, 195f, 150f, false, strokePaint)
                fillPaint.color = 0xFF1E293B.toInt()
                canvas.drawRoundRect(cx - r * 1.08f, cy - r * 0.34f, cx - r * 0.76f, cy + r * 0.18f, 6f * scale, 6f * scale, fillPaint)
                canvas.drawRoundRect(cx + r * 0.76f, cy - r * 0.34f, cx + r * 1.08f, cy + r * 0.18f, 6f * scale, 6f * scale, fillPaint)
                strokePaint.color = state.theme.accentColor
                strokePaint.strokeWidth = 2.4f * scale
                canvas.drawLine(cx - r * 0.88f, cy + r * 0.12f, cx - r * 0.30f, cy + r * 0.36f, strokePaint)
            }
            HostAccessory.TIN_FOIL_HAT -> {
                accessoryPath.reset()
                accessoryPath.moveTo(cx - r * 0.72f, topAnchorY + 8f * scale)
                accessoryPath.lineTo(cx, topAnchorY - r * 0.70f)
                accessoryPath.lineTo(cx + r * 0.72f, topAnchorY + 8f * scale)
                accessoryPath.close()
                fillPaint.color = 0xFFCBD5E1.toInt()
                canvas.drawPath(accessoryPath, fillPaint)
                strokePaint.color = 0xFF0F172A.toInt()
                strokePaint.strokeWidth = 3f * scale
                canvas.drawPath(accessoryPath, strokePaint)
                canvas.drawLine(cx - r * 0.28f, topAnchorY - r * 0.20f, cx + r * 0.22f, topAnchorY - r * 0.32f, strokePaint)
            }
            HostAccessory.HARD_HAT -> {
                fillPaint.color = 0xFFFACC15.toInt()
                tempRect.set(cx - r * 0.84f, topAnchorY - r * 0.56f, cx + r * 0.84f, topAnchorY + r * 0.26f)
                canvas.drawArc(tempRect, 180f, 180f, true, fillPaint)
                canvas.drawRoundRect(cx - r * 1.00f, topAnchorY - r * 0.08f, cx + r * 1.00f, topAnchorY + r * 0.10f, 4f * scale, 4f * scale, fillPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 3f * scale
                canvas.drawArc(tempRect, 180f, 180f, true, strokePaint)
            }
            HostAccessory.HALO_BROKEN -> {
                val haloY = topAnchorY - r * 0.26f
                strokePaint.color = 0xFFFDE047.toInt()
                strokePaint.strokeWidth = 4.5f * scale
                tempRect.set(cx - r * 0.64f, haloY - r * 0.16f, cx + r * 0.64f, haloY + r * 0.16f)
                canvas.drawArc(tempRect, 20f, 145f, false, strokePaint)
                canvas.drawArc(tempRect, 200f, 140f, false, strokePaint)
            }
            HostAccessory.MONOCLE_GOLD -> {
                val eyeX = cx + r * 0.34f
                val eyeY = cy - r * 0.12f
                strokePaint.color = 0xFFFACC15.toInt()
                strokePaint.strokeWidth = 3f * scale
                canvas.drawCircle(eyeX, eyeY, r * 0.25f, strokePaint)
                strokePaint.strokeWidth = 1.6f * scale
                canvas.drawLine(eyeX + r * 0.24f, eyeY + 4f * scale, eyeX + r * 0.32f, eyeY + r * 0.56f, strokePaint)
            }
            HostAccessory.DEVIL_HORNS -> {
                fillPaint.color = 0xFFDC2626.toInt()
                accessoryPath.reset()
                accessoryPath.moveTo(cx - r * 0.56f, topAnchorY + 10f * scale)
                accessoryPath.quadTo(cx - r * 0.84f, topAnchorY - r * 0.40f, cx - r * 0.42f, topAnchorY - r * 0.58f)
                accessoryPath.quadTo(cx - r * 0.34f, topAnchorY - r * 0.22f, cx - r * 0.26f, topAnchorY + 6f * scale)
                accessoryPath.close()
                canvas.drawPath(accessoryPath, fillPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 2.6f * scale
                canvas.drawPath(accessoryPath, strokePaint)

                accessoryPath.reset()
                accessoryPath.moveTo(cx + r * 0.56f, topAnchorY + 10f * scale)
                accessoryPath.quadTo(cx + r * 0.84f, topAnchorY - r * 0.40f, cx + r * 0.42f, topAnchorY - r * 0.58f)
                accessoryPath.quadTo(cx + r * 0.34f, topAnchorY - r * 0.22f, cx + r * 0.26f, topAnchorY + 6f * scale)
                accessoryPath.close()
                canvas.drawPath(accessoryPath, fillPaint)
                canvas.drawPath(accessoryPath, strokePaint)
            }
            HostAccessory.BANDANA_RED -> {
                fillPaint.color = 0xFFEF4444.toInt()
                canvas.drawRoundRect(
                    cx - r * 0.84f,
                    cy - r * 0.64f,
                    cx + r * 0.84f,
                    cy - r * 0.38f,
                    4f * scale,
                    4f * scale,
                    fillPaint
                )
                accessoryPath.reset()
                accessoryPath.moveTo(cx + r * 0.80f, cy - r * 0.52f)
                accessoryPath.lineTo(cx + r * 1.16f, cy - r * 0.38f)
                accessoryPath.lineTo(cx + r * 1.04f, cy - r * 0.22f)
                accessoryPath.close()
                canvas.drawPath(accessoryPath, fillPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 2.4f * scale
                canvas.drawPath(accessoryPath, strokePaint)
            }
        }
    }

    private fun drawActionHandsAndProps(
        canvas: Canvas,
        cx: Float,
        torsoTopY: Float,
        headCy: Float,
        headR: Float,
        torsoW: Float,
        scale: Float,
        state: HostFrameState
    ) {
        val action = state.activeAction
        val t = state.timeSec
        val theme = state.theme
        val handR = headR * 0.31f
        val pulse = abs(sin(t * 7.0)).toFloat()

        // Default rest hand anchors cleanly clear of face/jaw
        var lx = cx - torsoW * 0.48f
        var ly = torsoTopY + 42f * scale
        var rx = cx + torsoW * 0.48f
        var ry = torsoTopY + 42f * scale

        when (action) {
            HostAction.MIC_ROAST -> {
                // Offset cleanly to right chest/side so mouth/jaw/LEDs stay 100% visible
                rx = cx + torsoW * 0.54f
                ry = torsoTopY + 14f * scale - state.mouthOpenness * 4f * scale
                strokePaint.color = 0xFF334155.toInt()
                strokePaint.strokeWidth = 5f * scale
                canvas.drawLine(rx, ry, rx - 10f * scale, ry - 22f * scale, strokePaint)
                fillPaint.color = 0xFFCBD5E1.toInt()
                canvas.drawCircle(rx - 12f * scale, ry - 26f * scale, 8.5f * scale, fillPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 2.4f * scale
                canvas.drawCircle(rx - 12f * scale, ry - 26f * scale, 8.5f * scale, strokePaint)
            }
            HostAction.POINT_UP -> {
                rx = cx + torsoW * 0.58f
                ry = headCy - headR * 0.16f - pulse * 5f * scale
                fillPaint.color = handColorFor(state.archetype)
                canvas.drawRoundRect(rx - 4.5f * scale, ry - 22f * scale, rx + 4.5f * scale, ry, 4f * scale, 4f * scale, fillPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 2.2f * scale
                canvas.drawRoundRect(rx - 4.5f * scale, ry - 22f * scale, rx + 4.5f * scale, ry, 4f * scale, 4f * scale, strokePaint)
                strokePaint.color = theme.accentColor
                strokePaint.strokeWidth = 2.4f * scale
                canvas.drawLine(rx - 12f * scale, ry - 26f * scale, rx - 18f * scale, ry - 34f * scale, strokePaint)
                canvas.drawLine(rx + 12f * scale, ry - 26f * scale, rx + 18f * scale, ry - 34f * scale, strokePaint)
            }
            HostAction.POPCORN_EAT -> {
                // Popcorn tub held at left-lower chest, right hand gesturing at side
                lx = cx - torsoW * 0.50f
                ly = torsoTopY + 34f * scale
                rx = cx + torsoW * 0.50f
                ry = torsoTopY + 12f * scale - pulse * 8f * scale
                tempRect.set(lx - 17f * scale, ly - 22f * scale, lx + 17f * scale, ly + 12f * scale)
                fillPaint.color = 0xFFF8FAFC.toInt()
                canvas.drawRoundRect(tempRect, 4f * scale, 4f * scale, fillPaint)
                fillPaint.color = 0xFFEF4444.toInt()
                canvas.drawRect(lx - 11f * scale, tempRect.top, lx - 3f * scale, tempRect.bottom, fillPaint)
                canvas.drawRect(lx + 3f * scale, tempRect.top, lx + 11f * scale, tempRect.bottom, fillPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 2.2f * scale
                canvas.drawRoundRect(tempRect, 4f * scale, 4f * scale, strokePaint)
                fillPaint.color = 0xFFFDE047.toInt()
                for (i in 0 until 4) {
                    val px = lx - 10f * scale + i * 6.8f * scale
                    val py = tempRect.top - (2f + (i % 2) * 3.5f) * scale
                    canvas.drawCircle(px, py, 4.8f * scale, fillPaint)
                }
            }
            HostAction.SIP_MUG -> {
                // Mug held clearly to lower-right chest so jaw & mouth stay unobscured
                rx = cx + torsoW * 0.54f
                ry = torsoTopY + 24f * scale
                tempRect.set(rx - 14f * scale, ry - 14f * scale, rx + 14f * scale, ry + 12f * scale)
                fillPaint.color = theme.accentColor
                canvas.drawRoundRect(tempRect, 4f * scale, 4f * scale, fillPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 2.4f * scale
                canvas.drawRoundRect(tempRect, 4f * scale, 4f * scale, strokePaint)
                strokePaint.color = 0xBBF8FAFC.toInt()
                strokePaint.strokeWidth = 2f * scale
                val sOff = ((t * 24f) % 14f) * scale
                canvas.drawLine(rx - 5f * scale, ry - 18f * scale - sOff, rx - 2f * scale, ry - 26f * scale - sOff, strokePaint)
                canvas.drawLine(rx + 5f * scale, ry - 20f * scale - sOff * 0.7f, rx + 7f * scale, ry - 28f * scale - sOff * 0.7f, strokePaint)
            }
            HostAction.DETECTIVE_GLASS -> {
                rx = cx + torsoW * 0.58f
                ry = headCy + headR * 0.14f
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 5.5f * scale
                canvas.drawCircle(rx, ry, 18f * scale, strokePaint)
                strokePaint.color = 0xFFFACC15.toInt()
                strokePaint.strokeWidth = 3.2f * scale
                canvas.drawCircle(rx, ry, 18f * scale, strokePaint)
                fillPaint.color = 0x4438BDF8
                canvas.drawCircle(rx, ry, 16f * scale, fillPaint)
                strokePaint.color = 0xFF78350F.toInt()
                strokePaint.strokeWidth = 5f * scale
                canvas.drawLine(rx + 12f * scale, ry + 12f * scale, rx + 25f * scale, ry + 26f * scale, strokePaint)
            }
            HostAction.FACEPALM -> {
                lx = cx - torsoW * 0.50f
                ly = torsoTopY + 34f * scale
                rx = cx + headR * 0.64f
                ry = headCy - headR * 0.14f
            }
            HostAction.CLOAK_HIDE -> {
                // Raised curved cloak-sleeve wave cleanly at chest collar, never hiding face
                lx = cx - torsoW * 0.54f
                ly = torsoTopY + 16f * scale
                rx = cx + torsoW * 0.54f
                ry = torsoTopY + 16f * scale
                propPath.reset()
                propPath.moveTo(cx - torsoW * 0.50f, torsoTopY + 36f * scale)
                propPath.quadTo(cx, torsoTopY + 14f * scale, cx + torsoW * 0.50f, torsoTopY + 36f * scale)
                propPath.quadTo(cx, torsoTopY + 46f * scale, cx - torsoW * 0.50f, torsoTopY + 36f * scale)
                propPath.close()
                fillPaint.color = armColorFor(state.archetype, state.theme)
                canvas.drawPath(propPath, fillPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 3.2f * scale
                canvas.drawPath(propPath, strokePaint)
                strokePaint.color = theme.accentColor
                strokePaint.strokeWidth = 2.2f * scale
                canvas.drawLine(cx - torsoW * 0.36f, torsoTopY + 28f * scale, cx + torsoW * 0.36f, torsoTopY + 28f * scale, strokePaint)
            }
            HostAction.SHRUG_WTF -> {
                lx = cx - torsoW * 0.64f
                ly = torsoTopY + 10f * scale - pulse * 5f * scale
                rx = cx + torsoW * 0.64f
                ry = torsoTopY + 10f * scale - pulse * 5f * scale
                labelPaint.color = theme.accentColor
                labelPaint.textSize = 28f * scale
                canvas.drawText("?!", cx + headR * 1.18f, headCy - headR * 0.55f, labelPaint)
            }
            HostAction.MIND_BLOWN -> {
                lx = cx - headR * 1.05f
                ly = headCy - headR * 0.08f
                rx = cx + headR * 1.05f
                ry = headCy - headR * 0.08f
                fillPaint.color = theme.accentColor
                for (i in 0 until 6) {
                    val ang = (-160f + i * 28f) * (PI.toFloat() / 180f)
                    val dist = headR * (1.12f + 0.30f * pulse)
                    partX[i] = cx + cos(ang) * dist
                    partY[i] = headCy + sin(ang) * dist
                    canvas.drawCircle(partX[i], partY[i], 4.5f * scale, fillPaint)
                }
            }
            HostAction.LASER_EYES -> {
                val eyeY = headCy - headR * 0.12f
                strokePaint.color = 0xFFEF4444.toInt()
                strokePaint.strokeWidth = (4.5f + 2.5f * pulse) * scale
                canvas.drawLine(cx - headR * 0.34f, eyeY, cx + headR * 1.6f, eyeY + headR * 0.85f, strokePaint)
                canvas.drawLine(cx + headR * 0.34f, eyeY, cx + headR * 1.9f, eyeY + headR * 0.65f, strokePaint)
            }
            HostAction.LAUGH_CRY -> {
                lx = cx - torsoW * 0.46f
                ly = torsoTopY + 28f * scale - pulse * 4f * scale
                rx = cx + torsoW * 0.46f
                ry = torsoTopY + 28f * scale - pulse * 4f * scale
                fillPaint.color = 0xFF38BDF8.toInt()
                val drop = ((t * 42f) % 24f) * scale
                canvas.drawCircle(cx - headR * 0.44f, headCy + 6f * scale + drop, 4.5f * scale, fillPaint)
                canvas.drawCircle(cx + headR * 0.44f, headCy + 10f * scale + drop, 4.5f * scale, fillPaint)
            }
            HostAction.SIGNATURE_WEAPON_SPIN -> {
                rx = cx + torsoW * 0.62f
                ry = headCy + headR * 0.15f
                canvas.save()
                canvas.rotate(t * 360f, rx, ry)
                when (state.archetype) {
                    HostArchetype.REAPER_ILLUMINATI -> {
                        strokePaint.color = 0xFFFACC15.toInt()
                        strokePaint.strokeWidth = 3.5f * scale
                        canvas.drawLine(rx, ry + 26f * scale, rx, ry - 26f * scale, strokePaint)
                        propPath.reset()
                        propPath.moveTo(rx, ry - 26f * scale)
                        propPath.quadTo(rx + 28f * scale, ry - 22f * scale, rx + 20f * scale, ry - 4f * scale)
                        propPath.quadTo(rx + 12f * scale, ry - 16f * scale, rx, ry - 16f * scale)
                        propPath.close()
                        fillPaint.color = 0xFFFDE047.toInt()
                        canvas.drawPath(propPath, fillPaint)
                    }
                    HostArchetype.CYBER_MECH -> {
                        strokePaint.color = 0xFF22D3EE.toInt()
                        strokePaint.strokeWidth = 5f * scale
                        canvas.drawLine(rx - 22f * scale, ry, rx + 22f * scale, ry, strokePaint)
                    }
                    HostArchetype.NOIR_DETECTIVE -> {
                        strokePaint.color = 0xFFD97706.toInt()
                        strokePaint.strokeWidth = 4f * scale
                        canvas.drawLine(rx, ry - 26f * scale, rx, ry + 26f * scale, strokePaint)
                        canvas.drawCircle(rx, ry - 28f * scale, 7f * scale, strokePaint)
                    }
                    HostArchetype.PHARAOH_ANUBIS -> {
                        strokePaint.color = 0xFFF59E0B.toInt()
                        strokePaint.strokeWidth = 4f * scale
                        canvas.drawLine(rx, ry - 10f * scale, rx, ry + 26f * scale, strokePaint)
                        canvas.drawLine(rx - 14f * scale, ry + 2f * scale, rx + 14f * scale, ry + 2f * scale, strokePaint)
                        canvas.drawCircle(rx, ry - 19f * scale, 9f * scale, strokePaint)
                    }
                    HostArchetype.STREET_ALIEN -> {
                        fillPaint.color = 0xFF22D3EE.toInt()
                        canvas.drawRoundRect(rx - 16f * scale, ry - 8f * scale, rx + 18f * scale, ry + 6f * scale, 5f * scale, 5f * scale, fillPaint)
                        fillPaint.color = 0xFFEF4444.toInt()
                        canvas.drawCircle(rx + 20f * scale, ry - 1f * scale, 5f * scale, fillPaint)
                    }
                    HostArchetype.DONUT_MAN -> {
                        // Twirling golden baker's rolling pin with red/accent handles + bursting sprinkle sparks
                        strokePaint.color = 0xFF000000.toInt()
                        strokePaint.strokeWidth = 8.5f * scale
                        canvas.drawLine(rx - 30f * scale, ry, rx + 30f * scale, ry, strokePaint)
                        strokePaint.color = donutGlazeBaseColor(theme)
                        strokePaint.strokeWidth = 5f * scale
                        canvas.drawLine(rx - 30f * scale, ry, rx + 30f * scale, ry, strokePaint)

                        tempRect.set(rx - 18f * scale, ry - 9f * scale, rx + 18f * scale, ry + 9f * scale)
                        fillPaint.color = 0xFFE5A952.toInt()
                        canvas.drawRoundRect(tempRect, 4.5f * scale, 4.5f * scale, fillPaint)
                        fillPaint.color = 0xFFFEF08A.toInt()
                        canvas.drawRoundRect(rx - 15f * scale, ry - 6f * scale, rx + 15f * scale, ry - 2f * scale, 2f * scale, 2f * scale, fillPaint)
                        strokePaint.color = 0xFF000000.toInt()
                        strokePaint.strokeWidth = 3f * scale
                        canvas.drawRoundRect(tempRect, 4.5f * scale, 4.5f * scale, strokePaint)

                        // Bursting sprinkle particles orbiting the spinning rolling pin (zero allocations)
                        for (i in 0 until 6) {
                            val ang = i * (PI.toFloat() / 3f)
                            val dist = 26f * scale
                            partX[i] = rx + cos(ang) * dist
                            partY[i] = ry + sin(ang) * dist
                            fillPaint.color = donutSprinkleColors[i % donutSprinkleColors.size]
                            canvas.drawCircle(partX[i], partY[i], 3.2f * scale, fillPaint)
                        }
                    }
                }
                canvas.restore()
            }
            HostAction.JUDGE_ZERO, HostAction.JUDGE_TEN -> {
                // Enlarged readable judge paddle offset cleanly to the right side of torso/head
                rx = cx + torsoW * 0.64f
                ry = headCy + headR * 0.22f
                val isTen = action == HostAction.JUDGE_TEN
                fillPaint.color = if (isTen) 0xFF22C55E.toInt() else 0xFFEF4444.toInt()
                tempRect.set(rx - 34f * scale, ry - 48f * scale, rx + 34f * scale, ry - 6f * scale)
                canvas.drawRoundRect(tempRect, 9f * scale, 9f * scale, fillPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 4.2f * scale
                canvas.drawRoundRect(tempRect, 9f * scale, 9f * scale, strokePaint)
                strokePaint.color = 0xFFFFFFFF.toInt()
                strokePaint.strokeWidth = 1.8f * scale
                canvas.drawRoundRect(tempRect, 9f * scale, 9f * scale, strokePaint)
                labelPaint.color = 0xFFFFFFFF.toInt()
                labelPaint.textSize = 22.5f * scale
                canvas.drawText(if (isTen) "10/10" else "0/10", tempRect.centerX(), tempRect.centerY() + 8f * scale, labelPaint)
            }
            HostAction.CAMERA_FLASH -> {
                rx = cx + torsoW * 0.56f
                ry = torsoTopY + 12f * scale
                fillPaint.color = 0xFF1E293B.toInt()
                canvas.drawRoundRect(rx - 18f * scale, ry - 12f * scale, rx + 18f * scale, ry + 12f * scale, 5f * scale, 5f * scale, fillPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 2.4f * scale
                canvas.drawRoundRect(rx - 18f * scale, ry - 12f * scale, rx + 18f * scale, ry + 12f * scale, 5f * scale, 5f * scale, strokePaint)
                fillPaint.color = 0xFF38BDF8.toInt()
                canvas.drawCircle(rx, ry, 7f * scale, fillPaint)
                if (sin(t * 10.0) > 0.35) {
                    fillPaint.color = 0xCCFFFFFF.toInt()
                    canvas.drawCircle(rx - 12f * scale, ry - 12f * scale, 14f * scale, fillPaint)
                }
            }
            HostAction.SLOW_CLAP -> {
                val minGap = (handR * 1.15f + 8f * scale)
                val clapGap = minGap + pulse * 14f * scale
                lx = cx - clapGap
                ly = torsoTopY + 32f * scale
                rx = cx + clapGap
                ry = torsoTopY + 32f * scale
                if (pulse < 0.25f) {
                    strokePaint.color = theme.accentColor
                    strokePaint.strokeWidth = 2.6f * scale
                    canvas.drawCircle(cx, ly, 20f * scale, strokePaint)
                }
            }
            HostAction.BRAIN_EXIT -> {
                rx = cx + headR * 0.98f
                ry = headCy - headR * 0.80f - pulse * 6f * scale
                fillPaint.color = 0xFFF472B6.toInt()
                canvas.drawOval(rx - 14f * scale, ry - 10f * scale, rx + 14f * scale, ry + 10f * scale, fillPaint)
                strokePaint.color = 0xFFF8FAFC.toInt()
                strokePaint.strokeWidth = 2f * scale
                canvas.drawLine(cx + headR * 0.4f, headCy - headR * 0.55f, rx - 14f * scale, ry + 6f * scale, strokePaint)
            }
            HostAction.RIP_TOMBSTONE -> {
                // Enlarged tombstone offset to lower-right side, zero mouth overlap
                rx = cx + torsoW * 0.62f
                ry = torsoTopY + 22f * scale
                tempRect.set(rx - 24f * scale, ry - 34f * scale, rx + 24f * scale, ry + 16f * scale)
                fillPaint.color = 0xFF64748B.toInt()
                canvas.drawRoundRect(tempRect, 14f * scale, 14f * scale, fillPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 3.2f * scale
                canvas.drawRoundRect(tempRect, 14f * scale, 14f * scale, strokePaint)
                labelPaint.color = 0xFFFFFFFF.toInt()
                labelPaint.textSize = 18.5f * scale
                canvas.drawText("RIP", tempRect.centerX(), tempRect.centerY() + 5f * scale, labelPaint)
            }
            HostAction.ALARM_SIREN -> {
                rx = cx + torsoW * 0.60f
                ry = headCy - headR * 0.30f
                val flashRed = sin(t * 14.0) > 0.0
                fillPaint.color = if (flashRed) 0xFFEF4444.toInt() else 0xFF991B1B.toInt()
                canvas.drawRoundRect(rx - 13f * scale, ry - 18f * scale, rx + 13f * scale, ry + 2f * scale, 8f * scale, 8f * scale, fillPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 2.4f * scale
                canvas.drawRoundRect(rx - 13f * scale, ry - 18f * scale, rx + 13f * scale, ry + 2f * scale, 8f * scale, 8f * scale, strokePaint)
                if (flashRed) {
                    strokePaint.color = 0xFFFCA5A5.toInt()
                    strokePaint.strokeWidth = 2.5f * scale
                    canvas.drawLine(rx - 20f * scale, ry - 20f * scale, rx - 28f * scale, ry - 26f * scale, strokePaint)
                    canvas.drawLine(rx + 20f * scale, ry - 20f * scale, rx + 28f * scale, ry - 26f * scale, strokePaint)
                }
            }
            HostAction.NOTEPAD_WRITE -> {
                lx = cx - torsoW * 0.48f
                ly = torsoTopY + 30f * scale
                rx = cx + torsoW * 0.42f + sin(t * 12.0).toFloat() * 5f * scale
                ry = torsoTopY + 26f * scale
                fillPaint.color = 0xFFF8FAFC.toInt()
                canvas.drawRoundRect(lx - 17f * scale, ly - 20f * scale, lx + 17f * scale, ly + 12f * scale, 4f * scale, 4f * scale, fillPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 2.2f * scale
                canvas.drawRoundRect(lx - 17f * scale, ly - 20f * scale, lx + 17f * scale, ly + 12f * scale, 4f * scale, 4f * scale, strokePaint)
                strokePaint.color = theme.accentColor
                strokePaint.strokeWidth = 3.2f * scale
                canvas.drawLine(rx, ry, rx - 14f * scale, ry + 8f * scale, strokePaint)
            }
        }

        // Enforce strict minimum horizontal separation so left & right hands never collide
        if (abs(ly - ry) < handR * 2.0f && abs(rx - lx) < handR * 2.15f) {
            val midX = (lx + rx) * 0.5f
            val halfSep = handR * 1.12f
            lx = midX - halfSep
            rx = midX + halfSep
        }

        // Draw connected Bezier arm sleeves from torso shoulders to left & right hands
        val shoulderY = torsoTopY + 18f * scale
        drawConnectedArmSleeve(
            canvas = canvas,
            shoulderX = cx - torsoW * 0.42f,
            shoulderY = shoulderY,
            handX = lx,
            handY = ly,
            isLeft = true,
            armThickness = handR * 1.15f,
            scale = scale,
            state = state
        )
        drawConnectedArmSleeve(
            canvas = canvas,
            shoulderX = cx + torsoW * 0.42f,
            shoulderY = shoulderY,
            handX = rx,
            handY = ry,
            isLeft = false,
            armThickness = handR * 1.15f,
            scale = scale,
            state = state
        )

        // Draw archetype-matched cel-shaded left & right hands
        drawArchetypeHand(canvas, lx, ly, handR, scale, state.archetype, theme.accentColor)
        drawArchetypeHand(canvas, rx, ry, handR, scale, state.archetype, theme.accentColor)
    }

    private fun armColorFor(archetype: HostArchetype, theme: HostTheme): Int = when (archetype) {
        HostArchetype.REAPER_ILLUMINATI -> 0xFF283548.toInt()
        HostArchetype.CYBER_MECH -> 0xFF3B4D66.toInt()
        HostArchetype.NOIR_DETECTIVE -> 0xFF574B41.toInt()
        HostArchetype.PHARAOH_ANUBIS -> 0xFF2B3552.toInt()
        HostArchetype.STREET_ALIEN -> 0xFF1E3A5F.toInt()
        HostArchetype.DONUT_MAN -> donutGlazeBaseColor(theme)
    }

    private fun drawConnectedArmSleeve(
        canvas: Canvas,
        shoulderX: Float,
        shoulderY: Float,
        handX: Float,
        handY: Float,
        isLeft: Boolean,
        armThickness: Float,
        scale: Float,
        state: HostFrameState
    ) {
        val dir = if (isLeft) -1f else 1f
        val ctrlX = (shoulderX + handX) * 0.5f + dir * 16f * scale
        val ctrlY = maxOf(shoulderY, handY) + 12f * scale
        armPath.reset()
        armPath.moveTo(shoulderX, shoulderY)
        armPath.quadTo(ctrlX, ctrlY, handX, handY)

        // Bold outer comic ink outline
        armPaint.color = 0xFF000000.toInt()
        armPaint.strokeWidth = armThickness + 6.5f * scale
        canvas.drawPath(armPath, armPaint)

        // Contrasting cel-shaded sleeve body (always distinct from dark torso jacket/robe)
        armPaint.color = armColorFor(state.archetype, state.theme)
        armPaint.strokeWidth = armThickness
        canvas.drawPath(armPath, armPaint)

        // Subtle accent cuff ring right at wrist so gloves always visually attach to sleeves
        fillPaint.color = state.theme.accentColor
        canvas.drawCircle(handX, handY, (armThickness * 0.62f).coerceAtLeast(3.5f * scale), fillPaint)
    }

    private fun handColorFor(archetype: HostArchetype): Int = when (archetype) {
        HostArchetype.REAPER_ILLUMINATI -> 0xFFF8FAFC.toInt()
        HostArchetype.CYBER_MECH -> 0xFF475569.toInt()
        HostArchetype.NOIR_DETECTIVE -> 0xFF2B313D.toInt()
        HostArchetype.PHARAOH_ANUBIS -> 0xFFF59E0B.toInt()
        HostArchetype.STREET_ALIEN -> 0xFF4ADE80.toInt()
        HostArchetype.DONUT_MAN -> 0xFFF8FAFC.toInt()
    }

    private fun drawArchetypeHand(
        canvas: Canvas,
        hx: Float,
        hy: Float,
        r: Float,
        scale: Float,
        archetype: HostArchetype,
        accentColor: Int
    ) {
        fillPaint.color = handColorFor(archetype)
        when (archetype) {
            HostArchetype.REAPER_ILLUMINATI -> {
                canvas.drawCircle(hx, hy, r * 0.90f, fillPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 3.2f * scale
                canvas.drawCircle(hx, hy, r * 0.90f, strokePaint)
                strokePaint.strokeWidth = 1.8f * scale
                canvas.drawLine(hx - r * 0.35f, hy - r * 0.4f, hx - r * 0.35f, hy + r * 0.4f, strokePaint)
                canvas.drawLine(hx + r * 0.35f, hy - r * 0.4f, hx + r * 0.35f, hy + r * 0.4f, strokePaint)
            }
            HostArchetype.CYBER_MECH -> {
                tempRect.set(hx - r * 0.96f, hy - r * 0.96f, hx + r * 0.96f, hy + r * 0.96f)
                canvas.drawRoundRect(tempRect, 4f * scale, 4f * scale, fillPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 3.2f * scale
                canvas.drawRoundRect(tempRect, 4f * scale, 4f * scale, strokePaint)
                strokePaint.color = accentColor
                strokePaint.strokeWidth = 1.6f * scale
                canvas.drawRoundRect(tempRect, 4f * scale, 4f * scale, strokePaint)
            }
            HostArchetype.NOIR_DETECTIVE -> {
                canvas.drawCircle(hx, hy, r * 0.92f, fillPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 3.2f * scale
                canvas.drawCircle(hx, hy, r * 0.92f, strokePaint)
            }
            HostArchetype.PHARAOH_ANUBIS -> {
                canvas.drawCircle(hx, hy, r * 0.90f, fillPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 3.2f * scale
                canvas.drawCircle(hx, hy, r * 0.90f, strokePaint)
            }
            HostArchetype.STREET_ALIEN -> {
                canvas.drawOval(hx - r * 0.94f, hy - r * 0.78f, hx + r * 0.94f, hy + r * 0.78f, fillPaint)
                canvas.drawOval(hx - r * 0.75f, hy - r * 1.25f, hx - r * 0.35f, hy - r * 0.45f, fillPaint)
                canvas.drawOval(hx - r * 0.20f, hy - r * 1.38f, hx + r * 0.20f, hy - r * 0.50f, fillPaint)
                canvas.drawOval(hx + r * 0.35f, hy - r * 1.25f, hx + r * 0.75f, hy - r * 0.45f, fillPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 3.2f * scale
                canvas.drawOval(hx - r * 0.94f, hy - r * 0.78f, hx + r * 0.94f, hy + r * 0.78f, strokePaint)
            }
            HostArchetype.DONUT_MAN -> {
                // Classic bold-outlined white cartoon gloved hand with subtle cuff & glove darts
                tempRect.set(hx - r * 0.98f, hy - r * 0.88f, hx + r * 0.98f, hy + r * 0.88f)
                canvas.drawRoundRect(tempRect, r * 0.65f, r * 0.65f, fillPaint)
                shadowPaint.color = 0xFFCBD5E1.toInt()
                canvas.drawArc(tempRect, 15f, 150f, false, shadowPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 3.6f * scale
                canvas.drawRoundRect(tempRect, r * 0.65f, r * 0.65f, strokePaint)
                strokePaint.strokeWidth = 1.9f * scale
                canvas.drawLine(hx - r * 0.32f, hy - r * 0.42f, hx - r * 0.26f, hy + r * 0.08f, strokePaint)
                canvas.drawLine(hx, hy - r * 0.48f, hx, hy + r * 0.08f, strokePaint)
                canvas.drawLine(hx + r * 0.32f, hy - r * 0.42f, hx + r * 0.26f, hy + r * 0.08f, strokePaint)
            }
        }
    }

    private fun donutGlazeBaseColor(theme: HostTheme): Int = when (theme) {
        HostTheme.SIGNATURE -> 0xFFF472B6.toInt()
        HostTheme.CYBER_NEON -> 0xFF22D3EE.toInt()
        HostTheme.CRIMSON_EMBER -> 0xFFEF4444.toInt()
        HostTheme.ROYAL_GOLD -> 0xFFF59E0B.toInt()
        HostTheme.TOXIC_ACID -> 0xFF84CC16.toInt()
        HostTheme.FROST_NOIR -> 0xFF5C3A21.toInt()
    }

    private fun donutGlazeShadowColor(theme: HostTheme): Int = when (theme) {
        HostTheme.SIGNATURE -> 0xFFDB2777.toInt()
        HostTheme.CYBER_NEON -> 0xFF0891B2.toInt()
        HostTheme.CRIMSON_EMBER -> 0xFFB91C1C.toInt()
        HostTheme.ROYAL_GOLD -> 0xFFB45309.toInt()
        HostTheme.TOXIC_ACID -> 0xFF4D7C0F.toInt()
        HostTheme.FROST_NOIR -> 0xFF3E2412.toInt()
    }

    private fun donutGlazeHighlightColor(theme: HostTheme): Int = when (theme) {
        HostTheme.FROST_NOIR -> 0xAA93C5FD.toInt()
        else -> 0xCCFDF2F8.toInt()
    }

    private fun applyAlpha(color: Int, alphaFraction: Float): Int {
        val baseA = (color ushr 24) and 0xFF
        val a = ((if (baseA == 0) 255 else baseA) * alphaFraction.coerceIn(0f, 1f)).toInt().coerceIn(0, 255)
        return (a shl 24) or (color and 0x00FFFFFF)
    }
}
