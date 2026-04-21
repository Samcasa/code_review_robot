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
    /**
     * 计算目标分支与基准分支之间的差异
     * @param targetBranch 目标分支名称
     * @param baseBranch 基准分支名称，默认 origin/master
     * @return 变更文件集合
     */
    suspend fun computeDiff(targetBranch: String, baseBranch: String): ChangeSet

    /**
     * 获取仓库所有分支列表
     * @return 本地分支和远程分支列表
     */
    fun listBranches(): BranchList

    /**
     * 获取当前活跃分支名称
     */
    fun getCurrentBranch(): String?
}
```

### 2. ReviewEngine（Review 分析引擎）

负责将代码差异发送给 LLM 并解析返回的 Review 意见。

```kotlin
interface ReviewEngine {
    /**
     * 分析单个文件的代码差异
     * @param fileDiff 文件差异信息
     * @param providerConfig 使用的 LLM Provider 配置
     * @return 该文件的 Review 结果
     */
    suspend fun analyzeFile(fileDiff: FileDiff, providerConfig: LlmProviderConfig): FileReviewResult

    /**
     * 分析整个 ChangeSet
     * @param changeSet 变更集合
     * @param providerConfig LLM Provider 配置
     * @param onProgress 进度回调 (completedCount, totalCount)
     * @return 完整 Review 结果
     */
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
    /**
     * 发送 Review 请求到指定 LLM Provider
     * @param prompt Review 提示词
     * @param config Provider 配置
     * @return LLM 原始响应文本
     */
    suspend fun sendReviewRequest(prompt: String, config: LlmProviderConfig): String

    /**
     * 验证 API Key 有效性
     * @param config Provider 配置
     * @return 验证结果
     */
    suspend fun validateApiKey(config: LlmProviderConfig): ValidationResult
}
```

### 4. LlmProviderAdapter（Provider 适配器）

为不同 LLM Provider 提供统一的请求/响应适配。

```kotlin
interface LlmProviderAdapter {
    val providerType: LlmProviderType

    /**
     * 构建 HTTP 请求体
     */
    fun buildRequestBody(prompt: String, modelName: String): String

    /**
     * 解析 HTTP 响应体
     */
    fun parseResponse(responseBody: String): String

    /**
     * 获取 API 端点 URL
     */
    fun getEndpointUrl(baseUrl: String?): String

    /**
     * 构建认证 Header
     */
    fun buildAuthHeader(apiKey: String): Pair<String, String>
}
```

### 5. ReportEngine（报告生成引擎）

负责将 Review 结果转换为 Markdown 格式报告。

```kotlin
interface ReportEngine {
    /**
     * 生成 Markdown 格式的 Review 报告
     * @param reviewResult 完整 Review 结果
     * @param metadata 报告元数据（分支名、时间等）
     * @return Markdown 格式字符串
     */
    fun generateMarkdownReport(reviewResult: ReviewResult, metadata: ReportMetadata): String
}
```

### 6. ReviewService（Review 业务服务）

协调各引擎完成完整 Review 流程的顶层服务。

```kotlin
interface ReviewService {
    /**
     * 执行完整 Review 流程
     * @param targetBranch 目标分支
     * @param onStateChange 状态变更回调
     */
    suspend fun executeReview(
        targetBranch: String,
        onStateChange: (ReviewState) -> Unit
    ): ReviewResult

    /**
     * 导出 Review 报告
     */
    fun exportReport(reviewResult: ReviewResult, outputPath: String)
}
```

### 7. UI 组件

#### ReviewToolWindowFactory

```kotlin
class ReviewToolWindowFactory : ToolWindowFactory {
    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow)
}
```

#### ReviewPanel（主面板）

```kotlin
class ReviewPanel(private val project: Project) : JPanel() {
    // 顶部操作栏：Review 按钮、分支选择、LLM Provider 选择、刷新
    // 中部文件列表：带风险等级颜色标签的文件树
    // 底部汇总区：风险统计摘要
    // 进度条与状态文本

    fun startReview(branch: String)
    fun updateProgress(state: ReviewState)
    fun displayResults(result: ReviewResult)
    fun filterByRiskLevel(level: RiskLevel?)
}
```

#### SettingsConfigurable（设置页面）

```kotlin
class PluginSettingsConfigurable : Configurable {
    // 基准分支配置
    // 排除文件模式配置
    // LLM Provider 列表管理（增删改）
    // 默认 Provider 选择
    // API Key 验证按钮
}
```

## 数据模型

### 核心数据结构

```kotlin
// ===== Diff 相关 =====

data class ChangeSet(
    val targetBranch: String,
    val baseBranch: String,
    val files: List<FileDiff>
)

data class FileDiff(
    val filePath: String,
    val changeType: ChangeType,  // ADDED, MODIFIED, DELETED, RENAMED
    val hunks: List<DiffHunk>
)

enum class ChangeType { ADDED, MODIFIED, DELETED, RENAMED }

data class DiffHunk(
    val oldStartLine: Int,
    val oldLineCount: Int,
    val newStartLine: Int,
    val newLineCount: Int,
    val content: String
)

data class BranchList(
    val localBranches: List<String>,
    val remoteBranches: List<String>
)

// ===== Review 相关 =====

data class ReviewResult(
    val changeSet: ChangeSet,
    val fileResults: List<FileReviewResult>,
    val overallRiskLevel: RiskLevel,
    val summary: RiskSummary,
    val timestamp: Long
)

data class FileReviewResult(
    val filePath: String,
    val comments: List<ReviewComment>,
    val fileRiskLevel: RiskLevel  // 取 comments 中最高 RiskLevel
)

data class ReviewComment(
    val filePath: String,
    val lineNumber: Int,
    val endLineNumber: Int?,
    val type: CommentType,
    val riskLevel: RiskLevel,
    val description: String,
    val suggestion: String?
)

enum class CommentType {
    SECURITY_RISK,       // 安全风险
    PERFORMANCE_ISSUE,   // 性能问题
    CODE_STYLE,          // 代码规范
    LOGIC_ERROR,         // 逻辑错误
    MAINTAINABILITY      // 可维护性
}

enum class RiskLevel { HIGH, MEDIUM, LOW }

data class RiskSummary(
    val highCount: Int,
    val mediumCount: Int,
    val lowCount: Int,
    val totalFiles: Int,
    val totalComments: Int
)

// ===== Review 状态 =====

sealed class ReviewState {
    object Idle : ReviewState()
    object ComputingDiff : ReviewState()
    data class Analyzing(val completed: Int, val total: Int) : ReviewState()
    data class Completed(val result: ReviewResult) : ReviewState()
    data class Error(val message: String, val retryable: Boolean) : ReviewState()
}

// ===== LLM 配置 =====

data class LlmProviderConfig(
    val id: String,
    val providerType: LlmProviderType,
    val apiBaseUrl: String?,   // 自定义端点，null 则使用默认
    val modelName: String,
    val isDefault: Boolean
    // API Key 通过 CredentialStore 单独存储，不在此结构中
)

enum class LlmProviderType {
    OPENAI,
    ANTHROPIC,
    QWEN,       // 通义千问
    DEEPSEEK,
    CUSTOM      // 兼容 OpenAI 接口的自定义服务
}

data class ValidationResult(
    val success: Boolean,
    val errorMessage: String?
)

// ===== 报告 =====

data class ReportMetadata(
    val targetBranch: String,
    val baseBranch: String,
    val reviewTime: String,
    val llmProvider: String,
    val modelName: String
)

// ===== 插件设置 =====

data class PluginSettings(
    val baseBranch: String = "origin/master",
    val excludePatterns: List<String> = emptyList(),
    val llmProviders: List<LlmProviderConfig> = emptyList()
)
```

### 数据持久化

| 数据 | 存储方式 | 说明 |
|------|----------|------|
| 插件设置 | IntelliJ `PersistentStateComponent` | 项目级配置，存储在 `.idea/` 目录 |
| LLM Provider 列表 | `PersistentStateComponent` | Provider 元信息（不含 API Key） |
| API Key | IntelliJ `CredentialStore` API | 加密存储，与系统密钥链集成 |
| Review 结果 | 内存（不持久化） | 每次 Review 重新生成，无需持久化 |

### LLM Provider 默认配置

| Provider | 默认 Base URL | 认证方式 | 请求格式 |
|----------|---------------|----------|----------|
| OpenAI | `https://api.openai.com/v1` | `Authorization: Bearer {key}` | OpenAI Chat Completions |
| Anthropic | `https://api.anthropic.com/v1` | `x-api-key: {key}` | Anthropic Messages API |
| 通义千问 | `https://dashscope.aliyuncs.com/compatible-mode/v1` | `Authorization: Bearer {key}` | OpenAI 兼容格式 |
| DeepSeek | `https://api.deepseek.com/v1` | `Authorization: Bearer {key}` | OpenAI 兼容格式 |
| Custom | 用户自定义 | `Authorization: Bearer {key}` | OpenAI 兼容格式 |

## 正确性属性（Correctness Properties）

*属性（Property）是指在系统所有有效执行中都应成立的特征或行为——本质上是对系统应做什么的形式化陈述。属性是人类可读规格说明与机器可验证正确性保证之间的桥梁。*

### Property 1: 风险摘要计数正确性

*对于任意* ReviewComment 列表，计算得到的 RiskSummary 中 highCount、mediumCount、lowCount 之和应等于 comment 总数，且每个计数应等于对应 RiskLevel 的 comment 数量。

**验证需求: 1.4**

### Property 2: Markdown 报告完整性

*对于任意* ReviewResult 和 ReportMetadata，生成的 Markdown 报告应包含：报告标题、目标分支名称、基准分支名称、Review 时间、风险摘要统计，以及每一条 ReviewComment 的文件路径、行号、意见类型和描述文本。

**验证需求: 4.1, 4.2**

### Property 3: LLM 响应解析正确性

*对于任意* 符合预定义格式的 LLM 响应文本，解析后的每条 ReviewComment 应包含有效的 CommentType（属于 SECURITY_RISK、PERFORMANCE_ISSUE、CODE_STYLE、LOGIC_ERROR、MAINTAINABILITY 之一）和有效的 RiskLevel（属于 HIGH、MEDIUM、LOW 之一）。

**验证需求: 5.1, 5.2**

### Property 4: 文件综合风险等级计算

*对于任意* 非空的 ReviewComment 列表，该文件的综合 RiskLevel 应等于列表中所有 comment 的 RiskLevel 的最大值（HIGH > MEDIUM > LOW）。

**验证需求: 5.3**

### Property 5: 文件列表风险排序

*对于任意* FileReviewResult 列表，按综合 RiskLevel 排序后，列表中每个元素的 fileRiskLevel 应大于等于其后续元素的 fileRiskLevel。

**验证需求: 5.4**

### Property 6: 风险等级筛选正确性

*对于任意* FileReviewResult 列表和任意 RiskLevel 筛选条件，筛选结果中的每个文件的 fileRiskLevel 应等于筛选条件，且结果数量应等于原列表中匹配该 RiskLevel 的文件数量。

**验证需求: 5.5**

### Property 7: 文件路径排除模式匹配

*对于任意* 文件路径和排除模式列表，若文件路径匹配任一排除模式，则该文件应被排除在 ChangeSet 之外；若不匹配任何模式，则应保留。

**验证需求: 7.3**

## 错误处理

### 错误分类与处理策略

| 错误类型 | 触发场景 | 处理方式 | 对应需求 |
|----------|----------|----------|----------|
| Git 操作错误 | 分支不存在、仓库未初始化、权限不足 | 停止 Review，显示具体错误信息 | 6.4 |
| 网络超时 | LLM API 调用超时 | 显示错误提示 + 重试按钮 | 6.5 |
| LLM API 错误 | API Key 无效、配额耗尽、服务不可用 | 显示错误提示 + 重试按钮 | 6.5, 8.7 |
| LLM 响应解析错误 | LLM 返回非预期格式 | 记录日志，跳过该文件，继续处理其他文件 | - |
| 配置错误 | 基准分支不存在 | 配置页面显示校验错误 | 7.5 |
| 未配置 LLM | 无任何 LLM Provider 配置 | 提示用户配置，提供跳转链接 | 8.8 |
| 空差异集 | 分支无差异 | 显示提示信息，禁用导出按钮 | 1.5, 4.4 |

### 错误处理原则

1. **优雅降级**：单个文件分析失败不影响其他文件的 Review 流程
2. **用户可操作**：所有错误提示应包含明确的操作指引（重试、检查配置等）
3. **日志记录**：所有错误通过 IntelliJ `Logger` 记录，便于排查
4. **超时控制**：LLM API 调用设置 30 秒超时，可在设置中调整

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

### 测试分层

#### 1. 属性测试（Property-Based Testing）

使用 [Kotest](https://kotest.io/) 的 Property Testing 模块（`kotest-property`），每个属性测试运行至少 100 次迭代。

| 属性 | 测试目标 | 生成器 |
|------|----------|--------|
| Property 1 | `RiskSummary` 计数 | 随机 `List<ReviewComment>` |
| Property 2 | Markdown 报告完整性 | 随机 `ReviewResult` + `ReportMetadata` |
| Property 3 | LLM 响应解析 | 随机生成符合格式的 LLM 响应字符串 |
| Property 4 | 文件综合 RiskLevel | 随机 `List<ReviewComment>` |
| Property 5 | 文件列表排序 | 随机 `List<FileReviewResult>` |
| Property 6 | 风险等级筛选 | 随机 `List<FileReviewResult>` + 随机 `RiskLevel` |
| Property 7 | 文件路径排除 | 随机文件路径 + 随机 glob 模式 |

每个属性测试需标注对应的设计属性：
```kotlin
// Feature: idea-code-review-plugin, Property 1: 风险摘要计数正确性
```

#### 2. 单元测试

| 测试目标 | 测试内容 |
|----------|----------|
| `DiffEngine` | Mock JGit，验证 ChangeSet 构建正确 |
| `ReviewEngine` | Mock LlmService，验证 Review 流程编排 |
| `ReportEngine` | 验证特定输入的 Markdown 输出格式 |
| `LlmProviderAdapter` | 验证各 Provider 的请求构建和响应解析 |
| `ReviewState` 状态转换 | 验证状态机转换正确性 |

#### 3. 集成测试

| 测试目标 | 测试内容 |
|----------|----------|
| Git 操作 | 使用临时 Git 仓库验证 diff 计算 |
| LLM API 调用 | Mock HTTP Server 验证请求格式和响应处理 |
| CredentialStore | 验证 API Key 加密存储和读取 |

#### 4. UI 测试

使用 IntelliJ Platform Test Framework 进行轻量级 UI 验证：
- Tool Window 注册和创建
- Settings Configurable 注册
- 基本 UI 组件渲染
