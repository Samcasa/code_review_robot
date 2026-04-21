package com.samcasa.codereview.engine

import com.samcasa.codereview.model.BranchList
import com.samcasa.codereview.model.ChangeSet

/**
 * 差异计算引擎接口，负责计算两个分支之间的文件差异。
 */
interface DiffEngine {
    /**
     * 计算目标分支与基准分支之间的差异
     * @param targetBranch 目标分支名称
     * @param baseBranch 基准分支名称，默认 origin/master
     * @return 变更文件集合
     */
    fun computeDiff(targetBranch: String, baseBranch: String): ChangeSet

    /**
     * 获取仓库所有分支列表
     * @return 本地分支和远程分支列表
     */
    fun listBranches(): BranchList

    /**
     * 获取当前活跃分支名称
     * @return 当前 HEAD 分支名，detached HEAD 时返回 null
     */
    fun getCurrentBranch(): String?
}
