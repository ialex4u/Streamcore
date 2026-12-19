package com.streamcore.app.engine

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit

private val Context.streamCoreRepositoryStore: DataStore<Preferences> by preferencesDataStore(
    name = "streamcore_repositories",
)

private val REPOSITORY_URLS_KEY = stringPreferencesKey("repository_urls")

private const val MAX_DOCUMENT_CHARS = 8 * 1024 * 1024
private const val HTTP_CONNECT_TIMEOUT_SECONDS = 10L
private const val HTTP_READ_TIMEOUT_SECONDS = 20L
private const val HTTP_CALL_TIMEOUT_SECONDS = 30L
private const val USER_AGENT = "StreamCore/1.0 (Android)"

data class RepositoryError(
    val url: String,
    val message: String,
)

data class ResolvedRepository(
    val url: String,
    val manifest: RepoManifest,
    val pluginLists: List<String>,
    val addons: List<AddonManifest> = emptyList(),
    val errors: List<String> = emptyList(),
)

data class RepositorySnapshot(
    val repositories: List<ResolvedRepository> = emptyList(),
    val addons: List<AddonManifest> = emptyList(),
    val errors: List<RepositoryError> = emptyList(),
)

data class AddonUpdate(
    val addon: AddonManifest,
    val installedVersion: Int,
    val installedAddon: AddonManifest,
)

/**
 * Stores user-added CloudStream repository URLs, resolves their repo.json manifests,
 * loads every plugins.json list, and removes duplicate add-on entries.
 */
class RepositoryManager(
    context: Context,
    client: OkHttpClient = defaultHttpClient(),
) {
    private val dataStore = context.applicationContext.streamCoreRepositoryStore

    private val httpClient: OkHttpClient = client.newBuilder()
        .connectTimeout(HTTP_CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(HTTP_READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .callTimeout(HTTP_CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private val refreshMutex = Mutex()

    private val _snapshot = MutableStateFlow(RepositorySnapshot())
    val snapshot: StateFlow<RepositorySnapshot> = _snapshot.asStateFlow()

    private val _availableAddons = MutableStateFlow<List<AddonManifest>>(emptyList())
    val availableAddons: StateFlow<List<AddonManifest>> = _availableAddons.asStateFlow()

    val repositoryUrls: Flow<List<String>> = dataStore.data.map { preferences ->
        decodeUrls(preferences[REPOSITORY_URLS_KEY])
    }

    /**
     * Saves a repository URL, then fetches it and all repositories already saved.
     * Fetch problems for a single repository are reported in [RepositorySnapshot.errors].
     */
    suspend fun addRepository(url: String): Result<RepositorySnapshot> = runCatching {
        val normalized = normalizeRepositoryUrl(url)
        refreshMutex.withLock {
            val current = decodeUrls(dataStore.data.first()[REPOSITORY_URLS_KEY])
            if (normalized !in current) {
                persistUrls(current + normalized)
            }
        }
        refresh().getOrThrow()
    }

    /**
     * Removes a saved repository and updates the cached catalog without another network call.
     */
    suspend fun removeRepository(url: String): Boolean = refreshMutex.withLock {
        val normalized = runCatching { normalizeRepositoryUrl(url) }.getOrDefault(url.trim())
        val current = decodeUrls(dataStore.data.first()[REPOSITORY_URLS_KEY])
        val updated = current.filterNot { it == normalized || it == url.trim() }
        if (updated.size == current.size) {
            return@withLock false
        }

        persistUrls(updated)

        val previous = _snapshot.value
        val remainingRepositories = previous.repositories.filterNot {
            it.url == normalized || it.url == url.trim()
        }
        val remainingErrors = previous.errors.filterNot {
            it.url == normalized || it.url == url.trim()
        }
        publish(
            previous.copy(
                repositories = remainingRepositories,
                addons = deduplicateAddons(remainingRepositories.flatMap { it.addons }),
                errors = remainingErrors,
            ),
        )
        true
    }

    /**
     * Fetches every saved repository, resolves all of its plugin lists, and refreshes the cache.
     */
    suspend fun refresh(): Result<RepositorySnapshot> = runCatching {
        refreshMutex.withLock {
            val urls = repositoryUrls.first()
            if (urls.isEmpty()) {
                val empty = RepositorySnapshot()
                publish(empty)
                return@withLock empty
            }

            val results = coroutineScope {
                urls.map { repositoryUrl ->
                    async(Dispatchers.IO) { resolveRepository(repositoryUrl) }
                }.awaitAll()
            }

            val repositories = results
                .filterIsInstance<RepositoryResult.Success>()
                .map { it.repository }

            val errors = results
                .filterIsInstance<RepositoryResult.Failure>()
                .map { it.error }
                .toMutableList()

            repositories.forEach { repository ->
                repository.errors.forEach { message ->
                    errors += RepositoryError(repository.url, message)
                }
            }

            val fresh = RepositorySnapshot(
                repositories = repositories,
                addons = deduplicateAddons(repositories.flatMap { it.addons }),
                errors = errors,
            )
            publish(fresh)
            fresh
        }
    }

    /**
     * Downloads an add-on JavaScript file so it can be cached in Room for offline use.
     */
    suspend fun downloadScript(scriptUrl: String): Result<String> = runCatching {
        val url = scriptUrl.trim().toHttpUrlOrNull()
            ?: throw IllegalArgumentException("Invalid script URL: $scriptUrl")
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/javascript, text/javascript, */*;q=0.8")
                .header("User-Agent", USER_AGENT)
                .get()
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("HTTP ${response.code} for $scriptUrl")
                }
                val body = response.body ?: throw IOException("Empty response for $scriptUrl")
                val text = body.string()
                if (text.length > MAX_DOCUMENT_CHARS) {
                    throw IOException("Script is too large for $scriptUrl")
                }
                text.removePrefix("\uFEFF")
            }
        }
    }

    /**
     * Saves repository URLs without fetching them. Existing URLs are kept.
     */
    suspend fun saveRepositoryUrls(urls: List<String>): Result<Unit> = runCatching {
        val normalized = urls.mapNotNull { raw ->
            runCatching { normalizeRepositoryUrl(raw) }.getOrNull()
        }.distinct()
        refreshMutex.withLock {
            val current = decodeUrls(dataStore.data.first()[REPOSITORY_URLS_KEY])
            persistUrls((current + normalized).distinct())
        }
    }

    /**
     * Returns the cached add-ons, or refreshes first when [refresh] is true.
     */
    suspend fun getAvailableAddons(refresh: Boolean = false): Result<List<AddonManifest>> = runCatching {
        if (refresh) {
            this.refresh().getOrThrow()
        }
        _snapshot.value.addons
    }

    /**
     * Finds a cached add-on by id, internal name, or identity key.
     */
    fun getAddon(addonId: String): AddonManifest? {
        val key = addonId.trim().lowercase(Locale.ROOT)
        if (key.isEmpty()) return null
        return _snapshot.value.addons.firstOrNull { addon ->
            addon.identityKey == key ||
                addon.id.lowercase(Locale.ROOT) == key ||
                addon.internalName.lowercase(Locale.ROOT) == key
        }
    }

    /**
     * Compares installed add-ons with the latest available add-ons.
     * Refreshes the repositories first by default so update checks are current.
     */
    suspend fun checkUpdates(
        installed: List<AddonManifest>,
        refresh: Boolean = true,
    ): Result<List<AddonUpdate>> = runCatching {
        if (refresh) {
            this.refresh().getOrThrow()
        }
        findUpdates(installed, _snapshot.value.addons)
    }

    private suspend fun resolveRepository(repositoryUrl: String): RepositoryResult {
        return try {
            val manifest = json.decodeFromString<RepoManifest>(fetchText(repositoryUrl))
            val pluginListUrls = manifest.pluginLists
                .map { resolveReference(repositoryUrl, it) }
                .filter { it.isNotBlank() }
                .distinct()

            val errors = mutableListOf<String>()
            val addons = mutableListOf<AddonManifest>()

            for (pluginListUrl in pluginListUrls) {
                if (pluginListUrl.toHttpUrlOrNull() == null) {
                    errors += "Unsupported plugin list URL: $pluginListUrl"
                    continue
                }
                try {
                    addons += parsePluginList(fetchText(pluginListUrl))
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Exception) {
                    errors += "Plugin list $pluginListUrl: ${error.message ?: error.javaClass.simpleName}"
                }
            }

            RepositoryResult.Success(
                ResolvedRepository(
                    url = repositoryUrl,
                    manifest = manifest,
                    pluginLists = pluginListUrls,
                    addons = addons.map { it.normalized() }.filter { it.isUsable() },
                    errors = errors,
                ),
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            RepositoryResult.Failure(
                RepositoryError(
                    url = repositoryUrl,
                    message = error.message ?: error.javaClass.simpleName,
                ),
            )
        }
    }

    private suspend fun fetchText(url: String): String = withContext(Dispatchers.IO) {
        val httpUrl = url.toHttpUrlOrNull()
            ?: throw IOException("Unsupported URL: $url")
        val request = Request.Builder()
            .url(httpUrl)
            .header("Accept", "application/json, text/plain, */*")
            .header("User-Agent", USER_AGENT)
            .get()
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code} for $url")
            }
            val body = response.body ?: throw IOException("Empty response for $url")
            val text = body.string()
            if (text.length > MAX_DOCUMENT_CHARS) {
                throw IOException("Response is too large for $url")
            }
            text.removePrefix("\uFEFF").trim()
        }
    }

    private fun parsePluginList(text: String): List<AddonManifest> {
        val root = json.parseToJsonElement(text)
        val entries = when (root) {
            is JsonArray -> root
            is JsonObject -> {
                val nested = root["plugins"] ?: root["addons"]
                when {
                    nested is JsonArray -> nested
                    nested != null -> throw IOException("Plugin list wrapper must contain a JSON array")
                    root.containsKey("scriptUrl") || root.containsKey("url") ||
                        root.containsKey("internalName") -> JsonArray(listOf(root))
                    else -> throw IOException("Plugin list must be a JSON array or contain a 'plugins' array")
                }
            }

            else -> throw IOException("Plugin list must contain a JSON array")
        }

        return entries.mapNotNull { entry ->
            runCatching {
                json.decodeFromJsonElement<AddonManifest>(entry)
            }.getOrNull()
        }
    }

    private fun resolveReference(baseUrl: String, reference: String): String {
        val trimmed = reference.trim()
        if (trimmed.isEmpty()) return ""
        return baseUrl.toHttpUrlOrNull()?.resolve(trimmed)?.toString() ?: trimmed
    }

    private suspend fun persistUrls(urls: List<String>) {
        val encoded = json.encodeToString(urls)
        dataStore.edit { preferences ->
            preferences[REPOSITORY_URLS_KEY] = encoded
        }
    }

    private fun decodeUrls(value: String?): List<String> {
        if (value.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<String>>(value) }.getOrDefault(emptyList())
    }

    private fun publish(value: RepositorySnapshot) {
        _snapshot.value = value
        _availableAddons.value = value.addons
    }

    private fun AddonManifest.normalized(): AddonManifest {
        val normalizedScriptUrl = scriptUrl.ifBlank { url }.trim()
        val normalizedId = id.ifBlank { internalName }
            .ifBlank { normalizedScriptUrl }
            .trim()
        return copy(
            id = normalizedId,
            name = name.ifBlank { internalName }.ifBlank { normalizedId }.trim(),
            internalName = internalName.ifBlank { id }.ifBlank { normalizedId }.trim(),
            scriptUrl = normalizedScriptUrl,
        )
    }

    private fun AddonManifest.isUsable(): Boolean =
        scriptUrl.isNotBlank() && (id.isNotBlank() || name.isNotBlank() || internalName.isNotBlank())

    private sealed interface RepositoryResult {
        data class Success(val repository: ResolvedRepository) : RepositoryResult
        data class Failure(val error: RepositoryError) : RepositoryResult
    }

    companion object {
        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder().build()

        fun normalizeRepositoryUrl(raw: String): String {
            val trimmed = raw.trim()
            require(trimmed.isNotEmpty()) { "Repository URL is empty" }
            val hasHttpScheme = trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true)
            val candidate = if (hasHttpScheme) trimmed else "https://$trimmed"
            return candidate.toHttpUrlOrNull()?.toString()
                ?: throw IllegalArgumentException("Invalid repository URL: $raw")
        }

        /**
         * Keeps one add-on per identity key. When two entries share a key, the higher
         * version wins. Original repository order is preserved.
         */
        fun deduplicateAddons(addons: List<AddonManifest>): List<AddonManifest> {
            val unique = LinkedHashMap<String, AddonManifest>()
            for (addon in addons) {
                val key = addon.identityKey.ifBlank { addon.scriptUrl.trim().lowercase(Locale.ROOT) }
                if (key.isEmpty()) continue
                val existing = unique[key]
                if (existing == null || addon.version > existing.version) {
                    unique[key] = addon
                }
            }
            return unique.values.toList()
        }

        /**
         * Returns available add-ons whose version is higher than the installed version.
         */
        fun findUpdates(
            installed: List<AddonManifest>,
            available: List<AddonManifest>,
        ): List<AddonUpdate> {
            val availableByKey = available.associateBy { it.identityKey }
            return installed.mapNotNull { current ->
                val candidate = availableByKey[current.identityKey] ?: return@mapNotNull null
                if (candidate.version > current.version) {
                    AddonUpdate(
                        addon = candidate,
                        installedVersion = current.version,
                        installedAddon = current,
                    )
                } else {
                    null
                }
            }
        }
    }
}
