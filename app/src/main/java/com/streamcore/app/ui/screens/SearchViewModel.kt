package com.streamcore.app.ui.screens

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.streamcore.app.StreamCoreApp
import com.streamcore.app.data.InstalledAddonEntity
import com.streamcore.app.data.toAddonManifest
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

data class AddonSearchGroup(
    val addonId: String,
    val addonName: String,
    val items: List<MediaItem>,
    val error: String? = null,
)

data class SearchUiState(
    val query: String = "",
    val filter: TvType? = null,
    val globalSearch: Boolean = false,
    val enabledAddons: List<InstalledAddonEntity> = emptyList(),
    val activeAddon: InstalledAddonEntity? = null,
    val results: List<MediaItem> = emptyList(),
    val groups: List<AddonSearchGroup> = emptyList(),
    val isSearching: Boolean = false,
    val error: String? = null,
)

private data class SearchInputs(
    val query: String,
    val filter: TvType?,
    val globalSearch: Boolean,
    val activeAddonId: String,
    val addons: List<InstalledAddonEntity>,
)

@OptIn(FlowPreview::class)
class SearchViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as StreamCoreApp
    private val addonDao = app.database.installedAddonDao()

    private val queryFlow = MutableStateFlow("")
    private val filterFlow = MutableStateFlow<TvType?>(null)
    private val globalFlow = MutableStateFlow(false)
    private val searchGeneration = AtomicLong(0L)

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                queryFlow.debounce(400L),
                filterFlow,
                globalFlow,
                app.settingsDataStore.settings,
                addonDao.observeEnabled(),
            ) { query, filter, global, settings, addons ->
                SearchInputs(
                    query = query,
                    filter = filter,
                    globalSearch = global,
                    activeAddonId = settings.activeAddonId,
                    addons = addons,
                )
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

    fun setGlobalSearch(enabled: Boolean) {
        _uiState.update { it.copy(globalSearch = enabled) }
        globalFlow.value = enabled
    }

    private suspend fun runSearch(inputs: SearchInputs) {
        val generation = searchGeneration.incrementAndGet()
        val query = inputs.query.trim()
        val enabled = inputs.addons
        val active = enabled.firstOrNull { it.id == inputs.activeAddonId } ?: enabled.firstOrNull()

        if (query.isEmpty()) {
            _uiState.update { current ->
                current.copy(
                    enabledAddons = enabled,
                    activeAddon = active,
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
                    error = "No enabled add-ons. Install or enable one in Extensions.",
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
                    activeAddon = active,
                    isSearching = true,
                    error = null,
                    results = if (inputs.globalSearch) emptyList() else current.results,
                    groups = if (inputs.globalSearch) current.groups else emptyList(),
                )
            }
        }

        if (inputs.globalSearch) {
            val groups = coroutineScope {
                enabled.map { addon ->
                    async {
                        val result = app.addonRuntime.search(
                            addon = addon.toAddonManifest(),
                            query = query,
                            cachedScript = addon.cachedScript.ifBlank { null },
                        )
                        result.fold(
                            onSuccess = { items ->
                                AddonSearchGroup(
                                    addonId = addon.id,
                                    addonName = addon.name,
                                    items = filterItems(items, inputs.filter),
                                    error = null,
                                )
                            },
                            onFailure = { error ->
                                AddonSearchGroup(
                                    addonId = addon.id,
                                    addonName = addon.name,
                                    items = emptyList(),
                                    error = error.message?.takeIf { it.isNotBlank() } ?: "Search failed.",
                                )
                            },
                        )
                    }
                }.awaitAll()
            }

            if (generation != searchGeneration.get()) return

            val visibleGroups = groups.filter { it.items.isNotEmpty() || it.error != null }
            _uiState.update { current ->
                current.copy(
                    groups = visibleGroups,
                    results = emptyList(),
                    isSearching = false,
                    error = if (visibleGroups.isEmpty()) "No results found across enabled add-ons." else null,
                )
            }
        } else {
            val selected = active ?: enabled.first()
            val result = app.addonRuntime.search(
                addon = selected.toAddonManifest(),
                query = query,
                cachedScript = selected.cachedScript.ifBlank { null },
            )

            if (generation != searchGeneration.get()) return

            result.fold(
                onSuccess = { items ->
                    _uiState.update { current ->
                        current.copy(
                            results = filterItems(items, inputs.filter),
                            groups = emptyList(),
                            isSearching = false,
                            error = null,
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update { current ->
                        current.copy(
                            results = emptyList(),
                            groups = emptyList(),
                            isSearching = false,
                            error = error.message?.takeIf { it.isNotBlank() } ?: "Search failed.",
                        )
                    }
                },
            )
        }
    }

    private fun filterItems(items: List<MediaItem>, filter: TvType?): List<MediaItem> =
        if (filter == null) items else items.filter { it.type == filter }
}
