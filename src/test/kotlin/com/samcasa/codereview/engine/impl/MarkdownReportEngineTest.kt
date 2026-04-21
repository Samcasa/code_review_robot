package com.samcasa.codereview.engine.impl

import com.samcasa.codereview.model.*
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith

class MarkdownReportEngineTest : FunSpec({

    val engine = MarkdownReportEngine()

    val metadata = ReportMetadata(
        targetBranch = "feature/login",
        baseBranch = "origin/master",
        reviewTime = "2025-01-15 10:30:00",
        llmProvider = "OpenAI",
        modelName = "gpt-4"
    )

    val reviewResult = ReviewResult(
        changeSet = ChangeSet(
            targetBranch = "feature/login",
            baseBranch = "origin/master",
            files = emptyList()
        ),
        fileResults = listOf(
            FileReviewResult(
                filePath = "src/Auth.kt",
                comments = listOf(
                    ReviewComment(
                        filePath = "src/Auth.kt",
                        lineNumber = 10,
                        endLineNumber = 15,
                        type = CommentType.SECURITY_RISK,
                        riskLevel = RiskLevel.HIGH,
                        description = "SQL injection vulnerability detected.",
                        suggestion = "Use parameterized queries."
                    ),
                    ReviewComment(
                        filePath = "src/Auth.kt",
                        lineNumber = 42,
                        endLineNumber = null,
                        type = CommentType.CODE_STYLE,
                        riskLevel = RiskLevel.LOW,
                        description = "Variable naming does not follow conventions.",
                        suggestion = null
                    )
                ),
                fileRiskLevel = RiskLevel.HIGH
            ),
            FileReviewResult(
                filePath = "src/Utils.kt",
                comments = listOf(
                    ReviewComment(
                        filePath = "src/Utils.kt",
                        lineNumber = 5,
                        endLineNumber = null,
                        type = CommentType.PERFORMANCE_ISSUE,
                        riskLevel = RiskLevel.MEDIUM,
                        description = "Inefficient loop detected.",
                        suggestion = "Consider using a map instead."
                    )
                ),
                fileRiskLevel = RiskLevel.MEDIUM
            )
        ),
        overallRiskLevel = RiskLevel.HIGH,
        summary = RiskSummary(
            highCount = 1,
            mediumCount = 1,
            lowCount = 1,
            totalFiles = 2,
            totalComments = 3
        ),
        timestamp = 1705312200000L
    )

    test("report starts with title") {
        val report = engine.generateMarkdownReport(reviewResult, metadata)
        report.shouldStartWith("# Code Review Report")
    }

    test("report contains branch information") {
        val report = engine.generateMarkdownReport(reviewResult, metadata)
        report.shouldContain("feature/login")
        report.shouldContain("origin/master")
        report.shouldContain("Target Branch")
        report.shouldContain("Base Branch")
    }

    test("report contains review time") {
        val report = engine.generateMarkdownReport(reviewResult, metadata)
        report.shouldContain("2025-01-15 10:30:00")
    }

    test("report contains LLM provider and model") {
        val report = engine.generateMarkdownReport(reviewResult, metadata)
        report.shouldContain("OpenAI")
        report.shouldContain("gpt-4")
    }

    test("report contains risk summary table") {
        val report = engine.generateMarkdownReport(reviewResult, metadata)
        report.shouldContain("Risk Summary")
        report.shouldContain("| 🔴 High | 1 |")
        report.shouldContain("| 🟡 Medium | 1 |")
        report.shouldContain("| 🟢 Low | 1 |")
        report.shouldContain("**3**")
    }

    test("report contains file-grouped comments") {
        val report = engine.generateMarkdownReport(reviewResult, metadata)
        report.shouldContain("src/Auth.kt")
        report.shouldContain("src/Utils.kt")
    }

    test("comments include line number, type, risk level, and description") {
        val report = engine.generateMarkdownReport(reviewResult, metadata)
        report.shouldContain("L10-L15")
        report.shouldContain("Security Risk")
        report.shouldContain("SQL injection vulnerability detected.")
    }

    test("comments include suggestion when present") {
        val report = engine.generateMarkdownReport(reviewResult, metadata)
        report.shouldContain("Use parameterized queries.")
    }

    test("single line comment shows only one line number") {
        val report = engine.generateMarkdownReport(reviewResult, metadata)
        report.shouldContain("[L42]")
    }

    test("empty file results produces no-comments message") {
        val emptyResult = reviewResult.copy(fileResults = emptyList())
        val report = engine.generateMarkdownReport(emptyResult, metadata)
        report.shouldContain("No review comments.")
    }
})
