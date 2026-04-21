# 实现计划：IntelliJ IDEA 代码 Review 自动化插件

## 概述

基于 Kotlin + Gradle + IntelliJ Platform Gradle Plugin 2.x 构建插件项目，按分层架构逐步实现：项目骨架 → 数据模型 → 基础设施层 → 引擎层 → 服务层 → UI 层 → 集成联调。使用 JGit 进行 Git 操作，OkHttp 调用 LLM API，Kotest 进行属性测试。

## 任务

- [x] 1. 搭建项目骨架与核心数据模型
  - [x] 1.1 初始化 Gradle 项目结构，配置 IntelliJ Platform Gradle Plugin 2.x、Kotlin、kotlinx.serialization、JGit、OkHttp、Kotest 依赖
    - 创建 `build.gradle.kts`，配置 `intellijPlatform` 插件块
    - 创建 `settings.gradle.kts`
    - 创建 `src/main/kotlin/` 和 `src/test/kotlin/` 目录结构
    - 创建 `src/main/resources/META-INF/plugin.xml` 插件描述文件，注册插件 ID、名称、版本
    - _需求: 1, 2, 7, 8_

  - [x] 1.2 定义所有核心数据模型
    - 创建 `model/` 包，实现 `ChangeSet`、`FileDiff`、`ChangeType`、`DiffHunk`、`BranchList` 等 Diff 相关数据类
    - 实现 `ReviewResult`、`FileReviewResult`、`ReviewComment`、`CommentType`、`RiskLevel`、`RiskSummary` 等 Review 相关数据类
    - 实现 `ReviewState` 密封类（Idle、ComputingDiff、Analyzing、Completed、Error）
    - 实现 `LlmProviderConfig`、`LlmProviderType`、`ValidationResult` 等 LLM 配置数据类
    - 实现 `ReportMetadata`、`PluginSettings` 数据类
    - 为需要序列化的数据类添加 `@Serializable` 注解
    - _需求: 1.1, 1.2, 1.3, 1.4, 2.1, 5.1, 5.2, 5.3, 6.1, 6.2, 6.3, 8.1, 8.2, 8.3_

  - [ ]* 1.3 编写数据模型属性测试：风险摘要计数正确性
    - **Property 1: 风险摘要计数正确性**
    - 生成随机 `List<ReviewComment>`，验证 `RiskSummary` 的 highCount + mediumCount + lowCount == 总数，且各计数等于对应 RiskLevel 的 comment 数量
    - **验证需求: 1.4**

  - [ ]* 1.4 编写数据模型属性测试：文件综合风险等级计算
    - **Property 4: 文件综合风险等级计算**
    - 生成随机非空 `List<ReviewComment>`，验证文件综合 RiskLevel 等于列表中最高 RiskLevel
    - **验证需求: 5.3**

- [x] 2. 实现基础设施层：Git 操作与文件排除
  - [x] 2.1 实现 DiffEngine 接口及 JGit 实现类
    - 创建 `engine/DiffEngine.kt` 接口
    - 创建 `engine/impl/JGitDiffEngine.kt` 实现类
    - 实现 `computeDiff(targetBranch, baseBranch)` 方法：通过 JGit 打开项目 Git 仓库，解析分支引用，计算 tree diff，构建 `ChangeSet`
    - 实现 `listBranches()` 方法：获取本地和远程分支列表
    - 实现 `getCurrentBranch()` 方法：获取当前 HEAD 分支名
    - 实现文件路径排除逻辑：根据 `PluginSettings.excludePatterns` 过滤 ChangeSet 中的文件
    - _需求: 1.1, 2.1, 2.2, 7.3_

  - [ ]* 2.2 编写属性测试：文件路径排除模式匹配
    - **Property 7: 文件路径排除模式匹配**
    - 生成随机文件路径和 glob 排除模式，验证匹配模式的文件被排除、不匹配的文件被保留
    - **验证需求: 7.3**

  - [ ]* 2.3 编写 DiffEngine 单元测试
    - 使用临时 Git 仓库（JGit `InMemoryRepository` 或临时目录）验证 diff 计算、分支列表、当前分支获取
    - 验证分支不存在时抛出适当异常
    - _需求: 1.1, 1.5, 2.1, 2.2, 2.5_

- [x] 3. 实现基础设施层：LLM Provider 适配
  - [x] 3.1 实现 LlmProviderAdapter 接口及各 Provider 适配器
    - 创建 `llm/LlmProviderAdapter.kt` 接口
    - 实现 `OpenAiAdapter`：构建 OpenAI Chat Completions 请求体、解析响应、Bearer Token 认证
    - 实现 `AnthropicAdapter`：构建 Anthropic Messages API 请求体、解析响应、x-api-key 认证
    - 实现 `QwenAdapter`（通义千问）：基于 OpenAI 兼容格式，使用 dashscope 端点
    - 实现 `DeepSeekAdapter`：基于 OpenAI 兼容格式
    - 实现 `CustomAdapter`：用户自定义 Base URL，OpenAI 兼容格式
    - _需求: 8.2, 8.3_

  - [x] 3.2 实现 LlmService 接口及 OkHttp 实现类
    - 创建 `llm/LlmService.kt` 接口
    - 创建 `llm/impl/OkHttpLlmService.kt` 实现类
    - 实现 `sendReviewRequest(prompt, config)` 方法：根据 `LlmProviderType` 选择适配器，构建 OkHttp 请求，发送并返回响应
    - 实现 `validateApiKey(config)` 方法：发送轻量测试请求验证 API Key 有效性
    - 设置 30 秒超时
    - _需求: 8.5, 8.7_

  - [ ]* 3.3 编写 LlmProviderAdapter 单元测试
    - 验证各 Provider 的请求体构建格式正确
    - 验证各 Provider 的响应解析正确
    - 验证认证 Header 构建正确
    - _需求: 8.2, 8.3_

- [ ] 4. Checkpoint - 确保基础设施层测试通过
  - 确保所有测试通过，如有问题请向用户确认。

- [x] 5. 实现引擎层：Review 分析与报告生成
  - [x] 5.1 实现 ReviewEngine 接口及实现类
    - 创建 `engine/ReviewEngine.kt` 接口
    - 创建 `engine/impl/DefaultReviewEngine.kt` 实现类
    - 实现 `analyzeFile(fileDiff, providerConfig)` 方法：构建 Review 提示词（包含代码差异上下文），调用 LlmService，解析 LLM 响应为 `List<ReviewComment>`
    - 实现 LLM 响应解析逻辑：从 LLM 返回的 JSON/结构化文本中提取 ReviewComment 字段（行号、类型、风险等级、描述、建议）
    - 实现 `analyzeChangeSet(changeSet, providerConfig, onProgress)` 方法：逐文件调用 `analyzeFile`，汇总结果，计算文件综合 RiskLevel 和整体 RiskSummary
    - 实现优雅降级：单个文件分析失败时记录日志并跳过，继续处理其他文件
    - _需求: 1.3, 1.4, 2.4, 5.1, 5.2, 5.3, 6.2, 6.3_

  - [ ]* 5.2 编写属性测试：LLM 响应解析正确性
    - **Property 3: LLM 响应解析正确性**
    - 生成随机符合预定义格式的 LLM 响应文本，验证解析后每条 ReviewComment 包含有效的 CommentType 和 RiskLevel
    - **验证需求: 5.1, 5.2**

  - [x] 5.3 实现 ReportEngine 接口及实现类
    - 创建 `engine/ReportEngine.kt` 接口
    - 创建 `engine/impl/MarkdownReportEngine.kt` 实现类
    - 实现 `generateMarkdownReport(reviewResult, metadata)` 方法：生成包含报告标题、分支信息、Review 时间、风险摘要、按文件分组的 ReviewComment 列表的 Markdown 文本
    - _需求: 4.1, 4.2_

  - [ ]* 5.4 编写属性测试：Markdown 报告完整性
    - **Property 2: Markdown 报告完整性**
    - 生成随机 `ReviewResult` 和 `ReportMetadata`，验证生成的 Markdown 包含所有必要字段
    - **验证需求: 4.1, 4.2**

  - [ ]* 5.5 编写 ReviewEngine 单元测试
    - Mock LlmService，验证 Review 流程编排正确
    - 验证单文件分析失败时优雅降级
    - 验证进度回调正确触发
    - _需求: 1.3, 6.2, 6.3_

- [ ] 6. Checkpoint - 确保引擎层测试通过
  - 确保所有测试通过，如有问题请向用户确认。

- [x] 7. 实现服务层与设置持久化
  - [x] 7.1 实现 PluginSettings 持久化（PersistentStateComponent）
    - 创建 `settings/PluginSettingsState.kt`，实现 `PersistentStateComponent<PluginSettingsState>`
    - 存储基准分支名称（默认 `origin/master`）、排除文件模式列表、LLM Provider 配置列表
    - 在 `plugin.xml` 中注册为 `projectService`
    - _需求: 7.1, 7.2, 7.3, 7.4, 8.1, 8.4_

  - [x] 7.2 实现 API Key 安全存储
    - 创建 `settings/CredentialManager.kt`
    - 使用 IntelliJ `CredentialStore` API（`PasswordSafe`）加密存储和读取各 LLM Provider 的 API Key
    - _需求: 8.6_

  - [x] 7.3 实现 ReviewService 接口及实现类
    - 创建 `service/ReviewService.kt` 接口
    - 创建 `service/impl/DefaultReviewService.kt` 实现类
    - 实现 `executeReview(targetBranch, onStateChange)` 方法：协调 DiffEngine → ReviewEngine 完成完整 Review 流程，通过 `onStateChange` 回调驱动 UI 状态更新
    - 实现 `exportReport(reviewResult, outputPath)` 方法：调用 ReportEngine 生成 Markdown 并写入文件
    - 处理空差异集场景（分支无差异时返回提示状态）
    - 在 `plugin.xml` 中注册为 `projectService`
    - _需求: 1.1, 1.2, 1.3, 1.4, 1.5, 2.2, 2.3, 2.4, 4.1, 4.3, 6.1, 6.2, 6.3, 6.4, 6.5_

  - [ ]* 7.4 编写 ReviewService 单元测试
    - Mock DiffEngine 和 ReviewEngine，验证完整 Review 流程编排
    - 验证状态回调序列正确（Idle → ComputingDiff → Analyzing → Completed）
    - 验证错误场景下状态转换正确
    - _需求: 6.1, 6.2, 6.3, 6.4, 6.5_

- [x] 8. 实现 UI 层：Review Tool Window
  - [x] 8.1 实现 ReviewToolWindowFactory 和 ReviewPanel
    - 创建 `ui/ReviewToolWindowFactory.kt`，实现 `ToolWindowFactory`
    - 创建 `ui/ReviewPanel.kt`，实现主面板布局：
      - 顶部操作栏：「Review 当前分支」按钮、分支选择下拉框、LLM Provider 选择下拉框、「刷新」按钮
      - 中部文件列表区：使用 `JBList` 或 `Tree` 展示变更文件，每个文件标注风险等级颜色标签（红/黄/绿）
      - 底部汇总区：展示 RiskSummary 统计信息
      - 进度条与状态文本区域
    - 在 `plugin.xml` 中注册 `toolWindow` 扩展点
    - _需求: 1.1, 1.2, 1.4, 2.1, 2.3, 5.4, 6.1, 6.2, 6.3, 8.5_

  - [x] 8.2 实现文件列表排序与风险等级筛选
    - 文件列表按综合 RiskLevel 从高到低排序
    - 实现风险等级筛选按钮，点击后仅展示匹配所选 RiskLevel 的文件
    - _需求: 5.4, 5.5_

  - [ ]* 8.3 编写属性测试：文件列表风险排序
    - **Property 5: 文件列表风险排序**
    - 生成随机 `List<FileReviewResult>`，验证排序后每个元素的 fileRiskLevel >= 后续元素的 fileRiskLevel
    - **验证需求: 5.4**

  - [ ]* 8.4 编写属性测试：风险等级筛选正确性
    - **Property 6: 风险等级筛选正确性**
    - 生成随机 `List<FileReviewResult>` 和随机 RiskLevel，验证筛选结果中每个文件的 fileRiskLevel 等于筛选条件，且数量正确
    - **验证需求: 5.5**

  - [x] 8.5 实现 Review 操作事件绑定
    - 绑定「Review 当前分支」按钮点击事件：调用 ReviewService.executeReview，传入当前分支
    - 绑定分支选择下拉框变更事件：调用 ReviewService.executeReview，传入选中分支
    - 绑定「刷新」按钮：重新加载分支列表
    - 绑定 LLM Provider 下拉框：切换当前使用的 Provider
    - 实现进度状态更新：根据 ReviewState 更新进度条和状态文本
    - 处理错误状态：显示错误信息和「重试」按钮
    - 处理无差异场景：显示提示信息
    - 处理未配置 LLM 场景：显示提示并提供跳转设置页面链接
    - _需求: 1.1, 1.5, 2.1, 2.2, 2.5, 6.1, 6.2, 6.3, 6.4, 6.5, 8.5, 8.8_

- [x] 9. 实现 UI 层：Diff 视图与行内 Review 意见
  - [x] 9.1 实现文件 Diff 视图打开逻辑
    - 用户点击文件列表中的文件时，使用 IntelliJ `DiffManager` API 打开 Diff 视图
    - 左侧显示 origin/master 版本内容，右侧显示目标分支版本内容
    - _需求: 3.1_

  - [x] 9.2 实现行内 Review 意见展示
    - 在 Diff 视图的 Gutter 区域添加风险等级图标（使用 `LineMarkerProvider` 或 `GutterIconRenderer`）
    - 点击 Gutter 图标时展开显示 ReviewComment 详细内容（意见类型标签 + 描述文本 + 改进建议）
    - _需求: 3.2, 3.3_

  - [x] 9.3 实现 Diff 视图关闭后返回文件列表
    - 关闭 Diff 视图时保留 Review 结果，返回 ReviewPanel 文件列表视图
    - _需求: 3.4_

- [x] 10. 实现 UI 层：设置页面
  - [x] 10.1 实现 PluginSettingsConfigurable 设置页面
    - 创建 `ui/PluginSettingsConfigurable.kt`，实现 `Configurable` 接口
    - 基准分支配置输入框（默认 `origin/master`）
    - 排除文件模式配置（支持多行输入，每行一个 glob 模式）
    - 在 `plugin.xml` 中注册 `applicationConfigurable` 或 `projectConfigurable` 扩展点
    - _需求: 7.1, 7.2, 7.3, 7.4, 7.5_

  - [x] 10.2 实现 LLM Provider 管理 UI
    - LLM Provider 列表（支持添加、删除、编辑）
    - 每个 Provider 配置表单：Provider 类型下拉选择、API Key 密码输入框、API Base URL 输入框（可选）、模型名称输入框
    - 默认 Provider 选择（单选）
    - 「验证 API Key」按钮：调用 LlmService.validateApiKey，显示验证结果
    - 基准分支不存在时显示校验错误
    - _需求: 8.1, 8.2, 8.3, 8.4, 8.6, 8.7_

- [x] 11. 实现报告导出功能
  - [x] 11.1 实现「导出报告」按钮与文件保存逻辑
    - 在 ReviewPanel 添加「导出报告」按钮
    - 点击后调用 ReviewService.exportReport，弹出文件保存对话框（`FileChooserFactory`），允许用户选择保存路径
    - ChangeSet 为空时禁用按钮并显示提示
    - _需求: 4.1, 4.2, 4.3, 4.4_

- [x] 12. 集成联调与最终验证
  - [x] 12.1 完善 plugin.xml 注册所有扩展点
    - 确保 toolWindow、projectService、configurable 等所有扩展点正确注册
    - 确保插件元信息（ID、名称、版本、描述、兼容 IDE 版本范围）完整
    - _需求: 1, 2, 3, 7, 8_

  - [x] 12.2 端到端流程联调
    - 确保 Review 当前分支完整流程可用：按钮点击 → diff 计算 → LLM 分析 → 结果展示
    - 确保指定分支 Review 流程可用
    - 确保 Diff 视图和行内意见展示正常
    - 确保报告导出功能正常
    - 确保设置页面配置生效
    - _需求: 1, 2, 3, 4, 5, 6, 7, 8_

  - [ ]* 12.3 编写集成测试
    - 使用临时 Git 仓库验证 DiffEngine 端到端 diff 计算
    - 使用 MockWebServer 验证 LLM API 调用请求格式和响应处理
    - 验证 CredentialStore API Key 加密存储和读取
    - _需求: 1.1, 8.2, 8.6_

- [ ] 13. 最终 Checkpoint - 确保所有测试通过
  - 确保所有测试通过，如有问题请向用户确认。

## 备注

- 标记 `*` 的任务为可选任务，可跳过以加速 MVP 开发
- 每个任务引用了对应的需求编号，确保需求可追溯
- Checkpoint 任务用于阶段性验证，确保增量开发质量
- 属性测试验证设计文档中定义的正确性属性
- 单元测试验证具体示例和边界条件
