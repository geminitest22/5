package com.example

import com.example.bot.BotActionKind
import com.example.bot.BotConfig
import com.example.bot.BotState
import com.example.bot.BotStateMachine
import com.example.bot.BotTickDecision
import com.example.bot.VisualEnemyHit
import com.example.core.GameObjectClass
import com.example.core.NormalizedBox
import com.example.core.TargetLock
import com.example.ocr.NpcOcrDetection
import com.example.vision.RedBarEnemyDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BotEngineTest {

    private fun sampleOcr(name: String = "Scout") = NpcOcrDetection(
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

    private fun sampleCollectible() = TargetLock(
        trackId = 7,
        label = "Sphere #7",
        objectClass = GameObjectClass.WHITE_SPHERE,
        targetX = 0.35f,
        targetY = 0.40f,
        distanceNorm = 0.15f,
        deltaX = -0.15f,
        deltaY = -0.10f,
        bearingDegrees = -30f,
        confidence = 0.85f,
        priorityScore = 0.90f,
        isManualPin = false,
        usedAutoShipAnchor = false,
    )

    @Test
    fun prioritizesOcrLockThenFireButtonWhenAutoFireEnabled() {
        val sm = BotStateMachine()
        val cfg = BotConfig(autoFireEnabled = true, yOffsetPx = -45, minTapCooldownMs = 300, attackReTapMs = 600)

        val lockDecision = sm.decide(
            nowMs = 1_000L,
            config = cfg,
            serviceConnected = true,
            isArmed = true,
            isGestureInFlight = false,
            lastDispatchMs = 0L,
            ocrDetection = sampleOcr("Valkyrie"),
            visualEnemy = VisualEnemyHit(0.6f, 0.6f, 0.08f, 0.02f, 0.9f, 1_000L),
            collectibleTarget = sampleCollectible(),
            screenWidthPx = 2400,
            screenHeightPx = 1080,
        )
        assertTrue(lockDecision is BotTickDecision.Act)
        val lockAct = lockDecision as BotTickDecision.Act
        assertEquals(BotState.LOCKING, lockAct.nextState)
        assertEquals(BotActionKind.OCR_LOCK, lockAct.kind)
        assertEquals(1200f, lockAct.command.startX, 1f)
        assertEquals(1080f * 0.47f - 45f, lockAct.command.startY, 1f)

        val fireDecision = sm.decide(
            nowMs = 1_700L,
            config = cfg,
            serviceConnected = true,
            isArmed = true,
            isGestureInFlight = false,
            lastDispatchMs = 1_000L,
            ocrDetection = sampleOcr("Valkyrie"),
            visualEnemy = null,
            collectibleTarget = null,
            screenWidthPx = 2400,
            screenHeightPx = 1080,
        )
        assertTrue(fireDecision is BotTickDecision.Act)
        val fireAct = fireDecision as BotTickDecision.Act
        assertEquals(BotState.ATTACKING, fireAct.nextState)
        assertEquals(BotActionKind.FIRE_BUTTON, fireAct.kind)
        assertEquals(2400f * cfg.fireButtonX, fireAct.command.startX, 2f)
        assertEquals(1080f * cfg.fireButtonY, fireAct.command.startY, 2f)
    }

    @Test
    fun fallsBackToVisualRedBarThenCollectibleThenMinimapPatrol() {
        val sm = BotStateMachine()
        val cfg = BotConfig(
            patrolEnabled = true,
            patrolIntervalMs = 1500,
            noTargetPatrolDelayMs = 500,
            minimapLeft = 0.80f,
            minimapTop = 0.70f,
            minimapRight = 0.96f,
            minimapBottom = 0.92f,
        )

        val redBar = sm.decide(
            nowMs = 1_000L,
            config = cfg,
            serviceConnected = true,
            isArmed = true,
            isGestureInFlight = false,
            lastDispatchMs = 0L,
            ocrDetection = null,
            visualEnemy = VisualEnemyHit(0.55f, 0.42f, 0.08f, 0.02f, 0.85f, 1_000L),
            collectibleTarget = sampleCollectible(),
            screenWidthPx = 2400,
            screenHeightPx = 1080,
        )
        assertEquals(BotActionKind.VISUAL_LOCK, (redBar as BotTickDecision.Act).kind)

        val immediateFire = sm.decide(
            nowMs = 1_400L,
            config = cfg,
            serviceConnected = true,
            isArmed = true,
            isGestureInFlight = false,
            lastDispatchMs = 1_000L,
            ocrDetection = null,
            visualEnemy = null,
            collectibleTarget = sampleCollectible(),
            screenWidthPx = 2400,
            screenHeightPx = 1080,
        )
        assertEquals(BotActionKind.FIRE_BUTTON, (immediateFire as BotTickDecision.Act).kind)

        val collect = sm.decide(
            nowMs = 2_000L,
            config = cfg,
            serviceConnected = true,
            isArmed = true,
            isGestureInFlight = false,
            lastDispatchMs = 1_400L,
            ocrDetection = null,
            visualEnemy = null,
            collectibleTarget = sampleCollectible(),
            screenWidthPx = 2400,
            screenHeightPx = 1080,
        )
        assertEquals(BotActionKind.COLLECT, (collect as BotTickDecision.Act).kind)

        val patrol = sm.decide(
            nowMs = 4_500L,
            config = cfg,
            serviceConnected = true,
            isArmed = true,
            isGestureInFlight = false,
            lastDispatchMs = 2_000L,
            ocrDetection = null,
            visualEnemy = null,
            collectibleTarget = null,
            screenWidthPx = 2400,
            screenHeightPx = 1080,
        )
        assertTrue(patrol is BotTickDecision.Act)
        val patrolAct = patrol as BotTickDecision.Act
        assertEquals(BotState.PATROL, patrolAct.nextState)
        assertEquals(BotActionKind.PATROL_MINIMAP, patrolAct.kind)
        assertTrue(patrolAct.xNorm in cfg.minimapLeft..cfg.minimapRight)
        assertTrue(patrolAct.yNorm in cfg.minimapTop..cfg.minimapBottom)
    }

    @Test
    fun blocksWhenPausedOrDisconnectedOrInFlight() {
        val sm = BotStateMachine()
        val cfg = BotConfig()
        val disconnected = sm.decide(1000L, cfg, false, true, false, 0L, sampleOcr(), null, null, 2400, 1080)
        assertTrue(disconnected is BotTickDecision.Hold)
        assertEquals(BotState.STOPPED, (disconnected as BotTickDecision.Hold).state)

        val paused = sm.decide(1000L, cfg, true, false, false, 0L, sampleOcr(), null, null, 2400, 1080)
        assertTrue(paused is BotTickDecision.Hold)
        assertEquals(BotState.PAUSED, (paused as BotTickDecision.Hold).state)

        val inFlight = sm.decide(1000L, cfg, true, true, true, 0L, sampleOcr(), null, null, 2400, 1080)
        assertTrue(inFlight is BotTickDecision.Hold)
    }

    @Test
    fun redBarDetectorFindsHostileBarAndIgnoresMinimapDots() {
        val w = 320
        val h = 160
        val pixels = IntArray(w * h) { 0xFF0A0F1A.toInt() }
        val brightRed = 0xFFEA2222.toInt()
        val cfg = BotConfig(minimapLeft = 0.78f, minimapTop = 0.65f, minimapRight = 0.96f, minimapBottom = 0.94f)

        // Draw red bar inside calibrated minimap (must be ignored!)
        for (y in 120..123) {
            for (x in 260..285) {
                pixels[y * w + x] = brightRed
            }
        }
        assertNull(RedBarEnemyDetector.detect(pixels, w, h, cfg))

        // Draw red enemy HP bar in playfield center (must be detected!)
        for (y in 70..73) {
            for (x in 140..168) {
                pixels[y * w + x] = brightRed
            }
        }
        val hit = RedBarEnemyDetector.detect(pixels, w, h, cfg)
        assertNotNull(hit)
        assertEquals(154f / w, hit!!.centerX, 0.02f)
        assertEquals(71.5f / h, hit.centerY, 0.02f)
        assertTrue(!hit.isNameplate)
    }

    @Test
    fun defaultConfigTargetsSpaceAcesTopRightMinimapAndBottomRightFire() {
        val cfg = BotConfig()
        assertTrue(cfg.autoFireEnabled)
        assertTrue(cfg.minimapLeft >= 0.80f)
        assertTrue(cfg.minimapBottom <= 0.32f)
        assertTrue(cfg.fireButtonX >= 0.78f)
        assertTrue(cfg.fireButtonY >= 0.60f)

        val sm = BotStateMachine()
        val decision = sm.decide(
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
        )
        val act = decision as BotTickDecision.Act
        assertEquals(BotActionKind.PATROL_MINIMAP, act.kind)
        assertTrue(act.xNorm in cfg.minimapLeft..cfg.minimapRight)
        assertTrue(act.yNorm in cfg.minimapTop..cfg.minimapBottom)
    }

    @Test
    fun nameplateLockAppliesYOffsetThenAutoFires() {
        val sm = BotStateMachine()
        val cfg = BotConfig(autoFireEnabled = true, yOffsetPx = -45, minTapCooldownMs = 300, attackReTapMs = 600)
        val nameplate = VisualEnemyHit(
            centerX = 0.55f,
            centerY = 0.50f,
            widthNorm = 0.12f,
            heightNorm = 0.03f,
            confidence = 0.88f,
            detectedAtMs = 1_000L,
            isNameplate = true,
        )

        val lock = sm.decide(
            nowMs = 1_000L,
            config = cfg,
            serviceConnected = true,
            isArmed = true,
            isGestureInFlight = false,
            lastDispatchMs = 0L,
            ocrDetection = null,
            visualEnemy = nameplate,
            collectibleTarget = null,
            screenWidthPx = 2400,
            screenHeightPx = 1080,
        ) as BotTickDecision.Act
        assertEquals(BotActionKind.VISUAL_LOCK, lock.kind)
        assertEquals(1080f * 0.50f - 45f, lock.command.startY, 1.5f)

        val fire = sm.decide(
            nowMs = 1_700L,
            config = cfg,
            serviceConnected = true,
            isArmed = true,
            isGestureInFlight = false,
            lastDispatchMs = 1_000L,
            ocrDetection = null,
            visualEnemy = nameplate,
            collectibleTarget = null,
            screenWidthPx = 2400,
            screenHeightPx = 1080,
        ) as BotTickDecision.Act
        assertEquals(BotActionKind.FIRE_BUTTON, fire.kind)
        assertEquals(2400f * cfg.fireButtonX, fire.command.startX, 2f)
        assertEquals(1080f * cfg.fireButtonY, fire.command.startY, 2f)
    }

    @Test
    fun detectsRedNpcNameplateOverMarsBackgroundAndIgnoresUiClusters() {
        val w = 540
        val h = 244
        val marsOrange = 0xFFA24B2B.toInt() // typical Space Aces Mars-like planet surface
        val crimsonText = 0xFFF21B1B.toInt()
        val cfg = BotConfig()

        // 1. Plain Mars background must produce NO false enemy lock
        val marsOnly = IntArray(w * h) { marsOrange }
        assertNull(RedBarEnemyDetector.detect(marsOnly, w, h, cfg))

        // 2. Red Fire button (bottom-right), Minimap (top-right), and top-left bar must be excluded
        val hudOnly = IntArray(w * h) { marsOrange }
        fun drawGlyphRow(startX: Int, startY: Int) {
            for (g in 0 until 10) {
                val gx = startX + g * 6
                for (y in startY..(startY + 5)) {
                    hudOnly[y * w + gx] = crimsonText
                    hudOnly[y * w + gx + 1] = crimsonText
                    if (y == startY || y == startY + 3) {
                        hudOnly[y * w + gx + 2] = crimsonText
                    }
                }
            }
        }
        drawGlyphRow((w * 0.80f).toInt(), (h * 0.66f).toInt()) // Fire button
        drawGlyphRow((w * 0.86f).toInt(), (h * 0.14f).toInt()) // Top-right minimap
        drawGlyphRow((w * 0.12f).toInt(), (h * 0.09f).toInt()) // Top-left overlay bar
        drawGlyphRow((w * 0.08f).toInt(), (h * 0.56f).toInt()) // Left joystick
        assertNull(RedBarEnemyDetector.detect(hudOnly, w, h, cfg))

        // 3. Gapped bright crimson NPC nameplate ">>[Blukaner]<<" in playfield over Mars planet MUST be detected!
        val withNpc = IntArray(w * h) { marsOrange }
        val npcX = (w * 0.45f).toInt()
        val npcY = (h * 0.48f).toInt()
        for (g in 0 until 10) {
            val gx = npcX + g * 6
            for (y in npcY..(npcY + 5)) {
                withNpc[y * w + gx] = crimsonText
                withNpc[y * w + gx + 1] = crimsonText
                if (y == npcY || y == npcY + 3) {
                    withNpc[y * w + gx + 2] = crimsonText
                }
            }
        }
        val hit = RedBarEnemyDetector.detect(withNpc, w, h, cfg)
        assertNotNull(hit)
        assertTrue(hit!!.isNameplate)
        assertEquals((npcX + 28f) / w, hit.centerX, 0.03f)
        assertEquals((npcY + 2.5f) / h, hit.centerY, 0.03f)
    }

    @Test
    fun playerHpBarReaderEstimatesFillPercentAndIgnoresNonBarScenes() {
        val w = 400
        val h = 200
        val cfg = BotConfig(hpBarLeft = 0.10f, hpBarTop = 0.05f, hpBarRight = 0.35f, hpBarBottom = 0.09f)

        // Bright sky/orange screen (not an HP bar) -> null
        val nonBar = IntArray(w * h) { 0xFFA24B2B.toInt() }
        assertNull(com.example.vision.PlayerHpBarReader.readPercent(nonBar, w, h, cfg))

        // 30% filled red/green HP bar on dark track
        val bar = IntArray(w * h) { 0xFF0A0F1A.toInt() }
        val x0 = (cfg.hpBarLeft * w).toInt()
        val x1 = (cfg.hpBarRight * w).toInt()
        val y0 = (cfg.hpBarTop * h).toInt()
        val y1 = (cfg.hpBarBottom * h).toInt()
        val fillEnd = x0 + ((x1 - x0) * 0.30f).toInt()
        for (y in y0..y1) {
            for (x in x0..x1) {
                bar[y * w + x] = if (x <= fillEnd) 0xFF22CC44.toInt() else 0xFF141820.toInt()
            }
        }
        val pct = com.example.vision.PlayerHpBarReader.readPercent(bar, w, h, cfg)
        assertNotNull(pct)
        assertEquals(30f, pct!!.toFloat(), 6f)
    }

    @Test
    fun ebgBotSwitchesAmmoFiresAndOrbitsJoystickThenFleesOnLowHp() {
        val sm = BotStateMachine()
        val eliteRule = com.example.ocr.NpcTargetEntry(
            id = "e1",
            name = "Elite Blukaner",
            enabled = true,
            priority = 1,
            circleEnabled = true,
            circleRadius = 0.8f,
            ammoSlot = 2,
            fleeFrom = false,
        )
        val cfg = BotConfig(
            autoFireEnabled = true,
            orbitEnabled = true,
            ammoSwitchEnabled = true,
            fleeEnabled = true,
            configSwitchEnabled = true,
            repairButtonEnabled = true,
            fleeHpPercent = 35,
            repairResumeHpPercent = 85,
            minTapCooldownMs = 250,
            attackReTapMs = 500,
            orbitIntervalMs = 400,
        )

        // 1. Lock Elite Blukaner
        val lock = sm.decide(
            1_000L, cfg, true, true, false, 0L,
            sampleOcr("Elite Blukaner"), null, null, 2400, 1080,
            playerHpPercent = 90, npcRules = listOf(eliteRule),
        ) as BotTickDecision.Act
        assertEquals(BotActionKind.OCR_LOCK, lock.kind)

        // 2. Switch to Ammo x2
        val ammo = sm.decide(
            1_350L, cfg, true, true, false, 1_000L,
            sampleOcr("Elite Blukaner"), null, null, 2400, 1080,
            playerHpPercent = 90, npcRules = listOf(eliteRule),
        ) as BotTickDecision.Act
        assertEquals(BotActionKind.AMMO_SWITCH, ammo.kind)
        assertEquals(2, ammo.activeAmmoSlot)

        // 3. Fire button
        val fire = sm.decide(
            1_700L, cfg, true, true, false, 1_350L,
            sampleOcr("Elite Blukaner"), null, null, 2400, 1080,
            playerHpPercent = 90, npcRules = listOf(eliteRule),
        ) as BotTickDecision.Act
        assertEquals(BotActionKind.FIRE_BUTTON, fire.kind)

        // 4. Smooth joystick Orbit Drag (must be a swipe, NOT a stationary tap!)
        val orbit = sm.decide(
            2_050L, cfg, true, true, false, 1_700L,
            sampleOcr("Elite Blukaner"), null, null, 2400, 1080,
            playerHpPercent = 90, npcRules = listOf(eliteRule),
        ) as BotTickDecision.Act
        assertEquals(BotActionKind.ORBIT_DRAG, orbit.kind)
        assertTrue(!orbit.command.isTap)
        assertNotNull(orbit.endXNorm)

        // 5. HP drops to 25% -> switches config, taps repair, flees to safe minimap corner
        val cfgSwitch = sm.decide(
            2_500L, cfg, true, true, false, 2_050L,
            sampleOcr("Elite Blukaner"), null, null, 2400, 1080,
            playerHpPercent = 25, npcRules = listOf(eliteRule),
        ) as BotTickDecision.Act
        assertEquals(BotState.FLEEING, cfgSwitch.nextState)
        assertEquals(BotActionKind.CONFIG_SWITCH, cfgSwitch.kind)

        val repair = sm.decide(
            2_900L, cfg, true, true, false, 2_500L,
            sampleOcr("Elite Blukaner"), null, null, 2400, 1080,
            playerHpPercent = 25, npcRules = listOf(eliteRule),
        ) as BotTickDecision.Act
        assertEquals(BotActionKind.REPAIR_TAP, repair.kind)

        val flee = sm.decide(
            3_300L, cfg, true, true, false, 2_900L,
            sampleOcr("Elite Blukaner"), null, null, 2400, 1080,
            playerHpPercent = 25, npcRules = listOf(eliteRule),
        ) as BotTickDecision.Act
        assertEquals(BotActionKind.FLEE_MINIMAP, flee.kind)
        assertTrue(flee.xNorm in cfg.minimapLeft..cfg.minimapRight)

        // 6. Still repairing at 60% HP -> holds FLEEING
        val waitRepair = sm.decide(
            3_800L, cfg, true, true, false, 3_300L,
            sampleOcr("Elite Blukaner"), null, null, 2400, 1080,
            playerHpPercent = 60, npcRules = listOf(eliteRule),
        ) as BotTickDecision.Hold
        assertEquals(BotState.FLEEING, waitRepair.state)

        // 7. Recovers to 90% HP -> switches back to Battleside, then resumes combat lock!
        val backToBattleside = sm.decide(
            4_300L, cfg, true, true, false, 3_800L,
            sampleOcr("Elite Blukaner"), null, null, 2400, 1080,
            playerHpPercent = 90, npcRules = listOf(eliteRule),
        ) as BotTickDecision.Act
        assertEquals(BotActionKind.CONFIG_SWITCH, backToBattleside.kind)
        assertTrue(backToBattleside.reason.contains("Battleside"))

        val resume = sm.decide(
            4_700L, cfg, true, true, false, 4_300L,
            sampleOcr("Elite Blukaner"), null, null, 2400, 1080,
            playerHpPercent = 90, npcRules = listOf(eliteRule),
        ) as BotTickDecision.Act
        assertEquals(BotActionKind.OCR_LOCK, resume.kind)
    }

    @Test
    fun spaceAcesMapPresetsMatchOfficialMapsAndBosses() {
        val x1 = com.example.ocr.NpcTargetEntry.spaceAcesPresets(com.example.ocr.SpaceAcesMapPreset.X1)
        assertTrue(x1.any { it.name == "Blukaner" })
        assertTrue(x1.any { it.name == "Elite Blukaner" })
        assertTrue(x1.any { it.name == "Ultra Blukaner" })

        val x2 = com.example.ocr.NpcTargetEntry.spaceAcesPresets(com.example.ocr.SpaceAcesMapPreset.X2)
        assertTrue(x2.any { it.name == "Luminid" })
        assertTrue(x2.any { it.name == "Elite Luminid" })

        val x3 = com.example.ocr.NpcTargetEntry.spaceAcesPresets(com.example.ocr.SpaceAcesMapPreset.X3)
        assertTrue(x3.any { it.name == "Dreadnex" })
        assertTrue(x3.first { it.name == "Elite Dreadnex" }.fleeFrom)

        val x4 = com.example.ocr.NpcTargetEntry.spaceAcesPresets(com.example.ocr.SpaceAcesMapPreset.X4)
        assertTrue(x4.any { it.name == "Sirelon" })
        assertTrue(x4.first { it.name == "Elite Sirelon" }.fleeFrom)

        val aceGate = com.example.ocr.NpcTargetEntry.spaceAcesPresets(com.example.ocr.SpaceAcesMapPreset.ACE_GATE)
        assertTrue(aceGate.size >= 5)
        assertTrue(aceGate.any { it.name == "Blukaner" })
        assertTrue(aceGate.any { it.name == "Sirelon" })
    }

    @Test
    fun spaceAcesLaserAmmoNamesPlayfieldEntryAndImmediateAttack() {
        assertEquals("LPC-11", com.example.bot.SpaceAcesLaserAmmo.nameForSlot(1))
        assertEquals("PCC-25", com.example.bot.SpaceAcesLaserAmmo.nameForSlot(2))
        assertEquals("PCC-50", com.example.bot.SpaceAcesLaserAmmo.nameForSlot(3))
        assertEquals("QRB-101", com.example.bot.SpaceAcesLaserAmmo.nameForSlot(4))
        assertEquals("QRB-101 (x4)", com.example.bot.SpaceAcesLaserAmmo.shortLabelForSlot(4))

        // Playfield accepts NPCs entering near screen edges, rejects Space Aces HUD clusters
        assertTrue(com.example.ocr.NpcNameMatcher.isInsideSpaceAcesPlayfield(0.08f, 0.30f))
        assertTrue(com.example.ocr.NpcNameMatcher.isInsideSpaceAcesPlayfield(0.91f, 0.40f))
        assertTrue(!com.example.ocr.NpcNameMatcher.isInsideSpaceAcesPlayfield(0.91f, 0.14f)) // minimap
        assertTrue(!com.example.ocr.NpcNameMatcher.isInsideSpaceAcesPlayfield(0.84f, 0.68f)) // fire button
        assertTrue(!com.example.ocr.NpcNameMatcher.isInsideSpaceAcesPlayfield(0.12f, 0.60f)) // joystick
        assertTrue(!com.example.ocr.NpcNameMatcher.isInsideSpaceAcesPlayfield(0.18f, 0.08f)) // top-left bar

        // Even with long attackReTapMs=2000, newly entered NPC locks -> switches to PCC-25 -> FIRES IMMEDIATELY
        val sm = BotStateMachine()
        val cfg = BotConfig(
            autoFireEnabled = true,
            ammoSwitchEnabled = true,
            minTapCooldownMs = 250,
            attackReTapMs = 2000,
        )
        val rule = com.example.ocr.NpcTargetEntry(
            id = "sa-bluk",
            name = "Elite Blukaner",
            enabled = true,
            priority = 1,
            ammoSlot = 2,
        )
        val lock = sm.decide(
            1_000L, cfg, true, true, false, 0L,
            sampleOcr("Elite Blukaner"), null, null, 2400, 1080,
            playerHpPercent = 95, npcRules = listOf(rule),
        ) as BotTickDecision.Act
        assertEquals(BotActionKind.OCR_LOCK, lock.kind)

        val ammo = sm.decide(
            1_300L, cfg, true, true, false, 1_000L,
            sampleOcr("Elite Blukaner"), null, null, 2400, 1080,
            playerHpPercent = 95, npcRules = listOf(rule),
        ) as BotTickDecision.Act
        assertEquals(BotActionKind.AMMO_SWITCH, ammo.kind)
        assertTrue(ammo.reason.contains("PCC-25"))

        val fireNow = sm.decide(
            1_600L, cfg, true, true, false, 1_300L,
            sampleOcr("Elite Blukaner"), null, null, 2400, 1080,
            playerHpPercent = 95, npcRules = listOf(rule),
        ) as BotTickDecision.Act
        assertEquals(BotActionKind.FIRE_BUTTON, fireNow.kind)
        assertTrue(fireNow.reason.contains("Anında Ateş"))
    }

    @Test
    fun fullAutoRespawnBattlesideReturnAndJoystickPatrol() {
        // 1. Default full-auto preset & starter NPCs
        val autoCfg = BotConfig.fullAutoPreset(
            BotConfig(botEnabled = false, patrolEnabled = false, huntNpcsEnabled = false, autoRespawnEnabled = false)
        )
        assertTrue(autoCfg.botEnabled && autoCfg.patrolEnabled && autoCfg.huntNpcsEnabled && autoCfg.autoFireEnabled && autoCfg.autoRespawnEnabled)
        val starter = com.example.ocr.NpcTargetEntry.defaultFullAutoPresets()
        assertTrue(starter.any { it.name == "Blukaner" })
        assertTrue(starter.any { it.name == "Luminid" })
        assertTrue(starter.any { it.name == "Dreadnex" })

        // 2. Respawn modal cue matcher detects real prompts & ignores HUD buttons
        assertTrue(com.example.ocr.SpaceAcesScreenCueMatcher.isRespawnPromptLine("RESPAWN", 0.50f, 0.55f))
        assertTrue(com.example.ocr.SpaceAcesScreenCueMatcher.isRespawnPromptLine("Repair at Base", 0.50f, 0.62f))
        assertTrue(com.example.ocr.SpaceAcesScreenCueMatcher.isRespawnPromptLine("Yeniden Doğ", 0.50f, 0.58f))
        assertTrue(com.example.ocr.SpaceAcesScreenCueMatcher.isRespawnPromptLine("Reconnect", 0.50f, 0.50f))
        assertTrue(!com.example.ocr.SpaceAcesScreenCueMatcher.isRespawnPromptLine("REP-4", 0.50f, 0.55f))
        assertTrue(!com.example.ocr.SpaceAcesScreenCueMatcher.isRespawnPromptLine("LPC-11", 0.50f, 0.55f))
        assertTrue(!com.example.ocr.SpaceAcesScreenCueMatcher.isRespawnPromptLine("Blukaner", 0.50f, 0.55f))
        assertTrue(!com.example.ocr.SpaceAcesScreenCueMatcher.isRespawnPromptLine("Respawn", 0.04f, 0.55f)) // edge margin

        // 3. Auto-respawn fires immediately at highest priority
        val sm = BotStateMachine()
        val cfg = BotConfig.fullAutoPreset(BotConfig()).copy(
            configSwitchEnabled = true,
            repairButtonEnabled = true,
            fleeHpPercent = 35,
            repairResumeHpPercent = 85,
            minTapCooldownMs = 200,
            patrolIntervalMs = 700,
            noTargetPatrolDelayMs = 0,
        )
        val respawn = sm.decide(
            1_000L, cfg, true, true, false, 0L,
            sampleOcr("Blukaner"), null, null, 2400, 1080,
            playerHpPercent = 0,
            respawnPrompt = com.example.ocr.RespawnPromptDetection("RESPAWN", 0.50f, 0.60f, 1_000L),
        ) as BotTickDecision.Act
        assertEquals(BotState.RESPAWNING, respawn.nextState)
        assertEquals(BotActionKind.RESPAWN_TAP, respawn.kind)

        // 4. Low HP -> Speedside config -> recover HP -> switches BACK to Battleside!
        val toSpeed = sm.decide(
            1_400L, cfg, true, true, false, 1_000L,
            null, null, null, 2400, 1080,
            playerHpPercent = 20,
        ) as BotTickDecision.Act
        assertEquals(BotActionKind.CONFIG_SWITCH, toSpeed.kind)
        assertTrue(toSpeed.reason.contains("Speedside"))

        val toBattle = sm.decide(
            1_800L, cfg, true, true, false, 1_400L,
            null, null, null, 2400, 1080,
            playerHpPercent = 92,
        ) as BotTickDecision.Act
        assertEquals(BotActionKind.CONFIG_SWITCH, toBattle.kind)
        assertTrue(toBattle.reason.contains("Battleside"))

        // 5. Anti-stuck dual-mode patrol: ticks 1 & 2 minimap, tick 3 joystick swipe!
        val p1 = sm.decide(3_000L, cfg, true, true, false, 1_800L, null, null, null, 2400, 1080, 92) as BotTickDecision.Act
        val p2 = sm.decide(4_000L, cfg, true, true, false, 3_000L, null, null, null, 2400, 1080, 92) as BotTickDecision.Act
        val p3 = sm.decide(5_000L, cfg, true, true, false, 4_000L, null, null, null, 2400, 1080, 92) as BotTickDecision.Act
        assertEquals(BotActionKind.PATROL_MINIMAP, p1.kind)
        assertEquals(BotActionKind.PATROL_MINIMAP, p2.kind)
        assertEquals(BotActionKind.PATROL_JOYSTICK, p3.kind)
        assertTrue(!p3.command.isTap)
        assertNotNull(p3.endXNorm)
    }

    @Test
    fun stickyCombatLockConcurrentBoxPickupKillRewardAndRadiationBounds() {
        // 1. Kill reward line matcher detects Space Aces XP/credits banners and ignores NPC/HUD text
        assertTrue(com.example.ocr.SpaceAcesScreenCueMatcher.isKillRewardLine("You have received 440 XP", 0.22f, 0.16f))
        assertTrue(com.example.ocr.SpaceAcesScreenCueMatcher.isKillRewardLine("You have received 400 credits", 0.24f, 0.25f))
        assertTrue(com.example.ocr.SpaceAcesScreenCueMatcher.isKillRewardLine("Congratulations! You have leveled up to 3 level!", 0.28f, 0.20f))
        assertTrue(!com.example.ocr.SpaceAcesScreenCueMatcher.isKillRewardLine("Blukaner", 0.22f, 0.16f))
        assertTrue(!com.example.ocr.SpaceAcesScreenCueMatcher.isKillRewardLine("LPC-11", 0.22f, 0.16f))
        assertTrue(!com.example.ocr.SpaceAcesScreenCueMatcher.isKillRewardLine("You have received 440 XP", 0.85f, 0.20f)) // right side HUD

        // 2. Default v4 patrol interval is sparse (7000 ms) and radiation margin is set
        val defaults = BotConfig()
        assertEquals(7000, defaults.patrolIntervalMs)
        assertEquals(0.22f, defaults.radiationMarginFraction, 0.001f)
        assertTrue(defaults.hpBarLeft <= 0.06f && defaults.hpBarRight <= 0.18f)

        val sm = BotStateMachine()
        val cfg = BotConfig(
            autoFireEnabled = true,
            orbitEnabled = true,
            collectBoxesEnabled = true,
            patrolEnabled = true,
            minTapCooldownMs = 250,
            attackReTapMs = 3500,
            targetClearConfirmMs = 2600,
            boxCollectHoldMs = 3000,
            radiationMarginFraction = 0.22f,
            patrolIntervalMs = 7000,
            noTargetPatrolDelayMs = 0,
        )
        val boxA = sampleCollectible().copy(trackId = 1, targetX = 0.36f, targetY = 0.42f)
        val boxB = sampleCollectible().copy(trackId = 2, targetX = 0.70f, targetY = 0.56f)

        // Lock first NPC: Blukaner
        val lockFirst = sm.decide(
            1_000L, cfg, true, true, false, 0L,
            sampleOcr("Blukaner"), null, null, 2400, 1080,
            playerHpPercent = 95,
        ) as BotTickDecision.Act
        assertEquals(BotActionKind.OCR_LOCK, lockFirst.kind)
        assertEquals("Blukaner", lockFirst.activeNpcName)

        // Immediate fire once on Blukaner
        val fireFirst = sm.decide(
            1_350L, cfg, true, true, false, 1_000L,
            sampleOcr("Blukaner"), null, null, 2400, 1080,
            playerHpPercent = 95,
        ) as BotTickDecision.Act
        assertEquals(BotActionKind.FIRE_BUTTON, fireFirst.kind)

        // Another NPC ("Elite Blukaner") appears BEFORE Blukaner explodes -> MUST NOT switch NPC!
        // Instead, collects bonus box A WHILE keeping lock on Blukaner.
        val collectWhileAttacking = sm.decide(
            1_700L, cfg, true, true, false, 1_350L,
            sampleOcr("Elite Blukaner"), null, boxA, 2400, 1080,
            playerHpPercent = 95,
        ) as BotTickDecision.Act
        assertEquals(BotActionKind.COLLECT, collectWhileAttacking.kind)
        assertEquals("Blukaner", collectWhileAttacking.activeNpcName)

        // While box A is still being collected, box B at a different spot appears -> MUST wait (no redirect!)
        val holdBoxA = sm.decide(
            2_100L, cfg, true, true, false, 1_700L,
            sampleOcr("Elite Blukaner"), null, boxB, 2400, 1080,
            playerHpPercent = 95,
        ) as BotTickDecision.Hold
        assertEquals(BotState.COLLECTING, holdBoxA.state)

        // Still locked on Blukaner even when Elite Blukaner is seen before targetClearConfirmMs
        val stillNoSwitch = sm.decide(
            2_800L, cfg, true, true, false, 2_100L,
            sampleOcr("Elite Blukaner"), null, null, 2400, 1080,
            playerHpPercent = 95,
        ) as BotTickDecision.Act
        assertEquals(BotActionKind.ORBIT_DRAG, stillNoSwitch.kind)
        assertEquals("Blukaner", stillNoSwitch.activeNpcName)

        // Kill reward banner arrives -> releases sticky lock so Elite Blukaner is locked immediately!
        val lockSecond = sm.decide(
            3_150L, cfg, true, true, false, 2_800L,
            sampleOcr("Elite Blukaner"), null, null, 2400, 1080,
            playerHpPercent = 95,
            killRewardTimestampMs = 3_100L,
        ) as BotTickDecision.Act
        assertEquals(BotActionKind.OCR_LOCK, lockSecond.kind)
        assertEquals("Elite Blukaner", lockSecond.activeNpcName)

        // 3. Radiation-safe bounds on PATROL_MINIMAP and FLEE_MINIMAP
        val patrolSm = BotStateMachine()
        val ml = cfg.minimapLeft
        val mr = cfg.minimapRight
        val mt = cfg.minimapTop
        val mb = cfg.minimapBottom
        val margin = cfg.radiationMarginFraction
        val safeMinX = ml + (mr - ml) * margin - 0.002f
        val safeMaxX = ml + (mr - ml) * (1f - margin) + 0.002f
        val safeMinY = mt + (mb - mt) * margin - 0.002f
        val safeMaxY = mt + (mb - mt) * (1f - margin) + 0.002f

        val patrol1 = patrolSm.decide(
            1_000L, cfg, true, true, false, 0L,
            null, null, null, 2400, 1080,
            playerHpPercent = 95,
        ) as BotTickDecision.Act
        assertEquals(BotActionKind.PATROL_MINIMAP, patrol1.kind)
        assertTrue(patrol1.xNorm in safeMinX..safeMaxX)
        assertTrue(patrol1.yNorm in safeMinY..safeMaxY)

        // Too soon after patrol1 (only 3s < 7s) -> holds, does NOT spam minimap
        val waitPatrol = patrolSm.decide(
            4_000L, cfg, true, true, false, 1_000L,
            null, null, null, 2400, 1080,
            playerHpPercent = 95,
        ) as BotTickDecision.Hold
        assertEquals(BotState.PATROL, waitPatrol.state)

        // Low HP flee minimap tap must also stay inside radiation-safe margin
        val fleeCfg = cfg.copy(configSwitchEnabled = false, repairButtonEnabled = false)
        val flee = patrolSm.decide(
            4_500L, fleeCfg, true, true, false, 4_000L,
            null, null, null, 2400, 1080,
            playerHpPercent = 20,
        ) as BotTickDecision.Act
        assertEquals(BotActionKind.FLEE_MINIMAP, flee.kind)
        assertTrue(flee.xNorm in safeMinX..safeMaxX)
        assertTrue(flee.yNorm in safeMinY..safeMaxY)
    }
}
