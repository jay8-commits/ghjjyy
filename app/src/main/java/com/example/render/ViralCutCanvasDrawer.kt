package com.example.render

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RectF
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.model.AspectRatioMode
import com.example.model.CardTheme
import com.example.model.CommentaryStyle
import com.example.model.PipCorner
import com.example.model.ProjectMode
import com.example.model.RankingItem
import com.example.model.RankingOrder
import com.example.model.RankingStyle
import com.example.model.ReactionLayout
import com.example.model.RecapColorPreset
import com.example.model.RecapFraming
import com.example.model.RecapScene
import com.example.model.RhymeLine
import com.example.model.RhymePage
import com.example.model.RhymeProject
import com.example.model.RhymeToken
import com.example.parser.ColorSpanTextParser
import com.example.parser.MovieRecapDurationFitter
import com.example.ui.theme.RhymeColors
import kotlin.math.roundToInt

data class RankingSlot(
    val displayOrderIndex: Int,
    val item: RankingItem,
    val flashStartMs: Long,
    val slotStartMs: Long,
    val clipStartMs: Long,
    val slotEndMs: Long
) {
    val hasIntroHold: Boolean get() = clipStartMs > slotStartMs
    val hasFlash: Boolean get() = slotStartMs > flashStartMs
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
        val ordered = orderedItems(project)
        val flashMs = project.rankingFlashMs.toLong().coerceIn(0L, 350L)
        var cursorMs = 0L
        return ordered.mapIndexed { idx, item ->
            val flashStart = cursorMs
            val slotFlash = if (idx > 0 && flashMs > 0L) flashMs else 0L
            val start = flashStart + slotFlash
            val introDur = if (
                project.rankingCommentaryStyle == CommentaryStyle.INTRO_BEFORE_CLIP &&
                !item.commentaryTtsPath.isNullOrBlank() &&
                item.commentaryDurationMs > 0L
            ) {
                item.commentaryDurationMs
            } else {
                0L
            }
            val clipStart = start + introDur
            val end = clipStart + item.clipDurationMs
            cursorMs = end
            RankingSlot(
                displayOrderIndex = idx,
                item = item,
                flashStartMs = flashStart,
                slotStartMs = start,
                clipStartMs = clipStart,
                slotEndMs = end
            )
        }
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
    private val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val progressAccentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val emptyHintPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val clearPaint = Paint().apply {
        xfermode = android.graphics.PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    }

    private val cardRect = RectF()
    private val pillRect = RectF()
    private val markerRect = RectF()

    private data class WordUnit(
        val fullWord: String,
        val isWhitespace: Boolean,
        val tokens: List<RhymeToken>,
        val tokenCharStarts: IntArray,
        val tokenCharEnds: IntArray
    )

    private data class VisualLine(
        val sourceLine: RhymeLine,
        val words: List<WordUnit>
    )

    private data class MeasuredPageLayout(
        val pageId: String,
        val cardWidth: Float,
        val cardHeight: Float,
        val fontSizePx: Float,
        val lineHeightPx: Float,
        val visualLines: List<VisualLine>,
        val spaceWidthPx: Float
    )

    private var cachedLayoutKey: String = ""
    private var cachedLayout: MeasuredPageLayout? = null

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
        val scale = width / 1080f
        val splitRatio = project.splitRatio.coerceIn(0.50f, 0.65f)
        val splitY = height * splitRatio

        val introOffsetMs = if (!project.optionalIntroTtsPath.isNullOrBlank() && project.optionalIntroDurationMs > 0L) {
            project.optionalIntroDurationMs
        } else {
            0L
        }
        val lyricTimeMs = (relativeTimeMs - introOffsetMs).coerceAtLeast(0L)

        // 1. Top Zone Outer Background (#0A0C10)
        bgPaint.color = 0xFF0A0C10.toInt()
        canvas.drawRect(0f, 0f, width.toFloat(), splitY, bgPaint)

        // 2. Header Block (Y = 90..205 scaled)
        val padLeft = 48f * scale
        val padRight = 64f * scale
        val headerTop = 90f * scale

        val badgeText = project.badge.ifBlank { "RHYME CHECK" }.uppercase()
        badgePaint.typeface = jetBrainsMonoBold
        badgePaint.textSize = 23f * scale
        badgePaint.color = 0xFFFDE047.toInt()
        val badgeTextW = badgePaint.measureText(badgeText)
        val pillPadH = 20f * scale
        val pillHeight = 46f * scale
        val pillWidth = badgeTextW + pillPadH * 2f
        val pillRight = width - padRight
        val pillLeft = pillRight - pillWidth
        val pillTop = headerTop + 4f * scale
        pillRect.set(pillLeft, pillTop, pillRight, pillTop + pillHeight)

        pillBgPaint.color = 0xFF161B26.toInt()
        pillBorderPaint.color = 0xFFFDE047.toInt()
        pillBorderPaint.strokeWidth = 2f * scale
        canvas.drawRoundRect(pillRect, 23f * scale, 23f * scale, pillBgPaint)
        canvas.drawRoundRect(pillRect, 23f * scale, 23f * scale, pillBorderPaint)

        val badgeMetrics = badgePaint.fontMetrics
        val badgeBaseline = pillRect.centerY() - (badgeMetrics.ascent + badgeMetrics.descent) / 2f
        canvas.drawText(badgeText, pillLeft + pillPadH, badgeBaseline, badgePaint)

        if (project.watermark.isNotBlank()) {
            watermarkPaint.typeface = plusJakartaMedium
            watermarkPaint.textSize = 20f * scale
            watermarkPaint.color = 0xFF94A3B8.toInt()
            val wmW = watermarkPaint.measureText(project.watermark)
            canvas.drawText(
                project.watermark,
                pillRight - wmW,
                pillRect.bottom + 28f * scale,
                watermarkPaint
            )
        }

        val maxHeaderTextWidth = (pillLeft - 20f * scale - padLeft).coerceAtLeast(160f * scale)
        emceePaint.typeface = spaceGroteskBold
        emceePaint.textSize = 46f * scale
        emceePaint.color = 0xFFF8FAFC.toInt()
        val emceeText = ellipsize(project.emcee.ifBlank { "EMCEE" }, emceePaint, maxHeaderTextWidth)
        val emceeMetrics = emceePaint.fontMetrics
        val emceeBaseline = headerTop - emceeMetrics.ascent
        canvas.drawText(emceeText, padLeft, emceeBaseline, emceePaint)

        titlePaint.typeface = plusJakartaMedium
        titlePaint.textSize = 25f * scale
        titlePaint.color = 0xFF94A3B8.toInt()
        val titleText = ellipsize(project.title, titlePaint, maxHeaderTextWidth)
        val titleBaseline = emceeBaseline + 36f * scale
        canvas.drawText(titleText, padLeft, titleBaseline, titlePaint)

        // 3. Full-Verse Accumulating Rhyme Highlighter Card
        val cardTop = 215f * scale
        val cardBottom = (splitY - 22f * scale).coerceAtLeast(cardTop + 120f * scale)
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

        if (introOffsetMs > 0L && relativeTimeMs < introOffsetMs && project.optionalIntroNarration.isNotBlank()) {
            drawBottomCaptionPill(
                canvas = canvas,
                width = width,
                centerY = splitY + (height - splitY) * 0.72f,
                scale = scale,
                text = project.optionalIntroNarration,
                accentColor = 0xFFFDE047.toInt()
            )
        }

        val dividerHeight = (4f * scale).coerceAtLeast(2f)
        dividerPaint.color = 0xFF262C3B.toInt()
        canvas.drawRect(0f, splitY - dividerHeight, width.toFloat(), splitY, dividerPaint)

        val clipDur = project.clipDurationMs.coerceAtLeast(1L)
        val progressFraction = (relativeTimeMs.toFloat() / clipDur.toFloat()).coerceIn(0f, 1f)
        progressAccentPaint.color = 0xFFFDE047.toInt()
        canvas.drawRect(0f, splitY - dividerHeight, width * progressFraction, splitY, progressAccentPaint)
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
        val headerBottom = (350f * scale).coerceAtMost(height * 0.22f)

        val slots = RankingTimelineHelper.buildTimeline(project)
        val activeSlot = RankingTimelineHelper.resolveActiveSlot(slots, relativeTimeMs)
        val isBlackFlash = RankingTimelineHelper.isInBlackFlash(activeSlot, relativeTimeMs)

        // Black flash cut over video viewport (Y = 350..1920) while header & list stay visible
        if (isBlackFlash) {
            bgPaint.color = 0xFF000000.toInt()
            canvas.drawRect(0f, headerBottom, width.toFloat(), height.toFloat(), bgPaint)
        }

        // Top pure-black header bar (Y = 0 to 350px, ~18% height, solid #000000)
        bgPaint.color = 0xFF000000.toInt()
        canvas.drawRect(0f, 0f, width.toFloat(), headerBottom, bgPaint)

        // Centered 2-line multi-color title inside top header bar (with safe platform top clearance)
        val line1Raw = project.rankingTitleLine1.ifBlank { project.title }
        val line2Raw = project.rankingTitleLine2
        val maxTitleW = width - 88f * scale
        val safeTopY = 92f * scale
        val availHeaderH = (headerBottom - safeTopY - 18f * scale).coerceAtLeast(60f * scale)
        val baseTitleSize = if (line2Raw.isNotBlank()) (availHeaderH * 0.36f).coerceIn(32f * scale, 56f * scale)
        else (availHeaderH * 0.48f).coerceIn(36f * scale, 62f * scale)

        val line1BaselineOffset = if (line2Raw.isNotBlank()) -baseTitleSize * 0.58f else 0f
        val headerCenterY = safeTopY + availHeaderH * 0.52f

        if (line1Raw.isNotBlank()) {
            drawCenteredMultiColorSpans(
                canvas = canvas,
                rawText = line1Raw,
                centerX = width / 2f,
                baselineY = headerCenterY + line1BaselineOffset,
                maxWidth = maxTitleW,
                baseTextSize = baseTitleSize,
                typeface = spaceGroteskBold,
                defaultColor = 0xFFFFFFFF.toInt(),
                strokeWidthPx = 0f
            )
        }
        if (line2Raw.isNotBlank()) {
            drawCenteredMultiColorSpans(
                canvas = canvas,
                rawText = line2Raw,
                centerX = width / 2f,
                baselineY = headerCenterY + baseTitleSize * 0.72f,
                maxWidth = maxTitleW,
                baseTextSize = baseTitleSize,
                typeface = spaceGroteskBold,
                defaultColor = 0xFFFACC15.toInt(),
                strokeWidthPx = 0f
            )
        }

        if (project.watermark.isNotBlank()) {
            watermarkPaint.typeface = plusJakartaMedium
            watermarkPaint.textSize = 20f * scale
            watermarkPaint.color = 0xCCE2E8F0.toInt()
            val wmW = watermarkPaint.measureText(project.watermark)
            canvas.drawText(project.watermark, width - 44f * scale - wmW, headerBottom - 12f * scale, watermarkPaint)
        }

        // Map slot number -> RankingSlot
        val slotByNumber = slots.associateBy { it.item.rank }
        val totalSlots = maxOf(
            project.rankingTotalSlots,
            slots.maxOfOrNull { it.item.rank } ?: 1
        ).coerceIn(1, 10)

        if (project.rankingStyle == RankingStyle.SIDE_LIST) {
            // Persistent Left-Side Outlined List (X = 48px, Y = 430..1420 scaled)
            val listX = 48f * scale
            val listTop = 430f * scale
            val listBottom = 1420f * scale
            val rowSpacing = ((listBottom - listTop) / totalSlots.toFloat()).coerceIn(66f * scale, 156f * scale)
            val numberTextSize = (rowSpacing * 0.44f).coerceIn(32f * scale, 48f * scale)
            val labelTextSize = (rowSpacing * 0.40f).coerceIn(28f * scale, 44f * scale)
            val strokeW = (11f * scale).coerceAtLeast(5f)

            for (slotNum in 1..totalSlots) {
                val matchingSlot = slotByNumber[slotNum]
                val revealed = matchingSlot != null && RankingTimelineHelper.isRankRevealed(matchingSlot, relativeTimeMs)
                val isActive = matchingSlot != null && activeSlot?.item?.id == matchingSlot.item.id && revealed
                val yCenter = listTop + (slotNum - 1) * rowSpacing + rowSpacing * 0.45f

                val numColor = when {
                    revealed && matchingSlot != null -> ColorSpanTextParser.parseHexColor(matchingSlot.item.colorHex, 0xFFFDE047.toInt())
                    else -> 0xFFFFFFFF.toInt()
                }
                val numStr = "$slotNum."
                drawStrokedText(
                    canvas = canvas,
                    text = numStr,
                    x = listX,
                    baselineY = yCenter,
                    textSize = numberTextSize,
                    typeface = spaceGroteskBold,
                    fillColor = if (isActive) 0xFFFFFFFF.toInt() else numColor,
                    strokeColor = 0xFF000000.toInt(),
                    strokeWidthPx = strokeW
                )

                if (revealed && matchingSlot != null) {
                    lyricPaint.typeface = plusJakartaBold
                    lyricPaint.textSize = numberTextSize
                    val numWidth = lyricPaint.measureText("$slotNum. ")
                    val labelX = listX + numWidth + 8f * scale
                    val maxLabelW = (width - 130f * scale - labelX).coerceAtLeast(120f)
                    val labelColor = ColorSpanTextParser.parseHexColor(matchingSlot.item.colorHex, 0xFFFDE047.toInt())
                    val subLines = matchingSlot.item.label.split('\n').take(2)
                    val subOffset = if (subLines.size > 1) labelTextSize * 1.05f else 0f
                    val startSubY = yCenter - (subOffset * 0.35f)
                    subLines.forEachIndexed { lineIdx, rawSub ->
                        lyricPaint.textSize = labelTextSize
                        val trimmedSub = ellipsize(rawSub.trim(), lyricPaint, maxLabelW)
                        drawStrokedText(
                            canvas = canvas,
                            text = trimmedSub,
                            x = labelX,
                            baselineY = startSubY + lineIdx * (labelTextSize * 1.08f),
                            textSize = labelTextSize,
                            typeface = plusJakartaBold,
                            fillColor = labelColor,
                            strokeColor = 0xFF000000.toInt(),
                            strokeWidthPx = strokeW
                        )
                    }
                }
            }

            // Optional 0.6s Center Pop Intro for newly revealed rank
            if (project.rankingCenterPopIntro &&
                activeSlot != null &&
                RankingTimelineHelper.isRankRevealed(activeSlot, relativeTimeMs) &&
                relativeTimeMs < activeSlot.slotStartMs + 600L
            ) {
                val popProgress = ((relativeTimeMs - activeSlot.slotStartMs) / 600f).coerceIn(0f, 1f)
                val popAlpha = if (popProgress > 0.75f) (1f - (popProgress - 0.75f) / 0.25f) else 1f
                val popColor = ColorSpanTextParser.parseHexColor(activeSlot.item.colorHex, 0xFFFDE047.toInt())
                val popText = "#${activeSlot.item.rank}  ${activeSlot.item.label.replace('\n', ' ')}"
                drawCenteredStrokedText(
                    canvas = canvas,
                    text = ellipsize(popText, spaceGroteskBoldPaint(54f * scale), width - 120f * scale),
                    centerX = width / 2f,
                    baselineY = headerBottom + 130f * scale,
                    textSize = 54f * scale,
                    typeface = spaceGroteskBold,
                    fillColor = applyAlpha(popColor, popAlpha),
                    strokeColor = applyAlpha(0xFF000000.toInt(), popAlpha),
                    strokeWidthPx = 13f * scale
                )
            }
        } else {
            // LEVEL_CALLOUT Center Style (Y = 430px centered)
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

        // Optional Intro Hold Banner or Commentary Caption near bottom safe zone
        if (activeSlot != null && !isBlackFlash) {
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
            } else if (activeSlot.item.commentary.isNotBlank() &&
                relativeTimeMs < activeSlot.clipStartMs + activeSlot.item.commentaryDurationMs.coerceAtLeast(2500L)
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

        val clipDur = project.clipDurationMs.coerceAtLeast(1L)
        val frac = (relativeTimeMs.toFloat() / clipDur.toFloat()).coerceIn(0f, 1f)
        progressAccentPaint.color = 0xFFFDE047.toInt()
        canvas.drawRect(0f, headerBottom - 5f * scale, width * frac, headerBottom, progressAccentPaint)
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
        strokeWidthPx: Float
    ) {
        val spans = ColorSpanTextParser.parse(rawText, defaultColor)
        if (spans.isEmpty()) return
        val fullPlain = spans.joinToString("") { it.text }
        var fittedSize = baseTextSize
        lyricPaint.typeface = typeface
        while (fittedSize > baseTextSize * 0.55f) {
            lyricPaint.textSize = fittedSize
            if (lyricPaint.measureText(fullPlain) <= maxWidth) break
            fittedSize -= baseTextSize * 0.06f
        }
        lyricPaint.textSize = fittedSize
        val totalW = lyricPaint.measureText(fullPlain)
        var cursorX = centerX - totalW / 2f

        for (span in spans) {
            if (strokeWidthPx > 0f) {
                strokeTextPaint.typeface = typeface
                strokeTextPaint.textSize = fittedSize
                strokeTextPaint.color = 0xFF000000.toInt()
                strokeTextPaint.strokeWidth = strokeWidthPx
                canvas.drawText(span.text, cursorX, baselineY, strokeTextPaint)
            }
            lyricPaint.color = span.colorInt
            canvas.drawText(span.text, cursorX, baselineY, lyricPaint)
            cursorX += lyricPaint.measureText(span.text)
        }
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
        strokeTextPaint.typeface = typeface
        strokeTextPaint.textSize = textSize
        strokeTextPaint.color = strokeColor
        strokeTextPaint.strokeWidth = strokeWidthPx
        canvas.drawText(text, x, baselineY, strokeTextPaint)

        lyricPaint.typeface = typeface
        lyricPaint.textSize = textSize
        lyricPaint.color = fillColor
        canvas.drawText(text, x, baselineY, lyricPaint)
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
        val innerPadH = 34f * scale
        val innerPadV = 28f * scale
        val contentWidth = (cardRect.width() - innerPadH * 2f).coerceAtLeast(100f)
        val contentHeight = (cardRect.height() - innerPadV * 2f).coerceAtLeast(80f)

        val layout = getOrMeasurePageLayout(page, contentWidth, contentHeight, scale, fontScale)

        val baseTextColor = if (isLightCard) 0xFF111111.toInt() else 0xFFF8FAFC.toInt()
        val highlightedInkColor = 0xFF0F172A.toInt()

        lyricPaint.typeface = plusJakartaBold
        lyricPaint.textSize = layout.fontSizePx
        lyricPaint.color = applyAlpha(baseTextColor, pageAlpha)

        lyricHighlightInkPaint.typeface = plusJakartaBold
        lyricHighlightInkPaint.textSize = layout.fontSizePx
        lyricHighlightInkPaint.color = applyAlpha(highlightedInkColor, pageAlpha)

        val fm = lyricPaint.fontMetrics
        val textBoxHeight = fm.descent - fm.ascent
        val totalContentHeight = layout.visualLines.size * layout.lineHeightPx
        val verticalSlack = (contentHeight - totalContentHeight).coerceAtLeast(0f)
        val startTop = cardRect.top + innerPadV + (verticalSlack * 0.42f)

        canvas.save()
        canvas.clipRect(cardRect.left + 8f * scale, cardRect.top + 8f * scale, cardRect.right - 8f * scale, cardRect.bottom - 8f * scale)

        val padV = (layout.fontSizePx * 0.14f)
        val padH = (layout.fontSizePx * 0.10f)
        val cornerR = (layout.fontSizePx * 0.22f)

        layout.visualLines.forEachIndexed { visualIdx, vLine ->
            val lineTop = startTop + visualIdx * layout.lineHeightPx
            val baselineY = lineTop + (layout.lineHeightPx - textBoxHeight) / 2f - fm.ascent
            val isLineActive = showActiveUnderline &&
                relativeTimeMs >= vLine.sourceLine.startMs &&
                relativeTimeMs < vLine.sourceLine.endMs

            var cursorX = cardRect.left + innerPadH

            var totalLineWidth = 0f
            for (word in vLine.words) {
                totalLineWidth += if (word.isWhitespace) layout.spaceWidthPx else lyricPaint.measureText(word.fullWord)
            }

            if (isLineActive && totalLineWidth > 0f) {
                underlinePaint.color = applyAlpha(if (isLightCard) 0x33111111 else 0x44FDE047, pageAlpha)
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

                    val isFirstInWord = (tIdx == 0 || word.tokens[tIdx - 1].groupIndex == null || relativeTimeMs < word.tokens[tIdx - 1].triggerMs)
                    val isLastInWord = (tIdx == word.tokens.lastIndex || word.tokens[tIdx + 1].groupIndex == null || relativeTimeMs < word.tokens[tIdx + 1].triggerMs)

                    val leftExpand = if (isFirstInWord) padH else 1.0f * scale
                    val rightExpand = if (isLastInWord) padH else 1.0f * scale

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

                    val baseColor = RhymeColors.colorIntForGroup(group)
                    markerPaint.color = applyAlpha(baseColor, ease * pageAlpha)

                    if (isFirstInWord && isLastInWord) {
                        canvas.drawRoundRect(markerRect, cornerR, cornerR, markerPaint)
                    } else {
                        canvas.drawRoundRect(markerRect, cornerR * 0.45f, cornerR * 0.45f, markerPaint)
                    }
                }

                canvas.drawText(word.fullWord, cursorX, baselineY, lyricPaint)

                if (!isLightCard) {
                    for (tIdx in word.tokens.indices) {
                        val token = word.tokens[tIdx]
                        if (token.groupIndex == null || token.triggerMs < 0L || relativeTimeMs < token.triggerMs) continue
                        val cStart = word.tokenCharStarts[tIdx]
                        val cEnd = word.tokenCharEnds[tIdx]
                        val xStart = cursorX + if (cStart == 0) 0f else lyricPaint.measureText(word.fullWord, 0, cStart)
                        val xEnd = cursorX + lyricPaint.measureText(word.fullWord, 0, cEnd)
                        canvas.save()
                        canvas.clipRect(xStart - 1f, baselineY + fm.ascent - padV, xEnd + 1f, baselineY + fm.descent + padV)
                        canvas.drawText(word.fullWord, cursorX, baselineY, lyricHighlightInkPaint)
                        canvas.restore()
                    }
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

        val rawWordLines: List<Pair<RhymeLine, List<WordUnit>>> = page.lines.map { line ->
            val grouped = line.tokens.groupBy { it.wordGroupId }
            val units = grouped.values.map { tokenGroup ->
                val isSpace = tokenGroup.all { it.isWhitespace }
                val sb = StringBuilder()
                val starts = IntArray(tokenGroup.size)
                val ends = IntArray(tokenGroup.size)
                tokenGroup.forEachIndexed { idx, tok ->
                    starts[idx] = sb.length
                    sb.append(tok.text)
                    ends[idx] = sb.length
                }
                WordUnit(
                    fullWord = sb.toString(),
                    isWhitespace = isSpace,
                    tokens = tokenGroup,
                    tokenCharStarts = starts,
                    tokenCharEnds = ends
                )
            }
            line to units
        }

        lyricPaint.typeface = plusJakartaBold
        val chosenSize = (44f * scale * fontScale).coerceIn(24f * scale, 56f * scale)
        val minSize = 20f * scale
        val preferredMin = 28f * scale
        var bestLayout: MeasuredPageLayout? = null

        var candidate = chosenSize
        while (candidate >= minSize) {
            lyricPaint.textSize = candidate
            val lineHeight = candidate * 1.38f
            val spaceWidth = lyricPaint.measureText(" ")
            val wrapped = wrapLines(rawWordLines, contentWidth, spaceWidth)
            val totalH = wrapped.size * lineHeight
            if (totalH <= contentHeight || candidate <= minSize) {
                bestLayout = MeasuredPageLayout(
                    pageId = page.id,
                    cardWidth = contentWidth,
                    cardHeight = contentHeight,
                    fontSizePx = candidate,
                    lineHeightPx = lineHeight,
                    visualLines = wrapped,
                    spaceWidthPx = spaceWidth
                )
                break
            }
            candidate -= if (candidate > preferredMin) 2f * scale else 1.5f * scale
        }

        val finalLayout = bestLayout ?: MeasuredPageLayout(
            pageId = page.id,
            cardWidth = contentWidth,
            cardHeight = contentHeight,
            fontSizePx = minSize,
            lineHeightPx = minSize * 1.38f,
            visualLines = wrapLines(rawWordLines, contentWidth, lyricPaint.measureText(" ")),
            spaceWidthPx = lyricPaint.measureText(" ")
        )
        cachedLayoutKey = signature
        cachedLayout = finalLayout
        return finalLayout
    }

    private fun wrapLines(
        rawWordLines: List<Pair<RhymeLine, List<WordUnit>>>,
        maxWidth: Float,
        spaceWidth: Float
    ): List<VisualLine> {
        val result = mutableListOf<VisualLine>()
        for ((line, units) in rawWordLines) {
            if (units.isEmpty()) {
                result += VisualLine(line, emptyList())
                continue
            }
            var currentRow = mutableListOf<WordUnit>()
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
                    result += VisualLine(line, currentRow)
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
            if (currentRow.isNotEmpty() || result.none { it.sourceLine.id == line.id }) {
                result += VisualLine(line, currentRow)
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
