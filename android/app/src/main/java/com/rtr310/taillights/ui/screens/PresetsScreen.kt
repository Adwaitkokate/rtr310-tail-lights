package com.rtr310.taillights.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rtr310.taillights.engine.LedPreviewEngine
import com.rtr310.taillights.model.EffectsCatalog
import com.rtr310.taillights.model.LEDS_PER_SIDE
import com.rtr310.taillights.model.PresetEntry
import com.rtr310.taillights.ui.components.CockpitSectionHeader
import com.rtr310.taillights.ui.components.CockpitValueBadge
import com.rtr310.taillights.ui.components.EffectPreviewStrip
import com.rtr310.taillights.ui.components.FluidTrackSlider
import com.rtr310.taillights.ui.components.MachinedCard
import com.rtr310.taillights.ui.components.springClickable
import com.rtr310.taillights.ui.theme.AppColors
import com.rtr310.taillights.ui.theme.AppFonts

@Composable
fun PresetsScreen(
    presets: List<PresetEntry>,
    activePresetId: Int,
    playlistActive: Boolean,
    playlistIntervalSec: Int,
    nowMs: Long,
    onApplyPreset: (PresetEntry) -> Unit,
    onSaveNewPreset: (String) -> Unit,
    onToggleFavorite: (Int) -> Unit,
    onDeletePreset: (Int) -> Unit,
    onTogglePlaylist: () -> Unit,
    onPlaylistIntervalChange: (Int) -> Unit
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header + Save Current Button
        CockpitSectionHeader(
            title = "Saved presets",
            subtitle = "Synced with ESP32 memory slots 0–15",
            trailing = {
                Button(
                    onClick = { showAddDialog = true },
                    colors = ButtonDefaults.buttonColors(containerColor = AppColors.VoltLime, contentColor = AppColors.OnVolt),
                    shape = RoundedCornerShape(11.dp)
                ) {
                    Icon(Icons.Rounded.Add, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text("Save current", fontFamily = AppFonts.UiSans, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        )

        // Playlist Runner
        MachinedCard(accentGlow = if (playlistActive) AppColors.NeonCyan else null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Show playlist", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text("Rotates starred presets every ${playlistIntervalSec}s", color = AppColors.TextSecondary, fontSize = 11.sp)
                }
                Button(
                    onClick = onTogglePlaylist,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (playlistActive) AppColors.RacingRed else AppColors.Emerald
                    ),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(if (playlistActive) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, null, modifier = Modifier.size(16.dp), tint = Color.Black)
                    Text(if (playlistActive) "Stop" else "Start", color = Color.Black, fontFamily = AppFonts.UiSans, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
            FluidTrackSlider(
                label = "Cycle interval",
                value = playlistIntervalSec,
                minVal = 3,
                maxVal = 30,
                accent = AppColors.NeonCyan,
                unitSuffix = "s",
                labelWidth = 88.dp
            ) { onPlaylistIntervalChange(it) }
        }

        // Preset Items
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            presets.forEach { preset ->
                val isSel = preset.id == activePresetId
                val seg = preset.master.segments[0]
                val pixels = LedPreviewEngine.renderStripPreview(seg, LEDS_PER_SIDE, nowMs, true)
                val brdCol by animateColorAsState(
                    targetValue = if (isSel) AppColors.VoltLime.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.06f),
                    animationSpec = tween(200),
                    label = "presetBrd"
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (isSel) AppColors.CardElevated else AppColors.CardDark)
                        .border(if (isSel) 1.dp else 0.6.dp, brdCol, RoundedCornerShape(16.dp))
                        .springClickable { onApplyPreset(preset) }
                        .padding(13.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                Text(preset.name, color = Color.White, fontFamily = AppFonts.UiSans, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                if (isSel) CockpitValueBadge("Active", AppColors.VoltLime)
                            }
                            Text(
                                "Slot ${preset.id} — ${EffectsCatalog.nameOf(seg.effectId)} (${preset.master.segmentCount} zones)",
                                color = AppColors.TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { onToggleFavorite(preset.id) }) {
                                Icon(
                                    imageVector = if (preset.isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                    contentDescription = "Favorite",
                                    tint = if (preset.isFavorite) AppColors.MotoAmber else AppColors.TextSecondary
                                )
                            }
                            IconButton(onClick = { onDeletePreset(preset.id) }) {
                                Icon(Icons.Rounded.Delete, "Delete", tint = AppColors.TextSecondary)
                            }
                        }
                    }
                    EffectPreviewStrip(pixels = pixels)
                }
            }
        }
    }

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            containerColor = AppColors.CardDark,
            title = { Text("Save lighting preset", color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("Preset name") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onSaveNewPreset(newName)
                    newName = ""
                    showAddDialog = false
                }) { Text("Save", color = AppColors.NeonCyan, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("Cancel", color = AppColors.TextSecondary) }
            }
        )
    }
}
