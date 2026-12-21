package com.streamcore.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamcore.app.data.model.MovieSubject
import com.streamcore.app.ui.components.StreamChip
import com.streamcore.app.ui.components.StreamPill
import com.streamcore.app.ui.components.StreamPosterCard
import com.streamcore.app.ui.components.StreamSectionHeader
import com.streamcore.app.ui.theme.Hairline
import com.streamcore.app.ui.theme.LocalStreamAccent
import com.streamcore.app.ui.theme.ObsidianBase
import com.streamcore.app.ui.theme.ObsidianInteractive
import com.streamcore.app.ui.theme.TabularNumbers
import com.streamcore.app.ui.theme.TextPrimary
import com.streamcore.app.ui.theme.TextSecondary
import com.streamcore.app.ui.theme.TextTertiary
import com.streamcore.app.ui.viewmodel.MovieViewModel
import kotlinx.coroutines.flow.distinctUntilChanged

private enum class SortMode(val label: String) {
    DEFAULT("Default"),
    LATEST("Latest"),
    RATING("Rating"),
    MOST_VIEWED("Most Viewed")
}

private data class RegionOption(val label: String, val mcc: String, val iso: String)

private val regionOptions = listOf(
    RegionOption("India", "40401", "in"),
    RegionOption("United States", "90101", "us"),
    RegionOption("UK", "90101", "gb"),
    RegionOption("Indonesia", "51010", "id"),
    RegionOption("Global", "50501", "au")
)

/**
 * StreamCore Find.
 * Instant search with trending chips, filmography jump-offs, reactive filter
 * chips (Type, Genre, Region, Language, Year) and a working Sort selector that
 * reorders the grid immediately on every tap.
 */
@Composable
fun SearchScreen(viewModel: MovieViewModel) {
    val results by viewModel.searchResults.collectAsState()
    val suggestions by viewModel.searchSuggestions.collectAsState()
    val isSearching = viewModel.isSearching
    val accent = LocalStreamAccent.current.color
    val focusManager = LocalFocusManager.current
    val gridState = rememberLazyGridState()

    var query by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf("All") }
    var selectedGenre by remember { mutableStateOf("All") }
    var selectedRegion by remember { mutableStateOf<String?>(null) }
    var selectedLanguage by remember { mutableStateOf("All") }
    var selectedYear by remember { mutableStateOf("All") }
    var sortMode by remember { mutableStateOf(SortMode.DEFAULT) }

    LaunchedEffect(Unit) {
        viewModel.loadSearchSuggestions(null)
    }

    // Load next page when the user reaches the end of the grid.
    val shouldLoadMore by remember {
        derivedStateOf {
            val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            val total = gridState.layoutInfo.totalItemsCount
            total > 0 && lastVisible >= total - 4
        }
    }
    LaunchedEffect(gridState) {
        snapshotFlow { shouldLoadMore }
            .distinctUntilChanged()
            .collect { load ->
                if (load && viewModel.canSearchLoadMore && !viewModel.isSearchLoadingMore && query.isNotBlank()) {
                    viewModel.loadMoreSearchResults()
                }
            }
    }

    val genres = remember(results) {
        results.flatMap { it.genres }.filter { it.isNotBlank() }.distinct().take(10)
    }
    val languages = remember(results) {
        results.flatMap { it.dubs }.filter { it.isNotBlank() }.distinct().take(8)
    }
    val years = remember(results) {
        results.mapNotNull { it.year?.take(4)?.toIntOrNull() }.distinct().sortedDescending().take(8)
    }
    val castNames = remember(results) {
        results.take(6).flatMap { it.cast }.map { it.name }.filter { it.isNotBlank() }.distinct().take(10)
    }

    val filtered = remember(results, selectedType, selectedGenre, selectedLanguage, selectedYear, sortMode) {
        var list = results
        when (selectedType) {
            "Movies" -> list = list.filter { !it.isTvShow }
            "Series" -> list = list.filter { it.isTvShow }
        }
        if (selectedGenre != "All") {
            list = list.filter { sub -> sub.genres.any { it.equals(selectedGenre, true) } }
        }
        if (selectedLanguage != "All") {
            list = list.filter { sub -> sub.dubs.any { it.equals(selectedLanguage, true) } }
        }
        if (selectedYear != "All") {
            list = list.filter { sub -> sub.year?.startsWith(selectedYear) == true }
        }
        when (sortMode) {
            SortMode.DEFAULT -> list
            SortMode.LATEST -> list.sortedByDescending { it.year?.take(4)?.toIntOrNull() ?: 0 }
            SortMode.RATING -> list.sortedByDescending { it.rating?.toFloatOrNull() ?: 0f }
            SortMode.MOST_VIEWED -> list.sortedWith(
                compareByDescending<MovieSubject> { it.rating?.toFloatOrNull() ?: 0f }
                    .thenByDescending { it.year?.take(4)?.toIntOrNull() ?: 0 }
            )
        }
    }

    val trendingChips = remember(suggestions) {
        suggestions.filter { it.isNotBlank() }.take(10).ifEmpty {
            listOf("Action", "Thriller", "Comedy", "Drama", "Sci-Fi", "Animation", "2025", "Hindi")
        }
    }

    fun runSearch(text: String) {
        query = text
        viewModel.searchMovies(text, immediate = true)
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 118.dp),
        state = gridState,
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBase),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 36.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // ── Title + search bar ───────────────────────────────────────────────
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Text(
                    text = "Find",
                    color = TextPrimary,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.5).sp
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(ObsidianInteractive)
                        .border(1.dp, Hairline, RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = null,
                        tint = TextTertiary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (query.isEmpty()) {
                            Text(
                                text = "Search movies, series, anime…",
                                color = TextTertiary,
                                fontSize = 15.sp
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { value ->
                                query = value
                                if (value.isBlank()) {
                                    selectedGenre = "All"
                                    selectedLanguage = "All"
                                    selectedYear = "All"
                                    selectedType = "All"
                                }
                                viewModel.searchMovies(value)
                            },
                            singleLine = true,
                            textStyle = TextStyle(color = TextPrimary, fontSize = 15.sp),
                            cursorBrush = SolidColor(accent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = {
                                focusManager.clearFocus()
                                viewModel.searchMovies(query, immediate = true)
                            }),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("search_input")
                        )
                    }
                    if (query.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .clickable {
                                    query = ""
                                    viewModel.searchMovies("")
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Clear search",
                                tint = TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }

        // ── Trending chips (when idle) ───────────────────────────────────────
        if (query.isBlank()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    StreamSectionHeader(
                        title = "Trending searches",
                        subtitle = "Tap a chip to start exploring",
                        modifier = Modifier.padding(horizontal = 0.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(trendingChips) { term ->
                            StreamChip(
                                text = term,
                                onClick = { runSearch(term) }
                            )
                        }
                    }
                }
            }
        }

        if (query.isNotBlank()) {
            // ── Type ─────────────────────────────────────────────────────────
            item(span = { GridItemSpan(maxLineSpan) }) {
                FilterRow(
                    label = "Type",
                    options = listOf("All", "Movies", "Series"),
                    selected = selectedType,
                    onSelect = { selectedType = it }
                )
            }

            // ── Genre ────────────────────────────────────────────────────────
            if (genres.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    FilterRow(
                        label = "Genre",
                        options = listOf("All") + genres,
                        selected = selectedGenre,
                        onSelect = { selectedGenre = it }
                    )
                }
            }

            // ── Region ───────────────────────────────────────────────────────
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    Text(
                        text = "Region",
                        color = TextTertiary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(regionOptions) { region ->
                            StreamChip(
                                text = region.label,
                                selected = selectedRegion == region.label,
                                onClick = {
                                    selectedRegion = region.label
                                    viewModel.applyCustomSandbox(region.mcc, region.iso)
                                    if (query.isNotBlank()) {
                                        viewModel.searchMovies(query, immediate = true)
                                    }
                                }
                            )
                        }
                    }
                }
            }

            // ── Language ─────────────────────────────────────────────────────
            if (languages.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    FilterRow(
                        label = "Language",
                        options = listOf("All") + languages,
                        selected = selectedLanguage,
                        onSelect = { selectedLanguage = it }
                    )
                }
            }

            // ── Year ─────────────────────────────────────────────────────────
            if (years.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    FilterRow(
                        label = "Year",
                        options = listOf("All") + years.map { it.toString() },
                        selected = selectedYear,
                        onSelect = { selectedYear = it }
                    )
                }
            }

            // ── Sort ─────────────────────────────────────────────────────────
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Sort",
                            color = TextTertiary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        Text(
                            text = "${filtered.size} title${if (filtered.size == 1) "" else "s"}",
                            color = TextTertiary,
                            fontSize = 12.sp,
                            style = TabularNumbers
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(SortMode.entries.toList()) { mode ->
                            StreamPill(
                                text = mode.label,
                                selected = sortMode == mode,
                                onClick = { sortMode = mode }
                            )
                        }
                    }
                }
            }

            // ── Cast & crew filmography jump-offs ────────────────────────────
            if (castNames.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column {
                        Text(
                            text = "Cast & crew",
                            color = TextTertiary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(castNames) { person ->
                                StreamChip(
                                    text = person,
                                    onClick = { runSearch(person) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // ── Loading state ────────────────────────────────────────────────────
        if (isSearching && results.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = accent, strokeWidth = 2.dp)
                }
            }
        }

        // ── Empty state ──────────────────────────────────────────────────────
        if (query.isNotBlank() && !isSearching && filtered.isEmpty() && results.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 40.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "No titles match these filters",
                        color = TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Clear a chip or try another keyword.",
                        color = TextSecondary,
                        fontSize = 13.sp
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    StreamPill(
                        text = "Reset filters",
                        onClick = {
                            selectedType = "All"
                            selectedGenre = "All"
                            selectedLanguage = "All"
                            selectedYear = "All"
                            sortMode = SortMode.DEFAULT
                        }
                    )
                }
            }
        }

        if (query.isNotBlank() && !isSearching && results.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = null,
                        tint = TextTertiary,
                        modifier = Modifier.size(34.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "No results for \"$query\"",
                        color = TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Check the spelling or try a regional keyword.",
                        color = TextSecondary,
                        fontSize = 13.sp
                    )
                }
            }
        }

        // ── Result grid ──────────────────────────────────────────────────────
        items(filtered, key = { it.id }) { movie ->
            StreamPosterCard(
                movie = movie,
                onClick = { viewModel.selectSubject(movie) },
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (viewModel.isSearchLoadingMore) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        color = accent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun FilterRow(
    label: String,
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit
) {
    Column {
        Text(
            text = label,
            color = TextTertiary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
        Spacer(modifier = Modifier.height(8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(options) { option ->
                StreamChip(
                    text = option,
                    selected = selected == option,
                    onClick = { onSelect(option) }
                )
            }
        }
    }
}
