package com.rtr310.taillights.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rtr310.taillights.engine.LedPreviewEngine
import com.rtr310.taillights.engine.SimulatedTailFrame
import com.rtr310.taillights.model.EffectCategory
import com.rtr310.taillights.model.EffectsCatalog
import com.rtr310.taillights.model.LEDS_PER_SIDE
import com.rtr310.taillights.model.MasterState
import com.rtr310.taillights.model.PalettesCatalog
import com.rtr310.taillights.model.PresetEntry
import com.rtr310.taillights.model.SegmentState
import com.rtr310.taillights.model.StripTarget
import com.rtr310.taillights.ui.components.CockpitSectionHeader
import com.rtr310.taillights.ui.components.CockpitValueBadge
import com.rtr310.taillights.ui.components.EffectPreviewStrip
import com.rtr310.taillights.ui.components.FluidPillSwitch
import com.rtr310.taillights.ui.components.FluidTrackSlider
import com.rtr310.taillights.ui.components.HairlineDivider
import com.rtr310.taillights.ui.components.HsvColorWheel
import com.rtr310.taillights.ui.components.MachinedCard
import com.rtr310.taillights.ui.components.Rtr310TailVisualizer
import com.rtr310.taillights.ui.components.SlidingChoicePill
import com.rtr310.taillights.ui.components.springClickable
import com.rtr310.taillights.ui.theme.AppColors
import com.rtr310.taillights.ui.theme.AppFonts
import com.rtr310.taillights.viewmodel.RgbSubTab

@Composable
fun RgbStudioScreen(
    subTab: RgbSubTab,
    onSelectSubTab: (RgbSubTab) -> Unit,
    master: MasterState,
    selectedSegIdx: Int,
    simFrame: SimulatedTailFrame,
    testOverrideMask: Int,
    presets: List<PresetEntry>,
    playlistActive: Boolean,
    playlistIntervalSec: Int,
    nowMs: Long,
    onToggleTest: (Int) -> Unit,
    onSelectSegment: (Int) -> Unit,
    onUpdateMaster: (MasterState, Boolean) -> Unit,
    onUpdateActiveSegment: ((SegmentState) -> SegmentState, Boolean) -> Unit,
    onUpdateSegmentAt: (Int, SegmentState, Boolean) -> Unit,
    onApplyPreset: (PresetEntry) -> Unit,
    onSaveNewPreset: (String) -> Unit,
    onToggleFavorite: (Int) -> Unit,
    onDeletePreset: (Int) -> Unit,
    onTogglePlaylist: () -> Unit,
    onPlaylistIntervalChange: (Int) -> Unit
) {
    val activeSeg = master.segments.getOrElse(selectedSegIdx) { master.segments[0] }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Segmented Sub-Tab Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(AppColors.CardDark)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            RgbSubTab.entries.forEach { tab ->
                val label = when (tab) {
                    RgbSubTab.EFFECTS -> "Effects"
                    RgbSubTab.COLOR -> "Colors"
                    RgbSubTab.SEGMENTS -> "Zones"
                    RgbSubTab.PRESETS -> "Presets"
                }
                SlidingChoicePill(
                    label = label,
                    selected = subTab == tab,
                    accent = AppColors.PrimaryAccent,
                    modifier = Modifier.weight(1f)
                ) { onSelectSubTab(tab) }
            }
        }

        // Compact live tail stage outside Presets
        if (subTab != RgbSubTab.PRESETS) {
            Rtr310TailVisualizer(
                frame = simFrame,
                masterPowerOn = master.powerOn,
                testOverrideMask = testOverrideMask,
                onToggleTest = onToggleTest
            )
        }

        AnimatedContent(
            targetState = subTab,
            transitionSpec = {
                (fadeIn(tween(180)) + slideInHorizontally(tween(180)) { it / 28 }) togetherWith
                    fadeOut(tween(120))
            },
            label = "rgbSubTabTransition"
        ) { activeSub ->
            when (activeSub) {
                RgbSubTab.EFFECTS -> RgbEffectsPanel(
                    seg = activeSeg,
                    segIdx = selectedSegIdx,
                    segmentCount = master.segmentCount,
                    nowMs = nowMs,
                    onSelectSeg = onSelectSegment,
                    onUpdateSeg = onUpdateActiveSegment
                )
                RgbSubTab.COLOR -> RgbColorPanel(
                    seg = activeSeg,
                    onUpdateSeg = onUpdateActiveSegment
                )
                RgbSubTab.SEGMENTS -> RgbSegmentsPanel(
                    master = master,
                    selectedIdx = selectedSegIdx,
                    onSelectSeg = onSelectSegment,
                    onUpdateMaster = onUpdateMaster,
                    onUpdateSegAt = onUpdateSegmentAt
                )
                RgbSubTab.PRESETS -> PresetsScreen(
                    presets = presets,
                    activePresetId = master.activePresetId,
                    playlistActive = playlistActive,
                    playlistIntervalSec = playlistIntervalSec,
                    nowMs = nowMs,
                    onApplyPreset = onApplyPreset,
                    onSaveNewPreset = onSaveNewPreset,
                    onToggleFavorite = onToggleFavorite,
                    onDeletePreset = onDeletePreset,
                    onTogglePlaylist = onTogglePlaylist,
                    onPlaylistIntervalChange = onPlaylistIntervalChange
                )
            }
        }
    }
}

@Composable
private fun RgbEffectsPanel(
    seg: SegmentState,
    segIdx: Int,
    segmentCount: Int,
    nowMs: Long,
    onSelectSeg: (Int) -> Unit,
    onUpdateSeg: ((SegmentState) -> SegmentState, Boolean) -> Unit
) {
    var selectedCategory by remember { mutableStateOf(EffectCategory.ALL) }
    var query by remember { mutableStateOf("") }

    val filtered = remember(selectedCategory, query) {
        EffectsCatalog.all.filter { fx ->
            (selectedCategory == EffectCategory.ALL || fx.category == selectedCategory) &&
                (query.isBlank() || fx.name.contains(query, ignoreCase = true))
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        if (segmentCount > 1) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (i in 0 until segmentCount) {
                    ChoiceChip("Zone ${i + 1}", selected = i == segIdx) { onSelectSeg(i) }
                }
            }
        }

        // Motion & Palette Group
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CockpitSectionHeader(
                title = "Palette and motion",
                trailing = { CockpitValueBadge(PalettesCatalog.byId(seg.paletteId).name, AppColors.NeonCyan) }
            )
            MachinedCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PalettesCatalog.all.forEach { pal ->
                        val isSel = pal.id == seg.paletteId
                        val colors = if (pal.id == 0) listOf(Color(seg.color1), Color(seg.color2), Color(seg.color3)) else pal.stops
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .width(76.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSel) AppColors.CardElevated else AppColors.BgObsidian)
                                .border(
                                    if (isSel) 1.dp else 0.6.dp,
                                    if (isSel) AppColors.NeonCyan else Color.White.copy(alpha = 0.06f),
                                    RoundedCornerShape(10.dp)
                                )
                                .springClickable { onUpdateSeg({ it.copy(paletteId = pal.id) }, true) }
                                .padding(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(14.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Brush.horizontalGradient(colors))
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = pal.name,
                                fontSize = 10.sp,
                                fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (isSel) Color.White else AppColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                HairlineDivider()

                RgbSliderRow("Speed", seg.speed, AppColors.VoltLime) { v -> onUpdateSeg({ it.copy(speed = v) }, false) }
                RgbSliderRow("Intensity", seg.intensity, AppColors.NeonCyan) { v -> onUpdateSeg({ it.copy(intensity = v) }, false) }

                HairlineDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Flow direction", color = AppColors.TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ChoiceChip("Forward", seg.direction == 0) { onUpdateSeg({ it.copy(direction = 0) }, true) }
                        ChoiceChip("Mirror", seg.direction == 2) { onUpdateSeg({ it.copy(direction = 2) }, true) }
                        ChoiceChip("Reverse", seg.direction == 1) { onUpdateSeg({ it.copy(direction = 1) }, true) }
                    }
                }
            }
        }

        // Effects Library Group
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CockpitSectionHeader(
                title = "Lighting effects (${filtered.size})",
                trailing = { CockpitValueBadge(EffectsCatalog.nameOf(seg.effectId), AppColors.VoltLime) }
            )

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search effects", fontSize = 13.sp, color = AppColors.TextSecondary) },
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = AppColors.TextSecondary, modifier = Modifier.size(18.dp)) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = AppColors.NeonCyan,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.08f),
                    focusedContainerColor = AppColors.CardDark,
                    unfocusedContainerColor = AppColors.CardDark,
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White
                ),
                shape = RoundedCornerShape(13.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                EffectCategory.entries.forEach { cat ->
                    ChoiceChip(cat.label, cat == selectedCategory) { selectedCategory = cat }
                }
            }

            filtered.chunked(2).forEach { rowItems ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    rowItems.forEach { fx ->
                        val isSel = fx.id == seg.effectId
                        val prevSeg = remember(seg.paletteId, seg.color1, seg.color2, seg.color3, seg.speed, seg.intensity, fx.id) {
                            seg.copy(effectId = fx.id, brightness = 255)
                        }
                        val pixels = LedPreviewEngine.renderStripPreview(prevSeg, LEDS_PER_SIDE, nowMs, true)
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(13.dp))
                                .background(if (isSel) AppColors.CardElevated else AppColors.CardDark)
                                .border(
                                    if (isSel) 1.dp else 0.6.dp,
                                    if (isSel) AppColors.VoltLime.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.06f),
                                    RoundedCornerShape(13.dp)
                                )
                                .springClickable { onUpdateSeg({ it.copy(effectId = fx.id) }, true) }
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Text(
                                text = fx.name,
                                color = if (isSel) Color.White else AppColors.TextPrimary,
                                fontFamily = AppFonts.UiSans,
                                fontSize = 12.sp,
                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            EffectPreviewStrip(pixels = pixels)
                        }
                    }
                    if (rowItems.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun RgbColorPanel(
    seg: SegmentState,
    onUpdateSeg: ((SegmentState) -> SegmentState, Boolean) -> Unit
) {
    var activeSlot by remember { mutableIntStateOf(0) }
    val activeColor = when (activeSlot) {
        0 -> seg.color1
        1 -> seg.color2
        else -> seg.color3
    }

    fun setSlotColor(argb: Int, immediate: Boolean) {
        onUpdateSeg({ s ->
            when (activeSlot) {
                0 -> s.copy(color1 = argb, paletteId = 0)
                1 -> s.copy(color2 = argb, paletteId = 0)
                else -> s.copy(color3 = argb, paletteId = 0)
            }
        }, immediate)
    }

    val swatches = listOf(
        0xFFFF0000.toInt(), 0xFFFF6A00.toInt(), 0xFFFFD000.toInt(), 0xFF00E676.toInt(),
        0xFF00E5FF.toInt(), 0xFF2962FF.toInt(), 0xFF8A2BE2.toInt(), 0xFFFF007F.toInt(),
        0xFFFFFFFF.toInt(), 0xFF000000.toInt()
    )

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CockpitSectionHeader(title = "Custom colors")
        MachinedCard {
            if (seg.effectId in listOf(7, 8, 21)) {
                Text(
                    "Note: '${EffectsCatalog.nameOf(seg.effectId)}' uses built-in rainbow colors. Pick Solid, Breathe, Chase, or Cyber Sweep to use custom swatches.",
                    color = AppColors.MotoAmber,
                    fontSize = 11.sp
                )
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RgbColorSlotCard("Primary", seg.color1, activeSlot == 0, Modifier.weight(1f)) { activeSlot = 0 }
                RgbColorSlotCard("Secondary", seg.color2, activeSlot == 1, Modifier.weight(1f)) { activeSlot = 1 }
                RgbColorSlotCard("Background", seg.color3, activeSlot == 2, Modifier.weight(1f)) { activeSlot = 2 }
            }

            HsvColorWheel(currentColor = activeColor, onColorChanged = { setSlotColor(it, false) })

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                swatches.forEach { sw ->
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(Color(sw))
                            .border(
                                if (sw == activeColor) 2.2.dp else 0.75.dp,
                                if (sw == activeColor) Color.White else Color.White.copy(alpha = 0.16f),
                                CircleShape
                            )
                            .springClickable(pressedScale = 0.88f) { setSlotColor(sw, true) }
                    )
                }
            }
        }
    }
}

@Composable
private fun RgbColorSlotCard(label: String, argb: Int, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(11.dp))
            .background(if (selected) AppColors.CardElevated else AppColors.BgObsidian)
            .border(
                if (selected) 1.dp else 0.6.dp,
                if (selected) AppColors.NeonCyan else Color.White.copy(alpha = 0.06f),
                RoundedCornerShape(11.dp)
            )
            .springClickable(onClick = onClick)
            .padding(9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .background(Color(argb))
                .border(0.75.dp, Color.White.copy(alpha = 0.5f), CircleShape)
        )
        Column {
            Text(label, fontSize = 10.sp, color = AppColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("#%06X".format(argb and 0xFFFFFF), fontFamily = AppFonts.TelemetryMono, fontSize = 10.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun RgbSegmentsPanel(
    master: MasterState,
    selectedIdx: Int,
    onSelectSeg: (Int) -> Unit,
    onUpdateMaster: (MasterState, Boolean) -> Unit,
    onUpdateSegAt: (Int, SegmentState, Boolean) -> Unit
) {
    val seg = master.segments.getOrElse(selectedIdx) { master.segments[0] }
    val segColors = listOf(AppColors.VoltLime, AppColors.NeonCyan, AppColors.MotoAmber, AppColors.RaceAccent)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CockpitSectionHeader(
            title = "LED zone split",
            subtitle = "Divide 17 left and 17 right LEDs into up to 4 independent zones",
            trailing = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    (1..4).forEach { count ->
                        ChoiceChip("${count}x", selected = master.segmentCount == count) {
                            val updated = master.segments.mapIndexed { idx, s ->
                                if (idx < count && !s.enabled) s.copy(enabled = true) else s
                            }
                            onUpdateMaster(master.copy(segmentCount = count, segments = updated), true)
                            if (selectedIdx >= count) onSelectSeg(count - 1)
                        }
                    }
                }
            }
        )
        MachinedCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                for (led in 0 until LEDS_PER_SIDE) {
                    val owner = (0 until master.segmentCount).lastOrNull { idx ->
                        val s = master.segments[idx]
                        s.enabled && led in s.start until s.stop
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(12.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(if (owner != null) segColors[owner % segColors.size] else AppColors.BgObsidian)
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (i in 0 until master.segmentCount) {
                    ChoiceChip("Zone ${i + 1}", selected = i == selectedIdx) { onSelectSeg(i) }
                }
            }

            HairlineDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Enable zone ${selectedIdx + 1}", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                FluidPillSwitch(
                    checked = seg.enabled,
                    onCheckedChange = { onUpdateSegAt(selectedIdx, seg.copy(enabled = it), true) },
                    activeColor = AppColors.VoltLime
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StripTarget.entries.forEach { tgt ->
                    ChoiceChip(tgt.label, selected = seg.stripTarget == tgt) {
                        onUpdateSegAt(selectedIdx, seg.copy(stripTarget = tgt), true)
                    }
                }
            }

            HairlineDivider()

            RgbIntSliderRow("Start LED", seg.start, 0, LEDS_PER_SIDE - 1, AppColors.NeonCyan) { st ->
                val newStop = maxOf(st + 1, seg.stop)
                onUpdateSegAt(selectedIdx, seg.copy(start = st, stop = newStop), false)
            }

            val minStop = (seg.start + 1).coerceAtMost(LEDS_PER_SIDE)
            if (minStop < LEDS_PER_SIDE) {
                RgbIntSliderRow("Stop LED", seg.stop.coerceIn(minStop, LEDS_PER_SIDE), minStop, LEDS_PER_SIDE, AppColors.RaceAccent) { sp ->
                    onUpdateSegAt(selectedIdx, seg.copy(stop = sp), false)
                }
            } else {
                Text("Stop LED locked at 17 (single-pixel tail end)", color = AppColors.TextSecondary, fontSize = 11.sp)
            }

            RgbSliderRow("Zone power", seg.brightness, AppColors.VoltLime) { br ->
                onUpdateSegAt(selectedIdx, seg.copy(brightness = br), false)
            }

            HairlineDivider()

            Button(
                onClick = {
                    val s0 = master.segments[0].copy(enabled = true, start = 0, stop = 9, stripTarget = StripTarget.BOTH_MIRROR)
                    val s1 = master.segments[1].copy(enabled = true, start = 9, stop = LEDS_PER_SIDE, stripTarget = StripTarget.BOTH_MIRROR)
                    onUpdateMaster(master.copy(segmentCount = 2, segments = listOf(s0, s1, master.segments[2], master.segments[3])), true)
                    onUpdateSegAt(0, s0, true)
                    onUpdateSegAt(1, s1, true)
                },
                colors = ButtonDefaults.buttonColors(containerColor = AppColors.CardElevated),
                shape = RoundedCornerShape(11.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Split into upper 9 and lower 8 LEDs", color = AppColors.NeonCyan, fontFamily = AppFonts.UiSans, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun RgbSliderRow(label: String, value: Int, accent: Color, onChanged: (Int) -> Unit) {
    FluidTrackSlider(
        label = label,
        value = value,
        minVal = 0,
        maxVal = 255,
        accent = accent,
        unitSuffix = "%",
        labelWidth = 84.dp,
        onChanged = onChanged
    )
}

@Composable
private fun RgbIntSliderRow(label: String, value: Int, minVal: Int, maxVal: Int, accent: Color, onChanged: (Int) -> Unit) {
    FluidTrackSlider(
        label = label,
        value = value,
        minVal = minVal,
        maxVal = maxVal,
        accent = accent,
        unitSuffix = "",
        labelWidth = 84.dp,
        onChanged = onChanged
    )
}
