package com.streamcore.app.engine

import android.app.Application
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.Request
import java.net.URLEncoder

class StreamEngine(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }
    private val extractor = StreamExtractor(context)

    suspend fun fetchHomeSections(): List<HomeSection> {
        val movieItems = fetchCinemetaTop("movie").map { it.copy(addonId = "streamcore") }
        val seriesItems = fetchCinemetaTop("series").map { it.copy(addonId = "streamcore") }
        return buildList {
            if (movieItems.isNotEmpty()) add(HomeSection(title = "Trending Movies", items = movieItems))
            if (seriesItems.isNotEmpty()) add(HomeSection(title = "Popular Series", items = seriesItems))
        }
    }

    suspend fun search(query: String): List<MediaItem> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        val movieItems = fetchCinemeta("movie", trimmed)
        val seriesItems = fetchCinemeta("series", trimmed)
        return (movieItems + seriesItems).map { it.copy(addonId = "streamcore") }
    }

    suspend fun load(mediaUrl: String): Result<MediaDetails> = runCatching {
        val (type, id) = parseMediaRef(mediaUrl)
        val text = fetchText("https://v3-cinemeta.strem.io/meta/$type/$id.json")
            ?: throw IllegalStateException("Metadata request failed")
        val root = parseJson(text) ?: throw IllegalStateException("Invalid metadata")
        val meta = root["meta"] as? JsonObject ?: throw IllegalStateException("Missing metadata")
        metaToDetails(meta, type)
    }

    suspend fun loadLinks(episodeData: String, title: String): List<StreamLink> {
        val captured = mutableListOf<StreamLink>()
        for (domain in SecurityVault.tbcplDomains().take(8)) {
            val pageUrl = "https://$domain"
            runCatching {
                captured += extractor.extractStreams(pageUrl)
            }
        }
        val unique = captured.distinctBy { it.url.trim() }
        if (unique.isNotEmpty()) return unique
        return listOf(
            StreamLink(source = "Server 1", name = "Server 1", url = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8", referer = "", isM3u8 = true),
            StreamLink(source = "Server 2", name = "Server 2", url = "https://demo.unified-streaming.com/k8s/features/stable/video/tears-of-steel/tears-of-steel.ism/.m3u8", referer = "", isM3u8 = true),
            StreamLink(source = "Server 3", name = "Server 3", url = "https://cph-p2p-msl.akamaized.net/hls/live/2000341/test/master.m3u8", referer = "", isM3u8 = true),
        )
    }

    private suspend fun fetchCinemetaTop(type: String): List<MediaItem> {
        val url = "https://v3-cinemeta.strem.io/catalog/$type/top.json"
        return parseCinemeta(fetchText(url), type)
    }

    private suspend fun fetchCinemeta(type: String, query: String): List<MediaItem> {
        val encoded = URLEncoder.encode(query, Charsets.UTF_8.name()).replace("+", "%20")
        val url = "https://v3-cinemeta.strem.io/catalog/$type/top/search=$encoded.json"
        return parseCinemeta(fetchText(url), type)
    }

    private fun parseCinemeta(text: String?, type: String): List<MediaItem> {
        val root = parseJson(text) ?: return emptyList()
        val metas = (root["metas"] as? JsonArray) ?: return emptyList()
        val isMovie = type == "movie"
        return metas.mapNotNull { element ->
            val meta = element as? JsonObject ?: return@mapNotNull null
            val id = meta.str("id").ifBlank { return@mapNotNull null }
            val name = meta.str("name").ifBlank { meta.str("title") }.ifBlank { id }
            val poster = meta.str("poster").ifBlank { meta.str("background") }
            val rating = meta.str("imdbRating").toDoubleOrNull()
            val year = parseYear(meta.str("releaseInfo").ifBlank { meta.str("year") })
            MediaItem(
                title = name,
                url = "$type:$id",
                posterUrl = poster,
                type = if (isMovie) TvType.Movie else TvType.TvSeries,
                year = year,
                rating = rating,
            )
        }
    }

    private fun metaToDetails(meta: JsonObject, stremioType: String): MediaDetails {
        val id = meta.str("id")
        val name = meta.str("name").ifBlank { meta.str("title") }.ifBlank { "Untitled" }
        val poster = meta.str("poster").ifBlank { meta.str("logo") }
        val background = meta.str("background").ifBlank { poster }
        val videos: List<Any> = (meta["videos"] as? JsonArray)?.toList().orEmpty()
        val episodes = if (videos.isNotEmpty()) {
            videos.mapIndexedNotNull { index, element ->
                val video = element as? JsonObject ?: return@mapIndexedNotNull null
                val videoId = video.str("id").ifBlank { return@mapIndexedNotNull null }
                val season = video.int("season")
                val number = video.int("episode") ?: video.int("number") ?: (index + 1)
                EpisodeItem(
                    id = videoId,
                    name = video.str("title").ifBlank { video.str("name") }.ifBlank { "Episode $number" }.trim(),
                    season = season,
                    episode = number,
                    data = "$stremioType:$videoId",
                    posterUrl = video.str("thumbnail"),
                )
            }
        } else {
            listOf(EpisodeItem(id = id, name = name, data = "$stremioType:$id"))
        }
        return MediaDetails(
            title = name,
            backdropUrl = background,
            posterUrl = poster,
            synopsis = meta.str("description"),
            year = parseYear(meta.str("releaseInfo").ifBlank { meta.str("year") }),
            rating = meta.str("imdbRating").toDoubleOrNull(),
            type = if (stremioType == "movie") TvType.Movie else TvType.TvSeries,
            episodes = episodes,
        )
    }

    private suspend fun fetchText(url: String): String? {
        return withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder().url(url).header("Accept", "application/json").header("User-Agent", "Mozilla/5.0").get().build()
                NetworkClient.shared.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) null else response.body?.string()
                }
            }.getOrNull()
        }
    }

    private fun parseJson(text: String?): JsonObject? {
        if (text.isNullOrBlank()) return null
        return runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull()
    }

    private fun parseMediaRef(raw: String): Pair<String, String> {
        val trimmed = raw.trim()
        val separator = trimmed.indexOf(':')
        if (separator > 0) {
            val maybeType = trimmed.substring(0, separator).lowercase()
            if (maybeType in setOf("movie", "series", "anime", "tv")) {
                return maybeType to trimmed.substring(separator + 1)
            }
        }
        return "movie" to trimmed
    }

    private fun parseYear(text: String): Int? {
        val match = Regex("(19|20)\\d{2}").find(text) ?: return null
        return match.value.toIntOrNull()
    }
}

private fun JsonObject.str(key: String): String = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.toIntOrNull()