package com.example.collector

import com.example.bot.BonusBoxHit
import com.example.bot.BonusBoxKind
import com.example.bot.BotConfig
import com.example.interaction.ScreenGestureCommand
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

enum class CollectorPhase(val label: String) {
    IDLE_SEARCHING("ARAMA"),
    LOCKED_MOVING("KİLİTLİ GİDİŞ"),
    COLLECTING_VERIFYING("TOPLAMA DOĞRULAMA"),
}

sealed interface CollectorDecision {
    data class Hold(
        val phase: CollectorPhase,
        val lockedTarget: BonusBoxHit?,
        val reason: String,
    ) : CollectorDecision

    data class SteerJoystick(
        val phase: CollectorPhase,
        val lockedTarget: BonusBoxHit?,
        val isBlindPatrol: Boolean,
        val command: ScreenGestureCommand,
        val startXNorm: Float,
        val startYNorm: Float,
        val endXNorm: Float,
        val endYNorm: Float,
        val reason: String,
    ) : CollectorDecision

    data class TapCollectButton(
        val phase: CollectorPhase,
        val lockedTarget: BonusBoxHit,
        val command: ScreenGestureCommand,
        val xNorm: Float,
        val yNorm: Float,
        val reason: String,
    ) : CollectorDecision
}

/**
 * Strict, map-free 3-state single-target lock machine guaranteeing one-by-one crate collection:
 *
 * 1. [CollectorPhase.IDLE_SEARCHING]: Picks ONLY the single closest verified crate to screen
 *    center `(0.5, 0.5)` and locks it as [lockedTarget]. When none is visible, runs a simple
 *    blind joystick patrol sweep (zero minimap, zero coordinate/map assumptions).
 * 2. [CollectorPhase.LOCKED_MOVING]: Ignores ALL other crates completely. Tracks ONLY
 *    [lockedTarget] via nearest-neighbor matching around its previous `(x, y)` and drives
 *    the left virtual joystick along the center-to-target vector.
 * 3. [CollectorPhase.COLLECTING_VERIFYING]: Stops/slows movement once the locked crate enters
 *    the center collect radius, taps TOPLA (when enabled), and waits `1.2–1.5s` for the crate
 *    to disappear from center before unlocking.
 *
 * Anti-stuck safe unlock occurs ONLY when:
 * - The locked crate disappears inside the collect zone (collected!), OR
 * - Total lock time exceeds `6.5s` OR crate is unseen anywhere for `1.5s`.
 */
class StrictCollectorStateMachine(
    private val collectRadiusNorm: Float = 0.12f,
    private val trackingMatchRadiusNorm: Float = 0.22f,
    private val collectVerifyMinMs: Long = 1_250L,
    private val collectDisappearConfirmMs: Long = 480L,
    private val maxLockDurationMs: Long = 6_500L,
    private val maxUnseenDurationMs: Long = 1_500L,
    private val blindPatrolIdleDelayMs: Long = 1_050L,
) {
    var phase: CollectorPhase = CollectorPhase.IDLE_SEARCHING
        private set

    var lockedTarget: BonusBoxHit? = null
        private set

    var collectedBonusCount: Long = 0L
        private set

    var collectedGiftCount: Long = 0L
        private set

    private var lockStartedMs: Long = 0L
    private var lastSeenMs: Long = 0L
    private var collectEnteredMs: Long = 0L
    private var lastMissingInCollectMs: Long = 0L
    private var lastCollectTapMs: Long = 0L
    private var collectTapSent: Boolean = false
    private var lastSteerEndMs: Long = 0L
    private var lastPatrolMs: Long = 0L
    private var lastNoTargetSinceMs: Long = 0L
    private var blindPatrolAngleDeg: Double = 25.0

    fun reset() {
        clearLock()
        lastNoTargetSinceMs = 0L
        lastPatrolMs = 0L
        lastSteerEndMs = 0L
    }

    fun resetCounters() {
        collectedBonusCount = 0L
        collectedGiftCount = 0L
    }

    private fun clearLock() {
        phase = CollectorPhase.IDLE_SEARCHING
        lockedTarget = null
        lockStartedMs = 0L
        lastSeenMs = 0L
        collectEnteredMs = 0L
        lastMissingInCollectMs = 0L
        lastCollectTapMs = 0L
        collectTapSent = false
    }

    /**
     * Evaluates the current tick using ONLY stability-verified crates from the live screen.
     */
    fun tick(
        nowMs: Long,
        verifiedCrates: List<BonusBoxHit>,
        config: BotConfig,
        serviceConnected: Boolean,
        isArmed: Boolean,
        isGestureInFlight: Boolean,
        screenWidthPx: Int,
        screenHeightPx: Int,
    ): CollectorDecision {
        if (!serviceConnected) {
            return CollectorDecision.Hold(phase, lockedTarget, "Erişilebilirlik kapalı")
        }
        if (!isArmed) {
            return CollectorDecision.Hold(phase, lockedTarget, "Duraklatıldı")
        }
        if (!config.collectBonusEnabled && !config.collectGiftEnabled) {
            clearLock()
            return CollectorDecision.Hold(phase, null, "Kutu türü seçilmedi")
        }

        val w = screenWidthPx.coerceAtLeast(360).toFloat()
        val h = screenHeightPx.coerceAtLeast(360).toFloat()
        val mx = (w * 0.025f).coerceAtLeast(8f)
        val my = (h * 0.025f).coerceAtLeast(8f)

        val allowedCrates = verifiedCrates.filter { hit ->
            when (hit.kind) {
                BonusBoxKind.BLUE_BONUS -> config.collectBonusEnabled
                BonusBoxKind.GIFT_BOX -> config.collectGiftEnabled
                else -> false
            }
        }

        // --- STATE 2 & 3: STRICT SINGLE-TARGET LOCK ---
        val currentLock = lockedTarget
        if (currentLock != null && phase != CollectorPhase.IDLE_SEARCHING) {
            // Track ONLY nearest-neighbor match of the SAME kind near last locked (x, y)
            val trackedMatch = allowedCrates
                .filter { it.kind == currentLock.kind }
                .minByOrNull { hit ->
                    hypot((hit.centerX - currentLock.centerX).toDouble(), (hit.centerY - currentLock.centerY).toDouble())
                }
                ?.takeIf { hit ->
                    hypot((hit.centerX - currentLock.centerX).toDouble(), (hit.centerY - currentLock.centerY).toDouble()) <= trackingMatchRadiusNorm
                }

            if (trackedMatch != null) {
                lockedTarget = trackedMatch
                lastSeenMs = nowMs
                lastMissingInCollectMs = 0L
            } else if (phase == CollectorPhase.COLLECTING_VERIFYING && lastMissingInCollectMs == 0L) {
                lastMissingInCollectMs = nowMs
            }

            val activeTarget = lockedTarget!!
            val distFromCenter = hypot((activeTarget.centerX - 0.5f).toDouble(), (activeTarget.centerY - 0.5f).toDouble()).toFloat()
            val lockAgeMs = nowMs - lockStartedMs
            val unseenMs = nowMs - lastSeenMs

            // Anti-stuck condition A: Safety timeout (6.5s max lock OR 1.5s unseen anywhere)
            if (lockAgeMs >= maxLockDurationMs) {
                clearLock()
                lastNoTargetSinceMs = nowMs
                return CollectorDecision.Hold(phase, null, "Zaman aşımı — kilit açıldı")
            }
            if (phase == CollectorPhase.LOCKED_MOVING && unseenMs >= maxUnseenDurationMs) {
                clearLock()
                lastNoTargetSinceMs = nowMs
                return CollectorDecision.Hold(phase, null, "Hedef kayboldu — yeniden aranıyor")
            }

            // Transition LOCKED_MOVING -> COLLECTING_VERIFYING once crate enters center collect radius
            if (phase == CollectorPhase.LOCKED_MOVING && distFromCenter <= collectRadiusNorm) {
                phase = CollectorPhase.COLLECTING_VERIFYING
                collectEnteredMs = nowMs
                lastMissingInCollectMs = if (trackedMatch == null) nowMs else 0L
                collectTapSent = false
                lastCollectTapMs = 0L
            }

            if (phase == CollectorPhase.COLLECTING_VERIFYING) {
                val elapsedCollectMs = nowMs - collectEnteredMs
                val missingDurationMs = if (lastMissingInCollectMs > 0L) nowMs - lastMissingInCollectMs else 0L

                // Unlock condition B: Verified collected! Crate disappeared from center
                if (trackedMatch == null && (missingDurationMs >= collectDisappearConfirmMs && elapsedCollectMs >= collectVerifyMinMs || unseenMs >= maxUnseenDurationMs)) {
                    recordCollected(activeTarget.kind)
                    clearLock()
                    lastNoTargetSinceMs = nowMs
                    return CollectorDecision.Hold(
                        phase,
                        null,
                        "${activeTarget.kind.shortLabel} toplandı",
                    )
                }

                // Still verifying collection: hold movement steady; tap TOPLA if enabled and cooldown ready
                if (config.useCollectButton && !isGestureInFlight) {
                    val readyForTap = !collectTapSent || (trackedMatch != null && nowMs - lastCollectTapMs >= 800L)
                    if (readyForTap) {
                        collectTapSent = true
                        lastCollectTapMs = nowMs
                        val tx = (config.collectButtonX.coerceIn(0.05f, 0.96f) * w).coerceIn(mx, w - mx)
                        val ty = (config.collectButtonY.coerceIn(0.06f, 0.95f) * h).coerceIn(my, h - my)
                        val cmd = ScreenGestureCommand(
                            startX = tx,
                            startY = ty,
                            endX = tx,
                            endY = ty,
                            durationMs = 65L,
                            targetTrackId = -1,
                            targetLabel = "TOPLA ${activeTarget.kind.shortLabel}",
                            issuedAtMs = nowMs,
                            isTap = true,
                        )
                        return CollectorDecision.TapCollectButton(
                            phase = phase,
                            lockedTarget = activeTarget,
                            command = cmd,
                            xNorm = tx / w,
                            yNorm = ty / h,
                            reason = "Toplanıyor: ${activeTarget.kind.shortLabel}",
                        )
                    }
                }

                return CollectorDecision.Hold(
                    phase = phase,
                    lockedTarget = activeTarget,
                    reason = if (trackedMatch == null) {
                        "Doğrulanıyor: ${activeTarget.kind.shortLabel}"
                    } else {
                        "Toplanması bekleniyor: ${activeTarget.kind.shortLabel}"
                    },
                )
            }

            // LOCKED_MOVING: Drive joystick directly toward lockedTarget along center-to-target vector
            if (isGestureInFlight || nowMs < lastSteerEndMs) {
                return CollectorDecision.Hold(
                    phase = phase,
                    lockedTarget = activeTarget,
                    reason = "Kilitli: ${activeTarget.kind.shortLabel}",
                )
            }

            val dx = activeTarget.centerX - 0.5f
            val dy = activeTarget.centerY - 0.5f
            val safeDist = distFromCenter.coerceAtLeast(0.01f)
            val ux = dx / safeDist
            val uy = dy / safeDist
            val dragMs = (220.0 + safeDist * 760.0).toLong().coerceIn(220L, 520L)
            lastSteerEndMs = nowMs + dragMs + 90L

            return buildJoystickSteer(
                ux = ux,
                uy = uy,
                durationMs = dragMs,
                isBlindPatrol = false,
                phase = phase,
                target = activeTarget,
                config = config,
                w = w,
                h = h,
                mx = mx,
                my = my,
                nowMs = nowMs,
                reason = "Kilitli gidiş: ${activeTarget.kind.shortLabel}",
            )
        }

        // --- STATE 1: IDLE_SEARCHING ---
        val closest = allowedCrates.minByOrNull { hit ->
            hypot((hit.centerX - 0.5f).toDouble(), (hit.centerY - 0.5f).toDouble())
        }
        if (closest != null) {
            lockedTarget = closest
            lockStartedMs = nowMs
            lastSeenMs = nowMs
            lastNoTargetSinceMs = 0L
            collectEnteredMs = 0L
            lastMissingInCollectMs = 0L
            collectTapSent = false
            val dist = hypot((closest.centerX - 0.5f).toDouble(), (closest.centerY - 0.5f).toDouble()).toFloat()
            phase = if (dist <= collectRadiusNorm) {
                collectEnteredMs = nowMs
                CollectorPhase.COLLECTING_VERIFYING
            } else {
                CollectorPhase.LOCKED_MOVING
            }

            if (isGestureInFlight || nowMs < lastSteerEndMs) {
                return CollectorDecision.Hold(phase, closest, "Kilitlendi: ${closest.kind.shortLabel}")
            }

            if (phase == CollectorPhase.COLLECTING_VERIFYING && config.useCollectButton) {
                collectTapSent = true
                lastCollectTapMs = nowMs
                val tx = (config.collectButtonX.coerceIn(0.05f, 0.96f) * w).coerceIn(mx, w - mx)
                val ty = (config.collectButtonY.coerceIn(0.06f, 0.95f) * h).coerceIn(my, h - my)
                val cmd = ScreenGestureCommand(tx, ty, tx, ty, 65L, -1, "TOPLA ${closest.kind.shortLabel}", nowMs, isTap = true)
                return CollectorDecision.TapCollectButton(
                    phase = phase,
                    lockedTarget = closest,
                    command = cmd,
                    xNorm = tx / w,
                    yNorm = ty / h,
                    reason = "Toplanıyor: ${closest.kind.shortLabel}",
                )
            }

            val safeDist = dist.coerceAtLeast(0.01f)
            val dragMs = (220.0 + safeDist * 760.0).toLong().coerceIn(220L, 520L)
            lastSteerEndMs = nowMs + dragMs + 90L
            return buildJoystickSteer(
                ux = (closest.centerX - 0.5f) / safeDist,
                uy = (closest.centerY - 0.5f) / safeDist,
                durationMs = dragMs,
                isBlindPatrol = false,
                phase = phase,
                target = closest,
                config = config,
                w = w,
                h = h,
                mx = mx,
                my = my,
                nowMs = nowMs,
                reason = "Kilitlendi: ${closest.kind.shortLabel}",
            )
        }

        // No verified crate visible: optional simple blind joystick patrol (ZERO minimap/coordinates!)
        if (lastNoTargetSinceMs == 0L) lastNoTargetSinceMs = nowMs
        if (!config.patrolEnabled) {
            return CollectorDecision.Hold(CollectorPhase.IDLE_SEARCHING, null, "Kutu aranıyor...")
        }
        if (isGestureInFlight || nowMs < lastSteerEndMs || (nowMs - lastNoTargetSinceMs) < blindPatrolIdleDelayMs) {
            return CollectorDecision.Hold(CollectorPhase.IDLE_SEARCHING, null, "Kutu aranıyor...")
        }
        val patrolGapMs = 1_400L
        if (lastPatrolMs > 0L && (nowMs - lastPatrolMs) < patrolGapMs) {
            return CollectorDecision.Hold(CollectorPhase.IDLE_SEARCHING, null, "Kör devriye...")
        }
        lastPatrolMs = nowMs
        val rad = Math.toRadians(blindPatrolAngleDeg)
        val ux = cos(rad).toFloat()
        val uy = sin(rad).toFloat()
        blindPatrolAngleDeg = (blindPatrolAngleDeg + 53.0) % 360.0
        val dragMs = 460L
        lastSteerEndMs = nowMs + dragMs + 140L

        return buildJoystickSteer(
            ux = ux,
            uy = uy,
            durationMs = dragMs,
            isBlindPatrol = true,
            phase = CollectorPhase.IDLE_SEARCHING,
            target = null,
            config = config,
            w = w,
            h = h,
            mx = mx,
            my = my,
            nowMs = nowMs,
            reason = "Kör devriye (kutu aranıyor)",
        )
    }

    private fun recordCollected(kind: BonusBoxKind) {
        when (kind) {
            BonusBoxKind.BLUE_BONUS -> collectedBonusCount++
            BonusBoxKind.GIFT_BOX -> collectedGiftCount++
            else -> Unit
        }
    }

    private fun buildJoystickSteer(
        ux: Float,
        uy: Float,
        durationMs: Long,
        isBlindPatrol: Boolean,
        phase: CollectorPhase,
        target: BonusBoxHit?,
        config: BotConfig,
        w: Float,
        h: Float,
        mx: Float,
        my: Float,
        nowMs: Long,
        reason: String,
    ): CollectorDecision.SteerJoystick {
        val baseR = config.joystickRadiusNorm.coerceIn(0.055f, 0.13f)
        val aspect = if (h > 0f) w / h else 2f
        val startX = (config.joystickX.coerceIn(0.04f, 0.85f) * w).coerceIn(mx, w - mx)
        val startY = (config.joystickY.coerceIn(0.10f, 0.92f) * h).coerceIn(my, h - my)
        val endX = ((config.joystickX + ux * baseR) * w).coerceIn(mx, w - mx)
        val endY = ((config.joystickY + uy * baseR * aspect) * h).coerceIn(my, h - my)
        val cmd = ScreenGestureCommand(
            startX = startX,
            startY = startY,
            endX = endX,
            endY = endY,
            durationMs = durationMs,
            targetTrackId = -1,
            targetLabel = if (isBlindPatrol) "BLIND PATROL" else "LOCK ${target?.kind?.shortLabel ?: "BOX"}",
            issuedAtMs = nowMs,
            isTap = false,
        )
        return CollectorDecision.SteerJoystick(
            phase = phase,
            lockedTarget = target,
            isBlindPatrol = isBlindPatrol,
            command = cmd,
            startXNorm = startX / w,
            startYNorm = startY / h,
            endXNorm = endX / w,
            endYNorm = endY / h,
            reason = reason,
        )
    }
}
