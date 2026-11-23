package com.example.data.remote

import com.example.data.local.entity.SourceFeedEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit

data class RawRssItem(
    val sourceName: String,
    val sourceUrl: String,
    val title: String,
    val snippet: String,
    val imageUrl: String?,
    val publishedDateIso: String?,
    val defaultCategoryId: String?,
    val contentTypeHint: String? = null,
    val videoDuration: String? = null,
    val channelName: String? = null
)

class RssWebFetcher(
    private val httpClient: OkHttpClient = defaultFeedClient()
) {
    companion object {
        private const val MAX_ITEMS_PER_FEED = 5
        private const val MAX_TOTAL_CANDIDATES = 16
        private const val PAGE_ENRICH_TIMEOUT_MS = 4_000
        private const val FEED_ASYNC_TIMEOUT_MS = 8_000L
        private const val ENRICH_ASYNC_TIMEOUT_MS = 5_000L
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) TechRadarAI/1.0"

        private fun defaultFeedClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .callTimeout(8, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    suspend fun fetchFreshCandidates(
        feeds: List<SourceFeedEntity>,
        existingUrls: Set<String>,
        customTopicQuery: String? = null,
        maxCandidates: Int = MAX_TOTAL_CANDIDATES
    ): List<RawRssItem> = withContext(Dispatchers.IO) {
        if (feeds.isEmpty()) return@withContext emptyList()
        val effectiveLimit = maxCandidates.coerceIn(4, 28)

        // 1. Download and parse all active RSS/Atom feeds concurrently with strict timeout so blocked sites never hang
        val perFeedResults: List<List<RawRssItem>> = coroutineScope {
            feeds.map { feed ->
                async {
                    withTimeoutOrNull(FEED_ASYNC_TIMEOUT_MS) {
                        runCatching { fetchSingleFeed(feed, existingUrls) }
                            .getOrDefault(emptyList())
                    } ?: emptyList()
                }
            }.awaitAll()
        }

        // 2. Round-robin interleave so every source gets fair representation
        val interleaved = mutableListOf<RawRssItem>()
        val seenUrls = existingUrls.toMutableSet()
        val maxDepth = perFeedResults.maxOfOrNull { it.size } ?: 0
        for (i in 0 until maxDepth) {
            for (feedItems in perFeedResults) {
                if (i < feedItems.size) {
                    val item = feedItems[i]
                    if (seenUrls.add(item.sourceUrl)) {
                        interleaved.add(item)
                    }
                }
            }
        }

        // 3. If user gave a custom topic query, prioritize matching items first
        val keywords = customTopicQuery
            ?.trim()
            ?.lowercase(Locale.getDefault())
            ?.split(Regex("[\\s,;]+"))
            ?.filter { it.length >= 2 }
            .orEmpty()

        val ordered = if (keywords.isNotEmpty()) {
            interleaved.sortedByDescending { item ->
                val haystack = "${item.title} ${item.snippet} ${item.sourceName}".lowercase(Locale.getDefault())
                keywords.count { kw -> kw in haystack }
            }
        } else {
            interleaved
        }.take(effectiveLimit)

        // 4. Enrich items missing og:image or with very short snippets (bounded concurrency + strict timeout)
        val semaphore = Semaphore(5)
        coroutineScope {
            ordered.map { item ->
                async {
                    if (item.contentTypeHint == "VIDEO" ||
                        (item.imageUrl != null && item.snippet.length >= 260)
                    ) {
                        item
                    } else {
                        semaphore.withPermit {
                            withTimeoutOrNull(ENRICH_ASYNC_TIMEOUT_MS) {
                                enrichFromArticlePage(item)
                            } ?: item
                        }
                    }
                }
            }.awaitAll()
        }
    }

    private fun fetchSingleFeed(
        feed: SourceFeedEntity,
        existingUrls: Set<String>
    ): List<RawRssItem> {
        val request = Request.Builder()
            .url(feed.url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml")
            .get()
            .build()

        val xml = httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return emptyList()
            response.body?.string().orEmpty()
        }
        if (xml.isBlank()) return emptyList()

        val doc = Jsoup.parse(xml, feed.url, Parser.xmlParser())
        val rssItems = doc.select("item")
        val entries = if (rssItems.isNotEmpty()) rssItems else doc.select("entry")

        val results = mutableListOf<RawRssItem>()
        for (element in entries) {
            if (results.size >= MAX_ITEMS_PER_FEED) break
            val parsed = parseEntry(element, feed) ?: continue
            if (parsed.sourceUrl in existingUrls) continue
            results.add(parsed)
        }
        return results
    }

    private fun parseEntry(element: Element, feed: SourceFeedEntity): RawRssItem? {
        val title = cleanText(element.selectFirst("title")?.text().orEmpty())
        if (title.isBlank()) return null

        val ytVideoId = element.selectFirst("yt|videoId")?.text()?.trim()?.takeIf { it.length == 11 }
        val isYouTubeFeed = ytVideoId != null ||
            feed.url.contains("youtube.com/feeds/videos.xml", ignoreCase = true)

        val link = extractEntryLink(element)
            ?: ytVideoId?.let { "https://www.youtube.com/watch?v=$it" }
            ?: return null

        val resolvedVideoId = ytVideoId ?: YouTubeSearcher.extractVideoId(link)

        val rawHtml = element.selectFirst("media|group > media|description")?.text()
            ?.takeIf { it.isNotBlank() }
            ?: element.selectFirst("media|description")?.text()?.takeIf { it.isNotBlank() }
            ?: element.selectFirst("content|encoded")?.text()?.takeIf { it.isNotBlank() }
            ?: element.selectFirst("content")?.text()?.takeIf { it.isNotBlank() }
            ?: element.selectFirst("description")?.text()?.takeIf { it.isNotBlank() }
            ?: element.selectFirst("summary")?.text().orEmpty()

        val cleanedSnippet = cleanHtmlSnippet(rawHtml).take(1_200)
        val imageUrl = extractFeedImage(element, rawHtml)
            ?: resolvedVideoId?.let { YouTubeSearcher.buildThumbnailUrl(it) }
        val rawDate = element.selectFirst("pubDate")?.text()
            ?: element.selectFirst("published")?.text()
            ?: element.selectFirst("updated")?.text()
        val channelName = if (isYouTubeFeed) {
            cleanText(element.selectFirst("author > name")?.text().orEmpty()).ifBlank { feed.name }
        } else {
            null
        }

        return RawRssItem(
            sourceName = if (isYouTubeFeed && channelName != null) "YouTube · $channelName" else feed.name,
            sourceUrl = link,
            title = title,
            snippet = cleanedSnippet.ifBlank { title },
            imageUrl = imageUrl,
            publishedDateIso = normalizeDateToIso(rawDate),
            defaultCategoryId = feed.defaultCategoryId,
            contentTypeHint = if (isYouTubeFeed) "VIDEO" else null,
            videoDuration = null,
            channelName = channelName
        )
    }

    private fun extractEntryLink(element: Element): String? {
        // Atom <link rel="alternate" href="..."/> or <link href="..."/>
        val atomAlt = element.select("link[rel=alternate]").firstOrNull()?.attr("href")?.trim()
        if (!atomAlt.isNullOrBlank() && atomAlt.startsWith("http")) return atomAlt

        val atomHref = element.selectFirst("link[href]")?.attr("href")?.trim()
        if (!atomHref.isNullOrBlank() && atomHref.startsWith("http")) return atomHref

        // RSS <link>https://...</link>
        val rssLink = element.selectFirst("link")?.text()?.trim()
        if (!rssLink.isNullOrBlank() && rssLink.startsWith("http")) return rssLink

        val guid = element.selectFirst("guid")?.text()?.trim()
        if (!guid.isNullOrBlank() && guid.startsWith("http")) return guid

        return null
    }

    private fun extractFeedImage(element: Element, rawHtml: String): String? {
        val mediaContent = element.selectFirst("media|content[url]")?.attr("url")?.trim()
        if (!mediaContent.isNullOrBlank() && mediaContent.startsWith("http")) return mediaContent

        val mediaThumb = element.selectFirst("media|thumbnail[url]")?.attr("url")?.trim()
        if (!mediaThumb.isNullOrBlank() && mediaThumb.startsWith("http")) return mediaThumb

        val enclosure = element.selectFirst("enclosure[url]")
        if (enclosure != null) {
            val type = enclosure.attr("type").lowercase(Locale.ROOT)
            val url = enclosure.attr("url").trim()
            if (url.startsWith("http") && (type.isBlank() || type.startsWith("image/"))) {
                return url
            }
        }

        if (rawHtml.contains("<img", ignoreCase = true)) {
            val htmlDoc = Jsoup.parseBodyFragment(rawHtml)
            val imgSrc = htmlDoc.selectFirst("img[src]")?.attr("src")?.trim()
            if (!imgSrc.isNullOrBlank() && imgSrc.startsWith("http")) {
                return imgSrc
            }
        }
        return null
    }

    private fun enrichFromArticlePage(item: RawRssItem): RawRssItem {
        return runCatching {
            val doc = Jsoup.connect(item.sourceUrl)
                .userAgent(USER_AGENT)
                .timeout(PAGE_ENRICH_TIMEOUT_MS)
                .followRedirects(true)
                .maxBodySize(1_200_000)
                .ignoreHttpErrors(true)
                .get()

            val ogImage = item.imageUrl ?: listOf(
                doc.selectFirst("meta[property=og:image]")?.absUrl("content"),
                doc.selectFirst("meta[property=og:image:secure_url]")?.absUrl("content"),
                doc.selectFirst("meta[name=twitter:image]")?.absUrl("content")
            ).firstOrNull { !it.isNullOrBlank() && it.startsWith("http") }

            val enrichedSnippet = if (item.snippet.length < 260) {
                val metaDesc = doc.selectFirst("meta[name=description]")?.attr("content").orEmpty()
                val ogDesc = doc.selectFirst("meta[property=og:description]")?.attr("content").orEmpty()
                val paragraphs = doc.select("article p, main p, p")
                    .asSequence()
                    .map { it.text().trim() }
                    .filter { it.length >= 40 }
                    .take(6)
                    .joinToString(" ")
                val bestText = listOf(paragraphs, ogDesc, metaDesc, item.snippet)
                    .maxByOrNull { it.length }
                    .orEmpty()
                bestText.take(1_400)
            } else {
                item.snippet
            }

            item.copy(
                imageUrl = ogImage,
                snippet = enrichedSnippet.ifBlank { item.snippet }
            )
        }.getOrDefault(item)
    }

    private fun cleanHtmlSnippet(html: String): String {
        if (html.isBlank()) return ""
        return cleanText(Jsoup.parse(html).text())
    }

    private fun cleanText(text: String): String =
        text.replace(Regex("\\s+"), " ").trim()

    private fun normalizeDateToIso(rawDate: String?): String? {
        val trimmed = rawDate?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        return runCatching {
            ZonedDateTime.parse(trimmed, DateTimeFormatter.RFC_1123_DATE_TIME)
                .toInstant()
                .toString()
        }.getOrElse {
            runCatching {
                ZonedDateTime.parse(trimmed, DateTimeFormatter.ISO_DATE_TIME)
                    .toInstant()
                    .toString()
            }.getOrNull() ?: trimmed.take(32)
        }
    }
}
