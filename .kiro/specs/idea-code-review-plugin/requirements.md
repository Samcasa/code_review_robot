# 需求文档

## 简介

本文档定义了一个 IntelliJ IDEA 插件的需求，该插件用于代码 Review 自动化。插件的核心能力是将用户当前工作分支或指定分支与 `origin/master` 进行差异比对，自动分析代码改动，给出 Review 意见、风险评估和改进建议。用户特别关注产品方案和插件 UI 设计的评估。

## 术语表

- **Plugin**: 运行在 IntelliJ IDEA 平台上的代码 Review 自动化插件
- **Review_Panel**: 插件的主 Tool Window 面板，用于展示 Review 结果和操作入口
- **Diff_Engine**: 负责计算当前分支与 `origin/master` 之间代码差异的模块
- **Review_Engine**: 负责分析代码差异并生成 Review 意见和风险评估的模块
- **Review_Report**: 包含 Review 意见、风险等级和改进建议的结构化输出
- **Risk_Level**: 代码改动的风险等级，分为高（High）、中（Medium）、低（Low）三级
- **Change_Set**: 一次 Review 中涉及的所有文件改动集合
- **Review_Comment**: 针对某段代码的具体 Review 意见，包含位置、类型和描述
- **LLM_Provider**: 大语言模型服务提供商（如 OpenAI、Anthropic、通义千问、DeepSeek 等），用户可选择不同 Provider 进行代码 Review
- **API_Key**: 用户配置的大模型服务 API 密钥，用于调用 LLM_Provider 的接口

## 产品方案与 UI 设计

### 产品定位

面向开发团队的 IntelliJ IDEA 插件，在 IDE 内提供一键式代码 Review 能力，减少人工 Review 的遗漏和时间成本。

### UI 布局设计

1. **Tool Window（右侧/底部面板）**
   - 顶部操作栏：包含「Review 当前分支」按钮、「选择分支 Review」下拉框、「刷新」按钮
   - 中部文件列表区：展示 Change_Set 中的文件列表，每个文件标注风险等级颜色标签（红/黄/绿）
   - 底部汇总区：展示整体风险评估摘要和统计信息

2. **Review 详情视图**
   - 点击文件列表中的文件，打开 Diff 编辑器视图
   - Review_Comment 以行内注解（Gutter Icon + Inline Hint）形式展示在 Diff 视图中
   - 每条 Review_Comment 包含：风险等级图标、意见类型标签、具体描述文本

3. **Review 报告导出**
   - 支持将 Review_Report 导出为 Markdown 格式

### 交互流程

1. 用户点击「Review 当前分支」→ Plugin 自动获取当前分支与 origin/master 的 diff → 展示 Review 结果
2. 用户从下拉框选择分支 → Plugin 获取该分支与 origin/master 的 diff → 展示 Review 结果
3. 用户点击文件 → 打开 Diff 视图 → 查看行级 Review 意见

---

## 需求

### 需求 1：当前分支代码 Review

**用户故事：** 作为开发者，我希望一键将当前工作分支与 origin/master 进行比对并获得 Review 意见，以便在提交代码前发现潜在问题和风险。

#### 验收标准

1. WHEN 用户点击「Review 当前分支」按钮, THE Plugin SHALL 获取当前 Git 分支名称并计算该分支与 origin/master 之间的文件差异
2. WHEN Diff_Engine 完成差异计算, THE Review_Panel SHALL 在文件列表区展示所有变更文件，每个文件标注对应的 Risk_Level 颜色标签
3. WHEN Diff_Engine 完成差异计算, THE Review_Engine SHALL 对每个变更文件生成至少一条 Review_Comment，包含具体代码位置、意见类型和描述文本
4. WHEN Review_Engine 完成分析, THE Review_Panel SHALL 在底部汇总区展示整体风险评估摘要，包含高/中/低风险数量统计
5. IF 当前分支与 origin/master 无差异, THEN THE Plugin SHALL 在 Review_Panel 中显示「当前分支与 origin/master 无差异」提示信息

### 需求 2：指定分支代码 Review

**用户故事：** 作为开发者或 Tech Lead，我希望选择任意现有分支与 origin/master 进行比对并获得 Review 意见，以便审查团队成员的代码改动。

#### 验收标准

1. WHEN 用户点击分支选择下拉框, THE Plugin SHALL 列出当前仓库的所有本地分支和远程分支供用户选择
2. WHEN 用户从下拉框选择一个分支, THE Diff_Engine SHALL 计算该分支与 origin/master 之间的文件差异
3. WHEN Diff_Engine 完成差异计算, THE Review_Panel SHALL 在文件列表区展示所有变更文件，每个文件标注对应的 Risk_Level 颜色标签
4. WHEN Diff_Engine 完成差异计算, THE Review_Engine SHALL 对每个变更文件生成至少一条 Review_Comment
5. IF 用户选择的分支不存在或已被删除, THEN THE Plugin SHALL 显示「所选分支不存在，请刷新分支列表」错误提示

### 需求 3：文件级 Diff 视图与行内 Review 意见

**用户故事：** 作为开发者，我希望在 Diff 视图中查看每个文件的具体改动和行级 Review 意见，以便精确定位需要修改的代码。

#### 验收标准

1. WHEN 用户在文件列表中点击某个文件, THE Plugin SHALL 在编辑器区域打开该文件的 Diff 视图，左侧显示 origin/master 版本，右侧显示目标分支版本
2. WHILE Diff 视图处于打开状态, THE Plugin SHALL 在对应代码行的 Gutter 区域显示 Review_Comment 的风险等级图标
3. WHEN 用户点击 Gutter 区域的风险等级图标, THE Plugin SHALL 展开显示该行的 Review_Comment 详细内容，包含意见类型标签和描述文本
4. WHEN 用户关闭 Diff 视图, THE Plugin SHALL 返回 Review_Panel 的文件列表视图，保留之前的 Review 结果

### 需求 4：Review 报告生成与导出

**用户故事：** 作为 Tech Lead，我希望将 Review 结果导出为 Markdown 报告，以便在团队中分享和存档。

#### 验收标准

1. WHEN 用户点击「导出报告」按钮, THE Plugin SHALL 生成包含所有 Review_Comment 的 Markdown 格式 Review_Report
2. THE Review_Report SHALL 包含以下结构：报告标题、分支信息、Review 时间、整体风险摘要、按文件分组的 Review_Comment 列表
3. WHEN Review_Report 生成完成, THE Plugin SHALL 弹出文件保存对话框，允许用户选择保存路径
4. IF Change_Set 为空, THEN THE Plugin SHALL 禁用「导出报告」按钮并显示「无可导出的 Review 结果」提示

### 需求 5：Review 意见分类与风险评估

**用户故事：** 作为开发者，我希望 Review 意见按类型分类并附带风险等级，以便快速识别需要优先处理的问题。

#### 验收标准

1. THE Review_Engine SHALL 将每条 Review_Comment 归类为以下类型之一：安全风险、性能问题、代码规范、逻辑错误、可维护性
2. THE Review_Engine SHALL 为每条 Review_Comment 分配一个 Risk_Level（高、中、低）
3. THE Review_Engine SHALL 为每个变更文件计算一个综合 Risk_Level，取该文件所有 Review_Comment 中的最高 Risk_Level
4. WHEN Review_Panel 展示文件列表时, THE Plugin SHALL 按文件的综合 Risk_Level 从高到低排序显示
5. WHEN 用户点击风险等级筛选按钮, THE Review_Panel SHALL 仅展示匹配所选 Risk_Level 的文件

### 需求 6：Review 进度与状态反馈

**用户故事：** 作为开发者，我希望在 Review 过程中看到实时进度反馈，以便了解当前 Review 状态。

#### 验收标准

1. WHEN Diff_Engine 开始计算差异, THE Review_Panel SHALL 显示进度条并标注「正在计算差异...」状态文本
2. WHEN Review_Engine 开始分析代码, THE Review_Panel SHALL 更新进度条并标注「正在分析代码 (X/Y 文件)...」状态文本，其中 X 为已完成文件数，Y 为总文件数
3. WHEN Review_Engine 完成所有文件分析, THE Review_Panel SHALL 隐藏进度条并显示「Review 完成」状态文本
4. IF Review 过程中发生 Git 操作错误, THEN THE Plugin SHALL 停止 Review 流程并在 Review_Panel 中显示具体错误信息
5. IF Review 过程中发生网络超时或 Review_Engine 内部错误, THEN THE Plugin SHALL 显示「Review 分析失败，请重试」错误提示并提供「重试」按钮

### 需求 7：插件设置与配置

**用户故事：** 作为开发者，我希望能够配置插件的基础参数，以便适配不同项目的 Review 需求。

#### 验收标准

1. THE Plugin SHALL 在 IntelliJ IDEA 的 Settings/Preferences 中提供配置页面
2. THE Plugin SHALL 允许用户配置基准比对分支名称，默认值为 origin/master
3. THE Plugin SHALL 允许用户配置需要排除的文件路径模式（如 `*.min.js`、`build/` 等）
4. WHEN 用户修改配置并点击「Apply」, THE Plugin SHALL 立即应用新配置，下次 Review 使用更新后的配置
5. IF 用户配置的基准分支不存在, THEN THE Plugin SHALL 在配置页面显示「指定的基准分支不存在」校验错误

### 需求 8：大模型配置与选择

**用户故事：** 作为开发者，我希望能够配置和选择不同的大语言模型来执行代码 Review，以便根据团队偏好和成本选择最合适的 LLM 服务。

#### 验收标准

1. THE Plugin SHALL 在配置页面提供「大模型设置」区域，允许用户添加一个或多个 LLM_Provider 配置
2. THE Plugin SHALL 为每个 LLM_Provider 配置提供以下字段：Provider 名称（下拉选择）、API_Key（密码输入框）、API Base URL（可选，用于自定义端点）、模型名称（如 gpt-4、claude-3、qwen-max 等）
3. THE Plugin SHALL 支持以下 LLM_Provider：OpenAI、Anthropic、通义千问（Qwen）、DeepSeek，并允许通过自定义 Base URL 接入兼容 OpenAI 接口的其他服务
4. THE Plugin SHALL 允许用户设置一个默认 LLM_Provider，Review_Engine 默认使用该 Provider 进行代码分析
5. WHEN 用户在 Review_Panel 的操作栏中切换 LLM_Provider 下拉框, THE Plugin SHALL 使用所选 Provider 执行后续的 Review 分析
6. THE Plugin SHALL 以安全方式存储 API_Key，使用 IntelliJ IDEA 的 CredentialStore API 进行加密存储，不以明文形式写入配置文件
7. WHEN 用户保存 LLM_Provider 配置时, THE Plugin SHALL 验证 API_Key 的有效性（发送测试请求），IF 验证失败, THEN 显示「API Key 验证失败，请检查配置」错误提示
8. IF 未配置任何 LLM_Provider, THEN THE Plugin SHALL 在用户触发 Review 时显示「请先在设置中配置大模型 API Key」提示，并提供跳转到配置页面的快捷链接
