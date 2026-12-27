package com.example.ui

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.SpaceAcesApp
import com.example.bot.BonusBoxHit
import com.example.bot.BonusBoxKind
import com.example.bot.BotConfig
import com.example.bot.BotState
import com.example.bot.BotStateBus
import com.example.bot.BotTelemetry
import com.example.bot.BoxCollectorBus
import com.example.bot.BoxTeachDraft
import com.example.bot.LearnedBoxPrototype
import com.example.bot.LearnedBoxRegistry
import com.example.capture.CaptureStateBus
import com.example.capture.ScreenCaptureService
import com.example.core.CaptureStatus
import com.example.core.TargetGameProfile
import com.example.core.TargetGameStatus
import com.example.core.VisionConfig
import com.example.interaction.GameInteractionService
import com.example.interaction.InteractionStateBus
import com.example.interaction.InteractionStatus
import com.example.interaction.InteractionTelemetry
import com.example.collector.CollectorPhase
import com.example.collector.StrictBoxDetector
import com.example.overlay.FloatingBotOverlayService
import com.example.vision.BoxSampleExtractor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class CollectorTab(val label: String) {
    CONTROL("Kontrol"),
    TEACH("Öğret"),
    SETTINGS("Ayarlar"),
}

data class CollectorUiState(
    val selectedTab: CollectorTab = CollectorTab.CONTROL,
    val status: CaptureStatus = CaptureStatus.IDLE,
    val previewBitmap: Bitmap? = null,
    val isPhotoLoaded: Boolean = false,
    val detectedBoxes: List<BonusBoxHit> = emptyList(),
    val lockedTarget: BonusBoxHit? = null,
    val collectorPhase: CollectorPhase = CollectorPhase.IDLE_SEARCHING,
    val bonusCollectedCount: Long = 0L,
    val giftCollectedCount: Long = 0L,
    val activeCollectingKind: BonusBoxKind? = null,
    val botConfig: BotConfig = BoxCollectorBus.enforceBoxOnly(BotConfig.userSelectableInitial()),
    val botTelemetry: BotTelemetry = BotTelemetry(),
    val visionConfig: VisionConfig = VisionConfig(),
    val interactionTelemetry: InteractionTelemetry = InteractionTelemetry(),
    val targetGameStatus: TargetGameStatus = TargetGameStatus(),
    val hasOverlayPermission: Boolean = false,
    val learnedBoxes: List<LearnedBoxPrototype> = emptyList(),
    val boxTeachDraft: BoxTeachDraft? = null,
    val statusMessage: String? = null,
    val lastError: String? = null,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as SpaceAcesApp
    private val settingsRepo = app.settingsRepository
    private var loadedPhotoBitmap: Bitmap? = null

    private val _selectedTab = MutableStateFlow(CollectorTab.CONTROL)
    private val _isPhotoLoaded = MutableStateFlow(false)
    private val _targetGameStatus = MutableStateFlow(
        TargetGameProfile.inspectDeviceAndGame(application.applicationContext)
    )
    private val _hasOverlayPermission = MutableStateFlow(
        FloatingBotOverlayService.canDrawOverlays(application.applicationContext)
    )
    private val _learnedBoxes = MutableStateFlow(LearnedBoxRegistry.getAll())
    private val _boxTeachDraft = MutableStateFlow<BoxTeachDraft?>(null)
    private val _statusMessage = MutableStateFlow<String?>(null)

    private val captureFlow = combine(
        CaptureStateBus.status,
        CaptureStateBus.previewBitmap,
        CaptureStateBus.liveConfig,
        CaptureStateBus.lastError,
    ) { status, bitmap, vCfg, err ->
        CaptureSlice(status, bitmap, vCfg, err)
    }

    private val lockFlow = combine(
        BoxCollectorBus.lockedTarget,
        BoxCollectorBus.collectorPhase,
    ) { locked, phase -> locked to phase }

    private val boxFlow = combine(
        BoxCollectorBus.detectedBoxes,
        lockFlow,
        BoxCollectorBus.bonusCollectedCount,
        BoxCollectorBus.giftCollectedCount,
        _learnedBoxes,
    ) { hits, lockPair, bonusCount, giftCount, protos ->
        BoxSlice(hits, lockPair.first, lockPair.second, bonusCount, giftCount, lockPair.first?.kind, protos)
    }

    private val uiSliceFlow = combine(
        _selectedTab,
        _isPhotoLoaded,
        _hasOverlayPermission,
        _boxTeachDraft,
        _statusMessage,
    ) { tab, photoLoaded, overlayPerm, draft, msg ->
        UiSlice(tab, photoLoaded, overlayPerm, draft, msg)
    }

    private val systemFlow = combine(
        BotStateBus.config,
        BotStateBus.telemetry,
        InteractionStateBus.telemetry,
        _targetGameStatus,
    ) { botCfg, botTel, iTel, gameStatus ->
        SystemSlice(BoxCollectorBus.enforceBoxOnly(botCfg), botTel, iTel, gameStatus)
    }

    val uiState: StateFlow<CollectorUiState> = combine(
        captureFlow,
        boxFlow,
        uiSliceFlow,
        systemFlow,
    ) { cap, box, ui, sys ->
        CollectorUiState(
            selectedTab = ui.tab,
            status = cap.status,
            previewBitmap = cap.bitmap,
            isPhotoLoaded = ui.photoLoaded,
            detectedBoxes = box.hits,
            lockedTarget = box.lockedTarget,
            collectorPhase = box.phase,
            bonusCollectedCount = box.bonusCount,
            giftCollectedCount = box.giftCount,
            activeCollectingKind = box.activeKind,
            botConfig = sys.botConfig,
            botTelemetry = sys.botTelemetry,
            visionConfig = cap.visionConfig,
            interactionTelemetry = sys.interactionTelemetry,
            targetGameStatus = sys.gameStatus,
            hasOverlayPermission = ui.overlayPerm,
            learnedBoxes = box.protos,
            boxTeachDraft = ui.draft,
            statusMessage = ui.message,
            lastError = cap.error,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = CollectorUiState(),
    )

    init {
        viewModelScope.launch {
            settingsRepo.settingsFlow.collect { saved ->
                val enforced = BoxCollectorBus.enforceBoxOnly(saved.botConfig)
                BotStateBus.updateConfig(enforced)
                CaptureStateBus.updateConfig(saved.config)
                LearnedBoxRegistry.setAll(saved.learnedBoxes)
                _learnedBoxes.value = saved.learnedBoxes
            }
        }
        refreshEnvironment(application.applicationContext)
    }

    fun selectTab(tab: CollectorTab) {
        _selectedTab.value = tab
    }

    fun dismissStatusMessage() {
        _statusMessage.value = null
    }

    fun clearError() {
        CaptureStateBus.clearError()
    }

    fun refreshEnvironment(context: Context) {
        _targetGameStatus.value = TargetGameProfile.inspectDeviceAndGame(context)
        val (w, h) = GameInteractionService.resolveScreenSizePx(context)
        InteractionStateBus.refreshConnectionStatus(context, w, h)
        _hasOverlayPermission.value = FloatingBotOverlayService.canDrawOverlays(context)
    }

    fun onPermissionRequestStarted() {
        CaptureStateBus.updateStatus(CaptureStatus.REQUESTING_PERMISSION)
    }

    fun onPermissionDenied(message: String) {
        CaptureStateBus.updateStatus(CaptureStatus.ERROR, error = message)
    }

    fun pauseCapture(context: Context) {
        ScreenCaptureService.sendAction(context, ScreenCaptureService.ACTION_PAUSE)
    }

    fun resumeCapture(context: Context) {
        val (w, h) = GameInteractionService.resolveScreenSizePx(context)
        InteractionStateBus.refreshConnectionStatus(context, w, h)
        if (InteractionStateBus.telemetry.value.serviceConnected) {
            if (InteractionStateBus.telemetry.value.status == InteractionStatus.EMERGENCY_STOPPED) {
                InteractionStateBus.clearEmergencyStop()
            }
            InteractionStateBus.start()
        }
        ScreenCaptureService.sendAction(context, ScreenCaptureService.ACTION_RESUME)
    }

    fun stopCapture(context: Context) {
        InteractionStateBus.pause()
        BotStateBus.updateState(BotState.STOPPED, "Durduruldu")
        ScreenCaptureService.sendAction(context, ScreenCaptureService.ACTION_STOP)
    }

    fun toggleBonusBoxes() {
        updateBotConfig { curr ->
            curr.copy(collectBonusEnabled = !curr.collectBonusEnabled)
        }
        reanalyzeLoadedPhotoIfPresent()
    }

    fun toggleGiftBoxes() {
        updateBotConfig { curr ->
            curr.copy(collectGiftEnabled = !curr.collectGiftEnabled)
        }
        reanalyzeLoadedPhotoIfPresent()
    }

    fun updateBotConfig(transform: (BotConfig) -> BotConfig) {
        val next = BoxCollectorBus.enforceBoxOnly(transform(BotStateBus.config.value))
        BotStateBus.updateConfig(next)
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepo.saveBotConfig(next)
        }
    }

    fun updateAutoLaunchGame(enabled: Boolean) {
        val next = CaptureStateBus.liveConfig.value.copy(autoLaunchGameOnStart = enabled)
        CaptureStateBus.updateConfig(next)
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepo.saveConfig(next)
        }
    }

    fun resetCounters() {
        BoxCollectorBus.resetSessionCounters()
        _statusMessage.value = "Sayaçlar sıfırlandı"
    }

    fun resetCalibrationDefaults() {
        val defaults = BotConfig.userSelectableInitial()
        updateBotConfig { curr ->
            curr.copy(
                joystickX = defaults.joystickX,
                joystickY = defaults.joystickY,
                joystickRadiusNorm = defaults.joystickRadiusNorm,
                collectButtonX = defaults.collectButtonX,
                collectButtonY = defaults.collectButtonY,
            )
        }
        _statusMessage.value = "Joystick ve TOPLA varsayılana döndürüldü"
    }

    fun openAccessibilitySettings(context: Context) {
        GameInteractionService.openAccessibilitySettings(context)
    }

    fun openAppInfoSettings(context: Context) {
        GameInteractionService.openAppInfoSettings(context)
    }

    fun launchGame(context: Context) {
        val ok = TargetGameProfile.launchGame(context)
        if (!ok) {
            _statusMessage.value = "Space Aces cihazda bulunamadı"
        }
    }

    fun toggleFloatingOverlay(context: Context) {
        if (!FloatingBotOverlayService.canDrawOverlays(context)) {
            FloatingBotOverlayService.openOverlaySettings(context)
            return
        }
        if (BotStateBus.telemetry.value.isOverlayRunning) {
            FloatingBotOverlayService.stop(context)
        } else {
            FloatingBotOverlayService.start(context)
        }
    }

    fun openCalibrationOverlay(context: Context) {
        if (!FloatingBotOverlayService.canDrawOverlays(context)) {
            FloatingBotOverlayService.openOverlaySettings(context)
            return
        }
        if (!BotStateBus.telemetry.value.isOverlayRunning) {
            FloatingBotOverlayService.start(context)
        }
        FloatingBotOverlayService.toggleCalibration(context)
    }

    fun analyzeSelectedImage(context: Context, uri: Uri) {
        viewModelScope.launch {
            val bitmap = withContext(Dispatchers.IO) { decodeScaledBitmap(context, uri, 960) }
            if (bitmap == null) {
                CaptureStateBus.updateStatus(CaptureStatus.ERROR, error = "Görsel açılamadı.")
                return@launch
            }
            loadedPhotoBitmap = bitmap
            _isPhotoLoaded.value = true
            CaptureStateBus.updateStatus(CaptureStatus.ANALYZING_PHOTO)
            runStaticBoxDetection(bitmap)
        }
    }

    fun clearLoadedFrame() {
        loadedPhotoBitmap = null
        _isPhotoLoaded.value = false
        BoxCollectorBus.clearDetections()
        CaptureStateBus.clearPreview()
        if (CaptureStateBus.status.value == CaptureStatus.ANALYZING_PHOTO) {
            CaptureStateBus.updateStatus(CaptureStatus.IDLE)
        }
    }

    fun handlePreviewTap(normX: Float, normY: Float) {
        val bmp = loadedPhotoBitmap ?: CaptureStateBus.previewBitmap.value ?: return
        viewModelScope.launch(Dispatchers.Default) {
            val draft = BoxSampleExtractor.extractFromBitmap(
                bitmap = bmp,
                normX = normX,
                normY = normY,
                sourceLabel = if (_isPhotoLoaded.value) "photo" else "live",
            )
            _boxTeachDraft.value = draft
        }
    }

    fun dismissBoxTeachSheet() {
        _boxTeachDraft.value = null
    }

    fun teachBoxFromDraft(kind: BonusBoxKind, isNegativeSuppression: Boolean) {
        val draft = _boxTeachDraft.value ?: return
        _boxTeachDraft.value = null
        val proto = draft.candidate.copy(
            id = System.currentTimeMillis(),
            kind = kind,
            isNegativeSuppression = isNegativeSuppression,
        )
        val updated = LearnedBoxRegistry.add(proto)
        _learnedBoxes.value = updated
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepo.saveLearnedBoxes(updated)
        }
        _statusMessage.value = when {
            isNegativeSuppression -> "Nokta yoksayıldı"
            kind == BonusBoxKind.GIFT_BOX -> "Hediye Kutusu öğretildi"
            else -> "Bonus Kutusu öğretildi"
        }
        reanalyzeLoadedPhotoIfPresent()
    }

    fun deleteLearnedBox(id: Long) {
        val updated = LearnedBoxRegistry.remove(id)
        _learnedBoxes.value = updated
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepo.saveLearnedBoxes(updated)
        }
        reanalyzeLoadedPhotoIfPresent()
    }

    fun clearAllLearnedBoxes() {
        val updated = LearnedBoxRegistry.clearAll()
        _learnedBoxes.value = updated
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepo.saveLearnedBoxes(updated)
        }
        _statusMessage.value = "Öğretilen imzalar temizlendi"
        reanalyzeLoadedPhotoIfPresent()
    }

    private fun reanalyzeLoadedPhotoIfPresent() {
        val bmp = loadedPhotoBitmap ?: return
        viewModelScope.launch {
            runStaticBoxDetection(bmp)
        }
    }

    private suspend fun runStaticBoxDetection(bitmap: Bitmap) {
        val cfg = BoxCollectorBus.enforceBoxOnly(BotStateBus.config.value)
        val hits = withContext(Dispatchers.Default) {
            val w = bitmap.width
            val h = bitmap.height
            val pixels = IntArray(w * h)
            bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
            val fullScreenHits = StrictBoxDetector.detectCandidates(
                pixels = pixels,
                width = w,
                height = h,
                config = cfg,
                ignoreHudExclusions = false,
            )
            val resolved = if (fullScreenHits.isNotEmpty()) {
                fullScreenHits
            } else {
                // Close-up or cropped user screenshots may place crates anywhere in the frame
                StrictBoxDetector.detectCandidates(
                    pixels = pixels,
                    width = w,
                    height = h,
                    config = cfg,
                    ignoreHudExclusions = true,
                )
            }
            BoxCollectorBus.filterAllowed(resolved, cfg)
        }

        BoxCollectorBus.updateDetectedBoxes(hits)
        CaptureStateBus.publishFrame(
            bitmap = bitmap,
            snapshot = com.example.core.FrameAnalysisSnapshot(
                timestampMs = System.currentTimeMillis(),
                aspectRatio = if (bitmap.height > 0) bitmap.width.toFloat() / bitmap.height else 16f / 9f,
                isFromPhoto = true,
            ),
            sourceWidth = bitmap.width,
            sourceHeight = bitmap.height,
            analysisWidth = bitmap.width,
            analysisHeight = bitmap.height,
            classCounts = emptyMap(),
            maskBitmap = null,
        )
        _statusMessage.value = if (hits.isEmpty()) {
            "Kutu bulunamadı — öğretmek için üzerine dokun"
        } else {
            val b = hits.count { it.kind == BonusBoxKind.BLUE_BONUS }
            val g = hits.count { it.kind == BonusBoxKind.GIFT_BOX }
            "Tespit: $b Bonus • $g Hediye"
        }
    }

    private fun decodeScaledBitmap(context: Context, uri: Uri, maxEdge: Int): Bitmap? {
        return try {
            val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val src = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val largest = maxOf(info.size.width, info.size.height)
                    if (largest > maxEdge) {
                        val scale = maxEdge.toFloat() / largest
                        decoder.setTargetSize(
                            (info.size.width * scale).toInt().coerceAtLeast(1),
                            (info.size.height * scale).toInt().coerceAtLeast(1),
                        )
                    }
                }
            } else {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
            } ?: return null
            if (raw.config == Bitmap.Config.ARGB_8888) raw else raw.copy(Bitmap.Config.ARGB_8888, false)
        } catch (_: Exception) {
            null
        }
    }

    private data class CaptureSlice(
        val status: CaptureStatus,
        val bitmap: Bitmap?,
        val visionConfig: VisionConfig,
        val error: String?,
    )

    private data class BoxSlice(
        val hits: List<BonusBoxHit>,
        val lockedTarget: BonusBoxHit?,
        val phase: CollectorPhase,
        val bonusCount: Long,
        val giftCount: Long,
        val activeKind: BonusBoxKind?,
        val protos: List<LearnedBoxPrototype>,
    )

    private data class UiSlice(
        val tab: CollectorTab,
        val photoLoaded: Boolean,
        val overlayPerm: Boolean,
        val draft: BoxTeachDraft?,
        val message: String?,
    )

    private data class SystemSlice(
        val botConfig: BotConfig,
        val botTelemetry: BotTelemetry,
        val interactionTelemetry: InteractionTelemetry,
        val gameStatus: TargetGameStatus,
    )
}
