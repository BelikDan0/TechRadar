package com.example.data.remote

import com.example.data.local.entity.CategoryEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit

/**
 * Free multi-source web & YouTube topic searcher (Habr Search + DuckDuckGo HTML + YouTube +
 * HN Algolia API + Dev.to) respecting pre-search format, freshness, and language filters,
 * followed by strict-relevance Gemini translation & structuring.
 */
class WebTopicSearcher(
    private val groundingAgentService: GroundingAgentService,
    private val youTubeSearcher: YouTubeSearcher,
    private val httpClient: OkHttpClient = defaultSearchClient(),
    private val json: Json = Json { ignoreUnknownKeys = true }
) {
    companion object {
        private const val MAX_CANDIDATES_FOR_AI = 12
        private const val ENRICH_TIMEOUT_MS = 4_500
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

        private fun defaultSearchClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    suspend fun searchWebByTopic(
        query: String,
        filters: WebSearchFilters,
        connectionConfig: GeminiConnectionConfig,
        modelId: String,
        activeCategories: List<CategoryEntity>
    ): Result<List<AgentActionDto>> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) {
            return@withContext Result.success(emptyList())
        }
        if (!connectionConfig.useGasProxy && connectionConfig.normalizedApiKey.isEmpty()) {
            return@withContext Result.failure(
                InvalidApiKeyException("Укажите Gemini API Key или включите GAS-шлюз в Настройках для поиска и перевода материалов")
            )
        }

        val ruOnly = filters.language == SearchLanguageFilter.RU_ONLY

        // 0. For RU+EN mode, expand user query into both queryRu and queryEn via 1 lightweight Gemini call
        val bilingualPair: BilingualQueryPair? = if (!ruOnly) {
            groundingAgentService.expandBilingualQuery(
                connectionConfig = connectionConfig,
                modelId = modelId,
                rawQuery = cleanQuery
            )
        } else {
            null
        }
        val queryRu = bilingualPair?.queryRu ?: cleanQuery
        val queryEn = bilingualPair?.queryEn ?: cleanQuery

        // 1. Dispatch free source searchers in parallel across RU and EN sources
        val rawLists: List<List<RawRssItem>> = coroutineScope {
            val tasks = buildList {
                when (filters.format) {
                    SearchFormatFilter.VIDEO -> {
                        add(async {
                            runCatching {
                                youTubeSearcher.searchVideos(
                                    query = queryRu,
                                    freshness = filters.freshness,
                                    language = SearchLanguageFilter.RU_ONLY,
                                    maxResults = if (ruOnly) 8 else 5,
                                    localeOverride = "ru"
                                )
                            }.getOrDefault(emptyList())
                        })
                        if (!ruOnly) {
                            add(async {
                                runCatching {
                                    youTubeSearcher.searchVideos(
                                        query = queryEn,
                                        freshness = filters.freshness,
                                        language = SearchLanguageFilter.RU_EN,
                                        maxResults = 5,
                                        localeOverride = "en"
                                    )
                                }.getOrDefault(emptyList())
                            })
                        }
                    }

                    SearchFormatFilter.NEWS -> {
                        add(async {
                            runCatching { searchHabr(queryRu, filters.freshness, targetType = "posts") }
                                .getOrDefault(emptyList())
                        })
                        add(async {
                            runCatching {
                                searchDuckDuckGo("$queryRu новости", filters.freshness, regionKl = "ru-ru")
                            }.getOrDefault(emptyList())
                        })
                        if (!ruOnly) {
                            add(async {
                                runCatching { searchHackerNewsAlgolia(queryEn, filters.freshness) }
                                    .getOrDefault(emptyList())
                            })
                            add(async {
                                runCatching {
                                    searchDuckDuckGo("$queryEn news", filters.freshness, regionKl = "us-en")
                                }.getOrDefault(emptyList())
                            })
                        }
                    }

                    SearchFormatFilter.ARTICLES -> {
                        add(async {
                            runCatching { searchHabr(queryRu, filters.freshness, targetType = "posts") }
                                .getOrDefault(emptyList())
                        })
                        add(async {
                            runCatching {
                                searchDuckDuckGo(queryRu, filters.freshness, regionKl = "ru-ru")
                            }.getOrDefault(emptyList())
                        })
                        if (!ruOnly) {
                            add(async {
                                runCatching { searchDevTo(queryEn) }.getOrDefault(emptyList())
                            })
                            add(async {
                                runCatching { searchHackerNewsAlgolia(queryEn, filters.freshness) }
                                    .getOrDefault(emptyList())
                            })
                            add(async {
                                runCatching {
                                    searchDuckDuckGo(queryEn, filters.freshness, regionKl = "us-en")
                                }.getOrDefault(emptyList())
                            })
                        }
                    }

                    SearchFormatFilter.ALL -> {
                        // RU sources
                        add(async {
                            runCatching { searchHabr(queryRu, filters.freshness, targetType = "posts") }
                                .getOrDefault(emptyList())
                        })
                        add(async {
                            runCatching {
                                youTubeSearcher.searchVideos(
                                    query = queryRu,
                                    freshness = filters.freshness,
                                    language = SearchLanguageFilter.RU_ONLY,
                                    maxResults = 3,
                                    localeOverride = "ru"
                                )
                            }.getOrDefault(emptyList())
                        })
                        add(async {
                            runCatching {
                                searchDuckDuckGo(queryRu, filters.freshness, regionKl = "ru-ru")
                            }.getOrDefault(emptyList())
                        })
                        // EN sources in parallel
                        if (!ruOnly) {
                            add(async {
                                runCatching { searchHackerNewsAlgolia(queryEn, filters.freshness) }
                                    .getOrDefault(emptyList())
                            })
                            add(async {
                                runCatching { searchDevTo(queryEn) }.getOrDefault(emptyList())
                            })
                            add(async {
                                runCatching {
                                    searchDuckDuckGo(queryEn, filters.freshness, regionKl = "us-en")
                                }.getOrDefault(emptyList())
                            })
                            add(async {
                                runCatching {
                                    youTubeSearcher.searchVideos(
                                        query = queryEn,
                                        freshness = filters.freshness,
                                        language = SearchLanguageFilter.RU_EN,
                                        maxResults = 3,
                                        localeOverride = "en"
                                    )
                                }.getOrDefault(emptyList())
                            })
                        }
                    }
                }
            }
            tasks.awaitAll()
        }

        // 2. Round-robin interleave & deduplicate across active RU + EN sources
        val merged = mutableListOf<RawRssItem>()
        val seenUrls = mutableSetOf<String>()
        val maxDepth = rawLists.maxOfOrNull { it.size } ?: 0
        for (i in 0 until maxDepth) {
            for (list in rawLists) {
                if (i < list.size) {
                    val item = list[i]
                    val normalized = item.sourceUrl.trimEnd('/')
                    if (seenUrls.add(normalized)) {
                        merged.add(item)
                    }
                }
            }
            if (merged.size >= MAX_CANDIDATES_FOR_AI) break
        }

        val topCandidates = merged.take(MAX_CANDIDATES_FOR_AI)
        if (topCandidates.isEmpty()) {
            return@withContext Result.success(emptyList())
        }

        // 3. Enrich web articles (skip YouTube videos which already have clean metadata & thumbnail)
        val semaphore = Semaphore(4)
        val enriched = coroutineScope {
            topCandidates.map { candidate ->
                async {
                    if (candidate.contentTypeHint == "VIDEO") {
                        candidate
                    } else {
                        semaphore.withPermit { enrichCandidate(candidate) }
                    }
                }
            }.awaitAll()
        }

        // 4. Send to Gemini with strict relevance enforcement & bilingual translation
        groundingAgentService.curateWebSearchCandidates(
            connectionConfig = connectionConfig,
            modelId = modelId,
            query = cleanQuery,
            candidates = enriched,
            activeCategories = activeCategories,
            filters = filters,
            bilingualQueries = bilingualPair
        )
    }

    private fun searchHabr(
        query: String,
        freshness: SearchFreshnessFilter,
        targetType: String
    ): List<RawRssItem> {
        val order = when (freshness) {
            SearchFreshnessFilter.ALL_TIME -> "relevance"
            SearchFreshnessFilter.MONTH, SearchFreshnessFilter.WEEK -> "date"
        }
        val url = "https://habr.com/ru/search/".toHttpUrl().newBuilder()
            .addQueryParameter("q", query)
            .addQueryParameter("target_type", targetType)
            .addQueryParameter("order", order)
            .build()

        val html = fetchString(url.toString()) ?: return emptyList()
        val doc = Jsoup.parse(html, "https://habr.com")
        val articles = doc.select("article.tm-articles-list__item")
        val results = mutableListOf<RawRssItem>()

        for (article in articles.take(5)) {
            val titleLink = article.selectFirst("a.tm-title__link, h2 a[href*=/articles/], h2 a[href*=/news/]")
                ?: continue
            val title = titleLink.text().trim()
            val href = titleLink.absUrl("href").trim()
            if (title.isBlank() || !href.startsWith("http")) continue

            val snippet = article.selectFirst(".article-formatted-body, .tm-article-snippet__lead, p")
                ?.text()?.trim().orEmpty()
            val img = article.selectFirst("img.tm-article-snippet__lead-image, img[src]")
                ?.absUrl("src")?.takeIf { it.startsWith("http") }

            results.add(
                RawRssItem(
                    sourceName = "Habr",
                    sourceUrl = href,
                    title = title,
                    snippet = snippet.ifBlank { title }.take(1_000),
                    imageUrl = img,
                    publishedDateIso = null,
                    defaultCategoryId = "dev_articles"
                )
            )
        }
        return results
    }

    private fun searchDuckDuckGo(
        query: String,
        freshness: SearchFreshnessFilter,
        regionKl: String? = null
    ): List<RawRssItem> {
        val urlBuilder = "https://html.duckduckgo.com/html/".toHttpUrl().newBuilder()
            .addQueryParameter("q", query)
        when (freshness) {
            SearchFreshnessFilter.WEEK -> urlBuilder.addQueryParameter("df", "w")
            SearchFreshnessFilter.MONTH -> urlBuilder.addQueryParameter("df", "m")
            SearchFreshnessFilter.ALL_TIME -> Unit
        }
        if (!regionKl.isNullOrBlank()) {
            urlBuilder.addQueryParameter("kl", regionKl)
        }

        val html = fetchString(urlBuilder.build().toString()) ?: return emptyList()
        val doc = Jsoup.parse(html, "https://html.duckduckgo.com")
        val blocks = doc.select(".result, .web-result")
        val results = mutableListOf<RawRssItem>()

        for (block in blocks) {
            if (results.size >= 5) break
            val linkEl = block.selectFirst("a.result__a") ?: continue
            val title = linkEl.text().trim()
            val rawHref = linkEl.attr("href").trim()
            val resolvedUrl = resolveDuckDuckGoUrl(rawHref) ?: continue
            if (title.isBlank()) continue

            val snippet = block.selectFirst(".result__snippet")?.text()?.trim().orEmpty()
            val host = runCatching { java.net.URI(resolvedUrl).host?.removePrefix("www.") }.getOrNull()
                ?: "Web"

            results.add(
                RawRssItem(
                    sourceName = host,
                    sourceUrl = resolvedUrl,
                    title = title,
                    snippet = snippet.ifBlank { title }.take(1_000),
                    imageUrl = null,
                    publishedDateIso = null,
                    defaultCategoryId = null
                )
            )
        }
        return results
    }

    private fun resolveDuckDuckGoUrl(rawHref: String): String? {
        if (rawHref.isBlank()) return null
        val uddgIndex = rawHref.indexOf("uddg=")
        if (uddgIndex >= 0) {
            val tail = rawHref.substring(uddgIndex + 5)
            val encoded = tail.substringBefore('&')
            val decoded = runCatching {
                URLDecoder.decode(encoded, StandardCharsets.UTF_8.name())
            }.getOrNull()
            if (!decoded.isNullOrBlank() &&
                (decoded.startsWith("https://") || decoded.startsWith("http://"))
            ) {
                return decoded
            }
        }
        return if (rawHref.startsWith("https://") || rawHref.startsWith("http://")) rawHref else null
    }

    private fun searchHackerNewsAlgolia(
        query: String,
        freshness: SearchFreshnessFilter
    ): List<RawRssItem> {
        val urlBuilder = "https://hn.algolia.com/api/v1/search".toHttpUrl().newBuilder()
            .addQueryParameter("query", query)
            .addQueryParameter("tags", "story")
            .addQueryParameter("hitsPerPage", "6")

        val cutoffSeconds = when (freshness) {
            SearchFreshnessFilter.WEEK -> Instant.now().minus(7, ChronoUnit.DAYS).epochSecond
            SearchFreshnessFilter.MONTH -> Instant.now().minus(30, ChronoUnit.DAYS).epochSecond
            SearchFreshnessFilter.ALL_TIME -> null
        }
        if (cutoffSeconds != null) {
            urlBuilder.addQueryParameter("numericFilters", "created_at_i>$cutoffSeconds")
        }

        val body = fetchString(urlBuilder.build().toString()) ?: return emptyList()
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return emptyList()
        val hits = root["hits"]?.jsonArray ?: return emptyList()

        val results = mutableListOf<RawRssItem>()
        for (hitEl in hits) {
            val hit = hitEl.jsonObject
            val title = hit["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val storyUrl = hit["url"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (title.isBlank() || !storyUrl.startsWith("http")) continue

            val storyText = hit["story_text"]?.jsonPrimitive?.contentOrNull
                ?.let { Jsoup.parse(it).text().trim() }
                .orEmpty()
            val createdAt = hit["created_at"]?.jsonPrimitive?.contentOrNull

            results.add(
                RawRssItem(
                    sourceName = "Hacker News",
                    sourceUrl = storyUrl,
                    title = title,
                    snippet = storyText.ifBlank { title }.take(1_000),
                    imageUrl = null,
                    publishedDateIso = createdAt,
                    defaultCategoryId = "tech_news"
                )
            )
        }
        return results
    }

    private fun searchDevTo(query: String): List<RawRssItem> {
        val url = "https://dev.to/search/feed_content".toHttpUrl().newBuilder()
            .addQueryParameter("per_page", "5")
            .addQueryParameter("page", "0")
            .addQueryParameter("search_fields", query)
            .addQueryParameter("class_name", "Article")
            .build()

        val body = fetchString(url.toString()) ?: return emptyList()
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return emptyList()
        val items = root["result"]?.jsonArray ?: return emptyList()

        val results = mutableListOf<RawRssItem>()
        for (itemEl in items) {
            val obj = itemEl.jsonObject
            val title = obj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val path = obj["path"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (title.isBlank() || path.isBlank()) continue

            val fullUrl = if (path.startsWith("http")) path else "https://dev.to$path"
            val img = obj["main_image"]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("http") }

            results.add(
                RawRssItem(
                    sourceName = "Dev.to",
                    sourceUrl = fullUrl,
                    title = title,
                    snippet = title,
                    imageUrl = img,
                    publishedDateIso = null,
                    defaultCategoryId = "dev_articles"
                )
            )
        }
        return results
    }

    private fun enrichCandidate(item: RawRssItem): RawRssItem {
        return runCatching {
            val doc = Jsoup.connect(item.sourceUrl)
                .userAgent(USER_AGENT)
                .timeout(ENRICH_TIMEOUT_MS)
                .followRedirects(true)
                .maxBodySize(1_000_000)
                .ignoreHttpErrors(true)
                .get()

            val ogImage = item.imageUrl ?: listOf(
                doc.selectFirst("meta[property=og:image]")?.absUrl("content"),
                doc.selectFirst("meta[name=twitter:image]")?.absUrl("content")
            ).firstOrNull { !it.isNullOrBlank() && it.startsWith("http") }

            val snippet = if (item.snippet.length < 220) {
                val ogDesc = doc.selectFirst("meta[property=og:description]")?.attr("content").orEmpty()
                val metaDesc = doc.selectFirst("meta[name=description]")?.attr("content").orEmpty()
                val paragraphs = doc.select("article p, main p, p")
                    .asSequence()
                    .map { it.text().trim() }
                    .filter { it.length >= 40 }
                    .take(5)
                    .joinToString(" ")
                listOf(paragraphs, ogDesc, metaDesc, item.snippet).maxByOrNull { it.length }.orEmpty().take(1_200)
            } else {
                item.snippet
            }

            item.copy(imageUrl = ogImage, snippet = snippet.ifBlank { item.snippet })
        }.getOrDefault(item)
    }

    private fun fetchString(url: String): String? {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept-Language", "ru-RU,ru;q=0.9,en-US;q=0.8,en;q=0.7")
            .get()
            .build()

        return httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            response.body?.string()
        }
    }
}
