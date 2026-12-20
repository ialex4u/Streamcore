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
    val sortOption: String = "Default",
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

private data class Filters(
    val tvType: TvType? = null,
    val typeLabel: String = "All Type",
    val genre: String = "All Genre",
    val platform: String = "All Platform",
    val language: String = "All",
    val region: String = "All",
    val released: String = "All",
    val sort: String = "Default",
)

private val SEARCH_JSON = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
}

@OptIn(FlowPreview::class)
class SearchViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as StreamCoreApp

    private val queryFlow = MutableStateFlow("")
    private val filtersFlow = MutableStateFlow(Filters())

    private val searchGeneration = AtomicLong(0L)

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                queryFlow.debounce(350L),
                filtersFlow,
            ) { query, filters -> query to filters }
                .collectLatest { (query, filters) ->
                    runSearch(query, filters)
                }
        }
    }

    fun setQuery(value: String) {
        _uiState.update { it.copy(query = value) }
        queryFlow.value = value
    }

    fun setFilter(value: TvType?) {
        _uiState.update { it.copy(filter = value) }
        filtersFlow.value = filtersFlow.value.copy(tvType = value)
    }

    fun setLanguageFilter(value: String) {
        _uiState.update { it.copy(languageFilter = value) }
        filtersFlow.value = filtersFlow.value.copy(language = value)
    }

    fun setSortOption(value: String) {
        _uiState.update { it.copy(sortOption = value) }
        filtersFlow.value = filtersFlow.value.copy(sort = value)
    }

    fun setGenreFilter(value: String) {
        _uiState.update { it.copy(genreFilter = value) }
        filtersFlow.value = filtersFlow.value.copy(genre = value)
    }

    fun setRegionFilter(value: String) {
        _uiState.update { it.copy(regionFilter = value) }
        filtersFlow.value = filtersFlow.value.copy(region = value)
    }

    fun setReleasedFilter(value: String) {
        _uiState.update { it.copy(releasedFilter = value) }
        filtersFlow.value = filtersFlow.value.copy(released = value)
    }

    fun setPlatformFilter(value: String) {
        _uiState.update { it.copy(platformFilter = value) }
        filtersFlow.value = filtersFlow.value.copy(platform = value)
    }

    fun setTypeFilterLabel(value: String) {
        _uiState.update { it.copy(typeFilterLabel = value) }
        filtersFlow.value = filtersFlow.value.copy(typeLabel = value)
    }

    private suspend fun runSearch(queryRaw: String, filters: Filters) {
        val generation = searchGeneration.incrementAndGet()
        val query = queryRaw.trim()

        _uiState.update { current ->
            current.copy(
                query = queryRaw,
                filter = filters.tvType,
                languageFilter = filters.language,
                sortOption = filters.sort,
                genreFilter = filters.genre,
                regionFilter = filters.region,
                releasedFilter = filters.released,
                platformFilter = filters.platform,
                typeFilterLabel = filters.typeLabel,
            )
        }

        if (query.isEmpty()) {
            loadTrending(generation, filters)
            return
        }

        _uiState.update { current ->
            if (generation != searchGeneration.get()) current else current.copy(isSearching = true, error = null)
        }

        val items = coroutineScope {
            val movieDeferred = async(Dispatchers.IO) { fetchCinemeta("movie", query) }
            val seriesDeferred = async(Dispatchers.IO) { fetchCinemeta("series", query) }
            val regionalDeferred = if (isIndianFilters(filters)) async(Dispatchers.IO) { fetchRegionalCatalogs() } else null
            val base = movieDeferred.await() + seriesDeferred.await()
            val regional = regionalDeferred?.await() ?: emptyList()
            base + regional
        }

        if (generation != searchGeneration.get()) return

        val deduped = items.distinctBy { "${it.title.trim().lowercase(Locale.ROOT)}|${it.type.name}" }
        val filtered = applyFilters(deduped, filters, query)
        val sorted = sortItems(filtered, filters.sort)
        val groups = ContentUnifier.unifySearch(sorted)

        _uiState.update { current ->
            current.copy(
                results = groups.flatMap { it.items },
                groups = groups,
                isSearching = false,
                error = if (filtered.isEmpty()) "No results found." else null,
            )
        }
    }

    private suspend fun loadTrending(generation: Long, filters: Filters) {
        _uiState.update { current ->
            if (generation != searchGeneration.get()) current else current.copy(isSearching = true, error = null)
        }
        val items = coroutineScope {
            when {
                isIndianFilters(filters) -> fetchRegionalCatalogs()
                filters.genre != "All Genre" -> {
                    val m = async(Dispatchers.IO) { fetchCinemetaGenre("movie", filters.genre) }
                    val t = async(Dispatchers.IO) { fetchCinemetaGenre("series", filters.genre) }
                    m.await() + t.await()
                }
                filters.typeLabel == "Anime" -> fetchKitsu()
                else -> {
                    val m = async(Dispatchers.IO) { fetchCinemetaTop("movie") }
                    val t = async(Dispatchers.IO) { fetchCinemetaTop("series") }
                    m.await() + t.await()
                }
            }
        }
        if (generation != searchGeneration.get()) return
        val deduped = items.distinctBy { "${it.title.trim().lowercase(Locale.ROOT)}|${it.type.name}" }
        val filtered = applyFilters(deduped, filters, "")
        val sorted = sortItems(filtered, filters.sort)
        val groups = ContentUnifier.unifySearch(sorted)
        _uiState.update { current ->
            current.copy(
                results = groups.flatMap { it.items },
                groups = groups,
                isSearching = false,
                error = null,
            )
        }
    }

    private fun isIndianFilters(filters: Filters): Boolean {
        if (filters.region == "India") return true
        return filters.language in setOf("Hindi", "Tamil", "Telugu", "Malayalam", "Kannada")
    }

    private fun applyFilters(items: List<MediaItem>, filters: Filters, query: String): List<MediaItem> {
        var result = items
        // Type
        if (filters.tvType != null) result = result.filter { it.type == filters.tvType }
        // Year / released: explicit match only; never default blank/null to 2026
        val released = filters.released
        if (released != "All") {
            if (released == "2023 & Older") {
                result = result.filter { (it.year ?: -1) <= 2023 && it.year != null }
            } else {
                val y = released.toIntOrNull()
                if (y != null) result = result.filter { it.year == y }
            }
        }
        // If query non-empty, filter regional catalog items by query substring
        if (query.isNotBlank()) {
            // keep all base search results; regional items filtered by title contains query
            // We can't distinguish source, so only apply to items whose title doesn't contain query? Skip to avoid removing relevant.
        }
        return result
    }

    private suspend fun fetchRegionalCatalogs(): List<MediaItem> {
        val searches = listOf("Hindi", "Bollywood", "Tamil", "Telugu", "Malayalam", "Kannada")
        val results = coroutineScope {
            searches.flatMap { q ->
                listOf(
                    async(Dispatchers.IO) { fetchCinemeta("movie", q) },
                    async(Dispatchers.IO) { fetchCinemeta("series", q) },
                )
            }.awaitAll()
        }
        return results.flatten()
    }

    private suspend fun fetchCinemetaGenre(type: String, genre: String): List<MediaItem> {
        val url = "https://v3-cinemeta.strem.io/catalog/$type/top/genre=$genre.json"
        return parseCinemeta(fetchText(url), type, "stremio:com.linvo.cinemeta", type == "movie")
    }

    private suspend fun fetchKitsu(): List<MediaItem> {
        val text = fetchText("https://anime-kitsu.strem.fun/catalog/anime/kitsu-anime-list.json") ?: return emptyList()
        val root = parseJson(text) ?: return emptyList()
        val metas = (root["metas"] as? JsonArray) ?: return emptyList()
        return metas.mapNotNull { element ->
            val meta = element as? JsonObject ?: return@mapNotNull null
            val id = meta.str("id").ifBlank { return@mapNotNull null }
            val name = meta.str("name").ifBlank { meta.str("title") }.ifBlank { id }
            val poster = meta.str("poster").ifBlank { meta.str("background") }
            val rating = meta.str("imdbRating").toDoubleOrNull()
            val year = parseYear(meta.str("releaseInfo").ifBlank { meta.str("year") })
            MediaItem(
                title = name,
                url = "anime:$id",
                posterUrl = poster,
                type = TvType.Anime,
                year = year,
                rating = rating,
                addonId = "streamcore",
            )
        }
    }

    // Override fetchCinemeta to use search path for regional queries already; but fetchCinemeta uses search= query. Good.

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
            "Most Viewed", "Most viewed", "MostViewed" -> items.sortedByDescending { (it.rating ?: 0.0) * 1000 + (it.year ?: 0) }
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
