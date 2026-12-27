package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LayersClear
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.AiConfig
import com.example.core.AssistantMode
import com.example.core.CaptureStatus
import com.example.core.GameObjectClass
import com.example.bot.BotConfig
import com.example.core.TargetLock
import com.example.ocr.NpcOcrConfig
import com.example.ocr.NpcOcrSnapshot
import com.example.ocr.TargetingMode
import com.example.tracking.TargetSelector
import com.example.ui.MainUiState
import com.example.ui.components.BotControlCenterPanel
import com.example.ui.components.InteractionControlPanel
import com.example.ui.components.LiveAnalysisViewport
import com.example.ui.components.ModeSegmentedToggle
import com.example.ui.components.TacticalPanel
import com.example.ui.components.TelemetryMetricTile
import com.example.ui.components.TransportControlBar
import com.example.ui.theme.LocalTacticalColors
import java.util.Locale

@Composable
fun HudScreen(
    state: MainUiState,
    onStartCapture: () -> Unit,
    onPauseCapture: () -> Unit,
    onResumeCapture: () -> Unit,
    onStopCapture: () -> Unit,
    onModeChange: (AssistantMode) -> Unit,
    onPickScreenshot: () -> Unit,
    onClearFrame: () -> Unit,
    onToggleOverlay: () -> Unit,
    onToggleMask: () -> Unit,
    onLaunchGame: () -> Unit,
    onPreviewTap: (Float, Float) -> Unit,
    onClearTargetPin: () -> Unit,
    onDismissError: () -> Unit,
    onInspectTargets: () -> Unit,
    onStartInteraction: () -> Unit,
    onPauseInteraction: () -> Unit,
    onStopInteraction: () -> Unit,
    onEmergencyStop: () -> Unit,
    onClearEmergencyStop: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onToggleFloatingOverlay: () -> Unit,
    onOpenCalibration: () -> Unit,
    onUpdateBotConfig: ((BotConfig) -> BotConfig) -> Unit,
    onUpdateAiConfig: ((AiConfig) -> AiConfig) -> Unit = {},
    onStartFullAuto: () -> Unit = {},
    onOpenFeaturePicker: () -> Unit = {},
    onResetEarnings: () -> Unit = {},
    onClearLearnedPortals: () -> Unit = {},
    onClearLearnedBoxes: () -> Unit = {},
    onStartBoxCollectorOnly: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val tactical = LocalTacticalColors.current
    val activeCounts = state.snapshot.trackedObjects.groupingBy { it.objectClass }.eachCount()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            AnimatedVisibility(
                visible = state.lastError != null,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = tactical.alertContainer,
                    border = BorderStroke(1.dp, tactical.alert.copy(alpha = 0.65f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = tactical.alert,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = state.lastError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = onDismissError,
                            modifier = Modifier.testTag("dismiss_error_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Dismiss error",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }

        // Start / Pause / Stop & Mode Switch
        item {
            TacticalPanel(contentPadding = PaddingValues(12.dp)) {
                TransportControlBar(
                    status = state.status,
                    onStart = onStartCapture,
                    onPause = onPauseCapture,
                    onResume = onResumeCapture,
                    onStop = onStopCapture,
                )
                Spacer(modifier = Modifier.height(10.dp))
                ModeSegmentedToggle(
                    mode = state.mode,
                    onModeSelected = onModeChange,
                )
            }
        }

        // DarkBot / Vertex Tool Floating Overlay & State Machine Center
        item {
            BotControlCenterPanel(
                config = state.botConfig,
                telemetry = state.botTelemetry,
                hasOverlayPermission = state.hasOverlayPermission,
                isFullAutoLive = state.status == CaptureStatus.CAPTURING &&
                    state.interactionTelemetry.status == com.example.interaction.InteractionStatus.ARMED &&
                    state.botConfig.botEnabled &&
                    state.botConfig.hasAnyActiveModule(),
                onStartFullAuto = onStartFullAuto,
                onOpenFeaturePicker = onOpenFeaturePicker,
                onToggleOverlay = onToggleFloatingOverlay,
                onOpenCalibration = onOpenCalibration,
                onUpdateConfig = onUpdateBotConfig,
                aiConfig = state.aiConfig,
                aiTelemetry = state.aiTelemetry,
                aiHardware = state.aiHardwareProfile,
                onUpdateAiConfig = onUpdateAiConfig,
                onResetEarnings = onResetEarnings,
                onClearLearnedPortals = onClearLearnedPortals,
                learnedBoxes = state.learnedBoxes,
                onPickScreenshotForTeach = onPickScreenshot,
                onClearLearnedBoxes = onClearLearnedBoxes,
                onStartBoxCollectorOnly = onStartBoxCollectorOnly,
            )
        }

        // Dedicated AccessibilityService Gesture Interaction Controls + Emergency Stop
        item {
            InteractionControlPanel(
                telemetry = state.interactionTelemetry,
                isCaptureLive = state.status == CaptureStatus.CAPTURING,
                isNpcOcrMode = state.npcOcrConfig.targetingMode == TargetingMode.NPC_OCR,
                activeNpcCount = state.npcTargets.count { it.enabled },
                onStart = onStartInteraction,
                onPause = onPauseInteraction,
                onStop = onStopInteraction,
                onEmergencyStop = onEmergencyStop,
                onClearEmergencyStop = onClearEmergencyStop,
                onOpenAccessibilitySettings = onOpenAccessibilitySettings,
            )
        }

        // Live Autonomous Multi-Class Viewport
        item {
            LiveAnalysisViewport(
                bitmap = state.previewBitmap,
                maskBitmap = state.maskPreviewBitmap,
                orientationLabel = state.displayOrientation,
                snapshot = state.snapshot,
                config = state.config,
                status = state.status,
                npcOcrSnapshot = state.npcOcrSnapshot,
                npcOcrConfig = state.npcOcrConfig,
                botConfig = state.botConfig,
                visualEnemyHit = state.botTelemetry.visualEnemyHit,
                bonusBoxHit = state.botTelemetry.bonusBoxHit,
                detectedPortals = state.botTelemetry.detectedPortals,
                currentMapName = state.botTelemetry.currentMapName ?: state.npcOcrSnapshot.currentMapName,
                radiationDanger = state.aiTelemetry.radiationDangerActive,
                onTapNormalized = onPreviewTap,
            )
        }

        // Live Toolbar (Optional Screenshot Calibration + Mask + Overlay + Launch)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = onPickScreenshot,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("analyze_screenshot_button"),
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.primary,
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ImageSearch,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Calibrate Image (Optional)",
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                IconButton(
                    onClick = onToggleMask,
                    modifier = Modifier.testTag("toggle_mask_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Contrast,
                        contentDescription = stringResource(R.string.cd_toggle_mask),
                        tint = if (state.config.showDetectionMask) MaterialTheme.colorScheme.primary else tactical.textMuted,
                    )
                }

                IconButton(
                    onClick = onToggleOverlay,
                    modifier = Modifier.testTag("toggle_overlay_button"),
                ) {
                    Icon(
                        imageVector = if (state.config.showBoundingBoxes) Icons.Rounded.Layers else Icons.Rounded.LayersClear,
                        contentDescription = stringResource(R.string.cd_toggle_overlay),
                        tint = if (state.config.showBoundingBoxes) MaterialTheme.colorScheme.primary else tactical.textMuted,
                    )
                }

                if (state.previewBitmap != null && state.status != CaptureStatus.CAPTURING) {
                    IconButton(
                        onClick = onClearFrame,
                        modifier = Modifier.testTag("clear_frame_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = stringResource(R.string.action_clear_frame),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (state.targetGameStatus.canLaunch) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onLaunchGame,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("hud_launch_game_button"),
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, tactical.active.copy(alpha = 0.55f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = tactical.active),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RocketLaunch,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.action_launch_game),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    )
                }
            }
        }

        // Active Target Lock Readout
        item {
            LockedTargetCard(
                lockedTarget = state.snapshot.lockedTarget,
                mode = state.mode,
                trackCount = state.snapshot.trackedObjects.size,
                hasAutoShip = state.snapshot.detectedShipAnchorX != null,
                npcOcrSnapshot = state.npcOcrSnapshot,
                npcOcrConfig = state.npcOcrConfig,
                activeNpcCount = state.npcTargets.count { it.enabled },
                onClearPin = onClearTargetPin,
                onInspectTargets = onInspectTargets,
            )
        }

        // Per-Class Live Scene Breakdown
        item {
            Text(
                text = "SCENE CLASSES • ENGINE: ${state.stats.engineType.label}",
                style = MaterialTheme.typography.labelSmall,
                color = tactical.textMuted,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TelemetryMetricTile(
                    label = "Ship",
                    value = (activeCounts[GameObjectClass.PLAYER_SHIP] ?: 0).toString(),
                    accent = tactical.playerShip,
                    modifier = Modifier.weight(1f),
                )
                TelemetryMetricTile(
                    label = "White",
                    value = (activeCounts[GameObjectClass.WHITE_SPHERE] ?: 0).toString(),
                    accent = tactical.sphereWhite,
                    modifier = Modifier.weight(1f),
                )
                TelemetryMetricTile(
                    label = "Gray",
                    value = (activeCounts[GameObjectClass.GRAY_SPHERE] ?: 0).toString(),
                    accent = tactical.sphereGray,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TelemetryMetricTile(
                    label = "Enemies",
                    value = (activeCounts[GameObjectClass.ENEMY] ?: 0).toString(),
                    accent = tactical.enemy,
                    modifier = Modifier.weight(1f),
                )
                TelemetryMetricTile(
                    label = "Obstacles",
                    value = (activeCounts[GameObjectClass.OBSTACLE] ?: 0).toString(),
                    accent = tactical.obstacle,
                    modifier = Modifier.weight(1f),
                )
                TelemetryMetricTile(
                    label = "HUD / UI",
                    value = (activeCounts[GameObjectClass.UI_ELEMENT] ?: 0).toString(),
                    accent = tactical.uiElement,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // Performance & Learning Memory Strip
        item {
            Text(
                text = "PIPELINE TELEMETRY",
                style = MaterialTheme.typography.labelSmall,
                color = tactical.textMuted,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TelemetryMetricTile(
                    label = "FPS",
                    value = if (state.stats.currentFps > 0f) String.format(Locale.US, "%.1f", state.stats.currentFps) else "—",
                    accent = if (state.stats.currentFps > 0f) tactical.active else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TelemetryMetricTile(
                    label = "Latency",
                    value = if (state.stats.lastProcessingMs > 0f) String.format(Locale.US, "%.0f ms", state.stats.lastProcessingMs) else "—",
                    accent = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                TelemetryMetricTile(
                    label = "Learned",
                    value = state.stats.learnedPrototypeCount.toString(),
                    accent = if (state.stats.learnedPrototypeCount > 0) tactical.active else tactical.textMuted,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        item {
            Text(
                text = "Tip: Tap any detected box in the preview to correct its class (Ship, Sphere, Enemy, Obstacle, HUD) or ignore noise. Your corrections train recognition live on device.",
                style = MaterialTheme.typography.bodySmall,
                color = tactical.textMuted,
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
            )
        }
    }
}

@Composable
private fun LockedTargetCard(
    lockedTarget: TargetLock?,
    mode: AssistantMode,
    trackCount: Int,
    hasAutoShip: Boolean,
    npcOcrSnapshot: NpcOcrSnapshot,
    npcOcrConfig: NpcOcrConfig,
    activeNpcCount: Int,
    onClearPin: () -> Unit,
    onInspectTargets: () -> Unit,
) {
    val tactical = LocalTacticalColors.current
    val isNpcMode = npcOcrConfig.targetingMode == TargetingMode.NPC_OCR
    val npcMatch = npcOcrSnapshot.primaryTarget
    val hasActiveLock = if (isNpcMode) npcMatch != null else lockedTarget != null

    TacticalPanel(
        borderColor = if (hasActiveLock) tactical.active.copy(alpha = 0.6f) else tactical.panelBorder,
        contentPadding = PaddingValues(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.GpsFixed,
                    contentDescription = null,
                    tint = if (hasActiveLock) tactical.active else tactical.textMuted,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = when {
                        isNpcMode && npcMatch != null -> "NPC KİLİTLENDİ (OCR TAP)"
                        isNpcMode && activeNpcCount == 0 -> "NPC HEDEFİ EKLENMEDİ"
                        isNpcMode -> "NPC OCR TARAMA AKTİF"
                        lockedTarget?.isManualPin == true -> "MANUAL TARGET PIN"
                        lockedTarget != null && lockedTarget.usedAutoShipAnchor -> "LOCKED (AUTO SHIP)"
                        lockedTarget != null -> "ASSISTED TARGET LOCK"
                        mode == AssistantMode.MANUAL -> "MANUAL MODE — PASSIVE"
                        else -> "NO COLLECTIBLE LOCKED"
                    },
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (hasActiveLock) tactical.active else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (lockedTarget?.isManualPin == true) {
                IconButton(
                    onClick = onClearPin,
                    modifier = Modifier.testTag("clear_target_pin_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.cd_clear_selection),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            } else if (trackCount > 0) {
                OutlinedButton(
                    onClick = onInspectTargets,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("inspect_targets_button"),
                    shape = MaterialTheme.shapes.extraSmall,
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    border = BorderStroke(1.dp, tactical.panelBorder),
                ) {
                    Text(
                        text = "Inspect $trackCount",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (isNpcMode) {
            if (npcMatch != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${npcMatch.matchedTargetName}  (${npcMatch.recognizedText})",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = tactical.active,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = String.format(
                                Locale.US,
                                "Merkez (%.2f, %.2f) • Y-Offset %+d px • %.0f ms OCR",
                                npcMatch.centerX,
                                npcMatch.centerY,
                                npcOcrConfig.yOffsetPx,
                                npcOcrSnapshot.lastOcrMs,
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = if (npcMatch.editDistance == 0) "TAM" else "~${npcMatch.editDistance}",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = tactical.active,
                    )
                }
            } else {
                Text(
                    text = when {
                        activeNpcCount == 0 ->
                            "Targets sekmesinden en az bir NPC adı ekleyip aktif edin. Aksi halde OCR hiçbir yere tıklamaz."
                        npcOcrSnapshot.lastError != null ->
                            "OCR hatası: ${npcOcrSnapshot.lastError}"
                        npcOcrSnapshot.sampleTexts.isNotEmpty() ->
                            "Okunan ${npcOcrSnapshot.totalBlocksScanned} satır (eşleşme yok): ${npcOcrSnapshot.sampleTexts.joinToString(", ")}"
                        npcOcrSnapshot.timestampMs > 0L ->
                            "Son taramada ${npcOcrSnapshot.totalBlocksScanned} metin satırı bulundu (ROI içinde okunabilir metin yok)."
                        else ->
                            "Canlı yakalamayı başlatıp Space Aces oyununa geçin; ML Kit OCR aktif NPC adlarını otomatik tarar."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (npcOcrSnapshot.lastError != null) tactical.alert else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else if (lockedTarget != null) {
            val classTint = tactical.colorFor(lockedTarget.objectClass)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "${lockedTarget.label}  •  ${lockedTarget.objectClass.displayName}",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = classTint,
                    )
                    Text(
                        text = String.format(
                            Locale.US,
                            "Pos (%.2f, %.2f)  •  Δ (%.2f, %.2f)",
                            lockedTarget.targetX,
                            lockedTarget.targetY,
                            lockedTarget.deltaX,
                            lockedTarget.deltaY,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = TargetSelector.formatBearingLabel(lockedTarget.bearingDegrees),
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontFamily = MaterialTheme.typography.labelLarge.fontFamily,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = tactical.active,
                    )
                    Text(
                        text = "${(lockedTarget.confidence * 100).toInt()}% • dist ${String.format(Locale.US, "%.2f", lockedTarget.distanceNorm)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = tactical.textMuted,
                    )
                }
            }
        } else {
            Text(
                text = when {
                    hasAutoShip -> "Player ship detected; scanning autonomously for nearby gray or white collectible spheres."
                    mode == AssistantMode.MANUAL -> "Multi-class detection remains active. Tap any object in the viewport or Targets tab to label or pin it."
                    trackCount == 0 -> "Start live MediaProjection capture to recognize game objects autonomously without hardcoded coordinates."
                    else -> "Evaluating objects in view; label any misclassified sphere to improve live locking."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
