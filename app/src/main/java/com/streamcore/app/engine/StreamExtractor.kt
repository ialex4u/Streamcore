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
 * Window-attached 1dp WebView stream sniffer.
 * It loads a TBCPL / w2w.lol watch page, auto-clicks play / server buttons and
 * intercepts .m3u8 / .mp4 / .mpd requests (network + fetch / XHR hooks) for up to
 * 7 seconds. Ad and tracker requests are blocked.
 */
class StreamExtractor(private val context: Context) {
    suspend fun extractStreams(pageUrl: String): List<StreamLink> = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { continuation ->
            val captured = LinkedHashSet<String>()
            val capturedHeaders = LinkedHashMap<String, Map<String, String>>()
            val referer = pageUrl
            val userAgent = USER_AGENT

            val activity = (context.applicationContext as? StreamCoreApp)?.currentActivity
            val root = activity?.findViewById<ViewGroup>(android.R.id.content)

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
                allowFileAccess = true
                allowContentAccess = true
                setSupportMultipleWindows(false)
            }

            if (root != null) {
                val params = ViewGroup.LayoutParams(1, 1)
                webView.alpha = 0f
                root.addView(webView, params)
            }

            val handler = Handler(Looper.getMainLooper())
            var clickRunnable: Runnable? = null

            val jsInterface = object {
                @JavascriptInterface
                fun onStreamFound(url: String, ref: String) {
                    if (url.isBlank()) return
                    if (!isStreamUrl(url)) return
                    if (isBlockedAdUrl(url)) return
                    captured.add(url)
                    capturedHeaders[url] = mapOf("User-Agent" to userAgent, "Referer" to ref.ifBlank { referer })
                }
            }
            webView.addJavascriptInterface(jsInterface, "AndroidSniffer")

            webView.webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                    val url = request?.url?.toString().orEmpty()
                    if (url.isBlank()) return null
                    // Aggressive ad / tracker / redirect blocking.
                    if (isBlockedAdUrl(url)) {
                        return blockedResponse()
                    }
                    if (isStreamUrl(url)) {
                        val reqHeaders = request?.requestHeaders ?: emptyMap()
                        val ua = reqHeaders["User-Agent"] ?: reqHeaders["user-agent"] ?: userAgent
                        val ref = reqHeaders["Referer"] ?: reqHeaders["referer"] ?: referer
                        captured.add(url)
                        capturedHeaders[url] = mapOf("User-Agent" to ua, "Referer" to ref)
                    }
                    return null
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    runCatching {
                        view?.evaluateJavascript(
                            """
                            (function(){
                              try {
                                window.open = function(){ return null; };
                                var origFetch = window.fetch;
                                window.fetch = function(input, init){
                                  try {
                                    var u = (typeof input === 'string') ? input : (input && input.url);
                                    if (u && (u.indexOf('.m3u8')>-1 || u.indexOf('.mpd')>-1 || u.indexOf('.mp4')>-1 || u.indexOf('manifest')>-1 || u.indexOf('playlist')>-1)) {
                                      if (window.AndroidSniffer) window.AndroidSniffer.onStreamFound(u, location.href);
                                    }
                                  } catch(e){}
                                  return origFetch.apply(this, arguments);
                                };
                                var origOpen = XMLHttpRequest.prototype.open;
                                XMLHttpRequest.prototype.open = function(method, url){
                                  try {
                                    if (url && (String(url).indexOf('.m3u8')>-1 || String(url).indexOf('.mpd')>-1 || String(url).indexOf('.mp4')>-1 || String(url).indexOf('manifest')>-1 || String(url).indexOf('playlist')>-1)) {
                                      if (window.AndroidSniffer) window.AndroidSniffer.onStreamFound(String(url), location.href);
                                    }
                                  } catch(e){}
                                  return origOpen.apply(this, arguments);
                                };
                              } catch(e){}
                              try {
                                var nodes = document.querySelectorAll('button, .play, [class*="play"], video, iframe, [class*="server"], [class*="Server"]');
                                nodes.forEach(function(n){ try { n.click(); } catch(e){} });
                                var iframes = document.querySelectorAll('iframe');
                                iframes.forEach(function(f){
                                  try {
                                    var src = f.getAttribute('src');
                                    if (src) { f.src = src; }
                                  } catch(e){}
                                });
                              } catch(e){}
                            })();
                            """.trimIndent(),
                            null,
                        )
                    }
                    val runnable = object : Runnable {
                        override fun run() {
                            runCatching {
                                view?.evaluateJavascript(
                                    """
                                    try {
                                        var nodes = document.querySelectorAll('button, .play, [class*="play"], video, iframe, [class*="server"], [class*="Server"]');
                                        nodes.forEach(function(n){ try { n.click(); } catch(e){} });
                                    } catch(e){}
                                    """.trimIndent(),
                                    null,
                                )
                            }
                            handler.postDelayed(this, 1200L)
                        }
                    }
                    clickRunnable = runnable
                    handler.postDelayed(runnable, 1200L)
                }
            }

            continuation.invokeOnCancellation {
                handler.post {
                    runCatching { clickRunnable?.let { handler.removeCallbacks(it) } }
                    runCatching { webView.stopLoading() }
                    runCatching { (webView.parent as? ViewGroup)?.removeView(webView) }
                    runCatching { webView.destroy() }
                }
            }

            webView.loadUrl(pageUrl)

            val timeoutRunnable = Runnable {
                val links = captured.map { url ->
                    val h = capturedHeaders[url] ?: mapOf("User-Agent" to userAgent, "Referer" to referer)
                    StreamLink(
                        source = "Server",
                        name = "Server",
                        url = url,
                        referer = h["Referer"].orEmpty().ifBlank { referer },
                        headers = h,
                        isM3u8 = url.contains(".m3u8", ignoreCase = true),
                        isDash = url.contains(".mpd", ignoreCase = true),
                    )
                }
                runCatching { clickRunnable?.let { handler.removeCallbacks(it) } }
                runCatching { webView.stopLoading() }
                runCatching { (webView.parent as? ViewGroup)?.removeView(webView) }
                runCatching { webView.destroy() }
                if (continuation.isActive) continuation.resume(links)
            }
            handler.postDelayed(timeoutRunnable, TIMEOUT_MS)
        }
    }

    companion object {
        const val TIMEOUT_MS = 7000L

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
                "yandex", "adfox", "criteo", "taboola", "adroll", "sharethrough", "teads",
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
