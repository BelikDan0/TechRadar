package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Interests
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.entity.TopicDomainEntity
import com.example.data.preferences.AppSettings
import com.example.data.preferences.ConnectionMode
import com.example.data.remote.GasPingResult
import com.example.ui.components.parseHexColor
import com.example.ui.components.resolveCategoryIcon
import com.example.ui.viewmodel.GasGatewayDiagnosticsState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MyTopicsSummaryCard(
    selectedDomains: List<TopicDomainEntity>,
    onOpenTopicsPicker: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .clickable(onClick = onOpenTopicsPicker)
            .testTag("settings_my_topics_card"),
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
                        imageVector = Icons.Filled.Interests,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "Мои темы и интересы",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Глобальные направления вашей ленты (${selectedDomains.size})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Изменить темы",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (selectedDomains.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    selectedDomains.forEach { domain ->
                        val accent = parseHexColor(domain.accentColorHex, MaterialTheme.colorScheme.primary)
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = accent.copy(alpha = 0.16f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = resolveCategoryIcon(domain.iconName),
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = domain.title,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SharedServerFeedCard(
    settings: AppSettings,
    onToggleUseSharedServerFeed: (Boolean) -> Unit,
    onSaveSharedFeedsBaseUrl: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboardManager = LocalClipboardManager.current
    var baseUrlDraft by rememberSaveable { mutableStateOf(settings.sharedFeedsBaseUrl) }
    var syncedOnce by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(settings.sharedFeedsBaseUrl) {
        if (!syncedOnce && settings.sharedFeedsBaseUrl.isNotBlank()) {
            baseUrlDraft = settings.sharedFeedsBaseUrl
            syncedOnce = true
        }
    }

    val normalizedDraft = baseUrlDraft.trim().let { if (it.isBlank()) "" else it.trimEnd('/') + "/" }
    val isUrlSaved = normalizedDraft == settings.sharedFeedsBaseUrl.trim()

    Surface(
        modifier = modifier.fillMaxWidth(),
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Bolt,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "Брать общую ленту с сервера",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Мгновенная загрузка JSON-лент по выбранным темам — быстро, без VPN и 0 токенов Gemini",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Switch(
                    checked = settings.useSharedServerFeed,
                    onCheckedChange = onToggleUseSharedServerFeed,
                    modifier = Modifier.testTag("toggle_shared_server_feed")
                )
            }

            AnimatedVisibility(visible = settings.useSharedServerFeed) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = baseUrlDraft,
                        onValueChange = { baseUrlDraft = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("shared_feeds_base_url_input"),
                        label = { Text("Базовый URL JSON-лент (Netlify / GitHub Pages)") },
                        placeholder = { Text(AppSettings.DEFAULT_SHARED_FEEDS_BASE_URL) },
                        singleLine = true,
                        trailingIcon = {
                            IconButton(
                                onClick = {
                                    val pasted = clipboardManager.getText()?.text?.trim().orEmpty()
                                    if (pasted.isNotEmpty()) {
                                        baseUrlDraft = pasted
                                        syncedOnce = true
                                    }
                                },
                                modifier = Modifier.testTag("paste_shared_feeds_url_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ContentPaste,
                                    contentDescription = "Вставить URL лент"
                                )
                            }
                        },
                        shape = MaterialTheme.shapes.medium
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                syncedOnce = true
                                onSaveSharedFeedsBaseUrl(baseUrlDraft)
                            },
                            enabled = !isUrlSaved && baseUrlDraft.trim().startsWith("http"),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("save_shared_feeds_url_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Save,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isUrlSaved) "Сохранено" else "Сохранить URL",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (settings.sharedFeedsBaseUrl.trim() != AppSettings.DEFAULT_SHARED_FEEDS_BASE_URL) {
                            OutlinedButton(
                                onClick = {
                                    baseUrlDraft = AppSettings.DEFAULT_SHARED_FEEDS_BASE_URL
                                    syncedOnce = true
                                    onSaveSharedFeedsBaseUrl(AppSettings.DEFAULT_SHARED_FEEDS_BASE_URL)
                                },
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("reset_shared_feeds_url_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Restore,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("По умолч.", maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectionGatewayCard(
    settings: AppSettings,
    gatewayDiagnostics: GasGatewayDiagnosticsState,
    onSelectConnectionMode: (ConnectionMode) -> Unit,
    onSaveGasConfig: (webAppUrl: String, appSecret: String) -> Unit,
    onPingGateway: (webAppUrl: String, appSecret: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboardManager = LocalClipboardManager.current

    var gasUrlDraft by rememberSaveable { mutableStateOf(settings.gasWebAppUrl) }
    var gasSecretDraft by rememberSaveable { mutableStateOf(settings.gasAppSecret) }
    var syncedFromStore by rememberSaveable { mutableStateOf(false) }
    var isSecretVisible by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(settings.gasWebAppUrl, settings.gasAppSecret) {
        if (!syncedFromStore && (settings.gasWebAppUrl.isNotEmpty() || settings.gasAppSecret.isNotEmpty())) {
            gasUrlDraft = settings.gasWebAppUrl
            gasSecretDraft = settings.gasAppSecret
            syncedFromStore = true
        }
    }

    val isGasConfigSaved = gasUrlDraft.trim() == settings.gasWebAppUrl.trim() &&
        gasSecretDraft.trim() == settings.gasAppSecret.trim()

    Surface(
        modifier = modifier.fillMaxWidth(),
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (settings.connectionMode == ConnectionMode.GAS_PROXY) {
                            Icons.Filled.CloudDone
                        } else {
                            Icons.Filled.Public
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "Подключение (без VPN)",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = settings.connectionMode.subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (settings.isGasGatewayActive) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    }
                ) {
                    Text(
                        text = if (settings.isGasGatewayActive) "Без VPN" else "Прямой",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (settings.isGasGatewayActive) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                ConnectionMode.entries.forEachIndexed { idx, mode ->
                    SegmentedButton(
                        selected = settings.connectionMode == mode,
                        onClick = { onSelectConnectionMode(mode) },
                        shape = SegmentedButtonDefaults.itemShape(idx, ConnectionMode.entries.size),
                        modifier = Modifier.testTag("connection_mode_${mode.name.lowercase()}")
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

            AnimatedVisibility(visible = settings.connectionMode == ConnectionMode.GAS_PROXY) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = gasUrlDraft,
                        onValueChange = { gasUrlDraft = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("gas_web_app_url_input"),
                        label = { Text("URL Google Apps Script") },
                        placeholder = { Text("https://script.google.com/macros/s/.../exec") },
                        singleLine = true,
                        trailingIcon = {
                            IconButton(
                                onClick = {
                                    val pasted = clipboardManager.getText()?.text?.trim().orEmpty()
                                    if (pasted.isNotEmpty()) {
                                        gasUrlDraft = pasted
                                        syncedFromStore = true
                                    }
                                },
                                modifier = Modifier.testTag("paste_gas_url_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ContentPaste,
                                    contentDescription = "Вставить URL"
                                )
                            }
                        },
                        shape = MaterialTheme.shapes.medium
                    )

                    OutlinedTextField(
                        value = gasSecretDraft,
                        onValueChange = { gasSecretDraft = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("gas_app_secret_input"),
                        label = { Text("App Secret (необязательно)") },
                        placeholder = { Text("Секретный токен доступа к GAS") },
                        singleLine = true,
                        visualTransformation = if (isSecretVisible) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = {
                                        val pasted = clipboardManager.getText()?.text?.trim().orEmpty()
                                        if (pasted.isNotEmpty()) {
                                            gasSecretDraft = pasted
                                            syncedFromStore = true
                                        }
                                    },
                                    modifier = Modifier.testTag("paste_gas_secret_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.ContentPaste,
                                        contentDescription = "Вставить App Secret",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { isSecretVisible = !isSecretVisible },
                                    modifier = Modifier.testTag("toggle_gas_secret_visibility")
                                ) {
                                    Icon(
                                        imageVector = if (isSecretVisible) {
                                            Icons.Filled.VisibilityOff
                                        } else {
                                            Icons.Filled.Visibility
                                        },
                                        contentDescription = if (isSecretVisible) "Скрыть" else "Показать"
                                    )
                                }
                            }
                        },
                        shape = MaterialTheme.shapes.medium
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                syncedFromStore = true
                                onSaveGasConfig(gasUrlDraft, gasSecretDraft)
                            },
                            enabled = !isGasConfigSaved,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("save_gas_config_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Save,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isGasConfigSaved) "Сохранено" else "Сохранить",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        FilledTonalButton(
                            onClick = {
                                syncedFromStore = true
                                onPingGateway(gasUrlDraft, gasSecretDraft)
                            },
                            enabled = !gatewayDiagnostics.isPinging && gasUrlDraft.trim().isNotEmpty(),
                            modifier = Modifier
                                .weight(1.15f)
                                .height(48.dp)
                                .testTag("ping_gas_gateway_button")
                        ) {
                            if (gatewayDiagnostics.isPinging) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.NetworkCheck,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Проверить шлюз",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (settings.deviceId.isNotBlank()) {
                        Text(
                            text = "ID устройства (для лимитов прокси): ${settings.deviceId.take(8)}…",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    AnimatedVisibility(visible = gatewayDiagnostics.pingResult != null) {
                        gatewayDiagnostics.pingResult?.let { result ->
                            GasPingResultBanner(result = result)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GasPingResultBanner(result: GasPingResult) {
    val containerColor = if (result.isReachable) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.errorContainer
    }
    val contentColor = if (result.isReachable) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onErrorContainer
    }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = containerColor,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("gas_ping_result_banner")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (result.isReachable) {
                        Icons.Filled.CheckCircle
                    } else {
                        Icons.Filled.ErrorOutline
                    },
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = result.statusBadgeText,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = contentColor
                )
            }
            if (result.details.isNotBlank()) {
                Text(
                    text = result.details,
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor
                )
            }
        }
    }
}
