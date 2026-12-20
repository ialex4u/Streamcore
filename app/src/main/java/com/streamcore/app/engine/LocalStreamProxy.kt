package com.streamcore.app.engine

import android.content.Context
import android.util.Log
import android.webkit.CookieManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * On-device HTTP stream proxy on 127.0.0.1.
 *
 * Media3 ExoPlayer does not send custom Referer / Origin / Cookie headers on child HLS
 * playlists, AES-128 #EXT-X-KEY requests and .ts segments, which makes many TBCPL / w2w.lol
 * streams fail with HTTP 403. Every stream URL is wrapped as:
 *
 *   http://127.0.0.1:{port}/stream?url={encodedUrl}&referer={encodedReferer}&ua={encodedUserAgent}
 *
 * The proxy requests the upstream resource through the shared DoH OkHttpClient with the exact
 * Referer, Origin, User-Agent and CookieManager cookies for that host. HLS manifests are
 * rewritten so every variant playlist, key URI, init map and segment URL points back to the
 * proxy with the same headers.
 */
object LocalStreamProxy {
    private const val TAG = "LocalStreamProxy"
    private const val HOST = "127.0.0.1"
    private val PORTS = intArrayOf(17777, 17778, 17779, 17780)
    const val DEFAULT_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    @Volatile
    var port: Int = PORTS.first()
        private set

    @Volatile
    private var running = false

    private var serverSocket: ServerSocket? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Built from NetworkClient.shared so it keeps the DoH DNS resolver, but without call or
    // read timeouts so long video segments can stream continuously.
    private val client: OkHttpClient by lazy {
        NetworkClient.shared.newBuilder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .writeTimeout(0, TimeUnit.MILLISECONDS)
            .callTimeout(0, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    /** Start the loopback server once. Safe to call from Application.onCreate(). */
    @Synchronized
    fun start(context: Context) {
        if (running) return
        val loopback = InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))
        var bound: ServerSocket? = null
        for (candidate in PORTS) {
            try {
                val socket = ServerSocket()
                socket.reuseAddress = true
                socket.bind(InetSocketAddress(loopback, candidate))
                bound = socket
                port = candidate
                break
            } catch (_: Exception) {
                runCatching { bound?.close() }
                bound = null
            }
        }
        if (bound == null) {
            Log.w(TAG, "Could not bind any loopback port for the stream proxy")
            return
        }
        serverSocket = bound
        running = true
        Log.i(TAG, "Local stream proxy started on http://$HOST:$port")
        scope.launch {
            while (scope.isActive && running) {
                val socket = try {
                    bound.accept()
                } catch (_: Exception) {
                    break
                }
                socket.tcpNoDelay = true
                socket.sendBufferSize = 64 * 1024
                socket.receiveBufferSize = 64 * 1024
                launch(Dispatchers.IO) {
                    handleClient(socket)
                }
            }
        }
    }

    /**
     * Wrap an upstream stream URL in the local proxy. Already local URLs and non-HTTP URLs
     * (offline file:// / content://) are returned unchanged.
     */
    fun wrapUrl(
        url: String,
        referer: String = "",
        userAgent: String = DEFAULT_USER_AGENT,
    ): String {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return trimmed
        if (!trimmed.startsWith("http://", ignoreCase = true) &&
            !trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return trimmed
        }
        if (trimmed.startsWith("http://$HOST:", ignoreCase = true) ||
            trimmed.startsWith("http://localhost:", ignoreCase = true)
        ) {
            return trimmed
        }
        if (!running) return trimmed
        val builder = StringBuilder("http://$HOST:$port/stream?url=")
            .append(encode(trimmed))
        if (referer.isNotBlank()) {
            builder.append("&referer=").append(encode(referer.trim()))
        }
        if (userAgent.isNotBlank()) {
            builder.append("&ua=").append(encode(userAgent.trim()))
        }
        return builder.toString()
    }

    fun isProxied(url: String): Boolean =
        url.startsWith("http://$HOST:$port/stream", ignoreCase = true)

    private fun encode(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")

    private fun decode(value: String): String =
        runCatching { URLDecoder.decode(value, Charsets.UTF_8.name()) }.getOrDefault(value)

    private fun handleClient(socket: Socket) {
        try {
            val reader = BufferedReader(InputStreamReader(socket.inputStream, StandardCharsets.UTF_8))
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0].uppercase(Locale.ROOT)
            val pathAndQuery = parts[1]
            val headers = HashMap<String, String>()
            var headerLine = reader.readLine()
            while (headerLine != null && headerLine.isNotEmpty()) {
                val colon = headerLine.indexOf(':')
                if (colon != -1) {
                    headers[headerLine.substring(0, colon).trim().lowercase(Locale.ROOT)] =
                        headerLine.substring(colon + 1).trim()
                }
                headerLine = reader.readLine()
            }

            val qIndex = pathAndQuery.indexOf('?')
            val path = if (qIndex >= 0) pathAndQuery.substring(0, qIndex) else pathAndQuery
            val query = if (qIndex >= 0) pathAndQuery.substring(qIndex + 1) else ""

            if (path != "/stream") {
                sendText(socket, 404, "Not found")
                return
            }
            if (method == "OPTIONS") {
                sendCors(socket)
                return
            }
            val params = parseQuery(query)
            var targetUrl = params["url"].orEmpty()
            // Robust fallback when an unencoded URL contained extra '&' parameters.
            if (targetUrl.isEmpty() || !targetUrl.startsWith("http")) {
                val idx = query.indexOf("url=")
                if (idx != -1) {
                    val after = query.substring(idx + 4)
                    val cut = listOf(after.indexOf("&referer="), after.indexOf("&ua="))
                        .filter { it >= 0 }
                        .minOrNull() ?: -1
                    targetUrl = decode(if (cut >= 0) after.substring(0, cut) else after)
                }
            }
            if (targetUrl.isBlank() ||
                (!targetUrl.startsWith("http://", true) && !targetUrl.startsWith("https://", true))
            ) {
                sendText(socket, 400, "Missing url parameter")
                return
            }

            val referer = params["referer"].orEmpty().trim()
            val userAgent = params["ua"].orEmpty().trim().ifBlank { DEFAULT_USER_AGENT }
            val origin = params["origin"].orEmpty().trim().ifBlank { originOf(referer) }

            val builder = Request.Builder()
                .url(targetUrl)
                .header("User-Agent", userAgent)
                .header("Accept", "*/*")
                .header("Accept-Language", "en-US,en;q=0.9,hi;q=0.8")
            if (referer.isNotBlank()) builder.header("Referer", referer)
            if (origin.isNotBlank()) builder.header("Origin", origin)
            val cookie = runCatching { CookieManager.getInstance().getCookie(targetUrl) }.getOrNull()
            if (!cookie.isNullOrBlank()) builder.header("Cookie", cookie)
            headers["range"]?.takeIf { it.isNotBlank() }?.let { builder.header("Range", it) }
            if (method == "HEAD") builder.head() else builder.get()

            client.newCall(builder.build()).execute().use { response ->
                val code = response.code
                val message = response.message.ifBlank { "OK" }
                val effectiveUrl = response.request.url.toString()
                val rawContentType = response.header("Content-Type").orEmpty()
                val looksHls = isHlsUrl(targetUrl) || isHlsUrl(effectiveUrl) ||
                    rawContentType.contains("mpegurl", true) || rawContentType.contains("m3u8", true)
                val body = response.body
                val bodyStream = body?.byteStream()
                var hlsBody: String? = null
                if (response.isSuccessful && method != "HEAD" && body != null) {
                    if (looksHls) {
                        hlsBody = body.string()
                    } else if (rawContentType.isBlank() || rawContentType.contains("text/", true) ||
                        rawContentType.contains("octet-stream", true)
                    ) {
                        // Some providers serve playlists without an .m3u8 extension or content type.
                        val peek = runCatching { response.peekBody(64).string() }.getOrNull().orEmpty()
                        if (peek.trimStart().startsWith("#EXTM3U")) {
                            hlsBody = body.string()
                        }
                    }
                }

                if (hlsBody != null) {
                    val rewritten = if (hlsBody.trimStart().startsWith("#EXTM3U")) {
                        rewriteHls(hlsBody, effectiveUrl, referer, userAgent)
                    } else {
                        hlsBody
                    }
                    val bytes = rewritten.toByteArray(StandardCharsets.UTF_8)
                    val out = socket.getOutputStream()
                    val head = buildString {
                        append("HTTP/1.1 ").append(code).append(' ').append(message).append("\r\n")
                        append("Content-Type: application/vnd.apple.mpegurl\r\n")
                        append("Content-Length: ").append(bytes.size).append("\r\n")
                        append("Cache-Control: no-store\r\n")
                        append("Access-Control-Allow-Origin: *\r\n")
                        append("Connection: close\r\n\r\n")
                    }
                    out.write(head.toByteArray(StandardCharsets.UTF_8))
                    out.write(bytes)
                    out.flush()
                    return
                }

                val output = socket.getOutputStream()
                val contentType = rawContentType.ifBlank {
                    if (looksHls) "application/vnd.apple.mpegurl" else "application/octet-stream"
                }
                val contentLength = body?.contentLength() ?: -1L
                val head = buildString {
                    append("HTTP/1.1 ").append(code).append(' ').append(message).append("\r\n")
                    append("Content-Type: ").append(contentType).append("\r\n")
                    if (contentLength >= 0) {
                        append("Content-Length: ").append(contentLength).append("\r\n")
                    }
                    response.header("Content-Range")?.let {
                        append("Content-Range: ").append(it).append("\r\n")
                    }
                    response.header("Accept-Ranges")?.let {
                        append("Accept-Ranges: ").append(it).append("\r\n")
                    } ?: append("Accept-Ranges: bytes\r\n")
                    append("Cache-Control: no-store\r\n")
                    append("Access-Control-Allow-Origin: *\r\n")
                    append("Access-Control-Allow-Methods: GET, HEAD, OPTIONS\r\n")
                    append("Access-Control-Allow-Headers: Range, Origin, Accept, Content-Type\r\n")
                    append("Access-Control-Expose-Headers: Content-Length, Content-Range, Accept-Ranges\r\n")
                    append("Connection: close\r\n\r\n")
                }
                output.write(head.toByteArray(StandardCharsets.UTF_8))
                output.flush()

                if (method != "HEAD" && bodyStream != null) {
                    val buffer = ByteArray(64 * 1024)
                    try {
                        while (true) {
                            val read = bodyStream.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                        }
                        output.flush()
                    } catch (_: Exception) {
                        // ExoPlayer closed the socket (seek or cancel). Exit quietly.
                    }
                }
            }
        } catch (error: Exception) {
            Log.w(TAG, "Proxy request failed: ${error.message}")
            runCatching { sendText(socket, 502, "Upstream request failed") }
        } finally {
            runCatching { socket.close() }
        }
    }

    /**
     * Rewrite every child playlist, AES-128 key, init map and media segment URL in an HLS
     * manifest so it goes through this proxy with the same Referer and User-Agent.
     */
    private fun rewriteHls(
        manifest: String,
        manifestUrl: String,
        referer: String,
        userAgent: String,
    ): String {
        val builder = StringBuilder()
        val uriRegex = Regex("URI=\"?([^\",\\s]+)\"?", RegexOption.IGNORE_CASE)
        for (line in manifest.lines()) {
            val trimmed = line.trim()
            when {
                trimmed.isEmpty() -> builder.append("\n")
                trimmed.startsWith("#") -> {
                    val rewrittenLine = if (trimmed.contains("URI=", ignoreCase = true)) {
                        uriRegex.replace(trimmed) { match ->
                            val original = match.groupValues[1]
                            val resolved = resolveUrl(manifestUrl, original)
                            "URI=\"${wrapUrl(resolved, referer, userAgent)}\""
                        }
                    } else {
                        trimmed
                    }
                    builder.append(rewrittenLine).append("\n")
                }
                else -> {
                    val resolved = resolveUrl(manifestUrl, trimmed)
                    builder.append(wrapUrl(resolved, referer, userAgent)).append("\n")
                }
            }
        }
        return builder.toString()
    }

    private fun resolveUrl(base: String, relativeOrAbsolute: String): String {
        val trimmed = relativeOrAbsolute.trim()
        if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) return trimmed
        return runCatching { URI(base).resolve(trimmed).toString() }.getOrElse {
            if (trimmed.startsWith("//")) {
                val scheme = base.substringBefore("://", "https")
                "$scheme:$trimmed"
            } else {
                val baseNoQuery = base.substringBefore('?').substringBefore('#')
                val slash = baseNoQuery.lastIndexOf('/')
                if (slash >= 0) baseNoQuery.substring(0, slash + 1) + trimmed.trimStart('/') else trimmed
            }
        }
    }

    private fun isHlsUrl(url: String): Boolean {
        val clean = url.substringBefore('?').substringBefore('#').lowercase(Locale.ROOT)
        return clean.contains(".m3u8") || clean.endsWith("/index.m3u8") ||
            url.contains("m3u8=", true) || url.contains("m3u8?", true)
    }

    private fun originOf(url: String): String {
        if (url.isBlank()) return ""
        return runCatching {
            val uri = URI(url)
            val scheme = uri.scheme ?: return@runCatching ""
            val host = uri.host ?: return@runCatching ""
            val port = if (uri.port >= 0) ":${uri.port}" else ""
            "$scheme://$host$port"
        }.getOrDefault("")
    }

    private fun parseQuery(query: String): Map<String, String> {
        val result = HashMap<String, String>()
        if (query.isBlank()) return result
        for (pair in query.split("&")) {
            if (pair.isEmpty()) continue
            val idx = pair.indexOf('=')
            if (idx <= 0) continue
            val key = decode(pair.substring(0, idx))
            val value = decode(pair.substring(idx + 1))
            result[key] = value
        }
        return result
    }

    private fun sendCors(socket: Socket) {
        val response = "HTTP/1.1 204 No Content\r\n" +
            "Access-Control-Allow-Origin: *\r\n" +
            "Access-Control-Allow-Methods: GET, HEAD, OPTIONS\r\n" +
            "Access-Control-Allow-Headers: Range, Origin, Accept, Content-Type\r\n" +
            "Access-Control-Max-Age: 86400\r\n" +
            "Content-Length: 0\r\n" +
            "Connection: close\r\n\r\n"
        socket.getOutputStream().write(response.toByteArray(StandardCharsets.UTF_8))
        socket.getOutputStream().flush()
    }

    private fun sendText(socket: Socket, code: Int, message: String) {
        val body = message.toByteArray(StandardCharsets.UTF_8)
        val head = buildString {
            append("HTTP/1.1 ").append(code).append(' ').append(message).append("\r\n")
            append("Content-Type: text/plain; charset=utf-8\r\n")
            append("Content-Length: ").append(body.size).append("\r\n")
            append("Connection: close\r\n\r\n")
        }
        val out: OutputStream = socket.getOutputStream()
        out.write(head.toByteArray(StandardCharsets.UTF_8))
        out.write(body)
        out.flush()
    }
}
