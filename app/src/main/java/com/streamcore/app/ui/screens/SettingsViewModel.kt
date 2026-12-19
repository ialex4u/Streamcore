package com.streamcore.app.ui.screens

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.streamcore.app.StreamCoreApp
import com.streamcore.app.data.AppSettings
import com.streamcore.app.data.BookmarkEntity
import com.streamcore.app.data.DefaultQuality
import com.streamcore.app.data.RepoEntity
import com.streamcore.app.data.SeekStep
import com.streamcore.app.data.WatchHistoryEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val notice: String? = null,
    val error: String? = null,
    val isWorking: Boolean = false,
)

@Serializable
data class BackupFile(
    val schemaVersion: Int = 1,
    val exportedAt: Long = 0L,
    val watchHistory: List<WatchHistoryEntity> = emptyList(),
    val bookmarks: List<BookmarkEntity> = emptyList(),
    val repositories: List<RepoEntity> = emptyList(),
)

class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as StreamCoreApp
    private val watchHistoryDao = app.database.watchHistoryDao()
    private val bookmarkDao = app.database.bookmarkDao()
    private val repoDao = app.database.repoDao()
    private val installedAddonDao = app.database.installedAddonDao()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            app.settingsDataStore.settings.collect { settings ->
                _uiState.update { it.copy(settings = settings) }
            }
        }
    }

    fun setDefaultQuality(quality: DefaultQuality) {
        viewModelScope.launch {
            app.settingsDataStore.setDefaultQuality(quality)
        }
    }

    fun setSeekStep(step: SeekStep) {
        viewModelScope.launch {
            app.settingsDataStore.setSeekStep(step)
        }
    }

    fun setSubtitleFontSize(sizeSp: Float) {
        viewModelScope.launch {
            app.settingsDataStore.setSubtitleFontSize(sizeSp)
        }
    }

    fun setSubtitleColor(colorHex: String) {
        viewModelScope.launch {
            app.settingsDataStore.setSubtitleColor(colorHex)
        }
    }

    fun clearNotice() {
        _uiState.update { it.copy(notice = null, error = null) }
    }

    fun clearScriptCache() {
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true, notice = null, error = null) }
            runCatching { installedAddonDao.clearAllCachedScripts() }.fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(
                            isWorking = false,
                            notice = "Script cache cleared. Add-ons will fetch their script again when needed.",
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isWorking = false,
                            error = error.message?.takeIf { message -> message.isNotBlank() }
                                ?: "Could not clear the script cache.",
                        )
                    }
                },
            )
        }
    }

    fun exportBackup(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true, notice = null, error = null) }
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val backup = BackupFile(
                        schemaVersion = 1,
                        exportedAt = System.currentTimeMillis(),
                        watchHistory = watchHistoryDao.getAll(),
                        bookmarks = bookmarkDao.getAll(),
                        repositories = repoDao.getAll(),
                    )
                    val text = json.encodeToString(backup)
                    val stream = getApplication<Application>().contentResolver
                        .openOutputStream(uri, "wt")
                        ?: error("Could not open the selected file for writing.")
                    stream.bufferedWriter().use { writer -> writer.write(text) }
                }
            }
            result.fold(
                onSuccess = {
                    _uiState.update { it.copy(isWorking = false, notice = "Backup exported.") }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isWorking = false,
                            error = error.message?.takeIf { message -> message.isNotBlank() }
                                ?: "Could not export the backup.",
                        )
                    }
                },
            )
        }
    }

    fun importBackup(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true, notice = null, error = null) }
            val result = runCatching {
                val text = withContext(Dispatchers.IO) {
                    val stream = getApplication<Application>().contentResolver
                        .openInputStream(uri)
                        ?: error("Could not open the selected backup file.")
                    stream.bufferedReader().use { reader -> reader.readText() }
                }
                val backup = json.decodeFromString<BackupFile>(text)
                require(backup.schemaVersion <= 1) {
                    "This backup was made by a newer version of StreamCore."
                }
                if (backup.watchHistory.isNotEmpty()) {
                    watchHistoryDao.upsertAll(backup.watchHistory)
                }
                if (backup.bookmarks.isNotEmpty()) {
                    bookmarkDao.upsertAll(backup.bookmarks)
                }
                if (backup.repositories.isNotEmpty()) {
                    repoDao.upsertAll(backup.repositories)
                    app.repositoryManager.saveRepositoryUrls(backup.repositories.map { it.url })
                        .getOrThrow()
                }
                runCatching { app.repositoryManager.refresh() }
                backup
            }
            result.fold(
                onSuccess = { backup ->
                    _uiState.update {
                        it.copy(
                            isWorking = false,
                            notice = "Backup imported: ${backup.watchHistory.size} history entries, " +
                                "${backup.bookmarks.size} bookmarks, and ${backup.repositories.size} repositories.",
                            error = null,
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isWorking = false,
                            error = error.message?.takeIf { message -> message.isNotBlank() }
                                ?: "Could not import the backup.",
                            notice = null,
                        )
                    }
                },
            )
        }
    }
}
