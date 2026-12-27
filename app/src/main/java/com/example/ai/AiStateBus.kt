package com.example.ai

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Process-local reactive bus carrying hardware AI capabilities, user AI toggles,
 * and live on-device tactical telemetry between ScreenCaptureService, BotStateMachine,
 * FloatingBotOverlayService, and the Liquid Glass UI.
 */
object AiStateBus {

    private val _hardwareProfile = MutableStateFlow(AiHardwareProfile())
    val hardwareProfile: StateFlow<AiHardwareProfile> = _hardwareProfile.asStateFlow()

    private val _config = MutableStateFlow(AiConfig.userSelectableInitial())
    val config: StateFlow<AiConfig> = _config.asStateFlow()

    private val _telemetry = MutableStateFlow(AiTelemetry())
    val telemetry: StateFlow<AiTelemetry> = _telemetry.asStateFlow()

    private val _radiation = MutableStateFlow(RadiationBorderTelemetry())
    val radiation: StateFlow<RadiationBorderTelemetry> = _radiation.asStateFlow()

    fun updateHardwareProfile(profile: AiHardwareProfile) {
        _hardwareProfile.value = profile
    }

    fun updateConfig(newConfig: AiConfig) {
        _config.value = newConfig
    }

    fun updateConfig(transform: (AiConfig) -> AiConfig) {
        _config.update(transform)
    }

    fun updateRadiation(rad: RadiationBorderTelemetry) {
        _radiation.value = rad
        _telemetry.update {
            it.copy(
                radiationRisk = rad.overallRisk,
                radiationDangerActive = rad.isDanger,
                escapeVectorX = rad.escapeVectorX,
                escapeVectorY = rad.escapeVectorY,
            )
        }
    }

    fun publishTelemetry(telemetry: AiTelemetry) {
        _telemetry.value = telemetry
    }
}
