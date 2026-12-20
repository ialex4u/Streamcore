package com.streamcore.app.engine

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import java.net.URLEncoder
import java.util.Collections
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * In-memory catalog cache shared between scraping, details and playback.
 * It also keeps the matched watch URLs (Server 1 / Server 2 / Server 3) for each item.
 */
object StreamCatalogCache {
    private val items = ConcurrentHashMap<String, MediaItem>()

    @Volatile
    private var catalog: List<MediaItem> = emptyList()

    @Volatile
    private var catalogTime: Long = 0L

    fun putAll(list: List<MediaItem>) {
        for (item in list) {
            if (item.url.isNotBlank()) items[item.url] = item
        }
    }

    fun get(url: String): MediaItem? = items[url]

    fun relatedServerUrls(url: String): List<String> = items[url]?.serverUrls.orEmpty()

    fun catalog(): List<MediaItem> = catalog

    fun catalogTime(): Long = catalogTime

    fun setCatalog(list: List<MediaItem>) {
        catalog = list
        catalogTime = System.currentTimeMillis()
        putAll(list)
    }
}

private data class SiteMeta(
    val kind: String,
    val type: TvType,
    val region: String,
    val language: String,
)

class StreamEngine(private val context: Context) {
    private val extractor = StreamExtractor(context)

    // Active TBCPL + w2w.lol sites used for home, find and search crawling.
    private val activeSites = listOf(
        "new1.bollyflix.tours", "1vegamovies.baby", "new18.hdhub4u.cl", "moviesmod.free",
        "prmovies.farm", "desicinemas.pk", "1tamilblasters.shop", "rivestream.app",
        "1waves.gd", "1flow.st", "meowtv.ru", "flickystream.mov", "primeflix.to",
        "netplayz.top", "miruro.to", "animepahe.pw", "watchanimeworld.one", "animesalt.cx",
    )

    private fun activePool(): List<String> =
        (activeSites + SecurityVault.discoveredDomains()).distinct()

    /**
     * Fetch https://tbcpl.lol/ and https://w2w.lol/ in the background and merge any
     * newly discovered domain links into the in-memory site pool.
     */
    suspend fun refreshSources() = withContext(Dispatchers.IO) {
        runCatching {
            val endpoints = listOf(
                SecurityVault.tbcplUrl().trimEnd('/') + "/",
                SecurityVault.w2wUrl().trimEnd('/') + "/",
            )
            val hosts = linkedSetOf<String>()
            val hostRegex = Regex("""(?:https?:)?//([a-z0-9][a-z0-9.\-]*\.[a-z]{2,})""", RegexOption.IGNORE_CASE)
            for (endpoint in endpoints) {
                val html = fetchHtml(endpoint) ?: continue
                hostRegex.findAll(html).forEach { match ->
                    hosts.add(match.groupValues[1].lowercase(Locale.ROOT))
                }
            }
            if (hosts.isNotEmpty()) SecurityVault.mergeDiscoveredDomains(hosts.toList())
        }
    }

    suspend fun fetchHomeSections(): List<HomeSection> {
        val all = catalog(force = false)
        if (all.isEmpty()) return emptyList()
        val us = all.filter { it.type != TvType.Anime && it.region != "India" }
        val india = all.filter { it.type != TvType.Anime && it.region == "India" }
        val anime = all.filter { it.type == TvType.Anime }
        return buildList {
            if (us.isNotEmpty()) add(HomeSection(title = "Trending Movies & Shows", items = us.take(60)))
            if (india.isNotEmpty()) add(HomeSection(title = "Indian Movies & Series", items = india.take(60)))
            if (anime.isNotEmpty()) add(HomeSection(title = "Anime", items = anime.take(60)))
        }
    }

    /** Scrape the homepages of the active TBCPL / w2w.lol site pool. */
    suspend fun catalog(force: Boolean = false): List<MediaItem> {
        val now = System.currentTimeMillis()
        val cached = StreamCatalogCache.catalog()
        if (!force && cached.isNotEmpty() && now - StreamCatalogCache.catalogTime() < 5 * 60 * 1000L) {
            return cached
        }
        val sites = activePool()
        val raw = coroutineScope {
            sites.map { host ->
                async(Dispatchers.IO) { runCatching { scrapeHome(host) }.getOrDefault(emptyList()) }
            }.awaitAll().flatten()
        }
        val merged = mergeItems(raw)
        StreamCatalogCache.setCatalog(merged)
        return merged
    }

    /** Search the active TBCPL / w2w.lol sites through their search endpoints. */
    suspend fun search(query: String): List<MediaItem> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        val sites = activePool()
        val raw = coroutineScope {
            sites.map { host ->
                async(Dispatchers.IO) { runCatching { scrapeSearch(host, trimmed) }.getOrDefault(emptyList()) }
            }.awaitAll().flatten()
        }
        val merged = mergeItems(raw)
        StreamCatalogCache.putAll(merged)
        return merged
    }

    /** Load details directly from a TBCPL / w2w.lol watch page. */
    suspend fun load(mediaUrl: String): Result<MediaDetails> = runCatching {
        val url = mediaUrl.trim()
        if (url.isBlank()) throw IllegalStateException("Missing media URL")
        val cached = StreamCatalogCache.get(url)
        val isUrl = url.startsWith("http://", true) || url.startsWith("https://", true)
        if (!isUrl) throw IllegalStateException("Unsupported media URL")
        val host = hostOf(url).orEmpty()
        val meta = siteMeta(host)
        val html = fetchHtml(url)
        if (html.isNullOrBlank() && cached == null) throw IllegalStateException("Metadata request failed")

        val pageTitle = html?.let {
            extractMeta(it, "og:title")
                .ifBlank { extractMeta(it, "twitter:title") }
                .ifBlank {
                    Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                        .find(it)?.groupValues?.getOrNull(1).orEmpty()
                }
        }.orEmpty().let { cleanText(it).substringBefore(" - ").substringBefore(" | ").trim() }
        val title = pageTitle.ifBlank { cached?.title.orEmpty() }.ifBlank { "Untitled" }
        val poster = html?.let { extractMeta(it, "og:image").ifBlank { extractMeta(it, "twitter:image") } }
            .orEmpty().let { resolveUrl(host, it).orEmpty().ifBlank { it } }
            .ifBlank { cached?.posterUrl.orEmpty() }
        val synopsis = html?.let { extractMeta(it, "og:description").ifBlank { extractMeta(it, "description") } }.orEmpty()
        val year = parseYear(html.orEmpty()).let { it ?: cached?.year }
        val rating = cached?.rating ?: parseRating(html.orEmpty())
        val type = cached?.type ?: detectType(host, url, title, meta)
        val episodes = if (type == TvType.Movie) {
            emptyList()
        } else {
            html?.let { parseEpisodes(it, url, host, title, type) }.orEmpty()
        }.ifEmpty {
            listOf(
                EpisodeItem(
                    id = url,
                    name = title,
                    season = if (type == TvType.Movie) 0 else 1,
                    episode = 0,
                    data = url,
                    posterUrl = poster,
                ),
            )
        }
        val serverUrls = (cached?.serverUrls ?: emptyList()).ifEmpty { listOf(url) }.distinct()
        MediaDetails(
            title = title,
            backdropUrl = poster,
            posterUrl = poster,
            synopsis = synopsis,
            year = year,
            rating = rating,
            type = type,
            episodes = episodes,
            language = cached?.language?.ifBlank { meta.language }.orEmpty(),
            region = cached?.region?.ifBlank { meta.region }.orEmpty(),
            serverUrls = serverUrls,
        )
    }

    /**
     * Resolve real playable .m3u8 / .mp4 / .mpd links for a TBCPL / w2w.lol title.
     * Exact watch URLs and direct TMDB / IMDb player routes on the TBCPL / w2w.lol
     * sites run in parallel (up to 4 candidates) inside a silent 15-second WebView race.
     * [onLinksChanged] fires as soon as the first stream is captured and again when
     * more servers are found, so the native Media3 player can open at once.
     */
    suspend fun loadLinks(
        episodeData: String,
        title: String,
        mediaPageUrl: String = "",
        isSeries: Boolean = false,
        season: Int = 0,
        episode: Int = 0,
        onLinksChanged: ((List<StreamLink>) -> Unit)? = null,
    ): List<StreamLink> {
        val watchUrls = LinkedHashSet<String>()
        val parts = episodeData.split("||", "|", "\n").map { it.trim() }.filter {
            it.startsWith("http://", true) || it.startsWith("https://", true)
        }
        watchUrls.addAll(parts)
        if (mediaPageUrl.startsWith("http://", true) || mediaPageUrl.startsWith("https://", true)) {
            watchUrls.add(mediaPageUrl.trim())
        }
        for (url in parts) {
            watchUrls.addAll(StreamCatalogCache.relatedServerUrls(url))
        }
        if (watchUrls.isEmpty()) {
            val resolved = title.ifBlank { episodeData }
            if (resolved.isNotBlank()) {
                val found = runCatching { search(resolved) }.getOrDefault(emptyList())
                found.firstOrNull()?.serverUrls?.let { watchUrls.addAll(it) }
                found.firstOrNull()?.url?.let { watchUrls.add(it) }
            }
        }
        val baseWatchUrls = watchUrls
            .filter { it.startsWith("http://", true) || it.startsWith("https://", true) }
            .distinct()

        // Look for a TMDB / IMDb id in the URL or in the watch page HTML.
        val idSourceUrl = baseWatchUrls.firstOrNull()
        val idHtml = idSourceUrl?.let { runCatching { withTimeoutOrNull(5000L) { fetchHtml(it) } }.getOrNull() }
        val idText = baseWatchUrls.joinToString(" ") + " " + mediaPageUrl + " " + idHtml.orEmpty()
        val tmdbId = Regex("themoviedb\\.org/(?:movie|tv)/(\\d+)").find(idText)?.groupValues?.getOrNull(1)
            ?: Regex("(?i)tmdb[_\\- ]?id[=\"':\\s]+(\\d+)").find(idText)?.groupValues?.getOrNull(1)
            ?: Regex("(?i)data-tmdb-id[=\"']?(\\d+)").find(idText)?.groupValues?.getOrNull(1)
        val imdbId = Regex("tt\\d{7,10}").find(idText)?.value
        val routes = directPlayerRoutes(tmdbId, imdbId, isSeries, season, episode)

        // Up to 4 candidates run in parallel: exact watch URLs first, then direct player routes.
        val candidates = LinkedHashSet<String>()
        for (url in baseWatchUrls) {
            if (candidates.size >= 2) break
            candidates.add(url)
        }
        for (route in routes) {
            if (candidates.size >= 4) break
            candidates.add(route)
        }
        for (url in baseWatchUrls) {
            if (candidates.size >= 4) break
            candidates.add(url)
        }
        if (candidates.isEmpty()) return emptyList()

        val direct = mutableListOf<StreamLink>()
        val seen = mutableSetOf<String>()
        val lock = Any()

        fun snapshot(): List<StreamLink> = synchronized(lock) {
            direct.take(3).mapIndexed { index, link ->
                link.copy(source = "Server ${index + 1}", name = "Server ${index + 1}")
            }
        }

        fun addDirect(links: List<StreamLink>) {
            var changed = false
            synchronized(lock) {
                for (link in links) {
                    val linkUrl = link.url.trim()
                    if (linkUrl.isBlank()) continue
                    if (linkUrl in seen) continue
                    if (direct.size >= 3) break
                    seen.add(linkUrl)
                    direct += link.copy(
                        isM3u8 = link.isM3u8 || linkUrl.contains(".m3u8", true),
                        isDash = link.isDash || linkUrl.contains(".mpd", true),
                    )
                    changed = true
                }
            }
            if (changed) {
                val current = snapshot()
                runCatching { onLinksChanged?.invoke(current) }
            }
        }

        coroutineScope {
            val jobs = mutableListOf<Job>()
            for (url in candidates) {
                jobs += launch(Dispatchers.IO) {
                    runCatching { addDirect(fetchDirectStreams(url)) }
                }
                jobs += launch(Dispatchers.Main) {
                    runCatching {
                        val links = withTimeoutOrNull(StreamExtractor.TIMEOUT_MS + 1000L) {
                            extractor.extractStreams(url) { first -> addDirect(listOf(first)) }
                        } ?: emptyList()
                        addDirect(links)
                    }
                }
            }
            val finished = withTimeoutOrNull(StreamExtractor.TIMEOUT_MS + 2500L) { jobs.joinAll() }
            if (finished == null) jobs.forEach { it.cancel() }
        }

        return snapshot()
    }

    /** Direct player routes on TBCPL / w2w.lol sites for a known TMDB / IMDb id. */
    private fun directPlayerRoutes(
        tmdbId: String?,
        imdbId: String?,
        isSeries: Boolean,
        season: Int,
        episode: Int,
    ): List<String> {
        val id = tmdbId?.takeIf { it.isNotBlank() } ?: imdbId?.takeIf { it.isNotBlank() } ?: return emptyList()
        val s = season.coerceAtLeast(1)
        val e = episode.coerceAtLeast(1)
        return if (!isSeries) listOf(
            "https://rivestream.app/embed?type=movie&id=$id",
            "https://1waves.gd/movie/$id",
            "https://1flow.st/movie/$id",
            "https://flickystream.mov/movie/$id",
            "https://primeflix.to/movie/$id",
            "https://netplayz.top/movie/$id",
        ) else listOf(
            "https://rivestream.app/embed?type=tv&id=$id&season=$s&episode=$e",
            "https://1waves.gd/tv/$id/$s/$e",
            "https://1waves.gd/tv/$id",
            "https://1flow.st/tv/$id",
            "https://flickystream.mov/tv/$id",
            "https://primeflix.to/tv/$id",
            "https://netplayz.top/tv/$id",
        )
    }

    private suspend fun scrapeHome(host: String): List<MediaItem> {
        val meta = siteMeta(host)
        val html = fetchHtml("https://$host/") ?: return emptyList()
        return parseCards(html, host, meta)
    }

    private suspend fun scrapeSearch(host: String, query: String): List<MediaItem> {
        val meta = siteMeta(host)
        val encoded = URLEncoder.encode(query, Charsets.UTF_8.name()).replace("+", "%20")
        val endpoints = listOf(
            "https://$host/?s=$encoded",
            "https://$host/search/$encoded",
        )
        for (endpoint in endpoints) {
            val html = fetchHtml(endpoint) ?: continue
            val cards = parseCards(html, host, meta)
            if (cards.isNotEmpty()) return cards
        }
        return emptyList()
    }

    private fun parseCards(html: String, host: String, meta: SiteMeta, limit: Int = 24): List<MediaItem> {
        val result = LinkedHashMap<String, MediaItem>()
        val anchorRegex = Regex(
            "<a\\b[^>]*href\\s*=\\s*[\"']([^\"']+)[\"'][^>]*>(.*?)</a>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        for (match in anchorRegex.findAll(html)) {
            val rawHref = match.groupValues[1].trim()
            val inner = match.groupValues[2]
            if (!inner.contains("<img", ignoreCase = true)) continue
            val absUrl = resolveUrl(host, rawHref) ?: continue
            val linkHost = hostOf(absUrl) ?: continue
            if (!sameSite(linkHost, host)) continue
            val path = pathOf(absUrl)
            if (path.isBlank() || path == "/") continue
            val pathLower = path.lowercase(Locale.ROOT)
            if (deniedPaths.any { pathLower.contains(it) }) continue

            val imgTag = Regex("<img\\b[^>]*>", RegexOption.IGNORE_CASE).find(inner)?.value.orEmpty()
            val rawImg = attr(imgTag, listOf("data-src", "data-lazy-src", "data-original", "data-echo", "src"))
            val poster = resolveUrl(host, rawImg).orEmpty()
            if (!poster.startsWith("http")) continue
            if (poster.contains("logo", true) || poster.contains("avatar", true)) continue

            val alt = attr(imgTag, listOf("alt", "title"))
            val linkTitle = attr(match.value.substringBefore('>'), listOf("title"))
            val text = cleanText(inner)
            val title = cleanText(linkTitle.ifBlank { alt }.ifBlank { text })
            if (title.length < 2) continue

            val metaText = (text + " " + title + " " + match.value.substringBefore('>')).lowercase(Locale.ROOT)
            val year = Regex("(19|20)\\d{2}").find(text)?.value?.toIntOrNull()
                ?: Regex("(19|20)\\d{2}").find(title)?.value?.toIntOrNull()
            val genre = knownGenres.firstOrNull { metaText.contains(it.lowercase(Locale.ROOT)) }.orEmpty()
            val rating = parseRating(metaText)
            val platform = detectPlatform(metaText)
            val type = when {
                meta.type == TvType.Anime -> TvType.Anime
                looksLikeSeries(absUrl + " " + title) -> TvType.TvSeries
                else -> meta.type
            }
            val language = guessLanguage(title + " " + text, meta.language)
            val item = MediaItem(
                title = title,
                url = absUrl,
                posterUrl = poster,
                type = type,
                year = year,
                rating = rating,
                addonId = "streamcore",
                language = language,
                region = meta.region,
                genre = genre,
                platform = platform,
                site = host,
                serverUrls = listOf(absUrl),
            )
            val key = title.lowercase(Locale.ROOT) + "|" + type.name
            if (!result.containsKey(key)) result[key] = item
            if (result.size >= limit) break
        }
        return result.values.toList()
    }

    private fun mergeItems(items: List<MediaItem>): List<MediaItem> {
        val map = LinkedHashMap<String, MediaItem>()
        for (item in items) {
            val key = item.title.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
            if (key.isBlank()) continue
            val existing = map[key]
            if (existing == null) {
                map[key] = item.copy(serverUrls = (listOf(item.url) + item.serverUrls).distinct())
            } else {
                map[key] = existing.copy(
                    serverUrls = (existing.serverUrls + item.url + item.serverUrls).distinct(),
                    posterUrl = existing.posterUrl.ifBlank { item.posterUrl },
                    year = existing.year ?: item.year,
                    rating = existing.rating ?: item.rating,
                    genre = existing.genre.ifBlank { item.genre },
                    language = existing.language.ifBlank { item.language },
                    region = existing.region.ifBlank { item.region },
                    platform = existing.platform.ifBlank { item.platform },
                )
            }
        }
        return map.values.toList()
    }

    private fun parseEpisodes(
        html: String,
        pageUrl: String,
        host: String,
        title: String,
        type: TvType,
    ): List<EpisodeItem> {
        val result = LinkedHashMap<String, EpisodeItem>()
        val anchorRegex = Regex(
            "<a\\b[^>]*href\\s*=\\s*[\"']([^\"']+)[\"'][^>]*>(.*?)</a>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        for (match in anchorRegex.findAll(html)) {
            val absUrl = resolveUrl(host, match.groupValues[1].trim()) ?: continue
            if (!absUrl.startsWith("http")) continue
            val linkHost = hostOf(absUrl) ?: continue
            if (!sameSite(linkHost, host)) continue
            if (absUrl.trimEnd('/') == pageUrl.trimEnd('/')) continue
            val text = cleanText(match.groupValues[2])
            val lower = (absUrl + " " + text).lowercase(Locale.ROOT)
            val isEpisode = lower.contains("episode") ||
                lower.contains("/ep-") ||
                Regex("\\bep\\s*\\d+").containsMatchIn(lower) ||
                Regex("season\\s*\\d+").containsMatchIn(lower) ||
                Regex("s\\d{1,2}e\\d{1,3}").containsMatchIn(lower)
            if (!isEpisode) continue
            val season = Regex("season\\s*(\\d+)").find(lower)?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?: Regex("s(\\d{1,2})e\\d{1,3}").find(lower)?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?: 1
            val episode = Regex("episode\\s*(\\d+)").find(lower)?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?: Regex("\\bep\\s*(\\d+)").find(lower)?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?: Regex("s\\d{1,2}e(\\d{1,3})").find(lower)?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?: (result.size + 1)
            val name = text.ifBlank { "Episode $episode" }
            result[absUrl] = EpisodeItem(
                id = absUrl,
                name = name,
                season = season,
                episode = episode,
                data = absUrl,
                posterUrl = "",
            )
            if (result.size >= 200) break
        }
        return result.values.sortedWith(compareBy({ it.season ?: 0 }, { it.episode ?: 0 }))
    }

    private suspend fun fetchDirectStreams(url: String): List<StreamLink> {
        val html = fetchHtml(url) ?: return emptyList()
        val found = LinkedHashSet<String>()
        val absoluteRegex = Regex("""https?://[^\s"'<>]+\.(m3u8|mp4|mpd)(\?[^\s"'<>]*)?""", RegexOption.IGNORE_CASE)
        absoluteRegex.findAll(html).forEach { match -> found += match.value }
        val relativeRegex = Regex("""['"]([^'"]+\.m3u8[^'"]*)['"]""", RegexOption.IGNORE_CASE)
        relativeRegex.findAll(html).forEach { match ->
            val rel = match.groupValues.getOrNull(1).orEmpty()
            if (rel.isNotBlank() && !rel.startsWith("http")) {
                resolveUrl(hostOf(url).orEmpty(), rel)?.let { found += it }
            }
        }
        return found.map { streamUrl ->
            StreamLink(
                source = "Server",
                name = "Server",
                url = streamUrl,
                referer = url,
                headers = mapOf("User-Agent" to USER_AGENT, "Referer" to url),
                isM3u8 = streamUrl.contains(".m3u8", true),
                isDash = streamUrl.contains(".mpd", true),
            )
        }
    }

    private suspend fun fetchHtml(url: String): String? = withContext(Dispatchers.IO) {
        withTimeoutOrNull(12000L) {
            runCatching {
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    .header("Accept-Language", "en-US,en;q=0.9,hi;q=0.8")
                    .get()
                    .build()
                NetworkClient.shared.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) null else response.body?.string()
                }
            }.getOrNull()
        }
    }

    private fun siteMeta(host: String): SiteMeta {
        val clean = host.lowercase(Locale.ROOT)
        return when {
            clean in SecurityVault.animeDomains() || SecurityVault.animeDomains().any { clean.endsWith(".$it") } -> {
                val indianAnime = clean.contains("animedrive") || clean.contains("hindianimeszone") ||
                    clean.contains("desidubanime") || clean.contains("toonworld4all")
                if (indianAnime) {
                    SiteMeta("india", TvType.Anime, "India", "Hindi")
                } else {
                    SiteMeta("anime", TvType.Anime, "Japan", "English")
                }
            }
            clean in SecurityVault.indiaMovieDomains() || SecurityVault.indiaMovieDomains().any { clean.endsWith(".$it") } -> {
                val language = when {
                    clean.contains("tamil") -> "Tamil"
                    clean.contains("telugu") -> "Telugu"
                    clean.contains("malayalam") -> "Malayalam"
                    clean.contains("kannada") -> "Kannada"
                    else -> "Hindi"
                }
                SiteMeta("india", TvType.Movie, "India", language)
            }
            else -> SiteMeta("us", TvType.Movie, "United States", "English")
        }
    }

    private fun detectType(host: String, url: String, title: String, meta: SiteMeta): TvType {
        if (meta.type == TvType.Anime || host in SecurityVault.animeDomains()) return TvType.Anime
        return if (looksLikeSeries("$url $title")) TvType.TvSeries else TvType.Movie
    }

    private fun looksLikeSeries(text: String): Boolean {
        val lower = text.lowercase(Locale.ROOT)
        return lower.contains("/tv/") || lower.contains("/series/") || lower.contains("tv-series") ||
            lower.contains("web-series") || lower.contains("/season") || lower.contains("tv show") ||
            Regex("season\\s*\\d+").containsMatchIn(lower)
    }

    private fun parseRating(text: String): Double? {
        val cleaned = text.lowercase(Locale.ROOT)
        val first = Regex("(?:imdb|rating|★)\\s*[: ]*([0-9]{1,2}(?:\\.[0-9])?)").find(cleaned)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
        if (first != null) return first
        return Regex("\\b([0-9]\\.[0-9])\\b").find(cleaned)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
    }

    private fun detectPlatform(text: String): String = when {
        text.contains("netflix") -> "Netflix"
        text.contains("hotstar") || text.contains("jiohotstar") || text.contains("disney") -> "JioHotstar"
        text.contains("zee5") || text.contains("z5") -> "Z5"
        text.contains("prime video") || text.contains("amazon prime") || text.contains("primevideo") -> "Prime Video"
        text.contains("sonyliv") || text.contains("sony liv") -> "SonyLIV"
        else -> ""
    }

    private fun guessLanguage(text: String, default: String): String {
        val lower = text.lowercase(Locale.ROOT)
        return when {
            lower.contains("tamil") -> "Tamil"
            lower.contains("telugu") -> "Telugu"
            lower.contains("malayalam") -> "Malayalam"
            lower.contains("kannada") -> "Kannada"
            lower.contains("hindi") || lower.contains("bollywood") -> "Hindi"
            lower.contains("english") -> "English"
            else -> default
        }
    }

    private fun extractMeta(html: String, name: String): String {
        val escaped = Regex.escape(name)
        val pattern1 = Regex(
            "<meta[^>]*(?:property|name)\\s*=\\s*[\"']$escaped[\"'][^>]*content\\s*=\\s*[\"']([^\"']+)[\"']",
            RegexOption.IGNORE_CASE,
        )
        val pattern2 = Regex(
            "<meta[^>]*content\\s*=\\s*[\"']([^\"']+)[\"'][^>]*(?:property|name)\\s*=\\s*[\"']$escaped[\"']",
            RegexOption.IGNORE_CASE,
        )
        val value = pattern1.find(html)?.groupValues?.getOrNull(1)
            ?: pattern2.find(html)?.groupValues?.getOrNull(1)
            ?: ""
        return cleanText(value)
    }

    private fun attr(tag: String, names: List<String>): String {
        for (name in names) {
            val regex = Regex("(?:^|\\s)$name\\s*=\\s*[\"']([^\"']*)[\"']", RegexOption.IGNORE_CASE)
            val value = regex.find(tag)?.groupValues?.getOrNull(1)
            if (!value.isNullOrBlank()) return value
        }
        return ""
    }

    private fun cleanText(raw: String): String {
        var value = raw.replace(Regex("<[^>]+>"), " ")
        val entities = mapOf(
            "&amp;" to "&", "&#038;" to "&", "&#38;" to "&", "&#39;" to "'", "&#8217;" to "'",
            "&quot;" to "\"", "&#8211;" to "-", "&#8212;" to "-", "&#8230;" to "...",
            "&nbsp;" to " ", "&lt;" to "<", "&gt;" to ">", "&#8216;" to "'",
        )
        for ((key, replacement) in entities) value = value.replace(key, replacement)
        return value.replace(Regex("\\s+"), " ").trim()
    }

    private fun resolveUrl(host: String, raw: String): String? {
        val value = raw.trim()
        if (value.isBlank()) return null
        if (value.startsWith("data:", true) || value.startsWith("javascript:", true)) return null
        return when {
            value.startsWith("http://", true) || value.startsWith("https://", true) -> value
            value.startsWith("//") -> "https:$value"
            value.startsWith("/") -> "https://$host$value"
            else -> "https://$host/$value"
        }
    }

    private fun hostOf(url: String): String? {
        return runCatching {
            val trimmed = url.substringAfter("://", url)
            trimmed.substringBefore('/').substringBefore('?').substringBefore('#')
                .substringBefore(':').lowercase(Locale.ROOT).removePrefix("www.")
        }.getOrNull()?.takeIf { it.contains('.') }
    }

    private fun pathOf(url: String): String {
        val afterHost = url.substringAfter("://", url).substringAfter('/', "")
        return if (afterHost.isBlank()) "/" else "/" + afterHost.substringBefore('#')
    }

    private fun sameSite(a: String, b: String): Boolean =
        a.lowercase(Locale.ROOT).removePrefix("www.") == b.lowercase(Locale.ROOT).removePrefix("www.")

    private fun parseYear(text: String): Int? {
        val match = Regex("(19|20)\\d{2}").find(text) ?: return null
        return match.value.toIntOrNull()
    }

    private companion object {
        const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

        val knownGenres = listOf(
            "Action", "Adventure", "Animation", "Biography", "Comedy", "Crime", "Documentary",
            "Drama", "Family", "Fantasy", "History", "Horror", "Mystery", "Romance", "Sci-Fi",
            "Thriller", "War", "Musical", "Sport",
        )

        val deniedPaths = listOf(
            "?s=", "/tag/", "/category/", "/genre/", "/search", "/login", "/register",
            "/wp-", "/author/", "/page/", "/feed", "javascript:", "mailto:", "/about",
            "/contact", "/dmca", "/privacy", "/request", "/how-to", "/wp-content",
        )
    }
}
