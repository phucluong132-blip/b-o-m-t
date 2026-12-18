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
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.text.TextUtils
import android.util.Log
import android.util.TypedValue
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
    private var currentPingMs: Int = -1

    private var cachedRefreshHz: Int = -1
    private var metricsJob: Job? = null
    private var networkSignalJob: Job? = null
    private var dotStateJob: Job? = null

    // Preallocated buffers & diff caches to avoid heap/String allocations per HUD tick
    private val fastHudMetrics = GameBoosterSystemController.FastHudMetrics()
    private val labelSb = StringBuilder(24)
    private var lastShownNetActive: Boolean? = null
    private var lastShownDotPingColor: Int = 0
    private var lastShownHz: Int = Int.MIN_VALUE
    private var lastShownHzColor: Int = 0
    private var lastShownTempTenths: Int = Int.MIN_VALUE
    private var lastShownTempSourceCode: Int = Int.MIN_VALUE
    private var lastShownTempColor: Int = 0
    private var lastShownRamPct: Int = Int.MIN_VALUE
    private var lastShownRamUsedTenths: Int = Int.MIN_VALUE
    private var lastShownRamTotalTenths: Int = Int.MIN_VALUE
    private var lastShownRamValid: Boolean? = null
    private var lastShownRamColor: Int = 0
    private var lastShownPingMs: Int = Int.MIN_VALUE
    private var lastShownPingColor: Int = 0
    private var lastShownBatPct: Int = Int.MIN_VALUE
    private var lastShownCharging: Boolean? = null
    private var lastShownIsVi: Boolean? = null
    private var lastShownBatColor: Int = 0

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

        if (rootContainer == null) {
            attachOverlayWindow()
        } else {
            syncPollingForExpandedState()
        }
        observeDotFirewallState()
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        cachedRefreshHz = resolveDisplayMaxRefreshHz()
        rootContainer?.post {
            if (isExpanded) {
                updateExpandedHudLabels()
                clampWindowInsideScreen()
            } else {
                clampWindowInsideScreen()
                snapToNearestEdge(animate = false)
            }
        }
    }

    private fun resolveDisplayMaxRefreshHz(): Int {
        return TelemetryMetricsHelper.resolveDisplayRefreshRateHz(this)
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
                    if (isVi) "Chạm chấm tròn nổi để mở thanh thông số Hz • °C • RAM • Ping • Pin"
                    else "Tap floating dot to open Hz • Temp • RAM • Ping • Battery pill"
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
        cachedRefreshHz = resolveDisplayMaxRefreshHz()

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
            setColor(COLOR_DOT_BG)
            setStroke(dp(1.5f), COLOR_DOT_STROKE_IDLE)
        }
        val dotView = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(dotSize, dotSize)
            background = dotBg
            elevation = dp(6).toFloat()
            contentDescription = "Expand Game HUD"
        }
        val dotCenterIcon = ImageView(this).apply {
            setImageResource(R.drawable.ic_shield_notification)
            setColorFilter(COLOR_CYAN)
            val iconSize = dp(20)
            layoutParams = FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER)
        }
        val statusDotBg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(COLOR_SLATE_MUTED)
            setStroke(dp(1), COLOR_DOT_STATUS_STROKE)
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
            setColor(COLOR_PILL_BG)
            setStroke(dp(1.2f), COLOR_PILL_STROKE_IDLE)
        }
        val pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = pillBg
            elevation = dp(8).toFloat()
            setPadding(dp(7), dp(4), dp(4), dp(4))
            visibility = View.GONE
        }

        val strip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val fpsText = createMetricTextView("--Hz", COLOR_EMERALD)
        val tempText = createMetricTextView("--°C", COLOR_CYAN)
        val ramText = createMetricTextView("RAM --", COLOR_VIOLET)
        val pingText = createMetricTextView("--", COLOR_EMERALD)
        val batteryText = createMetricTextView("--%", COLOR_EMERALD)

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
            setColor(COLOR_COLLAPSE_BG)
            setStroke(dp(1), COLOR_COLLAPSE_STROKE)
        }
        val btnCollapse = TextView(this).apply {
            text = "●"
            setTextColor(COLOR_COLLAPSE_TEXT)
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
        resetDiffCaches()

        runCatching {
            wm.addView(container, params)
            setExpanded(false)
            container.post { snapToNearestEdge(animate = false) }
        }.onFailure { err ->
            Log.w(TAG, "Unable to attach Game HUD overlay", err)
            stopHudAndSelf()
        }
    }

    private fun resetDiffCaches() {
        lastShownNetActive = null
        lastShownDotPingColor = 0
        lastShownHz = Int.MIN_VALUE
        lastShownHzColor = 0
        lastShownTempTenths = Int.MIN_VALUE
        lastShownTempSourceCode = Int.MIN_VALUE
        lastShownTempColor = 0
        lastShownRamPct = Int.MIN_VALUE
        lastShownRamUsedTenths = Int.MIN_VALUE
        lastShownRamTotalTenths = Int.MIN_VALUE
        lastShownRamValid = null
        lastShownRamColor = 0
        lastShownPingMs = Int.MIN_VALUE
        lastShownPingColor = 0
        lastShownBatPct = Int.MIN_VALUE
        lastShownCharging = null
        lastShownIsVi = null
        lastShownBatColor = 0
    }

    private fun createMetricTextView(initialText: String, colorInt: Int): TextView {
        return TextView(this).apply {
            text = initialText
            setTextColor(colorInt)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            maxLines = 1
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
            includeFontPadding = false
        }
    }

    private fun createMetricDivider(): View {
        return View(this).apply {
            setBackgroundColor(COLOR_DIVIDER)
            layoutParams = LinearLayout.LayoutParams(dp(1), dp(10)).apply {
                marginStart = dp(3)
                marginEnd = dp(3)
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
        if (expand) {
            cachedRefreshHz = resolveDisplayMaxRefreshHz()
        }
        syncPollingForExpandedState()
        updateDotAccentOnly()
        if (expand) {
            updateExpandedHudLabels()
            rootContainer?.post { clampWindowInsideScreen() }
        }
    }

    private fun syncPollingForExpandedState() {
        val controller = (application as? AegisApplication)?.gameBoosterSystemController
        if (isExpanded && isRunning) {
            controller?.registerBatteryReceiver()
            startMetricsLoop()
        } else {
            // Stop ALL polling and battery broadcast listener while collapsed
            stopMetricsPolling()
            controller?.unregisterBatteryReceiver()
        }
    }

    private fun observeDotFirewallState() {
        if (dotStateJob?.isActive == true) return
        val app = application as? AegisApplication ?: return
        dotStateJob = serviceScope.launch {
            var prevActive: Boolean? = null
            app.vpnStateHolder.state.collect { state ->
                val active = GameNetworkVpnService.isRunning || state.isGameNetworkFirewallActive
                if (active != prevActive) {
                    prevActive = active
                    updateDotAccentOnly()
                }
            }
        }
    }

    private fun stopMetricsPolling() {
        metricsJob?.cancel()
        metricsJob = null
        networkSignalJob?.cancel()
        networkSignalJob = null
    }

    private fun startMetricsLoop() {
        if (!isExpanded || !isRunning) return
        stopMetricsPolling()
        val app = application as? AegisApplication

        if (app != null) {
            networkSignalJob = serviceScope.launch {
                app.networkChangeSignal.collectLatest {
                    if (!isExpanded || !isRunning) return@collectLatest
                    val ms = withContext(Dispatchers.IO) {
                        runCatching { app.networkAuditEngine.measureRealNetworkLatencyMs(timeoutMs = 1500) }
                            .getOrDefault(-1)
                    }
                    currentPingMs = if (ms > 0) ms else -1
                    if (isExpanded && isRunning) {
                        updateExpandedHudLabels()
                    }
                }
            }
        }

        metricsJob = serviceScope.launch {
            var tick = 0
            while (isActive && isRunning && isExpanded) {
                // Measure real TCP 1.1.1.1:53 ping immediately on expand and every 2nd tick (~3.6s)
                if (tick % 2 == 0 && app != null) {
                    val ms = withContext(Dispatchers.IO) {
                        runCatching {
                            app.networkAuditEngine.measureRealNetworkLatencyMs(timeoutMs = 1500)
                        }.getOrDefault(-1)
                    }
                    currentPingMs = if (ms > 0) ms else -1
                }
                if (isActive && isRunning && isExpanded) {
                    cachedRefreshHz = resolveDisplayMaxRefreshHz()
                    updateExpandedHudLabels()
                }
                tick++
                delay(METRICS_POLL_INTERVAL_MS)
            }
        }
    }

    private fun updateDotAccentOnly() {
        val app = application as? AegisApplication ?: return
        val netActive = GameNetworkVpnService.isRunning || app.vpnStateHolder.state.value.isGameNetworkFirewallActive
        if (lastShownNetActive != netActive) {
            lastShownNetActive = netActive
            dotBackground?.setStroke(
                dp(1.5f),
                if (netActive) COLOR_DOT_STROKE_ACTIVE else COLOR_DOT_STROKE_IDLE
            )
            dotIcon?.setColorFilter(if (netActive) COLOR_EMERALD else COLOR_CYAN)
            pillBackground?.setStroke(
                dp(1.2f),
                if (netActive) COLOR_PILL_STROKE_ACTIVE else COLOR_PILL_STROKE_IDLE
            )
        }
        val dotColor = if (netActive) COLOR_EMERALD else COLOR_SLATE_MUTED
        if (lastShownDotPingColor != dotColor) {
            lastShownDotPingColor = dotColor
            (dotStatusIndicator?.background as? GradientDrawable)?.setColor(dotColor)
        }
    }

    private fun updateExpandedHudLabels() {
        if (!isExpanded) return
        val app = application as? AegisApplication ?: return
        app.gameBoosterSystemController.readFastHudMetrics(fastHudMetrics)
        updateDotAccentOnly()

        val pingColor = when {
            currentPingMs <= 0 -> COLOR_CRIMSON
            currentPingMs < 80 -> COLOR_EMERALD
            currentPingMs < 150 -> COLOR_AMBER
            else -> COLOR_CRIMSON
        }
        if (lastShownDotPingColor != pingColor) {
            lastShownDotPingColor = pingColor
            (dotStatusIndicator?.background as? GradientDrawable)?.setColor(pingColor)
        }

        // 1. Display Refresh Rate (Hz) - honest OS display.refreshRate (non-root Android cannot read foreground game FPS)
        val hz = cachedRefreshHz
        val hzColor = when {
            hz <= 0 -> COLOR_MUTED_LIGHT
            hz >= 90 -> COLOR_EMERALD
            hz >= 50 -> COLOR_CYAN_BRIGHT
            else -> COLOR_AMBER
        }
        if (hz != lastShownHz) {
            lastShownHz = hz
            if (hz > 0) {
                labelSb.clear()
                labelSb.append(hz).append("Hz")
                fpsValueText?.text = labelSb
            } else {
                fpsValueText?.text = "--"
            }
        }
        if (hzColor != lastShownHzColor) {
            lastShownHzColor = hzColor
            fpsValueText?.setTextColor(hzColor)
        }

        // 2. Temperature (°C) + explicit source tag (thermal_zone 15..95°C or Battery EXTRA_TEMPERATURE / 10.0f)
        val tempTenths = fastHudMetrics.batteryTempTenths
        val tempSourceCode = fastHudMetrics.tempSourceCode
        val tempColor = when {
            tempTenths <= 0 -> COLOR_MUTED_LIGHT
            tempTenths < 380 -> COLOR_CYAN_BRIGHT
            tempTenths < 425 -> COLOR_AMBER
            else -> COLOR_CRIMSON
        }
        if (tempTenths != lastShownTempTenths || tempSourceCode != lastShownTempSourceCode) {
            lastShownTempTenths = tempTenths
            lastShownTempSourceCode = tempSourceCode
            if (tempTenths > 0) {
                labelSb.clear()
                labelSb.append(tempTenths / 10).append('.').append(tempTenths % 10).append("°C")
                when (tempSourceCode) {
                    TelemetryMetricsHelper.TEMP_SOURCE_THERMAL_ZONE -> labelSb.append("(TZ)")
                    TelemetryMetricsHelper.TEMP_SOURCE_BATTERY -> labelSb.append("(Pin)")
                }
                tempValueText?.text = labelSb
            } else {
                tempValueText?.text = "--°C"
            }
        }
        if (tempColor != lastShownTempColor) {
            lastShownTempColor = tempColor
            tempValueText?.setTextColor(tempColor)
        }

        // 3. RAM (used / total GB + % used from fresh ActivityManager.getMemoryInfo)
        val ramValid = fastHudMetrics.ramValid
        val ramPct = fastHudMetrics.ramUsagePercent
        val ramUsedTenths = fastHudMetrics.ramUsedTenthsGb
        val ramTotalTenths = fastHudMetrics.ramTotalTenthsGb
        val ramColor = when {
            !ramValid -> COLOR_MUTED_LIGHT
            ramPct < 75 -> COLOR_VIOLET
            ramPct < 88 -> COLOR_AMBER
            else -> COLOR_CRIMSON
        }
        if (ramValid != lastShownRamValid ||
            ramPct != lastShownRamPct ||
            ramUsedTenths != lastShownRamUsedTenths ||
            ramTotalTenths != lastShownRamTotalTenths
        ) {
            lastShownRamValid = ramValid
            lastShownRamPct = ramPct
            lastShownRamUsedTenths = ramUsedTenths
            lastShownRamTotalTenths = ramTotalTenths
            if (ramValid && ramTotalTenths > 0) {
                labelSb.clear()
                labelSb.append("RAM ")
                    .append(ramUsedTenths / 10).append('.').append(ramUsedTenths % 10)
                    .append('/')
                    .append(ramTotalTenths / 10).append('.').append(ramTotalTenths % 10)
                    .append("G ")
                    .append(ramPct).append('%')
                ramValueText?.text = labelSb
            } else {
                ramValueText?.text = "RAM --"
            }
        }
        if (ramColor != lastShownRamColor) {
            lastShownRamColor = ramColor
            ramValueText?.setTextColor(ramColor)
        }

        // 4. Ping (ms via TCP Socket.connect to 1.1.1.1:53 / 8.8.8.8:53 with 1500ms timeout; '--' when offline)
        val pingMs = currentPingMs
        if (pingMs != lastShownPingMs) {
            lastShownPingMs = pingMs
            if (pingMs > 0) {
                labelSb.clear()
                labelSb.append(pingMs).append("ms")
                pingValueText?.text = labelSb
            } else {
                pingValueText?.text = "--"
            }
        }
        if (pingColor != lastShownPingColor) {
            lastShownPingColor = pingColor
            pingValueText?.setTextColor(pingColor)
        }

        // 5. Battery (%)
        val isVi = app.currentLanguageSnapshot() == AppLanguage.VI
        val batPct = fastHudMetrics.batteryLevel
        val charging = fastHudMetrics.isCharging
        val batColor = when {
            batPct <= 15 -> COLOR_CRIMSON
            batPct <= 30 -> COLOR_AMBER
            else -> COLOR_EMERALD
        }
        if (batPct != lastShownBatPct || charging != lastShownCharging || isVi != lastShownIsVi) {
            lastShownBatPct = batPct
            lastShownCharging = charging
            lastShownIsVi = isVi
            labelSb.clear()
            when {
                charging -> labelSb.append('⚡')
                isVi -> labelSb.append("Pin ")
                else -> labelSb.append("Bat ")
            }
            labelSb.append(batPct).append('%')
            batteryValueText?.text = labelSb
        }
        if (batColor != lastShownBatColor) {
            lastShownBatColor = batColor
            batteryValueText?.setTextColor(batColor)
        }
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
        stopMetricsPolling()
        dotStateJob?.cancel()
        dotStateJob = null
        detachAndClearOverlayViews()
        (application as? AegisApplication)?.gameBoosterSystemController?.unregisterBatteryReceiver()
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    override fun onDestroy() {
        isRunning = false
        stopMetricsPolling()
        dotStateJob?.cancel()
        dotStateJob = null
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
        private const val METRICS_POLL_INTERVAL_MS = 1800L
        const val ACTION_START = "com.example.game.ACTION_HUD_START"
        const val ACTION_STOP = "com.example.game.ACTION_HUD_STOP"

        // Pre-parsed ARGB constants (avoids Color.parseColor string parsing inside update ticks)
        private const val COLOR_DOT_BG = 0xEB080E1A.toInt()
        private const val COLOR_DOT_STATUS_STROKE = 0xFF080E1A.toInt()
        private const val COLOR_DOT_STROKE_IDLE = 0xCC38BDF8.toInt()
        private const val COLOR_DOT_STROKE_ACTIVE = 0xCC34D399.toInt()
        private const val COLOR_PILL_BG = 0xE8070C17.toInt()
        private const val COLOR_PILL_STROKE_IDLE = 0x9938BDF8.toInt()
        private const val COLOR_PILL_STROKE_ACTIVE = 0xB334D399.toInt()
        private const val COLOR_CYAN = 0xFF38BDF8.toInt()
        private const val COLOR_CYAN_BRIGHT = 0xFF22D3EE.toInt()
        private const val COLOR_EMERALD = 0xFF34D399.toInt()
        private const val COLOR_VIOLET = 0xFFA78BFA.toInt()
        private const val COLOR_AMBER = 0xFFFBBF24.toInt()
        private const val COLOR_CRIMSON = 0xFFFF4D6D.toInt()
        private const val COLOR_SLATE_MUTED = 0xFF94A3B8.toInt()
        private const val COLOR_MUTED_LIGHT = 0xFFCBD5E1.toInt()
        private const val COLOR_DIVIDER = 0x4D64748B
        private const val COLOR_COLLAPSE_BG = 0xFF24324A.toInt()
        private const val COLOR_COLLAPSE_STROKE = 0xFF64748B.toInt()
        private const val COLOR_COLLAPSE_TEXT = 0xFFE2E8F0.toInt()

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
