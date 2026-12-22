package com.example.vpn

/**
 * Ultra-lightweight in-RAM LRU DNS response cache capped at [MAX_ENTRIES] entries with
 * stale-while-revalidate (SWR) so repeated and near-expiry lookups return instantly
 * without stalling web pages or bloating RAM on 2-4GB devices.
 *
 * Rewrites the 2-byte DNS transaction ID on cache hit so callers always receive a
 * protocol-valid reply matching their incoming query.
 */
object DnsRamCache {
    const val MAX_ENTRIES = 180
    const val DEFAULT_TTL_MS = 120_000L
    const val REFRESH_BEFORE_EXPIRY_MS = 25_000L
    const val STALE_GRACE_MS = 60_000L

    data class LookupResult(
        val length: Int,
        val needsRevalidate: Boolean = false,
        val isStale: Boolean = false
    ) {
        val isHit: Boolean get() = length > 0
    }

    private class CacheEntry(
        val responseBytes: ByteArray,
        val expiresAtMillis: Long,
        val staleUntilMillis: Long
    )

    private val lock = Any()
    private val map = object : LinkedHashMap<String, CacheEntry>(MAX_ENTRIES + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CacheEntry>?): Boolean {
            return size > MAX_ENTRIES
        }
    }

    fun buildKey(domain: String, queryPayload: ByteArray): String? {
        val cleanDomain = domain.trim().lowercase().trimEnd('.')
        if (cleanDomain.isEmpty()) return null
        val qtype = extractQueryType(queryPayload)
        return "$cleanDomain:$qtype"
    }

    fun getInto(
        key: String,
        queryPayload: ByteArray,
        outBuffer: ByteArray,
        nowMillis: Long = System.currentTimeMillis()
    ): Int = getWithStatusInto(key, queryPayload, outBuffer, nowMillis).length

    fun getWithStatusInto(
        key: String,
        queryPayload: ByteArray,
        outBuffer: ByteArray,
        nowMillis: Long = System.currentTimeMillis()
    ): LookupResult {
        if (queryPayload.size < 2) return LookupResult(-1)
        val cachedBytes: ByteArray
        val isStale: Boolean
        val needsRevalidate: Boolean
        synchronized(lock) {
            val entry = map[key] ?: return LookupResult(-1)
            if (nowMillis > entry.staleUntilMillis) {
                map.remove(key)
                return LookupResult(-1)
            }
            if (entry.responseBytes.size > outBuffer.size || entry.responseBytes.size < 12) {
                return LookupResult(-1)
            }
            cachedBytes = entry.responseBytes
            isStale = nowMillis > entry.expiresAtMillis
            needsRevalidate = isStale || nowMillis >= (entry.expiresAtMillis - REFRESH_BEFORE_EXPIRY_MS)
        }
        System.arraycopy(cachedBytes, 0, outBuffer, 0, cachedBytes.size)
        // Patch the 2-byte DNS transaction ID to match the current query
        outBuffer[0] = queryPayload[0]
        outBuffer[1] = queryPayload[1]
        return LookupResult(
            length = cachedBytes.size,
            needsRevalidate = needsRevalidate,
            isStale = isStale
        )
    }

    fun put(
        key: String,
        responseBuffer: ByteArray,
        responseLength: Int,
        ttlMillis: Long = DEFAULT_TTL_MS,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        if (key.isBlank() || responseLength < 12 || responseLength > responseBuffer.size) return
        // Do not cache SERVFAIL / truncated replies (TC bit set in byte 2 or rcode == 2)
        val rcode = responseBuffer[3].toInt() and 0x0F
        val truncated = (responseBuffer[2].toInt() and 0x02) != 0
        if (truncated || rcode == 2) return

        val effectiveTtl = ttlMillis.coerceIn(5_000L, 600_000L)
        val copy = responseBuffer.copyOf(responseLength)
        synchronized(lock) {
            map[key] = CacheEntry(
                responseBytes = copy,
                expiresAtMillis = nowMillis + effectiveTtl,
                staleUntilMillis = nowMillis + effectiveTtl + STALE_GRACE_MS
            )
        }
    }

    fun size(): Int = synchronized(lock) { map.size }

    fun clear() {
        synchronized(lock) {
            map.clear()
        }
    }

    internal fun extractQueryType(queryPayload: ByteArray): Int {
        if (queryPayload.size < 17) return 1
        var idx = 12
        while (idx < queryPayload.size) {
            val len = queryPayload[idx].toInt() and 0xFF
            if (len == 0) {
                idx++
                break
            }
            if ((len and 0xC0) == 0xC0) {
                idx += 2
                break
            }
            idx += 1 + len
        }
        return if (idx + 2 <= queryPayload.size) {
            ((queryPayload[idx].toInt() and 0xFF) shl 8) or (queryPayload[idx + 1].toInt() and 0xFF)
        } else {
            1
        }
    }
}
