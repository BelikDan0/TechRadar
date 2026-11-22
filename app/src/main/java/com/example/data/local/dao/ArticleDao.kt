package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.local.entity.ArticleEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ArticleDao {
    @Query("SELECT * FROM articles ORDER BY downloadedAt DESC, id DESC")
    fun getAllArticles(): Flow<List<ArticleEntity>>

    @Query("SELECT * FROM articles WHERE id = :articleId")
    fun observeArticleById(articleId: Long): Flow<ArticleEntity?>

    @Query("SELECT * FROM articles WHERE id = :articleId")
    suspend fun getArticleById(articleId: Long): ArticleEntity?

    @Query(
        """
        SELECT articles.* FROM articles
        JOIN articles_fts ON articles.id = articles_fts.rowid
        WHERE articles_fts MATCH :ftsQuery
        ORDER BY articles.downloadedAt DESC
        """
    )
    fun searchArticlesFts(ftsQuery: String): Flow<List<ArticleEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(article: ArticleEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(articles: List<ArticleEntity>): List<Long>

    @Query("UPDATE articles SET isRead = :isRead WHERE id = :articleId")
    suspend fun setRead(articleId: Long, isRead: Boolean)

    @Query("UPDATE articles SET isBookmarked = :isBookmarked WHERE id = :articleId")
    suspend fun setBookmarked(articleId: Long, isBookmarked: Boolean)

    @Query("UPDATE articles SET notifiedAt = :notifiedAt WHERE id = :articleId")
    suspend fun markNotified(articleId: Long, notifiedAt: Long)

    @Query("SELECT * FROM articles ORDER BY downloadedAt DESC, id DESC")
    suspend fun getAllArticlesSync(): List<ArticleEntity>

    @Query("SELECT * FROM articles WHERE isRead = 0 AND notifiedAt IS NULL ORDER BY downloadedAt DESC")
    suspend fun getUnreadUnnotifiedSync(): List<ArticleEntity>

    @Query("SELECT COUNT(*) FROM articles WHERE categoryId = :categoryId")
    suspend fun countByCategoryId(categoryId: String): Int

    @Query("SELECT COUNT(*) FROM articles")
    fun observeArticlesCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM articles")
    suspend fun countSync(): Int

    @Query("SELECT * FROM articles WHERE sourceUrl = :sourceUrl LIMIT 1")
    suspend fun getArticleByUrl(sourceUrl: String): ArticleEntity?

    @Query(
        """
        UPDATE articles
        SET fullContentMarkdown = :fullContentMarkdown,
            keyTakeawaysJson = :keyTakeawaysJson,
            isFullLoaded = :isFullLoaded
        WHERE id = :articleId
        """
    )
    suspend fun updateFullArticle(
        articleId: Long,
        fullContentMarkdown: String,
        keyTakeawaysJson: String,
        isFullLoaded: Boolean = true
    )

    @Query(
        """
        UPDATE articles
        SET localImagePath = :localImagePath,
            remoteImageUrl = COALESCE(:remoteImageUrl, remoteImageUrl)
        WHERE id = :articleId
        """
    )
    suspend fun updateCoverImage(
        articleId: Long,
        localImagePath: String,
        remoteImageUrl: String?
    )

    @Query("SELECT sourceUrl FROM articles ORDER BY downloadedAt DESC LIMIT :limit")
    suspend fun getRecentSourceUrls(limit: Int = 30): List<String>

    @Query("SELECT sourceUrl FROM articles")
    suspend fun getAllSourceUrls(): List<String>

    @Query("SELECT * FROM articles WHERE batchId = :batchId")
    suspend fun getArticlesByBatchId(batchId: Long): List<ArticleEntity>

    @Query(
        """
        SELECT * FROM articles
        WHERE downloadedAt < :cutoffTimestamp
        AND (:keepBookmarked = 0 OR isBookmarked = 0)
        """
    )
    suspend fun getArticlesOlderThan(cutoffTimestamp: Long, keepBookmarked: Boolean): List<ArticleEntity>

    @Query(
        """
        SELECT * FROM articles
        WHERE isRead = 1
        AND (:keepBookmarked = 0 OR isBookmarked = 0)
        """
    )
    suspend fun getReadArticles(keepBookmarked: Boolean): List<ArticleEntity>

    @Query("SELECT localImagePath FROM articles WHERE localImagePath IS NOT NULL")
    suspend fun getAllLocalImagePaths(): List<String>

    @Query("DELETE FROM articles WHERE id = :articleId")
    suspend fun deleteById(articleId: Long): Int

    @Query("DELETE FROM articles WHERE batchId = :batchId")
    suspend fun deleteByBatchId(batchId: Long): Int

    @Query(
        """
        DELETE FROM articles
        WHERE isRead = 1
        AND (:keepBookmarked = 0 OR isBookmarked = 0)
        """
    )
    suspend fun deleteReadArticles(keepBookmarked: Boolean): Int

    @Query(
        """
        DELETE FROM articles
        WHERE downloadedAt < :cutoffTimestamp
        AND (:keepBookmarked = 0 OR isBookmarked = 0)
        """
    )
    suspend fun deleteOlderThan(cutoffTimestamp: Long, keepBookmarked: Boolean): Int
}
