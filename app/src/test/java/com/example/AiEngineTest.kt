package com.example

import com.example.ai.AiConfig
import com.example.ai.AiPerformanceTier
import com.example.ai.DeviceAiProfiler
import com.example.ai.RadiationBorderTelemetry
import com.example.ai.RadiationGlowDetector
import com.example.ai.TacticalAiEngine
import com.example.bot.BotActionKind
import com.example.bot.BotConfig
import com.example.bot.BotState
import com.example.bot.BotStateMachine
import com.example.bot.BotTickDecision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiEngineTest {

    @Test
    fun profilerDetectsDimensity9500AndOtherTiersHonestly() {
        val d9500 = DeviceAiProfiler.classify(
            socManufacturer = "MediaTek",
            socModel = "MT6993",
            hardware = "mt6993",
            board = "dimensity",
            cpuCores = 8,
            totalRamGb = 12f,
            primaryAbi = "arm64-v8a",
            sdkInt = 36,
            hasArm64Neon = true,
            hasVulkan = true,
        )
        assertTrue(d9500.isDimensity9500Class)
        assertTrue(d9500.isMediaTekDimensity)
        assertEquals(AiPerformanceTier.FLAGSHIP_NPU, d9500.tier)
        assertEquals("D9500 • TURBO", d9500.compactBadge)
        assertTrue(d9500.hasRenderEffectBlur)

        val mid = DeviceAiProfiler.classify(
            socManufacturer = "Qualcomm",
            socModel = "SM7550",
            hardware = "qcom",
            board = "parrot",
            cpuCores = 8,
            totalRamGb = 8f,
            primaryAbi = "arm64-v8a",
            sdkInt = 34,
            hasArm64Neon = true,
            hasVulkan = true,
        )
        assertFalse(mid.isDimensity9500Class)
        assertEquals(AiPerformanceTier.BALANCED, mid.tier)

        val eco = DeviceAiProfiler.classify(
            socManufacturer = "Generic",
            socModel = "QuadCore",
            hardware = "generic",
            board = "board",
            cpuCores = 4,
            totalRamGb = 3f,
            primaryAbi = "armeabi-v7a",
            sdkInt = 28,
            hasArm64Neon = false,
            hasVulkan = false,
        )
        assertEquals(AiPerformanceTier.EFFICIENT, eco.tier)
        assertFalse(eco.hasRenderEffectBlur)
    }

    @Test
    fun radiationGlowDetectorFlagsCrimsonBorderAndExcludesHud() {
        val w = 200
        val h = 100
        val botCfg = BotConfig()
        val spaceDark = 0xFF040914.toInt()
        val crimsonGlow = 0xFFD9261C.toInt()

        // Left border glowing red -> danger + positive inward escapeVectorX
        val leftGlowPixels = IntArray(w * h) { spaceDark }
        val bandX = (w * 0.065f).toInt()
        for (y in 0 until h) {
            for (x in 0 until bandX) {
                leftGlowPixels[y * w + x] = crimsonGlow
            }
        }
        val leftRes = RadiationGlowDetector.analyze(leftGlowPixels, w, h, botCfg, nowMs = 1000L)
        assertTrue("Expected left border radiation danger", leftRes.isDanger)
        assertTrue("Expected inward positive escapeVectorX, got ${leftRes.escapeVectorX}", leftRes.escapeVectorX > 0.35f)

        // Red pixels only inside the bottom-right fire button & top-right minimap -> NOT radiation!
        val hudOnlyPixels = IntArray(w * h) { spaceDark }
        val fireX = (botCfg.fireButtonX * w).toInt()
        val fireY = (botCfg.fireButtonY * h).toInt()
        for (y in (fireY - 8).coerceAtLeast(0)..(fireY + 8).coerceAtMost(h - 1)) {
            for (x in (fireX - 8).coerceAtLeast(0)..(fireX + 8).coerceAtMost(w - 1)) {
                hudOnlyPixels[y * w + x] = crimsonGlow
            }
        }
        for (y in 0 until (botCfg.minimapBottom * h).toInt().coerceAtMost(h)) {
            for (x in (botCfg.minimapLeft * w).toInt().coerceAtLeast(0) until w) {
                hudOnlyPixels[y * w + x] = crimsonGlow
            }
        }
        val hudRes = RadiationGlowDetector.analyze(hudOnlyPixels, w, h, botCfg, nowMs = 1000L)
        assertFalse("HUD fire button / minimap red should not trigger radiation danger", hudRes.isDanger)
    }

    @Test
    fun tacticalAiPredictsFleeLaserTierAndSectorHeatmap() {
        val engine = TacticalAiEngine()
        val botCfg = BotConfig(fleeHpPercent = 35)
        val aiCfg = AiConfig()
        val hw = DeviceAiProfiler.classify(
            "MediaTek", "MT6993", "mt6993", "dimensity",
            8, 12f, "arm64-v8a", 36, true, true,
        )

        // Simulate rapid HP drop: 90% -> 72% over 1.2s (~15%/sec drain)
        engine.update(1000L, botCfg, aiCfg, hw, 90, 0L, "Blukaner", 1)
        val afterDrop = engine.update(2200L, botCfg, aiCfg, hw, 72, 0L, "Blukaner", 1)
        assertTrue(
            "Expected predictive flee HP above base 35, got ${afterDrop.predictedFleeHpPercent}",
            afterDrop.predictedFleeHpPercent >= 48,
        )

        // Track slow kill (24s) -> recommends slot 4 (QRB-101)
        engine.recordPatrolSector(3)
        engine.recordEngagementStart("Boss", ammoSlot = 1, nowMs = 10_000L)
        val afterKill = engine.update(
            nowMs = 34_000L,
            botConfig = botCfg,
            aiConfig = aiCfg,
            hardware = hw,
            playerHpPercent = 80,
            killRewardTimestampMs = 34_000L,
            activeNpcName = "Boss",
            activeAmmoSlot = 1,
        )
        assertEquals(1, afterKill.killsTracked)
        assertEquals(4, afterKill.recommendedAmmoSlot)
        assertEquals(3, afterKill.preferredWaypointIndex)

        // Radiation warning penalizes current sector
        engine.recordRadiationDetection(RadiationBorderTelemetry(overallRisk = 0.8f, isDanger = true))
        val afterRad = engine.update(
            nowMs = 35_000L,
            botConfig = botCfg,
            aiConfig = aiCfg,
            hardware = hw,
            playerHpPercent = 80,
            killRewardTimestampMs = 34_000L,
            activeNpcName = null,
            activeAmmoSlot = 1,
            radiation = RadiationBorderTelemetry(overallRisk = 0.8f, isDanger = true),
        )
        assertTrue(afterRad.radiationDangerActive)
    }

    @Test
    fun botStateMachineRespectsAiPredictiveFleeAndRadiationEscape() {
        val sm = BotStateMachine()
        val cfg = BotConfig(fleeHpPercent = 35, configSwitchEnabled = false, repairButtonEnabled = false)

        // AI raises effective flee HP to 52 -> player at 48% HP retreats immediately
        val fleeDecision = sm.decide(
            nowMs = 5000L,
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
            playerHpPercent = 48,
            aiSuggestedFleeHpPercent = 52,
        )
        assertTrue(fleeDecision is BotTickDecision.Act)
        assertEquals(BotState.FLEEING, (fleeDecision as BotTickDecision.Act).nextState)

        // Fresh state machine: AI visual radiation danger triggers inward joystick escape swipe
        sm.reset()
        val radDecision = sm.decide(
            nowMs = 5000L,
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
            playerHpPercent = 95,
            aiRadiationDanger = true,
            aiRadiationEscapeX = 0.9f,
            aiRadiationEscapeY = 0.0f,
        )
        assertTrue(radDecision is BotTickDecision.Act)
        val act = radDecision as BotTickDecision.Act
        assertEquals(BotActionKind.PATROL_JOYSTICK, act.kind)
        assertTrue("Expected joystick swipe right (inward), got ${act.endXNorm} vs ${act.xNorm}", (act.endXNorm ?: 0f) > act.xNorm)
    }
}
