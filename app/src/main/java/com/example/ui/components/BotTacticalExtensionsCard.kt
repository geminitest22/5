package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.bot.BotConfig
import com.example.bot.BotTelemetry
import com.example.bot.EarningsTelemetry
import com.example.bot.QuestQuotaType
import com.example.bot.SpaceAcesMapNavigator
import com.example.ui.theme.LocalTacticalColors
import java.util.Locale

@Composable
fun EarningsEfficiencyCard(
    earnings: EarningsTelemetry,
    onResetEarnings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tactical = LocalTacticalColors.current
    val mins = earnings.elapsedSec / 60L
    val secs = earnings.elapsedSec % 60L
    val durationTag = String.format(Locale.US, "%02d:%02d", mins, secs)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(
                Brush.horizontalGradient(
                    colors = listOf(
                        tactical.active.copy(alpha = 0.12f),
                        tactical.auroraCyan.copy(alpha = 0.08f),
                        Color.White.copy(alpha = 0.04f),
                    )
                )
            )
            .border(1.dp, tactical.active.copy(alpha = 0.30f), RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = Icons.Rounded.AccountBalanceWallet,
                    contentDescription = null,
                    tint = tactical.active,
                    modifier = Modifier.size(16.dp),
                )
                Column {
                    Text(
                        text = "SAATLİK KAZANÇ & VERİM",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = tactical.active,
                    )
                    Text(
                        text = "Süre $durationTag • ${earnings.killsCount} NPC • ${earnings.boxesCount} Kutu",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            IconButton(
                onClick = onResetEarnings,
                modifier = Modifier.testTag("reset_earnings_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Kazancı Sıfırla",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            EarningsTile(
                label = "XP",
                total = earnings.xpTotal,
                perHour = earnings.xpPerHour,
                accent = tactical.auroraCyan,
                modifier = Modifier.weight(1f),
            )
            EarningsTile(
                label = "Kredi",
                total = earnings.creditsTotal,
                perHour = earnings.creditsPerHour,
                accent = Color(0xFFFACC15),
                modifier = Modifier.weight(1f),
            )
            EarningsTile(
                label = "Darkonit",
                total = earnings.darkonitTotal,
                perHour = earnings.darkonitPerHour,
                accent = tactical.active,
                modifier = Modifier.weight(1f),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            TelemetryMetricTile(
                label = "Shard",
                value = formatCompact(earnings.shardsTotal),
                accent = tactical.auroraViolet,
                modifier = Modifier.weight(1f),
            )
            TelemetryMetricTile(
                label = "Palladium",
                value = formatCompact(earnings.palladiumTotal),
                accent = Color(0xFFFB923C),
                modifier = Modifier.weight(1f),
            )
            TelemetryMetricTile(
                label = "Uridium",
                value = formatCompact(earnings.uridiumTotal),
                accent = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun EarningsTile(
    label: String,
    total: Long,
    perHour: Long,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color.White.copy(alpha = 0.05f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.25f)),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            Text(
                text = formatCompact(total),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = accent,
                maxLines = 1,
            )
            Text(
                text = "${formatCompact(perHour)}/sa",
                style = MaterialTheme.typography.labelSmall,
                color = tacticalMutedOrWhite(),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun tacticalMutedOrWhite(): Color = MaterialTheme.colorScheme.onSurfaceVariant

@Composable
fun QuestQuotaAndCycleCard(
    config: BotConfig,
    telemetry: BotTelemetry,
    onUpdateConfig: ((BotConfig) -> BotConfig) -> Unit,
    onClearLearnedPortals: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tactical = LocalTacticalColors.current
    val nextMapOptions = remember(telemetry.currentMapName) {
        SpaceAcesMapNavigator.selectableMapDestinations(telemetry.currentMapName).filter { it.isNotEmpty() }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFFFB923C).copy(alpha = 0.11f),
                        tactical.auroraViolet.copy(alpha = 0.08f),
                        Color.White.copy(alpha = 0.04f),
                    )
                )
            )
            .border(1.dp, Color(0xFFFB923C).copy(alpha = 0.30f), RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Section 1: Quest / Quota -> Auto Map Transition
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Flag,
                    contentDescription = null,
                    tint = Color(0xFFFB923C),
                    modifier = Modifier.size(16.dp),
                )
                Column {
                    Text(
                        text = "GÖREV / KOTA HARİTA ZİNCİRİ",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = Color(0xFFFB923C),
                    )
                    Text(
                        text = telemetry.questProgressLabel
                            ?: "Hedef tamamlanınca otomatik diğer haritaya atlar",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            LiquidGlassToggleChip(
                label = if (config.questQuotaEnabled) "Aktif" else "Kapalı",
                selected = config.questQuotaEnabled,
                accentColor = Color(0xFFFB923C),
                modifier = Modifier.testTag("toggle_quest_quota"),
                onClick = { onUpdateConfig { it.copy(questQuotaEnabled = !it.questQuotaEnabled) } },
            )
        }

        if (config.questQuotaEnabled) {
            LinearProgressIndicator(
                progress = { telemetry.questProgressRatio.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape),
                color = Color(0xFFFB923C),
                trackColor = Color.White.copy(alpha = 0.14f),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                QuestQuotaType.entries.forEach { qType ->
                    LiquidGlassToggleChip(
                        label = qType.label,
                        selected = config.questQuotaType == qType,
                        accentColor = Color(0xFFFB923C),
                        onClick = { onUpdateConfig { it.copy(questQuotaType = qType) } },
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Kota: ${config.questQuotaTargetValue} ${config.questQuotaType.unit}",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val step = if (config.questQuotaType == QuestQuotaType.DURATION_MINUTES) 1 else 5
                    IconButton(
                        onClick = {
                            onUpdateConfig {
                                it.copy(questQuotaTargetValue = (it.questQuotaTargetValue - step).coerceIn(1, 5000))
                            }
                        },
                        modifier = Modifier.testTag("quest_target_minus"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Remove,
                            contentDescription = "Kotayı azalt",
                            tint = Color(0xFFFB923C),
                        )
                    }
                    IconButton(
                        onClick = {
                            onUpdateConfig {
                                it.copy(questQuotaTargetValue = (it.questQuotaTargetValue + step).coerceIn(1, 5000))
                            }
                        },
                        modifier = Modifier.testTag("quest_target_plus"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Kotayı artır",
                            tint = Color(0xFFFB923C),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                nextMapOptions.forEach { mapCode ->
                    LiquidGlassToggleChip(
                        label = "Sonra → $mapCode",
                        selected = config.questQuotaNextMap.equals(mapCode, ignoreCase = true),
                        accentColor = tactical.auroraCyan,
                        onClick = { onUpdateConfig { it.copy(questQuotaNextMap = mapCode) } },
                    )
                }
            }
        }

        // Section 2: Scheduled Work-Rest Session Cycle
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Schedule,
                    contentDescription = null,
                    tint = tactical.auroraViolet,
                    modifier = Modifier.size(16.dp),
                )
                Column {
                    Text(
                        text = "ÇALIŞ–DİNLEN DÖNGÜSÜ",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = tactical.auroraViolet,
                    )
                    Text(
                        text = telemetry.cycleStatusLabel
                            ?: "${config.workMinutes} dk çalış • ${config.restMinutes} dk güvenli mola",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            LiquidGlassToggleChip(
                label = if (config.workRestCycleEnabled) "Aktif" else "Kapalı",
                selected = config.workRestCycleEnabled,
                accentColor = tactical.auroraViolet,
                modifier = Modifier.testTag("toggle_work_rest_cycle"),
                onClick = { onUpdateConfig { it.copy(workRestCycleEnabled = !it.workRestCycleEnabled) } },
            )
        }

        if (config.workRestCycleEnabled) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Çalışma: ${config.workMinutes} dk",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Row {
                    IconButton(
                        onClick = {
                            onUpdateConfig { it.copy(workMinutes = (it.workMinutes - 5).coerceIn(5, 180)) }
                        },
                        modifier = Modifier.testTag("work_minutes_minus"),
                    ) {
                        Icon(Icons.Rounded.Remove, contentDescription = "Çalışma süresini azalt", tint = tactical.auroraViolet)
                    }
                    IconButton(
                        onClick = {
                            onUpdateConfig { it.copy(workMinutes = (it.workMinutes + 5).coerceIn(5, 180)) }
                        },
                        modifier = Modifier.testTag("work_minutes_plus"),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Çalışma süresini artır", tint = tactical.auroraViolet)
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Dinlenme: ${config.restMinutes} dk",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Row {
                    IconButton(
                        onClick = {
                            onUpdateConfig { it.copy(restMinutes = (it.restMinutes - 1).coerceIn(1, 60)) }
                        },
                        modifier = Modifier.testTag("rest_minutes_minus"),
                    ) {
                        Icon(Icons.Rounded.Remove, contentDescription = "Mola süresini azalt", tint = tactical.auroraCyan)
                    }
                    IconButton(
                        onClick = {
                            onUpdateConfig { it.copy(restMinutes = (it.restMinutes + 1).coerceIn(1, 60)) }
                        },
                        modifier = Modifier.testTag("rest_minutes_plus"),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Mola süresini artır", tint = tactical.auroraCyan)
                    }
                }
            }
        }

        // Section 3: Learned Portal Memory & Recovery Return Map Status
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Route,
                    contentDescription = null,
                    tint = tactical.auroraCyan,
                    modifier = Modifier.size(16.dp),
                )
                Column {
                    Text(
                        text = "ÖĞRENİLEN PORTAL HAFIZASI: ${telemetry.learnedPortalCount} Kapı",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = tactical.auroraCyan,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val returnInfo = telemetry.savedReturnMap?.let { "Dönüş Haritası: $it" }
                        ?: "Harita geçişleri otomatik minimap kapısına kaydedilir"
                    Text(
                        text = returnInfo,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (telemetry.learnedPortalCount > 0) {
                LiquidGlassOutlinedButton(
                    onClick = onClearLearnedPortals,
                    accentColor = tactical.alert,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("clear_learned_portals_button"),
                ) {
                    Text(
                        text = "Unut",
                        style = MaterialTheme.typography.labelSmall,
                        color = tactical.alert,
                    )
                }
            }
        }
    }
}

private fun formatCompact(value: Long): String = when {
    value >= 1_000_000L -> String.format(Locale.US, "%.1fM", value / 1_000_000.0)
    value >= 10_000L -> String.format(Locale.US, "%.1fK", value / 1_000.0)
    else -> value.toString()
}
