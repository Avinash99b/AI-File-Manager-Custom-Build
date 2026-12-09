package com.aviansh.aifilemanager.domain.prefs

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.catch
import java.io.IOException
import javax.inject.Inject

private val Context.geminiDataStore by preferencesDataStore(
    name = "gemini_preferences"
)

private object Keys {
    val API_KEY = stringPreferencesKey("gemini_api_key")
    val MODEL = stringPreferencesKey("gemini_model")
    val SYSTEM_PROMPT = stringPreferencesKey("gemini_system_prompt")

    val ACTIVE_PROVIDER = stringPreferencesKey("active_provider")

    val OPENAI_BASE_URL = stringPreferencesKey("openai_base_url")
    val OPENAI_MODEL = stringPreferencesKey("openai_model")
    val OPENAI_THINKING_LEVEL = stringPreferencesKey("openai_thinking_level")
    val OPENAI_API_KEY = stringPreferencesKey("openai_api_key")
}

class GeminiPreferences @Inject constructor(
    @ApplicationContext private val context: Context
) {

    companion object {
        private val API_KEY = Keys.API_KEY
        private val MODEL_NAME = Keys.MODEL
        private val SYSTEM_PROMPT = Keys.SYSTEM_PROMPT
        private val ACTIVE_PROVIDER = Keys.ACTIVE_PROVIDER
        private val OPENAI_BASE_URL = Keys.OPENAI_BASE_URL
        private val OPENAI_MODEL = Keys.OPENAI_MODEL
        private val OPENAI_THINKING_LEVEL = Keys.OPENAI_THINKING_LEVEL
        private val OPENAI_API_KEY = Keys.OPENAI_API_KEY

        const val DEFAULT_MODEL = "gemini-3.1-flash-lite"
        const val DEFAULT_OPENAI_BASE_URL = "https://api.openai.com/v1"
    }

    // ------------------------------------------------------------------ Gemini

    suspend fun saveApiKey(apiKey: String) {
        context.geminiDataStore.edit { prefs ->
            prefs[API_KEY] = apiKey.trim()
        }
    }

    suspend fun saveModelName(modelName: String) {
        context.geminiDataStore.edit { prefs ->
            prefs[MODEL_NAME] = modelName.trim()
        }
    }

    suspend fun saveSystemPrompt(systemPrompt: String) {
        context.geminiDataStore.edit { prefs ->
            prefs[SYSTEM_PROMPT] = systemPrompt.trim()
        }
    }

    suspend fun save(
        apiKey: String,
        modelName: String
    ) {
        context.geminiDataStore.edit { prefs ->
            prefs[API_KEY] = apiKey.trim()
            prefs[MODEL_NAME] = modelName.trim()
        }
    }

    suspend fun getApiKey(): String? {
        return preferences()[API_KEY]
    }

    suspend fun getModelName(): String {
        return preferences()[MODEL_NAME] ?: DEFAULT_MODEL
    }

    suspend fun hasConfiguration(): Boolean {
        return !getApiKey().isNullOrBlank()
    }

    suspend fun clearApiKey() {
        context.geminiDataStore.edit { prefs ->
            prefs.remove(API_KEY)
        }
    }

    suspend fun clearModelName() {
        context.geminiDataStore.edit { prefs ->
            prefs.remove(MODEL_NAME)
        }
    }

    /** Removes only the Gemini entries so other providers survive. */
    suspend fun clearGeminiConfig() {
        context.geminiDataStore.edit { prefs ->
            prefs.remove(API_KEY)
            prefs.remove(MODEL_NAME)
        }
    }

    /** Wipes every stored preference, including provider selection. */
    suspend fun clear() {
        context.geminiDataStore.edit { prefs ->
            prefs.clear()
        }
    }

    // --------------------------------------------------------- Active provider

    suspend fun getActiveProvider(): String? {
        return preferences()[ACTIVE_PROVIDER]
    }

    suspend fun saveActiveProvider(providerName: String) {
        context.geminiDataStore.edit { prefs ->
            prefs[ACTIVE_PROVIDER] = providerName.trim()
        }
    }

    // ------------------------------------------------- OpenAI-compatible block

    suspend fun getOpenAiBaseUrl(): String? {
        return preferences()[OPENAI_BASE_URL]
    }

    suspend fun saveOpenAiBaseUrl(baseUrl: String) {
        context.geminiDataStore.edit { prefs ->
            prefs[OPENAI_BASE_URL] = baseUrl.trim()
        }
    }

    suspend fun getOpenAiModel(): String? {
        return preferences()[OPENAI_MODEL]
    }

    suspend fun saveOpenAiModel(modelName: String) {
        context.geminiDataStore.edit { prefs ->
            prefs[OPENAI_MODEL] = modelName.trim()
        }
    }

    suspend fun getOpenAiThinkingLevel(): String? {
        return preferences()[OPENAI_THINKING_LEVEL]
    }

    suspend fun saveOpenAiThinkingLevel(level: String) {
        context.geminiDataStore.edit { prefs ->
            prefs[OPENAI_THINKING_LEVEL] = level.trim()
        }
    }

    /** Legacy plaintext slot. The API key normally lives in the encrypted SecretStore. */
    suspend fun getOpenAiApiKey(): String? {
        return preferences()[OPENAI_API_KEY]
    }

    suspend fun saveOpenAiApiKey(apiKey: String) {
        context.geminiDataStore.edit { prefs ->
            prefs[OPENAI_API_KEY] = apiKey.trim()
        }
    }

    suspend fun clearOpenAiApiKey() {
        context.geminiDataStore.edit { prefs ->
            prefs.remove(OPENAI_API_KEY)
        }
    }

    /** Removes only the OpenAI-compatible entries. */
    suspend fun clearOpenAiConfig() {
        context.geminiDataStore.edit { prefs ->
            prefs.remove(OPENAI_BASE_URL)
            prefs.remove(OPENAI_MODEL)
            prefs.remove(OPENAI_THINKING_LEVEL)
            prefs.remove(OPENAI_API_KEY)
        }
    }

    private suspend fun preferences(): Preferences {
        return context.geminiDataStore.data
            .catch { exception ->
                if (exception is IOException) {
                    emit(emptyPreferences())
                } else {
                    throw exception
                }
            }
            .first()
    }
}
