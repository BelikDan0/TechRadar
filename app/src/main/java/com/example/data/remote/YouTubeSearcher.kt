package com.example.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.io.IOException
import java.util.concurrent.TimeUnit

enum class SearchFormatFilter(val label: String) {
    ALL("Всё"),
    ARTICLES("Статьи"),
    VIDEO("Видео (YouTube)"),
    NEWS("Новости")
}

enum class SearchFreshnessFilter(val label: String) {
    ALL_TIME("За всё время"),
    MONTH("За месяц"),
    WEEK("За неделю")
}

enum class SearchLanguageFilter(val label: String) {
    RU_EN("RU + EN (с переводом)"),
    RU_ONLY("Только RU")
}

data class WebSearchFilters(
    val format: SearchFormatFilter = SearchFormatFilter.ALL,
    val freshness: SearchFreshnessFilter = SearchFreshnessFilter.ALL_TIME,
    val language: SearchLanguageFilter = SearchLanguageFilter.RU_EN
)

data class YouTubeVideoContent(
    val videoId: String,
    val title: String,
    val channelName: String,
    val duration: String?,
    val description: String,
    val transcript: String?,
    val thumbnailUrl: String
)

/**
 * 100% free YouTube search & video metadata/transcript extractor using OkHttp + ytInitialData /
 * ytInitialPlayerResponse parsing (zero paid YouTube Data API keys required).
 */
class YouTubeSearcher(
    private val httpClient: OkHttpClient = defaultYouTubeClient(),
    private val json: Json = Json { ignoreUnknownKeys = true }
) {
    companion object {
        private const val DESKTOP_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
        private const val MAX_TRANSCRIPT_CHARS = 18_000
        private val CYRILLIC_REGEX = Regex("[А-Яа-яЁё]")
        private val VIDEO_ID_REGEX = Regex("(?:v=|youtu\\.be/|shorts/|embed/)([A-Za-z0-9_-]{11})")

        // YouTube `sp` search filter parameters (Video + Upload date)
        private const val SP_THIS_WEEK_VIDEOS = "EgQIAxAB"
        private const val SP_THIS_MONTH_VIDEOS = "EgQIBBAB"
        private const val SP_VIDEOS_ONLY = "EgIQAQ=="

        private fun defaultYouTubeClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()

        fun extractVideoId(url: String): String? =
            VIDEO_ID_REGEX.find(url)?.groupValues?.getOrNull(1)

        fun buildThumbnailUrl(videoId: String): String =
            "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
    }

    suspend fun searchVideos(
        query: String,
        freshness: SearchFreshnessFilter = SearchFreshnessFilter.ALL_TIME,
        language: SearchLanguageFilter = SearchLanguageFilter.RU_EN,
        maxResults: Int = 8,
        localeOverride: String? = null
    ): List<RawRssItem> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) return@withContext emptyList()

        val urlBuilder = "https://www.youtube.com/results".toHttpUrl().newBuilder()
            .addQueryParameter("search_query", cleanQuery)

        val spParam = when (freshness) {
            SearchFreshnessFilter.WEEK -> SP_THIS_WEEK_VIDEOS
            SearchFreshnessFilter.MONTH -> SP_THIS_MONTH_VIDEOS
            SearchFreshnessFilter.ALL_TIME -> SP_VIDEOS_ONLY
        }
        urlBuilder.addQueryParameter("sp", spParam)

        val acceptLang = when {
            localeOverride.equals("en", ignoreCase = true) -> {
                urlBuilder.addQueryParameter("hl", "en")
                urlBuilder.addQueryParameter("gl", "US")
                "en-US,en;q=0.95"
            }
            localeOverride.equals("ru", ignoreCase = true) || language == SearchLanguageFilter.RU_ONLY -> {
                urlBuilder.addQueryParameter("hl", "ru")
                urlBuilder.addQueryParameter("gl", "RU")
                "ru-RU,ru;q=0.95"
            }
            else -> "ru-RU,ru;q=0.9,en-US;q=0.8,en;q=0.7"
        }

        val html = fetchPage(urlBuilder.build().toString(), acceptLang) ?: return@withContext emptyList()
        val initialDataJson = extractAssignedJsonObject(html, "var ytInitialData")
            ?: extractAssignedJsonObject(html, "window[\"ytInitialData\"]")
            ?: extractAssignedJsonObject(html, "ytInitialData")
            ?: return@withContext emptyList()

        val root = runCatching { json.parseToJsonElement(initialDataJson) }.getOrNull()
            ?: return@withContext emptyList()

        val renderers = mutableListOf<JsonObject>()
        collectObjectsByKey(root, "videoRenderer", renderers, limit = maxResults * 3)

        val seenIds = mutableSetOf<String>()
        val parsed = mutableListOf<RawRssItem>()

        for (renderer in renderers) {
            val videoId = renderer["videoId"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (videoId.length != 11 || !seenIds.add(videoId)) continue

            val title = extractRunsOrSimpleText(renderer["title"]).trim()
            if (title.isBlank()) continue

            val channelName = extractRunsOrSimpleText(renderer["ownerText"])
                .ifBlank { extractRunsOrSimpleText(renderer["longBylineText"]) }
                .ifBlank { "YouTube" }
                .trim()

            val duration = extractRunsOrSimpleText(renderer["lengthText"]).trim().ifBlank { null }
            val views = extractRunsOrSimpleText(renderer["shortViewCountText"])
                .ifBlank { extractRunsOrSimpleText(renderer["viewCountText"]) }
                .trim()
            val published = extractRunsOrSimpleText(renderer["publishedTimeText"]).trim()

            val descSnippet = renderer["detailedMetadataSnippets"]
                ?.jsonArray
                ?.firstOrNull()
                ?.jsonObject
                ?.get("snippetText")
                ?.let { extractRunsOrSimpleText(it) }
                .orEmpty()
                .trim()

            val combinedSnippet = buildString {
                append("Канал: $channelName")
                if (!duration.isNullOrBlank()) append(" · Длительность: $duration")
                if (views.isNotBlank()) append(" · $views")
                if (published.isNotBlank()) append(" · $published")
                if (descSnippet.isNotBlank()) {
                    append(". ")
                    append(descSnippet)
                }
            }

            parsed.add(
                RawRssItem(
                    sourceName = "YouTube · $channelName",
                    sourceUrl = "https://www.youtube.com/watch?v=$videoId",
                    title = title,
                    snippet = combinedSnippet.take(1_200),
                    imageUrl = buildThumbnailUrl(videoId),
                    publishedDateIso = null,
                    defaultCategoryId = "dev_articles",
                    contentTypeHint = "VIDEO",
                    videoDuration = duration,
                    channelName = channelName
                )
            )
        }

        val languageFiltered = if (language == SearchLanguageFilter.RU_ONLY) {
            val ruMatches = parsed.filter {
                CYRILLIC_REGEX.containsMatchIn(it.title) ||
                    CYRILLIC_REGEX.containsMatchIn(it.channelName.orEmpty())
            }
            ruMatches.ifEmpty { parsed }
        } else {
            parsed
        }

        languageFiltered.take(maxResults)
    }

    /**
     * Fetches YouTube watch page metadata (full description) and subtitles/captions track
     * (if available) for AI video summarization without any API key.
     */
    suspend fun fetchVideoMetadataAndTranscript(
        videoUrl: String
    ): Result<YouTubeVideoContent> = withContext(Dispatchers.IO) {
        val videoId = extractVideoId(videoUrl)
            ?: return@withContext Result.failure(IOException("Не удалось распознать ID видео YouTube"))

        val watchUrl = "https://www.youtube.com/watch?v=$videoId&hl=ru"
        val html = fetchPage(watchUrl, "ru-RU,ru;q=0.9,en-US;q=0.8,en;q=0.7")
            ?: return@withContext Result.failure(IOException("Не удалось загрузить страницу YouTube"))

        val playerJsonStr = extractAssignedJsonObject(html, "var ytInitialPlayerResponse")
            ?: extractAssignedJsonObject(html, "ytInitialPlayerResponse")

        val playerObj = playerJsonStr?.let {
            runCatching { json.parseToJsonElement(it).jsonObject }.getOrNull()
        }

        val videoDetails = playerObj?.get("videoDetails")?.jsonObject
        val title = videoDetails?.get("title")?.jsonPrimitive?.contentOrNull?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: Jsoup.parse(html).selectFirst("meta[property=og:title]")?.attr("content")?.trim()
            ?: "Видео YouTube"

        val channelName = videoDetails?.get("author")?.jsonPrimitive?.contentOrNull?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: "YouTube"

        val lengthSeconds = videoDetails?.get("lengthSeconds")?.jsonPrimitive?.contentOrNull?.toLongOrNull()
        val duration = lengthSeconds?.let { formatDurationSeconds(it) }

        val description = videoDetails?.get("shortDescription")?.jsonPrimitive?.contentOrNull?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: Jsoup.parse(html).selectFirst("meta[name=description]")?.attr("content")?.trim()
            ?: ""

        // Attempt to extract captions/subtitles XML track
        val captionTracks = playerObj
            ?.get("captions")?.jsonObject
            ?.get("playerCaptionsTracklistRenderer")?.jsonObject
            ?.get("captionTracks")?.jsonArray

        val transcript = captionTracks?.let { tracks ->
            val preferredTrack = tracks.firstOrNull { el ->
                el.jsonObject["languageCode"]?.jsonPrimitive?.contentOrNull.equals("ru", ignoreCase = true)
            } ?: tracks.firstOrNull { el ->
                el.jsonObject["languageCode"]?.jsonPrimitive?.contentOrNull?.startsWith("en", ignoreCase = true) == true
            } ?: tracks.firstOrNull()

            val baseUrl = preferredTrack?.jsonObject?.get("baseUrl")?.jsonPrimitive?.contentOrNull
            if (!baseUrl.isNullOrBlank()) {
                fetchAndParseTranscriptXml(baseUrl)
            } else {
                null
            }
        }

        Result.success(
            YouTubeVideoContent(
                videoId = videoId,
                title = title,
                channelName = channelName,
                duration = duration,
                description = description,
                transcript = transcript,
                thumbnailUrl = buildThumbnailUrl(videoId)
            )
        )
    }

    private fun fetchAndParseTranscriptXml(baseUrl: String): String? {
        val xml = fetchPage(baseUrl, "ru-RU,ru;q=0.9,en;q=0.8") ?: return null
        if (xml.isBlank()) return null
        return runCatching {
            val doc = Jsoup.parse(xml, "", org.jsoup.parser.Parser.xmlParser())
            val lines = doc.select("text")
                .map { Jsoup.parse(it.text()).text().replace(Regex("\\s+"), " ").trim() }
                .filter { it.isNotBlank() }
            lines.joinToString(" ").take(MAX_TRANSCRIPT_CHARS).takeIf { it.length >= 40 }
        }.getOrNull()
    }

    private fun fetchPage(url: String, acceptLanguage: String): String? {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", DESKTOP_USER_AGENT)
            .header("Accept-Language", acceptLanguage)
            .header("Cookie", "CONSENT=YES+cb.20210328-17-p0.en+FX+417")
            .get()
            .build()

        return runCatching {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                response.body?.string()
            }
        }.getOrNull()
    }

    /**
     * Extracts a balanced `{ ... }` JSON object assigned to a JS variable in HTML.
     */
    private fun extractAssignedJsonObject(html: String, marker: String): String? {
        val markerIdx = html.indexOf(marker)
        if (markerIdx < 0) return null
        val braceStart = html.indexOf('{', markerIdx + marker.length)
        if (braceStart < 0) return null

        var depth = 0
        var inString = false
        var escaped = false

        for (i in braceStart until html.length) {
            val ch = html[i]
            if (inString) {
                if (escaped) {
                    escaped = false
                } else if (ch == '\\') {
                    escaped = true
                } else if (ch == '"') {
                    inString = false
                }
            } else {
                when (ch) {
                    '"' -> inString = true
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) {
                            return html.substring(braceStart, i + 1)
                        }
                    }
                }
            }
        }
        return null
    }

    private fun collectObjectsByKey(
        element: JsonElement,
        targetKey: String,
        out: MutableList<JsonObject>,
        limit: Int
    ) {
        if (out.size >= limit) return
        when (element) {
            is JsonObject -> {
                val direct = element[targetKey]
                if (direct is JsonObject) {
                    out.add(direct)
                    if (out.size >= limit) return
                }
                for ((_, value) in element) {
                    collectObjectsByKey(value, targetKey, out, limit)
                    if (out.size >= limit) return
                }
            }
            is JsonArray -> {
                for (item in element) {
                    collectObjectsByKey(item, targetKey, out, limit)
                    if (out.size >= limit) return
                }
            }
            else -> Unit
        }
    }

    private fun extractRunsOrSimpleText(element: JsonElement?): String {
        val obj = element as? JsonObject ?: return ""
        obj["simpleText"]?.jsonPrimitive?.contentOrNull?.let { if (it.isNotBlank()) return it }
        val runs = obj["runs"] as? JsonArray ?: return ""
        return runs.mapNotNull { run ->
            (run as? JsonObject)?.get("text")?.jsonPrimitive?.contentOrNull
        }.joinToString("")
    }

    private fun formatDurationSeconds(totalSeconds: Long): String {
        val h = totalSeconds / 3600
        val m = (totalSeconds % 3600) / 60
        val s = totalSeconds % 60
        return if (h > 0) {
            String.format("%d:%02d:%02d", h, m, s)
        } else {
            String.format("%d:%02d", m, s)
        }
    }
}
