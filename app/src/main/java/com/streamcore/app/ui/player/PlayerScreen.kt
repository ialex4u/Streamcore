package com.streamcore.app.ui.player

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import android.util.TypedValue
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.OptIn as AndroidXOptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.BrightnessMedium
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import com.streamcore.app.data.DownloadService
import com.streamcore.app.data.isDirectDownloadable
import com.streamcore.app.engine.StreamExtractor
import com.streamcore.app.engine.StreamLink
import com.streamcore.app.ui.theme.CyanHighlight
import com.streamcore.app.ui.theme.GlassSurface
import com.streamcore.app.ui.theme.PrimaryAccent
import com.streamcore.app.ui.theme.TextPrimary
import com.streamcore.app.ui.theme.TextSecondary
import com.streamcore.app.ui.theme.WarningAmber
import com.streamcore.app.ui.theme.parseHexColor
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToInt

private const val DEFAULT_USER_AGENT =
    "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

private const val CONTROLS_TIMEOUT_MS = 4_000L
private const val PROGRESS_SAVE_INTERVAL_MS = 5_000L
private const val POSITION_TICK_MS = 250L

private val PlaybackSpeeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

private enum class ResizeMode(val label: String) {
    FIT("Fit"),
    FILL("Fill"),
    ZOOM("Zoom");

    fun next(): ResizeMode = when (this) {
        FIT -> FILL
        FILL -> ZOOM
        ZOOM -> FIT
    }
}

private enum class PlayerSheet {
    TRACKS,
    SOURCES,
    SPEED,
}

private enum class PillKind {
    BRIGHTNESS,
    VOLUME,
}

private data class GesturePill(val kind: PillKind, val percent: Int)

private data class SeekFeedback(val direction: Int, val seconds: Int, val stamp: Long)

private data class TrackChoice(
    val groupIndex: Int,
    val trackIndex: Int,
    val label: String,
    val selected: Boolean,
)

private class LinkHolder {
    @Volatile
    var link: StreamLink? = null
}

/**
 * Data source factory that builds a DefaultHttpDataSource for the stream that is active now.
 * Every data source request (manifest, segments, subtitles) gets the link's headers and referer.
 */
@AndroidXOptIn(UnstableApi::class)
private class StreamDataSourceFactory(
    context: Context,
    private val linkProvider: () -> StreamLink?,
) : DataSource.Factory {
    private val appContext = context.applicationContext

    override fun createDataSource(): DataSource {
        val link = linkProvider()
        val requestHeaders = LinkedHashMap<String, String>()
        link?.headers?.forEach { (key, value) ->
            val name = key.trim()
            if (name.isNotEmpty() && value.isNotBlank() && !name.equals("User-Agent", ignoreCase = true)) {
                requestHeaders[name] = value
            }
        }
        val userAgent = link?.headers?.entries
            ?.firstOrNull { it.key.trim().equals("User-Agent", ignoreCase = true) }
            ?.value
            ?.takeIf { it.isNotBlank() }
            ?: DEFAULT_USER_AGENT

        val referer = link?.referer?.trim().orEmpty()
        if (referer.isNotEmpty() && requestHeaders.keys.none { it.equals("Referer", ignoreCase = true) }) {
            requestHeaders["Referer"] = referer
            if (requestHeaders.keys.none { it.equals("Origin", ignoreCase = true) }) {
                originOf(referer)?.let { origin -> requestHeaders["Origin"] = origin }
            }
        }

        val factory = DefaultHttpDataSource.Factory()
            .setUserAgent(userAgent)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(15_000)
            .setAllowCrossProtocolRedirects(true)
        if (requestHeaders.isNotEmpty()) {
            factory.setDefaultRequestProperties(requestHeaders)
        }
        // DefaultDataSource routes http(s) through the header-aware HTTP factory and also
        // opens local file:// and content:// URIs for offline downloads.
        return DefaultDataSource.Factory(appContext, factory).createDataSource()
    }
}

@AndroidXOptIn(UnstableApi::class)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    addonId: String,
    episodeData: String,
    title: String,
    onBack: () -> Unit,
    mediaUrl: String = "",
    season: Int = 0,
    episode: Int = 0,
    offlineUri: String = "",
    viewModel: PlayerViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    val isWebFallback = state.selectedLink?.isWebPage == true
    val context = LocalContext.current
    val activity = remember(context) { context.findPlayerActivity() }
    val window = activity?.window
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }
    val maxVolume = remember(audioManager) {
        audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    }

    LaunchedEffect(addonId, episodeData, title, mediaUrl, season, episode, offlineUri) {
        viewModel.load(addonId, episodeData, title, mediaUrl, season, episode, offlineUri)
    }

    // Landscape, fullscreen and screen-on for as long as the player is on screen.
    DisposableEffect(activity) {
        val originalOrientation =
            activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        val originalBrightness =
            window?.attributes?.screenBrightness ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }

        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (window != null) {
                val attrs = window.attributes
                attrs.screenBrightness = originalBrightness
                window.attributes = attrs
            }
            controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
            controller?.show(WindowInsetsCompat.Type.systemBars())
            activity?.requestedOrientation = if (
                originalOrientation == ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            ) {
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            } else {
                originalOrientation
            }
        }
    }

    val linkHolder = remember { LinkHolder() }
    val exoPlayer = remember(context) {
        val dataSourceFactory = StreamDataSourceFactory(context) { linkHolder.link }
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(mediaSourceFactory)
            .setHandleAudioBecomingNoisy(true)
            .build()
    }

    var isPlaying by remember { mutableStateOf(false) }
    var playbackState by remember { mutableIntStateOf(Player.STATE_IDLE) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var currentTracks by remember { mutableStateOf<Tracks?>(null) }

    var controlsVisible by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var locked by remember { mutableStateOf(false) }
    var resizeMode by remember { mutableStateOf(ResizeMode.FIT) }
    var playbackSpeed by remember { mutableFloatStateOf(1f) }
    var activeSheet by remember { mutableStateOf<PlayerSheet?>(null) }
    var audioOverride by remember { mutableStateOf(false) }
    var scrubPosition by remember { mutableStateOf<Long?>(null) }

    var gesturePill by remember { mutableStateOf<GesturePill?>(null) }
    var pillStamp by remember { mutableIntStateOf(0) }
    var seekFeedback by remember { mutableStateOf<SeekFeedback?>(null) }
    var feedbackStamp by remember { mutableLongStateOf(0L) }

    var brightness by remember(activity) { mutableFloatStateOf(readInitialBrightness(activity)) }
    var downloadNotice by remember { mutableStateOf<String?>(null) }
    var downloadNoticeStamp by remember { mutableIntStateOf(0) }
    var volumeLevel by remember {
        mutableIntStateOf(
            audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, maxVolume),
        )
    }

    val seekStepSeconds = state.settings.seekStep.seconds
    val seekStepMs = seekStepSeconds * 1000L
    val currentSeekStepMs by rememberUpdatedState(seekStepMs)

    fun saveCurrent() {
        val requestLink = viewModel.uiState.value.playRequest?.link ?: return
        if (requestLink.isWebPage) return
        val currentItem = exoPlayer.currentMediaItem ?: return
        if (currentItem.mediaId != requestLink.url) return
        val duration = exoPlayer.duration
        val safeDuration = if (duration == C.TIME_UNSET || duration < 0L) 0L else duration
        val position = exoPlayer.currentPosition.coerceAtLeast(0L)
        if (position <= 0L && safeDuration <= 0L) return
        viewModel.saveProgress(position, safeDuration)
    }

    fun seekBy(deltaMs: Long) {
        val duration = exoPlayer.duration
        val maxPosition = if (duration == C.TIME_UNSET || duration < 0L) Long.MAX_VALUE else duration
        val target = (exoPlayer.currentPosition + deltaMs).coerceIn(0L, maxPosition)
        exoPlayer.seekTo(target)
        interactionTick++
    }

    fun togglePlayPause() {
        interactionTick++
        when {
            playbackState == Player.STATE_ENDED -> {
                exoPlayer.seekTo(0L)
                exoPlayer.playWhenReady = true
                exoPlayer.prepare()
            }

            exoPlayer.isPlaying -> exoPlayer.pause()

            else -> {
                if (playbackState == Player.STATE_IDLE) {
                    exoPlayer.prepare()
                }
                exoPlayer.playWhenReady = true
            }
        }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (!playing) saveCurrent()
            }

            override fun onPlaybackStateChanged(newState: Int) {
                playbackState = newState
                if (newState == Player.STATE_READY) viewModel.clearNotice()
                if (newState == Player.STATE_ENDED) saveCurrent()
            }

            override fun onTracksChanged(tracks: Tracks) {
                currentTracks = tracks
            }

            override fun onPlayerError(error: PlaybackException) {
                // Fall back silently to the next server. Raw error text is never shown.
                controlsVisible = true
                viewModel.onPlaybackError()
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            saveCurrent()
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    // Position and duration ticker for the timeline.
    LaunchedEffect(exoPlayer) {
        while (true) {
            positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            val duration = exoPlayer.duration
            durationMs = if (duration == C.TIME_UNSET || duration < 0L) 0L else duration
            delay(POSITION_TICK_MS)
        }
    }

    // Periodic progress save while playing.
    LaunchedEffect(exoPlayer) {
        while (true) {
            delay(PROGRESS_SAVE_INTERVAL_MS)
            if (exoPlayer.isPlaying) saveCurrent()
        }
    }

    // Save when the app leaves the foreground.
    DisposableEffect(activity, exoPlayer) {
        val targetActivity = activity
        val app = targetActivity?.application
        if (targetActivity == null || app == null) {
            return@DisposableEffect onDispose { }
        }
        val callbacks = object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit

            override fun onActivityStarted(activity: Activity) = Unit

            override fun onActivityResumed(activity: Activity) = Unit

            override fun onActivityPaused(activity: Activity) {
                if (activity === targetActivity) saveCurrent()
            }

            override fun onActivityStopped(activity: Activity) = Unit

            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

            override fun onActivityDestroyed(activity: Activity) = Unit
        }
        app.registerActivityLifecycleCallbacks(callbacks)
        onDispose { app.unregisterActivityLifecycleCallbacks(callbacks) }
    }

    // Hide the masked server notice after a short delay.
    LaunchedEffect(state.notice) {
        if (state.notice != null) {
            delay(4000L)
            viewModel.clearNotice()
        }
    }

    val request = state.playRequest
    LaunchedEffect(request?.id) {
        val activeRequest = request ?: return@LaunchedEffect
        if (activeRequest.link.isWebPage) {
            linkHolder.link = null
            runCatching { exoPlayer.pause() }
            interactionTick++
            return@LaunchedEffect
        }
        linkHolder.link = activeRequest.link
        audioOverride = false
        scrubPosition = null
        exoPlayer.setMediaItem(buildMediaItem(activeRequest.link))
        exoPlayer.prepare()
        if (activeRequest.startPositionMs > 0L) {
            exoPlayer.seekTo(activeRequest.startPositionMs)
        }
        exoPlayer.playWhenReady = activeRequest.playWhenReady
        exoPlayer.setPlaybackSpeed(playbackSpeed)
        interactionTick++
    }

    // Auto-hide the HUD after four seconds of playback without interaction.
    LaunchedEffect(controlsVisible, interactionTick, isPlaying, locked) {
        if (controlsVisible && isPlaying && !locked) {
            delay(CONTROLS_TIMEOUT_MS)
            controlsVisible = false
        }
    }

    // Hide the brightness or volume pill shortly after the last change.
    LaunchedEffect(pillStamp) {
        if (gesturePill != null) {
            delay(900L)
            gesturePill = null
        }
    }

    // Hide the download message after a short delay.
    LaunchedEffect(downloadNoticeStamp) {
        if (downloadNotice != null) {
            delay(3_000L)
            downloadNotice = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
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
            update = { view ->
                view.setPlayer(exoPlayer)
                view.setResizeMode(
                    when (resizeMode) {
                        ResizeMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                        ResizeMode.FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                        ResizeMode.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    },
                )
                view.subtitleView?.let { subtitleView ->
                    subtitleView.setStyle(
                        CaptionStyleCompat(
                            parseHexColor(state.settings.subtitleColor).toArgb(),
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT,
                            CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                            android.graphics.Color.BLACK,
                            null,
                        ),
                    )
                    subtitleView.setFixedTextSize(
                        TypedValue.COMPLEX_UNIT_SP,
                        state.settings.subtitleFontSize,
                    )
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        // Ad-blocked watch page fallback with a server switcher bar.
        if (isWebFallback) {
            val selected = state.selectedLink
            if (selected != null) {
                WebFallbackOverlay(
                    url = selected.url,
                    links = state.links,
                    selectedIndex = state.selectedLinkIndex,
                    onSelect = { index ->
                        val position = exoPlayer.currentPosition.coerceAtLeast(0L)
                        val playWhenReady = exoPlayer.playWhenReady
                        viewModel.selectSource(index, position, playWhenReady)
                    },
                    onBack = {
                        saveCurrent()
                        onBack()
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        // Touch layer: single tap toggles the HUD, double tap seeks, vertical drags change
        // brightness on the left half and volume on the right half.
        if (!isWebFallback && !locked && !state.isLoading && state.error == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = {
                                controlsVisible = !controlsVisible
                                interactionTick++
                            },
                            onDoubleTap = { offset ->
                                val step = currentSeekStepMs
                                val half = size.width / 2f
                                val backward = offset.x < half
                                val duration = exoPlayer.duration
                                val maxPosition =
                                    if (duration == C.TIME_UNSET || duration < 0L) Long.MAX_VALUE else duration
                                val target = if (backward) {
                                    (exoPlayer.currentPosition - step).coerceAtLeast(0L)
                                } else {
                                    (exoPlayer.currentPosition + step).coerceAtMost(maxPosition)
                                }
                                exoPlayer.seekTo(target)
                                feedbackStamp += 1L
                                seekFeedback = SeekFeedback(
                                    direction = if (backward) -1 else 1,
                                    seconds = (step / 1000L).toInt(),
                                    stamp = feedbackStamp,
                                )
                                interactionTick++
                            },
                        )
                    }
                    .pointerInput(Unit) {
                        var activeSide = 0
                        var startFraction = 0f
                        var dragged = 0f
                        detectVerticalDragGestures(
                            onDragStart = { offset ->
                                val half = size.width / 2f
                                activeSide = if (offset.x < half) 1 else 2
                                startFraction = if (activeSide == 1) {
                                    brightness
                                } else {
                                    volumeLevel.toFloat() / maxVolume
                                }
                                dragged = 0f
                                controlsVisible = false
                            },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                dragged += dragAmount
                                val height = size.height.coerceAtLeast(1)
                                val fraction = (startFraction - dragged / height).coerceIn(0f, 1f)
                                if (activeSide == 1) {
                                    brightness = fraction
                                    applyBrightness(activity, fraction)
                                    gesturePill = GesturePill(
                                        kind = PillKind.BRIGHTNESS,
                                        percent = (fraction * 100f).roundToInt(),
                                    )
                                } else {
                                    val level = (fraction * maxVolume).roundToInt().coerceIn(0, maxVolume)
                                    if (level != volumeLevel) {
                                        volumeLevel = level
                                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, level, 0)
                                    }
                                    gesturePill = GesturePill(
                                        kind = PillKind.VOLUME,
                                        percent = (level * 100f / maxVolume).roundToInt(),
                                    )
                                }
                                pillStamp += 1
                            },
                            onDragEnd = {
                                activeSide = 0
                                pillStamp += 1
                            },
                            onDragCancel = {
                                activeSide = 0
                                pillStamp += 1
                            },
                        )
                    },
            )
        }

        // Buffering spinner while the HUD is hidden.
        if (
            !state.isLoading && state.error == null &&
            !controlsVisible && playbackState == Player.STATE_BUFFERING
        ) {
            CircularProgressIndicator(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(52.dp),
                color = CyanHighlight,
                strokeWidth = 3.dp,
            )
        }

        // Double-tap seek feedback with ripple rings.
        seekFeedback?.let { feedback ->
            key(feedback.stamp) {
                val progress = remember { Animatable(0f) }
                LaunchedEffect(Unit) {
                    progress.snapTo(0f)
                    progress.animateTo(1f, tween(durationMillis = 520))
                    delay(260L)
                    if (seekFeedback?.stamp == feedback.stamp) seekFeedback = null
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 56.dp),
                    contentAlignment = if (feedback.direction < 0) {
                        Alignment.CenterStart
                    } else {
                        Alignment.CenterEnd
                    },
                ) {
                    Box(
                        modifier = Modifier
                            .size(150.dp)
                            .graphicsLayer {
                                val scale = 0.45f + 0.75f * progress.value
                                scaleX = scale
                                scaleY = scale
                                alpha = (1f - progress.value) * 0.45f
                            }
                            .background(CyanHighlight.copy(alpha = 0.4f), CircleShape),
                    )
                    Box(
                        modifier = Modifier
                            .size(96.dp)
                            .graphicsLayer {
                                val scale = 0.85f + 0.25f * progress.value
                                scaleX = scale
                                scaleY = scale
                            }
                            .background(Color.Black.copy(alpha = 0.62f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = if (feedback.direction < 0) {
                                    Icons.Default.FastRewind
                                } else {
                                    Icons.Default.FastForward
                                },
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(28.dp),
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = (if (feedback.direction < 0) "−" else "+") + "${feedback.seconds}s",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White,
                            )
                        }
                    }
                }
            }
        }

        // Download confirmation pill.
        downloadNotice?.let { message ->
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 64.dp, start = 24.dp, end = 24.dp),
                shape = RoundedCornerShape(50),
                color = Color.Black.copy(alpha = 0.8f),
                contentColor = Color.White,
            ) {
                Text(
                    text = message,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                )
            }
        }

        // Masked server fallback notice.
        state.notice?.let { message ->
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 64.dp, start = 24.dp, end = 24.dp),
                shape = RoundedCornerShape(50),
                color = Color.Black.copy(alpha = 0.8f),
                contentColor = Color.White,
            ) {
                Text(
                    text = message,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                )
            }
        }

        // Brightness / volume pill.
        gesturePill?.let { pill ->
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 20.dp),
                shape = RoundedCornerShape(50),
                color = Color.Black.copy(alpha = 0.72f),
                contentColor = Color.White,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = if (pill.kind == PillKind.BRIGHTNESS) {
                            Icons.Default.BrightnessMedium
                        } else {
                            Icons.AutoMirrored.Filled.VolumeUp
                        },
                        contentDescription = null,
                        tint = CyanHighlight,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (pill.kind == PillKind.BRIGHTNESS) {
                            "Brightness ${pill.percent}%"
                        } else {
                            "Volume ${pill.percent}%"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                    )
                }
            }
        }

        // Loading state.
        if (state.isLoading) {
            PlayerPanel(modifier = Modifier.align(Alignment.Center)) {
                CircularProgressIndicator(
                    modifier = Modifier.size(40.dp),
                    color = CyanHighlight,
                    strokeWidth = 3.dp,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Loading stream…",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = {
                        saveCurrent()
                        onBack()
                    },
                    shape = RoundedCornerShape(50),
                ) {
                    Text(text = "Back")
                }
            }
        }

        // Link or add-on error.
        val loadError = state.error
        if (loadError != null) {
            PlayerPanel(modifier = Modifier.align(Alignment.Center)) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    tint = WarningAmber,
                    modifier = Modifier.size(34.dp),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = state.title.ifBlank { title }.ifBlank { "Now playing" },
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = loadError,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = viewModel::retry,
                        shape = RoundedCornerShape(50),
                    ) {
                        Text(text = "Retry")
                    }
                    OutlinedButton(
                        onClick = {
                            saveCurrent()
                            onBack()
                        },
                        shape = RoundedCornerShape(50),
                    ) {
                        Text(text = "Back")
                    }
                }
            }
        }

        // Full HUD overlay.
        AnimatedVisibility(
            visible = controlsVisible && !locked && !state.isLoading && state.error == null && !isWebFallback,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Black.copy(alpha = 0.72f),
                                0.28f to Color.Transparent,
                                0.68f to Color.Transparent,
                                1f to Color.Black.copy(alpha = 0.84f),
                            ),
                        ),
                )

                // Top bar: back, title, episode navigation, lock.
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HudCircleButton(
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        onClick = {
                            saveCurrent()
                            onBack()
                        },
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = state.title.ifBlank { title }.ifBlank { "Now playing" },
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val selectedLink = state.selectedLink
                        val serverText = selectedLink?.let { link ->
                            listOfNotNull(
                                displayQuality(link).takeIf { it.isNotBlank() },
                                formatTag(link),
                                "Server ${state.selectedLinkIndex + 1}/${state.links.size}",
                            ).joinToString("  •  ")
                        }
                        val subtitleText = listOfNotNull(
                            state.showTitle.takeIf { it.isNotBlank() && it != state.title },
                            serverText,
                        ).joinToString("  •  ")
                        if (subtitleText.isNotBlank()) {
                            Text(
                                text = subtitleText,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    if (state.hasPreviousEpisode) {
                        HudCircleButton(
                            icon = Icons.Default.SkipPrevious,
                            contentDescription = "Previous episode",
                            onClick = {
                                saveCurrent()
                                viewModel.playPrevious()
                            },
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    if (state.hasNextEpisode) {
                        HudActionButton(
                            icon = Icons.Default.SkipNext,
                            label = "Next episode",
                            onClick = {
                                saveCurrent()
                                viewModel.playNext()
                            },
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    HudCircleButton(
                        icon = Icons.Default.Lock,
                        contentDescription = "Lock controls",
                        onClick = {
                            locked = true
                            controlsVisible = false
                            activeSheet = null
                        },
                    )
                }

                // Center controls: rewind, play/pause (or buffering), fast-forward.
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(28.dp),
                ) {
                    HudCircleButton(
                        icon = Icons.Default.FastRewind,
                        contentDescription = "Rewind ${seekStepSeconds}s",
                        onClick = { seekBy(-seekStepMs) },
                        size = 56.dp,
                        iconSize = 32.dp,
                        background = Color.White.copy(alpha = 0.14f),
                    )
                    Surface(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .clickable { togglePlayPause() },
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.18f),
                        contentColor = Color.White,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (playbackState == Player.STATE_BUFFERING) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(32.dp),
                                    color = Color.White,
                                    strokeWidth = 2.5.dp,
                                )
                            } else {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = if (isPlaying) "Pause" else "Play",
                                    tint = Color.White,
                                    modifier = Modifier.size(40.dp),
                                )
                            }
                        }
                    }
                    HudCircleButton(
                        icon = Icons.Default.FastForward,
                        contentDescription = "Forward ${seekStepSeconds}s",
                        onClick = { seekBy(seekStepMs) },
                        size = 56.dp,
                        iconSize = 32.dp,
                        background = Color.White.copy(alpha = 0.14f),
                    )
                }

                // Bottom bar: timeline and actions.
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    val safeDuration = durationMs.coerceAtLeast(0L)
                    val sliderMax = safeDuration.coerceAtLeast(1L).toFloat()
                    val shownPosition = (scrubPosition ?: positionMs).coerceIn(0L, safeDuration)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = formatPlayerTime(shownPosition),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                        )
                        Slider(
                            value = shownPosition.toFloat().coerceIn(0f, sliderMax),
                            onValueChange = { newValue ->
                                scrubPosition = if (safeDuration > 0L) {
                                    newValue.toLong().coerceIn(0L, safeDuration)
                                } else {
                                    0L
                                }
                                interactionTick++
                            },
                            onValueChangeFinished = {
                                scrubPosition?.let { target -> exoPlayer.seekTo(target) }
                                scrubPosition = null
                                interactionTick++
                            },
                            valueRange = 0f..sliderMax,
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 10.dp),
                            colors = SliderDefaults.colors(
                                thumbColor = CyanHighlight,
                                activeTrackColor = PrimaryAccent,
                                inactiveTrackColor = Color.White.copy(alpha = 0.24f),
                            ),
                        )
                        Text(
                            text = "-${formatPlayerTime((safeDuration - shownPosition).coerceAtLeast(0L))}",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        HudActionButton(
                            icon = Icons.Default.AspectRatio,
                            label = resizeMode.label,
                            onClick = {
                                resizeMode = resizeMode.next()
                                interactionTick++
                            },
                        )
                        HudActionButton(
                            icon = Icons.Default.Speed,
                            label = formatSpeed(playbackSpeed),
                            onClick = { activeSheet = PlayerSheet.SPEED },
                        )
                        HudActionButton(
                            icon = Icons.Default.Subtitles,
                            label = "Audio & Subtitles",
                            onClick = { activeSheet = PlayerSheet.TRACKS },
                        )
                        HudActionButton(
                            icon = Icons.Default.Dns,
                            label = "Sources (${state.links.size})",
                            onClick = { activeSheet = PlayerSheet.SOURCES },
                        )
                        val activeLink = state.selectedLink
                        if (activeLink != null && activeLink.isDirectDownloadable()) {
                            HudActionButton(
                                icon = Icons.Default.Download,
                                label = "Download",
                                onClick = {
                                    val downloadTitle = state.title
                                        .ifBlank { title }
                                        .ifBlank { "StreamCore video" }
                                    val result = runCatching {
                                        DownloadService.enqueue(
                                            context = context,
                                            url = activeLink.url,
                                            title = downloadTitle,
                                            headers = activeLink.headers,
                                            referer = activeLink.referer.ifBlank { null },
                                        )
                                    }
                                    downloadNotice = result.fold(
                                        onSuccess = { "Download started. See Library -> Downloads." },
                                        onFailure = { "Could not start the download." },
                                    )
                                    downloadNoticeStamp += 1
                                    interactionTick++
                                },
                            )
                        }
                    }
                }
            }
        }

        // Unlock button stays visible while the screen is locked.
        if (locked) {
            HudCircleButton(
                icon = Icons.Default.LockOpen,
                contentDescription = "Unlock controls",
                onClick = {
                    locked = false
                    controlsVisible = true
                    interactionTick++
                },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp),
                background = Color.Black.copy(alpha = 0.55f),
            )
        }

        val openSheet = activeSheet
        if (openSheet != null) {
            ModalBottomSheet(
                onDismissRequest = {
                    activeSheet = null
                    controlsVisible = true
                    interactionTick++
                },
                containerColor = GlassSurface,
                contentColor = TextPrimary,
            ) {
                when (openSheet) {
                    PlayerSheet.TRACKS -> TracksSheetContent(
                        audioChoices = trackChoices(currentTracks, C.TRACK_TYPE_AUDIO),
                        textChoices = trackChoices(currentTracks, C.TRACK_TYPE_TEXT),
                        audioOverride = audioOverride,
                        subtitleOff = subtitleOff(currentTracks),
                        onAudioAuto = {
                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                .buildUpon()
                                .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                                .build()
                            audioOverride = false
                        },
                        onSelectAudio = { choice ->
                            val group = currentTracks?.groups?.getOrNull(choice.groupIndex)
                            if (group != null) {
                                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                    .buildUpon()
                                    .setOverrideForType(
                                        TrackSelectionOverride(group.mediaTrackGroup, choice.trackIndex),
                                    )
                                    .build()
                                audioOverride = true
                            }
                        },
                        onSubtitlesOff = {
                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                .buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                                .build()
                        },
                        onSelectText = { choice ->
                            val group = currentTracks?.groups?.getOrNull(choice.groupIndex)
                            if (group != null) {
                                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                    .buildUpon()
                                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                    .setOverrideForType(
                                        TrackSelectionOverride(group.mediaTrackGroup, choice.trackIndex),
                                    )
                                    .build()
                            }
                        },
                    )

                    PlayerSheet.SOURCES -> SourcesSheetContent(
                        links = state.links,
                        selectedIndex = state.selectedLinkIndex,
                        onSelect = { index ->
                            val position = exoPlayer.currentPosition.coerceAtLeast(0L)
                            val playWhenReady = exoPlayer.playWhenReady
                            activeSheet = null
                            viewModel.selectSource(index, position, playWhenReady)
                            interactionTick++
                        },
                    )

                    PlayerSheet.SPEED -> SpeedSheetContent(
                        currentSpeed = playbackSpeed,
                        onSelect = { speed ->
                            playbackSpeed = speed
                            exoPlayer.setPlaybackSpeed(speed)
                            activeSheet = null
                            interactionTick++
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayerPanel(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(22.dp),
        color = Color.Black.copy(alpha = 0.74f),
        contentColor = Color.White,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = content,
        )
    }
}

@Composable
private fun HudCircleButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    iconSize: Dp = 22.dp,
    background: Color = Color.Black.copy(alpha = 0.45f),
) {
    Surface(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        shape = CircleShape,
        color = background,
        contentColor = Color.White,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = Color.White,
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

@Composable
private fun HudActionButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(50),
        color = Color.White.copy(alpha = 0.14f),
        contentColor = Color.White,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = CyanHighlight,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = Color.White,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun SheetContainer(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
    ) {
        Text(text = title, style = MaterialTheme.typography.titleLarge, color = TextPrimary)
        Spacer(Modifier.height(12.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 420.dp)
                .verticalScroll(rememberScrollState()),
            content = content,
        )
    }
}

@Composable
private fun SheetRow(
    title: String,
    subtitle: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = if (selected) CyanHighlight else TextPrimary,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
        }
        if (selected) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = "Selected",
                tint = CyanHighlight,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun TracksSheetContent(
    audioChoices: List<TrackChoice>,
    textChoices: List<TrackChoice>,
    audioOverride: Boolean,
    subtitleOff: Boolean,
    onAudioAuto: () -> Unit,
    onSelectAudio: (TrackChoice) -> Unit,
    onSubtitlesOff: () -> Unit,
    onSelectText: (TrackChoice) -> Unit,
) {
    SheetContainer(title = "Audio & Subtitles") {
        Text(text = "AUDIO", style = MaterialTheme.typography.labelLarge, color = CyanHighlight)
        Spacer(Modifier.height(6.dp))
        SheetRow(
            title = "Auto",
            subtitle = "Pick the best track for this device",
            selected = !audioOverride,
            onClick = onAudioAuto,
        )
        if (audioChoices.isEmpty()) {
            Text(
                text = "Audio tracks appear here when playback starts.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
        } else {
            audioChoices.forEach { choice ->
                SheetRow(
                    title = choice.label,
                    subtitle = if (choice.selected) "Playing" else null,
                    selected = audioOverride && choice.selected,
                    onClick = { onSelectAudio(choice) },
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(text = "SUBTITLES", style = MaterialTheme.typography.labelLarge, color = CyanHighlight)
        Spacer(Modifier.height(6.dp))
        SheetRow(
            title = "Off",
            subtitle = null,
            selected = subtitleOff,
            onClick = onSubtitlesOff,
        )
        if (textChoices.isEmpty()) {
            Text(
                text = "No subtitle tracks were found for this stream.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
        } else {
            textChoices.forEach { choice ->
                SheetRow(
                    title = choice.label,
                    subtitle = if (choice.selected) "Showing" else null,
                    selected = choice.selected,
                    onClick = { onSelectText(choice) },
                )
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun SourcesSheetContent(
    links: List<StreamLink>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    SheetContainer(title = "Sources") {
        Text(
            text = "Switch servers without losing your place. The current timestamp is kept.",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        links.forEachIndexed { index, link ->
            val parts = buildList {
                displayQuality(link).takeIf { it.isNotBlank() }?.let { add(it) }
                add(formatTag(link))
            }
            SheetRow(
                title = "Server ${index + 1}",
                subtitle = parts.joinToString(" • "),
                selected = index == selectedIndex,
                onClick = { onSelect(index) },
            )
        }
    }
}

private fun displayQuality(link: StreamLink): String {
    val text = "${link.quality} ${link.name} ${link.url}".lowercase(Locale.ROOT)
    return when {
        text.contains("2160") || text.contains("4k") -> "2160p"
        text.contains("1440") -> "1440p"
        text.contains("1080") || text.contains("fhd") -> "1080p"
        text.contains("720") -> "720p"
        text.contains("480") -> "480p"
        text.contains("360") -> "360p"
        else -> link.quality.trim().takeIf { token ->
            token.isNotEmpty() && token.matches(Regex("(?i)(auto|hd|sd|fhd|uhd|4k|\\d{3,4}p)"))
        }.orEmpty()
    }
}

private fun formatTag(link: StreamLink): String {
    val cleanUrl = link.url.substringBefore('#').substringBefore('?').lowercase(Locale.ROOT)
    return when {
        link.isM3u8 || cleanUrl.contains(".m3u8") -> "HLS"
        link.isDash || cleanUrl.contains(".mpd") -> "DASH"
        else -> "MP4"
    }
}

@Composable
private fun WebFallbackOverlay(
    url: String,
    links: List<StreamLink>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.background(Color.Black)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.Black)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HudCircleButton(
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                onClick = onBack,
            )
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                links.forEachIndexed { index, _ ->
                    val selected = index == selectedIndex
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (selected) PrimaryAccent else GlassSurface,
                        contentColor = if (selected) Color(0xFF101117) else TextPrimary,
                        modifier = Modifier.clickable { onSelect(index) },
                    ) {
                        Text(
                            text = "Server ${index + 1}",
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            AdBlockedWebView(url = url, modifier = Modifier.fillMaxSize())
        }
    }
}

/**
 * Ad-blocked WebView used for the guaranteed watch-page fallback (movies, series,
 * anime and Live TV). It blocks popups, redirects and ad / tracker requests.
 */
@Composable
fun AdBlockedWebView(
    url: String,
    modifier: Modifier = Modifier,
) {
    val baseHost = remember(url) {
        runCatching { Uri.parse(url).host.orEmpty().removePrefix("www.") }.getOrDefault("")
    }
    AndroidView(
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.databaseEnabled = true
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                settings.mediaPlaybackRequiresUserGesture = false
                settings.setSupportMultipleWindows(false)
                settings.javaScriptCanOpenWindowsAutomatically = false
                settings.userAgentString = StreamExtractor.USER_AGENT
                settings.loadWithOverviewMode = true
                settings.useWideViewPort = true
                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                webChromeClient = WebChromeClient()
                webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?,
                    ): WebResourceResponse? {
                        val reqUrl = request?.url?.toString().orEmpty()
                        if (reqUrl.isNotBlank() && StreamExtractor.isBlockedAdUrl(reqUrl)) {
                            return StreamExtractor.blockedResponse()
                        }
                        return null
                    }

                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?,
                    ): Boolean {
                        val target = request?.url?.toString().orEmpty()
                        val scheme = request?.url?.scheme.orEmpty().lowercase(Locale.ROOT)
                        if (scheme != "http" && scheme != "https") return true
                        if (StreamExtractor.isBlockedAdUrl(target)) {
                            val host = request?.url?.host.orEmpty().removePrefix("www.")
                            val sameHost = baseHost.isNotBlank() && (host == baseHost || host.endsWith(".$baseHost"))
                            if (!sameHost) return true
                        }
                        return false
                    }

                    override fun onPageFinished(view: WebView?, loadedUrl: String?) {
                        super.onPageFinished(view, loadedUrl)
                        runCatching {
                            view?.evaluateJavascript(
                                "(function(){try{window.open=function(){return null;};}catch(e){}})();",
                                null,
                            )
                        }
                    }
                }
                loadUrl(url)
            }
        },
        update = { view ->
            if (view.url != url) view.loadUrl(url)
        },
        modifier = modifier,
    )
}

@Composable
private fun SpeedSheetContent(
    currentSpeed: Float,
    onSelect: (Float) -> Unit,
) {
    SheetContainer(title = "Playback speed") {
        PlaybackSpeeds.forEach { speed ->
            SheetRow(
                title = formatSpeed(speed),
                subtitle = if (speed == 1.0f) "Normal" else null,
                selected = currentSpeed == speed,
                onClick = { onSelect(speed) },
            )
        }
    }
}

private fun buildMediaItem(link: StreamLink): MediaItem {
    val builder = MediaItem.Builder()
        .setUri(Uri.parse(link.url))
        .setMediaId(link.url)
    val cleanUrl = link.url.substringBefore('#').substringBefore('?')
    val mimeType = when {
        link.isM3u8 || cleanUrl.contains(".m3u8", ignoreCase = true) -> MimeTypes.APPLICATION_M3U8
        link.isDash || cleanUrl.contains(".mpd", ignoreCase = true) -> MimeTypes.APPLICATION_MPD
        else -> null
    }
    if (mimeType != null) {
        builder.setMimeType(mimeType)
    }

    val subtitleConfigs = link.subtitles
        .filter { it.url.isNotBlank() }
        .distinctBy { it.lang.lowercase() to it.url }
        .mapIndexed { index, track ->
            val config = MediaItem.SubtitleConfiguration.Builder(Uri.parse(track.url))
                .setMimeType(subtitleMimeType(track.url))
                .setLabel(track.lang.ifBlank { "Subtitle ${index + 1}" })
                .setId("subtitle-$index-${track.url.hashCode()}")
            if (track.lang.isNotBlank()) {
                config.setLanguage(track.lang)
            }
            if (index == 0) {
                config.setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
            }
            config.build()
        }
    if (subtitleConfigs.isNotEmpty()) {
        builder.setSubtitleConfigurations(subtitleConfigs)
    }
    return builder.build()
}

private fun subtitleMimeType(url: String): String {
    val cleanUrl = url.substringBefore('#').substringBefore('?').lowercase(Locale.ROOT)
    return when {
        cleanUrl.endsWith(".vtt") -> MimeTypes.TEXT_VTT
        cleanUrl.endsWith(".srt") -> MimeTypes.APPLICATION_SUBRIP
        cleanUrl.endsWith(".ass") || cleanUrl.endsWith(".ssa") -> MimeTypes.TEXT_SSA
        else -> MimeTypes.TEXT_VTT
    }
}

private fun trackChoices(tracks: Tracks?, type: Int): List<TrackChoice> {
    val groups = tracks?.groups ?: return emptyList()
    val result = mutableListOf<TrackChoice>()
    groups.forEachIndexed { groupIndex, group ->
        if (group.type != type) return@forEachIndexed
        for (trackIndex in 0 until group.length) {
            val format = group.getTrackFormat(trackIndex)
            result += TrackChoice(
                groupIndex = groupIndex,
                trackIndex = trackIndex,
                label = trackLabel(format, type, result.size + 1),
                selected = group.isTrackSelected(trackIndex),
            )
        }
    }
    return result
}

private fun trackLabel(format: Format, type: Int, position: Int): String {
    val label = format.label?.trim().orEmpty()
    val language = format.language?.trim().orEmpty()
    val languageName = if (language.isNotEmpty() && !language.equals("und", ignoreCase = true)) {
        Locale.forLanguageTag(language).displayLanguage
            .takeIf { it.isNotBlank() && !it.equals(language, ignoreCase = true) }
            ?: language
    } else {
        ""
    }
    val base = when {
        label.isNotEmpty() && languageName.isNotEmpty() &&
            !label.contains(languageName, ignoreCase = true) -> "$label ($languageName)"

        label.isNotEmpty() -> label
        languageName.isNotEmpty() -> languageName
        type == C.TRACK_TYPE_AUDIO -> "Audio $position"
        else -> "Subtitle $position"
    }
    val channels = if (type == C.TRACK_TYPE_AUDIO && format.channelCount > 2) {
        " • ${format.channelCount}ch"
    } else {
        ""
    }
    return base + channels
}

private fun subtitleOff(tracks: Tracks?): Boolean {
    val groups = tracks?.groups ?: return true
    return groups.none { it.type == C.TRACK_TYPE_TEXT && it.isSelected }
}

private fun originOf(url: String): String? {
    val uri = Uri.parse(url)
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

private fun formatPlayerTime(ms: Long): String {
    val totalSeconds = ms.coerceAtLeast(0L) / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        "%d:%02d:%02d".format(Locale.US, hours, minutes, seconds)
    } else {
        "%d:%02d".format(Locale.US, minutes, seconds)
    }
}

private fun formatSpeed(speed: Float): String = when (speed) {
    1.0f -> "1.0x"
    2.0f -> "2.0x"
    else -> "${speed}x"
}

private fun readInitialBrightness(activity: Activity?): Float {
    val window = activity?.window ?: return 0.5f
    val attr = window.attributes.screenBrightness
    if (attr >= 0f) return attr.coerceIn(0f, 1f)
    val system = runCatching {
        AndroidSettings.System.getInt(activity.contentResolver, AndroidSettings.System.SCREEN_BRIGHTNESS)
    }.getOrNull() ?: 128
    return (system / 255f).coerceIn(0f, 1f)
}

private fun applyBrightness(activity: Activity?, value: Float) {
    val window = activity?.window ?: return
    val attrs = window.attributes
    attrs.screenBrightness = value.coerceIn(0f, 1f)
    window.attributes = attrs
}

private tailrec fun Context.findPlayerActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findPlayerActivity()
    else -> null
}
