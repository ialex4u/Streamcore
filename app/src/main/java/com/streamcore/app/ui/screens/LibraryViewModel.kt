package com.streamcore.app.ui.screens

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.streamcore.app.StreamCoreApp
import com.streamcore.app.data.BookmarkEntity
import com.streamcore.app.data.DownloadItem
import com.streamcore.app.data.WatchHistoryEntity
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class LibraryUiState(
    val history: List<WatchHistoryEntity> = emptyList(),
    val bookmarks: List<BookmarkEntity> = emptyList(),
    val downloads: List<DownloadItem> = emptyList(),
)

class LibraryViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as StreamCoreApp
    private val historyDao = app.database.watchHistoryDao()
    private val bookmarkDao = app.database.bookmarkDao()

    private val _uiState = MutableStateFlow(LibraryUiState())
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                historyDao.observeAll(),
                bookmarkDao.observeAll(),
                app.downloadTracker.downloads,
            ) { history, bookmarks, downloads ->
                LibraryUiState(
                    history = history,
                    bookmarks = bookmarks,
                    downloads = downloads,
                )
            }.collect { state ->
                _uiState.value = state
            }
        }

        viewModelScope.launch {
            while (isActive) {
                app.downloadTracker.refresh()
                delay(2_000L)
            }
        }
    }

    fun removeHistory(entry: WatchHistoryEntity) {
        viewModelScope.launch {
            historyDao.delete(entry.url, entry.addonId, entry.season, entry.episode)
        }
    }

    fun removeBookmark(bookmark: BookmarkEntity) {
        viewModelScope.launch {
            bookmarkDao.deleteByKey(bookmark.url, bookmark.addonId)
        }
    }

    fun removeDownload(id: Long) {
        app.downloadTracker.remove(id)
    }

    fun refreshDownloads() {
        app.downloadTracker.refresh()
    }
}
