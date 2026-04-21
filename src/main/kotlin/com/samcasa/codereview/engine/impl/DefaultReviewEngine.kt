package com.samcasa.codereview.engine.impl

import com.samcasa.codereview.engine.ReviewEngine
import com.samcasa.codereview.llm.LlmService
import com.samcasa.codereview.model.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * ReviewEngine 的默认实现。
 * 构建 Review 提示词，调用 LlmService 获取 LLM 响应，解析为 ReviewComment 列表。
 */
class DefaultReviewEngine(
    private val llmService: LlmService
) : ReviewEngine {

    companion object {
        private val logger = com.intellij.openapi.diagnostic.Logger.getInstance(DefaultReviewEngine::class.java)

        /** 宽松的 JSON 解析器，忽略未知字段 */
        internal val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }
    }

    override fun analyzeFile(
        fileDiff: FileDiff,
        providerConfig: LlmProviderConfig,
        apiKey: String
    ): FileReviewResult {
        val prompt = buildReviewPrompt(fileDiff)
        val rawResponse = llmService.sendReviewRequest(prompt, providerConfig, apiKey)
        val comments = parseReviewComments(rawResponse, fileDiff.filePath)
        val fileRiskLevel = computeFileRiskLevel(comments)
        return FileReviewResult(
            filePath = fileDiff.filePath,
            comments = comments,
            fileRiskLevel = fileRiskLevel
        )
    }

    override fun analyzeChangeSet(
        changeSet: ChangeSet,
        providerConfig: LlmProviderConfig,
        apiKey: String,
        onProgress: (Int, Int) -> Unit
    ): ReviewResult {
        val totalFiles = changeSet.files.size
        val fileResults = mutableListOf<FileReviewResult>()

        changeSet.files.forEachIndexed { index, fileDiff ->
            try {
                val result = analyzeFile(fileDiff, providerConfig, apiKey)
                fileResults.add(result)
            } catch (e: Exception) {
                logger.warn("Failed to analyze file: ${fileDiff.filePath}, skipping.", e)
            }
            onProgress(index + 1, totalFiles)
        }

        val allComments = fileResults.flatMap { it.comments }
        val overallRiskLevel = computeFileRiskLevel(allComments)
        val summary = computeRiskSummary(allComments, fileResults.size)

        return ReviewResult(
            changeSet = changeSet,
            fileResults = fileResults,
            overallRiskLevel = overallRiskLevel,
            summary = summary,
            timestamp = System.currentTimeMillis()
        )
    }


    // ---- Prompt Construction ----

    internal fun buildReviewPrompt(fileDiff: FileDiff): String {
        val diffContent = fileDiff.hunks.joinToString("\n") { hunk ->
            "@@ -${hunk.oldStartLine},${hunk.oldLineCount} +${hunk.newStartLine},${hunk.newLineCount} @@\n${hunk.content}"
        }

        return """
You are an expert code reviewer. Analyze the following code diff and provide review comments in JSON format.

File: ${fileDiff.filePath}
Change Type: ${fileDiff.changeType}

Diff:
```
$diffContent
```

Respond with a JSON array only. Each element must have these fields:
- "lineNumber": int, the starting line number in the new file
- "endLineNumber": int or null, the ending line number (null if single line)
- "type": string, one of "SECURITY_RISK", "PERFORMANCE_ISSUE", "CODE_STYLE", "LOGIC_ERROR", "MAINTAINABILITY"
- "riskLevel": string, one of "HIGH", "MEDIUM", "LOW"
- "description": string, a concise description of the issue
- "suggestion": string or null, a suggested fix

Example:
[
  {
    "lineNumber": 10,
    "endLineNumber": null,
    "type": "SECURITY_RISK",
    "riskLevel": "HIGH",
    "description": "SQL injection vulnerability",
    "suggestion": "Use parameterized queries"
  }
]

Return ONLY the JSON array, no other text.
""".trimIndent()
    }

    // ---- LLM Response Parsing ----

    /**
     * LLM 响应中单条 Review 意见的 JSON 结构
     */
    @Serializable
    internal data class LlmReviewComment(
        val lineNumber: Int,
        val endLineNumber: Int? = null,
        val type: String,
        val riskLevel: String,
        val description: String,
        val suggestion: String? = null
    )

    /**
     * 从 LLM 原始响应文本中解析 ReviewComment 列表。
     * 支持响应中包含 markdown 代码块包裹的 JSON。
     */
    internal fun parseReviewComments(rawResponse: String, filePath: String): List<ReviewComment> {
        val jsonText = extractJsonArray(rawResponse)
        if (jsonText.isBlank()) {
            logger.warn("No JSON array found in LLM response for file: $filePath")
            return emptyList()
        }

        return try {
            val llmComments = json.decodeFromString<List<LlmReviewComment>>(jsonText)
            llmComments.mapNotNull { llmComment ->
                toReviewComment(llmComment, filePath)
            }
        } catch (e: Exception) {
            logger.warn("Failed to parse LLM response for file: $filePath", e)
            emptyList()
        }
    }

    /**
     * 从原始文本中提取 JSON 数组字符串。
     * 处理 LLM 可能返回的 markdown 代码块包裹情况。
     */
    internal fun extractJsonArray(raw: String): String {
        val trimmed = raw.trim()

        // Try to extract from markdown code block: ```json ... ``` or ``` ... ```
        val codeBlockRegex = Regex("```(?:json)?\\s*\\n?(\\[.*?])\\s*\\n?```", RegexOption.DOT_MATCHES_ALL)
        codeBlockRegex.find(trimmed)?.let {
            return it.groupValues[1].trim()
        }

        // Try to find a raw JSON array
        val arrayStart = trimmed.indexOf('[')
        val arrayEnd = trimmed.lastIndexOf(']')
        if (arrayStart != -1 && arrayEnd > arrayStart) {
            return trimmed.substring(arrayStart, arrayEnd + 1)
        }

        return ""
    }

    /**
     * 将 LLM 返回的单条意见转换为 ReviewComment，无效字段时返回 null。
     */
    internal fun toReviewComment(llmComment: LlmReviewComment, filePath: String): ReviewComment? {
        val commentType = try {
            CommentType.valueOf(llmComment.type.uppercase())
        } catch (_: IllegalArgumentException) {
            logger.warn("Unknown comment type: ${llmComment.type}, skipping comment")
            return null
        }

        val riskLevel = try {
            RiskLevel.valueOf(llmComment.riskLevel.uppercase())
        } catch (_: IllegalArgumentException) {
            logger.warn("Unknown risk level: ${llmComment.riskLevel}, skipping comment")
            return null
        }

        return ReviewComment(
            filePath = filePath,
            lineNumber = llmComment.lineNumber,
            endLineNumber = llmComment.endLineNumber,
            type = commentType,
            riskLevel = riskLevel,
            description = llmComment.description,
            suggestion = llmComment.suggestion
        )
    }

    // ---- Risk Computation ----

    /**
     * 计算文件综合风险等级：取所有 comment 中最高的 RiskLevel。
     * 空列表返回 LOW。
     */
    internal fun computeFileRiskLevel(comments: List<ReviewComment>): RiskLevel {
        if (comments.isEmpty()) return RiskLevel.LOW
        return comments.maxOf { it.riskLevel }
    }

    /**
     * 计算风险摘要统计。
     */
    internal fun computeRiskSummary(comments: List<ReviewComment>, totalFiles: Int): RiskSummary {
        return RiskSummary(
            highCount = comments.count { it.riskLevel == RiskLevel.HIGH },
            mediumCount = comments.count { it.riskLevel == RiskLevel.MEDIUM },
            lowCount = comments.count { it.riskLevel == RiskLevel.LOW },
            totalFiles = totalFiles,
            totalComments = comments.size
        )
    }
}
