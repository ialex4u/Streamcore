package com.streamcore.app.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.streamcore.app.engine.AddonManifest
import com.streamcore.app.engine.TvType
import com.streamcore.app.engine.identityKey
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
enum class BookmarkStatus(val label: String) {
    PlanToWatch("Plan to Watch"),
    Watching("Watching"),
    Completed("Completed"),
}

@Entity(
    tableName = "watch_history",
    primaryKeys = ["url", "addonId", "season", "episode"],
)
@Serializable
data class WatchHistoryEntity(
    val url: String,
    val addonId: String,
    val title: String,
    val posterUrl: String,
    val season: Int = 0,
    val episode: Int = 0,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val updatedAt: Long = 0L,
)

@Entity(
    tableName = "bookmarks",
    primaryKeys = ["url", "addonId"],
)
@Serializable
data class BookmarkEntity(
    val url: String,
    val addonId: String,
    val title: String,
    val posterUrl: String,
    val status: BookmarkStatus = BookmarkStatus.PlanToWatch,
    val updatedAt: Long = 0L,
)

@Entity(tableName = "repositories")
@Serializable
data class RepoEntity(
    @PrimaryKey val url: String,
    val name: String = "",
    val description: String = "",
    val addedAt: Long = 0L,
)

@Entity(tableName = "installed_addons")
data class InstalledAddonEntity(
    @PrimaryKey val id: String,
    val repoUrl: String = "",
    val name: String = "",
    val version: Int = 1,
    val description: String = "",
    val author: String = "",
    val iconUrl: String = "",
    val tvTypesJson: String = "[]",
    val baseUrl: String = "",
    val scriptUrl: String = "",
    val cachedScript: String = "",
    val isEnabled: Boolean = true,
)

private val entityJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

fun encodeTvTypes(types: List<TvType>): String =
    entityJson.encodeToString(ListSerializer(TvType.serializer()), types)

fun decodeTvTypes(raw: String): List<TvType> =
    runCatching {
        entityJson.decodeFromString(ListSerializer(TvType.serializer()), raw)
    }.getOrDefault(emptyList())

fun InstalledAddonEntity.toAddonManifest(): AddonManifest = AddonManifest(
    id = id,
    name = name,
    internalName = id,
    version = version,
    description = description,
    authors = author.split(',').map { it.trim() }.filter { it.isNotEmpty() },
    tvTypes = decodeTvTypes(tvTypesJson),
    iconUrl = iconUrl,
    language = "en",
    baseUrl = baseUrl,
    scriptUrl = scriptUrl,
)

fun AddonManifest.toInstalledEntity(
    repoUrl: String,
    cachedScript: String,
    isEnabled: Boolean = true,
): InstalledAddonEntity = InstalledAddonEntity(
    id = id.ifBlank { internalName }.ifBlank { identityKey },
    repoUrl = repoUrl,
    name = name.ifBlank { internalName }.ifBlank { id },
    version = version,
    description = description,
    author = authors.joinToString(", "),
    iconUrl = iconUrl,
    tvTypesJson = encodeTvTypes(tvTypes),
    baseUrl = baseUrl,
    scriptUrl = scriptUrl,
    cachedScript = cachedScript,
    isEnabled = isEnabled,
)
