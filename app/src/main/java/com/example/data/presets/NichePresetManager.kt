package com.example.data.presets

import androidx.room.withTransaction
import com.example.data.local.AppDatabase
import com.example.data.local.dao.CategoryDao
import com.example.data.local.dao.SourceFeedDao
import com.example.data.local.dao.TrackedTopicDao
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.SourceFeedEntity
import com.example.data.local.entity.TrackedTopicEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant

@Serializable
data class PresetCategoryDto(
    val id: String,
    val parentId: String? = null,
    val title: String,
    val iconName: String = "AutoAwesome",
    val searchPromptHint: String = "",
    val isEnabled: Boolean = true,
    val sortOrder: Int = 100
)

@Serializable
data class PresetTrackedTopicDto(
    val query: String,
    val format: String = "ALL",
    val isEnabled: Boolean = true
)

@Serializable
data class PresetSourceFeedDto(
    val name: String,
    val url: String,
    val defaultCategoryId: String? = "tech_news",
    val isEnabled: Boolean = true
)

@Serializable
data class TechRadarNichePreset(
    val schemaVersion: Int = 1,
    val presetName: String = "TechRadar AI Preset",
    val exportedAtIso: String = "",
    val categories: List<PresetCategoryDto> = emptyList(),
    val trackedTopics: List<PresetTrackedTopicDto> = emptyList(),
    val sourceFeeds: List<PresetSourceFeedDto> = emptyList()
)

data class PresetImportSummary(
    val categoriesImported: Int,
    val topicsImported: Int,
    val feedsImported: Int
)

class NichePresetManager(
    private val database: AppDatabase,
    private val categoryDao: CategoryDao,
    private val trackedTopicDao: TrackedTopicDao,
    private val sourceFeedDao: SourceFeedDao
) {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun exportPresetJson(): String = withContext(Dispatchers.IO) {
        val categories = categoryDao.getAllCategoriesSync().map { cat ->
            PresetCategoryDto(
                id = cat.id,
                parentId = cat.parentId,
                title = cat.title,
                iconName = cat.iconName,
                searchPromptHint = cat.searchPromptHint,
                isEnabled = cat.isEnabled,
                sortOrder = cat.sortOrder
            )
        }
        val topics = trackedTopicDao.getAllTopicsSync().map { topic ->
            PresetTrackedTopicDto(
                query = topic.query,
                format = topic.format,
                isEnabled = topic.isEnabled
            )
        }
        val feeds = sourceFeedDao.getAllFeedsSync().map { feed ->
            PresetSourceFeedDto(
                name = feed.name,
                url = feed.url,
                defaultCategoryId = feed.defaultCategoryId ?: "tech_news",
                isEnabled = feed.isEnabled
            )
        }

        val payload = TechRadarNichePreset(
            schemaVersion = 1,
            presetName = "TechRadar AI Niche Preset",
            exportedAtIso = Instant.now().toString(),
            categories = categories,
            trackedTopics = topics,
            sourceFeeds = feeds
        )
        json.encodeToString(payload)
    }

    suspend fun importPresetJson(rawJson: String): Result<PresetImportSummary> = withContext(Dispatchers.IO) {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Выбранный JSON-файл пуст"))
        }

        val parsed = runCatching {
            json.decodeFromString<TechRadarNichePreset>(trimmed)
        }.getOrElse { err ->
            return@withContext Result.failure(
                IllegalArgumentException("Некорректный формат JSON-пресета: ${err.message ?: "ошибка разбора"}")
            )
        }

        if (parsed.categories.isEmpty() && parsed.trackedTopics.isEmpty() && parsed.sourceFeeds.isEmpty()) {
            return@withContext Result.failure(
                IllegalArgumentException("Пресет не содержит категорий, тем или источников")
            )
        }

        var catCount = 0
        var topicCount = 0
        var feedCount = 0

        runCatching {
            database.withTransaction {
                val validCategories = parsed.categories
                    .filter { it.id.isNotBlank() && it.title.isNotBlank() }
                    .map { dto ->
                        CategoryEntity(
                            id = dto.id.trim(),
                            parentId = dto.parentId?.trim()?.takeIf { it.isNotEmpty() },
                            title = dto.title.trim().take(48),
                            iconName = dto.iconName.trim().ifBlank { "AutoAwesome" },
                            searchPromptHint = dto.searchPromptHint.trim().ifBlank { dto.title.trim() },
                            isEnabled = dto.isEnabled,
                            sortOrder = dto.sortOrder
                        )
                    }
                if (validCategories.isNotEmpty()) {
                    categoryDao.upsertAll(validCategories)
                    catCount = validCategories.size
                }

                val existingCategoryIds = categoryDao.getAllCategoriesSync().map { it.id }.toSet()
                val fallbackCatId = existingCategoryIds.firstOrNull() ?: "tech_news"

                val validTopics = parsed.trackedTopics
                    .filter { it.query.trim().length >= 2 }
                for (topic in validTopics) {
                    val safeFormat = topic.format.uppercase().let {
                        if (it in setOf("ALL", "ARTICLES", "VIDEO", "NEWS")) it else "ALL"
                    }
                    trackedTopicDao.upsert(
                        TrackedTopicEntity(
                            query = topic.query.trim(),
                            format = safeFormat,
                            isEnabled = topic.isEnabled
                        )
                    )
                    topicCount++
                }

                val existingFeedsByUrl = sourceFeedDao.getAllFeedsSync()
                    .associateBy { it.url.trim() }

                val validFeeds = parsed.sourceFeeds
                    .filter { dto ->
                        val url = dto.url.trim()
                        dto.name.isNotBlank() && (url.startsWith("https://") || url.startsWith("http://"))
                    }
                for (feedDto in validFeeds) {
                    val cleanUrl = feedDto.url.trim()
                    val existing = existingFeedsByUrl[cleanUrl]
                    val targetCat = feedDto.defaultCategoryId?.trim()?.takeIf { it in existingCategoryIds }
                        ?: fallbackCatId
                    sourceFeedDao.insert(
                        SourceFeedEntity(
                            id = existing?.id ?: 0L,
                            name = feedDto.name.trim().take(60),
                            url = cleanUrl,
                            defaultCategoryId = targetCat,
                            isEnabled = feedDto.isEnabled
                        )
                    )
                    feedCount++
                }
            }
            PresetImportSummary(
                categoriesImported = catCount,
                topicsImported = topicCount,
                feedsImported = feedCount
            )
        }
    }
}
