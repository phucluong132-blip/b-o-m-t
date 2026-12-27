package com.example.vpn

import com.example.data.preferences.DnsProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs

enum class NetworkKind(val labelVi: String) {
    WIFI("Wi-Fi"),
    CELLULAR("4G/5G"),
    OTHER("Mạng khác")
}

/**
 * Lightweight DNS Race + real network quality prober.
 * Remembers the fastest DNS server per [NetworkKind] (Wi-Fi vs Cellular) so subsequent
 * queries route immediately without spamming sockets on weak mobile links.
 */
object FastDnsProbe {

    private const val DNS_PORT = 53
    private const val MAX_RACE_TIMEOUT_MS = 1500
    private const val MAX_PROBE_TIMEOUT_MS = 1500

    private val preferredIpByNetwork = ConcurrentHashMap<NetworkKind, String>()
    private val raceExecutor = Executors.newCachedThreadPool { r ->
        Thread(r, "ldp-dns-race").apply { isDaemon = true }
    }
    private val txSeq = AtomicInteger(1000)

    fun rememberFastest(networkKind: NetworkKind, ip: String) {
        if (ip.isNotBlank()) {
            preferredIpByNetwork[networkKind] = ip
        }
    }

    fun getRememberedFastest(networkKind: NetworkKind): String? = preferredIpByNetwork[networkKind]

    fun clearRememberedFor(networkKind: NetworkKind? = null) {
        if (networkKind == null) preferredIpByNetwork.clear()
        else preferredIpByNetwork.remove(networkKind)
    }

    fun orderedCandidateIps(
        primaryProvider: DnsProvider,
        networkKind: NetworkKind,
        raceEnabled: Boolean
    ): List<String> {
        val list = LinkedHashSet<String>()
        val winner = preferredIpByNetwork[networkKind]
        if (raceEnabled && !winner.isNullOrBlank()) {
            list.add(winner)
        }
        list.add(primaryProvider.primaryIp)
        if (raceEnabled) {
            for (p in DnsProvider.entries) {
                list.add(p.primaryIp)
            }
        } else {
            list.add(primaryProvider.secondaryIp)
        }
        return list.toList()
    }

    /**
     * Resolves a raw DNS UDP query using the remembered fastest server first, falling back
     * to a tiny bounded parallel race across remaining candidates if needed.
     */
    fun resolveUdpWithRace(
        dnsPayload: ByteArray,
        expectedTxId: Int,
        candidates: List<String>,
        networkKind: NetworkKind,
        protectSocket: (DatagramSocket) -> Boolean,
        timeoutMs: Int = MAX_RACE_TIMEOUT_MS
    ): Pair<String, ByteArray>? {
        if (candidates.isEmpty()) return null
        val boundedTimeout = timeoutMs.coerceIn(400, MAX_RACE_TIMEOUT_MS)

        // Fast path: try remembered winner (or primary) alone with a short hedge timeout
        val firstIp = candidates.first()
        val hedgeTimeout = if (candidates.size > 1) 450 else boundedTimeout
        sendSingleUdp(
            serverIp = firstIp,
            dnsPayload = dnsPayload,
            expectedTxId = expectedTxId,
            protectSocket = protectSocket,
            timeoutMs = hedgeTimeout
        )?.let { reply ->
            rememberFastest(networkKind, firstIp)
            return firstIp to reply
        }

        if (candidates.size == 1) return null

        // Bounded parallel race across up to 3 remaining servers
        val remaining = candidates.drop(1).take(3)
        val winnerRef = AtomicReference<Pair<String, ByteArray>?>(null)
        val done = AtomicBoolean(false)
        val latch = java.util.concurrent.CountDownLatch(remaining.size)

        for (ip in remaining) {
            raceExecutor.execute {
                try {
                    if (done.get()) return@execute
                    val res = sendSingleUdp(
                        serverIp = ip,
                        dnsPayload = dnsPayload,
                        expectedTxId = expectedTxId,
                        protectSocket = protectSocket,
                        timeoutMs = boundedTimeout
                    )
                    if (res != null && done.compareAndSet(false, true)) {
                        winnerRef.set(ip to res)
                        rememberFastest(networkKind, ip)
                    }
                } finally {
                    latch.countDown()
                }
            }
        }

        val deadlineNs = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(boundedTimeout.toLong())
        while (!done.get() && latch.count > 0) {
            val remainingMs = TimeUnit.NANOSECONDS.toMillis(deadlineNs - System.nanoTime())
            if (remainingMs <= 0L) break
            try {
                latch.await(remainingMs.coerceAtMost(50L), TimeUnit.MILLISECONDS)
            } catch (_: InterruptedException) {
                break
            }
        }
        return winnerRef.get()
    }

    private fun sendSingleUdp(
        serverIp: String,
        dnsPayload: ByteArray,
        expectedTxId: Int,
        protectSocket: (DatagramSocket) -> Boolean,
        timeoutMs: Int
    ): ByteArray? {
        var socket: DatagramSocket? = null
        return try {
            socket = DatagramSocket()
            if (!protectSocket(socket)) return null
            socket.soTimeout = timeoutMs
            val addr = InetAddress.getByName(serverIp)
            val sendPacket = DatagramPacket(dnsPayload, dnsPayload.size, addr, DNS_PORT)
            socket.send(sendPacket)

            val recvBuf = ByteArray(2048)
            val recvPacket = DatagramPacket(recvBuf, recvBuf.size)
            socket.receive(recvPacket)

            if (!DnsPacketProcessor.isValidUdpSource(recvPacket.address, recvPacket.port, serverIp, DNS_PORT)) {
                return null
            }
            val len = recvPacket.length
            if (!DnsPacketProcessor.isValidDnsResponse(recvBuf, expectedTxId, len)) {
                return null
            }
            recvBuf.copyOf(len)
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { socket?.close() }
        }
    }

    data class DnsRaceOutcome(
        val winner: DnsProvider?,
        val latencyByProviderMs: Map<DnsProvider, Int?>,
        val networkKind: NetworkKind
    )

    /**
     * Benchmarks all 4 real DNS providers concurrently (timeout <= 1.4s) and remembers
     * the fastest server for [networkKind]. Returns null winner if all fail.
     */
    suspend fun raceAllProviders(
        networkKind: NetworkKind,
        timeoutMs: Int = MAX_PROBE_TIMEOUT_MS,
        protectSocket: (DatagramSocket) -> Boolean = { true }
    ): DnsRaceOutcome = withContext(Dispatchers.IO) {
        val bounded = timeoutMs.coerceIn(400, MAX_RACE_TIMEOUT_MS)
        val results = ConcurrentHashMap<DnsProvider, Int>()
        val latch = java.util.concurrent.CountDownLatch(DnsProvider.entries.size)

        for (provider in DnsProvider.entries) {
            raceExecutor.execute {
                try {
                    val txId = txSeq.incrementAndGet() and 0xFFFF
                    val query = buildProbeQueryPacket(txId, "one.one.one.one")
                    val startNs = System.nanoTime()
                    val reply = sendSingleUdp(
                        serverIp = provider.primaryIp,
                        dnsPayload = query,
                        expectedTxId = txId,
                        protectSocket = protectSocket,
                        timeoutMs = bounded
                    )
                    if (reply != null) {
                        val ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs).toInt().coerceAtLeast(1)
                        results[provider] = ms
                    }
                } finally {
                    latch.countDown()
                }
            }
        }

        runCatching { latch.await(bounded + 200L, TimeUnit.MILLISECONDS) }
        val latencyMap = LinkedHashMap<DnsProvider, Int?>()
        for (provider in DnsProvider.entries) {
            latencyMap[provider] = results[provider]
        }
        val winner = results.entries.minByOrNull { it.value }?.key
        if (winner != null) {
            rememberFastest(networkKind, winner.primaryIp)
        }
        DnsRaceOutcome(
            winner = winner,
            latencyByProviderMs = latencyMap,
            networkKind = networkKind
        )
    }

    /**
     * Measures real RTT (ms) for every built-in [DnsProvider] using the currently selected [protocol]
     * (DoH HTTPS POST, DoT TLS/853, or plain UDP/53). Never falls back to UDP/53 when measuring DoH/DoT.
     */
    suspend fun benchmarkProvidersForProtocol(
        protocol: com.example.data.preferences.DnsProtocol,
        networkKind: NetworkKind,
        timeoutMs: Int = 2200,
        protectUdpSocket: (DatagramSocket) -> Boolean = { true },
        protectTcpSocket: (java.net.Socket) -> Boolean = { true }
    ): DnsRaceOutcome = withContext(Dispatchers.IO) {
        if (protocol == com.example.data.preferences.DnsProtocol.UDP) {
            return@withContext raceAllProviders(
                networkKind = networkKind,
                timeoutMs = timeoutMs.coerceIn(400, MAX_RACE_TIMEOUT_MS),
                protectSocket = protectUdpSocket
            )
        }
        val bounded = timeoutMs.coerceIn(800, 3500)
        val results = ConcurrentHashMap<DnsProvider, Int>()
        val latch = java.util.concurrent.CountDownLatch(DnsProvider.entries.size)
        val dohClient = if (protocol == com.example.data.preferences.DnsProtocol.DOH) {
            DohClient(protectSocket = protectTcpSocket, timeoutMs = bounded.toLong())
        } else null
        val dotClient = if (protocol == com.example.data.preferences.DnsProtocol.DOT) {
            DnsTransportClient()
        } else null

        try {
            for (provider in DnsProvider.entries) {
                raceExecutor.execute {
                    try {
                        val txId = txSeq.incrementAndGet() and 0xFFFF
                        val query = buildProbeQueryPacket(txId, "one.one.one.one")
                        val startNs = System.nanoTime()
                        val reply = when (protocol) {
                            com.example.data.preferences.DnsProtocol.DOH ->
                                dohClient?.resolve(provider.dohUrl, query, txId)
                            com.example.data.preferences.DnsProtocol.DOT ->
                                dotClient?.queryDot(
                                    serverIp = provider.primaryIp,
                                    dotHost = provider.dotHost,
                                    dnsPayload = query,
                                    expectedTxId = txId,
                                    protectSocket = protectTcpSocket,
                                    timeoutMs = bounded
                                )
                            com.example.data.preferences.DnsProtocol.UDP -> null
                        }
                        if (reply != null) {
                            val ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs).toInt().coerceAtLeast(1)
                            results[provider] = ms
                        }
                    } finally {
                        latch.countDown()
                    }
                }
            }
            runCatching { latch.await(bounded + 500L, TimeUnit.MILLISECONDS) }
        } finally {
            runCatching { dotClient?.resetDotConnections() }
            runCatching { dohClient?.close() }
        }

        val latencyMap = LinkedHashMap<DnsProvider, Int?>()
        for (provider in DnsProvider.entries) {
            latencyMap[provider] = results[provider]
        }
        val winner = results.entries.minByOrNull { it.value }?.key
        if (winner != null) {
            rememberFastest(networkKind, winner.primaryIp)
        }
        DnsRaceOutcome(
            winner = winner,
            latencyByProviderMs = latencyMap,
            networkKind = networkKind
        )
    }

    /**
     * Runs a short burst of real UDP DNS queries (default 6 probes, <= 1.5s each)
     * and computes true avg latency (ms), jitter (ms), packet loss (%), and verdict.
     */
    suspend fun measureNetworkQuality(
        targetDnsIp: String,
        probeCount: Int = 6,
        timeoutMs: Int = MAX_PROBE_TIMEOUT_MS,
        protectSocket: (DatagramSocket) -> Boolean = { true }
    ): NetworkQualityResult = withContext(Dispatchers.IO) {
        val count = probeCount.coerceIn(2, 8)
        val samples = ArrayList<Int>(count)
        for (i in 0 until count) {
            val txId = (txSeq.incrementAndGet() and 0xFFFF)
            val query = buildProbeQueryPacket(txId, "one.one.one.one")
            val startNs = System.nanoTime()
            val reply = sendSingleUdp(
                serverIp = targetDnsIp,
                dnsPayload = query,
                expectedTxId = txId,
                protectSocket = protectSocket,
                timeoutMs = timeoutMs.coerceIn(300, 1500)
            )
            if (reply != null) {
                val rttMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs).toInt().coerceAtLeast(1)
                samples.add(rttMs)
            }
        }
        computeQualityStats(targetDnsIp, count, samples)
    }

    fun computeQualityStats(
        targetDnsIp: String,
        totalSent: Int,
        rttSamplesMs: List<Int>
    ): NetworkQualityResult {
        val sent = totalSent.coerceAtLeast(1)
        val received = rttSamplesMs.size
        val lossPct = (((sent - received) * 100.0) / sent).toInt().coerceIn(0, 100)
        if (received == 0) {
            return NetworkQualityResult(
                targetDns = targetDnsIp,
                avgLatencyMs = null,
                jitterMs = null,
                packetLossPercent = 100,
                responded = false,
                verdictVi = classifyQuality(null, null, 100, false)
            )
        }
        val avg = (rttSamplesMs.sum().toDouble() / received).toInt()
        val jitter = if (received >= 2) {
            var diffSum = 0
            for (i in 1 until received) {
                diffSum += abs(rttSamplesMs[i] - rttSamplesMs[i - 1])
            }
            (diffSum.toDouble() / (received - 1)).toInt()
        } else {
            0
        }
        return NetworkQualityResult(
            targetDns = targetDnsIp,
            avgLatencyMs = avg,
            jitterMs = jitter,
            packetLossPercent = lossPct,
            responded = true,
            verdictVi = classifyQuality(avg, jitter, lossPct, true)
        )
    }

    fun classifyQuality(
        avgLatencyMs: Int?,
        jitterMs: Int?,
        packetLossPercent: Int,
        responded: Boolean
    ): String {
        if (!responded || avgLatencyMs == null) return "Không phản hồi"
        if (packetLossPercent >= 20) return "Rớt gói, nên đổi 4G ↔ Wi-Fi"
        if ((jitterMs ?: 0) >= 35) return "Jitter cao, dễ giật ping"
        return "Ổn định để chơi"
    }

    fun buildProbeQueryPacket(txId: Int, domain: String): ByteArray {
        val labels = domain.split('.').filter { it.isNotBlank() }
        val totalLen = 12 + labels.sumOf { it.length + 1 } + 1 + 4
        val buf = ByteArray(totalLen)
        buf[0] = ((txId ushr 8) and 0xFF).toByte()
        buf[1] = (txId and 0xFF).toByte()
        buf[2] = 0x01 // RD = 1
        buf[3] = 0x00
        buf[4] = 0x00
        buf[5] = 0x01 // QDCOUNT = 1
        var offset = 12
        for (label in labels) {
            buf[offset++] = label.length.toByte()
            for (ch in label) {
                buf[offset++] = ch.code.toByte()
            }
        }
        buf[offset++] = 0x00 // root
        buf[offset++] = 0x00; buf[offset++] = 0x01 // QTYPE = A
        buf[offset++] = 0x00; buf[offset] = 0x01 // QCLASS = IN
        return buf
    }
}
