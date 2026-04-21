package com.samcasa.codereview.model

import kotlinx.serialization.Serializable

@Serializable
data class FileDiff(
    val filePath: String,
    val changeType: ChangeType,
    val hunks: List<DiffHunk>
)
