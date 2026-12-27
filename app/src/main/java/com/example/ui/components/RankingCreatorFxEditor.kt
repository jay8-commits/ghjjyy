package com.example.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.dp
import com.example.model.RankingImpactFx
import com.example.model.RankingItem
import com.example.model.TimeRangeSec
import com.example.ui.theme.StudioOnPrimary
import com.example.ui.theme.StudioOnSurfaceMuted
import com.example.ui.theme.StudioPrimary
import com.example.ui.theme.StudioSecondary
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
