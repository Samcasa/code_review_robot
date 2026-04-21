package com.samcasa.codereview.llm

import com.samcasa.codereview.model.LlmProviderConfig
import com.samcasa.codereview.model.ValidationResult

interface LlmService {
    fun sendReviewRequest(prompt: String, config: LlmProviderConfig, apiKey: String): String
    fun validateApiKey(config: LlmProviderConfig, apiKey: String): ValidationResult
}
