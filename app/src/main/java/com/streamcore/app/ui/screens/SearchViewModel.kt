package com.streamcore.app.ui.screens

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.streamcore.app.StreamCoreApp
import com.streamcore.app.data.InstalledAddonEntity
import com.streamcore.app.engine.ContentCategory
import com.streamcore.app.engine.ContentUnifier
import com.streamcore.app.engine.MediaItem
import com.streamcore.app.engine.StreamEngine
import com.streamcore.app.engine.TvType
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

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

@OptIn(FlowPreview::class)
class SearchViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as StreamCoreApp
    private val streamEngine = StreamEngine(application)

    private val queryFlow = MutableStateFlow("")
    private val filtersFlow = MutableStateFlow(Filters())

    private val searchGeneration = AtomicLong(0L)

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    // Cached scraped catalog so filter and sort taps apply instantly without a new fetch.
    private var cachedQuery: String? = null
    private var cachedItems: List<MediaItem> = emptyList()
    private var cacheStamp: Long = 0L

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

        val now = System.currentTimeMillis()
        val cacheFresh = cachedQuery == query && cachedItems.isNotEmpty() &&
            (query.isNotEmpty() || now - cacheStamp < 5 * 60 * 1000L)

        val items = if (cacheFresh) {
            cachedItems
        } else {
            _uiState.update { current ->
                if (generation != searchGeneration.get()) current else current.copy(isSearching = true, error = null)
            }
            val fetched = runCatching {
                if (query.isEmpty()) streamEngine.catalog() else streamEngine.search(query)
            }.getOrDefault(emptyList())
            if (generation != searchGeneration.get()) return
            cachedQuery = query
            cachedItems = fetched
            cacheStamp = System.currentTimeMillis()
            fetched
        }

        val filtered = applyFilters(items, filters, query)
        val sorted = sortItems(filtered, filters.sort)
        val groups = ContentUnifier.unifySearch(sorted)
        _uiState.update { current ->
            current.copy(
                results = groups.flatMap { it.items },
                groups = groups,
                isSearching = false,
                error = if (groups.isEmpty() && query.isNotEmpty()) "No results found." else null,
            )
        }
    }

    private fun applyFilters(items: List<MediaItem>, filters: Filters, query: String): List<MediaItem> {
        var result = items
        // Type
        if (filters.tvType != null) {
            result = result.filter { it.type == filters.tvType }
        } else {
            when (filters.typeLabel) {
                "Movies" -> result = result.filter { it.type == TvType.Movie }
                "TV Shows" -> result = result.filter { it.type == TvType.TvSeries }
                "Anime" -> result = result.filter { it.type == TvType.Anime }
                "Live Sports" -> result = result.filter { it.type == TvType.Live }
            }
        }
        // Genre
        if (filters.genre != "All Genre") {
            val genre = filters.genre
            result = result.filter {
                it.genre.equals(genre, ignoreCase = true) ||
                    it.genre.contains(genre, ignoreCase = true) ||
                    it.title.contains(genre, ignoreCase = true)
            }
        }
        // Platform
        if (filters.platform != "All Platform") {
            val platform = filters.platform
            result = result.filter {
                it.platform.contains(platform, ignoreCase = true) ||
                    it.site.contains(platform, ignoreCase = true) ||
                    it.title.contains(platform, ignoreCase = true)
            }
        }
        // Language
        if (filters.language != "All") {
            val language = filters.language
            result = result.filter {
                it.language.equals(language, ignoreCase = true) ||
                    it.language.contains(language, ignoreCase = true) ||
                    it.title.contains(language, ignoreCase = true)
            }
        }
        // Region
        if (filters.region != "All") {
            val region = filters.region
            result = result.filter {
                it.region.equals(region, ignoreCase = true) ||
                    it.region.contains(region, ignoreCase = true) ||
                    (region == "United States" && it.region == "US") ||
                    (region == "US" && it.region == "United States") ||
                    (region == "India" && it.region == "IN") ||
                    (region == "IN" && it.region == "India")
            }
        }
        // Released / year: strict match, never default blank years to a fixed year.
        val released = filters.released
        if (released != "All") {
            if (released == "2023 & Older") {
                result = result.filter { it.year != null && it.year <= 2023 }
            } else {
                val year = released.toIntOrNull()
                if (year != null) result = result.filter { it.year == year }
            }
        }
        // Query text guard when cached catalog is reused for an empty query.
        if (query.isNotBlank() && result.isEmpty()) {
            result = items.filter { it.title.contains(query, ignoreCase = true) }
        }
        return result
    }

    private fun sortItems(items: List<MediaItem>, sort: String): List<MediaItem> {
        return when (sort.lowercase(Locale.ROOT)) {
            "latest" -> items.sortedByDescending { it.year ?: 0 }
            "rating" -> items.sortedByDescending { it.rating ?: 0.0 }
            "most viewed", "mostviewed" -> items.sortedByDescending { (it.rating ?: 0.0) * 1000 + (it.year ?: 0) }
            else -> items
        }
    }
}
