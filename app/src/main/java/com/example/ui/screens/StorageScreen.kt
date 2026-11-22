package com.example.ui.screens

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
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DynamicFeed
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.entity.SyncBatchEntity
import com.example.ui.components.formatBytesCompact
import com.example.ui.components.formatBytesMb
import com.example.ui.components.formatTimestamp
import com.example.ui.viewmodel.StorageUiState
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private val russianDateOnlyFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("d MMM yyyy", Locale.forLanguageTag("ru"))

private fun formatUtcDateOnly(utcMillis: Long): String =
    Instant.ofEpochMilli(utcMillis)
        .atZone(ZoneOffset.UTC)
        .toLocalDate()
        .format(russianDateOnlyFormatter)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageScreen(
    uiState: StorageUiState,
    onSelectCutoffDate: (Long) -> Unit,
    onToggleKeepBookmarked: (Boolean) -> Unit,
    onConfirmDeleteBeforeDate: () -> Unit,
    onConfirmDeleteRead: () -> Unit,
    onOpenBatchInFeed: (Long) -> Unit,
    onConfirmDeleteBatch: (Long) -> Unit,
    onDismissMessage: () -> Unit,
    modifier: Modifier = Modifier
) {
    val screenBg = MaterialTheme.colorScheme.surfaceContainerLow

    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var showConfirmDateDelete by rememberSaveable { mutableStateOf(false) }
    var showConfirmReadDelete by rememberSaveable { mutableStateOf(false) }
    var batchPendingDelete by remember { mutableStateOf<SyncBatchEntity?>(null) }

    val formattedCutoffDate = remember(uiState.selectedCutoffDateUtcMillis) {
        formatUtcDateOnly(uiState.selectedCutoffDateUtcMillis)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(screenBg)
    ) {
        TopAppBar(
            title = {
                Column {
                    Text(
                        text = stringResource(R.string.storage_title),
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = "Room SQLite + FTS4 · Офлайн-архив",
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
                if (!uiState.lastCleanupMessage.isNullOrBlank()) {
                    item(key = "cleanup_result_banner") {
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("storage_cleanup_result_banner")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = uiState.lastCleanupMessage,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = onDismissMessage,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .testTag("storage_dismiss_message")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = "Скрыть",
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // 1. Top Statistics Card
                item(key = "stats_overview") {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("storage_stats_card")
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
                                        imageVector = Icons.Filled.Storage,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = "Состояние хранилища",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Text(
                                        text = formatBytesMb(uiState.mediaBytes + uiState.databaseBytes),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                StorageMetricTile(
                                    icon = Icons.Filled.LibraryBooks,
                                    label = "Статей в базе",
                                    value = uiState.articlesCount.toString(),
                                    subLabel = "Избранных: ${uiState.bookmarkedCount}",
                                    modifier = Modifier.weight(1f)
                                )
                                StorageMetricTile(
                                    icon = Icons.Filled.FolderZip,
                                    label = "Батчей",
                                    value = uiState.batches.size.toString(),
                                    subLabel = "Прочитано: ${uiState.readCount}",
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                StorageMetricTile(
                                    icon = Icons.Filled.Image,
                                    label = "Папка media/",
                                    value = formatBytesMb(uiState.mediaBytes),
                                    subLabel = "Обложки и схемы",
                                    modifier = Modifier.weight(1f)
                                )
                                StorageMetricTile(
                                    icon = Icons.Filled.Storage,
                                    label = "База Room",
                                    value = formatBytesMb(uiState.databaseBytes),
                                    subLabel = "SQLite + FTS4",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                // 2. Delete older than selected date + Quick delete read articles
                item(key = "cleanup_controls") {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CleaningServices,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "Удалить всё до выбранной даты",
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { showDatePicker = true },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("storage_pick_date_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.CalendarMonth,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "До $formattedCutoffDate",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Button(
                                    onClick = { showConfirmDateDelete = true },
                                    enabled = !uiState.isCleaning && uiState.dateCleanupPreview.articlesCount > 0,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.error,
                                        contentColor = MaterialTheme.colorScheme.onError
                                    ),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("storage_delete_before_date_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.DeleteOutline,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Удалить", maxLines = 1)
                                }
                            }

                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Будет удалено: ${uiState.dateCleanupPreview.articlesCount} статей (~${formatBytesMb(uiState.dateCleanupPreview.estimatedBytes)})",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = if (uiState.dateCleanupPreview.articlesCount > 0) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier
                                        .padding(horizontal = 12.dp, vertical = 10.dp)
                                        .testTag("storage_date_preview_text")
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Bookmark,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.tertiary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column {
                                        Text(
                                            text = "Не удалять Избранное",
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                        Text(
                                            text = "Сохранит отмеченные закладкой статьи при очистке",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Switch(
                                    checked = uiState.keepBookmarked,
                                    onCheckedChange = onToggleKeepBookmarked,
                                    modifier = Modifier.testTag("storage_keep_bookmarked_switch")
                                )
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            // Quick button: Delete all read articles
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Прочитанные материалы",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = "${uiState.readCleanupPreview.articlesCount} шт. (~${formatBytesMb(uiState.readCleanupPreview.estimatedBytes)})",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                OutlinedButton(
                                    onClick = { showConfirmReadDelete = true },
                                    enabled = !uiState.isCleaning && uiState.readCleanupPreview.articlesCount > 0,
                                    border = BorderStroke(
                                        1.dp,
                                        if (uiState.readCleanupPreview.articlesCount > 0) {
                                            MaterialTheme.colorScheme.error.copy(alpha = 0.6f)
                                        } else {
                                            MaterialTheme.colorScheme.outlineVariant
                                        }
                                    ),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = MaterialTheme.colorScheme.error
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("storage_delete_read_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.MarkEmailRead,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Удалить все прочитанные статьи",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                // 3. Batch history header
                item(key = "batches_header") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "История загрузок (${uiState.batches.size})",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                }

                if (uiState.batches.isEmpty()) {
                    item(key = "empty_batches") {
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "История загрузок пуста. Нажмите «Обновить» на вкладке Лента, чтобы загрузить материалы.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(20.dp)
                            )
                        }
                    }
                } else {
                    items(uiState.batches, key = { it.id }) { batch ->
                        BatchHistoryCard(
                            batch = batch,
                            isBusy = uiState.isCleaning,
                            onOpenInFeed = { onOpenBatchInFeed(batch.id) },
                            onDeleteClick = { batchPendingDelete = batch }
                        )
                    }
                }

                item(key = "bottom_space") {
                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
        }
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = uiState.selectedCutoffDateUtcMillis
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let(onSelectCutoffDate)
                        showDatePicker = false
                    },
                    modifier = Modifier.testTag("date_picker_confirm")
                ) {
                    Text("Выбрать")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDatePicker = false },
                    modifier = Modifier.testTag("date_picker_cancel")
                ) {
                    Text("Отмена")
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    if (showConfirmDateDelete) {
        AlertDialog(
            onDismissRequest = { showConfirmDateDelete = false },
            title = { Text("Удалить статьи до $formattedCutoffDate?") },
            text = {
                val bookmarkNote = if (uiState.keepBookmarked) {
                    "Избранные статьи останутся нетронутыми."
                } else {
                    "Включая избранные статьи."
                }
                Text(
                    "Будет удалено: ${uiState.dateCleanupPreview.articlesCount} статей " +
                        "(~${formatBytesMb(uiState.dateCleanupPreview.estimatedBytes)}) вместе с локальными изображениями. $bookmarkNote"
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmDateDelete = false
                        onConfirmDeleteBeforeDate()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("confirm_delete_before_date")
                ) {
                    Text("Удалить")
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDateDelete = false }) {
                    Text("Отмена")
                }
            }
        )
    }

    if (showConfirmReadDelete) {
        AlertDialog(
            onDismissRequest = { showConfirmReadDelete = false },
            title = { Text("Удалить все прочитанные статьи?") },
            text = {
                val bookmarkNote = if (uiState.keepBookmarked) {
                    "Избранные статьи будут сохранены."
                } else {
                    "Включая избранные прочитанные статьи."
                }
                Text(
                    "Будет удалено: ${uiState.readCleanupPreview.articlesCount} статей " +
                        "(~${formatBytesMb(uiState.readCleanupPreview.estimatedBytes)}) и связанные медиафайлы. $bookmarkNote"
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmReadDelete = false
                        onConfirmDeleteRead()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("confirm_delete_read")
                ) {
                    Text("Удалить")
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmReadDelete = false }) {
                    Text("Отмена")
                }
            }
        )
    }

    batchPendingDelete?.let { batch ->
        AlertDialog(
            onDismissRequest = { batchPendingDelete = null },
            title = { Text("Удалить батч #${batch.id}?") },
            text = {
                Text(
                    "Будут удалены все статьи этой загрузки (${batch.articlesCount} шт.), запись батча и сохранённые обложки/иллюстрации с диска."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val id = batch.id
                        batchPendingDelete = null
                        onConfirmDeleteBatch(id)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("confirm_delete_batch_${batch.id}")
                ) {
                    Text("Удалить батч")
                }
            },
            dismissButton = {
                TextButton(onClick = { batchPendingDelete = null }) {
                    Text("Отмена")
                }
            }
        )
    }
}

@Composable
private fun StorageMetricTile(
    icon: ImageVector,
    label: String,
    value: String,
    subLabel: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            Text(
                text = subLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun BatchHistoryCard(
    batch: SyncBatchEntity,
    isBusy: Boolean,
    onOpenInFeed: () -> Unit,
    onDeleteClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("batch_card_${batch.id}"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = formatTimestamp(batch.createdAt),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = batch.modeUsed,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Text(
                text = "Модель: ${batch.modelUsed}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = "Статей: ${batch.articlesCount} · Медиа: ${formatBytesCompact(batch.mediaBytesSize)} · Батч #${batch.id}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )

            if (!batch.errorMessage.isNullOrBlank()) {
                Text(
                    text = batch.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onOpenInFeed,
                    enabled = !isBusy && batch.articlesCount > 0,
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .testTag("batch_open_in_feed_${batch.id}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.DynamicFeed,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Открыть в ленте",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = onDeleteClick,
                    enabled = !isBusy,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("batch_delete_button_${batch.id}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteOutline,
                        contentDescription = "Удалить батч",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}
