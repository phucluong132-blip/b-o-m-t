package com.example.vpn

import com.example.data.preferences.DnsProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

data class DnsProbeResult(
    val provider: DnsProvider,
    val latencyMs: Int
)

/**
 * Lightweight concurrent TCP port-53/443 latency probe for picking the fastest public DNS
 * (Cloudflare 1.1.1.1, Google 8.8.8.8, AdGuard 94.140.14.14, Quad9 9.9.9.9) on Dispatchers.IO.
 */
object FastDnsProbe {
    private val CANDIDATES = listOf(
        DnsProvider.CLOUDFLARE,
        DnsProvider.GOOGLE,
        DnsProvider.ADGUARD,
        DnsProvider.QUAD9
    )

    suspend fun probeFastest(timeoutMs: Int = 1200): DnsProbeResult? = withContext(Dispatchers.IO) {
        val results = coroutineScope {
            CANDIDATES.map { provider ->
                async {
                    val ms = measureTcpLatencyMs(provider.ipAddress, 443, timeoutMs)
                        .takeIf { it > 0 }
                        ?: measureTcpLatencyMs(provider.ipAddress, 53, timeoutMs)
                    if (ms > 0) DnsProbeResult(provider, ms) else null
                }
            }.awaitAll()
        }
        results.filterNotNull().minByOrNull { it.latencyMs }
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
