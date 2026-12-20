package com.streamcore.app.engine

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.streamcore.app.StreamCoreApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.util.LinkedHashMap
import java.util.LinkedHashSet
import kotlin.coroutines.resume

/**
 * Silent window-attached 360dp x 640dp off-screen WebView stream sniffer.
 *
 * It loads a TBCPL / w2w.lol watch page or a direct player route, clicks play buttons
 * every second, follows nested video iframes (never ad iframes) and intercepts
 * .m3u8 / .mpd / .mp4 / manifest / playlist requests through shouldInterceptRequest,
 * injected fetch / XHR hooks, Performance Resource Timing entries and live <video> /
 * <source> nodes (also inside accessible same-origin iframes) for up to 14 seconds.
 * Nothing is ever shown on screen. The first captured stream is reported right away
 * through [onStream], and every captured stream is returned at the end.
 */
class StreamExtractor(private val context: Context) {
    suspend fun extractStreams(
        pageUrl: String,
        referer: String = "",
        onStream: ((StreamLink) -> Unit)? = null,
    ): List<StreamLink> = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { continuation ->
            val lock = Any()
            val captured = LinkedHashSet<String>()
            val capturedHeaders = LinkedHashMap<String, Map<String, String>>()
            val defaultReferer = referer.ifBlank { pageUrl }
            val userAgent = USER_AGENT

            val activity = (context.applicationContext as? StreamCoreApp)?.currentActivity
            val root = activity?.findViewById<ViewGroup>(android.R.id.content)
            val handler = Handler(Looper.getMainLooper())
            val webViews = mutableListOf<WebView>()
            val clickRunnables = mutableListOf<Runnable>()
            val loadedFrames = LinkedHashSet<String>()
            loadedFrames.add(pageUrl)
            var closed = false

            fun makeLink(url: String, headers: Map<String, String>): StreamLink = StreamLink(
                source = "Server",
                name = "Server",
                url = url,
                referer = headers["Referer"].orEmpty().ifBlank { defaultReferer },
                headers = headers,
                isM3u8 = url.contains(".m3u8", ignoreCase = true),
                isDash = url.contains(".mpd", ignoreCase = true),
            )

            fun snapshot(): List<StreamLink> = synchronized(lock) {
                captured.map { url ->
                    makeLink(url, capturedHeaders[url] ?: mapOf("User-Agent" to userAgent, "Referer" to defaultReferer))
                }
            }

            fun recordStream(rawUrl: String, ref: String) {
                val url = rawUrl.trim()
                if (url.isBlank() || !isStreamUrl(url) || isBlockedAdUrl(url)) return
                val headers = mapOf(
                    "User-Agent" to userAgent,
                    "Referer" to ref.ifBlank { defaultReferer },
                )
                val added = synchronized(lock) {
                    val isNew = captured.add(url)
                    if (isNew) capturedHeaders[url] = headers
                    isNew
                }
                if (added && onStream != null) {
                    val link = makeLink(url, headers)
                    handler.post { if (!closed) runCatching { onStream.invoke(link) } }
                }
            }

            fun cleanup() {
                if (closed) return
                closed = true
                for (runnable in clickRunnables) runCatching { handler.removeCallbacks(runnable) }
                clickRunnables.clear()
                for (view in webViews.toList()) {
                    runCatching { view.stopLoading() }
                    runCatching { (view.parent as? ViewGroup)?.removeView(view) }
                    runCatching { view.destroy() }
                }
                webViews.clear()
            }

            fun snifferJs(): String = """
                (function(){
                  var found = function(u, ref){
                    try {
                      if (!u) return;
                      var abs = new URL(String(u), location.href).href;
                      var low = abs.toLowerCase();
                      if (low.indexOf('.m3u8')>-1 || low.indexOf('.mpd')>-1 || low.indexOf('.mp4')>-1 ||
                          low.indexOf('/manifest')>-1 || low.indexOf('/playlist')>-1 || low.indexOf('m3u8=')>-1 ||
                          low.indexOf('m3u8?')>-1 || low.indexOf('master.txt')>-1) {
                        if (window.AndroidSniffer) window.AndroidSniffer.onStreamFound(abs, ref || location.href);
                      }
                    } catch(e){}
                  };
                  try {
                    window.open = function(){ return null; };
                    if (!window.__scSnifferInstalled) {
                      window.__scSnifferInstalled = true;
                      var origFetch = window.fetch;
                      if (origFetch) {
                        window.fetch = function(input, init){
                          try {
                            var u = (typeof input === 'string') ? input : (input && input.url);
                            found(u, location.href);
                          } catch(e){}
                          return origFetch.apply(this, arguments);
                        };
                      }
                      var origOpen = XMLHttpRequest.prototype.open;
                      XMLHttpRequest.prototype.open = function(method, url){
                        try { found(url, location.href); } catch(e){}
                        return origOpen.apply(this, arguments);
                      };
                    }
                  } catch(e){}
                  var scanDoc = function(doc, win, ref, depth){
                    try {
                      if (win && win.performance && win.performance.getEntriesByType) {
                        var entries = win.performance.getEntriesByType('resource');
                        for (var i = 0; i < entries.length; i++) {
                          try { found(entries[i].name, ref); } catch(e){}
                        }
                      }
                    } catch(e){}
                    try {
                      var mediaNodes = doc.querySelectorAll('video, video source, source, audio');
                      for (var j = 0; j < mediaNodes.length; j++) {
                        try {
                          var n = mediaNodes[j];
                          var s = n.getAttribute('src') || n.getAttribute('data-src') || n.currentSrc || n.src;
                          if (s) found(s, ref);
                        } catch(e){}
                      }
                    } catch(e){}
                    try {
                      var frames = doc.querySelectorAll('iframe');
                      for (var k = 0; k < frames.length; k++) {
                        try {
                          var f = frames[k];
                          var src = f.getAttribute('src') || f.getAttribute('data-src') || f.src;
                          if (src) {
                            var abs = new URL(src, location.href).href;
                            if (window.AndroidSniffer) window.AndroidSniffer.onFrameUrl(abs);
                          }
                          if (depth < 2) {
                            var childWin = null;
                            var childDoc = null;
                            try { childWin = f.contentWindow; childDoc = f.contentDocument; } catch(e){}
                            if (!childDoc && childWin) { try { childDoc = childWin.document; } catch(e){} }
                            if (childDoc) scanDoc(childDoc, childWin, f.src || location.href, depth + 1);
                          }
                        } catch(e){}
                      }
                    } catch(e){}
                  };
                  scanDoc(document, window, location.href, 0);
                  try {
                    var nodes = document.querySelectorAll('video, .play, [class*="play"], [id*="play"], .jw-icon-display, .plyr__control--overlaid, button, [class*="server"], [class*="Server"]');
                    nodes.forEach(function(n){ try { n.click(); } catch(e){} });
                  } catch(e){}
                })();
            """.trimIndent()

            fun attachSniffer(targetUrl: String, isFrame: Boolean, pageReferer: String): WebView? {
                if (closed) return null
                if (isFrame) {
                    if (!targetUrl.startsWith("http://", true) && !targetUrl.startsWith("https://", true)) return null
                    if (isBlockedAdUrl(targetUrl)) return null
                    if (!loadedFrames.add(targetUrl)) return null
                }
                val webView = WebView(context.applicationContext)
                val cookieManager = CookieManager.getInstance()
                cookieManager.setAcceptCookie(true)
                cookieManager.setAcceptThirdPartyCookies(webView, true)

                webView.settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    databaseEnabled = true
                    mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                    userAgentString = userAgent
                    mediaPlaybackRequiresUserGesture = false
                    javaScriptCanOpenWindowsAutomatically = false
                    allowFileAccess = true
                    allowContentAccess = true
                    loadWithOverviewMode = true
                    useWideViewPort = true
                    setSupportMultipleWindows(false)
                }
                // Full phone viewport (360dp x 640dp) kept attached off-screen so React
                // players pass innerWidth / innerHeight anti-bot checks.
                val density = context.resources.displayMetrics.density
                val params = ViewGroup.LayoutParams(
                    (360f * density).toInt().coerceAtLeast(1),
                    (640f * density).toInt().coerceAtLeast(1),
                )
                webView.alpha = 0.01f
                webView.translationX = -10000f
                webView.translationY = 0f
                if (root != null) {
                    root.addView(webView, params)
                }
                webViews.add(webView)

                val jsInterface = object {
                    @JavascriptInterface
                    fun onStreamFound(url: String, ref: String) {
                        if (closed) return
                        recordStream(url, ref)
                    }

                    @JavascriptInterface
                    fun onFrameUrl(url: String) {
                        if (closed) return
                        handler.post {
                            if (!closed && webViews.size < 6) {
                                attachSniffer(url, isFrame = true, pageReferer = targetUrl)
                            }
                        }
                    }
                }
                webView.addJavascriptInterface(jsInterface, "AndroidSniffer")

                webView.webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?,
                    ): WebResourceResponse? {
                        val url = request?.url?.toString().orEmpty()
                        if (url.isBlank()) return null
                        if (isBlockedAdUrl(url)) {
                            return blockedResponse()
                        }
                        if (isStreamUrl(url)) {
                            val reqHeaders = request?.requestHeaders ?: emptyMap()
                            val ua = reqHeaders.entries.firstOrNull {
                                it.key.equals("User-Agent", ignoreCase = true)
                            }?.value ?: userAgent
                            val ref = reqHeaders.entries.firstOrNull {
                                it.key.equals("Referer", ignoreCase = true)
                            }?.value ?: defaultReferer
                            val headers = mapOf("User-Agent" to ua, "Referer" to ref)
                            val added = synchronized(lock) {
                                val isNew = captured.add(url)
                                if (isNew) capturedHeaders[url] = headers
                                isNew
                            }
                            if (added && onStream != null) {
                                val link = makeLink(url, headers)
                                handler.post { if (!closed) runCatching { onStream.invoke(link) } }
                            }
                        }
                        return null
                    }

                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?,
                    ): Boolean {
                        val target = request?.url?.toString().orEmpty()
                        val scheme = request?.url?.scheme.orEmpty().lowercase()
                        if (scheme != "http" && scheme != "https") return true
                        if (isBlockedAdUrl(target)) return true
                        return false
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        if (closed) return
                        runCatching { view?.evaluateJavascript(snifferJs(), null) }
                        val runnable = object : Runnable {
                            override fun run() {
                                if (closed) return
                                runCatching { view?.evaluateJavascript(snifferJs(), null) }
                                handler.postDelayed(this, 1000L)
                            }
                        }
                        clickRunnables.add(runnable)
                        // Re-scan Performance Resource Timing and <video>/<source> every 1.5s.
                        handler.postDelayed(runnable, 1500L)
                    }
                }
                val loadReferer = pageReferer.ifBlank { targetUrl }
                webView.loadUrl(targetUrl, mapOf("Referer" to loadReferer))
                return webView
            }

            continuation.invokeOnCancellation {
                handler.post { cleanup() }
            }

            attachSniffer(pageUrl, isFrame = false, pageReferer = defaultReferer)

            val timeoutRunnable = Runnable {
                val links = snapshot()
                cleanup()
                if (continuation.isActive) continuation.resume(links)
            }
            handler.postDelayed(timeoutRunnable, TIMEOUT_MS)
        }
    }

    companion object {
        const val TIMEOUT_MS = 14000L

        const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

        fun blockedResponse(): WebResourceResponse =
            WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))

        fun isStreamUrl(url: String): Boolean {
            val lower = url.lowercase()
            if (lower.contains(".ts") || lower.contains(".vtt")) return false
            if (lower.contains("preview") || lower.contains("thumb") || lower.contains(".jpg") ||
                lower.contains(".png") || lower.contains(".css") || lower.contains(".js")
            ) return false
            return lower.contains(".m3u8") || lower.contains(".mpd") || lower.contains(".mp4") ||
                lower.contains("/manifest") || lower.contains("/playlist") || lower.contains("master.txt") ||
                lower.contains("m3u8=") || lower.contains("m3u8?")
        }

        /** True for ad, tracker, popup and redirect domains that must be blocked. */
        fun isBlockedAdUrl(url: String): Boolean {
            val lower = url.lowercase()
            val blockedDomains = listOf(
                "doubleclick", "googlesyndication", "googleads", "googletagmanager", "google-analytics",
                "facebook.com", "fbcdn", "analytics", "tracker", "adnxs", "adservice", "adsystem",
                "advertising", "scorecardresearch", "quantserve", "outbrain", "taboola", "popads",
                "propellerads", "popcash", "adsterra", "hilltopads", "juicyads", "exoclick", "clickadu",
                "onclickads", "mgid.com", "revcontent", "bidvertiser", "zeropark", "trafficjunky",
                "pushnotifications", "onesignal", "cloudflareinsights", "histats", "statcounter",
                "yandex", "adfox", "criteo", "adroll", "sharethrough", "teads",
                "redirect", "redir.", "go.php", "out.php", "click.php", "/ads/", "/ad/",
                "popunder", "popup", "interstitial", "downloadnow", "installapp", "smartlink",
            )
            if (blockedDomains.any { lower.contains(it) }) return true
            if (lower.contains("preview") || lower.contains("thumb") || lower.contains("poster") ||
                lower.contains("sample") || lower.contains("sprite")
            ) return false
            return false
        }
    }
}
