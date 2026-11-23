package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "categories",
    indices = [
        Index(value = ["parentId"]),
        Index(value = ["sortOrder"]),
        Index(value = ["domainId"])
    ]
)
data class CategoryEntity(
    @PrimaryKey
    val id: String,
    val parentId: String? = null,
    val title: String,
    val iconName: String,
    val searchPromptHint: String,
    val isEnabled: Boolean = true,
    val sortOrder: Int = 0,
    val domainId: String = "it"
)
