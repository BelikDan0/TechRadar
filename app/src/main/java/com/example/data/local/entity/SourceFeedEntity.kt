package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "source_feeds",
    indices = [
        Index(value = ["url"], unique = true),
        Index(value = ["domainId"])
    ]
)
data class SourceFeedEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val url: String,
    val defaultCategoryId: String? = null,
    val isEnabled: Boolean = true,
    val domainId: String = "it"
)
