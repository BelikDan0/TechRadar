package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdded
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.local.entity.ArticleEntity
import com.example.data.local.entity.TrackedTopicEntity
import com.example.data.remote.AgentActionDto
import com.example.data.remote.SearchFormatFilter
import com.example.data.remote.SearchFreshnessFilter
import com.example.data.remote.SearchLanguageFilter
import com.example.ui.components.ArticleCard
import com.example.ui.components.contentTypeStyle
import com.example.ui.viewmodel.SearchUiState

private val contentTypeFilters = listOf(
    "NEWS" to "Новость",
    "VIDEO" to "Видео",
    "GUIDE" to "Гайд",
    "BUG_CASE" to "Баг",
    "BOOK" to "Книга",
    "ARTICLE" to "Статья"
)

private val quickWebTopics = listOf(
    "PyTorch гайд",
    "Ссылочные типы C++",
    "Jetpack Compose",
    "ИИ-агенты"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    uiState: SearchUiState,
    hasApiKey: Boolean,
    onQueryChange: (String) -> Unit,
    onSelectContentType: (String?) -> Unit,
    onArticleClick: (Long) -> Unit,
    onBookmarkClick: (ArticleEntity) -> Unit,
    onWebQueryChange: (String) -> Unit,
    onSelectSearchFormat: (SearchFormatFilter) -> Unit,
    onSelectSearchFreshness: (SearchFreshnessFilter) -> Unit,
    onSelectSearchLanguage: (SearchLanguageFilter) -> Unit,
    onRemoveHistoryItem: (String) -> Unit,
    onToggleTrackTopic: (String, SearchFormatFilter) -> Unit,
    onToggleTrackedTopicEnabled: (TrackedTopicEntity) -> Unit,
    onDeleteTrackedTopic: (Long) -> Unit,
    onGenerateAiGuide: (String) -> Unit,
    onClearGuideError: () -> Unit,
    onRunWebSearch: (String?) -> Unit,
    onSaveWebResult: (AgentActionDto) -> Unit,
    onOpenWebResultFull: (AgentActionDto) -> Unit,
    onNavigateToSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val screenBg = MaterialTheme.colorScheme.surfaceContainerLow
    var activeTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Offline FTS4, 1 = Live Web
    val keyboardController = LocalSoftwareKeyboardController.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(screenBg)
    ) {
        TopAppBar(
            title = {
                Column {
                    Text(
                        text = stringResource(R.string.nav_search),
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = if (activeTab == 0) {
                            "Локальный индекс Room FTS4"
                        } else {
                            "Habr · YouTube · DuckDuckGo · HN · Dev.to"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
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
                item(key = "search_mode_tabs") {
                    SingleChoiceSegmentedButtonRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    ) {
                        val tabs = listOf("В базе (офлайн)", "Найти в интернете")
                        tabs.forEachIndexed { idx, label ->
                            SegmentedButton(
                                selected = activeTab == idx,
                                onClick = { activeTab = idx },
                                shape = SegmentedButtonDefaults.itemShape(index = idx, count = tabs.size),
                                colors = SegmentedButtonDefaults.colors(
                                    inactiveContainerColor = MaterialTheme.colorScheme.surface
                                ),
                                modifier = Modifier.testTag("search_tab_$idx")
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                if (activeTab == 0) {
                    // ==================== TAB 1: OFFLINE ROOM FTS4 ====================
                    item(key = "offline_search_bar") {
                        OutlinedTextField(
                            value = uiState.query,
                            onValueChange = onQueryChange,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .testTag("search_input"),
                            placeholder = {
                                Text(
                                    text = stringResource(R.string.search_placeholder),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            },
                            leadingIcon = {
                                Icon(imageVector = Icons.Filled.Search, contentDescription = null)
                            },
                            trailingIcon = {
                                if (uiState.query.isNotEmpty()) {
                                    IconButton(
                                        onClick = { onQueryChange("") },
                                        modifier = Modifier.testTag("search_clear_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Close,
                                            contentDescription = "Очистить поиск"
                                        )
                                    }
                                }
                            },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surface,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surface
                            ),
                            shape = MaterialTheme.shapes.large
                        )
                    }

                    item(key = "type_chips") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(contentTypeFilters, key = { it.first }) { (typeCode, label) ->
                                FilterChip(
                                    selected = uiState.selectedContentType == typeCode,
                                    onClick = { onSelectContentType(typeCode) },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("search_type_${typeCode.lowercase()}")
                                )
                            }
                        }
                    }

                    if (uiState.results.isEmpty()) {
                        item(key = "no_offline_results") {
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
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.TravelExplore,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(36.dp)
                                    )
                                    Text(
                                        text = if (uiState.query.isBlank()) {
                                            stringResource(R.string.search_empty_title)
                                        } else {
                                            stringResource(R.string.search_no_results)
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = stringResource(R.string.search_empty_hint),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    } else {
                        item(key = "offline_results_count") {
                            Text(
                                text = "В локальной базе: ${uiState.results.size}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                        }
                        items(uiState.results, key = { it.id }) { article ->
                            ArticleCard(
                                article = article,
                                categoryTitle = uiState.categoryTitleMap[article.categoryId] ?: article.categoryId,
                                onClick = { onArticleClick(article.id) },
                                onBookmarkClick = { onBookmarkClick(article) },
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                        }
                    }
                } else {
                    // ==================== TAB 2: LIVE FREE WEB & YOUTUBE SEARCH ====================
                    val web = uiState.webSearch
                    val isCurrentQueryTracked = web.query.trim().let { q ->
                        q.isNotEmpty() && uiState.trackedTopics.any { it.query.equals(q, ignoreCase = true) }
                    }

                    if (!hasApiKey) {
                        item(key = "web_missing_key") {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                shape = MaterialTheme.shapes.large,
                                color = MaterialTheme.colorScheme.errorContainer
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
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
                                            text = "Нужен Gemini API Key",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                        Text(
                                            text = "Ключ нужен для отбора материалов, перевода на русский и генерации ИИ-гайдов.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                    }
                                    OutlinedButton(onClick = onNavigateToSettings) {
                                        Text("Настройки")
                                    }
                                }
                            }
                        }
                    }

                    item(key = "web_search_input") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = web.query,
                                onValueChange = onWebQueryChange,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("web_search_input"),
                                placeholder = {
                                    Text(
                                        text = "Например: PyTorch гайд или YouTube Kotlin…",
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                leadingIcon = {
                                    Icon(imageVector = Icons.Filled.Public, contentDescription = null)
                                },
                                trailingIcon = {
                                    if (web.query.isNotEmpty()) {
                                        IconButton(onClick = { onWebQueryChange("") }) {
                                            Icon(
                                                imageVector = Icons.Filled.Close,
                                                contentDescription = "Очистить"
                                            )
                                        }
                                    }
                                },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(
                                    onSearch = {
                                        keyboardController?.hide()
                                        onRunWebSearch(null)
                                    }
                                ),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                                    unfocusedContainerColor = MaterialTheme.colorScheme.surface
                                ),
                                shape = MaterialTheme.shapes.large
                            )

                            Button(
                                onClick = {
                                    keyboardController?.hide()
                                    onRunWebSearch(null)
                                },
                                enabled = hasApiKey && web.query.isNotBlank() && !web.isSearching,
                                modifier = Modifier
                                    .height(54.dp)
                                    .testTag("web_search_submit_button"),
                                shape = MaterialTheme.shapes.large
                            ) {
                                if (web.isSearching) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Text("Найти", maxLines = 1)
                                }
                            }
                        }
                    }

                    // Pre-search compact filter rows: Format, Freshness, Language
                    item(key = "web_pre_search_filters") {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            // Row 1: Format
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                items(SearchFormatFilter.entries, key = { it.name }) { format ->
                                    val selected = web.filters.format == format
                                    FilterChip(
                                        selected = selected,
                                        onClick = { onSelectSearchFormat(format) },
                                        label = { Text(format.label, maxLines = 1) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                        ),
                                        modifier = Modifier.testTag("web_filter_format_${format.name.lowercase()}")
                                    )
                                }
                            }

                            // Row 2: Freshness + Language combined compactly
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                items(SearchFreshnessFilter.entries, key = { "fresh_${it.name}" }) { freshness ->
                                    val selected = web.filters.freshness == freshness
                                    FilterChip(
                                        selected = selected,
                                        onClick = { onSelectSearchFreshness(freshness) },
                                        label = { Text(freshness.label, maxLines = 1) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                                        ),
                                        modifier = Modifier.testTag("web_filter_fresh_${freshness.name.lowercase()}")
                                    )
                                }

                                item(key = "filter_sep") {
                                    Box(
                                        modifier = Modifier
                                            .padding(horizontal = 2.dp)
                                            .width(1.dp)
                                            .height(20.dp)
                                            .background(MaterialTheme.colorScheme.outlineVariant)
                                    )
                                }

                                items(SearchLanguageFilter.entries, key = { "lang_${it.name}" }) { lang ->
                                    val selected = web.filters.language == lang
                                    FilterChip(
                                        selected = selected,
                                        onClick = { onSelectSearchLanguage(lang) },
                                        label = { Text(lang.label, maxLines = 1) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                            selectedLabelColor = MaterialTheme.colorScheme.onTertiaryContainer
                                        ),
                                        modifier = Modifier.testTag("web_filter_lang_${lang.name.lowercase()}")
                                    )
                                }
                            }
                        }
                    }

                    // Track topic + AI Study Guide quick action row when query is entered
                    if (web.query.isNotBlank()) {
                        item(key = "web_topic_actions") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { onToggleTrackTopic(web.query, web.filters.format) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(44.dp)
                                        .testTag("track_topic_button"),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isCurrentQueryTracked) {
                                            Icons.Filled.Check
                                        } else {
                                            Icons.Filled.Radar
                                        },
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (isCurrentQueryTracked) "Отслеживается" else "Отслеживать тему",
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                FilledTonalButton(
                                    onClick = {
                                        keyboardController?.hide()
                                        onGenerateAiGuide(web.query)
                                    },
                                    enabled = hasApiKey && !web.isGeneratingGuide,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(44.dp)
                                        .testTag("generate_ai_guide_button"),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                                ) {
                                    if (web.isGeneratingGuide) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(15.dp),
                                            strokeWidth = 2.dp
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Filled.AutoAwesome,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (web.isGeneratingGuide) "Пишу гайд…" else "Гайд от ИИ",
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    if (web.isGeneratingGuide) {
                        item(key = "web_generating_guide_banner") {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                shape = MaterialTheme.shapes.large,
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "ИИ составляет подробный учебный гайд по теме «${web.query}»…",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                    Text(
                                        text = "С примерами кода, разбором частых ошибок и сохранением в офлайн-базу.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                }
                            }
                        }
                    }

                    if (web.guideErrorMessage != null) {
                        item(key = "web_guide_error") {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                shape = MaterialTheme.shapes.large,
                                color = MaterialTheme.colorScheme.errorContainer
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.ErrorOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = web.guideErrorMessage,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = onClearGuideError,
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Close,
                                            contentDescription = "Скрыть",
                                            tint = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Search history (last 8 queries)
                    if (uiState.searchHistory.isNotEmpty()) {
                        item(key = "web_search_history") {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "Недавние запросы",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 16.dp)
                                )
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    items(uiState.searchHistory, key = { "hist_$it" }) { historyItem ->
                                        InputChip(
                                            selected = false,
                                            onClick = {
                                                onWebQueryChange(historyItem)
                                                if (hasApiKey && !web.isSearching) {
                                                    onRunWebSearch(historyItem)
                                                }
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Filled.History,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            },
                                            trailingIcon = {
                                                Icon(
                                                    imageVector = Icons.Filled.Close,
                                                    contentDescription = "Удалить из истории",
                                                    modifier = Modifier
                                                        .size(16.dp)
                                                        .clickable { onRemoveHistoryItem(historyItem) }
                                                )
                                            },
                                            label = {
                                                Text(
                                                    text = historyItem,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            },
                                            modifier = Modifier.testTag("history_chip_$historyItem")
                                        )
                                    }
                                }
                            }
                        }
                    } else if (!web.hasSearched) {
                        item(key = "web_quick_topics") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(quickWebTopics, key = { it }) { topic ->
                                    SuggestionChip(
                                        onClick = {
                                            onWebQueryChange(topic)
                                            if (hasApiKey && !web.isSearching) {
                                                onRunWebSearch(topic)
                                            }
                                        },
                                        label = { Text(topic) }
                                    )
                                }
                            }
                        }
                    }

                    // Personal tracked topics radar card
                    if (uiState.trackedTopics.isNotEmpty()) {
                        item(key = "tracked_topics_card") {
                            TrackedTopicsCard(
                                topics = uiState.trackedTopics,
                                onTopicClick = { topic ->
                                    onWebQueryChange(topic.query)
                                    val fmt = SearchFormatFilter.entries.firstOrNull { it.name == topic.format }
                                        ?: SearchFormatFilter.ALL
                                    onSelectSearchFormat(fmt)
                                    if (hasApiKey && !web.isSearching) {
                                        onRunWebSearch(topic.query)
                                    }
                                },
                                onToggleEnabled = onToggleTrackedTopicEnabled,
                                onDelete = onDeleteTrackedTopic,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                        }
                    }

                    if (web.isSearching) {
                        item(key = "web_loading") {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                shape = MaterialTheme.shapes.large,
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = "Ищем «${web.query}» (${web.filters.format.label})…",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = "Сканируем выбранные источники (${web.filters.freshness.label}, ${web.filters.language.label}), затем отбираем релевантные материалы и переводим на русский.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                }
                            }
                        }
                    } else if (web.errorMessage != null) {
                        item(key = "web_error") {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                shape = MaterialTheme.shapes.large,
                                color = MaterialTheme.colorScheme.errorContainer
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.ErrorOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = web.errorMessage,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                            }
                        }
                    } else if (web.hasSearched && web.results.isEmpty()) {
                        item(key = "web_empty_results") {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                shape = MaterialTheme.shapes.large,
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.SearchOff,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(36.dp)
                                    )
                                    Text(
                                        text = "По запросу ничего не найдено",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "Ни один из найденных материалов не отвечал точно на «${web.query}». Попробуйте сменить фильтры или сгенерируйте собственный учебный конспект.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Button(
                                        onClick = { onGenerateAiGuide(web.query) },
                                        enabled = hasApiKey && web.query.isNotBlank() && !web.isGeneratingGuide,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("empty_generate_ai_guide_button")
                                    ) {
                                        if (web.isGeneratingGuide) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(18.dp),
                                                strokeWidth = 2.dp
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Filled.AutoAwesome,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = if (web.isGeneratingGuide) {
                                                "Создаём учебный гайд…"
                                            } else {
                                                "Сделать учебный гайд от ИИ по теме"
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    } else if (!web.hasSearched) {
                        item(key = "web_intro_card") {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp),
                                shape = MaterialTheme.shapes.large,
                                color = MaterialTheme.colorScheme.surface
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Public,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(34.dp)
                                    )
                                    Text(
                                        text = "Поиск статей, видео и ИИ-гайдов",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "Настройте фильтры выше и введите любую тему — найдём статьи и YouTube-видео, поставим тему на отслеживание или сгенерируем подробный учебный гайд от ИИ.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    } else {
                        item(key = "web_results_header") {
                            Text(
                                text = "Найдено релевантных материалов: ${web.results.size}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                        }
                        items(web.results, key = { it.sourceUrl }) { action ->
                            val cleanUrl = action.sourceUrl.trim()
                            val savedId = uiState.savedUrlsToIds[cleanUrl]
                            val isSaving = cleanUrl in web.savingUrls
                            WebSearchResultCard(
                                action = action,
                                savedArticleId = savedId,
                                isSaving = isSaving,
                                onSaveClick = { onSaveWebResult(action) },
                                onOpenFullClick = { onOpenWebResultFull(action) },
                                onOpenSavedClick = { id -> onArticleClick(id) },
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackedTopicsCard(
    topics: List<TrackedTopicEntity>,
    onTopicClick: (TrackedTopicEntity) -> Unit,
    onToggleEnabled: (TrackedTopicEntity) -> Unit,
    onDelete: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("tracked_topics_card"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Radar,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Отслеживаемые темы (${topics.count { it.isEnabled }}/${topics.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = "Учитываются при обычной синхронизации «Обновить» на главном экране.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            topics.forEachIndexed { index, topic ->
                if (index > 0) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                }
                val formatLabel = SearchFormatFilter.entries.firstOrNull { it.name == topic.format }?.label ?: "Всё"
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onTopicClick(topic) }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = topic.query,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = if (topic.isEnabled) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Формат: $formatLabel",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = topic.isEnabled,
                        onCheckedChange = { onToggleEnabled(topic) },
                        modifier = Modifier.testTag("tracked_topic_switch_${topic.id}")
                    )
                    IconButton(
                        onClick = { onDelete(topic.id) },
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("tracked_topic_delete_${topic.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = "Удалить тему",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WebSearchResultCard(
    action: AgentActionDto,
    savedArticleId: Long?,
    isSaving: Boolean,
    onSaveClick: () -> Unit,
    onOpenFullClick: () -> Unit,
    onOpenSavedClick: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val badge = contentTypeStyle(action.contentType)
    val isVideo = action.contentType.equals("VIDEO", ignoreCase = true)
    val imageUrl = action.imageUrl?.takeIf { it.startsWith("http") }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (imageUrl != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                ) {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(imageUrl)
                            .crossfade(true)
                            .build(),
                        contentDescription = action.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize()
                    )
                    if (isVideo) {
                        Surface(
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.65f),
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(46.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = "Видео YouTube",
                                    tint = Color.White,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                        action.videoDuration?.takeIf { it.isNotBlank() }?.let { duration ->
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = Color.Black.copy(alpha = 0.78f),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(8.dp)
                            ) {
                                Text(
                                    text = duration,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = badge.containerColor
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = badge.icon,
                                contentDescription = null,
                                tint = badge.contentColor,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = badge.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = badge.contentColor
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    val sourceLabel = action.channelName
                        ?.takeIf { it.isNotBlank() }
                        ?.let { "YouTube · $it" }
                        ?: action.sourceName
                    Text(
                        text = sourceLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Text(
                    text = action.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = action.summaryShort,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (savedArticleId != null) {
                        OutlinedButton(
                            onClick = { onOpenSavedClick(savedArticleId) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.BookmarkAdded,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("В базе", maxLines = 1)
                        }
                    } else {
                        OutlinedButton(
                            onClick = onSaveClick,
                            enabled = !isSaving,
                            modifier = Modifier.weight(1f)
                        ) {
                            if (isSaving) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.SaveAlt,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Сохранить", maxLines = 1)
                        }
                    }

                    FilledTonalButton(
                        onClick = onOpenFullClick,
                        enabled = !isSaving,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = if (isVideo) Icons.Filled.AutoAwesome else Icons.Filled.Download,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isVideo) "ИИ-выжимка" else "Открыть полностью",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
