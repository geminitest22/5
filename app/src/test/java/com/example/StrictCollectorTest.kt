package com.example

import com.example.bot.BonusBoxHit
import com.example.bot.BonusBoxKind
import com.example.bot.BotConfig
import com.example.bot.BoxCollectorBus
import com.example.bot.LearnedBoxRegistry
import com.example.collector.CollectorDecision
import com.example.collector.CollectorPhase
import com.example.collector.CrateStabilityTracker
import com.example.collector.StrictBoxDetector
import com.example.collector.StrictCollectorStateMachine
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs

class StrictCollectorTest {

    @After
    fun tearDown() {
        LearnedBoxRegistry.clearAll()
    }

    private fun loadRealScreenshot(): BufferedImage {
        val candidates = listOf(
            File("../public/assets/aistudio/Screenshot_2026-12-27-16-20-16-274_com.spaceaces.game-edit_22e38a31.jpg"),
            File("public/assets/aistudio/Screenshot_2026-12-27-16-20-16-274_com.spaceaces.game-edit_22e38a31.jpg"),
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Could not locate uploaded Space Aces reference screenshot in ${File(".").absolutePath}")
        return ImageIO.read(file)
    }

    private fun toArgb(img: BufferedImage): IntArray {
        val out = IntArray(img.width * img.height)
        img.getRGB(0, 0, img.width, img.height, out, 0, img.width)
        return out
    }

    private fun embedOnBackground(src: BufferedImage, bg: Color, patchW: Int, patchH: Int): Triple<IntArray, Int, Int> {
        val cw = 480
        val ch = 216
        val canvas = BufferedImage(cw, ch, BufferedImage.TYPE_INT_ARGB)
        val g = canvas.createGraphics()
        g.color = bg
        g.fillRect(0, 0, cw, ch)
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
        val dx = (cw * 0.30f).toInt()
        val dy = (ch * 0.28f).toInt()
        g.drawImage(src, dx, dy, patchW, patchH, null)
        g.dispose()
        return Triple(toArgb(canvas), cw, ch)
    }

    private fun baseConfig(): BotConfig = BoxCollectorBus.enforceBoxOnly(
        BotConfig.userSelectableInitial().copy(
            collectBonusEnabled = true,
            collectGiftEnabled = true,
            patrolEnabled = true,
            useCollectButton = true,
        )
    )

    @Test
    fun strictDetectorFindsAllFourRealSpritesInFullScreenshotWithZeroFalsePositives() {
        val img = loadRealScreenshot()
        val cfg = baseConfig()
        val hits = StrictBoxDetector.detectCandidates(
            pixels = toArgb(img),
            width = img.width,
            height = img.height,
            config = cfg,
            nowMs = 1_000L,
            ignoreHudExclusions = true,
        )

        println("STRICT FULL (${img.width}x${img.height}) hits=${hits.size}: " +
            hits.joinToString { "${it.kind}@(${"%.2f".format(it.centerX)},${"%.2f".format(it.centerY)},w=${"%.3f".format(it.widthNorm)},h=${"%.3f".format(it.heightNorm)},c=${"%.2f".format(it.confidence)})" })

        val gifts = hits.filter { it.kind == BonusBoxKind.GIFT_BOX }
        val bonuses = hits.filter { it.kind == BonusBoxKind.BLUE_BONUS }
        assertEquals("Expected exact 2 real Gift Boxes", 2, gifts.size)
        assertEquals("Expected exact 2 real Bonus Capsules", 2, bonuses.size)
        assertEquals("Expected zero false positives", 4, hits.size)

        assertTrue(gifts.any { abs(it.centerX - 0.38f) < 0.05f && abs(it.centerY - 0.44f) < 0.05f })
        assertTrue(gifts.any { abs(it.centerX - 0.59f) < 0.05f && abs(it.centerY - 0.87f) < 0.05f })
        assertTrue(bonuses.any { abs(it.centerX - 0.49f) < 0.05f && abs(it.centerY - 0.63f) < 0.05f })
        assertTrue(bonuses.any { abs(it.centerX - 0.27f) < 0.05f && abs(it.centerY - 0.79f) < 0.05f })
    }

    @Test
    fun strictDetectorIsBackgroundIndependentAcrossSpaceAndBrightNebula() {
        val img = loadRealScreenshot()
        val cfg = baseConfig()
        val backgrounds = listOf(
            "dark_brown_space" to Color(48, 24, 18),
            "bright_white_pink_nebula" to Color(242, 214, 212),
            "deep_black_void" to Color(6, 8, 12),
        )
        for ((name, bg) in backgrounds) {
            val (px, w, h) = embedOnBackground(img, bg, patchW = 132, patchH = 148)
            val hits = StrictBoxDetector.detectCandidates(px, w, h, cfg, nowMs = 2_000L)
            println("STRICT BG=$name hits=${hits.size}: " +
                hits.joinToString { "${it.kind}@(${"%.2f".format(it.centerX)},${"%.2f".format(it.centerY)})" })
            assertEquals("Expected 2 Gift Boxes on $name", 2, hits.count { it.kind == BonusBoxKind.GIFT_BOX })
            assertEquals("Expected 2 Bonus Capsules on $name", 2, hits.count { it.kind == BonusBoxKind.BLUE_BONUS })
            assertEquals("Expected 0 false positives on $name", 4, hits.size)
        }

        // Toggle filtering: Gift OFF must not misclassify gift cubes as bonus capsules
        val (px, w, h) = embedOnBackground(img, Color(48, 24, 18), 132, 148)
        val bonusOnly = StrictBoxDetector.detectCandidates(px, w, h, cfg.copy(collectGiftEnabled = false), nowMs = 2_100L)
        assertEquals(2, bonusOnly.size)
        assertTrue(bonusOnly.all { it.kind == BonusBoxKind.BLUE_BONUS })

        val giftOnly = StrictBoxDetector.detectCandidates(px, w, h, cfg.copy(collectBonusEnabled = false), nowMs = 2_200L)
        assertEquals(2, giftOnly.size)
        assertTrue(giftOnly.all { it.kind == BonusBoxKind.GIFT_BOX })
    }

    @Test
    fun strictDetectorRejectsNebulaAsteroidsStarsAndLoneRedOrBlueShapes() {
        val w = 320
        val h = 180
        val canvas = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        val g = canvas.createGraphics()
        // Dark brown space base
        g.color = Color(45, 24, 18)
        g.fillRect(0, 0, w, h)
        // Bright white/pink nebula cloud
        g.color = Color(245, 210, 210)
        g.fillOval(20, 40, 120, 90)
        // Dark asteroid chunks
        g.color = Color(62, 54, 48)
        g.fillOval(160, 45, 28, 22)
        g.fillOval(200, 90, 20, 18)
        // Bright tiny white stars
        g.color = Color.WHITE
        for (i in 0..20) g.fillRect(10 + i * 14, 12 + (i % 5) * 18, 2, 2)
        // Pure crimson blob WITHOUT blue body (must NOT match Gift Box)
        g.color = Color(185, 22, 28)
        g.fillRect(140, 100, 18, 18)
        // Low-saturation bluish-gray hull (ship-like, must NOT match Bonus or Gift)
        g.color = Color(110, 125, 145)
        g.fillRect(220, 50, 26, 20)
        g.dispose()

        val hits = StrictBoxDetector.detectCandidates(
            pixels = toArgb(canvas),
            width = w,
            height = h,
            config = baseConfig(),
            ignoreHudExclusions = true,
        )
        assertTrue("Expected zero false positives on synthetic noise, got $hits", hits.isEmpty())
    }

    @Test
    fun stabilityTrackerRequiresThreeConsecutiveFramesBeforeConfirming() {
        val tracker = CrateStabilityTracker(minConsecutiveFrames = 3, matchRadiusNorm = 0.085f, maxMissedFrames = 1)
        val hit = BonusBoxHit(0.40f, 0.45f, 0.05f, 0.06f, 0.85f, BonusBoxKind.BLUE_BONUS, 100L)

        // Frame 1 & 2: single/double flashes must be rejected
        assertTrue(tracker.update(listOf(hit.copy(detectedAtMs = 100L))).isEmpty())
        assertTrue(tracker.update(listOf(hit.copy(centerX = 0.408f, detectedAtMs = 200L))).isEmpty())

        // Frame 3: confirmed!
        val confirmed = tracker.update(listOf(hit.copy(centerX = 0.414f, detectedAtMs = 300L)))
        assertEquals(1, confirmed.size)
        assertEquals(BonusBoxKind.BLUE_BONUS, confirmed.first().kind)

        // 1 missed frame: not emitted immediately (fast disappear detection), but track stays warm
        assertTrue(tracker.update(emptyList()).isEmpty())
        // Re-appears on next frame -> immediately re-confirmed without restarting 3-frame warmup!
        assertEquals(1, tracker.update(listOf(hit.copy(centerX = 0.415f, detectedAtMs = 500L))).size)

        // 2 consecutive missed frames prune the track -> requires 3 fresh consecutive frames again
        assertTrue(tracker.update(emptyList()).isEmpty())
        assertTrue(tracker.update(emptyList()).isEmpty())
        assertTrue(tracker.update(listOf(hit.copy(detectedAtMs = 800L))).isEmpty())
        assertTrue(tracker.update(listOf(hit.copy(detectedAtMs = 900L))).isEmpty())
        assertEquals(1, tracker.update(listOf(hit.copy(detectedAtMs = 1_000L))).size)
    }

    @Test
    fun stateMachineLocksOneTargetIgnoresOthersAndVerifiesCollection() {
        val sm = StrictCollectorStateMachine(
            collectRadiusNorm = 0.12f,
            trackingMatchRadiusNorm = 0.22f,
            collectVerifyMinMs = 1_250L,
            collectDisappearConfirmMs = 480L,
            maxLockDurationMs = 6_500L,
            maxUnseenDurationMs = 1_500L,
            blindPatrolIdleDelayMs = 1_000L,
        )
        val cfg = baseConfig()

        val nearGift = BonusBoxHit(0.32f, 0.50f, 0.05f, 0.06f, 0.9f, BonusBoxKind.GIFT_BOX, 1_000L)
        val farBonus = BonusBoxHit(0.80f, 0.50f, 0.05f, 0.06f, 0.9f, BonusBoxKind.BLUE_BONUS, 1_000L)

        // State 1 -> 2: Locks ONLY closest crate (nearGift)
        val d1 = sm.tick(1_000L, listOf(farBonus, nearGift), cfg, true, true, false, 1280, 720)
        assertTrue(d1 is CollectorDecision.SteerJoystick)
        assertEquals(CollectorPhase.LOCKED_MOVING, sm.phase)
        assertEquals(BonusBoxKind.GIFT_BOX, sm.lockedTarget?.kind)

        // Even if a closer Bonus appears while locked on nearGift, DO NOT switch target!
        // Keep driftedGift at 0.36f (dist=0.14f > collectRadiusNorm=0.12f) to verify LOCKED_MOVING stays locked.
        val closerBonus = BonusBoxHit(0.49f, 0.50f, 0.05f, 0.06f, 0.95f, BonusBoxKind.BLUE_BONUS, 1_600L)
        val driftedGift = nearGift.copy(centerX = 0.36f, detectedAtMs = 1_600L)
        val d2 = sm.tick(1_600L, listOf(closerBonus, driftedGift), cfg, true, true, false, 1280, 720)
        assertEquals(CollectorPhase.LOCKED_MOVING, sm.phase)
        assertEquals(BonusBoxKind.GIFT_BOX, sm.lockedTarget?.kind)
        assertEquals(0.36f, sm.lockedTarget?.centerX ?: -1f, 0.001f)
        assertTrue(d2 is CollectorDecision.SteerJoystick)

        // Gift enters center collect radius -> State 3 COLLECTING_VERIFYING
        val centeredGift = nearGift.copy(centerX = 0.48f, centerY = 0.50f, detectedAtMs = 2_300L)
        val d3 = sm.tick(2_300L, listOf(centeredGift), cfg, true, true, false, 1280, 720)
        assertEquals(CollectorPhase.COLLECTING_VERIFYING, sm.phase)
        assertTrue(d3 is CollectorDecision.TapCollectButton)

        // Still visible at t=2_800 -> MUST stay locked!
        sm.tick(2_800L, listOf(centeredGift.copy(detectedAtMs = 2_800L)), cfg, true, true, false, 1280, 720)
        assertEquals(CollectorPhase.COLLECTING_VERIFYING, sm.phase)
        assertNotNull(sm.lockedTarget)

        // Disappears at t=3_200, verify elapsed < 1250ms -> still verifying
        sm.tick(3_200L, emptyList(), cfg, true, true, false, 1280, 720)
        assertEquals(CollectorPhase.COLLECTING_VERIFYING, sm.phase)
        assertEquals(0L, sm.collectedGiftCount)

        // At t=3_750 (elapsed 1450ms >= 1250ms & missing 550ms >= 480ms) -> confirmed collected & unlocked!
        sm.tick(3_750L, emptyList(), cfg, true, true, false, 1280, 720)
        assertEquals(CollectorPhase.IDLE_SEARCHING, sm.phase)
        assertNull(sm.lockedTarget)
        assertEquals(1L, sm.collectedGiftCount)
        assertEquals(0L, sm.collectedBonusCount)
    }

    @Test
    fun stateMachineAntiStuckUnlocksAndBlindPatrolsWithoutMinimap() {
        val sm = StrictCollectorStateMachine()
        val cfg = baseConfig()

        // Anti-stuck 1: max lock duration 6.5s
        val stuckBonus = BonusBoxHit(0.25f, 0.50f, 0.05f, 0.06f, 0.9f, BonusBoxKind.BLUE_BONUS, 1_000L)
        sm.tick(1_000L, listOf(stuckBonus), cfg, true, true, false, 1280, 720)
        assertEquals(CollectorPhase.LOCKED_MOVING, sm.phase)
        sm.tick(7_600L, listOf(stuckBonus.copy(detectedAtMs = 7_600L)), cfg, true, true, false, 1280, 720)
        assertEquals(CollectorPhase.IDLE_SEARCHING, sm.phase)
        assertNull(sm.lockedTarget)

        // Anti-stuck 2: unseen for >= 1.5s
        sm.tick(8_000L, listOf(stuckBonus.copy(detectedAtMs = 8_000L)), cfg, true, true, false, 1280, 720)
        assertEquals(CollectorPhase.LOCKED_MOVING, sm.phase)
        sm.tick(9_600L, emptyList(), cfg, true, true, false, 1280, 720)
        assertEquals(CollectorPhase.IDLE_SEARCHING, sm.phase)
        assertNull(sm.lockedTarget)

        // Blind joystick patrol when no crates visible past idle delay
        sm.reset()
        sm.tick(10_000L, emptyList(), cfg, true, true, false, 1280, 720)
        val patrol = sm.tick(11_200L, emptyList(), cfg, true, true, false, 1280, 720)
        assertTrue("Expected blind joystick patrol sweep", patrol is CollectorDecision.SteerJoystick && patrol.isBlindPatrol)
    }
}
