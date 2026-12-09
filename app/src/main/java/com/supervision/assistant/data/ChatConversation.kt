package com.supervision.assistant.data

data class ChatConversation(
    val id: String,
    val title: String,
    val providerId: String,
    val model: String,
    val createdAt: Long,
    val updatedAt: Long,
    val messages: List<ChatMessage>
)
