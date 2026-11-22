package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.entity.ArticleEntity
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.SyncBatchEntity
import com.example.data.repository.SyncProgressState
import com.example.data.repository.SyncStep
import com.example.ui.components.ArticleCard
import com.example.ui.components.RadarEmblem
import com.example.ui.components.formatTimestamp
import com.example.ui.components.resolveCategoryIcon
import com.example.ui.viewmodel.FeedAdvancedFilters
import com.example.ui.viewmodel.FeedSection
import com.example.ui.viewmodel.FeedStatusFilter
import com.example.ui.viewmodel.FeedUiState
import kotlin.math.roundToInt

private val feedContentTypeOptions: List<Pair<String?, String>> = listOf(
    null to "Все типы",
    "NEWS" to "Новость",
    "ARTICLE" to "Статья",
    "VIDEO" to "Видео",
    "GUIDE" to "Гайд",
    "BUG_CASE" to "Баг",
    "BOOK" to "Книга"
)

private val syncLimitPresets = listOf(1, 2, 5, 10, 15)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedScreen(
    uiState: FeedUiState,
    syncProgress: SyncProgressState,
    hasApiKey: Boolean,
    selectedModelId: String,
    syncModeLabel: String,
    onSelectSection: (FeedSection) -> Unit,
    onSelectSubcategory: (String?) -> Unit,
    onUpdateFilters: (FeedAdvancedFilters) -> Unit,
    onResetFilters: () -> Unit,
    onArticleClick: (Long) -> Unit,
    onBookmarkClick: (ArticleEntity) -> Unit,
    onDeleteArticle: (ArticleEntity) -> Unit,
    onStartSync: (selectedRootIds: Set<String>, customQuery: String?, maxArticlesCount: Int) -> Unit,
    onDismissSyncBanner: () -> Unit,
    onNavigateToSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val screenBg = MaterialTheme.colorScheme.surfaceContainerLow
    var showSyncSheet by rememberSaveable { mutableStateOf(false) }
    var showFiltersSheet by rememberSaveable { mutableStateOf(false) }
    var articlePendingDelete by remember { mutableStateOf<ArticleEntity?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(screenBg)
    ) {
        TopAppBar(
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    RadarEmblem(size = 28.dp)
                    Column {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "В базе: ${uiState.totalArticlesCount}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            actions = {
                FilledTonalButton(
                    onClick = { showSyncSheet = true },
                    enabled = !syncProgress.isRunning,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier
                        .padding(end = 12.dp)
                        .testTag("sync_button")
                ) {
                    if (syncProgress.isRunning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Sync,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (syncProgress.isRunning) "Сбор…" else stringResource(R.string.action_sync),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1
                    )
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = screenBg
            )
        )

        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (syncProgress.step != SyncStep.IDLE) {
                    item(key = "sync_progress_banner") {
                        SyncProgressBanner(
                            state = syncProgress,
                            onDismiss = onDismissSyncBanner,
                            onOpenSettings = onNavigateToSettings,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                    }
                }

                // 4 primary sections + compact "Фильтры" button + optional subcategories row
                item(key = "filters_header") {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(end = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LazyRow(
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(start = 16.dp, end = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(FeedSection.entries, key = { it.name }) { section ->
                                    val selected = uiState.selectedSection == section
                                    FilterChip(
                                        selected = selected,
                                        onClick = { onSelectSection(section) },
                                        label = {
                                            Text(
                                                text = section.label,
                                                maxLines = 1
                                            )
                                        },
                                        modifier = Modifier.testTag("feed_section_${section.name.lowercase()}")
                                    )
                                }
                            }

                            val activeCount = uiState.filters.activeCount
                            FilterChip(
                                selected = activeCount > 0,
                                onClick = { showFiltersSheet = true },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Tune,
                                        contentDescription = "Открыть фильтры",
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                label = {
                                    Text(
                                        text = if (activeCount > 0) "Фильтры ($activeCount)" else "Фильтры",
                                        maxLines = 1
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer
                                ),
                                modifier = Modifier.testTag("feed_open_filters_button")
                            )
                        }

                        if (uiState.subcategories.isNotEmpty()) {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(uiState.subcategories, key = { it.id }) { sub ->
                                    val selected = uiState.selectedSubcategoryId == sub.id
                                    FilterChip(
                                        selected = selected,
                                        onClick = { onSelectSubcategory(sub.id) },
                                        leadingIcon = if (selected) {
                                            {
                                                Icon(
                                                    imageVector = Icons.Filled.Done,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        } else {
                                            null
                                        },
                                        label = {
                                            Text(
                                                text = sub.title,
                                                maxLines = 1
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                            selectedLeadingIconColor = MaterialTheme.colorScheme.onSecondaryContainer
                                        ),
                                        modifier = Modifier.testTag("sub_category_${sub.id}")
                                    )
                                }
                            }
                        }
                    }
                }

                if (uiState.articles.isEmpty()) {
                    item(key = "empty_feed") {
                        val hasActiveAnyFilter = uiState.filters.activeCount > 0 ||
                            uiState.selectedSection != FeedSection.ALL ||
                            uiState.selectedSubcategoryId != null

                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.surface
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CloudOff,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(36.dp)
                                )
                                Text(
                                    text = "В этой выборке пока пусто",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Сбросьте активные фильтры или нажмите «Обновить», чтобы загрузить свежие материалы.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (hasActiveAnyFilter) {
                                    OutlinedButton(
                                        onClick = {
                                            onSelectSection(FeedSection.ALL)
                                            onResetFilters()
                                        },
                                        modifier = Modifier.testTag("feed_empty_reset_filters")
                                    ) {
                                        Text("Сбросить фильтры")
                                    }
                                }
                            }
                        }
                    }
                } else {
                    items(uiState.articles, key = { it.id }) { article ->
                        ArticleCard(
                            article = article,
                            categoryTitle = uiState.categoryTitleMap[article.categoryId] ?: article.categoryId,
                            onClick = { onArticleClick(article.id) },
                            onBookmarkClick = { onBookmarkClick(article) },
                            onDeleteClick = { articlePendingDelete = article },
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                    }
                }

                item(key = "bottom_spacer") {
                    Spacer(modifier = Modifier.height(6.dp))
                }
            }
        }
    }

    articlePendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { articlePendingDelete = null },
            title = { Text("Удалить статью?") },
            text = {
                Text("«${target.title}» и её локальные изображения будут удалены с устройства.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        articlePendingDelete = null
                        onDeleteArticle(target)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("feed_confirm_delete_article")
                ) {
                    Text("Удалить")
                }
            },
            dismissButton = {
                TextButton(onClick = { articlePendingDelete = null }) {
                    Text("Отмена")
                }
            }
        )
    }

    if (showFiltersSheet) {
        FeedFiltersBottomSheet(
            currentFilters = uiState.filters,
            availableBatches = uiState.availableBatches,
            onDismiss = { showFiltersSheet = false },
            onApply = { updated ->
                onUpdateFilters(updated)
                showFiltersSheet = false
            },
            onReset = {
                onResetFilters()
                showFiltersSheet = false
            }
        )
    }

    if (showSyncSheet) {
        SyncLaunchBottomSheet(
            rootCategories = uiState.rootCategories,
            hasApiKey = hasApiKey,
            selectedModelId = selectedModelId,
            syncModeLabel = syncModeLabel,
            onDismiss = { showSyncSheet = false },
            onOpenSettings = {
                showSyncSheet = false
                onNavigateToSettings()
            },
            onLaunch = { chosenCategories, topicQuery, maxArticles ->
                showSyncSheet = false
                onStartSync(chosenCategories, topicQuery, maxArticles)
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun FeedFiltersBottomSheet(
    currentFilters: FeedAdvancedFilters,
    availableBatches: List<SyncBatchEntity>,
    onDismiss: () -> Unit,
    onApply: (FeedAdvancedFilters) -> Unit,
    onReset: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var draftContentType by remember(currentFilters) { mutableStateOf(currentFilters.contentType) }
    var draftStatus by remember(currentFilters) { mutableStateOf(currentFilters.status) }
    var draftBatchId by remember(currentFilters) { mutableStateOf(currentFilters.batchId) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Фильтры ленты",
                    style = MaterialTheme.typography.titleLarge
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("filters_sheet_close")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Закрыть"
                    )
                }
            }

            // 1. Content Type
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Тип материала",
                    style = MaterialTheme.typography.titleSmall
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    feedContentTypeOptions.forEach { (typeKey, label) ->
                        val selected = draftContentType == typeKey
                        FilterChip(
                            selected = selected,
                            onClick = { draftContentType = typeKey },
                            leadingIcon = if (selected) {
                                {
                                    Icon(
                                        imageVector = Icons.Filled.Done,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            } else {
                                null
                            },
                            label = { Text(label, maxLines = 1) },
                            modifier = Modifier.testTag("filter_type_${typeKey ?: "all"}")
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // 2. Status
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Статус чтения",
                    style = MaterialTheme.typography.titleSmall
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FeedStatusFilter.entries.forEach { status ->
                        val selected = draftStatus == status
                        FilterChip(
                            selected = selected,
                            onClick = { draftStatus = status },
                            leadingIcon = if (selected) {
                                {
                                    Icon(
                                        imageVector = Icons.Filled.Done,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            } else {
                                null
                            },
                            label = { Text(status.label, maxLines = 1) },
                            modifier = Modifier.testTag("filter_status_${status.name.lowercase()}")
                        )
                    }
                }
            }

            // 3. Specific sync batch / date
            if (availableBatches.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Выборка / дата загрузки",
                        style = MaterialTheme.typography.titleSmall
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = draftBatchId == null,
                            onClick = { draftBatchId = null },
                            label = { Text("Все загрузки", maxLines = 1) },
                            modifier = Modifier.testTag("filter_batch_all")
                        )
                        availableBatches.take(8).forEach { batch ->
                            val selected = draftBatchId == batch.id
                            FilterChip(
                                selected = selected,
                                onClick = { draftBatchId = batch.id },
                                label = {
                                    Text(
                                        text = "${formatTimestamp(batch.createdAt)} (+${batch.articlesCount})",
                                        maxLines = 1
                                    )
                                },
                                modifier = Modifier.testTag("filter_batch_${batch.id}")
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onReset,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("filters_sheet_reset")
                ) {
                    Text("Сбросить", maxLines = 1)
                }
                Button(
                    onClick = {
                        onApply(
                            FeedAdvancedFilters(
                                contentType = draftContentType,
                                status = draftStatus,
                                batchId = draftBatchId
                            )
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("filters_sheet_apply")
                ) {
                    Text("Применить", maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun SyncProgressBanner(
    state: SyncProgressState,
    onDismiss: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isError = state.step == SyncStep.FAILED
    val isDone = state.step == SyncStep.COMPLETED
    val containerColor = when {
        isError -> MaterialTheme.colorScheme.errorContainer
        isDone -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.surface
    }
    val contentColor = when {
        isError -> MaterialTheme.colorScheme.onErrorContainer
        isDone -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("sync_progress_banner"),
        shape = MaterialTheme.shapes.large,
        color = containerColor,
        border = BorderStroke(
            width = 1.dp,
            color = if (state.isRunning) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = when {
                            isError -> Icons.Filled.ErrorOutline
                            isDone -> Icons.Filled.CheckCircle
                            else -> Icons.Filled.AutoAwesome
                        },
                        contentDescription = null,
                        tint = if (state.isRunning) MaterialTheme.colorScheme.primary else contentColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = when {
                            isError -> "Синхронизация не удалась"
                            isDone -> state.message.ifBlank { "Готово (+${state.addedCount})" }
                            else -> state.step.label
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (!state.isRunning) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("dismiss_sync_banner")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Скрыть",
                            tint = contentColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            if (state.isRunning) {
                StepBreadcrumbsRow(currentStep = state.step)
                Text(
                    text = state.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primary
                )
            } else if (isError && !state.errorMessage.isNullOrBlank()) {
                Text(
                    text = state.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor
                )
                if (state.errorMessage.contains("API Key", ignoreCase = true) ||
                    state.errorMessage.contains("Ключ", ignoreCase = true)
                ) {
                    TextButton(
                        onClick = onOpenSettings,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text("Открыть настройки")
                    }
                }
            }
        }
    }
}

@Composable
private fun StepBreadcrumbsRow(currentStep: SyncStep) {
    val steps = listOf(
        SyncStep.COLLECTING_SOURCES to "Источники",
        SyncStep.AI_PROCESSING to "ИИ",
        SyncStep.SAVING_MEDIA to "Картинки",
        SyncStep.COMPLETED to "Готово"
    )
    val currentIndex = steps.indexOfFirst { it.first == currentStep }.coerceAtLeast(0)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        steps.forEachIndexed { idx, (_, shortLabel) ->
            val isActive = idx == currentIndex
            val isCompleted = idx < currentIndex
            val pillColor = when {
                isActive -> MaterialTheme.colorScheme.primaryContainer
                isCompleted -> MaterialTheme.colorScheme.secondaryContainer
                else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
            }
            val textColor = when {
                isActive -> MaterialTheme.colorScheme.onPrimaryContainer
                isCompleted -> MaterialTheme.colorScheme.onSecondaryContainer
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = pillColor,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = shortLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = textColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SyncLaunchBottomSheet(
    rootCategories: List<CategoryEntity>,
    hasApiKey: Boolean,
    selectedModelId: String,
    syncModeLabel: String,
    onDismiss: () -> Unit,
    onOpenSettings: () -> Unit,
    onLaunch: (Set<String>, String?, Int) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedCategoryIds by remember(rootCategories) {
        mutableStateOf(
            rootCategories.filter { it.isEnabled }.map { it.id }.toSet()
                .ifEmpty { rootCategories.map { it.id }.toSet() }
        )
    }
    var customTopic by rememberSaveable { mutableStateOf("") }
    var maxArticles by rememberSaveable { mutableIntStateOf(5) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Обновить базу знаний",
                    style = MaterialTheme.typography.titleLarge
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = syncModeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Text(
                text = "Модель: $selectedModelId",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (!hasApiKey) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.errorContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Key,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Сначала добавьте Gemini API Key",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Text(
                                text = "Укажите личный ключ на экране «Настройки», чтобы запустить сбор и перевод статей.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                        OutlinedButton(
                            onClick = onOpenSettings,
                            modifier = Modifier.testTag("sync_sheet_open_settings")
                        ) {
                            Text("Настройки", maxLines = 1)
                        }
                    }
                }
            }

            // Article count limit selector (1..20)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Количество материалов",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            text = "До $maxArticles",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    syncLimitPresets.forEach { preset ->
                        FilterChip(
                            selected = maxArticles == preset,
                            onClick = { maxArticles = preset },
                            label = { Text("$preset", maxLines = 1) },
                            modifier = Modifier.testTag("sync_limit_chip_$preset")
                        )
                    }
                }

                Slider(
                    value = maxArticles.toFloat(),
                    onValueChange = { maxArticles = it.roundToInt().coerceIn(1, 20) },
                    valueRange = 1f..20f,
                    steps = 18,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sync_limit_slider")
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Категории для сбора",
                    style = MaterialTheme.typography.titleSmall
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    rootCategories.forEach { category ->
                        val selected = category.id in selectedCategoryIds
                        FilterChip(
                            selected = selected,
                            onClick = {
                                selectedCategoryIds = if (selected) {
                                    selectedCategoryIds - category.id
                                } else {
                                    selectedCategoryIds + category.id
                                }
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (selected) {
                                        Icons.Filled.Done
                                    } else {
                                        resolveCategoryIcon(category.iconName)
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text(category.title, maxLines = 1) },
                            modifier = Modifier.testTag("sync_cat_${category.id}")
                        )
                    }
                }
            }

            OutlinedTextField(
                value = customTopic,
                onValueChange = { customTopic = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sync_custom_topic_input"),
                label = { Text("Ручной фокус (необязательно)") },
                placeholder = { Text("Например: Kotlin Compose, MCP или новые агенты") },
                singleLine = true,
                shape = MaterialTheme.shapes.medium
            )

            Button(
                onClick = {
                    onLaunch(
                        selectedCategoryIds,
                        customTopic.trim().ifEmpty { null },
                        maxArticles
                    )
                },
                enabled = hasApiKey && selectedCategoryIds.isNotEmpty(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("sync_launch_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Запустить (до $maxArticles)",
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1
                )
            }
        }
    }
}
