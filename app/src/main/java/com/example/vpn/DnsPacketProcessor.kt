package com.example.vpn

data class ParsedDnsUdpPacket(
    val sourceIp: ByteArray,
    val destIp: ByteArray,
    val sourcePort: Int,
    val destPort: Int,
    val dnsPayload: ByteArray,
    val queryDomain: String,
    val isIpv6: Boolean = false
)

object DnsPacketProcessor {
    fun parseDnsUdpPacket(packet: ByteArray, length: Int): ParsedDnsUdpPacket? {
        if (length < 1) return null
        return when ((packet[0].toInt() ushr 4) and 0x0F) {
            4 -> parseIpv4UdpDns(packet, length)
            6 -> parseIpv6UdpDns(packet, length)
            else -> null
        }
    }

    /**
     * Checks if [packet] is a TCP packet destined for port 53 and, if so, writes a
     * compact TCP RST reply into [outBuffer] so callers fall back immediately without waiting
     * for a TCP timeout. Returns written byte count, or -1 if not a TCP/53 packet.
     */
    fun buildTcpPort53RstInto(packet: ByteArray, length: Int, outBuffer: ByteArray): Int {
        if (length < 40) return -1
        val version = (packet[0].toInt() ushr 4) and 0x0F
        return if (version == 4) {
            val ihl = (packet[0].toInt() and 0x0F) * 4
            if (ihl < 20 || length < ihl + 20 || (packet[9].toInt() and 0xFF) != 6) return -1
            val dstPort = ((packet[ihl + 2].toInt() and 0xFF) shl 8) or (packet[ihl + 3].toInt() and 0xFF)
            if (dstPort != 53 || outBuffer.size < 40) return -1
            val flags = packet[ihl + 13].toInt() and 0xFF
            if ((flags and 0x04) != 0) return -1 // already RST
            val srcPort = ((packet[ihl].toInt() and 0xFF) shl 8) or (packet[ihl + 1].toInt() and 0xFF)
            val seq = readInt(packet, ihl + 4)
            val ack = readInt(packet, ihl + 8)
            val tcpHeaderLen = ((packet[ihl + 12].toInt() ushr 4) and 0x0F) * 4
            val payloadLen = (length - ihl - tcpHeaderLen).coerceAtLeast(0)
            val hasSyn = (flags and 0x02) != 0
            val hasFin = (flags and 0x01) != 0
            val hasAck = (flags and 0x10) != 0
            val outSeq = if (hasAck) ack else 0
            val outAck = seq + payloadLen + (if (hasSyn) 1 else 0) + (if (hasFin) 1 else 0)

            // IPv4 header (20 bytes)
            outBuffer[0] = 0x45.toByte()
            outBuffer[1] = 0
            putShort(outBuffer, 2, 40)
            outBuffer[4] = 0
            outBuffer[5] = 0
            outBuffer[6] = 0x40.toByte()
            outBuffer[7] = 0
            outBuffer[8] = 64
            outBuffer[9] = 6 // TCP
            outBuffer[10] = 0
            outBuffer[11] = 0
            System.arraycopy(packet, 16, outBuffer, 12, 4)
            System.arraycopy(packet, 12, outBuffer, 16, 4)
            val ipCs = computeChecksum(outBuffer, 0, 20)
            outBuffer[10] = ((ipCs ushr 8) and 0xFF).toByte()
            outBuffer[11] = (ipCs and 0xFF).toByte()

            // TCP header (20 bytes)
            putShort(outBuffer, 20, dstPort)
            putShort(outBuffer, 22, srcPort)
            putInt(outBuffer, 24, outSeq)
            putInt(outBuffer, 28, outAck)
            outBuffer[32] = 0x50.toByte() // data offset 5 (20 bytes)
            outBuffer[33] = (if (hasAck) 0x04 else 0x14).toByte() // RST or RST+ACK
            outBuffer[34] = 0
            outBuffer[35] = 0
            outBuffer[36] = 0
            outBuffer[37] = 0
            outBuffer[38] = 0
            outBuffer[39] = 0
            var tcpSum = 0L
            for (i in 12 until 20 step 2) {
                tcpSum += ((outBuffer[i].toInt() and 0xFF) shl 8) or (outBuffer[i + 1].toInt() and 0xFF)
            }
            tcpSum += 6L + 20L
            val tcpCs = finalizeUdpChecksum(tcpSum, outBuffer, 20, 20)
            outBuffer[36] = ((tcpCs ushr 8) and 0xFF).toByte()
            outBuffer[37] = (tcpCs and 0xFF).toByte()
            40
        } else {
            -1
        }
    }

    private fun readInt(data: ByteArray, offset: Int): Int {
        return ((data[offset].toInt() and 0xFF) shl 24) or
            ((data[offset + 1].toInt() and 0xFF) shl 16) or
            ((data[offset + 2].toInt() and 0xFF) shl 8) or
            (data[offset + 3].toInt() and 0xFF)
    }

    private fun putInt(out: ByteArray, offset: Int, value: Int) {
        out[offset] = ((value ushr 24) and 0xFF).toByte()
        out[offset + 1] = ((value ushr 16) and 0xFF).toByte()
        out[offset + 2] = ((value ushr 8) and 0xFF).toByte()
        out[offset + 3] = (value and 0xFF).toByte()
    }

    fun parseIpv4UdpDns(packet: ByteArray, length: Int): ParsedDnsUdpPacket? {
        if (length < 28) return null
        val version = (packet[0].toInt() ushr 4) and 0x0F
        if (version != 4) return null
        val ihl = (packet[0].toInt() and 0x0F) * 4
        if (ihl < 20 || length < ihl + 8) return null
        val protocol = packet[9].toInt() and 0xFF
        if (protocol != 17) return null // UDP only

        val srcIp = packet.copyOfRange(12, 16)
        val dstIp = packet.copyOfRange(16, 20)

        val srcPort = ((packet[ihl].toInt() and 0xFF) shl 8) or (packet[ihl + 1].toInt() and 0xFF)
        val dstPort = ((packet[ihl + 2].toInt() and 0xFF) shl 8) or (packet[ihl + 3].toInt() and 0xFF)
        if (dstPort != 53) return null

        val udpLength = ((packet[ihl + 4].toInt() and 0xFF) shl 8) or (packet[ihl + 5].toInt() and 0xFF)
        if (udpLength < 8) return null
        val dnsOffset = ihl + 8
        val dnsLength = minOf(length - dnsOffset, udpLength - 8)
        if (dnsLength < 12) return null

        val dnsPayload = packet.copyOfRange(dnsOffset, dnsOffset + dnsLength)
        val domain = extractQueryDomain(dnsPayload) ?: return null

        return ParsedDnsUdpPacket(
            sourceIp = srcIp,
            destIp = dstIp,
            sourcePort = srcPort,
            destPort = dstPort,
            dnsPayload = dnsPayload,
            queryDomain = domain,
            isIpv6 = false
        )
    }

    fun parseIpv6UdpDns(packet: ByteArray, length: Int): ParsedDnsUdpPacket? {
        if (length < 48) return null
        val version = (packet[0].toInt() ushr 4) and 0x0F
        if (version != 6) return null
        val nextHeader = packet[6].toInt() and 0xFF
        if (nextHeader != 17) return null // UDP only

        val srcIp = packet.copyOfRange(8, 24)
        val dstIp = packet.copyOfRange(24, 40)

        val udpOffset = 40
        val srcPort = ((packet[udpOffset].toInt() and 0xFF) shl 8) or (packet[udpOffset + 1].toInt() and 0xFF)
        val dstPort = ((packet[udpOffset + 2].toInt() and 0xFF) shl 8) or (packet[udpOffset + 3].toInt() and 0xFF)
        if (dstPort != 53) return null

        val udpLength = ((packet[udpOffset + 4].toInt() and 0xFF) shl 8) or (packet[udpOffset + 5].toInt() and 0xFF)
        if (udpLength < 8) return null
        val dnsOffset = udpOffset + 8
        val dnsLength = minOf(length - dnsOffset, udpLength - 8)
        if (dnsLength < 12) return null

        val dnsPayload = packet.copyOfRange(dnsOffset, dnsOffset + dnsLength)
        val domain = extractQueryDomain(dnsPayload) ?: return null

        return ParsedDnsUdpPacket(
            sourceIp = srcIp,
            destIp = dstIp,
            sourcePort = srcPort,
            destPort = dstPort,
            dnsPayload = dnsPayload,
            queryDomain = domain,
            isIpv6 = true
        )
    }

    fun extractQueryDomain(dns: ByteArray, length: Int = dns.size): String? {
        val safeLen = minOf(length, dns.size)
        if (safeLen < 13) return null
        val qdCount = ((dns[4].toInt() and 0xFF) shl 8) or (dns[5].toInt() and 0xFF)
        if (qdCount <= 0) return null

        var offset = 12
        val sb = StringBuilder(64)
        var safety = 0
        while (offset < safeLen && safety < 64) {
            safety++
            val labelLen = dns[offset].toInt() and 0xFF
            if (labelLen == 0) break
            if ((labelLen and 0xC0) == 0xC0) break
            offset++
            if (offset + labelLen > safeLen) return null
            if (sb.isNotEmpty()) sb.append('.')
            sb.append(String(dns, offset, labelLen, Charsets.US_ASCII))
            offset += labelLen
        }
        return sb.toString().ifEmpty { null }
    }

    fun buildNxDomainDnsPayload(queryPayload: ByteArray): ByteArray {
        val truncatedSize = findQuestionEndOffset(queryPayload)
        val response = queryPayload.copyOf(truncatedSize)
        applyNxDomainHeaderFlags(response, truncatedSize)
        return response
    }

    /**
     * Writes an NXDOMAIN DNS response into [outBuffer] without allocating a new ByteArray.
     * Returns the written byte length, or -1 if [outBuffer] is too small.
     */
    fun buildNxDomainDnsPayloadInto(queryPayload: ByteArray, outBuffer: ByteArray): Int {
        val truncatedSize = findQuestionEndOffset(queryPayload)
        if (truncatedSize > outBuffer.size || truncatedSize <= 0) return -1
        System.arraycopy(queryPayload, 0, outBuffer, 0, truncatedSize)
        applyNxDomainHeaderFlags(outBuffer, truncatedSize)
        return truncatedSize
    }

    /**
     * Returns a blocked DNS response: `0.0.0.0` for A (IPv4), `::` for AAAA (IPv6),
     * or `NXDOMAIN` for other record types so apps fail fast without IPv6 leak or timeout.
     */
    fun buildBlockedDnsPayload(queryPayload: ByteArray): ByteArray {
        val qtype = extractQueryType(queryPayload)
        val qEnd = findQuestionEndOffset(queryPayload)
        val extraBytes = when (qtype) {
            DNS_TYPE_A -> 16     // pointer(2) + type(2) + class(2) + ttl(4) + rdlen(2) + rdata(4)
            DNS_TYPE_AAAA -> 28  // pointer(2) + type(2) + class(2) + ttl(4) + rdlen(2) + rdata(16)
            else -> return buildNxDomainDnsPayload(queryPayload)
        }
        val out = ByteArray(qEnd + extraBytes)
        val len = buildBlockedDnsPayloadInto(queryPayload, out)
        return if (len > 0) out.copyOf(len) else buildNxDomainDnsPayload(queryPayload)
    }

    /**
     * Writes a blocked DNS response directly into [outBuffer] without extra heap allocation.
     * `A` (type 1) -> `0.0.0.0`, `AAAA` (type 28) -> `::`, other QTYPEs -> `NXDOMAIN`.
     */
    fun buildBlockedDnsPayloadInto(queryPayload: ByteArray, outBuffer: ByteArray): Int {
        val qdCount = if (queryPayload.size >= 12) {
            ((queryPayload[4].toInt() and 0xFF) shl 8) or (queryPayload[5].toInt() and 0xFF)
        } else {
            0
        }
        if (qdCount != 1) return buildNxDomainDnsPayloadInto(queryPayload, outBuffer)

        val qtype = extractQueryType(queryPayload)
        val rdataLen = when (qtype) {
            DNS_TYPE_A -> 4
            DNS_TYPE_AAAA -> 16
            else -> return buildNxDomainDnsPayloadInto(queryPayload, outBuffer)
        }
        val qEnd = findQuestionEndOffset(queryPayload)
        val totalLen = qEnd + 12 + rdataLen
        if (qEnd < 17 || totalLen > outBuffer.size) {
            return buildNxDomainDnsPayloadInto(queryPayload, outBuffer)
        }

        System.arraycopy(queryPayload, 0, outBuffer, 0, qEnd)
        // QR = 1 (Response), preserve Opcode & RD
        outBuffer[2] = ((outBuffer[2].toInt() and 0x79) or 0x80).toByte()
        // RA = 1, RCODE = 0 (NOERROR)
        outBuffer[3] = 0x80.toByte()
        // ANCOUNT = 1, NSCOUNT = 0, ARCOUNT = 0
        outBuffer[6] = 0
        outBuffer[7] = 1
        outBuffer[8] = 0
        outBuffer[9] = 0
        outBuffer[10] = 0
        outBuffer[11] = 0

        // Answer RR: compression pointer to QNAME at offset 12 (0xC00C)
        var pos = qEnd
        outBuffer[pos++] = 0xC0.toByte()
        outBuffer[pos++] = 0x0C.toByte()
        // TYPE (A = 1, AAAA = 28)
        outBuffer[pos++] = ((qtype ushr 8) and 0xFF).toByte()
        outBuffer[pos++] = (qtype and 0xFF).toByte()
        // CLASS = IN (1)
        outBuffer[pos++] = 0
        outBuffer[pos++] = 1
        // TTL = 60 seconds
        outBuffer[pos++] = 0
        outBuffer[pos++] = 0
        outBuffer[pos++] = 0
        outBuffer[pos++] = 60
        // RDLENGTH (4 for IPv4, 16 for IPv6)
        outBuffer[pos++] = 0
        outBuffer[pos++] = rdataLen.toByte()
        // RDATA: 0.0.0.0 or ::
        for (i in 0 until rdataLen) {
            outBuffer[pos++] = 0
        }
        return totalLen
    }

    fun extractQueryType(dns: ByteArray, length: Int = dns.size): Int {
        val safeLen = minOf(length, dns.size)
        if (safeLen < 17) return DNS_TYPE_A
        var offset = 12
        var safety = 0
        while (offset < safeLen && safety < 128) {
            safety++
            val labelLen = dns[offset].toInt() and 0xFF
            if (labelLen == 0) {
                offset += 1
                break
            }
            if ((labelLen and 0xC0) == 0xC0) {
                offset += 2
                break
            }
            offset += 1 + labelLen
            if (offset > safeLen) return DNS_TYPE_A
        }
        return if (offset + 2 <= safeLen) {
            ((dns[offset].toInt() and 0xFF) shl 8) or (dns[offset + 1].toInt() and 0xFF)
        } else {
            DNS_TYPE_A
        }
    }

    private const val DNS_TYPE_A = 1
    private const val DNS_TYPE_AAAA = 28

    private fun applyNxDomainHeaderFlags(response: ByteArray, size: Int) {
        if (size >= 12) {
            // Set QR = 1 (Response), preserve Opcode & RD
            response[2] = ((response[2].toInt() and 0x79) or 0x80).toByte()
            // Set RA = 1, RCODE = 3 (NXDOMAIN)
            response[3] = 0x83.toByte()
            // Zero ANCOUNT, NSCOUNT, ARCOUNT (trailing EDNS0 OPT already stripped)
            response[6] = 0
            response[7] = 0
            response[8] = 0
            response[9] = 0
            response[10] = 0
            response[11] = 0
        }
    }

    private fun findQuestionEndOffset(dns: ByteArray): Int {
        if (dns.size < 12) return dns.size
        val qdCount = ((dns[4].toInt() and 0xFF) shl 8) or (dns[5].toInt() and 0xFF)
        if (qdCount != 1) return dns.size

        var offset = 12
        var safety = 0
        while (offset < dns.size && safety < 128) {
            safety++
            val labelLen = dns[offset].toInt() and 0xFF
            if (labelLen == 0) {
                offset += 1
                break
            }
            if ((labelLen and 0xC0) == 0xC0) {
                if (offset + 2 > dns.size) return dns.size
                offset += 2
                break
            }
            offset += 1 + labelLen
            if (offset > dns.size) return dns.size
        }
        val endOfQuestion = offset + 4 // QTYPE (2) + QCLASS (2)
        return if (endOfQuestion in 12..dns.size) endOfQuestion else dns.size
    }

    fun buildDnsUdpResponse(request: ParsedDnsUdpPacket, dnsResponse: ByteArray): ByteArray {
        return if (request.isIpv6) {
            buildIpv6UdpResponse(request, dnsResponse)
        } else {
            buildIpv4UdpResponse(request, dnsResponse)
        }
    }

    /**
     * Builds an IPv4 or IPv6 UDP DNS response directly into [outBuffer] with zero ByteBuffer/ByteArray allocations.
     * Returns the total IP packet byte length, or -1 if [outBuffer] cannot hold the packet.
     */
    fun buildDnsUdpResponseInto(
        request: ParsedDnsUdpPacket,
        dnsResponse: ByteArray,
        dnsResponseLength: Int = dnsResponse.size,
        outBuffer: ByteArray
    ): Int {
        return if (request.isIpv6) {
            buildIpv6UdpResponseInto(request, dnsResponse, dnsResponseLength, outBuffer)
        } else {
            buildIpv4UdpResponseInto(request, dnsResponse, dnsResponseLength, outBuffer)
        }
    }

    fun buildIpv4UdpResponse(request: ParsedDnsUdpPacket, dnsResponse: ByteArray): ByteArray {
        val totalLength = 28 + dnsResponse.size
        val out = ByteArray(totalLength)
        buildIpv4UdpResponseInto(request, dnsResponse, dnsResponse.size, out)
        return out
    }

    fun buildIpv4UdpResponseInto(
        request: ParsedDnsUdpPacket,
        dnsResponse: ByteArray,
        dnsResponseLength: Int,
        out: ByteArray
    ): Int {
        val ipHeaderLen = 20
        val udpHeaderLen = 8
        val totalLength = ipHeaderLen + udpHeaderLen + dnsResponseLength
        if (totalLength > out.size || dnsResponseLength < 0) return -1

        // IPv4 Header (20 bytes)
        out[0] = 0x45.toByte()
        out[1] = 0x00.toByte()
        putShort(out, 2, totalLength)
        out[4] = 0
        out[5] = 0
        out[6] = 0x40.toByte() // Flags: Don't Fragment
        out[7] = 0
        out[8] = 64.toByte() // TTL
        out[9] = 17.toByte() // Protocol UDP
        out[10] = 0
        out[11] = 0
        // Swap source and destination IP
        System.arraycopy(request.destIp, 0, out, 12, 4)
        System.arraycopy(request.sourceIp, 0, out, 16, 4)

        // UDP Header (8 bytes)
        val udpLen = udpHeaderLen + dnsResponseLength
        putShort(out, 20, request.destPort)
        putShort(out, 22, request.sourcePort)
        putShort(out, 24, udpLen)
        out[26] = 0
        out[27] = 0

        System.arraycopy(dnsResponse, 0, out, 28, dnsResponseLength)

        val ipChecksum = computeChecksum(out, 0, ipHeaderLen)
        out[10] = ((ipChecksum ushr 8) and 0xFF).toByte()
        out[11] = (ipChecksum and 0xFF).toByte()

        val udpChecksum = computeIpv4UdpChecksum(out, ipHeaderLen, udpLen)
        out[ipHeaderLen + 6] = ((udpChecksum ushr 8) and 0xFF).toByte()
        out[ipHeaderLen + 7] = (udpChecksum and 0xFF).toByte()

        return totalLength
    }

    fun buildIpv6UdpResponse(request: ParsedDnsUdpPacket, dnsResponse: ByteArray): ByteArray {
        val totalLength = 48 + dnsResponse.size
        val out = ByteArray(totalLength)
        buildIpv6UdpResponseInto(request, dnsResponse, dnsResponse.size, out)
        return out
    }

    fun buildIpv6UdpResponseInto(
        request: ParsedDnsUdpPacket,
        dnsResponse: ByteArray,
        dnsResponseLength: Int,
        out: ByteArray
    ): Int {
        val ipHeaderLen = 40
        val udpHeaderLen = 8
        val payloadLength = udpHeaderLen + dnsResponseLength
        val totalLength = ipHeaderLen + payloadLength
        if (totalLength > out.size || dnsResponseLength < 0) return -1

        // IPv6 Header (40 bytes)
        out[0] = 0x60.toByte()
        out[1] = 0x00.toByte()
        out[2] = 0
        out[3] = 0
        putShort(out, 4, payloadLength)
        out[6] = 17.toByte() // Next Header: UDP
        out[7] = 64.toByte() // Hop Limit
        System.arraycopy(request.destIp, 0, out, 8, 16)
        System.arraycopy(request.sourceIp, 0, out, 24, 16)

        // UDP Header (8 bytes)
        putShort(out, 40, request.destPort)
        putShort(out, 42, request.sourcePort)
        putShort(out, 44, payloadLength)
        out[46] = 0
        out[47] = 0

        System.arraycopy(dnsResponse, 0, out, 48, dnsResponseLength)

        val udpChecksum = computeIpv6UdpChecksum(out, ipHeaderLen, payloadLength)
        out[ipHeaderLen + 6] = ((udpChecksum ushr 8) and 0xFF).toByte()
        out[ipHeaderLen + 7] = (udpChecksum and 0xFF).toByte()

        return totalLength
    }

    private fun putShort(out: ByteArray, offset: Int, value: Int) {
        out[offset] = ((value ushr 8) and 0xFF).toByte()
        out[offset + 1] = (value and 0xFF).toByte()
    }

    private fun computeChecksum(data: ByteArray, offset: Int, length: Int): Int {
        var sum = 0L
        var i = offset
        val end = offset + length
        while (i < end - 1) {
            val word = ((data[i].toInt() and 0xFF) shl 8) or (data[i + 1].toInt() and 0xFF)
            sum += word
            i += 2
        }
        if (i < end) {
            sum += (data[i].toInt() and 0xFF) shl 8
        }
        while ((sum ushr 16) != 0L) {
            sum = (sum and 0xFFFF) + (sum ushr 16)
        }
        return (sum.inv() and 0xFFFF).toInt()
    }

    private fun computeIpv4UdpChecksum(packet: ByteArray, udpOffset: Int, udpLen: Int): Int {
        var sum = 0L
        // Pseudo-header: srcIp (12..15), dstIp (16..19)
        for (i in 12 until 20 step 2) {
            sum += ((packet[i].toInt() and 0xFF) shl 8) or (packet[i + 1].toInt() and 0xFF)
        }
        sum += 17L // UDP protocol
        sum += udpLen.toLong()
        return finalizeUdpChecksum(sum, packet, udpOffset, udpLen)
    }

    private fun computeIpv6UdpChecksum(packet: ByteArray, udpOffset: Int, udpLen: Int): Int {
        var sum = 0L
        // Pseudo-header: srcIp (8..23), dstIp (24..39)
        for (i in 8 until 40 step 2) {
            sum += ((packet[i].toInt() and 0xFF) shl 8) or (packet[i + 1].toInt() and 0xFF)
        }
        sum += ((udpLen ushr 16) and 0xFFFF).toLong()
        sum += (udpLen and 0xFFFF).toLong()
        sum += 17L // Next Header UDP
        return finalizeUdpChecksum(sum, packet, udpOffset, udpLen)
    }

    private fun finalizeUdpChecksum(initialSum: Long, packet: ByteArray, udpOffset: Int, udpLen: Int): Int {
        var sum = initialSum
        var i = udpOffset
        val end = udpOffset + udpLen
        while (i < end - 1) {
            val word = ((packet[i].toInt() and 0xFF) shl 8) or (packet[i + 1].toInt() and 0xFF)
            sum += word
            i += 2
        }
        if (i < end) {
            sum += (packet[i].toInt() and 0xFF) shl 8
        }
        while ((sum ushr 16) != 0L) {
            sum = (sum and 0xFFFF) + (sum ushr 16)
        }
        val checksum = (sum.inv() and 0xFFFF).toInt()
        return if (checksum == 0) 0xFFFF else checksum
    }
}
