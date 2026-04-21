package com.samcasa.codereview.model

import kotlinx.serialization.Serializable

@Serializable
data class LlmProviderConfig(
    val id: String,
    val providerType: LlmProviderType,
    val apiBaseUrl: String?,
    val modelName: String,
    val isDefault: Boolean
)
