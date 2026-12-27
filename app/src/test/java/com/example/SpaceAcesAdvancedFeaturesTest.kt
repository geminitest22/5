package com.example

import com.example.bot.BotActionKind
import com.example.bot.BotConfig
import com.example.bot.BotState
import com.example.bot.BotStateMachine
import com.example.bot.BotSteeringHelper
import com.example.bot.BotTickDecision
import com.example.bot.EarningsTracker
import com.example.bot.LearnedPortalRoute
import com.example.bot.QuestQuotaTracker
import com.example.bot.QuestQuotaType
import com.example.bot.SpaceAcesMapNavigator
import com.example.bot.VisualEnemyHit
import com.example.core.NormalizedBox
import com.example.ocr.NpcOcrDetection
import com.example.ocr.RespawnPromptDetection
import com.example.ocr.RewardKind
import com.example.ocr.SpaceAcesScreenCueMatcher
import com.example.vision.BonusBoxDetector
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SpaceAcesAdvancedFeaturesTest {

    @After
    fun cleanup() {
        SpaceAcesMapNavigator.clearLearnedRoutes()
    }

    private fun rgb(r: Int, g: Int, b: Int): Int =
        (0xFF shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

    private fun sampleOcr(
        name: String,
        cx: Float = 0.56f,
        cy: Float = 0.50f,
    ) = NpcOcrDetection(
        matchedTargetName = name,
        recognizedText = name,
        box = NormalizedBox(cx - 0.05f, cy - 0.02f, cx + 0.05f, cy + 0.02f),
        centerX = cx,
        centerY = cy,
        editDistance = 0,
        confidenceScore = 1.0f,
        isPrimaryTarget = true,
        detectedAtMs = 1_000L,
    )

    @Test
    fun bossKitingMaintainsStandoffDistanceOnHeavyBosses() {
        val cfg = BotConfig.userSelectableInitial().copy(
            huntNpcsEnabled = true,
            autoFireEnabled = true,
            orbitEnabled = true,
            bossKitingEnabled = true,
        )

        // Boss right next to ship at (0.58, 0.51) -> d=0.08 (< 0.18), must push outward (endX < startX)
        val tooCloseAct = BotSteeringHelper.buildBossKitingAction(
            enemyX = 0.58f,
            enemyY = 0.51f,
            npcDisplayLabel = "Elite Dreadnex",
            activeNpcOrNull = "Elite Dreadnex",
            radiusScale = 0.85f,
            config = cfg,
            screenWidthPx = 2400f,
            screenHeightPx = 1080f,
            marginX = 40f,
            marginY = 24f,
            nowMs = 1_000L,
        )
        assertEquals(BotState.ATTACKING, tooCloseAct.nextState)
        assertEquals(BotActionKind.ORBIT_DRAG, tooCloseAct.kind)
        assertTrue(tooCloseAct.reason.contains("Boss Kiting"))
        assertTrue(tooCloseAct.reason.contains("Uzaklaş"))
        assertTrue(tooCloseAct.endXNorm!! < tooCloseAct.xNorm)

        // Boss at optimal range d=0.24 -> orbits tangentially (Sabit Menzil)
        val optimalAct = BotSteeringHelper.buildBossKitingAction(
            enemyX = 0.74f,
            enemyY = 0.51f,
            npcDisplayLabel = "Sirelon",
            activeNpcOrNull = "Sirelon",
            radiusScale = 0.85f,
            config = cfg,
            screenWidthPx = 2400f,
            screenHeightPx = 1080f,
            marginX = 40f,
            marginY = 24f,
            nowMs = 2_000L,
        )
        assertTrue(optimalAct.reason.contains("Sabit Menzil"))

        // State machine engages Elite Dreadnex and emits Boss Kiting orbit after fire
        val sm = BotStateMachine()
        val lock = sm.decide(
            nowMs = 1_000L,
            config = cfg,
            serviceConnected = true,
            isArmed = true,
            isGestureInFlight = false,
            lastDispatchMs = 0L,
            ocrDetection = sampleOcr("Elite Dreadnex", cx = 0.57f, cy = 0.51f),
            visualEnemy = null,
            collectibleTarget = null,
            screenWidthPx = 2400,
            screenHeightPx = 1080,
        ) as BotTickDecision.Act
        assertEquals(BotActionKind.OCR_LOCK, lock.kind)

        val fire = sm.decide(
            nowMs = 1_400L,
            config = cfg,
            serviceConnected = true,
            isArmed = true,
            isGestureInFlight = false,
            lastDispatchMs = 1_000L,
            ocrDetection = sampleOcr("Elite Dreadnex", cx = 0.57f, cy = 0.51f),
            visualEnemy = null,
            collectibleTarget = null,
            screenWidthPx = 2400,
            screenHeightPx = 1080,
        ) as BotTickDecision.Act
        assertEquals(BotActionKind.FIRE_BUTTON, fire.kind)

        val kite = sm.decide(
            nowMs = 1_900L,
            config = cfg,
            serviceConnected = true,
            isArmed = true,
            isGestureInFlight = false,
            lastDispatchMs = 1_400L,
            ocrDetection = sampleOcr("Elite Dreadnex", cx = 0.57f, cy = 0.51f),
            visualEnemy = null,
            collectibleTarget = null,
            screenWidthPx = 2400,
            screenHeightPx = 1080,
        ) as BotTickDecision.Act
        assertEquals(BotActionKind.ORBIT_DRAG, kite.kind)
        assertTrue(kite.reason.contains("Boss Kiting"))
    }

    @Test
    fun learnedPortalMemoryPersistsJsonAndOverridesDefaultCoordinates() {
        SpaceAcesMapNavigator.clearLearnedRoutes()
        val updated = SpaceAcesMapNavigator.recordLearnedPortal(
            fromMap = "M-1",
            toMap = "M-2",
            minimapU = 0.77f,
            minimapV = 0.31f,
            nowMs = 10_000L,
        )
        assertNotNull(updated)
        assertEquals(1, updated!!.size)

        val encoded = LearnedPortalRoute.encodeList(updated)
        val decoded = LearnedPortalRoute.decodeList(encoded)
        assertEquals(1, decoded.size)
        assertEquals("M-1", decoded[0].fromMap)
        assertEquals("M-2", decoded[0].toMap)
        assertEquals(0.77f, decoded[0].minimapU, 0.01f)
        assertEquals(0.31f, decoded[0].minimapV, 0.01f)

        SpaceAcesMapNavigator.setLearnedRoutes(decoded)
        val plan = SpaceAcesMapNavigator.computeRoute("M-1", "M-2")
        assertTrue(plan.usedLearnedRoute)
        assertEquals(0.77f, plan.expectedMinimapU!!, 0.01f)
        assertEquals(0.31f, plan.expectedMinimapV!!, 0.01f)
        assertTrue(plan.summary.contains("★"))
    }

    @Test
    fun earningsTrackerParsesSpaceAcesRewardsDeduplicatesBannersAndResets() {
        val xpEv = SpaceAcesScreenCueMatcher.parseRewardEvent("You have received 440 XP", 0.20f, 0.14f, 1_000L)
        val crEv = SpaceAcesScreenCueMatcher.parseRewardEvent("You have received 400 credits", 0.20f, 0.18f, 1_000L)
        val dkEv = SpaceAcesScreenCueMatcher.parseRewardEvent("You have received 100 darkonit", 0.20f, 0.22f, 1_000L)
        val shEv = SpaceAcesScreenCueMatcher.parseRewardEvent("You have received 1 Ace Gateway Shard", 0.20f, 0.26f, 1_000L)
        val palEv = SpaceAcesScreenCueMatcher.parseRewardEvent("You have received 15 palladium", 0.20f, 0.30f, 1_000L)

        assertEquals(RewardKind.XP, xpEv?.kind)
        assertEquals(440L, xpEv?.amount)
        assertEquals(RewardKind.CREDITS, crEv?.kind)
        assertEquals(400L, crEv?.amount)
        assertEquals(RewardKind.DARKONIT, dkEv?.kind)
        assertEquals(100L, dkEv?.amount)
        assertEquals(RewardKind.SHARDS, shEv?.kind)
        assertEquals(1L, shEv?.amount)
        assertEquals(RewardKind.PALLADIUM, palEv?.kind)
        assertEquals(15L, palEv?.amount)

        val tracker = EarningsTracker(dedupWindowMs = 5_000L)
        val events = listOfNotNull(xpEv, crEv, dkEv, shEv, palEv)
        val snap1 = tracker.ingest(
            rewards = events,
            killRewardTimestampMs = 1_000L,
            boxRewardTimestampMs = 1_000L,
            nowMs = 31_000L,
        )
        assertEquals(440L, snap1.xpTotal)
        assertEquals(400L, snap1.creditsTotal)
        assertEquals(100L, snap1.darkonitTotal)
        assertEquals(1L, snap1.shardsTotal)
        assertEquals(15L, snap1.palladiumTotal)
        assertEquals(1L, snap1.killsCount)
        assertEquals(1L, snap1.boxesCount)
        assertTrue(snap1.xpPerHour > 0L)

        // Same fading banner within 5s window -> deduplicated!
        val snapDup = tracker.ingest(
            rewards = events,
            killRewardTimestampMs = 1_000L,
            boxRewardTimestampMs = 1_000L,
            nowMs = 33_000L,
        )
        assertEquals(440L, snapDup.xpTotal)
        assertEquals(1L, snapDup.killsCount)

        // Reset clears totals
        val cleared = tracker.reset(nowMs = 40_000L)
        assertEquals(0L, cleared.xpTotal)
        assertEquals(0L, cleared.killsCount)
    }

    @Test
    fun questQuotaTrackerTriggersNextMapOnceTargetReached() {
        val tracker = QuestQuotaTracker()
        val cfg = BotConfig.userSelectableInitial().copy(
            questQuotaEnabled = true,
            questQuotaType = QuestQuotaType.NPC_KILLS,
            questQuotaTargetValue = 3,
            questQuotaNextMap = "M-3",
        )
        val earningsTracker = EarningsTracker()
        val t0 = earningsTracker.reset(nowMs = 1_000L)

        val eval0 = tracker.evaluate(1_000L, cfg, t0)
        assertNull(eval0.triggeredNextMap)
        assertEquals(0f, eval0.ratio, 0.01f)

        val xpEv = SpaceAcesScreenCueMatcher.parseRewardEvent("You have received 440 XP", 0.2f, 0.14f, 2_000L)!!
        earningsTracker.ingest(listOf(xpEv), killRewardTimestampMs = 2_000L, nowMs = 2_000L)
        earningsTracker.ingest(listOf(xpEv), killRewardTimestampMs = 8_500L, nowMs = 8_500L)
        val t3 = earningsTracker.ingest(listOf(xpEv), killRewardTimestampMs = 15_000L, nowMs = 15_000L)
        assertEquals(3L, t3.killsCount)

        val evalDone = tracker.evaluate(15_000L, cfg, t3)
        assertEquals("M-3", evalDone.triggeredNextMap)
        assertEquals(1f, evalDone.ratio, 0.01f)

        // Second evaluation does not re-fire for same signature
        val evalSecond = tracker.evaluate(16_000L, cfg, t3)
        assertNull(evalSecond.triggeredNextMap)
    }

    @Test
    fun palladiumModeDetectsOreGlintsAndFleesOnCloseThreat() {
        val palCfg = BotConfig.palladiumPreset(BotConfig.userSelectableInitial())
        assertTrue(palCfg.palladiumModeEnabled)
        assertEquals("B-4", palCfg.targetMapLabel)
        assertFalse(palCfg.huntNpcsEnabled)

        val w = 360
        val h = 180
        val spaceBg = rgb(14, 18, 28)
        val buf = IntArray(w * h) { spaceBg }
        val palGlint = rgb(172, 196, 212) // silver-cyan palladium ore glint
        val cx = (0.42f * w).toInt()
        val cy = (0.60f * h).toInt()
        for (y in (cy - 4)..(cy + 4)) {
            for (x in (cx - 4)..(cx + 4)) {
                buf[y * w + x] = palGlint
            }
        }
        // Without palladiumModeEnabled, muted silver-cyan glint is not treated as bright bonus box
        val offCfg = BotConfig.userSelectableInitial().copy(collectBoxesEnabled = true, palladiumModeEnabled = false)
        assertNull(BonusBoxDetector.detect(buf, w, h, offCfg, nowMs = 1_000L))
        // With palladiumModeEnabled, ore glint is picked up
        val onHit = BonusBoxDetector.detect(buf, w, h, palCfg.copy(autoJumpToTargetMap = false), nowMs = 1_000L)
        assertNotNull(onHit)

        // Close enemy while harvesting triggers defensive FLEEING escape
        val sm = BotStateMachine()
        val livePalCfg = palCfg.copy(autoJumpToTargetMap = false, configSwitchEnabled = false, repairButtonEnabled = false)
        val closeEnemy = VisualEnemyHit(
            centerX = 0.62f,
            centerY = 0.51f,
            widthNorm = 0.06f,
            heightNorm = 0.02f,
            confidence = 0.90f,
            detectedAtMs = 3_000L,
            isNameplate = true,
        )
        val fleeAct = sm.decide(
            nowMs = 3_000L,
            config = livePalCfg,
            serviceConnected = true,
            isArmed = true,
            isGestureInFlight = false,
            lastDispatchMs = 0L,
            ocrDetection = null,
            visualEnemy = closeEnemy,
            collectibleTarget = null,
            screenWidthPx = 2400,
            screenHeightPx = 1080,
            playerHpPercent = 90,
        ) as BotTickDecision.Act
        assertEquals(BotState.FLEEING, fleeAct.nextState)
        assertEquals(BotActionKind.FLEE_MINIMAP, fleeAct.kind)
    }

    @Test
    fun reconnectRecoveryReturnsToSavedFarmMapAndNudgesWhenAfkStalled() {
        assertTrue(SpaceAcesScreenCueMatcher.isDisconnectPromptLine("Connection lost - Reconnect", 0.50f, 0.52f))
        assertTrue(SpaceAcesScreenCueMatcher.isRespawnPromptLine("Bağlantı koptu - Yeniden bağlan", 0.50f, 0.52f))

        val sm = BotStateMachine()
        val cfg = BotConfig.userSelectableInitial().copy(
            huntNpcsEnabled = true,
            patrolEnabled = false,
            reconnectRecoveryEnabled = true,
            portalDetectionEnabled = true,
            autoJumpToTargetMap = false,
            repairResumeHpPercent = 85,
        )

        // 1. Bot is farming on M-3 -> records lastKnownFarmMap = "M-3"
        val idleOnM3 = sm.decide(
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
            playerHpPercent = 100,
            currentMapName = "M-3",
        ) as BotTickDecision.Hold
        assertEquals(BotState.IDLE, idleOnM3.state)
        assertEquals("M-3", sm.savedReturnMapSnapshot())

        // 2. Disconnect modal appears -> taps Reconnect
        val reconnectTap = sm.decide(
            nowMs = 2_500L,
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
            respawnPrompt = RespawnPromptDetection(
                matchedText = "Reconnect",
                centerX = 0.50f,
                centerY = 0.58f,
                isDisconnectModal = true,
                detectedAtMs = 2_500L,
            ),
            currentMapName = "M-1",
        ) as BotTickDecision.Act
        assertEquals(BotState.RESPAWNING, reconnectTap.nextState)
        assertEquals(BotActionKind.RESPAWN_TAP, reconnectTap.kind)
        assertTrue(reconnectTap.reason.contains("Reconnect"))

        // 3. After reconnect back on home base M-1 -> automatically flies via portals back to M-3!
        val returnTravel = sm.decide(
            nowMs = 6_000L,
            config = cfg,
            serviceConnected = true,
            isArmed = true,
            isGestureInFlight = false,
            lastDispatchMs = 2_500L,
            ocrDetection = null,
            visualEnemy = null,
            collectibleTarget = null,
            screenWidthPx = 2400,
            screenHeightPx = 1080,
            playerHpPercent = 100,
            currentMapName = "M-1",
        ) as BotTickDecision.Act
        assertEquals(BotState.TRAVELING, returnTravel.nextState)
        assertEquals(BotActionKind.PORTAL_MOVE, returnTravel.kind)
        assertTrue(returnTravel.reason.contains("Dönüş"))
        assertTrue(returnTravel.reason.contains("M-3"))

        // 4. Arrives on M-3 -> clears return target and later if stalled 45s emits AFK_STALL_NUDGE
        val arrived = sm.decide(
            nowMs = 10_000L,
            config = cfg,
            serviceConnected = true,
            isArmed = true,
            isGestureInFlight = false,
            lastDispatchMs = 6_000L,
            ocrDetection = null,
            visualEnemy = null,
            collectibleTarget = null,
            screenWidthPx = 2400,
            screenHeightPx = 1080,
            playerHpPercent = 100,
            currentMapName = "M-3",
        ) as BotTickDecision.Hold
        assertEquals(BotState.IDLE, arrived.state)

        val nudge = sm.decide(
            nowMs = 56_000L,
            config = cfg,
            serviceConnected = true,
            isArmed = true,
            isGestureInFlight = false,
            lastDispatchMs = 10_000L,
            ocrDetection = null,
            visualEnemy = null,
            collectibleTarget = null,
            screenWidthPx = 2400,
            screenHeightPx = 1080,
            playerHpPercent = 100,
            currentMapName = "M-3",
        ) as BotTickDecision.Act
        assertEquals(BotState.PATROL, nudge.nextState)
        assertEquals(BotActionKind.PATROL_JOYSTICK, nudge.kind)
        assertEquals("AFK_STALL_NUDGE", nudge.command.targetLabel)
    }

    @Test
    fun workRestCycleRetreatsToSafeSpotAndResumesAfterBreak() {
        val sm = BotStateMachine()
        val cfg = BotConfig.userSelectableInitial().copy(
            huntNpcsEnabled = true,
            workRestCycleEnabled = true,
            workMinutes = 1,
            restMinutes = 1,
        )

        // Start working at t=1_000
        val workStart = sm.decide(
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
        ) as BotTickDecision.Hold
        assertEquals(BotState.IDLE, workStart.state)

        // Work elapsed (61s) -> retreats to safe minimap corner & enters PAUSED rest state
        val retreat = sm.decide(
            nowMs = 62_000L,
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
        ) as BotTickDecision.Act
        assertEquals(BotState.PAUSED, retreat.nextState)
        assertEquals(BotActionKind.FLEE_MINIMAP, retreat.kind)
        assertEquals("WORK_REST_SAFE", retreat.command.targetLabel)

        // Holding mid-break
        val restingHold = sm.decide(
            nowMs = 90_000L,
            config = cfg,
            serviceConnected = true,
            isArmed = true,
            isGestureInFlight = false,
            lastDispatchMs = 62_000L,
            ocrDetection = sampleOcr("Blukaner"),
            visualEnemy = null,
            collectibleTarget = null,
            screenWidthPx = 2400,
            screenHeightPx = 1080,
        ) as BotTickDecision.Hold
        assertEquals(BotState.PAUSED, restingHold.state)
        assertTrue(restingHold.reason.contains("Dinlenme Molası"))

        // After 1 minute rest (t=123_000) -> resumes normal NPC hunting!
        val resumed = sm.decide(
            nowMs = 123_000L,
            config = cfg,
            serviceConnected = true,
            isArmed = true,
            isGestureInFlight = false,
            lastDispatchMs = 62_000L,
            ocrDetection = sampleOcr("Blukaner"),
            visualEnemy = null,
            collectibleTarget = null,
            screenWidthPx = 2400,
            screenHeightPx = 1080,
        ) as BotTickDecision.Act
        assertEquals(BotState.LOCKING, resumed.nextState)
        assertEquals(BotActionKind.OCR_LOCK, resumed.kind)
    }
}
