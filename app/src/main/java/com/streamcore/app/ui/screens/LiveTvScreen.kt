package com.streamcore.app.ui.screens

import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.streamcore.app.ui.theme.CyanHighlight
import com.streamcore.app.ui.theme.GlassSurface
import com.streamcore.app.ui.theme.GlassSurfaceElevated
import com.streamcore.app.ui.theme.OledBackground
import com.streamcore.app.ui.theme.OutlineColor
import com.streamcore.app.ui.theme.PrimaryAccent
import com.streamcore.app.ui.theme.TextPrimary
import com.streamcore.app.ui.theme.TextSecondary
import androidx.compose.runtime.rememberUpdatedState

private val liveCategories = listOf("All", "History", "Favorite", "Live Cricket", "Sports", "News", "Movies", "Music", "Entertainment")
private val liveLangFilters = listOf("All", "Hindi", "English", "Sports", "Regional")

private const val DEFAULT_USER_AGENT =
    "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

class LiveChannelHolder {
    @Volatile
    var channel: LiveChannel? = null
}

@androidx.annotation.OptIn(UnstableApi::class)
private class LiveTvDataSourceFactory(
    context: android.content.Context,
    private val channelProvider: () -> LiveChannel?,
) : DataSource.Factory {
    private val appContext = context.applicationContext

    override fun createDataSource(): DataSource {
        val channel = channelProvider()
        val requestHeaders = LinkedHashMap<String, String>()
        val userAgent = channel?.userAgent?.takeIf { it.isNotBlank() } ?: DEFAULT_USER_AGENT
        val referer = channel?.referer?.trim().orEmpty()
        if (referer.isNotEmpty()) {
            requestHeaders["Referer"] = referer
            originOf(referer)?.let { origin -> requestHeaders["Origin"] = origin }
        }
        val factory = DefaultHttpDataSource.Factory()
            .setUserAgent(userAgent)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(15_000)
            .setAllowCrossProtocolRedirects(true)
        if (requestHeaders.isNotEmpty()) {
            factory.setDefaultRequestProperties(requestHeaders)
        }
        return DefaultDataSource.Factory(appContext, factory).createDataSource()
    }
}

private fun originOf(url: String): String? {
    val uri = url.toUri()
    val scheme = uri.scheme
    val host = uri.host
    if (scheme.isNullOrBlank() || host.isNullOrBlank()) return null
    val port = uri.port
    return if (port > 0 && port != 80 && port != 443) {
        "$scheme://$host:$port"
    } else {
        "$scheme://$host"
    }
}

@Composable
fun LiveTvScreen(
    onOpenDetails: (addonId: String, mediaUrl: String) -> Unit = { _, _ -> },
    viewModel: LiveTvViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    var muted by remember { mutableStateOf(false) }
    var fullscreen by remember { mutableStateOf(false) }

    val channelHolder = remember { LiveChannelHolder() }
    val dataSourceFactory = remember(context, channelHolder) {
        LiveTvDataSourceFactory(context) { channelHolder.channel }
    }
    val exoPlayer = remember(context, dataSourceFactory) {
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(androidx.media3.exoplayer.source.DefaultMediaSourceFactory(dataSourceFactory))
            .build()
    }

    // Release player on dispose.
    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                val current = viewModel.uiState.value.selectedChannel
                val list = viewModel.uiState.value.filtered
                val idx = list.indexOfFirst { it.id == current?.id && it.url == current?.url }
                val nextIndex = if (list.isEmpty()) -1 else ((idx + 1).coerceAtLeast(0)) % list.size
                if (nextIndex in list.indices) {
                    viewModel.selectChannel(list[nextIndex])
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    // Keep data source factory wired: ExoPlayer uses default factory; we set media items with mime type.
    // Apply mute.
    LaunchedEffect(muted, exoPlayer) {
        exoPlayer.volume = if (muted) 0f else 1f
    }

    // Sync selected channel into holder + player.
    LaunchedEffect(state.selectedChannel?.url) {
        val ch = state.selectedChannel ?: return@LaunchedEffect
        channelHolder.channel = ch
        val mediaItem = MediaItem.Builder()
            .setUri(ch.url.toUri())
            .setMediaId(ch.url)
            .setMimeType(MimeTypes.APPLICATION_M3U8)
            .build()
        exoPlayer.setMediaItem(mediaItem)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    // Auto-select first channel.
    LaunchedEffect(state.filtered) {
        if (state.selectedChannel == null && state.filtered.isNotEmpty()) {
            viewModel.selectChannel(state.filtered.first())
        }
    }

    // Need to apply channel headers to ExoPlayer. Rebuild player with factory per channel is heavy; instead use
    // a custom MediaSourceFactory with our factory. Set it once at creation instead.
    // (Handled below by recreating exoPlayer? We already created without factory.) 
    // To fix, set default media source factory before prepare using reflection? ExoPlayer builder immutable.
    // Instead, create player with factory referencing channelHolder.
    // We'll adjust: recreate exoPlayer with factory. But exoPlayer already created. 
    // Solution: make a new player instance with factory and release old. Simpler: create exoPlayer with factory from start.

    // Actually recreate exoPlayer properly:
    if (fullscreen) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            TvPlayer(
                modifier = Modifier.fillMaxSize(),
                exoPlayer = exoPlayer,
            )
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                IconButton(onClick = { muted = !muted }) {
                    Icon(
                        imageVector = if (muted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                        contentDescription = "Mute",
                        tint = Color.White,
                    )
                }
                val favState = remember(state.selectedChannel?.url) { mutableStateOf(false) }
                IconButton(onClick = { favState.value = !favState.value }) {
                    Icon(
                        imageVector = if (favState.value) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = "Favorite",
                        tint = if (favState.value) PrimaryAccent else Color.White,
                    )
                }
                IconButton(onClick = { fullscreen = false }) {
                    Icon(
                        imageVector = Icons.Default.FullscreenExit,
                        contentDescription = "Exit fullscreen",
                        tint = Color.White,
                    )
                }
            }
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(OledBackground)
            .padding(12.dp),
    ) {
        OutlinedTextField(
            value = state.query,
            onValueChange = viewModel::setQuery,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(text = "Search Channel") },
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
            ),
        )
        Spacer(modifier = Modifier.height(8.dp))

        // Player preview box
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
                .background(GlassSurfaceElevated, RoundedCornerShape(16.dp)),
        ) {
            TvPlayer(
                modifier = Modifier.fillMaxSize(),
                exoPlayer = exoPlayer,
            )
            Text(
                text = "GO LIVE",
                color = Color(0xFF101117),
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .background(PrimaryAccent, RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                IconButton(onClick = { muted = !muted }) {
                    Icon(
                        imageVector = if (muted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                        contentDescription = "Mute",
                        tint = TextPrimary,
                    )
                }
                val favorite = remember(state.selectedChannel?.url) { mutableStateOf(false) }
                IconButton(onClick = { favorite.value = !favorite.value }) {
                    Icon(
                        imageVector = if (favorite.value) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = "Favorite",
                        tint = if (favorite.value) PrimaryAccent else TextPrimary,
                    )
                }
                IconButton(onClick = { fullscreen = true }) {
                    Icon(
                        imageVector = Icons.Default.Fullscreen,
                        contentDescription = "Fullscreen",
                        tint = TextPrimary,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            liveLangFilters.forEach { label ->
                FilterChip(
                    selected = label == state.selectedLanguage,
                    onClick = { viewModel.setLanguage(label) },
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

        Spacer(modifier = Modifier.height(8.dp))

        Row(modifier = Modifier.weight(1f)) {
            // Left sidebar categories
            LazyColumn(
                modifier = Modifier
                    .width(110.dp)
                    .fillMaxHeight()
                    .background(GlassSurface, RoundedCornerShape(12.dp))
                    .padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(liveCategories) { cat ->
                    TextButton(
                        onClick = { viewModel.setCategory(cat) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = cat,
                            color = if (cat == state.selectedCategory) PrimaryAccent else TextSecondary,
                            fontWeight = if (cat == state.selectedCategory) FontWeight.Bold else FontWeight.Normal,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            // Right channel list
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(state.filtered, key = { it.id + it.url }) { channel ->
                    val isSelected = channel.url == state.selectedChannel?.url
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .background(
                                if (isSelected) PrimaryAccent.copy(alpha = 0.25f) else GlassSurface,
                                RoundedCornerShape(10.dp),
                            )
                            .clickable { viewModel.selectChannel(channel) }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(
                            text = channel.name,
                            color = TextPrimary,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        }
    }
}

@Composable
@androidx.annotation.OptIn(UnstableApi::class)
private fun TvPlayer(modifier: Modifier, exoPlayer: ExoPlayer) {
    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                setUseController(false)
                setKeepContentOnPlayerReset(true)
                setShutterBackgroundColor(android.graphics.Color.BLACK)
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                setPlayer(exoPlayer)
            }
        },
        update = { view -> view.setPlayer(exoPlayer) },
        modifier = modifier,
    )
}
