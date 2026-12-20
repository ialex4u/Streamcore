package com.streamcore.app.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.Request
import java.net.URLEncoder
import java.text.Normalizer
import java.util.Locale

/**
 * Spelling-tolerant title matching used by search ranking, live filtering and metadata
 * resolution. "mathrubhumi" matches "Maatrubhumi" and "tiitans" matches "Titans".
 */
object FuzzyMatcher {
    private val gapRegex = Regex("[^a-z0-9]+")
    private val silentHRegex = Regex("([tdkgb])h")
    private val doubleRegex = Regex("(.)\\1+")
    private val wordSplitRegex = Regex("[^a-z0-9]+")

    fun normalize(text: String): String {
        val decomposed = Normalizer.normalize(text, Normalizer.Form.NFD)
        return decomposed.lowercase(Locale.ROOT).replace(gapRegex, "")
    }

    /**
     * Consonant-style skeleton: drops the silent h after t/d/k/g/b and collapses doubled
     * letters, so "mathrubhumi" -> "matrubumi" and "Maatrubhumi" -> "matrubumi".
     */
    fun skeleton(text: String): String {
        val normalized = normalize(text)
        if (normalized.isEmpty()) return ""
        val noSilentH = silentHRegex.replace(normalized) { it.groupValues[1] }
        return doubleRegex.replace(noSilentH, "$1")
    }

    fun editDistance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            val swap = prev
            prev = cur
            cur = swap
        }
        return prev[b.length]
    }

    fun similarity(a: String, b: String): Double {
        val na = normalize(a)
        val nb = normalize(b)
        if (na.isEmpty() || nb.isEmpty()) return 0.0
        if (na == nb) return 1.0
        val sa = skeleton(a)
        val sb = skeleton(b)
        if (sa == sb) return 1.0
        if (nb.contains(na) || na.contains(nb)) return 0.93
        if (sa.isNotEmpty() && sb.isNotEmpty() && (sb.contains(sa) || sa.contains(sb))) return 0.9
        val dist = editDistance(sa, sb)
        val maxLen = maxOf(sa.length, sb.length).coerceAtLeast(1)
        return (1.0 - dist.toDouble() / maxLen).coerceIn(0.0, 1.0)
    }

    private fun words(text: String): List<String> =
        text.lowercase(Locale.ROOT).split(wordSplitRegex).filter { it.length >= 2 }

    /** True when every query word matches the text exactly or fuzzily. */
    fun matches(query: String, text: String): Boolean {
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) return true
        val hayNorm = normalize(text)
        if (hayNorm.isEmpty()) return false
        val qNorm = normalize(q)
        if (qNorm.isEmpty()) return false
        if (hayNorm.contains(qNorm)) return true
        val qSkel = skeleton(q)
        val haySkel = skeleton(text)
        if (qSkel.isNotEmpty() && haySkel.contains(qSkel)) return true
        val hayWords = words(text)
        if (hayWords.isEmpty()) return false
        val qWords = words(q).ifEmpty { listOf(q) }
        val hayWordNorms = hayWords.map { normalize(it) }
        val hayWordSkeletons = hayWords.map { skeleton(it) }
        return qWords.all { token ->
            val tokenNorm = normalize(token)
            val tokenSkel = skeleton(token)
            hayWordNorms.any { it.isNotEmpty() && (it.contains(tokenNorm) || tokenNorm.contains(it)) } ||
                hayWordSkeletons.any { sk ->
                    sk.isNotEmpty() && (sk.contains(tokenSkel) || tokenSkel.contains(sk) || similarity(token, sk) >= 0.8)
                }
        }
    }

    /** 0..1 score used to rank search results. */
    fun score(query: String, title: String): Double {
        val q = query.trim()
        if (q.isEmpty() || title.isBlank()) return 0.0
        val full = similarity(q, title)
        val bestWord = words(title).maxOfOrNull { similarity(q, it) } ?: 0.0
        return maxOf(full, bestWord)
    }
}

data class MetaInfo(
    val id: String = "",
    val source: String = "",
    val imdbId: String = "",
    val tmdbId: String = "",
    val name: String = "",
    val year: Int? = null,
    val posterUrl: String = "",
    val backgroundUrl: String = "",
    val synopsis: String = "",
    val rating: Double? = null,
    val genres: String = "",
    val type: TvType = TvType.Movie,
    val episodes: List<EpisodeItem> = emptyList(),
    val language: String = "",
    val region: String = "",
    val tags: String = "",
)

/**
 * Metadata-only catalog helper (Cinemeta + Anime Kitsu).
 * It supplies posters, titles, years and IMDb / TMDB ids. It never supplies stream links:
 * all playback stays on the TBCPL / w2w.lol website pool.
 */
object MetadataCatalog {
    const val CINEMETA = "v3-cinemeta.strem.io"
    const val KITSU = "anime-kitsu.strem.fun"

    private const val UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    val indianLanguages = listOf(
        "Hindi" to "Hindi",
        "Bollywood" to "Hindi",
        "Tamil" to "Tamil",
        "Telugu" to "Telugu",
        "Malayalam" to "Malayalam",
        "Kannada" to "Kannada",
    )

    fun isMetadataUrl(url: String): Boolean {
        val host = hostOf(url)
        return host == CINEMETA || host == KITSU
    }

    fun metaUrl(type: String, id: String): String = "https://$CINEMETA/meta/$type/$id.json"

    fun kitsuMetaUrl(id: String): String = "https://$KITSU/meta/anime/$id.json"

    /** Discovery rows for Home: trending + Indian hits + anime. */
    suspend fun discoverCatalog(): List<MediaItem> = coroutineScope {
        val trending = async(Dispatchers.IO) { runCatching { trendingRows() }.getOrDefault(emptyList()) }
        val indian = async(Dispatchers.IO) { runCatching { indianRows() }.getOrDefault(emptyList()) }
        val anime = async(Dispatchers.IO) { runCatching { animeRow() }.getOrDefault(emptyList()) }
        trending.await() + indian.await() + anime.await()
    }

    private suspend fun trendingRows(): List<MediaItem> = coroutineScope {
        listOf(
            async(Dispatchers.IO) {
                withTimeoutOrNull(7000L) {
                    catalogItems("https://$CINEMETA/catalog/movie/top.json", "movie")
                }.orEmpty()
            },
            async(Dispatchers.IO) {
                withTimeoutOrNull(7000L) {
                    catalogItems("https://$CINEMETA/catalog/series/top.json", "series")
                }.orEmpty()
            },
        ).awaitAll().flatten()
    }

    private suspend fun indianRows(): List<MediaItem> = coroutineScope {
        indianLanguages.map { (query, language) ->
            async(Dispatchers.IO) {
                withTimeoutOrNull(8000L) {
                    val movies = searchCinemetaRaw(query, "movie")
                    val series = searchCinemetaRaw(query, "series")
                    (movies + series).take(18).map { info ->
                        info.toMediaItem()
                            .copy(
                                region = "India",
                                language = language,
                                tags = (info.tags + " India $language Bollywood").trim(),
                            )
                    }
                }.orEmpty()
            }
        }.awaitAll().flatten()
    }

    private suspend fun animeRow(): List<MediaItem> = withContext(Dispatchers.IO) {
        withTimeoutOrNull(8000L) {
            val body = httpGet("https://$KITSU/catalog/anime/kitsu-anime-list.json") ?: return@withTimeoutOrNull emptyList()
            val metas = parseObject(body)?.array("metas") ?: return@withTimeoutOrNull emptyList()
            metas.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val info = parseKitsuItem(obj) ?: return@mapNotNull null
                info.toMediaItem()
            }
        }.orEmpty()
    }

    private suspend fun catalogItems(url: String, type: String): List<MediaItem> {
        val body = httpGet(url) ?: return emptyList()
        val metas = parseObject(body)?.array("metas") ?: return emptyList()
        return metas.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            parseCinemetaItem(obj, type)?.toMediaItem()
        }
    }

    /** Search Cinemeta (movies + series) and Anime Kitsu in parallel. */
    suspend fun search(query: String): List<MediaItem> = coroutineScope {
        listOf(
            async(Dispatchers.IO) {
                withTimeoutOrNull(8000L) { searchCinemetaRaw(query, "movie") }.orEmpty().map { it.toMediaItem() }
            },
            async(Dispatchers.IO) {
                withTimeoutOrNull(8000L) { searchCinemetaRaw(query, "series") }.orEmpty().map { it.toMediaItem() }
            },
            async(Dispatchers.IO) {
                withTimeoutOrNull(8000L) { searchKitsuRaw(query) }.orEmpty().map { it.toMediaItem() }
            },
        ).awaitAll().flatten()
    }

    private suspend fun searchCinemetaRaw(query: String, type: String): List<MetaInfo> {
        val body = httpGet("https://$CINEMETA/catalog/$type/top/search=${encode(query)}.json") ?: return emptyList()
        val metas = parseObject(body)?.array("metas") ?: return emptyList()
        return metas.mapNotNull { element ->
            (element as? JsonObject)?.let { parseCinemetaItem(it, type) }
        }
    }

    private suspend fun searchKitsuRaw(query: String): List<MetaInfo> {
        val body = httpGet("https://$KITSU/catalog/anime/kitsu-anime-list/search=${encode(query)}.json")
            ?: return emptyList()
        val metas = parseObject(body)?.array("metas") ?: return emptyList()
        return metas.mapNotNull { element ->
            (element as? JsonObject)?.let { parseKitsuItem(it) }
        }
    }

    /** Fetch metadata for a saved Cinemeta or Kitsu meta URL. */
    suspend fun fetchMeta(url: String): MetaInfo? {
        val host = hostOf(url)
        val after = url.substringAfter("://", "").substringAfter('/', "")
        return when (host) {
            KITSU -> {
                val id = after.substringAfter("meta/anime/", "").substringBefore('?').removeSuffix(".json")
                if (id.isBlank()) null else metaKitsu(id)
            }
            CINEMETA -> {
                val type = after.substringAfter("meta/", "").substringBefore('/')
                val id = after.substringAfter("meta/$type/", "").substringBefore('?').removeSuffix(".json")
                if (type.isBlank() || id.isBlank()) null else metaCinemeta(type, id)
            }
            else -> null
        }
    }

    private suspend fun metaCinemeta(type: String, id: String): MetaInfo? {
        val body = httpGet(metaUrl(type, id)) ?: return null
        val meta = parseObject(body)?.obj("meta") ?: return null
        val tvType = if (type == "series") TvType.TvSeries else TvType.Movie
        return parseCinemetaMeta(meta, tvType)
    }

    private suspend fun metaKitsu(id: String): MetaInfo? {
        val body = httpGet(kitsuMetaUrl(id)) ?: return null
        val meta = parseObject(body)?.obj("meta") ?: return null
        return parseKitsuMeta(meta)
    }

    /**
     * Resolve the numeric TMDB id and IMDb id for a cleaned title.
     * Uses a known IMDb id first, then a fuzzy search on Cinemeta and Kitsu.
     */
    suspend fun resolveMeta(rawTitle: String, imdbId: String?, isSeries: Boolean): MetaInfo? {
        val title = rawTitle.trim()
        if (!imdbId.isNullOrBlank() && imdbId.startsWith("tt")) {
            val types = if (isSeries) listOf("series", "movie") else listOf("movie", "series")
            for (type in types) {
                val meta = withTimeoutOrNull(6000L) { runCatching { metaCinemeta(type, imdbId) }.getOrNull() }
                if (meta != null && (meta.tmdbId.isNotBlank() || meta.imdbId.isNotBlank())) return meta
            }
        }
        if (title.isBlank()) return null

        val queries = LinkedHashSet<String>()
        queries.add(title)
        title.substringBefore(':').trim().takeIf { it.length >= 2 }?.let { queries.add(it) }

        var best: MetaInfo? = null
        var bestScore = 0.0
        for (q in queries) {
            val candidates = coroutineScope {
                listOf(
                    async(Dispatchers.IO) {
                        withTimeoutOrNull(6000L) { runCatching { searchCinemetaRaw(q, "movie") }.getOrNull() }.orEmpty()
                    },
                    async(Dispatchers.IO) {
                        withTimeoutOrNull(6000L) { runCatching { searchCinemetaRaw(q, "series") }.getOrNull() }.orEmpty()
                    },
                    async(Dispatchers.IO) {
                        withTimeoutOrNull(6000L) { runCatching { searchKitsuRaw(q) }.getOrNull() }.orEmpty()
                    },
                ).awaitAll().flatten()
            }
            for (candidate in candidates) {
                val score = FuzzyMatcher.score(q, candidate.name)
                if (score >= 0.6 && score > bestScore) {
                    bestScore = score
                    best = candidate
                }
            }
            if (bestScore >= 0.85) break
        }
        val match = best ?: return null

        if (match.source == KITSU) {
            val kitsuMeta = withTimeoutOrNull(6000L) { runCatching { metaKitsu(match.id) }.getOrNull() } ?: match
            val tt = kitsuMeta.imdbId.ifBlank { match.imdbId }
            if (tt.startsWith("tt")) {
                for (type in listOf("series", "movie")) {
                    val meta = withTimeoutOrNull(6000L) { runCatching { metaCinemeta(type, tt) }.getOrNull() }
                    if (meta != null && meta.tmdbId.isNotBlank()) return meta
                }
            }
            return kitsuMeta
        }
        // Cinemeta catalog entries may lack moviedb_id; the full meta carries it.
        val type = if (match.type == TvType.TvSeries) "series" else "movie"
        val full = withTimeoutOrNull(6000L) { runCatching { metaCinemeta(type, match.id) }.getOrNull() }
        return full ?: match
    }

    private fun parseCinemetaItem(obj: JsonObject, type: String): MetaInfo? {
        val id = obj.str("id").ifBlank { obj.str("imdb_id") }
        if (id.isBlank()) return null
        val name = obj.str("name").trim()
        if (name.isBlank()) return null
        val imdb = obj.str("imdb_id").ifBlank { if (id.startsWith("tt")) id else "" }
        val genres = obj.stringList("genres").ifEmpty { obj.stringList("genre") }.joinToString(", ")
        return MetaInfo(
            id = id,
            source = CINEMETA,
            imdbId = imdb,
            name = name,
            year = parseYear(obj.str("releaseInfo").ifBlank { obj.str("year") }),
            posterUrl = obj.str("poster").ifBlank { obj.str("background") },
            backgroundUrl = obj.str("background").ifBlank { obj.str("poster") },
            synopsis = obj.str("description"),
            rating = obj.str("imdbRating").toDoubleOrNull(),
            genres = genres,
            type = if (type == "series") TvType.TvSeries else TvType.Movie,
            tags = (name + " " + genres).trim(),
        )
    }

    private fun parseCinemetaMeta(obj: JsonObject, tvType: TvType): MetaInfo {
        val id = obj.str("id").ifBlank { obj.str("imdb_id") }
        val name = obj.str("name").trim()
        val imdb = obj.str("imdb_id").ifBlank { if (id.startsWith("tt")) id else "" }
        val genres = obj.stringList("genres").ifEmpty { obj.stringList("genre") }.joinToString(", ")
        val country = obj.str("country")
        val region = when {
            country.contains("India", ignoreCase = true) -> "India"
            country.contains("United States", ignoreCase = true) -> "United States"
            country.contains("Japan", ignoreCase = true) -> "Japan"
            country.contains("Korea", ignoreCase = true) -> "Korea"
            else -> ""
        }
        val language = guessLanguage(listOf(name, genres, obj.str("description")), if (region == "India") "Hindi" else "")
        val episodes = if (tvType == TvType.Movie) {
            emptyList()
        } else {
            parseCinemetaVideos(obj.array("videos"))
        }
        return MetaInfo(
            id = id,
            source = CINEMETA,
            imdbId = imdb,
            tmdbId = obj.str("moviedb_id").ifBlank { obj.str("tmdb_id") }
                .takeIf { value -> Regex("\\d+").matches(value) }.orEmpty(),
            name = name,
            year = parseYear(obj.str("year").ifBlank { obj.str("releaseInfo") }),
            posterUrl = obj.str("poster").ifBlank { obj.str("background") },
            backgroundUrl = obj.str("background").ifBlank { obj.str("poster") },
            synopsis = obj.str("description"),
            rating = obj.str("imdbRating").toDoubleOrNull(),
            genres = genres,
            type = tvType,
            episodes = episodes,
            language = language,
            region = region,
            tags = (name + " " + genres + " " + language + " " + region).trim(),
        )
    }

    private fun parseCinemetaVideos(videos: List<JsonObject>): List<EpisodeItem> {
        val parsed = videos.mapNotNull { obj ->
            val season = obj.str("season").toIntOrNull() ?: 0
            val episode = obj.str("episode").toIntOrNull() ?: obj.str("number").toIntOrNull() ?: return@mapNotNull null
            val videoId = obj.str("id").ifBlank { "s${season}e$episode" }
            val name = obj.str("name").trim().ifBlank { "Episode $episode" }
            EpisodeItem(
                id = videoId,
                name = name,
                season = season,
                episode = episode,
                data = videoId,
                posterUrl = obj.str("thumbnail"),
            )
        }
        val main = parsed.filter { (it.season ?: 0) >= 1 }
        return (main.ifEmpty { parsed }).sortedWith(compareBy({ it.season ?: 0 }, { it.episode ?: 0 }))
    }

    private fun parseKitsuItem(obj: JsonObject): MetaInfo? {
        val id = obj.str("id")
        if (id.isBlank()) return null
        val name = obj.str("name").trim()
        if (name.isBlank()) return null
        val genres = obj.stringList("genres").joinToString(", ")
        val aliases = obj.stringList("aliases").joinToString(" ")
        val imdb = obj.str("imdb_id")
        return MetaInfo(
            id = id,
            source = KITSU,
            imdbId = imdb,
            name = name,
            year = parseYear(obj.str("releaseInfo").ifBlank { obj.str("year") }),
            posterUrl = obj.str("poster").ifBlank { obj.str("background") },
            backgroundUrl = obj.str("background").ifBlank { obj.str("poster") },
            synopsis = obj.str("description"),
            rating = obj.str("imdbRating").toDoubleOrNull(),
            genres = genres,
            type = TvType.Anime,
            language = "Japanese",
            region = "Japan",
            tags = (name + " " + aliases + " " + genres + " Japan Japanese Anime").trim(),
        )
    }

    private fun parseKitsuMeta(obj: JsonObject): MetaInfo {
        val id = obj.str("id")
        val name = obj.str("name").trim()
        val genres = obj.stringList("genres").joinToString(", ")
        val aliases = obj.stringList("aliases").joinToString(" ")
        val videos = obj.array("videos").mapNotNull { element ->
            val video = element as? JsonObject ?: return@mapNotNull null
            val season = video.str("season").toIntOrNull() ?: 1
            val episode = video.str("episode").toIntOrNull() ?: video.str("number").toIntOrNull() ?: return@mapNotNull null
            val videoId = video.str("id").ifBlank { "$id:$season:$episode" }
            EpisodeItem(
                id = videoId,
                name = video.str("title").ifBlank { video.str("name") }.trim().ifBlank { "Episode $episode" },
                season = season,
                episode = episode,
                data = videoId,
                posterUrl = video.str("thumbnail"),
            )
        }.sortedWith(compareBy({ it.season ?: 0 }, { it.episode ?: 0 }))
        return MetaInfo(
            id = id,
            source = KITSU,
            imdbId = obj.str("imdb_id"),
            name = name,
            year = parseYear(obj.str("year").ifBlank { obj.str("releaseInfo") }),
            posterUrl = obj.str("poster").ifBlank { obj.str("background") },
            backgroundUrl = obj.str("background").ifBlank { obj.str("poster") },
            synopsis = obj.str("description"),
            rating = obj.str("imdbRating").toDoubleOrNull(),
            genres = genres,
            type = TvType.Anime,
            episodes = videos,
            language = "Japanese",
            region = "Japan",
            tags = (name + " " + aliases + " " + genres + " Japan Japanese Anime").trim(),
        )
    }

    private fun MetaInfo.toMediaItem(): MediaItem {
        val url = if (source == KITSU) kitsuMetaUrl(id) else metaUrl(if (type == TvType.TvSeries) "series" else "movie", id)
        return MediaItem(
            title = name,
            url = url,
            posterUrl = posterUrl,
            type = type,
            year = year,
            rating = rating,
            addonId = "streamcore",
            language = language,
            region = region,
            genre = genres,
            platform = "",
            site = source,
            serverUrls = emptyList(),
            tags = tags,
        )
    }

    private fun guessLanguage(parts: List<String>, default: String): String {
        val lower = parts.joinToString(" ").lowercase(Locale.ROOT)
        return when {
            lower.contains("tamil") -> "Tamil"
            lower.contains("telugu") -> "Telugu"
            lower.contains("malayalam") -> "Malayalam"
            lower.contains("kannada") -> "Kannada"
            lower.contains("hindi") || lower.contains("bollywood") -> "Hindi"
            lower.contains("english") || lower.contains("hollywood") -> "English"
            else -> default
        }
    }

    private fun parseYear(raw: String): Int? =
        Regex("((?:19|20)\\d{2})").find(raw)?.groupValues?.getOrNull(1)?.toIntOrNull()

    private fun encode(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")

    private suspend fun httpGet(url: String): String? = withContext(Dispatchers.IO) {
        withTimeoutOrNull(8000L) {
            runCatching {
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", UA)
                    .header("Accept", "application/json,text/plain,*/*")
                    .build()
                NetworkClient.shared.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) null else response.body?.string()
                }
            }.getOrNull()
        }
    }

    private fun parseObject(body: String): JsonObject? =
        runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()

    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

    private fun JsonObject.array(key: String): List<JsonObject> =
        (this[key] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()

    private fun JsonObject.str(key: String): String {
        val element = this[key] ?: return ""
        return if (element is JsonPrimitive) element.contentOrNull.orEmpty().trim() else ""
    }

    private fun JsonObject.stringList(key: String): List<String> =
        (this[key] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()

    private fun hostOf(url: String): String? = runCatching {
        val trimmed = url.substringAfter("://", url)
        trimmed.substringBefore('/').substringBefore('?').substringBefore('#')
            .substringBefore(':').lowercase(Locale.ROOT).removePrefix("www.")
    }.getOrNull()?.takeIf { it.contains('.') }
}
