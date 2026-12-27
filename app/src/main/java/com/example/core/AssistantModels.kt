package com.example.core

import androidx.compose.runtime.Immutable

enum class AssistantMode(val displayName: String) {
    MANUAL("Manual"),
    ASSISTED("Assisted"),
}

enum class CaptureStatus(val label: String) {
    IDLE("STANDBY"),
    REQUESTING_PERMISSION("AWAITING PERMISSION"),
    CAPTURING("CAPTURING"),
    PAUSED("PAUSED"),
    ANALYZING_PHOTO("PHOTO ANALYSIS"),
    ERROR("ERROR"),
}

enum class GameObjectClass(
    val shortLabel: String,
    val displayName: String,
    val isCollectible: Boolean,
) {
    PLAYER_SHIP("SHIP", "Player Ship", false),
    WHITE_SPHERE("WHITE", "White Sphere", true),
    GRAY_SPHERE("GRAY", "Gray Sphere", true),
    ENEMY("ENEMY", "Enemy", false),
    OBSTACLE("OBST", "Obstacle", false),
    UI_ELEMENT("HUD", "UI Element", false),
    UNKNOWN("UNK", "Unknown", false),
}

enum class ClassificationSource(val badge: String) {
    HEURISTIC("HEUR"),
    LEARNED("LRN"),
    HYBRID("HYB"),
}

enum class VisionEngineType(val label: String) {
    OPENCV("OPENCV 4.12"),
    KOTLIN_FALLBACK("KOTLIN FALLBACK"),
    INITIALIZING("INIT"),
}

@Immutable
data class NormalizedBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f
    val radius: Float get() = (width + height) * 0.25f
}

/**
 * Compact 12-D normalized visual descriptor extracted from each detected object contour.
 * Used by both heuristic classification and on-device k-NN online learning from user corrections.
 */
@Immutable
data class VisualFeatureVector(
    val normArea: Float,
    val aspectRatio: Float,
    val rectFillRatio: Float,
    val circularity: Float,
    val meanLuminance: Float,
    val meanSaturation: Float,
    val hueCos: Float,
    val hueSin: Float,
    val edgeDensity: Float,
    val verticalSymmetry: Float,
    val radialHighlight: Float,
    val centerY: Float,
) {
    fun toFloatArray(): FloatArray = floatArrayOf(
        normArea,
        aspectRatio,
        rectFillRatio,
        circularity,
        meanLuminance,
        meanSaturation,
        hueCos,
        hueSin,
        edgeDensity,
        verticalSymmetry,
        radialHighlight,
        centerY,
    )

    companion object {
        const val DIM = 12
        fun fromFloatArray(values: FloatArray): VisualFeatureVector {
            require(values.size >= DIM) { "Expected $DIM feature values" }
            return VisualFeatureVector(
                normArea = values[0],
                aspectRatio = values[1],
                rectFillRatio = values[2],
                circularity = values[3],
                meanLuminance = values[4],
                meanSaturation = values[5],
                hueCos = values[6],
                hueSin = values[7],
                edgeDensity = values[8],
                verticalSymmetry = values[9],
                radialHighlight = values[10],
                centerY = values[11],
            )
        }
    }
}

@Immutable
data class LearnedPrototype(
    val id: Long,
    val label: GameObjectClass,
    val isNegativeSuppression: Boolean,
    val features: VisualFeatureVector,
    val createdAtMs: Long,
    val sourceNote: String = "user_correction",
)

@Immutable
data class DetectedObject(
    val box: NormalizedBox,
    val centerX: Float,
    val centerY: Float,
    val radiusNorm: Float,
    val objectClass: GameObjectClass,
    val confidence: Float,
    val circularity: Float,
    val fillRatio: Float,
    val meanLuminance: Float,
    val motionScore: Float,
    val pixelArea: Int,
    val source: ClassificationSource,
    val features: VisualFeatureVector,
)

@Immutable
data class TrackedObject(
    val trackId: Int,
    val label: String,
    val box: NormalizedBox,
    val centerX: Float,
    val centerY: Float,
    val radiusNorm: Float,
    val velocityX: Float,
    val velocityY: Float,
    val confidence: Float,
    val circularity: Float,
    val objectClass: GameObjectClass,
    val source: ClassificationSource,
    val motionScore: Float,
    val ageFrames: Int,
    val hits: Int,
    val missedFrames: Int,
    val stationaryFrames: Int,
    val features: VisualFeatureVector,
    val priorityScore: Float = 0f,
    val distanceFromAnchor: Float = 0f,
    val isLockedTarget: Boolean = false,
)

@Immutable
data class TargetLock(
    val trackId: Int,
    val label: String,
    val objectClass: GameObjectClass,
    val targetX: Float,
    val targetY: Float,
    val distanceNorm: Float,
    val deltaX: Float,
    val deltaY: Float,
    val bearingDegrees: Float,
    val confidence: Float,
    val priorityScore: Float,
    val isManualPin: Boolean,
    val usedAutoShipAnchor: Boolean,
)

@Immutable
data class DetectionStats(
    val framesProcessed: Long = 0L,
    val totalDetections: Long = 0L,
    val playerShipDetections: Long = 0L,
    val whiteOrbsDetected: Long = 0L,
    val graySpheresDetected: Long = 0L,
    val enemiesDetected: Long = 0L,
    val obstaclesDetected: Long = 0L,
    val uiElementsDetected: Long = 0L,
    val currentFps: Float = 0f,
    val lastProcessingMs: Float = 0f,
    val avgProcessingMs: Float = 0f,
    val activeTracks: Int = 0,
    val sourceWidth: Int = 0,
    val sourceHeight: Int = 0,
    val analysisWidth: Int = 0,
    val analysisHeight: Int = 0,
    val sessionStartedAtMs: Long = 0L,
    val engineType: VisionEngineType = VisionEngineType.INITIALIZING,
    val learnedPrototypeCount: Int = 0,
    val suppressedPrototypeCount: Int = 0,
)

@Immutable
data class VisionConfig(
    val analysisWidth: Int = 320,
    val targetFps: Int = 12,
    val minGrayLuminance: Int = 88,
    val whiteLuminanceThreshold: Int = 200,
    val maxColorSaturation: Float = 0.26f,
    val minConfidence: Float = 0.46f,
    val minRadiusNorm: Float = 0.016f,
    val maxRadiusNorm: Float = 0.18f,
    val anchorX: Float = 0.5f,
    val anchorY: Float = 0.72f,
    val useAutoShipAnchor: Boolean = true,
    val distanceWeight: Float = 0.58f,
    val confidenceWeight: Float = 0.27f,
    val whitePriorityBonus: Float = 0.15f,
    val maxMissedFrames: Int = 4,
    val showBoundingBoxes: Boolean = true,
    val showLabels: Boolean = true,
    val showVelocityVectors: Boolean = true,
    val showAnchorAndVector: Boolean = true,
    val showDetectionMask: Boolean = false,
    val showUiElements: Boolean = true,
    val autoLaunchGameOnStart: Boolean = false,
)

@Immutable
data class FrameAnalysisSnapshot(
    val frameIndex: Long = 0L,
    val timestampMs: Long = 0L,
    val aspectRatio: Float = 9f / 16f,
    val trackedObjects: List<TrackedObject> = emptyList(),
    val lockedTarget: TargetLock? = null,
    val detectedShipAnchorX: Float? = null,
    val detectedShipAnchorY: Float? = null,
    val processingMs: Float = 0f,
    val isFromPhoto: Boolean = false,
    val engineType: VisionEngineType = VisionEngineType.INITIALIZING,
)

enum class AppTab(val label: String) {
    HUD("HUD"),
    TARGETS("Targets"),
    VISION("Vision"),
    SYSTEM("System"),
}
