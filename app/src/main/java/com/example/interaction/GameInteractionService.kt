package com.example.interaction

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Display
import android.view.Surface
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Dedicated Android AccessibilityService strictly responsible for executing controlled
 * swipe gestures via [dispatchGesture].
 *
 * Kept completely separate from MediaProjection screen capture and OpenCV analysis:
 * - canRetrieveWindowContent is FALSE (does not read text, notifications, or UI trees).
 * - Only runs when explicitly enabled by the user in Android Accessibility Settings
 *   AND armed inside Space Aces Assistant.
 */
class GameInteractionService : AccessibilityService() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val gestureInFlight = AtomicBoolean(false)

    override fun onServiceConnected() {
        super.onServiceConnected()
        val (w, h) = resolveScreenSizePx(this)
        InteractionStateBus.onServiceConnected(this, w, h)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Intentionally unused: visual detection happens solely inside the MediaProjection module.
    }

    override fun onInterrupt() {
        gestureInFlight.set(false)
        InteractionStateBus.onServiceInterrupted()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        gestureInFlight.set(false)
        InteractionStateBus.onServiceDisconnected("AccessibilityService unbound by system.")
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        gestureInFlight.set(false)
        InteractionStateBus.onServiceDisconnected()
        super.onDestroy()
    }

    internal fun cancelPendingState() {
        gestureInFlight.set(false)
        mainHandler.removeCallbacksAndMessages(null)
    }

    /**
     * Dispatches a single linear swipe or short tap gesture on the real display using Android's
     * [AccessibilityService.dispatchGesture] API.
     *
     * Returns true ONLY if the Android framework accepted the gesture for dispatch.
     * Final completion or cancellation is delivered asynchronously via [onResult], with a
     * watchdog timeout so a dropped HyperOS/Android callback can never permanently lock dispatch.
     */
    fun dispatchSwipe(
        command: ScreenGestureCommand,
        onResult: (completed: Boolean) -> Unit,
        onTimeout: (() -> Unit)? = null,
    ): Boolean {
        if (!gestureInFlight.compareAndSet(false, true)) {
            return false
        }

        val (w, h) = resolveScreenSizePx(this)
        if (w > 0 && h > 0) {
            InteractionStateBus.updateScreenSize(w, h)
        }

        val path = Path().apply {
            moveTo(command.startX, command.startY)
            if (!command.isTap) {
                lineTo(command.endX, command.endY)
            }
        }

        val duration = if (command.isTap) {
            command.durationMs.coerceIn(50L, 80L)
        } else {
            command.durationMs.coerceIn(50L, 650L)
        }
        val stroke = GestureDescription.StrokeDescription(
            path,
            0L,
            duration,
        )
        val gesture = GestureDescription.Builder()
            .addStroke(stroke)
            .build()

        val finished = AtomicBoolean(false)
        val watchdog = Runnable {
            if (finished.compareAndSet(false, true)) {
                gestureInFlight.set(false)
                if (onTimeout != null) {
                    onTimeout()
                } else {
                    onResult(false)
                }
            }
        }

        val callback = object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                if (finished.compareAndSet(false, true)) {
                    mainHandler.removeCallbacks(watchdog)
                    gestureInFlight.set(false)
                    onResult(true)
                }
            }

            override fun onCancelled(gestureDescription: GestureDescription?) {
                if (finished.compareAndSet(false, true)) {
                    mainHandler.removeCallbacks(watchdog)
                    gestureInFlight.set(false)
                    onResult(false)
                }
            }
        }

        val accepted = try {
            dispatchGesture(gesture, callback, mainHandler)
        } catch (_: SecurityException) {
            false
        } catch (_: IllegalStateException) {
            false
        }

        if (!accepted) {
            finished.set(true)
            gestureInFlight.set(false)
        } else {
            mainHandler.postDelayed(watchdog, duration + 1200L)
        }
        return accepted
    }

    companion object {
        /**
         * Ensures the target screen dimensions share the exact orientation of the captured
         * MediaProjection frame, preventing transposed tap/swipe coordinates during rotation
         * transitions or stale DisplayManager readings.
         */
        fun alignScreenSizeToFrame(
            screenWidthPx: Int,
            screenHeightPx: Int,
            frameWidth: Int,
            frameHeight: Int,
        ): Pair<Int, Int> {
            if (screenWidthPx <= 0 || screenHeightPx <= 0 || frameWidth <= 0 || frameHeight <= 0) {
                return screenWidthPx to screenHeightPx
            }
            val screenLandscape = screenWidthPx > screenHeightPx
            val frameLandscape = frameWidth > frameHeight
            return if (screenLandscape != frameLandscape) {
                screenHeightPx to screenWidthPx
            } else {
                screenWidthPx to screenHeightPx
            }
        }

        fun resolveScreenSizePx(context: Context): Pair<Int, Int> {
            val dm = context.getSystemService(DisplayManager::class.java)
            val display = dm?.getDisplay(Display.DEFAULT_DISPLAY)
            val rotation = display?.rotation ?: Surface.ROTATION_0
            val isLandscape = rotation == Surface.ROTATION_90 || rotation == Surface.ROTATION_270

            val mode = display?.mode
            if (mode != null && mode.physicalWidth > 0 && mode.physicalHeight > 0) {
                val shortSide = minOf(mode.physicalWidth, mode.physicalHeight)
                val longSide = maxOf(mode.physicalWidth, mode.physicalHeight)
                return if (isLandscape) longSide to shortSide else shortSide to longSide
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val wm = context.getSystemService(WindowManager::class.java)
                val bounds = wm?.currentWindowMetrics?.bounds
                if (bounds != null && bounds.width() > 0 && bounds.height() > 0) {
                    return bounds.width() to bounds.height()
                }
            }

            val metrics = context.resources.displayMetrics
            return metrics.widthPixels to metrics.heightPixels
        }

        fun openAccessibilitySettings(context: Context): Boolean {
            return try {
                val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                true
            } catch (_: Exception) {
                false
            }
        }

        fun openAppInfoSettings(context: Context): Boolean {
            return try {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", context.packageName, null)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                true
            } catch (_: Exception) {
                false
            }
        }
    }
}
