package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddToQueue
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import com.example.media.MediaVaultItem
import com.example.media.MediaVaultRepository
import com.example.media.VideoMediaInfo
import com.example.model.AspectRatioMode
import com.example.model.BrandPreset
import com.example.model.CardTheme
import com.example.model.CommentaryStyle
import com.example.model.PipCorner
import com.example.model.ProjectMode
import com.example.model.RankingBgmVibe
import com.example.model.RankingFlashStyle
import com.example.model.RankingFocusCallout
import com.example.model.RankingImpactFx
import com.example.model.RankingMemeOverlay
import com.example.model.RankingOrder
import com.example.model.RankingPostClipMeme
import com.example.model.RankingSfxEvent
import com.example.model.RankingStyle
import com.example.model.ReactionLayout
import com.example.model.RecapColorPreset
import com.example.model.RecapFitMode
import com.example.model.RecapFraming
import com.example.model.RhymeMode
import com.example.model.RhymeProject
import com.example.model.RhymeVideoFilter
import com.example.model.TimeRangeSec
import com.example.parser.RhymeJsonParser
import com.example.parser.RhymeTemplates
import com.example.render.HostArchetype
import com.example.render.HostStage
import com.example.render.HostTheme
import com.example.render.ViewportTexture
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StudioTabScreen(
    project: RhymeProject,
    videoInfo: VideoMediaInfo?,
    reactorVideoInfo: VideoMediaInfo?,
    vaultItems: List<MediaVaultItem>,
    brandPresets: List<BrandPreset>,
    currentPreviewTimeMs: Long,
    isSynthesizingTts: Boolean,
    jsonEditorText: String,
    jsonFeedback: String?,
    isJsonError: Boolean,
    jsonWarnings: List<String>,
    detectedEpisodesCount: Int,
    jsonAppliedCounter: Int,
    onSwitchMode: (ProjectMode) -> Unit,
    onApplyBrandPreset: (BrandPreset) -> Unit,
    onSaveDraft: () -> Unit,
    onPickVideoClick: () -> Unit,
    onPickReactorVideoClick: () -> Unit,
    onPickRankingVideoClick: (String) -> Unit,
    onPickVaultFilesClick: () -> Unit,
    onPickVaultFolderClick: () -> Unit,
    onPickRankingBgmFolderClick: () -> Unit = {},
    onBindVaultItem: (MediaVaultItem) -> Unit,
    onRemoveVaultItem: (String) -> Unit,
    onClearVaultIndex: () -> Unit,
    onAddVaultClipsToRanking: (List<MediaVaultItem>) -> Unit,
    onPickJsonFileClick: () -> Unit,
    onPickAudioClick: () -> Unit,
    onClearBgmClick: () -> Unit,
    onToggleReplacementAudio: (Boolean) -> Unit,
    onUpdateAudioStartMs: (Long) -> Unit,
    onUpdateIntroNarration: (String) -> Unit,
    onSynthesizeIntroTts: () -> Unit,
    onUpdateClipRange: (Long, Long) -> Unit,
    onUpdateHeader: (String, String, String, String) -> Unit,
    onUpdateCardTheme: (CardTheme) -> Unit,
    onUpdateSplitRatio: (Float) -> Unit,
    onUpdateFontScale: (Float) -> Unit,
    onUpdateShowUnderline: (Boolean) -> Unit,
    onUpdateFraming: (Float, Float, Float) -> Unit,
    onResetFraming: () -> Unit,
    onApplyFramingPreset: (String) -> Unit = {},
    onUpdateRhymeVisualSettings: (String?, RhymeMode?, Boolean, Boolean?, Int?, Boolean?, Boolean?) -> Unit = { _, _, _, _, _, _, _ -> },
    onApplyRhymeChannelPreset: () -> Unit = {},
    onPickBeatClick: () -> Unit,
    onClearBeatClick: () -> Unit,
    onUpdateBeatConfig: (Float?, Float?, Long?, Float?, Boolean?) -> Unit,
    onUpdateRhymeVisualFx: (RhymeVideoFilter, Boolean, String) -> Unit,
    onUpdateBrandHandle: (String, Boolean) -> Unit = { _, _ -> },
    onUpdateRecapConfig: (String, String, AspectRatioMode, RecapFraming, Boolean, RecapFitMode, Float, RecapColorPreset, Float) -> Unit,
    onUpdateRankingConfig: (String, String, RankingOrder, CommentaryStyle, RankingStyle, Int, String, String, Int, Boolean, Float, Float) -> Unit,
    onUpdateRankingFlashSfx: (String, Float) -> Unit,
    onToggleRankingSfxCutOnTransition: (Boolean) -> Unit,
    onToggleRankingCommentaryCaptions: (Boolean) -> Unit,
    onUpdateRankingHostConfig: (Boolean?, HostArchetype?, HostTheme?, Boolean, HostStage?, Boolean, Boolean?) -> Unit,
    onUpdateRankingOverdriveConfig: (Boolean?, Boolean?, Boolean?, Boolean?, ViewportTexture?, Boolean?) -> Unit,
    onToggleHeavyEditOverdriveAll: (Boolean) -> Unit,
    onUpdateRankingHygieneConfig: (Float?, Boolean?, Float?, Boolean?, Boolean?) -> Unit,
    onUpdateRankingV36Config: (RankingFlashStyle?, Boolean?, Boolean?, RankingBgmVibe?) -> Unit,
    onUpdateKineticBottomCaptions: (Boolean?) -> Unit = {},
    onUpdateRankingBrandWatermark: (String) -> Unit = {},
    onToggleRankingAutoVaultBgm: (Boolean) -> Unit = {},
    onUpdateRankingItemFocusCallout: (String, RankingFocusCallout?) -> Unit = { _, _ -> },
    focusCalloutPickingItemId: String? = null,
    onStartPickFocusCallout: (String) -> Unit = {},
    onUpdateRankingItemV36: (String, Boolean?, Int?, String?, String?, String?, Float?, Boolean?, Float?, String?, List<RankingMemeOverlay>?) -> Unit,
    onUpdateRankingItemV37: (String, Boolean?, RankingPostClipMeme?, Boolean) -> Unit = { _, _, _, _ -> },
    onUpdateRankingV38Config: (Float?, Boolean?, Boolean?) -> Unit = { _, _, _ -> },
    onUpdateRankingItemV38: (String, Float?, Float?, Float?, Boolean?, Boolean) -> Unit = { _, _, _, _, _, _ -> },
    regeneratingMemeKeys: Set<String> = emptySet(),
    onRegenerateRankingItemMeme: (String, Int) -> Unit = { _, _ -> },
    preflightWarnings: List<String> = emptyList(),
    onPrefetchRankingMemes: () -> Unit,
    onToggleRankingItemFlipH: (String) -> Unit,
    onAddRankingItem: () -> Unit,
    onRemoveRankingItem: (String) -> Unit,
    onUpdateRankingItem: (String, Int, String, Long, Long, Float, Float, Float, String) -> Unit,
    onUpdateRankingItemExtras: (String, Int, String, String?, Float) -> Unit,
    onUpdateRankingItemSfxEvents: (String, List<RankingSfxEvent>) -> Unit,
    onUpdateRankingItemCreatorFx: (String, RankingImpactFx, List<TimeRangeSec>) -> Unit,
    onUpdateReactionConfig: (String, String, ReactionLayout, Float, Boolean, PipCorner, Float) -> Unit,
    onUpdateReactionTiming: (Long, Long, Long) -> Unit,
    onUpdateReactionAudioAndFraming: (Float, Float, Float, Float, Float, Float) -> Unit,
    onJsonTextChanged: (String) -> Unit,
    onClearJsonClick: () -> Unit,
    onImportJsonClick: () -> Unit,
    onLoadSampleForMode: () -> Unit,
    onApplyPreset: (RhymeTemplates.TemplatePreset) -> Unit,
    onAddCurrentToBatch: () -> Unit,
    onAddAllEpisodesToBatch: () -> Unit,
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val isScrolledPastJson by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 1 }
    }
    val rankingBgmTrackCount = remember(vaultItems) {
        MediaVaultRepository.resolveRankingBgmTracks(vaultItems).size
    }

    // Step 3 Quick Settings accordions auto-collapse cleanly every time Apply JSON succeeds
    var framingExpanded by remember(jsonAppliedCounter) { mutableStateOf(false) }
    var audioExpanded by remember(jsonAppliedCounter) { mutableStateOf(false) }
    var brandExpanded by remember(jsonAppliedCounter) { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize()) {
        // Always-pinned JSON Quick Bar at the very top (never needs scrolling down to Clear/Paste/Apply)
        Surface(
            color = StudioSurfaceElevated,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = StudioPrimary.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, StudioPrimary.copy(alpha = 0.40f)),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .clickable {
                            coroutineScope.launch { listState.animateScrollToItem(1) }
                        }
                        .testTag("pinned_json_scroll_top_btn")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (isScrolledPastJson) {
                            Icon(
                                imageVector = Icons.Default.ArrowUpward,
                                contentDescription = "Scroll to JSON box",
                                tint = StudioTheme.colors.primaryText,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Text(
                            text = if (jsonEditorText.isBlank()) "JSON Empty" else "JSON (${jsonEditorText.lines().size}L)",
                            style = MaterialTheme.typography.labelMedium,
                            color = StudioTheme.colors.primaryText,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                OutlinedButton(
                    onClick = {
                        val pasted = clipboard.getText()?.text
                        if (pasted.isNullOrBlank()) {
                            onNotify("Clipboard is empty")
                        } else {
                            onJsonTextChanged(pasted)
                            onNotify("Pasted JSON from clipboard")
                            coroutineScope.launch { listState.animateScrollToItem(1) }
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .defaultMinSize(minWidth = 48.dp, minHeight = 40.dp)
                        .testTag("pinned_paste_json_btn")
                ) {
                    Icon(Icons.Default.ContentPaste, contentDescription = "Paste JSON", tint = StudioSecondary, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Paste", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                }

                OutlinedButton(
                    onClick = {
                        onClearJsonClick()
                        coroutineScope.launch { listState.animateScrollToItem(1) }
                    },
                    border = BorderStroke(1.dp, StudioError.copy(alpha = 0.55f)),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .defaultMinSize(minWidth = 48.dp, minHeight = 40.dp)
                        .testTag("pinned_clear_json_btn")
                ) {
                    Icon(Icons.Default.DeleteSweep, contentDescription = "Clear JSON", tint = StudioError, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Clear", style = MaterialTheme.typography.labelSmall, color = StudioError, maxLines = 1, softWrap = false)
                }

                Button(
                    onClick = onImportJsonClick,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StudioPrimary,
                        contentColor = StudioOnPrimary
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .defaultMinSize(minWidth = 48.dp, minHeight = 40.dp)
                        .testTag("pinned_apply_json_btn")
                ) {
                    Text("Apply", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }
            }
        }
        HorizontalDivider(color = StudioBorder)

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // ============================================================
            // MODE SELECTOR (COMPACT TOP STRIP)
            // ============================================================
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = StudioSurface),
                    border = BorderStroke(1.dp, StudioBorder),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ProjectMode.entries.forEach { mode ->
                            FilterChip(
                                selected = project.mode == mode,
                                onClick = { onSwitchMode(mode) },
                                label = {
                                    Text(
                                        text = mode.label,
                                        fontWeight = if (project.mode == mode) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = StudioPrimary,
                                    selectedLabelColor = StudioOnPrimary
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("mode_chip_${mode.jsonValue}")
                            )
                        }
                    }
                }
            }

            // ============================================================
            // STEP 1 — SCRIPT & JSON (ALWAYS AT THE TOP)
            // ============================================================
            item {
                StepSectionHeader(
                    stepNumber = "STEP 1",
                    title = "Script & JSON"
                )
            }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = StudioSurface),
                border = BorderStroke(1.dp, StudioBorder),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedButton(
                            onClick = onPickJsonFileClick,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .defaultMinSize(minWidth = 48.dp, minHeight = 42.dp)
                                .testTag("import_json_file_btn")
                        ) {
                            Icon(Icons.Default.FolderOpen, contentDescription = "Import .json file", tint = StudioTheme.colors.primaryText, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("File", maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(
                            onClick = {
                                val pasted = clipboard.getText()?.text
                                if (pasted.isNullOrBlank()) {
                                    onNotify("Clipboard is empty")
                                } else {
                                    onJsonTextChanged(pasted)
                                    onNotify("Pasted JSON from clipboard")
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .defaultMinSize(minWidth = 48.dp, minHeight = 42.dp)
                                .testTag("paste_json_button")
                        ) {
                            Icon(Icons.Default.ContentPaste, contentDescription = "Paste JSON", tint = StudioSecondary, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Paste", maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(jsonEditorText))
                                onNotify("Copied project JSON")
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .defaultMinSize(minWidth = 48.dp, minHeight = 42.dp)
                                .testTag("copy_json_button")
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "Copy JSON", tint = StudioOnSurfaceMuted, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Copy", maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(
                            onClick = onClearJsonClick,
                            border = BorderStroke(1.dp, StudioError.copy(alpha = 0.55f)),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .defaultMinSize(minWidth = 48.dp, minHeight = 42.dp)
                                .testTag("clear_json_button")
                        ) {
                            Icon(Icons.Default.DeleteSweep, contentDescription = "Clear JSON", tint = StudioError, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Clear", color = StudioError, maxLines = 1, softWrap = false)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onLoadSampleForMode,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("load_sample_verse_btn")
                        ) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Load Sample", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(RhymeJsonParser.aiSchemaForMode(project.mode)))
                                onNotify("Copied ${project.mode.label} AI Schema")
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("copy_ai_schema_btn")
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("AI Schema", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    OutlinedTextField(
                        value = jsonEditorText,
                        onValueChange = onJsonTextChanged,
                        label = { Text("JSON ({...}, episodes[], or [{...}])") },
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        minLines = 5,
                        maxLines = 10,
                        isError = isJsonError,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("json_editor_input")
                    )

                    if (!jsonFeedback.isNullOrBlank()) {
                        Text(
                            text = jsonFeedback,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (isJsonError) StudioError else StudioSuccess
                        )
                    }

                    if (jsonWarnings.isNotEmpty()) {
                        Surface(
                            color = StudioPrimary.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, StudioPrimary.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("json_warnings_banner")
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.WarningAmber,
                                        contentDescription = null,
                                        tint = StudioTheme.colors.primaryText,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "JSON Validator Hints (${jsonWarnings.size})",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = StudioTheme.colors.primaryText,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                jsonWarnings.forEach { warning ->
                                    Text(
                                        text = "• $warning",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = StudioOnSurface
                                    )
                                }
                            }
                        }
                    }

                    if (detectedEpisodesCount > 1) {
                        Surface(
                            color = StudioSecondary.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, StudioSecondary.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("multi_episode_banner")
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Layers,
                                        contentDescription = null,
                                        tint = StudioSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Detected $detectedEpisodesCount Episodes — Ready for Batch Queue",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = StudioSecondary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Button(
                                    onClick = onAddAllEpisodesToBatch,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = StudioSecondary,
                                        contentColor = StudioOnPrimary
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("add_all_episodes_batch_btn")
                                ) {
                                    Icon(Icons.Default.AddToQueue, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Add All $detectedEpisodesCount to Batch Queue", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onImportJsonClick,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = StudioPrimary,
                                contentColor = StudioOnPrimary
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("apply_json_button")
                        ) {
                            Text("Apply JSON", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = onAddCurrentToBatch,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("add_to_batch_button")
                        ) {
                            Icon(Icons.Default.AddToQueue, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Add to Batch", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        if (project.mode == ProjectMode.RANKING && preflightWarnings.isNotEmpty()) {
            item {
                RankingPreflightWarningsBanner(
                    warnings = preflightWarnings,
                    testTag = "studio_ranking_preflight_banner"
                )
            }
        }

        // ============================================================
        // STEP 2 — MEDIA VAULT & SOURCE CLIPS
        // ============================================================
        item {
            StepSectionHeader(
                stepNumber = "STEP 2",
                title = "Media Vault & Source Clips"
            )
        }

        item {
            VaultReferenceCard(
                vaultItems = vaultItems,
                missingMediaWarnings = project.missingMediaWarnings,
                onPickVaultFilesClick = onPickVaultFilesClick,
                onPickVaultFolderClick = onPickVaultFolderClick,
                onPickRankingBgmFolderClick = onPickRankingBgmFolderClick,
                onBindVaultItem = onBindVaultItem,
                onRemoveVaultItem = onRemoveVaultItem,
                onClearVaultIndex = onClearVaultIndex,
                onNotify = onNotify
            )
        }

        item {
            when (project.mode) {
                ProjectMode.RHYME_CHECK -> RhymeCheckSourceSection(
                    project = project,
                    videoInfo = videoInfo,
                    currentPreviewTimeMs = currentPreviewTimeMs,
                    onPickVideoClick = onPickVideoClick,
                    onUpdateClipRange = onUpdateClipRange
                )
                ProjectMode.MOVIE_RECAP -> MovieRecapSourceSection(
                    project = project,
                    videoInfo = videoInfo,
                    onPickVideoClick = onPickVideoClick
                )
                ProjectMode.RANKING -> RankingSourceSection(
                    project = project,
                    videoInfo = videoInfo,
                    vaultItems = vaultItems,
                    onPickVideoClick = onPickVideoClick,
                    onPickRankingVideoClick = onPickRankingVideoClick,
                    onAddVaultClipsToRanking = onAddVaultClipsToRanking,
                    onAddRankingItem = onAddRankingItem,
                    onRemoveRankingItem = onRemoveRankingItem,
                    onUpdateRankingItem = onUpdateRankingItem,
                    onUpdateRankingItemExtras = onUpdateRankingItemExtras,
                    onUpdateRankingItemSfxEvents = onUpdateRankingItemSfxEvents,
                    onUpdateRankingItemCreatorFx = onUpdateRankingItemCreatorFx,
                    onUpdateRankingItemV36 = onUpdateRankingItemV36,
                    onUpdateRankingItemFocusCallout = onUpdateRankingItemFocusCallout,
                    focusCalloutPickingItemId = focusCalloutPickingItemId,
                    onStartPickFocusCallout = onStartPickFocusCallout,
                    onUpdateRankingItemV37 = onUpdateRankingItemV37,
                    onUpdateRankingItemV38 = onUpdateRankingItemV38,
                    regeneratingMemeKeys = regeneratingMemeKeys,
                    onRegenerateRankingItemMeme = onRegenerateRankingItemMeme,
                    onPrefetchRankingMemes = onPrefetchRankingMemes,
                    onToggleRankingItemFlipH = onToggleRankingItemFlipH
                )
                ProjectMode.REACTION -> ReactionSourceSection(
                    project = project,
                    videoInfo = videoInfo,
                    reactorVideoInfo = reactorVideoInfo,
                    onPickVideoClick = onPickVideoClick,
                    onPickReactorVideoClick = onPickReactorVideoClick,
                    onUpdateReactionTiming = onUpdateReactionTiming
                )
            }
        }

        // ============================================================
        // STEP 3 — QUICK SETTINGS (COLLAPSIBLE ACCORDIONS)
        // ============================================================
        item {
            StepSectionHeader(
                stepNumber = "STEP 3",
                title = "Quick Settings"
            )
        }

        item {
            StudioAccordionCard(
                title = "Framing & Style",
                subtitle = when (project.mode) {
                    ProjectMode.RHYME_CHECK -> "${project.cardTheme.label} · ${project.videoFilter.label} · Split ${(project.splitRatio * 100).toInt()}%"
                    ProjectMode.MOVIE_RECAP -> "${project.recapAspectRatio.label} · ${project.recapColorPreset.label} · ${project.recapFitMode.label}"
                    ProjectMode.RANKING -> buildString {
                        append("${project.rankingStyle.label} · ${project.rankingOrder.label} · Flash ${project.rankingFlashMs}ms")
                        if (project.hostMascotEnabled) append(" · ${project.hostArchetype.label}")
                        if (project.hostRoamingEnabled || project.autoTeaserEnabled || project.freezeSpotlightEnabled || project.cardTakeoverEnabled) {
                            append(" · Overdrive V3.5")
                        } else if (project.heavyEditPolish) {
                            append(" · Heavy-Edit")
                        }
                        if (project.flashStyle == RankingFlashStyle.WHITE_BLOOM) append(" · White Bloom")
                        if (project.showEmptyRankSlots) append(" · Empty Slots")
                        if (project.cleanMinimalFrame) append(" · Clean Minimal")
                    }
                    ProjectMode.REACTION -> "${project.reactionLayout.label} · ${if (project.swapPositions) "Swapped" else "Standard"}"
                },
                expanded = framingExpanded,
                onToggle = { framingExpanded = !framingExpanded },
                testTag = "accordion_framing_style"
            ) {
                FramingStyleAccordionContent(
                    project = project,
                    onUpdateHeader = onUpdateHeader,
                    onUpdateCardTheme = onUpdateCardTheme,
                    onUpdateSplitRatio = onUpdateSplitRatio,
                    onUpdateFontScale = onUpdateFontScale,
                    onUpdateShowUnderline = onUpdateShowUnderline,
                    onUpdateFraming = onUpdateFraming,
                    onResetFraming = onResetFraming,
                    onApplyFramingPreset = onApplyFramingPreset,
                    onUpdateRhymeVisualSettings = onUpdateRhymeVisualSettings,
                    onApplyRhymeChannelPreset = onApplyRhymeChannelPreset,
                    onUpdateRecapConfig = onUpdateRecapConfig,
                    onUpdateRankingConfig = onUpdateRankingConfig,
                    onToggleRankingCommentaryCaptions = onToggleRankingCommentaryCaptions,
                    onUpdateRankingHostConfig = onUpdateRankingHostConfig,
                    onUpdateRankingOverdriveConfig = onUpdateRankingOverdriveConfig,
                    onToggleHeavyEditOverdriveAll = onToggleHeavyEditOverdriveAll,
                    onUpdateRankingHygieneConfig = onUpdateRankingHygieneConfig,
                    onUpdateRankingV36Config = onUpdateRankingV36Config,
                    onUpdateKineticBottomCaptions = onUpdateKineticBottomCaptions,
                    onUpdateRankingBrandWatermark = onUpdateRankingBrandWatermark,
                    onUpdateRankingV38Config = onUpdateRankingV38Config,
                    onUpdateReactionConfig = onUpdateReactionConfig,
                    onUpdateRhymeVisualFx = onUpdateRhymeVisualFx,
                    onUpdateBrandHandle = onUpdateBrandHandle
                )
            }
        }

        item {
            StudioAccordionCard(
                title = "Audio, BGM & SFX",
                subtitle = when (project.mode) {
                    ProjectMode.RHYME_CHECK -> buildString {
                        append(if (project.useReplacementAudio) project.replacementAudioLabel ?: "Custom audio" else "Original audio")
                        if (project.hasBeatConfig) {
                            append(" · Beat ${(project.beatVolume * 100).toInt()}%")
                        }
                    }
                    ProjectMode.MOVIE_RECAP -> "${project.bgmLabel ?: "No BGM"} · BGM ${(project.bgmVolume * 100).toInt()}% · SFX ${(project.sfxVolume * 100).toInt()}%"
                    ProjectMode.RANKING -> buildString {
                        append(if (project.rankingSfxCutOnTransition) "Cut-Fade ON" else "Cut-Fade OFF")
                        append(" · ")
                        append(project.rankingFlashSfx.ifBlank { "No transition SFX" })
                        if (project.usesAutoVaultBgm) {
                            append(" · Vault BGM ($rankingBgmTrackCount)")
                        } else if (project.autoProceduralBgm && project.bgmUri == null) {
                            append(" · Auto BGM")
                            if (project.bgmVibe != RankingBgmVibe.DEFAULT) append(" (${project.bgmVibe.label})")
                        }
                        if (project.clipPlaybackSpeed > 1.001f) append(" · ${String.format(java.util.Locale.US, "%.2f×", project.clipPlaybackSpeed)}")
                        if (project.clipAntiMusicEq) append(" · Anti-Music EQ")
                    }
                    ProjectMode.REACTION -> "Source ${(project.sourceVolume * 100).toInt()}% · Reactor ${(project.reactorVolume * 100).toInt()}%"
                },
                expanded = audioExpanded,
                onToggle = { audioExpanded = !audioExpanded },
                testTag = "accordion_audio_sfx"
            ) {
                AudioBgmSfxAccordionContent(
                    project = project,
                    isSynthesizingTts = isSynthesizingTts,
                    onPickAudioClick = onPickAudioClick,
                    onClearBgmClick = onClearBgmClick,
                    onToggleReplacementAudio = onToggleReplacementAudio,
                    onUpdateAudioStartMs = onUpdateAudioStartMs,
                    onUpdateIntroNarration = onUpdateIntroNarration,
                    onSynthesizeIntroTts = onSynthesizeIntroTts,
                    onPickBeatClick = onPickBeatClick,
                    onClearBeatClick = onClearBeatClick,
                    onUpdateBeatConfig = onUpdateBeatConfig,
                    onUpdateRhymeVisualFx = onUpdateRhymeVisualFx,
                    onUpdateRecapConfig = onUpdateRecapConfig,
                    onUpdateRankingConfig = onUpdateRankingConfig,
                    onUpdateRankingFlashSfx = onUpdateRankingFlashSfx,
                    onToggleRankingSfxCutOnTransition = onToggleRankingSfxCutOnTransition,
                    onUpdateRankingOverdriveConfig = onUpdateRankingOverdriveConfig,
                    onUpdateRankingHygieneConfig = onUpdateRankingHygieneConfig,
                    onUpdateRankingV36Config = onUpdateRankingV36Config,
                    onToggleRankingAutoVaultBgm = onToggleRankingAutoVaultBgm,
                    onPickRankingBgmFolderClick = onPickRankingBgmFolderClick,
                    rankingBgmTrackCount = rankingBgmTrackCount,
                    onUpdateRankingV38Config = onUpdateRankingV38Config,
                    onUpdateReactionAudioAndFraming = onUpdateReactionAudioAndFraming
                )
            }
        }

        item {
            StudioAccordionCard(
                title = "Brand Presets & Drafts",
                subtitle = "${brandPresets.size} saved preset(s) · Watermark ${project.watermark.ifBlank { "None" }}",
                expanded = brandExpanded,
                onToggle = { brandExpanded = !brandExpanded },
                testTag = "accordion_brand_drafts"
            ) {
                BrandDraftAccordionContent(
                    project = project,
                    brandPresets = brandPresets,
                    onApplyBrandPreset = onApplyBrandPreset,
                    onSaveDraft = onSaveDraft
                )
            }
        }
        }
    }
}

@Composable
private fun StepSectionHeader(
    stepNumber: String,
    title: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            color = StudioPrimary.copy(alpha = 0.16f),
            shape = RoundedCornerShape(6.dp),
            border = BorderStroke(1.dp, StudioPrimary.copy(alpha = 0.45f))
        ) {
            Text(
                text = stepNumber,
                style = MaterialTheme.typography.labelSmall,
                color = StudioTheme.colors.primaryText,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = StudioOnSurface,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
internal fun StudioSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    testTag: String
) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(text = label, style = MaterialTheme.typography.bodyMedium, color = StudioOnSurface)
            Text(text = valueText, style = MaterialTheme.typography.labelMedium, color = StudioSecondary)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = StudioPrimary,
                activeTrackColor = StudioPrimary,
                inactiveTrackColor = StudioSurfaceElevated
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}
