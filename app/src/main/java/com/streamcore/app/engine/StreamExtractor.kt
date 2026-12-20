package com.streamcore.app.engine

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.streamcore.app.StreamCoreApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.LinkedHashMap
import java.util.LinkedHashSet
import kotlin.coroutines.resume

class StreamExtractor(private val context: Context) {
    suspend fun extractStreams(pageUrl: String): List<StreamLink> = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { continuation ->
            val captured = LinkedHashSet<String>()
            val capturedHeaders = LinkedHashMap<String, Map<String, String>>()
            val referer = pageUrl
            val userAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

            val activity = (context.applicationContext as? StreamCoreApp)?.currentActivity
            val root = activity?.findViewById<ViewGroup>(android.R.id.content)

            val webView = WebView(context.applicationContext)
            webView.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                userAgentString = userAgent
                mediaPlaybackRequiresUserGesture = false
            }
            if (root != null) {
                val params = ViewGroup.LayoutParams(1, 1)
                webView.alpha = 0f
                root.addView(webView, params)
            }

            val handler = Handler(Looper.getMainLooper())
            var clickRunnable: Runnable? = null

            webView.webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                    val url = request?.url?.toString().orEmpty()
                    if (url.isNotBlank() && isStreamUrl(url) && !isAdOrTracker(url)) {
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
                    val runnable = object : Runnable {
                        override fun run() {
                            runCatching {
                                view?.evaluateJavascript(
                                    """
                                    try {
                                        var nodes = document.querySelectorAll('button, .play, [class*="play"], video, iframe');
                                        nodes.forEach(function(n){ try { n.click(); } catch(e){} });
                                    } catch(e){}
                                    """.trimIndent(),
                                    null,
                                )
                            }
                            handler.postDelayed(this, 1500L)
                        }
                    }
                    clickRunnable = runnable
                    handler.postDelayed(runnable, 1500L)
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
            handler.postDelayed(timeoutRunnable, 8000L)
        }
    }

    private fun isStreamUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains(".m3u8") || lower.contains(".mpd") || lower.contains(".mp4")
    }

    private fun isAdOrTracker(url: String): Boolean {
        val lower = url.lowercase()
        val blockedDomains = listOf(
            "doubleclick", "googlesyndication", "googleads", "facebook", "analytics",
            "tracker", "adnxs", "adservice", "adsystem", "advertising", "scorecardresearch",
            "quantserve", "outbrain", "taboola", "popads", "propellerads",
        )
        if (blockedDomains.any { lower.contains(it) }) return true
        if (lower.contains("preview") || lower.contains("thumb") || lower.contains("poster") ||
            lower.contains("sample") || lower.contains("sprite") || lower.contains("segment")
        ) return true
        // filter tiny clips: heuristic by filename containing small dimensions
        return false
    }
}
