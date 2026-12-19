package com.streamcore.app.ui.screens

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.streamcore.app.StreamCoreApp
import com.streamcore.app.data.BookmarkEntity
import com.streamcore.app.data.BookmarkStatus
import com.streamcore.app.data.InstalledAddonEntity
import com.streamcore.app.data.WatchHistoryEntity
import com.streamcore.app.data.toAddonManifest
import com.streamcore.app.engine.HomeSection
import com.streamcore.app.engine.MediaItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

fun bookmarkKey(url: String, addonId: String): String = "$addonId|$url"

data class HomeUiState(
    val installedAddons: List<InstalledAddonEntity> = emptyList(),
    val activeAddon: InstalledAddonEntity? = null,
    val sections: List<HomeSection> = emptyList(),
    val continueWatching: List<WatchHistoryEntity> = emptyList(),
    val bookmarkedKeys: Set<String> = emptySet(),
    val isLoading: Boolean = false,
    val error: String? = null,
)

class HomeViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as StreamCoreApp
    private val addonDao = app.database.installedAddonDao()
    private val historyDao = app.database.watchHistoryDao()
    private val bookmarkDao = app.database.bookmarkDao()
    private val loadGeneration = AtomicLong(0L)

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(addonDao.observeAll(), app.settingsDataStore.settings) { addons, settings ->
                addons to settings
            }.collectLatest { (addons, settings) ->
                val enabled = addons.filter { it.isEnabled }
                val active = enabled.firstOrNull { it.id == settings.activeAddonId } ?: enabled.firstOrNull()
                val generation = loadGeneration.incrementAndGet()

                _uiState.update { current ->
                    current.copy(installedAddons = addons, activeAddon = active)
                }

                if (active == null) {
                    _uiState.update { current ->
                        current.copy(sections = emptyList(), isLoading = false, error = null)
                    }
                } else {
                    loadMainPage(active, generation)
                }
            }
        }

        viewModelScope.launch {
            historyDao.observeAll().collect { history ->
                _uiState.update { current -> current.copy(continueWatching = history) }
            }
        }

        viewModelScope.launch {
            bookmarkDao.observeAll().collect { bookmarks ->
                _uiState.update { current ->
                    current.copy(
                        bookmarkedKeys = bookmarks.map { bookmarkKey(it.url, it.addonId) }.toSet(),
                    )
                }
            }
        }
    }

    private suspend fun loadMainPage(addon: InstalledAddonEntity, generation: Long) {
        _uiState.update { current ->
            if (generation != loadGeneration.get()) {
                current
            } else {
                current.copy(isLoading = true, error = null, sections = emptyList())
            }
        }

        val result = app.addonRuntime.getMainPage(
            addon = addon.toAddonManifest(),
            cachedScript = addon.cachedScript.ifBlank { null },
        )

        if (generation != loadGeneration.get()) return

        result.fold(
            onSuccess = { sections ->
                _uiState.update { current ->
                    current.copy(sections = sections, isLoading = false, error = null)
                }
            },
            onFailure = { error ->
                _uiState.update { current ->
                    current.copy(
                        sections = emptyList(),
                        isLoading = false,
                        error = error.message?.takeIf { it.isNotBlank() }
                            ?: "Could not load this add-on.",
                    )
                }
            },
        )
    }

    fun selectAddon(addonId: String) {
        if (addonId.isBlank()) return
        viewModelScope.launch {
            app.settingsDataStore.setActiveAddonId(addonId)
        }
    }

    fun refresh() {
        val active = _uiState.value.activeAddon ?: return
        val generation = loadGeneration.incrementAndGet()
        viewModelScope.launch {
            loadMainPage(active, generation)
        }
    }

    fun toggleBookmark(item: MediaItem) {
        val addonId = item.addonId.ifBlank { _uiState.value.activeAddon?.id.orEmpty() }
        if (item.url.isBlank() || addonId.isBlank()) return

        viewModelScope.launch {
            val key = bookmarkKey(item.url, addonId)
            if (key in _uiState.value.bookmarkedKeys) {
                bookmarkDao.deleteByKey(item.url, addonId)
            } else {
                bookmarkDao.upsert(
                    BookmarkEntity(
                        url = item.url,
                        addonId = addonId,
                        title = item.title,
                        posterUrl = item.posterUrl,
                        status = BookmarkStatus.PlanToWatch,
                        updatedAt = System.currentTimeMillis(),
                    ),
                )
            }
        }
    }
}
