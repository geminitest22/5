package com.example.interaction

import com.example.core.TargetLock
import com.example.ocr.NpcOcrConfig
import com.example.ocr.NpcOcrDetection
import kotlin.math.hypot

sealed interface GesturePlanResult {
    data class Dispatch(val command: ScreenGestureCommand) : GesturePlanResult
    data class Skip(val reason: String) : GesturePlanResult
}

/**
 * Pure-Kotlin coordinate converter and safety gate for converting detected target positions
 * (normalized 0..1) into physical screen swipe gestures.
 *
 * Enforces:
 * - Strict blocking unless status == ARMED and serviceConnected == true
 * - Anti-overlap (blocks when a gesture is currently in flight)
 * - Cooldown interval between consecutive swipes
 * - Deadzone & target confidence thresholds
 * - Safe screen edge margins (avoids triggering Android/HyperOS system back or home gestures)
 */
object GesturePlanner {

    fun planSwipe(
        status: InteractionStatus,
        serviceConnected: Boolean,
        isGestureInFlight: Boolean,
        lastDispatchMs: Long,
        nowMs: Long,
        target: TargetLock?,
        anchorXNorm: Float,
        anchorYNorm: Float,
        screenWidthPx: Int,
        screenHeightPx: Int,
        config: InteractionConfig,
    ): GesturePlanResult {
        if (!serviceConnected) {
            return GesturePlanResult.Skip("service_disconnected")
        }
        if (status != InteractionStatus.ARMED) {
            return GesturePlanResult.Skip("status_${status.name.lowercase()}")
        }
        if (isGestureInFlight) {
            return GesturePlanResult.Skip("gesture_in_flight")
        }
        if (screenWidthPx <= 0 || screenHeightPx <= 0) {
            return GesturePlanResult.Skip("invalid_screen_size")
        }
        val elapsedMs = nowMs - lastDispatchMs
        if (lastDispatchMs > 0L && elapsedMs < config.cooldownMs.coerceAtLeast(100)) {
            return GesturePlanResult.Skip("cooldown_active")
        }
        if (target == null) {
            return GesturePlanResult.Skip("no_target_lock")
        }
        if (!target.objectClass.isCollectible && !target.isManualPin) {
            return GesturePlanResult.Skip("target_not_collectible")
        }
        if (target.confidence < config.minTargetConfidence) {
            return GesturePlanResult.Skip("low_confidence")
        }

        val w = screenWidthPx.toFloat()
        val h = screenHeightPx.toFloat()
        val marginX = (w * config.safeMarginFraction.coerceIn(0.02f, 0.15f))
        val marginY = (h * config.safeMarginFraction.coerceIn(0.02f, 0.15f))

        val startX = (anchorXNorm.coerceIn(0f, 1f) * w).coerceIn(marginX, w - marginX)
        val startY = (anchorYNorm.coerceIn(0f, 1f) * h).coerceIn(marginY, h - marginY)
        val rawTargetX = target.targetX.coerceIn(0f, 1f) * w
        val rawTargetY = target.targetY.coerceIn(0f, 1f) * h

        val sensitivity = config.movementSensitivity.coerceIn(0.3f, 2.0f)
        var dx = (rawTargetX - startX) * sensitivity
        var dy = (rawTargetY - startY) * sensitivity
        val rawDist = hypot(dx.toDouble(), dy.toDouble()).toFloat()

        if (rawDist < config.minDisplacementPx.coerceAtLeast(12f)) {
            return GesturePlanResult.Skip("within_deadzone")
        }

        val maxSwipePx = minOf(w, h) * config.maxSwipeFraction.coerceIn(0.08f, 0.45f)
        if (rawDist > maxSwipePx) {
            val scale = maxSwipePx / rawDist
            dx *= scale
            dy *= scale
        }

        val endX = (startX + dx).coerceIn(marginX, w - marginX)
        val endY = (startY + dy).coerceIn(marginY, h - marginY)
        val finalDist = hypot((endX - startX).toDouble(), (endY - startY).toDouble()).toFloat()

        if (finalDist < config.minDisplacementPx.coerceAtLeast(12f)) {
            return GesturePlanResult.Skip("clamped_within_deadzone")
        }

        val durationMs = config.gestureDurationMs.coerceIn(60, 600).toLong()
        return GesturePlanResult.Dispatch(
            ScreenGestureCommand(
                startX = startX,
                startY = startY,
                endX = endX,
                endY = endY,
                durationMs = durationMs,
                targetTrackId = target.trackId,
                targetLabel = "${target.label} (${target.objectClass.shortLabel})",
                issuedAtMs = nowMs,
                isTap = false,
            )
        )
    }

    /**
     * Converts a matched NPC OCR text detection into a short, clamped screen tap at
     * (centerX * width, centerY * height + yOffsetPx).
     */
    fun planNpcTap(
        status: InteractionStatus,
        serviceConnected: Boolean,
        isGestureInFlight: Boolean,
        lastDispatchMs: Long,
        nowMs: Long,
        detection: NpcOcrDetection?,
        screenWidthPx: Int,
        screenHeightPx: Int,
        ocrConfig: NpcOcrConfig,
        safeMarginFraction: Float = 0.04f,
    ): GesturePlanResult {
        if (!serviceConnected) {
            return GesturePlanResult.Skip("service_disconnected")
        }
        if (status != InteractionStatus.ARMED) {
            return GesturePlanResult.Skip("status_${status.name.lowercase()}")
        }
        if (isGestureInFlight) {
            return GesturePlanResult.Skip("gesture_in_flight")
        }
        if (screenWidthPx <= 0 || screenHeightPx <= 0) {
            return GesturePlanResult.Skip("invalid_screen_size")
        }
        val elapsedMs = nowMs - lastDispatchMs
        if (lastDispatchMs > 0L && elapsedMs < ocrConfig.tapCooldownMs.coerceIn(150, 5000)) {
            return GesturePlanResult.Skip("cooldown_active")
        }
        if (detection == null) {
            return GesturePlanResult.Skip("no_npc_match")
        }

        val w = screenWidthPx.toFloat()
        val h = screenHeightPx.toFloat()
        val marginX = w * safeMarginFraction.coerceIn(0.01f, 0.12f)
        val marginY = h * safeMarginFraction.coerceIn(0.01f, 0.12f)

        val tapX = (detection.centerX.coerceIn(0f, 1f) * w).coerceIn(marginX, w - marginX)
        val tapY = (detection.centerY.coerceIn(0f, 1f) * h + ocrConfig.yOffsetPx.toFloat())
            .coerceIn(marginY, h - marginY)
        val durationMs = ocrConfig.tapDurationMs.coerceIn(50, 80).toLong()

        return GesturePlanResult.Dispatch(
            ScreenGestureCommand(
                startX = tapX,
                startY = tapY,
                endX = tapX,
                endY = tapY,
                durationMs = durationMs,
                targetTrackId = -1,
                targetLabel = "NPC ${detection.matchedTargetName}",
                issuedAtMs = nowMs,
                isTap = true,
            )
        )
    }
}
