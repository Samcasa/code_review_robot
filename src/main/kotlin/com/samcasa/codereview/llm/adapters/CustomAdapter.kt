package com.samcasa.codereview.llm.adapters

import com.samcasa.codereview.llm.LlmProviderAdapter
import com.samcasa.codereview.model.LlmProviderType
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 自定义 LLM Provider 适配器。
 * 使用 OpenAI 兼容格式，用户必须提供自定义 Base URL。
 * 认证方式: Authorization: Bearer {key}
 */
class CustomAdapter : LlmProviderAdapter {

    override val providerType: LlmProviderType = LlmProviderType.CUSTOM

    companion object {
        val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    }

    override fun buildRequestBody(prompt: String, modelName: String): String {
        val request = OpenAiRequest(
            model = modelName,
            messages = listOf(OpenAiMessage(role = "user", content = prompt))
        )
        return json.encodeToString(request)
    }

    override fun parseResponse(responseBody: String): String {
        val response = json.decodeFromString<OpenAiResponse>(responseBody)
        return response.choices.firstOrNull()?.message?.content
            ?: throw IllegalStateException("Custom provider response contains no choices")
    }

    override fun getEndpointUrl(baseUrl: String?): String {
        if (baseUrl.isNullOrBlank()) throw IllegalArgumentException("Custom provider requires a base URL")
        val base = baseUrl.trimEnd('/')
        return if (base.endsWith("/chat/completions")) base
        else if (base.contains("/v1")) "$base/chat/completions"
        else "$base/v1/chat/completions"
    }

    override fun buildAuthHeader(apiKey: String): Pair<String, String> {
        return "Authorization" to "Bearer $apiKey"
    }
}
