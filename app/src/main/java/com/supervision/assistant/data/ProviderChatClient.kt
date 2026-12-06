package com.supervision.assistant.data

import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

object ProviderChatClient {
    fun reply(
        provider: AiProvider,
        apiKey: String,
        model: String,
        conversation: List<ChatMessage>
    ): String {
        val request = buildRequest(provider, model, conversation)
        val connection = URL(endpoint(provider, model)).openConnection() as HttpURLConnection

        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = CONNECT_TIMEOUT_MILLIS
            connection.readTimeout = READ_TIMEOUT_MILLIS
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Accept", "application/json")
            setProviderHeaders(connection, provider, apiKey)

            connection.outputStream.use { output ->
                output.write(request.toString().toByteArray(Charsets.UTF_8))
            }

            val statusCode = connection.responseCode
            val responseStream = if (statusCode in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }
            val responseBody = responseStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()

            if (statusCode !in 200..299) {
                throw IOException(errorMessage(responseBody, statusCode))
            }

            return parseReply(provider, responseBody)
        } finally {
            connection.disconnect()
        }
    }

    private fun buildRequest(
        provider: AiProvider,
        model: String,
        conversation: List<ChatMessage>
    ): JSONObject = when (provider) {
        AiProvider.OPENAI -> JSONObject()
            .put("model", model)
            .put("max_completion_tokens", MAX_RESPONSE_TOKENS)
            .put("messages", JSONArray().apply {
                conversation
                    .filterNot(ChatMessage::isError)
                    .forEach { message ->
                        put(
                            JSONObject()
                                .put("role", if (message.role == MessageRole.USER) "user" else "assistant")
                                .put("content", message.content)
                        )
                    }
            })

        AiProvider.ANTHROPIC -> JSONObject()
            .put("model", model)
            .put("max_tokens", MAX_RESPONSE_TOKENS)
            .put("messages", JSONArray().apply {
                conversation
                    .filterNot(ChatMessage::isError)
                    .forEach { message ->
                        put(
                            JSONObject()
                                .put("role", if (message.role == MessageRole.USER) "user" else "assistant")
                                .put("content", message.content)
                        )
                    }
            })

        AiProvider.GEMINI -> JSONObject()
            .put("generationConfig", JSONObject().put("maxOutputTokens", MAX_RESPONSE_TOKENS))
            .put("contents", JSONArray().apply {
                conversation
                    .filterNot(ChatMessage::isError)
                    .forEach { message ->
                        put(
                            JSONObject()
                                .put("role", if (message.role == MessageRole.USER) "user" else "model")
                                .put("parts", JSONArray().put(JSONObject().put("text", message.content)))
                        )
                    }
            })
    }

    private fun endpoint(provider: AiProvider, model: String): String = when (provider) {
        AiProvider.OPENAI -> "https://api.openai.com/v1/chat/completions"
        AiProvider.ANTHROPIC -> "https://api.anthropic.com/v1/messages"
        AiProvider.GEMINI -> "https://generativelanguage.googleapis.com/v1beta/models/${Uri.encode(model)}:generateContent"
    }

    private fun setProviderHeaders(connection: HttpURLConnection, provider: AiProvider, apiKey: String) {
        when (provider) {
            AiProvider.OPENAI -> connection.setRequestProperty("Authorization", "Bearer $apiKey")
            AiProvider.ANTHROPIC -> {
                connection.setRequestProperty("x-api-key", apiKey)
                connection.setRequestProperty("anthropic-version", "2023-06-01")
            }
            AiProvider.GEMINI -> connection.setRequestProperty("x-goog-api-key", apiKey)
        }
    }

    private fun parseReply(provider: AiProvider, body: String): String {
        val response = JSONObject(body)
        val text = when (provider) {
            AiProvider.OPENAI -> response
                .getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .optString("content")
            AiProvider.ANTHROPIC -> response
                .getJSONArray("content")
                .let { blocks ->
                    (0 until blocks.length()).mapNotNull { index ->
                        blocks.getJSONObject(index)
                            .takeIf { it.optString("type") == "text" }
                            ?.optString("text")
                            ?.takeIf(String::isNotBlank)
                    }.joinToString("\n")
                }
            AiProvider.GEMINI -> response
                .getJSONArray("candidates")
                .getJSONObject(0)
                .getJSONObject("content")
                .getJSONArray("parts")
                .let { parts ->
                    (0 until parts.length()).mapNotNull { index ->
                        parts.getJSONObject(index)
                            .takeIf { !it.optBoolean("thought", false) }
                            ?.optString("text")
                            ?.takeIf(String::isNotBlank)
                    }.joinToString("\n")
                }
        }.trim()

        if (text.isEmpty()) throw IOException("The provider returned an empty response")
        return text
    }

    private fun errorMessage(body: String, statusCode: Int): String {
        val providerMessage = runCatching {
            val error = JSONObject(body).optJSONObject("error")
            error?.optString("message")?.takeIf(String::isNotBlank)
                ?: error?.optString("status")?.takeIf(String::isNotBlank)
        }.getOrNull()

        return providerMessage?.take(MAX_ERROR_MESSAGE_LENGTH)
            ?: "The provider request failed with status $statusCode"
    }

    private const val CONNECT_TIMEOUT_MILLIS = 20_000
    private const val READ_TIMEOUT_MILLIS = 90_000
    private const val MAX_RESPONSE_TOKENS = 2048
    private const val MAX_ERROR_MESSAGE_LENGTH = 500
}
