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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.streamcore.app.engine.TvType
import com.streamcore.app.ui.components.EmptyState
import com.streamcore.app.ui.components.MediaCard
import com.streamcore.app.ui.components.MediaListRow
import com.streamcore.app.ui.components.typeLabel
import com.streamcore.app.ui.theme.CyanHighlight
import com.streamcore.app.ui.theme.ErrorRed
import com.streamcore.app.ui.theme.GlassSurface
import com.streamcore.app.ui.theme.OledBackground
import com.streamcore.app.ui.theme.OutlineColor
import com.streamcore.app.ui.theme.PrimaryAccent
import com.streamcore.app.ui.theme.TextPrimary
import com.streamcore.app.ui.theme.TextSecondary

private data class SearchFilterOption(val label: String, val type: TvType?)

private val SearchFilters = listOf(
    SearchFilterOption("All", null),
    SearchFilterOption("Movie", TvType.Movie),
    SearchFilterOption("TV Series", TvType.TvSeries),
    SearchFilterOption("Anime", TvType.Anime),
    SearchFilterOption("Live", TvType.Live),
)

@Composable
fun SearchScreen(
    onOpenDetails: (addonId: String, mediaUrl: String) -> Unit,
    viewModel: SearchViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(OledBackground)
            .padding(horizontal = 16.dp),
    ) {
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "Search",
            style = MaterialTheme.typography.headlineMedium,
            color = TextPrimary,
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = "Searching all your sources",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
        )
        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = state.query,
            onValueChange = viewModel::setQuery,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(text = "Search movies, series, anime…") },
            leadingIcon = {
                Icon(imageVector = Icons.Default.Search, contentDescription = null)
            },
            trailingIcon = {
                if (state.query.isNotEmpty()) {
                    IconButton(onClick = { viewModel.setQuery("") }) {
                        Icon(imageVector = Icons.Default.Close, contentDescription = "Clear search")
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(18.dp),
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
                focusedLeadingIconColor = TextSecondary,
                unfocusedLeadingIconColor = TextSecondary,
                focusedTrailingIconColor = TextSecondary,
                unfocusedTrailingIconColor = TextSecondary,
            ),
        )

        Spacer(modifier = Modifier.height(10.dp))

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(SearchFilters) { filter ->
                SearchFilterChip(
                    label = filter.label,
                    selected = state.filter == filter.type,
                    onClick = { viewModel.setFilter(filter.type) },
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(listOf("All", "Hindi", "English", "Tamil", "Telugu")) { lang ->
                SearchFilterChip(
                    label = lang,
                    selected = state.languageFilter == lang,
                    onClick = { viewModel.setLanguageFilter(lang) },
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(listOf("Relevance", "Latest", "Rating")) { sort ->
                SearchFilterChip(
                    label = sort,
                    selected = state.sortOption == sort,
                    onClick = { viewModel.setSortOption(sort) },
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            when {
                state.query.isBlank() -> {
                    EmptyState(
                        title = "Find something to watch",
                        message = "Type a title above. Results appear after a short pause.",
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }

                state.isSearching -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = 40.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        CircularProgressIndicator(color = PrimaryAccent, strokeWidth = 2.5.dp)
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Searching…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                    }
                }

                state.error != null && state.groups.isEmpty() -> {
                    EmptyState(
                        title = "Search problem",
                        message = state.error.orEmpty(),
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }

                state.groups.isEmpty() -> {
                    EmptyState(
                        title = "No results",
                        message = "Try a different title, filter, or add more sources.",
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        state.groups.forEach { group ->
                            item(key = "group-${group.title}") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 8.dp, bottom = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = group.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = CyanHighlight,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        text = "${group.items.size} result(s)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextSecondary,
                                    )
                                }
                            }
                            items(
                                items = group.items,
                                key = { "${it.addonId}|${it.url}" },
                            ) { item ->
                                MediaListRow(
                                    item = item,
                                    onClick = { onOpenDetails(item.addonId, item.url) },
                                    secondaryText = typeLabel(item.type),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(text = label) },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = GlassSurface,
            labelColor = TextSecondary,
            selectedContainerColor = PrimaryAccent,
            selectedLabelColor = Color.White,
        ),
    )
}
