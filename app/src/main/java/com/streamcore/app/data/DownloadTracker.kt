package com.streamcore.app.data

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class DownloadStatus(val label: String) {
    Queued("Queued"),
    Running("Downloading"),
    Paused("Paused"),
    Successful("Completed"),
    Failed("Failed"),
}

data class DownloadItem(
    val id: Long,
    val title: String,
    val url: String,
    val status: DownloadStatus,
    val progress: Float,
    val localUri: String?,
    val error: String?,
)

/**
 * Tracks MP4 files downloaded by the app through Android's DownloadManager.
 * Files are stored in the app-specific external Downloads folder.
 */
class DownloadTracker(context: Context) {
    private val appContext = context.applicationContext
    private val downloadManager =
        appContext.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    private val preferences =
        appContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    private val _downloads = MutableStateFlow<List<DownloadItem>>(emptyList())
    val downloads: StateFlow<List<DownloadItem>> = _downloads.asStateFlow()

    init {
        refresh()
    }

    fun enqueue(
        url: String,
        title: String,
        headers: Map<String, String> = emptyMap(),
        referer: String? = null,
    ): Long {
        val safeTitle = title.ifBlank { "StreamCore video" }
        val baseName = safeTitle
            .replace(Regex("[^A-Za-z0-9._-]+"), "_")
            .trim('_')
            .ifBlank { "video" }
            .take(60)
        val fileName = "${baseName}_${System.currentTimeMillis()}.mp4"

        val request = DownloadManager.Request(Uri.parse(url))
            .setTitle(safeTitle)
            .setDescription("Downloading with StreamCore")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(appContext, Environment.DIRECTORY_DOWNLOADS, fileName)
            .setAllowedOverMetered(true)
            .setAllowedOverRoaming(false)

        headers.forEach { (name, value) ->
            if (name.isNotBlank()) {
                request.addRequestHeader(name, value)
            }
        }
        if (!referer.isNullOrBlank()) {
            request.addRequestHeader("Referer", referer)
        }

        val id = downloadManager.enqueue(request)
        val ids = preferences.getStringSet(IDS_KEY, emptySet()).orEmpty() + id.toString()
        preferences.edit()
            .putString(titleKey(id), safeTitle)
            .putString(urlKey(id), url)
            .putStringSet(IDS_KEY, ids)
            .apply()
        refresh()
        return id
    }

    fun refresh() {
        val ids = preferences.getStringSet(IDS_KEY, emptySet()).orEmpty()
            .mapNotNull { it.toLongOrNull() }
            .toLongArray()

        if (ids.isEmpty()) {
            _downloads.value = emptyList()
            return
        }

        val items = mutableListOf<DownloadItem>()
        val cursor = downloadManager.query(DownloadManager.Query().setFilterById(*ids))
        cursor.use { result ->
            while (result.moveToNext()) {
                val id = result.getLong(result.getColumnIndexOrThrow(DownloadManager.COLUMN_ID))
                val statusCode = result.getInt(result.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                val downloaded = result.getLong(
                    result.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR),
                )
                val total = result.getLong(
                    result.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES),
                )
                val localUri = result.getString(
                    result.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI),
                )
                val reason = result.getInt(result.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))

                val status = when (statusCode) {
                    DownloadManager.STATUS_PENDING -> DownloadStatus.Queued
                    DownloadManager.STATUS_RUNNING -> DownloadStatus.Running
                    DownloadManager.STATUS_PAUSED -> DownloadStatus.Paused
                    DownloadManager.STATUS_SUCCESSFUL -> DownloadStatus.Successful
                    else -> DownloadStatus.Failed
                }
                val progress = when {
                    status == DownloadStatus.Successful -> 1f
                    total > 0L -> (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                    else -> 0f
                }

                items += DownloadItem(
                    id = id,
                    title = preferences.getString(titleKey(id), null) ?: "Video",
                    url = preferences.getString(urlKey(id), null).orEmpty(),
                    status = status,
                    progress = progress,
                    localUri = localUri,
                    error = if (status == DownloadStatus.Failed) {
                        "Download failed (reason $reason)"
                    } else {
                        null
                    },
                )
            }
        }
        _downloads.value = items.sortedByDescending { it.id }
    }

    fun remove(id: Long) {
        downloadManager.remove(id)
        val ids = preferences.getStringSet(IDS_KEY, emptySet()).orEmpty() - id.toString()
        preferences.edit()
            .remove(titleKey(id))
            .remove(urlKey(id))
            .putStringSet(IDS_KEY, ids)
            .apply()
        refresh()
    }

    private fun titleKey(id: Long): String = "title_$id"

    private fun urlKey(id: Long): String = "url_$id"

    companion object {
        private const val PREFERENCES_NAME = "streamcore_downloads"
        private const val IDS_KEY = "download_ids"
    }
}
