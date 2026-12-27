package com.example.capture

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.Display
import android.view.Surface
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.MainActivity
import com.example.R
import com.example.SpaceAcesApp
import com.example.bot.BonusBoxHit
import com.example.bot.BotActionKind
import com.example.bot.BotState
import com.example.bot.BotStateBus
import com.example.bot.BoxCollectorBus
import com.example.bot.LearnedBoxRegistry
import com.example.collector.CollectorDecision
import com.example.collector.CollectorPhase
import com.example.collector.CrateStabilityTracker
import com.example.collector.StrictBoxDetector
import com.example.collector.StrictCollectorStateMachine
import com.example.core.CaptureStatus
import com.example.core.FrameAnalysisSnapshot
import com.example.core.TargetGameProfile
import com.example.core.VisionEngineType
import com.example.interaction.GameInteractionService
import com.example.interaction.InteractionStateBus
import com.example.interaction.InteractionStatus
import com.example.overlay.FloatingBotOverlayService
import com.example.vision.AndroidFrameAdapter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Streamlined Foreground Service dedicated solely to capturing Space Aces frames via
 * MediaProjection, detecting Bonus Kutusu & Hediye Kutusu crates using strict HSV + shape +
 * multi-frame stability verification (zero map/location/OCR logic), locking onto ONE crate
 * at a time, steering with the left virtual joystick, and pressing the calibrated TOPLA button.
 */
class ScreenCaptureService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val stabilityTracker = CrateStabilityTracker()
    private val strictStateMachine = StrictCollectorStateMachine()
    private var collectorLoopJob: Job? = null

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var captureThread: HandlerThread? = null
    private var captureHandler: Handler? = null
    private var displayManager: DisplayManager? = null
    private var currentCaptureWidth: Int = 0
    private var currentCaptureHeight: Int = 0
    private var currentDensityDpi: Int = DisplayMetrics.DENSITY_MEDIUM
    private var lastDisplayRotation: Int = Surface.ROTATION_0

    private val isPaused = AtomicBoolean(false)
    private val isProcessingFrame = AtomicBoolean(false)
    @Volatile private var lastAnalyzedElapsedMs = 0L
    @Volatile private var lastNotificationUpdateMs = 0L
    @Volatile private var latestVerifiedCrates: List<BonusBoxHit> = emptyList()
    @Volatile private var latestVerifiedAtMs: Long = 0L
    @Volatile private var lastSeenResetSignal: Long = 0L

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY) {
                reconfigureCaptureIfOrientationChanged()
            }
        }
    }

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            stopCaptureAndSelf()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel(this)
        CaptureStateBus.updateEngineType(VisionEngineType.KOTLIN_FALLBACK)
        serviceScope.launch(Dispatchers.IO) {
            if (LearnedBoxRegistry.getAll().isEmpty()) {
                val persisted = (application as SpaceAcesApp).settingsRepository.settingsFlow.first()
                LearnedBoxRegistry.setAll(persisted.learnedBoxes)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val projectionData = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }

                startForegroundCompat(buildNotification(paused = false))

                if (resultCode != Activity.RESULT_OK || projectionData == null) {
                    CaptureStateBus.updateStatus(
                        CaptureStatus.ERROR,
                        error = "Ekran yakalama izni verilmedi."
                    )
                    stopCaptureAndSelf()
                    return START_NOT_STICKY
                }
                startCapture(resultCode, projectionData)
            }

            ACTION_PAUSE -> {
                if (mediaProjection != null) {
                    isPaused.set(true)
                    CaptureStateBus.updateStatus(CaptureStatus.PAUSED)
                    if (InteractionStateBus.telemetry.value.status == InteractionStatus.ARMED) {
                        InteractionStateBus.pause()
                    }
                    BotStateBus.updateState(BotState.PAUSED, "Duraklatıldı")
                    updateNotification(paused = true, force = true)
                }
            }

            ACTION_RESUME -> {
                if (mediaProjection != null) {
                    isPaused.set(false)
                    CaptureStateBus.updateStatus(CaptureStatus.CAPTURING)
                    updateNotification(paused = false, force = true)
                }
            }

            ACTION_TOGGLE_ARM -> {
                val iStatus = InteractionStateBus.telemetry.value.status
                when (iStatus) {
                    InteractionStatus.ARMED -> InteractionStateBus.pause()
                    InteractionStatus.EMERGENCY_STOPPED -> Unit
                    else -> {
                        val (w, h) = GameInteractionService.resolveScreenSizePx(this)
                        InteractionStateBus.refreshConnectionStatus(this, w, h)
                        InteractionStateBus.start()
                    }
                }
                updateNotification(paused = isPaused.get(), force = true)
            }

            ACTION_STOP -> stopCaptureAndSelf()
        }
        return START_NOT_STICKY
    }

    private fun startCapture(resultCode: Int, data: Intent) {
        releaseProjectionResources()
        isPaused.set(false)

        try {
            val manager = getSystemService(MediaProjectionManager::class.java)
            val projection = manager.getMediaProjection(resultCode, data)
            if (projection == null) {
                CaptureStateBus.updateStatus(
                    CaptureStatus.ERROR,
                    error = "Ekran yakalama oturumu başlatılamadı."
                )
                stopCaptureAndSelf()
                return
            }

            val thread = HandlerThread("SpaceAcesBoxCapture").apply { start() }
            val handler = Handler(thread.looper)
            captureThread = thread
            captureHandler = handler

            projection.registerCallback(projectionCallback, handler)
            mediaProjection = projection

            val (captureWidth, captureHeight, densityDpi, rotation) = resolveScaledCaptureMetrics()
            currentCaptureWidth = captureWidth
            currentCaptureHeight = captureHeight
            currentDensityDpi = densityDpi
            lastDisplayRotation = rotation

            val reader = ImageReader.newInstance(
                captureWidth,
                captureHeight,
                PixelFormat.RGBA_8888,
                2,
            )
            imageReader = reader
            reader.setOnImageAvailableListener(::handleImageAvailable, handler)

            virtualDisplay = projection.createVirtualDisplay(
                VIRTUAL_DISPLAY_NAME,
                captureWidth,
                captureHeight,
                densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                handler,
            )

            displayManager = getSystemService(DisplayManager::class.java)?.also { dm ->
                dm.registerDisplayListener(displayListener, handler)
            }

            CaptureStateBus.updateStatus(CaptureStatus.CAPTURING)
            stabilityTracker.reset()
            strictStateMachine.reset()
            latestVerifiedCrates = emptyList()
            latestVerifiedAtMs = 0L
            lastSeenResetSignal = BoxCollectorBus.resetSignal.value
            BoxCollectorBus.setLockState(CollectorPhase.IDLE_SEARCHING, null)
            startCollectorLoop()

            val (sw, sh) = GameInteractionService.resolveScreenSizePx(this)
            InteractionStateBus.refreshConnectionStatus(this, sw, sh)
            val iTelemetry = InteractionStateBus.telemetry.value
            if (iTelemetry.serviceConnected &&
                iTelemetry.status != InteractionStatus.EMERGENCY_STOPPED &&
                iTelemetry.status != InteractionStatus.ARMED
            ) {
                InteractionStateBus.start()
            }

            if (FloatingBotOverlayService.canDrawOverlays(this)) {
                FloatingBotOverlayService.start(this)
            }
            updateNotification(paused = false, force = true)

            if (CaptureStateBus.liveConfig.value.autoLaunchGameOnStart) {
                TargetGameProfile.launchGame(this)
            }
        } catch (se: SecurityException) {
            CaptureStateBus.updateStatus(
                CaptureStatus.ERROR,
                error = "Ekran yakalama izni reddedildi."
            )
            stopCaptureAndSelf()
        } catch (e: Exception) {
            CaptureStateBus.updateStatus(
                CaptureStatus.ERROR,
                error = "Yakalama hatası: ${e.localizedMessage ?: "Bilinmeyen hata"}"
            )
            stopCaptureAndSelf()
        }
    }

    private fun handleImageAvailable(reader: ImageReader) {
        val image = try {
            reader.acquireLatestImage()
        } catch (_: Exception) {
            null
        } ?: return

        try {
            if (isPaused.get() || isProcessingFrame.get()) return

            val config = CaptureStateBus.liveConfig.value
            val minIntervalMs = 1000L / config.targetFps.coerceIn(6, 20)
            val nowElapsed = SystemClock.elapsedRealtime()
            if (nowElapsed - lastAnalyzedElapsedMs < minIntervalMs) return
            lastAnalyzedElapsedMs = nowElapsed
            isProcessingFrame.set(true)

            val boxCfg = BoxCollectorBus.enforceBoxOnly(BotStateBus.config.value)
            val (previewBitmap, _, pixelFrame) = AndroidFrameAdapter.fromRgbaImageWithOcr(
                image = image,
                analysisWidth = 360,
                previewWidth = 540,
                includeOcrBitmap = false,
            )

            serviceScope.launch {
                try {
                    val startNs = System.nanoTime()
                    val frameNowMs = System.currentTimeMillis()
                    val rawHits = if (boxCfg.collectBoxesEnabled && !previewBitmap.isRecycled &&
                        previewBitmap.width >= 48 && previewBitmap.height >= 48
                    ) {
                        val pw = previewBitmap.width
                        val ph = previewBitmap.height
                        val pixels = IntArray(pw * ph)
                        previewBitmap.getPixels(pixels, 0, pw, 0, 0, pw, ph)
                        StrictBoxDetector.detectCandidates(
                            pixels = pixels,
                            width = pw,
                            height = ph,
                            config = boxCfg,
                            nowMs = frameNowMs,
                        )
                    } else {
                        emptyList()
                    }

                    val verified = stabilityTracker.update(rawHits)
                    latestVerifiedCrates = verified
                    latestVerifiedAtMs = frameNowMs

                    val processingMs = (System.nanoTime() - startNs) / 1_000_000f
                    val snapshot = FrameAnalysisSnapshot(
                        timestampMs = frameNowMs,
                        aspectRatio = pixelFrame.aspectRatio,
                        processingMs = processingMs,
                        isFromPhoto = false,
                        engineType = VisionEngineType.KOTLIN_FALLBACK,
                    )
                    CaptureStateBus.publishFrame(
                        bitmap = previewBitmap,
                        snapshot = snapshot,
                        sourceWidth = pixelFrame.sourceWidth,
                        sourceHeight = pixelFrame.sourceHeight,
                        analysisWidth = previewBitmap.width,
                        analysisHeight = previewBitmap.height,
                        classCounts = emptyMap(),
                        maskBitmap = null,
                    )
                } finally {
                    isProcessingFrame.set(false)
                }
            }
        } catch (_: Exception) {
            isProcessingFrame.set(false)
        } finally {
            image.close()
        }
    }

    private fun startCollectorLoop() {
        collectorLoopJob?.cancel()
        collectorLoopJob = serviceScope.launch {
            while (isActive) {
                delay(120L)
                val resetSig = BoxCollectorBus.resetSignal.value
                if (resetSig != lastSeenResetSignal) {
                    lastSeenResetSignal = resetSig
                    strictStateMachine.resetCounters()
                }
                if (isPaused.get() || CaptureStateBus.status.value != CaptureStatus.CAPTURING) {
                    BotStateBus.updateState(BotState.PAUSED, "Yakalama duraklatıldı")
                    continue
                }

                val nowMs = System.currentTimeMillis()
                val boxCfg = BoxCollectorBus.enforceBoxOnly(BotStateBus.config.value)
                val iTel = InteractionStateBus.telemetry.value

                val refW = CaptureStateBus.stats.value.sourceWidth
                val refH = CaptureStateBus.stats.value.sourceHeight
                val (rawW, rawH) = GameInteractionService.resolveScreenSizePx(this@ScreenCaptureService)
                val (screenW, screenH) = GameInteractionService.alignScreenSizeToFrame(rawW, rawH, refW, refH)

                val freshVerified = if (nowMs - latestVerifiedAtMs <= 800L) {
                    latestVerifiedCrates
                } else {
                    emptyList()
                }

                val decision = strictStateMachine.tick(
                    nowMs = nowMs,
                    verifiedCrates = freshVerified,
                    config = boxCfg,
                    serviceConnected = iTel.serviceConnected,
                    isArmed = iTel.status == InteractionStatus.ARMED,
                    isGestureInFlight = iTel.isGestureInFlight,
                    screenWidthPx = screenW,
                    screenHeightPx = screenH,
                )

                val locked = when (decision) {
                    is CollectorDecision.Hold -> decision.lockedTarget
                    is CollectorDecision.SteerJoystick -> decision.lockedTarget
                    is CollectorDecision.TapCollectButton -> decision.lockedTarget
                }
                val phase = when (decision) {
                    is CollectorDecision.Hold -> decision.phase
                    is CollectorDecision.SteerJoystick -> decision.phase
                    is CollectorDecision.TapCollectButton -> decision.phase
                }

                // Rule 4: Live preview shows ONLY the single locked target frame (never other crates!)
                BoxCollectorBus.setLockState(phase, locked)
                BoxCollectorBus.updateDetectedBoxes(listOfNotNull(locked))
                BoxCollectorBus.setCollectedCounts(
                    bonus = strictStateMachine.collectedBonusCount,
                    gift = strictStateMachine.collectedGiftCount,
                )
                BotStateBus.updateBonusBoxHit(locked)

                val uiBotState = when (phase) {
                    CollectorPhase.IDLE_SEARCHING -> BotState.PATROL
                    CollectorPhase.LOCKED_MOVING -> BotState.LOCKING
                    CollectorPhase.COLLECTING_VERIFYING -> BotState.COLLECTING
                }

                when (decision) {
                    is CollectorDecision.Hold -> {
                        BotStateBus.updateState(uiBotState, decision.reason)
                    }
                    is CollectorDecision.SteerJoystick -> {
                        val dispatched = InteractionStateBus.dispatchSwipeIfAllowed(decision.command)
                        if (dispatched) {
                            val actionKind = if (decision.isBlindPatrol) {
                                BotActionKind.PATROL_JOYSTICK
                            } else {
                                BotActionKind.COLLECT
                            }
                            BotStateBus.recordAction(
                                state = uiBotState,
                                kind = actionKind,
                                reason = decision.reason,
                                xNorm = decision.startXNorm,
                                yNorm = decision.startYNorm,
                                nowMs = nowMs,
                                endXNorm = decision.endXNorm,
                                endYNorm = decision.endYNorm,
                            )
                            updateNotification(paused = false, force = false)
                        } else {
                            BotStateBus.updateState(uiBotState, "Dokunma kuyruğu dolu")
                        }
                    }
                    is CollectorDecision.TapCollectButton -> {
                        val dispatched = InteractionStateBus.dispatchSwipeIfAllowed(decision.command)
                        if (dispatched) {
                            BotStateBus.recordAction(
                                state = uiBotState,
                                kind = BotActionKind.COLLECT_TAP,
                                reason = decision.reason,
                                xNorm = decision.xNorm,
                                yNorm = decision.yNorm,
                                nowMs = nowMs,
                            )
                            updateNotification(paused = false, force = false)
                        } else {
                            BotStateBus.updateState(uiBotState, "Dokunma kuyruğu dolu")
                        }
                    }
                }
            }
        }
    }

    private data class CaptureMetrics(
        val width: Int,
        val height: Int,
        val densityDpi: Int,
        val rotation: Int,
    )

    private fun resolveScaledCaptureMetrics(): CaptureMetrics {
        val dm = getSystemService(DisplayManager::class.java)
        val defaultDisplay = dm?.getDisplay(Display.DEFAULT_DISPLAY)
        val rotation = defaultDisplay?.rotation ?: Surface.ROTATION_0
        val isLandscape = rotation == Surface.ROTATION_90 || rotation == Surface.ROTATION_270

        val mode = defaultDisplay?.mode
        val rawWidth: Int
        val rawHeight: Int
        val densityDpi: Int

        if (mode != null && mode.physicalWidth > 0 && mode.physicalHeight > 0) {
            val shortSide = minOf(mode.physicalWidth, mode.physicalHeight)
            val longSide = maxOf(mode.physicalWidth, mode.physicalHeight)
            rawWidth = if (isLandscape) longSide else shortSide
            rawHeight = if (isLandscape) shortSide else longSide
            densityDpi = resources.configuration.densityDpi.coerceAtLeast(DisplayMetrics.DENSITY_MEDIUM)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = getSystemService(WindowManager::class.java).currentWindowMetrics.bounds
            rawWidth = bounds.width().coerceAtLeast(360)
            rawHeight = bounds.height().coerceAtLeast(640)
            densityDpi = resources.configuration.densityDpi
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            defaultDisplay?.getRealMetrics(metrics)
            rawWidth = metrics.widthPixels.coerceAtLeast(360)
            rawHeight = metrics.heightPixels.coerceAtLeast(640)
            densityDpi = metrics.densityDpi.coerceAtLeast(DisplayMetrics.DENSITY_MEDIUM)
        }

        val maxEdge = 1280f
        val largest = maxOf(rawWidth, rawHeight).toFloat()
        val scale = if (largest > maxEdge) maxEdge / largest else 1f
        val outW = ((rawWidth * scale).toInt() and 0xFFFE).coerceAtLeast(240)
        val outH = ((rawHeight * scale).toInt() and 0xFFFE).coerceAtLeast(240)
        return CaptureMetrics(outW, outH, densityDpi, rotation)
    }

    private fun reconfigureCaptureIfOrientationChanged() {
        val vd = virtualDisplay ?: return
        val handler = captureHandler ?: return
        val next = resolveScaledCaptureMetrics()
        if (next.width == currentCaptureWidth &&
            next.height == currentCaptureHeight &&
            next.rotation == lastDisplayRotation
        ) {
            return
        }
        currentCaptureWidth = next.width
        currentCaptureHeight = next.height
        currentDensityDpi = next.densityDpi
        lastDisplayRotation = next.rotation

        try {
            val oldReader = imageReader
            val newReader = ImageReader.newInstance(
                next.width,
                next.height,
                PixelFormat.RGBA_8888,
                2,
            )
            newReader.setOnImageAvailableListener(::handleImageAvailable, handler)
            imageReader = newReader
            vd.setSurface(newReader.surface)
            vd.resize(next.width, next.height, next.densityDpi)
            oldReader?.setOnImageAvailableListener(null, null)
            oldReader?.close()
        } catch (_: Exception) {
        }
    }

    private fun startForegroundCompat(notification: Notification) {
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
    }

    private fun updateNotification(paused: Boolean, force: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastNotificationUpdateMs < 900L) return
        lastNotificationUpdateMs = now
        val nm = getSystemService(NotificationManager::class.java)
        nm?.notify(NOTIFICATION_ID, buildNotification(paused))
    }

    private fun buildNotification(paused: Boolean): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val toggleIntent = Intent(this, ScreenCaptureService::class.java).apply {
            action = if (paused) ACTION_RESUME else ACTION_PAUSE
        }
        val togglePendingIntent = PendingIntent.getService(
            this,
            1,
            toggleIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val stopIntent = Intent(this, ScreenCaptureService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            2,
            stopIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val bonusCount = BoxCollectorBus.bonusCollectedCount.value
        val giftCount = BoxCollectorBus.giftCollectedCount.value
        val iTelemetry = InteractionStateBus.telemetry.value

        val title = if (paused) "Kutu Toplayıcı Duraklatıldı" else "Kutu Toplayıcı Aktif"
        val text = when {
            paused -> "Bonus: $bonusCount • Hediye: $giftCount"
            !iTelemetry.serviceConnected -> "Erişilebilirlik kapalı — ayarlardan açın."
            else -> "Bonus: $bonusCount • Hediye: $giftCount • ${BotStateBus.telemetry.value.statusReason}"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_reticle)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(contentPendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(0, if (paused) "Devam" else "Duraklat", togglePendingIntent)
            .addAction(0, "Durdur", stopPendingIntent)
            .build()
    }

    private fun releaseProjectionResources() {
        runCatching { displayManager?.unregisterDisplayListener(displayListener) }
        displayManager = null
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching {
            imageReader?.setOnImageAvailableListener(null, null)
            imageReader?.close()
        }
        imageReader = null
        runCatching {
            mediaProjection?.unregisterCallback(projectionCallback)
            mediaProjection?.stop()
        }
        mediaProjection = null
        captureThread?.quitSafely()
        captureThread = null
        captureHandler = null
    }

    private fun stopCaptureAndSelf() {
        collectorLoopJob?.cancel()
        collectorLoopJob = null
        BoxCollectorBus.clearDetections()
        releaseProjectionResources()
        if (InteractionStateBus.telemetry.value.status == InteractionStatus.ARMED) {
            InteractionStateBus.pause()
        }
        BotStateBus.updateState(BotState.STOPPED, "Durduruldu")
        if (CaptureStateBus.status.value != CaptureStatus.ERROR) {
            CaptureStateBus.updateStatus(CaptureStatus.IDLE)
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        collectorLoopJob?.cancel()
        collectorLoopJob = null
        releaseProjectionResources()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "space_aces_capture_channel"
        const val NOTIFICATION_ID = 4107
        private const val VIRTUAL_DISPLAY_NAME = "SpaceAcesBoxDisplay"

        const val ACTION_START = "com.example.capture.ACTION_START"
        const val ACTION_PAUSE = "com.example.capture.ACTION_PAUSE"
        const val ACTION_RESUME = "com.example.capture.ACTION_RESUME"
        const val ACTION_TOGGLE_ARM = "com.example.capture.ACTION_TOGGLE_ARM"
        const val ACTION_STOP = "com.example.capture.ACTION_STOP"

        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"

        fun ensureNotificationChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val manager = context.getSystemService(NotificationManager::class.java) ?: return
                if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                    val channel = NotificationChannel(
                        CHANNEL_ID,
                        "Kutu Toplayıcı Bildirimi",
                        NotificationManager.IMPORTANCE_LOW,
                    ).apply {
                        description = "Bonus ve Hediye kutusu toplama durumunu gösterir."
                        setShowBadge(false)
                    }
                    manager.createNotificationChannel(channel)
                }
            }
        }

        fun buildStartIntent(context: Context, resultCode: Int, data: Intent): Intent =
            Intent(context, ScreenCaptureService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, data)
            }

        fun sendAction(context: Context, action: String) {
            val intent = Intent(context, ScreenCaptureService::class.java).apply {
                this.action = action
            }
            context.startService(intent)
        }
    }
}
