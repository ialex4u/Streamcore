package com.streamcore.app.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.streamcore.app.StreamCoreApp
import com.streamcore.app.engine.StreamLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Returns true when a stream is a direct file that can be saved and played offline.
 */
fun StreamLink.isDirectDownloadable(): Boolean {
    if (url.isBlank() || isM3u8 || isDash) return false
    val clean = url.substringBefore('#').substringBefore('?').lowercase(Locale.ROOT)
    if (clean.contains(".m3u8") || clean.contains(".mpd")) return false
    return clean.contains(".mp4") || clean.contains(".m4v") || clean.contains(".webm")
}

/**
 * Keeps an MP4 download alive in the foreground while Android's DownloadManager
 * transfers the file. The service stops itself when no download is active.
 */
class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("StreamCore download")
            .setContentText("Saving your video for offline viewing")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()

        val foregroundType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, foregroundType)

        val tracker = (application as StreamCoreApp).downloadTracker
        tracker.refresh()

        scope.launch {
            while (isActive) {
                tracker.refresh()
                val hasActiveDownload = tracker.downloads.value.any { item ->
                    item.status == DownloadStatus.Queued ||
                        item.status == DownloadStatus.Running ||
                        item.status == DownloadStatus.Paused
                }
                if (!hasActiveDownload) break
                delay(1_000L)
            }
            ServiceCompat.stopForeground(this@DownloadService, STOP_FOREGROUND_REMOVE)
            stopSelf()
        }

        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Downloads",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Offline video downloads"
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        private const val CHANNEL_ID = "streamcore_downloads"
        private const val NOTIFICATION_ID = 4201

        fun enqueue(
            context: Context,
            url: String,
            title: String,
            headers: Map<String, String> = emptyMap(),
            referer: String? = null,
        ): Long {
            val app = context.applicationContext as StreamCoreApp
            val id = app.downloadTracker.enqueue(url, title, headers, referer)
            val intent = Intent(context, DownloadService::class.java)
            ContextCompat.startForegroundService(context, intent)
            return id
        }
    }
}
