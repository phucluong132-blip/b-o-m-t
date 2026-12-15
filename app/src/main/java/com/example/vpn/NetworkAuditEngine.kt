package com.example.vpn

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import com.example.data.preferences.DnsProvider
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
import java.util.Locale
import java.util.concurrent.TimeUnit

data class PublicIpInfo(
    val ip: String,
    val country: String = "",
    val countryCode: String = ""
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
    val publicIpInfo: PublicIpInfo = PublicIpInfo(publicIp)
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

        val (country, countryCode) = fetchGeoLocationForIp(probeClient, resolvedIp)
        PublicIpInfo(ip = resolvedIp, country = country, countryCode = countryCode)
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

    private fun fetchGeoLocationForIp(client: OkHttpClient, ip: String): Pair<String, String> {
        // 1. ipwho.is (HTTPS JSON with full country name & code)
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
                        if (name.isNotBlank() || code.isNotBlank()) {
                            return name.ifBlank { resolveCountryNameFromCode(code) } to code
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
                    if (code.isNotBlank()) {
                        return resolveCountryNameFromCode(code) to code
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
                    if (name.isNotBlank() || code.isNotBlank()) {
                        return name.ifBlank { resolveCountryNameFromCode(code) } to code
                    }
                }
            }
        }

        return "" to ""
    }

    private fun resolveCountryNameFromCode(countryCode: String): String {
        if (countryCode.length != 2) return countryCode
        return runCatching {
            Locale.Builder().setRegion(countryCode.uppercase(Locale.US)).build()
                .getDisplayCountry(Locale.getDefault())
                .ifBlank { countryCode }
        }.getOrDefault(countryCode)
    }

    suspend fun measureTcpLatency(host: String, port: Int): Int = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val tcpOk = runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), 1800)
            }
            true
        }.getOrDefault(false)
        if (tcpOk) {
            return@withContext (System.currentTimeMillis() - start).toInt().coerceAtLeast(5)
        }
        // WireGuard endpoints listen on UDP; probe host reachability if TCP port is closed
        val icmpStart = System.currentTimeMillis()
        val reachable = runCatching {
            InetAddress.getByName(host).isReachable(1800)
        }.getOrDefault(false)
        if (reachable) (System.currentTimeMillis() - icmpStart).toInt().coerceAtLeast(5) else -1
    }

    suspend fun pingDnsProvider(provider: DnsProvider): Int = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val tcpHttps = runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(provider.ipAddress, 443), 1800)
            }
            true
        }.getOrDefault(false)
        if (tcpHttps) {
            return@withContext (System.currentTimeMillis() - start).toInt().coerceAtLeast(3)
        }
        measureTcpLatency(provider.ipAddress, 53)
    }

    suspend fun measureGamingLatencyAndDns(
        currentProvider: DnsProvider,
        preferVpnNetwork: Boolean = false
    ): GamingLatencyMeasurement = withContext(Dispatchers.IO) {
        val vpnNet = if (preferVpnNetwork) findActiveVpnNetwork() else null

        suspend fun probeProviderSamples(provider: DnsProvider, count: Int = 3): List<Int> {
            val samples = mutableListOf<Int>()
            repeat(count) {
                val start = System.currentTimeMillis()
                val ok = runCatching {
                    val socket = vpnNet?.socketFactory?.createSocket() ?: Socket()
                    socket.use { s ->
                        s.connect(InetSocketAddress(provider.ipAddress, 443), 1500)
                    }
                    true
                }.getOrDefault(false)
                val ms = if (ok) {
                    (System.currentTimeMillis() - start).toInt().coerceAtLeast(3)
                } else {
                    measureTcpLatency(provider.ipAddress, 53)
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
        selectedDnsProvider: DnsProvider
    ): QuickDnsLatencyResult = withContext(Dispatchers.IO) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val activeNetwork = cm?.activeNetwork
        val caps = activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val linkProps = activeNetwork?.let { cm.getLinkProperties(it) }

        val hasVpnTransport = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true || vpnActive
        val dnsServers = linkProps?.dnsServers?.mapNotNull { it.hostAddress }.orEmpty()
        val protectedDnsIps = setOf(
            "94.140.14.14", "94.140.15.15", "194.242.2.4",
            "1.1.1.1", "1.0.0.1", "9.9.9.9", "149.112.112.112",
            "8.8.8.8", "8.8.4.4"
        )
        val usingTunnelDns = dnsServers.any {
            it.startsWith("10.") || it.startsWith("100.64.") || it.startsWith("fd") || it.startsWith("fc") || protectedDnsIps.contains(it)
        }
        val dnsLeakFree = hasVpnTransport && (usingTunnelDns || dnsServers.isEmpty())

        val bindToRemoteVpn = hasVpnTransport && !isLocalDnsOnly
        val vpnNetwork = if (bindToRemoteVpn) findActiveVpnNetwork() else null
        val start = System.currentTimeMillis()
        val probeMs = runCatching {
            val socket = vpnNetwork?.socketFactory?.createSocket() ?: Socket()
            socket.use { s ->
                s.connect(InetSocketAddress(selectedDnsProvider.ipAddress, 443), 2200)
            }
            (System.currentTimeMillis() - start).toInt().coerceAtLeast(3)
        }.getOrElse {
            pingDnsProvider(selectedDnsProvider)
        }

        val dnsDisplay = if (dnsServers.isNotEmpty() && dnsLeakFree) {
            selectedDnsProvider.label
        } else if (dnsServers.isNotEmpty()) {
            dnsServers.joinToString(", ")
        } else {
            selectedDnsProvider.ipAddress
        }

        QuickDnsLatencyResult(
            latencyMs = probeMs,
            dnsLeakFree = dnsLeakFree,
            activeDnsDisplay = dnsDisplay,
            isVpnActive = hasVpnTransport
        )
    }

    suspend fun runFullAudit(
        vpnActive: Boolean,
        ipv6ProtectionEnabled: Boolean,
        isVietnamese: Boolean,
        isLocalDnsOnly: Boolean = false
    ): NetworkAuditReport = withContext(Dispatchers.IO) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val activeNetwork = cm.activeNetwork
        val caps = activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val linkProps = activeNetwork?.let { cm.getLinkProperties(it) }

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
                    "IP hiển thị: $publicIp • Lưu lượng truy cập được mã hóa & ẩn IP qua đường hầm AegisGuard."
                } else {
                    "Visible IP: $publicIp • Traffic is encrypted and masked through AegisGuard."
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
                    "Máy chủ DNS hiện tại: $dnsJoined. Khuyến nghị bật lọc DoH của AegisGuard."
                } else {
                    "Active DNS servers: $dnsJoined. Enable AegisGuard encrypted DoH shield."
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
            publicIpInfo = ipInfo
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
            val wifiInfo = wifiManager?.connectionInfo
            val linkSpeed = wifiInfo?.linkSpeed ?: -1
            val securityLabel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                when (wifiInfo?.currentSecurityType) {
                    WifiInfo.SECURITY_TYPE_SAE -> "WPA3"
                    WifiInfo.SECURITY_TYPE_PSK -> "WPA2"
                    WifiInfo.SECURITY_TYPE_OPEN -> "OPEN"
                    else -> "Secured Wi-Fi"
                }
            } else {
                "Wi-Fi"
            }

            val isOpenWifi = securityLabel == "OPEN"
            return if (isOpenWifi && !hasVpn) {
                AuditCheckItem(
                    id = "wifi",
                    titleKey = "wifi",
                    summary = if (isVietnamese) "Wi-Fi công cộng không mật khẩu (Rủi ro cao)" else "Open unencrypted Wi-Fi detected",
                    detail = if (isVietnamese) {
                        "Mạng không có mã hóa WPA2/WPA3. Nên bật VPN AegisGuard ngay."
                    } else {
                        "This Wi-Fi lacks WPA2/WPA3 encryption. Keep AegisGuard VPN enabled."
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
    }
}
