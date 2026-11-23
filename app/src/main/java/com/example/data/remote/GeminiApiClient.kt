package com.example.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

class GeminiApiClient(
    private val httpClient: OkHttpClient = defaultOkHttpClient(),
    private val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
        explicitNulls = false
        isLenient = true
    }
) {
    companion object {
        private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
        private const val RETRY_503_ATTEMPTS = 2
        private const val RETRY_503_DELAY_MS = 2_000L
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        private val RECOMMENDED_IDS = setOf(
            "gemini-3.1-flash-lite",
            "gemini-3.5-flash-lite",
            "gemini-4-hydrogen"
        )

        fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Unified generateContent transport used by both ping diagnostics and GroundingAgentService.
     * Automatically routes via GAS_PROXY (no VPN) or DIRECT_GEMINI, with HTTP 503 retries.
     */
    suspend fun generateContentRaw(
        config: GeminiConnectionConfig,
        modelId: String,
        payloadJson: String
    ): RawGeminiTransportResult = withContext(Dispatchers.IO) {
        val cleanModel = modelId.trim().removePrefix("models/")
        if (config.useGasProxy) {
            val payloadElement = runCatching { json.parseToJsonElement(payloadJson) }
                .getOrElse {
                    return@withContext RawGeminiTransportResult(
                        httpStatus = 400,
                        isSuccessful = false,
                        rawBody = "",
                        errorMessage = "Некорректный JSON-запрос к модели",
                        viaGasProxy = true
                    )
                }
            executeGasPost(
                config = config,
                action = "generateContent",
                model = cleanModel,
                payload = payloadElement
            )
        } else {
            val cleanKey = config.normalizedApiKey
            if (cleanKey.isEmpty()) {
                return@withContext RawGeminiTransportResult(
                    httpStatus = 401,
                    isSuccessful = false,
                    rawBody = "",
                    errorMessage = "Укажите Gemini API Key или включите GAS-шлюз в Настройках",
                    viaGasProxy = false
                )
            }

            val url = "$BASE_URL/models/$cleanModel:generateContent".toHttpUrl().newBuilder()
                .addQueryParameter("key", cleanKey)
                .build()

            val request = Request.Builder()
                .url(url)
                .post(payloadJson.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            executeDirectWith503Retry(request)
        }
    }

    /**
     * Loads available models supporting `generateContent` via GAS_PROXY or DIRECT_GEMINI.
     */
    suspend fun listModels(config: GeminiConnectionConfig): Result<List<GeminiModelInfo>> =
        withContext(Dispatchers.IO) {
            val transport = if (config.useGasProxy) {
                executeGasPost(
                    config = config,
                    action = "listModels",
                    model = null,
                    payload = null
                )
            } else {
                val cleanKey = config.normalizedApiKey
                if (cleanKey.isEmpty()) {
                    return@withContext Result.failure(
                        IllegalArgumentException("Укажите Gemini API Key перед обновлением списка моделей")
                    )
                }
                val url = "$BASE_URL/models".toHttpUrl().newBuilder()
                    .addQueryParameter("key", cleanKey)
                    .addQueryParameter("pageSize", "100")
                    .build()

                val request = Request.Builder()
                    .url(url)
                    .get()
                    .build()

                executeDirectWith503Retry(request)
            }

            if (!transport.isSuccessful) {
                return@withContext Result.failure(
                    IOException(formatTransportError(transport))
                )
            }

            try {
                val parsed = parseModelsFromBody(transport.rawBody)
                val filtered = parsed.models
                    .asSequence()
                    .filter { dto ->
                        dto.supportedGenerationMethods.isEmpty() ||
                            "generateContent" in dto.supportedGenerationMethods
                    }
                    .map { dto ->
                        val cleanId = dto.name.removePrefix("models/")
                        GeminiModelInfo(
                            id = cleanId,
                            displayName = dto.displayName.ifBlank { cleanId },
                            description = dto.description,
                            inputTokenLimit = dto.inputTokenLimit,
                            outputTokenLimit = dto.outputTokenLimit,
                            isRecommended = cleanId in RECOMMENDED_IDS
                        )
                    }
                    .filter { it.id.isNotBlank() }
                    .sortedWith(modelPriorityComparator())
                    .toList()

                if (filtered.isEmpty()) {
                    Result.failure(IOException("API не вернул моделей с поддержкой generateContent"))
                } else {
                    Result.success(filtered)
                }
            } catch (e: Exception) {
                Result.failure(
                    IOException("Ошибка разбора списка моделей: ${e.message ?: "неверный JSON"}", e)
                )
            }
        }

    /**
     * Pings the selected Gemini model (basic generateContent latency + Google Search Grounding check)
     * through either GAS_PROXY or DIRECT_GEMINI.
     */
    suspend fun pingModel(
        config: GeminiConnectionConfig,
        modelId: String
    ): GeminiPingResult = withContext(Dispatchers.IO) {
        val cleanModel = modelId.trim().removePrefix("models/")
        if (!config.useGasProxy && config.normalizedApiKey.isEmpty()) {
            return@withContext GeminiPingResult(
                modelId = cleanModel,
                isReachable = false,
                latencyMs = 0L,
                groundingSupported = false,
                statusBadgeText = "Нет ключа",
                details = "Введите и сохраните Gemini API Key или включите GAS-шлюз"
            )
        }

        // Step 1: Minimal generateContent ping with latency measurement
        val basicPayload = json.encodeToString(
            GenerateContentRequestDto(
                contents = listOf(ContentDto(parts = listOf(PartDto("Reply with OK")))),
                generationConfig = GenerationConfigDto(maxOutputTokens = 5, temperature = 0.0)
            )
        )

        val startNs = System.nanoTime()
        val basicResult = generateContentRaw(config, cleanModel, basicPayload)
        val basicElapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)

        if (!basicResult.isSuccessful) {
            return@withContext GeminiPingResult(
                modelId = cleanModel,
                isReachable = false,
                latencyMs = basicElapsedMs,
                groundingSupported = false,
                statusBadgeText = if (basicResult.httpStatus > 0) {
                    "Ошибка HTTP ${basicResult.httpStatus}"
                } else {
                    "Нет связи"
                },
                details = formatTransportError(basicResult),
                httpCode = basicResult.httpStatus.takeIf { it > 0 }
            )
        }

        // Step 2: Check Google Search Grounding availability
        val groundingPayload = json.encodeToString(
            GenerateContentRequestDto(
                contents = listOf(
                    ContentDto(parts = listOf(PartDto("What year is it? Reply with only 4 digits.")))
                ),
                tools = listOf(ToolDto(google_search = EmptyObjectDto())),
                generationConfig = GenerationConfigDto(maxOutputTokens = 16, temperature = 0.0)
            )
        )

        val groundingResult = generateContentRaw(config, cleanModel, groundingPayload)
        val transportTag = if (config.useGasProxy) "GAS-шлюз" else "Прямой API"

        val (groundingAvailable, groundingReason) = if (groundingResult.isSuccessful) {
            true to "Google Search Grounding доступен ($transportTag)."
        } else {
            val reason = groundingResult.errorMessage.ifBlank { extractApiError(groundingResult.rawBody) }
            false to if (reason.isNotBlank()) {
                "Поиск недоступен (HTTP ${groundingResult.httpStatus}): $reason"
            } else {
                "Поиск недоступен на текущем тарифе (HTTP ${groundingResult.httpStatus}) — будет использован RSS-режим."
            }
        }

        val badge = if (groundingAvailable) {
            "OK ($transportTag) · $basicElapsedMs мс · Поиск: Да"
        } else {
            "OK ($transportTag) · $basicElapsedMs мс · Поиск: Нет (RSS)"
        }

        GeminiPingResult(
            modelId = cleanModel,
            isReachable = true,
            latencyMs = basicElapsedMs,
            groundingSupported = groundingAvailable,
            statusBadgeText = badge,
            details = groundingReason,
            httpCode = 200
        )
    }

    /**
     * Checks Google Apps Script gateway availability via `GET gasWebAppUrl?action=ping`.
     */
    suspend fun pingGateway(
        gasWebAppUrl: String,
        gasAppSecret: String,
        deviceId: String
    ): GasPingResult = withContext(Dispatchers.IO) {
        val cleanUrl = gasWebAppUrl.trim()
        val parsedUrl = cleanUrl.toHttpUrlOrNull()
        if (parsedUrl == null || !(cleanUrl.startsWith("https://") || cleanUrl.startsWith("http://"))) {
            return@withContext GasPingResult(
                isReachable = false,
                latencyMs = 0L,
                statusBadgeText = "Некорректный URL",
                details = "Укажите корректный URL Web App вида https://script.google.com/macros/s/.../exec"
            )
        }

        val urlBuilder = parsedUrl.newBuilder()
            .addQueryParameter("action", "ping")
        if (gasAppSecret.trim().isNotEmpty()) {
            urlBuilder.addQueryParameter("appSecret", gasAppSecret.trim())
        }
        if (deviceId.trim().isNotEmpty()) {
            urlBuilder.addQueryParameter("deviceId", deviceId.trim())
        }

        val request = Request.Builder()
            .url(urlBuilder.build())
            .get()
            .build()

        val startNs = System.nanoTime()
        val transport = executeGasGet(request)
        val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)

        if (!transport.isSuccessful) {
            return@withContext GasPingResult(
                isReachable = false,
                latencyMs = elapsedMs,
                statusBadgeText = if (transport.httpStatus > 0) {
                    "Ошибка HTTP ${transport.httpStatus}"
                } else {
                    "Шлюз недоступен"
                },
                details = formatTransportError(transport),
                httpCode = transport.httpStatus.takeIf { it > 0 }
            )
        }

        val detailMsg = extractPingSummary(transport.rawBody)
        GasPingResult(
            isReachable = true,
            latencyMs = elapsedMs,
            statusBadgeText = "Шлюз доступен · $elapsedMs мс",
            details = detailMsg.ifBlank { "Google Apps Script отвечает корректно. Работа без VPN активна." },
            httpCode = transport.httpStatus
        )
    }

    /**
     * Loads pre-collected shared feed from GAS gateway: `GET gasWebAppUrl?action=feed&topics=...`
     * without spending Gemini tokens on the client.
     */
    suspend fun fetchSharedFeed(
        config: GeminiConnectionConfig,
        topics: List<String> = emptyList()
    ): Result<SharedFeedResult> = withContext(Dispatchers.IO) {
        val cleanUrl = config.normalizedGasUrl
        val parsedUrl = cleanUrl.toHttpUrlOrNull()
        if (!config.useGasProxy || parsedUrl == null) {
            return@withContext Result.failure(
                IllegalStateException("GAS-шлюз не настроен. Укажите URL Web App в Настройках.")
            )
        }

        val normalizedTopics = topics
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()

        val urlBuilder = parsedUrl.newBuilder()
            .addQueryParameter("action", "feed")
        if (normalizedTopics.isNotEmpty()) {
            urlBuilder.addQueryParameter("topics", normalizedTopics.joinToString(","))
        }
        if (config.normalizedSecret.isNotEmpty()) {
            urlBuilder.addQueryParameter("appSecret", config.normalizedSecret)
        }
        if (config.deviceId.trim().isNotEmpty()) {
            urlBuilder.addQueryParameter("deviceId", config.deviceId.trim())
        }

        val request = Request.Builder()
            .url(urlBuilder.build())
            .get()
            .build()

        val transport = executeGasGet(request)
        if (!transport.isSuccessful) {
            return@withContext Result.failure(IOException(formatTransportError(transport)))
        }

        try {
            val articles = parseSharedFeedArticles(transport.rawBody)
            Result.success(
                SharedFeedResult(
                    articles = articles,
                    totalFromServer = articles.size,
                    serverMessage = extractPingSummary(transport.rawBody).takeIf { it.isNotBlank() }
                )
            )
        } catch (e: Exception) {
            Result.failure(
                IOException("Ошибка разбора общей ленты GAS: ${e.message ?: "неверный формат JSON"}", e)
            )
        }
    }

    private suspend fun executeGasPost(
        config: GeminiConnectionConfig,
        action: String,
        model: String?,
        payload: JsonElement?
    ): RawGeminiTransportResult {
        val cleanUrl = config.normalizedGasUrl
        if (cleanUrl.toHttpUrlOrNull() == null) {
            return RawGeminiTransportResult(
                httpStatus = 400,
                isSuccessful = false,
                rawBody = "",
                errorMessage = "Некорректный URL Google Apps Script в Настройках",
                viaGasProxy = true
            )
        }

        val envelopeJson = json.encodeToString(
            GasProxyRequestDto(
                action = action,
                appSecret = config.normalizedSecret,
                deviceId = config.deviceId.trim(),
                userApiKey = config.normalizedApiKey,
                model = model,
                payload = payload
            )
        )

        val request = Request.Builder()
            .url(cleanUrl)
            .post(envelopeJson.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return executeGasRequestWith503Retry(request)
    }

    private suspend fun executeGasGet(request: Request): RawGeminiTransportResult =
        executeGasRequestWith503Retry(request)

    /**
     * Executes a GAS request (GET or POST), unwrapping `{ ok, status, data, error }`,
     * and automatically retries up to 2 times with a 2-second pause on HTTP 503.
     */
    private suspend fun executeGasRequestWith503Retry(request: Request): RawGeminiTransportResult {
        var lastResult: RawGeminiTransportResult? = null

        for (attempt in 0..RETRY_503_ATTEMPTS) {
            val attemptResult = try {
                httpClient.newCall(request).execute().use { response ->
                    val httpCode = response.code
                    val rawText = response.body?.string().orEmpty()
                    unwrapGasEnvelope(httpCode, rawText)
                }
            } catch (e: Exception) {
                RawGeminiTransportResult(
                    httpStatus = 0,
                    isSuccessful = false,
                    rawBody = "",
                    errorMessage = e.message ?: "Сетевая ошибка при обращении к GAS-шлюзу",
                    viaGasProxy = true
                )
            }

            if (attemptResult.httpStatus == 503 && attempt < RETRY_503_ATTEMPTS) {
                lastResult = attemptResult
                delay(RETRY_503_DELAY_MS)
                continue
            }

            if (attemptResult.httpStatus == 503 && attempt == RETRY_503_ATTEMPTS) {
                return attemptResult.copy(
                    errorMessage = "Сервер Gemini / GAS временно перегружен (HTTP 503) после $RETRY_503_ATTEMPTS повторных попыток. Попробуйте повторить через минуту."
                )
            }

            return attemptResult
        }

        return lastResult ?: RawGeminiTransportResult(
            httpStatus = 503,
            isSuccessful = false,
            rawBody = "",
            errorMessage = "Сервер перегружен (HTTP 503). Попробуйте повторить позже.",
            viaGasProxy = true
        )
    }

    /**
     * Executes a direct Gemini API request with automatic retry on HTTP 503 (2 retries, 2s pause).
     */
    private suspend fun executeDirectWith503Retry(request: Request): RawGeminiTransportResult {
        var lastResult: RawGeminiTransportResult? = null

        for (attempt in 0..RETRY_503_ATTEMPTS) {
            val attemptResult = try {
                httpClient.newCall(request).execute().use { response ->
                    val code = response.code
                    val body = response.body?.string().orEmpty()
                    if (response.isSuccessful) {
                        RawGeminiTransportResult(
                            httpStatus = code,
                            isSuccessful = true,
                            rawBody = body,
                            viaGasProxy = false
                        )
                    } else {
                        RawGeminiTransportResult(
                            httpStatus = code,
                            isSuccessful = false,
                            rawBody = body,
                            errorMessage = extractApiError(body),
                            viaGasProxy = false
                        )
                    }
                }
            } catch (e: Exception) {
                RawGeminiTransportResult(
                    httpStatus = 0,
                    isSuccessful = false,
                    rawBody = "",
                    errorMessage = e.message ?: "Сетевая ошибка при подключении к Gemini API",
                    viaGasProxy = false
                )
            }

            if (attemptResult.httpStatus == 503 && attempt < RETRY_503_ATTEMPTS) {
                lastResult = attemptResult
                delay(RETRY_503_DELAY_MS)
                continue
            }

            if (attemptResult.httpStatus == 503 && attempt == RETRY_503_ATTEMPTS) {
                return attemptResult.copy(
                    errorMessage = "Сервер Gemini временно перегружен (HTTP 503) после $RETRY_503_ATTEMPTS повторных попыток. Попробуйте повторить через минуту."
                )
            }

            return attemptResult
        }

        return lastResult ?: RawGeminiTransportResult(
            httpStatus = 503,
            isSuccessful = false,
            rawBody = "",
            errorMessage = "Сервер Gemini временно перегружен (HTTP 503). Попробуйте позже.",
            viaGasProxy = false
        )
    }

    private fun unwrapGasEnvelope(httpCode: Int, rawText: String): RawGeminiTransportResult {
        val trimmed = rawText.trim()
        if (httpCode == 503) {
            return RawGeminiTransportResult(
                httpStatus = 503,
                isSuccessful = false,
                rawBody = trimmed,
                errorMessage = "Сервер временно недоступен (HTTP 503)",
                viaGasProxy = true
            )
        }
        if (trimmed.isEmpty()) {
            return RawGeminiTransportResult(
                httpStatus = httpCode,
                isSuccessful = false,
                rawBody = "",
                errorMessage = "GAS-шлюз вернул пустой ответ (HTTP $httpCode)",
                viaGasProxy = true
            )
        }
        if (trimmed.startsWith("<")) {
            return RawGeminiTransportResult(
                httpStatus = if (httpCode in 200..299) 502 else httpCode,
                isSuccessful = false,
                rawBody = "",
                errorMessage = "GAS-шлюз вернул HTML вместо JSON. Проверьте URL Web App (/exec) и доступ «Все (Anyone)».",
                viaGasProxy = true
            )
        }

        val root = runCatching { json.parseToJsonElement(trimmed) }.getOrNull()
        if (root !is JsonObject) {
            // Possibly a bare JSON array from action=feed
            return RawGeminiTransportResult(
                httpStatus = httpCode,
                isSuccessful = httpCode in 200..299,
                rawBody = trimmed,
                errorMessage = if (httpCode in 200..299) "" else "HTTP $httpCode",
                viaGasProxy = true
            )
        }

        val hasEnvelopeOk = "ok" in root
        val okFlag = root["ok"]?.jsonPrimitive?.booleanOrNull
        val envelopeStatus = root["status"]?.jsonPrimitive?.intOrNull ?: httpCode
        val dataElement = root["data"]
        val errorElement = root["error"]

        if (hasEnvelopeOk) {
            if (okFlag == true && envelopeStatus in 200..299) {
                val unwrappedBody = unwrapDataElement(dataElement, fallback = trimmed)
                return RawGeminiTransportResult(
                    httpStatus = envelopeStatus,
                    isSuccessful = true,
                    rawBody = unwrappedBody,
                    viaGasProxy = true
                )
            } else {
                val errText = extractFlexibleError(errorElement)
                    .ifBlank { extractFlexibleError(dataElement) }
                    .ifBlank { "Ошибка GAS-шлюза (HTTP $envelopeStatus)" }
                val effectiveStatus = if (envelopeStatus in 200..299) 500 else envelopeStatus
                return RawGeminiTransportResult(
                    httpStatus = effectiveStatus,
                    isSuccessful = false,
                    rawBody = unwrapDataElement(dataElement, fallback = trimmed),
                    errorMessage = errText,
                    viaGasProxy = true
                )
            }
        }

        // Direct non-enveloped JSON response
        return if (httpCode in 200..299) {
            RawGeminiTransportResult(
                httpStatus = httpCode,
                isSuccessful = true,
                rawBody = trimmed,
                viaGasProxy = true
            )
        } else {
            RawGeminiTransportResult(
                httpStatus = httpCode,
                isSuccessful = false,
                rawBody = trimmed,
                errorMessage = extractApiError(trimmed),
                viaGasProxy = true
            )
        }
    }

    private fun unwrapDataElement(dataElement: JsonElement?, fallback: String): String {
        if (dataElement == null || dataElement is JsonNull) return fallback
        return if (dataElement is JsonPrimitive && dataElement.isString) {
            dataElement.content
        } else {
            dataElement.toString()
        }
    }

    private fun extractFlexibleError(element: JsonElement?): String {
        if (element == null || element is JsonNull) return ""
        return when (element) {
            is JsonPrimitive -> element.contentOrNull.orEmpty()
            is JsonObject -> {
                element["message"]?.jsonPrimitive?.contentOrNull
                    ?: element["error"]?.let { extractFlexibleError(it) }
                    ?: element["details"]?.jsonPrimitive?.contentOrNull
                    ?: ""
            }
            else -> element.toString()
        }.trim()
    }

    private fun parseModelsFromBody(rawBody: String): ListModelsResponseDto {
        val trimmed = rawBody.trim()
        val root = json.parseToJsonElement(trimmed)
        if (root is JsonArray) {
            val models = root.mapNotNull { el ->
                runCatching { json.decodeFromString<ModelDto>(el.toString()) }.getOrNull()
            }
            return ListModelsResponseDto(models = models)
        }
        return json.decodeFromString<ListModelsResponseDto>(trimmed)
    }

    private fun parseSharedFeedArticles(rawBody: String): List<AgentActionDto> {
        val trimmed = rawBody.trim()
        if (trimmed.isEmpty()) return emptyList()
        val root = json.parseToJsonElement(trimmed)

        val arrayElement: JsonArray? = when (root) {
            is JsonArray -> root
            is JsonObject -> {
                root["articles"] as? JsonArray
                    ?: root["items"] as? JsonArray
                    ?: root["actions"] as? JsonArray
                    ?: root["feed"] as? JsonArray
                    ?: (root["data"] as? JsonArray)
                    ?: (root["data"] as? JsonObject)?.let { nested ->
                        nested["articles"] as? JsonArray
                            ?: nested["items"] as? JsonArray
                            ?: nested["actions"] as? JsonArray
                            ?: nested["feed"] as? JsonArray
                    }
            }
            else -> null
        }

        if (arrayElement == null || arrayElement.isEmpty()) return emptyList()

        return arrayElement.mapNotNull { itemEl ->
            val obj = itemEl as? JsonObject ?: return@mapNotNull null
            parseFlexibleFeedItem(obj)
        }
    }

    private fun parseFlexibleFeedItem(obj: JsonObject): AgentActionDto? {
        fun str(vararg keys: String): String {
            for (key in keys) {
                val value = obj[key]?.jsonPrimitive?.contentOrNull?.trim()
                if (!value.isNullOrEmpty()) return value
            }
            return ""
        }

        fun strList(vararg keys: String): List<String> {
            for (key in keys) {
                val el = obj[key] ?: continue
                if (el is JsonArray) {
                    val items = el.mapNotNull { it.jsonPrimitive.contentOrNull?.trim() }
                        .filter { it.isNotEmpty() }
                    if (items.isNotEmpty()) return items
                } else if (el is JsonPrimitive && el.isString) {
                    val raw = el.content.trim()
                    if (raw.startsWith("[")) {
                        val parsed = runCatching {
                            json.decodeFromString<List<String>>(raw)
                        }.getOrNull()
                        if (!parsed.isNullOrEmpty()) return parsed
                    } else if (raw.isNotEmpty()) {
                        return raw.split(",", ";", "\n").map { it.trim() }.filter { it.isNotEmpty() }
                    }
                }
            }
            return emptyList()
        }

        val sourceUrl = str("sourceUrl", "source_url", "url", "link")
        val title = str("title", "headline")
        if (sourceUrl.isBlank() || title.isBlank()) return null

        val summary = str("summaryShort", "summary_short", "summary", "description")
            .ifBlank { title }
        val markdown = str("fullContentMarkdown", "full_content_markdown", "markdown", "content", "body")
            .ifBlank { summary }
        val categoryId = str("categoryId", "category_id", "category").ifBlank { "tech_news" }
        val contentType = str("contentType", "content_type", "type").ifBlank { "ARTICLE" }
        val sourceName = str("sourceName", "source_name", "source")
        val imageUrl = str("imageUrl", "image_url", "remoteImageUrl", "coverUrl", "image")
            .takeIf { it.startsWith("http://") || it.startsWith("https://") }
        val difficulty = str("difficulty").ifBlank { "GENERAL" }
        val publishedIso = str("publishedDateIso", "published_date_iso", "publishedAt", "published_at", "date")
            .takeIf { it.isNotBlank() }
        val videoDuration = str("videoDuration", "video_duration", "duration").takeIf { it.isNotBlank() }
        val channelName = str("channelName", "channel_name", "channel").takeIf { it.isNotBlank() }
        val importance = obj["importanceScore"]?.jsonPrimitive?.intOrNull
            ?: obj["importance_score"]?.jsonPrimitive?.intOrNull
            ?: obj["importance"]?.jsonPrimitive?.intOrNull
            ?: 6

        return AgentActionDto(
            command = "ADD_ITEM",
            categoryId = categoryId,
            contentType = contentType,
            title = title,
            summaryShort = summary,
            keyTakeaways = strList("keyTakeaways", "key_takeaways", "takeaways"),
            fullContentMarkdown = markdown,
            sourceName = sourceName,
            sourceUrl = sourceUrl,
            imageUrl = imageUrl,
            tags = strList("tags", "topics"),
            difficulty = difficulty,
            publishedDateIso = publishedIso,
            videoDuration = videoDuration,
            channelName = channelName,
            importanceScore = importance.coerceIn(1, 10)
        )
    }

    private fun extractPingSummary(rawBody: String): String {
        val trimmed = rawBody.trim()
        if (trimmed.isEmpty()) return ""
        val root = runCatching { json.parseToJsonElement(trimmed) }.getOrNull()
        if (root !is JsonObject) return ""
        val parts = mutableListOf<String>()
        root["message"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
        root["service"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
        root["version"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }?.let { parts.add("v$it") }
        root["status"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() && it != "200" }?.let {
            parts.add(it)
        }
        return parts.distinct().joinToString(" · ")
    }

    private fun extractApiError(body: String): String {
        if (body.isBlank()) return ""
        return runCatching {
            json.decodeFromString<GeminiErrorEnvelopeDto>(body).error?.message.orEmpty()
        }.getOrDefault("")
    }

    private fun formatTransportError(result: RawGeminiTransportResult): String {
        val code = result.httpStatus
        val msg = result.errorMessage.ifBlank { extractApiError(result.rawBody) }
        if (code == 503 && msg.contains("503")) return msg
        return formatHttpError(code, msg, viaGasProxy = result.viaGasProxy)
    }

    private fun formatHttpError(code: Int, apiMessage: String, viaGasProxy: Boolean = false): String {
        val hint = when (code) {
            0 -> if (viaGasProxy) "Нет связи с GAS-шлюзом" else "Нет связи с Gemini API"
            400 -> "Некорректный запрос или ключ"
            401, 403 -> if (viaGasProxy) {
                "Доступ отклонён (проверьте App Secret или Gemini API Key)"
            } else {
                "Ключ отклонён или нет доступа к модели"
            }
            404 -> "Ресурс или модель не найдены"
            429 -> "Превышен лимит запросов (Rate Limit / квота)"
            503 -> "Сервер временно перегружен (HTTP 503)"
            else -> "Ошибка сервера ($code)"
        }
        return if (apiMessage.isNotBlank()) "$hint: $apiMessage" else hint
    }

    private fun modelPriorityComparator(): Comparator<GeminiModelInfo> =
        compareBy<GeminiModelInfo>(
            { familyRank(it.id) },
            { if (it.isRecommended) 0 else 1 },
            { variantRank(it.id) },
            { if (it.id.contains("exp") || it.id.contains("preview")) 1 else 0 },
            { it.id }
        )

    private fun familyRank(id: String): Int {
        val lower = id.lowercase()
        return when {
            lower.startsWith("gemini-4") -> 0
            lower.startsWith("gemini-3.5") -> 1
            lower.startsWith("gemini-3.1") -> 2
            lower.startsWith("gemini-3") -> 3
            lower.startsWith("gemini-2.5") -> 4
            lower.startsWith("gemini-2") -> 5
            lower.startsWith("gemini-1.5") -> 6
            lower.startsWith("gemini") -> 7
            else -> 8
        }
    }

    private fun variantRank(id: String): Int {
        val lower = id.lowercase()
        return when {
            "flash-lite" in lower -> 0
            "hydrogen" in lower -> 1
            "flash" in lower -> 2
            "neon" in lower -> 3
            "pro" in lower -> 4
            else -> 5
        }
    }
}
