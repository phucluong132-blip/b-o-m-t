package com.example.vpn

import com.example.data.preferences.VpnMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicLong

enum class VpnStatus {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    ERROR
}

enum class DnsTransport {
    NONE,
    DOH,
    UDP_53
}

data class NetworkQualityResult(
    val targetDns: String,
    val avgLatencyMs: Int?,
    val jitterMs: Int?,
    val packetLossPercent: Int,
    val responded: Boolean,
    val verdictVi: String = "",
    val measuredAtMs: Long = System.currentTimeMillis()
)

data class VpnRuntimeState(
    val status: VpnStatus = VpnStatus.DISCONNECTED,
    val activeMode: VpnMode? = null,
    val activeDnsIp: String = "",
    val activeDnsLabel: String = "",
    val activeTransport: DnsTransport = DnsTransport.NONE,
    val wgEndpoint: String = "",
    val wgLatestHandshakeMs: Long = 0L,
    val wgRxBytes: Long = 0L,
    val wgTxBytes: Long = 0L,
    val wgHandshakeWarning: Boolean = false,
    val bypassedAppsCount: Int = 0,
    val gameFocusRemainingSec: Int? = null,
    val blockedAds: Long = 0L,
    val blockedGambling: Long = 0L,
    val blockedAdult: Long = 0L,
    val blockedPiracy: Long = 0L,
    val blockedPhishing: Long = 0L,
    val blockedCustom: Long = 0L,
    val totalQueries: Long = 0L,
    val cacheHits: Long = 0L,
    val networkQuality: NetworkQualityResult? = null,
    val isMeasuringNetwork: Boolean = false,
    val isRacingDns: Boolean = false,
    val lastDnsRaceSummary: String? = null,
    val isSystemVpnStuck: Boolean = false,
    val networkTransportLabel: String = "",
    val connectedSinceMs: Long = 0L,
    val errorMessage: String? = null
) {
    val totalBlocked: Long
        get() = blockedAds + blockedGambling + blockedAdult + blockedPiracy + blockedPhishing + blockedCustom

    val isActive: Boolean
        get() = status == VpnStatus.CONNECTED || status == VpnStatus.CONNECTING
}

class VpnStateHolder {
    private val _state = MutableStateFlow(VpnRuntimeState())
    val state: StateFlow<VpnRuntimeState> = _state.asStateFlow()

    private val adsCounter = AtomicLong(0L)
    private val gamblingCounter = AtomicLong(0L)
    private val adultCounter = AtomicLong(0L)
    private val piracyCounter = AtomicLong(0L)
    private val phishingCounter = AtomicLong(0L)
    private val customCounter = AtomicLong(0L)
    private val queryCounter = AtomicLong(0L)
    private val cacheHitCounter = AtomicLong(0L)

    fun setConnecting(mode: VpnMode, label: String = "") {
        _state.update {
            it.copy(
                status = VpnStatus.CONNECTING,
                activeMode = mode,
                activeDnsLabel = label,
                wgHandshakeWarning = false,
                errorMessage = null
            )
        }
    }

    fun setDnsFilterConnected(
        dnsIp: String,
        dnsLabel: String,
        transport: DnsTransport,
        bypassedCount: Int = 0
    ) {
        resetSessionCounters()
        _state.update {
            it.copy(
                status = VpnStatus.CONNECTED,
                activeMode = VpnMode.DNS_FILTER,
                activeDnsIp = dnsIp,
                activeDnsLabel = dnsLabel,
                activeTransport = transport,
                wgEndpoint = "",
                wgLatestHandshakeMs = 0L,
                wgRxBytes = 0L,
                wgTxBytes = 0L,
                wgHandshakeWarning = false,
                bypassedAppsCount = bypassedCount,
                gameFocusRemainingSec = null,
                connectedSinceMs = System.currentTimeMillis(),
                errorMessage = null
            )
        }
    }

    fun setGameFocusConnected(bypassedCount: Int, remainingSec: Int? = null) {
        resetSessionCounters()
        _state.update {
            it.copy(
                status = VpnStatus.CONNECTED,
                activeMode = VpnMode.GAME_FOCUS,
                activeDnsIp = "",
                activeDnsLabel = "",
                activeTransport = DnsTransport.NONE,
                wgEndpoint = "",
                wgLatestHandshakeMs = 0L,
                wgRxBytes = 0L,
                wgTxBytes = 0L,
                wgHandshakeWarning = false,
                bypassedAppsCount = bypassedCount,
                gameFocusRemainingSec = remainingSec,
                connectedSinceMs = System.currentTimeMillis(),
                errorMessage = null
            )
        }
    }

    fun setGameFocusRemainingSec(remainingSec: Int?) {
        _state.update { it.copy(gameFocusRemainingSec = remainingSec) }
    }

    fun setWireGuardConnected(
        endpoint: String,
        dnsDisplay: String,
        bypassedCount: Int = 0
    ) {
        resetSessionCounters()
        _state.update {
            it.copy(
                status = VpnStatus.CONNECTED,
                activeMode = VpnMode.WIREGUARD,
                activeDnsIp = dnsDisplay,
                activeDnsLabel = "WireGuard",
                activeTransport = DnsTransport.NONE,
                wgEndpoint = endpoint,
                wgLatestHandshakeMs = 0L,
                wgRxBytes = 0L,
                wgTxBytes = 0L,
                wgHandshakeWarning = false,
                bypassedAppsCount = bypassedCount,
                gameFocusRemainingSec = null,
                connectedSinceMs = System.currentTimeMillis(),
                errorMessage = null
            )
        }
    }

    fun updateDnsRuntime(dnsIp: String, dnsLabel: String, transport: DnsTransport) {
        _state.update {
            it.copy(
                activeDnsIp = dnsIp,
                activeDnsLabel = dnsLabel,
                activeTransport = transport
            )
        }
    }

    fun updateWireGuardStats(
        latestHandshakeMs: Long,
        rxBytes: Long,
        txBytes: Long,
        handshakeWarning: Boolean
    ) {
        _state.update {
            it.copy(
                wgLatestHandshakeMs = latestHandshakeMs,
                wgRxBytes = rxBytes,
                wgTxBytes = txBytes,
                wgHandshakeWarning = handshakeWarning
            )
        }
    }

    fun recordQuery(cacheHit: Boolean = false) {
        val total = queryCounter.incrementAndGet()
        val hits = if (cacheHit) cacheHitCounter.incrementAndGet() else cacheHitCounter.get()
        if (total == 1L || total % 5L == 0L) {
            _state.update { it.copy(totalQueries = total, cacheHits = hits) }
        }
    }

    fun recordBlocked(category: BlockCategory) {
        when (category) {
            BlockCategory.ADS_TRACKERS -> adsCounter.incrementAndGet()
            BlockCategory.GAMBLING -> gamblingCounter.incrementAndGet()
            BlockCategory.ADULT_NSFW -> adultCounter.incrementAndGet()
            BlockCategory.PIRACY_SPAM -> piracyCounter.incrementAndGet()
            BlockCategory.PHISHING_MALWARE -> phishingCounter.incrementAndGet()
            BlockCategory.CUSTOM -> customCounter.incrementAndGet()
            BlockCategory.NONE -> return
        }
        syncCounters()
    }

    fun syncCounters() {
        _state.update {
            it.copy(
                blockedAds = adsCounter.get(),
                blockedGambling = gamblingCounter.get(),
                blockedAdult = adultCounter.get(),
                blockedPiracy = piracyCounter.get(),
                blockedPhishing = phishingCounter.get(),
                blockedCustom = customCounter.get(),
                totalQueries = queryCounter.get(),
                cacheHits = cacheHitCounter.get()
            )
        }
    }

    fun setNetworkTransportLabel(label: String) {
        _state.update { it.copy(networkTransportLabel = label) }
    }

    fun setMeasuringNetwork(measuring: Boolean) {
        _state.update { it.copy(isMeasuringNetwork = measuring) }
    }

    fun setNetworkQuality(result: NetworkQualityResult?) {
        _state.update { it.copy(networkQuality = result, isMeasuringNetwork = false) }
    }

    fun setRacingDns(racing: Boolean) {
        _state.update { it.copy(isRacingDns = racing) }
    }

    fun setDnsRaceResult(summary: String?) {
        _state.update { it.copy(lastDnsRaceSummary = summary, isRacingDns = false) }
    }

    fun setSystemVpnStuck(stuck: Boolean) {
        _state.update { it.copy(isSystemVpnStuck = stuck) }
    }

    fun setDisconnected() {
        _state.update {
            it.copy(
                status = VpnStatus.DISCONNECTED,
                activeMode = null,
                activeTransport = DnsTransport.NONE,
                wgEndpoint = "",
                wgLatestHandshakeMs = 0L,
                wgRxBytes = 0L,
                wgTxBytes = 0L,
                wgHandshakeWarning = false,
                bypassedAppsCount = 0,
                gameFocusRemainingSec = null,
                connectedSinceMs = 0L,
                errorMessage = null
            )
        }
    }

    fun setError(message: String) {
        _state.update {
            it.copy(
                status = VpnStatus.ERROR,
                wgHandshakeWarning = false,
                gameFocusRemainingSec = null,
                errorMessage = message,
                connectedSinceMs = 0L
            )
        }
    }

    private fun resetSessionCounters() {
        adsCounter.set(0L)
        gamblingCounter.set(0L)
        adultCounter.set(0L)
        piracyCounter.set(0L)
        phishingCounter.set(0L)
        customCounter.set(0L)
        queryCounter.set(0L)
        cacheHitCounter.set(0L)
        _state.update {
            it.copy(
                blockedAds = 0L,
                blockedGambling = 0L,
                blockedAdult = 0L,
                blockedPiracy = 0L,
                blockedPhishing = 0L,
                blockedCustom = 0L,
                totalQueries = 0L,
                cacheHits = 0L
            )
        }
    }
}
