package com.streamcore.app.ui.screens

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.streamcore.app.StreamCoreApp
import com.streamcore.app.data.InstalledAddonEntity
import com.streamcore.app.data.toAddonManifest
import com.streamcore.app.engine.ContentCategory
import com.streamcore.app.engine.ContentUnifier
import com.streamcore.app.engine.MediaItem
import com.streamcore.app.engine.TvType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.atomic.AtomicLong
import java.util.Locale

data class SearchUiState(
    val query: String = "",
    val filter: TvType? = null,
    val languageFilter: String = "All",
    val sortOption: String = "Relevance",
    val genreFilter: String = "All Genre",
    val regionFilter: String = "All",
    val releasedFilter: String = "All",
    val platformFilter: String = "All Platform",
    val typeFilterLabel: String = "All Type",
    val globalSearch: Boolean = true,
    val enabledAddons: List<InstalledAddonEntity> = emptyList(),
    val activeAddon: InstalledAddonEntity? = null,
    val results: List<MediaItem> = emptyList(),
    val groups: List<ContentCategory> = emptyList(),
    val isSearching: Boolean = false,
    val error: String? = null,
)

private data class SearchInputs(
    val query: String,
    val filter: TvType?,
    val languageFilter: String,
    val sortOption: String,
    val addons: List<InstalledAddonEntity>,
)

private val SEARCH_JSON = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
}

@OptIn(FlowPreview::class)
class SearchViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as StreamCoreApp
    private val addonDao = app.database.installedAddonDao()

    private val queryFlow = MutableStateFlow("")
    private val filterFlow = MutableStateFlow<TvType?>(null)
    private val languageFlow = MutableStateFlow("All")
    private val sortFlow = MutableStateFlow("Relevance")
    private val searchGeneration = AtomicLong(0L)

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                queryFlow.debounce(350L),
                filterFlow,
                languageFlow,
                sortFlow,
            ) { query, filter, language, sort ->
                SearchInputs(query = query, filter = filter, languageFilter = language, sortOption = sort, addons = emptyList())
            }.collectLatest { inputs ->
                runSearch(inputs)
            }
        }
    }

    fun setQuery(value: String) {
        _uiState.update { it.copy(query = value) }
        queryFlow.value = value
    }

    fun setFilter(value: TvType?) {
        _uiState.update { it.copy(filter = value) }
        filterFlow.value = value
    }

    fun setLanguageFilter(value: String) {
        _uiState.update { it.copy(languageFilter = value) }
        languageFlow.value = value
    }

    fun setSortOption(value: String) {
        _uiState.update { it.copy(sortOption = value) }
        sortFlow.value = value
    }

    fun setGenreFilter(value: String) {
        _uiState.update { it.copy(genreFilter = value) }
    }

    fun setRegionFilter(value: String) {
        _uiState.update { it.copy(regionFilter = value) }
    }

    fun setReleasedFilter(value: String) {
        _uiState.update { it.copy(releasedFilter = value) }
    }

    fun setPlatformFilter(value: String) {
        _uiState.update { it.copy(platformFilter = value) }
    }

    fun setTypeFilterLabel(value: String) {
        _uiState.update { it.copy(typeFilterLabel = value) }
    }

    private suspend fun runSearch(inputs: SearchInputs) {
        val generation = searchGeneration.incrementAndGet()
        val query = inputs.query.trim()
        val enabled = emptyList<InstalledAddonEntity>()

        _uiState.update { current ->
            current.copy(
                enabledAddons = enabled,
                activeAddon = enabled.firstOrNull(),
            )
        }

        if (query.isEmpty()) {
            loadTrending(generation)
            return
        }

        _uiState.update { current ->
            if (generation != searchGeneration.get()) current else current.copy(isSearching = true, error = null)
        }

        val items = coroutineScope {
            val movieDeferred = async(Dispatchers.IO) { fetchCinemeta("movie", query) }
            val seriesDeferred = async(Dispatchers.IO) { fetchCinemeta("series", query) }
            movieDeferred.await() + seriesDeferred.await()
        }

        if (generation != searchGeneration.get()) return

        val filtered = if (inputs.filter == null) items else items.filter { it.type == inputs.filter }
        val deduped = filtered.distinctBy { "${it.title.trim().lowercase(Locale.ROOT)}|${it.type.name}" }
        val sorted = sortItems(deduped, inputs.sortOption)
        val groups = ContentUnifier.unifySearch(sorted)

        _uiState.update { current ->
            current.copy(
                results = groups.flatMap { it.items },
                groups = groups,
                isSearching = false,
                error = if (deduped.isEmpty()) "No results found." else null,
            )
        }
    }

    private suspend fun loadTrending(generation: Long) {
        _uiState.update { current ->
            if (generation != searchGeneration.get()) current else current.copy(isSearching = true, error = null)
        }
        val items = coroutineScope {
            val movieDeferred = async(Dispatchers.IO) { fetchCinemetaTop("movie") }
            val seriesDeferred = async(Dispatchers.IO) { fetchCinemetaTop("series") }
            movieDeferred.await() + seriesDeferred.await()
        }
        if (generation != searchGeneration.get()) return
        val groups = ContentUnifier.unifySearch(sortItems(items.distinctBy { "${it.title.trim().lowercase(Locale.ROOT)}|${it.type.name}" }, _uiState.value.sortOption))
        _uiState.update { current ->
            current.copy(
                results = groups.flatMap { it.items },
                groups = groups,
                isSearching = false,
                error = null,
            )
        }
    }

    private suspend fun fetchCinemeta(type: String, query: String): List<MediaItem> {
        val encoded = URLEncoder.encode(query, Charsets.UTF_8.name()).replace("+", "%20")
        val url = "https://v3-cinemeta.strem.io/catalog/$type/top/search=$encoded.json"
        return parseCinemeta(fetchText(url), type, "stremio:com.linvo.cinemeta", type == "movie")
    }

    private suspend fun fetchCinemetaTop(type: String): List<MediaItem> {
        val url = "https://v3-cinemeta.strem.io/catalog/$type/top.json"
        return parseCinemeta(fetchText(url), type, "stremio:com.linvo.cinemeta", type == "movie")
    }


    private fun parseCinemeta(text: String?, type: String, addonId: String, isMovie: Boolean): List<MediaItem> {
        val root = parseJson(text) ?: return emptyList()
        val metas = (root["metas"] as? JsonArray) ?: return emptyList()
        return metas.mapNotNull { element ->
            val meta = element as? JsonObject ?: return@mapNotNull null
            val id = meta.str("id").ifBlank { return@mapNotNull null }
            val name = meta.str("name").ifBlank { meta.str("title") }.ifBlank { id }
            val poster = meta.str("poster").ifBlank { meta.str("background") }
            val rating = meta.str("imdbRating").toDoubleOrNull()
            val year = parseYear(meta.str("releaseInfo").ifBlank { meta.str("year") })
            val tvType = if (isMovie) TvType.Movie else TvType.TvSeries
            val urlType = if (isMovie) "movie" else "series"
            MediaItem(
                title = name,
                url = "$urlType:$id",
                posterUrl = poster,
                type = tvType,
                year = year,
                rating = rating,
                addonId = addonId,
            )
        }
    }

    private suspend fun fetchText(url: String): String? {
        return runCatching {
            withContext(Dispatchers.IO) {
                val request = Request.Builder()
                    .url(url)
                    .header("Accept", "application/json, text/plain, */*")
                    .header("User-Agent", "Mozilla/5.0")
                    .get()
                    .build()
                com.streamcore.app.engine.NetworkClient.shared.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@withContext null
                    response.body?.string()
                }
            }
        }.getOrNull()
    }

    private suspend fun fetchJson(url: String): JsonObject? = parseJson(fetchText(url))

    private fun parseJson(text: String?): JsonObject? {
        if (text.isNullOrBlank()) return null
        return runCatching { SEARCH_JSON.parseToJsonElement(text) as? JsonObject }.getOrNull()
    }

    private fun sortItems(items: List<MediaItem>, sort: String): List<MediaItem> {
        return when (sort) {
            "Latest" -> items.sortedByDescending { it.year ?: 0 }
            "Rating" -> items.sortedByDescending { it.rating ?: 0.0 }
            "Most Viewed", "Most viewed" -> items.sortedByDescending { (it.rating ?: 0.0) * 1000 + (it.year ?: 0) }
            else -> items
        }
    }

    private fun parseYear(text: String): Int? {
        val match = Regex("(19|20)\\d{2}").find(text) ?: return null
        return match.value.toIntOrNull()
    }
}

private fun JsonObject.str(key: String): String =
    (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
