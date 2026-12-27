package com.example

import com.example.bot.BonusBoxHit
import com.example.bot.BonusBoxKind
import com.example.bot.BotConfig
import com.example.bot.BoxCollectorBus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BoxCollectorOnlyTest {

    @Test
    fun enforceBoxOnlyDisablesCombatPalladiumAndPortals() {
        val fullAuto = BotConfig.fullAutoPreset(BotConfig.userSelectableInitial()).copy(
            collectBonusEnabled = true,
            collectGiftEnabled = true,
            collectPalladiumEnabled = true,
            palladiumModeEnabled = true,
            patrolEnabled = true,
            ammoSwitchEnabled = true,
            questQuotaEnabled = true,
            workRestCycleEnabled = true,
            joystickX = 0.19f,
            collectButtonX = 0.66f,
        )

        val strict = BoxCollectorBus.enforceBoxOnly(fullAuto)

        assertTrue(strict.collectBoxesEnabled)
        assertTrue(strict.collectBonusEnabled)
        assertTrue(strict.collectGiftEnabled)
        assertTrue(strict.patrolEnabled)
        // Combat / Palladium / Portals strictly OFF
        assertFalse(strict.huntNpcsEnabled)
        assertFalse(strict.useVisualEnemyFallback)
        assertFalse(strict.autoFireEnabled)
        assertFalse(strict.orbitEnabled)
        assertFalse(strict.bossKitingEnabled)
        assertFalse(strict.collectPalladiumEnabled)
        assertFalse(strict.palladiumModeEnabled)
        assertFalse(strict.fleeEnabled)
        assertFalse(strict.autoRespawnEnabled)
        assertFalse(strict.reconnectRecoveryEnabled)
        assertFalse(strict.ammoSwitchEnabled)
        assertFalse(strict.portalDetectionEnabled)
        assertFalse(strict.autoJumpToTargetMap)
        assertFalse(strict.questQuotaEnabled)
        assertFalse(strict.workRestCycleEnabled)
        // Calibrated coordinates preserved
        assertEquals(0.19f, strict.joystickX, 0.001f)
        assertEquals(0.66f, strict.collectButtonX, 0.001f)
    }

    @Test
    fun filterAllowedKeepsOnlyEnabledBonusAndGiftBoxes() {
        val hits = listOf(
            BonusBoxHit(0.3f, 0.4f, 0.03f, 0.04f, 0.9f, BonusBoxKind.BLUE_BONUS, 1L),
            BonusBoxHit(0.5f, 0.4f, 0.03f, 0.04f, 0.9f, BonusBoxKind.GIFT_BOX, 1L),
            BonusBoxHit(0.7f, 0.4f, 0.03f, 0.04f, 0.9f, BonusBoxKind.GOLD_CARGO, 1L),
            BonusBoxHit(0.8f, 0.4f, 0.03f, 0.04f, 0.9f, BonusBoxKind.PALLADIUM, 1L),
        )

        val both = BoxCollectorBus.filterAllowed(
            hits,
            BotConfig(collectBonusEnabled = true, collectGiftEnabled = true),
        )
        assertEquals(listOf(BonusBoxKind.BLUE_BONUS, BonusBoxKind.GIFT_BOX), both.map { it.kind })

        val giftOnly = BoxCollectorBus.filterAllowed(
            hits,
            BotConfig(collectBonusEnabled = false, collectGiftEnabled = true),
        )
        assertEquals(listOf(BonusBoxKind.GIFT_BOX), giftOnly.map { it.kind })

        val bonusOnly = BoxCollectorBus.filterAllowed(
            hits,
            BotConfig(collectBonusEnabled = true, collectGiftEnabled = false),
        )
        assertEquals(listOf(BonusBoxKind.BLUE_BONUS), bonusOnly.map { it.kind })
    }
}
