package com.example.bot

import androidx.compose.runtime.Immutable

enum class BotState(val label: String) {
    IDLE("HAZIR"),
    PATROL("DEVRİYE"),
    LOCKING("KİLİTLENİYOR"),
    ATTACKING("SALDIRI"),
    FLEEING("SPEEDSIDE / REP"),
    COLLECTING("KARGO/ALTIN"),
    TRAVELING("PORTAL GEÇİŞ"),
    RESPAWNING("DİRİLİYOR"),
    PAUSED("DURAKLATILDI"),
    STOPPED("DURDURULDU"),
}

enum class BotActionKind(val label: String) {
    OCR_LOCK("OCR NPC"),
    VISUAL_LOCK("NPC KIRMIZI"),
    FIRE_BUTTON("ATEŞ"),
    ORBIT_DRAG("ÇEMBER"),
    FLEE_MINIMAP("KAÇIŞ"),
    AMMO_SWITCH("LAZER MERMİ"),
    CONFIG_SWITCH("BATTLESIDE/SPEEDSIDE"),
    REPAIR_TAP("REP-4"),
    RESPAWN_TAP("DİRİLME"),
    COLLECT("ALTIN/KARGO"),
    COLLECT_TAP("TOPLA"),
    PATROL_MINIMAP("MİNİMAP"),
    PATROL_JOYSTICK("JOY DEVRİYE"),
    PORTAL_MOVE("PORTAL"),
    PORTAL_JUMP("ATLA"),
}

/**
 * Official Space Aces laser ammunition tiers (source: wiki.space-aces.com Laser Ammo page).
 */
object SpaceAcesLaserAmmo {
    fun nameForSlot(slot: Int): String = when (slot.coerceIn(1, 4)) {
        1 -> "LPC-11"
        2 -> "PCC-25"
        3 -> "PCC-50"
        else -> "QRB-101"
    }

    fun shortLabelForSlot(slot: Int): String = when (slot.coerceIn(1, 4)) {
        1 -> "LPC-11 (x1)"
        2 -> "PCC-25 (x2)"
        3 -> "PCC-50 (x3)"
        else -> "QRB-101 (x4)"
    }
}

enum class QuestQuotaType(val label: String, val unit: String) {
    NPC_KILLS("NPC Kes", "NPC"),
    BOX_COLLECTS("Kutu Topla", "Kutu"),
    DURATION_MINUTES("Süre", "dk"),
}

/**
 * Persistent configuration for the DarkBot / EBG Bot-style mobile state machine.
 * Regions are normalized (0..1) relative to the live landscape game screen so the
 * user can calibrate Minimap, Fire Button, Left Joystick, Collect Button, and HP Bar
 * directly over Space Aces.
 */
@Immutable
data class BotConfig(
    val botEnabled: Boolean = true,
    val patrolEnabled: Boolean = true,
    val huntNpcsEnabled: Boolean = true,
    val useVisualEnemyFallback: Boolean = true,
    val collectBoxesEnabled: Boolean = true,
    val collectBonusEnabled: Boolean = true,
    val collectGiftEnabled: Boolean = true,
    val collectPalladiumEnabled: Boolean = true,
    val autoFireEnabled: Boolean = true,
    val orbitEnabled: Boolean = true,
    val bossKitingEnabled: Boolean = false,
    val palladiumModeEnabled: Boolean = false,
    val fleeEnabled: Boolean = true,
    val autoRespawnEnabled: Boolean = true,
    val reconnectRecoveryEnabled: Boolean = false,
    val ammoSwitchEnabled: Boolean = false,
    val configSwitchEnabled: Boolean = false,
    val repairButtonEnabled: Boolean = false,
    val portalDetectionEnabled: Boolean = true,
    val autoJumpToTargetMap: Boolean = false,
    val targetMapLabel: String = "",
    val questQuotaEnabled: Boolean = false,
    val questQuotaType: QuestQuotaType = QuestQuotaType.NPC_KILLS,
    val questQuotaTargetValue: Int = 15,
    val questQuotaNextMap: String = "M-2",
    val workRestCycleEnabled: Boolean = false,
    val workMinutes: Int = 45,
    val restMinutes: Int = 5,
    val showTapFlash: Boolean = true,
    val yOffsetPx: Int = -45,
    val tapDurationMs: Int = 65,
    val minTapCooldownMs: Int = 280,
    val patrolIntervalMs: Int = 7000,
    val noTargetPatrolDelayMs: Int = 3200,
    val attackReTapMs: Int = 3500,
    val orbitDragDurationMs: Int = 260,
    val orbitIntervalMs: Int = 650,
    val lockHoldMs: Int = 2600,
    val targetClearConfirmMs: Int = 2600,
    val boxCollectHoldMs: Int = 3800,
    val radiationMarginFraction: Float = 0.22f,
    val fleeHpPercent: Int = 35,
    val repairResumeHpPercent: Int = 85,
    // Calibrated Minimap patrol area (normalized 0..1) — Space Aces top-right radar (M-1)
    val minimapLeft: Float = 0.84f,
    val minimapTop: Float = 0.015f,
    val minimapRight: Float = 0.985f,
    val minimapBottom: Float = 0.25f,
    // Calibrated Fire / Laser button position (normalized 0..1) — Space Aces bottom-right button
    val fireButtonX: Float = 0.84f,
    val fireButtonY: Float = 0.68f,
    // Calibrated Collect Crate / Cargo button position (bottom-left of right control cluster)
    val collectButtonX: Float = 0.605f,
    val collectButtonY: Float = 0.76f,
    val useCollectButton: Boolean = true,
    // Calibrated Left Movement Joystick / D-pad center (for orbiting & flying to boxes)
    val joystickX: Float = 0.125f,
    val joystickY: Float = 0.61f,
    val joystickRadiusNorm: Float = 0.068f,
    // Calibrated Player HP Bar rect (top-left green HUD bar verified from Xiaomi 17T Pro recording)
    val hpBarLeft: Float = 0.045f,
    val hpBarTop: Float = 0.015f,
    val hpBarRight: Float = 0.145f,
    val hpBarBottom: Float = 0.048f,
    // Optional Speed/Attack Config toggle button, Repair button, Portal Jump button, and x1..x4 ammo slots
    val configButtonX: Float = 0.72f,
    val configButtonY: Float = 0.12f,
    val repairButtonX: Float = 0.72f,
    val repairButtonY: Float = 0.22f,
    val jumpButtonX: Float = 0.72f,
    val jumpButtonY: Float = 0.56f,
    val ammoSlot1X: Float = 0.63f,
    val ammoSlot1Y: Float = 0.82f,
    val ammoSlot2X: Float = 0.70f,
    val ammoSlot2Y: Float = 0.82f,
    val ammoSlot3X: Float = 0.77f,
    val ammoSlot3Y: Float = 0.82f,
    val ammoSlot4X: Float = 0.84f,
    val ammoSlot4Y: Float = 0.82f,
) {
    fun ammoSlotPosition(slot: Int): Pair<Float, Float> = when (slot.coerceIn(1, 4)) {
        1 -> ammoSlot1X to ammoSlot1Y
        2 -> ammoSlot2X to ammoSlot2Y
        3 -> ammoSlot3X to ammoSlot3Y
        else -> ammoSlot4X to ammoSlot4Y
    }

    fun hasAnyActiveModule(): Boolean =
        huntNpcsEnabled ||
            useVisualEnemyFallback ||
            collectBoxesEnabled ||
            patrolEnabled ||
            palladiumModeEnabled ||
            reconnectRecoveryEnabled ||
            questQuotaEnabled ||
            workRestCycleEnabled ||
            (portalDetectionEnabled && autoJumpToTargetMap && targetMapLabel.isNotBlank())

    fun activeFeatureCount(): Int {
        var count = 0
        if (huntNpcsEnabled || useVisualEnemyFallback) count++
        if (autoFireEnabled) count++
        if (orbitEnabled) count++
        if (bossKitingEnabled) count++
        if (collectBoxesEnabled) count++
        if (palladiumModeEnabled) count++
        if (patrolEnabled) count++
        if (fleeEnabled || repairButtonEnabled || autoRespawnEnabled) count++
        if (reconnectRecoveryEnabled) count++
        if (portalDetectionEnabled && (autoJumpToTargetMap && targetMapLabel.isNotBlank())) count++
        else if (portalDetectionEnabled) count++
        if (questQuotaEnabled) count++
        if (workRestCycleEnabled) count++
        if (ammoSwitchEnabled) count++
        return count
    }

    companion object {
        const val CURRENT_CALIBRATION_VERSION = 7

        fun userSelectableInitial(): BotConfig = BotConfig(
            botEnabled = true,
            patrolEnabled = false,
            huntNpcsEnabled = false,
            useVisualEnemyFallback = false,
            collectBoxesEnabled = false,
            collectBonusEnabled = true,
            collectGiftEnabled = true,
            collectPalladiumEnabled = true,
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

        /**
         * Clean collector-only mode that disables combat, auto-fire, orbit, and portal jumping
         * so there are zero stray taps while collecting Bonus, Hediye Paketi, and Palladium crates.
         */
        fun boxCollectorPreset(
            current: BotConfig,
            patrolWithMinimap: Boolean = false,
        ): BotConfig = current.copy(
            botEnabled = true,
            huntNpcsEnabled = false,
            useVisualEnemyFallback = false,
            autoFireEnabled = false,
            orbitEnabled = false,
            bossKitingEnabled = false,
            collectBoxesEnabled = true,
            collectBonusEnabled = true,
            collectGiftEnabled = true,
            collectPalladiumEnabled = true,
            useCollectButton = true,
            patrolEnabled = patrolWithMinimap,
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

        fun fullAutoPreset(current: BotConfig): BotConfig = current.copy(
            botEnabled = true,
            patrolEnabled = true,
            huntNpcsEnabled = true,
            useVisualEnemyFallback = true,
            collectBoxesEnabled = true,
            collectBonusEnabled = true,
            collectGiftEnabled = true,
            collectPalladiumEnabled = true,
            autoFireEnabled = true,
            orbitEnabled = true,
            bossKitingEnabled = true,
            fleeEnabled = true,
            autoRespawnEnabled = true,
            reconnectRecoveryEnabled = true,
            portalDetectionEnabled = true,
        )

        fun palladiumPreset(current: BotConfig): BotConfig = current.copy(
            botEnabled = true,
            palladiumModeEnabled = true,
            collectBoxesEnabled = true,
            collectPalladiumEnabled = true,
            useCollectButton = true,
            patrolEnabled = true,
            huntNpcsEnabled = false,
            useVisualEnemyFallback = false,
            autoFireEnabled = false,
            orbitEnabled = false,
            bossKitingEnabled = false,
            fleeEnabled = true,
            autoRespawnEnabled = true,
            reconnectRecoveryEnabled = true,
            portalDetectionEnabled = true,
            autoJumpToTargetMap = true,
            targetMapLabel = "B-4",
        )
    }
}

enum class BonusBoxKind(val shortLabel: String, val displayLabel: String) {
    BLUE_BONUS("BONUS", "Bonus Kutusu"),
    GIFT_BOX("HEDİYE", "Hediye Paketi"),
    GOLD_CARGO("KARGO", "Kargo"),
    PALLADIUM("PALLADIUM", "Palladium"),
}

@Immutable
data class BonusBoxHit(
    val centerX: Float,
    val centerY: Float,
    val widthNorm: Float,
    val heightNorm: Float,
    val confidence: Float,
    val kind: BonusBoxKind,
    val detectedAtMs: Long,
)

@Immutable
data class VisualEnemyHit(
    val centerX: Float,
    val centerY: Float,
    val widthNorm: Float,
    val heightNorm: Float,
    val confidence: Float,
    val detectedAtMs: Long,
    val isNameplate: Boolean = false,
)

@Immutable
data class TapFlashEvent(
    val xNorm: Float,
    val yNorm: Float,
    val kind: BotActionKind,
    val timestampMs: Long,
    val seq: Long,
    val endXNorm: Float? = null,
    val endYNorm: Float? = null,
)

@Immutable
data class BotTelemetry(
    val state: BotState = BotState.IDLE,
    val statusReason: String = "Bot beklemede",
    val lastActionLabel: String = "—",
    val totalTaps: Long = 0L,
    val patrolCount: Long = 0L,
    val lockCount: Long = 0L,
    val attackCount: Long = 0L,
    val orbitCount: Long = 0L,
    val fleeCount: Long = 0L,
    val respawnCount: Long = 0L,
    val collectCount: Long = 0L,
    val playerHpPercent: Int? = null,
    val activeNpcName: String? = null,
    val activeAmmoSlot: Int = 1,
    val currentMapName: String? = null,
    val activeRouteSummary: String? = null,
    val detectedPortals: List<PortalDetection> = emptyList(),
    val portalCount: Int = 0,
    val portalJumpCount: Long = 0L,
    val learnedPortalCount: Int = 0,
    val earnings: EarningsTelemetry = EarningsTelemetry(),
    val questProgressLabel: String? = null,
    val questProgressRatio: Float = 0f,
    val cycleStatusLabel: String? = null,
    val savedReturnMap: String? = null,
    val visualEnemyHit: VisualEnemyHit? = null,
    val bonusBoxHit: BonusBoxHit? = null,
    val lastTapEvent: TapFlashEvent? = null,
    val recentLogs: List<String> = emptyList(),
    val isOverlayRunning: Boolean = false,
    val isCalibratingOverlay: Boolean = false,
)
