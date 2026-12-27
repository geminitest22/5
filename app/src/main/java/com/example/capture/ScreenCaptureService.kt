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
import com.example.ai.AiStateBus
import com.example.ai.RadiationGlowDetector
import com.example.ai.TacticalAiEngine
import com.example.bot.BotActionKind
import com.example.core.CaptureStatus
import com.example.bot.BotState
import com.example.bot.BotStateBus
import com.example.bot.BotStateMachine
import com.example.bot.BotTickDecision
import com.example.core.FrameAnalysisSnapshot
import com.example.core.GameObjectClass
import com.example.core.TargetGameProfile
import com.example.core.TargetLock
import com.example.interaction.GameInteractionService
import com.example.interaction.InteractionStateBus
import com.example.interaction.InteractionStatus
import com.example.ocr.MlKitNpcOcrProcessor
import com.example.ocr.NpcOcrSnapshot
import com.example.ocr.TargetingMode
import com.example.overlay.FloatingBotOverlayService
import com.example.tracking.MultiClassTracker
import com.example.tracking.TargetSelector
import com.example.vision.AndroidFrameAdapter
import com.example.vision.BonusBoxDetector
import com.example.vision.OpenCvSceneAnalyzer
import com.example.vision.PlayerHpBarReader
import com.example.vision.PortalDetector
import com.example.vision.RedBarEnemyDetector
import com.example.vision.SceneAnalyzer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Foreground Service managing explicit-consent Android MediaProjection screen capture,
 * real-time multi-class OpenCV detection, sharp ML Kit OCR NPC recognition, visual
 * red-bar enemy detection, and the DarkBot / Vertex Tool decision state-machine loop.
 */
class ScreenCaptureService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var analyzer: SceneAnalyzer
    private val npcOcrProcessor = MlKitNpcOcrProcessor()
    private val tracker = MultiClassTracker()
    private val botStateMachine = BotStateMachine()
    private val tacticalAiEngine = TacticalAiEngine()
    private var botLoopJob: Job? = null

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
    @Volatile private var lastObservedMapName: String? = null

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
        val learner = (application as SpaceAcesApp).prototypeLearner
        analyzer = OpenCvSceneAnalyzer(learner)
        CaptureStateBus.updateEngineType(analyzer.engineType)
        CaptureStateBus.updateLearningCounts(learner.positiveCount(), learner.suppressionCount())
        serviceScope.launch(Dispatchers.IO) {
            if (com.example.bot.LearnedBoxRegistry.getAll().isEmpty()) {
                val persisted = (application as SpaceAcesApp).settingsRepository.settingsFlow.first()
                com.example.bot.LearnedBoxRegistry.setAll(persisted.learnedBoxes)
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

                // Android 14+ requires startForeground() with mediaProjection type BEFORE getMediaProjection()
                startForegroundCompat(buildNotification(paused = false))

                if (resultCode != Activity.RESULT_OK || projectionData == null) {
                    CaptureStateBus.updateStatus(
                        CaptureStatus.ERROR,
                        error = "Screen capture permission was not granted."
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

            ACTION_STOP -> {
                stopCaptureAndSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun startCapture(resultCode: Int, data: Intent) {
        releaseProjectionResources()
        tracker.reset()
        analyzer.resetTemporalState()
        isPaused.set(false)

        try {
            val manager = getSystemService(MediaProjectionManager::class.java)
            val projection = manager.getMediaProjection(resultCode, data)
            if (projection == null) {
                CaptureStateBus.updateStatus(
                    CaptureStatus.ERROR,
                    error = "Unable to acquire MediaProjection session."
                )
                stopCaptureAndSelf()
                return
            }

            val thread = HandlerThread("SpaceAcesCaptureThread").apply { start() }
            val handler = Handler(thread.looper)
            captureThread = thread
            captureHandler = handler

            // Register callback before creating VirtualDisplay (required on Android 14+)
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

            reader.setOnImageAvailableListener({ imgReader ->
                handleImageAvailable(imgReader)
            }, handler)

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

            // Listen for portrait <-> landscape transitions (e.g., switching into Space Aces)
            displayManager = getSystemService(DisplayManager::class.java)?.also { dm ->
                dm.registerDisplayListener(displayListener, handler)
            }

            CaptureStateBus.updateStatus(CaptureStatus.CAPTURING)
            lastObservedMapName = null
            botStateMachine.reset()
            tacticalAiEngine.reset()
            BotStateBus.updateLearnedPortalCount(com.example.bot.SpaceAcesMapNavigator.getLearnedRoutes().size)
            startBotTickLoop()

            // Seamlessly arm AccessibilityService if connected and not emergency-stopped
            val (sw, sh) = GameInteractionService.resolveScreenSizePx(this)
            InteractionStateBus.refreshConnectionStatus(this, sw, sh)
            val iTelemetry = InteractionStateBus.telemetry.value
            if (iTelemetry.serviceConnected &&
                iTelemetry.status != InteractionStatus.EMERGENCY_STOPPED &&
                iTelemetry.status != InteractionStatus.ARMED
            ) {
                InteractionStateBus.start()
            }

            // Show floating DarkBot control bar directly over Space Aces if overlay permission granted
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
                error = "Screen capture permission denied by system: ${se.localizedMessage ?: "SecurityException"}"
            )
            stopCaptureAndSelf()
        } catch (e: Exception) {
            CaptureStateBus.updateStatus(
                CaptureStatus.ERROR,
                error = "Capture failed to start: ${e.localizedMessage ?: "Unknown error"}"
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
            if (isPaused.get() || isProcessingFrame.get()) {
                return
            }

            val config = CaptureStateBus.liveConfig.value
            val minIntervalMs = (1000L / config.targetFps.coerceIn(1, 30))
            val nowElapsed = SystemClock.elapsedRealtime()
            if (nowElapsed - lastAnalyzedElapsedMs < minIntervalMs) {
                return
            }
            lastAnalyzedElapsedMs = nowElapsed
            isProcessingFrame.set(true)

            val ocrCfg = CaptureStateBus.npcOcrConfig.value
            val npcTargets = CaptureStateBus.npcTargets.value
            val aiCfg = AiStateBus.config.value
            val ocrIntervalOverride = if (aiCfg.aiEnabled && aiCfg.adaptiveTurboEnabled) {
                AiStateBus.hardwareProfile.value.tier.recommendedOcrIntervalMs
            } else {
                null
            }
            val liveBot = BotStateBus.config.value
            val shouldRunOcr = (ocrCfg.targetingMode == TargetingMode.NPC_OCR ||
                liveBot.portalDetectionEnabled ||
                liveBot.collectBoxesEnabled ||
                liveBot.reconnectRecoveryEnabled ||
                liveBot.questQuotaEnabled) &&
                npcOcrProcessor.canAcceptFrame(
                    targets = npcTargets,
                    config = ocrCfg,
                    autoRespawnEnabled = liveBot.autoRespawnEnabled,
                    portalDetectionEnabled = liveBot.portalDetectionEnabled,
                    collectBoxesEnabled = liveBot.collectBoxesEnabled,
                    reconnectRecoveryEnabled = liveBot.reconnectRecoveryEnabled,
                    questQuotaEnabled = liveBot.questQuotaEnabled,
                    intervalOverrideMs = ocrIntervalOverride,
                )

            val (previewBitmap, ocrBitmap, pixelFrame) = AndroidFrameAdapter.fromRgbaImageWithOcr(
                image = image,
                analysisWidth = config.analysisWidth,
                previewWidth = 540,
                includeOcrBitmap = shouldRunOcr,
            )

            if (ocrBitmap != null) {
                npcOcrProcessor.tryProcessFrame(
                    sourceBitmap = ocrBitmap,
                    sourceWidth = pixelFrame.sourceWidth,
                    sourceHeight = pixelFrame.sourceHeight,
                    targets = npcTargets,
                    config = ocrCfg,
                    ownsBitmap = true,
                    botConfig = liveBot,
                    intervalOverrideMs = ocrIntervalOverride,
                ) { ocrSnapshot ->
                    CaptureStateBus.publishNpcOcrSnapshot(ocrSnapshot)
                    BotStateBus.ingestOcrEarnings(
                        parsedRewards = ocrSnapshot.parsedRewards,
                        killRewardTimestampMs = ocrSnapshot.killRewardTimestampMs,
                        boxRewardTimestampMs = ocrSnapshot.boxRewardTimestampMs,
                        nowMs = ocrSnapshot.timestampMs,
                    )
                    val observedMap = com.example.bot.SpaceAcesMapNavigator.normalizeMapCode(ocrSnapshot.currentMapName)
                    if (observedMap != null) {
                        val prevMap = lastObservedMapName
                        if (prevMap != null && !prevMap.equals(observedMap, ignoreCase = true)) {
                            val sample = botStateMachine.lastPortalApproachSample()
                            if (sample != null && (ocrSnapshot.timestampMs - sample.third) <= 35_000L) {
                                val updatedRoutes = com.example.bot.SpaceAcesMapNavigator.recordLearnedPortal(
                                    fromMap = prevMap,
                                    toMap = observedMap,
                                    minimapU = sample.first,
                                    minimapV = sample.second,
                                    nowMs = ocrSnapshot.timestampMs,
                                )
                                if (updatedRoutes != null) {
                                    BotStateBus.updateLearnedPortalCount(updatedRoutes.size)
                                    BotStateBus.appendLog(
                                        "PORTAL HAFIZA",
                                        "$prevMap → $observedMap (${(sample.first * 100).toInt()}%, ${(sample.second * 100).toInt()}%)",
                                        ocrSnapshot.timestampMs,
                                    )
                                    serviceScope.launch(Dispatchers.IO) {
                                        (application as SpaceAcesApp).settingsRepository.saveLearnedPortals(updatedRoutes)
                                    }
                                }
                            }
                        }
                        lastObservedMapName = observedMap
                    }
                    updateNotification(paused = isPaused.get(), force = false)
                }
            }

            serviceScope.launch {
                try {
                    val startNs = System.nanoTime()
                    val result = analyzer.analyze(
                        pixels = pixelFrame.pixels,
                        width = pixelFrame.width,
                        height = pixelFrame.height,
                        config = config,
                        includeMaskPreview = config.showDetectionMask,
                    )
                    val visibleDetections = if (config.showUiElements) {
                        result.detections
                    } else {
                        result.detections.filterNot { it.objectClass == GameObjectClass.UI_ELEMENT }
                    }
                    val tracked = tracker.update(
                        detections = visibleDetections,
                        maxMissedFrames = config.maxMissedFrames,
                    )
                    val mode = CaptureStateBus.liveMode.value
                    val pinned = CaptureStateBus.manualPinnedTrackId.value
                    val selection = TargetSelector.select(
                        tracks = tracked,
                        config = config,
                        mode = mode,
                        manualPinnedTrackId = pinned,
                    )
                    val processingMs = (System.nanoTime() - startNs) / 1_000_000f
                    val maskBitmap = result.maskPixels?.let { mPx ->
                        AndroidFrameAdapter.maskPixelsToBitmap(mPx, result.maskWidth, result.maskHeight)
                    }

                    val classCounts = result.detections.groupingBy { it.objectClass }.eachCount()

                    val snapshot = FrameAnalysisSnapshot(
                        timestampMs = System.currentTimeMillis(),
                        aspectRatio = pixelFrame.aspectRatio,
                        trackedObjects = selection.rankedTracks,
                        lockedTarget = selection.lockedTarget,
                        detectedShipAnchorX = selection.detectedShipAnchorX,
                        detectedShipAnchorY = selection.detectedShipAnchorY,
                        processingMs = processingMs,
                        isFromPhoto = false,
                        engineType = result.engineType,
                    )

                    val liveBotCfg = BotStateBus.config.value
                    val liveAiCfg = AiStateBus.config.value
                    val needRadVision = liveAiCfg.aiEnabled && liveAiCfg.radiationVisionEnabled
                    val needPortalVision = liveBotCfg.portalDetectionEnabled
                    val needBoxVision = liveBotCfg.collectBoxesEnabled
                    var previewPixelsCache: IntArray? = null
                    var previewW = 0
                    var previewH = 0
                    if ((liveBotCfg.useVisualEnemyFallback || liveBotCfg.fleeEnabled || needRadVision || needPortalVision || needBoxVision) &&
                        !previewBitmap.isRecycled && previewBitmap.width >= 40 && previewBitmap.height >= 40
                    ) {
                        try {
                            previewW = previewBitmap.width
                            previewH = previewBitmap.height
                            previewPixelsCache = IntArray(previewW * previewH).also { buf ->
                                previewBitmap.getPixels(buf, 0, previewW, 0, 0, previewW, previewH)
                            }
                        } catch (_: Exception) {
                            previewPixelsCache = null
                        }
                    }

                    val frameNowMs = System.currentTimeMillis()
                    val visualEnemy = if (liveBotCfg.useVisualEnemyFallback) {
                        val pxBuf = previewPixelsCache
                        if (pxBuf != null) {
                            RedBarEnemyDetector.detect(
                                pixels = pxBuf,
                                width = previewW,
                                height = previewH,
                                botConfig = liveBotCfg,
                                nowMs = frameNowMs,
                            )
                        } else {
                            RedBarEnemyDetector.detect(
                                pixels = pixelFrame.pixels,
                                width = pixelFrame.width,
                                height = pixelFrame.height,
                                botConfig = liveBotCfg,
                                nowMs = frameNowMs,
                            )
                        }
                    } else {
                        null
                    }
                    BotStateBus.updateVisualEnemyHit(visualEnemy)

                    val playerHpPct = if (liveBotCfg.fleeEnabled) {
                        val pxBuf = previewPixelsCache
                        if (pxBuf != null) {
                            PlayerHpBarReader.readPercent(pxBuf, previewW, previewH, liveBotCfg)
                        } else {
                            PlayerHpBarReader.readPercent(pixelFrame.pixels, pixelFrame.width, pixelFrame.height, liveBotCfg)
                        }
                    } else {
                        null
                    }
                    BotStateBus.updatePlayerHpPercent(playerHpPct)

                    val detectedPortalsNow = if (needPortalVision) {
                        val pxBuf = previewPixelsCache
                        val visualPortals = if (pxBuf != null) {
                            PortalDetector.detectPlayfieldPortals(pxBuf, previewW, previewH, liveBotCfg, frameNowMs)
                        } else {
                            PortalDetector.detectPlayfieldPortals(pixelFrame.pixels, pixelFrame.width, pixelFrame.height, liveBotCfg, frameNowMs)
                        }
                        val minimapPortals = if (pxBuf != null) {
                            PortalDetector.detectMinimapPortals(pxBuf, previewW, previewH, liveBotCfg, frameNowMs)
                        } else {
                            PortalDetector.detectMinimapPortals(pixelFrame.pixels, pixelFrame.width, pixelFrame.height, liveBotCfg, frameNowMs)
                        }
                        val ocrSnapNow = CaptureStateBus.npcOcrSnapshot.value
                        val freshCues = if (frameNowMs - ocrSnapNow.timestampMs <= 1600L) ocrSnapNow.portalCues else emptyList()
                        val fusedPortals = PortalDetector.fuse(visualPortals, minimapPortals, freshCues, frameNowMs)
                        BotStateBus.updatePortalTelemetry(
                            currentMapName = ocrSnapNow.currentMapName,
                            portals = fusedPortals,
                        )
                        fusedPortals
                    } else {
                        BotStateBus.updatePortalTelemetry(currentMapName = null, portals = emptyList())
                        emptyList()
                    }

                    val bonusBoxHit = if (needBoxVision) {
                        val pxBuf = previewPixelsCache
                        if (pxBuf != null) {
                            BonusBoxDetector.detect(
                                pixels = pxBuf,
                                width = previewW,
                                height = previewH,
                                botConfig = liveBotCfg,
                                knownPortals = detectedPortalsNow,
                                nowMs = frameNowMs,
                            )
                        } else {
                            BonusBoxDetector.detect(
                                pixels = pixelFrame.pixels,
                                width = pixelFrame.width,
                                height = pixelFrame.height,
                                botConfig = liveBotCfg,
                                knownPortals = detectedPortalsNow,
                                nowMs = frameNowMs,
                            )
                        }
                    } else {
                        null
                    }
                    BotStateBus.updateBonusBoxHit(bonusBoxHit)

                    if (needRadVision) {
                        val pxBuf = previewPixelsCache
                        val rad = if (pxBuf != null) {
                            RadiationGlowDetector.analyze(pxBuf, previewW, previewH, liveBotCfg, frameNowMs)
                        } else {
                            RadiationGlowDetector.analyze(pixelFrame.pixels, pixelFrame.width, pixelFrame.height, liveBotCfg, frameNowMs)
                        }
                        AiStateBus.updateRadiation(rad)
                    }

                    CaptureStateBus.publishFrame(
                        bitmap = previewBitmap,
                        snapshot = snapshot,
                        sourceWidth = pixelFrame.sourceWidth,
                        sourceHeight = pixelFrame.sourceHeight,
                        analysisWidth = pixelFrame.width,
                        analysisHeight = pixelFrame.height,
                        classCounts = classCounts,
                        maskBitmap = maskBitmap,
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

    /**
     * Continuous DarkBot / Vertex Tool-style state-machine tick loop running inside the
     * foreground service so patrol, OCR/visual NPC locking, auto-fire, and box collection
     * stay active even while Space Aces is fullscreen on Xiaomi HyperOS.
     */
    private fun startBotTickLoop() {
        botLoopJob?.cancel()
        botLoopJob = serviceScope.launch {
            while (isActive) {
                delay(160L)
                if (isPaused.get() || CaptureStateBus.status.value != CaptureStatus.CAPTURING) {
                    BotStateBus.updateState(BotState.PAUSED, "Yakalama duraklatıldı")
                    continue
                }

                val nowMs = System.currentTimeMillis()
                val botCfg = BotStateBus.config.value
                val ocrCfg = CaptureStateBus.npcOcrConfig.value
                val mergedCfg = botCfg.copy(
                    yOffsetPx = ocrCfg.yOffsetPx,
                    tapDurationMs = ocrCfg.tapDurationMs,
                )
                val iTel = InteractionStateBus.telemetry.value
                val ocrSnap = CaptureStateBus.npcOcrSnapshot.value
                val frameSnap = CaptureStateBus.snapshot.value
                val visualEnemy = BotStateBus.telemetry.value.visualEnemyHit?.takeIf {
                    nowMs - it.detectedAtMs <= 1100L
                }
                val freshOcr = ocrSnap.primaryTarget?.takeIf {
                    nowMs - it.detectedAtMs <= 1400L
                }
                val freshRespawn = ocrSnap.respawnPrompt?.takeIf {
                    nowMs - it.detectedAtMs <= 1800L
                }
                // OpenCV WHITE_SPHERE/GRAY_SPHERE contours frequently match background stars/nebulae in Space Aces;
                // rely strictly on BonusBoxDetector (built-in + user-taught crate profiles) so no random clicks happen.
                val freshCollectible: TargetLock? = null

                val refW = frameSnap.sourceWidthFallback(ocrSnap.sourceWidth, CaptureStateBus.stats.value.sourceWidth)
                val refH = frameSnap.sourceHeightFallback(ocrSnap.sourceHeight, CaptureStateBus.stats.value.sourceHeight)
                val (rawW, rawH) = GameInteractionService.resolveScreenSizePx(this@ScreenCaptureService)
                val (screenW, screenH) = GameInteractionService.alignScreenSizeToFrame(rawW, rawH, refW, refH)

                val botTelSnap = BotStateBus.telemetry.value
                val freshBonusBox = botTelSnap.bonusBoxHit?.takeIf {
                    nowMs - it.detectedAtMs <= 950L
                }
                val aiCfg = AiStateBus.config.value
                val aiHardware = AiStateBus.hardwareProfile.value
                val freshRad = if (aiCfg.aiEnabled && aiCfg.radiationVisionEnabled) {
                    AiStateBus.radiation.value.takeIf { it.detectedAtMs > 0L && nowMs - it.detectedAtMs <= 1600L }
                } else {
                    null
                }
                val aiTel = tacticalAiEngine.update(
                    nowMs = nowMs,
                    botConfig = mergedCfg,
                    aiConfig = aiCfg,
                    hardware = aiHardware,
                    playerHpPercent = botTelSnap.playerHpPercent,
                    killRewardTimestampMs = ocrSnap.killRewardTimestampMs,
                    activeNpcName = botTelSnap.activeNpcName ?: freshOcr?.matchedTargetName,
                    activeAmmoSlot = botTelSnap.activeAmmoSlot,
                    radiation = freshRad,
                )
                AiStateBus.publishTelemetry(aiTel)

                val freshPortals = botTelSnap.detectedPortals.filter { nowMs - it.detectedAtMs <= 1600L }
                val freshJumpPrompt = ocrSnap.jumpPrompt?.takeIf { nowMs - it.detectedAtMs <= 1600L }

                // Refresh live earnings rates & evaluate Quest / Quota map-switch rules
                BotStateBus.refreshEarningsRates(nowMs)
                val questEval = BotStateBus.evaluateQuestQuota(nowMs, mergedCfg)
                if (questEval.triggeredNextMap != null) {
                    val dest = questEval.triggeredNextMap
                    val updatedCfg = botCfg.copy(
                        portalDetectionEnabled = true,
                        autoJumpToTargetMap = true,
                        targetMapLabel = dest,
                        questQuotaEnabled = false,
                    )
                    BotStateBus.updateConfig(updatedCfg)
                    BotStateBus.appendLog("GÖREV KOTA", "Kota tamamlandı → $dest haritasına geçiliyor", nowMs)
                    serviceScope.launch(Dispatchers.IO) {
                        (application as SpaceAcesApp).settingsRepository.saveBotConfig(updatedCfg)
                    }
                }
                BotStateBus.updateQuestAndCycleTelemetry(
                    questLabel = questEval.label,
                    questRatio = questEval.ratio,
                    cycleLabel = botStateMachine.cycleStatusSummary(nowMs, mergedCfg),
                    savedReturnMap = botStateMachine.savedReturnMapSnapshot(),
                )

                val effectiveCfg = BotStateBus.config.value.copy(
                    yOffsetPx = ocrCfg.yOffsetPx,
                    tapDurationMs = ocrCfg.tapDurationMs,
                )
                val decision = botStateMachine.decide(
                    nowMs = nowMs,
                    config = effectiveCfg,
                    serviceConnected = iTel.serviceConnected,
                    isArmed = iTel.status == InteractionStatus.ARMED,
                    isGestureInFlight = iTel.isGestureInFlight,
                    lastDispatchMs = InteractionStateBus.getLastDispatchMs(),
                    ocrDetection = freshOcr,
                    visualEnemy = visualEnemy,
                    collectibleTarget = freshCollectible,
                    screenWidthPx = screenW,
                    screenHeightPx = screenH,
                    playerHpPercent = botTelSnap.playerHpPercent,
                    npcRules = CaptureStateBus.npcTargets.value,
                    respawnPrompt = freshRespawn,
                    killRewardTimestampMs = ocrSnap.killRewardTimestampMs,
                    aiSuggestedFleeHpPercent = if (aiCfg.aiEnabled && aiCfg.predictiveFleeEnabled) aiTel.predictedFleeHpPercent else null,
                    aiRadiationDanger = aiCfg.aiEnabled && aiCfg.radiationVisionEnabled && aiTel.radiationDangerActive,
                    aiRadiationEscapeX = aiTel.escapeVectorX,
                    aiRadiationEscapeY = aiTel.escapeVectorY,
                    aiPreferredWaypointIndex = if (aiCfg.aiEnabled && aiCfg.smartSectorEnabled) aiTel.preferredWaypointIndex else null,
                    aiOrbitScale = if (aiCfg.aiEnabled) aiTel.recommendedOrbitScale else null,
                    detectedPortals = freshPortals,
                    currentMapName = botTelSnap.currentMapName ?: ocrSnap.currentMapName,
                    jumpPrompt = freshJumpPrompt,
                    bonusBoxHit = freshBonusBox,
                    boxRewardTimestampMs = ocrSnap.boxRewardTimestampMs,
                    nothingToCollectTimestampMs = ocrSnap.nothingToCollectTimestampMs,
                )

                when (decision) {
                    is BotTickDecision.Hold -> {
                        BotStateBus.updateState(decision.state, decision.reason)
                    }
                    is BotTickDecision.Act -> {
                        val dispatched = InteractionStateBus.dispatchSwipeIfAllowed(decision.command)
                        if (dispatched) {
                            when (decision.kind) {
                                BotActionKind.OCR_LOCK -> tacticalAiEngine.recordEngagementStart(
                                    npcName = decision.activeNpcName ?: "NPC",
                                    ammoSlot = decision.activeAmmoSlot ?: botTelSnap.activeAmmoSlot,
                                    nowMs = nowMs,
                                )
                                BotActionKind.VISUAL_LOCK -> tacticalAiEngine.recordEngagementStart(
                                    npcName = "Düşman",
                                    ammoSlot = botTelSnap.activeAmmoSlot,
                                    nowMs = nowMs,
                                )
                                BotActionKind.COLLECT, BotActionKind.COLLECT_TAP -> tacticalAiEngine.recordBoxFound()
                                BotActionKind.PATROL_MINIMAP -> {
                                    decision.waypointIndex?.let { tacticalAiEngine.recordPatrolSector(it) }
                                    tacticalAiEngine.recordEmptyPatrolPenalty()
                                }
                                else -> Unit
                            }
                            BotStateBus.recordAction(
                                state = decision.nextState,
                                kind = decision.kind,
                                reason = decision.reason,
                                xNorm = decision.xNorm,
                                yNorm = decision.yNorm,
                                nowMs = nowMs,
                                endXNorm = decision.endXNorm,
                                endYNorm = decision.endYNorm,
                                activeNpcName = decision.activeNpcName,
                                activeAmmoSlot = decision.activeAmmoSlot,
                            )
                            updateNotification(paused = false, force = false)
                        } else {
                            BotStateBus.updateState(decision.nextState, "Dokunma kuyruğu dolu")
                        }
                    }
                }
            }
        }
    }

    private fun FrameAnalysisSnapshot.sourceWidthFallback(ocrW: Int, statsW: Int): Int =
        if (statsW > 0) statsW else ocrW

    private fun FrameAnalysisSnapshot.sourceHeightFallback(ocrH: Int, statsH: Int): Int =
        if (statsH > 0) statsH else ocrH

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
        val isRotatedLandscape = rotation == Surface.ROTATION_90 || rotation == Surface.ROTATION_270

        val windowManager = getSystemService(WindowManager::class.java)
        val mode = defaultDisplay?.mode

        val rawWidth: Int
        val rawHeight: Int
        val densityDpi: Int

        if (mode != null && mode.physicalWidth > 0 && mode.physicalHeight > 0) {
            val shortSide = minOf(mode.physicalWidth, mode.physicalHeight)
            val longSide = maxOf(mode.physicalWidth, mode.physicalHeight)
            rawWidth = if (isRotatedLandscape) longSide else shortSide
            rawHeight = if (isRotatedLandscape) shortSide else longSide
            densityDpi = resources.configuration.densityDpi.coerceAtLeast(DisplayMetrics.DENSITY_MEDIUM)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.currentWindowMetrics.bounds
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

        // Keep virtual display sharp enough (up to 1600px on Dimensity 9500 Turbo, scaled down on balanced/eco)
        // so small in-game NPC names remain clearly legible for Google ML Kit OCR.
        val aiCfg = AiStateBus.config.value
        val maxEdge = if (aiCfg.aiEnabled && aiCfg.adaptiveTurboEnabled) {
            AiStateBus.hardwareProfile.value.tier.recommendedCaptureMaxEdge.toFloat()
        } else {
            1600f
        }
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
            newReader.setOnImageAvailableListener({ imgReader ->
                handleImageAvailable(imgReader)
            }, handler)
            imageReader = newReader
            vd.setSurface(newReader.surface)
            vd.resize(next.width, next.height, next.densityDpi)
            oldReader?.setOnImageAvailableListener(null, null)
            oldReader?.close()
            tracker.reset()
        } catch (_: Exception) {
            // Keep existing surface if device temporarily rejects resize mid-transition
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
        if (!force && now - lastNotificationUpdateMs < 900L) {
            return
        }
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

        val toggleActionIntent = Intent(this, ScreenCaptureService::class.java).apply {
            action = if (paused) ACTION_RESUME else ACTION_PAUSE
        }
        val togglePendingIntent = PendingIntent.getService(
            this,
            1,
            toggleActionIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val armActionIntent = Intent(this, ScreenCaptureService::class.java).apply {
            action = ACTION_TOGGLE_ARM
        }
        val armPendingIntent = PendingIntent.getService(
            this,
            3,
            armActionIntent,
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

        val iTelemetry = InteractionStateBus.telemetry.value
        val botTel = BotStateBus.telemetry.value

        val title = getString(
            if (paused) R.string.notification_title_paused else R.string.notification_title_active
        )
        val text = when {
            paused -> "Duraklatıldı — devam etmek için Sürdür'e dokunun."
            !iTelemetry.serviceConnected -> "Erişilebilirlik KAPALI — ayarlardan etkinleştirin."
            else -> "${botTel.state.label} • ${botTel.statusReason} • Tap: ${botTel.totalTaps} [${iTelemetry.status.label}]"
        }

        val armActionLabel = if (iTelemetry.status == InteractionStatus.ARMED) "Tap Duraklat" else "Tap Başlat"

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_reticle)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(contentPendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(
                0,
                getString(if (paused) R.string.notification_action_resume else R.string.notification_action_pause),
                togglePendingIntent,
            )

        if (iTelemetry.serviceConnected && iTelemetry.status != InteractionStatus.EMERGENCY_STOPPED) {
            builder.addAction(0, armActionLabel, armPendingIntent)
        }

        return builder
            .addAction(
                0,
                getString(R.string.notification_action_stop),
                stopPendingIntent,
            )
            .build()
    }

    private fun releaseProjectionResources() {
        try {
            displayManager?.unregisterDisplayListener(displayListener)
        } catch (_: Exception) {
        }
        displayManager = null

        try {
            virtualDisplay?.release()
        } catch (_: Exception) {
        }
        virtualDisplay = null

        try {
            imageReader?.setOnImageAvailableListener(null, null)
            imageReader?.close()
        } catch (_: Exception) {
        }
        imageReader = null

        try {
            mediaProjection?.unregisterCallback(projectionCallback)
            mediaProjection?.stop()
        } catch (_: Exception) {
        }
        mediaProjection = null

        captureThread?.quitSafely()
        captureThread = null
        captureHandler = null
    }

    private fun stopCaptureAndSelf() {
        botLoopJob?.cancel()
        botLoopJob = null
        releaseProjectionResources()
        if (InteractionStateBus.telemetry.value.status == InteractionStatus.ARMED) {
            InteractionStateBus.pause()
        }
        BotStateBus.updateState(BotState.STOPPED, "Bot durduruldu")
        if (CaptureStateBus.status.value != CaptureStatus.ERROR) {
            CaptureStateBus.updateStatus(CaptureStatus.IDLE)
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        botLoopJob?.cancel()
        botLoopJob = null
        releaseProjectionResources()
        npcOcrProcessor.close()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "space_aces_capture_channel"
        const val NOTIFICATION_ID = 4107
        private const val VIRTUAL_DISPLAY_NAME = "SpaceAcesAnalysisDisplay"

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
                        context.getString(R.string.notification_channel_name),
                        NotificationManager.IMPORTANCE_LOW,
                    ).apply {
                        description = context.getString(R.string.notification_channel_desc)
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
