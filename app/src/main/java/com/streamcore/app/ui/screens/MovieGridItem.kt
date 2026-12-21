package com.streamcore.app.ui.screens

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.streamcore.app.data.model.MovieSubject
import com.streamcore.app.ui.components.StreamPosterCard

/**
 * Shared grid / rail poster item used by detail recommendations, player
 * recommendations and catalogue sheets. Renders the StreamCore poster card.
 */
@Composable
fun MovieGridItem(
    movie: MovieSubject,
    modifier: Modifier = Modifier.width(110.dp),
    showRating: Boolean = false,
    titleMaxLines: Int = 1,
    onClick: () -> Unit
) {
    StreamPosterCard(
        movie = movie,
        onClick = onClick,
        modifier = modifier,
        showTitle = true
    )
}
