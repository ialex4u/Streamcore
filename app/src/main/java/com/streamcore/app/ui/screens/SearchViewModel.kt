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
import java.util.concurrent.atomic.AtomicLong

data class SearchUiState(
    val query: String = "",
    val filter: TvType? = null,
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
    val addons: List<InstalledAddonEntity>,
)

@OptIn(FlowPreview::class)
class SearchViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as StreamCoreApp
    private val addonDao = app.database.installedAddonDao()

    private val queryFlow = MutableStateFlow("")
    private val filterFlow = MutableStateFlow<TvType?>(null)
    private val searchGeneration = AtomicLong(0L)

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                queryFlow.debounce(400L),
                filterFlow,
                addonDao.observeEnabled(),
            ) { query, filter, addons ->
                SearchInputs(query = query, filter = filter, addons = addons)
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

    /**
     * Searches every enabled source at once and merges the results into unified categories.
     */
    private suspend fun runSearch(inputs: SearchInputs) {
        val generation = searchGeneration.incrementAndGet()
        val query = inputs.query.trim()
        val enabled = inputs.addons

        if (query.isEmpty()) {
            _uiState.update { current ->
                current.copy(
                    enabledAddons = enabled,
                    activeAddon = enabled.firstOrNull(),
                    results = emptyList(),
                    groups = emptyList(),
                    isSearching = false,
                    error = null,
                )
            }
            return
        }

        if (enabled.isEmpty()) {
            _uiState.update { current ->
                current.copy(
                    enabledAddons = enabled,
                    activeAddon = null,
                    results = emptyList(),
                    groups = emptyList(),
                    isSearching = false,
                    error = "No enabled sources. Add or enable a source in Extensions.",
                )
            }
            return
        }

        _uiState.update { current ->
            if (generation != searchGeneration.get()) {
                current
            } else {
                current.copy(
                    enabledAddons = enabled,
                    activeAddon = enabled.firstOrNull(),
                    isSearching = true,
                    error = null,
                )
            }
        }

        val results = coroutineScope {
            enabled.map { addon ->
                async {
                    app.addonRuntime.search(
                        addon = addon.toAddonManifest(),
                        query = query,
                        cachedScript = addon.cachedScript.ifBlank { null },
                    )
                }
            }.awaitAll()
        }

        if (generation != searchGeneration.get()) return

        val anySuccess = results.any { it.isSuccess }
        val merged = results.mapNotNull { it.getOrNull() }.flatten()
        val filtered = if (inputs.filter == null) {
            merged
        } else {
            merged.filter { it.type == inputs.filter }
        }
        val groups = ContentUnifier.unifySearch(filtered)

        _uiState.update { current ->
            current.copy(
                results = groups.flatMap { it.items },
                groups = groups,
                isSearching = false,
                error = if (!anySuccess) {
                    "Search is unavailable right now. Please try again."
                } else {
                    null
                },
            )
        }
    }
}
