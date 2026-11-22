package com.example.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.entity.ArticleEntity
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.SourceFeedEntity
import com.example.data.local.entity.SyncBatchEntity
import com.example.data.local.entity.TrackedTopicEntity
import com.example.data.notifications.NotificationHelper
import com.example.data.notifications.SmartRecommendationEngine
import com.example.data.notifications.WorkScheduler
import com.example.data.preferences.AppSettings
import com.example.data.preferences.SettingsRepository
import com.example.data.preferences.SyncMode
import com.example.data.preferences.ThemeMode
import com.example.data.presets.NichePresetManager
import com.example.data.remote.AgentActionDto
import com.example.data.remote.FullArticleLoader
import com.example.data.remote.GeminiApiClient
import com.example.data.remote.GeminiModelInfo
import com.example.data.remote.GeminiPingResult
import com.example.data.remote.SearchFormatFilter
import com.example.data.remote.SearchFreshnessFilter
import com.example.data.remote.SearchLanguageFilter
import com.example.data.remote.WebSearchFilters
import com.example.data.remote.WebTopicSearcher
import com.example.data.repository.CleanupPreview
import com.example.data.repository.StorageDiskMetrics
import com.example.data.repository.SyncProgressState
import com.example.data.repository.SyncRepository
import com.example.data.repository.TechRadarRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

enum class FeedSection(val label: String) {
    ALL("Все"),
    NEWS("Новости"),
    LEARNING("Обучение"),
    BUSINESS_BOOKS("Бизнес и книги")
}

enum class FeedStatusFilter(val label: String) {
    ALL("Все"),
    UNREAD("Непрочитанные"),
    BOOKMARKED("Избранное"),
    FULL_LOADED("Полные статьи")
}

data class FeedAdvancedFilters(
    val contentType: String? = null,
    val status: FeedStatusFilter = FeedStatusFilter.ALL,
    val batchId: Long? = null
) {
    val activeCount: Int
        get() = (if (contentType != null) 1 else 0) +
            (if (status != FeedStatusFilter.ALL) 1 else 0) +
            (if (batchId != null) 1 else 0)
}

data class FeedUiState(
    val selectedSection: FeedSection = FeedSection.ALL,
    val rootCategories: List<CategoryEntity> = emptyList(),
    val subcategories: List<CategoryEntity> = emptyList(),
    val categoryTitleMap: Map<String, String> = emptyMap(),
    val selectedSubcategoryId: String? = null,
    val filters: FeedAdvancedFilters = FeedAdvancedFilters(),
    val availableBatches: List<SyncBatchEntity> = emptyList(),
    val articles: List<ArticleEntity> = emptyList(),
    val totalArticlesCount: Int = 0
)

data class WebSearchState(
    val query: String = "",
    val filters: WebSearchFilters = WebSearchFilters(),
    val isSearching: Boolean = false,
    val hasSearched: Boolean = false,
    val results: List<AgentActionDto> = emptyList(),
    val savingUrls: Set<String> = emptySet(),
    val errorMessage: String? = null,
    val isGeneratingGuide: Boolean = false,
    val guideErrorMessage: String? = null
)

data class SearchUiState(
    val query: String = "",
    val selectedContentType: String? = null,
    val results: List<ArticleEntity> = emptyList(),
    val categoryTitleMap: Map<String, String> = emptyMap(),
    val webSearch: WebSearchState = WebSearchState(),
    val savedUrlsToIds: Map<String, Long> = emptyMap(),
    val searchHistory: List<String> = emptyList(),
    val trackedTopics: List<TrackedTopicEntity> = emptyList()
)

data class FullArticleUiState(
    val loadingArticleId: Long? = null,
    val progressMessage: String = "",
    val errorMessage: String? = null,
    val statusMessage: String? = null
)

private fun defaultCutoffUtcDateMillis(): Long =
    LocalDate.now()
        .minusDays(7)
        .atStartOfDay(ZoneOffset.UTC)
        .toInstant()
        .toEpochMilli()

private fun utcDateMillisToLocalStartOfDay(utcMillis: Long): Long {
    val localDate = Instant.ofEpochMilli(utcMillis).atZone(ZoneOffset.UTC).toLocalDate()
    return localDate.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
}

data class StorageUiState(
    val batches: List<SyncBatchEntity> = emptyList(),
    val articlesCount: Int = 0,
    val bookmarkedCount: Int = 0,
    val readCount: Int = 0,
    val categoriesCount: Int = 0,
    val enabledFeedsCount: Int = 0,
    val totalFeedsCount: Int = 0,
    val mediaBytes: Long = 0L,
    val databaseBytes: Long = 0L,
    val selectedCutoffDateUtcMillis: Long = defaultCutoffUtcDateMillis(),
    val keepBookmarked: Boolean = true,
    val dateCleanupPreview: CleanupPreview = CleanupPreview(),
    val readCleanupPreview: CleanupPreview = CleanupPreview(),
    val isCleaning: Boolean = false,
    val lastCleanupMessage: String? = null
)

enum class FavoritesFilter(val label: String) {
    ALL("Все"),
    ARTICLES("Статьи"),
    VIDEO("Видео"),
    UNREAD("Непрочитанные")
}

data class FavoritesUiState(
    val selectedFilter: FavoritesFilter = FavoritesFilter.ALL,
    val articles: List<ArticleEntity> = emptyList(),
    val categoryTitleMap: Map<String, String> = emptyMap(),
    val totalFavoritesCount: Int = 0
)

data class ModelDiagnosticsState(
    val isLoadingModels: Boolean = false,
    val modelsError: String? = null,
    val modelsStatusMessage: String? = null,
    val isPinging: Boolean = false,
    val pingResult: GeminiPingResult? = null
)

data class SettingsFeedback(
    val message: String,
    val isError: Boolean = false
)

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val availableModels: List<GeminiModelInfo> = AppSettings.defaultFallbackModels,
    val diagnostics: ModelDiagnosticsState = ModelDiagnosticsState(),
    val categories: List<CategoryEntity> = emptyList(),
    val sourceFeeds: List<SourceFeedEntity> = emptyList(),
    val trackedTopics: List<TrackedTopicEntity> = emptyList(),
    val feedback: SettingsFeedback? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(
    private val appContext: Context,
    private val repository: TechRadarRepository,
    private val settingsRepository: SettingsRepository,
    private val geminiApiClient: GeminiApiClient,
    private val syncRepository: SyncRepository,
    private val webTopicSearcher: WebTopicSearcher,
    private val fullArticleLoader: FullArticleLoader,
    private val smartRecommendationEngine: SmartRecommendationEngine,
    private val workScheduler: WorkScheduler,
    private val nichePresetManager: NichePresetManager
) : ViewModel() {

    private val selectedFeedSection = MutableStateFlow(FeedSection.ALL)
    private val selectedSubcategoryId = MutableStateFlow<String?>(null)
    private val feedFilters = MutableStateFlow(FeedAdvancedFilters())
    private val selectedFavoritesFilter = MutableStateFlow(FavoritesFilter.ALL)

    private val searchQuery = MutableStateFlow("")
    private val selectedSearchContentType = MutableStateFlow<String?>(null)
    private val webSearchState = MutableStateFlow(WebSearchState())

    private val diagnosticsState = MutableStateFlow(ModelDiagnosticsState())
    private val settingsFeedbackState = MutableStateFlow<SettingsFeedback?>(null)

    private val storageCutoffDateUtcMillis = MutableStateFlow(defaultCutoffUtcDateMillis())
    private val storageKeepBookmarked = MutableStateFlow(true)
    private val storageIsCleaning = MutableStateFlow(false)
    private val storageLastMessage = MutableStateFlow<String?>(null)
    private val storageDiskRefreshToken = MutableStateFlow(0L)

    private val _fullArticleState = MutableStateFlow(FullArticleUiState())
    val fullArticleState: StateFlow<FullArticleUiState> = _fullArticleState.asStateFlow()

    val syncProgressState: StateFlow<SyncProgressState> = syncRepository.syncState

    val appSettings: StateFlow<AppSettings> = settingsRepository.settingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = AppSettings()
        )

    private val feedSelectionFlow = combine(
        selectedFeedSection,
        selectedSubcategoryId,
        feedFilters
    ) { section, subId, filters -> Triple(section, subId, filters) }

    val feedUiState: StateFlow<FeedUiState> = combine(
        repository.allArticles,
        repository.allCategories,
        repository.allBatches,
        feedSelectionFlow
    ) { articles, categories, batches, (section, subId, filters) ->
        val rootCategories = categories.filter { it.parentId == null }
        val categoryTitleMap = categories.associate { it.id to it.title }
        val sectionCategoryIds = resolveCategoryIdsForSection(section, categories)
        val sectionSubcategories = if (section == FeedSection.ALL) {
            emptyList()
        } else {
            categories.filter { cat -> cat.parentId != null && cat.id in sectionCategoryIds }
        }

        val filtered = articles.filter { article ->
            val matchesSection = when {
                subId != null -> article.categoryId == subId
                section == FeedSection.ALL -> true
                else -> article.categoryId in sectionCategoryIds
            }
            val matchesType = filters.contentType == null || article.contentType == filters.contentType
            val matchesBatch = filters.batchId == null || article.batchId == filters.batchId
            val matchesStatus = when (filters.status) {
                FeedStatusFilter.ALL -> true
                FeedStatusFilter.UNREAD -> !article.isRead
                FeedStatusFilter.BOOKMARKED -> article.isBookmarked
                FeedStatusFilter.FULL_LOADED -> article.isFullLoaded
            }
            matchesSection && matchesType && matchesBatch && matchesStatus
        }

        FeedUiState(
            selectedSection = section,
            rootCategories = rootCategories,
            subcategories = sectionSubcategories,
            categoryTitleMap = categoryTitleMap,
            selectedSubcategoryId = subId,
            filters = filters,
            availableBatches = batches.filter { it.status == "SUCCESS" && it.articlesCount > 0 },
            articles = filtered,
            totalArticlesCount = articles.size
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = FeedUiState()
    )

    private val searchAuxFlow = combine(
        webSearchState,
        repository.allArticles,
        settingsRepository.settingsFlow,
        repository.allTrackedTopics
    ) { web, allArticles, settings, trackedTopics ->
        SearchAuxSnapshot(
            webSearch = web,
            allArticles = allArticles,
            searchHistory = settings.searchHistory,
            trackedTopics = trackedTopics
        )
    }

    val searchUiState: StateFlow<SearchUiState> = combine(
        searchQuery,
        selectedSearchContentType,
        searchQuery.flatMapLatest { query -> repository.searchArticles(query) },
        repository.allCategories,
        searchAuxFlow
    ) { query, contentType, ftsResults, categories, aux ->
        val filtered = if (contentType == null) {
            ftsResults
        } else {
            ftsResults.filter { it.contentType == contentType }
        }
        val savedMap = aux.allArticles.associate { it.sourceUrl.trim() to it.id }
        SearchUiState(
            query = query,
            selectedContentType = contentType,
            results = filtered,
            categoryTitleMap = categories.associate { it.id to it.title },
            webSearch = aux.webSearch,
            savedUrlsToIds = savedMap,
            searchHistory = aux.searchHistory,
            trackedTopics = aux.trackedTopics
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SearchUiState()
    )

    private val storageDiskSnapshotFlow: Flow<Triple<StorageDiskMetrics, CleanupPreview, CleanupPreview>> =
        combine(
            repository.allArticles,
            repository.allBatches,
            storageCutoffDateUtcMillis,
            storageKeepBookmarked,
            storageDiskRefreshToken
        ) { _, _, cutoffUtcMillis, keepBookmarked, _ ->
            cutoffUtcMillis to keepBookmarked
        }.mapLatest { (cutoffUtcMillis, keepBookmarked) ->
            val cutoffLocalMillis = utcDateMillisToLocalStartOfDay(cutoffUtcMillis)
            val metrics = repository.getStorageDiskMetrics()
            val datePreview = repository.previewDeleteOlderThan(cutoffLocalMillis, keepBookmarked)
            val readPreview = repository.previewDeleteRead(keepBookmarked)
            Triple(metrics, datePreview, readPreview)
        }

    private val storageControlsFlow = combine(
        storageCutoffDateUtcMillis,
        storageKeepBookmarked,
        storageIsCleaning,
        storageLastMessage
    ) { cutoffUtc, keepBookmarked, isCleaning, message ->
        StorageControlsSnapshot(
            cutoffUtcMillis = cutoffUtc,
            keepBookmarked = keepBookmarked,
            isCleaning = isCleaning,
            lastMessage = message
        )
    }

    val storageUiState: StateFlow<StorageUiState> = combine(
        repository.allBatches,
        repository.allArticles,
        combine(repository.allCategories, repository.allSourceFeeds) { c, f -> c to f },
        storageDiskSnapshotFlow,
        storageControlsFlow
    ) { batches, articles, (categories, feeds), (diskMetrics, datePreview, readPreview), controls ->
        StorageUiState(
            batches = batches,
            articlesCount = articles.size,
            bookmarkedCount = articles.count { it.isBookmarked },
            readCount = articles.count { it.isRead },
            categoriesCount = categories.size,
            enabledFeedsCount = feeds.count { it.isEnabled },
            totalFeedsCount = feeds.size,
            mediaBytes = diskMetrics.mediaBytes,
            databaseBytes = diskMetrics.databaseBytes,
            selectedCutoffDateUtcMillis = controls.cutoffUtcMillis,
            keepBookmarked = controls.keepBookmarked,
            dateCleanupPreview = datePreview,
            readCleanupPreview = readPreview,
            isCleaning = controls.isCleaning,
            lastCleanupMessage = controls.lastMessage
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = StorageUiState()
    )

    val favoritesUiState: StateFlow<FavoritesUiState> = combine(
        repository.allArticles,
        repository.allCategories,
        selectedFavoritesFilter
    ) { articles, categories, filter ->
        val favs = articles.filter { it.isBookmarked }
        val filtered = when (filter) {
            FavoritesFilter.ALL -> favs
            FavoritesFilter.ARTICLES -> favs.filter { !it.contentType.equals("VIDEO", ignoreCase = true) }
            FavoritesFilter.VIDEO -> favs.filter { it.contentType.equals("VIDEO", ignoreCase = true) }
            FavoritesFilter.UNREAD -> favs.filter { !it.isRead }
        }
        FavoritesUiState(
            selectedFilter = filter,
            articles = filtered,
            categoryTitleMap = categories.associate { it.id to it.title },
            totalFavoritesCount = favs.size
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = FavoritesUiState()
    )

    private val settingsEntitiesFlow = combine(
        repository.allCategories,
        repository.allSourceFeeds,
        repository.allTrackedTopics
    ) { categories, feeds, topics -> Triple(categories, feeds, topics) }

    val settingsUiState: StateFlow<SettingsUiState> = combine(
        settingsRepository.settingsFlow,
        diagnosticsState,
        settingsEntitiesFlow,
        settingsFeedbackState
    ) { settings, diagnostics, (categories, feeds, topics), feedback ->
        val models = buildList {
            addAll(settings.cachedModels)
            if (none { it.id == settings.selectedModelId }) {
                add(
                    0,
                    GeminiModelInfo(
                        id = settings.selectedModelId,
                        displayName = settings.selectedModelId
                    )
                )
            }
        }
        SettingsUiState(
            settings = settings,
            availableModels = models,
            diagnostics = diagnostics,
            categories = categories,
            sourceFeeds = feeds,
            trackedTopics = topics,
            feedback = feedback
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState()
    )

    private fun resolveCategoryIdsForSection(
        section: FeedSection,
        categories: List<CategoryEntity>
    ): Set<String> = when (section) {
        FeedSection.ALL -> categories.map { it.id }.toSet()
        FeedSection.NEWS -> buildSet {
            add("ai_news")
            add("tech_news")
            categories.filter {
                (it.parentId == "ai_news" && it.id != "ai_howto") ||
                    (it.parentId == "tech_news" && it.id != "tech_business")
            }.forEach { add(it.id) }
        }
        FeedSection.LEARNING -> buildSet {
            add("dev_articles")
            add("ai_howto")
            categories.filter { it.parentId == "dev_articles" }.forEach { add(it.id) }
        }
        FeedSection.BUSINESS_BOOKS -> buildSet {
            add("books_longreads")
            add("tech_business")
            categories.filter { it.parentId == "books_longreads" }.forEach { add(it.id) }
        }
    }

    fun observeArticle(articleId: Long): Flow<ArticleEntity?> =
        repository.observeArticle(articleId)

    fun selectFeedSection(section: FeedSection) {
        selectedFeedSection.value = section
        selectedSubcategoryId.value = null
    }

    fun selectSubcategory(subcategoryId: String?) {
        selectedSubcategoryId.value = if (selectedSubcategoryId.value == subcategoryId) null else subcategoryId
    }

    fun updateFeedFilters(filters: FeedAdvancedFilters) {
        feedFilters.value = filters
    }

    fun resetFeedFilters() {
        feedFilters.value = FeedAdvancedFilters()
    }

    fun updateSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun selectSearchContentType(contentType: String?) {
        selectedSearchContentType.value = if (selectedSearchContentType.value == contentType) null else contentType
    }

    fun updateWebSearchQuery(query: String) {
        webSearchState.value = webSearchState.value.copy(
            query = query,
            guideErrorMessage = null
        )
    }

    fun updateSearchFormat(format: SearchFormatFilter) {
        webSearchState.value = webSearchState.value.copy(
            filters = webSearchState.value.filters.copy(format = format)
        )
    }

    fun updateSearchFreshness(freshness: SearchFreshnessFilter) {
        webSearchState.value = webSearchState.value.copy(
            filters = webSearchState.value.filters.copy(freshness = freshness)
        )
    }

    fun updateSearchLanguage(language: SearchLanguageFilter) {
        webSearchState.value = webSearchState.value.copy(
            filters = webSearchState.value.filters.copy(language = language)
        )
    }

    fun removeSearchHistoryItem(query: String) {
        viewModelScope.launch {
            settingsRepository.removeSearchHistoryQuery(query)
        }
    }

    fun toggleTrackTopic(query: String, format: SearchFormatFilter) {
        val cleaned = query.trim()
        if (cleaned.isEmpty()) return
        viewModelScope.launch {
            val existing = searchUiState.value.trackedTopics.firstOrNull {
                it.query.equals(cleaned, ignoreCase = true)
            }
            if (existing != null) {
                repository.deleteTrackedTopic(existing.id)
            } else {
                repository.upsertTrackedTopic(query = cleaned, format = format.name)
            }
        }
    }

    fun toggleTrackedTopicEnabled(topic: TrackedTopicEntity) {
        viewModelScope.launch {
            repository.setTrackedTopicEnabled(topic.id, !topic.isEnabled)
        }
    }

    fun deleteTrackedTopic(topicId: Long) {
        viewModelScope.launch {
            repository.deleteTrackedTopic(topicId)
        }
    }

    fun clearGuideError() {
        webSearchState.value = webSearchState.value.copy(guideErrorMessage = null)
    }

    fun generateAiStudyGuide(
        topicQuery: String,
        onNavigateToArticle: (Long) -> Unit
    ) {
        val cleaned = topicQuery.trim()
        if (cleaned.isEmpty() || webSearchState.value.isGeneratingGuide) return
        viewModelScope.launch {
            webSearchState.value = webSearchState.value.copy(
                isGeneratingGuide = true,
                guideErrorMessage = null
            )
            settingsRepository.addSearchHistoryQuery(cleaned)
            syncRepository.generateAndSaveAiStudyGuide(cleaned)
                .onSuccess { articleId ->
                    webSearchState.value = webSearchState.value.copy(
                        isGeneratingGuide = false,
                        guideErrorMessage = null
                    )
                    refreshDiskStats()
                    onNavigateToArticle(articleId)
                }
                .onFailure { err ->
                    webSearchState.value = webSearchState.value.copy(
                        isGeneratingGuide = false,
                        guideErrorMessage = err.message ?: "Не удалось сгенерировать учебный гайд"
                    )
                }
        }
    }

    fun runWebTopicSearch(explicitQuery: String? = null) {
        val query = (explicitQuery ?: webSearchState.value.query).trim()
        if (query.isEmpty()) return
        if (webSearchState.value.isSearching) return

        viewModelScope.launch {
            val activeFilters = webSearchState.value.filters
            webSearchState.value = webSearchState.value.copy(
                query = query,
                isSearching = true,
                errorMessage = null,
                guideErrorMessage = null
            )
            settingsRepository.addSearchHistoryQuery(query)
            val settings = settingsRepository.settingsFlow.first()
            val categories = repository.allCategories.first()
            webTopicSearcher.searchWebByTopic(
                query = query,
                filters = activeFilters,
                apiKey = settings.apiKey,
                modelId = settings.selectedModelId,
                activeCategories = categories
            ).onSuccess { actions ->
                webSearchState.value = webSearchState.value.copy(
                    isSearching = false,
                    hasSearched = true,
                    results = actions,
                    errorMessage = null
                )
            }.onFailure { err ->
                webSearchState.value = webSearchState.value.copy(
                    isSearching = false,
                    hasSearched = true,
                    results = emptyList(),
                    errorMessage = err.message ?: "Не удалось выполнить поиск в интернете"
                )
            }
        }
    }

    fun saveWebResultToLibrary(action: AgentActionDto) {
        val url = action.sourceUrl.trim()
        if (url in webSearchState.value.savingUrls) return
        viewModelScope.launch {
            webSearchState.value = webSearchState.value.copy(
                savingUrls = webSearchState.value.savingUrls + url
            )
            runCatching { syncRepository.saveWebSearchItem(action) }
            refreshDiskStats()
            webSearchState.value = webSearchState.value.copy(
                savingUrls = webSearchState.value.savingUrls - url
            )
        }
    }

    fun openWebResultFull(
        action: AgentActionDto,
        onNavigateToArticle: (Long) -> Unit
    ) {
        val url = action.sourceUrl.trim()
        if (url in webSearchState.value.savingUrls) return
        viewModelScope.launch {
            webSearchState.value = webSearchState.value.copy(
                savingUrls = webSearchState.value.savingUrls + url
            )
            val savedId = runCatching { syncRepository.saveWebSearchItem(action) }.getOrDefault(-1L)
            refreshDiskStats()
            webSearchState.value = webSearchState.value.copy(
                savingUrls = webSearchState.value.savingUrls - url
            )
            if (savedId > 0L) {
                onNavigateToArticle(savedId)
                loadFullArticle(savedId)
            }
        }
    }

    fun loadFullArticle(articleId: Long) {
        if (_fullArticleState.value.loadingArticleId == articleId) return
        viewModelScope.launch {
            _fullArticleState.value = FullArticleUiState(
                loadingArticleId = articleId,
                progressMessage = "Подготовка к загрузке материала…"
            )
            fullArticleLoader.loadFullArticle(
                articleId = articleId,
                onProgress = { status ->
                    _fullArticleState.value = _fullArticleState.value.copy(
                        loadingArticleId = articleId,
                        progressMessage = status
                    )
                }
            ).onSuccess { result ->
                refreshDiskStats()
                val imgNote = if (result.imagesDownloadedCount > 0) {
                    " · иллюстраций: ${result.imagesDownloadedCount}"
                } else {
                    ""
                }
                _fullArticleState.value = FullArticleUiState(
                    loadingArticleId = null,
                    statusMessage = "Материал сохранён офлайн$imgNote"
                )
            }.onFailure { err ->
                _fullArticleState.value = FullArticleUiState(
                    loadingArticleId = null,
                    errorMessage = err.message ?: "Не удалось загрузить полный материал"
                )
            }
        }
    }

    fun clearFullArticleBanner() {
        if (_fullArticleState.value.loadingArticleId == null) {
            _fullArticleState.value = FullArticleUiState()
        }
    }

    fun toggleBookmark(article: ArticleEntity) {
        viewModelScope.launch {
            repository.setArticleBookmarked(article.id, !article.isBookmarked)
        }
    }

    fun toggleRead(article: ArticleEntity) {
        viewModelScope.launch {
            repository.setArticleRead(article.id, !article.isRead)
        }
    }

    fun markArticleAsRead(articleId: Long) {
        viewModelScope.launch {
            repository.setArticleRead(articleId, true)
        }
    }

    fun setCleanupCutoffDate(utcDateMillis: Long) {
        storageCutoffDateUtcMillis.value = utcDateMillis
    }

    fun setCleanupKeepBookmarked(keep: Boolean) {
        storageKeepBookmarked.value = keep
    }

    fun clearStorageMessage() {
        storageLastMessage.value = null
    }

    fun openBatchInFeed(batchId: Long) {
        selectedFeedSection.value = FeedSection.ALL
        selectedSubcategoryId.value = null
        feedFilters.value = FeedAdvancedFilters(batchId = batchId)
    }

    fun deleteSingleArticle(articleId: Long, onDeleted: (() -> Unit)? = null) {
        viewModelScope.launch {
            val result = repository.deleteSingleArticle(articleId)
            refreshDiskStats()
            if (result.deletedArticlesCount > 0) {
                storageLastMessage.value = formatCleanupSummary(result.deletedArticlesCount, result.freedBytes)
            }
            onDeleted?.invoke()
        }
    }

    fun deleteBatch(batchId: Long) {
        if (storageIsCleaning.value) return
        viewModelScope.launch {
            storageIsCleaning.value = true
            try {
                val result = repository.deleteBatch(batchId)
                if (feedFilters.value.batchId == batchId) {
                    feedFilters.value = feedFilters.value.copy(batchId = null)
                }
                refreshDiskStats()
                storageLastMessage.value = formatCleanupSummary(result.deletedArticlesCount, result.freedBytes)
            } finally {
                storageIsCleaning.value = false
            }
        }
    }

    fun deleteArticlesBeforeSelectedDate() {
        if (storageIsCleaning.value) return
        viewModelScope.launch {
            storageIsCleaning.value = true
            try {
                val cutoffLocalMillis = utcDateMillisToLocalStartOfDay(storageCutoffDateUtcMillis.value)
                val result = repository.deleteOlderThan(
                    cutoffTimestamp = cutoffLocalMillis,
                    keepBookmarked = storageKeepBookmarked.value
                )
                refreshDiskStats()
                storageLastMessage.value = if (result.deletedArticlesCount > 0) {
                    formatCleanupSummary(result.deletedArticlesCount, result.freedBytes)
                } else {
                    "Нет статей, подходящих под выбранную дату"
                }
            } finally {
                storageIsCleaning.value = false
            }
        }
    }

    fun deleteAllReadArticles() {
        if (storageIsCleaning.value) return
        viewModelScope.launch {
            storageIsCleaning.value = true
            try {
                val result = repository.deleteReadArticles(keepBookmarked = storageKeepBookmarked.value)
                refreshDiskStats()
                storageLastMessage.value = if (result.deletedArticlesCount > 0) {
                    formatCleanupSummary(result.deletedArticlesCount, result.freedBytes)
                } else {
                    "Нет прочитанных статей для удаления"
                }
            } finally {
                storageIsCleaning.value = false
            }
        }
    }

    private fun refreshDiskStats() {
        storageDiskRefreshToken.value = System.nanoTime()
    }

    private fun formatCleanupSummary(deletedCount: Int, freedBytes: Long): String {
        val mb = freedBytes / (1024.0 * 1024.0)
        val sizeStr = if (mb >= 0.1) {
            String.format(Locale.US, "%.2f МБ", mb)
        } else {
            val kb = (freedBytes / 1024L).coerceAtLeast(0L)
            "$kb КБ"
        }
        return "Удалено статей: $deletedCount · освобождено $sizeStr"
    }

    fun saveApiKey(apiKey: String) {
        viewModelScope.launch {
            settingsRepository.saveApiKey(apiKey)
            diagnosticsState.value = diagnosticsState.value.copy(
                pingResult = null,
                modelsError = null
            )
        }
    }

    fun selectModel(modelId: String) {
        viewModelScope.launch {
            settingsRepository.setSelectedModelId(modelId)
            diagnosticsState.value = diagnosticsState.value.copy(pingResult = null)
        }
    }

    fun refreshModels(candidateApiKey: String) {
        viewModelScope.launch {
            val effectiveKey = candidateApiKey.trim().ifEmpty { appSettings.value.apiKey }
            if (candidateApiKey.trim().isNotEmpty() && candidateApiKey.trim() != appSettings.value.apiKey) {
                settingsRepository.saveApiKey(candidateApiKey.trim())
            }
            diagnosticsState.value = diagnosticsState.value.copy(
                isLoadingModels = true,
                modelsError = null,
                modelsStatusMessage = null
            )
            geminiApiClient.listModels(effectiveKey)
                .onSuccess { models ->
                    settingsRepository.saveCachedModels(models)
                    diagnosticsState.value = diagnosticsState.value.copy(
                        isLoadingModels = false,
                        modelsError = null,
                        modelsStatusMessage = "Загружено моделей: ${models.size}"
                    )
                }
                .onFailure { error ->
                    diagnosticsState.value = diagnosticsState.value.copy(
                        isLoadingModels = false,
                        modelsError = error.message ?: "Не удалось загрузить список моделей",
                        modelsStatusMessage = null
                    )
                }
        }
    }

    fun pingSelectedModel(candidateApiKey: String) {
        viewModelScope.launch {
            val effectiveKey = candidateApiKey.trim().ifEmpty { appSettings.value.apiKey }
            if (candidateApiKey.trim().isNotEmpty() && candidateApiKey.trim() != appSettings.value.apiKey) {
                settingsRepository.saveApiKey(candidateApiKey.trim())
            }
            val modelId = appSettings.value.selectedModelId
            diagnosticsState.value = diagnosticsState.value.copy(
                isPinging = true,
                pingResult = null
            )
            val result = geminiApiClient.pingModel(effectiveKey, modelId)
            diagnosticsState.value = diagnosticsState.value.copy(
                isPinging = false,
                pingResult = result
            )
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            settingsRepository.setThemeMode(mode)
        }
    }

    fun setSyncMode(mode: SyncMode) {
        viewModelScope.launch {
            settingsRepository.setSyncMode(mode)
        }
    }

    fun setAllowAiSubcategories(allowed: Boolean) {
        viewModelScope.launch {
            settingsRepository.setAllowAiSubcategories(allowed)
        }
    }

    fun startSync(
        selectedRootCategoryIds: Set<String>,
        customTopicQuery: String?,
        maxArticlesCount: Int = 5
    ) {
        viewModelScope.launch {
            syncRepository.runSync(
                selectedRootCategoryIds = selectedRootCategoryIds,
                customTopicQuery = customTopicQuery,
                maxArticlesCount = maxArticlesCount
            )
        }
    }

    fun dismissSyncBanner() {
        syncRepository.dismissSyncBanner()
    }

    fun selectFavoritesFilter(filter: FavoritesFilter) {
        selectedFavoritesFilter.value = filter
    }

    fun clearSettingsFeedback() {
        settingsFeedbackState.value = null
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val interval = appSettings.value.notificationIntervalDays
            settingsRepository.setNotificationsEnabled(enabled)
            workScheduler.updateSmartNotificationSchedule(enabled = enabled, intervalDays = interval)
            settingsFeedbackState.value = SettingsFeedback(
                message = if (enabled) {
                    "Умные уведомления включены (раз в $interval дн., без затрат API)"
                } else {
                    "Умные уведомления отключены"
                }
            )
        }
    }

    fun setNotificationIntervalDays(days: Int) {
        viewModelScope.launch {
            val clamped = days.coerceIn(1, 3)
            settingsRepository.setNotificationIntervalDays(clamped)
            if (appSettings.value.notificationsEnabled) {
                workScheduler.updateSmartNotificationSchedule(enabled = true, intervalDays = clamped)
            }
        }
    }

    fun setAutoSyncWifiEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val interval = appSettings.value.autoSyncIntervalDays
            settingsRepository.setAutoSyncWifiEnabled(enabled)
            workScheduler.updateAutoSyncWifiSchedule(enabled = enabled, intervalDays = interval)
            settingsFeedbackState.value = SettingsFeedback(
                message = if (enabled) {
                    "Фоновое автообновление по Wi-Fi включено (раз в $interval дн.)"
                } else {
                    "Автообновление по Wi-Fi отключено"
                }
            )
        }
    }

    fun setAutoSyncIntervalDays(days: Int) {
        viewModelScope.launch {
            val clamped = days.coerceIn(2, 5)
            settingsRepository.setAutoSyncIntervalDays(clamped)
            if (appSettings.value.autoSyncWifiEnabled) {
                workScheduler.updateAutoSyncWifiSchedule(enabled = true, intervalDays = clamped)
            }
        }
    }

    fun sendTestNotification() {
        viewModelScope.launch {
            if (!NotificationHelper.hasNotificationPermission(appContext)) {
                settingsFeedbackState.value = SettingsFeedback(
                    message = "Нет разрешения на показ уведомлений в системе",
                    isError = true
                )
                return@launch
            }
            val pick = smartRecommendationEngine.pickForTestNotification()
            if (pick == null) {
                settingsFeedbackState.value = SettingsFeedback(
                    message = "В базе пока нет статей для рекомендации. Нажмите «Обновить» на главном экране.",
                    isError = true
                )
                return@launch
            }
            val shown = NotificationHelper.showArticleRecommendation(
                context = appContext,
                article = pick.article,
                reasonSubtitle = pick.reason
            )
            settingsFeedbackState.value = if (shown) {
                SettingsFeedback(
                    message = "Отправлено уведомление: «${pick.article.title}» (${pick.reason})"
                )
            } else {
                SettingsFeedback(
                    message = "Не удалось показать уведомление. Проверьте системные настройки уведомлений.",
                    isError = true
                )
            }
        }
    }

    fun addCustomCategory(title: String, promptHint: String, parentId: String? = null) {
        viewModelScope.launch {
            repository.addCustomCategory(title, promptHint, parentId)
                .onSuccess { created ->
                    settingsFeedbackState.value = SettingsFeedback("Добавлена категория «${created.title}»")
                }
                .onFailure { err ->
                    settingsFeedbackState.value = SettingsFeedback(
                        message = err.message ?: "Не удалось добавить категорию",
                        isError = true
                    )
                }
        }
    }

    fun deleteCustomCategory(categoryId: String) {
        viewModelScope.launch {
            repository.deleteCategoryIfUnused(categoryId)
                .onSuccess {
                    settingsFeedbackState.value = SettingsFeedback("Категория удалена")
                }
                .onFailure { err ->
                    settingsFeedbackState.value = SettingsFeedback(
                        message = err.message ?: "Не удалось удалить категорию",
                        isError = true
                    )
                }
        }
    }

    fun addCustomSourceFeed(name: String, url: String, defaultCategoryId: String) {
        viewModelScope.launch {
            repository.addCustomSourceFeed(name, url, defaultCategoryId)
                .onSuccess {
                    settingsFeedbackState.value = SettingsFeedback("Источник «${name.trim()}» добавлен")
                }
                .onFailure { err ->
                    settingsFeedbackState.value = SettingsFeedback(
                        message = err.message ?: "Не удалось добавить источник",
                        isError = true
                    )
                }
        }
    }

    fun deleteSourceFeed(feedId: Long) {
        viewModelScope.launch {
            repository.deleteSourceFeed(feedId)
            settingsFeedbackState.value = SettingsFeedback("Источник удалён")
        }
    }

    fun addTrackedTopicFromSettings(query: String, format: SearchFormatFilter) {
        val clean = query.trim()
        if (clean.length < 2) {
            settingsFeedbackState.value = SettingsFeedback(
                message = "Введите тему от 2 символов",
                isError = true
            )
            return
        }
        viewModelScope.launch {
            repository.upsertTrackedTopic(clean, format.name)
            settingsFeedbackState.value = SettingsFeedback("Тема «$clean» добавлена на радар")
        }
    }

    suspend fun buildPresetExportJson(): String = nichePresetManager.exportPresetJson()

    fun notifyPresetExportResult(success: Boolean, errorMessage: String? = null) {
        settingsFeedbackState.value = if (success) {
            SettingsFeedback("JSON-пресет успешно экспортирован")
        } else {
            SettingsFeedback(
                message = errorMessage ?: "Не удалось сохранить JSON-пресет",
                isError = true
            )
        }
    }

    fun importPresetJson(rawJson: String) {
        viewModelScope.launch {
            nichePresetManager.importPresetJson(rawJson)
                .onSuccess { summary ->
                    settingsFeedbackState.value = SettingsFeedback(
                        message = "Импортировано: категорий ${summary.categoriesImported}, тем ${summary.topicsImported}, источников ${summary.feedsImported}"
                    )
                }
                .onFailure { err ->
                    settingsFeedbackState.value = SettingsFeedback(
                        message = err.message ?: "Ошибка импорта JSON-пресета",
                        isError = true
                    )
                }
        }
    }

    fun toggleCategoryEnabled(category: CategoryEntity) {
        viewModelScope.launch {
            repository.setCategoryEnabled(category.id, !category.isEnabled)
        }
    }

    fun toggleSourceFeedEnabled(feed: SourceFeedEntity) {
        viewModelScope.launch {
            repository.setSourceFeedEnabled(feed.id, !feed.isEnabled)
        }
    }

    companion object {
        fun provideFactory(
            appContext: Context,
            repository: TechRadarRepository,
            settingsRepository: SettingsRepository,
            geminiApiClient: GeminiApiClient,
            syncRepository: SyncRepository,
            webTopicSearcher: WebTopicSearcher,
            fullArticleLoader: FullArticleLoader,
            smartRecommendationEngine: SmartRecommendationEngine,
            workScheduler: WorkScheduler,
            nichePresetManager: NichePresetManager
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return MainViewModel(
                    appContext = appContext,
                    repository = repository,
                    settingsRepository = settingsRepository,
                    geminiApiClient = geminiApiClient,
                    syncRepository = syncRepository,
                    webTopicSearcher = webTopicSearcher,
                    fullArticleLoader = fullArticleLoader,
                    smartRecommendationEngine = smartRecommendationEngine,
                    workScheduler = workScheduler,
                    nichePresetManager = nichePresetManager
                ) as T
            }
        }
    }
}

private data class StorageControlsSnapshot(
    val cutoffUtcMillis: Long,
    val keepBookmarked: Boolean,
    val isCleaning: Boolean,
    val lastMessage: String?
)

private data class SearchAuxSnapshot(
    val webSearch: WebSearchState,
    val allArticles: List<ArticleEntity>,
    val searchHistory: List<String>,
    val trackedTopics: List<TrackedTopicEntity>
)
