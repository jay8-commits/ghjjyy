package com.example.ui.components

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.net.Uri
import android.os.Build
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.R
import com.example.audio.AudioEnvelopeExtractor
import com.example.audio.BeatTimelineCalculator
import com.example.audio.FreesoundSfxRepository
import com.example.audio.OfflineAudioPreMixer
import com.example.audio.ProceduralBeatSynthesizer
import com.example.audio.RankingProceduralBgm
import com.example.media.AiMemeRepository
import com.example.media.MediaVaultItem
import com.example.media.MediaVaultRepository
import com.example.model.AspectRatioMode
import com.example.model.AudioSpectrumFrame
import com.example.model.CommentaryStyle
import com.example.model.ProjectMode
import com.example.model.ReactionLayout
import com.example.model.RecapFraming
import com.example.model.RhymeProject
import com.example.model.RhymeVideoFilter
import com.example.model.SafeZonePlatform
import com.example.parser.RhymeJsonParser
import com.example.render.RankingHostChoreographer
import com.example.render.RankingLayoutHelper
import com.example.render.RankingTimelineHelper
import com.example.render.RankingTimelinePlan
import com.example.render.ReactionLayoutHelper
import com.example.render.RhymeCheckLayoutHelper
import com.example.render.ViralCutCanvasDrawer
import com.example.tts.TtsSilenceTrimmer
import com.example.ui.theme.StudioBackground
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioOnPrimary
import com.example.ui.theme.StudioOnSurface
import com.example.ui.theme.StudioOnSurfaceMuted
import com.example.ui.theme.StudioPrimary
import com.example.ui.theme.StudioSecondary
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.util.ActionTraceLogger
import com.example.util.TraceTag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

@OptIn(UnstableApi::class)
@Composable
fun ViralCutStagePreview(
    project: RhymeProject,
    playbackSpeed: Float,
    seekRequestMs: Long?,
    onSeekRequestHandled: () -> Unit,
    onPositionChanged: (Long) -> Unit,
    onSpeedChanged: (Float) -> Unit,
    onPickVideoClick: () -> Unit,
    vaultItems: List<MediaVaultItem> = emptyList(),
    freesoundApiKey: String = "",
    showSpeedSelector: Boolean = true,
    safeZonePlatform: SafeZonePlatform = SafeZonePlatform.OFF,
    onSafeZoneChanged: ((SafeZonePlatform) -> Unit)? = null,
    focusCalloutPickingItemId: String? = null,
    onPickFocusCalloutPoint: ((String, Float, Float) -> Unit)? = null,
    onCancelPickingFocusCallout: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val canvasDrawer = remember(context) { ViralCutCanvasDrawer(context) }

    var isPlaying by remember { mutableStateOf(false) }
    var relativeTimeMs by remember { mutableLongStateOf(0L) }
    val clipDurationMs = project.clipDurationMs.coerceAtLeast(500L)

    val videoPlayer = remember(context) {
        ExoPlayer.Builder(context).build().apply {
            repeatMode = Player.REPEAT_MODE_ONE
        }
    }
    val secondaryPlayer = remember(context) {
        ExoPlayer.Builder(context).build().apply {
            repeatMode = Player.REPEAT_MODE_ONE
        }
    }
    val ttsAudioPlayer = remember(context) {
        ExoPlayer.Builder(context).build()
    }
    val bgmPlayer = remember(context) {
        ExoPlayer.Builder(context).build().apply {
            repeatMode = Player.REPEAT_MODE_ONE
        }
    }
    val sfxPlayer = remember(context) {
        ExoPlayer.Builder(context).build()
    }
    val secondarySfxPlayer = remember(context) {
        ExoPlayer.Builder(context).build()
    }
    val bleepPlayer = remember(context) {
        ExoPlayer.Builder(context).build().apply {
            repeatMode = Player.REPEAT_MODE_ONE
            volume = 0.72f
        }
    }
    val beatPlayer = remember(context) {
        ExoPlayer.Builder(context).build().apply {
            repeatMode = Player.REPEAT_MODE_ONE
        }
    }

    var resolvedSfxMap by remember { mutableStateOf<Map<String, Uri>>(emptyMap()) }
    var censorBeepUri by remember { mutableStateOf<Uri?>(null) }
    var bleepPreparedUri by remember { mutableStateOf<Uri?>(null) }
    val triggeredSfxKeys = remember { mutableSetOf<String>() }
    var nextSfxUsePrimary by remember { mutableStateOf(true) }
    var clipAudioEnvelope by remember { mutableStateOf<List<Float>>(emptyList()) }
    var clipSpectrumEnvelope by remember { mutableStateOf<List<AudioSpectrumFrame>>(emptyList()) }
    var rankingTtsEnvelopes by remember { mutableStateOf<Map<String, List<Float>>>(emptyMap()) }
    var lastCompletedBreakCount by remember { mutableIntStateOf(0) }
    var lastRhymePosMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(vaultItems) {
        censorBeepUri = FreesoundSfxRepository.resolveCensorBeepUri(context, vaultItems)
    }

    LaunchedEffect(project.id, project.mode, project.rankingItems) {
        if (project.mode != ProjectMode.RANKING) {
            canvasDrawer.setPredecodedMemeBitmaps(emptyMap())
            return@LaunchedEffect
        }
        val decoded = AiMemeRepository.predecodeMemeBitmaps(context, project)
        canvasDrawer.setPredecodedMemeBitmaps(decoded)
    }

    LaunchedEffect(
        project.mode,
        project.sourceVideoUri,
        project.clipStartMs,
        project.clipEndMs,
        project.useReplacementAudio,
        project.replacementAudioUri,
        project.audioStartMs
    ) {
        if (project.mode != ProjectMode.RHYME_CHECK) {
            clipAudioEnvelope = emptyList()
            clipSpectrumEnvelope = emptyList()
            return@LaunchedEffect
        }
        val audioUriStr = if (project.useReplacementAudio && !project.replacementAudioUri.isNullOrBlank()) {
            project.replacementAudioUri
        } else {
            project.sourceVideoUri
        }
        if (audioUriStr.isNullOrBlank()) {
            clipAudioEnvelope = emptyList()
            clipSpectrumEnvelope = emptyList()
        } else {
            val durMs = (project.clipEndMs - project.clipStartMs).coerceAtLeast(500L)
            val startMs = if (project.useReplacementAudio && !project.replacementAudioUri.isNullOrBlank()) {
                project.audioStartMs.coerceAtLeast(0L)
            } else {
                project.clipStartMs.coerceAtLeast(0L)
            }
            val analysis = AudioEnvelopeExtractor.extractClipAnalysis(
                context = context,
                uri = Uri.parse(audioUriStr),
                clipStartMs = startMs,
                clipEndMs = startMs + durMs
            )
            clipAudioEnvelope = analysis.rmsEnvelope
            clipSpectrumEnvelope = analysis.spectrum60Hz
        }
    }

    LaunchedEffect(
        project.mode,
        project.hostMascotEnabled,
        project.rankingItems
    ) {
        if (project.mode != ProjectMode.RANKING || !project.hostMascotEnabled) {
            return@LaunchedEffect
        }
        val missingPaths = project.rankingItems.mapNotNull { item ->
            val path = item.commentaryTtsPath
            if (!path.isNullOrBlank() && item.commentaryDurationMs > 0L && item.commentaryEnvelope.isEmpty() && !rankingTtsEnvelopes.containsKey(path)) {
                path to item.commentaryDurationMs
            } else null
        }
        if (missingPaths.isNotEmpty()) {
            val loaded = rankingTtsEnvelopes.toMutableMap()
            for ((path, durMs) in missingPaths) {
                val f = File(path)
                if (f.exists()) {
                    val env = AudioEnvelopeExtractor.extractClipEnvelope(
                        context = context,
                        uri = Uri.fromFile(f),
                        clipStartMs = 0L,
                        clipEndMs = durMs,
                        binCount = 48
                    )
                    if (env.isNotEmpty()) {
                        loaded[path] = env
                    }
                }
            }
            rankingTtsEnvelopes = loaded
        }
    }

    LaunchedEffect(
        project.mode,
        project.scenes,
        project.rankingItems,
        project.rankingFlashSfx,
        project.popups,
        project.popupSfxEnabled,
        project.haymakerSfx,
        project.beatBreaks,
        project.autoTeaserEnabled,
        project.freezeSpotlightEnabled,
        project.hostRoamingEnabled,
        project.hostMascotEnabled,
        vaultItems,
        freesoundApiKey
    ) {
        val rankingCues = project.rankingItems.flatMap { item ->
            val layered = item.sfxEvents.map { it.sfxCue }
            val baseCues = if (layered.isNotEmpty()) layered else listOfNotNull(item.sfxCue)
            val pmCue = item.postClipMeme?.sfx?.takeIf { it.isNotBlank() }
            if (pmCue != null) baseCues + pmCue else baseCues
        }
        val rhymeBreakCues = if (project.mode == ProjectMode.RHYME_CHECK) {
            project.beatBreaks.mapNotNull { it.sfx.takeIf { s -> s.isNotBlank() } }
        } else {
            emptyList()
        }
        val extraRankingCues = if (project.mode == ProjectMode.RANKING) {
            buildList {
                if (project.autoTeaserEnabled) add("TENSION_RISER")
                if (project.freezeSpotlightEnabled) add("WHOOSH_CUT")
            }
        } else {
            emptyList()
        }
        val baseCues = project.scenes.mapNotNull { it.sfxCue } +
            rankingCues +
            extraRankingCues +
            listOfNotNull(project.rankingFlashSfx.takeIf { it.isNotBlank() }) +
            listOfNotNull(project.haymakerSfx.takeIf { project.mode == ProjectMode.RHYME_CHECK && it.isNotBlank() }) +
            rhymeBreakCues
        val needPopupCue = project.mode == ProjectMode.RHYME_CHECK &&
            project.popupSfxEnabled &&
            project.popups.isNotEmpty()
        val cues = (if (needPopupCue) baseCues + "POP_CALLOUT" else baseCues)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        val map = mutableMapOf<String, Uri>()
        for (cue in cues) {
            FreesoundSfxRepository.resolveSfx(context, cue, vaultItems, freesoundApiKey)?.let {
                map[cue] = it.uri
            }
        }
        if (project.mode == ProjectMode.RHYME_CHECK && (project.beatSynth?.reentryFx ?: true) && project.beatBreaks.isNotEmpty()) {
            withContext(Dispatchers.IO) {
                val fxDir = File(context.cacheDir, "synth_beats").apply { if (!exists()) mkdirs() }
                val riserFile = File(fxDir, "reentry_riser_450.wav")
                if (!riserFile.exists() || riserFile.length() <= 44L) {
                    val pcm = ProceduralBeatSynthesizer.synthesizeReentryRiser48kStereo(450L)
                    riserFile.writeBytes(TtsSilenceTrimmer.encodeWavBytes(pcm, 48_000, 2))
                }
                val crashFile = File(fxDir, "reentry_beat1_crash.wav")
                if (!crashFile.exists() || crashFile.length() <= 44L) {
                    val pcm = ProceduralBeatSynthesizer.synthesizeBeat1Crash48kStereo()
                    crashFile.writeBytes(TtsSilenceTrimmer.encodeWavBytes(pcm, 48_000, 2))
                }
                map["RHYME_REENTRY_RISER"] = Uri.fromFile(riserFile)
                map["RHYME_BEAT1_CRASH"] = Uri.fromFile(crashFile)
            }
        } else if (project.mode == ProjectMode.RANKING) {
            withContext(Dispatchers.IO) {
                if (project.freezeSpotlightEnabled) {
                    map["__RANKING_FREEZE_STOP__"] = Uri.fromFile(
                        RankingProceduralBgm.writeMicroFoleyWavIfNeeded(context, "FREEZE_STOP")
                    )
                }
                if (project.hostRoamingEnabled && project.hostMascotEnabled) {
                    map["__RANKING_ROAM_WHOOSH__"] = Uri.fromFile(
                        RankingProceduralBgm.writeMicroFoleyWavIfNeeded(context, "ROAM_WHOOSH")
                    )
                    map["__RANKING_PUNCH_POP__"] = Uri.fromFile(
                        RankingProceduralBgm.writeMicroFoleyWavIfNeeded(context, "PUNCH_POP")
                    )
                }
            }
        }
        resolvedSfxMap = map
    }

    DisposableEffect(Unit) {
        onDispose {
            videoPlayer.release()
            secondaryPlayer.release()
            ttsAudioPlayer.release()
            bgmPlayer.release()
            sfxPlayer.release()
            secondarySfxPlayer.release()
            bleepPlayer.release()
            beatPlayer.release()
        }
    }

    // Track active segment index for Movie Recap & Ranking
    var activeSegmentKey by remember { mutableStateOf("") }
    var wasInFreezeHold by remember { mutableStateOf(false) }
    var wasInClimaxBw by remember { mutableStateOf(false) }
    var wasInNonClipPhase by remember { mutableStateOf(false) }
    var rankingBaseBgmVolume by remember { mutableStateOf(0f) }

    // Configure primary video + audio when project or mode switches
    LaunchedEffect(
        project.mode,
        project.sourceVideoUri,
        project.clipStartMs,
        project.clipEndMs,
        project.sourceClipStartMs,
        project.sourceClipEndMs,
        project.reactorVideoUri,
        project.reactorStartMs,
        project.scenes,
        project.rankingItems,
        project.rankingOrder,
        project.rankingCommentaryStyle,
        project.rankingFlashMs,
        project.rankingFlashSfx,
        project.autoTeaserEnabled,
        project.freezeSpotlightEnabled,
        project.rankingTitleLine1,
        project.rankingTitleLine2
    ) {
        relativeTimeMs = relativeTimeMs.coerceIn(0L, clipDurationMs)
        activeSegmentKey = ""
        wasInFreezeHold = false
        wasInClimaxBw = false
        wasInNonClipPhase = false
        triggeredSfxKeys.clear()

        when (project.mode) {
            ProjectMode.RHYME_CHECK -> {
                secondaryPlayer.stop()
                secondaryPlayer.clearMediaItems()
                val uriStr = project.sourceVideoUri
                if (uriStr.isNullOrBlank()) {
                    videoPlayer.stop()
                    videoPlayer.clearMediaItems()
                } else {
                    val clipped = MediaItem.Builder()
                        .setUri(Uri.parse(uriStr))
                        .setClippingConfiguration(
                            MediaItem.ClippingConfiguration.Builder()
                                .setStartPositionMs(project.clipStartMs.coerceAtLeast(0L))
                                .setEndPositionMs(project.clipEndMs.coerceAtLeast(project.clipStartMs + 500L))
                                .build()
                        )
                        .build()
                    videoPlayer.setMediaItem(clipped)
                    videoPlayer.repeatMode = Player.REPEAT_MODE_ONE
                    videoPlayer.prepare()
                    videoPlayer.seekTo(relativeTimeMs.coerceIn(0L, clipDurationMs))
                    videoPlayer.setPlaybackSpeed(playbackSpeed)
                    videoPlayer.playWhenReady = isPlaying
                }
            }
            ProjectMode.REACTION -> {
                val srcUri = project.sourceVideoUri
                val clipDur = (project.sourceClipEndMs - project.sourceClipStartMs).coerceAtLeast(500L)
                if (!srcUri.isNullOrBlank()) {
                    val item = MediaItem.Builder()
                        .setUri(Uri.parse(srcUri))
                        .setClippingConfiguration(
                            MediaItem.ClippingConfiguration.Builder()
                                .setStartPositionMs(project.sourceClipStartMs.coerceAtLeast(0L))
                                .setEndPositionMs(project.sourceClipStartMs.coerceAtLeast(0L) + clipDur)
                                .build()
                        )
                        .build()
                    videoPlayer.setMediaItem(item)
                    videoPlayer.repeatMode = Player.REPEAT_MODE_ONE
                    videoPlayer.prepare()
                    videoPlayer.seekTo(relativeTimeMs.coerceIn(0L, clipDur))
                    videoPlayer.playWhenReady = isPlaying
                } else {
                    videoPlayer.stop()
                    videoPlayer.clearMediaItems()
                }

                val rUri = project.reactorVideoUri
                if (!rUri.isNullOrBlank()) {
                    val rStart = project.reactorStartMs.coerceAtLeast(0L)
                    val item = MediaItem.Builder()
                        .setUri(Uri.parse(rUri))
                        .setClippingConfiguration(
                            MediaItem.ClippingConfiguration.Builder()
                                .setStartPositionMs(rStart)
                                .setEndPositionMs(rStart + clipDur)
                                .build()
                        )
                        .build()
                    secondaryPlayer.setMediaItem(item)
                    secondaryPlayer.repeatMode = Player.REPEAT_MODE_ONE
                    secondaryPlayer.prepare()
                    secondaryPlayer.seekTo(relativeTimeMs.coerceIn(0L, clipDur))
                    secondaryPlayer.playWhenReady = isPlaying
                } else {
                    secondaryPlayer.stop()
                    secondaryPlayer.clearMediaItems()
                }
            }
            ProjectMode.MOVIE_RECAP, ProjectMode.RANKING -> {
                secondaryPlayer.stop()
                secondaryPlayer.clearMediaItems()
                videoPlayer.repeatMode = Player.REPEAT_MODE_OFF
            }
        }
    }

    // Audio volumes & BGM / replacement audio sync
    LaunchedEffect(
        project.mode,
        project.useReplacementAudio,
        project.replacementAudioUri,
        project.audioStartMs,
        project.voiceGainDb,
        project.bgmUri,
        project.bgmFilename,
        project.bgmVolume,
        project.autoProceduralBgm,
        project.autoVaultBgm,
        project.allowProceduralBgmFallback,
        project.bgmVibe,
        project.rankingTitleLine1,
        project.rankingTitleLine2,
        project.rankingItems,
        project.rankingOrder,
        project.sourceVolume,
        project.reactorVolume,
        vaultItems,
        clipDurationMs
    ) {
        when (project.mode) {
            ProjectMode.RHYME_CHECK -> {
                bgmPlayer.stop()
                bgmPlayer.clearMediaItems()
                rankingBaseBgmVolume = 0f
                val voiceLinear = 10.0.pow(project.voiceGainDb.coerceIn(-12f, 12f) / 20.0).toFloat().coerceIn(0.1f, 1.0f)
                val audioUriStr = project.replacementAudioUri
                val useCustom = project.useReplacementAudio && !audioUriStr.isNullOrBlank()
                videoPlayer.volume = if (useCustom) 0f else voiceLinear
                if (useCustom && audioUriStr != null) {
                    val audioStart = project.audioStartMs.coerceAtLeast(0L)
                    val audioItem = MediaItem.Builder()
                        .setUri(Uri.parse(audioUriStr))
                        .setClippingConfiguration(
                            MediaItem.ClippingConfiguration.Builder()
                                .setStartPositionMs(audioStart)
                                .setEndPositionMs(audioStart + clipDurationMs)
                                .build()
                        )
                        .build()
                    ttsAudioPlayer.repeatMode = Player.REPEAT_MODE_ONE
                    ttsAudioPlayer.volume = voiceLinear
                    ttsAudioPlayer.setMediaItem(audioItem)
                    ttsAudioPlayer.prepare()
                    ttsAudioPlayer.seekTo(relativeTimeMs.coerceIn(0L, clipDurationMs))
                    ttsAudioPlayer.playWhenReady = isPlaying
                } else {
                    ttsAudioPlayer.stop()
                    ttsAudioPlayer.clearMediaItems()
                }
            }
            ProjectMode.MOVIE_RECAP -> {
                videoPlayer.volume = 0f
                rankingBaseBgmVolume = 0f
                val bgmUri = project.bgmUri
                if (!bgmUri.isNullOrBlank() && project.bgmVolume > 0.005f) {
                    bgmPlayer.setMediaItem(MediaItem.fromUri(Uri.parse(bgmUri)))
                    bgmPlayer.volume = project.bgmVolume
                    bgmPlayer.prepare()
                    bgmPlayer.playWhenReady = isPlaying
                } else {
                    bgmPlayer.stop()
                    bgmPlayer.clearMediaItems()
                }
            }
            ProjectMode.REACTION -> {
                bgmPlayer.stop()
                bgmPlayer.clearMediaItems()
                rankingBaseBgmVolume = 0f
                ttsAudioPlayer.stop()
                ttsAudioPlayer.clearMediaItems()
                videoPlayer.volume = project.sourceVolume
                secondaryPlayer.volume = project.reactorVolume
            }
            ProjectMode.RANKING -> {
                val explicitBgmUri = project.bgmUri?.takeIf { it.isNotBlank() }
                val bgmSeed = OfflineAudioPreMixer.computeRankingBgmEpisodeSeed(project, project.rankingItems.size)
                val vaultBgmItem = if (explicitBgmUri == null && project.usesAutoVaultBgm) {
                    MediaVaultRepository.pickRankingBgmTrack(vaultItems, bgmSeed)
                } else {
                    null
                }
                when {
                    explicitBgmUri != null && project.bgmVolume > 0.005f -> {
                        val vol = project.bgmVolume.coerceIn(0f, 0.45f)
                        rankingBaseBgmVolume = vol
                        bgmPlayer.setMediaItem(MediaItem.fromUri(Uri.parse(explicitBgmUri)))
                        bgmPlayer.repeatMode = Player.REPEAT_MODE_ONE
                        bgmPlayer.volume = vol
                        bgmPlayer.prepare()
                        bgmPlayer.playWhenReady = isPlaying
                    }
                    vaultBgmItem != null && project.bgmVolume > 0.005f -> {
                        val vol = project.bgmVolume.coerceIn(0f, 0.45f)
                        rankingBaseBgmVolume = vol
                        bgmPlayer.setMediaItem(MediaItem.fromUri(Uri.parse(vaultBgmItem.uri)))
                        bgmPlayer.repeatMode = Player.REPEAT_MODE_ONE
                        bgmPlayer.volume = vol
                        bgmPlayer.prepare()
                        bgmPlayer.playWhenReady = isPlaying
                    }
                    (project.autoProceduralBgm || (project.usesAutoVaultBgm && project.allowProceduralBgmFallback)) &&
                        !(project.usesAutoVaultBgm && !project.allowProceduralBgmFallback) &&
                        project.bgmVolume > 0.005f -> {
                        val seed = RankingHostChoreographer.seedFromTitle(
                            project.rankingTitleLine1,
                            project.rankingTitleLine2
                        )
                        val bgmFile = withContext(Dispatchers.IO) {
                            RankingProceduralBgm.writePreviewWavIfNeeded(context, seed, project.bgmVibe)
                        }
                        val autoVol = project.bgmVolume.coerceIn(0.05f, 0.30f)
                        rankingBaseBgmVolume = autoVol
                        bgmPlayer.setMediaItem(MediaItem.fromUri(Uri.fromFile(bgmFile)))
                        bgmPlayer.repeatMode = Player.REPEAT_MODE_ONE
                        bgmPlayer.volume = autoVol
                        bgmPlayer.prepare()
                        bgmPlayer.playWhenReady = isPlaying
                    }
                    else -> {
                        rankingBaseBgmVolume = 0f
                        bgmPlayer.stop()
                        bgmPlayer.clearMediaItems()
                    }
                }
            }
        }
    }

    LaunchedEffect(
        project.mode,
        project.beatUri,
        project.beatSpeed,
        project.beatOffsetMs,
        project.beatDurationMs
    ) {
        if (project.mode == ProjectMode.RHYME_CHECK && project.hasBeatConfig && !project.beatUri.isNullOrBlank()) {
            beatPlayer.setMediaItem(MediaItem.fromUri(Uri.parse(project.beatUri)))
            beatPlayer.repeatMode = Player.REPEAT_MODE_ONE
            beatPlayer.playbackParameters = PlaybackParameters(
                (project.beatSpeed * playbackSpeed).coerceIn(0.4f, 1.8f),
                1.0f
            )
            beatPlayer.prepare()
            val introOffsetMs = if (!project.optionalIntroTtsPath.isNullOrBlank() && project.optionalIntroDurationMs > 0L) {
                project.optionalIntroDurationMs
            } else {
                0L
            }
            val lyricPosMs = (relativeTimeMs - introOffsetMs).coerceAtLeast(0L)
            val beatDurMs = project.beatDurationMs.takeIf { it > 0L } ?: 0L
            val beatState = BeatTimelineCalculator.evaluate(
                clipTimeSec = lyricPosMs / 1000.0,
                beatDurationSec = beatDurMs / 1000.0,
                beatSpeed = project.beatSpeed,
                beatOffsetMs = project.beatOffsetMs,
                beatBreaks = project.beatBreaks
            )
            lastCompletedBreakCount = beatState.completedBreakCount
            if (beatDurMs > 0L) {
                beatPlayer.seekTo((beatState.beatSourcePosSec * 1000.0).roundToInt().toLong().coerceIn(0L, beatDurMs - 1L))
            }
            val muted = relativeTimeMs < introOffsetMs || beatState.isMutedByBreak
            beatPlayer.volume = if (muted) 0f else (project.beatVolume * beatState.breakGain).coerceIn(0f, 1f)
            beatPlayer.playWhenReady = isPlaying && !muted
        } else {
            beatPlayer.stop()
            beatPlayer.clearMediaItems()
        }
    }

    LaunchedEffect(playbackSpeed, project.beatSpeed, project.mode) {
        if (project.mode == ProjectMode.RHYME_CHECK || project.mode == ProjectMode.REACTION) {
            videoPlayer.setPlaybackSpeed(playbackSpeed)
            secondaryPlayer.setPlaybackSpeed(playbackSpeed)
            ttsAudioPlayer.setPlaybackSpeed(playbackSpeed)
            if (project.mode == ProjectMode.RHYME_CHECK && project.hasBeatConfig && !project.beatUri.isNullOrBlank()) {
                beatPlayer.playbackParameters = PlaybackParameters(
                    (project.beatSpeed * playbackSpeed).coerceIn(0.4f, 1.8f),
                    1.0f
                )
            }
        }
    }

    LaunchedEffect(isPlaying) {
        if (!isPlaying) {
            triggeredSfxKeys.clear()
            sfxPlayer.pause()
            secondarySfxPlayer.pause()
            bleepPlayer.playWhenReady = false
            beatPlayer.playWhenReady = false
        }
        if (project.mode == ProjectMode.RHYME_CHECK || project.mode == ProjectMode.REACTION) {
            if (!project.sourceVideoUri.isNullOrBlank()) videoPlayer.playWhenReady = isPlaying
            if (project.mode == ProjectMode.REACTION && !project.reactorVideoUri.isNullOrBlank()) {
                secondaryPlayer.playWhenReady = isPlaying
            }
            if (project.mode == ProjectMode.RHYME_CHECK && project.useReplacementAudio && !project.replacementAudioUri.isNullOrBlank()) {
                ttsAudioPlayer.playWhenReady = isPlaying
            }
            if (project.mode == ProjectMode.RHYME_CHECK && project.hasBeatConfig && !project.beatUri.isNullOrBlank()) {
                val introOffsetMs = if (!project.optionalIntroTtsPath.isNullOrBlank() && project.optionalIntroDurationMs > 0L) {
                    project.optionalIntroDurationMs
                } else {
                    0L
                }
                val lyricPosMs = (relativeTimeMs - introOffsetMs).coerceAtLeast(0L)
                val beatDurMs = if (project.beatDurationMs > 0L) project.beatDurationMs else beatPlayer.duration.takeIf { it > 0L } ?: 0L
                val beatState = BeatTimelineCalculator.evaluate(
                    clipTimeSec = lyricPosMs / 1000.0,
                    beatDurationSec = beatDurMs / 1000.0,
                    beatSpeed = project.beatSpeed,
                    beatOffsetMs = project.beatOffsetMs,
                    beatBreaks = project.beatBreaks
                )
                beatPlayer.playWhenReady = isPlaying && relativeTimeMs >= introOffsetMs && !beatState.isMutedByBreak
            }
        } else {
            videoPlayer.playWhenReady = isPlaying
            if (project.mode == ProjectMode.MOVIE_RECAP) {
                ttsAudioPlayer.playWhenReady = isPlaying
            } else if (!isPlaying) {
                ttsAudioPlayer.playWhenReady = false
            }
            val hasRankingBgm = project.mode == ProjectMode.RANKING &&
                rankingBaseBgmVolume > 0.001f &&
                bgmPlayer.mediaItemCount > 0
            if ((project.mode == ProjectMode.MOVIE_RECAP && !project.bgmUri.isNullOrBlank()) || hasRankingBgm) {
                bgmPlayer.playWhenReady = isPlaying
            }
        }
    }

    fun triggerSfx(key: String, cue: String, volume: Float) {
        if (key in triggeredSfxKeys) return
        val uri = resolvedSfxMap[cue.trim()] ?: return
        val safeVol = volume.coerceIn(0f, 1f)
        if (safeVol <= 0.005f) return
        triggeredSfxKeys += key
        val targetPlayer = when {
            !sfxPlayer.isPlaying -> sfxPlayer
            !secondarySfxPlayer.isPlaying -> secondarySfxPlayer
            else -> {
                val chosen = if (nextSfxUsePrimary) sfxPlayer else secondarySfxPlayer
                nextSfxUsePrimary = !nextSfxUsePrimary
                chosen
            }
        }
        targetPlayer.setMediaItem(MediaItem.fromUri(uri))
        targetPlayer.volume = safeVol
        targetPlayer.prepare()
        targetPlayer.play()
    }

    fun syncSegmentForTime(targetMs: Long, forceSeek: Boolean) {
        if (forceSeek) {
            triggeredSfxKeys.clear()
        }
        when (project.mode) {
            ProjectMode.MOVIE_RECAP -> {
                val scenes = project.scenes
                if (scenes.isEmpty()) return
                var cursor = 0L
                var matchedIdx = 0
                var offsetInScene = 0L
                for (i in scenes.indices) {
                    val dur = scenes[i].activeDurationMs
                    if (targetMs < cursor + dur || i == scenes.lastIndex) {
                        matchedIdx = i
                        offsetInScene = (targetMs - cursor).coerceIn(0L, dur)
                        break
                    }
                    cursor += dur
                }
                val scene = scenes[matchedIdx]
                val segKey = "recap_${scene.id}_${scene.clipStartMs}_${scene.fittedClipEndMs}_${scene.ttsAudioPath}"
                if (segKey != activeSegmentKey) {
                    activeSegmentKey = segKey
                    val srcUri = project.sourceVideoUri
                    if (!srcUri.isNullOrBlank()) {
                        val media = MediaItem.Builder()
                            .setUri(Uri.parse(srcUri))
                            .setClippingConfiguration(
                                MediaItem.ClippingConfiguration.Builder()
                                    .setStartPositionMs(scene.clipStartMs.coerceAtLeast(0L))
                                    .setEndPositionMs(scene.fittedClipEndMs.coerceAtLeast(scene.clipStartMs + 500L))
                                    .build()
                            )
                            .build()
                        videoPlayer.setMediaItem(media)
                        videoPlayer.volume = 0f
                        videoPlayer.setPlaybackSpeed((scene.playbackSpeed * playbackSpeed).coerceIn(0.5f, 1.5f))
                        videoPlayer.prepare()
                        videoPlayer.seekTo((offsetInScene * scene.playbackSpeed).toLong())
                        videoPlayer.playWhenReady = isPlaying
                    }
                    val ttsFile = scene.ttsAudioPath?.let { File(it) }?.takeIf { it.exists() }
                    if (ttsFile != null) {
                        ttsAudioPlayer.repeatMode = Player.REPEAT_MODE_OFF
                        ttsAudioPlayer.setMediaItem(MediaItem.fromUri(Uri.fromFile(ttsFile)))
                        ttsAudioPlayer.prepare()
                        ttsAudioPlayer.seekTo(offsetInScene)
                        ttsAudioPlayer.playWhenReady = isPlaying
                    } else {
                        ttsAudioPlayer.stop()
                        ttsAudioPlayer.clearMediaItems()
                    }
                } else if (forceSeek) {
                    if (!project.sourceVideoUri.isNullOrBlank()) {
                        videoPlayer.seekTo((offsetInScene * scene.playbackSpeed).toLong())
                    }
                    if (!scene.ttsAudioPath.isNullOrBlank()) {
                        ttsAudioPlayer.seekTo(offsetInScene)
                    }
                }
                if (isPlaying && project.sfxVolume > 0.005f && !scene.sfxCue.isNullOrBlank()) {
                    val triggerMs = (cursor + (scene.sfxOffsetSec * 1000.0).toLong()).coerceAtLeast(0L)
                    val sfxKey = "recap_${scene.id}_${scene.sfxCue}"
                    if (targetMs in triggerMs..(triggerMs + 220L)) {
                        triggerSfx(sfxKey, scene.sfxCue, project.sfxVolume)
                    }
                }
            }
            ProjectMode.RANKING -> {
                val timeline = RankingTimelinePlan.build(project)
                val slots = timeline.slots
                val clipSpeed = project.clipPlaybackSpeed.coerceIn(1.0f, 1.08f)
                val inTeaser = RankingTimelinePlan.isInTeaserFlash(timeline, targetMs)

                if (inTeaser && timeline.teaserSegment != null) {
                    val teaser = timeline.teaserSegment
                    val segKey = "rank_teaser_${teaser.item.id}"
                    val tUri = teaser.item.videoUri ?: project.sourceVideoUri
                    val tOutOffset = (targetMs - teaser.outputStartMs).coerceIn(0L, teaser.durationMs)
                    val tSrcOffset = if (clipSpeed <= 1.001f) {
                        tOutOffset
                    } else {
                        kotlin.math.round(tOutOffset * clipSpeed.toDouble()).toLong().coerceAtLeast(0L)
                    }
                    val teaserPitch = project.clipAudioPitch.coerceIn(0.85f, 1.15f)
                    if (segKey != activeSegmentKey) {
                        activeSegmentKey = segKey
                        wasInFreezeHold = false
                        wasInClimaxBw = false
                        if (!tUri.isNullOrBlank()) {
                            val media = MediaItem.Builder()
                                .setUri(Uri.parse(tUri))
                                .setClippingConfiguration(
                                    MediaItem.ClippingConfiguration.Builder()
                                        .setStartPositionMs(teaser.sourceStartMs)
                                        .setEndPositionMs(teaser.sourceEndMs.coerceAtLeast(teaser.sourceStartMs + 250L))
                                        .build()
                                )
                                .build()
                            videoPlayer.setMediaItem(media)
                            videoPlayer.playbackParameters = PlaybackParameters(
                                (clipSpeed * playbackSpeed).coerceIn(0.4f, 1.8f),
                                teaserPitch
                            )
                            videoPlayer.prepare()
                            videoPlayer.seekTo(tSrcOffset)
                            videoPlayer.playWhenReady = isPlaying
                        }
                        ttsAudioPlayer.stop()
                        ttsAudioPlayer.clearMediaItems()
                    } else {
                        videoPlayer.playbackParameters = PlaybackParameters(
                            (clipSpeed * playbackSpeed).coerceIn(0.4f, 1.8f),
                            teaserPitch
                        )
                        if (forceSeek && !tUri.isNullOrBlank()) {
                            videoPlayer.seekTo(tSrcOffset)
                        }
                    }
                    videoPlayer.volume = 0f
                    if (bleepPlayer.playWhenReady) bleepPlayer.playWhenReady = false
                    if (isPlaying && targetMs in 0L..220L) {
                        val teaserGain = ((project.rankingFlashSfxVolume.takeIf { it > 0.05f } ?: 0.55f) * 0.72f)
                            .coerceIn(0.15f, 0.70f)
                        triggerSfx(key = "rank_teaser_riser", cue = "TENSION_RISER", volume = teaserGain)
                    }
                    return
                }

                val slot = RankingTimelineHelper.resolveActiveSlot(slots, targetMs) ?: return
                val inBlackFlash = RankingTimelineHelper.isInBlackFlash(slot, targetMs)
                val inWhiteIntro = !inBlackFlash &&
                    RankingTimelinePlan.isInWhiteCardIntroPhase(slot, targetMs, project.autoTeaserEnabled)
                val inPostMeme = !inBlackFlash &&
                    RankingTimelinePlan.isInPostClipMemePhase(slot, targetMs)
                val offsetAfterFlash = (targetMs - slot.slotStartMs).coerceAtLeast(0L)
                val inIntroHold = !inWhiteIntro && !inPostMeme && slot.hasIntroHold &&
                    targetMs >= slot.slotStartMs && targetMs < slot.clipStartMs
                val inPhaseB = !inBlackFlash && !inWhiteIntro && !inIntroHold && !inPostMeme
                val inFreeze = inPhaseB && RankingTimelinePlan.isInFreezeHold(slot, targetMs)
                val inClimaxBw = inPhaseB && RankingTimelinePlan.isInClimaxBwDrop(slot, targetMs, project.sfxVolume)
                val bwWindow = if (inClimaxBw) {
                    RankingTimelinePlan.resolveClimaxBwWindowMs(slot.item, project.sfxVolume)
                } else {
                    null
                }
                val nonClipPhase = inWhiteIntro || inPostMeme
                val holdVideoNow = inWhiteIntro || inPostMeme || inFreeze || inClimaxBw
                val clipOffset = RankingTimelinePlan.mapOutputMsToSourceClipElapsedMs(slot, targetMs)
                val targetHoldSeekMs = when {
                    inWhiteIntro -> 0L
                    inPostMeme -> slot.item.clipDurationMs
                    inIntroHold -> offsetAfterFlash
                    inFreeze -> slot.freezeSourceRelMs.coerceAtLeast(0L)
                    inClimaxBw && bwWindow != null -> bwWindow.first.coerceAtLeast(0L)
                    else -> clipOffset
                }
                val segKey = "rank_${slot.item.id}_${inBlackFlash}_$inIntroHold"
                val slotClipPitch = OfflineAudioPreMixer.resolveRankingClipPitch(project, slot.displayOrderIndex)
                val targetVideoParams = if (inIntroHold) {
                    PlaybackParameters(playbackSpeed.coerceIn(0.4f, 1.8f), 1.0f)
                } else {
                    PlaybackParameters((clipSpeed * playbackSpeed).coerceIn(0.4f, 1.8f), slotClipPitch)
                }

                val hasTts = !slot.item.commentaryTtsPath.isNullOrBlank() && slot.item.commentaryDurationMs > 0L
                val ttsStartMs = if (slot.hasWhiteIntroPhase || project.rankingCommentaryStyle == CommentaryStyle.INTRO_BEFORE_CLIP) {
                    slot.slotStartMs
                } else {
                    slot.clipStartMs
                }
                val availTtsWindowMs = (slot.phaseBEndMs - ttsStartMs).coerceAtLeast(250L)
                val ttsFit = OfflineAudioPreMixer.computeTtsSpeedFit(
                    ttsDurationMs = slot.item.commentaryDurationMs,
                    availableWindowMs = availTtsWindowMs,
                    baseSpeed = project.ttsSpeed
                )
                val ttsFitDurMs = if (hasTts) ttsFit.fittedDurationMs else 0L
                val ttsEndMs = ttsStartMs + ttsFitDurMs
                val ttsElapsedMs = (targetMs - ttsStartMs).coerceAtLeast(0L)
                val shouldPlayTtsNow = !inBlackFlash && !inPostMeme && hasTts && targetMs >= ttsStartMs && targetMs < ttsEndMs

                val itemUri = slot.item.videoUri ?: project.sourceVideoUri
                if (segKey != activeSegmentKey) {
                    activeSegmentKey = segKey
                    wasInFreezeHold = inFreeze
                    wasInClimaxBw = inClimaxBw
                    wasInNonClipPhase = nonClipPhase
                    if (!inBlackFlash && !itemUri.isNullOrBlank()) {
                        val endMs = if (inIntroHold) {
                            (slot.item.clipStartMs + (slot.clipStartMs - slot.slotStartMs)).coerceAtLeast(slot.item.clipStartMs + 500L)
                        } else {
                            slot.item.clipEndMs
                        }
                        val media = MediaItem.Builder()
                            .setUri(Uri.parse(itemUri))
                            .setClippingConfiguration(
                                MediaItem.ClippingConfiguration.Builder()
                                    .setStartPositionMs(slot.item.clipStartMs)
                                    .setEndPositionMs(endMs)
                                    .build()
                            )
                            .build()
                        videoPlayer.setMediaItem(media)
                        videoPlayer.playbackParameters = targetVideoParams
                        videoPlayer.prepare()
                        videoPlayer.seekTo(targetHoldSeekMs)
                        videoPlayer.playWhenReady = isPlaying && !holdVideoNow
                    }
                    val ttsFile = slot.item.commentaryTtsPath?.let { File(it) }?.takeIf { it.exists() }
                    if (!inBlackFlash && ttsFile != null && hasTts) {
                        ttsAudioPlayer.repeatMode = Player.REPEAT_MODE_OFF
                        ttsAudioPlayer.setMediaItem(MediaItem.fromUri(Uri.fromFile(ttsFile)))
                        ttsAudioPlayer.playbackParameters = PlaybackParameters(ttsFit.speed, 1f)
                        ttsAudioPlayer.prepare()
                        ttsAudioPlayer.seekTo((ttsElapsedMs * ttsFit.speed).roundToInt().toLong().coerceAtLeast(0L))
                        ttsAudioPlayer.playWhenReady = isPlaying && shouldPlayTtsNow
                    } else {
                        ttsAudioPlayer.stop()
                        ttsAudioPlayer.clearMediaItems()
                        ttsAudioPlayer.playbackParameters = PlaybackParameters.DEFAULT
                    }
                } else {
                    if (!inBlackFlash && videoPlayer.playbackParameters != targetVideoParams) {
                        videoPlayer.playbackParameters = targetVideoParams
                    }
                    if ((inFreeze != wasInFreezeHold || inClimaxBw != wasInClimaxBw || nonClipPhase != wasInNonClipPhase) &&
                        !inBlackFlash &&
                        !itemUri.isNullOrBlank()
                    ) {
                        wasInFreezeHold = inFreeze
                        wasInClimaxBw = inClimaxBw
                        wasInNonClipPhase = nonClipPhase
                        if (holdVideoNow) {
                            videoPlayer.seekTo(targetHoldSeekMs)
                            videoPlayer.playWhenReady = false
                        } else {
                            videoPlayer.seekTo(clipOffset)
                            videoPlayer.playWhenReady = isPlaying
                        }
                    } else if (forceSeek) {
                        if (!inBlackFlash && !itemUri.isNullOrBlank()) {
                            videoPlayer.seekTo(targetHoldSeekMs)
                            videoPlayer.playWhenReady = isPlaying && !holdVideoNow
                        }
                        if (!inBlackFlash && hasTts) {
                            ttsAudioPlayer.playbackParameters = PlaybackParameters(ttsFit.speed, 1f)
                            ttsAudioPlayer.seekTo((ttsElapsedMs * ttsFit.speed).roundToInt().toLong().coerceAtLeast(0L))
                        }
                    } else if (!inBlackFlash && !holdVideoNow && videoPlayer.playWhenReady != isPlaying) {
                        videoPlayer.playWhenReady = isPlaying
                    }
                    val targetTtsPlay = isPlaying && shouldPlayTtsNow
                    if (ttsAudioPlayer.playWhenReady != targetTtsPlay) {
                        if (targetTtsPlay) {
                            ttsAudioPlayer.seekTo((ttsElapsedMs * ttsFit.speed).roundToInt().toLong().coerceAtLeast(0L))
                        }
                        ttsAudioPlayer.playWhenReady = targetTtsPlay
                    }
                }

                val isDucking = project.rankingCommentaryStyle == CommentaryStyle.DUCK_OVER_CLIP &&
                    hasTts &&
                    inPhaseB &&
                    targetMs >= maxOf(slot.clipStartMs, ttsStartMs) &&
                    targetMs < minOf(slot.phaseBEndMs, ttsEndMs)
                val inBleep = inPhaseB && !holdVideoNow && slot.item.bleepRanges.any { r ->
                    val bStart = (r.startSec * 1000.0).toLong()
                    val bEnd = (r.endSec * 1000.0).toLong()
                    clipOffset in bStart until bEnd
                }
                videoPlayer.volume = when {
                    inBlackFlash || inWhiteIntro || inIntroHold || inPostMeme || holdVideoNow || inBleep -> 0f
                    isDucking -> slot.item.clipVolume * 0.355f
                    else -> slot.item.clipVolume
                }
                if (rankingBaseBgmVolume > 0.001f) {
                    val ttsTalking = !inBlackFlash && !inPostMeme && hasTts && targetMs >= ttsStartMs && targetMs < ttsEndMs
                    val postMemeSfxActive = inPostMeme && !slot.item.postClipMeme?.sfx.isNullOrBlank()
                    val whiteBloomDucks = OfflineAudioPreMixer.computeRankingWhiteBloomDuckWindows(project, timeline)
                    val inWhiteBloomDuck = whiteBloomDucks.any { targetMs in it.startMs until it.endMs }
                    val duckFactor = when {
                        postMemeSfxActive -> OfflineAudioPreMixer.BGM_POST_MEME_SFX_DUCK_FACTOR
                        ttsTalking -> OfflineAudioPreMixer.BGM_TTS_DUCK_FACTOR
                        inWhiteBloomDuck -> OfflineAudioPreMixer.BGM_WHITE_BLOOM_DUCK_FACTOR
                        else -> 1.0f
                    }
                    val targetBgmVol = rankingBaseBgmVolume * duckFactor
                    if (abs(bgmPlayer.volume - targetBgmVol) > 0.005f) {
                        bgmPlayer.volume = targetBgmVol
                    }
                }
                val activeBeepUri = censorBeepUri
                if (isPlaying && inBleep && activeBeepUri != null) {
                    if (bleepPreparedUri != activeBeepUri) {
                        bleepPreparedUri = activeBeepUri
                        bleepPlayer.setMediaItem(MediaItem.fromUri(activeBeepUri))
                        bleepPlayer.prepare()
                    }
                    if (!bleepPlayer.playWhenReady) {
                        bleepPlayer.seekTo(0L)
                        bleepPlayer.playWhenReady = true
                    }
                } else if (bleepPlayer.playWhenReady) {
                    bleepPlayer.playWhenReady = false
                }
                if (isPlaying) {
                    if (slots.size >= 2 &&
                        (slot.displayOrderIndex > 0 || timeline.teaserSegment != null) &&
                        project.rankingFlashSfx.isNotBlank() &&
                        project.rankingFlashSfxVolume > 0.005f
                    ) {
                        val flashTriggerMs = slot.flashStartMs.coerceAtLeast(0L)
                        if (targetMs in flashTriggerMs..(flashTriggerMs + 220L)) {
                            triggerSfx(
                                key = "flash_${slot.displayOrderIndex}_${slot.item.id}",
                                cue = project.rankingFlashSfx,
                                volume = project.rankingFlashSfxVolume
                            )
                        }
                    }
                    if (slot.hasFreezeHold && targetMs in slot.freezeOutputStartMs..(slot.freezeOutputStartMs + 220L)) {
                        val freezeTtsActive = !inBlackFlash && hasTts && targetMs >= ttsStartMs && targetMs < ttsEndMs
                        val freezeGain = if (freezeTtsActive) 0.10f * 0.63f else 0.10f
                        triggerSfx(
                            key = "freeze_stop_${slot.displayOrderIndex}_${slot.item.id}",
                            cue = "__RANKING_FREEZE_STOP__",
                            volume = freezeGain
                        )
                        if (project.sfxVolume > 0.005f) {
                            triggerSfx(
                                key = "freeze_whoosh_${slot.displayOrderIndex}_${slot.item.id}",
                                cue = "WHOOSH_CUT",
                                volume = freezeGain
                            )
                        }
                    }
                    if (project.hostRoamingEnabled && project.hostMascotEnabled) {
                        val ep = RankingHostChoreographer.planEpisode(project, slots)
                        val punchOffset = ep.clips.getOrNull(slot.displayOrderIndex)?.punchlineBeatOffsetMs
                            ?: (slot.item.clipDurationMs * 0.55).toLong()
                        val outPunchOffset = RankingTimelinePlan.scaleOffsetMsForSpeed(punchOffset, clipSpeed)
                        val mappedPunch = if (slot.hasFreezeHold && punchOffset >= slot.freezeSourceRelMs) {
                            outPunchOffset + slot.freezeHoldDurationMs
                        } else outPunchOffset
                        val whooshMs = (slot.clipStartMs + mappedPunch).coerceIn(slot.clipStartMs, slot.phaseBEndMs)
                        if (targetMs in whooshMs..(whooshMs + 220L)) {
                            triggerSfx("roam_whoosh_${slot.displayOrderIndex}", "__RANKING_ROAM_WHOOSH__", 0.16f)
                            triggerSfx("punch_pop_${slot.displayOrderIndex}", "__RANKING_PUNCH_POP__", 0.18f)
                        }
                    }
                    val events = slot.item.resolvedSfxEvents(project.sfxVolume)
                    events.forEachIndexed { idx, ev ->
                        val effectiveVol = (ev.volume ?: project.sfxVolume).coerceIn(0f, 1f)
                        if (effectiveVol > 0.005f && ev.sfxCue.isNotBlank()) {
                            val rawOffsetMs = (ev.offsetSec * 1000.0).toLong().coerceIn(0L, slot.item.clipDurationMs)
                            val outOffsetMs = RankingTimelinePlan.scaleOffsetMsForSpeed(rawOffsetMs, clipSpeed)
                            val mappedOffsetMs = if (slot.hasFreezeHold && rawOffsetMs >= slot.freezeSourceRelMs) {
                                outOffsetMs + slot.freezeHoldDurationMs
                            } else outOffsetMs
                            val triggerMs = (slot.clipStartMs + mappedOffsetMs).coerceAtLeast(0L)
                            if (targetMs in triggerMs..(triggerMs + 220L)) {
                                triggerSfx(
                                    key = "rank_${slot.item.id}_${idx}_${ev.sfxCue}",
                                    cue = ev.sfxCue,
                                    volume = effectiveVol
                                )
                            }
                        }
                    }
                    val pm = slot.item.postClipMeme
                    if (slot.hasPostClipMemePhase && pm != null && pm.sfx.isNotBlank() && pm.sfxVolume > 0.005f) {
                        val pmTriggerMs = slot.phaseCStartMs.coerceAtLeast(0L)
                        if (targetMs in pmTriggerMs..(pmTriggerMs + 220L)) {
                            triggerSfx(
                                key = "post_meme_${slot.displayOrderIndex}_${slot.item.id}_${pm.sfx}",
                                cue = pm.sfx,
                                volume = pm.sfxVolume
                            )
                        }
                    }
                }
            }
            else -> Unit
        }
    }

    fun samplePreviewVocalDuckGain(lyricPosMs: Long): Float {
        if (!project.beatDucking || clipAudioEnvelope.isEmpty() || clipDurationMs <= 0L) return 1.0f
        val pos = ((lyricPosMs.toFloat() / clipDurationMs.toFloat()).coerceIn(0f, 1f)) * (clipAudioEnvelope.size - 1)
        val idx0 = pos.toInt().coerceIn(0, clipAudioEnvelope.lastIndex)
        val idx1 = (idx0 + 1).coerceIn(0, clipAudioEnvelope.lastIndex)
        val frac = pos - idx0
        val amp = (clipAudioEnvelope[idx0] + (clipAudioEnvelope[idx1] - clipAudioEnvelope[idx0]) * frac).coerceIn(0f, 1f)
        val norm = ((amp - 0.14f) / 0.16f).coerceIn(0f, 1f)
        return 1.0f - (0.42f * norm) // Ducks smoothly down to ~0.58f on active vocals
    }

    fun syncBeatForPos(posMs: Long, forceSeek: Boolean) {
        if (project.mode != ProjectMode.RHYME_CHECK || !project.hasBeatConfig || project.beatUri.isNullOrBlank()) {
            return
        }
        val introOffsetMs = if (!project.optionalIntroTtsPath.isNullOrBlank() && project.optionalIntroDurationMs > 0L) {
            project.optionalIntroDurationMs
        } else {
            0L
        }
        val lyricPosMs = (posMs - introOffsetMs).coerceAtLeast(0L)
        val beatDurMs = if (project.beatDurationMs > 0L) {
            project.beatDurationMs
        } else {
            beatPlayer.duration.takeIf { it > 0L } ?: 0L
        }
        if (beatDurMs <= 0L) return
        val beatState = BeatTimelineCalculator.evaluate(
            clipTimeSec = lyricPosMs / 1000.0,
            beatDurationSec = beatDurMs / 1000.0,
            beatSpeed = project.beatSpeed,
            beatOffsetMs = project.beatOffsetMs,
            beatBreaks = project.beatBreaks
        )
        val muted = posMs < introOffsetMs || beatState.isMutedByBreak
        val targetBeatPosMs = (beatState.beatSourcePosSec * 1000.0).roundToInt().toLong().coerceIn(0L, beatDurMs - 1L)
        val breakCompleted = beatState.completedBreakCount != lastCompletedBreakCount
        lastCompletedBreakCount = beatState.completedBreakCount
        val targetBeatSpeed = if (beatState.isTapeStopping) {
            (project.beatSpeed * playbackSpeed * beatState.tapeStopSpeedFactor).coerceIn(0.15f, 1.8f)
        } else {
            (project.beatSpeed * playbackSpeed).coerceIn(0.4f, 1.8f)
        }
        if (kotlin.math.abs(beatPlayer.playbackParameters.speed - targetBeatSpeed) > 0.02f) {
            beatPlayer.playbackParameters = PlaybackParameters(targetBeatSpeed, 1.0f)
        }
        val driftMs = BeatTimelineCalculator.circularDriftMs(
            actualMs = beatPlayer.currentPosition.coerceAtLeast(0L),
            expectedMs = targetBeatPosMs,
            durationMs = beatDurMs
        )
        if (forceSeek || breakCompleted || (!muted && !beatState.isTapeStopping && driftMs > 35L)) {
            beatPlayer.seekTo(targetBeatPosMs)
        }
        val duckGain = samplePreviewVocalDuckGain(lyricPosMs)
        val beatBoostMult = 10.0.pow(project.beatBoostDb.coerceIn(0f, 12f) / 20.0).toFloat()
        beatPlayer.volume = if (muted) {
            0f
        } else {
            (project.beatVolume * beatBoostMult * beatState.breakGain * duckGain).coerceIn(0f, 1f)
        }
        val shouldPlayBeat = isPlaying && !muted
        if (beatPlayer.playWhenReady != shouldPlayBeat) {
            beatPlayer.playWhenReady = shouldPlayBeat
        }
    }

    LaunchedEffect(seekRequestMs) {
        if (seekRequestMs != null) {
            val target = seekRequestMs.coerceIn(0L, clipDurationMs)
            relativeTimeMs = target
            onPositionChanged(target)
            if (project.mode == ProjectMode.RHYME_CHECK || project.mode == ProjectMode.REACTION) {
                triggeredSfxKeys.clear()
                if (!project.sourceVideoUri.isNullOrBlank()) videoPlayer.seekTo(target)
                if (project.mode == ProjectMode.REACTION && !project.reactorVideoUri.isNullOrBlank()) {
                    secondaryPlayer.seekTo(target)
                }
                if (project.mode == ProjectMode.RHYME_CHECK && project.useReplacementAudio && !project.replacementAudioUri.isNullOrBlank()) {
                    ttsAudioPlayer.seekTo(target)
                }
                if (project.mode == ProjectMode.RHYME_CHECK) {
                    syncBeatForPos(target, forceSeek = true)
                }
            } else {
                syncSegmentForTime(target, forceSeek = true)
            }
            onSeekRequestHandled()
        }
    }

    // Master preview frame loop
    LaunchedEffect(isPlaying, project.mode, project.sourceVideoUri, clipDurationMs, playbackSpeed) {
        var lastNanos = 0L
        while (isActive) {
            withFrameNanos { frameNanos ->
                if ((project.mode == ProjectMode.RHYME_CHECK || project.mode == ProjectMode.REACTION) &&
                    !project.sourceVideoUri.isNullOrBlank()
                ) {
                    val pos = videoPlayer.currentPosition.coerceIn(0L, clipDurationMs)
                    val wrappedAround = pos + 400L < lastRhymePosMs
                    if (wrappedAround) {
                        triggeredSfxKeys.clear()
                    }
                    lastRhymePosMs = pos
                    relativeTimeMs = pos
                    onPositionChanged(pos)
                    if (project.mode == ProjectMode.RHYME_CHECK) {
                        syncBeatForPos(pos, forceSeek = wrappedAround)
                        if (isPlaying) {
                            val introOffsetMs = if (!project.optionalIntroTtsPath.isNullOrBlank() && project.optionalIntroDurationMs > 0L) {
                                project.optionalIntroDurationMs
                            } else {
                                0L
                            }
                            val lyricPos = (pos - introOffsetMs).coerceAtLeast(0L)
                            val sfxScale = project.sfxLevel.coerceIn(0f, 1f)
                            if (project.popupSfxEnabled && project.popups.isNotEmpty() && sfxScale > 0.005f) {
                                val pop = project.popups.firstOrNull { lyricPos in it.startMs..(it.startMs + 220L) }
                                if (pop != null) {
                                    triggerSfx("rhyme_pop_${pop.id}", "POP_CALLOUT", (0.20f * sfxScale).coerceIn(0f, 1f))
                                }
                            }
                            if (project.haymakerSfx.isNotBlank() && sfxScale > 0.005f) {
                                for (pg in project.pages) {
                                    for (ln in pg.lines) {
                                        if (ln.isHaymaker && lyricPos in ln.startMs..(ln.startMs + 220L)) {
                                            triggerSfx("rhyme_haymaker_${ln.id}", project.haymakerSfx, (0.95f * sfxScale).coerceIn(0f, 1f))
                                        }
                                    }
                                }
                            }
                            val reentryFx = project.hasBeatConfig && project.beatVolume > 0.005f && (project.beatSynth?.reentryFx ?: true)
                            for (brk in project.beatBreaks) {
                                if (brk.sfx.isNotBlank() && sfxScale > 0.005f && lyricPos in brk.startMs..(brk.startMs + 220L)) {
                                    triggerSfx("rhyme_break_${brk.id}", brk.sfx, (1.0f * sfxScale).coerceIn(0f, 1f))
                                }
                                if (reentryFx && sfxScale > 0.005f && brk.endSec > brk.startSec) {
                                    val riserAt = (brk.endMs - 450L).coerceAtLeast(0L)
                                    if (lyricPos in riserAt..(riserAt + 220L)) {
                                        triggerSfx("rhyme_riser_${brk.id}", "RHYME_REENTRY_RISER", (0.62f * sfxScale).coerceIn(0f, 0.85f))
                                    }
                                    if (lyricPos in brk.endMs..(brk.endMs + 220L)) {
                                        triggerSfx("rhyme_crash_${brk.id}", "RHYME_BEAT1_CRASH", (0.68f * sfxScale).coerceIn(0f, 0.90f))
                                    }
                                }
                            }
                        }
                    }
                } else {
                    if (isPlaying) {
                        if (lastNanos != 0L) {
                            val deltaMs = (((frameNanos - lastNanos) / 1_000_000.0) * playbackSpeed).toLong()
                            val next = relativeTimeMs + deltaMs
                            if (next >= clipDurationMs) {
                                relativeTimeMs = 0L
                                triggeredSfxKeys.clear()
                            } else {
                                relativeTimeMs = next
                            }
                            onPositionChanged(relativeTimeMs)
                        }
                        lastNanos = frameNanos
                    } else {
                        lastNanos = 0L
                    }
                    if (project.mode == ProjectMode.MOVIE_RECAP || project.mode == ProjectMode.RANKING) {
                        syncSegmentForTime(relativeTimeMs, forceSeek = false)
                    }
                }
            }
        }
    }

    fun seekRelative(deltaMs: Long) {
        val next = (relativeTimeMs + deltaMs).coerceIn(0L, clipDurationMs)
        relativeTimeMs = next
        onPositionChanged(next)
        ActionTraceLogger.log(
            TraceTag.PREVIEW_TIMELINE,
            "Seek ${RhymeJsonParser.formatMsToTimestamp(next)} (${project.mode.label})"
        )
        if (project.mode == ProjectMode.RHYME_CHECK || project.mode == ProjectMode.REACTION) {
            triggeredSfxKeys.clear()
            if (!project.sourceVideoUri.isNullOrBlank()) videoPlayer.seekTo(next)
            if (project.mode == ProjectMode.REACTION && !project.reactorVideoUri.isNullOrBlank()) {
                secondaryPlayer.seekTo(next)
            }
            if (project.mode == ProjectMode.RHYME_CHECK && project.useReplacementAudio && !project.replacementAudioUri.isNullOrBlank()) {
                ttsAudioPlayer.seekTo(next)
            }
            if (project.mode == ProjectMode.RHYME_CHECK) {
                syncBeatForPos(next, forceSeek = true)
            }
        } else {
            syncSegmentForTime(next, forceSeek = true)
        }
    }

    val stageAspect = if (project.outputAspectRatio == AspectRatioMode.WIDESCREEN_16_9) 16f / 9f else 9f / 16f

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f, fill = false)
                .aspectRatio(stageAspect)
                .clip(RoundedCornerShape(18.dp))
                .background(StudioBackground)
                .border(1.5.dp, StudioBorder, RoundedCornerShape(18.dp))
                .testTag("stage_preview_box")
        ) {
            val stageW = constraints.maxWidth.toFloat()
            val stageH = constraints.maxHeight.toFloat()
            val density = LocalDensity.current

            when (project.mode) {
                ProjectMode.RHYME_CHECK -> {
                    val layoutBounds = RhymeCheckLayoutHelper.computeNormalized(project.splitRatio)
                    Column(modifier = Modifier.fillMaxSize()) {
                        Spacer(modifier = Modifier.fillMaxWidth().fillMaxHeight(layoutBounds.layer3TopFraction))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .clipToBounds()
                                .background(Color(0xFF07090D))
                        ) {
                            if (!project.sourceVideoUri.isNullOrBlank()) {
                                val haymakerPunch = RhymeCheckLayoutHelper.computeHaymakerPunchFactor(project, relativeTimeMs)
                                val (shakeX, shakeY) = RhymeCheckLayoutHelper.computeHaymakerShake(project, relativeTimeMs, stageW)
                                val effectiveZoom = project.videoZoom * haymakerPunch
                                ExoStageSurface(
                                    player = videoPlayer,
                                    videoFilter = project.videoFilter,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            scaleX = effectiveZoom
                                            scaleY = effectiveZoom
                                            translationX = project.videoOffsetX * size.width + shakeX
                                            translationY = project.videoOffsetY * size.height + shakeY
                                        }
                                )
                            } else {
                                PickVideoStagePlaceholder(onPickVideoClick = onPickVideoClick)
                            }
                        }
                    }
                }
                ProjectMode.MOVIE_RECAP -> {
                    val isLetterbox = project.outputAspectRatio == AspectRatioMode.VERTICAL_9_16 &&
                        project.recapFraming == RecapFraming.LETTERBOX_DARK
                    val activeScene = remember(project.scenes, relativeTimeMs) {
                        var cursor = 0L
                        project.scenes.firstOrNull { sc ->
                            val hit = relativeTimeMs >= cursor && relativeTimeMs < cursor + sc.activeDurationMs
                            cursor += sc.activeDurationMs
                            hit
                        } ?: project.scenes.lastOrNull()
                    }
                    val zoom = activeScene?.zoom ?: 1.08f
                    val mirror = activeScene?.mirror ?: false
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!project.sourceVideoUri.isNullOrBlank()) {
                            val boxMod = if (isLetterbox) {
                                Modifier.fillMaxWidth().aspectRatio(16f / 9f).clipToBounds()
                            } else {
                                Modifier.fillMaxSize().clipToBounds()
                            }
                            ExoStageSurface(
                                player = videoPlayer,
                                modifier = boxMod.graphicsLayer {
                                    scaleX = if (mirror) -zoom else zoom
                                    scaleY = zoom
                                }
                            )
                        } else {
                            PickVideoStagePlaceholder(onPickVideoClick = onPickVideoClick)
                        }
                    }
                }
                ProjectMode.RANKING -> {
                    val timeline = remember(
                        project.rankingItems,
                        project.rankingOrder,
                        project.rankingCommentaryStyle,
                        project.rankingFlashMs,
                        project.autoTeaserEnabled,
                        project.freezeSpotlightEnabled,
                        project.clipPlaybackSpeed,
                        project.rankingTitleLine1,
                        project.rankingTitleLine2
                    ) {
                        RankingTimelinePlan.build(project)
                    }
                    val slots = timeline.slots
                    val inTeaser = RankingTimelinePlan.isInTeaserFlash(timeline, relativeTimeMs)
                    val activeSlot = if (inTeaser) null else RankingTimelineHelper.resolveActiveSlot(slots, relativeTimeMs)
                    val activeItem = if (inTeaser) timeline.teaserSegment?.item else activeSlot?.item
                    val activeUri = activeItem?.videoUri ?: project.sourceVideoUri
                    val zoom = activeItem?.zoom ?: 1.1f
                    val cropX = activeItem?.cropX ?: 0.5f
                    val cropZoom = activeItem?.cropZoom ?: 1.0f
                    val offsetY = activeItem?.offsetY ?: 0f
                    val activeFlipH = activeItem?.flipH ?: false
                    val colorBoostActive = activeItem?.let { project.effectiveVideoColorBoost(it) } ?: project.videoColorBoost
                    val titleSeed = RankingHostChoreographer.seedFromTitle(project.rankingTitleLine1, project.rankingTitleLine2)
                    val shieldWarmTint = ((titleSeed + (activeSlot?.displayOrderIndex ?: 0)) % 2 == 0)
                    val shieldCropScale = if (project.visualShieldEnabled) 1.08f else 1.0f
                    val basePanNorm = com.example.export.VideoLayoutTransform.computeRankingHorizontalPanNorm(
                        zoom = zoom,
                        cropX = cropX,
                        cropZoom = cropZoom,
                        visualShieldEnabled = project.visualShieldEnabled
                    )
                    val hasDynamicBwClip = remember(project.rankingItems) {
                        project.rankingItems.any { it.climaxBwDrop }
                    }
                    val isClimaxBwNow = !inTeaser &&
                        activeSlot != null &&
                        RankingTimelinePlan.isInClimaxBwDrop(activeSlot, relativeTimeMs, project.sfxVolume)
                    val impact = RankingTimelineHelper.computeCombinedRankingTransform(
                        project = project,
                        slots = slots,
                        relativeTimeMs = relativeTimeMs,
                        viewportWidthPx = stageW
                    )
                    val topBarPx = if (project.cleanMinimalFrame) {
                        RankingLayoutHelper.RANKING_CLEAN_TOP_BAR_HEIGHT
                    } else {
                        RankingLayoutHelper.RANKING_TOP_BAR_HEIGHT
                    }
                    Column(modifier = Modifier.fillMaxSize()) {
                        Spacer(modifier = Modifier.fillMaxWidth().fillMaxHeight(topBarPx / 1920f))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .clipToBounds()
                                .background(Color(0xFF000000))
                        ) {
                            if (!activeUri.isNullOrBlank()) {
                                ExoStageSurface(
                                    player = videoPlayer,
                                    visualShieldEnabled = project.visualShieldEnabled,
                                    visualShieldWarmTint = shieldWarmTint,
                                    forceTextureView = hasDynamicBwClip,
                                    climaxBwActive = isClimaxBwNow,
                                    videoColorBoost = colorBoostActive,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            val absScale = zoom * cropZoom.coerceIn(1.0f, 1.4f) * impact.scale * shieldCropScale
                                            scaleX = if (activeFlipH) -absScale else absScale
                                            scaleY = absScale
                                            rotationZ = impact.rotationDeg
                                            translationX = basePanNorm * (size.width * 0.5f) + impact.translateXPx
                                            translationY = offsetY * size.height + impact.translateYPx
                                        }
                                )
                            } else {
                                PickVideoStagePlaceholder(onPickVideoClick = onPickVideoClick)
                            }
                        }
                    }
                }
                ProjectMode.REACTION -> {
                    if (project.reactionLayout == ReactionLayout.SPLIT_SCREEN) {
                        val split = project.reactionSplitRatio.coerceIn(0.40f, 0.60f)
                        Column(modifier = Modifier.fillMaxSize()) {
                            val topIsSource = !project.swapPositions
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .fillMaxHeight(split)
                                    .clipToBounds()
                                    .background(Color(0xFF07090D))
                            ) {
                                val topPlayer = if (topIsSource) videoPlayer else secondaryPlayer
                                val topUri = if (topIsSource) project.sourceVideoUri else project.reactorVideoUri
                                val topZoom = if (topIsSource) project.sourceZoom else project.reactorZoom
                                val topOffY = if (topIsSource) project.sourceOffsetY else project.reactorOffsetY
                                if (!topUri.isNullOrBlank()) {
                                    ExoStageSurface(
                                        player = topPlayer,
                                        modifier = Modifier.fillMaxSize().graphicsLayer {
                                            scaleX = topZoom
                                            scaleY = topZoom
                                            translationY = topOffY * size.height
                                        }
                                    )
                                } else {
                                    PickVideoStagePlaceholder(
                                        title = if (topIsSource) "Pick Source Video" else "Pick Reactor Cam",
                                        onPickVideoClick = onPickVideoClick
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .clipToBounds()
                                    .background(Color(0xFF07090D))
                            ) {
                                val botPlayer = if (topIsSource) secondaryPlayer else videoPlayer
                                val botUri = if (topIsSource) project.reactorVideoUri else project.sourceVideoUri
                                val botZoom = if (topIsSource) project.reactorZoom else project.sourceZoom
                                val botOffY = if (topIsSource) project.reactorOffsetY else project.sourceOffsetY
                                if (!botUri.isNullOrBlank()) {
                                    ExoStageSurface(
                                        player = botPlayer,
                                        modifier = Modifier.fillMaxSize().graphicsLayer {
                                            scaleX = botZoom
                                            scaleY = botZoom
                                            translationY = botOffY * size.height
                                        }
                                    )
                                } else {
                                    PickVideoStagePlaceholder(
                                        title = if (topIsSource) "Pick Reactor Cam" else "Pick Source Video",
                                        onPickVideoClick = onPickVideoClick
                                    )
                                }
                            }
                        }
                    } else {
                        Box(modifier = Modifier.fillMaxSize().clipToBounds()) {
                            if (!project.sourceVideoUri.isNullOrBlank()) {
                                ExoStageSurface(
                                    player = videoPlayer,
                                    modifier = Modifier.fillMaxSize().graphicsLayer {
                                        scaleX = project.sourceZoom
                                        scaleY = project.sourceZoom
                                        translationY = project.sourceOffsetY * size.height
                                    }
                                )
                            } else {
                                PickVideoStagePlaceholder(onPickVideoClick = onPickVideoClick)
                            }
                            val pip = ReactionLayoutHelper.computePipNormalizedRect(project.pipCorner, project.pipScale)
                            val pipLeftPx = (pip.left * stageW).roundToInt()
                            val pipTopPx = (pip.top * stageH).roundToInt()
                            val pipW = with(density) { ((pip.right - pip.left) * stageW).toDp() }
                            val pipH = with(density) { ((pip.bottom - pip.top) * stageH).toDp() }
                            Box(
                                modifier = Modifier
                                    .offset { IntOffset(pipLeftPx, pipTopPx) }
                                    .size(pipW, pipH)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF0E121A))
                            ) {
                                if (!project.reactorVideoUri.isNullOrBlank()) {
                                    ExoStageSurface(
                                        player = secondaryPlayer,
                                        modifier = Modifier.fillMaxSize().graphicsLayer {
                                            scaleX = project.reactorZoom
                                            scaleY = project.reactorZoom
                                            translationY = project.reactorOffsetY * size.height
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Shared WYSIWYG Canvas Overlay
            val renderProject = remember(project, clipAudioEnvelope, clipSpectrumEnvelope, rankingTtsEnvelopes) {
                when {
                    project.mode == ProjectMode.RHYME_CHECK &&
                        (clipAudioEnvelope.isNotEmpty() || clipSpectrumEnvelope.isNotEmpty()) -> {
                        project.copy(
                            audioEnvelope = if (clipAudioEnvelope.isNotEmpty()) clipAudioEnvelope else project.audioEnvelope,
                            spectrumEnvelope = if (clipSpectrumEnvelope.isNotEmpty()) clipSpectrumEnvelope else project.spectrumEnvelope
                        )
                    }
                    project.mode == ProjectMode.RANKING && project.hostMascotEnabled && rankingTtsEnvelopes.isNotEmpty() -> {
                        val updatedItems = project.rankingItems.map { item ->
                            val path = item.commentaryTtsPath
                            if (item.commentaryEnvelope.isEmpty() && !path.isNullOrBlank()) {
                                val env = rankingTtsEnvelopes[path]
                                if (!env.isNullOrEmpty()) item.copy(commentaryEnvelope = env) else item
                            } else item
                        }
                        project.copy(rankingItems = updatedItems)
                    }
                    else -> project
                }
            }
            Canvas(modifier = Modifier.fillMaxSize()) {
                canvasDrawer.draw(
                    canvas = drawContext.canvas.nativeCanvas,
                    width = size.width.toInt(),
                    height = size.height.toInt(),
                    relativeTimeMs = relativeTimeMs,
                    project = renderProject,
                    clearBottomToTransparent = false
                )
            }

            // Interactive Tap-to-Place overlay for Focus Callout coordinates inside Video Viewport
            val pickingItemId = focusCalloutPickingItemId
            if (pickingItemId != null && project.mode == ProjectMode.RANKING && onPickFocusCalloutPoint != null) {
                val vpRect = RankingLayoutHelper.computeVideoViewportRect(
                    width = stageW.roundToInt().coerceAtLeast(1),
                    height = stageH.roundToInt().coerceAtLeast(1),
                    cleanMinimalFrame = project.cleanMinimalFrame
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(pickingItemId, stageW, stageH, project.cleanMinimalFrame) {
                            detectTapGestures { tapOffset ->
                                val vpW = vpRect.width().coerceAtLeast(1f)
                                val vpH = vpRect.height().coerceAtLeast(1f)
                                if (tapOffset.y >= vpRect.top) {
                                    val normX = ((tapOffset.x - vpRect.left) / vpW).coerceIn(0f, 1f)
                                    val normY = ((tapOffset.y - vpRect.top) / vpH).coerceIn(0f, 1f)
                                    onPickFocusCalloutPoint(pickingItemId, normX, normY)
                                }
                            }
                        }
                        .testTag("focus_callout_tap_overlay")
                ) {
                    Surface(
                        color = Color(0xDD0F172A),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.5.dp, StudioSecondary),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Tap inside video to place Focus Callout",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioSecondary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                            TextButton(
                                onClick = { onCancelPickingFocusCallout?.invoke() },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("cancel_focus_pick_btn")
                            ) {
                                Text("Cancel", style = MaterialTheme.typography.labelSmall, color = Color.White, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }

            // Preview-only Safe-Zone Guide overlay (NEVER drawn into exported MP4)
            if (safeZonePlatform != SafeZonePlatform.OFF) {
                SafeZoneGuideOverlay(
                    platform = safeZonePlatform,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Transport, -2s/+2s, Speed, and Timeline Scrubber
        Surface(
            color = StudioSurface,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, StudioBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = RhymeJsonParser.formatMsToTimestamp(relativeTimeMs),
                        style = MaterialTheme.typography.labelMedium,
                        color = StudioPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(
                            onClick = { seekRelative(-relativeTimeMs) },
                            modifier = Modifier.testTag("restart_preview_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Replay,
                                contentDescription = "Restart clip",
                                tint = StudioOnSurfaceMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        OutlinedButton(
                            onClick = { seekRelative(-2000L) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .defaultMinSize(minWidth = 52.dp, minHeight = 36.dp)
                                .testTag("rewind_2s_btn")
                        ) {
                            Text("-2s", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                        }

                        FilledIconButton(
                            onClick = { isPlaying = !isPlaying },
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = StudioPrimary,
                                contentColor = StudioBackground
                            ),
                            shape = CircleShape,
                            modifier = Modifier.testTag("play_pause_button")
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = stringResource(R.string.cd_play_pause),
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        OutlinedButton(
                            onClick = { seekRelative(2000L) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .defaultMinSize(minWidth = 52.dp, minHeight = 36.dp)
                                .testTag("forward_2s_btn")
                        ) {
                            Text("+2s", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                        }
                    }

                    Text(
                        text = RhymeJsonParser.formatMsToTimestamp(clipDurationMs),
                        style = MaterialTheme.typography.labelMedium,
                        color = StudioOnSurfaceMuted,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                Slider(
                    value = (relativeTimeMs.toFloat() / clipDurationMs.toFloat()).coerceIn(0f, 1f),
                    onValueChange = { frac ->
                        val next = (frac * clipDurationMs).toLong().coerceIn(0L, clipDurationMs)
                        relativeTimeMs = next
                        onPositionChanged(next)
                        if (project.mode == ProjectMode.RHYME_CHECK || project.mode == ProjectMode.REACTION) {
                            triggeredSfxKeys.clear()
                            if (!project.sourceVideoUri.isNullOrBlank()) videoPlayer.seekTo(next)
                            if (project.mode == ProjectMode.REACTION && !project.reactorVideoUri.isNullOrBlank()) {
                                secondaryPlayer.seekTo(next)
                            }
                            if (project.mode == ProjectMode.RHYME_CHECK && project.useReplacementAudio && !project.replacementAudioUri.isNullOrBlank()) {
                                ttsAudioPlayer.seekTo(next)
                            }
                            if (project.mode == ProjectMode.RHYME_CHECK) {
                                syncBeatForPos(next, forceSeek = true)
                            }
                        } else {
                            syncSegmentForTime(next, forceSeek = true)
                        }
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = StudioPrimary,
                        activeTrackColor = StudioPrimary,
                        inactiveTrackColor = StudioSurfaceElevated
                    ),
                    modifier = Modifier.fillMaxWidth().height(32.dp).testTag("timeline_scrubber")
                )

                if (showSpeedSelector || onSafeZoneChanged != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (showSpeedSelector) {
                            listOf(0.5f to "0.5×", 0.75f to "0.75×", 1.0f to "1.0×").forEach { (spd, lbl) ->
                                val selected = kotlin.math.abs(playbackSpeed - spd) < 0.05f
                                Surface(
                                    onClick = { onSpeedChanged(spd) },
                                    color = if (selected) StudioPrimary else StudioSurfaceElevated,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, if (selected) StudioPrimary else StudioBorder),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("speed_${lbl}")
                                ) {
                                    Text(
                                        text = lbl,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selected) StudioOnPrimary else StudioOnSurface,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                        if (onSafeZoneChanged != null) {
                            Surface(
                                onClick = {
                                    val entries = SafeZonePlatform.entries
                                    val next = entries[(entries.indexOf(safeZonePlatform) + 1) % entries.size]
                                    onSafeZoneChanged(next)
                                },
                                color = if (safeZonePlatform != SafeZonePlatform.OFF) StudioSecondary else StudioSurfaceElevated,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, if (safeZonePlatform != SafeZonePlatform.OFF) StudioSecondary else StudioBorder),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("safe_zone_selector")
                            ) {
                                Text(
                                    text = "Safe: ${safeZonePlatform.label}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (safeZonePlatform != SafeZonePlatform.OFF) StudioOnPrimary else StudioOnSurface,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Preview-only HUD overlay visualizing platform UI obstacles (YT Shorts / TikTok / Reels).
 * Never invoked from ViralCutCanvasDrawer or ViralCutTransformerExporter.
 */
@Composable
private fun SafeZoneGuideOverlay(
    platform: SafeZonePlatform,
    modifier: Modifier = Modifier
) {
    val accent = when (platform) {
        SafeZonePlatform.YOUTUBE_SHORTS -> Color(0xFFEF4444)
        SafeZonePlatform.TIKTOK -> Color(0xFF38BDF8)
        SafeZonePlatform.INSTAGRAM_REELS -> Color(0xFFF472B6)
        SafeZonePlatform.OFF -> return
    }
    Box(modifier = modifier.testTag("safe_zone_overlay")) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val dash = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f)
            val topObstructionFrac = when (platform) {
                SafeZonePlatform.YOUTUBE_SHORTS -> 0.10f
                SafeZonePlatform.TIKTOK -> 0.11f
                SafeZonePlatform.INSTAGRAM_REELS -> 0.11f
                SafeZonePlatform.OFF -> 0f
            }
            val rightRailFrac = 0.16f // X > 84%
            val rightRailTopFrac = 0.46f
            val rightRailBottomFrac = 0.82f
            val bottomCaptionFrac = 0.19f // Y > 81%

            // Shaded unsafe zones (Top HUD, Right Action Rail X>84% Y=46..82%, Bottom Dead-Zone Y>81%)
            drawRect(
                color = accent.copy(alpha = 0.13f),
                topLeft = Offset.Zero,
                size = Size(size.width, size.height * topObstructionFrac)
            )
            drawRect(
                color = accent.copy(alpha = 0.18f),
                topLeft = Offset(size.width * (1f - rightRailFrac), size.height * rightRailTopFrac),
                size = Size(size.width * rightRailFrac, size.height * (rightRailBottomFrac - rightRailTopFrac))
            )
            drawRect(
                color = accent.copy(alpha = 0.18f),
                topLeft = Offset(0f, size.height * (1f - bottomCaptionFrac)),
                size = Size(size.width, size.height * bottomCaptionFrac)
            )

            // Safe interior dashed box
            val safeLeft = size.width * 0.03f
            val safeTop = size.height * topObstructionFrac
            val safeW = size.width * (1f - rightRailFrac - 0.03f)
            val safeH = size.height * (1f - topObstructionFrac - bottomCaptionFrac)
            drawRoundRect(
                color = accent.copy(alpha = 0.85f),
                topLeft = Offset(safeLeft, safeTop),
                size = Size(safeW, safeH),
                cornerRadius = CornerRadius(12f, 12f),
                style = Stroke(width = 2.5f, pathEffect = dash)
            )
        }
        Surface(
            color = accent.copy(alpha = 0.88f),
            shape = RoundedCornerShape(6.dp),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
        ) {
            Text(
                text = "${platform.label} GUIDE · NOT EXPORTED",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun ExoStageSurface(
    player: ExoPlayer,
    videoFilter: RhymeVideoFilter = RhymeVideoFilter.CLEAN,
    visualShieldEnabled: Boolean = false,
    visualShieldWarmTint: Boolean = true,
    forceTextureView: Boolean = false,
    climaxBwActive: Boolean = false,
    videoColorBoost: Boolean = false,
    modifier: Modifier = Modifier
) {
    val useTextureView = videoFilter != RhymeVideoFilter.CLEAN ||
        visualShieldEnabled ||
        forceTextureView ||
        climaxBwActive ||
        videoColorBoost
    key(useTextureView) {
        AndroidView(
            factory = { ctx ->
                val pv = if (useTextureView) {
                    (LayoutInflater.from(ctx).inflate(R.layout.texture_player_view, null) as PlayerView)
                } else {
                    PlayerView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    }
                }
                pv.useController = false
                pv.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                pv.player = player
                applyPreviewFilter(pv, videoFilter, visualShieldEnabled, visualShieldWarmTint, climaxBwActive, videoColorBoost)
                pv
            },
            update = { pv ->
                if (pv.player !== player) pv.player = player
                applyPreviewFilter(pv, videoFilter, visualShieldEnabled, visualShieldWarmTint, climaxBwActive, videoColorBoost)
            },
            modifier = modifier
        )
    }
}

@OptIn(UnstableApi::class)
private fun applyPreviewFilter(
    pv: PlayerView,
    filter: RhymeVideoFilter,
    visualShieldEnabled: Boolean = false,
    visualShieldWarmTint: Boolean = true,
    climaxBwActive: Boolean = false,
    videoColorBoost: Boolean = false
) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    val targetView = pv.videoSurfaceView ?: pv
    if (climaxBwActive) {
        val cm = ColorMatrix().apply { setSaturation(0f) }
        val contrastCm = ColorMatrix(
            floatArrayOf(
                1.26f, 0f, 0f, 0f, -24f,
                0f, 1.26f, 0f, 0f, -24f,
                0f, 0f, 1.26f, 0f, -24f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        cm.postConcat(contrastCm)
        targetView.setRenderEffect(
            RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(cm))
        )
        return
    }
    if (filter == RhymeVideoFilter.CLEAN && !visualShieldEnabled && !videoColorBoost) {
        targetView.setRenderEffect(null)
        return
    }
    var combinedCm: ColorMatrix? = null
    fun concat(next: ColorMatrix) {
        val current = combinedCm
        combinedCm = if (current == null) next else current.apply { postConcat(next) }
    }
    when (filter) {
        RhymeVideoFilter.CLEAN -> Unit
        RhymeVideoFilter.CYPHER_DARK -> {
            concat(
                ColorMatrix().apply {
                    set(
                        floatArrayOf(
                            0.92f, 0f, 0f, 0f, -10f,
                            0f, 0.96f, 0f, 0f, -8f,
                            0f, 0f, 1.06f, 0f, -4f,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                }
            )
        }
        RhymeVideoFilter.NOIR -> {
            val cm = ColorMatrix().apply { setSaturation(0f) }
            val contrastCm = ColorMatrix(
                floatArrayOf(
                    1.18f, 0f, 0f, 0f, -16f,
                    0f, 1.18f, 0f, 0f, -16f,
                    0f, 0f, 1.18f, 0f, -16f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            cm.postConcat(contrastCm)
            concat(cm)
        }
    }
    if (visualShieldEnabled && filter == RhymeVideoFilter.CLEAN) {
        val cm = ColorMatrix().apply { setSaturation(1.05f) }
        val contrastShift = -0.06f * 128f
        val rScale = if (visualShieldWarmTint) 1.03f else 0.97f
        val bScale = if (visualShieldWarmTint) 0.96f else 1.03f
        val shieldCm = ColorMatrix(
            floatArrayOf(
                1.06f * rScale, 0f, 0f, 0f, contrastShift,
                0f, 1.06f, 0f, 0f, contrastShift,
                0f, 0f, 1.06f * bScale, 0f, contrastShift,
                0f, 0f, 0f, 1f, 0f
            )
        )
        cm.postConcat(shieldCm)
        concat(cm)
    }
    if (videoColorBoost) {
        // Highlight-safe contrast (+5%) + saturation (+8%) with zero positive brightness shift
        val satCm = ColorMatrix().apply { setSaturation(1.08f) }
        val contrastShift = -0.05f * 128f
        val contrastCm = ColorMatrix(
            floatArrayOf(
                1.05f, 0f, 0f, 0f, contrastShift,
                0f, 1.05f, 0f, 0f, contrastShift,
                0f, 0f, 1.05f, 0f, contrastShift,
                0f, 0f, 0f, 1f, 0f
            )
        )
        satCm.postConcat(contrastCm)
        concat(satCm)
    }
    val finalCm = combinedCm
    targetView.setRenderEffect(
        if (finalCm != null) RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(finalCm)) else null
    )
}

@Composable
private fun PickVideoStagePlaceholder(
    title: String = "Tap to Pick Long Video",
    onPickVideoClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .clickable(onClick = onPickVideoClick)
            .padding(12.dp)
            .testTag("pick_video_stage_prompt"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Outlined.VideoLibrary,
            contentDescription = stringResource(R.string.cd_pick_video),
            tint = StudioPrimary,
            modifier = Modifier.size(28.dp)
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = StudioOnSurface,
            textAlign = TextAlign.Center
        )
        Text(
            text = "SAF Direct Stream (zero copy)",
            style = MaterialTheme.typography.labelSmall,
            color = StudioOnSurfaceMuted,
            textAlign = TextAlign.Center
        )
    }
}
