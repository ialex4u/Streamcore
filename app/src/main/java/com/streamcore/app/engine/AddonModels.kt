package com.streamcore.app.engine

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.Locale

/**
 * Standard CloudStream repository manifest, loaded from a repo.json URL.
 */
@Serializable
data class RepoManifest(
    val name: String = "",
    val description: String = "",
    @Serializable(with = FlexibleIntSerializer::class)
    val manifestVersion: Int = 1,
    val pluginLists: List<String> = emptyList(),
)

/**
 * Standard CloudStream add-on entry from a plugins.json list.
 */
@Serializable
data class AddonManifest(
    val id: String = "",
    val name: String = "",
    val internalName: String = "",
    @Serializable(with = FlexibleIntSerializer::class)
    val version: Int = 1,
    val description: String = "",
    @Serializable(with = FlexibleStringListSerializer::class)
    val authors: List<String> = emptyList(),
    @Serializable(with = TvTypeListSerializer::class)
    val tvTypes: List<TvType> = emptyList(),
    val iconUrl: String = "",
    val language: String = "en",
    val baseUrl: String = "",
    val scriptUrl: String = "",
    val url: String = "",
    val pkg: String = "",
    val apk: String = "",
    val icon: String = "",
    val versionName: String = "",
)

val AddonManifest.identityKey: String
    get() = id.ifBlank { internalName }.ifBlank { pkg }.ifBlank { scriptUrl }.trim().lowercase(Locale.ROOT)

val AddonManifest.displayName: String
    get() = name.ifBlank { internalName }.ifBlank { id }.ifBlank { "Unnamed add-on" }

private fun AddonManifest.primaryLink(): String = scriptUrl.ifBlank { url }.trim()

private fun String.withoutQueryOrFragment(): String =
    substringBefore('?').substringBefore('#').trimEnd('/')

/**
 * True when the add-on is a compiled CloudStream .cs3 binary instead of a JavaScript file.
 */
val AddonManifest.isCs3: Boolean
    get() = primaryLink().withoutQueryOrFragment().endsWith(".cs3", ignoreCase = true)

/**
 * True when the add-on is served by a Stremio add-on manifest.json endpoint.
 */
val AddonManifest.isStremio: Boolean
    get() {
        val link = primaryLink()
        return link.startsWith("stremio://", ignoreCase = true) ||
            link.withoutQueryOrFragment().endsWith("/manifest.json", ignoreCase = true)
    }

/**
 * True when the entry describes an Aniyomi extension APK, which has no JavaScript script.
 */
val AddonManifest.isAniyomi: Boolean
    get() = scriptUrl.isBlank() && url.isBlank() && apk.isNotBlank()

/**
 * Non-null when the add-on is a native binary that StreamCore cannot run.
 * The value is the label shown in the Extensions UI.
 */
val AddonManifest.nativeOnlyLabel: String?
    get() = when {
        isCs3 -> "CS3 Native (Requires JS Port)"
        isAniyomi -> "Aniyomi Native (Not Supported)"
        else -> null
    }

val AddonManifest.versionLabel: String
    get() = versionName.ifBlank { version.toString() }

/**
 * True for raw URLs that point at a Stremio add-on manifest.json file.
 */
fun isStremioManifestUrl(raw: String): Boolean {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return false
    return trimmed.startsWith("stremio://", ignoreCase = true) ||
        trimmed.withoutQueryOrFragment().endsWith("/manifest.json", ignoreCase = true)
}

/**
 * Converts a stremio:// link or host/path value into a valid https manifest URL.
 */
fun normalizeStremioUrl(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    val candidate = when {
        trimmed.startsWith("stremio://", ignoreCase = true) ->
            "https://" + trimmed.substring("stremio://".length)

        trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true) -> trimmed

        else -> "https://$trimmed"
    }
    return candidate.toHttpUrlOrNull()?.toString()
}

@Serializable
enum class TvType(val serialName: String) {
    @SerialName("Movie")
    Movie("Movie"),

    @SerialName("TvSeries")
    TvSeries("TvSeries"),

    @SerialName("Anime")
    Anime("Anime"),

    @SerialName("Live")
    Live("Live"),

    @SerialName("Documentary")
    Documentary("Documentary");

    companion object {
        fun fromRaw(raw: String): TvType? {
            val value = raw.trim()
            if (value.isEmpty()) return null
            return entries.firstOrNull { it.serialName.equals(value, ignoreCase = true) }
        }
    }
}

@Serializable
data class HomeSection(
    val title: String = "",
    val items: List<MediaItem> = emptyList(),
)

@Serializable
data class MediaItem(
    val title: String = "",
    val url: String = "",
    val posterUrl: String = "",
    val type: TvType = TvType.Movie,
    val year: Int? = null,
    val rating: Double? = null,
    val addonId: String = "",
    val language: String = "",
    val region: String = "",
    val genre: String = "",
    val platform: String = "",
    val site: String = "",
    val serverUrls: List<String> = emptyList(),
)

@Serializable
data class MediaDetails(
    val title: String = "",
    val backdropUrl: String = "",
    val posterUrl: String = "",
    val synopsis: String = "",
    val year: Int? = null,
    val rating: Double? = null,
    val type: TvType = TvType.Movie,
    val episodes: List<EpisodeItem> = emptyList(),
    val language: String = "",
    val region: String = "",
    val serverUrls: List<String> = emptyList(),
)

@Serializable
data class EpisodeItem(
    val id: String = "",
    val name: String = "",
    val season: Int? = null,
    val episode: Int? = null,
    val data: String = "",
    val posterUrl: String = "",
)

@Serializable
data class StreamLink(
    val source: String = "",
    val name: String = "",
    val url: String = "",
    val quality: String = "",
    val referer: String = "",
    val headers: Map<String, String> = emptyMap(),
    @SerialName("isM3u8")
    val isM3u8: Boolean = false,
    @SerialName("isDash")
    val isDash: Boolean = false,
    val subtitles: List<SubtitleTrack> = emptyList(),
    /** True when this link is a full watch page rendered in an ad-blocked WebView. */
    val isWebPage: Boolean = false,
    val site: String = "",
)

@Serializable
data class SubtitleTrack(
    val lang: String = "",
    val url: String = "",
)

/**
 * Accepts both JSON numbers and numeric strings, such as "4".
 */
object FlexibleIntSerializer : KSerializer<Int> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("com.streamcore.app.engine.FlexibleInt", PrimitiveKind.INT)

    override fun serialize(encoder: Encoder, value: Int) {
        encoder.encodeInt(value)
    }

    override fun deserialize(decoder: Decoder): Int {
        val jsonDecoder = decoder as? JsonDecoder ?: return decoder.decodeInt()
        return when (val element = jsonDecoder.decodeJsonElement()) {
            is JsonPrimitive -> element.intOrNull ?: element.contentOrNull?.trim()?.toIntOrNull() ?: 0
            else -> 0
        }
    }
}

/**
 * Accepts a JSON array of strings, a single string, or a comma-separated string.
 */
object FlexibleStringListSerializer : KSerializer<List<String>> {
    private val delegate = ListSerializer(String.serializer())

    override val descriptor: SerialDescriptor = delegate.descriptor

    override fun serialize(encoder: Encoder, value: List<String>) {
        delegate.serialize(encoder, value)
    }

    override fun deserialize(decoder: Decoder): List<String> {
        val jsonDecoder = decoder as? JsonDecoder ?: return delegate.deserialize(decoder)
        return when (val element = jsonDecoder.decodeJsonElement()) {
            is JsonArray -> element.mapNotNull { item ->
                (item as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
            }

            is JsonPrimitive -> element.contentOrNull
                ?.split(',')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                .orEmpty()

            else -> emptyList()
        }
    }
}

/**
 * Accepts a JSON array of TV types, a single TV type, or a comma-separated string.
 * Unknown TV types are ignored so that one unusual value does not reject an add-on.
 */
object TvTypeListSerializer : KSerializer<List<TvType>> {
    private val delegate = ListSerializer(TvType.serializer())

    override val descriptor: SerialDescriptor = delegate.descriptor

    override fun serialize(encoder: Encoder, value: List<TvType>) {
        delegate.serialize(encoder, value)
    }

    override fun deserialize(decoder: Decoder): List<TvType> {
        val jsonDecoder = decoder as? JsonDecoder ?: return delegate.deserialize(decoder)
        return when (val element = jsonDecoder.decodeJsonElement()) {
            is JsonArray -> element.mapNotNull { item ->
                (item as? JsonPrimitive)?.contentOrNull?.let(TvType::fromRaw)
            }

            is JsonPrimitive -> element.contentOrNull
                ?.split(',')
                ?.mapNotNull { TvType.fromRaw(it) }
                .orEmpty()

            else -> emptyList()
        }
    }
}
