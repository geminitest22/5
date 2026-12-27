package com.example.ai

import androidx.compose.runtime.Immutable

enum class AiPerformanceTier(
    val label: String,
    val badge: String,
    val recommendedOcrIntervalMs: Int,
    val recommendedVisionWidth: Int,
    val recommendedCaptureMaxEdge: Int,
    val recommendedTargetFps: Int,
    val recommendedGpuBlur: Boolean,
) {
    FLAGSHIP_NPU(
        label = "Flagship NPU / GPU Turbo",
        badge = "TURBO",
        recommendedOcrIntervalMs = 115,
        recommendedVisionWidth = 480,
        recommendedCaptureMaxEdge = 1600,
        recommendedTargetFps = 18,
        recommendedGpuBlur = true,
    ),
    BALANCED(
        label = "Dengeli Mobil AI",
        badge = "DENGELİ",
        recommendedOcrIntervalMs = 180,
        recommendedVisionWidth = 320,
        recommendedCaptureMaxEdge = 1280,
        recommendedTargetFps = 12,
        recommendedGpuBlur = true,
    ),
    EFFICIENT(
        label = "Verimli / Temel",
        badge = "ECO",
        recommendedOcrIntervalMs = 260,
        recommendedVisionWidth = 240,
        recommendedCaptureMaxEdge = 960,
        recommendedTargetFps = 8,
        recommendedGpuBlur = false,
    ),
}

@Immutable
data class AiHardwareProfile(
    val socManufacturer: String = "Bilinmiyor",
    val socModel: String = "Bilinmiyor",
    val deviceHardware: String = "Bilinmiyor",
    val cpuCores: Int = 4,
    val totalRamGb: Float = 4f,
    val primaryAbi: String = "arm64-v8a",
    val isDimensity9500Class: Boolean = false,
    val isMediaTekDimensity: Boolean = false,
    val hasNnapiSupport: Boolean = false,
    val hasRenderEffectBlur: Boolean = false,
    val hasVulkanCompute: Boolean = false,
    val hasArm64Neon: Boolean = true,
    val tier: AiPerformanceTier = AiPerformanceTier.BALANCED,
) {
    val shortChipLabel: String
        get() = when {
            isDimensity9500Class -> "Dimensity 9500"
            isMediaTekDimensity && socModel.isNotBlank() -> socModel
            socModel.isNotBlank() && socModel != "Bilinmiyor" -> socModel
            deviceHardware.isNotBlank() && deviceHardware != "Bilinmiyor" -> deviceHardware
            else -> "ARM64 AI"
        }

    val compactBadge: String
        get() = when {
            isDimensity9500Class -> "D9500 • ${tier.badge}"
            isMediaTekDimensity -> "DM • ${tier.badge}"
            else -> "AI • ${tier.badge}"
        }
}

@Immutable
data class AiConfig(
    val aiEnabled: Boolean = true,
    val adaptiveTurboEnabled: Boolean = true,
    val predictiveFleeEnabled: Boolean = true,
    val radiationVisionEnabled: Boolean = true,
    val smartSectorEnabled: Boolean = true,
    val autoLaserAdviceEnabled: Boolean = true,
    val liquidGlassBlurEnabled: Boolean = true,
) {
    fun hasAnyActiveAiFeature(): Boolean =
        aiEnabled && (
            adaptiveTurboEnabled ||
                predictiveFleeEnabled ||
                radiationVisionEnabled ||
                smartSectorEnabled ||
                autoLaserAdviceEnabled
            )

    companion object {
        fun userSelectableInitial(): AiConfig = AiConfig(
            aiEnabled = false,
            adaptiveTurboEnabled = false,
            predictiveFleeEnabled = false,
            radiationVisionEnabled = false,
            smartSectorEnabled = false,
            autoLaserAdviceEnabled = false,
            liquidGlassBlurEnabled = true,
        )
    }
}

@Immutable
data class RadiationBorderTelemetry(
    val overallRisk: Float = 0f,
    val leftEdge: Float = 0f,
    val rightEdge: Float = 0f,
    val topEdge: Float = 0f,
    val bottomEdge: Float = 0f,
    val isDanger: Boolean = false,
    val escapeVectorX: Float = 0f,
    val escapeVectorY: Float = 0f,
    val detectedAtMs: Long = 0L,
)

@Immutable
data class NpcCombatStat(
    val npcName: String,
    val killCount: Int,
    val avgKillSeconds: Float,
    val lastKillSeconds: Float,
    val recommendedAmmoSlot: Int,
)

@Immutable
data class AiRecommendation(
    val title: String,
    val detail: String,
    val severity: Int = 0, // 0 = info, 1 = optimize, 2 = warning
)

@Immutable
data class AiTelemetry(
    val activeModeLabel: String = "Hazır",
    val hpDrainRatePerSec: Float = 0f,
    val predictedFleeHpPercent: Int = 35,
    val radiationRisk: Float = 0f,
    val radiationDangerActive: Boolean = false,
    val escapeVectorX: Float = 0f,
    val escapeVectorY: Float = 0f,
    val preferredWaypointIndex: Int? = null,
    val sectorScores: List<Float> = List(7) { 1f },
    val killsTracked: Int = 0,
    val avgKillSeconds: Float = 0f,
    val recommendedAmmoSlot: Int = 1,
    val recommendedOrbitScale: Float = 0.65f,
    val lastAiCycleMs: Float = 0f,
    val npcStats: List<NpcCombatStat> = emptyList(),
    val recommendations: List<AiRecommendation> = emptyList(),
    val summaryLine: String = "AI taktik analizi veri bekliyor",
)
