package com.example.bot

import com.example.interaction.ScreenGestureCommand
import java.util.Locale
import kotlin.math.hypot

/**
 * Pure-Kotlin helper computing normalized joystick drags, standoff Boss Kiting vectors,
 * and Space Aces radar minimap tap coordinates for [BotStateMachine].
 */
internal object BotSteeringHelper {

    fun buildTapCommand(
        xNorm: Float,
        yNorm: Float,
        yOffsetPx: Int,
        label: String,
        screenWidthPx: Float,
        screenHeightPx: Float,
        marginX: Float,
        marginY: Float,
        tapDurationMs: Long,
        nowMs: Long,
    ): Triple<Float, Float, ScreenGestureCommand> {
        val tx = (xNorm.coerceIn(0f, 1f) * screenWidthPx).coerceIn(marginX, screenWidthPx - marginX)
        val ty = (yNorm.coerceIn(0f, 1f) * screenHeightPx + yOffsetPx.toFloat()).coerceIn(marginY, screenHeightPx - marginY)
        val cmd = ScreenGestureCommand(
            startX = tx,
            startY = ty,
            endX = tx,
            endY = ty,
            durationMs = tapDurationMs,
            targetTrackId = -1,
            targetLabel = label,
            issuedAtMs = nowMs,
            isTap = true,
        )
        return Triple(tx / screenWidthPx, ty / screenHeightPx, cmd)
    }

    fun buildJoystickVectorDrag(
        ux: Float,
        uy: Float,
        radiusScale: Float,
        dragDurationMs: Long,
        label: String,
        config: BotConfig,
        screenWidthPx: Float,
        screenHeightPx: Float,
        marginX: Float,
        marginY: Float,
        nowMs: Long,
    ): Pair<Pair<Float, Float>, Pair<Pair<Float, Float>, ScreenGestureCommand>> {
        val baseR = config.joystickRadiusNorm.coerceIn(0.035f, 0.14f) * radiusScale.coerceIn(0.35f, 1.15f)
        val aspect = if (screenHeightPx > 0f) screenWidthPx / screenHeightPx else 2f
        val startX = (config.joystickX.coerceIn(0.04f, 0.90f) * screenWidthPx).coerceIn(marginX, screenWidthPx - marginX)
        val startY = (config.joystickY.coerceIn(0.10f, 0.92f) * screenHeightPx).coerceIn(marginY, screenHeightPx - marginY)
        val endX = ((config.joystickX + ux * baseR) * screenWidthPx).coerceIn(marginX, screenWidthPx - marginX)
        val endY = ((config.joystickY + uy * baseR * aspect) * screenHeightPx).coerceIn(marginY, screenHeightPx - marginY)
        val cmd = ScreenGestureCommand(
            startX = startX,
            startY = startY,
            endX = endX,
            endY = endY,
            durationMs = dragDurationMs,
            targetTrackId = -1,
            targetLabel = label,
            issuedAtMs = nowMs,
            isTap = false,
        )
        return (startX / screenWidthPx to startY / screenHeightPx) to ((endX / screenWidthPx to endY / screenHeightPx) to cmd)
    }

    /**
     * Computes a standoff Boss Kiting action (for heavy bosses such as Dreadnex or Sirelon)
     * that pushes outward when the boss gets too close (< 0.18), orbits tangentially in the
     * optimal firing band (0.18..0.29), and nudges gently inward only if drifting past 0.29.
     */
    fun buildBossKitingAction(
        enemyX: Float,
        enemyY: Float,
        npcDisplayLabel: String,
        activeNpcOrNull: String?,
        radiusScale: Float,
        config: BotConfig,
        screenWidthPx: Float,
        screenHeightPx: Float,
        marginX: Float,
        marginY: Float,
        nowMs: Long,
    ): BotTickDecision.Act {
        val dx = enemyX - 0.50f
        val dy = enemyY - 0.51f
        val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(0.01f)
        val towardX = dx / dist
        val towardY = dy / dist
        // Tangential vector around enemy (perpendicular to ship->enemy line)
        val tanX = -towardY
        val tanY = towardX

        val (radialWeight, modeLabel) = when {
            dist < 0.18f -> -0.84f to "Uzaklaş"
            dist > 0.29f -> 0.70f to "Yaklaş"
            else -> -0.15f to "Sabit Menzil"
        }
        val tangentWeight = if (dist < 0.18f) 0.54f else if (dist > 0.29f) 0.71f else 0.98f

        val rawVx = tanX * tangentWeight + towardX * radialWeight
        val rawVy = tanY * tangentWeight + towardY * radialWeight
        val mag = hypot(rawVx.toDouble(), rawVy.toDouble()).toFloat().coerceAtLeast(0.01f)
        val ux = rawVx / mag
        val uy = rawVy / mag

        val dragMs = config.orbitDragDurationMs.coerceIn(160, 520).toLong()
        val (startPair, endAndCmd) = buildJoystickVectorDrag(
            ux = ux,
            uy = uy,
            radiusScale = radiusScale.coerceIn(0.75f, 1.05f),
            dragDurationMs = dragMs,
            label = "BOSS KITE $npcDisplayLabel",
            config = config,
            screenWidthPx = screenWidthPx,
            screenHeightPx = screenHeightPx,
            marginX = marginX,
            marginY = marginY,
            nowMs = nowMs,
        )
        val (endPair, cmd) = endAndCmd
        val distText = String.format(Locale.US, "%.2f", dist)
        return BotTickDecision.Act(
            nextState = BotState.ATTACKING,
            kind = BotActionKind.ORBIT_DRAG,
            reason = "Boss Kiting ($modeLabel • d=$distText)",
            xNorm = startPair.first,
            yNorm = startPair.second,
            endXNorm = endPair.first,
            endYNorm = endPair.second,
            command = cmd,
            activeNpcName = activeNpcOrNull,
        )
    }

    fun isBossNpcName(name: String?): Boolean {
        if (name.isNullOrBlank()) return false
        return name.contains("dreadnex", ignoreCase = true) ||
            name.contains("sirelon", ignoreCase = true) ||
            name.contains("ultra", ignoreCase = true)
    }
}
