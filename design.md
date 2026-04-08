# 设计文档：IntelliJ IDEA 代码 Review 自动化插件

## 概述

本设计文档描述一个 IntelliJ IDEA 插件的技术架构与实现方案。该插件通过集成 Git diff 能力和大语言模型（LLM）服务，为开发者提供自动化代码 Review 功能。核心流程为：获取分支差异 → 调用 LLM 分析代码 → 展示 Review 意见与风险评估 → 支持报告导出。

插件基于 IntelliJ Platform SDK 开发，使用 Kotlin 作为主要开发语言，遵循 IntelliJ 插件开发规范（Gradle + IntelliJ Platform Gradle Plugin）。

### 关键设计决策

| 决策 | 选择 | 理由 |
|------|------|------|
| 开发语言 | Kotlin | IntelliJ 官方推荐，与平台 API 兼容性最佳 |
| 构建工具 | Gradle + IntelliJ Platform Gradle Plugin 2.x | 官方标准构建方式 |
| Git 操作 | JGit 库 | 纯 Java 实现，无需外部 Git 命令行依赖 |
| LLM 调用 | OkHttp + 统一适配层 | 轻量级 HTTP 客户端，适配多 Provider |
| API Key 存储 | IntelliJ CredentialStore API | 平台原生加密存储，安全可靠 |
| Diff 展示 | IntelliJ DiffManager API | 平台原生 Diff 视图，体验一致 |
| 序列化 | kotlinx.serialization (JSON) | Kotlin 原生序列化，类型安全 |

## 架构

### 整体架构

插件采用分层架构，核心分为四层：

```mermaid
graph TB
    subgraph UI层
        A[Review Tool Window]
        B[Diff Viewer]
        C[Settings Page]
    end

    subgraph 服务层
        D[ReviewService]
        E[DiffService]
        F[LlmService]
        G[ReportService]
    end

    subgraph 引擎层
        H[DiffEngine]
        I[ReviewEngine]
        J[ReportEngine]
    end

    subgraph 基础设施层
        K[GitRepository - JGit]
        L[LlmProviderAdapter]
        M[CredentialStore]
        N[PluginSettings]
    end

    A --> D
    A --> E
    B --> D
    C --> N
    C --> M

    D --> I
    D --> F
    E --> H
    G --> J

    H --> K
    I --> F
    F --> L
    L --> M
```

### 数据流

```mermaid
sequenceDiagram
    participant User
    participant ReviewPanel as Review Panel
    participant ReviewService
    participant DiffEngine
    participant ReviewEngine
    participant LlmService
    participant LlmProvider as LLM Provider API

    User->>ReviewPanel: 点击「Review 当前分支」
    ReviewPanel->>ReviewService: startReview(branch)
    ReviewService->>DiffEngine: computeDiff(branch, baseBranch)
    DiffEngine-->>ReviewService: ChangeSet
    ReviewService->>ReviewPanel: 更新进度（差异计算完成）

    loop 逐文件分析
        ReviewService->>ReviewEngine: analyzeFile(fileDiff)
        ReviewEngine->>LlmService: sendPrompt(codeDiff)
        LlmService->>LlmProvider: HTTP POST /chat/completions
        LlmProvider-->>LlmService: LLM Response
        LlmService-->>ReviewEngine: 解析后的 Review 意见
        ReviewEngine-->>ReviewService: ReviewResult(comments, riskLevel)
        ReviewService->>ReviewPanel: 更新进度（X/Y 文件）
    end

    ReviewService->>ReviewPanel: 展示完整 Review 结果
```

## 组件与接口

### 1. DiffEngine（差异计算引擎）

负责通过 JGit 计算两个分支之间的文件差异。

```kotlin
interface DiffEngine {
    suspend fun computeDiff(targetBranch: String, baseBranch: String): ChangeSet
    fun listBranches(): BranchList
    fun getCurrentBranch(): String?
}
```

### 2. ReviewEngine（Review 分析引擎）

负责将代码差异发送给 LLM 并解析返回的 Review 意见。

```kotlin
interface ReviewEngine {
    suspend fun analyzeFile(fileDiff: FileDiff, providerConfig: LlmProviderConfig): FileReviewResult
    suspend fun analyzeChangeSet(
        changeSet: ChangeSet,
        providerConfig: LlmProviderConfig,
        onProgress: (Int, Int) -> Unit
    ): ReviewResult
}
```

### 3. LlmService（大模型服务层）

统一适配多个 LLM Provider 的调用接口。

```kotlin
interface LlmService {
    suspend fun sendReviewRequest(prompt: String, config: LlmProviderConfig): String
    suspend fun validateApiKey(config: LlmProviderConfig): ValidationResult
}
```

### 4. LlmProviderAdapter（Provider 适配器）

为不同 LLM Provider 提供统一的请求/响应适配。

```kotlin
interface LlmProviderAdapter {
    val providerType: LlmProviderType
    fun buildRequestBody(prompt: String, modelName: String): String
    fun parseResponse(responseBody: String): String
    fun getEndpointUrl(baseUrl: String?): String
    fun buildAuthHeader(apiKey: String): Pair<String, String>
}
```

### 5. ReportEngine（报告生成引擎）

```kotlin
interface ReportEngine {
    fun generateMarkdownReport(reviewResult: ReviewResult, metadata: ReportMetadata): String
}
```

### 6. ReviewService（Review 业务服务）

```kotlin
interface ReviewService {
    suspend fun executeReview(targetBranch: String, onStateChange: (ReviewState) -> Unit): ReviewResult
    fun exportReport(reviewResult: ReviewResult, outputPath: String)
}
```

### 7. UI 组件

```kotlin
class ReviewToolWindowFactory : ToolWindowFactory {
    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow)
}

class ReviewPanel(private val project: Project) : JPanel() {
    fun startReview(branch: String)
    fun updateProgress(state: ReviewState)
    fun displayResults(result: ReviewResult)
    fun filterByRiskLevel(level: RiskLevel?)
}

class PluginSettingsConfigurable : Configurable {
    // 基准分支配置、排除文件模式、LLM Provider 管理、API Key 验证
}
```

## 数据模型

### 核心数据结构

```kotlin
// ===== Diff 相关 =====
data class ChangeSet(val targetBranch: String, val baseBranch: String, val files: List<FileDiff>)
data class FileDiff(val filePath: String, val changeType: ChangeType, val hunks: List<DiffHunk>)
enum class ChangeType { ADDED, MODIFIED, DELETED, RENAMED }
data class DiffHunk(val oldStartLine: Int, val oldLineCount: Int, val newStartLine: Int, val newLineCount: Int, val content: String)
data class BranchList(val localBranches: List<String>, val remoteBranches: List<String>)

// ===== Review 相关 =====
data class ReviewResult(val changeSet: ChangeSet, val fileResults: List<FileReviewResult>, val overallRiskLevel: RiskLevel, val summary: RiskSummary, val timestamp: Long)
data class FileReviewResult(val filePath: String, val comments: List<ReviewComment>, val fileRiskLevel: RiskLevel)
data class ReviewComment(val filePath: String, val lineNumber: Int, val endLineNumber: Int?, val type: CommentType, val riskLevel: RiskLevel, val description: String, val suggestion: String?)
enum class CommentType { SECURITY_RISK, PERFORMANCE_ISSUE, CODE_STYLE, LOGIC_ERROR, MAINTAINABILITY }
enum class RiskLevel { HIGH, MEDIUM, LOW }
data class RiskSummary(val highCount: Int, val mediumCount: Int, val lowCount: Int, val totalFiles: Int, val totalComments: Int)

// ===== Review 状态 =====
sealed class ReviewState {
    object Idle : ReviewState()
    object ComputingDiff : ReviewState()
    data class Analyzing(val completed: Int, val total: Int) : ReviewState()
    data class Completed(val result: ReviewResult) : ReviewState()
    data class Error(val message: String, val retryable: Boolean) : ReviewState()
}

// ===== LLM 配置 =====
data class LlmProviderConfig(val id: String, val providerType: LlmProviderType, val apiBaseUrl: String?, val modelName: String, val isDefault: Boolean)
enum class LlmProviderType { OPENAI, ANTHROPIC, QWEN, DEEPSEEK, CUSTOM }
data class ValidationResult(val success: Boolean, val errorMessage: String?)
data class ReportMetadata(val targetBranch: String, val baseBranch: String, val reviewTime: String, val llmProvider: String, val modelName: String)
data class PluginSettings(val baseBranch: String = "origin/master", val excludePatterns: List<String> = emptyList(), val llmProviders: List<LlmProviderConfig> = emptyList())
```

### 数据持久化

| 数据 | 存储方式 | 说明 |
|------|----------|------|
| 插件设置 | IntelliJ `PersistentStateComponent` | 项目级配置，存储在 `.idea/` 目录 |
| LLM Provider 列表 | `PersistentStateComponent` | Provider 元信息（不含 API Key） |
| API Key | IntelliJ `CredentialStore` API | 加密存储，与系统密钥链集成 |
| Review 结果 | 内存（不持久化） | 每次 Review 重新生成 |

### LLM Provider 默认配置

| Provider | 默认 Base URL | 认证方式 | 请求格式 |
|----------|---------------|----------|----------|
| OpenAI | `https://api.openai.com/v1` | `Authorization: Bearer {key}` | OpenAI Chat Completions |
| Anthropic | `https://api.anthropic.com/v1` | `x-api-key: {key}` | Anthropic Messages API |
| 通义千问 | `https://dashscope.aliyuncs.com/compatible-mode/v1` | `Authorization: Bearer {key}` | OpenAI 兼容格式 |
| DeepSeek | `https://api.deepseek.com/v1` | `Authorization: Bearer {key}` | OpenAI 兼容格式 |
| Custom | 用户自定义 | `Authorization: Bearer {key}` | OpenAI 兼容格式 |

## 正确性属性（Correctness Properties）

### Property 1: 风险摘要计数正确性
*对于任意* ReviewComment 列表，RiskSummary 中 highCount + mediumCount + lowCount 应等于 comment 总数。**验证需求: 1.4**

### Property 2: Markdown 报告完整性
*对于任意* ReviewResult 和 ReportMetadata，生成的 Markdown 报告应包含所有必要字段。**验证需求: 4.1, 4.2**

### Property 3: LLM 响应解析正确性
*对于任意* 符合格式的 LLM 响应，解析后的 ReviewComment 应包含有效的 CommentType 和 RiskLevel。**验证需求: 5.1, 5.2**

### Property 4: 文件综合风险等级计算
*对于任意* 非空 ReviewComment 列表，文件综合 RiskLevel 应等于最高 RiskLevel。**验证需求: 5.3**

### Property 5: 文件列表风险排序
*对于任意* FileReviewResult 列表，排序后每个元素的 fileRiskLevel 应 >= 后续元素。**验证需求: 5.4**

### Property 6: 风险等级筛选正确性
*对于任意* FileReviewResult 列表和筛选条件，结果应仅包含匹配的文件。**验证需求: 5.5**

### Property 7: 文件路径排除模式匹配
*对于任意* 文件路径和排除模式，匹配的文件应被排除。**验证需求: 7.3**

## 错误处理

| 错误类型 | 触发场景 | 处理方式 | 对应需求 |
|----------|----------|----------|----------|
| Git 操作错误 | 分支不存在、仓库未初始化 | 停止 Review，显示错误信息 | 6.4 |
| 网络超时 | LLM API 调用超时 | 错误提示 + 重试按钮 | 6.5 |
| LLM API 错误 | API Key 无效、配额耗尽 | 错误提示 + 重试按钮 | 6.5, 8.7 |
| LLM 响应解析错误 | 非预期格式 | 跳过该文件，继续处理 | - |
| 未配置 LLM | 无 Provider 配置 | 提示配置，提供跳转链接 | 8.8 |

### ReviewState 状态机

```mermaid
stateDiagram-v2
    [*] --> Idle
    Idle --> ComputingDiff: 用户触发 Review
    ComputingDiff --> Analyzing: Diff 计算完成
    ComputingDiff --> Error: Git 操作错误
    Analyzing --> Completed: 所有文件分析完成
    Analyzing --> Error: 网络超时/LLM 错误
    Error --> ComputingDiff: 用户点击重试
    Completed --> Idle: 用户触发新 Review
    Error --> Idle: 用户取消
```

## 测试策略

使用 Kotest Property Testing 进行属性测试，每个属性至少 100 次迭代。单元测试覆盖各引擎组件，集成测试验证 Git 操作和 LLM API 调用，UI 测试使用 IntelliJ Platform Test Framework。
