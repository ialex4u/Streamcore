package com.streamcore.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.streamcore.app.data.local.FavoriteEntity
import com.streamcore.app.data.local.HistoryEntity
import com.streamcore.app.data.model.CategorySection
import com.streamcore.app.data.model.MovieSubject
import com.streamcore.app.data.network.OttPlatform
import com.streamcore.app.data.network.TmdbOttService
import com.streamcore.app.ui.components.HairlineDivider
import com.streamcore.app.ui.components.formatTime
import com.streamcore.app.ui.components.StreamBadge
import com.streamcore.app.ui.components.StreamCard
import com.streamcore.app.ui.components.StreamPill
import com.streamcore.app.ui.components.StreamPosterCard
import com.streamcore.app.ui.components.StreamProgressBar
import com.streamcore.app.ui.components.StreamSectionHeader
import com.streamcore.app.ui.theme.Hairline
import com.streamcore.app.ui.theme.LocalStreamAccent
import com.streamcore.app.ui.theme.ObsidianBase
import com.streamcore.app.ui.theme.ObsidianInteractive
import com.streamcore.app.ui.theme.ObsidianSurface
import com.streamcore.app.ui.theme.TabularNumbers
import com.streamcore.app.ui.theme.TextPrimary
import com.streamcore.app.ui.theme.TextSecondary
import com.streamcore.app.ui.theme.TextTertiary
import com.streamcore.app.ui.viewmodel.MovieViewModel
import kotlinx.coroutines.delay

/**
 * StreamCore Home.
 * Full-bleed edge-faded hero carousel, quick Play / My List actions, OTT platform
 * pills, Continue Watching with exact progress, and regional category rows.
 */
@Composable
fun HomeScreen(
    viewModel: MovieViewModel,
    onOpenManageCategories: () -> Unit = {},
    onOpenProfile: () -> Unit = {}
) {
    val trending by viewModel.trendingMovies.collectAsState()
    val categoryMovies by viewModel.categoryMovies.collectAsState()
    val categorySections by viewModel.categorySections.collectAsState()
    val favorites by viewModel.favoritesList.collectAsState()
    val history by viewModel.historyList.collectAsState()
    val selectedCategoryTab = viewModel.selectedCategoryTab

    var selectedPlatform by remember { mutableStateOf<OttPlatform?>(null) }
    var selectedCollection by remember { mutableStateOf<Pair<CategorySection, MovieSubject>?>(null) }
    var selectedCategoryIndex by remember { mutableStateOf(0) }

    val activeCategories = viewModel.activeCategories.collectAsState().value

    val validSections = remember(categorySections) {
        categorySections.filter { sec ->
            sec.items.isNotEmpty() &&
                !sec.type.contains("BANNER", true) &&
                !sec.title.contains("Banner", true) &&
                !sec.type.contains("SPOTLIGHT", true) &&
                !sec.title.contains("Spotlight", true) &&
                !sec.title.contains("Short", true) &&
                !sec.title.contains("Join Us", true) &&
                !sec.title.contains("Watch on TV", true) &&
                !sec.title.contains("Get Free Premium", true) &&
                !sec.title.contains("Diwali", true) &&
                !sec.title.contains("Offer", true) &&
                !sec.type.contains("SINGLE_IMAGE", true)
        }
    }

    val bannerMovies = remember(categorySections, categoryMovies, trending, validSections) {
        val bannerSec = categorySections.firstOrNull {
            it.type.contains("BANNER", true) || it.title.contains("Banner", true) ||
                it.type.contains("SPOTLIGHT", true) || it.title.contains("Spotlight", true)
        }
        val filtered = bannerSec?.items?.filter { b ->
            b.id.isNotBlank() && b.id != "0" &&
                !b.name.contains("Diwali", true) &&
                !b.name.contains("Offer", true) &&
                !b.name.contains("Premium", true) &&
                !b.name.contains("Join", true)
        }.orEmpty()
        when {
            filtered.isNotEmpty() -> filtered
            trending.isNotEmpty() -> trending.take(6)
            categoryMovies.isNotEmpty() -> categoryMovies.take(6)
            validSections.isNotEmpty() -> validSections.first().items.take(6)
            else -> emptyList()
        }
    }

    val continueWatching = remember(history) {
        history.sortedByDescending { it.timestamp }.take(12)
    }

    val regionLabel = remember(viewModel.customCountryIso) {
        when (viewModel.customCountryIso.lowercase()) {
            "in" -> "India"
            "us" -> "United States"
            "gb", "uk" -> "United Kingdom"
            "id" -> "Indonesia"
            "au" -> "Australia"
            "" -> "your region"
            else -> viewModel.customCountryIso.uppercase()
        }
    }

    if (selectedPlatform != null) {
        val platform = selectedPlatform!!
        BackHandler { selectedPlatform = null }
        OttHubScreen(
            platform = platform,
            viewModel = viewModel,
            onBack = { selectedPlatform = null }
        )
        return
    }

    val favoriteIds = remember(favorites) { favorites.map { it.id }.toSet() }
    val accent = LocalStreamAccent.current.color

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBase),
        contentPadding = PaddingValues(bottom = 32.dp)
    ) {
        // ── Category rail ────────────────────────────────────────────────────
        if (activeCategories.isNotEmpty()) {
            item(key = "category_rail") {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp, bottom = 4.dp),
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(activeCategories) { index, (catId, catName) ->
                        StreamPill(
                            text = catName,
                            selected = index == selectedCategoryIndex && selectedCategoryTab == index,
                            onClick = {
                                selectedCategoryIndex = index
                                viewModel.selectedCategoryTab = index
                                viewModel.loadCategoryList(catId)
                            }
                        )
                    }
                }
            }
        }

        // ── Featured hero ────────────────────────────────────────────────────
        item(key = "hero") {
            if (bannerMovies.isNotEmpty()) {
                HeroCarousel(
                    movies = bannerMovies,
                    favoriteIds = favoriteIds,
                    onPlay = { viewModel.selectSubject(it) },
                    onToggleList = { viewModel.toggleFavorite(it) }
                )
            } else if (viewModel.isDashboardLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(320.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = accent, strokeWidth = 2.dp)
                }
            } else {
                StreamCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.Start
                    ) {
                        Icon(
                            imageVector = Icons.Filled.WifiOff,
                            contentDescription = null,
                            tint = TextSecondary,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Nothing loaded yet",
                            color = TextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Check your connection or switch region in Me.",
                            color = TextSecondary,
                            fontSize = 13.sp
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        StreamPill(
                            text = "Retry",
                            onClick = { viewModel.refreshAllTabs(forceNetwork = true) },
                            leading = Icons.Filled.Refresh
                        )
                    }
                }
            }
        }

        // ── OTT platform pills ───────────────────────────────────────────────
        item(key = "ott_pills") {
            Column(modifier = Modifier.padding(top = 6.dp)) {
                StreamSectionHeader(
                    title = "Explore by platform",
                    subtitle = "Curated catalogues, opened in place"
                )
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(TmdbOttService.allPlatforms, key = { it.id }) { platform ->
                        StreamPill(
                            text = platform.name,
                            onClick = { selectedPlatform = platform }
                        )
                    }
                }
            }
        }

        // ── Continue watching ────────────────────────────────────────────────
        if (continueWatching.isNotEmpty()) {
            item(key = "continue_header") {
                Spacer(modifier = Modifier.height(24.dp))
                StreamSectionHeader(
                    title = "Continue watching",
                    subtitle = "Exact progress saved to the millisecond",
                    actionLabel = "History",
                    onAction = onOpenProfile
                )
                Spacer(modifier = Modifier.height(12.dp))
            }
            item(key = "continue_row") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(continueWatching, key = { it.id }) { entry ->
                        ContinueWatchingCard(
                            entry = entry,
                            onClick = { openHistoryEntry(viewModel, entry) }
                        )
                    }
                }
            }
        }

        // ── Regional trending row ────────────────────────────────────────────
        val regional = if (categoryMovies.isNotEmpty()) categoryMovies else validSections.firstOrNull()?.items.orEmpty()
        if (regional.isNotEmpty()) {
            item(key = "regional_header") {
                Spacer(modifier = Modifier.height(26.dp))
                StreamSectionHeader(
                    title = "Trending in $regionLabel",
                    subtitle = "Fresh picks for this region",
                    actionLabel = "Customize",
                    onAction = onOpenManageCategories
                )
                Spacer(modifier = Modifier.height(12.dp))
            }
            item(key = "regional_row") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(regional, key = { "regional_${it.id}" }) { movie ->
                        StreamPosterCard(
                            movie = movie,
                            width = 128.dp,
                            onClick = { viewModel.selectSubject(movie) }
                        )
                    }
                }
            }
        }

        // ── Category rows ────────────────────────────────────────────────────
        itemsIndexed(validSections, key = { _, sec -> "section_${sec.title}_${sec.deepLink}" }) { _, section ->
            Column(modifier = Modifier.padding(top = 26.dp)) {
                StreamSectionHeader(
                    title = section.title.ifBlank { "More to watch" },
                    actionLabel = "See all",
                    onAction = { selectedCollection = section to section.items.first() }
                )
                Spacer(modifier = Modifier.height(12.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(section.items.take(16), key = { "${section.title}_${it.id}" }) { movie ->
                        StreamPosterCard(
                            movie = movie,
                            width = 128.dp,
                            onClick = { viewModel.selectSubject(movie) }
                        )
                    }
                }
            }
        }

        // ── Loading / empty tail ─────────────────────────────────────────────
        if (validSections.isEmpty() && regional.isEmpty() && viewModel.isCategoryLoading) {
            item(key = "loading_tail") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = accent, strokeWidth = 2.dp)
                }
            }
        }

        if (favorites.isNotEmpty()) {
            item(key = "watchlist_header") {
                Spacer(modifier = Modifier.height(26.dp))
                StreamSectionHeader(
                    title = "From your list",
                    subtitle = "${favorites.size} saved title${if (favorites.size == 1) "" else "s"}",
                    actionLabel = "See all",
                    onAction = onOpenProfile
                )
                Spacer(modifier = Modifier.height(12.dp))
            }
            item(key = "watchlist_row") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(favorites, key = { "fav_${it.id}" }) { fav ->
                        StreamPosterCard(
                            movie = fav.asSubject(),
                            width = 128.dp,
                            onClick = { viewModel.selectSubject(fav.asSubject()) }
                        )
                    }
                }
            }
        }
    }

    selectedCollection?.let { (sec, item) ->
        val rawId = Regex("""[?&](?:id|opId|playlistId|rankingListId|categoryType)=([^&]+)""")
            .find(item.deepLink)?.groupValues?.getOrNull(1)
            ?: item.id.ifBlank { sec.rankingListId }
        val kind = when {
            item.deepLink.contains("ranking", true) || sec.cardShape == "RANKED" -> "RANKING"
            item.deepLink.contains("playlist", true) -> "PLAYLIST"
            item.deepLink.contains("/home/category", true) || item.deepLink.contains("categoryType=", true) -> "CATEGORY"
            else -> "COLLECTION"
        }
        MovieBoxCollectionSheet(
            id = rawId,
            kind = kind,
            title = item.name.ifBlank { sec.title },
            fallbackBanner = item.backdrop ?: item.poster,
            viewModel = viewModel,
            onSelectSubject = {
                selectedCollection = null
                viewModel.selectSubject(it)
            },
            onDismiss = { selectedCollection = null }
        )
    }
}

/** Full-bleed hero carousel with edge-faded art and quick actions. */
@Composable
private fun HeroCarousel(
    movies: List<MovieSubject>,
    favoriteIds: Set<String>,
    onPlay: (MovieSubject) -> Unit,
    onToggleList: (MovieSubject) -> Unit
) {
    val accent = LocalStreamAccent.current.color
    val pagerState = rememberPagerState(pageCount = { movies.size })
    val context = LocalContext.current

    LaunchedEffect(movies.size) {
        if (movies.size > 1) {
            while (true) {
                delay(6500)
                val next = (pagerState.currentPage + 1) % movies.size
                pagerState.animateScrollToPage(next)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(452.dp)
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            val hero = movies[page]
            val saved = hero.id in favoriteIds || favoriteIds.any { it.endsWith(hero.id) }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable { onPlay(hero) }
            ) {
                val art = remember(hero.backdrop, hero.poster) {
                    val source = hero.backdrop?.ifBlank { null } ?: hero.poster
                    com.streamcore.app.util.ImageOptimizer.getOptimalUrl(source, 1080)
                }
                AsyncImage(
                    model = coil.request.ImageRequest.Builder(context)
                        .data(art)
                        .crossfade(true)
                        .build(),
                    contentDescription = hero.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                // Edge fade: top vignette, side fades, deep obsidian bottom.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    ObsidianBase.copy(alpha = 0.55f),
                                    Color.Transparent,
                                    Color.Transparent,
                                    ObsidianBase.copy(alpha = 0.72f),
                                    ObsidianBase
                                )
                            )
                        )
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    ObsidianBase.copy(alpha = 0.72f),
                                    Color.Transparent,
                                    Color.Transparent,
                                    ObsidianBase.copy(alpha = 0.35f)
                                )
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 20.dp, end = 20.dp, bottom = 14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!hero.year.isNullOrBlank()) {
                            Text(
                                text = hero.year,
                                color = TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                style = TabularNumbers
                            )
                        }
                        if (!hero.rating.isNullOrBlank() && hero.rating != "0" && hero.rating != "0.0") {
                            Text(
                                text = "★ ${hero.rating}",
                                color = accent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                style = TabularNumbers
                            )
                        }
                        if (hero.isTvShow) {
                            StreamBadge(
                                text = if (hero.totalSeasons > 1) "${hero.totalSeasons} SEASONS" else "SERIES",
                                color = TextSecondary
                            )
                        }
                        hero.genres.firstOrNull()?.takeIf { it.isNotBlank() }?.let { genre ->
                            StreamBadge(text = genre.uppercase(), color = accent)
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = hero.name,
                        color = TextPrimary,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 34.sp,
                        letterSpacing = (-0.6).sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (hero.description.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = hero.description,
                            color = TextSecondary,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = { onPlay(hero) },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accent,
                                contentColor = Color(0xFF101114)
                            ),
                            contentPadding = PaddingValues(horizontal = 22.dp, vertical = 0.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("hero_play")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Play", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Row(
                            modifier = Modifier
                                .height(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(ObsidianInteractive.copy(alpha = 0.85f))
                                .border(1.dp, Hairline, RoundedCornerShape(12.dp))
                                .clickable { onToggleList(hero) }
                                .padding(horizontal = 18.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (saved) Icons.Filled.Check else Icons.Filled.Add,
                                contentDescription = null,
                                tint = if (saved) accent else TextPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (saved) "In My List" else "My List",
                                color = if (saved) accent else TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // Page dots — restrained, accent fills the active dot.
        if (movies.size > 1) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 18.dp, end = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(movies.size.coerceAtMost(8)) { index ->
                    val active = pagerState.currentPage == index
                    Box(
                        modifier = Modifier
                            .size(width = if (active) 18.dp else 5.dp, height = 5.dp)
                            .clip(CircleShape)
                            .background(if (active) accent else Color.White.copy(alpha = 0.28f))
                    )
                }
            }
        }
    }
}

/** Continue Watching card with a 16:9 still and exact progress bar. */
@Composable
private fun ContinueWatchingCard(
    entry: HistoryEntity,
    onClick: () -> Unit
) {
    val accent = LocalStreamAccent.current.color
    val progress = if (entry.totalTime > 0) entry.seeTime.toFloat() / entry.totalTime.toFloat() else 0f
    Column(
        modifier = Modifier
            .width(232.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(14.dp))
                .background(ObsidianInteractive)
                .border(1.dp, Hairline, RoundedCornerShape(14.dp))
        ) {
            AsyncImage(
                model = entry.poster,
                contentDescription = entry.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, ObsidianBase.copy(alpha = 0.72f))
                        )
                    )
            )
            if (entry.isTvShow) {
                StreamBadge(
                    text = "S${entry.season} · E${entry.episode}",
                    color = accent,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                )
            }
            StreamProgressBar(
                progress = progress,
                color = accent,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 10.dp, vertical = 10.dp)
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = entry.name,
            color = TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = "${formatTime(entry.seeTime)} / ${formatTime(entry.totalTime)}",
            color = TextTertiary,
            fontSize = 11.sp,
            style = TabularNumbers,
            maxLines = 1
        )
    }
}

private fun openHistoryEntry(viewModel: MovieViewModel, entry: HistoryEntity) {
    val subject = MovieSubject(
        id = entry.subjectId,
        name = entry.name,
        poster = entry.poster,
        isTvShow = entry.isTvShow
    )
    viewModel.selectSubject(subject)
    if (!entry.isTvShow) {
        viewModel.selectMovieDirect()
    }
}

private fun FavoriteEntity.asSubject(): MovieSubject = MovieSubject(
    id = id,
    name = name,
    poster = poster,
    isTvShow = isTvShow,
    rating = rating,
    year = year
)
