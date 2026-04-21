package com.samcasa.codereview.ui

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.diagnostic.Logger
import com.intellij.openapi.fileChooser.FileChooserFactory
import com.intellij.openapi.fileChooser.FileSaverDescriptor
import com.intellij.openapi.options.ShowSettingsUtil
import com.intellij.openapi.project.Project
import com.intellij.ui.JBColor
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBList
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextArea
import com.samcasa.codereview.engine.impl.JGitDiffEngine
import com.samcasa.codereview.model.*
import com.samcasa.codereview.settings.PluginSettingsState
import kotlinx.coroutines.*
import java.awt.*
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import javax.swing.*
import javax.swing.event.ListSelectionListener

class ReviewPanel(private val project: Project) : JPanel(BorderLayout()) {
    companion object {
        private val logger = Logger.getInstance(ReviewPanel::class.java)
        private val COLOR_HIGH = JBColor(Color(220, 50, 50), Color(220, 80, 80))
        private val COLOR_MEDIUM = JBColor(Color(200, 150, 0), Color(220, 180, 50))
        private val COLOR_LOW = JBColor(Color(50, 160, 50), Color(80, 180, 80))
        fun sortByRisk(files: List<FileReviewResult>) = files.sortedWith(compareBy { it.fileRiskLevel.ordinal })
        fun filterByRisk(files: List<FileReviewResult>, level: RiskLevel?) = if (level == null) files else files.filter { it.fileRiskLevel == level }
    }

    // ---- 顶部控件 ----
    private val repoComboBox = JComboBox<String>()
    private val baseBranchComboBox = JComboBox<String>()
    private val reviewButton = JButton("▶ Review")
    private val branchComboBox = JComboBox<String>()
    private val providerComboBox = JComboBox<String>()
    private val refreshButton = JButton("刷新")
    private val settingsButton = JButton("⚙ 设置")
    private val exportButton = JButton("导出报告").apply { isEnabled = false }

    // ---- 左侧文件列表 ----
    private val fileListModel = DefaultListModel<FileReviewResult>()
    private val fileList = JBList(fileListModel)
    private val filterAllBtn = JButton("全部"); private val filterHighBtn = JButton("高风险")
    private val filterMedBtn = JButton("中风险"); private val filterLowBtn = JButton("低风险")

    // ---- 右侧意见详情 ----
    private val commentListModel = DefaultListModel<ReviewComment>()
    private val commentList = JBList(commentListModel)
    private val detailArea = JBTextArea().apply { isEditable = false; lineWrap = true; wrapStyleWord = true; font = Font("Monospaced", Font.PLAIN, 12) }
    private val diffButton = JButton("查看 Diff").apply { isEnabled = false }

    // ---- 底部 ----
    private val summaryLabel = JBLabel("等待 Review...")
    private val progressBar = JProgressBar().apply { isVisible = false; isStringPainted = true }
    private val statusLabel = JBLabel(" ")
    private val logArea = JBTextArea().apply { isEditable = false; font = Font("Monospaced", Font.PLAIN, 11); rows = 6 }
    private val dateFormat = SimpleDateFormat("HH:mm:ss")

    // ---- 状态 ----
    private var allFileResults: List<FileReviewResult> = emptyList()
    private var currentFilter: RiskLevel? = null
    private var currentReviewResult: ReviewResult? = null
    private var currentTargetBranch: String? = null
    private var suppressBranchAction = false; private var suppressRepoAction = false; private var suppressBaseBranchAction = false
    private var gitRepoPaths: List<File> = emptyList()
    private val coroutineScope: Any? = null // placeholder

    init { buildUI(); bindEvents(); scanGitRepos(); loadProviders() }

    private fun log(msg: String) {
        val line = "[${dateFormat.format(Date())}] $msg\n"
        SwingUtilities.invokeLater { logArea.append(line); logArea.caretPosition = logArea.document.length }
    }

    private fun buildUI() {
        // == 顶部 ==
        val row1 = JPanel(FlowLayout(FlowLayout.LEFT, 4, 2))
        row1.add(JBLabel("仓库:")); repoComboBox.preferredSize = Dimension(220, 24); row1.add(repoComboBox)
        row1.add(JBLabel("基准:")); baseBranchComboBox.preferredSize = Dimension(160, 24); row1.add(baseBranchComboBox)
        row1.add(JBLabel("目标:")); branchComboBox.preferredSize = Dimension(200, 24); row1.add(branchComboBox)

        val row2 = JPanel(FlowLayout(FlowLayout.LEFT, 4, 2))
        row2.add(reviewButton); row2.add(JBLabel("LLM:")); providerComboBox.preferredSize = Dimension(160, 24)
        row2.add(providerComboBox); row2.add(refreshButton); row2.add(exportButton); row2.add(settingsButton)

        val filterBar = JPanel(FlowLayout(FlowLayout.LEFT, 2, 0))
        filterBar.add(JBLabel("筛选:")); filterBar.add(filterAllBtn); filterBar.add(filterHighBtn); filterBar.add(filterMedBtn); filterBar.add(filterLowBtn)

        val header = JPanel(); header.layout = BoxLayout(header, BoxLayout.Y_AXIS)
        row1.alignmentX = LEFT_ALIGNMENT; row2.alignmentX = LEFT_ALIGNMENT; filterBar.alignmentX = LEFT_ALIGNMENT
        header.add(row1); header.add(row2); header.add(filterBar)

        // == 左侧：文件列表 ==
        fileList.cellRenderer = FileReviewCellRenderer(); fileList.selectionMode = ListSelectionModel.SINGLE_SELECTION
        val filePanel = JPanel(BorderLayout())
        filePanel.add(JBLabel(" 变更文件列表 (单击查看意见, 双击查看Diff)"), BorderLayout.NORTH)
        filePanel.add(JBScrollPane(fileList), BorderLayout.CENTER)
        filePanel.preferredSize = Dimension(350, 0)

        // == 右侧：意见详情 ==
        commentList.cellRenderer = CommentCellRenderer(); commentList.selectionMode = ListSelectionModel.SINGLE_SELECTION
        val commentPanel = JPanel(BorderLayout())
        commentPanel.add(JBLabel(" Review 意见"), BorderLayout.NORTH)
        commentPanel.add(JBScrollPane(commentList), BorderLayout.CENTER)

        val detailPanel = JPanel(BorderLayout())
        val detailHeader = JPanel(FlowLayout(FlowLayout.LEFT, 4, 2))
        detailHeader.add(JBLabel(" 意见详情")); detailHeader.add(diffButton)
        detailPanel.add(detailHeader, BorderLayout.NORTH)
        detailPanel.add(JBScrollPane(detailArea), BorderLayout.CENTER)

        val rightSplit = JSplitPane(JSplitPane.VERTICAL_SPLIT, commentPanel, detailPanel)
        rightSplit.resizeWeight = 0.5; rightSplit.dividerSize = 4

        val mainSplit = JSplitPane(JSplitPane.HORIZONTAL_SPLIT, filePanel, rightSplit)
        mainSplit.resizeWeight = 0.35; mainSplit.dividerSize = 4

        // == 底部 ==
        val logPanel = JPanel(BorderLayout())
        logPanel.add(JBLabel(" 日志"), BorderLayout.NORTH)
        logPanel.add(JBScrollPane(logArea), BorderLayout.CENTER)
        val clearBtn = JButton("清除"); clearBtn.addActionListener { logArea.text = "" }
        logPanel.add(clearBtn, BorderLayout.EAST)

        val contentSplit = JSplitPane(JSplitPane.VERTICAL_SPLIT, mainSplit, logPanel)
        contentSplit.resizeWeight = 0.75; contentSplit.dividerSize = 4

        val bottom = JPanel(); bottom.layout = BoxLayout(bottom, BoxLayout.Y_AXIS)
        summaryLabel.alignmentX = LEFT_ALIGNMENT; progressBar.alignmentX = LEFT_ALIGNMENT; statusLabel.alignmentX = LEFT_ALIGNMENT
        bottom.add(summaryLabel); bottom.add(progressBar); bottom.add(statusLabel)
        bottom.border = BorderFactory.createEmptyBorder(2, 6, 4, 6)

        add(header, BorderLayout.NORTH); add(contentSplit, BorderLayout.CENTER); add(bottom, BorderLayout.SOUTH)
    }

    private fun bindEvents() {
        repoComboBox.addActionListener { if (!suppressRepoAction) loadBranches() }
        baseBranchComboBox.addActionListener {
            if (!suppressBaseBranchAction) { PluginSettingsState.getInstance(project).baseBranch = baseBranchComboBox.selectedItem as? String ?: return@addActionListener }
        }
        reviewButton.addActionListener { startReviewCurrentBranch() }
        refreshButton.addActionListener { scanGitRepos() }
        settingsButton.addActionListener { ShowSettingsUtil.getInstance().showSettingsDialog(project, "Code Review Robot"); loadProviders() }
        providerComboBox.addActionListener { switchProvider(providerComboBox.selectedItem as? String ?: return@addActionListener) }
        filterAllBtn.addActionListener { applyFilter(null) }; filterHighBtn.addActionListener { applyFilter(RiskLevel.HIGH) }
        filterMedBtn.addActionListener { applyFilter(RiskLevel.MEDIUM) }; filterLowBtn.addActionListener { applyFilter(RiskLevel.LOW) }
        exportButton.addActionListener { exportReport() }

        // 单击文件 -> 显示该文件的意见列表
        fileList.addListSelectionListener(ListSelectionListener {
            if (it.valueIsAdjusting) return@ListSelectionListener
            val sel = fileList.selectedValue ?: return@ListSelectionListener
            showFileComments(sel)
        })
        // 双击文件 -> 打开 Diff
        fileList.addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) {
                if (e.clickCount == 2) openDiffForSelected()
            }
        })
        // 单击意见 -> 显示详情
        commentList.addListSelectionListener(ListSelectionListener {
            if (it.valueIsAdjusting) return@ListSelectionListener
            val c = commentList.selectedValue ?: return@ListSelectionListener
            showCommentDetail(c)
        })
        diffButton.addActionListener { openDiffForSelected() }
    }

    // ======================== 意见展示 ========================
    private fun showFileComments(fileResult: FileReviewResult) {
        commentListModel.clear()
        fileResult.comments.forEach { commentListModel.addElement(it) }
        detailArea.text = "选择左侧意见查看详情\n\n文件: ${fileResult.filePath}\n风险等级: ${fileResult.fileRiskLevel}\n意见数: ${fileResult.comments.size}"
        diffButton.isEnabled = true
    }

    private fun showCommentDetail(c: ReviewComment) {
        val riskIcon = when (c.riskLevel) { RiskLevel.HIGH -> "🔴"; RiskLevel.MEDIUM -> "🟡"; RiskLevel.LOW -> "🟢" }
        val typeLabel = when (c.type) {
            CommentType.SECURITY_RISK -> "安全风险"; CommentType.PERFORMANCE_ISSUE -> "性能问题"
            CommentType.CODE_STYLE -> "代码规范"; CommentType.LOGIC_ERROR -> "逻辑错误"; CommentType.MAINTAINABILITY -> "可维护性"
        }
        detailArea.text = buildString {
            appendLine("$riskIcon 风险等级: ${c.riskLevel}")
            appendLine("📋 类型: $typeLabel")
            appendLine("📍 位置: ${c.filePath} 第 ${c.lineNumber} 行${if (c.endLineNumber != null) " - ${c.endLineNumber} 行" else ""}")
            appendLine()
            appendLine("━━━ 问题描述 ━━━")
            appendLine(c.description)
            if (!c.suggestion.isNullOrBlank()) {
                appendLine()
                appendLine("━━━ 优化建议 ━━━")
                appendLine(c.suggestion)
            }
        }
        detailArea.caretPosition = 0
    }

    private fun openDiffForSelected() {
        val sel = fileList.selectedValue ?: return
        val branch = currentTargetBranch ?: return
        log("打开 Diff: ${sel.filePath}")
        DiffViewHelper.openDiffView(project, sel, branch)
    }

    // ======================== Git 仓库 ========================
    private fun scanGitRepos() {
        val basePath = project.basePath ?: return; val root = File(basePath)
        val repos = mutableListOf<File>()
        if (File(root, ".git").exists()) repos.add(root)
        root.listFiles()?.filter { it.isDirectory && File(it, ".git").exists() }?.let { repos.addAll(it) }
        root.listFiles()?.filter { it.isDirectory }?.forEach { sub -> sub.listFiles()?.filter { it.isDirectory && File(it, ".git").exists() }?.let { repos.addAll(it) } }
        gitRepoPaths = repos.sortedBy { it.absolutePath }
        log("扫描到 ${gitRepoPaths.size} 个 Git 仓库")
        suppressRepoAction = true
        try {
            val prev = repoComboBox.selectedItem as? String; repoComboBox.removeAllItems()
            if (gitRepoPaths.isEmpty()) repoComboBox.addItem("(未找到)")
            else { gitRepoPaths.forEach { repoComboBox.addItem(it.relativeTo(root).path.ifEmpty { "." }) }; if (prev != null) (0 until repoComboBox.itemCount).firstOrNull { repoComboBox.getItemAt(it) == prev }?.let { repoComboBox.selectedIndex = it } }
        } finally { suppressRepoAction = false }
        loadBranches()
    }
    private fun getSelectedRepoDir(): File? { val i = repoComboBox.selectedIndex; return if (i in gitRepoPaths.indices) gitRepoPaths[i] else null }

    // ======================== Review ========================
    private fun startReviewCurrentBranch() {
        val branch = branchComboBox.selectedItem as? String
        if (branch.isNullOrBlank()) { log("请先选择目标分支"); return }
        startReview(branch)
    }

    fun startReview(branch: String) {
        val settings = PluginSettingsState.getInstance(project)
        if (settings.getDefaultProvider() == null) { showLlmNotConfigured(); return }
        val baseBranch = baseBranchComboBox.selectedItem as? String ?: settings.baseBranch
        val provider = settings.getDefaultProvider()!!
        log("Review: $branch vs $baseBranch | ${provider.providerType}-${provider.modelName}")
        currentTargetBranch = branch; settings.baseBranch = baseBranch; setUIEnabled(false)

        Thread {
            try {
                val repoDir = getSelectedRepoDir()
                if (repoDir == null) { log("ERROR: 未选择仓库"); updateOnEdt { setUIEnabled(true) }; return@Thread }
                val engine = JGitDiffEngine(repoDir, settings.excludePatterns)
                updateOnEdt { updateProgress(ReviewState.ComputingDiff) }
                val changeSet = engine.computeDiff(branch, baseBranch)
                log("差异: ${changeSet.files.size} 个文件")
                if (changeSet.files.isEmpty()) {
                    val r = ReviewResult(changeSet, emptyList(), RiskLevel.LOW, RiskSummary(0,0,0,0,0), System.currentTimeMillis())
                    updateOnEdt { displayResults(r); setUIEnabled(true) }; return@Thread
                }
                val apiKey = com.samcasa.codereview.settings.CredentialManager.getApiKey(provider.id)
                if (apiKey.isNullOrBlank()) { log("ERROR: 未找到 API Key"); updateOnEdt { updateProgress(ReviewState.Error("未找到 API Key", true)); setUIEnabled(true) }; return@Thread }
                val reviewEngine = com.samcasa.codereview.engine.impl.DefaultReviewEngine(com.samcasa.codereview.llm.impl.OkHttpLlmService())
                val fileResults = mutableListOf<FileReviewResult>()
                changeSet.files.forEachIndexed { i, diff ->
                    try {
                        log("分析 ${i+1}/${changeSet.files.size}: ${diff.filePath}")
                        val r = reviewEngine.analyzeFile(diff, provider, apiKey)
                        fileResults.add(r); log("  ${r.comments.size} 条意见 [${r.fileRiskLevel}]")
                    } catch (e: Exception) { log("  ERROR: ${e.message}") }
                    updateOnEdt { updateProgress(ReviewState.Analyzing(i+1, changeSet.files.size)) }
                }
                val comments = fileResults.flatMap { it.comments }
                val summary = RiskSummary(comments.count { it.riskLevel == RiskLevel.HIGH }, comments.count { it.riskLevel == RiskLevel.MEDIUM }, comments.count { it.riskLevel == RiskLevel.LOW }, fileResults.size, comments.size)
                val result = ReviewResult(changeSet, fileResults, if (comments.isEmpty()) RiskLevel.LOW else comments.maxOf { it.riskLevel }, summary, System.currentTimeMillis())
                log("完成! ${result.summary.totalComments} 条意见")
                updateOnEdt { displayResults(result); updateProgress(ReviewState.Completed(result)); setUIEnabled(true) }
            } catch (e: Exception) { log("ERROR: ${e.message}"); updateOnEdt { updateProgress(ReviewState.Error(e.message ?: "错误", true)); setUIEnabled(true) } }
        }.start()
    }

    fun updateProgress(state: ReviewState) { when (state) {
        is ReviewState.Idle -> { progressBar.isVisible = false; statusLabel.text = " " }
        is ReviewState.ComputingDiff -> { progressBar.isVisible = true; progressBar.isIndeterminate = true; statusLabel.text = "正在计算差异..." }
        is ReviewState.Analyzing -> { progressBar.isVisible = true; progressBar.isIndeterminate = false; progressBar.maximum = state.total; progressBar.value = state.completed; statusLabel.text = "分析 ${state.completed}/${state.total}" }
        is ReviewState.Completed -> { progressBar.isVisible = false; statusLabel.text = "Review 完成" }
        is ReviewState.Error -> { progressBar.isVisible = false; statusLabel.text = "❌ ${state.message}" }
    }}

    fun displayResults(result: ReviewResult) {
        currentReviewResult = result; allFileResults = sortByRisk(result.fileResults); currentFilter = null; refreshFileList()
        val s = result.summary
        summaryLabel.text = if (result.fileResults.isEmpty()) "无差异" else "📊 ${s.totalFiles}文件 ${s.totalComments}意见 | 🔴${s.highCount} 🟡${s.mediumCount} 🟢${s.lowCount}"
        exportButton.isEnabled = result.fileResults.isNotEmpty()
        commentListModel.clear(); detailArea.text = ""
    }

    private fun applyFilter(level: RiskLevel?) { currentFilter = level; refreshFileList() }
    private fun refreshFileList() { fileListModel.clear(); filterByRisk(allFileResults, currentFilter).forEach { fileListModel.addElement(it) } }

    private fun exportReport() {
        val result = currentReviewResult ?: return; if (result.fileResults.isEmpty()) return
        val dialog = FileChooserFactory.getInstance().createSaveFileDialog(FileSaverDescriptor("导出报告", "保存", "md"), project)
        val baseDir = project.basePath?.let { com.intellij.openapi.vfs.LocalFileSystem.getInstance().findFileByPath(it) }
        val w = dialog.save(baseDir, "review-report.md") ?: return
        try { com.samcasa.codereview.service.impl.DefaultReviewService.getInstance(project).exportReport(result, w.file.absolutePath); log("导出: ${w.file.name}") }
        catch (e: Exception) { log("导出失败: ${e.message}") }
    }

    private fun loadBranches() { Thread {
        try {
            val engine = createDiffEngine() ?: return@Thread; val bl = engine.listBranches(); val all = bl.localBranches + bl.remoteBranches
            log("分支: ${all.size} 个")
            updateOnEdt { suppressBranchAction = true; suppressBaseBranchAction = true
                try {
                    val prev = branchComboBox.selectedItem as? String; branchComboBox.removeAllItems(); baseBranchComboBox.removeAllItems()
                    all.forEach { branchComboBox.addItem(it); baseBranchComboBox.addItem(it) }
                    if (prev != null && all.contains(prev)) branchComboBox.selectedItem = prev else engine.getCurrentBranch()?.let { if (all.contains(it)) branchComboBox.selectedItem = it }
                    val settings = PluginSettingsState.getInstance(project)
                    listOf(settings.baseBranch, "origin/master", "origin/main", "master", "main").firstOrNull { all.contains(it) }?.let { baseBranchComboBox.selectedItem = it; settings.baseBranch = it }
                } finally { suppressBranchAction = false; suppressBaseBranchAction = false }
            }
        } catch (e: Exception) { log("加载分支失败: ${e.message}") }
    }.start() }

    private fun loadProviders() {
        val p = PluginSettingsState.getInstance(project).llmProviders; providerComboBox.removeAllItems()
        if (p.isEmpty()) providerComboBox.addItem("(未配置)") else { p.forEach { providerComboBox.addItem("${it.providerType.name}-${it.modelName}") }; PluginSettingsState.getInstance(project).getDefaultProvider()?.let { providerComboBox.selectedItem = "${it.providerType.name}-${it.modelName}" } }
    }
    private fun switchProvider(name: String) { val s = PluginSettingsState.getInstance(project); val p = s.llmProviders; val m = p.firstOrNull { "${it.providerType.name}-${it.modelName}" == name } ?: return; s.llmProviders = p.map { it.copy(isDefault = it.id == m.id) } }
    private fun showLlmNotConfigured() { log("未配置 LLM"); if (JOptionPane.showConfirmDialog(this, "未配置 LLM，前往设置？", "提示", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION) { ShowSettingsUtil.getInstance().showSettingsDialog(project, "Code Review Robot"); loadProviders() } }
    private fun createDiffEngine(): JGitDiffEngine? { val d = getSelectedRepoDir() ?: run { log("未选择仓库"); return null }; return JGitDiffEngine(d, PluginSettingsState.getInstance(project).excludePatterns) }
    private fun setUIEnabled(e: Boolean) { reviewButton.isEnabled = e; branchComboBox.isEnabled = e; providerComboBox.isEnabled = e; refreshButton.isEnabled = e; repoComboBox.isEnabled = e; baseBranchComboBox.isEnabled = e }
    private fun updateOnEdt(action: () -> Unit) { ApplicationManager.getApplication().invokeLater(action) }
    fun dispose() { /* no-op */ }

    // ======================== 渲染器 ========================
    private class FileReviewCellRenderer : ListCellRenderer<FileReviewResult> {
        override fun getListCellRendererComponent(list: JList<out FileReviewResult>, value: FileReviewResult, index: Int, sel: Boolean, focus: Boolean): Component {
            val p = JPanel(BorderLayout(6, 0)); p.border = BorderFactory.createEmptyBorder(3, 4, 3, 4)
            val risk = JBLabel(when(value.fileRiskLevel) { RiskLevel.HIGH -> "🔴"; RiskLevel.MEDIUM -> "🟡"; RiskLevel.LOW -> "🟢" })
            val path = JBLabel(value.filePath); val cnt = JBLabel("${value.comments.size}").apply { foreground = JBColor.GRAY }
            p.add(risk, BorderLayout.WEST); p.add(path, BorderLayout.CENTER); p.add(cnt, BorderLayout.EAST)
            if (sel) { p.background = list.selectionBackground; path.foreground = list.selectionForeground } else { p.background = list.background; path.foreground = list.foreground }
            return p
        }
    }

    private class CommentCellRenderer : ListCellRenderer<ReviewComment> {
        override fun getListCellRendererComponent(list: JList<out ReviewComment>, value: ReviewComment, index: Int, sel: Boolean, focus: Boolean): Component {
            val p = JPanel(BorderLayout(6, 0)); p.border = BorderFactory.createEmptyBorder(3, 4, 3, 4)
            val icon = when(value.riskLevel) { RiskLevel.HIGH -> "🔴"; RiskLevel.MEDIUM -> "🟡"; RiskLevel.LOW -> "🟢" }
            val typeStr = when(value.type) { CommentType.SECURITY_RISK -> "安全"; CommentType.PERFORMANCE_ISSUE -> "性能"; CommentType.CODE_STYLE -> "规范"; CommentType.LOGIC_ERROR -> "逻辑"; CommentType.MAINTAINABILITY -> "维护" }
            val left = JBLabel("$icon [$typeStr] L${value.lineNumber}")
            val desc = JBLabel(value.description.take(50) + if (value.description.length > 50) "..." else "")
            p.add(left, BorderLayout.WEST); p.add(desc, BorderLayout.CENTER)
            if (sel) { p.background = list.selectionBackground; desc.foreground = list.selectionForeground } else { p.background = list.background; desc.foreground = list.foreground }
            return p
        }
    }
}
