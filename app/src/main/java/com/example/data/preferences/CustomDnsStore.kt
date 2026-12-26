package com.example.data.preferences

import android.content.Context
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.util.UUID

data class CustomDnsEntry(
    val id: String,
    val label: String,
    val ipv4: String,
    val dohUrl: String = "",
    val dotHost: String = ""
) {
    fun toTarget(): DnsServerTarget = DnsServerTarget(
        id = "custom:$id",
        label = label,
        primaryIp = ipv4,
        secondaryIp = ipv4,
        dohUrl = dohUrl,
        dotHost = dotHost,
        isCustom = true
    )
}

/**
 * Unified representation of either a built-in [DnsProvider] or a user-defined [CustomDnsEntry].
 */
data class DnsServerTarget(
    val id: String,
    val label: String,
    val primaryIp: String,
    val secondaryIp: String,
    val dohUrl: String,
    val dotHost: String,
    val isCustom: Boolean = false
) {
    companion object {
        fun fromProvider(p: DnsProvider): DnsServerTarget = DnsServerTarget(
            id = p.name,
            label = p.label,
            primaryIp = p.primaryIp,
            secondaryIp = p.secondaryIp,
            dohUrl = p.dohUrl,
            dotHost = p.dotHost,
            isCustom = false
        )
    }
}

/**
 * Persistent MODE_PRIVATE store for user-defined Custom DNS servers with strict format validation.
 */
class CustomDnsStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun loadAll(): List<CustomDnsEntry> = decodeJson(prefs.getString(KEY_LIST, null))

    @Synchronized
    fun saveAll(entries: List<CustomDnsEntry>) {
        prefs.edit { putString(KEY_LIST, encodeJson(entries.take(MAX_ENTRIES))) }
    }

    @Synchronized
    fun upsert(entry: CustomDnsEntry): Result<List<CustomDnsEntry>> {
        val validated = validate(entry.label, entry.ipv4, entry.dohUrl, entry.dotHost, entry.id)
            .getOrElse { return Result.failure(it) }
        val current = loadAll().toMutableList()
        val idx = current.indexOfFirst { it.id == validated.id }
        if (idx >= 0) {
            current[idx] = validated
        } else {
            if (current.size >= MAX_ENTRIES) {
                return Result.failure(IllegalArgumentException("Tối đa $MAX_ENTRIES máy chủ DNS riêng."))
            }
            current.add(validated)
        }
        saveAll(current)
        return Result.success(current)
    }

    @Synchronized
    fun delete(id: String): List<CustomDnsEntry> {
        val next = loadAll().filterNot { it.id == id }
        saveAll(next)
        return next
    }

    @Synchronized
    fun clear() {
        prefs.edit { remove(KEY_LIST) }
    }

    companion object {
        private const val PREFS_NAME = "ldp_custom_dns"
        private const val KEY_LIST = "entries_json"
        const val MAX_ENTRIES = 12

        fun validate(
            rawLabel: String,
            rawIpv4: String,
            rawDohUrl: String = "",
            rawDotHost: String = "",
            existingId: String? = null
        ): Result<CustomDnsEntry> {
            val label = rawLabel.trim()
            if (label.isEmpty()) {
                return Result.failure(IllegalArgumentException("Vui lòng nhập tên gợi nhớ."))
            }
            val ipv4 = rawIpv4.trim()
            if (!isValidIpv4(ipv4)) {
                return Result.failure(IllegalArgumentException("Địa chỉ IPv4 không hợp lệ (vd: 1.1.1.1)."))
            }
            val doh = rawDohUrl.trim()
            if (doh.isNotEmpty() && !isValidHttpsUrl(doh)) {
                return Result.failure(IllegalArgumentException("DoH URL phải bắt đầu bằng https:// và hợp lệ."))
            }
            val dot = rawDotHost.trim().lowercase()
            if (dot.isNotEmpty() && !isValidHostname(dot)) {
                return Result.failure(IllegalArgumentException("DoT hostname không hợp lệ (vd: dns.example.com)."))
            }
            return Result.success(
                CustomDnsEntry(
                    id = existingId?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString(),
                    label = label.take(40),
                    ipv4 = ipv4,
                    dohUrl = doh,
                    dotHost = dot
                )
            )
        }

        fun isValidIpv4(raw: String): Boolean {
            val parts = raw.split('.')
            if (parts.size != 4) return false
            return parts.all { p ->
                p.isNotEmpty() && p.all { it in '0'..'9' } &&
                    (p.length == 1 || !p.startsWith('0')) &&
                    (p.toIntOrNull() in 0..255)
            }
        }

        fun isValidHttpsUrl(raw: String): Boolean {
            if (!raw.startsWith("https://")) return false
            if (raw.contains(' ') || raw.contains('\n') || raw.contains('\t')) return false
            val withoutScheme = raw.removePrefix("https://")
            val hostPort = withoutScheme.substringBefore('/').substringBefore('?').substringBefore('#')
            val host = hostPort.substringBefore(':').lowercase()
            return isValidHostname(host) || isValidIpv4(host)
        }

        fun isValidHostname(raw: String): Boolean {
            val s = raw.trim().lowercase()
            if (s.isEmpty() || s.length > 253 || !s.contains('.') || s.contains("..")) return false
            val labels = s.split('.')
            return labels.all { lbl ->
                lbl.isNotEmpty() && lbl.length <= 63 &&
                    !lbl.startsWith('-') && !lbl.endsWith('-') &&
                    lbl.all { (it in 'a'..'z') || (it in '0'..'9') || it == '-' }
            }
        }

        /** Strict DoH hostname match via parsed URI host (prevents substring spoofing). */
        fun matchesDohHost(dohUrl: String, hostname: String): Boolean {
            if (dohUrl.isBlank() || hostname.isBlank()) return false
            return runCatching {
                val host = URI(dohUrl.trim()).host ?: return false
                host.equals(hostname.trim(), ignoreCase = true)
            }.getOrDefault(false)
        }

        fun encodeJson(entries: List<CustomDnsEntry>): String {
            val arr = JSONArray()
            for (e in entries) {
                arr.put(
                    JSONObject().apply {
                        put("id", e.id)
                        put("label", e.label)
                        put("ipv4", e.ipv4)
                        put("dohUrl", e.dohUrl)
                        put("dotHost", e.dotHost)
                    }
                )
            }
            return arr.toString()
        }

        fun decodeJson(raw: String?): List<CustomDnsEntry> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(raw)
                val out = ArrayList<CustomDnsEntry>(arr.length())
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val entry = validate(
                        rawLabel = obj.optString("label"),
                        rawIpv4 = obj.optString("ipv4"),
                        rawDohUrl = obj.optString("dohUrl"),
                        rawDotHost = obj.optString("dotHost"),
                        existingId = obj.optString("id")
                    ).getOrNull() ?: continue
                    out.add(entry)
                }
                out
            }.getOrDefault(emptyList())
        }
    }
}
