package com.streamcore.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.streamcore.app.data.BookmarkEntity
import com.streamcore.app.data.BookmarkStatus
import com.streamcore.app.data.DownloadItem
import com.streamcore.app.data.DownloadStatus
import com.streamcore.app.data.WatchHistoryEntity
import com.streamcore.app.ui.components.EmptyState
import com.streamcore.app.ui.components.GlassCard
import com.streamcore.app.ui.components.PosterImage
import com.streamcore.app.ui.components.ProgressBar
import com.streamcore.app.ui.components.SectionTitle
import com.streamcore.app.ui.components.TagPill
import com.streamcore.app.ui.components.episodeLabel
import com.streamcore.app.ui.components.isWatched
import com.streamcore.app.ui.components.progressFraction
import com.streamcore.app.ui.theme.CyanHighlight
import com.streamcore.app.ui.theme.ErrorRed
import com.streamcore.app.ui.theme.OledBackground
import com.streamcore.app.ui.theme.PrimaryAccent
import com.streamcore.app.ui.theme.SuccessGreen
import com.streamcore.app.ui.theme.TextPrimary
import com.streamcore.app.ui.theme.TextSecondary
import com.streamcore.app.ui.theme.WarningAmber

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    onOpenDetails: (addonId: String, mediaUrl: String) -> Unit,
    onPlayDownload: (DownloadItem) -> Unit,
    viewModel: LibraryViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val tabs = listOf("Continue Watching", "Plan to Watch", "Completed", "Downloads")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(OledBackground),
    ) {
        Column(
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
        ) {
            Text(
                text = "Library",
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary,
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = "Your progress, watch lists, and offline downloads.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        ScrollableTabRow(
            selectedTabIndex = selectedTab,
            containerColor = Color.Transparent,
            contentColor = CyanHighlight,
            edgePadding = 12.dp,
            divider = {},
        ) {
            tabs.forEachIndexed { index, title ->
                Tab(
                    selected = selectedTab == index,
                    onClick = { selectedTab = index },
                    text = {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                        )
                    },
                    selectedContentColor = CyanHighlight,
                    unselectedContentColor = TextSecondary,
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .weight(1f),
        ) {
            when (selectedTab) {
                0 -> ContinueWatchingTab(
                    state = state,
                    onOpenDetails = onOpenDetails,
                    onRemoveHistory = viewModel::removeHistory,
                    onRemoveBookmark = viewModel::removeBookmark,
                )

                1 -> BookmarkListTab(
                    emptyTitle = "Nothing planned yet",
                    emptyMessage = "Add a title to My List from Home or its details page.",
                    bookmarks = state.bookmarks.filter { it.status == BookmarkStatus.PlanToWatch },
                    onOpenDetails = onOpenDetails,
                    onRemove = viewModel::removeBookmark,
                )

                2 -> BookmarkListTab(
                    emptyTitle = "No completed titles yet",
                    emptyMessage = "Mark a title as Completed from its details page.",
                    bookmarks = state.bookmarks.filter { it.status == BookmarkStatus.Completed },
                    onOpenDetails = onOpenDetails,
                    onRemove = viewModel::removeBookmark,
                )

                else -> DownloadsTab(
                    downloads = state.downloads,
                    onRemove = viewModel::removeDownload,
                    onPlay = onPlayDownload,
                )
            }
        }
    }
}

@Composable
private fun ContinueWatchingTab(
    state: LibraryUiState,
    onOpenDetails: (String, String) -> Unit,
    onRemoveHistory: (WatchHistoryEntity) -> Unit,
    onRemoveBookmark: (BookmarkEntity) -> Unit,
) {
    val watchingBookmarks = state.bookmarks.filter { it.status == BookmarkStatus.Watching }

    if (state.history.isEmpty() && watchingBookmarks.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
        ) {
            EmptyState(
                title = "Nothing in progress",
                message = "Start watching something. Your progress will appear here.",
            )
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (state.history.isNotEmpty()) {
            item {
                SectionTitle(title = "In Progress")
            }
            items(
                items = state.history,
                key = { "history|${it.addonId}|${it.url}|${it.season}|${it.episode}" },
            ) { entry ->
                HistoryCard(
                    entry = entry,
                    onClick = { onOpenDetails(entry.addonId, entry.url) },
                    onRemove = { onRemoveHistory(entry) },
                )
            }
        }

        if (watchingBookmarks.isNotEmpty()) {
            item {
                SectionTitle(
                    title = "Watching",
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            items(
                items = watchingBookmarks,
                key = { "watching|${it.addonId}|${it.url}" },
            ) { bookmark ->
                BookmarkCard(
                    bookmark = bookmark,
                    onClick = { onOpenDetails(bookmark.addonId, bookmark.url) },
                    onRemove = { onRemoveBookmark(bookmark) },
                )
            }
        }
    }
}

@Composable
private fun HistoryCard(
    entry: WatchHistoryEntity,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    val watched = isWatched(entry)
    val fraction = if (watched) 1f else progressFraction(entry.positionMs, entry.durationMs)

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        contentPadding = PaddingValues(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PosterImage(
                url = entry.posterUrl,
                contentDescription = entry.title,
                modifier = Modifier
                    .width(88.dp)
                    .height(56.dp),
                cornerRadius = 10.dp,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = entry.title.ifBlank { "Untitled" },
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (watched) {
                        Spacer(modifier = Modifier.width(6.dp))
                        TagPill(text = "Watched", color = SuccessGreen)
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "${episodeLabel(entry.season, entry.episode)}  •  ${(fraction * 100).toInt()}%",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
                Spacer(modifier = Modifier.height(6.dp))
                ProgressBar(progress = fraction)
            }
            IconButton(onClick = onRemove) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Remove from history",
                    tint = TextSecondary,
                )
            }
        }
    }
}

@Composable
private fun BookmarkCard(
    bookmark: BookmarkEntity,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        contentPadding = PaddingValues(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PosterImage(
                url = bookmark.posterUrl,
                contentDescription = bookmark.title,
                modifier = Modifier
                    .width(66.dp)
                    .height(92.dp),
                cornerRadius = 12.dp,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = bookmark.title.ifBlank { "Untitled" },
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(6.dp))
                TagPill(
                    text = bookmark.status.label,
                    color = when (bookmark.status) {
                        BookmarkStatus.PlanToWatch -> CyanHighlight
                        BookmarkStatus.Watching -> WarningAmber
                        BookmarkStatus.Completed -> SuccessGreen
                    },
                )
            }
            IconButton(onClick = onRemove) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Remove bookmark",
                    tint = TextSecondary,
                )
            }
        }
    }
}

@Composable
private fun BookmarkListTab(
    emptyTitle: String,
    emptyMessage: String,
    bookmarks: List<BookmarkEntity>,
    onOpenDetails: (String, String) -> Unit,
    onRemove: (BookmarkEntity) -> Unit,
) {
    if (bookmarks.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
        ) {
            EmptyState(title = emptyTitle, message = emptyMessage)
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(
            items = bookmarks,
            key = { "${it.addonId}|${it.url}" },
        ) { bookmark ->
            BookmarkCard(
                bookmark = bookmark,
                onClick = { onOpenDetails(bookmark.addonId, bookmark.url) },
                onRemove = { onRemove(bookmark) },
            )
        }
    }
}

@Composable
private fun DownloadsTab(
    downloads: List<DownloadItem>,
    onRemove: (Long) -> Unit,
    onPlay: (DownloadItem) -> Unit,
) {
    if (downloads.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
        ) {
            EmptyState(
                title = "No downloads yet",
                message = "Open a movie or episode, then use the Download MP4 button on the details page or the Download button in the player to save a direct MP4 for offline viewing.",
            )
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(
            items = downloads,
            key = { it.id },
        ) { download ->
            DownloadCard(
                download = download,
                onRemove = { onRemove(download.id) },
                onPlay = { onPlay(download) },
            )
        }
    }
}

@Composable
private fun DownloadCard(
    download: DownloadItem,
    onRemove: () -> Unit,
    onPlay: () -> Unit,
) {
    val statusColor = when (download.status) {
        DownloadStatus.Queued -> CyanHighlight
        DownloadStatus.Running -> PrimaryAccent
        DownloadStatus.Paused -> WarningAmber
        DownloadStatus.Successful -> SuccessGreen
        DownloadStatus.Failed -> ErrorRed
    }
    val active = download.status == DownloadStatus.Queued ||
        download.status == DownloadStatus.Running ||
        download.status == DownloadStatus.Paused

    val canPlay = download.status == DownloadStatus.Successful &&
        !download.localUri.isNullOrBlank()

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = if (canPlay) onPlay else null,
        contentPadding = PaddingValues(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = download.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(5.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TagPill(text = download.status.label, color = statusColor)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${(download.progress * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                    )
                }
            }
            if (canPlay) {
                IconButton(onClick = onPlay) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "Play download offline",
                        tint = CyanHighlight,
                    )
                }
            }
            IconButton(onClick = onRemove) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Remove download",
                    tint = TextSecondary,
                )
            }
        }

        if (active || download.status == DownloadStatus.Successful) {
            Spacer(modifier = Modifier.height(8.dp))
            ProgressBar(progress = if (download.status == DownloadStatus.Successful) 1f else download.progress)
        }

        download.error?.let { message ->
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = ErrorRed,
            )
        }

        download.localUri?.takeIf { it.isNotBlank() && download.status == DownloadStatus.Successful }?.let { uri ->
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Saved as ${uri.substringAfterLast('/').ifBlank { "video.mp4" }} • Tap to play offline",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
