package com.example.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import com.example.model.MemeOverlayStyle
import com.example.model.RankingFlashStyle
import com.example.model.RankingItem
import com.example.model.RankingMemeOverlay
import com.example.model.RhymeProject
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Zero-allocation V3.6 ("DOGEDOGRANKS Visual Engine") Canvas renderer for Ranking Mode.
 * Handles:
 * - Pre-decoded Meme Overlays (GHOST_BLEND, CUTAWAY_FULL, STICKER_POP, plus Layer-3 offline comic burst)
 * - White-Screen Kinetic Word-Pop Transition (white_intro_card) as TOPMOST layer
 * - Floating One-Liner Meme Hook (clip_caption / clip_caption_2) with zero box/pill
 * - Climax B&W Emoji Pop + White Bloom Flash (flash_style = WHITE_BLOOM)
 */
class RankingV36FxDrawer(
    private val displayBoldTypeface: Typeface = Typeface.DEFAULT_BOLD,
    private val bodyBoldTypeface: Typeface = Typeface.DEFAULT_BOLD
) {

    companion object {
        private val WORD_POP_COLORS = intArrayOf(
            0xFFFACC15.toInt(),
            0xFF38BDF8.toInt(),
            0xFFEF4444.toInt(),
            0xFFFFFFFF.toInt()
        )
        private val OFFLINE_FALLBACK_EMOJIS = arrayOf("💀", "🤯", "😭")

        fun isWhiteIntroCardActive(
            slot: RankingSlot?,
            relativeTimeMs: Long,
            autoTeaserEnabled: Boolean = false
        ): Boolean {
            if (slot == null || !slot.item.whiteIntroCard) return false
            if (autoTeaserEnabled && slot.displayOrderIndex == 0) return false
            val durMs = slot.item.whiteCardDurationMs.coerceIn(700, 1600).toLong()
            return relativeTimeMs >= slot.slotStartMs && relativeTimeMs < slot.slotStartMs + durMs
        }

        fun extractWhiteCardWords(item: RankingItem): List<String> {
            val hasCustomWords = item.whiteCardWords.isNotBlank()
            val fromCommentary = !hasCustomWords && item.commentary.isNotBlank()
            val raw = item.whiteCardWords.trim()
                .ifBlank { item.commentary.trim() }
                .ifBlank { item.label.replace('\n', ' ').trim() }
            if (raw.isEmpty()) return listOf("#${item.rank}")
            val tokens = raw.split(Regex("\\s+")).filter { it.isNotBlank() }
            if (tokens.isEmpty()) return listOf("#${item.rank}")
            return tokens.take(if (fromCommentary) 5 else 6)
        }

        fun findActiveMemeOverlay(
            slot: RankingSlot?,
            clipElapsedMs: Long,
            excludeHostCutaway: Boolean = true
        ): RankingMemeOverlay? {
            if (slot == null || clipElapsedMs < 0L) return null
            val overlays = slot.item.memeOverlays
            for (i in overlays.indices) {
                val ov = overlays[i]
                if (excludeHostCutaway && ov.style == MemeOverlayStyle.HOST_CUTAWAY_POP) continue
                val startMs = (ov.offsetSec.coerceAtLeast(0f) * 1000.0).toLong()
                val durMs = (ov.durationSec.coerceIn(0.25f, 5.0f) * 1000.0).toLong()
                if (clipElapsedMs in startMs until (startMs + durMs)) {
                    return ov
                }
            }
            return null
        }

        /**
         * Returns normalized progress [0f..1f] when a `host_cutaway_pop` meme overlay is active
         * on [slot] at [clipElapsedMs], or `-1f` when inactive.
         */
        fun computeHostCutawayPopProgress(slot: RankingSlot?, clipElapsedMs: Long): Float {
            if (slot == null || clipElapsedMs < 0L) return -1f
            val overlays = slot.item.memeOverlays
            for (i in overlays.indices) {
                val ov = overlays[i]
                if (ov.style != MemeOverlayStyle.HOST_CUTAWAY_POP) continue
                val startMs = (ov.offsetSec.coerceAtLeast(0f) * 1000.0).toLong()
                val durMs = (ov.durationSec.coerceIn(0.35f, 2.0f) * 1000.0).toLong()
                if (clipElapsedMs in startMs until (startMs + durMs)) {
                    return ((clipElapsedMs - startMs).toFloat() / durMs.toFloat()).coerceIn(0f, 1f)
                }
            }
            return -1f
        }
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val wordFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = displayBoldTypeface
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val wordStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        typeface = displayBoldTypeface
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val captionFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = bodyBoldTypeface
        textAlign = Paint.Align.CENTER
        color = 0xFFFFFFFF.toInt()
        isFakeBoldText = true
    }
    private val captionStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        typeface = bodyBoldTypeface
        textAlign = Paint.Align.CENTER
        color = 0xFF000000.toInt()
        isFakeBoldText = true
    }
    private val emojiPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }

    private val srcRect = Rect()
    private val dstRect = RectF()
    private val dstShadowRect = RectF()
    private val stickerClipPath = Path()
    private val burstPath = Path()

    private var cachedWordKey: String = ""
    private val cachedWords = ArrayList<String>(8)

    private var cachedCapKey: String = ""
    private val cachedCapLines = ArrayList<String>(4)
    private var lastCaptionShadowScale = -1f
    private var lastEmojiShadowScale = -1f

    fun drawMemeOverlays(
        canvas: Canvas,
        width: Int,
        height: Int,
        headerBottom: Float,
        slot: RankingSlot?,
        clipElapsedMs: Long,
        sideListRightX: Float,
        hostOnRightSide: Boolean,
        predecodedBitmaps: Map<String, Bitmap>,
        theme: HostTheme,
        relativeTimeMs: Long
    ) {
        val overlay = findActiveMemeOverlay(slot, clipElapsedMs, excludeHostCutaway = true) ?: return
        val startMs = (overlay.offsetSec.coerceAtLeast(0f) * 1000.0).toLong()
        val durMs = (overlay.durationSec.coerceIn(0.25f, 5.0f) * 1000.0).toLong().coerceAtLeast(250L)
        val elapsed = (clipElapsedMs - startMs).coerceIn(0L, durMs)
        val progress = (elapsed.toFloat() / durMs.toFloat()).coerceIn(0f, 1f)
        val scale = width / 1080f

        val bmp = overlay.resolvedUri?.let { predecodedBitmaps[it] }?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }

        canvas.save()
        canvas.clipRect(0f, headerBottom, width.toFloat(), height.toFloat())

        when (overlay.style) {
            MemeOverlayStyle.GHOST_BLEND -> {
                val baseOpacity = overlay.opacity.coerceIn(0.35f, 0.75f)
                val fadeEnv = computeSmoothEnvelope(elapsed, durMs, 90L)
                val zoom = 1.0f + 0.08f * progress
                if (bmp != null) {
                    bitmapPaint.alpha = (baseOpacity * fadeEnv * 255f).toInt().coerceIn(0, 255)
                    drawCenterCroppedBitmap(
                        canvas = canvas,
                        bmp = bmp,
                        left = 0f,
                        top = headerBottom,
                        right = width.toFloat(),
                        bottom = height.toFloat(),
                        zoom = zoom
                    )
                    bitmapPaint.alpha = 255
                } else {
                    drawOfflineProceduralMemeFallback(
                        canvas = canvas,
                        cx = width * 0.54f,
                        cy = headerBottom + (height - headerBottom) * 0.50f,
                        radius = 220f * scale * zoom,
                        alphaFactor = baseOpacity * fadeEnv,
                        theme = theme,
                        overlay = overlay,
                        slotIndex = slot?.displayOrderIndex ?: 0,
                        scale = scale
                    )
                }
            }
            MemeOverlayStyle.CUTAWAY_FULL -> {
                val zoom = 1.04f + 0.08f * progress
                if (bmp != null) {
                    fillPaint.color = 0xFF000000.toInt()
                    canvas.drawRect(0f, headerBottom, width.toFloat(), height.toFloat(), fillPaint)
                    bitmapPaint.alpha = 255
                    drawCenterCroppedBitmap(
                        canvas = canvas,
                        bmp = bmp,
                        left = 0f,
                        top = headerBottom,
                        right = width.toFloat(),
                        bottom = height.toFloat(),
                        zoom = zoom
                    )
                } else {
                    fillPaint.color = 0xFF090D16.toInt()
                    canvas.drawRect(0f, headerBottom, width.toFloat(), height.toFloat(), fillPaint)
                    drawOfflineProceduralMemeFallback(
                        canvas = canvas,
                        cx = width * 0.5f,
                        cy = headerBottom + (height - headerBottom) * 0.50f,
                        radius = 260f * scale * zoom,
                        alphaFactor = 1f,
                        theme = theme,
                        overlay = overlay,
                        slotIndex = slot?.displayOrderIndex ?: 0,
                        scale = scale
                    )
                }
            }
            MemeOverlayStyle.STICKER_POP -> {
                val stickerW = width * 0.38f
                val aspect = if (bmp != null) {
                    (bmp.height.toFloat() / bmp.width.coerceAtLeast(1).toFloat()).coerceIn(0.65f, 1.25f)
                } else {
                    0.92f
                }
                val stickerH = stickerW * aspect
                val spring = computeSpringPop(elapsed)
                val cx = if (hostOnRightSide) {
                    maxOf(sideListRightX + stickerW * 0.52f, width * 0.52f).coerceAtMost(width * 0.64f)
                } else {
                    maxOf(sideListRightX + stickerW * 0.45f, width * 0.62f).coerceAtMost(width * 0.72f)
                }
                val cy = (headerBottom + (height - headerBottom) * 0.66f)
                    .coerceIn(headerBottom + stickerH * 0.58f, height * 0.79f - stickerH * 0.45f)

                canvas.save()
                canvas.translate(cx, cy)
                canvas.scale(spring, spring)
                val halfW = stickerW * 0.5f
                val halfH = stickerH * 0.5f
                if (bmp != null) {
                    val radius = 22f * scale
                    dstShadowRect.set(-halfW + 8f * scale, -halfH + 10f * scale, halfW + 8f * scale, halfH + 10f * scale)
                    fillPaint.color = 0xAA000000.toInt()
                    canvas.drawRoundRect(dstShadowRect, radius, radius, fillPaint)

                    dstRect.set(-halfW, -halfH, halfW, halfH)
                    stickerClipPath.reset()
                    stickerClipPath.addRoundRect(dstRect, radius, radius, Path.Direction.CW)
                    canvas.save()
                    canvas.clipPath(stickerClipPath)
                    bitmapPaint.alpha = 255
                    drawCenterCroppedBitmap(
                        canvas = canvas,
                        bmp = bmp,
                        left = dstRect.left,
                        top = dstRect.top,
                        right = dstRect.right,
                        bottom = dstRect.bottom,
                        zoom = 1.02f
                    )
                    canvas.restore()

                    strokePaint.color = theme.accentColor
                    strokePaint.strokeWidth = 5f * scale
                    canvas.drawRoundRect(dstRect, radius, radius, strokePaint)
                } else {
                    drawOfflineProceduralMemeFallback(
                        canvas = canvas,
                        cx = 0f,
                        cy = 0f,
                        radius = stickerW * 0.48f,
                        alphaFactor = 1f,
                        theme = theme,
                        overlay = overlay,
                        slotIndex = (slot?.displayOrderIndex ?: 0) + (relativeTimeMs / 1000L).toInt(),
                        scale = scale
                    )
                }
                canvas.restore()
            }
            MemeOverlayStyle.HOST_CUTAWAY_POP -> Unit
        }

        canvas.restore()
    }

    fun drawWhiteIntroCardOverlay(
        canvas: Canvas,
        width: Int,
        height: Int,
        slot: RankingSlot?,
        relativeTimeMs: Long,
        autoTeaserEnabled: Boolean = false
    ) {
        if (slot == null || !isWhiteIntroCardActive(slot, relativeTimeMs, autoTeaserEnabled)) return
        val durMs = slot.item.whiteCardDurationMs.coerceIn(700, 1600).toLong()
        val elapsed = (relativeTimeMs - slot.slotStartMs).coerceIn(0L, durMs)
        val scale = width / 1080f

        val key = "${slot.item.id}|${slot.item.whiteCardWords}|${slot.item.commentary}|${slot.item.label}"
        if (cachedWordKey != key) {
            cachedWordKey = key
            cachedWords.clear()
            cachedWords.addAll(extractWhiteCardWords(slot.item))
        }
        val count = cachedWords.size.coerceAtLeast(1)
        val beatIdx = ((elapsed * count) / durMs).toInt().coerceIn(0, count - 1)
        val word = cachedWords[beatIdx]

        val beatStartMs = (beatIdx * durMs) / count
        val beatDurMs = (durMs / count).coerceAtLeast(80L)
        val beatProg = ((elapsed - beatStartMs).toFloat() / beatDurMs.toFloat()).coerceIn(0f, 1f)
        val popScale = when {
            beatProg < 0.28f -> 0.85f + 0.20f * (beatProg / 0.28f)
            beatProg < 0.62f -> 1.05f - 0.05f * ((beatProg - 0.28f) / 0.34f)
            else -> 1.0f
        }

        // Solid TOPMOST opaque #FFFFFF backdrop covering Top Bar & 1..N list cleanly
        fillPaint.color = Color.WHITE
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fillPaint)

        val maxW = width * 0.88f
        var textSize = 144f * scale
        wordFillPaint.textSize = textSize
        while (textSize > 64f * scale && wordFillPaint.measureText(word) > maxW) {
            textSize -= 6f * scale
            wordFillPaint.textSize = textSize
        }
        wordStrokePaint.textSize = textSize
        wordStrokePaint.strokeWidth = (textSize * 0.21f).coerceAtLeast(16f * scale)
        wordStrokePaint.color = Color.BLACK
        wordFillPaint.color = WORD_POP_COLORS[beatIdx % WORD_POP_COLORS.size]

        val fm = wordFillPaint.fontMetrics
        val cx = width * 0.5f
        val cy = height * 0.50f
        val baselineY = cy - (fm.ascent + fm.descent) * 0.5f

        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(popScale, popScale)
        canvas.translate(-cx, -cy)
        canvas.drawText(word, cx, baselineY, wordStrokePaint)
        canvas.drawText(word, cx, baselineY, wordFillPaint)
        canvas.restore()
    }

    fun drawClipCaption(
        canvas: Canvas,
        width: Int,
        height: Int,
        headerBottom: Float,
        slot: RankingSlot?,
        clipElapsedMs: Long,
        sideListVisible: Boolean,
        sideListRightX: Float
    ) {
        if (slot == null) return
        val item = slot.item
        val switchOffsetMs = when {
            item.clipCaption2OffsetSec >= 0f -> (item.clipCaption2OffsetSec * 1000.0).toLong()
            item.highlightBeatSec >= 0f -> (item.highlightBeatSec * 1000.0).toLong()
            else -> Long.MAX_VALUE
        }
        val usingSecond = item.clipCaption2.isNotBlank() && clipElapsedMs >= switchOffsetMs
        val rawCaption = (if (usingSecond) item.clipCaption2 else item.clipCaption).trim()
        if (rawCaption.isEmpty()) return

        val scale = width / 1080f
        if (kotlin.math.abs(lastCaptionShadowScale - scale) > 0.02f) {
            lastCaptionShadowScale = scale
            captionFillPaint.setShadowLayer(12f * scale, 0f, 5f * scale, 0xE6000000.toInt())
        }

        val popElapsed = if (usingSecond) (clipElapsedMs - switchOffsetMs).coerceAtLeast(0L) else clipElapsedMs.coerceAtLeast(0L)
        val popScale = if (popElapsed < 160L) {
            val u = popElapsed / 160f
            if (u < 0.55f) 0.86f + 0.20f * (u / 0.55f) else 1.06f - 0.06f * ((u - 0.55f) / 0.45f)
        } else 1.0f

        val maxWidth: Float
        val centerX: Float
        if (sideListVisible) {
            val safeLeft = maxOf(sideListRightX + 14f * scale, width * 0.34f)
            val safeRight = width * 0.94f
            maxWidth = (safeRight - safeLeft).coerceIn(width * 0.46f, width * 0.62f)
            centerX = ((safeLeft + safeRight) * 0.5f).coerceIn(width * 0.56f, width * 0.67f)
        } else {
            maxWidth = width * 0.84f
            centerX = width * 0.50f
        }

        var fontSize = if (sideListVisible) 52f * scale else 60f * scale
        captionFillPaint.textSize = fontSize
        val lines = getOrWrapCaptionLines(rawCaption, maxWidth, fontSize)
        if (lines.size > 2) {
            fontSize *= 0.84f
            captionFillPaint.textSize = fontSize
        }
        val finalLines = getOrWrapCaptionLines(rawCaption, maxWidth, fontSize)
        val drawCount = finalLines.size.coerceAtMost(2)
        if (drawCount <= 0) return

        captionFillPaint.textSize = fontSize
        captionStrokePaint.textSize = fontSize
        captionStrokePaint.strokeWidth = (fontSize * 0.27f).coerceAtLeast(10f * scale)

        val lineHeight = fontSize * 1.16f
        val vpH = (height.toFloat() - headerBottom).coerceAtLeast(100f)
        // Upper-middle safe zone (~18% below Top Bar edge, well clear of progress bar & left 1..N list)
        val topSafeY = headerBottom + vpH * 0.18f
        val blockCenterY = topSafeY + (drawCount - 1) * lineHeight * 0.5f

        canvas.save()
        canvas.translate(centerX, blockCenterY)
        canvas.scale(popScale, popScale)
        canvas.translate(-centerX, -blockCenterY)
        for (i in 0 until drawCount) {
            val lineText = finalLines[i]
            val baseline = topSafeY + i * lineHeight
            canvas.drawText(lineText, centerX, baseline, captionStrokePaint)
            canvas.drawText(lineText, centerX, baseline, captionFillPaint)
        }
        canvas.restore()
    }

    fun drawWhiteBloomFlash(
        canvas: Canvas,
        width: Int,
        height: Int,
        headerBottom: Float,
        slot: RankingSlot?,
        clipElapsedMs: Long,
        flashStyle: RankingFlashStyle,
        climaxBwWindow: LongRange?,
        hasTeaser: Boolean
    ) {
        if (flashStyle != RankingFlashStyle.WHITE_BLOOM || slot == null || clipElapsedMs < 0L) return
        var bloomAlpha = 0f

        // Transition cut-in bloom (160ms)
        if (slot.displayOrderIndex > 0 || hasTeaser) {
            if (clipElapsedMs in 0L until 160L) {
                val p = clipElapsedMs / 160f
                val inv = 1f - p
                bloomAlpha = max(bloomAlpha, 0.78f * inv * inv)
            }
        }

        // Climax beat bloom (190ms at highlight_beat_sec / climax_bw_drop anchor)
        val beatMs = climaxBwWindow?.first ?: if (slot.item.highlightBeatSec >= 0f) {
            (slot.item.highlightBeatSec * 1000.0).toLong()
        } else -1L
        if (beatMs >= 0L) {
            val beatElapsed = clipElapsedMs - beatMs
            if (beatElapsed in 0L until 190L) {
                val p = beatElapsed / 190f
                val inv = 1f - p
                bloomAlpha = max(bloomAlpha, 0.84f * inv * inv)
            }
        }

        if (bloomAlpha > 0.01f) {
            fillPaint.color = applyAlpha(Color.WHITE, bloomAlpha)
            canvas.drawRect(0f, headerBottom, width.toFloat(), height.toFloat(), fillPaint)
        }
    }

    fun drawClimaxBwEmojiPop(
        canvas: Canvas,
        width: Int,
        height: Int,
        headerBottom: Float,
        slot: RankingSlot?,
        clipElapsedMs: Long,
        climaxBwWindow: LongRange?
    ) {
        if (slot == null || climaxBwWindow == null || clipElapsedMs !in climaxBwWindow) return
        val emoji = slot.item.climaxEmoji.trim().ifBlank { "💀" }
        val scale = width / 1080f
        if (kotlin.math.abs(lastEmojiShadowScale - scale) > 0.02f) {
            lastEmojiShadowScale = scale
            emojiPaint.setShadowLayer(22f * scale, 0f, 6f * scale, 0xEE000000.toInt())
        }
        val elapsed = (clipElapsedMs - climaxBwWindow.first).coerceAtLeast(0L)
        val pop = computeSpringPop(elapsed)
        val cx = width * 0.5f
        val cy = headerBottom + (height - headerBottom) * 0.48f

        emojiPaint.textSize = 148f * scale
        val fm = emojiPaint.fontMetrics
        val baseline = cy - (fm.ascent + fm.descent) * 0.5f

        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(pop, pop)
        canvas.translate(-cx, -cy)
        canvas.drawText(emoji, cx, baseline, emojiPaint)
        canvas.restore()
    }

    private fun drawOfflineProceduralMemeFallback(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        alphaFactor: Float,
        theme: HostTheme,
        overlay: RankingMemeOverlay,
        slotIndex: Int,
        scale: Float
    ) {
        val points = 14
        burstPath.reset()
        for (i in 0 until points * 2) {
            val angle = (i.toFloat() / (points * 2f)) * (2f * PI.toFloat())
            val r = if (i % 2 == 0) radius else radius * 0.68f
            val px = cx + cos(angle) * r
            val py = cy + sin(angle) * r
            if (i == 0) burstPath.moveTo(px, py) else burstPath.lineTo(px, py)
        }
        burstPath.close()

        fillPaint.color = applyAlpha(theme.accentColor, 0.92f * alphaFactor)
        canvas.drawPath(burstPath, fillPaint)
        strokePaint.color = applyAlpha(Color.BLACK, alphaFactor)
        strokePaint.strokeWidth = 8f * scale
        canvas.drawPath(burstPath, strokePaint)

        val emoji = pickEmojiForOverlay(overlay, slotIndex)
        emojiPaint.textSize = radius * 0.92f
        emojiPaint.alpha = (alphaFactor * 255f).toInt().coerceIn(0, 255)
        val fm = emojiPaint.fontMetrics
        val baseline = cy - (fm.ascent + fm.descent) * 0.5f
        canvas.drawText(emoji, cx, baseline, emojiPaint)
        emojiPaint.alpha = 255
    }

    private fun pickEmojiForOverlay(overlay: RankingMemeOverlay, slotIndex: Int): String {
        val p = overlay.prompt.lowercase()
        return when {
            p.contains("skull") || p.contains("dead") || p.contains("fail") -> "💀"
            p.contains("shock") || p.contains("mind") || p.contains("wtf") -> "🤯"
            p.contains("cry") || p.contains("sob") || p.contains("sad") -> "😭"
            else -> OFFLINE_FALLBACK_EMOJIS[(slotIndex + overlay.id.hashCode().ushr(1)) % OFFLINE_FALLBACK_EMOJIS.size]
        }
    }

    private fun drawCenterCroppedBitmap(
        canvas: Canvas,
        bmp: Bitmap,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        zoom: Float
    ) {
        val dstW = (right - left).coerceAtLeast(1f)
        val dstH = (bottom - top).coerceAtLeast(1f)
        val srcW = bmp.width.toFloat()
        val srcH = bmp.height.toFloat()
        val dstAspect = dstW / dstH
        val srcAspect = srcW / srcH

        val cropW: Float
        val cropH: Float
        if (srcAspect > dstAspect) {
            cropH = srcH / zoom.coerceAtLeast(1f)
            cropW = cropH * dstAspect
        } else {
            cropW = srcW / zoom.coerceAtLeast(1f)
            cropH = cropW / dstAspect
        }
        val halfW = (cropW * 0.5f).coerceAtMost(srcW * 0.5f)
        val halfH = (cropH * 0.5f).coerceAtMost(srcH * 0.5f)
        val midX = srcW * 0.5f
        val midY = srcH * 0.5f
        srcRect.set(
            (midX - halfW).toInt().coerceIn(0, bmp.width - 1),
            (midY - halfH).toInt().coerceIn(0, bmp.height - 1),
            (midX + halfW).toInt().coerceIn(1, bmp.width),
            (midY + halfH).toInt().coerceIn(1, bmp.height)
        )
        dstRect.set(left, top, right, bottom)
        canvas.drawBitmap(bmp, srcRect, dstRect, bitmapPaint)
    }

    private fun getOrWrapCaptionLines(text: String, maxWidth: Float, fontSizePx: Float): List<String> {
        val key = "$text|${maxWidth.toInt()}|${fontSizePx.toInt()}"
        if (cachedCapKey == key && cachedCapLines.isNotEmpty()) {
            return cachedCapLines
        }
        cachedCapKey = key
        cachedCapLines.clear()
        val words = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return cachedCapLines

        captionFillPaint.textSize = fontSizePx
        val sb = StringBuilder()
        for (w in words) {
            val cand = if (sb.isEmpty()) w else "$sb $w"
            if (sb.isNotEmpty() && captionFillPaint.measureText(cand) > maxWidth) {
                cachedCapLines.add(sb.toString())
                sb.clear()
                sb.append(w)
            } else {
                if (sb.isNotEmpty()) sb.append(' ')
                sb.append(w)
            }
        }
        if (sb.isNotEmpty()) cachedCapLines.add(sb.toString())
        return cachedCapLines
    }

    private fun computeSmoothEnvelope(elapsedMs: Long, durMs: Long, fadeMs: Long): Float {
        val fadeIn = (elapsedMs.toFloat() / fadeMs.toFloat()).coerceIn(0f, 1f)
        val fadeOut = ((durMs - elapsedMs).toFloat() / fadeMs.toFloat()).coerceIn(0f, 1f)
        return minOf(fadeIn, fadeOut).coerceIn(0f, 1f)
    }

    private fun computeSpringPop(elapsedMs: Long): Float {
        if (elapsedMs >= 200L) return 1f
        val u = (elapsedMs.toFloat() / 200f).coerceIn(0f, 1f)
        return if (u < 0.55f) {
            0.65f + 0.44f * (u / 0.55f)
        } else {
            1.09f - 0.09f * ((u - 0.55f) / 0.45f)
        }
    }

    private fun applyAlpha(color: Int, alphaFraction: Float): Int {
        val baseA = (color ushr 24) and 0xFF
        val a = ((if (baseA == 0) 255 else baseA) * alphaFraction.coerceIn(0f, 1f)).toInt().coerceIn(0, 255)
        return (a shl 24) or (color and 0x00FFFFFF)
    }
}
