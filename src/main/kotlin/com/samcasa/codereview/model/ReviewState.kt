package com.samcasa.codereview.model

sealed class ReviewState {
    object Idle : ReviewState()
    object ComputingDiff : ReviewState()
    data class Analyzing(val completed: Int, val total: Int) : ReviewState()
    data class Completed(val result: ReviewResult) : ReviewState()
    data class Error(val message: String, val retryable: Boolean) : ReviewState()
}
