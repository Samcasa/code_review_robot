package com.samcasa.codereview.llm.adapters

import com.samcasa.codereview.llm.LlmProviderAdapter
import com.samcasa.codereview.model.LlmProviderType
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class OpenAiAdapter : LlmProviderAdapter {

    override val providerType: LlmProviderType = LlmProviderType.OPENAI

    companion object {
        const val DEFAULT_URL = "https://api.openai.com/v1/chat/completions"
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    }

    override fun buildRequestBody(prompt: String, modelName: String): String {
        return json.encodeToString(OpenAiRequest(model = modelName, messages = listOf(OpenAiMessage(role = "user", content = prompt))))
    }

    override fun parseResponse(responseBody: String): String {
        val response = json.decodeFromString<OpenAiResponse>(responseBody)
        return response.choices.firstOrNull()?.message?.content
            ?: throw IllegalStateException("OpenAI response contains no choices")
    }

    override fun getEndpointUrl(baseUrl: String?): String {
        if (baseUrl.isNullOrBlank()) return DEFAULT_URL
        val base = baseUrl.trimEnd('/')
        return if (base.endsWith("/chat/completions")) base
        else if (base.endsWith("/v1")) "$base/chat/completions"
        else "$base/v1/chat/completions"
    }

    override fun buildAuthHeader(apiKey: String): Pair<String, String> = "Authorization" to "Bearer $apiKey"
}
