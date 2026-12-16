package com.example.game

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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Floating Game HUD overlay displayed on top of games via WindowManager (TYPE_APPLICATION_OVERLAY).
 * Shows real-time FPS (via Choreographer), Ping (ms), RAM & Battery Temp,
 * plus 1-tap DND toggle and RAM cleanup without leaving the game.
 */
class GameHudOverlayService : Service() {

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.w(TAG, "Recovered Game HUD error", throwable)
    }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + exceptionHandler)

    private var windowManager: WindowManager? = null
    private var rootContainer: LinearLayout? = null
    private var collapsedPill: TextView? = null
    private var expandedCard: LinearLayout? = null
    private var headerMetricsText: TextView? = null
    private var ramBatteryText: TextView? = null
    private var dndButton: TextView? = null
    private var ramButton: TextView? = null
    private var netButton: TextView? = null
    private var dockButton: TextView? = null
    private var stopBoostButton: TextView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var isExpanded = false
    private var isEdgeDocked = false

    @Volatile
    private var currentFps: Int = 60

    @Volatile
    private var currentPingMs: Int = -1

    private var frameCount = 0
    private var lastFpsWindowNs = 0L
    private var metricsJob: Job? = null
    private var fpsCallbackActive = false

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!fpsCallbackActive) return
            if (lastFpsWindowNs == 0L) {
                lastFpsWindowNs = frameTimeNanos
            }
            frameCount++
            val elapsedNs = frameTimeNanos - lastFpsWindowNs
            if (elapsedNs >= 1_000_000_000L) {
                currentFps = ((frameCount * 1_000_000_000L) / elapsedNs).toInt().coerceIn(1, 144)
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
                .setContentText(if (isVi) "Chạm nút nổi trên màn hình để xem FPS/Ping & tối ưu nhanh" else "Tap the floating pill for FPS/Ping & quick boost")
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
            x = dp(12)
            y = dp(180)
        }
        layoutParams = params

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val pillBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(20).toFloat()
            setColor(Color.parseColor("#E60E1522"))
            setStroke(dp(1), Color.parseColor("#8800E5A3"))
        }
        val pill = TextView(this).apply {
            text = "60 FPS • --ms • --°C • RAM --%"
            setTextColor(Color.parseColor("#00E5A3"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = android.graphics.Typeface.MONOSPACE
            background = pillBg
            setPadding(dp(11), dp(7), dp(11), dp(7))
        }

        val cardBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(16).toFloat()
            setColor(Color.parseColor("#F00E1522"))
            setStroke(dp(1), Color.parseColor("#5522D3EE"))
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg
            setPadding(dp(12), dp(10), dp(12), dp(10))
            visibility = View.GONE
        }

        val titleView = TextView(this).apply {
            text = "VELO GAME HUD"
            setTextColor(Color.parseColor("#22D3EE"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTypeface(android.graphics.Typeface.DEFAULT_BOLD)
        }
        val metricsView = TextView(this).apply {
            text = "60 FPS  •  Ping -- ms"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = android.graphics.Typeface.MONOSPACE
            setPadding(0, dp(4), 0, dp(2))
        }
        val sysView = TextView(this).apply {
            text = "RAM --% (-- MB free) • --°C"
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = android.graphics.Typeface.MONOSPACE
            setPadding(0, 0, 0, dp(8))
        }

        val actionsRowTop = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(6))
        }
        val actionsRowBottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        val app = application as? AegisApplication
        val isVi = app?.currentLanguageSnapshot() == AppLanguage.VI

        val btnNet = createActionChip(if (isVi) "Mạng: TẮT" else "Net: OFF", "#22D3EE") {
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
        val btnDnd = createActionChip("DND", "#A78BFA") {
            val ctrl = app?.gameBoosterSystemController ?: return@createActionChip
            if (!ctrl.hasDndPermission()) {
                Toast.makeText(
                    this,
                    if (isVi) "Vào mục Game Booster để cấp quyền Không làm phiền" else "Grant DND access in Game Booster tab",
                    Toast.LENGTH_SHORT
                ).show()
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
        val btnRam = createActionChip(if (isVi) "Dọn RAM" else "Clean RAM", "#00E5A3") {
            val ctrl = app?.gameBoosterSystemController ?: return@createActionChip
            val (freed, _) = ctrl.cleanRamAndBackgroundWebViews()
            updateHudLabels()
            Toast.makeText(
                this,
                if (isVi) "Đã giải phóng ${freed} MB RAM" else "Freed ${freed} MB RAM",
                Toast.LENGTH_SHORT
            ).show()
        }
        val btnDock = createActionChip(if (isVi) "Sát mép" else "Dock", "#94A3B8") {
            isEdgeDocked = true
            setExpanded(false)
            snapToNearestEdge()
        }
        val btnStopBoost = createActionChip(if (isVi) "Tắt tăng tốc" else "Stop Boost", "#FF4D6D") {
            app?.stopGameBoosterAsync()
            stopHudAndSelf()
        }
        val btnClose = createActionChip("✕", "#94A3B8") {
            stopHudAndSelf()
        }

        val chipMargin = dp(5)
        actionsRowTop.addView(btnNet, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            marginEnd = chipMargin
        })
        actionsRowTop.addView(btnDnd, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            marginEnd = chipMargin
        })
        actionsRowTop.addView(btnRam)

        actionsRowBottom.addView(btnDock, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            marginEnd = chipMargin
        })
        actionsRowBottom.addView(btnStopBoost, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            marginEnd = chipMargin
        })
        actionsRowBottom.addView(btnClose)

        card.addView(titleView)
        card.addView(metricsView)
        card.addView(sysView)
        card.addView(actionsRowTop)
        card.addView(actionsRowBottom)

        container.addView(pill)
        container.addView(card)

        // Draggable touch listener on the collapsed pill with nearest-edge snap
        var startX = 0
        var startY = 0
        var touchStartX = 0f
        var touchStartY = 0f
        var moved = false
        pill.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x
                    startY = params.y
                    touchStartX = event.rawX
                    touchStartY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchStartX).toInt()
                    val dy = (event.rawY - touchStartY).toInt()
                    if (abs(dx) > dp(4) || abs(dy) > dp(4)) {
                        moved = true
                    }
                    params.x = (startX + dx).coerceAtLeast(0)
                    params.y = (startY + dy).coerceAtLeast(dp(24))
                    if (container.isAttachedToWindow) {
                        runCatching { wm.updateViewLayout(container, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        isEdgeDocked = false
                        setExpanded(true)
                    } else {
                        snapToNearestEdge()
                    }
                    true
                }
                else -> false
            }
        }

        rootContainer = container
        collapsedPill = pill
        expandedCard = card
        headerMetricsText = metricsView
        ramBatteryText = sysView
        dndButton = btnDnd
        ramButton = btnRam
        netButton = btnNet
        dockButton = btnDock
        stopBoostButton = btnStopBoost

        runCatching {
            wm.addView(container, params)
        }.onFailure { err ->
            Log.w(TAG, "Unable to attach Game HUD overlay", err)
            stopHudAndSelf()
        }
    }

    private fun snapToNearestEdge() {
        val wm = windowManager ?: return
        val container = rootContainer ?: return
        val params = layoutParams ?: return
        if (!container.isAttachedToWindow) return
        val screenWidth = resources.displayMetrics.widthPixels
        val viewWidth = container.width.takeIf { it > 0 } ?: dp(140)
        val centerX = params.x + viewWidth / 2
        params.x = if (centerX <= screenWidth / 2) 0 else (screenWidth - viewWidth).coerceAtLeast(0)
        runCatching { wm.updateViewLayout(container, params) }
    }

    private fun createActionChip(label: String, colorHex: String, onClick: () -> Unit): TextView {
        val bg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(10).toFloat()
            setColor(Color.parseColor("#24334C"))
            setStroke(dp(1), Color.parseColor(colorHex))
        }
        return TextView(this).apply {
            text = label
            setTextColor(Color.parseColor(colorHex))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTypeface(android.graphics.Typeface.DEFAULT_BOLD)
            background = bg
            setPadding(dp(9), dp(6), dp(9), dp(6))
            setOnClickListener { onClick() }
        }
    }

    private fun setExpanded(expand: Boolean) {
        isExpanded = expand
        collapsedPill?.visibility = if (expand) View.GONE else View.VISIBLE
        expandedCard?.visibility = if (expand) View.VISIBLE else View.GONE
        updateHudLabels()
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
        metricsJob = serviceScope.launch {
            val app = application as? AegisApplication
            var tick = 0
            while (isActive && isRunning) {
                if (tick % 2 == 0 && app != null) {
                    launch(Dispatchers.IO) {
                        val ms = runCatching {
                            app.networkAuditEngine.measureDirectTcpPing8888()
                        }.getOrDefault(-1)
                        if (ms > 0) currentPingMs = ms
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
        val pingStr = if (currentPingMs > 0) "${currentPingMs}ms" else "--ms"
        val tempStr = if (telemetry.batteryTempCelsius > 0f) {
            String.format(java.util.Locale.US, "%.1f°C", telemetry.batteryTempCelsius)
        } else "--°C"

        collapsedPill?.text = if (isEdgeDocked) {
            "$currentFps | $pingStr"
        } else {
            "$currentFps FPS • $pingStr • $tempStr • ${telemetry.ramUsagePercent}%"
        }
        if (!isExpanded) return

        val isVi = app.currentLanguageSnapshot() == AppLanguage.VI
        headerMetricsText?.text = "$currentFps FPS  •  Ping $pingStr"
        ramBatteryText?.text = "RAM ${telemetry.ramUsagePercent}% (${telemetry.ramAvailMb}MB free) • $tempStr"
        dndButton?.text = if (telemetry.isDndActive) {
            if (isVi) "DND: BẬT" else "DND: ON"
        } else {
            if (isVi) "DND: TẮT" else "DND: OFF"
        }
        val netActive = GameNetworkVpnService.isRunning || app.vpnStateHolder.state.value.isGameNetworkFirewallActive
        netButton?.let { btn ->
            btn.text = if (netActive) {
                if (isVi) "Mạng: BẬT" else "Net: ON"
            } else {
                if (isVi) "Mạng: TẮT" else "Net: OFF"
            }
            val colorHex = if (netActive) "#00E5A3" else "#94A3B8"
            btn.setTextColor(Color.parseColor(colorHex))
            (btn.background as? GradientDrawable)?.setStroke(dp(1), Color.parseColor(colorHex))
        }
    }

    private fun detachAndClearOverlayViews() {
        val wm = windowManager
        val container = rootContainer
        if (wm != null && container != null && container.isAttachedToWindow) {
            runCatching { wm.removeViewImmediate(container) }
        }
        rootContainer = null
        collapsedPill = null
        expandedCard = null
        headerMetricsText = null
        ramBatteryText = null
        dndButton = null
        ramButton = null
        netButton = null
        dockButton = null
        stopBoostButton = null
        layoutParams = null
        windowManager = null
    }

    private fun stopHudAndSelf() {
        isRunning = false
        fpsCallbackActive = false
        metricsJob?.cancel()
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
