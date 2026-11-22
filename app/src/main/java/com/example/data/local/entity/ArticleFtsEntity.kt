package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.Fts4

@Fts4(contentEntity = ArticleEntity::class)
@Entity(tableName = "articles_fts")
data class ArticleFtsEntity(
    val title: String,
    val summaryShort: String,
    val fullContentMarkdown: String,
    val tagsJson: String,
    val sourceName: String
)
