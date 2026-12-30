package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.audio.FreesoundSfxRepository
import com.example.media.MediaVaultItem
import com.example.media.VaultMediaType
import com.example.media.VideoMediaInfo
import com.example.model.RankingFocusCallout
import com.example.model.RankingImpactFx
import com.example.model.RankingItem
import com.example.model.RankingMemeOverlay
import com.example.model.RankingPostClipMeme
import com.example.model.RankingSfxEvent
import com.example.model.RhymeProject
import com.example.model.TimeRangeSec
import com.example.parser.ColorSpanTextParser
import com.example.parser.RhymeJsonParser
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioOnPrimary
import com.example.ui.theme.StudioOnSurface
import com.example.ui.theme.StudioOnSurfaceMuted
import com.example.ui.theme.StudioPrimary
import com.example.ui.theme.StudioSecondary
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun RhymeCheckSourceSection(
    project: RhymeProject,
    videoInfo: VideoMediaInfo?,
    currentPreviewTimeMs: Long,
    onPickVideoClick: () -> Unit,
    onUpdateClipRange: (Long, Long) -> Unit
) {
    var clipStartText by remember(project.id, project.clipStartMs) {
        mutableStateOf(RhymeJsonParser.formatMsToTimestamp(project.clipStartMs))
    }
    var clipEndText by remember(project.id, project.clipEndMs) {
        mutableStateOf(RhymeJsonParser.formatMsToTimestamp(project.clipEndMs))
    }
    val maxRangeMs = remember(project.sourceVideoDurationMs, project.clipEndMs) {
        maxOf(project.sourceVideoDurationMs, project.clipEndMs, 60_000L).toFloat()
    }
    val currentAbsPosMs = (project.clipStartMs + currentPreviewTimeMs).coerceAtLeast(0L)

    Card(
        colors = CardDefaults.cardColors(containerColor = StudioSurface),
        border = BorderStroke(1.dp, StudioBorder),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Source Video & Auto-Cut", style = MaterialTheme.typography.titleSmall, color = StudioOnSurface, fontWeight = FontWeight.SemiBold)
                if (videoInfo != null) {
                    Text(
                        text = "${RhymeJsonParser.formatMsToTimestamp(videoInfo.durationMs)} · ${videoInfo.width}×${videoInfo.height}",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioSecondary
                    )
                }
            }

            Text(
                text = project.sourceVideoLabel ?: "No video loaded — pick 15–40 min MP4 via SAF (zero copy)",
                style = MaterialTheme.typography.bodyMedium,
                color = if (project.sourceVideoUri != null) StudioOnSurface else StudioOnSurfaceMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Button(
                onClick = onPickVideoClick,
                colors = ButtonDefaults.buttonColors(containerColor = StudioPrimary, contentColor = StudioOnPrimary),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("pick_video_button")
            ) {
                Icon(Icons.Default.VideoFile, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (project.sourceVideoUri == null) "Pick Long Video (.mp4)" else "Change Long Video",
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }

            RangeSlider(
                value = project.clipStartMs.toFloat().coerceIn(0f, maxRangeMs)..project.clipEndMs.toFloat().coerceIn(0f, maxRangeMs),
                onValueChange = { range ->
                    val s = range.start.toLong()
                    val e = range.endInclusive.toLong().coerceAtLeast(s + 500L)
                    onUpdateClipRange(s, e)
                },
                valueRange = 0f..maxRangeMs,
                colors = SliderDefaults.colors(
                    thumbColor = StudioPrimary,
                    activeTrackColor = StudioPrimary,
                    inactiveTrackColor = StudioSurfaceElevated
                ),
                modifier = Modifier.testTag("clip_range_slider")
            )

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedTextField(
                        value = clipStartText,
                        onValueChange = { clipStartText = it },
                        label = { Text("clip_start") },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.fillMaxWidth().testTag("clip_start_input")
                    )
                    OutlinedButton(
                        onClick = { onUpdateClipRange(currentAbsPosMs, maxOf(project.clipEndMs, currentAbsPosMs + 500L)) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .defaultMinSize(minHeight = 42.dp)
                            .testTag("use_current_start_btn")
                    ) {
                        Text("Use Playhead", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedTextField(
                        value = clipEndText,
                        onValueChange = { clipEndText = it },
                        label = { Text("clip_end") },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.fillMaxWidth().testTag("clip_end_input")
                    )
                    OutlinedButton(
                        onClick = { onUpdateClipRange(project.clipStartMs, maxOf(project.clipStartMs + 500L, currentAbsPosMs)) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .defaultMinSize(minHeight = 42.dp)
                            .testTag("use_current_end_btn")
                    ) {
                        Text("Use Playhead", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Trimmed: ${String.format(Locale.US, "%.1fs", project.clipDurationMs / 1000.0)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = StudioSecondary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                OutlinedButton(
                    onClick = {
                        val s = RhymeJsonParser.parseTimeStringToMs(clipStartText) ?: project.clipStartMs
                        val e = RhymeJsonParser.parseTimeStringToMs(clipEndText) ?: project.clipEndMs
                        onUpdateClipRange(s, e)
                    },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("apply_clip_range_btn")
                ) {
                    Icon(Icons.Default.ContentCut, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Apply Cut", maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
fun MovieRecapSourceSection(
    project: RhymeProject,
    videoInfo: VideoMediaInfo?,
    onPickVideoClick: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = StudioSurface),
        border = BorderStroke(1.dp, StudioBorder),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Full Movie Source", style = MaterialTheme.typography.titleSmall, color = StudioOnSurface, fontWeight = FontWeight.SemiBold)
                if (videoInfo != null) {
                    Text(
                        text = "${RhymeJsonParser.formatMsToTimestamp(videoInfo.durationMs)} · ${videoInfo.width}×${videoInfo.height}",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioSecondary
                    )
                }
            }
            Text(
                text = project.sourceVideoLabel ?: "Pick 1–3 hr Movie MP4 via SAF (muted scenes, zero file copy)",
                style = MaterialTheme.typography.bodyMedium,
                color = if (project.sourceVideoUri != null) StudioOnSurface else StudioOnSurfaceMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Button(
                onClick = onPickVideoClick,
                colors = ButtonDefaults.buttonColors(containerColor = StudioPrimary, contentColor = StudioOnPrimary),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("pick_video_button")
            ) {
                Icon(Icons.Default.VideoFile, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (project.sourceVideoUri == null) "Pick Full Movie (.mp4)" else "Change Movie Video",
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = "${project.scenes.size} scene(s) loaded · Configure Aspect, Color & BGM in Quick Settings below.",
                style = MaterialTheme.typography.labelSmall,
                color = StudioOnSurfaceMuted
            )
        }
    }
}

@Composable
fun RankingSourceSection(
    project: RhymeProject,
    videoInfo: VideoMediaInfo?,
    vaultItems: List<MediaVaultItem>,
    onPickVideoClick: () -> Unit,
    onPickRankingVideoClick: (String) -> Unit,
    onAddVaultClipsToRanking: (List<MediaVaultItem>) -> Unit,
    onAddRankingItem: () -> Unit,
    onRemoveRankingItem: (String) -> Unit,
    onUpdateRankingItem: (String, Int, String, Long, Long, Float, Float, Float, String) -> Unit,
    onUpdateRankingItemExtras: (String, Int, String, String?, Float) -> Unit,
    onUpdateRankingItemSfxEvents: (String, List<RankingSfxEvent>) -> Unit,
    onUpdateRankingItemCreatorFx: (String, RankingImpactFx, List<TimeRangeSec>) -> Unit,
    onUpdateRankingItemV36: (String, Boolean?, Int?, String?, String?, String?, Float?, Boolean?, Float?, String?, List<RankingMemeOverlay>?) -> Unit,
    onUpdateRankingItemFocusCallout: (String, RankingFocusCallout?) -> Unit = { _, _ -> },
    focusCalloutPickingItemId: String? = null,
    onStartPickFocusCallout: (String) -> Unit = {},
    onUpdateRankingItemV37: (String, Boolean?, RankingPostClipMeme?, Boolean) -> Unit = { _, _, _, _ -> },
    onUpdateRankingItemV38: (String, Float?, Float?, Float?, Boolean?, Boolean) -> Unit = { _, _, _, _, _, _ -> },
    regeneratingMemeKeys: Set<String> = emptySet(),
    onRegenerateRankingItemMeme: (String, Int) -> Unit = { _, _ -> },
    onPrefetchRankingMemes: () -> Unit,
    onToggleRankingItemFlipH: (String) -> Unit
) {
    var showVaultPicker by remember { mutableStateOf(false) }

    if (showVaultPicker) {
        VaultMultiClipPickerDialog(
            vaultVideoItems = vaultItems.filter { it.type == VaultMediaType.VIDEO },
            onDismiss = { showVaultPicker = false },
            onConfirmSelection = onAddVaultClipsToRanking
        )
    }

    val paletteHex = remember { listOf("#EF4444", "#FACC15", "#38BDF8", "#4ADE80", "#C084FC", "#FB923C") }

    Card(
        colors = CardDefaults.cardColors(containerColor = StudioSurface),
        border = BorderStroke(1.dp, StudioBorder),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Ranking Video Clips", style = MaterialTheme.typography.titleSmall, color = StudioOnSurface, fontWeight = FontWeight.SemiBold)

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onPickVideoClick,
                    colors = ButtonDefaults.buttonColors(containerColor = StudioPrimary, contentColor = StudioOnPrimary),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("pick_video_button")
                ) {
                    Icon(Icons.Default.VideoFile, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(project.sourceVideoLabel ?: "Shared Source", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = { showVaultPicker = true },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("add_vault_clips_ranking_btn")
                ) {
                    Icon(Icons.Default.LibraryAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Vault Clips", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
            }

            if (videoInfo != null) {
                Text(
                    text = "Shared source: ${RhymeJsonParser.formatMsToTimestamp(videoInfo.durationMs)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = StudioSecondary
                )
            }

            project.rankingItems.forEach { item ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = StudioSurfaceElevated),
                    border = BorderStroke(1.dp, StudioBorder),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                TextButton(
                                    onClick = {
                                        val nextSlot = if (item.rank >= project.rankingTotalSlots) 1 else item.rank + 1
                                        onUpdateRankingItemExtras(item.id, nextSlot, item.colorHex, item.sfxCue, item.sfxOffsetSec)
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Text(
                                        text = "Slot #${item.rank}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = Color(ColorSpanTextParser.parseHexColor(item.colorHex, 0xFFFACC15.toInt())),
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                                Text(
                                    text = item.videoLabel ?: item.mediaFilename ?: "Shared Source",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioOnSurfaceMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            TextButton(
                                onClick = { onPickRankingVideoClick(item.id) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Text("Video", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                            }
                            IconButton(onClick = { onRemoveRankingItem(item.id) }) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "Remove rank", tint = StudioOnSurfaceMuted)
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            paletteHex.forEach { hex ->
                                val cInt = ColorSpanTextParser.parseHexColor(hex, 0xFFFACC15.toInt())
                                val selected = item.colorHex.equals(hex, ignoreCase = true)
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            onUpdateRankingItemExtras(item.id, item.rank, hex, item.sfxCue, item.sfxOffsetSec)
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(Color(cInt))
                                            .border(
                                                width = if (selected) 2.5.dp else 1.dp,
                                                color = if (selected) Color.White else Color(0x55000000),
                                                shape = CircleShape
                                            )
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = item.label,
                            onValueChange = { lbl ->
                                onUpdateRankingItem(item.id, item.rank, lbl, item.clipStartMs, item.clipEndMs, item.clipVolume, item.zoom, item.offsetY, item.commentary)
                            },
                            label = { Text("Rank Label (2-line punchline supported)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            var sTxt by remember(item.id, item.clipStartMs) { mutableStateOf(RhymeJsonParser.formatMsToTimestamp(item.clipStartMs)) }
                            var eTxt by remember(item.id, item.clipEndMs) { mutableStateOf(RhymeJsonParser.formatMsToTimestamp(item.clipEndMs)) }
                            OutlinedTextField(
                                value = sTxt,
                                onValueChange = {
                                    sTxt = it
                                    RhymeJsonParser.parseTimeStringToMs(it)?.let { s ->
                                        onUpdateRankingItem(item.id, item.rank, item.label, s, item.clipEndMs, item.clipVolume, item.zoom, item.offsetY, item.commentary)
                                    }
                                },
                                label = { Text("Start") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = eTxt,
                                onValueChange = {
                                    eTxt = it
                                    RhymeJsonParser.parseTimeStringToMs(it)?.let { e ->
                                        onUpdateRankingItem(item.id, item.rank, item.label, item.clipStartMs, e, item.clipVolume, item.zoom, item.offsetY, item.commentary)
                                    }
                                },
                                label = { Text("End") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }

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
                                    selectedLabelColor = Color(0xFF0F172A)
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("ranking_item_flip_h_${item.id}")
                            )
                            if (effectiveRawMs > 5_500L) {
                                Surface(
                                    color = Color(0x33F59E0B),
                                    shape = RoundedCornerShape(999.dp),
                                    border = BorderStroke(1.dp, Color(0xFFF59E0B)),
                                    modifier = Modifier.testTag("ranking_item_raw_warn_${item.id}")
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

            OutlinedButton(
                onClick = onAddRankingItem,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Add Rank Slot", maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
fun RankingItemSfxEditor(
    item: RankingItem,
    defaultSfxVolume: Float,
    onUpdateExtras: (String, Int, String, String?, Float) -> Unit,
    onUpdateSfxEvents: (String, List<RankingSfxEvent>) -> Unit
) {
    val defaultVolPct = (defaultSfxVolume * 100f).roundToInt()
    if (item.sfxEvents.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Layered Clip SFX (${item.sfxEvents.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = StudioSecondary
                )
                TextButton(
                    onClick = {
                        val nextOffset = ((item.sfxEvents.lastOrNull()?.offsetSec ?: 0f) + 0.5f)
                            .coerceIn(0f, (item.clipDurationMs / 1000f).coerceAtLeast(0.5f))
                        onUpdateSfxEvents(
                            item.id,
                            item.sfxEvents + RankingSfxEvent(sfxCue = "POP_CALLOUT", offsetSec = nextOffset, volume = null)
                        )
                    },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Add Layer", maxLines = 1, softWrap = false)
                }
            }
            item.sfxEvents.forEachIndexed { idx, ev ->
                var offsetTxt by remember(item.id, idx, item.sfxEvents.size, ev.offsetSec) {
                    mutableStateOf(String.format(Locale.US, "%.2f", ev.offsetSec))
                }
                var volTxt by remember(item.id, idx, item.sfxEvents.size, ev.volume) {
                    mutableStateOf(ev.volume?.let { (it * 100f).roundToInt().toString() } ?: "")
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = ev.sfxCue,
                        onValueChange = { cue ->
                            val updated = item.sfxEvents.mapIndexed { i, e -> if (i == idx) e.copy(sfxCue = cue) else e }
                            onUpdateSfxEvents(item.id, updated)
                        },
                        label = { Text("SFX #${idx + 1}") },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1.3f)
                    )
                    OutlinedTextField(
                        value = offsetTxt,
                        onValueChange = { txt ->
                            offsetTxt = txt
                            txt.toFloatOrNull()?.let { sec ->
                                val updated = item.sfxEvents.mapIndexed { i, e -> if (i == idx) e.copy(offsetSec = sec) else e }
                                onUpdateSfxEvents(item.id, updated)
                            }
                        },
                        label = { Text("s") },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(0.55f)
                    )
                    OutlinedTextField(
                        value = volTxt,
                        onValueChange = { txt ->
                            volTxt = txt
                            val parsedVol = if (txt.isBlank()) null else txt.toFloatOrNull()?.div(100f)?.coerceIn(0f, 1f)
                            if (txt.isBlank() || parsedVol != null) {
                                val updated = item.sfxEvents.mapIndexed { i, e -> if (i == idx) e.copy(volume = parsedVol) else e }
                                onUpdateSfxEvents(item.id, updated)
                            }
                        },
                        label = { Text("%") },
                        placeholder = { Text("$defaultVolPct", style = MaterialTheme.typography.labelSmall) },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(0.55f)
                    )
                    IconButton(
                        onClick = {
                            onUpdateSfxEvents(item.id, item.sfxEvents.filterIndexed { i, _ -> i != idx })
                        }
                    ) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = "Remove SFX layer", tint = StudioOnSurfaceMuted)
                    }
                }
            }
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = item.sfxCue.isNullOrBlank(),
                    onClick = { onUpdateExtras(item.id, item.rank, item.colorHex, null, item.sfxOffsetSec) },
                    label = { Text("No SFX", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                    modifier = Modifier.minimumInteractiveComponentSize()
                )
                FreesoundSfxRepository.KNOWN_NAMED_CUES.forEach { cue ->
                    FilterChip(
                        selected = item.sfxCue.equals(cue, ignoreCase = true),
                        onClick = { onUpdateExtras(item.id, item.rank, item.colorHex, cue, item.sfxOffsetSec) },
                        label = { Text(cue.lowercase().replace('_', ' '), style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = item.sfxCue ?: "",
                    onValueChange = { cue ->
                        onUpdateExtras(item.id, item.rank, item.colorHex, cue, item.sfxOffsetSec)
                    },
                    label = { Text("SFX Cue / Vault file") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1.4f)
                )
                var offsetTxt by remember(item.id, item.sfxOffsetSec) { mutableStateOf(String.format(Locale.US, "%.2f", item.sfxOffsetSec)) }
                OutlinedTextField(
                    value = offsetTxt,
                    onValueChange = { txt ->
                        offsetTxt = txt
                        txt.toFloatOrNull()?.let { sec ->
                            onUpdateExtras(item.id, item.rank, item.colorHex, item.sfxCue, sec)
                        }
                    },
                    label = { Text("Offset (s)") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(0.6f)
                )
            }

            TextButton(
                onClick = {
                    val base = item.sfxCue?.trim()?.takeIf { it.isNotEmpty() }?.let {
                        listOf(RankingSfxEvent(sfxCue = it, offsetSec = item.sfxOffsetSec, volume = null))
                    } ?: emptyList()
                    val added = base + RankingSfxEvent(
                        sfxCue = if (base.isEmpty()) "WHOOSH_CUT" else "POP_CALLOUT",
                        offsetSec = if (base.isEmpty()) 0.0f else (item.sfxOffsetSec + 0.5f).coerceIn(0f, (item.clipDurationMs / 1000f).coerceAtLeast(0.5f)),
                        volume = null
                    )
                    onUpdateSfxEvents(item.id, added)
                },
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Add SFX Layer", maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
fun ReactionSourceSection(
    project: RhymeProject,
    videoInfo: VideoMediaInfo?,
    reactorVideoInfo: VideoMediaInfo?,
    onPickVideoClick: () -> Unit,
    onPickReactorVideoClick: () -> Unit,
    onUpdateReactionTiming: (Long, Long, Long) -> Unit
) {
    var srcStartTxt by remember(project.id, project.sourceClipStartMs) { mutableStateOf(RhymeJsonParser.formatMsToTimestamp(project.sourceClipStartMs)) }
    var srcEndTxt by remember(project.id, project.sourceClipEndMs) { mutableStateOf(RhymeJsonParser.formatMsToTimestamp(project.sourceClipEndMs)) }
    var reactorStartTxt by remember(project.id, project.reactorStartMs) { mutableStateOf(RhymeJsonParser.formatMsToTimestamp(project.reactorStartMs)) }

    Card(
        colors = CardDefaults.cardColors(containerColor = StudioSurface),
        border = BorderStroke(1.dp, StudioBorder),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Dual-Video Reaction Sources", style = MaterialTheme.typography.titleSmall, color = StudioOnSurface, fontWeight = FontWeight.SemiBold)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onPickVideoClick,
                    colors = ButtonDefaults.buttonColors(containerColor = StudioPrimary, contentColor = StudioOnPrimary),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("pick_video_button")
                ) {
                    Text(project.sourceVideoLabel ?: "Source Video", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = onPickReactorVideoClick,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("pick_reactor_video_btn")
                ) {
                    Text(project.reactorVideoLabel ?: "Reactor Cam", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
            }
            if (videoInfo != null || reactorVideoInfo != null) {
                Text(
                    text = "Source: ${videoInfo?.let { RhymeJsonParser.formatMsToTimestamp(it.durationMs) } ?: "—"} · Reactor: ${reactorVideoInfo?.let { RhymeJsonParser.formatMsToTimestamp(it.durationMs) } ?: "—"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = StudioSecondary
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = srcStartTxt,
                    onValueChange = {
                        srcStartTxt = it
                        RhymeJsonParser.parseTimeStringToMs(it)?.let { s -> onUpdateReactionTiming(s, project.sourceClipEndMs, project.reactorStartMs) }
                    },
                    label = { Text("src_start") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = srcEndTxt,
                    onValueChange = {
                        srcEndTxt = it
                        RhymeJsonParser.parseTimeStringToMs(it)?.let { e -> onUpdateReactionTiming(project.sourceClipStartMs, e, project.reactorStartMs) }
                    },
                    label = { Text("src_end") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = reactorStartTxt,
                    onValueChange = {
                        reactorStartTxt = it
                        RhymeJsonParser.parseTimeStringToMs(it)?.let { r -> onUpdateReactionTiming(project.sourceClipStartMs, project.sourceClipEndMs, r) }
                    },
                    label = { Text("react_start") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
fun RankingPreflightWarningsBanner(
    warnings: List<String>,
    modifier: Modifier = Modifier,
    testTag: String = "ranking_preflight_warnings_banner"
) {
    if (warnings.isEmpty()) return
    Surface(
        color = Color(0x1FF59E0B),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, Color(0xFFF59E0B)),
        modifier = modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.WarningAmber,
                    contentDescription = "Pre-flight diagnostics warnings",
                    tint = Color(0xFFF59E0B),
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Pre-Flight Diagnostics (${warnings.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color(0xFFF59E0B),
                    fontWeight = FontWeight.Bold
                )
            }
            warnings.forEach { warning ->
                Text(
                    text = "• $warning",
                    style = MaterialTheme.typography.labelSmall,
                    color = StudioOnSurface
                )
            }
        }
    }
}

@Composable
fun RankingBgmStatusPill(
    project: RhymeProject,
    rankingBgmTrackCount: Int,
    modifier: Modifier = Modifier
) {
    val (bgColor, borderColor, textColor, statusLabel) = when {
        !project.bgmUri.isNullOrBlank() -> listOf(
            Color(0x2210B981),
            Color(0xFF10B981),
            Color(0xFF34D399),
            "Custom BGM: ${project.bgmLabel ?: "Active"}"
        )
        project.usesAutoVaultBgm && rankingBgmTrackCount > 0 -> listOf(
            Color(0x2210B981),
            Color(0xFF10B981),
            Color(0xFF34D399),
            "Vault BGM: $rankingBgmTrackCount track(s) active"
        )
        project.usesAutoVaultBgm && rankingBgmTrackCount == 0 && project.allowProceduralBgmFallback && project.autoProceduralBgm -> listOf(
            Color(0x22F59E0B),
            Color(0xFFF59E0B),
            Color(0xFFFBBF24),
            "Vault RankingBGM Empty — Procedural Fallback"
        )
        !project.usesAutoVaultBgm && project.autoProceduralBgm -> listOf(
            StudioSecondary.copy(alpha = 0.16f),
            StudioSecondary.copy(alpha = 0.55f),
            StudioSecondary,
            "Procedural Synth BGM Active"
        )
        else -> listOf(
            Color(0x22F59E0B),
            Color(0xFFF59E0B),
            Color(0xFFFBBF24),
            "BGM Muted (No Vault Track / Fallback Off)"
        )
    }
    Surface(
        color = bgColor as Color,
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, borderColor as Color),
        modifier = modifier.testTag("ranking_bgm_status_pill")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Default.MusicNote,
                contentDescription = null,
                tint = textColor as Color,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = statusLabel as String,
                style = MaterialTheme.typography.labelSmall,
                color = textColor,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
