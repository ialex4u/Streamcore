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
            val webView = WebView(context.applicationContext)
            webView.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                userAgentString = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
            }
            webView.webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                    val url = request?.url?.toString().orEmpty()
                    if (url.contains(".m3u8", ignoreCase = true) || url.contains(".mp4", ignoreCase = true)) {
                        captured.add(url)
                    }
                    return null
                }
            }
            continuation.invokeOnCancellation {
                Handler(Looper.getMainLooper()).post { webView.destroy() }
            }
            webView.loadUrl(pageUrl)
            Handler(Looper.getMainLooper()).postDelayed({
                val links = captured.map { url ->
                    StreamLink(
                        source = "Server",
                        name = "Server",
                        url = url,
                        referer = pageUrl,
                        isM3u8 = url.contains(".m3u8", ignoreCase = true),
                    )
                }
                webView.stopLoading()
                webView.destroy()
                if (continuation.isActive) continuation.resume(links)
            }, 6000L)
        }
    }
}