package com.example.data.remote

import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.TrackedTopicEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import java.io.IOException
import java.time.LocalDate
import java.time.format.DateTimeFormatter

class GroundingUnavailableException(
    val httpCode: Int,
    message: String
) : IOException(message)

class InvalidApiKeyException(message: String) : IOException(message)

class GroundingAgentService(
    private val geminiApiClient: GeminiApiClient = GeminiApiClient(),
    private val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }
) {
    /**
     * Mode A: GROUNDING_SEARCH using google_search + url_context + strict responseJsonSchema.
     */
    suspend fun fetchViaGrounding(
        connectionConfig: GeminiConnectionConfig,
        modelId: String,
        activeCategories: List<CategoryEntity>,
        recentUrls: List<String>,
        customTopicQuery: String?,
        allowAiSubcategories: Boolean,
        maxArticlesCount: Int = 5,
        trackedTopics: List<TrackedTopicEntity> = emptyList()
    ): Result<List<AgentActionDto>> = withContext(Dispatchers.IO) {
        if (!connectionConfig.useGasProxy && connectionConfig.normalizedApiKey.isEmpty()) {
            return@withContext Result.failure(InvalidApiKeyException("Gemini API Key не задан"))
        }

        val limit = maxArticlesCount.coerceIn(1, 20)
        val todayIso = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)
        val userPrompt = buildGroundingPrompt(
            todayIso = todayIso,
            activeCategories = activeCategories,
            recentUrls = recentUrls,
            customTopicQuery = customTopicQuery,
            allowAiSubcategories = allowAiSubcategories,
            maxArticlesCount = limit,
            trackedTopics = trackedTopics
        )

        val tools = buildJsonArray {
            add(buildJsonObject { put("google_search", buildJsonObject {}) })
            add(buildJsonObject { put("url_context", buildJsonObject {}) })
        }

        executeActionsGenerateContent(
            connectionConfig = connectionConfig,
            modelId = modelId,
            userPrompt = userPrompt,
            tools = tools,
            useResponseJsonSchema = true,
            isGroundingCall = true
        ).map { it.take(limit) }
    }

    /**
     * Mode B: RSS_HYBRID — curates, translates to Russian, summarizes, and categorizes scraped RSS items.
     */
    suspend fun curateRssCandidates(
        connectionConfig: GeminiConnectionConfig,
        modelId: String,
        candidates: List<RawRssItem>,
        activeCategories: List<CategoryEntity>,
        recentUrls: List<String>,
        customTopicQuery: String?,
        allowAiSubcategories: Boolean,
        maxArticlesCount: Int = 5,
        trackedTopics: List<TrackedTopicEntity> = emptyList()
    ): Result<List<AgentActionDto>> = withContext(Dispatchers.IO) {
        if (!connectionConfig.useGasProxy && connectionConfig.normalizedApiKey.isEmpty()) {
            return@withContext Result.failure(InvalidApiKeyException("Gemini API Key не задан"))
        }
        if (candidates.isEmpty()) {
            return@withContext Result.success(emptyList())
        }

        val limit = maxArticlesCount.coerceIn(1, 20)
        val todayIso = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)
        val userPrompt = buildRssCurationPrompt(
            todayIso = todayIso,
            candidates = candidates,
            activeCategories = activeCategories,
            recentUrls = recentUrls,
            customTopicQuery = customTopicQuery,
            allowAiSubcategories = allowAiSubcategories,
            maxArticlesCount = limit,
            trackedTopics = trackedTopics
        )

        val primaryResult = executeActionsGenerateContent(
            connectionConfig = connectionConfig,
            modelId = modelId,
            userPrompt = userPrompt,
            tools = null,
            useResponseJsonSchema = true,
            isGroundingCall = false
        )

        val resolved = if (primaryResult.isFailure && primaryResult.exceptionOrNull()?.message?.contains("400") == true) {
            executeActionsGenerateContent(
                connectionConfig = connectionConfig,
                modelId = modelId,
                userPrompt = userPrompt + "\n\nВерни JSON-объект вида {\"actions\": [...]} со всеми обязательными полями.",
                tools = null,
                useResponseJsonSchema = false,
                isGroundingCall = false
            )
        } else {
            primaryResult
        }

        resolved.map { enrichActionsWithCandidateMetadata(it.take(limit), candidates) }
    }

    /**
     * Generates a compact RU + EN search query pair from any user input (whether Russian or English)
     * in one lightweight Gemini call. Falls back safely to rawQuery on any error.
     */
    suspend fun expandBilingualQuery(
        connectionConfig: GeminiConnectionConfig,
        modelId: String,
        rawQuery: String
    ): BilingualQueryPair = withContext(Dispatchers.IO) {
        val clean = rawQuery.trim()
        if (clean.isEmpty() || (!connectionConfig.useGasProxy && connectionConfig.normalizedApiKey.isEmpty())) {
            return@withContext BilingualQueryPair(queryRu = clean, queryEn = clean)
        }

        val prompt = """
Преобразуй поисковый запрос пользователя «$clean» в два коротких и точных технических поисковых запроса (2–6 слов):
- `queryRu` — естественный запрос для поиска на русском (Habr, YouTube RU, DuckDuckGo RU), сохраняя названия библиотек/языков (Kotlin, PyTorch, C++ и т.п.).
- `queryEn` — точный эквивалент на английском для англоязычных ресурсов (Hacker News, Dev.to, YouTube EN, DuckDuckGo EN).
Верни строго JSON {"queryRu": "...", "queryEn": "..."}.
        """.trimIndent()

        val payloadObj = buildJsonObject {
            put("contents", buildJsonArray {
                add(buildJsonObject {
                    put("role", "user")
                    put("parts", buildJsonArray {
                        add(buildJsonObject { put("text", prompt) })
                    })
                })
            })
            put("generationConfig", buildJsonObject {
                put("temperature", 0.1)
                put("maxOutputTokens", 128)
                put("responseMimeType", "application/json")
                put("responseJsonSchema", AgentProtocolSchema.bilingualQueryJsonSchema)
            })
        }

        val parsed = executeRawJsonCall(
            connectionConfig = connectionConfig,
            modelId = modelId,
            payloadJson = payloadObj.toString(),
            isGroundingCall = false
        ).mapCatching { textPayload ->
            json.decodeFromString<BilingualQueryPair>(stripMarkdownFences(textPayload))
        }.getOrNull()

        BilingualQueryPair(
            queryRu = parsed?.queryRu?.trim()?.takeIf { it.isNotEmpty() } ?: clean,
            queryEn = parsed?.queryEn?.trim()?.takeIf { it.isNotEmpty() } ?: clean
        )
    }

    /**
     * Live free web search curation with STRICT relevance enforcement:
     * returns empty list `actions: []` if candidates don't genuinely answer the user's query.
     */
    suspend fun curateWebSearchCandidates(
        connectionConfig: GeminiConnectionConfig,
        modelId: String,
        query: String,
        candidates: List<RawRssItem>,
        activeCategories: List<CategoryEntity>,
        filters: WebSearchFilters = WebSearchFilters(),
        bilingualQueries: BilingualQueryPair? = null
    ): Result<List<AgentActionDto>> = withContext(Dispatchers.IO) {
        if (!connectionConfig.useGasProxy && connectionConfig.normalizedApiKey.isEmpty()) {
            return@withContext Result.failure(InvalidApiKeyException("Gemini API Key не задан"))
        }
        if (candidates.isEmpty()) {
            return@withContext Result.success(emptyList())
        }

        val todayIso = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)
        val categoriesBlock = activeCategories.joinToString("\n") { cat ->
            "- id=\"${cat.id}\" «${cat.title}»"
        }
        val itemsBlock = candidates.mapIndexed { idx, item ->
            buildString {
                appendLine("### Результат #${idx + 1}")
                appendLine("Источник: ${item.sourceName}")
                if (!item.contentTypeHint.isNullOrBlank()) appendLine("Тип: ${item.contentTypeHint}")
                if (!item.channelName.isNullOrBlank()) appendLine("Канал: ${item.channelName}")
                if (!item.videoDuration.isNullOrBlank()) appendLine("Длительность: ${item.videoDuration}")
                appendLine("URL: ${item.sourceUrl}")
                if (!item.imageUrl.isNullOrBlank()) appendLine("Изображение: ${item.imageUrl}")
                appendLine("Заголовок: ${item.title}")
                appendLine("Сниппет: ${item.snippet}")
            }
        }.joinToString("\n")

        val formatHint = when (filters.format) {
            SearchFormatFilter.ALL -> "Любые полезные форматы: статьи, гайды, новости и видео YouTube."
            SearchFormatFilter.ARTICLES -> "Предпочитай подробные статьи, разборы и обучающие гайды."
            SearchFormatFilter.VIDEO -> "Кандидаты — видеоролики YouTube. ОБЯЗАТЕЛЬНО выставляй contentType=\"VIDEO\", сохраняй videoDuration и channelName."
            SearchFormatFilter.NEWS -> "Предпочитай свежие новости и релизы (contentType=\"NEWS\")."
        }
        val langHint = when (filters.language) {
            SearchLanguageFilter.RU_EN -> "Англоязычные материалы качественно переведи на русский с сохранением терминов."
            SearchLanguageFilter.RU_ONLY -> "Предпочитай русскоязычные источники; если встречаются англоязычные — обязательно переведи на русский."
        }

        val bilingualNote = bilingualQueries?.let {
            "ДВУЯЗЫЧНЫЙ ПОИСК: RU=«${it.queryRu}» | EN=«${it.queryEn}» (материалы собраны с русско- и англоязычных источников; ВСЕ англоязычные заголовки, описания и конспекты ОБЯЗАТЕЛЬНО переведи на русский!)."
        }.orEmpty()

        val userPrompt = """
Сегодня: $todayIso.
ПОИСКОВЫЙ ЗАПРОС ПОЛЬЗОВАТЕЛЯ: «$query»
$bilingualNote
ФИЛЬТРЫ ПОИСКА: Формат=${filters.format.label}; Свежесть=${filters.freshness.label}; Язык=${filters.language.label}.
$formatHint
$langHint

КРИТИЧЕСКОЕ ПРАВИЛО СТРОГОЙ РЕЛЕВАНТНОСТИ:
1. Отбирай ТОЛЬКО те материалы из списка ниже, которые НАПРЯМУЮ и по существу отвечают на запрос «$query».
2. КАТЕГОРИЧЕСКИ ЗАПРЕЩЕНО подменять тему посторонними новостями или отдалённо связанными статьями.
3. Если среди кандидатов НЕТ материалов, прямо отвечающих на запрос «$query», ты ОБЯЗАН вернуть пустой массив: `{"actions": []}`.
4. Максимум 8 самых полезных и релевантных результатов (сбалансируй лучшие RU и EN источники, переведя EN на русский).
5. Используй ТОЧНЫЕ `sourceUrl`, `imageUrl`, `videoDuration` и `channelName` из кандидатов, команду `ADD_ITEM`.

ДОСТУПНЫЕ КАТЕГОРИИ:
$categoriesBlock

НАЙДЕННЫЕ ВЕБ-КАНДИДАТЫ:
$itemsBlock
        """.trimIndent()

        val primary = executeActionsGenerateContent(
            connectionConfig = connectionConfig,
            modelId = modelId,
            userPrompt = userPrompt,
            tools = null,
            useResponseJsonSchema = true,
            isGroundingCall = false
        )
        val resolved = if (primary.isFailure && primary.exceptionOrNull()?.message?.contains("400") == true) {
            executeActionsGenerateContent(
                connectionConfig = connectionConfig,
                modelId = modelId,
                userPrompt = userPrompt + "\n\nВерни строго JSON {\"actions\": [...]}.",
                tools = null,
                useResponseJsonSchema = false,
                isGroundingCall = false
            )
        } else {
            primary
        }

        resolved.map { enrichActionsWithCandidateMetadata(it, candidates) }
    }

    /**
     * Summarizes a YouTube video using extracted description & captions/subtitles.
     */
    suspend fun summarizeYouTubeVideo(
        connectionConfig: GeminiConnectionConfig,
        modelId: String,
        videoContent: YouTubeVideoContent
    ): Result<FullArticleAiResponse> = withContext(Dispatchers.IO) {
        if (!connectionConfig.useGasProxy && connectionConfig.normalizedApiKey.isEmpty()) {
            return@withContext Result.failure(InvalidApiKeyException("Gemini API Key не задан"))
        }

        val transcriptBlock = if (!videoContent.transcript.isNullOrBlank()) {
            "СУБТИТРЫ / РАСШИФРОВКА РОЛИКА:\n${videoContent.transcript}"
        } else {
            "Субтитры недоступны — используй полное описание и структуру ролика ниже."
        }

        val userPrompt = """
НАЗВАНИЕ ВИДЕО: ${videoContent.title}
КАНАЛ: ${videoContent.channelName}
ДЛИТЕЛЬНОСТЬ: ${videoContent.duration ?: "не указана"}

ОПИСАНИЕ ВИДЕО:
${videoContent.description.ifBlank { "(описание отсутствует)" }}

$transcriptBlock

Сделай подробную структурированную русскоязычную ИИ-выжимку этого видео в Markdown и 4–5 главных тезисов.
        """.trimIndent()

        val primary = executeFullArticleGenerateContent(
            connectionConfig = connectionConfig,
            modelId = modelId,
            systemPrompt = AgentProtocolSchema.VIDEO_SUMMARY_SYSTEM_PROMPT,
            userPrompt = userPrompt,
            useResponseJsonSchema = true
        )
        if (primary.isFailure && primary.exceptionOrNull()?.message?.contains("400") == true) {
            executeFullArticleGenerateContent(
                connectionConfig = connectionConfig,
                modelId = modelId,
                systemPrompt = AgentProtocolSchema.VIDEO_SUMMARY_SYSTEM_PROMPT,
                userPrompt = userPrompt + "\n\nВерни строго JSON {\"keyTakeaways\": [...], \"fullContentMarkdown\": \"...\"}.",
                useResponseJsonSchema = false
            )
        } else {
            primary
        }
    }

    /**
     * Generates a comprehensive offline Russian study guide with code examples and common pitfalls
     * directly from Gemini in 1 request.
     */
    suspend fun generateAiStudyGuide(
        connectionConfig: GeminiConnectionConfig,
        modelId: String,
        topicQuery: String,
        activeCategories: List<CategoryEntity>
    ): Result<AiStudyGuideResponse> = withContext(Dispatchers.IO) {
        if (!connectionConfig.useGasProxy && connectionConfig.normalizedApiKey.isEmpty()) {
            return@withContext Result.failure(InvalidApiKeyException("Gemini API Key не задан"))
        }
        val categoriesBlock = activeCategories.joinToString("\n") { cat ->
            "- id=\"${cat.id}\" «${cat.title}»"
        }

        val userPrompt = """
ТЕМА УЧЕБНОГО ГАЙДА: «${topicQuery.trim()}»

ДОСТУПНЫЕ КАТЕГОРИИ (выбери лучший categoryId):
$categoriesBlock

Напиши полноценный обучающий разбор на русском языке с понятной теорией, практическими примерами кода и разделом частых ошибок.
        """.trimIndent()

        val primary = executeAiStudyGuideGenerateContent(
            connectionConfig = connectionConfig,
            modelId = modelId,
            userPrompt = userPrompt,
            useResponseJsonSchema = true
        )
        if (primary.isFailure && primary.exceptionOrNull()?.message?.contains("400") == true) {
            executeAiStudyGuideGenerateContent(
                connectionConfig = connectionConfig,
                modelId = modelId,
                userPrompt = userPrompt + "\n\nВерни строго JSON по схеме с полями categoryId, title, summaryShort, keyTakeaways, fullContentMarkdown, tags, difficulty.",
                useResponseJsonSchema = false
            )
        } else {
            primary
        }
    }

    /**
     * Full article deep translation & educational structuring preserving `[local://...]` image tokens.
     */
    suspend fun translateAndStructureFullArticle(
        connectionConfig: GeminiConnectionConfig,
        modelId: String,
        articleTitle: String,
        sourceUrl: String,
        extractedBodyWithImageTokens: String,
        localImageTokens: List<String>
    ): Result<FullArticleAiResponse> = withContext(Dispatchers.IO) {
        if (!connectionConfig.useGasProxy && connectionConfig.normalizedApiKey.isEmpty()) {
            return@withContext Result.failure(InvalidApiKeyException("Gemini API Key не задан"))
        }

        val imagesReminder = if (localImageTokens.isEmpty()) {
            "В статье нет встроенных иллюстраций."
        } else {
            "Список локальных меток изображений, которые ОБЯЗАТЕЛЬНО нужно сохранить в тексте на своих местах:\n" +
                localImageTokens.joinToString("\n") { "- $it" }
        }

        val userPrompt = """
ЗАГОЛОВОК СТАТЬИ: $articleTitle
ИСТОЧНИК: $sourceUrl

$imagesReminder

ПОЛНЫЙ ТЕКСТ ОРИГИНАЛА (с расставленными метками изображений):
$extractedBodyWithImageTokens

Сделай полный, подробный, обучающий перевод и разбор статьи на русском языке БЕЗ сокращения технических деталей и кода. Обязательно оставь все метки `[local://...]` на своих логических местах отдельными строками.
        """.trimIndent()

        val primary = executeFullArticleGenerateContent(
            connectionConfig = connectionConfig,
            modelId = modelId,
            systemPrompt = AgentProtocolSchema.FULL_ARTICLE_TRANSLATOR_SYSTEM_PROMPT,
            userPrompt = userPrompt,
            useResponseJsonSchema = true
        )
        if (primary.isFailure && primary.exceptionOrNull()?.message?.contains("400") == true) {
            executeFullArticleGenerateContent(
                connectionConfig = connectionConfig,
                modelId = modelId,
                systemPrompt = AgentProtocolSchema.FULL_ARTICLE_TRANSLATOR_SYSTEM_PROMPT,
                userPrompt = userPrompt + "\n\nВерни строго JSON {\"keyTakeaways\": [...], \"fullContentMarkdown\": \"...\"}.",
                useResponseJsonSchema = false
            )
        } else {
            primary
        }
    }

    private suspend fun executeActionsGenerateContent(
        connectionConfig: GeminiConnectionConfig,
        modelId: String,
        userPrompt: String,
        tools: JsonArray?,
        useResponseJsonSchema: Boolean,
        isGroundingCall: Boolean
    ): Result<List<AgentActionDto>> {
        val payloadObj = buildJsonObject {
            put("systemInstruction", buildJsonObject {
                put("parts", buildJsonArray {
                    add(buildJsonObject {
                        put("text", AgentProtocolSchema.RUSSIAN_EDITORIAL_SYSTEM_PROMPT.trim())
                    })
                })
            })
            put("contents", buildJsonArray {
                add(buildJsonObject {
                    put("role", "user")
                    put("parts", buildJsonArray {
                        add(buildJsonObject { put("text", userPrompt) })
                    })
                })
            })
            if (tools != null) {
                put("tools", tools)
            }
            put("generationConfig", buildJsonObject {
                put("temperature", 0.25)
                put("maxOutputTokens", 16384)
                put("responseMimeType", "application/json")
                if (useResponseJsonSchema) {
                    put("responseJsonSchema", AgentProtocolSchema.responseJsonSchema)
                }
            })
        }

        return executeRawJsonCall(
            connectionConfig = connectionConfig,
            modelId = modelId,
            payloadJson = payloadObj.toString(),
            isGroundingCall = isGroundingCall
        ).mapCatching { textPayload ->
            val cleaned = stripMarkdownFences(textPayload)
            json.decodeFromString<AgentActionsResponse>(cleaned).actions
        }
    }

    private suspend fun executeFullArticleGenerateContent(
        connectionConfig: GeminiConnectionConfig,
        modelId: String,
        systemPrompt: String,
        userPrompt: String,
        useResponseJsonSchema: Boolean
    ): Result<FullArticleAiResponse> {
        val payloadObj = buildJsonObject {
            put("systemInstruction", buildJsonObject {
                put("parts", buildJsonArray {
                    add(buildJsonObject {
                        put("text", systemPrompt.trim())
                    })
                })
            })
            put("contents", buildJsonArray {
                add(buildJsonObject {
                    put("role", "user")
                    put("parts", buildJsonArray {
                        add(buildJsonObject { put("text", userPrompt) })
                    })
                })
            })
            put("generationConfig", buildJsonObject {
                put("temperature", 0.25)
                put("maxOutputTokens", 32768)
                put("responseMimeType", "application/json")
                if (useResponseJsonSchema) {
                    put("responseJsonSchema", AgentProtocolSchema.fullArticleJsonSchema)
                }
            })
        }

        return executeRawJsonCall(
            connectionConfig = connectionConfig,
            modelId = modelId,
            payloadJson = payloadObj.toString(),
            isGroundingCall = false
        ).mapCatching { textPayload ->
            val cleaned = stripMarkdownFences(textPayload)
            json.decodeFromString<FullArticleAiResponse>(cleaned)
        }
    }

    private suspend fun executeAiStudyGuideGenerateContent(
        connectionConfig: GeminiConnectionConfig,
        modelId: String,
        userPrompt: String,
        useResponseJsonSchema: Boolean
    ): Result<AiStudyGuideResponse> {
        val payloadObj = buildJsonObject {
            put("systemInstruction", buildJsonObject {
                put("parts", buildJsonArray {
                    add(buildJsonObject {
                        put("text", AgentProtocolSchema.AI_STUDY_GUIDE_SYSTEM_PROMPT.trim())
                    })
                })
            })
            put("contents", buildJsonArray {
                add(buildJsonObject {
                    put("role", "user")
                    put("parts", buildJsonArray {
                        add(buildJsonObject { put("text", userPrompt) })
                    })
                })
            })
            put("generationConfig", buildJsonObject {
                put("temperature", 0.3)
                put("maxOutputTokens", 24576)
                put("responseMimeType", "application/json")
                if (useResponseJsonSchema) {
                    put("responseJsonSchema", AgentProtocolSchema.aiStudyGuideJsonSchema)
                }
            })
        }

        return executeRawJsonCall(
            connectionConfig = connectionConfig,
            modelId = modelId,
            payloadJson = payloadObj.toString(),
            isGroundingCall = false
        ).mapCatching { textPayload ->
            val cleaned = stripMarkdownFences(textPayload)
            json.decodeFromString<AiStudyGuideResponse>(cleaned)
        }
    }

    private fun enrichActionsWithCandidateMetadata(
        actions: List<AgentActionDto>,
        candidates: List<RawRssItem>
    ): List<AgentActionDto> {
        val byUrl = candidates.associateBy { it.sourceUrl.trim().trimEnd('/') }
        return actions.map { action ->
            val matched = byUrl[action.sourceUrl.trim().trimEnd('/')]
            if (matched == null) {
                action
            } else {
                val resolvedType = if (matched.contentTypeHint == "VIDEO" ||
                    action.sourceUrl.contains("youtube.com/watch", ignoreCase = true) ||
                    action.sourceUrl.contains("youtu.be/", ignoreCase = true)
                ) {
                    "VIDEO"
                } else {
                    action.contentType
                }
                action.copy(
                    contentType = resolvedType,
                    imageUrl = action.imageUrl?.takeIf { it.startsWith("http") } ?: matched.imageUrl,
                    videoDuration = action.videoDuration?.takeIf { it.isNotBlank() } ?: matched.videoDuration,
                    channelName = action.channelName?.takeIf { it.isNotBlank() } ?: matched.channelName
                )
            }
        }
    }

    private suspend fun executeRawJsonCall(
        connectionConfig: GeminiConnectionConfig,
        modelId: String,
        payloadJson: String,
        isGroundingCall: Boolean
    ): Result<String> {
        return try {
            val transport = geminiApiClient.generateContentRaw(
                config = connectionConfig,
                modelId = modelId,
                payloadJson = payloadJson
            )

            if (!transport.isSuccessful) {
                val apiError = transport.errorMessage.ifBlank { extractApiError(transport.rawBody) }
                val code = transport.httpStatus

                if (isGroundingCall && code in setOf(400, 403, 429)) {
                    val lowerErr = apiError.lowercase()
                    if (code == 400 && ("api key not valid" in lowerErr || "api_key_invalid" in lowerErr)) {
                        return Result.failure(InvalidApiKeyException("Некорректный Gemini API Key: $apiError"))
                    }
                    return Result.failure(
                        GroundingUnavailableException(
                            httpCode = code,
                            message = "Google Search Grounding недоступен (HTTP $code): ${apiError.ifBlank { "ограничение тарифа" }}"
                        )
                    )
                }

                if (code == 401 || (code == 400 && apiError.lowercase().contains("api key"))) {
                    return Result.failure(
                        InvalidApiKeyException("Ключ API или App Secret недействителен: ${apiError.ifBlank { "HTTP $code" }}")
                    )
                }

                if (code == 503) {
                    return Result.failure(
                        IOException(apiError.ifBlank { "Сервер Gemini / GAS временно перегружен (HTTP 503). Попробуйте позже." })
                    )
                }

                val prefix = if (transport.viaGasProxy) "Ошибка GAS-шлюза" else "Ошибка Gemini API"
                return Result.failure(
                    IOException("$prefix (HTTP $code): ${apiError.ifBlank { "повторите попытку позже" }}")
                )
            }

            val textPayload = extractCandidateText(transport.rawBody)
                ?: return Result.failure(IOException("Модель вернула пустой ответ без контента"))

            Result.success(textPayload)
        } catch (e: GroundingUnavailableException) {
            Result.failure(e)
        } catch (e: InvalidApiKeyException) {
            Result.failure(e)
        } catch (e: Exception) {
            if (isGroundingCall) {
                Result.failure(
                    GroundingUnavailableException(
                        httpCode = 0,
                        message = e.message ?: "Ошибка Grounding-запроса"
                    )
                )
            } else {
                Result.failure(IOException("Ошибка запроса к ИИ: ${e.message ?: "сетевая ошибка"}", e))
            }
        }
    }

    private fun buildGroundingPrompt(
        todayIso: String,
        activeCategories: List<CategoryEntity>,
        recentUrls: List<String>,
        customTopicQuery: String?,
        allowAiSubcategories: Boolean,
        maxArticlesCount: Int,
        trackedTopics: List<TrackedTopicEntity>
    ): String {
        val categoriesBlock = activeCategories.joinToString("\n") { cat ->
            val kind = if (cat.parentId == null) "КОРНЕВАЯ" else "ПОДКАТЕГОРИЯ (родитель=${cat.parentId})"
            "- id=\"${cat.id}\" [$kind] «${cat.title}»: ${cat.searchPromptHint}"
        }
        val dedupBlock = if (recentUrls.isEmpty()) {
            "Пока нет сохранённых URL."
        } else {
            recentUrls.take(30).joinToString("\n") { "- $it" }
        }
        val trackedBlock = if (trackedTopics.isNotEmpty() && customTopicQuery.isNullOrBlank()) {
            "\nОТСЛЕЖИВАЕМЫЕ ЛИЧНЫЕ ТЕМЫ ПОЛЬЗОВАТЕЛЯ (приоритетно включай свежие материалы по ним):\n" +
                trackedTopics.joinToString("\n") { "- «${it.query}» (формат: ${it.format})" }
        } else {
            ""
        }
        val focusBlock = customTopicQuery?.trim()?.takeIf { it.isNotEmpty() }
            ?.let {
                """
                СТРОГИЙ РУЧНОЙ ЗАПРОС ПОЛЬЗОВАТЕЛЯ: «$it».
                Найди СТРОГО не более $maxArticlesCount свежих материалов, НАПРЯМУЮ посвящённых этой теме.
                КАТЕГОРИЧЕСКИ ЗАПРЕЩЕНО подменять тему другими IT-новостями. Если по запросу ничего не найдено — верни {"actions": []}.
                """.trimIndent()
            }
            ?: "Подбери СТРОГО не более $maxArticlesCount самых свежих, разнообразных и полезных материалов за последние 5–7 дней по выбранным категориям и отслеживаемым темам."

        return """
Сегодняшняя дата: $todayIso.
Лимит материалов: СТРОГО НЕ БОЛЕЕ $maxArticlesCount шт.
$focusBlock
$trackedBlock

ДОСТУПНЫЕ КАТЕГОРИИ (используй точные `categoryId`):
$categoriesBlock

Автосоздание подкатегорий (`SUGGEST_SUBCATEGORY`): ${if (allowAiSubcategories) "РАЗРЕШЕНО (только при необходимости)" else "ЗАПРЕЩЕНО (всегда используй ADD_ITEM)"}.

УЖЕ СОХРАНЁННЫЕ URL (НЕ ДУБЛИРУЙ ИХ):
$dedupBlock

Найди реальные актуальные публикации через Google Search, проверь их содержание и верни до $maxArticlesCount качественных материалов на русском языке строго в JSON-формате `{"actions": [...]}`. Указывай реальные прямые `sourceUrl` и при наличии `imageUrl`.
        """.trimIndent()
    }

    private fun buildRssCurationPrompt(
        todayIso: String,
        candidates: List<RawRssItem>,
        activeCategories: List<CategoryEntity>,
        recentUrls: List<String>,
        customTopicQuery: String?,
        allowAiSubcategories: Boolean,
        maxArticlesCount: Int,
        trackedTopics: List<TrackedTopicEntity>
    ): String {
        val categoriesBlock = activeCategories.joinToString("\n") { cat ->
            val kind = if (cat.parentId == null) "КОРНЕВАЯ" else "ПОДКАТЕГОРИЯ (родитель=${cat.parentId})"
            "- id=\"${cat.id}\" [$kind] «${cat.title}»: ${cat.searchPromptHint}"
        }

        val itemsBlock = candidates.mapIndexed { idx, item ->
            buildString {
                appendLine("### Кандидат #${idx + 1}")
                appendLine("Источник: ${item.sourceName}")
                if (!item.contentTypeHint.isNullOrBlank()) appendLine("Тип: ${item.contentTypeHint}")
                if (!item.channelName.isNullOrBlank()) appendLine("Канал: ${item.channelName}")
                if (!item.videoDuration.isNullOrBlank()) appendLine("Длительность: ${item.videoDuration}")
                appendLine("URL: ${item.sourceUrl}")
                if (!item.defaultCategoryId.isNullOrBlank()) {
                    appendLine("Подсказка категории: ${item.defaultCategoryId}")
                }
                if (!item.publishedDateIso.isNullOrBlank()) {
                    appendLine("Дата: ${item.publishedDateIso}")
                }
                if (!item.imageUrl.isNullOrBlank()) {
                    appendLine("Изображение: ${item.imageUrl}")
                }
                appendLine("Заголовок: ${item.title}")
                appendLine("Фрагмент текста: ${item.snippet}")
            }
        }.joinToString("\n")

        val trackedBlock = if (trackedTopics.isNotEmpty() && customTopicQuery.isNullOrBlank()) {
            "\nОТСЛЕЖИВАЕМЫЕ ЛИЧНЫЕ ТЕМЫ ПОЛЬЗОВАТЕЛЯ (приоритетно отбирай кандидатов по этим темам):\n" +
                trackedTopics.joinToString("\n") { "- «${it.query}» (формат: ${it.format})" }
        } else {
            ""
        }

        val focusInstruction = customTopicQuery?.trim()?.takeIf { it.isNotEmpty() }
            ?.let {
                """
                СТРОГИЙ РУЧНОЙ ЗАПРОС ПОЛЬЗОВАТЕЛЯ: «$it».
                Отбери СТРОГО до $maxArticlesCount материалов из кандидатов ниже, которые НАПРЯМУЮ соответствуют запросу «$it».
                КАТЕГОРИЧЕСКИ ЗАПРЕЩЕНО подменять тему посторонними новостями! Если среди кандидатов нет материалов по теме «$it», ты ОБЯЗАН вернуть пустой список `{"actions": []}`.
                """.trimIndent()
            }
            ?: "Отбери СТРОГО не более $maxArticlesCount самых интересных, полезных и разнообразных материалов из кандидатов ниже, отдавая приоритет отслеживаемым темам пользователя и отбрасывая рекламу и слабые заметки."

        val dedupNote = if (recentUrls.isNotEmpty()) {
            "Не включай URL, уже присутствующие в базе (${recentUrls.size} шт.)."
        } else {
            ""
        }

        return """
Сегодняшняя дата: $todayIso.
Лимит материалов: СТРОГО НЕ БОЛЕЕ $maxArticlesCount шт.
$focusInstruction
$trackedBlock
$dedupNote

ДОСТУПНЫЕ КАТЕГОРИИ (используй точные `categoryId`):
$categoriesBlock

Автосоздание подкатегорий (`SUGGEST_SUBCATEGORY`): ${if (allowAiSubcategories) "РАЗРЕШЕНО (при явной необходимости)" else "ЗАПРЕЩЕНО (всегда используй ADD_ITEM)"}.

СПИСОК КАНДИДАТОВ ИЗ RSS/ВЕБ/YOUTUBE-ИСТОЧНИКОВ:
$itemsBlock

ВАЖНО:
- Верни СТРОГО НЕ БОЛЕЕ $maxArticlesCount элементов в массиве `actions`.
- Используй ТОЧНЫЕ `sourceUrl`, `imageUrl`, `videoDuration`, `channelName` из кандидатов выше. Для видео YouTube ставь `contentType = "VIDEO"`.
- Переведи все англоязычные материалы на качественный, понятный русский язык, сохранив технические термины и код.
- Для каждого отобранного материала напиши ёмкое `summaryShort`, 3–5 буллетов `keyTakeaways` и подробный структурированный конспект `fullContentMarkdown` в Markdown.
        """.trimIndent()
    }

    private fun extractCandidateText(rawBody: String): String? {
        val root = json.parseToJsonElement(rawBody).jsonObject
        val candidates = root["candidates"]?.jsonArray ?: return null
        val firstCandidate = candidates.firstOrNull()?.jsonObject ?: return null
        val parts = firstCandidate["content"]?.jsonObject?.get("parts")?.jsonArray ?: return null
        val joined = parts.mapNotNull { part ->
            part.jsonObject["text"]?.jsonPrimitive?.contentOrNull
        }.joinToString("\n").trim()
        return joined.ifEmpty { null }
    }

    private fun extractApiError(rawBody: String): String {
        if (rawBody.isBlank()) return ""
        return runCatching {
            val root = json.parseToJsonElement(rawBody)
            if (root is JsonObject) {
                root["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull.orEmpty()
            } else {
                ""
            }
        }.getOrDefault("")
    }

    private fun stripMarkdownFences(raw: String): String {
        var text = raw.trim()
        if (text.startsWith("```")) {
            text = text.removePrefix("```json")
                .removePrefix("```JSON")
                .removePrefix("```")
                .trim()
            if (text.endsWith("```")) {
                text = text.removeSuffix("```").trim()
            }
        }
        val firstBrace = text.indexOf('{')
        val lastBrace = text.lastIndexOf('}')
        return if (firstBrace >= 0 && lastBrace > firstBrace) {
            text.substring(firstBrace, lastBrace + 1)
        } else {
            text
        }
    }
}
