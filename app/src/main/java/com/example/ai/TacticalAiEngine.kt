package com.example.ai

import com.example.bot.BotConfig
import com.example.bot.SpaceAcesLaserAmmo
import java.util.ArrayDeque
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Pure-Kotlin real-time adaptive AI tactical engine running 100% on device.
 *
 * Continuously learns from live Space Aces telemetry:
 * 1. Dynamic HP-drain slope prediction -> raises effective flee threshold early under heavy DPS.
 * 2. Per-NPC kill-time tracking -> recommends optimal official Space Aces laser tier.
 * 3. Interior sector heatmap -> steers minimap patrol toward productive NPC/box waypoints.
 * 4. Visual radiation-edge fusion -> combines border glow warnings into safety insights.
 * 5. Adaptive orbit tightness -> adjusts circle radius under volatile HP drain.
 */
class TacticalAiEngine {

    private data class HpSample(val timestampMs: Long, val hpPercent: Int)
    private data class KillRecord(val npcName: String, val durationSec: Float, val ammoSlot: Int)

    private val hpHistory = ArrayDeque<HpSample>(24)
    private val killHistory = mutableListOf<KillRecord>()
    private val sectorScores = FloatArray(7) { 1.0f }

    private var activeEngageNpc: String? = null
    private var activeEngageStartedMs: Long = 0L
    private var activeEngageAmmo: Int = 1
    private var lastKillTimestampSeen: Long = 0L
    private var lastSectorIndex: Int = 0
    private var lastDecayMs: Long = 0L
    private var lastRadTelemetry: RadiationBorderTelemetry = RadiationBorderTelemetry()
    private var lastPredictedFleeHp: Int = 35
    private var lastDrainRatePerSec: Float = 0f

    @Synchronized
    fun reset() {
        hpHistory.clear()
        killHistory.clear()
        for (i in sectorScores.indices) sectorScores[i] = 1.0f
        activeEngageNpc = null
        activeEngageStartedMs = 0L
        activeEngageAmmo = 1
        lastKillTimestampSeen = 0L
        lastSectorIndex = 0
        lastDecayMs = 0L
        lastRadTelemetry = RadiationBorderTelemetry()
        lastPredictedFleeHp = 35
        lastDrainRatePerSec = 0f
    }

    @Synchronized
    fun recordEngagementStart(npcName: String, ammoSlot: Int, nowMs: Long) {
        if (npcName.isBlank()) return
        if (activeEngageNpc != npcName) {
            activeEngageNpc = npcName
            activeEngageStartedMs = nowMs
            activeEngageAmmo = ammoSlot.coerceIn(1, 4)
        }
        boostSector(lastSectorIndex, 0.25f)
    }

    @Synchronized
    fun recordBoxFound() {
        boostSector(lastSectorIndex, 0.18f)
    }

    @Synchronized
    fun recordPatrolSector(waypointIndex: Int) {
        lastSectorIndex = ((waypointIndex % sectorScores.size) + sectorScores.size) % sectorScores.size
    }

    @Synchronized
    fun recordEmptyPatrolPenalty() {
        sectorScores[lastSectorIndex] = (sectorScores[lastSectorIndex] - 0.12f).coerceAtLeast(0.25f)
    }

    @Synchronized
    fun recordRadiationDetection(telemetry: RadiationBorderTelemetry) {
        lastRadTelemetry = telemetry
        if (telemetry.isDanger) {
            sectorScores[lastSectorIndex] = (sectorScores[lastSectorIndex] - 0.35f).coerceAtLeast(0.15f)
        }
    }

    @Synchronized
    fun update(
        nowMs: Long,
        botConfig: BotConfig,
        aiConfig: AiConfig,
        hardware: AiHardwareProfile,
        playerHpPercent: Int?,
        killRewardTimestampMs: Long,
        activeNpcName: String?,
        activeAmmoSlot: Int,
        radiation: RadiationBorderTelemetry? = null,
    ): AiTelemetry {
        val startNs = System.nanoTime()

        if (radiation != null) {
            recordRadiationDetection(radiation)
        }

        // Gentle heatmap decay every 25 seconds so old sectors stay dynamic
        if (lastDecayMs == 0L) {
            lastDecayMs = nowMs
        } else if (nowMs - lastDecayMs >= 25_000L) {
            lastDecayMs = nowMs
            for (i in sectorScores.indices) {
                sectorScores[i] = 1.0f + (sectorScores[i] - 1.0f) * 0.85f
            }
        }

        // 1. Track HP history & calculate real-time drain rate (% per second)
        if (playerHpPercent != null) {
            val last = hpHistory.peekLast()
            if (last == null || nowMs - last.timestampMs >= 250L) {
                hpHistory.addLast(HpSample(nowMs, playerHpPercent.coerceIn(0, 100)))
                while (hpHistory.size > 16 || (hpHistory.isNotEmpty() && nowMs - hpHistory.first().timestampMs > 6_000L)) {
                    hpHistory.removeFirst()
                }
            }
        }

        var drainPerSec = 0f
        if (hpHistory.size >= 2) {
            val first = hpHistory.first()
            val newest = hpHistory.last()
            val dtSec = (newest.timestampMs - first.timestampMs) / 1000f
            if (dtSec >= 0.4f) {
                val slope = (newest.hpPercent - first.hpPercent) / dtSec // negative means losing HP
                drainPerSec = if (slope < 0f) -slope else 0f
            }
        }
        lastDrainRatePerSec = drainPerSec

        // 2. Predictive flee threshold: under rapid damage, trigger Speedside flee earlier!
        val baseFlee = botConfig.fleeHpPercent.coerceIn(10, 75)
        val dynamicBoost = when {
            !aiConfig.aiEnabled || !aiConfig.predictiveFleeEnabled -> 0
            drainPerSec >= 18f -> 22
            drainPerSec >= 12f -> 15
            drainPerSec >= 7f -> 9
            drainPerSec >= 4f -> 4
            else -> 0
        }
        val radiationBoost = if (aiConfig.aiEnabled && aiConfig.radiationVisionEnabled && lastRadTelemetry.isDanger) 8 else 0
        val predictedFlee = (baseFlee + dynamicBoost + radiationBoost).coerceAtMost(72)
        lastPredictedFleeHp = predictedFlee

        // 3. Track active NPC engagement & kill duration when reward banner fires
        if (!activeNpcName.isNullOrBlank()) {
            if (activeEngageNpc != activeNpcName) {
                activeEngageNpc = activeNpcName
                activeEngageStartedMs = nowMs
                activeEngageAmmo = activeAmmoSlot.coerceIn(1, 4)
            }
        }
        if (killRewardTimestampMs > 0L && killRewardTimestampMs > lastKillTimestampSeen) {
            lastKillTimestampSeen = killRewardTimestampMs
            val npc = activeEngageNpc
            val started = activeEngageStartedMs
            if (npc != null && started > 0L && nowMs > started) {
                val durationSec = ((nowMs - started) / 1000f).coerceIn(1.5f, 120f)
                killHistory += KillRecord(npc, durationSec, activeEngageAmmo)
                if (killHistory.size > 40) killHistory.removeAt(0)
                boostSector(lastSectorIndex, 0.55f)
            }
            activeEngageNpc = null
            activeEngageStartedMs = 0L
        }

        // 4. Per-NPC kill statistics & official Space Aces laser recommendation
        val grouped = killHistory.groupBy { it.npcName }
        val npcStats = grouped.entries.map { (name, records) ->
            val avg = records.map { it.durationSec }.average().toFloat()
            val last = records.last().durationSec
            val recSlot = recommendAmmoSlotForKillTime(avg, activeAmmoSlot)
            NpcCombatStat(
                npcName = name,
                killCount = records.size,
                avgKillSeconds = avg,
                lastKillSeconds = last,
                recommendedAmmoSlot = recSlot,
            )
        }.sortedByDescending { it.killCount }

        val overallAvgKill = if (killHistory.isNotEmpty()) {
            killHistory.map { it.durationSec }.average().toFloat()
        } else {
            0f
        }
        val recommendedAmmo = if (aiConfig.autoLaserAdviceEnabled && activeNpcName != null) {
            npcStats.firstOrNull { it.npcName.equals(activeNpcName, ignoreCase = true) }?.recommendedAmmoSlot
                ?: recommendAmmoSlotForKillTime(overallAvgKill, activeAmmoSlot)
        } else {
            activeAmmoSlot.coerceIn(1, 4)
        }

        // 5. Smart interior sector recommendation (ignores low-score/radiation-prone corners)
        val preferredIdx = if (aiConfig.aiEnabled && aiConfig.smartSectorEnabled) {
            val bestIdx = sectorScores.indices.maxByOrNull { sectorScores[it] } ?: 0
            if (sectorScores[bestIdx] > 1.05f) bestIdx else null
        } else {
            null
        }

        // 6. Adaptive orbit scale: slightly tighter under high DPS or steady kills
        val orbitScale = when {
            drainPerSec >= 10f -> 0.90f
            drainPerSec >= 5f -> 0.78f
            else -> 0.65f
        }

        // 7. Real, telemetry-derived tactical recommendations (Turkish)
        val recs = mutableListOf<AiRecommendation>()
        if (lastRadTelemetry.isDanger) {
            recs += AiRecommendation(
                title = "Radyasyon Kenarı Algılandı",
                detail = "Ekran kenar parlaması %${(lastRadTelemetry.overallRisk * 100).roundToInt()} — iç sektöre yönlendiriliyor.",
                severity = 2,
            )
        }
        if (drainPerSec >= 7f) {
            recs += AiRecommendation(
                title = "Yüksek Hasar Hızı (%${String.format(Locale.US, "%.1f", drainPerSec)}/sn)",
                detail = "Speedside kaçış eşiği AI tarafından %$baseFlee → %$predictedFlee yükseltildi.",
                severity = 2,
            )
        }
        if (killHistory.isNotEmpty() && overallAvgKill >= 13f) {
            val ammoName = SpaceAcesLaserAmmo.shortLabelForSlot(recommendedAmmo)
            recs += AiRecommendation(
                title = "Lazer Yükseltme Önerisi",
                detail = "Ort. kesim ${String.format(Locale.US, "%.1f", overallAvgKill)} sn. Daha hızlı kesim için $ammoName önerilir.",
                severity = 1,
            )
        }
        if (hardware.isDimensity9500Class) {
            recs += AiRecommendation(
                title = "Dimensity 9500 Turbo Aktif",
                detail = "OCR ${hardware.tier.recommendedOcrIntervalMs} ms • ${hardware.tier.recommendedVisionWidth}px analiz • NNAPI/Vulkan hazır.",
                severity = 0,
            )
        } else if (hardware.tier == AiPerformanceTier.FLAGSHIP_NPU) {
            recs += AiRecommendation(
                title = "${hardware.shortChipLabel} Turbo Modu",
                detail = "Yüksek frekanslı OCR (${hardware.tier.recommendedOcrIntervalMs} ms) ve GPU cam efekti etkin.",
                severity = 0,
            )
        }
        if (preferredIdx != null) {
            recs += AiRecommendation(
                title = "Verimli Sektör #${preferredIdx + 1}",
                detail = "En yüksek NPC/kutu verimi burada ölçüldü (skor ${String.format(Locale.US, "%.2f", sectorScores[preferredIdx])}).",
                severity = 0,
            )
        }
        if (recs.isEmpty()) {
            recs += AiRecommendation(
                title = "Canlı Öğrenme Hazır",
                detail = "Oyun sırasında HP eğimi, kesim süresi ve radyasyon verileri cihaz üzerinde analiz edilir.",
                severity = 0,
            )
        }

        val summary = when {
            lastRadTelemetry.isDanger -> "Radyasyon riski %${(lastRadTelemetry.overallRisk * 100).roundToInt()} • İçeri çekiliyor"
            drainPerSec >= 7f -> "Hızlı hasar -%${String.format(Locale.US, "%.1f", drainPerSec)}/sn • Kaçış %$predictedFlee"
            killHistory.isNotEmpty() -> "${killHistory.size} kesim • Ort ${String.format(Locale.US, "%.1f", overallAvgKill)}sn • ${SpaceAcesLaserAmmo.nameForSlot(recommendedAmmo)}"
            else -> "${hardware.compactBadge} • OCR ${hardware.tier.recommendedOcrIntervalMs}ms"
        }

        val procMs = (System.nanoTime() - startNs) / 1_000_000f
        return AiTelemetry(
            activeModeLabel = if (aiConfig.aiEnabled) hardware.compactBadge else "Kapalı",
            hpDrainRatePerSec = drainPerSec,
            predictedFleeHpPercent = predictedFlee,
            radiationRisk = lastRadTelemetry.overallRisk,
            radiationDangerActive = lastRadTelemetry.isDanger,
            escapeVectorX = lastRadTelemetry.escapeVectorX,
            escapeVectorY = lastRadTelemetry.escapeVectorY,
            preferredWaypointIndex = preferredIdx,
            sectorScores = sectorScores.toList(),
            killsTracked = killHistory.size,
            avgKillSeconds = overallAvgKill,
            recommendedAmmoSlot = recommendedAmmo,
            recommendedOrbitScale = orbitScale,
            lastAiCycleMs = procMs,
            npcStats = npcStats,
            recommendations = recs.take(4),
            summaryLine = summary,
        )
    }

    private fun boostSector(idx: Int, amount: Float) {
        if (idx in sectorScores.indices) {
            sectorScores[idx] = (sectorScores[idx] + amount).coerceIn(0.15f, 4.0f)
        }
    }

    private fun recommendAmmoSlotForKillTime(avgSec: Float, currentSlot: Int): Int {
        if (avgSec <= 0f) return currentSlot.coerceIn(1, 4)
        return when {
            avgSec >= 22f -> 4 // QRB-101
            avgSec >= 15f -> 3 // PCC-50
            avgSec >= 9f -> 2  // PCC-25
            else -> 1          // LPC-11
        }
    }
}
