package com.example.bot

import androidx.compose.runtime.Immutable

@Immutable
data class QuestEvaluation(
    val label: String?,
    val ratio: Float,
    val triggeredNextMap: String? = null,
)

/**
 * Tracks progress toward the user's configured Quest / Quota rule
 * (NPC kills, bonus box collects, or elapsed minutes) and emits the target
 * next map code once reached.
 */
class QuestQuotaTracker {

    private var activeSignature: String? = null
    private var baselineKills: Long = 0L
    private var baselineBoxes: Long = 0L
    private var baselineStartedMs: Long = 0L
    private var firedForSignature: Boolean = false

    @Synchronized
    fun reset() {
        activeSignature = null
        baselineKills = 0L
        baselineBoxes = 0L
        baselineStartedMs = 0L
        firedForSignature = false
    }

    @Synchronized
    fun evaluate(
        nowMs: Long,
        config: BotConfig,
        earnings: EarningsTelemetry,
    ): QuestEvaluation {
        if (!config.questQuotaEnabled) {
            activeSignature = null
            firedForSignature = false
            return QuestEvaluation(label = null, ratio = 0f, triggeredNextMap = null)
        }

        val target = config.questQuotaTargetValue.coerceIn(1, 5000)
        val nextMap = SpaceAcesMapNavigator.normalizeMapCode(config.questQuotaNextMap)
            ?: config.questQuotaNextMap.trim().ifBlank { "M-2" }
        val signature = "${config.questQuotaType.name}:$target:$nextMap"

        if (activeSignature != signature) {
            activeSignature = signature
            baselineKills = earnings.killsCount
            baselineBoxes = earnings.boxesCount
            baselineStartedMs = nowMs
            firedForSignature = false
        }

        val progress = when (config.questQuotaType) {
            QuestQuotaType.NPC_KILLS -> (earnings.killsCount - baselineKills).coerceAtLeast(0L).toInt()
            QuestQuotaType.BOX_COLLECTS -> (earnings.boxesCount - baselineBoxes).coerceAtLeast(0L).toInt()
            QuestQuotaType.DURATION_MINUTES -> (((nowMs - baselineStartedMs) / 60_000L).coerceAtLeast(0L)).toInt()
        }

        val ratio = (progress.toFloat() / target.toFloat()).coerceIn(0f, 1f)
        val label = "${config.questQuotaType.label}: $progress/$target ${config.questQuotaType.unit} → $nextMap"

        val triggerMap = if (progress >= target && !firedForSignature) {
            firedForSignature = true
            nextMap
        } else {
            null
        }
        return QuestEvaluation(
            label = label,
            ratio = ratio,
            triggeredNextMap = triggerMap,
        )
    }
}
