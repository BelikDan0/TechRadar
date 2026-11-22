package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.MarkEmailUnread
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.local.entity.ArticleEntity
import com.example.ui.components.contentTypeStyle
import com.example.ui.components.decodeStringList
import com.example.ui.components.difficultyLabel
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.FavoriteHeartRed
import com.example.ui.theme.MonoFontFamily
import com.example.ui.viewmodel.FullArticleUiState
import kotlinx.coroutines.delay
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ArticleDetailScreen(
    article: ArticleEntity?,
    categoryTitle: String,
    fullArticleState: FullArticleUiState,
    onBack: () -> Unit,
    onBookmarkClick: (ArticleEntity) -> Unit,
    onToggleReadClick: (ArticleEntity) -> Unit,
    onMarkOpenedAsRead: (Long) -> Unit,
    onLoadFullArticle: (Long) -> Unit,
    onClearFullArticleBanner: () -> Unit,
    onDeleteClick: (ArticleEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var fullscreenImageModel by remember { mutableStateOf<Any?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(article?.id) {
        if (article != null && !article.isRead) {
            onMarkOpenedAsRead(article.id)
        }
    }

    val openOriginal: (String) -> Unit = { rawUrl ->
        val trimmed = rawUrl.trim()
        if (trimmed.startsWith("https://") || trimmed.startsWith("http://")) {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(trimmed)))
            }
        }
    }

    val shareArticle: (ArticleEntity) -> Unit = { item ->
        val takeaways = decodeStringList(item.keyTakeawaysJson)
        val shareBody = buildString {
            appendLine(item.title)
            appendLine()
            appendLine(item.summaryShort)
            if (takeaways.isNotEmpty()) {
                appendLine()
                appendLine("Главное:")
                takeaways.forEach { appendLine("• $it") }
            }
            appendLine()
            append(item.sourceUrl)
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, item.title)
            putExtra(Intent.EXTRA_TEXT, shareBody)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, "Поделиться статьёй"))
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = categoryTitle,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("detail_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                actions = {
                    if (article != null) {
                        IconButton(
                            onClick = { shareArticle(article) },
                            modifier = Modifier.testTag("detail_share_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Share,
                                contentDescription = "Поделиться"
                            )
                        }
                        IconButton(
                            onClick = { onToggleReadClick(article) },
                            modifier = Modifier.testTag("detail_toggle_read_button")
                        ) {
                            Icon(
                                imageVector = if (article.isRead) {
                                    Icons.Filled.MarkEmailUnread
                                } else {
                                    Icons.Filled.MarkEmailRead
                                },
                                contentDescription = if (article.isRead) {
                                    stringResource(R.string.action_mark_unread)
                                } else {
                                    stringResource(R.string.action_mark_read)
                                }
                            )
                        }
                        IconButton(
                            onClick = { onBookmarkClick(article) },
                            modifier = Modifier.testTag("detail_bookmark_button")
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
                        IconButton(
                            onClick = { showDeleteConfirm = true },
                            modifier = Modifier.testTag("detail_delete_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteOutline,
                                contentDescription = "Удалить статью",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                )
            )
        }
    ) { innerPadding ->
        if (article == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Материал не найден в локальной базе",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            return@Scaffold
        }

        val isLoadingThisArticle = fullArticleState.loadingArticleId == article.id
        val isVideo = article.contentType.equals("VIDEO", ignoreCase = true) ||
            article.sourceUrl.contains("youtube.com/watch", ignoreCase = true) ||
            article.sourceUrl.contains("youtu.be/", ignoreCase = true)
        val isAiGeneratedGuide = article.sourceUrl.startsWith("ai://")
        val badge = contentTypeStyle(article.contentType)
        val takeaways = remember(article.keyTakeawaysJson) { decodeStringList(article.keyTakeawaysJson) }
        val tags = remember(article.tagsJson) { decodeStringList(article.tagsJson) }
        val blocks = remember(article.fullContentMarkdown) { parseRichMarkdownBlocks(article.fullContentMarkdown) }
        val coverData: Any? = remember(article.localImagePath, article.remoteImageUrl) {
            val local = article.localImagePath?.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.exists() }
            local ?: article.remoteImageUrl?.takeIf { it.isNotBlank() }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (coverData != null) {
                    item(key = "cover_image") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .clip(MaterialTheme.shapes.large)
                                .clickable {
                                    if (isVideo) {
                                        openOriginal(article.sourceUrl)
                                    } else {
                                        fullscreenImageModel = coverData
                                    }
                                }
                        ) {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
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
                                    color = Color.Black.copy(alpha = 0.68f),
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .size(56.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Filled.PlayArrow,
                                            contentDescription = "Смотреть на YouTube",
                                            tint = Color.White,
                                            modifier = Modifier.size(34.dp)
                                        )
                                    }
                                }
                                article.videoDuration?.takeIf { it.isNotBlank() }?.let { duration ->
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = Color.Black.copy(alpha = 0.80f),
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(10.dp)
                                    ) {
                                        Text(
                                            text = duration,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = Color.White,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "header") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = badge.containerColor
                            ) {
                                Text(
                                    text = badge.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = badge.contentColor,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                            if (article.isFullLoaded) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.CheckCircle,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = "Полная офлайн",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                    }
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Text(
                                    text = difficultyLabel(article.difficulty),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Text(
                            text = article.title,
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        val metaSource = when {
                            isVideo && !article.channelName.isNullOrBlank() -> "YouTube · ${article.channelName}"
                            isAiGeneratedGuide -> "ИИ-гайд TechRadar"
                            else -> article.sourceName
                        }
                        Text(
                            text = "$metaSource · ${formatTimestamp(article.downloadedAt)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )

                        Text(
                            text = article.summaryShort,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Video controls ("Watch on YouTube" + "AI Video Summary") OR Web Article full-load card
                if (isVideo) {
                    item(key = "video_actions_card") {
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                1.dp,
                                if (fullArticleState.errorMessage != null) {
                                    MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
                                } else {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                                }
                            )
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = { openOriginal(article.sourceUrl) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("detail_watch_youtube_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Смотреть на YouTube")
                                }

                                if (isLoadingThisArticle) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(20.dp),
                                            strokeWidth = 2.dp
                                        )
                                        Text(
                                            text = fullArticleState.progressMessage.ifBlank { "Анализируем субтитры и описание видео…" },
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                } else {
                                    FilledTonalButton(
                                        onClick = { onLoadFullArticle(article.id) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("detail_ai_video_summary_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.AutoAwesome,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = if (article.isFullLoaded) {
                                                "Обновить ИИ-выжимку видео"
                                            } else {
                                                "Сделать ИИ-выжимку видео"
                                            }
                                        )
                                    }
                                }

                                AnimatedVisibility(visible = fullArticleState.errorMessage != null) {
                                    fullArticleState.errorMessage?.let { err ->
                                        Surface(
                                            shape = MaterialTheme.shapes.medium,
                                            color = MaterialTheme.colorScheme.errorContainer
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(10.dp),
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
                                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                IconButton(
                                                    onClick = onClearFullArticleBanner,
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
                            }
                        }
                    }
                } else if (!isAiGeneratedGuide && (!article.isFullLoaded || isLoadingThisArticle || fullArticleState.errorMessage != null)) {
                    item(key = "load_full_card") {
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                1.dp,
                                if (fullArticleState.errorMessage != null) {
                                    MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
                                } else {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                                }
                            )
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (isLoadingThisArticle) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(20.dp),
                                            strokeWidth = 2.dp
                                        )
                                        Text(
                                            text = fullArticleState.progressMessage.ifBlank { "Загрузка полной статьи…" },
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                } else if (!article.isFullLoaded) {
                                    Text(
                                        text = "Сейчас показан краткий ИИ-конспект. Вы можете скачать полный текст с примерами кода и иллюстрациями для офлайн-чтения.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Button(
                                        onClick = { onLoadFullArticle(article.id) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("load_full_article_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Download,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Загрузить полную статью и иллюстрации")
                                    }
                                }

                                AnimatedVisibility(visible = fullArticleState.errorMessage != null) {
                                    fullArticleState.errorMessage?.let { err ->
                                        Surface(
                                            shape = MaterialTheme.shapes.medium,
                                            color = MaterialTheme.colorScheme.errorContainer
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(10.dp),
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
                                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                IconButton(
                                                    onClick = onClearFullArticleBanner,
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
                            }
                        }
                    }
                }

                if (takeaways.isNotEmpty()) {
                    item(key = "takeaways") {
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                            border = BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                            )
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Bolt,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.key_takeaways_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                takeaways.forEach { point ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            text = "•",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = point,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "divider") {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }

                item(key = "content_body") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        blocks.forEachIndexed { idx, block ->
                            when (block) {
                                is MarkdownBlock.Heading -> Text(
                                    text = block.text,
                                    style = if (block.level <= 2) {
                                        MaterialTheme.typography.titleLarge
                                    } else {
                                        MaterialTheme.typography.titleMedium
                                    },
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(top = 6.dp)
                                )

                                is MarkdownBlock.Quote -> Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                ) {
                                    Row(modifier = Modifier.fillMaxWidth()) {
                                        Box(
                                            modifier = Modifier
                                                .width(4.dp)
                                                .heightIn(min = 36.dp)
                                                .background(MaterialTheme.colorScheme.primary)
                                        )
                                        Text(
                                            text = block.text,
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                fontStyle = FontStyle.Italic
                                            ),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(12.dp)
                                        )
                                    }
                                }

                                is MarkdownBlock.Code -> CodeBlockCard(
                                    language = block.language,
                                    code = block.code,
                                    blockIndex = idx
                                )

                                is MarkdownBlock.LocalImage -> InlineLocalImageCard(
                                    localPathToken = block.relativePath,
                                    caption = block.caption,
                                    onZoomClick = { file -> fullscreenImageModel = file }
                                )

                                is MarkdownBlock.Bullet -> Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = block.marker,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = block.text,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }

                                is MarkdownBlock.Paragraph -> Text(
                                    text = block.text,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                if (tags.isNotEmpty()) {
                    item(key = "tags") {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            tags.forEach { tag ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant
                                ) {
                                    Text(
                                        text = "#$tag",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Bottom action row: Open Original / YouTube & Share
                item(key = "bottom_actions") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (!isAiGeneratedGuide) {
                            OutlinedButton(
                                onClick = { openOriginal(article.sourceUrl) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("detail_open_original_button")
                            ) {
                                Icon(
                                    imageVector = if (isVideo) {
                                        Icons.Filled.PlayArrow
                                    } else {
                                        Icons.AutoMirrored.Filled.OpenInNew
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isVideo) "YouTube" else "Оригинал",
                                    maxLines = 1
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = { shareArticle(article) },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("detail_share_bottom_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Share,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Поделиться", maxLines = 1)
                        }
                    }
                }

                item(key = "footer_space") {
                    Spacer(modifier = Modifier.height(24.dp))
                }
            }
        }
    }

    if (fullscreenImageModel != null) {
        FullscreenImageDialog(
            imageModel = fullscreenImageModel!!,
            onDismiss = { fullscreenImageModel = null }
        )
    }

    if (showDeleteConfirm && article != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Удалить статью?") },
            text = {
                Text("«${article.title}» и все её локальные иллюстрации будут удалены с устройства.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteClick(article)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("detail_confirm_delete_button")
                ) {
                    Text("Удалить")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Отмена")
                }
            }
        )
    }
}

@Composable
private fun CodeBlockCard(
    language: String,
    code: String,
    blockIndex: Int
) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1_800)
            copied = false
        }
    }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = language.ifBlank { "code" },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(code))
                        copied = true
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.testTag("copy_code_button_$blockIndex")
                ) {
                    Icon(
                        imageVector = if (copied) Icons.Filled.Check else Icons.Filled.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (copied) "Скопировано" else "Копировать код",
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(12.dp)
            ) {
                Text(
                    text = code,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = MonoFontFamily
                    ),
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        }
    }
}

@Composable
private fun InlineLocalImageCard(
    localPathToken: String,
    caption: String?,
    onZoomClick: (File) -> Unit
) {
    val context = LocalContext.current
    val resolvedFile = remember(localPathToken) {
        val cleaned = localPathToken.trim().trimStart('/')
        val candidate = File(context.filesDir, cleaned)
        runCatching {
            if (candidate.canonicalPath.startsWith(context.filesDir.canonicalPath) && candidate.exists()) {
                candidate
            } else {
                null
            }
        }.getOrNull()
    } ?: return

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable { onZoomClick(resolvedFile) }
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(modifier = Modifier.fillMaxWidth()) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(resolvedFile)
                        .crossfade(true)
                        .build(),
                    contentDescription = caption ?: "Иллюстрация статьи",
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 380.dp)
                )
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.55f),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.ZoomIn,
                        contentDescription = "Открыть крупно",
                        tint = Color.White,
                        modifier = Modifier
                            .padding(6.dp)
                            .size(18.dp)
                    )
                }
            }
            if (!caption.isNullOrBlank()) {
                Text(
                    text = caption,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun FullscreenImageDialog(
    imageModel: Any,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.94f))
                .clickable(onClick = onDismiss)
        ) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(imageModel)
                    .crossfade(true)
                    .build(),
                contentDescription = "Просмотр изображения",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp)
                    .size(48.dp)
                    .background(Color.Black.copy(alpha = 0.6f), CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Закрыть",
                    tint = Color.White
                )
            }
        }
    }
}

private sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class Code(val language: String, val code: String) : MarkdownBlock
    data class Quote(val text: String) : MarkdownBlock
    data class LocalImage(val relativePath: String, val caption: String? = null) : MarkdownBlock
    data class Bullet(val marker: String, val text: String) : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
}

private val LOCAL_IMAGE_REGEX = Regex("""\[local://([^\]\s]+)]""")
private val MD_LOCAL_IMAGE_REGEX = Regex("""!\[([^]]*)]\(\[?local://([^)\]]+)]?\)""")
private val NUMBERED_LIST_REGEX = Regex("""^(\d+\.)\s+(.+)$""")

private fun parseRichMarkdownBlocks(markdown: String): List<MarkdownBlock> {
    val result = mutableListOf<MarkdownBlock>()
    val lines = markdown.lines()
    var inCodeBlock = false
    var codeLang = ""
    val codeBuffer = StringBuilder()

    for (rawLine in lines) {
        val line = rawLine.trimEnd()
        val trimmedStart = line.trimStart()
        if (trimmedStart.startsWith("```")) {
            if (inCodeBlock) {
                result.add(MarkdownBlock.Code(codeLang, codeBuffer.toString().trimEnd()))
                codeBuffer.clear()
                codeLang = ""
                inCodeBlock = false
            } else {
                inCodeBlock = true
                codeLang = trimmedStart.removePrefix("```").trim()
            }
            continue
        }
        if (inCodeBlock) {
            codeBuffer.appendLine(line)
            continue
        }

        val trimmed = line.trim()
        if (trimmed.isEmpty()) continue

        // Match Markdown image syntax wrapping local:// or direct [local://...]
        val mdImgMatch = MD_LOCAL_IMAGE_REGEX.find(trimmed)
        if (mdImgMatch != null) {
            val caption = mdImgMatch.groupValues[1].trim().ifEmpty { null }
            val path = mdImgMatch.groupValues[2].trim()
            result.add(MarkdownBlock.LocalImage(relativePath = path, caption = caption))
            continue
        }
        val directImgMatch = LOCAL_IMAGE_REGEX.find(trimmed)
        if (directImgMatch != null) {
            val before = trimmed.substring(0, directImgMatch.range.first).trim()
            val after = trimmed.substring(directImgMatch.range.last + 1).trim()
            if (before.isNotEmpty()) {
                result.add(MarkdownBlock.Paragraph(cleanInlineMarkdown(before)))
            }
            result.add(MarkdownBlock.LocalImage(relativePath = directImgMatch.groupValues[1].trim()))
            if (after.isNotEmpty()) {
                result.add(MarkdownBlock.Paragraph(cleanInlineMarkdown(after)))
            }
            continue
        }

        val numberedMatch = NUMBERED_LIST_REGEX.matchEntire(trimmed)
        when {
            trimmed.startsWith("### ") ->
                result.add(MarkdownBlock.Heading(3, cleanInlineMarkdown(trimmed.removePrefix("### "))))
            trimmed.startsWith("## ") ->
                result.add(MarkdownBlock.Heading(2, cleanInlineMarkdown(trimmed.removePrefix("## "))))
            trimmed.startsWith("# ") ->
                result.add(MarkdownBlock.Heading(1, cleanInlineMarkdown(trimmed.removePrefix("# "))))
            trimmed.startsWith(">") ->
                result.add(MarkdownBlock.Quote(cleanInlineMarkdown(trimmed.removePrefix(">").trim())))
            trimmed.startsWith("- ") || trimmed.startsWith("* ") ->
                result.add(MarkdownBlock.Bullet("—", cleanInlineMarkdown(trimmed.drop(2))))
            numberedMatch != null ->
                result.add(
                    MarkdownBlock.Bullet(
                        marker = numberedMatch.groupValues[1],
                        text = cleanInlineMarkdown(numberedMatch.groupValues[2])
                    )
                )
            else ->
                result.add(MarkdownBlock.Paragraph(cleanInlineMarkdown(trimmed)))
        }
    }
    if (inCodeBlock && codeBuffer.isNotEmpty()) {
        result.add(MarkdownBlock.Code(codeLang, codeBuffer.toString().trimEnd()))
    }
    return result
}

private fun cleanInlineMarkdown(text: String): String =
    text.replace("**", "").replace("__", "")
