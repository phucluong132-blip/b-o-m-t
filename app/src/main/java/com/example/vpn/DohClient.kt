package com.example.vpn

import com.example.data.preferences.CustomDnsStore
import com.example.data.preferences.DnsProvider
import okhttp3.ConnectionPool
import okhttp3.Dns
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.InetAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory

/**
 * Lightweight, protected DNS-over-HTTPS (RFC 8484 wire POST) client used by
 * [FastDnsProbe.benchmarkProvidersForProtocol] so DoH latency probes never leak outside VPN
 * or fall back to plaintext UDP/53.
 */
class DohClient(
    private val protectSocket: (Socket) -> Boolean = { true },
    timeoutMs: Long = 2200L
) {
    private val boundedMs = timeoutMs.coerceIn(800L, 4000L)

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(4, 10, TimeUnit.SECONDS))
        .connectTimeout(boundedMs, TimeUnit.MILLISECONDS)
        .readTimeout(boundedMs, TimeUnit.MILLISECONDS)
        .writeTimeout(boundedMs, TimeUnit.MILLISECONDS)
        .callTimeout(boundedMs, TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(false)
        .dns(object : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
                val builtin = DnsProvider.entries.firstOrNull {
                    CustomDnsStore.matchesDohHost(it.dohUrl, hostname)
                }
                if (builtin != null) {
                    return listOf(
                        InetAddress.getByName(builtin.primaryIp),
                        InetAddress.getByName(builtin.secondaryIp)
                    )
                }
                return Dns.SYSTEM.lookup(hostname)
            }
        })
        .socketFactory(object : SocketFactory() {
            private val delegate = getDefault()
            override fun createSocket(): Socket = delegate.createSocket().also { protectSocket(it) }
            override fun createSocket(host: String?, port: Int): Socket =
                delegate.createSocket(host, port).also { protectSocket(it) }
            override fun createSocket(host: String?, port: Int, localHost: InetAddress?, localPort: Int): Socket =
                delegate.createSocket(host, port, localHost, localPort).also { protectSocket(it) }
            override fun createSocket(host: InetAddress?, port: Int): Socket =
                delegate.createSocket(host, port).also { protectSocket(it) }
            override fun createSocket(address: InetAddress?, port: Int, localAddress: InetAddress?, localPort: Int): Socket =
                delegate.createSocket(address, port, localAddress, localPort).also { protectSocket(it) }
        })
        .build()

    fun resolve(dohUrl: String, dnsPayload: ByteArray, expectedTxId: Int): ByteArray? {
        if (!dohUrl.startsWith("https://")) return null
        return try {
            val req = Request.Builder()
                .url(dohUrl)
                .header("Accept", DNS_MESSAGE_MEDIA)
                .post(dnsPayload.toRequestBody(DNS_MESSAGE_TYPE))
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val bytes = resp.body?.bytes() ?: return null
                if (!DnsPacketProcessor.isValidDnsResponse(bytes, expectedTxId, bytes.size)) return null
                bytes
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun close() {
        runCatching { client.dispatcher.cancelAll() }
        runCatching { client.connectionPool.evictAll() }
        runCatching { client.dispatcher.executorService.shutdown() }
    }

    companion object {
        private const val DNS_MESSAGE_MEDIA = "application/dns-message"
        private val DNS_MESSAGE_TYPE = DNS_MESSAGE_MEDIA.toMediaType()
    }
}
