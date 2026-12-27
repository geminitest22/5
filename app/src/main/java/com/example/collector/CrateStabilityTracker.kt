package com.example.collector

import com.example.bot.BonusBoxHit
import kotlin.math.hypot

/**
 * Multi-frame stability filter guaranteeing that single-frame flashes, stars, nebula sparkles,
 * or transient artifacts are NEVER accepted as valid Bonus or Hediye boxes.
 *
 * A candidate is emitted as confirmed ONLY after appearing in the same region for at least
 * [minConsecutiveFrames] consecutive frames (default: 3).
 */
class CrateStabilityTracker(
    private val minConsecutiveFrames: Int = 3,
    private val matchRadiusNorm: Float = 0.085f,
    private val maxMissedFrames: Int = 1,
) {
    private data class TrackedCandidate(
        var lastHit: BonusBoxHit,
        var consecutiveHits: Int,
        var missedFrames: Int,
    )

    private val tracks = ArrayList<TrackedCandidate>(12)

    fun update(rawCandidates: List<BonusBoxHit>): List<BonusBoxHit> {
        val matchedTrackIndices = BooleanArray(tracks.size)
        val matchedCandidateIndices = BooleanArray(rawCandidates.size)

        // Greedy nearest-neighbor matching (same crate kind required)
        for (cIdx in rawCandidates.indices) {
            val cand = rawCandidates[cIdx]
            var bestIdx = -1
            var bestDist = matchRadiusNorm.toDouble()
            for (tIdx in tracks.indices) {
                if (matchedTrackIndices[tIdx]) continue
                val t = tracks[tIdx]
                if (t.lastHit.kind != cand.kind) continue
                val dist = hypot(
                    (cand.centerX - t.lastHit.centerX).toDouble(),
                    (cand.centerY - t.lastHit.centerY).toDouble(),
                )
                if (dist <= bestDist) {
                    bestDist = dist
                    bestIdx = tIdx
                }
            }
            if (bestIdx >= 0) {
                matchedTrackIndices[bestIdx] = true
                matchedCandidateIndices[cIdx] = true
                val track = tracks[bestIdx]
                track.lastHit = cand
                track.consecutiveHits++
                track.missedFrames = 0
            }
        }

        // Age unmatched tracks and prune stale ones
        val iter = tracks.iterator()
        var idx = 0
        while (iter.hasNext()) {
            val track = iter.next()
            if (!matchedTrackIndices[idx]) {
                track.missedFrames++
                if (track.missedFrames > maxMissedFrames) {
                    iter.remove()
                }
            }
            idx++
        }

        // Register brand-new candidates (require consecutive confirmation before emission)
        for (cIdx in rawCandidates.indices) {
            if (!matchedCandidateIndices[cIdx]) {
                tracks += TrackedCandidate(
                    lastHit = rawCandidates[cIdx],
                    consecutiveHits = 1,
                    missedFrames = 0,
                )
            }
        }

        return tracks
            .filter { it.missedFrames == 0 && it.consecutiveHits >= minConsecutiveFrames }
            .map { it.lastHit }
            .sortedBy { hit ->
                hypot((hit.centerX - 0.5f).toDouble(), (hit.centerY - 0.5f).toDouble())
            }
    }

    fun reset() {
        tracks.clear()
    }
}
