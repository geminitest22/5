package com.example.bot

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Reactive process-local state bus shared between ScreenCaptureService,
 * FloatingBotOverlayService, and the Compose dashboard UI.
 */
object BotStateBus {

    private val _config = MutableStateFlow(BotConfig.userSelectableInitial())
    val config: StateFlow<BotConfig> = _config.asStateFlow()

    private val _telemetry = MutableStateFlow(BotTelemetry())
    val telemetry: StateFlow<BotTelemetry> = _telemetry.asStateFlow()

    private val _tapFlash = MutableStateFlow<TapFlashEvent?>(null)
    val tapFlash: StateFlow<TapFlashEvent?> = _tapFlash.asStateFlow()

    @Volatile private var tapSeq = 0L
    private val earningsTracker = EarningsTracker()
    private val questQuotaTracker = QuestQuotaTracker()

    fun updateConfig(newConfig: BotConfig) {
        _config.value = newConfig
    }

    fun updateConfig(transform: (BotConfig) -> BotConfig) {
        _config.update(transform)
    }

    fun setOverlayRunning(running: Boolean) {
        _telemetry.update { it.copy(isOverlayRunning = running, isCalibratingOverlay = if (!running) false else it.isCalibratingOverlay) }
    }

    fun setCalibratingOverlay(calibrating: Boolean) {
        _telemetry.update { it.copy(isCalibratingOverlay = calibrating) }
    }

    fun updateVisualEnemyHit(hit: VisualEnemyHit?) {
        _telemetry.update { it.copy(visualEnemyHit = hit) }
    }

    fun updateBonusBoxHit(hit: BonusBoxHit?) {
        _telemetry.update { it.copy(bonusBoxHit = hit) }
    }

    fun updatePlayerHpPercent(hpPercent: Int?) {
        _telemetry.update { curr ->
            if (curr.playerHpPercent == hpPercent) curr
            else curr.copy(playerHpPercent = hpPercent)
        }
    }

    fun updatePortalTelemetry(
        currentMapName: String?,
        portals: List<PortalDetection>,
    ) {
        val cfg = _config.value
        _telemetry.update { curr ->
            val nextMap = currentMapName ?: curr.currentMapName
            val nextRoute = if (cfg.portalDetectionEnabled && cfg.autoJumpToTargetMap && cfg.targetMapLabel.isNotBlank()) {
                SpaceAcesMapNavigator.computeRoute(nextMap, cfg.targetMapLabel).summary
            } else {
                null
            }
            if (curr.currentMapName == nextMap &&
                curr.detectedPortals == portals &&
                curr.activeRouteSummary == nextRoute
            ) {
                curr
            } else {
                curr.copy(
                    currentMapName = nextMap,
                    activeRouteSummary = nextRoute,
                    detectedPortals = portals,
                    portalCount = portals.size,
                )
            }
        }
    }

    fun updateEarnings(earnings: EarningsTelemetry) {
        _telemetry.update { curr ->
            if (curr.earnings == earnings) curr else curr.copy(earnings = earnings)
        }
    }

    fun ingestOcrEarnings(
        parsedRewards: List<com.example.ocr.ParsedRewardEvent>,
        killRewardTimestampMs: Long,
        boxRewardTimestampMs: Long,
        nowMs: Long = System.currentTimeMillis(),
    ): EarningsTelemetry {
        val next = earningsTracker.ingest(
            rewards = parsedRewards,
            killRewardTimestampMs = killRewardTimestampMs,
            boxRewardTimestampMs = boxRewardTimestampMs,
            nowMs = nowMs,
        )
        updateEarnings(next)
        return next
    }

    fun refreshEarningsRates(nowMs: Long = System.currentTimeMillis()): EarningsTelemetry {
        val next = earningsTracker.snapshot(nowMs)
        updateEarnings(next)
        return next
    }

    fun resetEarnings(nowMs: Long = System.currentTimeMillis()) {
        val fresh = earningsTracker.reset(nowMs)
        questQuotaTracker.reset()
        updateEarnings(fresh)
    }

    fun evaluateQuestQuota(
        nowMs: Long,
        config: BotConfig,
    ): QuestEvaluation = questQuotaTracker.evaluate(
        nowMs = nowMs,
        config = config,
        earnings = _telemetry.value.earnings,
    )

    fun updateLearnedPortalCount(count: Int) {
        _telemetry.update { curr ->
            if (curr.learnedPortalCount == count) curr else curr.copy(learnedPortalCount = count)
        }
    }

    fun updateQuestAndCycleTelemetry(
        questLabel: String?,
        questRatio: Float,
        cycleLabel: String?,
        savedReturnMap: String? = null,
    ) {
        _telemetry.update { curr ->
            if (curr.questProgressLabel == questLabel &&
                curr.questProgressRatio == questRatio &&
                curr.cycleStatusLabel == cycleLabel &&
                curr.savedReturnMap == savedReturnMap
            ) {
                curr
            } else {
                curr.copy(
                    questProgressLabel = questLabel,
                    questProgressRatio = questRatio.coerceIn(0f, 1f),
                    cycleStatusLabel = cycleLabel,
                    savedReturnMap = savedReturnMap,
                )
            }
        }
    }

    fun updateState(state: BotState, reason: String) {
        _telemetry.update { curr ->
            if (curr.state == state && curr.statusReason == reason) curr
            else curr.copy(state = state, statusReason = reason)
        }
    }

    fun appendLog(tag: String, message: String, nowMs: Long = System.currentTimeMillis()) {
        val timeTag = try {
            SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(nowMs))
        } catch (_: Exception) {
            ""
        }
        val entry = "$timeTag [$tag] $message"
        _telemetry.update { curr ->
            curr.copy(recentLogs = (listOf(entry) + curr.recentLogs).take(8))
        }
    }

    fun recordAction(
        state: BotState,
        kind: BotActionKind,
        reason: String,
        xNorm: Float,
        yNorm: Float,
        nowMs: Long,
        endXNorm: Float? = null,
        endYNorm: Float? = null,
        activeNpcName: String? = null,
        activeAmmoSlot: Int? = null,
    ) {
        val seq = ++tapSeq
        val flash = TapFlashEvent(
            xNorm = xNorm.coerceIn(0f, 1f),
            yNorm = yNorm.coerceIn(0f, 1f),
            kind = kind,
            timestampMs = nowMs,
            seq = seq,
            endXNorm = endXNorm?.coerceIn(0f, 1f),
            endYNorm = endYNorm?.coerceIn(0f, 1f),
        )
        _tapFlash.value = flash

        val timeTag = try {
            SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(nowMs))
        } catch (_: Exception) {
            ""
        }
        val entry = "$timeTag [${kind.label}] $reason"

        _telemetry.update { curr ->
            val updatedLogs = (listOf(entry) + curr.recentLogs).take(8)
            curr.copy(
                state = state,
                statusReason = reason,
                lastActionLabel = "${kind.label} • (${String.format(Locale.US, "%.2f, %.2f", xNorm, yNorm)})",
                totalTaps = curr.totalTaps + 1L,
                patrolCount = curr.patrolCount + if (kind == BotActionKind.PATROL_MINIMAP || kind == BotActionKind.PATROL_JOYSTICK) 1L else 0L,
                lockCount = curr.lockCount + if (kind == BotActionKind.OCR_LOCK || kind == BotActionKind.VISUAL_LOCK) 1L else 0L,
                attackCount = curr.attackCount + if (kind == BotActionKind.FIRE_BUTTON) 1L else 0L,
                orbitCount = curr.orbitCount + if (kind == BotActionKind.ORBIT_DRAG) 1L else 0L,
                fleeCount = curr.fleeCount + if (kind == BotActionKind.FLEE_MINIMAP) 1L else 0L,
                respawnCount = curr.respawnCount + if (kind == BotActionKind.RESPAWN_TAP) 1L else 0L,
                collectCount = curr.collectCount + if (kind == BotActionKind.COLLECT || kind == BotActionKind.COLLECT_TAP) 1L else 0L,
                portalJumpCount = curr.portalJumpCount + if (kind == BotActionKind.PORTAL_JUMP) 1L else 0L,
                activeNpcName = activeNpcName ?: curr.activeNpcName,
                activeAmmoSlot = activeAmmoSlot ?: curr.activeAmmoSlot,
                lastTapEvent = flash,
                recentLogs = updatedLogs,
            )
        }
    }

    fun resetCounters() {
        _telemetry.update {
            it.copy(
                totalTaps = 0L,
                patrolCount = 0L,
                lockCount = 0L,
                attackCount = 0L,
                orbitCount = 0L,
                fleeCount = 0L,
                respawnCount = 0L,
                collectCount = 0L,
                portalJumpCount = 0L,
                activeNpcName = null,
                recentLogs = emptyList(),
                lastActionLabel = "—",
            )
        }
    }
}
