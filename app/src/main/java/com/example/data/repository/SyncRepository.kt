package com.example.data.repository

import com.example.data.local.DatabaseSeedData
import com.example.data.local.dao.ArticleDao
import com.example.data.local.dao.CategoryDao
import com.example.data.local.dao.SourceFeedDao
import com.example.data.local.dao.SyncBatchDao
import com.example.data.local.dao.TopicDomainDao
import com.example.data.local.dao.TrackedTopicDao
import com.example.data.local.entity.ArticleEntity
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.SyncBatchEntity
import com.example.data.local.entity.TrackedTopicEntity
import com.example.data.media.CoverDownloadRequest
import com.example.data.media.MediaStorageManager
import com.example.data.preferences.SettingsRepository
import com.example.data.preferences.SyncMode
import com.example.data.remote.AgentActionDto
import com.example.data.remote.GeminiApiClient
import com.example.data.remote.GeminiConnectionConfig
import com.example.data.remote.GroundingAgentService
import com.example.data.remote.GroundingUnavailableException
import com.example.data.remote.InvalidApiKeyException
import com.example.data.remote.RawRssItem
import com.example.data.remote.RssWebFetcher
import com.example.data.remote.SearchFreshnessFilter
import com.example.data.remote.SearchLanguageFilter
import com.example.data.remote.StaticFeedItem
import com.example.data.remote.StaticFeedsClient
import com.example.data.remote.YouTubeSearcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

enum class SyncStep(val label: String) {
    IDLE("Ожидание"),
    COLLECTING_SOURCES("Сбор источников"),
    AI_PROCESSING("Обработка ИИ"),
    SAVING_MEDIA("Сохранение картинок"),
    COMPLETED("Готово"),
    FAILED("Ошибка")
}

data class SyncProgressState(
    val isRunning: Boolean = false,
    val step: SyncStep = SyncStep.IDLE,
    val message: String = "",
    val addedCount: Int = 0,
    val modeUsed: String? = null,
    val errorMessage: String? = null
)

class SyncRepository(
    private val articleDao: ArticleDao,
    private val topicDomainDao: TopicDomainDao,
    private val categoryDao: CategoryDao,
    private val syncBatchDao: SyncBatchDao,
    private val sourceFeedDao: SourceFeedDao,
    private val trackedTopicDao: TrackedTopicDao,
    private val settingsRepository: SettingsRepository,
    private val geminiApiClient: GeminiApiClient,
    private val staticFeedsClient: StaticFeedsClient,
    private val groundingAgentService: GroundingAgentService,
    private val rssWebFetcher: RssWebFetcher,
    private val youTubeSearcher: YouTubeSearcher,
    private val mediaStorageManager: MediaStorageManager
) {
    private val json = Json { encodeDefaults = true }

    private val _syncState = MutableStateFlow(SyncProgressState())
    val syncState: StateFlow<SyncProgressState> = _syncState.asStateFlow()

    fun dismissSyncBanner() {
        if (!_syncState.value.isRunning) {
            _syncState.value = SyncProgressState()
        }
    }

    /**
     * Fetches pre-assembled shared feeds directly from Netlify/GitHub Pages static JSON endpoints
     * (`<sharedFeedsBaseUrl><domainId>.json`) in parallel (or falls back to GAS `action=feed`),
     * saving new items straight into Room without RSS hangs and spending 0 Gemini tokens.
     */
    suspend fun syncSharedFeedOnly(
        selectedRootCategoryIds: Set<String> = emptySet(),
        maxArticlesCount: Int = 20,
        selectedDomainIds: Set<String> = emptySet()
    ): Unit = withContext(Dispatchers.IO) {
        if (_syncState.value.isRunning) return@withContext

        val limit = maxArticlesCount.coerceIn(1, 40)
        val settings = settingsRepository.getSettingsWithDeviceId()
        val connectionConfig = settings.toConnectionConfig()

        if (settings.isSharedServerFeedReady) {
            runStaticServerFeedsSync(
                baseUrl = settings.sharedFeedsBaseUrl,
                selectedDomainIds = selectedDomainIds,
                limit = limit
            )
            return@withContext
        }

        if (!connectionConfig.useGasProxy) {
            _syncState.value = SyncProgressState(
                isRunning = false,
                step = SyncStep.FAILED,
                errorMessage = "Включите общую ленту с сервера или GAS-шлюз в Настройках."
            )
            return@withContext
        }

        val allCategories = categoryDao.getAllCategoriesSync()
        val chosenRoots = if (selectedRootCategoryIds.isEmpty()) {
            allCategories.filter { it.parentId == null && it.isEnabled }.map { it.id }.toSet()
        } else {
            selectedRootCategoryIds
        }
        val activeCategories = allCategories.filter { cat ->
            cat.id in chosenRoots || cat.parentId in chosenRoots
        }.ifEmpty { allCategories }
        val trackedTopics = trackedTopicDao.getEnabledTopicsSync()
        val topicsForFeed = buildFeedTopicsList(activeCategories, trackedTopics)
        val allExistingUrls = articleDao.getAllSourceUrls().toMutableSet()
        val now = System.currentTimeMillis()

        val batchId = syncBatchDao.insert(
            SyncBatchEntity(
                createdAt = now,
                modelUsed = "GAS Shared Feed",
                modeUsed = "GAS_SHARED_FEED",
                status = "RUNNING",
                articlesCount = 0,
                mediaBytesSize = 0L
            )
        )

        try {
            _syncState.value = SyncProgressState(
                isRunning = true,
                step = SyncStep.COLLECTING_SOURCES,
                message = "Загрузка общей ленты с GAS-шлюза (0 токенов)…",
                modeUsed = "GAS_SHARED_FEED"
            )

            val sharedResult = geminiApiClient.fetchSharedFeed(
                config = connectionConfig,
                topics = topicsForFeed
            ).getOrThrow()

            val freshActions = sharedResult.articles
                .filter { action ->
                    val url = action.sourceUrl.trim()
                    (url.startsWith("http://") || url.startsWith("https://")) && url !in allExistingUrls
                }
                .take(limit)

            if (freshActions.isEmpty()) {
                syncBatchDao.update(
                    SyncBatchEntity(
                        id = batchId,
                        createdAt = now,
                        modelUsed = "GAS Shared Feed",
                        modeUsed = "GAS_SHARED_FEED",
                        status = "SUCCESS",
                        articlesCount = 0,
                        mediaBytesSize = 0L
                    )
                )
                _syncState.value = SyncProgressState(
                    isRunning = false,
                    step = SyncStep.COMPLETED,
                    message = if (sharedResult.totalFromServer == 0) {
                        "На шлюзе пока нет готовых статей в общей ленте"
                    } else {
                        "Все статьи из общей ленты (${sharedResult.totalFromServer}) уже есть в базе"
                    },
                    addedCount = 0,
                    modeUsed = "GAS_SHARED_FEED"
                )
                return@withContext
            }

            val (savedCount, totalMediaBytes) = persistActionsToRoom(
                batchId = batchId,
                actions = freshActions,
                limit = limit,
                allCategories = allCategories,
                activeCategories = activeCategories,
                allExistingUrls = allExistingUrls,
                allowAiSubcategories = false,
                modeUsed = "GAS_SHARED_FEED",
                allowOgFallback = false
            )

            syncBatchDao.update(
                SyncBatchEntity(
                    id = batchId,
                    createdAt = now,
                    modelUsed = "GAS Shared Feed",
                    modeUsed = "GAS_SHARED_FEED",
                    status = "SUCCESS",
                    articlesCount = savedCount,
                    mediaBytesSize = totalMediaBytes
                )
            )

            _syncState.value = SyncProgressState(
                isRunning = false,
                step = SyncStep.COMPLETED,
                message = "Готово (+$savedCount) · Общая лента GAS (0 токенов)",
                addedCount = savedCount,
                modeUsed = "GAS_SHARED_FEED"
            )
        } catch (e: Exception) {
            val readableError = e.message?.takeIf { it.isNotBlank() }
                ?: "Не удалось загрузить общую ленту с GAS-шлюза"
            syncBatchDao.update(
                SyncBatchEntity(
                    id = batchId,
                    createdAt = now,
                    modelUsed = "GAS Shared Feed",
                    modeUsed = "GAS_SHARED_FEED",
                    status = "FAILED",
                    articlesCount = 0,
                    mediaBytesSize = 0L,
                    errorMessage = readableError
                )
            )
            _syncState.value = SyncProgressState(
                isRunning = false,
                step = SyncStep.FAILED,
                errorMessage = readableError,
                modeUsed = "GAS_SHARED_FEED"
            )
        }
    }

    private suspend fun runStaticServerFeedsSync(
        baseUrl: String,
        selectedDomainIds: Set<String>,
        limit: Int
    ): Boolean {
        val allDomains = topicDomainDao.getAllDomainsSync()
        val targetDomains = if (selectedDomainIds.isNotEmpty()) {
            allDomains.filter { it.id in selectedDomainIds }
        } else {
            allDomains.filter { it.isSelected }
        }.ifEmpty { allDomains.take(1) }

        val targetDomainIds = targetDomains.map { it.id }.ifEmpty { listOf(DatabaseSeedData.DOMAIN_IT) }
        val allCategories = categoryDao.getAllCategoriesSync()
        val allExistingUrls = articleDao.getAllSourceUrls().toMutableSet()
        val now = System.currentTimeMillis()

        val batchId = syncBatchDao.insert(
            SyncBatchEntity(
                createdAt = now,
                modelUsed = "Server JSON Feed",
                modeUsed = "SERVER_STATIC_FEED",
                status = "RUNNING",
                articlesCount = 0,
                mediaBytesSize = 0L
            )
        )

        _syncState.value = SyncProgressState(
            isRunning = true,
            step = SyncStep.COLLECTING_SOURCES,
            message = "Мгновенная загрузка лент (${targetDomainIds.size} тем, без VPN)…",
            modeUsed = "SERVER_STATIC_FEED"
        )

        val fetchResult = staticFeedsClient.fetchFeedsForDomains(
            baseUrl = baseUrl,
            domainIds = targetDomainIds
        )

        if (fetchResult.succeededDomains.isEmpty()) {
            val errMsg = "Не удалось получить ленты с сервера ($baseUrl)"
            syncBatchDao.update(
                SyncBatchEntity(
                    id = batchId,
                    createdAt = now,
                    modelUsed = "Server JSON Feed",
                    modeUsed = "SERVER_STATIC_FEED",
                    status = "FAILED",
                    articlesCount = 0,
                    mediaBytesSize = 0L,
                    errorMessage = errMsg
                )
            )
            _syncState.value = SyncProgressState(
                isRunning = false,
                step = SyncStep.FAILED,
                errorMessage = errMsg,
                modeUsed = "SERVER_STATIC_FEED"
            )
            return false
        }

        val freshItems = fetchResult.items
            .filter { item ->
                val url = item.action.sourceUrl.trim()
                (url.startsWith("http://") || url.startsWith("https://")) && url !in allExistingUrls
            }
            .take(limit)

        if (freshItems.isEmpty()) {
            syncBatchDao.update(
                SyncBatchEntity(
                    id = batchId,
                    createdAt = now,
                    modelUsed = "Server JSON Feed",
                    modeUsed = "SERVER_STATIC_FEED",
                    status = "SUCCESS",
                    articlesCount = 0,
                    mediaBytesSize = 0L
                )
            )
            _syncState.value = SyncProgressState(
                isRunning = false,
                step = SyncStep.COMPLETED,
                message = if (fetchResult.totalFetchedFromServer == 0) {
                    "На сервере пока нет публикаций по выбранным темам"
                } else {
                    "Все свежие статьи с сервера (${fetchResult.totalFetchedFromServer}) уже в базе"
                },
                addedCount = 0,
                modeUsed = "SERVER_STATIC_FEED"
            )
            return true
        }

        val (savedCount, totalMediaBytes) = persistStaticFeedItemsToRoom(
            batchId = batchId,
            items = freshItems,
            allCategories = allCategories,
            allExistingUrls = allExistingUrls,
            modeUsed = "SERVER_STATIC_FEED"
        )

        syncBatchDao.update(
            SyncBatchEntity(
                id = batchId,
                createdAt = now,
                modelUsed = "Server JSON Feed",
                modeUsed = "SERVER_STATIC_FEED",
                status = "SUCCESS",
                articlesCount = savedCount,
                mediaBytesSize = totalMediaBytes
            )
        )

        _syncState.value = SyncProgressState(
            isRunning = false,
            step = SyncStep.COMPLETED,
            message = "Готово (+$savedCount) · Быстрая лента сервера (0 токенов)",
            addedCount = savedCount,
            modeUsed = "SERVER_STATIC_FEED"
        )
        return true
    }

    suspend fun runSync(
        selectedRootCategoryIds: Set<String> = emptySet(),
        customTopicQuery: String? = null,
        maxArticlesCount: Int = 10,
        selectedDomainIds: Set<String> = emptySet()
    ): Unit = withContext(Dispatchers.IO) {
        if (_syncState.value.isRunning) return@withContext

        val settings = settingsRepository.getSettingsWithDeviceId()

        // Fast path: when no manual topic query is provided and shared server feed is enabled,
        // download <sharedFeedsBaseUrl><domainId>.json in parallel — 0 tokens, no RSS hangs, no VPN!
        if (customTopicQuery.isNullOrBlank() && settings.isSharedServerFeedReady) {
            val serverLimit = maxArticlesCount.coerceIn(5, 40)
            val serverHandled = runStaticServerFeedsSync(
                baseUrl = settings.sharedFeedsBaseUrl,
                selectedDomainIds = selectedDomainIds,
                limit = serverLimit
            )
            if (serverHandled || !settings.isAiReady) {
                return@withContext
            }
        }

        val limit = maxArticlesCount.coerceIn(1, 20)
        val connectionConfig = settings.toConnectionConfig()

        if (!connectionConfig.useGasProxy && connectionConfig.normalizedApiKey.isEmpty()) {
            _syncState.value = SyncProgressState(
                isRunning = false,
                step = SyncStep.FAILED,
                errorMessage = "Gemini API Key не задан. Перейдите в «Настройки», включите общую ленту сервера, GAS-шлюз или сохраните ключ."
            )
            return@withContext
        }

        val allCategories = categoryDao.getAllCategoriesSync()
        val activeDomains = if (selectedDomainIds.isNotEmpty()) {
            topicDomainDao.getAllDomainsSync().filter { it.id in selectedDomainIds }
        } else {
            topicDomainDao.getSelectedDomainsSync()
        }
        val activeDomainIds = activeDomains.map { it.id }.toSet()

        val activeCategories = when {
            selectedRootCategoryIds.isNotEmpty() -> allCategories.filter { cat ->
                cat.id in selectedRootCategoryIds || cat.parentId in selectedRootCategoryIds
            }
            activeDomainIds.isNotEmpty() -> allCategories.filter { cat ->
                cat.domainId in activeDomainIds && cat.isEnabled
            }
            else -> allCategories.filter { it.isEnabled }
        }.ifEmpty { allCategories }

        val recentUrls = articleDao.getRecentSourceUrls(30)
        val allExistingUrls = articleDao.getAllSourceUrls().toMutableSet()
        val trackedTopics = trackedTopicDao.getEnabledTopicsSync()
        val now = System.currentTimeMillis()

        val initialMode = when (settings.syncMode) {
            SyncMode.RSS_HYBRID -> "RSS_HYBRID"
            else -> "GROUNDING_SEARCH"
        }

        val batchId = syncBatchDao.insert(
            SyncBatchEntity(
                createdAt = now,
                modelUsed = settings.selectedModelId,
                modeUsed = initialMode,
                status = "RUNNING",
                articlesCount = 0,
                mediaBytesSize = 0L
            )
        )

        var resolvedMode = initialMode
        var actions: List<AgentActionDto> = emptyList()

        try {
            // Step 0: When GAS_PROXY is enabled and no manual focus query is set, check shared GAS feed first (0 tokens)
            if (connectionConfig.useGasProxy && customTopicQuery.isNullOrBlank()) {
                _syncState.value = SyncProgressState(
                    isRunning = true,
                    step = SyncStep.COLLECTING_SOURCES,
                    message = "Проверка общей ленты на GAS-шлюзе (0 токенов)…",
                    modeUsed = "GAS_SHARED_FEED"
                )
                val topicsForFeed = buildFeedTopicsList(activeCategories, trackedTopics)
                val sharedFeedActions = geminiApiClient.fetchSharedFeed(
                    config = connectionConfig,
                    topics = topicsForFeed
                ).getOrNull()?.articles.orEmpty()
                    .filter { action ->
                        val url = action.sourceUrl.trim()
                        (url.startsWith("http://") || url.startsWith("https://")) && url !in allExistingUrls
                    }
                    .take(limit)

                if (sharedFeedActions.isNotEmpty()) {
                    resolvedMode = "GAS_SHARED_FEED"
                    actions = sharedFeedActions
                }
            }

            if (actions.isEmpty()) {
                when (settings.syncMode) {
                    SyncMode.GROUNDING_ONLY -> {
                        _syncState.value = SyncProgressState(
                            isRunning = true,
                            step = SyncStep.AI_PROCESSING,
                            message = "Поиск до $limit материалов через Google Search Grounding…"
                        )
                        actions = groundingAgentService.fetchViaGrounding(
                            connectionConfig = connectionConfig,
                            modelId = settings.selectedModelId,
                            activeCategories = activeCategories,
                            recentUrls = recentUrls,
                            customTopicQuery = customTopicQuery,
                            allowAiSubcategories = settings.allowAiSubcategories,
                            maxArticlesCount = limit,
                            trackedTopics = trackedTopics
                        ).getOrThrow()
                        resolvedMode = "GROUNDING_SEARCH"
                    }

                    SyncMode.AUTO -> {
                        _syncState.value = SyncProgressState(
                            isRunning = true,
                            step = SyncStep.AI_PROCESSING,
                            message = "Поиск через Grounding (до $limit шт., авто-фолбэк на RSS)…"
                        )
                        val groundingResult = groundingAgentService.fetchViaGrounding(
                            connectionConfig = connectionConfig,
                            modelId = settings.selectedModelId,
                            activeCategories = activeCategories,
                            recentUrls = recentUrls,
                            customTopicQuery = customTopicQuery,
                            allowAiSubcategories = settings.allowAiSubcategories,
                            maxArticlesCount = limit,
                            trackedTopics = trackedTopics
                        )

                        if (groundingResult.isSuccess) {
                            actions = groundingResult.getOrThrow()
                            resolvedMode = "GROUNDING_SEARCH"
                            // If no custom query and grounding returned 0 items, try RSS fallback
                            if (actions.isEmpty() && customTopicQuery.isNullOrBlank()) {
                                resolvedMode = "RSS_HYBRID"
                                actions = runRssHybridPipeline(
                                    connectionConfig = connectionConfig,
                                    modelId = settings.selectedModelId,
                                    activeCategories = activeCategories,
                                    existingUrls = allExistingUrls,
                                    recentUrls = recentUrls,
                                    customTopicQuery = customTopicQuery,
                                    allowAiSubcategories = settings.allowAiSubcategories,
                                    maxArticlesCount = limit,
                                    trackedTopics = trackedTopics,
                                    isFallback = true
                                )
                            }
                        } else {
                            val err = groundingResult.exceptionOrNull()
                            if (err is InvalidApiKeyException) throw err
                            resolvedMode = "RSS_HYBRID"
                            actions = runRssHybridPipeline(
                                connectionConfig = connectionConfig,
                                modelId = settings.selectedModelId,
                                activeCategories = activeCategories,
                                existingUrls = allExistingUrls,
                                recentUrls = recentUrls,
                                customTopicQuery = customTopicQuery,
                                allowAiSubcategories = settings.allowAiSubcategories,
                                maxArticlesCount = limit,
                                trackedTopics = trackedTopics,
                                isFallback = err is GroundingUnavailableException || err != null
                            )
                        }
                    }

                    SyncMode.RSS_HYBRID -> {
                        resolvedMode = "RSS_HYBRID"
                        actions = runRssHybridPipeline(
                            connectionConfig = connectionConfig,
                            modelId = settings.selectedModelId,
                            activeCategories = activeCategories,
                            existingUrls = allExistingUrls,
                            recentUrls = recentUrls,
                            customTopicQuery = customTopicQuery,
                            allowAiSubcategories = settings.allowAiSubcategories,
                            maxArticlesCount = limit,
                            trackedTopics = trackedTopics,
                            isFallback = false
                        )
                    }
                }
            }

            // Hard cap strictly to maxArticlesCount
            val cappedActions = actions.take(limit)

            if (cappedActions.isEmpty()) {
                syncBatchDao.update(
                    SyncBatchEntity(
                        id = batchId,
                        createdAt = now,
                        modelUsed = settings.selectedModelId,
                        modeUsed = resolvedMode,
                        status = "SUCCESS",
                        articlesCount = 0,
                        mediaBytesSize = 0L
                    )
                )
                val emptyMsg = if (!customTopicQuery.isNullOrBlank()) {
                    "По запросу «${customTopicQuery.trim()}» ничего подходящего не найдено"
                } else {
                    "Новых уникальных материалов не найдено (всё уже в базе)"
                }
                _syncState.value = SyncProgressState(
                    isRunning = false,
                    step = SyncStep.COMPLETED,
                    message = emptyMsg,
                    addedCount = 0,
                    modeUsed = resolvedMode
                )
                return@withContext
            }

            val (savedCount, totalMediaBytes) = persistActionsToRoom(
                batchId = batchId,
                actions = cappedActions,
                limit = limit,
                allCategories = allCategories,
                activeCategories = activeCategories,
                allExistingUrls = allExistingUrls,
                allowAiSubcategories = settings.allowAiSubcategories,
                modeUsed = resolvedMode,
                allowOgFallback = resolvedMode != "GAS_SHARED_FEED"
            )

            syncBatchDao.update(
                SyncBatchEntity(
                    id = batchId,
                    createdAt = now,
                    modelUsed = if (resolvedMode == "GAS_SHARED_FEED") "GAS Shared Feed" else settings.selectedModelId,
                    modeUsed = resolvedMode,
                    status = "SUCCESS",
                    articlesCount = savedCount,
                    mediaBytesSize = totalMediaBytes
                )
            )

            val modeLabel = when (resolvedMode) {
                "GAS_SHARED_FEED" -> "Общая лента GAS (0 токенов)"
                "GROUNDING_SEARCH" -> "Google Search"
                else -> "RSS + ИИ"
            }
            _syncState.value = SyncProgressState(
                isRunning = false,
                step = SyncStep.COMPLETED,
                message = "Готово (+$savedCount) · $modeLabel",
                addedCount = savedCount,
                modeUsed = resolvedMode
            )
        } catch (e: Exception) {
            val readableError = e.message?.takeIf { it.isNotBlank() }
                ?: "Не удалось выполнить синхронизацию"
            syncBatchDao.update(
                SyncBatchEntity(
                    id = batchId,
                    createdAt = now,
                    modelUsed = settings.selectedModelId,
                    modeUsed = resolvedMode,
                    status = "FAILED",
                    articlesCount = 0,
                    mediaBytesSize = 0L,
                    errorMessage = readableError
                )
            )
            _syncState.value = SyncProgressState(
                isRunning = false,
                step = SyncStep.FAILED,
                errorMessage = readableError,
                modeUsed = resolvedMode
            )
        }
    }

    /**
     * Saves a single article discovered via the live free WebTopicSearcher into Room
     * (returning existing article ID if already stored).
     */
    suspend fun saveWebSearchItem(action: AgentActionDto): Long = withContext(Dispatchers.IO) {
        val cleanUrl = action.sourceUrl.trim()
        val existing = articleDao.getArticleByUrl(cleanUrl)
        if (existing != null) return@withContext existing.id

        val settings = settingsRepository.settingsFlow.first()
        val allCategories = categoryDao.getAllCategoriesSync()
        val categoryMap = allCategories.associateBy { it.id }.toMutableMap()
        val fallbackCategoryId = categoryMap["dev_articles"]?.id
            ?: allCategories.firstOrNull()?.id
            ?: "tech_news"
        val targetCategoryId = if (action.categoryId.trim() in categoryMap) {
            action.categoryId.trim()
        } else {
            fallbackCategoryId
        }

        val now = System.currentTimeMillis()
        val batchId = syncBatchDao.insert(
            SyncBatchEntity(
                createdAt = now,
                modelUsed = settings.selectedModelId,
                modeUsed = "WEB_SEARCH",
                status = "SUCCESS",
                articlesCount = 1,
                mediaBytesSize = 0L
            )
        )

        val savedMedia = mediaStorageManager.downloadAndSaveArticleCover(
            batchId = batchId,
            sourceUrl = cleanUrl,
            preferredImageUrl = action.imageUrl
        )
        if (savedMedia != null) {
            syncBatchDao.update(
                SyncBatchEntity(
                    id = batchId,
                    createdAt = now,
                    modelUsed = settings.selectedModelId,
                    modeUsed = "WEB_SEARCH",
                    status = "SUCCESS",
                    articlesCount = 1,
                    mediaBytesSize = savedMedia.bytesSize
                )
            )
        }

        val entity = buildArticleEntity(
            batchId = batchId,
            categoryId = targetCategoryId,
            action = action,
            cleanUrl = cleanUrl,
            localImagePath = savedMedia?.localPath,
            remoteImageUrl = savedMedia?.resolvedRemoteUrl
                ?: action.imageUrl?.takeIf { it.startsWith("http") }
        )

        val inserted = articleDao.insert(entity)
        if (inserted > 0L) inserted else (articleDao.getArticleByUrl(cleanUrl)?.id ?: -1L)
    }

    /**
     * Generates a comprehensive offline Russian study guide with code examples and common pitfalls
     * in 1 Gemini request, immediately saving it into Room (`contentType = GUIDE`, `isFullLoaded = true`).
     */
    suspend fun generateAndSaveAiStudyGuide(topicQuery: String): Result<Long> = withContext(Dispatchers.IO) {
        val cleanTopic = topicQuery.trim()
        if (cleanTopic.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Введите тему для генерации гайда"))
        }

        val settings = settingsRepository.getSettingsWithDeviceId()
        val connectionConfig = settings.toConnectionConfig()
        if (!connectionConfig.useGasProxy && connectionConfig.normalizedApiKey.isEmpty()) {
            return@withContext Result.failure(
                InvalidApiKeyException("Укажите Gemini API Key или включите GAS-шлюз в Настройках для генерации учебного гайда")
            )
        }

        val allCategories = categoryDao.getAllCategoriesSync()
        val guideResponse = groundingAgentService.generateAiStudyGuide(
            connectionConfig = connectionConfig,
            modelId = settings.selectedModelId,
            topicQuery = cleanTopic,
            activeCategories = allCategories
        ).getOrElse { err ->
            return@withContext Result.failure(err)
        }

        val categoryIds = allCategories.map { it.id }.toSet()
        val targetCategoryId = guideResponse.categoryId.trim().takeIf { it in categoryIds }
            ?: "dev_articles".takeIf { it in categoryIds }
            ?: allCategories.firstOrNull()?.id
            ?: "tech_news"

        val now = System.currentTimeMillis()
        val batchId = syncBatchDao.insert(
            SyncBatchEntity(
                createdAt = now,
                modelUsed = settings.selectedModelId,
                modeUsed = "AI_GUIDE",
                status = "SUCCESS",
                articlesCount = 1,
                mediaBytesSize = 0L
            )
        )

        val slug = cleanTopic.lowercase(Locale.ROOT)
            .replace(Regex("[^a-zа-яё0-9]+"), "-")
            .trim('-')
            .take(32)
            .ifBlank { "topic" }
        val syntheticUrl = "ai://study-guide/$slug-$now"

        val normalizedDifficulty = guideResponse.difficulty.uppercase(Locale.ROOT).let {
            if (it in setOf("BEGINNER", "MIDDLE", "ADVANCED", "GENERAL")) it else "MIDDLE"
        }

        val entity = ArticleEntity(
            batchId = batchId,
            categoryId = targetCategoryId,
            contentType = "GUIDE",
            title = guideResponse.title.trim().ifBlank { "Учебный гайд: $cleanTopic" },
            summaryShort = guideResponse.summaryShort.trim()
                .ifBlank { "Подробный обучающий разбор темы «$cleanTopic» с примерами кода и разбором частых ошибок." },
            keyTakeawaysJson = json.encodeToString(
                guideResponse.keyTakeaways.map { it.trim() }.filter { it.isNotEmpty() }
            ),
            fullContentMarkdown = guideResponse.fullContentMarkdown.trim(),
            sourceName = "TechRadar AI · Конспект",
            sourceUrl = syntheticUrl,
            remoteImageUrl = null,
            localImagePath = null,
            tagsJson = json.encodeToString(
                guideResponse.tags.map { it.trim().removePrefix("#") }.filter { it.isNotEmpty() }.take(6)
            ),
            difficulty = normalizedDifficulty,
            publishedAt = now,
            downloadedAt = now,
            isRead = false,
            isBookmarked = false,
            isFullLoaded = true,
            importanceScore = 8
        )

        val insertedId = articleDao.insert(entity)
        if (insertedId > 0L) {
            Result.success(insertedId)
        } else {
            Result.failure(IllegalStateException("Не удалось сохранить учебный гайд в локальную базу"))
        }
    }

    private suspend fun persistStaticFeedItemsToRoom(
        batchId: Long,
        items: List<StaticFeedItem>,
        allCategories: List<CategoryEntity>,
        allExistingUrls: MutableSet<String>,
        modeUsed: String
    ): Pair<Int, Long> {
        val categoryMap = allCategories.associateBy { it.id }.toMutableMap()
        val validItems = items.filter { item ->
            val url = item.action.sourceUrl.trim()
            (url.startsWith("http://") || url.startsWith("https://")) && url !in allExistingUrls
        }
        if (validItems.isEmpty()) return 0 to 0L

        _syncState.value = SyncProgressState(
            isRunning = true,
            step = SyncStep.SAVING_MEDIA,
            message = "Параллельная загрузка обложек (0/${validItems.size})…",
            modeUsed = modeUsed
        )

        val coverRequests = validItems.map { item ->
            CoverDownloadRequest(
                key = item.action.sourceUrl.trim(),
                sourceUrl = item.action.sourceUrl.trim(),
                preferredImageUrl = item.action.imageUrl
            )
        }
        val coversByUrl = mediaStorageManager.downloadCoversInParallel(
            batchId = batchId,
            requests = coverRequests,
            allowOgFallback = false
        ) { done, total ->
            _syncState.value = SyncProgressState(
                isRunning = true,
                step = SyncStep.SAVING_MEDIA,
                message = "Сохранение материалов и обложек ($done/$total)…",
                modeUsed = modeUsed
            )
        }

        var savedCount = 0
        var totalMediaBytes = 0L

        for (item in validItems) {
            val cleanUrl = item.action.sourceUrl.trim()
            if (cleanUrl in allExistingUrls) continue

            val resolvedDomainId = item.domainId.trim().ifBlank { DatabaseSeedData.DOMAIN_IT }
            val targetCategoryId = resolveCategoryForDomain(
                rawCategoryId = item.action.categoryId.trim(),
                domainId = resolvedDomainId,
                categoryMap = categoryMap
            )
            val savedMedia = coversByUrl[cleanUrl]
            if (savedMedia != null) {
                totalMediaBytes += savedMedia.bytesSize
            }

            val entity = buildArticleEntity(
                batchId = batchId,
                categoryId = targetCategoryId,
                domainId = resolvedDomainId,
                action = item.action,
                cleanUrl = cleanUrl,
                localImagePath = savedMedia?.localPath,
                remoteImageUrl = savedMedia?.resolvedRemoteUrl
                    ?: item.action.imageUrl?.takeIf { it.startsWith("http") }
            )

            val insertedId = articleDao.insert(entity)
            if (insertedId > 0L) {
                savedCount++
                allExistingUrls.add(cleanUrl)
            }
        }
        return savedCount to totalMediaBytes
    }

    private suspend fun resolveCategoryForDomain(
        rawCategoryId: String,
        domainId: String,
        categoryMap: MutableMap<String, CategoryEntity>
    ): String {
        if (rawCategoryId.isNotEmpty() && rawCategoryId in categoryMap) {
            return rawCategoryId
        }
        val matchingDomainCategory = categoryMap.values
            .filter { it.domainId == domainId }
            .minByOrNull { it.sortOrder }
        if (matchingDomainCategory != null) {
            return matchingDomainCategory.id
        }
        val defaultId = DatabaseSeedData.defaultCategoryIdForDomain(domainId)
        if (defaultId in categoryMap) {
            return defaultId
        }
        // Guarantee ForeignKey safety even if a custom domain arrives from JSON
        val fallbackCategory = CategoryEntity(
            id = "${domainId}_general",
            parentId = null,
            title = "Общее",
            iconName = "AutoAwesome",
            searchPromptHint = domainId,
            isEnabled = true,
            sortOrder = (categoryMap.values.maxOfOrNull { it.sortOrder } ?: 600) + 1,
            domainId = domainId
        )
        categoryDao.insert(fallbackCategory)
        categoryMap[fallbackCategory.id] = fallbackCategory
        return fallbackCategory.id
    }

    private suspend fun persistActionsToRoom(
        batchId: Long,
        actions: List<AgentActionDto>,
        limit: Int,
        allCategories: List<CategoryEntity>,
        activeCategories: List<CategoryEntity>,
        allExistingUrls: MutableSet<String>,
        allowAiSubcategories: Boolean,
        modeUsed: String,
        allowOgFallback: Boolean = true
    ): Pair<Int, Long> {
        val validActions = actions
            .filter { action ->
                val cleanUrl = action.sourceUrl.trim()
                cleanUrl.isNotBlank() &&
                    (cleanUrl.startsWith("http://") || cleanUrl.startsWith("https://")) &&
                    cleanUrl !in allExistingUrls
            }
            .take(limit)

        if (validActions.isEmpty()) return 0 to 0L

        _syncState.value = SyncProgressState(
            isRunning = true,
            step = SyncStep.SAVING_MEDIA,
            message = "Параллельная загрузка обложек (0/${validActions.size})…",
            modeUsed = modeUsed
        )

        val coverRequests = validActions.map { action ->
            val url = action.sourceUrl.trim()
            CoverDownloadRequest(
                key = url,
                sourceUrl = url,
                preferredImageUrl = action.imageUrl
            )
        }
        val coversByUrl = mediaStorageManager.downloadCoversInParallel(
            batchId = batchId,
            requests = coverRequests,
            allowOgFallback = allowOgFallback
        ) { done, total ->
            _syncState.value = SyncProgressState(
                isRunning = true,
                step = SyncStep.SAVING_MEDIA,
                message = "Загрузка обложек и сохранение ($done/$total)…",
                modeUsed = modeUsed
            )
        }

        val categoryMap = allCategories.associateBy { it.id }.toMutableMap()
        val fallbackCategoryId = activeCategories.firstOrNull()?.id
            ?: allCategories.firstOrNull()?.id
            ?: "tech_news"

        var savedCount = 0
        var totalMediaBytes = 0L

        for (action in validActions) {
            if (savedCount >= limit) break
            val cleanUrl = action.sourceUrl.trim()
            if (cleanUrl in allExistingUrls) continue

            val targetCategoryId = resolveOrCreateCategory(
                action = action,
                categoryMap = categoryMap,
                allowAiSubcategories = allowAiSubcategories,
                fallbackCategoryId = fallbackCategoryId
            )
            val resolvedDomainId = categoryMap[targetCategoryId]?.domainId ?: DatabaseSeedData.DOMAIN_IT

            val savedMedia = coversByUrl[cleanUrl]
            if (savedMedia != null) {
                totalMediaBytes += savedMedia.bytesSize
            }

            val entity = buildArticleEntity(
                batchId = batchId,
                categoryId = targetCategoryId,
                domainId = resolvedDomainId,
                action = action,
                cleanUrl = cleanUrl,
                localImagePath = savedMedia?.localPath,
                remoteImageUrl = savedMedia?.resolvedRemoteUrl
                    ?: action.imageUrl?.takeIf { it.startsWith("http") }
            )

            val insertedId = articleDao.insert(entity)
            if (insertedId > 0L) {
                savedCount++
                allExistingUrls.add(cleanUrl)
            }
        }
        return savedCount to totalMediaBytes
    }

    private fun buildFeedTopicsList(
        activeCategories: List<CategoryEntity>,
        trackedTopics: List<TrackedTopicEntity>
    ): List<String> = buildList {
        activeCategories.filter { it.parentId == null }.forEach { add(it.id) }
        trackedTopics.forEach { add(it.query) }
    }.distinct()

    private suspend fun runRssHybridPipeline(
        connectionConfig: GeminiConnectionConfig,
        modelId: String,
        activeCategories: List<CategoryEntity>,
        existingUrls: Set<String>,
        recentUrls: List<String>,
        customTopicQuery: String?,
        allowAiSubcategories: Boolean,
        maxArticlesCount: Int,
        trackedTopics: List<TrackedTopicEntity>,
        isFallback: Boolean
    ): List<AgentActionDto> {
        _syncState.value = SyncProgressState(
            isRunning = true,
            step = SyncStep.COLLECTING_SOURCES,
            message = if (isFallback) {
                "Переход на RSS-режим: сбор свежих лент…"
            } else {
                "Сбор свежих публикаций из активных RSS-источников…"
            },
            modeUsed = "RSS_HYBRID"
        )

        val enabledFeeds = sourceFeedDao.getEnabledFeedsSync()
        if (enabledFeeds.isEmpty() && trackedTopics.isEmpty()) {
            throw IllegalStateException("Нет активных RSS-источников. Включите хотя бы один источник в Настройках.")
        }

        val maxCandidates = (maxArticlesCount * 3).coerceIn(6, 26)
        val combinedTopicHint = customTopicQuery?.trim()?.takeIf { it.isNotEmpty() }
            ?: trackedTopics.joinToString(" ") { it.query }.takeIf { it.isNotBlank() }

        val rssCandidates = if (enabledFeeds.isNotEmpty()) {
            rssWebFetcher.fetchFreshCandidates(
                feeds = enabledFeeds,
                existingUrls = existingUrls,
                customTopicQuery = combinedTopicHint,
                maxCandidates = maxCandidates
            )
        } else {
            emptyList()
        }

        // Also collect fresh YouTube candidates for enabled tracked topics that include video
        val trackedVideoCandidates = mutableListOf<RawRssItem>()
        if (customTopicQuery.isNullOrBlank() && trackedTopics.isNotEmpty()) {
            val videoTopics = trackedTopics
                .filter { it.format == "VIDEO" || it.format == "ALL" }
                .take(3)
            for (topic in videoTopics) {
                val ytItems = runCatching {
                    youTubeSearcher.searchVideos(
                        query = topic.query,
                        freshness = SearchFreshnessFilter.WEEK,
                        language = SearchLanguageFilter.RU_EN,
                        maxResults = 2
                    )
                }.getOrDefault(emptyList())
                ytItems.forEach { item ->
                    if (item.sourceUrl !in existingUrls) {
                        trackedVideoCandidates.add(item)
                    }
                }
            }
        }

        val candidates = (trackedVideoCandidates + rssCandidates)
            .distinctBy { it.sourceUrl.trimEnd('/') }
            .take(maxCandidates)

        if (candidates.isEmpty()) {
            return emptyList()
        }

        _syncState.value = SyncProgressState(
            isRunning = true,
            step = SyncStep.AI_PROCESSING,
            message = "Обработка ИИ: отбор до $maxArticlesCount из ${candidates.size} кандидатов…",
            modeUsed = "RSS_HYBRID"
        )

        return groundingAgentService.curateRssCandidates(
            connectionConfig = connectionConfig,
            modelId = modelId,
            candidates = candidates,
            activeCategories = activeCategories,
            recentUrls = recentUrls,
            customTopicQuery = customTopicQuery,
            allowAiSubcategories = allowAiSubcategories,
            maxArticlesCount = maxArticlesCount,
            trackedTopics = trackedTopics
        ).getOrThrow()
    }

    private fun buildArticleEntity(
        batchId: Long,
        categoryId: String,
        domainId: String = DatabaseSeedData.DOMAIN_IT,
        action: AgentActionDto,
        cleanUrl: String,
        localImagePath: String?,
        remoteImageUrl: String?
    ): ArticleEntity {
        val isYouTubeUrl = YouTubeSearcher.extractVideoId(cleanUrl) != null
        val normalizedType = action.contentType.uppercase(Locale.ROOT).let {
            when {
                isYouTubeUrl -> "VIDEO"
                it in setOf("NEWS", "ARTICLE", "BUG_CASE", "BOOK", "GUIDE", "VIDEO") -> it
                else -> "ARTICLE"
            }
        }
        val normalizedDifficulty = action.difficulty.uppercase(Locale.ROOT).let {
            if (it in setOf("BEGINNER", "MIDDLE", "ADVANCED", "GENERAL")) it else "GENERAL"
        }

        return ArticleEntity(
            batchId = batchId,
            categoryId = categoryId,
            contentType = normalizedType,
            title = action.title.trim().ifBlank { "Без заголовка" },
            summaryShort = action.summaryShort.trim().ifBlank { action.title.trim() },
            keyTakeawaysJson = json.encodeToString(
                action.keyTakeaways.map { it.trim() }.filter { it.isNotEmpty() }
            ),
            fullContentMarkdown = action.fullContentMarkdown.trim()
                .ifBlank { action.summaryShort.trim() },
            sourceName = action.sourceName.trim().ifBlank { extractDomain(cleanUrl) },
            sourceUrl = cleanUrl,
            remoteImageUrl = remoteImageUrl,
            localImagePath = localImagePath,
            tagsJson = json.encodeToString(
                action.tags.map { it.trim().removePrefix("#") }.filter { it.isNotEmpty() }.take(6)
            ),
            difficulty = normalizedDifficulty,
            publishedAt = parsePublishedIso(action.publishedDateIso),
            downloadedAt = System.currentTimeMillis(),
            isRead = false,
            isBookmarked = false,
            isFullLoaded = false,
            videoDuration = action.videoDuration?.trim()?.takeIf { it.isNotBlank() },
            channelName = action.channelName?.trim()?.takeIf { it.isNotBlank() },
            importanceScore = action.importanceScore.coerceIn(1, 10),
            domainId = domainId
        )
    }

    private suspend fun resolveOrCreateCategory(
        action: AgentActionDto,
        categoryMap: MutableMap<String, CategoryEntity>,
        allowAiSubcategories: Boolean,
        fallbackCategoryId: String
    ): String {
        val rawCategoryId = action.categoryId.trim()
        val suggestedTitle = action.suggestedSubcategoryTitle?.trim().orEmpty()

        if (action.command.equals("SUGGEST_SUBCATEGORY", ignoreCase = true) &&
            allowAiSubcategories &&
            suggestedTitle.isNotEmpty()
        ) {
            val baseCategory = categoryMap[rawCategoryId]
            val parentId = when {
                baseCategory == null -> categoryMap.values.firstOrNull { it.parentId == null }?.id ?: fallbackCategoryId
                baseCategory.parentId == null -> baseCategory.id
                else -> baseCategory.parentId
            }

            val existingSame = categoryMap.values.firstOrNull {
                it.parentId == parentId && it.title.equals(suggestedTitle, ignoreCase = true)
            }
            if (existingSame != null) return existingSame.id

            val slug = buildSubcategorySlug(parentId, suggestedTitle)
            val newCategory = CategoryEntity(
                id = slug,
                parentId = parentId,
                title = suggestedTitle.take(40),
                iconName = "AutoAwesome",
                searchPromptHint = suggestedTitle,
                isEnabled = true,
                sortOrder = (categoryMap.values.maxOfOrNull { it.sortOrder } ?: 100) + 1
            )
            categoryDao.insert(newCategory)
            categoryMap[slug] = newCategory
            return slug
        }

        return if (rawCategoryId in categoryMap) rawCategoryId else fallbackCategoryId
    }

    private fun buildSubcategorySlug(parentId: String, title: String): String {
        val ascii = title.lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(20)
        val suffix = ascii.ifBlank { (title.hashCode().toUInt()).toString(16) }
        return "${parentId}_ai_$suffix"
    }

    private fun parsePublishedIso(raw: String?): Long? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        return runCatching { Instant.parse(trimmed).toEpochMilli() }.getOrElse {
            runCatching {
                LocalDate.parse(trimmed.take(10))
                    .atStartOfDay(ZoneOffset.UTC)
                    .toInstant()
                    .toEpochMilli()
            }.getOrNull()
        }
    }

    private fun extractDomain(url: String): String =
        runCatching {
            java.net.URI(url).host?.removePrefix("www.") ?: "Web"
        }.getOrDefault("Web")
}
