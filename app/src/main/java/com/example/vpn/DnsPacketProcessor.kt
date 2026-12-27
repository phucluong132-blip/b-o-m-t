package com.example.vpn

import java.net.InetAddress

data class ParsedDnsQuery(
    val isIpv6: Boolean,
    val srcIp: ByteArray,
    val dstIp: ByteArray,
    val srcPort: Int,
    val dstPort: Int,
    val dnsPayload: ByteArray,
    val txId: Int,
    val domain: String,
    val qType: Int,
    val qClass: Int,
    val questionEndOffset: Int
)

data class ParsedDnsAnswers(
    val cnameChain: List<String>,
    val addresses: List<InetAddress>,
    val minTtlSec: Long
)

/**
 * Zero-bloat IPv4/IPv6 + UDP/TCP DNS parser, strict reply validator, loop-safe CNAME/IP decoder,
 * query/response rewriter (for SafeSearch), and NXDOMAIN/NODATA builder.
 */
object DnsPacketProcessor {

    private const val PROTO_TCP = 6
    private const val PROTO_UDP = 17
    private const val DNS_PORT = 53
    private const val MAX_DNS_PACKET_BYTES = 4096
    private const val MAX_COMPRESSION_JUMPS = 16

    const val QTYPE_A = 1
    const val QTYPE_CNAME = 5
    const val QTYPE_AAAA = 28
    const val QTYPE_SVCB = 64
    const val QTYPE_HTTPS = 65

    fun parseUdpDnsQuery(packet: ByteArray, length: Int): ParsedDnsQuery? {
        if (length < 28) return null
        val version = (packet[0].toInt() ushr 4) and 0x0F
        return when (version) {
            4 -> parseIpv4UdpDns(packet, length)
            6 -> parseIpv6UdpDns(packet, length)
            else -> null
        }
    }

    private fun parseIpv4UdpDns(packet: ByteArray, length: Int): ParsedDnsQuery? {
        val ihl = (packet[0].toInt() and 0x0F) * 4
        if (ihl < 20 || length < ihl + 8 + 12) return null
        if ((packet[9].toInt() and 0xFF) != PROTO_UDP) return null

        val dstPort = readU16(packet, ihl + 2)
        if (dstPort != DNS_PORT) return null
        val srcPort = readU16(packet, ihl)
        val udpLen = readU16(packet, ihl + 4)
        val dnsOffset = ihl + 8
        val dnsLen = (udpLen - 8).coerceAtMost(length - dnsOffset)
        if (dnsLen < 12 || dnsLen > MAX_DNS_PACKET_BYTES) return null

        val dnsPayload = packet.copyOfRange(dnsOffset, dnsOffset + dnsLen)
        val parsedMeta = parseDnsQuestion(dnsPayload) ?: return null

        return ParsedDnsQuery(
            isIpv6 = false,
            srcIp = packet.copyOfRange(12, 16),
            dstIp = packet.copyOfRange(16, 20),
            srcPort = srcPort,
            dstPort = dstPort,
            dnsPayload = dnsPayload,
            txId = parsedMeta.txId,
            domain = parsedMeta.domain,
            qType = parsedMeta.qType,
            qClass = parsedMeta.qClass,
            questionEndOffset = parsedMeta.questionEndOffset
        )
    }

    private fun parseIpv6UdpDns(packet: ByteArray, length: Int): ParsedDnsQuery? {
        if (length < 40 + 8 + 12) return null
        if ((packet[6].toInt() and 0xFF) != PROTO_UDP) return null

        val srcPort = readU16(packet, 40)
        val dstPort = readU16(packet, 42)
        if (dstPort != DNS_PORT) return null
        val udpLen = readU16(packet, 44)
        val dnsOffset = 48
        val dnsLen = (udpLen - 8).coerceAtMost(length - dnsOffset)
        if (dnsLen < 12 || dnsLen > MAX_DNS_PACKET_BYTES) return null

        val dnsPayload = packet.copyOfRange(dnsOffset, dnsOffset + dnsLen)
        val parsedMeta = parseDnsQuestion(dnsPayload) ?: return null

        return ParsedDnsQuery(
            isIpv6 = true,
            srcIp = packet.copyOfRange(8, 24),
            dstIp = packet.copyOfRange(24, 40),
            srcPort = srcPort,
            dstPort = dstPort,
            dnsPayload = dnsPayload,
            txId = parsedMeta.txId,
            domain = parsedMeta.domain,
            qType = parsedMeta.qType,
            qClass = parsedMeta.qClass,
            questionEndOffset = parsedMeta.questionEndOffset
        )
    }

    private data class DnsQuestionMeta(
        val txId: Int,
        val domain: String,
        val qType: Int,
        val qClass: Int,
        val questionEndOffset: Int
    )

    private fun parseDnsQuestion(dns: ByteArray): DnsQuestionMeta? {
        if (dns.size < 12) return null
        val flags = readU16(dns, 2)
        val isQuery = (flags and 0x8000) == 0
        if (!isQuery) return null
        val qdCount = readU16(dns, 4)
        if (qdCount < 1 || qdCount > 8) return null

        val sb = StringBuilder(64)
        var offset = 12
        var labelSteps = 0
        while (offset < dns.size && labelSteps < 128) {
            val len = dns[offset++].toInt() and 0xFF
            if (len == 0) break
            if ((len and 0xC0) != 0) return null
            if (len > 63 || offset + len > dns.size) return null
            if (sb.isNotEmpty()) sb.append('.')
            for (i in 0 until len) {
                val c = (dns[offset + i].toInt() and 0xFF).toChar()
                if (c in 'A'..'Z') sb.append(c.lowercaseChar()) else sb.append(c)
            }
            offset += len
            labelSteps++
        }
        if (sb.isEmpty() || offset + 4 > dns.size) return null
        val qType = readU16(dns, offset)
        val qClass = readU16(dns, offset + 2)
        return DnsQuestionMeta(
            txId = readU16(dns, 0),
            domain = sb.toString(),
            qType = qType,
            qClass = qClass,
            questionEndOffset = offset + 4
        )
    }

    /**
     * Loop-safe DNS name decoder supporting RFC 1035 compression pointers.
     * Enforces [MAX_COMPRESSION_JUMPS] and a visited offset set to defeat circular/malicious packets.
     * Returns pair of (decoded lowercase domain, next sequential offset after the name) or null if invalid.
     */
    fun decodeDnsName(data: ByteArray, startOffset: Int): Pair<String, Int>? {
        if (startOffset < 0 || startOffset >= data.size) return null
        val sb = StringBuilder(64)
        val visitedOffsets = HashSet<Int>(8)
        var offset = startOffset
        var nextOffsetAfterName = -1
        var jumped = false
        var jumps = 0
        var totalLabels = 0

        while (offset < data.size && totalLabels < 128) {
            if (!visitedOffsets.add(offset)) return null // circular compression pointer
            val len = data[offset].toInt() and 0xFF
            if (len == 0) {
                if (!jumped) nextOffsetAfterName = offset + 1
                return sb.toString().lowercase() to (if (nextOffsetAfterName > 0) nextOffsetAfterName else offset + 1)
            }
            if ((len and 0xC0) == 0xC0) {
                if (offset + 1 >= data.size) return null
                jumps++
                if (jumps > MAX_COMPRESSION_JUMPS) return null
                val pointer = ((len and 0x3F) shl 8) or (data[offset + 1].toInt() and 0xFF)
                if (pointer >= data.size) return null
                if (!jumped) {
                    nextOffsetAfterName = offset + 2
                    jumped = true
                }
                offset = pointer
                continue
            }
            if ((len and 0xC0) != 0) return null // reserved label type
            if (len > 63 || offset + 1 + len > data.size) return null
            if (sb.isNotEmpty()) sb.append('.')
            if (sb.length + len > 253) return null
            for (i in 0 until len) {
                val c = (data[offset + 1 + i].toInt() and 0xFF).toChar()
                if (c in 'A'..'Z') sb.append(c.lowercaseChar()) else sb.append(c)
            }
            offset += len + 1
            totalLabels++
        }
        return null
    }

    /**
     * Safely parses CNAME aliases, A/AAAA IP answers, and minimum TTL from a DNS response packet.
     */
    fun parseDnsAnswers(response: ByteArray, length: Int = response.size): ParsedDnsAnswers {
        if (length < 12 || length > response.size) {
            return ParsedDnsAnswers(emptyList(), emptyList(), 60L)
        }
        val slice = if (length == response.size) response else response.copyOf(length)
        val qdCount = readU16(slice, 4)
        val anCount = readU16(slice, 6)
        if (anCount == 0) return ParsedDnsAnswers(emptyList(), emptyList(), 60L)

        var offset = 12
        repeat(qdCount) {
            val qName = decodeDnsName(slice, offset) ?: return ParsedDnsAnswers(emptyList(), emptyList(), 60L)
            offset = qName.second + 4
            if (offset > slice.size) return ParsedDnsAnswers(emptyList(), emptyList(), 60L)
        }

        val cnames = ArrayList<String>(4)
        val addresses = ArrayList<InetAddress>(4)
        var minTtl = Long.MAX_VALUE

        repeat(anCount) {
            val owner = decodeDnsName(slice, offset) ?: return@repeat
            offset = owner.second
            if (offset + 10 > slice.size) return ParsedDnsAnswers(cnames, addresses, if (minTtl == Long.MAX_VALUE) 60L else minTtl)
            val rType = readU16(slice, offset)
            val ttl = readU32(slice, offset + 4)
            val rdLen = readU16(slice, offset + 8)
            val rDataOffset = offset + 10
            if (rDataOffset + rdLen > slice.size) {
                return ParsedDnsAnswers(cnames, addresses, if (minTtl == Long.MAX_VALUE) 60L else minTtl)
            }
            if (ttl in 1 until minTtl) minTtl = ttl

            when (rType) {
                QTYPE_CNAME -> {
                    val target = decodeDnsName(slice, rDataOffset)?.first
                    if (!target.isNullOrBlank()) cnames.add(target)
                }
                QTYPE_A -> if (rdLen == 4) {
                    val bytes = slice.copyOfRange(rDataOffset, rDataOffset + 4)
                    runCatching { addresses.add(InetAddress.getByAddress(bytes)) }
                }
                QTYPE_AAAA -> if (rdLen == 16) {
                    val bytes = slice.copyOfRange(rDataOffset, rDataOffset + 16)
                    runCatching { addresses.add(InetAddress.getByAddress(bytes)) }
                }
            }
            offset = rDataOffset + rdLen
        }

        return ParsedDnsAnswers(
            cnameChain = cnames,
            addresses = addresses,
            minTtlSec = if (minTtl == Long.MAX_VALUE) 60L else minTtl
        )
    }

    /** Convenience wrapper extracting only the CNAME alias chain safely. */
    fun extractCnameChain(response: ByteArray, length: Int = response.size): List<String> =
        parseDnsAnswers(response, length).cnameChain

    /**
     * Builds a fresh single-question DNS query packet (used for SafeSearch target resolution & Trace).
     */
    fun buildQueryPacket(txId: Int, domain: String, qType: Int = QTYPE_A): ByteArray {
        val labels = domain.trim().trimEnd('.').split('.').filter { it.isNotBlank() }
        val totalLen = 12 + labels.sumOf { it.length + 1 } + 1 + 4
        val buf = ByteArray(totalLen)
        writeU16(buf, 0, txId and 0xFFFF)
        buf[2] = 0x01 // RD = 1
        buf[3] = 0x00
        writeU16(buf, 4, 1) // QDCOUNT = 1
        var offset = 12
        for (label in labels) {
            val bytes = label.toByteArray(Charsets.US_ASCII)
            buf[offset++] = bytes.size.coerceAtMost(63).toByte()
            val len = bytes.size.coerceAtMost(63)
            System.arraycopy(bytes, 0, buf, offset, len)
            offset += len
        }
        buf[offset++] = 0x00
        writeU16(buf, offset, qType)
        writeU16(buf, offset + 2, 1) // QCLASS = IN
        return buf
    }

    /**
     * Builds a DNS response preserving the original [query]'s TX ID and QNAME while substituting
     * dynamically resolved IP addresses and TTL (used by SafeSearch enforcement with zero static IPs).
     */
    fun buildSyntheticAddressResponse(
        query: ParsedDnsQuery,
        addresses: List<InetAddress>,
        ttlSec: Long
    ): ByteArray {
        val qEnd = query.questionEndOffset.coerceIn(12, query.dnsPayload.size)
        val filtered = addresses.filter { addr ->
            when (query.qType) {
                QTYPE_A -> addr.address.size == 4
                QTYPE_AAAA -> addr.address.size == 16
                else -> false
            }
        }
        val clampedTtl = DnsRamCache.clampTtlSeconds(ttlSec)
        val answerSize = filtered.sumOf { 2 + 2 + 2 + 4 + 2 + it.address.size }
        val out = ByteArray(qEnd + answerSize)
        System.arraycopy(query.dnsPayload, 0, out, 0, qEnd)
        val reqRd = query.dnsPayload[2].toInt() and 0x01
        out[2] = (0x80 or reqRd).toByte()
        out[3] = 0x80.toByte() // RA = 1, RCODE = 0
        writeU16(out, 4, 1)
        writeU16(out, 6, filtered.size)
        writeU16(out, 8, 0)
        writeU16(out, 10, 0)
        var offset = qEnd
        for (addr in filtered) {
            // Compression pointer to question QNAME at offset 12 (0xC00C)
            writeU16(out, offset, 0xC00C)
            writeU16(out, offset + 2, query.qType)
            writeU16(out, offset + 4, 1) // IN
            writeU32(out, offset + 6, clampedTtl)
            val raw = addr.address
            writeU16(out, offset + 10, raw.size)
            System.arraycopy(raw, 0, out, offset + 12, raw.size)
            offset += 12 + raw.size
        }
        return out
    }

    /**
     * Strict DNS reply validator defending against spoofed TX IDs, truncated headers,
     * unsolicited query packets, or malformed question counts.
     */
    fun isValidDnsResponse(response: ByteArray, expectedTxId: Int, length: Int = response.size): Boolean {
        if (length < 12 || length > response.size || length > MAX_DNS_PACKET_BYTES) return false
        val actualTxId = readU16(response, 0)
        if (actualTxId != (expectedTxId and 0xFFFF)) return false
        val flags = readU16(response, 2)
        val isResponse = (flags and 0x8000) != 0
        if (!isResponse) return false
        val opcode = (flags ushr 11) and 0x0F
        if (opcode != 0) return false
        val qdCount = readU16(response, 4)
        return qdCount in 1..8
    }

    fun isTruncatedResponse(response: ByteArray, length: Int = response.size): Boolean {
        if (length < 12 || length > response.size) return false
        return (response[2].toInt() and 0x02) != 0
    }

    fun isValidUdpSource(
        actualAddress: InetAddress?,
        actualPort: Int,
        expectedIp: String,
        expectedPort: Int = DNS_PORT
    ): Boolean {
        if (actualAddress == null || actualPort != expectedPort) return false
        return actualAddress.hostAddress == expectedIp
    }

    fun buildNxDomainResponse(query: ParsedDnsQuery): ByteArray {
        val qEnd = query.questionEndOffset.coerceIn(12, query.dnsPayload.size)
        val out = ByteArray(qEnd)
        System.arraycopy(query.dnsPayload, 0, out, 0, qEnd)
        val reqRd = query.dnsPayload[2].toInt() and 0x01
        out[2] = (0x80 or reqRd).toByte()
        out[3] = 0x83.toByte()
        out[4] = 0x00; out[5] = 0x01
        out[6] = 0x00; out[7] = 0x00
        out[8] = 0x00; out[9] = 0x00
        out[10] = 0x00; out[11] = 0x00
        return out
    }

    fun buildNoDataResponse(query: ParsedDnsQuery): ByteArray {
        val qEnd = query.questionEndOffset.coerceIn(12, query.dnsPayload.size)
        val out = ByteArray(qEnd)
        System.arraycopy(query.dnsPayload, 0, out, 0, qEnd)
        val reqRd = query.dnsPayload[2].toInt() and 0x01
        out[2] = (0x80 or reqRd).toByte()
        out[3] = 0x80.toByte()
        out[4] = 0x00; out[5] = 0x01
        out[6] = 0x00; out[7] = 0x00
        out[8] = 0x00; out[9] = 0x00
        out[10] = 0x00; out[11] = 0x00
        return out
    }

    /**
     * Builds the clean synthetic DNS response when a domain is blocked by [DomainFilterEngine].
     * Returns NXDOMAIN for A/AAAA/HTTPS/SVCB/other queries so modern browsers do not bypass
     * via ECH/alpn=h3/ipv4hint or stall waiting on a timeout.
     */
    fun buildBlockedResponse(query: ParsedDnsQuery): ByteArray {
        return when (query.qType) {
            QTYPE_HTTPS, QTYPE_SVCB, QTYPE_AAAA, QTYPE_A -> buildNxDomainResponse(query)
            else -> buildNxDomainResponse(query)
        }
    }

    /**
     * Returns true when a query type may carry alternate IPv6/ECH/HTTPS routing hints
     * that should be suppressed under IPv6 DNS leak protection.
     */
    fun isIpv6OrHttpsHintQuery(qType: Int): Boolean =
        qType == QTYPE_AAAA || qType == QTYPE_HTTPS || qType == QTYPE_SVCB

    fun buildUdpResponsePacket(query: ParsedDnsQuery, dnsResponse: ByteArray): ByteArray {
        return if (query.isIpv6) {
            buildIpv6UdpPacket(query.dstIp, query.srcIp, query.dstPort, query.srcPort, dnsResponse)
        } else {
            buildIpv4UdpPacket(query.dstIp, query.srcIp, query.dstPort, query.srcPort, dnsResponse)
        }
    }

    fun buildTcpDnsResetPacket(packet: ByteArray, length: Int): ByteArray? {
        if (length < 40) return null
        val version = (packet[0].toInt() ushr 4) and 0x0F
        if (version == 6) return buildTcpDnsResetPacketV6(packet, length)
        if (version != 4) return null
        val ihl = (packet[0].toInt() and 0x0F) * 4
        if (ihl < 20 || length < ihl + 20) return null
        if ((packet[9].toInt() and 0xFF) != PROTO_TCP) return null
        val dstPort = readU16(packet, ihl + 2)
        if (dstPort != DNS_PORT) return null
        val flags = packet[ihl + 13].toInt() and 0xFF
        if ((flags and 0x02) == 0 || (flags and 0x04) != 0) return null

        val srcPort = readU16(packet, ihl)
        val seqNum = readU32(packet, ihl + 4)
        val out = ByteArray(40)
        out[0] = 0x45.toByte()
        writeU16(out, 2, 40)
        out[8] = 64.toByte()
        out[9] = PROTO_TCP.toByte()
        System.arraycopy(packet, 16, out, 12, 4)
        System.arraycopy(packet, 12, out, 16, 4)
        writeU16(out, 10, computeIpChecksum(out, 0, 20))
        writeU16(out, 20, dstPort)
        writeU16(out, 22, srcPort)
        writeU32(out, 24, 0L)
        writeU32(out, 28, (seqNum + 1L) and 0xFFFFFFFFL)
        out[32] = 0x50.toByte()
        out[33] = 0x14.toByte()
        writeU16(out, 36, computeTcpChecksumV4(out, 20, 20))
        return out
    }

    private fun buildTcpDnsResetPacketV6(packet: ByteArray, length: Int): ByteArray? {
        if (length < 60) return null
        if ((packet[6].toInt() and 0xFF) != PROTO_TCP) return null
        val dstPort = readU16(packet, 42)
        if (dstPort != DNS_PORT) return null
        val flags = packet[53].toInt() and 0xFF
        if ((flags and 0x02) == 0 || (flags and 0x04) != 0) return null

        val srcPort = readU16(packet, 40)
        val seqNum = readU32(packet, 44)
        val out = ByteArray(60)
        out[0] = 0x60.toByte()
        writeU16(out, 4, 20)
        out[6] = PROTO_TCP.toByte()
        out[7] = 64.toByte()
        System.arraycopy(packet, 24, out, 8, 16)
        System.arraycopy(packet, 8, out, 24, 16)
        writeU16(out, 40, dstPort)
        writeU16(out, 42, srcPort)
        writeU32(out, 44, 0L)
        writeU32(out, 48, (seqNum + 1L) and 0xFFFFFFFFL)
        out[52] = 0x50.toByte()
        out[53] = 0x14.toByte()
        writeU16(out, 56, computeL4ChecksumV6(out, 40, 20, PROTO_TCP))
        return out
    }

    private fun buildIpv4UdpPacket(srcIp: ByteArray, dstIp: ByteArray, srcPort: Int, dstPort: Int, payload: ByteArray): ByteArray {
        val udpLen = 8 + payload.size
        val totalLen = 20 + udpLen
        val out = ByteArray(totalLen)
        out[0] = 0x45.toByte()
        writeU16(out, 2, totalLen)
        out[6] = 0x40.toByte()
        out[8] = 64.toByte()
        out[9] = PROTO_UDP.toByte()
        System.arraycopy(srcIp, 0, out, 12, 4)
        System.arraycopy(dstIp, 0, out, 16, 4)
        writeU16(out, 10, computeIpChecksum(out, 0, 20))
        writeU16(out, 20, srcPort)
        writeU16(out, 22, dstPort)
        writeU16(out, 24, udpLen)
        writeU16(out, 26, 0)
        System.arraycopy(payload, 0, out, 28, payload.size)
        val udpCsum = computeUdpChecksumV4(out, 20, udpLen)
        writeU16(out, 26, if (udpCsum == 0) 0xFFFF else udpCsum)
        return out
    }

    private fun buildIpv6UdpPacket(srcIp: ByteArray, dstIp: ByteArray, srcPort: Int, dstPort: Int, payload: ByteArray): ByteArray {
        val udpLen = 8 + payload.size
        val totalLen = 40 + udpLen
        val out = ByteArray(totalLen)
        out[0] = 0x60.toByte()
        writeU16(out, 4, udpLen)
        out[6] = PROTO_UDP.toByte()
        out[7] = 64.toByte()
        System.arraycopy(srcIp, 0, out, 8, 16)
        System.arraycopy(dstIp, 0, out, 24, 16)
        writeU16(out, 40, srcPort)
        writeU16(out, 42, dstPort)
        writeU16(out, 44, udpLen)
        System.arraycopy(payload, 0, out, 48, payload.size)
        val csum = computeUdpChecksumV6(out, 40, udpLen)
        writeU16(out, 46, if (csum == 0) 0xFFFF else csum)
        return out
    }

    fun computeIpChecksumPublic(buf: ByteArray, offset: Int, len: Int): Int =
        computeIpChecksum(buf, offset, len)

    fun verifyIpv4HeaderChecksum(packet: ByteArray): Boolean {
        if (packet.size < 20) return false
        val version = (packet[0].toInt() ushr 4) and 0x0F
        if (version != 4) return false
        val ihl = (packet[0].toInt() and 0x0F) * 4
        if (ihl < 20 || packet.size < ihl) return false
        var sum = 0
        var i = 0
        while (i < ihl) {
            sum += ((packet[i].toInt() and 0xFF) shl 8) or (packet[i + 1].toInt() and 0xFF)
            i += 2
        }
        while ((sum ushr 16) != 0) sum = (sum and 0xFFFF) + (sum ushr 16)
        return (sum and 0xFFFF) == 0xFFFF
    }

    private fun computeIpChecksum(buf: ByteArray, offset: Int, len: Int): Int {
        var sum = 0
        var i = offset
        while (i < offset + len) {
            sum += ((buf[i].toInt() and 0xFF) shl 8) or (buf[i + 1].toInt() and 0xFF)
            i += 2
        }
        while ((sum ushr 16) != 0) sum = (sum and 0xFFFF) + (sum ushr 16)
        return sum.inv() and 0xFFFF
    }

    private fun computeTcpChecksumV4(buf: ByteArray, tcpOffset: Int, tcpLen: Int): Int =
        computeL4ChecksumV4(buf, tcpOffset, tcpLen, PROTO_TCP)

    private fun computeUdpChecksumV4(buf: ByteArray, udpOffset: Int, udpLen: Int): Int =
        computeL4ChecksumV4(buf, udpOffset, udpLen, PROTO_UDP)

    private fun computeL4ChecksumV4(buf: ByteArray, l4Offset: Int, l4Len: Int, proto: Int): Int {
        var sum = 0
        for (i in 12 until 20 step 2) sum += readU16(buf, i)
        sum += proto
        sum += l4Len
        var i = l4Offset
        while (i < l4Offset + l4Len) {
            val hi = buf[i].toInt() and 0xFF
            val lo = if (i + 1 < l4Offset + l4Len) buf[i + 1].toInt() and 0xFF else 0
            sum += (hi shl 8) or lo
            i += 2
        }
        while ((sum ushr 16) != 0) sum = (sum and 0xFFFF) + (sum ushr 16)
        return sum.inv() and 0xFFFF
    }

    private fun computeUdpChecksumV6(buf: ByteArray, udpOffset: Int, udpLen: Int): Int =
        computeL4ChecksumV6(buf, udpOffset, udpLen, PROTO_UDP)

    private fun computeL4ChecksumV6(buf: ByteArray, l4Offset: Int, l4Len: Int, proto: Int): Int {
        var sum = 0
        for (i in 8 until 40 step 2) sum += readU16(buf, i)
        sum += l4Len
        sum += proto
        var i = l4Offset
        while (i < l4Offset + l4Len) {
            val hi = buf[i].toInt() and 0xFF
            val lo = if (i + 1 < l4Offset + l4Len) buf[i + 1].toInt() and 0xFF else 0
            sum += (hi shl 8) or lo
            i += 2
        }
        while ((sum ushr 16) != 0) sum = (sum and 0xFFFF) + (sum ushr 16)
        return sum.inv() and 0xFFFF
    }

    private fun readU16(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)

    private fun readU32(data: ByteArray, offset: Int): Long =
        ((data[offset].toLong() and 0xFF) shl 24) or
            ((data[offset + 1].toLong() and 0xFF) shl 16) or
            ((data[offset + 2].toLong() and 0xFF) shl 8) or
            (data[offset + 3].toLong() and 0xFF)

    private fun writeU16(data: ByteArray, offset: Int, value: Int) {
        data[offset] = ((value ushr 8) and 0xFF).toByte()
        data[offset + 1] = (value and 0xFF).toByte()
    }

    private fun writeU32(data: ByteArray, offset: Int, value: Long) {
        data[offset] = ((value ushr 24) and 0xFF).toByte()
        data[offset + 1] = ((value ushr 16) and 0xFF).toByte()
        data[offset + 2] = ((value ushr 8) and 0xFF).toByte()
        data[offset + 3] = (value and 0xFF).toByte()
    }
}
