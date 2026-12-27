package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.bot.BotConfig
import com.example.bot.LearnedBoxPrototype
import com.example.ui.CollectorUiState
import com.example.ui.components.BoxPreviewCanvas
import com.example.ui.components.MatteCard
import com.example.ui.components.SectionLabel
import com.example.ui.theme.LocalCollectorColors
import kotlin.math.roundToInt

@Composable
fun TeachScreen(
    state: CollectorUiState,
    onPickScreenshot: () -> Unit,
    onPreviewTap: (Float, Float) -> Unit,
    onDeleteLearnedBox: (Long) -> Unit,
    onClearAllLearnedBoxes: () -> Unit,
    onUpdateBotConfig: ((BotConfig) -> BotConfig) -> Unit,
    onUpdateAutoLaunchGame: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalCollectorColors.current

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("teach_screen"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Teaching guide + Screenshot picker
        item {
            SectionLabel(text = "Ekran Görüntüsünden Öğret")
            Spacer(modifier = Modifier.height(8.dp))
            MatteCard(contentPadding = PaddingValues(14.dp)) {
                Text(
                    text = "Kutu imzası öğretmek için ekran görüntüsü yükle, ardından Bonus veya Hediye kutusunun tam üzerine dokun.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(10.dp))
                if (state.previewBitmap != null) {
                    BoxPreviewCanvas(
                        bitmap = state.previewBitmap,
                        detections = state.detectedBoxes,
                        lockedTarget = state.lockedTarget,
                        isPhotoLoaded = state.isPhotoLoaded,
                        isCapturing = false,
                        onTapNormalized = onPreviewTap,
                        onEmptyClick = onPickScreenshot,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                }
                Button(
                    onClick = onPickScreenshot,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.bonus,
                        contentColor = Color.White,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("teach_pick_screenshot"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AddPhotoAlternate,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (state.previewBitmap != null) "Başka Görsel Seç" else "Ekran Görüntüsü Seç",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    )
                }
            }
        }

        // Learned prototypes header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionLabel(
                    text = "Öğretilen İmzalar (${state.learnedBoxes.size})",
                    modifier = Modifier.weight(1f),
                )
                if (state.learnedBoxes.isNotEmpty()) {
                    TextButton(
                        onClick = onClearAllLearnedBoxes,
                        modifier = Modifier.testTag("teach_clear_all"),
                    ) {
                        Text(
                            text = "Tümünü Sil",
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.danger,
                        )
                    }
                }
            }
        }

        if (state.learnedBoxes.isEmpty()) {
            item {
                MatteCard(contentPadding = PaddingValues(18.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.surfaceElevated)
                                .border(1.dp, palette.border, RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.School,
                                contentDescription = null,
                                tint = palette.bonus,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Hazır kalibrasyon aktif",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "Bonus (mavi kapsül) ve Hediye (kırmızı kurdeleli küp) kutuları zaten tanımlı. Ek örnek ekleyerek doğruluğu artırabilirsin.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        } else {
            items(state.learnedBoxes, key = { it.id }) { proto ->
                LearnedBoxRow(
                    proto = proto,
                    onDelete = { onDeleteLearnedBox(proto.id) },
                )
            }
        }

        // Collection behavior settings
        item {
            Spacer(modifier = Modifier.height(2.dp))
            SectionLabel(text = "Toplama Davranışı")
            Spacer(modifier = Modifier.height(8.dp))
            MatteCard(contentPadding = PaddingValues(14.dp)) {
                BehaviorSwitchRow(
                    title = "Kör Devriye (Joystick)",
                    subtitle = "Kutu görünmezken harita veya konum kullanmadan joystick ile çevreyi tara.",
                    checked = state.botConfig.patrolEnabled,
                    onCheckedChange = { enabled -> onUpdateBotConfig { it.copy(patrolEnabled = enabled) } },
                    testTag = "switch_patrol",
                )
                HorizontalDivider(color = palette.border, modifier = Modifier.padding(vertical = 8.dp))
                BehaviorSwitchRow(
                    title = "TOPLA Tuşu Kullan",
                    subtitle = "Kutuya yaklaşınca kalibre edilen TOPLA düğmesine bas.",
                    checked = state.botConfig.useCollectButton,
                    onCheckedChange = { enabled -> onUpdateBotConfig { it.copy(useCollectButton = enabled) } },
                    testTag = "switch_collect_button",
                )
                HorizontalDivider(color = palette.border, modifier = Modifier.padding(vertical = 8.dp))
                BehaviorSwitchRow(
                    title = "Dokunma Göstergesi",
                    subtitle = "Oyun ekranında dokunulan yeri kısa süreli göster.",
                    checked = state.botConfig.showTapFlash,
                    onCheckedChange = { enabled -> onUpdateBotConfig { it.copy(showTapFlash = enabled) } },
                    testTag = "switch_tap_flash",
                )
                HorizontalDivider(color = palette.border, modifier = Modifier.padding(vertical = 8.dp))
                BehaviorSwitchRow(
                    title = "Başlatınca Oyunu Aç",
                    subtitle = "Toplama başlayınca otomatik Space Aces'e geç.",
                    checked = state.visionConfig.autoLaunchGameOnStart,
                    onCheckedChange = onUpdateAutoLaunchGame,
                    testTag = "switch_auto_launch",
                )
                HorizontalDivider(color = palette.border, modifier = Modifier.padding(vertical = 10.dp))

                SliderSettingRow(
                    label = "Kutu Bekleme Süresi",
                    valueText = "${(state.botConfig.boxCollectHoldMs / 1000f * 10).roundToInt() / 10f} sn",
                    value = state.botConfig.boxCollectHoldMs.toFloat(),
                    range = 1800f..6500f,
                    onValueChange = { v -> onUpdateBotConfig { it.copy(boxCollectHoldMs = v.roundToInt()) } },
                    accent = palette.bonus,
                )
                Spacer(modifier = Modifier.height(6.dp))
                SliderSettingRow(
                    label = "Dokunma Aralığı",
                    valueText = "${state.botConfig.minTapCooldownMs} ms",
                    value = state.botConfig.minTapCooldownMs.toFloat(),
                    range = 180f..700f,
                    onValueChange = { v -> onUpdateBotConfig { it.copy(minTapCooldownMs = v.roundToInt()) } },
                    accent = palette.active,
                )
            }
        }

        item { Spacer(modifier = Modifier.height(8.dp)) }
    }
}

@Composable
private fun LearnedBoxRow(
    proto: LearnedBoxPrototype,
    onDelete: () -> Unit,
) {
    val palette = LocalCollectorColors.current
    val (label, badgeColor) = when {
        proto.isNegativeSuppression -> "Yoksayıldı" to palette.danger
        proto.kind == BonusBoxKind.GIFT_BOX -> "Hediye Kutusu" to palette.gift
        else -> "Bonus Kutusu" to palette.bonus
    }
    val swatch = Color(proto.meanR, proto.meanG, proto.meanB)

    MatteCard(
        borderColor = badgeColor.copy(alpha = 0.35f),
        contentPadding = PaddingValues(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(swatch)
                    .border(1.dp, palette.borderStrong, RoundedCornerShape(8.dp)),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(badgeColor),
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = "RGB(${proto.meanR}, ${proto.meanG}, ${proto.meanB}) • Ton ${proto.centerHueDeg.roundToInt()}°",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "İmzayı sil",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun BehaviorSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    val palette = LocalCollectorColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = palette.active,
                uncheckedThumbColor = palette.inkMuted,
                uncheckedTrackColor = palette.surfaceElevated,
                uncheckedBorderColor = palette.borderStrong,
            ),
        )
    }
}

@Composable
private fun SliderSettingRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    accent: Color,
) {
    val palette = LocalCollectorColors.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = accent,
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = palette.surfaceElevated,
            ),
        )
    }
}
