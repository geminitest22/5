package com.example

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.example.bot.BonusBoxKind
import com.example.bot.BotState
import com.example.capture.ScreenCaptureService
import com.example.core.AppTab
import com.example.core.CaptureStatus
import com.example.ui.MainUiState
import com.example.ui.MainViewModel
import com.example.ui.components.BoxTeachSheet
import com.example.ui.components.FeatureSelectionDialog
import com.example.ui.components.HudStatusPill
import com.example.ui.components.LiquidGlassAiBadge
import com.example.ui.components.LiquidGlassBackdrop
import com.example.ui.components.LiquidGlassNavBar
import com.example.ui.components.LiquidGlassNavRail
import com.example.ui.components.ObjectCorrectionSheet
import com.example.ui.screens.HudScreen
import com.example.ui.screens.SystemScreen
import com.example.ui.screens.TargetsScreen
import com.example.ui.screens.VisionScreen
import com.example.ui.theme.SpaceAcesTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.Transparent.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(Color.Transparent.toArgb()),
        )
        setContent {
            SpaceAcesTheme {
                SpaceAcesRoot()
            }
        }
    }
}

@Composable
private fun SpaceAcesRoot(viewModel: MainViewModel = viewModel()) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshTargetGameStatus(context)
        viewModel.refreshInteractionStatus(context)
        viewModel.refreshOverlayPermission(context)
    }

    var hasNotificationPermission by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        )
    }

    val mediaProjectionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val startIntent = ScreenCaptureService.buildStartIntent(
                context = context,
                resultCode = result.resultCode,
                data = result.data!!,
            )
            ContextCompat.startForegroundService(context, startIntent)
        } else {
            viewModel.onPermissionDenied("Screen capture permission was cancelled or denied.")
        }
    }

    val launchScreenCaptureConsent: () -> Unit = {
        val manager = context.getSystemService(MediaProjectionManager::class.java)
        if (manager != null) {
            viewModel.onPermissionRequestStarted()
            mediaProjectionLauncher.launch(manager.createScreenCaptureIntent())
        } else {
            viewModel.onPermissionDenied("MediaProjection service is unavailable on this device.")
        }
    }

    var pendingStartAfterNotif by remember { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasNotificationPermission = granted
        if (pendingStartAfterNotif) {
            pendingStartAfterNotif = false
            launchScreenCaptureConsent()
        }
    }

    val requestStartCapture: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotificationPermission) {
            pendingStartAfterNotif = true
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            launchScreenCaptureConsent()
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            viewModel.analyzeSelectedImage(context, uri)
        }
    }

    BackHandler(enabled = state.selectedTab != AppTab.HUD) {
        viewModel.selectTab(AppTab.HUD)
    }

    val isAlertMode = state.botTelemetry.state == BotState.ATTACKING ||
        state.aiTelemetry.radiationDangerActive

    LiquidGlassBackdrop(
        useGpuBlur = state.aiConfig.liquidGlassBlurEnabled && state.aiHardwareProfile.hasRenderEffectBlur,
        isAlertMode = isAlertMode,
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp

            if (useRail) {
                Row(modifier = Modifier.fillMaxSize()) {
                    LiquidGlassNavRail(
                        selectedTab = state.selectedTab,
                        onSelectTab = viewModel::selectTab,
                    )
                    MainContentScaffold(
                        state = state,
                        showBottomBar = false,
                        onSelectTab = viewModel::selectTab,
                        hasNotificationPermission = hasNotificationPermission,
                        onRequestStart = requestStartCapture,
                        onPause = { viewModel.pauseCapture(context) },
                        onResume = { viewModel.resumeCapture(context) },
                        onStop = { viewModel.stopCapture(context) },
                        onPickScreenshot = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        onRequestNotifications = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        },
                        viewModel = viewModel,
                        modifier = Modifier.weight(1f),
                    )
                }
            } else {
                MainContentScaffold(
                    state = state,
                    showBottomBar = true,
                    onSelectTab = viewModel::selectTab,
                    hasNotificationPermission = hasNotificationPermission,
                    onRequestStart = requestStartCapture,
                    onPause = { viewModel.pauseCapture(context) },
                    onResume = { viewModel.resumeCapture(context) },
                    onStop = { viewModel.stopCapture(context) },
                    onPickScreenshot = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onRequestNotifications = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    viewModel = viewModel,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }

    if (state.showFeaturePicker) {
        FeatureSelectionDialog(
            initialBotConfig = state.botConfig,
            initialAiConfig = state.aiConfig,
            currentMapName = state.botTelemetry.currentMapName ?: state.npcOcrSnapshot.currentMapName,
            initialAskOnLaunch = state.askFeaturesOnLaunch,
            onApply = viewModel::applyFeatureSelection,
            onDismiss = viewModel::dismissFeaturePicker,
        )
    }

    val boxTeachDraft = state.boxTeachDraft
    if (boxTeachDraft != null) {
        BoxTeachSheet(
            draft = boxTeachDraft,
            onTeachKind = { kind -> viewModel.teachBoxFromDraft(kind, isNegativeSuppression = false) },
            onSuppressNoise = {
                viewModel.teachBoxFromDraft(BonusBoxKind.BLUE_BONUS, isNegativeSuppression = true)
            },
            onOpenObjectCorrection = { track -> viewModel.openObjectCorrectionFromDraft(track) },
            onDismiss = viewModel::dismissBoxTeachSheet,
        )
    }

    val correctionTarget = state.selectedForCorrection
    if (correctionTarget != null) {
        ObjectCorrectionSheet(
            track = correctionTarget,
            sourceBitmap = state.previewBitmap,
            isPinned = state.manualPinnedTrackId == correctionTarget.trackId,
            onAssignClass = { newClass -> viewModel.applyUserCorrection(correctionTarget, newClass) },
            onSuppressFalsePositive = { viewModel.suppressFalsePositive(correctionTarget) },
            onTogglePin = {
                viewModel.togglePinTrack(correctionTarget.trackId)
                viewModel.dismissCorrectionDialog()
            },
            onDismiss = viewModel::dismissCorrectionDialog,
        )
    }
}

@Composable
private fun MainContentScaffold(
    state: MainUiState,
    showBottomBar: Boolean,
    onSelectTab: (AppTab) -> Unit,
    hasNotificationPermission: Boolean,
    onRequestStart: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onPickScreenshot: () -> Unit,
    onRequestNotifications: () -> Unit,
    viewModel: MainViewModel,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current

    Scaffold(
        modifier = modifier,
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color(0x36FFFFFF),
                                    Color(0x9E091628),
                                )
                            )
                        )
                        .border(
                            width = 1.dp,
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.45f),
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                                    Color.White.copy(alpha = 0.12f),
                                )
                            ),
                            shape = RoundedCornerShape(24.dp),
                        )
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f),
                    ) {
                        val emblemPreview = if (LocalInspectionMode.current) {
                            painterResource(R.drawable.space_aces_icon_1798307853212)
                        } else null
                        AsyncImage(
                            model = R.drawable.space_aces_icon_1798307853212,
                            contentDescription = stringResource(R.string.cd_app_emblem),
                            placeholder = emblemPreview,
                            error = emblemPreview,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .border(1.dp, Color.White.copy(alpha = 0.32f), RoundedCornerShape(10.dp)),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "SPACE ACES",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "Liquid Glass • ${state.mode.displayName}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LiquidGlassAiBadge(
                            hardware = state.aiHardwareProfile,
                            enabled = state.aiConfig.aiEnabled,
                        )
                        HudStatusPill(status = state.status)
                    }
                }
            }
        },
        bottomBar = {
            if (showBottomBar) {
                LiquidGlassNavBar(
                    selectedTab = state.selectedTab,
                    onSelectTab = onSelectTab,
                )
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Crossfade(
                targetState = state.selectedTab,
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp),
                label = "tab_crossfade",
            ) { tab ->
                when (tab) {
                    AppTab.HUD -> HudScreen(
                        state = state,
                        onStartCapture = onRequestStart,
                        onPauseCapture = onPause,
                        onResumeCapture = onResume,
                        onStopCapture = onStop,
                        onModeChange = viewModel::setMode,
                        onPickScreenshot = onPickScreenshot,
                        onClearFrame = viewModel::clearLoadedFrame,
                        onToggleOverlay = {
                            viewModel.updateConfig { it.copy(showBoundingBoxes = !it.showBoundingBoxes) }
                        },
                        onToggleMask = {
                            viewModel.updateConfig { it.copy(showDetectionMask = !it.showDetectionMask) }
                        },
                        onLaunchGame = { viewModel.launchTargetGame(context) },
                        onPreviewTap = viewModel::handlePreviewTap,
                        onClearTargetPin = viewModel::clearManualPin,
                        onDismissError = viewModel::clearError,
                        onInspectTargets = { onSelectTab(AppTab.TARGETS) },
                        onStartInteraction = { viewModel.startInteraction(context) },
                        onPauseInteraction = viewModel::pauseInteraction,
                        onStopInteraction = viewModel::stopInteraction,
                        onEmergencyStop = { viewModel.emergencyStop(context) },
                        onClearEmergencyStop = { viewModel.clearEmergencyStop(context) },
                        onOpenAccessibilitySettings = { viewModel.openAccessibilitySettings(context) },
                        onToggleFloatingOverlay = { viewModel.toggleFloatingOverlay(context) },
                        onOpenCalibration = { viewModel.toggleOverlayCalibration(context) },
                        onUpdateBotConfig = viewModel::updateBotConfig,
                        onUpdateAiConfig = viewModel::updateAiConfig,
                        onOpenFeaturePicker = viewModel::openFeaturePicker,
                        onResetEarnings = viewModel::resetEarnings,
                        onClearLearnedPortals = viewModel::clearLearnedPortals,
                        onClearLearnedBoxes = viewModel::clearLearnedBoxes,
                        onStartBoxCollectorOnly = { patrolWithMinimap ->
                            viewModel.activateBoxCollectorOnly(context, patrolWithMinimap)
                            when {
                                !state.interactionTelemetry.serviceConnected -> viewModel.openAccessibilitySettings(context)
                                state.status == CaptureStatus.PAUSED -> {
                                    onResume()
                                    viewModel.launchTargetGame(context)
                                }
                                state.status != CaptureStatus.CAPTURING -> onRequestStart()
                                else -> viewModel.launchTargetGame(context)
                            }
                        },
                        onStartFullAuto = {
                            if (viewModel.activateFullAuto(context)) {
                                when {
                                    !state.interactionTelemetry.serviceConnected -> viewModel.openAccessibilitySettings(context)
                                    state.status == CaptureStatus.PAUSED -> {
                                        onResume()
                                        viewModel.launchTargetGame(context)
                                    }
                                    state.status != CaptureStatus.CAPTURING -> onRequestStart()
                                    else -> viewModel.launchTargetGame(context)
                                }
                            }
                        },
                    )

                    AppTab.TARGETS -> TargetsScreen(
                        state = state,
                        onAddNpcTarget = viewModel::addNpcTarget,
                        onToggleNpcTarget = viewModel::toggleNpcTarget,
                        onDeleteNpcTarget = viewModel::deleteNpcTarget,
                        onUpdateNpcTargetRule = viewModel::updateNpcTargetRule,
                        onLoadSpaceAcesPresets = { preset -> viewModel.loadSpaceAcesNpcPresets(preset) },
                        onUpdateNpcOcrConfig = viewModel::updateNpcOcrConfig,
                        onTogglePinTrack = viewModel::togglePinTrack,
                        onCorrectTrack = viewModel::openCorrectionDialog,
                        onResetStats = viewModel::resetStats,
                    )

                    AppTab.VISION -> VisionScreen(
                        state = state,
                        onUpdateConfig = viewModel::updateConfig,
                        onUpdateInteractionConfig = viewModel::updateInteractionConfig,
                        onResetDefaults = viewModel::resetDefaults,
                        onDeletePrototype = viewModel::deletePrototype,
                        onClearLearnedPrototypes = viewModel::clearAllLearnedPrototypes,
                    )

                    AppTab.SYSTEM -> SystemScreen(
                        state = state,
                        hasNotificationPermission = hasNotificationPermission,
                        onRequestNotificationPermission = onRequestNotifications,
                        onOpenAccessibilitySettings = { viewModel.openAccessibilitySettings(context) },
                        onOpenAppInfoSettings = { viewModel.openAppInfoSettings(context) },
                        onRecheckGame = { viewModel.refreshTargetGameStatus(context) },
                        onLaunchGame = { viewModel.launchTargetGame(context) },
                        onUpdateAiConfig = viewModel::updateAiConfig,
                        onApplyAiTurbo = viewModel::applyAiTurboPreset,
                    )
                }
            }
        }
    }
}
