package com.example.bot

import com.example.core.TargetLock
import com.example.interaction.ScreenGestureCommand
import com.example.ocr.NpcOcrDetection
import com.example.ocr.NpcTargetEntry
import com.example.ocr.RespawnPromptDetection
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

sealed interface BotTickDecision {
    data class Hold(val state: BotState, val reason: String) : BotTickDecision
    data class Act(
        val nextState: BotState,
        val kind: BotActionKind,
        val reason: String,
        val xNorm: Float,
        val yNorm: Float,
        val command: ScreenGestureCommand,
        val endXNorm: Float? = null,
        val endYNorm: Float? = null,
        val activeNpcName: String? = null,
        val activeAmmoSlot: Int? = null,
        val waypointIndex: Int? = null,
    ) : BotTickDecision
}

/**
 * Pure-Kotlin DarkBot / EBG Bot-style autonomous decision loop for Space Aces.
 *
 * Priority per tick:
 * 1. SAFETY / FLEE / REPAIR: If player HP% < fleeHpPercent (or OCR sees a fleeFrom=true boss),
 *    optionally switch to Speed Config, retreat to safe minimap corner, optionally tap Repair,
 *    and hold until HP% >= repairResumeHpPercent.
 * 2. OCR NPC Lock -> Ammo Slot Switch (optional) -> Fire Button -> Joystick Orbit Drag (circle).
 * 3. Visual Red NPC Nameplate / HP bar fallback -> Fire Button -> Joystick Orbit Drag (circle).
 * 4. Collect nearby white/gray spheres or bonus boxes.
 * 5. Patrol the calibrated top-right Minimap region so the ship never sits idle.
 */
class BotStateMachine {

    private var lastTargetSeenMs: Long = 0L
    private var lastPatrolMs: Long = 0L
    private var lastLockMs: Long = 0L
    private var lastFireMs: Long = 0L
    private var lastOrbitMs: Long = 0L
    private var lastFleeTapMs: Long = 0L
    private var lastRespawnTapMs: Long = 0L
    private var lastPortalTapMs: Long = 0L
    private var lastPortalJumpMs: Long = 0L
    private var lastPortalSteerMs: Long = 0L
    private var lastPortalSteerDurationMs: Long = 0L
    private var portalSweepIndex: Int = 0
    private var fleeStartedMs: Long = 0L
    private var isFleeing: Boolean = false
    private var isInSpeedsideConfig: Boolean = false
    private var sentFleeConfig: Boolean = false
    private var sentRepairTap: Boolean = false
    private var lastLockedLabel: String = ""
    private var lastAmmoSlot: Int = 1
    private var pendingImmediateFire: Boolean = false
    private var engagedTarget: Boolean = false
    private var engagedTargetName: String = ""
    private var engagedSinceMs: Long = 0L
    private var engagedLastSeenMs: Long = 0L
    private var engagedAmmoSlot: Int = 1
    private var engagedCircleEnabled: Boolean = true
    private var engagedCircleRadius: Float = 0.65f
    private var lastKillRewardSeenMs: Long = 0L
    private var lastBoxRewardSeenMs: Long = 0L
    private var lastNothingToCollectSeenMs: Long = 0L
    private var collectingBox: Boolean = false
    private var collectingBoxX: Float = 0f
    private var collectingBoxY: Float = 0f
    private var collectingBoxLabel: String = ""
    private var collectingBoxStartedMs: Long = 0L
    private var collectingBoxLastSeenMs: Long = 0L
    private var lastBoxSteerMs: Long = 0L
    private var lastBoxSteerDurationMs: Long = 0L
    private var lastBoxCollectTapMs: Long = 0L
    private var collectingTapSent: Boolean = false
    private var orbitAngleDeg: Double = 0.0
    private var patrolAngleDeg: Double = 0.0
    private var patrolWaypointIndex: Int = 0
    private var consecutivePatrolSteps: Int = 0

    // Boss Kiting state
    private var engagedIsBoss: Boolean = false
    private var engagedEnemyCenterX: Float = 0.50f
    private var engagedEnemyCenterY: Float = 0.51f
    private var engagedEnemyLastSeenPosMs: Long = 0L

    // Reconnect / Death Return-Map & AFK Stall recovery state
    private var lastKnownFarmMap: String? = null
    private var pendingReturnMap: String? = null
    private var waitingPostRecoveryRepair: Boolean = false
    private var lastProgressMs: Long = 0L
    private var lastStallNudgeMs: Long = 0L

    // Portal Memory tracking: last radar blip / corner targeted while traveling
    private var lastPortalMinimapU: Float? = null
    private var lastPortalMinimapV: Float? = null
    private var lastPortalNavActionMs: Long = 0L

    // Work-Rest scheduled session state
    private var cyclePhaseStartMs: Long = 0L
    private var cycleIsResting: Boolean = false
    private var cycleRetreatSent: Boolean = false

    // Interior patrol sweep kept away from Space Aces outer radiation borders (0.26..0.74)
    private val patrolWaypoints: List<Pair<Float, Float>> = listOf(
        0.28f to 0.30f,
        0.72f to 0.30f,
        0.74f to 0.52f,
        0.70f to 0.72f,
        0.30f to 0.72f,
        0.26f to 0.50f,
        0.50f to 0.50f,
    )

    private data class ResolvedBoxTarget(
        val x: Float,
        val y: Float,
        val label: String,
    )

    fun lastPortalApproachSample(): Triple<Float, Float, Long>? {
        val u = lastPortalMinimapU ?: return null
        val v = lastPortalMinimapV ?: return null
        return Triple(u, v, lastPortalNavActionMs)
    }

    fun savedReturnMapSnapshot(): String? = pendingReturnMap ?: lastKnownFarmMap

    fun cycleStatusSummary(nowMs: Long, config: BotConfig): String? {
        if (!config.workRestCycleEnabled) return null
        val phaseStart = cyclePhaseStartMs
        if (phaseStart == 0L) {
            return "Çalışma 0/${config.workMinutes} dk"
        }
        return if (cycleIsResting) {
            val restMs = config.restMinutes.coerceIn(1, 60) * 60_000L
            val remSec = ((restMs - (nowMs - phaseStart)).coerceAtLeast(0L) / 1000L)
            val m = remSec / 60L
            val s = remSec % 60L
            "Dinlenme • Kalan %02d:%02d".format(m, s)
        } else {
            val workMs = config.workMinutes.coerceIn(1, 180) * 60_000L
            val remSec = ((workMs - (nowMs - phaseStart)).coerceAtLeast(0L) / 1000L)
            val m = remSec / 60L
            val s = remSec % 60L
            "Çalışma • Mola %02d:%02d".format(m, s)
        }
    }

    private fun clearCombatLock() {
        engagedTarget = false
        engagedTargetName = ""
        engagedSinceMs = 0L
        engagedLastSeenMs = 0L
        engagedIsBoss = false
        engagedEnemyLastSeenPosMs = 0L
        pendingImmediateFire = false
        lastLockedLabel = ""
    }

    private fun clearBoxLock() {
        collectingBox = false
        collectingBoxX = 0f
        collectingBoxY = 0f
        collectingBoxLabel = ""
        collectingBoxStartedMs = 0L
        collectingBoxLastSeenMs = 0L
        lastBoxSteerMs = 0L
        lastBoxSteerDurationMs = 0L
        lastBoxCollectTapMs = 0L
        collectingTapSent = false
    }

    fun reset() {
        lastTargetSeenMs = 0L
        lastPatrolMs = 0L
        lastLockMs = 0L
        lastFireMs = 0L
        lastOrbitMs = 0L
        lastFleeTapMs = 0L
        lastRespawnTapMs = 0L
        lastPortalTapMs = 0L
        lastPortalJumpMs = 0L
        lastPortalSteerMs = 0L
        lastPortalSteerDurationMs = 0L
        portalSweepIndex = 0
        fleeStartedMs = 0L
        isFleeing = false
        isInSpeedsideConfig = false
        sentFleeConfig = false
        sentRepairTap = false
        lastAmmoSlot = 1
        lastKillRewardSeenMs = 0L
        lastBoxRewardSeenMs = 0L
        lastNothingToCollectSeenMs = 0L
        clearCombatLock()
        clearBoxLock()
        orbitAngleDeg = 0.0
        patrolAngleDeg = 0.0
        patrolWaypointIndex = 0
        consecutivePatrolSteps = 0
        lastKnownFarmMap = null
        pendingReturnMap = null
        waitingPostRecoveryRepair = false
        lastProgressMs = 0L
        lastStallNudgeMs = 0L
        lastPortalMinimapU = null
        lastPortalMinimapV = null
        lastPortalNavActionMs = 0L
        cyclePhaseStartMs = 0L
        cycleIsResting = false
        cycleRetreatSent = false
    }

    fun decide(
        nowMs: Long,
        config: BotConfig,
        serviceConnected: Boolean,
        isArmed: Boolean,
        isGestureInFlight: Boolean,
        lastDispatchMs: Long,
        ocrDetection: NpcOcrDetection?,
        visualEnemy: VisualEnemyHit?,
        collectibleTarget: TargetLock?,
        screenWidthPx: Int,
        screenHeightPx: Int,
        playerHpPercent: Int? = null,
        npcRules: List<NpcTargetEntry> = emptyList(),
        safeMarginFraction: Float = 0.025f,
        respawnPrompt: RespawnPromptDetection? = null,
        killRewardTimestampMs: Long = 0L,
        aiSuggestedFleeHpPercent: Int? = null,
        aiRadiationDanger: Boolean = false,
        aiRadiationEscapeX: Float = 0f,
        aiRadiationEscapeY: Float = 0f,
        aiPreferredWaypointIndex: Int? = null,
        aiOrbitScale: Float? = null,
        detectedPortals: List<PortalDetection> = emptyList(),
        currentMapName: String? = null,
        jumpPrompt: JumpPromptDetection? = null,
        bonusBoxHit: BonusBoxHit? = null,
        boxRewardTimestampMs: Long = 0L,
        nothingToCollectTimestampMs: Long = 0L,
    ): BotTickDecision {
        if (!config.botEnabled) {
            return BotTickDecision.Hold(BotState.STOPPED, "Bot anahtarı kapalı")
        }
        if (!serviceConnected) {
            return BotTickDecision.Hold(BotState.STOPPED, "Erişilebilirlik servisi kapalı")
        }
        if (!isArmed) {
            return BotTickDecision.Hold(BotState.PAUSED, "Bot duraklatıldı — Başlat'a dokunun")
        }
        if (screenWidthPx <= 0 || screenHeightPx <= 0) {
            return BotTickDecision.Hold(BotState.IDLE, "Ekran boyutu bekleniyor")
        }
        if (isGestureInFlight) {
            val holdState = when {
                isFleeing -> BotState.FLEEING
                collectingBox -> BotState.COLLECTING
                else -> BotState.LOCKING
            }
            return BotTickDecision.Hold(holdState, "Dokunma tamamlanıyor...")
        }

        val minCooldown = config.minTapCooldownMs.coerceIn(200, 3000)
        if (lastDispatchMs > 0L && nowMs - lastDispatchMs < minCooldown) {
            val activeState = when {
                isFleeing -> BotState.FLEEING
                collectingBox -> BotState.COLLECTING
                lastLockMs > 0L && nowMs - lastLockMs < config.lockHoldMs -> BotState.ATTACKING
                else -> BotState.PATROL
            }
            return BotTickDecision.Hold(activeState, "Bekleme süresi")
        }

        val w = screenWidthPx.toFloat()
        val h = screenHeightPx.toFloat()
        val mx = w * safeMarginFraction.coerceIn(0.01f, 0.08f)
        val my = h * safeMarginFraction.coerceIn(0.01f, 0.08f)
        val tapDuration = config.tapDurationMs.coerceIn(50, 80).toLong()

        fun buildTap(
            xNorm: Float,
            yNorm: Float,
            yOffsetPx: Int,
            label: String,
        ): Triple<Float, Float, ScreenGestureCommand> {
            val tx = (xNorm.coerceIn(0f, 1f) * w).coerceIn(mx, w - mx)
            val ty = (yNorm.coerceIn(0f, 1f) * h + yOffsetPx.toFloat()).coerceIn(my, h - my)
            val cmd = ScreenGestureCommand(
                startX = tx,
                startY = ty,
                endX = tx,
                endY = ty,
                durationMs = tapDuration,
                targetTrackId = -1,
                targetLabel = label,
                issuedAtMs = nowMs,
                isTap = true,
            )
            return Triple(tx / w, ty / h, cmd)
        }

        fun buildOrbitDrag(radiusScale: Float, label: String): BotTickDecision.Act {
            val angleRad = Math.toRadians(orbitAngleDeg)
            orbitAngleDeg = (orbitAngleDeg + 45.0) % 360.0
            val baseR = config.joystickRadiusNorm.coerceIn(0.035f, 0.14f) * radiusScale.coerceIn(0.35f, 1.0f)
            // Keep circle geometrically round in pixels across landscape aspect ratios
            val aspect = if (h > 0f) w / h else 2f
            val dxNorm = (cos(angleRad) * baseR).toFloat()
            val dyNorm = (sin(angleRad) * baseR * aspect).toFloat()
            val startX = (config.joystickX.coerceIn(0.04f, 0.90f) * w).coerceIn(mx, w - mx)
            val startY = (config.joystickY.coerceIn(0.10f, 0.92f) * h).coerceIn(my, h - my)
            val endX = ((config.joystickX + dxNorm) * w).coerceIn(mx, w - mx)
            val endY = ((config.joystickY + dyNorm) * h).coerceIn(my, h - my)
            val dragMs = config.orbitDragDurationMs.coerceIn(140, 500).toLong()
            val cmd = ScreenGestureCommand(
                startX = startX,
                startY = startY,
                endX = endX,
                endY = endY,
                durationMs = dragMs,
                targetTrackId = -1,
                targetLabel = label,
                issuedAtMs = nowMs,
                isTap = false,
            )
            return BotTickDecision.Act(
                nextState = BotState.ATTACKING,
                kind = BotActionKind.ORBIT_DRAG,
                reason = "Çember dönüş (${orbitAngleDeg.toInt()}°)",
                xNorm = startX / w,
                yNorm = startY / h,
                endXNorm = endX / w,
                endYNorm = endY / h,
                command = cmd,
                activeNpcName = lastLockedLabel.takeIf { it.isNotBlank() && it != "__RED_BAR__" },
            )
        }

        fun buildBoxCollectionStep(activeNpcDisplay: String?): BotTickDecision {
            val dx = collectingBoxX - 0.50f
            val dy = collectingBoxY - 0.51f
            val dist = hypot(dx.toDouble(), dy.toDouble())
            val waitAfterPreviousDrag = (lastBoxSteerDurationMs + 120L).coerceAtLeast(360L)
            val steerStillRunning = lastBoxSteerMs > 0L && nowMs - lastBoxSteerMs < waitAfterPreviousDrag
            val nearShip = dist <= 0.135 ||
                (!steerStillRunning && dist <= 0.175 && nowMs - collectingBoxLastSeenMs in 1L..550L)

            if (nearShip && config.useCollectButton) {
                val nothingCooldownOk = lastNothingToCollectSeenMs == 0L || nowMs - lastNothingToCollectSeenMs >= 1300L
                val tapCooldownOk = !collectingTapSent || nowMs - lastBoxCollectTapMs >= 950L
                if (nothingCooldownOk && tapCooldownOk) {
                    collectingTapSent = true
                    lastBoxCollectTapMs = nowMs
                    val (rx, ry, cmd) = buildTap(
                        config.collectButtonX,
                        config.collectButtonY,
                        0,
                        "COLLECT_BTN ${collectingBoxLabel}",
                    )
                    val reasonText = if (activeNpcDisplay != null) {
                        "$activeNpcDisplay + Topla ($collectingBoxLabel)"
                    } else {
                        "Kutu topla: $collectingBoxLabel"
                    }
                    return BotTickDecision.Act(
                        nextState = BotState.COLLECTING,
                        kind = BotActionKind.COLLECT_TAP,
                        reason = reasonText,
                        xNorm = rx,
                        yNorm = ry,
                        command = cmd,
                        activeNpcName = activeNpcDisplay,
                    )
                }
                return BotTickDecision.Hold(
                    BotState.COLLECTING,
                    if (activeNpcDisplay != null) "$activeNpcDisplay • kutu alınıyor" else "Kutu alınıyor...",
                )
            }

            // Fly ship toward box using the left virtual joystick (identical to human player controls)
            if (steerStillRunning) {
                return BotTickDecision.Hold(
                    BotState.COLLECTING,
                    if (activeNpcDisplay != null) "$activeNpcDisplay ateş • kutuya uçuluyor" else "Kutuya uçuluyor...",
                )
            }

            val safeDist = dist.coerceAtLeast(0.01)
            val ux = (dx / safeDist).toFloat()
            val uy = (dy / safeDist).toFloat()
            val baseR = config.joystickRadiusNorm.coerceIn(0.055f, 0.14f)
            val aspect = if (h > 0f) w / h else 2f
            val startX = (config.joystickX.coerceIn(0.04f, 0.90f) * w).coerceIn(mx, w - mx)
            val startY = (config.joystickY.coerceIn(0.10f, 0.92f) * h).coerceIn(my, h - my)
            val endX = ((config.joystickX + ux * baseR) * w).coerceIn(mx, w - mx)
            val endY = ((config.joystickY + uy * baseR * aspect) * h).coerceIn(my, h - my)
            val dragMs = (280.0 + dist * 900.0).toLong().coerceIn(280L, 580L)
            lastBoxSteerMs = nowMs
            lastBoxSteerDurationMs = dragMs

            val cmd = ScreenGestureCommand(
                startX = startX,
                startY = startY,
                endX = endX,
                endY = endY,
                durationMs = dragMs,
                targetTrackId = -1,
                targetLabel = "JOY BOX $collectingBoxLabel",
                issuedAtMs = nowMs,
                isTap = false,
            )
            val reasonText = if (activeNpcDisplay != null) {
                "$activeNpcDisplay + Kutuya uç: $collectingBoxLabel"
            } else {
                "Kutuya uç: $collectingBoxLabel"
            }
            return BotTickDecision.Act(
                nextState = BotState.COLLECTING,
                kind = BotActionKind.COLLECT,
                reason = reasonText,
                xNorm = startX / w,
                yNorm = startY / h,
                endXNorm = endX / w,
                endYNorm = endY / h,
                command = cmd,
                activeNpcName = activeNpcDisplay,
            )
        }

        if (lastProgressMs == 0L) {
            lastProgressMs = nowMs
        }
        val normCurrentMap = SpaceAcesMapNavigator.normalizeMapCode(currentMapName)
        if (normCurrentMap != null && respawnPrompt == null && !waitingPostRecoveryRepair && pendingReturnMap == null && !isFleeing) {
            lastKnownFarmMap = normCurrentMap
        }

        // 0A. SCHEDULED SESSION: Work-Rest Cycle (Çalış-Dinlen Döngüsü)
        if (!config.workRestCycleEnabled) {
            cyclePhaseStartMs = 0L
            cycleIsResting = false
            cycleRetreatSent = false
        } else {
            if (cyclePhaseStartMs == 0L) {
                cyclePhaseStartMs = nowMs
            }
            val workMs = config.workMinutes.coerceIn(1, 180) * 60_000L
            val restMs = config.restMinutes.coerceIn(1, 60) * 60_000L
            if (!cycleIsResting && nowMs - cyclePhaseStartMs >= workMs) {
                cycleIsResting = true
                cyclePhaseStartMs = nowMs
                cycleRetreatSent = false
                clearCombatLock()
                clearBoxLock()
            }
            if (cycleIsResting) {
                val elapsedRest = nowMs - cyclePhaseStartMs
                if (elapsedRest >= restMs) {
                    cycleIsResting = false
                    cyclePhaseStartMs = nowMs
                    cycleRetreatSent = false
                    lastProgressMs = nowMs
                } else {
                    if (!cycleRetreatSent) {
                        cycleRetreatSent = true
                        val ml = config.minimapLeft.coerceIn(0f, 0.92f)
                        val mt = config.minimapTop.coerceIn(0f, 0.92f)
                        val mr = config.minimapRight.coerceIn(ml + 0.05f, 1f)
                        val mb = config.minimapBottom.coerceIn(mt + 0.05f, 1f)
                        val safeRel = (config.radiationMarginFraction.coerceIn(0.14f, 0.35f) + 0.04f).coerceIn(0.18f, 0.38f)
                        val (rx, ry, cmd) = buildTap(
                            ml + (mr - ml) * safeRel,
                            mt + (mb - mt) * safeRel,
                            0,
                            "WORK_REST_SAFE",
                        )
                        return BotTickDecision.Act(
                            nextState = BotState.PAUSED,
                            kind = BotActionKind.FLEE_MINIMAP,
                            reason = "Çalış-Dinlen: Güvenli mola köşesine çekiliyor",
                            xNorm = rx,
                            yNorm = ry,
                            command = cmd,
                        )
                    }
                    val remSec = ((restMs - elapsedRest).coerceAtLeast(0L) / 1000L)
                    val remMin = remSec / 60L
                    val secPart = remSec % 60L
                    return BotTickDecision.Hold(
                        BotState.PAUSED,
                        "Dinlenme Molası • Kalan ${remMin}dk ${secPart}sn",
                    )
                }
            }
        }

        // 0B. FULL AUTO / RECONNECT RECOVERY: Auto-tap Respawn / Repair-at-Base / Reconnect prompt
        if ((config.autoRespawnEnabled || config.reconnectRecoveryEnabled) && respawnPrompt != null) {
            if (lastRespawnTapMs == 0L || nowMs - lastRespawnTapMs >= 1800L) {
                lastRespawnTapMs = nowMs
                lastProgressMs = nowMs
                if (config.reconnectRecoveryEnabled && !config.autoJumpToTargetMap) {
                    val savedMap = lastKnownFarmMap ?: normCurrentMap
                    if (!savedMap.isNullOrBlank()) {
                        pendingReturnMap = savedMap
                    }
                    waitingPostRecoveryRepair = true
                }
                isFleeing = false
                isInSpeedsideConfig = false
                sentFleeConfig = false
                sentRepairTap = false
                clearCombatLock()
                clearBoxLock()
                consecutivePatrolSteps = 0
                val actionLabel = if (respawnPrompt.isDisconnectModal) {
                    "Otomatik Reconnect: ${respawnPrompt.matchedText}"
                } else {
                    "Otomatik dirilme: ${respawnPrompt.matchedText}"
                }
                val (rx, ry, cmd) = buildTap(respawnPrompt.centerX, respawnPrompt.centerY, 0, "RESPAWN")
                return BotTickDecision.Act(
                    nextState = BotState.RESPAWNING,
                    kind = BotActionKind.RESPAWN_TAP,
                    reason = actionLabel,
                    xNorm = rx,
                    yNorm = ry,
                    command = cmd,
                )
            }
            return BotTickDecision.Hold(BotState.RESPAWNING, "Yeniden bağlanma / dirilme bekleniyor...")
        }

        // Post-recovery HP check before resuming or flying back to saved farm map
        if (waitingPostRecoveryRepair) {
            if (playerHpPercent != null && playerHpPercent < config.repairResumeHpPercent) {
                isFleeing = true
                fleeStartedMs = nowMs
                sentRepairTap = false
            }
            waitingPostRecoveryRepair = false
        }

        val matchedRule = ocrDetection?.let { det ->
            npcRules.firstOrNull { it.name.equals(det.matchedTargetName, ignoreCase = true) }
        }
        val radMargin = config.radiationMarginFraction.coerceIn(0.14f, 0.35f)

        // 1. EBG Safety / Flee / Repair / Palladium Proximity Escape
        val effectiveFleeHp = maxOf(
            config.fleeHpPercent.coerceIn(5, 80),
            aiSuggestedFleeHpPercent?.coerceIn(5, 75) ?: 0,
        )
        val lowHpTrigger = (config.fleeEnabled || config.palladiumModeEnabled || config.reconnectRecoveryEnabled) &&
            playerHpPercent != null &&
            playerHpPercent <= effectiveFleeHp
        val bossFleeTrigger = config.fleeEnabled && (matchedRule?.fleeFrom == true || ocrDetection?.fleeFrom == true)
        val palladiumThreatClose = config.palladiumModeEnabled && (
            (visualEnemy != null && hypot((visualEnemy.centerX - 0.50f).toDouble(), (visualEnemy.centerY - 0.51f).toDouble()) <= 0.25) ||
                (ocrDetection != null && hypot((ocrDetection.centerX - 0.50f).toDouble(), (ocrDetection.centerY - 0.51f).toDouble()) <= 0.26)
            )
        val recoveredHp = playerHpPercent != null && playerHpPercent >= config.repairResumeHpPercent.coerceIn(40, 100)
        val fleeTimedOut = isFleeing && playerHpPercent == null && (nowMs - fleeStartedMs >= 6000L)

        if (lowHpTrigger || bossFleeTrigger || palladiumThreatClose) {
            if (!isFleeing) {
                isFleeing = true
                fleeStartedMs = nowMs
                lastProgressMs = nowMs
                sentFleeConfig = false
                sentRepairTap = false
                clearCombatLock()
                clearBoxLock()
                consecutivePatrolSteps = 0
            }
        } else if (isFleeing && (recoveredHp || fleeTimedOut)) {
            isFleeing = false
            sentFleeConfig = false
            sentRepairTap = false
            if (config.configSwitchEnabled && isInSpeedsideConfig) {
                isInSpeedsideConfig = false
                val (rx, ry, cmd) = buildTap(config.configButtonX, config.configButtonY, 0, "BATTLESIDE")
                return BotTickDecision.Act(
                    nextState = BotState.ATTACKING,
                    kind = BotActionKind.CONFIG_SWITCH,
                    reason = "Battleside konfigürasyonuna dönülüyor",
                    xNorm = rx,
                    yNorm = ry,
                    command = cmd,
                )
            }
        }

        if (isFleeing) {
            if (config.configSwitchEnabled && !sentFleeConfig) {
                sentFleeConfig = true
                isInSpeedsideConfig = true
                val (rx, ry, cmd) = buildTap(config.configButtonX, config.configButtonY, 0, "SPEEDSIDE")
                return BotTickDecision.Act(
                    nextState = BotState.FLEEING,
                    kind = BotActionKind.CONFIG_SWITCH,
                    reason = "Speedside konfigürasyonu",
                    xNorm = rx,
                    yNorm = ry,
                    command = cmd,
                )
            }
            if (config.repairButtonEnabled && !sentRepairTap) {
                sentRepairTap = true
                val (rx, ry, cmd) = buildTap(config.repairButtonX, config.repairButtonY, 0, "REP-4")
                return BotTickDecision.Act(
                    nextState = BotState.FLEEING,
                    kind = BotActionKind.REPAIR_TAP,
                    reason = "REP-4 tamir başlatılıyor",
                    xNorm = rx,
                    yNorm = ry,
                    command = cmd,
                )
            }
            if (nowMs - lastFleeTapMs >= 2400L) {
                lastFleeTapMs = nowMs
                val ml = config.minimapLeft.coerceIn(0f, 0.92f)
                val mt = config.minimapTop.coerceIn(0f, 0.92f)
                val mr = config.minimapRight.coerceIn(ml + 0.05f, 1f)
                val mb = config.minimapBottom.coerceIn(mt + 0.05f, 1f)
                // Keep flee corner inside the radiation-safe margin
                val safeRel = (radMargin + 0.04f).coerceIn(0.18f, 0.38f)
                val safeX = ml + (mr - ml) * safeRel
                val safeY = mt + (mb - mt) * safeRel
                val (rx, ry, cmd) = buildTap(safeX, safeY, 0, "FLEE SAFE")
                val hpLabel = playerHpPercent?.let { "HP %$it" } ?: "Tehlikeli NPC"
                return BotTickDecision.Act(
                    nextState = BotState.FLEEING,
                    kind = BotActionKind.FLEE_MINIMAP,
                    reason = "Güvenli bölgeye kaçış ($hpLabel)",
                    xNorm = rx,
                    yNorm = ry,
                    command = cmd,
                )
            }
            val hpTxt = playerHpPercent?.let { "HP %$it / %${config.repairResumeHpPercent}" } ?: "Güvenli bekleniyor"
            return BotTickDecision.Hold(BotState.FLEEING, "Tamir: $hpTxt")
        }

        // 1b. AI Visual Radiation-Edge Avoidance: push inward via joystick before taking border damage!
        if (aiRadiationDanger && !engagedTarget && !collectingBox && nowMs - lastOrbitMs >= 420L) {
            val mag = hypot(aiRadiationEscapeX.toDouble(), aiRadiationEscapeY.toDouble())
            if (mag >= 0.08) {
                lastOrbitMs = nowMs
                val ux = (aiRadiationEscapeX / mag).toFloat()
                val uy = (aiRadiationEscapeY / mag).toFloat()
                val baseR = config.joystickRadiusNorm.coerceIn(0.05f, 0.14f)
                val aspect = if (h > 0f) w / h else 2f
                val startX = (config.joystickX.coerceIn(0.04f, 0.90f) * w).coerceIn(mx, w - mx)
                val startY = (config.joystickY.coerceIn(0.10f, 0.92f) * h).coerceIn(my, h - my)
                val endX = ((config.joystickX + ux * baseR) * w).coerceIn(mx, w - mx)
                val endY = ((config.joystickY + uy * baseR * aspect) * h).coerceIn(my, h - my)
                val cmd = ScreenGestureCommand(
                    startX = startX,
                    startY = startY,
                    endX = endX,
                    endY = endY,
                    durationMs = 340L,
                    targetTrackId = -1,
                    targetLabel = "AI RAD ESCAPE",
                    issuedAtMs = nowMs,
                    isTap = false,
                )
                return BotTickDecision.Act(
                    nextState = BotState.PATROL,
                    kind = BotActionKind.PATROL_JOYSTICK,
                    reason = "AI radyasyondan uzaklaşıyor",
                    xNorm = startX / w,
                    yNorm = startY / h,
                    endXNorm = endX / w,
                    endYNorm = endY / h,
                    command = cmd,
                )
            }
        }

        // 1c. Space Aces Multi-Hop Map & Portal Navigation (explicit target OR post-recovery return map)
        val activeTravelTarget = when {
            config.portalDetectionEnabled && config.autoJumpToTargetMap && config.targetMapLabel.isNotBlank() ->
                config.targetMapLabel
            config.reconnectRecoveryEnabled && !pendingReturnMap.isNullOrBlank() ->
                pendingReturnMap!!
            else -> ""
        }
        val isReturningAfterRecovery = activeTravelTarget.isNotBlank() && activeTravelTarget == pendingReturnMap && !config.autoJumpToTargetMap
        if (activeTravelTarget.isNotBlank()) {
            val routePlan = SpaceAcesMapNavigator.computeRoute(currentMapName, activeTravelTarget)
            if (routePlan.isAtTarget) {
                lastPortalSteerMs = 0L
                portalSweepIndex = 0
                if (isReturningAfterRecovery) {
                    pendingReturnMap = null
                }
            } else {
                clearCombatLock()
                clearBoxLock()
                val hopTarget = routePlan.nextHopMap
                val routeTag = if (isReturningAfterRecovery) "Dönüş: ${routePlan.summary}" else routePlan.summary

                // Priority 1: On-screen OCR Jump/Warp prompt
                if (jumpPrompt != null && (lastPortalJumpMs == 0L || nowMs - lastPortalJumpMs >= 2000L)) {
                    lastPortalJumpMs = nowMs
                    lastPortalSteerMs = 0L
                    lastPortalNavActionMs = nowMs
                    lastProgressMs = nowMs
                    val (rx, ry, cmd) = buildTap(jumpPrompt.centerX, jumpPrompt.centerY, 0, "JUMP $hopTarget")
                    return BotTickDecision.Act(
                        nextState = BotState.TRAVELING,
                        kind = BotActionKind.PORTAL_JUMP,
                        reason = "$routeTag • Atla ($hopTarget)",
                        xNorm = rx,
                        yNorm = ry,
                        command = cmd,
                    )
                }

                // Priority 2: Visible playfield portal ring or OCR gate tag -> fly via left joystick & tap Jump
                val spacePortal = detectedPortals
                    .filter { it.source == PortalSource.VISION_RING || it.source == PortalSource.OCR_CUE }
                    .sortedWith(
                        compareByDescending<PortalDetection> {
                            it.destinationLabel.equals(hopTarget, ignoreCase = true) ||
                                it.destinationLabel.equals(routePlan.resolvedTargetMap, ignoreCase = true)
                        }.thenByDescending {
                            it.destinationLabel == null
                        }.thenBy {
                            hypot((it.centerX - 0.50f).toDouble(), (it.centerY - 0.51f).toDouble())
                        }
                    )
                    .firstOrNull()

                if (spacePortal != null) {
                    val pdx = spacePortal.centerX - 0.50f
                    val pdy = spacePortal.centerY - 0.51f
                    val distFromShip = hypot(pdx.toDouble(), pdy.toDouble())
                    if (distFromShip <= 0.13 && spacePortal.source == PortalSource.VISION_RING) {
                        if (lastPortalJumpMs == 0L || nowMs - lastPortalJumpMs >= 2200L) {
                            lastPortalJumpMs = nowMs
                            lastPortalNavActionMs = nowMs
                            lastProgressMs = nowMs
                            val (rx, ry, cmd) = buildTap(config.jumpButtonX, config.jumpButtonY, 0, "PORTAL JUMP $hopTarget")
                            return BotTickDecision.Act(
                                nextState = BotState.TRAVELING,
                                kind = BotActionKind.PORTAL_JUMP,
                                reason = "$routeTag • Portala atlanıyor",
                                xNorm = rx,
                                yNorm = ry,
                                command = cmd,
                            )
                        }
                        return BotTickDecision.Hold(BotState.TRAVELING, "$routeTag • Portal atlama bekleniyor")
                    }

                    val waitSteer = (lastPortalSteerDurationMs + 140L).coerceAtLeast(380L)
                    if (lastPortalSteerMs > 0L && nowMs - lastPortalSteerMs < waitSteer) {
                        return BotTickDecision.Hold(BotState.TRAVELING, "$routeTag • Portala uçuluyor")
                    }

                    val safeDist = distFromShip.coerceAtLeast(0.01)
                    val ux = (pdx / safeDist).toFloat()
                    val uy = (pdy / safeDist).toFloat()
                    val baseR = config.joystickRadiusNorm.coerceIn(0.055f, 0.14f)
                    val aspect = if (h > 0f) w / h else 2f
                    val startX = (config.joystickX.coerceIn(0.04f, 0.90f) * w).coerceIn(mx, w - mx)
                    val startY = (config.joystickY.coerceIn(0.10f, 0.92f) * h).coerceIn(my, h - my)
                    val endX = ((config.joystickX + ux * baseR) * w).coerceIn(mx, w - mx)
                    val endY = ((config.joystickY + uy * baseR * aspect) * h).coerceIn(my, h - my)
                    val dragMs = (300.0 + distFromShip * 900.0).toLong().coerceIn(300L, 620L)
                    lastPortalSteerMs = nowMs
                    lastPortalSteerDurationMs = dragMs
                    lastProgressMs = nowMs

                    val destTag = spacePortal.destinationLabel ?: hopTarget
                    val cmd = ScreenGestureCommand(
                        startX = startX,
                        startY = startY,
                        endX = endX,
                        endY = endY,
                        durationMs = dragMs,
                        targetTrackId = -1,
                        targetLabel = "JOY PORTAL $destTag",
                        issuedAtMs = nowMs,
                        isTap = false,
                    )
                    return BotTickDecision.Act(
                        nextState = BotState.TRAVELING,
                        kind = BotActionKind.PORTAL_MOVE,
                        reason = "$routeTag • Joystick ile $destTag kapısına",
                        xNorm = startX / w,
                        yNorm = startY / h,
                        endXNorm = endX / w,
                        endYNorm = endY / h,
                        command = cmd,
                    )
                }

                // Priority 3: Radar portal blip closest to expected/learned next-hop corner
                val mmPortals = detectedPortals.filter { it.source == PortalSource.MINIMAP_MARKER }
                val bestMmPortal = SpaceAcesMapNavigator.pickBestMinimapPortal(
                    minimapPortals = mmPortals,
                    route = routePlan,
                    preferredEdgeIndex = portalSweepIndex,
                )
                if (bestMmPortal != null) {
                    if (lastPortalTapMs == 0L || nowMs - lastPortalTapMs >= 2400L) {
                        lastPortalTapMs = nowMs
                        portalSweepIndex++
                        bestMmPortal.minimapU?.let { lastPortalMinimapU = it }
                        bestMmPortal.minimapV?.let { lastPortalMinimapV = it }
                        lastPortalNavActionMs = nowMs
                        lastProgressMs = nowMs
                        val (rx, ry, cmd) = buildTap(bestMmPortal.centerX, bestMmPortal.centerY, 0, "RADAR PORTAL $hopTarget")
                        return BotTickDecision.Act(
                            nextState = BotState.TRAVELING,
                            kind = BotActionKind.PORTAL_MOVE,
                            reason = "$routeTag • Radar portalına gidiliyor ($hopTarget)",
                            xNorm = rx,
                            yNorm = ry,
                            command = cmd,
                        )
                    }
                    return BotTickDecision.Hold(BotState.TRAVELING, "$routeTag • Portal yolunda")
                }

                // Priority 4: No radar blip visible yet -> fly to learned/expected portal corner on top-right minimap
                if (lastPortalTapMs == 0L || nowMs - lastPortalTapMs >= 2800L) {
                    lastPortalTapMs = nowMs
                    val (cornerU, cornerV) = SpaceAcesMapNavigator.fallbackCornerMinimapTarget(routePlan, portalSweepIndex)
                    portalSweepIndex++
                    lastPortalMinimapU = cornerU
                    lastPortalMinimapV = cornerV
                    lastPortalNavActionMs = nowMs
                    lastProgressMs = nowMs
                    val ml = config.minimapLeft.coerceIn(0f, 0.92f)
                    val mt = config.minimapTop.coerceIn(0f, 0.92f)
                    val mr = config.minimapRight.coerceIn(ml + 0.05f, 1f)
                    val mb = config.minimapBottom.coerceIn(mt + 0.05f, 1f)
                    val tapX = ml + (mr - ml) * cornerU.coerceIn(0.10f, 0.90f)
                    val tapY = mt + (mb - mt) * cornerV.coerceIn(0.10f, 0.90f)
                    val (rx, ry, cmd) = buildTap(tapX, tapY, 0, "CORNER PORTAL $hopTarget")
                    return BotTickDecision.Act(
                        nextState = BotState.TRAVELING,
                        kind = BotActionKind.PORTAL_MOVE,
                        reason = "$routeTag • Köşede $hopTarget kapısı aranıyor",
                        xNorm = rx,
                        yNorm = ry,
                        command = cmd,
                    )
                }
                return BotTickDecision.Hold(BotState.TRAVELING, "$routeTag • Portal aranıyor")
            }
        }

        // Release sticky NPC lock immediately when Space Aces reward banner confirms the kill!
        if (killRewardTimestampMs > 0L && killRewardTimestampMs > lastKillRewardSeenMs) {
            lastKillRewardSeenMs = killRewardTimestampMs
            lastProgressMs = nowMs
            if (engagedTarget) {
                clearCombatLock()
            }
        }

        // Clear sticky box lock immediately when OCR confirms "You have received ... darkonit/shard/credits"
        if (boxRewardTimestampMs > 0L && boxRewardTimestampMs > lastBoxRewardSeenMs) {
            lastBoxRewardSeenMs = boxRewardTimestampMs
            lastProgressMs = nowMs
            if (collectingBox) {
                clearBoxLock()
            }
        }
        if (nothingToCollectTimestampMs > 0L && nothingToCollectTimestampMs > lastNothingToCollectSeenMs) {
            lastNothingToCollectSeenMs = nothingToCollectTimestampMs
            lastBoxCollectTapMs = nowMs
            if (collectingBox && collectingTapSent) {
                clearBoxLock()
            }
        }

        // Update sticky combat lock visibility & Boss Kiting enemy position tracking
        if (engagedTarget) {
            val sameOcrVisible = ocrDetection != null &&
                engagedTargetName != "__RED_BAR__" &&
                ocrDetection.matchedTargetName.equals(engagedTargetName, ignoreCase = true)
            val visualStillPresent = visualEnemy != null &&
                (engagedTargetName == "__RED_BAR__" || ocrDetection == null)
            if (sameOcrVisible && ocrDetection != null) {
                engagedLastSeenMs = nowMs
                lastTargetSeenMs = nowMs
                lastProgressMs = nowMs
                engagedEnemyCenterX = ocrDetection.centerX
                engagedEnemyCenterY = ocrDetection.centerY
                engagedEnemyLastSeenPosMs = nowMs
            } else if (visualStillPresent && visualEnemy != null) {
                engagedLastSeenMs = nowMs
                lastTargetSeenMs = nowMs
                lastProgressMs = nowMs
                engagedEnemyCenterX = visualEnemy.centerX
                engagedEnemyCenterY = visualEnemy.centerY
                engagedEnemyLastSeenPosMs = nowMs
            }
            val clearWait = config.targetClearConfirmMs.coerceIn(1200, 6000)
            val maxLockMs = 22_000L
            if ((nowMs - engagedLastSeenMs >= clearWait) || (nowMs - engagedSinceMs >= maxLockMs)) {
                clearCombatLock()
            }
        }

        // Update sticky bonus box pickup lock so the bot finishes one box before moving to another
        val liveBox: ResolvedBoxTarget? = if (config.collectBoxesEnabled) {
            when {
                bonusBoxHit != null -> ResolvedBoxTarget(
                    x = bonusBoxHit.centerX,
                    y = bonusBoxHit.centerY,
                    label = bonusBoxHit.kind.shortLabel,
                )
                collectibleTarget != null && collectibleTarget.objectClass.isCollectible -> ResolvedBoxTarget(
                    x = collectibleTarget.targetX,
                    y = collectibleTarget.targetY,
                    label = collectibleTarget.objectClass.shortLabel,
                )
                else -> null
            }
        } else {
            null
        }
        if (collectingBox) {
            val sameBoxVisible = liveBox != null &&
                hypot(
                    (liveBox.x - collectingBoxX).toDouble(),
                    (liveBox.y - collectingBoxY).toDouble(),
                ) <= 0.18
            if (sameBoxVisible && liveBox != null) {
                collectingBoxLastSeenMs = nowMs
                collectingBoxX = liveBox.x
                collectingBoxY = liveBox.y
                lastTargetSeenMs = nowMs
            }
            val maxBoxHold = config.boxCollectHoldMs.coerceIn(1800, 7000)
            val finishedCollectTap = collectingTapSent && (nowMs - lastBoxCollectTapMs >= 650L) && liveBox == null
            if (finishedCollectTap ||
                (nowMs - collectingBoxLastSeenMs >= 950L) ||
                (nowMs - collectingBoxStartedMs >= maxBoxHold)
            ) {
                clearBoxLock()
            }
        }

        // 2. STICKY ACTIVE COMBAT: Stay locked on the current NPC until it explodes,
        // while allowing concurrent bonus box pickup via joystick + Collect button!
        if (config.huntNpcsEnabled && engagedTarget) {
            lastTargetSeenMs = nowMs
            consecutivePatrolSteps = 0
            val displayLabel = if (engagedTargetName == "__RED_BAR__") "Düşman" else engagedTargetName
            val activeNpcOrNull = displayLabel.takeIf { engagedTargetName != "__RED_BAR__" }
            val ammoName = SpaceAcesLaserAmmo.nameForSlot(engagedAmmoSlot)

            if (config.ammoSwitchEnabled && lastAmmoSlot != engagedAmmoSlot) {
                lastAmmoSlot = engagedAmmoSlot
                val (ax, ay) = config.ammoSlotPosition(engagedAmmoSlot)
                val (rx, ry, cmd) = buildTap(ax, ay, 0, "AMMO $ammoName")
                return BotTickDecision.Act(
                    nextState = BotState.ATTACKING,
                    kind = BotActionKind.AMMO_SWITCH,
                    reason = "$displayLabel — $ammoName (x$engagedAmmoSlot)",
                    xNorm = rx,
                    yNorm = ry,
                    command = cmd,
                    activeNpcName = activeNpcOrNull,
                    activeAmmoSlot = engagedAmmoSlot,
                )
            }

            // Fire immediately once right after locking the NPC so laser starts right away
            if (config.autoFireEnabled && pendingImmediateFire) {
                pendingImmediateFire = false
                lastFireMs = nowMs
                val (rx, ry, cmd) = buildTap(config.fireButtonX, config.fireButtonY, 0, "FIRE ($displayLabel)")
                return BotTickDecision.Act(
                    nextState = BotState.ATTACKING,
                    kind = BotActionKind.FIRE_BUTTON,
                    reason = "$displayLabel — Anında Ateş",
                    xNorm = rx,
                    yNorm = ry,
                    command = cmd,
                    activeNpcName = activeNpcOrNull,
                    activeAmmoSlot = engagedAmmoSlot,
                )
            }

            // Finish collecting the current bonus box before starting another box or orbiting away
            if (collectingBox) {
                return buildBoxCollectionStep(activeNpcOrNull)
            }

            // Collect bonus box WHILE attacking the engaged NPC (keeps NPC lock intact!)
            if (liveBox != null) {
                collectingBox = true
                collectingBoxX = liveBox.x
                collectingBoxY = liveBox.y
                collectingBoxLabel = liveBox.label
                collectingBoxStartedMs = nowMs
                collectingBoxLastSeenMs = nowMs
                collectingTapSent = false
                lastBoxSteerMs = 0L
                return buildBoxCollectionStep(activeNpcOrNull)
            }

            // Sparse fire re-tap so Space Aces laser button isn't accidentally toggled OFF
            val fireReTap = config.attackReTapMs.coerceIn(1500, 8000)
            if (config.autoFireEnabled && (lastFireMs == 0L || nowMs - lastFireMs >= fireReTap)) {
                lastFireMs = nowMs
                val (rx, ry, cmd) = buildTap(config.fireButtonX, config.fireButtonY, 0, "FIRE ($displayLabel)")
                return BotTickDecision.Act(
                    nextState = BotState.ATTACKING,
                    kind = BotActionKind.FIRE_BUTTON,
                    reason = "$displayLabel — Ateş",
                    xNorm = rx,
                    yNorm = ry,
                    command = cmd,
                    activeNpcName = activeNpcOrNull,
                    activeAmmoSlot = engagedAmmoSlot,
                )
            }

            if (config.orbitEnabled && engagedCircleEnabled && nowMs - lastOrbitMs >= config.orbitIntervalMs.coerceIn(380, 2200)) {
                lastOrbitMs = nowMs
                val scale = aiOrbitScale?.coerceIn(0.45f, 1.0f) ?: engagedCircleRadius
                if (config.bossKitingEnabled && engagedIsBoss && (nowMs - engagedEnemyLastSeenPosMs <= 2200L)) {
                    return BotSteeringHelper.buildBossKitingAction(
                        enemyX = engagedEnemyCenterX,
                        enemyY = engagedEnemyCenterY,
                        npcDisplayLabel = displayLabel,
                        activeNpcOrNull = activeNpcOrNull,
                        radiusScale = scale,
                        config = config,
                        screenWidthPx = w,
                        screenHeightPx = h,
                        marginX = mx,
                        marginY = my,
                        nowMs = nowMs,
                    )
                }
                return buildOrbitDrag(scale, "ORBIT ($displayLabel)")
            }
            return BotTickDecision.Hold(BotState.ATTACKING, "$displayLabel patlayana kadar kilitli")
        }

        // 3. Finish any standalone bonus box collection before locking a new NPC or box
        if (collectingBox) {
            lastTargetSeenMs = nowMs
            lastProgressMs = nowMs
            return buildBoxCollectionStep(null)
        }

        // 4. Acquire a NEW named OCR NPC (only when no other NPC is engaged and no box pickup is active)
        if (config.huntNpcsEnabled && ocrDetection != null) {
            lastTargetSeenMs = nowMs
            lastProgressMs = nowMs
            consecutivePatrolSteps = 0
            val targetName = ocrDetection.matchedTargetName
            val desiredAmmo = (matchedRule?.ammoSlot ?: 1).coerceIn(1, 4)

            engagedTarget = true
            engagedTargetName = targetName
            engagedSinceMs = nowMs
            engagedLastSeenMs = nowMs
            engagedAmmoSlot = desiredAmmo
            engagedCircleEnabled = matchedRule?.circleEnabled ?: true
            engagedCircleRadius = matchedRule?.circleRadius ?: 0.65f
            engagedIsBoss = (matchedRule?.circleRadius ?: 0f) >= 0.78f ||
                matchedRule?.priority == 1 ||
                BotSteeringHelper.isBossNpcName(targetName)
            engagedEnemyCenterX = ocrDetection.centerX
            engagedEnemyCenterY = ocrDetection.centerY
            engagedEnemyLastSeenPosMs = nowMs
            lastLockMs = nowMs
            lastFireMs = 0L
            lastOrbitMs = 0L
            pendingImmediateFire = true
            lastLockedLabel = targetName
            val (rx, ry, cmd) = buildTap(
                ocrDetection.centerX,
                ocrDetection.centerY,
                config.yOffsetPx,
                "OCR $targetName",
            )
            return BotTickDecision.Act(
                nextState = BotState.LOCKING,
                kind = BotActionKind.OCR_LOCK,
                reason = "Ekrana girdi: $targetName",
                xNorm = rx,
                yNorm = ry,
                command = cmd,
                activeNpcName = targetName,
                activeAmmoSlot = desiredAmmo,
            )
        }

        // 5. Acquire a NEW visual red NPC nameplate/HP bar (only when idle)
        if (config.huntNpcsEnabled && config.useVisualEnemyFallback && visualEnemy != null) {
            lastTargetSeenMs = nowMs
            lastProgressMs = nowMs
            consecutivePatrolSteps = 0

            engagedTarget = true
            engagedTargetName = "__RED_BAR__"
            engagedSinceMs = nowMs
            engagedLastSeenMs = nowMs
            engagedAmmoSlot = lastAmmoSlot
            engagedCircleEnabled = true
            engagedCircleRadius = 0.65f
            engagedIsBoss = false
            engagedEnemyCenterX = visualEnemy.centerX
            engagedEnemyCenterY = visualEnemy.centerY
            engagedEnemyLastSeenPosMs = nowMs
            lastLockMs = nowMs
            lastFireMs = 0L
            lastOrbitMs = 0L
            pendingImmediateFire = true
            lastLockedLabel = "__RED_BAR__"
            val yOffset = if (visualEnemy.isNameplate) config.yOffsetPx else 0
            val kindLabel = if (visualEnemy.isNameplate) "Kırmızı NPC" else "Kırmızı bar"
            val (rx, ry, cmd) = buildTap(
                visualEnemy.centerX,
                visualEnemy.centerY,
                yOffset,
                if (visualEnemy.isNameplate) "NPC Nameplate" else "RedBar Enemy",
            )
            return BotTickDecision.Act(
                nextState = BotState.LOCKING,
                kind = BotActionKind.VISUAL_LOCK,
                reason = "$kindLabel (${(visualEnemy.confidence * 100).toInt()}%)",
                xNorm = rx,
                yNorm = ry,
                command = cmd,
            )
        }

        // 6. Standalone Collectible Bonus Box / Cargo Crate / Palladium
        if (liveBox != null) {
            lastTargetSeenMs = nowMs
            lastProgressMs = nowMs
            consecutivePatrolSteps = 0
            collectingBox = true
            collectingBoxX = liveBox.x
            collectingBoxY = liveBox.y
            collectingBoxLabel = if (config.palladiumModeEnabled && liveBox.label == BonusBoxKind.GOLD_CARGO.shortLabel) {
                "PALLADIUM"
            } else {
                liveBox.label
            }
            collectingBoxStartedMs = nowMs
            collectingBoxLastSeenMs = nowMs
            collectingTapSent = false
            lastBoxSteerMs = 0L
            return buildBoxCollectionStep(null)
        }

        // 6b. AFK Stall Recovery nudge if armed & stationary without kills/boxes for 45+ seconds
        if (config.reconnectRecoveryEnabled &&
            !engagedTarget &&
            !collectingBox &&
            !isFleeing &&
            lastProgressMs > 0L &&
            nowMs - lastProgressMs >= 45_000L &&
            nowMs - lastStallNudgeMs >= 15_000L
        ) {
            lastStallNudgeMs = nowMs
            lastProgressMs = nowMs
            val nudgeAngle = Math.toRadians(patrolAngleDeg)
            patrolAngleDeg = (patrolAngleDeg + 90.0) % 360.0
            val (startPair, endAndCmd) = BotSteeringHelper.buildJoystickVectorDrag(
                ux = cos(nudgeAngle).toFloat(),
                uy = sin(nudgeAngle).toFloat(),
                radiusScale = 0.95f,
                dragDurationMs = 420L,
                label = "AFK_STALL_NUDGE",
                config = config,
                screenWidthPx = w,
                screenHeightPx = h,
                marginX = mx,
                marginY = my,
                nowMs = nowMs,
            )
            val (endPair, cmd) = endAndCmd
            return BotTickDecision.Act(
                nextState = BotState.PATROL,
                kind = BotActionKind.PATROL_JOYSTICK,
                reason = "AFK Kurtarma • Gemi hareket ettiriliyor",
                xNorm = startPair.first,
                yNorm = startPair.second,
                endXNorm = endPair.first,
                endYNorm = endPair.second,
                command = cmd,
            )
        }

        // 7. Radiation-safe, non-spam Minimap Patrol / Roam (top-right radar sweep)
        if (config.patrolEnabled) {
            val idleSinceTarget = if (lastTargetSeenMs == 0L) Long.MAX_VALUE else (nowMs - lastTargetSeenMs)
            val patrolGap = config.patrolIntervalMs.coerceIn(700, 20000)
            val noTargetWait = config.noTargetPatrolDelayMs.coerceIn(0, 10000)

            if (idleSinceTarget >= noTargetWait && (lastPatrolMs == 0L || nowMs - lastPatrolMs >= patrolGap)) {
                lastPatrolMs = nowMs
                consecutivePatrolSteps++

                // Anti-stuck dual-mode roam during active NPC hunting; in box-collector mode keep patrol strictly
                // to calm interior minimap taps so the ship never spins randomly with blind joystick swipes.
                if (config.huntNpcsEnabled && consecutivePatrolSteps % 3 == 0) {
                    val angleRad = Math.toRadians(patrolAngleDeg)
                    patrolAngleDeg = (patrolAngleDeg + 72.0) % 360.0
                    val baseR = config.joystickRadiusNorm.coerceIn(0.045f, 0.14f)
                    val aspect = if (h > 0f) w / h else 2f
                    val dxNorm = (cos(angleRad) * baseR).toFloat()
                    val dyNorm = (sin(angleRad) * baseR * aspect).toFloat()
                    val startX = (config.joystickX.coerceIn(0.04f, 0.90f) * w).coerceIn(mx, w - mx)
                    val startY = (config.joystickY.coerceIn(0.10f, 0.92f) * h).coerceIn(my, h - my)
                    val endX = ((config.joystickX + dxNorm) * w).coerceIn(mx, w - mx)
                    val endY = ((config.joystickY + dyNorm) * h).coerceIn(my, h - my)
                    val cmd = ScreenGestureCommand(
                        startX = startX,
                        startY = startY,
                        endX = endX,
                        endY = endY,
                        durationMs = 360L,
                        targetTrackId = -1,
                        targetLabel = "JOY PATROL",
                        issuedAtMs = nowMs,
                        isTap = false,
                    )
                    return BotTickDecision.Act(
                        nextState = BotState.PATROL,
                        kind = BotActionKind.PATROL_JOYSTICK,
                        reason = "Joystick devriye (${patrolAngleDeg.toInt()}°)",
                        xNorm = startX / w,
                        yNorm = startY / h,
                        endXNorm = endX / w,
                        endYNorm = endY / h,
                        command = cmd,
                    )
                }

                // Bias every other minimap sweep toward the AI-learned high-yield interior sector
                val chosenIndex = if (aiPreferredWaypointIndex != null &&
                    aiPreferredWaypointIndex in patrolWaypoints.indices &&
                    consecutivePatrolSteps % 2 == 0
                ) {
                    aiPreferredWaypointIndex
                } else {
                    patrolWaypointIndex % patrolWaypoints.size
                }
                val wp = patrolWaypoints[chosenIndex]
                val wpIdx = chosenIndex + 1
                patrolWaypointIndex++

                val ml = config.minimapLeft.coerceIn(0f, 0.92f)
                val mt = config.minimapTop.coerceIn(0f, 0.92f)
                val mr = config.minimapRight.coerceIn(ml + 0.05f, 1f)
                val mb = config.minimapBottom.coerceIn(mt + 0.05f, 1f)
                // Clamp waypoint safely inside radiation-free interior
                val safeU = wp.first.coerceIn(radMargin, 1f - radMargin)
                val safeV = wp.second.coerceIn(radMargin, 1f - radMargin)
                val tapX = ml + (mr - ml) * safeU
                val tapY = mt + (mb - mt) * safeV

                val (rx, ry, cmd) = buildTap(tapX, tapY, 0, "PATROL #$wpIdx")
                return BotTickDecision.Act(
                    nextState = BotState.PATROL,
                    kind = BotActionKind.PATROL_MINIMAP,
                    reason = if (chosenIndex == aiPreferredWaypointIndex) "AI sektör #$wpIdx" else "Minimap devriye #$wpIdx",
                    xNorm = rx,
                    yNorm = ry,
                    command = cmd,
                    waypointIndex = chosenIndex,
                )
            }
            return BotTickDecision.Hold(BotState.PATROL, "Hedef taranıyor...")
        }

        return if (!config.hasAnyActiveModule()) {
            BotTickDecision.Hold(BotState.IDLE, "Aktif özellik seçilmedi — Özellik seçin")
        } else {
            BotTickDecision.Hold(BotState.IDLE, "Hedef bekleniyor (Devriye kapalı)")
        }
    }
}

