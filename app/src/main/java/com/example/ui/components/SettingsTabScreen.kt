package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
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
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.StudioSettings
import com.example.model.BrandPreset
import com.example.model.ExportBitrate
import com.example.model.ExportFrameRate
import com.example.model.RankingBgmVibe
import com.example.model.RankingFlashStyle
import com.example.model.ThemeMode
import com.example.tts.ElevenLabsConfig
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
import java.util.Locale

@Composable
fun SettingsTabScreen(
    settings: StudioSettings,
    bitrate: ExportBitrate,
    frameRate: ExportFrameRate,
    isTestingVoice: Boolean,
    ttsCacheStats: Pair<Int, Long>,
    sfxCacheStats: Pair<Int, Long>,
    isTestingCloudflare: Boolean,
    cloudflareStatusMessage: String?,
    cloudflareStatusSuccess: Boolean?,
    aiMemeCacheStats: Pair<Int, Long>,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onSaveElevenLabs: (String, String, String, Float, String) -> Unit,
    onTestVoice: (String, String, String, Float, String) -> Unit,
    onSaveFreesoundApiKey: (String) -> Unit,
    onClearSfxCache: () -> Unit,
    onSaveCloudflare: (String, String) -> Unit,
    onTestCloudflare: (String, String) -> Unit,
    onClearAiMemeCache: () -> Unit,
    onSaveBrandPreset: (String) -> Unit,
    onApplyBrandPreset: (BrandPreset) -> Unit,
    onDeleteBrandPreset: (String) -> Unit,
    onSelectBitrate: (ExportBitrate) -> Unit,
    onSelectFrameRate: (ExportFrameRate) -> Unit,
    onToggleStripExportMetadata: (Boolean) -> Unit,
    onClearTtsCache: () -> Unit,
    onSaveBrandHandle: (String, Boolean) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    var apiKey by remember(settings.elevenLabsApiKey) { mutableStateOf(settings.elevenLabsApiKey) }
    var showApiKey by remember { mutableStateOf(false) }
    var voiceId by remember(settings.elevenLabsVoiceId) { mutableStateOf(settings.elevenLabsVoiceId) }
    var modelId by remember(settings.elevenLabsModelId) { mutableStateOf(settings.elevenLabsModelId) }
    var speed by remember(settings.elevenLabsSpeed) { mutableFloatStateOf(settings.elevenLabsSpeed) }
    var dictRaw by remember(settings.pronunciationDictRaw) { mutableStateOf(settings.pronunciationDictRaw) }
    var freesoundKey by remember(settings.freesoundApiKey) { mutableStateOf(settings.freesoundApiKey) }
    var showFreesoundKey by remember { mutableStateOf(false) }
    var cfAccountId by remember(settings.cloudflareAccountId) { mutableStateOf(settings.cloudflareAccountId) }
    var cfApiToken by remember(settings.cloudflareApiToken) { mutableStateOf(settings.cloudflareApiToken) }
    var showCfToken by remember { mutableStateOf(false) }
    var brandHandleInput by remember(settings.brandHandle) { mutableStateOf(settings.brandHandle) }
    var lockBrandHandle by remember(settings.lockBrandHandle) { mutableStateOf(settings.lockBrandHandle) }
    var newPresetName by remember { mutableStateOf("") }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 0. Studio Appearance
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
                        text = "Studio Appearance",
                        style = MaterialTheme.typography.titleSmall,
                        color = StudioOnSurface,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Switch between Dark Studio (recommended for long editing sessions), Light Clean, or System theme.",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioOnSurfaceMuted
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.themeMode == mode,
                                onClick = { onSelectThemeMode(mode) },
                                label = { Text(mode.label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = StudioPrimary,
                                    selectedLabelColor = StudioOnPrimary
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("appearance_mode_${mode.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        }

        // 1. ElevenLabs Single-Key Narration Engine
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
                        text = "ElevenLabs Narration Voice",
                        style = MaterialTheme.typography.titleSmall,
                        color = StudioOnSurface
                    )
                    Text(
                        text = "Stored encrypted locally in Jetpack DataStore Preferences. Powers Movie Recap, Ranking commentary, and optional Rhyme Check intros.",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioOnSurfaceMuted
                    )

                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        label = { Text("ElevenLabs API Key (xi-api-key)") },
                        singleLine = true,
                        visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showApiKey = !showApiKey }) {
                                Icon(
                                    imageVector = if (showApiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = "Toggle API key visibility",
                                    tint = StudioOnSurfaceMuted
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("elevenlabs_api_key_input")
                    )

                    OutlinedTextField(
                        value = voiceId,
                        onValueChange = { voiceId = it },
                        label = { Text("Voice ID (e.g., 21m00Tcm4TlvDq8ikWAM)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("elevenlabs_voice_id_input")
                    )

                    Text("Model", style = MaterialTheme.typography.labelMedium, color = StudioOnSurface)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ElevenLabsConfig.SUPPORTED_MODELS.forEach { model ->
                            val shortLabel = when (model) {
                                "eleven_multilingual_v2" -> "Multi v2"
                                "eleven_v4" -> "v4"
                                "eleven_v4_turbo" -> "v4 Turbo"
                                else -> model
                            }
                            FilterChip(
                                selected = modelId == model,
                                onClick = { modelId = model },
                                label = { Text(shortLabel, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = StudioPrimary,
                                    selectedLabelColor = StudioOnPrimary
                                ),
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("model_chip_$model")
                            )
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Voice Speed", style = MaterialTheme.typography.bodyMedium, color = StudioOnSurface)
                        Text(String.format(Locale.US, "%.2f×", speed), style = MaterialTheme.typography.labelMedium, color = StudioSecondary)
                    }
                    Slider(
                        value = speed,
                        onValueChange = { speed = it },
                        valueRange = 0.85f..1.15f,
                        colors = SliderDefaults.colors(
                            thumbColor = StudioPrimary,
                            activeTrackColor = StudioPrimary,
                            inactiveTrackColor = StudioSurfaceElevated
                        ),
                        modifier = Modifier.testTag("elevenlabs_speed_slider")
                    )

                    OutlinedTextField(
                        value = dictRaw,
                        onValueChange = { dictRaw = it },
                        label = { Text("Pronunciation Dictionary (word=phonetic per line)") },
                        minLines = 3,
                        maxLines = 6,
                        textStyle = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.fillMaxWidth().testTag("pronunciation_dict_input")
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onSaveElevenLabs(apiKey, voiceId, modelId, speed, dictRaw) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = StudioPrimary,
                                contentColor = StudioOnPrimary
                            ),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("save_elevenlabs_btn")
                        ) {
                            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Save", maxLines = 1, softWrap = false)
                        }

                        OutlinedButton(
                            onClick = { onTestVoice(apiKey, voiceId, modelId, speed, dictRaw) },
                            enabled = !isTestingVoice,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("test_voice_btn")
                        ) {
                            if (isTestingVoice) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = StudioPrimary)
                            } else {
                                Icon(Icons.Default.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Test Voice", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        // 2. Default Export Quality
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
                    Text("Default Hardware Export Quality", style = MaterialTheme.typography.titleSmall, color = StudioOnSurface)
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
                                modifier = Modifier.weight(1f).minimumInteractiveComponentSize()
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
                                modifier = Modifier.weight(1f).minimumInteractiveComponentSize()
                            )
                        }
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
                            checked = settings.stripExportMetadata,
                            onCheckedChange = onToggleStripExportMetadata,
                            modifier = Modifier.testTag("settings_strip_export_metadata_switch")
                        )
                    }
                }
            }
        }

        // 3. Freesound CC0 SFX Module (Optional API Key + Disk Cache)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = StudioSurface),
                border = BorderStroke(1.dp, StudioBorder),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Freesound CC0 SFX Client (Optional)", style = MaterialTheme.typography.titleSmall, color = StudioOnSurface)
                    Text(
                        text = "3-Layer SFX priority: Zero-Copy Vault -> Cached Freesound CC0 MP3 -> Offline Procedural Synth fallback.",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioOnSurfaceMuted
                    )
                    OutlinedTextField(
                        value = freesoundKey,
                        onValueChange = { freesoundKey = it },
                        label = { Text("Freesound API Key (optional)") },
                        singleLine = true,
                        visualTransformation = if (showFreesoundKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showFreesoundKey = !showFreesoundKey }) {
                                Icon(
                                    imageVector = if (showFreesoundKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = "Toggle Freesound API key visibility",
                                    tint = StudioOnSurfaceMuted
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("freesound_api_key_input")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val sfxMb = sfxCacheStats.second / (1024.0 * 1024.0)
                        Column(modifier = Modifier.weight(1f)) {
                            Text("SFX Disk Cache", style = MaterialTheme.typography.labelLarge, color = StudioOnSurface)
                            Text(
                                text = "${sfxCacheStats.first} cached SFX · ${String.format(Locale.US, "%.2f MB", sfxMb)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioSecondary
                            )
                        }
                        OutlinedButton(
                            onClick = onClearSfxCache,
                            modifier = Modifier.heightIn(min = 48.dp).testTag("clear_sfx_cache_btn")
                        ) {
                            Icon(Icons.Default.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Clear Cache", maxLines = 1, softWrap = false)
                        }
                    }
                    Button(
                        onClick = { onSaveFreesoundApiKey(freesoundKey) },
                        colors = ButtonDefaults.buttonColors(containerColor = StudioPrimary, contentColor = StudioOnPrimary),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("save_freesound_key_btn")
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save Freesound Key", maxLines = 1, softWrap = false)
                    }
                }
            }
        }

        // 3b. Cloudflare Workers AI (Free AI Memes)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = StudioSurface),
                border = BorderStroke(1.dp, StudioBorder),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Cloudflare Workers AI (Free AI Memes)", style = MaterialTheme.typography.titleSmall, color = StudioOnSurface)
                    Text(
                        text = "Generates custom Flux-1-Schnell meme cutaways for Ranking overlays with SHA-256 disk caching.",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioOnSurfaceMuted
                    )
                    OutlinedTextField(
                        value = cfAccountId,
                        onValueChange = { cfAccountId = it },
                        label = { Text("Cloudflare Account ID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("cloudflare_account_id_input")
                    )
                    OutlinedTextField(
                        value = cfApiToken,
                        onValueChange = { cfApiToken = it },
                        label = { Text("Workers AI API Token") },
                        singleLine = true,
                        visualTransformation = if (showCfToken) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showCfToken = !showCfToken }) {
                                Icon(
                                    imageVector = if (showCfToken) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = "Toggle Workers AI API token visibility",
                                    tint = StudioOnSurfaceMuted
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("cloudflare_api_token_input")
                    )

                    if (!cloudflareStatusMessage.isNullOrBlank()) {
                        val statusColor = when (cloudflareStatusSuccess) {
                            true -> StudioSuccess
                            false -> StudioError
                            null -> StudioSecondary
                        }
                        Surface(
                            color = statusColor.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, statusColor.copy(alpha = 0.50f)),
                            modifier = Modifier.fillMaxWidth().testTag("cloudflare_status_banner")
                        ) {
                            Text(
                                text = cloudflareStatusMessage,
                                style = MaterialTheme.typography.labelSmall,
                                color = statusColor,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onSaveCloudflare(cfAccountId, cfApiToken) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = StudioPrimary,
                                contentColor = StudioOnPrimary
                            ),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("save_cloudflare_btn")
                        ) {
                            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Save", maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(
                            onClick = { onTestCloudflare(cfAccountId, cfApiToken) },
                            enabled = !isTestingCloudflare,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("test_cloudflare_btn")
                        ) {
                            if (isTestingCloudflare) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = StudioPrimary)
                            } else {
                                Icon(Icons.Default.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Test Connection", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val memeMb = aiMemeCacheStats.second / (1024.0 * 1024.0)
                        Column(modifier = Modifier.weight(1f)) {
                            Text("AI Meme Disk Cache", style = MaterialTheme.typography.labelLarge, color = StudioOnSurface)
                            Text(
                                text = "${aiMemeCacheStats.first} cached memes · ${String.format(Locale.US, "%.2f MB", memeMb)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioSecondary
                            )
                        }
                        OutlinedButton(
                            onClick = onClearAiMemeCache,
                            modifier = Modifier.heightIn(min = 48.dp).testTag("clear_ai_meme_cache_btn")
                        ) {
                            Icon(Icons.Default.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Clear AI Meme Cache", maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }

        // 4. Rhyme Check Brand Handle & Channel Brand Presets
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = StudioSurface),
                border = BorderStroke(1.dp, StudioBorder),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(
                            onClick = {
                                val nextLock = !lockBrandHandle
                                lockBrandHandle = nextLock
                                onSaveBrandHandle(brandHandleInput, nextLock)
                            },
                            modifier = Modifier.testTag("brand_handle_lock_icon_btn")
                        ) {
                            Icon(
                                imageVector = if (lockBrandHandle) Icons.Default.Lock else Icons.Default.LockOpen,
                                contentDescription = if (lockBrandHandle) "Unlock Rhyme Check brand handle" else "Lock Rhyme Check brand handle",
                                tint = if (lockBrandHandle) StudioPrimary else StudioOnSurfaceMuted
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Rhyme Check Brand Handle", style = MaterialTheme.typography.titleSmall, color = StudioOnSurface)
                            Text(
                                text = "Persists Layer 2 equalizer handle (@rhymecheckph default) across JSON imports unless JSON specifies \"brand_handle\".",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioOnSurfaceMuted
                            )
                        }
                    }

                    OutlinedTextField(
                        value = brandHandleInput,
                        onValueChange = { brandHandleInput = it },
                        label = { Text("Locked Brand Handle (e.g. @rhymecheckph)") },
                        singleLine = true,
                        trailingIcon = {
                            if (brandHandleInput.isNotEmpty()) {
                                IconButton(
                                    onClick = {
                                        brandHandleInput = ""
                                        onSaveBrandHandle("", lockBrandHandle)
                                    },
                                    modifier = Modifier.testTag("clear_brand_handle_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Clear,
                                        contentDescription = "Clear saved brand handle",
                                        tint = StudioOnSurfaceMuted
                                    )
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("brand_handle_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Lock @rhymecheckph for all imports", style = MaterialTheme.typography.bodyMedium, color = StudioOnSurface)
                            Text(
                                text = "Prevents incoming \"emcee\" names from resetting Layer 2 handle",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioOnSurfaceMuted
                            )
                        }
                        Switch(
                            checked = lockBrandHandle,
                            onCheckedChange = { enabled ->
                                lockBrandHandle = enabled
                                onSaveBrandHandle(brandHandleInput, enabled)
                            },
                            modifier = Modifier.testTag("lock_brand_handle_switch")
                        )
                    }

                    Button(
                        onClick = { onSaveBrandHandle(brandHandleInput, lockBrandHandle) },
                        colors = ButtonDefaults.buttonColors(containerColor = StudioPrimary, contentColor = StudioOnPrimary),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("save_brand_handle_btn")
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save Brand Handle", maxLines = 1, softWrap = false)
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
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Channel Brand Presets", style = MaterialTheme.typography.titleSmall, color = StudioOnSurface)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = newPresetName,
                            onValueChange = { newPresetName = it },
                            label = { Text("New Preset Name (uses current studio style)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("new_brand_preset_input")
                        )
                        Button(
                            onClick = {
                                onSaveBrandPreset(newPresetName)
                                newPresetName = ""
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = StudioSecondary, contentColor = StudioBackground),
                            modifier = Modifier.heightIn(min = 52.dp).testTag("save_brand_preset_btn")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "Save brand preset", modifier = Modifier.size(18.dp))
                        }
                    }

                    settings.brandPresets.forEach { preset ->
                        Surface(
                            color = StudioSurfaceElevated,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, StudioBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(preset.name, style = MaterialTheme.typography.labelLarge, color = StudioOnSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = buildString {
                                            append("${preset.watermark.ifBlank { "No watermark" }} · ${preset.cardTheme.label} · ${preset.bitrate.label}")
                                            if (preset.hostMascotEnabled) append(" · ${preset.hostArchetype.label}")
                                            if (preset.heavyEditPolish) append(" · Heavy-Edit")
                                            if (preset.hostRoamingEnabled) append(" · Roam")
                                            if (preset.autoTeaserEnabled) append(" · Teaser")
                                            if (preset.freezeSpotlightEnabled) append(" · Freeze")
                                            if (preset.cardTakeoverEnabled) append(" · Takeover")
                                            if (preset.autoProceduralBgm) append(" · Auto BGM")
                                            if (preset.clipPlaybackSpeed > 1.001f) append(" · ${String.format(Locale.US, "%.2f×", preset.clipPlaybackSpeed)}")
                                            if (preset.clipPitchAutoVary) append(" · Pitch Auto±3%")
                                            else if (kotlin.math.abs(preset.clipAudioPitch - 1.0f) > 0.005f) append(" · Pitch ${String.format(Locale.US, "%.2f×", preset.clipAudioPitch)}")
                                            if (preset.clipAntiMusicEq) append(" · EQ")
                                            if (preset.visualShieldEnabled) append(" · Shield")
                                            if (preset.flashStyle == RankingFlashStyle.WHITE_BLOOM) append(" · WhiteBloom")
                                            if (preset.showEmptyRankSlots) append(" · EmptySlots")
                                            if (preset.cleanMinimalFrame) append(" · CleanMinimal")
                                            if (preset.bgmVibe != RankingBgmVibe.DEFAULT) append(" · ${preset.bgmVibe.label}")
                                            if (preset.brandWatermark.isNotBlank()) append(" · CenterWM ${preset.brandWatermark}")
                                            if (preset.autoVaultBgm) append(" · AutoVaultBGM")
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = StudioOnSurfaceMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                TextButton(
                                    onClick = { onApplyBrandPreset(preset) },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Text("Apply", maxLines = 1, softWrap = false)
                                }
                                IconButton(onClick = { onDeleteBrandPreset(preset.id) }) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete preset", tint = StudioOnSurfaceMuted)
                                }
                            }
                        }
                    }
                }
            }
        }

        // 5. TTS Disk Cache Management
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = StudioSurface),
                border = BorderStroke(1.dp, StudioBorder),
                shape = RoundedCornerShape(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("TTS Audio Disk Cache", style = MaterialTheme.typography.titleSmall, color = StudioOnSurface)
                        val mb = ttsCacheStats.second / (1024.0 * 1024.0)
                        Text(
                            text = "${ttsCacheStats.first} cached clips · ${String.format(Locale.US, "%.2f MB", mb)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioSecondary,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    OutlinedButton(
                        onClick = onClearTtsCache,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("clear_tts_cache_btn")
                    ) {
                        Icon(Icons.Default.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Clear Cache", maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}
