package com.supervision.assistant.data

enum class AiProvider(
    val displayName: String,
    val defaultModel: String,
    val preferenceId: String
) {
    OPENAI("OpenAI", "gpt-4.1-mini", "openai"),
    ANTHROPIC("Anthropic", "claude-sonnet-4-20250514", "anthropic"),
    GEMINI("Google Gemini", "gemini-2.5-flash", "gemini");

    companion object {
        fun fromPreferenceId(value: String?): AiProvider =
            entries.firstOrNull { it.preferenceId == value } ?: OPENAI
    }
}

enum class MessageRole {
    USER,
    ASSISTANT
}

data class ChatMessage(
    val role: MessageRole,
    val content: String,
    val isError: Boolean = false
)
