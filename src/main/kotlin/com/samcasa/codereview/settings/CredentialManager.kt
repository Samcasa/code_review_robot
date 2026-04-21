package com.samcasa.codereview.settings

import com.intellij.credentialStore.CredentialAttributes
import com.intellij.credentialStore.Credentials
import com.intellij.credentialStore.generateServiceName
import com.intellij.ide.passwordSafe.PasswordSafe

/**
 * API Key 安全存储管理器。
 * 使用 IntelliJ PasswordSafe API 加密存储和读取各 LLM Provider 的 API Key。
 */
object CredentialManager {

    private const val SUBSYSTEM = "CodeReviewPlugin"

    /**
     * 存储指定 Provider 的 API Key。
     * @param providerId Provider 唯一标识
     * @param apiKey API 密钥
     */
    fun storeApiKey(providerId: String, apiKey: String) {
        val attributes = createCredentialAttributes(providerId)
        val credentials = Credentials(providerId, apiKey)
        PasswordSafe.instance.set(attributes, credentials)
    }

    /**
     * 读取指定 Provider 的 API Key。
     * @param providerId Provider 唯一标识
     * @return API 密钥，未存储时返回 null
     */
    fun getApiKey(providerId: String): String? {
        val attributes = createCredentialAttributes(providerId)
        return PasswordSafe.instance.getPassword(attributes)
    }

    /**
     * 删除指定 Provider 的 API Key。
     * @param providerId Provider 唯一标识
     */
    fun removeApiKey(providerId: String) {
        val attributes = createCredentialAttributes(providerId)
        PasswordSafe.instance.set(attributes, null)
    }

    private fun createCredentialAttributes(providerId: String): CredentialAttributes {
        return CredentialAttributes(
            generateServiceName(SUBSYSTEM, providerId)
        )
    }
}
