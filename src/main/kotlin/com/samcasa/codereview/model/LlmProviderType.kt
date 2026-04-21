package com.samcasa.codereview.model

import kotlinx.serialization.Serializable

@Serializable
enum class LlmProviderType {
    OPENAI,
    ANTHROPIC,
    QWEN,
    DEEPSEEK,
    CUSTOM
}
