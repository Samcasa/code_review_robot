package com.samcasa.codereview.model

import kotlinx.serialization.Serializable

@Serializable
enum class CommentType {
    SECURITY_RISK,
    PERFORMANCE_ISSUE,
    CODE_STYLE,
    LOGIC_ERROR,
    MAINTAINABILITY
}
