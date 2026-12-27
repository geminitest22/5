package com.example.bot

import androidx.compose.runtime.Immutable
import com.example.ocr.ParsedRewardEvent
import com.example.ocr.RewardKind
import java.util.Locale
import kotlin.math.roundToLong

@Immutable
data class EarningsTelemetry(
    val sessionStartedAtMs: Long = 0L,
    val elapsedSec: Long = 0L,
    val xpTotal: Long = 0L,
    val creditsTotal: Long = 0L,
    val darkonitTotal: Long = 0L,
    val shardsTotal: Long = 0L,
    val palladiumTotal: Long = 0L,
    val uridiumTotal: Long = 0L,
    val killsCount: Long = 0L,
    val boxesCount: Long = 0L,
    val xpPerHour: Long = 0L,
    val creditsPerHour: Long = 0L,
    val darkonitPerHour: Long = 0L,
    val shardsPerHour: Long = 0L,
    val palladiumPerHour: Long = 0L,
)

/**
 * Tracks Space Aces session earnings parsed from top-left ML Kit OCR reward feeds
 * (XP, Credits, Darkonit, Ace Gateway Shards, Palladium, Uridium) with time-windowed
 * line deduplication so fading on-screen banners are counted only once.
 */
class EarningsTracker(
    private val dedupWindowMs: Long = 5200L,
) {
    private var sessionStartedAtMs: Long = 0L
    private var xpTotal: Long = 0L
    private var creditsTotal: Long = 0L
    private var darkonitTotal: Long = 0L
    private var shardsTotal: Long = 0L
    private var palladiumTotal: Long = 0L
    private var uridiumTotal: Long = 0L
    private var killsCount: Long = 0L
    private var boxesCount: Long = 0L
    private var lastKillRewardSeenMs: Long = 0L
    private var lastBoxRewardSeenMs: Long = 0L
    private val recentLineTimestamps = LinkedHashMap<String, Long>()

    @Synchronized
    fun reset(nowMs: Long = System.currentTimeMillis()): EarningsTelemetry {
        sessionStartedAtMs = nowMs
        xpTotal = 0L
        creditsTotal = 0L
        darkonitTotal = 0L
        shardsTotal = 0L
        palladiumTotal = 0L
        uridiumTotal = 0L
        killsCount = 0L
        boxesCount = 0L
        lastKillRewardSeenMs = 0L
        lastBoxRewardSeenMs = 0L
        recentLineTimestamps.clear()
        return snapshotLocked(nowMs)
    }

    @Synchronized
    fun ingest(
        rewards: List<ParsedRewardEvent>,
        killRewardTimestampMs: Long = 0L,
        boxRewardTimestampMs: Long = 0L,
        nowMs: Long = System.currentTimeMillis(),
    ): EarningsTelemetry {
        if (sessionStartedAtMs == 0L) {
            sessionStartedAtMs = nowMs
        }

        // Purge stale dedup entries
        val iter = recentLineTimestamps.entries.iterator()
        while (iter.hasNext()) {
            val entry = iter.next()
            if (nowMs - entry.value > dedupWindowMs * 2L) {
                iter.remove()
            }
        }

        var countedKillRewardInBatch = false
        var countedBoxRewardInBatch = false

        for (ev in rewards) {
            val normKey = "${ev.kind.name}:${ev.amount}:${ev.rawLine.trim().lowercase(Locale.ROOT)}"
            val prevSeen = recentLineTimestamps[normKey]
            if (prevSeen != null && (nowMs - prevSeen) < dedupWindowMs) {
                continue
            }
            recentLineTimestamps[normKey] = nowMs

            when (ev.kind) {
                RewardKind.XP -> {
                    xpTotal += ev.amount
                    countedKillRewardInBatch = true
                }
                RewardKind.CREDITS -> creditsTotal += ev.amount
                RewardKind.DARKONIT -> {
                    darkonitTotal += ev.amount
                    countedBoxRewardInBatch = true
                }
                RewardKind.SHARDS -> {
                    shardsTotal += ev.amount
                    countedBoxRewardInBatch = true
                }
                RewardKind.PALLADIUM -> {
                    palladiumTotal += ev.amount
                    countedBoxRewardInBatch = true
                }
                RewardKind.URIDIUM -> {
                    uridiumTotal += ev.amount
                    countedBoxRewardInBatch = true
                }
            }
        }

        if (killRewardTimestampMs > lastKillRewardSeenMs && (nowMs - lastKillRewardSeenMs >= 1600L || countedKillRewardInBatch)) {
            lastKillRewardSeenMs = killRewardTimestampMs
            if (countedKillRewardInBatch || rewards.any { it.kind == RewardKind.XP || it.kind == RewardKind.CREDITS }) {
                killsCount++
            }
        } else if (countedKillRewardInBatch && nowMs - lastKillRewardSeenMs >= 2000L) {
            lastKillRewardSeenMs = nowMs
            killsCount++
        }

        if (boxRewardTimestampMs > lastBoxRewardSeenMs && (nowMs - lastBoxRewardSeenMs >= 1200L || countedBoxRewardInBatch)) {
            lastBoxRewardSeenMs = boxRewardTimestampMs
            boxesCount++
        } else if (countedBoxRewardInBatch && nowMs - lastBoxRewardSeenMs >= 1400L) {
            lastBoxRewardSeenMs = nowMs
            boxesCount++
        }

        return snapshotLocked(nowMs)
    }

    @Synchronized
    fun recordBoxPickupFallback(nowMs: Long = System.currentTimeMillis()): EarningsTelemetry {
        if (sessionStartedAtMs == 0L) sessionStartedAtMs = nowMs
        if (nowMs - lastBoxRewardSeenMs >= 1400L) {
            lastBoxRewardSeenMs = nowMs
            boxesCount++
        }
        return snapshotLocked(nowMs)
    }

    @Synchronized
    fun snapshot(nowMs: Long = System.currentTimeMillis()): EarningsTelemetry = snapshotLocked(nowMs)

    private fun snapshotLocked(nowMs: Long): EarningsTelemetry {
        val elapsedSec = if (sessionStartedAtMs > 0L) ((nowMs - sessionStartedAtMs) / 1000L).coerceAtLeast(0L) else 0L
        val effectiveHours = (elapsedSec.coerceAtLeast(30L) / 3600.0)
        fun rate(total: Long): Long = if (total <= 0L) 0L else (total / effectiveHours).roundToLong()

        return EarningsTelemetry(
            sessionStartedAtMs = sessionStartedAtMs,
            elapsedSec = elapsedSec,
            xpTotal = xpTotal,
            creditsTotal = creditsTotal,
            darkonitTotal = darkonitTotal,
            shardsTotal = shardsTotal,
            palladiumTotal = palladiumTotal,
            uridiumTotal = uridiumTotal,
            killsCount = killsCount,
            boxesCount = boxesCount,
            xpPerHour = rate(xpTotal),
            creditsPerHour = rate(creditsTotal),
            darkonitPerHour = rate(darkonitTotal),
            shardsPerHour = rate(shardsTotal),
            palladiumPerHour = rate(palladiumTotal),
        )
    }
}
