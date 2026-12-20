package com.streamcore.app.ui.screens

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.streamcore.app.StreamCoreApp
import com.streamcore.app.data.InstalledAddonEntity
import com.streamcore.app.data.RepoEntity
import com.streamcore.app.data.toInstalledEntity
import com.streamcore.app.engine.AddonManifest
import com.streamcore.app.engine.RepositoryManager
import com.streamcore.app.engine.RepositorySnapshot
import com.streamcore.app.engine.displayName
import com.streamcore.app.engine.identityKey
import com.streamcore.app.engine.isStremio
import com.streamcore.app.engine.nativeOnlyLabel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ExtensionsUiState(
    val repoUrlInput: String = "",
    val stremioUrlInput: String = "",
    val repositories: List<RepoEntity> = emptyList(),
    val installedAddons: List<InstalledAddonEntity> = emptyList(),
    val catalog: List<AddonManifest> = emptyList(),
    val catalogFilter: String = "",
    val isRefreshing: Boolean = false,
    val busyAddonIds: Set<String> = emptySet(),
    val message: String? = null,
    val error: String? = null,
)

class ExtensionsViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as StreamCoreApp
    private val repoDao = app.database.repoDao()
    private val addonDao = app.database.installedAddonDao()

    private val _uiState = MutableStateFlow(ExtensionsUiState())
    val uiState: StateFlow<ExtensionsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                repoDao.observeAll(),
                addonDao.observeAll(),
                app.repositoryManager.availableAddons,
            ) { repositories, installed, catalog ->
                Triple(repositories, installed, catalog)
            }.collect { (repositories, installed, catalog) ->
                _uiState.update {
                    it.copy(
                        repositories = repositories,
                        installedAddons = installed,
                        catalog = catalog,
                    )
                }
            }
        }

        viewModelScope.launch {
            runCatching { syncRepositories(app.repositoryManager.snapshot.value) }
            val savedUrls = runCatching { app.repositoryManager.repositoryUrls.first() }
                .getOrDefault(emptyList())
            if (savedUrls.isNotEmpty()) {
                performRefresh()
            }
        }
    }

    fun setRepoUrlInput(value: String) {
        _uiState.update { it.copy(repoUrlInput = value) }
    }

    fun setCatalogFilter(value: String) {
        _uiState.update { it.copy(catalogFilter = value) }
    }

    fun clearNotice() {
        _uiState.update { it.copy(message = null, error = null) }
    }

    fun addRepository() {
        addRepositoryRaw(
            rawUrl = _uiState.value.repoUrlInput.trim(),
            clearRepoInput = true,
            clearStremioInput = false,
            emptyMessage = "Paste a repo.json URL, manifest.json URL, or shortcode first.",
        )
    }

    fun setStremioUrlInput(value: String) {
        _uiState.update { it.copy(stremioUrlInput = value) }
    }

    fun addStremioPreset(url: String) {
        addRepositoryRaw(
            rawUrl = url.trim(),
            clearRepoInput = false,
            clearStremioInput = false,
            emptyMessage = "Paste a Stremio manifest.json URL first.",
        )
    }

    fun addCustomStremio() {
        addRepositoryRaw(
            rawUrl = _uiState.value.stremioUrlInput.trim(),
            clearRepoInput = false,
            clearStremioInput = true,
            emptyMessage = "Paste a Stremio manifest.json URL first.",
        )
    }

    private fun addRepositoryRaw(
        rawUrl: String,
        clearRepoInput: Boolean,
        clearStremioInput: Boolean,
        emptyMessage: String,
    ) {
        if (rawUrl.isEmpty()) {
            _uiState.update {
                it.copy(error = emptyMessage, message = null)
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true, error = null, message = null) }
            val result = app.repositoryManager.addRepository(rawUrl)
            result.fold(
                onSuccess = { snapshot ->
                    syncRepositories(snapshot)
                    val normalized = runCatching {
                        RepositoryManager.normalizeRepositoryUrl(rawUrl)
                    }.getOrDefault(rawUrl)
                    val repoErrors = snapshot.errors.filter { it.url == normalized }
                    _uiState.update { current ->
                        current.copy(
                            repoUrlInput = if (clearRepoInput) "" else current.repoUrlInput,
                            stremioUrlInput = if (clearStremioInput) "" else current.stremioUrlInput,
                            isRefreshing = false,
                            message = if (repoErrors.isEmpty()) {
                                "Repository added."
                            } else {
                                "Repository saved with warnings: ${repoErrors.first().message}"
                            },
                            error = null,
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isRefreshing = false,
                            error = error.message?.takeIf { message -> message.isNotBlank() }
                                ?: "Could not add the repository.",
                            message = null,
                        )
                    }
                },
            )
        }
    }

    fun refreshCatalog() {
        viewModelScope.launch {
            performRefresh()
        }
    }

    fun deleteRepository(url: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true, error = null, message = null) }
            val result = runCatching { app.repositoryManager.removeRepository(url) }
            result.fold(
                onSuccess = { removed ->
                    if (removed) {
                        addonDao.deleteByRepoUrl(url)
                        repoDao.delete(url)
                        syncRepositories(app.repositoryManager.snapshot.value)
                        _uiState.update {
                            it.copy(
                                isRefreshing = false,
                                message = "Repository removed.",
                                error = null,
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                isRefreshing = false,
                                error = "Repository was not found.",
                            )
                        }
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isRefreshing = false,
                            error = error.message?.takeIf { message -> message.isNotBlank() }
                                ?: "Could not remove the repository.",
                        )
                    }
                },
            )
        }
    }

    fun installAddon(addon: AddonManifest) {
        installOrUpdate(addon = addon, updating = false)
    }

    fun updateAddon(addon: AddonManifest) {
        installOrUpdate(addon = addon, updating = true)
    }

    fun setAddonEnabled(addonId: String, enabled: Boolean) {
        viewModelScope.launch {
            addonDao.setEnabled(addonId, enabled)
            if (!enabled) {
                val activeId = app.settingsDataStore.settings.first().activeAddonId
                if (activeId == addonId) {
                    val next = addonDao.getEnabled().firstOrNull()?.id.orEmpty()
                    app.settingsDataStore.setActiveAddonId(next)
                }
            }
            _uiState.update {
                it.copy(message = if (enabled) "Add-on enabled." else "Add-on disabled.", error = null)
            }
        }
    }

    fun uninstallAddon(addonId: String) {
        viewModelScope.launch {
            addonDao.deleteById(addonId)
            val activeId = app.settingsDataStore.settings.first().activeAddonId
            if (activeId == addonId) {
                val next = addonDao.getEnabled().firstOrNull()?.id.orEmpty()
                app.settingsDataStore.setActiveAddonId(next)
            }
            _uiState.update { it.copy(message = "Add-on uninstalled.", error = null) }
        }
    }

    private fun installOrUpdate(addon: AddonManifest, updating: Boolean) {
        val key = addon.identityKey
        if (key.isBlank()) return

        val nativeLabel = addon.nativeOnlyLabel
        if (nativeLabel != null) {
            _uiState.update {
                it.copy(
                    error = "${addon.displayName} is $nativeLabel. StreamCore cannot install it.",
                    message = null,
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(busyAddonIds = it.busyAddonIds + key, error = null, message = null)
            }

            val existing = findInstalled(addon, _uiState.value.installedAddons)
            val scriptResult = if (addon.isStremio) {
                app.repositoryManager.downloadStremioManifest(addon.scriptUrl)
            } else {
                app.repositoryManager.downloadScript(addon.scriptUrl)
            }

            scriptResult.fold(
                onSuccess = { script ->
                    val entity = addon.toInstalledEntity(
                        repoUrl = findRepoUrl(addon) ?: existing?.repoUrl.orEmpty(),
                        cachedScript = script,
                        isEnabled = existing?.isEnabled ?: true,
                    )
                    if (existing != null && existing.id != entity.id) {
                        addonDao.deleteById(existing.id)
                    }
                    addonDao.upsert(entity)
                    val activeAddonId = app.settingsDataStore.settings.first().activeAddonId
                    if (activeAddonId.isBlank() || activeAddonId == existing?.id) {
                        app.settingsDataStore.setActiveAddonId(entity.id)
                    }
                    _uiState.update {
                        it.copy(
                            message = if (updating) {
                                "Updated ${entity.name} to v${entity.version}."
                            } else {
                                "Installed ${entity.name}."
                            },
                            error = null,
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            error = "Could not download ${addon.displayName}: " +
                                (error.message?.takeIf { message -> message.isNotBlank() } ?: "unknown error"),
                            message = null,
                        )
                    }
                },
            )

            _uiState.update { it.copy(busyAddonIds = it.busyAddonIds - key) }
        }
    }

    private suspend fun performRefresh() {
        _uiState.update { it.copy(isRefreshing = true, error = null, message = null) }
        val result = app.repositoryManager.refresh()
        result.fold(
            onSuccess = { snapshot ->
                syncRepositories(snapshot)
                _uiState.update {
                    it.copy(
                        isRefreshing = false,
                        message = if (snapshot.errors.isEmpty()) {
                            "Catalog refreshed."
                        } else {
                            "Catalog refreshed with ${snapshot.errors.size} warning(s)."
                        },
                        error = snapshot.errors.firstOrNull()?.let { error ->
                            "${error.url}: ${error.message}"
                        },
                    )
                }
            },
            onFailure = { error ->
                _uiState.update {
                    it.copy(
                        isRefreshing = false,
                        error = error.message?.takeIf { message -> message.isNotBlank() }
                            ?: "Could not refresh repositories.",
                        message = null,
                    )
                }
            },
        )
    }

    private suspend fun syncRepositories(snapshot: RepositorySnapshot) {
        val existing = repoDao.getAll().associateBy { it.url }
        val savedUrls = runCatching { app.repositoryManager.repositoryUrls.first() }
            .getOrDefault(emptyList())
        val resolved = snapshot.repositories.associateBy { it.url }
        val now = System.currentTimeMillis()

        existing.keys.filterNot { it in savedUrls }.forEach { staleUrl ->
            repoDao.delete(staleUrl)
        }

        val entities = savedUrls.map { url ->
            val old = existing[url]
            val repo = resolved[url]
            RepoEntity(
                url = url,
                name = pick(repo?.manifest?.name, old?.name),
                description = pick(repo?.manifest?.description, old?.description),
                addedAt = old?.addedAt ?: now,
            )
        }
        if (entities.isNotEmpty()) {
            repoDao.upsertAll(entities)
        }
    }

    private fun pick(primary: String?, fallback: String?): String =
        primary?.takeIf { it.isNotBlank() } ?: fallback.orEmpty()

    private fun findInstalled(
        addon: AddonManifest,
        installed: List<InstalledAddonEntity>,
    ): InstalledAddonEntity? = installed.firstOrNull { entity ->
        entity.id.equals(addon.id, ignoreCase = true) ||
            entity.id.equals(addon.identityKey, ignoreCase = true) ||
            (entity.scriptUrl.isNotBlank() && entity.scriptUrl == addon.scriptUrl)
    }

    private fun findRepoUrl(addon: AddonManifest): String? =
        app.repositoryManager.snapshot.value.repositories.firstOrNull { repository ->
            repository.addons.any { candidate ->
                candidate.identityKey == addon.identityKey || candidate.scriptUrl == addon.scriptUrl
            }
        }?.url
}
