package com.example.vpn

import com.example.data.local.VpnProtocol
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class VpnConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    ERROR
}

data class VpnRuntimeState(
    val connectionState: VpnConnectionState = VpnConnectionState.DISCONNECTED,
    val connectedSinceMillis: Long = 0L,
    val activeProfileId: Long = 1L,
    val activeProfileName: String = "LDP Local Privacy Shield",
    val activeRegionLabel: String = "Lọc DNS DoH nội bộ • Giữ IP gốc",
    val activeProtocol: String = VpnProtocol.LOCAL_SHIELD.displayName,
    val activeServerPort: Int = 0,
    val activeCountryCode: String = "",
    val isLocalDnsOnly: Boolean = true,
    val virtualIp: String = "10.88.0.2",
    val dnsServer: String = "10.88.0.1",
    val fastestDnsLabel: String = "",
    val fastestDnsPingMs: Int = -1,
    val adsBlockedSession: Int = 0,
    val threatsBlockedSession: Int = 0,
    val queriesInspectedSession: Int = 0,
    val rxBytes: Long = 0L,
    val txBytes: Long = 0L,
    val rxSpeedBytesPerSec: Long = 0L,
    val txSpeedBytesPerSec: Long = 0L,
    val isQuickPaused: Boolean = false,
    val quickPauseRemainingSeconds: Int = 0,
    val sessionAppTrackerCounts: Map<String, Int> = emptyMap(),
    val isRotatingIp: Boolean = false,
    val splitTunnelPendingApply: Boolean = false,
    val isGameBoosterActive: Boolean = false,
    val boostedGamePackage: String = "",
    val boostedGameName: String = "",
    val gamePingMs: Int = -1,
    val gameJitterMs: Int = -1,
    val gamePingReductionMs: Int = 0,
    val gameDnsLabel: String = "",
    val isGameNetworkFirewallActive: Boolean = false,
    val isWifiLowLatencyLocked: Boolean = false,
    val gameFirewallBlockedPackets: Long = 0L,
    val publicWifiWarningOpen: Boolean = false,
    val vpnAutoOffRemainingSeconds: Int = 0,
    val activeGameProfileMode: String = "BALANCED",
    val errorMessage: String? = null
) {
    val estimatedDataSavedBytes: Long
        get() = adsBlockedSession * 55_000L + threatsBlockedSession * 28_000L
}

data class RecentDnsQueryLog(
    val domain: String,
    val categoryName: String,
    val blocked: Boolean,
    val appPackageName: String,
    val timestampMillis: Long
)

class VpnStateHolder {
    private val _state = MutableStateFlow(VpnRuntimeState())
    val state: StateFlow<VpnRuntimeState> = _state.asStateFlow()

    private val dnsLogLock = Any()
    private val recentDnsRingBuffer = ArrayDeque<RecentDnsQueryLog>(MAX_DNS_LOG_ENTRIES)

    fun recordDnsLogInMemory(
        domain: String,
        categoryName: String,
        blocked: Boolean,
        appPackageName: String = "",
        timestampMillis: Long = System.currentTimeMillis()
    ) {
        synchronized(dnsLogLock) {
            if (recentDnsRingBuffer.size >= MAX_DNS_LOG_ENTRIES) {
                recentDnsRingBuffer.removeFirst()
            }
            recentDnsRingBuffer.addLast(
                RecentDnsQueryLog(
                    domain = domain,
                    categoryName = categoryName,
                    blocked = blocked,
                    appPackageName = appPackageName,
                    timestampMillis = timestampMillis
                )
            )
        }
    }

    fun recentDnsLogsSnapshot(): List<RecentDnsQueryLog> {
        synchronized(dnsLogLock) {
            return recentDnsRingBuffer.toList()
        }
    }

    fun clearRecentDnsLogs() {
        synchronized(dnsLogLock) {
            recentDnsRingBuffer.clear()
        }
    }

    fun setConnecting(
        profileName: String,
        regionLabel: String,
        protocol: String,
        virtualIp: String,
        profileId: Long,
        isLocalDnsOnly: Boolean,
        isRotatingIp: Boolean = false,
        serverPort: Int = 0,
        countryCode: String = ""
    ) {
        _state.update {
            it.copy(
                connectionState = if (isRotatingIp) VpnConnectionState.CONNECTED else VpnConnectionState.CONNECTING,
                activeProfileId = profileId,
                activeProfileName = profileName,
                activeRegionLabel = regionLabel,
                activeProtocol = protocol,
                activeServerPort = serverPort,
                activeCountryCode = countryCode,
                isLocalDnsOnly = isLocalDnsOnly,
                virtualIp = virtualIp,
                rxBytes = if (isRotatingIp) it.rxBytes else 0L,
                txBytes = if (isRotatingIp) it.txBytes else 0L,
                isQuickPaused = false,
                quickPauseRemainingSeconds = 0,
                isRotatingIp = isRotatingIp,
                errorMessage = null
            )
        }
    }

    fun setConnected(dnsIp: String) {
        _state.update {
            val keepSessionStart = it.isRotatingIp && it.connectedSinceMillis > 0L
            it.copy(
                connectionState = VpnConnectionState.CONNECTED,
                connectedSinceMillis = if (keepSessionStart) it.connectedSinceMillis else System.currentTimeMillis(),
                dnsServer = dnsIp,
                adsBlockedSession = if (keepSessionStart) it.adsBlockedSession else 0,
                threatsBlockedSession = if (keepSessionStart) it.threatsBlockedSession else 0,
                queriesInspectedSession = if (keepSessionStart) it.queriesInspectedSession else 0,
                sessionAppTrackerCounts = if (keepSessionStart) it.sessionAppTrackerCounts else emptyMap(),
                rxBytes = 0L,
                txBytes = 0L,
                rxSpeedBytesPerSec = 0L,
                txSpeedBytesPerSec = 0L,
                isQuickPaused = false,
                quickPauseRemainingSeconds = 0,
                isRotatingIp = false,
                splitTunnelPendingApply = false,
                errorMessage = null
            )
        }
    }

    fun setDisconnected() {
        _state.update {
            it.copy(
                connectionState = VpnConnectionState.DISCONNECTED,
                connectedSinceMillis = 0L,
                rxBytes = 0L,
                txBytes = 0L,
                rxSpeedBytesPerSec = 0L,
                txSpeedBytesPerSec = 0L,
                isRotatingIp = false,
                splitTunnelPendingApply = false,
                errorMessage = null
            )
        }
    }

    fun setQuickPaused(remainingSeconds: Int) {
        _state.update {
            it.copy(
                connectionState = VpnConnectionState.DISCONNECTED,
                connectedSinceMillis = 0L,
                rxBytes = 0L,
                txBytes = 0L,
                rxSpeedBytesPerSec = 0L,
                txSpeedBytesPerSec = 0L,
                isQuickPaused = true,
                quickPauseRemainingSeconds = remainingSeconds.coerceAtLeast(0),
                isRotatingIp = false,
                errorMessage = null
            )
        }
    }

    fun clearQuickPause() {
        _state.update {
            it.copy(
                isQuickPaused = false,
                quickPauseRemainingSeconds = 0
            )
        }
    }

    fun setError(message: String) {
        _state.update {
            it.copy(
                connectionState = VpnConnectionState.ERROR,
                connectedSinceMillis = 0L,
                rxSpeedBytesPerSec = 0L,
                txSpeedBytesPerSec = 0L,
                isQuickPaused = false,
                quickPauseRemainingSeconds = 0,
                isRotatingIp = false,
                errorMessage = message
            )
        }
    }

    fun setRotatingIp(rotating: Boolean) {
        _state.update { it.copy(isRotatingIp = rotating) }
    }

    fun recordQueryAllowed() {
        _state.update { it.copy(queriesInspectedSession = it.queriesInspectedSession + 1) }
    }

    fun recordBlocked(isAd: Boolean, appPackageName: String = "") {
        _state.update { current ->
            val updatedAppCounts = if (appPackageName.isNotBlank()) {
                val mutable = current.sessionAppTrackerCounts.toMutableMap()
                mutable[appPackageName] = (mutable[appPackageName] ?: 0) + 1
                if (mutable.size > MAX_TRACKED_APP_COUNTS) {
                    val lowestKey = mutable.minByOrNull { it.value }?.key
                    if (lowestKey != null && lowestKey != appPackageName) {
                        mutable.remove(lowestKey)
                    }
                }
                mutable.toMap()
            } else {
                current.sessionAppTrackerCounts
            }
            current.copy(
                queriesInspectedSession = current.queriesInspectedSession + 1,
                adsBlockedSession = if (isAd) current.adsBlockedSession + 1 else current.adsBlockedSession,
                threatsBlockedSession = if (!isAd) current.threatsBlockedSession + 1 else current.threatsBlockedSession,
                sessionAppTrackerCounts = updatedAppCounts
            )
        }
    }

    fun updateTrafficStats(rxBytes: Long, txBytes: Long) {
        _state.update {
            if (it.rxBytes == rxBytes && it.txBytes == txBytes) it
            else it.copy(rxBytes = rxBytes, txBytes = txBytes)
        }
    }

    fun updateSpeedStats(rxBytesPerSec: Long, txBytesPerSec: Long) {
        val cleanRx = rxBytesPerSec.coerceAtLeast(0L)
        val cleanTx = txBytesPerSec.coerceAtLeast(0L)
        _state.update {
            if (it.rxSpeedBytesPerSec == cleanRx && it.txSpeedBytesPerSec == cleanTx) it
            else it.copy(rxSpeedBytesPerSec = cleanRx, txSpeedBytesPerSec = cleanTx)
        }
    }

    fun markSplitTunnelDirty() {
        _state.update {
            if (it.connectionState == VpnConnectionState.CONNECTED) {
                it.copy(splitTunnelPendingApply = true)
            } else {
                it
            }
        }
    }

    fun clearSplitTunnelDirty() {
        _state.update {
            if (it.splitTunnelPendingApply) it.copy(splitTunnelPendingApply = false) else it
        }
    }

    fun setGameBoosterState(
        active: Boolean,
        gamePackage: String = "",
        gameName: String = "",
        pingMs: Int = -1,
        jitterMs: Int = -1,
        pingReductionMs: Int = 0,
        dnsLabel: String = ""
    ) {
        _state.update {
            it.copy(
                isGameBoosterActive = active,
                boostedGamePackage = if (active) gamePackage else "",
                boostedGameName = if (active) gameName else "",
                gamePingMs = pingMs,
                gameJitterMs = jitterMs,
                gamePingReductionMs = if (active) pingReductionMs.coerceAtLeast(0) else 0,
                gameDnsLabel = dnsLabel
            )
        }
    }

    fun setGameNetworkFirewallState(
        active: Boolean,
        wifiLocked: Boolean,
        blockedPackets: Long = 0L
    ) {
        _state.update {
            it.copy(
                isGameNetworkFirewallActive = active,
                isWifiLowLatencyLocked = if (active) wifiLocked else false,
                gameFirewallBlockedPackets = if (active) blockedPackets.coerceAtLeast(0L) else 0L
            )
        }
    }

    fun clearGameBoosterState() {
        _state.update {
            it.copy(
                isGameBoosterActive = false,
                boostedGamePackage = "",
                boostedGameName = "",
                gamePingReductionMs = 0,
                isGameNetworkFirewallActive = false,
                isWifiLowLatencyLocked = false,
                gameFirewallBlockedPackets = 0L
            )
        }
    }

    fun setPublicWifiWarning(isOpenWifi: Boolean) {
        _state.update {
            if (it.publicWifiWarningOpen == isOpenWifi) it
            else it.copy(publicWifiWarningOpen = isOpenWifi)
        }
    }

    fun setFastestDns(label: String, pingMs: Int) {
        _state.update {
            it.copy(
                fastestDnsLabel = label,
                fastestDnsPingMs = pingMs
            )
        }
    }

    fun setVpnAutoOffRemaining(seconds: Int) {
        val clean = seconds.coerceAtLeast(0)
        _state.update {
            if (it.vpnAutoOffRemainingSeconds == clean) it
            else it.copy(vpnAutoOffRemainingSeconds = clean)
        }
    }

    fun setActiveGameProfileMode(modeName: String) {
        _state.update {
            if (it.activeGameProfileMode == modeName) it
            else it.copy(activeGameProfileMode = modeName)
        }
    }

    companion object {
        const val MAX_DNS_LOG_ENTRIES = 80
        const val MAX_TRACKED_APP_COUNTS = 80
    }
}
