package com.streamcore.app.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.streamcore.app.engine.MediaItem
import com.streamcore.app.ui.components.EmptyState
import com.streamcore.app.ui.components.MediaCard
import com.streamcore.app.ui.components.typeLabel
import com.streamcore.app.ui.theme.CyanHighlight
import com.streamcore.app.ui.theme.GlassSurface
import com.streamcore.app.ui.theme.GoldRating
import com.streamcore.app.ui.theme.OledBackground
import com.streamcore.app.ui.theme.OutlineColor
import com.streamcore.app.ui.theme.PrimaryAccent
import com.streamcore.app.ui.theme.TextPrimary
import com.streamcore.app.ui.theme.TextSecondary

private val typeFilters = listOf("All Type", "Movies", "TV Shows", "Anime")
private val genreFilters = listOf("All Genre", "Action", "Comedy", "Thriller", "Drama", "Sci-Fi", "Romance", "Horror")
private val platformFilters = listOf("All Platform", "Netflix", "JioHotstar", "Z5", "Prime Video", "SonyLIV")
private val languageFilters = listOf("All", "Hindi", "English", "Tamil", "Telugu", "Malayalam", "Kannada")
private val regionFilters = listOf("All", "India", "United States", "Korea", "Japan")
private val releasedFilters = listOf("All", "2026", "2025", "2024", "2023 & Older")
private val sortOptions = listOf("Default", "Latest", "Most Viewed", "Rating")

@Composable
fun FindScreen(
    onOpenDetails: (addonId: String, mediaUrl: String) -> Unit,
    viewModel: SearchViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    val filteredItems by viewModel.filteredAndSortedItems.collectAsState()
    var sortExpanded by remember { mutableStateOf(false) }
    var showMore by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(OledBackground)
            .padding(horizontal = 12.dp),
    ) {
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedTextField(
            value = state.query,
            onValueChange = viewModel::setQuery,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(text = "Search movies, shows, anime...") },
            leadingIcon = { Icon(imageVector = Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(24.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = PrimaryAccent,
                unfocusedBorderColor = OutlineColor,
                focusedContainerColor = GlassSurface,
                unfocusedContainerColor = GlassSurface,
                cursorColor = CyanHighlight,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
                focusedPlaceholderColor = TextSecondary,
                unfocusedPlaceholderColor = TextSecondary,
            ),
        )
        Spacer(modifier = Modifier.height(8.dp))

        FilterChipRow(items = typeFilters, selected = state.typeFilterLabel) { value ->
            viewModel.setTypeFilterLabel(value)
            val tvType = when (value) { "Movies" -> com.streamcore.app.engine.TvType.Movie; "TV Shows" -> com.streamcore.app.engine.TvType.TvSeries; "Anime" -> com.streamcore.app.engine.TvType.Anime; else -> null }
            viewModel.setFilter(tvType)
        }
        FilterChipRow(items = genreFilters, selected = state.genreFilter) { value ->
            viewModel.setGenreFilter(value)
        }
        if (showMore) {
            FilterChipRow(items = platformFilters, selected = state.platformFilter) { value ->
                viewModel.setPlatformFilter(value)
            }
            FilterChipRow(items = languageFilters, selected = state.languageFilter) { value ->
                viewModel.setLanguageFilter(value)
            }
            FilterChipRow(items = regionFilters, selected = state.regionFilter) { value ->
                viewModel.setRegionFilter(value)
            }
            FilterChipRow(items = releasedFilters, selected = state.releasedFilter) { value ->
                viewModel.setReleasedFilter(value)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = { showMore = !showMore }) {
                Text(
                    text = if (showMore) "Less Filters" else "More Filters",
                    color = PrimaryAccent,
                )
            }
            Box {
                TextButton(onClick = { sortExpanded = true }) {
                    Text(text = "Sort: ${state.sortOption}", color = TextPrimary)
                }
                DropdownMenu(expanded = sortExpanded, onDismissRequest = { sortExpanded = false }) {
                    sortOptions.forEach { opt ->
                        DropdownMenuItem(
                            text = { Text(opt) },
                            onClick = {
                                viewModel.setSortOption(opt)
                                sortExpanded = false
                            },
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        val items: List<MediaItem> = filteredItems
        if (items.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                EmptyState(
                    title = if (state.query.isBlank() && !state.isSearching) "No titles available" else "No results",
                    message = if (state.isSearching) {
                        "Searching…"
                    } else {
                        "Type a title above or change a filter."
                    },
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                gridItems(items, key = { "${it.addonId}|${it.url}" }) { item ->
                    MediaCard(
                        item = item,
                        onClick = { onOpenDetails(item.addonId, item.url) },
                    )
                }
            }
        }
    }
}

@Composable
private fun FilterChipRow(
    items: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
    ) {
        items(items.size) { index ->
            val label = items[index]
            FilterChip(
                selected = label == selected,
                onClick = { onSelect(label) },
                label = { Text(text = label, style = MaterialTheme.typography.labelSmall) },
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = GlassSurface,
                    labelColor = TextSecondary,
                    selectedContainerColor = PrimaryAccent,
                    selectedLabelColor = Color(0xFF101117),
                ),
            )
        }
    }
}
