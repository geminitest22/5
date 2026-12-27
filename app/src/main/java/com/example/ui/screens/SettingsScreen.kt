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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FilterCenterFocus
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.CollectorUiState
import com.example.ui.components.MatteCard
import com.example.ui.components.SectionLabel
import com.example.ui.components.StatusActionRow
import com.example.ui.theme.LocalCollectorColors
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    state: CollectorUiState,
    hasNotificationPermission: Boolean,
    onRequestNotificationPermission: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenAppInfoSettings: () -> Unit,
    onLaunchGame: () -> Unit,
    onRecheckAll: () -> Unit,
    onOpenCalibration: () -> Unit,
    onResetCalibration: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalCollectorColors.current
    val cfg = state.botConfig

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("settings_screen"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Permissions & Game status
        item {
            SectionLabel(text = "İzinler & Sistem")
            Spacer(modifier = Modifier.height(8.dp))
            MatteCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) {
                StatusActionRow(
                    title = "Erişilebilirlik Servisi",
                    subtitle = if (state.interactionTelemetry.serviceConnected) "Bağlı — dokunuşlar hazır" else "Kapalı — ayarlardan etkinleştir",
                    ready = state.interactionTelemetry.serviceConnected,
                    actionLabel = if (state.interactionTelemetry.serviceConnected) "Tamam" else "Aç",
                    onAction = onOpenAccessibilitySettings,
                    testTag = "settings_accessibility_row",
                )
                HorizontalDivider(color = palette.border)
                StatusActionRow(
                    title = "Üstte Gösterme",
                    subtitle = if (state.hasOverlayPermission) "İzin verildi — kontrol barı hazır" else "Kalibrasyon ve mini bar için gerekli",
                    ready = state.hasOverlayPermission,
                    actionLabel = if (state.hasOverlayPermission) "Tamam" else "Aç",
                    onAction = onOpenOverlaySettings,
                    testTag = "settings_overlay_row",
                )
                HorizontalDivider(color = palette.border)
                StatusActionRow(
                    title = "Bildirim İzni",
                    subtitle = if (hasNotificationPermission) "Açık — canlı durum bildirimi" else "Arka plan kontrolü için önerilir",
                    ready = hasNotificationPermission,
                    actionLabel = if (hasNotificationPermission) "Tamam" else "İzin Ver",
                    onAction = onRequestNotificationPermission,
                    testTag = "settings_notification_row",
                )
                HorizontalDivider(color = palette.border)
                StatusActionRow(
                    title = "Space Aces Oyunu",
                    subtitle = if (state.targetGameStatus.isInstalled) {
                        "Kurulu (${state.targetGameStatus.installedVersionName ?: "sürüm bilinmiyor"})"
                    } else {
                        "Cihazda bulunamadı"
                    },
                    ready = state.targetGameStatus.isInstalled,
                    actionLabel = if (state.targetGameStatus.canLaunch) "Aç" else "Kontrol",
                    onAction = {
                        if (state.targetGameStatus.canLaunch) onLaunchGame() else onRecheckAll()
                    },
                    testTag = "settings_game_row",
                )
                HorizontalDivider(color = palette.border)
                StatusActionRow(
                    title = "Pil & Arka Plan",
                    subtitle = "Kısıtlama olmadan çalışması için uygulama bilgileri.",
                    ready = true,
                    actionLabel = "Ayar",
                    onAction = onOpenAppInfoSettings,
                    testTag = "settings_battery_row",
                )
            }
        }

        // Calibration coordinates card
        item {
            SectionLabel(text = "Ekran Kalibrasyonu")
            Spacer(modifier = Modifier.height(8.dp))
            MatteCard(contentPadding = PaddingValues(14.dp)) {
                CoordRow(
                    label = "Sol Joystick",
                    value = "%${(cfg.joystickX * 100).roundToInt()}, %${(cfg.joystickY * 100).roundToInt()}",
                    accent = palette.bonus,
                )
                HorizontalDivider(color = palette.border, modifier = Modifier.padding(vertical = 8.dp))
                CoordRow(
                    label = "TOPLA Tuşu",
                    value = "%${(cfg.collectButtonX * 100).roundToInt()}, %${(cfg.collectButtonY * 100).roundToInt()}",
                    accent = palette.active,
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onOpenCalibration,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.bonus,
                            contentColor = Color.White,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("settings_calibrate_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FilterCenterFocus,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Kalibre Et",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        )
                    }
                    OutlinedButton(
                        onClick = onResetCalibration,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, palette.borderStrong),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("settings_reset_calibration"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RestartAlt,
                            contentDescription = "Varsayılana sıfırla",
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Sıfırla",
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }

        // Local privacy note
        item {
            SectionLabel(text = "Çalışma Şekli")
            Spacer(modifier = Modifier.height(8.dp))
            MatteCard(contentPadding = PaddingValues(14.dp)) {
                Text(
                    text = "Yalnızca Bonus ve Hediye Kutusu",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Harita ve konum okuma kaldırıldı. Yalnızca Bonus kapsülü ve kırmızı kurdeleli Hediye kutusu çoklu HSV, şekil ve 3 kare kararlılık doğrulamasıyla algılanır; tek tek kilitlenerek toplanır.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item { Spacer(modifier = Modifier.height(8.dp)) }
    }
}

@Composable
private fun CoordRow(
    label: String,
    value: String,
    accent: Color,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = "tnum",
            ),
            color = accent,
        )
    }
}
