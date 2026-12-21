package com.streamcore.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.streamcore.app.data.model.MovieSubject
import com.streamcore.app.ui.theme.Hairline
import com.streamcore.app.ui.theme.LocalStreamAccent
import com.streamcore.app.ui.theme.ObsidianBase
import com.streamcore.app.ui.theme.ObsidianInteractive
import com.streamcore.app.ui.theme.ObsidianSurface
import com.streamcore.app.ui.theme.TabularNumbers
import com.streamcore.app.ui.theme.TextPrimary
import com.streamcore.app.ui.theme.TextSecondary
import com.streamcore.app.ui.theme.TextTertiary

/** Rounded 1.2% editorial card shape used across the app. */
val StreamCardShape = RoundedCornerShape(14.dp)

/** Obsidian card with a single hairline border and no drop shadows. */
@Composable
fun StreamCard(
    modifier: Modifier = Modifier,
    color: Color = ObsidianSurface,
    shape: RoundedCornerShape = StreamCardShape,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = modifier,
        color = color,
        shape = shape,
        border = BorderStroke(1.dp, Hairline),
        content = content
    )
}

/** Section heading with optional trailing action. */
@Composable
fun StreamSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.2).sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    color = TextTertiary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.width(12.dp))
            Box(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button, onClick = onAction)
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = actionLabel,
                    color = LocalStreamAccent.current.color,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Single source of truth filter / action pill.
 * Always keeps a 48.dp touch target and never truncates its label.
 */
@Composable
fun StreamPill(
    text: String,
    selected: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leading: ImageVector? = null,
    accent: Color = LocalStreamAccent.current.color
) {
    val bg by animateColorAsState(
        targetValue = if (selected) accent.copy(alpha = 0.16f) else ObsidianInteractive,
        animationSpec = tween(180),
        label = "pill_bg"
    )
    val border by animateColorAsState(
        targetValue = if (selected) accent.copy(alpha = 0.55f) else Hairline,
        animationSpec = tween(180),
        label = "pill_border"
    )
    val fg = if (selected) accent else TextSecondary
    Row(
        modifier = modifier
            .sizeIn(minHeight = 48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(24.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (leading != null) {
            Icon(
                imageVector = leading,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
            text = text,
            color = fg,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false
        )
    }
}

/** Compact metadata chip used for OTT platforms and quick filters. */
@Composable
fun StreamChip(
    text: String,
    selected: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalStreamAccent.current.color
    val bg = if (selected) accent.copy(alpha = 0.14f) else ObsidianInteractive
    val border = if (selected) accent.copy(alpha = 0.5f) else Hairline
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (selected) accent else TextSecondary,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false
        )
    }
}

/** 2:3 poster card with rating and year set in tabular numerals. */
@Composable
fun StreamPosterCard(
    movie: MovieSubject,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp? = null,
    showTitle: Boolean = true
) {
    val accent = LocalStreamAccent.current.color
    Column(
        modifier = if (width != null) modifier.width(width) else modifier
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(StreamCardShape)
                .background(ObsidianInteractive)
                .border(1.dp, Hairline, StreamCardShape)
                .clickable(role = Role.Button, onClick = onClick)
        ) {
            AsyncImage(
                model = movie.poster.ifBlank { movie.backdrop ?: "" },
                contentDescription = movie.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f)
                    .clip(StreamCardShape)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .height(64.dp)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, ObsidianBase.copy(alpha = 0.82f))
                        )
                    )
            )
            if (!movie.rating.isNullOrBlank() && movie.rating != "0" && movie.rating != "0.0") {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(ObsidianBase.copy(alpha = 0.72f))
                        .border(1.dp, Hairline, RoundedCornerShape(8.dp))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "★",
                        color = accent,
                        fontSize = 10.sp
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = movie.rating,
                        color = TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TabularNumbers,
                        maxLines = 1
                    )
                }
            }
        }
        if (showTitle) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = movie.name,
                color = TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                lineHeight = 17.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (!movie.year.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = movie.year,
                    color = TextTertiary,
                    fontSize = 11.sp,
                    style = TabularNumbers,
                    maxLines = 1
                )
            }
        }
    }
}

/** Thin hairline divider. */
@Composable
fun HairlineDivider(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(Hairline)
    )
}

/** Top bar with editorial title and optional subtitle. */
@Composable
fun StreamTopBar(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = TextPrimary,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    color = TextTertiary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (trailing != null) trailing()
    }
}

private data class StreamTab(
    val route: String,
    val label: String,
    val filled: ImageVector,
    val outlined: ImageVector,
    val tag: String
)

private val streamTabs = listOf(
    StreamTab("home", "Home", Icons.Filled.Home, Icons.Outlined.Home, "nav_home"),
    StreamTab("search", "Find", Icons.Filled.Search, Icons.Outlined.Search, "nav_search"),
    StreamTab("livetv", "Live TV", Icons.Filled.LiveTv, Icons.Outlined.LiveTv, "nav_livetv"),
    StreamTab("download", "Downloads", Icons.Filled.Download, Icons.Outlined.Download, "nav_download"),
    StreamTab("settings", "Me", Icons.Filled.Person, Icons.Outlined.Person, "nav_settings")
)

/**
 * Bespoke 5-tab bottom bar: floating obsidian dock with a hairline top edge,
 * animated accent indicator and 48.dp minimum touch targets.
 */
@Composable
fun StreamBottomBar(
    activeRoute: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalStreamAccent.current.color
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(ObsidianSurface.copy(alpha = 0.98f))
    ) {
        HairlineDivider()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            streamTabs.forEach { tab ->
                val selected = activeRoute == tab.route
                val indicatorWidth by animateDpAsState(
                    targetValue = if (selected) 22.dp else 0.dp,
                    animationSpec = tween(200),
                    label = "tab_indicator"
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(role = Role.Tab) { onSelect(tab.route) }
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 36.dp, height = 28.dp)
                            .clip(CircleShape)
                            .background(if (selected) accent.copy(alpha = 0.14f) else Color.Transparent),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (selected) tab.filled else tab.outlined,
                            contentDescription = tab.label,
                            tint = if (selected) accent else TextTertiary,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(5.dp))
                    Text(
                        text = tab.label,
                        color = if (selected) accent else TextTertiary,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .size(width = indicatorWidth, height = 2.dp)
                            .clip(CircleShape)
                            .background(accent)
                    )
                }
            }
        }
    }
}

/** Small progress bar used for Continue Watching and downloads. */
@Composable
fun StreamProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = LocalStreamAccent.current.color,
    height: Dp = 3.dp
) {
    val clamped = progress.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.10f))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(clamped)
                .height(height)
                .clip(CircleShape)
                .background(Brush.horizontalGradient(listOf(color.copy(alpha = 0.7f), color)))
        )
    }
}

/** Rounded status badge with tabular numerals (e.g. LIVE, 4K). */
@Composable
fun StreamBadge(
    text: String,
    color: Color = LocalStreamAccent.current.color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.16f))
            .border(1.dp, color.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.4.sp,
            style = TabularNumbers,
            maxLines = 1,
            softWrap = false
        )
    }
}

/** Left-aligned canvas stroke used for small decorative series markers. */
@Composable
fun AccentRule(modifier: Modifier = Modifier, thickness: Dp = 3.dp) {
    Box(
        modifier = modifier
            .width(28.dp)
            .height(thickness)
            .clip(RoundedCornerShape(50))
            .background(LocalStreamAccent.current.color)
    )
}
