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
import com.example.model.PostClipMemeZoomStyle
import com.example.model.RankingFlashStyle
import com.example.model.RankingFocusCalloutType
import com.example.model.RankingItem
import com.example.model.RankingMemeOverlay
import com.example.model.RhymeProject
import com.example.parser.ColorSpanTextParser
import com.example.parser.EmojiRunSplitter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToLong
import kotlin.math.sin

/**
 * Zero-allocation V3.6 / V3.7 Visual Engine Canvas renderer for Ranking Mode.
 */
class RankingV36FxDrawer(
    private val displayBoldTypeface: Typeface = Typeface.DEFAULT_BOLD,
    private val captionBoldTypeface: Typeface = Typeface.DEFAULT_BOLD,
    private val watermarkBoldTypeface: Typeface = Typeface.DEFAULT_BOLD
) {

    companion object {
        private val WORD_POP_COLORS = intArrayOf(
            0xFFFACC15.toInt(), // Yellow
            0xFF38BDF8.toInt(), // Cyan
            0xFF4ADE80.toInt(), // Green
            0xFFEF4444.toInt(), // Red
            0xFFFFFFFF.toInt()  // White
        )
        private val KINETIC_BOTTOM_COLORS = intArrayOf(
            0xFFFFFFFF.toInt(), // White
            0xFFFACC15.toInt(), // Yellow
            0xFF38BDF8.toInt(), // Cyan
            0xFF4ADE80.toInt()  // Green
        )
        private val OFFLINE_FALLBACK_EMOJIS = arrayOf("💀", "🤯", "😭")
        private val WORD_SPLIT_REGEX = Regex("[\\s\\u2014\\u2013-]+")

        fun effectiveWhiteCardDurationMs(slot: RankingSlot?, ttsSpeed: Float = 1.12f): Long {
            if (slot == null || !slot.item.whiteIntroCard) return 0L
            if (slot.hasWhiteIntroPhase) return slot.phaseADurationMs
            return RankingTimelinePlan.resolvePhaseADurationMs(slot.item, slot.displayOrderIndex, false, ttsSpeed)
        }

        fun isWhiteIntroCardActive(
            slot: RankingSlot?,
            relativeTimeMs: Long,
            autoTeaserEnabled: Boolean = false
        ): Boolean = RankingTimelinePlan.isInWhiteCardIntroPhase(slot, relativeTimeMs, autoTeaserEnabled)

        fun splitUppercasePreservingEmoji(rawText: String, fallback: String = ""): List<String> {
            val cleaned = rawText.trim().ifBlank { fallback.trim() }
            if (cleaned.isEmpty()) return emptyList()
            val tokens = cleaned.split(WORD_SPLIT_REGEX).filter { it.isNotBlank() }
            if (tokens.isEmpty()) return emptyList()
            return tokens.map { token ->
                if (EmojiRunSplitter.containsEmoji(token)) {
                    val sb = StringBuilder(token.length)
                    for (run in EmojiRunSplitter.splitRuns(token)) {
                        sb.append(if (run.isEmoji) run.text else run.text.uppercase(Locale.US))
                    }
                    sb.toString()
                } else {
                    token.uppercase(Locale.US)
                }
            }
        }

        fun extractWhiteCardWords(item: RankingItem): List<String> {
            val raw = item.whiteCardWords.trim()
                .ifBlank { item.commentary.trim() }
                .ifBlank { item.label.replace('\n', ' ').trim() }
            val words = splitUppercasePreservingEmoji(raw)
            return if (words.isEmpty()) listOf("#${item.rank}") else words
        }

        fun extractKineticWords(text: String): List<String> = splitUppercasePreservingEmoji(text)

        fun resolveEffectiveMemeWindowMs(
            overlay: RankingMemeOverlay,
            clipDurationMs: Long
        ): LongRange {
            val startMs = (overlay.offsetSec.coerceAtLeast(0f) * 1000.0).roundToLong()
            val baseDurMs = (overlay.durationSec.coerceIn(0.25f, 5.0f) * 1000.0).roundToLong().coerceAtLeast(250L)
            var endMs = startMs + baseDurMs
            if (overlay.style == MemeOverlayStyle.CUTAWAY_FULL && clipDurationMs > 0L) {
                if (startMs >= clipDurationMs) return LongRange.EMPTY
                val clampedEnd = endMs.coerceAtMost(clipDurationMs)
                endMs = if (clipDurationMs - clampedEnd <= 350L) {
                    clipDurationMs
                } else {
                    clampedEnd
                }
            }
            return if (endMs > startMs) startMs until endMs else LongRange.EMPTY
        }

        fun findActiveMemeOverlay(
            slot: RankingSlot?,
            clipElapsedMs: Long,
            excludeHostCutaway: Boolean = true
        ): RankingMemeOverlay? {
            if (slot == null || clipElapsedMs < 0L) return null
            val clipDurMs = slot.item.clipDurationMs
            val overlays = slot.item.memeOverlays
            for (i in overlays.indices) {
                val ov = overlays[i]
                if (excludeHostCutaway && ov.style == MemeOverlayStyle.HOST_CUTAWAY_POP) continue
                val window = resolveEffectiveMemeWindowMs(ov, clipDurMs)
                if (!window.isEmpty() && clipElapsedMs in window) {
                    return ov
                }
            }
            return null
        }

        fun isCutawayFullActive(slot: RankingSlot?, clipElapsedMs: Long): Boolean {
            val active = findActiveMemeOverlay(slot, clipElapsedMs, excludeHostCutaway = true) ?: return false
            return active.style == MemeOverlayStyle.CUTAWAY_FULL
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
                val startMs = (ov.offsetSec.coerceAtLeast(0f) * 1000.0).roundToLong()
                val durMs = (ov.durationSec.coerceIn(0.35f, 2.0f) * 1000.0).roundToLong()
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
    }
    private val wordStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        typeface = displayBoldTypeface
        textAlign = Paint.Align.CENTER
    }
    private val captionFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = captionBoldTypeface
        textAlign = Paint.Align.CENTER
        color = 0xFFFFFFFF.toInt()
    }
    private val captionStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        typeface = captionBoldTypeface
        textAlign = Paint.Align.CENTER
        color = 0xFF000000.toInt()
    }
    private val emojiPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }
    private val watermarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = watermarkBoldTypeface
        textAlign = Paint.Align.CENTER
        color = 0x8CFFFFFF.toInt() // 0.55 opacity clean white
    }
    private val watermarkStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        typeface = watermarkBoldTypeface
        textAlign = Paint.Align.CENTER
        color = 0xA6000000.toInt() // 0.65 opacity black outline
    }
    private val calloutArrowPath = Path()

    private val srcRect = Rect()
    private val dstRect = RectF()
    private val dstShadowRect = RectF()
    private val stickerClipPath = Path()
    private val burstPath = Path()

    private var cachedWordKey: String = ""
    private val cachedWords = ArrayList<String>(16)
    private val cachedWhiteWordEndsMs = LongArray(64)
    private var cachedWhiteWordEndsCount: Int = 0

    private var cachedKineticKey: String = ""
    private val cachedKineticWords = ArrayList<String>(16)
    private val cachedKineticWordEndsMs = LongArray(64)
    private var cachedKineticWordEndsCount: Int = 0

    private var cachedCapKey: String = ""
    private val cachedCapLines = ArrayList<String>(4)
    private val scratchUnits = ArrayList<String>(24)
    private val scratchTokens = ArrayList<String>(24)
    private var lastCaptionShadowScale = -1f
    private var lastEmojiShadowScale = -1f
    private var lastWatermarkShadowScale = -1f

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
        val window = resolveEffectiveMemeWindowMs(overlay, slot?.item?.clipDurationMs ?: Long.MAX_VALUE)
        if (window.isEmpty()) return
        val startMs = window.first
        val durMs = (window.last + 1L - window.first).coerceAtLeast(250L)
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
        autoTeaserEnabled: Boolean = false,
        ttsSpeed: Float = 1.12f
    ) {
        if (slot == null || !isWhiteIntroCardActive(slot, relativeTimeMs, autoTeaserEnabled)) return
        val durMs = effectiveWhiteCardDurationMs(slot, ttsSpeed).coerceAtLeast(1L)
        val elapsed = (relativeTimeMs - slot.slotStartMs).coerceIn(0L, durMs - 1L)
        val scale = width / 1080f

        val key = "${slot.item.id}|${slot.item.whiteCardWords}|${slot.item.commentary}|${slot.item.label}|$durMs"
        if (cachedWordKey != key) {
            cachedWordKey = key
            cachedWords.clear()
            cachedWords.addAll(extractWhiteCardWords(slot.item))
            cachedWhiteWordEndsCount = RankingTimelinePlan.fillWeightedWordEndTimes(
                words = cachedWords,
                totalDurationMs = durMs,
                outEndsMs = cachedWhiteWordEndsMs
            )
        }
        val count = cachedWhiteWordEndsCount.coerceAtLeast(1)
        val beatIdx = RankingTimelinePlan.activeWordIndexAt(elapsed, cachedWhiteWordEndsMs, cachedWhiteWordEndsCount)
            .coerceIn(0, cachedWords.lastIndex.coerceAtLeast(0))
        val word = cachedWords.getOrNull(beatIdx) ?: "#${slot.item.rank}"

        val beatStartMs = if (beatIdx == 0) 0L else cachedWhiteWordEndsMs[beatIdx - 1]
        val beatEndMs = if (beatIdx < cachedWhiteWordEndsCount) cachedWhiteWordEndsMs[beatIdx] else durMs
        val beatDurMs = (beatEndMs - beatStartMs).coerceAtLeast(1L)
        val beatProg = ((elapsed - beatStartMs).toFloat() / beatDurMs.toFloat()).coerceIn(0f, 1f)
        val popScale = when {
            beatProg < 0.30f -> 0.84f + 0.22f * (beatProg / 0.30f)
            beatProg < 0.65f -> 1.06f - 0.06f * ((beatProg - 0.30f) / 0.35f)
            else -> 1.0f
        }

        // Solid TOPMOST opaque #FFFFFF backdrop covering Top Bar & 1..N list cleanly
        fillPaint.shader = null
        fillPaint.color = Color.WHITE
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fillPaint)

        val maxW = width * 0.86f
        var textSize = 140f * scale
        wordFillPaint.textSize = textSize
        while (textSize > 56f * scale && wordFillPaint.measureText(word) > maxW) {
            textSize -= 5f * scale
            wordFillPaint.textSize = textSize
        }
        wordStrokePaint.textSize = textSize
        wordStrokePaint.strokeWidth = (textSize * 0.14f).coerceIn(14f * scale, 18f * scale)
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
        if (EmojiRunSplitter.containsEmoji(word)) {
            drawSingleCenteredTextWithEmojiRuns(canvas, word, cx, baselineY, wordFillPaint, wordStrokePaint)
        } else {
            canvas.drawText(word, cx, baselineY, wordStrokePaint)
            canvas.drawText(word, cx, baselineY, wordFillPaint)
        }
        canvas.restore()
    }

    fun drawKineticBottomCaptions(
        canvas: Canvas,
        width: Int,
        height: Int,
        slot: RankingSlot?,
        relativeTimeMs: Long,
        ttsSpeed: Float = 1.12f,
        clipElapsedMs: Long = -1L
    ) {
        if (slot == null || slot.item.whiteIntroCard) return
        if (!RankingTimelinePlan.isInPhaseBClip(slot, relativeTimeMs)) return
        val commentary = slot.item.commentary.trim()
        if (commentary.isEmpty()) return

        val wordList = extractKineticWords(commentary)
        val rawWordCount = wordList.size
        if (rawWordCount == 0) return

        val ttsDurMs = RankingTimelinePlan.scaleTtsDurationMs(slot.item.commentaryDurationMs, ttsSpeed)
            .takeIf { it > 0L }
            ?: (rawWordCount * 380L).coerceIn(1000L, 4500L)

        val kineticKey = "${slot.item.id}|$commentary|$ttsDurMs"
        if (cachedKineticKey != kineticKey) {
            cachedKineticKey = kineticKey
            cachedKineticWords.clear()
            cachedKineticWords.addAll(wordList)
            cachedKineticWordEndsCount = RankingTimelinePlan.fillWeightedWordEndTimes(
                words = cachedKineticWords,
                totalDurationMs = ttsDurMs,
                outEndsMs = cachedKineticWordEndsMs
            )
        }
        val count = cachedKineticWordEndsCount
        if (count == 0) return

        val elapsed = relativeTimeMs - slot.clipStartMs
        if (elapsed < 0L || elapsed >= ttsDurMs) return

        val wordIdx = RankingTimelinePlan.activeWordIndexAt(elapsed, cachedKineticWordEndsMs, count)
            .coerceIn(0, cachedKineticWords.lastIndex.coerceAtLeast(0))
        val word = cachedKineticWords[wordIdx]

        val wordStartMs = if (wordIdx == 0) 0L else cachedKineticWordEndsMs[wordIdx - 1]
        val wordEndMs = cachedKineticWordEndsMs[wordIdx]
        val wordDurMs = (wordEndMs - wordStartMs).coerceAtLeast(1L)
        val prog = ((elapsed - wordStartMs).toFloat() / wordDurMs.toFloat()).coerceIn(0f, 1f)
        val popScale = when {
            prog < 0.25f -> 0.84f + 0.22f * (prog / 0.25f)
            prog < 0.55f -> 1.06f - 0.06f * ((prog - 0.25f) / 0.30f)
            else -> 1.0f
        }

        val scale = width / 1080f
        val maxW = width * 0.86f
        var textSize = 84f * scale
        wordFillPaint.textSize = textSize
        while (textSize > 44f * scale && wordFillPaint.measureText(word) > maxW) {
            textSize -= 4f * scale
            wordFillPaint.textSize = textSize
        }
        wordStrokePaint.textSize = textSize
        wordStrokePaint.strokeWidth = 12f * scale
        wordStrokePaint.color = Color.BLACK
        wordFillPaint.color = KINETIC_BOTTOM_COLORS[wordIdx % KINETIC_BOTTOM_COLORS.size]

        // Collision Guard: nudge up to Y=0.62 if active focus_callout sits in lower zone (y > 0.62f)
        val fc = slot.item.focusCallout
        val focusCollides = if (fc != null && clipElapsedMs >= 0L) {
            val fcStartMs = (fc.startSec * 1000.0).roundToLong()
            val fcEndMs = (fc.endSec * 1000.0).roundToLong()
            clipElapsedMs in fcStartMs until fcEndMs && fc.y > 0.62f
        } else {
            false
        }

        val fm = wordFillPaint.fontMetrics
        val cx = width * 0.5f
        val cy = if (focusCollides) height * 0.62f else height * 0.74f
        val baselineY = cy - (fm.ascent + fm.descent) * 0.5f

        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(popScale, popScale)
        canvas.translate(-cx, -cy)
        if (EmojiRunSplitter.containsEmoji(word)) {
            drawSingleCenteredTextWithEmojiRuns(canvas, word, cx, baselineY, wordFillPaint, wordStrokePaint)
        } else {
            canvas.drawText(word, cx, baselineY, wordStrokePaint)
            canvas.drawText(word, cx, baselineY, wordFillPaint)
        }
        canvas.restore()
    }

    fun drawPostClipMemeOverlay(
        canvas: Canvas,
        width: Int,
        height: Int,
        headerBottom: Float,
        slot: RankingSlot?,
        relativeTimeMs: Long,
        predecodedBitmaps: Map<String, Bitmap>,
        theme: HostTheme
    ) {
        if (slot == null || !RankingTimelinePlan.isInPostClipMemePhase(slot, relativeTimeMs)) return
        val pm = slot.item.postClipMeme ?: return
        val durMs = slot.phaseCDurationMs.coerceAtLeast(100L)
        val elapsed = (relativeTimeMs - slot.phaseCStartMs).coerceIn(0L, durMs)
        val progress = (elapsed.toFloat() / durMs.toFloat()).coerceIn(0f, 1f)
        val scale = width / 1080f

        val bmp = pm.resolvedUri?.let { predecodedBitmaps[it] }
            ?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }

        var shakeTx = 0f
        var shakeTy = 0f
        val zoom = when (pm.zoomStyle) {
            PostClipMemeZoomStyle.PUNCH_IN -> 1.04f + 0.10f * progress
            PostClipMemeZoomStyle.SHAKE_POP -> {
                val spring = computeSpringPop(elapsed)
                if (elapsed < 260L) {
                    val u = elapsed / 260f
                    val damp = (1f - u) * (1f - u)
                    shakeTx = (14f * scale * damp * sin(u * PI * 6.0)).toFloat()
                    shakeTy = (10f * scale * damp * cos(u * PI * 5.0)).toFloat()
                }
                1.06f * spring
            }
        }

        canvas.save()
        canvas.clipRect(0f, headerBottom, width.toFloat(), height.toFloat())
        fillPaint.shader = null
        fillPaint.color = if (bmp != null) 0xFF000000.toInt() else 0xFF090D16.toInt()
        canvas.drawRect(0f, headerBottom, width.toFloat(), height.toFloat(), fillPaint)

        if (bmp != null) {
            bitmapPaint.alpha = 255
            drawCenterCroppedBitmap(
                canvas = canvas,
                bmp = bmp,
                left = shakeTx,
                top = headerBottom + shakeTy,
                right = width.toFloat() + shakeTx,
                bottom = height.toFloat() + shakeTy,
                zoom = zoom
            )
        } else {
            val syntheticOverlay = RankingMemeOverlay(
                img = pm.img,
                prompt = pm.prompt,
                style = MemeOverlayStyle.CUTAWAY_FULL
            )
            drawOfflineProceduralMemeFallback(
                canvas = canvas,
                cx = width * 0.5f + shakeTx,
                cy = headerBottom + (height - headerBottom) * 0.50f + shakeTy,
                radius = 270f * scale * zoom,
                alphaFactor = 1f,
                theme = theme,
                overlay = syntheticOverlay,
                slotIndex = slot.displayOrderIndex,
                scale = scale
            )
        }

        // Entry 120ms WHITE_BLOOM flash at B -> C cut
        if (elapsed in 0L until 120L) {
            val p = elapsed / 120f
            val inv = 1f - p
            fillPaint.shader = null
            fillPaint.color = applyAlpha(Color.WHITE, 0.85f * inv * inv)
            canvas.drawRect(0f, headerBottom, width.toFloat(), height.toFloat(), fillPaint)
        }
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
        sideListRightX: Float,
        cleanMinimalFrame: Boolean = false
    ) {
        if (slot == null) return
        val item = slot.item
        val switchOffsetMs = when {
            item.clipCaption2OffsetSec >= 0f -> (item.clipCaption2OffsetSec * 1000.0).roundToLong()
            item.highlightBeatSec >= 0f -> (item.highlightBeatSec * 1000.0).roundToLong()
            else -> Long.MAX_VALUE
        }
        val usingSecond = item.clipCaption2.isNotBlank() && clipElapsedMs >= switchOffsetMs
        // Auto-suppress clip_caption_2 if remaining Phase B duration after switch offset is < 0.55s
        if (usingSecond && (item.clipDurationMs - switchOffsetMs) < 550L) return
        val rawCaption = (if (usingSecond) item.clipCaption2 else item.clipCaption).trim()
        if (rawCaption.isEmpty()) return

        val scale = width / 1080f
        if (abs(lastCaptionShadowScale - scale) > 0.02f) {
            lastCaptionShadowScale = scale
            captionFillPaint.setShadowLayer(8f * scale, 0f, 3.5f * scale, 0xCC000000.toInt())
        }

        val popElapsed = if (usingSecond) (clipElapsedMs - switchOffsetMs).coerceAtLeast(0L) else clipElapsedMs.coerceAtLeast(0L)
        val popScale = if (popElapsed < 160L) {
            val u = popElapsed / 160f
            if (u < 0.55f) 0.86f + 0.20f * (u / 0.55f) else 1.06f - 0.06f * ((u - 0.55f) / 0.45f)
        } else 1.0f

        val maxWidth: Float
        val centerX: Float
        if (cleanMinimalFrame) {
            // True-center above lowered 1..N side list with strict 84% width cap
            maxWidth = width * 0.84f
            centerX = width * 0.50f
        } else if (sideListVisible) {
            val safeLeft = maxOf(sideListRightX + 14f * scale, width * 0.34f)
            val safeRight = width * 0.94f
            maxWidth = (safeRight - safeLeft).coerceIn(width * 0.46f, minOf(width * 0.62f, width * 0.84f))
            centerX = ((safeLeft + safeRight) * 0.5f).coerceIn(width * 0.56f, width * 0.67f)
        } else {
            maxWidth = width * 0.84f
            centerX = width * 0.50f
        }

        var fontSize = if (cleanMinimalFrame || !sideListVisible) 52f * scale else 48f * scale
        val minSingleLineSize = if (cleanMinimalFrame) 34f * scale else 36f * scale
        captionFillPaint.textSize = fontSize
        // Step down gently to keep caption on ONE crisp line whenever possible
        while (fontSize > minSingleLineSize && captionFillPaint.measureText(rawCaption) > maxWidth) {
            fontSize -= 2f * scale
            captionFillPaint.textSize = fontSize
        }

        val finalLines = getOrWrapCaptionLinesBalanced(rawCaption, maxWidth, fontSize)
        val drawCount = finalLines.size.coerceAtMost(2)
        if (drawCount <= 0) return

        captionFillPaint.textSize = fontSize
        captionStrokePaint.textSize = fontSize
        captionStrokePaint.strokeWidth = if (cleanMinimalFrame) {
            (fontSize * 0.17f).coerceIn(7f * scale, 9.5f * scale)
        } else {
            (fontSize * 0.22f).coerceAtLeast(8.5f * scale)
        }

        val lineHeight = fontSize * 1.16f
        val hasCustomCaptionY = abs(item.captionY - 0.215f) > 0.001f
        val topSafeY = if (cleanMinimalFrame || hasCustomCaptionY) {
            val bandCenterY = height * item.captionY.coerceIn(0.175f, 0.775f)
            maxOf(
                headerBottom + fontSize * 0.65f,
                bandCenterY - ((drawCount - 1) * lineHeight * 0.5f) + fontSize * 0.32f
            )
        } else {
            val vpH = (height.toFloat() - headerBottom).coerceAtLeast(100f)
            headerBottom + vpH * 0.18f
        }
        val blockCenterY = topSafeY + (drawCount - 1) * lineHeight * 0.5f

        canvas.save()
        canvas.translate(centerX, blockCenterY)
        canvas.scale(popScale, popScale)
        canvas.translate(-centerX, -blockCenterY)
        for (i in 0 until drawCount) {
            val lineText = finalLines[i]
            val baseline = topSafeY + i * lineHeight
            if (EmojiRunSplitter.containsEmoji(lineText)) {
                drawSingleCenteredTextWithEmojiRuns(canvas, lineText, centerX, baseline, captionFillPaint, captionStrokePaint)
            } else {
                canvas.drawText(lineText, centerX, baseline, captionStrokePaint)
                canvas.drawText(lineText, centerX, baseline, captionFillPaint)
            }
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
        if (slot == null || clipElapsedMs < 0L) return
        var bloomAlpha = 0f

        // Transition cut-in bloom (160ms) when flash_style == WHITE_BLOOM
        if (flashStyle == RankingFlashStyle.WHITE_BLOOM && (slot.displayOrderIndex > 0 || hasTeaser)) {
            if (clipElapsedMs in 0L until 160L) {
                val p = clipElapsedMs / 160f
                val inv = 1f - p
                bloomAlpha = max(bloomAlpha, 0.78f * inv * inv)
            }
        }

        // Climax beat bloom (190ms at highlight_beat_sec / climax_bw_drop entry)
        val beatMs = climaxBwWindow?.first ?: if (flashStyle == RankingFlashStyle.WHITE_BLOOM && slot.item.highlightBeatSec >= 0f) {
            (slot.item.highlightBeatSec * 1000.0).roundToLong()
        } else -1L
        if (beatMs >= 0L) {
            val beatElapsed = clipElapsedMs - beatMs
            if (beatElapsed in 0L until 190L) {
                val p = beatElapsed / 190f
                val inv = 1f - p
                bloomAlpha = max(bloomAlpha, 0.86f * inv * inv)
            }
        }

        if (bloomAlpha > 0.01f) {
            fillPaint.shader = null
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
        if (abs(lastEmojiShadowScale - scale) > 0.02f) {
            lastEmojiShadowScale = scale
            emojiPaint.setShadowLayer(26f * scale, 0f, 4f * scale, 0xCCFFFFFF.toInt())
        }
        val elapsed = (clipElapsedMs - climaxBwWindow.first).coerceAtLeast(0L)
        val pop = computeSpringPop(elapsed)
        val cx = width * 0.5f
        val cy = headerBottom + (height - headerBottom) * 0.48f

        emojiPaint.textSize = 152f * scale
        val fm = emojiPaint.fontMetrics
        val baseline = cy - (fm.ascent + fm.descent) * 0.5f

        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(pop, pop)
        canvas.translate(-cx, -cy)
        // Soft radial halo aura behind centered climax emoji
        fillPaint.shader = null
        fillPaint.color = 0x38FFFFFF
        canvas.drawCircle(cx, cy, 108f * scale, fillPaint)
        fillPaint.color = 0x22000000
        canvas.drawCircle(cx, cy, 128f * scale, fillPaint)
        emojiPaint.alpha = 255
        canvas.drawText(emoji, cx, baseline, emojiPaint)
        canvas.restore()
    }

    fun drawFocusCallout(
        canvas: Canvas,
        width: Int,
        height: Int,
        headerBottom: Float,
        slot: RankingSlot?,
        clipElapsedMs: Long,
        cleanMinimalFrame: Boolean = false
    ) {
        val fc = slot?.item?.focusCallout ?: return
        if (clipElapsedMs < 0L) return
        val startMs = (fc.startSec.coerceAtLeast(0f) * 1000.0).roundToLong()
        val endMs = (fc.endSec.coerceAtLeast(fc.startSec + 0.15f) * 1000.0).roundToLong()
        if (clipElapsedMs !in startMs until endMs) return

        val scale = width / 1080f
        val elapsed = clipElapsedMs - startMs
        val spring = computeSpringPop(elapsed)
        val pulse = 1f + 0.04f * sin(elapsed * 0.014).toFloat()
        val totalScale = spring * pulse
        val calloutColor = ColorSpanTextParser.parseHexColor(fc.colorHex, 0xFFEF4444.toInt())

        val vpRect = RankingLayoutHelper.computeVideoViewportRect(width, height, cleanMinimalFrame)
        val cx = vpRect.left + fc.x.coerceIn(0f, 1f) * vpRect.width()
        val cy = vpRect.top + fc.y.coerceIn(0f, 1f) * vpRect.height()
        val baseStroke = fc.strokeWidth.coerceIn(2f, 32f) * scale
        val sizeFactor = (fc.radius.coerceIn(0.03f, 0.45f) / 0.14f).coerceIn(0.55f, 2.2f)

        canvas.save()
        canvas.clipRect(vpRect.left, vpRect.top, vpRect.right, vpRect.bottom)
        canvas.translate(cx, cy)
        canvas.scale(totalScale, totalScale)

        when (fc.type) {
            RankingFocusCalloutType.CIRCLE -> {
                if (fc.rx > 0.001f || fc.ry > 0.001f) {
                    val halfW = (if (fc.rx > 0.001f) fc.rx else fc.radius).coerceIn(0.03f, 0.45f) * vpRect.width()
                    val halfH = (if (fc.ry > 0.001f) fc.ry else fc.radius).coerceIn(0.03f, 0.45f) * vpRect.height()
                    dstRect.set(-halfW, -halfH, halfW, halfH)
                    strokePaint.shader = null
                    strokePaint.color = 0xDD000000.toInt()
                    strokePaint.strokeWidth = baseStroke * 1.65f
                    canvas.drawOval(dstRect, strokePaint)

                    strokePaint.color = calloutColor
                    strokePaint.strokeWidth = baseStroke
                    canvas.drawOval(dstRect, strokePaint)

                    dstShadowRect.set(
                        -halfW - 12f * scale,
                        -halfH - 12f * scale,
                        halfW + 12f * scale,
                        halfH + 12f * scale
                    )
                    strokePaint.color = applyAlpha(calloutColor, 0.42f)
                    strokePaint.strokeWidth = (baseStroke * 0.45f).coerceAtLeast(3f * scale)
                    canvas.drawOval(dstShadowRect, strokePaint)
                } else {
                    val r = fc.radius.coerceIn(0.03f, 0.45f) * vpRect.width()
                    strokePaint.shader = null
                    strokePaint.color = 0xDD000000.toInt()
                    strokePaint.strokeWidth = baseStroke * 1.65f
                    canvas.drawCircle(0f, 0f, r, strokePaint)

                    strokePaint.color = calloutColor
                    strokePaint.strokeWidth = baseStroke
                    canvas.drawCircle(0f, 0f, r, strokePaint)

                    strokePaint.color = applyAlpha(calloutColor, 0.42f)
                    strokePaint.strokeWidth = (baseStroke * 0.45f).coerceAtLeast(3f * scale)
                    canvas.drawCircle(0f, 0f, r + 14f * scale, strokePaint)
                }
            }
            RankingFocusCalloutType.ARROW -> {
                val arrowScale = scale * sizeFactor
                calloutArrowPath.reset()
                calloutArrowPath.moveTo(0f, 0f)
                calloutArrowPath.lineTo(44f * arrowScale, -18f * arrowScale)
                calloutArrowPath.lineTo(30f * arrowScale, -32f * arrowScale)
                calloutArrowPath.lineTo(86f * arrowScale, -88f * arrowScale)
                calloutArrowPath.lineTo(68f * arrowScale, -106f * arrowScale)
                calloutArrowPath.lineTo(12f * arrowScale, -50f * arrowScale)
                calloutArrowPath.lineTo(-2f * arrowScale, -64f * arrowScale)
                calloutArrowPath.close()

                canvas.save()
                canvas.rotate(fc.angle - 45f)
                strokePaint.shader = null
                strokePaint.color = 0xFF000000.toInt()
                strokePaint.strokeWidth = baseStroke * 1.4f
                canvas.drawPath(calloutArrowPath, strokePaint)

                fillPaint.shader = null
                fillPaint.color = calloutColor
                canvas.drawPath(calloutArrowPath, fillPaint)
                canvas.restore()
            }
            RankingFocusCalloutType.QUESTION -> {
                val qSize = 112f * scale * sizeFactor
                wordFillPaint.textSize = qSize
                wordStrokePaint.textSize = qSize
                wordStrokePaint.strokeWidth = baseStroke * 1.55f
                wordStrokePaint.color = 0xFF000000.toInt()
                wordFillPaint.color = calloutColor
                val fm = wordFillPaint.fontMetrics
                val baseY = -(fm.ascent + fm.descent) * 0.5f

                fillPaint.shader = null
                fillPaint.color = 0x88000000.toInt()
                canvas.drawCircle(0f, 0f, 58f * scale * sizeFactor, fillPaint)
                canvas.drawText("?", 0f, baseY, wordStrokePaint)
                canvas.drawText("?", 0f, baseY, wordFillPaint)
            }
        }

        canvas.restore()
    }

    fun drawBrandWatermark(
        canvas: Canvas,
        width: Int,
        height: Int,
        watermarkText: String
    ) {
        val clean = watermarkText.trim()
        if (clean.isEmpty()) return
        val scale = width / 1080f
        if (abs(lastWatermarkShadowScale - scale) > 0.02f) {
            lastWatermarkShadowScale = scale
            watermarkPaint.setShadowLayer(6f * scale, 0f, 2f * scale, 0x88000000.toInt())
        }
        val textSize = 28f * scale
        val y = height * 0.79f
        watermarkStrokePaint.textSize = textSize
        watermarkStrokePaint.strokeWidth = 3.5f * scale
        watermarkStrokePaint.color = 0xA6000000.toInt()
        watermarkPaint.textSize = textSize
        watermarkPaint.color = 0x8CFFFFFF.toInt() // 0.55 opacity clean white
        canvas.drawText(clean, width * 0.5f, y, watermarkStrokePaint)
        canvas.drawText(clean, width * 0.5f, y, watermarkPaint)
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

    private fun drawSingleCenteredTextWithEmojiRuns(
        canvas: Canvas,
        text: String,
        centerX: Float,
        baselineY: Float,
        fillPaintArg: Paint,
        strokePaintArg: Paint
    ) {
        val runs = EmojiRunSplitter.splitRuns(text)
        emojiPaint.typeface = fillPaintArg.typeface
        emojiPaint.textSize = fillPaintArg.textSize
        emojiPaint.alpha = 255
        var totalW = 0f
        for (i in runs.indices) {
            val run = runs[i]
            totalW += if (run.isEmoji) emojiPaint.measureText(run.text) else fillPaintArg.measureText(run.text)
        }
        var cursorX = centerX - totalW * 0.5f
        val savedFillAlign = fillPaintArg.textAlign
        val savedStrokeAlign = strokePaintArg.textAlign
        val savedEmojiAlign = emojiPaint.textAlign
        fillPaintArg.textAlign = Paint.Align.LEFT
        strokePaintArg.textAlign = Paint.Align.LEFT
        emojiPaint.textAlign = Paint.Align.LEFT
        for (i in runs.indices) {
            val run = runs[i]
            if (run.isEmoji) {
                canvas.drawText(run.text, cursorX, baselineY, emojiPaint)
                cursorX += emojiPaint.measureText(run.text)
            } else {
                canvas.drawText(run.text, cursorX, baselineY, strokePaintArg)
                canvas.drawText(run.text, cursorX, baselineY, fillPaintArg)
                cursorX += fillPaintArg.measureText(run.text)
            }
        }
        fillPaintArg.textAlign = savedFillAlign
        strokePaintArg.textAlign = savedStrokeAlign
        emojiPaint.textAlign = savedEmojiAlign
    }

    /**
     * Wraps captions to at most 2 lines with balanced line lengths and ZERO single-word / standalone-emoji orphans on line 2.
     */
    fun getOrWrapCaptionLinesBalanced(text: String, maxWidth: Float, fontSizePx: Float): List<String> {
        val key = "$text|${maxWidth.toInt()}|${fontSizePx.toInt()}"
        if (cachedCapKey == key && cachedCapLines.isNotEmpty()) {
            return cachedCapLines
        }
        cachedCapKey = key
        cachedCapLines.clear()
        captionFillPaint.textSize = fontSizePx
        if (captionFillPaint.measureText(text) <= maxWidth) {
            cachedCapLines.add(text)
            return cachedCapLines
        }

        scratchTokens.clear()
        var start = -1
        for (i in text.indices) {
            if (text[i].isWhitespace()) {
                if (start >= 0) {
                    scratchTokens.add(text.substring(start, i))
                    start = -1
                }
            } else if (start < 0) {
                start = i
            }
        }
        if (start >= 0) scratchTokens.add(text.substring(start))
        if (scratchTokens.isEmpty()) return cachedCapLines

        // Bind standalone trailing emoji (e.g. "🔥") to preceding word so an emoji NEVER sits alone on line 2
        scratchUnits.clear()
        for (i in scratchTokens.indices) {
            val tok = scratchTokens[i]
            val isPureEmoji = EmojiRunSplitter.containsEmoji(tok) &&
                EmojiRunSplitter.splitRuns(tok).all { it.isEmoji }
            if (isPureEmoji && scratchUnits.isNotEmpty()) {
                val lastIdx = scratchUnits.lastIndex
                scratchUnits[lastIdx] = "${scratchUnits[lastIdx]} $tok"
            } else {
                scratchUnits.add(tok)
            }
        }

        val unitCount = scratchUnits.size
        if (unitCount <= 1) {
            cachedCapLines.add(scratchUnits.firstOrNull() ?: text)
            return cachedCapLines
        }

        // Balanced split search prioritizing line2Words >= 2 (no 1-word orphan on line 2 when >= 3 units)
        var bestSplit = -1
        var bestDiff = Float.MAX_VALUE
        val minLine2Units = if (unitCount >= 3) 2 else 1
        for (pass in 0..1) {
            val reqLine2 = if (pass == 0) minLine2Units else 1
            for (k in 1..(unitCount - reqLine2)) {
                val line1 = joinUnitsRange(0, k)
                val line2 = joinUnitsRange(k, unitCount)
                val w1 = captionFillPaint.measureText(line1)
                val w2 = captionFillPaint.measureText(line2)
                if (pass == 0 && (w1 > maxWidth || w2 > maxWidth)) continue
                val diff = abs(w1 - w2)
                if (diff < bestDiff) {
                    bestDiff = diff
                    bestSplit = k
                }
            }
            if (bestSplit > 0) break
        }

        if (bestSplit <= 0) {
            // Single unit or awkward overflow fallback -> keep on 1 line rather than making a 1-word orphan
            cachedCapLines.add(text)
        } else {
            cachedCapLines.add(joinUnitsRange(0, bestSplit))
            cachedCapLines.add(joinUnitsRange(bestSplit, unitCount))
        }
        return cachedCapLines
    }

    private fun joinUnitsRange(from: Int, until: Int): String {
        val sb = StringBuilder()
        for (i in from until until) {
            if (i > from) sb.append(' ')
            sb.append(scratchUnits[i])
        }
        return sb.toString()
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
