package com.samcasa.codereview.model

import kotlinx.serialization.Serializable

@Serializable
data class ReviewResult(
    val changeSet: ChangeSet,
    val fileResults: List<FileReviewResult>,
    val overallRiskLevel: RiskLevel,
    val summary: RiskSummary,
    val timestamp: Long
)
