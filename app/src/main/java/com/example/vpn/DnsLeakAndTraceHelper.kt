package com.example.vpn

import com.example.data.preferences.DnsProtocol
import com.example.data.preferences.DnsServerTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory

data class DomainTraceResult(
    val domain: String,
    val matchedRuleVi: String,
    val blocked: Boolean,
    val cnameChain: List<String> = emptyList(),
    val resolvedIps: List<String> = emptyList(),
    val ttlSec: Long? = null,
    val serverLabel: String = "",
    val protocolLabel: String = "",
    val latencyMs: Int = 0
)

data class DnsLeakCheckResult(
    val probeEndpoint: String,
    val dnsResponded: Boolean,
    val activeProtocolLabel: String,
    val ipv6LeakDetected: Boolean,
    val summaryVi: String
)

/**
 * 1-tap domain rule trace & transparent DNS/IPv6 leak check (manual execution only, zero background tasks).
 */
object DnsLeakAndTraceHelper {

    const val LEAK_PROBE_DOMAIN = "whoami.akamai.net"
    private val DOH_MEDIA = "application/dns-message".toMediaType()

    suspend fun traceDomain(
        rawDomain: String,
        filterEngine: DomainFilterEngine,
        safeSearchEnabled: Boolean,
        antiRebindingEnabled: Boolean,
        target: DnsServerTarget,
        protocol: DnsProtocol,
        protectUdp: (DatagramSocket) -> Boolean = { true },
        protectTcp: (Socket) -> Boolean = { true }
    ): DomainTraceResult = withContext(Dispatchers.IO) {
        val domain = DomainFilterEngine.validateDomainStrict(rawDomain).getOrElse {
            return@withContext DomainTraceResult(
                domain = rawDomain.trim(),
                matchedRuleVi = it.message ?: "Tên miền không hợp lệ",
                blocked = false
            )
        }
        val startNs = System.nanoTime()
        val decision = filterEngine.evaluateDetailed(domain)
        if (decision.category != BlockCategory.NONE) {
            return@withContext DomainTraceResult(
                domain = domain,
                matchedRuleVi = decision.matchedRuleLabel,
                blocked = true,
                protocolLabel = "LOCAL",
                latencyMs = elapsedMs(startNs)
            )
        }

        val safeTarget = if (safeSearchEnabled && !decision.isCustomAllow) {
            SafeSearchHelper.targetHostFor(domain)
        } else null
        val lookupHost = safeTarget ?: domain

        val txId = ((System.nanoTime().toInt() xor 0x3A5B) and 0xFFFF)
        val query = DnsPacketProcessor.buildQueryPacket(txId, lookupHost, DnsPacketProcessor.QTYPE_A)
        val (reply, usedProto) = resolveOnce(target, protocol, query, txId, protectUdp, protectTcp)
            ?: return@withContext DomainTraceResult(
                domain = domain,
                matchedRuleVi = if (decision.isCustomAllow) "Luôn cho phép (không phản hồi upstream)" else "Không phản hồi từ ${target.label}",
                blocked = false,
                serverLabel = target.label,
                protocolLabel = protocol.shortLabel,
                latencyMs = elapsedMs(startNs)
            )

        val parsed = DnsPacketProcessor.parseDnsAnswers(reply)
        val cnameBlock = filterEngine.evaluateCnameChain(parsed.cnameChain, decision.isCustomAllow)
        if (cnameBlock != null) {
            return@withContext DomainTraceResult(
                domain = domain,
                matchedRuleVi = "CNAME: ${cnameBlock.first} (${cnameBlock.second.matchedRuleLabel})",
                blocked = true,
                cnameChain = parsed.cnameChain,
                serverLabel = target.label,
                protocolLabel = usedProto,
                latencyMs = elapsedMs(startNs)
            )
        }

        if (antiRebindingEnabled) {
            val badIp = DnsRebindingGuard.detectRebinding(lookupHost, parsed.addresses, decision.isCustomAllow)
            if (badIp != null) {
                return@withContext DomainTraceResult(
                    domain = domain,
                    matchedRuleVi = "Rebinding ($badIp)",
                    blocked = true,
                    cnameChain = parsed.cnameChain,
                    resolvedIps = parsed.addresses.mapNotNull { it.hostAddress },
                    ttlSec = parsed.minTtlSec,
                    serverLabel = target.label,
                    protocolLabel = usedProto,
                    latencyMs = elapsedMs(startNs)
                )
            }
        }

        val ruleLabel = when {
            decision.isCustomAllow -> "Luôn cho phép"
            safeTarget != null -> "SafeSearch → $safeTarget"
            else -> "Cho phép (không khớp luật chặn)"
        }
        DomainTraceResult(
            domain = domain,
            matchedRuleVi = ruleLabel,
            blocked = false,
            cnameChain = parsed.cnameChain,
            resolvedIps = parsed.addresses.mapNotNull { it.hostAddress },
            ttlSec = parsed.minTtlSec,
            serverLabel = target.label,
            protocolLabel = usedProto,
            latencyMs = elapsedMs(startNs)
        )
    }

    suspend fun checkDnsAndIpv6Leak(
        target: DnsServerTarget,
        protocol: DnsProtocol,
        blockIpv6DnsLeak: Boolean,
        protectUdp: (DatagramSocket) -> Boolean = { true },
        protectTcp: (Socket) -> Boolean = { true }
    ): DnsLeakCheckResult = withContext(Dispatchers.IO) {
        val txIdA = (System.nanoTime().toInt() and 0xFFFF)
        val qA = DnsPacketProcessor.buildQueryPacket(txIdA, LEAK_PROBE_DOMAIN, DnsPacketProcessor.QTYPE_A)
        val resA = resolveOnce(target, protocol, qA, txIdA, protectUdp, protectTcp)

        val txIdAAAA = ((System.nanoTime().toInt() + 99) and 0xFFFF)
        val qAAAA = DnsPacketProcessor.buildQueryPacket(txIdAAAA, LEAK_PROBE_DOMAIN, DnsPacketProcessor.QTYPE_AAAA)
        val resAAAA = if (blockIpv6DnsLeak) null else resolveOnce(target, protocol, qAAAA, txIdAAAA, protectUdp, protectTcp)

        val aaaaAddresses = resAAAA?.first?.let { DnsPacketProcessor.parseDnsAnswers(it).addresses }.orEmpty()
        val ipv6Leak = !blockIpv6DnsLeak && aaaaAddresses.isNotEmpty()
        val protoLabel = resA?.second ?: protocol.shortLabel
        val summary = when {
            resA == null -> "Endpoint $LEAK_PROBE_DOMAIN không phản hồi qua ${protocol.shortLabel} (${target.label})."
            ipv6Leak -> "DNS hoạt động qua $protoLabel nhưng phát hiện trả về bản ghi AAAA (nên bật chặn rò IPv6)."
            blockIpv6DnsLeak -> "DNS phản hồi qua $protoLabel (${target.label}) • AAAA đang bị chặn cục bộ (không rò IPv6)."
            else -> "DNS phản hồi qua $protoLabel (${target.label}) • Không ghi nhận địa chỉ AAAA rò rỉ."
        }
        DnsLeakCheckResult(
            probeEndpoint = "$LEAK_PROBE_DOMAIN → ${target.label} (${target.primaryIp})",
            dnsResponded = resA != null,
            activeProtocolLabel = protoLabel,
            ipv6LeakDetected = ipv6Leak,
            summaryVi = summary
        )
    }

    private fun resolveOnce(
        target: DnsServerTarget,
        protocol: DnsProtocol,
        payload: ByteArray,
        txId: Int,
        protectUdp: (DatagramSocket) -> Boolean,
        protectTcp: (Socket) -> Boolean
    ): Pair<ByteArray, String>? {
        if (protocol == DnsProtocol.DOH && target.dohUrl.startsWith("https://")) {
            val client = OkHttpClient.Builder()
                .connectTimeout(1800, TimeUnit.MILLISECONDS)
                .readTimeout(2000, TimeUnit.MILLISECONDS)
                .callTimeout(2500, TimeUnit.MILLISECONDS)
                .retryOnConnectionFailure(false)
                .dns(object : okhttp3.Dns {
                    override fun lookup(hostname: String): List<InetAddress> =
                        if (com.example.data.preferences.CustomDnsStore.matchesDohHost(target.dohUrl, hostname)) {
                            listOf(InetAddress.getByName(target.primaryIp))
                        } else {
                            okhttp3.Dns.SYSTEM.lookup(hostname)
                        }
                })
                .socketFactory(object : SocketFactory() {
                    private val delegate = getDefault()
                    override fun createSocket(): Socket = delegate.createSocket().also { protectTcp(it) }
                    override fun createSocket(host: String?, port: Int): Socket =
                        delegate.createSocket(host, port).also { protectTcp(it) }
                    override fun createSocket(host: String?, port: Int, localHost: InetAddress?, localPort: Int): Socket =
                        delegate.createSocket(host, port, localHost, localPort).also { protectTcp(it) }
                    override fun createSocket(host: InetAddress?, port: Int): Socket =
                        delegate.createSocket(host, port).also { protectTcp(it) }
                    override fun createSocket(address: InetAddress?, port: Int, localAddress: InetAddress?, localPort: Int): Socket =
                        delegate.createSocket(address, port, localAddress, localPort).also { protectTcp(it) }
                })
                .build()
            try {
                val req = Request.Builder()
                    .url(target.dohUrl)
                    .header("Accept", "application/dns-message")
                    .post(payload.toRequestBody(DOH_MEDIA))
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val bytes = resp.body?.bytes()
                        if (bytes != null && DnsPacketProcessor.isValidDnsResponse(bytes, txId, bytes.size)) {
                            return bytes to "DoH"
                        }
                    }
                }
            } catch (_: Throwable) {
            } finally {
                runCatching { client.connectionPool.evictAll() }
                runCatching { client.dispatcher.executorService.shutdown() }
            }
        }
        if (protocol == DnsProtocol.DOT && target.dotHost.isNotBlank()) {
            val dot = DnsTransportClient()
            try {
                val bytes = dot.queryDot(target.primaryIp, target.dotHost, payload, txId, protectTcp, 2000)
                if (bytes != null) return bytes to "DoT"
            } finally {
                dot.resetDotConnections()
            }
        }
        val udp = FastDnsProbe.resolveUdpWithRace(
            dnsPayload = payload,
            expectedTxId = txId,
            candidates = listOf(target.primaryIp),
            networkKind = NetworkKind.OTHER,
            protectSocket = protectUdp,
            timeoutMs = 1500
        )
        return udp?.let { it.second to "UDP/53" }
    }

    private fun elapsedMs(startNs: Long): Int =
        TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs).toInt().coerceAtLeast(0)
}
