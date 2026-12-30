package com.example.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.MovieCreation
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.ui.components.QueueExportTabScreen
import com.example.ui.components.SettingsTabScreen
import com.example.ui.components.StudioLogsBottomSheet
import com.example.ui.components.StudioTabScreen
import com.example.ui.components.SyncPreviewTabScreen
import com.example.ui.components.VideosGalleryTabScreen
import com.example.ui.components.ViralCutStagePreview
import com.example.ui.theme.StudioBackground
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioOnPrimary
import com.example.ui.theme.StudioOnSurface
import com.example.ui.theme.StudioOnSurfaceMuted
import com.example.ui.theme.StudioPrimary
import com.example.ui.theme.StudioSecondary
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.StudioTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudioScreen(
    viewModel: MainViewModel = viewModel()
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val exportState by viewModel.exportState.collectAsStateWithLifecycle()
    val batchQueue by viewModel.batchQueue.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var currentPreviewTimeMs by remember { mutableLongStateOf(0L) }
    var seekRequestMs by remember { mutableStateOf<Long?>(null) }
    var pendingExportAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var pendingRankItemIdForVideo by remember { mutableStateOf<String?>(null) }
    var showLogsSheet by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.snackbarMessage, uiState.canUndoJsonClear) {
        val msg = uiState.snackbarMessage
        if (!msg.isNullOrBlank()) {
            val allowUndo = uiState.canUndoJsonClear
            val result = snackbarHostState.showSnackbar(
                message = msg,
                actionLabel = if (allowUndo) "Undo" else null,
                duration = if (allowUndo) SnackbarDuration.Long else SnackbarDuration.Short
            )
            viewModel.consumeSnackbar()
            if (result == SnackbarResult.ActionPerformed && allowUndo) {
                viewModel.undoClearJson()
            }
        }
    }

    LaunchedEffect(exportState.lastCompletedUri) {
        if (exportState.lastCompletedUri != null) {
            viewModel.refreshGalleryVideos()
        }
    }

    fun takePersistableRead(uri: Uri) {
        try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: SecurityException) {
        }
    }

    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            takePersistableRead(uri)
            viewModel.onVideoPicked(uri)
        }
    }

    val reactorVideoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            takePersistableRead(uri)
            viewModel.onReactorVideoPicked(uri)
        }
    }

    val rankingItemVideoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        val targetId = pendingRankItemIdForVideo
        pendingRankItemIdForVideo = null
        if (uri != null && targetId != null) {
            takePersistableRead(uri)
            viewModel.onRankingItemVideoPicked(targetId, uri)
        }
    }

    val jsonPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.onJsonFilePicked(uri)
        }
    }

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            takePersistableRead(uri)
            viewModel.onReplacementAudioPicked(uri)
        }
    }

    val beatPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            takePersistableRead(uri)
            viewModel.onBeatPicked(uri)
        }
    }

    val vaultFilesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            uris.forEach(::takePersistableRead)
            viewModel.onVaultFilesPicked(uris)
        }
    }

    val vaultFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            takePersistableRead(uri)
            viewModel.onVaultFolderPicked(uri)
        }
    }

    val rankingBgmFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            takePersistableRead(uri)
            viewModel.onRankingBgmFolderPicked(uri)
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        pendingExportAction?.invoke()
        pendingExportAction = null
    }

    fun launchWithNotificationPermission(action: () -> Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                pendingExportAction = action
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        action()
    }

    fun shareExportedUri(uriStr: String) {
        val uri = Uri.parse(uriStr)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Share ViralCut MP4"))
    }

    if (showLogsSheet) {
        StudioLogsBottomSheet(
            onDismiss = { showLogsSheet = false },
            onClearLogs = viewModel::clearActionTraceLogs,
            onNotify = viewModel::showMessage
        )
    }

    Scaffold(
        containerColor = StudioBackground,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = StudioSurface,
                    titleContentColor = StudioOnSurface
                ),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f, fill = false)) {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = uiState.project.sourceVideoLabel ?: "Pick source video",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioOnSurfaceMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Surface(
                            color = StudioSecondary.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, StudioSecondary.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = uiState.project.mode.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioSecondary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showLogsSheet = true },
                        modifier = Modifier.testTag("topbar_logs_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Terminal,
                            contentDescription = "Open action trace logs",
                            tint = StudioSecondary
                        )
                    }
                    IconButton(
                        onClick = { videoPickerLauncher.launch(arrayOf("video/*")) },
                        modifier = Modifier.testTag("topbar_pick_video")
                    ) {
                        Icon(
                            imageVector = Icons.Default.VideoFile,
                            contentDescription = stringResource(R.string.cd_pick_video),
                            tint = StudioTheme.colors.primaryText
                        )
                    }
                    Surface(
                        onClick = { viewModel.selectTab(MainTab.QUEUE_EXPORT) },
                        color = if (exportState.isExporting) StudioSecondary else StudioPrimary,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("topbar_export_pill")
                    ) {
                        Text(
                            text = if (exportState.isExporting) "${exportState.currentProgress}%" else "EXPORT",
                            style = MaterialTheme.typography.labelMedium,
                            color = StudioOnPrimary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar(
                containerColor = StudioSurface,
                modifier = Modifier.navigationBarsPadding()
            ) {
                MainTab.entries.forEach { tab ->
                    val isSelected = uiState.selectedTab == tab
                    val icon = when (tab) {
                        MainTab.STUDIO -> if (isSelected) Icons.Filled.Tune else Icons.Outlined.Tune
                        MainTab.SYNC_PREVIEW -> if (isSelected) Icons.Filled.PlayCircle else Icons.Outlined.PlayCircle
                        MainTab.QUEUE_EXPORT -> if (isSelected) Icons.Filled.MovieCreation else Icons.Outlined.MovieCreation
                        MainTab.VIDEOS -> if (isSelected) Icons.Filled.VideoLibrary else Icons.Outlined.VideoLibrary
                        MainTab.SETTINGS -> if (isSelected) Icons.Filled.Settings else Icons.Outlined.Settings
                    }
                    NavigationBarItem(
                        selected = isSelected,
                        onClick = { viewModel.selectTab(tab) },
                        icon = { Icon(icon, contentDescription = tab.label) },
                        label = {
                            Text(
                                text = tab.label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = StudioOnPrimary,
                            selectedTextColor = StudioTheme.colors.primaryText,
                            indicatorColor = StudioPrimary,
                            unselectedIconColor = StudioOnSurfaceMuted,
                            unselectedTextColor = StudioOnSurfaceMuted
                        ),
                        modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                    )
                }
            }
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val isWide = maxWidth >= 720.dp
            val showStageInCurrentTab = uiState.selectedTab == MainTab.STUDIO || uiState.selectedTab == MainTab.SYNC_PREVIEW

            val tabContent: @Composable (Modifier) -> Unit = { mod ->
                when (uiState.selectedTab) {
                    MainTab.STUDIO -> StudioTabScreen(
                        project = uiState.project,
                        videoInfo = uiState.videoInfo,
                        reactorVideoInfo = uiState.reactorVideoInfo,
                        vaultItems = uiState.vaultItems,
                        brandPresets = uiState.settings.brandPresets,
                        currentPreviewTimeMs = currentPreviewTimeMs,
                        isSynthesizingTts = uiState.isSynthesizingTts,
                        jsonEditorText = uiState.jsonEditorText,
                        jsonFeedback = uiState.jsonFeedback,
                        isJsonError = uiState.isJsonError,
                        jsonWarnings = uiState.jsonWarnings,
                        detectedEpisodesCount = uiState.detectedEpisodesCount,
                        jsonAppliedCounter = uiState.jsonAppliedCounter,
                        onSwitchMode = viewModel::switchMode,
                        onApplyBrandPreset = viewModel::applyBrandPreset,
                        onSaveDraft = viewModel::saveExplicitDraft,
                        onPickVideoClick = { videoPickerLauncher.launch(arrayOf("video/*")) },
                        onPickReactorVideoClick = { reactorVideoPickerLauncher.launch(arrayOf("video/*")) },
                        onPickRankingVideoClick = { itemId ->
                            pendingRankItemIdForVideo = itemId
                            rankingItemVideoPickerLauncher.launch(arrayOf("video/*"))
                        },
                        onPickVaultFilesClick = {
                            vaultFilesLauncher.launch(arrayOf("video/*", "audio/*", "image/*"))
                        },
                        onPickVaultFolderClick = {
                            vaultFolderLauncher.launch(null)
                        },
                        onPickRankingBgmFolderClick = {
                            rankingBgmFolderLauncher.launch(null)
                        },
                        onBindVaultItem = viewModel::bindVaultItemToProject,
                        onRemoveVaultItem = viewModel::removeVaultItem,
                        onClearVaultIndex = viewModel::clearVaultIndex,
                        onAddVaultClipsToRanking = viewModel::addMultipleVaultClipsToRanking,
                        onPickJsonFileClick = { jsonPickerLauncher.launch(arrayOf("application/json", "text/*")) },
                        onPickAudioClick = { audioPickerLauncher.launch(arrayOf("audio/*")) },
                        onClearBgmClick = viewModel::clearBgm,
                        onToggleReplacementAudio = viewModel::toggleReplacementAudio,
                        onUpdateAudioStartMs = viewModel::updateAudioStartMs,
                        onUpdateIntroNarration = viewModel::updateOptionalIntroNarration,
                        onSynthesizeIntroTts = viewModel::synthesizeRhymeIntroTts,
                        onUpdateClipRange = viewModel::updateClipRange,
                        onUpdateHeader = viewModel::updateHeader,
                        onUpdateCardTheme = viewModel::updateCardTheme,
                        onUpdateSplitRatio = viewModel::updateSplitRatio,
                        onUpdateFontScale = viewModel::updateFontScale,
                        onUpdateShowUnderline = viewModel::updateShowActiveUnderline,
                        onUpdateFraming = viewModel::updateFraming,
                        onResetFraming = viewModel::resetFraming,
                        onApplyFramingPreset = viewModel::applyFramingPreset,
                        onUpdateRhymeVisualSettings = viewModel::updateRhymeVisualSettings,
                        onApplyRhymeChannelPreset = viewModel::applyRhymeChannelPreset,
                        onPickBeatClick = { beatPickerLauncher.launch(arrayOf("audio/*")) },
                        onClearBeatClick = viewModel::clearBeat,
                        onUpdateBeatConfig = { bpm, speed, offsetMs, vol, duck ->
                            viewModel.updateBeatConfig(
                                beatBpm = bpm ?: uiState.project.beatBpm,
                                beatSpeed = speed ?: uiState.project.beatSpeed,
                                beatOffsetMs = offsetMs ?: uiState.project.beatOffsetMs,
                                beatVolume = vol ?: uiState.project.beatVolume,
                                beatDucking = duck ?: uiState.project.beatDucking
                            )
                        },
                        onUpdateRhymeVisualFx = viewModel::updateRhymeVisualFx,
                        onUpdateBrandHandle = viewModel::saveBrandHandleSettings,
                        onUpdateRecapConfig = viewModel::updateRecapConfig,
                        onUpdateRankingConfig = { title, wm, order, commStyle, style, totalSlots, l1, l2, flashMs, centerPop, bgmVol, sfxVol ->
                            viewModel.updateRankingConfig(
                                title = title,
                                watermark = wm,
                                order = order,
                                commentaryStyle = commStyle,
                                style = style,
                                totalSlots = totalSlots,
                                titleLine1 = l1,
                                titleLine2 = l2,
                                flashMs = flashMs,
                                centerPopIntro = centerPop,
                                bgmVolume = bgmVol,
                                sfxVolume = sfxVol
                            )
                        },
                        onUpdateRankingFlashSfx = { sfx, vol ->
                            viewModel.updateRankingConfig(flashSfx = sfx, flashSfxVolume = vol)
                        },
                        onToggleRankingSfxCutOnTransition = viewModel::toggleRankingSfxCutOnTransition,
                        onToggleRankingCommentaryCaptions = viewModel::toggleRankingCommentaryCaptions,
                        onUpdateRankingHostConfig = viewModel::updateRankingHostConfig,
                        onUpdateRankingOverdriveConfig = viewModel::updateRankingOverdriveConfig,
                        onToggleHeavyEditOverdriveAll = viewModel::toggleHeavyEditOverdriveAll,
                        onUpdateRankingHygieneConfig = viewModel::updateRankingHygieneConfig,
                        onUpdateRankingV36Config = { fs, emptySlots, cleanMinimal, vibe ->
                            viewModel.updateRankingV36Config(
                                flashStyle = fs,
                                showEmptyRankSlots = emptySlots,
                                cleanMinimalFrame = cleanMinimal,
                                bgmVibe = vibe
                            )
                        },
                        onUpdateKineticBottomCaptions = { enabled ->
                            viewModel.updateRankingV36Config(
                                kineticBottomCaptions = enabled,
                                clearKineticBottomCaptionsToAuto = (enabled == null)
                            )
                        },
                        onUpdateRankingBrandWatermark = viewModel::updateRankingBrandWatermark,
                        onToggleRankingAutoVaultBgm = viewModel::toggleRankingAutoVaultBgm,
                        onUpdateRankingItemFocusCallout = viewModel::updateRankingItemFocusCallout,
                        focusCalloutPickingItemId = uiState.focusCalloutPickingItemId,
                        onStartPickFocusCallout = viewModel::startPickingFocusCallout,
                        onUpdateRankingItemV36 = viewModel::updateRankingItemV36,
                        onUpdateRankingItemV37 = viewModel::updateRankingItemV37,
                        onUpdateRankingV38Config = viewModel::updateRankingV38Config,
                        onUpdateRankingItemV38 = viewModel::updateRankingItemV38,
                        regeneratingMemeKeys = uiState.regeneratingMemeKeys,
                        onRegenerateRankingItemMeme = viewModel::regenerateRankingItemMeme,
                        preflightWarnings = uiState.rankingPreflightWarnings,
                        onPrefetchRankingMemes = viewModel::prefetchActiveRankingMemes,
                        onToggleRankingItemFlipH = viewModel::toggleRankingItemFlipH,
                        onAddRankingItem = viewModel::addRankingItem,
                        onRemoveRankingItem = viewModel::removeRankingItem,
                        onUpdateRankingItem = { id, rank, label, start, end, vol, zoom, offY, comm ->
                            viewModel.updateRankingItem(id, rank, label, start, end, vol, zoom, offY, comm)
                        },
                        onUpdateRankingItemExtras = viewModel::updateRankingItemExtras,
                        onUpdateRankingItemSfxEvents = viewModel::updateRankingItemSfxEvents,
                        onUpdateRankingItemCreatorFx = viewModel::updateRankingItemCreatorFx,
                        onUpdateReactionConfig = viewModel::updateReactionConfig,
                        onUpdateReactionTiming = viewModel::updateReactionTiming,
                        onUpdateReactionAudioAndFraming = viewModel::updateReactionAudioAndFraming,
                        onJsonTextChanged = viewModel::updateJsonEditorText,
                        onClearJsonClick = viewModel::clearJsonWithUndo,
                        onImportJsonClick = { viewModel.importJson() },
                        onLoadSampleForMode = viewModel::loadSampleForActiveMode,
                        onApplyPreset = viewModel::applyPreset,
                        onAddCurrentToBatch = viewModel::addCurrentToBatchQueue,
                        onAddAllEpisodesToBatch = viewModel::addAllDetectedEpisodesToBatchQueue,
                        onNotify = viewModel::showMessage,
                        modifier = mod
                    )
                    MainTab.SYNC_PREVIEW -> SyncPreviewTabScreen(
                        project = uiState.project,
                        activePageIndex = uiState.activePageIndex,
                        selectedGroupIndex = uiState.selectedGroupIndex,
                        tapSyncMode = uiState.tapSyncMode,
                        tapBarCursor = uiState.tapBarCursor,
                        tapSyllableLineCursor = uiState.tapSyllableLineCursor,
                        tapSyllableTagCursor = uiState.tapSyllableTagCursor,
                        currentPreviewTimeMs = currentPreviewTimeMs,
                        isSynthesizingTts = uiState.isSynthesizingTts,
                        ttsStatusMessage = uiState.ttsStatusMessage,
                        onSelectPage = viewModel::selectPage,
                        onSelectRhymeGroup = viewModel::selectRhymeGroup,
                        onSetTapSyncMode = viewModel::setTapSyncMode,
                        onTapStamp = viewModel::onTapStamp,
                        onResetTapCursors = viewModel::resetTapSyncCursors,
                        onNudgeLineMs = viewModel::nudgeLineTimestamp,
                        onShiftPageMs = viewModel::shiftPageTimestamps,
                        onNudgePageWithinBounds = viewModel::nudgeActivePageWithinBounds,
                        onResetActivePage = viewModel::resetActivePage,
                        onTrimRhymeClipTail = viewModel::trimRhymeClipTail,
                        onNotify = viewModel::showMessage,
                        onUpdateLine = viewModel::updateLine,
                        onAddLine = viewModel::addLine,
                        onRemoveLine = viewModel::removeLine,
                        onAddPage = viewModel::addPage,
                        onSeekPreviewToMs = { ms -> seekRequestMs = ms },
                        onPickBeatClick = { beatPickerLauncher.launch(arrayOf("audio/*")) },
                        onClearBeatClick = viewModel::clearBeat,
                        onSelectBeatSynthPreset = viewModel::selectBeatSynthPreset,
                        onUpdateBeatConfig = { bpm, speed, offsetMs, vol, duck ->
                            viewModel.updateBeatConfig(
                                beatBpm = bpm ?: uiState.project.beatBpm,
                                beatSpeed = speed ?: uiState.project.beatSpeed,
                                beatOffsetMs = offsetMs ?: uiState.project.beatOffsetMs,
                                beatVolume = vol ?: uiState.project.beatVolume,
                                beatDucking = duck ?: uiState.project.beatDucking
                            )
                        },
                        onNudgeBeatOffsetMs = viewModel::nudgeBeatOffsetMs,
                        onAddBeatBreakAt = { sec -> viewModel.addBeatBreakAt(sec) },
                        onUpdateBeatBreak = viewModel::updateBeatBreak,
                        onRemoveBeatBreak = viewModel::removeBeatBreak,
                        rhymeWaveformPeaks = uiState.rhymeWaveformPeaks,
                        rhymePreflightWarnings = uiState.rhymePreflightWarnings,
                        canUndoRhymeEdit = uiState.canUndoRhymeEdit,
                        canRedoRhymeEdit = uiState.canRedoRhymeEdit,
                        isAuditioningBeat = uiState.isAuditioningBeat,
                        onUndoRhymeEdit = viewModel::undoRhymeEdit,
                        onRedoRhymeEdit = viewModel::redoRhymeEdit,
                        onSnapPillTimestamp = viewModel::snapRhymePillTimestamp,
                        onUpdateRhymeAudioMix = viewModel::updateRhymeAudioMix,
                        onSelectBeatDrumSample = viewModel::selectBeatDrumSample,
                        onAuditionBeatSolo = viewModel::auditionBeatSolo,
                        onGenerateRecapVoices = viewModel::generateRecapVoices,
                        onUpdateRecapScene = { id, start, end, zoom, mirror, narr ->
                            viewModel.updateRecapScene(id, start, end, zoom, mirror, narr)
                        },
                        onUpdateRecapSceneSfx = viewModel::updateRecapSceneSfx,
                        onAddRecapScene = viewModel::addRecapScene,
                        onRemoveRecapScene = viewModel::removeRecapScene,
                        onPlayTtsFile = viewModel::playTtsFile,
                        vaultItems = uiState.vaultItems,
                        onGenerateRankingVoices = viewModel::generateRankingVoices,
                        onUpdateRankingItem = { id, rank, label, start, end, vol, zoom, offY, comm ->
                            viewModel.updateRankingItem(id, rank, label, start, end, vol, zoom, offY, comm)
                        },
                        onUpdateRankingItemExtras = viewModel::updateRankingItemExtras,
                        onUpdateRankingItemSfxEvents = viewModel::updateRankingItemSfxEvents,
                        onUpdateRankingItemCreatorFx = viewModel::updateRankingItemCreatorFx,
                        onToggleRankingCommentaryCaptions = viewModel::toggleRankingCommentaryCaptions,
                        onUpdateRankingHostConfig = viewModel::updateRankingHostConfig,
                        onUpdateRankingOverdriveConfig = viewModel::updateRankingOverdriveConfig,
                        onToggleHeavyEditOverdriveAll = viewModel::toggleHeavyEditOverdriveAll,
                        onUpdateRankingHygieneConfig = viewModel::updateRankingHygieneConfig,
                        onUpdateRankingV36Config = { fs, emptySlots, cleanMinimal, vibe ->
                            viewModel.updateRankingV36Config(
                                flashStyle = fs,
                                showEmptyRankSlots = emptySlots,
                                cleanMinimalFrame = cleanMinimal,
                                bgmVibe = vibe
                            )
                        },
                        onUpdateKineticBottomCaptions = { enabled ->
                            viewModel.updateRankingV36Config(
                                kineticBottomCaptions = enabled,
                                clearKineticBottomCaptionsToAuto = (enabled == null)
                            )
                        },
                        onUpdateRankingItemV36 = viewModel::updateRankingItemV36,
                        onUpdateRankingItemFocusCallout = viewModel::updateRankingItemFocusCallout,
                        focusCalloutPickingItemId = uiState.focusCalloutPickingItemId,
                        onStartPickFocusCallout = viewModel::startPickingFocusCallout,
                        onUpdateRankingItemV37 = viewModel::updateRankingItemV37,
                        onUpdateRankingV38Config = viewModel::updateRankingV38Config,
                        onUpdateRankingItemV38 = viewModel::updateRankingItemV38,
                        regeneratingMemeKeys = uiState.regeneratingMemeKeys,
                        onRegenerateRankingItemMeme = viewModel::regenerateRankingItemMeme,
                        onPrefetchRankingMemes = viewModel::prefetchActiveRankingMemes,
                        onToggleRankingItemFlipH = viewModel::toggleRankingItemFlipH,
                        onNudgeReactorStartMs = viewModel::nudgeReactorStartMs,
                        onUpdateReactionAudioAndFraming = viewModel::updateReactionAudioAndFraming,
                        modifier = mod
                    )
                    MainTab.QUEUE_EXPORT -> QueueExportTabScreen(
                        project = uiState.project,
                        batchQueue = batchQueue,
                        bitrate = uiState.bitrate,
                        frameRate = uiState.frameRate,
                        exportSrtEnabled = uiState.settings.exportSrtEnabled,
                        stripExportMetadata = uiState.settings.stripExportMetadata,
                        exportState = exportState,
                        onSelectBitrate = viewModel::updateBitrate,
                        onSelectFrameRate = viewModel::updateFrameRate,
                        onToggleExportSrt = viewModel::toggleExportSrt,
                        onToggleStripExportMetadata = viewModel::toggleStripExportMetadata,
                        onAddCurrentToBatch = viewModel::addCurrentToBatchQueue,
                        onLoadQueueItem = { item ->
                            viewModel.loadQueueItemIntoStudio(item)
                            viewModel.selectTab(MainTab.SYNC_PREVIEW)
                        },
                        onRemoveQueueItem = viewModel::removeQueueItem,
                        onClearCompletedQueue = viewModel::clearCompletedQueueItems,
                        onExportNowClick = {
                            launchWithNotificationPermission { viewModel.startSingleExport() }
                        },
                        onExportQueueClick = {
                            launchWithNotificationPermission { viewModel.startBatchExport() }
                        },
                        onCancelExportClick = viewModel::cancelExport,
                        onShareExportedUri = ::shareExportedUri,
                        onClearDiagnosticLog = viewModel::clearDiagnosticLog,
                        onNotify = viewModel::showMessage,
                        preflightWarnings = uiState.rankingPreflightWarnings,
                        modifier = mod
                    )
                    MainTab.VIDEOS -> VideosGalleryTabScreen(
                        videos = uiState.exportedVideos,
                        isLoading = uiState.isLoadingVideos,
                        onRefreshClick = viewModel::refreshGalleryVideos,
                        onShareVideo = { shareExportedUri(it.uri) },
                        onDeleteVideo = viewModel::deleteGalleryVideo,
                        modifier = mod
                    )
                    MainTab.SETTINGS -> SettingsTabScreen(
                        settings = uiState.settings,
                        bitrate = uiState.bitrate,
                        frameRate = uiState.frameRate,
                        isTestingVoice = uiState.isTestingVoice,
                        ttsCacheStats = uiState.ttsCacheStats,
                        sfxCacheStats = uiState.sfxCacheStats,
                        isTestingCloudflare = uiState.isTestingCloudflare,
                        cloudflareStatusMessage = uiState.cloudflareStatusMessage,
                        cloudflareStatusSuccess = uiState.cloudflareStatusSuccess,
                        aiMemeCacheStats = uiState.aiMemeCacheStats,
                        onSelectThemeMode = viewModel::updateThemeMode,
                        onSaveElevenLabs = viewModel::saveElevenLabsSettings,
                        onTestVoice = viewModel::testElevenLabsVoice,
                        onSaveFreesoundApiKey = viewModel::saveFreesoundApiKey,
                        onClearSfxCache = viewModel::clearSfxCache,
                        onSaveCloudflare = viewModel::saveCloudflareCredentials,
                        onTestCloudflare = viewModel::testCloudflareConnection,
                        onClearAiMemeCache = viewModel::clearAiMemeCache,
                        onSaveBrandPreset = viewModel::saveBrandPreset,
                        onApplyBrandPreset = viewModel::applyBrandPreset,
                        onDeleteBrandPreset = viewModel::deleteBrandPreset,
                        onSelectBitrate = viewModel::updateBitrate,
                        onSelectFrameRate = viewModel::updateFrameRate,
                        onToggleStripExportMetadata = viewModel::toggleStripExportMetadata,
                        onClearTtsCache = viewModel::clearTtsCache,
                        onSaveBrandHandle = viewModel::saveBrandHandleSettings,
                        modifier = mod
                    )
                }
            }

            if (isWide) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ViralCutStagePreview(
                        project = uiState.project,
                        playbackSpeed = uiState.playbackSpeed,
                        seekRequestMs = seekRequestMs,
                        onSeekRequestHandled = { seekRequestMs = null },
                        onPositionChanged = { currentPreviewTimeMs = it },
                        onSpeedChanged = viewModel::setPlaybackSpeed,
                        onPickVideoClick = { videoPickerLauncher.launch(arrayOf("video/*")) },
                        vaultItems = uiState.vaultItems,
                        freesoundApiKey = uiState.settings.freesoundApiKey,
                        showSpeedSelector = true,
                        safeZonePlatform = uiState.safeZonePlatform,
                        onSafeZoneChanged = viewModel::setSafeZonePlatform,
                        focusCalloutPickingItemId = uiState.focusCalloutPickingItemId,
                        onPickFocusCalloutPoint = viewModel::pickFocusCalloutPoint,
                        onCancelPickingFocusCallout = viewModel::cancelPickingFocusCallout,
                        modifier = Modifier
                            .weight(0.42f)
                            .fillMaxHeight()
                    )
                    Surface(
                        color = StudioSurfaceElevated,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, StudioBorder),
                        modifier = Modifier
                            .weight(0.58f)
                            .fillMaxHeight()
                    ) {
                        tabContent(Modifier.fillMaxSize())
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (showStageInCurrentTab) {
                        ViralCutStagePreview(
                            project = uiState.project,
                            playbackSpeed = uiState.playbackSpeed,
                            seekRequestMs = seekRequestMs,
                            onSeekRequestHandled = { seekRequestMs = null },
                            onPositionChanged = { currentPreviewTimeMs = it },
                            onSpeedChanged = viewModel::setPlaybackSpeed,
                            onPickVideoClick = { videoPickerLauncher.launch(arrayOf("video/*")) },
                            vaultItems = uiState.vaultItems,
                            freesoundApiKey = uiState.settings.freesoundApiKey,
                            showSpeedSelector = uiState.selectedTab == MainTab.SYNC_PREVIEW,
                            safeZonePlatform = uiState.safeZonePlatform,
                            onSafeZoneChanged = viewModel::setSafeZonePlatform,
                            focusCalloutPickingItemId = uiState.focusCalloutPickingItemId,
                            onPickFocusCalloutPoint = viewModel::pickFocusCalloutPoint,
                            onCancelPickingFocusCallout = viewModel::cancelPickingFocusCallout,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(if (uiState.selectedTab == MainTab.SYNC_PREVIEW) 0.50f else 0.42f)
                        )
                    }
                    Surface(
                        color = StudioSurfaceElevated,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, StudioBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(if (showStageInCurrentTab) (if (uiState.selectedTab == MainTab.SYNC_PREVIEW) 0.50f else 0.58f) else 1f)
                    ) {
                        tabContent(Modifier.fillMaxSize())
                    }
                }
            }
        }
    }
}
