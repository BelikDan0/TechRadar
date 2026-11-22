package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "sync_batches")
data class SyncBatchEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val createdAt: Long,
    val modelUsed: String,
    val modeUsed: String, // GROUNDING_SEARCH | RSS_HYBRID
    val status: String, // RUNNING | SUCCESS | PARTIAL | FAILED
    val articlesCount: Int = 0,
    val mediaBytesSize: Long = 0L,
    val errorMessage: String? = null
)
