package com.samcasa.codereview.engine

import com.samcasa.codereview.model.ReportMetadata
import com.samcasa.codereview.model.ReviewResult

/**
 * 报告生成引擎接口，负责将 Review 结果转换为格式化报告。
 */
interface ReportEngine {
    /**
     * 生成 Markdown 格式的 Review 报告
     * @param reviewResult 完整 Review 结果
     * @param metadata 报告元数据（分支名、时间等）
     * @return Markdown 格式字符串
     */
    fun generateMarkdownReport(reviewResult: ReviewResult, metadata: ReportMetadata): String
}
