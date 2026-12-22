package com.example.game

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.VpnService
import android.net.wifi.WifiManager
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.AegisApplication
import com.example.MainActivity
import com.example.R
import com.example.data.preferences.AppLanguage
import com.example.vpn.NetworkTransitionTracker
import com.example.vpn.VpnNetworkMonitor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer

/**
 * Local-only Game Network Firewall VPN (10.0.0.2/32) + Low-Latency WifiLock.
 *
 * Allows only the selected game and this app (LDP VPN) to bypass the local TUN
 * via [VpnService.Builder.addDisallowedApplication], routing all other background
 * apps into a blackhole TUN interface (packets read and discarded on-device with zero
 * remote VPN hops) while enforcing the fastest DNS & compact MTU when enabled.
 */
class GameNetworkVpnService : VpnService() {

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.w(TAG, "Recovered GameNetworkVpnService error", throwable)
    }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)

    @Volatile
    private var vpnInterface: ParcelFileDescriptor? = null

    @Volatile
    private var wifiLock: WifiManager.WifiLock? = null

    private var drainJob: Job? = null
    private var networkRestartJob: Job? = null
    private var physicalNetworkCallback: ConnectivityManager.NetworkCallback? = null
    private val networkTransitionTracker = NetworkTransitionTracker(debounceMs = 600L)
    private var activeGamePackage: String = ""
    private var activeGameName: String = ""
    private var activeWhitelistPackages: List<String> = emptyList()
    private var activeBlockIpv6: Boolean = true
    private var activePrimaryDns: String = "1.1.1.1"
    private var activeSecondaryDns: String = "8.8.8.8"
    private var activeMtu: Int = 1280
    private var activeLowBandwidthMode: Boolean = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopFirewallInternal(notifyBoosterStopped = false)
                return START_NOT_STICKY
            }
            ACTION_STOP_AND_RESTORE -> {
                stopFirewallInternal(notifyBoosterStopped = true)
                return START_NOT_STICKY
            }
        }

        val gamePackage = intent?.getStringExtra(EXTRA_GAME_PACKAGE).orEmpty().trim()
        val gameName = intent?.getStringExtra(EXTRA_GAME_NAME).orEmpty().trim()
        val whitelistPackages = intent?.getStringArrayListExtra(EXTRA_WHITELIST_PACKAGES).orEmpty()
            .map { it.trim() }
            .filter { it.isNotBlank() }
        val blockIpv6 = intent?.getBooleanExtra(EXTRA_BLOCK_IPV6, true) ?: true
        val primaryDns = intent?.getStringExtra(EXTRA_PRIMARY_DNS).orEmpty().ifBlank { "1.1.1.1" }
        val secondaryDns = intent?.getStringExtra(EXTRA_SECONDARY_DNS).orEmpty().ifBlank { "8.8.8.8" }
        val mtu = (intent?.getIntExtra(EXTRA_MTU, 1280) ?: 1280).coerceIn(1280, 1500)
        val lowBandwidth = intent?.getBooleanExtra(EXTRA_LOW_BANDWIDTH_MODE, false) ?: false
        activeGamePackage = gamePackage
        activeGameName = gameName.ifBlank { gamePackage }
        activeWhitelistPackages = whitelistPackages
        activeBlockIpv6 = blockIpv6
        activePrimaryDns = primaryDns
        activeSecondaryDns = secondaryDns
        activeMtu = mtu
        activeLowBandwidthMode = lowBandwidth

        val promoted = promoteForegroundNotification(activeGameName)
        if (!promoted) {
            Log.w(TAG, "Unable to promote GameNetworkVpnService to foreground")
            stopFirewallInternal(notifyBoosterStopped = false, notifyStartFailed = true)
            return START_NOT_STICKY
        }

        if (prepare(this) != null) {
            Log.w(TAG, "VPN permission not granted; cannot start GameNetworkVpnService")
            stopFirewallInternal(notifyBoosterStopped = false, notifyStartFailed = true)
            return START_NOT_STICKY
        }

        registerPhysicalNetworkMonitor()
        startFirewall(gamePackage, activeGameName, whitelistPackages, blockIpv6, makeBeforeBreak = false)
        return START_STICKY
    }

    private fun registerPhysicalNetworkMonitor() {
        if (physicalNetworkCallback != null) return
        physicalNetworkCallback = VpnNetworkMonitor.registerPhysicalNetworkCallback(
            context = this,
            onNetworkReady = { network, transport ->
                if (!isRunning) return@registerPhysicalNetworkCallback
                runCatching { setUnderlyingNetworks(arrayOf(network)) }
                if (networkTransitionTracker.onPhysicalNetworkAvailable(transport, SystemClock.elapsedRealtime())) {
                    scheduleFirewallRestartForNetworkChange()
                }
            },
            onNetworkLost = { _, remainingNetwork ->
                if (!isRunning) return@registerPhysicalNetworkCallback
                // Keep blackhole TUN active on disconnect so background apps cannot leak
                if (remainingNetwork != null) {
                    runCatching { setUnderlyingNetworks(arrayOf(remainingNetwork)) }
                } else {
                    networkTransitionTracker.onAllPhysicalNetworksLost()
                    runCatching { setUnderlyingNetworks(emptyArray()) }
                }
            }
        )
    }

    private fun unregisterPhysicalNetworkMonitor() {
        VpnNetworkMonitor.unregister(this, physicalNetworkCallback)
        physicalNetworkCallback = null
        networkTransitionTracker.reset()
        networkRestartJob?.cancel()
        networkRestartJob = null
    }

    private fun scheduleFirewallRestartForNetworkChange() {
        networkRestartJob?.cancel()
        networkRestartJob = serviceScope.launch {
            delay(150L)
            if (!isRunning) return@launch
            Log.i(TAG, "Physical network switched; rebuilding Game firewall TUN seamlessly")
            startFirewall(
                gamePackage = activeGamePackage,
                gameLabel = activeGameName,
                whitelistPackages = activeWhitelistPackages,
                blockIpv6 = activeBlockIpv6,
                makeBeforeBreak = true
            )
            if (wifiLock?.isHeld != true) {
                acquireLowLatencyWifiLock()
            }
        }
    }

    private fun startFirewall(
        gamePackage: String,
        gameLabel: String,
        whitelistPackages: List<String> = emptyList(),
        blockIpv6: Boolean = true,
        makeBeforeBreak: Boolean = false
    ) {
        val previousPfd: ParcelFileDescriptor? = if (makeBeforeBreak) {
            drainJob?.cancel()
            drainJob = null
            vpnInterface
        } else {
            tearDownTunOnly()
            null
        }

        val builder = Builder()
            .setSession("LDP Game Network Booster")
            .setMtu(activeMtu)
            .addAddress("10.0.0.2", 32)
            .addRoute("0.0.0.0", 0)
            .addDnsServer(activePrimaryDns)
            .addDnsServer(activeSecondaryDns)

        if (blockIpv6) {
            runCatching {
                builder.addAddress("fd00:10::2", 128)
                builder.addRoute("::", 0)
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setMetered(false)
        }

        // Bypass the local blackhole TUN for LDP VPN, the active game, core Play Services,
        // and any user-whitelisted chat/communication apps (e.g. Zalo, Messenger).
        val allowedPackages = (listOf(packageName, gamePackage) +
            com.example.data.repository.SecurityDataRepository.GAME_CORE_SYSTEM_PACKAGES +
            whitelistPackages)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()

        for (pkg in allowedPackages) {
            try {
                builder.addDisallowedApplication(pkg)
            } catch (_: PackageManager.NameNotFoundException) {
                // Skip uninstalled package (e.g. alternate TikTok package ID) without interrupting others
            } catch (_: IllegalArgumentException) {
                // Ignore conflicting rule
            } catch (err: Throwable) {
                if (pkg == gamePackage) {
                    Log.w(TAG, "Could not disallow game package $gamePackage", err)
                }
            }
        }

        val established = runCatching { builder.establish() }.getOrNull()
        if (established == null) {
            if (previousPfd != null) {
                Log.w(TAG, "Replacement Game TUN establish() returned null; preserving existing tunnel")
                startBlackholeDrainLoop(previousPfd)
                return
            }
            Log.w(TAG, "VpnService.Builder.establish() returned null")
            stopFirewallInternal(notifyBoosterStopped = false, notifyStartFailed = true)
            return
        }

        vpnInterface = established
        if (previousPfd != null && previousPfd !== established) {
            runCatching { previousPfd.close() }
        }
        isRunning = true
        currentGamePackage = gamePackage
        configGeneration++
        acquireLowLatencyWifiLock()
        promoteForegroundNotification(gameLabel)
        updateStateHolder(active = true, wifiLocked = isWifiLocked, blockedPackets = 0L)
        startBlackholeDrainLoop(established)
    }

    private fun startBlackholeDrainLoop(tunFd: ParcelFileDescriptor) {
        drainJob?.cancel()
        val buffer = ByteArray(16384)
        val readBuffer = ByteBuffer.wrap(buffer)
        drainJob = serviceScope.launch {
            var droppedPackets = 0L
            var lastPushMs = 0L
            try {
                FileInputStream(tunFd.fileDescriptor).use { input ->
                    val channel = input.channel
                    while (isActive && isRunning) {
                        readBuffer.clear()
                        val readBytes = channel.read(readBuffer)
                        if (readBytes > 0) {
                            droppedPackets++
                            if (!activeLowBandwidthMode) {
                                val now = System.currentTimeMillis()
                                if (droppedPackets == 1L || now - lastPushMs >= 2000L) {
                                    lastPushMs = now
                                    updateStateHolder(
                                        active = true,
                                        wifiLocked = isWifiLocked,
                                        blockedPackets = droppedPackets
                                    )
                                }
                            } else if (droppedPackets == 1L) {
                                updateStateHolder(
                                    active = true,
                                    wifiLocked = isWifiLocked,
                                    blockedPackets = droppedPackets
                                )
                            }
                        } else if (readBytes < 0) {
                            break
                        }
                    }
                }
            } catch (_: CancellationException) {
                // Normal shutdown
            } catch (ioe: IOException) {
                if (isRunning) {
                    Log.d(TAG, "TUN stream closed: ${ioe.message}")
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Unexpected error in blackhole drain loop", t)
            }
        }
    }

    private fun acquireLowLatencyWifiLock() {
        releaseLowLatencyWifiLock()
        runCatching {
            val wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                ?: return
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                WifiManager.WIFI_MODE_FULL_LOW_LATENCY
            } else {
                @Suppress("DEPRECATION")
                WifiManager.WIFI_MODE_FULL_HIGH_PERF
            }
            val lock = wifiManager.createWifiLock(mode, "LDPVPN:GameLowLatencyWifiLock").apply {
                setReferenceCounted(false)
                if (!isHeld) {
                    acquire()
                }
            }
            wifiLock = lock
            isWifiLocked = lock.isHeld
        }.onFailure { err ->
            Log.w(TAG, "Unable to acquire low-latency WifiLock", err)
            isWifiLocked = false
        }
    }

    private fun releaseLowLatencyWifiLock() {
        runCatching {
            wifiLock?.let { lock ->
                if (lock.isHeld) {
                    lock.release()
                }
            }
        }
        wifiLock = null
        isWifiLocked = false
    }

    private fun promoteForegroundNotification(gameLabel: String): Boolean {
        return runCatching {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return false
            val isVi = (application as? AegisApplication)?.currentLanguageSnapshot() == AppLanguage.VI

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    if (isVi) "Tăng tốc mạng Game LDP" else "LDP Game Network Booster",
                    NotificationManager.IMPORTANCE_LOW
                ).apply { setShowBadge(false) }
                nm.createNotificationChannel(ch)
            }

            val openAppIntent = PendingIntent.getActivity(
                this,
                41,
                Intent(this, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

            val stopBoosterIntent = PendingIntent.getService(
                this,
                42,
                Intent(this, GameNetworkVpnService::class.java).apply {
                    action = ACTION_STOP_AND_RESTORE
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

            val title = if (gameLabel.isNotBlank()) {
                if (isVi) "Đang tối ưu mạng Game: $gameLabel" else "Game Network Boost Active: $gameLabel"
            } else {
                if (isVi) "Tối ưu mạng Game đang bật" else "Game Network Boost Active"
            }
            val wifiSuffix = if (isWifiLocked) {
                if (isVi) " • Khóa Wi-Fi độ trễ thấp" else " • Wi-Fi Low-Latency Lock"
            } else {
                ""
            }
            val body = if (isVi) {
                "Game & Play Services đi mạng gốc • Đã chặn app nền tại 10.0.0.2$wifiSuffix"
            } else {
                "Game bypasses VPN directly • Background traffic blocked at 10.0.0.2$wifiSuffix"
            }
            val stopLabel = if (isVi) "Tắt tăng tốc" else "Stop Booster"

            val notification = NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_shield_notification)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(openAppIntent)
                .addAction(0, stopLabel, stopBoosterIntent)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build()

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
        }.getOrElse { err ->
            Log.w(TAG, "Failed to promote GameNetworkVpnService foreground notification", err)
            false
        }
    }

    private fun tearDownTunOnly() {
        drainJob?.cancel()
        drainJob = null
        runCatching { vpnInterface?.close() }
        vpnInterface = null
    }

    private fun stopFirewallInternal(
        notifyBoosterStopped: Boolean,
        notifyStartFailed: Boolean = false
    ) {
        isRunning = false
        currentGamePackage = ""
        unregisterPhysicalNetworkMonitor()
        tearDownTunOnly()
        releaseLowLatencyWifiLock()
        updateStateHolder(active = false, wifiLocked = false, blockedPackets = 0L)
        if (notifyBoosterStopped) {
            (application as? AegisApplication)?.onGameNetworkFirewallStoppedByUser()
        } else if (notifyStartFailed) {
            (application as? AegisApplication)?.onGameNetworkFirewallStartFailed()
        }
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    private fun updateStateHolder(active: Boolean, wifiLocked: Boolean, blockedPackets: Long) {
        runCatching {
            val app = application as? AegisApplication ?: return
            app.vpnStateHolder.setGameNetworkFirewallState(
                active = active,
                wifiLocked = wifiLocked,
                blockedPackets = blockedPackets
            )
        }
    }

    override fun onRevoke() {
        stopFirewallInternal(notifyBoosterStopped = true)
        super.onRevoke()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (isRunning) {
            com.example.vpn.VpnKeepAliveService.scheduleImmediateRestoreAlarm(applicationContext, 1200L)
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        val wasUnexpectedStop = isRunning
        isRunning = false
        currentGamePackage = ""
        unregisterPhysicalNetworkMonitor()
        tearDownTunOnly()
        releaseLowLatencyWifiLock()
        updateStateHolder(active = false, wifiLocked = false, blockedPackets = 0L)
        serviceScope.cancel()
        if (wasUnexpectedStop) {
            com.example.vpn.VpnKeepAliveService.scheduleImmediateRestoreAlarm(applicationContext, 1500L)
        }
        super.onDestroy()
    }

    companion object {
        private const val TAG = "GameNetworkVpnService"
        private const val CHANNEL_ID = "velo_game_network_channel"
        private const val NOTIFICATION_ID = 1013

        const val ACTION_START = "com.example.game.ACTION_GAME_NET_START"
        const val ACTION_STOP = "com.example.game.ACTION_GAME_NET_STOP"
        const val ACTION_STOP_AND_RESTORE = "com.example.game.ACTION_GAME_NET_STOP_AND_RESTORE"
        const val EXTRA_GAME_PACKAGE = "extra_game_package"
        const val EXTRA_GAME_NAME = "extra_game_name"
        const val EXTRA_WHITELIST_PACKAGES = "extra_whitelist_packages"
        const val EXTRA_BLOCK_IPV6 = "extra_block_ipv6"
        const val EXTRA_PRIMARY_DNS = "extra_primary_dns"
        const val EXTRA_SECONDARY_DNS = "extra_secondary_dns"
        const val EXTRA_MTU = "extra_mtu"
        const val EXTRA_LOW_BANDWIDTH_MODE = "extra_low_bandwidth_mode"

        data class GameNetworkTuning(
            val primaryDns: String,
            val secondaryDns: String,
            val mtu: Int,
            val lowBandwidthMode: Boolean
        )

        fun resolveNetworkTuning(
            profileMode: com.example.data.preferences.GameProfileMode,
            lowBandwidthOverride: Boolean,
            preferredFastestDns: com.example.data.preferences.DnsProvider?,
            preferredMtuMode: Int = 0
        ): GameNetworkTuning {
            val explicitMtu = preferredMtuMode.takeIf { it == 1280 || it == 1400 || it == 1500 }
            val weakOrLowPing = lowBandwidthOverride || profileMode == com.example.data.preferences.GameProfileMode.LOW_PING
            if (weakOrLowPing) {
                val primary = if (preferredFastestDns != null &&
                    (preferredFastestDns == com.example.data.preferences.DnsProvider.CLOUDFLARE ||
                        preferredFastestDns == com.example.data.preferences.DnsProvider.GOOGLE)
                ) {
                    preferredFastestDns.ipAddress
                } else {
                    "1.1.1.1"
                }
                val secondary = if (primary == "1.1.1.1") "8.8.8.8" else "1.1.1.1"
                return GameNetworkTuning(
                    primaryDns = primary,
                    secondaryDns = secondary,
                    mtu = explicitMtu ?: 1280,
                    lowBandwidthMode = lowBandwidthOverride
                )
            }
            return when (profileMode) {
                com.example.data.preferences.GameProfileMode.BALANCED -> GameNetworkTuning(
                    primaryDns = preferredFastestDns?.ipAddress ?: "1.1.1.1",
                    secondaryDns = preferredFastestDns?.secondaryIp ?: "8.8.8.8",
                    mtu = explicitMtu ?: 1400,
                    lowBandwidthMode = false
                )
                com.example.data.preferences.GameProfileMode.BATTERY_SAVER -> GameNetworkTuning(
                    primaryDns = preferredFastestDns?.ipAddress ?: "94.140.14.14",
                    secondaryDns = "1.1.1.1",
                    mtu = explicitMtu ?: 1400,
                    lowBandwidthMode = true
                )
                com.example.data.preferences.GameProfileMode.LOW_PING -> GameNetworkTuning(
                    primaryDns = "1.1.1.1",
                    secondaryDns = "8.8.8.8",
                    mtu = explicitMtu ?: 1280,
                    lowBandwidthMode = false
                )
            }
        }

        @Volatile
        var isRunning: Boolean = false
            private set

        @Volatile
        var isWifiLocked: Boolean = false
            private set

        @Volatile
        var currentGamePackage: String = ""
            private set

        @Volatile
        var configGeneration: Long = 0L
            private set

        fun start(
            context: Context,
            gamePackage: String,
            gameName: String,
            whitelistPackages: List<String> = emptyList(),
            blockIpv6: Boolean = true,
            primaryDns: String = "1.1.1.1",
            secondaryDns: String = "8.8.8.8",
            mtu: Int = 1280,
            lowBandwidthMode: Boolean = false
        ) {
            if (prepare(context) != null) return
            val appCtx = context.applicationContext
            val intent = Intent(appCtx, GameNetworkVpnService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_GAME_PACKAGE, gamePackage)
                putExtra(EXTRA_GAME_NAME, gameName)
                putStringArrayListExtra(EXTRA_WHITELIST_PACKAGES, ArrayList(whitelistPackages.distinct()))
                putExtra(EXTRA_BLOCK_IPV6, blockIpv6)
                putExtra(EXTRA_PRIMARY_DNS, primaryDns)
                putExtra(EXTRA_SECONDARY_DNS, secondaryDns)
                putExtra(EXTRA_MTU, mtu)
                putExtra(EXTRA_LOW_BANDWIDTH_MODE, lowBandwidthMode)
            }
            runCatching {
                ContextCompat.startForegroundService(appCtx, intent)
            }.onFailure { err ->
                Log.w(TAG, "Unable to start GameNetworkVpnService", err)
            }
        }

        fun stop(context: Context) {
            if (!isRunning && !isWifiLocked) return
            val appCtx = context.applicationContext
            runCatching {
                val intent = Intent(appCtx, GameNetworkVpnService::class.java).apply {
                    action = ACTION_STOP
                }
                appCtx.startService(intent)
            }
        }
    }
}
