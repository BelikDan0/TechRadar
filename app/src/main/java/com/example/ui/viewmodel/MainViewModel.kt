package com.example.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.entity.ArticleEntity
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.SourceFeedEntity
import com.example.data.local.entity.SyncBatchEntity
import com.example.data.local.entity.TopicDomainEntity
import com.example.data.local.entity.TrackedTopicEntity
import com.example.data.notifications.NotificationHelper
import com.example.data.notifications.SmartRecommendationEngine
import com.example.data.notifications.WorkScheduler
import com.example.data.preferences.AppSettings
import com.example.data.preferences.ConnectionMode
import com.example.data.preferences.SettingsRepository
import com.example.data.preferences.SyncMode
import com.example.data.preferences.ThemeMode
import com.example.data.presets.NichePresetManager
import com.example.data.remote.AgentActionDto
import com.example.data.remote.FullArticleLoader
import com.example.data.remote.GasPingResult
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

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
    val selectedDomains: List<TopicDomainEntity> = emptyList(),
    val allDomains: List<TopicDomainEntity> = emptyList(),
    val selectedDomainId: String? = null, // null == «Все»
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

data class GasGatewayDiagnosticsState(
    val isPinging: Boolean = false,
    val pingResult: GasPingResult? = null
)

data class SettingsFeedback(
    val message: String,
    val isError: Boolean = false
)

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val selectedDomains: List<TopicDomainEntity> = emptyList(),
    val availableModels: List<GeminiModelInfo> = AppSettings.defaultFallbackModels,
    val diagnostics: ModelDiagnosticsState = ModelDiagnosticsState(),
    val gatewayDiagnostics: GasGatewayDiagnosticsState = GasGatewayDiagnosticsState(),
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

    private val selectedDomainId = MutableStateFlow<String?>(null)
    private val selectedSubcategoryId = MutableStateFlow<String?>(null)
    private val feedFilters = MutableStateFlow(FeedAdvancedFilters())
    private val selectedFavoritesFilter = MutableStateFlow(FavoritesFilter.ALL)

    private val searchQuery = MutableStateFlow("")
    private val selectedSearchContentType = MutableStateFlow<String?>(null)
    private val webSearchState = MutableStateFlow(WebSearchState())

    private val diagnosticsState = MutableStateFlow(ModelDiagnosticsState())
    private val gatewayDiagnosticsState = MutableStateFlow(GasGatewayDiagnosticsState())
    private val settingsFeedbackState = MutableStateFlow<SettingsFeedback?>(null)

    init {
        viewModelScope.launch {
            settingsRepository.ensureDeviceId()
        }
    }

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

    val hasCompletedOnboarding: StateFlow<Boolean?> = settingsRepository.settingsFlow
        .map { it.hasCompletedOnboarding }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null
        )

    val allDomains: StateFlow<List<TopicDomainEntity>> = repository.allDomains
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    private val feedSelectionFlow = combine(
        selectedDomainId,
        selectedSubcategoryId,
        feedFilters
    ) { domainId, subId, filters -> Triple(domainId, subId, filters) }

    val feedUiState: StateFlow<FeedUiState> = combine(
        repository.allArticles,
        repository.allDomains,
        repository.allCategories,
        repository.allBatches,
        feedSelectionFlow
    ) { articles, domains, categories, batches, (domainId, subId, filters) ->
        val selectedDomains = domains.filter { it.isSelected }.ifEmpty { domains.take(1) }
        val activeDomainIds = selectedDomains.map { it.id }.toSet()
        val effectiveDomainId = domainId?.takeIf { it in activeDomainIds }

        val rootCategories = categories.filter { it.parentId == null }
        val categoryMap = categories.associateBy { it.id }
        val categoryTitleMap = categories.associate { it.id to it.title }

        val domainSubcategories = if (effectiveDomainId == null) {
            emptyList()
        } else {
            categories.filter { cat -> cat.domainId == effectiveDomainId && cat.isEnabled }
        }
        val effectiveSubId = subId?.takeIf { id -> domainSubcategories.any { it.id == id } }

        val filtered = articles.filter { article ->
            val matchesDomain = when {
                filters.batchId != null -> true
                effectiveDomainId != null -> article.domainId == effectiveDomainId
                activeDomainIds.isNotEmpty() -> article.domainId in activeDomainIds
                else -> true
            }
            val matchesSubcategory = if (effectiveSubId == null) {
                true
            } else {
                article.categoryId == effectiveSubId ||
                    categoryMap[article.categoryId]?.parentId == effectiveSubId
            }
            val matchesType = filters.contentType == null || article.contentType == filters.contentType
            val matchesBatch = filters.batchId == null || article.batchId == filters.batchId
            val matchesStatus = when (filters.status) {
                FeedStatusFilter.ALL -> true
                FeedStatusFilter.UNREAD -> !article.isRead
                FeedStatusFilter.BOOKMARKED -> article.isBookmarked
                FeedStatusFilter.FULL_LOADED -> article.isFullLoaded
            }
            matchesDomain && matchesSubcategory && matchesType && matchesBatch && matchesStatus
        }

        FeedUiState(
            selectedDomains = selectedDomains,
            allDomains = domains,
            selectedDomainId = effectiveDomainId,
            rootCategories = rootCategories,
            subcategories = domainSubcategories,
            categoryTitleMap = categoryTitleMap,
            selectedSubcategoryId = effectiveSubId,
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
        repository.selectedDomains,
        repository.allCategories,
        repository.allSourceFeeds,
        repository.allTrackedTopics
    ) { selectedDomains, categories, feeds, topics ->
        SettingsEntitiesSnapshot(selectedDomains, categories, feeds, topics)
    }

    val settingsUiState: StateFlow<SettingsUiState> = combine(
        settingsRepository.settingsFlow,
        diagnosticsState,
        gatewayDiagnosticsState,
        settingsEntitiesFlow,
        settingsFeedbackState
    ) { settings, diagnostics, gatewayDiagnostics, entities, feedback ->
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
            selectedDomains = entities.selectedDomains,
            availableModels = models,
            diagnostics = diagnostics,
            gatewayDiagnostics = gatewayDiagnostics,
            categories = entities.categories,
            sourceFeeds = entities.feeds,
            trackedTopics = entities.topics,
            feedback = feedback
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState()
    )

    fun observeArticle(articleId: Long): Flow<ArticleEntity?> =
        repository.observeArticle(articleId)

    fun selectFeedDomain(domainId: String?) {
        selectedDomainId.value = domainId
        selectedSubcategoryId.value = null
    }

    fun saveSelectedDomainsAndCompleteOnboarding(
        selectedIds: Set<String>,
        triggerInitialSync: Boolean
    ) {
        if (selectedIds.isEmpty()) return
        viewModelScope.launch {
            repository.saveSelectedDomains(selectedIds)
            settingsRepository.setHasCompletedOnboarding(true)
            if (selectedDomainId.value != null && selectedDomainId.value !in selectedIds) {
                selectedDomainId.value = null
                selectedSubcategoryId.value = null
            }
            if (!triggerInitialSync) {
                settingsFeedbackState.value = SettingsFeedback("Темы ленты обновлены (${selectedIds.size})")
            } else {
                val settings = settingsRepository.settingsFlow.first()
                if (settings.isSharedServerFeedReady) {
                    syncRepository.runSync(
                        maxArticlesCount = 24,
                        selectedDomainIds = selectedIds
                    )
                }
            }
        }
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
            val settings = settingsRepository.getSettingsWithDeviceId()
            val categories = repository.allCategories.first()
            webTopicSearcher.searchWebByTopic(
                query = query,
                filters = activeFilters,
                connectionConfig = settings.toConnectionConfig(),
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
        selectedDomainId.value = null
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

    fun setConnectionMode(mode: ConnectionMode) {
        viewModelScope.launch {
            settingsRepository.setConnectionMode(mode)
            diagnosticsState.value = diagnosticsState.value.copy(
                pingResult = null,
                modelsError = null
            )
        }
    }

    fun saveGasConfig(webAppUrl: String, appSecret: String) {
        viewModelScope.launch {
            settingsRepository.saveGasConfig(webAppUrl, appSecret)
            gatewayDiagnosticsState.value = gatewayDiagnosticsState.value.copy(pingResult = null)
            diagnosticsState.value = diagnosticsState.value.copy(
                pingResult = null,
                modelsError = null
            )
            settingsFeedbackState.value = SettingsFeedback("Настройки GAS-шлюза сохранены")
        }
    }

    fun pingGasGateway(candidateUrl: String, candidateSecret: String) {
        viewModelScope.launch {
            val cleanUrl = candidateUrl.trim()
            val cleanSecret = candidateSecret.trim()
            val current = settingsRepository.getSettingsWithDeviceId()
            if (cleanUrl != current.gasWebAppUrl.trim() || cleanSecret != current.gasAppSecret.trim()) {
                settingsRepository.saveGasConfig(cleanUrl, cleanSecret)
            }
            gatewayDiagnosticsState.value = GasGatewayDiagnosticsState(
                isPinging = true,
                pingResult = null
            )
            val result = geminiApiClient.pingGateway(
                gasWebAppUrl = cleanUrl,
                gasAppSecret = cleanSecret,
                deviceId = current.deviceId
            )
            gatewayDiagnosticsState.value = GasGatewayDiagnosticsState(
                isPinging = false,
                pingResult = result
            )
        }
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
            val current = settingsRepository.getSettingsWithDeviceId()
            val effectiveKey = candidateApiKey.trim().ifEmpty { current.apiKey }
            if (candidateApiKey.trim().isNotEmpty() && candidateApiKey.trim() != current.apiKey) {
                settingsRepository.saveApiKey(candidateApiKey.trim())
            }
            diagnosticsState.value = diagnosticsState.value.copy(
                isLoadingModels = true,
                modelsError = null,
                modelsStatusMessage = null
            )
            val config = current.toConnectionConfig(overrideApiKey = effectiveKey)
            geminiApiClient.listModels(config)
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
            val current = settingsRepository.getSettingsWithDeviceId()
            val effectiveKey = candidateApiKey.trim().ifEmpty { current.apiKey }
            if (candidateApiKey.trim().isNotEmpty() && candidateApiKey.trim() != current.apiKey) {
                settingsRepository.saveApiKey(candidateApiKey.trim())
            }
            val modelId = current.selectedModelId
            diagnosticsState.value = diagnosticsState.value.copy(
                isPinging = true,
                pingResult = null
            )
            val config = current.toConnectionConfig(overrideApiKey = effectiveKey)
            val result = geminiApiClient.pingModel(config, modelId)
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

    fun setUseSharedServerFeed(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setUseSharedServerFeed(enabled)
            settingsFeedbackState.value = SettingsFeedback(
                if (enabled) {
                    "Включена мгновенная загрузка общей ленты с сервера (без VPN)"
                } else {
                    "Серверная общая лента отключена — используется режим ИИ / RSS"
                }
            )
        }
    }

    fun saveSharedFeedsBaseUrl(url: String) {
        viewModelScope.launch {
            settingsRepository.saveSharedFeedsBaseUrl(url)
            settingsFeedbackState.value = SettingsFeedback("URL общей ленты сохранён")
        }
    }

    fun startSync(
        selectedDomainIds: Set<String>,
        customTopicQuery: String?,
        maxArticlesCount: Int = 10
    ) {
        viewModelScope.launch {
            syncRepository.runSync(
                customTopicQuery = customTopicQuery,
                maxArticlesCount = maxArticlesCount,
                selectedDomainIds = selectedDomainIds
            )
        }
    }

    fun startSharedFeedSync(
        selectedDomainIds: Set<String>,
        maxArticlesCount: Int = 20
    ) {
        viewModelScope.launch {
            syncRepository.syncSharedFeedOnly(
                maxArticlesCount = maxArticlesCount,
                selectedDomainIds = selectedDomainIds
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

private data class SettingsEntitiesSnapshot(
    val selectedDomains: List<TopicDomainEntity>,
    val categories: List<CategoryEntity>,
    val feeds: List<SourceFeedEntity>,
    val topics: List<TrackedTopicEntity>
)
