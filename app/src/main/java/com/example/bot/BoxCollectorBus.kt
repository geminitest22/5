package com.example.bot

import com.example.collector.CollectorPhase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Dedicated reactive state & strict policy helper keeping the entire application focused
 * exclusively on detecting and collecting Space Aces Bonus Kutusu and Hediye Kutusu crates.
 */
object BoxCollectorBus {

    private val _detectedBoxes = MutableStateFlow<List<BonusBoxHit>>(emptyList())
    val detectedBoxes: StateFlow<List<BonusBoxHit>> = _detectedBoxes.asStateFlow()

    private val _lockedTarget = MutableStateFlow<BonusBoxHit?>(null)
    val lockedTarget: StateFlow<BonusBoxHit?> = _lockedTarget.asStateFlow()

    private val _collectorPhase = MutableStateFlow(CollectorPhase.IDLE_SEARCHING)
    val collectorPhase: StateFlow<CollectorPhase> = _collectorPhase.asStateFlow()

    private val _bonusCollectedCount = MutableStateFlow(0L)
    val bonusCollectedCount: StateFlow<Long> = _bonusCollectedCount.asStateFlow()

    private val _giftCollectedCount = MutableStateFlow(0L)
    val giftCollectedCount: StateFlow<Long> = _giftCollectedCount.asStateFlow()

    private val _activeCollectingKind = MutableStateFlow<BonusBoxKind?>(null)
    val activeCollectingKind: StateFlow<BonusBoxKind?> = _activeCollectingKind.asStateFlow()

    private val _resetSignal = MutableStateFlow(0L)
    val resetSignal: StateFlow<Long> = _resetSignal.asStateFlow()

    /**
     * Forces any [BotConfig] into strict Bonus & Hediye Kutusu-only collection mode while
     * preserving the user's crate toggles, blind patrol option, cooldowns, and calibrated controls.
     */
    fun enforceBoxOnly(config: BotConfig): BotConfig = config.copy(
        botEnabled = true,
        huntNpcsEnabled = false,
        useVisualEnemyFallback = false,
        autoFireEnabled = false,
        orbitEnabled = false,
        bossKitingEnabled = false,
        collectBoxesEnabled = config.collectBonusEnabled || config.collectGiftEnabled,
        collectPalladiumEnabled = false,
        palladiumModeEnabled = false,
        fleeEnabled = false,
        autoRespawnEnabled = false,
        reconnectRecoveryEnabled = false,
        ammoSwitchEnabled = false,
        configSwitchEnabled = false,
        repairButtonEnabled = false,
        portalDetectionEnabled = false,
        autoJumpToTargetMap = false,
        targetMapLabel = "",
        questQuotaEnabled = false,
        workRestCycleEnabled = false,
    )

    /**
     * Keeps only verified Bonus Kutusu and Hediye Kutusu detections matching the active toggles.
     */
    fun filterAllowed(hits: List<BonusBoxHit>, config: BotConfig): List<BonusBoxHit> =
        hits.filter { hit ->
            when (hit.kind) {
                BonusBoxKind.BLUE_BONUS -> config.collectBonusEnabled
                BonusBoxKind.GIFT_BOX -> config.collectGiftEnabled
                BonusBoxKind.GOLD_CARGO, BonusBoxKind.PALLADIUM -> false
            }
        }

    fun updateDetectedBoxes(hits: List<BonusBoxHit>) {
        _detectedBoxes.value = hits
    }

    fun setLockState(phase: CollectorPhase, target: BonusBoxHit?) {
        _collectorPhase.value = phase
        _lockedTarget.value = target
        _activeCollectingKind.value = target?.kind
    }

    fun setCollectedCounts(bonus: Long, gift: Long) {
        _bonusCollectedCount.value = bonus
        _giftCollectedCount.value = gift
    }

    fun setActiveCollectingKind(kind: BonusBoxKind?) {
        _activeCollectingKind.value = kind
    }

    fun recordCollectTap(kind: BonusBoxKind?) {
        when (kind) {
            BonusBoxKind.BLUE_BONUS -> _bonusCollectedCount.update { it + 1L }
            BonusBoxKind.GIFT_BOX -> _giftCollectedCount.update { it + 1L }
            else -> Unit
        }
    }

    fun clearDetections() {
        _detectedBoxes.value = emptyList()
        _lockedTarget.value = null
        _collectorPhase.value = CollectorPhase.IDLE_SEARCHING
        _activeCollectingKind.value = null
    }

    fun resetSessionCounters() {
        _bonusCollectedCount.value = 0L
        _giftCollectedCount.value = 0L
        _activeCollectingKind.value = null
        _resetSignal.update { it + 1L }
        BotStateBus.resetCounters()
        BotStateBus.resetEarnings()
    }
}
