package com.example

import com.example.bot.BotActionKind
import com.example.bot.BotConfig
import com.example.bot.BotState
import com.example.bot.BotStateMachine
import com.example.bot.BotTickDecision
import com.example.bot.JumpPromptDetection
import com.example.bot.PortalDetection
import com.example.bot.PortalSource
import com.example.ocr.SpaceAcesScreenCueMatcher
import com.example.vision.PortalDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

class PortalDetectionTest {

    private fun rgb(r: Int, g: Int, b: Int): Int =
        (0xFF shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

    @Test
    fun portalDetectorFindsCyanJumpGateRingAndIgnoresHud() {
        val w = 320
        val h = 180
        val pixels = IntArray(w * h) { rgb(5, 10, 22) }

        // Draw a cyan jump-gate vortex ring at playfield center-left (0.38, 0.45)
        val cx = (0.38f * w).toInt()
        val cy = (0.45f * h).toInt()
        val outerR = 20
        val innerR = 13
        for (y in (cy - outerR - 1)..(cy + outerR + 1)) {
            for (x in (cx - outerR - 1)..(cx + outerR + 1)) {
                val d = hypot((x - cx).toDouble(), (y - cy).toDouble())
                if (d in innerR.toDouble()..outerR.toDouble()) {
                    pixels[y * w + x] = rgb(35, 220, 255)
                }
            }
        }

        // Also draw cyan noise inside excluded top-left HUD and bottom-right fire wheel
        for (y in 4..18) {
            for (x in 12..40) {
                pixels[y * w + x] = rgb(20, 210, 255)
            }
        }
        for (y in (0.62f * h).toInt()..(0.80f * h).toInt()) {
            for (x in (0.76f * w).toInt()..(0.90f * w).toInt()) {
                pixels[y * w + x] = rgb(20, 210, 255)
            }
        }

        val hits = PortalDetector.detectPlayfieldPortals(pixels, w, h, BotConfig(), nowMs = 1000L)
        assertEquals(1, hits.size)
        val portal = hits.first()
        assertEquals(PortalSource.VISION_RING, portal.source)
        assertTrue(abs(portal.centerX - 0.38f) < 0.04f)
        assertTrue(abs(portal.centerY - 0.45f) < 0.04f)
    }

    @Test
    fun portalDetectorFindsMinimapPortalBlipsInsideRadar() {
        val w = 320
        val h = 180
        val pixels = IntArray(w * h) { rgb(6, 12, 24) }
        val cfg = BotConfig()

        // Draw a cyan portal blip inside top-right radar quadrant (u = 0.72, v = 0.28)
        val mmL = (cfg.minimapLeft * w).toInt()
        val mmR = (cfg.minimapRight * w).toInt()
        val mmT = (cfg.minimapTop * h).toInt()
        val mmB = (cfg.minimapBottom * h).toInt()
        val bx = mmL + ((mmR - mmL) * 0.72f).toInt()
        val by = mmT + ((mmB - mmT) * 0.28f).toInt()
        for (y in (by - 1)..(by + 1)) {
            for (x in (bx - 1)..(bx + 1)) {
                pixels[y * w + x] = rgb(40, 225, 255)
            }
        }

        val hits = PortalDetector.detectMinimapPortals(pixels, w, h, cfg, nowMs = 1000L)
        assertEquals(1, hits.size)
        val blip = hits.first()
        assertEquals(PortalSource.MINIMAP_MARKER, blip.source)
        assertNotNull(blip.minimapU)
        assertNotNull(blip.minimapV)
        assertTrue(abs((blip.minimapU ?: 0f) - 0.72f) < 0.12f)
        assertTrue(abs((blip.minimapV ?: 0f) - 0.28f) < 0.12f)
    }

    @Test
    fun ocrCueMatcherExtractsMapCodePortalLabelAndJumpPrompt() {
        assertEquals(
            "M-1",
            SpaceAcesScreenCueMatcher.extractCurrentMapName("M-1 : 36 / 73", 0.90f, 0.28f),
        )
        assertEquals(
            "Ace Gate",
            SpaceAcesScreenCueMatcher.extractCurrentMapName("ACE GATE • WAVE 3", 0.88f, 0.26f),
        )
        // Must ignore ammo labels or playfield lines outside minimap area
        assertNull(SpaceAcesScreenCueMatcher.extractCurrentMapName("LPC-11", 0.90f, 0.28f))
        assertNull(SpaceAcesScreenCueMatcher.extractCurrentMapName("M-1 : 36 / 73", 0.30f, 0.50f))

        assertEquals(
            "M-2",
            SpaceAcesScreenCueMatcher.matchPortalDestinationLabel("Portal -> M-2", 0.45f, 0.42f),
        )
        assertEquals(
            "X-3",
            SpaceAcesScreenCueMatcher.matchPortalDestinationLabel("Jump Gate X-3", 0.52f, 0.38f),
        )

        val jump = SpaceAcesScreenCueMatcher.extractJumpPrompt("JUMP M-2", 0.72f, 0.56f)
        assertNotNull(jump)
        assertEquals("M-2", jump?.second)
    }

    @Test
    fun portalFuseAttachesOcrDestinationToVisualRing() {
        val visual = listOf(
            PortalDetection(
                id = "ring-0",
                centerX = 0.44f,
                centerY = 0.46f,
                radiusNorm = 0.08f,
                confidence = 0.82f,
                source = PortalSource.VISION_RING,
                detectedAtMs = 1000L,
            )
        )
        val ocr = listOf(
            PortalDetection(
                id = "ocr-0",
                centerX = 0.45f,
                centerY = 0.38f,
                radiusNorm = 0.04f,
                confidence = 0.78f,
                source = PortalSource.OCR_CUE,
                destinationLabel = "M-2",
                detectedAtMs = 1000L,
            )
        )
        val fused = PortalDetector.fuse(visual, emptyList(), ocr, nowMs = 1000L)
        assertEquals(1, fused.size)
        assertEquals("M-2", fused.first().destinationLabel)
        assertEquals(PortalSource.VISION_RING, fused.first().source)
    }

    @Test
    fun botStateMachineNavigatesAndJumpsWhenTargetMapDiffers() {
        val sm = BotStateMachine()
        val cfg = BotConfig(
            portalDetectionEnabled = true,
            autoJumpToTargetMap = true,
            targetMapLabel = "M-2",
        )

        // 1. Portal visible in space away from ship -> fly toward portal
        val moveDecision = sm.decide(
            nowMs = 2000L,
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
            detectedPortals = listOf(
                PortalDetection(
                    id = "ring-0",
                    centerX = 0.28f,
                    centerY = 0.40f,
                    radiusNorm = 0.08f,
                    confidence = 0.85f,
                    source = PortalSource.VISION_RING,
                    destinationLabel = "M-2",
                    detectedAtMs = 2000L,
                )
            ),
            currentMapName = "M-1",
        ) as BotTickDecision.Act
        assertEquals(BotState.TRAVELING, moveDecision.nextState)
        assertEquals(BotActionKind.PORTAL_MOVE, moveDecision.kind)

        // 2. Jump prompt visible -> tap Jump button
        val jumpDecision = sm.decide(
            nowMs = 2500L,
            config = cfg,
            serviceConnected = true,
            isArmed = true,
            isGestureInFlight = false,
            lastDispatchMs = 2000L,
            ocrDetection = null,
            visualEnemy = null,
            collectibleTarget = null,
            screenWidthPx = 2400,
            screenHeightPx = 1080,
            jumpPrompt = JumpPromptDetection("JUMP", 0.72f, 0.56f, "M-2", detectedAtMs = 2500L),
            currentMapName = "M-1",
        ) as BotTickDecision.Act
        assertEquals(BotState.TRAVELING, jumpDecision.nextState)
        assertEquals(BotActionKind.PORTAL_JUMP, jumpDecision.kind)

        // 3. Once arrived on M-2 -> resume normal patrol/hunting instead of traveling
        val arrivedDecision = sm.decide(
            nowMs = 6000L,
            config = cfg,
            serviceConnected = true,
            isArmed = true,
            isGestureInFlight = false,
            lastDispatchMs = 2500L,
            ocrDetection = null,
            visualEnemy = null,
            collectibleTarget = null,
            screenWidthPx = 2400,
            screenHeightPx = 1080,
            currentMapName = "M-2",
        ) as BotTickDecision.Act
        assertEquals(BotState.PATROL, arrivedDecision.nextState)
    }
}
