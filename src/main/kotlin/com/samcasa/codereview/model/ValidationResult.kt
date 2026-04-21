package com.samcasa.codereview.model

import kotlinx.serialization.Serializable

@Serializable
data class ValidationResult(
    val success: Boolean,
    val errorMessage: String?
)
