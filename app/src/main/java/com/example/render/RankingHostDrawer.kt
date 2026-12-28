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
 * All Paint, Path, RectF, Shader, and particle arrays are allocated once per drawer instance.
 */
class RankingHostDrawer(
    private val displayBoldTypeface: Typeface = Typeface.DEFAULT_BOLD
) {

    private val frameState = HostFrameState()

    // Preallocated paints
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val detailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val propPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val vignettePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = displayBoldTypeface
        textAlign = Paint.Align.CENTER
    }

    // Preallocated geometry containers
    private val stageRect = RectF()
    private val innerStageRect = RectF()
    private val tempRect = RectF()
    private val eqRect = RectF()
    private val headPath = Path()
    private val bodyPath = Path()
    private val detailPath = Path()
    private val accessoryPath = Path()
    private val propPath = Path()

    // Preallocated particle offsets (12 particles max)
    private val partX = FloatArray(12)
    private val partY = FloatArray(12)

    // Cached episode choreography
    private var cachedChoreoKey: String = ""
    private var cachedEpisode: EpisodeChoreography? = null

    // Cached shaders (regenerated only when bounds or theme change)
    private var cachedStageGlowKey: String = ""
    private var cachedStageGlowShader: RadialGradient? = null
    private var cachedVignetteKey: String = ""
    private var cachedVignetteShader: RadialGradient? = null
    private var cachedBackdropGradKey: String = ""
    private var cachedBackdropShader: LinearGradient? = null

    fun resolveEpisode(project: RhymeProject, slots: List<RankingSlot>): EpisodeChoreography {
        val sb = StringBuilder(96)
        sb.append(project.id).append('|')
            .append(project.rankingTitleLine1).append('|')
            .append(project.rankingTitleLine2).append('|')
            .append(project.rankingOrder.name).append('|')
            .append(project.rankingFlashMs).append('|')
            .append(project.rankingCommentaryStyle.name).append('|')
            .append(project.hostTheme?.name ?: "AUTO").append('|')
            .append(project.hostStage?.name ?: "AUTO").append('|')
            .append(slots.size)
        for (i in slots.indices) {
            val it = slots[i].item
            sb.append('|').append(it.id)
                .append(':').append(it.rank)
                .append(':').append(it.impactFx.name)
                .append(':').append(it.mascotAction?.name ?: "A")
                .append(':').append(it.mascotActionPunchline?.name ?: "A")
                .append(':').append(it.mascotAccessory?.name ?: "A")
                .append(':').append(it.highlightBeatSec)
                .append(':').append(it.label.hashCode())
                .append(':').append(it.commentary.hashCode())
        }
        val key = sb.toString()
        val existing = cachedEpisode
        if (existing != null && cachedChoreoKey == key) {
            return existing
        }
        val planned = RankingHostChoreographer.planEpisode(project, slots)
        cachedChoreoKey = key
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
        relativeTimeMs: Long
    ) {
        if (!project.heavyEditPolish) return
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

        val cx = width * 0.5f
        val cy = headerBottom + (height - headerBottom) * 0.5f
        val radius = maxOf(width.toFloat(), height - headerBottom) * 0.68f
        val theme = episode.theme
        val vKey = "${width}_${height}_${headerBottom.toInt()}_${theme.name}"
        if (cachedVignetteShader == null || cachedVignetteKey != vKey) {
            cachedVignetteKey = vKey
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
        vignettePaint.alpha = (210 + (cam.vignettePulse * 45f).toInt()).coerceIn(0, 255)
        canvas.drawRect(0f, headerBottom, width.toFloat(), height.toFloat(), vignettePaint)
        vignettePaint.shader = null
        vignettePaint.alpha = 255

        if (cam.vignettePulse > 0.01f) {
            strokePaint.shader = null
            strokePaint.color = applyAlpha(theme.accentColor, cam.vignettePulse * 0.42f)
            strokePaint.strokeWidth = (6f + 6f * cam.vignettePulse) * (width / 1080f)
            canvas.drawRect(0f, headerBottom, width.toFloat(), height.toFloat(), strokePaint)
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
        if (!project.hostMascotEnabled) return
        val episode = resolveEpisode(project, slots)
        RankingHostChoreographer.evaluateFrameInto(project, slots, episode, relativeTimeMs, frameState)
        if (!frameState.visible) return

        val scale = width / 1080f
        // Bottom-left safe zone (~22% width, ~22% above bottom edge)
        val stageW = width * 0.222f
        val stageH = stageW * 1.08f
        val stageLeft = width * 0.030f
        val stageBottom = height * 0.775f
        val stageTop = stageBottom - stageH
        stageRect.set(stageLeft, stageTop, stageLeft + stageW, stageBottom)

        val cx = stageRect.centerX()
        val cy = stageRect.centerY()

        // Entry stunt transform
        val invEntry = 1f - frameState.entryProgress
        var entryTx = 0f
        var entryTy = 0f
        var entryScale = 1f
        var entryRot = 0f
        when (frameState.entryStunt) {
            HostEntryStunt.PEEK_UP -> {
                entryTy = invEntry * stageH * 0.55f
            }
            HostEntryStunt.SLIDE_LEFT -> {
                entryTx = -invEntry * stageW * 0.75f
            }
            HostEntryStunt.POP_SPRING -> {
                val spring = if (frameState.entryProgress < 0.75f) {
                    (frameState.entryProgress / 0.75f) * 1.08f
                } else {
                    1.08f - ((frameState.entryProgress - 0.75f) / 0.25f) * 0.08f
                }
                entryScale = spring.coerceIn(0.25f, 1.12f)
            }
            HostEntryStunt.SWOOP_TILT -> {
                entryTy = invEntry * stageH * 0.35f
                entryRot = -invEntry * 14f
            }
        }

        // Posture tilt & zoom
        var postureScale = 1f
        var postureRot = 0f
        when (frameState.posture) {
            HostPosture.NORMAL -> Unit
            HostPosture.LEAN_IN -> postureScale = 1.06f
            HostPosture.DUTCH_TILT -> postureRot = if (frameState.slotIndex % 2 == 0) -3.5f else 3.5f
        }

        // Subtle 2.5D parallax shifts
        val pX = sin(frameState.timeSec.toDouble() * 1.3 + frameState.slotIndex).toFloat() * 4f * scale
        val pY = frameState.breathOffsetNorm * 3.5f * scale

        canvas.save()
        canvas.translate(cx + entryTx, cy + entryTy)
        canvas.rotate(entryRot + postureRot)
        canvas.scale(entryScale * postureScale, entryScale * postureScale)
        canvas.translate(-cx, -cy)

        // 1. Draw 2.5D Stage Diorama (background layer)
        drawStageBackdrop(canvas, stageRect, scale, frameState, pX * 0.4f, pY * 0.3f)

        // Clip mascot interior cleanly inside stage bounds (with tiny upper headroom for tall ears/hats)
        canvas.save()
        tempRect.set(
            stageRect.left - 18f * scale,
            stageRect.top - 34f * scale,
            stageRect.right + 28f * scale,
            stageRect.bottom + 6f * scale
        )
        canvas.clipRect(tempRect)

        val charCenterX = stageRect.centerX() + pX * 0.6f
        val charAnchorY = stageRect.bottom - 14f * scale
        val headR = stageW * 0.23f
        val torsoW = stageW * 0.56f
        val torsoH = stageH * 0.40f
        val bounce = frameState.bounceScale

        // Apply speaking bounce cleanly around feet/bust anchor
        canvas.save()
        canvas.translate(charCenterX, charAnchorY)
        canvas.scale(bounce, bounce)
        canvas.translate(-charCenterX, -charAnchorY)

        val torsoTopY = charAnchorY - torsoH + pY * 0.5f
        val headCy = torsoTopY - headR * 0.78f + pY * 0.8f

        // 2. Draw Archetype Torso + Chest Emblem
        drawArchetypeTorso(
            canvas = canvas,
            cx = charCenterX,
            topY = torsoTopY,
            bottomY = charAnchorY + 8f * scale,
            torsoW = torsoW,
            scale = scale,
            state = frameState
        )

        // 3. Draw Archetype Head, Facial Features & Real-time Lip-Sync Mouth/Jaw/LEDs
        drawArchetypeHead(
            canvas = canvas,
            cx = charCenterX + pX * 0.35f,
            cy = headCy,
            r = headR,
            scale = scale,
            state = frameState
        )

        // 4. Draw Procedural Accessory Overlay matched to archetype head geometry
        drawAccessoryOverlay(
            canvas = canvas,
            cx = charCenterX + pX * 0.35f,
            cy = headCy,
            r = headR,
            scale = scale,
            state = frameState
        )

        // 5. Foreground 2.5D Action Hands & Vector Props + Particle Effects
        drawActionHandsAndProps(
            canvas = canvas,
            cx = charCenterX + pX * 0.9f,
            torsoTopY = torsoTopY,
            headCy = headCy,
            headR = headR,
            torsoW = torsoW,
            scale = scale,
            state = frameState
        )

        canvas.restore() // speaking bounce
        canvas.restore() // clip

        // 6. Stage foreground rim (desk ledge for STUDIO_DESK, monitor frame for CRT, panel border for COMIC)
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
        val bgKey = "${bounds.width().toInt()}_${bounds.height().toInt()}_${theme.name}"
        if (cachedBackdropShader == null || cachedBackdropGradKey != bgKey) {
            cachedBackdropGradKey = bgKey
            cachedBackdropShader = LinearGradient(
                bounds.left, bounds.top, bounds.left, bounds.bottom,
                applyAlpha(theme.primaryColor, 0.92f),
                0xE605070B.toInt(),
                Shader.TileMode.CLAMP
            )
        }
        val glowKey = "${bounds.width().toInt()}_${theme.name}"
        if (cachedStageGlowShader == null || cachedStageGlowKey != glowKey) {
            cachedStageGlowKey = glowKey
            cachedStageGlowShader = RadialGradient(
                bounds.centerX(), bounds.centerY(), bounds.width() * 0.65f,
                intArrayOf(applyAlpha(theme.accentColor, 0.32f), 0x00000000),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
        }

        when (state.stage) {
            HostStage.PORTAL_VORTEX -> {
                val r = bounds.width() * 0.48f
                val cx = bounds.centerX() + pX
                val cy = bounds.centerY() + 6f * scale + pY
                glowPaint.shader = cachedStageGlowShader
                canvas.drawCircle(cx, cy, r * 1.15f, glowPaint)
                glowPaint.shader = null

                fillPaint.color = 0xCC090D14.toInt()
                canvas.drawCircle(cx, cy, r * 0.88f, fillPaint)

                // Slowly rotating arcane vortex rings
                canvas.save()
                canvas.rotate(state.timeSec * 38f, cx, cy)
                strokePaint.color = theme.accentColor
                strokePaint.strokeWidth = 3.2f * scale
                canvas.drawCircle(cx, cy, r * 0.88f, strokePaint)
                for (i in 0 until 6) {
                    val ang = (i * 60f) * (PI.toFloat() / 180f)
                    val x1 = cx + cos(ang) * r * 0.72f
                    val y1 = cy + sin(ang) * r * 0.72f
                    val x2 = cx + cos(ang) * r * 0.94f
                    val y2 = cy + sin(ang) * r * 0.94f
                    canvas.drawLine(x1, y1, x2, y2, strokePaint)
                }
                canvas.restore()

                canvas.save()
                canvas.rotate(-state.timeSec * 52f, cx, cy)
                strokePaint.color = theme.trimColor
                strokePaint.strokeWidth = 2f * scale
                tempRect.set(cx - r * 0.68f, cy - r * 0.68f, cx + r * 0.68f, cy + r * 0.68f)
                canvas.drawArc(tempRect, 0f, 110f, false, strokePaint)
                canvas.drawArc(tempRect, 180f, 110f, false, strokePaint)
                canvas.restore()
            }
            HostStage.STUDIO_DESK -> {
                fillPaint.shader = cachedBackdropShader
                canvas.drawRoundRect(bounds, 20f * scale, 20f * scale, fillPaint)
                fillPaint.shader = null
                // Live TTS-reactive EQ bars behind host
                val eqCount = 6
                val barW = (bounds.width() - 36f * scale) / (eqCount * 1.6f)
                val baseLineY = bounds.bottom - 52f * scale
                for (i in 0 until eqCount) {
                    val bx = bounds.left + 18f * scale + i * barW * 1.6f
                    val wave = 0.25f + 0.75f * abs(sin(state.timeSec * 6.5 + i * 0.9)).toFloat()
                    val hFrac = (0.18f + state.mouthOpenness * 0.85f * wave).coerceIn(0.12f, 1f)
                    val bh = 58f * scale * hFrac
                    eqRect.set(bx, baseLineY - bh, bx + barW, baseLineY)
                    detailPaint.color = applyAlpha(theme.accentColor, 0.45f)
                    canvas.drawRoundRect(eqRect, 3f * scale, 3f * scale, detailPaint)
                }
            }
            HostStage.CRT_MONITOR -> {
                fillPaint.shader = cachedBackdropShader
                innerStageRect.set(bounds.left + 6f * scale, bounds.top + 6f * scale, bounds.right - 6f * scale, bounds.bottom - 6f * scale)
                canvas.drawRoundRect(innerStageRect, 18f * scale, 18f * scale, fillPaint)
                fillPaint.shader = null

                // Subtle CRT scanlines
                strokePaint.color = applyAlpha(theme.accentColor, 0.14f)
                strokePaint.strokeWidth = 1.4f * scale
                var y = innerStageRect.top + 10f * scale
                while (y < innerStageRect.bottom - 8f * scale) {
                    canvas.drawLine(innerStageRect.left + 8f * scale, y, innerStageRect.right - 8f * scale, y, strokePaint)
                    y += 8f * scale
                }
            }
            HostStage.COMIC_PANEL -> {
                canvas.save()
                canvas.rotate(-3.2f, bounds.centerX(), bounds.centerY())
                // Comic drop shadow
                fillPaint.color = 0xAA000000.toInt()
                tempRect.set(bounds.left + 7f * scale, bounds.top + 7f * scale, bounds.right + 7f * scale, bounds.bottom + 7f * scale)
                canvas.drawRect(tempRect, fillPaint)

                fillPaint.shader = cachedBackdropShader
                canvas.drawRect(bounds, fillPaint)
                fillPaint.shader = null

                // Halftone corner dots
                detailPaint.color = applyAlpha(theme.accentColor, 0.30f)
                for (rIdx in 0 until 3) {
                    for (cIdx in 0 until 3) {
                        val dotR = (4.2f - rIdx * 0.8f) * scale
                        canvas.drawCircle(
                            bounds.left + (14f + cIdx * 12f) * scale,
                            bounds.top + (14f + rIdx * 12f) * scale,
                            dotR,
                            detailPaint
                        )
                    }
                }
                canvas.restore()
            }
            HostStage.SHADOW_FLOATING -> {
                glowPaint.shader = cachedStageGlowShader
                canvas.drawCircle(bounds.centerX(), bounds.centerY() - 8f * scale, bounds.width() * 0.48f, glowPaint)
                glowPaint.shader = null

                fillPaint.color = 0xCC06080D.toInt()
                tempRect.set(
                    bounds.left + bounds.width() * 0.14f,
                    bounds.bottom - 26f * scale,
                    bounds.right - bounds.width() * 0.14f,
                    bounds.bottom - 2f * scale
                )
                canvas.drawOval(tempRect, fillPaint)
                strokePaint.color = applyAlpha(theme.accentColor, 0.72f)
                strokePaint.strokeWidth = 2.5f * scale
                canvas.drawArc(tempRect, 15f, 150f, false, strokePaint)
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
                // 2.5D podcast desk ledge + mini condenser mic
                tempRect.set(bounds.left, bounds.bottom - 30f * scale, bounds.right, bounds.bottom)
                fillPaint.color = 0xFF181E2B.toInt()
                canvas.drawRoundRect(tempRect, 10f * scale, 10f * scale, fillPaint)
                strokePaint.color = theme.accentColor
                strokePaint.strokeWidth = 2.4f * scale
                canvas.drawLine(tempRect.left + 8f * scale, tempRect.top, tempRect.right - 8f * scale, tempRect.top, strokePaint)

                // Mini boom mic on right edge of desk
                val micX = bounds.right - 34f * scale
                val micY = bounds.bottom - 52f * scale
                strokePaint.color = 0xFF94A3B8.toInt()
                strokePaint.strokeWidth = 3f * scale
                canvas.drawLine(bounds.right - 18f * scale, tempRect.top, micX, micY + 12f * scale, strokePaint)
                fillPaint.color = 0xFF334155.toInt()
                canvas.drawRoundRect(micX - 7f * scale, micY - 11f * scale, micX + 7f * scale, micY + 8f * scale, 6f * scale, 6f * scale, fillPaint)
                strokePaint.color = theme.accentColor
                strokePaint.strokeWidth = 1.6f * scale
                canvas.drawRoundRect(micX - 7f * scale, micY - 11f * scale, micX + 7f * scale, micY + 8f * scale, 6f * scale, 6f * scale, strokePaint)
            }
            HostStage.CRT_MONITOR -> {
                strokePaint.color = 0xFF334155.toInt()
                strokePaint.strokeWidth = 6f * scale
                canvas.drawRoundRect(bounds, 20f * scale, 20f * scale, strokePaint)
                strokePaint.color = theme.accentColor
                strokePaint.strokeWidth = 2f * scale
                canvas.drawRoundRect(bounds, 20f * scale, 20f * scale, strokePaint)

                // Blinking REC dot
                val recOn = sin(state.timeSec * 4.5) > -0.2
                fillPaint.color = if (recOn) 0xFFEF4444.toInt() else 0x55EF4444
                canvas.drawCircle(bounds.right - 20f * scale, bounds.top + 18f * scale, 5f * scale, fillPaint)
            }
            HostStage.COMIC_PANEL -> {
                canvas.save()
                canvas.rotate(-3.2f, bounds.centerX(), bounds.centerY())
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 5.5f * scale
                canvas.drawRect(bounds, strokePaint)
                strokePaint.color = theme.accentColor
                strokePaint.strokeWidth = 2f * scale
                canvas.drawRect(bounds, strokePaint)
                canvas.restore()
            }
            HostStage.PORTAL_VORTEX, HostStage.SHADOW_FLOATING -> Unit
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
        val outlineW = 3.2f * scale

        when (state.archetype) {
            HostArchetype.REAPER_ILLUMINATI -> {
                // Dark hooded reaper cloak with wide jagged shoulders
                bodyPath.reset()
                bodyPath.moveTo(cx - halfW * 1.05f, bottomY)
                bodyPath.quadTo(cx - halfW * 0.92f, topY + 12f * scale, cx - halfW * 0.42f, topY)
                bodyPath.lineTo(cx + halfW * 0.42f, topY)
                bodyPath.quadTo(cx + halfW * 0.92f, topY + 12f * scale, cx + halfW * 1.05f, bottomY)
                bodyPath.close()
                fillPaint.color = 0xFF0C0F16.toInt()
                canvas.drawPath(bodyPath, fillPaint)
                strokePaint.color = theme.trimColor
                strokePaint.strokeWidth = outlineW
                canvas.drawPath(bodyPath, strokePaint)

                // Golden Illuminati All-Seeing Eye pyramid chest emblem
                val pyrTop = topY + (bottomY - topY) * 0.25f
                val pyrBot = topY + (bottomY - topY) * 0.72f
                val pyrHalf = torsoW * 0.19f
                detailPath.reset()
                detailPath.moveTo(cx, pyrTop)
                detailPath.lineTo(cx - pyrHalf, pyrBot)
                detailPath.lineTo(cx + pyrHalf, pyrBot)
                detailPath.close()
                fillPaint.color = theme.accentColor
                canvas.drawPath(detailPath, fillPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 2f * scale
                canvas.drawPath(detailPath, strokePaint)
                // Eye inside pyramid
                val eyeY = (pyrTop + pyrBot) * 0.56f
                fillPaint.color = 0xFFFFFFFF.toInt()
                canvas.drawOval(cx - pyrHalf * 0.42f, eyeY - 4.5f * scale, cx + pyrHalf * 0.42f, eyeY + 4.5f * scale, fillPaint)
                fillPaint.color = 0xFF000000.toInt()
                canvas.drawCircle(cx, eyeY, 2.8f * scale, fillPaint)
            }
            HostArchetype.CYBER_MECH -> {
                // Geometric armored chest plate & angular shoulder pauldrons
                bodyPath.reset()
                bodyPath.moveTo(cx - halfW * 0.95f, bottomY)
                bodyPath.lineTo(cx - halfW * 1.10f, topY + 14f * scale)
                bodyPath.lineTo(cx - halfW * 0.45f, topY - 4f * scale)
                bodyPath.lineTo(cx + halfW * 0.45f, topY - 4f * scale)
                bodyPath.lineTo(cx + halfW * 1.10f, topY + 14f * scale)
                bodyPath.lineTo(cx + halfW * 0.95f, bottomY)
                bodyPath.close()
                fillPaint.color = 0xFF1E293B.toInt()
                canvas.drawPath(bodyPath, fillPaint)
                strokePaint.color = theme.accentColor
                strokePaint.strokeWidth = outlineW
                canvas.drawPath(bodyPath, strokePaint)

                // Glowing hexagonal chest core
                val coreY = topY + (bottomY - topY) * 0.44f
                val coreR = torsoW * 0.14f
                glowPaint.color = theme.glowColor
                canvas.drawCircle(cx, coreY, coreR * 1.45f, glowPaint)
                fillPaint.color = theme.accentColor
                canvas.drawCircle(cx, coreY, coreR, fillPaint)
                fillPaint.color = 0xFFFFFFFF.toInt()
                canvas.drawCircle(cx, coreY, coreR * 0.45f, fillPaint)
            }
            HostArchetype.NOIR_DETECTIVE -> {
                // Trench coat + popped collar
                bodyPath.reset()
                bodyPath.moveTo(cx - halfW, bottomY)
                bodyPath.lineTo(cx - halfW * 0.85f, topY + 8f * scale)
                bodyPath.lineTo(cx - halfW * 0.52f, topY - 12f * scale)
                bodyPath.lineTo(cx, topY + 14f * scale)
                bodyPath.lineTo(cx + halfW * 0.52f, topY - 12f * scale)
                bodyPath.lineTo(cx + halfW * 0.85f, topY + 8f * scale)
                bodyPath.lineTo(cx + halfW, bottomY)
                bodyPath.close()
                fillPaint.color = 0xFF2B2520.toInt()
                canvas.drawPath(bodyPath, fillPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = outlineW
                canvas.drawPath(bodyPath, strokePaint)

                // Inner shirt + tie
                detailPath.reset()
                detailPath.moveTo(cx - halfW * 0.25f, topY + 2f * scale)
                detailPath.lineTo(cx + halfW * 0.25f, topY + 2f * scale)
                detailPath.lineTo(cx, topY + 34f * scale)
                detailPath.close()
                fillPaint.color = 0xFFE2E8F0.toInt()
                canvas.drawPath(detailPath, fillPaint)

                // Brass lapel badge
                fillPaint.color = theme.accentColor
                canvas.drawCircle(cx + halfW * 0.42f, topY + 28f * scale, 7f * scale, fillPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 1.8f * scale
                canvas.drawCircle(cx + halfW * 0.42f, topY + 28f * scale, 7f * scale, strokePaint)
            }
            HostArchetype.PHARAOH_ANUBIS -> {
                // Obsidian body + broad beaded gold & theme collar
                bodyPath.reset()
                bodyPath.moveTo(cx - halfW * 0.94f, bottomY)
                bodyPath.lineTo(cx - halfW * 0.82f, topY + 10f * scale)
                bodyPath.lineTo(cx - halfW * 0.36f, topY)
                bodyPath.lineTo(cx + halfW * 0.36f, topY)
                bodyPath.lineTo(cx + halfW * 0.82f, topY + 10f * scale)
                bodyPath.lineTo(cx + halfW * 0.94f, bottomY)
                bodyPath.close()
                fillPaint.color = 0xFF10131C.toInt()
                canvas.drawPath(bodyPath, fillPaint)
                strokePaint.color = theme.trimColor
                strokePaint.strokeWidth = outlineW
                canvas.drawPath(bodyPath, strokePaint)

                // Beaded broad pharaoh collar
                tempRect.set(cx - halfW * 0.65f, topY - 4f * scale, cx + halfW * 0.65f, topY + 42f * scale)
                fillPaint.color = 0xFFF59E0B.toInt()
                canvas.drawArc(tempRect, 0f, 180f, true, fillPaint)
                tempRect.inset(8f * scale, 6f * scale)
                fillPaint.color = theme.accentColor
                canvas.drawArc(tempRect, 0f, 180f, true, fillPaint)
            }
            HostArchetype.STREET_ALIEN -> {
                // Oversized streetwear hoodie + drawstrings + chest patch
                bodyPath.reset()
                bodyPath.moveTo(cx - halfW * 1.04f, bottomY)
                bodyPath.quadTo(cx - halfW * 0.98f, topY + 6f * scale, cx - halfW * 0.48f, topY)
                bodyPath.lineTo(cx + halfW * 0.48f, topY)
                bodyPath.quadTo(cx + halfW * 0.98f, topY + 6f * scale, cx + halfW * 1.04f, bottomY)
                bodyPath.close()
                fillPaint.color = theme.primaryColor
                canvas.drawPath(bodyPath, fillPaint)
                strokePaint.color = theme.accentColor
                strokePaint.strokeWidth = outlineW
                canvas.drawPath(bodyPath, strokePaint)

                // Hoodie drawstrings
                strokePaint.color = 0xFFF8FAFC.toInt()
                strokePaint.strokeWidth = 2.8f * scale
                canvas.drawLine(cx - 10f * scale, topY + 6f * scale, cx - 12f * scale, topY + 34f * scale, strokePaint)
                canvas.drawLine(cx + 10f * scale, topY + 6f * scale, cx + 12f * scale, topY + 34f * scale, strokePaint)
                // Chest emblem dot
                fillPaint.color = theme.accentColor
                canvas.drawCircle(cx + halfW * 0.38f, topY + 28f * scale, 7f * scale, fillPaint)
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

        when (state.archetype) {
            HostArchetype.REAPER_ILLUMINATI -> {
                // Dark hood framing skull
                headPath.reset()
                headPath.moveTo(cx, cy - r * 1.42f)
                headPath.quadTo(cx + r * 1.38f, cy - r * 0.72f, cx + r * 1.24f, cy + r * 1.05f)
                headPath.lineTo(cx - r * 1.24f, cy + r * 1.05f)
                headPath.quadTo(cx - r * 1.38f, cy - r * 0.72f, cx, cy - r * 1.42f)
                headPath.close()
                fillPaint.color = 0xFF0A0D13.toInt()
                canvas.drawPath(headPath, fillPaint)
                strokePaint.color = theme.trimColor
                strokePaint.strokeWidth = 3f * scale
                canvas.drawPath(headPath, strokePaint)

                // Hinged lower jaw dropping by TTS RMS openness
                val jawDrop = open * r * 0.28f
                fillPaint.color = 0xFFE2E8F0.toInt()
                tempRect.set(cx - r * 0.46f, cy + r * 0.30f + jawDrop, cx + r * 0.46f, cy + r * 0.90f + jawDrop)
                canvas.drawRoundRect(tempRect, 8f * scale, 8f * scale, fillPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 2.4f * scale
                canvas.drawRoundRect(tempRect, 8f * scale, 8f * scale, strokePaint)

                // Dark mouth cavity when jaw opens
                if (open > 0.06f) {
                    fillPaint.color = 0xFF05070B.toInt()
                    canvas.drawRect(cx - r * 0.34f, cy + r * 0.36f, cx + r * 0.34f, cy + r * 0.46f + jawDrop * 0.9f, fillPaint)
                }

                // Upper skull cranium
                fillPaint.color = 0xFFF8FAFC.toInt()
                tempRect.set(cx - r * 0.84f, cy - r * 0.84f, cx + r * 0.84f, cy + r * 0.44f)
                canvas.drawRoundRect(tempRect, r * 0.68f, r * 0.68f, fillPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 2.8f * scale
                canvas.drawRoundRect(tempRect, r * 0.68f, r * 0.68f, strokePaint)

                // Teeth ticks
                strokePaint.color = 0xFF0F172A.toInt()
                strokePaint.strokeWidth = 2f * scale
                for (t in -2..2) {
                    val tx = cx + t * r * 0.14f
                    canvas.drawLine(tx, cy + r * 0.30f, tx, cy + r * 0.44f, strokePaint)
                }

                // Glowing eye sockets + floating brows
                val eyeY = cy - r * 0.14f
                val eyeXOff = r * 0.33f
                fillPaint.color = 0xFF0B0E14.toInt()
                canvas.save()
                canvas.scale(1f, eyeScaleY, cx, eyeY)
                canvas.drawCircle(cx - eyeXOff, eyeY, r * 0.21f, fillPaint)
                canvas.drawCircle(cx + eyeXOff, eyeY, r * 0.21f, fillPaint)
                fillPaint.color = if (isLaser) 0xFFEF4444.toInt() else theme.accentColor
                canvas.drawCircle(cx - eyeXOff, eyeY, r * 0.10f, fillPaint)
                canvas.drawCircle(cx + eyeXOff, eyeY, r * 0.10f, fillPaint)
                canvas.restore()

                // Floating expressive brows
                strokePaint.color = theme.accentColor
                strokePaint.strokeWidth = 3.6f * scale
                canvas.drawLine(cx - r * 0.56f, cy - r * 0.46f, cx - r * 0.15f, cy - r * 0.36f, strokePaint)
                canvas.drawLine(cx + r * 0.56f, cy - r * 0.46f, cx + r * 0.15f, cy - r * 0.36f, strokePaint)
            }
            HostArchetype.CYBER_MECH -> {
                // Side antennae
                strokePaint.color = theme.trimColor
                strokePaint.strokeWidth = 3.5f * scale
                canvas.drawLine(cx - r * 0.94f, cy - r * 0.2f, cx - r * 1.10f, cy - r * 1.18f, strokePaint)
                canvas.drawLine(cx + r * 0.94f, cy - r * 0.2f, cx + r * 1.10f, cy - r * 1.18f, strokePaint)
                fillPaint.color = theme.accentColor
                canvas.drawCircle(cx - r * 1.10f, cy - r * 1.20f, 5f * scale, fillPaint)
                canvas.drawCircle(cx + r * 1.10f, cy - r * 1.20f, 5f * scale, fillPaint)

                // Angular robot helmet
                headPath.reset()
                headPath.moveTo(cx - r * 0.68f, cy - r * 0.98f)
                headPath.lineTo(cx + r * 0.68f, cy - r * 0.98f)
                headPath.lineTo(cx + r * 0.98f, cy - r * 0.15f)
                headPath.lineTo(cx + r * 0.72f, cy + r * 0.92f)
                headPath.lineTo(cx - r * 0.72f, cy + r * 0.92f)
                headPath.lineTo(cx - r * 0.98f, cy - r * 0.15f)
                headPath.close()
                fillPaint.color = 0xFF334155.toInt()
                canvas.drawPath(headPath, fillPaint)
                strokePaint.color = theme.accentColor
                strokePaint.strokeWidth = 3f * scale
                canvas.drawPath(headPath, strokePaint)

                // Glowing LED Visor with animated pixel eyes
                tempRect.set(cx - r * 0.74f, cy - r * 0.44f, cx + r * 0.74f, cy + r * 0.04f)
                fillPaint.color = 0xFF060A12.toInt()
                canvas.drawRoundRect(tempRect, 8f * scale, 8f * scale, fillPaint)
                strokePaint.color = theme.accentColor
                strokePaint.strokeWidth = 2f * scale
                canvas.drawRoundRect(tempRect, 8f * scale, 8f * scale, strokePaint)

                val eyeY = tempRect.centerY()
                val pixW = r * 0.20f
                val pixH = r * 0.18f * eyeScaleY
                fillPaint.color = if (isLaser) 0xFFEF4444.toInt() else theme.accentColor
                canvas.drawRect(cx - r * 0.42f - pixW * 0.5f, eyeY - pixH, cx - r * 0.42f + pixW * 0.5f, eyeY + pixH, fillPaint)
                canvas.drawRect(cx + r * 0.42f - pixW * 0.5f, eyeY - pixH, cx + r * 0.42f + pixW * 0.5f, eyeY + pixH, fillPaint)

                // Live 5-bar LED mouth equalizer driven by TTS RMS
                val barCount = 5
                val totalMouthW = r * 0.96f
                val step = totalMouthW / barCount
                val mouthCy = cy + r * 0.48f
                for (b in 0 until barCount) {
                    val distWeight = 1f - (abs(b - 2) * 0.18f)
                    val barH = (3.5f * scale + open * r * 0.42f * distWeight).coerceIn(3f * scale, r * 0.46f)
                    val bx = cx - totalMouthW * 0.5f + b * step + step * 0.16f
                    eqRect.set(bx, mouthCy - barH * 0.5f, bx + step * 0.68f, mouthCy + barH * 0.5f)
                    fillPaint.color = theme.accentColor
                    canvas.drawRoundRect(eqRect, 2f * scale, 2f * scale, fillPaint)
                }
            }
            HostArchetype.NOIR_DETECTIVE -> {
                // Shadowed head silhouette
                fillPaint.color = 0xFF1F242D.toInt()
                canvas.drawCircle(cx, cy + r * 0.04f, r * 0.86f, fillPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 2.8f * scale
                canvas.drawCircle(cx, cy + r * 0.04f, r * 0.86f, strokePaint)

                // Tilted classic fedora hat casting shadow over upper face
                canvas.save()
                canvas.rotate(-7f, cx, cy - r * 0.55f)
                headPath.reset()
                headPath.moveTo(cx - r * 0.72f, cy - r * 0.48f)
                headPath.lineTo(cx - r * 0.46f, cy - r * 1.28f)
                headPath.lineTo(cx + r * 0.46f, cy - r * 1.22f)
                headPath.lineTo(cx + r * 0.72f, cy - r * 0.48f)
                headPath.close()
                fillPaint.color = 0xFF171412.toInt()
                canvas.drawPath(headPath, fillPaint)
                // Hat band
                fillPaint.color = theme.accentColor
                canvas.drawRect(cx - r * 0.66f, cy - r * 0.64f, cx + r * 0.66f, cy - r * 0.48f, fillPaint)
                // Wide brim
                fillPaint.color = 0xFF110F0D.toInt()
                tempRect.set(cx - r * 1.26f, cy - r * 0.54f, cx + r * 1.26f, cy - r * 0.30f)
                canvas.drawOval(tempRect, fillPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 2.5f * scale
                canvas.drawOval(tempRect, strokePaint)
                canvas.restore()

                // Sharp glowing angled spectacles
                val eyeY = cy - r * 0.06f
                fillPaint.color = if (isLaser) 0xFFEF4444.toInt() else theme.accentColor
                canvas.save()
                canvas.scale(1f, eyeScaleY, cx, eyeY)
                detailPath.reset()
                detailPath.moveTo(cx - r * 0.62f, eyeY - r * 0.14f)
                detailPath.lineTo(cx - r * 0.12f, eyeY - r * 0.04f)
                detailPath.lineTo(cx - r * 0.18f, eyeY + r * 0.16f)
                detailPath.lineTo(cx - r * 0.58f, eyeY + r * 0.10f)
                detailPath.close()
                canvas.drawPath(detailPath, fillPaint)
                detailPath.reset()
                detailPath.moveTo(cx + r * 0.62f, eyeY - r * 0.14f)
                detailPath.lineTo(cx + r * 0.12f, eyeY - r * 0.04f)
                detailPath.lineTo(cx + r * 0.18f, eyeY + r * 0.16f)
                detailPath.lineTo(cx + r * 0.58f, eyeY + r * 0.10f)
                detailPath.close()
                canvas.drawPath(detailPath, fillPaint)
                canvas.restore()

                // Animated shadow-ink mouth
                val mouthY = cy + r * 0.44f
                val mouthH = (3.5f * scale + open * r * 0.34f).coerceIn(3f * scale, r * 0.38f)
                fillPaint.color = 0xFF05070B.toInt()
                tempRect.set(cx - r * 0.34f, mouthY - mouthH * 0.45f, cx + r * 0.34f, mouthY + mouthH * 0.55f)
                canvas.drawRoundRect(tempRect, 6f * scale, 6f * scale, fillPaint)
                strokePaint.color = 0xFFF8FAFC.toInt()
                strokePaint.strokeWidth = 2f * scale
                canvas.drawLine(cx - r * 0.28f, mouthY, cx + r * 0.28f, mouthY - (1f - open) * 3f * scale, strokePaint)
            }
            HostArchetype.PHARAOH_ANUBIS -> {
                // Tall sharp jackal ears
                headPath.reset()
                headPath.moveTo(cx - r * 0.56f, cy - r * 0.45f)
                headPath.lineTo(cx - r * 0.78f, cy - r * 1.75f)
                headPath.lineTo(cx - r * 0.18f, cy - r * 0.75f)
                headPath.close()
                fillPaint.color = 0xFF0D1017.toInt()
                canvas.drawPath(headPath, fillPaint)
                strokePaint.color = 0xFFF59E0B.toInt()
                strokePaint.strokeWidth = 2.6f * scale
                canvas.drawPath(headPath, strokePaint)

                headPath.reset()
                headPath.moveTo(cx + r * 0.56f, cy - r * 0.45f)
                headPath.lineTo(cx + r * 0.78f, cy - r * 1.75f)
                headPath.lineTo(cx + r * 0.18f, cy - r * 0.75f)
                headPath.close()
                fillPaint.color = 0xFF0D1017.toInt()
                canvas.drawPath(headPath, fillPaint)
                canvas.drawPath(headPath, strokePaint)

                // Nemes headdress side flaps
                detailPath.reset()
                detailPath.moveTo(cx - r * 0.76f, cy - r * 0.55f)
                detailPath.lineTo(cx - r * 1.18f, cy + r * 0.98f)
                detailPath.lineTo(cx - r * 0.54f, cy + r * 0.98f)
                detailPath.close()
                fillPaint.color = 0xFF172554.toInt()
                canvas.drawPath(detailPath, fillPaint)
                strokePaint.color = 0xFFF59E0B.toInt()
                strokePaint.strokeWidth = 2.4f * scale
                canvas.drawPath(detailPath, strokePaint)

                detailPath.reset()
                detailPath.moveTo(cx + r * 0.76f, cy - r * 0.55f)
                detailPath.lineTo(cx + r * 1.18f, cy + r * 0.98f)
                detailPath.lineTo(cx + r * 0.54f, cy + r * 0.98f)
                detailPath.close()
                canvas.drawPath(detailPath, fillPaint)
                canvas.drawPath(detailPath, strokePaint)

                // Hinged stylized mask jaw
                val jawDrop = open * r * 0.25f
                fillPaint.color = 0xFF1E293B.toInt()
                tempRect.set(cx - r * 0.36f, cy + r * 0.30f + jawDrop, cx + r * 0.36f, cy + r * 0.94f + jawDrop)
                canvas.drawRoundRect(tempRect, 6f * scale, 6f * scale, fillPaint)
                strokePaint.color = 0xFFF59E0B.toInt()
                strokePaint.strokeWidth = 2.2f * scale
                canvas.drawRoundRect(tempRect, 6f * scale, 6f * scale, strokePaint)
                if (open > 0.06f) {
                    fillPaint.color = 0xFF04060A.toInt()
                    canvas.drawRect(cx - r * 0.26f, cy + r * 0.36f, cx + r * 0.26f, cy + r * 0.44f + jawDrop * 0.9f, fillPaint)
                }

                // Obsidian mask head
                headPath.reset()
                headPath.moveTo(cx, cy - r * 0.90f)
                headPath.lineTo(cx + r * 0.78f, cy - r * 0.35f)
                headPath.lineTo(cx + r * 0.54f, cy + r * 0.45f)
                headPath.lineTo(cx - r * 0.54f, cy + r * 0.45f)
                headPath.lineTo(cx - r * 0.78f, cy - r * 0.35f)
                headPath.close()
                fillPaint.color = 0xFF0E1118.toInt()
                canvas.drawPath(headPath, fillPaint)
                strokePaint.color = 0xFFF59E0B.toInt()
                strokePaint.strokeWidth = 2.8f * scale
                canvas.drawPath(headPath, strokePaint)

                // Intense glowing amber slit eyes
                val eyeY = cy - r * 0.14f
                fillPaint.color = if (isLaser) 0xFFEF4444.toInt() else theme.accentColor
                canvas.save()
                canvas.scale(1f, eyeScaleY, cx, eyeY)
                canvas.drawOval(cx - r * 0.52f, eyeY - r * 0.11f, cx - r * 0.14f, eyeY + r * 0.09f, fillPaint)
                canvas.drawOval(cx + r * 0.14f, eyeY - r * 0.11f, cx + r * 0.52f, eyeY + r * 0.09f, fillPaint)
                canvas.restore()
            }
            HostArchetype.STREET_ALIEN -> {
                // Mini glowing alien antenna
                strokePaint.color = 0xFF86EFAC.toInt()
                strokePaint.strokeWidth = 3f * scale
                canvas.drawLine(cx, cy - r * 0.85f, cx + r * 0.18f, cy - r * 1.28f, strokePaint)
                fillPaint.color = theme.accentColor
                canvas.drawCircle(cx + r * 0.20f, cy - r * 1.30f, 6.5f * scale, fillPaint)

                // Rounded alien cranium
                headPath.reset()
                headPath.moveTo(cx, cy - r * 0.92f)
                headPath.cubicTo(cx + r * 1.10f, cy - r * 0.92f, cx + r * 0.96f, cy + r * 0.35f, cx, cy + r * 0.92f)
                headPath.cubicTo(cx - r * 0.96f, cy + r * 0.35f, cx - r * 1.10f, cy - r * 0.92f, cx, cy - r * 0.92f)
                headPath.close()
                fillPaint.color = 0xFF4ADE80.toInt()
                canvas.drawPath(headPath, fillPaint)
                strokePaint.color = 0xFF052E16.toInt()
                strokePaint.strokeWidth = 3f * scale
                canvas.drawPath(headPath, strokePaint)

                // Large tilted glossy dark alien eyes with neon specular highlights
                val eyeY = cy - r * 0.12f
                canvas.save()
                canvas.scale(1f, eyeScaleY, cx, eyeY)
                canvas.save()
                canvas.rotate(-22f, cx - r * 0.36f, eyeY)
                fillPaint.color = 0xFF070A0F.toInt()
                canvas.drawOval(cx - r * 0.62f, eyeY - r * 0.22f, cx - r * 0.10f, eyeY + r * 0.22f, fillPaint)
                fillPaint.color = if (isLaser) 0xFFEF4444.toInt() else theme.accentColor
                canvas.drawCircle(cx - r * 0.44f, eyeY - r * 0.06f, 4.2f * scale, fillPaint)
                canvas.restore()

                canvas.save()
                canvas.rotate(22f, cx + r * 0.36f, eyeY)
                fillPaint.color = 0xFF070A0F.toInt()
                canvas.drawOval(cx + r * 0.10f, eyeY - r * 0.22f, cx + r * 0.62f, eyeY + r * 0.22f, fillPaint)
                fillPaint.color = if (isLaser) 0xFFEF4444.toInt() else theme.accentColor
                canvas.drawCircle(cx + r * 0.28f, eyeY - r * 0.06f, 4.2f * scale, fillPaint)
                canvas.restore()
                canvas.restore()

                // Expressive alien mouth driven by TTS RMS
                val mouthY = cy + r * 0.48f
                val mouthH = (3.5f * scale + open * r * 0.32f).coerceIn(3f * scale, r * 0.36f)
                fillPaint.color = 0xFF052E16.toInt()
                tempRect.set(cx - r * 0.28f, mouthY - mouthH * 0.5f, cx + r * 0.28f, mouthY + mouthH * 0.5f)
                canvas.drawOval(tempRect, fillPaint)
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
            HostArchetype.NOIR_DETECTIVE -> cy - r * 1.18f
            HostArchetype.PHARAOH_ANUBIS -> cy - r * 0.92f
            else -> cy - r * 0.90f
        }

        when (acc) {
            HostAccessory.NONE -> Unit
            HostAccessory.GOLD_CROWN -> {
                accessoryPath.reset()
                accessoryPath.moveTo(cx - r * 0.58f, topAnchorY + 6f * scale)
                accessoryPath.lineTo(cx - r * 0.68f, topAnchorY - r * 0.52f)
                accessoryPath.lineTo(cx - r * 0.28f, topAnchorY - r * 0.20f)
                accessoryPath.lineTo(cx, topAnchorY - r * 0.64f)
                accessoryPath.lineTo(cx + r * 0.28f, topAnchorY - r * 0.20f)
                accessoryPath.lineTo(cx + r * 0.68f, topAnchorY - r * 0.52f)
                accessoryPath.lineTo(cx + r * 0.58f, topAnchorY + 6f * scale)
                accessoryPath.close()
                fillPaint.color = 0xFFFACC15.toInt()
                canvas.drawPath(accessoryPath, fillPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 2.2f * scale
                canvas.drawPath(accessoryPath, strokePaint)
                fillPaint.color = 0xFFEF4444.toInt()
                canvas.drawCircle(cx, topAnchorY - r * 0.16f, 4f * scale, fillPaint)
            }
            HostAccessory.SHADES_DEALWITHIT -> {
                val eyeY = cy - r * 0.12f
                fillPaint.color = 0xFF05070B.toInt()
                canvas.drawRect(cx - r * 0.72f, eyeY - r * 0.16f, cx - r * 0.08f, eyeY + r * 0.14f, fillPaint)
                canvas.drawRect(cx + r * 0.08f, eyeY - r * 0.16f, cx + r * 0.72f, eyeY + r * 0.14f, fillPaint)
                canvas.drawRect(cx - r * 0.10f, eyeY - r * 0.12f, cx + r * 0.10f, eyeY - r * 0.04f, fillPaint)
                // White pixel glint
                fillPaint.color = 0xFFFFFFFF.toInt()
                canvas.drawRect(cx - r * 0.56f, eyeY - r * 0.08f, cx - r * 0.44f, eyeY - r * 0.02f, fillPaint)
                canvas.drawRect(cx + r * 0.24f, eyeY - r * 0.08f, cx + r * 0.36f, eyeY - r * 0.02f, fillPaint)
            }
            HostAccessory.HEADSET_GAMER -> {
                strokePaint.color = state.theme.accentColor
                strokePaint.strokeWidth = 5f * scale
                tempRect.set(cx - r * 0.96f, cy - r * 1.02f, cx + r * 0.96f, cy + r * 0.20f)
                canvas.drawArc(tempRect, 195f, 150f, false, strokePaint)
                fillPaint.color = 0xFF1E293B.toInt()
                canvas.drawRoundRect(cx - r * 1.08f, cy - r * 0.34f, cx - r * 0.76f, cy + r * 0.18f, 6f * scale, 6f * scale, fillPaint)
                canvas.drawRoundRect(cx + r * 0.76f, cy - r * 0.34f, cx + r * 1.08f, cy + r * 0.18f, 6f * scale, 6f * scale, fillPaint)
                strokePaint.color = state.theme.accentColor
                strokePaint.strokeWidth = 2.4f * scale
                canvas.drawLine(cx - r * 0.88f, cy + r * 0.12f, cx - r * 0.24f, cy + r * 0.40f, strokePaint)
            }
            HostAccessory.TIN_FOIL_HAT -> {
                accessoryPath.reset()
                accessoryPath.moveTo(cx - r * 0.76f, topAnchorY + 8f * scale)
                accessoryPath.lineTo(cx, topAnchorY - r * 0.85f)
                accessoryPath.lineTo(cx + r * 0.76f, topAnchorY + 8f * scale)
                accessoryPath.close()
                fillPaint.color = 0xFFCBD5E1.toInt()
                canvas.drawPath(accessoryPath, fillPaint)
                strokePaint.color = 0xFF475569.toInt()
                strokePaint.strokeWidth = 2.2f * scale
                canvas.drawPath(accessoryPath, strokePaint)
                canvas.drawLine(cx - r * 0.30f, topAnchorY - r * 0.25f, cx + r * 0.24f, topAnchorY - r * 0.38f, strokePaint)
            }
            HostAccessory.HARD_HAT -> {
                fillPaint.color = 0xFFFACC15.toInt()
                tempRect.set(cx - r * 0.86f, topAnchorY - r * 0.65f, cx + r * 0.86f, topAnchorY + r * 0.28f)
                canvas.drawArc(tempRect, 180f, 180f, true, fillPaint)
                canvas.drawRoundRect(cx - r * 1.02f, topAnchorY - r * 0.08f, cx + r * 1.02f, topAnchorY + r * 0.10f, 4f * scale, 4f * scale, fillPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 2.2f * scale
                canvas.drawArc(tempRect, 180f, 180f, true, strokePaint)
            }
            HostAccessory.HALO_BROKEN -> {
                val haloY = topAnchorY - r * 0.32f
                strokePaint.color = 0xFFFDE047.toInt()
                strokePaint.strokeWidth = 4.2f * scale
                tempRect.set(cx - r * 0.66f, haloY - r * 0.18f, cx + r * 0.66f, haloY + r * 0.18f)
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
                accessoryPath.quadTo(cx - r * 0.88f, topAnchorY - r * 0.45f, cx - r * 0.44f, topAnchorY - r * 0.68f)
                accessoryPath.quadTo(cx - r * 0.36f, topAnchorY - r * 0.25f, cx - r * 0.26f, topAnchorY + 6f * scale)
                accessoryPath.close()
                canvas.drawPath(accessoryPath, fillPaint)

                accessoryPath.reset()
                accessoryPath.moveTo(cx + r * 0.56f, topAnchorY + 10f * scale)
                accessoryPath.quadTo(cx + r * 0.88f, topAnchorY - r * 0.45f, cx + r * 0.44f, topAnchorY - r * 0.68f)
                accessoryPath.quadTo(cx + r * 0.36f, topAnchorY - r * 0.25f, cx + r * 0.26f, topAnchorY + 6f * scale)
                accessoryPath.close()
                canvas.drawPath(accessoryPath, fillPaint)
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
                // Side knot tail
                accessoryPath.reset()
                accessoryPath.moveTo(cx + r * 0.80f, cy - r * 0.52f)
                accessoryPath.lineTo(cx + r * 1.16f, cy - r * 0.38f)
                accessoryPath.lineTo(cx + r * 1.04f, cy - r * 0.22f)
                accessoryPath.close()
                canvas.drawPath(accessoryPath, fillPaint)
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
        val handR = headR * 0.30f
        val pulse = abs(sin(t * 7.0)).toFloat()

        // Default rest hand anchors
        var lx = cx - torsoW * 0.46f
        var ly = torsoTopY + 46f * scale
        var rx = cx + torsoW * 0.46f
        var ry = torsoTopY + 46f * scale

        when (action) {
            HostAction.MIC_ROAST -> {
                rx = cx + headR * 0.58f
                ry = headCy + headR * 0.82f - state.mouthOpenness * 5f * scale
                // Handheld podcast mic
                strokePaint.color = 0xFF475569.toInt()
                strokePaint.strokeWidth = 5f * scale
                canvas.drawLine(rx, ry, rx - 8f * scale, ry - 26f * scale, strokePaint)
                fillPaint.color = 0xFFCBD5E1.toInt()
                canvas.drawCircle(rx - 10f * scale, ry - 30f * scale, 8.5f * scale, fillPaint)
                strokePaint.color = theme.accentColor
                strokePaint.strokeWidth = 2f * scale
                canvas.drawCircle(rx - 10f * scale, ry - 30f * scale, 8.5f * scale, strokePaint)
            }
            HostAction.POINT_UP -> {
                rx = cx + torsoW * 0.52f
                ry = headCy - headR * 0.25f - pulse * 6f * scale
                // Pointed index finger
                fillPaint.color = handColorFor(state.archetype)
                canvas.drawRoundRect(rx - 4f * scale, ry - 22f * scale, rx + 4f * scale, ry, 4f * scale, 4f * scale, fillPaint)
                strokePaint.color = theme.accentColor
                strokePaint.strokeWidth = 2.2f * scale
                canvas.drawLine(rx - 12f * scale, ry - 26f * scale, rx - 18f * scale, ry - 34f * scale, strokePaint)
                canvas.drawLine(rx + 12f * scale, ry - 26f * scale, rx + 18f * scale, ry - 34f * scale, strokePaint)
            }
            HostAction.POPCORN_EAT -> {
                lx = cx - torsoW * 0.22f
                ly = torsoTopY + 34f * scale
                rx = cx + headR * 0.35f
                ry = headCy + headR * 0.62f - pulse * 10f * scale
                // Striped popcorn tub
                tempRect.set(lx - 18f * scale, ly - 24f * scale, lx + 18f * scale, ly + 12f * scale)
                fillPaint.color = 0xFFF8FAFC.toInt()
                canvas.drawRoundRect(tempRect, 4f * scale, 4f * scale, fillPaint)
                fillPaint.color = 0xFFEF4444.toInt()
                canvas.drawRect(lx - 12f * scale, tempRect.top, lx - 4f * scale, tempRect.bottom, fillPaint)
                canvas.drawRect(lx + 4f * scale, tempRect.top, lx + 12f * scale, tempRect.bottom, fillPaint)
                // Preallocated popcorn puffs
                fillPaint.color = 0xFFFDE047.toInt()
                for (i in 0 until 4) {
                    val px = lx - 11f * scale + i * 7.5f * scale
                    val py = tempRect.top - (2f + (i % 2) * 4f) * scale
                    canvas.drawCircle(px, py, 5.2f * scale, fillPaint)
                }
            }
            HostAction.SIP_MUG -> {
                rx = cx + headR * 0.32f
                ry = headCy + headR * 0.66f
                fillPaint.color = theme.accentColor
                canvas.drawRoundRect(rx - 14f * scale, ry - 14f * scale, rx + 14f * scale, ry + 12f * scale, 4f * scale, 4f * scale, fillPaint)
                // Animated steam wisps
                strokePaint.color = 0xBBF8FAFC.toInt()
                strokePaint.strokeWidth = 2f * scale
                val sOff = ((t * 24f) % 14f) * scale
                canvas.drawLine(rx - 5f * scale, ry - 18f * scale - sOff, rx - 2f * scale, ry - 26f * scale - sOff, strokePaint)
                canvas.drawLine(rx + 5f * scale, ry - 20f * scale - sOff * 0.7f, rx + 7f * scale, ry - 28f * scale - sOff * 0.7f, strokePaint)
            }
            HostAction.DETECTIVE_GLASS -> {
                rx = cx + headR * 0.42f
                ry = headCy + headR * 0.05f
                strokePaint.color = 0xFFFACC15.toInt()
                strokePaint.strokeWidth = 3.5f * scale
                canvas.drawCircle(rx, ry, 18f * scale, strokePaint)
                fillPaint.color = 0x4438BDF8
                canvas.drawCircle(rx, ry, 16f * scale, fillPaint)
                strokePaint.color = 0xFF78350F.toInt()
                strokePaint.strokeWidth = 5f * scale
                canvas.drawLine(rx + 12f * scale, ry + 12f * scale, rx + 26f * scale, ry + 28f * scale, strokePaint)
            }
            HostAction.FACEPALM -> {
                rx = cx + headR * 0.14f
                ry = headCy - headR * 0.08f
            }
            HostAction.CLOAK_HIDE -> {
                lx = cx - headR * 0.35f
                ly = headCy + headR * 0.34f
                rx = cx + headR * 0.35f
                ry = headCy + headR * 0.34f
                propPath.reset()
                propPath.moveTo(cx - torsoW * 0.56f, torsoTopY + 56f * scale)
                propPath.lineTo(cx, headCy + headR * 0.22f)
                propPath.lineTo(cx + torsoW * 0.56f, torsoTopY + 56f * scale)
                propPath.close()
                fillPaint.color = 0xFF0A0D13.toInt()
                canvas.drawPath(propPath, fillPaint)
                strokePaint.color = theme.accentColor
                strokePaint.strokeWidth = 2.4f * scale
                canvas.drawPath(propPath, strokePaint)
            }
            HostAction.SHRUG_WTF -> {
                lx = cx - torsoW * 0.62f
                ly = torsoTopY + 12f * scale - pulse * 5f * scale
                rx = cx + torsoW * 0.62f
                ry = torsoTopY + 12f * scale - pulse * 5f * scale
                labelPaint.color = theme.accentColor
                labelPaint.textSize = 28f * scale
                canvas.drawText("?!", cx + headR * 1.15f, headCy - headR * 0.65f, labelPaint)
            }
            HostAction.MIND_BLOWN -> {
                lx = cx - headR * 1.05f
                ly = headCy - headR * 0.10f
                rx = cx + headR * 1.05f
                ry = headCy - headR * 0.10f
                // Preallocated burst particles above head
                fillPaint.color = theme.accentColor
                for (i in 0 until 6) {
                    val ang = (-160f + i * 28f) * (PI.toFloat() / 180f)
                    val dist = headR * (1.15f + 0.35f * pulse)
                    partX[i] = cx + cos(ang) * dist
                    partY[i] = headCy + sin(ang) * dist
                    canvas.drawCircle(partX[i], partY[i], 4.5f * scale, fillPaint)
                }
            }
            HostAction.LASER_EYES -> {
                // Dual glowing beams from eye line diagonally forward
                val eyeY = headCy - headR * 0.12f
                strokePaint.color = 0xFFEF4444.toInt()
                strokePaint.strokeWidth = (4.5f + 2.5f * pulse) * scale
                canvas.drawLine(cx - headR * 0.34f, eyeY, cx + headR * 1.6f, eyeY + headR * 0.9f, strokePaint)
                canvas.drawLine(cx + headR * 0.34f, eyeY, cx + headR * 1.9f, eyeY + headR * 0.7f, strokePaint)
            }
            HostAction.LAUGH_CRY -> {
                ry = headCy + headR * 0.55f
                fillPaint.color = 0xFF38BDF8.toInt()
                val drop = ((t * 42f) % 24f) * scale
                canvas.drawCircle(cx - headR * 0.44f, headCy + 6f * scale + drop, 4.5f * scale, fillPaint)
                canvas.drawCircle(cx + headR * 0.44f, headCy + 10f * scale + drop, 4.5f * scale, fillPaint)
            }
            HostAction.SIGNATURE_WEAPON_SPIN -> {
                rx = cx + torsoW * 0.58f
                ry = headCy + headR * 0.15f
                canvas.save()
                canvas.rotate(t * 360f, rx, ry)
                when (state.archetype) {
                    HostArchetype.REAPER_ILLUMINATI -> {
                        // Mini golden scythe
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
                        // Energy baton
                        strokePaint.color = 0xFF22D3EE.toInt()
                        strokePaint.strokeWidth = 5f * scale
                        canvas.drawLine(rx - 22f * scale, ry, rx + 22f * scale, ry, strokePaint)
                    }
                    HostArchetype.NOIR_DETECTIVE -> {
                        // Magnifying cane spin
                        strokePaint.color = 0xFFD97706.toInt()
                        strokePaint.strokeWidth = 4f * scale
                        canvas.drawLine(rx, ry - 26f * scale, rx, ry + 26f * scale, strokePaint)
                        canvas.drawCircle(rx, ry - 28f * scale, 7f * scale, strokePaint)
                    }
                    HostArchetype.PHARAOH_ANUBIS -> {
                        // Golden Ankh staff
                        strokePaint.color = 0xFFF59E0B.toInt()
                        strokePaint.strokeWidth = 4f * scale
                        canvas.drawLine(rx, ry - 10f * scale, rx, ry + 26f * scale, strokePaint)
                        canvas.drawLine(rx - 14f * scale, ry + 2f * scale, rx + 14f * scale, ry + 2f * scale, strokePaint)
                        canvas.drawCircle(rx, ry - 19f * scale, 9f * scale, strokePaint)
                    }
                    HostArchetype.STREET_ALIEN -> {
                        // Mini ray-blaster
                        fillPaint.color = 0xFF22D3EE.toInt()
                        canvas.drawRoundRect(rx - 16f * scale, ry - 8f * scale, rx + 18f * scale, ry + 6f * scale, 5f * scale, 5f * scale, fillPaint)
                        fillPaint.color = 0xFFEF4444.toInt()
                        canvas.drawCircle(rx + 20f * scale, ry - 1f * scale, 5f * scale, fillPaint)
                    }
                }
                canvas.restore()
            }
            HostAction.JUDGE_ZERO, HostAction.JUDGE_TEN -> {
                rx = cx + torsoW * 0.56f
                ry = headCy + headR * 0.25f
                val isTen = action == HostAction.JUDGE_TEN
                fillPaint.color = if (isTen) 0xFF22C55E.toInt() else 0xFFEF4444.toInt()
                tempRect.set(rx - 28f * scale, ry - 48f * scale, rx + 28f * scale, ry - 10f * scale)
                canvas.drawRoundRect(tempRect, 8f * scale, 8f * scale, fillPaint)
                strokePaint.color = 0xFFFFFFFF.toInt()
                strokePaint.strokeWidth = 2.4f * scale
                canvas.drawRoundRect(tempRect, 8f * scale, 8f * scale, strokePaint)
                labelPaint.color = 0xFFFFFFFF.toInt()
                labelPaint.textSize = 20f * scale
                canvas.drawText(if (isTen) "10/10" else "0/10", tempRect.centerX(), tempRect.centerY() + 7f * scale, labelPaint)
            }
            HostAction.CAMERA_FLASH -> {
                rx = cx + headR * 0.58f
                ry = headCy + headR * 0.26f
                fillPaint.color = 0xFF1E293B.toInt()
                canvas.drawRoundRect(rx - 18f * scale, ry - 12f * scale, rx + 18f * scale, ry + 12f * scale, 5f * scale, 5f * scale, fillPaint)
                fillPaint.color = 0xFF38BDF8.toInt()
                canvas.drawCircle(rx, ry, 7f * scale, fillPaint)
                // Periodic flash star
                if (sin(t * 10.0) > 0.35) {
                    fillPaint.color = 0xCCFFFFFF.toInt()
                    canvas.drawCircle(rx - 12f * scale, ry - 12f * scale, 14f * scale, fillPaint)
                }
            }
            HostAction.SLOW_CLAP -> {
                val clapGap = 6f * scale + pulse * 14f * scale
                lx = cx - clapGap
                ly = torsoTopY + 26f * scale
                rx = cx + clapGap
                ry = torsoTopY + 26f * scale
                if (pulse < 0.25f) {
                    strokePaint.color = theme.accentColor
                    strokePaint.strokeWidth = 2.4f * scale
                    canvas.drawCircle(cx, ly, 20f * scale, strokePaint)
                }
            }
            HostAction.BRAIN_EXIT -> {
                rx = cx + headR * 0.96f
                ry = headCy - headR * 0.88f - pulse * 8f * scale
                fillPaint.color = 0xFFF472B6.toInt()
                canvas.drawOval(rx - 14f * scale, ry - 10f * scale, rx + 14f * scale, ry + 10f * scale, fillPaint)
                strokePaint.color = 0xFFF8FAFC.toInt()
                strokePaint.strokeWidth = 2f * scale
                canvas.drawLine(cx + headR * 0.4f, headCy - headR * 0.55f, rx - 14f * scale, ry + 6f * scale, strokePaint)
            }
            HostAction.RIP_TOMBSTONE -> {
                rx = cx + torsoW * 0.56f
                ry = torsoTopY + 18f * scale
                tempRect.set(rx - 22f * scale, ry - 32f * scale, rx + 22f * scale, ry + 14f * scale)
                fillPaint.color = 0xFF64748B.toInt()
                canvas.drawRoundRect(tempRect, 14f * scale, 14f * scale, fillPaint)
                strokePaint.color = 0xFF0F172A.toInt()
                strokePaint.strokeWidth = 2.2f * scale
                canvas.drawRoundRect(tempRect, 14f * scale, 14f * scale, strokePaint)
                labelPaint.color = 0xFFFFFFFF.toInt()
                labelPaint.textSize = 17f * scale
                canvas.drawText("RIP", tempRect.centerX(), tempRect.centerY() + 4f * scale, labelPaint)
            }
            HostAction.ALARM_SIREN -> {
                rx = cx + torsoW * 0.58f
                ry = headCy - headR * 0.35f
                val flashRed = sin(t * 14.0) > 0.0
                fillPaint.color = if (flashRed) 0xFFEF4444.toInt() else 0xFF991B1B.toInt()
                canvas.drawRoundRect(rx - 13f * scale, ry - 18f * scale, rx + 13f * scale, ry + 2f * scale, 8f * scale, 8f * scale, fillPaint)
                if (flashRed) {
                    strokePaint.color = 0xFFFCA5A5.toInt()
                    strokePaint.strokeWidth = 2.5f * scale
                    canvas.drawLine(rx - 20f * scale, ry - 20f * scale, rx - 28f * scale, ry - 26f * scale, strokePaint)
                    canvas.drawLine(rx + 20f * scale, ry - 20f * scale, rx + 28f * scale, ry - 26f * scale, strokePaint)
                }
            }
            HostAction.NOTEPAD_WRITE -> {
                lx = cx - torsoW * 0.34f
                ly = torsoTopY + 30f * scale
                rx = cx + torsoW * 0.14f + sin(t * 12.0).toFloat() * 5f * scale
                ry = torsoTopY + 24f * scale
                fillPaint.color = 0xFFF8FAFC.toInt()
                canvas.drawRoundRect(lx - 18f * scale, ly - 22f * scale, lx + 18f * scale, ly + 12f * scale, 4f * scale, 4f * scale, fillPaint)
                strokePaint.color = theme.accentColor
                strokePaint.strokeWidth = 3.2f * scale
                canvas.drawLine(rx, ry, rx - 14f * scale, ry + 8f * scale, strokePaint)
            }
        }

        // Draw archetype-matched left & right hands
        drawArchetypeHand(canvas, lx, ly, handR, scale, state.archetype, theme.accentColor)
        drawArchetypeHand(canvas, rx, ry, handR, scale, state.archetype, theme.accentColor)
    }

    private fun handColorFor(archetype: HostArchetype): Int = when (archetype) {
        HostArchetype.REAPER_ILLUMINATI -> 0xFFF8FAFC.toInt()
        HostArchetype.CYBER_MECH -> 0xFF475569.toInt()
        HostArchetype.NOIR_DETECTIVE -> 0xFF1E293B.toInt()
        HostArchetype.PHARAOH_ANUBIS -> 0xFFF59E0B.toInt()
        HostArchetype.STREET_ALIEN -> 0xFF4ADE80.toInt()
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
                canvas.drawCircle(hx, hy, r * 0.85f, fillPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 2f * scale
                canvas.drawCircle(hx, hy, r * 0.85f, strokePaint)
                // Bony knuckle lines
                canvas.drawLine(hx - r * 0.35f, hy - r * 0.4f, hx - r * 0.35f, hy + r * 0.4f, strokePaint)
                canvas.drawLine(hx + r * 0.35f, hy - r * 0.4f, hx + r * 0.35f, hy + r * 0.4f, strokePaint)
            }
            HostArchetype.CYBER_MECH -> {
                tempRect.set(hx - r * 0.95f, hy - r * 0.95f, hx + r * 0.95f, hy + r * 0.95f)
                canvas.drawRoundRect(tempRect, 4f * scale, 4f * scale, fillPaint)
                strokePaint.color = accentColor
                strokePaint.strokeWidth = 2.2f * scale
                canvas.drawRoundRect(tempRect, 4f * scale, 4f * scale, strokePaint)
            }
            HostArchetype.NOIR_DETECTIVE -> {
                canvas.drawCircle(hx, hy, r * 0.9f, fillPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 2.2f * scale
                canvas.drawCircle(hx, hy, r * 0.9f, strokePaint)
            }
            HostArchetype.PHARAOH_ANUBIS -> {
                canvas.drawCircle(hx, hy, r * 0.88f, fillPaint)
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = 2.2f * scale
                canvas.drawCircle(hx, hy, r * 0.88f, strokePaint)
            }
            HostArchetype.STREET_ALIEN -> {
                canvas.drawOval(hx - r * 0.92f, hy - r * 0.78f, hx + r * 0.92f, hy + r * 0.78f, fillPaint)
                // 3-finger alien digits
                canvas.drawOval(hx - r * 0.75f, hy - r * 1.25f, hx - r * 0.35f, hy - r * 0.45f, fillPaint)
                canvas.drawOval(hx - r * 0.20f, hy - r * 1.38f, hx + r * 0.20f, hy - r * 0.50f, fillPaint)
                canvas.drawOval(hx + r * 0.35f, hy - r * 1.25f, hx + r * 0.75f, hy - r * 0.45f, fillPaint)
                strokePaint.color = 0xFF052E16.toInt()
                strokePaint.strokeWidth = 2.2f * scale
                canvas.drawOval(hx - r * 0.92f, hy - r * 0.78f, hx + r * 0.92f, hy + r * 0.78f, strokePaint)
            }
        }
    }

    private fun applyAlpha(color: Int, alphaFraction: Float): Int {
        val baseA = (color ushr 24) and 0xFF
        val a = ((if (baseA == 0) 255 else baseA) * alphaFraction.coerceIn(0f, 1f)).toInt().coerceIn(0, 255)
        return (a shl 24) or (color and 0x00FFFFFF)
    }
}
