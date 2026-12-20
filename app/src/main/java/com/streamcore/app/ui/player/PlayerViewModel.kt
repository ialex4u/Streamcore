package com.streamcore.app.ui.player

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.streamcore.app.StreamCoreApp
import com.streamcore.app.data.AppSettings
import com.streamcore.app.data.DefaultQuality
import com.streamcore.app.data.InstalledAddonEntity
import com.streamcore.app.data.WatchHistoryEntity
import com.streamcore.app.data.toAddonManifest
import com.streamcore.app.engine.ContentUnifier
import com.streamcore.app.engine.EpisodeItem
import com.streamcore.app.engine.MediaDetails
import com.streamcore.app.engine.StreamEngine
import com.streamcore.app.engine.StreamLink
import com.streamcore.app.engine.SubtitleTrack
import com.streamcore.app.ui.components.episodeLabel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs

data class PlayRequest(
    val id: Long,
    val link: StreamLink,
    val startPositionMs: Long,
    val playWhenReady: Boolean,
)

data class PlayerUiState(
    val addonId: String = "",
    val mediaUrl: String = "",
    val episodeData: String = "",
    val title: String = "",
    val showTitle: String = "",
    val posterUrl: String = "",
    val season: Int = 0,
    val episode: Int = 0,
    val episodes: List<EpisodeItem> = emptyList(),
    val currentEpisodeIndex: Int = -1,
    val links: List<StreamLink> = emptyList(),
    val selectedLinkIndex: Int = 0,
    val subtitles: List<SubtitleTrack> = emptyList(),
    val isLoading: Boolean = true,
    val error: String? = null,
    val notice: String? = null,
    val settings: AppSettings = AppSettings(),
    val playRequest: PlayRequest? = null,
) {
    val selectedLink: StreamLink?
        get() = links.getOrNull(selectedLinkIndex)

    val hasNextEpisode: Boolean
        get() = currentEpisodeIndex >= 0 && currentEpisodeIndex < episodes.lastIndex

    val hasPreviousEpisode: Boolean
        get() = currentEpisodeIndex > 0
}

/**
 * Carries links that DetailsScreen already resolved so the player does not run loadLinks twice.
 * The handoff is keyed and consumed once; if it is missing, the player resolves links itself.
 */
fun playerHandoffKey(addonId: String, mediaUrl: String, episodeData: String): String =
    "$addonId|$mediaUrl|$episodeData"

object PlayerLinkHandoff {
    @Volatile
    private var key: String? = null

    @Volatile
    private var links: List<StreamLink>? = null

    private val latest = ConcurrentHashMap<String, List<StreamLink>>()

    private val _updates = MutableSharedFlow<Pair<String, List<StreamLink>>>(extraBufferCapacity = 8)
    val updates: SharedFlow<Pair<String, List<StreamLink>>> = _updates.asSharedFlow()

    @Synchronized
    fun put(handoffKey: String, preloaded: List<StreamLink>) {
        key = handoffKey
        links = preloaded
    }

    @Synchronized
    fun take(handoffKey: String): List<StreamLink>? {
        val currentKey = key
        val currentLinks = links
        key = null
        links = null
        return if (currentKey == handoffKey && !currentLinks.isNullOrEmpty()) currentLinks else null
    }

    /** Shares extra extracted servers (Server 2 / Server 3) with the open player. */
    fun publish(handoffKey: String, updated: List<StreamLink>) {
        if (updated.isEmpty()) return
        latest[handoffKey] = updated
        _updates.tryEmit(handoffKey to updated)
    }

    fun latestFor(handoffKey: String): List<StreamLink> = latest[handoffKey].orEmpty()

    fun clearLatest(handoffKey: String) {
        latest.remove(handoffKey)
    }
}

private val SaveExecutor = Executors.newSingleThreadExecutor { runnable ->
    Thread(runnable, "streamcore-history-save").apply { isDaemon = true }
}
private val SaveScope = CoroutineScope(SupervisorJob() + SaveExecutor.asCoroutineDispatcher())

class PlayerViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as StreamCoreApp
    private val addonDao = app.database.installedAddonDao()
    private val historyDao = app.database.watchHistoryDao()
    private val streamEngine = StreamEngine(application)

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private val generation = AtomicLong(0L)
    private val requestIds = AtomicLong(0L)
    private val failedLinkIndexes = mutableSetOf<Int>()
    private var loadedKey: String? = null
    private var loadJob: Job? = null

    @Volatile
    private var currentHandoffKey: String? = null

    init {
        viewModelScope.launch {
            app.settingsDataStore.settings.collect { settings ->
                _uiState.update { current -> current.copy(settings = settings) }
            }
        }
        viewModelScope.launch {
            PlayerLinkHandoff.updates.collect { (key, updated) ->
                if (key != currentHandoffKey) return@collect
                val current = _uiState.value
                if (current.links.isEmpty()) return@collect
                val merged = (current.links + updated).distinctBy { it.url }.take(3)
                if (merged != current.links) {
                    _uiState.update { state -> state.copy(links = merged) }
                }
            }
        }
    }

    fun load(
        addonId: String,
        episodeData: String,
        title: String,
        mediaUrl: String = "",
        season: Int = 0,
        episode: Int = 0,
        offlineUri: String = "",
    ) {
        val key = "$addonId|$mediaUrl|$episodeData|$season|$episode|$title|$offlineUri"
        if (key == loadedKey) return
        loadedKey = key
        val gen = generation.incrementAndGet()
        loadJob?.cancel()
        failedLinkIndexes.clear()

        if (offlineUri.isNotBlank()) {
            val safeTitle = title.ifBlank { "Downloaded video" }
            val link = StreamLink(
                source = "Offline",
                name = safeTitle,
                url = offlineUri,
                quality = "Offline",
            )
            _uiState.value = PlayerUiState(
                title = safeTitle,
                showTitle = "",
                isLoading = false,
                settings = _uiState.value.settings,
                links = listOf(link),
                selectedLinkIndex = 0,
                playRequest = PlayRequest(
                    id = requestIds.incrementAndGet(),
                    link = link,
                    startPositionMs = 0L,
                    playWhenReady = true,
                ),
            )
            return
        }

        _uiState.value = PlayerUiState(
            addonId = addonId,
            mediaUrl = mediaUrl,
            episodeData = episodeData,
            title = title,
            showTitle = title,
            season = season,
            episode = episode,
            isLoading = true,
            settings = _uiState.value.settings,
        )

        loadJob = viewModelScope.launch {
            performInitialLoad(gen, addonId, episodeData, title, mediaUrl, season, episode)
        }
    }

    fun retry() {
        val current = _uiState.value
        if (current.addonId.isBlank()) return
        loadedKey = null
        load(
            addonId = current.addonId,
            episodeData = current.episodeData,
            title = current.title,
            mediaUrl = current.mediaUrl,
            season = current.season,
            episode = current.episode,
        )
    }

    fun playNext() {
        val current = _uiState.value
        if (!current.hasNextEpisode) return
        switchEpisode(current.currentEpisodeIndex + 1)
    }

    fun playPrevious() {
        val current = _uiState.value
        if (!current.hasPreviousEpisode) return
        switchEpisode(current.currentEpisodeIndex - 1)
    }

    fun selectSource(index: Int, positionMs: Long, playWhenReady: Boolean) {
        val current = _uiState.value
        val link = current.links.getOrNull(index) ?: return
        if (index == current.selectedLinkIndex) return
        val subtitles = link.subtitles
            .filter { it.url.isNotBlank() }
            .distinctBy { it.lang.lowercase() to it.url }
        failedLinkIndexes.clear()
        _uiState.update { state ->
            state.copy(
                selectedLinkIndex = index,
                subtitles = subtitles,
                error = null,
                notice = null,
                playRequest = PlayRequest(
                    id = requestIds.incrementAndGet(),
                    link = link,
                    startPositionMs = positionMs.coerceAtLeast(0L),
                    playWhenReady = playWhenReady,
                ),
            )
        }
    }

    /**
     * Called when the active server fails. Moves to the next untried server, or shows a
     * masked error when every server has failed. Raw URLs never reach the UI.
     */
    fun onPlaybackError() {
        val current = _uiState.value
        if (current.isLoading || current.links.isEmpty()) return
        failedLinkIndexes += current.selectedLinkIndex
        val nextIndex = current.links.indices.firstOrNull { it !in failedLinkIndexes }
        if (nextIndex != null) {
            val nextLink = current.links[nextIndex]
            val subtitles = nextLink.subtitles
                .filter { it.url.isNotBlank() }
                .distinctBy { it.lang.lowercase() to it.url }
            _uiState.update { state ->
                state.copy(
                    selectedLinkIndex = nextIndex,
                    subtitles = subtitles,
                    error = null,
                    notice = "Stream unavailable, trying next server...",
                    playRequest = PlayRequest(
                        id = requestIds.incrementAndGet(),
                        link = nextLink,
                        startPositionMs = 0L,
                        playWhenReady = true,
                    ),
                )
            }
        } else {
            _uiState.update { state ->
                state.copy(
                    isLoading = false,
                    notice = null,
                    error = if (state.addonId.isBlank()) {
                        "This file could not be played."
                    } else {
                        "Stream unavailable. Try another title or source."
                    },
                    playRequest = null,
                )
            }
        }
    }

    fun clearNotice() {
        _uiState.update { state ->
            if (state.notice == null) state else state.copy(notice = null)
        }
    }

    /**
     * Writes progress for the episode that is current at the moment of this call.
     * The snapshot is captured synchronously so a following episode switch cannot mix entries.
     */
    fun saveProgress(positionMs: Long, durationMs: Long) {
        val current = _uiState.value
        if (current.mediaUrl.isBlank() || current.addonId.isBlank()) return
        val safePosition = positionMs.coerceAtLeast(0L)
        val safeDuration = durationMs.coerceAtLeast(0L)
        if (safePosition == 0L && safeDuration == 0L) return

        val entry = WatchHistoryEntity(
            url = current.mediaUrl,
            addonId = current.addonId,
            title = current.title,
            posterUrl = current.posterUrl,
            season = current.season,
            episode = current.episode,
            positionMs = safePosition,
            durationMs = safeDuration,
            updatedAt = System.currentTimeMillis(),
        )
        SaveScope.launch {
            runCatching {
                val finalEntry = if (entry.durationMs <= 0L) {
                    val existing = historyDao.get(entry.url, entry.addonId, entry.season, entry.episode)
                    entry.copy(
                        durationMs = existing?.durationMs ?: 0L,
                        posterUrl = entry.posterUrl.ifBlank { existing?.posterUrl.orEmpty() },
                    )
                } else {
                    entry
                }
                historyDao.upsert(finalEntry)
            }
        }
    }

    private suspend fun performInitialLoad(
        gen: Long,
        addonId: String,
        passedEpisodeData: String,
        passedTitle: String,
        mediaUrl: String,
        season: Int,
        episode: Int,
    ) {
        val addon = addonDao.getById(addonId)
        if (gen != generation.get()) return
        val nativeFlow = addon == null && (addonId.isBlank() || addonId == "streamcore")
        if (addon == null && !nativeFlow) {
            fail(gen, "This add-on is not installed. Enable or install it in Extensions.")
            return
        }

        var details: MediaDetails? = null
        if (mediaUrl.isNotBlank()) {
            val detailsResult = if (nativeFlow) {
                streamEngine.load(mediaUrl)
            } else {
                app.addonRuntime.load(
                    addon = addon!!.toAddonManifest(),
                    url = mediaUrl,
                    cachedScript = addon.cachedScript.ifBlank { null },
                )
            }
            if (gen != generation.get()) return
            details = detailsResult.getOrNull()
        }

        val episodes = details?.episodes.orEmpty()
        var episodeData = passedEpisodeData
        var currentSeason = season
        var currentEpisode = episode
        var currentIndex = -1

        if (episodeData.isBlank()) {
            val target = episodes.firstOrNull {
                it.data.isNotBlank() && (it.season ?: 0) == season && (it.episode ?: 0) == episode
            } ?: episodes.firstOrNull { it.data.isNotBlank() }
            if (target == null) {
                fail(gen, "No playable episode was found for this title.")
                return
            }
            episodeData = target.data
            currentSeason = target.season ?: 0
            currentEpisode = target.episode ?: 0
            currentIndex = episodes.indexOf(target)
        } else {
            currentIndex = findEpisodeIndex(episodes, episodeData, season, episode)
            if (currentIndex >= 0) {
                val matched = episodes[currentIndex]
                currentSeason = matched.season ?: 0
                currentEpisode = matched.episode ?: 0
            }
        }

        val showTitle = details?.title.orEmpty().ifBlank { addon?.name.orEmpty() }.ifBlank { passedTitle }
        val currentItem = episodes.getOrNull(currentIndex)
        val resolvedTitle = if (currentItem != null) {
            episodeTitle(showTitle, currentItem)
        } else {
            passedTitle.ifBlank { showTitle }
        }
        val resolvedPoster = currentItem?.posterUrl?.takeIf { it.isNotBlank() }
            ?: details?.posterUrl.orEmpty()

        resolveAndStart(
            gen = gen,
            addon = addon,
            addonId = addonId.ifBlank { "streamcore" },
            mediaUrl = mediaUrl,
            episodeData = episodeData,
            season = currentSeason,
            episode = currentEpisode,
            title = resolvedTitle,
            showTitle = showTitle,
            posterUrl = resolvedPoster,
            episodes = episodes,
            episodeIndex = currentIndex,
        )
    }

    private suspend fun resolveAndStart(
        gen: Long,
        addon: InstalledAddonEntity?,
        addonId: String,
        mediaUrl: String,
        episodeData: String,
        season: Int,
        episode: Int,
        title: String,
        showTitle: String,
        posterUrl: String,
        episodes: List<EpisodeItem>,
        episodeIndex: Int,
    ) {
        if (episodeData.isBlank()) {
            fail(gen, "This episode has no playable link data.")
            return
        }

        val handoffKey = playerHandoffKey(addonId, mediaUrl, episodeData)
        currentHandoffKey = handoffKey
        val allLinks = PlayerLinkHandoff.take(handoffKey) ?: run {
            if (addon != null) {
                val linksResult = app.addonRuntime.loadLinks(
                    addon = addon.toAddonManifest(),
                    episodeData = episodeData,
                    cachedScript = addon.cachedScript.ifBlank { null },
                )
                if (gen != generation.get()) return
                linksResult.getOrElse { error ->
                    fail(
                        gen,
                        ContentUnifier.maskErrorMessage(
                            error.message,
                            "Could not load this title right now. Please try again.",
                        ),
                    )
                    return
                }
            } else {
                val nativeLinks = streamEngine.loadLinks(
                    episodeData = episodeData,
                    title = showTitle.ifBlank { title },
                    mediaPageUrl = mediaUrl,
                    isSeries = episodes.isNotEmpty() || episode > 0,
                    season = season,
                    episode = episode,
                )
                if (gen != generation.get()) return
                nativeLinks
            }
        }
        if (gen != generation.get()) return

        val pending = PlayerLinkHandoff.latestFor(handoffKey)
        val links = (allLinks + pending)
            .filter { it.url.isNotBlank() }
            .distinctBy { it.url }
            .take(3)
        if (links.isEmpty()) {
            fail(gen, "No playable video stream found for this title")
            return
        }

        val saved = if (mediaUrl.isNotBlank()) {
            historyDao.get(mediaUrl, addonId, season, episode)
        } else {
            null
        }
        if (gen != generation.get()) return

        failedLinkIndexes.clear()
        val startPositionMs = saved?.let { resumePosition(it) } ?: 0L
        val settings = _uiState.value.settings
        val index = selectDefaultLinkIndex(links, settings.defaultQuality)
        val selected = links[index]
        val subtitles = selected.subtitles
            .filter { it.url.isNotBlank() }
            .distinctBy { it.lang.lowercase() to it.url }

        _uiState.update { state ->
            state.copy(
                addonId = addonId,
                mediaUrl = mediaUrl,
                episodeData = episodeData,
                title = title,
                showTitle = showTitle,
                posterUrl = posterUrl,
                season = season,
                episode = episode,
                episodes = episodes,
                currentEpisodeIndex = episodeIndex,
                links = links,
                selectedLinkIndex = index,
                subtitles = subtitles,
                isLoading = false,
                error = null,
                notice = null,
                playRequest = PlayRequest(
                    id = requestIds.incrementAndGet(),
                    link = selected,
                    startPositionMs = startPositionMs,
                    playWhenReady = true,
                ),
            )
        }
    }

    private fun switchEpisode(index: Int) {
        val current = _uiState.value
        val target = current.episodes.getOrNull(index) ?: return
        val data = target.data.ifBlank { target.id }
        if (data.isBlank() || current.addonId.isBlank() || current.mediaUrl.isBlank()) return

        val gen = generation.incrementAndGet()
        loadJob?.cancel()
        val targetSeason = target.season ?: 0
        val targetEpisode = target.episode ?: 0
        val targetTitle = episodeTitle(current.showTitle, target)
        val targetPoster = target.posterUrl.takeIf { it.isNotBlank() } ?: current.posterUrl

        _uiState.update { state ->
            state.copy(
                episodeData = data,
                season = targetSeason,
                episode = targetEpisode,
                title = targetTitle,
                posterUrl = targetPoster,
                currentEpisodeIndex = index,
                isLoading = true,
                error = null,
                notice = null,
                links = emptyList(),
                selectedLinkIndex = 0,
                subtitles = emptyList(),
                playRequest = null,
            )
        }

        loadJob = viewModelScope.launch {
            val addon = addonDao.getById(current.addonId)
            if (gen != generation.get()) return@launch
            val nativeFlow = addon == null && (current.addonId.isBlank() || current.addonId == "streamcore")
            if (addon == null && !nativeFlow) {
                fail(gen, "This add-on is not installed. Enable or install it in Extensions.")
                return@launch
            }
            resolveAndStart(
                gen = gen,
                addon = addon,
                addonId = current.addonId.ifBlank { "streamcore" },
                mediaUrl = current.mediaUrl,
                episodeData = data,
                season = targetSeason,
                episode = targetEpisode,
                title = targetTitle,
                showTitle = current.showTitle,
                posterUrl = targetPoster,
                episodes = current.episodes,
                episodeIndex = index,
            )
        }
    }

    private fun fail(gen: Long, message: String) {
        if (gen != generation.get()) return
        _uiState.update { state ->
            state.copy(
                isLoading = false,
                error = message,
                notice = null,
                playRequest = null,
                links = emptyList(),
                selectedLinkIndex = 0,
                subtitles = emptyList(),
            )
        }
    }

    private fun findEpisodeIndex(
        episodes: List<EpisodeItem>,
        episodeData: String,
        season: Int,
        episode: Int,
    ): Int {
        if (episodes.isEmpty()) return -1
        val byData = episodes.indexOfFirst { it.data.isNotBlank() && it.data == episodeData }
        if (byData >= 0) return byData
        val byId = episodes.indexOfFirst { it.id.isNotBlank() && it.id == episodeData }
        if (byId >= 0) return byId
        return episodes.indexOfFirst {
            it.data.isNotBlank() && (it.season ?: 0) == season && (it.episode ?: 0) == episode
        }
    }

    private fun resumePosition(entry: WatchHistoryEntity): Long {
        val position = entry.positionMs
        if (position <= 0L) return 0L
        val duration = entry.durationMs
        if (duration <= 0L) return position
        return if (position < (duration * 0.9).toLong()) position else 0L
    }
}

internal fun selectDefaultLinkIndex(links: List<StreamLink>, quality: DefaultQuality): Int {
    if (links.isEmpty()) return 0
    val scores = links.map { linkQualityScore(it) }
    if (quality == DefaultQuality.AUTO) {
        val best = scores.maxOrNull() ?: 0
        return if (best > 0) scores.indexOfFirst { it == best }.coerceAtLeast(0) else 0
    }
    val target = when (quality) {
        DefaultQuality.P1080 -> 1080
        DefaultQuality.P720 -> 720
        DefaultQuality.AUTO -> 0
    }
    val candidates = links.indices.filter { scores[it] > 0 }
    if (candidates.isEmpty()) return 0
    return candidates.minByOrNull { abs(scores[it] - target) } ?: 0
}

private fun linkQualityScore(link: StreamLink): Int {
    val text = "${link.quality} ${link.name} ${link.url}".lowercase()
    return when {
        text.contains("2160") || text.contains("4k") -> 2160
        text.contains("1440") -> 1440
        text.contains("1080") || text.contains("fhd") -> 1080
        text.contains("720") || text.contains("hd") -> 720
        text.contains("480") -> 480
        text.contains("360") -> 360
        else -> 0
    }
}

private fun episodeTitle(showTitle: String, episode: EpisodeItem): String {
    val label = episodeLabel(episode.season, episode.episode)
    val name = episode.name.trim()
    val show = showTitle.trim()
    return when {
        label == "Movie" -> show.ifBlank { name }.ifBlank { "Movie" }
        name.isNotBlank() -> name
        else -> if (show.isNotBlank()) "$show • $label" else label
    }
}
