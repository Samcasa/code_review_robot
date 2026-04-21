package com.samcasa.codereview.engine.impl

import com.samcasa.codereview.engine.ReportEngine
import com.samcasa.codereview.model.*

/**
 * Markdown 格式报告生成引擎实现。
 *
 * 生成的报告结构：
 * 1. 报告标题
 * 2. 分支信息（目标分支、基准分支）
 * 3. Review 时间
 * 4. LLM Provider 和模型名
 * 5. 风险摘要统计表
 * 6. 按文件分组的 ReviewComment 列表
 */
class MarkdownReportEngine : ReportEngine {

    override fun generateMarkdownReport(reviewResult: ReviewResult, metadata: ReportMetadata): String {
        return buildString {
            appendTitle()
            appendBranchInfo(metadata)
            appendReviewTime(metadata)
            appendLlmInfo(metadata)
            appendRiskSummary(reviewResult.summary)
            appendFileResults(reviewResult.fileResults)
        }
    }

    private fun StringBuilder.appendTitle() {
        appendLine("# Code Review Report")
        appendLine()
    }

    private fun StringBuilder.appendBranchInfo(metadata: ReportMetadata) {
        appendLine("## Branch Information")
        appendLine()
        appendLine("- **Target Branch:** ${metadata.targetBranch}")
        appendLine("- **Base Branch:** ${metadata.baseBranch}")
        appendLine()
    }

    private fun StringBuilder.appendReviewTime(metadata: ReportMetadata) {
        appendLine("## Review Time")
        appendLine()
        appendLine(metadata.reviewTime)
        appendLine()
    }

    private fun StringBuilder.appendLlmInfo(metadata: ReportMetadata) {
        appendLine("## LLM Configuration")
        appendLine()
        appendLine("- **Provider:** ${metadata.llmProvider}")
        appendLine("- **Model:** ${metadata.modelName}")
        appendLine()
    }

    private fun StringBuilder.appendRiskSummary(summary: RiskSummary) {
        appendLine("## Risk Summary")
        appendLine()
        appendLine("| Risk Level | Count |")
        appendLine("|------------|-------|")
        appendLine("| 🔴 High | ${summary.highCount} |")
        appendLine("| 🟡 Medium | ${summary.mediumCount} |")
        appendLine("| 🟢 Low | ${summary.lowCount} |")
        appendLine("| **Total Comments** | **${summary.totalComments}** |")
        appendLine("| **Total Files** | **${summary.totalFiles}** |")
        appendLine()
    }

    private fun StringBuilder.appendFileResults(fileResults: List<FileReviewResult>) {
        appendLine("## Review Details")
        appendLine()
        if (fileResults.isEmpty()) {
            appendLine("No review comments.")
            appendLine()
            return
        }
        for (fileResult in fileResults) {
            appendFileResult(fileResult)
        }
    }

    private fun StringBuilder.appendFileResult(fileResult: FileReviewResult) {
        val riskIcon = riskIcon(fileResult.fileRiskLevel)
        appendLine("### $riskIcon ${fileResult.filePath}")
        appendLine()
        if (fileResult.comments.isEmpty()) {
            appendLine("No comments for this file.")
            appendLine()
            return
        }
        for (comment in fileResult.comments) {
            appendComment(comment)
        }
    }

    private fun StringBuilder.appendComment(comment: ReviewComment) {
        val lineRange = if (comment.endLineNumber != null && comment.endLineNumber != comment.lineNumber) {
            "L${comment.lineNumber}-L${comment.endLineNumber}"
        } else {
            "L${comment.lineNumber}"
        }
        val riskIcon = riskIcon(comment.riskLevel)
        appendLine("- **[$lineRange]** $riskIcon `${comment.type.displayName()}` — ${comment.riskLevel}")
        appendLine("  ${comment.description}")
        if (!comment.suggestion.isNullOrBlank()) {
            appendLine("  > **Suggestion:** ${comment.suggestion}")
        }
        appendLine()
    }

    private fun riskIcon(level: RiskLevel): String = when (level) {
        RiskLevel.HIGH -> "🔴"
        RiskLevel.MEDIUM -> "🟡"
        RiskLevel.LOW -> "🟢"
    }

    private fun CommentType.displayName(): String = when (this) {
        CommentType.SECURITY_RISK -> "Security Risk"
        CommentType.PERFORMANCE_ISSUE -> "Performance Issue"
        CommentType.CODE_STYLE -> "Code Style"
        CommentType.LOGIC_ERROR -> "Logic Error"
        CommentType.MAINTAINABILITY -> "Maintainability"
    }
}
