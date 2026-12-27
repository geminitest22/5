package com.example.core

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ai.AiConfig
import com.example.bot.BotConfig
import com.example.bot.LearnedBoxPrototype
import com.example.bot.LearnedPortalRoute
import com.example.bot.QuestQuotaType
import com.example.interaction.InteractionConfig
import com.example.ocr.NpcOcrConfig
import com.example.ocr.NpcTargetEntry
import com.example.ocr.TargetingMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.assistantDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "space_aces_settings"
)

data class PersistedSettings(
    val mode: AssistantMode = AssistantMode.ASSISTED,
    val config: VisionConfig = VisionConfig(),
    val interactionConfig: InteractionConfig = InteractionConfig(),
    val npcTargets: List<NpcTargetEntry> = emptyList(),
    val npcOcrConfig: NpcOcrConfig = NpcOcrConfig(),
    val botConfig: BotConfig = BotConfig.userSelectableInitial(),
    val aiConfig: AiConfig = AiConfig.userSelectableInitial(),
    val learnedPortalRoutes: List<LearnedPortalRoute> = emptyList(),
    val learnedBoxes: List<LearnedBoxPrototype> = emptyList(),
    val featureSetupConfirmed: Boolean = false,
    val askFeaturesOnLaunch: Boolean = false,
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val MODE = stringPreferencesKey("assistant_mode")
        val ANALYSIS_WIDTH = intPreferencesKey("analysis_width")
        val TARGET_FPS = intPreferencesKey("target_fps")
        val MIN_GRAY_LUM = intPreferencesKey("min_gray_lum")
        val WHITE_LUM = intPreferencesKey("white_lum")
        val MAX_SATURATION = floatPreferencesKey("max_saturation")
        val MIN_CONFIDENCE = floatPreferencesKey("min_confidence")
        val MIN_RADIUS = floatPreferencesKey("min_radius")
        val MAX_RADIUS = floatPreferencesKey("max_radius")
        val ANCHOR_X = floatPreferencesKey("anchor_x")
        val ANCHOR_Y = floatPreferencesKey("anchor_y")
        val DISTANCE_WEIGHT = floatPreferencesKey("distance_weight")
        val CONFIDENCE_WEIGHT = floatPreferencesKey("confidence_weight")
        val WHITE_BONUS = floatPreferencesKey("white_bonus")
        val MAX_MISSED = intPreferencesKey("max_missed_frames")
        val SHOW_BOXES = booleanPreferencesKey("show_boxes")
        val SHOW_LABELS = booleanPreferencesKey("show_labels")
        val SHOW_VECTORS = booleanPreferencesKey("show_vectors")
        val SHOW_ANCHOR = booleanPreferencesKey("show_anchor")
        val SHOW_MASK = booleanPreferencesKey("show_mask")
        val SHOW_UI_ELEMENTS = booleanPreferencesKey("show_ui_elements")
        val AUTO_SHIP_ANCHOR = booleanPreferencesKey("auto_ship_anchor")
        val AUTO_LAUNCH_GAME = booleanPreferencesKey("auto_launch_game")
        val GESTURE_DURATION_MS = intPreferencesKey("gesture_duration_ms")
        val MOVEMENT_SENSITIVITY = floatPreferencesKey("movement_sensitivity")
        val GESTURE_COOLDOWN_MS = intPreferencesKey("gesture_cooldown_ms")
        val MIN_DISPLACEMENT_PX = floatPreferencesKey("min_displacement_px")
        val MIN_TARGET_CONF_GESTURE = floatPreferencesKey("min_target_conf_gesture")
        val NPC_TARGETS_JSON = stringPreferencesKey("npc_targets_json")
        val TARGETING_MODE = stringPreferencesKey("targeting_mode")
        val NPC_Y_OFFSET_PX = intPreferencesKey("npc_y_offset_px")
        val NPC_TAP_COOLDOWN_MS = intPreferencesKey("npc_tap_cooldown_ms")
        val NPC_TAP_DURATION_MS = intPreferencesKey("npc_tap_duration_ms")
        val BOT_ENABLED = booleanPreferencesKey("bot_enabled")
        val BOT_PATROL_ENABLED = booleanPreferencesKey("bot_patrol_enabled")
        val BOT_HUNT_NPC_ENABLED = booleanPreferencesKey("bot_hunt_npc_enabled")
        val BOT_VISUAL_FALLBACK = booleanPreferencesKey("bot_visual_fallback")
        val BOT_COLLECT_ENABLED = booleanPreferencesKey("bot_collect_enabled")
        val BOT_COLLECT_BONUS = booleanPreferencesKey("bot_collect_bonus")
        val BOT_COLLECT_GIFT = booleanPreferencesKey("bot_collect_gift")
        val BOT_COLLECT_PALLADIUM = booleanPreferencesKey("bot_collect_palladium")
        val BOT_AUTO_FIRE = booleanPreferencesKey("bot_auto_fire")
        val BOT_TAP_FLASH = booleanPreferencesKey("bot_tap_flash")
        val BOT_PATROL_INTERVAL = intPreferencesKey("bot_patrol_interval")
        val BOT_ATTACK_RETAP = intPreferencesKey("bot_attack_retap")
        val BOT_MM_LEFT = floatPreferencesKey("bot_mm_left")
        val BOT_MM_TOP = floatPreferencesKey("bot_mm_top")
        val BOT_MM_RIGHT = floatPreferencesKey("bot_mm_right")
        val BOT_MM_BOTTOM = floatPreferencesKey("bot_mm_bottom")
        val BOT_FIRE_X = floatPreferencesKey("bot_fire_x")
        val BOT_FIRE_Y = floatPreferencesKey("bot_fire_y")
        val BOT_ORBIT_ENABLED = booleanPreferencesKey("bot_orbit_enabled")
        val BOT_BOSS_KITING = booleanPreferencesKey("bot_boss_kiting")
        val BOT_PALLADIUM_MODE = booleanPreferencesKey("bot_palladium_mode")
        val BOT_FLEE_ENABLED = booleanPreferencesKey("bot_flee_enabled")
        val BOT_AUTO_RESPAWN = booleanPreferencesKey("bot_auto_respawn")
        val BOT_RECONNECT_RECOVERY = booleanPreferencesKey("bot_reconnect_recovery")
        val BOT_AMMO_SWITCH = booleanPreferencesKey("bot_ammo_switch")
        val BOT_CONFIG_SWITCH = booleanPreferencesKey("bot_config_switch")
        val BOT_REPAIR_BTN_ENABLED = booleanPreferencesKey("bot_repair_btn_enabled")
        val BOT_FLEE_HP = intPreferencesKey("bot_flee_hp")
        val BOT_RESUME_HP = intPreferencesKey("bot_resume_hp")
        val BOT_JOY_X = floatPreferencesKey("bot_joy_x")
        val BOT_JOY_Y = floatPreferencesKey("bot_joy_y")
        val BOT_JOY_R = floatPreferencesKey("bot_joy_r")
        val BOT_HP_LEFT = floatPreferencesKey("bot_hp_left")
        val BOT_HP_TOP = floatPreferencesKey("bot_hp_top")
        val BOT_HP_RIGHT = floatPreferencesKey("bot_hp_right")
        val BOT_HP_BOTTOM = floatPreferencesKey("bot_hp_bottom")
        val BOT_RADIATION_MARGIN = floatPreferencesKey("bot_radiation_margin")
        val BOT_CALIBRATION_VERSION = intPreferencesKey("bot_calibration_version")
        val BOT_PORTAL_DETECTION = booleanPreferencesKey("bot_portal_detection")
        val BOT_AUTO_JUMP = booleanPreferencesKey("bot_auto_jump")
        val BOT_TARGET_MAP = stringPreferencesKey("bot_target_map")
        val BOT_QUEST_QUOTA_ENABLED = booleanPreferencesKey("bot_quest_quota_enabled")
        val BOT_QUEST_QUOTA_TYPE = stringPreferencesKey("bot_quest_quota_type")
        val BOT_QUEST_QUOTA_TARGET = intPreferencesKey("bot_quest_quota_target")
        val BOT_QUEST_QUOTA_NEXT_MAP = stringPreferencesKey("bot_quest_quota_next_map")
        val BOT_WORK_REST_ENABLED = booleanPreferencesKey("bot_work_rest_enabled")
        val BOT_WORK_MINUTES = intPreferencesKey("bot_work_minutes")
        val BOT_REST_MINUTES = intPreferencesKey("bot_rest_minutes")
        val LEARNED_PORTALS_JSON = stringPreferencesKey("learned_portals_json")
        val LEARNED_BOXES_JSON = stringPreferencesKey("learned_boxes_json")
        val BOT_JUMP_X = floatPreferencesKey("bot_jump_x")
        val BOT_JUMP_Y = floatPreferencesKey("bot_jump_y")
        val BOT_COLLECT_X = floatPreferencesKey("bot_collect_x")
        val BOT_COLLECT_Y = floatPreferencesKey("bot_collect_y")
        val BOT_USE_COLLECT_BTN = booleanPreferencesKey("bot_use_collect_btn")
        val AI_ENABLED = booleanPreferencesKey("ai_enabled")
        val AI_ADAPTIVE_TURBO = booleanPreferencesKey("ai_adaptive_turbo")
        val AI_PREDICTIVE_FLEE = booleanPreferencesKey("ai_predictive_flee")
        val AI_RADIATION_VISION = booleanPreferencesKey("ai_radiation_vision")
        val AI_SMART_SECTOR = booleanPreferencesKey("ai_smart_sector")
        val AI_AUTO_LASER_ADVICE = booleanPreferencesKey("ai_auto_laser_advice")
        val LIQUID_GLASS_BLUR = booleanPreferencesKey("liquid_glass_blur")
        val BOT_FEATURES_CONFIRMED = booleanPreferencesKey("bot_features_confirmed")
        val ASK_FEATURES_ON_LAUNCH = booleanPreferencesKey("ask_features_on_launch")
    }

    val settingsFlow: Flow<PersistedSettings> = context.assistantDataStore.data.map { prefs ->
        val mode = prefs[Keys.MODE]?.let { raw ->
            runCatching { AssistantMode.valueOf(raw) }.getOrNull()
        } ?: AssistantMode.ASSISTED

        val defaults = VisionConfig()
        val config = VisionConfig(
            analysisWidth = prefs[Keys.ANALYSIS_WIDTH] ?: defaults.analysisWidth,
            targetFps = prefs[Keys.TARGET_FPS] ?: defaults.targetFps,
            minGrayLuminance = prefs[Keys.MIN_GRAY_LUM] ?: defaults.minGrayLuminance,
            whiteLuminanceThreshold = prefs[Keys.WHITE_LUM] ?: defaults.whiteLuminanceThreshold,
            maxColorSaturation = prefs[Keys.MAX_SATURATION] ?: defaults.maxColorSaturation,
            minConfidence = prefs[Keys.MIN_CONFIDENCE] ?: defaults.minConfidence,
            minRadiusNorm = prefs[Keys.MIN_RADIUS] ?: defaults.minRadiusNorm,
            maxRadiusNorm = prefs[Keys.MAX_RADIUS] ?: defaults.maxRadiusNorm,
            anchorX = prefs[Keys.ANCHOR_X] ?: defaults.anchorX,
            anchorY = prefs[Keys.ANCHOR_Y] ?: defaults.anchorY,
            distanceWeight = prefs[Keys.DISTANCE_WEIGHT] ?: defaults.distanceWeight,
            confidenceWeight = prefs[Keys.CONFIDENCE_WEIGHT] ?: defaults.confidenceWeight,
            whitePriorityBonus = prefs[Keys.WHITE_BONUS] ?: defaults.whitePriorityBonus,
            maxMissedFrames = prefs[Keys.MAX_MISSED] ?: defaults.maxMissedFrames,
            showBoundingBoxes = prefs[Keys.SHOW_BOXES] ?: defaults.showBoundingBoxes,
            showLabels = prefs[Keys.SHOW_LABELS] ?: defaults.showLabels,
            showVelocityVectors = prefs[Keys.SHOW_VECTORS] ?: defaults.showVelocityVectors,
            showAnchorAndVector = prefs[Keys.SHOW_ANCHOR] ?: defaults.showAnchorAndVector,
            showDetectionMask = prefs[Keys.SHOW_MASK] ?: defaults.showDetectionMask,
            showUiElements = prefs[Keys.SHOW_UI_ELEMENTS] ?: defaults.showUiElements,
            useAutoShipAnchor = prefs[Keys.AUTO_SHIP_ANCHOR] ?: defaults.useAutoShipAnchor,
            autoLaunchGameOnStart = prefs[Keys.AUTO_LAUNCH_GAME] ?: defaults.autoLaunchGameOnStart,
        )
        val defaultInteraction = InteractionConfig()
        val interactionConfig = InteractionConfig(
            gestureDurationMs = prefs[Keys.GESTURE_DURATION_MS] ?: defaultInteraction.gestureDurationMs,
            movementSensitivity = prefs[Keys.MOVEMENT_SENSITIVITY] ?: defaultInteraction.movementSensitivity,
            cooldownMs = prefs[Keys.GESTURE_COOLDOWN_MS] ?: defaultInteraction.cooldownMs,
            minDisplacementPx = prefs[Keys.MIN_DISPLACEMENT_PX] ?: defaultInteraction.minDisplacementPx,
            minTargetConfidence = prefs[Keys.MIN_TARGET_CONF_GESTURE] ?: defaultInteraction.minTargetConfidence,
        )
        val defaultNpcOcr = NpcOcrConfig()
        val targetingMode = prefs[Keys.TARGETING_MODE]?.let { raw ->
            runCatching { TargetingMode.valueOf(raw) }.getOrNull()
        } ?: defaultNpcOcr.targetingMode
        val npcOcrConfig = NpcOcrConfig(
            targetingMode = targetingMode,
            yOffsetPx = prefs[Keys.NPC_Y_OFFSET_PX] ?: defaultNpcOcr.yOffsetPx,
            tapDurationMs = prefs[Keys.NPC_TAP_DURATION_MS] ?: defaultNpcOcr.tapDurationMs,
            tapCooldownMs = prefs[Keys.NPC_TAP_COOLDOWN_MS] ?: defaultNpcOcr.tapCooldownMs,
        )
        val rawNpcJson = prefs[Keys.NPC_TARGETS_JSON]
        val npcTargets = if (rawNpcJson == null) {
            NpcTargetEntry.defaultFullAutoPresets()
        } else {
            NpcTargetEntry.decodeList(rawNpcJson)
        }
        val dBot = BotConfig.userSelectableInitial()
        val storedCalVersion = prefs[Keys.BOT_CALIBRATION_VERSION] ?: 0
        val useNewCalibration = storedCalVersion >= 6
        val featureSetupConfirmed = prefs[Keys.BOT_FEATURES_CONFIRMED] ?: false
        val askFeaturesOnLaunch = prefs[Keys.ASK_FEATURES_ON_LAUNCH] ?: false
        val questType = prefs[Keys.BOT_QUEST_QUOTA_TYPE]?.let { raw ->
            runCatching { QuestQuotaType.valueOf(raw) }.getOrNull()
        } ?: dBot.questQuotaType
        val botConfig = BotConfig(
            botEnabled = prefs[Keys.BOT_ENABLED] ?: dBot.botEnabled,
            patrolEnabled = prefs[Keys.BOT_PATROL_ENABLED] ?: dBot.patrolEnabled,
            huntNpcsEnabled = prefs[Keys.BOT_HUNT_NPC_ENABLED] ?: dBot.huntNpcsEnabled,
            useVisualEnemyFallback = prefs[Keys.BOT_VISUAL_FALLBACK] ?: dBot.useVisualEnemyFallback,
            collectBoxesEnabled = prefs[Keys.BOT_COLLECT_ENABLED] ?: dBot.collectBoxesEnabled,
            collectBonusEnabled = prefs[Keys.BOT_COLLECT_BONUS] ?: dBot.collectBonusEnabled,
            collectGiftEnabled = prefs[Keys.BOT_COLLECT_GIFT] ?: dBot.collectGiftEnabled,
            collectPalladiumEnabled = prefs[Keys.BOT_COLLECT_PALLADIUM] ?: dBot.collectPalladiumEnabled,
            autoFireEnabled = prefs[Keys.BOT_AUTO_FIRE] ?: dBot.autoFireEnabled,
            orbitEnabled = prefs[Keys.BOT_ORBIT_ENABLED] ?: dBot.orbitEnabled,
            bossKitingEnabled = prefs[Keys.BOT_BOSS_KITING] ?: dBot.bossKitingEnabled,
            palladiumModeEnabled = prefs[Keys.BOT_PALLADIUM_MODE] ?: dBot.palladiumModeEnabled,
            fleeEnabled = prefs[Keys.BOT_FLEE_ENABLED] ?: dBot.fleeEnabled,
            autoRespawnEnabled = prefs[Keys.BOT_AUTO_RESPAWN] ?: dBot.autoRespawnEnabled,
            reconnectRecoveryEnabled = prefs[Keys.BOT_RECONNECT_RECOVERY] ?: dBot.reconnectRecoveryEnabled,
            ammoSwitchEnabled = prefs[Keys.BOT_AMMO_SWITCH] ?: dBot.ammoSwitchEnabled,
            configSwitchEnabled = prefs[Keys.BOT_CONFIG_SWITCH] ?: dBot.configSwitchEnabled,
            repairButtonEnabled = prefs[Keys.BOT_REPAIR_BTN_ENABLED] ?: dBot.repairButtonEnabled,
            portalDetectionEnabled = prefs[Keys.BOT_PORTAL_DETECTION] ?: dBot.portalDetectionEnabled,
            autoJumpToTargetMap = prefs[Keys.BOT_AUTO_JUMP] ?: dBot.autoJumpToTargetMap,
            targetMapLabel = prefs[Keys.BOT_TARGET_MAP] ?: dBot.targetMapLabel,
            questQuotaEnabled = prefs[Keys.BOT_QUEST_QUOTA_ENABLED] ?: dBot.questQuotaEnabled,
            questQuotaType = questType,
            questQuotaTargetValue = (prefs[Keys.BOT_QUEST_QUOTA_TARGET] ?: dBot.questQuotaTargetValue).coerceIn(1, 5000),
            questQuotaNextMap = prefs[Keys.BOT_QUEST_QUOTA_NEXT_MAP] ?: dBot.questQuotaNextMap,
            workRestCycleEnabled = prefs[Keys.BOT_WORK_REST_ENABLED] ?: dBot.workRestCycleEnabled,
            workMinutes = (prefs[Keys.BOT_WORK_MINUTES] ?: dBot.workMinutes).coerceIn(1, 180),
            restMinutes = (prefs[Keys.BOT_REST_MINUTES] ?: dBot.restMinutes).coerceIn(1, 60),
            showTapFlash = prefs[Keys.BOT_TAP_FLASH] ?: dBot.showTapFlash,
            yOffsetPx = npcOcrConfig.yOffsetPx,
            tapDurationMs = npcOcrConfig.tapDurationMs,
            minTapCooldownMs = npcOcrConfig.tapCooldownMs.coerceAtLeast(250),
            patrolIntervalMs = prefs[Keys.BOT_PATROL_INTERVAL] ?: dBot.patrolIntervalMs,
            attackReTapMs = prefs[Keys.BOT_ATTACK_RETAP] ?: dBot.attackReTapMs,
            radiationMarginFraction = prefs[Keys.BOT_RADIATION_MARGIN] ?: dBot.radiationMarginFraction,
            fleeHpPercent = prefs[Keys.BOT_FLEE_HP] ?: dBot.fleeHpPercent,
            repairResumeHpPercent = prefs[Keys.BOT_RESUME_HP] ?: dBot.repairResumeHpPercent,
            minimapLeft = prefs[Keys.BOT_MM_LEFT] ?: dBot.minimapLeft,
            minimapTop = prefs[Keys.BOT_MM_TOP] ?: dBot.minimapTop,
            minimapRight = prefs[Keys.BOT_MM_RIGHT] ?: dBot.minimapRight,
            minimapBottom = prefs[Keys.BOT_MM_BOTTOM] ?: dBot.minimapBottom,
            fireButtonX = prefs[Keys.BOT_FIRE_X] ?: dBot.fireButtonX,
            fireButtonY = prefs[Keys.BOT_FIRE_Y] ?: dBot.fireButtonY,
            collectButtonX = prefs[Keys.BOT_COLLECT_X] ?: dBot.collectButtonX,
            collectButtonY = prefs[Keys.BOT_COLLECT_Y] ?: dBot.collectButtonY,
            useCollectButton = prefs[Keys.BOT_USE_COLLECT_BTN] ?: dBot.useCollectButton,
            joystickX = prefs[Keys.BOT_JOY_X] ?: dBot.joystickX,
            joystickY = prefs[Keys.BOT_JOY_Y] ?: dBot.joystickY,
            joystickRadiusNorm = prefs[Keys.BOT_JOY_R] ?: dBot.joystickRadiusNorm,
            hpBarLeft = prefs[Keys.BOT_HP_LEFT] ?: dBot.hpBarLeft,
            hpBarTop = prefs[Keys.BOT_HP_TOP] ?: dBot.hpBarTop,
            hpBarRight = prefs[Keys.BOT_HP_RIGHT] ?: dBot.hpBarRight,
            hpBarBottom = prefs[Keys.BOT_HP_BOTTOM] ?: dBot.hpBarBottom,
            jumpButtonX = prefs[Keys.BOT_JUMP_X] ?: dBot.jumpButtonX,
            jumpButtonY = prefs[Keys.BOT_JUMP_Y] ?: dBot.jumpButtonY,
        )
        val learnedPortals = LearnedPortalRoute.decodeList(prefs[Keys.LEARNED_PORTALS_JSON])
        val learnedBoxes = LearnedBoxPrototype.decodeList(prefs[Keys.LEARNED_BOXES_JSON])
        val dAi = AiConfig.userSelectableInitial()
        val aiConfig = AiConfig(
            aiEnabled = prefs[Keys.AI_ENABLED] ?: dAi.aiEnabled,
            adaptiveTurboEnabled = prefs[Keys.AI_ADAPTIVE_TURBO] ?: dAi.adaptiveTurboEnabled,
            predictiveFleeEnabled = prefs[Keys.AI_PREDICTIVE_FLEE] ?: dAi.predictiveFleeEnabled,
            radiationVisionEnabled = prefs[Keys.AI_RADIATION_VISION] ?: dAi.radiationVisionEnabled,
            smartSectorEnabled = prefs[Keys.AI_SMART_SECTOR] ?: dAi.smartSectorEnabled,
            autoLaserAdviceEnabled = prefs[Keys.AI_AUTO_LASER_ADVICE] ?: dAi.autoLaserAdviceEnabled,
            liquidGlassBlurEnabled = prefs[Keys.LIQUID_GLASS_BLUR] ?: dAi.liquidGlassBlurEnabled,
        )
        PersistedSettings(
            mode = mode,
            config = config,
            interactionConfig = interactionConfig,
            npcTargets = npcTargets,
            npcOcrConfig = npcOcrConfig,
            botConfig = botConfig,
            aiConfig = aiConfig,
            learnedPortalRoutes = learnedPortals,
            learnedBoxes = learnedBoxes,
            featureSetupConfirmed = featureSetupConfirmed && useNewCalibration,
            askFeaturesOnLaunch = askFeaturesOnLaunch,
        )
    }

    suspend fun saveMode(mode: AssistantMode) {
        context.assistantDataStore.edit { prefs ->
            prefs[Keys.MODE] = mode.name
        }
    }

    suspend fun saveConfig(config: VisionConfig) {
        context.assistantDataStore.edit { prefs ->
            prefs[Keys.ANALYSIS_WIDTH] = config.analysisWidth
            prefs[Keys.TARGET_FPS] = config.targetFps
            prefs[Keys.MIN_GRAY_LUM] = config.minGrayLuminance
            prefs[Keys.WHITE_LUM] = config.whiteLuminanceThreshold
            prefs[Keys.MAX_SATURATION] = config.maxColorSaturation
            prefs[Keys.MIN_CONFIDENCE] = config.minConfidence
            prefs[Keys.MIN_RADIUS] = config.minRadiusNorm
            prefs[Keys.MAX_RADIUS] = config.maxRadiusNorm
            prefs[Keys.ANCHOR_X] = config.anchorX
            prefs[Keys.ANCHOR_Y] = config.anchorY
            prefs[Keys.DISTANCE_WEIGHT] = config.distanceWeight
            prefs[Keys.CONFIDENCE_WEIGHT] = config.confidenceWeight
            prefs[Keys.WHITE_BONUS] = config.whitePriorityBonus
            prefs[Keys.MAX_MISSED] = config.maxMissedFrames
            prefs[Keys.SHOW_BOXES] = config.showBoundingBoxes
            prefs[Keys.SHOW_LABELS] = config.showLabels
            prefs[Keys.SHOW_VECTORS] = config.showVelocityVectors
            prefs[Keys.SHOW_ANCHOR] = config.showAnchorAndVector
            prefs[Keys.SHOW_MASK] = config.showDetectionMask
            prefs[Keys.SHOW_UI_ELEMENTS] = config.showUiElements
            prefs[Keys.AUTO_SHIP_ANCHOR] = config.useAutoShipAnchor
            prefs[Keys.AUTO_LAUNCH_GAME] = config.autoLaunchGameOnStart
        }
    }

    suspend fun saveInteractionConfig(config: InteractionConfig) {
        context.assistantDataStore.edit { prefs ->
            prefs[Keys.GESTURE_DURATION_MS] = config.gestureDurationMs
            prefs[Keys.MOVEMENT_SENSITIVITY] = config.movementSensitivity
            prefs[Keys.GESTURE_COOLDOWN_MS] = config.cooldownMs
            prefs[Keys.MIN_DISPLACEMENT_PX] = config.minDisplacementPx
            prefs[Keys.MIN_TARGET_CONF_GESTURE] = config.minTargetConfidence
        }
    }

    suspend fun saveNpcTargets(targets: List<NpcTargetEntry>) {
        context.assistantDataStore.edit { prefs ->
            prefs[Keys.NPC_TARGETS_JSON] = NpcTargetEntry.encodeList(targets)
        }
    }

    suspend fun saveNpcOcrConfig(config: NpcOcrConfig) {
        context.assistantDataStore.edit { prefs ->
            prefs[Keys.TARGETING_MODE] = config.targetingMode.name
            prefs[Keys.NPC_Y_OFFSET_PX] = config.yOffsetPx
            prefs[Keys.NPC_TAP_COOLDOWN_MS] = config.tapCooldownMs
            prefs[Keys.NPC_TAP_DURATION_MS] = config.tapDurationMs
        }
    }

    suspend fun saveBotConfig(config: BotConfig) {
        context.assistantDataStore.edit { prefs ->
            prefs[Keys.BOT_ENABLED] = config.botEnabled
            prefs[Keys.BOT_PATROL_ENABLED] = config.patrolEnabled
            prefs[Keys.BOT_HUNT_NPC_ENABLED] = config.huntNpcsEnabled
            prefs[Keys.BOT_VISUAL_FALLBACK] = config.useVisualEnemyFallback
            prefs[Keys.BOT_COLLECT_ENABLED] = config.collectBoxesEnabled
            prefs[Keys.BOT_COLLECT_BONUS] = config.collectBonusEnabled
            prefs[Keys.BOT_COLLECT_GIFT] = config.collectGiftEnabled
            prefs[Keys.BOT_COLLECT_PALLADIUM] = config.collectPalladiumEnabled
            prefs[Keys.BOT_AUTO_FIRE] = config.autoFireEnabled
            prefs[Keys.BOT_ORBIT_ENABLED] = config.orbitEnabled
            prefs[Keys.BOT_BOSS_KITING] = config.bossKitingEnabled
            prefs[Keys.BOT_PALLADIUM_MODE] = config.palladiumModeEnabled
            prefs[Keys.BOT_FLEE_ENABLED] = config.fleeEnabled
            prefs[Keys.BOT_AUTO_RESPAWN] = config.autoRespawnEnabled
            prefs[Keys.BOT_RECONNECT_RECOVERY] = config.reconnectRecoveryEnabled
            prefs[Keys.BOT_AMMO_SWITCH] = config.ammoSwitchEnabled
            prefs[Keys.BOT_CONFIG_SWITCH] = config.configSwitchEnabled
            prefs[Keys.BOT_REPAIR_BTN_ENABLED] = config.repairButtonEnabled
            prefs[Keys.BOT_TAP_FLASH] = config.showTapFlash
            prefs[Keys.BOT_PATROL_INTERVAL] = config.patrolIntervalMs
            prefs[Keys.BOT_ATTACK_RETAP] = config.attackReTapMs
            prefs[Keys.BOT_RADIATION_MARGIN] = config.radiationMarginFraction
            prefs[Keys.BOT_FLEE_HP] = config.fleeHpPercent
            prefs[Keys.BOT_RESUME_HP] = config.repairResumeHpPercent
            prefs[Keys.BOT_MM_LEFT] = config.minimapLeft
            prefs[Keys.BOT_MM_TOP] = config.minimapTop
            prefs[Keys.BOT_MM_RIGHT] = config.minimapRight
            prefs[Keys.BOT_MM_BOTTOM] = config.minimapBottom
            prefs[Keys.BOT_FIRE_X] = config.fireButtonX
            prefs[Keys.BOT_FIRE_Y] = config.fireButtonY
            prefs[Keys.BOT_JOY_X] = config.joystickX
            prefs[Keys.BOT_JOY_Y] = config.joystickY
            prefs[Keys.BOT_JOY_R] = config.joystickRadiusNorm
            prefs[Keys.BOT_HP_LEFT] = config.hpBarLeft
            prefs[Keys.BOT_HP_TOP] = config.hpBarTop
            prefs[Keys.BOT_HP_RIGHT] = config.hpBarRight
            prefs[Keys.BOT_HP_BOTTOM] = config.hpBarBottom
            prefs[Keys.BOT_PORTAL_DETECTION] = config.portalDetectionEnabled
            prefs[Keys.BOT_AUTO_JUMP] = config.autoJumpToTargetMap
            prefs[Keys.BOT_TARGET_MAP] = config.targetMapLabel
            prefs[Keys.BOT_QUEST_QUOTA_ENABLED] = config.questQuotaEnabled
            prefs[Keys.BOT_QUEST_QUOTA_TYPE] = config.questQuotaType.name
            prefs[Keys.BOT_QUEST_QUOTA_TARGET] = config.questQuotaTargetValue
            prefs[Keys.BOT_QUEST_QUOTA_NEXT_MAP] = config.questQuotaNextMap
            prefs[Keys.BOT_WORK_REST_ENABLED] = config.workRestCycleEnabled
            prefs[Keys.BOT_WORK_MINUTES] = config.workMinutes
            prefs[Keys.BOT_REST_MINUTES] = config.restMinutes
            prefs[Keys.BOT_JUMP_X] = config.jumpButtonX
            prefs[Keys.BOT_JUMP_Y] = config.jumpButtonY
            prefs[Keys.BOT_COLLECT_X] = config.collectButtonX
            prefs[Keys.BOT_COLLECT_Y] = config.collectButtonY
            prefs[Keys.BOT_USE_COLLECT_BTN] = config.useCollectButton
            prefs[Keys.BOT_CALIBRATION_VERSION] = BotConfig.CURRENT_CALIBRATION_VERSION
            prefs[Keys.NPC_Y_OFFSET_PX] = config.yOffsetPx
            prefs[Keys.NPC_TAP_DURATION_MS] = config.tapDurationMs
            prefs[Keys.NPC_TAP_COOLDOWN_MS] = config.minTapCooldownMs
        }
    }

    suspend fun saveLearnedPortals(routes: List<LearnedPortalRoute>) {
        context.assistantDataStore.edit { prefs ->
            prefs[Keys.LEARNED_PORTALS_JSON] = LearnedPortalRoute.encodeList(routes)
        }
    }

    suspend fun saveLearnedBoxes(boxes: List<LearnedBoxPrototype>) {
        context.assistantDataStore.edit { prefs ->
            prefs[Keys.LEARNED_BOXES_JSON] = LearnedBoxPrototype.encodeList(boxes)
        }
    }

    suspend fun migrateBotCalibrationIfNeeded() {
        val dBot = BotConfig.userSelectableInitial()
        val dAi = AiConfig.userSelectableInitial()
        context.assistantDataStore.edit { prefs ->
            val currentVersion = prefs[Keys.BOT_CALIBRATION_VERSION] ?: 0
            if (currentVersion < BotConfig.CURRENT_CALIBRATION_VERSION) {
                if (currentVersion < 4) {
                    prefs[Keys.BOT_MM_LEFT] = dBot.minimapLeft
                    prefs[Keys.BOT_MM_TOP] = dBot.minimapTop
                    prefs[Keys.BOT_MM_RIGHT] = dBot.minimapRight
                    prefs[Keys.BOT_MM_BOTTOM] = dBot.minimapBottom
                    prefs[Keys.BOT_FIRE_X] = dBot.fireButtonX
                    prefs[Keys.BOT_FIRE_Y] = dBot.fireButtonY
                    prefs[Keys.BOT_JOY_X] = dBot.joystickX
                    prefs[Keys.BOT_JOY_Y] = dBot.joystickY
                    prefs[Keys.BOT_JOY_R] = dBot.joystickRadiusNorm
                    prefs[Keys.BOT_HP_LEFT] = dBot.hpBarLeft
                    prefs[Keys.BOT_HP_TOP] = dBot.hpBarTop
                    prefs[Keys.BOT_HP_RIGHT] = dBot.hpBarRight
                    prefs[Keys.BOT_HP_BOTTOM] = dBot.hpBarBottom
                    prefs[Keys.BOT_PATROL_INTERVAL] = dBot.patrolIntervalMs
                    prefs[Keys.BOT_ATTACK_RETAP] = dBot.attackReTapMs
                    prefs[Keys.BOT_RADIATION_MARGIN] = dBot.radiationMarginFraction
                }
                if (currentVersion < 5) {
                    prefs[Keys.BOT_COLLECT_X] = dBot.collectButtonX
                    prefs[Keys.BOT_COLLECT_Y] = dBot.collectButtonY
                    prefs[Keys.BOT_USE_COLLECT_BTN] = dBot.useCollectButton
                }
                if (currentVersion < 6) {
                    // Reset feature modules to user-selectable OFF once on migration to v6
                    // so every feature is explicitly chosen by the user on startup.
                    prefs[Keys.BOT_PATROL_ENABLED] = dBot.patrolEnabled
                    prefs[Keys.BOT_HUNT_NPC_ENABLED] = dBot.huntNpcsEnabled
                    prefs[Keys.BOT_VISUAL_FALLBACK] = dBot.useVisualEnemyFallback
                    prefs[Keys.BOT_COLLECT_ENABLED] = dBot.collectBoxesEnabled
                    prefs[Keys.BOT_AUTO_FIRE] = dBot.autoFireEnabled
                    prefs[Keys.BOT_ORBIT_ENABLED] = dBot.orbitEnabled
                    prefs[Keys.BOT_FLEE_ENABLED] = dBot.fleeEnabled
                    prefs[Keys.BOT_AUTO_RESPAWN] = dBot.autoRespawnEnabled
                    prefs[Keys.BOT_AMMO_SWITCH] = dBot.ammoSwitchEnabled
                    prefs[Keys.BOT_CONFIG_SWITCH] = dBot.configSwitchEnabled
                    prefs[Keys.BOT_REPAIR_BTN_ENABLED] = dBot.repairButtonEnabled
                    prefs[Keys.BOT_PORTAL_DETECTION] = dBot.portalDetectionEnabled
                    prefs[Keys.BOT_AUTO_JUMP] = dBot.autoJumpToTargetMap
                    prefs[Keys.BOT_TARGET_MAP] = dBot.targetMapLabel
                    prefs[Keys.AI_ENABLED] = dAi.aiEnabled
                    prefs[Keys.AI_ADAPTIVE_TURBO] = dAi.adaptiveTurboEnabled
                    prefs[Keys.AI_PREDICTIVE_FLEE] = dAi.predictiveFleeEnabled
                    prefs[Keys.AI_RADIATION_VISION] = dAi.radiationVisionEnabled
                    prefs[Keys.AI_SMART_SECTOR] = dAi.smartSectorEnabled
                    prefs[Keys.AI_AUTO_LASER_ADVICE] = dAi.autoLaserAdviceEnabled
                    prefs[Keys.BOT_FEATURES_CONFIRMED] = false
                }
                prefs[Keys.BOT_CALIBRATION_VERSION] = BotConfig.CURRENT_CALIBRATION_VERSION
            }
        }
    }

    suspend fun saveFeatureSelection(
        botConfig: BotConfig,
        aiConfig: AiConfig,
        askOnLaunch: Boolean,
    ) {
        saveBotConfig(botConfig)
        saveAiConfig(aiConfig)
        context.assistantDataStore.edit { prefs ->
            prefs[Keys.BOT_FEATURES_CONFIRMED] = true
            prefs[Keys.ASK_FEATURES_ON_LAUNCH] = askOnLaunch
        }
    }

    suspend fun saveAiConfig(config: AiConfig) {
        context.assistantDataStore.edit { prefs ->
            prefs[Keys.AI_ENABLED] = config.aiEnabled
            prefs[Keys.AI_ADAPTIVE_TURBO] = config.adaptiveTurboEnabled
            prefs[Keys.AI_PREDICTIVE_FLEE] = config.predictiveFleeEnabled
            prefs[Keys.AI_RADIATION_VISION] = config.radiationVisionEnabled
            prefs[Keys.AI_SMART_SECTOR] = config.smartSectorEnabled
            prefs[Keys.AI_AUTO_LASER_ADVICE] = config.autoLaserAdviceEnabled
            prefs[Keys.LIQUID_GLASS_BLUR] = config.liquidGlassBlurEnabled
        }
    }

    suspend fun resetDefaults() {
        context.assistantDataStore.edit { prefs ->
            prefs.clear()
        }
    }
}
