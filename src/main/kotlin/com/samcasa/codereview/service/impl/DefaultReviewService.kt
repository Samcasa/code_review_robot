package com.samcasa.codereview.service.impl

import com.intellij.openapi.components.Service
import com.intellij.openapi.diagnostic.Logger
import com.intellij.openapi.project.Project
import com.samcasa.codereview.engine.DiffEngine
import com.samcasa.codereview.engine.ReportEngine
import com.samcasa.codereview.engine.ReviewEngine
import com.samcasa.codereview.engine.impl.JGitDiffEngine
import com.samcasa.codereview.engine.impl.DefaultReviewEngine
import com.samcasa.codereview.engine.impl.MarkdownReportEngine
import com.samcasa.codereview.llm.impl.OkHttpLlmService
import com.samcasa.codereview.model.*
import com.samcasa.codereview.service.ReviewService
import com.samcasa.codereview.settings.CredentialManager
import com.samcasa.codereview.settings.PluginSettingsState
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * ReviewService 的默认实现。
 * 协调 DiffEngine → ReviewEngine 完成完整 Review 流程，
 * 通过 onStateChange 回调驱动 UI 状态更新。
 */
@Service(Service.Level.PROJECT)
class DefaultReviewService(private val project: Project) : ReviewService {

    companion object {
        private val logger = Logger.getInstance(DefaultReviewService::class.java)

        fun getInstance(project: Project): DefaultReviewService {
            return project.getService(DefaultReviewService::class.java)
        }
    }

    private fun createDiffEngine(): DiffEngine {
        val settings = PluginSettingsState.getInstance(project)
        val projectRoot = File(project.basePath ?: throw IllegalStateException("Project base path is null"))
        return JGitDiffEngine(projectRoot, settings.excludePatterns)
    }

    private fun createReviewEngine(): ReviewEngine {
        return DefaultReviewEngine(OkHttpLlmService())
    }

    private fun createReportEngine(): ReportEngine {
        return MarkdownReportEngine()
    }

    override fun executeReview(
        targetBranch: String,
        onStateChange: (ReviewState) -> Unit
    ): ReviewResult {
        val settings = PluginSettingsState.getInstance(project)
        val baseBranch = settings.baseBranch

        val providerConfig = settings.getDefaultProvider()
            ?: throw IllegalStateException("请先在设置中配置大模型 API Key")

        val apiKey = CredentialManager.getApiKey(providerConfig.id)
            ?: throw IllegalStateException("未找到 Provider「${providerConfig.modelName}」的 API Key，请在设置中配置")

        // Phase 1: Computing Diff
        onStateChange(ReviewState.ComputingDiff)
        val diffEngine = createDiffEngine()

        val changeSet: ChangeSet
        try {
            changeSet = diffEngine.computeDiff(targetBranch, baseBranch)
        } catch (e: Exception) {
            val message = "Git 差异计算失败: ${e.message}"
            logger.warn(message, e)
            onStateChange(ReviewState.Error(message, retryable = true))
            throw e
        }

        // Handle empty diff
        if (changeSet.files.isEmpty()) {
            val emptyResult = ReviewResult(
                changeSet = changeSet,
                fileResults = emptyList(),
                overallRiskLevel = RiskLevel.LOW,
                summary = RiskSummary(
                    highCount = 0,
                    mediumCount = 0,
                    lowCount = 0,
                    totalFiles = 0,
                    totalComments = 0
                ),
                timestamp = System.currentTimeMillis()
            )
            onStateChange(ReviewState.Completed(emptyResult))
            return emptyResult
        }

        // Phase 2: Analyzing
        onStateChange(ReviewState.Analyzing(completed = 0, total = changeSet.files.size))
        val reviewEngine = createReviewEngine()

        val result: ReviewResult
        try {
            result = reviewEngine.analyzeChangeSet(changeSet, providerConfig, apiKey) { completed, total ->
                onStateChange(ReviewState.Analyzing(completed, total))
            }
        } catch (e: Exception) {
            val message = "代码分析失败: ${e.message}"
            logger.warn(message, e)
            onStateChange(ReviewState.Error(message, retryable = true))
            throw e
        }

        // Phase 3: Completed
        onStateChange(ReviewState.Completed(result))
        return result
    }

    override fun exportReport(reviewResult: ReviewResult, outputPath: String) {
        val settings = PluginSettingsState.getInstance(project)
        val providerConfig = settings.getDefaultProvider()

        val metadata = ReportMetadata(
            targetBranch = reviewResult.changeSet.targetBranch,
            baseBranch = reviewResult.changeSet.baseBranch,
            reviewTime = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")),
            llmProvider = providerConfig?.providerType?.name ?: "Unknown",
            modelName = providerConfig?.modelName ?: "Unknown"
        )

        val reportEngine = createReportEngine()
        val markdown = reportEngine.generateMarkdownReport(reviewResult, metadata)

        File(outputPath).writeText(markdown, Charsets.UTF_8)
        logger.info("Review report exported to: $outputPath")
    }
}
