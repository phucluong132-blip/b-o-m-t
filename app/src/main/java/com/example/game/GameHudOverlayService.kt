package com.example.game

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.text.TextUtils
import android.util.Log
import android.util.TypedValue
import android.view.Choreographer
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.TouchDelegate
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.AegisApplication
import com.example.MainActivity
import com.example.R
import com.example.data.preferences.AppLanguage
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Ultra-compact horizontal pill floating Game HUD overlay via WindowManager (TYPE_APPLICATION_OVERLAY).
 *
 * Anti-Cheat safe: uses only standard Android WindowManager overlay views without AccessibilityService,
 * process injection, or game touch hooking.
 * - Collapsed mode: small circular edge-snapped floating dot.
 * - Expanded mode: slim single-line horizontal pill showing 5 live metrics (FPS, Temp, RAM, Ping, Battery %)
 *   plus a one-tap collapse button back into the edge-snapped dot.
 */
class GameHudOverlayService : Service() {

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.w(TAG, "Recovered Game HUD error", throwable)
    }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + exceptionHandler)

    private var windowManager: WindowManager? = null
    private var rootContainer: FrameLayout? = null
    private var minimizedDotContainer: FrameLayout? = null
    private var dotBackground: GradientDrawable? = null
    private var dotIcon: ImageView? = null
    private var dotStatusIndicator: View? = null

    private var expandedPillContainer: LinearLayout? = null
    private var pillBackground: GradientDrawable? = null
    private var metricsStrip: LinearLayout? = null
    private var fpsValueText: TextView? = null
    private var tempValueText: TextView? = null
    private var ramValueText: TextView? = null
    private var pingValueText: TextView? = null
    private var batteryValueText: TextView? = null
    private var collapsePillButton: TextView? = null

    private var layoutParams: WindowManager.LayoutParams? = null
    private var snapAnimator: ValueAnimator? = null
    private var isExpanded = false

    @Volatile
    private var currentFps: Int = -1

    @Volatile
    private var currentPingMs: Int = -1

    private var frameCount = 0
    private var lastFpsWindowNs = 0L
    private var metricsJob: Job? = null
    private var networkSignalJob: Job? = null
    private var fpsCallbackActive = false

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!fpsCallbackActive) return
            if (lastFpsWindowNs == 0L) {
                lastFpsWindowNs = frameTimeNanos
            }
            frameCount++
            val elapsedNs = frameTimeNanos - lastFpsWindowNs
            val windowNs = if (currentFps <= 0) 500_000_000L else 1_000_000_000L
            if (elapsedNs >= windowNs) {
                val maxHz = resolveDisplayMaxRefreshHz()
                val measured = ((frameCount * 1_000_000_000.0) / elapsedNs).roundToInt()
                currentFps = measured.coerceIn(1, maxHz)
                frameCount = 0
                lastFpsWindowNs = frameTimeNanos
            }
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopHudAndSelf()
            return START_NOT_STICKY
        }
        if (!promoteForegroundIfPossible()) {
            isRunning = false
            stopSelf()
            return START_NOT_STICKY
        }
        if (!Settings.canDrawOverlays(this)) {
            stopHudAndSelf()
            return START_NOT_STICKY
        }
        isRunning = true
        (application as? AegisApplication)?.gameBoosterSystemController?.registerBatteryReceiver()

        if (rootContainer == null) {
            attachOverlayWindow()
        }
        startFpsMonitor()
        startMetricsLoop()
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        rootContainer?.post {
            if (isExpanded) {
                clampWindowInsideScreen()
            } else {
                clampWindowInsideScreen()
                snapToNearestEdge(animate = false)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveDisplayMaxRefreshHz(): Int {
        val rate = runCatching {
            val dm = getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
            dm?.getDisplay(Display.DEFAULT_DISPLAY)?.refreshRate
                ?: windowManager?.defaultDisplay?.refreshRate
        }.getOrNull() ?: 60f
        return rate.roundToInt().coerceIn(60, 240)
    }

    private fun promoteForegroundIfPossible(): Boolean {
        return runCatching {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    "Velo Game HUD",
                    NotificationManager.IMPORTANCE_LOW
                ).apply { setShowBadge(false) }
                nm.createNotificationChannel(ch)
            }
            val openAppIntent = PendingIntent.getActivity(
                this,
                31,
                Intent(this, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val stopIntent = PendingIntent.getService(
                this,
                32,
                Intent(this, GameHudOverlayService::class.java).apply { action = ACTION_STOP },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val isVi = (application as? AegisApplication)?.currentLanguageSnapshot() == AppLanguage.VI
            val notif = NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_shield_notification)
                .setContentTitle(if (isVi) "Velo Game HUD đang bật" else "Velo Game HUD Active")
                .setContentText(
                    if (isVi) "Chạm chấm tròn nổi để mở thanh thông số FPS • °C • RAM • Ping • Pin"
                    else "Tap floating dot to open FPS • Temp • RAM • Ping • Battery pill"
                )
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(openAppIntent)
                .addAction(0, if (isVi) "Tắt HUD" else "Close HUD", stopIntent)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build()

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notif,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, notif)
            }
            true
        }.getOrElse { err ->
            Log.w(TAG, "Unable to promote GameHudOverlayService to foreground", err)
            false
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachOverlayWindow() {
        val wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        windowManager = wm

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(6)
            y = dp(120)
        }
        layoutParams = params

        val container = FrameLayout(this)

        // 1. Collapsed Circular Floating Dot (docked smoothly to screen edge)
        val dotSize = dp(44)
        val dotBg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#EB080E1A"))
            setStroke(dp(1.5f), Color.parseColor("#CC38BDF8"))
        }
        val dotView = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(dotSize, dotSize)
            background = dotBg
            elevation = dp(6).toFloat()
            contentDescription = "Expand Game HUD"
        }
        val dotCenterIcon = ImageView(this).apply {
            setImageResource(R.drawable.ic_shield_notification)
            setColorFilter(Color.parseColor("#38BDF8"))
            val iconSize = dp(20)
            layoutParams = FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER)
        }
        val statusDotBg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#94A3B8"))
            setStroke(dp(1), Color.parseColor("#080E1A"))
        }
        val statusDot = View(this).apply {
            val s = dp(9)
            layoutParams = FrameLayout.LayoutParams(s, s, Gravity.TOP or Gravity.END).apply {
                topMargin = dp(4)
                marginEnd = dp(4)
            }
            background = statusDotBg
        }
        dotView.addView(dotCenterIcon)
        dotView.addView(statusDot)

        // 2. Expanded Ultra-Compact Horizontal Pill Bar (FPS • Temp • RAM • Ping • Battery % + Collapse)
        val pillBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(999).toFloat()
            setColor(Color.parseColor("#E8070C17"))
            setStroke(dp(1.2f), Color.parseColor("#9938BDF8"))
        }
        val pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = pillBg
            elevation = dp(8).toFloat()
            setPadding(dp(8), dp(4), dp(5), dp(4))
            visibility = View.GONE
        }

        val strip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val fpsText = createMetricTextView("-- FPS", "#34D399")
        val tempText = createMetricTextView("--°C", "#38BDF8")
        val ramText = createMetricTextView("RAM --%", "#A78BFA")
        val pingText = createMetricTextView("--ms", "#34D399")
        val batteryText = createMetricTextView("--%", "#34D399")

        strip.addView(fpsText)
        strip.addView(createMetricDivider())
        strip.addView(tempText)
        strip.addView(createMetricDivider())
        strip.addView(ramText)
        strip.addView(createMetricDivider())
        strip.addView(pingText)
        strip.addView(createMetricDivider())
        strip.addView(batteryText)

        val collapseBg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#24324A"))
            setStroke(dp(1), Color.parseColor("#64748B"))
        }
        val btnCollapse = TextView(this).apply {
            text = "●"
            setTextColor(Color.parseColor("#E2E8F0"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = collapseBg
            contentDescription = "Collapse Game HUD"
            setOnClickListener {
                setExpanded(false)
                container.post { snapToNearestEdge(animate = true) }
            }
        }
        val collapseSize = dp(24)
        pill.addView(
            strip,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
        pill.addView(
            btnCollapse,
            LinearLayout.LayoutParams(collapseSize, collapseSize).apply {
                marginStart = dp(5)
            }
        )

        // Expand TouchDelegate around collapse button so touch target reaches ~48dp without bloating the slim pill
        pill.post {
            val hitRect = Rect()
            btnCollapse.getHitRect(hitRect)
            val pad = dp(12)
            hitRect.top -= pad
            hitRect.bottom += pad
            hitRect.left -= dp(6)
            hitRect.right += pad
            pill.touchDelegate = TouchDelegate(hitRect, btnCollapse)
        }

        container.addView(dotView)
        container.addView(pill)

        // Smooth drag & tap on circular edge dot
        attachDragTouchListener(
            target = dotView,
            onTap = { setExpanded(true) },
            onDragEnd = { snapToNearestEdge(animate = true) }
        )

        // Smooth drag anywhere along the horizontal pill metrics strip
        attachDragTouchListener(
            target = strip,
            onTap = {},
            onDragEnd = { clampWindowInsideScreen() }
        )

        rootContainer = container
        minimizedDotContainer = dotView
        dotBackground = dotBg
        dotIcon = dotCenterIcon
        dotStatusIndicator = statusDot
        expandedPillContainer = pill
        pillBackground = pillBg
        metricsStrip = strip
        fpsValueText = fpsText
        tempValueText = tempText
        ramValueText = ramText
        pingValueText = pingText
        batteryValueText = batteryText
        collapsePillButton = btnCollapse

        runCatching {
            wm.addView(container, params)
            setExpanded(false)
            container.post { snapToNearestEdge(animate = false) }
        }.onFailure { err ->
            Log.w(TAG, "Unable to attach Game HUD overlay", err)
            stopHudAndSelf()
        }
    }

    private fun createMetricTextView(initialText: String, colorHex: String): TextView {
        return TextView(this).apply {
            text = initialText
            setTextColor(Color.parseColor(colorHex))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            maxLines = 1
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
            includeFontPadding = false
        }
    }

    private fun createMetricDivider(): View {
        return View(this).apply {
            setBackgroundColor(Color.parseColor("#4D64748B"))
            layoutParams = LinearLayout.LayoutParams(dp(1), dp(10)).apply {
                marginStart = dp(4)
                marginEnd = dp(4)
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDragTouchListener(
        target: View,
        onTap: () -> Unit,
        onDragEnd: () -> Unit
    ) {
        var startX = 0
        var startY = 0
        var touchStartX = 0f
        var touchStartY = 0f
        var moved = false

        target.setOnTouchListener { _, event ->
            val wm = windowManager ?: return@setOnTouchListener false
            val container = rootContainer ?: return@setOnTouchListener false
            val params = layoutParams ?: return@setOnTouchListener false
            val dm = resources.displayMetrics
            val viewWidth = container.width.takeIf { it > 0 } ?: dp(44)
            val viewHeight = container.height.takeIf { it > 0 } ?: dp(44)
            val maxX = (dm.widthPixels - viewWidth).coerceAtLeast(0)
            val minY = dp(20)
            val maxY = (dm.heightPixels - viewHeight - dp(20)).coerceAtLeast(minY)

            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    snapAnimator?.cancel()
                    startX = params.x
                    startY = params.y
                    touchStartX = event.rawX
                    touchStartY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchStartX).roundToInt()
                    val dy = (event.rawY - touchStartY).roundToInt()
                    if (abs(dx) > dp(4) || abs(dy) > dp(4)) {
                        moved = true
                    }
                    params.x = (startX + dx).coerceIn(0, maxX)
                    params.y = (startY + dy).coerceIn(minY, maxY)
                    if (container.isAttachedToWindow) {
                        runCatching { wm.updateViewLayout(container, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (!moved && event.actionMasked == MotionEvent.ACTION_UP) {
                        onTap()
                    } else if (moved) {
                        onDragEnd()
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun snapToNearestEdge(animate: Boolean) {
        val wm = windowManager ?: return
        val container = rootContainer ?: return
        val params = layoutParams ?: return
        if (!container.isAttachedToWindow) return

        val screenWidth = resources.displayMetrics.widthPixels
        val dotWidth = minimizedDotContainer?.width?.takeIf { it > 0 }
            ?: container.width.takeIf { it > 0 }
            ?: dp(44)
        val centerX = params.x + dotWidth / 2
        val targetX = if (centerX <= screenWidth / 2) {
            dp(4)
        } else {
            (screenWidth - dotWidth - dp(4)).coerceAtLeast(0)
        }

        if (!animate) {
            params.x = targetX
            runCatching { wm.updateViewLayout(container, params) }
            return
        }

        snapAnimator?.cancel()
        val startX = params.x
        snapAnimator = ValueAnimator.ofInt(startX, targetX).apply {
            duration = 160L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                if (!container.isAttachedToWindow) return@addUpdateListener
                params.x = anim.animatedValue as Int
                runCatching { wm.updateViewLayout(container, params) }
            }
            start()
        }
    }

    private fun clampWindowInsideScreen() {
        val wm = windowManager ?: return
        val container = rootContainer ?: return
        val params = layoutParams ?: return
        if (!container.isAttachedToWindow) return
        val dm = resources.displayMetrics
        val w = container.width.takeIf { it > 0 } ?: return
        val h = container.height.takeIf { it > 0 } ?: return
        val maxX = (dm.widthPixels - w - dp(4)).coerceAtLeast(0)
        val minY = dp(20)
        val maxY = (dm.heightPixels - h - dp(20)).coerceAtLeast(minY)
        val clampedX = params.x.coerceIn(dp(4).coerceAtMost(maxX), maxX)
        val clampedY = params.y.coerceIn(minY, maxY)
        if (clampedX != params.x || clampedY != params.y) {
            params.x = clampedX
            params.y = clampedY
            runCatching { wm.updateViewLayout(container, params) }
        }
    }

    private fun setExpanded(expand: Boolean) {
        isExpanded = expand
        snapAnimator?.cancel()
        minimizedDotContainer?.visibility = if (expand) View.GONE else View.VISIBLE
        expandedPillContainer?.visibility = if (expand) View.VISIBLE else View.GONE
        updateHudLabels()
        if (expand) {
            rootContainer?.post { clampWindowInsideScreen() }
        }
    }

    private fun startFpsMonitor() {
        if (fpsCallbackActive) return
        fpsCallbackActive = true
        frameCount = 0
        lastFpsWindowNs = 0L
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    private fun startMetricsLoop() {
        metricsJob?.cancel()
        networkSignalJob?.cancel()
        val app = application as? AegisApplication

        if (app != null) {
            networkSignalJob = serviceScope.launch {
                app.networkChangeSignal.collectLatest {
                    val ms = withContext(Dispatchers.IO) {
                        runCatching { app.networkAuditEngine.measureRealNetworkLatencyMs() }.getOrDefault(-1)
                    }
                    currentPingMs = ms
                    updateHudLabels()
                }
            }
        }

        metricsJob = serviceScope.launch {
            var tick = 0
            while (isActive && isRunning) {
                if (tick % 3 == 0 && app != null) {
                    launch {
                        val ms = withContext(Dispatchers.IO) {
                            runCatching {
                                app.networkAuditEngine.measureRealNetworkLatencyMs()
                            }.getOrDefault(-1)
                        }
                        currentPingMs = ms
                        if (isRunning) {
                            updateHudLabels()
                        }
                    }
                }
                updateHudLabels()
                tick++
                delay(1000L)
            }
        }
    }

    private fun updateHudLabels() {
        val app = application as? AegisApplication ?: return
        val telemetry = app.gameBoosterSystemController.readSystemTelemetry()
        val netActive = GameNetworkVpnService.isRunning || app.vpnStateHolder.state.value.isGameNetworkFirewallActive

        // Update Floating Dot accent & live status dot color
        val strokeColorHex = if (netActive) "#CC34D399" else "#CC38BDF8"
        val dotIconColor = if (netActive) "#34D399" else "#38BDF8"
        dotBackground?.setStroke(dp(1.5f), Color.parseColor(strokeColorHex))
        dotIcon?.setColorFilter(Color.parseColor(dotIconColor))

        val pingColorHex = when {
            currentPingMs <= 0 -> "#FF4D6D"
            currentPingMs < 80 -> "#34D399"
            currentPingMs < 150 -> "#FBBF24"
            else -> "#FF4D6D"
        }
        (dotStatusIndicator?.background as? GradientDrawable)?.setColor(Color.parseColor(pingColorHex))

        if (!isExpanded) return

        pillBackground?.setStroke(
            dp(1.2f),
            Color.parseColor(if (netActive) "#B334D399" else "#9938BDF8")
        )

        // 1. FPS
        val fpsColor = when {
            currentFps <= 0 -> "#CBD5E1"
            currentFps >= 50 -> "#34D399"
            currentFps >= 30 -> "#FBBF24"
            else -> "#FF4D6D"
        }
        fpsValueText?.text = if (currentFps > 0) "${currentFps} FPS" else "-- FPS"
        fpsValueText?.setTextColor(Color.parseColor(fpsColor))

        // 2. Temperature (°C)
        val tempC = telemetry.batteryTempCelsius
        val tempColor = when {
            tempC <= 0f -> "#CBD5E1"
            tempC < 38f -> "#22D3EE"
            tempC < 42.5f -> "#FBBF24"
            else -> "#FF4D6D"
        }
        tempValueText?.text = if (tempC > 0f) {
            String.format(Locale.US, "%.1f°C", tempC)
        } else {
            "--°C"
        }
        tempValueText?.setTextColor(Color.parseColor(tempColor))

        // 3. RAM (%)
        val ramPct = telemetry.ramUsagePercent
        val ramColor = when {
            ramPct < 75 -> "#A78BFA"
            ramPct < 88 -> "#FBBF24"
            else -> "#FF4D6D"
        }
        ramValueText?.text = "RAM ${ramPct}%"
        ramValueText?.setTextColor(Color.parseColor(ramColor))

        // 4. Ping (ms)
        pingValueText?.text = if (currentPingMs > 0) "${currentPingMs}ms" else "--ms"
        pingValueText?.setTextColor(Color.parseColor(pingColorHex))

        // 5. Battery (%)
        val isVi = app.currentLanguageSnapshot() == AppLanguage.VI
        val batPct = telemetry.batteryLevel
        val batColor = when {
            batPct <= 15 -> "#FF4D6D"
            batPct <= 30 -> "#FBBF24"
            else -> "#34D399"
        }
        val chargePrefix = when {
            telemetry.isCharging -> "⚡"
            isVi -> "Pin "
            else -> "Bat "
        }
        batteryValueText?.text = "$chargePrefix${batPct}%"
        batteryValueText?.setTextColor(Color.parseColor(batColor))
    }

    private fun detachAndClearOverlayViews() {
        snapAnimator?.cancel()
        snapAnimator = null
        val wm = windowManager
        val container = rootContainer
        if (wm != null && container != null && container.isAttachedToWindow) {
            runCatching { wm.removeViewImmediate(container) }
        }
        rootContainer = null
        minimizedDotContainer = null
        dotBackground = null
        dotIcon = null
        dotStatusIndicator = null
        expandedPillContainer = null
        pillBackground = null
        metricsStrip = null
        fpsValueText = null
        tempValueText = null
        ramValueText = null
        pingValueText = null
        batteryValueText = null
        collapsePillButton = null
        layoutParams = null
        windowManager = null
    }

    private fun stopHudAndSelf() {
        isRunning = false
        fpsCallbackActive = false
        metricsJob?.cancel()
        networkSignalJob?.cancel()
        Choreographer.getInstance().removeFrameCallback(frameCallback)
        detachAndClearOverlayViews()
        (application as? AegisApplication)?.gameBoosterSystemController?.unregisterBatteryReceiver()
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    override fun onDestroy() {
        isRunning = false
        fpsCallbackActive = false
        metricsJob?.cancel()
        networkSignalJob?.cancel()
        Choreographer.getInstance().removeFrameCallback(frameCallback)
        detachAndClearOverlayViews()
        (application as? AegisApplication)?.gameBoosterSystemController?.unregisterBatteryReceiver()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
    }

    private fun dp(value: Float): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value,
            resources.displayMetrics
        ).toInt().coerceAtLeast(1)
    }

    companion object {
        private const val TAG = "GameHudOverlayService"
        private const val CHANNEL_ID = "velo_game_hud_channel"
        private const val NOTIFICATION_ID = 1012
        const val ACTION_START = "com.example.game.ACTION_HUD_START"
        const val ACTION_STOP = "com.example.game.ACTION_HUD_STOP"

        @Volatile
        var isRunning: Boolean = false
            private set

        fun start(context: Context) {
            if (!Settings.canDrawOverlays(context)) return
            runCatching {
                val intent = Intent(context.applicationContext, GameHudOverlayService::class.java).apply {
                    action = ACTION_START
                }
                ContextCompat.startForegroundService(context.applicationContext, intent)
            }
        }

        fun stop(context: Context) {
            if (!isRunning) return
            runCatching {
                val intent = Intent(context.applicationContext, GameHudOverlayService::class.java).apply {
                    action = ACTION_STOP
                }
                context.applicationContext.startService(intent)
            }
        }
    }
}
