package com.example.render

import android.graphics.Canvas
import android.graphics.DashPathEffect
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
 * Zero-allocation V3.5 Heavy-Edit Overdrive Canvas renderer for Ranking Mode.
 * Preallocates all Paint, Path, RectF, Shader, and grain/ember/dust pools once per drawer instance
 * to guarantee zero per-frame allocations and deterministic Preview == Media3 Export parity.
 */
class RankingHeavyFxDrawer(
    private val displayBoldTypeface: Typeface = Typeface.DEFAULT_BOLD
) {
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val dashedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = displayBoldTypeface
        textAlign = Paint.Align.CENTER
    }
    private val textStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        typeface = displayBoldTypeface
        textAlign = Paint.Align.CENTER
    }

    private val rect = RectF()
    private val rect2 = RectF()
    private val path = Path()
    private val dashEffectA = DashPathEffect(floatArrayOf(22f, 16f), 0f)
    private val dashEffectB = DashPathEffect(floatArrayOf(22f, 16f), 19f)

    // Preallocated deterministic particle/grain pools (ZERO per-frame allocations)
    private val particleCount = 64
    private val grainX = FloatArray(particleCount)
    private val grainY = FloatArray(particleCount)
    private val grainR = FloatArray(particleCount)
    private val grainSpeed = FloatArray(particleCount)
    private val grainBright = BooleanArray(particleCount)

    // Cached shaders invalidated strictly via primitive dimensions/theme ordinal
    private var cachedGridShaderW = -1
    private var cachedGridThemeOrd = -1
    private var cachedHeaderBgShader: LinearGradient? = null

    private var cachedSpotW = -1
    private var cachedSpotH = -1
    private var cachedSpotHeader = -1
    private var cachedSpotShader: RadialGradient? = null

    init {
        for (i in 0 until particleCount) {
            val h1 = ((i * 2654435761L) and 0xFFFFL) / 65535f
            val h2 = (((i + 17) * 2246822519L) and 0xFFFFL) / 65535f
            val h3 = (((i + 53) * 3266489917L) and 0xFFFFL) / 65535f
            grainX[i] = h1
            grainY[i] = h2
            grainR[i] = 1.6f + h3 * 3.8f
            grainSpeed[i] = 0.25f + h3 * 0.85f
            grainBright[i] = (i % 3 != 0)
        }
    }

    fun isFloatingCardTakeoverWindow(
        project: RhymeProject,
        slots: List<RankingSlot>,
        activeSlot: RankingSlot?,
        relativeTimeMs: Long
    ): Boolean {
        if (slots.isEmpty()) return false
        return RankingTimelinePlan.isCardTakeoverActive(project, activeSlot, relativeTimeMs)
    }

    fun drawLivingHeaderBackground(
        canvas: Canvas,
        width: Int,
        headerBottom: Float,
        theme: HostTheme,
        relativeTimeMs: Long
    ) {
        val scale = width / 1080f
        if (cachedHeaderBgShader == null || cachedGridShaderW != width || cachedGridThemeOrd != theme.ordinal) {
            cachedGridShaderW = width
            cachedGridThemeOrd = theme.ordinal
            cachedHeaderBgShader = LinearGradient(
                0f, 0f, width.toFloat(), headerBottom,
                intArrayOf(0xFF05070B.toInt(), applyAlpha(theme.primaryColor, 0.88f), 0xFF05070B.toInt()),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        fillPaint.shader = cachedHeaderBgShader
        canvas.drawRect(0f, 0f, width.toFloat(), headerBottom, fillPaint)
        fillPaint.shader = null

        // Animated micro-grid scrolling cleanly inside Y=0..headerBottom
        canvas.save()
        canvas.clipRect(0f, 0f, width.toFloat(), headerBottom)
        val tSec = relativeTimeMs / 1000f
        val cell = 44f * scale
        val driftX = (tSec * 22f * scale) % cell
        val driftY = (tSec * 14f * scale) % cell
        strokePaint.shader = null
        strokePaint.color = applyAlpha(theme.accentColor, 0.14f)
        strokePaint.strokeWidth = 1.5f * scale

        var x = -cell + driftX
        while (x < width + cell) {
            canvas.drawLine(x, 0f, x, headerBottom, strokePaint)
            x += cell
        }
        var y = -cell + driftY
        while (y < headerBottom + cell) {
            canvas.drawLine(0f, y, width.toFloat(), y, strokePaint)
            y += cell
        }

        // Diagonal shimmer sweep every ~3.2s
        val sweepCycle = ((tSec % 3.2f) / 1.1f).coerceIn(0f, 1f)
        if (sweepCycle > 0f && sweepCycle < 1f) {
            val sx = -width * 0.35f + width * 1.7f * sweepCycle
            val bandW = 110f * scale
            fillPaint.color = applyAlpha(theme.accentColor, 0.12f * sin(sweepCycle * PI).toFloat())
            path.reset()
            path.moveTo(sx, 0f)
            path.lineTo(sx + bandW, 0f)
            path.lineTo(sx - bandW * 0.6f, headerBottom)
            path.lineTo(sx - bandW * 1.6f, headerBottom)
            path.close()
            canvas.drawPath(path, fillPaint)
        }
        canvas.restore()
    }

    fun drawNeonProgressBar(
        canvas: Canvas,
        width: Int,
        headerBottom: Float,
        frac: Float,
        theme: HostTheme,
        scale: Float
    ) {
        val barH = 6f * scale
        fillPaint.shader = null
        fillPaint.color = applyAlpha(0xFF1E293B.toInt(), 0.7f)
        canvas.drawRect(0f, headerBottom - barH, width.toFloat(), headerBottom, fillPaint)

        val endX = (width * frac).coerceIn(0f, width.toFloat())
        // Glow halo
        fillPaint.color = applyAlpha(theme.accentColor, 0.38f)
        canvas.drawRect(0f, headerBottom - barH * 1.8f, endX, headerBottom + barH * 0.4f, fillPaint)
        // Core neon bar
        fillPaint.color = theme.accentColor
        canvas.drawRect(0f, headerBottom - barH, endX, headerBottom, fillPaint)
        // Leading bright orb
        if (endX > 4f * scale) {
            fillPaint.color = 0xFFFFFFFF.toInt()
            canvas.drawCircle(endX, headerBottom - barH * 0.5f, barH * 0.9f, fillPaint)
        }
    }

    fun drawTeaserColdOpenOverlay(
        canvas: Canvas,
        width: Int,
        height: Int,
        headerBottom: Float,
        teaserSeg: RankingTimelineSegment,
        theme: HostTheme,
        relativeTimeMs: Long
    ) {
        val scale = width / 1080f
        val dur = teaserSeg.durationMs.coerceAtLeast(300L).toFloat()
        val p = ((relativeTimeMs - teaserSeg.outputStartMs) / dur).coerceIn(0f, 1f)

        canvas.save()
        canvas.clipRect(0f, headerBottom, width.toFloat(), height.toFloat())

        // High-energy RGB scan/glitch bars
        fillPaint.shader = null
        val barCount = 5
        for (i in 0 until barCount) {
            val phase = ((p * 6f + i * 0.37f) % 1f)
            val by = headerBottom + (height - headerBottom) * (0.12f + phase * 0.78f)
            val bh = (8f + (i % 3) * 6f) * scale
            fillPaint.color = if (i % 2 == 0) applyAlpha(0xFF22D3EE.toInt(), 0.24f) else applyAlpha(0xFFEF4444.toInt(), 0.22f)
            canvas.drawRect(0f, by, width.toFloat(), by + bh, fillPaint)
        }

        // Brief opening white impact flash on frame 0..120ms & closing flash last 110ms
        if (p < 0.14f) {
            val a = (1f - p / 0.14f) * 0.45f
            fillPaint.color = applyAlpha(0xFFFFFFFF.toInt(), a)
            canvas.drawRect(0f, headerBottom, width.toFloat(), height.toFloat(), fillPaint)
        } else if (p > 0.87f) {
            val a = ((p - 0.87f) / 0.13f) * 0.65f
            fillPaint.color = applyAlpha(0xFFFFFFFF.toInt(), a)
            canvas.drawRect(0f, headerBottom, width.toFloat(), height.toFloat(), fillPaint)
        }

        // "COMING UP #1 ⚡" kinetic teaser pill
        val pop = (1f + 0.08f * sin(p * PI * 4.0).toFloat())
        val pillCx = width * 0.5f
        val pillCy = headerBottom + (height - headerBottom) * 0.18f
        canvas.save()
        canvas.translate(pillCx, pillCy)
        canvas.scale(pop, pop)
        canvas.rotate(-2.8f)
        rect.set(-220f * scale, -44f * scale, 220f * scale, 44f * scale)
        fillPaint.color = theme.accentColor
        canvas.drawRoundRect(rect, 18f * scale, 18f * scale, fillPaint)
        strokePaint.color = 0xFF000000.toInt()
        strokePaint.strokeWidth = 6f * scale
        canvas.drawRoundRect(rect, 18f * scale, 18f * scale, strokePaint)

        textPaint.textSize = 36f * scale
        textPaint.color = 0xFF000000.toInt()
        canvas.drawText("WAIT FOR #1 ⚡", 0f, 12f * scale, textPaint)
        canvas.restore()

        canvas.restore()
    }

    fun drawFloatingCardTakeoverBackdrop(
        canvas: Canvas,
        width: Int,
        height: Int,
        headerBottom: Float,
        theme: HostTheme,
        slotIndex: Int,
        relativeTimeMs: Long
    ) {
        val scale = width / 1080f
        val tiltDeg = if (slotIndex % 2 == 0) -3.5f else 3.5f
        val vpH = height - headerBottom
        val cardW = width * 0.84f
        val cardH = vpH * 0.82f
        val cx = width * 0.5f
        val cy = headerBottom + vpH * 0.5f

        canvas.save()
        canvas.clipRect(0f, headerBottom, width.toFloat(), height.toFloat())

        // Stylized comic backdrop border frame around floating ~86% card window
        fillPaint.shader = null
        fillPaint.color = applyAlpha(theme.primaryColor, 0.45f)
        // Outer halftone dots along the edges outside the card
        fillPaint.color = applyAlpha(theme.accentColor, 0.22f)
        val dotStep = 34f * scale
        var dx = 18f * scale
        while (dx < width) {
            canvas.drawCircle(dx, headerBottom + 24f * scale, 5f * scale, fillPaint)
            canvas.drawCircle(dx, height - 24f * scale, 5f * scale, fillPaint)
            dx += dotStep
        }

        // Rotated comic card bezel (drawn cleanly around the inner zoomed video card)
        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(tiltDeg)
        rect.set(-cardW * 0.5f, -cardH * 0.5f, cardW * 0.5f, cardH * 0.5f)
        // Drop shadow frame
        rect2.set(rect.left + 12f * scale, rect.top + 14f * scale, rect.right + 12f * scale, rect.bottom + 14f * scale)
        strokePaint.color = 0xAA000000.toInt()
        strokePaint.strokeWidth = 14f * scale
        canvas.drawRoundRect(rect2, 32f * scale, 32f * scale, strokePaint)

        // Glowing accent halo
        val glowAlpha = 0.55f + 0.25f * sin(relativeTimeMs / 160.0).toFloat()
        strokePaint.color = applyAlpha(theme.accentColor, glowAlpha)
        strokePaint.strokeWidth = 16f * scale
        canvas.drawRoundRect(rect, 30f * scale, 30f * scale, strokePaint)

        // Thick graphic-novel ink contour
        strokePaint.color = 0xFF000000.toInt()
        strokePaint.strokeWidth = 7f * scale
        canvas.drawRoundRect(rect, 30f * scale, 30f * scale, strokePaint)
        canvas.restore()

        canvas.restore()
    }

    fun drawProCutAndChromaticOverlay(
        canvas: Canvas,
        width: Int,
        height: Int,
        headerBottom: Float,
        clipElapsedMs: Long,
        cutTransition: HeavyCutTransition,
        highlightBeatOffsetMs: Long,
        theme: HostTheme
    ) {
        val scale = width / 1080f
        canvas.save()
        canvas.clipRect(0f, headerBottom, width.toFloat(), height.toFloat())

        // 1. Cut-in transition overlay (first 180ms of clip)
        if (clipElapsedMs in 0L until 180L) {
            val u = (clipElapsedMs / 180f).coerceIn(0f, 1f)
            val inv = 1f - u
            when (cutTransition) {
                HeavyCutTransition.WHITE_IMPACT_FLASH -> {
                    fillPaint.shader = null
                    fillPaint.color = applyAlpha(0xFFFFFFFF.toInt(), inv * inv * 0.68f)
                    canvas.drawRect(0f, headerBottom, width.toFloat(), height.toFloat(), fillPaint)
                    strokePaint.color = applyAlpha(theme.accentColor, inv * 0.85f)
                    strokePaint.strokeWidth = 10f * scale
                    canvas.drawCircle(width * 0.5f, headerBottom + (height - headerBottom) * 0.5f, u * width * 0.65f, strokePaint)
                }
                HeavyCutTransition.RGB_GLITCH_CUT -> {
                    fillPaint.shader = null
                    fillPaint.color = applyAlpha(0xFF06B6D4.toInt(), inv * 0.34f)
                    canvas.drawRect(0f, headerBottom + 120f * scale, width.toFloat(), headerBottom + 190f * scale, fillPaint)
                    fillPaint.color = applyAlpha(0xFFEF4444.toInt(), inv * 0.34f)
                    canvas.drawRect(0f, height - 380f * scale, width.toFloat(), height - 310f * scale, fillPaint)
                    strokePaint.color = applyAlpha(0xFF22D3EE.toInt(), inv * 0.8f)
                    strokePaint.strokeWidth = 8f * scale
                    canvas.drawRect(8f * scale, headerBottom + 4f * scale, width - 8f * scale, height - 4f * scale, strokePaint)
                }
                HeavyCutTransition.WHIP_PAN_SLIDE -> {
                    strokePaint.color = applyAlpha(0xFFFFFFFF.toInt(), inv * 0.45f)
                    strokePaint.strokeWidth = 6f * scale
                    for (lineIdx in 0 until 7) {
                        val ly = headerBottom + (height - headerBottom) * (0.12f + lineIdx * 0.13f)
                        val xStart = (1f - inv) * width * 0.4f
                        canvas.drawLine(xStart, ly, xStart + width * 0.55f * inv, ly, strokePaint)
                    }
                }
                HeavyCutTransition.CRASH_ZOOM_CUT -> {
                    strokePaint.color = applyAlpha(theme.accentColor, inv * 0.72f)
                    strokePaint.strokeWidth = (18f * inv + 4f) * scale
                    canvas.drawRect(0f, headerBottom, width.toFloat(), height.toFloat(), strokePaint)
                }
            }
        }

        // 2. RGB Chromatic edge split during 220ms punchline impact pulse
        if (highlightBeatOffsetMs >= 0L) {
            val bElapsed = clipElapsedMs - highlightBeatOffsetMs
            if (bElapsed in 0L until 220L) {
                val p = (bElapsed / 220f).coerceIn(0f, 1f)
                val pulse = sin(p * PI).toFloat().coerceIn(0f, 1f)
                val splitPx = 12f * scale * pulse
                strokePaint.strokeWidth = 6f * scale
                strokePaint.color = applyAlpha(0xFF22D3EE.toInt(), pulse * 0.75f)
                canvas.drawRect(splitPx, headerBottom + 4f * scale, width - 4f * scale, height - 4f * scale, strokePaint)
                strokePaint.color = applyAlpha(0xFFEF4444.toInt(), pulse * 0.75f)
                canvas.drawRect(4f * scale, headerBottom + 4f * scale, width - splitPx, height - 4f * scale, strokePaint)
            }
        }

        canvas.restore()
    }

    fun drawFreezeSpotlightOverlay(
        canvas: Canvas,
        width: Int,
        height: Int,
        headerBottom: Float,
        slot: RankingSlot,
        theme: HostTheme,
        relativeTimeMs: Long
    ) {
        val scale = width / 1080f
        val vpH = height - headerBottom
        val spotX = width * 0.54f
        val spotY = headerBottom + vpH * 0.44f
        val spotRadius = width * 0.34f
        val fElapsed = (relativeTimeMs - slot.freezeOutputStartMs).coerceAtLeast(0L)
        val fDur = slot.freezeHoldDurationMs.coerceAtLeast(500L).toFloat()
        val progress = (fElapsed / fDur).coerceIn(0f, 1f)

        canvas.save()
        canvas.clipRect(0f, headerBottom, width.toFloat(), height.toFloat())

        val hInt = headerBottom.toInt()
        if (cachedSpotShader == null || cachedSpotW != width || cachedSpotH != height || cachedSpotHeader != hInt) {
            cachedSpotW = width
            cachedSpotH = height
            cachedSpotHeader = hInt
            cachedSpotShader = RadialGradient(
                spotX,
                spotY,
                (spotRadius * 1.45f).coerceAtLeast(48f),
                intArrayOf(0x00000000, 0x220F172A, 0xC805070B.toInt()),
                floatArrayOf(0.55f, 0.78f, 1.0f),
                Shader.TileMode.CLAMP
            )
        }
        fillPaint.shader = cachedSpotShader
        canvas.drawRect(0f, headerBottom, width.toFloat(), height.toFloat(), fillPaint)
        fillPaint.shader = null

        // Crisp illuminated reticle ring pulsing softly around focal point
        val pulseR = spotRadius * (0.98f + 0.04f * sin(progress * PI * 3.0).toFloat())
        strokePaint.color = applyAlpha(theme.accentColor, 0.88f)
        strokePaint.strokeWidth = 6f * scale
        canvas.drawCircle(spotX, spotY, pulseR, strokePaint)

        dashedPaint.color = 0xFFFFFFFF.toInt()
        dashedPaint.strokeWidth = 4f * scale
        dashedPaint.pathEffect = if (((fElapsed / 140L) % 2L) == 0L) dashEffectA else dashEffectB
        canvas.drawCircle(spotX, spotY, pulseR + 12f * scale, dashedPaint)
        dashedPaint.pathEffect = null

        // Initial freeze impact flash (first 110ms)
        if (fElapsed < 110L) {
            val a = (1f - fElapsed / 110f) * 0.55f
            fillPaint.color = applyAlpha(0xFFFFFFFF.toInt(), a)
            canvas.drawRect(0f, headerBottom, width.toFloat(), height.toFloat(), fillPaint)
        }

        canvas.restore()
    }

    fun drawKineticComicStamp(
        canvas: Canvas,
        width: Int,
        height: Int,
        headerBottom: Float,
        stamp: KineticStampType,
        clipElapsedMs: Long,
        punchlineBeatMs: Long,
        theme: HostTheme,
        slotIndex: Int
    ) {
        val stampElapsed = clipElapsedMs - punchlineBeatMs
        if (stampElapsed < 0L || stampElapsed > 780L) return
        val scale = width / 1080f
        val u = (stampElapsed / 150f).coerceIn(0f, 1f)
        val spring = if (u < 1f) {
            val s = 1f - u
            1.15f - s * s * 0.55f
        } else {
            val fadeOut = ((stampElapsed - 580L) / 200f).coerceIn(0f, 1f)
            1.0f - fadeOut * 0.15f
        }
        val alpha = if (stampElapsed > 580L) {
            (1f - ((stampElapsed - 580L) / 200f)).coerceIn(0f, 1f)
        } else {
            1f
        }

        val cx = if (slotIndex % 2 == 0) width * 0.62f else width * 0.54f
        val cy = headerBottom + (height - headerBottom) * 0.30f
        val angle = if (slotIndex % 2 == 0) -7.5f else 6.5f

        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(angle)
        canvas.scale(spring, spring)

        if (stamp == KineticStampType.RED_ARC) {
            // Bold hand-drawn red comic highlighter arc
            strokePaint.color = applyAlpha(0xFFEF4444.toInt(), alpha * 0.92f)
            strokePaint.strokeWidth = 12f * scale
            rect.set(-145f * scale, -72f * scale, 145f * scale, 72f * scale)
            canvas.drawArc(rect, 25f, 315f * u.coerceAtLeast(0.25f), false, strokePaint)
        } else {
            val label = stamp.defaultText
            val fillCol = when (stamp) {
                KineticStampType.PEAK -> theme.accentColor
                KineticStampType.WHY, KineticStampType.BRO -> 0xFF38BDF8.toInt()
                else -> 0xFFEF4444.toInt()
            }
            val sizePx = 86f * scale
            textStrokePaint.textSize = sizePx
            textStrokePaint.strokeWidth = 18f * scale
            textStrokePaint.color = applyAlpha(0xFF000000.toInt(), alpha)
            canvas.drawText(label, 0f, sizePx * 0.35f, textStrokePaint)

            textPaint.textSize = sizePx
            textPaint.color = applyAlpha(fillCol, alpha)
            canvas.drawText(label, 0f, sizePx * 0.35f, textPaint)
        }
        canvas.restore()
    }

    fun drawViewportTexture(
        canvas: Canvas,
        width: Int,
        height: Int,
        headerBottom: Float,
        texture: ViewportTexture,
        theme: HostTheme,
        relativeTimeMs: Long
    ) {
        if (texture == ViewportTexture.NONE) return
        val scale = width / 1080f
        val vpH = height - headerBottom
        if (vpH <= 16f) return
        val tSec = relativeTimeMs / 1000f

        canvas.save()
        canvas.clipRect(0f, headerBottom, width.toFloat(), height.toFloat())
        fillPaint.shader = null
        strokePaint.shader = null

        when (texture) {
            ViewportTexture.NONE -> Unit
            ViewportTexture.FILM_GRAIN -> {
                val frameBucket = (relativeTimeMs / 42L).toInt() // ~24fps deterministic jitter
                for (i in 0 until particleCount) {
                    val jx = (((i * 73 + frameBucket * 193) and 1023) / 1023f)
                    val jy = (((i * 137 + frameBucket * 317) and 1023) / 1023f)
                    val px = jx * width
                    val py = headerBottom + jy * vpH
                    fillPaint.color = if (grainBright[i]) 0x26FFFFFF else 0x24000000
                    canvas.drawCircle(px, py, grainR[i] * 0.55f * scale, fillPaint)
                }
            }
            ViewportTexture.FLOATING_EMBERS -> {
                for (i in 0 until 32) {
                    val rise = (grainY[i] - tSec * 0.16f * grainSpeed[i])
                    val wrapY = ((rise % 1f) + 1f) % 1f
                    val swayX = sin((tSec * 2.1f + i).toDouble()).toFloat() * 14f * scale
                    val px = grainX[i] * width + swayX
                    val py = headerBottom + wrapY * vpH
                    fillPaint.color = applyAlpha(if (i % 2 == 0) 0xFFFB923C.toInt() else theme.accentColor, 0.52f)
                    canvas.drawCircle(px, py, grainR[i] * 1.15f * scale, fillPaint)
                }
            }
            ViewportTexture.CYBER_SCANLINES -> {
                strokePaint.color = applyAlpha(theme.accentColor, 0.12f)
                strokePaint.strokeWidth = 2f * scale
                val step = 10f * scale
                val shift = ((tSec * 18f * scale) % step)
                var y = headerBottom + shift
                while (y < height) {
                    canvas.drawLine(0f, y, width.toFloat(), y, strokePaint)
                    y += step
                }
            }
            ViewportTexture.COMIC_HALFTONE -> {
                fillPaint.color = applyAlpha(theme.accentColor, 0.16f)
                val step = 38f * scale
                var x = step * 0.5f
                while (x < width) {
                    var y = headerBottom + step * 0.5f
                    while (y < headerBottom + 180f * scale) {
                        val fade = 1f - ((y - headerBottom) / (180f * scale)).coerceIn(0f, 1f)
                        canvas.drawCircle(x, y, 5.5f * scale * fade, fillPaint)
                        y += step
                    }
                    x += step
                }
            }
            ViewportTexture.LENS_DUST -> {
                for (i in 0 until 28) {
                    val driftX = ((grainX[i] + tSec * 0.03f * grainSpeed[i]) % 1f)
                    val driftY = ((grainY[i] + sin((tSec + i).toDouble()).toFloat() * 0.02f) + 1f) % 1f
                    val px = driftX * width
                    val py = headerBottom + driftY * vpH
                    fillPaint.color = applyAlpha(0xFFFFFFFF.toInt(), 0.24f)
                    canvas.drawCircle(px, py, (grainR[i] * 1.3f) * scale, fillPaint)
                }
            }
        }
        canvas.restore()
    }

    private fun applyAlpha(color: Int, factor: Float): Int {
        val baseA = (color ushr 24) and 0xFF
        val effA = (baseA * factor.coerceIn(0f, 1f)).toInt().coerceIn(0, 255)
        return (effA shl 24) or (color and 0x00FFFFFF)
    }
}
