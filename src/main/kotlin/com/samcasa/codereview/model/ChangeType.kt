package com.samcasa.codereview.model

import kotlinx.serialization.Serializable

@Serializable
enum class ChangeType {
    ADDED,
    MODIFIED,
    DELETED,
    RENAMED
}
