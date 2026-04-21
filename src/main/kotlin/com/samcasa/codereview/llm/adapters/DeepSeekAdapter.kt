package com.samcasa.codereview.llm.adapters

import com.samcasa.codereview.llm.LlmProviderAdapter
import com.samcasa.codereview.model.LlmProviderType
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * DeepSeek 适配器。
 * 使用 OpenAI 兼容格式。
 * 默认端点: https://api.deepseek.com/v1/chat/completions
 * 认证方式: Authorization: Bearer {key}
 */
class DeepSeekAdapter : LlmProviderAdapter {

    override val providerType: LlmProviderType = LlmProviderType.DEEPSEEK

    companion object {
        const val DEFAULT_URL = "https://api.deepseek.com/v1/chat/completions"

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
            ?: throw IllegalStateException("DeepSeek response contains no choices")
    }

    override fun getEndpointUrl(baseUrl: String?): String {
        if (baseUrl.isNullOrBlank()) return DEFAULT_URL
        val base = baseUrl.trimEnd('/')
        // 如果用户已经填了完整路径就直接用，否则拼接
        return if (base.endsWith("/chat/completions")) base
        else if (base.endsWith("/v1")) "$base/chat/completions"
        else "$base/v1/chat/completions"
    }

    override fun buildAuthHeader(apiKey: String): Pair<String, String> {
        return "Authorization" to "Bearer $apiKey"
    }
}
