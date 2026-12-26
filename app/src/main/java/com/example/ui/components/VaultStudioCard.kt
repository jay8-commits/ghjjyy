package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.media.MediaVaultItem
import com.example.media.VaultMediaType
import com.example.parser.RhymeJsonParser
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioError
import com.example.ui.theme.StudioOnPrimary
import com.example.ui.theme.StudioOnSurface
import com.example.ui.theme.StudioOnSurfaceMuted
import com.example.ui.theme.StudioPrimary
import com.example.ui.theme.StudioSecondary
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated

@Composable
fun VaultReferenceCard(
    vaultItems: List<MediaVaultItem>,
    missingMediaWarnings: List<String>,
    onPickVaultFilesClick: () -> Unit,
    onPickVaultFolderClick: () -> Unit,
    onBindVaultItem: (MediaVaultItem) -> Unit,
    onRemoveVaultItem: (String) -> Unit,
    onClearVaultIndex: () -> Unit,
    onNotify: (String) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf<VaultMediaType?>(null) }

    val filteredItems = remember(vaultItems, searchQuery, activeFilter) {
        vaultItems.filter { item ->
            val matchesType = activeFilter == null || item.type == activeFilter
            val matchesQuery = searchQuery.isBlank() ||
                item.displayName.contains(searchQuery.trim(), ignoreCase = true)
            matchesType && matchesQuery
        }
    }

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
                Column(modifier = Modifier.weight(1f)) {
                    Text("Zero-Copy Reference Vault", style = MaterialTheme.typography.titleSmall, color = StudioOnSurface)
                    Text(
                        text = "${vaultItems.size} indexed SAF file(s) · 0 MB copied",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioSecondary
                    )
                }
                if (vaultItems.isNotEmpty()) {
                    IconButton(
                        onClick = onClearVaultIndex,
                        modifier = Modifier.testTag("clear_vault_btn")
                    ) {
                        Icon(Icons.Default.ClearAll, contentDescription = "Clear Vault index", tint = StudioOnSurfaceMuted)
                    }
                }
            }

            if (missingMediaWarnings.isNotEmpty()) {
                Surface(color = Color(0x33EF4444), shape = RoundedCornerShape(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.WarningAmber, contentDescription = null, tint = StudioError, modifier = Modifier.size(18.dp))
                        Text(
                            text = "Missing Vault file(s): ${missingMediaWarnings.joinToString(", ")}. Import them below to auto-link.",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioError
                        )
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onPickVaultFilesClick,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("vault_bulk_files_btn")
                ) {
                    Icon(Icons.Default.FolderCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Bulk Files", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = onPickVaultFolderClick,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("vault_import_folder_btn")
                ) {
                    Icon(Icons.Default.CreateNewFolder, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add Folder", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
            }

            if (vaultItems.isNotEmpty()) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    placeholder = { Text("Filter Vault filenames…") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth().testTag("vault_search_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = activeFilter == null,
                        onClick = { activeFilter = null },
                        label = { Text("All (${vaultItems.size})", maxLines = 1, softWrap = false) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = StudioPrimary, selectedLabelColor = StudioOnPrimary),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    )
                    FilterChip(
                        selected = activeFilter == VaultMediaType.VIDEO,
                        onClick = { activeFilter = VaultMediaType.VIDEO },
                        label = { Text("Video (${vaultItems.count { it.type == VaultMediaType.VIDEO }})", maxLines = 1, softWrap = false) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = StudioPrimary, selectedLabelColor = StudioOnPrimary),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    )
                    FilterChip(
                        selected = activeFilter == VaultMediaType.AUDIO,
                        onClick = { activeFilter = VaultMediaType.AUDIO },
                        label = { Text("Audio (${vaultItems.count { it.type == VaultMediaType.AUDIO }})", maxLines = 1, softWrap = false) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = StudioSecondary, selectedLabelColor = StudioOnPrimary),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    )
                    FilterChip(
                        selected = activeFilter == VaultMediaType.IMAGE,
                        onClick = { activeFilter = VaultMediaType.IMAGE },
                        label = { Text("Image (${vaultItems.count { it.type == VaultMediaType.IMAGE }})", maxLines = 1, softWrap = false) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0xFF38BDF8), selectedLabelColor = StudioOnPrimary),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("vault_filter_image")
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    filteredItems.take(8).forEach { item ->
                        Surface(
                            color = StudioSurfaceElevated,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, StudioBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                val (iconVec, iconTint) = when (item.type) {
                                    VaultMediaType.VIDEO -> Icons.Default.VideoFile to StudioPrimary
                                    VaultMediaType.AUDIO -> Icons.Default.AudioFile to StudioSecondary
                                    VaultMediaType.IMAGE -> Icons.Default.Image to Color(0xFF38BDF8)
                                }
                                Icon(
                                    imageVector = iconVec,
                                    contentDescription = item.type.label,
                                    tint = iconTint,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.displayName,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = StudioOnSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val meta = buildString {
                                        append(item.type.label)
                                        if (item.durationMs > 0L) append(" · ${RhymeJsonParser.formatMsToTimestamp(item.durationMs)}")
                                        if (item.width > 0 && item.height > 0) append(" · ${item.width}×${item.height}")
                                        if (item.type == VaultMediaType.IMAGE) append(" · Zero-copy SAF")
                                    }
                                    Text(text = meta, style = MaterialTheme.typography.labelSmall, color = StudioOnSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                TextButton(
                                    onClick = { onBindVaultItem(item) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Text("Use", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                }
                                IconButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(item.displayName))
                                        onNotify("Copied \"${item.displayName}\"")
                                    }
                                ) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy filename", tint = StudioOnSurfaceMuted, modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { onRemoveVaultItem(item.uri) }) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "Remove from Vault", tint = StudioOnSurfaceMuted, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                    if (filteredItems.size > 8) {
                        Text(
                            text = "Showing 8 of ${filteredItems.size} matching items — refine search to filter.",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioOnSurfaceMuted
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun VaultMultiClipPickerDialog(
    vaultVideoItems: List<MediaVaultItem>,
    onDismiss: () -> Unit,
    onConfirmSelection: (List<MediaVaultItem>) -> Unit
) {
    val selectedUris = remember { mutableStateListOf<String>().apply { addAll(vaultVideoItems.take(6).map { it.uri }) } }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioSurface,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.LibraryAdd, contentDescription = null, tint = StudioPrimary)
                Text("Add Clips from Vault", color = StudioOnSurface)
            }
        },
        text = {
            if (vaultVideoItems.isEmpty()) {
                Text(
                    text = "No video files in your Vault yet. Use Bulk Add Files or Import Folder first.",
                    color = StudioOnSurfaceMuted
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(vaultVideoItems, key = { it.uri }) { item ->
                        val checked = item.uri in selectedUris
                        Surface(
                            color = StudioSurfaceElevated,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (checked) StudioPrimary else StudioBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (checked) selectedUris.remove(item.uri) else selectedUris.add(item.uri)
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { isChecked ->
                                        if (isChecked && item.uri !in selectedUris) selectedUris.add(item.uri)
                                        else if (!isChecked) selectedUris.remove(item.uri)
                                    }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.displayName,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = StudioOnSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = RhymeJsonParser.formatMsToTimestamp(item.durationMs),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = StudioSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val chosen = vaultVideoItems.filter { it.uri in selectedUris }
                    onConfirmSelection(chosen)
                    onDismiss()
                },
                enabled = selectedUris.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = StudioPrimary, contentColor = StudioOnPrimary)
            ) {
                Text("Add (${selectedUris.size})")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
