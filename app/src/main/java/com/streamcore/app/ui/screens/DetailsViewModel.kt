package com.streamcore.app.ui.screens

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.streamcore.app.StreamCoreApp
import com.streamcore.app.data.BookmarkEntity
import com.streamcore.app.data.BookmarkStatus
import com.streamcore.app.data.DownloadService
import com.streamcore.app.data.InstalledAddonEntity
import com.streamcore.app.data.WatchHistoryEntity
import com.streamcore.app.data.isDirectDownloadable
import com.streamcore.app.data.toAddonManifest
import com.streamcore.app.engine.ContentUnifier
import com.streamcore.app.engine.EpisodeItem
import com.streamcore.app.engine.MediaDetails
import com.streamcore.app.ui.components.episodeLabel
import com.streamcore.app.ui.player.PlayerLinkHandoff
import com.streamcore.app.ui.player.playerHandoffKey
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface DetailsEvent {
    data class OpenPlayer(
        val addonId: String,
        val episodeData: String,
        val title: String,
        val mediaUrl: String,
        val season: Int,
        val episode: Int,
    ) : DetailsEvent
}

data class DetailsUiState(
    val addonId: String = "",
    val mediaUrl: String = "",
    val addon: InstalledAddonEntity? = null,
    val details: MediaDetails? = null,
    val isLoading: Boolean = false,
    val error: String? = null,
    val bookmark: BookmarkEntity? = null,
    val history: List<WatchHistoryEntity> = emptyList(),
    val selectedSeason: Int? = null,
    val resolvingEpisodeKey: String? = null,
    val linkError: String? = null,
    val downloadingEpisodeKey: String? = null,
    val downloadNotice: String? = null,
    val downloadError: String? = null,
)

class DetailsViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as StreamCoreApp
    private val addonDao = app.database.installedAddonDao()
    private val bookmarkDao = app.database.bookmarkDao()
    private val historyDao = app.database.watchHistoryDao()

    private val _uiState = MutableStateFlow(DetailsUiState())
    val uiState: StateFlow<DetailsUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<DetailsEvent>(extraBufferCapacity = 1)
    val events: SharedFlow<DetailsEvent> = _events.asSharedFlow()

    private var loadedKey: String? = null
    private var loadJob: Job? = null
    private var bookmarkJob: Job? = null
    private var historyJob: Job? = null

    fun load(addonId: String, mediaUrl: String) {
        val key = "$addonId|$mediaUrl"
        if (key == loadedKey) return
        loadedKey = key

        loadJob?.cancel()
        bookmarkJob?.cancel()
        historyJob?.cancel()

        _uiState.value = DetailsUiState(
            addonId = addonId,
            mediaUrl = mediaUrl,
            isLoading = true,
        )

        bookmarkJob = viewModelScope.launch {
            bookmarkDao.observe(mediaUrl, addonId).collect { bookmark ->
                _uiState.update { it.copy(bookmark = bookmark) }
            }
        }

        historyJob = viewModelScope.launch {
            historyDao.observeForMedia(mediaUrl, addonId).collect { history ->
                _uiState.update { it.copy(history = history) }
            }
        }

        loadJob = viewModelScope.launch {
            val addon = addonDao.getById(addonId)
            if (addon == null) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = "This add-on is not installed. Enable or install it in Extensions.",
                    )
                }
                return@launch
            }

            _uiState.update { it.copy(addon = addon) }

            val result = app.addonRuntime.load(
                addon = addon.toAddonManifest(),
                url = mediaUrl,
                cachedScript = addon.cachedScript.ifBlank { null },
            )

            result.fold(
                onSuccess = { details ->
                    val seasons = details.episodes
                        .map { it.season ?: 0 }
                        .distinct()
                        .sorted()
                    _uiState.update {
                        it.copy(
                            details = details,
                            isLoading = false,
                            error = null,
                            selectedSeason = seasons.firstOrNull(),
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            details = null,
                            isLoading = false,
                            error = ContentUnifier.maskErrorMessage(
                                error.message,
                                "Could not load details for this title.",
                            ),
                        )
                    }
                },
            )
        }
    }

    fun retry() {
        val current = _uiState.value
        loadedKey = null
        load(current.addonId, current.mediaUrl)
    }

    fun selectSeason(season: Int) {
        _uiState.update { it.copy(selectedSeason = season) }
    }

    fun setBookmarkStatus(status: BookmarkStatus) {
        val current = _uiState.value
        val details = current.details ?: return
        if (current.mediaUrl.isBlank() || current.addonId.isBlank()) return
        viewModelScope.launch {
            bookmarkDao.upsert(
                BookmarkEntity(
                    url = current.mediaUrl,
                    addonId = current.addonId,
                    title = details.title,
                    posterUrl = details.posterUrl,
                    status = status,
                    updatedAt = System.currentTimeMillis(),
                ),
            )
        }
    }

    fun removeBookmark() {
        val current = _uiState.value
        viewModelScope.launch {
            bookmarkDao.deleteByKey(current.mediaUrl, current.addonId)
        }
    }

    fun resolveAndPlay(episode: EpisodeItem) {
        val current = _uiState.value
        val addon = current.addon ?: return
        if (current.resolvingEpisodeKey != null) return

        val key = episodeKey(episode)
        val episodeData = episode.data.ifBlank { episode.id }

        viewModelScope.launch {
            _uiState.update { it.copy(resolvingEpisodeKey = key, linkError = null) }

            val result = app.addonRuntime.loadLinks(
                addon = addon.toAddonManifest(),
                episodeData = episodeData,
                cachedScript = addon.cachedScript.ifBlank { null },
            )

            result.fold(
                onSuccess = { links ->
                    _uiState.update { it.copy(resolvingEpisodeKey = null, linkError = null) }
                    if (links.isEmpty()) {
                        _uiState.update {
                            it.copy(linkError = "No stream links were found for this episode.")
                        }
                    } else {
                        PlayerLinkHandoff.put(
                            playerHandoffKey(addon.id, current.mediaUrl, episodeData),
                            links,
                        )
                        val showTitle = current.details?.title.orEmpty().ifBlank { addon.name }
                        val suffix = episodeLabel(episode.season, episode.episode)
                            .takeIf { it != "Movie" }
                            ?.let { " • $it" }
                            .orEmpty()
                        _events.emit(
                            DetailsEvent.OpenPlayer(
                                addonId = addon.id,
                                episodeData = episodeData,
                                title = episode.name.ifBlank { showTitle + suffix },
                                mediaUrl = current.mediaUrl,
                                season = episode.season ?: 0,
                                episode = episode.episode ?: 0,
                            ),
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            resolvingEpisodeKey = null,
                            linkError = ContentUnifier.maskErrorMessage(
                                error.message,
                                "Could not load stream links.",
                            ),
                        )
                    }
                },
            )
        }
    }

    fun clearLinkError() {
        _uiState.update { it.copy(linkError = null) }
    }

    fun clearDownloadNotice() {
        _uiState.update { it.copy(downloadNotice = null, downloadError = null) }
    }

    /**
     * Resolves the first playable episode, picks a direct MP4 link, and hands it to the
     * background DownloadService so it appears under Library -> Downloads.
     */
    fun downloadFirstPlayable() {
        val current = _uiState.value
        val addon = current.addon ?: return
        val details = current.details ?: return
        if (current.downloadingEpisodeKey != null) return

        val episode = details.episodes.firstOrNull { it.data.isNotBlank() || it.id.isNotBlank() }
        if (episode == null) {
            _uiState.update {
                it.copy(downloadError = "No episode is available to download.", downloadNotice = null)
            }
            return
        }
        val episodeData = episode.data.ifBlank { episode.id }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    downloadingEpisodeKey = "download",
                    downloadNotice = null,
                    downloadError = null,
                )
            }

            val result = app.addonRuntime.loadLinks(
                addon = addon.toAddonManifest(),
                episodeData = episodeData,
                cachedScript = addon.cachedScript.ifBlank { null },
            )

            result.fold(
                onSuccess = { links ->
                    val direct = links.filter { it.url.isNotBlank() && it.isDirectDownloadable() }
                    if (direct.isEmpty()) {
                        _uiState.update {
                            it.copy(
                                downloadingEpisodeKey = null,
                                downloadError = "This stream is not a direct MP4 file, so it cannot be saved offline.",
                            )
                        }
                    } else {
                        val link = direct.firstOrNull { it.quality.contains("720", ignoreCase = true) }
                            ?: direct.firstOrNull { it.quality.contains("1080", ignoreCase = true) }
                            ?: direct.first()
                        val showTitle = details.title.ifBlank { addon.name }
                        val suffix = episodeLabel(episode.season, episode.episode)
                            .takeIf { it != "Movie" }
                            ?.let { " • $it" }
                            .orEmpty()
                        val downloadTitle = (showTitle + suffix).trim().ifBlank { "StreamCore video" }

                        runCatching {
                            DownloadService.enqueue(
                                context = getApplication(),
                                url = link.url,
                                title = downloadTitle,
                                headers = link.headers,
                                referer = link.referer.ifBlank { null },
                            )
                        }.fold(
                            onSuccess = {
                                _uiState.update {
                                    it.copy(
                                        downloadingEpisodeKey = null,
                                        downloadNotice = "Download started. See Library -> Downloads.",
                                    )
                                }
                            },
                            onFailure = { error ->
                                _uiState.update {
                                    it.copy(
                                        downloadingEpisodeKey = null,
                                        downloadError = error.message?.takeIf { message ->
                                            message.isNotBlank()
                                        } ?: "Could not start the download.",
                                    )
                                }
                            },
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            downloadingEpisodeKey = null,
                            downloadError = ContentUnifier.maskErrorMessage(
                                error.message,
                                "Could not load stream links for download.",
                            ),
                        )
                    }
                },
            )
        }
    }

    private fun episodeKey(episode: EpisodeItem): String =
        "${episode.season ?: 0}:${episode.episode ?: 0}:${episode.id}:${episode.data}"
}
