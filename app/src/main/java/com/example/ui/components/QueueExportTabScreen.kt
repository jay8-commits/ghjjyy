package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddToQueue
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.export.ExportUiState
import com.example.model.BatchExportStatus
import com.example.model.BatchQueueItem
import com.example.model.ExportBitrate
import com.example.model.ExportFrameRate
import com.example.model.ProjectMode
import com.example.model.RhymeProject
import com.example.parser.RhymeJsonParser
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

@Composable
fun QueueExportTabScreen(
    project: RhymeProject,
    batchQueue: List<BatchQueueItem>,
    bitrate: ExportBitrate,
    frameRate: ExportFrameRate,
    exportSrtEnabled: Boolean,
    stripExportMetadata: Boolean,
    exportState: ExportUiState,
    onSelectBitrate: (ExportBitrate) -> Unit,
    onSelectFrameRate: (ExportFrameRate) -> Unit,
    onToggleExportSrt: (Boolean) -> Unit,
    onToggleStripExportMetadata: (Boolean) -> Unit,
    onAddCurrentToBatch: () -> Unit,
    onLoadQueueItem: (BatchQueueItem) -> Unit,
    onRemoveQueueItem: (String) -> Unit,
    onClearCompletedQueue: () -> Unit,
    onExportNowClick: () -> Unit,
    onExportQueueClick: () -> Unit,
    onCancelExportClick: () -> Unit,
    onShareExportedUri: (String) -> Unit,
    onClearDiagnosticLog: () -> Unit,
    onNotify: (String) -> Unit,
    preflightWarnings: List<String> = emptyList(),
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (project.mode == ProjectMode.RANKING && preflightWarnings.isNotEmpty()) {
            item {
                RankingPreflightWarningsBanner(
                    warnings = preflightWarnings,
                    testTag = "export_ranking_preflight_banner"
                )
            }
        }

        // 1. Export Quality & Action Card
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
                    val aspect = project.outputAspectRatio
                    Text(
                        text = "Hardware ${aspect.label} Export (${aspect.width}×${aspect.height} H.264/AAC)",
                        style = MaterialTheme.typography.titleSmall,
                        color = StudioOnSurface,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "${project.mode.label} · ${project.title} (${RhymeJsonParser.formatMsToTimestamp(project.clipDurationMs)})",
                        style = MaterialTheme.typography.bodyMedium,
                        color = StudioSecondary
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ExportBitrate.entries.forEach { option ->
                            FilterChip(
                                selected = bitrate == option,
                                onClick = { onSelectBitrate(option) },
                                label = { Text(option.label, maxLines = 1, softWrap = false) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = StudioPrimary,
                                    selectedLabelColor = StudioOnPrimary
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("bitrate_${option.name}")
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ExportFrameRate.entries.forEach { option ->
                            FilterChip(
                                selected = frameRate == option,
                                onClick = { onSelectFrameRate(option) },
                                label = { Text(option.label, maxLines = 1, softWrap = false) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = StudioSecondary,
                                    selectedLabelColor = StudioBackground
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("fps_${option.name}")
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Export .SRT Subtitles", style = MaterialTheme.typography.bodyMedium, color = StudioOnSurface)
                            Text(
                                text = "Saves sidecar .srt in Downloads/ViralCutStudio",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioOnSurfaceMuted
                            )
                        }
                        Switch(
                            checked = exportSrtEnabled,
                            onCheckedChange = onToggleExportSrt,
                            modifier = Modifier.testTag("export_srt_switch")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Strip Export Metadata (Clean MP4)", style = MaterialTheme.typography.bodyMedium, color = StudioOnSurface)
                            Text(
                                text = "Removes timestamps, GPS, XMP & encoder tags on export",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioOnSurfaceMuted
                            )
                        }
                        Switch(
                            checked = stripExportMetadata,
                            onCheckedChange = onToggleStripExportMetadata,
                            modifier = Modifier.testTag("strip_export_metadata_switch")
                        )
                    }

                    if (exportState.isExporting) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Rendering ${exportState.currentItemIndex}/${exportState.totalItems}",
                                style = MaterialTheme.typography.titleSmall,
                                color = StudioPrimary
                            )
                            Text(
                                text = "${exportState.currentProgress}%",
                                style = MaterialTheme.typography.titleMedium,
                                color = StudioPrimary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (exportState.currentTitle.isNotBlank()) {
                            Text(
                                text = exportState.currentTitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = StudioOnSurfaceMuted
                            )
                        }
                        LinearProgressIndicator(
                            progress = { exportState.currentProgress / 100f },
                            color = StudioPrimary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                        )
                        OutlinedButton(
                            onClick = onCancelExportClick,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("cancel_export_button")
                        ) {
                            Icon(Icons.Default.Cancel, contentDescription = stringResource(R.string.cd_cancel_export), modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Cancel Export", maxLines = 1, softWrap = false)
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onExportNowClick,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = StudioPrimary,
                                    contentColor = StudioOnPrimary
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("export_mp4_button")
                            ) {
                                Icon(Icons.Default.MovieCreation, contentDescription = stringResource(R.string.cd_export_video), modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Export Now", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = onAddCurrentToBatch,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("queue_current_btn")
                            ) {
                                Icon(Icons.Default.AddToQueue, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Queue", maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    if (!exportState.lastError.isNullOrBlank()) {
                        Text(
                            text = exportState.lastError,
                            style = MaterialTheme.typography.bodyMedium,
                            color = StudioError
                        )
                    }

                    val completedUri = exportState.lastCompletedUri
                    val completedName = exportState.lastCompletedName
                    if (!exportState.isExporting && completedUri != null && completedName != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = StudioSuccess, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = completedName,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = StudioSuccess
                                        )
                                    }
                                    IconButton(onClick = { onShareExportedUri(completedUri) }) {
                                        Icon(Icons.Default.Share, contentDescription = stringResource(R.string.cd_share_video), tint = StudioPrimary)
                                    }
                                }
                                if (project.mode == ProjectMode.RHYME_CHECK) {
                                    OutlinedButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(project.formatUploadCaptionWithLegend()))
                                            onNotify("Copied upload caption + pinned legend")
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("copy_upload_caption_btn")
                                    ) {
                                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "Copy Upload Caption + Pinned Legend",
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Batch Queue
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Batch Queue (${batchQueue.size} cuts)",
                    style = MaterialTheme.typography.titleSmall,
                    color = StudioOnSurface
                )
                if (batchQueue.any { it.status == BatchExportStatus.COMPLETED || it.status == BatchExportStatus.CANCELLED }) {
                    TextButton(onClick = onClearCompletedQueue) {
                        Text("Clear Done")
                    }
                }
            }
        }

        if (batchQueue.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = StudioSurface),
                    border = BorderStroke(1.dp, StudioBorder),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(
                        text = "Queue multiple rounds (Round 1, Round 2, Round 3) from one 30-min video via JSON arrays or the Queue button above.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = StudioOnSurfaceMuted,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        } else {
            items(batchQueue, key = { it.id }) { item ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = StudioSurface),
                    border = BorderStroke(1.dp, StudioBorder),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onLoadQueueItem(item) }
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${item.project.mode.label} · ${item.project.title}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = StudioOnSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Duration: ${RhymeJsonParser.formatMsToTimestamp(item.project.clipDurationMs)} · ${item.project.outputAspectRatio.jsonValue}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioSecondary
                                )
                            }
                            Text(
                                text = when (item.status) {
                                    BatchExportStatus.PENDING -> "PENDING"
                                    BatchExportStatus.EXPORTING -> "${item.progress}%"
                                    BatchExportStatus.COMPLETED -> "SAVED"
                                    BatchExportStatus.FAILED -> "FAILED"
                                    BatchExportStatus.CANCELLED -> "CANCELLED"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = when (item.status) {
                                    BatchExportStatus.COMPLETED -> StudioSuccess
                                    BatchExportStatus.FAILED -> StudioError
                                    BatchExportStatus.EXPORTING -> StudioPrimary
                                    else -> StudioOnSurfaceMuted
                                }
                            )
                            IconButton(
                                onClick = { onRemoveQueueItem(item.id) },
                                enabled = item.status != BatchExportStatus.EXPORTING
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DeleteOutline,
                                    contentDescription = stringResource(R.string.cd_remove_item),
                                    tint = StudioOnSurfaceMuted
                                )
                            }
                        }
                        if (item.status == BatchExportStatus.EXPORTING) {
                            LinearProgressIndicator(
                                progress = { item.progress / 100f },
                                color = StudioPrimary,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            item {
                Button(
                    onClick = onExportQueueClick,
                    enabled = !exportState.isExporting,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StudioSecondary,
                        contentColor = StudioBackground
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("export_batch_button")
                ) {
                    Icon(Icons.Default.PlaylistPlay, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Export Queue (${batchQueue.size})", maxLines = 1, softWrap = false)
                }
            }
        }

        // 3. Copyable Diagnostic Log
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = StudioSurface),
                border = BorderStroke(1.dp, StudioBorder),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Diagnostic Export Log",
                            style = MaterialTheme.typography.titleSmall,
                            color = StudioOnSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(
                                onClick = onClearDiagnosticLog,
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Text("Clear", maxLines = 1, softWrap = false)
                            }
                            IconButton(
                                onClick = {
                                    val text = exportState.diagnosticLog.joinToString("\n")
                                    clipboard.setText(AnnotatedString(text))
                                    onNotify("Copied diagnostic log")
                                },
                                modifier = Modifier.testTag("copy_diagnostic_log_btn")
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = "Copy diagnostic log", tint = StudioPrimary)
                            }
                        }
                    }

                    Surface(
                        color = StudioBackground,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, StudioBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (exportState.diagnosticLog.isEmpty()) {
                                "No export runs logged yet."
                            } else {
                                exportState.diagnosticLog.joinToString("\n")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioOnSurfaceMuted,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        }
    }
}
