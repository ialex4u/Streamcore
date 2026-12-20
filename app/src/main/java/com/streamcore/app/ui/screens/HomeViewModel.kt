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
import com.streamcore.app.engine.ContentUnifier
import com.streamcore.app.data.toInstalledEntity
import com.streamcore.app.engine.HomeSection
import com.streamcore.app.engine.SecurityVault
import com.streamcore.app.engine.identityKey
import com.streamcore.app.engine.isStremio
import com.streamcore.app.engine.nativeOnlyLabel
import com.streamcore.app.engine.MediaItem
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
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
    val isBootstrapping: Boolean = false,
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
        viewModelScope.launch { bootstrapDefaultsIfNeeded() }
        viewModelScope.launch {
            combine(addonDao.observeAll(), app.settingsDataStore.settings) { addons, settings ->
                addons to settings
            }.collectLatest { (addons, settings) ->
                val enabled = addons.filter { it.isEnabled }
                val active = enabled.firstOrNull { it.id == settings.activeAddonId }
                    ?: enabled.firstOrNull()
                val generation = loadGeneration.incrementAndGet()

                _uiState.update { current ->
                    current.copy(installedAddons = addons, activeAddon = active)
                }

                if (enabled.isEmpty()) {
                    _uiState.update { current ->
                        current.copy(sections = emptyList(), isLoading = false, error = null)
                    }
                } else {
                    loadUnifiedHome(enabled, generation)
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

    /**
     * Installs the built-in sources the first time the app runs, so the user sees
     * full catalogs without opening Extensions.
     */
    private suspend fun bootstrapDefaultsIfNeeded() {
        if (addonDao.getAll().isNotEmpty()) return
        _uiState.update { current -> current.copy(isBootstrapping = true) }
        try {
            val defaultUrls = buildList {
                add("https://raw.githubusercontent.com/ialex4u/Streamcore/main/sample-repo/repo.json")
                addAll(SecurityVault.stremioPresets().map { it.second })
            }
            app.repositoryManager.saveRepositoryUrls(defaultUrls)
            val snapshot = runCatching { app.repositoryManager.refresh().getOrNull() }.getOrNull()
                ?: return
            val installed = addonDao.getAll()
            for (addon in snapshot.addons) {
                if (addon.nativeOnlyLabel != null) continue
                val alreadyInstalled = installed.any { existing ->
                    existing.scriptUrl == addon.scriptUrl ||
                        existing.id.equals(addon.id, ignoreCase = true) ||
                        existing.id.equals(addon.identityKey, ignoreCase = true)
                }
                if (alreadyInstalled) continue
                val repoUrl = snapshot.repositories.firstOrNull { repository ->
                    repository.addons.any { candidate ->
                        candidate.identityKey == addon.identityKey ||
                            candidate.scriptUrl == addon.scriptUrl
                    }
                }?.url.orEmpty()
                val scriptResult = if (addon.isStremio) {
                    app.repositoryManager.downloadStremioManifest(addon.scriptUrl)
                } else {
                    app.repositoryManager.downloadScript(addon.scriptUrl)
                }
                scriptResult.onSuccess { script ->
                    val entity = addon.toInstalledEntity(
                        repoUrl = repoUrl,
                        cachedScript = script,
                        isEnabled = true,
                    )
                    addonDao.upsert(entity)
                }
            }
            val activeId = app.settingsDataStore.settings.first().activeAddonId
            if (activeId.isBlank()) {
                val firstEnabled = addonDao.getEnabled().firstOrNull()?.id
                if (!firstEnabled.isNullOrBlank()) {
                    app.settingsDataStore.setActiveAddonId(firstEnabled)
                }
            }
        } finally {
            _uiState.update { current -> current.copy(isBootstrapping = false) }
        }
    }

    /**
     * Loads the home page of every enabled source and merges the results into unified
     * categories. Source names never reach the UI.
     */
    private suspend fun loadUnifiedHome(addons: List<InstalledAddonEntity>, generation: Long) {
        _uiState.update { current ->
            if (generation != loadGeneration.get()) {
                current
            } else {
                current.copy(isLoading = true, error = null, sections = emptyList())
            }
        }

        val results = coroutineScope {
            addons.map { addon ->
                async {
                    app.addonRuntime.getMainPage(
                        addon = addon.toAddonManifest(),
                        cachedScript = addon.cachedScript.ifBlank { null },
                    )
                }
            }.awaitAll()
        }

        if (generation != loadGeneration.get()) return

        val rawSections = results.mapNotNull { it.getOrNull() }.flatten()
        val unified = ContentUnifier.unifyHome(rawSections)
        val anySuccess = results.any { it.isSuccess }

        _uiState.update { current ->
            current.copy(
                sections = unified,
                isLoading = false,
                error = if (anySuccess) {
                    null
                } else {
                    "Could not load content right now. Check your sources and try again."
                },
            )
        }
    }

    fun selectAddon(addonId: String) {
        if (addonId.isBlank()) return
        viewModelScope.launch {
            app.settingsDataStore.setActiveAddonId(addonId)
        }
    }

    fun refresh() {
        val enabled = _uiState.value.installedAddons.filter { it.isEnabled }
        if (enabled.isEmpty()) return
        val generation = loadGeneration.incrementAndGet()
        viewModelScope.launch {
            loadUnifiedHome(enabled, generation)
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
