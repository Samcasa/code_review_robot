package com.samcasa.codereview.model

import kotlinx.serialization.Serializable

@Serializable
data class ChangeSet(
    val targetBranch: String,
    val baseBranch: String,
    val files: List<FileDiff>
)
