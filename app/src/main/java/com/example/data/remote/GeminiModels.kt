package com.example.data.remote

import kotlinx.serialization.Serializable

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
