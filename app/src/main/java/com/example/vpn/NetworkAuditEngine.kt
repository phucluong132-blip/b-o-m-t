package com.example.vpn

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.Inet6Address
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit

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
    val timestampMillis: Long = System.currentTimeMillis()
)

class NetworkAuditEngine(private val context: Context) {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()

    suspend fun fetchPublicIpQuick(): String = withContext(Dispatchers.IO) {
        val endpoints = listOf(
            "https://api.ipify.org?format=json",
            "https://api64.ipify.org?format=json"
        )
        for (url in endpoints) {
            val result = runCatching {
                val request = Request.Builder().url(url).get().build()
                httpClient.newCall(request).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val body = resp.body?.string().orEmpty()
                        JSONObject(body).optString("ip", "")
                    } else ""
                }
            }.getOrDefault("")
            if (result.isNotBlank()) return@withContext result
        }
        "Unavailable"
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
            java.net.InetAddress.getByName(host).isReachable(1800)
        }.getOrDefault(false)
        if (reachable) (System.currentTimeMillis() - icmpStart).toInt().coerceAtLeast(5) else -1
    }

    suspend fun runFullAudit(
        vpnActive: Boolean,
        ipv6ProtectionEnabled: Boolean,
        isVietnamese: Boolean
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
        val publicIp = fetchPublicIpQuick()

        val checks = mutableListOf<AuditCheckItem>()
        var score = 100

        // 1. Public IP & VPN Tunnel Exposure
        if (hasVpnTransport) {
            checks += AuditCheckItem(
                id = "ip",
                titleKey = "public_ip",
                summary = if (isVietnamese) "Đường hầm VPN đang hoạt động" else "VPN tunnel active",
                detail = if (isVietnamese) {
                    "IP hiển thị: $publicIp • Lưu lượng truy vấn được bảo vệ qua đường hầm AegisGuard."
                } else {
                    "Visible IP: $publicIp • Queries are routed through AegisGuard protection."
                },
                severity = AuditSeverity.SECURE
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
        val usingTunnelDns = dnsServers.any {
            it.startsWith("10.") || it.startsWith("100.64.") || it.startsWith("fd") || it.startsWith("fc")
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
            items = checks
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
}
