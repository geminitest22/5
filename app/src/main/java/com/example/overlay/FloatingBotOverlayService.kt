package com.example.overlay

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.example.SpaceAcesApp
import com.example.bot.BotActionKind
import com.example.bot.BotConfig
import com.example.bot.BotState
import com.example.bot.BotStateBus
import com.example.bot.BotTelemetry
import com.example.bot.TapFlashEvent
import com.example.capture.CaptureStateBus
import com.example.capture.ScreenCaptureService
import com.example.core.CaptureStatus
import com.example.interaction.GameInteractionService
import com.example.interaction.InteractionStateBus
import com.example.interaction.InteractionStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * DarkBot / Vertex Tool-style floating overlay service.
 *
 * Provides:
 * 1. A draggable floating control bar directly on top of Space Aces (Start/Pause, Stop,
 *    Calibration toggle, Expandable live action log + feature chips).
 * 2. Live on-screen calibration markers (draggable Minimap patrol rectangle & Fire button
 *    crosshair) that save exact normalized (0..1) coordinates to DataStore.
 * 3. Non-interactive tap-flash reticle blinking briefly at every real dispatched tap location
 *    so the user gets immediate visual feedback while playing Space Aces.
 */
class FloatingBotOverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var controlRoot: LinearLayout? = null
    private var controlParams: WindowManager.LayoutParams? = null
    private var statusDotView: View? = null
    private var stateTitleView: TextView? = null
    private var statusReasonView: TextView? = null
    private var playPauseBtn: TextView? = null
    private var calibrateBtn: TextView? = null
    private var expandedPanel: LinearLayout? = null
    private var logView: TextView? = null
    private var chipNpc: TextView? = null
    private var chipRedBar: TextView? = null
    private var chipOrbit: TextView? = null
    private var chipFlee: TextView? = null
    private var chipBox: TextView? = null
    private var chipPatrol: TextView? = null
    private var chipFire: TextView? = null
    private var chipPortal: TextView? = null
    private var isExpanded = false

    private var calibrationView: CalibrationOverlayView? = null
    private var tapFlashView: TapFlashOverlayView? = null
    private var lastFlashSeq = -1L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WindowManager::class.java)
        if (!canDrawOverlays(this)) {
            BotStateBus.setOverlayRunning(false)
            stopSelf()
            return
        }

        createTapFlashOverlay()
        createControlBar()
        BotStateBus.setOverlayRunning(true)

        scope.launch {
            combine(
                BotStateBus.telemetry,
                BotStateBus.config,
                InteractionStateBus.telemetry,
                CaptureStateBus.status,
            ) { botTel, botCfg, iTel, capStatus ->
                OverlayRenderModel(botTel, botCfg, iTel.status, capStatus)
            }.collect { model ->
                renderControlBar(model)
            }
        }

        scope.launch {
            BotStateBus.tapFlash.collect { flash ->
                if (flash != null && flash.seq != lastFlashSeq) {
                    lastFlashSeq = flash.seq
                    if (BotStateBus.config.value.showTapFlash) {
                        tapFlashView?.triggerFlash(flash)
                    }
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!canDrawOverlays(this)) {
            BotStateBus.setOverlayRunning(false)
            stopSelf()
            return START_NOT_STICKY
        }
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
            }
            ACTION_TOGGLE_CALIBRATION -> {
                toggleCalibration()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        removeCalibrationOverlay()
        tapFlashView?.let { runCatching { windowManager.removeView(it) } }
        tapFlashView = null
        controlRoot?.let { runCatching { windowManager.removeView(it) } }
        controlRoot = null
        BotStateBus.setOverlayRunning(false)
        mainHandler.removeCallbacksAndMessages(null)
        scope.cancel()
        super.onDestroy()
    }

    private fun overlayWindowType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

    private fun dp(value: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        value.toFloat(),
        resources.displayMetrics,
    ).toInt()

    private fun roundedBg(fillColor: Int, strokeColor: Int = Color.TRANSPARENT, strokePx: Int = 0, radiusDp: Float = 10f): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(fillColor)
            cornerRadius = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, radiusDp, resources.displayMetrics)
            if (strokePx > 0) setStroke(strokePx, strokeColor)
        }

    @SuppressLint("ClickableViewAccessibility")
    private fun createControlBar() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xB8182C4A.toInt(), 0xA807101F.toInt()),
            ).apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 20f, resources.displayMetrics)
                setStroke(dp(1), 0xA89CF5FF.toInt())
            }
            setPadding(dp(10), dp(7), dp(10), dp(7))
        }

        // Top compact draggable row
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val dot = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(10), dp(10)).apply {
                rightMargin = dp(6)
            }
            background = roundedBg(0xFF10B981.toInt(), radiusDp = 99f)
        }
        statusDotView = dot

        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(dp(118), LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                rightMargin = dp(6)
            }
        }
        val title = TextView(this).apply {
            text = "ACES TAM OTO"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            maxLines = 1
        }
        val sub = TextView(this).apply {
            text = "Dokunmalar: 0"
            setTextColor(0xFFB6C7DB.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
            maxLines = 1
        }
        textCol.addView(title)
        textCol.addView(sub)
        stateTitleView = title
        statusReasonView = sub

        val btnPlay = makeIconButton("▶", 0xD92BF29B.toInt(), 0xFF03141E.toInt()) {
            onPlayPauseTapped()
        }
        playPauseBtn = btnPlay

        val btnCal = makeIconButton("◎", 0x42FFFFFF.toInt(), 0xFF7CF4FF.toInt()) {
            toggleCalibration()
        }
        calibrateBtn = btnCal

        val btnExpand = makeIconButton("≡", 0x38FFFFFF.toInt(), Color.WHITE) {
            isExpanded = !isExpanded
            expandedPanel?.visibility = if (isExpanded) View.VISIBLE else View.GONE
        }

        val btnStop = makeIconButton("■", 0xD9FF646C.toInt(), Color.WHITE) {
            onEmergencyStopTapped()
        }

        header.addView(dot)
        header.addView(textCol)
        header.addView(btnPlay)
        header.addView(btnCal)
        header.addView(btnExpand)
        header.addView(btnStop)
        root.addView(header)

        // Expandable DarkBot mini-console + quick toggles
        val expanded = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(0, dp(6), 0, dp(2))
        }

        val chipRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        chipNpc = makeChip("NPC") { updateBotConfig { it.copy(huntNpcsEnabled = !it.huntNpcsEnabled) } }
        chipRedBar = makeChip("KRM") { updateBotConfig { it.copy(useVisualEnemyFallback = !it.useVisualEnemyFallback) } }
        chipOrbit = makeChip("ÇMB") { updateBotConfig { it.copy(orbitEnabled = !it.orbitEnabled) } }
        chipFlee = makeChip("KAÇ") { updateBotConfig { it.copy(fleeEnabled = !it.fleeEnabled) } }
        chipBox = makeChip("KUTU") { updateBotConfig { it.copy(collectBoxesEnabled = !it.collectBoxesEnabled) } }
        chipPatrol = makeChip("DEVR") { updateBotConfig { it.copy(patrolEnabled = !it.patrolEnabled) } }
        chipFire = makeChip("ATEŞ") { updateBotConfig { it.copy(autoFireEnabled = !it.autoFireEnabled) } }
        chipPortal = makeChip("PRT") { updateBotConfig { it.copy(portalDetectionEnabled = !it.portalDetectionEnabled) } }
        chipRow.addView(chipNpc)
        chipRow.addView(chipRedBar)
        chipRow.addView(chipOrbit)
        chipRow.addView(chipFlee)
        chipRow.addView(chipBox)
        chipRow.addView(chipPatrol)
        chipRow.addView(chipFire)
        chipRow.addView(chipPortal)
        expanded.addView(chipRow)

        val logTv = TextView(this).apply {
            text = "Canlı log bekleniyor..."
            setTextColor(0xFF93C5FD.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
            typeface = Typeface.MONOSPACE
            setPadding(dp(4), dp(6), dp(4), dp(2))
            maxLines = 4
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
        }
        logView = logTv
        expanded.addView(logTv)

        root.addView(expanded)
        expandedPanel = expanded

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(12)
            y = dp(48)
        }

        // Allow dragging the whole bar via header area
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        header.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = (initialX + (event.rawX - initialTouchX).toInt()).coerceAtLeast(0)
                    params.y = (initialY + (event.rawY - initialTouchY).toInt()).coerceAtLeast(0)
                    runCatching { windowManager.updateViewLayout(root, params) }
                    true
                }
                else -> false
            }
        }

        controlRoot = root
        controlParams = params
        runCatching { windowManager.addView(root, params) }
    }

    private fun makeIconButton(symbol: String, bgColor: Int, fgColor: Int, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = symbol
            setTextColor(fgColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = roundedBg(bgColor, strokeColor = 0x55FFFFFF, strokePx = dp(1), radiusDp = 12f)
            layoutParams = LinearLayout.LayoutParams(dp(32), dp(32)).apply {
                leftMargin = dp(4)
            }
            setOnClickListener { onClick() }
        }

    private fun makeChip(label: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
            typeface = Typeface.MONOSPACE
            gravity = Gravity.CENTER
            setPadding(dp(7), dp(4), dp(7), dp(4))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                rightMargin = dp(4)
            }
            setOnClickListener { onClick() }
        }

    private fun updateBotConfig(transform: (BotConfig) -> BotConfig) {
        val next = transform(BotStateBus.config.value)
        BotStateBus.updateConfig(next)
        val repo = (application as SpaceAcesApp).settingsRepository
        scope.launch(Dispatchers.IO) { repo.saveBotConfig(next) }
    }

    private fun onPlayPauseTapped() {
        val iStatus = InteractionStateBus.telemetry.value.status
        val capStatus = CaptureStateBus.status.value
        val botEnabled = BotStateBus.config.value.botEnabled

        if (iStatus == InteractionStatus.ARMED && capStatus == CaptureStatus.CAPTURING && botEnabled) {
            InteractionStateBus.pause()
            BotStateBus.updateState(BotState.PAUSED, "Kullanıcı duraklattı")
            return
        }

        // Clear E-STOP if user explicitly tapped Play on the floating bar
        if (iStatus == InteractionStatus.EMERGENCY_STOPPED) {
            InteractionStateBus.clearEmergencyStop()
        }

        val cfg = BotStateBus.config.value
        if (!cfg.hasAnyActiveModule()) {
            BotStateBus.updateState(BotState.PAUSED, "Önce uygulamadan özellik seçin")
            val launchApp = Intent(this, com.example.MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            runCatching { startActivity(launchApp) }
            return
        }

        if (!botEnabled) {
            updateBotConfig { it.copy(botEnabled = true) }
        }

        val (w, h) = GameInteractionService.resolveScreenSizePx(this)
        InteractionStateBus.refreshConnectionStatus(this, w, h)
        if (!InteractionStateBus.telemetry.value.serviceConnected) {
            BotStateBus.updateState(BotState.STOPPED, "Erişilebilirlik iznini açın!")
            GameInteractionService.openAccessibilitySettings(this)
            return
        }

        InteractionStateBus.start()
        if (capStatus == CaptureStatus.PAUSED) {
            ScreenCaptureService.sendAction(this, ScreenCaptureService.ACTION_RESUME)
        } else if (capStatus != CaptureStatus.CAPTURING) {
            BotStateBus.updateState(BotState.PAUSED, "Ekran yakalama başlatılmalı")
            val launchApp = Intent(this, com.example.MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            runCatching { startActivity(launchApp) }
        }
    }

    private fun onEmergencyStopTapped() {
        InteractionStateBus.emergencyStop()
        BotStateBus.updateState(BotState.STOPPED, "Acil durdurma aktif")
        if (CaptureStateBus.status.value == CaptureStatus.CAPTURING) {
            ScreenCaptureService.sendAction(this, ScreenCaptureService.ACTION_PAUSE)
        }
    }

    private fun renderControlBar(model: OverlayRenderModel) {
        val bt = model.botTelemetry
        val cfg = model.botConfig
        val isLiveArmed = model.interactionStatus == InteractionStatus.ARMED &&
            model.captureStatus == CaptureStatus.CAPTURING && cfg.botEnabled

        val dotColor = when {
            model.interactionStatus == InteractionStatus.EMERGENCY_STOPPED -> 0xFFEF4444.toInt()
            !isLiveArmed -> 0xFF94A3B8.toInt()
            bt.state == BotState.RESPAWNING -> 0xFFFACC15.toInt()
            bt.state == BotState.FLEEING -> 0xFFF97316.toInt()
            bt.state == BotState.ATTACKING -> 0xFFEF4444.toInt()
            bt.state == BotState.LOCKING -> 0xFF10B981.toInt()
            bt.state == BotState.COLLECTING -> 0xFFF59E0B.toInt()
            bt.state == BotState.TRAVELING -> 0xFF00D8FF.toInt()
            bt.state == BotState.PATROL -> 0xFF38BDF8.toInt()
            else -> 0xFF10B981.toInt()
        }

        statusDotView?.background = roundedBg(dotColor, radiusDp = 99f)
        stateTitleView?.text = if (isLiveArmed) {
            "ACES • ${bt.state.label}"
        } else if (model.captureStatus != CaptureStatus.CAPTURING) {
            "YAKALAMA KAPALI"
        } else {
            "BOT DURAKLATILDI"
        }
        val hpTxt = bt.playerHpPercent?.let { "HP %$it" } ?: "HP —"
        val mapTxt = bt.currentMapName?.let { " • $it" } ?: ""
        val prtTxt = if (bt.portalCount > 0) " • P:${bt.portalCount}" else ""
        statusReasonView?.text = "$hpTxt$mapTxt$prtTxt • ${bt.totalTaps} aks • ${bt.statusReason}"

        playPauseBtn?.apply {
            text = if (isLiveArmed) "⏸" else "▶"
            background = roundedBg(
                fillColor = if (isLiveArmed) 0xD9FFC847.toInt() else 0xD92BF29B.toInt(),
                strokeColor = 0x70FFFFFF,
                strokePx = dp(1),
                radiusDp = 12f,
            )
        }

        calibrateBtn?.apply {
            val active = calibrationView != null
            background = roundedBg(
                fillColor = if (active) 0xB800A8C8.toInt() else 0x38FFFFFF.toInt(),
                strokeColor = if (active) Color.WHITE else 0x50FFFFFF,
                strokePx = dp(1),
                radiusDp = 12f,
            )
        }

        styleChip(chipNpc, cfg.huntNpcsEnabled, 0xFF10B981.toInt())
        styleChip(chipRedBar, cfg.useVisualEnemyFallback, 0xFFEF4444.toInt())
        styleChip(chipOrbit, cfg.orbitEnabled, 0xFF22D3EE.toInt())
        styleChip(chipFlee, cfg.fleeEnabled, 0xFFF97316.toInt())
        styleChip(chipBox, cfg.collectBoxesEnabled, 0xFFF59E0B.toInt())
        styleChip(chipPatrol, cfg.patrolEnabled, 0xFF38BDF8.toInt())
        styleChip(chipFire, cfg.autoFireEnabled, 0xFFFB7185.toInt())
        styleChip(chipPortal, cfg.portalDetectionEnabled, 0xFF00D8FF.toInt())

        logView?.text = if (bt.recentLogs.isEmpty()) {
            "Henüz aksiyon yok. ▶ basıp oyunda bekleyin."
        } else {
            bt.recentLogs.take(4).joinToString("\n")
        }
    }

    private fun styleChip(view: TextView?, active: Boolean, activeColor: Int) {
        view ?: return
        view.background = roundedBg(
            fillColor = if (active) ((activeColor and 0x00FFFFFF) or 0xCC000000.toInt()) else 0x2EFFFFFF.toInt(),
            strokeColor = if (active) 0x80FFFFFF.toInt() else 0x38FFFFFF.toInt(),
            strokePx = dp(1),
            radiusDp = 9f,
        )
        view.setTextColor(if (active) 0xFF04101A.toInt() else 0xFFD6E4F5.toInt())
    }

    private fun toggleCalibration() {
        if (calibrationView != null) {
            removeCalibrationOverlay()
            return
        }
        val cal = CalibrationOverlayView(this, BotStateBus.config.value) { updated ->
            BotStateBus.updateConfig(updated)
            val repo = (application as SpaceAcesApp).settingsRepository
            scope.launch(Dispatchers.IO) { repo.saveBotConfig(updated) }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        )
        // Add calibration BEHIND the floating control bar so user can always press ◎ again to finish
        controlRoot?.let { runCatching { windowManager.removeView(it) } }
        runCatching { windowManager.addView(cal, params) }
        controlRoot?.let { root ->
            controlParams?.let { cp -> runCatching { windowManager.addView(root, cp) } }
        }
        calibrationView = cal
        BotStateBus.setCalibratingOverlay(true)
    }

    private fun removeCalibrationOverlay() {
        calibrationView?.let { runCatching { windowManager.removeView(it) } }
        calibrationView = null
        BotStateBus.setCalibratingOverlay(false)
    }

    private fun createTapFlashOverlay() {
        val flash = TapFlashOverlayView(this)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        )
        runCatching { windowManager.addView(flash, params) }
        tapFlashView = flash
    }

    private data class OverlayRenderModel(
        val botTelemetry: BotTelemetry,
        val botConfig: BotConfig,
        val interactionStatus: InteractionStatus,
        val captureStatus: CaptureStatus,
    )

    /**
     * Fullscreen non-touchable overlay that flashes a crisp reticle wherever the bot dispatches
     * a real AccessibilityService tap on top of Space Aces.
     */
    private class TapFlashOverlayView(context: Context) : View(context) {
        private var activeEvent: TapFlashEvent? = null
        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 8f
        }
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        private val tagBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xCC061018.toInt()
            style = Paint.Style.FILL
        }
        private val tagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 30f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setShadowLayer(4f, 0f, 1f, Color.BLACK)
        }
        private val clearRunnable = Runnable {
            activeEvent = null
            invalidate()
        }

        fun triggerFlash(event: TapFlashEvent) {
            activeEvent = event
            removeCallbacks(clearRunnable)
            invalidate()
            postDelayed(clearRunnable, 650L)
        }

        override fun onDraw(canvas: Canvas) {
            val ev = activeEvent ?: return
            val cx = ev.xNorm * width
            val cy = ev.yNorm * height
            val (color, tag) = when (ev.kind) {
                BotActionKind.OCR_LOCK -> 0xFF10B981.toInt() to "OCR"
                BotActionKind.VISUAL_LOCK -> 0xFF22C55E.toInt() to "NPC"
                BotActionKind.FIRE_BUTTON -> 0xFFEF4444.toInt() to "ATEŞ"
                BotActionKind.ORBIT_DRAG -> 0xFF22D3EE.toInt() to "ÇMB"
                BotActionKind.FLEE_MINIMAP -> 0xFFF97316.toInt() to "KAÇ"
                BotActionKind.AMMO_SWITCH -> 0xFFEAB308.toInt() to "LZR"
                BotActionKind.CONFIG_SWITCH -> 0xFFA855F7.toInt() to "KNF"
                BotActionKind.REPAIR_TAP -> 0xFF4ADE80.toInt() to "REP"
                BotActionKind.RESPAWN_TAP -> 0xFFFACC15.toInt() to "DİR"
                BotActionKind.COLLECT -> 0xFFF59E0B.toInt() to "KUTU"
                BotActionKind.COLLECT_TAP -> 0xFFFACC15.toInt() to "TOPLA"
                BotActionKind.PATROL_MINIMAP -> 0xFF38BDF8.toInt() to "MM"
                BotActionKind.PATROL_JOYSTICK -> 0xFF06B6D4.toInt() to "JOY"
                BotActionKind.PORTAL_MOVE -> 0xFF00D8FF.toInt() to "PRT"
                BotActionKind.PORTAL_JUMP -> 0xFF7B61FF.toInt() to "ATLA"
            }
            fillPaint.color = (color and 0x00FFFFFF) or 0x55000000
            ringPaint.color = color
            if (ev.endXNorm != null && ev.endYNorm != null) {
                val ex = ev.endXNorm * width
                val ey = ev.endYNorm * height
                canvas.drawLine(cx, cy, ex, ey, ringPaint)
                canvas.drawCircle(ex, ey, 18f, fillPaint)
                canvas.drawCircle(ex, ey, 18f, ringPaint)
            }
            canvas.drawCircle(cx, cy, 48f, fillPaint)
            canvas.drawCircle(cx, cy, 48f, ringPaint)
            canvas.drawCircle(cx, cy, 12f, ringPaint)

            val label = "$tag #${ev.seq}"
            val textW = tagPaint.measureText(label)
            val labelY = (cy - 62f).coerceAtLeast(38f)
            val bgRect = RectF(cx - textW * 0.5f - 14f, labelY - 30f, cx + textW * 0.5f + 14f, labelY + 10f)
            canvas.drawRoundRect(bgRect, 8f, 8f, tagBgPaint)
            tagPaint.color = color
            canvas.drawText(label, cx, labelY, tagPaint)
        }
    }

    /**
     * Fullscreen interactive calibration overlay (Vertex Tool style) allowing the user
     * to drag the Minimap Patrol Box and Fire Button Crosshair directly on top of Space Aces.
     */
    @SuppressLint("ClickableViewAccessibility")
    private class CalibrationOverlayView(
        context: Context,
        initialConfig: BotConfig,
        private val onConfigChanged: (BotConfig) -> Unit,
    ) : View(context) {

        private var config = initialConfig
        private var dragMode = DragMode.NONE
        private var dragStartX = 0f
        private var dragStartY = 0f
        private var startConfig = initialConfig

        private val backdropPaint = Paint().apply { color = 0x44020617.toInt() }
        private val mmFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x3338BDF8.toInt() }
        private val mmStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF38BDF8.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 5f
            pathEffect = DashPathEffect(floatArrayOf(18f, 12f), 0f)
        }
        private val fireStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFEF4444.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 6f
        }
        private val fireFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x44EF4444.toInt()
        }
        private val joyStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF22D3EE.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 6f
        }
        private val joyFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x3322D3EE.toInt()
        }
        private val hpStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF4ADE80.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 5f
        }
        private val hpFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x334ADE80.toInt()
        }
        private val collectStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFACC15.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 6f
        }
        private val collectFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x3DFACC15.toInt()
        }
        private val jumpStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFA855F7.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 6f
        }
        private val jumpFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x3DA855F7.toInt()
        }
        private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 30f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setShadowLayer(4f, 0f, 2f, Color.BLACK)
        }

        private enum class DragMode { NONE, MINIMAP_MOVE, MINIMAP_RESIZE, FIRE_MOVE, COLLECT_MOVE, JUMP_MOVE, JOY_MOVE, HP_MOVE }

        override fun onDraw(canvas: Canvas) {
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), backdropPaint)

            canvas.drawText(
                "SPACE ACES: MINIMAP • ATEŞ • TOPLA • ATLA • JOYSTICK • HP BAR sürükleyin (◎ = Kaydet)",
                36f,
                74f,
                labelPaint,
            )

            // 1. Minimap rectangle (top-right radar)
            val ml = config.minimapLeft * width
            val mt = config.minimapTop * height
            val mr = config.minimapRight * width
            val mb = config.minimapBottom * height
            val mmRect = RectF(ml, mt, mr, mb)
            canvas.drawRoundRect(mmRect, 14f, 14f, mmFillPaint)
            canvas.drawRoundRect(mmRect, 14f, 14f, mmStrokePaint)
            canvas.drawText("MINIMAP", ml + 8f, (mt - 12f).coerceAtLeast(36f), labelPaint)
            canvas.drawCircle(mr, mb, 24f, mmFillPaint)
            canvas.drawCircle(mr, mb, 24f, mmStrokePaint)

            // 2. Fire Button crosshair (bottom-right Attack button)
            val fx = config.fireButtonX * width
            val fy = config.fireButtonY * height
            canvas.drawCircle(fx, fy, 48f, fireFillPaint)
            canvas.drawCircle(fx, fy, 48f, fireStrokePaint)
            canvas.drawLine(fx - 64f, fy, fx + 64f, fy, fireStrokePaint)
            canvas.drawLine(fx, fy - 64f, fx, fy + 64f, fireStrokePaint)
            canvas.drawText("ATEŞ", fx - 44f, (fy - 60f).coerceAtLeast(36f), labelPaint)

            // 2b. Collect Crate Button crosshair (right-cluster Collect button)
            val cx = config.collectButtonX * width
            val cy = config.collectButtonY * height
            canvas.drawCircle(cx, cy, 40f, collectFillPaint)
            canvas.drawCircle(cx, cy, 40f, collectStrokePaint)
            canvas.drawLine(cx - 52f, cy, cx + 52f, cy, collectStrokePaint)
            canvas.drawLine(cx, cy - 52f, cx, cy + 52f, collectStrokePaint)
            canvas.drawText("TOPLA", cx - 50f, (cy - 50f).coerceAtLeast(36f), labelPaint)

            // 2c. Portal Jump Button crosshair
            val jpx = config.jumpButtonX * width
            val jpy = config.jumpButtonY * height
            canvas.drawCircle(jpx, jpy, 36f, jumpFillPaint)
            canvas.drawCircle(jpx, jpy, 36f, jumpStrokePaint)
            canvas.drawLine(jpx - 48f, jpy, jpx + 48f, jpy, jumpStrokePaint)
            canvas.drawLine(jpx, jpy - 48f, jpx, jpy + 48f, jumpStrokePaint)
            canvas.drawText("ATLA", jpx - 42f, (jpy - 46f).coerceAtLeast(36f), labelPaint)

            // 3. Left Movement Joystick circle (for DarkBot orbit/circle dragging & box steering)
            val jx = config.joystickX * width
            val jy = config.joystickY * height
            val jr = (config.joystickRadiusNorm * width).coerceIn(48f, 140f)
            canvas.drawCircle(jx, jy, jr, joyFillPaint)
            canvas.drawCircle(jx, jy, jr, joyStrokePaint)
            canvas.drawCircle(jx, jy, 10f, joyStrokePaint)
            canvas.drawText("JOYSTICK (YÖN/ÇEMBER)", (jx - 110f).coerceAtLeast(16f), (jy - jr - 16f).coerceAtLeast(36f), labelPaint)

            // 4. Player HP Bar rect (top-left ship HP reader)
            val hl = config.hpBarLeft * width
            val ht = config.hpBarTop * height
            val hr = config.hpBarRight * width
            val hb = config.hpBarBottom * height
            val hpRect = RectF(hl, ht, hr, hb)
            canvas.drawRoundRect(hpRect, 6f, 6f, hpFillPaint)
            canvas.drawRoundRect(hpRect, 6f, 6f, hpStrokePaint)
            canvas.drawText("HP BAR", hl, hb + 30f, labelPaint)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (width <= 0 || height <= 0) return false
            val tx = event.x
            val ty = event.y

            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    dragStartX = tx
                    dragStartY = ty
                    startConfig = config

                    val fx = config.fireButtonX * width
                    val fy = config.fireButtonY * height
                    val cx = config.collectButtonX * width
                    val cy = config.collectButtonY * height
                    val jpx = config.jumpButtonX * width
                    val jpy = config.jumpButtonY * height
                    val jx = config.joystickX * width
                    val jy = config.joystickY * height
                    val jr = (config.joystickRadiusNorm * width).coerceIn(48f, 140f)
                    val mr = config.minimapRight * width
                    val mb = config.minimapBottom * height
                    val ml = config.minimapLeft * width
                    val mt = config.minimapTop * height
                    val hl = config.hpBarLeft * width
                    val ht = config.hpBarTop * height
                    val hr = config.hpBarRight * width
                    val hb = config.hpBarBottom * height

                    dragMode = when {
                        abs(tx - fx) <= 84f && abs(ty - fy) <= 84f -> DragMode.FIRE_MOVE
                        abs(tx - cx) <= 72f && abs(ty - cy) <= 72f -> DragMode.COLLECT_MOVE
                        abs(tx - jpx) <= 68f && abs(ty - jpy) <= 68f -> DragMode.JUMP_MOVE
                        abs(tx - jx) <= jr + 24f && abs(ty - jy) <= jr + 24f -> DragMode.JOY_MOVE
                        tx in (hl - 18f)..(hr + 18f) && ty in (ht - 24f)..(hb + 24f) -> DragMode.HP_MOVE
                        abs(tx - mr) <= 52f && abs(ty - mb) <= 52f -> DragMode.MINIMAP_RESIZE
                        tx in ml..mr && ty in mt..mb -> DragMode.MINIMAP_MOVE
                        else -> DragMode.NONE
                    }
                    return true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = (tx - dragStartX) / width.toFloat()
                    val dy = (ty - dragStartY) / height.toFloat()
                    config = when (dragMode) {
                        DragMode.FIRE_MOVE -> startConfig.copy(
                            fireButtonX = (startConfig.fireButtonX + dx).coerceIn(0.05f, 0.96f),
                            fireButtonY = (startConfig.fireButtonY + dy).coerceIn(0.06f, 0.95f),
                        )
                        DragMode.COLLECT_MOVE -> startConfig.copy(
                            collectButtonX = (startConfig.collectButtonX + dx).coerceIn(0.05f, 0.96f),
                            collectButtonY = (startConfig.collectButtonY + dy).coerceIn(0.06f, 0.95f),
                        )
                        DragMode.JUMP_MOVE -> startConfig.copy(
                            jumpButtonX = (startConfig.jumpButtonX + dx).coerceIn(0.05f, 0.96f),
                            jumpButtonY = (startConfig.jumpButtonY + dy).coerceIn(0.06f, 0.95f),
                        )
                        DragMode.JOY_MOVE -> startConfig.copy(
                            joystickX = (startConfig.joystickX + dx).coerceIn(0.05f, 0.45f),
                            joystickY = (startConfig.joystickY + dy).coerceIn(0.20f, 0.92f),
                        )
                        DragMode.HP_MOVE -> {
                            val hw = (startConfig.hpBarRight - startConfig.hpBarLeft).coerceIn(0.08f, 0.35f)
                            val hh = (startConfig.hpBarBottom - startConfig.hpBarTop).coerceIn(0.025f, 0.12f)
                            val nl = (startConfig.hpBarLeft + dx).coerceIn(0.01f, 0.96f - hw)
                            val nt = (startConfig.hpBarTop + dy).coerceIn(0.01f, 0.95f - hh)
                            startConfig.copy(
                                hpBarLeft = nl,
                                hpBarTop = nt,
                                hpBarRight = nl + hw,
                                hpBarBottom = nt + hh,
                            )
                        }
                        DragMode.MINIMAP_MOVE -> {
                            val wNorm = (startConfig.minimapRight - startConfig.minimapLeft).coerceIn(0.08f, 0.45f)
                            val hNorm = (startConfig.minimapBottom - startConfig.minimapTop).coerceIn(0.10f, 0.45f)
                            val nl = (startConfig.minimapLeft + dx).coerceIn(0.02f, 0.98f - wNorm)
                            val nt = (startConfig.minimapTop + dy).coerceIn(0.02f, 0.98f - hNorm)
                            startConfig.copy(
                                minimapLeft = nl,
                                minimapTop = nt,
                                minimapRight = nl + wNorm,
                                minimapBottom = nt + hNorm,
                            )
                        }
                        DragMode.MINIMAP_RESIZE -> {
                            val nr = (startConfig.minimapRight + dx).coerceIn(startConfig.minimapLeft + 0.08f, 0.98f)
                            val nb = (startConfig.minimapBottom + dy).coerceIn(startConfig.minimapTop + 0.10f, 0.98f)
                            startConfig.copy(minimapRight = nr, minimapBottom = nb)
                        }
                        DragMode.NONE -> config
                    }
                    invalidate()
                    return true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (dragMode != DragMode.NONE) {
                        onConfigChanged(config)
                    }
                    dragMode = DragMode.NONE
                    return true
                }
            }
            return super.onTouchEvent(event)
        }
    }

    companion object {
        const val ACTION_START = "com.example.overlay.ACTION_START"
        const val ACTION_STOP = "com.example.overlay.ACTION_STOP"
        const val ACTION_TOGGLE_CALIBRATION = "com.example.overlay.ACTION_TOGGLE_CALIBRATION"

        fun canDrawOverlays(context: Context): Boolean =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                Settings.canDrawOverlays(context)
            } else {
                true
            }

        fun openOverlaySettings(context: Context): Boolean {
            return try {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${context.packageName}"),
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                true
            } catch (_: Exception) {
                false
            }
        }

        fun start(context: Context) {
            if (!canDrawOverlays(context)) return
            val intent = Intent(context, FloatingBotOverlayService::class.java).apply {
                action = ACTION_START
            }
            context.startService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, FloatingBotOverlayService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }

        fun toggleCalibration(context: Context) {
            if (!canDrawOverlays(context)) return
            val intent = Intent(context, FloatingBotOverlayService::class.java).apply {
                action = ACTION_TOGGLE_CALIBRATION
            }
            context.startService(intent)
        }
    }
}
