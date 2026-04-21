package com.samcasa.codereview.model

import kotlinx.serialization.Serializable

@Serializable
data class ReportMetadata(
    val targetBranch: String,
    val baseBranch: String,
    val reviewTime: String,
    val llmProvider: String,
    val modelName: String
)
