package com.example.data.notifications

import com.example.data.local.dao.ArticleDao
import com.example.data.local.entity.ArticleEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.util.Locale
import kotlin.math.exp

data class ScoredRecommendation(
    val article: ArticleEntity,
    val score: Double,
    val reason: String
)

/**
 * Purely local Room-based recommendation engine (zero Gemini API calls).
 * Ranks unread & unnotified articles (`isRead == false && notifiedAt == null`) using:
 *   importanceScore + freshness + category/tag affinity learned from Favorites (`isBookmarked`)
 *   and deeply read articles (`isFullLoaded`).
 */
class SmartRecommendationEngine(
    private val articleDao: ArticleDao
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun pickTopRecommendation(nowMillis: Long = System.currentTimeMillis()): ScoredRecommendation? =
        withContext(Dispatchers.IO) {
            val allArticles = articleDao.getAllArticlesSync()
            if (allArticles.isEmpty()) return@withContext null

            val candidates = allArticles.filter { !it.isRead && it.notifiedAt == null }
            if (candidates.isEmpty()) return@withContext null

            scoreCandidates(allArticles, candidates, nowMillis).maxByOrNull { it.score }
        }

    /**
     * Picks the best article for the manual "Test notification" button.
     * Prefers unread & unnotified, falls back to unread, then any article in Room.
     */
    suspend fun pickForTestNotification(nowMillis: Long = System.currentTimeMillis()): ScoredRecommendation? =
        withContext(Dispatchers.IO) {
            val allArticles = articleDao.getAllArticlesSync()
            if (allArticles.isEmpty()) return@withContext null

            val primaryPool = allArticles.filter { !it.isRead && it.notifiedAt == null }
            val fallbackPool = when {
                primaryPool.isNotEmpty() -> primaryPool
                allArticles.any { !it.isRead } -> allArticles.filter { !it.isRead }
                else -> allArticles
            }

            scoreCandidates(allArticles, fallbackPool, nowMillis).maxByOrNull { it.score }
        }

    private fun scoreCandidates(
        allArticles: List<ArticleEntity>,
        candidates: List<ArticleEntity>,
        nowMillis: Long
    ): List<ScoredRecommendation> {
        val categoryWeights = mutableMapOf<String, Double>()
        val tagWeights = mutableMapOf<String, Double>()
        val contentTypeWeights = mutableMapOf<String, Double>()

        // Learn personal preferences strictly from local Favorites & full-loaded articles
        for (item in allArticles) {
            val signalWeight = when {
                item.isBookmarked && item.isFullLoaded -> 3.0
                item.isBookmarked -> 2.2
                item.isFullLoaded -> 1.3
                else -> 0.0
            }
            if (signalWeight <= 0.0) continue

            categoryWeights[item.categoryId] = (categoryWeights[item.categoryId] ?: 0.0) + signalWeight
            contentTypeWeights[item.contentType] = (contentTypeWeights[item.contentType] ?: 0.0) + (signalWeight * 0.4)
            decodeTags(item.tagsJson).forEach { tag ->
                tagWeights[tag] = (tagWeights[tag] ?: 0.0) + signalWeight
            }
        }

        val maxCategoryWeight = categoryWeights.values.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
        val maxTagWeight = tagWeights.values.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
        val maxTypeWeight = contentTypeWeights.values.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0

        return candidates.map { candidate ->
            // 1. Editorial importance (1..10 -> 10..100 pts)
            val importancePoints = candidate.importanceScore.coerceIn(1, 10) * 10.0

            // 2. Freshness decay (up to 25 pts, ~7-day half-life)
            val ageDays = ((nowMillis - candidate.downloadedAt).coerceAtLeast(0L)) / (1000.0 * 60.0 * 60.0 * 24.0)
            val freshnessPoints = 25.0 * exp(-ageDays / 7.0)

            // 3. Category match with Favorites / Full-loaded history (up to 30 pts)
            val catWeight = categoryWeights[candidate.categoryId] ?: 0.0
            val categoryPoints = if (catWeight > 0.0) (catWeight / maxCategoryWeight) * 30.0 else 0.0

            // 4. Tag overlap with Favorites / Full-loaded history (up to 25 pts)
            val candidateTags = decodeTags(candidate.tagsJson)
            val tagRaw = candidateTags.sumOf { tagWeights[it] ?: 0.0 }
            val tagPoints = if (tagRaw > 0.0) {
                (tagRaw / (maxTagWeight * 2.0)).coerceAtMost(1.0) * 25.0
            } else {
                0.0
            }

            // 5. Format affinity & full-loaded bonus (up to 10 pts)
            val typeWeight = contentTypeWeights[candidate.contentType] ?: 0.0
            val typePoints = if (typeWeight > 0.0) (typeWeight / maxTypeWeight) * 6.0 else 0.0
            val fullBonus = if (candidate.isFullLoaded) 4.0 else 0.0

            val total = importancePoints + freshnessPoints + categoryPoints + tagPoints + typePoints + fullBonus

            val reason = when {
                categoryPoints >= 15.0 || tagPoints >= 12.0 -> "По вашим интересам из Избранного"
                candidate.importanceScore >= 8 -> "Высокая важность (${candidate.importanceScore}/10)"
                else -> "Свежий материал в базе"
            }

            ScoredRecommendation(
                article = candidate,
                score = total,
                reason = reason
            )
        }
    }

    private fun decodeTags(tagsJson: String): List<String> =
        runCatching { json.decodeFromString<List<String>>(tagsJson) }
            .getOrDefault(emptyList())
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotEmpty() }
}
