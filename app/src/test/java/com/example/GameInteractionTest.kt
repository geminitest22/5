package com.example

import com.example.core.GameObjectClass
import com.example.core.TargetLock
import com.example.interaction.GesturePlanResult
import com.example.interaction.GesturePlanner
import com.example.interaction.InteractionConfig
import com.example.interaction.InteractionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GameInteractionTest {

    private fun collectibleLock(
        x: Float = 0.75f,
        y: Float = 0.35f,
        confidence: Float = 0.85f,
        objectClass: GameObjectClass = GameObjectClass.WHITE_SPHERE,
        isManualPin: Boolean = false,
    ) = TargetLock(
        trackId = 7,
        label = "TRK-07",
        objectClass = objectClass,
        targetX = x,
        targetY = y,
        distanceNorm = 0.35f,
        deltaX = x - 0.5f,
        deltaY = y - 0.7f,
        bearingDegrees = 35f,
        confidence = confidence,
        priorityScore = 0.8f,
        isManualPin = isManualPin,
        usedAutoShipAnchor = true,
    )

    @Test
    fun convertsNormalizedCoordinatesIntoClampedScreenSwipe() {
        val result = GesturePlanner.planSwipe(
            status = InteractionStatus.ARMED,
            serviceConnected = true,
            isGestureInFlight = false,
            lastDispatchMs = 0L,
            nowMs = 1000L,
            target = collectibleLock(x = 0.80f, y = 0.30f),
            anchorXNorm = 0.50f,
            anchorYNorm = 0.70f,
            screenWidthPx = 1080,
            screenHeightPx = 2400,
            config = InteractionConfig(
                gestureDurationMs = 180,
                movementSensitivity = 1.0f,
                cooldownMs = 300,
                minDisplacementPx = 30f,
                safeMarginFraction = 0.06f,
                maxSwipeFraction = 0.24f,
            ),
        )

        assertTrue("Expected Dispatch, got $result", result is GesturePlanResult.Dispatch)
        val cmd = (result as GesturePlanResult.Dispatch).command
        assertEquals(540f, cmd.startX, 1f)
        assertEquals(1680f, cmd.startY, 1f)
        assertTrue(cmd.endX > cmd.startX)
        assertTrue(cmd.endY < cmd.startY)
        assertEquals(180L, cmd.durationMs)
        // Clamped within maxSwipeFraction * min(1080, 2400) = 259.2px
        assertTrue(cmd.displacementPx <= 261f)
    }

    @Test
    fun blocksGesturesWhenPausedStoppedEmergencyStoppedOrDisconnected() {
        val blockedStatuses = listOf(
            InteractionStatus.DISABLED,
            InteractionStatus.ENABLED_IDLE,
            InteractionStatus.PAUSED,
            InteractionStatus.EMERGENCY_STOPPED,
            InteractionStatus.ERROR,
        )
        for (status in blockedStatuses) {
            val res = GesturePlanner.planSwipe(
                status = status,
                serviceConnected = true,
                isGestureInFlight = false,
                lastDispatchMs = 0L,
                nowMs = 5000L,
                target = collectibleLock(),
                anchorXNorm = 0.5f,
                anchorYNorm = 0.7f,
                screenWidthPx = 1080,
                screenHeightPx = 2400,
                config = InteractionConfig(),
            )
            assertTrue("Expected Skip for $status, got $res", res is GesturePlanResult.Skip)
        }

        val disconnected = GesturePlanner.planSwipe(
            status = InteractionStatus.ARMED,
            serviceConnected = false,
            isGestureInFlight = false,
            lastDispatchMs = 0L,
            nowMs = 5000L,
            target = collectibleLock(),
            anchorXNorm = 0.5f,
            anchorYNorm = 0.7f,
            screenWidthPx = 1080,
            screenHeightPx = 2400,
            config = InteractionConfig(),
        )
        assertTrue(disconnected is GesturePlanResult.Skip)
    }

    @Test
    fun preventsOverlappingGesturesAndEnforcesCooldown() {
        val inFlight = GesturePlanner.planSwipe(
            status = InteractionStatus.ARMED,
            serviceConnected = true,
            isGestureInFlight = true,
            lastDispatchMs = 0L,
            nowMs = 5000L,
            target = collectibleLock(),
            anchorXNorm = 0.5f,
            anchorYNorm = 0.7f,
            screenWidthPx = 1080,
            screenHeightPx = 2400,
            config = InteractionConfig(),
        )
        assertEquals(GesturePlanResult.Skip("gesture_in_flight"), inFlight)

        val cooling = GesturePlanner.planSwipe(
            status = InteractionStatus.ARMED,
            serviceConnected = true,
            isGestureInFlight = false,
            lastDispatchMs = 4850L,
            nowMs = 5000L,
            target = collectibleLock(),
            anchorXNorm = 0.5f,
            anchorYNorm = 0.7f,
            screenWidthPx = 1080,
            screenHeightPx = 2400,
            config = InteractionConfig(cooldownMs = 320),
        )
        assertEquals(GesturePlanResult.Skip("cooldown_active"), cooling)
    }

    @Test
    fun respectsDeadzoneConfidenceAndSafeEdgeMargins() {
        val tinyMove = GesturePlanner.planSwipe(
            status = InteractionStatus.ARMED,
            serviceConnected = true,
            isGestureInFlight = false,
            lastDispatchMs = 0L,
            nowMs = 5000L,
            target = collectibleLock(x = 0.505f, y = 0.695f),
            anchorXNorm = 0.50f,
            anchorYNorm = 0.70f,
            screenWidthPx = 1080,
            screenHeightPx = 2400,
            config = InteractionConfig(minDisplacementPx = 40f),
        )
        assertEquals(GesturePlanResult.Skip("within_deadzone"), tinyMove)

        val lowConf = GesturePlanner.planSwipe(
            status = InteractionStatus.ARMED,
            serviceConnected = true,
            isGestureInFlight = false,
            lastDispatchMs = 0L,
            nowMs = 5000L,
            target = collectibleLock(confidence = 0.40f),
            anchorXNorm = 0.50f,
            anchorYNorm = 0.70f,
            screenWidthPx = 1080,
            screenHeightPx = 2400,
            config = InteractionConfig(minTargetConfidence = 0.55f),
        )
        assertEquals(GesturePlanResult.Skip("low_confidence"), lowConf)

        // Target pinned at extreme edge must clamp start & end strictly inside safe margins
        val clamped = GesturePlanner.planSwipe(
            status = InteractionStatus.ARMED,
            serviceConnected = true,
            isGestureInFlight = false,
            lastDispatchMs = 0L,
            nowMs = 5000L,
            target = collectibleLock(x = 1.0f, y = 0.0f),
            anchorXNorm = 0.99f,
            anchorYNorm = 0.25f,
            screenWidthPx = 1080,
            screenHeightPx = 2400,
            config = InteractionConfig(safeMarginFraction = 0.08f, minDisplacementPx = 20f),
        )
        assertTrue(clamped is GesturePlanResult.Dispatch)
        val cmd = (clamped as GesturePlanResult.Dispatch).command
        val marginX = 1080f * 0.08f
        val marginY = 2400f * 0.08f
        assertTrue(cmd.startX in marginX..(1080f - marginX))
        assertTrue(cmd.endX in marginX..(1080f - marginX))
        assertTrue(cmd.endY in marginY..(2400f - marginY))
    }

    @Test
    fun skipsNonCollectibleTargetsUnlessManuallyPinned() {
        val enemyUnpinned = GesturePlanner.planSwipe(
            status = InteractionStatus.ARMED,
            serviceConnected = true,
            isGestureInFlight = false,
            lastDispatchMs = 0L,
            nowMs = 5000L,
            target = collectibleLock(objectClass = GameObjectClass.ENEMY, isManualPin = false),
            anchorXNorm = 0.5f,
            anchorYNorm = 0.7f,
            screenWidthPx = 1080,
            screenHeightPx = 2400,
            config = InteractionConfig(),
        )
        assertEquals(GesturePlanResult.Skip("target_not_collectible"), enemyUnpinned)

        val enemyPinned = GesturePlanner.planSwipe(
            status = InteractionStatus.ARMED,
            serviceConnected = true,
            isGestureInFlight = false,
            lastDispatchMs = 0L,
            nowMs = 5000L,
            target = collectibleLock(objectClass = GameObjectClass.ENEMY, isManualPin = true),
            anchorXNorm = 0.5f,
            anchorYNorm = 0.7f,
            screenWidthPx = 1080,
            screenHeightPx = 2400,
            config = InteractionConfig(),
        )
        assertTrue(enemyPinned is GesturePlanResult.Dispatch)
    }
}
