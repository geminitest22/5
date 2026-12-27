package com.example.ui.screens

import android.os.Build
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import com.example.R
import com.example.ai.AiConfig
import com.example.core.CaptureStatus
import com.example.core.CompatibilityState
import com.example.core.TargetGameProfile
import com.example.interaction.InteractionStatus
import com.example.ui.MainUiState
import com.example.ui.components.LiquidGlassAiBadge
import com.example.ui.components.LiquidGlassButton
import com.example.ui.components.LiquidGlassCapsule
import com.example.ui.components.LiquidGlassPanel
import com.example.ui.components.TacticalPanel
import com.example.ui.components.interactionStatusColor
import com.example.ui.theme.LocalTacticalColors

@Composable
fun SystemScreen(
    state: MainUiState,
    hasNotificationPermission: Boolean,
    onRequestNotificationPermission: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAppInfoSettings: () -> Unit,
    onRecheckGame: () -> Unit,
    onLaunchGame: () -> Unit,
    onUpdateAiConfig: ((AiConfig) -> AiConfig) -> Unit = {},
    onApplyAiTurbo: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val tactical = LocalTacticalColors.current

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Dimensity 9500 / On-Device Neural AI Hardware Profiler
        item {
            val hw = state.aiHardwareProfile
            val aiCfg = state.aiConfig
            val aiTel = state.aiTelemetry
            val accent = if (hw.isDimensity9500Class) tactical.auroraEmerald else tactical.auroraCyan
            LiquidGlassPanel(
                elevated = true,
                accentBorderColor = accent,
                contentPadding = PaddingValues(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = Icons.Rounded.Memory,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "DIMENSITY 9500 / AI DONANIM",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = accent,
                            )
                            Text(
                                text = hw.shortChipLabel,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    LiquidGlassAiBadge(hardware = hw, enabled = aiCfg.aiEnabled)
                }

                Spacer(modifier = Modifier.height(10.dp))
                InfoRow("Üretici / SoC", "${hw.socManufacturer} • ${hw.socModel}")
                InfoRow("Performans Sınıfı", hw.tier.label)
                InfoRow("İşlemci / Bellek", "${hw.cpuCores} çekirdek • ${String.format(java.util.Locale.US, "%.1f GB RAM", hw.totalRamGb)}")
                InfoRow("Mimari (ABI)", "${hw.primaryAbi}${if (hw.hasArm64Neon) " (NEON)" else ""}")
                InfoRow(
                    "Donanım Hızlandırma",
                    buildList {
                        if (hw.hasNnapiSupport) add("NNAPI")
                        if (hw.hasVulkanCompute) add("Vulkan")
                        if (hw.hasRenderEffectBlur) add("GPU Blur")
                    }.ifEmpty { listOf("CPU Fallback") }.joinToString(" • "),
                )
                InfoRow(
                    "Önerilen OCR / Analiz",
                    "${hw.tier.recommendedOcrIntervalMs} ms • ${hw.tier.recommendedVisionWidth}px • ${hw.tier.recommendedTargetFps} FPS",
                )
                InfoRow("Canlı AI Özeti", aiTel.summaryLine)

                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Liquid Glass GPU Bulanıklık",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = if (hw.hasRenderEffectBlur) "Android 12+ RenderEffect destekleniyor" else "Bu Android sürümünde hafif cam modu kullanılır",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = aiCfg.liquidGlassBlurEnabled,
                        onCheckedChange = { c -> onUpdateAiConfig { it.copy(liquidGlassBlurEnabled = c) } },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color(0xFF03141E),
                            checkedTrackColor = accent,
                        ),
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                LiquidGlassButton(
                    onClick = onApplyAiTurbo,
                    accentColor = accent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("apply_ai_turbo_button"),
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(
                        text = "${hw.tier.badge} AI Ayarlarını Uygula",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    )
                }
            }
        }

        // Permissions & Consent Status
        item {
            TacticalPanel(contentPadding = PaddingValues(14.dp)) {
                Text(
                    text = "PERMISSIONS & CONSENT",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.height(10.dp))

                PermissionRow(
                    icon = Icons.Rounded.Security,
                    title = "MediaProjection Screen Capture",
                    subtitle = when (state.status) {
                        CaptureStatus.CAPTURING -> "Active — explicit user consent granted for this session."
                        CaptureStatus.PAUSED -> "Paused — session still authorized until stopped."
                        else -> "Requested each time you tap Start (Android 10+ requirement)."
                    },
                    statusLabel = if (state.status == CaptureStatus.CAPTURING || state.status == CaptureStatus.PAUSED) "ACTIVE" else "ON DEMAND",
                    statusColor = if (state.status == CaptureStatus.CAPTURING) tactical.active else MaterialTheme.colorScheme.primary,
                )

                Spacer(modifier = Modifier.height(10.dp))

                PermissionRow(
                    icon = Icons.Rounded.NotificationsActive,
                    title = "Foreground Service Notifications",
                    subtitle = if (hasNotificationPermission) {
                        "Allowed — displays live Pause / Resume / Stop controls."
                    } else {
                        "Recommended on Android 13+ so capture status controls stay visible."
                    },
                    statusLabel = if (hasNotificationPermission) "GRANTED" else "OPTIONAL",
                    statusColor = if (hasNotificationPermission) tactical.active else tactical.paused,
                )

                Spacer(modifier = Modifier.height(10.dp))

                PermissionRow(
                    icon = Icons.Rounded.Shield,
                    title = "Yüzen Bot Paneli (Overlay)",
                    subtitle = if (state.hasOverlayPermission) {
                        "İzin verildi — Space Aces üzerinde kontrol barı, kalibrasyon ve dokunma ışığı gösterilir."
                    } else {
                        "DarkBot / Vertex tarzı oyun içi panel ve Minimap/Ateş kalibrasyonu için gerekli."
                    },
                    statusLabel = if (state.hasOverlayPermission) "İZİN VAR" else "GEREKLİ",
                    statusColor = if (state.hasOverlayPermission) tactical.active else tactical.alert,
                )

                if (!hasNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = onRequestNotificationPermission,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("grant_notifications_button"),
                        shape = MaterialTheme.shapes.small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                    ) {
                        Text(
                            text = stringResource(R.string.action_grant_notifications),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        )
                    }
                }
            }
        }

        // Live AccessibilityService Status & Xiaomi HyperOS Setup Guide
        item {
            val iTel = state.interactionTelemetry
            val statusColor = interactionStatusColor(iTel.status)
            TacticalPanel(
                borderColor = statusColor.copy(alpha = 0.55f),
                contentPadding = PaddingValues(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = statusColor,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "ACCESSIBILITY GESTURE SERVICE",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = statusColor,
                        )
                    }
                    Surface(
                        shape = MaterialTheme.shapes.extraSmall,
                        color = statusColor.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f)),
                    ) {
                        Text(
                            text = iTel.status.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColor,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                InfoRow("Enabled in Settings", if (iTel.enabledInSettings) "Yes" else "No")
                InfoRow("Service Connected", if (iTel.serviceConnected) "Connected" else "Disconnected")
                InfoRow("Window Text Reading", "Disabled (gesture-only)")
                InfoRow(
                    "Display Coord Space",
                    if (iTel.screenWidthPx > 0) "${iTel.screenWidthPx}×${iTel.screenHeightPx} px" else "Pending",
                )
                InfoRow(
                    "Gestures (Sent / Done / Cancel)",
                    "${iTel.dispatchedCount} / ${iTel.completedCount} / ${iTel.cancelledCount + iTel.rejectedCount}",
                )

                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onOpenAccessibilitySettings,
                        modifier = Modifier
                            .weight(1.2f)
                            .height(48.dp)
                            .testTag("system_open_accessibility_button"),
                        shape = MaterialTheme.shapes.small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                    ) {
                        Text(
                            text = "Accessibility",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        )
                    }
                    OutlinedButton(
                        onClick = onOpenAppInfoSettings,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("system_open_app_info_button"),
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, tactical.panelBorder),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                    ) {
                        Text(
                            text = "App Info",
                            style = MaterialTheme.typography.titleSmall,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "XIAOMI 17T PRO (HYPEROS) SETUP",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "1. For sideloaded APKs: tap App Info → top-right ⋮ menu → Allow restricted settings.\n" +
                        "2. Tap Accessibility → Downloaded apps → Space Aces Assistant Gesture Control → Enable.\n" +
                        "3. In App Info, enable Autostart and set Battery Saver to No restrictions.\n" +
                        "4. Open Recents and lock Space Aces Assistant so HyperOS does not kill it during play.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Note: Declaring BIND_ACCESSIBILITY_SERVICE makes this build ineligible for the Google Play Creator Program. Keep it strictly for personal device use.",
                    style = MaterialTheme.typography.bodySmall,
                    color = tactical.paused,
                )
            }
        }

        // Verified Space Aces v1.3.3 Target Game Profile (from uploaded manifest.json)
        item {
            val gs = state.targetGameStatus
            val compatColor = when (gs.compatibilityState) {
                CompatibilityState.MATCHED -> tactical.active
                CompatibilityState.VERSION_MISMATCH -> tactical.paused
                CompatibilityState.NOT_INSTALLED -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            val compatBadge = when (gs.compatibilityState) {
                CompatibilityState.MATCHED -> "MATCHED"
                CompatibilityState.VERSION_MISMATCH -> "MISMATCH"
                CompatibilityState.NOT_INSTALLED -> "NOT INSTALLED"
            }

            TacticalPanel(
                borderColor = compatColor.copy(alpha = 0.55f),
                contentPadding = PaddingValues(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.SportsEsports,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "TARGET GAME PROFILE",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Surface(
                        shape = MaterialTheme.shapes.extraSmall,
                        color = compatColor.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, compatColor.copy(alpha = 0.45f)),
                    ) {
                        Text(
                            text = compatBadge,
                            style = MaterialTheme.typography.labelSmall,
                            color = compatColor,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                InfoRow("Package", TargetGameProfile.PACKAGE_NAME)
                InfoRow("Target Version", "${TargetGameProfile.EXPECTED_VERSION_NAME} (code ${TargetGameProfile.EXPECTED_VERSION_CODE})")
                InfoRow(
                    "Installed Version",
                    if (gs.isInstalled) {
                        "${gs.installedVersionName ?: "?"} (code ${gs.installedVersionCode ?: "?"})"
                    } else "Not detected on device",
                )
                InfoRow(
                    "Architecture",
                    "${TargetGameProfile.REQUIRED_ABI} (${if (gs.deviceSupportsArm64) "Supported" else "Device: ${gs.devicePrimaryAbi}"})",
                )
                InfoRow(
                    "SDK Range",
                    "min API ${TargetGameProfile.MIN_SDK_VERSION} / target API ${TargetGameProfile.TARGET_SDK_VERSION}",
                )
                InfoRow("Bundle Size", "${TargetGameProfile.TOTAL_SIZE_MB_LABEL} (XAPK v${TargetGameProfile.XAPK_VERSION})")
                InfoRow("Splits", TargetGameProfile.SPLIT_CONFIGS.joinToString(", "))

                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Technical metadata only — this manifest contains no gameplay logic or object coordinates. Detection runs visually through MediaProjection.",
                    style = MaterialTheme.typography.bodySmall,
                    color = tactical.textMuted,
                )

                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = onRecheckGame,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("recheck_game_button"),
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, tactical.panelBorder),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.action_recheck_game),
                            style = MaterialTheme.typography.titleSmall,
                        )
                    }
                    Button(
                        onClick = onLaunchGame,
                        enabled = gs.canLaunch,
                        modifier = Modifier
                            .weight(1.3f)
                            .height(48.dp)
                            .testTag("system_launch_game_button"),
                        shape = MaterialTheme.shapes.small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tactical.active,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            disabledContentColor = tactical.textMuted,
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RocketLaunch,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.action_launch_game),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        )
                    }
                }
            }
        }

        // Device & Vision Pipeline Spec
        item {
            TacticalPanel(contentPadding = PaddingValues(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.PhoneAndroid,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "DEVICE & ENGINE TELEMETRY",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                InfoRow("Device Model", Build.MODEL.ifBlank { "Android Device" })
                InfoRow("Target Profile", "Xiaomi 17T Pro (Android 10+)")
                InfoRow("Android OS", "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                InfoRow("Vision Engine", state.stats.engineType.label)
                InfoRow("Classifier", "Heuristic + 12-D Online k-NN Learner")
                InfoRow("Learned Samples", "${state.stats.learnedPrototypeCount} labeled / ${state.stats.suppressedPrototypeCount} ignored")
                InfoRow("Tracker", "Multi-Class Velocity + IoU Association")
                InfoRow("Orientation Sync", state.displayOrientation)
                InfoRow(
                    "Capture Resolution",
                    if (state.stats.sourceWidth > 0) "${state.stats.sourceWidth}×${state.stats.sourceHeight} px" else "Not started",
                )
                InfoRow("Cloud Upload", "Disabled — 100% On-Device Processing")
            }
        }

        // Honest Implementation & Testing Status
        item {
            TacticalPanel(contentPadding = PaddingValues(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = tactical.active,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "MODULE & TESTING STATUS",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = tactical.active,
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                ChecklistItem("Autonomous live MediaProjection capture (separate module)")
                ChecklistItem("OpenCV 4.12 contours, HSV, Canny edges & absdiff motion")
                ChecklistItem("On-device tap-to-correct online learning + persistence")
                ChecklistItem("AccessibilityService dispatchGesture() module (separate from capture)")
                ChecklistItem("Live Space Aces v1.3.3 gesture accuracy: verify on Xiaomi 17T Pro")
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun PermissionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    statusLabel: String,
    statusColor: Color,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = statusColor,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(20.dp),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Surface(
                    shape = MaterialTheme.shapes.extraSmall,
                    color = statusColor.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, statusColor.copy(alpha = 0.4f)),
                ) {
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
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
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun ChecklistItem(text: String) {
    val tactical = LocalTacticalColors.current
    Row(
        modifier = Modifier.padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.CheckCircle,
            contentDescription = null,
            tint = tactical.active,
            modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
