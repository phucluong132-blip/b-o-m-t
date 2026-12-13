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
    val activeProfileName: String = "Aegis Local Privacy Shield",
    val activeRegionLabel: String = "Lọc DNS DoH nội bộ • Giữ IP gốc",
    val activeProtocol: String = VpnProtocol.LOCAL_SHIELD.displayName,
    val isLocalDnsOnly: Boolean = true,
    val virtualIp: String = "10.88.0.2",
    val dnsServer: String = "10.88.0.1",
    val adsBlockedSession: Int = 0,
    val threatsBlockedSession: Int = 0,
    val queriesInspectedSession: Int = 0,
    val rxBytes: Long = 0L,
    val txBytes: Long = 0L,
    val isRotatingIp: Boolean = false,
    val splitTunnelPendingApply: Boolean = false,
    val errorMessage: String? = null
)

class VpnStateHolder {
    private val _state = MutableStateFlow(VpnRuntimeState())
    val state: StateFlow<VpnRuntimeState> = _state.asStateFlow()

    fun setConnecting(
        profileName: String,
        regionLabel: String,
        protocol: String,
        virtualIp: String,
        profileId: Long,
        isLocalDnsOnly: Boolean,
        isRotatingIp: Boolean = false
    ) {
        _state.update {
            it.copy(
                connectionState = if (isRotatingIp) VpnConnectionState.CONNECTED else VpnConnectionState.CONNECTING,
                activeProfileId = profileId,
                activeProfileName = profileName,
                activeRegionLabel = regionLabel,
                activeProtocol = protocol,
                isLocalDnsOnly = isLocalDnsOnly,
                virtualIp = virtualIp,
                rxBytes = if (isRotatingIp) it.rxBytes else 0L,
                txBytes = if (isRotatingIp) it.txBytes else 0L,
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
                rxBytes = 0L,
                txBytes = 0L,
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
                isRotatingIp = false,
                splitTunnelPendingApply = false,
                errorMessage = null
            )
        }
    }

    fun setError(message: String) {
        _state.update {
            it.copy(
                connectionState = VpnConnectionState.ERROR,
                connectedSinceMillis = 0L,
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

    fun recordBlocked(isAd: Boolean) {
        _state.update {
            it.copy(
                queriesInspectedSession = it.queriesInspectedSession + 1,
                adsBlockedSession = if (isAd) it.adsBlockedSession + 1 else it.adsBlockedSession,
                threatsBlockedSession = if (!isAd) it.threatsBlockedSession + 1 else it.threatsBlockedSession
            )
        }
    }

    fun updateTrafficStats(rxBytes: Long, txBytes: Long) {
        _state.update { it.copy(rxBytes = rxBytes, txBytes = txBytes) }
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
}
