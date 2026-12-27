package com.example.vision

import com.example.core.ClassificationSource
import com.example.core.GameObjectClass
import com.example.core.LearnedPrototype
import com.example.core.VisionConfig
import com.example.core.VisualFeatureVector
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

data class ClassificationDecision(
    val objectClass: GameObjectClass,
    val confidence: Float,
    val source: ClassificationSource,
    val suppressed: Boolean = false,
)

/**
 * Pure-Kotlin online visual classifier combining:
 * 1. Multi-class cold-start computer-vision heuristics (geometry, HSV, symmetry, radial shading, edge density, motion).
 * 2. Weighted k-NN visual prototype learning populated by real user corrections on live gameplay frames.
 * 3. Negative suppression prototypes so misidentified background noise stops recurring.
 *
 * Thread-safe for concurrent reads from the MediaProjection analysis thread and writes from the UI thread.
 */
class VisualPrototypeLearner(
    initialPrototypes: List<LearnedPrototype> = emptyList(),
) {
    private val prototypes = CopyOnWriteArrayList<LearnedPrototype>(initialPrototypes)
    @Volatile private var nextId: Long = (initialPrototypes.maxOfOrNull { it.id } ?: 0L) + 1L

    fun getPrototypes(): List<LearnedPrototype> = prototypes.toList()

    fun positiveCount(): Int = prototypes.count { !it.isNegativeSuppression }

    fun suppressionCount(): Int = prototypes.count { it.isNegativeSuppression }

    fun recordCorrection(
        features: VisualFeatureVector,
        label: GameObjectClass,
        isNegativeSuppression: Boolean = false,
        sourceNote: String = "user_correction",
    ): LearnedPrototype {
        val sample = LearnedPrototype(
            id = nextId++,
            label = label,
            isNegativeSuppression = isNegativeSuppression,
            features = features,
            createdAtMs = System.currentTimeMillis(),
            sourceNote = sourceNote,
        )
        prototypes.add(sample)
        // Keep memory bounded while retaining most recent user corrections
        while (prototypes.size > MAX_PROTOTYPES) {
            prototypes.removeAt(0)
        }
        return sample
    }

    fun removePrototype(id: Long) {
        prototypes.removeAll { it.id == id }
    }

    fun clearAll() {
        prototypes.clear()
    }

    fun replaceAll(newPrototypes: List<LearnedPrototype>) {
        prototypes.clear()
        prototypes.addAll(newPrototypes)
        nextId = (newPrototypes.maxOfOrNull { it.id } ?: 0L) + 1L
    }

    fun classify(
        features: VisualFeatureVector,
        motionScore: Float,
        config: VisionConfig,
    ): ClassificationDecision {
        val heuristic = classifyHeuristic(features, motionScore, config)
        val snapshot = prototypes.toList()
        if (snapshot.isEmpty()) {
            return heuristic
        }

        // Compute weighted Gaussian kernel similarity to all learned prototypes
        val classVotes = HashMap<GameObjectClass, Float>()
        var bestPositiveSim = 0f
        var bestPositiveClass: GameObjectClass? = null
        var bestNegativeSim = 0f

        val query = features.toFloatArray()
        for (proto in snapshot) {
            val sim = weightedSimilarity(query, proto.features.toFloatArray())
            if (proto.isNegativeSuppression) {
                if (sim > bestNegativeSim) bestNegativeSim = sim
            } else {
                if (sim >= MIN_LEARNED_SIMILARITY) {
                    val voteWeight = sim * sim
                    classVotes[proto.label] = (classVotes[proto.label] ?: 0f) + voteWeight
                }
                if (sim > bestPositiveSim) {
                    bestPositiveSim = sim
                    bestPositiveClass = proto.label
                }
            }
        }

        // Negative suppression prototype overrides false positives when strongly matched
        if (bestNegativeSim >= 0.80f && bestNegativeSim > bestPositiveSim + 0.05f) {
            return ClassificationDecision(
                objectClass = GameObjectClass.UNKNOWN,
                confidence = 0f,
                source = ClassificationSource.LEARNED,
                suppressed = true,
            )
        }

        val topVote = classVotes.maxByOrNull { it.value }
        return when {
            topVote != null && bestPositiveSim >= 0.78f -> {
                val learnedConf = (0.62f + (bestPositiveSim - 0.78f) * 1.65f).coerceIn(0.55f, 0.99f)
                ClassificationDecision(
                    objectClass = topVote.key,
                    confidence = learnedConf,
                    source = ClassificationSource.LEARNED,
                )
            }
            topVote != null && bestPositiveClass != null && bestPositiveSim >= MIN_LEARNED_SIMILARITY -> {
                if (topVote.key == heuristic.objectClass) {
                    ClassificationDecision(
                        objectClass = heuristic.objectClass,
                        confidence = (heuristic.confidence * 0.65f + bestPositiveSim * 0.40f).coerceIn(0f, 0.99f),
                        source = ClassificationSource.HYBRID,
                    )
                } else {
                    val blendedConf = (bestPositiveSim * 0.85f).coerceIn(0.45f, 0.92f)
                    ClassificationDecision(
                        objectClass = topVote.key,
                        confidence = blendedConf,
                        source = ClassificationSource.HYBRID,
                    )
                }
            }
            else -> heuristic
        }
    }

    /**
     * Multi-class cold-start heuristic classifier. Works autonomously with zero prior training
     * samples or hardcoded coordinates; user corrections refine and override it online.
     */
    fun classifyHeuristic(
        f: VisualFeatureVector,
        motionScore: Float,
        config: VisionConfig,
    ): ClassificationDecision {
        val whiteLumNorm = (config.whiteLuminanceThreshold / 255f).coerceIn(0.62f, 0.96f)
        val minGrayNorm = (config.minGrayLuminance / 255f).coerceIn(0.18f, 0.75f)
        val isAchromatic = f.meanSaturation <= config.maxColorSaturation
        val isMarginZone = f.centerY <= 0.14f || f.centerY >= 0.88f

        // 1. Stationary rectangular HUD / UI elements (bars, buttons, score boxes)
        val uiScore = (
            (if (f.rectFillRatio >= 0.76f) 0.34f else 0f) +
                (if (isMarginZone) 0.30f else 0f) +
                (if (f.edgeDensity >= 0.24f) 0.20f else 0f) +
                (if (motionScore <= 0.08f) 0.16f else 0f)
            ).coerceIn(0f, 0.98f)
        val looksLikeBar = f.aspectRatio < 0.45f && f.rectFillRatio > 0.72f
        if ((uiScore >= 0.68f && f.circularity < 0.78f) || (looksLikeBar && isMarginZone)) {
            return ClassificationDecision(
                objectClass = GameObjectClass.UI_ELEMENT,
                confidence = maxOf(uiScore, 0.62f).coerceIn(0f, 0.96f),
                source = ClassificationSource.HEURISTIC,
            )
        }

        // 2. Gray & White Collectible Spheres (low saturation, high circularity, disk fill ~0.785)
        if (isAchromatic && f.meanLuminance >= minGrayNorm && f.aspectRatio >= 0.62f && f.circularity >= 0.56f) {
            val diskFillScore = (1f - abs(f.rectFillRatio - 0.785f) / 0.34f).coerceIn(0f, 1f)
            val aspectScore = ((f.aspectRatio - 0.55f) / 0.45f).coerceIn(0f, 1f)
            val achromScore = (1f - f.meanSaturation).coerceIn(0f, 1f)
            val sphereConf = (
                0.30f * f.circularity +
                    0.24f * diskFillScore +
                    0.18f * aspectScore +
                    0.12f * f.radialHighlight +
                    0.10f * achromScore +
                    0.06f * (1f - f.edgeDensity).coerceIn(0f, 1f)
                ).coerceIn(0f, 0.99f)

            if (sphereConf >= config.minConfidence * 0.85f) {
                val sphereClass = if (f.meanLuminance >= whiteLumNorm) {
                    GameObjectClass.WHITE_SPHERE
                } else {
                    GameObjectClass.GRAY_SPHERE
                }
                return ClassificationDecision(
                    objectClass = sphereClass,
                    confidence = sphereConf,
                    source = ClassificationSource.HEURISTIC,
                )
            }
        }

        // 3. Player Spaceship (symmetric cool/cyan/white hull, mid-lower playfield prior, sharp nose)
        // Hue cos/sin encodes angle: cool cyan/blue has hueSin ~ 0.0..0.45, hueCos ~ 0.0..0.6
        val coolOrWhiteHull = f.meanSaturation <= 0.68f && f.meanLuminance >= 0.42f && f.hueCos <= 0.72f
        val shipScore = (
            (if (f.verticalSymmetry >= 0.66f) 0.30f else f.verticalSymmetry * 0.25f) +
                (if (coolOrWhiteHull) 0.22f else 0f) +
                (if (f.rectFillRatio in 0.34f..0.72f) 0.18f else 0f) +
                (if (f.circularity in 0.28f..0.72f) 0.14f else 0f) +
                (if (f.centerY in 0.45f..0.88f) 0.10f else 0f) +
                (if (f.normArea in 0.002f..0.045f) 0.08f else 0f)
            ).coerceIn(0f, 0.96f)

        // 4. Enemies (warm/red/orange/magenta saturated signatures OR sharp moving hostile silhouettes)
        val warmHue = f.meanSaturation >= 0.34f && f.hueCos >= 0.64f
        val brightSaturatedHazard = f.meanSaturation >= 0.48f && f.meanLuminance >= 0.32f
        val enemyScore = (
            (if (warmHue) 0.38f else if (brightSaturatedHazard) 0.24f else 0f) +
                (if (f.circularity < 0.76f) 0.18f else 0f) +
                (if (f.edgeDensity >= 0.10f) 0.12f else 0f) +
                (if (motionScore > 0.08f) 0.16f else 0.05f) +
                (if (f.centerY < 0.78f) 0.10f else 0f)
            ).coerceIn(0f, 0.96f)

        // 5. Obstacles (asteroids, jagged rocks, debris, dark rugged low-circularity contours)
        val ruggedContour = f.circularity < 0.64f && f.rectFillRatio in 0.38f..0.82f
        val obstacleScore = (
            (if (ruggedContour) 0.32f else 0f) +
                (if (f.verticalSymmetry < 0.64f) 0.22f else 0f) +
                (if (f.meanLuminance < 0.62f && f.meanSaturation < 0.42f) 0.24f else 0f) +
                (if (f.normArea >= 0.004f) 0.12f else 0f) +
                (if (f.edgeDensity >= 0.12f) 0.10f else 0f)
            ).coerceIn(0f, 0.95f)

        val winner = listOf(
            GameObjectClass.PLAYER_SHIP to shipScore,
            GameObjectClass.ENEMY to enemyScore,
            GameObjectClass.OBSTACLE to obstacleScore,
        ).maxBy { it.second }

        return if (winner.second >= config.minConfidence * 0.90f) {
            ClassificationDecision(
                objectClass = winner.first,
                confidence = winner.second,
                source = ClassificationSource.HEURISTIC,
            )
        } else {
            ClassificationDecision(
                objectClass = GameObjectClass.UNKNOWN,
                confidence = winner.second.coerceAtLeast(0.25f),
                source = ClassificationSource.HEURISTIC,
            )
        }
    }

    companion object {
        private const val MAX_PROTOTYPES = 180
        private const val MIN_LEARNED_SIMILARITY = 0.66f

        // Per-feature weights tuned for game sprites (color + shape + edge + shading matter most)
        private val FEATURE_WEIGHTS = floatArrayOf(
            0.70f, // normArea
            1.15f, // aspectRatio
            1.25f, // rectFillRatio
            1.35f, // circularity
            1.30f, // meanLuminance
            1.45f, // meanSaturation
            1.40f, // hueCos
            1.40f, // hueSin
            0.95f, // edgeDensity
            1.10f, // verticalSymmetry
            1.05f, // radialHighlight
            0.35f, // centerY (low weight so learned objects recognize anywhere on screen!)
        )

        fun weightedSimilarity(a: FloatArray, b: FloatArray): Float {
            var sumSq = 0f
            var weightSum = 0f
            val n = minOf(a.size, b.size, FEATURE_WEIGHTS.size)
            for (i in 0 until n) {
                val w = FEATURE_WEIGHTS[i]
                val d = a[i] - b[i]
                sumSq += w * d * d
                weightSum += w
            }
            if (weightSum <= 0f) return 0f
            val rmse = sqrt(sumSq / weightSum)
            // Smooth RBF kernel mapping distance -> [0, 1] similarity
            return exp(-rmse * 5.2f).coerceIn(0f, 1f)
        }
    }
}
