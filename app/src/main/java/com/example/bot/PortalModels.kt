package com.example.bot

import androidx.compose.runtime.Immutable

enum class PortalSource(val shortTag: String) {
    VISION_RING("UZAY"),
    MINIMAP_MARKER("RADAR"),
    OCR_CUE("OCR"),
}

@Immutable
data class PortalDetection(
    val id: String,
    val centerX: Float,
    val centerY: Float,
    val radiusNorm: Float,
    val confidence: Float,
    val source: PortalSource,
    val destinationLabel: String? = null,
    val minimapU: Float? = null,
    val minimapV: Float? = null,
    val detectedAtMs: Long = 0L,
)

@Immutable
data class JumpPromptDetection(
    val label: String,
    val centerX: Float,
    val centerY: Float,
    val destinationMap: String? = null,
    val detectedAtMs: Long = 0L,
)
