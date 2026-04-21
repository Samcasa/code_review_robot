package com.samcasa.codereview.model

import kotlinx.serialization.Serializable

@Serializable
data class FileReviewResult(
    val filePath: String,
    val comments: List<ReviewComment>,
    val fileRiskLevel: RiskLevel
)
