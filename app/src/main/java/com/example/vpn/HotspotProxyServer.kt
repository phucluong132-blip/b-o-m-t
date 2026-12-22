package com.example.vpn

import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

data class HotspotProxyState(
    val isRunning: Boolean = false,
    val lanIp: String = "",
    val port: Int = HotspotProxyServer.DEFAULT_PORT,
    val blockedCount: Int = 0,
    val activeConnections: Int = 0,
    val errorMessage: String? = null
) {
    val displayAddress: String
        get() = if (lanIp.isNotBlank()) "$lanIp:$port" else "0.0.0.0:$port"
}

/**
 * Ultra-lightweight asynchronous local HTTP/HTTPS CONNECT proxy listening on 0.0.0.0:8888
 * so connected Wi-Fi Hotspot clients can configure Manual Proxy (`<phone_ip>:8888`) and
 * receive on-device Ads/Trackers & Gambling/Phishing domain blocking without root.
 *
 * Concurrency is strictly bounded with a [Semaphore] to protect 3-4GB RAM devices.
 */
object HotspotProxyServer {
    const val DEFAULT_PORT = 8888
    private const val MAX_CONCURRENT_CLIENTS = 24
    private const val HEADER_READ_LIMIT = 8192
    private const val CONNECT_TIMEOUT_MS = 5000
    private const val SOCKET_SO_TIMEOUT_MS = 12000
    private const val RELAY_BUFFER_SIZE = 16384
    private const val MAX_RELAY_POOL_SIZE = 16

    private val relayPoolLock = Any()
    private val relayBufferPool = ArrayDeque<ByteArray>(MAX_RELAY_POOL_SIZE)

    @Volatile
    private var serverSocket: ServerSocket? = null
    private var serverScope: CoroutineScope? = null
    private var acceptJob: Job? = null

    @Volatile
    private var blockAdsAndTrackers: Boolean = true
    @Volatile
    private var blockGamblingPhishing: Boolean = true
    @Volatile
    private var customBlocklist: Set<String> = emptySet()
    @Volatile
    private var customAllowlist: Set<String> = emptySet()
    @Volatile
    private var fastPathEnabled: Boolean = true

    private val _state = MutableStateFlow(HotspotProxyState())
    val state: StateFlow<HotspotProxyState> = _state.asStateFlow()

    fun updateRules(
        blockAdsAndTrackers: Boolean,
        blockGamblingPhishing: Boolean,
        customBlocklist: Set<String>,
        customAllowlist: Set<String>,
        fastPathEnabled: Boolean = this.fastPathEnabled
    ) {
        this.blockAdsAndTrackers = blockAdsAndTrackers
        this.blockGamblingPhishing = blockGamblingPhishing
        this.customBlocklist = customBlocklist
        this.customAllowlist = customAllowlist
        this.fastPathEnabled = fastPathEnabled
    }

    @Synchronized
    fun start(port: Int = DEFAULT_PORT): Boolean {
        if (port !in 1..65535) {
            _state.update { it.copy(isRunning = false, errorMessage = "Invalid port: $port") }
            return false
        }
        if (_state.value.isRunning && serverSocket?.isClosed == false) {
            val refreshedIp = detectLanIpAddress().orEmpty()
            if (refreshedIp.isNotBlank() && refreshedIp != _state.value.lanIp) {
                _state.update { it.copy(lanIp = refreshedIp) }
            }
            return true
        }
        stop()
        val lanIp = detectLanIpAddress().orEmpty()
        val exceptionHandler = CoroutineExceptionHandler { _, _ -> }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)
        return try {
            val ss = ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(InetAddress.getByName("0.0.0.0"), port), 50)
            }
            serverSocket = ss
            serverScope = scope
            _state.value = HotspotProxyState(
                isRunning = true,
                lanIp = lanIp.ifBlank { "192.168.43.1" },
                port = port,
                blockedCount = 0,
                activeConnections = 0,
                errorMessage = null
            )
            val semaphore = Semaphore(MAX_CONCURRENT_CLIENTS)
            acceptJob = scope.launch {
                while (isActive && !ss.isClosed) {
                    val client = try {
                        ss.accept()
                    } catch (_: Throwable) {
                        break
                    }
                    if (!semaphore.tryAcquire()) {
                        runCatching { client.close() }
                        continue
                    }
                    try {
                        scope.launch {
                            _state.update { it.copy(activeConnections = it.activeConnections + 1) }
                            try {
                                handleClient(client)
                            } catch (_: Throwable) {
                                // Ignore individual client disconnects or malformed requests
                            } finally {
                                runCatching { client.close() }
                                semaphore.release()
                                _state.update { it.copy(activeConnections = (it.activeConnections - 1).coerceAtLeast(0)) }
                            }
                        }
                    } catch (_: Throwable) {
                        runCatching { client.close() }
                        semaphore.release()
                    }
                }
            }
            true
        } catch (t: Throwable) {
            scope.cancel()
            runCatching { serverSocket?.close() }
            serverSocket = null
            serverScope = null
            _state.value = HotspotProxyState(
                isRunning = false,
                lanIp = lanIp,
                port = port,
                errorMessage = t.message ?: "Cannot bind port $port"
            )
            false
        }
    }

    @Synchronized
    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        serverScope?.cancel()
        serverScope = null
        synchronized(relayPoolLock) {
            relayBufferPool.clear()
        }
        _state.update {
            it.copy(
                isRunning = false,
                activeConnections = 0,
                errorMessage = null
            )
        }
    }

    fun refreshLanIp() {
        val ip = detectLanIpAddress()
        if (!ip.isNullOrBlank()) {
            _state.update { it.copy(lanIp = ip) }
        }
    }

    private fun handleClient(client: Socket) {
        client.soTimeout = SOCKET_SO_TIMEOUT_MS
        if (fastPathEnabled) runCatching { client.tcpNoDelay = true }
        val clientIn = BufferedInputStream(client.getInputStream())
        val clientOut = client.getOutputStream()

        val headerBytes = readHttpHeader(clientIn) ?: return
        val headerText = headerBytes.toString(Charsets.ISO_8859_1)
        val firstLineEnd = headerText.indexOf("\r\n").takeIf { it > 0 } ?: headerText.indexOf('\n')
        if (firstLineEnd <= 0) return
        val requestLine = headerText.substring(0, firstLineEnd).trim()

        val target = parseRequestTarget(requestLine, headerText) ?: return
        val currentState = _state.value
        val isSelfLoop = target.port == currentState.port && (
            target.host == "127.0.0.1" ||
                target.host == "localhost" ||
                target.host == "::1" ||
                (currentState.lanIp.isNotBlank() && target.host == currentState.lanIp)
            )
        if (isSelfLoop) {
            return
        }
        val blockedCategory = CustomDnsRulesHelper.shouldBlockDomain(
            domain = target.host,
            customBlocklist = customBlocklist,
            customAllowlist = customAllowlist,
            blockAdsAndTrackers = blockAdsAndTrackers,
            blockGamblingPhishing = blockGamblingPhishing
        )
        if (blockedCategory != null) {
            _state.update { it.copy(blockedCount = it.blockedCount + 1) }
            clientOut.write(buildForbiddenResponse(target.host))
            clientOut.flush()
            return
        }

        if (target.isConnectTunnel) {
            Socket().use { upstream ->
                upstream.soTimeout = SOCKET_SO_TIMEOUT_MS
                if (fastPathEnabled) runCatching { upstream.tcpNoDelay = true }
                upstream.connect(InetSocketAddress(target.host, target.port), CONNECT_TIMEOUT_MS)
                clientOut.write("HTTP/1.1 200 Connection Established\r\nProxy-Agent: LDP-VPN\r\n\r\n".toByteArray(Charsets.ISO_8859_1))
                clientOut.flush()
                relayBidirectional(clientIn, clientOut, upstream.getInputStream(), upstream.getOutputStream())
            }
        } else {
            Socket().use { upstream ->
                upstream.soTimeout = SOCKET_SO_TIMEOUT_MS
                if (fastPathEnabled) runCatching { upstream.tcpNoDelay = true }
                upstream.connect(InetSocketAddress(target.host, target.port), CONNECT_TIMEOUT_MS)
                val upstreamOut = upstream.getOutputStream()
                val upstreamIn = upstream.getInputStream()
                val rewritten = rewriteHttpRequestLineToOriginForm(headerText, requestLine)
                upstreamOut.write(rewritten.toByteArray(Charsets.ISO_8859_1))
                upstreamOut.flush()
                relayBidirectional(clientIn, clientOut, upstreamIn, upstreamOut)
            }
        }
    }

    private fun readHttpHeader(input: InputStream): ByteArray? {
        val out = ByteArrayOutputStream(512)
        var state = 0
        while (out.size() < HEADER_READ_LIMIT) {
            val b = input.read()
            if (b < 0) break
            out.write(b)
            state = when {
                state == 0 && b == '\r'.code -> 1
                state == 1 && b == '\n'.code -> 2
                state == 2 && b == '\r'.code -> 3
                state == 3 && b == '\n'.code -> return out.toByteArray()
                b == '\n'.code && state == 2 -> return out.toByteArray()
                b == '\r'.code -> 1
                else -> 0
            }
        }
        return null
    }

    internal data class ProxyTarget(
        val host: String,
        val port: Int,
        val isConnectTunnel: Boolean
    )

    internal fun parseRequestTarget(requestLine: String, fullHeaders: String): ProxyTarget? {
        val parts = requestLine.trim().split(' ')
        if (parts.size < 2) return null
        val method = parts[0].uppercase()
        val rawUri = parts[1].trim()

        if (method == "CONNECT") {
            val hostPort = splitHostAndPort(rawUri, defaultPort = 443) ?: return null
            return ProxyTarget(hostPort.first, hostPort.second, isConnectTunnel = true)
        }

        if (rawUri.startsWith("http://", ignoreCase = true) || rawUri.startsWith("https://", ignoreCase = true)) {
            val uri = runCatching { URI(rawUri) }.getOrNull() ?: return null
            val host = uri.host?.trim()?.lowercase()?.trimEnd('.') ?: return null
            val defaultPort = if (uri.scheme.equals("https", ignoreCase = true)) 443 else 80
            val port = if (uri.port in 1..65535) uri.port else defaultPort
            return ProxyTarget(host, port, isConnectTunnel = false)
        }

        val hostHeader = fullHeaders.lineSequence()
            .drop(1)
            .firstOrNull { it.startsWith("host:", ignoreCase = true) }
            ?.substringAfter(':')
            ?.trim()
            ?: return null
        val hostPort = splitHostAndPort(hostHeader, defaultPort = 80) ?: return null
        return ProxyTarget(hostPort.first, hostPort.second, isConnectTunnel = false)
    }

    private fun splitHostAndPort(authority: String, defaultPort: Int): Pair<String, Int>? {
        val trimmed = authority.trim()
        if (trimmed.isEmpty()) return null
        val host: String
        val port: Int
        if (trimmed.startsWith("[")) {
            val closeIdx = trimmed.indexOf(']')
            if (closeIdx <= 1) return null
            host = trimmed.substring(1, closeIdx).lowercase()
            val after = trimmed.substring(closeIdx + 1)
            port = if (after.startsWith(":")) {
                after.substring(1).toIntOrNull()?.takeIf { it in 1..65535 } ?: defaultPort
            } else {
                defaultPort
            }
        } else {
            val colonIdx = trimmed.lastIndexOf(':')
            if (colonIdx > 0 && colonIdx == trimmed.indexOf(':')) {
                host = trimmed.substring(0, colonIdx).trim().lowercase().trimEnd('.')
                port = trimmed.substring(colonIdx + 1).toIntOrNull()?.takeIf { it in 1..65535 } ?: defaultPort
            } else {
                host = trimmed.lowercase().trimEnd('.')
                port = defaultPort
            }
        }
        return if (host.isNotEmpty()) host to port else null
    }

    private fun rewriteHttpRequestLineToOriginForm(fullHeaders: String, requestLine: String): String {
        val parts = requestLine.split(' ')
        if (parts.size < 3) return fullHeaders
        val rawUri = parts[1]
        if (!rawUri.startsWith("http://", ignoreCase = true)) return fullHeaders
        val uri = runCatching { URI(rawUri) }.getOrNull() ?: return fullHeaders
        val path = uri.rawPath.orEmpty().ifEmpty { "/" }
        val query = uri.rawQuery?.takeIf { it.isNotEmpty() }?.let { "?$it" }.orEmpty()
        val newRequestLine = "${parts[0]} $path$query ${parts[2]}"
        return newRequestLine + fullHeaders.substring(requestLine.length)
    }

    private fun acquireRelayBuffer(): ByteArray {
        synchronized(relayPoolLock) {
            if (relayBufferPool.isNotEmpty()) {
                return relayBufferPool.removeFirst()
            }
        }
        return ByteArray(RELAY_BUFFER_SIZE)
    }

    private fun releaseRelayBuffer(buffer: ByteArray) {
        if (buffer.size != RELAY_BUFFER_SIZE) return
        synchronized(relayPoolLock) {
            if (relayBufferPool.size < MAX_RELAY_POOL_SIZE) {
                relayBufferPool.addLast(buffer)
            }
        }
    }

    private fun relayBidirectional(
        clientIn: InputStream,
        clientOut: OutputStream,
        upstreamIn: InputStream,
        upstreamOut: OutputStream
    ) {
        val scope = serverScope
        if (scope == null) {
            copyStream(upstreamIn, clientOut)
            return
        }
        val done = CountDownLatch(1)
        val upJob = scope.launch(Dispatchers.IO) {
            try {
                copyStream(clientIn, upstreamOut)
            } finally {
                done.countDown()
            }
        }
        try {
            copyStream(upstreamIn, clientOut)
        } finally {
            upJob.cancel()
            runCatching { done.await(300L, TimeUnit.MILLISECONDS) }
        }
    }

    private fun copyStream(input: InputStream, output: OutputStream) {
        val buffer = acquireRelayBuffer()
        try {
            while (true) {
                val n = input.read(buffer)
                if (n <= 0) break
                output.write(buffer, 0, n)
            }
        } catch (_: Throwable) {
            // Stream closed or idle socket timed out
        } finally {
            releaseRelayBuffer(buffer)
        }
    }

    internal fun buildForbiddenResponse(host: String): ByteArray {
        val body = "Blocked by LDP VPN Hotspot Shield: $host"
        val response = buildString {
            append("HTTP/1.1 403 Forbidden\r\n")
            append("Content-Type: text/plain; charset=utf-8\r\n")
            append("Content-Length: ").append(body.toByteArray(Charsets.UTF_8).size).append("\r\n")
            append("Connection: close\r\n\r\n")
            append(body)
        }
        return response.toByteArray(Charsets.UTF_8)
    }

    fun detectLanIpAddress(): String? {
        return runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            val candidates = ArrayList<Pair<Int, String>>()
            for (nif in interfaces) {
                if (!nif.isUp || nif.isLoopback) continue
                val name = nif.name.lowercase()
                val addrs = nif.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr !is Inet4Address || addr.isLoopbackAddress) continue
                    val ip = addr.hostAddress ?: continue
                    val priority = when {
                        ip.startsWith("192.168.43.") || ip.startsWith("192.168.137.") -> 1
                        name.startsWith("ap") || name.startsWith("swlan") || name.startsWith("tether") -> 2
                        ip.startsWith("192.168.") -> 3
                        ip.startsWith("172.") && addr.isSiteLocalAddress -> 4
                        ip.startsWith("10.") -> 5
                        else -> 9
                    }
                    candidates.add(priority to ip)
                }
            }
            candidates.minByOrNull { it.first }?.second
        }.getOrNull()
    }
}
