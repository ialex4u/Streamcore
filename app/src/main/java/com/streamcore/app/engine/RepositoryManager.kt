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
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.intOrNull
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
private const val MAX_REPOSITORY_DOCUMENTS = 80
private const val MAX_NESTING_DEPTH = 5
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

    /**
     * Registers the built-in Stremio add-ons and Indian CloudStream repositories on first launch.
     */
    suspend fun bootstrapDefaults() {
        val urls = mutableListOf<String>()
        urls += com.streamcore.app.engine.SecurityVault.stremioPresets().map { it.second }
        urls += listOf("csx", "phisherrepo")
        for (raw in urls) {
            runCatching { addRepository(raw) }
        }
    }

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
     * Downloads and validates a Stremio manifest.json document so it can be cached in Room.
     */
    suspend fun downloadStremioManifest(manifestUrl: String): Result<String> = runCatching {
        val canonical = normalizeStremioUrl(manifestUrl)
            ?: throw IllegalArgumentException("Invalid Stremio manifest URL: $manifestUrl")
        val text = fetchText(canonical)
        StremioRuntime.parseAddonManifest(canonical, text)
        text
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
            if (isStremioManifestUrl(repositoryUrl)) {
                val canonical = normalizeStremioUrl(repositoryUrl)
                    ?: throw IOException("Invalid Stremio manifest URL: $repositoryUrl")
                val text = fetchText(canonical)
                val addon = StremioRuntime.parseAddonManifest(canonical, text)
                return RepositoryResult.Success(
                    ResolvedRepository(
                        url = repositoryUrl,
                        manifest = RepoManifest(
                            name = addon.name,
                            description = addon.description,
                            manifestVersion = 1,
                        ),
                        pluginLists = emptyList(),
                        addons = listOf(addon.normalized()).filter { it.isUsable() },
                    ),
                )
            }

            RepositoryResult.Success(CrawlContext(repositoryUrl).run())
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

    /**
     * Walks a repository document and every nested repository or plugin list it points to.
     * Supports repo.json, plugins.json, CS.json/CNC.json style manifests, Aniyomi
     * index.min.json arrays, and Stremio manifest.json URLs found along the way.
     */
    private inner class CrawlContext(private val rootUrl: String) {
        private val errors = mutableListOf<String>()
        private val pluginLists = mutableListOf<String>()
        private val addons = mutableListOf<AddonManifest>()
        private val visited = mutableSetOf<String>()
        private var rootName = ""
        private var rootDescription = ""
        private var rootManifest: RepoManifest? = null

        suspend fun run(): ResolvedRepository {
            processUrl(rootUrl, depth = 0, isRoot = true)
            return ResolvedRepository(
                url = rootUrl,
                manifest = rootManifest ?: RepoManifest(
                    name = rootName.ifBlank { deriveRepositoryName(rootUrl) },
                    description = rootDescription,
                    manifestVersion = 1,
                ),
                pluginLists = pluginLists.distinct(),
                addons = addons.map { it.normalized() }.filter { it.isUsable() },
                errors = errors.toList(),
            )
        }

        private suspend fun processUrl(rawUrl: String, depth: Int, isRoot: Boolean = false) {
            val url = resolveReference(rootUrl, rawUrl).trim()
            if (url.isEmpty()) return
            if (url.toHttpUrlOrNull() == null) {
                errors += "Unsupported repository URL: $url"
                return
            }
            if (!visited.add(url.lowercase(Locale.ROOT))) return
            if (visited.size > MAX_REPOSITORY_DOCUMENTS) {
                errors += "Stopped after $MAX_REPOSITORY_DOCUMENTS repository documents"
                return
            }
            if (depth > MAX_NESTING_DEPTH) {
                errors += "Nested repository is deeper than $MAX_NESTING_DEPTH levels: $url"
                return
            }

            if (isStremioManifestUrl(url)) {
                try {
                    val text = fetchText(url)
                    addons += StremioRuntime.parseAddonManifest(url, text)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Exception) {
                    errors += "Stremio add-on $url: ${error.message ?: error.javaClass.simpleName}"
                }
                return
            }

            val text = try {
                fetchText(url)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                if (isRoot) throw error
                errors += "Repository $url: ${error.message ?: error.javaClass.simpleName}"
                return
            }

            val element = try {
                json.parseToJsonElement(text)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                if (isRoot) {
                    throw IOException("Invalid JSON in $url: ${error.message ?: "parse error"}")
                }
                errors += "Repository $url: invalid JSON"
                return
            }

            processElement(element, url, depth, isRoot)
        }

        private suspend fun processElement(
            element: JsonElement,
            sourceUrl: String,
            depth: Int,
            isRoot: Boolean,
        ) {
            when (element) {
                is JsonObject -> processObject(element, sourceUrl, depth, isRoot)
                is JsonArray -> {
                    for (entry in element) {
                        when (entry) {
                            is JsonObject -> {
                                if (entry.containsKey("pluginLists") ||
                                    entry.containsKey("repositories")
                                ) {
                                    processObject(entry, sourceUrl, depth, isRoot = false)
                                } else {
                                    parseAddonEntry(entry)?.let { addons += it }
                                }
                            }

                            is JsonPrimitive -> if (entry.isString) {
                                processUrl(entry.contentOrNull.orEmpty(), depth + 1)
                            }

                            else -> Unit
                        }
                    }
                }

                else -> if (isRoot) {
                    throw IOException("Repository $sourceUrl does not contain a JSON object or array")
                }
            }
        }

        private suspend fun processObject(
            obj: JsonObject,
            sourceUrl: String,
            depth: Int,
            isRoot: Boolean,
        ) {
            val pluginListElements = obj["pluginLists"] as? JsonArray
            val repositoryElements = obj["repositories"] as? JsonArray

            if (pluginListElements != null || repositoryElements != null) {
                val decoded = runCatching { json.decodeFromJsonElement<RepoManifest>(obj) }.getOrNull()
                if (isRoot) {
                    rootManifest = decoded
                    rootName = decoded?.name.orEmpty().ifBlank { obj.stringField("name") }
                    rootDescription = decoded?.description.orEmpty()
                        .ifBlank { obj.stringField("description") }
                }
                val references = mutableListOf<String>()
                pluginListElements?.forEach { entry ->
                    if (entry is JsonPrimitive) {
                        entry.contentOrNull?.takeIf { it.isNotBlank() }?.let { references += it }
                    }
                }
                repositoryElements?.forEach { entry ->
                    when (entry) {
                        is JsonPrimitive ->
                            entry.contentOrNull?.takeIf { it.isNotBlank() }?.let { references += it }

                        is JsonObject -> entry.stringField("url")
                            .takeIf { it.isNotBlank() }
                            ?.let { references += it }

                        else -> Unit
                    }
                }
                for (reference in references) {
                    val resolved = resolveReference(sourceUrl, reference)
                    if (resolved.isNotBlank()) {
                        pluginLists += resolved
                    }
                    processUrl(resolved, depth + 1)
                }
                return
            }

            val wrapper = (obj["plugins"] as? JsonArray) ?: (obj["addons"] as? JsonArray)
            if (wrapper != null) {
                for (entry in wrapper) {
                    if (entry is JsonObject) {
                        parseAddonEntry(entry)?.let { addons += it }
                    }
                }
                return
            }

            if (looksLikeAddon(obj)) {
                parseAddonEntry(obj)?.let { addons += it }
                return
            }

            if (isRoot) {
                throw IOException("Repository $sourceUrl has an unsupported schema")
            }
        }

        private fun looksLikeAddon(obj: JsonObject): Boolean =
            obj.containsKey("scriptUrl") ||
                obj.containsKey("url") ||
                obj.containsKey("apk") ||
                obj.containsKey("internalName") ||
                obj.containsKey("tvTypes") ||
                obj.containsKey("pkg")

        private fun parseAddonEntry(entry: JsonObject): AddonManifest? {
            val decoded = runCatching { json.decodeFromJsonElement<AddonManifest>(entry) }.getOrNull()
                ?: return null
            val pkg = decoded.pkg.trim()
            val apk = decoded.apk.trim()
            val isAniyomiEntry = pkg.isNotBlank() && apk.isNotBlank() &&
                decoded.scriptUrl.isBlank() && decoded.url.isBlank()
            if (isAniyomiEntry) {
                val sourceUrls = (entry["sources"] as? JsonArray).orEmpty().mapNotNull { element ->
                    (element as? JsonObject)?.stringField("baseUrl")?.takeIf { it.isNotBlank() }
                }
                val code = (entry["code"] as? JsonPrimitive)?.let { primitive ->
                    primitive.intOrNull ?: primitive.contentOrNull?.toIntOrNull()
                }
                val language = entry.stringField("lang").ifBlank { entry.stringField("language") }
                val icon = entry.stringField("icon")
                return decoded.copy(
                    id = pkg,
                    internalName = pkg,
                    name = decoded.name.ifBlank { pkg },
                    version = code?.takeIf { it > 0 } ?: decoded.version.takeIf { it > 0 } ?: 1,
                    authors = decoded.authors.ifEmpty { listOf("Aniyomi Extension") },
                    tvTypes = decoded.tvTypes.ifEmpty { listOf(TvType.Anime) },
                    language = language.ifBlank { "en" },
                    baseUrl = decoded.baseUrl.ifBlank { sourceUrls.firstOrNull().orEmpty() },
                    iconUrl = decoded.iconUrl.ifBlank { icon },
                    pkg = pkg,
                    apk = apk,
                )
            }
            if (!looksLikeAddon(entry)) return null
            return decoded.copy(name = decoded.name.ifBlank { decoded.internalName })
        }
    }

    private fun deriveRepositoryName(url: String): String {
        val parsed = url.toHttpUrlOrNull() ?: return url
        val segments = parsed.pathSegments.filter { it.isNotBlank() }
        return when {
            parsed.host.equals("raw.githubusercontent.com", ignoreCase = true) && segments.size >= 2 ->
                "${segments[0]}/${segments[1]}"

            segments.isNotEmpty() -> "${parsed.host}/${segments.first()}"
            else -> parsed.host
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
        val rawScript = scriptUrl.ifBlank { url }.trim()
        val normalizedScriptUrl = if (isStremioManifestUrl(rawScript)) {
            normalizeStremioUrl(rawScript) ?: rawScript
        } else {
            rawScript
        }
        val normalizedId = id.ifBlank { internalName }.ifBlank { pkg }
            .ifBlank { normalizedScriptUrl }
            .trim()
        val normalizedVersion = if (version > 0) version else 1
        return copy(
            id = normalizedId,
            name = name.ifBlank { internalName }.ifBlank { pkg }.ifBlank { normalizedId }.trim(),
            internalName = internalName.ifBlank { id }.ifBlank { pkg }.ifBlank { normalizedId }.trim(),
            scriptUrl = normalizedScriptUrl,
            iconUrl = iconUrl.ifBlank { icon }.trim(),
            language = language.ifBlank { "en" }.trim(),
            version = normalizedVersion,
        )
    }

    private fun AddonManifest.isUsable(): Boolean =
        (scriptUrl.isNotBlank() || apk.isNotBlank()) &&
            (id.isNotBlank() || name.isNotBlank() || internalName.isNotBlank())

    private sealed interface RepositoryResult {
        data class Success(val repository: ResolvedRepository) : RepositoryResult
        data class Failure(val error: RepositoryError) : RepositoryResult
    }

    companion object {
        fun defaultHttpClient(): OkHttpClient = NetworkClient.shared

        val REPOSITORY_SHORTCODES: Map<String, String>
            get() = SecurityVault.repositoryShortcodes()

        fun normalizeRepositoryUrl(raw: String): String {
            val trimmed = raw.trim()
            require(trimmed.isNotEmpty()) { "Repository URL is empty" }
            SecurityVault.repositoryUrlFor(trimmed)?.let { return it }
            if (trimmed.startsWith("stremio://", ignoreCase = true)) {
                return normalizeStremioUrl(trimmed)
                    ?: throw IllegalArgumentException("Invalid Stremio URL: $raw")
            }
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

private fun JsonObject.stringField(key: String): String =
    (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
