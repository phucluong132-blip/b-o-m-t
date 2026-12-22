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
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.TrafficStats
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.text.TextUtils
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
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
import kotlin.math.roundToInt

/**
 * Ultra-compact horizontal pill floating Game HUD overlay via WindowManager (TYPE_APPLICATION_OVERLAY).
 *
 * Anti-Cheat safe: uses only standard Android WindowManager overlay views without AccessibilityService,
 * process injection, or game touch hooking.
 * - Collapsed mode: small circular edge-snapped floating dot (no ping/TrafficStats polling).
 * - Expanded mode: slim single-line horizontal pill (<= 32dp height, <= 92% width) showing live
 *   FPS/Hz, Temp, RAM, Ping, Up/Down Speed, and Battery %; tap anywhere to collapse.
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
    private var pillIcon: ImageView? = null
    private var metricsStrip: LinearLayout? = null
    private var fpsValueText: TextView? = null
    private var tempValueText: TextView? = null
    private var ramValueText: TextView? = null
    private var pingValueText: TextView? = null
    private var speedValueText: TextView? = null
    private var batteryValueText: TextView? = null
    private var modeChipText: TextView? = null
    @Volatile
    private var activeLowBandwidthMode: Boolean = false
    @Volatile
    private var activeProfileModeName: String = "BALANCED"

    private var layoutParams: WindowManager.LayoutParams? = null
    private var snapAnimator: ValueAnimator? = null
    private var isExpanded = false

    @Volatile
    private var currentPingMs: Int = -1
    @Volatile
    private var isPositionLocked: Boolean = false
    @Volatile
    private var isAutoFadeEnabled: Boolean = true
    @Volatile
    private var thermalAlertThresholdC: Int = 42
    @Volatile
    private var isGameTurboCompatMode: Boolean = false
    private var powerManager: PowerManager? = null

    private var cachedRefreshHz: Int = -1
    private var metricsJob: Job? = null
    private var collapsedMonitorJob: Job? = null
    private var networkSignalJob: Job? = null
    private var dotStateJob: Job? = null
    private var prefsObserverJob: Job? = null
    private var fadeOutJob: Job? = null

    // TrafficStats Rx/Tx sampling state (active ONLY when expanded)
    private var prevRxBytes: Long = -1L
    private var prevTxBytes: Long = -1L
    private var prevTrafficElapsedMs: Long = 0L
    private var currentRxBps: Long = 0L
    private var currentTxBps: Long = 0L

    // Preallocated buffers & diff caches to avoid heap/String allocations per HUD tick
    private val fastHudMetrics = GameBoosterSystemController.FastHudMetrics()
    private val alertTracker = HudAlertTracker()
    private val labelSb = StringBuilder(20)
    private var lastShownNetActive: Boolean? = null
    private var lastShownDotPingColor: Int = 0
    private var lastShownHz: Int = Int.MIN_VALUE
    private var lastShownHzColor: Int = 0
    private var lastShownTempTenths: Int = Int.MIN_VALUE
    private var lastShownTempColor: Int = 0
    private var lastShownRamPct: Int = Int.MIN_VALUE
    private var lastShownRamUsedTenths: Int = Int.MIN_VALUE
    private var lastShownRamValid: Boolean? = null
    private var lastShownRamColor: Int = 0
    private var lastShownPingMs: Int = Int.MIN_VALUE
    private var lastShownPingColor: Int = 0
    private var lastShownRxBucket: Int = Int.MIN_VALUE
    private var lastShownTxBucket: Int = Int.MIN_VALUE
    private var lastShownBatPct: Int = Int.MIN_VALUE
    private var lastShownCharging: Boolean? = null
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
        alertTracker.reset()
        GameHudQuickSettingsTileService.requestRefresh(this)

        if (rootContainer == null) {
            attachOverlayWindow()
        } else {
            syncPollingForExpandedState()
        }
        observeDotFirewallState()
        observeHudPreferences()
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        cachedRefreshHz = resolveDisplayMaxRefreshHz()
        val fixedTextPx = hudTextSizePx()
        fpsValueText?.setTextSize(TypedValue.COMPLEX_UNIT_PX, fixedTextPx)
        tempValueText?.setTextSize(TypedValue.COMPLEX_UNIT_PX, fixedTextPx)
        ramValueText?.setTextSize(TypedValue.COMPLEX_UNIT_PX, fixedTextPx)
        pingValueText?.setTextSize(TypedValue.COMPLEX_UNIT_PX, fixedTextPx)
        speedValueText?.setTextSize(TypedValue.COMPLEX_UNIT_PX, fixedTextPx)
        batteryValueText?.setTextSize(TypedValue.COMPLEX_UNIT_PX, fixedTextPx)
        rootContainer?.post {
            if (!isRunning) return@post
            if (isExpanded) {
                expandedPillContainer?.requestLayout()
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
                    "LDP Game HUD",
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
                .setContentTitle(if (isVi) "LDP Game HUD đang bật" else "LDP Game HUD Active")
                .setContentText(
                    if (isVi) "Chạm chấm tròn nổi để mở thanh thông số Hz • °C • RAM • Ping • Tốc độ • Pin"
                    else "Tap floating dot to open Hz • Temp • RAM • Ping • Speed • Battery pill"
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
            // Offset away from Xiaomi/HyperOS Game Turbo sidebar edge when compat mode is ON
            x = if (isGameTurboCompatMode) dp(28) else dp(6)
            y = if (isGameTurboCompatMode) dp(190) else dp(120)
        }
        layoutParams = params

        val container = FrameLayout(this)

        // 1. Collapsed Circular Floating Dot (docked smoothly to screen edge)
        val dotSize = dp(COLLAPSED_DOT_SIZE_DP)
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
            val iconSize = dp(18)
            layoutParams = FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER)
        }
        val statusDotBg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(COLOR_SLATE_MUTED)
            setStroke(dp(1), COLOR_DOT_STATUS_STROKE)
        }
        val statusDot = View(this).apply {
            val s = dp(8)
            layoutParams = FrameLayout.LayoutParams(s, s, Gravity.TOP or Gravity.END).apply {
                topMargin = dp(4)
                marginEnd = dp(4)
            }
            background = statusDotBg
        }
        dotView.addView(dotCenterIcon)
        dotView.addView(statusDot)

        // 2. Expanded Slim Horizontal Pill Bar (max 32dp height, <= 92% screen width, tap anywhere to collapse)
        val pillBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(999).toFloat()
            setColor(COLOR_PILL_BG)
            setStroke(dp(1f), COLOR_PILL_STROKE_IDLE)
        }
        val pill = object : LinearLayout(this) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val maxWidthPx = (resources.displayMetrics.widthPixels * MAX_PILL_WIDTH_RATIO)
                    .roundToInt()
                    .coerceAtLeast(1)
                val maxHeightPx = dp(PILL_MAX_HEIGHT_DP)
                val boundedWidthSpec = when (MeasureSpec.getMode(widthMeasureSpec)) {
                    MeasureSpec.UNSPECIFIED -> MeasureSpec.makeMeasureSpec(maxWidthPx, MeasureSpec.AT_MOST)
                    else -> MeasureSpec.makeMeasureSpec(
                        MeasureSpec.getSize(widthMeasureSpec).coerceAtMost(maxWidthPx),
                        MeasureSpec.getMode(widthMeasureSpec)
                    )
                }
                val boundedHeightSpec = when (MeasureSpec.getMode(heightMeasureSpec)) {
                    MeasureSpec.UNSPECIFIED -> MeasureSpec.makeMeasureSpec(maxHeightPx, MeasureSpec.AT_MOST)
                    else -> MeasureSpec.makeMeasureSpec(
                        MeasureSpec.getSize(heightMeasureSpec).coerceAtMost(maxHeightPx),
                        MeasureSpec.getMode(heightMeasureSpec)
                    )
                }
                super.onMeasure(boundedWidthSpec, boundedHeightSpec)
            }
        }.apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = pillBg
            elevation = dp(6).toFloat()
            setPadding(dp(PILL_PAD_H_DP), dp(PILL_PAD_V_DP), dp(PILL_PAD_H_DP), dp(PILL_PAD_V_DP))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                dp(PILL_TARGET_HEIGHT_DP)
            )
            contentDescription = "Game HUD Bar - Tap to collapse"
            visibility = View.GONE
        }

        val shieldIconView = ImageView(this).apply {
            setImageResource(R.drawable.ic_shield_notification)
            setColorFilter(COLOR_CYAN)
            val iconSize = dp(PILL_ICON_SIZE_DP)
            layoutParams = LinearLayout.LayoutParams(iconSize, iconSize).apply {
                marginEnd = dp(METRIC_GAP_DP)
            }
        }

        val strip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val fpsText = createMetricTextView("--Hz", COLOR_EMERALD)
        val tempText = createMetricTextView("--°C", COLOR_CYAN)
        val ramText = createMetricTextView("--G", COLOR_VIOLET)
        val pingText = createMetricTextView("--", COLOR_EMERALD)
        val speedText = createMetricTextView("↓0K↑0K", COLOR_CYAN_BRIGHT)
        val batteryText = createMetricTextView("--%", COLOR_EMERALD)
        val modeChip = createMetricTextView("BAL", COLOR_EMERALD).apply {
            val chipBg = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(6).toFloat()
                setColor(0x3334D399)
                setStroke(dp(0.75f), 0x8834D399.toInt())
            }
            background = chipBg
            setPadding(dp(5), dp(1), dp(5), dp(1))
            contentDescription = "Toggle game network mode"
            isClickable = true
            isFocusable = true
            setOnClickListener {
                cycleQuickGameNetworkMode()
            }
        }

        strip.addView(fpsText)
        strip.addView(createMetricDivider())
        strip.addView(tempText)
        strip.addView(createMetricDivider())
        strip.addView(ramText)
        strip.addView(createMetricDivider())
        strip.addView(pingText)
        strip.addView(createMetricDivider())
        strip.addView(speedText)
        strip.addView(createMetricDivider())
        strip.addView(batteryText)
        strip.addView(createMetricDivider())
        strip.addView(modeChip)

        pill.addView(shieldIconView)
        pill.addView(
            strip,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        container.addView(dotView)
        container.addView(pill)

        // Tap dot once to expand; drag (> touchSlop) to move & edge-snap unless position-locked
        attachDragTouchListener(
            target = dotView,
            onTap = { setExpanded(true) },
            onDragEnd = { snapToNearestEdge(animate = true) }
        )

        // Tap ANYWHERE on expanded pill to collapse immediately; drag (> touchSlop) unless position-locked
        attachDragTouchListener(
            target = pill,
            onTap = {
                val centerBeforeCollapse = (layoutParams?.x ?: 0) +
                    (pill.width.takeIf { it > 0 } ?: container.width) / 2
                setExpanded(false)
                container.post {
                    snapToNearestEdge(animate = true, referenceCenterX = centerBeforeCollapse)
                }
            },
            onDragEnd = { clampWindowInsideScreen() }
        )

        rootContainer = container
        minimizedDotContainer = dotView
        dotBackground = dotBg
        dotIcon = dotCenterIcon
        dotStatusIndicator = statusDot
        expandedPillContainer = pill
        pillBackground = pillBg
        pillIcon = shieldIconView
        metricsStrip = strip
        fpsValueText = fpsText
        tempValueText = tempText
        ramValueText = ramText
        pingValueText = pingText
        speedValueText = speedText
        batteryValueText = batteryText
        modeChipText = modeChip
        updateModeChipLabel()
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
        lastShownTempColor = 0
        lastShownRamPct = Int.MIN_VALUE
        lastShownRamUsedTenths = Int.MIN_VALUE
        lastShownRamValid = null
        lastShownRamColor = 0
        lastShownPingMs = Int.MIN_VALUE
        lastShownPingColor = 0
        lastShownRxBucket = Int.MIN_VALUE
        lastShownTxBucket = Int.MIN_VALUE
        lastShownBatPct = Int.MIN_VALUE
        lastShownCharging = null
        lastShownBatColor = 0
    }

    private fun hudTextSizePx(): Float {
        val dm = resources.displayMetrics
        val clampedFontScale = resources.configuration.fontScale.coerceIn(0.9f, 1.0f)
        return HUD_TEXT_SIZE_SP * dm.density * clampedFontScale
    }

    private fun createMetricTextView(initialText: String, colorInt: Int): TextView {
        return TextView(this).apply {
            text = initialText
            setTextColor(colorInt)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, hudTextSizePx())
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            maxLines = 1
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
            includeFontPadding = false
        }
    }

    private fun createMetricDivider(): View {
        val sideGap = dp(METRIC_DIVIDER_MARGIN_DP)
        return View(this).apply {
            setBackgroundColor(COLOR_DIVIDER)
            layoutParams = LinearLayout.LayoutParams(dp(1), dp(10)).apply {
                marginStart = sideGap
                marginEnd = sideGap
            }
        }
    }

    private fun restoreHudOpacityAndScheduleFade(scheduleNext: Boolean = true) {
        fadeOutJob?.cancel()
        fadeOutJob = null
        rootContainer?.animate()?.cancel()
        rootContainer?.alpha = 1.0f
        if (scheduleNext && isAutoFadeEnabled && isRunning) {
            fadeOutJob = serviceScope.launch {
                delay(AUTO_FADE_DELAY_MS)
                if (isActive && isRunning && isAutoFadeEnabled) {
                    rootContainer?.animate()?.alpha(AUTO_FADE_ALPHA)?.setDuration(220L)?.start()
                }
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
        var isDragging = false
        val touchSlopPx = maxOf(ViewConfiguration.get(this).scaledTouchSlop, dp(TOUCH_SLOP_DP))
        val minY = dp(20)

        target.setOnTouchListener { _, event ->
            val wm = windowManager ?: return@setOnTouchListener false
            val container = rootContainer ?: return@setOnTouchListener false
            val params = layoutParams ?: return@setOnTouchListener false
            val dm = resources.displayMetrics
            val viewWidth = container.width.takeIf { it > 0 } ?: dp(COLLAPSED_DOT_SIZE_DP)
            val viewHeight = container.height.takeIf { it > 0 } ?: dp(COLLAPSED_DOT_SIZE_DP)
            val maxX = (dm.widthPixels - viewWidth).coerceAtLeast(0)
            val maxY = (dm.heightPixels - viewHeight - minY).coerceAtLeast(minY)

            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    restoreHudOpacityAndScheduleFade(scheduleNext = false)
                    snapAnimator?.cancel()
                    startX = params.x
                    startY = params.y
                    touchStartX = event.rawX
                    touchStartY = event.rawY
                    isDragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (isPositionLocked) {
                        isDragging = false
                        return@setOnTouchListener true
                    }
                    val rawDx = event.rawX - touchStartX
                    val rawDy = event.rawY - touchStartY
                    if (!isDragging && (rawDx * rawDx + rawDy * rawDy) > touchSlopPx * touchSlopPx) {
                        isDragging = true
                    }
                    if (isDragging) {
                        params.x = (startX + rawDx.roundToInt()).coerceIn(0, maxX)
                        params.y = (startY + rawDy.roundToInt()).coerceIn(minY, maxY)
                        if (container.isAttachedToWindow) {
                            runCatching { wm.updateViewLayout(container, params) }
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!isDragging) {
                        onTap()
                    } else {
                        onDragEnd()
                    }
                    isDragging = false
                    restoreHudOpacityAndScheduleFade(scheduleNext = true)
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    if (isDragging) {
                        onDragEnd()
                    }
                    isDragging = false
                    restoreHudOpacityAndScheduleFade(scheduleNext = true)
                    true
                }
                else -> false
            }
        }
    }

    private fun snapToNearestEdge(animate: Boolean, referenceCenterX: Int? = null) {
        val wm = windowManager ?: return
        val container = rootContainer ?: return
        val params = layoutParams ?: return
        if (!container.isAttachedToWindow) return

        val screenWidth = resources.displayMetrics.widthPixels
        val dotWidth = minimizedDotContainer?.width?.takeIf { it > 0 }
            ?: container.width.takeIf { it > 0 }
            ?: dp(COLLAPSED_DOT_SIZE_DP)
        val centerX = referenceCenterX ?: (params.x + dotWidth / 2)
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
                params.x = (anim.animatedValue as? Int) ?: return@addUpdateListener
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
            prevRxBytes = -1L
            prevTxBytes = -1L
            prevTrafficElapsedMs = 0L
            currentRxBps = 0L
            currentTxBps = 0L
        }
        syncPollingForExpandedState()
        updateDotAccentOnly()
        if (expand) {
            updateExpandedHudLabels()
            rootContainer?.post { clampWindowInsideScreen() }
        }
        restoreHudOpacityAndScheduleFade(scheduleNext = true)
    }

    private fun syncPollingForExpandedState() {
        val controller = (application as? AegisApplication)?.gameBoosterSystemController
        if (isExpanded && isRunning) {
            stopCollapsedMonitor()
            controller?.registerBatteryReceiver("hud_service")
            startMetricsLoop()
        } else if (isRunning) {
            // Stop ALL UI/network/TrafficStats polling while collapsed; run only lightweight 3.5s thermal/low-RAM guard
            stopMetricsPolling()
            controller?.unregisterBatteryReceiver("hud_service")
            startCollapsedMonitor()
        } else {
            stopMetricsPolling()
            stopCollapsedMonitor()
            controller?.unregisterBatteryReceiver("hud_service")
        }
    }

    private fun observeHudPreferences() {
        if (prefsObserverJob?.isActive == true) return
        val app = application as? AegisApplication ?: return
        prefsObserverJob = serviceScope.launch {
            app.repository.preferencesFlow.collect { prefs ->
                isPositionLocked = prefs.hudPositionLocked
                val fadeChanged = isAutoFadeEnabled != prefs.hudAutoFadeEnabled
                isAutoFadeEnabled = prefs.hudAutoFadeEnabled
                thermalAlertThresholdC = prefs.thermalAlertThresholdC
                activeLowBandwidthMode = prefs.gameLowBandwidthMode
                val compatChanged = isGameTurboCompatMode != prefs.gameTurboCompatMode
                isGameTurboCompatMode = prefs.gameTurboCompatMode
                if (compatChanged && !isPositionLocked) {
                    val container = rootContainer
                    val params = layoutParams
                    val wm = windowManager
                    if (container != null && params != null && wm != null && container.isAttachedToWindow) {
                        params.x = if (isGameTurboCompatMode) dp(28) else dp(6)
                        params.y = if (isGameTurboCompatMode) dp(190) else dp(120)
                        runCatching { wm.updateViewLayout(container, params) }
                    }
                }
                if (fadeChanged) {
                    restoreHudOpacityAndScheduleFade(scheduleNext = isAutoFadeEnabled)
                }
                rootContainer?.post { updateModeChipLabel() }
            }
        }
    }

    private fun updateModeChipLabel() {
        val chip = modeChipText ?: return
        val (label, color) = when {
            activeLowBandwidthMode -> "WEAK" to COLOR_AMBER
            activeProfileModeName == "LOW_PING" -> "FAST" to COLOR_EMERALD
            activeProfileModeName == "BATTERY_SAVER" -> "ECO" to COLOR_CYAN_BRIGHT
            else -> "BAL" to COLOR_EMERALD
        }
        chip.text = label
        chip.setTextColor(color)
        (chip.background as? GradientDrawable)?.setStroke(dp(0.75f), color)
    }

    private fun cycleQuickGameNetworkMode() {
        val app = application as? AegisApplication ?: return
        restoreHudOpacityAndScheduleFade(scheduleNext = true)
        val nextLowBw = !activeLowBandwidthMode
        activeLowBandwidthMode = nextLowBw
        activeProfileModeName = if (nextLowBw) "LOW_PING" else "BALANCED"
        updateModeChipLabel()
        serviceScope.launch {
            runCatching { app.preferencesRepository.setGameLowBandwidthMode(nextLowBw) }
            if (GameNetworkVpnService.isRunning) {
                val gamePkg = GameNetworkVpnService.currentGamePackage
                val gameName = app.vpnStateHolder.state.value.boostedGameName.ifBlank { gamePkg }
                if (gamePkg.isNotBlank()) {
                    app.startGameNetworkFirewallLocked(gamePkg, gameName)
                }
            }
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

    private fun stopCollapsedMonitor() {
        collapsedMonitorJob?.cancel()
        collapsedMonitorJob = null
    }

    private fun isDeviceInteractive(): Boolean {
        val pm = powerManager ?: (getSystemService(Context.POWER_SERVICE) as? PowerManager)?.also {
            powerManager = it
        }
        return runCatching { pm?.isInteractive ?: true }.getOrDefault(true)
    }

    private fun startCollapsedMonitor() {
        if (isExpanded || !isRunning) return
        if (collapsedMonitorJob?.isActive == true) return
        val app = application as? AegisApplication ?: return
        collapsedMonitorJob = serviceScope.launch {
            while (isActive && isRunning && !isExpanded) {
                if (!isDeviceInteractive()) {
                    delay(SCREEN_OFF_POLL_INTERVAL_MS)
                    continue
                }
                delay(COLLAPSED_MONITOR_INTERVAL_MS)
                if (!isActive || !isRunning || isExpanded) break
                if (!isDeviceInteractive()) continue
                app.gameBoosterSystemController.readFastHudMetrics(fastHudMetrics)
                evaluateThermalAndRamAlerts(app)
            }
        }
    }

    private fun sampleTrafficStatsSpeed() {
        val nowElapsed = SystemClock.elapsedRealtime()
        val rxNow = runCatching { TrafficStats.getTotalRxBytes() }.getOrDefault(-1L)
        val txNow = runCatching { TrafficStats.getTotalTxBytes() }.getOrDefault(-1L)
        if (rxNow >= 0L && txNow >= 0L && prevRxBytes >= 0L && prevTxBytes >= 0L && prevTrafficElapsedMs > 0L) {
            val elapsedMs = (nowElapsed - prevTrafficElapsedMs).coerceAtLeast(300L)
            val dRx = (rxNow - prevRxBytes).coerceAtLeast(0L)
            val dTx = (txNow - prevTxBytes).coerceAtLeast(0L)
            currentRxBps = (dRx * 1000L) / elapsedMs
            currentTxBps = (dTx * 1000L) / elapsedMs
        } else {
            currentRxBps = 0L
            currentTxBps = 0L
        }
        prevRxBytes = rxNow
        prevTxBytes = txNow
        prevTrafficElapsedMs = nowElapsed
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
                if (!isDeviceInteractive()) {
                    delay(SCREEN_OFF_POLL_INTERVAL_MS)
                    continue
                }
                sampleTrafficStatsSpeed()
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
                    if (app != null) {
                        evaluateThermalAndRamAlerts(app)
                    }
                }
                tick++
                delay(METRICS_POLL_INTERVAL_MS)
            }
        }
    }

    private fun evaluateThermalAndRamAlerts(app: AegisApplication) {
        val tempC = if (fastHudMetrics.batteryTempTenths > 0) {
            fastHudMetrics.batteryTempTenths / 10.0f
        } else {
            0f
        }
        if (tempC > 0f || currentPingMs > 0) {
            app.recordGameSessionTelemetrySample(tempC, currentPingMs)
        }
        val nowMs = SystemClock.elapsedRealtime()
        if (alertTracker.onThermalSample(tempC, thermalAlertThresholdC, nowMs)) {
            postGentleGameAlert(
                notificationId = NOTIFICATION_ID_THERMAL_ALERT,
                isVi = app.currentLanguageSnapshot() == AppLanguage.VI,
                titleVi = "Cảnh báo nhiệt độ (${String.format(java.util.Locale.US, "%.1f°C", tempC)})",
                bodyVi = "Máy vượt ngưỡng ${thermalAlertThresholdC}°C. Hãy giảm đồ họa hoặc nghỉ vài phút để tránh tụt FPS.",
                titleEn = "High Device Temp (${String.format(java.util.Locale.US, "%.1f°C", tempC)})",
                bodyEn = "Device exceeded ${thermalAlertThresholdC}°C. Lower graphics or pause briefly to avoid throttling."
            )
        }
        if (alertTracker.onLowRamSample(fastHudMetrics.ramAvailMb, fastHudMetrics.ramValid, nowMs)) {
            postGentleGameAlert(
                notificationId = NOTIFICATION_ID_LOW_RAM_ALERT,
                isVi = app.currentLanguageSnapshot() == AppLanguage.VI,
                titleVi = "Cảnh báo RAM trống thấp (${fastHudMetrics.ramAvailMb} MB)",
                bodyVi = "RAM trống dưới 450 MB. Hãy đóng app nền hoặc bấm Dọn RAM trong tab Game.",
                titleEn = "Low Free RAM (${fastHudMetrics.ramAvailMb} MB)",
                bodyEn = "Available RAM dropped below 450 MB. Close background apps or clean RAM."
            )
        }
    }

    private fun postGentleGameAlert(
        notificationId: Int,
        isVi: Boolean,
        titleVi: String,
        bodyVi: String,
        titleEn: String,
        bodyEn: String
    ) {
        runCatching {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val ch = NotificationChannel(
                    ALERTS_CHANNEL_ID,
                    if (isVi) "Cảnh báo hiệu năng Game" else "Game Performance Alerts",
                    NotificationManager.IMPORTANCE_DEFAULT
                )
                nm.createNotificationChannel(ch)
            }
            val openAppIntent = PendingIntent.getActivity(
                this,
                notificationId,
                Intent(this, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val notif = NotificationCompat.Builder(this, ALERTS_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_shield_notification)
                .setContentTitle(if (isVi) titleVi else titleEn)
                .setContentText(if (isVi) bodyVi else bodyEn)
                .setStyle(NotificationCompat.BigTextStyle().bigText(if (isVi) bodyVi else bodyEn))
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setOnlyAlertOnce(true)
                .setAutoCancel(true)
                .setContentIntent(openAppIntent)
                .build()
            nm.notify(notificationId, notif)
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
            val iconColor = if (netActive) COLOR_EMERALD else COLOR_CYAN
            dotIcon?.setColorFilter(iconColor)
            pillIcon?.setColorFilter(iconColor)
            pillBackground?.setStroke(
                dp(1f),
                if (netActive) COLOR_PILL_STROKE_ACTIVE else COLOR_PILL_STROKE_IDLE
            )
        }
        val dotColor = if (netActive) COLOR_EMERALD else COLOR_SLATE_MUTED
        if (lastShownDotPingColor != dotColor) {
            lastShownDotPingColor = dotColor
            (dotStatusIndicator?.background as? GradientDrawable)?.setColor(dotColor)
        }
    }

    private fun speedDisplayBucket(bytesPerSec: Long): Int {
        if (bytesPerSec <= 0L) return 0
        if (bytesPerSec < 1024L) return 1
        val kb = (bytesPerSec / 1024L).toInt()
        return if (kb < 1024) {
            1000 + kb
        } else {
            val tenthsMb = ((bytesPerSec * 10L) / (1024L * 1024L)).toInt().coerceAtLeast(10)
            100_000 + tenthsMb
        }
    }

    private fun appendSpeedBucket(sb: StringBuilder, prefix: Char, bucket: Int) {
        sb.append(prefix)
        when {
            bucket <= 0 -> sb.append("0K")
            bucket == 1 -> sb.append("1K")
            bucket < 100_000 -> sb.append(bucket - 1000).append('K')
            else -> {
                val tenthsMb = bucket - 100_000
                sb.append(tenthsMb / 10).append('.').append(tenthsMb % 10).append('M')
            }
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

        // 1. Display Refresh Rate (Hz)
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
                fpsValueText?.text = "--Hz"
            }
        }
        if (hzColor != lastShownHzColor) {
            lastShownHzColor = hzColor
            fpsValueText?.setTextColor(hzColor)
        }

        // 2. Temperature (°C)
        val tempTenths = fastHudMetrics.batteryTempTenths
        val tempColor = when {
            tempTenths <= 0 -> COLOR_MUTED_LIGHT
            tempTenths < 380 -> COLOR_CYAN_BRIGHT
            tempTenths < thermalAlertThresholdC * 10 -> COLOR_AMBER
            else -> COLOR_CRIMSON
        }
        if (tempTenths != lastShownTempTenths) {
            lastShownTempTenths = tempTenths
            if (tempTenths > 0) {
                labelSb.clear()
                labelSb.append(tempTenths / 10).append('.').append(tempTenths % 10).append("°C")
                tempValueText?.text = labelSb
            } else {
                tempValueText?.text = "--°C"
            }
        }
        if (tempColor != lastShownTempColor) {
            lastShownTempColor = tempColor
            tempValueText?.setTextColor(tempColor)
        }

        // 3. RAM used (GB) - highlights crimson when free RAM < 450MB or usage >= 88%
        val ramValid = fastHudMetrics.ramValid
        val ramPct = fastHudMetrics.ramUsagePercent
        val ramUsedTenths = fastHudMetrics.ramUsedTenthsGb
        val lowFreeRam = ramValid && fastHudMetrics.ramAvailMb in 1L..449L
        val ramColor = when {
            !ramValid -> COLOR_MUTED_LIGHT
            lowFreeRam || ramPct >= 88 -> COLOR_CRIMSON
            ramPct >= 75 -> COLOR_AMBER
            else -> COLOR_VIOLET
        }
        if (ramValid != lastShownRamValid ||
            ramPct != lastShownRamPct ||
            ramUsedTenths != lastShownRamUsedTenths
        ) {
            lastShownRamValid = ramValid
            lastShownRamPct = ramPct
            lastShownRamUsedTenths = ramUsedTenths
            if (ramValid && ramUsedTenths >= 0) {
                labelSb.clear()
                labelSb.append(ramUsedTenths / 10).append('.').append(ramUsedTenths % 10).append('G')
                ramValueText?.text = labelSb
            } else {
                ramValueText?.text = "--G"
            }
        }
        if (ramColor != lastShownRamColor) {
            lastShownRamColor = ramColor
            ramValueText?.setTextColor(ramColor)
        }

        // 4. Ping (ms via TCP Socket.connect to 1.1.1.1:53 / 8.8.8.8:53; '--' when offline)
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

        // 5. Real Up/Down Speed (TrafficStats, only sampled while HUD is expanded)
        val rxBucket = speedDisplayBucket(currentRxBps)
        val txBucket = speedDisplayBucket(currentTxBps)
        if (rxBucket != lastShownRxBucket || txBucket != lastShownTxBucket) {
            lastShownRxBucket = rxBucket
            lastShownTxBucket = txBucket
            labelSb.clear()
            appendSpeedBucket(labelSb, '↓', rxBucket)
            appendSpeedBucket(labelSb, '↑', txBucket)
            speedValueText?.text = labelSb
        }

        // 6. Battery (%)
        val batPct = fastHudMetrics.batteryLevel
        val charging = fastHudMetrics.isCharging
        val batColor = when {
            batPct <= 15 -> COLOR_CRIMSON
            batPct <= 30 -> COLOR_AMBER
            else -> COLOR_EMERALD
        }
        if (batPct != lastShownBatPct || charging != lastShownCharging) {
            lastShownBatPct = batPct
            lastShownCharging = charging
            labelSb.clear()
            if (charging) {
                labelSb.append('⚡')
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
        fadeOutJob?.cancel()
        fadeOutJob = null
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
        pillIcon = null
        metricsStrip = null
        fpsValueText = null
        tempValueText = null
        ramValueText = null
        pingValueText = null
        speedValueText = null
        batteryValueText = null
        modeChipText = null
        layoutParams = null
        windowManager = null
    }

    private fun stopHudAndSelf() {
        isRunning = false
        stopMetricsPolling()
        stopCollapsedMonitor()
        dotStateJob?.cancel()
        dotStateJob = null
        prefsObserverJob?.cancel()
        prefsObserverJob = null
        detachAndClearOverlayViews()
        (application as? AegisApplication)?.gameBoosterSystemController?.unregisterBatteryReceiver("hud_service")
        GameHudQuickSettingsTileService.requestRefresh(this)
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    override fun onDestroy() {
        isRunning = false
        stopMetricsPolling()
        stopCollapsedMonitor()
        dotStateJob?.cancel()
        dotStateJob = null
        prefsObserverJob?.cancel()
        prefsObserverJob = null
        detachAndClearOverlayViews()
        (application as? AegisApplication)?.gameBoosterSystemController?.unregisterBatteryReceiver("hud_service")
        GameHudQuickSettingsTileService.requestRefresh(this)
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
        private const val ALERTS_CHANNEL_ID = "velo_game_alerts"
        private const val NOTIFICATION_ID = 1012
        private const val NOTIFICATION_ID_THERMAL_ALERT = 1014
        private const val NOTIFICATION_ID_LOW_RAM_ALERT = 1015
        private const val METRICS_POLL_INTERVAL_MS = 1800L
        private const val COLLAPSED_MONITOR_INTERVAL_MS = 3500L
        private const val SCREEN_OFF_POLL_INTERVAL_MS = 10_000L
        private const val AUTO_FADE_DELAY_MS = 3000L
        private const val AUTO_FADE_ALPHA = 0.45f
        private const val COLLAPSED_DOT_SIZE_DP = 40
        private const val PILL_TARGET_HEIGHT_DP = 30
        private const val PILL_MAX_HEIGHT_DP = 32
        private const val PILL_PAD_H_DP = 7
        private const val PILL_PAD_V_DP = 4
        private const val PILL_ICON_SIZE_DP = 11
        private const val METRIC_GAP_DP = 4
        private const val METRIC_DIVIDER_MARGIN_DP = 2
        private const val TOUCH_SLOP_DP = 8
        private const val HUD_TEXT_SIZE_SP = 9.5f
        private const val MAX_PILL_WIDTH_RATIO = 0.92f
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

