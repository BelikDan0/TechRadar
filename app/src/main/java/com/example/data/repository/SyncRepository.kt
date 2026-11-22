package com.example.data.repository

import com.example.data.local.dao.ArticleDao
import com.example.data.local.dao.CategoryDao
import com.example.data.local.dao.SourceFeedDao
import com.example.data.local.dao.SyncBatchDao
import com.example.data.local.dao.TrackedTopicDao
import com.example.data.local.entity.ArticleEntity
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.SyncBatchEntity
import com.example.data.local.entity.TrackedTopicEntity
import com.example.data.media.MediaStorageManager
import com.example.data.preferences.SettingsRepository
import com.example.data.preferences.SyncMode
import com.example.data.remote.AgentActionDto
import com.example.data.remote.GroundingAgentService
import com.example.data.remote.GroundingUnavailableException
import com.example.data.remote.InvalidApiKeyException
import com.example.data.remote.RawRssItem
import com.example.data.remote.RssWebFetcher
import com.example.data.remote.SearchFreshnessFilter
import com.example.data.remote.SearchLanguageFilter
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
    private val categoryDao: CategoryDao,
    private val syncBatchDao: SyncBatchDao,
    private val sourceFeedDao: SourceFeedDao,
    private val trackedTopicDao: TrackedTopicDao,
    private val settingsRepository: SettingsRepository,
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

    suspend fun runSync(
        selectedRootCategoryIds: Set<String>,
        customTopicQuery: String?,
        maxArticlesCount: Int = 5
    ): Unit = withContext(Dispatchers.IO) {
        if (_syncState.value.isRunning) return@withContext

        val limit = maxArticlesCount.coerceIn(1, 20)
        val settings = settingsRepository.settingsFlow.first()
        val apiKey = settings.apiKey.trim()
        if (apiKey.isEmpty()) {
            _syncState.value = SyncProgressState(
                isRunning = false,
                step = SyncStep.FAILED,
                errorMessage = "Gemini API Key не задан. Перейдите в «Настройки», вставьте и сохраните ключ."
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
            when (settings.syncMode) {
                SyncMode.GROUNDING_ONLY -> {
                    _syncState.value = SyncProgressState(
                        isRunning = true,
                        step = SyncStep.AI_PROCESSING,
                        message = "Поиск до $limit материалов через Google Search Grounding…"
                    )
                    actions = groundingAgentService.fetchViaGrounding(
                        apiKey = apiKey,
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
                        apiKey = apiKey,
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
                                apiKey = apiKey,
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
                            apiKey = apiKey,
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
                        apiKey = apiKey,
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

            // Step 3: Command processor (ADD_ITEM / SUGGEST_SUBCATEGORY) + MediaStorageManager
            _syncState.value = SyncProgressState(
                isRunning = true,
                step = SyncStep.SAVING_MEDIA,
                message = "Сохранение материалов и загрузка обложек (0/${cappedActions.size})…",
                modeUsed = resolvedMode
            )

            val categoryMap = allCategories.associateBy { it.id }.toMutableMap()
            val fallbackCategoryId = activeCategories.firstOrNull()?.id
                ?: allCategories.firstOrNull()?.id
                ?: "tech_news"

            var savedCount = 0
            var totalMediaBytes = 0L

            for ((index, action) in cappedActions.withIndex()) {
                if (savedCount >= limit) break
                val cleanUrl = action.sourceUrl.trim()
                if (cleanUrl.isBlank() ||
                    !(cleanUrl.startsWith("http://") || cleanUrl.startsWith("https://")) ||
                    cleanUrl in allExistingUrls
                ) {
                    continue
                }

                val targetCategoryId = resolveOrCreateCategory(
                    action = action,
                    categoryMap = categoryMap,
                    allowAiSubcategories = settings.allowAiSubcategories,
                    fallbackCategoryId = fallbackCategoryId
                )

                _syncState.value = SyncProgressState(
                    isRunning = true,
                    step = SyncStep.SAVING_MEDIA,
                    message = "Загрузка обложек и сохранение (${index + 1}/${cappedActions.size})…",
                    modeUsed = resolvedMode
                )

                val savedMedia = mediaStorageManager.downloadAndSaveArticleCover(
                    batchId = batchId,
                    sourceUrl = cleanUrl,
                    preferredImageUrl = action.imageUrl
                )
                if (savedMedia != null) {
                    totalMediaBytes += savedMedia.bytesSize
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

                val insertedId = articleDao.insert(entity)
                if (insertedId > 0L) {
                    savedCount++
                    allExistingUrls.add(cleanUrl)
                }
            }

            syncBatchDao.update(
                SyncBatchEntity(
                    id = batchId,
                    createdAt = now,
                    modelUsed = settings.selectedModelId,
                    modeUsed = resolvedMode,
                    status = "SUCCESS",
                    articlesCount = savedCount,
                    mediaBytesSize = totalMediaBytes
                )
            )

            val modeLabel = if (resolvedMode == "GROUNDING_SEARCH") "Google Search" else "RSS + ИИ"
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

        val settings = settingsRepository.settingsFlow.first()
        val apiKey = settings.apiKey.trim()
        if (apiKey.isEmpty()) {
            return@withContext Result.failure(
                InvalidApiKeyException("Укажите Gemini API Key в Настройках для генерации учебного гайда")
            )
        }

        val allCategories = categoryDao.getAllCategoriesSync()
        val guideResponse = groundingAgentService.generateAiStudyGuide(
            apiKey = apiKey,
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

    private suspend fun runRssHybridPipeline(
        apiKey: String,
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
            apiKey = apiKey,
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
            importanceScore = action.importanceScore.coerceIn(1, 10)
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
