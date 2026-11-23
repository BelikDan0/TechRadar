package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "articles",
    foreignKeys = [
        ForeignKey(
            entity = SyncBatchEntity::class,
            parentColumns = ["id"],
            childColumns = ["batchId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["sourceUrl"], unique = true),
        Index(value = ["batchId"]),
        Index(value = ["categoryId"]),
        Index(value = ["downloadedAt"]),
        Index(value = ["domainId"])
    ]
)
data class ArticleEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val batchId: Long,
    val categoryId: String,
    val contentType: String, // NEWS | ARTICLE | BUG_CASE | BOOK | GUIDE | VIDEO
    val title: String,
    val summaryShort: String,
    val keyTakeawaysJson: String,
    val fullContentMarkdown: String,
    val sourceName: String,
    val sourceUrl: String,
    val remoteImageUrl: String? = null,
    val localImagePath: String? = null,
    val tagsJson: String,
    val difficulty: String, // BEGINNER | MIDDLE | ADVANCED | GENERAL
    val publishedAt: Long? = null,
    val downloadedAt: Long,
    val isRead: Boolean = false,
    val isBookmarked: Boolean = false,
    val isFullLoaded: Boolean = false,
    val videoDuration: String? = null,
    val channelName: String? = null,
    val importanceScore: Int = 5,
    val notifiedAt: Long? = null,
    val domainId: String = "it"
)
