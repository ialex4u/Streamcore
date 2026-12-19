package com.streamcore.app.ui.screens

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.streamcore.app.data.InstalledAddonEntity
import com.streamcore.app.data.WatchHistoryEntity
import com.streamcore.app.engine.HomeSection
import com.streamcore.app.engine.MediaItem
import com.streamcore.app.ui.components.EmptyState
import com.streamcore.app.ui.components.GlassCard
import com.streamcore.app.ui.components.LoadingCard
import com.streamcore.app.ui.components.MediaCard
import com.streamcore.app.ui.components.PosterImage
import com.streamcore.app.ui.components.ProgressBar
import com.streamcore.app.ui.components.SectionTitle
import com.streamcore.app.ui.components.TagPill
import com.streamcore.app.ui.components.episodeLabel
import com.streamcore.app.ui.components.isWatched
import com.streamcore.app.ui.components.progressFraction
import com.streamcore.app.ui.components.typeLabel
import com.streamcore.app.ui.theme.CyanHighlight
import com.streamcore.app.ui.theme.GlassSurface
import com.streamcore.app.ui.theme.OledBackground
import com.streamcore.app.ui.theme.PrimaryAccent
import com.streamcore.app.ui.theme.SuccessGreen
import com.streamcore.app.ui.theme.TextPrimary
import com.streamcore.app.ui.theme.TextSecondary
import com.streamcore.app.ui.theme.WarningAmber
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(
    onOpenDetails: (addonId: String, mediaUrl: String) -> Unit,
    onPlay: (addonId: String, mediaUrl: String, title: String) -> Unit,
    onOpenExtensions: () -> Unit,
    viewModel: HomeViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    val activeAddon = state.activeAddon
    val heroItems = remember(state.sections) {
        state.sections
            .flatMap { it.items }
            .filter { it.url.isNotBlank() }
            .distinctBy { it.url }
            .take(5)
    }
    val nonEmptySections = state.sections.filter { it.items.isNotEmpty() }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(OledBackground),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item {
            HomeHeader(
                activeAddonName = activeAddon?.name,
                onRefresh = viewModel::refresh,
            )
        }

        if (state.installedAddons.any { it.isEnabled }) {
            item {
                ProviderSwitcher(
                    addons = state.installedAddons,
                    activeAddon = activeAddon,
                    onSelect = viewModel::selectAddon,
                )
            }
        }

        if (state.installedAddons.isEmpty()) {
            item {
                OnboardingCard(onOpenExtensions = onOpenExtensions)
            }
        } else if (activeAddon == null) {
            item {
                EmptyState(
                    title = "No enabled add-ons",
                    message = "Enable an installed add-on in Extensions, or install a new one from a repository.",
                    actionLabel = "Open Extensions",
                    onAction = onOpenExtensions,
                )
            }
        } else {
            if (heroItems.isNotEmpty()) {
                item {
                    HeroBanner(
                        items = heroItems,
                        bookmarkedKeys = state.bookmarkedKeys,
                        onPlay = { item ->
                            onPlay(
                                item.addonId.ifBlank { activeAddon.id },
                                item.url,
                                item.title,
                            )
                        },
                        onToggleBookmark = viewModel::toggleBookmark,
                    )
                }
            }

            if (state.continueWatching.isNotEmpty()) {
                item {
                    ContinueWatchingRow(
                        history = state.continueWatching,
                        onOpenDetails = onOpenDetails,
                    )
                }
            }

            if (state.isLoading) {
                item {
                    LoadingCard(text = "Loading ${activeAddon.name}…")
                }
            }

            state.error?.let { message ->
                item {
                    HomeErrorCard(message = message, onRetry = viewModel::refresh)
                }
            }

            items(nonEmptySections) { section ->
                SectionCarousel(
                    section = section,
                    fallbackAddonId = activeAddon.id,
                    onOpenDetails = onOpenDetails,
                )
            }

            if (!state.isLoading && state.error == null && nonEmptySections.isEmpty()) {
                item {
                    EmptyState(
                        title = "Nothing here yet",
                        message = "${activeAddon.name} returned an empty home page. Try another add-on or refresh.",
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeHeader(
    activeAddonName: String?,
    onRefresh: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "StreamCore",
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary,
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = activeAddonName?.takeIf { it.isNotBlank() }?.let { "Browsing $it" }
                    ?: "Your add-ons, one dark cinema.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onRefresh) {
            Icon(
                imageVector = Icons.Default.Refresh,
                contentDescription = "Refresh home",
                tint = CyanHighlight,
            )
        }
    }
}

@Composable
private fun ProviderSwitcher(
    addons: List<InstalledAddonEntity>,
    activeAddon: InstalledAddonEntity?,
    onSelect: (String) -> Unit,
) {
    val enabled = addons.filter { it.isEnabled }
    if (enabled.isEmpty()) return

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(50),
        color = GlassSurface.copy(alpha = 0.95f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
        shadowElevation = 8.dp,
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            enabled.forEach { addon ->
                val selected = addon.id == activeAddon?.id
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable { onSelect(addon.id) },
                    shape = RoundedCornerShape(50),
                    color = if (selected) PrimaryAccent else Color.Transparent,
                    contentColor = if (selected) Color.White else TextSecondary,
                ) {
                    Text(
                        text = addon.name.ifBlank { addon.id },
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun OnboardingCard(onOpenExtensions: () -> Unit) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(24.dp),
    ) {
        TagPill(text = "GET STARTED")
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "Welcome to StreamCore",
            style = MaterialTheme.typography.headlineMedium,
            color = TextPrimary,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Add a community repository to install your first add-on. Your catalog and home page appear here.",
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
        )
        Spacer(modifier = Modifier.height(18.dp))
        Button(
            onClick = onOpenExtensions,
            shape = RoundedCornerShape(50),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 11.dp),
        ) {
            Icon(imageVector = Icons.Default.Add, contentDescription = null)
            Spacer(modifier = Modifier.width(6.dp))
            Text(text = "Open Extensions")
        }
    }
}

@Composable
private fun HeroBanner(
    items: List<MediaItem>,
    bookmarkedKeys: Set<String>,
    onPlay: (MediaItem) -> Unit,
    onToggleBookmark: (MediaItem) -> Unit,
) {
    if (items.isEmpty()) return

    var index by remember(items) { mutableIntStateOf(0) }
    val currentIndex = index.coerceIn(0, items.lastIndex)
    val currentItem = items[currentIndex]
    val context = LocalPlatformContext.current

    LaunchedEffect(items) {
        if (items.size > 1) {
            while (true) {
                delay(5_000L)
                index = (index.coerceIn(0, items.lastIndex) + 1) % items.size
            }
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Crossfade(targetState = currentItem, label = "hero-banner") { hero ->
            val heroBookmarked = bookmarkKey(hero.url, hero.addonId) in bookmarkedKeys
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(370.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(GlassSurface),
            ) {
                if (hero.posterUrl.isNotBlank()) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(hero.posterUrl)
                            .crossfade(true)
                            .build(),
                        contentDescription = hero.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize(),
                    )
                }
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Black.copy(alpha = 0.08f),
                                    OledBackground.copy(alpha = 0.55f),
                                    OledBackground.copy(alpha = 0.98f),
                                ),
                            ),
                        ),
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.horizontalGradient(
                                listOf(OledBackground.copy(alpha = 0.8f), Color.Transparent),
                            ),
                        ),
                )

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(20.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TagPill(text = typeLabel(hero.type))
                        hero.year?.let { year ->
                            TagPill(text = year.toString(), color = TextSecondary)
                        }
                        hero.rating?.let { rating ->
                            TagPill(text = "★ ${"%.1f".format(rating)}", color = WarningAmber)
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = hero.title.ifBlank { "Untitled" },
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { onPlay(hero) },
                            shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = "Play")
                        }
                        OutlinedButton(
                            onClick = { onToggleBookmark(hero) },
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.26f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        ) {
                            Icon(
                                imageVector = if (heroBookmarked) Icons.Default.Check else Icons.Default.Add,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = if (heroBookmarked) "In My List" else "My List")
                        }
                    }
                }
            }
        }

        if (items.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items.indices.forEach { dotIndex ->
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 3.dp)
                            .size(width = if (dotIndex == currentIndex) 18.dp else 6.dp, height = 6.dp)
                            .clip(RoundedCornerShape(50))
                            .background(
                                if (dotIndex == currentIndex) CyanHighlight else Color.White.copy(alpha = 0.2f),
                            ),
                    )
                }
            }
        }
    }
}

@Composable
private fun ContinueWatchingRow(
    history: List<WatchHistoryEntity>,
    onOpenDetails: (String, String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle(title = "Continue Watching")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(
                items = history,
                key = { "${it.addonId}|${it.url}|${it.season}|${it.episode}" },
            ) { entry ->
                Column(
                    modifier = Modifier
                        .width(220.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { onOpenDetails(entry.addonId, entry.url) },
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(124.dp),
                    ) {
                        PosterImage(
                            url = entry.posterUrl,
                            contentDescription = entry.title,
                            modifier = Modifier.fillMaxSize(),
                            cornerRadius = 16.dp,
                        )
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)),
                                    ),
                                ),
                        )
                        TagPill(
                            text = episodeLabel(entry.season, entry.episode),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(8.dp),
                        )
                        if (isWatched(entry)) {
                            TagPill(
                                text = "Watched",
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(8.dp),
                                color = SuccessGreen,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = entry.title.ifBlank { "Untitled" },
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    ProgressBar(
                        progress = if (isWatched(entry)) {
                            1f
                        } else {
                            progressFraction(entry.positionMs, entry.durationMs)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionCarousel(
    section: HomeSection,
    fallbackAddonId: String,
    onOpenDetails: (String, String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle(title = section.title.ifBlank { "More to watch" })
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(section.items) { item ->
                MediaCard(
                    item = item,
                    onClick = {
                        onOpenDetails(
                            item.addonId.ifBlank { fallbackAddonId },
                            item.url,
                        )
                    },
                    modifier = Modifier.width(132.dp),
                )
            }
        }
    }
}

@Composable
private fun HomeErrorCard(
    message: String,
    onRetry: () -> Unit,
) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Could not load this add-on",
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
