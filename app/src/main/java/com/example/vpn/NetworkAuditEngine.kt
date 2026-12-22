package com.example.vpn

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.SystemClock
import com.example.data.preferences.DnsProvider
import com.example.game.TelemetryMetricsHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.ConnectionPool
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.Locale
import java.util.concurrent.TimeUnit

data class PublicIpInfo(
    val ip: String,
    val country: String = "",
    val countryCode: String = "",
    val isp: String = ""
)

private data class IpGeoMetadata(
    val country: String = "",
    val countryCode: String = "",
    val isp: String = ""
)

enum class AuditSeverity {
    SECURE,
    WARNING,
    INFO
}

data class AuditCheckItem(
    val id: String,
    val titleKey: String,
    val summary: String,
    val detail: String,
    val severity: AuditSeverity
)

data class NetworkAuditReport(
    val overallScore: Int,
    val publicIp: String,
    val transportLabel: String,
    val dnsServers: List<String>,
    val vpnActive: Boolean,
    val items: List<AuditCheckItem>,
    val timestampMillis: Long = System.currentTimeMillis(),
    val publicIpInfo: PublicIpInfo = PublicIpInfo(publicIp),
    val isp: String = publicIpInfo.isp
)

data class QuickDnsLatencyResult(
    val latencyMs: Int,
    val dnsLeakFree: Boolean,
    val activeDnsDisplay: String,
    val isVpnActive: Boolean
)

data class GamingLatencyMeasurement(
    val pingMs: Int,
    val jitterMs: Int,
    val fastestProvider: DnsProvider,
    val cloudflarePingMs: Int,
    val googlePingMs: Int,
    val pingReductionMs: Int
)

enum class NetworkStability {
    STABLE,
    MODERATE,
    UNSTABLE
}

data class PreGameNetworkCheckResult(
    val avgPingMs: Int,
    val jitterMs: Int,
    val packetLossPercent: Int,
    val stability: NetworkStability,
    val online: Boolean,
    val samplesCount: Int = 5
)

data class TunnelSpeedResult(
    val downloadMbps: Double,
    val pingMs: Int,
    val jitterMs: Int,
    val bytesTransferred: Long,
    val testedViaVpn: Boolean,
    val timestampMillis: Long = System.currentTimeMillis()
)

data class WifiSecuritySnapshot(
    val isWifi: Boolean,
    val isOpenUnencrypted: Boolean,
    val securityLabel: String
)

class NetworkAuditEngine(private val context: Context) {

    private fun buildFreshProbeClient(vpnNetwork: Network?): OkHttpClient {
        return OkHttpClient.Builder()
            .connectionPool(ConnectionPool(0, 1, TimeUnit.MILLISECONDS))
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .apply {
                if (vpnNetwork != null) {
                    socketFactory(vpnNetwork.socketFactory)
                    dns(object : Dns {
                        override fun lookup(hostname: String): List<InetAddress> {
                            return vpnNetwork.getAllByName(hostname).toList()
                        }
                    })
                }
            }
            .build()
    }

    private fun findActiveVpnNetwork(): Network? {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return null
        val active = cm.activeNetwork
        if (active != null && cm.getNetworkCapabilities(active)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true) {
            return active
        }
        return findVpnNetworkLegacyScan(cm)
    }

    @Suppress("DEPRECATION")
    private fun findVpnNetworkLegacyScan(cm: ConnectivityManager): Network? {
        return runCatching {
            cm.allNetworks.firstOrNull { net ->
                cm.getNetworkCapabilities(net)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
            }
        }.getOrNull()
    }

    suspend fun fetchPublicIpQuick(preferVpnNetwork: Boolean = false): String =
        fetchPublicIpInfo(preferVpnNetwork = preferVpnNetwork).ip

    suspend fun fetchPublicIpInfo(preferVpnNetwork: Boolean = false): PublicIpInfo = withContext(Dispatchers.IO) {
        var vpnNetwork = if (preferVpnNetwork) findActiveVpnNetwork() else null
        if (preferVpnNetwork && vpnNetwork == null) {
            repeat(3) {
                delay(300L)
                vpnNetwork = findActiveVpnNetwork()
                if (vpnNetwork != null) return@repeat
            }
        }

        // Never fall back to the raw ISP network when querying on behalf of an active remote VPN tunnel
        if (preferVpnNetwork && vpnNetwork == null) {
            return@withContext PublicIpInfo(ip = "Unavailable")
        }

        val probeClient = buildFreshProbeClient(vpnNetwork)
        try {
            val ipEndpoints = listOf(
                "https://api.ipify.org",
                "https://icanhazip.com",
                "https://ifconfig.me/ip"
            )

            var resolvedIp = ""
            for (url in ipEndpoints) {
                val candidate = queryPlainIp(probeClient, url)
                if (candidate.isNotBlank()) {
                    resolvedIp = candidate
                    break
                }
            }

            if (resolvedIp.isBlank()) {
                return@withContext PublicIpInfo(ip = "Unavailable")
            }

            val geo = fetchGeoLocationForIp(probeClient, resolvedIp)
            PublicIpInfo(
                ip = resolvedIp,
                country = geo.country,
                countryCode = geo.countryCode,
                isp = geo.isp
            )
        } finally {
            runCatching {
                probeClient.connectionPool.evictAll()
                probeClient.dispatcher.executorService.shutdown()
            }
        }
    }

    private fun queryPlainIp(client: OkHttpClient, url: String): String {
        return runCatching {
            val request = Request.Builder()
                .url(url)
                .cacheControl(CacheControl.FORCE_NETWORK)
                .header("Connection", "close")
                .header("User-Agent", "curl/8.4.0")
                .get()
                .build()
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@use ""
                val text = resp.body?.string().orEmpty().trim()
                if (isValidIpLiteral(text)) text else ""
            }
        }.getOrDefault("")
    }

    private fun fetchGeoLocationForIp(client: OkHttpClient, ip: String): IpGeoMetadata {
        // 1. ipwho.is (HTTPS JSON with full country name, code, and ISP)
        runCatching {
            val request = Request.Builder()
                .url("https://ipwho.is/$ip")
                .cacheControl(CacheControl.FORCE_NETWORK)
                .header("Connection", "close")
                .get()
                .build()
            client.newCall(request).execute().use { resp ->
                if (resp.isSuccessful) {
                    val json = JSONObject(resp.body?.string().orEmpty())
                    if (json.optBoolean("success", true)) {
                        val code = json.optString("country_code", "").trim()
                        val name = json.optString("country", "").trim()
                        val conn = json.optJSONObject("connection")
                        val isp = conn?.optString("isp", "")?.trim().orEmpty()
                            .ifBlank { conn?.optString("org", "")?.trim().orEmpty() }
                        if (name.isNotBlank() || code.isNotBlank() || isp.isNotBlank()) {
                            return IpGeoMetadata(
                                country = name.ifBlank { resolveCountryNameFromCode(code) },
                                countryCode = code,
                                isp = isp
                            )
                        }
                    }
                }
            }
        }

        // 2. ipinfo.io fallback
        runCatching {
            val request = Request.Builder()
                .url("https://ipinfo.io/$ip/json")
                .cacheControl(CacheControl.FORCE_NETWORK)
                .header("Connection", "close")
                .get()
                .build()
            client.newCall(request).execute().use { resp ->
                if (resp.isSuccessful) {
                    val json = JSONObject(resp.body?.string().orEmpty())
                    val code = json.optString("country", "").trim()
                    val org = json.optString("org", "").trim()
                    if (code.isNotBlank() || org.isNotBlank()) {
                        return IpGeoMetadata(
                            country = resolveCountryNameFromCode(code),
                            countryCode = code,
                            isp = org
                        )
                    }
                }
            }
        }

        // 3. freeipapi.com fallback
        runCatching {
            val request = Request.Builder()
                .url("https://freeipapi.com/api/json/$ip")
                .cacheControl(CacheControl.FORCE_NETWORK)
                .header("Connection", "close")
                .get()
                .build()
            client.newCall(request).execute().use { resp ->
                if (resp.isSuccessful) {
                    val json = JSONObject(resp.body?.string().orEmpty())
                    val code = json.optString("countryCode", "").trim()
                    val name = json.optString("countryName", "").trim()
                    val isp = json.optString("asnOrganization", "").trim()
                    if (name.isNotBlank() || code.isNotBlank() || isp.isNotBlank()) {
                        return IpGeoMetadata(
                            country = name.ifBlank { resolveCountryNameFromCode(code) },
                            countryCode = code,
                            isp = isp
                        )
                    }
                }
            }
        }

        return IpGeoMetadata()
    }

    private fun resolveCountryNameFromCode(countryCode: String): String {
        if (countryCode.length != 2) return countryCode
        return runCatching {
            Locale.Builder().setRegion(countryCode.uppercase(Locale.US)).build()
                .getDisplayCountry(Locale.getDefault())
                .ifBlank { countryCode }
        }.getOrDefault(countryCode)
    }

    @Suppress("DEPRECATION")
    fun hasActiveInternetConnection(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val active = cm.activeNetwork
        val activeCaps = active?.let { cm.getNetworkCapabilities(it) }
        if (activeCaps != null && activeCaps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
            return true
        }
        return runCatching {
            cm.allNetworks.any { net ->
                val caps = cm.getNetworkCapabilities(net) ?: return@any false
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            }
        }.getOrDefault(false)
    }

    @Suppress("DEPRECATION")
    private fun findUnderlyingPhysicalNetwork(): Network? {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return null
        val active = cm.activeNetwork
        val activeCaps = active?.let { cm.getNetworkCapabilities(it) }
        if (active != null && activeCaps != null &&
            activeCaps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            !activeCaps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        ) {
            return active
        }
        return runCatching {
            cm.allNetworks.firstOrNull { net ->
                val caps = cm.getNetworkCapabilities(net) ?: return@firstOrNull false
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            }
        }.getOrNull()
    }

    suspend fun measureTcpLatency(host: String, port: Int, timeoutMs: Int = 3000): Int = withContext(Dispatchers.IO) {
        if (!hasActiveInternetConnection()) return@withContext -1
        val startNs = System.nanoTime()
        val tcpOk = runCatching {
            Socket().use { socket ->
                socket.soTimeout = timeoutMs
                socket.connect(InetSocketAddress(host, port), timeoutMs)
            }
            true
        }.getOrDefault(false)
        if (tcpOk) {
            return@withContext ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1)
        }
        // Fallback reachability probe (ICMP / TCP echo)
        val icmpStartNs = System.nanoTime()
        val reachable = runCatching {
            InetAddress.getByName(host).isReachable(timeoutMs)
        }.getOrDefault(false)
        if (reachable) ((System.nanoTime() - icmpStartNs) / 1_000_000L).toInt().coerceAtLeast(1) else -1
    }

    /**
     * Measures real TCP DNS connect latency to 1.1.1.1:53 (fallback 8.8.8.8:53) with a strict 1500ms timeout
     * on Dispatchers.IO, timed with SystemClock.elapsedRealtime(). Always closes socket in finally.
     * Returns -1 immediately when offline or timed out so UI displays "--".
     */
    suspend fun measureRealNetworkLatencyMs(timeoutMs: Int = 1500): Int = withContext(Dispatchers.IO) {
        if (!hasActiveInternetConnection()) return@withContext -1
        val physicalNet = findUnderlyingPhysicalNetwork()
        val targets = arrayOf("1.1.1.1", "8.8.8.8")
        for (index in targets.indices) {
            if (index > 0 && !hasActiveInternetConnection()) return@withContext -1
            val host = targets[index]
            var socket: Socket? = null
            val startElapsedMs = SystemClock.elapsedRealtime()
            var timedOut = false
            val connected = try {
                socket = physicalNet?.socketFactory?.createSocket() ?: Socket()
                socket.soTimeout = timeoutMs
                socket.connect(InetSocketAddress(host, 53), timeoutMs)
                true
            } catch (_: SocketTimeoutException) {
                timedOut = true
                false
            } catch (_: Exception) {
                false
            } finally {
                if (socket != null) {
                    runCatching { socket.close() }
                }
            }
            if (connected) {
                return@withContext TelemetryMetricsHelper.formatElapsedPingMs(startElapsedMs)
            }
            if (timedOut && !hasActiveInternetConnection()) {
                return@withContext -1
            }
        }
        -1
    }

    suspend fun measureDirectTcpPing8888(): Int = measureRealNetworkLatencyMs(timeoutMs = 1500)

    /**
     * Performs 5 consecutive TCP DNS connect probes to 1.1.1.1:53 (falling back to 8.8.8.8:53 if
     * 1.1.1.1 is unreachable) to compute genuine avg ping, jitter, packet loss %, and stability.
     */
    suspend fun runPreGameNetworkCheck(timeoutMs: Int = 1500): PreGameNetworkCheckResult = withContext(Dispatchers.IO) {
        if (!hasActiveInternetConnection()) {
            return@withContext PreGameNetworkCheckResult(
                avgPingMs = -1,
                jitterMs = -1,
                packetLossPercent = 100,
                stability = NetworkStability.UNSTABLE,
                online = false,
                samplesCount = 5
            )
        }
        val physicalNet = findUnderlyingPhysicalNetwork()
        fun probeOnce(host: String): Int? {
            if (!hasActiveInternetConnection()) return null
            var socket: Socket? = null
            val startElapsedMs = SystemClock.elapsedRealtime()
            return try {
                socket = physicalNet?.socketFactory?.createSocket() ?: Socket()
                socket.soTimeout = timeoutMs
                socket.connect(InetSocketAddress(host, 53), timeoutMs)
                TelemetryMetricsHelper.formatElapsedPingMs(startElapsedMs)
            } catch (_: Exception) {
                null
            } finally {
                if (socket != null) {
                    runCatching { socket.close() }
                }
            }
        }

        val samples = ArrayList<Int?>(5)
        var targetHost = "1.1.1.1"
        val firstProbe = probeOnce("1.1.1.1") ?: run {
            val fallbackProbe = probeOnce("8.8.8.8")
            if (fallbackProbe != null) targetHost = "8.8.8.8"
            fallbackProbe
        }
        samples.add(firstProbe)
        repeat(4) {
            delay(60L)
            samples.add(probeOnce(targetHost))
        }
        computePreGameCheckMetrics(samples)
    }

    suspend fun pingDnsProvider(
        provider: DnsProvider,
        customDnsIpv4: String = ""
    ): Int = withContext(Dispatchers.IO) {
        if (!hasActiveInternetConnection()) return@withContext -1
        val targetIp = provider.resolveEffectiveIp(customDnsIpv4)
        val startNs = System.nanoTime()
        val tcpHttps = runCatching {
            Socket().use { socket ->
                socket.soTimeout = 3000
                socket.connect(InetSocketAddress(targetIp, 443), 3000)
            }
            true
        }.getOrDefault(false)
        if (tcpHttps) {
            return@withContext ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1)
        }
        measureTcpLatency(targetIp, 53, timeoutMs = 3000)
    }

    suspend fun measureGamingLatencyAndDns(
        currentProvider: DnsProvider,
        preferVpnNetwork: Boolean = false
    ): GamingLatencyMeasurement = withContext(Dispatchers.IO) {
        if (!hasActiveInternetConnection()) {
            return@withContext GamingLatencyMeasurement(
                pingMs = -1,
                jitterMs = -1,
                fastestProvider = currentProvider,
                cloudflarePingMs = -1,
                googlePingMs = -1,
                pingReductionMs = 0
            )
        }
        val vpnNet = if (preferVpnNetwork) findActiveVpnNetwork() else findUnderlyingPhysicalNetwork()

        suspend fun probeProviderSamples(provider: DnsProvider, count: Int = 3): List<Int> {
            val samples = mutableListOf<Int>()
            repeat(count) {
                val startNs = System.nanoTime()
                val ok = runCatching {
                    val socket = vpnNet?.socketFactory?.createSocket() ?: Socket()
                    socket.use { s ->
                        s.soTimeout = 3000
                        s.connect(InetSocketAddress(provider.ipAddress, 443), 3000)
                    }
                    true
                }.getOrDefault(false)
                val ms = if (ok) {
                    ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1)
                } else {
                    measureTcpLatency(provider.ipAddress, 53, timeoutMs = 3000)
                }
                if (ms > 0) {
                    samples += ms
                }
                if (samples.size < count) delay(40L)
            }
            return samples
        }

        val cfSamples = probeProviderSamples(DnsProvider.CLOUDFLARE, count = 3)
        val ggSamples = probeProviderSamples(DnsProvider.GOOGLE, count = 3)
        val cfAvg = if (cfSamples.isNotEmpty()) cfSamples.average().toInt().coerceAtLeast(1) else -1
        val ggAvg = if (ggSamples.isNotEmpty()) ggSamples.average().toInt().coerceAtLeast(1) else -1

        val (fastest, chosenSamples, chosenAvg) = when {
            cfAvg > 0 && (ggAvg <= 0 || cfAvg <= ggAvg) -> Triple(DnsProvider.CLOUDFLARE, cfSamples, cfAvg)
            ggAvg > 0 -> Triple(DnsProvider.GOOGLE, ggSamples, ggAvg)
            else -> Triple(DnsProvider.CLOUDFLARE, emptyList(), -1)
        }

        val jitterMs = computeJitterMs(chosenSamples)
        val baselineMs = if (currentProvider == DnsProvider.CLOUDFLARE || currentProvider == DnsProvider.GOOGLE) {
            maxOf(cfAvg, ggAvg).coerceAtLeast(chosenAvg)
        } else {
            val currentPing = pingDnsProvider(currentProvider)
            if (currentPing > 0) currentPing else chosenAvg
        }
        val reductionMs = if (chosenAvg > 0 && baselineMs > chosenAvg) {
            baselineMs - chosenAvg
        } else {
            0
        }

        GamingLatencyMeasurement(
            pingMs = chosenAvg,
            jitterMs = jitterMs,
            fastestProvider = fastest,
            cloudflarePingMs = cfAvg,
            googlePingMs = ggAvg,
            pingReductionMs = reductionMs
        )
    }

    suspend fun runQuickDnsAndLatencyCheck(
        vpnActive: Boolean,
        isLocalDnsOnly: Boolean,
        selectedDnsProvider: DnsProvider,
        customDnsIpv4: String = ""
    ): QuickDnsLatencyResult = withContext(Dispatchers.IO) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val activeNetwork = cm?.activeNetwork
        val caps = activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val linkProps = activeNetwork?.let { cm.getLinkProperties(it) }

        val hasVpnTransport = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true || vpnActive
        val dnsServers = linkProps?.dnsServers?.mapNotNull { it.hostAddress }.orEmpty()
        val protectedDnsIps = buildSet {
            add("94.140.14.14"); add("94.140.15.15"); add("194.242.2.4")
            add("1.1.1.1"); add("1.0.0.1"); add("9.9.9.9"); add("149.112.112.112")
            add("8.8.8.8"); add("8.8.4.4")
            if (CustomDnsRulesHelper.isValidIpv4(customDnsIpv4)) {
                add(customDnsIpv4.trim())
            }
        }
        val usingTunnelDns = dnsServers.any {
            it.startsWith("10.") || it.startsWith("100.64.") || it.startsWith("fd") || it.startsWith("fc") || protectedDnsIps.contains(it)
        }
        val dnsLeakFree = hasVpnTransport && (usingTunnelDns || dnsServers.isEmpty())

        val bindToRemoteVpn = hasVpnTransport && !isLocalDnsOnly
        val vpnNetwork = if (bindToRemoteVpn) findActiveVpnNetwork() else null
        val targetIp = selectedDnsProvider.resolveEffectiveIp(customDnsIpv4)
        val start = System.currentTimeMillis()
        val probeMs = runCatching {
            val socket = vpnNetwork?.socketFactory?.createSocket() ?: Socket()
            socket.use { s ->
                s.connect(InetSocketAddress(targetIp, 443), 2200)
            }
            (System.currentTimeMillis() - start).toInt().coerceAtLeast(3)
        }.getOrElse {
            pingDnsProvider(selectedDnsProvider, customDnsIpv4)
        }

        val dnsDisplay = if (dnsServers.isNotEmpty() && dnsLeakFree) {
            if (selectedDnsProvider == DnsProvider.CUSTOM && customDnsIpv4.isNotBlank()) {
                "${selectedDnsProvider.label} ($targetIp)"
            } else {
                selectedDnsProvider.label
            }
        } else if (dnsServers.isNotEmpty()) {
            dnsServers.joinToString(", ")
        } else {
            targetIp
        }

        QuickDnsLatencyResult(
            latencyMs = probeMs,
            dnsLeakFree = dnsLeakFree,
            activeDnsDisplay = dnsDisplay,
            isVpnActive = hasVpnTransport
        )
    }

    @Suppress("DEPRECATION")
    fun inspectCurrentWifiSecurity(): WifiSecuritySnapshot {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return WifiSecuritySnapshot(false, false, "")
        val hasWifi = runCatching {
            cm.allNetworks.any { net ->
                cm.getNetworkCapabilities(net)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            } || cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        }.getOrDefault(false)
        if (!hasWifi) return WifiSecuritySnapshot(false, false, "")
        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val wifiInfo = runCatching { wifiManager?.connectionInfo }.getOrNull()
        val securityLabel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            when (runCatching { wifiInfo?.currentSecurityType }.getOrNull()) {
                WifiInfo.SECURITY_TYPE_SAE -> "WPA3"
                WifiInfo.SECURITY_TYPE_PSK -> "WPA2"
                WifiInfo.SECURITY_TYPE_WEP -> "WEP"
                WifiInfo.SECURITY_TYPE_OPEN -> "OPEN"
                else -> "Wi-Fi"
            }
        } else {
            "Wi-Fi"
        }
        return WifiSecuritySnapshot(
            isWifi = true,
            isOpenUnencrypted = securityLabel == "OPEN" || securityLabel == "WEP",
            securityLabel = securityLabel
        )
    }

    suspend fun runTunnelSpeedBenchmark(
        vpnActive: Boolean,
        isLocalDnsOnly: Boolean,
        selectedDnsProvider: DnsProvider,
        customDnsIpv4: String = ""
    ): TunnelSpeedResult = withContext(Dispatchers.IO) {
        val bindToRemoteVpn = vpnActive && !isLocalDnsOnly
        val vpnNet = if (bindToRemoteVpn) findActiveVpnNetwork() else null
        val targetIp = selectedDnsProvider.resolveEffectiveIp(customDnsIpv4)

        val pingSamples = mutableListOf<Int>()
        repeat(3) {
            val start = System.currentTimeMillis()
            val ok = runCatching {
                val socket = vpnNet?.socketFactory?.createSocket() ?: Socket()
                socket.use { s ->
                    s.connect(InetSocketAddress(targetIp, 443), 1800)
                }
                true
            }.getOrDefault(false)
            if (ok) {
                pingSamples += (System.currentTimeMillis() - start).toInt().coerceAtLeast(3)
            }
            if (pingSamples.size < 3) delay(40L)
        }
        val avgPing = if (pingSamples.isNotEmpty()) pingSamples.average().toInt().coerceAtLeast(1) else -1
        val jitter = computeJitterMs(pingSamples)

        val client = OkHttpClient.Builder()
            .connectionPool(ConnectionPool(0, 1, TimeUnit.MILLISECONDS))
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .apply {
                if (vpnNet != null) {
                    socketFactory(vpnNet.socketFactory)
                    dns(object : Dns {
                        override fun lookup(hostname: String): List<InetAddress> =
                            vpnNet.getAllByName(hostname).toList()
                    })
                }
            }
            .build()

        val testEndpoints = listOf(
            "https://speed.cloudflare.com/__down?bytes=1500000",
            "https://ash-speed.hetzner.com/1MB.bin"
        )

        var measuredMbps = 0.0
        var totalBytes = 0L
        for (endpoint in testEndpoints) {
            val attempt = runCatching {
                val req = Request.Builder()
                    .url(endpoint)
                    .cacheControl(CacheControl.FORCE_NETWORK)
                    .header("Connection", "close")
                    .header("User-Agent", "LDPVPN-SpeedTest/1.0")
                    .get()
                    .build()
                val dlStartNs = System.nanoTime()
                var bytesRead = 0L
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val stream = resp.body?.byteStream() ?: return@use
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val read = stream.read(buf)
                        if (read <= 0) break
                        bytesRead += read
                        // Cap single test burst at ~1.5 MB for fast, data-friendly checks
                        if (bytesRead >= 1_500_000L) break
                    }
                }
                val elapsedSec = ((System.nanoTime() - dlStartNs).coerceAtLeast(1_000_000L)) / 1_000_000_000.0
                if (bytesRead > 32_768L) {
                    totalBytes = bytesRead
                    measuredMbps = ((bytesRead * 8.0) / 1_000_000.0) / elapsedSec
                }
            }
            if (attempt.isSuccess && measuredMbps > 0.0) break
        }

        TunnelSpeedResult(
            downloadMbps = measuredMbps,
            pingMs = avgPing,
            jitterMs = jitter,
            bytesTransferred = totalBytes,
            testedViaVpn = vpnNet != null
        )
    }

    suspend fun runFullAudit(
        vpnActive: Boolean,
        ipv6ProtectionEnabled: Boolean,
        isVietnamese: Boolean,
        isLocalDnsOnly: Boolean = false
    ): NetworkAuditReport = withContext(Dispatchers.IO) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val activeNetwork = runCatching { cm?.activeNetwork }.getOrNull()
        val caps = activeNetwork?.let { runCatching { cm?.getNetworkCapabilities(it) }.getOrNull() }
        val linkProps = activeNetwork?.let { runCatching { cm?.getLinkProperties(it) }.getOrNull() }

        val hasVpnTransport = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true || vpnActive
        val hasWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val hasCellular = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
        val isValidated = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true

        val dnsServers = linkProps?.dnsServers?.mapNotNull { it.hostAddress }.orEmpty()
        val bindToRemoteVpn = hasVpnTransport && !isLocalDnsOnly
        val ipInfo = fetchPublicIpInfo(preferVpnNetwork = bindToRemoteVpn)
        val publicIp = if (ipInfo.country.isNotBlank()) "${ipInfo.ip} (${ipInfo.country})" else ipInfo.ip

        val checks = mutableListOf<AuditCheckItem>()
        var score = 100

        // 1. Public IP & VPN Tunnel Exposure
        if (hasVpnTransport && !isLocalDnsOnly) {
            checks += AuditCheckItem(
                id = "ip",
                titleKey = "public_ip",
                summary = if (isVietnamese) "Đường hầm VPN đang hoạt động" else "VPN tunnel active",
                detail = if (isVietnamese) {
                    "IP hiển thị: $publicIp • Lưu lượng truy cập được mã hóa & ẩn IP qua đường hầm LDP VPN."
                } else {
                    "Visible IP: $publicIp • Traffic is encrypted and masked through LDP VPN."
                },
                severity = AuditSeverity.SECURE
            )
        } else if (hasVpnTransport && isLocalDnsOnly) {
            score -= 10
            checks += AuditCheckItem(
                id = "ip",
                titleKey = "public_ip",
                summary = if (isVietnamese) "Lá chắn DNS nội bộ (giữ IP gốc)" else "Local DNS Shield active (original IP kept)",
                detail = if (isVietnamese) {
                    "IP hiện tại: $publicIp • DNS đang được lọc DoH. Chuyển sang WireGuard/OpenVPN/IKEv2 nếu cần ẩn IP."
                } else {
                    "Visible IP: $publicIp • DNS is filtered via DoH. Switch to WireGuard/OpenVPN/IKEv2 to mask IP."
                },
                severity = AuditSeverity.INFO
            )
        } else {
            score -= 35
            checks += AuditCheckItem(
                id = "ip",
                titleKey = "public_ip",
                summary = if (isVietnamese) "IP thật đang lộ trực tiếp" else "Real IP is exposed directly",
                detail = if (isVietnamese) {
                    "IP công khai: $publicIp • Hãy bật Lá chắn VPN để che chắn truy cập."
                } else {
                    "Public IP: $publicIp • Enable the VPN shield to protect your network traffic."
                },
                severity = AuditSeverity.WARNING
            )
        }

        // 2. DNS Leak Inspection
        val dnsJoined = if (dnsServers.isEmpty()) "System default" else dnsServers.joinToString(", ")
        val protectedDnsIps = setOf("94.140.14.14", "94.140.15.15", "194.242.2.4", "1.1.1.1", "1.0.0.1", "9.9.9.9", "149.112.112.112", "8.8.8.8", "8.8.4.4")
        val usingTunnelDns = dnsServers.any {
            it.startsWith("10.") || it.startsWith("100.64.") || it.startsWith("fd") || it.startsWith("fc") || protectedDnsIps.contains(it)
        }
        if (hasVpnTransport && (usingTunnelDns || dnsServers.isEmpty())) {
            checks += AuditCheckItem(
                id = "dns",
                titleKey = "dns_leak",
                summary = if (isVietnamese) "Không phát hiện rò rỉ DNS" else "No DNS leak detected",
                detail = if (isVietnamese) {
                    "DNS đang xử lý qua bộ lọc mã hóa DoH ($dnsJoined)."
                } else {
                    "DNS queries are handled via encrypted DoH resolver ($dnsJoined)."
                },
                severity = AuditSeverity.SECURE
            )
        } else {
            score -= 25
            checks += AuditCheckItem(
                id = "dns",
                titleKey = "dns_leak",
                summary = if (isVietnamese) "DNS nhà mạng đang xử lý trực tiếp" else "ISP/Network DNS is active",
                detail = if (isVietnamese) {
                    "Máy chủ DNS hiện tại: $dnsJoined. Khuyến nghị bật lọc DoH của LDP VPN."
                } else {
                    "Active DNS servers: $dnsJoined. Enable LDP VPN encrypted DoH shield."
                },
                severity = AuditSeverity.WARNING
            )
        }

        // 3. Wi-Fi / Cellular Security
        val transportLabel = when {
            hasWifi && hasVpnTransport -> "Wi-Fi + VPN"
            hasWifi -> "Wi-Fi"
            hasCellular && hasVpnTransport -> "Cellular + VPN"
            hasCellular -> "Cellular"
            hasVpnTransport -> "VPN"
            else -> if (isVietnamese) "Chưa rõ kết nối" else "Unknown Network"
        }

        val wifiSecuritySummary = evaluateWifiPosture(hasWifi, hasCellular, isValidated, hasVpnTransport, isVietnamese)
        if (wifiSecuritySummary.severity == AuditSeverity.WARNING) {
            score -= 20
        }
        checks += wifiSecuritySummary

        // 4. IPv6 Exposure Check
        val hasGlobalIpv6 = linkProps?.linkAddresses?.any { addr ->
            val inet = addr.address
            inet is Inet6Address && !inet.isLinkLocalAddress && !inet.isLoopbackAddress && !inet.hostAddress.orEmpty().startsWith("fd00:88:")
        } == true

        if (ipv6ProtectionEnabled || !hasGlobalIpv6) {
            checks += AuditCheckItem(
                id = "ipv6",
                titleKey = "ipv6",
                summary = if (isVietnamese) "IPv6 đã được kiểm soát" else "IPv6 traffic protected",
                detail = if (isVietnamese) {
                    "Lá chắn cô lập tuyến IPv6 đang bật để ngăn rò rỉ địa chỉ ngoài VPN."
                } else {
                    "IPv6 isolation is active to prevent address leaks outside the tunnel."
                },
                severity = AuditSeverity.SECURE
            )
        } else {
            score -= 10
            checks += AuditCheckItem(
                id = "ipv6",
                titleKey = "ipv6",
                summary = if (isVietnamese) "Phát hiện địa chỉ IPv6 công khai" else "Global IPv6 address detected",
                detail = if (isVietnamese) {
                    "Bật tính năng Chặn rò rỉ IPv6 trong Cài đặt để đảm bảo an toàn tối đa."
                } else {
                    "Enable IPv6 Leak Protection in Settings for full dual-stack safety."
                },
                severity = AuditSeverity.WARNING
            )
        }

        NetworkAuditReport(
            overallScore = score.coerceIn(10, 100),
            publicIp = publicIp,
            transportLabel = transportLabel,
            dnsServers = dnsServers,
            vpnActive = hasVpnTransport,
            items = checks,
            publicIpInfo = ipInfo,
            isp = ipInfo.isp
        )
    }

    @Suppress("DEPRECATION")
    private fun evaluateWifiPosture(
        hasWifi: Boolean,
        hasCellular: Boolean,
        isValidated: Boolean,
        hasVpn: Boolean,
        isVietnamese: Boolean
    ): AuditCheckItem {
        if (!hasWifi && !hasCellular) {
            return AuditCheckItem(
                id = "wifi",
                titleKey = "wifi",
                summary = if (isVietnamese) "Đang ngoại tuyến hoặc chưa xác thực mạng" else "Offline or unvalidated network",
                detail = if (isVietnamese) {
                    "Hãy kết nối Wi-Fi hoặc dữ liệu di động để kiểm tra đầy đủ."
                } else {
                    "Connect to Wi-Fi or mobile data to run full link diagnostics."
                },
                severity = AuditSeverity.INFO
            )
        }

        if (hasWifi) {
            val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val wifiInfo = runCatching { wifiManager?.connectionInfo }.getOrNull()
            val linkSpeed = runCatching { wifiInfo?.linkSpeed }.getOrNull() ?: -1
            val securityLabel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                when (runCatching { wifiInfo?.currentSecurityType }.getOrNull()) {
                    WifiInfo.SECURITY_TYPE_SAE -> "WPA3"
                    WifiInfo.SECURITY_TYPE_PSK -> "WPA2"
                    WifiInfo.SECURITY_TYPE_WEP -> "WEP"
                    WifiInfo.SECURITY_TYPE_OPEN -> "OPEN"
                    else -> "Secured Wi-Fi"
                }
            } else {
                "Wi-Fi"
            }

            val isWeakOrOpenWifi = securityLabel == "OPEN" || securityLabel == "WEP"
            return if (isWeakOrOpenWifi && !hasVpn) {
                AuditCheckItem(
                    id = "wifi",
                    titleKey = "wifi",
                    summary = if (securityLabel == "WEP") {
                        if (isVietnamese) "Wi-Fi mã hóa WEP yếu (Rủi ro cao)" else "Weak WEP Wi-Fi encryption detected"
                    } else {
                        if (isVietnamese) "Wi-Fi công cộng không mật khẩu (Rủi ro cao)" else "Open unencrypted Wi-Fi detected"
                    },
                    detail = if (isVietnamese) {
                        "Mạng không có mã hóa WPA2/WPA3 an toàn ($securityLabel). Nên bật LDP VPN ngay."
                    } else {
                        "This Wi-Fi uses $securityLabel instead of WPA2/WPA3. Keep LDP VPN enabled."
                    },
                    severity = AuditSeverity.WARNING
                )
            } else {
                val speedNote = if (linkSpeed > 0) " • ${linkSpeed} Mbps" else ""
                val validNote = if (isValidated) {
                    if (isVietnamese) "Đã xác thực Internet" else "Internet validated"
                } else {
                    if (isVietnamese) "Chờ xác thực" else "Pending validation"
                }
                AuditCheckItem(
                    id = "wifi",
                    titleKey = "wifi",
                    summary = if (isVietnamese) "Kết nối Wi-Fi ổn định ($securityLabel)" else "Wi-Fi link healthy ($securityLabel)",
                    detail = "$validNote$speedNote",
                    severity = AuditSeverity.SECURE
                )
            }
        }

        return AuditCheckItem(
            id = "wifi",
            titleKey = "wifi",
            summary = if (isVietnamese) "Mạng di động đang hoạt động" else "Cellular network active",
            detail = if (isValidated) {
                if (isVietnamese) "Kết nối di động đã xác thực và sẵn sàng định tuyến VPN." else "Cellular connection validated and ready for VPN routing."
            } else {
                if (isVietnamese) "Đang kiểm tra kết nối di động." else "Validating cellular link."
            },
            severity = AuditSeverity.SECURE
        )
    }

    companion object {
        private val IPV4_REGEX = Regex("^((25[0-5]|2[0-4]\\d|[01]?\\d\\d?)\\.){3}(25[0-5]|2[0-4]\\d|[01]?\\d\\d?)$")
        private val IPV6_CHAR_REGEX = Regex("^[0-9a-fA-F:]+$")

        fun isValidIpLiteral(candidate: String): Boolean {
            val clean = candidate.trim()
            if (clean.isEmpty() || clean.length > 64) return false
            if (IPV4_REGEX.matches(clean)) return true
            return clean.contains(':') && IPV6_CHAR_REGEX.matches(clean)
        }

        fun computeJitterMs(samples: List<Int>): Int {
            if (samples.size < 2) return if (samples.size == 1) 1 else -1
            var diffSum = 0
            for (i in 1 until samples.size) {
                diffSum += kotlin.math.abs(samples[i] - samples[i - 1])
            }
            return (diffSum.toFloat() / (samples.size - 1)).toInt().coerceAtLeast(1)
        }

        fun computePreGameCheckMetrics(samples: List<Int?>): PreGameNetworkCheckResult {
            val total = samples.size.coerceAtLeast(1)
            val valid = samples.filterNotNull().filter { it > 0 }
            if (valid.isEmpty()) {
                return PreGameNetworkCheckResult(
                    avgPingMs = -1,
                    jitterMs = -1,
                    packetLossPercent = 100,
                    stability = NetworkStability.UNSTABLE,
                    online = false,
                    samplesCount = total
                )
            }
            val lost = (total - valid.size).coerceAtLeast(0)
            val lossPercent = ((lost * 100f) / total).toInt().coerceIn(0, 100)
            val avgPing = valid.average().toInt().coerceAtLeast(1)
            val jitter = computeJitterMs(valid).coerceAtLeast(0)
            val stability = when {
                lossPercent == 0 && avgPing <= 85 && jitter <= 20 -> NetworkStability.STABLE
                lossPercent <= 20 && avgPing <= 150 && jitter <= 45 -> NetworkStability.MODERATE
                else -> NetworkStability.UNSTABLE
            }
            return PreGameNetworkCheckResult(
                avgPingMs = avgPing,
                jitterMs = jitter,
                packetLossPercent = lossPercent,
                stability = stability,
                online = true,
                samplesCount = total
            )
        }
    }
}
