package com.example.tracking

import com.example.core.AssistantMode
import com.example.core.GameObjectClass
import com.example.core.TargetLock
import com.example.core.TrackedObject
import com.example.core.VisionConfig
import kotlin.math.atan2
import kotlin.math.hypot

data class TargetSelectionResult(
    val rankedTracks: List<TrackedObject>,
    val lockedTarget: TargetLock?,
    val detectedShipAnchorX: Float?,
    val detectedShipAnchorY: Float?,
)

/**
 * Ranks tracked game objects and locks onto the nearest collectible sphere relative to
 * the autonomously detected [GameObjectClass.PLAYER_SHIP] (or fallback anchor reticle).
 */
object TargetSelector {

    fun select(
        tracks: List<TrackedObject>,
        config: VisionConfig,
        mode: AssistantMode,
        manualPinnedTrackId: Int? = null,
    ): TargetSelectionResult {
        if (tracks.isEmpty()) {
            return TargetSelectionResult(emptyList(), null, null, null)
        }

        val detectedShip = tracks
            .filter { it.objectClass == GameObjectClass.PLAYER_SHIP && it.missedFrames == 0 }
            .maxByOrNull { it.confidence + ((it.hits - 1).coerceIn(0, 4) * 0.05f) }

        val usedAutoShip = config.useAutoShipAnchor && detectedShip != null
        val anchorX = if (usedAutoShip) detectedShip.centerX else config.anchorX
        val anchorY = if (usedAutoShip) detectedShip.centerY else config.anchorY

        val scored = tracks.map { track ->
            val dx = track.centerX - anchorX
            val dy = track.centerY - anchorY
            val distance = hypot(dx, dy).coerceIn(0f, 1.42f)

            val priority = if (track.objectClass.isCollectible) {
                val proximityScore = (1f - (distance / 1.15f)).coerceIn(0f, 1f)
                val classBonus = if (track.objectClass == GameObjectClass.WHITE_SPHERE) {
                    config.whitePriorityBonus
                } else {
                    0f
                }
                val stabilityBonus = ((track.hits - 1).coerceIn(0, 4) / 4f) * 0.08f
                val occludedPenalty = if (track.missedFrames > 0) 0.12f * track.missedFrames else 0f

                (
                    proximityScore * config.distanceWeight +
                        track.confidence * config.confidenceWeight +
                        classBonus +
                        stabilityBonus -
                        occludedPenalty
                    ).coerceIn(0f, 1f)
            } else {
                // Non-collectibles still expose confidence so users can inspect & correct them
                (track.confidence * 0.35f).coerceIn(0f, 0.35f)
            }

            track.copy(
                priorityScore = priority,
                distanceFromAnchor = distance,
            )
        }.sortedWith(
            compareByDescending<TrackedObject> { it.objectClass.isCollectible }
                .thenByDescending { it.priorityScore }
                .thenByDescending { it.confidence }
        )

        val pinnedTrack = manualPinnedTrackId?.let { id -> scored.firstOrNull { it.trackId == id } }
        val chosen = when {
            pinnedTrack != null -> pinnedTrack
            mode == AssistantMode.ASSISTED ->
                scored.firstOrNull { it.objectClass.isCollectible && it.missedFrames == 0 }
                    ?: scored.firstOrNull { it.objectClass.isCollectible }
            else -> null
        }

        val isManualPin = pinnedTrack != null
        val lock = chosen?.let { target ->
            val dx = target.centerX - anchorX
            val dy = target.centerY - anchorY
            val distance = hypot(dx, dy)
            val rawAngle = Math.toDegrees(atan2(dx.toDouble(), (-dy).toDouble())).toFloat()
            val normalizedBearing = if (rawAngle < 0f) rawAngle + 360f else rawAngle
            TargetLock(
                trackId = target.trackId,
                label = target.label,
                objectClass = target.objectClass,
                targetX = target.centerX,
                targetY = target.centerY,
                distanceNorm = distance,
                deltaX = dx,
                deltaY = dy,
                bearingDegrees = normalizedBearing,
                confidence = target.confidence,
                priorityScore = target.priorityScore,
                isManualPin = isManualPin,
                usedAutoShipAnchor = usedAutoShip,
            )
        }

        val marked = scored.map { track ->
            track.copy(isLockedTarget = lock != null && track.trackId == lock.trackId)
        }
        return TargetSelectionResult(
            rankedTracks = marked,
            lockedTarget = lock,
            detectedShipAnchorX = detectedShip?.centerX,
            detectedShipAnchorY = detectedShip?.centerY,
        )
    }

    fun formatBearingLabel(bearingDegrees: Float): String {
        val norm = ((bearingDegrees % 360f) + 360f) % 360f
        return "${norm.toInt()}°"
    }
}
