package com.streamcore.app.ui.screens

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.streamcore.app.engine.NetworkClient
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
                val streamsDeferred = async(Dispatchers.IO) { fetchJsonArray("https://iptv-org.github.io/api/streams.json") }
                val channelsDeferred = async(Dispatchers.IO) { fetchJsonArray("https://iptv-org.github.io/api/channels.json") }
                val streams = streamsDeferred.await()
                val channels = channelsDeferred.await()
                val channelMap = channels.associateBy { (it as? JsonObject)?.str("id").orEmpty() }
                val result = mutableListOf<LiveChannel>()
                for (stream in streams) {
                    val obj = stream as? JsonObject ?: continue
                    val url = obj.str("url")
                    if (!url.contains(".m3u8", ignoreCase = true)) continue
                    val channelId = obj.str("channel")
                    val channelObj = channelMap[channelId] as? JsonObject
                    val country = channelObj?.str("country").orEmpty()
                    val categories = channelObj?.get("categories") as? JsonArray
                    val category = categories?.firstOrNull()?.let { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
                    val name = channelObj?.str("name").orEmpty().ifBlank { obj.str("title").ifBlank { "Live channel" } }
                    val normalizedCategory = mapCategory(category, name)
                    val normalizedLanguage = mapLanguage(country, normalizedCategory)
                    if (!isAllowed(country, normalizedCategory)) continue
                    result += LiveChannel(
                        id = channelId.ifBlank { url },
                        name = name,
                        url = url,
                        category = normalizedCategory,
                        language = normalizedLanguage,
                        logo = channelObj?.str("logo").orEmpty(),
                        referer = obj.str("referrer"),
                        userAgent = obj.str("user_agent"),
                    )
                    if (result.size >= 200) break
                }
                result
            }
        }.getOrDefault(emptyList())

        val finalChannels = if (loaded.isNotEmpty()) loaded else fallbackChannels()
        _uiState.update {
            it.copy(
                channels = finalChannels,
                isLoading = false,
                error = if (loaded.isEmpty()) "Using fallback channels." else null,
            )
        }
        applyFilters()
    }

    private fun isAllowed(country: String, category: String): Boolean {
        if (country !in setOf("IN", "US") && category !in setOf("Live Cricket", "Sports")) return false
        return category in setOf("All", "Live Cricket", "Sports", "News", "Movies", "Music", "Entertainment")
    }

    private fun mapCategory(raw: String, name: String): String {
        val lower = (raw + " " + name).lowercase()
        return when {
            lower.contains("cricket") -> "Live Cricket"
            lower.contains("sport") -> "Sports"
            lower.contains("news") -> "News"
            lower.contains("movie") -> "Movies"
            lower.contains("music") -> "Music"
            lower.contains("entertainment") || lower.contains("general") -> "Entertainment"
            else -> "Entertainment"
        }
    }

    private fun mapLanguage(country: String, category: String): String {
        return when {
            category == "Live Cricket" || category == "Sports" -> "Sports"
            country == "IN" -> "Hindi"
            country == "US" -> "English"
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

    private suspend fun fetchJsonArray(url: String): List<Any> {
        return withContext(Dispatchers.IO) {
            val request = Request.Builder().url(url).header("Accept", "application/json").get().build()
            NetworkClient.shared.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext emptyList()
                val text = response.body?.string().orEmpty()
                runCatching { json.parseToJsonElement(text) as? JsonArray }.getOrNull()?.toList().orEmpty()
            }
        }
    }

    private fun fallbackChannels(): List<LiveChannel> {
        return listOf(
            LiveChannel("fallback1", "Public Test Stream 1", "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8", "Entertainment", "English"),
            LiveChannel("fallback2", "Public Test Stream 2", "https://demo.unified-streaming.com/k8s/features/stable/video/tears-of-steel/tears-of-steel.ism/.m3u8", "Movies", "English"),
        )
    }
}

private fun JsonObject.str(key: String): String =
    (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
