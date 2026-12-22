package com.streamcore.app.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.streamcore.app.data.local.HistoryEntity
import com.streamcore.app.data.preferences.PreferencesManager
import com.streamcore.app.ui.components.HairlineDivider
import com.streamcore.app.ui.components.formatTime
import com.streamcore.app.ui.components.StreamCard
import com.streamcore.app.ui.components.StreamChip
import com.streamcore.app.ui.components.StreamPosterCard
import com.streamcore.app.ui.components.StreamProgressBar
import com.streamcore.app.ui.components.StreamSectionHeader
import com.streamcore.app.ui.theme.AccentTheme
import com.streamcore.app.ui.theme.Hairline
import com.streamcore.app.ui.theme.LocalStreamAccent
import com.streamcore.app.ui.theme.ObsidianBase
import com.streamcore.app.ui.theme.ObsidianInteractive
import com.streamcore.app.ui.theme.StreamUiPrefs
import com.streamcore.app.ui.theme.TabularNumbers
import com.streamcore.app.ui.theme.TextPrimary
import com.streamcore.app.ui.theme.TextSecondary
import com.streamcore.app.ui.theme.TextTertiary
import com.streamcore.app.ui.viewmodel.MovieViewModel
import com.streamcore.app.util.AppNotificationHelper
import com.streamcore.app.worker.RecommendationAndUpdateWorker
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class MeRegion(val label: String, val mcc: String, val iso: String)

private val meRegions = listOf(
    MeRegion("India", "40401", "in"),
    MeRegion("United States", "90101", "us"),
    MeRegion("United Kingdom", "90101", "gb"),
    MeRegion("Indonesia", "51010", "id"),
    MeRegion("Global", "50501", "au")
)

private val providers = listOf(
    Triple(PreferencesManager.PROVIDER_MOVIEBOX, "MovieBox", "Primary catalogue"),
    Triple(PreferencesManager.PROVIDER_CASTLE, "Castle", "Alternate feeds"),
    Triple(PreferencesManager.PROVIDER_ANIFAM, "AniFam", "Anime library")
)

/**
 * StreamCore Me / Profile.
 * Watchlist, millisecond watch history, accent theme switcher, region selector,
 * download connection settings and provider controls.
 */
@Composable
fun MeScreen(
    viewModel: MovieViewModel,
    onOpenWatchlist: () -> Unit = {},
    onOpenHistory: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenManageCategories: () -> Unit = {}
) {
    val context = LocalContext.current
    val accentTheme = LocalStreamAccent.current
    val accent = accentTheme.color
    val favorites by viewModel.favoritesList.collectAsState()
    val history by viewModel.historyList.collectAsState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val authGold = Color(0xFFE5B94C)
    val authObsidian = Color(0xFF08090C)
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.setRecommendationNotificationsEnabled(true)
            RecommendationAndUpdateWorker.enqueueImmediateCheck(context)
        }
    }

    val groupedHistory = remember(history) {
        history.sortedByDescending { it.timestamp }
            .distinctBy { it.subjectId }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBase),
        contentPadding = PaddingValues(bottom = 36.dp)
    ) {
        // ── Header ───────────────────────────────────────────────────────────
        item {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
                Text(
                    text = "Me",
                    color = TextPrimary,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.5).sp
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Library, look and downloads",
                    color = TextTertiary,
                    fontSize = 12.sp
                )
            }
        }

        // ── StreamCore account card ──────────────────────────────────────────
        item {
            StreamCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(authGold.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            val initials = if (viewModel.authIsSignedIn) {
                                (viewModel.authDisplayName ?: viewModel.authEmail ?: "SC")
                                    .trim()
                                    .take(2)
                                    .uppercase()
                            } else "SC"
                            Text(
                                text = initials,
                                color = authGold,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (viewModel.authIsSignedIn) {
                                    viewModel.authDisplayName ?: "StreamCore member"
                                } else "Guest",
                                color = TextPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (viewModel.authIsSignedIn) {
                                    viewModel.authEmail ?: ""
                                } else "Sign in with your StreamCore account",
                                color = TextTertiary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (viewModel.authIsSignedIn) {
                            OutlinedButton(
                                onClick = { viewModel.signOut() },
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Logout,
                                    contentDescription = null,
                                    tint = authGold,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Sign out", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    if (!viewModel.authIsSignedIn) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Button(
                            onClick = { viewModel.openAuth() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = authGold,
                                contentColor = authObsidian
                            )
                        ) {
                            Text("Sign In / Sign Up", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    val authError = viewModel.authError
                    if (!viewModel.authIsSignedIn && authError != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(text = authError, color = Color(0xFFE5484D), fontSize = 12.sp)
                    }
                }
            }
        }

        // ── Release alerts toggle ─────────────────────────────────────────────
        item {
            Spacer(modifier = Modifier.height(18.dp))
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                StreamCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Notifications,
                            contentDescription = null,
                            tint = authGold,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "New release alerts",
                                color = TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "StreamCore alerts for new movies & series",
                                color = TextTertiary,
                                fontSize = 11.sp
                            )
                        }
                        Switch(
                            checked = viewModel.notificationsRecommendationsEnabled,
                            onCheckedChange = { checked ->
                                if (checked) {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                        !AppNotificationHelper.hasNotificationPermission(context)
                                    ) {
                                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        viewModel.setRecommendationNotificationsEnabled(true)
                                        RecommendationAndUpdateWorker.enqueueImmediateCheck(context)
                                    }
                                } else {
                                    viewModel.setRecommendationNotificationsEnabled(false)
                                }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = authObsidian,
                                checkedTrackColor = authGold,
                                uncheckedThumbColor = TextSecondary,
                                uncheckedTrackColor = ObsidianInteractive
                            )
                        )
                    }
                }
            }
        }

        // ── Watchlist preview ────────────────────────────────────────────────
        item {
            Column {
                StreamSectionHeader(
                    title = "My List",
                    subtitle = if (favorites.isEmpty()) "Nothing saved yet" else "${favorites.size} saved",
                    actionLabel = if (favorites.isEmpty()) null else "See all",
                    onAction = onOpenWatchlist
                )
                Spacer(modifier = Modifier.height(10.dp))
                if (favorites.isEmpty()) {
                    StreamCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .clickable(onClick = onOpenWatchlist)
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Bookmark,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = "Tap + on any hero title to save it here.",
                                color = TextSecondary,
                                fontSize = 13.sp
                            )
                        }
                    }
                } else {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(favorites.take(12), key = { it.id }) { fav ->
                            StreamPosterCard(
                                movie = com.streamcore.app.data.model.MovieSubject(
                                    id = fav.id,
                                    name = fav.name,
                                    poster = fav.poster,
                                    isTvShow = fav.isTvShow,
                                    rating = fav.rating,
                                    year = fav.year
                                ),
                                width = 108.dp,
                                onClick = {
                                    viewModel.selectSubject(
                                        com.streamcore.app.data.model.MovieSubject(
                                            id = fav.id,
                                            name = fav.name,
                                            poster = fav.poster,
                                            isTvShow = fav.isTvShow,
                                            rating = fav.rating,
                                            year = fav.year
                                        )
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }

        // ── Accent theme ─────────────────────────────────────────────────────
        item {
            Spacer(modifier = Modifier.height(26.dp))
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                Text(
                    text = "Accent theme",
                    color = TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.2).sp
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "One accent, applied across the whole app",
                    color = TextTertiary,
                    fontSize = 12.sp
                )
                Spacer(modifier = Modifier.height(12.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(AccentTheme.entries.toList()) { theme ->
                        val selected = theme == accentTheme
                        Column(
                            modifier = Modifier
                                .width(104.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(ObsidianInteractive)
                                .border(
                                    1.dp,
                                    if (selected) theme.color.copy(alpha = 0.7f) else Hairline,
                                    RoundedCornerShape(14.dp)
                                )
                                .clickable {
                                    StreamUiPrefs.setAccent(context, theme)
                                }
                                .padding(12.dp)
                                .testTag("accent_${theme.id}")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(theme.color)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = theme.label,
                                color = if (selected) theme.color else TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                lineHeight = 15.sp,
                                maxLines = 2
                            )
                        }
                    }
                }
            }
        }

        // ── Region selector ──────────────────────────────────────────────────
        item {
            Spacer(modifier = Modifier.height(26.dp))
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                Text(
                    text = "Region",
                    color = TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.2).sp
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Feeds and search follow this locale",
                    color = TextTertiary,
                    fontSize = 12.sp
                )
                Spacer(modifier = Modifier.height(12.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(meRegions) { region ->
                        val selected = viewModel.customCountryIso.equals(region.iso, true) ||
                            (region.iso == "au" && viewModel.customCountryIso.isBlank())
                        StreamChip(
                            text = region.label,
                            selected = selected,
                            onClick = { viewModel.applyCustomSandbox(region.mcc, region.iso) }
                        )
                    }
                }
            }
        }

        // ── Provider ─────────────────────────────────────────────────────────
        item {
            Spacer(modifier = Modifier.height(26.dp))
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                Text(
                    text = "Stream engine",
                    color = TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.2).sp
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Switch the catalogue source",
                    color = TextTertiary,
                    fontSize = 12.sp
                )
                Spacer(modifier = Modifier.height(12.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(providers) { (id, label, _) ->
                        StreamChip(
                            text = label,
                            selected = viewModel.activeProvider == id,
                            onClick = { viewModel.switchProvider(id) }
                        )
                    }
                }
            }
        }

        // ── Download engine ──────────────────────────────────────────────────
        item {
            Spacer(modifier = Modifier.height(26.dp))
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                Text(
                    text = "Download engine",
                    color = TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.2).sp
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Segmented transfers saturate available bandwidth",
                    color = TextTertiary,
                    fontSize = 12.sp
                )
                Spacer(modifier = Modifier.height(12.dp))
                StreamCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Connections per download",
                                color = TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${viewModel.maxConcurrentConnections}",
                                color = accent,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                style = TabularNumbers
                            )
                        }
                        Slider(
                            value = viewModel.maxConcurrentConnections.toFloat(),
                            onValueChange = { viewModel.setConcurrentConnections(it.toInt()) },
                            valueRange = 1f..32f,
                            steps = 30,
                            colors = SliderDefaults.colors(
                                thumbColor = accent,
                                activeTrackColor = accent,
                                inactiveTrackColor = ObsidianInteractive
                            )
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Parallel downloads",
                                color = TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${viewModel.maxParallelDownloads}",
                                color = accent,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                style = TabularNumbers
                            )
                        }
                        Slider(
                            value = viewModel.maxParallelDownloads.toFloat(),
                            onValueChange = { viewModel.setParallelDownloads(it.toInt()) },
                            valueRange = 1f..10f,
                            steps = 8,
                            colors = SliderDefaults.colors(
                                thumbColor = accent,
                                activeTrackColor = accent,
                                inactiveTrackColor = ObsidianInteractive
                            )
                        )
                    }
                }
            }
        }

        // ── Watch history ────────────────────────────────────────────────────
        item {
            Spacer(modifier = Modifier.height(26.dp))
            StreamSectionHeader(
                title = "Watch history",
                subtitle = "Resumes at the exact millisecond",
                actionLabel = if (groupedHistory.isEmpty()) null else "See all",
                onAction = onOpenHistory
            )
            Spacer(modifier = Modifier.height(10.dp))
        }
        if (groupedHistory.isEmpty()) {
            item {
                StreamCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.History,
                            contentDescription = null,
                            tint = TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "Titles you play will appear here.",
                            color = TextSecondary,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        } else {
            items(groupedHistory.take(6), key = { it.id }) { entry ->
                HistoryRow(
                    entry = entry,
                    onClick = { resumeHistoryEntry(viewModel, entry) }
                )
            }
        }

        // ── Shortcuts ────────────────────────────────────────────────────────
        item {
            Spacer(modifier = Modifier.height(20.dp))
            Column(
                modifier = Modifier.padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ShortcutRow(
                    icon = Icons.Filled.Tune,
                    title = "Customize home rows",
                    onClick = onOpenManageCategories
                )
                ShortcutRow(
                    icon = Icons.Filled.Settings,
                    title = "All settings",
                    onClick = onOpenSettings
                )
            }
        }
    }
}

@Composable
private fun HistoryRow(
    entry: HistoryEntity,
    onClick: () -> Unit
) {
    val accent = LocalStreamAccent.current.color
    val progress = if (entry.totalTime > 0) entry.seeTime.toFloat() / entry.totalTime.toFloat() else 0f
    val dateLabel = remember(entry.timestamp) {
        SimpleDateFormat("MMM d · HH:mm", Locale.getDefault()).format(Date(entry.timestamp))
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(ObsidianInteractive.copy(alpha = 0.6f))
            .border(1.dp, Hairline, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(width = 96.dp, height = 56.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(ObsidianBase)
        ) {
            AsyncImage(
                model = entry.poster,
                contentDescription = entry.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.name,
                color = TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = if (entry.isTvShow) "S${entry.season} · E${entry.episode} · $dateLabel" else dateLabel,
                color = TextTertiary,
                fontSize = 11.sp,
                style = TabularNumbers,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(7.dp))
            StreamProgressBar(progress = progress, color = accent)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "${formatTime(entry.seeTime)} / ${formatTime(entry.totalTime)}",
                color = TextSecondary,
                fontSize = 11.sp,
                style = TabularNumbers,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ShortcutRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    onClick: () -> Unit
) {
    val accent = LocalStreamAccent.current.color
    StreamCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = title,
                color = TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                tint = TextTertiary,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

private fun resumeHistoryEntry(viewModel: MovieViewModel, entry: HistoryEntity) {
    val subject = com.streamcore.app.data.model.MovieSubject(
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
