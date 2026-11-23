package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "topic_domains",
    indices = [
        Index(value = ["sortOrder"])
    ]
)
data class TopicDomainEntity(
    @PrimaryKey
    val id: String,
    val title: String,
    val description: String,
    val iconName: String,
    val accentColorHex: String,
    val aiSystemPromptAddon: String,
    val isSelected: Boolean = false,
    val sortOrder: Int = 0
)
