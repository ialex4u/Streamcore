package com.streamcore.app.ui.screens

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.streamcore.app.engine.NetworkClient
import com.streamcore.app.engine.SecurityVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import java.util.Collections
import java.util.Locale

data class LiveChannel(
    val id: String,
    val name: String,
    val url: String,
    val category: String,
    val language: String,
    val logo: String = "",
    val referer: String = "",
    val userAgent: String = "",
)

data class LiveTvUiState(
    val channels: List<LiveChannel> = emptyList(),
    val filtered: List<LiveChannel> = emptyList(),
    val selectedCategory: String = "All",
    val selectedLanguage: String = "All",
    val query: String = "",
    val isLoading: Boolean = true,
    val error: String? = null,
    val selectedChannel: LiveChannel? = null,
)

class LiveTvViewModel(application: Application) : AndroidViewModel(application) {
    private val _uiState = MutableStateFlow(LiveTvUiState())
    val uiState: StateFlow<LiveTvUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch { loadChannels() }
    }

    fun setCategory(value: String) {
        _uiState.update { it.copy(selectedCategory = value) }
        applyFilters()
    }

    fun setLanguage(value: String) {
        _uiState.update { it.copy(selectedLanguage = value) }
        applyFilters()
    }

    fun setQuery(value: String) {
        _uiState.update { it.copy(query = value) }
        applyFilters()
    }

    fun selectChannel(channel: LiveChannel) {
        _uiState.update { it.copy(selectedChannel = channel) }
    }

    fun refresh() {
        viewModelScope.launch { loadChannels() }
    }

    private suspend fun loadChannels() {
        _uiState.update { it.copy(isLoading = true, error = null) }
        val loaded = runCatching { fetchTbcplSources() }.getOrDefault(emptyList())
        val deduped = loaded.distinctBy { it.url }
        _uiState.update {
            it.copy(
                channels = deduped,
                isLoading = false,
                error = if (deduped.isEmpty()) "Live TV temporarily unavailable." else null,
            )
        }
        applyFilters()
    }

    /**
     * Populate channels only from the TBCPL / w2w.lol Live TV & Sports site pool.
     * Direct .m3u8 links play in Media3. Channel / watch pages are rendered in the
     * ad-blocked WebView player or resolved through the stream sniffer.
     */
    private suspend fun fetchTbcplSources(): List<LiveChannel> = withContext(Dispatchers.IO) {
        val hosts = SecurityVault.liveTvSources()
        val result = Collections.synchronizedList(mutableListOf<LiveChannel>())
        coroutineScope {
            hosts.map { host ->
                async(Dispatchers.IO) {
                    val found = mutableListOf<LiveChannel>()
                    val html = fetchHtml("https://$host/")
                    if (!html.isNullOrBlank()) {
                        val m3u8Regex = Regex("""https?://[^\s"'<>]+\.m3u8(\?[^\s"'<>]*)?""", RegexOption.IGNORE_CASE)
                        m3u8Regex.findAll(html).forEach { match ->
                            val streamUrl = match.value
                            found += LiveChannel(
                                id = streamUrl,
                                name = channelName(host, streamUrl),
                                url = streamUrl,
                                category = mapCategory(host, streamUrl),
                                language = languageFor(host),
                                referer = "https://$host/",
                            )
                        }
                        val anchorRegex = Regex(
                            """<a\b[^>]*href\s*=\s*["']([^"']+)["'][^>]*>(.*?)</a>""",
                            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
                        )
                        val seen = mutableSetOf<String>()
                        for (match in anchorRegex.findAll(html)) {
                            val raw = match.groupValues[1].trim()
                            val text = cleanText(match.groupValues[2])
                            if (raw.isBlank() || raw.startsWith("#") || raw.startsWith("javascript", true)) continue
                            val abs = when {
                                raw.startsWith("http://", true) || raw.startsWith("https://", true) -> raw
                                raw.startsWith("//") -> "https:$raw"
                                raw.startsWith("/") -> "https://$host$raw"
                                else -> continue
                            }
                            val lower = (abs + " " + text).lowercase(Locale.ROOT)
                            val looksLive = lower.contains("live") || lower.contains("stream") ||
                                lower.contains("watch") || lower.contains("channel") || lower.contains("match") ||
                                lower.contains("sport") || lower.contains("tv") || lower.contains("/c/") ||
                                lower.contains("cricket") || lower.contains("football")
                            if (!looksLive) continue
                            if (lower.contains("login") || lower.contains("register") || lower.contains("privacy") ||
                                lower.contains("contact") || lower.contains("dmca") || lower.contains("about")
                            ) continue
                            if (!seen.add(abs)) continue
                            found += LiveChannel(
                                id = abs,
                                name = text.ifBlank { channelName(host, abs) },
                                url = abs,
                                category = mapCategory(host + " " + text, abs),
                                language = languageFor(host),
                                referer = "https://$host/",
                            )
                            if (found.size >= 40) break
                        }
                    }
                    if (found.isEmpty()) {
                        found += LiveChannel(
                            id = host,
                            name = channelName(host, host),
                            url = "https://$host/",
                            category = mapCategory(host, host),
                            language = languageFor(host),
                            referer = "https://$host/",
                        )
                    }
                    result.addAll(found)
                }
            }.awaitAll()
        }
        result.toList()
    }

    private fun channelName(host: String, url: String): String {
        val raw = host.ifBlank { url }
        val base = raw.removePrefix("www.").substringBefore('.')
        return base.replace('-', ' ').replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
    }

    private fun cleanText(raw: String): String =
        raw.replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim().take(80)

    private fun mapCategory(raw: String, name: String): String {
        val lower = (raw + " " + name).lowercase(Locale.ROOT)
        return when {
            lower.contains("cricket") -> "Live Cricket"
            lower.contains("sport") || lower.contains("football") || lower.contains("soccer") ||
                lower.contains("streameast") || lower.contains("sportsurge") || lower.contains("sportsbite") ||
                lower.contains("ppv") || lower.contains("goalzen") || lower.contains("fifstream") ||
                lower.contains("sportplus") || lower.contains("streamed") || lower.contains("dlstreams") ||
                lower.contains("streamking") || lower.contains("famelack") || lower.contains("ntv") ||
                lower.contains("stmify") || lower.contains("streamingunity") -> "Sports"
            lower.contains("news") -> "News"
            lower.contains("movie") || lower.contains("cinema") || lower.contains("film") -> "Movies"
            lower.contains("music") -> "Music"
            else -> "Entertainment"
        }
    }

    private fun languageFor(host: String): String {
        val lower = host.lowercase(Locale.ROOT)
        return when {
            lower.contains("tarang") -> "Telugu"
            lower.contains("thetvapp") || lower.contains("freetvgarden") || lower.contains("streameast") ||
                lower.contains("sportsurge") -> "English"
            lower.contains("publiciptv") || lower.contains("ondemand") -> "English"
            else -> "Sports"
        }
    }

    private fun applyFilters() {
        val state = _uiState.value
        val filtered = state.channels.filter { channel ->
            val categoryOk = state.selectedCategory == "All" ||
                state.selectedCategory == "History" ||
                state.selectedCategory == "Favorite" ||
                channel.category == state.selectedCategory
            val languageOk = state.selectedLanguage == "All" || channel.language == state.selectedLanguage
            val queryOk = state.query.isBlank() || channel.name.contains(state.query, ignoreCase = true)
            categoryOk && languageOk && queryOk
        }
        _uiState.update { it.copy(filtered = filtered) }
    }

    private suspend fun fetchHtml(url: String): String? = withContext(Dispatchers.IO) {
        withTimeoutOrNull(10000L) {
            runCatching {
                val request = Request.Builder()
                    .url(url)
                    .header("Accept", "text/html,application/xhtml+xml,*/*;q=0.8")
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36")
                    .get()
                    .build()
                NetworkClient.shared.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) null else response.body?.string()
                }
            }.getOrNull()
        }
    }
}
