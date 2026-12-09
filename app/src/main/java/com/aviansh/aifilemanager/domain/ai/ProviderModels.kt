package com.aviansh.aifilemanager.domain.ai

enum class ProviderKind {
    GEMINI,
    OPENAI_COMPATIBLE
}

/**
 * How much reasoning budget the model may spend before answering.
 *
 * The OpenAI-compatible provider maps this onto the standard `reasoning_effort`
 * request field. [OFF] omits the field completely, so models and servers that do
 * not understand reasoning keep working exactly as before.
 *
 * NOTE: the Gemini client SDK pinned by this project does not expose a thinking
 * configuration, so this value is intentionally ignored on the Gemini path.
 */
enum class ThinkingLevel {
    OFF,
    LOW,
    MEDIUM,
    HIGH;

    /** Value sent as OpenAI-compatible `reasoning_effort`, or null when disabled. */
    val reasoningEffort: String?
        get() = when (this) {
            OFF -> null
            LOW -> "low"
            MEDIUM -> "medium"
            HIGH -> "high"
        }

    val displayName: String
        get() = when (this) {
            OFF -> "Off"
            LOW -> "Low"
            MEDIUM -> "Medium"
            HIGH -> "High"
        }

    companion object {
        fun fromStorage(raw: String?): ThinkingLevel =
            ThinkingLevel.entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) }
                ?: OFF
    }
}

data class ModelCapabilities(
    val streaming: Boolean = true,
    val toolCalling: Boolean = false,
    val jsonMode: Boolean = false,
    val thinking: Boolean = false
)

data class ProviderConfig(
    val id: String,
    val displayName: String,
    val kind: ProviderKind,
    val baseUrl: String? = null,
    val apiKey: String,
    val modelName: String,
    val thinkingLevel: ThinkingLevel = ThinkingLevel.OFF,
    val enabled: Boolean = true,
    val capabilities: ModelCapabilities = ModelCapabilities()
)
