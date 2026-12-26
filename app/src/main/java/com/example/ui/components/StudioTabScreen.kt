package com.example.ui.components

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddToQueue
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.media.MediaVaultItem
import com.example.media.VideoMediaInfo
import com.example.model.AspectRatioMode
import com.example.model.BrandPreset
import com.example.model.CardTheme
import com.example.model.CommentaryStyle
import com.example.model.PipCorner
import com.example.model.ProjectMode
import com.example.model.RankingOrder
import com.example.model.RankingStyle
import com.example.model.ReactionLayout
import com.example.model.RecapColorPreset
import com.example.model.RecapFitMode
import com.example.model.RecapFraming
import com.example.model.RhymeProject
import com.example.parser.RhymeJsonParser
import com.example.parser.RhymeTemplates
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
    onSwitchMode: (ProjectMode) -> Unit,
    onApplyBrandPreset: (BrandPreset) -> Unit,
    onSaveDraft: () -> Unit,
    onPickVideoClick: () -> Unit,
    onPickReactorVideoClick: () -> Unit,
    onPickRankingVideoClick: (String) -> Unit,
    onPickVaultFilesClick: () -> Unit,
    onPickVaultFolderClick: () -> Unit,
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
    onUpdateRecapConfig: (String, String, AspectRatioMode, RecapFraming, Boolean, RecapFitMode, Float, RecapColorPreset, Float) -> Unit,
    onUpdateRankingConfig: (String, String, RankingOrder, CommentaryStyle, RankingStyle, Int, String, String, Int, Boolean, Float, Float) -> Unit,
    onAddRankingItem: () -> Unit,
    onRemoveRankingItem: (String) -> Unit,
    onUpdateRankingItem: (String, Int, String, Long, Long, Float, Float, Float, String) -> Unit,
    onUpdateRankingItemExtras: (String, Int, String, String?, Float) -> Unit,
    onUpdateReactionConfig: (String, String, ReactionLayout, Float, Boolean, PipCorner, Float) -> Unit,
    onUpdateReactionTiming: (Long, Long, Long) -> Unit,
    onUpdateReactionAudioAndFraming: (Float, Float, Float, Float, Float, Float) -> Unit,
    onJsonTextChanged: (String) -> Unit,
    onClearJsonClick: () -> Unit,
    onImportJsonClick: () -> Unit,
    onLoadSampleForMode: () -> Unit,
    onApplyPreset: (RhymeTemplates.TemplatePreset) -> Unit,
    onAddCurrentToBatch: () -> Unit,
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 0. Studio Mode Switcher & 1-Tap Brand Presets
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = StudioSurface),
                border = BorderStroke(1.dp, StudioBorder),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Studio Mode",
                            style = MaterialTheme.typography.titleSmall,
                            color = StudioOnSurface
                        )
                        TextButton(
                            onClick = onSaveDraft,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("save_draft_btn")
                        ) {
                            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Save Draft", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ProjectMode.entries.forEach { mode ->
                            FilterChip(
                                selected = project.mode == mode,
                                onClick = { onSwitchMode(mode) },
                                label = { Text(mode.label, maxLines = 1, softWrap = false) },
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
                    if (brandPresets.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Brand:", style = MaterialTheme.typography.labelSmall, color = StudioOnSurfaceMuted)
                            brandPresets.forEach { preset ->
                                FilterChip(
                                    selected = project.watermark == preset.watermark && project.cardTheme == preset.cardTheme,
                                    onClick = { onApplyBrandPreset(preset) },
                                    label = { Text(preset.name, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = StudioSecondary,
                                        selectedLabelColor = StudioOnPrimary
                                    ),
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                )
                            }
                        }
                    }
                }
            }
        }

        // 1. Mode-Specific Source Picker & Auto-Cut Setup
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
                    onPickVideoClick = onPickVideoClick,
                    onPickAudioClick = onPickAudioClick,
                    onClearBgmClick = onClearBgmClick,
                    onUpdateRecapConfig = onUpdateRecapConfig
                )
                ProjectMode.RANKING -> RankingSourceSection(
                    project = project,
                    videoInfo = videoInfo,
                    vaultItems = vaultItems,
                    onPickVideoClick = onPickVideoClick,
                    onPickAudioClick = onPickAudioClick,
                    onClearBgmClick = onClearBgmClick,
                    onPickRankingVideoClick = onPickRankingVideoClick,
                    onAddVaultClipsToRanking = onAddVaultClipsToRanking,
                    onUpdateRankingConfig = onUpdateRankingConfig,
                    onAddRankingItem = onAddRankingItem,
                    onRemoveRankingItem = onRemoveRankingItem,
                    onUpdateRankingItem = onUpdateRankingItem,
                    onUpdateRankingItemExtras = onUpdateRankingItemExtras
                )
                ProjectMode.REACTION -> ReactionSourceSection(
                    project = project,
                    videoInfo = videoInfo,
                    reactorVideoInfo = reactorVideoInfo,
                    onPickVideoClick = onPickVideoClick,
                    onPickReactorVideoClick = onPickReactorVideoClick,
                    onUpdateReactionConfig = onUpdateReactionConfig,
                    onUpdateReactionTiming = onUpdateReactionTiming,
                    onUpdateReactionAudioAndFraming = onUpdateReactionAudioAndFraming
                )
            }
        }

        // 1b. Zero-Copy Bulk Reference Vault
        item {
            VaultReferenceCard(
                vaultItems = vaultItems,
                missingMediaWarnings = project.missingMediaWarnings,
                onPickVaultFilesClick = onPickVaultFilesClick,
                onPickVaultFolderClick = onPickVaultFolderClick,
                onBindVaultItem = onBindVaultItem,
                onRemoveVaultItem = onRemoveVaultItem,
                onClearVaultIndex = onClearVaultIndex,
                onNotify = onNotify
            )
        }

        // 2. Dynamic JSON Script Editor (All 4 Modes)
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
                    Text(
                        text = "2. ${project.mode.label} JSON Script",
                        style = MaterialTheme.typography.titleSmall,
                        color = StudioOnSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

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
                                .defaultMinSize(minWidth = 48.dp, minHeight = 40.dp)
                                .testTag("import_json_file_btn")
                        ) {
                            Icon(Icons.Default.FolderOpen, contentDescription = "Import .json file", tint = StudioPrimary, modifier = Modifier.size(16.dp))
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
                                .defaultMinSize(minWidth = 48.dp, minHeight = 40.dp)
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
                                .defaultMinSize(minWidth = 48.dp, minHeight = 40.dp)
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
                                .defaultMinSize(minWidth = 48.dp, minHeight = 40.dp)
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
                        label = { Text("JSON ({...} or [{...}], markdown fences auto-stripped)") },
                        textStyle = MaterialTheme.typography.bodySmall,
                        minLines = 5,
                        maxLines = 10,
                        isError = isJsonError,
                        modifier = Modifier.fillMaxWidth().testTag("json_editor_input")
                    )

                    if (!jsonFeedback.isNullOrBlank()) {
                        Text(
                            text = jsonFeedback,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (isJsonError) StudioError else StudioSuccess
                        )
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
                            Text("Apply JSON", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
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

        // 3. Visual & Audio Controls (for Rhyme Check; other modes place controls inside Section 1 & Preview Tab)
        if (project.mode == ProjectMode.RHYME_CHECK) {
            item {
                RhymeCheckVisualControlsSection(
                    project = project,
                    isSynthesizingTts = isSynthesizingTts,
                    onPickAudioClick = onPickAudioClick,
                    onToggleReplacementAudio = onToggleReplacementAudio,
                    onUpdateAudioStartMs = onUpdateAudioStartMs,
                    onUpdateIntroNarration = onUpdateIntroNarration,
                    onSynthesizeIntroTts = onSynthesizeIntroTts,
                    onUpdateHeader = onUpdateHeader,
                    onUpdateCardTheme = onUpdateCardTheme,
                    onUpdateSplitRatio = onUpdateSplitRatio,
                    onUpdateFontScale = onUpdateFontScale,
                    onUpdateShowUnderline = onUpdateShowUnderline,
                    onUpdateFraming = onUpdateFraming,
                    onResetFraming = onResetFraming
                )
            }
        }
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
