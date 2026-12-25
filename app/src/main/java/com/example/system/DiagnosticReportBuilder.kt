package com.example.system

import android.os.Build
import com.example.data.preferences.AppPreferences
import com.example.vpn.VpnRuntimeState

/**
 * Builds an anonymized plain-text diagnostic report (.txt) for SAF export.
 * STRICTLY masks/strips PrivateKey, PresharedKey, PIN hash, full WireGuard endpoint IPs,
 * and never includes any queried domain names.
 */
object DiagnosticReportBuilder {

    fun buildReport(
        versionName: String,
        versionCode: Int,
        prefs: AppPreferences,
        runtime: VpnRuntimeState,
        blocklistDiskBytes: Long,
        techEvents: List<String>,
        wgMtu: Int? = null,
        androidApi: Int = Build.VERSION.SDK_INT,
        deviceLabel: String = "${Build.MANUFACTURER} ${Build.MODEL}"
    ): String {
        val maskedEndpoint = maskEndpoint(runtime.wgEndpoint)
        val raw = buildString {
            appendLine("=== BÁO CÁO CHẨN ĐOÁN ẨN DANH — LDP VPN ===")
            appendLine("Phiên bản: $versionName (build $versionCode)")
            appendLine("Android API: $androidApi | Thiết bị: ${deviceLabel.trim()}")
            appendLine("Chế độ cấu hình: ${prefs.vpnMode.name} | Giao thức DNS: ${prefs.dnsProtocol.name}")
            appendLine("DNS chính: ${prefs.dnsProvider.name} | DNS dự phòng: ${prefs.secondaryDnsProvider?.name ?: "Không"}")
            appendLine("Strict Fail-Closed: ${prefs.strictFailClosed} | SafeSearch: ${prefs.safeSearchEnabled} | Anti-Rebinding: ${prefs.antiRebindingEnabled}")
            appendLine("Chặn rò IPv6 (AAAA): ${prefs.blockIpv6DnsLeak} | Wi-Fi/4G tách riêng: ${prefs.networkProfileOverrideEnabled}")
            appendLine("Trạng thái VPN: ${runtime.status.name} | Mạng nền: ${runtime.networkTransportLabel.ifBlank { "Không rõ" }}")
            appendLine("Private DNS xung đột: ${runtime.privateDnsConflictActive}")
            appendLine("Lockdown VPN xung đột: ${runtime.lockdownVpnDetected}")
            appendLine("Captive Portal: ${runtime.captivePortalDetected}")
            appendLine("WireGuard Endpoint (đã che): $maskedEndpoint | MTU: ${wgMtu?.toString() ?: prefs.wgMtuMode.labelVi}")
            appendLine("Cache DNS mục: ${runtime.dnsCacheSize} | Blocklist đĩa: ${AppHealthHelper.formatBytes(blocklistDiskBytes)}")
            appendLine("Sự kiện kỹ thuật gần nhất (${techEvents.size}):")
            if (techEvents.isEmpty()) {
                appendLine("  (Trống)")
            } else {
                for (ev in techEvents.take(10)) {
                    appendLine("  - ${redactSecrets(ev)}")
                }
            }
            appendLine("=== HẾT BÁO CÁO (KHÔNG CHỨA KHÓA BÍ MẬT / PIN / LỊCH SỬ TÊN MIỀN) ===")
        }
        return redactSecrets(raw)
    }

    fun maskEndpoint(rawEndpoint: String): String {
        val ep = rawEndpoint.trim()
        if (ep.isEmpty()) return "Chưa kết nối"
        val port = ep.substringAfterLast(':', "")
        val host = ep.substringBeforeLast(':', ep)
        val maskedHost = when {
            host.contains('.') && host.split('.').size == 4 -> {
                val p = host.split('.')
                "${p[0]}.${p[1]}.*.*"
            }
            host.contains('.') -> {
                val tld = host.substringAfterLast('.')
                "***.$tld"
            }
            else -> "***"
        }
        return if (port.isNotBlank() && port != host) "$maskedHost:$port" else maskedHost
    }

    /** Strips any accidental PrivateKey, PresharedKey, pin_hash, or Base64 32-byte key patterns. */
    fun redactSecrets(input: String): String {
        return input
            .replace(Regex("(?i)(privatekey|presharedkey|pin_hash|pinhash|salt)\\s*[:=]\\s*\\S+"), "$1=[ĐÃ ẨN]")
            .replace(Regex("\\b[A-Za-z0-9+/]{43}="), "[KEY_ĐÃ_ẨN]")
    }
}
