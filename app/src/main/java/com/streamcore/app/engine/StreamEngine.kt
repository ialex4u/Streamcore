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
import org.jsoup.Jsoup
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

    // Active TBCPL + w2w.lol sites. Instant-streaming domains come first so catalog
    // cards and server URLs prefer them over download-only blogs.
    private val activeSites = listOf(
        "rivestream.app", "1waves.gd", "1flow.st", "meowtv.ru", "flickystream.mov",
        "primeflix.to", "netplayz.top", "cinema.bz", "nepu.cc", "lookmovie2.to",
        "miruro.to", "animepahe.pw", "kaa.al", "watchanimeworld.one", "animesalt.cx",
        "toonworld4all.me", "animelok.cc",
        "new1.bollyflix.tours", "1vegamovies.baby", "new18.hdhub4u.cl", "moviesmod.free",
        "prmovies.farm", "desicinemas.pk", "1tamilblasters.shop",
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
            if (india.isNotEmpty()) add(HomeSection(title = "Hindi & Indian Hits", items = india.take(80)))
            if (us.isNotEmpty()) add(HomeSection(title = "Trending Movies & Shows", items = us.take(60)))
            if (anime.isNotEmpty()) add(HomeSection(title = "Anime", items = anime.take(60)))
        }
    }

    /**
     * Hybrid catalog: scrape the homepages of the active TBCPL / w2w.lol site pool in
     * parallel with the metadata-only Cinemeta / Kitsu catalogue (posters, years, Hindi and
     * Indian discovery). Metadata never provides stream links.
     */
    suspend fun catalog(force: Boolean = false): List<MediaItem> {
        val now = System.currentTimeMillis()
        val cached = StreamCatalogCache.catalog()
        if (!force && cached.isNotEmpty() && now - StreamCatalogCache.catalogTime() < 5 * 60 * 1000L) {
            return cached
        }
        val sites = activePool()
        val raw = coroutineScope {
            val scraped = sites.map { host ->
                async(Dispatchers.IO) { runCatching { scrapeHome(host) }.getOrDefault(emptyList()) }
            }
            val metadata = async(Dispatchers.IO) {
                withTimeoutOrNull(9000L) {
                    runCatching { MetadataCatalog.discoverCatalog() }.getOrDefault(emptyList())
                }.orEmpty()
            }
            (scraped + metadata).awaitAll().flatten()
        }
        val merged = mergeItems(raw)
        StreamCatalogCache.setCatalog(merged)
        return merged
    }

    /**
     * Search the active TBCPL / w2w.lol sites in parallel with Cinemeta + Anime Kitsu
     * metadata search, then rank results with fuzzy matching so typos still find the title.
     */
    suspend fun search(query: String): List<MediaItem> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        val sites = activePool()
        val raw = coroutineScope {
            val scraped = sites.map { host ->
                async(Dispatchers.IO) { runCatching { scrapeSearch(host, trimmed) }.getOrDefault(emptyList()) }
            }
            val metadata = async(Dispatchers.IO) {
                withTimeoutOrNull(8000L) {
                    runCatching { MetadataCatalog.search(trimmed) }.getOrDefault(emptyList())
                }.orEmpty()
            }
            (scraped + metadata).awaitAll().flatten()
        }
        var merged = mergeItems(raw)
        if (merged.isEmpty()) {
            // Retry with the consonant skeleton, e.g. "tiitans" -> "titans".
            val variant = FuzzyMatcher.skeleton(trimmed)
            if (variant.isNotBlank() && !variant.equals(trimmed, ignoreCase = true)) {
                val retry = coroutineScope {
                    val scraped = sites.map { host ->
                        async(Dispatchers.IO) {
                            runCatching { scrapeSearch(host, variant) }.getOrDefault(emptyList())
                        }
                    }
                    val metadata = async(Dispatchers.IO) {
                        withTimeoutOrNull(8000L) {
                            runCatching { MetadataCatalog.search(variant) }.getOrDefault(emptyList())
                        }.orEmpty()
                    }
                    (scraped + metadata).awaitAll().flatten()
                }
                merged = mergeItems(retry)
            }
        }
        val ranked = if (merged.isEmpty()) merged else merged.sortedWith(
            compareByDescending<MediaItem> { FuzzyMatcher.score(trimmed, it.title) }
                .thenBy { streamPriority(hostOf(it.site)) },
        )
        StreamCatalogCache.putAll(ranked)
        return ranked
    }

    /** Load details directly from a TBCPL / w2w.lol watch page or a metadata URL. */
    suspend fun load(mediaUrl: String): Result<MediaDetails> = runCatching {
        val url = mediaUrl.trim()
        if (url.isBlank()) throw IllegalStateException("Missing media URL")
        val cached = StreamCatalogCache.get(url)
        val isUrl = url.startsWith("http://", true) || url.startsWith("https://", true)
        if (!isUrl) throw IllegalStateException("Unsupported media URL")

        if (MetadataCatalog.isMetadataUrl(url)) {
            val meta = MetadataCatalog.fetchMeta(url) ?: throw IllegalStateException("Metadata request failed")
            val title = meta.name.ifBlank { cached?.title.orEmpty() }.ifBlank { "Untitled" }
            val poster = meta.posterUrl.ifBlank { cached?.posterUrl.orEmpty() }
            val episodes = when {
                meta.type == TvType.Movie -> listOf(
                    EpisodeItem(
                        id = url,
                        name = title,
                        season = 0,
                        episode = 0,
                        data = url,
                        posterUrl = poster,
                    ),
                )
                meta.episodes.isNotEmpty() -> meta.episodes
                else -> listOf(
                    EpisodeItem(
                        id = url,
                        name = title,
                        season = 1,
                        episode = 1,
                        data = url,
                        posterUrl = poster,
                    ),
                )
            }
            return@runCatching MediaDetails(
                title = title,
                backdropUrl = meta.backgroundUrl.ifBlank { poster },
                posterUrl = poster,
                synopsis = meta.synopsis,
                year = meta.year ?: cached?.year,
                rating = meta.rating ?: cached?.rating,
                type = meta.type,
                episodes = episodes,
                language = meta.language.ifBlank { cached?.language.orEmpty() },
                region = meta.region.ifBlank { cached?.region.orEmpty() },
                serverUrls = cached?.serverUrls.orEmpty(),
            )
        }
        val host = hostOf(url).orEmpty()
        val meta = siteMeta(host)
        val html = fetchHtml(url)
        if (html.isNullOrBlank() && cached == null) throw IllegalStateException("Metadata request failed")

        val pageRawTitle = html?.let {
            extractMeta(it, "og:title")
                .ifBlank { extractMeta(it, "twitter:title") }
                .ifBlank {
                    Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                        .find(it)?.groupValues?.getOrNull(1).orEmpty()
                }
        }.orEmpty().let { cleanText(it).substringBefore(" - ").substringBefore(" | ").trim() }
        val (cleanPageTitle, pageTitleYear) = cleanScrapedTitle(pageRawTitle)
        val title = cleanPageTitle.ifBlank { cached?.title.orEmpty() }.ifBlank { "Untitled" }
        val poster = html?.let { extractMeta(it, "og:image").ifBlank { extractMeta(it, "twitter:image") } }
            .orEmpty().let { resolveUrl(host, it).orEmpty().ifBlank { it } }
            .ifBlank { cached?.posterUrl.orEmpty() }
        val synopsis = html?.let { extractMeta(it, "og:description").ifBlank { extractMeta(it, "description") } }.orEmpty()
        val year = pageTitleYear ?: cached?.year ?: html?.let {
            extractTitleYear(extractMeta(it, "og:title") + " " + extractMeta(it, "twitter:title"))
                ?: Regex(
                    "(?:datePublished|release_date|article:published_time)[^0-9]{0,20}((?:19|20)\\d{2})",
                    RegexOption.IGNORE_CASE,
                ).find(it)?.groupValues?.getOrNull(1)?.toIntOrNull()
        }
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
        val serverUrls = (cached?.serverUrls ?: emptyList()).ifEmpty { listOf(url) }
            .distinct()
            .sortedBy { streamPriority(hostOf(it)) }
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
     *
     * Pipeline:
     * 1. Clean the scraped title and resolve the TMDB / IMDb id plus episode-specific URLs
     *    on the TBCPL / w2w.lol streaming sites.
     * 2. Stage 1: fast parallel OkHttp + Jsoup HTTP extractor (5 seconds) that queries the
     *    rivestream.app backend API, parses watch pages, inline JS and up to 2 iframe levels.
     * 3. Stage 2: silent 360dp x 640dp off-screen WebView sniffer (14 seconds) in parallel
     *    across the top 4 player iframe URLs and watch / episode URLs.
     * [onLinksChanged] fires as soon as the first stream is captured and again when more
     * servers are found, so the native Media3 player can open at once.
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
        val cleanTitle = cleanScrapedTitle(title).first
            .ifBlank { cleanScrapedTitle(episodeData).first }
        val slug = slugify(cleanTitle)
        val s = season.coerceAtLeast(1)
        val e = episode.coerceAtLeast(1)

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
        // Match the cleaned title across the TBCPL / w2w.lol streaming sites.
        if (cleanTitle.isNotBlank()) {
            val found = runCatching {
                withTimeoutOrNull(6000L) { search(cleanTitle) }
            }.getOrNull().orEmpty()
            val needle = cleanTitle.lowercase(Locale.ROOT)
            val matched = found.filter { item ->
                val t = item.title.lowercase(Locale.ROOT)
                t == needle || t.startsWith(needle) || needle.startsWith(t) ||
                    t.contains(needle) || needle.contains(t)
            }.ifEmpty { found }
            for (item in matched.take(8)) {
                watchUrls.add(item.url)
                watchUrls.addAll(item.serverUrls)
            }
        }
        val baseWatchUrls = watchUrls
            .filter { it.startsWith("http://", true) || it.startsWith("https://", true) }
            .filterNot { MetadataCatalog.isMetadataUrl(it) }
            .distinct()
            .sortedBy { streamPriority(hostOf(it)) }
        val pageRef = mediaPageUrl.takeIf {
            it.isNotBlank() && (it.startsWith("http://", true) || it.startsWith("https://", true)) &&
                !MetadataCatalog.isMetadataUrl(it)
        }.orEmpty()

        // Resolve TMDB / IMDb id from URLs, the top matched watch pages and Cinemeta / Kitsu.
        var tmdbId: String? = null
        var imdbId: String? = null
        val tmdbOrgRegex = Regex("themoviedb\\.org/(?:movie|tv)/(\\d+)")
        val tmdbParamRegex = Regex("(?i)tmdb[_\\- ]?id[=\"':\\s]+(\\d+)")
        val tmdbDataRegex = Regex("(?i)data-tmdb-id[=\"']?(\\d+)")
        val imdbRegex = Regex("tt\\d{7,10}")
        fun scanIds(text: String) {
            if (tmdbId == null) {
                tmdbId = tmdbOrgRegex.find(text)?.groupValues?.getOrNull(1)
                    ?: tmdbParamRegex.find(text)?.groupValues?.getOrNull(1)
                    ?: tmdbDataRegex.find(text)?.groupValues?.getOrNull(1)
            }
            if (imdbId == null) imdbId = imdbRegex.find(text)?.value
        }
        scanIds(baseWatchUrls.joinToString(" ") + " " + mediaPageUrl + " " + episodeData)
        if (tmdbId == null && baseWatchUrls.isNotEmpty()) {
            val pages = coroutineScope {
                baseWatchUrls.take(4).map { url ->
                    async(Dispatchers.IO) {
                        withTimeoutOrNull(5000L) { fetchHtml(url) }.orEmpty()
                    }
                }.awaitAll()
            }
            pages.forEach { scanIds(it) }
        }
        if (tmdbId.isNullOrBlank() || imdbId.isNullOrBlank()) {
            val resolved = withTimeoutOrNull(12000L) {
                runCatching { MetadataCatalog.resolveMeta(cleanTitle, imdbId, isSeries) }.getOrNull()
            }
            if (resolved != null) {
                if (tmdbId.isNullOrBlank()) tmdbId = resolved.tmdbId.takeIf { it.isNotBlank() }
                if (imdbId.isNullOrBlank()) imdbId = resolved.imdbId.takeIf { it.isNotBlank() }
            }
        }

        val directRoutes = directPlayerRoutes(tmdbId, imdbId, isSeries, s, e)
        val episodeRoutes = linkedSetOf<String>()
        if (slug.isNotBlank()) {
            val slugs = LinkedHashSet<String>()
            slugs.add(slug)
            cleanTitle.substringBefore(':').trim().takeIf { it.length >= 2 }?.let { slugs.add(slugify(it)) }
            for (animeSlug in slugs) {
                if (isSeries) {
                    episodeRoutes.add("https://miruro.to/watch/$animeSlug-episode-$e")
                    episodeRoutes.add("https://animepahe.pw/play/$animeSlug")
                    episodeRoutes.add("https://watchanimeworld.one/episode/$animeSlug-${s}x$e/")
                    episodeRoutes.add("https://animesalt.cx/episode/$animeSlug-${s}x$e/")
                } else {
                    episodeRoutes.add("https://miruro.to/watch/$animeSlug")
                }
            }
        }
        val apiId = tmdbId?.takeIf { it.isNotBlank() }
            ?: imdbId?.takeIf { it.isNotBlank() }
        val apiRoutes = apiId?.let { id ->
            rivestreamProviders.map { provider ->
                if (isSeries) {
                    "https://rivestream.app/api/backendfetch?requestID=tvVideoProvider&id=$id&season=$s&episode=$e&service=$provider"
                } else {
                    "https://rivestream.app/api/backendfetch?requestID=movieVideoProvider&id=$id&service=$provider"
                }
            }
        }.orEmpty()

        if (baseWatchUrls.isEmpty() && directRoutes.isEmpty() && episodeRoutes.isEmpty() && apiRoutes.isEmpty()) {
            return emptyList()
        }

        val direct = mutableListOf<StreamLink>()
        val seen = LinkedHashSet<String>()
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
                    if (!linkUrl.startsWith("http://", true) && !linkUrl.startsWith("https://", true)) continue
                    if (StreamExtractor.isBlockedAdUrl(linkUrl)) continue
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

        fun addUrls(urls: List<String>, referer: String) {
            addDirect(
                urls.map { streamUrl ->
                    StreamLink(
                        source = "Server",
                        name = "Server",
                        url = streamUrl,
                        referer = referer,
                        headers = mapOf("User-Agent" to USER_AGENT, "Referer" to referer),
                        isM3u8 = streamUrl.contains(".m3u8", true),
                        isDash = streamUrl.contains(".mpd", true),
                    )
                },
            )
        }

        // Stage 1: fast parallel HTTP + recursive iframe extractor (5 seconds).
        val stage1Deadline = System.currentTimeMillis() + 5000L
        val stage1Targets = LinkedHashMap<String, String>() // url -> referer
        for (url in baseWatchUrls.take(3)) stage1Targets.putIfAbsent(url, pageRef.ifBlank { url })
        for (url in episodeRoutes) stage1Targets.putIfAbsent(url, "https://${hostOf(url).orEmpty()}/")
        for (url in directRoutes) {
            stage1Targets.putIfAbsent(url, "https://${hostOf(url).orEmpty()}/")
        }
        for (url in apiRoutes) stage1Targets.putIfAbsent(url, "https://rivestream.app/")

        val seenPages = Collections.synchronizedSet(LinkedHashSet<String>())
        val stage1 = coroutineScope {
            stage1Targets.entries.map { (url, ref) ->
                async(Dispatchers.IO) {
                    runCatching { probeHttp(url, ref, 0, stage1Deadline, seenPages) }.getOrDefault(HttpProbe())
                }
            }.awaitAll()
        }
        val iframeUrls = LinkedHashSet<String>()
        for (probe in stage1) {
            if (probe.streams.isNotEmpty()) {
                addUrls(probe.streams, pageRef.ifBlank { baseWatchUrls.firstOrNull().orEmpty() })
            }
            iframeUrls.addAll(probe.frames)
        }

        // Stage 2: silent 360dp x 640dp off-screen WebView sniffer, 14s parallel across the top 4 URLs.
        val stage2Targets = LinkedHashMap<String, String>() // url -> referer
        for (frame in iframeUrls) {
            if (stage2Targets.size >= 4) break
            stage2Targets.putIfAbsent(frame, pageRef.ifBlank { baseWatchUrls.firstOrNull() ?: frame })
        }
        for (url in directRoutes + episodeRoutes + baseWatchUrls) {
            if (stage2Targets.size >= 4) break
            val ref = if (url in baseWatchUrls) {
                pageRef.ifBlank { url }
            } else {
                pageRef.ifBlank { "https://${hostOf(url).orEmpty()}/" }
            }
            stage2Targets.putIfAbsent(url, ref)
        }

        if (stage2Targets.isNotEmpty() && synchronized(lock) { direct.size } < 3) {
            coroutineScope {
                val jobs = stage2Targets.entries.map { (url, ref) ->
                    launch(Dispatchers.Main) {
                        runCatching {
                            val links = withTimeoutOrNull(StreamExtractor.TIMEOUT_MS + 1000L) {
                                extractor.extractStreams(url, referer = ref) { first -> addDirect(listOf(first)) }
                            } ?: emptyList()
                            addDirect(links)
                        }
                    }
                }
                val finished = withTimeoutOrNull(StreamExtractor.TIMEOUT_MS + 1500L) { jobs.joinAll() }
                if (finished == null) jobs.forEach { it.cancel() }
            }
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
            "https://cinema.bz/movie/$id",
            "https://nepu.cc/movie/$id",
        ) else listOf(
            "https://rivestream.app/embed?type=tv&id=$id&season=$s&episode=$e",
            "https://1waves.gd/tv/$id/$s/$e",
            "https://1flow.st/tv/$id/$s/$e",
            "https://flickystream.mov/tv/$id/$s/$e",
            "https://primeflix.to/tv/$id/$s/$e",
            "https://netplayz.top/tv/$id/$s/$e",
            "https://cinema.bz/tv/$id/$s/$e",
            "https://nepu.cc/tv/$id/$s/$e",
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
            val rawTitle = cleanText(linkTitle.ifBlank { alt }.ifBlank { text })
            val (title, titleYear) = cleanScrapedTitle(rawTitle)
            if (title.length < 2) continue

            val metaText = (text + " " + rawTitle + " " + match.value.substringBefore('>')).lowercase(Locale.ROOT)
            val year = titleYear ?: extractTitleYear(text)
            val genre = knownGenres.firstOrNull { metaText.contains(it.lowercase(Locale.ROOT)) }.orEmpty()
            val rating = parseRating(metaText)
            val platform = detectPlatform(metaText)
            val type = when {
                meta.type == TvType.Anime -> TvType.Anime
                looksLikeSeries(absUrl + " " + title) -> TvType.TvSeries
                else -> meta.type
            }
            val language = guessLanguage(rawTitle + " " + text, meta.language)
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
                tags = (rawTitle + " " + text).take(300),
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
                map[key] = item.copy(
                    serverUrls = (listOf(item.url) + item.serverUrls)
                        .distinct()
                        .sortedBy { streamPriority(hostOf(it)) },
                )
            } else {
                val preferIncomingSite = streamPriority(hostOf(item.site)) < streamPriority(hostOf(existing.site))
                // Cinemeta / Kitsu items supply clean titles, posters and years. Prefer them
                // over WordPress "Download ... 480p" cards while keeping the stream watch URLs.
                val incomingIsMeta = MetadataCatalog.isMetadataUrl(item.url)
                val existingIsMeta = MetadataCatalog.isMetadataUrl(existing.url)
                val cleanIncoming = incomingIsMeta && !existingIsMeta
                val cleanExisting = existingIsMeta && !incomingIsMeta
                map[key] = existing.copy(
                    title = if (cleanIncoming) item.title else existing.title,
                    posterUrl = if (cleanIncoming) {
                        item.posterUrl.ifBlank { existing.posterUrl }
                    } else {
                        existing.posterUrl.ifBlank { item.posterUrl }
                    },
                    year = if (cleanIncoming) item.year ?: existing.year else existing.year ?: item.year,
                    rating = if (cleanIncoming) item.rating ?: existing.rating else existing.rating ?: item.rating,
                    genre = if (cleanIncoming) {
                        item.genre.ifBlank { existing.genre }
                    } else {
                        existing.genre.ifBlank { item.genre }
                    },
                    language = if (cleanIncoming) {
                        item.language.ifBlank { existing.language }
                    } else {
                        existing.language.ifBlank { item.language }
                    },
                    region = if (cleanIncoming) {
                        item.region.ifBlank { existing.region }
                    } else {
                        existing.region.ifBlank { item.region }
                    },
                    platform = existing.platform.ifBlank { item.platform },
                    type = if (cleanExisting) existing.type else if (cleanIncoming) item.type else existing.type,
                    site = if (preferIncomingSite) item.site else existing.site,
                    tags = existing.tags.ifBlank { item.tags },
                    serverUrls = (existing.serverUrls + item.url + item.serverUrls)
                        .distinct()
                        .sortedBy { streamPriority(hostOf(it)) },
                )
            }
        }
        return map.values.sortedBy { streamPriority(hostOf(it.site)) }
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

    private data class HttpProbe(
        val streams: List<String> = emptyList(),
        val frames: List<String> = emptyList(),
    )

    /**
     * Stage 1 HTTP probe: fetch a page, collect direct stream URLs from the HTML, inline JS
     * and JSON, then follow up to 2 levels of player iframes with proper Referer headers.
     */
    private suspend fun probeHttp(
        url: String,
        referer: String,
        depth: Int,
        deadline: Long,
        seenPages: MutableSet<String>,
    ): HttpProbe = coroutineScope {
        val remaining = deadline - System.currentTimeMillis()
        if (remaining <= 0L || url.isBlank()) return@coroutineScope HttpProbe()
        if (!seenPages.add(url)) return@coroutineScope HttpProbe()
        val body = withTimeoutOrNull(remaining) { fetchHtml(url, referer) }
            ?: return@coroutineScope HttpProbe()
        val streams = LinkedHashSet<String>()
        val frames = LinkedHashSet<String>()
        val host = hostOf(url).orEmpty()

        fun takeStream(raw: String) {
            val value = raw.trim()
                .replace("\\/", "/")
                .replace("\\u0026", "&")
                .replace("\\u003d", "=")
                .replace("\\u003f", "?")
                .replace("\\u002F", "/")
                .replace("&amp;", "&")
                .trim()
            if (value.isBlank()) return
            val resolved = resolveUrl(host, value)?.trim() ?: return
            if (!resolved.startsWith("http://", true) && !resolved.startsWith("https://", true)) return
            if (!StreamExtractor.isStreamUrl(resolved)) return
            if (StreamExtractor.isBlockedAdUrl(resolved)) return
            streams.add(resolved)
        }

        // Direct URLs and JSON fields anywhere in the response.
        Regex("https?://[^\\s\"'<>\\\\]+").findAll(body).forEach { takeStream(it.value) }
        Regex("\"(?:url|link|file|source|stream|src)\"\\s*:\\s*\"([^\"]+)\"").findAll(body)
            .forEach { takeStream(it.groupValues[1]) }
        Regex("(?:file|source|src|url)\\s*[:=]\\s*['\"]([^'\"]+\\.(?:m3u8|mp4|mpd)[^'\"]*)['\"]", RegexOption.IGNORE_CASE)
            .findAll(body).forEach { takeStream(it.groupValues[1]) }
        Regex("['\"]([^'\"\\s]+\\.(?:m3u8|mp4|mpd)(?:\\?[^'\"]*)?)['\"]", RegexOption.IGNORE_CASE)
            .findAll(body).forEach { takeStream(it.groupValues[1]) }

        if (!url.contains("/api/", true)) {
            runCatching { Jsoup.parse(body, url) }.getOrNull()?.let { doc ->
                doc.select("iframe").forEach { el ->
                    val src = el.attr("src")
                        .ifBlank { el.attr("data-src") }
                        .ifBlank { el.attr("data-lazy-src") }
                        .ifBlank { el.attr("data-original") }
                    resolveUrl(host, src)?.let { abs ->
                        if (abs.startsWith("http://", true) || abs.startsWith("https://", true)) {
                            if (!StreamExtractor.isBlockedAdUrl(abs)) frames.add(abs)
                        }
                    }
                }
                doc.select("video, video source, source").forEach { el ->
                    val src = el.attr("src").ifBlank { el.attr("data-src") }
                    if (src.isNotBlank()) takeStream(src)
                }
            }
        }

        if (depth < 2 && frames.isNotEmpty()) {
            val children = frames.take(6).map { frame ->
                async(Dispatchers.IO) { probeHttp(frame, url, depth + 1, deadline, seenPages) }
            }.awaitAll()
            for (child in children) {
                streams.addAll(child.streams)
                frames.addAll(child.frames)
            }
        }
        HttpProbe(streams = streams.toList(), frames = frames.toList())
    }

    private suspend fun fetchHtml(url: String, referer: String = ""): String? = withContext(Dispatchers.IO) {
        withTimeoutOrNull(12000L) {
            runCatching {
                val builder = Request.Builder()
                    .url(url)
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    .header("Accept-Language", "en-US,en;q=0.9,hi;q=0.8")
                if (referer.isNotBlank()) builder.header("Referer", referer)
                val request = builder.get().build()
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

    /** Extract a release year only from a bracketed year or one tied to release tags. */
    private fun extractTitleYear(raw: String): Int? {
        val text = cleanText(raw)
        if (text.isBlank()) return null
        val bracket = Regex("[\\(\\{\\[\\s]*?((?:19|20)\\d{2})\\s*[\\)\\}\\]]").find(text)
        if (bracket != null) return bracket.groupValues[1].toIntOrNull()
        val inline = Regex(
            "\\b((?:19|20)\\d{2})\\b(?=\\s*(?:dual|hindi|english|tamil|telugu|malayalam|kannada|480p|720p|1080p|2160p|4k|esub|esubs|hdtc|hdcam|hdtv|web|bluray|dvdrip|movie|full|download|watch|hq|cam|pre))",
            RegexOption.IGNORE_CASE,
        ).find(text)
        return inline?.groupValues?.getOrNull(1)?.toIntOrNull()
    }

    /**
     * Strip WordPress download junk from scraped titles.
     * "Download Dune: Part Three (2026) Dual Audio [Hindi-English] 1080p" ->
     * "Dune: Part Three" with year 2026.
     */
    private fun cleanScrapedTitle(raw: String): Pair<String, Int?> {
        val original = cleanText(raw)
        if (original.isBlank()) return "" to null
        val year = extractTitleYear(original)
        var value = original.replace(
            Regex("^\\s*(?:download|watch|free\\s+download)\\s+", RegexOption.IGNORE_CASE),
            "",
        )
        val cutPatterns = listOf(
            Regex("[\\(\\{\\[\\s]*?(?:19|20)\\d{2}\\s*[\\)\\}\\]]"),
            Regex("\\b(?:19|20)\\d{2}\\b(?=\\s*(?:dual|hindi|english|tamil|telugu|malayalam|kannada|480p|720p|1080p|2160p|4k|esub|esubs|hdtc|hdcam|hdtv|web|bluray|dvdrip|movie|full|download|watch))", RegexOption.IGNORE_CASE),
            Regex("\\{[^}]*\\}"),
            Regex("\\[[^\\]]*(?:hindi|english|tamil|telugu|malayalam|kannada|dual|480p|720p|1080p|2160p|4k|esub|esubs|hdtc|hdcam|web|rip|bluray|cam)[^\\]]*\\]", RegexOption.IGNORE_CASE),
            Regex("\\b(?:480p|720p|1080p|2160p|4k|hdtc|hdtv|hdcam|web\\s*-?\\s*dl|webrip|bluray|dvdrip|hdrip|predvd|predvdrip|camrip|esub|esubs|dual\\s+audio|hindi|english|tamil|telugu|malayalam|kannada|watch\\s+online|full\\s+movie|movie\\s+download|free\\s+download)\\b", RegexOption.IGNORE_CASE),
            Regex("\\|\\s*(?:480p|720p|1080p|2160p|4k|hindi|english|dual|web|hd)", RegexOption.IGNORE_CASE),
        )
        var cutAt = value.length
        for (pattern in cutPatterns) {
            val match = pattern.find(value) ?: continue
            if (match.range.first in 1 until cutAt) cutAt = match.range.first
        }
        value = value.substring(0, cutAt)
            .replace(Regex("\\s+"), " ")
            .trim()
            .trim('-', '|', ':', '–', '—', ',', '.', '_', ' ')
            .replace(Regex("\\s+\\|\\s*$"), "")
            .trim()
        if (value.length < 2) value = original
        return value to year
    }

    private fun slugify(title: String): String =
        title.lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')

    /** 0 = instant-streaming site, 1 = other, 2 = download-only blog. */
    private fun streamPriority(host: String?): Int {
        val h = host?.lowercase(Locale.ROOT).orEmpty()
        return when {
            streamingSites.any { h == it || h.endsWith(".$it") } -> 0
            downloadSites.any { h.contains(it) } -> 2
            else -> 1
        }
    }

    private companion object {
        const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

        val streamingSites = listOf(
            "rivestream.app", "1waves.gd", "1flow.st", "meowtv.ru", "flickystream.mov",
            "primeflix.to", "netplayz.top", "cinema.bz", "nepu.cc", "lookmovie2.to",
            "miruro.to", "animepahe.pw", "kaa.al", "watchanimeworld.one", "animesalt.cx",
            "toonworld4all.me", "animelok.cc",
        )

        // Rivestream backend provider services queried through the DoH HTTP client first.
        val rivestreamProviders = listOf("flowcast", "asiacloud", "lumina", "shadow", "alpha")

        val downloadSites = listOf(
            "bollyflix", "vegamovies", "hdhub4u", "moviesmod", "prmovies",
            "desicinemas", "1tamilblasters", "watchanimeworld", "animesalt",
        )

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
