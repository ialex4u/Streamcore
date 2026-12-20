package com.streamcore.app.engine

import java.util.Locale

/**
 * A unified search category. The title is a generic label, never a provider name.
 */
data class ContentCategory(
    val title: String,
    val items: List<MediaItem> = emptyList(),
)

/**
 * Merges home sections and search results from every active source into one set of
 * generic categories, and removes provider names from user-facing messages.
 */
object ContentUnifier {
    const val TRENDING_MOVIES = "Trending Movies"
    const val POPULAR_SERIES = "Popular Series"
    const val HINDI_REGIONAL = "Bollywood & Indian Regional"
    const val ANIME = "Anime (Sub & Hindi Dub)"
    const val LIVE_TV = "Live TV & Sports"

    val categoryOrder: List<String> = listOf(
        TRENDING_MOVIES,
        POPULAR_SERIES,
        HINDI_REGIONAL,
        ANIME,
        LIVE_TV,
    )

    private val URL_PATTERN = Regex("(?i)\\b(?:https?://|stremio://|www\\.)\\S+")
    private val DOMAIN_PATTERN = Regex(
        "(?i)\\b[a-z0-9][a-z0-9-]*\\.(?:com|net|org|io|tv|fun|xyz|app|dev|lol|cc|to|me|in|co|info|site|online|live|pro|club|ru|uk|de)\\b",
    )

    /**
     * Merges raw home sections from all active add-ons into the five unified categories.
     * Duplicate titles inside a category are removed.
     */
    fun unifyHome(rawSections: List<HomeSection>): List<HomeSection> {
        val buckets = LinkedHashMap<String, LinkedHashMap<String, MediaItem>>()
        categoryOrder.forEach { name -> buckets[name] = LinkedHashMap() }

        for (section in rawSections) {
            for (item in section.items) {
                if (item.url.isBlank()) continue
                val category = categoryForSection(section.title, item)
                val bucket = buckets.getValue(category)
                val key = if (item.type == TvType.Live) {
                    "${item.title.trim().lowercase(Locale.ROOT)}|${item.url}"
                } else {
                    "${item.title.trim().lowercase(Locale.ROOT)}|${item.type.name}"
                }
                if (key !in bucket) {
                    bucket[key] = item
                }
            }
        }

        return categoryOrder.mapNotNull { name ->
            val items = buckets.getValue(name).values.toList()
            if (items.isEmpty()) null else HomeSection(title = name, items = items)
        }
    }

    /**
     * Groups search results by generic type-based category and removes duplicates.
     */
    fun unifySearch(items: List<MediaItem>): List<ContentCategory> {
        val buckets = LinkedHashMap<String, LinkedHashMap<String, MediaItem>>()
        categoryOrder.forEach { name -> buckets[name] = LinkedHashMap() }

        for (item in items) {
            if (item.url.isBlank()) continue
            val category = categoryForItem(item)
            val bucket = buckets.getValue(category)
            val key = "${item.title.trim().lowercase(Locale.ROOT)}|${item.type.name}"
            if (key !in bucket) {
                bucket[key] = item
            }
        }

        return categoryOrder.mapNotNull { name ->
            val grouped = buckets.getValue(name).values.toList()
            if (grouped.isEmpty()) null else ContentCategory(title = name, items = grouped)
        }
    }

    fun categoryForSection(sectionTitle: String, item: MediaItem): String {
        val title = sectionTitle.lowercase(Locale.ROOT)
        return when {
            item.type == TvType.Live ||
                title.contains("live") ||
                title.contains("iptv") ||
                title.contains("channel") -> LIVE_TV

            item.type == TvType.Anime ||
                title.contains("anime") ||
                title.contains("kitsu") ||
                title.contains("manga") -> ANIME

            title.contains("hindi") ||
                title.contains("regional") ||
                title.contains("bollywood") ||
                title.contains("indian") ||
                title.contains("tamil") ||
                title.contains("telugu") ||
                title.contains("urdu") -> HINDI_REGIONAL

            item.type == TvType.TvSeries ||
                title.contains("series") ||
                title.contains("tv show") -> POPULAR_SERIES

            else -> TRENDING_MOVIES
        }
    }

    fun categoryForItem(item: MediaItem): String = when (item.type) {
        TvType.Live -> LIVE_TV
        TvType.Anime -> ANIME
        TvType.TvSeries -> POPULAR_SERIES
        TvType.Movie -> TRENDING_MOVIES
        TvType.Documentary -> HINDI_REGIONAL
    }

    /**
     * Removes raw URLs and host names from a technical error message.
     */
    fun maskErrorMessage(
        raw: String?,
        fallback: String = "Something went wrong. Please try again.",
    ): String {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return fallback
        if (URL_PATTERN.containsMatchIn(text) || DOMAIN_PATTERN.containsMatchIn(text)) {
            return fallback
        }
        return text
    }
}
