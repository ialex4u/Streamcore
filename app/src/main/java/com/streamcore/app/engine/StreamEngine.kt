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
        val parsed = parseEpisodeData(episodeData)
        val stremioType = parsed.type
        val id = parsed.id
        val season = parsed.season
        val episode = parsed.episode

        // Resolve metadata from Cinemeta to get exact imdb_id, tmdb id, name, year.
        var imdbId = if (id.startsWith("tt")) id else ""
        var tmdbId = ""
        var resolvedTitle = title
        var resolvedYear: Int? = null
        var isAnime = stremioType == "anime"
        runCatching {
            val text = fetchText("https://v3-cinemeta.strem.io/meta/$stremioType/$id.json")
            val root = parseJson(text)
            val meta = root?.get("meta") as? JsonObject
            if (meta != null) {
                val metaId = meta.str("id")
                if (metaId.startsWith("tt")) imdbId = metaId
                if (imdbId.isBlank()) {
                    val alt = meta.str("imdb_id")
                    if (alt.startsWith("tt")) imdbId = alt
                }
                tmdbId = meta.str("moviedb_id").ifBlank { meta.str("tmdb_id") }
                    .ifBlank { meta.str("tmdbId") }.ifBlank { meta.str("movieDbId") }
                if (tmdbId.isBlank()) {
                    val ids = meta["ids"] as? JsonObject
                    tmdbId = ids?.str("tmdb").orEmpty().ifBlank { ids?.str("moviedb").orEmpty() }
                }
                val name = meta.str("name").ifBlank { meta.str("title") }
                if (name.isNotBlank()) resolvedTitle = name
                resolvedYear = parseYear(meta.str("releaseInfo").ifBlank { meta.str("year") })
                val genres = meta["genres"]?.toString().orEmpty().lowercase()
                if (genres.contains("anime") || stremioType == "anime") isAnime = true
            }
        }

        val encodedTitle = URLEncoder.encode(resolvedTitle, Charsets.UTF_8.name()).replace("+", "%20")
        val slug = toSlug(resolvedTitle)

        val candidates = mutableListOf<String>()
        if (isAnime) {
            if (slug.isNotBlank() && episode > 0) candidates += "https://miruro.to/watch/$slug-episode-$episode"
            if (slug.isNotBlank()) candidates += "https://animepahe.pw/play/$slug"
            if (slug.isNotBlank() && episode > 0) candidates += "https://kaa.al/watch/$slug/ep-$episode"
            candidates += "https://watchanimeworld.one/?s=$encodedTitle"
            candidates += "https://animesalt.cx/?s=$encodedTitle"
            candidates += "https://toonworld4all.me/?s=$encodedTitle"
        } else {
            // Movies & series embeds
            if (tmdbId.isNotBlank()) {
                candidates += "https://rivestream.app/embed?type=${if (stremioType == "movie") "movie" else "tv"}&id=$tmdbId" +
                    (if (stremioType != "movie") "&season=$season&episode=$episode" else "")
                candidates += "https://1flow.st/embed/movie/$tmdbId"
                candidates += "https://flickystream.mov/embed/movie/$tmdbId"
                candidates += "https://primeflix.to/embed/movie/$tmdbId"
                candidates += "https://netplayz.top/embed/movie/$tmdbId"
            }
            if (imdbId.isNotBlank()) {
                candidates += "https://1waves.gd/embed/movie/$imdbId"
            }
            // Indian TBCPL title-search hosts
            val indianHosts = listOf(
                "prmovies.farm", "desicinemas.pk", "new1.bollyflix.tours", "1vegamovies.baby",
                "new18.hdhub4u.cl", "moviesmod.free", "1tamilblasters.shop",
            )
            for (host in indianHosts) {
                candidates += "https://$host/?s=$encodedTitle"
            }
        }

        val captured = mutableListOf<StreamLink>()
        val seenUrls = mutableSetOf<String>()
        for (candidate in candidates) {
            if (captured.size >= 3) break
            runCatching {
                val links = extractor.extractStreams(candidate)
                for (link in links) {
                    val url = link.url.trim()
                    if (url.isBlank() || url in seenUrls) continue
                    // Filter tiny preview clips by heuristic (already in extractor, double-check)
                    if (url.lowercase().contains("preview") || url.lowercase().contains("thumb")) continue
                    seenUrls += url
                    captured += link.copy(
                        source = "Server ${captured.size + 1}",
                        name = "Server ${captured.size + 1}",
                    )
                    if (captured.size >= 3) break
                }
            }
        }

        return captured.distinctBy { it.url.trim() }.take(3)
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

    private data class ParsedEpisode(val type: String, val id: String, val season: Int, val episode: Int)

    private fun parseEpisodeData(raw: String): ParsedEpisode {
        val trimmed = raw.trim()
        val parts = trimmed.split(':')
        val type = parts.getOrNull(0)?.lowercase()?.takeIf { it in setOf("movie", "series", "anime", "tv") } ?: "movie"
        val id = parts.getOrNull(1).orEmpty().ifBlank { trimmed }
        val season = parts.getOrNull(2)?.toIntOrNull() ?: 0
        val episode = parts.getOrNull(3)?.toIntOrNull() ?: if (type == "movie") 0 else 1
        return ParsedEpisode(type, id, season, episode)
    }

    private fun parseYear(text: String): Int? {
        val match = Regex("(19|20)\\d{2}").find(text) ?: return null
        return match.value.toIntOrNull()
    }

    private fun toSlug(title: String): String {
        return title.lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
    }
}

private fun JsonObject.str(key: String): String = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.toIntOrNull()