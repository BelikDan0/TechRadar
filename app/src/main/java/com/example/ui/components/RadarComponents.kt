package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Architecture
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Balance
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.BusinessCenter
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.CurrencyBitcoin
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.HistoryEdu
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.local.entity.ArticleEntity
import com.example.ui.theme.FavoriteHeartRed
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val sharedJson = Json { ignoreUnknownKeys = true }

fun decodeStringList(jsonString: String): List<String> =
    runCatching { sharedJson.decodeFromString<List<String>>(jsonString) }.getOrDefault(emptyList())

private val russianDateFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.forLanguageTag("ru"))

fun formatTimestamp(epochMillis: Long): String =
    Instant.ofEpochMilli(epochMillis)
        .atZone(ZoneId.systemDefault())
        .format(russianDateFormatter)

fun formatBytesMb(bytes: Long): String {
    val mb = bytes.coerceAtLeast(0L) / (1024.0 * 1024.0)
    return String.format(Locale.US, "%.2f МБ", mb)
}

fun formatBytesCompact(bytes: Long): String {
    val safe = bytes.coerceAtLeast(0L)
    val mb = safe / (1024.0 * 1024.0)
    return if (mb >= 0.1) {
        String.format(Locale.US, "%.1f МБ", mb)
    } else {
        "${safe / 1024L} КБ"
    }
}

fun resolveCategoryIcon(iconName: String): ImageVector = when (iconName) {
    "AutoAwesome" -> Icons.Filled.AutoAwesome
    "Memory" -> Icons.Filled.Memory
    "SmartToy" -> Icons.Filled.SmartToy
    "Lightbulb" -> Icons.Filled.Lightbulb
    "Radar" -> Icons.Filled.Radar
    "Devices" -> Icons.Filled.Devices
    "TrendingUp" -> Icons.Filled.TrendingUp
    "Code" -> Icons.Filled.Code
    "Terminal" -> Icons.Filled.Terminal
    "Extension" -> Icons.Filled.Extension
    "BugReport" -> Icons.Filled.BugReport
    "Architecture" -> Icons.Filled.Architecture
    "MenuBook" -> Icons.Filled.MenuBook
    "AutoStories" -> Icons.Filled.AutoStories
    "WorkspacePremium" -> Icons.Filled.WorkspacePremium
    "AccountBalance" -> Icons.Filled.AccountBalance
    "AccountBalanceWallet" -> Icons.Filled.AccountBalanceWallet
    "Balance" -> Icons.Filled.Balance
    "BusinessCenter" -> Icons.Filled.BusinessCenter
    "CurrencyBitcoin" -> Icons.Filled.CurrencyBitcoin
    "Description" -> Icons.Filled.Description
    "Gavel" -> Icons.Filled.Gavel
    "Handshake" -> Icons.Filled.Handshake
    "HistoryEdu" -> Icons.Filled.HistoryEdu
    "Language" -> Icons.Filled.Language
    "Policy" -> Icons.Filled.Policy
    "Public" -> Icons.Filled.Public
    "Savings" -> Icons.Filled.Savings
    "ShowChart" -> Icons.Filled.ShowChart
    else -> Icons.Filled.Newspaper
}

fun parseHexColor(hex: String, fallback: Color): Color {
    return runCatching {
        Color(android.graphics.Color.parseColor(hex.trim()))
    }.getOrDefault(fallback)
}

data class ContentTypeBadgeStyle(
    val label: String,
    val icon: ImageVector,
    val containerColor: Color,
    val contentColor: Color
)

@Composable
fun contentTypeStyle(contentType: String): ContentTypeBadgeStyle {
    val scheme = MaterialTheme.colorScheme
    return when (contentType) {
        "NEWS" -> ContentTypeBadgeStyle(
            label = "Новость",
            icon = Icons.Filled.AutoAwesome,
            containerColor = scheme.primaryContainer,
            contentColor = scheme.onPrimaryContainer
        )
        "BUG_CASE" -> ContentTypeBadgeStyle(
            label = "Баг-разбор",
            icon = Icons.Filled.BugReport,
            containerColor = scheme.errorContainer,
            contentColor = scheme.onErrorContainer
        )
        "BOOK" -> ContentTypeBadgeStyle(
            label = "Книга",
            icon = Icons.Filled.MenuBook,
            containerColor = scheme.tertiaryContainer,
            contentColor = scheme.onTertiaryContainer
        )
        "GUIDE" -> ContentTypeBadgeStyle(
            label = "Гайд",
            icon = Icons.Filled.Lightbulb,
            containerColor = scheme.secondaryContainer,
            contentColor = scheme.onSecondaryContainer
        )
        "VIDEO" -> ContentTypeBadgeStyle(
            label = "Видео",
            icon = Icons.Filled.PlayCircle,
            containerColor = scheme.errorContainer,
            contentColor = scheme.onErrorContainer
        )
        else -> ContentTypeBadgeStyle(
            label = "Статья",
            icon = Icons.Filled.Code,
            containerColor = scheme.secondaryContainer,
            contentColor = scheme.onSecondaryContainer
        )
    }
}

fun difficultyLabel(difficulty: String): String = when (difficulty) {
    "BEGINNER" -> "Junior"
    "MIDDLE" -> "Middle"
    "ADVANCED" -> "Senior"
    else -> "Общий"
}

@Composable
fun RadarEmblem(
    modifier: Modifier = Modifier,
    size: Dp = 28.dp
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val onPrimaryContainer = MaterialTheme.colorScheme.onPrimaryContainer

    Canvas(modifier = modifier.size(size)) {
        val radius = this.size.minDimension / 2f
        val center = Offset(this.size.width / 2f, this.size.height / 2f)

        drawCircle(
            color = primary.copy(alpha = 0.25f),
            radius = radius * 0.92f,
            center = center,
            style = Stroke(width = radius * 0.14f)
        )
        drawCircle(
            color = secondary.copy(alpha = 0.45f),
            radius = radius * 0.56f,
            center = center,
            style = Stroke(width = radius * 0.11f)
        )
        drawArc(
            color = primary.copy(alpha = 0.30f),
            startAngle = -90f,
            sweepAngle = 52f,
            useCenter = true,
            topLeft = Offset(center.x - radius * 0.92f, center.y - radius * 0.92f),
            size = Size(radius * 1.84f, radius * 1.84f)
        )
        drawLine(
            color = primary,
            start = center,
            end = Offset(center.x + radius * 0.65f, center.y - radius * 0.65f),
            strokeWidth = radius * 0.15f,
            cap = StrokeCap.Round
        )
        drawCircle(
            color = onPrimaryContainer,
            radius = radius * 0.18f,
            center = center
        )
        drawCircle(
            color = secondary,
            radius = radius * 0.13f,
            center = Offset(center.x + radius * 0.40f, center.y - radius * 0.46f)
        )
    }
}

@Composable
fun ArticleCard(
    article: ArticleEntity,
    categoryTitle: String,
    onClick: () -> Unit,
    onBookmarkClick: () -> Unit,
    modifier: Modifier = Modifier,
    onDeleteClick: (() -> Unit)? = null
) {
    val badge = contentTypeStyle(article.contentType)
    val formattedDate = remember(article.downloadedAt) { formatTimestamp(article.downloadedAt) }
    var menuExpanded by remember { mutableStateOf(false) }
    val coverData: Any? = remember(article.localImagePath, article.remoteImageUrl) {
        val local = article.localImagePath?.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.exists() }
        local ?: article.remoteImageUrl?.takeIf { it.isNotBlank() }
    }

    val isVideo = article.contentType.equals("VIDEO", ignoreCase = true)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("article_card_${article.id}")
            .clip(MaterialTheme.shapes.large)
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (!article.isRead) {
                MaterialTheme.colorScheme.outlineVariant
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
            }
        ),
        tonalElevation = 0.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Cover image rendered only when an image exists (no empty strip otherwise)
            if (coverData != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                ) {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(coverData)
                            .crossfade(true)
                            .build(),
                        contentDescription = article.title,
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
                        article.videoDuration?.takeIf { it.isNotBlank() }?.let { duration ->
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
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                // Compact top metadata row: badge + unread dot + category + bookmark button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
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

                    if (!article.isRead) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }

                    Text(
                        text = categoryTitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    IconButton(
                        onClick = onBookmarkClick,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("bookmark_button_${article.id}")
                    ) {
                        Icon(
                            imageVector = if (article.isBookmarked) {
                                Icons.Filled.Favorite
                            } else {
                                Icons.Outlined.FavoriteBorder
                            },
                            contentDescription = if (article.isBookmarked) {
                                stringResource(R.string.action_remove_bookmark)
                            } else {
                                stringResource(R.string.action_bookmark)
                            },
                            tint = if (article.isBookmarked) {
                                FavoriteHeartRed
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }

                    if (onDeleteClick != null) {
                        Box {
                            IconButton(
                                onClick = { menuExpanded = true },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("article_menu_button_${article.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.MoreVert,
                                    contentDescription = "Действия со статьёй",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "Удалить статью",
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Filled.DeleteOutline,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onDeleteClick()
                                    },
                                    modifier = Modifier.testTag("article_menu_delete_${article.id}")
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = article.title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = if (article.isRead) FontWeight.Medium else FontWeight.Bold
                    ),
                    color = if (article.isRead) {
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f)
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(5.dp))

                Text(
                    text = article.summaryShort,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val sourceLabel = article.channelName
                        ?.takeIf { it.isNotBlank() }
                        ?.let { "YouTube · $it" }
                        ?: article.sourceName
                    Text(
                        text = sourceLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = formattedDate,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
