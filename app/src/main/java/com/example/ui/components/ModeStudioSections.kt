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
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.VideoFile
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
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SliderDefaults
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
import com.example.model.AspectRatioMode
import com.example.model.CardTheme
import com.example.model.CommentaryStyle
import com.example.model.PipCorner
import com.example.model.RankingOrder
import com.example.model.RankingStyle
import com.example.model.ReactionLayout
import com.example.model.RecapColorPreset
import com.example.model.RecapFitMode
import com.example.model.RecapFraming
import com.example.model.RhymeProject
import com.example.parser.ColorSpanTextParser
import com.example.parser.RhymeJsonParser
import com.example.render.RhymeCheckLayoutHelper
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
                Text("1. Long Video & Auto-Cut", style = MaterialTheme.typography.titleSmall, color = StudioOnSurface)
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
fun RhymeCheckVisualControlsSection(
    project: RhymeProject,
    isSynthesizingTts: Boolean,
    onPickAudioClick: () -> Unit,
    onToggleReplacementAudio: (Boolean) -> Unit,
    onUpdateAudioStartMs: (Long) -> Unit,
    onUpdateIntroNarration: (String) -> Unit,
    onSynthesizeIntroTts: () -> Unit,
    onUpdateHeader: (String, String, String, String) -> Unit,
    onUpdateCardTheme: (CardTheme) -> Unit,
    onUpdateSplitRatio: (Float) -> Unit,
    onUpdateFontScale: (Float) -> Unit,
    onUpdateShowUnderline: (Boolean) -> Unit,
    onUpdateFraming: (Float, Float, Float) -> Unit,
    onResetFraming: () -> Unit
) {
    var audioStartText by remember(project.id, project.audioStartMs) {
        mutableStateOf(RhymeJsonParser.formatMsToTimestamp(project.audioStartMs))
    }
    var emcee by remember(project.id, project.emcee) { mutableStateOf(project.emcee) }
    var title by remember(project.id, project.title) { mutableStateOf(project.title) }
    var badge by remember(project.id, project.badge) { mutableStateOf(project.badge) }
    var watermark by remember(project.id, project.watermark) { mutableStateOf(project.watermark) }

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
                Text("3. Visual, Framing & Audio", style = MaterialTheme.typography.titleSmall, color = StudioOnSurface, modifier = Modifier.weight(1f))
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
                    OutlinedButton(
                        onClick = onPickAudioClick,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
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
        }
    }
}

@Composable
fun MovieRecapSourceSection(
    project: RhymeProject,
    videoInfo: VideoMediaInfo?,
    onPickVideoClick: () -> Unit,
    onPickAudioClick: () -> Unit,
    onClearBgmClick: () -> Unit,
    onUpdateRecapConfig: (String, String, AspectRatioMode, RecapFraming, Boolean, RecapFitMode, Float, RecapColorPreset, Float) -> Unit
) {
    fun updateCfg(
        title: String = project.title,
        watermark: String = project.watermark,
        aspect: AspectRatioMode = project.recapAspectRatio,
        framing: RecapFraming = project.recapFraming,
        captions: Boolean = project.recapCaptionsEnabled,
        fit: RecapFitMode = project.recapFitMode,
        bgmVol: Float = project.bgmVolume,
        colorPreset: RecapColorPreset = project.recapColorPreset,
        sfxVol: Float = project.sfxVolume
    ) = onUpdateRecapConfig(title, watermark, aspect, framing, captions, fit, bgmVol, colorPreset, sfxVol)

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
                Text("1. Full Movie & Recap Framing", style = MaterialTheme.typography.titleSmall, color = StudioOnSurface)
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

            OutlinedTextField(
                value = project.title,
                onValueChange = { updateCfg(title = it) },
                label = { Text("Recap Hook Title") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AspectRatioMode.entries.forEach { aspect ->
                    FilterChip(
                        selected = project.recapAspectRatio == aspect,
                        onClick = { updateCfg(aspect = aspect) },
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
                            onClick = { updateCfg(framing = framing) },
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
                        onClick = { updateCfg(fit = fit) },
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
                        onClick = { updateCfg(colorPreset = preset) },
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
                Switch(
                    checked = project.recapCaptionsEnabled,
                    onCheckedChange = { updateCfg(captions = it) }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onPickAudioClick,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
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
                onValueChange = { updateCfg(bgmVol = it) },
                testTag = "bgm_volume_slider"
            )

            StudioSliderRow(
                label = "SFX Volume",
                valueText = "${(project.sfxVolume * 100).roundToInt()}%",
                value = project.sfxVolume,
                range = 0f..1.0f,
                onValueChange = { updateCfg(sfxVol = it) },
                testTag = "recap_sfx_volume_slider"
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
    onPickAudioClick: () -> Unit,
    onClearBgmClick: () -> Unit,
    onPickRankingVideoClick: (String) -> Unit,
    onAddVaultClipsToRanking: (List<MediaVaultItem>) -> Unit,
    onUpdateRankingConfig: (String, String, RankingOrder, CommentaryStyle, RankingStyle, Int, String, String, Int, Boolean, Float, Float) -> Unit,
    onAddRankingItem: () -> Unit,
    onRemoveRankingItem: (String) -> Unit,
    onUpdateRankingItem: (String, Int, String, Long, Long, Float, Float, Float, String) -> Unit,
    onUpdateRankingItemExtras: (String, Int, String, String?, Float) -> Unit
) {
    var showVaultPicker by remember { mutableStateOf(false) }

    fun updateCfg(
        title: String = project.title,
        watermark: String = project.watermark,
        order: RankingOrder = project.rankingOrder,
        commentaryStyle: CommentaryStyle = project.rankingCommentaryStyle,
        style: RankingStyle = project.rankingStyle,
        totalSlots: Int = project.rankingTotalSlots,
        line1: String = project.rankingTitleLine1,
        line2: String = project.rankingTitleLine2,
        flashMs: Int = project.rankingFlashMs,
        centerPop: Boolean = project.rankingCenterPopIntro,
        bgmVol: Float = project.bgmVolume,
        sfxVol: Float = project.sfxVolume
    ) = onUpdateRankingConfig(title, watermark, order, commentaryStyle, style, totalSlots, line1, line2, flashMs, centerPop, bgmVol, sfxVol)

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
            Text("1. Viral Ranking Clips & Header", style = MaterialTheme.typography.titleSmall, color = StudioOnSurface)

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

            OutlinedTextField(
                value = project.rankingTitleLine1,
                onValueChange = { updateCfg(line1 = it) },
                label = { Text("Top Header Line 1") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = project.rankingTitleLine2,
                onValueChange = { updateCfg(line2 = it) },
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
                        onClick = { updateCfg(style = st) },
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
                        onClick = { updateCfg(order = order) },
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
                        onClick = { updateCfg(totalSlots = (project.rankingTotalSlots - 1).coerceIn(1, 10)) },
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.minimumInteractiveComponentSize().defaultMinSize(minWidth = 48.dp, minHeight = 44.dp)
                    ) { Text("-", fontWeight = FontWeight.Bold) }
                    OutlinedButton(
                        onClick = { updateCfg(totalSlots = (project.rankingTotalSlots + 1).coerceIn(1, 10)) },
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
                onValueChange = { updateCfg(flashMs = it.roundToInt()) },
                testTag = "ranking_flash_ms_slider"
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("0.6s Center Pop Intro", style = MaterialTheme.typography.bodyMedium, color = StudioOnSurface)
                Switch(checked = project.rankingCenterPopIntro, onCheckedChange = { updateCfg(centerPop = it) })
            }

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CommentaryStyle.entries.forEach { style ->
                    FilterChip(
                        selected = project.rankingCommentaryStyle == style,
                        onClick = { updateCfg(commentaryStyle = style) },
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
                OutlinedButton(
                    onClick = onPickAudioClick,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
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
                onValueChange = { updateCfg(bgmVol = it) },
                testTag = "ranking_bgm_volume_slider"
            )

            StudioSliderRow(
                label = "SFX Volume",
                valueText = "${(project.sfxVolume * 100).roundToInt()}%",
                value = project.sfxVolume,
                range = 0f..1.0f,
                onValueChange = { updateCfg(sfxVol = it) },
                testTag = "ranking_sfx_volume_slider"
            )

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

                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = item.sfxCue.isNullOrBlank(),
                                onClick = { onUpdateRankingItemExtras(item.id, item.rank, item.colorHex, null, item.sfxOffsetSec) },
                                label = { Text("No SFX", style = MaterialTheme.typography.labelSmall) }
                            )
                            FreesoundSfxRepository.KNOWN_NAMED_CUES.forEach { cue ->
                                FilterChip(
                                    selected = item.sfxCue.equals(cue, ignoreCase = true),
                                    onClick = { onUpdateRankingItemExtras(item.id, item.rank, item.colorHex, cue, item.sfxOffsetSec) },
                                    label = { Text(cue.lowercase().replace('_', ' '), style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = item.sfxCue ?: "",
                                onValueChange = { cue ->
                                    onUpdateRankingItemExtras(item.id, item.rank, item.colorHex, cue, item.sfxOffsetSec)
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
                                        onUpdateRankingItemExtras(item.id, item.rank, item.colorHex, item.sfxCue, sec)
                                    }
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
fun ReactionSourceSection(
    project: RhymeProject,
    videoInfo: VideoMediaInfo?,
    reactorVideoInfo: VideoMediaInfo?,
    onPickVideoClick: () -> Unit,
    onPickReactorVideoClick: () -> Unit,
    onUpdateReactionConfig: (String, String, ReactionLayout, Float, Boolean, PipCorner, Float) -> Unit,
    onUpdateReactionTiming: (Long, Long, Long) -> Unit,
    onUpdateReactionAudioAndFraming: (Float, Float, Float, Float, Float, Float) -> Unit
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
            Text("1. Dual-Video Reaction Setup", style = MaterialTheme.typography.titleSmall, color = StudioOnSurface)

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

            StudioSliderRow("Source Audio", "${(project.sourceVolume * 100).roundToInt()}%", project.sourceVolume, 0f..1f, { onUpdateReactionAudioAndFraming(it, project.reactorVolume, project.sourceZoom, project.sourceOffsetY, project.reactorZoom, project.reactorOffsetY) }, "reaction_src_vol")
            StudioSliderRow("Reactor Audio", "${(project.reactorVolume * 100).roundToInt()}%", project.reactorVolume, 0f..1f, { onUpdateReactionAudioAndFraming(project.sourceVolume, it, project.sourceZoom, project.sourceOffsetY, project.reactorZoom, project.reactorOffsetY) }, "reaction_reactor_vol")
        }
    }
}
