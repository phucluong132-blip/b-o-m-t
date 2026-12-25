package com.example.vpn

import com.example.data.preferences.VpnMode
import java.net.InetAddress

data class SplitTunnelVerdict(
    val throughWireGuard: Boolean,
    val titleVi: String,
    val reasonVi: String
)

/**
 * Pure, honest split-tunnel route checker for apps, IPv4 addresses, and domains.
 */
object SplitTunnelChecker {

    fun checkApp(
        packageName: String,
        appLabel: String,
        ownPackageName: String,
        bypassedApps: Set<String>,
        activeMode: VpnMode
    ): SplitTunnelVerdict {
        if (packageName == ownPackageName) {
            return SplitTunnelVerdict(
                throughWireGuard = false,
                titleVi = "Đang bỏ qua — đi mạng gốc",
                reasonVi = "$appLabel là chính ứng dụng LDP VPN (luôn loại trừ để tránh lặp gói)."
            )
        }
        if (packageName in bypassedApps) {
            return SplitTunnelVerdict(
                throughWireGuard = false,
                titleVi = "Đang bỏ qua — đi mạng gốc",
                reasonVi = "$appLabel nằm trong danh sách 'Ứng dụng được bỏ qua' (addDisallowedApplication)."
            )
        }
        return when (activeMode) {
            VpnMode.WIREGUARD -> SplitTunnelVerdict(
                throughWireGuard = true,
                titleVi = "Đang đi qua hầm WireGuard",
                reasonVi = "$appLabel không nằm trong danh sách bỏ qua nên toàn bộ lưu lượng đi qua WireGuard."
            )
            VpnMode.DNS_FILTER -> SplitTunnelVerdict(
                throughWireGuard = false,
                titleVi = "Lọc DNS (không tạo hầm lưu lượng)",
                reasonVi = "Đang ở chế độ DNS & Lọc: truy vấn tên miền của $appLabel được lọc, lưu lượng dữ liệu vẫn đi mạng gốc."
            )
            VpnMode.GAME_FOCUS -> SplitTunnelVerdict(
                throughWireGuard = false,
                titleVi = "Bị chặn nền (Tập trung Game)",
                reasonVi = "$appLabel không nằm trong danh sách bỏ qua của chế độ Tập trung Game."
            )
        }
    }

    fun checkIpOrDomain(
        rawTarget: String,
        allowedIpsRaw: String,
        resolvedIpv4: String? = null
    ): SplitTunnelVerdict {
        val trimmed = rawTarget.trim()
        if (trimmed.isEmpty()) {
            return SplitTunnelVerdict(
                throughWireGuard = false,
                titleVi = "Chưa nhập địa chỉ",
                reasonVi = "Nhập IPv4 (vd: 192.168.1.1 hoặc 1.1.1.1) hoặc tên miền để kiểm tra."
            )
        }
        val ipStr = resolvedIpv4 ?: if (isIpv4Literal(trimmed)) trimmed else null
        if (ipStr != null) {
            val ipInt = ipv4ToInt(ipStr)
            if (ipInt != null) {
                val cidrs = allowedIpsRaw.split(',').map { it.trim() }.filter { it.isNotBlank() && it.contains('.') }
                val matched = cidrs.firstOrNull { cidrMatchesIpv4(it, ipInt) }
                val isLan = isRfc1918(ipInt)
                return if (matched != null) {
                    SplitTunnelVerdict(
                        throughWireGuard = true,
                        titleVi = "Đang đi qua hầm WireGuard",
                        reasonVi = "Địa chỉ $ipStr khớp dải AllowedIPs ($matched)."
                    )
                } else {
                    SplitTunnelVerdict(
                        throughWireGuard = false,
                        titleVi = "Đang bỏ qua — đi mạng gốc",
                        reasonVi = if (isLan) {
                            "Địa chỉ LAN nội bộ ($ipStr) nằm ngoài AllowedIPs nên truy cập thẳng Wi-Fi ở nhà."
                        } else {
                            "Địa chỉ $ipStr nằm ngoài danh sách AllowedIPs ($allowedIpsRaw)."
                        }
                    )
                }
            }
        }
        if (DnsRebindingGuard.isLocalSuffix(trimmed)) {
            return SplitTunnelVerdict(
                throughWireGuard = false,
                titleVi = "Đang bỏ qua — đi mạng gốc",
                reasonVi = "Tên miền nội bộ ($trimmed) đi trực tiếp trong mạng LAN."
            )
        }
        val hasDefault = allowedIpsRaw.contains("0.0.0.0/0")
        return if (hasDefault) {
            SplitTunnelVerdict(
                throughWireGuard = true,
                titleVi = "Đang đi qua hầm WireGuard",
                reasonVi = "AllowedIPs chứa 0.0.0.0/0 nên tên miền công cộng $trimmed đi qua WireGuard."
            )
        } else {
            SplitTunnelVerdict(
                throughWireGuard = false,
                titleVi = "Tùy IP phân giải / ngoài AllowedIPs",
                reasonVi = "AllowedIPs hiện là '$allowedIpsRaw' (không bao phủ toàn bộ 0.0.0.0/0)."
            )
        }
    }

    private fun isIpv4Literal(raw: String): Boolean {
        val parts = raw.split('.')
        return parts.size == 4 && parts.all { it.toIntOrNull() in 0..255 }
    }

    private fun ipv4ToInt(ip: String): Int? = runCatching {
        val bytes = InetAddress.getByName(ip).address
        if (bytes.size != 4) return null
        ((bytes[0].toInt() and 0xFF) shl 24) or
            ((bytes[1].toInt() and 0xFF) shl 16) or
            ((bytes[2].toInt() and 0xFF) shl 8) or
            (bytes[3].toInt() and 0xFF)
    }.getOrNull()

    private fun isRfc1918(ip: Int): Boolean {
        val b0 = (ip ushr 24) and 0xFF
        val b1 = (ip ushr 16) and 0xFF
        return b0 == 10 || (b0 == 172 && b1 in 16..31) || (b0 == 192 && b1 == 168) || b0 == 127
    }

    private fun cidrMatchesIpv4(cidr: String, targetIp: Int): Boolean {
        val netIpStr = cidr.substringBefore('/').trim()
        val prefix = if (cidr.contains('/')) cidr.substringAfter('/').trim().toIntOrNull() ?: return false else 32
        if (prefix !in 0..32) return false
        val netIp = ipv4ToInt(netIpStr) ?: return false
        if (prefix == 0) return true
        val mask = (-1) shl (32 - prefix)
        return (targetIp and mask) == (netIp and mask)
    }
}
