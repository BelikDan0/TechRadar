package com.example.data.notifications

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.TechRadarApplication
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

class SmartRecommendationWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? TechRadarApplication ?: return Result.success()
        val container = app.container
        val settings = container.settingsRepository.settingsFlow.first()

        if (!settings.notificationsEnabled) return Result.success()
        if (!NotificationHelper.hasNotificationPermission(applicationContext)) return Result.success()

        val pick = container.smartRecommendationEngine.pickTopRecommendation() ?: return Result.success()
        val shown = NotificationHelper.showArticleRecommendation(
            context = applicationContext,
            article = pick.article,
            reasonSubtitle = pick.reason
        )
        if (shown) {
            container.database.articleDao().markNotified(
                articleId = pick.article.id,
                notifiedAt = System.currentTimeMillis()
            )
        }
        return Result.success()
    }
}

class AutoSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? TechRadarApplication ?: return Result.success()
        val container = app.container
        val settings = container.settingsRepository.settingsFlow.first()

        if (!settings.autoSyncWifiEnabled || settings.apiKey.isBlank()) {
            return Result.success()
        }

        return runCatching {
            container.syncRepository.runSync(
                selectedRootCategoryIds = emptySet(),
                customTopicQuery = null,
                maxArticlesCount = 5
            )
            Result.success()
        }.getOrElse {
            Result.retry()
        }
    }
}

class WorkScheduler(private val context: Context) {
    companion object {
        private const val WORK_SMART_NOTIFICATIONS = "techradar_smart_notifications_periodic"
        private const val WORK_AUTO_SYNC_WIFI = "techradar_auto_sync_wifi_periodic"
    }

    fun updateSmartNotificationSchedule(enabled: Boolean, intervalDays: Int) {
        val workManager = WorkManager.getInstance(context)
        if (!enabled) {
            workManager.cancelUniqueWork(WORK_SMART_NOTIFICATIONS)
            return
        }

        val clampedDays = intervalDays.coerceIn(1, 3).toLong()
        val request = PeriodicWorkRequestBuilder<SmartRecommendationWorker>(
            repeatInterval = clampedDays,
            repeatIntervalTimeUnit = TimeUnit.DAYS
        )
            .setInitialDelay(clampedDays, TimeUnit.DAYS)
            .build()

        workManager.enqueueUniquePeriodicWork(
            WORK_SMART_NOTIFICATIONS,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    fun updateAutoSyncWifiSchedule(enabled: Boolean, intervalDays: Int) {
        val workManager = WorkManager.getInstance(context)
        if (!enabled) {
            workManager.cancelUniqueWork(WORK_AUTO_SYNC_WIFI)
            return
        }

        val clampedDays = intervalDays.coerceIn(2, 5).toLong()
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.UNMETERED)
            .setRequiresBatteryNotLow(true)
            .build()

        val request = PeriodicWorkRequestBuilder<AutoSyncWorker>(
            repeatInterval = clampedDays,
            repeatIntervalTimeUnit = TimeUnit.DAYS
        )
            .setConstraints(constraints)
            .setInitialDelay(clampedDays, TimeUnit.DAYS)
            .build()

        workManager.enqueueUniquePeriodicWork(
            WORK_AUTO_SYNC_WIFI,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }
}
