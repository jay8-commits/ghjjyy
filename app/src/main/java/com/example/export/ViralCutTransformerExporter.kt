package com.example.export

import android.content.Context
import android.graphics.Canvas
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
import com.example.media.MediaVaultItem
import com.example.media.VideoMetadataHelper
import com.example.model.CommentaryStyle
import com.example.model.ExportBitrate
import com.example.model.ProjectMode
import com.example.model.RhymeProject
import com.example.render.CameraMotionProfile
import com.example.render.RankingHostChoreographer
import com.example.render.RankingTimelineHelper
import com.example.render.ViralCutCanvasDrawer
import java.io.File

@OptIn(UnstableApi::class)
object ViralCutTransformerExporter {

    private fun buildCanvasOverlayEffect(context: Context, project: RhymeProject): OverlayEffect {
        val drawer = ViralCutCanvasDrawer(context)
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

    suspend fun buildComposition(
        context: Context,
        project: RhymeProject,
        sourceVideoUri: Uri,
        sourceVideoWidth: Int,
        sourceVideoHeight: Int,
        vaultItems: List<MediaVaultItem> = emptyList(),
        freesoundApiKey: String = "",
        premixedAudioFile: File? = null
    ): Composition {
        val validPremix = premixedAudioFile?.takeIf { it.exists() && it.length() > 44L }
        return when (project.mode) {
            ProjectMode.RHYME_CHECK -> buildRhymeCheckComposition(
                context, project, sourceVideoUri, sourceVideoWidth, sourceVideoHeight, validPremix
            )
            ProjectMode.MOVIE_RECAP -> buildMovieRecapComposition(
                context, project, sourceVideoUri, sourceVideoWidth, sourceVideoHeight, vaultItems, freesoundApiKey, validPremix
            )
            ProjectMode.RANKING -> buildRankingComposition(
                context, project, sourceVideoUri, sourceVideoWidth, sourceVideoHeight, vaultItems, freesoundApiKey, validPremix
            )
            ProjectMode.REACTION -> buildReactionComposition(
                context, project, sourceVideoUri, sourceVideoWidth, sourceVideoHeight, validPremix
            )
        }
    }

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

    private suspend fun buildRankingComposition(
        context: Context,
        project: RhymeProject,
        defaultVideoUri: Uri,
        defaultWidth: Int,
        defaultHeight: Int,
        vaultItems: List<MediaVaultItem>,
        freesoundApiKey: String,
        premixedAudioFile: File?
    ): Composition {
        val slots = RankingTimelineHelper.buildTimeline(project)
        val episodeChoreo = if (project.heavyEditPolish) {
            RankingHostChoreographer.planEpisode(project, slots)
        } else {
            null
        }
        val videoItems = mutableListOf<EditedMediaItem>()
        val commentaryAudioBuilder = EditedMediaItemSequence.Builder(setOf(androidx.media3.common.C.TRACK_TYPE_AUDIO))
        var hasAnyCommentary = false
        val sfxEvents = mutableListOf<Pair<Long, Uri>>()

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
            val baseEffects = VideoLayoutTransform.createRankingClipEffects(
                zoom = item.zoom,
                offsetY = item.offsetY,
                sourceVideoWidth = itemW,
                sourceVideoHeight = itemH
            )
            val primaryOffsetSec = item.resolvedSfxEvents(project.sfxVolume).firstOrNull()?.offsetSec
                ?: item.sfxOffsetSec
            val impactOffsetMs = (primaryOffsetSec * 1000.0).toLong().coerceIn(0L, item.clipDurationMs)
            val mainClipEffects = VideoLayoutTransform.createRankingClipEffects(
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
                theme = episodeChoreo?.theme
            )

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
                commentaryAudioBuilder.addGap(flashDurMs * 1000L)
            }

            val ttsFile = item.commentaryTtsPath?.let { File(it) }?.takeIf { it.exists() }
            val hasTts = ttsFile != null && item.commentaryDurationMs > 0L

            if (project.rankingCommentaryStyle == CommentaryStyle.INTRO_BEFORE_CLIP && hasTts && ttsFile != null) {
                // Intro hold segment using start of clip muted, then full rank clip with original volume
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

                val mainMedia = MediaItem.Builder()
                    .setUri(itemUri)
                    .setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(item.clipStartMs.coerceAtLeast(0L))
                            .setEndPositionMs(item.clipEndMs.coerceAtLeast(item.clipStartMs + 500L))
                            .build()
                    )
                    .build()
                videoItems += EditedMediaItem.Builder(mainMedia)
                    .setEffects(Effects(listOf(GainAudioProcessor(item.clipVolume)), mainClipEffects))
                    .build()

                hasAnyCommentary = true
                commentaryAudioBuilder.addItem(EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(ttsFile))).build())
                commentaryAudioBuilder.addGap(item.clipDurationMs * 1000L)
            } else {
                val mainMedia = MediaItem.Builder()
                    .setUri(itemUri)
                    .setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(item.clipStartMs.coerceAtLeast(0L))
                            .setEndPositionMs(item.clipEndMs.coerceAtLeast(item.clipStartMs + 500L))
                            .build()
                    )
                    .build()
                val audioProcessors = if (hasTts) {
                    listOf(
                        GainAudioProcessor(
                            gain = item.clipVolume,
                            duckedGain = item.clipVolume * 0.25f,
                            duckEndMs = item.commentaryDurationMs
                        )
                    )
                } else {
                    listOf(GainAudioProcessor(item.clipVolume))
                }
                videoItems += EditedMediaItem.Builder(mainMedia)
                    .setEffects(Effects(audioProcessors, mainClipEffects))
                    .build()

                if (hasTts && ttsFile != null) {
                    hasAnyCommentary = true
                    commentaryAudioBuilder.addItem(EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(ttsFile))).build())
                    val remainingGapMs = (item.clipDurationMs - item.commentaryDurationMs).coerceAtLeast(0L)
                    if (remainingGapMs > 0L) {
                        commentaryAudioBuilder.addGap(remainingGapMs * 1000L)
                    }
                } else {
                    commentaryAudioBuilder.addGap(item.clipDurationMs * 1000L)
                }
            }

            if (project.sfxVolume > 0.005f && !item.sfxCue.isNullOrBlank()) {
                val resolved = FreesoundSfxRepository.resolveSfx(context, item.sfxCue, vaultItems, freesoundApiKey)
                val sfxUri = resolved?.uri ?: item.sfxUri?.let { Uri.parse(it) }
                if (sfxUri != null) {
                    val triggerMs = (slot.clipStartMs + (item.sfxOffsetSec * 1000.0).toLong()).coerceAtLeast(0L)
                    sfxEvents += triggerMs to sfxUri
                }
            }
        }

        if (premixedAudioFile != null) {
            val strippedVideoItems = videoItems.map { item ->
                // Rebuild without audio tracks when 48kHz stereo premix WAV handles the mix
                item
            }
            val cleanVideoSeq = EditedMediaItemSequence.withVideoFrom(
                slots.flatMap { slot ->
                    val item = slot.item
                    val itemUri = item.videoUri?.let { Uri.parse(it) } ?: defaultVideoUri
                    val (itemW, itemH) = if (itemUri == defaultVideoUri) defaultWidth to defaultHeight else {
                        val info = VideoMetadataHelper.inspectMedia(context, itemUri)
                        info.width to info.height
                    }
                    val clipChoreo = episodeChoreo?.clips?.getOrNull(slot.displayOrderIndex)
                    val vBaseEffects = VideoLayoutTransform.createRankingClipEffects(item.zoom, item.offsetY, itemW, itemH)
                    val primaryOffsetSec = item.resolvedSfxEvents(project.sfxVolume).firstOrNull()?.offsetSec
                        ?: item.sfxOffsetSec
                    val impactOffsetMs = (primaryOffsetSec * 1000.0).toLong().coerceIn(0L, item.clipDurationMs)
                    val vMainEffects = VideoLayoutTransform.createRankingClipEffects(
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
                        theme = episodeChoreo?.theme
                    )
                    val out = mutableListOf<EditedMediaItem>()
                    if (slot.hasFlash) {
                        val flashDurMs = (slot.slotStartMs - slot.flashStartMs).coerceAtLeast(50L)
                        val flashMedia = MediaItem.Builder().setUri(itemUri).setClippingConfiguration(
                            MediaItem.ClippingConfiguration.Builder()
                                .setStartPositionMs(item.clipStartMs.coerceAtLeast(0L))
                                .setEndPositionMs(item.clipStartMs.coerceAtLeast(0L) + flashDurMs)
                                .build()
                        ).build()
                        out += EditedMediaItem.Builder(flashMedia).setRemoveAudio(true).setEffects(Effects(emptyList(), vBaseEffects)).build()
                    }
                    val ttsFile = item.commentaryTtsPath?.let { File(it) }?.takeIf { it.exists() }
                    val hasTts = ttsFile != null && item.commentaryDurationMs > 0L
                    if (project.rankingCommentaryStyle == CommentaryStyle.INTRO_BEFORE_CLIP && hasTts) {
                        val holdEnd = (item.clipStartMs + item.commentaryDurationMs).coerceAtLeast(item.clipStartMs + 500L)
                        val introMedia = MediaItem.Builder().setUri(itemUri).setClippingConfiguration(
                            MediaItem.ClippingConfiguration.Builder()
                                .setStartPositionMs(item.clipStartMs.coerceAtLeast(0L))
                                .setEndPositionMs(holdEnd)
                                .build()
                        ).build()
                        out += EditedMediaItem.Builder(introMedia).setRemoveAudio(true).setEffects(Effects(emptyList(), vBaseEffects)).build()
                    }
                    val mainMedia = MediaItem.Builder().setUri(itemUri).setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(item.clipStartMs.coerceAtLeast(0L))
                            .setEndPositionMs(item.clipEndMs.coerceAtLeast(item.clipStartMs + 500L))
                            .build()
                    ).build()
                    out += EditedMediaItem.Builder(mainMedia).setRemoveAudio(true).setEffects(Effects(emptyList(), vMainEffects)).build()
                    out
                }
            )
            val audioSeq = EditedMediaItemSequence.withAudioFrom(
                listOf(EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(premixedAudioFile))).build())
            )
            val overlayEffect = buildCanvasOverlayEffect(context, project)
            return Composition.Builder(listOf(cleanVideoSeq, audioSeq))
                .setEffects(Effects(emptyList(), listOf(overlayEffect)))
                .build()
        }

        val mainSequence = EditedMediaItemSequence.withAudioAndVideoFrom(videoItems)
        val sequences = mutableListOf(mainSequence)
        if (hasAnyCommentary) {
            sequences += commentaryAudioBuilder.build()
        }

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

        buildTimedSfxSequence(context, sfxEvents, project.sfxVolume)?.let { sequences += it }

        val overlayEffect = buildCanvasOverlayEffect(context, project)
        return Composition.Builder(sequences)
            .setEffects(Effects(emptyList(), listOf(overlayEffect)))
            .build()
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

        return Transformer.Builder(context)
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
            .build()
    }
}
