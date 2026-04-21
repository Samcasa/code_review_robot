package com.samcasa.codereview.model

import kotlinx.serialization.Serializable

@Serializable
data class BranchList(
    val localBranches: List<String>,
    val remoteBranches: List<String>
)
