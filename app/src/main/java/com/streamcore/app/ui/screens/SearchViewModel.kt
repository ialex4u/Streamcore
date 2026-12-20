package com.streamcore.app.ui.screens

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.streamcore.app.StreamCoreApp
import com.streamcore.app.data.InstalledAddonEntity
import com.streamcore.app.engine.ContentCategory
import com.streamcore.app.engine.ContentUnifier
import com.streamcore.app.engine.FuzzyMatcher
import com.streamcore.app.engine.MediaItem
import com.streamcore.app.engine.StreamCatalogCache
import com.streamcore.app.engine.StreamEngine
import com.streamcore.app.engine.TvType
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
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

private data class TypeFilters(
    val type: TvType?,
    val typeLabel: String,
    val genre: String,
    val platform: String,
)

private data class OtherFilters(
    val language: String,
    val region: String,
    val released: String,
    val sort: String,
)

@OptIn(FlowPreview::class)
class SearchViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as StreamCoreApp
    private val streamEngine = StreamEngine(application)

    // Raw scraped/search results, separate from the reactive filtered + sorted output.
    private val rawItems = MutableStateFlow<List<MediaItem>>(emptyList())

    private val searchQuery = MutableStateFlow("")
    private val selectedType = MutableStateFlow<TvType?>(null)
    private val typeFilterLabel = MutableStateFlow("All Type")
    private val selectedGenre = MutableStateFlow("All Genre")
    private val selectedPlatform = MutableStateFlow("All Platform")
    private val selectedLanguage = MutableStateFlow("All")
    private val selectedRegion = MutableStateFlow("All")
    private val selectedYear = MutableStateFlow("All")
    private val selectedSort = MutableStateFlow("Default")

    private val searchGeneration = AtomicLong(0L)

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private val typeFiltersFlow = combine(
        selectedType,
        typeFilterLabel,
        selectedGenre,
        selectedPlatform,
    ) { type, label, genre, platform ->
        TypeFilters(type, label, genre, platform)
    }

    private val otherFiltersFlow = combine(
        selectedLanguage,
        selectedRegion,
        selectedYear,
        selectedSort,
    ) { language, region, released, sort ->
        OtherFilters(language, region, released, sort)
    }

    /**
     * Single reactive pipeline: any change to rawItems, the query, or any filter / sort pill
     * immediately runs the pure filter + sort transform.
     */
    val filteredAndSortedItems: StateFlow<List<MediaItem>> = combine(
        rawItems,
        searchQuery,
        typeFiltersFlow,
        otherFiltersFlow,
    ) { items, query, typeFilters, otherFilters ->
        sortItems(applyFilters(items, query, typeFilters, otherFilters), otherFilters.sort)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init {
        // Fetch catalog or search results when the query settles.
        viewModelScope.launch {
            searchQuery
                .map { it.trim() }
                .distinctUntilChanged()
                .debounce(350L)
                .collectLatest { query -> fetchForQuery(query) }
        }
        // Keep UI results/groups in sync with the filtered + sorted pipeline.
        viewModelScope.launch {
            filteredAndSortedItems.collect { items ->
                val groups = ContentUnifier.unifySearch(items)
                _uiState.update { current ->
                    current.copy(results = items, groups = groups)
                }
            }
        }
    }

    fun setQuery(value: String) {
        _uiState.update { it.copy(query = value) }
        searchQuery.value = value
    }

    fun setFilter(value: TvType?) {
        _uiState.update { it.copy(filter = value) }
        selectedType.value = value
    }

    fun setLanguageFilter(value: String) {
        _uiState.update { it.copy(languageFilter = value) }
        selectedLanguage.value = value
    }

    fun setSortOption(value: String) {
        _uiState.update { it.copy(sortOption = value) }
        selectedSort.value = value
    }

    fun setGenreFilter(value: String) {
        _uiState.update { it.copy(genreFilter = value) }
        selectedGenre.value = value
    }

    fun setRegionFilter(value: String) {
        _uiState.update { it.copy(regionFilter = value) }
        selectedRegion.value = value
    }

    fun setReleasedFilter(value: String) {
        _uiState.update { it.copy(releasedFilter = value) }
        selectedYear.value = value
    }

    fun setPlatformFilter(value: String) {
        _uiState.update { it.copy(platformFilter = value) }
        selectedPlatform.value = value
    }

    fun setTypeFilterLabel(value: String) {
        _uiState.update { it.copy(typeFilterLabel = value) }
        typeFilterLabel.value = value
    }

    private suspend fun fetchForQuery(query: String) {
        val generation = searchGeneration.incrementAndGet()

        if (query.isEmpty()) {
            val cached = StreamCatalogCache.catalog()
            val now = System.currentTimeMillis()
            if (cached.isNotEmpty() && now - StreamCatalogCache.catalogTime() < 5 * 60 * 1000L) {
                rawItems.value = cached
                _uiState.update { it.copy(isSearching = false, error = null) }
                return
            }
        }

        _uiState.update { it.copy(isSearching = true, error = null) }
        val fetched = runCatching {
            if (query.isEmpty()) streamEngine.catalog() else streamEngine.search(query)
        }.getOrDefault(emptyList())
        if (generation != searchGeneration.get()) return

        rawItems.value = fetched
        _uiState.update {
            it.copy(
                isSearching = false,
                error = if (fetched.isEmpty() && query.isNotEmpty()) "No results found." else null,
            )
        }
    }

    private fun applyFilters(
        items: List<MediaItem>,
        query: String,
        typeFilters: TypeFilters,
        other: OtherFilters,
    ): List<MediaItem> {
        var result = items

        // Type
        when {
            typeFilters.type != null -> result = result.filter { it.type == typeFilters.type }
            typeFilters.typeLabel == "Movies" -> result = result.filter { it.type == TvType.Movie }
            typeFilters.typeLabel == "TV Shows" -> result = result.filter { it.type == TvType.TvSeries }
            typeFilters.typeLabel == "Anime" -> result = result.filter { it.type == TvType.Anime }
        }

        // Genre
        if (typeFilters.genre != "All Genre") {
            val genre = typeFilters.genre
            result = result.filter { item ->
                item.genre.contains(genre, ignoreCase = true) ||
                    item.title.contains(genre, ignoreCase = true) ||
                    item.tags.contains(genre, ignoreCase = true)
            }
        }

        // Platform
        if (typeFilters.platform != "All Platform") {
            val platform = typeFilters.platform
            result = result.filter { item ->
                item.platform.contains(platform, ignoreCase = true) ||
                    item.site.contains(platform, ignoreCase = true) ||
                    item.title.contains(platform, ignoreCase = true) ||
                    item.tags.contains(platform, ignoreCase = true)
            }
        }

        // Language: metadata plus title tags such as "Hindi" / "Dual Audio".
        if (other.language != "All") {
            val language = other.language
            val want = language.lowercase(Locale.ROOT)
            result = result.filter { item ->
                val hay = (item.language + " " + item.title + " " + item.genre + " " + item.tags)
                    .lowercase(Locale.ROOT)
                hay.contains(want) ||
                    (want == "hindi" && (hay.contains("dual audio") || hay.contains("bollywood"))) ||
                    (want == "english" && (hay.contains("dual audio") || hay.contains("hollywood")))
            }
        }

        // Region
        if (other.region != "All") {
            val want = other.region
            result = result.filter { item -> regionMatches(item.region, want) }
        }

        // Released / year
        val released = other.released
        if (released != "All") {
            if (released == "2023 & Older") {
                result = result.filter { it.year != null && it.year <= 2023 }
            } else {
                val year = released.toIntOrNull()
                if (year != null) result = result.filter { it.year == year }
            }
        }

        // Query text: filter instantly while typing, with spelling-tolerant fuzzy matching
        // so "mathrubhumi" keeps "Maatrubhumi" and "tiitans" keeps "Titans".
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isNotEmpty()) {
            result = result.filter { item ->
                val hay = item.title + " " + item.tags + " " + item.genre
                FuzzyMatcher.matches(q, item.title) || FuzzyMatcher.matches(q, hay)
            }
        }
        return result
    }

    private fun regionMatches(itemRegion: String, want: String): Boolean {
        val r = itemRegion.trim().lowercase(Locale.ROOT)
        return when (want.lowercase(Locale.ROOT)) {
            "india" -> r == "india" || r == "in"
            "united states" -> r == "united states" || r == "us" || r == "usa"
            "korea" -> r == "korea" || r == "south korea" || r == "kr"
            "japan" -> r == "japan" || r == "jp"
            else -> r == want.lowercase(Locale.ROOT)
        }
    }

    private fun sortItems(items: List<MediaItem>, sort: String): List<MediaItem> {
        return when (sort.lowercase(Locale.ROOT)) {
            "latest" -> items.sortedWith(
                compareByDescending<MediaItem> { it.year ?: Int.MIN_VALUE }
                    .thenByDescending { it.rating ?: 0.0 },
            )
            "rating" -> items.sortedWith(
                compareByDescending<MediaItem> { it.rating ?: -1.0 },
            )
            "most viewed", "mostviewed" -> items.sortedWith(
                compareByDescending<MediaItem> { it.serverUrls.size }
                    .thenByDescending { it.rating ?: 0.0 }
                    .thenByDescending { it.year ?: 0 },
            )
            else -> items
        }
    }
}
