package com.samcasa.codereview.service

import com.samcasa.codereview.model.ReviewResult
import com.samcasa.codereview.model.ReviewState

/**
 * Review 业务服务接口。
 * 协调各引擎完成完整 Review 流程的顶层服务。
 */
interface ReviewService {
    /**
     * 执行完整 Review 流程。
     * 协调 DiffEngine → ReviewEngine 完成差异计算和代码分析，
     * 通过 onStateChange 回调驱动 UI 状态更新（Idle → ComputingDiff → Analyzing → Completed/Error）。
     *
     * @param targetBranch 目标分支
     * @param onStateChange 状态变更回调
     * @return 完整 Review 结果
     */
    fun executeReview(
        targetBranch: String,
        onStateChange: (ReviewState) -> Unit
    ): ReviewResult

    /**
     * 导出 Review 报告为 Markdown 文件。
     *
     * @param reviewResult 完整 Review 结果
     * @param outputPath 输出文件路径
     */
    fun exportReport(reviewResult: ReviewResult, outputPath: String)
}
