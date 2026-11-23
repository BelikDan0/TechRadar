package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RssFeed
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.SourceFeedEntity
import com.example.data.local.entity.TrackedTopicEntity
import com.example.data.preferences.ConnectionMode
import com.example.data.preferences.SyncMode
import com.example.data.preferences.ThemeMode
import com.example.data.remote.GeminiPingResult
import com.example.data.remote.SearchFormatFilter
import com.example.ui.components.resolveCategoryIcon
import com.example.ui.viewmodel.SettingsUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    uiState: SettingsUiState,
    onOpenTopicsPicker: () -> Unit,
    onToggleUseSharedServerFeed: (Boolean) -> Unit,
    onSaveSharedFeedsBaseUrl: (String) -> Unit,
    onSelectConnectionMode: (ConnectionMode) -> Unit,
    onSaveGasConfig: (webAppUrl: String, appSecret: String) -> Unit,
    onPingGateway: (webAppUrl: String, appSecret: String) -> Unit,
    onSaveApiKey: (String) -> Unit,
    onSelectModel: (String) -> Unit,
    onRefreshModels: (String) -> Unit,
    onPingModel: (String) -> Unit,
    onSelectSyncMode: (SyncMode) -> Unit,
    onToggleAllowSubcategories: (Boolean) -> Unit,
    onSelectTheme: (ThemeMode) -> Unit,
    onToggleNotifications: (Boolean) -> Unit,
    onSelectNotificationIntervalDays: (Int) -> Unit,
    onSendTestNotification: () -> Unit,
    onToggleAutoSyncWifi: (Boolean) -> Unit,
    onSelectAutoSyncIntervalDays: (Int) -> Unit,
    onToggleSourceFeed: (SourceFeedEntity) -> Unit,
    onAddSourceFeed: (name: String, url: String, categoryId: String) -> Unit,
    onDeleteSourceFeed: (Long) -> Unit,
    onToggleCategory: (CategoryEntity) -> Unit,
    onAddCategory: (title: String, promptHint: String) -> Unit,
    onDeleteCategory: (String) -> Unit,
    onAddTrackedTopic: (query: String, format: SearchFormatFilter) -> Unit,
    onToggleTrackedTopic: (TrackedTopicEntity) -> Unit,
    onDeleteTrackedTopic: (Long) -> Unit,
    onBuildPresetJson: suspend () -> String,
    onPresetExportResult: (Boolean, String?) -> Unit,
    onImportPresetJson: (String) -> Unit,
    onDismissFeedback: () -> Unit,
    modifier: Modifier = Modifier
) {
    val screenBg = MaterialTheme.colorScheme.surfaceContainerLow
    val clipboardManager = LocalClipboardManager.current
    val rootCategories = remember(uiState.categories) {
        uiState.categories.filter { it.parentId == null }
    }

    var apiKeyDraft by rememberSaveable { mutableStateOf(uiState.settings.apiKey) }
    var keySyncedOnce by rememberSaveable { mutableStateOf(false) }
    var isKeyVisible by rememberSaveable { mutableStateOf(false) }
    var modelsMenuExpanded by remember { mutableStateOf(false) }
    var showAddCategoryDialog by rememberSaveable { mutableStateOf(false) }
    var showAddTopicDialog by rememberSaveable { mutableStateOf(false) }
    var showAddFeedDialog by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(uiState.settings.apiKey) {
        if (!keySyncedOnce && uiState.settings.apiKey.isNotEmpty()) {
            apiKeyDraft = uiState.settings.apiKey
            keySyncedOnce = true
        }
    }

    val isKeySaved = uiState.settings.apiKey.isNotBlank() &&
        apiKeyDraft.trim() == uiState.settings.apiKey

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(screenBg)
    ) {
        TopAppBar(
            title = {
                Column {
                    Text(
                        text = stringResource(R.string.settings_title),
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = "GAS-шлюз · Gemini API · Источники",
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
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                uiState.feedback?.let { feedback ->
                    item(key = "settings_feedback_banner") {
                        SettingsFeedbackBanner(
                            feedback = feedback,
                            onDismiss = onDismissFeedback
                        )
                    }
                }

                // 0. My Topics & Interests (Global Domains)
                item(key = "my_topics_section") {
                    MyTopicsSummaryCard(
                        selectedDomains = uiState.selectedDomains,
                        onOpenTopicsPicker = onOpenTopicsPicker
                    )
                }

                // 0.1 Instant Shared Server Feed (Netlify / GitHub Pages, no VPN, 0 tokens)
                item(key = "shared_server_feed_section") {
                    SharedServerFeedCard(
                        settings = uiState.settings,
                        onToggleUseSharedServerFeed = onToggleUseSharedServerFeed,
                        onSaveSharedFeedsBaseUrl = onSaveSharedFeedsBaseUrl
                    )
                }

                // 0.2 Connection Gateway (No VPN / GAS Proxy)
                item(key = "connection_gateway_section") {
                    ConnectionGatewayCard(
                        settings = uiState.settings,
                        gatewayDiagnostics = uiState.gatewayDiagnostics,
                        onSelectConnectionMode = onSelectConnectionMode,
                        onSaveGasConfig = onSaveGasConfig,
                        onPingGateway = onPingGateway
                    )
                }

                // 1. Gemini API Key Card
                item(key = "api_key_section") {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Key,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = "Gemini API Key",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                }

                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (uiState.settings.apiKey.isNotBlank()) {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Lock,
                                            contentDescription = null,
                                            tint = if (uiState.settings.apiKey.isNotBlank()) {
                                                MaterialTheme.colorScheme.onSecondaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Text(
                                            text = if (uiState.settings.apiKey.isNotBlank()) {
                                                "Зашифрован"
                                            } else {
                                                "Не задан"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (uiState.settings.apiKey.isNotBlank()) {
                                                MaterialTheme.colorScheme.onSecondaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = apiKeyDraft,
                                onValueChange = { apiKeyDraft = it },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("gemini_api_key_input"),
                                label = { Text("Личный ключ Google AI Studio") },
                                placeholder = { Text("AIza...") },
                                singleLine = true,
                                visualTransformation = if (isKeyVisible) {
                                    VisualTransformation.None
                                } else {
                                    PasswordVisualTransformation()
                                },
                                trailingIcon = {
                                    IconButton(
                                        onClick = { isKeyVisible = !isKeyVisible },
                                        modifier = Modifier.testTag("toggle_api_key_visibility")
                                    ) {
                                        Icon(
                                            imageVector = if (isKeyVisible) {
                                                Icons.Filled.VisibilityOff
                                            } else {
                                                Icons.Filled.Visibility
                                            },
                                            contentDescription = if (isKeyVisible) {
                                                "Скрыть ключ"
                                            } else {
                                                "Показать ключ"
                                            }
                                        )
                                    }
                                },
                                shape = MaterialTheme.shapes.medium
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        val pasted = clipboardManager.getText()?.text?.trim().orEmpty()
                                        if (pasted.isNotEmpty()) {
                                            apiKeyDraft = pasted
                                            keySyncedOnce = true
                                            onSaveApiKey(pasted)
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("paste_api_key_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.ContentPaste,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Вставить",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Button(
                                    onClick = {
                                        keySyncedOnce = true
                                        onSaveApiKey(apiKeyDraft)
                                    },
                                    enabled = !isKeySaved,
                                    modifier = Modifier.testTag("save_api_key_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Save,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (isKeySaved) "Сохранён" else "Сохранить",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Text(
                                text = "Хранится локально в DataStore + Android Keystore и не передаётся третьим сервисам.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // 2. Model Selection & Ping Diagnostics Card
                item(key = "model_ping_section") {
                    val diagnostics = uiState.diagnostics
                    val selectedModelObj = uiState.availableModels.find {
                        it.id == uiState.settings.selectedModelId
                    }

                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AutoAwesome,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column {
                                    Text(
                                        text = "Модель ИИ и диагностика",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = if (uiState.settings.isGasGatewayActive) {
                                            "Через GAS-шлюз (без VPN)"
                                        } else {
                                            "Прямой REST-запрос к Gemini API v1beta"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            ExposedDropdownMenuBox(
                                expanded = modelsMenuExpanded,
                                onExpandedChange = { modelsMenuExpanded = !modelsMenuExpanded }
                            ) {
                                OutlinedTextField(
                                    value = selectedModelObj?.let { "${it.id}" }
                                        ?: uiState.settings.selectedModelId,
                                    onValueChange = {},
                                    readOnly = true,
                                    label = { Text("Выбранная модель") },
                                    supportingText = selectedModelObj?.displayName?.takeIf {
                                        it != selectedModelObj.id
                                    }?.let { name ->
                                        { Text(name) }
                                    },
                                    trailingIcon = {
                                        ExposedDropdownMenuDefaults.TrailingIcon(
                                            expanded = modelsMenuExpanded
                                        )
                                    },
                                    modifier = Modifier
                                        .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                        .fillMaxWidth()
                                        .testTag("model_selector_field"),
                                    shape = MaterialTheme.shapes.medium
                                )

                                ExposedDropdownMenu(
                                    expanded = modelsMenuExpanded,
                                    onDismissRequest = { modelsMenuExpanded = false }
                                ) {
                                    uiState.availableModels.forEach { model ->
                                        val isCurrent = model.id == uiState.settings.selectedModelId
                                        DropdownMenuItem(
                                            text = {
                                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        Text(
                                                            text = model.id,
                                                            style = MaterialTheme.typography.titleSmall,
                                                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                                            color = if (isCurrent) {
                                                                MaterialTheme.colorScheme.primary
                                                            } else {
                                                                MaterialTheme.colorScheme.onSurface
                                                            }
                                                        )
                                                        if (model.isRecommended) {
                                                            Surface(
                                                                shape = RoundedCornerShape(4.dp),
                                                                color = MaterialTheme.colorScheme.primaryContainer
                                                            ) {
                                                                Text(
                                                                    text = "Рек.",
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                                )
                                                            }
                                                        }
                                                    }
                                                    val tokenHint = model.inputTokenLimit?.let { limit ->
                                                        val formatted = if (limit >= 1_000_000) "${limit / 1_000_000}M" else "${limit / 1_000}K"
                                                        "${model.displayName} · контекст $formatted"
                                                    } ?: model.displayName
                                                    Text(
                                                        text = tokenHint,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            },
                                            onClick = {
                                                onSelectModel(model.id)
                                                modelsMenuExpanded = false
                                            },
                                            modifier = Modifier.testTag("model_option_${model.id}")
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { onRefreshModels(apiKeyDraft) },
                                    enabled = !diagnostics.isLoadingModels && !diagnostics.isPinging,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("refresh_models_button")
                                ) {
                                    if (diagnostics.isLoadingModels) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Filled.Refresh,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Модели",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                FilledTonalButton(
                                    onClick = { onPingModel(apiKeyDraft) },
                                    enabled = !diagnostics.isPinging && !diagnostics.isLoadingModels,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("ping_model_button")
                                ) {
                                    if (diagnostics.isPinging) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Filled.Speed,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Пинг",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            AnimatedVisibility(visible = diagnostics.modelsStatusMessage != null) {
                                diagnostics.modelsStatusMessage?.let { msg ->
                                    Text(
                                        text = msg,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }
                            }

                            AnimatedVisibility(visible = diagnostics.modelsError != null) {
                                diagnostics.modelsError?.let { err ->
                                    Surface(
                                        shape = MaterialTheme.shapes.medium,
                                        color = MaterialTheme.colorScheme.errorContainer
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(12.dp),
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
                                                text = err,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onErrorContainer
                                            )
                                        }
                                    }
                                }
                            }

                            AnimatedVisibility(visible = diagnostics.pingResult != null) {
                                diagnostics.pingResult?.let { result ->
                                    PingResultBanner(result = result)
                                }
                            }
                        }
                    }
                }

                // 3. Sync Mode & AI Rules Card
                item(key = "sync_mode_section") {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "Режим сбора материалов",
                                style = MaterialTheme.typography.titleMedium
                            )

                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                SyncMode.entries.forEachIndexed { index, mode ->
                                    SegmentedButton(
                                        selected = uiState.settings.syncMode == mode,
                                        onClick = { onSelectSyncMode(mode) },
                                        shape = SegmentedButtonDefaults.itemShape(
                                            index = index,
                                            count = SyncMode.entries.size
                                        ),
                                        modifier = Modifier.testTag("sync_mode_${mode.name.lowercase()}")
                                    ) {
                                        Text(
                                            text = mode.label,
                                            style = MaterialTheme.typography.labelLarge,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            Text(
                                text = uiState.settings.syncMode.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 12.dp)
                                ) {
                                    Text(
                                        text = "Автосоздание подкатегорий",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = "Разрешить ИИ добавлять новые подкатегории (SUGGEST_SUBCATEGORY)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = uiState.settings.allowAiSubcategories,
                                    onCheckedChange = onToggleAllowSubcategories,
                                    modifier = Modifier.testTag("toggle_ai_subcategories")
                                )
                            }
                        }
                    }
                }

                // 4. Theme Card
                item(key = "theme_section") {
                    Surface(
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
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DarkMode,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "Тема оформления",
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                ThemeMode.entries.forEachIndexed { index, mode ->
                                    SegmentedButton(
                                        selected = uiState.settings.themeMode == mode,
                                        onClick = { onSelectTheme(mode) },
                                        shape = SegmentedButtonDefaults.itemShape(
                                            index = index,
                                            count = ThemeMode.entries.size
                                        ),
                                        modifier = Modifier.testTag("theme_mode_${mode.name.lowercase()}")
                                    ) {
                                        Text(
                                            text = mode.label,
                                            style = MaterialTheme.typography.labelLarge,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 4.5 Smart Local Notifications & Wi-Fi Auto-Sync
                item(key = "smart_notifications_section") {
                    SmartNotificationsAndAutoSyncCard(
                        settings = uiState.settings,
                        onToggleNotifications = onToggleNotifications,
                        onSelectNotificationIntervalDays = onSelectNotificationIntervalDays,
                        onSendTestNotification = onSendTestNotification,
                        onToggleAutoSyncWifi = onToggleAutoSyncWifi,
                        onSelectAutoSyncIntervalDays = onSelectAutoSyncIntervalDays
                    )
                }

                // 5. Niche Constructor & JSON Presets Export / Import
                item(key = "niche_preset_export_import") {
                    NichePresetExportImportCard(
                        onBuildPresetJson = onBuildPresetJson,
                        onExportFinished = onPresetExportResult,
                        onImportPresetJson = onImportPresetJson
                    )
                }

                // 6. Tracked Topics Radar Management
                item(key = "tracked_topics_header") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Radar,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Отслеживаемые темы (${uiState.trackedTopics.size})",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        FilledTonalButton(
                            onClick = { showAddTopicDialog = true },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("settings_add_topic_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Тема", maxLines = 1)
                        }
                    }
                }

                if (uiState.trackedTopics.isEmpty()) {
                    item(key = "tracked_topics_empty") {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Text(
                                text = "Пока нет отслеживаемых тем. Добавьте тему здесь или на экране «Поиск» — радар будет учитывать её при каждом обновлении.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp)
                            )
                        }
                    }
                } else {
                    items(uiState.trackedTopics, key = { "topic_${it.id}" }) { topic ->
                        val fmtLabel = SearchFormatFilter.entries.firstOrNull { it.name == topic.format }?.label ?: "Всё"
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = topic.query,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "Формат: $fmtLabel",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = topic.isEnabled,
                                    onCheckedChange = { onToggleTrackedTopic(topic) }
                                )
                                IconButton(
                                    onClick = { onDeleteTrackedTopic(topic.id) },
                                    modifier = Modifier.size(40.dp)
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

                // 7. RSS & YouTube Sources section
                item(key = "feeds_header") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.RssFeed,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "RSS и YouTube-источники (${uiState.sourceFeeds.size})",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        FilledTonalButton(
                            onClick = { showAddFeedDialog = true },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("settings_add_feed_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Источник", maxLines = 1)
                        }
                    }
                }

                items(uiState.sourceFeeds, key = { "feed_${it.id}" }) { feed ->
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 4.dp)
                            ) {
                                Text(
                                    text = feed.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = feed.url,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Switch(
                                checked = feed.isEnabled,
                                onCheckedChange = { onToggleSourceFeed(feed) },
                                modifier = Modifier.testTag("feed_switch_${feed.id}")
                            )
                            IconButton(
                                onClick = { onDeleteSourceFeed(feed.id) },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DeleteOutline,
                                    contentDescription = "Удалить источник",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                // 8. Categories section
                item(key = "categories_header") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Category,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Категории (${uiState.categories.size})",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        FilledTonalButton(
                            onClick = { showAddCategoryDialog = true },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("settings_add_category_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Ниша", maxLines = 1)
                        }
                    }
                }

                items(rootCategories, key = { "cat_${it.id}" }) { root ->
                    val subs = uiState.categories.filter { it.parentId == root.id }
                    val isBuiltIn = root.id in setOf("ai_news", "tech_news", "dev_articles", "books_longreads")
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = resolveCategoryIcon(root.iconName),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column {
                                    Text(
                                        text = root.title,
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    val subLine = subs.joinToString(" · ") { it.title }
                                        .ifBlank { root.searchPromptHint }
                                    Text(
                                        text = subLine,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Switch(
                                checked = root.isEnabled,
                                onCheckedChange = { onToggleCategory(root) },
                                modifier = Modifier.testTag("category_switch_${root.id}")
                            )
                            if (!isBuiltIn) {
                                IconButton(
                                    onClick = { onDeleteCategory(root.id) },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.DeleteOutline,
                                        contentDescription = "Удалить категорию",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                item(key = "bottom_space") {
                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
        }
    }

    if (showAddCategoryDialog) {
        AddCustomCategoryDialog(
            onDismiss = { showAddCategoryDialog = false },
            onConfirm = { title, hint ->
                showAddCategoryDialog = false
                onAddCategory(title, hint)
            }
        )
    }

    if (showAddTopicDialog) {
        AddTrackedTopicDialog(
            onDismiss = { showAddTopicDialog = false },
            onConfirm = { query, format ->
                showAddTopicDialog = false
                onAddTrackedTopic(query, format)
            }
        )
    }

    if (showAddFeedDialog) {
        AddSourceFeedDialog(
            rootCategories = rootCategories,
            onDismiss = { showAddFeedDialog = false },
            onConfirm = { name, url, catId ->
                showAddFeedDialog = false
                onAddSourceFeed(name, url, catId)
            }
        )
    }
}

@Composable
private fun PingResultBanner(result: GeminiPingResult) {
    val (containerColor, contentColor, icon) = when {
        !result.isReachable -> Triple(
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
            Icons.Filled.ErrorOutline
        )
        result.groundingSupported -> Triple(
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
            Icons.Filled.CheckCircle
        )
        else -> Triple(
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
            Icons.Filled.WarningAmber
        )
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ping_result_banner"),
        shape = MaterialTheme.shapes.medium,
        color = containerColor
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(20.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = result.statusBadgeText,
                    style = MaterialTheme.typography.labelLarge,
                    color = contentColor
                )
                Text(
                    text = result.details,
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor.copy(alpha = 0.9f)
                )
            }
        }
    }
}
