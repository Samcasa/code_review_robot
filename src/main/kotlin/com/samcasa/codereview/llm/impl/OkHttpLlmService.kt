package com.samcasa.codereview.llm.impl

import com.samcasa.codereview.llm.LlmProviderAdapter
import com.samcasa.codereview.llm.LlmService
import com.samcasa.codereview.llm.adapters.*
import com.samcasa.codereview.model.LlmProviderConfig
import com.samcasa.codereview.model.LlmProviderType
import com.samcasa.codereview.model.ValidationResult
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

class OkHttpLlmService(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()
) : LlmService {

    private val adapters: Map<LlmProviderType, LlmProviderAdapter> = mapOf(
        LlmProviderType.OPENAI to OpenAiAdapter(),
        LlmProviderType.ANTHROPIC to AnthropicAdapter(),
        LlmProviderType.QWEN to QwenAdapter(),
        LlmProviderType.DEEPSEEK to DeepSeekAdapter(),
        LlmProviderType.CUSTOM to CustomAdapter()
    )

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }

    override fun sendReviewRequest(prompt: String, config: LlmProviderConfig, apiKey: String): String {
        val adapter = adapters[config.providerType]
            ?: throw IllegalArgumentException("Unsupported provider: ${config.providerType}")
        val body = adapter.buildRequestBody(prompt, config.modelName)
        val url = adapter.getEndpointUrl(config.apiBaseUrl)
        val (headerName, headerValue) = adapter.buildAuthHeader(apiKey)

        val request = Request.Builder()
            .url(url)
            .header("Content-Type", "application/json")
            .header(headerName, headerValue)
            .post(body.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val response = client.newCall(request).execute()
        val responseBody = response.body?.string()
            ?: throw IOException("Empty response from ${config.providerType}")

        if (!response.isSuccessful) {
            throw IOException("HTTP ${response.code}: $responseBody")
        }

        return adapter.parseResponse(responseBody)
    }

    override fun validateApiKey(config: LlmProviderConfig, apiKey: String): ValidationResult {
        return try {
            sendReviewRequest("Hi", config, apiKey)
            ValidationResult(success = true, errorMessage = null)
        } catch (e: Exception) {
            ValidationResult(success = false, errorMessage = e.message)
        }
    }
}
