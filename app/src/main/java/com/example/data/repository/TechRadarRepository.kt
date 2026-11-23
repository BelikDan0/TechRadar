package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.local.AppDatabase
import com.example.data.local.dao.ArticleDao
import com.example.data.local.dao.CategoryDao
import com.example.data.local.dao.SourceFeedDao
import com.example.data.local.dao.SyncBatchDao
import com.example.data.local.dao.TopicDomainDao
import com.example.data.local.dao.TrackedTopicDao
import com.example.data.local.entity.ArticleEntity
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.SourceFeedEntity
import com.example.data.local.entity.SyncBatchEntity
import com.example.data.local.entity.TopicDomainEntity
import com.example.data.local.entity.TrackedTopicEntity
import com.example.data.media.MediaStorageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

data class StorageDiskMetrics(
    val mediaBytes: Long = 0L,
    val databaseBytes: Long = 0L
)

data class CleanupPreview(
    val articlesCount: Int = 0,
    val estimatedBytes: Long = 0L
)

data class CleanupResult(
    val deletedArticlesCount: Int = 0,
    val freedBytes: Long = 0L
)

class TechRadarRepository(
    private val database: AppDatabase,
    private val articleDao: ArticleDao,
    private val topicDomainDao: TopicDomainDao,
    private val categoryDao: CategoryDao,
    private val syncBatchDao: SyncBatchDao,
    private val sourceFeedDao: SourceFeedDao,
    private val trackedTopicDao: TrackedTopicDao,
    private val mediaStorageManager: MediaStorageManager
) {
    val allArticles: Flow<List<ArticleEntity>> = articleDao.getAllArticles()
    val allDomains: Flow<List<TopicDomainEntity>> = topicDomainDao.getAllDomains()
    val selectedDomains: Flow<List<TopicDomainEntity>> = topicDomainDao.getSelectedDomains()
    val allCategories: Flow<List<CategoryEntity>> = categoryDao.getAllCategories()
    val allBatches: Flow<List<SyncBatchEntity>> = syncBatchDao.getAllBatches()
    val allSourceFeeds: Flow<List<SourceFeedEntity>> = sourceFeedDao.getAllFeeds()
    val allTrackedTopics: Flow<List<TrackedTopicEntity>> = trackedTopicDao.getAllTopics()
    val articlesCount: Flow<Int> = articleDao.observeArticlesCount()

    /**
     * Updates the active global topic domains. Disabling a domain NEVER deletes its
     * stored articles or favorites from Room.
     */
    suspend fun saveSelectedDomains(selectedIds: Set<String>) = withContext(Dispatchers.IO) {
        if (selectedIds.isEmpty()) return@withContext
        topicDomainDao.updateSelectedDomains(selectedIds)
    }

    fun observeArticle(articleId: Long): Flow<ArticleEntity?> =
        articleDao.observeArticleById(articleId)

    fun searchArticles(rawQuery: String): Flow<List<ArticleEntity>> {
        val sanitized = rawQuery
            .trim()
            .replace(Regex("[\"'*():^-]"), " ")
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .joinToString(" ") { "$it*" }
        return if (sanitized.isBlank()) {
            allArticles
        } else {
            articleDao.searchArticlesFts(sanitized)
        }
    }

    suspend fun setArticleRead(articleId: Long, isRead: Boolean) {
        articleDao.setRead(articleId, isRead)
    }

    suspend fun setArticleBookmarked(articleId: Long, isBookmarked: Boolean) {
        articleDao.setBookmarked(articleId, isBookmarked)
    }

    suspend fun setCategoryEnabled(categoryId: String, isEnabled: Boolean) {
        categoryDao.updateEnabled(categoryId, isEnabled)
    }

    suspend fun addCustomCategory(
        title: String,
        promptHint: String,
        parentId: String? = null
    ): Result<CategoryEntity> = withContext(Dispatchers.IO) {
        val cleanTitle = title.trim()
        if (cleanTitle.length < 2) {
            return@withContext Result.failure(IllegalArgumentException("Название категории должно быть от 2 символов"))
        }
        val existing = categoryDao.getAllCategoriesSync()
        val slugBase = cleanTitle.lowercase()
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(18)
            .ifBlank { "niche_${cleanTitle.hashCode().toUInt().toString(16)}" }
        val uniqueId = if (existing.none { it.id == slugBase }) {
            slugBase
        } else {
            "${slugBase}_${System.currentTimeMillis() % 10000}"
        }
        val entity = CategoryEntity(
            id = uniqueId,
            parentId = parentId?.takeIf { it.isNotBlank() },
            title = cleanTitle.take(44),
            iconName = "AutoAwesome",
            searchPromptHint = promptHint.trim().ifBlank { cleanTitle },
            isEnabled = true,
            sortOrder = (existing.maxOfOrNull { it.sortOrder } ?: 100) + 1
        )
        categoryDao.insert(entity)
        Result.success(entity)
    }

    suspend fun deleteCategoryIfUnused(categoryId: String): Result<Unit> = withContext(Dispatchers.IO) {
        val usageCount = articleDao.countByCategoryId(categoryId)
        if (usageCount > 0) {
            return@withContext Result.failure(
                IllegalStateException("Нельзя удалить категорию: в ней есть сохранённые статьи ($usageCount шт.). Отключите её переключателем.")
            )
        }
        categoryDao.deleteById(categoryId)
        Result.success(Unit)
    }

    suspend fun setSourceFeedEnabled(feedId: Long, isEnabled: Boolean) {
        sourceFeedDao.updateEnabled(feedId, isEnabled)
    }

    suspend fun addCustomSourceFeed(
        name: String,
        rawUrl: String,
        defaultCategoryId: String
    ): Result<Long> = withContext(Dispatchers.IO) {
        val cleanName = name.trim()
        val cleanUrl = rawUrl.trim()
        if (cleanName.length < 2) {
            return@withContext Result.failure(IllegalArgumentException("Укажите название источника"))
        }
        if (!(cleanUrl.startsWith("https://") || cleanUrl.startsWith("http://"))) {
            return@withContext Result.failure(IllegalArgumentException("URL должен начинаться с https:// или http://"))
        }
        val id = sourceFeedDao.insert(
            SourceFeedEntity(
                name = cleanName.take(60),
                url = cleanUrl,
                defaultCategoryId = defaultCategoryId.ifBlank { "tech_news" },
                isEnabled = true
            )
        )
        Result.success(id)
    }

    suspend fun deleteSourceFeed(feedId: Long) {
        sourceFeedDao.deleteById(feedId)
    }

    suspend fun upsertTrackedTopic(query: String, format: String) {
        val clean = query.trim()
        if (clean.length < 2) return
        trackedTopicDao.upsert(
            TrackedTopicEntity(
                query = clean,
                format = format,
                isEnabled = true
            )
        )
    }

    suspend fun setTrackedTopicEnabled(topicId: Long, isEnabled: Boolean) {
        trackedTopicDao.setEnabled(topicId, isEnabled)
    }

    suspend fun deleteTrackedTopic(topicId: Long) {
        trackedTopicDao.deleteById(topicId)
    }

    suspend fun deleteTrackedTopicByQuery(query: String) {
        trackedTopicDao.deleteByQuery(query.trim())
    }

    suspend fun getStorageDiskMetrics(): StorageDiskMetrics = withContext(Dispatchers.IO) {
        StorageDiskMetrics(
            mediaBytes = mediaStorageManager.calculateTotalMediaBytes(),
            databaseBytes = mediaStorageManager.calculateDatabaseBytes(AppDatabase.DATABASE_NAME)
        )
    }

    suspend fun previewDeleteOlderThan(
        cutoffTimestamp: Long,
        keepBookmarked: Boolean
    ): CleanupPreview = withContext(Dispatchers.IO) {
        val targets = articleDao.getArticlesOlderThan(cutoffTimestamp, keepBookmarked)
        buildCleanupPreview(targets)
    }

    suspend fun previewDeleteRead(keepBookmarked: Boolean): CleanupPreview = withContext(Dispatchers.IO) {
        val targets = articleDao.getReadArticles(keepBookmarked)
        buildCleanupPreview(targets)
    }

    suspend fun deleteSingleArticle(articleId: Long): CleanupResult = withContext(Dispatchers.IO) {
        val target = articleDao.getArticleById(articleId) ?: return@withContext CleanupResult()
        var deletedCount = 0
        var survivingPaths: Set<String> = emptySet()

        database.withTransaction {
            deletedCount = articleDao.deleteById(articleId)
            reconcileBatchesAndFtsLocked(setOf(target.batchId))
            survivingPaths = articleDao.getAllLocalImagePaths().toSet()
        }

        val freed = mediaStorageManager.deleteFilesForArticles(
            articleIds = listOf(target.id),
            localImagePaths = listOf(target.localImagePath),
            stillReferencedPaths = survivingPaths
        )
        CleanupResult(deletedArticlesCount = deletedCount, freedBytes = freed)
    }

    suspend fun deleteBatch(batchId: Long): CleanupResult = withContext(Dispatchers.IO) {
        val targets = articleDao.getArticlesByBatchId(batchId)
        var survivingPaths: Set<String> = emptySet()

        database.withTransaction {
            articleDao.deleteByBatchId(batchId)
            syncBatchDao.deleteById(batchId)
            syncBatchDao.deleteEmptyBatches()
            rebuildFtsIndexLocked()
            survivingPaths = articleDao.getAllLocalImagePaths().toSet()
        }

        val articleFilesFreed = mediaStorageManager.deleteFilesForArticles(
            articleIds = targets.map { it.id },
            localImagePaths = targets.map { it.localImagePath },
            stillReferencedPaths = survivingPaths
        )
        val batchDirFreed = mediaStorageManager.deleteBatchMedia(batchId)
        mediaStorageManager.pruneEmptyBatchDirectories()

        CleanupResult(
            deletedArticlesCount = targets.size,
            freedBytes = articleFilesFreed + batchDirFreed
        )
    }

    suspend fun deleteOlderThan(
        cutoffTimestamp: Long,
        keepBookmarked: Boolean
    ): CleanupResult = withContext(Dispatchers.IO) {
        val targets = articleDao.getArticlesOlderThan(cutoffTimestamp, keepBookmarked)
        if (targets.isEmpty()) return@withContext CleanupResult()

        val affectedBatchIds = targets.map { it.batchId }.toSet()
        var deletedCount = 0
        var survivingPaths: Set<String> = emptySet()

        database.withTransaction {
            deletedCount = articleDao.deleteOlderThan(cutoffTimestamp, keepBookmarked)
            reconcileBatchesAndFtsLocked(affectedBatchIds)
            survivingPaths = articleDao.getAllLocalImagePaths().toSet()
        }

        val freed = mediaStorageManager.deleteFilesForArticles(
            articleIds = targets.map { it.id },
            localImagePaths = targets.map { it.localImagePath },
            stillReferencedPaths = survivingPaths
        )
        CleanupResult(deletedArticlesCount = deletedCount, freedBytes = freed)
    }

    suspend fun deleteReadArticles(keepBookmarked: Boolean): CleanupResult = withContext(Dispatchers.IO) {
        val targets = articleDao.getReadArticles(keepBookmarked)
        if (targets.isEmpty()) return@withContext CleanupResult()

        val affectedBatchIds = targets.map { it.batchId }.toSet()
        var deletedCount = 0
        var survivingPaths: Set<String> = emptySet()

        database.withTransaction {
            deletedCount = articleDao.deleteReadArticles(keepBookmarked)
            reconcileBatchesAndFtsLocked(affectedBatchIds)
            survivingPaths = articleDao.getAllLocalImagePaths().toSet()
        }

        val freed = mediaStorageManager.deleteFilesForArticles(
            articleIds = targets.map { it.id },
            localImagePaths = targets.map { it.localImagePath },
            stillReferencedPaths = survivingPaths
        )
        CleanupResult(deletedArticlesCount = deletedCount, freedBytes = freed)
    }

    private fun buildCleanupPreview(targets: List<ArticleEntity>): CleanupPreview {
        if (targets.isEmpty()) return CleanupPreview()
        val mediaBytes = mediaStorageManager.calculateArticlesMediaBytes(
            articleIds = targets.map { it.id },
            localImagePaths = targets.map { it.localImagePath }
        )
        val textBytes = targets.sumOf {
            (it.title.length + it.summaryShort.length + it.fullContentMarkdown.length).toLong() * 2L
        }
        return CleanupPreview(
            articlesCount = targets.size,
            estimatedBytes = mediaBytes + textBytes
        )
    }

    private suspend fun reconcileBatchesAndFtsLocked(affectedBatchIds: Set<Long>) {
        syncBatchDao.deleteEmptyBatches()
        affectedBatchIds.forEach { batchId ->
            val survivingBatch = syncBatchDao.getBatchById(batchId)
            if (survivingBatch != null) {
                val remainingArticles = articleDao.getArticlesByBatchId(batchId)
                if (remainingArticles.isEmpty()) {
                    syncBatchDao.deleteById(batchId)
                } else {
                    val remainingMediaBytes = mediaStorageManager.calculateArticlesMediaBytes(
                        articleIds = remainingArticles.map { it.id },
                        localImagePaths = remainingArticles.map { it.localImagePath }
                    )
                    syncBatchDao.updateBatchMetrics(
                        batchId = batchId,
                        articlesCount = remainingArticles.size,
                        mediaBytesSize = remainingMediaBytes
                    )
                }
            }
        }
        rebuildFtsIndexLocked()
    }

    private fun rebuildFtsIndexLocked() {
        runCatching {
            database.openHelper.writableDatabase.execSQL(
                "INSERT INTO articles_fts(articles_fts) VALUES('rebuild')"
            )
        }
    }
}
