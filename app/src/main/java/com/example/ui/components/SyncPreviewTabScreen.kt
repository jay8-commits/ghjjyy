package com.example.ui.components

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Redo
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.FreesoundSfxRepository
import com.example.media.MediaVaultItem
import com.example.media.MediaVaultRepository
import com.example.media.VaultMediaType
import com.example.model.BeatBreak
import com.example.model.BeatPunch
import com.example.model.BeatSynthPreset
import com.example.model.InstrumentVoice
import com.example.model.ProjectMode
import com.example.model.RankingBgmVibe
import com.example.model.RankingFlashStyle
import com.example.model.RankingFocusCallout
import com.example.model.RankingImpactFx
import com.example.model.RankingItem
import com.example.model.RankingMemeOverlay
import com.example.model.RankingPostClipMeme
import com.example.model.RankingSfxEvent
import com.example.model.RecapScene
import com.example.model.RhymeLine
import com.example.model.RhymeProject
import com.example.model.TapSyncMode
import com.example.model.TimeRangeSec
import com.example.parser.ColorSpanTextParser
import com.example.parser.RhymeJsonParser
import com.example.parser.RhymeTextParser
import com.example.render.HostArchetype
import com.example.render.HostStage
import com.example.render.HostTheme
import com.example.render.RankingTimelineHelper
import com.example.render.ViewportTexture
import com.example.ui.theme.RhymeColors
import com.example.ui.theme.StudioBackground
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioError
import com.example.ui.theme.StudioOnPrimary
import com.example.ui.theme.StudioOnSurface
import com.example.ui.theme.StudioOnSurfaceMuted
import com.example.ui.theme.StudioPrimary
import com.example.ui.theme.StudioSecondary
import com.example.ui.theme.StudioSuccess
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.StudioTheme
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SyncPreviewTabScreen(
    project: RhymeProject,
    activePageIndex: Int,
    selectedGroupIndex: Int,
    tapSyncMode: TapSyncMode,
    tapBarCursor: Int,
    tapSyllableLineCursor: Int,
    tapSyllableTagCursor: Int,
    currentPreviewTimeMs: Long,
    isSynthesizingTts: Boolean,
    ttsStatusMessage: String?,
    onSelectPage: (Int) -> Unit,
    onSelectRhymeGroup: (Int) -> Unit,
    onSetTapSyncMode: (TapSyncMode) -> Unit,
    onTapStamp: (Long) -> Unit,
    onResetTapCursors: () -> Unit,
    onNudgeLineMs: (Int, String, Long) -> Unit,
    onShiftPageMs: (Int, Long) -> Unit,
    onNudgePageWithinBounds: (Int, Long) -> Unit = { _, _ -> },
    onResetActivePage: (Int) -> Unit = {},
    onTrimRhymeClipTail: (Long) -> Unit = {},
    onNotify: (String) -> Unit = {},
    onUpdateLine: (Int, String, String, Double, Double) -> Unit,
    onAddLine: (Int) -> Unit,
    onRemoveLine: (Int, String) -> Unit,
    onAddPage: () -> Unit,
    onSeekPreviewToMs: (Long) -> Unit,
    // Rhyme Check Beat Sync
    onPickBeatClick: () -> Unit,
    onClearBeatClick: () -> Unit,
    onSelectBeatSynthPreset: (BeatSynthPreset?) -> Unit,
    onUpdateBeatConfig: (Float?, Float?, Long?, Float?, Boolean?) -> Unit,
    onNudgeBeatOffsetMs: (Long) -> Unit,
    onAddBeatBreakAt: (Double) -> Unit,
    onUpdateBeatBreak: (String, Double, Double, Double, String, String) -> Unit,
    onRemoveBeatBreak: (String) -> Unit,
    rhymeWaveformPeaks: List<Float> = emptyList(),
    rhymePreflightWarnings: List<String> = emptyList(),
    canUndoRhymeEdit: Boolean = false,
    canRedoRhymeEdit: Boolean = false,
    isAuditioningBeat: Boolean = false,
    onUndoRhymeEdit: () -> Unit = {},
    onRedoRhymeEdit: () -> Unit = {},
    onSnapPillTimestamp: (Int, Int, Int, Double) -> Unit = { _, _, _, _ -> },
    onUpdateRhymeAudioMix: (Float?, Float?, Float?, Float?, Boolean?, Boolean?, BeatPunch?, InstrumentVoice?, Boolean?) -> Unit = { _, _, _, _, _, _, _, _, _ -> },
    onSelectBeatDrumSample: (String, String) -> Unit = { _, _ -> },
    onAuditionBeatSolo: () -> Unit = {},
    // Movie Recap
    onGenerateRecapVoices: (String?) -> Unit,
    onUpdateRecapScene: (String, Long, Long, Float, Boolean, String) -> Unit,
    onUpdateRecapSceneSfx: (String, String?, Float) -> Unit,
    onAddRecapScene: () -> Unit,
    onRemoveRecapScene: (String) -> Unit,
    onPlayTtsFile: (String) -> Unit,
    // Ranking
    vaultItems: List<MediaVaultItem> = emptyList(),
    onGenerateRankingVoices: () -> Unit,
    onUpdateRankingItem: (String, Int, String, Long, Long, Float, Float, Float, String) -> Unit,
    onUpdateRankingItemExtras: (String, Int, String, String?, Float) -> Unit,
    onUpdateRankingItemSfxEvents: (String, List<RankingSfxEvent>) -> Unit,
    onUpdateRankingItemCreatorFx: (String, RankingImpactFx, List<TimeRangeSec>) -> Unit,
    onToggleRankingCommentaryCaptions: (Boolean) -> Unit,
    onUpdateRankingHostConfig: (Boolean?, HostArchetype?, HostTheme?, Boolean, HostStage?, Boolean, Boolean?) -> Unit,
    onUpdateRankingOverdriveConfig: (Boolean?, Boolean?, Boolean?, Boolean?, ViewportTexture?, Boolean?) -> Unit,
    onToggleHeavyEditOverdriveAll: (Boolean) -> Unit,
    onUpdateRankingHygieneConfig: (Float?, Boolean?, Float?, Boolean?, Boolean?) -> Unit,
    onUpdateRankingV36Config: (RankingFlashStyle?, Boolean?, Boolean?, RankingBgmVibe?) -> Unit,
    onUpdateKineticBottomCaptions: (Boolean?) -> Unit = {},
    onUpdateRankingItemV36: (String, Boolean?, Int?, String?, String?, String?, Float?, Boolean?, Float?, String?, List<RankingMemeOverlay>?) -> Unit,
    onUpdateRankingItemFocusCallout: (String, RankingFocusCallout?) -> Unit = { _, _ -> },
    focusCalloutPickingItemId: String? = null,
    onStartPickFocusCallout: (String) -> Unit = {},
    onUpdateRankingItemV37: (String, Boolean?, RankingPostClipMeme?, Boolean) -> Unit = { _, _, _, _ -> },
    onUpdateRankingV38Config: (Float?, Boolean?, Boolean?) -> Unit = { _, _, _ -> },
    onUpdateRankingItemV38: (String, Float?, Float?, Float?, Boolean?, Boolean) -> Unit = { _, _, _, _, _, _ -> },
    regeneratingMemeKeys: Set<String> = emptySet(),
    onRegenerateRankingItemMeme: (String, Int) -> Unit = { _, _ -> },
    onPrefetchRankingMemes: () -> Unit,
    onToggleRankingItemFlipH: (String) -> Unit,
    // Reaction
    onNudgeReactorStartMs: (Long) -> Unit,
    onUpdateReactionAudioAndFraming: (Float, Float, Float, Float, Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    when (project.mode) {
        ProjectMode.RHYME_CHECK -> RhymeCheckSyncContent(
            project = project,
            activePageIndex = activePageIndex,
            selectedGroupIndex = selectedGroupIndex,
            tapSyncMode = tapSyncMode,
            tapBarCursor = tapBarCursor,
            tapSyllableLineCursor = tapSyllableLineCursor,
            tapSyllableTagCursor = tapSyllableTagCursor,
            currentPreviewTimeMs = currentPreviewTimeMs,
            vaultItems = vaultItems,
            rhymeWaveformPeaks = rhymeWaveformPeaks,
            rhymePreflightWarnings = rhymePreflightWarnings,
            canUndoRhymeEdit = canUndoRhymeEdit,
            canRedoRhymeEdit = canRedoRhymeEdit,
            isAuditioningBeat = isAuditioningBeat,
            onSelectPage = onSelectPage,
            onSelectRhymeGroup = onSelectRhymeGroup,
            onSetTapSyncMode = onSetTapSyncMode,
            onTapStamp = onTapStamp,
            onResetTapCursors = onResetTapCursors,
            onUndoRhymeEdit = onUndoRhymeEdit,
            onRedoRhymeEdit = onRedoRhymeEdit,
            onSnapPillTimestamp = onSnapPillTimestamp,
            onNudgeLineMs = onNudgeLineMs,
            onShiftPageMs = onShiftPageMs,
            onNudgePageWithinBounds = onNudgePageWithinBounds,
            onResetActivePage = onResetActivePage,
            onTrimRhymeClipTail = onTrimRhymeClipTail,
            onNotify = onNotify,
            onUpdateLine = onUpdateLine,
            onAddLine = onAddLine,
            onRemoveLine = onRemoveLine,
            onAddPage = onAddPage,
            onSeekPreviewToMs = onSeekPreviewToMs,
            onPickBeatClick = onPickBeatClick,
            onClearBeatClick = onClearBeatClick,
            onSelectBeatSynthPreset = onSelectBeatSynthPreset,
            onUpdateBeatConfig = onUpdateBeatConfig,
            onUpdateRhymeAudioMix = onUpdateRhymeAudioMix,
            onSelectBeatDrumSample = onSelectBeatDrumSample,
            onAuditionBeatSolo = onAuditionBeatSolo,
            onNudgeBeatOffsetMs = onNudgeBeatOffsetMs,
            onAddBeatBreakAt = onAddBeatBreakAt,
            onUpdateBeatBreak = onUpdateBeatBreak,
            onRemoveBeatBreak = onRemoveBeatBreak,
            modifier = modifier
        )
        ProjectMode.MOVIE_RECAP -> MovieRecapSyncContent(
            project = project,
            isSynthesizingTts = isSynthesizingTts,
            ttsStatusMessage = ttsStatusMessage,
            onGenerateAllVoices = { onGenerateRecapVoices(null) },
            onGenerateSceneVoice = { sceneId -> onGenerateRecapVoices(sceneId) },
            onUpdateRecapScene = onUpdateRecapScene,
            onUpdateRecapSceneSfx = onUpdateRecapSceneSfx,
            onAddRecapScene = onAddRecapScene,
            onRemoveRecapScene = onRemoveRecapScene,
            onPlayTtsFile = onPlayTtsFile,
            onSeekPreviewToMs = onSeekPreviewToMs,
            modifier = modifier
        )
        ProjectMode.RANKING -> RankingSyncContent(
            project = project,
            vaultItems = vaultItems,
            isSynthesizingTts = isSynthesizingTts,
            ttsStatusMessage = ttsStatusMessage,
            onGenerateRankingVoices = onGenerateRankingVoices,
            onUpdateRankingItem = onUpdateRankingItem,
            onUpdateRankingItemExtras = onUpdateRankingItemExtras,
            onUpdateRankingItemSfxEvents = onUpdateRankingItemSfxEvents,
            onUpdateRankingItemCreatorFx = onUpdateRankingItemCreatorFx,
            onToggleRankingCommentaryCaptions = onToggleRankingCommentaryCaptions,
            onUpdateRankingHostConfig = onUpdateRankingHostConfig,
            onUpdateRankingOverdriveConfig = onUpdateRankingOverdriveConfig,
            onToggleHeavyEditOverdriveAll = onToggleHeavyEditOverdriveAll,
            onUpdateRankingHygieneConfig = onUpdateRankingHygieneConfig,
            onUpdateRankingV36Config = onUpdateRankingV36Config,
            onUpdateKineticBottomCaptions = onUpdateKineticBottomCaptions,
            onUpdateRankingItemV36 = onUpdateRankingItemV36,
            onUpdateRankingItemFocusCallout = onUpdateRankingItemFocusCallout,
            focusCalloutPickingItemId = focusCalloutPickingItemId,
            onStartPickFocusCallout = onStartPickFocusCallout,
            onUpdateRankingItemV37 = onUpdateRankingItemV37,
            onUpdateRankingV38Config = onUpdateRankingV38Config,
            onUpdateRankingItemV38 = onUpdateRankingItemV38,
            regeneratingMemeKeys = regeneratingMemeKeys,
            onRegenerateRankingItemMeme = onRegenerateRankingItemMeme,
            onPrefetchRankingMemes = onPrefetchRankingMemes,
            onToggleRankingItemFlipH = onToggleRankingItemFlipH,
            onPlayTtsFile = onPlayTtsFile,
            onSeekPreviewToMs = onSeekPreviewToMs,
            modifier = modifier
        )
        ProjectMode.REACTION -> ReactionSyncContent(
            project = project,
            onNudgeReactorStartMs = onNudgeReactorStartMs,
            onUpdateReactionAudioAndFraming = onUpdateReactionAudioAndFraming,
            modifier = modifier
        )
    }
}

@Composable
private fun MovieRecapSyncContent(
    project: RhymeProject,
    isSynthesizingTts: Boolean,
    ttsStatusMessage: String?,
    onGenerateAllVoices: () -> Unit,
    onGenerateSceneVoice: (String) -> Unit,
    onUpdateRecapScene: (String, Long, Long, Float, Boolean, String) -> Unit,
    onUpdateRecapSceneSfx: (String, String?, Float) -> Unit,
    onAddRecapScene: () -> Unit,
    onRemoveRecapScene: (String) -> Unit,
    onPlayTtsFile: (String) -> Unit,
    onSeekPreviewToMs: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = StudioSurface),
                border = BorderStroke(1.dp, StudioBorder),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("ElevenLabs Recap Voice Studio", style = MaterialTheme.typography.titleSmall, color = StudioOnSurface)
                    Text(
                        text = "Generates cached WAV/MP3 narration per scene & auto-fits video cuts (${project.recapFitMode.label}).",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioOnSurfaceMuted
                    )
                    Button(
                        onClick = onGenerateAllVoices,
                        enabled = !isSynthesizingTts,
                        colors = ButtonDefaults.buttonColors(containerColor = StudioPrimary, contentColor = StudioOnPrimary),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("generate_recap_voices_btn")
                    ) {
                        if (isSynthesizingTts) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = StudioOnPrimary)
                        } else {
                            Icon(Icons.Default.GraphicEq, contentDescription = null, modifier = Modifier.size(20.dp))
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(ttsStatusMessage ?: "Generate Voices (ElevenLabs)")
                    }
                }
            }
        }

        var cursorMs = 0L
        val sceneOffsets = project.scenes.map { sc ->
            val startAt = cursorMs
            cursorMs += sc.activeDurationMs
            startAt
        }

        itemsIndexed(project.scenes, key = { _, sc -> sc.id }) { idx, scene ->
            RecapSceneEditorCard(
                scene = scene,
                timelineStartMs = sceneOffsets.getOrElse(idx) { 0L },
                isSynthesizing = isSynthesizingTts,
                onGenerateVoice = { onGenerateSceneVoice(scene.id) },
                onPlayTts = { scene.ttsAudioPath?.let(onPlayTtsFile) },
                onSeekToScene = { onSeekPreviewToMs(sceneOffsets.getOrElse(idx) { 0L }) },
                onUpdateScene = { s, e, z, m, nar -> onUpdateRecapScene(scene.id, s, e, z, m, nar) },
                onUpdateSceneSfx = { cue, offset -> onUpdateRecapSceneSfx(scene.id, cue, offset) },
                onRemoveScene = { onRemoveRecapScene(scene.id) }
            )
        }

        item {
            OutlinedButton(
                onClick = onAddRecapScene,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("add_recap_scene_btn")
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Add Recap Scene", maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
private fun RecapSceneEditorCard(
    scene: RecapScene,
    timelineStartMs: Long,
    isSynthesizing: Boolean,
    onGenerateVoice: () -> Unit,
    onPlayTts: () -> Unit,
    onSeekToScene: () -> Unit,
    onUpdateScene: (Long, Long, Float, Boolean, String) -> Unit,
    onUpdateSceneSfx: (String?, Float) -> Unit,
    onRemoveScene: () -> Unit
) {
    var startTxt by remember(scene.id, scene.clipStartMs) { mutableStateOf(RhymeJsonParser.formatMsToTimestamp(scene.clipStartMs)) }
    var endTxt by remember(scene.id, scene.clipEndMs) { mutableStateOf(RhymeJsonParser.formatMsToTimestamp(scene.clipEndMs)) }
    var sfxOffsetTxt by remember(scene.id, scene.sfxOffsetSec) { mutableStateOf(String.format(Locale.US, "%.2f", scene.sfxOffsetSec)) }

    Card(
        colors = CardDefaults.cardColors(containerColor = StudioSurface),
        border = BorderStroke(1.dp, if (scene.exceedsMonetizationThreshold) StudioError else StudioBorder),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Scene #${scene.sceneId} · Active ${String.format(Locale.US, "%.1fs", scene.activeDurationMs / 1000.0)}",
                        style = MaterialTheme.typography.labelLarge,
                        color = StudioPrimary
                    )
                    Text(
                        text = if (scene.ttsDurationMs > 0L) {
                            "TTS ${String.format(Locale.US, "%.1fs", scene.ttsDurationMs / 1000.0)} · Speed ${String.format(Locale.US, "%.2f×", scene.playbackSpeed)}"
                        } else {
                            "TTS not generated yet (starts @ ${RhymeJsonParser.formatMsToTimestamp(timelineStartMs)})"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (scene.ttsDurationMs > 0L) StudioSuccess else StudioOnSurfaceMuted
                    )
                }
                IconButton(onClick = onSeekToScene) {
                    Icon(Icons.Default.PlayArrow, contentDescription = "Seek to scene", tint = StudioSecondary)
                }
                if (scene.ttsAudioPath != null) {
                    IconButton(onClick = onPlayTts) {
                        Icon(Icons.Default.VolumeUp, contentDescription = "Play TTS voice", tint = StudioPrimary)
                    }
                }
                IconButton(onClick = onRemoveScene) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "Remove scene", tint = StudioOnSurfaceMuted)
                }
            }

            if (scene.exceedsMonetizationThreshold) {
                Surface(color = Color(0x33EF4444), shape = RoundedCornerShape(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.WarningAmber, contentDescription = null, tint = StudioError, modifier = Modifier.size(16.dp))
                        Text(
                            text = "Scene > 6.0s continuous clip — split narration for safer Fair Use pacing.",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioError
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = startTxt,
                    onValueChange = {
                        startTxt = it
                        RhymeJsonParser.parseTimeStringToMs(it)?.let { s ->
                            onUpdateScene(s, scene.clipEndMs, scene.zoom, scene.mirror, scene.narration)
                        }
                    },
                    label = { Text("clip_start") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = endTxt,
                    onValueChange = {
                        endTxt = it
                        RhymeJsonParser.parseTimeStringToMs(it)?.let { e ->
                            onUpdateScene(scene.clipStartMs, e, scene.zoom, scene.mirror, scene.narration)
                        }
                    },
                    label = { Text("clip_end") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f)
                )
            }

            OutlinedTextField(
                value = scene.narration,
                onValueChange = { onUpdateScene(scene.clipStartMs, scene.clipEndMs, scene.zoom, scene.mirror, it) },
                label = { Text("Tagalog / English Narration") },
                minLines = 2,
                maxLines = 4,
                textStyle = MaterialTheme.typography.bodySmall,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Mirror", style = MaterialTheme.typography.labelSmall, color = StudioOnSurfaceMuted)
                    Switch(
                        checked = scene.mirror,
                        onCheckedChange = { onUpdateScene(scene.clipStartMs, scene.clipEndMs, scene.zoom, it, scene.narration) }
                    )
                }
                OutlinedButton(
                    onClick = onGenerateVoice,
                    enabled = !isSynthesizing,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.GraphicEq, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (scene.ttsAudioPath != null) "Re-Sync Voice" else "Gen Voice", maxLines = 1, softWrap = false)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = scene.sfxCue.isNullOrBlank(),
                    onClick = { onUpdateSceneSfx(null, scene.sfxOffsetSec) },
                    label = { Text("No SFX", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                    modifier = Modifier.minimumInteractiveComponentSize()
                )
                FreesoundSfxRepository.KNOWN_NAMED_CUES.forEach { cue ->
                    FilterChip(
                        selected = scene.sfxCue.equals(cue, ignoreCase = true),
                        onClick = { onUpdateSceneSfx(cue, scene.sfxOffsetSec) },
                        label = { Text(cue.lowercase().replace('_', ' '), style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = scene.sfxCue ?: "",
                    onValueChange = { onUpdateSceneSfx(it, scene.sfxOffsetSec) },
                    label = { Text("SFX Cue / Vault file") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1.4f)
                )
                OutlinedTextField(
                    value = sfxOffsetTxt,
                    onValueChange = { txt ->
                        sfxOffsetTxt = txt
                        txt.toFloatOrNull()?.let { sec -> onUpdateSceneSfx(scene.sfxCue, sec) }
                    },
                    label = { Text("Offset (s)") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(0.6f)
                )
            }
        }
    }
}

@Composable
private fun RankingSyncContent(
    project: RhymeProject,
    vaultItems: List<MediaVaultItem>,
    isSynthesizingTts: Boolean,
    ttsStatusMessage: String?,
    onGenerateRankingVoices: () -> Unit,
    onUpdateRankingItem: (String, Int, String, Long, Long, Float, Float, Float, String) -> Unit,
    onUpdateRankingItemExtras: (String, Int, String, String?, Float) -> Unit,
    onUpdateRankingItemSfxEvents: (String, List<RankingSfxEvent>) -> Unit,
    onUpdateRankingItemCreatorFx: (String, RankingImpactFx, List<TimeRangeSec>) -> Unit,
    onToggleRankingCommentaryCaptions: (Boolean) -> Unit,
    onUpdateRankingHostConfig: (Boolean?, HostArchetype?, HostTheme?, Boolean, HostStage?, Boolean, Boolean?) -> Unit,
    onUpdateRankingOverdriveConfig: (Boolean?, Boolean?, Boolean?, Boolean?, ViewportTexture?, Boolean?) -> Unit,
    onToggleHeavyEditOverdriveAll: (Boolean) -> Unit,
    onUpdateRankingHygieneConfig: (Float?, Boolean?, Float?, Boolean?, Boolean?) -> Unit,
    onUpdateRankingV36Config: (RankingFlashStyle?, Boolean?, Boolean?, RankingBgmVibe?) -> Unit,
    onUpdateKineticBottomCaptions: (Boolean?) -> Unit = {},
    onUpdateRankingItemV36: (String, Boolean?, Int?, String?, String?, String?, Float?, Boolean?, Float?, String?, List<RankingMemeOverlay>?) -> Unit,
    onUpdateRankingItemFocusCallout: (String, RankingFocusCallout?) -> Unit = { _, _ -> },
    focusCalloutPickingItemId: String? = null,
    onStartPickFocusCallout: (String) -> Unit = {},
    onUpdateRankingItemV37: (String, Boolean?, RankingPostClipMeme?, Boolean) -> Unit = { _, _, _, _ -> },
    onUpdateRankingV38Config: (Float?, Boolean?, Boolean?) -> Unit = { _, _, _ -> },
    onUpdateRankingItemV38: (String, Float?, Float?, Float?, Boolean?, Boolean) -> Unit = { _, _, _, _, _, _ -> },
    regeneratingMemeKeys: Set<String> = emptySet(),
    onRegenerateRankingItemMeme: (String, Int) -> Unit = { _, _ -> },
    onPrefetchRankingMemes: () -> Unit,
    onToggleRankingItemFlipH: (String) -> Unit,
    onPlayTtsFile: (String) -> Unit,
    onSeekPreviewToMs: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val rankingBgmTrackCount = remember(vaultItems) {
        MediaVaultRepository.resolveRankingBgmTracks(vaultItems).size
    }
    val slots = remember(
        project.rankingItems,
        project.rankingOrder,
        project.rankingCommentaryStyle,
        project.rankingFlashMs,
        project.clipPlaybackSpeed,
        project.ttsSpeed,
        project.autoTeaserEnabled,
        project.freezeSpotlightEnabled,
        project.heavyEditPolish
    ) {
        RankingTimelineHelper.buildTimeline(project)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = StudioSurface),
                border = BorderStroke(1.dp, StudioBorder),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Ranking Commentary & SFX Sync", style = MaterialTheme.typography.titleSmall, color = StudioOnSurface)
                    Text(
                        text = "${project.rankingStyle.label} · ${project.rankingOrder.label} · Flash ${project.rankingFlashMs}ms" +
                            if (project.rankingFlashSfx.isNotBlank()) " · Cut SFX: ${project.rankingFlashSfx}" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioSecondary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Show Commentary Captions",
                            style = MaterialTheme.typography.bodyMedium,
                            color = StudioOnSurface
                        )
                        Switch(
                            checked = project.showCommentaryCaptions,
                            onCheckedChange = onToggleRankingCommentaryCaptions,
                            modifier = Modifier.testTag("preview_ranking_commentary_captions_switch")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "2.5D Host Mascot (${project.hostArchetype.label})",
                            style = MaterialTheme.typography.bodyMedium,
                            color = StudioOnSurface
                        )
                        Switch(
                            checked = project.hostMascotEnabled,
                            onCheckedChange = { enabled ->
                                onUpdateRankingHostConfig(enabled, null, null, false, null, false, null)
                            },
                            modifier = Modifier.testTag("preview_ranking_host_mascot_switch")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Heavy-Edit Polish",
                            style = MaterialTheme.typography.bodyMedium,
                            color = StudioOnSurface
                        )
                        Switch(
                            checked = project.heavyEditPolish,
                            onCheckedChange = { polish ->
                                onUpdateRankingHostConfig(null, null, null, false, null, false, polish)
                            },
                            modifier = Modifier.testTag("preview_ranking_heavy_edit_switch")
                        )
                    }
                    val allOverdriveActive = project.heavyEditPolish &&
                        project.hostRoamingEnabled &&
                        project.autoTeaserEnabled &&
                        project.freezeSpotlightEnabled &&
                        project.cardTakeoverEnabled &&
                        project.autoProceduralBgm
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "V3.5 Overdrive (All On)",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = StudioSecondary
                        )
                        Switch(
                            checked = allOverdriveActive,
                            onCheckedChange = onToggleHeavyEditOverdriveAll,
                            modifier = Modifier.testTag("preview_ranking_v35_overdrive_switch")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = project.hostRoamingEnabled,
                            onClick = { onUpdateRankingOverdriveConfig(!project.hostRoamingEnabled, null, null, null, null, null) },
                            label = { Text("Roaming", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = StudioSecondary, selectedLabelColor = StudioBackground),
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("preview_ranking_roaming_chip")
                        )
                        FilterChip(
                            selected = project.autoTeaserEnabled,
                            onClick = { onUpdateRankingOverdriveConfig(null, !project.autoTeaserEnabled, null, null, null, null) },
                            label = { Text("Teaser", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = StudioSecondary, selectedLabelColor = StudioBackground),
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("preview_ranking_teaser_chip")
                        )
                        FilterChip(
                            selected = project.freezeSpotlightEnabled,
                            onClick = { onUpdateRankingOverdriveConfig(null, null, !project.freezeSpotlightEnabled, null, null, null) },
                            label = { Text("Freeze", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = StudioSecondary, selectedLabelColor = StudioBackground),
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("preview_ranking_freeze_chip")
                        )
                        FilterChip(
                            selected = project.cardTakeoverEnabled,
                            onClick = { onUpdateRankingOverdriveConfig(null, null, null, !project.cardTakeoverEnabled, null, null) },
                            label = { Text("Takeover", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = StudioSecondary, selectedLabelColor = StudioBackground),
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("preview_ranking_takeover_chip")
                        )
                        FilterChip(
                            selected = project.autoProceduralBgm,
                            onClick = { onUpdateRankingOverdriveConfig(null, null, null, null, null, !project.autoProceduralBgm) },
                            label = { Text("Auto BGM", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = StudioSecondary, selectedLabelColor = StudioBackground),
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("preview_ranking_auto_bgm_chip")
                        )
                    }
                    Text("Clip Audio Pitch", style = MaterialTheme.typography.labelSmall, color = StudioOnSurfaceMuted)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            1.00f to "Off (1.00×)",
                            0.96f to "-4%",
                            1.04f to "+4%",
                            0.94f to "-6%",
                            1.06f to "+6%"
                        ).forEach { (pitchVal, label) ->
                            val selected = !project.clipPitchAutoVary && abs(project.clipAudioPitch - pitchVal) < 0.005f
                            FilterChip(
                                selected = selected,
                                onClick = { onUpdateRankingHygieneConfig(pitchVal, false, null, null, null) },
                                label = { Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = StudioSecondary, selectedLabelColor = StudioBackground),
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("preview_ranking_pitch_${(pitchVal * 100).roundToInt()}")
                            )
                        }
                        FilterChip(
                            selected = project.clipPitchAutoVary,
                            onClick = { onUpdateRankingHygieneConfig(null, !project.clipPitchAutoVary, null, null, null) },
                            label = { Text("Auto ±3%", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = StudioPrimary, selectedLabelColor = StudioOnPrimary),
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("preview_ranking_pitch_auto")
                        )
                    }
                    Text("Clip Playback Speed", style = MaterialTheme.typography.labelSmall, color = StudioOnSurfaceMuted)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            1.00f to "Off (1.00×)",
                            1.04f to "1.04×",
                            1.06f to "1.06×"
                        ).forEach { (speedVal, label) ->
                            val selected = abs(project.clipPlaybackSpeed - speedVal) < 0.005f
                            FilterChip(
                                selected = selected,
                                onClick = { onUpdateRankingHygieneConfig(null, null, speedVal, null, null) },
                                label = { Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = StudioSecondary, selectedLabelColor = StudioBackground),
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("preview_ranking_speed_${(speedVal * 100).roundToInt()}")
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Anti-Music Clip EQ (140Hz–6kHz)", style = MaterialTheme.typography.bodyMedium, color = StudioOnSurface)
                        Switch(
                            checked = project.clipAntiMusicEq,
                            onCheckedChange = { onUpdateRankingHygieneConfig(null, null, null, it, null) },
                            modifier = Modifier.testTag("preview_ranking_anti_music_eq_switch")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Subtle Visual Shield", style = MaterialTheme.typography.bodyMedium, color = StudioOnSurface)
                        Switch(
                            checked = project.visualShieldEnabled,
                            onCheckedChange = { onUpdateRankingHygieneConfig(null, null, null, null, it) },
                            modifier = Modifier.testTag("preview_ranking_visual_shield_switch")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Show Empty Rank Slots (1–N)", style = MaterialTheme.typography.bodyMedium, color = StudioOnSurface)
                        Switch(
                            checked = project.showEmptyRankSlots,
                            onCheckedChange = { onUpdateRankingV36Config(null, it, null, null) },
                            modifier = Modifier.testTag("preview_ranking_empty_slots_switch")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Clean Minimal Edge-to-Edge", style = MaterialTheme.typography.bodyMedium, color = StudioOnSurface)
                        Switch(
                            checked = project.cleanMinimalFrame,
                            onCheckedChange = { onUpdateRankingV36Config(null, null, it, null) },
                            modifier = Modifier.testTag("preview_ranking_clean_minimal_switch")
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Kinetic Bottom Captions (${if (project.effectiveKineticBottomCaptions) "ON" else "OFF"})",
                            style = MaterialTheme.typography.bodyMedium,
                            color = StudioOnSurface
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf<Pair<Boolean?, String>>(
                                null to "Auto",
                                true to "On",
                                false to "Off"
                            ).forEach { (value, label) ->
                                FilterChip(
                                    selected = project.kineticBottomCaptions == value,
                                    onClick = { onUpdateKineticBottomCaptions(value) },
                                    label = { Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = StudioSecondary,
                                        selectedLabelColor = StudioBackground
                                    ),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("preview_ranking_kinetic_captions_${label.lowercase()}")
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        RankingFlashStyle.entries.forEach { fs ->
                            FilterChip(
                                selected = project.flashStyle == fs,
                                onClick = { onUpdateRankingV36Config(fs, null, null, null) },
                                label = { Text(fs.label, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = StudioSecondary, selectedLabelColor = StudioBackground),
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("preview_ranking_flash_style_${fs.jsonValue}")
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        RankingBgmVibe.entries.forEach { vibe ->
                            FilterChip(
                                selected = project.bgmVibe == vibe,
                                onClick = { onUpdateRankingV36Config(null, null, null, vibe) },
                                label = { Text(vibe.label, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = StudioPrimary, selectedLabelColor = StudioOnPrimary),
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("preview_ranking_bgm_vibe_${vibe.jsonValue}")
                            )
                        }
                    }
                    RankingBgmStatusPill(
                        project = project,
                        rankingBgmTrackCount = rankingBgmTrackCount
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Allow Procedural BGM Fallback", style = MaterialTheme.typography.bodyMedium, color = StudioOnSurface)
                        Switch(
                            checked = project.allowProceduralBgmFallback,
                            onCheckedChange = { onUpdateRankingV38Config(null, it, null) },
                            modifier = Modifier.testTag("preview_ranking_allow_procedural_fallback_switch")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Video Color Boost (+8% Sat)", style = MaterialTheme.typography.bodyMedium, color = StudioOnSurface)
                        Switch(
                            checked = project.videoColorBoost,
                            onCheckedChange = { onUpdateRankingV38Config(null, null, it) },
                            modifier = Modifier.testTag("preview_ranking_video_color_boost_switch")
                        )
                    }
                    StudioSliderRow(
                        label = "Commentary TTS Speed",
                        valueText = String.format(Locale.US, "%.2f×", project.ttsSpeed.coerceIn(0.85f, 1.35f)),
                        value = project.ttsSpeed.coerceIn(0.85f, 1.35f),
                        range = 0.85f..1.35f,
                        onValueChange = { onUpdateRankingV38Config(it, null, null) },
                        testTag = "preview_ranking_tts_speed_slider"
                    )
                    Button(
                        onClick = onGenerateRankingVoices,
                        enabled = !isSynthesizingTts,
                        colors = ButtonDefaults.buttonColors(containerColor = StudioPrimary, contentColor = StudioOnPrimary),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("generate_ranking_voices_btn")
                    ) {
                        if (isSynthesizingTts) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = StudioOnPrimary)
                        } else {
                            Icon(Icons.Default.GraphicEq, contentDescription = null, modifier = Modifier.size(20.dp))
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(ttsStatusMessage ?: "Generate Commentary Voices")
                    }
                }
            }
        }

        itemsIndexed(slots, key = { _, slot -> slot.item.id }) { _, slot ->
            val item: RankingItem = slot.item
            val rankColor = Color(ColorSpanTextParser.parseHexColor(item.colorHex, 0xFFFACC15.toInt()))
            Card(
                colors = CardDefaults.cardColors(containerColor = StudioSurface),
                border = BorderStroke(1.dp, StudioBorder),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val sfxSummary = item.resolvedSfxEvents(project.sfxVolume).let { list ->
                            when {
                                list.isEmpty() -> ""
                                list.size == 1 -> " · SFX: ${list.first().sfxCue}"
                                else -> " · ${list.size} SFX layers"
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("#${item.rank} · ${item.label}", style = MaterialTheme.typography.labelLarge, color = rankColor)
                            Text(
                                text = "Appears @ ${RhymeJsonParser.formatMsToTimestamp(slot.slotStartMs)} → ${RhymeJsonParser.formatMsToTimestamp(slot.slotEndMs)}$sfxSummary",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioSecondary
                            )
                        }
                        IconButton(onClick = { onSeekPreviewToMs(slot.slotStartMs) }) {
                            Icon(Icons.Default.PlayArrow, contentDescription = "Jump to rank", tint = StudioSecondary)
                        }
                        if (item.commentaryTtsPath != null) {
                            IconButton(onClick = { onPlayTtsFile(item.commentaryTtsPath) }) {
                                Icon(Icons.Default.VolumeUp, contentDescription = "Play commentary", tint = StudioPrimary)
                            }
                        }
                    }

                    OutlinedTextField(
                        value = item.commentary,
                        onValueChange = {
                            onUpdateRankingItem(item.id, item.rank, item.label, item.clipStartMs, item.clipEndMs, item.clipVolume, item.zoom, item.offsetY, it)
                        },
                        label = { Text("Optional Commentary (ElevenLabs TTS)") },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.fillMaxWidth()
                    )

                    StudioSliderRow(
                        label = "Clip Original Audio",
                        valueText = "${(item.clipVolume * 100).toInt()}%",
                        value = item.clipVolume,
                        range = 0f..1f,
                        onValueChange = {
                            onUpdateRankingItem(item.id, item.rank, item.label, item.clipStartMs, item.clipEndMs, it, item.zoom, item.offsetY, item.commentary)
                        },
                        testTag = "rank_vol_${item.rank}"
                    )

                    val effectiveRawMs = item.effectiveRawDurationMs(project.clipPlaybackSpeed)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = item.flipH,
                            onClick = { onToggleRankingItemFlipH(item.id) },
                            label = {
                                Text(
                                    text = if (item.flipH) "Flip H: ON" else "Flip H",
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = StudioSecondary,
                                selectedLabelColor = StudioBackground
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("preview_ranking_item_flip_h_${item.id}")
                        )
                        if (effectiveRawMs > 5_500L) {
                            Surface(
                                color = Color(0x33F59E0B),
                                shape = RoundedCornerShape(999.dp),
                                border = BorderStroke(1.dp, Color(0xFFF59E0B)),
                                modifier = Modifier.testTag("preview_ranking_item_raw_warn_${item.id}")
                            ) {
                                Text(
                                    text = ">5.5s raw (${String.format(Locale.US, "%.1fs", effectiveRawMs / 1000.0)})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFFF59E0B),
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    RankingItemSfxEditor(
                        item = item,
                        defaultSfxVolume = project.sfxVolume,
                        onUpdateExtras = onUpdateRankingItemExtras,
                        onUpdateSfxEvents = onUpdateRankingItemSfxEvents
                    )

                    RankingItemCreatorFxEditor(
                        item = item,
                        onUpdateCreatorFx = onUpdateRankingItemCreatorFx
                    )

                    RankingItemV36FxEditor(
                        item = item,
                        vaultItems = vaultItems,
                        onUpdateItemV36 = onUpdateRankingItemV36,
                        onPrefetchMemes = onPrefetchRankingMemes,
                        onUpdateFocusCallout = onUpdateRankingItemFocusCallout,
                        isPickingFocusCallout = focusCalloutPickingItemId == item.id,
                        onStartPickFocusCallout = onStartPickFocusCallout,
                        onUpdateItemV37 = onUpdateRankingItemV37,
                        onUpdateItemV38 = onUpdateRankingItemV38,
                        regeneratingMemeKeys = regeneratingMemeKeys,
                        onRegenerateMeme = onRegenerateRankingItemMeme
                    )
                }
            }
        }
    }
}

@Composable
private fun ReactionSyncContent(
    project: RhymeProject,
    onNudgeReactorStartMs: (Long) -> Unit,
    onUpdateReactionAudioAndFraming: (Float, Float, Float, Float, Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = StudioSurface),
                border = BorderStroke(1.dp, StudioBorder),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Reaction Sync Offset", style = MaterialTheme.typography.titleSmall, color = StudioOnSurface)
                    Text(
                        text = "reactor_start: ${RhymeJsonParser.formatMsToTimestamp(project.reactorStartMs)}",
                        style = MaterialTheme.typography.titleMedium,
                        color = StudioPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(-500L to "-500ms", -100L to "-100ms", 100L to "+100ms", 500L to "+500ms").forEach { (delta, lbl) ->
                            OutlinedButton(
                                onClick = { onNudgeReactorStartMs(delta) },
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .defaultMinSize(minWidth = 48.dp, minHeight = 44.dp)
                                    .testTag("nudge_reactor_$delta")
                            ) {
                                Text(lbl, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = StudioSurface),
                border = BorderStroke(1.dp, StudioBorder),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Dual Framing & Audio Balance", style = MaterialTheme.typography.titleSmall, color = StudioOnSurface)
                    StudioSliderRow("Source Zoom", String.format(Locale.US, "%.2f×", project.sourceZoom), project.sourceZoom, 1.0f..2.2f, { onUpdateReactionAudioAndFraming(project.sourceVolume, project.reactorVolume, it, project.sourceOffsetY, project.reactorZoom, project.reactorOffsetY) }, "reaction_src_zoom")
                    StudioSliderRow("Source Y Offset", String.format(Locale.US, "%+.2f", project.sourceOffsetY), project.sourceOffsetY, -0.5f..0.5f, { onUpdateReactionAudioAndFraming(project.sourceVolume, project.reactorVolume, project.sourceZoom, it, project.reactorZoom, project.reactorOffsetY) }, "reaction_src_y")
                    StudioSliderRow("Reactor Zoom", String.format(Locale.US, "%.2f×", project.reactorZoom), project.reactorZoom, 1.0f..2.2f, { onUpdateReactionAudioAndFraming(project.sourceVolume, project.reactorVolume, project.sourceZoom, project.sourceOffsetY, it, project.reactorOffsetY) }, "reaction_reactor_zoom")
                    StudioSliderRow("Reactor Y Offset", String.format(Locale.US, "%+.2f", project.reactorOffsetY), project.reactorOffsetY, -0.5f..0.5f, { onUpdateReactionAudioAndFraming(project.sourceVolume, project.reactorVolume, project.sourceZoom, project.sourceOffsetY, project.reactorZoom, it) }, "reaction_reactor_y")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RhymeCheckSyncContent(
    project: RhymeProject,
    activePageIndex: Int,
    selectedGroupIndex: Int,
    tapSyncMode: TapSyncMode,
    tapBarCursor: Int,
    tapSyllableLineCursor: Int,
    tapSyllableTagCursor: Int,
    currentPreviewTimeMs: Long,
    vaultItems: List<MediaVaultItem>,
    rhymeWaveformPeaks: List<Float>,
    rhymePreflightWarnings: List<String>,
    canUndoRhymeEdit: Boolean,
    canRedoRhymeEdit: Boolean,
    isAuditioningBeat: Boolean,
    onSelectPage: (Int) -> Unit,
    onSelectRhymeGroup: (Int) -> Unit,
    onSetTapSyncMode: (TapSyncMode) -> Unit,
    onTapStamp: (Long) -> Unit,
    onResetTapCursors: () -> Unit,
    onUndoRhymeEdit: () -> Unit,
    onRedoRhymeEdit: () -> Unit,
    onSnapPillTimestamp: (Int, Int, Int, Double) -> Unit,
    onNudgeLineMs: (Int, String, Long) -> Unit,
    onShiftPageMs: (Int, Long) -> Unit,
    onNudgePageWithinBounds: (Int, Long) -> Unit,
    onResetActivePage: (Int) -> Unit,
    onTrimRhymeClipTail: (Long) -> Unit,
    onNotify: (String) -> Unit,
    onUpdateLine: (Int, String, String, Double, Double) -> Unit,
    onAddLine: (Int) -> Unit,
    onRemoveLine: (Int, String) -> Unit,
    onAddPage: () -> Unit,
    onSeekPreviewToMs: (Long) -> Unit,
    onPickBeatClick: () -> Unit,
    onClearBeatClick: () -> Unit,
    onSelectBeatSynthPreset: (BeatSynthPreset?) -> Unit,
    onUpdateBeatConfig: (Float?, Float?, Long?, Float?, Boolean?) -> Unit,
    onUpdateRhymeAudioMix: (Float?, Float?, Float?, Float?, Boolean?, Boolean?, BeatPunch?, InstrumentVoice?, Boolean?) -> Unit,
    onSelectBeatDrumSample: (String, String) -> Unit,
    onAuditionBeatSolo: () -> Unit,
    onNudgeBeatOffsetMs: (Long) -> Unit,
    onAddBeatBreakAt: (Double) -> Unit,
    onUpdateBeatBreak: (String, Double, Double, Double, String, String) -> Unit,
    onRemoveBeatBreak: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val activePage = project.pages.getOrNull(activePageIndex)
    val clipboard = LocalClipboardManager.current
    var timingFineTuneExpanded by remember { mutableStateOf(false) }
    var preflightExpanded by remember { mutableStateOf(false) }
    var waveformZoom by remember { mutableFloatStateOf(1f) }
    var selectedWaveLineIdx by remember(activePageIndex) { mutableIntStateOf(0) }
    var selectedWavePillOrdinal by remember(activePageIndex, selectedWaveLineIdx) { mutableIntStateOf(0) }

    val nextTargetDescription = remember(
        activePage,
        tapSyncMode,
        tapBarCursor,
        tapSyllableLineCursor,
        tapSyllableTagCursor
    ) {
        if (activePage == null || activePage.lines.isEmpty()) {
            "No bars on active page"
        } else if (tapSyncMode == TapSyncMode.BAR) {
            val idx = tapBarCursor.coerceIn(0, activePage.lines.lastIndex)
            val clean = RhymeTextParser.stripTags(activePage.lines[idx].rawText)
            "Next Bar #${idx + 1}: \"$clean\""
        } else {
            val lIdx = tapSyllableLineCursor.coerceIn(0, activePage.lines.lastIndex)
            val line = activePage.lines[lIdx]
            val tagged = line.tokens.filter { it.groupIndex != null }
            val tok = tagged.getOrNull(tapSyllableTagCursor)
            if (tok != null) {
                "Next Syllable (Bar #${lIdx + 1}, Tag #${tapSyllableTagCursor + 1}): [${tok.text}]"
            } else {
                "Bar #${lIdx + 1} · Ready for syllable stamp"
            }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            val hasWarnings = rhymePreflightWarnings.isNotEmpty()
            Surface(
                color = if (hasWarnings) Color(0x26F59E0B) else StudioSuccess.copy(alpha = 0.12f),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, if (hasWarnings) Color(0xFFF59E0B) else StudioSuccess.copy(alpha = 0.50f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clickable(enabled = hasWarnings) { preflightExpanded = !preflightExpanded }
                    .testTag("rhyme_preflight_status_chip")
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = if (hasWarnings) Icons.Default.WarningAmber else Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = if (hasWarnings) Color(0xFFF59E0B) else StudioSuccess,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (hasWarnings) "${rhymePreflightWarnings.size} Pre-Flight Warning(s)" else "All Sync Checks Passed",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (hasWarnings) Color(0xFFFBBF24) else StudioSuccess,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (hasWarnings) {
                            Icon(
                                imageVector = if (preflightExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = if (preflightExpanded) "Collapse Pre-Flight Warnings" else "Expand Pre-Flight Warnings",
                                tint = Color(0xFFFBBF24)
                            )
                        }
                    }
                    AnimatedVisibility(visible = hasWarnings && preflightExpanded) {
                        Column(
                            modifier = Modifier.padding(top = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            rhymePreflightWarnings.forEach { w ->
                                Text(
                                    text = "• $w",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioOnSurface
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = StudioSurface),
                border = BorderStroke(1.dp, StudioBorder),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.testTag("timing_fine_tune_card")
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clickable { timingFineTuneExpanded = !timingFineTuneExpanded }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .testTag("timing_fine_tune_header"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Tune,
                                contentDescription = null,
                                tint = StudioPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Column {
                                Text(
                                    text = "Timing Fine-Tune",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = StudioOnSurface,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Page ${activePageIndex + 1} nudge · clip_end ${String.format(Locale.US, "%.2fs", project.clipEndMs / 1000.0)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioOnSurfaceMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = onUndoRhymeEdit,
                                enabled = canUndoRhymeEdit,
                                modifier = Modifier.testTag("rhyme_undo_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Undo,
                                    contentDescription = "Undo Rhyme Edit",
                                    tint = if (canUndoRhymeEdit) StudioOnSurface else StudioOnSurfaceMuted.copy(alpha = 0.4f)
                                )
                            }
                            IconButton(
                                onClick = onRedoRhymeEdit,
                                enabled = canRedoRhymeEdit,
                                modifier = Modifier.testTag("rhyme_redo_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Redo,
                                    contentDescription = "Redo Rhyme Edit",
                                    tint = if (canRedoRhymeEdit) StudioOnSurface else StudioOnSurfaceMuted.copy(alpha = 0.4f)
                                )
                            }
                            Icon(
                                imageVector = if (timingFineTuneExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = if (timingFineTuneExpanded) "Collapse Timing Fine-Tune" else "Expand Timing Fine-Tune",
                                tint = StudioTheme.colors.primaryText
                            )
                        }
                    }

                    AnimatedVisibility(visible = timingFineTuneExpanded) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (activePage != null && activePage.lines.isNotEmpty()) {
                                val safeLineIdx = selectedWaveLineIdx.coerceIn(0, activePage.lines.lastIndex)
                                val targetLine = activePage.lines[safeLineIdx]
                                val taggedPills = remember(targetLine.rawText, targetLine.tokens) {
                                    val pills = mutableListOf<Triple<Int, String, Double>>()
                                    val byInstance = linkedMapOf<Int, MutableList<com.example.model.RhymeToken>>()
                                    var fallbackIdx = 10_000
                                    targetLine.tokens.forEach { tok ->
                                        if (tok.groupIndex != null && !tok.isWhitespace) {
                                            val id = if (tok.tagInstanceId > 0) tok.tagInstanceId else fallbackIdx++
                                            byInstance.getOrPut(id) { mutableListOf() }.add(tok)
                                        }
                                    }
                                    byInstance.values.forEachIndexed { ordinal, list ->
                                        val label = list.joinToString("") { it.text }
                                        val sec = (list.first().triggerMs.coerceAtLeast(targetLine.startMs)) / 1000.0
                                        pills += Triple(ordinal, label, sec)
                                    }
                                    pills
                                }
                                val safePillOrd = if (taggedPills.isNotEmpty()) {
                                    selectedWavePillOrdinal.coerceIn(0, taggedPills.lastIndex)
                                } else 0

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Vocal Waveform Scrubber",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = StudioOnSurface
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        listOf(1f to "1×", 2f to "2×", 4f to "4×").forEach { (z, lbl) ->
                                            FilterChip(
                                                selected = abs(waveformZoom - z) < 0.05f,
                                                onClick = { waveformZoom = z },
                                                label = { Text(lbl, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                                                modifier = Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .testTag("waveform_zoom_${z.roundToInt()}")
                                            )
                                        }
                                    }
                                }

                                if (activePage.lines.size > 1) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        activePage.lines.forEachIndexed { idx, _ ->
                                            FilterChip(
                                                selected = safeLineIdx == idx,
                                                onClick = {
                                                    selectedWaveLineIdx = idx
                                                    selectedWavePillOrdinal = 0
                                                },
                                                label = { Text("Bar #${idx + 1}", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                                                modifier = Modifier.minimumInteractiveComponentSize()
                                            )
                                        }
                                    }
                                }

                                if (taggedPills.isNotEmpty()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        taggedPills.forEach { (ord, txt, sec) ->
                                            FilterChip(
                                                selected = safePillOrd == ord,
                                                onClick = { selectedWavePillOrdinal = ord },
                                                label = {
                                                    Text(
                                                        text = "$txt @${String.format(Locale.US, "%.2fs", sec)}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        maxLines = 1,
                                                        softWrap = false
                                                    )
                                                },
                                                colors = FilterChipDefaults.filterChipColors(
                                                    selectedContainerColor = StudioSecondary,
                                                    selectedLabelColor = StudioBackground
                                                ),
                                                modifier = Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .testTag("waveform_pill_chip_$ord")
                                            )
                                        }
                                    }
                                }

                                val clipStartSec = project.clipStartMs / 1000.0
                                val clipEndSec = (project.clipEndMs / 1000.0).coerceAtLeast(clipStartSec + 1.0)
                                val clipSpan = (clipEndSec - clipStartSec).coerceAtLeast(0.5)
                                val playSec = (currentPreviewTimeMs / 1000.0).coerceIn(clipStartSec, clipEndSec)
                                val windowSpan = (clipSpan / waveformZoom.coerceAtLeast(1f)).coerceAtLeast(0.4)
                                val halfW = windowSpan * 0.5
                                val winStart = (playSec - halfW).coerceIn(clipStartSec, (clipEndSec - windowSpan).coerceAtLeast(clipStartSec))
                                val winEnd = (winStart + windowSpan).coerceAtMost(clipEndSec)

                                val primaryColor = StudioPrimary
                                val secondaryColor = StudioSecondary
                                Surface(
                                    color = StudioBackground,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, StudioBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Canvas(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(76.dp)
                                            .pointerInput(winStart, winEnd, safeLineIdx, safePillOrd, taggedPills.size) {
                                                detectTapGestures { offset ->
                                                    val frac = (offset.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                                                    val tappedSec = winStart + frac * (winEnd - winStart)
                                                    if (taggedPills.isNotEmpty()) {
                                                        onSnapPillTimestamp(activePageIndex, safeLineIdx, safePillOrd, tappedSec)
                                                    }
                                                    onSeekPreviewToMs((tappedSec * 1000.0).toLong())
                                                }
                                            }
                                            .testTag("rhyme_waveform_scrubber_canvas")
                                    ) {
                                        val midY = size.height * 0.5f
                                        val lStartFrac = ((targetLine.startSec - winStart) / (winEnd - winStart).coerceAtLeast(0.01)).toFloat().coerceIn(0f, 1f)
                                        val lEndFrac = ((targetLine.endSec - winStart) / (winEnd - winStart).coerceAtLeast(0.01)).toFloat().coerceIn(0f, 1f)
                                        if (lEndFrac > lStartFrac) {
                                            drawRect(
                                                color = primaryColor.copy(alpha = 0.14f),
                                                topLeft = Offset(lStartFrac * size.width, 0f),
                                                size = androidx.compose.ui.geometry.Size((lEndFrac - lStartFrac) * size.width, size.height)
                                            )
                                        }

                                        if (rhymeWaveformPeaks.isNotEmpty()) {
                                            val barCount = 72
                                            val barW = (size.width / barCount).coerceAtLeast(2f)
                                            for (b in 0 until barCount) {
                                                val sec = winStart + (b + 0.5) / barCount * (winEnd - winStart)
                                                val globalFrac = ((sec - clipStartSec) / clipSpan).toFloat().coerceIn(0f, 1f)
                                                val idx = (globalFrac * (rhymeWaveformPeaks.size - 1)).roundToInt().coerceIn(0, rhymeWaveformPeaks.lastIndex)
                                                val amp = rhymeWaveformPeaks[idx].coerceIn(0.06f, 1f)
                                                val barH = amp * (size.height * 0.78f)
                                                val x = b * barW + barW * 0.25f
                                                drawLine(
                                                    color = secondaryColor.copy(alpha = 0.75f),
                                                    start = Offset(x, midY - barH * 0.5f),
                                                    end = Offset(x, midY + barH * 0.5f),
                                                    strokeWidth = (barW * 0.55f).coerceAtLeast(1.5f)
                                                )
                                            }
                                        }

                                        taggedPills.forEach { (ord, _, pSec) ->
                                            if (pSec in winStart..winEnd) {
                                                val pFrac = ((pSec - winStart) / (winEnd - winStart).coerceAtLeast(0.01)).toFloat()
                                                val px = pFrac * size.width
                                                val isSel = ord == safePillOrd
                                                drawLine(
                                                    color = if (isSel) Color(0xFFFACC15) else Color(0xAAFFFFFF),
                                                    start = Offset(px, 4f),
                                                    end = Offset(px, size.height - 4f),
                                                    strokeWidth = if (isSel) 3.dp.toPx() else 1.5.dp.toPx()
                                                )
                                            }
                                        }

                                        val playFrac = ((playSec - winStart) / (winEnd - winStart).coerceAtLeast(0.01)).toFloat().coerceIn(0f, 1f)
                                        drawLine(
                                            color = primaryColor,
                                            start = Offset(playFrac * size.width, 0f),
                                            end = Offset(playFrac * size.width, size.height),
                                            strokeWidth = 2.dp.toPx()
                                        )
                                    }
                                }
                                Text(
                                    text = if (taggedPills.isNotEmpty()) {
                                        "Tap waveform to snap selected syllable & seek (${String.format(Locale.US, "%.2f–%.2fs", winStart, winEnd)})"
                                    } else {
                                        "Tap waveform to seek (${String.format(Locale.US, "%.2f–%.2fs", winStart, winEnd)})"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioOnSurfaceMuted
                                )
                            }

                            Text(
                                text = "Current Page Nudge (Page #${activePageIndex + 1})",
                                style = MaterialTheme.typography.labelLarge,
                                color = StudioOnSurface
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(-500L to "-0.5s", -100L to "-0.1s", 100L to "+0.1s", 500L to "+0.5s").forEach { (delta, label) ->
                                    OutlinedButton(
                                        onClick = { onNudgePageWithinBounds(activePageIndex, delta) },
                                        enabled = activePage != null,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .defaultMinSize(minWidth = 48.dp, minHeight = 44.dp)
                                            .testTag("fine_tune_nudge_$delta")
                                    ) {
                                        Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                                    }
                                }
                                OutlinedButton(
                                    onClick = { onResetActivePage(activePageIndex) },
                                    enabled = activePage != null,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .defaultMinSize(minWidth = 48.dp, minHeight = 44.dp)
                                        .testTag("fine_tune_reset_page")
                                ) {
                                    Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Reset Page", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                                }
                            }

                            Text(
                                text = "Audio Tail Trim (clip_end: ${String.format(Locale.US, "%.2fs", project.clipEndMs / 1000.0)})",
                                style = MaterialTheme.typography.labelLarge,
                                color = StudioOnSurface
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(-500L to "-0.5s", -100L to "-0.1s", 100L to "+0.1s", 500L to "+0.5s").forEach { (delta, label) ->
                                    OutlinedButton(
                                        onClick = { onTrimRhymeClipTail(delta) },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .defaultMinSize(minWidth = 48.dp, minHeight = 44.dp)
                                            .testTag("fine_tune_tail_$delta")
                                    ) {
                                        Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                                    }
                                }
                            }

                            Button(
                                onClick = {
                                    clipboard.setText(AnnotatedString(RhymeJsonParser.toPrettyJson(project)))
                                    onNotify("Copied updated JSON")
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = StudioSecondary, contentColor = StudioBackground),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("fine_tune_copy_json_btn")
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Copy Updated JSON", fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }
        }

        item {
            BeatSyncCard(
                project = project,
                vaultItems = vaultItems,
                currentPreviewTimeMs = currentPreviewTimeMs,
                isAuditioningBeat = isAuditioningBeat,
                onPickBeatClick = onPickBeatClick,
                onClearBeatClick = onClearBeatClick,
                onSelectBeatSynthPreset = onSelectBeatSynthPreset,
                onUpdateBeatConfig = onUpdateBeatConfig,
                onUpdateRhymeAudioMix = onUpdateRhymeAudioMix,
                onSelectBeatDrumSample = onSelectBeatDrumSample,
                onAuditionBeatSolo = onAuditionBeatSolo,
                onNudgeBeatOffsetMs = onNudgeBeatOffsetMs,
                onAddBeatBreakAt = onAddBeatBreakAt,
                onUpdateBeatBreak = onUpdateBeatBreak,
                onRemoveBeatBreak = onRemoveBeatBreak
            )
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = StudioSurface),
                border = BorderStroke(1.dp, StudioBorder),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Tap-to-Sync Studio", style = MaterialTheme.typography.titleSmall, color = StudioOnSurface, modifier = Modifier.weight(1f))
                        TextButton(
                            onClick = onResetTapCursors,
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("reset_tap_cursor_btn")
                        ) {
                            Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Reset", maxLines = 1, softWrap = false)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TapSyncMode.entries.forEach { mode ->
                            FilterChip(
                                selected = tapSyncMode == mode,
                                onClick = { onSetTapSyncMode(mode) },
                                label = { Text(mode.label, maxLines = 1, softWrap = false) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = StudioSecondary,
                                    selectedLabelColor = StudioBackground
                                ),
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("tap_mode_${mode.name.lowercase()}")
                            )
                        }
                    }

                    Text(
                        text = nextTargetDescription,
                        style = MaterialTheme.typography.bodyMedium,
                        color = StudioSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Button(
                        onClick = { onTapStamp(currentPreviewTimeMs) },
                        colors = ButtonDefaults.buttonColors(containerColor = StudioPrimary, contentColor = StudioOnPrimary),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(54.dp).testTag("tap_stamp_button")
                    ) {
                        Icon(Icons.Default.TouchApp, contentDescription = null, modifier = Modifier.size(22.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "TAP STAMP @ ${String.format(Locale.US, "%.2fs", currentPreviewTimeMs / 1000.0)}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = StudioSurface),
                border = BorderStroke(1.dp, StudioBorder),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("1-Tap Color Brush", style = MaterialTheme.typography.titleSmall, color = StudioOnSurface)
                        Text(
                            text = "[$selectedGroupIndex] ${RhymeColors.names[selectedGroupIndex - 1]}",
                            style = MaterialTheme.typography.labelSmall,
                            color = RhymeColors.composeColorForGroup(selectedGroupIndex)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        (1..12).forEach { group ->
                            val markerColor = RhymeColors.composeColorForGroup(group)
                            val isSelected = selectedGroupIndex == group
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .clickable { onSelectRhymeGroup(group) }
                                    .testTag("rhyme_color_chip_$group"),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(markerColor)
                                        .border(
                                            width = if (isSelected) 3.dp else 1.dp,
                                            color = if (isSelected) StudioOnSurface else Color(0x44000000),
                                            shape = CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "$group",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Color(RhymeColors.textColorIntForGroup(group)),
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        project.pages.forEachIndexed { idx, page ->
                            FilterChip(
                                selected = idx == activePageIndex,
                                onClick = { onSelectPage(idx) },
                                label = { Text("Page ${idx + 1} (${String.format(Locale.US, "%.1f–%.1fs", page.startSec, page.endSec)})", maxLines = 1, softWrap = false) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = StudioPrimary,
                                    selectedLabelColor = StudioOnPrimary
                                ),
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                        }
                        OutlinedButton(
                            onClick = onAddPage,
                            modifier = Modifier.minimumInteractiveComponentSize().defaultMinSize(minHeight = 44.dp).testTag("add_page_button")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = stringResource(R.string.cd_add_page), modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Page", maxLines = 1, softWrap = false)
                        }
                    }

                    if (activePage != null) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Page ${activePageIndex + 1} Shift:",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioOnSurfaceMuted,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                            OutlinedButton(
                                onClick = { onShiftPageMs(activePageIndex, -200L) },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .defaultMinSize(minWidth = 64.dp, minHeight = 44.dp)
                                    .testTag("shift_page_minus_200")
                            ) {
                                Text("-200ms", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                            }
                            OutlinedButton(
                                onClick = { onShiftPageMs(activePageIndex, 200L) },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .defaultMinSize(minWidth = 64.dp, minHeight = 44.dp)
                                    .testTag("shift_page_plus_200")
                            ) {
                                Text("+200ms", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }
        }

        if (activePage != null) {
            itemsIndexed(activePage.lines, key = { _, line -> line.id }) { lineIdx, line ->
                SyncLineEditorCard(
                    lineIndex = lineIdx,
                    line = line,
                    isTapTarget = tapSyncMode == TapSyncMode.BAR && tapBarCursor == lineIdx,
                    selectedGroupIndex = selectedGroupIndex,
                    currentPreviewTimeMs = currentPreviewTimeMs,
                    onUpdateLine = { text, s, e -> onUpdateLine(activePageIndex, line.id, text, s, e) },
                    onNudgeMs = { delta -> onNudgeLineMs(activePageIndex, line.id, delta) },
                    onSeekToLine = { onSeekPreviewToMs(line.startMs) },
                    onRemoveLine = { onRemoveLine(activePageIndex, line.id) }
                )
            }

            item {
                Button(
                    onClick = { onAddLine(activePageIndex) },
                    colors = ButtonDefaults.buttonColors(containerColor = StudioSecondary, contentColor = StudioBackground),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("add_line_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = stringResource(R.string.cd_add_line), modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add Bar / Lyric Line", maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
private fun SyncLineEditorCard(
    lineIndex: Int,
    line: RhymeLine,
    isTapTarget: Boolean,
    selectedGroupIndex: Int,
    currentPreviewTimeMs: Long,
    onUpdateLine: (String, Double, Double) -> Unit,
    onNudgeMs: (Long) -> Unit,
    onSeekToLine: () -> Unit,
    onRemoveLine: () -> Unit
) {
    var textValue by remember(line.id) { mutableStateOf(TextFieldValue(line.rawText)) }
    if (textValue.text != line.rawText) {
        textValue = TextFieldValue(line.rawText, selection = textValue.selection)
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = StudioSurface),
        border = BorderStroke(if (isTapTarget) 1.5.dp else 1.dp, if (isTapTarget) StudioPrimary else StudioBorder),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Bar #${lineIndex + 1}", style = MaterialTheme.typography.labelLarge, color = StudioPrimary)
                    Text(
                        text = "${String.format(Locale.US, "%.2fs", line.startSec)} → ${String.format(Locale.US, "%.2fs", line.endSec)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioSecondary
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onSeekToLine) {
                        Icon(Icons.Default.PlayArrow, contentDescription = "Seek to line", tint = StudioSecondary, modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = onRemoveLine) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = stringResource(R.string.cd_remove_item), tint = StudioOnSurfaceMuted, modifier = Modifier.size(20.dp))
                    }
                }
            }

            OutlinedTextField(
                value = textValue,
                onValueChange = { updated ->
                    textValue = updated
                    onUpdateLine(updated.text, line.startSec, line.endSec)
                },
                textStyle = MaterialTheme.typography.bodySmall,
                modifier = Modifier.fillMaxWidth().testTag("line_text_input_$lineIndex")
            )

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val activeColor = RhymeColors.composeColorForGroup(selectedGroupIndex)
                OutlinedButton(
                    onClick = {
                        val sel = textValue.selection
                        if (!sel.collapsed) {
                            val minIdx = minOf(sel.start, sel.end)
                            val maxIdx = maxOf(sel.start, sel.end)
                            val selectedSub = textValue.text.substring(minIdx, maxIdx)
                            val tagged = "[$selectedGroupIndex]$selectedSub[/$selectedGroupIndex]"
                            val newText = textValue.text.replaceRange(minIdx, maxIdx, tagged)
                            textValue = TextFieldValue(newText, TextRange(minIdx + tagged.length))
                            onUpdateLine(newText, line.startSec, line.endSec)
                        }
                    },
                    border = BorderStroke(1.dp, activeColor),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .defaultMinSize(minWidth = 64.dp, minHeight = 42.dp)
                ) {
                    Text("Tag [$selectedGroupIndex]", color = activeColor, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                }

                OutlinedButton(
                    onClick = {
                        val sel = textValue.selection
                        if (!sel.collapsed) {
                            val minIdx = minOf(sel.start, sel.end)
                            val maxIdx = maxOf(sel.start, sel.end)
                            val selectedSub = textValue.text.substring(minIdx, maxIdx)
                            val stampSec = String.format(Locale.US, "%.2f", currentPreviewTimeMs / 1000.0)
                            val tagged = "[$selectedGroupIndex@$stampSec]$selectedSub[/$selectedGroupIndex]"
                            val newText = textValue.text.replaceRange(minIdx, maxIdx, tagged)
                            textValue = TextFieldValue(newText, TextRange(minIdx + tagged.length))
                            onUpdateLine(newText, line.startSec, line.endSec)
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .defaultMinSize(minWidth = 64.dp, minHeight = 42.dp)
                ) {
                    Text("@Now", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                }

                OutlinedButton(
                    onClick = { onNudgeMs(-100L) },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .defaultMinSize(minWidth = 64.dp, minHeight = 42.dp)
                        .testTag("nudge_minus_100_$lineIndex")
                ) {
                    Text("-100ms", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                }

                OutlinedButton(
                    onClick = { onNudgeMs(100L) },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .defaultMinSize(minWidth = 64.dp, minHeight = 42.dp)
                        .testTag("nudge_plus_100_$lineIndex")
                ) {
                    Text("+100ms", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BeatSyncCard(
    project: RhymeProject,
    vaultItems: List<MediaVaultItem>,
    currentPreviewTimeMs: Long,
    isAuditioningBeat: Boolean,
    onPickBeatClick: () -> Unit,
    onClearBeatClick: () -> Unit,
    onSelectBeatSynthPreset: (BeatSynthPreset?) -> Unit,
    onUpdateBeatConfig: (Float?, Float?, Long?, Float?, Boolean?) -> Unit,
    onUpdateRhymeAudioMix: (Float?, Float?, Float?, Float?, Boolean?, Boolean?, BeatPunch?, InstrumentVoice?, Boolean?) -> Unit,
    onSelectBeatDrumSample: (String, String) -> Unit,
    onAuditionBeatSolo: () -> Unit,
    onNudgeBeatOffsetMs: (Long) -> Unit,
    onAddBeatBreakAt: (Double) -> Unit,
    onUpdateBeatBreak: (String, Double, Double, Double, String, String) -> Unit,
    onRemoveBeatBreak: (String) -> Unit
) {
    var expanded by remember(project.id) { mutableStateOf(project.hasBeatConfig) }
    val tapTimestamps = remember { mutableStateListOf<Long>() }
    var tappedBpm by remember { mutableStateOf<Float?>(null) }

    val introOffsetMs = if (!project.optionalIntroTtsPath.isNullOrBlank() && project.optionalIntroDurationMs > 0L) {
        project.optionalIntroDurationMs
    } else {
        0L
    }
    val clipTimeSec = (currentPreviewTimeMs - introOffsetMs).coerceAtLeast(0L) / 1000.0
    val displayBpm = project.effectiveBeatBpm

    Card(
        colors = CardDefaults.cardColors(containerColor = StudioSurface),
        border = BorderStroke(1.dp, if (project.hasBeatConfig) StudioSecondary.copy(alpha = 0.55f) else StudioBorder),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .testTag("beat_sync_accordion_header"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.MusicNote,
                        contentDescription = null,
                        tint = if (project.hasBeatConfig) StudioSecondary else StudioOnSurfaceMuted,
                        modifier = Modifier.size(18.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Beat Sync",
                            style = MaterialTheme.typography.titleSmall,
                            color = StudioOnSurface,
                            fontWeight = FontWeight.SemiBold
                        )
                        val bpmText = if (displayBpm > 0f) "${displayBpm.roundToInt()} BPM" else "No BPM"
                        val summary = if (project.hasBeatConfig) {
                            "${project.beatLabel ?: project.beatFilename.ifBlank { "Beat linked" }} · $bpmText · ${String.format(Locale.US, "%.2f×", project.beatSpeed)}"
                        } else {
                            "Built-in Synth Beat or Vault .mp3/.wav"
                        }
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (project.hasBeatConfig) StudioSecondary else StudioOnSurfaceMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse Beat Sync" else "Expand Beat Sync",
                    tint = StudioTheme.colors.primaryText
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Synth Beat Preset (Zero-Vault)",
                            style = MaterialTheme.typography.labelMedium,
                            color = StudioOnSurfaceMuted
                        )
                        val isSynthActive = project.beatFilename.isBlank() && project.beatSynth != null
                        val activePreset = if (isSynthActive) project.beatSynth?.presetEnum else null
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = project.beatFilename.isBlank() && project.beatSynth == null,
                                onClick = { onSelectBeatSynthPreset(null) },
                                label = {
                                    Text(
                                        text = "Off",
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = StudioSurfaceElevated,
                                    selectedLabelColor = StudioOnSurface
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("synth_beat_preset_off")
                            )
                            BeatSynthPreset.entries.forEach { preset ->
                                FilterChip(
                                    selected = isSynthActive && activePreset == preset,
                                    onClick = { onSelectBeatSynthPreset(preset) },
                                    label = {
                                        Text(
                                            text = preset.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = StudioSecondary,
                                        selectedLabelColor = StudioBackground
                                    ),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("synth_beat_preset_${preset.jsonValue}")
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = onPickBeatClick,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("sync_pick_beat_btn")
                        ) {
                            Icon(Icons.Default.AudioFile, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = project.beatLabel ?: project.beatFilename.ifBlank { "Pick Beat (.mp3/.wav)" },
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (project.hasBeatConfig) {
                            IconButton(
                                onClick = onClearBeatClick,
                                modifier = Modifier.testTag("sync_clear_beat_btn")
                            ) {
                                Icon(Icons.Default.Clear, contentDescription = "Clear beat", tint = StudioError)
                            }
                        }
                    }

                    // Tap Tempo & 1-Tap Match BPM
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = {
                                val now = SystemClock.elapsedRealtime()
                                val prev = tapTimestamps.lastOrNull()
                                if (prev != null && now - prev > 2200L) {
                                    tapTimestamps.clear()
                                }
                                tapTimestamps.add(now)
                                while (tapTimestamps.size > 8) {
                                    tapTimestamps.removeAt(0)
                                }
                                if (tapTimestamps.size >= 2) {
                                    val spanMs = (tapTimestamps.last() - tapTimestamps.first()).toFloat()
                                    val avgMs = spanMs / (tapTimestamps.size - 1).toFloat()
                                    if (avgMs > 150f) {
                                        tappedBpm = (60_000f / avgMs).coerceIn(40f, 220f)
                                    }
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("beat_tap_tempo_btn")
                        ) {
                            Text(
                                text = tappedBpm?.let { "Tap Tempo (${it.roundToInt()} BPM)" } ?: "Tap Tempo",
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        val canMatchSpeed = tappedBpm != null && displayBpm > 0f
                        val canAssignBpm = tappedBpm != null && displayBpm <= 0f
                        Button(
                            onClick = {
                                val tBpm = tappedBpm ?: return@Button
                                if (displayBpm > 0f) {
                                    val matchedSpeed = (tBpm / displayBpm).coerceIn(0.85f, 1.15f)
                                    onUpdateBeatConfig(null, matchedSpeed, null, null, null)
                                } else {
                                    onUpdateBeatConfig(tBpm, null, null, null, null)
                                }
                            },
                            enabled = canMatchSpeed || canAssignBpm,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = StudioSecondary,
                                contentColor = StudioBackground
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("beat_match_bpm_btn")
                        ) {
                            Text(
                                text = if (canMatchSpeed) "Match BPM" else "Set Beat BPM",
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Beat Offset Nudge Row
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Beat Nudge (Downbeat Offset)", style = MaterialTheme.typography.labelMedium, color = StudioOnSurfaceMuted)
                            Text(
                                text = "${if (project.beatOffsetMs >= 0) "+" else ""}${project.beatOffsetMs} ms",
                                style = MaterialTheme.typography.labelMedium,
                                color = StudioSecondary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(-100L to "-100", -25L to "-25", 25L to "+25", 100L to "+100").forEach { (delta, lbl) ->
                                OutlinedButton(
                                    onClick = { onNudgeBeatOffsetMs(delta) },
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                        .testTag("beat_nudge_$delta")
                                ) {
                                    Text("${lbl}ms", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }

                    StudioSliderRow(
                        label = "Beat Tempo Speed",
                        valueText = String.format(Locale.US, "%.2f×", project.beatSpeed),
                        value = project.beatSpeed,
                        range = 0.85f..1.15f,
                        onValueChange = { onUpdateBeatConfig(null, it, null, null, null) },
                        testTag = "beat_speed_slider"
                    )

                    StudioSliderRow(
                        label = "Beat Volume",
                        valueText = "${(project.beatVolume * 100).roundToInt()}%",
                        value = project.beatVolume,
                        range = 0f..1.0f,
                        onValueChange = { onUpdateBeatConfig(null, null, null, it, null) },
                        testTag = "beat_volume_slider"
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Vocal Auto-Ducking", style = MaterialTheme.typography.bodyMedium, color = StudioOnSurface)
                            Text(
                                text = "Ducks beat slightly while acapella bars hit",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioOnSurfaceMuted
                            )
                        }
                        Switch(
                            checked = project.beatDucking,
                            onCheckedChange = { onUpdateBeatConfig(null, null, null, null, it) },
                            modifier = Modifier.testTag("beat_ducking_switch")
                        )
                    }

                    OutlinedButton(
                        onClick = onAuditionBeatSolo,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("audition_beat_solo_btn")
                    ) {
                        Icon(
                            imageVector = if (isAuditioningBeat) Icons.Default.Stop else Icons.Default.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isAuditioningBeat) "Stop Audition" else "Audition Beat (Solo 4s)",
                            maxLines = 1,
                            softWrap = false
                        )
                    }

                    // Pro Mixer & Vocal Rescue DSP
                    Text("Pro Master Bus & Vocal Rescue", style = MaterialTheme.typography.titleSmall, color = StudioOnSurface)
                    StudioSliderRow(
                        label = "Voice Gain (dB)",
                        valueText = String.format(Locale.US, "%+.1f dB", project.voiceGainDb),
                        value = project.voiceGainDb,
                        range = -6f..6f,
                        onValueChange = { onUpdateRhymeAudioMix(it, null, null, null, null, null, null, null, null) },
                        testTag = "rhyme_voice_gain_slider"
                    )
                    StudioSliderRow(
                        label = "Beat Boost (dB)",
                        valueText = String.format(Locale.US, "%+.1f dB", project.beatBoostDb),
                        value = project.beatBoostDb,
                        range = -6f..9f,
                        onValueChange = { onUpdateRhymeAudioMix(null, null, it, null, null, null, null, null, null) },
                        testTag = "rhyme_beat_boost_slider"
                    )
                    StudioSliderRow(
                        label = "SFX Level",
                        valueText = "${(project.sfxLevel * 100).roundToInt()}%",
                        value = project.sfxLevel,
                        range = 0f..1f,
                        onValueChange = { onUpdateRhymeAudioMix(null, null, null, it, null, null, null, null, null) },
                        testTag = "rhyme_sfx_level_slider"
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("FlipTop Mic Rescue", style = MaterialTheme.typography.bodyMedium, color = StudioOnSurface)
                            Text("HPF 95Hz + crowd boxiness cut + presence + de-ess", style = MaterialTheme.typography.labelSmall, color = StudioOnSurfaceMuted)
                        }
                        Switch(
                            checked = project.voiceRescue,
                            onCheckedChange = { onUpdateRhymeAudioMix(null, null, null, null, it, null, null, null, null) },
                            modifier = Modifier.testTag("rhyme_voice_rescue_switch")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Loop Tail Fade (0.25s)", style = MaterialTheme.typography.bodyMedium, color = StudioOnSurface)
                            Text("Smooth anti-click fade on final bars", style = MaterialTheme.typography.labelSmall, color = StudioOnSurfaceMuted)
                        }
                        Switch(
                            checked = project.loopTailFade,
                            onCheckedChange = { onUpdateRhymeAudioMix(null, null, null, null, null, it, null, null, null) },
                            modifier = Modifier.testTag("rhyme_loop_tail_fade_switch")
                        )
                    }

                    val activeSynth = project.beatSynth
                    if (activeSynth != null) {
                        Text("Beat Punch", style = MaterialTheme.typography.labelMedium, color = StudioOnSurfaceMuted)
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            BeatPunch.entries.forEach { punch ->
                                FilterChip(
                                    selected = activeSynth.beatPunch == punch,
                                    onClick = { onUpdateRhymeAudioMix(null, null, null, null, null, null, punch, null, null) },
                                    label = { Text(punch.label, maxLines = 1, softWrap = false) },
                                    modifier = Modifier.minimumInteractiveComponentSize().testTag("beat_punch_${punch.jsonValue}")
                                )
                            }
                        }

                        Text("Instrument Voice", style = MaterialTheme.typography.labelMedium, color = StudioOnSurfaceMuted)
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            InstrumentVoice.entries.forEach { voice ->
                                FilterChip(
                                    selected = activeSynth.resolvedInstrumentVoice == voice,
                                    onClick = { onUpdateRhymeAudioMix(null, null, null, null, null, null, null, voice, null) },
                                    label = { Text(voice.label, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                                    modifier = Modifier.minimumInteractiveComponentSize().testTag("beat_voice_${voice.jsonValue}")
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Re-entry FX (Sub Drop / Riser)", style = MaterialTheme.typography.bodyMedium, color = StudioOnSurface, modifier = Modifier.weight(1f))
                            Switch(
                                checked = activeSynth.reentryFx,
                                onCheckedChange = { onUpdateRhymeAudioMix(null, null, null, null, null, null, null, null, it) },
                                modifier = Modifier.testTag("beat_reentry_fx_switch")
                            )
                        }

                        val vaultAudio = remember(vaultItems) { vaultItems.filter { it.type == VaultMediaType.AUDIO } }
                        if (vaultAudio.isNotEmpty()) {
                            Text("Vault Drum Pack Samples", style = MaterialTheme.typography.labelMedium, color = StudioOnSurfaceMuted)
                            listOf(
                                "kick" to ("Kick" to activeSynth.kickSample),
                                "snare" to ("Snare" to activeSynth.snareSample),
                                "hat" to ("Hi-Hat" to activeSynth.hatSample),
                                "open_hat" to ("Open Hat" to activeSynth.openHatSample)
                            ).forEach { (slot, labelAndCurrent) ->
                                val (slotLabel, currentSample) = labelAndCurrent
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("$slotLabel:", style = MaterialTheme.typography.labelSmall, color = StudioOnSurfaceMuted)
                                    FilterChip(
                                        selected = currentSample.isBlank(),
                                        onClick = { onSelectBeatDrumSample(slot, "") },
                                        label = { Text("DSP Synth", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    )
                                    vaultAudio.forEach { audioItem ->
                                        FilterChip(
                                            selected = currentSample.equals(audioItem.displayName, ignoreCase = true),
                                            onClick = { onSelectBeatDrumSample(slot, audioItem.displayName) },
                                            label = { Text(audioItem.displayName, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Beat Drops / Breaks
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Beat Drops (${project.beatBreaks.size})",
                            style = MaterialTheme.typography.titleSmall,
                            color = StudioOnSurface
                        )
                        Button(
                            onClick = { onAddBeatBreakAt(clipTimeSec) },
                            colors = ButtonDefaults.buttonColors(containerColor = StudioPrimary, contentColor = StudioOnPrimary),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("add_beat_drop_btn")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Add Drop @ ${String.format(Locale.US, "%.1fs", clipTimeSec)}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    project.beatBreaks.forEachIndexed { idx, brk ->
                        BeatBreakRowEditor(
                            index = idx,
                            beatBreak = brk,
                            onUpdate = { s, e, r, sfx, fx -> onUpdateBeatBreak(brk.id, s, e, r, sfx, fx) },
                            onRemove = { onRemoveBeatBreak(brk.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BeatBreakRowEditor(
    index: Int,
    beatBreak: BeatBreak,
    onUpdate: (Double, Double, Double, String, String) -> Unit,
    onRemove: () -> Unit
) {
    var startStr by remember(beatBreak.id, beatBreak.startSec) {
        mutableStateOf(String.format(Locale.US, "%.2f", beatBreak.startSec))
    }
    var endStr by remember(beatBreak.id, beatBreak.endSec) {
        mutableStateOf(String.format(Locale.US, "%.2f", beatBreak.endSec))
    }
    var resumeStr by remember(beatBreak.id, beatBreak.resumeAtSec) {
        mutableStateOf(String.format(Locale.US, "%.2f", beatBreak.resumeAtSec))
    }
    var sfxStr by remember(beatBreak.id, beatBreak.sfx) {
        mutableStateOf(beatBreak.sfx)
    }

    Surface(
        color = StudioSurfaceElevated,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, StudioBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Drop #${index + 1}",
                    style = MaterialTheme.typography.labelLarge,
                    color = StudioPrimary,
                    fontWeight = FontWeight.Bold
                )
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.testTag("remove_beat_drop_$index")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Remove beat drop",
                        tint = StudioError
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedTextField(
                    value = startStr,
                    onValueChange = { txt ->
                        startStr = txt
                        txt.toDoubleOrNull()?.let { onUpdate(it, beatBreak.endSec, beatBreak.resumeAtSec, beatBreak.sfx, beatBreak.fx) }
                    },
                    label = { Text("Start (s)") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = endStr,
                    onValueChange = { txt ->
                        endStr = txt
                        txt.toDoubleOrNull()?.let { onUpdate(beatBreak.startSec, it, beatBreak.resumeAtSec, beatBreak.sfx, beatBreak.fx) }
                    },
                    label = { Text("End (s)") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = resumeStr,
                    onValueChange = { txt ->
                        resumeStr = txt
                        txt.toDoubleOrNull()?.let { onUpdate(beatBreak.startSec, beatBreak.endSec, it, beatBreak.sfx, beatBreak.fx) }
                    },
                    label = { Text("Resume (s)") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Drop FX",
                    style = MaterialTheme.typography.labelMedium,
                    color = StudioOnSurfaceMuted
                )
                FilterChip(
                    selected = !beatBreak.isTapeStop,
                    onClick = {
                        onUpdate(beatBreak.startSec, beatBreak.endSec, beatBreak.resumeAtSec, beatBreak.sfx, "fade")
                    },
                    label = { Text("Fade", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = StudioPrimary,
                        selectedLabelColor = StudioOnPrimary
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("beat_break_fx_fade_$index")
                )
                FilterChip(
                    selected = beatBreak.isTapeStop,
                    onClick = {
                        onUpdate(beatBreak.startSec, beatBreak.endSec, beatBreak.resumeAtSec, beatBreak.sfx, "tape_stop")
                    },
                    label = { Text("Tape Stop", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = StudioSecondary,
                        selectedLabelColor = StudioBackground
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("beat_break_fx_tape_stop_$index")
                )
            }
            OutlinedTextField(
                value = sfxStr,
                onValueChange = { txt ->
                    sfxStr = txt
                    onUpdate(beatBreak.startSec, beatBreak.endSec, beatBreak.resumeAtSec, txt, beatBreak.fx)
                },
                label = { Text("Drop SFX (optional cue or Vault file)") },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

