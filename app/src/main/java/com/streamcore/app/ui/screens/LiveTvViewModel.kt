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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.Request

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
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }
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

    private suspend fun loadChannels() {
        _uiState.update { it.copy(isLoading = true, error = null) }
        val loaded = runCatching {
            coroutineScope {
                val deferreds = mutableListOf<kotlinx.coroutines.Deferred<List<LiveChannel>>>()
                deferreds += async(Dispatchers.IO) { fetchIptvOrg() }
                val m3uUrls = listOf(
                    "https://iptv-org.github.io/iptv/countries/in.m3u",
                    "https://iptv-org.github.io/iptv/countries/us.m3u",
                    "https://iptv-org.github.io/iptv/categories/sports.m3u",
                    "https://iptv-org.github.io/iptv/categories/news.m3u",
                    "https://iptv-org.github.io/iptv/categories/movies.m3u",
                    "https://iptv-org.github.io/iptv/categories/entertainment.m3u",
                )
                m3uUrls.forEach { url -> deferreds += async(Dispatchers.IO) { fetchM3u(url) } }
                deferreds += async(Dispatchers.IO) { fetchTbcplSources() }
                deferreds.awaitAll().flatten()
            }
        }.getOrDefault(emptyList())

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

    private suspend fun fetchIptvOrg(): List<LiveChannel> = withContext(Dispatchers.IO) {
        runCatching {
            val streamsText = fetchText("https://iptv-org.github.io/api/streams.json")
            val channelsText = fetchText("https://iptv-org.github.io/api/channels.json")
            val streams = json.parseToJsonElement(streamsText.orEmpty()) as? JsonArray ?: JsonArray(emptyList())
            val channels = json.parseToJsonElement(channelsText.orEmpty()) as? JsonArray ?: JsonArray(emptyList())
            val channelMap = channels.mapNotNull { it as? JsonObject }.associateBy { it.str("id") }
            val result = mutableListOf<LiveChannel>()
            for (stream in streams) {
                val obj = stream as? JsonObject ?: continue
                val url = obj.str("url")
                if (!url.contains(".m3u8", ignoreCase = true)) continue
                val channelId = obj.str("channel")
                val channelObj = channelMap[channelId]
                val country = channelObj?.str("country").orEmpty()
                val categories = channelObj?.get("categories") as? JsonArray
                val rawCategory = categories?.firstOrNull()?.let { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
                val name = channelObj?.str("name").orEmpty().ifBlank { obj.str("title").ifBlank { "Live channel" } }
                val category = mapCategory(rawCategory, name)
                val language = mapLanguage(country, category, name)
                if (!isAllowed(country, category)) continue
                result += LiveChannel(
                    id = channelId.ifBlank { url },
                    name = name,
                    url = url,
                    category = category,
                    language = language,
                    logo = channelObj?.str("logo").orEmpty(),
                    referer = obj.str("referrer"),
                    userAgent = obj.str("user_agent"),
                )
                if (result.size >= 400) break
            }
            result
        }.getOrDefault(emptyList())
    }

    private suspend fun fetchM3u(url: String): List<LiveChannel> = withContext(Dispatchers.IO) {
        runCatching {
            val text = fetchText(url) ?: return@runCatching emptyList()
            val lines = text.lines()
            val result = mutableListOf<LiveChannel>()
            var currentInf: String? = null
            for (line in lines) {
                val trimmed = line.trim()
                if (trimmed.startsWith("#EXTINF")) {
                    currentInf = trimmed
                    continue
                }
                if (trimmed.isBlank() || trimmed.startsWith("#")) continue
                if (!trimmed.startsWith("http")) continue
                val info = currentInf.orEmpty()
                val name = Regex("tvg-name=\"([^\"]*)\"").find(info)?.groupValues?.get(1)
                    ?: info.substringAfter(",").trim().ifBlank { "Live channel" }
                val logo = Regex("tvg-logo=\"([^\"]*)\"").find(info)?.groupValues?.get(1).orEmpty()
                val group = Regex("group-title=\"([^\"]*)\"").find(info)?.groupValues?.get(1).orEmpty()
                val referrer = Regex("http-referrer=\"([^\"]*)\"").find(info)?.groupValues?.get(1).orEmpty()
                val userAgent = Regex("http-user-agent=\"([^\"]*)\"").find(info)?.groupValues?.get(1).orEmpty()
                val category = mapCategory(group, name)
                val language = mapLanguage("", category, name)
                result += LiveChannel(
                    id = trimmed,
                    name = name,
                    url = trimmed,
                    category = category,
                    language = language,
                    logo = logo,
                    referer = referrer,
                    userAgent = userAgent,
                )
                currentInf = null
            }
            result
        }.getOrDefault(emptyList())
    }

    private suspend fun fetchTbcplSources(): List<LiveChannel> = withContext(Dispatchers.IO) {
        SecurityVault.liveTvSources().map { host ->
            LiveChannel(
                id = host,
                name = host,
                url = "https://$host",
                category = "Sports",
                language = "Sports",
                logo = "",
                referer = "",
                userAgent = "",
            )
        }
    }

    private fun isAllowed(country: String, category: String): Boolean {
        if (country !in setOf("IN", "US", "GB", "AE") && category !in setOf("Live Cricket", "Sports")) return false
        return category in setOf("All", "Live Cricket", "Sports", "News", "Movies", "Music", "Entertainment")
    }

    private fun mapCategory(raw: String, name: String): String {
        val lower = (raw + " " + name).lowercase()
        return when {
            lower.contains("cricket") -> "Live Cricket"
            lower.contains("sport") || lower.contains("football") -> "Sports"
            lower.contains("news") -> "News"
            lower.contains("movie") -> "Movies"
            lower.contains("music") -> "Music"
            lower.contains("entertainment") || lower.contains("general") -> "Entertainment"
            else -> "Entertainment"
        }
    }

    private fun mapLanguage(country: String, category: String, name: String): String {
        val lower = name.lowercase()
        return when {
            category == "Live Cricket" || category == "Sports" -> "Sports"
            lower.contains("tamil") -> "Tamil"
            lower.contains("telugu") -> "Telugu"
            lower.contains("hindi") || lower.contains("bollywood") -> "Hindi"
            country == "IN" -> "Hindi"
            country == "US" -> "English"
            country == "GB" -> "English"
            country == "AE" -> "Regional"
            else -> "Regional"
        }
    }

    private fun applyFilters() {
        val state = _uiState.value
        val filtered = state.channels.filter { channel ->
            val categoryOk = state.selectedCategory == "All" || channel.category == state.selectedCategory
            val languageOk = state.selectedLanguage == "All" || channel.language == state.selectedLanguage
            val queryOk = state.query.isBlank() || channel.name.contains(state.query, ignoreCase = true)
            categoryOk && languageOk && queryOk
        }
        _uiState.update { it.copy(filtered = filtered) }
    }

    private suspend fun fetchText(url: String): String? {
        return withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder().url(url).header("Accept", "*/*").header("User-Agent", "Mozilla/5.0").get().build()
                NetworkClient.shared.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) null else response.body?.string()
                }
            }.getOrNull()
        }
    }
}

private fun JsonObject.str(key: String): String =
    (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
