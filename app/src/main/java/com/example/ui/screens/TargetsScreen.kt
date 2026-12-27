package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.TrackChanges
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.bot.SpaceAcesLaserAmmo
import com.example.core.ClassificationSource
import com.example.core.GameObjectClass
import com.example.core.TrackedObject
import com.example.ocr.NpcOcrConfig
import com.example.ocr.NpcTargetEntry
import com.example.ocr.SpaceAcesMapPreset
import com.example.ocr.TargetingMode
import com.example.ui.MainUiState
import androidx.compose.ui.graphics.Color
import com.example.ui.components.LiquidGlassButton
import com.example.ui.components.LiquidGlassPanel
import com.example.ui.components.TacticalPanel
import com.example.ui.components.liquidGlassSliderColors
import com.example.ui.components.liquidGlassTextFieldColors
import com.example.ui.theme.LocalTacticalColors
import java.util.Locale
import kotlin.math.roundToInt

private enum class TargetFilter(val label: String) {
    ALL("All"),
    SPHERES("Spheres"),
    SHIP("Ship"),
    ENEMIES("Enemies"),
    OBSTACLES("Obstacles"),
    UI("HUD"),
}

@Composable
fun TargetsScreen(
    state: MainUiState,
    onAddNpcTarget: (String) -> Unit,
    onToggleNpcTarget: (String) -> Unit,
    onDeleteNpcTarget: (String) -> Unit,
    onUpdateNpcTargetRule: (String, (NpcTargetEntry) -> NpcTargetEntry) -> Unit = { _, _ -> },
    onLoadSpaceAcesPresets: (SpaceAcesMapPreset) -> Unit = {},
    onUpdateNpcOcrConfig: ((NpcOcrConfig) -> NpcOcrConfig) -> Unit,
    onTogglePinTrack: (Int) -> Unit,
    onCorrectTrack: (TrackedObject) -> Unit,
    onResetStats: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tactical = LocalTacticalColors.current
    var filter by remember { mutableStateOf(TargetFilter.ALL) }

    val filtered = remember(state.snapshot.trackedObjects, filter) {
        when (filter) {
            TargetFilter.ALL -> state.snapshot.trackedObjects
            TargetFilter.SPHERES -> state.snapshot.trackedObjects.filter { it.objectClass.isCollectible }
            TargetFilter.SHIP -> state.snapshot.trackedObjects.filter { it.objectClass == GameObjectClass.PLAYER_SHIP }
            TargetFilter.ENEMIES -> state.snapshot.trackedObjects.filter { it.objectClass == GameObjectClass.ENEMY }
            TargetFilter.OBSTACLES -> state.snapshot.trackedObjects.filter { it.objectClass == GameObjectClass.OBSTACLE }
            TargetFilter.UI -> state.snapshot.trackedObjects.filter { it.objectClass == GameObjectClass.UI_ELEMENT }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            NpcOcrTargetsPanel(
                targets = state.npcTargets,
                ocrConfig = state.npcOcrConfig,
                ocrMatchesCount = state.npcOcrSnapshot.detections.size,
                totalBlocksScanned = state.npcOcrSnapshot.totalBlocksScanned,
                sampleTexts = state.npcOcrSnapshot.sampleTexts,
                lastOcrMs = state.npcOcrSnapshot.lastOcrMs,
                lastOcrError = state.npcOcrSnapshot.lastError,
                onAddNpc = onAddNpcTarget,
                onToggleNpc = onToggleNpcTarget,
                onDeleteNpc = onDeleteNpcTarget,
                onUpdateNpcRule = onUpdateNpcTargetRule,
                onLoadPresets = onLoadSpaceAcesPresets,
                onUpdateOcrConfig = onUpdateNpcOcrConfig,
            )
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "RECOGNIZED OBJECTS",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "${state.snapshot.trackedObjects.size} active • ${state.stats.learnedPrototypeCount} learned",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Surface(
                    onClick = onResetStats,
                    shape = MaterialTheme.shapes.extraSmall,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, tactical.panelBorder),
                    modifier = Modifier.testTag("reset_stats_button"),
                ) {
                    Text(
                        text = stringResource(R.string.action_reset_stats),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
                    )
                }
            }
        }

        // Class filter chips
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TargetFilter.entries.forEach { option ->
                    FilterChip(
                        selected = filter == option,
                        onClick = { filter = option },
                        label = { Text(option.label, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                            selectedLabelColor = MaterialTheme.colorScheme.primary,
                        ),
                        modifier = Modifier.testTag("filter_${option.name.lowercase()}"),
                    )
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                TacticalPanel(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    contentPadding = PaddingValues(28.dp),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.TrackChanges,
                            contentDescription = null,
                            tint = tactical.textMuted,
                            modifier = Modifier.size(44.dp),
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = if (state.snapshot.trackedObjects.isEmpty()) "No Tracked Objects" else "No Matches for Filter",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Start live MediaProjection capture to detect the player ship, collectible spheres, enemies, obstacles, and HUD elements autonomously.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        } else {
            itemsIndexed(
                items = filtered,
                key = { _, item -> item.trackId },
            ) { index, track ->
                TrackedObjectCard(
                    rank = index + 1,
                    track = track,
                    isManualPinned = state.manualPinnedTrackId == track.trackId,
                    onTogglePin = { onTogglePinTrack(track.trackId) },
                    onCorrect = { onCorrectTrack(track) },
                )
            }
        }

        item {
            Spacer(modifier = Modifier.height(6.dp))
            TacticalPanel(contentPadding = PaddingValues(14.dp)) {
                Text(
                    text = "CUMULATIVE SESSION COUNTERS",
                    style = MaterialTheme.typography.labelSmall,
                    color = tactical.textMuted,
                )
                Spacer(modifier = Modifier.height(8.dp))
                CounterRow("Vision Engine", state.stats.engineType.label)
                CounterRow("Frames Analyzed", state.stats.framesProcessed.toString())
                CounterRow("Player Ship Hits", state.stats.playerShipDetections.toString())
                CounterRow("White Collectible Orbs", state.stats.whiteOrbsDetected.toString())
                CounterRow("Gray Collectible Spheres", state.stats.graySpheresDetected.toString())
                CounterRow("Enemies Detected", state.stats.enemiesDetected.toString())
                CounterRow("Obstacles Detected", state.stats.obstaclesDetected.toString())
                CounterRow("HUD / UI Elements", state.stats.uiElementsDetected.toString())
                CounterRow("Learned Prototypes", "${state.stats.learnedPrototypeCount} (+${state.stats.suppressedPrototypeCount} ignored)")
                CounterRow(
                    "Avg Latency",
                    if (state.stats.avgProcessingMs > 0f) String.format(Locale.US, "%.1f ms", state.stats.avgProcessingMs) else "—",
                )
            }
        }
    }
}

@Composable
private fun TrackedObjectCard(
    rank: Int,
    track: TrackedObject,
    isManualPinned: Boolean,
    onTogglePin: () -> Unit,
    onCorrect: () -> Unit,
) {
    val tactical = LocalTacticalColors.current
    val classAccent = tactical.colorFor(track.objectClass)
    val highlight = if (track.isLockedTarget) tactical.active else classAccent

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (track.isLockedTarget) tactical.activeContainer.copy(alpha = 0.42f) else Color.White.copy(alpha = 0.08f),
        border = BorderStroke(
            width = if (track.isLockedTarget) 1.4.dp else 1.dp,
            color = if (track.isLockedTarget) tactical.active.copy(alpha = 0.78f) else Color.White.copy(alpha = 0.22f),
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onCorrect)
            .testTag("target_card_${track.trackId}"),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(highlight.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "#$rank",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = highlight,
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = track.objectClass.displayName,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = classAccent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = if (track.source == ClassificationSource.LEARNED) tactical.active.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                        ) {
                            Text(
                                text = track.source.badge,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (track.source == ClassificationSource.LEARNED) tactical.active else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                            )
                        }
                        if (isManualPinned) {
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                            ) {
                                Text(
                                    text = "PIN",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = String.format(
                            Locale.US,
                            "%s • Dist %.2f • Mot %.2f • Hits %d",
                            track.label,
                            track.distanceFromAnchor,
                            track.motionScore,
                            track.hits,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                IconButton(
                    onClick = onTogglePin,
                    modifier = Modifier.testTag("pin_track_${track.trackId}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GpsFixed,
                        contentDescription = stringResource(R.string.cd_select_target),
                        tint = if (track.isLockedTarget) tactical.active else tactical.textMuted,
                        modifier = Modifier.size(20.dp),
                    )
                }

                IconButton(
                    onClick = onCorrect,
                    modifier = Modifier.testTag("correct_track_${track.trackId}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Correct object classification",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            val scoreVal = if (track.objectClass.isCollectible) track.priorityScore else track.confidence
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "CONF ${(track.confidence * 100).toInt()}%  •  CIRC ${(track.circularity * 100).toInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = tactical.textMuted,
                )
                Text(
                    text = if (track.objectClass.isCollectible) "PRIORITY ${(track.priorityScore * 100).toInt()}" else "SCORE ${(track.confidence * 100).toInt()}",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = highlight,
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            LinearProgressIndicator(
                progress = { scoreVal.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(99.dp)),
                color = highlight,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            )
        }
    }
}

@Composable
private fun CounterRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun NpcOcrTargetsPanel(
    targets: List<NpcTargetEntry>,
    ocrConfig: NpcOcrConfig,
    ocrMatchesCount: Int,
    totalBlocksScanned: Int,
    sampleTexts: List<String>,
    lastOcrMs: Float,
    lastOcrError: String?,
    onAddNpc: (String) -> Unit,
    onToggleNpc: (String) -> Unit,
    onDeleteNpc: (String) -> Unit,
    onUpdateNpcRule: (String, (NpcTargetEntry) -> NpcTargetEntry) -> Unit,
    onLoadPresets: (SpaceAcesMapPreset) -> Unit,
    onUpdateOcrConfig: ((NpcOcrConfig) -> NpcOcrConfig) -> Unit,
) {
    val tactical = LocalTacticalColors.current
    var inputText by remember { mutableStateOf("") }

    TacticalPanel(
        borderColor = if (ocrConfig.targetingMode == TargetingMode.NPC_OCR) {
            tactical.active.copy(alpha = 0.60f)
        } else {
            tactical.panelBorder
        },
        contentPadding = PaddingValues(14.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Space Aces NPC Tablosu",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = tactical.active,
            )
            Text(
                text = if (lastOcrMs > 0f) {
                    String.format(Locale.US, "%d aktif eşleşme • %.0f ms OCR", ocrMatchesCount, lastOcrMs)
                } else {
                    "${targets.count { it.enabled }} aktif / ${targets.size} kayıtlı isim"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Authentic Space Aces Sector Preset Picker
        Text(
            text = "Haritaya Göre NPC Yükle:",
            style = MaterialTheme.typography.labelSmall,
            color = tactical.textMuted,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SpaceAcesMapPreset.entries.forEach { preset ->
                Surface(
                    onClick = { onLoadPresets(preset) },
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                    modifier = Modifier.testTag("preset_${preset.name.lowercase()}"),
                ) {
                    Text(
                        text = "+ ${preset.label}",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Targeting Mode Switcher (NPC OCR default vs legacy Collectibles swipe)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TargetingMode.entries.forEach { modeOption ->
                val selected = ocrConfig.targetingMode == modeOption
                FilterChip(
                    selected = selected,
                    onClick = { onUpdateOcrConfig { it.copy(targetingMode = modeOption) } },
                    label = {
                        Text(
                            text = if (modeOption == TargetingMode.NPC_OCR) "NPC OCR (Tap)" else "Collectibles (Swipe)",
                            style = MaterialTheme.typography.labelSmall,
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = tactical.active.copy(alpha = 0.22f),
                        selectedLabelColor = tactical.active,
                    ),
                    modifier = Modifier.testTag("targeting_mode_${modeOption.name.lowercase()}"),
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Add NPC Name Input Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = liquidGlassTextFieldColors(),
                placeholder = { Text("NPC adı yaz (ör. Scout)", style = MaterialTheme.typography.bodySmall) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("npc_name_input"),
            )
            Button(
                onClick = {
                    val trimmed = inputText.trim()
                    if (trimmed.isNotEmpty()) {
                        onAddNpc(trimmed)
                        inputText = ""
                    }
                },
                enabled = inputText.isNotBlank(),
                shape = MaterialTheme.shapes.small,
                colors = ButtonDefaults.buttonColors(
                    containerColor = tactical.active,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                contentPadding = PaddingValues(horizontal = 14.dp),
                modifier = Modifier
                    .height(52.dp)
                    .testTag("npc_add_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("Ekle", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (targets.isEmpty()) {
            Text(
                text = "Henüz NPC ismi eklenmedi. Yukarıdan hedef NPC isimlerini ekleyip aktif edin; ML Kit OCR canlı ekranda bu isimleri tarar.",
                style = MaterialTheme.typography.bodySmall,
                color = tactical.textMuted,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                targets.forEach { entry ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color.White.copy(alpha = 0.08f),
                        border = BorderStroke(
                            1.dp,
                            if (entry.enabled) tactical.active.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.18f),
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = entry.name,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (entry.enabled) MaterialTheme.colorScheme.onSurface else tactical.textMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (entry.statsHint.isNotBlank()) {
                                        Text(
                                            text = entry.statsHint,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = tactical.textMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Switch(
                                    checked = entry.enabled,
                                    onCheckedChange = { onToggleNpc(entry.id) },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                        checkedTrackColor = tactical.active,
                                    ),
                                    modifier = Modifier.testTag("npc_toggle_${entry.id}"),
                                )
                                IconButton(
                                    onClick = { onDeleteNpc(entry.id) },
                                    modifier = Modifier.testTag("npc_delete_${entry.id}"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "${entry.name} sil",
                                        tint = tactical.alert,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(end = 8.dp)
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                FilterChip(
                                    selected = true,
                                    onClick = {
                                        onUpdateNpcRule(entry.id) {
                                            it.copy(priority = if (it.priority >= 5) 1 else it.priority + 1)
                                        }
                                    },
                                    label = { Text("P${entry.priority}", style = MaterialTheme.typography.labelSmall) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                                        selectedLabelColor = MaterialTheme.colorScheme.primary,
                                    ),
                                )
                                FilterChip(
                                    selected = entry.circleEnabled,
                                    onClick = {
                                        onUpdateNpcRule(entry.id) { it.copy(circleEnabled = !it.circleEnabled) }
                                    },
                                    label = {
                                        Text(
                                            if (entry.circleEnabled) "Çember ✓" else "Çember —",
                                            style = MaterialTheme.typography.labelSmall,
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = tactical.active.copy(alpha = 0.22f),
                                        selectedLabelColor = tactical.active,
                                    ),
                                )
                                FilterChip(
                                    selected = true,
                                    onClick = {
                                        onUpdateNpcRule(entry.id) {
                                            it.copy(ammoSlot = if (it.ammoSlot >= 4) 1 else it.ammoSlot + 1)
                                        }
                                    },
                                    label = { Text(SpaceAcesLaserAmmo.shortLabelForSlot(entry.ammoSlot), style = MaterialTheme.typography.labelSmall) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = tactical.paused.copy(alpha = 0.22f),
                                        selectedLabelColor = tactical.paused,
                                    ),
                                )
                                FilterChip(
                                    selected = entry.fleeFrom,
                                    onClick = {
                                        onUpdateNpcRule(entry.id) { it.copy(fleeFrom = !it.fleeFrom) }
                                    },
                                    label = { Text(if (entry.fleeFrom) "KAÇ (Boss)" else "Saldır", style = MaterialTheme.typography.labelSmall) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = tactical.alert.copy(alpha = 0.25f),
                                        selectedLabelColor = tactical.alert,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }

        if (lastOcrError != null) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "OCR uyarısı: $lastOcrError",
                style = MaterialTheme.typography.bodySmall,
                color = tactical.alert,
            )
        } else if (sampleTexts.isNotEmpty() || totalBlocksScanned > 0) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = if (sampleTexts.isNotEmpty()) {
                    "Son OCR ($totalBlocksScanned satır): ${sampleTexts.joinToString(", ")}"
                } else {
                    "Son OCR: $totalBlocksScanned satır tarandı (ROI içinde metin yok)"
                },
                style = MaterialTheme.typography.labelSmall,
                color = tactical.textMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Vertical Tap Offset Slider (-150 px to +50 px, default -45 px)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Dikey Tıklama Kayması (Y-Offset)",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "${if (ocrConfig.yOffsetPx > 0) "+" else ""}${ocrConfig.yOffsetPx} px",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = tactical.active,
            )
        }
        Slider(
            value = ocrConfig.yOffsetPx.toFloat(),
            onValueChange = { v -> onUpdateOcrConfig { it.copy(yOffsetPx = v.roundToInt()) } },
            valueRange = -150f..50f,
            colors = liquidGlassSliderColors(tactical.active),
            modifier = Modifier.testTag("npc_y_offset_slider"),
        )
        Text(
            text = "Negatif değer metnin yukarısına (geminin üstüne), pozitif değer aşağısına tıklar.",
            style = MaterialTheme.typography.labelSmall,
            color = tactical.textMuted,
        )

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Tıklama Bekleme Süresi (Cooldown)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "${ocrConfig.tapCooldownMs} ms",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Slider(
            value = ocrConfig.tapCooldownMs.toFloat(),
            onValueChange = { v -> onUpdateOcrConfig { it.copy(tapCooldownMs = v.roundToInt()) } },
            valueRange = 250f..1500f,
            colors = liquidGlassSliderColors(MaterialTheme.colorScheme.primary),
            modifier = Modifier.testTag("npc_cooldown_slider"),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Dokunma Süresi (Tap)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "${ocrConfig.tapDurationMs} ms",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Slider(
            value = ocrConfig.tapDurationMs.toFloat(),
            onValueChange = { v -> onUpdateOcrConfig { it.copy(tapDurationMs = v.roundToInt()) } },
            valueRange = 50f..80f,
            colors = liquidGlassSliderColors(MaterialTheme.colorScheme.primary),
            modifier = Modifier.testTag("npc_tap_duration_slider"),
        )
    }
}
