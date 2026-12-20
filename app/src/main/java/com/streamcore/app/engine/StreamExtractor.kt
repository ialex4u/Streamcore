package com.streamcore.app.engine

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.LinkedHashSet
import kotlin.coroutines.resume

class StreamExtractor(private val context: Context) {
    suspend fun extractStreams(pageUrl: String): List<StreamLink> = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { continuation ->
            val captured = LinkedHashSet<String>()
            val referer = pageUrl
            val userAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
            val webView = WebView(context.applicationContext)
            webView.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                userAgentString = userAgent
                mediaPlaybackRequiresUserGesture = false
            }
            webView.webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                    val url = request?.url?.toString().orEmpty()
                    if (isStreamUrl(url) && !isAdOrTracker(url)) {
                        captured.add(url)
                    }
                    return null
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    Handler(Looper.getMainLooper()).postDelayed({
                        runCatching {
                            view?.evaluateJavascript(
                                "try { document.querySelector('video, .play-btn, #play, .jw-icon-display, iframe')?.click(); } catch(e){}",
                                null,
                            )
                        }
                    }, 1500L)
                }
            }
            continuation.invokeOnCancellation {
                Handler(Looper.getMainLooper()).post { runCatching { webView.stopLoading(); webView.destroy() } }
            }
            webView.loadUrl(pageUrl)
            Handler(Looper.getMainLooper()).postDelayed({
                val links = captured.map { url ->
                    StreamLink(
                        source = "Server",
                        name = "Server",
                        url = url,
                        referer = referer,
                        headers = mapOf("User-Agent" to userAgent, "Referer" to referer),
                        isM3u8 = url.contains(".m3u8", ignoreCase = true),
                        isDash = url.contains(".mpd", ignoreCase = true),
                    )
                }
                runCatching { webView.stopLoading(); webView.destroy() }
                if (continuation.isActive) continuation.resume(links)
            }, 12000L)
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
        return false
    }
}