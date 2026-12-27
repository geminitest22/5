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
import com.example.ai.AiConfig
import com.example.ai.AiHardwareProfile
import com.example.ai.AiStateBus
import com.example.ai.AiTelemetry
import com.example.bot.BonusBoxKind
import com.example.bot.BotConfig
import com.example.bot.BotStateBus
import com.example.bot.BotTelemetry
import com.example.bot.BoxTeachDraft
import com.example.bot.LearnedBoxPrototype
import com.example.bot.LearnedBoxRegistry
import com.example.capture.CaptureStateBus
import com.example.capture.ScreenCaptureService
import com.example.overlay.FloatingBotOverlayService
import com.example.core.AppTab
import com.example.core.AssistantMode
import com.example.core.CaptureStatus
import com.example.core.DetectionStats
import com.example.core.FrameAnalysisSnapshot
import com.example.core.GameObjectClass
import com.example.core.LearnedPrototype
import com.example.core.TargetGameProfile
import com.example.core.TargetGameStatus
import com.example.core.TrackedObject
import com.example.core.VisionConfig
import com.example.interaction.GameInteractionService
import com.example.interaction.GesturePlanResult
import com.example.interaction.GesturePlanner
import com.example.interaction.InteractionConfig
import com.example.interaction.InteractionStateBus
import com.example.interaction.InteractionStatus
import com.example.interaction.InteractionTelemetry
import com.example.ocr.MlKitNpcOcrProcessor
import com.example.ocr.NpcOcrConfig
import com.example.ocr.NpcOcrSnapshot
import com.example.ocr.NpcTargetEntry
import com.example.ocr.TargetingMode
import com.example.tracking.MultiClassTracker
import com.example.tracking.TargetSelector
import com.example.vision.AndroidFrameAdapter
import com.example.vision.BonusBoxDetector
import com.example.vision.BoxSampleExtractor
import com.example.vision.OpenCvSceneAnalyzer
import com.example.vision.PortalDetector
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class MainUiState(
    val selectedTab: AppTab = AppTab.HUD,
    val status: CaptureStatus = CaptureStatus.IDLE,
    val mode: AssistantMode = AssistantMode.ASSISTED,
    val config: VisionConfig = VisionConfig(),
    val previewBitmap: Bitmap? = null,
    val maskPreviewBitmap: Bitmap? = null,
    val displayOrientation: String = "PORTRAIT",
    val snapshot: FrameAnalysisSnapshot = FrameAnalysisSnapshot(),
    val stats: DetectionStats = DetectionStats(),
    val manualPinnedTrackId: Int? = null,
    val lastError: String? = null,
    val isPhotoLoaded: Boolean = false,
    val targetGameStatus: TargetGameStatus = TargetGameStatus(),
    val selectedForCorrection: TrackedObject? = null,
    val learnedPrototypes: List<LearnedPrototype> = emptyList(),
    val interactionTelemetry: InteractionTelemetry = InteractionTelemetry(),
    val interactionConfig: InteractionConfig = InteractionConfig(),
    val npcTargets: List<NpcTargetEntry> = emptyList(),
    val npcOcrConfig: NpcOcrConfig = NpcOcrConfig(),
    val npcOcrSnapshot: NpcOcrSnapshot = NpcOcrSnapshot(),
    val botConfig: BotConfig = BotConfig.userSelectableInitial(),
    val botTelemetry: BotTelemetry = BotTelemetry(),
    val hasOverlayPermission: Boolean = false,
    val aiConfig: AiConfig = AiConfig.userSelectableInitial(),
    val aiTelemetry: AiTelemetry = AiTelemetry(),
    val aiHardwareProfile: AiHardwareProfile = AiHardwareProfile(),
    val showFeaturePicker: Boolean = false,
    val askFeaturesOnLaunch: Boolean = false,
    val learnedBoxes: List<LearnedBoxPrototype> = emptyList(),
    val boxTeachDraft: BoxTeachDraft? = null,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as SpaceAcesApp
    private val settingsRepo = app.settingsRepository
    private val prototypeStore = app.prototypeStore
    private val learner = app.prototypeLearner
    private val photoAnalyzer = OpenCvSceneAnalyzer(learner)
    private val photoNpcOcr = MlKitNpcOcrProcessor()
    private val photoTracker = MultiClassTracker()
    private var loadedPhotoBitmap: Bitmap? = null

    private val _selectedTab = MutableStateFlow(AppTab.HUD)
    val selectedTab: StateFlow<AppTab> = _selectedTab.asStateFlow()

    private val _isPhotoLoaded = MutableStateFlow(false)
    private val _targetGameStatus = MutableStateFlow(
        TargetGameProfile.inspectDeviceAndGame(application.applicationContext)
    )
    private val _selectedForCorrection = MutableStateFlow<TrackedObject?>(null)
    private val _learnedPrototypes = MutableStateFlow(learner.getPrototypes())
    private val _hasOverlayPermission = MutableStateFlow(
        FloatingBotOverlayService.canDrawOverlays(application.applicationContext)
    )
    private val _showFeaturePicker = MutableStateFlow(false)
    private val _askFeaturesOnLaunch = MutableStateFlow(false)
    private val _learnedBoxes = MutableStateFlow(LearnedBoxRegistry.getAll())
    private val _boxTeachDraft = MutableStateFlow<BoxTeachDraft?>(null)
    private var hasEvaluatedLaunchPicker = false

    val uiState: StateFlow<MainUiState> = combine(
        combine(
            _selectedTab,
            CaptureStateBus.status,
            CaptureStateBus.liveMode,
            CaptureStateBus.liveConfig,
            CaptureStateBus.previewBitmap,
        ) { tab, status, mode, config, bitmap ->
            Quint(tab, status, mode, config, bitmap)
        },
        combine(
            CaptureStateBus.snapshot,
            CaptureStateBus.stats,
            CaptureStateBus.manualPinnedTrackId,
            CaptureStateBus.lastError,
            _isPhotoLoaded,
        ) { snapshot, stats, pinned, error, photoLoaded ->
            Quint(snapshot, stats, pinned, error, photoLoaded)
        },
        combine(
            CaptureStateBus.maskPreviewBitmap,
            CaptureStateBus.displayOrientation,
            _targetGameStatus,
            _selectedForCorrection,
            _learnedPrototypes,
        ) { maskBitmap, orientation, gameStatus, selectedObj, protos ->
            Quint(maskBitmap, orientation, gameStatus, selectedObj, protos)
        },
        combine(
            InteractionStateBus.telemetry,
            InteractionStateBus.config,
            CaptureStateBus.npcTargets,
            CaptureStateBus.npcOcrConfig,
            CaptureStateBus.npcOcrSnapshot,
        ) { iTelemetry, iConfig, npcTargets, npcOcrCfg, npcSnap ->
            Quint(iTelemetry, iConfig, npcTargets, npcOcrCfg, npcSnap)
        },
        combine(
            combine(
                BotStateBus.config,
                BotStateBus.telemetry,
                _hasOverlayPermission,
                _showFeaturePicker,
                _askFeaturesOnLaunch,
            ) { botCfg, botTel, hasOverlay, showPicker, askLaunch ->
                Quint(botCfg, botTel, hasOverlay, showPicker, askLaunch)
            },
            combine(
                combine(
                    AiStateBus.config,
                    AiStateBus.telemetry,
                    AiStateBus.hardwareProfile,
                ) { aiCfg, aiTel, aiHw ->
                    Triple(aiCfg, aiTel, aiHw)
                },
                combine(
                    _learnedBoxes,
                    _boxTeachDraft,
                ) { learnedBoxes, teachDraft ->
                    Pair(learnedBoxes, teachDraft)
                },
            ) { aiTriple, boxPack ->
                Pair(aiTriple, boxPack)
            },
        ) { botPack, aiAndBoxPack ->
            Pair(botPack, aiAndBoxPack)
        },
    ) { left, right, extra, interaction, botAndAi ->
        val botPack = botAndAi.first
        val aiPack = botAndAi.second.first
        val boxPack = botAndAi.second.second
        MainUiState(
            selectedTab = left.first,
            status = left.second,
            mode = left.third,
            config = left.fourth,
            previewBitmap = left.fifth,
            snapshot = right.first,
            stats = right.second,
            manualPinnedTrackId = right.third,
            lastError = right.fourth,
            isPhotoLoaded = right.fifth,
            maskPreviewBitmap = extra.first,
            displayOrientation = extra.second,
            targetGameStatus = extra.third,
            selectedForCorrection = extra.fourth,
            learnedPrototypes = extra.fifth,
            interactionTelemetry = interaction.first,
            interactionConfig = interaction.second,
            npcTargets = interaction.third,
            npcOcrConfig = interaction.fourth,
            npcOcrSnapshot = interaction.fifth,
            botConfig = botPack.first,
            botTelemetry = botPack.second,
            hasOverlayPermission = botPack.third,
            showFeaturePicker = botPack.fourth,
            askFeaturesOnLaunch = botPack.fifth,
            aiConfig = aiPack.first,
            aiTelemetry = aiPack.second,
            aiHardwareProfile = aiPack.third,
            learnedBoxes = boxPack.first,
            boxTeachDraft = boxPack.second,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = MainUiState(
            targetGameStatus = _targetGameStatus.value,
            learnedPrototypes = _learnedPrototypes.value,
            interactionTelemetry = InteractionStateBus.telemetry.value,
            interactionConfig = InteractionStateBus.config.value,
            npcTargets = CaptureStateBus.npcTargets.value,
            npcOcrConfig = CaptureStateBus.npcOcrConfig.value,
            npcOcrSnapshot = CaptureStateBus.npcOcrSnapshot.value,
            botConfig = BotStateBus.config.value,
            botTelemetry = BotStateBus.telemetry.value,
            hasOverlayPermission = _hasOverlayPermission.value,
            aiConfig = AiStateBus.config.value,
            aiTelemetry = AiStateBus.telemetry.value,
            aiHardwareProfile = AiStateBus.hardwareProfile.value,
            showFeaturePicker = _showFeaturePicker.value,
            askFeaturesOnLaunch = _askFeaturesOnLaunch.value,
            learnedBoxes = _learnedBoxes.value,
            boxTeachDraft = _boxTeachDraft.value,
        ),
    )

    init {
        CaptureStateBus.updateEngineType(photoAnalyzer.engineType)
        CaptureStateBus.updateLearningCounts(learner.positiveCount(), learner.suppressionCount())
        refreshInteractionStatus(application.applicationContext)

        viewModelScope.launch {
            settingsRepo.migrateBotCalibrationIfNeeded()
            settingsRepo.settingsFlow.collect { persisted ->
                CaptureStateBus.updateMode(persisted.mode)
                CaptureStateBus.updateConfig(persisted.config)
                InteractionStateBus.updateConfig(persisted.interactionConfig)
                CaptureStateBus.updateNpcTargets(persisted.npcTargets)
                CaptureStateBus.updateNpcOcrConfig(persisted.npcOcrConfig)
                com.example.bot.SpaceAcesMapNavigator.setLearnedRoutes(persisted.learnedPortalRoutes)
                BotStateBus.updateLearnedPortalCount(persisted.learnedPortalRoutes.size)
                LearnedBoxRegistry.setAll(persisted.learnedBoxes)
                _learnedBoxes.value = persisted.learnedBoxes
                _askFeaturesOnLaunch.value = persisted.askFeaturesOnLaunch

                if (!hasEvaluatedLaunchPicker) {
                    hasEvaluatedLaunchPicker = true
                    if (!persisted.featureSetupConfirmed || persisted.askFeaturesOnLaunch) {
                        val cleanBot = if (persisted.askFeaturesOnLaunch) {
                            BotConfig.userSelectableInitial().copy(
                                minimapLeft = persisted.botConfig.minimapLeft,
                                minimapTop = persisted.botConfig.minimapTop,
                                minimapRight = persisted.botConfig.minimapRight,
                                minimapBottom = persisted.botConfig.minimapBottom,
                                fireButtonX = persisted.botConfig.fireButtonX,
                                fireButtonY = persisted.botConfig.fireButtonY,
                                collectButtonX = persisted.botConfig.collectButtonX,
                                collectButtonY = persisted.botConfig.collectButtonY,
                                useCollectButton = persisted.botConfig.useCollectButton,
                                joystickX = persisted.botConfig.joystickX,
                                joystickY = persisted.botConfig.joystickY,
                                joystickRadiusNorm = persisted.botConfig.joystickRadiusNorm,
                                hpBarLeft = persisted.botConfig.hpBarLeft,
                                hpBarTop = persisted.botConfig.hpBarTop,
                                hpBarRight = persisted.botConfig.hpBarRight,
                                hpBarBottom = persisted.botConfig.hpBarBottom,
                                jumpButtonX = persisted.botConfig.jumpButtonX,
                                jumpButtonY = persisted.botConfig.jumpButtonY,
                            )
                        } else {
                            persisted.botConfig
                        }
                        val cleanAi = if (persisted.askFeaturesOnLaunch) {
                            AiConfig.userSelectableInitial().copy(liquidGlassBlurEnabled = persisted.aiConfig.liquidGlassBlurEnabled)
                        } else {
                            persisted.aiConfig
                        }
                        BotStateBus.updateConfig(cleanBot)
                        AiStateBus.updateConfig(cleanAi)
                        if (persisted.askFeaturesOnLaunch) {
                            settingsRepo.saveBotConfig(cleanBot)
                            settingsRepo.saveAiConfig(cleanAi)
                        }
                        _showFeaturePicker.value = true
                    } else {
                        BotStateBus.updateConfig(persisted.botConfig)
                        AiStateBus.updateConfig(persisted.aiConfig)
                    }
                } else {
                    BotStateBus.updateConfig(persisted.botConfig)
                    AiStateBus.updateConfig(persisted.aiConfig)
                }

                if (_isPhotoLoaded.value && CaptureStateBus.status.value == CaptureStatus.ANALYZING_PHOTO) {
                    rerunPhotoAnalysis(persisted.config, persisted.mode)
                }
            }
        }

        // Safety interlock: only auto-pause when transitioning FROM live CAPTURING to stopped/paused,
        // so arming Gesture Interaction before pressing Start Capture stays ARMED waiting for capture.
        viewModelScope.launch {
            var previousStatus = CaptureStateBus.status.value
            CaptureStateBus.status.collect { captureStatus ->
                if (previousStatus == CaptureStatus.CAPTURING &&
                    captureStatus != CaptureStatus.CAPTURING &&
                    InteractionStateBus.telemetry.value.status == InteractionStatus.ARMED
                ) {
                    InteractionStateBus.pause()
                }
                previousStatus = captureStatus
            }
        }
    }

    fun addNpcTarget(rawName: String) {
        val trimmed = rawName.trim()
        if (trimmed.isEmpty()) return
        val current = CaptureStateBus.npcTargets.value
        if (current.any { it.name.equals(trimmed, ignoreCase = true) }) return
        val updated = current + NpcTargetEntry(
            id = UUID.randomUUID().toString(),
            name = trimmed,
            enabled = true,
        )
        CaptureStateBus.updateNpcTargets(updated)
        viewModelScope.launch { settingsRepo.saveNpcTargets(updated) }
        if (_isPhotoLoaded.value && CaptureStateBus.status.value == CaptureStatus.ANALYZING_PHOTO) {
            rerunPhotoOcrOnly()
        }
    }

    fun toggleNpcTarget(id: String) {
        val updated = CaptureStateBus.npcTargets.value.map {
            if (it.id == id) it.copy(enabled = !it.enabled) else it
        }
        CaptureStateBus.updateNpcTargets(updated)
        viewModelScope.launch { settingsRepo.saveNpcTargets(updated) }
        if (_isPhotoLoaded.value && CaptureStateBus.status.value == CaptureStatus.ANALYZING_PHOTO) {
            rerunPhotoOcrOnly()
        }
    }

    fun deleteNpcTarget(id: String) {
        val updated = CaptureStateBus.npcTargets.value.filterNot { it.id == id }
        CaptureStateBus.updateNpcTargets(updated)
        viewModelScope.launch { settingsRepo.saveNpcTargets(updated) }
        if (_isPhotoLoaded.value && CaptureStateBus.status.value == CaptureStatus.ANALYZING_PHOTO) {
            rerunPhotoOcrOnly()
        }
    }

    fun updateNpcTargetRule(id: String, transform: (NpcTargetEntry) -> NpcTargetEntry) {
        val updated = CaptureStateBus.npcTargets.value.map {
            if (it.id == id) transform(it) else it
        }
        CaptureStateBus.updateNpcTargets(updated)
        viewModelScope.launch { settingsRepo.saveNpcTargets(updated) }
    }

    fun loadSpaceAcesNpcPresets(preset: com.example.ocr.SpaceAcesMapPreset = com.example.ocr.SpaceAcesMapPreset.X1) {
        val current = CaptureStateBus.npcTargets.value
        val toAdd = NpcTargetEntry.spaceAcesPresets(preset).filter { entry ->
            current.none { it.name.equals(entry.name, ignoreCase = true) }
        }
        if (toAdd.isEmpty()) return
        val updated = current + toAdd
        CaptureStateBus.updateNpcTargets(updated)
        viewModelScope.launch { settingsRepo.saveNpcTargets(updated) }
        if (_isPhotoLoaded.value && CaptureStateBus.status.value == CaptureStatus.ANALYZING_PHOTO) {
            rerunPhotoOcrOnly()
        }
    }

    fun updateNpcOcrConfig(transform: (NpcOcrConfig) -> NpcOcrConfig) {
        val next = transform(CaptureStateBus.npcOcrConfig.value)
        CaptureStateBus.updateNpcOcrConfig(next)
        BotStateBus.updateConfig { bot ->
            bot.copy(
                yOffsetPx = next.yOffsetPx,
                tapDurationMs = next.tapDurationMs,
                minTapCooldownMs = next.tapCooldownMs,
            )
        }
        viewModelScope.launch { settingsRepo.saveNpcOcrConfig(next) }
        if (_isPhotoLoaded.value && CaptureStateBus.status.value == CaptureStatus.ANALYZING_PHOTO) {
            rerunPhotoOcrOnly()
        }
    }

    private fun rerunPhotoOcrOnly() {
        val bitmap = loadedPhotoBitmap ?: return
        val ocrCfg = CaptureStateBus.npcOcrConfig.value
        val targets = CaptureStateBus.npcTargets.value
        val botCfg = BotStateBus.config.value
        photoNpcOcr.tryProcessFrame(
            sourceBitmap = bitmap,
            sourceWidth = bitmap.width,
            sourceHeight = bitmap.height,
            targets = targets,
            config = ocrCfg,
            bypassThrottle = true,
            botConfig = botCfg,
        ) { snap ->
            CaptureStateBus.publishNpcOcrSnapshot(snap)
            if (botCfg.portalDetectionEnabled) {
                val fused = com.example.vision.PortalDetector.fuse(
                    visualPortals = BotStateBus.telemetry.value.detectedPortals.filter { it.source != com.example.bot.PortalSource.OCR_CUE },
                    minimapPortals = emptyList(),
                    ocrPortalCues = snap.portalCues,
                    nowMs = System.currentTimeMillis(),
                )
                BotStateBus.updatePortalTelemetry(snap.currentMapName, fused)
            }
        }
    }

    override fun onCleared() {
        photoNpcOcr.close()
        super.onCleared()
    }

    fun refreshTargetGameStatus(context: Context) {
        _targetGameStatus.value = TargetGameProfile.inspectDeviceAndGame(context)
    }

    fun refreshOverlayPermission(context: Context) {
        _hasOverlayPermission.value = FloatingBotOverlayService.canDrawOverlays(context)
    }

    fun openOverlaySettings(context: Context) {
        FloatingBotOverlayService.openOverlaySettings(context)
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

    fun toggleOverlayCalibration(context: Context) {
        if (!FloatingBotOverlayService.canDrawOverlays(context)) {
            FloatingBotOverlayService.openOverlaySettings(context)
            return
        }
        if (!BotStateBus.telemetry.value.isOverlayRunning) {
            FloatingBotOverlayService.start(context)
        }
        FloatingBotOverlayService.toggleCalibration(context)
    }

    fun updateBotConfig(transform: (BotConfig) -> BotConfig) {
        val next = transform(BotStateBus.config.value)
        BotStateBus.updateConfig(next)
        CaptureStateBus.updateNpcOcrConfig(
            CaptureStateBus.npcOcrConfig.value.copy(
                yOffsetPx = next.yOffsetPx,
                tapDurationMs = next.tapDurationMs,
                tapCooldownMs = next.minTapCooldownMs,
            )
        )
        viewModelScope.launch { settingsRepo.saveBotConfig(next) }
    }

    fun resetBotCounters() {
        BotStateBus.resetCounters()
    }

    fun resetEarnings() {
        BotStateBus.resetEarnings()
    }

    fun clearLearnedPortals() {
        com.example.bot.SpaceAcesMapNavigator.clearLearnedRoutes()
        BotStateBus.updateLearnedPortalCount(0)
        viewModelScope.launch { settingsRepo.saveLearnedPortals(emptyList()) }
    }

    fun updateAiConfig(transform: (AiConfig) -> AiConfig) {
        val next = transform(AiStateBus.config.value)
        AiStateBus.updateConfig(next)
        viewModelScope.launch { settingsRepo.saveAiConfig(next) }
    }

    fun applyAiTurboPreset() {
        val hw = AiStateBus.hardwareProfile.value
        val nextAi = AiConfig(
            aiEnabled = true,
            adaptiveTurboEnabled = true,
            predictiveFleeEnabled = true,
            radiationVisionEnabled = true,
            smartSectorEnabled = true,
            autoLaserAdviceEnabled = true,
            liquidGlassBlurEnabled = hw.tier.recommendedGpuBlur && hw.hasRenderEffectBlur,
        )
        AiStateBus.updateConfig(nextAi)
        viewModelScope.launch { settingsRepo.saveAiConfig(nextAi) }

        val nextVision = CaptureStateBus.liveConfig.value.copy(
            analysisWidth = hw.tier.recommendedVisionWidth,
            targetFps = hw.tier.recommendedTargetFps,
        )
        CaptureStateBus.updateConfig(nextVision)
        viewModelScope.launch { settingsRepo.saveConfig(nextVision) }
    }

    fun openFeaturePicker() {
        _showFeaturePicker.value = true
    }

    fun dismissFeaturePicker() {
        _showFeaturePicker.value = false
    }

    fun applyFeatureSelection(
        selectedBot: BotConfig,
        selectedAi: AiConfig,
        askOnLaunch: Boolean,
    ) {
        val nextBot = selectedBot.copy(botEnabled = true)
        BotStateBus.updateConfig(nextBot)
        AiStateBus.updateConfig(selectedAi)
        _askFeaturesOnLaunch.value = askOnLaunch
        _showFeaturePicker.value = false
        viewModelScope.launch {
            settingsRepo.saveFeatureSelection(nextBot, selectedAi, askOnLaunch)
        }
    }

    /**
     * Arms and starts the bot using ONLY the features explicitly chosen by the user.
     * If no active feature is selected yet, opens the Feature Selection dialog instead of
     * forcing all modules ON.
     */
    fun activateFullAuto(context: Context): Boolean {
        val currentBot = BotStateBus.config.value
        if (!currentBot.hasAnyActiveModule()) {
            _showFeaturePicker.value = true
            return false
        }

        val nextBot = currentBot.copy(botEnabled = true)
        BotStateBus.updateConfig(nextBot)
        viewModelScope.launch { settingsRepo.saveBotConfig(nextBot) }

        if (nextBot.huntNpcsEnabled && CaptureStateBus.npcTargets.value.none { it.enabled }) {
            val defaults = NpcTargetEntry.defaultFullAutoPresets()
            CaptureStateBus.updateNpcTargets(defaults)
            viewModelScope.launch { settingsRepo.saveNpcTargets(defaults) }
        }

        val nextVision = CaptureStateBus.liveConfig.value.copy(autoLaunchGameOnStart = true)
        CaptureStateBus.updateConfig(nextVision)
        viewModelScope.launch { settingsRepo.saveConfig(nextVision) }

        val (w, h) = GameInteractionService.resolveScreenSizePx(context)
        InteractionStateBus.refreshConnectionStatus(context, w, h)
        if (InteractionStateBus.telemetry.value.status == InteractionStatus.EMERGENCY_STOPPED) {
            InteractionStateBus.clearEmergencyStop()
        }
        if (InteractionStateBus.telemetry.value.serviceConnected) {
            InteractionStateBus.start()
        }
        if (FloatingBotOverlayService.canDrawOverlays(context) && !BotStateBus.telemetry.value.isOverlayRunning) {
            FloatingBotOverlayService.start(context)
        }
        return true
    }

    /**
     * Activates clean Bonus / Hediye Paketi / Palladium crate collection ONLY (disabling NPC hunting,
     * auto-fire, orbit, portal jumps, etc. so zero stray taps occur).
     */
    fun activateBoxCollectorOnly(context: Context, patrolWithMinimap: Boolean = false) {
        val current = BotStateBus.config.value
        val nextBot = BotConfig.boxCollectorPreset(current, patrolWithMinimap = patrolWithMinimap).copy(
            collectBonusEnabled = current.collectBonusEnabled,
            collectGiftEnabled = current.collectGiftEnabled,
            collectPalladiumEnabled = current.collectPalladiumEnabled,
        ).let { cfg ->
            if (!cfg.collectBonusEnabled && !cfg.collectGiftEnabled && !cfg.collectPalladiumEnabled) {
                cfg.copy(collectBonusEnabled = true, collectGiftEnabled = true, collectPalladiumEnabled = true)
            } else {
                cfg
            }
        }
        BotStateBus.updateConfig(nextBot)
        viewModelScope.launch { settingsRepo.saveBotConfig(nextBot) }

        val nextVision = CaptureStateBus.liveConfig.value.copy(autoLaunchGameOnStart = true)
        CaptureStateBus.updateConfig(nextVision)
        viewModelScope.launch { settingsRepo.saveConfig(nextVision) }

        val (w, h) = GameInteractionService.resolveScreenSizePx(context)
        InteractionStateBus.refreshConnectionStatus(context, w, h)
        if (InteractionStateBus.telemetry.value.status == InteractionStatus.EMERGENCY_STOPPED) {
            InteractionStateBus.clearEmergencyStop()
        }
        if (InteractionStateBus.telemetry.value.serviceConnected) {
            InteractionStateBus.start()
        }
        if (FloatingBotOverlayService.canDrawOverlays(context) && !BotStateBus.telemetry.value.isOverlayRunning) {
            FloatingBotOverlayService.start(context)
        }
    }

    fun refreshInteractionStatus(context: Context) {
        val (w, h) = GameInteractionService.resolveScreenSizePx(context)
        InteractionStateBus.refreshConnectionStatus(context, w, h)
    }

    fun startInteraction(context: Context) {
        refreshInteractionStatus(context)
        InteractionStateBus.start()
    }

    fun pauseInteraction() {
        InteractionStateBus.pause()
    }

    fun stopInteraction() {
        InteractionStateBus.stop()
    }

    fun emergencyStop(context: Context) {
        InteractionStateBus.emergencyStop()
        val capStatus = CaptureStateBus.status.value
        if (capStatus == CaptureStatus.CAPTURING) {
            ScreenCaptureService.sendAction(context, ScreenCaptureService.ACTION_PAUSE)
        }
    }

    fun clearEmergencyStop(context: Context) {
        refreshInteractionStatus(context)
        InteractionStateBus.clearEmergencyStop()
    }

    fun openAccessibilitySettings(context: Context) {
        GameInteractionService.openAccessibilitySettings(context)
    }

    fun openAppInfoSettings(context: Context) {
        GameInteractionService.openAppInfoSettings(context)
    }

    fun updateInteractionConfig(transform: (InteractionConfig) -> InteractionConfig) {
        val next = transform(InteractionStateBus.config.value)
        InteractionStateBus.updateConfig(next)
        viewModelScope.launch { settingsRepo.saveInteractionConfig(next) }
    }

    fun launchTargetGame(context: Context) {
        val launched = TargetGameProfile.launchGame(context)
        if (!launched) {
            CaptureStateBus.updateStatus(
                CaptureStatus.ERROR,
                error = "Space Aces (${TargetGameProfile.PACKAGE_NAME}) is not installed on this device.",
            )
        }
    }

    fun selectTab(tab: AppTab) {
        _selectedTab.value = tab
    }

    fun setMode(mode: AssistantMode) {
        CaptureStateBus.updateMode(mode)
        viewModelScope.launch { settingsRepo.saveMode(mode) }
        if (_isPhotoLoaded.value && CaptureStateBus.status.value == CaptureStatus.ANALYZING_PHOTO) {
            rerunPhotoAnalysis(CaptureStateBus.liveConfig.value, mode)
        }
    }

    fun updateConfig(transform: (VisionConfig) -> VisionConfig) {
        val next = transform(CaptureStateBus.liveConfig.value)
        CaptureStateBus.updateConfig(next)
        viewModelScope.launch { settingsRepo.saveConfig(next) }
        if (_isPhotoLoaded.value && CaptureStateBus.status.value == CaptureStatus.ANALYZING_PHOTO) {
            rerunPhotoAnalysis(next, CaptureStateBus.liveMode.value)
        }
    }

    fun resetDefaults() {
        val defaults = VisionConfig()
        val defaultInteraction = InteractionConfig()
        CaptureStateBus.updateConfig(defaults)
        CaptureStateBus.updateMode(AssistantMode.ASSISTED)
        InteractionStateBus.updateConfig(defaultInteraction)
        viewModelScope.launch { settingsRepo.resetDefaults() }
        if (_isPhotoLoaded.value && CaptureStateBus.status.value == CaptureStatus.ANALYZING_PHOTO) {
            rerunPhotoAnalysis(defaults, AssistantMode.ASSISTED)
        }
    }

    fun onPermissionRequestStarted() {
        CaptureStateBus.updateStatus(CaptureStatus.REQUESTING_PERMISSION)
    }

    fun onPermissionDenied(reason: String) {
        CaptureStateBus.updateStatus(CaptureStatus.ERROR, error = reason)
    }

    fun clearError() {
        CaptureStateBus.clearError()
    }

    fun pauseCapture(context: Context) {
        ScreenCaptureService.sendAction(context, ScreenCaptureService.ACTION_PAUSE)
    }

    fun resumeCapture(context: Context) {
        ScreenCaptureService.sendAction(context, ScreenCaptureService.ACTION_RESUME)
    }

    fun stopCapture(context: Context) {
        val status = CaptureStateBus.status.value
        if (status == CaptureStatus.CAPTURING || status == CaptureStatus.PAUSED) {
            ScreenCaptureService.sendAction(context, ScreenCaptureService.ACTION_STOP)
        } else {
            loadedPhotoBitmap = null
            _isPhotoLoaded.value = false
            CaptureStateBus.clearPreview()
            CaptureStateBus.updateStatus(CaptureStatus.IDLE)
        }
    }

    fun clearLoadedFrame() {
        loadedPhotoBitmap = null
        _isPhotoLoaded.value = false
        _selectedForCorrection.value = null
        CaptureStateBus.clearPreview()
        if (CaptureStateBus.status.value == CaptureStatus.ANALYZING_PHOTO) {
            CaptureStateBus.updateStatus(CaptureStatus.IDLE)
        }
    }

    fun resetStats() {
        CaptureStateBus.resetTelemetry()
    }

    fun togglePinTrack(trackId: Int) {
        val nextPin = if (CaptureStateBus.manualPinnedTrackId.value == trackId) null else trackId
        CaptureStateBus.setManualPinnedTrack(nextPin)
        if (_isPhotoLoaded.value && CaptureStateBus.status.value == CaptureStatus.ANALYZING_PHOTO) {
            rerunPhotoAnalysis(CaptureStateBus.liveConfig.value, CaptureStateBus.liveMode.value)
        }
    }

    fun clearManualPin() {
        CaptureStateBus.setManualPinnedTrack(null)
        if (_isPhotoLoaded.value && CaptureStateBus.status.value == CaptureStatus.ANALYZING_PHOTO) {
            rerunPhotoAnalysis(CaptureStateBus.liveConfig.value, CaptureStateBus.liveMode.value)
        }
    }

    fun openCorrectionDialog(track: TrackedObject) {
        _selectedForCorrection.value = track
    }

    fun dismissCorrectionDialog() {
        _selectedForCorrection.value = null
    }

    fun applyUserCorrection(track: TrackedObject, newClass: GameObjectClass) {
        val sourceNote = if (CaptureStateBus.snapshot.value.isFromPhoto) "screenshot_calibration" else "live_capture"
        learner.recordCorrection(
            features = track.features,
            label = newClass,
            isNegativeSuppression = false,
            sourceNote = sourceNote,
        )
        persistAndSyncPrototypes()
        CaptureStateBus.relabelTrackInSnapshot(track.trackId, newClass)
        _selectedForCorrection.value = null
        if (_isPhotoLoaded.value && CaptureStateBus.status.value == CaptureStatus.ANALYZING_PHOTO) {
            rerunPhotoAnalysis(CaptureStateBus.liveConfig.value, CaptureStateBus.liveMode.value)
        }
    }

    fun suppressFalsePositive(track: TrackedObject) {
        val sourceNote = if (CaptureStateBus.snapshot.value.isFromPhoto) "screenshot_suppress" else "live_suppress"
        learner.recordCorrection(
            features = track.features,
            label = track.objectClass,
            isNegativeSuppression = true,
            sourceNote = sourceNote,
        )
        persistAndSyncPrototypes()
        CaptureStateBus.removeTrackInSnapshot(track.trackId)
        _selectedForCorrection.value = null
        if (_isPhotoLoaded.value && CaptureStateBus.status.value == CaptureStatus.ANALYZING_PHOTO) {
            rerunPhotoAnalysis(CaptureStateBus.liveConfig.value, CaptureStateBus.liveMode.value)
        }
    }

    fun deletePrototype(id: Long) {
        learner.removePrototype(id)
        persistAndSyncPrototypes()
        if (_isPhotoLoaded.value && CaptureStateBus.status.value == CaptureStatus.ANALYZING_PHOTO) {
            rerunPhotoAnalysis(CaptureStateBus.liveConfig.value, CaptureStateBus.liveMode.value)
        }
    }

    fun clearAllLearnedPrototypes() {
        learner.clearAll()
        viewModelScope.launch(Dispatchers.IO) { prototypeStore.clear() }
        _learnedPrototypes.value = emptyList()
        CaptureStateBus.updateLearningCounts(0, 0)
        if (_isPhotoLoaded.value && CaptureStateBus.status.value == CaptureStatus.ANALYZING_PHOTO) {
            rerunPhotoAnalysis(CaptureStateBus.liveConfig.value, CaptureStateBus.liveMode.value)
        }
    }

    private fun persistAndSyncPrototypes() {
        val all = learner.getPrototypes()
        _learnedPrototypes.value = all
        CaptureStateBus.updateLearningCounts(learner.positiveCount(), learner.suppressionCount())
        viewModelScope.launch(Dispatchers.IO) { prototypeStore.save(all) }
    }

    fun teachBoxFromDraft(kind: BonusBoxKind, isNegativeSuppression: Boolean = false) {
        val draft = _boxTeachDraft.value ?: return
        val learned = draft.candidate.copy(
            id = System.nanoTime(),
            kind = kind,
            isNegativeSuppression = isNegativeSuppression,
            createdAtMs = System.currentTimeMillis(),
        )
        val updatedList = LearnedBoxRegistry.add(learned)
        _learnedBoxes.value = updatedList
        _boxTeachDraft.value = null

        viewModelScope.launch(Dispatchers.IO) {
            settingsRepo.saveLearnedBoxes(updatedList)
        }

        if (!isNegativeSuppression) {
            val nextBot = BotStateBus.config.value.let { curr ->
                when (kind) {
                    BonusBoxKind.BLUE_BONUS -> curr.copy(collectBoxesEnabled = true, collectBonusEnabled = true, useCollectButton = true)
                    BonusBoxKind.GIFT_BOX -> curr.copy(collectBoxesEnabled = true, collectGiftEnabled = true, useCollectButton = true)
                    BonusBoxKind.PALLADIUM -> curr.copy(collectBoxesEnabled = true, collectPalladiumEnabled = true, useCollectButton = true)
                    BonusBoxKind.GOLD_CARGO -> curr.copy(collectBoxesEnabled = true, useCollectButton = true)
                }
            }
            BotStateBus.updateConfig(nextBot)
            viewModelScope.launch(Dispatchers.IO) { settingsRepo.saveBotConfig(nextBot) }
        }

        if (_isPhotoLoaded.value && CaptureStateBus.status.value == CaptureStatus.ANALYZING_PHOTO) {
            rerunPhotoAnalysis(CaptureStateBus.liveConfig.value, CaptureStateBus.liveMode.value)
        }
    }

    fun dismissBoxTeachSheet() {
        _boxTeachDraft.value = null
    }

    fun openObjectCorrectionFromDraft(track: TrackedObject) {
        _boxTeachDraft.value = null
        _selectedForCorrection.value = track
    }

    fun clearLearnedBoxes() {
        val empty = LearnedBoxRegistry.clearAll()
        _learnedBoxes.value = empty
        viewModelScope.launch(Dispatchers.IO) { settingsRepo.saveLearnedBoxes(empty) }
        if (_isPhotoLoaded.value && CaptureStateBus.status.value == CaptureStatus.ANALYZING_PHOTO) {
            rerunPhotoAnalysis(CaptureStateBus.liveConfig.value, CaptureStateBus.liveMode.value)
        }
    }

    fun handlePreviewTap(normX: Float, normY: Float) {
        val objects = CaptureStateBus.snapshot.value.trackedObjects
        val nearbyBoxHit = objects.firstOrNull { t ->
            normX in (t.box.left - 0.025f)..(t.box.right + 0.025f) &&
                normY in (t.box.top - 0.025f)..(t.box.bottom + 0.025f)
        } ?: objects.minByOrNull { t ->
            val dx = t.centerX - normX
            val dy = t.centerY - normY
            dx * dx + dy * dy
        }?.takeIf { nearest ->
            val dx = nearest.centerX - normX
            val dy = nearest.centerY - normY
            val hitRadius = (nearest.radiusNorm * 1.4f).coerceAtLeast(0.06f)
            dx * dx + dy * dy <= hitRadius * hitRadius
        }

        val activeFrame = loadedPhotoBitmap ?: CaptureStateBus.previewBitmap.value
        if (activeFrame != null && !activeFrame.isRecycled) {
            val sourceTag = if (_isPhotoLoaded.value) "screenshot" else "live_frame"
            val draft = BoxSampleExtractor.extractFromBitmap(
                bitmap = activeFrame,
                normX = normX,
                normY = normY,
                sourceLabel = sourceTag,
                nearbyTrack = nearbyBoxHit,
            )
            if (draft != null) {
                _boxTeachDraft.value = draft
                return
            }
        }

        if (nearbyBoxHit != null) {
            openCorrectionDialog(nearbyBoxHit)
            return
        }

        updateConfig { it.copy(anchorX = normX.coerceIn(0.05f, 0.95f), anchorY = normY.coerceIn(0.05f, 0.95f)) }
    }

    fun analyzeSelectedImage(context: Context, uri: Uri) {
        viewModelScope.launch {
            val decoded = withContext(Dispatchers.IO) { decodeBitmap(context, uri) }
            if (decoded == null) {
                CaptureStateBus.updateStatus(
                    CaptureStatus.ERROR,
                    error = "Could not decode the selected image.",
                )
                return@launch
            }

            val currentStatus = CaptureStateBus.status.value
            if (currentStatus == CaptureStatus.CAPTURING || currentStatus == CaptureStatus.PAUSED) {
                ScreenCaptureService.sendAction(context, ScreenCaptureService.ACTION_STOP)
            }

            loadedPhotoBitmap = decoded
            _isPhotoLoaded.value = true
            _selectedForCorrection.value = null
            CaptureStateBus.setManualPinnedTrack(null)
            CaptureStateBus.updateStatus(CaptureStatus.ANALYZING_PHOTO)
            photoAnalyzer.resetTemporalState()
            rerunPhotoAnalysis(
                config = CaptureStateBus.liveConfig.value,
                mode = CaptureStateBus.liveMode.value,
                publishBitmap = true,
            )
        }
    }

    private fun rerunPhotoAnalysis(
        config: VisionConfig,
        mode: AssistantMode,
        publishBitmap: Boolean = false,
    ) {
        val bitmap = loadedPhotoBitmap ?: return
        viewModelScope.launch(Dispatchers.Default) {
            val startNs = System.nanoTime()
            val frame = AndroidFrameAdapter.fromBitmap(bitmap, config.analysisWidth)
            val result = photoAnalyzer.analyze(
                pixels = frame.pixels,
                width = frame.width,
                height = frame.height,
                config = config,
                includeMaskPreview = config.showDetectionMask,
            )
            val visibleDetections = if (config.showUiElements) {
                result.detections
            } else {
                result.detections.filterNot { it.objectClass == GameObjectClass.UI_ELEMENT }
            }
            photoTracker.reset()
            val tracked = photoTracker.update(visibleDetections, config.maxMissedFrames)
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

            val snapshot = FrameAnalysisSnapshot(
                frameIndex = 1L,
                timestampMs = System.currentTimeMillis(),
                aspectRatio = frame.aspectRatio,
                trackedObjects = selection.rankedTracks,
                lockedTarget = selection.lockedTarget,
                detectedShipAnchorX = selection.detectedShipAnchorX,
                detectedShipAnchorY = selection.detectedShipAnchorY,
                processingMs = processingMs,
                isFromPhoto = true,
                engineType = result.engineType,
            )

            if (publishBitmap) {
                val classCounts = result.detections.groupingBy { it.objectClass }.eachCount()
                CaptureStateBus.publishFrame(
                    bitmap = bitmap,
                    snapshot = snapshot,
                    sourceWidth = frame.sourceWidth,
                    sourceHeight = frame.sourceHeight,
                    analysisWidth = frame.width,
                    analysisHeight = frame.height,
                    classCounts = classCounts,
                    maskBitmap = maskBitmap,
                )
            } else {
                CaptureStateBus.publishSnapshotOnly(
                    snapshot = snapshot,
                    sourceWidth = frame.sourceWidth,
                    sourceHeight = frame.sourceHeight,
                    analysisWidth = frame.width,
                    analysisHeight = frame.height,
                    maskBitmap = maskBitmap,
                )
            }
            val botCfg = BotStateBus.config.value
            val nowMs = System.currentTimeMillis()
            val fusedPortals = if (botCfg.portalDetectionEnabled) {
                val visualPortals = PortalDetector.detectPlayfieldPortals(
                    pixels = frame.pixels,
                    width = frame.width,
                    height = frame.height,
                    botConfig = botCfg,
                    nowMs = nowMs,
                )
                val minimapPortals = PortalDetector.detectMinimapPortals(
                    pixels = frame.pixels,
                    width = frame.width,
                    height = frame.height,
                    botConfig = botCfg,
                    nowMs = nowMs,
                )
                PortalDetector.fuse(visualPortals, minimapPortals, emptyList(), nowMs).also {
                    BotStateBus.updatePortalTelemetry(currentMapName = null, portals = it)
                }
            } else {
                emptyList()
            }
            if (botCfg.collectBoxesEnabled) {
                val boxHit = BonusBoxDetector.detect(
                    pixels = frame.pixels,
                    width = frame.width,
                    height = frame.height,
                    botConfig = botCfg,
                    knownPortals = fusedPortals,
                    nowMs = nowMs,
                )
                BotStateBus.updateBonusBoxHit(boxHit)
            } else {
                BotStateBus.updateBonusBoxHit(null)
            }
            rerunPhotoOcrOnly()
        }
    }

    private fun decodeBitmap(context: Context, uri: Uri): Bitmap? = try {
        val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val maxEdge = 1080
                val w = info.size.width
                val h = info.size.height
                val largest = maxOf(w, h)
                if (largest > maxEdge) {
                    val scale = maxEdge.toFloat() / largest.toFloat()
                    decoder.setTargetSize(
                        (w * scale).toInt().coerceAtLeast(1),
                        (h * scale).toInt().coerceAtLeast(1),
                    )
                }
            }
        } else {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            }
        }
        raw?.let { if (it.config == Bitmap.Config.ARGB_8888) it else it.copy(Bitmap.Config.ARGB_8888, false) }
    } catch (_: Exception) {
        null
    }

    private data class Quint<A, B, C, D, E>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D,
        val fifth: E,
    )
}
