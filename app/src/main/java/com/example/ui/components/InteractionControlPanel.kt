package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.Emergency
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.interaction.InteractionStatus
import com.example.interaction.InteractionTelemetry
import com.example.ui.theme.LocalTacticalColors
import java.util.Locale

@Composable
fun InteractionControlPanel(
    telemetry: InteractionTelemetry,
    isCaptureLive: Boolean,
    isNpcOcrMode: Boolean = true,
    activeNpcCount: Int = 0,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onStop: () -> Unit,
    onEmergencyStop: () -> Unit,
    onClearEmergencyStop: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tactical = LocalTacticalColors.current
    val statusColor = interactionStatusColor(telemetry.status)

    LiquidGlassPanel(
        modifier = modifier,
        accentBorderColor = when (telemetry.status) {
            InteractionStatus.ARMED -> tactical.active
            InteractionStatus.EMERGENCY_STOPPED -> tactical.alert
            else -> null
        },
        contentPadding = PaddingValues(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = Icons.Rounded.AccessibilityNew,
                    contentDescription = null,
                    tint = statusColor,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isNpcOcrMode) "TAP INTERACTION (OCR)" else "GESTURE INTERACTION",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            LiquidGlassCapsule(
                accentColor = statusColor,
                contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp),
            ) {
                Text(
                    text = telemetry.status.label,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = statusColor,
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = when {
                telemetry.status == InteractionStatus.EMERGENCY_STOPPED ->
                    "Acil durdurma aktif — sıfırlanana kadar hiçbir dokunma gönderilmez."
                !telemetry.enabledInSettings ->
                    "Erişilebilirlik Servisi kapalı. Oyunda tıklama/kaydırma için Ayarlar'dan etkinleştirin."
                !telemetry.serviceConnected ->
                    "Ayarlarda açık, ancak Android henüz bağlamadı (HyperOS Pil / Otomatik Başlat kontrol edin)."
                telemetry.status == InteractionStatus.ARMED && isNpcOcrMode && activeNpcCount == 0 ->
                    "Hazır, ancak aktif NPC adı yok — Targets sekmesinden en az 1 NPC adı ekleyin."
                telemetry.status == InteractionStatus.ARMED && !isCaptureLive ->
                    "Kurulu (ARMED) — canlı ekran yakalama başladığında otomatik çalışacak."
                telemetry.status == InteractionStatus.ARMED && isNpcOcrMode ->
                    "Canlı & Kurulu — OCR ile eşleşen NPC'lere Y-Offset dokunma gönderiliyor."
                telemetry.status == InteractionStatus.ARMED ->
                    "Canlı & Kurulu — kilitlenen nesnelere kaydırma hareketi gönderiliyor."
                telemetry.status == InteractionStatus.PAUSED ->
                    "Duraklatıldı — sıfır dokunma/kaydırma gönderiliyor."
                else ->
                    "Bağlı ve hazır — Start'a bastığınızda otomatik kurulur veya buradan Başlat'a dokunun."
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (telemetry.status == InteractionStatus.EMERGENCY_STOPPED) {
                tactical.alert
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )

        if (telemetry.lastError != null && telemetry.status != InteractionStatus.EMERGENCY_STOPPED) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = telemetry.lastError,
                style = MaterialTheme.typography.bodySmall,
                color = tactical.alert,
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (!telemetry.serviceConnected) {
            LiquidGlassButton(
                onClick = onOpenAccessibilitySettings,
                accentColor = MaterialTheme.colorScheme.primary,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("open_accessibility_settings_hud_button"),
            ) {
                Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(
                    text = stringResource(R.string.action_open_accessibility_settings),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                )
            }
        } else if (telemetry.status == InteractionStatus.EMERGENCY_STOPPED) {
            LiquidGlassOutlinedButton(
                onClick = onClearEmergencyStop,
                accentColor = MaterialTheme.colorScheme.primary,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("reset_estop_button"),
            ) {
                Text(
                    text = "Reset Emergency Stop",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val isArmed = telemetry.status == InteractionStatus.ARMED
                LiquidGlassButton(
                    onClick = if (isArmed) onPause else onStart,
                    accentColor = if (isArmed) tactical.paused else tactical.active,
                    contentColor = Color(0xFF03141E),
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    modifier = Modifier
                        .weight(1.2f)
                        .height(48.dp)
                        .testTag("interaction_start_pause_button"),
                ) {
                    Icon(
                        imageVector = if (isArmed) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = if (isArmed) "Pause" else "Start",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    )
                }

                LiquidGlassOutlinedButton(
                    onClick = onStop,
                    enabled = telemetry.status == InteractionStatus.ARMED || telemetry.status == InteractionStatus.PAUSED,
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("interaction_stop_button"),
                ) {
                    Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(text = "Stop", style = MaterialTheme.typography.titleSmall)
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        LiquidGlassButton(
            onClick = onEmergencyStop,
            accentColor = tactical.alert,
            contentColor = Color.White,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("emergency_stop_button"),
        ) {
            Icon(
                imageVector = Icons.Rounded.Emergency,
                contentDescription = "Emergency stop gesture control and pause capture",
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = stringResource(R.string.action_emergency_stop),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            TelemetryMetricTile(
                label = "Sent",
                value = telemetry.dispatchedCount.toString(),
                accent = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
            )
            TelemetryMetricTile(
                label = "Done",
                value = telemetry.completedCount.toString(),
                accent = tactical.active,
                modifier = Modifier.weight(1f),
            )
            TelemetryMetricTile(
                label = "Cancel",
                value = (telemetry.cancelledCount + telemetry.rejectedCount).toString(),
                accent = if (telemetry.cancelledCount + telemetry.rejectedCount > 0) tactical.alert else tactical.textMuted,
                modifier = Modifier.weight(1f),
            )
        }

        val lastCmd = telemetry.lastCommand
        if (lastCmd != null) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = String.format(
                    Locale.US,
                    "Last: %s  •  (%.0f, %.0f) → (%.0f, %.0f) px  •  %dms  [%s]",
                    lastCmd.targetLabel,
                    lastCmd.startX,
                    lastCmd.startY,
                    lastCmd.endX,
                    lastCmd.endY,
                    lastCmd.durationMs,
                    telemetry.lastDispatchResult,
                ),
                style = MaterialTheme.typography.labelSmall,
                color = tactical.textMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun interactionStatusColor(status: InteractionStatus): Color {
    val tactical = LocalTacticalColors.current
    return when (status) {
        InteractionStatus.ARMED -> tactical.active
        InteractionStatus.ENABLED_IDLE -> MaterialTheme.colorScheme.primary
        InteractionStatus.PAUSED -> tactical.paused
        InteractionStatus.EMERGENCY_STOPPED, InteractionStatus.ERROR -> tactical.alert
        InteractionStatus.DISABLED -> tactical.textMuted
    }
}
