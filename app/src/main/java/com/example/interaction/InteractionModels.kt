package com.example.interaction

import androidx.compose.runtime.Immutable

enum class InteractionStatus(val label: String) {
    DISABLED("DISABLED"),
    ENABLED_IDLE("READY"),
    ARMED("ARMED"),
    PAUSED("PAUSED"),
    EMERGENCY_STOPPED("E-STOP"),
    ERROR("ERROR"),
}

@Immutable
data class InteractionConfig(
    val gestureDurationMs: Int = 160,
    val movementSensitivity: Float = 1.0f,
    val cooldownMs: Int = 320,
    val minDisplacementPx: Float = 36f,
    val minTargetConfidence: Float = 0.55f,
    val safeMarginFraction: Float = 0.06f,
    val maxSwipeFraction: Float = 0.24f,
)

@Immutable
data class ScreenGestureCommand(
    val startX: Float,
    val startY: Float,
    val endX: Float,
    val endY: Float,
    val durationMs: Long,
    val targetTrackId: Int,
    val targetLabel: String,
    val issuedAtMs: Long,
    val isTap: Boolean = false,
) {
    val displacementPx: Float
        get() = kotlin.math.hypot((endX - startX).toDouble(), (endY - startY).toDouble()).toFloat()
}

@Immutable
data class InteractionTelemetry(
    val status: InteractionStatus = InteractionStatus.DISABLED,
    val enabledInSettings: Boolean = false,
    val serviceConnected: Boolean = false,
    val isGestureInFlight: Boolean = false,
    val dispatchedCount: Long = 0L,
    val completedCount: Long = 0L,
    val cancelledCount: Long = 0L,
    val rejectedCount: Long = 0L,
    val lastDispatchResult: String = "—",
    val lastCommand: ScreenGestureCommand? = null,
    val lastError: String? = null,
    val screenWidthPx: Int = 0,
    val screenHeightPx: Int = 0,
)
