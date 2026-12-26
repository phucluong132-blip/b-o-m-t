package com.example.vpn

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import com.example.data.preferences.DnsProtocol
import com.example.data.preferences.DnsProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory
import kotlin.math.abs

enum class Ipv6Status(val labelVi: String) {
    GOOD("Hỗ trợ tốt"),
    BROKEN_ROUTE("Có IPv6 nhưng lỗi đường đi (dễ lag)"),
    IPV4_ONLY("Chỉ IPv4")
}

data class MultiLayerDiagnosticReport(
    val networkTypeLabel: String,
    val linkInfoLabel: String,
    val gatewayLabel: String,
    val targetDnsIp: String,
    val targetDnsLabel: String,
    val avgLatencyMs: Int?,
    val minLatencyMs: Int?,
    val maxLatencyMs: Int?,
    val jitterMs: Int?,
    val packetLossPercent: Int,
    val responded: Boolean,
    val udpLatencyMs: Int?,
    val dohLatencyMs: Int?,
    val dotLatencyMs: Int?,
    val recommendedProtocol: DnsProtocol?,
    val ipv6Status: Ipv6Status,
    val verdictVi: String,
    val measuredAtMs: Long = System.currentTimeMillis()
)

/**
 * Real, bounded (<= 6s total, <= 1.5s per step), non-blocking multi-layer network diagnostics.
 * Zero fake telemetry and zero location permissions required.
 */
object NetworkDiagnostics {

    private const val STEP_TIMEOUT_MS = 1500
    private const val TOTAL_TIMEOUT_MS = 6000L
    private const val IPV6_TEST_HOST = "2606:4700:4700::1111"
    private val DOH_MEDIA_TYPE = "application/dns-message".toMediaType()

    private data class UnderlyingInfo(
        val typeLabel: String,
        val linkInfo: String,
        val gatewayLabel: String,
        val hasGlobalIpv6: Boolean
    )

    suspend fun runFullDiagnostics(
        context: Context,
        provider: DnsProvider,
        protectUdp: (java.net.DatagramSocket) -> Boolean = { true },
        protectTcp: (Socket) -> Boolean = { true }
    ): MultiLayerDiagnosticReport = withContext(Dispatchers.IO) {
        val result = withTimeoutOrNull(TOTAL_TIMEOUT_MS) {
            val info = readUnderlyingInfo(context)

            val qualityDeferred = async {
                measureSixProbeStats(provider.primaryIp, protectUdp)
            }
            val protocolDeferred = async {
                compareProtocols(provider, protectUdp, protectTcp)
            }
            val ipv6Deferred = async {
                if (!info.hasGlobalIpv6) Ipv6Status.IPV4_ONLY else probeIpv6Route(protectTcp)
            }

            val stats = qualityDeferred.await()
            val protoMap = protocolDeferred.await()
            val ipv6 = ipv6Deferred.await()

            val recommended = protoMap.entries
                .filter { it.value != null }
                .minByOrNull { it.value!! }
                ?.key

            val verdict = buildDiagnosticVerdict(
                responded = stats.responded,
                avgLatencyMs = stats.avgLatencyMs,
                jitterMs = stats.jitterMs,
                packetLossPercent = stats.packetLossPercent,
                recommendedProtocol = recommended,
                ipv6Status = ipv6
            )

            MultiLayerDiagnosticReport(
                networkTypeLabel = info.typeLabel,
                linkInfoLabel = info.linkInfo,
                gatewayLabel = info.gatewayLabel,
                targetDnsIp = provider.primaryIp,
                targetDnsLabel = provider.label,
                avgLatencyMs = stats.avgLatencyMs,
                minLatencyMs = stats.minLatencyMs,
                maxLatencyMs = stats.maxLatencyMs,
                jitterMs = stats.jitterMs,
                packetLossPercent = stats.packetLossPercent,
                responded = stats.responded,
                udpLatencyMs = protoMap[DnsProtocol.UDP],
                dohLatencyMs = protoMap[DnsProtocol.DOH],
                dotLatencyMs = protoMap[DnsProtocol.DOT],
                recommendedProtocol = recommended,
                ipv6Status = ipv6,
                verdictVi = verdict
            )
        }
        result ?: MultiLayerDiagnosticReport(
            networkTypeLabel = "Không xác định",
            linkInfoLabel = "Hết thời gian chẩn đoán",
            gatewayLabel = "Ẩn bởi HĐH",
            targetDnsIp = provider.primaryIp,
            targetDnsLabel = provider.label,
            avgLatencyMs = null,
            minLatencyMs = null,
            maxLatencyMs = null,
            jitterMs = null,
            packetLossPercent = 100,
            responded = false,
            udpLatencyMs = null,
            dohLatencyMs = null,
            dotLatencyMs = null,
            recommendedProtocol = null,
            ipv6Status = Ipv6Status.IPV4_ONLY,
            verdictVi = "Chẩn đoán quá hạn (6 giây) — kiểm tra sóng hoặc đổi mạng Wi-Fi ↔ 4G/5G."
        )
    }

    private fun readUnderlyingInfo(context: Context): UnderlyingInfo {
        val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return UnderlyingInfo("Không rõ", "Không có ConnectivityManager", "Ẩn bởi HĐH", false)
        return runCatching {
            val monitor = VpnNetworkMonitor(context, requireNonVpnRequest = true) {}
            val network = monitor.findBestNonVpnNetwork()
            val caps = if (network != null) cm.getNetworkCapabilities(network) else null
            val props = if (network != null) cm.getLinkProperties(network) else null

            val typeLabel = when {
                caps == null -> "Mất mạng nền"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Di động (4G/5G)"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                else -> "Khác"
            }

            val linkInfo = buildString {
                if (caps != null) {
                    val downMbps = caps.linkDownstreamBandwidthKbps / 1000
                    val upMbps = caps.linkUpstreamBandwidthKbps / 1000
                    if (downMbps > 0) append("Ước tính ~${downMbps}↓ / ${upMbps}↑ Mbps")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val dbm = caps.signalStrength
                        if (dbm != Int.MIN_VALUE && dbm < 0) {
                            if (isNotEmpty()) append(" • ")
                            append("Tín hiệu $dbm dBm")
                        }
                    }
                }
            }.ifBlank { "Ẩn bởi HĐH" }

            val gateway = props?.routes
                ?.firstOrNull { it.isDefaultRoute && it.gateway != null && !it.gateway!!.isAnyLocalAddress }
                ?.gateway
                ?.hostAddress
                ?.takeIf { it.isNotBlank() }
                ?: "Ẩn bởi HĐH"

            val hasGlobalV6 = props?.linkAddresses?.any { la ->
                val addr = la.address
                addr is Inet6Address && !addr.isLinkLocalAddress && !addr.isLoopbackAddress && !addr.isSiteLocalAddress
            } == true

            UnderlyingInfo(typeLabel, linkInfo, gateway, hasGlobalV6)
        }.getOrDefault(UnderlyingInfo("Khác", "Ẩn bởi HĐH", "Ẩn bởi HĐH", false))
    }

    private data class SixProbeStats(
        val avgLatencyMs: Int?,
        val minLatencyMs: Int?,
        val maxLatencyMs: Int?,
        val jitterMs: Int?,
        val packetLossPercent: Int,
        val responded: Boolean
    )

    private fun measureSixProbeStats(
        targetIp: String,
        protectUdp: (java.net.DatagramSocket) -> Boolean
    ): SixProbeStats {
        val count = 6
        val samples = ArrayList<Int>(count)
        for (i in 0 until count) {
            val txId = ((System.nanoTime().toInt() xor (i * 7919)) and 0xFFFF)
            val query = FastDnsProbe.buildProbeQueryPacket(txId, "one.one.one.one")
            val startNs = System.nanoTime()
            val reply = FastDnsProbe.resolveUdpWithRace(
                dnsPayload = query,
                expectedTxId = txId,
                candidates = listOf(targetIp),
                networkKind = NetworkKind.OTHER,
                protectSocket = protectUdp,
                timeoutMs = STEP_TIMEOUT_MS
            )
            if (reply != null) {
                val ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs).toInt().coerceAtLeast(1)
                samples.add(ms)
            }
        }
        val lossPct = (((count - samples.size) * 100.0) / count).toInt().coerceIn(0, 100)
        if (samples.isEmpty()) {
            return SixProbeStats(null, null, null, null, 100, false)
        }
        val avg = (samples.sum().toDouble() / samples.size).toInt()
        val jitter = if (samples.size >= 2) {
            var diffSum = 0
            for (i in 1 until samples.size) diffSum += abs(samples[i] - samples[i - 1])
            (diffSum.toDouble() / (samples.size - 1)).toInt()
        } else {
            0
        }
        return SixProbeStats(avg, samples.minOrNull(), samples.maxOrNull(), jitter, lossPct, true)
    }

    private suspend fun compareProtocols(
        provider: DnsProvider,
        protectUdp: (java.net.DatagramSocket) -> Boolean,
        protectTcp: (Socket) -> Boolean
    ): Map<DnsProtocol, Int?> = coroutineScope {
        val udpJob = async {
            val txId = (System.nanoTime().toInt() and 0xFFFF)
            val query = FastDnsProbe.buildProbeQueryPacket(txId, "one.one.one.one")
            val startNs = System.nanoTime()
            val ok = FastDnsProbe.resolveUdpWithRace(
                dnsPayload = query,
                expectedTxId = txId,
                candidates = listOf(provider.primaryIp),
                networkKind = NetworkKind.OTHER,
                protectSocket = protectUdp,
                timeoutMs = STEP_TIMEOUT_MS
            ) != null
            if (ok) TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs).toInt().coerceAtLeast(1) else null
        }

        val dohJob = async {
            val txId = ((System.nanoTime().toInt() + 17) and 0xFFFF)
            val query = FastDnsProbe.buildProbeQueryPacket(txId, "one.one.one.one")
            val startNs = System.nanoTime()
            val ok = probeDohOnce(provider, query, txId, protectTcp)
            if (ok) TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs).toInt().coerceAtLeast(1) else null
        }

        val dotJob = async {
            if (provider.dotHost.isBlank()) return@async null
            val client = DnsTransportClient()
            try {
                val txId = ((System.nanoTime().toInt() + 31) and 0xFFFF)
                val query = FastDnsProbe.buildProbeQueryPacket(txId, "one.one.one.one")
                val startNs = System.nanoTime()
                val ok = client.queryDot(
                    serverIp = provider.primaryIp,
                    dotHost = provider.dotHost,
                    dnsPayload = query,
                    expectedTxId = txId,
                    protectSocket = protectTcp,
                    timeoutMs = STEP_TIMEOUT_MS
                ) != null
                if (ok) TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs).toInt().coerceAtLeast(1) else null
            } finally {
                client.resetDotConnections()
            }
        }

        mapOf(
            DnsProtocol.UDP to udpJob.await(),
            DnsProtocol.DOH to dohJob.await(),
            DnsProtocol.DOT to dotJob.await()
        )
    }

    private fun probeDohOnce(
        provider: DnsProvider,
        payload: ByteArray,
        expectedTxId: Int,
        protectTcp: (Socket) -> Boolean
    ): Boolean {
        val client = OkHttpClient.Builder()
            .connectTimeout(STEP_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
            .readTimeout(STEP_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
            .callTimeout(STEP_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(false)
            .dns(object : okhttp3.Dns {
                override fun lookup(hostname: String): List<InetAddress> {
                    return if (com.example.data.preferences.CustomDnsStore.matchesDohHost(provider.dohUrl, hostname)) {
                        listOf(
                            InetAddress.getByName(provider.primaryIp),
                            InetAddress.getByName(provider.secondaryIp)
                        )
                    } else {
                        okhttp3.Dns.SYSTEM.lookup(hostname)
                    }
                }
            })
            .socketFactory(object : SocketFactory() {
                private val delegate = getDefault()
                override fun createSocket(): Socket = delegate.createSocket().also { protectTcp(it) }
                override fun createSocket(host: String?, port: Int): Socket =
                    delegate.createSocket(host, port).also { protectTcp(it) }
                override fun createSocket(host: String?, port: Int, localHost: InetAddress?, localPort: Int): Socket =
                    delegate.createSocket(host, port, localHost, localPort).also { protectTcp(it) }
                override fun createSocket(host: InetAddress?, port: Int): Socket =
                    delegate.createSocket(host, port).also { protectTcp(it) }
                override fun createSocket(address: InetAddress?, port: Int, localAddress: InetAddress?, localPort: Int): Socket =
                    delegate.createSocket(address, port, localAddress, localPort).also { protectTcp(it) }
            })
            .build()
        return try {
            val req = Request.Builder()
                .url(provider.dohUrl)
                .header("Accept", "application/dns-message")
                .post(payload.toRequestBody(DOH_MEDIA_TYPE))
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return false
                val bytes = resp.body?.bytes() ?: return false
                DnsPacketProcessor.isValidDnsResponse(bytes, expectedTxId, bytes.size)
            }
        } catch (_: Throwable) {
            false
        } finally {
            runCatching { client.connectionPool.evictAll() }
            runCatching { client.dispatcher.executorService.shutdown() }
        }
    }

    private fun probeIpv6Route(protectTcp: (Socket) -> Boolean): Ipv6Status {
        var sock: Socket? = null
        return try {
            sock = Socket()
            if (!protectTcp(sock)) return Ipv6Status.BROKEN_ROUTE
            sock.connect(InetSocketAddress(InetAddress.getByName(IPV6_TEST_HOST), 53), 1200)
            Ipv6Status.GOOD
        } catch (_: Throwable) {
            Ipv6Status.BROKEN_ROUTE
        } finally {
            runCatching { sock?.close() }
        }
    }

    /** Pure verdict generator for unit tests and UI summary. */
    fun buildDiagnosticVerdict(
        responded: Boolean,
        avgLatencyMs: Int?,
        jitterMs: Int?,
        packetLossPercent: Int,
        recommendedProtocol: DnsProtocol?,
        ipv6Status: Ipv6Status
    ): String {
        if (!responded || avgLatencyMs == null) {
            return "Không phản hồi — kiểm tra kết nối mạng nền hoặc thử đổi Wi-Fi ↔ 4G/5G."
        }
        val issues = mutableListOf<String>()
        if (packetLossPercent >= 20) {
            issues.add("Mất gói cao ($packetLossPercent%) do sóng/mạng không ổn định")
        }
        if ((jitterMs ?: 0) >= 35) {
            issues.add("Jitter cao (${jitterMs} ms), dễ giật ping khi chơi")
        }
        if (avgLatencyMs >= 120) {
            val protoHint = recommendedProtocol?.let { "hoặc chuyển sang ${it.shortLabel}" } ?: "hoặc thử Đua DNS"
            issues.add("DNS chậm (${avgLatencyMs} ms) — nên Đua DNS $protoHint")
        }
        if (ipv6Status == Ipv6Status.BROKEN_ROUTE) {
            issues.add("IPv6 chập chờn/lỗi đường đi (nên bật chống rò rỉ IPv6 AAAA)")
        }
        return if (issues.isEmpty()) {
            val protoSuffix = recommendedProtocol?.let { " • Nhanh nhất: ${it.shortLabel}" }.orEmpty()
            "Mạng ổn định để chơi game$protoSuffix."
        } else {
            issues.joinToString(". ") + "."
        }
    }

    data class LivePingResult(
        val targetIp: String,
        val durationSec: Int,
        val samplesMs: List<Int?>, // null = lost packet
        val avgMs: Int?,
        val maxMs: Int?,
        val spikeCount: Int,
        val lossCount: Int
    )

    /**
     * Runs a cancellable 15s or 30s live ping monitor sending 1 lightweight UDP DNS probe per second.
     * Invokes [onTick] after each sample so the pure Canvas line chart updates smoothly.
     */
    suspend fun runLivePingMonitor(
        targetDnsIp: String,
        durationSec: Int,
        protectUdp: (java.net.DatagramSocket) -> Boolean = { true },
        onTick: (LivePingResult) -> Unit = {}
    ): LivePingResult = withContext(Dispatchers.IO) {
        val totalSec = if (durationSec >= 30) 30 else 15
        val samples = ArrayList<Int?>(totalSec)
        for (i in 0 until totalSec) {
            kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.let { job ->
                if (!job.isActive) break
            }
            val startNs = System.nanoTime()
            val txId = ((startNs.toInt() xor (i * 4099)) and 0xFFFF)
            val query = FastDnsProbe.buildProbeQueryPacket(txId, "one.one.one.one")
            val reply = FastDnsProbe.resolveUdpWithRace(
                dnsPayload = query,
                expectedTxId = txId,
                candidates = listOf(targetDnsIp),
                networkKind = NetworkKind.OTHER,
                protectSocket = protectUdp,
                timeoutMs = 950
            )
            val ms = if (reply != null) {
                TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs).toInt().coerceAtLeast(1)
            } else null
            samples.add(ms)
            val snapshot = summarizeLivePing(targetDnsIp, totalSec, samples.toList())
            onTick(snapshot)
            val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs)
            val waitMs = (1000L - elapsedMs).coerceAtLeast(0L)
            if (i < totalSec - 1 && waitMs > 0L) {
                kotlinx.coroutines.delay(waitMs)
            }
        }
        summarizeLivePing(targetDnsIp, totalSec, samples.toList())
    }

    fun summarizeLivePing(targetIp: String, durationSec: Int, samples: List<Int?>): LivePingResult {
        val valid = samples.filterNotNull()
        val avg = if (valid.isNotEmpty()) (valid.sum().toDouble() / valid.size).toInt() else null
        val max = valid.maxOrNull()
        val loss = samples.count { it == null }
        val spikeThreshold = if (avg != null) maxOf(avg + 45, 110) else 110
        val spikes = valid.count { it >= spikeThreshold }
        return LivePingResult(
            targetIp = targetIp,
            durationSec = durationSec,
            samplesMs = samples,
            avgMs = avg,
            maxMs = max,
            spikeCount = spikes,
            lossCount = loss
        )
    }
}
