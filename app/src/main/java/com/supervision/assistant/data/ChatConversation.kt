package com.supervision.assistant.data

data class ChatConversation(
    val id: String,
    val title: String,
    val provider: AiProvider,
    val model: String,
    val createdAt: Long,
    val updatedAt: Long,
    val messages: List<ChatMessage>
)
