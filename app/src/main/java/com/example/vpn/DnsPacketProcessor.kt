package com.example.vpn

import java.nio.ByteBuffer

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

    fun extractQueryDomain(dns: ByteArray): String? {
        if (dns.size < 13) return null
        val qdCount = ((dns[4].toInt() and 0xFF) shl 8) or (dns[5].toInt() and 0xFF)
        if (qdCount <= 0) return null

        var offset = 12
        val sb = StringBuilder()
        var safety = 0
        while (offset < dns.size && safety < 64) {
            safety++
            val labelLen = dns[offset].toInt() and 0xFF
            if (labelLen == 0) break
            if ((labelLen and 0xC0) == 0xC0) break
            offset++
            if (offset + labelLen > dns.size) return null
            if (sb.isNotEmpty()) sb.append('.')
            sb.append(String(dns, offset, labelLen, Charsets.US_ASCII))
            offset += labelLen
        }
        return sb.toString().ifEmpty { null }
    }

    fun buildNxDomainDnsPayload(queryPayload: ByteArray): ByteArray {
        val truncatedSize = findQuestionEndOffset(queryPayload)
        val response = queryPayload.copyOf(truncatedSize)
        if (response.size >= 12) {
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
        return response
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

    fun buildIpv4UdpResponse(request: ParsedDnsUdpPacket, dnsResponse: ByteArray): ByteArray {
        val ipHeaderLen = 20
        val udpHeaderLen = 8
        val totalLength = ipHeaderLen + udpHeaderLen + dnsResponse.size
        val out = ByteArray(totalLength)
        val buffer = ByteBuffer.wrap(out)

        // IPv4 Header (20 bytes)
        buffer.put(0x45.toByte()) // Version 4, IHL 5
        buffer.put(0x00.toByte()) // TOS
        buffer.putShort(totalLength.toShort())
        buffer.putShort(0x0000.toShort()) // Identification
        buffer.putShort(0x4000.toShort()) // Flags: Don't Fragment
        buffer.put(64.toByte()) // TTL
        buffer.put(17.toByte()) // Protocol UDP
        buffer.putShort(0) // Checksum placeholder
        // Swap source and destination IP
        buffer.put(request.destIp)
        buffer.put(request.sourceIp)

        // UDP Header (8 bytes)
        buffer.putShort(request.destPort.toShort())
        buffer.putShort(request.sourcePort.toShort())
        buffer.putShort((udpHeaderLen + dnsResponse.size).toShort())
        buffer.putShort(0) // UDP Checksum placeholder

        buffer.put(dnsResponse)

        // Calculate IPv4 header checksum
        val ipChecksum = computeChecksum(out, 0, ipHeaderLen)
        out[10] = ((ipChecksum ushr 8) and 0xFF).toByte()
        out[11] = (ipChecksum and 0xFF).toByte()

        // Calculate UDP checksum with IPv4 pseudo-header
        val udpChecksum = computeIpv4UdpChecksum(out, ipHeaderLen, udpHeaderLen + dnsResponse.size)
        out[ipHeaderLen + 6] = ((udpChecksum ushr 8) and 0xFF).toByte()
        out[ipHeaderLen + 7] = (udpChecksum and 0xFF).toByte()

        return out
    }

    fun buildIpv6UdpResponse(request: ParsedDnsUdpPacket, dnsResponse: ByteArray): ByteArray {
        val ipHeaderLen = 40
        val udpHeaderLen = 8
        val payloadLength = udpHeaderLen + dnsResponse.size
        val out = ByteArray(ipHeaderLen + payloadLength)
        val buffer = ByteBuffer.wrap(out)

        // IPv6 Header (40 bytes)
        buffer.put(0x60.toByte()) // Version 6
        buffer.put(0x00.toByte())
        buffer.putShort(0)
        buffer.putShort(payloadLength.toShort()) // Payload length
        buffer.put(17.toByte()) // Next Header: UDP
        buffer.put(64.toByte()) // Hop Limit
        buffer.put(request.destIp) // 16 bytes
        buffer.put(request.sourceIp) // 16 bytes

        // UDP Header (8 bytes)
        buffer.putShort(request.destPort.toShort())
        buffer.putShort(request.sourcePort.toShort())
        buffer.putShort(payloadLength.toShort())
        buffer.putShort(0) // Checksum placeholder

        buffer.put(dnsResponse)

        val udpChecksum = computeIpv6UdpChecksum(out, ipHeaderLen, payloadLength)
        out[ipHeaderLen + 6] = ((udpChecksum ushr 8) and 0xFF).toByte()
        out[ipHeaderLen + 7] = (udpChecksum and 0xFF).toByte()

        return out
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
