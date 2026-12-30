package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.media.AiMemeRepository
import com.example.media.MediaVaultItem
import com.example.media.VaultMediaType
import com.example.model.MemeArtStyle
import com.example.model.MemeOverlayStyle
import com.example.model.PostClipMemeZoomStyle
import com.example.model.RankingFocusCallout
import com.example.model.RankingFocusCalloutType
import com.example.model.RankingImpactFx
import com.example.model.RankingItem
import com.example.model.RankingMemeOverlay
import com.example.model.RankingPostClipMeme
import com.example.model.TimeRangeSec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import com.example.ui.theme.StudioBackground
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioOnPrimary
import com.example.ui.theme.StudioOnSurface
import com.example.ui.theme.StudioOnSurfaceMuted
import com.example.ui.theme.StudioPrimary
import com.example.ui.theme.StudioSecondary
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import java.util.Locale

@Composable
fun RankingItemCreatorFxEditor(
    item: RankingItem,
    onUpdateCreatorFx: (String, RankingImpactFx, List<TimeRangeSec>) -> Unit
) {
    val maxSec = (item.clipDurationMs / 1000.0).coerceAtLeast(0.5)

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "Impact FX (Beat-Synced 160ms)",
            style = MaterialTheme.typography.labelSmall,
            color = StudioOnSurfaceMuted
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            RankingImpactFx.entries.forEach { fx ->
                FilterChip(
                    selected = item.impactFx == fx,
                    onClick = { onUpdateCreatorFx(item.id, fx, item.bleepRanges) },
                    label = { Text(fx.label, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = StudioPrimary,
                        selectedLabelColor = StudioOnPrimary
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("rank_impact_${item.rank}_${fx.jsonValue}")
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Auto-Bleep Ranges (${item.bleepRanges.size})",
                style = MaterialTheme.typography.labelSmall,
                color = StudioSecondary
            )
            TextButton(
                onClick = {
                    val lastEnd = item.bleepRanges.lastOrNull()?.endSec ?: 0.2
                    val start = lastEnd.coerceIn(0.0, (maxSec - 0.35).coerceAtLeast(0.0))
                    val end = (start + 0.40).coerceAtMost(maxSec)
                    if (end > start + 0.05) {
                        onUpdateCreatorFx(item.id, item.impactFx, item.bleepRanges + TimeRangeSec(start, end))
                    }
                },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("add_bleep_range_${item.rank}")
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Add Bleep", maxLines = 1, softWrap = false)
            }
        }

        item.bleepRanges.forEachIndexed { idx, range ->
            var sTxt by remember(item.id, idx, item.bleepRanges.size, range.startSec) {
                mutableStateOf(String.format(Locale.US, "%.2f", range.startSec))
            }
            var eTxt by remember(item.id, idx, item.bleepRanges.size, range.endSec) {
                mutableStateOf(String.format(Locale.US, "%.2f", range.endSec))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = sTxt,
                    onValueChange = { txt ->
                        sTxt = txt
                        val parsed = txt.toDoubleOrNull()
                        if (parsed != null && range.endSec > parsed + 0.05) {
                            val updated = item.bleepRanges.mapIndexed { i, r ->
                                if (i == idx) r.copy(startSec = parsed) else r
                            }
                            onUpdateCreatorFx(item.id, item.impactFx, updated)
                        }
                    },
                    label = { Text("Start (s)") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = eTxt,
                    onValueChange = { txt ->
                        eTxt = txt
                        val parsed = txt.toDoubleOrNull()
                        if (parsed != null && parsed > range.startSec + 0.05) {
                            val updated = item.bleepRanges.mapIndexed { i, r ->
                                if (i == idx) r.copy(endSec = parsed) else r
                            }
                            onUpdateCreatorFx(item.id, item.impactFx, updated)
                        }
                    },
                    label = { Text("End (s)") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = {
                        onUpdateCreatorFx(
                            item.id,
                            item.impactFx,
                            item.bleepRanges.filterIndexed { i, _ -> i != idx }
                        )
                    }
                ) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "Remove bleep range", tint = StudioOnSurfaceMuted)
                }
            }
        }
    }
}

@Composable
fun RankingItemV36FxEditor(
    item: RankingItem,
    vaultItems: List<MediaVaultItem>,
    onUpdateItemV36: (
        itemId: String,
        whiteIntroCard: Boolean?,
        whiteCardDurationMs: Int?,
        whiteCardWords: String?,
        clipCaption: String?,
        clipCaption2: String?,
        clipCaption2OffsetSec: Float?,
        climaxBwDrop: Boolean?,
        climaxBwDurationSec: Float?,
        climaxEmoji: String?,
        memeOverlays: List<RankingMemeOverlay>?
    ) -> Unit,
    onPrefetchMemes: () -> Unit,
    onUpdateFocusCallout: (itemId: String, focusCallout: RankingFocusCallout?) -> Unit = { _, _ -> },
    isPickingFocusCallout: Boolean = false,
    onStartPickFocusCallout: (itemId: String) -> Unit = {},
    onUpdateItemV37: (
        itemId: String,
        whiteCardSyncTts: Boolean?,
        postClipMeme: RankingPostClipMeme?,
        clearPostClipMeme: Boolean
    ) -> Unit = { _, _, _, _ -> },
    onUpdateItemV38: (
        itemId: String,
        captionY: Float?,
        cropX: Float?,
        cropZoom: Float?,
        videoColorBoost: Boolean?,
        clearVideoColorBoostOverride: Boolean
    ) -> Unit = { _, _, _, _, _, _ -> },
    regeneratingMemeKeys: Set<String> = emptySet(),
    onRegenerateMeme: (itemId: String, overlayIndex: Int) -> Unit = { _, _ -> }
) {
    var expanded by remember(item.id) {
        mutableStateOf(
            item.whiteIntroCard ||
                item.clipCaption.isNotBlank() ||
                item.climaxBwDrop ||
                item.memeOverlays.isNotEmpty() ||
                item.focusCallout != null ||
                item.postClipMeme != null ||
                abs(item.captionY - RankingItem.DEFAULT_CAPTION_Y) > 0.005f ||
                abs(item.cropX - 0.5f) > 0.01f ||
                item.cropZoom > 1.01f ||
                item.videoColorBoost != null
        )
    }
    var pickingVaultOverlayIndex by remember(item.id) { mutableStateOf<Int?>(null) }
    val vaultImages = remember(vaultItems) {
        vaultItems.filter { it.type == VaultMediaType.IMAGE }
    }

    val targetIdx = pickingVaultOverlayIndex
    if (targetIdx != null && (targetIdx == -1 || targetIdx in item.memeOverlays.indices)) {
        VaultMemeImagePickerDialog(
            vaultImages = vaultImages,
            onDismiss = { pickingVaultOverlayIndex = null },
            onSelectImage = { chosen ->
                if (targetIdx == -1) {
                    val base = item.postClipMeme ?: RankingPostClipMeme()
                    onUpdateItemV37(
                        item.id,
                        null,
                        base.copy(img = chosen.displayName, resolvedUri = chosen.uri),
                        false
                    )
                } else {
                    val updated = item.memeOverlays.mapIndexed { idx, ov ->
                        if (idx == targetIdx) ov.copy(img = chosen.displayName, resolvedUri = chosen.uri) else ov
                    }
                    onUpdateItemV36(item.id, null, null, null, null, null, null, null, null, null, updated)
                }
                pickingVaultOverlayIndex = null
            }
        )
    }

    Surface(
        color = StudioSurface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, StudioBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("rank_v36_fx_toggle_${item.id}"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val hasFramingOrColorTweak =
                    abs(item.captionY - RankingItem.DEFAULT_CAPTION_Y) > 0.005f ||
                        abs(item.cropX - 0.5f) > 0.01f ||
                        item.cropZoom > 1.01f ||
                        item.videoColorBoost != null
                val activeCount = listOf(
                    item.whiteIntroCard,
                    item.clipCaption.isNotBlank(),
                    item.climaxBwDrop,
                    item.memeOverlays.isNotEmpty(),
                    item.focusCallout != null,
                    item.postClipMeme != null,
                    hasFramingOrColorTweak
                ).count { it }
                Text(
                    text = if (activeCount > 0) "V3.8 Meme, Framing & FX ($activeCount active)" else "V3.8 Meme, Framing & FX",
                    style = MaterialTheme.typography.labelLarge,
                    color = StudioSecondary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse V3.8 FX" else "Expand V3.8 FX",
                    tint = StudioSecondary
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // 1. White-Screen Intro Card
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("White-Screen Intro Card", style = MaterialTheme.typography.bodySmall, color = StudioOnSurface)
                            Text("Opaque white kinetic word-pop intro", style = MaterialTheme.typography.labelSmall, color = StudioOnSurfaceMuted)
                        }
                        Switch(
                            checked = item.whiteIntroCard,
                            onCheckedChange = {
                                onUpdateItemV36(item.id, it, null, null, null, null, null, null, null, null, null)
                            },
                            modifier = Modifier.testTag("rank_white_intro_switch_${item.id}")
                        )
                    }
                    if (item.whiteIntroCard) {
                        var durTxt by remember(item.id, item.whiteCardDurationMs) { mutableStateOf(item.whiteCardDurationMs.toString()) }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(
                                value = item.whiteCardWords,
                                onValueChange = {
                                    onUpdateItemV36(item.id, null, null, it, null, null, null, null, null, null, null)
                                },
                                label = { Text("Phrase / Words (optional)") },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1.4f)
                            )
                            OutlinedTextField(
                                value = durTxt,
                                onValueChange = { txt ->
                                    durTxt = txt
                                    txt.toIntOrNull()?.let { ms ->
                                        onUpdateItemV36(item.id, null, ms.coerceIn(700, 2800), null, null, null, null, null, null, null, null)
                                    }
                                },
                                label = { Text("ms") },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(0.6f)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Sync White Card to TTS", style = MaterialTheme.typography.bodySmall, color = StudioOnSurface)
                                Text("Fits Phase A (900–2800ms) to commentary audio", style = MaterialTheme.typography.labelSmall, color = StudioOnSurfaceMuted)
                            }
                            Switch(
                                checked = item.whiteCardSyncTts,
                                onCheckedChange = { sync ->
                                    onUpdateItemV37(item.id, sync, null, false)
                                },
                                modifier = Modifier.testTag("rank_white_sync_tts_switch_${item.id}")
                            )
                        }
                    }

                    // 2. Floating Meme Hook Captions
                    OutlinedTextField(
                        value = item.clipCaption,
                        onValueChange = {
                            onUpdateItemV36(item.id, null, null, null, it, null, null, null, null, null, null)
                        },
                        label = { Text("Floating Meme Hook (clip_caption)") },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.fillMaxWidth().testTag("rank_clip_caption_${item.id}")
                    )
                    if (item.clipCaption.isNotBlank() || item.clipCaption2.isNotBlank()) {
                        var cap2OffTxt by remember(item.id, item.clipCaption2OffsetSec) {
                            mutableStateOf(
                                if (item.clipCaption2OffsetSec >= 0f) String.format(Locale.US, "%.2f", item.clipCaption2OffsetSec) else ""
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(
                                value = item.clipCaption2,
                                onValueChange = {
                                    onUpdateItemV36(item.id, null, null, null, null, it, null, null, null, null, null)
                                },
                                label = { Text("Beat Punchline (clip_caption_2)") },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1.4f)
                            )
                            OutlinedTextField(
                                value = cap2OffTxt,
                                onValueChange = { txt ->
                                    cap2OffTxt = txt
                                    val sec = if (txt.isBlank()) -1f else txt.toFloatOrNull()
                                    if (sec != null) {
                                        onUpdateItemV36(item.id, null, null, null, null, null, sec, null, null, null, null)
                                    }
                                },
                                label = { Text("Switch (s)") },
                                placeholder = { Text("Auto") },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(0.6f)
                            )
                        }
                        StudioSliderRow(
                            label = "Caption Y Position",
                            valueText = String.format(Locale.US, "%.1f%%", item.captionY.coerceIn(0.175f, 0.775f) * 100f),
                            value = item.captionY.coerceIn(0.175f, 0.775f),
                            range = 0.175f..0.775f,
                            onValueChange = { y -> onUpdateItemV38(item.id, y, null, null, null, false) },
                            testTag = "rank_caption_y_${item.id}"
                        )
                    }

                    // 2b. Per-Item Framing & Highlight-Safe Color Boost (V3.8)
                    Surface(
                        color = StudioSurfaceElevated,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, StudioBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Clip Framing & Color Boost",
                                style = MaterialTheme.typography.labelMedium,
                                color = StudioSecondary,
                                fontWeight = FontWeight.SemiBold
                            )
                            StudioSliderRow(
                                label = "Horizontal Crop Pan (crop_x)",
                                valueText = "${(item.cropX.coerceIn(0f, 1f) * 100f).toInt()}%",
                                value = item.cropX.coerceIn(0f, 1f),
                                range = 0f..1f,
                                onValueChange = { cx -> onUpdateItemV38(item.id, null, cx, null, null, false) },
                                testTag = "rank_crop_x_${item.id}"
                            )
                            StudioSliderRow(
                                label = "Focal Zoom (crop_zoom)",
                                valueText = String.format(Locale.US, "%.2f×", item.cropZoom.coerceIn(1.0f, 1.4f)),
                                value = item.cropZoom.coerceIn(1.0f, 1.4f),
                                range = 1.0f..1.4f,
                                onValueChange = { cz -> onUpdateItemV38(item.id, null, null, cz, null, false) },
                                testTag = "rank_crop_zoom_${item.id}"
                            )
                            Text(
                                text = "Item Color Boost (+8% Sat, Highlight-Safe)",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioOnSurfaceMuted
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf<Pair<Boolean?, String>>(
                                    null to "Inherit",
                                    true to "On",
                                    false to "Off"
                                ).forEach { (valChoice, label) ->
                                    FilterChip(
                                        selected = item.videoColorBoost == valChoice,
                                        onClick = {
                                            if (valChoice == null) {
                                                onUpdateItemV38(item.id, null, null, null, null, true)
                                            } else {
                                                onUpdateItemV38(item.id, null, null, null, valChoice, false)
                                            }
                                        },
                                        label = { Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = StudioSecondary,
                                            selectedLabelColor = StudioBackground
                                        ),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("rank_color_boost_${item.id}_${label.lowercase()}")
                                    )
                                }
                            }
                        }
                    }

                    // 3. Climax B&W Drop
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("B&W Climax Freeze Drop", style = MaterialTheme.typography.bodySmall, color = StudioOnSurface)
                            Text("Desaturated B&W + micro-shake + emoji pop at beat", style = MaterialTheme.typography.labelSmall, color = StudioOnSurfaceMuted)
                        }
                        Switch(
                            checked = item.climaxBwDrop,
                            onCheckedChange = {
                                onUpdateItemV36(item.id, null, null, null, null, null, null, it, null, null, null)
                            },
                            modifier = Modifier.testTag("rank_climax_bw_switch_${item.id}")
                        )
                    }
                    if (item.climaxBwDrop) {
                        var bwDurTxt by remember(item.id, item.climaxBwDurationSec) {
                            mutableStateOf(String.format(Locale.US, "%.2f", item.climaxBwDurationSec))
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = item.climaxEmoji,
                                onValueChange = {
                                    onUpdateItemV36(item.id, null, null, null, null, null, null, null, null, it, null)
                                },
                                label = { Text("Emoji") },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(0.55f)
                            )
                            OutlinedTextField(
                                value = bwDurTxt,
                                onValueChange = { txt ->
                                    bwDurTxt = txt
                                    txt.toFloatOrNull()?.let { sec ->
                                        onUpdateItemV36(item.id, null, null, null, null, null, null, null, sec, null, null)
                                    }
                                },
                                label = { Text("Dur (s)") },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(0.55f)
                            )
                            listOf("💀", "🤯", "😭", "🔥").forEach { em ->
                                FilterChip(
                                    selected = item.climaxEmoji == em,
                                    onClick = {
                                        onUpdateItemV36(item.id, null, null, null, null, null, null, null, null, em, null)
                                    },
                                    label = { Text(em, maxLines = 1, softWrap = false) },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                )
                            }
                        }
                    }

                    // 3b. 0:00 Visual Focus Callout
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("0:00 Visual Focus Callout", style = MaterialTheme.typography.bodySmall, color = StudioOnSurface)
                            Text("Animated circle ring, pointer arrow, or ? spotlight", style = MaterialTheme.typography.labelSmall, color = StudioOnSurfaceMuted)
                        }
                        Switch(
                            checked = item.focusCallout != null,
                            onCheckedChange = { enabled ->
                                if (enabled) {
                                    onUpdateFocusCallout(
                                        item.id,
                                        item.focusCallout ?: RankingFocusCallout()
                                    )
                                } else {
                                    onUpdateFocusCallout(item.id, null)
                                }
                            },
                            modifier = Modifier.testTag("rank_focus_callout_switch_${item.id}")
                        )
                    }
                    val callout = item.focusCallout
                    if (callout != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            RankingFocusCalloutType.entries.forEach { cType ->
                                FilterChip(
                                    selected = callout.type == cType,
                                    onClick = { onUpdateFocusCallout(item.id, callout.copy(type = cType)) },
                                    label = { Text(cType.label, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = StudioSecondary,
                                        selectedLabelColor = StudioBackground
                                    ),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("rank_focus_type_${item.id}_${cType.jsonValue}")
                                )
                            }
                        }
                        var xTxt by remember(item.id, callout.x) { mutableStateOf(String.format(Locale.US, "%.2f", callout.x)) }
                        var yTxt by remember(item.id, callout.y) { mutableStateOf(String.format(Locale.US, "%.2f", callout.y)) }
                        var sTxt by remember(item.id, callout.startSec) { mutableStateOf(String.format(Locale.US, "%.2f", callout.startSec)) }
                        var eTxt by remember(item.id, callout.endSec) { mutableStateOf(String.format(Locale.US, "%.2f", callout.endSec)) }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(
                                value = xTxt,
                                onValueChange = { txt ->
                                    xTxt = txt
                                    txt.toFloatOrNull()?.let { v ->
                                        onUpdateFocusCallout(item.id, callout.copy(x = v.coerceIn(0f, 1f)))
                                    }
                                },
                                label = { Text("X (0–1)") },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f).testTag("rank_focus_x_${item.id}")
                            )
                            OutlinedTextField(
                                value = yTxt,
                                onValueChange = { txt ->
                                    yTxt = txt
                                    txt.toFloatOrNull()?.let { v ->
                                        onUpdateFocusCallout(item.id, callout.copy(y = v.coerceIn(0f, 1f)))
                                    }
                                },
                                label = { Text("Y (0–1)") },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f).testTag("rank_focus_y_${item.id}")
                            )
                            OutlinedTextField(
                                value = callout.colorHex,
                                onValueChange = { hex ->
                                    onUpdateFocusCallout(item.id, callout.copy(colorHex = hex))
                                },
                                label = { Text("Color") },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1.1f).testTag("rank_focus_color_${item.id}")
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(
                                value = sTxt,
                                onValueChange = { txt ->
                                    sTxt = txt
                                    txt.toFloatOrNull()?.let { v ->
                                        val safeS = v.coerceAtLeast(0f)
                                        val safeE = maxOf(callout.endSec, safeS + 0.1f)
                                        onUpdateFocusCallout(item.id, callout.copy(startSec = safeS, endSec = safeE))
                                    }
                                },
                                label = { Text("Start (s)") },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f).testTag("rank_focus_start_${item.id}")
                            )
                            OutlinedTextField(
                                value = eTxt,
                                onValueChange = { txt ->
                                    eTxt = txt
                                    txt.toFloatOrNull()?.let { v ->
                                        val safeE = maxOf(callout.startSec + 0.1f, v)
                                        onUpdateFocusCallout(item.id, callout.copy(endSec = safeE))
                                    }
                                },
                                label = { Text("End (s)") },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f).testTag("rank_focus_end_${item.id}")
                            )
                        }
                        OutlinedButton(
                            onClick = { onStartPickFocusCallout(item.id) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("rank_focus_tap_place_${item.id}")
                        ) {
                            Icon(Icons.Default.TouchApp, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isPickingFocusCallout) "Tap Preview Video Now..." else "Tap Video to Place",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        StudioSliderRow(
                            label = "Callout Radius",
                            valueText = "${(callout.radius * 100f).toInt()}%",
                            value = callout.radius.coerceIn(0.05f, 0.35f),
                            range = 0.05f..0.35f,
                            onValueChange = { r -> onUpdateFocusCallout(item.id, callout.copy(radius = r)) },
                            testTag = "rank_focus_radius_${item.id}"
                        )
                        StudioSliderRow(
                            label = "Stroke Width",
                            valueText = "${callout.strokeWidth.toInt()}px",
                            value = callout.strokeWidth.coerceIn(4f, 22f),
                            range = 4f..22f,
                            onValueChange = { sw -> onUpdateFocusCallout(item.id, callout.copy(strokeWidth = sw)) },
                            testTag = "rank_focus_stroke_${item.id}"
                        )
                        var rxTxt by remember(item.id, callout.rx) {
                            mutableStateOf(if (callout.rx > 0f) String.format(Locale.US, "%.2f", callout.rx) else "")
                        }
                        var ryTxt by remember(item.id, callout.ry) {
                            mutableStateOf(if (callout.ry > 0f) String.format(Locale.US, "%.2f", callout.ry) else "")
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(
                                value = rxTxt,
                                onValueChange = { txt ->
                                    rxTxt = txt
                                    val v = if (txt.isBlank()) 0f else txt.toFloatOrNull()
                                    if (v != null) {
                                        onUpdateFocusCallout(item.id, callout.copy(rx = v.coerceIn(0f, 0.45f)))
                                    }
                                },
                                label = { Text("Oval Rx (opt)") },
                                placeholder = { Text("Auto") },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f).testTag("rank_focus_rx_${item.id}")
                            )
                            OutlinedTextField(
                                value = ryTxt,
                                onValueChange = { txt ->
                                    ryTxt = txt
                                    val v = if (txt.isBlank()) 0f else txt.toFloatOrNull()
                                    if (v != null) {
                                        onUpdateFocusCallout(item.id, callout.copy(ry = v.coerceIn(0f, 0.45f)))
                                    }
                                },
                                label = { Text("Oval Ry (opt)") },
                                placeholder = { Text("Auto") },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f).testTag("rank_focus_ry_${item.id}")
                            )
                        }
                        if (callout.type == RankingFocusCalloutType.ARROW) {
                            StudioSliderRow(
                                label = "Arrow Angle",
                                valueText = "${callout.angle.toInt()}°",
                                value = callout.angle.coerceIn(-180f, 180f),
                                range = -180f..180f,
                                onValueChange = { ang -> onUpdateFocusCallout(item.id, callout.copy(angle = ang)) },
                                testTag = "rank_focus_angle_${item.id}"
                            )
                        }
                    }

                    // 4. Meme Overlays
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Meme Overlays (${item.memeOverlays.size})",
                            style = MaterialTheme.typography.labelLarge,
                            color = StudioOnSurface
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (item.memeOverlays.any { it.prompt.isNotBlank() || it.img.isNotBlank() }) {
                                TextButton(
                                    onClick = onPrefetchMemes,
                                    modifier = Modifier.minimumInteractiveComponentSize().testTag("rank_prefetch_memes_btn_${item.id}")
                                ) {
                                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Gen AI", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                                }
                            }
                            TextButton(
                                onClick = {
                                    val nextOffset = ((item.memeOverlays.lastOrNull()?.let { it.offsetSec + it.durationSec } ?: 0.5f))
                                        .coerceIn(0f, (item.clipDurationMs / 1000f - 0.3f).coerceAtLeast(0f))
                                    val added = RankingMemeOverlay(
                                        prompt = "shocked reaction face wide eyes",
                                        style = MemeOverlayStyle.GHOST_BLEND,
                                        offsetSec = nextOffset,
                                        durationSec = 1.0f,
                                        opacity = 0.55f
                                    )
                                    onUpdateItemV36(item.id, null, null, null, null, null, null, null, null, null, item.memeOverlays + added)
                                },
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("rank_add_meme_btn_${item.id}")
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Add Meme", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    item.memeOverlays.forEachIndexed { idx, ov ->
                        Surface(
                            color = StudioSurfaceElevated,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, StudioBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val statusText = when {
                                        ov.style == MemeOverlayStyle.HOST_CUTAWAY_POP -> "Host Zoom"
                                        !ov.resolvedUri.isNullOrBlank() -> "Ready"
                                        ov.prompt.isNotBlank() -> "AI Pending / Fallback"
                                        else -> "Comic Burst Fallback"
                                    }
                                    Text(
                                        text = "Meme #${idx + 1} · $statusText",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = StudioSecondary,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedButton(
                                        onClick = { pickingVaultOverlayIndex = idx },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        modifier = Modifier.minimumInteractiveComponentSize().testTag("pick_vault_meme_btn_${item.id}_$idx")
                                    ) {
                                        Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Pick Meme from Vault", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                                    }
                                    IconButton(
                                        onClick = {
                                            val updated = item.memeOverlays.filterIndexed { i, _ -> i != idx }
                                            onUpdateItemV36(item.id, null, null, null, null, null, null, null, null, null, updated)
                                        }
                                    ) {
                                        Icon(Icons.Default.DeleteOutline, contentDescription = "Remove meme overlay", tint = StudioOnSurfaceMuted)
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    MemeOverlayStyle.entries.forEach { st ->
                                        FilterChip(
                                            selected = ov.style == st,
                                            onClick = {
                                                val updated = item.memeOverlays.mapIndexed { i, e ->
                                                    if (i == idx) e.copy(style = st) else e
                                                }
                                                onUpdateItemV36(item.id, null, null, null, null, null, null, null, null, null, updated)
                                            },
                                            label = { Text(st.label, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = StudioSecondary,
                                                selectedLabelColor = StudioBackground
                                            ),
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        )
                                    }
                                }

                                if (ov.style != MemeOverlayStyle.HOST_CUTAWAY_POP) {
                                    val ovRegenKey = "${item.id}:$idx"
                                    val isOvRegenerating = ovRegenKey in regeneratingMemeKeys
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        MemePreviewThumbnail(
                                            resolvedUri = ov.resolvedUri,
                                            isLoading = isOvRegenerating,
                                            contentDescription = "Meme overlay #${idx + 1} preview",
                                            modifier = Modifier.size(width = 54.dp, height = 72.dp)
                                        )
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            OutlinedTextField(
                                                value = ov.img,
                                                onValueChange = { imgName ->
                                                    val updated = item.memeOverlays.mapIndexed { i, e ->
                                                        if (i == idx) e.copy(img = imgName, resolvedUri = null) else e
                                                    }
                                                    onUpdateItemV36(item.id, null, null, null, null, null, null, null, null, null, updated)
                                                },
                                                label = { Text("Vault Image (img)") },
                                                singleLine = true,
                                                textStyle = MaterialTheme.typography.bodySmall,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            OutlinedTextField(
                                                value = ov.prompt,
                                                onValueChange = { p ->
                                                    val updated = item.memeOverlays.mapIndexed { i, e ->
                                                        if (i == idx) e.copy(prompt = p, resolvedUri = if (e.img.isNotBlank()) e.resolvedUri else null) else e
                                                    }
                                                    onUpdateItemV36(item.id, null, null, null, null, null, null, null, null, null, updated)
                                                },
                                                label = { Text("Cloudflare AI Meme Prompt") },
                                                singleLine = true,
                                                textStyle = MaterialTheme.typography.bodySmall,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }
                                    Text("Art Style", style = MaterialTheme.typography.labelSmall, color = StudioOnSurfaceMuted)
                                    Row(
                                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        MemeArtStyle.entries.forEach { artStyle ->
                                            FilterChip(
                                                selected = ov.artStyle == artStyle,
                                                onClick = {
                                                    val updated = item.memeOverlays.mapIndexed { i, e ->
                                                        if (i == idx) e.copy(artStyle = artStyle, resolvedUri = if (e.img.isNotBlank()) e.resolvedUri else null) else e
                                                    }
                                                    onUpdateItemV36(item.id, null, null, null, null, null, null, null, null, null, updated)
                                                },
                                                label = { Text(artStyle.label, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                                                colors = FilterChipDefaults.filterChipColors(
                                                    selectedContainerColor = StudioPrimary,
                                                    selectedLabelColor = StudioOnPrimary
                                                ),
                                                modifier = Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .testTag("meme_art_style_${item.id}_${idx}_${artStyle.jsonValue}")
                                            )
                                        }
                                    }
                                    if (ov.prompt.isNotBlank()) {
                                        OutlinedButton(
                                            onClick = { onRegenerateMeme(item.id, idx) },
                                            enabled = !isOvRegenerating,
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .minimumInteractiveComponentSize()
                                                .testTag("regen_overlay_meme_btn_${item.id}_$idx")
                                        ) {
                                            if (isOvRegenerating) {
                                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = StudioPrimary)
                                            } else {
                                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                                            }
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = if (isOvRegenerating) "Regenerating…" else "Regenerate Image",
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }

                                var offTxt by remember(item.id, idx, item.memeOverlays.size, ov.offsetSec) {
                                    mutableStateOf(String.format(Locale.US, "%.2f", ov.offsetSec))
                                }
                                var durTxt by remember(item.id, idx, item.memeOverlays.size, ov.durationSec) {
                                    mutableStateOf(String.format(Locale.US, "%.2f", ov.durationSec))
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedTextField(
                                        value = offTxt,
                                        onValueChange = { txt ->
                                            offTxt = txt
                                            txt.toFloatOrNull()?.let { sec ->
                                                val updated = item.memeOverlays.mapIndexed { i, e ->
                                                    if (i == idx) e.copy(offsetSec = sec.coerceAtLeast(0f)) else e
                                                }
                                                onUpdateItemV36(item.id, null, null, null, null, null, null, null, null, null, updated)
                                            }
                                        },
                                        label = { Text("Offset (s)") },
                                        singleLine = true,
                                        textStyle = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedTextField(
                                        value = durTxt,
                                        onValueChange = { txt ->
                                            durTxt = txt
                                            txt.toFloatOrNull()?.let { sec ->
                                                val updated = item.memeOverlays.mapIndexed { i, e ->
                                                    if (i == idx) e.copy(durationSec = sec.coerceIn(0.2f, 8.0f)) else e
                                                }
                                                onUpdateItemV36(item.id, null, null, null, null, null, null, null, null, null, updated)
                                            }
                                        },
                                        label = { Text("Dur (s)") },
                                        singleLine = true,
                                        textStyle = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                if (ov.style == MemeOverlayStyle.GHOST_BLEND) {
                                    StudioSliderRow(
                                        label = "Ghost Blend Opacity",
                                        valueText = "${(ov.opacity.coerceIn(0.15f, 0.90f) * 100).toInt()}%",
                                        value = ov.opacity.coerceIn(0.15f, 0.90f),
                                        range = 0.15f..0.90f,
                                        onValueChange = { op ->
                                            val updated = item.memeOverlays.mapIndexed { i, e ->
                                                if (i == idx) e.copy(opacity = op) else e
                                            }
                                            onUpdateItemV36(item.id, null, null, null, null, null, null, null, null, null, updated)
                                        },
                                        testTag = "meme_opacity_${item.id}_$idx"
                                    )
                                }
                            }
                        }
                    }

                    // 5. Post-Clip Reaction Meme (Phase C)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Post-Clip Reaction Meme (Phase C)", style = MaterialTheme.typography.bodySmall, color = StudioOnSurface)
                            Text("Full-viewport absurd reaction cut after video finishes", style = MaterialTheme.typography.labelSmall, color = StudioOnSurfaceMuted)
                        }
                        Switch(
                            checked = item.postClipMeme != null,
                            onCheckedChange = { enabled ->
                                if (enabled) {
                                    onUpdateItemV37(
                                        item.id,
                                        null,
                                        item.postClipMeme ?: RankingPostClipMeme(
                                            prompt = "shocked wide eyes jaw drop reaction",
                                            durationSec = 1.0f
                                        ),
                                        false
                                    )
                                } else {
                                    onUpdateItemV37(item.id, null, null, true)
                                }
                            },
                            modifier = Modifier.testTag("rank_post_clip_meme_switch_${item.id}")
                        )
                    }
                    val postMeme = item.postClipMeme
                    if (postMeme != null) {
                        val postRegenKey = "${item.id}:-1"
                        val isPostRegenerating = postRegenKey in regeneratingMemeKeys
                        Surface(
                            color = StudioSurfaceElevated,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, StudioBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val pmStatus = when {
                                        isPostRegenerating -> "Regenerating…"
                                        !postMeme.resolvedUri.isNullOrBlank() -> "Ready"
                                        postMeme.prompt.isNotBlank() -> "AI Pending / Fallback"
                                        else -> "Pick Vault or Prompt"
                                    }
                                    Text(
                                        text = "Phase C · $pmStatus",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = StudioSecondary,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        OutlinedButton(
                                            onClick = { pickingVaultOverlayIndex = -1 },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                            modifier = Modifier.minimumInteractiveComponentSize().testTag("pick_vault_post_meme_btn_${item.id}")
                                        ) {
                                            Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(14.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Vault", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                                        }
                                        TextButton(
                                            onClick = onPrefetchMemes,
                                            modifier = Modifier.minimumInteractiveComponentSize().testTag("gen_ai_post_meme_btn_${item.id}")
                                        ) {
                                            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(14.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Gen AI", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    PostClipMemeZoomStyle.entries.forEach { zStyle ->
                                        FilterChip(
                                            selected = postMeme.zoomStyle == zStyle,
                                            onClick = {
                                                onUpdateItemV37(item.id, null, postMeme.copy(zoomStyle = zStyle), false)
                                            },
                                            label = { Text(zStyle.label, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = StudioSecondary,
                                                selectedLabelColor = StudioBackground
                                            ),
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    MemePreviewThumbnail(
                                        resolvedUri = postMeme.resolvedUri,
                                        isLoading = isPostRegenerating,
                                        contentDescription = "Post-clip reaction meme preview for slot #${item.rank}",
                                        modifier = Modifier.size(width = 66.dp, height = 88.dp)
                                    )
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        OutlinedTextField(
                                            value = postMeme.img,
                                            onValueChange = { imgName ->
                                                onUpdateItemV37(item.id, null, postMeme.copy(img = imgName, resolvedUri = null), false)
                                            },
                                            label = { Text("Vault Image (img)") },
                                            singleLine = true,
                                            textStyle = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.fillMaxWidth().testTag("rank_post_meme_img_${item.id}")
                                        )
                                        OutlinedTextField(
                                            value = postMeme.prompt,
                                            onValueChange = { p ->
                                                onUpdateItemV37(
                                                    item.id,
                                                    null,
                                                    postMeme.copy(prompt = p, resolvedUri = if (postMeme.img.isNotBlank()) postMeme.resolvedUri else null),
                                                    false
                                                )
                                            },
                                            label = { Text("Absurd AI Prompt") },
                                            singleLine = true,
                                            textStyle = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.fillMaxWidth().testTag("rank_post_meme_prompt_${item.id}")
                                        )
                                    }
                                }

                                Text("Art Style", style = MaterialTheme.typography.labelSmall, color = StudioOnSurfaceMuted)
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    MemeArtStyle.entries.forEach { artStyle ->
                                        FilterChip(
                                            selected = postMeme.artStyle == artStyle,
                                            onClick = {
                                                onUpdateItemV37(
                                                    item.id,
                                                    null,
                                                    postMeme.copy(
                                                        artStyle = artStyle,
                                                        resolvedUri = if (postMeme.img.isNotBlank()) postMeme.resolvedUri else null
                                                    ),
                                                    false
                                                )
                                            },
                                            label = { Text(artStyle.label, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = StudioPrimary,
                                                selectedLabelColor = StudioOnPrimary
                                            ),
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("post_meme_art_style_${item.id}_${artStyle.jsonValue}")
                                        )
                                    }
                                }

                                if (postMeme.prompt.isNotBlank()) {
                                    OutlinedButton(
                                        onClick = { onRegenerateMeme(item.id, -1) },
                                        enabled = !isPostRegenerating,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .minimumInteractiveComponentSize()
                                            .testTag("regen_post_meme_btn_${item.id}")
                                    ) {
                                        if (isPostRegenerating) {
                                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = StudioPrimary)
                                        } else {
                                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                                        }
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = if (isPostRegenerating) "Regenerating…" else "Regenerate Image",
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }

                                StudioSliderRow(
                                    label = "Phase C Duration",
                                    valueText = String.format(Locale.US, "%.2fs", postMeme.durationSec.coerceIn(0.5f, 2.0f)),
                                    value = postMeme.durationSec.coerceIn(0.5f, 2.0f),
                                    range = 0.5f..2.0f,
                                    onValueChange = { dur ->
                                        onUpdateItemV37(item.id, null, postMeme.copy(durationSec = dur), false)
                                    },
                                    testTag = "rank_post_meme_dur_${item.id}"
                                )

                                OutlinedTextField(
                                    value = postMeme.sfx,
                                    onValueChange = { sfxCue ->
                                        onUpdateItemV37(item.id, null, postMeme.copy(sfx = sfxCue), false)
                                    },
                                    label = { Text("Phase C SFX (cue or Vault audio)") },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.fillMaxWidth().testTag("rank_post_meme_sfx_${item.id}")
                                )

                                StudioSliderRow(
                                    label = "Phase C SFX Volume",
                                    valueText = "${(postMeme.sfxVolume.coerceIn(0f, 1f) * 100f).toInt()}%",
                                    value = postMeme.sfxVolume.coerceIn(0f, 1f),
                                    range = 0f..1f,
                                    onValueChange = { vol ->
                                        onUpdateItemV37(item.id, null, postMeme.copy(sfxVolume = vol), false)
                                    },
                                    testTag = "rank_post_meme_sfx_vol_${item.id}"
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun VaultMemeImagePickerDialog(
    vaultImages: List<MediaVaultItem>,
    onDismiss: () -> Unit,
    onSelectImage: (MediaVaultItem) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioSurface,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Image, contentDescription = null, tint = StudioSecondary)
                Text("Pick Meme from Vault", color = StudioOnSurface)
            }
        },
        text = {
            if (vaultImages.isEmpty()) {
                Text(
                    text = "No image files in your Vault yet. Add .jpg/.png/.webp reaction images in Step 2 Vault first, or enter an AI prompt.",
                    color = StudioOnSurfaceMuted
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 300.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(vaultImages, key = { it.uri }) { imgItem ->
                        Surface(
                            color = StudioSurfaceElevated,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, StudioBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .clickable { onSelectImage(imgItem) }
                                .testTag("vault_image_choice_${imgItem.displayName}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.Image, contentDescription = null, tint = StudioSecondary, modifier = Modifier.size(18.dp))
                                Text(
                                    text = imgItem.displayName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StudioOnSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

@Composable
private fun MemePreviewThumbnail(
    resolvedUri: String?,
    isLoading: Boolean,
    contentDescription: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val imageBitmap by produceState<ImageBitmap?>(initialValue = null, resolvedUri) {
        value = if (resolvedUri.isNullOrBlank()) {
            null
        } else {
            withContext(Dispatchers.IO) {
                AiMemeRepository.decodeScaledBitmap(context, resolvedUri, maxWidthPx = 240)?.asImageBitmap()
            }
        }
    }
    Surface(
        color = StudioBackground,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, StudioBorder),
        modifier = modifier
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            val bmp = imageBitmap
            when {
                isLoading -> CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = StudioPrimary
                )
                bmp != null -> Image(
                    bitmap = bmp,
                    contentDescription = contentDescription,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(8.dp))
                )
                else -> Icon(
                    imageVector = Icons.Default.Image,
                    contentDescription = contentDescription,
                    tint = StudioOnSurfaceMuted,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}


