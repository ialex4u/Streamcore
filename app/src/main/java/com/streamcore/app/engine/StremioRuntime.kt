package com.streamcore.app.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

private const val STREMIO_CONNECT_TIMEOUT_SECONDS = 10L
private const val STREMIO_READ_TIMEOUT_SECONDS = 20L
private const val STREMIO_CALL_TIMEOUT_SECONDS = 30L
private const val MAX_HOME_CATALOGS = 10
private const val STREMIO_USER_AGENT =
    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) " +
        "Chrome/124.0 Mobile Safari/537.36 StreamCore/1.0"

private val STREMIO_JSON = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
}

private val STREMIO_TYPES = setOf("movie", "series", "anime", "tv", "channel")

data class StremioCatalog(
    val type: String,
    val id: String,
    val name: String,
    val supportsSearch: Boolean,
    val requiresExtra: Boolean,
)

data class StremioManifest(
    val id: String,
    val name: String,
    val description: String,
    val version: String,
    val logo: String,
    val language: String,
    val types: List<String>,
    val catalogs: List<StremioCatalog>,
    val resources: List<String>,
)

/**
 * Runs native Stremio HTTP add-ons through their standard REST endpoints:
 *
 * - Catalog: GET {baseUrl}/catalog/{type}/{id}.json
 * - Search:  GET {baseUrl}/catalog/{type}/{id}/search={query}.json
 * - Meta:    GET {baseUrl}/meta/{type}/{id}.json
 * - Stream:  GET {baseUrl}/stream/{type}/{id}.json
 *
 * Only direct http/https stream URLs are used. Request headers from
 * behaviorHints.proxyHeaders.request are copied into the stream link.
 */
class StremioRuntime(
    client: OkHttpClient = defaultHttpClient(),
) {
    private val httpClient: OkHttpClient = client.newBuilder()
        .connectTimeout(STREMIO_CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(STREMIO_READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .callTimeout(STREMIO_CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    suspend fun getMainPage(
        addon: AddonManifest,
        cachedManifest: String? = null,
    ): Result<List<HomeSection>> = runCatching {
        val manifest = loadManifest(addon, cachedManifest)
        val base = baseUrlFor(addon)
        val catalogs = manifest.catalogs
            .filter { it.type.isNotBlank() && it.id.isNotBlank() && !it.requiresExtra }
            .take(MAX_HOME_CATALOGS)
        if (catalogs.isEmpty()) return@runCatching emptyList<HomeSection>()

        val addonKey = addonKey(addon)
        val pages = coroutineScope {
            catalogs.map { catalog ->
                async(Dispatchers.IO) {
                    runCatching { fetchCatalog(base, catalog, query = null) }.getOrNull()
                }
            }.awaitAll()
        }

        pages.filterNotNull()
            .filter { it.items.isNotEmpty() }
            .map { page ->
                HomeSection(
                    title = page.title,
                    items = page.items.map { it.copy(addonId = addonKey) },
                )
            }
    }

    suspend fun search(
        addon: AddonManifest,
        query: String,
        cachedManifest: String? = null,
    ): Result<List<MediaItem>> = runCatching {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@runCatching emptyList<MediaItem>()

        val manifest = loadManifest(addon, cachedManifest)
        val base = baseUrlFor(addon)
        val catalogs = manifest.catalogs.filter { it.type.isNotBlank() && it.id.isNotBlank() }
        if (catalogs.isEmpty()) {
            throw AddonExecutionException(
                "Stremio add-on '${addon.displayName}' has no catalogs to search.",
            )
        }
        val searchable = catalogs.filter { it.supportsSearch }.ifEmpty { catalogs.take(2) }
        val addonKey = addonKey(addon)

        val pages = coroutineScope {
            searchable.map { catalog ->
                async(Dispatchers.IO) {
                    runCatching { fetchCatalog(base, catalog, query = trimmed) }.getOrNull()
                }
            }.awaitAll()
        }

        pages.filterNotNull()
            .flatMap { it.items }
            .distinctBy { "${it.type}|${it.url}" }
            .map { it.copy(addonId = addonKey) }
    }

    suspend fun load(
        addon: AddonManifest,
        url: String,
        cachedManifest: String? = null,
    ): Result<MediaDetails> = runCatching {
        val manifest = loadManifest(addon, cachedManifest)
        val base = baseUrlFor(addon)
        val (stremioType, metaId) = parseMediaRef(url, manifest.types)
        val text = withContext(Dispatchers.IO) {
            fetchText("$base/meta/${encodeSegment(stremioType)}/${encodeSegment(metaId)}.json")
                ?: throw AddonExecutionException("Stremio metadata request failed")
        }
        val root = parseObject(text, "metadata")
        val meta = root["meta"] as? JsonObject
            ?: throw AddonExecutionException(
                "Stremio add-on '${addon.displayName}' returned no metadata for this title.",
            )
        metaToDetails(meta, stremioType)
    }

    suspend fun loadLinks(
        addon: AddonManifest,
        episodeData: String,
        cachedManifest: String? = null,
    ): Result<List<StreamLink>> = runCatching {
        val manifest = loadManifest(addon, cachedManifest)
        val base = baseUrlFor(addon)
        val (stremioType, streamId) = parseMediaRef(episodeData, manifest.types)
        if (streamId.isBlank()) return@runCatching emptyList<StreamLink>()

        val text = withContext(Dispatchers.IO) {
            fetchText(
                "$base/stream/${encodeSegment(stremioType)}/${encodeSegment(streamId)}.json",
                allowNotFound = true,
            )
        } ?: return@runCatching emptyList<StreamLink>()

        val root = parseObject(text, "stream")
        val streams: List<JsonElement> = (root["streams"] as? JsonArray) ?: emptyList()
        streams.mapNotNull { element ->
            (element as? JsonObject)?.let { toStreamLink(it, addon) }
        }
    }

    /**
     * Fetches and validates a Stremio manifest. Throws [AddonExecutionException] on bad input.
     */
    suspend fun fetchManifestText(manifestUrl: String): String = withContext(Dispatchers.IO) {
        val url = normalizeStremioUrl(manifestUrl)?.toHttpUrlOrNull()
            ?: throw AddonExecutionException("Invalid Stremio manifest URL: $manifestUrl")
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json, text/plain, */*")
            .header("User-Agent", STREMIO_USER_AGENT)
            .get()
            .build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw AddonExecutionException("Stremio manifest request failed with HTTP ${response.code}")
            }
            val text = response.body?.string().orEmpty().removePrefix("\uFEFF").trim()
            if (text.isEmpty()) {
                throw AddonExecutionException("Stremio manifest response is empty")
            }
            if (!text.startsWith("{")) {
                throw AddonExecutionException(
                    "The URL did not return a Stremio manifest JSON. The add-on may be offline.",
                )
            }
            parseManifestDocument(manifestUrl, text)
            text
        }
    }

    private suspend fun loadManifest(addon: AddonManifest, cachedManifest: String?): StremioManifest {
        val text = cachedManifest?.takeIf { it.isNotBlank() } ?: fetchManifestText(addon.scriptUrl)
        return parseManifestDocument(addon.scriptUrl, text)
    }

    private fun baseUrlFor(addon: AddonManifest): String =
        baseUrlFromManifest(addon.scriptUrl)

    private fun fetchCatalog(base: String, catalog: StremioCatalog, query: String?): CatalogPage {
        val type = encodeSegment(catalog.type)
        val id = encodeSegment(catalog.id)
        val path = if (query.isNullOrBlank()) {
            "/catalog/$type/$id.json"
        } else {
            "/catalog/$type/$id/search=${encodeSegment(query)}.json"
        }
        val text = fetchText(base + path)
            ?: throw AddonExecutionException("Stremio catalog request failed")
        val root = parseObject(text, "catalog")
        val metas: List<JsonElement> = (root["metas"] as? JsonArray) ?: emptyList()
        val items = metas.mapNotNull { element ->
            val meta = element as? JsonObject ?: return@mapNotNull null
            metaToItem(meta, catalog.type)
        }
        val title = catalog.name.ifBlank { catalog.id }
        return CatalogPage(title = title, items = items)
    }

    private fun fetchText(url: String, allowNotFound: Boolean = false): String? {
        val httpUrl = url.toHttpUrlOrNull()
            ?: throw AddonExecutionException("Invalid Stremio URL: $url")
        val request = Request.Builder()
            .url(httpUrl)
            .header("Accept", "application/json, text/plain, */*")
            .header("User-Agent", STREMIO_USER_AGENT)
            .get()
            .build()
        httpClient.newCall(request).execute().use { response ->
            if (allowNotFound && response.code == 404) return null
            if (!response.isSuccessful) {
                throw AddonExecutionException("Stremio request failed with HTTP ${response.code} for $url")
            }
            return response.body?.string().orEmpty().removePrefix("\uFEFF").trim()
        }
    }

    private fun parseObject(text: String, what: String): JsonObject {
        if (text.isBlank()) {
            throw AddonExecutionException("Stremio $what response is empty")
        }
        val element = runCatching { STREMIO_JSON.parseToJsonElement(text) }.getOrNull()
            ?: throw AddonExecutionException("Stremio $what response is not valid JSON")
        return element as? JsonObject
            ?: throw AddonExecutionException("Stremio $what response is not a JSON object")
    }

    private fun metaToItem(meta: JsonObject, catalogType: String): MediaItem? {
        val id = meta.str("id").ifBlank { return null }
        val type = meta.str("type").ifBlank { catalogType }
        return MediaItem(
            title = meta.str("name").ifBlank { meta.str("title") }.ifBlank { id },
            url = "$type:$id",
            posterUrl = meta.str("poster").ifBlank { meta.str("background") },
            type = tvTypeFor(type),
            year = parseYear(meta.str("releaseInfo").ifBlank { meta.str("year") }),
            rating = meta.str("imdbRating").toDoubleOrNull(),
        )
    }

    private fun metaToDetails(meta: JsonObject, stremioType: String): MediaDetails {
        val id = meta.str("id")
        val name = meta.str("name").ifBlank { meta.str("title") }.ifBlank { "Untitled" }
        val poster = meta.str("poster").ifBlank { meta.str("logo") }
        val background = meta.str("background").ifBlank { poster }
        val videos: List<JsonElement> = (meta["videos"] as? JsonArray) ?: emptyList()

        val episodes = if (videos.isNotEmpty()) {
            videos.mapIndexedNotNull { index, element ->
                val video = element as? JsonObject ?: return@mapIndexedNotNull null
                val videoId = video.str("id").ifBlank { return@mapIndexedNotNull null }
                val season = video.int("season")
                val number = video.int("episode") ?: video.int("number") ?: (index + 1)
                EpisodeItem(
                    id = videoId,
                    name = video.str("title")
                        .ifBlank { video.str("name") }
                        .ifBlank { "Episode $number" }
                        .trim(),
                    season = season,
                    episode = number,
                    data = "$stremioType:$videoId",
                    posterUrl = video.str("thumbnail"),
                )
            }
        } else {
            listOf(
                EpisodeItem(
                    id = id,
                    name = name,
                    data = "$stremioType:$id",
                ),
            )
        }

        return MediaDetails(
            title = name,
            backdropUrl = background,
            posterUrl = poster,
            synopsis = meta.str("description"),
            year = parseYear(meta.str("releaseInfo").ifBlank { meta.str("year") }),
            rating = meta.str("imdbRating").toDoubleOrNull(),
            type = tvTypeFor(stremioType),
            episodes = episodes,
        )
    }

    private fun toStreamLink(stream: JsonObject, addon: AddonManifest): StreamLink? {
        val url = stream.str("url").trim()
        if (!url.startsWith("http://", ignoreCase = true) &&
            !url.startsWith("https://", ignoreCase = true)
        ) {
            return null
        }

        val name = stream.str("name").trim()
        val description = stream.str("title").trim()
        val behaviorHints = stream["behaviorHints"] as? JsonObject
        val proxyHeaders = behaviorHints?.get("proxyHeaders") as? JsonObject
        val requestHeaders = headersFrom(proxyHeaders?.get("request"))
        val referer = requestHeaders.entries
            .firstOrNull { entry ->
                entry.key.equals("Referer", ignoreCase = true) ||
                    entry.key.equals("Referrer", ignoreCase = true)
            }
            ?.value
            .orEmpty()
        val headers = requestHeaders.filterKeys { key ->
            !key.equals("Referer", ignoreCase = true) &&
                !key.equals("Referrer", ignoreCase = true)
        }

        val fileName = behaviorHints?.str("filename").orEmpty()
        val cleanPath = url.substringBefore('?').substringBefore('#').lowercase(Locale.ROOT)
        val subtitles: List<JsonElement> = (stream["subtitles"] as? JsonArray) ?: emptyList()

        return StreamLink(
            source = name.ifBlank { description }.ifBlank { addon.displayName },
            name = description.ifBlank { name },
            url = url,
            quality = extractQuality(name, description, fileName, url),
            referer = referer,
            headers = headers,
            isM3u8 = cleanPath.endsWith(".m3u8"),
            isDash = cleanPath.endsWith(".mpd"),
            subtitles = subtitles.mapNotNull { element ->
                val subtitle = element as? JsonObject ?: return@mapNotNull null
                val subtitleUrl = subtitle.str("url")
                if (subtitleUrl.isBlank()) {
                    null
                } else {
                    SubtitleTrack(
                        lang = subtitle.str("lang").ifBlank { "und" },
                        url = subtitleUrl,
                    )
                }
            },
        )
    }

    private data class CatalogPage(
        val title: String,
        val items: List<MediaItem>,
    )

    companion object {
        fun defaultHttpClient(): OkHttpClient = NetworkClient.shared

        /**
         * Parses a Stremio manifest document into a StreamCore add-on entry.
         * Throws [IOException] when the document is not a Stremio manifest.
         */
        fun parseAddonManifest(manifestUrl: String, text: String): AddonManifest {
            val manifest = parseManifestDocument(manifestUrl, text)
            val canonical = normalizeStremioUrl(manifestUrl)
                ?: throw IOException("Invalid Stremio manifest URL: $manifestUrl")
            val base = baseUrlFromManifest(canonical)
            val manifestId = manifest.id.ifBlank {
                canonical.toHttpUrlOrNull()?.host.orEmpty().ifBlank { "stremio-addon" }
            }
            return AddonManifest(
                id = "stremio:$manifestId",
                name = manifest.name.ifBlank { manifestId },
                internalName = manifestId,
                version = versionToInt(manifest.version),
                versionName = manifest.version,
                description = manifest.description,
                tvTypes = manifest.types.mapNotNull { stremioTypeToTvType(it) }
                    .ifEmpty { listOf(TvType.Movie) },
                iconUrl = manifest.logo,
                language = manifest.language,
                baseUrl = base,
                scriptUrl = canonical,
            )
        }

        fun parseManifestDocument(manifestUrl: String, text: String): StremioManifest {
            val trimmed = text.removePrefix("\uFEFF").trim()
            if (trimmed.isEmpty() || !trimmed.startsWith("{")) {
                throw IOException(
                    "The URL did not return a Stremio manifest JSON. The add-on may be offline.",
                )
            }
            val root = runCatching { STREMIO_JSON.parseToJsonElement(trimmed) }.getOrNull() as? JsonObject
                ?: throw IOException("Stremio manifest is not a JSON object")
            val hasIdentity = root.containsKey("id") || root.containsKey("name")
            val hasStremioShape = root.containsKey("catalogs") ||
                root.containsKey("resources") ||
                root.containsKey("types")
            if (!hasIdentity || !hasStremioShape) {
                throw IOException("This JSON file is not a Stremio add-on manifest")
            }

            val types = stringList(root["types"])
            val resources = parseResources(root["resources"])
            val catalogs: List<JsonElement> = (root["catalogs"] as? JsonArray) ?: emptyList()
            val parsedCatalogs = catalogs.mapNotNull { element ->
                val catalog = element as? JsonObject ?: return@mapNotNull null
                val type = catalog.str("type").trim()
                val id = catalog.str("id").trim()
                if (type.isBlank() || id.isBlank()) return@mapNotNull null
                val extras: List<JsonElement> = (catalog["extra"] as? JsonArray) ?: emptyList()
                val extraNames = extras.mapNotNull { extra ->
                    (extra as? JsonObject)?.str("name")?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
                }
                val requiresExtra = extras.any { extra ->
                    val extraObject = extra as? JsonObject ?: return@any false
                    val extraName = extraObject.str("name").lowercase(Locale.ROOT)
                    val required = (extraObject["isRequired"] as? JsonPrimitive)?.booleanOrNull == true
                    required && extraName !in setOf("search", "skip", "genre")
                }
                StremioCatalog(
                    type = type,
                    id = id,
                    name = catalog.str("name").trim().ifBlank { id },
                    supportsSearch = "search" in extraNames,
                    requiresExtra = requiresExtra,
                )
            }

            return StremioManifest(
                id = root.str("id").trim(),
                name = root.str("name").trim(),
                description = root.str("description").trim(),
                version = root.str("version").trim(),
                logo = root.str("logo").trim(),
                language = root.str("language").trim(),
                types = types,
                catalogs = parsedCatalogs,
                resources = resources,
            )
        }
    }
}

private fun baseUrlFromManifest(manifestUrl: String): String {
    val normalized = normalizeStremioUrl(manifestUrl)
        ?: throw AddonExecutionException("Invalid Stremio manifest URL: $manifestUrl")
    val httpUrl = normalized.toHttpUrlOrNull()
        ?: throw AddonExecutionException("Invalid Stremio manifest URL: $manifestUrl")
    val path = httpUrl.encodedPath.trimEnd('/')
    val suffix = "/manifest.json"
    val basePath = if (path.endsWith(suffix, ignoreCase = true)) {
        path.dropLast(suffix.length)
    } else {
        path
    }
    val base = httpUrl.newBuilder()
        .encodedPath(basePath.ifEmpty { "/" })
        .query(null)
        .fragment(null)
        .build()
        .toString()
        .trimEnd('/')
    return base
}

private fun parseResources(element: JsonElement?): List<String> {
    val array = element as? JsonArray ?: return emptyList()
    return array.mapNotNull { item ->
        when (item) {
            is JsonPrimitive -> item.contentOrNull?.takeIf { it.isNotBlank() }
            is JsonObject -> item.str("name").takeIf { it.isNotBlank() }
            else -> null
        }
    }
}

private fun stringList(element: JsonElement?): List<String> {
    val array = element as? JsonArray ?: return emptyList()
    return array.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { name -> name.isNotBlank() } }
}

private fun parseMediaRef(raw: String, defaultTypes: List<String>): Pair<String, String> {
    val trimmed = raw.trim()
    val separator = trimmed.indexOf(':')
    if (separator > 0) {
        val maybeType = trimmed.substring(0, separator).lowercase(Locale.ROOT)
        if (maybeType in STREMIO_TYPES) {
            return maybeType to trimmed.substring(separator + 1)
        }
    }
    val fallback = when {
        "movie" in defaultTypes -> "movie"
        defaultTypes.isNotEmpty() -> defaultTypes.first().lowercase(Locale.ROOT)
        else -> "movie"
    }
    return fallback to trimmed
}

private fun tvTypeFor(stremioType: String): TvType = when (stremioType.lowercase(Locale.ROOT)) {
    "movie" -> TvType.Movie
    "series", "tv" -> TvType.TvSeries
    "anime" -> TvType.Anime
    "channel" -> TvType.Live
    else -> TvType.Movie
}

private fun stremioTypeToTvType(stremioType: String): TvType? =
    when (stremioType.lowercase(Locale.ROOT)) {
        "movie" -> TvType.Movie
        "series" -> TvType.TvSeries
        "anime" -> TvType.Anime
        "tv", "channel" -> TvType.Live
        else -> null
    }

private fun parseYear(text: String): Int? {
    val match = Regex("(19|20)\\d{2}").find(text) ?: return null
    return match.value.toIntOrNull()
}

private fun extractQuality(vararg texts: String): String {
    val combined = texts.joinToString(" ").lowercase(Locale.ROOT)
    return when {
        combined.contains("2160") || combined.contains("4k") -> "2160p"
        combined.contains("1440") -> "1440p"
        combined.contains("1080") || combined.contains("fhd") -> "1080p"
        combined.contains("720") -> "720p"
        combined.contains("480") -> "480p"
        combined.contains("360") -> "360p"
        else -> ""
    }
}

private fun headersFrom(element: JsonElement?): Map<String, String> {
    val obj = element as? JsonObject ?: return emptyMap()
    return buildMap {
        obj.forEach { (name, value) ->
            val text = (value as? JsonPrimitive)?.contentOrNull
            if (name.isNotBlank() && text != null) {
                put(name, text)
            }
        }
    }
}

private fun versionToInt(version: String): Int {
    val parts = version.trim()
        .removePrefix("v")
        .substringBefore('-')
        .split('.')
        .mapNotNull { part -> part.takeWhile(Char::isDigit).toIntOrNull() }
    return when {
        parts.isEmpty() -> 1
        parts.size == 1 -> parts[0].coerceAtLeast(1)
        parts.size == 2 -> parts[0] * 1000 + parts[1]
        else -> parts[0] * 1_000_000 + parts[1] * 1000 + parts[2]
    }.coerceAtLeast(1)
}

private fun addonKey(addon: AddonManifest): String =
    addon.id.ifBlank { addon.internalName }.ifBlank { addon.scriptUrl }

private fun encodeSegment(value: String): String =
    URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")

private fun JsonObject.str(key: String): String =
    (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()

private fun JsonObject.int(key: String): Int? =
    (this[key] as? JsonPrimitive)?.let { primitive ->
        primitive.intOrNull ?: primitive.contentOrNull?.trim()?.toIntOrNull()
    }
