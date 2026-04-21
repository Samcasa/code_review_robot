package com.samcasa.codereview.llm

import com.samcasa.codereview.model.LlmProviderType

/**
 * 统一的 LLM Provider 适配器接口。
 * 为不同 LLM Provider 提供统一的请求构建、响应解析和认证方式。
 */
interface LlmProviderAdapter {

    /** 该适配器对应的 Provider 类型 */
    val providerType: LlmProviderType

    /**
     * 构建 HTTP 请求体 JSON 字符串
     * @param prompt 发送给 LLM 的提示词
     * @param modelName 使用的模型名称
     * @return JSON 格式的请求体字符串
     */
    fun buildRequestBody(prompt: String, modelName: String): String

    /**
     * 解析 HTTP 响应体，提取 LLM 返回的文本内容
     * @param responseBody JSON 格式的响应体字符串
     * @return LLM 返回的文本内容
     */
    fun parseResponse(responseBody: String): String

    /**
     * 获取 API 端点 URL
     * @param baseUrl 用户自定义的 Base URL，为 null 时使用默认 URL
     * @return 完整的 API 端点 URL
     */
    fun getEndpointUrl(baseUrl: String?): String

    /**
     * 构建认证 Header
     * @param apiKey API 密钥
     * @return Header 名称和值的键值对
     */
    fun buildAuthHeader(apiKey: String): Pair<String, String>
}
