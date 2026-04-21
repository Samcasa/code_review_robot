package com.samcasa.codereview.ui

import com.intellij.diff.DiffContentFactory
import com.intellij.diff.DiffManager
import com.intellij.diff.requests.SimpleDiffRequest
import com.intellij.openapi.diagnostic.Logger
import com.intellij.openapi.project.Project
import com.samcasa.codereview.model.FileReviewResult
import com.samcasa.codereview.model.ReviewComment
import com.samcasa.codereview.model.RiskLevel
import com.samcasa.codereview.settings.PluginSettingsState
import org.eclipse.jgit.lib.Repository
import org.eclipse.jgit.revwalk.RevWalk
import org.eclipse.jgit.storage.file.FileRepositoryBuilder
import org.eclipse.jgit.treewalk.TreeWalk
import java.io.File

/**
 * Diff 视图辅助工具。
 * 使用 IntelliJ DiffManager API 打开文件的 Diff 视图，
 * 左侧显示基准分支版本，右侧显示目标分支版本。
 */
object DiffViewHelper {

    private val logger = Logger.getInstance(DiffViewHelper::class.java)

    /**
     * 打开指定文件的 Diff 视图。
     * @param project 当前项目
     * @param fileResult 文件 Review 结果
     * @param targetBranch 目标分支名称
     */
    fun openDiffView(project: Project, fileResult: FileReviewResult, targetBranch: String) {
        val settings = PluginSettingsState.getInstance(project)
        val baseBranch = settings.baseBranch
        val filePath = fileResult.filePath

        try {
            val projectRoot = File(project.basePath ?: return)
            val repo = FileRepositoryBuilder()
                .setGitDir(File(projectRoot, ".git"))
                .readEnvironment()
                .findGitDir()
                .build()

            repo.use {
                val baseContent = getFileContent(repo, baseBranch, filePath) ?: ""
                val targetContent = getFileContent(repo, targetBranch, filePath) ?: ""

                val contentFactory = DiffContentFactory.getInstance()
                val leftContent = contentFactory.create(project, baseContent)
                val rightContent = contentFactory.create(project, targetContent)

                // Build title with review comment summary
                val title = buildDiffTitle(filePath, fileResult.comments)

                val request = SimpleDiffRequest(
                    title,
                    leftContent,
                    rightContent,
                    "$baseBranch: $filePath",
                    "$targetBranch: $filePath"
                )

                DiffManager.getInstance().showDiff(project, request)
            }
        } catch (e: Exception) {
            logger.warn("Failed to open diff view for $filePath", e)
        }
    }

    /**
     * 从 Git 仓库中读取指定分支上某文件的内容。
     */
    private fun getFileContent(repo: Repository, branch: String, filePath: String): String? {
        val objectId = repo.resolve(branch) ?: return null
        RevWalk(repo).use { revWalk ->
            val commit = revWalk.parseCommit(objectId)
            val tree = commit.tree
            TreeWalk.forPath(repo, filePath, tree)?.use { treeWalk ->
                val blobId = treeWalk.getObjectId(0)
                val loader = repo.open(blobId)
                return String(loader.bytes, Charsets.UTF_8)
            }
            return null
        }
    }

    /**
     * 构建 Diff 视图标题，包含 Review 意见摘要。
     */
    private fun buildDiffTitle(filePath: String, comments: List<ReviewComment>): String {
        if (comments.isEmpty()) return filePath

        val highCount = comments.count { it.riskLevel == RiskLevel.HIGH }
        val mediumCount = comments.count { it.riskLevel == RiskLevel.MEDIUM }
        val lowCount = comments.count { it.riskLevel == RiskLevel.LOW }

        val parts = mutableListOf<String>()
        if (highCount > 0) parts.add("高:$highCount")
        if (mediumCount > 0) parts.add("中:$mediumCount")
        if (lowCount > 0) parts.add("低:$lowCount")

        val summaryLine = parts.joinToString(" ")
        val commentSummary = comments.take(3).joinToString(" | ") { c ->
            "[${c.riskLevel}] L${c.lineNumber}: ${c.description.take(40)}"
        }
        val more = if (comments.size > 3) " ... 共${comments.size}条意见" else ""

        return "$filePath — Review: $summaryLine — $commentSummary$more"
    }
}
