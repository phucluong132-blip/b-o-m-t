package com.example.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.net.toUri
import com.example.MainActivity
import com.example.R
import com.example.data.preferences.VpnMode

data class NotificationActionSpec(
    val label: String,
    val action: String
)

/**
 * Centralized 3-channel notification helper for LDP VPN (API 21–36):
 * 1) CHANNEL_VPN_STATUS (IMPORTANCE_LOW, silent) — fixed ongoing VPN session notification.
 * 2) CHANNEL_ALERTS (IMPORTANCE_DEFAULT, default ON) — Private DNS conflict, disconnect/handshake
 *    alerts (cooldown >= 5 min), 5-min timer warning, and auto-resume notice.
 * 3) CHANNEL_DANGEROUS_BLOCKS (IMPORTANCE_LOW, default OFF) — batched max 1/60s for Phishing/Gambling ONLY.
 */
object LdpNotificationHelper {

    const val CHANNEL_VPN_STATUS = "ldp_vpn_status"
    const val CHANNEL_ALERTS = "ldp_vpn_alerts"
    const val CHANNEL_DANGEROUS_BLOCKS = "ldp_vpn_dangerous"

    const val NOTIFICATION_ID_STATUS = 1001
    const val NOTIFICATION_ID_ALERT = 1002
    const val NOTIFICATION_ID_DANGEROUS = 1003

    const val ALERT_COOLDOWN_MS = 300_000L // 5 minutes
    const val DANGEROUS_BATCH_WINDOW_MS = 60_000L // 60 seconds
    const val STATUS_THROTTLE_MS = 2_500L

    const val EXTRA_OPEN_DNS_LOG = "extra_open_dns_log"
    const val EXTRA_SHORTCUT_ACTION = "extra_shortcut_action"
    const val SHORTCUT_START_DNS = "shortcut_start_dns"
    const val SHORTCUT_START_GAME_FOCUS = "shortcut_start_game_focus"
    const val SHORTCUT_MEASURE_NETWORK = "shortcut_measure_network"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        val statusChannel = NotificationChannel(
            CHANNEL_VPN_STATUS,
            "Trạng thái VPN",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Thông báo cố định phiên VPN đang chạy (im lặng, không rung/chuông)"
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }

        val alertsChannel = NotificationChannel(
            CHANNEL_ALERTS,
            "Sự cố & Hẹn giờ",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Cảnh báo Private DNS, mất kết nối quá lâu, nhắc sắp hết hẹn giờ"
            setShowBadge(false)
        }

        val dangerousChannel = NotificationChannel(
            CHANNEL_DANGEROUS_BLOCKS,
            "Chặn nguy hiểm",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Thông báo gộp khi chặn Lừa đảo / Cá cược (mặc định tắt, tối đa 1 lần/phút)"
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }

        nm.createNotificationChannel(statusChannel)
        nm.createNotificationChannel(alertsChannel)
        nm.createNotificationChannel(dangerousChannel)
    }

    fun isScreenInteractive(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
        return runCatching { pm.isInteractive }.getOrDefault(true)
    }

    fun pendingIntentImmutableFlags(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
    }

    /** Pure action button selector matching ĐỢT 2 specification per mode & pause state. */
    fun buildActionSpecs(
        mode: VpnMode,
        isDnsPaused: Boolean,
        hasGameTimer: Boolean,
        isGamePaused: Boolean = false
    ): List<NotificationActionSpec> = when (mode) {
        VpnMode.DNS_FILTER -> if (isDnsPaused) {
            listOf(
                NotificationActionSpec("Bật lại ngay", AegisVpnService.ACTION_RESUME_DNS),
                NotificationActionSpec("Ngắt", AegisVpnService.ACTION_STOP)
            )
        } else {
            listOf(
                NotificationActionSpec("Tạm dừng 15p", AegisVpnService.ACTION_PAUSE_DNS_15M),
                NotificationActionSpec("Ngắt", AegisVpnService.ACTION_STOP)
            )
        }
        VpnMode.GAME_FOCUS -> if (isGamePaused) {
            listOf(
                NotificationActionSpec("Khóa lại ngay", AegisVpnService.ACTION_RESUME_GAME_NOW),
                NotificationActionSpec("Kết thúc", AegisVpnService.ACTION_STOP)
            )
        } else {
            buildList {
                add(NotificationActionSpec("Tạm nghỉ 5p", AegisVpnService.ACTION_PAUSE_GAME_5M))
                if (hasGameTimer) {
                    add(NotificationActionSpec("+30p", AegisVpnService.ACTION_EXTEND_GAME_30M))
                }
                add(NotificationActionSpec("Kết thúc", AegisVpnService.ACTION_STOP))
            }
        }
        VpnMode.WIREGUARD -> listOf(
            NotificationActionSpec("Kết nối lại", AegisVpnService.ACTION_RECONNECT_WG),
            NotificationActionSpec("Ngắt", AegisVpnService.ACTION_STOP)
        )
    }

    /** Pure cooldown check for disconnect / handshake alerts (>= 5 min). */
    fun canSendAlert(lastSentMs: Long, nowMs: Long, cooldownMs: Long = ALERT_COOLDOWN_MS): Boolean {
        if (lastSentMs <= 0L) return true
        return (nowMs - lastSentMs) >= cooldownMs
    }

    /**
     * Pure category gate for CHANNEL_DANGEROUS_BLOCKS:
     * ONLY Phishing/Malware and Gambling are eligible. NEVER Ads/Trackers!
     */
    fun isEligibleForDangerousAlert(category: BlockCategory): Boolean {
        return category == BlockCategory.PHISHING_MALWARE || category == BlockCategory.GAMBLING
    }

    fun buildStatusNotification(
        context: Context,
        mode: VpnMode,
        title: String,
        body: String,
        isDnsPaused: Boolean = false,
        hasGameTimer: Boolean = false,
        isGamePaused: Boolean = false
    ): Notification {
        ensureChannels(context)
        val piFlags = pendingIntentImmutableFlags()

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPi = PendingIntent.getActivity(context, 0, openIntent, piFlags)

        val publicVersion = NotificationCompat.Builder(context, CHANNEL_VPN_STATUS)
            .setSmallIcon(R.drawable.ic_shield_notification)
            .setContentTitle("LDP VPN")
            .setContentText("LDP VPN đang bảo vệ")
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()

        val builder = NotificationCompat.Builder(context, CHANNEL_VPN_STATUS)
            .setSmallIcon(R.drawable.ic_shield_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(contentPi)

        val specs = buildActionSpecs(mode, isDnsPaused, hasGameTimer, isGamePaused)
        specs.forEachIndexed { index, spec ->
            val actionIntent = Intent(context, AegisVpnService::class.java).apply {
                action = spec.action
            }
            val actionPi = PendingIntent.getService(context, 10 + index, actionIntent, piFlags)
            builder.addAction(0, spec.label, actionPi)
        }

        return builder.build()
    }

    fun postAlertNotification(
        context: Context,
        title: String,
        body: String,
        alertsEnabled: Boolean
    ) {
        if (!alertsEnabled) return
        ensureChannels(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val piFlags = pendingIntentImmutableFlags()
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(context, 20, openIntent, piFlags)
        val notification = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_shield_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pi)
            .build()
        runCatching { nm.notify(NOTIFICATION_ID_ALERT, notification) }
    }

    fun postDangerousBatchNotification(
        context: Context,
        blockedCount: Int,
        dangerousAlertsEnabled: Boolean
    ) {
        if (!dangerousAlertsEnabled || blockedCount <= 0) return
        ensureChannels(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val piFlags = pendingIntentImmutableFlags()
        val openLogIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_DNS_LOG, true)
        }
        val pi = PendingIntent.getActivity(context, 30, openLogIntent, piFlags)
        val notification = NotificationCompat.Builder(context, CHANNEL_DANGEROUS_BLOCKS)
            .setSmallIcon(R.drawable.ic_shield_notification)
            .setContentTitle("Chặn nguy hiểm")
            .setContentText("Đã chặn $blockedCount tên miền nhóm Lừa đảo/Cá cược")
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pi)
            .addAction(0, "Mở Nhật ký DNS", pi)
            .build()
        runCatching { nm.notify(NOTIFICATION_ID_DANGEROUS, notification) }
    }

    fun cancelStatusNotification(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        runCatching { nm.cancel(NOTIFICATION_ID_STATUS) }
    }

    fun openAppNotificationSettings(context: Context) {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())
        }.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (runCatching { context.startActivity(intent) }.isFailure) {
            val fallback = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                "package:${context.packageName}".toUri()
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(fallback) }
        }
    }
}
