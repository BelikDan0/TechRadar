package com.example.data.remote

import com.example.data.preferences.ConnectionMode
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class GeminiModelInfo(
    val id: String,
    val displayName: String,
    val description: String = "",
    val inputTokenLimit: Int? = null,
    val outputTokenLimit: Int? = null,
    val isRecommended: Boolean = false
)

data class GeminiPingResult(
    val modelId: String,
    val isReachable: Boolean,
    val latencyMs: Long,
    val groundingSupported: Boolean,
    val statusBadgeText: String,
    val details: String,
    val httpCode: Int? = null
)

data class GasPingResult(
    val isReachable: Boolean,
    val latencyMs: Long,
    val statusBadgeText: String,
    val details: String,
    val httpCode: Int? = null
)

data class GeminiConnectionConfig(
    val connectionMode: ConnectionMode = ConnectionMode.GAS_PROXY,
    val gasWebAppUrl: String = "",
    val gasAppSecret: String = "",
    val deviceId: String = "",
    val apiKey: String = ""
) {
    val normalizedGasUrl: String
        get() = gasWebAppUrl.trim()

    val normalizedApiKey: String
        get() = apiKey.trim()

    val normalizedSecret: String
        get() = gasAppSecret.trim()

    val useGasProxy: Boolean
        get() = connectionMode == ConnectionMode.GAS_PROXY &&
            (normalizedGasUrl.startsWith("https://") || normalizedGasUrl.startsWith("http://"))
}

data class SharedFeedResult(
    val articles: List<AgentActionDto>,
    val totalFromServer: Int,
    val serverMessage: String? = null
)

data class RawGeminiTransportResult(
    val httpStatus: Int,
    val isSuccessful: Boolean,
    val rawBody: String,
    val errorMessage: String = "",
    val viaGasProxy: Boolean = false
)

@Serializable
internal data class GasProxyRequestDto(
    val action: String,
    val appSecret: String = "",
    val deviceId: String = "",
    val userApiKey: String = "",
    val model: String? = null,
    val payload: JsonElement? = null
)

@Serializable
internal data class ListModelsResponseDto(
    val models: List<ModelDto> = emptyList(),
    val nextPageToken: String? = null
)

@Serializable
internal data class ModelDto(
    val name: String = "",
    val displayName: String = "",
    val description: String = "",
    val inputTokenLimit: Int? = null,
    val outputTokenLimit: Int? = null,
    val supportedGenerationMethods: List<String> = emptyList()
)

@Serializable
internal data class GenerateContentRequestDto(
    val contents: List<ContentDto>,
    val tools: List<ToolDto>? = null,
    val generationConfig: GenerationConfigDto? = null
)

@Serializable
internal data class ContentDto(
    val role: String = "user",
    val parts: List<PartDto>
)

@Serializable
internal data class PartDto(
    val text: String
)

@Serializable
internal data class ToolDto(
    val google_search: EmptyObjectDto? = null
)

@Serializable
internal class EmptyObjectDto

@Serializable
internal data class GenerationConfigDto(
    val maxOutputTokens: Int? = null,
    val temperature: Double? = null
)

@Serializable
internal data class GeminiErrorEnvelopeDto(
    val error: GeminiErrorDetailDto? = null
)

@Serializable
internal data class GeminiErrorDetailDto(
    val code: Int? = null,
    val message: String? = null,
    val status: String? = null
)
