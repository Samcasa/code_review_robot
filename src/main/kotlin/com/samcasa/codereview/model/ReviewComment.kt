package com.samcasa.codereview.model

import kotlinx.serialization.Serializable

@Serializable
data class ReviewComment(
    val filePath: String,
    val lineNumber: Int,
    val endLineNumber: Int?,
    val type: CommentType,
    val riskLevel: RiskLevel,
    val description: String,
    val suggestion: String?
)
