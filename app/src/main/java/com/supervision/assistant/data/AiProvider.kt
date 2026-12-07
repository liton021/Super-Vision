package com.supervision.assistant.data

enum class AiProvider(
    val displayName: String,
    val defaultModel: String,
    val preferenceId: String,
    val suggestedModels: List<String>
) {
    OPENAI(
        displayName = "OpenAI",
        defaultModel = "gpt-4.1-mini",
        preferenceId = "openai",
        suggestedModels = listOf("gpt-4.1-mini", "gpt-4.1", "gpt-4o-mini", "gpt-4o")
    ),
    ANTHROPIC(
        displayName = "Anthropic",
        defaultModel = "claude-sonnet-4-20250514",
        preferenceId = "anthropic",
        suggestedModels = listOf(
            "claude-sonnet-4-20250514",
            "claude-opus-4-20250514",
            "claude-3-5-haiku-latest"
        )
    ),
    GEMINI(
        displayName = "Google Gemini",
        defaultModel = "gemini-2.5-flash",
        preferenceId = "gemini",
        suggestedModels = listOf("gemini-2.5-flash", "gemini-2.5-pro", "gemini-2.0-flash")
    );

    companion object {
        fun fromPreferenceId(value: String?): AiProvider =
            entries.firstOrNull { it.preferenceId == value } ?: OPENAI
    }
}

data class ModelChoice(
    val provider: AiProvider,
    val model: String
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
