package com.example.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DynamicFeed
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.outlined.DynamicFeed
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.R
import com.example.ui.navigation.ArticleDetailRoute
import com.example.ui.navigation.FavoritesRoute
import com.example.ui.navigation.FeedRoute
import com.example.ui.navigation.OnboardingTopicsRoute
import com.example.ui.navigation.SearchRoute
import com.example.ui.navigation.SettingsRoute
import com.example.ui.navigation.StorageRoute
import com.example.ui.screens.ArticleDetailScreen
import com.example.ui.screens.FavoritesScreen
import com.example.ui.screens.FeedScreen
import com.example.ui.screens.OnboardingTopicsScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.StorageScreen
import com.example.ui.theme.FavoriteHeartRed
import com.example.ui.viewmodel.MainViewModel

private data class TopLevelDestination(
    val route: Any,
    @StringRes val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
    val useHeartAccent: Boolean = false
)

private val topLevelDestinations = listOf(
    TopLevelDestination(
        route = FeedRoute,
        labelRes = R.string.nav_feed,
        selectedIcon = Icons.Filled.DynamicFeed,
        unselectedIcon = Icons.Outlined.DynamicFeed,
        testTag = "nav_tab_feed"
    ),
    TopLevelDestination(
        route = SearchRoute,
        labelRes = R.string.nav_search,
        selectedIcon = Icons.Filled.Search,
        unselectedIcon = Icons.Outlined.Search,
        testTag = "nav_tab_search"
    ),
    TopLevelDestination(
        route = FavoritesRoute,
        labelRes = R.string.nav_favorites,
        selectedIcon = Icons.Filled.Favorite,
        unselectedIcon = Icons.Outlined.FavoriteBorder,
        testTag = "nav_tab_favorites",
        useHeartAccent = true
    ),
    TopLevelDestination(
        route = StorageRoute,
        labelRes = R.string.nav_storage,
        selectedIcon = Icons.Filled.Storage,
        unselectedIcon = Icons.Outlined.Storage,
        testTag = "nav_tab_storage"
    ),
    TopLevelDestination(
        route = SettingsRoute,
        labelRes = R.string.nav_settings,
        selectedIcon = Icons.Filled.Settings,
        unselectedIcon = Icons.Outlined.Settings,
        testTag = "nav_tab_settings"
    )
)

@Composable
fun TechRadarApp(
    viewModel: MainViewModel,
    pendingOpenArticleId: Long? = null,
    onConsumedPendingArticleId: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val hasCompletedOnboarding by viewModel.hasCompletedOnboarding.collectAsStateWithLifecycle()
    val allDomains by viewModel.allDomains.collectAsStateWithLifecycle()

    if (hasCompletedOnboarding == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
        )
        return
    }

    if (hasCompletedOnboarding == false) {
        OnboardingTopicsScreen(
            domains = allDomains,
            fromSettings = false,
            onSaveAndContinue = { selectedIds ->
                viewModel.saveSelectedDomainsAndCompleteOnboarding(
                    selectedIds = selectedIds,
                    triggerInitialSync = true
                )
            },
            modifier = modifier
        )
        return
    }

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination

    val showTopLevelNav = currentDestination?.let { dest ->
        dest.hasRoute<FeedRoute>() ||
            dest.hasRoute<SearchRoute>() ||
            dest.hasRoute<FavoritesRoute>() ||
            dest.hasRoute<StorageRoute>() ||
            dest.hasRoute<SettingsRoute>()
    } ?: true

    val snackbarHostState = remember { SnackbarHostState() }

    val feedState by viewModel.feedUiState.collectAsStateWithLifecycle()
    val searchState by viewModel.searchUiState.collectAsStateWithLifecycle()
    val favoritesState by viewModel.favoritesUiState.collectAsStateWithLifecycle()
    val storageState by viewModel.storageUiState.collectAsStateWithLifecycle()
    val settingsState by viewModel.settingsUiState.collectAsStateWithLifecycle()
    val syncProgress by viewModel.syncProgressState.collectAsStateWithLifecycle()
    val fullArticleState by viewModel.fullArticleState.collectAsStateWithLifecycle()

    LaunchedEffect(pendingOpenArticleId) {
        if (pendingOpenArticleId != null && pendingOpenArticleId > 0L) {
            navController.navigate(ArticleDetailRoute(pendingOpenArticleId))
            onConsumedPendingArticleId()
        }
    }

    val navigateToTopLevel: (Any) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (showTopLevelNav && !useNavRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 0.dp
                    ) {
                        topLevelDestinations.forEach { dest ->
                            val selected = currentDestination?.hasRoute(dest.route::class) == true
                            val label = stringResource(dest.labelRes)
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateToTopLevel(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = label,
                                        tint = if (selected && dest.useHeartAccent) {
                                            FavoriteHeartRed
                                        } else if (selected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                },
                                label = {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (showTopLevelNav && useNavRail) {
                    NavigationRail(
                        modifier = Modifier.fillMaxHeight(),
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        topLevelDestinations.forEach { dest ->
                            val selected = currentDestination?.hasRoute(dest.route::class) == true
                            val label = stringResource(dest.labelRes)
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToTopLevel(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = label,
                                        tint = if (selected && dest.useHeartAccent) {
                                            FavoriteHeartRed
                                        } else if (selected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                },
                                label = {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1
                                    )
                                },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = FeedRoute,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    composable<FeedRoute> {
                        FeedScreen(
                            uiState = feedState,
                            syncProgress = syncProgress,
                            isSyncReady = settingsState.settings.isSyncReady,
                            hasAiKeyOrGateway = settingsState.settings.isAiReady,
                            isSharedServerFeedReady = settingsState.settings.isSharedServerFeedReady,
                            isGasGatewayActive = settingsState.settings.isGasGatewayActive,
                            selectedModelId = settingsState.settings.selectedModelId,
                            syncModeLabel = settingsState.settings.syncMode.label,
                            onSelectDomain = viewModel::selectFeedDomain,
                            onSelectSubcategory = viewModel::selectSubcategory,
                            onUpdateFilters = viewModel::updateFeedFilters,
                            onResetFilters = viewModel::resetFeedFilters,
                            onArticleClick = { articleId ->
                                navController.navigate(ArticleDetailRoute(articleId))
                            },
                            onBookmarkClick = viewModel::toggleBookmark,
                            onDeleteArticle = { article ->
                                viewModel.deleteSingleArticle(article.id)
                            },
                            onStartSync = viewModel::startSync,
                            onSyncSharedFeed = viewModel::startSharedFeedSync,
                            onDismissSyncBanner = viewModel::dismissSyncBanner,
                            onNavigateToSettings = { navigateToTopLevel(SettingsRoute) }
                        )
                    }

                    composable<SearchRoute> {
                        SearchScreen(
                            uiState = searchState,
                            hasApiKey = settingsState.settings.isAiReady,
                            onQueryChange = viewModel::updateSearchQuery,
                            onSelectContentType = viewModel::selectSearchContentType,
                            onArticleClick = { articleId ->
                                navController.navigate(ArticleDetailRoute(articleId))
                            },
                            onBookmarkClick = viewModel::toggleBookmark,
                            onWebQueryChange = viewModel::updateWebSearchQuery,
                            onSelectSearchFormat = viewModel::updateSearchFormat,
                            onSelectSearchFreshness = viewModel::updateSearchFreshness,
                            onSelectSearchLanguage = viewModel::updateSearchLanguage,
                            onRemoveHistoryItem = viewModel::removeSearchHistoryItem,
                            onToggleTrackTopic = viewModel::toggleTrackTopic,
                            onToggleTrackedTopicEnabled = viewModel::toggleTrackedTopicEnabled,
                            onDeleteTrackedTopic = viewModel::deleteTrackedTopic,
                            onGenerateAiGuide = { topicQuery ->
                                viewModel.generateAiStudyGuide(topicQuery) { articleId ->
                                    navController.navigate(ArticleDetailRoute(articleId))
                                }
                            },
                            onClearGuideError = viewModel::clearGuideError,
                            onRunWebSearch = viewModel::runWebTopicSearch,
                            onSaveWebResult = viewModel::saveWebResultToLibrary,
                            onOpenWebResultFull = { action ->
                                viewModel.openWebResultFull(action) { articleId ->
                                    navController.navigate(ArticleDetailRoute(articleId))
                                }
                            },
                            onNavigateToSettings = { navigateToTopLevel(SettingsRoute) }
                        )
                    }

                    composable<FavoritesRoute> {
                        FavoritesScreen(
                            uiState = favoritesState,
                            onSelectFilter = viewModel::selectFavoritesFilter,
                            onArticleClick = { articleId ->
                                navController.navigate(ArticleDetailRoute(articleId))
                            },
                            onToggleFavorite = viewModel::toggleBookmark,
                            onDeleteArticle = { article ->
                                viewModel.deleteSingleArticle(article.id)
                            }
                        )
                    }

                    composable<StorageRoute> {
                        StorageScreen(
                            uiState = storageState,
                            onSelectCutoffDate = viewModel::setCleanupCutoffDate,
                            onToggleKeepBookmarked = viewModel::setCleanupKeepBookmarked,
                            onConfirmDeleteBeforeDate = viewModel::deleteArticlesBeforeSelectedDate,
                            onConfirmDeleteRead = viewModel::deleteAllReadArticles,
                            onOpenBatchInFeed = { batchId ->
                                viewModel.openBatchInFeed(batchId)
                                navigateToTopLevel(FeedRoute)
                            },
                            onConfirmDeleteBatch = viewModel::deleteBatch,
                            onDismissMessage = viewModel::clearStorageMessage
                        )
                    }

                    composable<SettingsRoute> {
                        SettingsScreen(
                            uiState = settingsState,
                            onOpenTopicsPicker = {
                                navController.navigate(OnboardingTopicsRoute(fromSettings = true))
                            },
                            onToggleUseSharedServerFeed = viewModel::setUseSharedServerFeed,
                            onSaveSharedFeedsBaseUrl = viewModel::saveSharedFeedsBaseUrl,
                            onSelectConnectionMode = viewModel::setConnectionMode,
                            onSaveGasConfig = viewModel::saveGasConfig,
                            onPingGateway = viewModel::pingGasGateway,
                            onSaveApiKey = viewModel::saveApiKey,
                            onSelectModel = viewModel::selectModel,
                            onRefreshModels = viewModel::refreshModels,
                            onPingModel = viewModel::pingSelectedModel,
                            onSelectSyncMode = viewModel::setSyncMode,
                            onToggleAllowSubcategories = viewModel::setAllowAiSubcategories,
                            onSelectTheme = viewModel::setThemeMode,
                            onToggleNotifications = viewModel::setNotificationsEnabled,
                            onSelectNotificationIntervalDays = viewModel::setNotificationIntervalDays,
                            onSendTestNotification = viewModel::sendTestNotification,
                            onToggleAutoSyncWifi = viewModel::setAutoSyncWifiEnabled,
                            onSelectAutoSyncIntervalDays = viewModel::setAutoSyncIntervalDays,
                            onToggleSourceFeed = viewModel::toggleSourceFeedEnabled,
                            onAddSourceFeed = viewModel::addCustomSourceFeed,
                            onDeleteSourceFeed = viewModel::deleteSourceFeed,
                            onToggleCategory = viewModel::toggleCategoryEnabled,
                            onAddCategory = { title, hint -> viewModel.addCustomCategory(title, hint) },
                            onDeleteCategory = viewModel::deleteCustomCategory,
                            onAddTrackedTopic = viewModel::addTrackedTopicFromSettings,
                            onToggleTrackedTopic = viewModel::toggleTrackedTopicEnabled,
                            onDeleteTrackedTopic = viewModel::deleteTrackedTopic,
                            onBuildPresetJson = viewModel::buildPresetExportJson,
                            onPresetExportResult = viewModel::notifyPresetExportResult,
                            onImportPresetJson = viewModel::importPresetJson,
                            onDismissFeedback = viewModel::clearSettingsFeedback
                        )
                    }

                    composable<OnboardingTopicsRoute> { entry ->
                        val route = entry.toRoute<OnboardingTopicsRoute>()
                        OnboardingTopicsScreen(
                            domains = allDomains,
                            fromSettings = route.fromSettings,
                            onSaveAndContinue = { selectedIds ->
                                viewModel.saveSelectedDomainsAndCompleteOnboarding(
                                    selectedIds = selectedIds,
                                    triggerInitialSync = false
                                )
                                navController.popBackStack()
                            },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable<ArticleDetailRoute> { entry ->
                        val route = entry.toRoute<ArticleDetailRoute>()
                        val articleFlow = remember(route.articleId) {
                            viewModel.observeArticle(route.articleId)
                        }
                        val article by articleFlow.collectAsStateWithLifecycle(initialValue = null)
                        val categoryTitle = article?.let {
                            feedState.categoryTitleMap[it.categoryId] ?: it.categoryId
                        } ?: "Статья"

                        ArticleDetailScreen(
                            article = article,
                            categoryTitle = categoryTitle,
                            fullArticleState = fullArticleState,
                            onBack = { navController.popBackStack() },
                            onBookmarkClick = viewModel::toggleBookmark,
                            onToggleReadClick = viewModel::toggleRead,
                            onMarkOpenedAsRead = viewModel::markArticleAsRead,
                            onLoadFullArticle = viewModel::loadFullArticle,
                            onClearFullArticleBanner = viewModel::clearFullArticleBanner,
                            onDeleteClick = { target ->
                                viewModel.deleteSingleArticle(target.id) {
                                    navController.popBackStack()
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}
