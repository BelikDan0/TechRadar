package com.example.data.remote

import com.example.data.local.dao.ArticleDao
import com.example.data.media.MediaStorageManager
import com.example.data.preferences.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.io.IOException

data class FullArticleLoadResult(
    val imagesDownloadedCount: Int
)

/**
 * Downloads full web article via Jsoup, extracts clean text + code + inline illustrations
 * (saved as WebP in `filesDir/media/article_<id>/img_N.webp`), translates/structures via Gemini
 * preserving `[local://...]` image tokens, and saves into Room (`isFullLoaded = true`).
 */
class FullArticleLoader(
    private val articleDao: ArticleDao,
    private val settingsRepository: SettingsRepository,
    private val mediaStorageManager: MediaStorageManager,
    private val groundingAgentService: GroundingAgentService,
    private val youTubeSearcher: YouTubeSearcher
) {
    private val json = Json { encodeDefaults = true }

    companion object {
        private const val FETCH_TIMEOUT_MS = 15_000
        private const val MAX_INLINE_IMAGES = 8
        private const val MAX_EXTRACTED_CHARS = 22_000
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
    }

    suspend fun loadFullArticle(
        articleId: Long,
        onProgress: (String) -> Unit
    ): Result<FullArticleLoadResult> = withContext(Dispatchers.IO) {
        val article = articleDao.getArticleById(articleId)
            ?: return@withContext Result.failure(IOException("Статья не найдена в локальной базе"))

        val settings = settingsRepository.getSettingsWithDeviceId()
        val connectionConfig = settings.toConnectionConfig()
        if (!connectionConfig.useGasProxy && connectionConfig.normalizedApiKey.isEmpty()) {
            return@withContext Result.failure(
                InvalidApiKeyException("Укажите Gemini API Key или включите GAS-шлюз в Настройках для полной загрузки и перевода")
            )
        }

        val sourceUrl = article.sourceUrl.trim()
        if (article.contentType.equals("VIDEO", ignoreCase = true) ||
            YouTubeSearcher.extractVideoId(sourceUrl) != null
        ) {
            return@withContext summarizeVideoArticle(
                article = article,
                connectionConfig = connectionConfig,
                modelId = settings.selectedModelId,
                onProgress = onProgress
            )
        }

        if (!(sourceUrl.startsWith("http://") || sourceUrl.startsWith("https://"))) {
            return@withContext Result.failure(IOException("Некорректный URL источника"))
        }

        onProgress("Скачиваем страницу оригинала…")
        val doc = try {
            Jsoup.connect(sourceUrl)
                .userAgent(USER_AGENT)
                .header("Accept-Language", "ru-RU,ru;q=0.9,en-US;q=0.8,en;q=0.7")
                .timeout(FETCH_TIMEOUT_MS)
                .followRedirects(true)
                .maxBodySize(3_500_000)
                .get()
        } catch (e: Exception) {
            return@withContext Result.failure(
                IOException("Не удалось загрузить страницу оригинала: ${e.message ?: "ошибка сети"}", e)
            )
        }

        // Grab og:image in case article had no local cover yet
        val ogImageUrl = listOf(
            doc.selectFirst("meta[property=og:image]")?.absUrl("content"),
            doc.selectFirst("meta[name=twitter:image]")?.absUrl("content")
        ).firstOrNull { !it.isNullOrBlank() && it.startsWith("http") }

        // Remove navigation, ads, comments, scripts, and footer chrome
        doc.select(
            "script, style, noscript, iframe, svg, nav, header, footer, aside, form, button, " +
                ".comments, #comments, .tm-comments-wrapper, .sidebar, .ads, .advertisement, " +
                ".share, .social-share, .related, .recommended, [role=navigation], [role=banner], [role=complementary]"
        ).remove()

        val contentRoot = doc.selectFirst(
            ".tm-article-body, .article-formatted-body, #article-body, article .post-content, " +
                ".entry-content, .article-content, article, main, [role=main]"
        ) ?: doc.body()

        onProgress("Извлекаем текст, код и иллюстрации…")
        val extractedBuilder = StringBuilder()
        val savedTokens = mutableListOf<String>()
        val seenImageUrls = mutableSetOf<String>()
        var firstSavedCoverPath: String? = null
        var firstSavedCoverRemote: String? = null

        val contentNodes = contentRoot.select("h1, h2, h3, h4, p, pre, blockquote, li, figure img, img")
        for (node in contentNodes) {
            if (extractedBuilder.length >= MAX_EXTRACTED_CHARS) break

            val tag = node.tagName().lowercase()
            when (tag) {
                "img" -> {
                    if (savedTokens.size >= MAX_INLINE_IMAGES) continue
                    val imgUrl = resolveBestImageUrl(node) ?: continue
                    if (isTinyAttributeImage(node) || mediaStorageManager.isLikelyNoiseImageUrl(imgUrl)) continue
                    if (!seenImageUrls.add(imgUrl)) continue

                    onProgress("Сохраняем иллюстрацию ${savedTokens.size + 1}…")
                    val saved = mediaStorageManager.downloadAndSaveInlineImage(
                        articleId = articleId,
                        index = savedTokens.size + 1,
                        imageUrl = imgUrl
                    ) ?: continue

                    savedTokens.add(saved.localUriToken)
                    if (firstSavedCoverPath == null) {
                        firstSavedCoverPath = saved.localPath
                        firstSavedCoverRemote = saved.resolvedRemoteUrl
                    }
                    extractedBuilder.appendLine()
                    extractedBuilder.appendLine(saved.localUriToken)
                    extractedBuilder.appendLine()
                }
                "pre" -> {
                    val codeText = node.text().trimEnd()
                    if (codeText.isNotBlank()) {
                        val lang = detectCodeLanguage(node)
                        extractedBuilder.appendLine()
                        extractedBuilder.appendLine("```$lang")
                        extractedBuilder.appendLine(codeText)
                        extractedBuilder.appendLine("```")
                        extractedBuilder.appendLine()
                    }
                }
                "h1", "h2" -> {
                    val text = node.text().trim()
                    if (text.length >= 2) {
                        extractedBuilder.appendLine()
                        extractedBuilder.appendLine("## $text")
                        extractedBuilder.appendLine()
                    }
                }
                "h3", "h4" -> {
                    val text = node.text().trim()
                    if (text.length >= 2) {
                        extractedBuilder.appendLine()
                        extractedBuilder.appendLine("### $text")
                        extractedBuilder.appendLine()
                    }
                }
                "blockquote" -> {
                    val text = node.text().trim()
                    if (text.length >= 10) {
                        extractedBuilder.appendLine("> $text")
                        extractedBuilder.appendLine()
                    }
                }
                "li" -> {
                    if (node.parents().any { it.tagName().equals("pre", true) }) continue
                    val text = node.text().trim()
                    if (text.length >= 4) {
                        extractedBuilder.appendLine("- $text")
                    }
                }
                "p" -> {
                    if (node.parents().any {
                            it.tagName().equals("blockquote", true) ||
                                it.tagName().equals("li", true) ||
                                it.tagName().equals("pre", true)
                        }
                    ) continue
                    val text = node.text().trim()
                    if (text.length >= 12) {
                        extractedBuilder.appendLine(text)
                        extractedBuilder.appendLine()
                    }
                }
            }
        }

        val extractedBody = extractedBuilder.toString().trim()
        if (extractedBody.length < 120) {
            return@withContext Result.failure(
                IOException("Не удалось извлечь полный текст статьи (возможно, сайт защищён от парсинга или требует авторизацию).")
            )
        }

        // If article had no local cover yet, save cover from og:image or first inline illustration
        if (article.localImagePath.isNullOrBlank()) {
            val coverResult = if (ogImageUrl != null) {
                mediaStorageManager.downloadAndSaveArticleCover(
                    batchId = article.batchId,
                    sourceUrl = sourceUrl,
                    preferredImageUrl = ogImageUrl
                )
            } else {
                null
            }
            if (coverResult != null) {
                articleDao.updateCoverImage(articleId, coverResult.localPath, coverResult.resolvedRemoteUrl)
            } else if (firstSavedCoverPath != null) {
                articleDao.updateCoverImage(articleId, firstSavedCoverPath, firstSavedCoverRemote)
            }
        }

        onProgress("ИИ переводит и структурирует полный текст…")
        val aiResult = groundingAgentService.translateAndStructureFullArticle(
            connectionConfig = connectionConfig,
            modelId = settings.selectedModelId,
            articleTitle = article.title,
            sourceUrl = sourceUrl,
            extractedBodyWithImageTokens = extractedBody,
            localImageTokens = savedTokens
        )

        val structured = aiResult.getOrElse { err ->
            return@withContext Result.failure(err)
        }

        var finalMarkdown = structured.fullContentMarkdown.trim()
        if (finalMarkdown.isBlank()) {
            return@withContext Result.failure(IOException("ИИ вернул пустой текст полной статьи"))
        }

        // Guarantee no downloaded local image token was accidentally dropped by the LLM
        val missingTokens = savedTokens.filter { token -> token !in finalMarkdown }
        if (missingTokens.isNotEmpty()) {
            finalMarkdown = buildString {
                append(finalMarkdown)
                appendLine()
                appendLine()
                appendLine("### Иллюстрации из статьи")
                missingTokens.forEach { token ->
                    appendLine()
                    appendLine(token)
                }
            }
        }

        val takeawaysJson = if (structured.keyTakeaways.isNotEmpty()) {
            json.encodeToString(structured.keyTakeaways.map { it.trim() }.filter { it.isNotEmpty() })
        } else {
            article.keyTakeawaysJson
        }

        articleDao.updateFullArticle(
            articleId = articleId,
            fullContentMarkdown = finalMarkdown,
            keyTakeawaysJson = takeawaysJson,
            isFullLoaded = true
        )

        Result.success(FullArticleLoadResult(imagesDownloadedCount = savedTokens.size))
    }

    private suspend fun summarizeVideoArticle(
        article: com.example.data.local.entity.ArticleEntity,
        connectionConfig: GeminiConnectionConfig,
        modelId: String,
        onProgress: (String) -> Unit
    ): Result<FullArticleLoadResult> {
        onProgress("Извлекаем описание и субтитры видео с YouTube…")
        val videoContent = youTubeSearcher.fetchVideoMetadataAndTranscript(article.sourceUrl)
            .getOrElse { err ->
                return Result.failure(err)
            }

        if (article.localImagePath.isNullOrBlank()) {
            val savedCover = mediaStorageManager.downloadAndSaveArticleCover(
                batchId = article.batchId,
                sourceUrl = article.sourceUrl,
                preferredImageUrl = videoContent.thumbnailUrl
            )
            if (savedCover != null) {
                articleDao.updateCoverImage(article.id, savedCover.localPath, savedCover.resolvedRemoteUrl)
            }
        }

        val subtitleNote = if (!videoContent.transcript.isNullOrBlank()) {
            "ИИ делает конспект по субтитрам видео…"
        } else {
            "ИИ делает структурированную выжимку по описанию видео…"
        }
        onProgress(subtitleNote)

        val aiResponse = groundingAgentService.summarizeYouTubeVideo(
            connectionConfig = connectionConfig,
            modelId = modelId,
            videoContent = videoContent
        ).getOrElse { err ->
            return Result.failure(err)
        }

        val finalMarkdown = aiResponse.fullContentMarkdown.trim()
        if (finalMarkdown.isBlank()) {
            return Result.failure(IOException("ИИ вернул пустой конспект видео"))
        }

        val takeawaysJson = if (aiResponse.keyTakeaways.isNotEmpty()) {
            json.encodeToString(aiResponse.keyTakeaways.map { it.trim() }.filter { it.isNotEmpty() })
        } else {
            article.keyTakeawaysJson
        }

        articleDao.updateFullArticle(
            articleId = article.id,
            fullContentMarkdown = finalMarkdown,
            keyTakeawaysJson = takeawaysJson,
            isFullLoaded = true
        )

        return Result.success(FullArticleLoadResult(imagesDownloadedCount = 0))
    }

    private fun resolveBestImageUrl(img: Element): String? {
        val candidates = listOf(
            img.absUrl("data-src"),
            img.absUrl("data-original"),
            img.absUrl("data-lazy-src"),
            img.absUrl("src")
        )
        return candidates.firstOrNull { url ->
            url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)
        }
    }

    private fun isTinyAttributeImage(img: Element): Boolean {
        val width = img.attr("width").filter { it.isDigit() }.toIntOrNull()
        val height = img.attr("height").filter { it.isDigit() }.toIntOrNull()
        return (width != null && width < 140) || (height != null && height < 90)
    }

    private fun detectCodeLanguage(pre: Element): String {
        val codeEl = pre.selectFirst("code")
        val classes = "${pre.className()} ${codeEl?.className().orEmpty()}"
        val match = Regex("(?:language-|lang-)([a-zA-Z0-9+#_-]+)").find(classes)
        return match?.groupValues?.getOrNull(1)?.lowercase().orEmpty()
    }
}
