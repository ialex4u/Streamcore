package com.streamcore.app.engine

import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.dnsoverhttps.DnsOverHttps
import java.io.IOException
import java.net.InetAddress
import java.util.concurrent.TimeUnit

/**
 * Shared OkHttpClient with built-in Cloudflare DNS-over-HTTPS.
 * The DoH host is reached through the bootstrap IPs 1.1.1.1 and 1.0.0.1, so catalog and
 * stream host names do not rely on the device's ISP DNS. If a DoH lookup fails, the
 * client falls back to the system resolver.
 */
object NetworkClient {
    private const val CONNECT_TIMEOUT_SECONDS = 10L
    private const val READ_TIMEOUT_SECONDS = 20L
    private const val CALL_TIMEOUT_SECONDS = 30L

    val shared: OkHttpClient by lazy { build() }

    private fun build(): OkHttpClient {
        val bootstrapClient = OkHttpClient.Builder()
            .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .callTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()

        val dohDns = runCatching {
            DnsOverHttps.Builder()
                .client(bootstrapClient)
                .url(SecurityVault.dnsOverHttpsUrl().toHttpUrl())
                .bootstrapDnsHosts(
                    InetAddress.getByAddress(byteArrayOf(1, 1, 1, 1)),
                    InetAddress.getByAddress(byteArrayOf(1, 0, 0, 1)),
                )
                .build()
        }.getOrNull()

        val dns = if (dohDns != null) FallbackDns(dohDns, Dns.SYSTEM) else Dns.SYSTEM
        return OkHttpClient.Builder()
            .dns(dns)
            .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .callTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()
    }

    private class FallbackDns(
        private val primary: Dns,
        private val fallback: Dns,
    ) : Dns {
        override fun lookup(hostname: String): List<InetAddress> =
            try {
                primary.lookup(hostname).ifEmpty { fallback.lookup(hostname) }
            } catch (error: IOException) {
                fallback.lookup(hostname)
            }
    }
}
