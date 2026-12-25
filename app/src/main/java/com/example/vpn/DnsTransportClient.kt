package com.example.vpn

import android.os.Build
import java.io.EOFException
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Pure Kotlin/JDK DNS-over-TLS (DoT, port 853) and TCP/53 fallback client.
 * - Zero external dependencies; compatible with minSdk = 21 through Android 16.
 * - Strict 2-byte big-endian length framing with max 4096-byte safety cap.
 * - Strict TLS hostname verification on both API 24+ (HTTPS endpoint ID) and API 21-23.
 * - Synchronized single-connection reuse per server, cleanly closed on network switch/stop.
 */
class DnsTransportClient {

    private class PooledDotConn(
        val key: String,
        val socket: SSLSocket
    )

    private val dotLock = Any()
    private val dotConnections = LinkedHashMap<String, PooledDotConn>()

    fun queryDot(
        serverIp: String,
        dotHost: String,
        dnsPayload: ByteArray,
        expectedTxId: Int,
        protectSocket: (Socket) -> Boolean = { true },
        timeoutMs: Int = TRANSPORT_TIMEOUT_MS
    ): ByteArray? {
        if (serverIp.isBlank() || dotHost.isBlank()) return null
        val frame = frameLengthPrefixed(dnsPayload) ?: return null
        val boundedTimeout = timeoutMs.coerceIn(500, TRANSPORT_TIMEOUT_MS)
        val key = "$serverIp|$dotHost"

        // Try pooled socket first, then retry once with a fresh connection
        repeat(2) { attempt ->
            val socket = obtainDotSocket(key, serverIp, dotHost, protectSocket, boundedTimeout, forceNew = attempt > 0)
                ?: return@repeat
            val result = synchronized(socket) {
                try {
                    socket.soTimeout = boundedTimeout
                    val out = socket.outputStream
                    out.write(frame)
                    out.flush()
                    readLengthPrefixed(socket.inputStream, expectedTxId)
                } catch (_: Throwable) {
                    null
                }
            }
            if (result != null) return result
            evictDotConnection(key, socket)
        }
        return null
    }

    private fun obtainDotSocket(
        key: String,
        serverIp: String,
        dotHost: String,
        protectSocket: (Socket) -> Boolean,
        timeoutMs: Int,
        forceNew: Boolean
    ): SSLSocket? {
        if (!forceNew) {
            synchronized(dotLock) {
                val existing = dotConnections[key]?.socket
                if (existing != null && !existing.isClosed && existing.isConnected) {
                    return existing
                }
                dotConnections.remove(key)
            }
        }
        val fresh = openVerifiedDotSocket(serverIp, dotHost, protectSocket, timeoutMs) ?: return null
        synchronized(dotLock) {
            val prev = dotConnections.put(key, PooledDotConn(key, fresh))?.socket
            if (prev != null && prev !== fresh) {
                runCatching { prev.close() }
            }
        }
        return fresh
    }

    private fun openVerifiedDotSocket(
        serverIp: String,
        dotHost: String,
        protectSocket: (Socket) -> Boolean,
        timeoutMs: Int
    ): SSLSocket? {
        var rawSocket: Socket? = null
        var sslSocket: SSLSocket? = null
        return try {
            rawSocket = Socket()
            rawSocket.tcpNoDelay = true
            rawSocket.soTimeout = timeoutMs
            if (!protectSocket(rawSocket)) {
                rawSocket.close()
                return null
            }
            rawSocket.connect(InetSocketAddress(serverIp, DOT_PORT), timeoutMs)

            val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
            sslSocket = factory.createSocket(rawSocket, dotHost, DOT_PORT, true) as SSLSocket
            sslSocket.soTimeout = timeoutMs

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                val params = sslSocket.sslParameters
                params.endpointIdentificationAlgorithm = "HTTPS"
                params.serverNames = listOf(SNIHostName(dotHost))
                sslSocket.sslParameters = params
            }

            sslSocket.startHandshake()

            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
                val verified = HttpsURLConnection.getDefaultHostnameVerifier()
                    .verify(dotHost, sslSocket.session)
                if (!verified) {
                    runCatching { sslSocket.close() }
                    return null
                }
            }
            sslSocket
        } catch (_: Throwable) {
            runCatching { sslSocket?.close() }
            runCatching { rawSocket?.close() }
            null
        }
    }

    private fun evictDotConnection(key: String, target: SSLSocket) {
        synchronized(dotLock) {
            val current = dotConnections[key]?.socket
            if (current === target) {
                dotConnections.remove(key)
            }
        }
        runCatching { target.close() }
    }

    fun resetDotConnections() {
        val toClose = synchronized(dotLock) {
            val list = dotConnections.values.map { it.socket }
            dotConnections.clear()
            list
        }
        for (sock in toClose) {
            runCatching { sock.close() }
        }
    }

    fun queryTcp53(
        serverIp: String,
        dnsPayload: ByteArray,
        expectedTxId: Int,
        protectSocket: (Socket) -> Boolean = { true },
        timeoutMs: Int = TRANSPORT_TIMEOUT_MS
    ): ByteArray? {
        if (serverIp.isBlank()) return null
        val frame = frameLengthPrefixed(dnsPayload) ?: return null
        val boundedTimeout = timeoutMs.coerceIn(500, TRANSPORT_TIMEOUT_MS)
        var socket: Socket? = null
        return try {
            socket = Socket()
            socket.tcpNoDelay = true
            socket.soTimeout = boundedTimeout
            if (!protectSocket(socket)) return null
            socket.connect(InetSocketAddress(serverIp, DNS_PORT), boundedTimeout)
            val out = socket.outputStream
            out.write(frame)
            out.flush()
            readLengthPrefixed(socket.inputStream, expectedTxId)
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { socket?.close() }
        }
    }

    companion object {
        const val DOT_PORT = 853
        const val DNS_PORT = 53
        const val TRANSPORT_TIMEOUT_MS = 2500
        const val MAX_DNS_MESSAGE_BYTES = 4096

        /**
         * Wraps a DNS wire message with a 2-byte big-endian length prefix per RFC 1035 / RFC 7858.
         */
        fun frameLengthPrefixed(dnsPayload: ByteArray): ByteArray? {
            if (dnsPayload.size < 12 || dnsPayload.size > MAX_DNS_MESSAGE_BYTES) return null
            val out = ByteArray(2 + dnsPayload.size)
            out[0] = ((dnsPayload.size ushr 8) and 0xFF).toByte()
            out[1] = (dnsPayload.size and 0xFF).toByte()
            System.arraycopy(dnsPayload, 0, out, 2, dnsPayload.size)
            return out
        }

        /**
         * Reads a 2-byte big-endian length-prefixed DNS reply safely (bounded at 4096 bytes)
         * and validates TX ID / response header flags.
         */
        fun readLengthPrefixed(input: InputStream, expectedTxId: Int): ByteArray? {
            val lenBuf = ByteArray(2)
            if (!readExact(input, lenBuf, 2)) return null
            val msgLen = ((lenBuf[0].toInt() and 0xFF) shl 8) or (lenBuf[1].toInt() and 0xFF)
            if (msgLen < 12 || msgLen > MAX_DNS_MESSAGE_BYTES) return null
            val payload = ByteArray(msgLen)
            if (!readExact(input, payload, msgLen)) return null
            if (!DnsPacketProcessor.isValidDnsResponse(payload, expectedTxId, msgLen)) return null
            return payload
        }

        private fun readExact(input: InputStream, dest: ByteArray, count: Int): Boolean {
            var readTotal = 0
            while (readTotal < count) {
                val n = try {
                    input.read(dest, readTotal, count - readTotal)
                } catch (_: EOFException) {
                    return false
                }
                if (n < 0) return false
                readTotal += n
            }
            return true
        }
    }
}
