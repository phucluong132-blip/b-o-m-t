package com.example.vpn

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.AegisApplication
import com.example.MainActivity
import com.example.R
import com.example.data.preferences.AppLanguage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Foreground Keep-Alive & Watchdog service for remote VPN protocols (WireGuard, OpenVPN, IKEv2).
 * Keeps the main AegisGuard process in foreground-service priority on Xiaomi HyperOS & Android 14-16,
 * monitors tunnel health, and triggers automatic recovery if the OS stops the tunnel unexpectedly.
 */
class VpnKeepAliveService : Service() {

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.w(TAG, "Recovered keep-alive scope error", throwable)
    }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)
    private var watchdogJob: Job? = null
    private var stateObserverJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as? AegisApplication
        when (intent?.action) {
            ACTION_USER_DISCONNECT -> {
                app?.disconnectAllByUserAsync {
                    stopForegroundAndSelf()
                } ?: stopForegroundAndSelf()
                return START_NOT_STICKY
            }
            ACTION_QUICK_PAUSE -> {
                if (app == null || !promoteToForeground(app)) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                isRunning = true
                observeVpnStateUpdates(app)
                val requestedMin = intent.getIntExtra(EXTRA_PAUSE_MINUTES, -1)
                if (requestedMin in listOf(5, 15, 30)) {
                    app.quickPauseMinutesAsync(requestedMin)
                } else {
                    serviceScope.launch {
                        val snoozeMin = runCatching {
                            app.repository.preferencesFlow.first().snoozeDurationMinutes
                        }.getOrDefault(5)
                        app.quickPauseMinutesAsync(snoozeMin)
                    }
                }
                return START_STICKY
            }
            ACTION_RESUME_PAUSE -> {
                if (app == null) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                app.resumeQuickPauseAsync()
                return START_NOT_STICKY
            }
            ACTION_STOP_GAME_BOOSTER -> {
                app?.stopGameBoosterAsync()
                return START_STICKY
            }
            ACTION_STOP -> {
                stopForegroundAndSelf()
                return START_NOT_STICKY
            }
            else -> {
                if (app == null) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                if (!promoteToForeground(app)) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                isRunning = true
                observeVpnStateUpdates(app)
                if (intent?.action != ACTION_START_QUICK_PAUSE) {
                    startWatchdogLoop(app)
                }
                return START_STICKY
            }
        }
    }

    private fun promoteToForeground(app: AegisApplication): Boolean {
        return try {
            createChannelIfNeeded()
            val notification = buildNotification(app)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            true
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to promote keep-alive foreground service", t)
            false
        }
    }

    private fun buildNotification(app: AegisApplication): android.app.Notification {
        val state = app.vpnStateHolder.state.value
        val isVi = app.currentLanguageSnapshot() == AppLanguage.VI

        val openAppIntent = PendingIntent.getActivity(
            this,
            10,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val disconnectIntent = PendingIntent.getService(
            this,
            11,
            Intent(this, VpnKeepAliveService::class.java).apply {
                action = ACTION_USER_DISCONNECT
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        if (state.isQuickPaused) {
            val mins = state.quickPauseRemainingSeconds / 60
            val secs = state.quickPauseRemainingSeconds % 60
            val countdown = String.format(java.util.Locale.US, "%02d:%02d", mins, secs)
            val resumeIntent = PendingIntent.getService(
                this,
                12,
                Intent(this, VpnKeepAliveService::class.java).apply {
                    action = ACTION_RESUME_PAUSE
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val pauseText = if (isVi) {
                "Tạm dừng • Tự bật lại sau $countdown"
            } else {
                "Paused • Auto-resuming in $countdown"
            }
            val resumeLabel = if (isVi) "Tiếp tục ngay" else "Resume now"
            val disconnectLabel = if (isVi) "Ngắt hẳn" else "Stop"
            return NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_shield_notification)
                .setContentTitle(if (isVi) "Velo VPN đang tạm dừng" else "Velo VPN Paused")
                .setContentText(pauseText)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setContentIntent(openAppIntent)
                .addAction(0, resumeLabel, resumeIntent)
                .addAction(0, disconnectLabel, disconnectIntent)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build()
        }

        if (state.isGameBoosterActive && state.boostedGameName.isNotBlank()) {
            val stopBoostIntent = PendingIntent.getService(
                this,
                14,
                Intent(this, VpnKeepAliveService::class.java).apply {
                    action = ACTION_STOP_GAME_BOOSTER
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val dnsPart = state.gameDnsLabel.ifBlank { state.dnsServer }
            val pingPart = if (state.gamePingMs > 0) " • ${state.gamePingMs}ms" else ""
            val title = if (isVi) {
                "Tăng tốc Game: ${state.boostedGameName}"
            } else {
                "Game Booster: ${state.boostedGameName}"
            }
            val text = if (isVi) {
                "Tập trung băng thông • DNS $dnsPart$pingPart"
            } else {
                "Focus Tunnel active • DNS $dnsPart$pingPart"
            }
            val stopBoostLabel = if (isVi) "Tắt tăng tốc" else "Stop Boost"
            val disconnectLabel = if (isVi) "Ngắt VPN" else "Disconnect"
            return NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_shield_notification)
                .setContentTitle(title)
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setContentIntent(openAppIntent)
                .addAction(0, stopBoostLabel, stopBoostIntent)
                .addAction(0, disconnectLabel, disconnectIntent)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build()
        }

        val quickPauseIntent = PendingIntent.getService(
            this,
            13,
            Intent(this, VpnKeepAliveService::class.java).apply {
                action = ACTION_QUICK_PAUSE
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val statusLine = when (state.connectionState) {
            VpnConnectionState.CONNECTED -> "${state.activeProfileName} • ${state.activeProtocol}"
            VpnConnectionState.CONNECTING -> if (isVi) {
                "Đang duy trì kết nối ${state.activeProfileName}..."
            } else {
                "Maintaining ${state.activeProfileName}..."
            }
            else -> if (isVi) {
                "Đang giám sát & bảo vệ kết nối nền"
            } else {
                "Monitoring & protecting background VPN"
            }
        }

        val snoozeMin = app.currentSnoozeMinutesSnapshot()
        val pauseLabel = if (isVi) "Tạm dừng ${snoozeMin}p" else "Pause ${snoozeMin}m"
        val disconnectLabel = if (isVi) "Ngắt VPN" else "Disconnect"
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_shield_notification)
            .setContentTitle("Velo VPN")
            .setContentText(statusLine)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openAppIntent)
            .addAction(0, pauseLabel, quickPauseIntent)
            .addAction(0, disconnectLabel, disconnectIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun observeVpnStateUpdates(app: AegisApplication) {
        if (stateObserverJob?.isActive == true) return
        stateObserverJob = serviceScope.launch {
            app.vpnStateHolder.state.collect { state ->
                if (!isRunning) return@collect
                if (state.isQuickPaused ||
                    state.connectionState == VpnConnectionState.CONNECTED ||
                    state.connectionState == VpnConnectionState.CONNECTING
                ) {
                    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    runCatching { nm?.notify(NOTIFICATION_ID, buildNotification(app)) }
                }
            }
        }
    }

    private fun startWatchdogLoop(app: AegisApplication) {
        if (watchdogJob?.isActive == true) return
        watchdogJob = serviceScope.launch {
            while (isActive && isRunning) {
                delay(15_000L)
                try {
                    if (app.vpnStateHolder.state.value.isQuickPaused) continue
                    val prefs = app.repository.preferencesFlow.first()
                    if (!prefs.vpnDesiredActive) {
                        stopForegroundAndSelf()
                        break
                    }
                    if (!prefs.autoReconnectEnabled) continue

                    val selected = app.repository.getSelectedServer()
                    if (selected != null && selected.isLocalDnsOnly) {
                        // AegisVpnService runs its own foreground service in Local DNS Shield mode
                        stopForegroundAndSelf()
                        break
                    }

                    val active = app.isAnyTunnelCurrentlyRunning()
                    if (!active && !app.vpnControlMutex.isLocked) {
                        Log.i(TAG, "Watchdog detected dropped remote VPN; triggering restore")
                        app.restoreDesiredVpnIfNeeded()
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    Log.w(TAG, "Watchdog cycle error", t)
                }
            }
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val app = application as? AegisApplication
        if (isRunning && app != null) {
            scheduleImmediateRestoreAlarm(applicationContext)
        }
        super.onTaskRemoved(rootIntent)
    }

    private fun stopForegroundAndSelf() {
        isRunning = false
        watchdogJob?.cancel()
        stateObserverJob?.cancel()
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    private fun createChannelIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Velo VPN Keep-Alive",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        val wasRunning = isRunning
        isRunning = false
        watchdogJob?.cancel()
        stateObserverJob?.cancel()
        serviceScope.cancel()
        if (wasRunning) {
            scheduleImmediateRestoreAlarm(applicationContext)
        }
        super.onDestroy()
    }

    companion object {
        private const val TAG = "VpnKeepAliveService"
        private const val CHANNEL_ID = "aegis_vpn_keepalive_channel"
        private const val NOTIFICATION_ID = 1003
        const val ACTION_START = "com.example.vpn.ACTION_KEEPALIVE_START"
        const val ACTION_STOP = "com.example.vpn.ACTION_KEEPALIVE_STOP"
        const val ACTION_USER_DISCONNECT = "com.example.vpn.ACTION_KEEPALIVE_USER_DISCONNECT"
        const val ACTION_QUICK_PAUSE = "com.example.vpn.ACTION_QUICK_PAUSE"
        const val ACTION_RESUME_PAUSE = "com.example.vpn.ACTION_RESUME_PAUSE"
        const val ACTION_START_QUICK_PAUSE = "com.example.vpn.ACTION_START_QUICK_PAUSE"
        const val ACTION_STOP_GAME_BOOSTER = "com.example.vpn.ACTION_KEEPALIVE_STOP_GAME_BOOSTER"
        const val EXTRA_PAUSE_MINUTES = "extra_pause_minutes"

        @Volatile
        var isRunning: Boolean = false
            private set

        fun start(context: Context) {
            runCatching {
                val intent = Intent(context.applicationContext, VpnKeepAliveService::class.java).apply {
                    action = ACTION_START
                }
                ContextCompat.startForegroundService(context.applicationContext, intent)
            }.onFailure { err ->
                Log.w(TAG, "Failed to start VpnKeepAliveService", err)
            }
        }

        fun startQuickPauseMonitor(context: Context) {
            runCatching {
                val intent = Intent(context.applicationContext, VpnKeepAliveService::class.java).apply {
                    action = ACTION_START_QUICK_PAUSE
                }
                ContextCompat.startForegroundService(context.applicationContext, intent)
            }.onFailure { err ->
                Log.w(TAG, "Failed to start quick pause monitor", err)
            }
        }

        fun stop(context: Context) {
            if (!isRunning) return
            runCatching {
                val intent = Intent(context.applicationContext, VpnKeepAliveService::class.java).apply {
                    action = ACTION_STOP
                }
                context.applicationContext.startService(intent)
            }
        }

        fun scheduleQuickPauseResumeAlarm(context: Context, delayMs: Long = 300_000L) {
            runCatching {
                val resumeIntent = Intent(context.applicationContext, BootRestoreReceiver::class.java).apply {
                    action = BootRestoreReceiver.ACTION_RESUME_QUICK_PAUSE
                }
                val pending = PendingIntent.getBroadcast(
                    context.applicationContext,
                    1102,
                    resumeIntent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
                val triggerAt = SystemClock.elapsedRealtime() + delayMs
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    triggerAt,
                    pending
                )
            }
        }

        fun cancelQuickPauseResumeAlarm(context: Context) {
            runCatching {
                val resumeIntent = Intent(context.applicationContext, BootRestoreReceiver::class.java).apply {
                    action = BootRestoreReceiver.ACTION_RESUME_QUICK_PAUSE
                }
                val pending = PendingIntent.getBroadcast(
                    context.applicationContext,
                    1102,
                    resumeIntent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE
                ) ?: return
                val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
                alarmManager.cancel(pending)
                pending.cancel()
            }
        }

        fun scheduleImmediateRestoreAlarm(context: Context, delayMs: Long = 1200L) {
            runCatching {
                val restoreIntent = Intent(context.applicationContext, BootRestoreReceiver::class.java).apply {
                    action = BootRestoreReceiver.ACTION_RESTORE_VPN
                }
                val pending = PendingIntent.getBroadcast(
                    context.applicationContext,
                    1101,
                    restoreIntent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
                val triggerAt = SystemClock.elapsedRealtime() + delayMs
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    triggerAt,
                    pending
                )
            }
        }
    }
}
