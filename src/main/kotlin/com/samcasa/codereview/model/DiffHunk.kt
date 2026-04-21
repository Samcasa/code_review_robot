package com.samcasa.codereview.model

import kotlinx.serialization.Serializable

@Serializable
data class DiffHunk(
    val oldStartLine: Int,
    val oldLineCount: Int,
    val newStartLine: Int,
    val newLineCount: Int,
    val content: String
)
