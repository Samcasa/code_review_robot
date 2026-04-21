package com.samcasa.codereview.engine.impl

import com.samcasa.codereview.engine.DiffEngine
import com.samcasa.codereview.model.*
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.diff.DiffEntry
import org.eclipse.jgit.diff.DiffFormatter
import org.eclipse.jgit.lib.ObjectId
import org.eclipse.jgit.lib.Repository
import org.eclipse.jgit.revwalk.RevWalk
import org.eclipse.jgit.storage.file.FileRepositoryBuilder
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.FileSystems
import java.nio.file.PathMatcher
import java.nio.file.Paths

/**
 * 基于 JGit 的 DiffEngine 实现。
 *
 * @param projectRoot 项目根目录（包含 .git 的目录）
 * @param excludePatterns 文件排除 glob 模式列表
 */
class JGitDiffEngine(
    private val projectRoot: File,
    private val excludePatterns: List<String> = emptyList()
) : DiffEngine {

    private fun openRepository(): Repository {
        return FileRepositoryBuilder()
            .setGitDir(File(projectRoot, ".git"))
            .readEnvironment()
            .findGitDir()
            .build()
    }

    override fun computeDiff(targetBranch: String, baseBranch: String): ChangeSet {
        openRepository().use { repo ->
            val baseTree = resolveTreeId(repo, baseBranch)
            val targetTree = resolveTreeId(repo, targetBranch)

            val diffs = computeDiffEntries(repo, baseTree, targetTree)
            val fileDiffs = diffs
                .map { entry -> toFileDiff(repo, entry) }
                .filter { fileDiff -> !isExcluded(fileDiff.filePath) }

            return ChangeSet(
                targetBranch = targetBranch,
                baseBranch = baseBranch,
                files = fileDiffs
            )
        }
    }

    override fun listBranches(): BranchList {
        openRepository().use { repo ->
            Git(repo).use { git ->
                val localBranches = git.branchList()
                    .call()
                    .map { ref -> Repository.shortenRefName(ref.name) }

                val remoteBranches = git.branchList()
                    .setListMode(org.eclipse.jgit.api.ListBranchCommand.ListMode.REMOTE)
                    .call()
                    .map { ref -> Repository.shortenRefName(ref.name) }

                return BranchList(
                    localBranches = localBranches,
                    remoteBranches = remoteBranches
                )
            }
        }
    }

    override fun getCurrentBranch(): String? {
        openRepository().use { repo ->
            val head = repo.fullBranch ?: return null
            return if (head.startsWith("refs/heads/")) {
                Repository.shortenRefName(head)
            } else {
                // detached HEAD
                null
            }
        }
    }

    /**
     * 解析分支名称为 tree ObjectId。
     * 尝试多种引用格式：原始名称、refs/heads/、refs/remotes/。
     */
    private fun resolveTreeId(repo: Repository, branchName: String): ObjectId {
        // 尝试多种格式解析
        val candidates = listOf(
            branchName,
            "refs/heads/$branchName",
            "refs/remotes/$branchName",
            "refs/remotes/origin/$branchName"
        )
        for (candidate in candidates) {
            val objectId = repo.resolve(candidate)
            if (objectId != null) {
                RevWalk(repo).use { revWalk ->
                    val commit = revWalk.parseCommit(objectId)
                    return commit.tree.id
                }
            }
        }
        // 列出所有可用引用帮助调试
        val allRefs = repo.refDatabase.refs.map { it.name }
        throw IllegalArgumentException(
            "分支不存在: $branchName\n尝试了: $candidates\n可用引用: ${allRefs.take(20)}"
        )
    }

    /**
     * 计算两棵树之间的 DiffEntry 列表。
     */
    private fun computeDiffEntries(
        repo: Repository,
        baseTree: ObjectId,
        targetTree: ObjectId
    ): List<DiffEntry> {
        val outputStream = ByteArrayOutputStream()
        DiffFormatter(outputStream).use { formatter ->
            formatter.setRepository(repo)
            formatter.isDetectRenames = true
            return formatter.scan(baseTree, targetTree)
        }
    }

    /**
     * 将 JGit DiffEntry 转换为 FileDiff 数据模型。
     */
    private fun toFileDiff(repo: Repository, entry: DiffEntry): FileDiff {
        val changeType = when (entry.changeType) {
            DiffEntry.ChangeType.ADD -> ChangeType.ADDED
            DiffEntry.ChangeType.MODIFY -> ChangeType.MODIFIED
            DiffEntry.ChangeType.DELETE -> ChangeType.DELETED
            DiffEntry.ChangeType.RENAME -> ChangeType.RENAMED
            DiffEntry.ChangeType.COPY -> ChangeType.ADDED
        }

        val filePath = when (entry.changeType) {
            DiffEntry.ChangeType.DELETE -> entry.oldPath
            else -> entry.newPath
        }

        val hunks = extractHunks(repo, entry)

        return FileDiff(
            filePath = filePath,
            changeType = changeType,
            hunks = hunks
        )
    }

    /**
     * 从 DiffEntry 中提取 DiffHunk 列表。
     */
    private fun extractHunks(repo: Repository, entry: DiffEntry): List<DiffHunk> {
        val outputStream = ByteArrayOutputStream()
        DiffFormatter(outputStream).use { formatter ->
            formatter.setRepository(repo)
            formatter.isDetectRenames = true
            formatter.format(entry)
            formatter.flush()
        }

        val diffText = outputStream.toString(Charsets.UTF_8)
        return parseDiffHunks(diffText)
    }

    /**
     * 解析 unified diff 文本中的 hunk 信息。
     */
    internal fun parseDiffHunks(diffText: String): List<DiffHunk> {
        val hunks = mutableListOf<DiffHunk>()
        val hunkHeaderRegex = Regex("""@@ -(\d+)(?:,(\d+))? \+(\d+)(?:,(\d+))? @@(.*)""")

        val lines = diffText.lines()
        var i = 0
        while (i < lines.size) {
            val match = hunkHeaderRegex.find(lines[i])
            if (match != null) {
                val oldStart = match.groupValues[1].toInt()
                val oldCount = match.groupValues[2].ifEmpty { "1" }.toInt()
                val newStart = match.groupValues[3].toInt()
                val newCount = match.groupValues[4].ifEmpty { "1" }.toInt()

                // Collect hunk content lines
                val contentLines = mutableListOf<String>()
                i++
                while (i < lines.size && !lines[i].startsWith("@@") && !lines[i].startsWith("diff --git")) {
                    contentLines.add(lines[i])
                    i++
                }

                hunks.add(
                    DiffHunk(
                        oldStartLine = oldStart,
                        oldLineCount = oldCount,
                        newStartLine = newStart,
                        newLineCount = newCount,
                        content = contentLines.joinToString("\n")
                    )
                )
            } else {
                i++
            }
        }
        return hunks
    }

    /**
     * 判断文件路径是否匹配任一排除模式。
     * 支持 glob 模式，如 *.min.js、build/ 等。
     */
    internal fun isExcluded(filePath: String): Boolean {
        if (excludePatterns.isEmpty()) return false
        return excludePatterns.any { pattern -> matchesGlob(filePath, pattern) }
    }

    companion object {
        /**
         * 判断文件路径是否匹配 glob 模式。
         * 支持常见 glob 语法：*、**、? 等。
         */
        fun matchesGlob(filePath: String, pattern: String): Boolean {
            val normalizedPattern = normalizePattern(pattern)
            val matcher: PathMatcher = FileSystems.getDefault()
                .getPathMatcher("glob:$normalizedPattern")
            return matcher.matches(Paths.get(filePath))
        }

        /**
         * 规范化 glob 模式：
         * - "build/" → "build/**" (目录模式匹配目录下所有文件)
         * - "*.min.js" → "**/*.min.js" (无路径分隔符的模式匹配任意深度)
         */
        private fun normalizePattern(pattern: String): String {
            val trimmed = pattern.trim()
            return when {
                // 目录模式：build/ → build/**
                trimmed.endsWith("/") -> "${trimmed}**"
                // 无路径分隔符且不以 ** 开头的简单模式：*.min.js → **/*.min.js
                !trimmed.contains("/") && !trimmed.startsWith("**") -> "**/$trimmed"
                else -> trimmed
            }
        }
    }
}
