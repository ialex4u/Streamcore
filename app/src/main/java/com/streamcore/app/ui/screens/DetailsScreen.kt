package com.streamcore.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.streamcore.app.data.BookmarkEntity
import com.streamcore.app.data.BookmarkStatus
import com.streamcore.app.data.WatchHistoryEntity
import com.streamcore.app.engine.EpisodeItem
import com.streamcore.app.engine.MediaDetails
import com.streamcore.app.ui.components.EmptyState
import com.streamcore.app.ui.components.GlassCard
import com.streamcore.app.ui.components.LoadingCard
import com.streamcore.app.ui.components.NoticeCard
import com.streamcore.app.ui.components.PosterImage
import com.streamcore.app.ui.components.ProgressBar
import com.streamcore.app.ui.components.TagPill
import com.streamcore.app.ui.components.episodeLabel
import com.streamcore.app.ui.components.isWatched
import com.streamcore.app.ui.components.progressFraction
import com.streamcore.app.ui.components.seasonLabel
import com.streamcore.app.ui.components.typeLabel
import com.streamcore.app.ui.theme.CyanHighlight
import com.streamcore.app.ui.theme.ErrorRed
import com.streamcore.app.ui.theme.GlassSurface
import com.streamcore.app.ui.theme.OledBackground
import com.streamcore.app.ui.theme.OutlineColor
import com.streamcore.app.ui.theme.PrimaryAccent
import com.streamcore.app.ui.theme.SuccessGreen
import com.streamcore.app.ui.theme.TextPrimary
import com.streamcore.app.ui.theme.TextSecondary
import com.streamcore.app.ui.theme.WarningAmber

@Composable
fun DetailsScreen(
    addonId: String,
    mediaUrl: String,
    onBack: () -> Unit,
    onPlay: (
        addonId: String,
        episodeData: String,
        title: String,
        mediaUrl: String,
        season: Int,
        episode: Int,
    ) -> Unit,
    viewModel: DetailsViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    val details = state.details

    LaunchedEffect(addonId, mediaUrl) {
        viewModel.load(addonId, mediaUrl)
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            if (event is DetailsEvent.OpenPlayer) {
                onPlay(
                    event.addonId,
                    event.episodeData,
                    event.title,
                    event.mediaUrl,
                    event.season,
                    event.episode,
                )
            }
        }
    }

    val seasons = remember(details?.episodes) {
        details?.episodes?.map { it.season ?: 0 }?.distinct()?.sorted().orEmpty()
    }
    val selectedSeason = state.selectedSeason ?: seasons.firstOrNull() ?: 0
    val episodes = remember(details?.episodes, selectedSeason) {
        details?.episodes?.filter { (it.season ?: 0) == selectedSeason }.orEmpty()
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(OledBackground),
        contentPadding = PaddingValues(bottom = 36.dp),
    ) {
        item {
            DetailsHeader(
                details = details,
                addonName = state.addon?.name.orEmpty(),
                bookmark = state.bookmark,
                onBack = onBack,
                onSetStatus = viewModel::setBookmarkStatus,
                onRemoveBookmark = viewModel::removeBookmark,
            )
        }

        if (state.isLoading) {
            item {
                LoadingCard(
                    text = "Loading details…",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }

        state.error?.let { message ->
            item {
                DetailsErrorCard(
                    message = message,
                    onRetry = viewModel::retry,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }
        }

        state.linkError?.let { message ->
            item {
                NoticeCard(
                    message = message,
                    isError = true,
                    onDismiss = viewModel::clearLinkError,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }

        state.downloadNotice?.let { message ->
            item {
                NoticeCard(
                    message = message,
                    isError = false,
                    onDismiss = viewModel::clearDownloadNotice,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }

        state.downloadError?.let { message ->
            item {
                NoticeCard(
                    message = message,
                    isError = true,
                    onDismiss = viewModel::clearDownloadNotice,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }

        if (details != null) {
            if (details.synopsis.isNotBlank()) {
                item {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        Text(
                            text = "Synopsis",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = details.synopsis,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                    }
                }
            }

            if (details.episodes.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = viewModel::downloadFirstPlayable,
                            enabled = state.downloadingEpisodeKey == null,
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, PrimaryAccent.copy(alpha = 0.65f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            if (state.downloadingEpisodeKey != null) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    color = PrimaryAccent,
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (state.downloadingEpisodeKey != null) {
                                    "Preparing download…"
                                } else {
                                    "Download MP4"
                                },
                            )
                        }
                    }
                }

                item {
                    SeasonTabs(
                        seasons = seasons,
                        selected = selectedSeason,
                        onSelect = viewModel::selectSeason,
                        modifier = Modifier.padding(top = 4.dp, bottom = 6.dp),
                    )
                }

                items(episodes) { episode ->
                    val history = state.history.firstOrNull { entry ->
                        entry.season == (episode.season ?: 0) &&
                            entry.episode == (episode.episode ?: 0)
                    }
                    EpisodeRow(
                        episode = episode,
                        history = history,
                        isResolving = state.resolvingEpisodeKey == resolvingKey(episode),
                        onClick = { viewModel.resolveAndPlay(episode) },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 5.dp),
                    )
                }
            } else {
                item {
                    EmptyState(
                        title = "No episodes listed",
                        message = "This add-on returned details without an episode list.",
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailsHeader(
    details: MediaDetails?,
    addonName: String,
    bookmark: BookmarkEntity?,
    onBack: () -> Unit,
    onSetStatus: (BookmarkStatus) -> Unit,
    onRemoveBookmark: () -> Unit,
) {
    val backdrop = details?.backdropUrl?.takeIf { it.isNotBlank() }
        ?: details?.posterUrl.orEmpty()
    val context = LocalPlatformContext.current

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(if (details != null) 340.dp else 150.dp)
            .background(GlassSurface),
    ) {
        if (backdrop.isNotBlank()) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(backdrop)
                    .crossfade(true)
                    .build(),
                contentDescription = details?.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .blur(22.dp),
            )
        }
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Black.copy(alpha = 0.25f),
                            OledBackground.copy(alpha = 0.55f),
                            OledBackground,
                        ),
                    ),
                ),
        )

        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onBack),
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.45f),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = TextPrimary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = addonName.ifBlank { "Details" },
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.38f))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                style = MaterialTheme.typography.labelLarge,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (details != null) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                PosterImage(
                    url = details.posterUrl,
                    contentDescription = details.title,
                    modifier = Modifier
                        .width(110.dp)
                        .height(165.dp),
                    cornerRadius = 18.dp,
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = details.title.ifBlank { "Untitled" },
                        style = MaterialTheme.typography.headlineMedium,
                        color = TextPrimary,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TagPill(text = typeLabel(details.type))
                        details.year?.let { year ->
                            TagPill(text = year.toString(), color = TextSecondary)
                        }
                        details.rating?.let { rating ->
                            TagPill(text = "★ ${"%.1f".format(rating)}", color = WarningAmber)
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    BookmarkStatusControl(
                        bookmark = bookmark,
                        onSetStatus = onSetStatus,
                        onRemove = onRemoveBookmark,
                    )
                }
            }
        }
    }
}

@Composable
private fun BookmarkStatusControl(
    bookmark: BookmarkEntity?,
    onSetStatus: (BookmarkStatus) -> Unit,
    onRemove: () -> Unit,
) {
    if (bookmark == null) {
        OutlinedButton(
            onClick = { onSetStatus(BookmarkStatus.PlanToWatch) },
            shape = RoundedCornerShape(50),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        ) {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(text = "Add to My List")
        }
    } else {
        var expanded by remember { mutableStateOf(false) }
        Box {
            OutlinedButton(
                onClick = { expanded = true },
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, PrimaryAccent.copy(alpha = 0.75f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(text = bookmark.status.label)
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.Default.ArrowDropDown,
                    contentDescription = "Change bookmark status",
                    modifier = Modifier.size(20.dp),
                )
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
            ) {
                BookmarkStatus.entries.forEach { status ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = status.label,
                                color = if (status == bookmark.status) CyanHighlight else TextPrimary,
                            )
                        },
                        onClick = {
                            expanded = false
                            onSetStatus(status)
                        },
                        leadingIcon = {
                            if (status == bookmark.status) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = CyanHighlight,
                                    modifier = Modifier.size(18.dp),
                                )
                            } else {
                                Spacer(modifier = Modifier.size(18.dp))
                            }
                        },
                    )
                }
                HorizontalDivider(color = OutlineColor)
                DropdownMenuItem(
                    text = { Text(text = "Remove from My List", color = ErrorRed) },
                    onClick = {
                        expanded = false
                        onRemove()
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = null,
                            tint = ErrorRed,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun SeasonTabs(
    seasons: List<Int>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(seasons) { season ->
            val isSelected = season == selected
            FilterChip(
                selected = isSelected,
                onClick = { onSelect(season) },
                label = { Text(text = seasonLabel(season)) },
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = GlassSurface,
                    labelColor = TextSecondary,
                    selectedContainerColor = PrimaryAccent,
                    selectedLabelColor = Color.White,
                ),
            )
        }
    }
}

@Composable
private fun EpisodeRow(
    episode: EpisodeItem,
    history: WatchHistoryEntity?,
    isResolving: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val watched = history != null && isWatched(history)
    val fraction = when {
        history == null -> 0f
        watched -> 1f
        else -> progressFraction(history.positionMs, history.durationMs)
    }

    GlassCard(
        modifier = modifier.fillMaxWidth(),
        onClick = if (isResolving) null else onClick,
        contentPadding = PaddingValues(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PosterImage(
                url = episode.posterUrl,
                contentDescription = episode.name,
                modifier = Modifier
                    .width(92.dp)
                    .height(58.dp),
                cornerRadius = 10.dp,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = episodeLabel(episode.season, episode.episode),
                    style = MaterialTheme.typography.labelSmall,
                    color = CyanHighlight,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = episode.name.ifBlank { "Episode" },
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (history != null && !watched && history.positionMs > 0L) {
                    Spacer(modifier = Modifier.height(6.dp))
                    ProgressBar(progress = fraction)
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            when {
                isResolving -> {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        color = PrimaryAccent,
                        strokeWidth = 2.dp,
                    )
                }

                watched -> {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = "Watched",
                        tint = SuccessGreen,
                        modifier = Modifier.size(26.dp),
                    )
                }

                else -> {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "Play episode",
                        tint = TextPrimary,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailsErrorCard(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GlassCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Could not load details",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
            TextButton(onClick = onRetry) {
                Text(text = "Retry", color = CyanHighlight)
            }
        }
    }
}

private fun resolvingKey(episode: EpisodeItem): String =
    "${episode.season ?: 0}:${episode.episode ?: 0}:${episode.id}:${episode.data}"
