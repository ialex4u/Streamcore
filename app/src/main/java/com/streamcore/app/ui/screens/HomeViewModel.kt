package com.streamcore.app.ui.screens

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.streamcore.app.StreamCoreApp
import com.streamcore.app.data.BookmarkEntity
import com.streamcore.app.data.BookmarkStatus
import com.streamcore.app.data.WatchHistoryEntity
import com.streamcore.app.engine.HomeSection
import com.streamcore.app.engine.MediaItem
import com.streamcore.app.engine.StreamEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

fun bookmarkKey(url: String, addonId: String): String = "$addonId|$url"

data class HomeUiState(
    val sections: List<HomeSection> = emptyList(),
    val continueWatching: List<WatchHistoryEntity> = emptyList(),
    val bookmarkedKeys: Set<String> = emptySet(),
    val isLoading: Boolean = true,
    val isBootstrapping: Boolean = false,
    val error: String? = null,
)

class HomeViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as StreamCoreApp
    private val historyDao = app.database.watchHistoryDao()
    private val bookmarkDao = app.database.bookmarkDao()
    private val streamEngine = StreamEngine(application)

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch { load() }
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

    private suspend fun load() {
        _uiState.update { current -> current.copy(isLoading = true, error = null) }
        val sections = runCatching { streamEngine.fetchHomeSections() }.getOrDefault(emptyList())
        _uiState.update { current ->
            current.copy(
                sections = sections,
                isLoading = false,
                error = if (sections.isEmpty()) "Could not load content right now." else null,
            )
        }
    }

    fun refresh() {
        viewModelScope.launch { load() }
    }

    fun toggleBookmark(item: MediaItem) {
        val addonId = item.addonId.ifBlank { "streamcore" }
        if (item.url.isBlank()) return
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