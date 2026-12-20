package com.streamcore.app.engine

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.serializer
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.jsoup.Jsoup
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val BRIDGE_NAME = "StreamCoreBridge"
private const val MAX_SCRIPT_BYTES = 4 * 1024 * 1024
private const val HTTP_TIMEOUT_SECONDS = 12L
private const val HTTP_CALL_TIMEOUT_SECONDS = 20L
private const val DEFAULT_USER_AGENT =
    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36 StreamCore/1.0"
private const val EMPTY_RESULT_PAYLOAD = "{\"ok\":false,\"error\":\"The add-on returned an empty result\"}"
private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

private val BRIDGE_SHIM = """
    (function () {
      var bridge = window.StreamCoreBridge;
      var toHeaders = function (headers) {
        if (headers === undefined || headers === null) return '{}';
        return typeof headers === 'string' ? headers : JSON.stringify(headers);
      };
      window.httpGet = function (url, headersJson) {
        return bridge.httpGet(String(url), toHeaders(headersJson));
      };
      window.httpPost = function (url, body, headersJson) {
        return bridge.httpPost(
          String(url),
          body === undefined || body === null ? '' : String(body),
          toHeaders(headersJson)
        );
      };
      window.jsoupSelect = function (html, cssQuery) {
        return bridge.jsoupSelect(
          String(html === undefined || html === null ? '' : html),
          String(cssQuery)
        );
      };
    })();
""".trimIndent()

class AddonExecutionException(message: String, cause: Throwable? = null) : Exception(message, cause)

class AddonTimeoutException(message: String) : Exception(message)

/**
 * Runs installed JavaScript add-ons in a fresh, off-screen WebView.
 *
 * Add-on scripts can use the global helpers httpGet(url, headers), httpPost(url, body, headers),
 * and jsoupSelect(html, cssQuery). A script can export an object named `addon` or define global
 * functions with these names:
 *
 * - getMainPage(addon) -> List<HomeSection>
 * - search(addon, query) -> List<MediaItem>
 * - load(addon, url) -> MediaDetails
 * - loadLinks(addon, episodeData) -> List<StreamLink>
 *
 * Every call is isolated in its own WebView. The bridge blocks WebView network loads, file access,
 * and navigation. Native HTTP calls and the whole method have a strict timeout.
 */
class AddonRuntime(
    context: Context,
    client: OkHttpClient = defaultHttpClient(),
) {
    private val appContext = context.applicationContext

    private val httpClient: OkHttpClient = client.newBuilder()
        .connectTimeout(HTTP_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(HTTP_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .writeTimeout(HTTP_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .callTimeout(HTTP_CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    private val stremioRuntime = StremioRuntime(client)

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    suspend fun getMainPage(
        addon: AddonManifest,
        cachedScript: String? = null,
    ): Result<List<HomeSection>> {
        nativeOnlyError(addon)?.let { return Result.failure(it) }
        if (addon.isStremio) return stremioRuntime.getMainPage(addon, cachedScript)
        return execute(
            addon = addon,
            method = "getMainPage",
            args = buildJsonArray { add(addonJson(addon)) },
            cachedScript = cachedScript,
        ) { data ->
            decodeList<HomeSection>(data).map { section ->
                section.copy(items = section.items.map { it.withAddonId(addon) })
            }
        }
    }

    suspend fun search(
        addon: AddonManifest,
        query: String,
        cachedScript: String? = null,
    ): Result<List<MediaItem>> {
        nativeOnlyError(addon)?.let { return Result.failure(it) }
        if (addon.isStremio) return stremioRuntime.search(addon, query, cachedScript)
        return execute(
            addon = addon,
            method = "search",
            args = buildJsonArray {
                add(addonJson(addon))
                add(JsonPrimitive(query))
            },
            cachedScript = cachedScript,
        ) { data ->
            decodeList<MediaItem>(data).map { it.withAddonId(addon) }
        }
    }

    suspend fun load(
        addon: AddonManifest,
        url: String,
        cachedScript: String? = null,
    ): Result<MediaDetails> {
        nativeOnlyError(addon)?.let { return Result.failure(it) }
        if (addon.isStremio) return stremioRuntime.load(addon, url, cachedScript)
        return execute(
            addon = addon,
            method = "load",
            args = buildJsonArray {
                add(addonJson(addon))
                add(JsonPrimitive(url))
            },
            cachedScript = cachedScript,
        ) { data ->
            decodeDetails(data)
        }
    }

    suspend fun loadLinks(
        addon: AddonManifest,
        episodeData: String,
        cachedScript: String? = null,
    ): Result<List<StreamLink>> {
        nativeOnlyError(addon)?.let { return Result.failure(it) }
        if (addon.isStremio) return stremioRuntime.loadLinks(addon, episodeData, cachedScript)
        return execute(
            addon = addon,
            method = "loadLinks",
            args = buildJsonArray {
                add(addonJson(addon))
                add(JsonPrimitive(episodeData))
            },
            cachedScript = cachedScript,
        ) { data ->
            decodeList<StreamLink>(data)
        }
    }

    private fun nativeOnlyError(addon: AddonManifest): AddonExecutionException? {
        val label = addon.nativeOnlyLabel ?: return null
        return AddonExecutionException("${addon.displayName} is $label. StreamCore cannot run it.")
    }

    private suspend fun <T> execute(
        addon: AddonManifest,
        method: String,
        args: JsonArray,
        cachedScript: String? = null,
        decode: (JsonElement) -> T,
    ): Result<T> = runCatching {
        withTimeout(TIMEOUT_MILLIS) {
            if (addon.scriptUrl.isBlank() && cachedScript.isNullOrBlank()) {
                throw AddonExecutionException("Add-on '${addon.displayName}' has no scriptUrl")
            }

            val script = cachedScript?.takeIf { it.isNotBlank() } ?: fetchScript(addon.scriptUrl)
            val payload = withContext(Dispatchers.Main.immediate) {
                executeInWebView(addon, script, method, args)
            }

            val envelope = json.parseToJsonElement(payload).jsonObject
            val ok = (envelope["ok"] as? JsonPrimitive)?.booleanOrNull == true
            if (!ok) {
                val errorElement = envelope["error"]
                val message = (errorElement as? JsonPrimitive)?.contentOrNull
                    ?: errorElement?.toString()
                    ?: "The add-on did not report an error message"
                throw AddonExecutionException(message)
            }

            decode(envelope["data"] ?: JsonNull)
        }
    }.recoverCatching { error ->
        if (error is TimeoutCancellationException) {
            throw AddonTimeoutException(
                "Add-on '${addon.displayName}' timed out after ${TIMEOUT_MILLIS / 1000} seconds in '$method'",
            )
        }
        throw error
    }

    private suspend fun fetchScript(scriptUrl: String): String = withContext(Dispatchers.IO) {
        val url = scriptUrl.trim().toHttpUrlOrNull()
            ?: throw AddonExecutionException("Invalid add-on script URL: $scriptUrl")
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/javascript, text/javascript, */*;q=0.8")
            .header("User-Agent", DEFAULT_USER_AGENT)
            .get()
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw AddonExecutionException("Add-on script request failed with HTTP ${response.code}")
            }
            val body = response.body ?: throw AddonExecutionException("Add-on script response is empty")
            val bytes = body.bytes()
            if (bytes.size > MAX_SCRIPT_BYTES) {
                throw AddonExecutionException(
                    "Add-on script is larger than ${MAX_SCRIPT_BYTES / (1024 * 1024)} MB",
                )
            }
            String(bytes, Charsets.UTF_8).removePrefix("\uFEFF")
        }
    }

    private fun addonJson(addon: AddonManifest): JsonObject =
        json.encodeToJsonElement(AddonManifest.serializer(), addon).jsonObject

    private inline fun <reified T> decodeList(data: JsonElement): List<T> =
        json.decodeFromJsonElement(ListSerializer(serializer<T>()), unwrapJsonString(data))

    private fun decodeDetails(data: JsonElement): MediaDetails =
        json.decodeFromJsonElement(MediaDetails.serializer(), unwrapJsonString(data))

    private fun unwrapJsonString(element: JsonElement): JsonElement {
        if (element is JsonPrimitive && element.isString) {
            val raw = element.content.trim()
            if (raw.startsWith("[") || raw.startsWith("{")) {
                return runCatching { json.parseToJsonElement(raw) }.getOrElse { element }
            }
        }
        return element
    }

    private fun MediaItem.withAddonId(addon: AddonManifest): MediaItem =
        copy(addonId = addon.id.ifBlank { addon.internalName })

    @SuppressLint("SetJavaScriptEnabled")
    private fun configure(webView: WebView) {
        webView.setBackgroundColor(Color.TRANSPARENT)
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = false
            allowFileAccess = false
            allowContentAccess = false
            javaScriptCanOpenWindowsAutomatically = false
            loadsImagesAutomatically = false
            blockNetworkImage = true
            blockNetworkLoads = true
            setSupportMultipleWindows(false)
            cacheMode = WebSettings.LOAD_NO_CACHE
            mediaPlaybackRequiresUserGesture = true
            userAgentString = DEFAULT_USER_AGENT
        }
    }

    private suspend fun executeInWebView(
        addon: AddonManifest,
        script: String,
        method: String,
        args: JsonArray,
    ): String = suspendCancellableCoroutine { continuation ->
        val mainHandler = Handler(Looper.getMainLooper())
        val cleanedUp = AtomicBoolean(false)
        val invocationStarted = AtomicBoolean(false)
        var webView: WebView? = null
        var bridge: Bridge? = null

        fun cleanup() {
            if (!cleanedUp.compareAndSet(false, true)) return
            bridge?.detach()
            bridge = null
            webView?.let { view ->
                view.stopLoading()
                view.removeJavascriptInterface(BRIDGE_NAME)
                view.webViewClient = WebViewClient()
                view.destroy()
            }
            webView = null
        }

        fun finish(payload: String?, error: Throwable?) {
            mainHandler.post {
                cleanup()
                if (!continuation.isActive) return@post
                if (error != null) {
                    continuation.resumeWithException(error)
                } else {
                    continuation.resume(payload.orEmpty())
                }
            }
        }

        continuation.invokeOnCancellation {
            mainHandler.post { cleanup() }
        }

        try {
            val view = WebView(appContext)
            webView = view
            configure(view)

            val hostBridge = Bridge(httpClient, json) { payload -> finish(payload, null) }
            bridge = hostBridge
            view.addJavascriptInterface(hostBridge, BRIDGE_NAME)

            view.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): Boolean = true

                override fun onPageFinished(view: WebView?, url: String?) {
                    if (!invocationStarted.compareAndSet(false, true)) return
                    view?.evaluateJavascript(buildInvocation(method, args.toString()), null)
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?,
                ) {
                    if (request?.isForMainFrame == true) {
                        finish(
                            null,
                            AddonExecutionException(
                                "WebView failed to load the add-on page: ${error?.description ?: "unknown error"}",
                            ),
                        )
                    }
                }
            }

            val baseUrl = addon.baseUrl.trim().takeIf { it.toHttpUrlOrNull() != null }
            view.loadDataWithBaseURL(baseUrl, buildHtml(script), "text/html", "utf-8", null)
        } catch (error: Throwable) {
            finish(null, error)
        }
    }

    /**
     * Public so the WebView can reflect on its annotated methods on every Android version.
     */
    class Bridge(
        private val client: OkHttpClient,
        private val json: Json,
        private val onPayload: (String) -> Unit,
    ) {
        @Volatile
        private var active = true

        fun detach() {
            active = false
        }

        @JavascriptInterface
        fun onResult(payload: String?) {
            if (!active) return
            onPayload(payload ?: EMPTY_RESULT_PAYLOAD)
        }

        @JavascriptInterface
        fun httpGet(url: String?, headersJson: String?): String {
            ensureActive()
            val builder = Request.Builder()
                .url(requireHttpUrl(url))
                .header("User-Agent", DEFAULT_USER_AGENT)
                .get()
            applyHeaders(builder, parseHeaders(headersJson))
            return execute(builder.build())
        }

        @JavascriptInterface
        fun httpPost(url: String?, body: String?, headersJson: String?): String {
            ensureActive()
            val builder = Request.Builder()
                .url(requireHttpUrl(url))
                .header("User-Agent", DEFAULT_USER_AGENT)
                .post(body.orEmpty().toRequestBody(JSON_MEDIA_TYPE))
            applyHeaders(builder, parseHeaders(headersJson))
            return execute(builder.build())
        }

        @JavascriptInterface
        fun jsoupSelect(html: String?, cssQuery: String?): String {
            ensureActive()
            val query = cssQuery?.trim().orEmpty()
            if (query.isEmpty()) return "[]"
            val document = Jsoup.parse(html.orEmpty())
            val result = buildJsonArray {
                document.select(query).forEach { element -> add(element.outerHtml()) }
            }
            return result.toString()
        }

        private fun ensureActive() {
            if (!active) {
                throw IllegalStateException("Add-on execution has ended")
            }
        }

        private fun execute(request: Request): String {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("HTTP ${response.code} ${response.message} for ${request.url}")
                }
                return response.body?.string().orEmpty()
            }
        }

        private fun parseHeaders(headersJson: String?): Map<String, String> {
            if (headersJson.isNullOrBlank()) return emptyMap()
            val element = runCatching { json.parseToJsonElement(headersJson) }.getOrNull()
            if (element !is JsonObject) return emptyMap()
            return buildMap {
                element.forEach { (name, value) ->
                    val text = (value as? JsonPrimitive)?.contentOrNull
                    if (name.isNotBlank() && text != null) {
                        put(name, text)
                    }
                }
            }
        }

        private fun applyHeaders(builder: Request.Builder, headers: Map<String, String>) {
            headers.forEach { (name, value) -> builder.header(name, value) }
        }

        private fun requireHttpUrl(url: String?): HttpUrl {
            val trimmed = url?.trim().orEmpty()
            return trimmed.toHttpUrlOrNull()
                ?: throw IllegalArgumentException("Only absolute http and https URLs are allowed")
        }
    }

    companion object {
        const val TIMEOUT_MILLIS = 30_000L

        fun defaultHttpClient(): OkHttpClient = NetworkClient.shared
    }
}

private fun buildHtml(script: String): String {
    val safeScript = script.replace("</script", "<\\/script", ignoreCase = true)
    return "<!DOCTYPE html><html><head><meta charset=\"utf-8\">" +
        "<script>$BRIDGE_SHIM</script>" +
        "<script>$safeScript</script>" +
        "</head><body></body></html>"
}

private fun buildInvocation(method: String, argsJson: String): String {
    val methodLiteral = JsonPrimitive(method).toString()
    val argsLiteral = JsonPrimitive(argsJson).toString()
    return """
        (function () {
          var host = window.StreamCoreBridge;
          var methodName = $methodLiteral;
          var args;
          try {
            args = JSON.parse($argsLiteral);
          } catch (error) {
            args = [];
          }
          Promise.resolve().then(function () {
            var receiver = null;
            var fn = null;
            try {
              if (typeof addon !== 'undefined' && addon && typeof addon[methodName] === 'function') {
                receiver = addon;
                fn = addon[methodName];
              }
            } catch (error) {
              fn = null;
            }
            try {
              if (!fn && window.addon && typeof window.addon[methodName] === 'function') {
                receiver = window.addon;
                fn = window.addon[methodName];
              }
            } catch (error) {
                fn = null;
            }
            try {
              if (!fn && typeof window[methodName] === 'function') {
                receiver = window;
                fn = window[methodName];
              }
            } catch (error) {
              fn = null;
            }
            try {
              if (!fn) {
                var globalFunction = window.eval(methodName);
                if (typeof globalFunction === 'function') {
                  receiver = window;
                  fn = globalFunction;
                }
              }
            } catch (error) {
              fn = null;
            }
            if (!fn) {
              throw new Error('Add-on does not export a function named ' + methodName);
            }
            return fn.apply(receiver, args);
          }).then(function (data) {
            var payload;
            try {
              payload = JSON.stringify({ ok: true, data: data === undefined ? null : data });
            } catch (error) {
              payload = JSON.stringify({
                ok: false,
                error: 'Add-on returned a value that cannot be converted to JSON: ' + String(error)
              });
            }
            host.onResult(payload);
          }).catch(function (error) {
            var message = error && error.stack ? String(error.stack) : String(error);
            host.onResult(JSON.stringify({ ok: false, error: message }));
          });
        })();
    """.trimIndent()
}
