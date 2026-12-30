package com.example.ui

import android.app.Application
import android.media.MediaPlayer
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.AudioEnvelopeExtractor
import com.example.audio.FreesoundSfxRepository
import com.example.audio.ProceduralBeatSynthesizer
import com.example.data.StudioPreferencesRepository
import com.example.data.StudioSettings
import com.example.export.ExportForegroundService
import com.example.export.ExportStateHolder
import com.example.export.ExportUiState
import com.example.media.AiMemeRepository
import com.example.media.MediaVaultItem
import com.example.media.MediaVaultRepository
import com.example.media.VaultMediaType
import com.example.media.VideoGalleryRepository
import com.example.media.VideoMediaInfo
import com.example.media.VideoMetadataHelper
import com.example.model.AspectRatioMode
import com.example.model.BatchQueueItem
import com.example.model.BeatBreak
import com.example.model.BeatPunch
import com.example.model.BeatSynthConfig
import com.example.model.BeatSynthPreset
import com.example.model.BrandPreset
import com.example.model.CardTheme
import com.example.model.CommentaryStyle
import com.example.model.ExportBitrate
import com.example.model.ExportFrameRate
import com.example.model.ExportedVideoItem
import com.example.model.InstrumentVoice
import com.example.model.MemeArtStyle
import com.example.model.MemeOverlayStyle
import com.example.model.PipCorner
import com.example.model.ProjectMode
import com.example.model.RankingBgmVibe
import com.example.model.RankingFlashStyle
import com.example.model.RankingFocusCallout
import com.example.model.RankingImpactFx
import com.example.model.RankingItem
import com.example.model.RankingMemeOverlay
import com.example.model.RankingOrder
import com.example.model.RankingPostClipMeme
import com.example.model.RankingSfxEvent
import com.example.model.RankingStyle
import com.example.model.ReactionLayout
import com.example.model.RecapColorPreset
import com.example.model.RecapFitMode
import com.example.model.RecapFraming
import com.example.model.RecapScene
import com.example.model.RhymeLine
import com.example.model.RhymeMode
import com.example.model.RhymePage
import com.example.model.RhymeProject
import com.example.model.RhymeVideoFilter
import com.example.model.SafeZonePlatform
import com.example.model.TapSyncMode
import com.example.model.ThemeMode
import com.example.model.TimeRangeSec
import com.example.parser.JsonImportResult
import com.example.parser.MovieRecapDurationFitter
import com.example.parser.RhymeJsonParser
import com.example.parser.RhymeTemplates
import com.example.parser.RhymeTextParser
import com.example.render.HostArchetype
import com.example.render.HostStage
import com.example.render.HostTheme
import com.example.render.RankingTimelineHelper
import com.example.render.RhymeCheckLayoutHelper
import com.example.render.ViewportTexture
import com.example.tts.ElevenLabsClient
import com.example.util.ActionTraceLogger
import com.example.util.TraceTag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

enum class MainTab(val label: String) {
    STUDIO("Studio"),
    SYNC_PREVIEW("Preview"),
    QUEUE_EXPORT("Export"),
    VIDEOS("Videos"),
    SETTINGS("Settings")
}

data class MainUiState(
    val project: RhymeProject = RhymeTemplates.defaultProject(),
    val videoInfo: VideoMediaInfo? = null,
    val reactorVideoInfo: VideoMediaInfo? = null,
    val vaultItems: List<MediaVaultItem> = emptyList(),
    val selectedTab: MainTab = MainTab.STUDIO,
    val activePageIndex: Int = 0,
    val selectedGroupIndex: Int = 1,
    val playbackSpeed: Float = 1.0f,
    val tapSyncMode: TapSyncMode = TapSyncMode.BAR,
    val tapBarCursor: Int = 0,
    val tapSyllableLineCursor: Int = 0,
    val tapSyllableTagCursor: Int = 0,
    val bitrate: ExportBitrate = ExportBitrate.MBPS_12,
    val frameRate: ExportFrameRate = ExportFrameRate.FPS_60,
    val jsonEditorText: String = RhymeTemplates.presets.first().json,
    val jsonFeedback: String? = null,
    val isJsonError: Boolean = false,
    val jsonWarnings: List<String> = emptyList(),
    val detectedEpisodesCount: Int = 1,
    val jsonAppliedCounter: Int = 0,
    val safeZonePlatform: SafeZonePlatform = SafeZonePlatform.OFF,
    val exportedVideos: List<ExportedVideoItem> = emptyList(),
    val isLoadingVideos: Boolean = false,
    val settings: StudioSettings = StudioSettings(),
    val isSynthesizingTts: Boolean = false,
    val ttsStatusMessage: String? = null,
    val isTestingVoice: Boolean = false,
    val ttsCacheStats: Pair<Int, Long> = 0 to 0L,
    val sfxCacheStats: Pair<Int, Long> = 0 to 0L,
    val isTestingCloudflare: Boolean = false,
    val cloudflareStatusMessage: String? = null,
    val cloudflareStatusSuccess: Boolean? = null,
    val aiMemeCacheStats: Pair<Int, Long> = 0 to 0L,
    val regeneratingMemeKeys: Set<String> = emptySet(),
    val rankingPreflightWarnings: List<String> = emptyList(),
    val rhymeWaveformPeaks: List<Float> = emptyList(),
    val rhymeHasAudioTailSpike: Boolean = false,
    val rhymePreflightWarnings: List<String> = emptyList(),
    val canUndoRhymeEdit: Boolean = false,
    val canRedoRhymeEdit: Boolean = false,
    val isAuditioningBeat: Boolean = false,
    val focusCalloutPickingItemId: String? = null,
    val snackbarMessage: String? = null,
    val canUndoJsonClear: Boolean = false
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val prefsRepo = StudioPreferencesRepository(application)

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    val exportState: StateFlow<ExportUiState> = ExportStateHolder.exportState
    val batchQueue: StateFlow<List<BatchQueueItem>> = ExportStateHolder.batchQueue

    private var previewAudioPlayer: MediaPlayer? = null
    private var lastClearedJsonBackup: String? = null
    private var audioAnalysisJob: Job? = null
    private val initialPageSnapshots = mutableMapOf<String, RhymePage>()
    private val rhymeUndoStack = ArrayDeque<RhymeProject>()
    private val rhymeRedoStack = ArrayDeque<RhymeProject>()
    private val maxRhymeUndoSteps = 20

    private fun pushRhymeUndoSnapshot(snapshot: RhymeProject = _uiState.value.project) {
        if (snapshot.mode != ProjectMode.RHYME_CHECK) return
        if (rhymeUndoStack.lastOrNull() == snapshot) return
        if (rhymeUndoStack.size >= maxRhymeUndoSteps) {
            rhymeUndoStack.removeFirst()
        }
        rhymeUndoStack.addLast(snapshot)
        rhymeRedoStack.clear()
        _uiState.update {
            it.copy(
                canUndoRhymeEdit = rhymeUndoStack.isNotEmpty(),
                canRedoRhymeEdit = false
            )
        }
    }

    private fun clearRhymeHistory() {
        rhymeUndoStack.clear()
        rhymeRedoStack.clear()
        _uiState.update {
            it.copy(canUndoRhymeEdit = false, canRedoRhymeEdit = false)
        }
    }

    private fun recordInitialPageSnapshots(project: RhymeProject) {
        project.pages.forEach { page ->
            initialPageSnapshots.putIfAbsent("${project.id}|${page.id}", page)
        }
    }

    private fun attachBrandHandleSettings(project: RhymeProject, settings: StudioSettings): RhymeProject =
        project.copy(
            persistentBrandHandle = settings.brandHandle,
            lockBrandHandle = settings.lockBrandHandle
        )

    init {
        viewModelScope.launch {
            val saved = prefsRepo.settingsFlow.first()
            val stats = ElevenLabsClient.getCacheStats(application)
            val sfxStats = FreesoundSfxRepository.getCacheStats(application)
            val aiMemeStats = AiMemeRepository.getCacheStats(application)
            val vault = MediaVaultRepository.loadIndex(application)
            _uiState.update { state ->
                val restoredProject = saved.lastProjectJson?.let { raw ->
                    when (val res = RhymeJsonParser.parseJson(raw)) {
                        is JsonImportResult.Success -> res.projects.firstOrNull()
                        is JsonImportResult.Error -> null
                    }
                } ?: state.project
                val finalProject = attachBrandHandleSettings(
                    resolveVaultReferences(
                        restoredProject.copy(
                            watermark = restoredProject.watermark.ifBlank { saved.defaultWatermark }
                        ),
                        vault
                    ),
                    saved
                )
                recordInitialPageSnapshots(finalProject)
                state.copy(
                    project = finalProject,
                    vaultItems = vault,
                    bitrate = saved.defaultBitrate,
                    frameRate = saved.defaultFrameRate,
                    settings = saved,
                    ttsCacheStats = stats,
                    sfxCacheStats = sfxStats,
                    aiMemeCacheStats = aiMemeStats,
                    rankingPreflightWarnings = computeRankingPreflightWarnings(finalProject, vault),
                    rhymePreflightWarnings = computeRhymePreflightWarnings(finalProject, false),
                    jsonEditorText = RhymeJsonParser.toPrettyJson(finalProject)
                )
            }
            launchBeatSynthMaterialization(_uiState.value.project)
            launchRhymeAudioAnalysis(_uiState.value.project)
            launchRankingMemePrefetch(_uiState.value.project)
        }
        refreshGalleryVideos()
    }

    override fun onCleared() {
        stopTtsPreview()
        super.onCleared()
    }

    fun selectTab(tab: MainTab) {
        _uiState.update { it.copy(selectedTab = tab) }
        if (tab == MainTab.VIDEOS) {
            refreshGalleryVideos()
        } else if (tab == MainTab.SETTINGS) {
            refreshTtsCacheStats()
            refreshSfxCacheStats()
            refreshAiMemeCacheStats()
        }
    }

    fun switchMode(mode: ProjectMode) {
        val current = _uiState.value.project
        if (current.mode == mode) return
        val template = RhymeTemplates.defaultProjectForMode(mode)
        val merged = attachBrandHandleSettings(
            resolveVaultReferences(
                template.copy(
                    sourceVideoUri = current.sourceVideoUri,
                    sourceVideoLabel = current.sourceVideoLabel,
                    sourceVideoDurationMs = current.sourceVideoDurationMs,
                    reactorVideoUri = current.reactorVideoUri,
                    reactorVideoLabel = current.reactorVideoLabel,
                    reactorVideoDurationMs = current.reactorVideoDurationMs,
                    watermark = current.watermark.ifBlank { _uiState.value.settings.defaultWatermark }
                ),
                _uiState.value.vaultItems
            ),
            _uiState.value.settings
        )
        recordInitialPageSnapshots(merged)
        clearRhymeHistory()
        val vault = _uiState.value.vaultItems
        _uiState.update {
            it.copy(
                project = merged,
                activePageIndex = 0,
                tapBarCursor = 0,
                tapSyllableLineCursor = 0,
                tapSyllableTagCursor = 0,
                rankingPreflightWarnings = computeRankingPreflightWarnings(merged, vault),
                rhymePreflightWarnings = computeRhymePreflightWarnings(merged, false),
                rhymeWaveformPeaks = emptyList(),
                rhymeHasAudioTailSpike = false,
                jsonEditorText = RhymeJsonParser.toPrettyJson(merged),
                jsonFeedback = "Switched to ${mode.label} mode",
                isJsonError = false
            )
        }
        persistLastProject(merged)
        launchRhymeAudioAnalysis(merged)
    }

    // ---- ZERO-COPY VAULT ----
    fun onVaultFilesPicked(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val updated = MediaVaultRepository.importDocumentUris(ctx, uris)
            val resolvedProj = resolveVaultReferences(_uiState.value.project, updated)
            _uiState.update {
                it.copy(
                    vaultItems = updated,
                    project = resolvedProj,
                    rankingPreflightWarnings = computeRankingPreflightWarnings(resolvedProj, updated),
                    snackbarMessage = "Vault indexed ${uris.size} file(s) (${updated.size} total, zero copy)"
                )
            }
            persistLastProject(resolvedProj)
            launchBeatSynthMaterialization(resolvedProj)
        }
    }

    fun onVaultFolderPicked(treeUri: Uri) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val updated = MediaVaultRepository.importFolderTree(ctx, treeUri)
            val resolvedProj = resolveVaultReferences(_uiState.value.project, updated)
            _uiState.update {
                it.copy(
                    vaultItems = updated,
                    project = resolvedProj,
                    rankingPreflightWarnings = computeRankingPreflightWarnings(resolvedProj, updated),
                    snackbarMessage = "Vault folder synced (${updated.size} media items, zero copy)"
                )
            }
            persistLastProject(resolvedProj)
            launchBeatSynthMaterialization(resolvedProj)
        }
    }

    fun onRankingBgmFolderPicked(treeUri: Uri) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val updated = MediaVaultRepository.importBgmFolderTree(ctx, treeUri)
            val bgmCount = MediaVaultRepository.resolveRankingBgmTracks(updated).size
            val resolvedProj = resolveVaultReferences(_uiState.value.project, updated)
            _uiState.update {
                it.copy(
                    vaultItems = updated,
                    project = resolvedProj,
                    rankingPreflightWarnings = computeRankingPreflightWarnings(resolvedProj, updated),
                    snackbarMessage = "Linked RankingBGM folder ($bgmCount track(s) indexed, zero copy)"
                )
            }
            persistLastProject(resolvedProj)
        }
    }

    fun removeVaultItem(uri: String) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val updated = MediaVaultRepository.removeFromIndex(ctx, uri)
            _uiState.update {
                it.copy(
                    vaultItems = updated,
                    rankingPreflightWarnings = computeRankingPreflightWarnings(it.project, updated)
                )
            }
        }
    }

    fun clearVaultIndex() {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val updated = MediaVaultRepository.clearIndex(ctx)
            _uiState.update {
                it.copy(
                    vaultItems = updated,
                    rankingPreflightWarnings = computeRankingPreflightWarnings(it.project, updated),
                    snackbarMessage = "Vault index cleared"
                )
            }
        }
    }

    fun bindVaultItemToProject(item: MediaVaultItem) {
        if (item.type == VaultMediaType.IMAGE) {
            _uiState.update {
                it.copy(
                    snackbarMessage = "Image \"${item.displayName}\" is ready in Vault — reference via \"popup_img\": \"${item.displayName}\" in Rhyme JSON"
                )
            }
        } else if (item.type == VaultMediaType.AUDIO) {
            updateProject { proj ->
                if (proj.mode == ProjectMode.MOVIE_RECAP || proj.mode == ProjectMode.RANKING) {
                    proj.copy(
                        bgmUri = item.uri,
                        bgmLabel = item.displayName,
                        bgmFilename = item.displayName,
                        autoVaultBgm = false
                    )
                } else {
                    proj.copy(
                        replacementAudioUri = item.uri,
                        replacementAudioLabel = item.displayName,
                        useReplacementAudio = true
                    )
                }
            }
            _uiState.update { it.copy(snackbarMessage = "Audio bound from Vault: ${item.displayName}") }
        } else {
            val maxEnd = if (item.durationMs > 0L) item.durationMs else _uiState.value.project.clipEndMs
            updateProject { proj ->
                val adjustedStart = proj.clipStartMs.coerceIn(0L, (maxEnd - 500L).coerceAtLeast(0L))
                val adjustedEnd = if (item.durationMs > 0L && proj.clipEndMs > item.durationMs) item.durationMs
                else proj.clipEndMs.coerceAtLeast(adjustedStart + 500L)
                proj.copy(
                    sourceVideoUri = item.uri,
                    sourceVideoLabel = item.displayName,
                    mediaFilename = item.displayName,
                    sourceVideoDurationMs = item.durationMs,
                    clipStartMs = adjustedStart,
                    clipEndMs = adjustedEnd,
                    sourceClipEndMs = if (item.durationMs > 0L && proj.sourceClipEndMs > item.durationMs) item.durationMs else proj.sourceClipEndMs
                )
            }
            _uiState.update {
                it.copy(
                    videoInfo = VideoMediaInfo(item.displayName, item.durationMs, item.width, item.height),
                    snackbarMessage = "Video bound from Vault: ${item.displayName}"
                )
            }
            launchRhymeAudioAnalysis(_uiState.value.project)
        }
    }

    fun addMultipleVaultClipsToRanking(selectedItems: List<MediaVaultItem>) {
        val videoClips = selectedItems.filter { it.type == VaultMediaType.VIDEO }
        if (videoClips.isEmpty()) {
            _uiState.update { it.copy(snackbarMessage = "Add or select video clips in the Vault first.") }
            return
        }
        val slotColors = listOf("#EF4444", "#FACC15", "#38BDF8", "#4ADE80", "#C084FC", "#FB923C", "#F472B6", "#2DD4BF")
        updateProject { proj ->
            val startRank = (proj.rankingItems.maxOfOrNull { it.rank } ?: 0) + 1
            val newItems = videoClips.mapIndexed { idx, v ->
                val rankNum = startRank + idx
                val clipEnd = if (v.durationMs in 800L..5000L) v.durationMs else 4500L
                val cleanTitle = v.displayName.substringBeforeLast('.').replace('_', ' ').take(26)
                RankingItem(
                    rank = rankNum,
                    label = cleanTitle.ifBlank { "Clip #$rankNum" },
                    colorHex = slotColors[(rankNum - 1) % slotColors.size],
                    mediaFilename = v.displayName,
                    videoUri = v.uri,
                    videoLabel = v.displayName,
                    clipStartMs = 0L,
                    clipEndMs = clipEnd,
                    sfxCue = if (idx == 0) "POP_CALLOUT" else "WHOOSH_CUT"
                )
            }
            val combined = proj.rankingItems + newItems
            proj.copy(
                rankingItems = combined,
                rankingTotalSlots = maxOf(proj.rankingTotalSlots, combined.size).coerceIn(1, 10)
            )
        }
        _uiState.update {
            it.copy(
                jsonEditorText = RhymeJsonParser.toPrettyJson(_uiState.value.project),
                snackbarMessage = "Added ${videoClips.size} Vault clip(s) to Ranking"
            )
        }
    }

    private fun resolveVaultReferences(project: RhymeProject, vault: List<MediaVaultItem>): RhymeProject {
        val missing = mutableListOf<String>()
        var updated = project

        if (!updated.mediaFilename.isNullOrBlank()) {
            val match = MediaVaultRepository.findByFilename(vault, updated.mediaFilename, VaultMediaType.VIDEO)
            if (match != null) {
                updated = updated.copy(
                    sourceVideoUri = match.uri,
                    sourceVideoLabel = match.displayName,
                    sourceVideoDurationMs = match.durationMs
                )
            } else if (updated.sourceVideoUri.isNullOrBlank()) {
                missing += updated.mediaFilename!!
            }
        }
        if (!updated.bgmFilename.isNullOrBlank() &&
            !updated.bgmFilename.equals("AUTO_VAULT", ignoreCase = true)
        ) {
            val matchBgm = MediaVaultRepository.findByFilename(vault, updated.bgmFilename, VaultMediaType.AUDIO)
            if (matchBgm != null) {
                updated = updated.copy(bgmUri = matchBgm.uri, bgmLabel = matchBgm.displayName)
            } else if (updated.bgmUri.isNullOrBlank()) {
                missing += updated.bgmFilename!!
            }
        }
        fun isAudioFilenameReference(cue: String?): Boolean {
            val trimmed = cue?.trim() ?: return false
            val ext = trimmed.substringAfterLast('.', "").lowercase()
            return ext in setOf("mp3", "wav", "m4a", "aac", "ogg", "flac")
        }

        if (updated.beatFilename.isNotBlank()) {
            val matchBeat = MediaVaultRepository.findByFilename(vault, updated.beatFilename, VaultMediaType.AUDIO)
            if (matchBeat != null) {
                updated = updated.copy(
                    beatUri = matchBeat.uri,
                    beatLabel = matchBeat.displayName,
                    beatDurationMs = matchBeat.durationMs
                )
            } else if (updated.beatUri.isNullOrBlank()) {
                missing += updated.beatFilename
            }
        }
        if (isAudioFilenameReference(updated.haymakerSfx)) {
            val hmSfx = updated.haymakerSfx.trim()
            if (MediaVaultRepository.findByFilename(vault, hmSfx, VaultMediaType.AUDIO) == null) {
                missing += hmSfx
            }
        }
        if (updated.beatBreaks.isNotEmpty()) {
            updated.beatBreaks.forEach { brk ->
                if (isAudioFilenameReference(brk.sfx)) {
                    val bSfx = brk.sfx.trim()
                    if (MediaVaultRepository.findByFilename(vault, bSfx, VaultMediaType.AUDIO) == null) {
                        missing += bSfx
                    }
                }
            }
        }

        if (isAudioFilenameReference(updated.rankingFlashSfx)) {
            val flashName = updated.rankingFlashSfx.trim()
            if (MediaVaultRepository.findByFilename(vault, flashName, VaultMediaType.AUDIO) == null) {
                missing += flashName
            }
        }
        if (updated.rankingItems.isNotEmpty()) {
            val resolvedRanks = updated.rankingItems.map { item ->
                item.resolvedSfxEvents(updated.sfxVolume).forEach { ev ->
                    if (isAudioFilenameReference(ev.sfxCue)) {
                        val sfxName = ev.sfxCue.trim()
                        if (MediaVaultRepository.findByFilename(vault, sfxName, VaultMediaType.AUDIO) == null) {
                            missing += sfxName
                        }
                    }
                }
                val resolvedOverlays = if (item.memeOverlays.isEmpty()) {
                    item.memeOverlays
                } else {
                    item.memeOverlays.map { ov ->
                        if (ov.img.isNotBlank() && ov.style != MemeOverlayStyle.HOST_CUTAWAY_POP) {
                            val matchImg = MediaVaultRepository.findByFilename(vault, ov.img, VaultMediaType.IMAGE)
                            if (matchImg != null) {
                                ov.copy(resolvedUri = matchImg.uri)
                            } else {
                                if (ov.prompt.isBlank() && ov.resolvedUri.isNullOrBlank()) {
                                    missing += ov.img
                                }
                                ov
                            }
                        } else ov
                    }
                }
                val resolvedPostMeme = item.postClipMeme?.let { pm ->
                    if (pm.img.isNotBlank()) {
                        val matchImg = MediaVaultRepository.findByFilename(vault, pm.img, VaultMediaType.IMAGE)
                        if (matchImg != null) {
                            pm.copy(resolvedUri = matchImg.uri)
                        } else {
                            if (pm.prompt.isBlank() && pm.resolvedUri.isNullOrBlank()) {
                                missing += pm.img
                            }
                            pm
                        }
                    } else pm
                }
                val itemWithMemes = item.copy(
                    memeOverlays = resolvedOverlays,
                    postClipMeme = resolvedPostMeme
                )
                if (!itemWithMemes.mediaFilename.isNullOrBlank()) {
                    val matchRank = MediaVaultRepository.findByFilename(vault, itemWithMemes.mediaFilename, VaultMediaType.VIDEO)
                    if (matchRank != null) {
                        itemWithMemes.copy(videoUri = matchRank.uri, videoLabel = matchRank.displayName)
                    } else {
                        if (itemWithMemes.videoUri.isNullOrBlank()) missing += itemWithMemes.mediaFilename!!
                        itemWithMemes
                    }
                } else itemWithMemes
            }
            updated = updated.copy(rankingItems = resolvedRanks)
        }
        if (updated.scenes.isNotEmpty()) {
            updated.scenes.forEach { scene ->
                val cue = scene.sfxCue?.trim().orEmpty()
                if (isAudioFilenameReference(cue) && MediaVaultRepository.findByFilename(vault, cue, VaultMediaType.AUDIO) == null) {
                    missing += cue
                }
            }
        }
        if (updated.popups.isNotEmpty()) {
            val resolvedPopups = updated.popups.map { pop ->
                val imgName = pop.imageFilename?.trim().orEmpty()
                if (imgName.isNotEmpty()) {
                    val matchImg = MediaVaultRepository.findByFilename(vault, imgName, VaultMediaType.IMAGE)
                    if (matchImg != null) {
                        pop.copy(imageUri = matchImg.uri)
                    } else {
                        if (pop.imageUri.isNullOrBlank()) missing += imgName
                        pop
                    }
                } else pop
            }
            updated = updated.copy(popups = resolvedPopups)
        }
        val distinctMissing = missing.distinct()
        if (distinctMissing.isNotEmpty()) {
            ActionTraceLogger.log(
                TraceTag.VAULT_RESOLVE,
                "Missing ${distinctMissing.size} Vault ref(s): ${distinctMissing.joinToString(", ")}"
            )
        } else if (vault.isNotEmpty()) {
            ActionTraceLogger.log(
                TraceTag.VAULT_RESOLVE,
                "All Vault references resolved (${vault.size} indexed files)."
            )
        }
        return updated.copy(missingMediaWarnings = distinctMissing)
    }

    fun selectPage(index: Int) {
        _uiState.update { state ->
            val maxIdx = (state.project.pages.size - 1).coerceAtLeast(0)
            state.copy(
                activePageIndex = index.coerceIn(0, maxIdx),
                tapBarCursor = 0,
                tapSyllableLineCursor = 0,
                tapSyllableTagCursor = 0
            )
        }
    }

    fun selectRhymeGroup(groupIndex: Int) {
        _uiState.update { it.copy(selectedGroupIndex = groupIndex.coerceIn(1, 12)) }
    }

    fun setPlaybackSpeed(speed: Float) {
        _uiState.update { it.copy(playbackSpeed = speed.coerceIn(0.5f, 1.5f)) }
    }

    fun setTapSyncMode(mode: TapSyncMode) {
        _uiState.update { it.copy(tapSyncMode = mode) }
    }

    fun resetTapSyncCursors() {
        _uiState.update {
            it.copy(
                tapBarCursor = 0,
                tapSyllableLineCursor = 0,
                tapSyllableTagCursor = 0,
                snackbarMessage = "Tap-to-Sync cursor reset to start of page"
            )
        }
    }

    fun onTapStamp(relativeTimeMs: Long) {
        val state = _uiState.value
        val pageIdx = state.activePageIndex
        val page = state.project.pages.getOrNull(pageIdx) ?: return
        if (page.lines.isEmpty()) return
        val stampSec = (relativeTimeMs / 1000.0).coerceAtLeast(0.0)
        pushRhymeUndoSnapshot(state.project)

        if (state.tapSyncMode == TapSyncMode.BAR) {
            val barIdx = state.tapBarCursor.coerceIn(0, page.lines.lastIndex)
            val updatedLines = page.lines.mapIndexed { idx, line ->
                when (idx) {
                    barIdx - 1 -> {
                        val safeEnd = stampSec.coerceAtLeast(line.startSec + 0.2)
                        line.copy(
                            endSec = safeEnd,
                            tokens = RhymeTextParser.parseLine(line.rawText, line.startSec, safeEnd)
                        )
                    }
                    barIdx -> {
                        val safeEnd = maxOf(line.endSec, stampSec + 2.2)
                        line.copy(
                            startSec = stampSec,
                            endSec = safeEnd,
                            tokens = RhymeTextParser.parseLine(line.rawText, stampSec, safeEnd)
                        )
                    }
                    else -> line
                }
            }
            updateProject { proj ->
                val pages = proj.pages.mapIndexed { idx, p ->
                    if (idx == pageIdx) p.copy(lines = updatedLines) else p
                }
                proj.copy(pages = pages)
            }
            val nextCursor = if (barIdx < page.lines.lastIndex) barIdx + 1 else 0
            _uiState.update {
                it.copy(
                    tapBarCursor = nextCursor,
                    jsonEditorText = RhymeJsonParser.toPrettyJson(_uiState.value.project)
                )
            }
        } else {
            var lineIdx = state.tapSyllableLineCursor.coerceIn(0, page.lines.lastIndex)
            var tagIdx = state.tapSyllableTagCursor
            while (lineIdx <= page.lines.lastIndex) {
                val count = RhymeTextParser.countTaggedSyllables(page.lines[lineIdx].rawText)
                if (tagIdx < count) break
                lineIdx++
                tagIdx = 0
            }
            if (lineIdx > page.lines.lastIndex) {
                lineIdx = 0
                tagIdx = 0
            }
            val targetLine = page.lines[lineIdx]
            val tagCount = RhymeTextParser.countTaggedSyllables(targetLine.rawText)
            if (tagCount == 0) {
                _uiState.update { it.copy(snackbarMessage = "No [N]...[/N] tags on Bar #${lineIdx + 1}") }
                return
            }
            val stampedRaw = RhymeTextParser.stampTaggedSyllable(targetLine.rawText, tagIdx, stampSec)
            val newEnd = maxOf(targetLine.endSec, stampSec + 0.35)
            val updatedLine = targetLine.copy(
                rawText = stampedRaw,
                endSec = newEnd,
                tokens = RhymeTextParser.parseLine(stampedRaw, targetLine.startSec, newEnd)
            )
            updateProject { proj ->
                val pages = proj.pages.mapIndexed { pIdx, p ->
                    if (pIdx != pageIdx) p
                    else p.copy(lines = p.lines.mapIndexed { lIdx, l -> if (lIdx == lineIdx) updatedLine else l })
                }
                proj.copy(pages = pages)
            }

            var nextLine = lineIdx
            var nextTag = tagIdx + 1
            if (nextTag >= tagCount) {
                nextLine = lineIdx + 1
                nextTag = 0
                while (nextLine <= page.lines.lastIndex && RhymeTextParser.countTaggedSyllables(page.lines[nextLine].rawText) == 0) {
                    nextLine++
                }
                if (nextLine > page.lines.lastIndex) nextLine = 0
            }
            _uiState.update {
                it.copy(
                    tapSyllableLineCursor = nextLine,
                    tapSyllableTagCursor = nextTag,
                    jsonEditorText = RhymeJsonParser.toPrettyJson(_uiState.value.project)
                )
            }
        }
    }

    fun undoRhymeEdit() {
        val prev = rhymeUndoStack.removeLastOrNull() ?: return
        val current = _uiState.value.project
        if (rhymeRedoStack.size >= maxRhymeUndoSteps) {
            rhymeRedoStack.removeFirst()
        }
        rhymeRedoStack.addLast(current)
        _uiState.update { state ->
            state.copy(
                project = prev,
                jsonEditorText = RhymeJsonParser.toPrettyJson(prev),
                rhymePreflightWarnings = computeRhymePreflightWarnings(prev, state.rhymeHasAudioTailSpike),
                canUndoRhymeEdit = rhymeUndoStack.isNotEmpty(),
                canRedoRhymeEdit = rhymeRedoStack.isNotEmpty(),
                snackbarMessage = "Undid Rhyme Check edit"
            )
        }
        persistLastProject(prev)
        launchBeatSynthMaterialization(prev)
        launchRhymeAudioAnalysis(prev)
    }

    fun redoRhymeEdit() {
        val next = rhymeRedoStack.removeLastOrNull() ?: return
        val current = _uiState.value.project
        if (rhymeUndoStack.size >= maxRhymeUndoSteps) {
            rhymeUndoStack.removeFirst()
        }
        rhymeUndoStack.addLast(current)
        _uiState.update { state ->
            state.copy(
                project = next,
                jsonEditorText = RhymeJsonParser.toPrettyJson(next),
                rhymePreflightWarnings = computeRhymePreflightWarnings(next, state.rhymeHasAudioTailSpike),
                canUndoRhymeEdit = rhymeUndoStack.isNotEmpty(),
                canRedoRhymeEdit = rhymeRedoStack.isNotEmpty(),
                snackbarMessage = "Redid Rhyme Check edit"
            )
        }
        persistLastProject(next)
        launchBeatSynthMaterialization(next)
        launchRhymeAudioAnalysis(next)
    }

    fun snapRhymePillTimestamp(pageIndex: Int, lineIndex: Int, tagOrdinal: Int, targetSec: Double) {
        val state = _uiState.value
        val page = state.project.pages.getOrNull(pageIndex) ?: return
        val line = page.lines.getOrNull(lineIndex) ?: return
        val snappedRaw = RhymeTextParser.snapPillTimestampMonotonic(
            rawText = line.rawText,
            targetTagOrdinal = tagOrdinal,
            timestampSec = targetSec,
            lineStartSec = line.startSec,
            lineEndSec = line.endSec
        )
        if (snappedRaw == line.rawText) return
        pushRhymeUndoSnapshot(state.project)
        val updatedLine = line.copy(
            rawText = snappedRaw,
            tokens = RhymeTextParser.parseLine(snappedRaw, line.startSec, line.endSec)
        )
        updateProject { proj ->
            proj.copy(
                pages = proj.pages.mapIndexed { pIdx, p ->
                    if (pIdx != pageIndex) p
                    else p.copy(lines = p.lines.mapIndexed { lIdx, l -> if (lIdx == lineIndex) updatedLine else l })
                }
            )
        }
        _uiState.update {
            it.copy(
                jsonEditorText = RhymeJsonParser.toPrettyJson(it.project),
                snackbarMessage = "Snapped tag #${tagOrdinal + 1} @ ${String.format(java.util.Locale.US, "%.2fs", targetSec.coerceIn(line.startSec, line.endSec))}"
            )
        }
    }

    fun nudgeLineTimestamp(pageIndex: Int, lineId: String, deltaMs: Long) {
        pushRhymeUndoSnapshot()
        val deltaSec = deltaMs / 1000.0
        updateProject { proj ->
            val pages = proj.pages.mapIndexed { pIdx, page ->
                if (pIdx != pageIndex) page
                else page.copy(lines = page.lines.map { line ->
                    if (line.id == lineId) RhymeTextParser.shiftLineTimestamps(line, deltaSec) else line
                })
            }
            proj.copy(pages = pages)
        }
        _uiState.update { it.copy(jsonEditorText = RhymeJsonParser.toPrettyJson(it.project)) }
    }

    fun shiftPageTimestamps(pageIndex: Int, deltaMs: Long) {
        val currentPage = _uiState.value.project.pages.getOrNull(pageIndex) ?: return
        pushRhymeUndoSnapshot()
        val deltaSec = deltaMs / 1000.0
        val origStart = currentPage.startSec
        val origEnd = currentPage.endSec
        updateProject { proj ->
            val pages = proj.pages.mapIndexed { pIdx, page ->
                if (pIdx != pageIndex) page
                else {
                    val shiftedStart = (page.startSec + deltaSec).coerceAtLeast(0.0)
                    val shiftedEnd = maxOf(shiftedStart + 0.5, (page.endSec + deltaSec).coerceAtLeast(0.5))
                    page.copy(
                        startSec = shiftedStart,
                        endSec = shiftedEnd,
                        lines = page.lines.map { line -> RhymeTextParser.shiftLineTimestamps(line, deltaSec) }
                    )
                }
            }
            val shiftedPopups = proj.popups.map { pop ->
                if (pop.startSec >= origStart - 0.15 && pop.startSec <= origEnd + 0.15) {
                    val newS = (pop.startSec + deltaSec).coerceAtLeast(0.0)
                    val newE = maxOf(newS + 0.3, pop.endSec + deltaSec)
                    pop.copy(startSec = newS, endSec = newE)
                } else pop
            }
            proj.copy(pages = pages, popups = shiftedPopups)
        }
        val sign = if (deltaMs >= 0) "+" else ""
        _uiState.update {
            it.copy(
                jsonEditorText = RhymeJsonParser.toPrettyJson(it.project),
                snackbarMessage = "Page #${pageIndex + 1} shifted ${sign}${deltaMs}ms"
            )
        }
    }

    fun nudgeActivePageWithinBounds(pageIndex: Int, deltaMs: Long) {
        val currentProj = _uiState.value.project
        currentProj.pages.getOrNull(pageIndex) ?: return
        pushRhymeUndoSnapshot(currentProj)
        recordInitialPageSnapshots(currentProj)
        val deltaSec = deltaMs / 1000.0
        updateProject { proj ->
            val pages = proj.pages.mapIndexed { pIdx, page ->
                if (pIdx != pageIndex) page
                else RhymeTextParser.nudgePageWithinBounds(page, deltaSec)
            }
            proj.copy(pages = pages)
        }
        val sign = if (deltaMs >= 0) "+" else ""
        _uiState.update {
            it.copy(
                jsonEditorText = RhymeJsonParser.toPrettyJson(it.project),
                snackbarMessage = "Page #${pageIndex + 1} nudged ${sign}${String.format(java.util.Locale.US, "%.1fs", deltaSec)}"
            )
        }
    }

    fun resetActivePage(pageIndex: Int) {
        val currentProj = _uiState.value.project
        val currentPage = currentProj.pages.getOrNull(pageIndex) ?: return
        val snapshot = initialPageSnapshots["${currentProj.id}|${currentPage.id}"]
        if (snapshot == null) {
            _uiState.update { it.copy(snackbarMessage = "Page #${pageIndex + 1} is already at initial timing") }
            return
        }
        pushRhymeUndoSnapshot(currentProj)
        updateProject { proj ->
            val pages = proj.pages.mapIndexed { pIdx, page ->
                if (pIdx == pageIndex) snapshot else page
            }
            proj.copy(pages = pages)
        }
        _uiState.update {
            it.copy(
                jsonEditorText = RhymeJsonParser.toPrettyJson(it.project),
                snackbarMessage = "Reset Page #${pageIndex + 1} timing"
            )
        }
    }

    fun trimRhymeClipTail(deltaMs: Long) {
        pushRhymeUndoSnapshot()
        updateProject { proj ->
            RhymeTextParser.trimRhymeClipTail(proj, deltaMs)
        }
        val updated = _uiState.value.project
        _uiState.update {
            it.copy(
                jsonEditorText = RhymeJsonParser.toPrettyJson(updated),
                snackbarMessage = "clip_end: ${String.format(java.util.Locale.US, "%.2fs", updated.clipEndMs / 1000.0)}"
            )
        }
        launchRhymeAudioAnalysis(updated)
    }

    fun onVideoPicked(uri: Uri) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val info = VideoMetadataHelper.inspectMedia(ctx, uri)
            updateProject { proj ->
                val maxEnd = if (info.durationMs > 0L) info.durationMs else proj.clipEndMs
                val adjustedStart = proj.clipStartMs.coerceIn(0L, (maxEnd - 500L).coerceAtLeast(0L))
                val adjustedEnd = if (info.durationMs > 0L && proj.clipEndMs > info.durationMs) {
                    info.durationMs
                } else {
                    proj.clipEndMs.coerceAtLeast(adjustedStart + 500L)
                }
                proj.copy(
                    sourceVideoUri = uri.toString(),
                    sourceVideoLabel = info.displayName,
                    sourceVideoDurationMs = info.durationMs,
                    clipStartMs = adjustedStart,
                    clipEndMs = adjustedEnd,
                    sourceClipEndMs = if (info.durationMs > 0L && proj.sourceClipEndMs > info.durationMs) {
                        info.durationMs
                    } else proj.sourceClipEndMs
                )
            }
            _uiState.update {
                it.copy(
                    videoInfo = info,
                    snackbarMessage = "Loaded ${info.displayName} (${RhymeJsonParser.formatMsToTimestamp(info.durationMs)}, ${info.width}×${info.height})"
                )
            }
            launchRhymeAudioAnalysis(_uiState.value.project)
        }
    }

    fun onReactorVideoPicked(uri: Uri) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val info = VideoMetadataHelper.inspectMedia(ctx, uri)
            updateProject { proj ->
                proj.copy(
                    reactorVideoUri = uri.toString(),
                    reactorVideoLabel = info.displayName,
                    reactorVideoDurationMs = info.durationMs
                )
            }
            _uiState.update {
                it.copy(
                    reactorVideoInfo = info,
                    snackbarMessage = "Reactor video: ${info.displayName} (${RhymeJsonParser.formatMsToTimestamp(info.durationMs)})"
                )
            }
        }
    }

    fun onRankingItemVideoPicked(itemId: String, uri: Uri) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val info = VideoMetadataHelper.inspectMedia(ctx, uri)
            updateProject { proj ->
                proj.copy(
                    rankingItems = proj.rankingItems.map { item ->
                        if (item.id != itemId) item
                        else item.copy(
                            videoUri = uri.toString(),
                            videoLabel = info.displayName,
                            clipEndMs = if (info.durationMs > 0L && item.clipEndMs > info.durationMs) {
                                info.durationMs
                            } else item.clipEndMs
                        )
                    }
                )
            }
            _uiState.update { it.copy(snackbarMessage = "Rank clip source set: ${info.displayName}") }
        }
    }

    fun onJsonFilePicked(uri: Uri) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val text = try {
                ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            } catch (_: Exception) {
                null
            }
            if (text.isNullOrBlank()) {
                _uiState.update { it.copy(snackbarMessage = "Could not read JSON file.") }
            } else {
                _uiState.update { it.copy(jsonEditorText = text) }
                importJson(text, addMultipleToBatch = true)
            }
        }
    }

    fun onReplacementAudioPicked(uri: Uri) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val (name, _) = VideoMetadataHelper.inspectAudioDurationMs(ctx, uri)
            updateProject { proj ->
                if (proj.mode == ProjectMode.MOVIE_RECAP || proj.mode == ProjectMode.RANKING) {
                    proj.copy(
                        bgmUri = uri.toString(),
                        bgmLabel = name,
                        bgmFilename = name,
                        autoVaultBgm = false
                    )
                } else {
                    proj.copy(
                        replacementAudioUri = uri.toString(),
                        replacementAudioLabel = name,
                        useReplacementAudio = true
                    )
                }
            }
            _uiState.update { it.copy(snackbarMessage = "Audio track set: $name") }
            launchRhymeAudioAnalysis(_uiState.value.project)
        }
    }

    fun clearBgm() {
        updateProject {
            it.copy(
                bgmUri = null,
                bgmLabel = null,
                bgmFilename = if (it.bgmFilename.equals("AUTO_VAULT", ignoreCase = true)) null else it.bgmFilename,
                autoVaultBgm = false
            )
        }
    }

    fun onBeatPicked(uri: Uri) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val (name, durMs) = VideoMetadataHelper.inspectAudioDurationMs(ctx, uri)
            updateProject { proj ->
                proj.copy(
                    beatFilename = name,
                    beatUri = uri.toString(),
                    beatLabel = name,
                    beatDurationMs = durMs.coerceAtLeast(0L)
                )
            }
            _uiState.update {
                it.copy(
                    jsonEditorText = RhymeJsonParser.toPrettyJson(_uiState.value.project),
                    snackbarMessage = "Beat loaded: $name"
                )
            }
        }
    }

    fun clearBeat() {
        updateProject {
            it.copy(
                beatFilename = "",
                beatUri = null,
                beatLabel = null,
                beatDurationMs = 0L,
                beatSynth = null
            )
        }
        _uiState.update { it.copy(jsonEditorText = RhymeJsonParser.toPrettyJson(it.project)) }
    }

    fun selectBeatSynthPreset(preset: BeatSynthPreset?) {
        pushRhymeUndoSnapshot()
        if (preset == null) {
            updateProject { proj ->
                proj.copy(
                    beatFilename = "",
                    beatUri = null,
                    beatLabel = null,
                    beatDurationMs = 0L,
                    beatBpm = if (proj.beatSynth != null) 0f else proj.beatBpm,
                    beatSynth = null
                )
            }
            val updated = _uiState.value.project
            _uiState.update {
                it.copy(
                    jsonEditorText = RhymeJsonParser.toPrettyJson(updated),
                    snackbarMessage = "Synth beat turned off"
                )
            }
            persistLastProject(updated)
            return
        }
        val synthConfig = BeatSynthConfig.fromPreset(preset)
        updateProject { proj ->
            resolveVaultReferences(
                proj.copy(
                    beatFilename = "",
                    beatUri = null,
                    beatLabel = "Synth · ${preset.label}",
                    beatDurationMs = 0L,
                    beatBpm = preset.defaultBpm,
                    beatSynth = synthConfig
                ),
                _uiState.value.vaultItems
            )
        }
        val updated = _uiState.value.project
        _uiState.update {
            it.copy(
                jsonEditorText = RhymeJsonParser.toPrettyJson(updated),
                snackbarMessage = "Synth beat: ${preset.label}"
            )
        }
        persistLastProject(updated)
        launchBeatSynthMaterialization(updated)
    }

    private fun launchBeatSynthMaterialization(proj: RhymeProject) {
        if (proj.mode != ProjectMode.RHYME_CHECK || proj.beatFilename.isNotBlank() || proj.beatSynth == null) {
            return
        }
        val synthConfig = proj.beatSynth
        val targetProjId = proj.id
        val vault = _uiState.value.vaultItems
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                ProceduralBeatSynthesizer.synthesizeOrGetCached(ctx, synthConfig, vault)
            }
            val uriStr = Uri.fromFile(result.file).toString()
            val presetLabel = synthConfig.presetEnum?.label ?: "Custom ${result.bpm.roundToInt()}"
            _uiState.update { state ->
                val cur = state.project
                if (cur.id != targetProjId || cur.beatFilename.isNotBlank() || cur.beatSynth != synthConfig) {
                    state
                } else {
                    state.copy(
                        project = cur.copy(
                            beatUri = uriStr,
                            beatLabel = "Synth · $presetLabel",
                            beatDurationMs = result.durationMs
                        )
                    )
                }
            }
        }
    }

    fun updateBeatConfig(
        beatBpm: Float = _uiState.value.project.beatBpm,
        beatSpeed: Float = _uiState.value.project.beatSpeed,
        beatOffsetMs: Long = _uiState.value.project.beatOffsetMs,
        beatVolume: Float = _uiState.value.project.beatVolume,
        beatDucking: Boolean = _uiState.value.project.beatDucking
    ) {
        updateProject { proj ->
            proj.copy(
                beatBpm = beatBpm.coerceIn(0f, 300f),
                beatSpeed = beatSpeed.coerceIn(0.85f, 1.15f),
                beatOffsetMs = beatOffsetMs.coerceIn(-2000L, 2000L),
                beatVolume = beatVolume.coerceIn(0f, 1.0f),
                beatDucking = beatDucking
            )
        }
        _uiState.update { it.copy(jsonEditorText = RhymeJsonParser.toPrettyJson(it.project)) }
    }

    fun updateRhymeAudioMix(
        voiceGainDb: Float? = null,
        beatVolume: Float? = null,
        beatBoostDb: Float? = null,
        sfxLevel: Float? = null,
        voiceRescue: Boolean? = null,
        loopTailFade: Boolean? = null,
        beatPunch: BeatPunch? = null,
        instrumentVoice: InstrumentVoice? = null,
        reentryFx: Boolean? = null
    ) {
        val current = _uiState.value.project
        val needsSynthUpdate = beatPunch != null || instrumentVoice != null || reentryFx != null
        updateProject { proj ->
            val nextSynth = if (needsSynthUpdate) {
                val base = proj.beatSynth ?: BeatSynthConfig.fromPreset(BeatSynthPreset.MANILA_UNDERGROUND_92)
                base.copy(
                    beatPunch = beatPunch ?: base.beatPunch,
                    instrumentVoice = instrumentVoice ?: base.instrumentVoice,
                    reentryFx = reentryFx ?: base.reentryFx
                )
            } else proj.beatSynth
            proj.copy(
                voiceGainDb = (voiceGainDb ?: proj.voiceGainDb).coerceIn(-6f, 6f),
                beatVolume = (beatVolume ?: proj.beatVolume).coerceIn(0f, 1f),
                beatBoostDb = (beatBoostDb ?: proj.beatBoostDb).coerceIn(-6f, 9f),
                sfxLevel = (sfxLevel ?: proj.sfxLevel).coerceIn(0f, 1f),
                voiceRescue = voiceRescue ?: proj.voiceRescue,
                loopTailFade = loopTailFade ?: proj.loopTailFade,
                beatSynth = nextSynth
            )
        }
        val updated = _uiState.value.project
        _uiState.update { it.copy(jsonEditorText = RhymeJsonParser.toPrettyJson(updated)) }
        if (needsSynthUpdate && updated.beatSynth != current.beatSynth) {
            launchBeatSynthMaterialization(updated)
        }
    }

    fun updateRhymeVisualSettings(
        countLabel: String? = null,
        rhymeMode: RhymeMode? = null,
        clearRhymeModeToAuto: Boolean = false,
        showLegend: Boolean? = null,
        visualPrerollMs: Int? = null,
        showSchemeRail: Boolean? = null,
        showRhymeArcs: Boolean? = null
    ) {
        updateProject { proj ->
            proj.copy(
                countLabel = countLabel ?: proj.countLabel,
                rhymeMode = if (clearRhymeModeToAuto) null else (rhymeMode ?: proj.rhymeMode),
                showLegend = showLegend ?: proj.showLegend,
                visualPrerollMs = (visualPrerollMs ?: proj.visualPrerollMs).coerceIn(-120, 0),
                showSchemeRail = showSchemeRail ?: proj.showSchemeRail,
                showRhymeArcs = showRhymeArcs ?: proj.showRhymeArcs
            )
        }
        _uiState.update { it.copy(jsonEditorText = RhymeJsonParser.toPrettyJson(it.project)) }
    }

    fun selectBeatDrumSample(slot: String, filename: String) {
        pushRhymeUndoSnapshot()
        val clean = filename.trim()
        updateProject { proj ->
            val base = proj.beatSynth ?: BeatSynthConfig.fromPreset(BeatSynthPreset.MANILA_UNDERGROUND_92)
            val updatedSynth = when (slot.lowercase()) {
                "kick" -> base.copy(kickSample = clean)
                "snare" -> base.copy(snareSample = clean)
                "hat" -> base.copy(hatSample = clean)
                "open_hat" -> base.copy(openHatSample = clean)
                else -> base
            }
            resolveVaultReferences(
                proj.copy(
                    beatFilename = "",
                    beatUri = null,
                    beatSynth = updatedSynth
                ),
                _uiState.value.vaultItems
            )
        }
        val updated = _uiState.value.project
        _uiState.update {
            it.copy(
                jsonEditorText = RhymeJsonParser.toPrettyJson(updated),
                snackbarMessage = if (clean.isEmpty()) "Reset $slot sample to DSP" else "Set $slot sample: $clean"
            )
        }
        launchBeatSynthMaterialization(updated)
    }

    fun auditionBeatSolo() {
        val state = _uiState.value
        if (state.isAuditioningBeat) {
            stopTtsPreview()
            return
        }
        val proj = state.project
        val synthCfg = proj.beatSynth ?: BeatSynthConfig.fromPreset(BeatSynthPreset.MANILA_UNDERGROUND_92)
        val ctx = getApplication<Application>()
        val vault = state.vaultItems
        _uiState.update { it.copy(isAuditioningBeat = true, snackbarMessage = "Auditioning 4s solo beat…") }
        viewModelScope.launch {
            try {
                val wavFile = withContext(Dispatchers.IO) {
                    ProceduralBeatSynthesizer.synthesizeAuditionClip(
                        context = ctx,
                        config = synthCfg,
                        vaultItems = vault,
                        durationSec = 4.0f
                    )
                }
                stopTtsPreview()
                previewAudioPlayer = MediaPlayer().apply {
                    setDataSource(wavFile.absolutePath)
                    prepare()
                    setOnCompletionListener {
                        stopTtsPreview()
                    }
                    start()
                }
                _uiState.update { it.copy(isAuditioningBeat = true) }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isAuditioningBeat = false,
                        snackbarMessage = "Beat audition failed: ${e.message ?: "error"}"
                    )
                }
            }
        }
    }

    fun applyFramingPreset(presetId: String) {
        pushRhymeUndoSnapshot()
        when (presetId) {
            "fliptop_clean" -> {
                updateProject {
                    it.copy(videoZoom = 1.05f, videoOffsetX = 0f, videoOffsetY = -0.06f)
                }
                _uiState.update { it.copy(snackbarMessage = "Framing: FlipTop Clean Crop") }
            }
            "center_left" -> {
                updateProject {
                    it.copy(videoZoom = 1.12f, videoOffsetX = -0.10f, videoOffsetY = -0.04f)
                }
                _uiState.update { it.copy(snackbarMessage = "Framing: Center Left-Shift") }
            }
            else -> {
                updateProject {
                    it.copy(videoZoom = 1.05f, videoOffsetX = 0f, videoOffsetY = 0f)
                }
                _uiState.update { it.copy(snackbarMessage = "Framing: Reset 1.05×") }
            }
        }
    }

    fun applyRhymeChannelPreset() {
        val preset = _uiState.value.settings.brandPresets.firstOrNull {
            it.id == "preset_rhymecheck_ph" || it.brandHandle.equals(RhymeProject.DEFAULT_RHYME_BRAND_HANDLE, ignoreCase = true)
        } ?: StudioSettings.defaultBrandPresets().first()
        applyBrandPreset(preset)
    }

    fun nudgeBeatOffsetMs(deltaMs: Long) {
        val current = _uiState.value.project.beatOffsetMs
        updateBeatConfig(beatOffsetMs = (current + deltaMs).coerceIn(-2000L, 2000L))
    }

    fun addBeatBreakAt(
        clipTimeSec: Double,
        durationSec: Double = 1.5,
        resumeAtSec: Double = 0.0,
        sfx: String = "",
        fx: String = "fade"
    ) {
        pushRhymeUndoSnapshot()
        val start = clipTimeSec.coerceAtLeast(0.0)
        val end = (start + durationSec.coerceAtLeast(0.25))
        val safeFx = if (fx.trim().equals("tape_stop", ignoreCase = true)) "tape_stop" else "fade"
        val newBreak = BeatBreak(
            startSec = start,
            endSec = end,
            resumeAtSec = resumeAtSec.coerceAtLeast(0.0),
            sfx = sfx.trim(),
            fx = safeFx
        )
        updateProject { proj ->
            val updated = (proj.beatBreaks + newBreak).sortedBy { it.startSec }
            proj.copy(beatBreaks = updated)
        }
        _uiState.update {
            it.copy(
                jsonEditorText = RhymeJsonParser.toPrettyJson(it.project),
                snackbarMessage = "Added Beat Drop @ ${String.format(java.util.Locale.US, "%.2fs", start)}"
            )
        }
    }

    fun updateBeatBreak(
        breakId: String,
        startSec: Double,
        endSec: Double,
        resumeAtSec: Double,
        sfx: String,
        fx: String = "fade"
    ) {
        val safeStart = startSec.coerceAtLeast(0.0)
        val safeEnd = endSec.coerceAtLeast(safeStart + 0.2)
        val safeFx = if (fx.trim().equals("tape_stop", ignoreCase = true)) "tape_stop" else "fade"
        updateProject { proj ->
            val updated = proj.beatBreaks.map { brk ->
                if (brk.id == breakId) {
                    brk.copy(
                        startSec = safeStart,
                        endSec = safeEnd,
                        resumeAtSec = resumeAtSec.coerceAtLeast(0.0),
                        sfx = sfx.trim(),
                        fx = safeFx
                    )
                } else brk
            }.sortedBy { it.startSec }
            proj.copy(beatBreaks = updated)
        }
        _uiState.update { it.copy(jsonEditorText = RhymeJsonParser.toPrettyJson(it.project)) }
    }

    fun removeBeatBreak(breakId: String) {
        pushRhymeUndoSnapshot()
        updateProject { proj ->
            proj.copy(beatBreaks = proj.beatBreaks.filterNot { it.id == breakId })
        }
        _uiState.update { it.copy(jsonEditorText = RhymeJsonParser.toPrettyJson(it.project)) }
    }

    fun updateRhymeVisualFx(
        videoFilter: RhymeVideoFilter = _uiState.value.project.videoFilter,
        haymakerShake: Boolean = _uiState.value.project.haymakerShake,
        haymakerSfx: String = _uiState.value.project.haymakerSfx
    ) {
        val trimmedSfx = haymakerSfx.trim()
        updateProject { proj ->
            val updated = proj.copy(
                videoFilter = videoFilter,
                haymakerShake = haymakerShake,
                haymakerSfx = trimmedSfx
            )
            resolveVaultReferences(updated, _uiState.value.vaultItems)
        }
        _uiState.update { it.copy(jsonEditorText = RhymeJsonParser.toPrettyJson(it.project)) }
    }

    fun toggleReplacementAudio(enabled: Boolean) {
        updateProject { it.copy(useReplacementAudio = enabled) }
        launchRhymeAudioAnalysis(_uiState.value.project)
    }

    fun updateAudioStartMs(startMs: Long) {
        updateProject { it.copy(audioStartMs = startMs.coerceAtLeast(0L)) }
        launchRhymeAudioAnalysis(_uiState.value.project)
    }

    fun updateOptionalIntroNarration(text: String) {
        updateProject {
            it.copy(
                optionalIntroNarration = text,
                optionalIntroTtsPath = if (text != it.optionalIntroNarration) null else it.optionalIntroTtsPath,
                optionalIntroDurationMs = if (text != it.optionalIntroNarration) 0L else it.optionalIntroDurationMs
            )
        }
    }

    fun synthesizeRhymeIntroTts() {
        val text = _uiState.value.project.optionalIntroNarration.trim()
        if (text.isEmpty()) {
            _uiState.update { it.copy(snackbarMessage = "Enter optional intro hook text first.") }
            return
        }
        val ctx = getApplication<Application>()
        val cfg = _uiState.value.settings.toElevenLabsConfig()
        viewModelScope.launch {
            _uiState.update { it.copy(isSynthesizingTts = true, ttsStatusMessage = "Generating intro voice…") }
            val res = ElevenLabsClient.synthesizeOrGetCached(ctx, text, cfg)
            res.fold(
                onSuccess = { tts ->
                    updateProject {
                        it.copy(
                            optionalIntroTtsPath = tts.file.absolutePath,
                            optionalIntroDurationMs = tts.durationMs
                        )
                    }
                    refreshTtsCacheStats()
                    _uiState.update {
                        it.copy(
                            isSynthesizingTts = false,
                            ttsStatusMessage = null,
                            snackbarMessage = "Intro TTS ready (${String.format("%.1fs", tts.durationMs / 1000.0)})"
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isSynthesizingTts = false,
                            ttsStatusMessage = null,
                            snackbarMessage = err.message ?: "TTS error"
                        )
                    }
                }
            )
        }
    }

    fun updateHeader(emcee: String, title: String, badge: String, watermark: String) {
        updateProject {
            it.copy(emcee = emcee, title = title, badge = badge, watermark = watermark)
        }
        viewModelScope.launch { prefsRepo.saveDefaultWatermark(watermark) }
    }

    fun saveBrandHandleSettings(brandHandle: String, lockBrandHandle: Boolean) {
        val trimmed = brandHandle.trim()
        updateProject {
            it.copy(
                persistentBrandHandle = trimmed,
                lockBrandHandle = lockBrandHandle
            )
        }
        viewModelScope.launch {
            prefsRepo.saveBrandHandleSettings(trimmed, lockBrandHandle)
            val updated = prefsRepo.settingsFlow.first()
            _uiState.update {
                it.copy(
                    settings = updated,
                    snackbarMessage = when {
                        trimmed.isBlank() && lockBrandHandle -> "Brand handle cleared — falling back to @emcee"
                        lockBrandHandle -> "Locked Rhyme Check handle: $trimmed"
                        else -> "Brand handle lock off (saved: ${trimmed.ifBlank { "none" }})"
                    }
                )
            }
        }
    }

    fun updateCardTheme(theme: CardTheme) {
        updateProject { it.copy(cardTheme = theme) }
    }

    fun updateShowActiveUnderline(show: Boolean) {
        updateProject { it.copy(showActiveUnderline = show) }
    }

    fun updateSplitRatio(ratio: Float) {
        updateProject {
            it.copy(
                splitRatio = ratio.coerceIn(
                    RhymeCheckLayoutHelper.MIN_SPLIT_RATIO,
                    RhymeCheckLayoutHelper.MAX_SPLIT_RATIO
                )
            )
        }
    }

    fun updateFontScale(fontScale: Float) {
        updateProject { it.copy(fontScale = fontScale.coerceIn(0.8f, 1.3f)) }
    }

    fun updateFraming(zoom: Float, offsetX: Float, offsetY: Float) {
        updateProject {
            it.copy(
                videoZoom = zoom.coerceIn(1.0f, 2.2f),
                videoOffsetX = offsetX.coerceIn(-0.5f, 0.5f),
                videoOffsetY = offsetY.coerceIn(-0.5f, 0.5f)
            )
        }
    }

    fun resetFraming() {
        pushRhymeUndoSnapshot()
        updateProject { it.copy(videoZoom = 1.0f, videoOffsetX = 0f, videoOffsetY = 0f, fontScale = 1.0f) }
    }

    fun updateClipRange(startMs: Long, endMs: Long) {
        updateProject { proj ->
            val maxDur = proj.sourceVideoDurationMs.takeIf { it > 0L } ?: Long.MAX_VALUE
            val s = startMs.coerceIn(0L, (maxDur - 500L).coerceAtLeast(0L))
            val e = endMs.coerceIn(s + 500L, maxDur)
            proj.copy(clipStartMs = s, clipEndMs = e)
        }
        launchRhymeAudioAnalysis(_uiState.value.project)
    }

    fun updateLine(pageIndex: Int, lineId: String, newText: String, startSec: Double, endSec: Double) {
        updateProject { proj ->
            val pages = proj.pages.mapIndexed { pIdx, page ->
                if (pIdx != pageIndex) page
                else {
                    val safeStart = startSec.coerceAtLeast(0.0)
                    val safeEnd = endSec.coerceAtLeast(safeStart + 0.1)
                    val updatedLines = page.lines.map { line ->
                        if (line.id != lineId) line
                        else line.copy(
                            startSec = safeStart,
                            endSec = safeEnd,
                            rawText = newText,
                            tokens = RhymeTextParser.parseLine(newText, safeStart, safeEnd)
                        )
                    }
                    page.copy(lines = updatedLines)
                }
            }
            proj.copy(pages = pages)
        }
    }

    fun addLine(pageIndex: Int) {
        pushRhymeUndoSnapshot()
        updateProject { proj ->
            val pages = proj.pages.toMutableList()
            if (pages.isEmpty()) {
                pages += RhymePage(
                    startSec = 0.0,
                    endSec = (proj.clipDurationMs / 1000.0).coerceAtLeast(10.0),
                    lines = emptyList()
                )
            }
            val idx = pageIndex.coerceIn(0, pages.lastIndex)
            val targetPage = pages[idx]
            val lastEnd = targetPage.lines.lastOrNull()?.endSec ?: targetPage.startSec
            val newStart = lastEnd
            val newEnd = newStart + 2.6
            val defaultText = "Bagong [1]lin[/1][2]ya[/2] dito"
            val newLine = RhymeLine(
                startSec = newStart,
                endSec = newEnd,
                rawText = defaultText,
                tokens = RhymeTextParser.parseLine(defaultText, newStart, newEnd)
            )
            pages[idx] = targetPage.copy(
                endSec = maxOf(targetPage.endSec, newEnd + 0.5),
                lines = targetPage.lines + newLine
            )
            proj.copy(pages = pages)
        }
    }

    fun removeLine(pageIndex: Int, lineId: String) {
        pushRhymeUndoSnapshot()
        updateProject { proj ->
            val pages = proj.pages.mapIndexed { idx, page ->
                if (idx != pageIndex) page
                else page.copy(lines = page.lines.filterNot { it.id == lineId })
            }
            proj.copy(pages = pages)
        }
    }

    fun addPage() {
        pushRhymeUndoSnapshot()
        updateProject { proj ->
            val prevEnd = proj.pages.lastOrNull()?.endSec ?: 0.0
            val newPageStart = prevEnd
            val newPageEnd = prevEnd + 12.0
            val sampleText = "Bagong [1]pa[/1][2]hi[/2][3]na[/3] sa berso"
            val firstLine = RhymeLine(
                startSec = newPageStart + 0.2,
                endSec = newPageStart + 3.0,
                rawText = sampleText,
                tokens = RhymeTextParser.parseLine(sampleText, newPageStart + 0.2, newPageStart + 3.0)
            )
            val addedPage = RhymePage(
                startSec = newPageStart,
                endSec = newPageEnd,
                lines = listOf(firstLine)
            )
            val newPages = proj.pages + addedPage
            initialPageSnapshots["${proj.id}|${addedPage.id}"] = addedPage
            proj.copy(
                pages = newPages,
                clipEndMs = maxOf(proj.clipEndMs, proj.clipStartMs + (newPageEnd * 1000.0).toLong())
            )
        }
        _uiState.update { it.copy(activePageIndex = (_uiState.value.project.pages.size - 1).coerceAtLeast(0)) }
    }

    // ---- MODE 2: MOVIE RECAP ----
    fun updateRecapConfig(
        title: String = _uiState.value.project.title,
        watermark: String = _uiState.value.project.watermark,
        aspectRatio: AspectRatioMode = _uiState.value.project.recapAspectRatio,
        framing: RecapFraming = _uiState.value.project.recapFraming,
        captionsEnabled: Boolean = _uiState.value.project.recapCaptionsEnabled,
        fitMode: RecapFitMode = _uiState.value.project.recapFitMode,
        bgmVolume: Float = _uiState.value.project.bgmVolume,
        colorPreset: RecapColorPreset = _uiState.value.project.recapColorPreset,
        sfxVolume: Float = _uiState.value.project.sfxVolume
    ) {
        updateProject { proj ->
            val refittedScenes = if (fitMode != proj.recapFitMode) {
                proj.scenes.map { sc ->
                    if (sc.ttsDurationMs > 0L) {
                        MovieRecapDurationFitter.fitSceneToTts(sc, sc.ttsDurationMs, fitMode, proj.sourceVideoDurationMs)
                    } else sc
                }
            } else proj.scenes
            proj.copy(
                title = title,
                watermark = watermark,
                recapAspectRatio = aspectRatio,
                recapFraming = framing,
                recapColorPreset = colorPreset,
                recapCaptionsEnabled = captionsEnabled,
                recapFitMode = fitMode,
                bgmVolume = bgmVolume.coerceIn(0f, 0.40f),
                sfxVolume = sfxVolume.coerceIn(0f, 1f),
                scenes = refittedScenes
            )
        }
    }

    fun updateRecapScene(
        sceneId: String,
        clipStartMs: Long,
        clipEndMs: Long,
        zoom: Float,
        mirror: Boolean,
        narration: String,
        sfxCue: String? = null,
        sfxOffsetSec: Float = Float.NaN
    ) {
        updateProject { proj ->
            val scenes = proj.scenes.map { sc ->
                if (sc.id != sceneId) sc
                else {
                    val safeEnd = clipEndMs.coerceAtLeast(clipStartMs + 500L)
                    val narrationChanged = narration != sc.narration
                    val resolvedSfx = if (sfxCue != null) sfxCue.trim().ifBlank { null } else sc.sfxCue
                    val resolvedOffset = if (!sfxOffsetSec.isNaN()) sfxOffsetSec.coerceIn(0f, 5f) else sc.sfxOffsetSec
                    val base = sc.copy(
                        clipStartMs = clipStartMs.coerceAtLeast(0L),
                        clipEndMs = safeEnd,
                        zoom = zoom.coerceIn(1.0f, 2.2f),
                        mirror = mirror,
                        narration = narration,
                        sfxCue = resolvedSfx,
                        sfxOffsetSec = resolvedOffset,
                        ttsAudioPath = if (narrationChanged) null else sc.ttsAudioPath,
                        ttsDurationMs = if (narrationChanged) 0L else sc.ttsDurationMs
                    )
                    if (base.ttsDurationMs > 0L) {
                        MovieRecapDurationFitter.fitSceneToTts(
                            base,
                            base.ttsDurationMs,
                            proj.recapFitMode,
                            proj.sourceVideoDurationMs
                        )
                    } else {
                        base.copy(fittedClipEndMs = safeEnd, playbackSpeed = 1.0f)
                    }
                }
            }
            proj.copy(scenes = scenes)
        }
    }

    fun updateRecapSceneSfx(sceneId: String, sfxCue: String?, sfxOffsetSec: Float) {
        updateProject { proj ->
            proj.copy(
                scenes = proj.scenes.map { sc ->
                    if (sc.id != sceneId) sc
                    else sc.copy(
                        sfxCue = sfxCue?.trim()?.ifBlank { null },
                        sfxOffsetSec = sfxOffsetSec.coerceIn(0f, 5f)
                    )
                }
            )
        }
    }

    fun addRecapScene() {
        updateProject { proj ->
            val lastEnd = proj.scenes.lastOrNull()?.clipEndMs ?: 0L
            val nextId = (proj.scenes.maxOfOrNull { it.sceneId } ?: 0) + 1
            val newScene = RecapScene(
                sceneId = nextId,
                clipStartMs = lastEnd + 2000L,
                clipEndMs = lastEnd + 6500L,
                fittedClipEndMs = lastEnd + 6500L,
                narration = "Bagong eksena sa recap dito."
            )
            proj.copy(scenes = proj.scenes + newScene)
        }
    }

    fun removeRecapScene(sceneId: String) {
        updateProject { proj ->
            proj.copy(scenes = proj.scenes.filterNot { it.id == sceneId })
        }
    }

    fun generateRecapVoices(onlySceneId: String? = null) {
        val proj = _uiState.value.project
        val targets = if (onlySceneId != null) {
            proj.scenes.filter { it.id == onlySceneId && it.narration.isNotBlank() }
        } else {
            proj.scenes.filter { it.narration.isNotBlank() }
        }
        if (targets.isEmpty()) {
            _uiState.update { it.copy(snackbarMessage = "No scenes with narration text.") }
            return
        }
        val ctx = getApplication<Application>()
        val cfg = _uiState.value.settings.toElevenLabsConfig()
        viewModelScope.launch {
            _uiState.update { it.copy(isSynthesizingTts = true, ttsStatusMessage = "Starting ElevenLabs TTS…") }
            var successCount = 0
            var cacheHits = 0
            var lastErr: String? = null

            for ((idx, scene) in targets.withIndex()) {
                _uiState.update {
                    it.copy(ttsStatusMessage = "Synthesizing scene ${idx + 1}/${targets.size}…")
                }
                val result = ElevenLabsClient.synthesizeOrGetCached(ctx, scene.narration, cfg)
                result.fold(
                    onSuccess = { tts ->
                        successCount++
                        if (tts.fromCache) cacheHits++
                        updateProject { currentProj ->
                            val updatedScenes = currentProj.scenes.map { sc ->
                                if (sc.id != scene.id) sc
                                else {
                                    val withPath = sc.copy(ttsAudioPath = tts.file.absolutePath)
                                    MovieRecapDurationFitter.fitSceneToTts(
                                        scene = withPath,
                                        ttsDurationMs = tts.durationMs,
                                        fitMode = currentProj.recapFitMode,
                                        sourceVideoDurationMs = currentProj.sourceVideoDurationMs
                                    )
                                }
                            }
                            currentProj.copy(scenes = updatedScenes)
                        }
                    },
                    onFailure = { err ->
                        lastErr = err.message ?: "TTS request failed"
                    }
                )
            }
            refreshTtsCacheStats()
            _uiState.update {
                it.copy(
                    isSynthesizingTts = false,
                    ttsStatusMessage = null,
                    snackbarMessage = lastErr ?: "Generated $successCount/${targets.size} voice(s) ($cacheHits cached)"
                )
            }
        }
    }

    // ---- MODE 3: RANKING ----
    fun updateRankingConfig(
        title: String = _uiState.value.project.title,
        watermark: String = _uiState.value.project.watermark,
        order: RankingOrder = _uiState.value.project.rankingOrder,
        commentaryStyle: CommentaryStyle = _uiState.value.project.rankingCommentaryStyle,
        style: RankingStyle = _uiState.value.project.rankingStyle,
        totalSlots: Int = _uiState.value.project.rankingTotalSlots,
        titleLine1: String = _uiState.value.project.rankingTitleLine1,
        titleLine2: String = _uiState.value.project.rankingTitleLine2,
        flashMs: Int = _uiState.value.project.rankingFlashMs,
        centerPopIntro: Boolean = _uiState.value.project.rankingCenterPopIntro,
        bgmVolume: Float = _uiState.value.project.bgmVolume,
        sfxVolume: Float = _uiState.value.project.sfxVolume,
        flashSfx: String = _uiState.value.project.rankingFlashSfx,
        flashSfxVolume: Float = _uiState.value.project.rankingFlashSfxVolume
    ) {
        val vault = _uiState.value.vaultItems
        updateProject {
            resolveVaultReferences(
                it.copy(
                    title = title,
                    watermark = watermark,
                    rankingOrder = order,
                    rankingCommentaryStyle = commentaryStyle,
                    rankingStyle = style,
                    rankingTotalSlots = totalSlots.coerceIn(1, 10),
                    rankingTitleLine1 = titleLine1,
                    rankingTitleLine2 = titleLine2,
                    rankingFlashMs = flashMs.coerceIn(0, 350),
                    rankingCenterPopIntro = centerPopIntro,
                    bgmVolume = bgmVolume.coerceIn(0f, 0.40f),
                    sfxVolume = sfxVolume.coerceIn(0f, 1f),
                    rankingFlashSfx = flashSfx.trim(),
                    rankingFlashSfxVolume = flashSfxVolume.coerceIn(0f, 1f)
                ),
                vault
            )
        }
    }

    fun updateRankingItem(
        itemId: String,
        rank: Int,
        label: String,
        clipStartMs: Long,
        clipEndMs: Long,
        clipVolume: Float,
        zoom: Float,
        offsetY: Float,
        commentary: String,
        colorHex: String? = null,
        sfxCue: String? = null,
        sfxOffsetSec: Float = Float.NaN
    ) {
        val vault = _uiState.value.vaultItems
        updateProject { proj ->
            val items = proj.rankingItems.map { item ->
                if (item.id != itemId) item
                else {
                    val safeStart = clipStartMs.coerceAtLeast(0L)
                    val safeEnd = clipEndMs.coerceAtLeast(safeStart + 500L)
                    val maxOffsetSec = ((safeEnd - safeStart) / 1000f).coerceAtLeast(0.5f)
                    val commentaryChanged = commentary != item.commentary
                    item.copy(
                        rank = rank.coerceIn(1, 10),
                        label = label,
                        colorHex = colorHex ?: item.colorHex,
                        clipStartMs = safeStart,
                        clipEndMs = safeEnd,
                        clipVolume = clipVolume.coerceIn(0f, 1f),
                        zoom = zoom.coerceIn(1.0f, 2.2f),
                        offsetY = offsetY.coerceIn(-0.5f, 0.5f),
                        sfxCue = if (sfxCue != null) sfxCue.trim().ifBlank { null } else item.sfxCue,
                        sfxOffsetSec = if (!sfxOffsetSec.isNaN()) sfxOffsetSec.coerceIn(0f, maxOffsetSec) else item.sfxOffsetSec.coerceIn(0f, maxOffsetSec),
                        sfxEvents = item.sfxEvents.map { ev -> ev.copy(offsetSec = ev.offsetSec.coerceIn(0f, maxOffsetSec)) },
                        commentary = commentary,
                        commentaryTtsPath = if (commentaryChanged) null else item.commentaryTtsPath,
                        commentaryDurationMs = if (commentaryChanged) 0L else item.commentaryDurationMs
                    )
                }
            }
            resolveVaultReferences(proj.copy(rankingItems = items), vault)
        }
    }

    fun updateRankingItemExtras(
        itemId: String,
        rank: Int,
        colorHex: String,
        sfxCue: String?,
        sfxOffsetSec: Float
    ) {
        val vault = _uiState.value.vaultItems
        updateProject { proj ->
            val updated = proj.copy(
                rankingItems = proj.rankingItems.map { item ->
                    if (item.id != itemId) item
                    else {
                        val maxOffsetSec = (item.clipDurationMs / 1000f).coerceAtLeast(0.5f)
                        item.copy(
                            rank = rank.coerceIn(1, 10),
                            colorHex = colorHex,
                            sfxCue = sfxCue?.trim()?.ifBlank { null },
                            sfxOffsetSec = sfxOffsetSec.coerceIn(0f, maxOffsetSec)
                        )
                    }
                }
            )
            resolveVaultReferences(updated, vault)
        }
    }

    fun updateRankingItemSfxEvents(
        itemId: String,
        sfxEvents: List<RankingSfxEvent>
    ) {
        val vault = _uiState.value.vaultItems
        updateProject { proj ->
            val updated = proj.copy(
                rankingItems = proj.rankingItems.map { item ->
                    if (item.id != itemId) item
                    else {
                        val maxOffsetSec = (item.clipDurationMs / 1000f).coerceAtLeast(0.5f)
                        val sanitized = sfxEvents.map { ev ->
                            ev.copy(
                                sfxCue = ev.sfxCue.trim(),
                                offsetSec = ev.offsetSec.coerceIn(0f, maxOffsetSec),
                                volume = ev.volume?.coerceIn(0f, 1f)
                            )
                        }
                        val firstValid = sanitized.firstOrNull { it.sfxCue.isNotBlank() }
                        item.copy(
                            sfxEvents = sanitized,
                            sfxCue = firstValid?.sfxCue,
                            sfxOffsetSec = firstValid?.offsetSec ?: 0.0f
                        )
                    }
                }
            )
            resolveVaultReferences(updated, vault)
        }
    }

    fun toggleRankingSfxCutOnTransition(enabled: Boolean) {
        updateProject { it.copy(rankingSfxCutOnTransition = enabled) }
    }

    fun toggleRankingCommentaryCaptions(enabled: Boolean) {
        updateProject { it.copy(showCommentaryCaptions = enabled) }
    }

    fun updateRankingHostConfig(
        hostMascotEnabled: Boolean? = null,
        hostArchetype: HostArchetype? = null,
        hostTheme: HostTheme? = null,
        clearHostThemeToAuto: Boolean = false,
        hostStage: HostStage? = null,
        clearHostStageToAuto: Boolean = false,
        heavyEditPolish: Boolean? = null
    ) {
        updateProject { proj ->
            proj.copy(
                hostMascotEnabled = hostMascotEnabled ?: proj.hostMascotEnabled,
                hostArchetype = hostArchetype ?: proj.hostArchetype,
                hostTheme = if (clearHostThemeToAuto) null else (hostTheme ?: proj.hostTheme),
                hostStage = if (clearHostStageToAuto) null else (hostStage ?: proj.hostStage),
                heavyEditPolish = heavyEditPolish ?: proj.heavyEditPolish
            )
        }
    }

    fun updateRankingOverdriveConfig(
        hostRoamingEnabled: Boolean? = null,
        autoTeaserEnabled: Boolean? = null,
        freezeSpotlightEnabled: Boolean? = null,
        cardTakeoverEnabled: Boolean? = null,
        viewportTexture: ViewportTexture? = null,
        autoProceduralBgm: Boolean? = null
    ) {
        updateProject { proj ->
            proj.copy(
                hostRoamingEnabled = hostRoamingEnabled ?: proj.hostRoamingEnabled,
                autoTeaserEnabled = autoTeaserEnabled ?: proj.autoTeaserEnabled,
                freezeSpotlightEnabled = freezeSpotlightEnabled ?: proj.freezeSpotlightEnabled,
                cardTakeoverEnabled = cardTakeoverEnabled ?: proj.cardTakeoverEnabled,
                viewportTexture = viewportTexture ?: proj.viewportTexture,
                autoProceduralBgm = autoProceduralBgm ?: proj.autoProceduralBgm
            )
        }
    }

    fun toggleHeavyEditOverdriveAll(enabled: Boolean) {
        updateProject { proj ->
            proj.copy(
                heavyEditPolish = enabled,
                hostMascotEnabled = if (enabled) true else proj.hostMascotEnabled,
                hostRoamingEnabled = enabled,
                autoTeaserEnabled = enabled,
                freezeSpotlightEnabled = enabled,
                cardTakeoverEnabled = enabled,
                viewportTexture = if (enabled) {
                    if (proj.viewportTexture == ViewportTexture.NONE) ViewportTexture.FILM_GRAIN else proj.viewportTexture
                } else {
                    ViewportTexture.NONE
                },
                autoProceduralBgm = enabled
            )
        }
    }

    fun updateRankingHygieneConfig(
        clipAudioPitch: Float? = null,
        clipPitchAutoVary: Boolean? = null,
        clipPlaybackSpeed: Float? = null,
        clipAntiMusicEq: Boolean? = null,
        visualShieldEnabled: Boolean? = null
    ) {
        updateProject { proj ->
            proj.copy(
                clipAudioPitch = clipAudioPitch?.coerceIn(0.85f, 1.15f) ?: proj.clipAudioPitch,
                clipPitchAutoVary = clipPitchAutoVary ?: proj.clipPitchAutoVary,
                clipPlaybackSpeed = clipPlaybackSpeed?.coerceIn(1.0f, 1.08f) ?: proj.clipPlaybackSpeed,
                clipAntiMusicEq = clipAntiMusicEq ?: proj.clipAntiMusicEq,
                visualShieldEnabled = visualShieldEnabled ?: proj.visualShieldEnabled
            )
        }
    }

    fun toggleRankingItemFlipH(itemId: String) {
        updateProject { proj ->
            proj.copy(
                rankingItems = proj.rankingItems.map { item ->
                    if (item.id == itemId) item.copy(flipH = !item.flipH) else item
                }
            )
        }
    }

    fun updateRankingItemCreatorFx(
        itemId: String,
        impactFx: RankingImpactFx,
        bleepRanges: List<TimeRangeSec>
    ) {
        updateProject { proj ->
            proj.copy(
                rankingItems = proj.rankingItems.map { item ->
                    if (item.id != itemId) item
                    else {
                        val maxSec = (item.clipDurationMs / 1000.0).coerceAtLeast(0.5)
                        val cleanBleeps = bleepRanges.mapNotNull { r ->
                            val s = r.startSec.coerceIn(0.0, maxSec)
                            val e = r.endSec.coerceIn(0.0, maxSec)
                            if (e > s + 0.05) TimeRangeSec(s, e) else null
                        }
                        item.copy(impactFx = impactFx, bleepRanges = cleanBleeps)
                    }
                }
            )
        }
    }

    fun updateRankingV36Config(
        flashStyle: RankingFlashStyle? = null,
        showEmptyRankSlots: Boolean? = null,
        cleanMinimalFrame: Boolean? = null,
        bgmVibe: RankingBgmVibe? = null,
        kineticBottomCaptions: Boolean? = null,
        clearKineticBottomCaptionsToAuto: Boolean = false
    ) {
        updateProject { proj ->
            proj.copy(
                flashStyle = flashStyle ?: proj.flashStyle,
                showEmptyRankSlots = showEmptyRankSlots ?: proj.showEmptyRankSlots,
                cleanMinimalFrame = cleanMinimalFrame ?: proj.cleanMinimalFrame,
                bgmVibe = bgmVibe ?: proj.bgmVibe,
                kineticBottomCaptions = if (clearKineticBottomCaptionsToAuto) null else (kineticBottomCaptions ?: proj.kineticBottomCaptions)
            )
        }
    }

    fun updateRankingBrandWatermark(brandWatermark: String) {
        updateProject { proj ->
            proj.copy(brandWatermark = brandWatermark)
        }
    }

    fun toggleRankingAutoVaultBgm(enabled: Boolean) {
        updateProject { proj ->
            proj.copy(
                autoVaultBgm = enabled,
                bgmFilename = when {
                    enabled -> "AUTO_VAULT"
                    proj.bgmFilename.equals("AUTO_VAULT", ignoreCase = true) -> null
                    else -> proj.bgmFilename
                },
                bgmUri = if (enabled) null else proj.bgmUri,
                bgmLabel = if (enabled) null else proj.bgmLabel
            )
        }
    }

    fun startPickingFocusCallout(itemId: String) {
        _uiState.update {
            it.copy(
                focusCalloutPickingItemId = itemId,
                snackbarMessage = "Tap inside preview video to set Focus Callout X/Y"
            )
        }
    }

    fun cancelPickingFocusCallout() {
        _uiState.update { it.copy(focusCalloutPickingItemId = null) }
    }

    fun pickFocusCalloutPoint(itemId: String, normX: Float, normY: Float) {
        val safeX = normX.coerceIn(0f, 1f)
        val safeY = normY.coerceIn(0f, 1f)
        updateProject { proj ->
            proj.copy(
                rankingItems = proj.rankingItems.map { item ->
                    if (item.id != itemId) item
                    else {
                        val cur = item.focusCallout ?: RankingFocusCallout()
                        item.copy(focusCallout = cur.copy(x = safeX, y = safeY))
                    }
                }
            )
        }
        _uiState.update {
            it.copy(
                focusCalloutPickingItemId = null,
                snackbarMessage = "Focus Callout placed at (${(safeX * 100f).roundToInt()}%, ${(safeY * 100f).roundToInt()}%)"
            )
        }
    }

    fun updateRankingItemFocusCallout(
        itemId: String,
        focusCallout: RankingFocusCallout?
    ) {
        val sanitized = focusCallout?.let { fc ->
            val safeStart = fc.startSec.coerceAtLeast(0f)
            val safeEnd = fc.endSec.coerceAtLeast(safeStart + 0.1f)
            fc.copy(
                x = fc.x.coerceIn(0f, 1f),
                y = fc.y.coerceIn(0f, 1f),
                startSec = safeStart,
                endSec = safeEnd,
                radius = fc.radius.coerceIn(0.04f, 0.45f),
                rx = fc.rx.coerceIn(0f, 0.45f),
                ry = fc.ry.coerceIn(0f, 0.45f),
                angle = fc.angle.coerceIn(-360f, 360f),
                strokeWidth = fc.strokeWidth.coerceIn(2f, 28f)
            )
        }
        updateProject { proj ->
            proj.copy(
                rankingItems = proj.rankingItems.map { item ->
                    if (item.id == itemId) item.copy(focusCallout = sanitized) else item
                }
            )
        }
    }

    fun updateRankingItemV36(
        itemId: String,
        whiteIntroCard: Boolean? = null,
        whiteCardDurationMs: Int? = null,
        whiteCardWords: String? = null,
        clipCaption: String? = null,
        clipCaption2: String? = null,
        clipCaption2OffsetSec: Float? = null,
        climaxBwDrop: Boolean? = null,
        climaxBwDurationSec: Float? = null,
        climaxEmoji: String? = null,
        memeOverlays: List<RankingMemeOverlay>? = null
    ) {
        val vault = _uiState.value.vaultItems
        updateProject { proj ->
            val items = proj.rankingItems.map { item ->
                if (item.id != itemId) item
                else {
                    item.copy(
                        whiteIntroCard = whiteIntroCard ?: item.whiteIntroCard,
                        whiteCardDurationMs = (whiteCardDurationMs ?: item.whiteCardDurationMs).coerceIn(700, 2800),
                        whiteCardWords = whiteCardWords ?: item.whiteCardWords,
                        clipCaption = clipCaption ?: item.clipCaption,
                        clipCaption2 = clipCaption2 ?: item.clipCaption2,
                        clipCaption2OffsetSec = clipCaption2OffsetSec ?: item.clipCaption2OffsetSec,
                        climaxBwDrop = climaxBwDrop ?: item.climaxBwDrop,
                        climaxBwDurationSec = (climaxBwDurationSec ?: item.climaxBwDurationSec).coerceIn(0.25f, 2.0f),
                        climaxEmoji = climaxEmoji ?: item.climaxEmoji,
                        memeOverlays = memeOverlays ?: item.memeOverlays
                    )
                }
            }
            resolveVaultReferences(proj.copy(rankingItems = items), vault)
        }
    }

    fun updateRankingItemV37(
        itemId: String,
        whiteCardSyncTts: Boolean? = null,
        postClipMeme: RankingPostClipMeme? = null,
        clearPostClipMeme: Boolean = false
    ) {
        val vault = _uiState.value.vaultItems
        updateProject { proj ->
            val items = proj.rankingItems.map { item ->
                if (item.id != itemId) item
                else {
                    val sanitizedPm = postClipMeme?.let { pm ->
                        pm.copy(
                            durationSec = pm.durationSec.coerceIn(0.5f, 2.0f),
                            sfxVolume = pm.sfxVolume.coerceIn(0f, 1f)
                        )
                    }
                    item.copy(
                        whiteCardSyncTts = whiteCardSyncTts ?: item.whiteCardSyncTts,
                        postClipMeme = if (clearPostClipMeme) null else (sanitizedPm ?: item.postClipMeme)
                    )
                }
            }
            resolveVaultReferences(proj.copy(rankingItems = items), vault)
        }
    }

    fun updateRankingV38Config(
        ttsSpeed: Float? = null,
        allowProceduralBgmFallback: Boolean? = null,
        videoColorBoost: Boolean? = null
    ) {
        updateProject { proj ->
            proj.copy(
                ttsSpeed = ttsSpeed?.coerceIn(0.85f, 1.35f) ?: proj.ttsSpeed,
                allowProceduralBgmFallback = allowProceduralBgmFallback ?: proj.allowProceduralBgmFallback,
                videoColorBoost = videoColorBoost ?: proj.videoColorBoost
            )
        }
    }

    fun updateRankingItemV38(
        itemId: String,
        captionY: Float? = null,
        cropX: Float? = null,
        cropZoom: Float? = null,
        videoColorBoost: Boolean? = null,
        clearVideoColorBoostOverride: Boolean = false
    ) {
        updateProject { proj ->
            proj.copy(
                rankingItems = proj.rankingItems.map { item ->
                    if (item.id != itemId) item
                    else item.copy(
                        captionY = captionY?.coerceIn(0.175f, 0.775f) ?: item.captionY,
                        cropX = cropX?.coerceIn(0f, 1f) ?: item.cropX,
                        cropZoom = cropZoom?.coerceIn(1.0f, 1.4f) ?: item.cropZoom,
                        videoColorBoost = if (clearVideoColorBoostOverride) null else (videoColorBoost ?: item.videoColorBoost)
                    )
                }
            )
        }
    }

    fun regenerateRankingItemMeme(itemId: String, overlayIndex: Int = -1) {
        val state = _uiState.value
        val proj = state.project
        val ordered = RankingTimelineHelper.orderedItems(proj)
        val slotIdx = ordered.indexOfFirst { it.id == itemId }.takeIf { it >= 0 } ?: 0
        val targetItem = proj.rankingItems.firstOrNull { it.id == itemId } ?: return
        val prompt: String
        val artStyle: MemeArtStyle
        if (overlayIndex == -1) {
            val pm = targetItem.postClipMeme ?: return
            prompt = pm.prompt.trim()
            artStyle = pm.artStyle
        } else {
            val ov = targetItem.memeOverlays.getOrNull(overlayIndex) ?: return
            prompt = ov.prompt.trim()
            artStyle = ov.artStyle
        }
        if (prompt.isEmpty()) {
            _uiState.update { it.copy(snackbarMessage = "Enter an AI prompt before regenerating.") }
            return
        }
        val regenKey = "$itemId:$overlayIndex"
        if (regenKey in state.regeneratingMemeKeys) return
        _uiState.update { it.copy(regeneratingMemeKeys = it.regeneratingMemeKeys + regenKey) }
        val ctx = getApplication<Application>()
        val cfg = state.settings
        val episodeTitle = proj.rankingTitleLine1.ifBlank { proj.title }
        viewModelScope.launch {
            val result = AiMemeRepository.regenerateMemeImage(
                context = ctx,
                prompt = prompt,
                artStyle = artStyle,
                slotIndex = slotIdx,
                episodeTitle = episodeTitle,
                accountId = cfg.cloudflareAccountId,
                apiToken = cfg.cloudflareApiToken
            )
            refreshAiMemeCacheStats()
            result.fold(
                onSuccess = { file ->
                    val freshUri = Uri.fromFile(file)
                        .buildUpon()
                        .appendQueryParameter("v", System.currentTimeMillis().toString())
                        .build()
                        .toString()
                    updateProject { cur ->
                        cur.copy(
                            rankingItems = cur.rankingItems.map { r ->
                                if (r.id != itemId) r
                                else if (overlayIndex == -1) {
                                    r.copy(postClipMeme = r.postClipMeme?.copy(img = "", resolvedUri = freshUri))
                                } else {
                                    r.copy(
                                        memeOverlays = r.memeOverlays.mapIndexed { idx, ov ->
                                            if (idx == overlayIndex) ov.copy(img = "", resolvedUri = freshUri) else ov
                                        }
                                    )
                                }
                            }
                        )
                    }
                    _uiState.update {
                        it.copy(
                            regeneratingMemeKeys = it.regeneratingMemeKeys - regenKey,
                            snackbarMessage = "Regenerated AI meme image"
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            regeneratingMemeKeys = it.regeneratingMemeKeys - regenKey,
                            snackbarMessage = err.message ?: "Failed to regenerate AI meme"
                        )
                    }
                }
            )
        }
    }

    fun prefetchActiveRankingMemes() {
        val proj = _uiState.value.project
        if (!AiMemeRepository.hasMemeTargets(proj)) {
            _uiState.update { it.copy(snackbarMessage = "Add a meme overlay or post-clip meme with an AI prompt or Vault image first.") }
            return
        }
        launchRankingMemePrefetch(proj, notifyOnFinish = true)
    }

    private fun launchRankingMemePrefetch(target: RhymeProject, notifyOnFinish: Boolean = false) {
        if (!AiMemeRepository.hasMemeTargets(target)) return
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val settings = _uiState.value.settings
            val vault = _uiState.value.vaultItems
            val enriched = AiMemeRepository.prefetchProjectMemes(
                context = ctx,
                project = target,
                vaultItems = vault,
                accountId = settings.cloudflareAccountId,
                apiToken = settings.cloudflareApiToken
            )
            refreshAiMemeCacheStats()
            _uiState.update { state ->
                val cur = state.project
                val nextProj = if (cur.id == target.id) {
                    val mergedItems = cur.rankingItems.map { curItem ->
                        val enrichedItem = enriched.rankingItems.firstOrNull { it.id == curItem.id }
                        if (enrichedItem == null) curItem
                        else curItem.copy(
                            memeOverlays = curItem.memeOverlays.map { curOv ->
                                val matched = enrichedItem.memeOverlays.firstOrNull { it.id == curOv.id }
                                if (matched != null && curOv.img == matched.img && curOv.prompt == matched.prompt && curOv.style == matched.style) {
                                    curOv.copy(resolvedUri = matched.resolvedUri)
                                } else curOv
                            },
                            postClipMeme = curItem.postClipMeme?.let { curPm ->
                                val enrichedPm = enrichedItem.postClipMeme
                                if (enrichedPm != null && curPm.img == enrichedPm.img && curPm.prompt == enrichedPm.prompt) {
                                    curPm.copy(resolvedUri = enrichedPm.resolvedUri)
                                } else curPm
                            }
                        )
                    }
                    cur.copy(rankingItems = mergedItems)
                } else cur
                val resolvedCount = enriched.rankingItems.sumOf { r ->
                    r.memeOverlays.count { !it.resolvedUri.isNullOrBlank() } +
                        if (!r.postClipMeme?.resolvedUri.isNullOrBlank()) 1 else 0
                }
                val totalCount = enriched.rankingItems.sumOf { r ->
                    r.memeOverlays.size + if (r.postClipMeme != null) 1 else 0
                }
                state.copy(
                    project = nextProj,
                    snackbarMessage = if (notifyOnFinish) "Prepared $resolvedCount/$totalCount meme asset(s)" else state.snackbarMessage
                )
            }
            ExportStateHolder.updateQueueProject(target.id, enriched)
        }
    }

    fun addRankingItem() {
        val slotColors = listOf("#EF4444", "#FACC15", "#38BDF8", "#4ADE80", "#C084FC", "#FB923C", "#F472B6", "#2DD4BF")
        updateProject { proj ->
            val nextRank = ((proj.rankingItems.maxOfOrNull { it.rank } ?: 0) + 1).coerceIn(1, 10)
            val item = RankingItem(
                rank = nextRank,
                label = "Rank #$nextRank Highlight",
                colorHex = slotColors[(nextRank - 1) % slotColors.size],
                videoUri = proj.sourceVideoUri,
                videoLabel = proj.sourceVideoLabel,
                clipStartMs = 0L,
                clipEndMs = 4500L,
                sfxCue = "POP_CALLOUT"
            )
            val updated = proj.rankingItems + item
            proj.copy(
                rankingItems = updated,
                rankingTotalSlots = maxOf(proj.rankingTotalSlots, updated.size).coerceIn(1, 10)
            )
        }
    }

    fun removeRankingItem(itemId: String) {
        updateProject { proj ->
            proj.copy(rankingItems = proj.rankingItems.filterNot { it.id == itemId })
        }
    }

    fun generateRankingVoices() {
        val proj = _uiState.value.project
        val targets = proj.rankingItems.filter { it.commentary.isNotBlank() }
        if (targets.isEmpty()) {
            _uiState.update { it.copy(snackbarMessage = "Add commentary text to at least one rank item.") }
            return
        }
        val ctx = getApplication<Application>()
        val cfg = _uiState.value.settings.toElevenLabsConfig()
        viewModelScope.launch {
            _uiState.update { it.copy(isSynthesizingTts = true, ttsStatusMessage = "Synthesizing ranking commentary…") }
            var okCount = 0
            var lastErr: String? = null
            for ((idx, item) in targets.withIndex()) {
                _uiState.update { it.copy(ttsStatusMessage = "Rank #${item.rank} voice (${idx + 1}/${targets.size})…") }
                ElevenLabsClient.synthesizeOrGetCached(ctx, item.commentary, cfg).fold(
                    onSuccess = { tts ->
                        okCount++
                        val ttsEnv = if (tts.durationMs > 0L && tts.file.exists()) {
                            com.example.audio.AudioEnvelopeExtractor.extractClipEnvelope(
                                context = ctx,
                                uri = Uri.fromFile(tts.file),
                                clipStartMs = 0L,
                                clipEndMs = tts.durationMs,
                                binCount = 48
                            )
                        } else emptyList()
                        updateProject { cur ->
                            cur.copy(rankingItems = cur.rankingItems.map { r ->
                                if (r.id == item.id) {
                                    r.copy(
                                        commentaryTtsPath = tts.file.absolutePath,
                                        commentaryDurationMs = tts.durationMs,
                                        commentaryEnvelope = ttsEnv
                                    )
                                } else r
                            })
                        }
                    },
                    onFailure = { err -> lastErr = err.message ?: "TTS error" }
                )
            }
            refreshTtsCacheStats()
            _uiState.update {
                it.copy(
                    isSynthesizingTts = false,
                    ttsStatusMessage = null,
                    snackbarMessage = lastErr ?: "Generated commentary for $okCount/${targets.size} rank(s)"
                )
            }
        }
    }

    // ---- MODE 4: REACTION ----
    fun updateReactionConfig(
        title: String = _uiState.value.project.title,
        watermark: String = _uiState.value.project.watermark,
        layout: ReactionLayout = _uiState.value.project.reactionLayout,
        splitRatio: Float = _uiState.value.project.reactionSplitRatio,
        swapPositions: Boolean = _uiState.value.project.swapPositions,
        pipCorner: PipCorner = _uiState.value.project.pipCorner,
        pipScale: Float = _uiState.value.project.pipScale
    ) {
        updateProject {
            it.copy(
                title = title,
                watermark = watermark,
                reactionLayout = layout,
                reactionSplitRatio = splitRatio.coerceIn(0.40f, 0.60f),
                swapPositions = swapPositions,
                pipCorner = pipCorner,
                pipScale = pipScale.coerceIn(0.25f, 0.45f)
            )
        }
    }

    fun updateReactionTiming(sourceClipStartMs: Long, sourceClipEndMs: Long, reactorStartMs: Long) {
        updateProject { proj ->
            val s = sourceClipStartMs.coerceAtLeast(0L)
            val e = sourceClipEndMs.coerceAtLeast(s + 500L)
            proj.copy(
                sourceClipStartMs = s,
                sourceClipEndMs = e,
                reactorStartMs = reactorStartMs.coerceAtLeast(0L)
            )
        }
    }

    fun nudgeReactorStartMs(deltaMs: Long) {
        updateProject { proj ->
            proj.copy(reactorStartMs = (proj.reactorStartMs + deltaMs).coerceAtLeast(0L))
        }
    }

    fun updateReactionAudioAndFraming(
        sourceVolume: Float = _uiState.value.project.sourceVolume,
        reactorVolume: Float = _uiState.value.project.reactorVolume,
        sourceZoom: Float = _uiState.value.project.sourceZoom,
        sourceOffsetY: Float = _uiState.value.project.sourceOffsetY,
        reactorZoom: Float = _uiState.value.project.reactorZoom,
        reactorOffsetY: Float = _uiState.value.project.reactorOffsetY
    ) {
        updateProject {
            it.copy(
                sourceVolume = sourceVolume.coerceIn(0f, 1f),
                reactorVolume = reactorVolume.coerceIn(0f, 1f),
                sourceZoom = sourceZoom.coerceIn(1.0f, 2.2f),
                sourceOffsetY = sourceOffsetY.coerceIn(-0.5f, 0.5f),
                reactorZoom = reactorZoom.coerceIn(1.0f, 2.2f),
                reactorOffsetY = reactorOffsetY.coerceIn(-0.5f, 0.5f)
            )
        }
    }

    // ---- JSON / TEMPLATES / BATCH ----
    fun updateJsonEditorText(text: String) {
        val epCount = RhymeJsonParser.detectEpisodeCount(text)
        _uiState.update {
            it.copy(
                jsonEditorText = text,
                jsonFeedback = null,
                isJsonError = false,
                jsonWarnings = emptyList(),
                detectedEpisodesCount = epCount,
                canUndoJsonClear = false
            )
        }
    }

    fun clearJsonWithUndo() {
        val current = _uiState.value.jsonEditorText
        if (current.isBlank()) {
            _uiState.update { it.copy(snackbarMessage = "JSON script box is already empty", canUndoJsonClear = false) }
            return
        }
        lastClearedJsonBackup = current
        _uiState.update {
            it.copy(
                jsonEditorText = "",
                jsonFeedback = null,
                isJsonError = false,
                jsonWarnings = emptyList(),
                detectedEpisodesCount = 0,
                snackbarMessage = "JSON script cleared",
                canUndoJsonClear = true
            )
        }
    }

    fun undoClearJson() {
        val backup = lastClearedJsonBackup ?: return
        lastClearedJsonBackup = null
        val epCount = RhymeJsonParser.detectEpisodeCount(backup)
        _uiState.update {
            it.copy(
                jsonEditorText = backup,
                jsonFeedback = "Restored cleared JSON script",
                isJsonError = false,
                detectedEpisodesCount = epCount,
                canUndoJsonClear = false,
                snackbarMessage = "JSON script restored"
            )
        }
    }

    fun loadSampleForActiveMode() {
        val mode = _uiState.value.project.mode
        val preset = RhymeTemplates.presets.firstOrNull { it.mode == mode } ?: RhymeTemplates.presets.first()
        applyPreset(preset)
    }

    fun applyPreset(preset: RhymeTemplates.TemplatePreset) {
        _uiState.update { it.copy(jsonEditorText = preset.json) }
        importJson(preset.json, addMultipleToBatch = true)
    }

    fun importJson(raw: String = _uiState.value.jsonEditorText, addMultipleToBatch: Boolean = true) {
        val current = _uiState.value.project
        val vault = _uiState.value.vaultItems
        when (val result = RhymeJsonParser.parseJson(raw, current.sourceVideoUri, current.sourceVideoLabel)) {
            is JsonImportResult.Error -> {
                ActionTraceLogger.log(TraceTag.JSON_PARSE, "Parse error: ${result.message}")
                _uiState.update {
                    it.copy(
                        jsonFeedback = result.message,
                        isJsonError = true,
                        jsonWarnings = emptyList()
                    )
                }
            }
            is JsonImportResult.Success -> {
                val list = result.projects
                fun mergeBeatPreservation(parsedProj: RhymeProject): RhymeProject {
                    val keepManualBeat = parsedProj.beatSynth == null &&
                        (parsedProj.beatFilename.isBlank() ||
                            parsedProj.beatFilename.equals(current.beatLabel, ignoreCase = true))
                    return attachBrandHandleSettings(
                        parsedProj.copy(
                            sourceVideoDurationMs = current.sourceVideoDurationMs,
                            replacementAudioUri = current.replacementAudioUri,
                            replacementAudioLabel = current.replacementAudioLabel,
                            useReplacementAudio = current.useReplacementAudio,
                            reactorVideoUri = current.reactorVideoUri,
                            reactorVideoLabel = current.reactorVideoLabel,
                            reactorVideoDurationMs = current.reactorVideoDurationMs,
                            bgmUri = current.bgmUri,
                            bgmLabel = current.bgmLabel,
                            beatUri = if (keepManualBeat) current.beatUri else null,
                            beatLabel = if (keepManualBeat) current.beatLabel else null,
                            beatDurationMs = if (keepManualBeat) current.beatDurationMs else 0L
                        ),
                        _uiState.value.settings
                    )
                }
                val first = resolveVaultReferences(mergeBeatPreservation(list.first()), vault)
                recordInitialPageSnapshots(first)
                clearRhymeHistory()
                val preparedBatch = if (list.size > 1 && addMultipleToBatch) {
                    list.map {
                        resolveVaultReferences(mergeBeatPreservation(it), vault)
                    }.also { ExportStateHolder.setQueue(it) }
                } else emptyList()
                _uiState.update {
                    it.copy(
                        project = first,
                        activePageIndex = 0,
                        tapBarCursor = 0,
                        tapSyllableLineCursor = 0,
                        tapSyllableTagCursor = 0,
                        jsonEditorText = if (list.size == 1) RhymeJsonParser.toPrettyJson(first) else raw,
                        jsonFeedback = if (list.size > 1) {
                            "Imported ${list.size} episodes into Batch Queue & loaded #1 (${first.title})"
                        } else {
                            "Applied ${first.mode.label}: ${first.title}"
                        },
                        isJsonError = false,
                        jsonWarnings = result.warnings,
                        rankingPreflightWarnings = computeRankingPreflightWarnings(first, vault),
                        rhymePreflightWarnings = computeRhymePreflightWarnings(first, false),
                        rhymeWaveformPeaks = emptyList(),
                        rhymeHasAudioTailSpike = false,
                        detectedEpisodesCount = list.size,
                        jsonAppliedCounter = it.jsonAppliedCounter + 1,
                        snackbarMessage = if (list.size > 1) "${list.size} batch cuts ready" else "${first.mode.label} JSON applied"
                    )
                }
                persistLastProject(first)
                launchBeatSynthMaterialization(first)
                launchRhymeAudioAnalysis(first)
                launchRankingMemePrefetch(first)
                preparedBatch.drop(1).forEach { batchProj ->
                    launchRankingMemePrefetch(batchProj)
                }
            }
        }
    }

    fun addAllDetectedEpisodesToBatchQueue() {
        val current = _uiState.value.project
        val vault = _uiState.value.vaultItems
        val settings = _uiState.value.settings
        val raw = _uiState.value.jsonEditorText
        when (val res = RhymeJsonParser.parseJson(raw, current.sourceVideoUri, current.sourceVideoLabel)) {
            is JsonImportResult.Error -> {
                _uiState.update { it.copy(jsonFeedback = res.message, isJsonError = true) }
            }
            is JsonImportResult.Success -> {
                val prepared = res.projects.map {
                    attachBrandHandleSettings(
                        resolveVaultReferences(
                            it.copy(
                                sourceVideoDurationMs = current.sourceVideoDurationMs,
                                replacementAudioUri = current.replacementAudioUri,
                                replacementAudioLabel = current.replacementAudioLabel,
                                useReplacementAudio = current.useReplacementAudio,
                                bgmUri = it.bgmUri ?: current.bgmUri,
                                bgmLabel = it.bgmLabel ?: current.bgmLabel
                            ),
                            vault
                        ),
                        settings
                    )
                }
                ExportStateHolder.setQueue(prepared)
                _uiState.update {
                    it.copy(
                        jsonWarnings = res.warnings,
                        detectedEpisodesCount = prepared.size,
                        snackbarMessage = "Queued ${prepared.size} episode(s) into Batch Queue"
                    )
                }
            }
        }
    }

    fun addCurrentToBatchQueue() {
        val proj = _uiState.value.project
        ExportStateHolder.addToQueue(proj)
        _uiState.update { it.copy(snackbarMessage = "Added \"${proj.title}\" to Batch Queue") }
    }

    fun loadQueueItemIntoStudio(item: BatchQueueItem) {
        val current = _uiState.value.project
        val vault = _uiState.value.vaultItems
        val merged = attachBrandHandleSettings(
            item.project.copy(
                sourceVideoUri = item.project.sourceVideoUri ?: current.sourceVideoUri,
                sourceVideoLabel = item.project.sourceVideoLabel ?: current.sourceVideoLabel,
                sourceVideoDurationMs = current.sourceVideoDurationMs.takeIf { it > 0L } ?: item.project.sourceVideoDurationMs
            ),
            _uiState.value.settings
        )
        recordInitialPageSnapshots(merged)
        clearRhymeHistory()
        _uiState.update {
            it.copy(
                project = merged,
                activePageIndex = 0,
                tapBarCursor = 0,
                tapSyllableLineCursor = 0,
                tapSyllableTagCursor = 0,
                rankingPreflightWarnings = computeRankingPreflightWarnings(merged, vault),
                rhymePreflightWarnings = computeRhymePreflightWarnings(merged, false),
                rhymeWaveformPeaks = emptyList(),
                rhymeHasAudioTailSpike = false,
                jsonEditorText = RhymeJsonParser.toPrettyJson(merged),
                snackbarMessage = "Loaded ${merged.title} into Studio"
            )
        }
        launchBeatSynthMaterialization(merged)
        launchRhymeAudioAnalysis(merged)
    }

    fun removeQueueItem(itemId: String) {
        ExportStateHolder.removeFromQueue(itemId)
    }

    fun clearCompletedQueueItems() {
        ExportStateHolder.clearCompletedFromQueue()
    }

    fun updateBitrate(bitrate: ExportBitrate) {
        _uiState.update { it.copy(bitrate = bitrate) }
        viewModelScope.launch { prefsRepo.saveExportConfig(bitrate, _uiState.value.frameRate) }
    }

    fun updateFrameRate(frameRate: ExportFrameRate) {
        _uiState.update { it.copy(frameRate = frameRate) }
        viewModelScope.launch { prefsRepo.saveExportConfig(_uiState.value.bitrate, frameRate) }
    }

    fun toggleExportSrt(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.saveExportSrtEnabled(enabled)
            val updated = prefsRepo.settingsFlow.first()
            _uiState.update { it.copy(settings = updated) }
        }
    }

    fun toggleStripExportMetadata(enabled: Boolean) {
        updateProject { it.copy(stripExportMetadata = enabled) }
        viewModelScope.launch {
            prefsRepo.saveStripExportMetadata(enabled)
            val updated = prefsRepo.settingsFlow.first()
            _uiState.update { it.copy(settings = updated) }
        }
    }

    fun startSingleExport() {
        val state = _uiState.value
        val proj = state.project
        val hasVideo = !proj.sourceVideoUri.isNullOrBlank() ||
            proj.rankingItems.any { !it.videoUri.isNullOrBlank() }
        if (!hasVideo) {
            _uiState.update { it.copy(snackbarMessage = "Pick a source .mp4 video first in Studio.") }
            return
        }
        val singleItem = BatchQueueItem(project = proj)
        ExportForegroundService.startExport(
            context = getApplication(),
            items = listOf(singleItem),
            bitrate = state.bitrate,
            frameRate = state.frameRate,
            exportSrt = state.settings.exportSrtEnabled,
            stripExportMetadata = state.settings.stripExportMetadata && proj.stripExportMetadata
        )
    }

    fun startBatchExport() {
        val state = _uiState.value
        val currentVideoUri = state.project.sourceVideoUri
        val currentVideoLabel = state.project.sourceVideoLabel
        val items = batchQueue.value.map { item ->
            if (item.project.sourceVideoUri.isNullOrBlank() && !currentVideoUri.isNullOrBlank()) {
                item.copy(
                    project = item.project.copy(
                        sourceVideoUri = currentVideoUri,
                        sourceVideoLabel = currentVideoLabel
                    )
                )
            } else {
                item
            }
        }
        if (items.isEmpty()) {
            _uiState.update { it.copy(snackbarMessage = "Batch Queue is empty.") }
            return
        }
        if (items.any { it.project.sourceVideoUri.isNullOrBlank() && it.project.rankingItems.none { r -> !r.videoUri.isNullOrBlank() } }) {
            _uiState.update { it.copy(snackbarMessage = "Pick a source .mp4 video first in Studio.") }
            return
        }
        ExportForegroundService.startExport(
            context = getApplication(),
            items = items,
            bitrate = state.bitrate,
            frameRate = state.frameRate,
            exportSrt = state.settings.exportSrtEnabled,
            stripExportMetadata = state.settings.stripExportMetadata &&
                items.all { it.project.stripExportMetadata }
        )
    }

    fun cancelExport() {
        ExportForegroundService.cancelExport(getApplication())
    }

    fun clearDiagnosticLog() {
        ExportStateHolder.clearLog()
    }

    fun clearActionTraceLogs() {
        ActionTraceLogger.clear()
        _uiState.update { it.copy(snackbarMessage = "Action trace logs cleared") }
    }

    fun setSafeZonePlatform(platform: SafeZonePlatform) {
        _uiState.update { it.copy(safeZonePlatform = platform) }
    }

    fun updateThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            prefsRepo.saveThemeMode(mode)
            val updated = prefsRepo.settingsFlow.first()
            _uiState.update {
                it.copy(
                    settings = updated,
                    snackbarMessage = "Theme set to ${mode.label}"
                )
            }
        }
    }

    // ---- SETTINGS & ELEVENLABS ----
    fun saveElevenLabsSettings(
        apiKey: String,
        voiceId: String,
        modelId: String,
        speed: Float,
        pronunciationDictRaw: String
    ) {
        viewModelScope.launch {
            prefsRepo.saveElevenLabsSettings(apiKey, voiceId, modelId, speed, pronunciationDictRaw)
            val updated = prefsRepo.settingsFlow.first()
            _uiState.update {
                it.copy(
                    settings = updated,
                    snackbarMessage = "ElevenLabs settings saved"
                )
            }
        }
    }

    fun testElevenLabsVoice(
        apiKey: String,
        voiceId: String,
        modelId: String,
        speed: Float,
        pronunciationDictRaw: String
    ) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            prefsRepo.saveElevenLabsSettings(apiKey, voiceId, modelId, speed, pronunciationDictRaw)
            val updated = prefsRepo.settingsFlow.first()
            _uiState.update { it.copy(settings = updated, isTestingVoice = true) }

            val sampleText = "Magandang araw! Ito ang ViralCut Studio narration voice test."
            ElevenLabsClient.synthesizeOrGetCached(ctx, sampleText, updated.toElevenLabsConfig()).fold(
                onSuccess = { tts ->
                    playTtsFile(tts.file.absolutePath)
                    refreshTtsCacheStats()
                    _uiState.update {
                        it.copy(
                            isTestingVoice = false,
                            snackbarMessage = "Playing ElevenLabs test voice (${String.format("%.1fs", tts.durationMs / 1000.0)})"
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isTestingVoice = false,
                            snackbarMessage = err.message ?: "Voice test failed"
                        )
                    }
                }
            )
        }
    }

    fun playTtsFile(path: String) {
        stopTtsPreview()
        try {
            previewAudioPlayer = MediaPlayer().apply {
                setDataSource(path)
                prepare()
                start()
                setOnCompletionListener {
                    stopTtsPreview()
                }
            }
        } catch (e: Exception) {
            _uiState.update { it.copy(snackbarMessage = "Could not play audio: ${e.message}") }
        }
    }

    fun stopTtsPreview() {
        try {
            previewAudioPlayer?.stop()
        } catch (_: Exception) {
        }
        try {
            previewAudioPlayer?.release()
        } catch (_: Exception) {
        }
        previewAudioPlayer = null
        if (_uiState.value.isAuditioningBeat) {
            _uiState.update { it.copy(isAuditioningBeat = false) }
        }
    }

    fun refreshTtsCacheStats() {
        val stats = ElevenLabsClient.getCacheStats(getApplication())
        _uiState.update { it.copy(ttsCacheStats = stats) }
    }

    fun clearTtsCache() {
        val deleted = ElevenLabsClient.clearCache(getApplication())
        refreshTtsCacheStats()
        _uiState.update { it.copy(snackbarMessage = "Cleared $deleted cached TTS audio file(s)") }
    }

    // ---- FREESOUND SFX & BRAND PRESETS ----
    fun saveFreesoundApiKey(apiKey: String) {
        viewModelScope.launch {
            prefsRepo.saveFreesoundApiKey(apiKey)
            val updated = prefsRepo.settingsFlow.first()
            _uiState.update {
                it.copy(
                    settings = updated,
                    snackbarMessage = if (apiKey.isBlank()) "Freesound API key cleared" else "Freesound API key saved"
                )
            }
        }
    }

    fun refreshSfxCacheStats() {
        val stats = FreesoundSfxRepository.getCacheStats(getApplication())
        _uiState.update { it.copy(sfxCacheStats = stats) }
    }

    fun clearSfxCache() {
        val deleted = FreesoundSfxRepository.clearCache(getApplication())
        refreshSfxCacheStats()
        _uiState.update { it.copy(snackbarMessage = "Cleared $deleted cached SFX file(s)") }
    }

    // ---- CLOUDFLARE WORKERS AI (V3.6 MEMES) ----
    fun saveCloudflareCredentials(accountId: String, apiToken: String) {
        viewModelScope.launch {
            prefsRepo.saveCloudflareCredentials(accountId, apiToken)
            val updated = prefsRepo.settingsFlow.first()
            _uiState.update {
                it.copy(
                    settings = updated,
                    cloudflareStatusMessage = null,
                    cloudflareStatusSuccess = null,
                    snackbarMessage = if (accountId.isBlank() && apiToken.isBlank()) {
                        "Cloudflare Workers AI credentials cleared"
                    } else {
                        "Cloudflare Workers AI credentials saved"
                    }
                )
            }
        }
    }

    fun testCloudflareConnection(accountId: String, apiToken: String) {
        viewModelScope.launch {
            prefsRepo.saveCloudflareCredentials(accountId, apiToken)
            val updated = prefsRepo.settingsFlow.first()
            _uiState.update {
                it.copy(
                    settings = updated,
                    isTestingCloudflare = true,
                    cloudflareStatusMessage = "Testing Workers AI Flux-1-Schnell…",
                    cloudflareStatusSuccess = null
                )
            }
            AiMemeRepository.testConnection(accountId, apiToken).fold(
                onSuccess = { msg ->
                    _uiState.update {
                        it.copy(
                            isTestingCloudflare = false,
                            cloudflareStatusMessage = msg,
                            cloudflareStatusSuccess = true,
                            snackbarMessage = msg
                        )
                    }
                },
                onFailure = { err ->
                    val errMsg = err.message ?: "Cloudflare connection failed"
                    _uiState.update {
                        it.copy(
                            isTestingCloudflare = false,
                            cloudflareStatusMessage = errMsg,
                            cloudflareStatusSuccess = false,
                            snackbarMessage = errMsg
                        )
                    }
                }
            )
        }
    }

    fun refreshAiMemeCacheStats() {
        val stats = AiMemeRepository.getCacheStats(getApplication())
        _uiState.update { it.copy(aiMemeCacheStats = stats) }
    }

    fun clearAiMemeCache() {
        val freedBytes = AiMemeRepository.clearCache(getApplication())
        refreshAiMemeCacheStats()
        val freedMb = freedBytes / (1024.0 * 1024.0)
        _uiState.update {
            it.copy(
                snackbarMessage = String.format(java.util.Locale.US, "Cleared AI Meme cache (freed %.2f MB)", freedMb)
            )
        }
    }

    fun saveBrandPreset(name: String) {
        val trimmed = name.trim().ifBlank { "Channel ${(_uiState.value.settings.brandPresets.size + 1)}" }
        val state = _uiState.value
        val proj = state.project
        val newPreset = BrandPreset(
            name = trimmed,
            watermark = proj.watermark,
            fontScale = proj.fontScale,
            cardTheme = proj.cardTheme,
            bitrate = state.bitrate,
            hostMascotEnabled = proj.hostMascotEnabled,
            hostArchetype = proj.hostArchetype,
            hostTheme = proj.hostTheme,
            hostStage = proj.hostStage,
            heavyEditPolish = proj.heavyEditPolish,
            hostRoamingEnabled = proj.hostRoamingEnabled,
            autoTeaserEnabled = proj.autoTeaserEnabled,
            freezeSpotlightEnabled = proj.freezeSpotlightEnabled,
            cardTakeoverEnabled = proj.cardTakeoverEnabled,
            viewportTexture = proj.viewportTexture,
            autoProceduralBgm = proj.autoProceduralBgm,
            stripExportMetadata = state.settings.stripExportMetadata && proj.stripExportMetadata,
            clipAudioPitch = proj.clipAudioPitch,
            clipPitchAutoVary = proj.clipPitchAutoVary,
            clipPlaybackSpeed = proj.clipPlaybackSpeed,
            clipAntiMusicEq = proj.clipAntiMusicEq,
            visualShieldEnabled = proj.visualShieldEnabled,
            flashStyle = proj.flashStyle,
            showEmptyRankSlots = proj.showEmptyRankSlots,
            cleanMinimalFrame = proj.cleanMinimalFrame,
            bgmVibe = proj.bgmVibe,
            brandWatermark = proj.brandWatermark,
            autoVaultBgm = proj.usesAutoVaultBgm,
            kineticBottomCaptions = proj.kineticBottomCaptions,
            ttsSpeed = proj.ttsSpeed,
            allowProceduralBgmFallback = proj.allowProceduralBgmFallback,
            videoColorBoost = proj.videoColorBoost,
            countLabel = proj.countLabel,
            rhymeMode = proj.rhymeMode,
            beatSynthPreset = proj.beatSynth?.preset.orEmpty(),
            beatVolume = proj.beatVolume,
            voiceRescue = proj.voiceRescue,
            brandHandle = proj.persistentBrandHandle.ifBlank { RhymeProject.DEFAULT_RHYME_BRAND_HANDLE }
        )
        viewModelScope.launch {
            val nextList = state.settings.brandPresets + newPreset
            prefsRepo.saveBrandPresets(nextList)
            val updated = prefsRepo.settingsFlow.first()
            _uiState.update {
                it.copy(settings = updated, snackbarMessage = "Saved brand preset \"$trimmed\"")
            }
        }
    }

    fun applyBrandPreset(preset: BrandPreset) {
        val vault = _uiState.value.vaultItems
        val synthPreset = BeatSynthPreset.fromJson(preset.beatSynthPreset)
        updateProject {
            val nextSynth = when {
                synthPreset != null && (it.beatSynth == null || it.beatSynth.preset != synthPreset.jsonValue) ->
                    BeatSynthConfig.fromPreset(synthPreset)
                else -> it.beatSynth
            }
            resolveVaultReferences(
                it.copy(
                    watermark = preset.watermark,
                    persistentBrandHandle = preset.brandHandle.ifBlank { it.persistentBrandHandle },
                    lockBrandHandle = preset.brandHandle.isNotBlank() || it.lockBrandHandle,
                    fontScale = preset.fontScale.coerceIn(0.8f, 1.3f),
                    cardTheme = preset.cardTheme,
                    countLabel = preset.countLabel.ifBlank { it.countLabel },
                    rhymeMode = preset.rhymeMode ?: it.rhymeMode,
                    beatSynth = nextSynth,
                    beatBpm = if (synthPreset != null && it.beatBpm <= 0f) synthPreset.defaultBpm else it.beatBpm,
                    beatVolume = preset.beatVolume.coerceIn(0f, 1f),
                    voiceRescue = preset.voiceRescue,
                    hostMascotEnabled = preset.hostMascotEnabled,
                    hostArchetype = preset.hostArchetype,
                    hostTheme = preset.hostTheme,
                    hostStage = preset.hostStage,
                    heavyEditPolish = preset.heavyEditPolish,
                    hostRoamingEnabled = preset.hostRoamingEnabled,
                    autoTeaserEnabled = preset.autoTeaserEnabled,
                    freezeSpotlightEnabled = preset.freezeSpotlightEnabled,
                    cardTakeoverEnabled = preset.cardTakeoverEnabled,
                    viewportTexture = preset.viewportTexture,
                    autoProceduralBgm = preset.autoProceduralBgm,
                    stripExportMetadata = preset.stripExportMetadata,
                    clipAudioPitch = preset.clipAudioPitch.coerceIn(0.85f, 1.15f),
                    clipPitchAutoVary = preset.clipPitchAutoVary,
                    clipPlaybackSpeed = preset.clipPlaybackSpeed.coerceIn(1.0f, 1.08f),
                    clipAntiMusicEq = preset.clipAntiMusicEq,
                    visualShieldEnabled = preset.visualShieldEnabled,
                    flashStyle = preset.flashStyle,
                    showEmptyRankSlots = preset.showEmptyRankSlots,
                    cleanMinimalFrame = preset.cleanMinimalFrame,
                    bgmVibe = preset.bgmVibe,
                    brandWatermark = preset.brandWatermark,
                    autoVaultBgm = preset.autoVaultBgm,
                    bgmFilename = if (preset.autoVaultBgm && it.bgmFilename.isNullOrBlank()) "AUTO_VAULT" else it.bgmFilename,
                    kineticBottomCaptions = preset.kineticBottomCaptions,
                    ttsSpeed = preset.ttsSpeed.coerceIn(0.85f, 1.35f),
                    allowProceduralBgmFallback = preset.allowProceduralBgmFallback,
                    videoColorBoost = preset.videoColorBoost
                ),
                vault
            )
        }
        updateBitrate(preset.bitrate)
        viewModelScope.launch {
            prefsRepo.saveDefaultWatermark(preset.watermark)
            prefsRepo.saveStripExportMetadata(preset.stripExportMetadata)
            if (preset.brandHandle.isNotBlank()) {
                prefsRepo.saveBrandHandleSettings(preset.brandHandle, true)
            }
            val updated = prefsRepo.settingsFlow.first()
            _uiState.update { it.copy(settings = updated) }
        }
        val updatedProj = _uiState.value.project
        _uiState.update {
            it.copy(
                jsonEditorText = RhymeJsonParser.toPrettyJson(updatedProj),
                snackbarMessage = "Applied brand preset: ${preset.name}"
            )
        }
        launchBeatSynthMaterialization(updatedProj)
    }

    fun deleteBrandPreset(presetId: String) {
        viewModelScope.launch {
            val nextList = _uiState.value.settings.brandPresets.filterNot { it.id == presetId }
            prefsRepo.saveBrandPresets(nextList)
            val updated = prefsRepo.settingsFlow.first()
            _uiState.update { it.copy(settings = updated) }
        }
    }

    fun saveExplicitDraft() {
        persistLastProject(_uiState.value.project)
        _uiState.update { it.copy(snackbarMessage = "Project draft saved") }
    }

    // ---- GALLERY ----
    fun refreshGalleryVideos() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingVideos = true) }
            val list = VideoGalleryRepository.loadExportedVideos(getApplication())
            _uiState.update { it.copy(exportedVideos = list, isLoadingVideos = false) }
        }
    }

    fun deleteGalleryVideo(item: ExportedVideoItem) {
        viewModelScope.launch {
            val ok = VideoGalleryRepository.deleteVideo(getApplication(), item.uri)
            if (ok) {
                _uiState.update { it.copy(snackbarMessage = "Deleted ${item.displayName}") }
                refreshGalleryVideos()
            } else {
                _uiState.update { it.copy(snackbarMessage = "Could not delete ${item.displayName}") }
            }
        }
    }

    fun showMessage(msg: String) {
        _uiState.update { it.copy(snackbarMessage = msg) }
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null, canUndoJsonClear = false) }
    }

    private fun updateProject(transform: (RhymeProject) -> RhymeProject) {
        _uiState.update { state ->
            val updated = transform(state.project)
            state.copy(
                project = updated,
                rankingPreflightWarnings = computeRankingPreflightWarnings(updated, state.vaultItems),
                rhymePreflightWarnings = computeRhymePreflightWarnings(updated, state.rhymeHasAudioTailSpike)
            )
        }
        persistLastProject(_uiState.value.project)
    }

    private fun computeRankingPreflightWarnings(
        project: RhymeProject,
        vault: List<MediaVaultItem>
    ): List<String> = if (project.mode == ProjectMode.RANKING) {
        RhymeJsonParser.validateRankingPreflight(project, vault)
    } else {
        emptyList()
    }

    private fun computeRhymePreflightWarnings(
        project: RhymeProject,
        audioTailSpikeDetected: Boolean
    ): List<String> = if (project.mode == ProjectMode.RHYME_CHECK) {
        RhymeTextParser.validateRhymePreFlight(project, audioTailSpikeDetected)
    } else {
        emptyList()
    }

    private fun launchRhymeAudioAnalysis(project: RhymeProject) {
        audioAnalysisJob?.cancel()
        if (project.mode != ProjectMode.RHYME_CHECK) {
            _uiState.update {
                it.copy(
                    rhymeWaveformPeaks = emptyList(),
                    rhymeHasAudioTailSpike = false,
                    rhymePreflightWarnings = emptyList()
                )
            }
            return
        }
        val audioUriStr = if (project.useReplacementAudio && !project.replacementAudioUri.isNullOrBlank()) {
            project.replacementAudioUri
        } else {
            project.sourceVideoUri
        }
        if (audioUriStr.isNullOrBlank()) {
            _uiState.update { state ->
                state.copy(
                    rhymeWaveformPeaks = emptyList(),
                    rhymeHasAudioTailSpike = false,
                    rhymePreflightWarnings = computeRhymePreflightWarnings(state.project, false)
                )
            }
            return
        }
        val ctx = getApplication<Application>()
        val targetProjId = project.id
        val durMs = (project.clipEndMs - project.clipStartMs).coerceAtLeast(500L)
        val startMs = if (project.useReplacementAudio && !project.replacementAudioUri.isNullOrBlank()) {
            project.audioStartMs.coerceAtLeast(0L)
        } else {
            project.clipStartMs.coerceAtLeast(0L)
        }
        audioAnalysisJob = viewModelScope.launch {
            val analysis = AudioEnvelopeExtractor.extractClipAnalysis(
                context = ctx,
                uri = Uri.parse(audioUriStr),
                clipStartMs = startMs,
                clipEndMs = startMs + durMs,
                rmsBinCount = 240
            )
            _uiState.update { state ->
                val cur = state.project
                if (cur.id != targetProjId || cur.mode != ProjectMode.RHYME_CHECK) {
                    state
                } else {
                    val updatedProj = cur.copy(
                        audioEnvelope = if (analysis.rmsEnvelope.isNotEmpty()) analysis.rmsEnvelope else cur.audioEnvelope,
                        spectrumEnvelope = if (analysis.spectrum60Hz.isNotEmpty()) analysis.spectrum60Hz else cur.spectrumEnvelope
                    )
                    state.copy(
                        project = updatedProj,
                        rhymeWaveformPeaks = analysis.rmsEnvelope,
                        rhymeHasAudioTailSpike = analysis.hasTailSpike,
                        rhymePreflightWarnings = computeRhymePreflightWarnings(updatedProj, analysis.hasTailSpike)
                    )
                }
            }
        }
    }

    private fun persistLastProject(project: RhymeProject) {
        viewModelScope.launch {
            prefsRepo.saveLastProjectJson(RhymeJsonParser.toPrettyJson(project))
        }
    }
}
