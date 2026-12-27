package com.example

import com.example.ai.AiConfig
import com.example.bot.BotActionKind
import com.example.bot.BotConfig
import com.example.bot.BotState
import com.example.bot.BotStateMachine
import com.example.bot.BotTickDecision
import com.example.bot.PortalDetection
import com.example.bot.PortalSource
import com.example.bot.SpaceAcesMapNavigator
import com.example.core.NormalizedBox
import com.example.ocr.NpcOcrDetection
import com.example.ocr.SpaceAcesScreenCueMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MapNavigationAndStartupSelectionTest {

    private fun sampleOcr(name: String = "Blukaner") = NpcOcrDetection(
        matchedTargetName = name,
        recognizedText = name,
        box = NormalizedBox(0.30f, 0.35f, 0.42f, 0.39f),
        centerX = 0.36f,
        centerY = 0.37f,
        editDistance = 0,
        confidenceScore = 1.0f,
        isPrimaryTarget = true,
        detectedAtMs = 1_000L,
    )

    @Test
    fun spaceAcesMapNavigatorComputesMultiHopRoutesAndResolvesFactions() {
        val m1ToM3 = SpaceAcesMapNavigator.computeRoute("M-1", "M-3")
        assertFalse(m1ToM3.isAtTarget)
        assertEquals(listOf("M-1", "M-2", "M-3"), m1ToM3.path)
        assertEquals("M-2", m1ToM3.nextHopMap)
        assertNotNull(m1ToM3.expectedMinimapU)
        assertNotNull(m1ToM3.expectedMinimapV)

        // Generic X-3 resolves to Venus V-3 when current map is V-1
        val v1ToX3 = SpaceAcesMapNavigator.computeRoute("V-1", "X-3")
        assertEquals("V-3", v1ToX3.resolvedTargetMap)
        assertEquals(listOf("V-1", "V-2", "V-3"), v1ToX3.path)
        assertEquals("V-2", v1ToX3.nextHopMap)

        // Cross-faction route through Battle Maps: M-1 -> M-2 -> B-1
        val m1ToB1 = SpaceAcesMapNavigator.computeRoute("M-1", "B-1")
        assertEquals(listOf("M-1", "M-2", "B-1"), m1ToB1.path)
        assertEquals("M-2", m1ToB1.nextHopMap)

        // OCR map extraction covers E-, V-, B-, and M- maps
        assertEquals("E-2", SpaceAcesScreenCueMatcher.extractCurrentMapName("E-2 : 14 / 40", 0.91f, 0.27f))
        assertEquals("V-4", SpaceAcesScreenCueMatcher.extractCurrentMapName("V-4 : 21 / 80", 0.91f, 0.27f))
        assertEquals("B-1", SpaceAcesScreenCueMatcher.extractCurrentMapName("B-1 : 9 / 55", 0.91f, 0.27f))
    }

    @Test
    fun navigatorPicksRightMinimapPortalAndSteersJoystickWhenGateVisible() {
        val route = SpaceAcesMapNavigator.computeRoute("M-1", "M-3") // nextHop = M-2 at (0.84, 0.22)
        val eventGateBlip = PortalDetection(
            id = "mm-event",
            centerX = 0.87f,
            centerY = 0.21f,
            radiusNorm = 0.015f,
            confidence = 0.90f,
            source = PortalSource.MINIMAP_MARKER,
            minimapU = 0.20f,
            minimapV = 0.82f,
            detectedAtMs = 1_000L,
        )
        val m2GateBlip = PortalDetection(
            id = "mm-m2",
            centerX = 0.96f,
            centerY = 0.06f,
            radiusNorm = 0.015f,
            confidence = 0.82f,
            source = PortalSource.MINIMAP_MARKER,
            minimapU = 0.84f,
            minimapV = 0.22f,
            detectedAtMs = 1_000L,
        )
        val picked = SpaceAcesMapNavigator.pickBestMinimapPortal(listOf(eventGateBlip, m2GateBlip), route)
        assertEquals("mm-m2", picked?.id)

        // When no portal blip is visible on M-1 while targeting M-3, taps expected M-2 corner on minimap
        val sm = BotStateMachine()
        val cfg = BotConfig.userSelectableInitial().copy(
            portalDetectionEnabled = true,
            autoJumpToTargetMap = true,
            targetMapLabel = "M-3",
            huntNpcsEnabled = true,
        )
        val blindCornerMove = sm.decide(
            nowMs = 1_000L,
            config = cfg,
            serviceConnected = true,
            isArmed = true,
            isGestureInFlight = false,
            lastDispatchMs = 0L,
            ocrDetection = sampleOcr("Blukaner"),
            visualEnemy = null,
            collectibleTarget = null,
            screenWidthPx = 2400,
            screenHeightPx = 1080,
            currentMapName = "M-1",
        ) as BotTickDecision.Act
        assertEquals(BotState.TRAVELING, blindCornerMove.nextState)
        assertEquals(BotActionKind.PORTAL_MOVE, blindCornerMove.kind)
        assertTrue(blindCornerMove.command.isTap)
        // Must tap inside top-right corner of calibrated minimap (not engage Blukaner!)
        assertTrue(blindCornerMove.xNorm > 0.92f)
        assertTrue(blindCornerMove.yNorm < 0.12f)

        // When portal ring appears on screen away from ship -> MUST steer left joystick (isTap = false)
        val visiblePortal = PortalDetection(
            id = "ring-m2",
            centerX = 0.72f,
            centerY = 0.35f,
            radiusNorm = 0.08f,
            confidence = 0.88f,
            source = PortalSource.VISION_RING,
            destinationLabel = "M-2",
            detectedAtMs = 2_000L,
        )
        val joyFly = sm.decide(
            nowMs = 2_000L,
            config = cfg,
            serviceConnected = true,
            isArmed = true,
            isGestureInFlight = false,
            lastDispatchMs = 1_000L,
            ocrDetection = null,
            visualEnemy = null,
            collectibleTarget = null,
            screenWidthPx = 2400,
            screenHeightPx = 1080,
            detectedPortals = listOf(visiblePortal),
            currentMapName = "M-1",
        ) as BotTickDecision.Act
        assertEquals(BotState.TRAVELING, joyFly.nextState)
        assertEquals(BotActionKind.PORTAL_MOVE, joyFly.kind)
        assertFalse(joyFly.command.isTap)
        assertTrue(joyFly.endXNorm!! > joyFly.xNorm) // portal is right of ship -> pull right

        // Arrives on M-3 -> stops traveling and resumes hunting!
        val arrived = sm.decide(
            nowMs = 5_000L,
            config = cfg,
            serviceConnected = true,
            isArmed = true,
            isGestureInFlight = false,
            lastDispatchMs = 2_000L,
            ocrDetection = sampleOcr("Sylox"),
            visualEnemy = null,
            collectibleTarget = null,
            screenWidthPx = 2400,
            screenHeightPx = 1080,
            currentMapName = "M-3",
        ) as BotTickDecision.Act
        assertEquals(BotState.LOCKING, arrived.nextState)
        assertEquals(BotActionKind.OCR_LOCK, arrived.kind)
    }

    @Test
    fun userSelectableInitialStartsWithAllGameplayAndAiModulesDisabled() {
        val initBot = BotConfig.userSelectableInitial()
        val initAi = AiConfig.userSelectableInitial()

        assertFalse(initBot.hasAnyActiveModule())
        assertEquals(0, initBot.activeFeatureCount())
        assertFalse(initBot.huntNpcsEnabled)
        assertFalse(initBot.collectBoxesEnabled)
        assertFalse(initBot.patrolEnabled)
        assertFalse(initBot.portalDetectionEnabled)
        assertFalse(initAi.hasAnyActiveAiFeature())
        assertTrue(initAi.liquidGlassBlurEnabled)

        val sm = BotStateMachine()
        val decision = sm.decide(
            nowMs = 1_000L,
            config = initBot,
            serviceConnected = true,
            isArmed = true,
            isGestureInFlight = false,
            lastDispatchMs = 0L,
            ocrDetection = sampleOcr("Blukaner"),
            visualEnemy = null,
            collectibleTarget = null,
            screenWidthPx = 2400,
            screenHeightPx = 1080,
        ) as BotTickDecision.Hold
        assertEquals(BotState.IDLE, decision.state)
    }
}
