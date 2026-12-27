package com.example.interaction

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.text.TextUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.lang.ref.WeakReference

/**
 * Decoupled StateFlow bridge for [GameInteractionService].
 * Kept strictly separate from CaptureStateBus / MediaProjection so screen analysis
 * and gesture injection have independent lifecycles and emergency-stop isolation.
 */
object InteractionStateBus {

    private var serviceRef: WeakReference<GameInteractionService>? = null
    @Volatile private var lastDispatchMs: Long = 0L

    private val _telemetry = MutableStateFlow(InteractionTelemetry())
    val telemetry: StateFlow<InteractionTelemetry> = _telemetry.asStateFlow()

    private val _config = MutableStateFlow(InteractionConfig())
    val config: StateFlow<InteractionConfig> = _config.asStateFlow()

    fun getLastDispatchMs(): Long = lastDispatchMs

    fun updateConfig(newConfig: InteractionConfig) {
        _config.value = newConfig
    }

    fun isServiceEnabledInSettings(context: Context): Boolean {
        val enabledServices = try {
            Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            )
        } catch (_: Exception) {
            null
        } ?: return false

        val expected = ComponentName(context, GameInteractionService::class.java)
        val expectedFlat = expected.flattenToString()
        val expectedShort = expected.flattenToShortString()

        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabledServices)
        while (splitter.hasNext()) {
            val entry = splitter.next()
            if (entry.equals(expectedFlat, ignoreCase = true) ||
                entry.equals(expectedShort, ignoreCase = true)
            ) {
                return true
            }
        }
        return false
    }

    fun refreshConnectionStatus(context: Context, screenW: Int = 0, screenH: Int = 0) {
        val enabled = isServiceEnabledInSettings(context)
        val connected = serviceRef?.get() != null
        _telemetry.update { curr ->
            val nextStatus = when {
                !enabled && !connected -> InteractionStatus.DISABLED
                !connected -> InteractionStatus.DISABLED
                curr.status == InteractionStatus.DISABLED -> InteractionStatus.ENABLED_IDLE
                else -> curr.status
            }
            curr.copy(
                enabledInSettings = enabled,
                serviceConnected = connected,
                status = nextStatus,
                screenWidthPx = if (screenW > 0) screenW else curr.screenWidthPx,
                screenHeightPx = if (screenH > 0) screenH else curr.screenHeightPx,
            )
        }
    }

    internal fun onServiceConnected(service: GameInteractionService, screenW: Int, screenH: Int) {
        serviceRef = WeakReference(service)
        _telemetry.update { curr ->
            curr.copy(
                enabledInSettings = true,
                serviceConnected = true,
                status = when (curr.status) {
                    InteractionStatus.EMERGENCY_STOPPED -> InteractionStatus.EMERGENCY_STOPPED
                    InteractionStatus.PAUSED -> InteractionStatus.PAUSED
                    else -> InteractionStatus.ENABLED_IDLE
                },
                lastError = null,
                screenWidthPx = screenW,
                screenHeightPx = screenH,
            )
        }
    }

    internal fun onServiceDisconnected(reason: String? = null) {
        serviceRef = null
        _telemetry.update { curr ->
            curr.copy(
                serviceConnected = false,
                isGestureInFlight = false,
                status = if (curr.status == InteractionStatus.EMERGENCY_STOPPED) {
                    InteractionStatus.EMERGENCY_STOPPED
                } else {
                    InteractionStatus.DISABLED
                },
                lastError = reason ?: curr.lastError,
            )
        }
    }

    internal fun onServiceInterrupted() {
        _telemetry.update { curr ->
            curr.copy(
                status = if (curr.serviceConnected) InteractionStatus.PAUSED else InteractionStatus.DISABLED,
                isGestureInFlight = false,
                lastDispatchResult = "INTERRUPTED",
            )
        }
    }

    fun updateScreenSize(widthPx: Int, heightPx: Int) {
        if (widthPx > 0 && heightPx > 0) {
            _telemetry.update { it.copy(screenWidthPx = widthPx, screenHeightPx = heightPx) }
        }
    }

    fun start(): Boolean {
        val service = serviceRef?.get()
        if (service == null) {
            _telemetry.update {
                it.copy(
                    status = InteractionStatus.DISABLED,
                    lastError = "Enable Space Aces Assistant in Android Accessibility Settings first.",
                )
            }
            return false
        }
        _telemetry.update {
            it.copy(
                status = InteractionStatus.ARMED,
                lastError = null,
            )
        }
        return true
    }

    fun pause() {
        _telemetry.update { curr ->
            val next = when {
                !curr.serviceConnected -> InteractionStatus.DISABLED
                curr.status == InteractionStatus.ARMED -> InteractionStatus.PAUSED
                else -> curr.status
            }
            curr.copy(status = next)
        }
    }

    fun stop() {
        _telemetry.update { curr ->
            curr.copy(
                status = if (curr.serviceConnected) InteractionStatus.ENABLED_IDLE else InteractionStatus.DISABLED,
                lastError = null,
            )
        }
    }

    fun emergencyStop() {
        serviceRef?.get()?.cancelPendingState()
        _telemetry.update { curr ->
            curr.copy(
                status = InteractionStatus.EMERGENCY_STOPPED,
                isGestureInFlight = false,
                lastDispatchResult = "E-STOP",
                lastError = "Emergency stop triggered — gesture dispatch halted.",
            )
        }
    }

    fun clearEmergencyStop() {
        _telemetry.update { curr ->
            curr.copy(
                status = if (curr.serviceConnected) InteractionStatus.ENABLED_IDLE else InteractionStatus.DISABLED,
                lastError = null,
            )
        }
    }

    fun resetCounters() {
        _telemetry.update {
            it.copy(
                dispatchedCount = 0L,
                completedCount = 0L,
                cancelledCount = 0L,
                rejectedCount = 0L,
                lastDispatchResult = "—",
                lastCommand = null,
            )
        }
    }

    /**
     * Dispatches a swipe via the live AccessibilityService instance.
     * Never simulates success — counters only increment from real dispatchGesture() outcomes.
     */
    fun dispatchSwipeIfAllowed(command: ScreenGestureCommand): Boolean {
        val current = _telemetry.value
        if (!current.serviceConnected || current.status != InteractionStatus.ARMED || current.isGestureInFlight) {
            return false
        }
        val service = serviceRef?.get() ?: run {
            onServiceDisconnected("AccessibilityService disconnected.")
            return false
        }

        // Mark in-flight BEFORE calling Android framework to block concurrent frames
        lastDispatchMs = command.issuedAtMs
        _telemetry.update {
            it.copy(
                isGestureInFlight = true,
                lastCommand = command,
                dispatchedCount = it.dispatchedCount + 1L,
                lastDispatchResult = "IN FLIGHT",
            )
        }

        val accepted = service.dispatchSwipe(
            command = command,
            onResult = { completed ->
                _telemetry.update {
                    if (completed) {
                        it.copy(
                            isGestureInFlight = false,
                            completedCount = it.completedCount + 1L,
                            lastDispatchResult = "COMPLETED",
                        )
                    } else {
                        it.copy(
                            isGestureInFlight = false,
                            cancelledCount = it.cancelledCount + 1L,
                            lastDispatchResult = "CANCELLED",
                        )
                    }
                }
            },
            onTimeout = {
                _telemetry.update {
                    it.copy(
                        isGestureInFlight = false,
                        cancelledCount = it.cancelledCount + 1L,
                        lastDispatchResult = "TIMEOUT",
                        lastError = "Android/HyperOS dokunma geri bildirimini döndürmedi (timeout) — sıradaki dokunma için sıfırlandı.",
                    )
                }
            },
        )

        if (!accepted) {
            _telemetry.update {
                it.copy(
                    isGestureInFlight = false,
                    rejectedCount = it.rejectedCount + 1L,
                    lastDispatchResult = "REJECTED",
                    lastError = "Android rejected dispatchGesture() — check game focus or Accessibility state.",
                )
            }
        }
        return accepted
    }
}
