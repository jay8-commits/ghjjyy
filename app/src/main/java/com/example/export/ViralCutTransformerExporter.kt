package com.example.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.CanvasOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.SpeedChangeEffect
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.example.audio.FreesoundSfxRepository
import com.example.media.AiMemeRepository
import com.example.media.MediaVaultItem
import com.example.media.VideoMetadataHelper
import com.example.model.CommentaryStyle
import com.example.model.ExportBitrate
import com.example.model.ProjectMode
import com.example.model.RhymeProject
import com.example.render.CameraMotionProfile
import com.example.render.HeavyCutTransition
import com.example.render.RankingHostChoreographer
import com.example.render.RankingSegmentType
import com.example.render.RankingTimelineHelper
import com.example.render.RankingTimelinePlan
import com.example.render.ViewportTexture
import com.example.render.ViralCutCanvasDrawer
import java.io.File
import java.io.FileOutputStream

@OptIn(UnstableApi::class)
object ViralCutTransformerExporter {

    private fun buildCanvasOverlayEffect(
        context: Context,
        project: RhymeProject,
        predecodedMemeBitmaps: Map<String, Bitmap> = emptyMap()
    ): OverlayEffect {
        val drawer = ViralCutCanvasDrawer(context).apply {
            setPredecodedMemeBitmaps(predecodedMemeBitmaps)
        }
        val outAspect = project.outputAspectRatio
        val canvasOverlay = object : CanvasOverlay(/* useInputFrameTimestamps = */ true) {
            private var overlayWidth = outAspect.width
            private var overlayHeight = outAspect.height

            override fun configure(videoSize: Size) {
                super.configure(videoSize)
                overlayWidth = videoSize.width.coerceAtLeast(1)
                overlayHeight = videoSize.height.coerceAtLeast(1)
            }

            override fun onDraw(canvas: Canvas, presentationTimeUs: Long) {
                val relativeTimeMs = (presentationTimeUs / 1000L).coerceAtLeast(0L)
                drawer.draw(
                    canvas = canvas,
                    width = overlayWidth,
                    height = overlayHeight,
                    relativeTimeMs = relativeTimeMs,
                    project = project,
                    clearBottomToTransparent = true
                )
            }
        }
        return OverlayEffect(listOf(canvasOverlay))
    }

    data class PreparedExportComposition(
        val composition: Composition,
        val releaseResources: () -> Unit = {}
    )

    suspend fun buildCompositionWithCleanup(
        context: Context,
        project: RhymeProject,
        sourceVideoUri: Uri,
        sourceVideoWidth: Int,
        sourceVideoHeight: Int,
        vaultItems: List<MediaVaultItem> = emptyList(),
        freesoundApiKey: String = "",
        premixedAudioFile: File? = null,
        frameRate: Int = 30
    ): PreparedExportComposition {
        val validPremix = premixedAudioFile?.takeIf { it.exists() && it.length() > 44L }
        return when (project.mode) {
            ProjectMode.RHYME_CHECK -> PreparedExportComposition(
                buildRhymeCheckComposition(
                    context, project, sourceVideoUri, sourceVideoWidth, sourceVideoHeight, validPremix
                )
            )
            ProjectMode.MOVIE_RECAP -> PreparedExportComposition(
                buildMovieRecapComposition(
                    context, project, sourceVideoUri, sourceVideoWidth, sourceVideoHeight, vaultItems, freesoundApiKey, validPremix
                )
            )
            ProjectMode.RANKING -> buildRankingCompositionPrepared(
                context, project, sourceVideoUri, sourceVideoWidth, sourceVideoHeight, vaultItems, freesoundApiKey, validPremix, frameRate
            )
            ProjectMode.REACTION -> PreparedExportComposition(
                buildReactionComposition(
                    context, project, sourceVideoUri, sourceVideoWidth, sourceVideoHeight, validPremix
                )
            )
        }
    }

    suspend fun buildComposition(
        context: Context,
        project: RhymeProject,
        sourceVideoUri: Uri,
        sourceVideoWidth: Int,
        sourceVideoHeight: Int,
        vaultItems: List<MediaVaultItem> = emptyList(),
        freesoundApiKey: String = "",
        premixedAudioFile: File? = null,
        frameRate: Int = 30
    ): Composition = buildCompositionWithCleanup(
        context = context,
        project = project,
        sourceVideoUri = sourceVideoUri,
        sourceVideoWidth = sourceVideoWidth,
        sourceVideoHeight = sourceVideoHeight,
        vaultItems = vaultItems,
        freesoundApiKey = freesoundApiKey,
        premixedAudioFile = premixedAudioFile,
        frameRate = frameRate
    ).composition

    private fun buildRhymeCheckComposition(
        context: Context,
        project: RhymeProject,
        sourceVideoUri: Uri,
        sourceVideoWidth: Int,
        sourceVideoHeight: Int,
        premixedAudioFile: File?
    ): Composition {
        val presentation = VideoLayoutTransform.createPresentation()
        val bottomMatrix = VideoLayoutTransform.createBottomZoneMatrix(project, sourceVideoWidth, sourceVideoHeight)
        val filterEffects = VideoLayoutTransform.createRhymeVideoFilterEffects(project.videoFilter)
        val overlayEffect = buildCanvasOverlayEffect(context, project)
        val videoEffects: List<Effect> = listOf(presentation, bottomMatrix) + filterEffects + overlayEffect

        val startMs = project.clipStartMs.coerceAtLeast(0L)
        val endMs = project.clipEndMs.coerceAtLeast(startMs + 500L)
        val mainVideoItem = MediaItem.Builder()
            .setUri(sourceVideoUri)
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(startMs)
                    .setEndPositionMs(endMs)
                    .build()
            )
            .build()

        val introPath = project.optionalIntroTtsPath
        val introDur = project.optionalIntroDurationMs
        val hasIntroTts = !introPath.isNullOrBlank() && introDur > 0L && File(introPath).exists()

        if (premixedAudioFile != null) {
            val videoItems = mutableListOf<EditedMediaItem>()
            if (hasIntroTts) {
                val introHoldEnd = (startMs + introDur).coerceAtLeast(startMs + 500L)
                val introVideoMedia = MediaItem.Builder()
                    .setUri(sourceVideoUri)
                    .setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(startMs)
                            .setEndPositionMs(introHoldEnd)
                            .build()
                    )
                    .build()
                videoItems += EditedMediaItem.Builder(introVideoMedia)
                    .setRemoveAudio(true)
                    .setEffects(Effects(emptyList(), videoEffects))
                    .build()
            }
            videoItems += EditedMediaItem.Builder(mainVideoItem)
                .setRemoveAudio(true)
                .setEffects(Effects(emptyList(), videoEffects))
                .build()
            val videoSeq = EditedMediaItemSequence.withVideoFrom(videoItems)
            val audioSeq = EditedMediaItemSequence.withAudioFrom(
                listOf(EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(premixedAudioFile))).build())
            )
            return Composition.Builder(videoSeq, audioSeq).build()
        }

        val replacementAudioUri = project.replacementAudioUri?.let { Uri.parse(it) }
        val useCustomAudio = project.useReplacementAudio && replacementAudioUri != null

        if (hasIntroTts && introPath != null) {
            val introHoldEnd = (startMs + introDur).coerceAtLeast(startMs + 500L)
            val introVideoMedia = MediaItem.Builder()
                .setUri(sourceVideoUri)
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(startMs)
                        .setEndPositionMs(introHoldEnd)
                        .build()
                )
                .build()
            val introEditedVideo = EditedMediaItem.Builder(introVideoMedia)
                .setRemoveAudio(true)
                .setEffects(Effects(emptyList(), videoEffects))
                .build()
            val mainEditedVideo = EditedMediaItem.Builder(mainVideoItem)
                .setRemoveAudio(true)
                .setEffects(Effects(emptyList(), videoEffects))
                .build()
            val videoSeq = EditedMediaItemSequence.withVideoFrom(listOf(introEditedVideo, mainEditedVideo))

            val introAudioItem = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(File(introPath)))).build()
            val mainAudioMedia = if (useCustomAudio && replacementAudioUri != null) {
                val aStart = project.audioStartMs.coerceAtLeast(0L)
                MediaItem.Builder()
                    .setUri(replacementAudioUri)
                    .setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(aStart)
                            .setEndPositionMs(aStart + (endMs - startMs))
                            .build()
                    )
                    .build()
            } else {
                mainVideoItem
            }
            val mainAudioItem = EditedMediaItem.Builder(mainAudioMedia).setRemoveVideo(true).build()
            val audioSeq = EditedMediaItemSequence.withAudioFrom(listOf(introAudioItem, mainAudioItem))
            return Composition.Builder(videoSeq, audioSeq).build()
        }

        return if (useCustomAudio && replacementAudioUri != null) {
            val videoOnlyItem = EditedMediaItem.Builder(mainVideoItem)
                .setRemoveAudio(true)
                .setEffects(Effects(emptyList(), videoEffects))
                .build()
            val videoSequence = EditedMediaItemSequence.withVideoFrom(listOf(videoOnlyItem))

            val audioStart = project.audioStartMs.coerceAtLeast(0L)
            val audioMediaItem = MediaItem.Builder()
                .setUri(replacementAudioUri)
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(audioStart)
                        .setEndPositionMs(audioStart + project.clipDurationMs)
                        .build()
                )
                .build()
            val audioItem = EditedMediaItem.Builder(audioMediaItem).build()
            val audioSequence = EditedMediaItemSequence.withAudioFrom(listOf(audioItem))
            Composition.Builder(videoSequence, audioSequence).build()
        } else {
            val videoWithOriginalAudio = EditedMediaItem.Builder(mainVideoItem)
                .setEffects(Effects(emptyList(), videoEffects))
                .build()
            val sequence = EditedMediaItemSequence.withAudioAndVideoFrom(listOf(videoWithOriginalAudio))
            Composition.Builder(sequence).build()
        }
    }

    private suspend fun buildMovieRecapComposition(
        context: Context,
        project: RhymeProject,
        sourceVideoUri: Uri,
        sourceVideoWidth: Int,
        sourceVideoHeight: Int,
        vaultItems: List<MediaVaultItem>,
        freesoundApiKey: String,
        premixedAudioFile: File?
    ): Composition {
        val scenes = project.scenes
        val videoItems = scenes.map { scene ->
            val endMs = scene.fittedClipEndMs.coerceAtLeast(scene.clipStartMs + 500L)
            val mediaItem = MediaItem.Builder()
                .setUri(sourceVideoUri)
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(scene.clipStartMs.coerceAtLeast(0L))
                        .setEndPositionMs(endMs)
                        .build()
                )
                .build()

            val effects = VideoLayoutTransform.createRecapVideoEffects(
                project = project,
                zoom = scene.zoom,
                mirror = scene.mirror,
                sourceVideoWidth = sourceVideoWidth,
                sourceVideoHeight = sourceVideoHeight
            ).toMutableList()

            if (kotlin.math.abs(scene.playbackSpeed - 1.0f) > 0.02f) {
                effects += SpeedChangeEffect(scene.playbackSpeed.coerceIn(0.65f, 1.35f))
            }

            EditedMediaItem.Builder(mediaItem)
                .setRemoveAudio(true)
                .setEffects(Effects(emptyList(), effects))
                .build()
        }

        val videoSequence = EditedMediaItemSequence.withVideoFrom(videoItems)
        val sequences = mutableListOf<EditedMediaItemSequence>(videoSequence)

        if (premixedAudioFile != null) {
            sequences += EditedMediaItemSequence.withAudioFrom(
                listOf(EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(premixedAudioFile))).build())
            )
            val overlayEffect = buildCanvasOverlayEffect(context, project)
            return Composition.Builder(sequences)
                .setEffects(Effects(emptyList(), listOf(overlayEffect)))
                .build()
        }

        // Fallback: Sequential TTS Narration Audio Track (with gaps for any scene without TTS)
        val audioSeqBuilder = EditedMediaItemSequence.Builder(setOf(androidx.media3.common.C.TRACK_TYPE_AUDIO))
        var hasAnyTts = false
        for (scene in scenes) {
            val path = scene.ttsAudioPath
            val file = path?.let { File(it) }
            if (file != null && file.exists() && scene.ttsDurationMs > 0L) {
                hasAnyTts = true
                audioSeqBuilder.addItem(
                    EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(file))).build()
                )
            } else {
                audioSeqBuilder.addGap(scene.activeDurationMs * 1000L)
            }
        }
        if (hasAnyTts) {
            sequences += audioSeqBuilder.build()
        }

        // Optional local BGM mixed at 0%..40% (looped over total recap length)
        val bgmUriStr = project.bgmUri
        if (!bgmUriStr.isNullOrBlank() && project.bgmVolume > 0.005f) {
            val bgmItem = EditedMediaItem.Builder(MediaItem.fromUri(Uri.parse(bgmUriStr)))
                .setEffects(Effects(listOf(GainAudioProcessor(project.bgmVolume)), emptyList()))
                .build()
            val bgmSeq = EditedMediaItemSequence.withAudioFrom(listOf(bgmItem))
                .buildUpon()
                .setIsLooping(true)
                .build()
            sequences += bgmSeq
        }

        // 3-Layer SFX cue track aligned to scene timestamps
        if (project.sfxVolume > 0.005f) {
            val sfxEvents = mutableListOf<Pair<Long, Uri>>()
            var timelineCursorMs = 0L
            for (scene in scenes) {
                val resolved = FreesoundSfxRepository.resolveSfx(context, scene.sfxCue, vaultItems, freesoundApiKey)
                val uri = resolved?.uri ?: scene.sfxUri?.let { Uri.parse(it) }
                if (uri != null) {
                    val triggerMs = (timelineCursorMs + (scene.sfxOffsetSec * 1000.0).toLong()).coerceAtLeast(0L)
                    sfxEvents += triggerMs to uri
                }
                timelineCursorMs += scene.activeDurationMs
            }
            buildTimedSfxSequence(context, sfxEvents, project.sfxVolume)?.let { sequences += it }
        }

        val overlayEffect = buildCanvasOverlayEffect(context, project)
        return Composition.Builder(sequences)
            .setEffects(Effects(emptyList(), listOf(overlayEffect)))
            .build()
    }

    internal fun computeFreezeFrameTimestampUs(clipStartMs: Long, freezeLocalMs: Long): Long {
        return (clipStartMs.coerceAtLeast(0L) + freezeLocalMs.coerceAtLeast(0L)) * 1_000L
    }

    internal fun extractFreezeBitmapWithClosestPriority(
        timeUs: Long,
        getFrameWithOption: (Long, Int) -> Bitmap?,
        getScaledClosest: ((Long, Int, Int, Int) -> Bitmap?)? = null,
        getDefaultFrame: ((Long) -> Bitmap?)? = null
    ): Bitmap? {
        return getFrameWithOption(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
            ?: getScaledClosest?.invoke(timeUs, MediaMetadataRetriever.OPTION_CLOSEST, 1080, 1920)
            ?: getFrameWithOption(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            ?: getDefaultFrame?.invoke(timeUs)
    }

    private fun extractFreezeFramePng(
        context: Context,
        videoUri: Uri,
        clipStartMs: Long,
        freezeLocalMs: Long,
        fileName: String
    ): File? {
        val freezeDir = File(context.cacheDir, "ranking_freeze").apply { if (!exists()) mkdirs() }
        val outFile = File(freezeDir, fileName)
        val retriever = MediaMetadataRetriever()
        var bmp: Bitmap? = null
        var scaled: Bitmap? = null
        return try {
            retriever.setDataSource(context, videoUri)
            val timeUs = computeFreezeFrameTimestampUs(clipStartMs, freezeLocalMs)
            bmp = extractFreezeBitmapWithClosestPriority(
                timeUs = timeUs,
                getFrameWithOption = { tUs, opt -> retriever.getFrameAtTime(tUs, opt) },
                getScaledClosest = { tUs, opt, dstW, dstH ->
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O_MR1) {
                        retriever.getScaledFrameAtTime(tUs, opt, dstW, dstH)
                    } else null
                },
                getDefaultFrame = { tUs -> retriever.getFrameAtTime(tUs) }
            ) ?: return null
            val targetBmp = if (bmp.width > 1080 || bmp.height > 1920) {
                val ratio = minOf(1080f / bmp.width.toFloat(), 1920f / bmp.height.toFloat()).coerceIn(0.1f, 1f)
                val sw = (bmp.width * ratio).toInt().coerceAtLeast(16)
                val sh = (bmp.height * ratio).toInt().coerceAtLeast(16)
                Bitmap.createScaledBitmap(bmp, sw, sh, true).also { scaled = it }
            } else {
                bmp
            }
            FileOutputStream(outFile).use { fos ->
                targetBmp.compress(Bitmap.CompressFormat.PNG, 95, fos)
            }
            outFile.takeIf { it.exists() && it.length() > 128L }
        } catch (_: Exception) {
            outFile.delete()
            null
        } finally {
            if (scaled != null && scaled !== bmp) {
                try { scaled?.recycle() } catch (_: Exception) {}
            }
            try { bmp?.recycle() } catch (_: Exception) {}
            try { retriever.release() } catch (_: Exception) {}
        }
    }

    private fun getOrCreateSolidStubPng(
        context: Context,
        fileName: String,
        argbColor: Int
    ): File {
        val dir = File(context.cacheDir, "ranking_freeze").apply { if (!exists()) mkdirs() }
        val file = File(dir, fileName)
        if (file.exists() && file.length() > 64L) return file
        val bmp = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(argbColor)
        try {
            FileOutputStream(file).use { fos ->
                bmp.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
        } finally {
            bmp.recycle()
        }
        return file
    }

    private suspend fun buildRankingCompositionPrepared(
        context: Context,
        project: RhymeProject,
        defaultVideoUri: Uri,
        defaultWidth: Int,
        defaultHeight: Int,
        vaultItems: List<MediaVaultItem>,
        freesoundApiKey: String,
        premixedAudioFile: File?,
        frameRate: Int
    ): PreparedExportComposition {
        val timeline = RankingTimelinePlan.build(project)
        val predecodedMemes = AiMemeRepository.predecodeMemeBitmaps(context, project)
        val releaseBitmaps = {
            predecodedMemes.values.forEach { bmp ->
                if (!bmp.isRecycled) {
                    try {
                        bmp.recycle()
                    } catch (_: Exception) {
                    }
                }
            }
        }
        val slots = timeline.slots
        val v35Visual = project.autoTeaserEnabled ||
            project.freezeSpotlightEnabled ||
            project.cardTakeoverEnabled ||
            project.hostRoamingEnabled ||
            project.viewportTexture != ViewportTexture.NONE
        val episodeChoreo = if (project.heavyEditPolish || project.hostMascotEnabled || v35Visual) {
            RankingHostChoreographer.planEpisode(project, slots)
        } else {
            null
        }
        val videoItems = mutableListOf<EditedMediaItem>()
        val commentaryAudioBuilder = EditedMediaItemSequence.Builder(setOf(androidx.media3.common.C.TRACK_TYPE_AUDIO))
        var hasAnyCommentary = false
        val sfxEvents = mutableListOf<Pair<Long, Uri>>()
        val usePremix = premixedAudioFile != null
        val clipSpeed = project.clipPlaybackSpeed.coerceIn(1.0f, 1.08f)
        val hasClipSpeed = clipSpeed > 1.001f
        val titleSeed = RankingHostChoreographer.seedFromTitle(project.rankingTitleLine1, project.rankingTitleLine2)

        // Optional V3.5 Cold-Open Peak Teaser Flash
        val teaserSeg = timeline.teaserSegment
        if (teaserSeg != null) {
            val tUri = teaserSeg.item.videoUri?.let { Uri.parse(it) } ?: defaultVideoUri
            val (tW, tH) = if (tUri == defaultVideoUri) {
                defaultWidth to defaultHeight
            } else {
                val info = VideoMetadataHelper.inspectMedia(context, tUri)
                info.width to info.height
            }
            val teaserBaseEffects = VideoLayoutTransform.createRankingClipEffects(
                zoom = teaserSeg.item.zoom,
                offsetY = teaserSeg.item.offsetY,
                sourceVideoWidth = tW,
                sourceVideoHeight = tH,
                heavyEditPolish = project.heavyEditPolish,
                theme = episodeChoreo?.theme,
                v35Overdrive = true,
                isTeaserSegment = true,
                flipH = teaserSeg.item.flipH,
                visualShieldEnabled = project.visualShieldEnabled,
                visualShieldWarmTint = (titleSeed % 2 == 0),
                cleanMinimalFrame = project.cleanMinimalFrame,
                cropX = teaserSeg.item.cropX,
                cropZoom = teaserSeg.item.cropZoom,
                videoColorBoost = project.effectiveVideoColorBoost(teaserSeg.item)
            )
            val teaserEffects = if (hasClipSpeed) {
                teaserBaseEffects + SpeedChangeEffect(clipSpeed)
            } else {
                teaserBaseEffects
            }
            val teaserMedia = MediaItem.Builder()
                .setUri(tUri)
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(teaserSeg.sourceStartMs)
                        .setEndPositionMs(teaserSeg.sourceEndMs.coerceAtLeast(teaserSeg.sourceStartMs + 250L))
                        .build()
                )
                .build()
            videoItems += EditedMediaItem.Builder(teaserMedia)
                .setRemoveAudio(true)
                .setEffects(Effects(emptyList(), teaserEffects))
                .build()
            if (!usePremix) {
                commentaryAudioBuilder.addGap(teaserSeg.durationMs * 1000L)
            }
        }

        for (slot in slots) {
            val item = slot.item
            val itemUri = item.videoUri?.let { Uri.parse(it) } ?: defaultVideoUri
            val (itemW, itemH) = if (itemUri == defaultVideoUri) {
                defaultWidth to defaultHeight
            } else {
                val info = VideoMetadataHelper.inspectMedia(context, itemUri)
                info.width to info.height
            }

            val clipChoreo = episodeChoreo?.clips?.getOrNull(slot.displayOrderIndex)
            val warmTint = ((titleSeed + slot.displayOrderIndex) % 2 == 0)
            val baseEffects = VideoLayoutTransform.createRankingClipEffects(
                zoom = item.zoom,
                offsetY = item.offsetY,
                sourceVideoWidth = itemW,
                sourceVideoHeight = itemH,
                flipH = item.flipH,
                visualShieldEnabled = project.visualShieldEnabled,
                visualShieldWarmTint = warmTint,
                cleanMinimalFrame = project.cleanMinimalFrame,
                cropX = item.cropX,
                cropZoom = item.cropZoom,
                videoColorBoost = project.effectiveVideoColorBoost(item)
            )
            val primaryOffsetSec = item.resolvedSfxEvents(project.sfxVolume).firstOrNull()?.offsetSec
                ?: item.sfxOffsetSec
            val impactOffsetMs = (primaryOffsetSec * 1000.0).toLong().coerceIn(0L, item.clipDurationMs)
            val scaledClipDurMs = RankingTimelinePlan.scaleOutputDurationMs(item.clipDurationMs, clipSpeed)

            // Quick black-flash cut slice between clips (video muted, CanvasOverlay paints #000000)
            if (slot.hasFlash) {
                val flashDurMs = (slot.slotStartMs - slot.flashStartMs).coerceAtLeast(50L)
                val flashMedia = MediaItem.Builder()
                    .setUri(itemUri)
                    .setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(item.clipStartMs.coerceAtLeast(0L))
                            .setEndPositionMs(item.clipStartMs.coerceAtLeast(0L) + flashDurMs)
                            .build()
                    )
                    .build()
                videoItems += EditedMediaItem.Builder(flashMedia)
                    .setRemoveAudio(true)
                    .setEffects(Effects(emptyList(), baseEffects))
                    .build()
                if (!usePremix) {
                    commentaryAudioBuilder.addGap(flashDurMs * 1000L)
                }
            }

            val ttsFile = item.commentaryTtsPath?.let { File(it) }?.takeIf { it.exists() }
            val hasTts = ttsFile != null && item.commentaryDurationMs > 0L
            val totalSlotContentMs = slot.phaseADurationMs + scaledClipDurMs + slot.freezeHoldDurationMs + slot.phaseCDurationMs

            if (slot.hasWhiteIntroPhase) {
                if (!usePremix) {
                    if (hasTts && ttsFile != null) {
                        hasAnyCommentary = true
                        val maxTtsDur = (slot.phaseBEndMs - slot.slotStartMs).coerceAtLeast(250L)
                        val ttsClipEnd = minOf(item.commentaryDurationMs, maxTtsDur)
                        val ttsMedia = MediaItem.Builder()
                            .setUri(Uri.fromFile(ttsFile))
                            .setClippingConfiguration(
                                MediaItem.ClippingConfiguration.Builder()
                                    .setStartPositionMs(0L)
                                    .setEndPositionMs(ttsClipEnd)
                                    .build()
                            )
                            .build()
                        commentaryAudioBuilder.addItem(EditedMediaItem.Builder(ttsMedia).build())
                        val gapAfterTts = (totalSlotContentMs - ttsClipEnd).coerceAtLeast(0L)
                        if (gapAfterTts > 0L) commentaryAudioBuilder.addGap(gapAfterTts * 1000L)
                    } else {
                        commentaryAudioBuilder.addGap(totalSlotContentMs * 1000L)
                    }
                }
            } else if (project.rankingCommentaryStyle == CommentaryStyle.INTRO_BEFORE_CLIP && hasTts && ttsFile != null) {
                val holdEnd = (item.clipStartMs + item.commentaryDurationMs).coerceAtLeast(item.clipStartMs + 500L)
                val introVideoMedia = MediaItem.Builder()
                    .setUri(itemUri)
                    .setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(item.clipStartMs.coerceAtLeast(0L))
                            .setEndPositionMs(holdEnd)
                            .build()
                    )
                    .build()
                videoItems += EditedMediaItem.Builder(introVideoMedia)
                    .setRemoveAudio(true)
                    .setEffects(Effects(emptyList(), baseEffects))
                    .build()

                if (!usePremix) {
                    hasAnyCommentary = true
                    commentaryAudioBuilder.addItem(EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(ttsFile))).build())
                    commentaryAudioBuilder.addGap((scaledClipDurMs + slot.freezeHoldDurationMs + slot.phaseCDurationMs) * 1000L)
                }
            } else if (!usePremix) {
                if (hasTts && ttsFile != null) {
                    hasAnyCommentary = true
                    commentaryAudioBuilder.addItem(EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(ttsFile))).build())
                    val remainingGapMs = (totalSlotContentMs - item.commentaryDurationMs).coerceAtLeast(0L)
                    if (remainingGapMs > 0L) {
                        commentaryAudioBuilder.addGap(remainingGapMs * 1000L)
                    }
                } else {
                    commentaryAudioBuilder.addGap(totalSlotContentMs * 1000L)
                }
            }

            // Build all timeline segments for this slot (Phase A -> Phase B -> Phase C)
            val slotSegments = timeline.segments.filter { it.slotIndex == slot.displayOrderIndex }
            for (seg in slotSegments) {
                if (seg.type == RankingSegmentType.WHITE_CARD_INTRO) {
                    val whiteStub = getOrCreateSolidStubPng(context, "white_card_stub.png", android.graphics.Color.WHITE)
                    val imgMedia = MediaItem.Builder()
                        .setUri(Uri.fromFile(whiteStub))
                        .setImageDurationMs(seg.durationMs.coerceAtLeast(100L))
                        .build()
                    videoItems += EditedMediaItem.Builder(imgMedia)
                        .setFrameRate(frameRate)
                        .setEffects(Effects(emptyList(), VideoLayoutTransform.createFullFrameCropEffects(1.0f, 0f, 32, 32)))
                        .build()
                    continue
                }
                if (seg.type == RankingSegmentType.POST_CLIP_MEME) {
                    val memeStub = getOrCreateSolidStubPng(context, "post_meme_stub.png", android.graphics.Color.BLACK)
                    val imgMedia = MediaItem.Builder()
                        .setUri(Uri.fromFile(memeStub))
                        .setImageDurationMs(seg.durationMs.coerceAtLeast(100L))
                        .build()
                    videoItems += EditedMediaItem.Builder(imgMedia)
                        .setFrameRate(frameRate)
                        .setEffects(Effects(emptyList(), VideoLayoutTransform.createFullFrameCropEffects(1.0f, 0f, 32, 32)))
                        .build()
                    continue
                }

                val isFreeze = seg.type == RankingSegmentType.FREEZE_HOLD
                val rawSegEffects = VideoLayoutTransform.createRankingClipEffects(
                    zoom = item.zoom,
                    offsetY = item.offsetY,
                    sourceVideoWidth = itemW,
                    sourceVideoHeight = itemH,
                    impactFx = item.impactFx,
                    impactBeatOffsetMs = impactOffsetMs,
                    heavyEditPolish = project.heavyEditPolish,
                    cameraMotion = clipChoreo?.cameraMotion ?: CameraMotionProfile.SETTLE_PUSH,
                    clipDurationMs = item.clipDurationMs,
                    highlightBeatOffsetMs = clipChoreo?.highlightBeatOffsetMs ?: -1L,
                    theme = episodeChoreo?.theme,
                    segmentClipOffsetMs = seg.clipElapsedStartMs,
                    v35Overdrive = v35Visual,
                    cutTransition = clipChoreo?.cutTransition ?: HeavyCutTransition.WHITE_IMPACT_FLASH,
                    slotIndex = slot.displayOrderIndex,
                    isFreezeSegment = isFreeze,
                    isTeaserSegment = false,
                    cardTakeoverEnabled = project.cardTakeoverEnabled && !project.cleanMinimalFrame,
                    rankingItem = item,
                    hasTeaser = teaserSeg != null,
                    flipH = item.flipH,
                    visualShieldEnabled = project.visualShieldEnabled,
                    visualShieldWarmTint = warmTint,
                    isClimaxBw = seg.isBwSegment,
                    cleanMinimalFrame = project.cleanMinimalFrame,
                    climaxBwDurationMs = if (seg.isBwSegment) seg.durationMs else 0L,
                    cropX = item.cropX,
                    cropZoom = item.cropZoom,
                    videoColorBoost = project.effectiveVideoColorBoost(item)
                )
                val isClimaxBwHold = !isFreeze && seg.isBwSegment
                val bwFreezePng = if (isClimaxBwHold) {
                    extractFreezeFramePng(
                        context = context,
                        videoUri = itemUri,
                        clipStartMs = item.clipStartMs,
                        freezeLocalMs = seg.clipElapsedStartMs.coerceAtLeast(0L),
                        fileName = "climax_bw_${project.id}_${slot.displayOrderIndex}_${seg.segmentIndex}.png"
                    )
                } else {
                    null
                }
                val segEffects = if (!isFreeze && bwFreezePng == null && hasClipSpeed) {
                    rawSegEffects + SpeedChangeEffect(clipSpeed)
                } else {
                    rawSegEffects
                }

                if (isFreeze) {
                    val freezePng = extractFreezeFramePng(
                        context = context,
                        videoUri = itemUri,
                        clipStartMs = item.clipStartMs,
                        freezeLocalMs = seg.freezeSourceRelMs.coerceAtLeast(0L),
                        fileName = "freeze_${project.id}_${slot.displayOrderIndex}_${seg.segmentIndex}.png"
                    )
                    if (freezePng != null) {
                        val imgMedia = MediaItem.Builder()
                            .setUri(Uri.fromFile(freezePng))
                            .setImageDurationMs(seg.durationMs.coerceAtLeast(300L))
                            .build()
                        videoItems += EditedMediaItem.Builder(imgMedia)
                            .setFrameRate(frameRate)
                            .setEffects(Effects(emptyList(), segEffects))
                            .build()
                    } else {
                        val fallbackEnd = (seg.sourceStartMs + seg.durationMs).coerceAtLeast(seg.sourceStartMs + 300L)
                        val fallbackMedia = MediaItem.Builder()
                            .setUri(itemUri)
                            .setClippingConfiguration(
                                MediaItem.ClippingConfiguration.Builder()
                                    .setStartPositionMs(seg.sourceStartMs.coerceAtLeast(0L))
                                    .setEndPositionMs(fallbackEnd)
                                    .build()
                            )
                            .build()
                        videoItems += EditedMediaItem.Builder(fallbackMedia)
                            .setRemoveAudio(true)
                            .setEffects(Effects(emptyList(), segEffects))
                            .build()
                    }
                } else if (bwFreezePng != null) {
                    val imgMedia = MediaItem.Builder()
                        .setUri(Uri.fromFile(bwFreezePng))
                        .setImageDurationMs(seg.durationMs.coerceAtLeast(200L))
                        .build()
                    videoItems += EditedMediaItem.Builder(imgMedia)
                        .setFrameRate(frameRate)
                        .setEffects(Effects(emptyList(), segEffects))
                        .build()
                } else {
                    val clipMedia = MediaItem.Builder()
                        .setUri(itemUri)
                        .setClippingConfiguration(
                            MediaItem.ClippingConfiguration.Builder()
                                .setStartPositionMs(seg.sourceStartMs.coerceAtLeast(0L))
                                .setEndPositionMs(seg.sourceEndMs.coerceAtLeast(seg.sourceStartMs + 100L))
                                .build()
                        )
                        .build()
                    if (usePremix) {
                        videoItems += EditedMediaItem.Builder(clipMedia)
                            .setRemoveAudio(true)
                            .setEffects(Effects(emptyList(), segEffects))
                            .build()
                    } else {
                        val audioProcessors = if (project.rankingCommentaryStyle != CommentaryStyle.INTRO_BEFORE_CLIP && hasTts) {
                            val ttsRemFromClipStart = if (slot.hasWhiteIntroPhase) {
                                (item.commentaryDurationMs - slot.phaseADurationMs).coerceAtLeast(0L)
                            } else {
                                item.commentaryDurationMs
                            }
                            val duckEndInSeg = (ttsRemFromClipStart - RankingTimelinePlan.scaleOffsetMsForSpeed(seg.clipElapsedStartMs, clipSpeed)).coerceAtLeast(0L)
                            if (duckEndInSeg > 0L) {
                                listOf(
                                    GainAudioProcessor(
                                        gain = item.clipVolume,
                                        duckedGain = item.clipVolume * 0.355f,
                                        duckEndMs = duckEndInSeg
                                    )
                                )
                            } else {
                                listOf(GainAudioProcessor(item.clipVolume))
                            }
                        } else {
                            listOf(GainAudioProcessor(item.clipVolume))
                        }
                        videoItems += EditedMediaItem.Builder(clipMedia)
                            .setEffects(Effects(audioProcessors, segEffects))
                            .build()
                    }
                }
            }

            if (!usePremix && project.sfxVolume > 0.005f && !item.sfxCue.isNullOrBlank()) {
                val resolved = FreesoundSfxRepository.resolveSfx(context, item.sfxCue, vaultItems, freesoundApiKey)
                val sfxUri = resolved?.uri ?: item.sfxUri?.let { Uri.parse(it) }
                if (sfxUri != null) {
                    val rawOffsetMs = (item.sfxOffsetSec * 1000.0).toLong().coerceIn(0L, item.clipDurationMs)
                    val outOffsetMs = RankingTimelinePlan.scaleOffsetMsForSpeed(rawOffsetMs, clipSpeed)
                    val shiftedOffset = if (slot.hasFreezeHold && rawOffsetMs >= slot.freezeSourceRelMs) {
                        outOffsetMs + slot.freezeHoldDurationMs
                    } else {
                        outOffsetMs
                    }
                    val triggerMs = (slot.clipStartMs + shiftedOffset).coerceAtLeast(0L)
                    sfxEvents += triggerMs to sfxUri
                }
            }
            if (!usePremix && slot.hasPostClipMemePhase) {
                val pmCue = item.postClipMeme?.sfx?.trim().orEmpty()
                if (pmCue.isNotEmpty()) {
                    FreesoundSfxRepository.resolveSfx(context, pmCue, vaultItems, freesoundApiKey)?.let { res ->
                        sfxEvents += slot.phaseCStartMs.coerceAtLeast(0L) to res.uri
                    }
                }
            }
        }

        if (premixedAudioFile != null) {
            val cleanVideoSeq = EditedMediaItemSequence.withVideoFrom(videoItems)
            val audioSeq = EditedMediaItemSequence.withAudioFrom(
                listOf(EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(premixedAudioFile))).build())
            )
            val overlayEffect = buildCanvasOverlayEffect(context, project, predecodedMemes)
            return PreparedExportComposition(
                composition = Composition.Builder(listOf(cleanVideoSeq, audioSeq))
                    .setEffects(Effects(emptyList(), listOf(overlayEffect)))
                    .build(),
                releaseResources = releaseBitmaps
            )
        }

        val mainSequence = EditedMediaItemSequence.withAudioAndVideoFrom(videoItems)
        val sequences = mutableListOf(mainSequence)
        if (hasAnyCommentary) {
            sequences += commentaryAudioBuilder.build()
        }

        val bgmSeed = titleSeed.toLong() + (slots.size.toLong() * 131L)
        val resolvedBgmUri = project.bgmUri?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
            ?: if (project.usesAutoVaultBgm) {
                com.example.media.MediaVaultRepository.pickRankingBgmTrack(vaultItems, bgmSeed)?.let { Uri.parse(it.uri) }
            } else null
        if (resolvedBgmUri != null && project.bgmVolume > 0.005f) {
            val bgmItem = EditedMediaItem.Builder(MediaItem.fromUri(resolvedBgmUri))
                .setEffects(Effects(listOf(GainAudioProcessor(project.bgmVolume)), emptyList()))
                .build()
            val bgmSeq = EditedMediaItemSequence.withAudioFrom(listOf(bgmItem))
                .buildUpon()
                .setIsLooping(true)
                .build()
            sequences += bgmSeq
        }

        buildTimedSfxSequence(context, sfxEvents, project.sfxVolume)?.let { sequences += it }

        val overlayEffect = buildCanvasOverlayEffect(context, project, predecodedMemes)
        return PreparedExportComposition(
            composition = Composition.Builder(sequences)
                .setEffects(Effects(emptyList(), listOf(overlayEffect)))
                .build(),
            releaseResources = releaseBitmaps
        )
    }

    private suspend fun buildTimedSfxSequence(
        context: Context,
        events: List<Pair<Long, Uri>>,
        sfxVolume: Float
    ): EditedMediaItemSequence? {
        if (events.isEmpty() || sfxVolume <= 0.005f) return null
        val sorted = events.sortedBy { it.first }
        val builder = EditedMediaItemSequence.Builder(setOf(androidx.media3.common.C.TRACK_TYPE_AUDIO))
        var cursorMs = 0L
        var addedCount = 0

        for (i in sorted.indices) {
            val (targetStartMs, uri) = sorted[i]
            val startAtMs = maxOf(cursorMs, targetStartMs)
            val gapMs = startAtMs - cursorMs
            if (gapMs > 0L) {
                builder.addGap(gapMs * 1000L)
            }
            val (_, rawDurMs) = VideoMetadataHelper.inspectAudioDurationMs(context, uri)
            val fullDurMs = rawDurMs.takeIf { it > 100L } ?: 500L
            val nextStartMs = sorted.getOrNull(i + 1)?.first
            val maxAllowedDur = if (nextStartMs != null && nextStartMs > startAtMs) {
                minOf(fullDurMs, nextStartMs - startAtMs)
            } else {
                fullDurMs
            }
            val playDurMs = maxAllowedDur.coerceAtLeast(80L)
            val sfxMedia = MediaItem.Builder()
                .setUri(uri)
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(0L)
                        .setEndPositionMs(playDurMs)
                        .build()
                )
                .build()
            builder.addItem(
                EditedMediaItem.Builder(sfxMedia)
                    .setEffects(Effects(listOf(GainAudioProcessor(sfxVolume.coerceIn(0f, 1f))), emptyList()))
                    .build()
            )
            cursorMs = startAtMs + playDurMs
            addedCount++
        }
        return if (addedCount > 0) builder.build() else null
    }

    private suspend fun buildReactionComposition(
        context: Context,
        project: RhymeProject,
        sourceVideoUri: Uri,
        sourceVideoWidth: Int,
        sourceVideoHeight: Int,
        premixedAudioFile: File?
    ): Composition {
        val reactorUri = project.reactorVideoUri?.let { Uri.parse(it) } ?: sourceVideoUri
        val reactorInfo = VideoMetadataHelper.inspectMedia(context, reactorUri)

        val clipDurMs = (project.sourceClipEndMs - project.sourceClipStartMs).coerceAtLeast(500L)
        val srcMedia = MediaItem.Builder()
            .setUri(sourceVideoUri)
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(project.sourceClipStartMs.coerceAtLeast(0L))
                    .setEndPositionMs(project.sourceClipStartMs.coerceAtLeast(0L) + clipDurMs)
                    .build()
            )
            .build()

        val reactorStart = project.reactorStartMs.coerceAtLeast(0L)
        val reactorMedia = MediaItem.Builder()
            .setUri(reactorUri)
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(reactorStart)
                    .setEndPositionMs(reactorStart + clipDurMs)
                    .build()
            )
            .build()

        val srcEffects = VideoLayoutTransform.createFullFrameCropEffects(
            zoom = project.sourceZoom,
            offsetY = project.sourceOffsetY,
            sourceVideoWidth = sourceVideoWidth,
            sourceVideoHeight = sourceVideoHeight
        )
        val reactorEffects = VideoLayoutTransform.createFullFrameCropEffects(
            zoom = project.reactorZoom,
            offsetY = project.reactorOffsetY,
            sourceVideoWidth = reactorInfo.width,
            sourceVideoHeight = reactorInfo.height
        )

        val overlayEffect = buildCanvasOverlayEffect(context, project)

        if (premixedAudioFile != null) {
            val srcVideoOnly = EditedMediaItem.Builder(srcMedia)
                .setRemoveAudio(true)
                .setEffects(Effects(emptyList(), srcEffects))
                .build()
            val reactorVideoOnly = EditedMediaItem.Builder(reactorMedia)
                .setRemoveAudio(true)
                .setEffects(Effects(emptyList(), reactorEffects))
                .build()
            val srcSequence = EditedMediaItemSequence.withVideoFrom(listOf(srcVideoOnly))
            val reactorSequence = EditedMediaItemSequence.withVideoFrom(listOf(reactorVideoOnly))
            val audioSequence = EditedMediaItemSequence.withAudioFrom(
                listOf(EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(premixedAudioFile))).build())
            )
            return Composition.Builder(srcSequence, reactorSequence, audioSequence)
                .setVideoCompositorSettings(VideoLayoutTransform.createReactionCompositorSettings(project))
                .setEffects(Effects(emptyList(), listOf(overlayEffect)))
                .build()
        }

        val srcEdited = EditedMediaItem.Builder(srcMedia)
            .setEffects(Effects(listOf(GainAudioProcessor(project.sourceVolume)), srcEffects))
            .build()
        val reactorEdited = EditedMediaItem.Builder(reactorMedia)
            .setEffects(Effects(listOf(GainAudioProcessor(project.reactorVolume)), reactorEffects))
            .build()

        val srcSequence = EditedMediaItemSequence.withAudioAndVideoFrom(listOf(srcEdited))
        val reactorSequence = EditedMediaItemSequence.withAudioAndVideoFrom(listOf(reactorEdited))

        return Composition.Builder(srcSequence, reactorSequence)
            .setVideoCompositorSettings(VideoLayoutTransform.createReactionCompositorSettings(project))
            .setEffects(Effects(emptyList(), listOf(overlayEffect)))
            .build()
    }

    fun createTransformer(
        context: Context,
        bitrate: ExportBitrate,
        stripExportMetadata: Boolean = true,
        onCompleted: (Composition, ExportResult) -> Unit,
        onError: (Composition, ExportResult, ExportException) -> Unit
    ): Transformer {
        val encoderFactory = DefaultEncoderFactory.Builder(context)
            .setEnableFallback(true)
            .setRequestedVideoEncoderSettings(
                VideoEncoderSettings.Builder()
                    .setBitrate(bitrate.bps)
                    .build()
            )
            .build()

        val builder = Transformer.Builder(context)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .setEncoderFactory(encoderFactory)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    onCompleted(composition, exportResult)
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exception: ExportException
                ) {
                    onError(composition, exportResult, exception)
                }
            })
        if (stripExportMetadata) {
            builder.setMuxerFactory(CleanMetadataMuxerFactory())
        }
        return builder.build()
    }
}
