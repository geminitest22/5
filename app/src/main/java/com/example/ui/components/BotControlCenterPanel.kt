package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ai.AiConfig
import com.example.ai.AiHardwareProfile
import com.example.ai.AiTelemetry
import com.example.bot.BotConfig
import com.example.bot.BotState
import com.example.bot.BotTelemetry
import com.example.bot.PortalSource
import com.example.bot.SpaceAcesLaserAmmo
import com.example.ui.theme.LocalTacticalColors
import java.util.Locale
import kotlin.math.roundToInt

import androidx.compose.material.icons.rounded.Tune
import com.example.bot.BonusBoxKind
import com.example.bot.LearnedBoxPrototype
import com.example.bot.SpaceAcesMapNavigator

@Composable
fun BotControlCenterPanel(
    config: BotConfig,
    telemetry: BotTelemetry,
    hasOverlayPermission: Boolean,
    onToggleOverlay: () -> Unit,
    onOpenCalibration: () -> Unit,
    onUpdateConfig: ((BotConfig) -> BotConfig) -> Unit,
    isFullAutoLive: Boolean = false,
    onStartFullAuto: () -> Unit = {},
    onOpenFeaturePicker: () -> Unit = {},
    aiConfig: AiConfig = AiConfig.userSelectableInitial(),
    aiTelemetry: AiTelemetry = AiTelemetry(),
    aiHardware: AiHardwareProfile = AiHardwareProfile(),
    onUpdateAiConfig: ((AiConfig) -> AiConfig) -> Unit = {},
    onResetEarnings: () -> Unit = {},
    onClearLearnedPortals: () -> Unit = {},
    learnedBoxes: List<LearnedBoxPrototype> = emptyList(),
    onPickScreenshotForTeach: () -> Unit = {},
    onClearLearnedBoxes: () -> Unit = {},
    onStartBoxCollectorOnly: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val tactical = LocalTacticalColors.current
    var showSafetySettings by remember { mutableStateOf(false) }
    var showAiDetails by remember { mutableStateOf(true) }

    val stateColor = when (telemetry.state) {
        BotState.RESPAWNING -> Color(0xFFFDE047)
        BotState.FLEEING -> Color(0xFFFB923C)
        BotState.ATTACKING -> tactical.alert
        BotState.LOCKING -> tactical.active
        BotState.COLLECTING -> tactical.paused
        BotState.TRAVELING -> tactical.auroraCyan
        BotState.PATROL -> MaterialTheme.colorScheme.primary
        BotState.STOPPED -> tactical.alert.copy(alpha = 0.78f)
        else -> tactical.textMuted
    }

    LiquidGlassPanel(
        modifier = modifier,
        elevated = true,
        accentBorderColor = when {
            aiTelemetry.radiationDangerActive -> tactical.alert
            telemetry.isOverlayRunning -> tactical.active
            else -> MaterialTheme.colorScheme.primary
        },
        contentPadding = PaddingValues(16.dp),
    ) {
        // Header row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(stateColor.copy(alpha = 0.18f))
                        .border(1.dp, stateColor.copy(alpha = 0.55f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SmartToy,
                        contentDescription = null,
                        tint = stateColor,
                        modifier = Modifier.size(19.dp),
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "SPACE ACES OTOPİLOT",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = telemetry.statusReason,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            LiquidGlassCapsule(
                accentColor = stateColor,
                contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(stateColor),
                )
                Text(
                    text = telemetry.state.label,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = stateColor,
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Dedicated Clean Collector & Box Teaching Sub-Card (Bonus • Hediye • Palladium)
        val bonusLearnedCount = learnedBoxes.count { !it.isNegativeSuppression && it.kind == BonusBoxKind.BLUE_BONUS }
        val giftLearnedCount = learnedBoxes.count { !it.isNegativeSuppression && it.kind == BonusBoxKind.GIFT_BOX }
        val palladiumLearnedCount = learnedBoxes.count { !it.isNegativeSuppression && it.kind == BonusBoxKind.PALLADIUM }
        val suppressedBoxCount = learnedBoxes.count { it.isNegativeSuppression }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            tactical.auroraCyan.copy(alpha = 0.16f),
                            Color(0xFFF59E0B).copy(alpha = 0.08f),
                            Color.White.copy(alpha = 0.04f),
                        )
                    )
                )
                .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            tactical.auroraCyan.copy(alpha = 0.55f),
                            Color(0xFFF472B6).copy(alpha = 0.40f),
                            Color(0xFFF59E0B).copy(alpha = 0.45f),
                        )
                    ),
                    shape = RoundedCornerShape(18.dp),
                )
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "KUTU • HEDİYE • PALLADİUM ÖĞRET & TOPLA",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = tactical.auroraCyan,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val summaryText = if (learnedBoxes.isEmpty()) {
                        "Ekran görüntüsü seçip kutunun üstüne dokunarak öğretebilirsiniz"
                    } else {
                        val ignoreSuffix = if (suppressedBoxCount > 0) " • Yoksay: $suppressedBoxCount" else ""
                        "Bonus: $bonusLearnedCount • Hediye: $giftLearnedCount • Palladium: $palladiumLearnedCount$ignoreSuffix"
                    }
                    Text(
                        text = summaryText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (learnedBoxes.isNotEmpty()) {
                    Spacer(modifier = Modifier.width(6.dp))
                    LiquidGlassOutlinedButton(
                        onClick = onClearLearnedBoxes,
                        accentColor = tactical.alert,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("clear_learned_boxes_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteSweep,
                            contentDescription = "Öğretilen kutuları temizle",
                            tint = tactical.alert,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "Temizle",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = tactical.alert,
                        )
                    }
                }
            }

            LiquidGlassOutlinedButton(
                onClick = onPickScreenshotForTeach,
                accentColor = tactical.auroraCyan,
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("pick_image_teach_boxes_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ImageSearch,
                    contentDescription = null,
                    tint = tactical.auroraCyan,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "Ekran Görüntüsü Seç & Kutuyu Öğret",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = tactical.auroraCyan,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                BotModuleChip(
                    label = "Bonus Kutusu",
                    selected = config.collectBonusEnabled,
                    accent = tactical.auroraCyan,
                    testTag = "collector_chip_bonus",
                ) {
                    onUpdateConfig {
                        it.copy(
                            collectBonusEnabled = !it.collectBonusEnabled,
                            collectBoxesEnabled = true,
                        )
                    }
                }
                BotModuleChip(
                    label = "Hediye Paketi",
                    selected = config.collectGiftEnabled,
                    accent = Color(0xFFF472B6),
                    testTag = "collector_chip_gift",
                ) {
                    onUpdateConfig {
                        it.copy(
                            collectGiftEnabled = !it.collectGiftEnabled,
                            collectBoxesEnabled = true,
                        )
                    }
                }
                BotModuleChip(
                    label = "Palladium",
                    selected = config.collectPalladiumEnabled,
                    accent = Color(0xFFF59E0B),
                    testTag = "collector_chip_palladium",
                ) {
                    onUpdateConfig {
                        it.copy(
                            collectPalladiumEnabled = !it.collectPalladiumEnabled,
                            collectBoxesEnabled = true,
                        )
                    }
                }
                BotModuleChip(
                    label = "Minimap Devriye",
                    selected = config.patrolEnabled,
                    accent = MaterialTheme.colorScheme.primary,
                    testTag = "collector_chip_patrol",
                ) {
                    onUpdateConfig { it.copy(patrolEnabled = !it.patrolEnabled) }
                }
            }

            LiquidGlassButton(
                onClick = { onStartBoxCollectorOnly(config.patrolEnabled) },
                accentColor = tactical.active,
                contentColor = Color(0xFF03141E),
                shape = RoundedCornerShape(16.dp),
                contentPadding = PaddingValues(horizontal = 14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("start_clean_box_collector_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Inventory2,
                    contentDescription = null,
                    modifier = Modifier.size(19.dp),
                )
                Text(
                    text = "Sadece Seçili Kutuları Topla",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        val activeFeatureCount = config.activeFeatureCount()

        // Primary Selected-Features Start + Feature Picker row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LiquidGlassButton(
                onClick = onStartFullAuto,
                accentColor = when {
                    isFullAutoLive -> tactical.active
                    activeFeatureCount == 0 -> tactical.paused
                    else -> MaterialTheme.colorScheme.primary
                },
                contentColor = Color(0xFF03141E),
                shape = RoundedCornerShape(18.dp),
                contentPadding = PaddingValues(horizontal = 12.dp),
                modifier = Modifier
                    .weight(1.65f)
                    .height(52.dp)
                    .testTag("full_auto_start_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.SmartToy,
                    contentDescription = null,
                    modifier = Modifier.size(19.dp),
                )
                Text(
                    text = when {
                        isFullAutoLive -> "Bot Aktif • Oyuna Geç"
                        activeFeatureCount == 0 -> "Önce Özellik Seç"
                        else -> "Seçililerle Başlat ($activeFeatureCount)"
                    },
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            LiquidGlassOutlinedButton(
                onClick = onOpenFeaturePicker,
                accentColor = tactical.auroraCyan,
                shape = RoundedCornerShape(18.dp),
                contentPadding = PaddingValues(horizontal = 10.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp)
                    .testTag("open_feature_picker_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = null,
                    tint = tactical.auroraCyan,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "Özellik Seç",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = tactical.auroraCyan,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Overlay Launch + On-Screen Calibration buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LiquidGlassButton(
                onClick = onToggleOverlay,
                accentColor = when {
                    !hasOverlayPermission -> MaterialTheme.colorScheme.primary
                    telemetry.isOverlayRunning -> tactical.paused
                    else -> tactical.active
                },
                contentColor = Color(0xFF03141E),
                shape = RoundedCornerShape(16.dp),
                contentPadding = PaddingValues(horizontal = 10.dp),
                modifier = Modifier
                    .weight(1.3f)
                    .height(48.dp)
                    .testTag("toggle_floating_overlay_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Layers,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = when {
                        !hasOverlayPermission -> "Overlay İzni Ver"
                        telemetry.isOverlayRunning -> "Paneli Kapat"
                        else -> "Yüzen Paneli Aç"
                    },
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            LiquidGlassOutlinedButton(
                onClick = onOpenCalibration,
                accentColor = MaterialTheme.colorScheme.primary,
                shape = RoundedCornerShape(16.dp),
                contentPadding = PaddingValues(horizontal = 10.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("calibrate_overlay_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.MyLocation,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "Kalibre Et",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Quick Behavior Liquid Glass Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BotModuleChip("NPC (OCR)", config.huntNpcsEnabled, tactical.active, "bot_chip_npc") {
                onUpdateConfig { it.copy(huntNpcsEnabled = !it.huntNpcsEnabled) }
            }
            BotModuleChip("Kırmızı NPC", config.useVisualEnemyFallback, tactical.alert, "bot_chip_redbar") {
                onUpdateConfig { it.copy(useVisualEnemyFallback = !it.useVisualEnemyFallback) }
            }
            BotModuleChip("Çember", config.orbitEnabled, Color(0xFF38BDF8), "bot_chip_orbit") {
                onUpdateConfig { it.copy(orbitEnabled = !it.orbitEnabled) }
            }
            BotModuleChip("Boss Kiting", config.bossKitingEnabled, Color(0xFFF43F5E), "bot_chip_boss_kiting") {
                onUpdateConfig { it.copy(bossKitingEnabled = !it.bossKitingEnabled, orbitEnabled = if (!it.bossKitingEnabled) true else it.orbitEnabled) }
            }
            BotModuleChip("Otomatik Ateş", config.autoFireEnabled, tactical.alert, "bot_chip_fire") {
                onUpdateConfig { it.copy(autoFireEnabled = !it.autoFireEnabled) }
            }
            BotModuleChip("Speedside Kaçış", config.fleeEnabled, Color(0xFFFB923C), "bot_chip_flee") {
                onUpdateConfig { it.copy(fleeEnabled = !it.fleeEnabled) }
            }
            BotModuleChip("Altın/Kargo", config.collectBoxesEnabled, tactical.paused, "bot_chip_box") {
                onUpdateConfig { it.copy(collectBoxesEnabled = !it.collectBoxesEnabled) }
            }
            BotModuleChip("Palladium B-4", config.palladiumModeEnabled, Color(0xFFF59E0B), "bot_chip_palladium") {
                onUpdateConfig { curr ->
                    val nextOn = !curr.palladiumModeEnabled
                    curr.copy(
                        palladiumModeEnabled = nextOn,
                        collectBoxesEnabled = if (nextOn) true else curr.collectBoxesEnabled,
                        useCollectButton = if (nextOn) true else curr.useCollectButton,
                    )
                }
            }
            BotModuleChip("Oto Topla Tuşu", config.useCollectButton, Color(0xFFFACC15), "bot_chip_collect_btn") {
                onUpdateConfig { it.copy(useCollectButton = !it.useCollectButton) }
            }
            BotModuleChip("Radar Devriye", config.patrolEnabled, MaterialTheme.colorScheme.primary, "bot_chip_patrol") {
                onUpdateConfig { it.copy(patrolEnabled = !it.patrolEnabled) }
            }
            BotModuleChip("Lazer Mermi", config.ammoSwitchEnabled, Color(0xFFFACC15), "bot_chip_ammo") {
                onUpdateConfig { it.copy(ammoSwitchEnabled = !it.ammoSwitchEnabled) }
            }
            BotModuleChip("Battleside/Speedside", config.configSwitchEnabled, Color(0xFFC084FC), "bot_chip_config") {
                onUpdateConfig { it.copy(configSwitchEnabled = !it.configSwitchEnabled) }
            }
            BotModuleChip("REP-4", config.repairButtonEnabled, tactical.active, "bot_chip_repair") {
                onUpdateConfig { it.copy(repairButtonEnabled = !it.repairButtonEnabled) }
            }
            BotModuleChip("Oto Dirilme", config.autoRespawnEnabled, Color(0xFFFDE047), "bot_chip_respawn") {
                onUpdateConfig { it.copy(autoRespawnEnabled = !it.autoRespawnEnabled) }
            }
            BotModuleChip("Bağlantı/AFK Kurtar", config.reconnectRecoveryEnabled, tactical.auroraEmerald, "bot_chip_reconnect") {
                onUpdateConfig { it.copy(reconnectRecoveryEnabled = !it.reconnectRecoveryEnabled, autoRespawnEnabled = if (!it.reconnectRecoveryEnabled) true else it.autoRespawnEnabled) }
            }
            BotModuleChip("Portal Tanı", config.portalDetectionEnabled, tactical.auroraCyan, "bot_chip_portal") {
                onUpdateConfig { it.copy(portalDetectionEnabled = !it.portalDetectionEnabled) }
            }
            BotModuleChip("Tap Işığı", config.showTapFlash, tactical.active, "bot_chip_flash") {
                onUpdateConfig { it.copy(showTapFlash = !it.showTapFlash) }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Space Aces Multi-Hop Portal & Map Recognition Sub-Card
        val spacePortalCount = telemetry.detectedPortals.count { it.source != PortalSource.MINIMAP_MARKER }
        val radarPortalCount = telemetry.detectedPortals.count { it.source == PortalSource.MINIMAP_MARKER }
        val portalDestTags = telemetry.detectedPortals.mapNotNull { it.destinationLabel }.distinct()
        val mapChoices = remember(telemetry.currentMapName) {
            SpaceAcesMapNavigator.selectableMapDestinations(telemetry.currentMapName)
        }
        val activeRoutePlan = remember(telemetry.currentMapName, config.targetMapLabel, config.autoJumpToTargetMap) {
            if (config.autoJumpToTargetMap && config.targetMapLabel.isNotBlank()) {
                SpaceAcesMapNavigator.computeRoute(telemetry.currentMapName, config.targetMapLabel)
            } else {
                null
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            tactical.auroraCyan.copy(alpha = 0.14f),
                            tactical.auroraViolet.copy(alpha = 0.10f),
                            Color.White.copy(alpha = 0.04f),
                        )
                    )
                )
                .border(1.dp, tactical.auroraCyan.copy(alpha = 0.34f), RoundedCornerShape(16.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "PORTAL & ÇOKLU HARİTA ROTASI",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = tactical.auroraCyan,
                    )
                    val destInfo = if (portalDestTags.isNotEmpty()) {
                        " • Hedef: ${portalDestTags.joinToString(", ")}"
                    } else {
                        ""
                    }
                    Text(
                        text = "Harita: ${telemetry.currentMapName ?: "—"} • Uzay: $spacePortalCount • Radar: $radarPortalCount$destInfo",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (activeRoutePlan != null) {
                        Text(
                            text = "Rota: ${telemetry.activeRouteSummary ?: activeRoutePlan.summary}",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = if (activeRoutePlan.isAtTarget) tactical.active else tactical.auroraCyan,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                LiquidGlassCapsule(
                    accentColor = if (telemetry.portalCount > 0) tactical.auroraCyan else tactical.textMuted,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = "${telemetry.portalCount} PRT",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (telemetry.portalCount > 0) tactical.auroraCyan else tactical.textMuted,
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                mapChoices.forEach { mapCode ->
                    val isSelected = if (mapCode.isEmpty()) {
                        !config.autoJumpToTargetMap || config.targetMapLabel.isEmpty()
                    } else {
                        config.autoJumpToTargetMap && config.targetMapLabel.equals(mapCode, ignoreCase = true)
                    }
                    BotModuleChip(
                        label = if (mapCode.isEmpty()) "Sadece Tanı" else "Git: $mapCode",
                        selected = isSelected,
                        accent = if (mapCode.isEmpty()) tactical.active else tactical.auroraCyan,
                        testTag = if (mapCode.isEmpty()) "portal_mode_detect_only" else "portal_target_${mapCode.lowercase().replace(" ", "_")}",
                    ) {
                        onUpdateConfig {
                            if (mapCode.isEmpty()) {
                                it.copy(autoJumpToTargetMap = false, targetMapLabel = "")
                            } else {
                                it.copy(
                                    portalDetectionEnabled = true,
                                    autoJumpToTargetMap = true,
                                    targetMapLabel = mapCode,
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Dimensity 9500 / On-Device Tactical AI Sub-Panel
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            tactical.auroraViolet.copy(alpha = 0.16f),
                            tactical.auroraCyan.copy(alpha = 0.08f),
                            Color.White.copy(alpha = 0.04f),
                        )
                    )
                )
                .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            tactical.auroraCyan.copy(alpha = 0.55f),
                            tactical.auroraViolet.copy(alpha = 0.45f),
                            Color.White.copy(alpha = 0.14f),
                        )
                    ),
                    shape = RoundedCornerShape(18.dp),
                )
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = tactical.auroraCyan,
                        modifier = Modifier.size(16.dp),
                    )
                    Column {
                        Text(
                            text = if (aiHardware.isDimensity9500Class) "DIMENSITY 9500 AI MOTORU" else "CİHAZ İÇİ AI MOTORU",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                        )
                        Text(
                            text = aiTelemetry.summaryLine,
                            style = MaterialTheme.typography.labelSmall,
                            color = tactical.auroraCyan,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(6.dp))
                LiquidGlassAiBadge(
                    hardware = aiHardware,
                    enabled = aiConfig.aiEnabled,
                )
            }

            // Live radiation risk & predictive flee indicator row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Radyasyon Riski", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            "%${(aiTelemetry.radiationRisk * 100f).roundToInt()}",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (aiTelemetry.radiationDangerActive) tactical.alert else tactical.active,
                        )
                    }
                    LinearProgressIndicator(
                        progress = { aiTelemetry.radiationRisk.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape),
                        color = if (aiTelemetry.radiationDangerActive) tactical.alert else tactical.auroraCyan,
                        trackColor = Color.White.copy(alpha = 0.14f),
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text("Dinamik Kaçış", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = "%${config.fleeHpPercent} → %${aiTelemetry.predictedFleeHpPercent}",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (aiTelemetry.predictedFleeHpPercent > config.fleeHpPercent) tactical.paused else tactical.active,
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text("Önerilen", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = SpaceAcesLaserAmmo.nameForSlot(aiTelemetry.recommendedAmmoSlot),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = Color(0xFFFACC15),
                    )
                }
            }

            // AI Feature Toggle Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                BotModuleChip("AI Turbo", aiConfig.adaptiveTurboEnabled, tactical.auroraEmerald, "ai_chip_turbo") {
                    onUpdateAiConfig { it.copy(adaptiveTurboEnabled = !it.adaptiveTurboEnabled) }
                }
                BotModuleChip("Tahminli Kaçış", aiConfig.predictiveFleeEnabled, Color(0xFFFB923C), "ai_chip_flee") {
                    onUpdateAiConfig { it.copy(predictiveFleeEnabled = !it.predictiveFleeEnabled) }
                }
                BotModuleChip("Radyasyon AI", aiConfig.radiationVisionEnabled, tactical.alert, "ai_chip_radiation") {
                    onUpdateAiConfig { it.copy(radiationVisionEnabled = !it.radiationVisionEnabled) }
                }
                BotModuleChip("Akıllı Sektör", aiConfig.smartSectorEnabled, tactical.auroraCyan, "ai_chip_sector") {
                    onUpdateAiConfig { it.copy(smartSectorEnabled = !it.smartSectorEnabled) }
                }
                BotModuleChip("Lazer Öneri", aiConfig.autoLaserAdviceEnabled, Color(0xFFFACC15), "ai_chip_laser") {
                    onUpdateAiConfig { it.copy(autoLaserAdviceEnabled = !it.autoLaserAdviceEnabled) }
                }
                BotModuleChip("Cam Efekti", aiConfig.liquidGlassBlurEnabled, tactical.auroraViolet, "ai_chip_blur") {
                    onUpdateAiConfig { it.copy(liquidGlassBlurEnabled = !it.liquidGlassBlurEnabled) }
                }
            }

            if (showAiDetails && aiTelemetry.recommendations.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    aiTelemetry.recommendations.take(2).forEach { rec ->
                        val recColor = when (rec.severity) {
                            2 -> tactical.alert
                            1 -> tactical.paused
                            else -> tactical.auroraCyan
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(recColor.copy(alpha = 0.10f))
                                .border(1.dp, recColor.copy(alpha = 0.28f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = if (rec.severity == 2) Icons.Rounded.WarningAmber else Icons.Rounded.Memory,
                                contentDescription = null,
                                tint = recColor,
                                modifier = Modifier.size(15.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = rec.title,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = rec.detail,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            LiquidGlassOutlinedButton(
                onClick = { showAiDetails = !showAiDetails },
                accentColor = tactical.auroraCyan,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("toggle_ai_recommendations"),
            ) {
                Text(
                    text = if (showAiDetails) "AI Önerilerini Gizle" else "AI Taktik Önerilerini Göster (${aiTelemetry.recommendations.size})",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = tactical.auroraCyan,
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Compact Frosted Counters Rows
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            TelemetryMetricTile(
                "HP",
                telemetry.playerHpPercent?.let { "%$it" } ?: "—",
                if ((telemetry.playerHpPercent ?: 100) <= aiTelemetry.predictedFleeHpPercent) tactical.alert else tactical.active,
                Modifier.weight(1f),
            )
            TelemetryMetricTile("Devriye", telemetry.patrolCount.toString(), MaterialTheme.colorScheme.primary, Modifier.weight(1f))
            TelemetryMetricTile("Kilit", telemetry.lockCount.toString(), tactical.active, Modifier.weight(1f))
            TelemetryMetricTile("Ateş", telemetry.attackCount.toString(), tactical.alert, Modifier.weight(1f))
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            TelemetryMetricTile("Çember", telemetry.orbitCount.toString(), Color(0xFF38BDF8), Modifier.weight(1f))
            TelemetryMetricTile("Kaçış", telemetry.fleeCount.toString(), Color(0xFFFB923C), Modifier.weight(1f))
            TelemetryMetricTile("Kutu", telemetry.collectCount.toString(), tactical.paused, Modifier.weight(1f))
            TelemetryMetricTile("Lazer", SpaceAcesLaserAmmo.nameForSlot(telemetry.activeAmmoSlot), Color(0xFFFACC15), Modifier.weight(1f))
        }

        Spacer(modifier = Modifier.height(10.dp))

        EarningsEfficiencyCard(
            earnings = telemetry.earnings,
            onResetEarnings = onResetEarnings,
        )

        Spacer(modifier = Modifier.height(10.dp))

        QuestQuotaAndCycleCard(
            config = config,
            telemetry = telemetry,
            onUpdateConfig = onUpdateConfig,
            onClearLearnedPortals = onClearLearnedPortals,
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Collapsible Space Aces Safety / Speedside / REP-4 Settings
        LiquidGlassOutlinedButton(
            onClick = { showSafetySettings = !showSafetySettings },
            accentColor = Color(0xFFFB923C),
            shape = RoundedCornerShape(14.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("toggle_ebg_safety_settings"),
        ) {
            Text(
                text = if (showSafetySettings) "Speedside / REP-4 Ayarlarını Gizle" else "Speedside Kaçış & REP-4 Ayarları (HP <%${config.fleeHpPercent} → Kaç)",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = Color(0xFFFB923C),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (showSafetySettings) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Speedside Kaçış HP Eşiği", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("%${config.fleeHpPercent}", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = Color(0xFFFB923C))
            }
            Slider(
                value = config.fleeHpPercent.toFloat(),
                onValueChange = { v ->
                    val pct = v.roundToInt().coerceIn(10, 75)
                    onUpdateConfig { it.copy(fleeHpPercent = pct, repairResumeHpPercent = maxOf(it.repairResumeHpPercent, pct + 15).coerceAtMost(100)) }
                },
                valueRange = 10f..75f,
                colors = liquidGlassSliderColors(Color(0xFFFB923C)),
                modifier = Modifier.testTag("ebg_flee_hp_slider"),
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("REP-4 Sonrası Battleside HP", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("%${config.repairResumeHpPercent}", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = tactical.active)
            }
            Slider(
                value = config.repairResumeHpPercent.toFloat(),
                onValueChange = { v ->
                    val pct = v.roundToInt().coerceIn(config.fleeHpPercent + 10, 100)
                    onUpdateConfig { it.copy(repairResumeHpPercent = pct) }
                },
                valueRange = 40f..100f,
                colors = liquidGlassSliderColors(tactical.active),
                modifier = Modifier.testTag("ebg_resume_hp_slider"),
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Radyasyon Uzaklığı (Minimap)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("%${(config.radiationMarginFraction * 100f).roundToInt()}", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
            }
            Slider(
                value = config.radiationMarginFraction.coerceIn(0.14f, 0.32f),
                onValueChange = { v ->
                    onUpdateConfig { it.copy(radiationMarginFraction = v.coerceIn(0.14f, 0.32f)) }
                },
                valueRange = 0.14f..0.32f,
                colors = liquidGlassSliderColors(MaterialTheme.colorScheme.primary),
                modifier = Modifier.testTag("radiation_margin_slider"),
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Minimap Devriye Aralığı", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(String.format(Locale.US, "%.1f sn", config.patrolIntervalMs / 1000f), style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = Color(0xFF38BDF8))
            }
            Slider(
                value = config.patrolIntervalMs.coerceIn(5000, 15000).toFloat(),
                onValueChange = { v ->
                    onUpdateConfig { it.copy(patrolIntervalMs = v.roundToInt().coerceIn(5000, 15000)) }
                },
                valueRange = 5000f..15000f,
                colors = liquidGlassSliderColors(Color(0xFF38BDF8)),
                modifier = Modifier.testTag("patrol_interval_slider"),
            )
            Text(
                text = "◎ Kalibrasyonda Space Aces'in MINIMAP, ATEŞ, JOYSTICK ve HP BAR bölgelerini sürükleyip hizalayın.",
                style = MaterialTheme.typography.labelSmall,
                color = tactical.textMuted,
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Calibrated coords + preset reset
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = String.format(
                    Locale.US,
                    "Radar [%.2f–%.2f] • Ateş (%.2f,%.2f) • Topla (%.2f,%.2f) • Atla (%.2f,%.2f)",
                    config.minimapLeft,
                    config.minimapRight,
                    config.fireButtonX,
                    config.fireButtonY,
                    config.collectButtonX,
                    config.collectButtonY,
                    config.jumpButtonX,
                    config.jumpButtonY,
                ),
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = tactical.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(6.dp))
            LiquidGlassOutlinedButton(
                onClick = {
                    val d = BotConfig()
                    onUpdateConfig {
                        it.copy(
                            minimapLeft = d.minimapLeft,
                            minimapTop = d.minimapTop,
                            minimapRight = d.minimapRight,
                            minimapBottom = d.minimapBottom,
                            fireButtonX = d.fireButtonX,
                            fireButtonY = d.fireButtonY,
                            collectButtonX = d.collectButtonX,
                            collectButtonY = d.collectButtonY,
                            jumpButtonX = d.jumpButtonX,
                            jumpButtonY = d.jumpButtonY,
                            joystickX = d.joystickX,
                            joystickY = d.joystickY,
                            joystickRadiusNorm = d.joystickRadiusNorm,
                            hpBarLeft = d.hpBarLeft,
                            hpBarTop = d.hpBarTop,
                            hpBarRight = d.hpBarRight,
                            hpBarBottom = d.hpBarBottom,
                        )
                    }
                },
                accentColor = MaterialTheme.colorScheme.primary,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("reset_bot_calibration_button"),
            ) {
                Text(
                    text = "Varsayılan",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Translucent Glass Console Log
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = Color(0x70040A16),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = if (telemetry.recentLogs.isEmpty()) {
                    "> Yüzen paneli açıp Space Aces'e geçin; ◎ ile MINIMAP, ATEŞ, JOYSTICK ve HP BAR sürükleyip ▶ basın."
                } else {
                    telemetry.recentLogs.take(4).joinToString("\n") { "> $it" }
                },
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = if (telemetry.recentLogs.isEmpty()) tactical.textMuted else Color(0xFFBAE6FD),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            )
        }
    }
}

@Composable
private fun BotModuleChip(
    label: String,
    selected: Boolean,
    accent: Color,
    testTag: String,
    onClick: () -> Unit,
) {
    LiquidGlassToggleChip(
        label = label,
        selected = selected,
        onClick = onClick,
        accentColor = accent,
        modifier = Modifier.testTag(testTag),
    )
}
