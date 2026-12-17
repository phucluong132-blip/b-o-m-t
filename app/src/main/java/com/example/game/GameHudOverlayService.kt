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
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import android.util.TypedValue
import android.view.Choreographer
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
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
 * Compact, high-contrast floating Game HUD overlay displayed via WindowManager (TYPE_APPLICATION_OVERLAY).
 *
 * Anti-Cheat safe: uses only standard Android WindowManager overlay views without AccessibilityService,
 * process injection, or game touch hooking. Supports collapsing to a small edge-snapped floating dot
 * with smooth drag-and-drop and auto-snap to screen edges.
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

    private var expandedCard: LinearLayout? = null
    private var headerDragArea: LinearLayout? = null
    private var titleNetBadge: TextView? = null
    private var fpsPingMetricsText: TextView? = null
    private var ramBatteryText: TextView? = null
    private var dndButton: TextView? = null
    private var ramButton: TextView? = null
    private var netButton: TextView? = null
    private var stopBoostButton: TextView? = null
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

    @Suppress("DEPRECATION")
    private fun resolveDisplayMaxRefreshHz(): Int {
        val rate = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                (getSystemService(Context.WINDOW_SERVICE) as? WindowManager)
                    ?.currentWindowMetrics
                    ?.let { display?.refreshRate }
                    ?: windowManager?.defaultDisplay?.refreshRate
            } else {
                windowManager?.defaultDisplay?.refreshRate
            }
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
                    if (isVi) "Chạm chấm tròn nổi ở cạnh màn hình để mở rộng bảng thông số"
                    else "Tap the floating edge dot to expand telemetry & quick controls"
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
            x = dp(4)
            y = dp(180)
        }
        layoutParams = params

        val container = FrameLayout(this)

        // 1. Collapsed Circular Floating Dot (docked cleanly on screen edge)
        val dotSize = dp(44)
        val dotBg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#EB09101D"))
            setStroke(dp(1.5f), Color.parseColor("#CC38BDF8"))
        }
        val dotView = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(dotSize, dotSize)
            background = dotBg
            elevation = dp(6).toFloat()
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
            setStroke(dp(1), Color.parseColor("#09101D"))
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

        // 2. Expanded High-Contrast Compact HUD Card
        val cardBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(14).toFloat()
            setColor(Color.parseColor("#EB09101D"))
            setStroke(dp(1.2f), Color.parseColor("#AA38BDF8"))
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg
            setPadding(dp(11), dp(9), dp(11), dp(10))
            elevation = dp(8).toFloat()
            visibility = View.GONE
        }

        val app = application as? AegisApplication
        val isVi = app?.currentLanguageSnapshot() == AppLanguage.VI

        // Header Row (Draggable + Minimize-to-dot + Close)
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(6))
        }
        val titleText = TextView(this).apply {
            text = "VELO HUD"
            setTextColor(Color.parseColor("#38BDF8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.06f
        }
        val netStatusBadge = TextView(this).apply {
            text = if (isVi) " • Đang đo" else " • Live"
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnMinimize = createHeaderIconButton("─", "#E2E8F0", "#223047", "#64748B") {
            setExpanded(false)
            container.post { snapToNearestEdge(animate = true) }
        }
        val btnClose = createHeaderIconButton("✕", "#FCA5A5", "#2B1924", "#EF4444") {
            stopHudAndSelf()
        }
        headerRow.addView(titleText)
        headerRow.addView(netStatusBadge)
        headerRow.addView(btnMinimize, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            marginEnd = dp(5)
        })
        headerRow.addView(btnClose)

        // High-contrast Telemetry Panel inside Card
        val metricsBoxBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(10).toFloat()
            setColor(Color.parseColor("#CC111C2F"))
            setStroke(dp(1), Color.parseColor("#334155"))
        }
        val metricsBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = metricsBoxBg
            setPadding(dp(10), dp(7), dp(10), dp(7))
        }
        val metricsView = TextView(this).apply {
            text = if (isVi) "-- FPS (Ước tính)  •  Ping -- ms" else "-- FPS (Est)  •  Ping -- ms"
            setTextColor(Color.parseColor("#FFFFFF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val sysView = TextView(this).apply {
            text = if (isVi) "RAM --% (-- GB trống)  •  --°C" else "RAM --% (-- GB free)  •  --°C"
            setTextColor(Color.parseColor("#CBD5E1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.MONOSPACE
            setPadding(0, dp(3), 0, 0)
        }
        metricsBox.addView(metricsView)
        metricsBox.addView(sysView)

        // Compact Quick Actions Row
        val actionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(7), 0, 0)
        }

        val btnNet = createActionChip(if (isVi) "Mạng: TẮT" else "Net: OFF", "#38BDF8") {
            val aegisApp = app ?: return@createActionChip
            aegisApp.toggleGameNetworkFirewallFromHud(
                onToggled = { active ->
                    updateHudLabels()
                    Toast.makeText(
                        this,
                        if (active) {
                            if (isVi) "Đã bật Tăng tốc mạng & Khóa Wi-Fi" else "Network Booster & Wi-Fi Lock ON"
                        } else {
                            if (isVi) "Đã tắt Tăng tốc mạng — khôi phục app nền" else "Network Booster OFF — apps restored"
                        },
                        Toast.LENGTH_SHORT
                    ).show()
                },
                onNeedsVpnConsent = {
                    Toast.makeText(
                        this,
                        if (isVi) "Cần cấp quyền VPN lần đầu trong Game Booster" else "Grant VPN permission in Game Booster first",
                        Toast.LENGTH_SHORT
                    ).show()
                    runCatching {
                        startActivity(
                            Intent(this, MainActivity::class.java).apply {
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                            }
                        )
                    }
                }
            )
        }
        val btnDnd = createActionChip("DND", "#C084FC") {
            val ctrl = app?.gameBoosterSystemController ?: return@createActionChip
            if (!ctrl.hasDndPermission()) {
                Toast.makeText(
                    this,
                    if (isVi) "Hãy cấp quyền Không làm phiền cho Velo VPN" else "Grant Do Not Disturb permission for Velo VPN",
                    Toast.LENGTH_SHORT
                ).show()
                runCatching {
                    startActivity(
                        GameBoosterSystemController.buildDndPermissionIntent().apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    )
                }
            } else {
                val active = ctrl.toggleDndQuick()
                updateHudLabels()
                Toast.makeText(
                    this,
                    if (active) {
                        if (isVi) "Đã bật Không làm phiền" else "Do Not Disturb ON"
                    } else {
                        if (isVi) "Đã tắt Không làm phiền" else "Do Not Disturb OFF"
                    },
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
        val btnRam = createActionChip(if (isVi) "Dọn RAM" else "RAM", "#34D399") {
            val ctrl = app?.gameBoosterSystemController ?: return@createActionChip
            val freed = ctrl.cleanRam()
            updateHudLabels()
            Toast.makeText(
                this,
                if (isVi) "Đã giải phóng ${freed} MB RAM" else "Freed ${freed} MB RAM",
                Toast.LENGTH_SHORT
            ).show()
        }
        val btnStopBoost = createActionChip(if (isVi) "Tắt" else "Stop", "#F87171") {
            app?.stopGameBoosterAsync()
            stopHudAndSelf()
        }

        val chipMargin = dp(4)
        actionsRow.addView(btnNet, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            marginEnd = chipMargin
        })
        actionsRow.addView(btnDnd, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            marginEnd = chipMargin
        })
        actionsRow.addView(btnRam, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            marginEnd = chipMargin
        })
        actionsRow.addView(btnStopBoost)

        card.addView(headerRow)
        card.addView(metricsBox)
        card.addView(actionsRow)

        container.addView(dotView)
        container.addView(card)

        // Smooth drag & edge snap on the circular dot
        attachDragTouchListener(
            target = dotView,
            onTap = {
                setExpanded(true)
            },
            onDragEnd = {
                snapToNearestEdge(animate = true)
            }
        )

        // Also allow smooth dragging from the expanded card header
        attachDragTouchListener(
            target = headerRow,
            onTap = {},
            onDragEnd = {}
        )

        rootContainer = container
        minimizedDotContainer = dotView
        dotBackground = dotBg
        dotIcon = dotCenterIcon
        dotStatusIndicator = statusDot
        expandedCard = card
        headerDragArea = headerRow
        titleNetBadge = netStatusBadge
        fpsPingMetricsText = metricsView
        ramBatteryText = sysView
        dndButton = btnDnd
        ramButton = btnRam
        netButton = btnNet
        stopBoostButton = btnStopBoost

        runCatching {
            wm.addView(container, params)
            // Start cleanly in collapsed edge-dot mode snapped to edge
            setExpanded(false)
            container.post { snapToNearestEdge(animate = false) }
        }.onFailure { err ->
            Log.w(TAG, "Unable to attach Game HUD overlay", err)
            stopHudAndSelf()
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
            val minY = dp(24)
            val maxY = (dm.heightPixels - viewHeight - dp(24)).coerceAtLeast(minY)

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
        val minY = dp(24)
        val maxY = (dm.heightPixels - h - dp(24)).coerceAtLeast(minY)
        val clampedX = params.x.coerceIn(0, maxX)
        val clampedY = params.y.coerceIn(minY, maxY)
        if (clampedX != params.x || clampedY != params.y) {
            params.x = clampedX
            params.y = clampedY
            runCatching { wm.updateViewLayout(container, params) }
        }
    }

    private fun createHeaderIconButton(
        label: String,
        textColorHex: String,
        bgColorHex: String,
        strokeColorHex: String,
        onClick: () -> Unit
    ): TextView {
        val bg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(8).toFloat()
            setColor(Color.parseColor(bgColorHex))
            setStroke(dp(1), Color.parseColor(strokeColorHex))
        }
        return TextView(this).apply {
            text = label
            setTextColor(Color.parseColor(textColorHex))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = bg
            minWidth = dp(28)
            minHeight = dp(26)
            setPadding(dp(8), dp(3), dp(8), dp(3))
            setOnClickListener { onClick() }
        }
    }

    private fun createActionChip(label: String, colorHex: String, onClick: () -> Unit): TextView {
        val bg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(9).toFloat()
            setColor(Color.parseColor("#172338"))
            setStroke(dp(1), Color.parseColor(colorHex))
        }
        return TextView(this).apply {
            text = label
            setTextColor(Color.parseColor(colorHex))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
            background = bg
            setPadding(dp(9), dp(6), dp(9), dp(6))
            setOnClickListener { onClick() }
        }
    }

    private fun setExpanded(expand: Boolean) {
        isExpanded = expand
        snapAnimator?.cancel()
        minimizedDotContainer?.visibility = if (expand) View.GONE else View.VISIBLE
        expandedCard?.visibility = if (expand) View.VISIBLE else View.GONE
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
                    launch(Dispatchers.IO) {
                        val ms = runCatching {
                            app.networkAuditEngine.measureRealNetworkLatencyMs()
                        }.getOrDefault(-1)
                        currentPingMs = ms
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
        val isVi = app.currentLanguageSnapshot() == AppLanguage.VI
        val netActive = GameNetworkVpnService.isRunning || app.vpnStateHolder.state.value.isGameNetworkFirewallActive

        // Update Floating Dot accent & live status dot color
        val dotStrokeColor = when {
            netActive -> "#CC34D399"
            else -> "#CC38BDF8"
        }
        val dotIconColor = if (netActive) "#34D399" else "#38BDF8"
        dotBackground?.setStroke(dp(1.5f), Color.parseColor(dotStrokeColor))
        dotIcon?.setColorFilter(Color.parseColor(dotIconColor))

        val indicatorColor = when {
            currentPingMs <= 0 -> "#EF4444"
            currentPingMs < 80 -> "#34D399"
            currentPingMs < 150 -> "#FBBF24"
            else -> "#EF4444"
        }
        (dotStatusIndicator?.background as? GradientDrawable)?.setColor(Color.parseColor(indicatorColor))

        if (!isExpanded) return

        val fpsStr = if (currentFps > 0) {
            if (isVi) "~$currentFps FPS (Ước tính)" else "~$currentFps FPS (Est)"
        } else {
            "-- FPS"
        }
        val pingStr = if (currentPingMs > 0) "${currentPingMs} ms" else "-- ms"
        val tempStr = if (telemetry.batteryTempCelsius > 0f) {
            String.format(Locale.US, "%.1f°C", telemetry.batteryTempCelsius)
        } else {
            "--°C"
        }
        val availGb = telemetry.ramAvailMb / 1024f
        val freeRamLabel = if (availGb >= 1f) {
            if (isVi) String.format(Locale.US, "%.1f GB trống", availGb)
            else String.format(Locale.US, "%.1f GB free", availGb)
        } else {
            if (isVi) "${telemetry.ramAvailMb} MB trống" else "${telemetry.ramAvailMb} MB free"
        }

        titleNetBadge?.text = if (netActive) {
            if (isVi) " • Tường lửa BẬT" else " • Net Boost ON"
        } else {
            if (isVi) " • Chế độ xem" else " • Monitor"
        }
        titleNetBadge?.setTextColor(Color.parseColor(if (netActive) "#34D399" else "#94A3B8"))

        fpsPingMetricsText?.text = "$fpsStr  •  Ping $pingStr"
        ramBatteryText?.text = "RAM ${telemetry.ramUsagePercent}% ($freeRamLabel)  •  $tempStr"

        dndButton?.let { btn ->
            val dndOn = telemetry.isDndActive
            btn.text = if (dndOn) {
                if (isVi) "DND: BẬT" else "DND: ON"
            } else {
                if (isVi) "DND: TẮT" else "DND: OFF"
            }
            val colorHex = if (dndOn) "#C084FC" else "#94A3B8"
            btn.setTextColor(Color.parseColor(colorHex))
            (btn.background as? GradientDrawable)?.setStroke(dp(1), Color.parseColor(colorHex))
        }

        netButton?.let { btn ->
            btn.text = if (netActive) {
                if (isVi) "Mạng: BẬT" else "Net: ON"
            } else {
                if (isVi) "Mạng: TẮT" else "Net: OFF"
            }
            val colorHex = if (netActive) "#34D399" else "#94A3B8"
            btn.setTextColor(Color.parseColor(colorHex))
            (btn.background as? GradientDrawable)?.setStroke(dp(1), Color.parseColor(colorHex))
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
        expandedCard = null
        headerDragArea = null
        titleNetBadge = null
        fpsPingMetricsText = null
        ramBatteryText = null
        dndButton = null
        ramButton = null
        netButton = null
        stopBoostButton = null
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
