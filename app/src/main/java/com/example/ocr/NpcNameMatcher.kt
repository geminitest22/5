package com.example.ocr

import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

data class NpcMatchOutcome(
    val target: NpcTargetEntry,
    val editDistance: Int,
    val score: Float,
)

/**
 * Pure-Kotlin fuzzy matcher and ROI gate for matching ML Kit OCR text lines against
 * user-configured NPC names. Handles case-insensitivity, substring matching, and
 * 1–2 character OCR recognition errors on small or moving game text.
 */
object NpcNameMatcher {

    fun normalize(raw: String): String {
        return raw
            .trim()
            .lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}\\s-]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun isInsideRoi(
        centerXNorm: Float,
        centerYNorm: Float,
        marginHorizontal: Float = 0.12f,
        marginVertical: Float = 0.10f,
    ): Boolean {
        val mx = marginHorizontal.coerceIn(0f, 0.40f)
        val my = marginVertical.coerceIn(0f, 0.40f)
        return centerXNorm in mx..(1f - mx) && centerYNorm in my..(1f - my)
    }

    /**
     * Space Aces playfield gate: lets OCR lock onto NPCs as soon as they enter the visible
     * game area (even near edges), while strictly excluding HUD clusters (top-left player bar,
     * top-right radar minimap, left movement joystick, bottom-right fire/ammo buttons).
     */
    fun isInsideSpaceAcesPlayfield(
        centerXNorm: Float,
        centerYNorm: Float,
        marginHorizontal: Float = 0.06f,
        marginVertical: Float = 0.06f,
        minimapLeft: Float = 0.85f,
        minimapTop: Float = 0.04f,
        minimapRight: Float = 0.98f,
        minimapBottom: Float = 0.27f,
        fireButtonX: Float = 0.84f,
        fireButtonY: Float = 0.68f,
    ): Boolean {
        if (!isInsideRoi(centerXNorm, centerYNorm, marginHorizontal, marginVertical)) return false
        // Top-right radar minimap (padded slightly)
        if (centerXNorm in (minimapLeft - 0.015f)..(minimapRight + 0.015f) &&
            centerYNorm in (minimapTop - 0.015f)..(minimapBottom + 0.015f)
        ) {
            return false
        }
        // Top-left player HP strip & floating control bar
        if (centerXNorm <= 0.36f && centerYNorm <= 0.18f) return false
        // Left movement joystick pad
        if (centerXNorm <= 0.22f && centerYNorm >= 0.42f) return false
        // Bottom-right Fire button & laser ammo bar
        if (centerXNorm >= 0.72f && centerYNorm >= 0.54f) return false
        if (centerXNorm >= 0.60f && centerYNorm >= 0.74f) return false
        val dx = centerXNorm - fireButtonX
        val dy = centerYNorm - fireButtonY
        if (dx * dx + dy * dy <= 0.085f * 0.085f) return false
        return true
    }

    /**
     * Memory-efficient Levenshtein edit distance between two normalized strings.
     */
    fun levenshteinDistance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length

        var prev = IntArray(b.length + 1) { it }
        var curr = IntArray(b.length + 1)

        for (i in a.indices) {
            curr[0] = i + 1
            val ca = a[i]
            for (j in b.indices) {
                val cost = if (ca == b[j]) 0 else 1
                curr[j + 1] = min(
                    min(curr[j] + 1, prev[j + 1] + 1),
                    prev[j] + cost,
                )
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[b.length]
    }

    /**
     * Adaptive tolerance avoids false positives on very short names while tolerating
     * 1–2 character OCR errors on typical NPC names.
     */
    fun allowedDistanceFor(targetLength: Int, maxConfigured: Int): Int {
        val cap = maxConfigured.coerceIn(0, 3)
        return when {
            targetLength <= 3 -> 0
            targetLength <= 6 -> min(1, cap)
            else -> min(2, cap)
        }
    }

    fun matchText(
        recognizedRaw: String,
        targets: List<NpcTargetEntry>,
        maxEditDistance: Int = 2,
    ): NpcMatchOutcome? {
        val activeTargets = targets.filter { it.enabled }
        if (activeTargets.isEmpty()) return null

        val recNorm = normalize(recognizedRaw)
        if (recNorm.isEmpty()) return null
        val recTokens = recNorm.split(' ').filter { it.isNotEmpty() }

        var bestOutcome: NpcMatchOutcome? = null

        for (entry in activeTargets) {
            val targetNorm = normalize(entry.name)
            if (targetNorm.isEmpty()) continue

            // 1. Exact or case-insensitive substring match
            if (recNorm == targetNorm || recNorm.contains(targetNorm)) {
                val exactBonus = if (recNorm == targetNorm) 1.0f else 0.96f
                val candidate = NpcMatchOutcome(entry, editDistance = 0, score = exactBonus)
                if (bestOutcome == null || candidate.score > bestOutcome.score) {
                    bestOutcome = candidate
                }
                continue
            }

            // 2. Fuzzy Levenshtein match against full line and sliding word windows
            val targetTokens = targetNorm.split(' ').filter { it.isNotEmpty() }
            val tolerance = allowedDistanceFor(targetNorm.length, maxEditDistance)
            if (tolerance <= 0) continue

            var minDist = Int.MAX_VALUE
            val fullDist = levenshteinDistance(recNorm, targetNorm)
            if (abs(recNorm.length - targetNorm.length) <= tolerance && fullDist < minDist) {
                minDist = fullDist
            }

            val windowSize = targetTokens.size.coerceAtLeast(1)
            if (recTokens.size >= windowSize) {
                for (start in 0..(recTokens.size - windowSize)) {
                    val window = recTokens.subList(start, start + windowSize).joinToString(" ")
                    if (abs(window.length - targetNorm.length) <= tolerance) {
                        val d = levenshteinDistance(window, targetNorm)
                        if (d < minDist) {
                            minDist = d
                        }
                    }
                }
            }

            // Also compare compact no-space form for OCR merging/splitting artifacts (e.g., "Star Boss" vs "StarBoss")
            val compactRec = recNorm.replace(" ", "")
            val compactTarget = targetNorm.replace(" ", "")
            if (abs(compactRec.length - compactTarget.length) <= tolerance) {
                val d = levenshteinDistance(compactRec, compactTarget)
                if (d < minDist) {
                    minDist = d
                }
            }

            if (minDist <= tolerance) {
                val denom = targetNorm.length.coerceAtLeast(1).toFloat()
                val score = (0.90f - (minDist / denom) * 0.45f).coerceIn(0.45f, 0.92f)
                val candidate = NpcMatchOutcome(entry, editDistance = minDist, score = score)
                if (bestOutcome == null ||
                    candidate.editDistance < bestOutcome.editDistance ||
                    (candidate.editDistance == bestOutcome.editDistance && candidate.score > bestOutcome.score)
                ) {
                    bestOutcome = candidate
                }
            }
        }

        return bestOutcome
    }
}
