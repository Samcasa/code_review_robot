package com.samcasa.codereview.engine

import com.samcasa.codereview.model.*

interface ReviewEngine {
    fun analyzeFile(fileDiff: FileDiff, providerConfig: LlmProviderConfig, apiKey: String): FileReviewResult
    fun analyzeChangeSet(changeSet: ChangeSet, providerConfig: LlmProviderConfig, apiKey: String, onProgress: (Int, Int) -> Unit): ReviewResult
}
