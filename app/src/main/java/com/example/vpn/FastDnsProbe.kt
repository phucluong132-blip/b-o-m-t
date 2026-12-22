package com.example.vpn

import com.example.data.preferences.DnsProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

data class DnsProbeResult(
    val provider: DnsProvider,
    val latencyMs: Int
)

/**
 * Lightweight concurrent DNS latency probe & live UDP/53 DNS Race engine across
 * Cloudflare (1.1.1.1), Google (8.8.8.8), and AdGuard (94.140.14.14).
 */
object FastDnsProbe {
    val RACE_PROVIDERS = listOf(
        DnsProvider.CLOUDFLARE,
        DnsProvider.GOOGLE,
        DnsProvider.ADGUARD
    )
    private val RACE_IPS = arrayOf("1.1.1.1", "8.8.8.8", "94.140.14.14")

    // Minimal valid DNS A query for "example.com" (used only for active UDP probe benchmarking)
    private val BENCHMARK_QUERY = byteArrayOf(
        0x12, 0x34, 0x01, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
        0x07, 'e'.code.toByte(), 'x'.code.toByte(), 'a'.code.toByte(), 'm'.code.toByte(),
        'p'.code.toByte(), 'l'.code.toByte(), 'e'.code.toByte(),
        0x03, 'c'.code.toByte(), 'o'.code.toByte(), 'm'.code.toByte(),
        0x00, 0x00, 0x01, 0x00, 0x01
    )

    // Bounded daemon pool for DNS race fan-out (tiny footprint for 2-4GB RAM devices)
    private val raceExecutor: ExecutorService = Executors.newFixedThreadPool(6) { r ->
        Thread(r, "ldp-dns-race").apply { isDaemon = true }
    }

    @Volatile
    var lastFastestIp: String = "1.1.1.1"
        private set

    @Volatile
    var lastFastestLatencyMs: Int = -1
        private set

    fun recordWinner(ip: String, latencyMs: Int) {
        if (ip.isNotBlank()) {
            lastFastestIp = ip
        }
        if (latencyMs > 0) {
            lastFastestLatencyMs = latencyMs
        }
    }

    /**
     * Benchmarks 1.1.1.1, 8.8.8.8, and 94.140.14.14 concurrently using real UDP/53 probes
     * (falling back to TCP/443 or TCP/53) and returns the fastest responsive server.
     */
    suspend fun probeFastest(timeoutMs: Int = 1000): DnsProbeResult? = withContext(Dispatchers.IO) {
        val results = coroutineScope {
            RACE_PROVIDERS.map { provider ->
                async {
                    val ms = measureUdpDnsLatencyMs(provider.ipAddress, timeoutMs)
                        .takeIf { it > 0 }
                        ?: measureTcpLatencyMs(provider.ipAddress, 443, timeoutMs)
                        .takeIf { it > 0 }
                        ?: measureTcpLatencyMs(provider.ipAddress, 53, timeoutMs)
                    if (ms > 0) DnsProbeResult(provider, ms) else null
                }
            }.awaitAll()
        }
        results.filterNotNull().minByOrNull { it.latencyMs }?.also { winner ->
            recordWinner(winner.provider.ipAddress, winner.latencyMs)
        }
    }

    /**
     * Fires simultaneous protected UDP/53 queries to [primaryIp] (if distinct) plus
     * `1.1.1.1`, `8.8.8.8`, and `94.140.14.14`, returning the very first valid DNS reply
     * directly into [outBuffer]. Losing sockets are closed immediately to save battery & CPU.
     */
    fun raceUdpDnsInto(
        primaryIp: String?,
        queryPayload: ByteArray,
        outBuffer: ByteArray,
        timeoutMs: Int = 1100,
        protectSocket: ((DatagramSocket) -> Boolean)? = null
    ): Int {
        val targets = LinkedHashSet<String>(4)
        if (!primaryIp.isNullOrBlank()) targets.add(primaryIp.trim())
        if (lastFastestIp.isNotBlank()) targets.add(lastFastestIp)
        for (ip in RACE_IPS) targets.add(ip)

        val winnerFound = AtomicBoolean(false)
        val winnerLen = AtomicInteger(-1)
        val winnerBytes = AtomicReference<ByteArray?>(null)
        val winnerIpRef = AtomicReference<String?>(null)
        val winnerMsRef = AtomicInteger(-1)
        val latch = CountDownLatch(1)
        val sockets = ArrayList<DatagramSocket>(targets.size)
        val remaining = AtomicInteger(targets.size)
        val startNs = System.nanoTime()

        for (ip in targets) {
            val socket = runCatching { DatagramSocket() }.getOrNull()
            if (socket == null) {
                if (remaining.decrementAndGet() == 0) latch.countDown()
                continue
            }
            if (protectSocket != null) {
                runCatching { protectSocket(socket) }
            }
            runCatching { socket.soTimeout = timeoutMs }
            synchronized(sockets) { sockets.add(socket) }

            runCatching {
                raceExecutor.execute {
                    val localBuf = ByteArray(minOf(outBuffer.size, 4096))
                    try {
                        val addr = InetAddress.getByName(ip)
                        socket.send(DatagramPacket(queryPayload, queryPayload.size, addr, 53))
                        val replyPacket = DatagramPacket(localBuf, localBuf.size)
                        socket.receive(replyPacket)
                        val len = replyPacket.length
                        if (isValidDnsReply(localBuf, len) && winnerFound.compareAndSet(false, true)) {
                            val elapsed = ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1)
                            winnerBytes.set(localBuf.copyOf(len))
                            winnerLen.set(len)
                            winnerIpRef.set(ip)
                            winnerMsRef.set(elapsed)
                            latch.countDown()
                        }
                    } catch (_: Exception) {
                        // Timed out or cancelled by faster server
                    } finally {
                        runCatching { socket.close() }
                        if (remaining.decrementAndGet() == 0) {
                            latch.countDown()
                        }
                    }
                }
            }.onFailure {
                runCatching { socket.close() }
                if (remaining.decrementAndGet() == 0) latch.countDown()
            }
        }

        runCatching { latch.await((timeoutMs + 150).toLong(), TimeUnit.MILLISECONDS) }
        synchronized(sockets) {
            for (s in sockets) {
                runCatching { s.close() }
            }
        }

        val len = winnerLen.get()
        val data = winnerBytes.get()
        if (len > 0 && data != null && len <= outBuffer.size) {
            System.arraycopy(data, 0, outBuffer, 0, len)
            winnerIpRef.get()?.let { ip -> recordWinner(ip, winnerMsRef.get()) }
            return len
        }
        return -1
    }

    private fun isValidDnsReply(buf: ByteArray, length: Int): Boolean {
        if (length < 12) return false
        val isResponse = (buf[2].toInt() and 0x80) != 0
        val rcode = buf[3].toInt() and 0x0F
        return isResponse && rcode != 2 && rcode != 5 // ignore SERVFAIL / REFUSED
    }

    private fun measureUdpDnsLatencyMs(host: String, timeoutMs: Int): Int {
        val start = System.nanoTime()
        return runCatching {
            DatagramSocket().use { socket ->
                socket.soTimeout = timeoutMs
                val addr = InetAddress.getByName(host)
                socket.send(DatagramPacket(BENCHMARK_QUERY, BENCHMARK_QUERY.size, addr, 53))
                val buf = ByteArray(512)
                val pkt = DatagramPacket(buf, buf.size)
                socket.receive(pkt)
                if (pkt.length >= 12) {
                    ((System.nanoTime() - start) / 1_000_000L).toInt().coerceAtLeast(1)
                } else {
                    -1
                }
            }
        }.getOrDefault(-1)
    }

    private fun measureTcpLatencyMs(host: String, port: Int, timeoutMs: Int): Int {
        val start = System.nanoTime()
        return runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), timeoutMs)
                val elapsedMs = ((System.nanoTime() - start) / 1_000_000L).toInt()
                elapsedMs.coerceAtLeast(1)
            }
        }.getOrDefault(-1)
    }
}
