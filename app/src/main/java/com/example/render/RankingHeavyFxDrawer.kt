package com.example.render

import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Matrix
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

data class SpotlightGeometry(
    val centerX: Float,
    val centerY: Float,
    val radius: Float
)

/**
 * Zero-allocation V3.5.1 Heavy-Edit Overdrive Canvas renderer for Ranking Mode.
 * Preallocates all Paint, Path, Matrix, RectF, Shader, and grain/ember/dust pools once per drawer
 * instance to guarantee zero per-frame allocations and deterministic Preview == Media3 Export parity.
 */
class RankingHeavyFxDrawer(
    private val displayBoldTypeface: Typeface = Typeface.DEFAULT_BOLD
) {
    companion object {
        fun computeSpotlightCircle(
            width: Int,
            height: Int,
            headerBottom: Float
        ): SpotlightGeometry {
            val scale = width / 1080f
            val vpH = (height.toFloat() - headerBottom).coerceAtLeast(100f)
            return SpotlightGeometry(
                centerX = 635f * scale,
                centerY = headerBottom + vpH * (630f / 1570f),
                radius = 250f * scale
            )
        }

        fun computeTeaserBannerCenterY(
            height: Int,
            headerBottom: Float
        ): Float {
            val vpH = (height.toFloat() - headerBottom).coerceAtLeast(100f)
            return headerBottom + vpH * 0.615f // ~1315px on 1080x1920 (Y=1260..1370 safe zone)
        }
    }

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
    private val mattePath = Path()
    private val cardHolePath = Path()
    private val starburstPath = Path()
    private val takeoverMatrix = Matrix()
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

    private var cachedTeaserBannerW = -1
    private var cachedTeaserBannerShader: LinearGradient? = null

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
                intArrayOf(0xFF000000.toInt(), applyAlpha(0xFF000000.toInt() or (theme.primaryColor and 0x00FFFFFF), 1.0f), 0xFF000000.toInt()),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        // Solid opaque studio tint first, then strictly clipped micro-grid & sheen within Y=0..headerBottom (0..344px)
        fillPaint.shader = null
        fillPaint.color = 0xFF000000.toInt()
        canvas.drawRect(0f, 0f, width.toFloat(), headerBottom, fillPaint)
        fillPaint.shader = cachedHeaderBgShader
        fillPaint.alpha = 180
        canvas.drawRect(0f, 0f, width.toFloat(), headerBottom, fillPaint)
        fillPaint.shader = null
        fillPaint.alpha = 255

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
        canvas.save()
        // Strictly bound neon glow within Y = 0..headerBottom so nothing bleeds below Y=350 into video viewport
        canvas.clipRect(0f, 0f, width.toFloat(), headerBottom)
        fillPaint.shader = null
        fillPaint.color = applyAlpha(0xFF1E293B.toInt(), 0.7f)
        canvas.drawRect(0f, headerBottom - barH, width.toFloat(), headerBottom, fillPaint)

        val endX = (width * frac).coerceIn(0f, width.toFloat())
        // Glow halo clamped inside 0..headerBottom
        fillPaint.color = applyAlpha(theme.accentColor, 0.36f)
        canvas.drawRect(0f, headerBottom - barH * 2.2f, endX, headerBottom, fillPaint)
        // Core neon bar
        fillPaint.color = theme.accentColor
        canvas.drawRect(0f, headerBottom - barH, endX, headerBottom, fillPaint)
        // Leading bright orb
        if (endX > 4f * scale) {
            fillPaint.color = 0xFFFFFFFF.toInt()
            canvas.drawCircle(endX, headerBottom - barH * 0.5f, barH * 0.85f, fillPaint)
        }
        canvas.restore()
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

        // High-energy compact corner glitch fragments (zero full-width horizontal bars)
        fillPaint.shader = null
        val fragCount = 4
        for (i in 0 until fragCount) {
            val phase = ((p * 6f + i * 0.37f) % 1f)
            val by = headerBottom + (height - headerBottom) * (0.14f + phase * 0.72f)
            val bh = (7f + (i % 2) * 5f) * scale
            val isLeft = (i % 2 == 0)
            val x0 = if (isLeft) 16f * scale else width - 210f * scale
            val x1 = if (isLeft) 190f * scale else width - 16f * scale
            fillPaint.color = if (isLeft) applyAlpha(0xFF22D3EE.toInt(), 0.28f) else applyAlpha(0xFFEF4444.toInt(), 0.28f)
            canvas.drawRect(x0, by, x1, by + bh, fillPaint)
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

        // Lower-middle kinetic slanted "#FACC15 -> #EF4444" viral comic impact banner (Y ~ 1260..1370 on 1080x1920)
        if (cachedTeaserBannerShader == null || cachedTeaserBannerW != width) {
            cachedTeaserBannerW = width
            cachedTeaserBannerShader = LinearGradient(
                -260f * scale, -48f * scale, 260f * scale, 48f * scale,
                intArrayOf(0xFFFACC15.toInt(), 0xFFFB923C.toInt(), 0xFFEF4444.toInt()),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        val pop = (1f + 0.07f * sin(p * PI * 4.0).toFloat())
        val glitchJitterX = sin(p * 42.0).toFloat() * 5.5f * scale
        val pillCx = width * 0.5f + glitchJitterX
        val pillCy = computeTeaserBannerCenterY(height, headerBottom)

        canvas.save()
        canvas.translate(pillCx, pillCy)
        canvas.scale(pop, pop)
        canvas.rotate(-3.6f)

        val hw = 256f * scale
        val hh = 48f * scale
        val skew = 18f * scale
        path.reset()
        path.moveTo(-hw + skew, -hh)
        path.lineTo(hw + skew, -hh)
        path.lineTo(hw - skew, hh)
        path.lineTo(-hw - skew, hh)
        path.close()

        // Offset black comic drop-shadow block
        canvas.save()
        canvas.translate(8f * scale, 10f * scale)
        fillPaint.shader = null
        fillPaint.color = 0xDD000000.toInt()
        canvas.drawPath(path, fillPaint)
        canvas.restore()

        fillPaint.shader = cachedTeaserBannerShader
        canvas.drawPath(path, fillPaint)
        fillPaint.shader = null

        strokePaint.color = 0xFF000000.toInt()
        strokePaint.strokeWidth = 7f * scale
        canvas.drawPath(path, strokePaint)

        textStrokePaint.textSize = 42f * scale
        textStrokePaint.strokeWidth = 10f * scale
        textStrokePaint.color = 0xFF000000.toInt()
        canvas.drawText("WAIT FOR #1 ⚡", 0f, 14f * scale, textStrokePaint)

        textPaint.textSize = 42f * scale
        textPaint.color = 0xFFFFFFFF.toInt()
        canvas.drawText("WAIT FOR #1 ⚡", 0f, 14f * scale, textPaint)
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
        val tiltDeg = if (slotIndex % 2 == 0) -2.2f else 2.2f
        val vpH = height - headerBottom
        val cardW = width * 0.86f
        val cardH = vpH * 0.86f
        val cx = width * 0.5f
        val cy = headerBottom + vpH * 0.5f

        canvas.save()
        canvas.clipRect(0f, headerBottom, width.toFloat(), height.toFloat())

        // Construct EVEN_ODD outer studio matte punching out the rotated ~84% card frame
        mattePath.reset()
        mattePath.fillType = Path.FillType.EVEN_ODD
        mattePath.addRect(0f, headerBottom, width.toFloat(), height.toFloat(), Path.Direction.CW)

        rect.set(-cardW * 0.5f, -cardH * 0.5f, cardW * 0.5f, cardH * 0.5f)
        cardHolePath.reset()
        cardHolePath.addRoundRect(rect, 30f * scale, 30f * scale, Path.Direction.CW)
        takeoverMatrix.reset()
        takeoverMatrix.postRotate(tiltDeg)
        takeoverMatrix.postTranslate(cx, cy)
        cardHolePath.transform(takeoverMatrix)
        mattePath.addPath(cardHolePath)

        // Opaque studio backdrop + graphic-novel diagonal stripes strictly outside the floating card
        fillPaint.shader = null
        fillPaint.color = 0xFF070A12.toInt()
        canvas.drawPath(mattePath, fillPaint)
        fillPaint.color = applyAlpha(theme.primaryColor, 0.42f)
        canvas.drawPath(mattePath, fillPaint)

        canvas.save()
        canvas.clipPath(mattePath)
        strokePaint.color = applyAlpha(theme.accentColor, 0.16f)
        strokePaint.strokeWidth = 10f * scale
        val stripeStep = 56f * scale
        var sx = -vpH
        while (sx < width + vpH) {
            canvas.drawLine(sx, headerBottom, sx + vpH * 0.45f, height.toFloat(), strokePaint)
            sx += stripeStep
        }
        canvas.restore()

        // Rotated comic card bezel (drawn cleanly around the inner zoomed video card)
        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(tiltDeg)
        rect.set(-cardW * 0.5f, -cardH * 0.5f, cardW * 0.5f, cardH * 0.5f)
        // Drop shadow frame
        rect2.set(rect.left + 12f * scale, rect.top + 14f * scale, rect.right + 12f * scale, rect.bottom + 14f * scale)
        strokePaint.color = 0xCC000000.toInt()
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
        theme: HostTheme,
        slotIndex: Int = 0,
        hasTeaser: Boolean = false,
        heavyEditOrOverdrive: Boolean = true,
        cleanMinimalFrame: Boolean = false
    ) {
        val scale = width / 1080f
        canvas.save()
        canvas.clipRect(0f, headerBottom, width.toFloat(), height.toFloat())

        // 1. Cut-in transition overlay (200ms) on every inter-clip cut (and post-teaser / overdrive cuts)
        if ((slotIndex > 0 || hasTeaser || heavyEditOrOverdrive) && clipElapsedMs in 0L until 200L) {
            val u = (clipElapsedMs / 200f).coerceIn(0f, 1f)
            val inv = 1f - u
            when (cutTransition) {
                HeavyCutTransition.WHITE_IMPACT_FLASH -> {
                    fillPaint.shader = null
                    fillPaint.color = applyAlpha(0xFFFFFFFF.toInt(), inv * inv * 0.90f)
                    canvas.drawRect(0f, headerBottom, width.toFloat(), height.toFloat(), fillPaint)
                }
                HeavyCutTransition.RGB_GLITCH_CUT -> {
                    fillPaint.shader = null
                    val jitter = sin(u * 38.0).toFloat() * 18f * scale
                    for (bar in 0 until 6) {
                        val by = headerBottom + (height - headerBottom) * (0.10f + bar * 0.145f)
                        val bh = (18f + (bar % 3) * 12f) * scale
                        val isCyan = (bar % 2 == 0)
                        fillPaint.color = applyAlpha(if (isCyan) 0xFF22D3EE.toInt() else 0xFFEF4444.toInt(), inv * 0.58f)
                        val x0 = if (isCyan) (jitter).coerceAtLeast(0f) else width * 0.28f + jitter
                        val x1 = if (isCyan) width * 0.72f + jitter else width.toFloat()
                        canvas.drawRect(x0, by, x1, by + bh, fillPaint)
                    }
                    if (!cleanMinimalFrame) {
                        strokePaint.shader = null
                        strokePaint.color = applyAlpha(0xFF22D3EE.toInt(), inv * 0.90f)
                        strokePaint.strokeWidth = 9f * scale
                        canvas.drawRect(10f * scale, headerBottom + 6f * scale, width - 10f * scale, height - 6f * scale, strokePaint)
                    }
                }
                HeavyCutTransition.WHIP_PAN_SLIDE -> {
                    strokePaint.shader = null
                    strokePaint.color = applyAlpha(0xFFFFFFFF.toInt(), inv * 0.78f)
                    strokePaint.strokeWidth = 10f * scale
                    val dir = if (slotIndex % 2 == 0) 1f else -1f
                    for (lineIdx in 0 until 8) {
                        val ly = headerBottom + (height - headerBottom) * (0.10f + lineIdx * 0.11f)
                        val xStart = if (dir > 0) (1f - inv) * width * 0.24f else width - (1f - inv) * width * 0.24f
                        val xEnd = xStart + dir * width * 0.62f * inv
                        canvas.drawLine(xStart, ly, xEnd, ly - 10f * scale, strokePaint)
                    }
                }
                HeavyCutTransition.CRASH_ZOOM_CUT -> {
                    if (!cleanMinimalFrame) {
                        strokePaint.shader = null
                        strokePaint.color = applyAlpha(theme.accentColor, inv * 0.88f)
                        strokePaint.strokeWidth = (22f * inv + 5f) * scale
                        canvas.drawRect(0f, headerBottom, width.toFloat(), height.toFloat(), strokePaint)
                    }
                    val zCx = width * 0.5f
                    val zCy = headerBottom + (height - headerBottom) * 0.5f
                    strokePaint.color = applyAlpha(0xFFFFFFFF.toInt(), inv * 0.45f)
                    strokePaint.strokeWidth = 4f * scale
                    for (ray in 0 until 12) {
                        val ang = (ray / 12f) * (2f * PI.toFloat())
                        canvas.drawLine(
                            zCx + cos(ang) * width * 0.36f,
                            zCy + sin(ang) * width * 0.36f,
                            zCx + cos(ang) * width * 0.88f,
                            zCy + sin(ang) * width * 0.88f,
                            strokePaint
                        )
                    }
                }
            }
        }

        // 2. Crisp 160ms RGB Chromatic edge split + 14 radial manga speed-lines on highlight beat
        if (highlightBeatOffsetMs >= 0L) {
            val bElapsed = clipElapsedMs - highlightBeatOffsetMs
            if (bElapsed in 0L until 160L) {
                val p = (bElapsed / 160f).coerceIn(0f, 1f)
                val pulse = sin(p * PI).toFloat().coerceIn(0f, 1f)
                if (!cleanMinimalFrame) {
                    val splitPx = 15f * scale * pulse
                    strokePaint.shader = null
                    strokePaint.strokeWidth = 8f * scale
                    strokePaint.color = applyAlpha(0xFF22D3EE.toInt(), pulse * 0.92f)
                    canvas.drawRect(splitPx, headerBottom + 6f * scale, width - 6f * scale, height - 6f * scale, strokePaint)
                    strokePaint.color = applyAlpha(0xFFEF4444.toInt(), pulse * 0.92f)
                    canvas.drawRect(6f * scale, headerBottom + 6f * scale, width - splitPx, height - 6f * scale, strokePaint)
                }

                val rCx = width * 0.5f
                val rCy = headerBottom + (height - headerBottom) * 0.44f
                val outerR = width * 0.88f
                val innerR = width * (0.40f + 0.08f * (1f - pulse))
                strokePaint.color = applyAlpha(0xFFFFFFFF.toInt(), pulse * 0.54f)
                strokePaint.strokeWidth = 4.5f * scale
                for (rayIdx in 0 until 14) {
                    val ang = (rayIdx / 14f) * (2f * PI.toFloat())
                    val cosA = cos(ang)
                    val sinA = sin(ang)
                    canvas.drawLine(
                        rCx + cosA * innerR,
                        rCy + sinA * innerR,
                        rCx + cosA * outerR,
                        rCy + sinA * outerR,
                        strokePaint
                    )
                }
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
        val spot = computeSpotlightCircle(width, height, headerBottom)
        val spotX = spot.centerX
        val spotY = spot.centerY
        val spotRadius = spot.radius
        val fElapsed = (relativeTimeMs - slot.freezeOutputStartMs).coerceAtLeast(0L)
        val fDur = slot.freezeHoldDurationMs.coerceAtLeast(500L).toFloat()
        val progress = (fElapsed / fDur).coerceIn(0f, 1f)

        canvas.save()
        canvas.clipRect(0f, headerBottom, width.toFloat(), height.toFloat())

        // EVEN_ODD outer dim matte (#B8000000) with 0% tint/fog inside the focal spotlight hole
        mattePath.reset()
        mattePath.fillType = Path.FillType.EVEN_ODD
        mattePath.addRect(0f, headerBottom, width.toFloat(), height.toFloat(), Path.Direction.CW)
        mattePath.addCircle(spotX, spotY, spotRadius, Path.Direction.CW)

        fillPaint.shader = null
        fillPaint.color = 0xB8000000.toInt()
        canvas.drawPath(mattePath, fillPaint)

        // Initial brief outer-only flash (first 110ms) leaving the interior hole 100% clear
        if (fElapsed < 110L) {
            val a = (1f - fElapsed / 110f) * 0.45f
            fillPaint.color = applyAlpha(0xFFFFFFFF.toInt(), a)
            canvas.drawPath(mattePath, fillPaint)
        }

        // Crisp illuminated reticle ring pulsing softly around the clear spotlight hole
        val pulseR = spotRadius * (0.99f + 0.03f * sin(progress * PI * 3.0).toFloat())
        strokePaint.shader = null
        strokePaint.color = applyAlpha(theme.accentColor, 0.94f)
        strokePaint.strokeWidth = 7f * scale
        canvas.drawCircle(spotX, spotY, pulseR, strokePaint)

        dashedPaint.color = 0xFFFFFFFF.toInt()
        dashedPaint.strokeWidth = 4.5f * scale
        dashedPaint.pathEffect = if (((fElapsed / 140L) % 2L) == 0L) dashEffectA else dashEffectB
        canvas.drawCircle(spotX, spotY, pulseR + 12f * scale, dashedPaint)
        dashedPaint.pathEffect = null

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
        slotIndex: Int,
        hostAnchor: HostAnchor = HostAnchor.LOWER_LEFT_CORNER
    ) {
        val stampElapsed = clipElapsedMs - punchlineBeatMs
        if (stampElapsed < 0L || stampElapsed > 550L) return
        val scale = width / 1080f
        val u = (stampElapsed / 130f).coerceIn(0f, 1f)
        val spring = if (u < 1f) {
            val s = 1f - u
            1.18f - s * s * 0.56f
        } else {
            val fadeOut = ((stampElapsed - 410L) / 140f).coerceIn(0f, 1f)
            1.0f - fadeOut * 0.12f
        }
        val alpha = if (stampElapsed > 410L) {
            (1f - ((stampElapsed - 410L) / 140f)).coerceIn(0f, 1f)
        } else {
            1f
        }

        // Position stamp cleanly clear of side_list (left) & active host corner
        val cx = if (hostAnchor.centerXNorm > 0.5f) width * 0.48f else width * 0.62f
        val cy = headerBottom + (height - headerBottom) * 0.27f
        val angle = if (slotIndex % 2 == 0) -7.5f else 6.5f

        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(angle)
        canvas.scale(spring, spring)

        if (stamp == KineticStampType.RED_ARC) {
            strokePaint.shader = null
            strokePaint.color = applyAlpha(0xFF000000.toInt(), alpha * 0.90f)
            strokePaint.strokeWidth = 24f * scale
            rect.set(-185f * scale, -92f * scale, 185f * scale, 92f * scale)
            canvas.drawArc(rect, 25f, 315f * u.coerceAtLeast(0.25f), false, strokePaint)

            strokePaint.color = applyAlpha(0xFFEF4444.toInt(), alpha * 0.98f)
            strokePaint.strokeWidth = 15f * scale
            canvas.drawArc(rect, 25f, 315f * u.coerceAtLeast(0.25f), false, strokePaint)
        } else {
            val label = stamp.defaultText
            val fillCol = when (stamp) {
                KineticStampType.PEAK -> 0xFFFACC15.toInt()
                KineticStampType.WHY, KineticStampType.BRO -> 0xFFFACC15.toInt()
                else -> 0xFFEF4444.toInt()
            }
            val badgeBgCol = when (stamp) {
                KineticStampType.PEAK, KineticStampType.WHY, KineticStampType.BRO -> 0xFFEF4444.toInt()
                else -> 0xFFFACC15.toInt()
            }
            val rx = 192f * scale
            val ry = 88f * scale
            starburstPath.reset()
            val spikes = 12
            for (i in 0 until spikes * 2) {
                val ang = (i.toFloat() / (spikes * 2).toFloat()) * (2f * PI.toFloat())
                val mult = if (i % 2 == 0) 1.0f else 0.76f
                val px = cos(ang) * rx * mult
                val py = sin(ang) * ry * mult
                if (i == 0) starburstPath.moveTo(px, py) else starburstPath.lineTo(px, py)
            }
            starburstPath.close()

            fillPaint.shader = null
            fillPaint.color = applyAlpha(badgeBgCol, alpha * 0.95f)
            canvas.drawPath(starburstPath, fillPaint)
            strokePaint.shader = null
            strokePaint.color = applyAlpha(0xFF000000.toInt(), alpha)
            strokePaint.strokeWidth = 9f * scale
            canvas.drawPath(starburstPath, strokePaint)

            val sizePx = 114f * scale
            textStrokePaint.textSize = sizePx
            textStrokePaint.strokeWidth = 24f * scale
            textStrokePaint.color = applyAlpha(0xFF000000.toInt(), alpha)
            canvas.drawText(label, 0f, sizePx * 0.34f, textStrokePaint)

            textPaint.textSize = sizePx
            textPaint.color = applyAlpha(if (badgeBgCol == 0xFFFACC15.toInt()) 0xFFEF4444.toInt() else fillCol, alpha)
            canvas.drawText(label, 0f, sizePx * 0.34f, textPaint)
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
                // Crisp diagonal corner clusters (top-left & bottom-right) fading inward, no horizontal strip
                fillPaint.color = applyAlpha(theme.accentColor, 0.18f)
                val step = 34f * scale
                val maxDiag = 260f * scale
                for (row in 0 until 6) {
                    for (col in 0 until (6 - row)) {
                        val dx = (col + 0.5f) * step
                        val dy = (row + 0.5f) * step
                        val fade = (1f - (dx + dy) / maxDiag).coerceIn(0.18f, 1f)
                        val r = 5.4f * scale * fade
                        canvas.drawCircle(dx, headerBottom + dy, r, fillPaint)
                        canvas.drawCircle(width - dx, height - dy, r, fillPaint)
                    }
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

    fun drawVisualShieldMicroGrain(
        canvas: Canvas,
        width: Int,
        height: Int,
        headerBottom: Float,
        relativeTimeMs: Long
    ) {
        val scale = width / 1080f
        val vpH = height - headerBottom
        if (vpH <= 16f) return

        canvas.save()
        canvas.clipRect(0f, headerBottom, width.toFloat(), height.toFloat())
        fillPaint.shader = null
        val frameBucket = (relativeTimeMs / 42L).toInt()
        for (i in 0 until particleCount) {
            val jx = (((i * 89 + frameBucket * 211) and 1023) / 1023f)
            val jy = (((i * 151 + frameBucket * 347) and 1023) / 1023f)
            val px = jx * width
            val py = headerBottom + jy * vpH
            // Subtle ~1.5% alpha micro film-grain dither (4/255 = 1.57%)
            fillPaint.color = if (grainBright[i]) 0x05FFFFFF else 0x05000000
            canvas.drawCircle(px, py, grainR[i] * 0.48f * scale, fillPaint)
        }
        canvas.restore()
    }

    private fun applyAlpha(color: Int, factor: Float): Int {
        val baseA = (color ushr 24) and 0xFF
        val effA = (baseA * factor.coerceIn(0f, 1f)).toInt().coerceIn(0, 255)
        return (effA shl 24) or (color and 0x00FFFFFF)
    }
}
