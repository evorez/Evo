package com.evo.evorez.net

import android.content.Context
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import com.evo.evorez.PrefsManager
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Built-in RFC 8484 DNS-over-HTTPS (DoH) resolver and local loopback HTTP/CONNECT proxy.
 *
 * Routes both WebView requests (via androidx.webkit.ProxyController) and app-initiated
 * HttpURLConnection calls through the selected DoH provider without root or VpnService.
 */
object SecureDnsEngine {

    private data class CacheEntry(
        val addresses: List<InetAddress>,
        val blocked: Boolean,
        val expiresAtMs: Long
    )

    private sealed class ResolveOutcome {
        data class Resolved(val addresses: List<InetAddress>) : ResolveOutcome()
        data object Blocked : ResolveOutcome()
        data object TransportFailure : ResolveOutcome()
    }

    private val BOOTSTRAP_IPS: Map<String, List<String>> = mapOf(
        "dns.adguard-dns.com" to listOf("94.140.14.14", "94.140.15.15"),
        "cloudflare-dns.com" to listOf("1.1.1.1", "1.0.0.1"),
        "dns.google" to listOf("8.8.8.8", "8.8.4.4"),
        "dns.quad9.net" to listOf("9.9.9.9", "149.112.112.112")
    )

    private val IPV4_REGEX = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")
    private val cache = ConcurrentHashMap<String, CacheEntry>()
    private val dohLookupCount = AtomicLong(0L)
    private val dohLookupNs = AtomicLong(0L)

    fun getDebugDohStats(): Pair<Long, Long> = dohLookupCount.get() to dohLookupNs.get()
    private val proxyExecutor = Executors.newCachedThreadPool()
    private val proxyLifecycleLock = Any()
    private val directExecutor = Executor { runnable -> runnable.run() }

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var activeEndpoint: String? = null

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var proxyPort: Int = -1

    @Volatile
    private var proxyRunning: Boolean = false

    @Volatile
    private var appliedWebViewProxyPort: Int = -1

    fun init(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        val endpoint = PrefsManager(ctx).activeSecureDnsEndpoint()
        activeEndpoint = endpoint
        if (endpoint != null) {
            proxyExecutor.execute {
                ensureProxyStarted()
            }
        }
    }

    fun apply(context: Context) {
        try {
        val ctx = context.applicationContext
        appContext = ctx
        val newEndpoint = PrefsManager(ctx).activeSecureDnsEndpoint()
        if (newEndpoint != activeEndpoint) {
            cache.clear()
            activeEndpoint = newEndpoint
        }
        if (newEndpoint == null) {
            clearWebViewProxyOverride()
            stopProxy()
        } else {
            val port = ensureProxyStarted()
            if (port > 0) {
                applyWebViewProxyOverride(port)
            }
        }
    
        } catch (_: Throwable) {
            // Reconfig must never take the app down.
        }
    }

    fun applyToWebView(context: Context) {
        try {
        val ctx = context.applicationContext
        appContext = ctx
        val endpoint = PrefsManager(ctx).activeSecureDnsEndpoint()
        if (endpoint != activeEndpoint) {
            cache.clear()
            activeEndpoint = endpoint
        }
        if (endpoint == null) {
            clearWebViewProxyOverride()
            stopProxy()
        } else {
            val port = ensureProxyStarted()
            if (port > 0) {
                applyWebViewProxyOverride(port)
            }
        }
    
        } catch (_: Throwable) {
            // Reconfig must never take the app down.
        }
    }

    fun openConnection(url: String, context: Context? = null): HttpURLConnection {
        context?.applicationContext?.let { ctx ->
            if (appContext == null) appContext = ctx
        }
        val ctx = context?.applicationContext ?: appContext
        val endpoint = if (ctx != null) {
            PrefsManager(ctx).activeSecureDnsEndpoint().also {
                if (it != activeEndpoint) {
                    cache.clear()
                    activeEndpoint = it
                }
            }
        } else {
            activeEndpoint
        }

        val parsed = URL(url)
        val isHttp = parsed.protocol.equals("http", ignoreCase = true) ||
            parsed.protocol.equals("https", ignoreCase = true)
        if (endpoint != null && isHttp && !isBypassHost(parsed.host.orEmpty())) {
            val port = ensureProxyStarted()
            if (port > 0) {
                val proxy = Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", port))
                return parsed.openConnection(proxy) as HttpURLConnection
            }
        }
        return parsed.openConnection() as HttpURLConnection
    }

    private fun applyWebViewProxyOverride(port: Int) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) return
        if (appliedWebViewProxyPort == port) return
        try {
            val config = ProxyConfig.Builder()
                .addProxyRule("127.0.0.1:$port")
                .addBypassRule("<-loopback>")
                .build()
            ProxyController.getInstance().setProxyOverride(config, directExecutor, {})
            appliedWebViewProxyPort = port
        } catch (_: Exception) {
        }
    }

    private fun clearWebViewProxyOverride() {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) return
        if (appliedWebViewProxyPort <= 0) return
        try {
            ProxyController.getInstance().clearProxyOverride(directExecutor, {})
            appliedWebViewProxyPort = -1
        } catch (_: Exception) {
        }
    }

    private fun ensureProxyStarted(): Int {
        synchronized(proxyLifecycleLock) {
            if (proxyRunning && proxyPort > 0 && serverSocket?.isClosed == false) {
                return proxyPort
            }
            return try {
                val loopback = InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))
                val ss = ServerSocket(0, 64, loopback)
                serverSocket = ss
                proxyPort = ss.localPort
                proxyRunning = true
                Thread({
                    acceptLoop(ss)
                }, "EvoDohProxy").apply {
                    isDaemon = true
                    start()
                }
                proxyPort
            } catch (_: Exception) {
                proxyRunning = false
                proxyPort = -1
                -1
            }
        }
    }

    private fun stopProxy() {
        synchronized(proxyLifecycleLock) {
            proxyRunning = false
            proxyPort = -1
            try {
                serverSocket?.close()
            } catch (_: Exception) {
            }
            serverSocket = null
        }
    }

    private fun acceptLoop(ss: ServerSocket) {
        while (proxyRunning && !ss.isClosed) {
            val client = try {
                ss.accept()
            } catch (_: Exception) {
                break
            }
            proxyExecutor.execute {
                handleProxyClient(client)
            }
        }
    }

    private fun handleProxyClient(client: Socket) {
        var upstream: Socket? = null
        try {
            client.tcpNoDelay = true
            client.soTimeout = 30_000
            val input = BufferedInputStream(client.getInputStream())
            val output = client.getOutputStream()

            val headerBytes = readHttpHeaderBlock(input) ?: return
            val headerText = String(headerBytes, Charsets.ISO_8859_1)
            val lines = headerText.split("\r\n")
            val requestLine = lines.firstOrNull()?.trim().orEmpty()
            if (requestLine.isEmpty()) return

            val parts = requestLine.split(' ')
            if (parts.size < 2) return
            val method = parts[0].uppercase(Locale.US)
            val target = parts[1]
            val version = parts.getOrElse(2) { "HTTP/1.1" }

            if (method == "CONNECT") {
                val (host, port) = parseHostPort(target, 443) ?: run {
                    writeSimpleError(output, 400, "Bad Request")
                    return
                }
                val upstreamSocket = connectHostViaDoh(host, port, output) ?: return
                upstream = upstreamSocket
                output.write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray(Charsets.US_ASCII))
                output.flush()
                relayBidirectional(client, input, output, upstreamSocket)
            } else {
                val uri = try {
                    URL(target)
                } catch (_: Exception) {
                    writeSimpleError(output, 400, "Bad Request")
                    return
                }
                val host = uri.host.orEmpty()
                val port = if (uri.port != -1) uri.port else if (uri.protocol.equals("https", true)) 443 else 80
                if (host.isBlank()) {
                    writeSimpleError(output, 400, "Bad Request")
                    return
                }
                val upstreamSocket = connectHostViaDoh(host, port, output) ?: return
                upstream = upstreamSocket

                val path = buildString {
                    append(uri.path?.takeIf { it.isNotEmpty() } ?: "/")
                    if (!uri.query.isNullOrEmpty()) append('?').append(uri.query)
                }
                val rebuilt = StringBuilder()
                rebuilt.append(method).append(' ').append(path).append(' ').append(version).append("\r\n")
                for (i in 1 until lines.size) {
                    val line = lines[i]
                    if (line.isEmpty()) continue
                    if (line.startsWith("Proxy-Connection:", ignoreCase = true) ||
                        line.startsWith("Proxy-Authorization:", ignoreCase = true)
                    ) {
                        continue
                    }
                    rebuilt.append(line).append("\r\n")
                }
                rebuilt.append("\r\n")

                val upOut = upstreamSocket.getOutputStream()
                upOut.write(rebuilt.toString().toByteArray(Charsets.ISO_8859_1))
                upOut.flush()
                relayBidirectional(client, input, output, upstreamSocket)
            }
        } catch (_: Exception) {
        } finally {
            try { upstream?.close() } catch (_: Exception) {}
            try { client.close() } catch (_: Exception) {}
        }
    }

    private fun connectHostViaDoh(host: String, port: Int, clientOut: OutputStream): Socket? {
        val outcome = resolveHost(host)
        val targets: List<InetAddress> = when (outcome) {
            is ResolveOutcome.Blocked -> {
                writeSimpleError(clientOut, 403, "Blocked by Secure DNS")
                return null
            }
            is ResolveOutcome.Resolved -> outcome.addresses
            is ResolveOutcome.TransportFailure -> {
                try {
                    InetAddress.getAllByName(host).toList()
                } catch (_: Exception) {
                    emptyList()
                }
            }
        }
        if (targets.isEmpty()) {
            writeSimpleError(clientOut, 502, "DNS Resolution Failed")
            return null
        }

        for (addr in targets) {
            val sock = Socket()
            try {
                sock.tcpNoDelay = true
                sock.soTimeout = 30_000
                sock.connect(InetSocketAddress(addr, port), 6_000)
                return sock
            } catch (_: Exception) {
                try { sock.close() } catch (_: Exception) {}
            }
        }
        writeSimpleError(clientOut, 502, "Upstream Connect Failed")
        return null
    }

    private fun relayBidirectional(
        client: Socket,
        clientIn: InputStream,
        clientOut: OutputStream,
        upstream: Socket
    ) {
        val upIn = upstream.getInputStream()
        val upOut = upstream.getOutputStream()
        val f = proxyExecutor.submit {
            pumpStream(upIn, clientOut)
            try { client.shutdownOutput() } catch (_: Exception) {}
        }
        pumpStream(clientIn, upOut)
        try { upstream.shutdownOutput() } catch (_: Exception) {}
        try { f.get() } catch (_: Exception) {}
    }

    private fun pumpStream(input: InputStream, output: OutputStream) {
        val buf = ByteArray(16 * 1024)
        try {
            while (true) {
                val n = input.read(buf)
                if (n == -1) break
                output.write(buf, 0, n)
                output.flush()
            }
        } catch (_: Exception) {
        }
    }

    private fun readHttpHeaderBlock(input: BufferedInputStream): ByteArray? {
        val out = ByteArrayOutputStream(512)
        var state = 0
        while (out.size() < 32 * 1024) {
            val b = input.read()
            if (b == -1) return null
            out.write(b)
            state = when (state) {
                0 -> if (b == '\r'.code) 1 else 0
                1 -> if (b == '\n'.code) 2 else if (b == '\r'.code) 1 else 0
                2 -> if (b == '\r'.code) 3 else 0
                3 -> if (b == '\n'.code) return out.toByteArray() else if (b == '\r'.code) 1 else 0
                else -> 0
            }
        }
        return null
    }

    private fun writeSimpleError(output: OutputStream, code: Int, reason: String) {
        try {
            val msg = "HTTP/1.1 $code $reason\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
            output.write(msg.toByteArray(Charsets.US_ASCII))
            output.flush()
        } catch (_: Exception) {
        }
    }

    private fun parseHostPort(authority: String, defaultPort: Int): Pair<String, Int>? {
        val trimmed = authority.trim()
        if (trimmed.isEmpty()) return null
        return if (trimmed.startsWith("[")) {
            val close = trimmed.indexOf(']')
            if (close <= 1) return null
            val host = trimmed.substring(1, close)
            val rest = trimmed.substring(close + 1)
            val port = if (rest.startsWith(":")) rest.substring(1).toIntOrNull() ?: defaultPort else defaultPort
            host to port
        } else {
            val colon = trimmed.lastIndexOf(':')
            if (colon > 0) {
                val host = trimmed.substring(0, colon)
                val port = trimmed.substring(colon + 1).toIntOrNull() ?: defaultPort
                host to port
            } else {
                trimmed to defaultPort
            }
        }
    }

    private fun isBypassHost(host: String): Boolean {
        val h = host.trim().lowercase(Locale.US)
        if (h.isEmpty() || h == "localhost" || h.endsWith(".local") || h == "::1") return true
        if (h.contains(':')) return true // IPv6 literal
        if (IPV4_REGEX.matches(h)) {
            if (h.startsWith("127.") || h.startsWith("10.") || h.startsWith("192.168.")) return true
            return true // Any direct IPv4 literal needs no DNS lookup
        }
        return false
    }

    private fun resolveHost(rawHost: String): ResolveOutcome {
        val host = rawHost.trim().lowercase(Locale.US).trimEnd('.')
        if (host.isEmpty()) return ResolveOutcome.TransportFailure
        if (isBypassHost(host)) {
            return try {
                ResolveOutcome.Resolved(InetAddress.getAllByName(host).toList())
            } catch (_: Exception) {
                ResolveOutcome.TransportFailure
            }
        }

        val endpoint = activeEndpoint ?: return ResolveOutcome.TransportFailure
        val now = System.currentTimeMillis()
        cache[host]?.let { entry ->
            if (entry.expiresAtMs > now) {
                return if (entry.blocked) ResolveOutcome.Blocked else ResolveOutcome.Resolved(entry.addresses)
            }
        }

        // Query A record first; if none, try AAAA record.
        val aResult = queryDohWire(endpoint, host, qType = 1)
        if (aResult is WireQueryResult.Blocked) {
            cache[host] = CacheEntry(emptyList(), blocked = true, expiresAtMs = now + 60_000L)
            return ResolveOutcome.Blocked
        }
        if (aResult is WireQueryResult.Success && aResult.addresses.isNotEmpty()) {
            val ttlMs = (aResult.minTtlSec.coerceIn(30L, 300L)) * 1000L
            cache[host] = CacheEntry(aResult.addresses, blocked = false, expiresAtMs = now + ttlMs)
            return ResolveOutcome.Resolved(aResult.addresses)
        }

        val aaaaResult = queryDohWire(endpoint, host, qType = 28)
        if (aaaaResult is WireQueryResult.Blocked) {
            cache[host] = CacheEntry(emptyList(), blocked = true, expiresAtMs = now + 60_000L)
            return ResolveOutcome.Blocked
        }
        if (aaaaResult is WireQueryResult.Success && aaaaResult.addresses.isNotEmpty()) {
            val ttlMs = (aaaaResult.minTtlSec.coerceIn(30L, 300L)) * 1000L
            cache[host] = CacheEntry(aaaaResult.addresses, blocked = false, expiresAtMs = now + ttlMs)
            return ResolveOutcome.Resolved(aaaaResult.addresses)
        }

        return ResolveOutcome.TransportFailure
    }

    private sealed class WireQueryResult {
        data class Success(val addresses: List<InetAddress>, val minTtlSec: Long) : WireQueryResult()
        data object Blocked : WireQueryResult()
        data object Error : WireQueryResult()
    }

    private fun queryDohWire(endpoint: String, host: String, qType: Int): WireQueryResult {
        val t0 = System.nanoTime()
        val wireQuery = buildDnsQueryPacket(host, qType) ?: return WireQueryResult.Error
        val parsed = try {
            URL(endpoint)
        } catch (_: Exception) {
            return WireQueryResult.Error
        }
        val dohHost = parsed.host?.lowercase(Locale.US).orEmpty()
        val bootstrapList = BOOTSTRAP_IPS[dohHost]
        val result = if (!bootstrapList.isNullOrEmpty()) {
            var resolved: WireQueryResult = WireQueryResult.Error
            for (ip in bootstrapList) {
                val res = executeDohPost(parsed, connectHost = ip, sniHost = dohHost, wireQuery = wireQuery)
                if (res !is WireQueryResult.Error) {
                    resolved = res
                    break
                }
            }
            resolved
        } else {
            executeDohPost(parsed, connectHost = null, sniHost = dohHost, wireQuery = wireQuery)
        }
        dohLookupCount.incrementAndGet()
        dohLookupNs.addAndGet((System.nanoTime() - t0).coerceAtLeast(0L))
        return result
    }

    private fun executeDohPost(
        endpointUrl: URL,
        connectHost: String?,
        sniHost: String,
        wireQuery: ByteArray
    ): WireQueryResult {
        var conn: HttpsURLConnection? = null
        return try {
            val targetUrl = if (connectHost != null) {
                URL(
                    endpointUrl.protocol,
                    connectHost,
                    endpointUrl.port,
                    endpointUrl.file
                )
            } else {
                endpointUrl
            }
            conn = (targetUrl.openConnection(Proxy.NO_PROXY) as HttpsURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                useCaches = false
                instanceFollowRedirects = false
                connectTimeout = 2500
                readTimeout = 2500
                setRequestProperty("Host", if (endpointUrl.port != -1) "$sniHost:${endpointUrl.port}" else sniHost)
                setRequestProperty("Content-Type", "application/dns-message")
                setRequestProperty("Accept", "application/dns-message")
                setFixedLengthStreamingMode(wireQuery.size)
                if (connectHost != null && sniHost.isNotBlank()) {
                    sslSocketFactory = SniSslSocketFactory(
                        HttpsURLConnection.getDefaultSSLSocketFactory(),
                        sniHost
                    )
                    hostnameVerifier = HostnameVerifier { _, session ->
                        HttpsURLConnection.getDefaultHostnameVerifier().verify(sniHost, session)
                    }
                }
            }
            conn.outputStream.use { it.write(wireQuery) }
            if (conn.responseCode !in 200..299) {
                return WireQueryResult.Error
            }
            val respBytes = conn.inputStream.use { it.readBytes() }
            parseDnsResponsePacket(respBytes)
        } catch (_: Exception) {
            WireQueryResult.Error
        } finally {
            conn?.disconnect()
        }
    }

    private fun buildDnsQueryPacket(host: String, qType: Int): ByteArray? {
        val labels = host.split('.').filter { it.isNotEmpty() }
        if (labels.isEmpty()) return null
        val out = ByteArrayOutputStream(64)
        // Header: ID=0, RD=1, QDCOUNT=1
        out.write(0x00)
        out.write(0x00)
        out.write(0x01)
        out.write(0x00)
        out.write(0x00)
        out.write(0x01)
        out.write(0x00)
        out.write(0x00)
        out.write(0x00)
        out.write(0x00)
        out.write(0x00)
        out.write(0x00)
        for (label in labels) {
            val bytes = label.toByteArray(Charsets.US_ASCII)
            if (bytes.size > 63) return null
            out.write(bytes.size)
            out.write(bytes)
        }
        out.write(0x00)
        // QTYPE
        out.write((qType ushr 8) and 0xFF)
        out.write(qType and 0xFF)
        // QCLASS = IN (1)
        out.write(0x00)
        out.write(0x01)
        return out.toByteArray()
    }

    private fun parseDnsResponsePacket(data: ByteArray): WireQueryResult {
        if (data.size < 12) return WireQueryResult.Error
        val flags = readU16(data, 2)
        val rcode = flags and 0x0F
        if (rcode == 3) return WireQueryResult.Blocked // NXDOMAIN
        if (rcode != 0) return WireQueryResult.Error

        val qdCount = readU16(data, 4)
        val anCount = readU16(data, 6)
        var pos = 12

        for (i in 0 until qdCount) {
            pos = skipDnsName(data, pos)
            if (pos < 0 || pos + 4 > data.size) return WireQueryResult.Error
            pos += 4
        }

        val addresses = ArrayList<InetAddress>(anCount.coerceAtLeast(1))
        var minTtl = 300L
        var sawZeroIp = false

        for (i in 0 until anCount) {
            pos = skipDnsName(data, pos)
            if (pos < 0 || pos + 10 > data.size) break
            val type = readU16(data, pos)
            val clazz = readU16(data, pos + 2)
            val ttl = readU32(data, pos + 4)
            val rdLen = readU16(data, pos + 8)
            pos += 10
            if (pos + rdLen > data.size) break

            if (clazz == 1 && ((type == 1 && rdLen == 4) || (type == 28 && rdLen == 16))) {
                val raw = data.copyOfRange(pos, pos + rdLen)
                val addr = try {
                    InetAddress.getByAddress(raw)
                } catch (_: Exception) {
                    null
                }
                if (addr != null) {
                    if (addr.isAnyLocalAddress) {
                        sawZeroIp = true
                    } else {
                        addresses.add(addr)
                        if (ttl in 1..minTtl) minTtl = ttl
                    }
                }
            }
            pos += rdLen
        }

        if (addresses.isEmpty() && sawZeroIp) {
            return WireQueryResult.Blocked
        }
        return WireQueryResult.Success(addresses, minTtl)
    }

    private fun skipDnsName(data: ByteArray, start: Int): Int {
        var pos = start
        var steps = 0
        while (pos < data.size && steps++ < 128) {
            val len = data[pos].toInt() and 0xFF
            if (len == 0) return pos + 1
            if ((len and 0xC0) == 0xC0) {
                return if (pos + 2 <= data.size) pos + 2 else -1
            }
            pos += 1 + len
        }
        return -1
    }

    private fun readU16(data: ByteArray, offset: Int): Int {
        return ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)
    }

    private fun readU32(data: ByteArray, offset: Int): Long {
        return ((data[offset].toLong() and 0xFF) shl 24) or
            ((data[offset + 1].toLong() and 0xFF) shl 16) or
            ((data[offset + 2].toLong() and 0xFF) shl 8) or
            (data[offset + 3].toLong() and 0xFF)
    }

    private class SniSslSocketFactory(
        private val delegate: SSLSocketFactory,
        private val sniHost: String
    ) : SSLSocketFactory() {
        override fun getDefaultCipherSuites(): Array<String> = delegate.defaultCipherSuites
        override fun getSupportedCipherSuites(): Array<String> = delegate.supportedCipherSuites

        private fun configureSni(socket: Socket): Socket {
            if (socket is SSLSocket) {
                try {
                    val params = socket.sslParameters
                    params.serverNames = listOf(SNIHostName(sniHost))
                    socket.sslParameters = params
                } catch (_: Exception) {
                }
            }
            return socket
        }

        override fun createSocket(s: Socket, host: String, port: Int, autoClose: Boolean): Socket =
            configureSni(delegate.createSocket(s, sniHost, port, autoClose))

        override fun createSocket(host: String, port: Int): Socket =
            configureSni(delegate.createSocket(host, port))

        override fun createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket =
            configureSni(delegate.createSocket(host, port, localHost, localPort))

        override fun createSocket(host: InetAddress, port: Int): Socket =
            configureSni(delegate.createSocket(host, port))

        override fun createSocket(address: InetAddress, port: Int, localAddress: InetAddress, localPort: Int): Socket =
            configureSni(delegate.createSocket(address, port, localAddress, localPort))
    }
}
