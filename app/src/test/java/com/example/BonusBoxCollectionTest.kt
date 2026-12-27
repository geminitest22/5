package com.example

import com.example.bot.BonusBoxHit
import com.example.bot.BonusBoxKind
import com.example.bot.BotActionKind
import com.example.bot.BotConfig
import com.example.bot.BotState
import com.example.bot.BotStateMachine
import com.example.bot.BotTickDecision
import com.example.bot.PortalDetection
import com.example.bot.PortalSource
import com.example.core.NormalizedBox
import com.example.ocr.NpcOcrDetection
import com.example.ocr.SpaceAcesScreenCueMatcher
import com.example.vision.BonusBoxDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class BonusBoxCollectionTest {

    private fun rgb(r: Int, g: Int, b: Int): Int =
        (0xFF shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

    private fun sampleOcr(name: String = "Elite Blukaner") = NpcOcrDetection(
        matchedTargetName = name,
        recognizedText = name,
        box = NormalizedBox(0.45f, 0.45f, 0.55f, 0.49f),
        centerX = 0.50f,
        centerY = 0.47f,
        editDistance = 0,
        confidenceScore = 1.0f,
        isPrimaryTarget = true,
        detectedAtMs = 1_000L,
    )

    @Test
    fun bonusBoxDetectorFindsBlueAndGoldCratesAndIgnoresMarsHudShipAndPortals() {
        val w = 360
        val h = 180
        val marsRust = rgb(162, 75, 43)
        val cfg = BotConfig()

        // 1. Plain Mars background + HUD cyan/gold fake clusters + center ship glow -> NO false positive
        val clean = IntArray(w * h) { marsRust }
        fun fillRect(buf: IntArray, cxNorm: Float, cyNorm: Float, halfW: Int, halfH: Int, color: Int) {
            val cx = (cxNorm * w).toInt()
            val cy = (cyNorm * h).toInt()
            for (y in (cy - halfH)..(cy + halfH)) {
                for (x in (cx - halfW)..(cx + halfW)) {
                    if (x in 0 until w && y in 0 until h) {
                        buf[y * w + x] = color
                    }
                }
            }
        }
        val blueGlow = rgb(40, 210, 255)
        val goldGlow = rgb(245, 200, 65)
        // Right utility cluster / Collect button / Joystick / Top-left HUD / Center ship sprite
        fillRect(clean, cfg.collectButtonX, cfg.collectButtonY, 4, 4, blueGlow)
        fillRect(clean, cfg.fireButtonX, cfg.fireButtonY, 4, 4, goldGlow)
        fillRect(clean, cfg.joystickX, cfg.joystickY, 4, 4, blueGlow)
        fillRect(clean, 0.20f, 0.12f, 4, 4, goldGlow)
        fillRect(clean, 0.50f, 0.49f, 4, 4, blueGlow)
        assertNull(BonusBoxDetector.detect(clean, w, h, cfg))

        // 2. Blue bonus box at (0.48, 0.68) matching video frame 00:27 -> detected as BLUE_BONUS
        val withBlueBox = clean.copyOf()
        fillRect(withBlueBox, 0.48f, 0.68f, 4, 4, blueGlow)
        val blueHit = BonusBoxDetector.detect(withBlueBox, w, h, cfg, nowMs = 2000L)
        assertNotNull(blueHit)
        assertEquals(BonusBoxKind.BLUE_BONUS, blueHit!!.kind)
        assertTrue(abs(blueHit.centerX - 0.48f) < 0.03f)
        assertTrue(abs(blueHit.centerY - 0.68f) < 0.03f)

        // 3. Same blue cluster overlapping a known VISION_RING portal -> suppressed
        val portal = PortalDetection(
            id = "ring-0",
            centerX = 0.48f,
            centerY = 0.68f,
            radiusNorm = 0.08f,
            confidence = 0.85f,
            source = PortalSource.VISION_RING,
            detectedAtMs = 2000L,
        )
        assertNull(BonusBoxDetector.detect(withBlueBox, w, h, cfg, knownPortals = listOf(portal)))

        // 4. Warm gold cargo crate in playfield at (0.42, 0.44) -> detected as GOLD_CARGO
        val withGoldCargo = clean.copyOf()
        fillRect(withGoldCargo, 0.42f, 0.44f, 4, 4, goldGlow)
        val goldHit = BonusBoxDetector.detect(withGoldCargo, w, h, cfg, nowMs = 2500L)
        assertNotNull(goldHit)
        assertEquals(BonusBoxKind.GOLD_CARGO, goldHit!!.kind)
        assertTrue(abs(goldHit.centerX - 0.42f) < 0.03f)
        assertTrue(abs(goldHit.centerY - 0.44f) < 0.03f)
    }

    @Test
    fun botSteersJoystickTowardBonusBoxThenTapsCollectButtonWhenNear() {
        val sm = BotStateMachine()
        val cfg = BotConfig(
            patrolEnabled = false,
            huntNpcsEnabled = false,
            collectBoxesEnabled = true,
            useCollectButton = true,
            minTapCooldownMs = 220,
            collectButtonX = 0.605f,
            collectButtonY = 0.76f,
        )

        // Box spotted below-left of ship at (0.44, 0.70) -> MUST drag left joystick (NOT tap open space!)
        val farBox = BonusBoxHit(
            centerX = 0.44f,
            centerY = 0.70f,
            widthNorm = 0.025f,
            heightNorm = 0.042f,
            confidence = 0.88f,
            kind = BonusBoxKind.BLUE_BONUS,
            detectedAtMs = 1_000L,
        )
        val steer = sm.decide(
            nowMs = 1_000L,
            config = cfg,
            serviceConnected = true,
            isArmed = true,
            isGestureInFlight = false,
            lastDispatchMs = 0L,
            ocrDetection = null,
            visualEnemy = null,
            collectibleTarget = null,
            screenWidthPx = 2400,
            screenHeightPx = 1080,
            bonusBoxHit = farBox,
        ) as BotTickDecision.Act

        assertEquals(BotState.COLLECTING, steer.nextState)
        assertEquals(BotActionKind.COLLECT, steer.kind)
        assertFalse(steer.command.isTap)
        assertEquals(cfg.joystickX, steer.xNorm, 0.01f)
        assertEquals(cfg.joystickY, steer.yNorm, 0.01f)
        assertNotNull(steer.endXNorm)
        assertNotNull(steer.endYNorm)
        // Box is below-left of ship (0.44 < 0.50, 0.70 > 0.51) -> joystick pulls left & down!
        assertTrue(steer.endXNorm!! < steer.xNorm)
        assertTrue(steer.endYNorm!! > steer.yNorm)

        // While flying to farBox, a distant second box appears -> MUST NOT switch to second box!
        val otherSideBox = BonusBoxHit(0.75f, 0.30f, 0.025f, 0.04f, 0.90f, BonusBoxKind.GOLD_CARGO, 1_300L)
        val stayLocked = sm.decide(
            nowMs = 1_300L,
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
            bonusBoxHit = otherSideBox,
        ) as BotTickDecision.Hold
        assertEquals(BotState.COLLECTING, stayLocked.state)

        // Ship reaches box proximity (0.48, 0.56) -> MUST tap Space Aces Collect button!
        val nearBox = farBox.copy(centerX = 0.48f, centerY = 0.56f, detectedAtMs = 1_650L)
        val tapCollect = sm.decide(
            nowMs = 1_650L,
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
            bonusBoxHit = nearBox,
        ) as BotTickDecision.Act

        assertEquals(BotState.COLLECTING, tapCollect.nextState)
        assertEquals(BotActionKind.COLLECT_TAP, tapCollect.kind)
        assertTrue(tapCollect.command.isTap)
        assertEquals(cfg.collectButtonX, tapCollect.xNorm, 0.01f)
        assertEquals(cfg.collectButtonY, tapCollect.yNorm, 0.01f)

        // OCR confirms darkonit reward -> clears box lock so second box can now be collected!
        val nextBoxSteer = sm.decide(
            nowMs = 2_000L,
            config = cfg,
            serviceConnected = true,
            isArmed = true,
            isGestureInFlight = false,
            lastDispatchMs = 1_650L,
            ocrDetection = null,
            visualEnemy = null,
            collectibleTarget = null,
            screenWidthPx = 2400,
            screenHeightPx = 1080,
            bonusBoxHit = otherSideBox.copy(detectedAtMs = 2_000L),
            boxRewardTimestampMs = 1_950L,
        ) as BotTickDecision.Act
        assertEquals(BotActionKind.COLLECT, nextBoxSteer.kind)
        assertTrue(nextBoxSteer.endXNorm!! > nextBoxSteer.xNorm)
    }

    @Test
    fun darkonitBoxRewardDoesNotCancelActiveNpcLock() {
        assertTrue(SpaceAcesScreenCueMatcher.isBoxRewardLine("You have received 100 darkonit", 0.18f, 0.16f))
        assertTrue(SpaceAcesScreenCueMatcher.isBoxRewardLine("You have received 1 Ace Gateway Shard", 0.22f, 0.20f))
        assertFalse(SpaceAcesScreenCueMatcher.isKillRewardLine("You have received 100 darkonit", 0.18f, 0.16f))
        assertTrue(SpaceAcesScreenCueMatcher.isNothingToCollectLine("Nothing to collect in sight", 0.20f, 0.18f))

        val sm = BotStateMachine()
        val cfg = BotConfig(autoFireEnabled = true, orbitEnabled = true, minTapCooldownMs = 220)

        // Lock NPC + immediate fire
        sm.decide(1_000L, cfg, true, true, false, 0L, sampleOcr("Elite Blukaner"), null, null, 2400, 1080)
        sm.decide(1_300L, cfg, true, true, false, 1_000L, sampleOcr("Elite Blukaner"), null, null, 2400, 1080)

        // Near box appears during fight -> taps Collect button while keeping Elite Blukaner engaged
        val boxNear = BonusBoxHit(0.54f, 0.52f, 0.02f, 0.04f, 0.90f, BonusBoxKind.BLUE_BONUS, 1_600L)
        val collectTap = sm.decide(
            1_600L, cfg, true, true, false, 1_300L,
            sampleOcr("Elite Blukaner"), null, null, 2400, 1080,
            bonusBoxHit = boxNear,
        ) as BotTickDecision.Act
        assertEquals(BotActionKind.COLLECT_TAP, collectTap.kind)
        assertEquals("Elite Blukaner", collectTap.activeNpcName)

        // Box reward arrives -> clears box lock and immediately resumes orbiting same NPC!
        val resumeOrbit = sm.decide(
            2_100L, cfg, true, true, false, 1_600L,
            sampleOcr("Elite Blukaner"), null, null, 2400, 1080,
            boxRewardTimestampMs = 2_050L,
        ) as BotTickDecision.Act
        assertEquals(BotActionKind.ORBIT_DRAG, resumeOrbit.kind)
        assertEquals("Elite Blukaner", resumeOrbit.activeNpcName)
    }
}
