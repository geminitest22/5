package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.VisionConfig
import com.example.interaction.InteractionConfig
import com.example.ui.MainUiState
import com.example.ui.components.TacticalPanel
import com.example.ui.components.liquidGlassSliderColors
import com.example.ui.theme.LocalTacticalColors
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun VisionScreen(
    state: MainUiState,
    onUpdateConfig: ((VisionConfig) -> VisionConfig) -> Unit,
    onUpdateInteractionConfig: ((InteractionConfig) -> InteractionConfig) -> Unit,
    onResetDefaults: () -> Unit,
    onDeletePrototype: (Long) -> Unit,
    onClearLearnedPrototypes: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cfg = state.config
    val iCfg = state.interactionConfig
    val tactical = LocalTacticalColors.current

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "DETECTION CALIBRATION",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "Changes save locally and update analysis in real time.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(
                    onClick = onResetDefaults,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("reset_defaults_button"),
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, tactical.panelBorder),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = null,
                        modifier = Modifier.height(18.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Reset",
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }

        // Gray & White Sphere Color / Luminance Filtering
        item {
            TacticalPanel(contentPadding = PaddingValues(14.dp)) {
                SectionHeader("SPHERE COLOR & LUMINANCE MASK")
                CalibrationSlider(
                    label = "Min Confidence",
                    valueText = "${(cfg.minConfidence * 100).roundToInt()}%",
                    value = cfg.minConfidence,
                    valueRange = 0.25f..0.85f,
                    onValueChange = { v -> onUpdateConfig { it.copy(minConfidence = v) } },
                )
                CalibrationSlider(
                    label = "Min Gray Luminance",
                    valueText = "${cfg.minGrayLuminance}/255",
                    value = cfg.minGrayLuminance.toFloat(),
                    valueRange = 40f..190f,
                    onValueChange = { v -> onUpdateConfig { it.copy(minGrayLuminance = v.roundToInt()) } },
                )
                CalibrationSlider(
                    label = "White Orb Threshold",
                    valueText = "${cfg.whiteLuminanceThreshold}/255",
                    value = cfg.whiteLuminanceThreshold.toFloat(),
                    valueRange = 160f..245f,
                    onValueChange = { v -> onUpdateConfig { it.copy(whiteLuminanceThreshold = v.roundToInt()) } },
                )
                CalibrationSlider(
                    label = "Max Color Saturation",
                    valueText = String.format(Locale.US, "%.2f", cfg.maxColorSaturation),
                    value = cfg.maxColorSaturation,
                    valueRange = 0.08f..0.55f,
                    onValueChange = { v -> onUpdateConfig { it.copy(maxColorSaturation = v) } },
                )
            }
        }

        // Geometry & Performance
        item {
            TacticalPanel(contentPadding = PaddingValues(14.dp)) {
                SectionHeader("RADIUS & CAPTURE PERFORMANCE")
                CalibrationSlider(
                    label = "Min Sphere Radius",
                    valueText = String.format(Locale.US, "%.1f%%", cfg.minRadiusNorm * 100f),
                    value = cfg.minRadiusNorm,
                    valueRange = 0.01f..0.06f,
                    onValueChange = { v -> onUpdateConfig { it.copy(minRadiusNorm = v.coerceAtMost(it.maxRadiusNorm - 0.02f)) } },
                )
                CalibrationSlider(
                    label = "Max Sphere Radius",
                    valueText = String.format(Locale.US, "%.1f%%", cfg.maxRadiusNorm * 100f),
                    value = cfg.maxRadiusNorm,
                    valueRange = 0.07f..0.24f,
                    onValueChange = { v -> onUpdateConfig { it.copy(maxRadiusNorm = v.coerceAtLeast(it.minRadiusNorm + 0.02f)) } },
                )
                CalibrationSlider(
                    label = "Analysis Width",
                    valueText = "${cfg.analysisWidth} px",
                    value = cfg.analysisWidth.toFloat(),
                    valueRange = 160f..480f,
                    steps = 3,
                    onValueChange = { v -> onUpdateConfig { it.copy(analysisWidth = (v / 80f).roundToInt() * 80) } },
                )
                CalibrationSlider(
                    label = "Target Capture FPS",
                    valueText = "${cfg.targetFps} fps",
                    value = cfg.targetFps.toFloat(),
                    valueRange = 4f..24f,
                    steps = 9,
                    onValueChange = { v -> onUpdateConfig { it.copy(targetFps = v.roundToInt()) } },
                )
            }
        }

        // Player Anchor & Target Selection Weights
        item {
            TacticalPanel(contentPadding = PaddingValues(14.dp)) {
                SectionHeader("TARGET PRIORITIZATION & ANCHOR")
                CalibrationSlider(
                    label = "Player Anchor X",
                    valueText = String.format(Locale.US, "%.2f", cfg.anchorX),
                    value = cfg.anchorX,
                    valueRange = 0.05f..0.95f,
                    onValueChange = { v -> onUpdateConfig { it.copy(anchorX = v) } },
                )
                CalibrationSlider(
                    label = "Player Anchor Y",
                    valueText = String.format(Locale.US, "%.2f", cfg.anchorY),
                    value = cfg.anchorY,
                    valueRange = 0.05f..0.95f,
                    onValueChange = { v -> onUpdateConfig { it.copy(anchorY = v) } },
                )
                CalibrationSlider(
                    label = "Proximity Weight",
                    valueText = "${(cfg.distanceWeight * 100).roundToInt()}%",
                    value = cfg.distanceWeight,
                    valueRange = 0.2f..0.9f,
                    onValueChange = { v -> onUpdateConfig { it.copy(distanceWeight = v) } },
                )
                CalibrationSlider(
                    label = "White Orb Bonus",
                    valueText = "+${(cfg.whitePriorityBonus * 100).roundToInt()}%",
                    value = cfg.whitePriorityBonus,
                    valueRange = 0.0f..0.35f,
                    onValueChange = { v -> onUpdateConfig { it.copy(whitePriorityBonus = v) } },
                )
            }
        }

        // AccessibilityService Gesture Tuning
        item {
            TacticalPanel(contentPadding = PaddingValues(14.dp)) {
                SectionHeader("GESTURE INTERACTION TUNING")
                CalibrationSlider(
                    label = "Gesture Duration",
                    valueText = "${iCfg.gestureDurationMs} ms",
                    value = iCfg.gestureDurationMs.toFloat(),
                    valueRange = 80f..450f,
                    onValueChange = { v -> onUpdateInteractionConfig { it.copy(gestureDurationMs = v.roundToInt()) } },
                )
                CalibrationSlider(
                    label = "Movement Sensitivity",
                    valueText = String.format(Locale.US, "%.2f×", iCfg.movementSensitivity),
                    value = iCfg.movementSensitivity,
                    valueRange = 0.3f..1.8f,
                    onValueChange = { v -> onUpdateInteractionConfig { it.copy(movementSensitivity = v) } },
                )
                CalibrationSlider(
                    label = "Cooldown Interval",
                    valueText = "${iCfg.cooldownMs} ms",
                    value = iCfg.cooldownMs.toFloat(),
                    valueRange = 160f..1200f,
                    onValueChange = { v -> onUpdateInteractionConfig { it.copy(cooldownMs = v.roundToInt()) } },
                )
                CalibrationSlider(
                    label = "Deadzone Distance",
                    valueText = "${iCfg.minDisplacementPx.roundToInt()} px",
                    value = iCfg.minDisplacementPx,
                    valueRange = 18f..120f,
                    onValueChange = { v -> onUpdateInteractionConfig { it.copy(minDisplacementPx = v) } },
                )
                CalibrationSlider(
                    label = "Min Target Confidence",
                    valueText = "${(iCfg.minTargetConfidence * 100).roundToInt()}%",
                    value = iCfg.minTargetConfidence,
                    valueRange = 0.45f..0.95f,
                    onValueChange = { v -> onUpdateInteractionConfig { it.copy(minTargetConfidence = v) } },
                )
            }
        }

        // Overlay Display Toggles
        item {
            TacticalPanel(contentPadding = PaddingValues(14.dp)) {
                SectionHeader("HUD OVERLAY LAYERS")
                OverlayToggleRow(
                    title = "Bounding Boxes",
                    subtitle = "Draw detection frames and lock diamond",
                    checked = cfg.showBoundingBoxes,
                    onCheckedChange = { c -> onUpdateConfig { it.copy(showBoundingBoxes = c) } },
                )
                OverlayToggleRow(
                    title = "Track ID & Confidence Badges",
                    subtitle = "Show TRK label, class, and confidence %",
                    checked = cfg.showLabels,
                    onCheckedChange = { c -> onUpdateConfig { it.copy(showLabels = c) } },
                )
                OverlayToggleRow(
                    title = "Velocity Vectors",
                    subtitle = "Display smoothed frame-to-frame motion arrows",
                    checked = cfg.showVelocityVectors,
                    onCheckedChange = { c -> onUpdateConfig { it.copy(showVelocityVectors = c) } },
                )
                OverlayToggleRow(
                    title = "Anchor & Intercept Line",
                    subtitle = "Show player reticle and locked target vector",
                    checked = cfg.showAnchorAndVector,
                    onCheckedChange = { c -> onUpdateConfig { it.copy(showAnchorAndVector = c) } },
                )
                OverlayToggleRow(
                    title = "Auto Player-Ship Anchor",
                    subtitle = "Lock guidance vector origin to detected player ship",
                    checked = cfg.useAutoShipAnchor,
                    onCheckedChange = { c -> onUpdateConfig { it.copy(useAutoShipAnchor = c) } },
                )
                OverlayToggleRow(
                    title = "Show Game HUD / UI Elements",
                    subtitle = "Include detected stationary bars and buttons",
                    checked = cfg.showUiElements,
                    onCheckedChange = { c -> onUpdateConfig { it.copy(showUiElements = c) } },
                )
                OverlayToggleRow(
                    title = "Achromatic/Multi-Class Mask",
                    subtitle = "Preview segmented spheres, color bodies, and edges",
                    checked = cfg.showDetectionMask,
                    onCheckedChange = { c -> onUpdateConfig { it.copy(showDetectionMask = c) } },
                )
                OverlayToggleRow(
                    title = "Auto-Launch Space Aces",
                    subtitle = "Open com.spaceaces.game automatically when capture starts",
                    checked = cfg.autoLaunchGameOnStart,
                    onCheckedChange = { c -> onUpdateConfig { it.copy(autoLaunchGameOnStart = c) } },
                )
            }
        }

        // On-device Learned Visual Prototypes Panel
        item {
            TacticalPanel(contentPadding = PaddingValues(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        SectionHeader("LEARNED VISUAL MEMORY")
                        Text(
                            text = "${state.stats.learnedPrototypeCount} labeled • ${state.stats.suppressedPrototypeCount} ignored noise",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (state.learnedPrototypes.isNotEmpty()) {
                        OutlinedButton(
                            onClick = onClearLearnedPrototypes,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("clear_prototypes_button"),
                            shape = MaterialTheme.shapes.small,
                            border = BorderStroke(1.dp, tactical.alert.copy(alpha = 0.5f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = tactical.alert),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                        ) {
                            Text("Clear", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }

                if (state.learnedPrototypes.isEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "No user corrections stored yet. Tap any detected object on the HUD or Targets tab to teach its true class.",
                        style = MaterialTheme.typography.bodySmall,
                        color = tactical.textMuted,
                    )
                } else {
                    Spacer(modifier = Modifier.height(8.dp))
                    val summary = state.learnedPrototypes
                        .groupingBy { if (it.isNegativeSuppression) "Ignored" else it.label.displayName }
                        .eachCount()
                    summary.forEach { (labelName, count) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = labelName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "$count sample${if (count == 1) "" else "s"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    val lastSample = state.learnedPrototypes.lastOrNull()
                    if (lastSample != null) {
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedButton(
                            onClick = { onDeletePrototype(lastSample.id) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("undo_last_prototype_button"),
                            shape = MaterialTheme.shapes.small,
                            border = BorderStroke(1.dp, tactical.panelBorder),
                        ) {
                            Text(
                                text = "Undo Last (${if (lastSample.isNegativeSuppression) "Ignored" else lastSample.label.displayName})",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}

@Composable
private fun CalibrationSlider(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    steps: Int = 0,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps,
            colors = liquidGlassSliderColors(MaterialTheme.colorScheme.primary),
        )
    }
}

@Composable
private fun OverlayToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = MaterialTheme.colorScheme.primary,
            ),
        )
    }
}
