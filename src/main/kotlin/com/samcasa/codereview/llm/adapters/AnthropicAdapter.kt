package com.samcasa.codereview.llm.adapters

import com.samcasa.codereview.llm.LlmProviderAdapter
import com.samcasa.codereview.model.LlmProviderType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Anthropic Messages API 适配器。
 * 默认端点: https://api.anthropic.com/v1/messages
 * 认证方式: x-api-key: {key}
 */
class AnthropicAdapter : LlmProviderAdapter {

    override val providerType: LlmProviderType = LlmProviderType.ANTHROPIC

    companion object {
        const val DEFAULT_URL = "https://api.anthropic.com/v1/messages"

        val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    }

    override fun buildRequestBody(prompt: String, modelName: String): String {
        val request = AnthropicRequest(
            model = modelName,
            maxTokens = 4096,
            messages = listOf(AnthropicMessage(role = "user", content = prompt))
        )
        return json.encodeToString(request)
    }

    override fun parseResponse(responseBody: String): String {
        val response = json.decodeFromString<AnthropicResponse>(responseBody)
        return response.content.firstOrNull { it.type == "text" }?.text
            ?: throw IllegalStateException("Anthropic response contains no text content")
    }

    override fun getEndpointUrl(baseUrl: String?): String {
        return baseUrl ?: DEFAULT_URL
    }

    override fun buildAuthHeader(apiKey: String): Pair<String, String> {
        return "x-api-key" to apiKey
    }
}

// ===== Anthropic Messages API 请求/响应模型 =====

@Serializable
data class AnthropicMessage(
    val role: String,
    val content: String
)

@Serializable
data class AnthropicRequest(
    val model: String,
    @SerialName("max_tokens")
    val maxTokens: Int,
    val messages: List<AnthropicMessage>
)

@Serializable
data class AnthropicContentBlock(
    val type: String,
    val text: String = ""
)

@Serializable
data class AnthropicResponse(
    val id: String = "",
    val type: String = "",
    val role: String = "",
    val content: List<AnthropicContentBlock> = emptyList(),
    @SerialName("stop_reason")
    val stopReason: String? = null
)
