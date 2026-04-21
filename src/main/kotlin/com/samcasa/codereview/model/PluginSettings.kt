package com.samcasa.codereview.model

import kotlinx.serialization.Serializable

@Serializable
data class PluginSettings(
    val baseBranch: String = "origin/master",
    val excludePatterns: List<String> = emptyList(),
    val llmProviders: List<LlmProviderConfig> = emptyList()
)
