package com.supervision.assistant.data

/** Protocols used by user-added provider connections. */
enum class ApiProtocol(val displayName: String) {
    OPENAI_COMPATIBLE("OpenAI-compatible"),
    ANTHROPIC("Anthropic-compatible"),
    GEMINI("Gemini")
}

/** Previous built-in providers, kept only to migrate existing saved keys and conversations. */
enum class LegacyAiProvider(
    val displayName: String,
    val defaultModel: String,
    val preferenceId: String,
    val protocol: ApiProtocol,
    val baseUrl: String
) {
    OPENAI(
        displayName = "OpenAI",
        defaultModel = "gpt-4.1-mini",
        preferenceId = "openai",
        protocol = ApiProtocol.OPENAI_COMPATIBLE,
        baseUrl = "https://api.openai.com/v1"
    ),
    ANTHROPIC(
        displayName = "Anthropic",
        defaultModel = "claude-sonnet-4-20250514",
        preferenceId = "anthropic",
        protocol = ApiProtocol.ANTHROPIC,
        baseUrl = "https://api.anthropic.com/v1"
    ),
    GEMINI(
        displayName = "Google Gemini",
        defaultModel = "gemini-2.5-flash",
        preferenceId = "gemini",
        protocol = ApiProtocol.GEMINI,
        baseUrl = "https://generativelanguage.googleapis.com/v1beta"
    );

    companion object {
        fun fromPreferenceId(value: String?): LegacyAiProvider =
            entries.firstOrNull { it.preferenceId == value } ?: OPENAI
    }
}

data class ProviderApiKey(
    val id: String,
    val label: String,
    val value: String
)

data class UserProvider(
    val id: String,
    val name: String,
    val baseUrl: String,
    val protocol: ApiProtocol,
    val apiKeys: List<ProviderApiKey> = emptyList(),
    val lastSuccessfulApiKeyId: String? = null
)

data class UserModel(
    val id: String,
    val providerId: String,
    val name: String,
    val isFavorite: Boolean = false,
    val isManual: Boolean = false
)

data class ProviderSettings(
    val providers: List<UserProvider> = emptyList(),
    val models: List<UserModel> = emptyList(),
    val selectedProviderId: String? = null,
    val selectedModelId: String? = null
)

data class ModelChoice(
    val providerId: String,
    val providerName: String,
    val modelId: String,
    val modelName: String
)

data class ProviderReply(
    val text: String,
    val apiKeyId: String
)

data class ProviderModelsReply(
    val models: List<String>,
    val apiKeyId: String
)

data class ModelFetchStatus(
    val providerId: String,
    val isLoading: Boolean,
    val message: String? = null,
    val isError: Boolean = false
)

enum class MessageRole {
    USER,
    ASSISTANT
}

data class ChatMessage(
    val role: MessageRole,
    val content: String,
    val isError: Boolean = false
)
