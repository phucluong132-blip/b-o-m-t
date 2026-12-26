package com.example.vpn

import java.net.InetAddress

data class SelfTestItem(
    val categoryLabel: String,
    val domain: String,
    val expectedBlocked: Boolean,
    val actualBlocked: Boolean,
    val rcode: Int,
    val checksumValid: Boolean,
    val statusVi: String,
    val passed: Boolean
)

data class SelfTestReport(
    val items: List<SelfTestItem>,
    val receivedDnsPackets: Long,
    val passedCount: Int,
    val totalCount: Int,
    val checkedAtMs: Long = System.currentTimeMillis()
)

/**
 * Runs a REAL live self-test directly through [DnsPacketProcessor] and [DomainFilterEngine].
 * Builds genuine IPv4+UDP+DNS query ByteArrays, evaluates filter rules, constructs the NXDOMAIN
 * or allowed reply packet, and verifies IPv4 header checksum, port swap, TX ID, and RCODE.
 */
object DnsSelfTestRunner {

    fun run(
        engine: DomainFilterEngine,
        receivedDnsPackets: Long,
        extraCategories: Set<BlockCategory> = emptySet(),
        extraBlockedDomains: Set<String> = emptySet()
    ): SelfTestReport {
        val samples = listOf(
            Triple("QC", engine.sampleDomainFor(BlockCategory.ADS_TRACKERS) ?: "doubleclick.net", true),
            Triple("Cá cược", engine.sampleDomainFor(BlockCategory.GAMBLING) ?: "bet365.com", true),
            Triple("18+", engine.sampleDomainFor(BlockCategory.ADULT_NSFW) ?: "pornhub.com", true),
            Triple("Lậu/Rác", engine.sampleDomainFor(BlockCategory.PIRACY_SPAM) ?: "1337x.to", true),
            Triple("Lừa đảo", engine.sampleDomainFor(BlockCategory.PHISHING_MALWARE) ?: "coinhive.com", true),
            Triple("Tên miền sạch", "example.com", false)
        )

        val items = samples.mapIndexed { idx, (label, domain, expectBlocked) ->
            val txId = 0x4100 + idx
            val rawQueryPacket = buildIpv4UdpDnsQueryPacket(
                txId = txId,
                domain = domain,
                srcIp = byteArrayOf(10, 0, 0, 2),
                dstIp = byteArrayOf(94, 140.toByte(), 14, 14),
                srcPort = 52000 + idx,
                dstPort = 53
            )
            val parsed = DnsPacketProcessor.parseUdpDnsQuery(rawQueryPacket, rawQueryPacket.size)
            if (parsed == null) {
                return@mapIndexed SelfTestItem(
                    categoryLabel = label,
                    domain = domain,
                    expectedBlocked = expectBlocked,
                    actualBlocked = false,
                    rcode = -1,
                    checksumValid = false,
                    statusVi = "LỖI (parse)",
                    passed = false
                )
            }
            val decision = engine.evaluateDetailed(
                rawDomain = parsed.domain,
                extraCategories = extraCategories,
                extraBlockedDomains = extraBlockedDomains
            )
            val blocked = decision.category != BlockCategory.NONE
            val dnsReply = if (blocked) {
                DnsPacketProcessor.buildNxDomainResponse(parsed)
            } else {
                DnsPacketProcessor.buildSyntheticAddressResponse(
                    parsed,
                    listOf(InetAddress.getByAddress(byteArrayOf(93.toByte(), 184.toByte(), 216.toByte(), 34.toByte()))),
                    60L
                )
            }
            val fullReply = DnsPacketProcessor.buildUdpResponsePacket(parsed, dnsReply)
            val csumOk = DnsPacketProcessor.verifyIpv4HeaderChecksum(fullReply)
            val replyTxId = ((dnsReply[0].toInt() and 0xFF) shl 8) or (dnsReply[1].toInt() and 0xFF)
            val rcode = dnsReply[3].toInt() and 0x0F
            val portsSwapped = readU16(fullReply, 20) == 53 && readU16(fullReply, 22) == (52000 + idx)
            val integrityOk = csumOk && replyTxId == txId && portsSwapped

            val passed = (blocked == expectBlocked) && integrityOk && (!expectBlocked || rcode == 3)
            val statusVi = when {
                !integrityOk -> "LỖI gói tin"
                expectBlocked && blocked && rcode == 3 -> "ĐÃ CHẶN (NXDOMAIN)"
                expectBlocked && !blocked -> "LỌT (chưa bật lọc?)"
                !expectBlocked && !blocked -> "CHO PHÉP (sạch)"
                else -> "CHẶN NHẦM"
            }

            SelfTestItem(
                categoryLabel = label,
                domain = domain,
                expectedBlocked = expectBlocked,
                actualBlocked = blocked,
                rcode = rcode,
                checksumValid = csumOk,
                statusVi = statusVi,
                passed = passed
            )
        }

        return SelfTestReport(
            items = items,
            receivedDnsPackets = receivedDnsPackets,
            passedCount = items.count { it.passed },
            totalCount = items.size
        )
    }

    /** Constructs a genuine IPv4 + UDP + DNS query wire packet (valid IPv4 header checksum). */
    fun buildIpv4UdpDnsQueryPacket(
        txId: Int,
        domain: String,
        srcIp: ByteArray = byteArrayOf(10, 0, 0, 2),
        dstIp: ByteArray = byteArrayOf(1, 1, 1, 1),
        srcPort: Int = 53000,
        dstPort: Int = 53,
        qType: Int = DnsPacketProcessor.QTYPE_A
    ): ByteArray {
        val dns = DnsPacketProcessor.buildQueryPacket(txId, domain, qType)
        val udpLen = 8 + dns.size
        val totalLen = 20 + udpLen
        val out = ByteArray(totalLen)
        out[0] = 0x45.toByte()
        writeU16(out, 2, totalLen)
        out[6] = 0x40.toByte()
        out[8] = 64.toByte()
        out[9] = 17.toByte() // UDP
        System.arraycopy(srcIp, 0, out, 12, 4)
        System.arraycopy(dstIp, 0, out, 16, 4)
        writeU16(out, 10, DnsPacketProcessor.computeIpChecksumPublic(out, 0, 20))
        writeU16(out, 20, srcPort)
        writeU16(out, 22, dstPort)
        writeU16(out, 24, udpLen)
        writeU16(out, 26, 0)
        System.arraycopy(dns, 0, out, 28, dns.size)
        return out
    }

    private fun readU16(buf: ByteArray, offset: Int): Int =
        ((buf[offset].toInt() and 0xFF) shl 8) or (buf[offset + 1].toInt() and 0xFF)

    private fun writeU16(buf: ByteArray, offset: Int, value: Int) {
        buf[offset] = ((value ushr 8) and 0xFF).toByte()
        buf[offset + 1] = (value and 0xFF).toByte()
    }
}
