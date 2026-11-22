package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "tracked_topics",
    indices = [
        Index(value = ["query"], unique = true)
    ]
)
data class TrackedTopicEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val query: String,
    val format: String = "ALL", // ALL | ARTICLES | VIDEO | NEWS
    val isEnabled: Boolean = true
)
