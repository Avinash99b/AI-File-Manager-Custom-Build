package com.aviansh.aifilemanager.domain.repository

import com.aviansh.aifilemanager.domain.ai.LLMProvider
import com.aviansh.aifilemanager.domain.ai.ProviderKind
import com.aviansh.aifilemanager.domain.ai.ThinkingLevel
import com.aviansh.aifilemanager.domain.ai.providers.GeminiAIProvider
import com.aviansh.aifilemanager.domain.ai.providers.OpenAICompatibleProvider
import com.aviansh.aifilemanager.domain.prefs.GeminiPreferences
import com.aviansh.aifilemanager.domain.security.SecretStore
import javax.inject.Inject

/**
 * Immutable snapshot of the OpenAI-compatible provider configuration.
 */
data class OpenAiCompatibleConfig(
    val baseUrl: String = GeminiPreferences.DEFAULT_OPENAI_BASE_URL,
    val modelName: String = "",
    val thinkingLevel: ThinkingLevel = ThinkingLevel.OFF,
    val hasApiKey: Boolean = false
)

class GeminiModelRepository @Inject constructor(
    private val preferences: GeminiPreferences,
    private val secretStore: SecretStore
) {

    companion object {
        const val SECRET_KEY_GEMINI_API_KEY = "gemini_api_key"
        const val SECRET_KEY_OPENAI_API_KEY = "openai_api_key"
    }

    // ------------------------------------------------------------------ Gemini

    suspend fun save(
        apiKey: String,
        modelName: String
    ) {
        if (apiKey.isNotBlank()) {
            secretStore.saveSecret(SECRET_KEY_GEMINI_API_KEY, apiKey.trim())
            preferences.clearApiKey() // Ensure plaintext key is purged from legacy DataStore
        }
        preferences.saveModelName(modelName)
    }

    suspend fun updateApiKey(apiKey: String) {
        if (apiKey.isNotBlank()) {
            secretStore.saveSecret(SECRET_KEY_GEMINI_API_KEY, apiKey.trim())
            preferences.clearApiKey()
        }
    }

    suspend fun updateModel(modelName: String) {
        preferences.saveModelName(modelName)
    }

    /**
     * Clears the Gemini configuration only. Other providers are left intact.
     */
    suspend fun clear() {
        secretStore.deleteSecret(SECRET_KEY_GEMINI_API_KEY)
        preferences.clearGeminiConfig()
    }

    suspend fun getApiKey(): String? {
        val secret = secretStore.getSecret(SECRET_KEY_GEMINI_API_KEY)
        if (!secret.isNullOrBlank()) {
            return secret
        }

        // Migration logic: check if legacy DataStore contains raw API key
        val legacyKey = preferences.getApiKey()
        if (!legacyKey.isNullOrBlank()) {
            secretStore.saveSecret(SECRET_KEY_GEMINI_API_KEY, legacyKey)
            preferences.clearApiKey()
            return legacyKey
        }

        return null
    }

    suspend fun getModelName() =
        preferences.getModelName()

    suspend fun hasConfiguration(): Boolean {
        return !getApiKey().isNullOrBlank()
    }

    /** Gemini-only provider, kept for backwards compatibility. */
    suspend fun getProvider(): GeminiAIProvider? {
        val apiKey = getApiKey() ?: return null
        val model = getModelName()

        return GeminiAIProvider(
            apiKey = apiKey,
            modelName = model
        )
    }

    // --------------------------------------------------------- Active provider

    suspend fun getActiveProviderKind(): ProviderKind {
        val stored = preferences.getActiveProvider()
        return ProviderKind.entries.firstOrNull { it.name.equals(stored, ignoreCase = true) }
            ?: ProviderKind.GEMINI
    }

    suspend fun setActiveProviderKind(kind: ProviderKind) {
        preferences.saveActiveProvider(kind.name)
    }

    // ---------------------------------------------------- OpenAI-compatible

    suspend fun getOpenAiApiKey(): String? {
        val secret = secretStore.getSecret(SECRET_KEY_OPENAI_API_KEY)
        if (!secret.isNullOrBlank()) {
            return secret
        }

        // Migration: a key previously stored in plaintext DataStore is moved
        // into the encrypted SecretStore and removed from DataStore.
        val legacyKey = preferences.getOpenAiApiKey()
        if (!legacyKey.isNullOrBlank()) {
            secretStore.saveSecret(SECRET_KEY_OPENAI_API_KEY, legacyKey)
            preferences.clearOpenAiApiKey()
            return legacyKey
        }

        return null
    }

    suspend fun getOpenAiConfig(): OpenAiCompatibleConfig {
        val baseUrl = preferences.getOpenAiBaseUrl().orEmpty()
            .ifBlank { GeminiPreferences.DEFAULT_OPENAI_BASE_URL }

        return OpenAiCompatibleConfig(
            baseUrl = baseUrl,
            modelName = preferences.getOpenAiModel().orEmpty(),
            thinkingLevel = ThinkingLevel.fromStorage(preferences.getOpenAiThinkingLevel()),
            hasApiKey = !getOpenAiApiKey().isNullOrBlank()
        )
    }

    /**
     * Persists the OpenAI-compatible configuration and marks it as the active provider.
     * A blank [apiKey] is allowed so that local servers which need no key keep working.
     */
    suspend fun saveOpenAiConfig(
        baseUrl: String,
        modelName: String,
        thinkingLevel: ThinkingLevel,
        apiKey: String
    ) {
        preferences.saveOpenAiBaseUrl(
            baseUrl.trim().ifBlank { GeminiPreferences.DEFAULT_OPENAI_BASE_URL }
        )
        preferences.saveOpenAiModel(modelName.trim())
        preferences.saveOpenAiThinkingLevel(thinkingLevel.name)

        if (apiKey.isNotBlank()) {
            secretStore.saveSecret(SECRET_KEY_OPENAI_API_KEY, apiKey.trim())
            preferences.clearOpenAiApiKey()
        }

        setActiveProviderKind(ProviderKind.OPENAI_COMPATIBLE)
    }

    suspend fun clearOpenAiConfig() {
        secretStore.deleteSecret(SECRET_KEY_OPENAI_API_KEY)
        preferences.clearOpenAiConfig()

        // The active selection must never point at a provider that no longer exists.
        if (getActiveProviderKind() == ProviderKind.OPENAI_COMPATIBLE) {
            setActiveProviderKind(ProviderKind.GEMINI)
        }
    }

    /**
     * Resolves the provider the agent should use, based on the saved selection.
     */
    suspend fun getActiveProvider(): LLMProvider? = when (getActiveProviderKind()) {
        ProviderKind.GEMINI -> getProvider()

        ProviderKind.OPENAI_COMPATIBLE -> {
            val config = getOpenAiConfig()
            if (config.modelName.isBlank()) {
                null
            } else {
                OpenAICompatibleProvider(
                    apiKey = getOpenAiApiKey().orEmpty(),
                    modelName = config.modelName,
                    rawBaseUrl = config.baseUrl,
                    thinkingLevel = config.thinkingLevel
                )
            }
        }
    }
}
