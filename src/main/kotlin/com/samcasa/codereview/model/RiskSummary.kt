package com.samcasa.codereview.model

import kotlinx.serialization.Serializable

@Serializable
data class RiskSummary(
    val highCount: Int,
    val mediumCount: Int,
    val lowCount: Int,
    val totalFiles: Int,
    val totalComments: Int
)
