package com.example.vpn

/**
 * Lightweight in-RAM LRU DNS cache with stale-while-revalidate (SWR) prefetch signaling.
 * Capped at [MAX_ENTRIES] entries (~80-120 KB max) for 2-4 GB RAM devices.
 * Never persists any queried domains to disk.
 */
class DnsRamCache(
    private val maxEntries: Int = MAX_ENTRIES,
    private val nowMsProvider: () -> Long = { System.currentTimeMillis() }
) {
    data class LookupResult(
        val response: ByteArray,
        val isStale: Boolean,
        val needsPrefetch: Boolean
    )

    private class CacheEntry(
        val response: ByteArray,
        val storedAtMs: Long,
        val ttlMs: Long,
        val expiresAtMs: Long,
        val staleUntilMs: Long
    )

    private val map = object : LinkedHashMap<String, CacheEntry>(maxEntries + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CacheEntry>?): Boolean {
            return size > maxEntries
        }
    }

    @Synchronized
    fun get(domain: String, qType: Int, txId: Int): LookupResult? {
        if (domain.isBlank() || qType <= 0) return null
        val key = buildKey(domain, qType)
        val entry = map[key] ?: return null
        val now = nowMsProvider()
        if (now > entry.staleUntilMs) {
            map.remove(key)
            return null
        }
        val copy = entry.response.copyOf()
        if (copy.size >= 2) {
            copy[0] = ((txId ushr 8) and 0xFF).toByte()
            copy[1] = (txId and 0xFF).toByte()
        }
        val isStale = now > entry.expiresAtMs
        val elapsedMs = (now - entry.storedAtMs).coerceAtLeast(0L)
        val needsPrefetch = isStale || (entry.ttlMs > 0L && elapsedMs >= (entry.ttlMs * PREFETCH_RATIO))
        return LookupResult(
            response = copy,
            isStale = isStale,
            needsPrefetch = needsPrefetch
        )
    }

    @Synchronized
    fun put(domain: String, qType: Int, response: ByteArray) {
        if (domain.isBlank() || qType <= 0 || response.size < 12) return
        // Do not cache truncated (TC), SERVFAIL, or error responses other than NOERROR/NXDOMAIN
        val flags = ((response[2].toInt() and 0xFF) shl 8) or (response[3].toInt() and 0xFF)
        val isResponse = (flags and 0x8000) != 0
        val isTruncated = (flags and 0x0200) != 0
        val rcode = flags and 0x000F
        if (!isResponse || isTruncated || (rcode != 0 && rcode != 3)) return

        val ttlSeconds = if (rcode == 3) {
            NEGATIVE_CACHE_TTL_SEC
        } else {
            extractMinTtlSeconds(response)
        }
        val ttlMs = ttlSeconds.coerceIn(MIN_TTL_SEC, MAX_TTL_SEC) * 1000L
        val now = nowMsProvider()
        val staleWindowMs = if (rcode == 3) 0L else STALE_WINDOW_MS
        map[buildKey(domain, qType)] = CacheEntry(
            response = response.copyOf(),
            storedAtMs = now,
            ttlMs = ttlMs,
            expiresAtMs = now + ttlMs,
            staleUntilMs = now + ttlMs + staleWindowMs
        )
    }

    @Synchronized
    fun clear() {
        map.clear()
    }

    @Synchronized
    fun size(): Int = map.size

    private fun buildKey(domain: String, qType: Int): String = "${domain.lowercase()}|$qType"

    companion object {
        const val MAX_ENTRIES = 200
        private const val MIN_TTL_SEC = 15L
        private const val MAX_TTL_SEC = 600L
        private const val NEGATIVE_CACHE_TTL_SEC = 30L
        private const val STALE_WINDOW_MS = 45_000L
        private const val PREFETCH_RATIO = 0.78

        internal fun extractMinTtlSeconds(dnsPacket: ByteArray): Long {
            if (dnsPacket.size < 12) return 60L
            val qdCount = readU16(dnsPacket, 4)
            val anCount = readU16(dnsPacket, 6)
            if (anCount == 0) return 60L

            var offset = 12
            repeat(qdCount) {
                offset = skipDnsName(dnsPacket, offset)
                if (offset < 0 || offset + 4 > dnsPacket.size) return 60L
                offset += 4
            }

            var minTtl = Long.MAX_VALUE
            repeat(anCount) {
                offset = skipDnsName(dnsPacket, offset)
                if (offset < 0 || offset + 10 > dnsPacket.size) {
                    return if (minTtl == Long.MAX_VALUE) 60L else minTtl
                }
                val ttl = readU32(dnsPacket, offset + 4)
                val rdLen = readU16(dnsPacket, offset + 8)
                if (ttl in 1 until minTtl) {
                    minTtl = ttl
                }
                offset += 10 + rdLen
                if (offset > dnsPacket.size) {
                    return if (minTtl == Long.MAX_VALUE) 60L else minTtl
                }
            }
            return if (minTtl == Long.MAX_VALUE) 60L else minTtl
        }

        private fun skipDnsName(data: ByteArray, startOffset: Int): Int {
            var offset = startOffset
            var jumps = 0
            while (offset < data.size && jumps < 128) {
                val len = data[offset].toInt() and 0xFF
                if (len == 0) return offset + 1
                if ((len and 0xC0) == 0xC0) {
                    return if (offset + 2 <= data.size) offset + 2 else -1
                }
                offset += len + 1
                jumps++
            }
            return -1
        }

        private fun readU16(data: ByteArray, offset: Int): Int =
            ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)

        private fun readU32(data: ByteArray, offset: Int): Long =
            ((data[offset].toLong() and 0xFF) shl 24) or
                ((data[offset + 1].toLong() and 0xFF) shl 16) or
                ((data[offset + 2].toLong() and 0xFF) shl 8) or
                (data[offset + 3].toLong() and 0xFF)
    }
}
