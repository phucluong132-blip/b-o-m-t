package com.example.vpn

import android.os.SystemClock
import com.example.data.preferences.VpnMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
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
    DOT,
    UDP_53,
    TCP_53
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
    val failoverActive: Boolean = false,
    val strictFailClosedBlocked: Boolean = false,
    val captivePortalDetected: Boolean = false,
    val lockdownVpnDetected: Boolean = false,
    val dnsCacheSize: Int = 0,
    val networkCallbackActive: Boolean = false,
    val wgProfileId: String = "",
    val wgProfileName: String = "",
    val wgEndpoint: String = "",
    val wgLatestHandshakeMs: Long = 0L,
    val wgRxBytes: Long = 0L,
    val wgTxBytes: Long = 0L,
    val wgRxSpeedBps: Long = 0L,
    val wgTxSpeedBps: Long = 0L,
    val wgPeakRxSpeedBps: Long = 0L,
    val wgPeakTxSpeedBps: Long = 0L,
    val wgHandshakeWarning: Boolean = false,
    val wgSpeedHistoryRx: List<Long> = emptyList(),
    val wgSpeedHistoryTx: List<Long> = emptyList(),
    val bypassedAppsCount: Int = 0,
    val gameFocusRemainingSec: Int? = null,
    val isGamePaused: Boolean = false,
    val gamePausedRemainingSec: Int? = null,
    val isDnsPaused: Boolean = false,
    val dnsPausedRemainingSec: Int? = null,
    val privateDnsConflictActive: Boolean = false,
    val privateDnsConflictHost: String = "",
    val blockedAds: Long = 0L,
    val blockedGambling: Long = 0L,
    val blockedAdult: Long = 0L,
    val blockedPiracy: Long = 0L,
    val blockedPhishing: Long = 0L,
    val blockedDynamic: Long = 0L,
    val blockedCustom: Long = 0L,
    val totalQueries: Long = 0L,
    val receivedDnsPackets: Long = 0L,
    val droppedBackgroundPackets: Long = 0L,
    val droppedBgPerMin: Int = 0,
    val zeroDnsPacketWarning: Boolean = false,
    val cacheHits: Long = 0L,
    val networkQuality: NetworkQualityResult? = null,
    val diagnosticReport: MultiLayerDiagnosticReport? = null,
    val isMeasuringNetwork: Boolean = false,
    val isWaitingForNetwork: Boolean = false,
    val isRacingDns: Boolean = false,
    val lastDnsRaceSummary: String? = null,
    val isSystemVpnStuck: Boolean = false,
    val networkTransportLabel: String = "",
    val connectedSinceMs: Long = 0L,
    val sessionStartElapsedMs: Long = 0L,
    val errorMessage: String? = null
) {
    val totalBlocked: Long
        get() = blockedAds + blockedGambling + blockedAdult + blockedPiracy +
            blockedPhishing + blockedDynamic + blockedCustom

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
    private val dynamicCounter = AtomicLong(0L)
    private val customCounter = AtomicLong(0L)
    private val queryCounter = AtomicLong(0L)
    private val receivedDnsCounter = AtomicLong(0L)
    private val droppedBgCounter = AtomicLong(0L)
    private val cacheHitCounter = AtomicLong(0L)

    private val techEventLock = Any()
    private val recentTechEvents = ArrayDeque<String>(MAX_TECH_EVENTS)

    fun recordTechEvent(code: String) {
        if (code.isBlank()) return
        val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)
        val stamp = fmt.format(Date())
        synchronized(techEventLock) {
            if (recentTechEvents.size >= MAX_TECH_EVENTS) recentTechEvents.removeFirst()
            recentTechEvents.addLast("[$stamp] ${code.take(120)}")
        }
    }

    fun getRecentTechEvents(): List<String> = synchronized(techEventLock) {
        recentTechEvents.asReversed().toList()
    }

    fun setConnecting(mode: VpnMode, label: String = "") {
        recordTechEvent("VPN_CONNECTING_${mode.name}")
        _state.update {
            it.copy(
                status = VpnStatus.CONNECTING,
                activeMode = mode,
                activeDnsLabel = label,
                wgHandshakeWarning = false,
                strictFailClosedBlocked = false,
                errorMessage = null
            )
        }
    }

    private fun safeElapsedRealtimeMs(): Long =
        runCatching { SystemClock.elapsedRealtime() }.getOrElse { System.nanoTime() / 1_000_000L }

    fun setDnsFilterConnected(
        dnsIp: String,
        dnsLabel: String,
        transport: DnsTransport,
        bypassedCount: Int = 0
    ) {
        resetSessionCounters()
        recordTechEvent("VPN_CONNECTED_DNS_${transport.name}")
        _state.update {
            it.copy(
                status = VpnStatus.CONNECTED,
                activeMode = VpnMode.DNS_FILTER,
                activeDnsIp = dnsIp,
                activeDnsLabel = dnsLabel,
                activeTransport = transport,
                failoverActive = false,
                strictFailClosedBlocked = false,
                wgProfileId = "",
                wgProfileName = "",
                wgEndpoint = "",
                wgLatestHandshakeMs = 0L,
                wgRxBytes = 0L,
                wgTxBytes = 0L,
                wgRxSpeedBps = 0L,
                wgTxSpeedBps = 0L,
                wgPeakRxSpeedBps = 0L,
                wgPeakTxSpeedBps = 0L,
                wgHandshakeWarning = false,
                bypassedAppsCount = bypassedCount,
                gameFocusRemainingSec = null,
                isDnsPaused = false,
                dnsPausedRemainingSec = null,
                connectedSinceMs = System.currentTimeMillis(),
                sessionStartElapsedMs = safeElapsedRealtimeMs(),
                errorMessage = null
            )
        }
    }

    fun setGameFocusConnected(bypassedCount: Int, remainingSec: Int? = null) {
        resetSessionCounters()
        recordTechEvent("VPN_CONNECTED_GAME_FOCUS")
        _state.update {
            it.copy(
                status = VpnStatus.CONNECTED,
                activeMode = VpnMode.GAME_FOCUS,
                activeDnsIp = "",
                activeDnsLabel = "",
                activeTransport = DnsTransport.NONE,
                failoverActive = false,
                strictFailClosedBlocked = false,
                wgProfileId = "",
                wgProfileName = "",
                wgEndpoint = "",
                wgLatestHandshakeMs = 0L,
                wgRxBytes = 0L,
                wgTxBytes = 0L,
                wgRxSpeedBps = 0L,
                wgTxSpeedBps = 0L,
                wgPeakRxSpeedBps = 0L,
                wgPeakTxSpeedBps = 0L,
                wgHandshakeWarning = false,
                wgSpeedHistoryRx = emptyList(),
                wgSpeedHistoryTx = emptyList(),
                bypassedAppsCount = bypassedCount,
                gameFocusRemainingSec = remainingSec,
                isGamePaused = false,
                gamePausedRemainingSec = null,
                isDnsPaused = false,
                dnsPausedRemainingSec = null,
                connectedSinceMs = System.currentTimeMillis(),
                sessionStartElapsedMs = safeElapsedRealtimeMs(),
                errorMessage = null
            )
        }
    }

    fun setGameFocusRemainingSec(remainingSec: Int?) {
        _state.update { it.copy(gameFocusRemainingSec = remainingSec) }
    }

    fun setGamePausedState(paused: Boolean, remainingSec: Int?) {
        _state.update {
            it.copy(
                isGamePaused = paused,
                gamePausedRemainingSec = if (paused) remainingSec else null
            )
        }
    }

    fun setDnsPausedState(paused: Boolean, remainingSec: Int?) {
        _state.update {
            it.copy(
                isDnsPaused = paused,
                dnsPausedRemainingSec = if (paused) remainingSec else null
            )
        }
    }

    fun setPrivateDnsConflict(active: Boolean, host: String = "") {
        _state.update {
            it.copy(
                privateDnsConflictActive = active,
                privateDnsConflictHost = if (active) host.trim() else ""
            )
        }
    }

    fun setCaptivePortalDetected(detected: Boolean) {
        if (detected && !_state.value.captivePortalDetected) {
            recordTechEvent("CAPTIVE_PORTAL_DETECTED")
        }
        _state.update { it.copy(captivePortalDetected = detected) }
    }

    fun setLockdownVpnDetected(detected: Boolean) {
        if (detected && !_state.value.lockdownVpnDetected) {
            recordTechEvent("LOCKDOWN_VPN_DETECTED")
        }
        _state.update { it.copy(lockdownVpnDetected = detected) }
    }

    fun setStrictFailClosedBlocked(blocked: Boolean) {
        if (blocked && !_state.value.strictFailClosedBlocked) {
            recordTechEvent("STRICT_FAIL_CLOSED_TRIGGERED")
        }
        _state.update { it.copy(strictFailClosedBlocked = blocked) }
    }

    fun setHealthTelemetry(cacheSize: Int, callbackActive: Boolean) {
        _state.update { it.copy(dnsCacheSize = cacheSize, networkCallbackActive = callbackActive) }
    }

    fun setWireGuardConnected(
        endpoint: String,
        dnsDisplay: String,
        bypassedCount: Int = 0,
        profileId: String = "",
        profileName: String = ""
    ) {
        resetSessionCounters()
        recordTechEvent("VPN_CONNECTED_WIREGUARD")
        _state.update {
            it.copy(
                status = VpnStatus.CONNECTED,
                activeMode = VpnMode.WIREGUARD,
                activeDnsIp = dnsDisplay,
                activeDnsLabel = profileName.ifBlank { "WireGuard" },
                activeTransport = DnsTransport.NONE,
                failoverActive = false,
                strictFailClosedBlocked = false,
                wgProfileId = profileId,
                wgProfileName = profileName,
                wgEndpoint = endpoint,
                wgLatestHandshakeMs = 0L,
                wgRxBytes = 0L,
                wgTxBytes = 0L,
                wgRxSpeedBps = 0L,
                wgTxSpeedBps = 0L,
                wgPeakRxSpeedBps = 0L,
                wgPeakTxSpeedBps = 0L,
                wgHandshakeWarning = false,
                wgSpeedHistoryRx = emptyList(),
                wgSpeedHistoryTx = emptyList(),
                bypassedAppsCount = bypassedCount,
                gameFocusRemainingSec = null,
                isGamePaused = false,
                gamePausedRemainingSec = null,
                isDnsPaused = false,
                dnsPausedRemainingSec = null,
                connectedSinceMs = System.currentTimeMillis(),
                sessionStartElapsedMs = safeElapsedRealtimeMs(),
                errorMessage = null
            )
        }
    }

    fun updateDnsRuntime(
        dnsIp: String,
        dnsLabel: String,
        transport: DnsTransport,
        failoverActive: Boolean = false
    ) {
        _state.update {
            it.copy(
                activeDnsIp = dnsIp,
                activeDnsLabel = dnsLabel,
                activeTransport = transport,
                failoverActive = failoverActive,
                strictFailClosedBlocked = false
            )
        }
    }

    fun updateWireGuardStats(
        latestHandshakeMs: Long,
        rxBytes: Long,
        txBytes: Long,
        handshakeWarning: Boolean,
        rxSpeedBps: Long = 0L,
        txSpeedBps: Long = 0L
    ) {
        val safeRx = rxSpeedBps.coerceAtLeast(0L)
        val safeTx = txSpeedBps.coerceAtLeast(0L)
        _state.update {
            it.copy(
                wgLatestHandshakeMs = latestHandshakeMs,
                wgRxBytes = rxBytes,
                wgTxBytes = txBytes,
                wgRxSpeedBps = safeRx,
                wgTxSpeedBps = safeTx,
                wgPeakRxSpeedBps = maxOf(it.wgPeakRxSpeedBps, safeRx),
                wgPeakTxSpeedBps = maxOf(it.wgPeakTxSpeedBps, safeTx),
                wgHandshakeWarning = handshakeWarning,
                wgSpeedHistoryRx = (it.wgSpeedHistoryRx + safeRx).takeLast(MAX_SPARKLINE_SAMPLES),
                wgSpeedHistoryTx = (it.wgSpeedHistoryTx + safeTx).takeLast(MAX_SPARKLINE_SAMPLES)
            )
        }
    }

    fun recordDnsPacketReceived() {
        val count = receivedDnsCounter.incrementAndGet()
        if (count <= 20L || count % 5L == 0L) {
            _state.update { it.copy(receivedDnsPackets = count, zeroDnsPacketWarning = false) }
        }
    }

    fun recordBackgroundPacketDropped() {
        val count = droppedBgCounter.incrementAndGet()
        if (count <= 20L || count % 10L == 0L) {
            val nowElapsed = safeElapsedRealtimeMs()
            _state.update { cur ->
                val rate = computeDropsPerMinute(count, cur.sessionStartElapsedMs, nowElapsed)
                cur.copy(droppedBackgroundPackets = count, droppedBgPerMin = rate)
            }
        }
    }

    fun setZeroDnsPacketWarning(show: Boolean) {
        _state.update { it.copy(zeroDnsPacketWarning = show) }
    }

    fun recordQuery(cacheHit: Boolean = false) {
        val total = queryCounter.incrementAndGet()
        val hits = if (cacheHit) cacheHitCounter.incrementAndGet() else cacheHitCounter.get()
        if (total <= 20L || total % 3L == 0L) {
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
            BlockCategory.DYNAMIC_LIST -> dynamicCounter.incrementAndGet()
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
                blockedDynamic = dynamicCounter.get(),
                blockedCustom = customCounter.get(),
                totalQueries = queryCounter.get(),
                receivedDnsPackets = receivedDnsCounter.get(),
                droppedBackgroundPackets = droppedBgCounter.get(),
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

    fun setDiagnosticReport(report: MultiLayerDiagnosticReport?) {
        _state.update {
            it.copy(
                diagnosticReport = report,
                networkQuality = report?.let { r ->
                    NetworkQualityResult(
                        targetDns = r.targetDnsIp,
                        avgLatencyMs = r.avgLatencyMs,
                        jitterMs = r.jitterMs,
                        packetLossPercent = r.packetLossPercent,
                        responded = r.responded,
                        verdictVi = r.verdictVi,
                        measuredAtMs = r.measuredAtMs
                    )
                } ?: it.networkQuality,
                isMeasuringNetwork = false
            )
        }
    }

    fun setWaitingForNetwork(waiting: Boolean) {
        _state.update { it.copy(isWaitingForNetwork = waiting) }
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
        recordTechEvent("VPN_DISCONNECTED")
        _state.update {
            it.copy(
                status = VpnStatus.DISCONNECTED,
                activeMode = null,
                activeTransport = DnsTransport.NONE,
                failoverActive = false,
                strictFailClosedBlocked = false,
                wgProfileId = "",
                wgProfileName = "",
                wgEndpoint = "",
                wgLatestHandshakeMs = 0L,
                wgRxBytes = 0L,
                wgTxBytes = 0L,
                wgRxSpeedBps = 0L,
                wgTxSpeedBps = 0L,
                wgPeakRxSpeedBps = 0L,
                wgPeakTxSpeedBps = 0L,
                wgHandshakeWarning = false,
                wgSpeedHistoryRx = emptyList(),
                wgSpeedHistoryTx = emptyList(),
                bypassedAppsCount = 0,
                gameFocusRemainingSec = null,
                isGamePaused = false,
                gamePausedRemainingSec = null,
                isDnsPaused = false,
                dnsPausedRemainingSec = null,
                isWaitingForNetwork = false,
                connectedSinceMs = 0L,
                sessionStartElapsedMs = 0L,
                errorMessage = null
            )
        }
    }

    fun setError(message: String) {
        recordTechEvent("VPN_ERROR")
        _state.update {
            it.copy(
                status = VpnStatus.ERROR,
                wgHandshakeWarning = false,
                gameFocusRemainingSec = null,
                isDnsPaused = false,
                dnsPausedRemainingSec = null,
                errorMessage = message,
                connectedSinceMs = 0L,
                sessionStartElapsedMs = 0L
            )
        }
    }

    private fun resetSessionCounters() {
        adsCounter.set(0L)
        gamblingCounter.set(0L)
        adultCounter.set(0L)
        piracyCounter.set(0L)
        phishingCounter.set(0L)
        dynamicCounter.set(0L)
        customCounter.set(0L)
        queryCounter.set(0L)
        receivedDnsCounter.set(0L)
        droppedBgCounter.set(0L)
        cacheHitCounter.set(0L)
        _state.update {
            it.copy(
                blockedAds = 0L,
                blockedGambling = 0L,
                blockedAdult = 0L,
                blockedPiracy = 0L,
                blockedPhishing = 0L,
                blockedDynamic = 0L,
                blockedCustom = 0L,
                totalQueries = 0L,
                receivedDnsPackets = 0L,
                droppedBackgroundPackets = 0L,
                droppedBgPerMin = 0,
                zeroDnsPacketWarning = false,
                cacheHits = 0L
            )
        }
    }

    companion object {
        private const val MAX_TECH_EVENTS = 10
        const val MAX_SPARKLINE_SAMPLES = 24

        /** Safe monotonic drop-rate calculator (packets/min). Never returns NaN or negative values. */
        fun computeDropsPerMinute(
            droppedPackets: Long,
            sessionStartElapsedMs: Long,
            nowElapsedMs: Long
        ): Int {
            if (droppedPackets <= 0L || sessionStartElapsedMs <= 0L) return 0
            val elapsedMs = (nowElapsedMs - sessionStartElapsedMs).coerceAtLeast(1000L)
            val rate = (droppedPackets.toDouble() * 60_000.0) / elapsedMs.toDouble()
            return if (rate.isFinite() && rate >= 0.0) rate.toInt().coerceAtMost(999_999) else 0
        }
    }
}
