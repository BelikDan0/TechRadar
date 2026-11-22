package com.example.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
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
    }
) {
    companion object {
        private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        private val RECOMMENDED_IDS = setOf(
            "gemini-3.1-flash-lite",
            "gemini-3.5-flash-lite",
            "gemini-4-hydrogen"
        )

        fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    suspend fun listModels(apiKey: String): Result<List<GeminiModelInfo>> =
        withContext(Dispatchers.IO) {
            val cleanKey = apiKey.trim()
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

            try {
                httpClient.newCall(request).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val apiMessage = extractApiError(body)
                        return@withContext Result.failure(
                            IOException(formatHttpError(response.code, apiMessage))
                        )
                    }

                    val parsed = json.decodeFromString<ListModelsResponseDto>(body)
                    val filtered = parsed.models
                        .asSequence()
                        .filter { dto -> "generateContent" in dto.supportedGenerationMethods }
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
                        .sortedWith(modelPriorityComparator())
                        .toList()

                    if (filtered.isEmpty()) {
                        Result.failure(IOException("API не вернул моделей с поддержкой generateContent"))
                    } else {
                        Result.success(filtered)
                    }
                }
            } catch (e: Exception) {
                Result.failure(IOException(e.message ?: "Ошибка сети при загрузке списка моделей", e))
            }
        }

    suspend fun pingModel(apiKey: String, modelId: String): GeminiPingResult =
        withContext(Dispatchers.IO) {
            val cleanKey = apiKey.trim()
            val cleanModel = modelId.trim().removePrefix("models/")
            if (cleanKey.isEmpty()) {
                return@withContext GeminiPingResult(
                    modelId = cleanModel,
                    isReachable = false,
                    latencyMs = 0L,
                    groundingSupported = false,
                    statusBadgeText = "Нет ключа",
                    details = "Введите и сохраните Gemini API Key"
                )
            }

            val url = "$BASE_URL/models/$cleanModel:generateContent".toHttpUrl().newBuilder()
                .addQueryParameter("key", cleanKey)
                .build()

            // Step 1: Minimal generateContent ping with latency measurement
            val basicPayload = json.encodeToString(
                GenerateContentRequestDto(
                    contents = listOf(ContentDto(parts = listOf(PartDto("Reply with OK")))),
                    generationConfig = GenerationConfigDto(maxOutputTokens = 5, temperature = 0.0)
                )
            )
            val basicRequest = Request.Builder()
                .url(url)
                .post(basicPayload.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            val startNs = System.nanoTime()
            val basicOutcome = try {
                httpClient.newCall(basicRequest).execute().use { response ->
                    val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                    val body = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val apiMessage = extractApiError(body)
                        return@withContext GeminiPingResult(
                            modelId = cleanModel,
                            isReachable = false,
                            latencyMs = elapsedMs,
                            groundingSupported = false,
                            statusBadgeText = "Ошибка HTTP ${response.code}",
                            details = formatHttpError(response.code, apiMessage),
                            httpCode = response.code
                        )
                    }
                    elapsedMs
                }
            } catch (e: Exception) {
                val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                return@withContext GeminiPingResult(
                    modelId = cleanModel,
                    isReachable = false,
                    latencyMs = elapsedMs,
                    groundingSupported = false,
                    statusBadgeText = "Нет связи",
                    details = e.message ?: "Сетевая ошибка при проверке модели"
                )
            }

            // Step 2: Check Google Search Grounding availability on this key & model
            val groundingPayload = json.encodeToString(
                GenerateContentRequestDto(
                    contents = listOf(
                        ContentDto(parts = listOf(PartDto("What year is it? Reply with only 4 digits.")))
                    ),
                    tools = listOf(ToolDto(google_search = EmptyObjectDto())),
                    generationConfig = GenerationConfigDto(maxOutputTokens = 16, temperature = 0.0)
                )
            )
            val groundingRequest = Request.Builder()
                .url(url)
                .post(groundingPayload.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            val (groundingAvailable, groundingReason) = try {
                httpClient.newCall(groundingRequest).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    if (response.isSuccessful) {
                        true to "Google Search Grounding доступен на этом ключе."
                    } else {
                        val reason = extractApiError(body)
                        false to if (reason.isNotBlank()) {
                            "Поиск недоступен (HTTP ${response.code}): $reason"
                        } else {
                            "Поиск недоступен на текущем тарифе (HTTP ${response.code}) — будет использован RSS-режим."
                        }
                    }
                }
            } catch (e: Exception) {
                false to "Не удалось проверить Google Search Grounding: ${e.message ?: "ошибка сети"}"
            }

            val badge = if (groundingAvailable) {
                "OK · $basicOutcome мс · Поиск: Да"
            } else {
                "OK · $basicOutcome мс · Поиск: Нет (RSS-режим)"
            }

            GeminiPingResult(
                modelId = cleanModel,
                isReachable = true,
                latencyMs = basicOutcome,
                groundingSupported = groundingAvailable,
                statusBadgeText = badge,
                details = groundingReason,
                httpCode = 200
            )
        }

    private fun extractApiError(body: String): String {
        if (body.isBlank()) return ""
        return runCatching {
            json.decodeFromString<GeminiErrorEnvelopeDto>(body).error?.message.orEmpty()
        }.getOrDefault("")
    }

    private fun formatHttpError(code: Int, apiMessage: String): String {
        val hint = when (code) {
            400 -> "Некорректный запрос или ключ"
            401, 403 -> "Ключ отклонён или нет доступа к модели"
            404 -> "Модель не найдена"
            429 -> "Превышен лимит запросов (Rate Limit / квота)"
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
