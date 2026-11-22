package com.example.data.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.entity.ArticleEntity

object NotificationHelper {
    const val CHANNEL_ID_SMART_DIGEST = "techradar_smart_digest"
    const val EXTRA_OPEN_ARTICLE_ID = "extra_open_article_id"

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        val existing = manager.getNotificationChannel(CHANNEL_ID_SMART_DIGEST)
        if (existing != null) return

        val channel = NotificationChannel(
            CHANNEL_ID_SMART_DIGEST,
            "Умные рекомендации TechRadar",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Локальный подбор самого важного непрочитанного материала по вашим интересам"
        }
        manager.createNotificationChannel(channel)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun showArticleRecommendation(
        context: Context,
        article: ArticleEntity,
        reasonSubtitle: String? = null
    ): Boolean {
        if (!hasNotificationPermission(context)) return false
        ensureChannel(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_ARTICLE_ID, article.id)
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            article.id.toInt(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val prefix = if (article.contentType.equals("VIDEO", ignoreCase = true)) "Видео" else "Рекомендация"
        val expandedText = buildString {
            append(article.summaryShort.trim())
            if (!reasonSubtitle.isNullOrBlank()) {
                append("\n\n")
                append(reasonSubtitle)
            }
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID_SMART_DIGEST)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("$prefix: ${article.title}")
            .setContentText(article.summaryShort)
            .setSubText(article.channelName?.takeIf { it.isNotBlank() } ?: article.sourceName)
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(expandedText)
                    .setBigContentTitle(article.title)
            )
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        return runCatching {
            NotificationManagerCompat.from(context).notify(
                (article.id % Int.MAX_VALUE).toInt().coerceAtLeast(1001),
                notification
            )
            true
        }.getOrDefault(false)
    }
}
