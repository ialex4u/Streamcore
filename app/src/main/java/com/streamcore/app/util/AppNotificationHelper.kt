package com.streamcore.app.util

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.streamcore.app.MainActivity
import com.streamcore.app.R
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

object AppNotificationHelper {

    const val CHANNEL_UPDATES = "streamcore_updates"
    const val CHANNEL_RECOMMENDATIONS = "streamcore_new_releases"

    const val EXTRA_OPEN_UPDATE = "extra_open_update"
    const val EXTRA_SUBJECT_ID = "extra_subject_id"
    const val EXTRA_SUBJECT_NAME = "extra_subject_name"
    const val EXTRA_SUBJECT_POSTER = "extra_subject_poster"
    const val EXTRA_SUBJECT_IS_TV = "extra_subject_is_tv"
    const val EXTRA_SUBJECT_PROVIDER = "extra_subject_provider"

    private const val WELCOME_NOTIFICATION_ID = 9100
    private const val UPDATE_NOTIFICATION_ID = 9101
    private const val RECOMMENDATION_NOTIFICATION_ID = 9102
    private val STREAMCORE_GOLD = 0xFFE5B94C.toInt()

    private val imageClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val updateChannel = NotificationChannel(
            CHANNEL_UPDATES,
            "StreamCore App Updates",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Notifications when a new StreamCore version is available"
            enableLights(true)
            enableVibration(true)
        }

        val recChannel = NotificationChannel(
            CHANNEL_RECOMMENDATIONS,
            "StreamCore New Releases",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "StreamCore alerts for new and trending movies and series"
            enableLights(true)
            enableVibration(true)
        }

        manager.createNotificationChannel(updateChannel)
        manager.createNotificationChannel(recChannel)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun streamCoreLogoBitmap(context: Context): Bitmap? {
        return try {
            val drawable = ContextCompat.getDrawable(context, R.drawable.ic_streamcore_logo) ?: return null
            val size = 192
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            drawable.setBounds(0, 0, size, size)
            drawable.draw(canvas)
            bitmap
        } catch (_: Exception) {
            null
        }
    }

    fun showWelcomeNotification(context: Context) {
        if (!hasNotificationPermission(context)) return
        ensureChannels(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            WELCOME_NOTIFICATION_ID,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_RECOMMENDATIONS)
            .setSmallIcon(R.drawable.ic_notification_sc)
            .setColor(STREAMCORE_GOLD)
            .setContentTitle("Welcome to StreamCore!")
            .setContentText("Stream movies, anime, series & live TV for free — tap to start watching.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
        streamCoreLogoBitmap(context)?.let { builder.setLargeIcon(it) }

        NotificationManagerCompat.from(context).notify(WELCOME_NOTIFICATION_ID, builder.build())
    }

    fun showAppUpdateNotification(
        context: Context,
        versionName: String,
        changelog: String
    ) {
        if (!hasNotificationPermission(context)) return
        ensureChannels(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_UPDATE, true)
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            UPDATE_NOTIFICATION_ID,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val summary = changelog
            .lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }
            ?: "Tap to open the latest StreamCore release."

        val builder = NotificationCompat.Builder(context, CHANNEL_UPDATES)
            .setSmallIcon(R.drawable.ic_notification_sc)
            .setColor(STREAMCORE_GOLD)
            .setContentTitle("StreamCore v$versionName Update Available")
            .setContentText(summary)
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(changelog.ifBlank { summary })
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
        streamCoreLogoBitmap(context)?.let { builder.setLargeIcon(it) }

        NotificationManagerCompat.from(context).notify(UPDATE_NOTIFICATION_ID, builder.build())
    }

    fun showNewReleaseNotification(
        context: Context,
        subjectId: String,
        title: String,
        subtitle: String,
        posterUrl: String,
        isTvShow: Boolean,
        provider: String
    ) {
        if (!hasNotificationPermission(context)) return
        ensureChannels(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_SUBJECT_ID, subjectId)
            putExtra(EXTRA_SUBJECT_NAME, title)
            putExtra(EXTRA_SUBJECT_POSTER, posterUrl)
            putExtra(EXTRA_SUBJECT_IS_TV, isTvShow)
            putExtra(EXTRA_SUBJECT_PROVIDER, provider)
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            RECOMMENDATION_NOTIFICATION_ID,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val posterBitmap = fetchPosterBitmap(posterUrl)
        val largeBitmap = posterBitmap ?: streamCoreLogoBitmap(context)
        val typeLabel = if (isTvShow) "Series / Anime" else "Movie"

        val builder = NotificationCompat.Builder(context, CHANNEL_RECOMMENDATIONS)
            .setSmallIcon(R.drawable.ic_notification_sc)
            .setColor(STREAMCORE_GOLD)
            .setContentTitle("StreamCore New Release: $title")
            .setContentText(subtitle.ifBlank { "New $typeLabel matching your taste — tap to watch" })
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        if (largeBitmap != null) {
            builder.setLargeIcon(largeBitmap)
        }

        if (posterBitmap != null) {
            builder.setStyle(
                NotificationCompat.BigPictureStyle()
                    .bigPicture(posterBitmap)
                    .bigLargeIcon(null as Bitmap?)
                    .setSummaryText(subtitle.ifBlank { "Available now on StreamCore • Tap to watch" })
            )
        } else {
            builder.setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(subtitle.ifBlank { "New $typeLabel matching your taste is now available to stream on StreamCore." })
            )
        }

        NotificationManagerCompat.from(context).notify(RECOMMENDATION_NOTIFICATION_ID, builder.build())
    }

    private fun fetchPosterBitmap(url: String): Bitmap? {
        if (url.isBlank()) return null
        return try {
            val req = Request.Builder().url(url).build()
            imageClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.byteStream()?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
            }
        } catch (_: Exception) {
            null
        }
    }
}
