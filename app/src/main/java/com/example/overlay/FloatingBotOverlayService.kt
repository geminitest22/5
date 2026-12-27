package com.example.overlay

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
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
import com.example.MainActivity
import com.example.SpaceAcesApp
import com.example.bot.BotActionKind
import com.example.bot.BotConfig
import com.example.bot.BotState
import com.example.bot.BotStateBus
import com.example.bot.BotTelemetry
import com.example.bot.BoxCollectorBus
import com.example.bot.TapFlashEvent
import com.example.collector.CollectorPhase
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
 * Clean Carbon Matte floating overlay strictly for Bonus & Hediye Kutusu collection.
 * Provides Play/Pause, Stop, expandable Bonus/Hediye/Kör Devriye toggles, and a focused
 * 2-item on-screen calibration overlay (Left Joystick & TOPLA button — zero minimap).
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
    private var chipBonus: TextView? = null
    private var chipGift: TextView? = null
    private var chipPatrol: TextView? = null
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
                combine(
                    BoxCollectorBus.bonusCollectedCount,
                    BoxCollectorBus.giftCollectedCount,
                    BoxCollectorBus.collectorPhase,
                ) { b, g, p -> Triple(b, g, p) },
            ) { botTel, botCfg, iTel, capStatus, triple ->
                OverlayRenderModel(botTel, botCfg, iTel.status, capStatus, triple.first, triple.second, triple.third)
            }.collect(::renderControlBar)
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
            ACTION_STOP -> stopSelf()
            ACTION_TOGGLE_CALIBRATION -> toggleCalibration()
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

    private fun flatBg(fillColor: Int, strokeColor: Int = Color.TRANSPARENT, strokePx: Int = 0, radiusDp: Float = 8f): GradientDrawable =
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
            background = flatBg(
                fillColor = 0xEE141921.toInt(),
                strokeColor = 0xFF2D3542.toInt(),
                strokePx = dp(1),
                radiusDp = 12f,
            )
            setPadding(dp(10), dp(7), dp(10), dp(7))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val dot = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(9), dp(9)).apply { rightMargin = dp(7) }
            background = flatBg(0xFF22C55E.toInt(), radiusDp = 99f)
        }
        statusDotView = dot

        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(dp(122), LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                rightMargin = dp(6)
            }
        }
        val title = TextView(this).apply {
            text = "KUTU TOPLAYICI"
            setTextColor(0xFFF4F6F9.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            maxLines = 1
        }
        val sub = TextView(this).apply {
            text = "B: 0 • H: 0"
            setTextColor(0xFF9CA6B8.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            maxLines = 1
        }
        textCol.addView(title)
        textCol.addView(sub)
        stateTitleView = title
        statusReasonView = sub

        val btnPlay = makeIconButton("▶", 0xFF22C55E.toInt(), 0xFF07170C.toInt()) { onPlayPauseTapped() }
        playPauseBtn = btnPlay

        val btnCal = makeIconButton("◎", 0xFF232A36.toInt(), 0xFF0EA5E9.toInt()) { toggleCalibration() }
        calibrateBtn = btnCal

        val btnExpand = makeIconButton("≡", 0xFF232A36.toInt(), 0xFFF4F6F9.toInt()) {
            isExpanded = !isExpanded
            expandedPanel?.visibility = if (isExpanded) View.VISIBLE else View.GONE
        }

        val btnStop = makeIconButton("■", 0xFFEF4444.toInt(), Color.WHITE) { onStopTapped() }

        header.addView(dot)
        header.addView(textCol)
        header.addView(btnPlay)
        header.addView(btnCal)
        header.addView(btnExpand)
        header.addView(btnStop)
        root.addView(header)

        val expanded = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(0, dp(7), 0, dp(1))
        }
        chipBonus = makeChip("BONUS") {
            updateBotConfig { it.copy(collectBonusEnabled = !it.collectBonusEnabled) }
        }
        chipGift = makeChip("HEDİYE") {
            updateBotConfig { it.copy(collectGiftEnabled = !it.collectGiftEnabled) }
        }
        chipPatrol = makeChip("DEVRİYE") {
            updateBotConfig { it.copy(patrolEnabled = !it.patrolEnabled) }
        }
        expanded.addView(chipBonus)
        expanded.addView(chipGift)
        expanded.addView(chipPatrol)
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
            background = flatBg(bgColor, strokeColor = 0xFF333D4D.toInt(), strokePx = dp(1), radiusDp = 8f)
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply { leftMargin = dp(4) }
            setOnClickListener { onClick() }
        }

    private fun makeChip(label: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            setTextColor(0xFFF4F6F9.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(6), dp(10), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { rightMargin = dp(6) }
            setOnClickListener { onClick() }
        }

    private fun updateBotConfig(transform: (BotConfig) -> BotConfig) {
        val next = BoxCollectorBus.enforceBoxOnly(transform(BotStateBus.config.value))
        BotStateBus.updateConfig(next)
        val repo = (application as SpaceAcesApp).settingsRepository
        scope.launch(Dispatchers.IO) { repo.saveBotConfig(next) }
    }

    private fun onPlayPauseTapped() {
        val iStatus = InteractionStateBus.telemetry.value.status
        val capStatus = CaptureStateBus.status.value

        if (iStatus == InteractionStatus.ARMED && capStatus == CaptureStatus.CAPTURING) {
            InteractionStateBus.pause()
            BotStateBus.updateState(BotState.PAUSED, "Duraklatıldı")
            return
        }

        if (iStatus == InteractionStatus.EMERGENCY_STOPPED) {
            InteractionStateBus.clearEmergencyStop()
        }

        val (w, h) = GameInteractionService.resolveScreenSizePx(this)
        InteractionStateBus.refreshConnectionStatus(this, w, h)
        if (!InteractionStateBus.telemetry.value.serviceConnected) {
            BotStateBus.updateState(BotState.STOPPED, "Erişilebilirlik iznini açın")
            GameInteractionService.openAccessibilitySettings(this)
            return
        }

        InteractionStateBus.start()
        if (capStatus == CaptureStatus.PAUSED) {
            ScreenCaptureService.sendAction(this, ScreenCaptureService.ACTION_RESUME)
        } else if (capStatus != CaptureStatus.CAPTURING) {
            val launchApp = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            runCatching { startActivity(launchApp) }
        }
    }

    private fun onStopTapped() {
        InteractionStateBus.emergencyStop()
        BotStateBus.updateState(BotState.STOPPED, "Durduruldu")
        if (CaptureStateBus.status.value == CaptureStatus.CAPTURING) {
            ScreenCaptureService.sendAction(this, ScreenCaptureService.ACTION_PAUSE)
        }
    }

    private fun renderControlBar(model: OverlayRenderModel) {
        val bt = model.botTelemetry
        val cfg = model.botConfig
        val isLive = model.interactionStatus == InteractionStatus.ARMED &&
            model.captureStatus == CaptureStatus.CAPTURING

        val dotColor = when {
            model.interactionStatus == InteractionStatus.EMERGENCY_STOPPED -> 0xFFEF4444.toInt()
            !isLive -> 0xFF687385.toInt()
            model.phase == CollectorPhase.COLLECTING_VERIFYING -> 0xFF22C55E.toInt()
            model.phase == CollectorPhase.LOCKED_MOVING -> 0xFF0EA5E9.toInt()
            else -> 0xFFF59E0B.toInt()
        }
        statusDotView?.background = flatBg(dotColor, radiusDp = 99f)
        stateTitleView?.text = when {
            isLive -> model.phase.label
            model.captureStatus != CaptureStatus.CAPTURING -> "YAKALAMA KAPALI"
            else -> "DURAKLATILDI"
        }
        statusReasonView?.text = "B:${model.bonusCount} • H:${model.giftCount}"

        playPauseBtn?.apply {
            text = if (isLive) "⏸" else "▶"
            setTextColor(if (isLive) 0xFF1A1200.toInt() else 0xFF07170C.toInt())
            background = flatBg(
                fillColor = if (isLive) 0xFFF59E0B.toInt() else 0xFF22C55E.toInt(),
                radiusDp = 8f,
            )
        }

        calibrateBtn?.apply {
            val active = calibrationView != null
            background = flatBg(
                fillColor = if (active) 0xFF0EA5E9.toInt() else 0xFF232A36.toInt(),
                strokeColor = if (active) 0xFF7DD3FC.toInt() else 0xFF333D4D.toInt(),
                strokePx = dp(1),
                radiusDp = 8f,
            )
            setTextColor(if (active) 0xFF05131E.toInt() else 0xFF0EA5E9.toInt())
        }

        styleChip(chipBonus, cfg.collectBonusEnabled, 0xFF0EA5E9.toInt())
        styleChip(chipGift, cfg.collectGiftEnabled, 0xFFE11D48.toInt())
        styleChip(chipPatrol, cfg.patrolEnabled, 0xFFF59E0B.toInt())
    }

    private fun styleChip(view: TextView?, active: Boolean, activeColor: Int) {
        view ?: return
        view.background = flatBg(
            fillColor = if (active) activeColor else 0xFF1E242E.toInt(),
            strokeColor = if (active) activeColor else 0xFF333D4D.toInt(),
            strokePx = dp(1),
            radiusDp = 7f,
        )
        view.setTextColor(if (active) 0xFFFFFFFF.toInt() else 0xFF9CA6B8.toInt())
    }

    private fun toggleCalibration() {
        if (calibrationView != null) {
            removeCalibrationOverlay()
            return
        }
        val cal = CalibrationOverlayView(this, BotStateBus.config.value) { updated ->
            val sanitized = BoxCollectorBus.enforceBoxOnly(updated)
            BotStateBus.updateConfig(sanitized)
            val repo = (application as SpaceAcesApp).settingsRepository
            scope.launch(Dispatchers.IO) { repo.saveBotConfig(sanitized) }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        )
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
        val bonusCount: Long,
        val giftCount: Long,
        val phase: CollectorPhase,
    )

    private class TapFlashOverlayView(context: Context) : View(context) {
        private var activeEvent: TapFlashEvent? = null
        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 6f
        }
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val tagBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xE6141921.toInt()
            style = Paint.Style.FILL
        }
        private val tagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 28f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        private val clearRunnable = Runnable {
            activeEvent = null
            invalidate()
        }

        fun triggerFlash(event: TapFlashEvent) {
            activeEvent = event
            removeCallbacks(clearRunnable)
            invalidate()
            postDelayed(clearRunnable, 550L)
        }

        override fun onDraw(canvas: Canvas) {
            val ev = activeEvent ?: return
            val cx = ev.xNorm * width
            val cy = ev.yNorm * height
            val (color, tag) = when (ev.kind) {
                BotActionKind.COLLECT -> 0xFF0EA5E9.toInt() to "KUTU"
                BotActionKind.COLLECT_TAP -> 0xFF22C55E.toInt() to "TOPLA"
                BotActionKind.PATROL_JOYSTICK -> 0xFFF59E0B.toInt() to "DEVRİYE"
                else -> 0xFF9CA6B8.toInt() to "TIK"
            }
            fillPaint.color = (color and 0x00FFFFFF) or 0x3A000000
            ringPaint.color = color
            if (ev.endXNorm != null && ev.endYNorm != null) {
                val ex = ev.endXNorm * width
                val ey = ev.endYNorm * height
                canvas.drawLine(cx, cy, ex, ey, ringPaint)
                canvas.drawCircle(ex, ey, 16f, fillPaint)
                canvas.drawCircle(ex, ey, 16f, ringPaint)
            }
            canvas.drawCircle(cx, cy, 42f, fillPaint)
            canvas.drawCircle(cx, cy, 42f, ringPaint)
            val label = tag
            val textW = tagPaint.measureText(label)
            val labelY = (cy - 54f).coerceAtLeast(36f)
            canvas.drawRoundRect(
                RectF(cx - textW * 0.5f - 12f, labelY - 26f, cx + textW * 0.5f + 12f, labelY + 10f),
                8f, 8f, tagBgPaint,
            )
            tagPaint.color = color
            canvas.drawText(label, cx, labelY, tagPaint)
        }
    }

    /**
     * Focused 2-control calibration overlay: Left Joystick and TOPLA button (no minimap).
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

        private val backdropPaint = Paint().apply { color = 0x550E1116.toInt() }
        private val joyStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF0EA5E9.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 6f
        }
        private val joyFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x2D0EA5E9.toInt() }
        private val collectStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF22C55E.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 6f
        }
        private val collectFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x3322C55E.toInt() }
        private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 28f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setShadowLayer(4f, 0f, 1f, Color.BLACK)
        }

        private enum class DragMode { NONE, COLLECT_MOVE, JOY_MOVE }

        override fun onDraw(canvas: Canvas) {
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), backdropPaint)
            canvas.drawText(
                "JOYSTICK • TOPLA sürükleyin  (◎ = Kaydet)",
                36f,
                70f,
                labelPaint,
            )

            // 1. TOPLA button
            val cx = config.collectButtonX * width
            val cy = config.collectButtonY * height
            canvas.drawCircle(cx, cy, 42f, collectFillPaint)
            canvas.drawCircle(cx, cy, 42f, collectStrokePaint)
            canvas.drawLine(cx - 56f, cy, cx + 56f, cy, collectStrokePaint)
            canvas.drawLine(cx, cy - 56f, cx, cy + 56f, collectStrokePaint)
            canvas.drawText("TOPLA", cx - 48f, (cy - 54f).coerceAtLeast(36f), labelPaint)

            // 2. Left Joystick
            val jx = config.joystickX * width
            val jy = config.joystickY * height
            val jr = (config.joystickRadiusNorm * width).coerceIn(48f, 140f)
            canvas.drawCircle(jx, jy, jr, joyFillPaint)
            canvas.drawCircle(jx, jy, jr, joyStrokePaint)
            canvas.drawCircle(jx, jy, 10f, joyStrokePaint)
            canvas.drawText("JOYSTICK", (jx - 64f).coerceAtLeast(16f), (jy - jr - 16f).coerceAtLeast(36f), labelPaint)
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

                    val cx = config.collectButtonX * width
                    val cy = config.collectButtonY * height
                    val jx = config.joystickX * width
                    val jy = config.joystickY * height
                    val jr = (config.joystickRadiusNorm * width).coerceIn(48f, 140f)

                    dragMode = when {
                        abs(tx - cx) <= 76f && abs(ty - cy) <= 76f -> DragMode.COLLECT_MOVE
                        abs(tx - jx) <= jr + 24f && abs(ty - jy) <= jr + 24f -> DragMode.JOY_MOVE
                        else -> DragMode.NONE
                    }
                    return true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = (tx - dragStartX) / width.toFloat()
                    val dy = (ty - dragStartY) / height.toFloat()
                    config = when (dragMode) {
                        DragMode.COLLECT_MOVE -> startConfig.copy(
                            collectButtonX = (startConfig.collectButtonX + dx).coerceIn(0.05f, 0.96f),
                            collectButtonY = (startConfig.collectButtonY + dy).coerceIn(0.06f, 0.95f),
                        )
                        DragMode.JOY_MOVE -> startConfig.copy(
                            joystickX = (startConfig.joystickX + dx).coerceIn(0.05f, 0.45f),
                            joystickY = (startConfig.joystickY + dy).coerceIn(0.20f, 0.92f),
                        )
                        DragMode.NONE -> config
                    }
                    invalidate()
                    return true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (dragMode != DragMode.NONE) onConfigChanged(config)
                    dragMode = DragMode.NONE
                    return true
                }
            }
            return super.onTouchEvent(event)
        }
    }

    companion object {
        const val ACTION_STOP = "com.example.overlay.ACTION_STOP"
        const val ACTION_TOGGLE_CALIBRATION = "com.example.overlay.ACTION_TOGGLE_CALIBRATION"

        fun canDrawOverlays(context: Context): Boolean =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                Settings.canDrawOverlays(context)
            } else {
                true
            }

        fun openOverlaySettings(context: Context): Boolean = try {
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

        fun start(context: Context) {
            if (!canDrawOverlays(context)) return
            val intent = Intent(context, FloatingBotOverlayService::class.java)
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
