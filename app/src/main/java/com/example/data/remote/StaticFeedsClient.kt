package com.example.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class StaticFeedItem(
    val domainId: String,
    val action: AgentActionDto
)

data class StaticFeedsFetchResult(
    val items: List<StaticFeedItem>,
    val succeededDomains: List<String>,
    val failedDomains: List<String>,
    val totalFetchedFromServer: Int
)

/**
 * High-speed parallel client for pre-built static JSON feeds hosted on Netlify / GitHub Pages
 * (e.g. `https://jade-beijinho-b7e2cc.netlify.app/feeds/<domainId>.json`).
 * Works instantaneously without VPN and spends 0 Gemini tokens.
 */
class StaticFeedsClient(
    private val httpClient: OkHttpClient = defaultFastClient()
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    companion object {
        private const val PER_DOMAIN_TIMEOUT_MS = 8_000L
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) TechRadarAI/1.0"

        private fun defaultFastClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .callTimeout(8, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    suspend fun fetchFeedsForDomains(
        baseUrl: String,
        domainIds: List<String>
    ): StaticFeedsFetchResult = withContext(Dispatchers.IO) {
        val cleanBase = normalizeBaseUrl(baseUrl)
        val uniqueDomains = domainIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (cleanBase == null || uniqueDomains.isEmpty()) {
            return@withContext StaticFeedsFetchResult(
                items = emptyList(),
                succeededDomains = emptyList(),
                failedDomains = uniqueDomains,
                totalFetchedFromServer = 0
            )
        }

        val perDomain: List<Pair<String, List<StaticFeedItem>?>> = coroutineScope {
            uniqueDomains.map { domainId ->
                async {
                    val result = withTimeoutOrNull(PER_DOMAIN_TIMEOUT_MS) {
                        runCatching { fetchSingleDomainFeed(cleanBase, domainId) }.getOrNull()
                    }
                    domainId to result
                }
            }.awaitAll()
        }

        val succeeded = mutableListOf<String>()
        val failed = mutableListOf<String>()
        val perDomainLists = mutableListOf<List<StaticFeedItem>>()

        for ((domainId, items) in perDomain) {
            if (items != null) {
                succeeded.add(domainId)
                perDomainLists.add(items)
            } else {
                failed.add(domainId)
            }
        }

        // Round-robin interleave so every selected domain gets fair representation in the batch
        val interleaved = mutableListOf<StaticFeedItem>()
        val seenUrls = HashSet<String>()
        val maxDepth = perDomainLists.maxOfOrNull { it.size } ?: 0
        for (i in 0 until maxDepth) {
            for (list in perDomainLists) {
                if (i < list.size) {
                    val item = list[i]
                    val normalizedUrl = item.action.sourceUrl.trim()
                    if (normalizedUrl.isNotEmpty() && seenUrls.add(normalizedUrl)) {
                        interleaved.add(item)
                    }
                }
            }
        }

        StaticFeedsFetchResult(
            items = interleaved,
            succeededDomains = succeeded,
            failedDomains = failed,
            totalFetchedFromServer = interleaved.size
        )
    }

    private fun fetchSingleDomainFeed(baseUrl: String, domainId: String): List<StaticFeedItem> {
        val url = "${baseUrl}${domainId}.json"
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .header("Cache-Control", "no-cache")
            .get()
            .build()

        val rawBody = httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("HTTP ${response.code} for $url")
            }
            response.body?.string().orEmpty()
        }
        if (rawBody.isBlank()) return emptyList()

        val root = json.parseToJsonElement(rawBody)
        val array = extractArticlesArray(root) ?: return emptyList()
        return array.mapNotNull { element ->
            parseFeedItem(element, fallbackDomainId = domainId)
        }
    }

    private fun extractArticlesArray(root: JsonElement): JsonArray? = when (root) {
        is JsonArray -> root
        is JsonObject -> {
            val directKeys = listOf("articles", "items", "actions", "feed", "data", "results")
            directKeys.firstNotNullOfOrNull { key ->
                when (val node = root[key]) {
                    is JsonArray -> node
                    is JsonObject -> {
                        directKeys.firstNotNullOfOrNull { nestedKey ->
                            node[nestedKey] as? JsonArray
                        }
                    }
                    else -> null
                }
            }
        }
        else -> null
    }

    private fun parseFeedItem(element: JsonElement, fallbackDomainId: String): StaticFeedItem? {
        val obj = runCatching { element.jsonObject }.getOrNull() ?: return null

        val sourceUrl = obj.firstString("sourceUrl", "source_url", "url", "link")
            ?.trim()
            ?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
            ?: return null

        val title = obj.firstString("title", "headline", "name")?.trim().orEmpty()
        if (title.isBlank()) return null

        val summaryShort = obj.firstString("summaryShort", "summary_short", "summary", "description")
            ?.trim()
            .orEmpty()
            .ifBlank { title }

        val fullContent = obj.firstString(
            "fullContentMarkdown",
            "full_content_markdown",
            "fullContent",
            "markdown",
            "content",
            "body"
        )?.trim().orEmpty().ifBlank { summaryShort }

        val domainId = obj.firstString("domainId", "domain_id", "domain")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: fallbackDomainId

        val categoryId = obj.firstString("categoryId", "category_id", "category")
            ?.trim()
            .orEmpty()

        val contentType = obj.firstString("contentType", "content_type", "type")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: "NEWS"

        val sourceName = obj.firstString("sourceName", "source_name", "source")
            ?.trim()
            .orEmpty()

        val imageUrl = obj.firstString("imageUrl", "image_url", "coverUrl", "cover_url", "image", "thumbnail")
            ?.trim()
            ?.takeIf { it.startsWith("http://") || it.startsWith("https://") }

        val keyTakeaways = obj.firstStringList("keyTakeaways", "key_takeaways", "takeaways", "bullets")
        val tags = obj.firstStringList("tags", "keywords", "labels")

        val difficulty = obj.firstString("difficulty", "level")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: "GENERAL"

        val publishedIso = obj.firstString(
            "publishedDateIso",
            "published_date_iso",
            "publishedAt",
            "published_at",
            "pubDate",
            "date"
        )?.trim()

        val videoDuration = obj.firstString("videoDuration", "video_duration", "duration")?.trim()
        val channelName = obj.firstString("channelName", "channel_name", "channel")?.trim()
        val importanceScore = obj.firstInt("importanceScore", "importance_score", "importance") ?: 6

        val action = AgentActionDto(
            command = "ADD_ARTICLE",
            categoryId = categoryId,
            suggestedSubcategoryTitle = null,
            contentType = contentType,
            title = title,
            summaryShort = summaryShort,
            keyTakeaways = keyTakeaways,
            fullContentMarkdown = fullContent,
            sourceName = sourceName,
            sourceUrl = sourceUrl,
            imageUrl = imageUrl,
            tags = tags,
            difficulty = difficulty,
            publishedDateIso = publishedIso,
            videoDuration = videoDuration,
            channelName = channelName,
            importanceScore = importanceScore
        )
        return StaticFeedItem(domainId = domainId, action = action)
    }

    private fun JsonObject.firstString(vararg keys: String): String? {
        for (key in keys) {
            val prim = this[key] as? JsonPrimitive ?: continue
            val content = prim.contentOrNull?.trim()
            if (!content.isNullOrEmpty()) return content
        }
        return null
    }

    private fun JsonObject.firstInt(vararg keys: String): Int? {
        for (key in keys) {
            val prim = this[key] as? JsonPrimitive ?: continue
            prim.intOrNull?.let { return it }
            prim.contentOrNull?.toIntOrNull()?.let { return it }
        }
        return null
    }

    private fun JsonObject.firstStringList(vararg keys: String): List<String> {
        for (key in keys) {
            val arr = runCatching { this[key]?.jsonArray }.getOrNull() ?: continue
            return arr.mapNotNull { runCatching { it.jsonPrimitive.contentOrNull?.trim() }.getOrNull() }
                .filter { it.isNotEmpty() }
        }
        return emptyList()
    }

    private fun normalizeBaseUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (!(trimmed.startsWith("https://") || trimmed.startsWith("http://"))) return null
        return trimmed.trimEnd('/') + "/"
    }
}
