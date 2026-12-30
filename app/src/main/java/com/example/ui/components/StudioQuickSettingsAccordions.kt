package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SwapVert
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
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.AspectRatioMode
import com.example.model.BrandPreset
import com.example.model.CardTheme
import com.example.model.CommentaryStyle
import com.example.model.PipCorner
import com.example.model.ProjectMode
import com.example.model.RankingBgmVibe
import com.example.model.RankingFlashStyle
import com.example.model.RankingOrder
import com.example.model.RankingStyle
import com.example.model.ReactionLayout
import com.example.model.RecapColorPreset
import com.example.model.RecapFitMode
import com.example.model.RecapFraming
import com.example.model.RhymeMode
import com.example.model.RhymeProject
import com.example.model.RhymeVideoFilter
import com.example.parser.RhymeJsonParser
import com.example.render.HostArchetype
import com.example.render.HostStage
import com.example.render.HostTheme
import com.example.render.RhymeCheckLayoutHelper
import com.example.render.ViewportTexture
import com.example.ui.theme.StudioBackground
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioOnPrimary
import com.example.ui.theme.StudioOnSurface
import com.example.ui.theme.StudioOnSurfaceMuted
import com.example.ui.theme.StudioPrimary
import com.example.ui.theme.StudioSecondary
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioTheme
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun StudioAccordionCard(
    title: String,
    subtitle: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    testTag: String,
    content: @Composable () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = StudioSurface),
        border = BorderStroke(1.dp, StudioBorder),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .testTag(testTag),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = StudioOnSurface,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioOnSurfaceMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                    tint = StudioTheme.colors.primaryText
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    content()
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FramingStyleAccordionContent(
    project: RhymeProject,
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
    onUpdateRecapConfig: (String, String, AspectRatioMode, RecapFraming, Boolean, RecapFitMode, Float, RecapColorPreset, Float) -> Unit,
    onUpdateRankingConfig: (String, String, RankingOrder, CommentaryStyle, RankingStyle, Int, String, String, Int, Boolean, Float, Float) -> Unit,
    onToggleRankingCommentaryCaptions: (Boolean) -> Unit,
    onUpdateRankingHostConfig: (Boolean?, HostArchetype?, HostTheme?, Boolean, HostStage?, Boolean, Boolean?) -> Unit,
    onUpdateRankingOverdriveConfig: (Boolean?, Boolean?, Boolean?, Boolean?, ViewportTexture?, Boolean?) -> Unit,
    onToggleHeavyEditOverdriveAll: (Boolean) -> Unit,
    onUpdateRankingHygieneConfig: (Float?, Boolean?, Float?, Boolean?, Boolean?) -> Unit,
    onUpdateRankingV36Config: (RankingFlashStyle?, Boolean?, Boolean?, RankingBgmVibe?) -> Unit,
    onUpdateKineticBottomCaptions: (Boolean?) -> Unit = {},
    onUpdateRankingBrandWatermark: (String) -> Unit = {},
    onUpdateRankingV38Config: (Float?, Boolean?, Boolean?) -> Unit = { _, _, _ -> },
    onUpdateReactionConfig: (String, String, ReactionLayout, Float, Boolean, PipCorner, Float) -> Unit,
    onUpdateRhymeVisualFx: (RhymeVideoFilter, Boolean, String) -> Unit,
    onUpdateBrandHandle: (String, Boolean) -> Unit = { _, _ -> }
) {
    when (project.mode) {
        ProjectMode.RHYME_CHECK -> {
            var emcee by remember(project.id, project.emcee) { mutableStateOf(project.emcee) }
            var title by remember(project.id, project.title) { mutableStateOf(project.title) }
            var badge by remember(project.id, project.badge) { mutableStateOf(project.badge) }
            var watermark by remember(project.id, project.watermark) { mutableStateOf(project.watermark) }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Card Theme & Framing", style = MaterialTheme.typography.labelLarge, color = StudioOnSurface)
                TextButton(
                    onClick = onResetFraming,
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("reset_framing_btn")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Reset", maxLines = 1, softWrap = false)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CardTheme.entries.forEach { theme ->
                    FilterChip(
                        selected = project.cardTheme == theme,
                        onClick = { onUpdateCardTheme(theme) },
                        label = { Text(theme.label, maxLines = 1, softWrap = false) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = StudioPrimary,
                            selectedLabelColor = StudioOnPrimary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("card_theme_${theme.jsonValue}")
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    "fliptop_clean" to "FlipTop Clean Crop",
                    "center_left" to "Center Left-Shift",
                    "reset_105" to "Reset 1.05×"
                ).forEach { (presetId, label) ->
                    OutlinedButton(
                        onClick = { onApplyFramingPreset(presetId) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .defaultMinSize(minHeight = 44.dp)
                            .testTag("framing_preset_$presetId")
                    ) {
                        Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                    }
                }
            }

            val clampedSplit = project.splitRatio.coerceIn(
                RhymeCheckLayoutHelper.MIN_SPLIT_RATIO,
                RhymeCheckLayoutHelper.MAX_SPLIT_RATIO
            )
            StudioSliderRow(
                "Split Ratio (Top Card)",
                "${(clampedSplit * 100).roundToInt()}%",
                clampedSplit,
                RhymeCheckLayoutHelper.MIN_SPLIT_RATIO..RhymeCheckLayoutHelper.MAX_SPLIT_RATIO,
                onUpdateSplitRatio,
                "split_ratio_slider"
            )
            StudioSliderRow("Font Scale", String.format(Locale.US, "%.2f×", project.fontScale), project.fontScale, 0.80f..1.30f, onUpdateFontScale, "font_scale_slider")
            StudioSliderRow("Video Zoom", String.format(Locale.US, "%.2f×", project.videoZoom), project.videoZoom, 1.0f..2.2f, { onUpdateFraming(it, project.videoOffsetX, project.videoOffsetY) }, "video_zoom_slider")
            StudioSliderRow("Pan X", String.format(Locale.US, "%+.2f", project.videoOffsetX), project.videoOffsetX, -0.5f..0.5f, { onUpdateFraming(project.videoZoom, it, project.videoOffsetY) }, "video_pan_x_slider")
            StudioSliderRow("Pan Y", String.format(Locale.US, "%+.2f", project.videoOffsetY), project.videoOffsetY, -0.5f..0.5f, { onUpdateFraming(project.videoZoom, project.videoOffsetX, it) }, "video_pan_y_slider")

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = emcee,
                    onValueChange = { emcee = it; onUpdateHeader(it, title, badge, watermark) },
                    label = { Text("Emcee") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = badge,
                    onValueChange = { badge = it; onUpdateHeader(emcee, title, it, watermark) },
                    label = { Text("Badge") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            OutlinedTextField(
                value = title,
                onValueChange = { title = it; onUpdateHeader(emcee, it, badge, watermark) },
                label = { Text("Battle / Song Title") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = watermark,
                    onValueChange = { watermark = it; onUpdateHeader(emcee, title, badge, it) },
                    label = { Text("Watermark (@channel)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Bar Line", style = MaterialTheme.typography.labelSmall, color = StudioOnSurfaceMuted)
                    Switch(checked = project.showActiveUnderline, onCheckedChange = onUpdateShowUnderline)
                }
            }

            var quickBrandHandle by remember(project.persistentBrandHandle) {
                mutableStateOf(project.persistentBrandHandle)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedTextField(
                    value = quickBrandHandle,
                    onValueChange = {
                        quickBrandHandle = it
                        onUpdateBrandHandle(it, project.lockBrandHandle)
                    },
                    label = { Text("Equalizer Handle (default @rhymecheckph)") },
                    singleLine = true,
                    trailingIcon = {
                        if (quickBrandHandle.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    quickBrandHandle = ""
                                    onUpdateBrandHandle("", project.lockBrandHandle)
                                },
                                modifier = Modifier.testTag("quick_clear_brand_handle_btn")
                            ) {
                                Icon(Icons.Default.Clear, contentDescription = "Clear brand handle", tint = StudioOnSurfaceMuted)
                            }
                        }
                    },
                    modifier = Modifier.weight(1f).testTag("quick_brand_handle_input")
                )
                IconButton(
                    onClick = { onUpdateBrandHandle(quickBrandHandle, !project.lockBrandHandle) },
                    modifier = Modifier.testTag("quick_lock_brand_handle_btn")
                ) {
                    Icon(
                        imageVector = if (project.lockBrandHandle) Icons.Default.Lock else Icons.Default.LockOpen,
                        contentDescription = "Lock @rhymecheckph for all imports",
                        tint = if (project.lockBrandHandle) StudioPrimary else StudioOnSurfaceMuted
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Lock @rhymecheckph for all imports",
                    style = MaterialTheme.typography.labelMedium,
                    color = StudioOnSurfaceMuted,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = project.lockBrandHandle,
                    onCheckedChange = { onUpdateBrandHandle(quickBrandHandle, it) },
                    modifier = Modifier.testTag("quick_lock_brand_handle_switch")
                )
            }

            Text("Layer 3 Video Filter", style = MaterialTheme.typography.labelMedium, color = StudioOnSurfaceMuted)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RhymeVideoFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = project.videoFilter == filter,
                        onClick = { onUpdateRhymeVisualFx(filter, project.haymakerShake, project.haymakerSfx) },
                        label = { Text(filter.label, maxLines = 1, softWrap = false) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = StudioSecondary,
                            selectedLabelColor = StudioBackground
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("rhyme_filter_${filter.jsonValue}")
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Haymaker Shake", style = MaterialTheme.typography.bodyMedium, color = StudioOnSurface)
                    Text(
                        text = "120ms camera punch + shake on haymaker bars",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioOnSurfaceMuted
                    )
                }
                Switch(
                    checked = project.haymakerShake,
                    onCheckedChange = { onUpdateRhymeVisualFx(project.videoFilter, it, project.haymakerSfx) },
                    modifier = Modifier.testTag("rhyme_haymaker_shake_switch")
                )
            }

            var countLabelDraft by remember(project.id, project.countLabel) {
                mutableStateOf(project.countLabel)
            }
            OutlinedTextField(
                value = countLabelDraft,
                onValueChange = {
                    countLabelDraft = it
                    onUpdateRhymeVisualSettings(it, null, false, null, null, null, null)
                },
                label = { Text("Scoreboard Count Label") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("rhyme_count_label_input")
            )
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("RHYMED SYLS", "MULTI-SYLS", "BARS HIT").forEach { presetLbl ->
                    FilterChip(
                        selected = project.countLabel.equals(presetLbl, ignoreCase = true),
                        onClick = {
                            countLabelDraft = presetLbl
                            onUpdateRhymeVisualSettings(presetLbl, null, false, null, null, null, null)
                        },
                        label = { Text(presetLbl, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    )
                }
            }

            Text("Rhyme Highlight Mode", style = MaterialTheme.typography.labelMedium, color = StudioOnSurfaceMuted)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = project.rhymeMode == null,
                    onClick = { onUpdateRhymeVisualSettings(null, null, true, null, null, null, null) },
                    label = { Text("Auto", maxLines = 1, softWrap = false) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = StudioPrimary,
                        selectedLabelColor = StudioOnPrimary
                    ),
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("rhyme_mode_auto")
                )
                RhymeMode.entries.forEach { mode ->
                    FilterChip(
                        selected = project.rhymeMode == mode,
                        onClick = { onUpdateRhymeVisualSettings(null, mode, false, null, null, null, null) },
                        label = { Text(mode.label, maxLines = 1, softWrap = false) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = StudioPrimary,
                            selectedLabelColor = StudioOnPrimary
                        ),
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("rhyme_mode_${mode.jsonValue}")
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Show Bucket Legend Chip", style = MaterialTheme.typography.bodyMedium, color = StudioOnSurface, modifier = Modifier.weight(1f))
                Switch(
                    checked = project.showLegend,
                    onCheckedChange = { onUpdateRhymeVisualSettings(null, null, false, it, null, null, null) },
                    modifier = Modifier.testTag("rhyme_show_legend_switch")
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Show Rhyme Scheme Rail (A/B/C)", style = MaterialTheme.typography.bodyMedium, color = StudioOnSurface, modifier = Modifier.weight(1f))
                Switch(
                    checked = project.showSchemeRail,
                    onCheckedChange = { onUpdateRhymeVisualSettings(null, null, false, null, null, it, null) },
                    modifier = Modifier.testTag("rhyme_show_scheme_rail_switch")
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Show Rhyme Connector Arcs", style = MaterialTheme.typography.bodyMedium, color = StudioOnSurface, modifier = Modifier.weight(1f))
                Switch(
                    checked = project.showRhymeArcs,
                    onCheckedChange = { onUpdateRhymeVisualSettings(null, null, false, null, null, null, it) },
                    modifier = Modifier.testTag("rhyme_show_arcs_switch")
                )
            }
            StudioSliderRow(
                label = "Visual Pre-Roll (ms)",
                valueText = "${project.visualPrerollMs} ms",
                value = project.visualPrerollMs.toFloat(),
                range = -120f..0f,
                onValueChange = { onUpdateRhymeVisualSettings(null, null, false, null, it.roundToInt(), null, null) },
                testTag = "rhyme_visual_preroll_slider"
            )

            Button(
                onClick = onApplyRhymeChannelPreset,
                colors = ButtonDefaults.buttonColors(
                    containerColor = StudioSecondary,
                    contentColor = StudioBackground
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("apply_rhyme_channel_preset_btn")
            ) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Apply Channel Preset (@rhymecheckph)", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
        }

        ProjectMode.MOVIE_RECAP -> {
            fun updateRecap(
                title: String = project.title,
                aspect: AspectRatioMode = project.recapAspectRatio,
                framing: RecapFraming = project.recapFraming,
                captions: Boolean = project.recapCaptionsEnabled,
                fit: RecapFitMode = project.recapFitMode,
                colorPreset: RecapColorPreset = project.recapColorPreset
            ) = onUpdateRecapConfig(
                title, project.watermark, aspect, framing, captions, fit,
                project.bgmVolume, colorPreset, project.sfxVolume
            )

            OutlinedTextField(
                value = project.title,
                onValueChange = { updateRecap(title = it) },
                label = { Text("Recap Hook Title") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AspectRatioMode.entries.forEach { aspect ->
                    FilterChip(
                        selected = project.recapAspectRatio == aspect,
                        onClick = { updateRecap(aspect = aspect) },
                        label = { Text(aspect.label, maxLines = 1, softWrap = false) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = StudioPrimary, selectedLabelColor = StudioOnPrimary),
                        modifier = Modifier.weight(1f).minimumInteractiveComponentSize()
                    )
                }
            }
            if (project.recapAspectRatio == AspectRatioMode.VERTICAL_9_16) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    RecapFraming.entries.forEach { framing ->
                        FilterChip(
                            selected = project.recapFraming == framing,
                            onClick = { updateRecap(framing = framing) },
                            label = { Text(framing.label, maxLines = 1, softWrap = false) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = StudioSecondary, selectedLabelColor = StudioBackground),
                            modifier = Modifier.minimumInteractiveComponentSize()
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RecapFitMode.entries.forEach { fit ->
                    FilterChip(
                        selected = project.recapFitMode == fit,
                        onClick = { updateRecap(fit = fit) },
                        label = { Text(fit.label, maxLines = 1, softWrap = false) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = StudioPrimary, selectedLabelColor = StudioOnPrimary),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    )
                }
            }
            Text("Color Preset", style = MaterialTheme.typography.labelMedium, color = StudioOnSurfaceMuted)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RecapColorPreset.entries.forEach { preset ->
                    FilterChip(
                        selected = project.recapColorPreset == preset,
                        onClick = { updateRecap(colorPreset = preset) },
                        label = { Text(preset.label, maxLines = 1, softWrap = false) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = StudioSecondary, selectedLabelColor = StudioBackground),
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("recap_color_${preset.jsonValue}")
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Burned-In Bottom Captions", style = MaterialTheme.typography.bodyMedium, color = StudioOnSurface)
                Switch(checked = project.recapCaptionsEnabled, onCheckedChange = { updateRecap(captions = it) })
            }
        }

        ProjectMode.RANKING -> {
            fun updateRank(
                order: RankingOrder = project.rankingOrder,
                style: RankingStyle = project.rankingStyle,
                totalSlots: Int = project.rankingTotalSlots,
                line1: String = project.rankingTitleLine1,
                line2: String = project.rankingTitleLine2,
                flashMs: Int = project.rankingFlashMs,
                centerPop: Boolean = project.rankingCenterPopIntro
            ) = onUpdateRankingConfig(
                project.title, project.watermark, order, project.rankingCommentaryStyle,
                style, totalSlots, line1, line2, flashMs, centerPop, project.bgmVolume, project.sfxVolume
            )

            OutlinedTextField(
                value = project.rankingTitleLine1,
                onValueChange = { updateRank(line1 = it) },
                label = { Text("Top Header Line 1") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = project.rankingTitleLine2,
                onValueChange = { updateRank(line2 = it) },
                label = { Text("Top Header Line 2 (supports [#HEX]...[/])") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RankingStyle.entries.forEach { st ->
                    FilterChip(
                        selected = project.rankingStyle == st,
                        onClick = { updateRank(style = st) },
                        label = { Text(st.label, maxLines = 1, softWrap = false) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = StudioPrimary, selectedLabelColor = StudioOnPrimary),
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("ranking_style_${st.jsonValue}")
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RankingOrder.entries.forEach { order ->
                    FilterChip(
                        selected = project.rankingOrder == order,
                        onClick = { updateRank(order = order) },
                        label = { Text(order.label, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = StudioSecondary, selectedLabelColor = StudioBackground),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Total Slots (1–10): ${project.rankingTotalSlots}", style = MaterialTheme.typography.bodyMedium, color = StudioOnSurface)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = { updateRank(totalSlots = (project.rankingTotalSlots - 1).coerceIn(1, 10)) },
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.minimumInteractiveComponentSize().defaultMinSize(minWidth = 48.dp, minHeight = 44.dp)
                    ) { Text("-", fontWeight = FontWeight.Bold) }
                    OutlinedButton(
                        onClick = { updateRank(totalSlots = (project.rankingTotalSlots + 1).coerceIn(1, 10)) },
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.minimumInteractiveComponentSize().defaultMinSize(minWidth = 48.dp, minHeight = 44.dp)
                    ) { Text("+", fontWeight = FontWeight.Bold) }
                }
            }
            StudioSliderRow(
                label = "Black-Flash Cut Transition",
                valueText = "${project.rankingFlashMs} ms",
                value = project.rankingFlashMs.toFloat(),
                range = 0f..350f,
                onValueChange = { updateRank(flashMs = it.roundToInt()) },
                testTag = "ranking_flash_ms_slider"
            )
            Text("Transition Flash Style", style = MaterialTheme.typography.labelLarge, color = StudioOnSurface)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RankingFlashStyle.entries.forEach { fs ->
                    FilterChip(
                        selected = project.flashStyle == fs,
                        onClick = { onUpdateRankingV36Config(fs, null, null, null) },
                        label = { Text(fs.label, maxLines = 1, softWrap = false) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = StudioSecondary,
                            selectedLabelColor = StudioBackground
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("ranking_flash_style_${fs.jsonValue}")
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Show Empty Rank Slots (1–N)", style = MaterialTheme.typography.bodyMedium, color = StudioOnSurface)
                    Text(
                        text = "Keep 1.–N. numbers visible from 0:00 while labels stay hidden until revealed",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioOnSurfaceMuted
                    )
                }
                Switch(
                    checked = project.showEmptyRankSlots,
                    onCheckedChange = { onUpdateRankingV36Config(null, it, null, null) },
                    modifier = Modifier.testTag("ranking_show_empty_slots_switch")
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Clean Minimal Edge-to-Edge", style = MaterialTheme.typography.bodyMedium, color = StudioOnSurface)
                    Text(
                        text = "Pure #000000 top bar, heavier bold title, no grid lines or viewport border",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioOnSurfaceMuted
                    )
                }
                Switch(
                    checked = project.cleanMinimalFrame,
                    onCheckedChange = { onUpdateRankingV36Config(null, null, it, null) },
                    modifier = Modifier.testTag("ranking_clean_minimal_switch")
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Kinetic Bottom Captions (${if (project.effectiveKineticBottomCaptions) "ON" else "OFF"})",
                    style = MaterialTheme.typography.bodyMedium,
                    color = StudioOnSurface
                )
                Text(
                    text = "1-word TTS-synced hook captions at Y=74% on items without White Intro Card",
                    style = MaterialTheme.typography.labelSmall,
                    color = StudioOnSurfaceMuted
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
                                .testTag("ranking_kinetic_captions_${label.lowercase()}")
                        )
                    }
                }
            }
            OutlinedTextField(
                value = project.brandWatermark,
                onValueChange = onUpdateRankingBrandWatermark,
                label = { Text("Brand Watermark (Y=83% centered, e.g. @dogedogranks)") },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ranking_brand_watermark_input")
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("0.6s Center Pop Intro", style = MaterialTheme.typography.bodyMedium, color = StudioOnSurface)
                Switch(checked = project.rankingCenterPopIntro, onCheckedChange = { updateRank(centerPop = it) })
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Show Commentary Captions", style = MaterialTheme.typography.bodyMedium, color = StudioOnSurface)
                    Text(
                        text = "Show bottom commentary box (TTS & ducking stay active)",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioOnSurfaceMuted
                    )
                }
                Switch(
                    checked = project.showCommentaryCaptions,
                    onCheckedChange = onToggleRankingCommentaryCaptions,
                    modifier = Modifier.testTag("ranking_commentary_captions_switch")
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("2.5D Host Mascot", style = MaterialTheme.typography.bodyMedium, color = StudioOnSurface)
                    Text(
                        text = "Lip-synced animated commentator in bottom-left safe zone",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioOnSurfaceMuted
                    )
                }
                Switch(
                    checked = project.hostMascotEnabled,
                    onCheckedChange = { enabled ->
                        onUpdateRankingHostConfig(enabled, null, null, false, null, false, null)
                    },
                    modifier = Modifier.testTag("ranking_host_mascot_switch")
                )
            }
            AnimatedVisibility(visible = project.hostMascotEnabled) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Host Archetype", style = MaterialTheme.typography.labelLarge, color = StudioOnSurface)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HostArchetype.entries.forEach { archetype ->
                            FilterChip(
                                selected = project.hostArchetype == archetype,
                                onClick = {
                                    onUpdateRankingHostConfig(null, archetype, null, false, null, false, null)
                                },
                                label = { Text(archetype.label, maxLines = 1, softWrap = false) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = StudioPrimary,
                                    selectedLabelColor = StudioOnPrimary
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("ranking_host_archetype_${archetype.jsonValue}")
                            )
                        }
                    }

                    Text("Host Theme", style = MaterialTheme.typography.labelLarge, color = StudioOnSurface)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = project.hostTheme == null,
                            onClick = {
                                onUpdateRankingHostConfig(null, null, null, true, null, false, null)
                            },
                            label = { Text("Auto", maxLines = 1, softWrap = false) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = StudioPrimary,
                                selectedLabelColor = StudioOnPrimary
                            ),
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("ranking_host_theme_auto")
                        )
                        HostTheme.entries.forEach { theme ->
                            FilterChip(
                                selected = project.hostTheme == theme,
                                onClick = {
                                    onUpdateRankingHostConfig(null, null, theme, false, null, false, null)
                                },
                                label = { Text(theme.label, maxLines = 1, softWrap = false) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = StudioPrimary,
                                    selectedLabelColor = StudioOnPrimary
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("ranking_host_theme_${theme.jsonValue}")
                            )
                        }
                    }

                    Text("2.5D Stage", style = MaterialTheme.typography.labelLarge, color = StudioOnSurface)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = project.hostStage == null,
                            onClick = {
                                onUpdateRankingHostConfig(null, null, null, false, null, true, null)
                            },
                            label = { Text("Auto", maxLines = 1, softWrap = false) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = StudioPrimary,
                                selectedLabelColor = StudioOnPrimary
                            ),
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("ranking_host_stage_auto")
                        )
                        HostStage.entries.forEach { stage ->
                            FilterChip(
                                selected = project.hostStage == stage,
                                onClick = {
                                    onUpdateRankingHostConfig(null, null, null, false, stage, false, null)
                                },
                                label = { Text(stage.label, maxLines = 1, softWrap = false) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = StudioPrimary,
                                    selectedLabelColor = StudioOnPrimary
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("ranking_host_stage_${stage.jsonValue}")
                            )
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Heavy-Edit Polish", style = MaterialTheme.typography.bodyMedium, color = StudioOnSurface)
                    Text(
                        text = "Varied camera push/pull/drift, beat micro-zoom & viewport color grade",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioOnSurfaceMuted
                    )
                }
                Switch(
                    checked = project.heavyEditPolish,
                    onCheckedChange = { polish ->
                        onUpdateRankingHostConfig(null, null, null, false, null, false, polish)
                    },
                    modifier = Modifier.testTag("ranking_heavy_edit_switch")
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
                Column(modifier = Modifier.weight(1f)) {
                    Text("V3.5 Overdrive (All On)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = StudioSecondary)
                    Text(
                        text = "1-tap enable roaming host, 0.85s teaser, freeze spotlight, takeover, texture & BGM",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioOnSurfaceMuted
                    )
                }
                Switch(
                    checked = allOverdriveActive,
                    onCheckedChange = onToggleHeavyEditOverdriveAll,
                    modifier = Modifier.testTag("ranking_v35_overdrive_all_switch")
                )
            }

            AnimatedVisibility(visible = project.hostMascotEnabled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Dynamic Host Roaming", style = MaterialTheme.typography.bodyMedium, color = StudioOnSurface)
                        Text(
                            text = "Host moves between safe zones with scale tiers & whoosh foley",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioOnSurfaceMuted
                        )
                    }
                    Switch(
                        checked = project.hostRoamingEnabled,
                        onCheckedChange = { onUpdateRankingOverdriveConfig(it, null, null, null, null, null) },
                        modifier = Modifier.testTag("ranking_host_roaming_switch")
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("0.85s Cold-Open Teaser", style = MaterialTheme.typography.bodyMedium, color = StudioOnSurface)
                    Text(
                        text = "Flash-forward climax hook + tension riser before countdown starts",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioOnSurfaceMuted
                    )
                }
                Switch(
                    checked = project.autoTeaserEnabled,
                    onCheckedChange = { onUpdateRankingOverdriveConfig(null, it, null, null, null, null) },
                    modifier = Modifier.testTag("ranking_auto_teaser_switch")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Freeze-Frame Spotlight", style = MaterialTheme.typography.bodyMedium, color = StudioOnSurface)
                    Text(
                        text = "1.0s dramatic freeze + comic frame & caption pause while TTS speaks",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioOnSurfaceMuted
                    )
                }
                Switch(
                    checked = project.freezeSpotlightEnabled,
                    onCheckedChange = { onUpdateRankingOverdriveConfig(null, null, it, null, null, null) },
                    modifier = Modifier.testTag("ranking_freeze_spotlight_switch")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Floating Card Takeover", style = MaterialTheme.typography.bodyMedium, color = StudioOnSurface)
                    Text(
                        text = "2.15x center climax host takeover on Rank #1 reveal",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioOnSurfaceMuted
                    )
                }
                Switch(
                    checked = project.cardTakeoverEnabled,
                    onCheckedChange = { onUpdateRankingOverdriveConfig(null, null, null, it, null, null) },
                    modifier = Modifier.testTag("ranking_card_takeover_switch")
                )
            }

            Text("Viewport Foreground Texture", style = MaterialTheme.typography.labelLarge, color = StudioOnSurface)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ViewportTexture.entries.forEach { texture ->
                    FilterChip(
                        selected = project.viewportTexture == texture,
                        onClick = { onUpdateRankingOverdriveConfig(null, null, null, null, texture, null) },
                        label = { Text(texture.label, maxLines = 1, softWrap = false) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = StudioSecondary,
                            selectedLabelColor = StudioBackground
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("ranking_viewport_texture_${texture.jsonValue}")
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Subtle Visual Shield", style = MaterialTheme.typography.bodyMedium, color = StudioOnSurface)
                    Text(
                        text = "1.08× micro-crop + gentle grade + 1.5% micro-grain on raw clips",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioOnSurfaceMuted
                    )
                }
                Switch(
                    checked = project.visualShieldEnabled,
                    onCheckedChange = { onUpdateRankingHygieneConfig(null, null, null, null, it) },
                    modifier = Modifier.testTag("ranking_visual_shield_switch")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Video Color Boost (+8% Sat)", style = MaterialTheme.typography.bodyMedium, color = StudioOnSurface)
                    Text(
                        text = "Highlight-safe vibrance & crisp contrast across raw clips",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioOnSurfaceMuted
                    )
                }
                Switch(
                    checked = project.videoColorBoost,
                    onCheckedChange = { onUpdateRankingV38Config(null, null, it) },
                    modifier = Modifier.testTag("ranking_video_color_boost_switch")
                )
            }
        }

        ProjectMode.REACTION -> {
            OutlinedTextField(
                value = project.title,
                onValueChange = {
                    onUpdateReactionConfig(it, project.watermark, project.reactionLayout, project.reactionSplitRatio, project.swapPositions, project.pipCorner, project.pipScale)
                },
                label = { Text("Reaction Hook Headline") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ReactionLayout.entries.forEach { layout ->
                    FilterChip(
                        selected = project.reactionLayout == layout,
                        onClick = {
                            onUpdateReactionConfig(project.title, project.watermark, layout, project.reactionSplitRatio, project.swapPositions, project.pipCorner, project.pipScale)
                        },
                        label = { Text(layout.label, maxLines = 1, softWrap = false) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = StudioPrimary, selectedLabelColor = StudioOnPrimary),
                        modifier = Modifier.weight(1f).minimumInteractiveComponentSize()
                    )
                }
            }
            if (project.reactionLayout == ReactionLayout.SPLIT_SCREEN) {
                StudioSliderRow(
                    label = "Top/Bottom Split",
                    valueText = "${(project.reactionSplitRatio * 100).roundToInt()}%",
                    value = project.reactionSplitRatio,
                    range = 0.40f..0.60f,
                    onValueChange = {
                        onUpdateReactionConfig(project.title, project.watermark, project.reactionLayout, it, project.swapPositions, project.pipCorner, project.pipScale)
                    },
                    testTag = "reaction_split_slider"
                )
                OutlinedButton(
                    onClick = {
                        onUpdateReactionConfig(project.title, project.watermark, project.reactionLayout, project.reactionSplitRatio, !project.swapPositions, project.pipCorner, project.pipScale)
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.SwapVert, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (project.swapPositions) "Reactor Top / Source Bottom" else "Source Top / Reactor Bottom",
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PipCorner.entries.forEach { corner ->
                        FilterChip(
                            selected = project.pipCorner == corner,
                            onClick = {
                                onUpdateReactionConfig(project.title, project.watermark, project.reactionLayout, project.reactionSplitRatio, project.swapPositions, corner, project.pipScale)
                            },
                            label = { Text(corner.label, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        )
                    }
                }
                StudioSliderRow(
                    label = "PiP Width",
                    valueText = "${(project.pipScale * 100).roundToInt()}%",
                    value = project.pipScale,
                    range = 0.25f..0.45f,
                    onValueChange = {
                        onUpdateReactionConfig(project.title, project.watermark, project.reactionLayout, project.reactionSplitRatio, project.swapPositions, project.pipCorner, it)
                    },
                    testTag = "reaction_pip_scale_slider"
                )
            }
        }
    }
}

@Composable
fun AudioBgmSfxAccordionContent(
    project: RhymeProject,
    isSynthesizingTts: Boolean,
    onPickAudioClick: () -> Unit,
    onClearBgmClick: () -> Unit,
    onToggleReplacementAudio: (Boolean) -> Unit,
    onUpdateAudioStartMs: (Long) -> Unit,
    onUpdateIntroNarration: (String) -> Unit,
    onSynthesizeIntroTts: () -> Unit,
    onPickBeatClick: () -> Unit,
    onClearBeatClick: () -> Unit,
    onUpdateBeatConfig: (Float?, Float?, Long?, Float?, Boolean?) -> Unit,
    onUpdateRhymeVisualFx: (RhymeVideoFilter, Boolean, String) -> Unit,
    onUpdateRecapConfig: (String, String, AspectRatioMode, RecapFraming, Boolean, RecapFitMode, Float, RecapColorPreset, Float) -> Unit,
    onUpdateRankingConfig: (String, String, RankingOrder, CommentaryStyle, RankingStyle, Int, String, String, Int, Boolean, Float, Float) -> Unit,
    onUpdateRankingFlashSfx: (String, Float) -> Unit,
    onToggleRankingSfxCutOnTransition: (Boolean) -> Unit,
    onUpdateRankingOverdriveConfig: (Boolean?, Boolean?, Boolean?, Boolean?, ViewportTexture?, Boolean?) -> Unit,
    onUpdateRankingHygieneConfig: (Float?, Boolean?, Float?, Boolean?, Boolean?) -> Unit,
    onUpdateRankingV36Config: (RankingFlashStyle?, Boolean?, Boolean?, RankingBgmVibe?) -> Unit,
    onToggleRankingAutoVaultBgm: (Boolean) -> Unit = {},
    onPickRankingBgmFolderClick: () -> Unit = {},
    rankingBgmTrackCount: Int = 0,
    onUpdateRankingV38Config: (Float?, Boolean?, Boolean?) -> Unit = { _, _, _ -> },
    onUpdateReactionAudioAndFraming: (Float, Float, Float, Float, Float, Float) -> Unit
) {
    when (project.mode) {
        ProjectMode.RHYME_CHECK -> {
            var audioStartText by remember(project.id, project.audioStartMs) {
                mutableStateOf(RhymeJsonParser.formatMsToTimestamp(project.audioStartMs))
            }
            OutlinedTextField(
                value = project.optionalIntroNarration,
                onValueChange = onUpdateIntroNarration,
                label = { Text("Optional Intro Hook (ElevenLabs TTS)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            if (project.optionalIntroNarration.isNotBlank()) {
                OutlinedButton(
                    onClick = onSynthesizeIntroTts,
                    enabled = !isSynthesizingTts,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    if (isSynthesizingTts) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = StudioPrimary)
                    } else {
                        Icon(Icons.Default.GraphicEq, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (project.optionalIntroDurationMs > 0L) "Intro TTS Ready (${String.format("%.1fs", project.optionalIntroDurationMs / 1000.0)})"
                        else "Generate Intro Hook Voice",
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Replace Video Audio (.mp3/.m4a)", style = MaterialTheme.typography.bodyMedium, color = StudioOnSurface)
                    Text(
                        text = if (project.useReplacementAudio) project.replacementAudioLabel ?: "Custom track active"
                        else "Off — original video audio pass-through",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioOnSurfaceMuted
                    )
                }
                Switch(checked = project.useReplacementAudio, onCheckedChange = onToggleReplacementAudio)
            }
            if (project.useReplacementAudio) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(onClick = onPickAudioClick, modifier = Modifier.heightIn(min = 48.dp)) {
                        Icon(Icons.Default.AudioFile, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Pick Audio", maxLines = 1, softWrap = false)
                    }
                    OutlinedTextField(
                        value = audioStartText,
                        onValueChange = {
                            audioStartText = it
                            RhymeJsonParser.parseTimeStringToMs(it)?.let(onUpdateAudioStartMs)
                        },
                        label = { Text("audio_start") },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Text("Instrumental Beat Layer (Vault / SAF)", style = MaterialTheme.typography.labelMedium, color = StudioOnSurfaceMuted)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onPickBeatClick,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("rhyme_pick_beat_btn")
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
                    IconButton(onClick = onClearBeatClick, modifier = Modifier.testTag("rhyme_clear_beat_btn")) {
                        Icon(Icons.Default.Clear, contentDescription = "Clear beat", tint = StudioOnSurfaceMuted)
                    }
                }
            }
            if (project.hasBeatConfig) {
                StudioSliderRow(
                    label = "Beat Volume",
                    valueText = "${(project.beatVolume * 100).roundToInt()}%",
                    value = project.beatVolume,
                    range = 0f..1.0f,
                    onValueChange = { onUpdateBeatConfig(null, null, null, it, null) },
                    testTag = "rhyme_beat_volume_slider"
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Vocal Auto-Ducking", style = MaterialTheme.typography.bodyMedium, color = StudioOnSurface)
                    Switch(
                        checked = project.beatDucking,
                        onCheckedChange = { onUpdateBeatConfig(null, null, null, null, it) },
                        modifier = Modifier.testTag("rhyme_beat_ducking_switch")
                    )
                }
            }

            Text("Haymaker Impact SFX", style = MaterialTheme.typography.labelMedium, color = StudioOnSurfaceMuted)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = project.haymakerSfx.isBlank(),
                    onClick = { onUpdateRhymeVisualFx(project.videoFilter, project.haymakerShake, "") },
                    label = { Text("None", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                    modifier = Modifier.minimumInteractiveComponentSize()
                )
                listOf("SUB_BASS_IMPACT", "DRAMATIC_BOOM", "WHOOSH_CUT").forEach { cue ->
                    FilterChip(
                        selected = project.haymakerSfx.equals(cue, ignoreCase = true),
                        onClick = { onUpdateRhymeVisualFx(project.videoFilter, project.haymakerShake, cue) },
                        label = { Text(cue.lowercase().replace('_', ' '), style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    )
                }
            }
            OutlinedTextField(
                value = project.haymakerSfx,
                onValueChange = { onUpdateRhymeVisualFx(project.videoFilter, project.haymakerShake, it) },
                label = { Text("Haymaker SFX (Cue or Vault .mp3/.wav)") },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall,
                modifier = Modifier.fillMaxWidth().testTag("rhyme_haymaker_sfx_input")
            )
        }

        ProjectMode.MOVIE_RECAP -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(onClick = onPickAudioClick, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                    Icon(Icons.Default.AudioFile, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(project.bgmLabel ?: "Pick BGM (.mp3/.m4a)", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
                if (project.bgmUri != null) {
                    IconButton(onClick = onClearBgmClick) {
                        Icon(Icons.Default.Clear, contentDescription = "Clear BGM", tint = StudioOnSurfaceMuted)
                    }
                }
            }
            StudioSliderRow(
                label = "Background Music Volume",
                valueText = "${(project.bgmVolume * 100).roundToInt()}%",
                value = project.bgmVolume,
                range = 0f..0.40f,
                onValueChange = {
                    onUpdateRecapConfig(
                        project.title, project.watermark, project.recapAspectRatio, project.recapFraming,
                        project.recapCaptionsEnabled, project.recapFitMode, it, project.recapColorPreset, project.sfxVolume
                    )
                },
                testTag = "bgm_volume_slider"
            )
            StudioSliderRow(
                label = "SFX Volume",
                valueText = "${(project.sfxVolume * 100).roundToInt()}%",
                value = project.sfxVolume,
                range = 0f..1.0f,
                onValueChange = {
                    onUpdateRecapConfig(
                        project.title, project.watermark, project.recapAspectRatio, project.recapFraming,
                        project.recapCaptionsEnabled, project.recapFitMode, project.bgmVolume, project.recapColorPreset, it
                    )
                },
                testTag = "recap_sfx_volume_slider"
            )
        }

        ProjectMode.RANKING -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Auto-Fade SFX on Clip Cut", style = MaterialTheme.typography.bodyMedium, color = StudioOnSurface)
                    Text(
                        text = "Applies 120ms fade-out so SFX stops cleanly at next clip cut",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioOnSurfaceMuted
                    )
                }
                Switch(
                    checked = project.rankingSfxCutOnTransition,
                    onCheckedChange = onToggleRankingSfxCutOnTransition,
                    modifier = Modifier.testTag("ranking_sfx_cut_switch")
                )
            }

            Text("Cut Transition SFX (auto at clip cuts)", style = MaterialTheme.typography.labelMedium, color = StudioOnSurfaceMuted)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = project.rankingFlashSfx.isBlank(),
                    onClick = { onUpdateRankingFlashSfx("", project.rankingFlashSfxVolume) },
                    label = { Text("None", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                    modifier = Modifier.minimumInteractiveComponentSize()
                )
                listOf("SUB_BASS_IMPACT", "WHOOSH_CUT", "DRAMATIC_BOOM", "POP_CALLOUT").forEach { cue ->
                    FilterChip(
                        selected = project.rankingFlashSfx.equals(cue, ignoreCase = true),
                        onClick = { onUpdateRankingFlashSfx(cue, project.rankingFlashSfxVolume) },
                        label = { Text(cue.lowercase().replace('_', ' '), style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    )
                }
            }
            OutlinedTextField(
                value = project.rankingFlashSfx,
                onValueChange = { onUpdateRankingFlashSfx(it, project.rankingFlashSfxVolume) },
                label = { Text("Cut Transition SFX (Cue or Vault .mp3/.wav)") },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall,
                modifier = Modifier.fillMaxWidth().testTag("ranking_flash_sfx_input")
            )
            if (project.rankingFlashSfx.isNotBlank()) {
                StudioSliderRow(
                    label = "Cut Transition SFX Volume",
                    valueText = "${(project.rankingFlashSfxVolume * 100).roundToInt()}%",
                    value = project.rankingFlashSfxVolume,
                    range = 0f..1.0f,
                    onValueChange = { onUpdateRankingFlashSfx(project.rankingFlashSfx, it) },
                    testTag = "ranking_flash_sfx_volume_slider"
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CommentaryStyle.entries.forEach { style ->
                    FilterChip(
                        selected = project.rankingCommentaryStyle == style,
                        onClick = {
                            onUpdateRankingConfig(
                                project.title, project.watermark, project.rankingOrder, style,
                                project.rankingStyle, project.rankingTotalSlots, project.rankingTitleLine1,
                                project.rankingTitleLine2, project.rankingFlashMs, project.rankingCenterPopIntro,
                                project.bgmVolume, project.sfxVolume
                            )
                        },
                        label = { Text(style.label, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = StudioSecondary, selectedLabelColor = StudioBackground),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(onClick = onPickAudioClick, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                    Icon(Icons.Default.AudioFile, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(project.bgmLabel ?: "Pick Ranking BGM", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
                if (project.bgmUri != null) {
                    IconButton(onClick = onClearBgmClick) {
                        Icon(Icons.Default.Clear, contentDescription = "Clear BGM", tint = StudioOnSurfaceMuted)
                    }
                }
            }

            StudioSliderRow(
                label = "BGM Volume",
                valueText = "${(project.bgmVolume * 100).roundToInt()}%",
                value = project.bgmVolume,
                range = 0f..0.40f,
                onValueChange = {
                    onUpdateRankingConfig(
                        project.title, project.watermark, project.rankingOrder, project.rankingCommentaryStyle,
                        project.rankingStyle, project.rankingTotalSlots, project.rankingTitleLine1,
                        project.rankingTitleLine2, project.rankingFlashMs, project.rankingCenterPopIntro,
                        it, project.sfxVolume
                    )
                },
                testTag = "ranking_bgm_volume_slider"
            )
            StudioSliderRow(
                label = "SFX Volume",
                valueText = "${(project.sfxVolume * 100).roundToInt()}%",
                value = project.sfxVolume,
                range = 0f..1.0f,
                onValueChange = {
                    onUpdateRankingConfig(
                        project.title, project.watermark, project.rankingOrder, project.rankingCommentaryStyle,
                        project.rankingStyle, project.rankingTotalSlots, project.rankingTitleLine1,
                        project.rankingTitleLine2, project.rankingFlashMs, project.rankingCenterPopIntro,
                        project.bgmVolume, it
                    )
                },
                testTag = "ranking_sfx_volume_slider"
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Auto Vault BGM (MP3)", style = MaterialTheme.typography.bodyMedium, color = StudioOnSurface)
                    Text(
                        text = if (rankingBgmTrackCount > 0) {
                            "Linked $rankingBgmTrackCount RankingBGM track(s) · TTS & White-Bloom ducked"
                        } else {
                            "Link RankingBGM folder below (falls back to Procedural BGM if empty)"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioOnSurfaceMuted
                    )
                }
                Switch(
                    checked = project.usesAutoVaultBgm,
                    onCheckedChange = onToggleRankingAutoVaultBgm,
                    modifier = Modifier.testTag("ranking_auto_vault_bgm_switch")
                )
            }

            OutlinedButton(
                onClick = onPickRankingBgmFolderClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("ranking_pick_bgm_folder_btn")
            ) {
                Icon(Icons.Default.AudioFile, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (rankingBgmTrackCount > 0) "RankingBGM Folder ($rankingBgmTrackCount MP3s)" else "Pick RankingBGM Folder",
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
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
                Column(modifier = Modifier.weight(1f)) {
                    Text("Auto Procedural BGM Bed", style = MaterialTheme.typography.bodyMedium, color = StudioOnSurface)
                    Text(
                        text = if (project.bgmUri != null || (project.usesAutoVaultBgm && rankingBgmTrackCount > 0)) {
                            "Overridden while Vault / custom BGM track is active"
                        } else {
                            "Procedural 48kHz bed auto-ducked by -5 dB during TTS"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioOnSurfaceMuted
                    )
                }
                Switch(
                    checked = project.autoProceduralBgm,
                    onCheckedChange = { onUpdateRankingOverdriveConfig(null, null, null, null, null, it) },
                    modifier = Modifier.testTag("ranking_auto_procedural_bgm_switch")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Allow Procedural BGM Fallback", style = MaterialTheme.typography.bodyMedium, color = StudioOnSurface)
                    Text(
                        text = "Use synth BGM bed if AUTO_VAULT folder has 0 tracks",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioOnSurfaceMuted
                    )
                }
                Switch(
                    checked = project.allowProceduralBgmFallback,
                    onCheckedChange = { onUpdateRankingV38Config(null, it, null) },
                    modifier = Modifier.testTag("ranking_allow_procedural_fallback_switch")
                )
            }

            StudioSliderRow(
                label = "Commentary TTS Speed",
                valueText = String.format(Locale.US, "%.2f×", project.ttsSpeed.coerceIn(0.85f, 1.35f)),
                value = project.ttsSpeed.coerceIn(0.85f, 1.35f),
                range = 0.85f..1.35f,
                onValueChange = { onUpdateRankingV38Config(it, null, null) },
                testTag = "ranking_tts_speed_slider"
            )

            Text("Procedural BGM Vibe", style = MaterialTheme.typography.labelLarge, color = StudioOnSurface)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                RankingBgmVibe.entries.forEach { vibe ->
                    FilterChip(
                        selected = project.bgmVibe == vibe,
                        onClick = { onUpdateRankingV36Config(null, null, null, vibe) },
                        label = { Text(vibe.label, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = StudioSecondary,
                            selectedLabelColor = StudioBackground
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("ranking_bgm_vibe_${vibe.jsonValue}")
                    )
                }
            }

            Text("Clip Audio Pitch", style = MaterialTheme.typography.labelLarge, color = StudioOnSurface)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val pitchPills = listOf(
                    1.00f to "Off (1.00×)",
                    0.96f to "-4%",
                    1.04f to "+4%",
                    0.94f to "-6%",
                    1.06f to "+6%"
                )
                pitchPills.forEach { (pitchVal, label) ->
                    val selected = !project.clipPitchAutoVary && abs(project.clipAudioPitch - pitchVal) < 0.005f
                    FilterChip(
                        selected = selected,
                        onClick = { onUpdateRankingHygieneConfig(pitchVal, false, null, null, null) },
                        label = { Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = StudioSecondary,
                            selectedLabelColor = StudioBackground
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("ranking_clip_pitch_${(pitchVal * 100).roundToInt()}")
                    )
                }
                FilterChip(
                    selected = project.clipPitchAutoVary,
                    onClick = { onUpdateRankingHygieneConfig(null, !project.clipPitchAutoVary, null, null, null) },
                    label = { Text("Auto ±3%", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = StudioPrimary,
                        selectedLabelColor = StudioOnPrimary
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("ranking_clip_pitch_auto")
                )
            }

            Text("Clip Playback Speed", style = MaterialTheme.typography.labelLarge, color = StudioOnSurface)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val speedPills = listOf(
                    1.00f to "Off (1.00×)",
                    1.04f to "1.04×",
                    1.06f to "1.06×"
                )
                speedPills.forEach { (speedVal, label) ->
                    val selected = abs(project.clipPlaybackSpeed - speedVal) < 0.005f
                    FilterChip(
                        selected = selected,
                        onClick = { onUpdateRankingHygieneConfig(null, null, speedVal, null, null) },
                        label = { Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = StudioSecondary,
                            selectedLabelColor = StudioBackground
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("ranking_clip_speed_${(speedVal * 100).roundToInt()}")
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Anti-Music Clip EQ (140Hz–6kHz)", style = MaterialTheme.typography.bodyMedium, color = StudioOnSurface)
                    Text(
                        text = "Focuses clip dialogue band and gently attenuates sub-bass/music highs",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioOnSurfaceMuted
                    )
                }
                Switch(
                    checked = project.clipAntiMusicEq,
                    onCheckedChange = { onUpdateRankingHygieneConfig(null, null, null, it, null) },
                    modifier = Modifier.testTag("ranking_anti_music_eq_switch")
                )
            }
        }

        ProjectMode.REACTION -> {
            StudioSliderRow("Source Audio", "${(project.sourceVolume * 100).roundToInt()}%", project.sourceVolume, 0f..1f, { onUpdateReactionAudioAndFraming(it, project.reactorVolume, project.sourceZoom, project.sourceOffsetY, project.reactorZoom, project.reactorOffsetY) }, "reaction_src_vol")
            StudioSliderRow("Reactor Audio", "${(project.reactorVolume * 100).roundToInt()}%", project.reactorVolume, 0f..1f, { onUpdateReactionAudioAndFraming(project.sourceVolume, it, project.sourceZoom, project.sourceOffsetY, project.reactorZoom, project.reactorOffsetY) }, "reaction_reactor_vol")
        }
    }
}

@Composable
fun BrandDraftAccordionContent(
    project: RhymeProject,
    brandPresets: List<BrandPreset>,
    onApplyBrandPreset: (BrandPreset) -> Unit,
    onSaveDraft: () -> Unit
) {
    if (brandPresets.isEmpty()) {
        Text(
            text = "Save custom channel brand presets inside the Settings tab.",
            style = MaterialTheme.typography.bodySmall,
            color = StudioOnSurfaceMuted
        )
    } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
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
    OutlinedButton(
        onClick = onSaveDraft,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("save_draft_btn")
    ) {
        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text("Save Project Draft", maxLines = 1, softWrap = false)
    }
}
