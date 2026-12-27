package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ai.AiConfig
import com.example.bot.BotConfig
import com.example.bot.SpaceAcesMapNavigator
import com.example.ui.theme.LocalTacticalColors

/**
 * Liquid Glass interactive feature chooser shown on startup (until configured, or every launch
 * if the user opts in) and accessible anytime from the Bot Control Center.
 *
 * Ensures NO gameplay or AI feature is forced ON without the user's explicit selection.
 */
@Composable
fun FeatureSelectionDialog(
    initialBotConfig: BotConfig,
    initialAiConfig: AiConfig,
    currentMapName: String?,
    initialAskOnLaunch: Boolean,
    onApply: (BotConfig, AiConfig, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val tactical = LocalTacticalColors.current
    var draftBot by remember(initialBotConfig) { mutableStateOf(initialBotConfig) }
    var draftAi by remember(initialAiConfig) { mutableStateOf(initialAiConfig) }
    var askOnLaunch by remember(initialAskOnLaunch) { mutableStateOf(initialAskOnLaunch) }

    val mapDestinations = remember(currentMapName) {
        SpaceAcesMapNavigator.selectableMapDestinations(currentMapName)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        LiquidGlassPanel(
            elevated = true,
            accentBorderColor = tactical.auroraCyan,
            shape = RoundedCornerShape(26.dp),
            contentPadding = PaddingValues(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .heightIn(max = 680.dp)
                .testTag("feature_selection_dialog"),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = null,
                    tint = tactical.auroraCyan,
                    modifier = Modifier.size(22.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "SPACE ACES ÖZELLİK SEÇİMİ",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Hangi özelliklerin çalışacağını tek tek seçin; kapalı bıraktıklarınız çalıştırılmaz.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Quick Templates
            Text(
                text = "HIZLI ŞABLONLAR",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = tactical.auroraCyan,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                LiquidGlassToggleChip(
                    label = "Hepsini Kapat",
                    selected = !draftBot.hasAnyActiveModule() && !draftAi.hasAnyActiveAiFeature(),
                    accentColor = tactical.alert,
                    modifier = Modifier.testTag("preset_clear_all"),
                    onClick = {
                        draftBot = draftBot.copy(
                            patrolEnabled = false,
                            huntNpcsEnabled = false,
                            useVisualEnemyFallback = false,
                            collectBoxesEnabled = false,
                            autoFireEnabled = false,
                            orbitEnabled = false,
                            bossKitingEnabled = false,
                            palladiumModeEnabled = false,
                            fleeEnabled = false,
                            autoRespawnEnabled = false,
                            reconnectRecoveryEnabled = false,
                            ammoSwitchEnabled = false,
                            configSwitchEnabled = false,
                            repairButtonEnabled = false,
                            portalDetectionEnabled = false,
                            autoJumpToTargetMap = false,
                            targetMapLabel = "",
                            questQuotaEnabled = false,
                            workRestCycleEnabled = false,
                        )
                        draftAi = AiConfig.userSelectableInitial()
                    },
                )
                LiquidGlassToggleChip(
                    label = "Sadece Kutu Topla",
                    selected = draftBot.collectBoxesEnabled && !draftBot.huntNpcsEnabled && !draftBot.useVisualEnemyFallback && !draftBot.autoFireEnabled && !draftBot.orbitEnabled && !draftBot.autoJumpToTargetMap,
                    accentColor = tactical.paused,
                    modifier = Modifier.testTag("preset_boxes_only"),
                    onClick = {
                        draftBot = BotConfig.boxCollectorPreset(draftBot, patrolWithMinimap = false)
                    },
                )
                LiquidGlassToggleChip(
                    label = "Palladium (B-4)",
                    selected = draftBot.palladiumModeEnabled,
                    accentColor = Color(0xFFF59E0B),
                    modifier = Modifier.testTag("preset_palladium"),
                    onClick = {
                        draftBot = BotConfig.palladiumPreset(draftBot)
                    },
                )
                LiquidGlassToggleChip(
                    label = "Sadece NPC Avla",
                    selected = draftBot.huntNpcsEnabled && !draftBot.collectBoxesEnabled && !draftBot.autoJumpToTargetMap,
                    accentColor = tactical.active,
                    modifier = Modifier.testTag("preset_npc_only"),
                    onClick = {
                        draftBot = draftBot.copy(
                            huntNpcsEnabled = true,
                            useVisualEnemyFallback = true,
                            autoFireEnabled = true,
                            orbitEnabled = true,
                            collectBoxesEnabled = false,
                            palladiumModeEnabled = false,
                            patrolEnabled = true,
                            fleeEnabled = true,
                            autoRespawnEnabled = true,
                            autoJumpToTargetMap = false,
                        )
                    },
                )
                LiquidGlassToggleChip(
                    label = "Harita Geçişi",
                    selected = draftBot.portalDetectionEnabled && draftBot.autoJumpToTargetMap && !draftBot.palladiumModeEnabled,
                    accentColor = tactical.auroraCyan,
                    modifier = Modifier.testTag("preset_travel_only"),
                    onClick = {
                        draftBot = draftBot.copy(
                            portalDetectionEnabled = true,
                            autoJumpToTargetMap = true,
                            targetMapLabel = draftBot.targetMapLabel.ifBlank { "M-2" },
                            fleeEnabled = true,
                        )
                    },
                )
                LiquidGlassToggleChip(
                    label = "Tam Otomatik",
                    selected = draftBot.huntNpcsEnabled && draftBot.collectBoxesEnabled && draftBot.patrolEnabled && draftBot.autoFireEnabled,
                    accentColor = tactical.auroraViolet,
                    modifier = Modifier.testTag("preset_full_auto"),
                    onClick = {
                        draftBot = BotConfig.fullAutoPreset(draftBot)
                        draftAi = AiConfig(
                            aiEnabled = true,
                            adaptiveTurboEnabled = true,
                            predictiveFleeEnabled = true,
                            radiationVisionEnabled = true,
                            smartSectorEnabled = true,
                            autoLaserAdviceEnabled = true,
                            liquidGlassBlurEnabled = draftAi.liquidGlassBlurEnabled,
                        )
                    },
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FeatureToggleRow(
                    title = "NPC Avı (OCR + Kırmızı Bar)",
                    subtitle = "Ekrana giren Space Aces NPC'lerini kilitler",
                    checked = draftBot.huntNpcsEnabled || draftBot.useVisualEnemyFallback,
                    accent = tactical.active,
                    testTag = "pick_hunt_npc",
                ) { enabled ->
                    draftBot = draftBot.copy(
                        huntNpcsEnabled = enabled,
                        useVisualEnemyFallback = enabled,
                    )
                }

                FeatureToggleRow(
                    title = "Otomatik Ateş & Çember Dönüş",
                    subtitle = "Hedef kilitlenince lazer açar ve joystick ile etrafında döner",
                    checked = draftBot.autoFireEnabled && draftBot.orbitEnabled,
                    accent = tactical.alert,
                    testTag = "pick_fire_orbit",
                ) { enabled ->
                    draftBot = draftBot.copy(
                        autoFireEnabled = enabled,
                        orbitEnabled = enabled,
                    )
                }

                FeatureToggleRow(
                    title = "Mesafe Korumalı Boss Kiting",
                    subtitle = "Dreadnex / Sirelon gibi boss'larda sabit uzak menzilden kiting yapar",
                    checked = draftBot.bossKitingEnabled,
                    accent = Color(0xFFF43F5E),
                    testTag = "pick_boss_kiting",
                ) { enabled ->
                    draftBot = draftBot.copy(
                        bossKitingEnabled = enabled,
                        orbitEnabled = if (enabled) true else draftBot.orbitEnabled,
                    )
                }

                FeatureToggleRow(
                    title = "Bonus & Kargo Kutusu Toplama",
                    subtitle = "Mavi bonus / altın kargo kutularına sol joystick ile uçup TOPLA'ya basar",
                    checked = draftBot.collectBoxesEnabled,
                    accent = tactical.paused,
                    testTag = "pick_collect_boxes",
                ) { enabled ->
                    draftBot = draftBot.copy(
                        collectBoxesEnabled = enabled,
                        useCollectButton = if (enabled) true else draftBot.useCollectButton,
                    )
                }

                FeatureToggleRow(
                    title = "Palladium / Kaynak Modu (B-4)",
                    subtitle = "Sadece kaynak/kargo toplar ve düşman yaklaşınca otomatik kaçar",
                    checked = draftBot.palladiumModeEnabled,
                    accent = Color(0xFFF59E0B),
                    testTag = "pick_palladium_mode",
                ) { enabled ->
                    draftBot = draftBot.copy(
                        palladiumModeEnabled = enabled,
                        collectBoxesEnabled = if (enabled) true else draftBot.collectBoxesEnabled,
                        useCollectButton = if (enabled) true else draftBot.useCollectButton,
                        fleeEnabled = if (enabled) true else draftBot.fleeEnabled,
                    )
                }

                FeatureToggleRow(
                    title = "Radar Devriye (Minimap)",
                    subtitle = "Radyasyon sınırından uzak iç sektörde otomatik devriye atar",
                    checked = draftBot.patrolEnabled,
                    accent = MaterialTheme.colorScheme.primary,
                    testTag = "pick_patrol",
                ) { enabled ->
                    draftBot = draftBot.copy(patrolEnabled = enabled)
                }

                FeatureToggleRow(
                    title = "Speedside Kaçış & Oto Dirilme",
                    subtitle = "Can düşünce güvenli köşeye kaçar; patlarsa yeniden doğar",
                    checked = draftBot.fleeEnabled || draftBot.autoRespawnEnabled,
                    accent = Color(0xFFFB923C),
                    testTag = "pick_safety",
                ) { enabled ->
                    draftBot = draftBot.copy(
                        fleeEnabled = enabled,
                        autoRespawnEnabled = enabled,
                    )
                }

                FeatureToggleRow(
                    title = "Bağlantı / AFK Kurtarma & Geri Dönüş",
                    subtitle = "Reconnect/tamir sonrası kaldığı farm haritasına portallarla geri döner",
                    checked = draftBot.reconnectRecoveryEnabled,
                    accent = tactical.auroraEmerald,
                    testTag = "pick_reconnect_recovery",
                ) { enabled ->
                    draftBot = draftBot.copy(
                        reconnectRecoveryEnabled = enabled,
                        autoRespawnEnabled = if (enabled) true else draftBot.autoRespawnEnabled,
                        portalDetectionEnabled = if (enabled) true else draftBot.portalDetectionEnabled,
                    )
                }

                FeatureToggleRow(
                    title = "Görev / Kota Tamamlayınca Harita Değiştir",
                    subtitle = "Belirlenen NPC/kutu/süre kotası dolunca sonraki haritaya otomatik geçer",
                    checked = draftBot.questQuotaEnabled,
                    accent = Color(0xFFFB923C),
                    testTag = "pick_quest_quota",
                ) { enabled ->
                    draftBot = draftBot.copy(
                        questQuotaEnabled = enabled,
                        portalDetectionEnabled = if (enabled) true else draftBot.portalDetectionEnabled,
                    )
                }

                FeatureToggleRow(
                    title = "Zamanlanmış Oturum (Çalış–Dinlen)",
                    subtitle = "Belirlenen süre çalışıp güvenli mola verdikten sonra devam eder",
                    checked = draftBot.workRestCycleEnabled,
                    accent = tactical.auroraViolet,
                    testTag = "pick_work_rest",
                ) { enabled ->
                    draftBot = draftBot.copy(workRestCycleEnabled = enabled)
                }

                FeatureToggleRow(
                    title = "Harita & Portal Geçişi",
                    subtitle = "Seçilen haritaya portal zinciri (örn. M-1 → M-2 → M-3) ile atlar",
                    checked = draftBot.portalDetectionEnabled,
                    accent = tactical.auroraCyan,
                    testTag = "pick_portals",
                ) { enabled ->
                    draftBot = draftBot.copy(
                        portalDetectionEnabled = enabled,
                        autoJumpToTargetMap = if (!enabled) false else draftBot.autoJumpToTargetMap,
                    )
                }

                if (draftBot.portalDetectionEnabled) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(tactical.auroraCyan.copy(alpha = 0.09f))
                            .border(1.dp, tactical.auroraCyan.copy(alpha = 0.28f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val previewRoute = SpaceAcesMapNavigator.computeRoute(currentMapName, draftBot.targetMapLabel)
                        Text(
                            text = if (draftBot.autoJumpToTargetMap && draftBot.targetMapLabel.isNotBlank()) {
                                "Hedef Rota: ${previewRoute.summary}"
                            } else {
                                "Hedef harita seç (veya sadece portalları tanı):"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = tactical.auroraCyan,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            mapDestinations.forEach { mapCode ->
                                val selected = if (mapCode.isEmpty()) {
                                    !draftBot.autoJumpToTargetMap || draftBot.targetMapLabel.isEmpty()
                                } else {
                                    draftBot.autoJumpToTargetMap && draftBot.targetMapLabel.equals(mapCode, ignoreCase = true)
                                }
                                LiquidGlassToggleChip(
                                    label = if (mapCode.isEmpty()) "Sadece Tanı" else mapCode,
                                    selected = selected,
                                    accentColor = if (mapCode.isEmpty()) tactical.active else tactical.auroraCyan,
                                    onClick = {
                                        draftBot = if (mapCode.isEmpty()) {
                                            draftBot.copy(autoJumpToTargetMap = false, targetMapLabel = "")
                                        } else {
                                            draftBot.copy(
                                                portalDetectionEnabled = true,
                                                autoJumpToTargetMap = true,
                                                targetMapLabel = mapCode,
                                            )
                                        }
                                    },
                                )
                            }
                        }
                    }
                }

                FeatureToggleRow(
                    title = "Dimensity / Cihaz İçi AI Motoru",
                    subtitle = "AI Turbo, Radyasyon AI, Tahminli Kaçış ve Akıllı Sektör",
                    checked = draftAi.hasAnyActiveAiFeature(),
                    accent = tactical.auroraViolet,
                    testTag = "pick_ai_suite",
                ) { enabled ->
                    draftAi = draftAi.copy(
                        aiEnabled = enabled,
                        adaptiveTurboEnabled = enabled,
                        predictiveFleeEnabled = enabled,
                        radiationVisionEnabled = enabled,
                        smartSectorEnabled = enabled,
                        autoLaserAdviceEnabled = enabled,
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.05f))
                        .clickable { askOnLaunch = !askOnLaunch }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = askOnLaunch,
                        onCheckedChange = { askOnLaunch = it },
                        colors = CheckboxDefaults.colors(
                            checkedColor = tactical.auroraCyan,
                            uncheckedColor = Color.White.copy(alpha = 0.5f),
                        ),
                    )
                    Text(
                        text = "Uygulama her açıldığında bu özellik seçimini sor",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LiquidGlassOutlinedButton(
                    onClick = onDismiss,
                    accentColor = Color.White,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("feature_picker_cancel"),
                ) {
                    Text("Kapat", style = MaterialTheme.typography.labelLarge)
                }

                LiquidGlassButton(
                    onClick = { onApply(draftBot, draftAi, askOnLaunch) },
                    accentColor = tactical.active,
                    contentColor = Color(0xFF03141E),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1.6f)
                        .height(48.dp)
                        .testTag("feature_picker_apply"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Seçimi Uygula (${draftBot.activeFeatureCount()})",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun FeatureToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    accent: Color,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (checked) accent.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.05f),
        border = BorderStroke(
            width = 1.dp,
            color = if (checked) accent.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.14f),
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable { onCheckedChange(!checked) }
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = accent,
                    uncheckedThumbColor = Color.White.copy(alpha = 0.7f),
                    uncheckedTrackColor = Color.White.copy(alpha = 0.16f),
                ),
            )
        }
    }
}
