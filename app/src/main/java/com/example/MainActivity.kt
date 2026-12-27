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
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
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
import com.example.capture.ScreenCaptureService
import com.example.core.CaptureStatus
import com.example.overlay.FloatingBotOverlayService
import com.example.ui.CollectorTab
import com.example.ui.CollectorUiState
import com.example.ui.MainViewModel
import com.example.ui.components.BoxTeachSheet
import com.example.ui.screens.ControlScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TeachScreen
import com.example.ui.theme.LocalCollectorColors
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
                BoxCollectorRoot()
            }
        }
    }
}

@Composable
private fun BoxCollectorRoot(viewModel: MainViewModel = viewModel()) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val palette = LocalCollectorColors.current

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshEnvironment(context)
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
            viewModel.onPermissionDenied("Ekran yakalama izni iptal edildi.")
        }
    }

    val launchScreenCaptureConsent: () -> Unit = {
        val manager = context.getSystemService(MediaProjectionManager::class.java)
        if (manager != null) {
            viewModel.onPermissionRequestStarted()
            mediaProjectionLauncher.launch(manager.createScreenCaptureIntent())
        } else {
            viewModel.onPermissionDenied("Bu cihazda ekran yakalama desteklenmiyor.")
        }
    }

    var pendingStartAfterNotif by remember { mutableStateOf(false) }

    val notificationLauncher = rememberLauncherForActivityResult(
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
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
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

    val onPickScreenshot = {
        photoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    BackHandler(enabled = state.selectedTab != CollectorTab.CONTROL) {
        viewModel.selectTab(CollectorTab.CONTROL)
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.canvas),
    ) {
        val useRail = maxWidth >= 600.dp

        if (useRail) {
            Row(modifier = Modifier.fillMaxSize()) {
                CollectorNavRail(
                    selectedTab = state.selectedTab,
                    onSelectTab = viewModel::selectTab,
                )
                CollectorScaffold(
                    state = state,
                    showBottomBar = false,
                    hasNotificationPermission = hasNotificationPermission,
                    onSelectTab = viewModel::selectTab,
                    onRequestStart = requestStartCapture,
                    onPause = { viewModel.pauseCapture(context) },
                    onResume = { viewModel.resumeCapture(context) },
                    onStop = { viewModel.stopCapture(context) },
                    onPickScreenshot = onPickScreenshot,
                    onRequestNotifications = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    onOpenOverlaySettings = { FloatingBotOverlayService.openOverlaySettings(context) },
                    viewModel = viewModel,
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            CollectorScaffold(
                state = state,
                showBottomBar = true,
                hasNotificationPermission = hasNotificationPermission,
                onSelectTab = viewModel::selectTab,
                onRequestStart = requestStartCapture,
                onPause = { viewModel.pauseCapture(context) },
                onResume = { viewModel.resumeCapture(context) },
                onStop = { viewModel.stopCapture(context) },
                onPickScreenshot = onPickScreenshot,
                onRequestNotifications = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                },
                onOpenOverlaySettings = { FloatingBotOverlayService.openOverlaySettings(context) },
                viewModel = viewModel,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }

    val draft = state.boxTeachDraft
    if (draft != null) {
        BoxTeachSheet(
            draft = draft,
            onTeachBonus = { viewModel.teachBoxFromDraft(BonusBoxKind.BLUE_BONUS, isNegativeSuppression = false) },
            onTeachGift = { viewModel.teachBoxFromDraft(BonusBoxKind.GIFT_BOX, isNegativeSuppression = false) },
            onSuppressNoise = { viewModel.teachBoxFromDraft(BonusBoxKind.BLUE_BONUS, isNegativeSuppression = true) },
            onDismiss = viewModel::dismissBoxTeachSheet,
        )
    }
}

@Composable
private fun CollectorScaffold(
    state: CollectorUiState,
    showBottomBar: Boolean,
    hasNotificationPermission: Boolean,
    onSelectTab: (CollectorTab) -> Unit,
    onRequestStart: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onPickScreenshot: () -> Unit,
    onRequestNotifications: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    viewModel: MainViewModel,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val palette = LocalCollectorColors.current

    Scaffold(
        modifier = modifier,
        containerColor = palette.canvas,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.surface)
                    .statusBarsPadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f),
                    ) {
                        val preview = if (LocalInspectionMode.current) {
                            painterResource(R.drawable.space_aces_icon_1798307853212)
                        } else null
                        AsyncImage(
                            model = R.drawable.space_aces_icon_1798307853212,
                            contentDescription = "Space Aces Kutu simgesi",
                            placeholder = preview,
                            error = preview,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .border(1.dp, palette.borderStrong, RoundedCornerShape(9.dp)),
                        )
                        Spacer(modifier = Modifier.width(11.dp))
                        Column {
                            Text(
                                text = "SPACE ACES KUTU",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "Bonus & Hediye Toplayıcı",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    StatusBadge(status = state.status)
                }
                HorizontalDivider(color = palette.border)
            }
        },
        bottomBar = {
            if (showBottomBar) {
                CollectorNavBar(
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
                    .widthIn(max = 680.dp),
                label = "collector_tabs",
            ) { tab ->
                when (tab) {
                    CollectorTab.CONTROL -> ControlScreen(
                        state = state,
                        onStartCapture = onRequestStart,
                        onPauseCapture = onPause,
                        onResumeCapture = onResume,
                        onStopCapture = onStop,
                        onToggleBonus = viewModel::toggleBonusBoxes,
                        onToggleGift = viewModel::toggleGiftBoxes,
                        onPickScreenshot = onPickScreenshot,
                        onClearFrame = viewModel::clearLoadedFrame,
                        onPreviewTap = viewModel::handlePreviewTap,
                        onLaunchGame = { viewModel.launchGame(context) },
                        onToggleOverlay = { viewModel.toggleFloatingOverlay(context) },
                        onOpenCalibration = { viewModel.openCalibrationOverlay(context) },
                        onOpenAccessibilitySettings = { viewModel.openAccessibilitySettings(context) },
                        onResetCounters = viewModel::resetCounters,
                        onDismissMessage = viewModel::dismissStatusMessage,
                        onDismissError = viewModel::clearError,
                    )

                    CollectorTab.TEACH -> TeachScreen(
                        state = state,
                        onPickScreenshot = onPickScreenshot,
                        onPreviewTap = viewModel::handlePreviewTap,
                        onDeleteLearnedBox = viewModel::deleteLearnedBox,
                        onClearAllLearnedBoxes = viewModel::clearAllLearnedBoxes,
                        onUpdateBotConfig = viewModel::updateBotConfig,
                        onUpdateAutoLaunchGame = viewModel::updateAutoLaunchGame,
                    )

                    CollectorTab.SETTINGS -> SettingsScreen(
                        state = state,
                        hasNotificationPermission = hasNotificationPermission,
                        onRequestNotificationPermission = onRequestNotifications,
                        onOpenAccessibilitySettings = { viewModel.openAccessibilitySettings(context) },
                        onOpenOverlaySettings = onOpenOverlaySettings,
                        onOpenAppInfoSettings = { viewModel.openAppInfoSettings(context) },
                        onLaunchGame = { viewModel.launchGame(context) },
                        onRecheckAll = { viewModel.refreshEnvironment(context) },
                        onOpenCalibration = { viewModel.openCalibrationOverlay(context) },
                        onResetCalibration = viewModel::resetCalibrationDefaults,
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusBadge(status: CaptureStatus) {
    val palette = LocalCollectorColors.current
    val (label, color, bg) = when (status) {
        CaptureStatus.CAPTURING -> Triple("AKTİF", palette.active, palette.activeContainer)
        CaptureStatus.PAUSED -> Triple("DURDU", palette.patrol, palette.patrolContainer)
        CaptureStatus.ANALYZING_PHOTO -> Triple("TEST", palette.bonus, palette.bonusContainer)
        CaptureStatus.REQUESTING_PERMISSION -> Triple("İZİN", palette.patrol, palette.patrolContainer)
        CaptureStatus.ERROR -> Triple("HATA", palette.danger, palette.dangerContainer)
        CaptureStatus.IDLE -> Triple("HAZIR", palette.inkMuted, palette.surfaceElevated)
    }
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = bg,
        border = BorderStroke(1.dp, color.copy(alpha = 0.55f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(color),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = color,
            )
        }
    }
}

@Composable
private fun CollectorNavBar(
    selectedTab: CollectorTab,
    onSelectTab: (CollectorTab) -> Unit,
) {
    val palette = LocalCollectorColors.current
    Column {
        HorizontalDivider(color = palette.border)
        NavigationBar(
            containerColor = palette.surface,
            windowInsets = WindowInsets.navigationBars,
            tonalElevation = 0.dp,
        ) {
            CollectorTab.entries.forEach { tab ->
                val selected = tab == selectedTab
                val (activeIcon, inactiveIcon) = tabIcons(tab)
                NavigationBarItem(
                    selected = selected,
                    onClick = { onSelectTab(tab) },
                    modifier = Modifier.testTag("nav_${tab.name.lowercase()}"),
                    icon = {
                        Icon(
                            imageVector = if (selected) activeIcon else inactiveIcon,
                            contentDescription = tab.label,
                        )
                    },
                    label = {
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            ),
                        )
                    },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = palette.active,
                        selectedTextColor = palette.active,
                        indicatorColor = palette.activeContainer,
                        unselectedIconColor = palette.inkMuted,
                        unselectedTextColor = palette.inkMuted,
                    ),
                )
            }
        }
    }
}

@Composable
private fun CollectorNavRail(
    selectedTab: CollectorTab,
    onSelectTab: (CollectorTab) -> Unit,
) {
    val palette = LocalCollectorColors.current
    NavigationRail(
        containerColor = palette.surface,
    ) {
        Spacer(modifier = Modifier.size(16.dp))
        CollectorTab.entries.forEach { tab ->
            val selected = tab == selectedTab
            val (activeIcon, inactiveIcon) = tabIcons(tab)
            NavigationRailItem(
                selected = selected,
                onClick = { onSelectTab(tab) },
                modifier = Modifier.testTag("rail_${tab.name.lowercase()}"),
                icon = {
                    Icon(
                        imageVector = if (selected) activeIcon else inactiveIcon,
                        contentDescription = tab.label,
                    )
                },
                label = { Text(text = tab.label, style = MaterialTheme.typography.labelSmall) },
                colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = palette.active,
                    selectedTextColor = palette.active,
                    indicatorColor = palette.activeContainer,
                    unselectedIconColor = palette.inkMuted,
                    unselectedTextColor = palette.inkMuted,
                ),
            )
        }
    }
}

private fun tabIcons(tab: CollectorTab) = when (tab) {
    CollectorTab.CONTROL -> Icons.Rounded.Dashboard to Icons.Outlined.Dashboard
    CollectorTab.TEACH -> Icons.Rounded.School to Icons.Outlined.School
    CollectorTab.SETTINGS -> Icons.Rounded.Tune to Icons.Outlined.Tune
}
