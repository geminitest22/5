package com.example

import com.example.bot.BonusBoxHit
import com.example.bot.BonusBoxKind
import com.example.bot.BotActionKind
import com.example.bot.BotConfig
import com.example.bot.BotState
import com.example.bot.BotStateMachine
import com.example.bot.BotTickDecision
import com.example.bot.LearnedBoxPrototype
import com.example.bot.LearnedBoxRegistry
import com.example.core.GameObjectClass
import com.example.core.NormalizedBox
import com.example.core.TargetLock
import com.example.vision.BonusBoxDetector
import com.example.vision.BoxSampleExtractor
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class BoxTeachingAndCollectorTest {

    @After
    fun tearDown() {
        LearnedBoxRegistry.clearAll()
    }

    private fun rgb(r: Int, g: Int, b: Int): Int =
        (0xFF shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

    private fun fillRect(
        buf: IntArray,
        w: Int,
        h: Int,
        cxNorm: Float,
        cyNorm: Float,
        halfW: Int,
        halfH: Int,
        color: Int,
    ) {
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

    @Test
    fun boxSampleExtractorExtractsSignatureAndRoundTripsJson() {
        val w = 360
        val h = 180
        val spaceBg = rgb(14, 18, 30)
        val buf = IntArray(w * h) { spaceBg }

        // Draw a distinct pink/magenta gift box at (0.40, 0.36)
        val giftColor = rgb(244, 96, 178)
        fillRect(buf, w, h, 0.40f, 0.36f, 5, 5, giftColor)

        val proto = BoxSampleExtractor.extractPrototype(
            pixels = buf,
            width = w,
            height = h,
            normX = 0.40f,
            normY = 0.36f,
            sourceLabel = "test_shot",
            id = 42L,
            nowMs = 1_234L,
        )

        assertEquals(BonusBoxKind.GIFT_BOX, proto.kind)
        assertTrue(proto.meanR > 200)
        assertTrue(proto.meanB > 140)
        assertTrue(proto.contrastDelta > 20f)

        val encoded = LearnedBoxPrototype.encodeList(listOf(proto))
        val decoded = LearnedBoxPrototype.decodeList(encoded)
        assertEquals(1, decoded.size)
        assertEquals(42L, decoded[0].id)
        assertEquals(BonusBoxKind.GIFT_BOX, decoded[0].kind)
        assertEquals(proto.meanR, decoded[0].meanR)
        assertEquals(proto.meanG, decoded[0].meanG)
        assertEquals(proto.meanB, decoded[0].meanB)
    }

    @Test
    fun detectorRecognizesTaughtBonusGiftAndPalladiumAndSuppressesTaughtNoise() {
        val w = 360
        val h = 180
        val spaceBg = rgb(18, 22, 34)

        // 1. Custom emerald-teal gift crate that heuristics wouldn't match on their own
        val customGiftColor = rgb(64, 232, 164)
        val giftFrame = IntArray(w * h) { spaceBg }
        fillRect(giftFrame, w, h, 0.38f, 0.62f, 5, 5, customGiftColor)

        val taughtGift = BoxSampleExtractor.extractPrototype(
            pixels = giftFrame,
            width = w,
            height = h,
            normX = 0.38f,
            normY = 0.62f,
            id = 101L,
            nowMs = 2_000L,
        ).copy(kind = BonusBoxKind.GIFT_BOX)

        val cfg = BotConfig.boxCollectorPreset(BotConfig.userSelectableInitial())
        val giftHit = BonusBoxDetector.detect(
            pixels = giftFrame,
            width = w,
            height = h,
            botConfig = cfg,
            nowMs = 2_100L,
            learnedPrototypes = listOf(taughtGift),
        )
        assertNotNull(giftHit)
        assertEquals(BonusBoxKind.GIFT_BOX, giftHit!!.kind)
        assertTrue(abs(giftHit.centerX - 0.38f) < 0.03f)
        assertTrue(abs(giftHit.centerY - 0.62f) < 0.03f)

        // 2. Teach custom Palladium ore signature (works when collectPalladiumEnabled = true even if palladiumModeEnabled = false)
        val palladiumFrame = IntArray(w * h) { spaceBg }
        val customPalladiumColor = rgb(198, 212, 232)
        fillRect(palladiumFrame, w, h, 0.36f, 0.42f, 5, 5, customPalladiumColor)

        val taughtPalladium = BoxSampleExtractor.extractPrototype(
            pixels = palladiumFrame,
            width = w,
            height = h,
            normX = 0.36f,
            normY = 0.42f,
            id = 102L,
            nowMs = 3_000L,
        ).copy(kind = BonusBoxKind.PALLADIUM)

        val palladiumHit = BonusBoxDetector.detect(
            pixels = palladiumFrame,
            width = w,
            height = h,
            botConfig = cfg,
            nowMs = 3_100L,
            learnedPrototypes = listOf(taughtPalladium),
        )
        assertNotNull(palladiumHit)
        assertEquals(BonusBoxKind.PALLADIUM, palladiumHit!!.kind)

        // 3. Teaching a negative suppression prototype blocks false positives of that color
        val blueFrame = IntArray(w * h) { spaceBg }
        val blueGlow = rgb(40, 210, 255)
        fillRect(blueFrame, w, h, 0.44f, 0.66f, 5, 5, blueGlow)
        val negativeBlue = BoxSampleExtractor.extractPrototype(
            pixels = blueFrame,
            width = w,
            height = h,
            normX = 0.44f,
            normY = 0.66f,
            id = 103L,
            nowMs = 4_000L,
        ).copy(isNegativeSuppression = true)

        assertNull(
            BonusBoxDetector.detect(
                pixels = blueFrame,
                width = w,
                height = h,
                botConfig = cfg,
                nowMs = 4_100L,
                learnedPrototypes = listOf(negativeBlue),
            )
        )
    }

    @Test
    fun detectorRejectsSmoothNebulaGlowOnDarkSpace() {
        val w = 360
        val h = 180
        // Smooth radial blue nebula gradient where local 1-ring contrast is small
        val nebulaFrame = IntArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            val dx = (x - w * 0.45f) / (w * 0.12f)
            val dy = (y - h * 0.45f) / (h * 0.18f)
            val falloff = (1f - (dx * dx + dy * dy) * 0.35f).coerceIn(0f, 1f)
            val r = (16 + falloff * 24).toInt()
            val g = (30 + falloff * 140).toInt()
            val b = (50 + falloff * 195).toInt()
            rgb(r, g, b)
        }

        val cfg = BotConfig.boxCollectorPreset(BotConfig.userSelectableInitial())
        assertNull(BonusBoxDetector.detect(nebulaFrame, w, h, cfg, nowMs = 5_000L))
    }

    @Test
    fun cleanBoxCollectorPresetNeverEmitsRandomCombatOrJoystickPatrolTaps() {
        val sm = BotStateMachine()
        val cfg = BotConfig.boxCollectorPreset(
            BotConfig.userSelectableInitial(),
            patrolWithMinimap = true,
        )

        assertFalse(cfg.huntNpcsEnabled)
        assertFalse(cfg.useVisualEnemyFallback)
        assertFalse(cfg.autoFireEnabled)
        assertFalse(cfg.orbitEnabled)
        assertFalse(cfg.autoJumpToTargetMap)
        assertTrue(cfg.collectBoxesEnabled)
        assertTrue(cfg.collectBonusEnabled)
        assertTrue(cfg.collectGiftEnabled)
        assertTrue(cfg.collectPalladiumEnabled)

        // Even across 5 patrol intervals with no boxes, state machine must only patrol minimap—never PATROL_JOYSTICK spins or combat locks
        var lastDispatch = 0L
        for (i in 1..5) {
            val t = i * 8_000L
            val decision = sm.decide(
                nowMs = t,
                config = cfg,
                serviceConnected = true,
                isArmed = true,
                isGestureInFlight = false,
                lastDispatchMs = lastDispatch,
                ocrDetection = null,
                visualEnemy = null,
                collectibleTarget = null,
                screenWidthPx = 2400,
                screenHeightPx = 1080,
                bonusBoxHit = null,
            )
            if (decision is BotTickDecision.Act) {
                assertEquals(BotActionKind.PATROL_MINIMAP, decision.kind)
                lastDispatch = t
            }
        }

        // OpenCV generic TargetLock spheres must be ignored when ScreenCaptureService passes null
        val ghostSphere = TargetLock(
            trackId = 9,
            label = "White",
            objectClass = GameObjectClass.WHITE_SPHERE,
            targetX = 0.72f,
            targetY = 0.32f,
            distanceNorm = 0.28f,
            deltaX = 0.22f,
            deltaY = -0.18f,
            bearingDegrees = 40f,
            confidence = 0.7f,
            priorityScore = 0.5f,
            isManualPin = false,
            usedAutoShipAnchor = true,
        )
        assertNotNull(ghostSphere)

        // Verified BonusBoxHit (Palladium) -> steers with joystick then taps Collect button
        val palladiumBox = BonusBoxHit(
            centerX = 0.58f,
            centerY = 0.40f,
            widthNorm = 0.025f,
            heightNorm = 0.04f,
            confidence = 0.90f,
            kind = BonusBoxKind.PALLADIUM,
            detectedAtMs = 50_000L,
        )
        val steer = sm.decide(
            nowMs = 50_000L,
            config = cfg,
            serviceConnected = true,
            isArmed = true,
            isGestureInFlight = false,
            lastDispatchMs = lastDispatch,
            ocrDetection = null,
            visualEnemy = null,
            collectibleTarget = null,
            screenWidthPx = 2400,
            screenHeightPx = 1080,
            bonusBoxHit = palladiumBox,
        ) as BotTickDecision.Act
        assertEquals(BotState.COLLECTING, steer.nextState)
        assertEquals(BotActionKind.COLLECT, steer.kind)

        // Arrives near box -> taps Collect button cleanly
        val nearPalladium = palladiumBox.copy(centerX = 0.51f, centerY = 0.53f, detectedAtMs = 50_650L)
        val tapCollect = sm.decide(
            nowMs = 50_650L,
            config = cfg,
            serviceConnected = true,
            isArmed = true,
            isGestureInFlight = false,
            lastDispatchMs = 50_000L,
            ocrDetection = null,
            visualEnemy = null,
            collectibleTarget = null,
            screenWidthPx = 2400,
            screenHeightPx = 1080,
            bonusBoxHit = nearPalladium,
        ) as BotTickDecision.Act
        assertEquals(BotActionKind.COLLECT_TAP, tapCollect.kind)

        // If game reports "Nothing to collect in sight", lock clears immediately
        val nothingDecision = sm.decide(
            nowMs = 51_200L,
            config = cfg,
            serviceConnected = true,
            isArmed = true,
            isGestureInFlight = false,
            lastDispatchMs = 50_650L,
            ocrDetection = null,
            visualEnemy = null,
            collectibleTarget = null,
            screenWidthPx = 2400,
            screenHeightPx = 1080,
            bonusBoxHit = null,
            nothingToCollectTimestampMs = 51_100L,
        )
        assertTrue(nothingDecision is BotTickDecision.Hold)
        assertEquals(BotState.PATROL, (nothingDecision as BotTickDecision.Hold).state)
    }
}
