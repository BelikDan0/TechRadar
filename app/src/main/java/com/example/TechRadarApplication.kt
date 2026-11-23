package com.example

import android.app.Application
import com.example.data.local.AppDatabase
import com.example.data.media.MediaStorageManager
import com.example.data.notifications.NotificationHelper
import com.example.data.notifications.SmartRecommendationEngine
import com.example.data.notifications.WorkScheduler
import com.example.data.preferences.SettingsRepository
import com.example.data.presets.NichePresetManager
import com.example.data.remote.FullArticleLoader
import com.example.data.remote.GeminiApiClient
import com.example.data.remote.GroundingAgentService
import com.example.data.remote.RssWebFetcher
import com.example.data.remote.StaticFeedsClient
import com.example.data.remote.WebTopicSearcher
import com.example.data.remote.YouTubeSearcher
import com.example.data.repository.SyncRepository
import com.example.data.repository.TechRadarRepository

class AppContainer(val application: Application) {
    val database: AppDatabase = AppDatabase.getInstance(application)
    val settingsRepository: SettingsRepository = SettingsRepository(application)
    val geminiApiClient: GeminiApiClient = GeminiApiClient()
    val staticFeedsClient: StaticFeedsClient = StaticFeedsClient()
    val mediaStorageManager: MediaStorageManager = MediaStorageManager(application)
    val groundingAgentService: GroundingAgentService = GroundingAgentService(
        geminiApiClient = geminiApiClient
    )
    val rssWebFetcher: RssWebFetcher = RssWebFetcher()
    val youTubeSearcher: YouTubeSearcher = YouTubeSearcher()
    val smartRecommendationEngine: SmartRecommendationEngine = SmartRecommendationEngine(database.articleDao())
    val workScheduler: WorkScheduler = WorkScheduler(application)

    val nichePresetManager: NichePresetManager = NichePresetManager(
        database = database,
        categoryDao = database.categoryDao(),
        trackedTopicDao = database.trackedTopicDao(),
        sourceFeedDao = database.sourceFeedDao()
    )

    val webTopicSearcher: WebTopicSearcher = WebTopicSearcher(
        groundingAgentService = groundingAgentService,
        youTubeSearcher = youTubeSearcher
    )

    val fullArticleLoader: FullArticleLoader = FullArticleLoader(
        articleDao = database.articleDao(),
        settingsRepository = settingsRepository,
        mediaStorageManager = mediaStorageManager,
        groundingAgentService = groundingAgentService,
        youTubeSearcher = youTubeSearcher
    )

    val techRadarRepository: TechRadarRepository = TechRadarRepository(
        database = database,
        articleDao = database.articleDao(),
        topicDomainDao = database.topicDomainDao(),
        categoryDao = database.categoryDao(),
        syncBatchDao = database.syncBatchDao(),
        sourceFeedDao = database.sourceFeedDao(),
        trackedTopicDao = database.trackedTopicDao(),
        mediaStorageManager = mediaStorageManager
    )

    val syncRepository: SyncRepository = SyncRepository(
        articleDao = database.articleDao(),
        topicDomainDao = database.topicDomainDao(),
        categoryDao = database.categoryDao(),
        syncBatchDao = database.syncBatchDao(),
        sourceFeedDao = database.sourceFeedDao(),
        trackedTopicDao = database.trackedTopicDao(),
        settingsRepository = settingsRepository,
        geminiApiClient = geminiApiClient,
        staticFeedsClient = staticFeedsClient,
        groundingAgentService = groundingAgentService,
        rssWebFetcher = rssWebFetcher,
        youTubeSearcher = youTubeSearcher,
        mediaStorageManager = mediaStorageManager
    )
}

class TechRadarApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        NotificationHelper.ensureChannel(this)
        container = AppContainer(this)
    }
}
