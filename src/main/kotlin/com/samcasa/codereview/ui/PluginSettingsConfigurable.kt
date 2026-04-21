package com.samcasa.codereview.ui

import com.intellij.openapi.options.Configurable
import com.intellij.openapi.project.Project
import com.intellij.ui.JBColor
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextArea
import com.intellij.ui.components.JBTextField
import com.samcasa.codereview.llm.impl.OkHttpLlmService
import com.samcasa.codereview.model.LlmProviderConfig
import com.samcasa.codereview.model.LlmProviderType
import com.samcasa.codereview.settings.CredentialManager
import com.samcasa.codereview.settings.PluginSettingsState
import kotlinx.coroutines.*
import java.awt.*
import java.util.UUID
import javax.swing.*

/**
 * 插件设置页面，实现 Configurable 接口。
 * 提供基准分支配置、排除文件模式配置、LLM Provider 管理。
 */
class PluginSettingsConfigurable(private val project: Project) : Configurable {

    private var mainPanel: JPanel? = null

    // 基准分支
    private val baseBranchField = JBTextField()
    // 排除模式（多行）
    private val excludePatternsArea = JBTextArea(5, 40)

    // LLM Provider 管理
    private val providerListModel = DefaultListModel<ProviderEntry>()
    private val providerList = JList(providerListModel)
    private val addProviderButton = JButton("添加")
    private val removeProviderButton = JButton("删除")

    // Provider 编辑表单
    private val providerTypeCombo = JComboBox(LlmProviderType.entries.toTypedArray())
    private val apiKeyField = JPasswordField(30)
    private val baseUrlField = JBTextField()
    private val modelNameField = JBTextField()
    private val isDefaultCheckBox = JCheckBox("设为默认 Provider")
    private val validateButton = JButton("验证 API Key")
    private val validationStatusLabel = JBLabel(" ")

    // no coroutine scope needed

    // 内部数据结构，跟踪 provider 编辑状态
    private data class ProviderEntry(
        var id: String,
        var providerType: LlmProviderType,
        var apiKey: String,
        var baseUrl: String,
        var modelName: String,
        var isDefault: Boolean
    ) {
        override fun toString(): String = "${providerType.name} - $modelName"
    }

    override fun getDisplayName(): String = "Code Review Robot"

    override fun createComponent(): JComponent {
        mainPanel = JPanel(BorderLayout(0, 12))
        mainPanel!!.border = BorderFactory.createEmptyBorder(10, 10, 10, 10)

        val contentPanel = JPanel()
        contentPanel.layout = BoxLayout(contentPanel, BoxLayout.Y_AXIS)

        contentPanel.add(createBasicSettingsPanel())
        contentPanel.add(Box.createVerticalStrut(12))
        contentPanel.add(createLlmProviderPanel())

        mainPanel!!.add(JBScrollPane(contentPanel), BorderLayout.CENTER)

        loadSettings()
        bindProviderEvents()

        return mainPanel!!
    }

    private fun createBasicSettingsPanel(): JPanel {
        val panel = JPanel(GridBagLayout())
        panel.border = BorderFactory.createTitledBorder("基本设置")
        panel.alignmentX = Component.LEFT_ALIGNMENT
        val gbc = GridBagConstraints().apply {
            insets = Insets(4, 4, 4, 4)
            anchor = GridBagConstraints.WEST
            fill = GridBagConstraints.HORIZONTAL
        }

        // 基准分支
        gbc.gridx = 0; gbc.gridy = 0; gbc.weightx = 0.0
        panel.add(JBLabel("基准分支:"), gbc)
        gbc.gridx = 1; gbc.weightx = 1.0
        panel.add(baseBranchField, gbc)

        // 排除文件模式
        gbc.gridx = 0; gbc.gridy = 1; gbc.weightx = 0.0
        gbc.anchor = GridBagConstraints.NORTHWEST
        panel.add(JBLabel("排除文件模式:"), gbc)
        gbc.gridx = 1; gbc.weightx = 1.0; gbc.weighty = 1.0
        gbc.fill = GridBagConstraints.BOTH
        excludePatternsArea.lineWrap = true
        excludePatternsArea.toolTipText = "每行一个 glob 模式，如 *.min.js、build/ 等"
        panel.add(JBScrollPane(excludePatternsArea), gbc)

        return panel
    }

    private fun createLlmProviderPanel(): JPanel {
        val panel = JPanel(BorderLayout(8, 8))
        panel.border = BorderFactory.createTitledBorder("大模型设置")
        panel.alignmentX = Component.LEFT_ALIGNMENT

        // 左侧：Provider 列表 + 添加/删除按钮
        val listPanel = JPanel(BorderLayout(0, 4))
        providerList.selectionMode = ListSelectionModel.SINGLE_SELECTION
        listPanel.add(JBScrollPane(providerList), BorderLayout.CENTER)
        val listButtons = JPanel(FlowLayout(FlowLayout.LEFT, 4, 0))
        listButtons.add(addProviderButton)
        listButtons.add(removeProviderButton)
        listPanel.add(listButtons, BorderLayout.SOUTH)
        listPanel.preferredSize = Dimension(220, 200)

        // 右侧：Provider 编辑表单
        val formPanel = JPanel(GridBagLayout())
        val gbc = GridBagConstraints().apply {
            insets = Insets(4, 4, 4, 4)
            anchor = GridBagConstraints.WEST
            fill = GridBagConstraints.HORIZONTAL
        }

        gbc.gridx = 0; gbc.gridy = 0; gbc.weightx = 0.0
        formPanel.add(JBLabel("Provider 类型:"), gbc)
        gbc.gridx = 1; gbc.weightx = 1.0
        formPanel.add(providerTypeCombo, gbc)

        gbc.gridx = 0; gbc.gridy = 1; gbc.weightx = 0.0
        formPanel.add(JBLabel("API Key:"), gbc)
        gbc.gridx = 1; gbc.weightx = 1.0
        formPanel.add(apiKeyField, gbc)

        gbc.gridx = 0; gbc.gridy = 2; gbc.weightx = 0.0
        formPanel.add(JBLabel("Base URL:"), gbc)
        gbc.gridx = 1; gbc.weightx = 1.0
        baseUrlField.toolTipText = "留空使用默认端点（推荐留空）"
        formPanel.add(baseUrlField, gbc)

        gbc.gridx = 0; gbc.gridy = 3; gbc.weightx = 0.0
        formPanel.add(JBLabel("模型名称:"), gbc)
        gbc.gridx = 1; gbc.weightx = 1.0
        formPanel.add(modelNameField, gbc)

        gbc.gridx = 0; gbc.gridy = 4; gbc.gridwidth = 2
        formPanel.add(isDefaultCheckBox, gbc)

        gbc.gridy = 5; gbc.gridwidth = 1; gbc.gridx = 0
        formPanel.add(validateButton, gbc)
        gbc.gridx = 1
        formPanel.add(validationStatusLabel, gbc)

        panel.add(listPanel, BorderLayout.WEST)
        panel.add(formPanel, BorderLayout.CENTER)

        return panel
    }

    private fun bindProviderEvents() {
        providerList.addListSelectionListener {
            if (!it.valueIsAdjusting) {
                loadSelectedProvider()
            }
        }

        addProviderButton.addActionListener {
            val entry = ProviderEntry(
                id = UUID.randomUUID().toString(),
                providerType = LlmProviderType.DEEPSEEK,
                apiKey = "",
                baseUrl = "",
                modelName = "deepseek-chat",
                isDefault = providerListModel.isEmpty
            )
            providerListModel.addElement(entry)
            providerList.selectedIndex = providerListModel.size() - 1
        }

        removeProviderButton.addActionListener {
            val idx = providerList.selectedIndex
            if (idx >= 0) {
                providerListModel.remove(idx)
                clearProviderForm()
                if (providerListModel.size() > 0) {
                    providerList.selectedIndex = 0.coerceAtMost(providerListModel.size() - 1)
                }
            }
        }

        // 实时同步表单到选中的 entry
        providerTypeCombo.addActionListener {
            // 切换类型时自动填入默认模型名
            val type = providerTypeCombo.selectedItem as? LlmProviderType
            val knownModels = listOf("gpt-4", "deepseek-chat", "qwen-max", "claude-3-sonnet-20240229", "")
            if (type != null && (modelNameField.text.isBlank() || modelNameField.text in knownModels)) {
                modelNameField.text = when (type) {
                    LlmProviderType.OPENAI -> "gpt-4"
                    LlmProviderType.DEEPSEEK -> "deepseek-chat"
                    LlmProviderType.QWEN -> "qwen-max"
                    LlmProviderType.ANTHROPIC -> "claude-3-sonnet-20240229"
                    else -> modelNameField.text
                }
            }
            saveCurrentProviderForm()
        }
        modelNameField.addActionListener { saveCurrentProviderForm() }
        isDefaultCheckBox.addActionListener {
            if (isDefaultCheckBox.isSelected) {
                // 取消其他 provider 的默认标记
                for (i in 0 until providerListModel.size()) {
                    providerListModel.getElementAt(i).isDefault = false
                }
            }
            saveCurrentProviderForm()
        }

        validateButton.addActionListener { validateCurrentApiKey() }
    }

    private fun loadSelectedProvider() {
        val entry = providerList.selectedValue ?: run {
            clearProviderForm()
            return
        }
        providerTypeCombo.selectedItem = entry.providerType
        apiKeyField.text = entry.apiKey
        baseUrlField.text = entry.baseUrl
        modelNameField.text = entry.modelName
        isDefaultCheckBox.isSelected = entry.isDefault
        validationStatusLabel.text = " "
    }

    private fun saveCurrentProviderForm() {
        val entry = providerList.selectedValue ?: return
        entry.providerType = providerTypeCombo.selectedItem as? LlmProviderType ?: return
        entry.apiKey = String(apiKeyField.password)
        entry.baseUrl = baseUrlField.text.trim()
        entry.modelName = modelNameField.text.trim()
        entry.isDefault = isDefaultCheckBox.isSelected
        providerList.repaint()
    }

    private fun clearProviderForm() {
        providerTypeCombo.selectedIndex = 0
        apiKeyField.text = ""
        baseUrlField.text = ""
        modelNameField.text = ""
        isDefaultCheckBox.isSelected = false
        validationStatusLabel.text = " "
    }

    private fun validateCurrentApiKey() {
        saveCurrentProviderForm()
        val entry = providerList.selectedValue ?: return
        val apiKey = String(apiKeyField.password)
        if (apiKey.isBlank()) {
            validationStatusLabel.text = "请输入 API Key"
            validationStatusLabel.foreground = JBColor.RED
            return
        }

        validationStatusLabel.text = "验证中..."
        validationStatusLabel.foreground = JBColor.foreground()
        validateButton.isEnabled = false

        val config = LlmProviderConfig(
            id = entry.id,
            providerType = entry.providerType,
            apiBaseUrl = entry.baseUrl.ifBlank { null },
            modelName = entry.modelName,
            isDefault = entry.isDefault
        )

        Thread {
            try {
                val service = OkHttpLlmService()
                val result = service.validateApiKey(config, apiKey)
                SwingUtilities.invokeLater {
                    if (result.success) {
                        validationStatusLabel.text = "✓ 验证成功"
                        validationStatusLabel.foreground = JBColor(Color(50, 160, 50), Color(80, 180, 80))
                    } else {
                        validationStatusLabel.text = "✗ ${result.errorMessage ?: "验证失败"}"
                        validationStatusLabel.foreground = JBColor.RED
                    }
                    validateButton.isEnabled = true
                }
            } catch (e: Exception) {
                SwingUtilities.invokeLater {
                    validationStatusLabel.text = "✗ ${e.message}"
                    validationStatusLabel.foreground = JBColor.RED
                    validateButton.isEnabled = true
                }
            }
        }.start()
    }

    private fun loadSettings() {
        val settings = PluginSettingsState.getInstance(project)
        baseBranchField.text = settings.baseBranch
        excludePatternsArea.text = settings.excludePatterns.joinToString("\n")

        providerListModel.clear()
        settings.llmProviders.forEach { config ->
            val apiKey = CredentialManager.getApiKey(config.id) ?: ""
            providerListModel.addElement(
                ProviderEntry(
                    id = config.id,
                    providerType = config.providerType,
                    apiKey = apiKey,
                    baseUrl = config.apiBaseUrl ?: "",
                    modelName = config.modelName,
                    isDefault = config.isDefault
                )
            )
        }
        if (providerListModel.size() > 0) {
            providerList.selectedIndex = 0
        }
    }

    override fun isModified(): Boolean {
        val settings = PluginSettingsState.getInstance(project)
        if (baseBranchField.text.trim() != settings.baseBranch) return true
        val patterns = excludePatternsArea.text.lines().filter { it.isNotBlank() }
        if (patterns != settings.excludePatterns) return true

        val currentProviders = settings.llmProviders
        if (providerListModel.size() != currentProviders.size) return true

        for (i in 0 until providerListModel.size()) {
            val entry = providerListModel.getElementAt(i)
            val existing = currentProviders.getOrNull(i)
            if (existing == null ||
                entry.providerType != existing.providerType ||
                entry.modelName != existing.modelName ||
                entry.isDefault != existing.isDefault ||
                (entry.baseUrl.ifBlank { null }) != existing.apiBaseUrl
            ) return true
        }
        return false
    }

    override fun apply() {
        // 保存表单到当前选中的 entry
        saveCurrentProviderForm()

        val settings = PluginSettingsState.getInstance(project)
        settings.baseBranch = baseBranchField.text.trim()
        settings.excludePatterns = excludePatternsArea.text.lines().filter { it.isNotBlank() }

        val providers = mutableListOf<LlmProviderConfig>()
        for (i in 0 until providerListModel.size()) {
            val entry = providerListModel.getElementAt(i)
            providers.add(
                LlmProviderConfig(
                    id = entry.id,
                    providerType = entry.providerType,
                    apiBaseUrl = entry.baseUrl.ifBlank { null },
                    modelName = entry.modelName,
                    isDefault = entry.isDefault
                )
            )
            // 存储 API Key 到 CredentialStore
            if (entry.apiKey.isNotBlank()) {
                CredentialManager.storeApiKey(entry.id, entry.apiKey)
            }
        }
        settings.llmProviders = providers
    }

    override fun reset() {
        loadSettings()
    }

    override fun disposeUIResources() {
        mainPanel = null
    }
}

