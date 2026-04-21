package com.samcasa.codereview.settings

import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.project.Project
import com.samcasa.codereview.model.LlmProviderConfig
import com.samcasa.codereview.model.LlmProviderType
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 插件设置持久化组件。
 * 存储基准分支名称、排除文件模式列表、LLM Provider 配置列表。
 * 数据以项目级别存储在 .idea/ 目录下。
 */
@Service(Service.Level.PROJECT)
@State(
    name = "CodeReviewPluginSettings",
    storages = [Storage("codeReviewPlugin.xml")]
)
class PluginSettingsState : PersistentStateComponent<PluginSettingsState.State> {

    /**
     * 可序列化的状态数据类。
     * 使用简单类型以兼容 IntelliJ 的 XML 序列化。
     */
    data class State(
        var baseBranch: String = "origin/master",
        var excludePatterns: MutableList<String> = mutableListOf(),
        var llmProvidersJson: String = "[]"
    )

    private var myState = State()

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    override fun getState(): State = myState

    override fun loadState(state: State) {
        myState = state
    }

    var baseBranch: String
        get() = myState.baseBranch
        set(value) { myState.baseBranch = value }

    var excludePatterns: List<String>
        get() = myState.excludePatterns.toList()
        set(value) { myState.excludePatterns = value.toMutableList() }

    var llmProviders: List<LlmProviderConfig>
        get() = try {
            json.decodeFromString<List<LlmProviderConfig>>(myState.llmProvidersJson)
        } catch (_: Exception) {
            emptyList()
        }
        set(value) {
            myState.llmProvidersJson = json.encodeToString(value)
        }

    /**
     * 获取默认 LLM Provider 配置。
     * 返回标记为 isDefault 的第一个 Provider，若无则返回列表中第一个。
     */
    fun getDefaultProvider(): LlmProviderConfig? {
        val providers = llmProviders
        return providers.firstOrNull { it.isDefault } ?: providers.firstOrNull()
    }

    companion object {
        fun getInstance(project: Project): PluginSettingsState {
            return project.getService(PluginSettingsState::class.java)
        }
    }
}
