package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FilterCenterFocus
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.bot.BonusBoxKind
import com.example.core.CaptureStatus
import com.example.ui.CollectorUiState
import com.example.ui.components.BoxPreviewCanvas
import com.example.ui.components.MatteCard
import com.example.ui.components.CrateToggleTile
import com.example.ui.components.MetricCell
import com.example.ui.components.SectionLabel
import com.example.ui.components.StatusActionRow
import com.example.ui.theme.LocalCollectorColors

@Composable
fun ControlScreen(
    state: CollectorUiState,
    onStartCapture: () -> Unit,
    onPauseCapture: () -> Unit,
    onResumeCapture: () -> Unit,
    onStopCapture: () -> Unit,
    onToggleBonus: () -> Unit,
    onToggleGift: () -> Unit,
    onPickScreenshot: () -> Unit,
    onClearFrame: () -> Unit,
    onPreviewTap: (Float, Float) -> Unit,
    onLaunchGame: () -> Unit,
    onToggleOverlay: () -> Unit,
    onOpenCalibration: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onResetCounters: () -> Unit,
    onDismissMessage: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalCollectorColors.current
    val isCapturing = state.status == CaptureStatus.CAPTURING
    val isPaused = state.status == CaptureStatus.PAUSED
    val liveBonusCount = if (state.isPhotoLoaded) {
        state.detectedBoxes.count { it.kind == BonusBoxKind.BLUE_BONUS }
    } else if (state.lockedTarget?.kind == BonusBoxKind.BLUE_BONUS) 1 else 0
    val liveGiftCount = if (state.isPhotoLoaded) {
        state.detectedBoxes.count { it.kind == BonusBoxKind.GIFT_BOX }
    } else if (state.lockedTarget?.kind == BonusBoxKind.GIFT_BOX) 1 else 0
    val totalCollected = state.bonusCollectedCount + state.giftCollectedCount
    val anyBoxEnabled = state.botConfig.collectBonusEnabled || state.botConfig.collectGiftEnabled

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("control_screen"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Error banner
        item {
            AnimatedVisibility(visible = !state.lastError.isNullOrBlank()) {
                MatteCard(
                    containerColor = palette.dangerContainer,
                    borderColor = palette.danger.copy(alpha = 0.6f),
                    contentPadding = PaddingValues(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = palette.danger,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = state.lastError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = onDismissError) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Hatayı kapat",
                                tint = palette.danger,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }

        // Transient feedback message
        item {
            AnimatedVisibility(visible = !state.statusMessage.isNullOrBlank()) {
                MatteCard(
                    containerColor = palette.activeContainer,
                    borderColor = palette.active.copy(alpha = 0.5f),
                    contentPadding = PaddingValues(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = palette.active,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = state.statusMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = onDismissMessage) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Bildirimi kapat",
                                tint = palette.active,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }

        // Live counters strip
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MetricCell(
                    label = "Bonus",
                    value = state.bonusCollectedCount.toString(),
                    accent = palette.bonus,
                    modifier = Modifier.weight(1f),
                )
                MetricCell(
                    label = "Hediye",
                    value = state.giftCollectedCount.toString(),
                    accent = palette.gift,
                    modifier = Modifier.weight(1f),
                )
                MetricCell(
                    label = "Toplam",
                    value = totalCollected.toString(),
                    accent = palette.active,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // Primary Start / Pause / Stop Control Deck
        item {
            MatteCard(contentPadding = PaddingValues(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        isCapturing -> palette.active
                                        isPaused -> palette.patrol
                                        else -> palette.inkMuted
                                    }
                                ),
                        )
                        Text(
                            text = when {
                                isCapturing -> "${state.collectorPhase.label} • ${state.botTelemetry.statusReason}"
                                isPaused -> "Duraklatıldı"
                                !anyBoxEnabled -> "En az bir kutu türü seç"
                                else -> "Toplamaya hazır"
                            },
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(
                        onClick = onResetCounters,
                        modifier = Modifier.testTag("control_reset_counters"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Sayaçları sıfırla",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = {
                            when {
                                isCapturing -> onPauseCapture()
                                isPaused -> onResumeCapture()
                                else -> onStartCapture()
                            }
                        },
                        enabled = anyBoxEnabled || isCapturing,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = when {
                                isCapturing -> palette.patrol
                                else -> palette.active
                            },
                            contentColor = if (isCapturing) Color(0xFF1F1400) else Color(0xFF06160C),
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .testTag("control_primary_button"),
                    ) {
                        Icon(
                            imageVector = if (isCapturing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(21.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = when {
                                isCapturing -> "Duraklat"
                                isPaused -> "Devam Et"
                                else -> "Toplamayı Başlat"
                            },
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                        )
                    }

                    if (isCapturing || isPaused) {
                        Button(
                            onClick = onStopCapture,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.dangerContainer,
                                contentColor = palette.danger,
                            ),
                            border = BorderStroke(1.dp, palette.danger.copy(alpha = 0.5f)),
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            modifier = Modifier
                                .height(52.dp)
                                .testTag("control_stop_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Stop,
                                contentDescription = "Durdur",
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    QuickActionButton(
                        icon = Icons.Rounded.RocketLaunch,
                        label = "Oyunu Aç",
                        onClick = onLaunchGame,
                        testTag = "quick_launch_game",
                        modifier = Modifier.weight(1f),
                    )
                    QuickActionButton(
                        icon = Icons.Rounded.Layers,
                        label = if (state.botTelemetry.isOverlayRunning) "Bar Açık" else "Üst Bar",
                        accent = if (state.botTelemetry.isOverlayRunning) palette.active else null,
                        onClick = onToggleOverlay,
                        testTag = "quick_toggle_overlay",
                        modifier = Modifier.weight(1f),
                    )
                    QuickActionButton(
                        icon = Icons.Rounded.FilterCenterFocus,
                        label = "Kalibre",
                        onClick = onOpenCalibration,
                        testTag = "quick_open_calibration",
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // Crate selection (ONLY Bonus & Hediye!)
        item {
            SectionLabel(text = "Toplanacak Kutular")
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CrateToggleTile(
                    title = "Bonus Kutusu",
                    subtitle = "Mavi kapsül",
                    enabled = state.botConfig.collectBonusEnabled,
                    liveCount = liveBonusCount,
                    accent = palette.bonus,
                    accentContainer = palette.bonusContainer,
                    icon = Icons.Rounded.Inventory2,
                    testTag = "toggle_bonus_box",
                    onToggle = onToggleBonus,
                    modifier = Modifier.weight(1f),
                )
                CrateToggleTile(
                    title = "Hediye Kutusu",
                    subtitle = "Kırmızı kurdeleli",
                    enabled = state.botConfig.collectGiftEnabled,
                    liveCount = liveGiftCount,
                    accent = palette.gift,
                    accentContainer = palette.giftContainer,
                    icon = Icons.Rounded.CardGiftcard,
                    testTag = "toggle_gift_box",
                    onToggle = onToggleGift,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // Live / Screenshot Preview Viewport
        item {
            SectionLabel(
                text = "Önizleme & Test",
                trailing = when {
                    state.isPhotoLoaded && state.detectedBoxes.isNotEmpty() -> "${state.detectedBoxes.size} tespit"
                    !state.isPhotoLoaded && state.lockedTarget != null -> "KİLİTLİ: ${state.lockedTarget.kind.shortLabel}"
                    else -> null
                },
            )
            Spacer(modifier = Modifier.height(8.dp))
            BoxPreviewCanvas(
                bitmap = state.previewBitmap,
                detections = state.detectedBoxes,
                lockedTarget = state.lockedTarget,
                isPhotoLoaded = state.isPhotoLoaded,
                isCapturing = isCapturing,
                onTapNormalized = onPreviewTap,
                onEmptyClick = onPickScreenshot,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onPickScreenshot,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, palette.borderStrong),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("pick_screenshot_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AddPhotoAlternate,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Görsel Seç",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                if (state.previewBitmap != null) {
                    OutlinedButton(
                        onClick = onClearFrame,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, palette.borderStrong),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("clear_preview_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteSweep,
                            contentDescription = "Önizlemeyi temizle",
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Temizle",
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }

        // Setup reminder card (shown only when Accessibility or Overlay is missing)
        if (!state.interactionTelemetry.serviceConnected || !state.hasOverlayPermission) {
            item {
                SectionLabel(text = "Hızlı Kurulum")
                Spacer(modifier = Modifier.height(8.dp))
                MatteCard(
                    borderColor = palette.patrol.copy(alpha = 0.45f),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                ) {
                    if (!state.interactionTelemetry.serviceConnected) {
                        StatusActionRow(
                            title = "Erişilebilirlik İzni",
                            subtitle = "Joystick ve TOPLA dokunuşları için gerekli.",
                            ready = false,
                            actionLabel = "Aç",
                            onAction = onOpenAccessibilitySettings,
                            testTag = "setup_accessibility_row",
                        )
                    }
                    if (!state.hasOverlayPermission) {
                        StatusActionRow(
                            title = "Üstte Gösterme İzni",
                            subtitle = "Oyun üzerinde kontrol barı ve kalibrasyon için.",
                            ready = false,
                            actionLabel = "Aç",
                            onAction = onToggleOverlay,
                            testTag = "setup_overlay_row",
                        )
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(8.dp)) }
    }
}

@Composable
private fun QuickActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
    accent: Color? = null,
) {
    val palette = LocalCollectorColors.current
    val fg = accent ?: MaterialTheme.colorScheme.onSurface
    Surface(
        modifier = modifier
            .height(48.dp)
            .testTag(testTag),
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = palette.surfaceElevated,
        border = BorderStroke(1.dp, accent?.copy(alpha = 0.55f) ?: palette.border),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 8.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = fg,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
