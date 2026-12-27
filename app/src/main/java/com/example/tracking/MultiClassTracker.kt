package com.example.tracking

import com.example.core.ClassificationSource
import com.example.core.DetectedObject
import com.example.core.GameObjectClass
import com.example.core.NormalizedBox
import com.example.core.TrackedObject
import com.example.core.VisualFeatureVector
import com.example.vision.KotlinSceneAnalyzer
import kotlin.math.hypot

/**
 * Multi-class tracker preserving persistent track IDs across frames using velocity-predicted
 * centroid distance, IoU overlap, and class consistency. Automatically promotes long-lived
 * stationary outer-margin boxes to HUD / UI confirmation context.
 */
class MultiClassTracker(
    private val maxAssociationDistance: Float = 0.14f,
    private val positionAlpha: Float = 0.65f,
    private val velocityAlpha: Float = 0.45f,
) {
    private var nextTrackId = 1
    private val tracks = mutableListOf<InternalTrack>()

    private data class InternalTrack(
        val id: Int,
        var box: NormalizedBox,
        var centerX: Float,
        var centerY: Float,
        var radiusNorm: Float,
        var velocityX: Float,
        var velocityY: Float,
        var confidence: Float,
        var circularity: Float,
        var objectClass: GameObjectClass,
        var source: ClassificationSource,
        var motionScore: Float,
        var features: VisualFeatureVector,
        var ageFrames: Int,
        var hits: Int,
        var missedFrames: Int,
        var stationaryFrames: Int,
    ) {
        fun toPublic(): TrackedObject = TrackedObject(
            trackId = id,
            label = "TRK-%02d".format(id),
            box = box,
            centerX = centerX,
            centerY = centerY,
            radiusNorm = radiusNorm,
            velocityX = velocityX,
            velocityY = velocityY,
            confidence = confidence,
            circularity = circularity,
            objectClass = objectClass,
            source = source,
            motionScore = motionScore,
            ageFrames = ageFrames,
            hits = hits,
            missedFrames = missedFrames,
            stationaryFrames = stationaryFrames,
            features = features,
        )
    }

    fun update(
        detections: List<DetectedObject>,
        maxMissedFrames: Int = 4,
    ): List<TrackedObject> {
        val unmatchedTrackIndices = tracks.indices.toMutableSet()
        val unmatchedDetIndices = detections.indices.toMutableSet()

        data class MatchCandidate(val trackIdx: Int, val detIdx: Int, val cost: Float)
        val candidates = ArrayList<MatchCandidate>()

        for (tIdx in tracks.indices) {
            val t = tracks[tIdx]
            val predX = (t.centerX + t.velocityX).coerceIn(0f, 1f)
            val predY = (t.centerY + t.velocityY).coerceIn(0f, 1f)

            for (dIdx in detections.indices) {
                val d = detections[dIdx]
                val dist = hypot(d.centerX - predX, d.centerY - predY)
                val iou = KotlinSceneAnalyzer.computeIoU(t.box, d.box)
                if (dist <= maxAssociationDistance || iou > 0.20f) {
                    val classBonus = if (t.objectClass == d.objectClass) -0.025f else 0f
                    val cost = dist - (iou * 0.08f) + classBonus
                    candidates += MatchCandidate(tIdx, dIdx, cost)
                }
            }
        }

        candidates.sortBy { it.cost }
        for (match in candidates) {
            if (match.trackIdx !in unmatchedTrackIndices || match.detIdx !in unmatchedDetIndices) {
                continue
            }
            unmatchedTrackIndices.remove(match.trackIdx)
            unmatchedDetIndices.remove(match.detIdx)

            val track = tracks[match.trackIdx]
            val det = detections[match.detIdx]
            val rawVx = det.centerX - track.centerX
            val rawVy = det.centerY - track.centerY
            val movedDist = hypot(rawVx, rawVy)

            track.velocityX = track.velocityX * (1f - velocityAlpha) + rawVx * velocityAlpha
            track.velocityY = track.velocityY * (1f - velocityAlpha) + rawVy * velocityAlpha
            track.centerX = track.centerX * (1f - positionAlpha) + det.centerX * positionAlpha
            track.centerY = track.centerY * (1f - positionAlpha) + det.centerY * positionAlpha
            track.radiusNorm = det.radiusNorm
            track.box = det.box
            track.confidence = track.confidence * 0.35f + det.confidence * 0.65f
            track.circularity = det.circularity
            track.motionScore = det.motionScore
            track.features = det.features
            track.ageFrames += 1
            track.hits += 1
            track.missedFrames = 0

            // Always let LEARNED labels override immediately; otherwise update smoothly
            if (det.source == ClassificationSource.LEARNED || track.source != ClassificationSource.LEARNED || det.confidence >= track.confidence) {
                track.objectClass = det.objectClass
                track.source = det.source
            }

            if (movedDist < 0.006f) {
                track.stationaryFrames += 1
            } else {
                track.stationaryFrames = 0
            }
        }

        val iterator = tracks.iterator()
        var idx = 0
        while (iterator.hasNext()) {
            val track = iterator.next()
            if (idx in unmatchedTrackIndices) {
                track.ageFrames += 1
                track.missedFrames += 1
                track.centerX = (track.centerX + track.velocityX * 0.55f).coerceIn(0f, 1f)
                track.centerY = (track.centerY + track.velocityY * 0.55f).coerceIn(0f, 1f)
                track.velocityX *= 0.7f
                track.velocityY *= 0.7f
                if (track.missedFrames > maxMissedFrames) {
                    iterator.remove()
                }
            }
            idx++
        }

        for (dIdx in unmatchedDetIndices) {
            val det = detections[dIdx]
            tracks += InternalTrack(
                id = nextTrackId++,
                box = det.box,
                centerX = det.centerX,
                centerY = det.centerY,
                radiusNorm = det.radiusNorm,
                velocityX = 0f,
                velocityY = 0f,
                confidence = det.confidence,
                circularity = det.circularity,
                objectClass = det.objectClass,
                source = det.source,
                motionScore = det.motionScore,
                features = det.features,
                ageFrames = 1,
                hits = 1,
                missedFrames = 0,
                stationaryFrames = 0,
            )
        }

        return tracks.map { it.toPublic() }
    }

    fun overrideTrackLabel(trackId: Int, newClass: GameObjectClass) {
        tracks.firstOrNull { it.id == trackId }?.let {
            it.objectClass = newClass
            it.source = ClassificationSource.LEARNED
            it.confidence = maxOf(it.confidence, 0.88f)
        }
    }

    fun removeTrack(trackId: Int) {
        tracks.removeAll { it.id == trackId }
    }

    fun reset() {
        tracks.clear()
        nextTrackId = 1
    }
}
