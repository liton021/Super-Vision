package com.supervision.assistant.data

import android.net.Uri
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

object ProviderChatClient {
    fun reply(
        provider: UserProvider,
        apiKeys: List<ProviderApiKey>,
        model: String,
        conversation: List<ChatMessage>
    ): ProviderReply {
        require(model.isNotBlank()) { "Choose a model before sending a message" }
        if (apiKeys.isEmpty()) throw IOException("Add an API key for ${provider.name} in Settings")

        val orderedKeys = apiKeys.sortedBy { if (it.id == provider.lastSuccessfulApiKeyId) 0 else 1 }
        var lastException: Exception? = null
        for (apiKey in orderedKeys) {
            try {
                return ProviderReply(
                    text = request(provider, apiKey.value, model, conversation),
                    apiKeyId = apiKey.id
                )
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                lastException = exception
            }
        }

        val detail = lastException?.localizedMessage?.takeIf(String::isNotBlank)
            ?: "Check the endpoint, model, and saved API keys."
        val sensitiveValues = orderedKeys.map(ProviderApiKey::value) + provider.baseUrl
        val redactedDetail = sensitiveValues
            .filter(String::isNotBlank)
            .fold(detail) { message, value -> message.replace(value, "[redacted]") }
        throw IOException(
            "All ${orderedKeys.size} API keys for ${provider.name} failed. $redactedDetail",
            lastException
        )
    }

    fun fetchModels(provider: UserProvider): ProviderModelsReply {
        val orderedKeys = provider.apiKeys.sortedBy { if (it.id == provider.lastSuccessfulApiKeyId) 0 else 1 }
        val keysToTry: List<ProviderApiKey?> = if (orderedKeys.isEmpty()) listOf(null) else orderedKeys
        var lastException: Exception? = null
        for (apiKey in keysToTry) {
            try {
                val models = fetchAllModels(provider, apiKey?.value)
                if (models.isEmpty()) throw IOException("No models were returned by ${provider.name}")
                return ProviderModelsReply(models, apiKey?.id.orEmpty())
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                lastException = exception
            }
        }
        val detail = lastException?.localizedMessage?.takeIf(String::isNotBlank)
            ?: "Check the endpoint and API keys."
        val sensitiveValues = orderedKeys.map(ProviderApiKey::value) + provider.baseUrl
        val redactedDetail = sensitiveValues
            .filter(String::isNotBlank)
            .fold(detail) { message, value -> message.replace(value, "[redacted]") }
        val keyHint = if (orderedKeys.isEmpty()) " Add an API key if this endpoint requires one." else ""
        throw IOException("Could not load models for ${provider.name}.$keyHint $redactedDetail", lastException)
    }

    private fun fetchAllModels(provider: UserProvider, apiKey: String?): List<String> =
        fetchModelPages(provider, apiKey, modelListEndpoint(provider))

    private fun fetchModelPages(
        provider: UserProvider,
        apiKey: String?,
        endpoint: String
    ): List<String> {
        val models = linkedSetOf<String>()
        val cursors = mutableSetOf<String>()
        var cursor: String? = null
        var pageNumber = 0
        do {
            if (pageNumber >= MAX_MODEL_PAGES) {
                throw IOException("The provider returned too many model pages")
            }
            val page = requestModelPage(provider, apiKey, endpoint, cursor)
            models.addAll(page.models)
            cursor = page.nextCursor
            if (cursor != null && !cursors.add(cursor)) {
                throw IOException("The provider repeated a model pagination cursor")
            }
            pageNumber += 1
        } while (cursor != null)
        return models.toList()
    }

    private fun requestModelPage(
        provider: UserProvider,
        apiKey: String?,
        endpoint: String,
        cursor: String?
    ): ModelPage {
        val builder = Uri.parse(endpoint).buildUpon()
        when (provider.protocol) {
            ApiProtocol.OPENAI_COMPATIBLE -> {
                builder.appendQueryParameter("limit", "100")
                cursor?.let { builder.appendQueryParameter("after", it) }
            }
            ApiProtocol.ANTHROPIC -> {
                builder.appendQueryParameter("limit", "100")
                cursor?.let { builder.appendQueryParameter("after_id", it) }
            }
            ApiProtocol.GEMINI -> {
                builder.appendQueryParameter("pageSize", "100")
                cursor?.let { builder.appendQueryParameter("pageToken", it) }
            }
        }
        val url = URL(builder.build().toString())
        require(url.protocol.equals("https", ignoreCase = true)) { "Provider endpoints must use HTTPS" }
        val connection = url.openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = CONNECT_TIMEOUT_MILLIS
            connection.readTimeout = READ_TIMEOUT_MILLIS
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Accept", "application/json")
            setProviderHeaders(connection, provider.protocol, apiKey)
            val statusCode = connection.responseCode
            val responseStream = if (statusCode in 200..299) connection.inputStream else connection.errorStream
            val responseBody = responseStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (statusCode !in 200..299) throw IOException(errorMessage(responseBody, statusCode))
            return parseModelPage(provider.protocol, responseBody)
        } finally {
            connection.disconnect()
        }
    }

    private fun modelListEndpoint(provider: UserProvider): String {
        val baseUrl = provider.baseUrl.trim().trimEnd('/')
        val root = when {
            provider.protocol == ApiProtocol.OPENAI_COMPATIBLE && baseUrl.endsWith("/chat/completions") ->
                baseUrl.removeSuffix("/chat/completions")
            provider.protocol == ApiProtocol.ANTHROPIC && baseUrl.endsWith("/messages") ->
                baseUrl.removeSuffix("/messages")
            else -> baseUrl
        }.trimEnd('/')
        return if (root.endsWith("/models")) root else "$root/models"
    }

    private fun parseModelPage(protocol: ApiProtocol, body: String): ModelPage {
        val response = JSONObject(body)
        return when (protocol) {
            ApiProtocol.OPENAI_COMPATIBLE, ApiProtocol.ANTHROPIC -> {
                val data = response.optJSONArray("data") ?: response.optJSONArray("models")
                    ?: throw IOException("The provider returned an unexpected model list format")
                val models = (0 until data.length()).mapNotNull { index ->
                    val entry = data.optJSONObject(index) ?: return@mapNotNull null
                    entry.optString("id").takeIf(String::isNotBlank)
                        ?: entry.optString("name").takeIf(String::isNotBlank)
                }
                val hasMore = response.optBoolean("has_more", false)
                val cursor = if (hasMore) {
                    response.optString("last_id").takeIf(String::isNotBlank)
                        ?: models.lastOrNull()
                        ?: throw IOException("The provider indicated more models but returned no pagination cursor")
                } else {
                    null
                }
                ModelPage(models, cursor)
            }
            ApiProtocol.GEMINI -> {
                val data = response.getJSONArray("models")
                val models = (0 until data.length()).mapNotNull { index ->
                    val model = data.getJSONObject(index)
                    val methods = model.optJSONArray("supportedGenerationMethods")
                    val supportsGeneration = methods == null || (0 until methods.length()).any { methodIndex ->
                        methods.optString(methodIndex) == "generateContent"
                    }
                    if (!supportsGeneration) return@mapNotNull null
                    model.optString("name")
                        .takeIf(String::isNotBlank)
                        ?.substringAfterLast('/')
                }
                ModelPage(models, response.optString("nextPageToken").takeIf(String::isNotBlank))
            }
        }
    }

    private data class ModelPage(val models: List<String>, val nextCursor: String?)

    private fun request(
        provider: UserProvider,
        apiKey: String,
        model: String,
        conversation: List<ChatMessage>
    ): String {
        val endpoint = endpoint(provider, model)
        val requestUrl = URL(endpoint)
        require(requestUrl.protocol.equals("https", ignoreCase = true)) {
            "Provider endpoints must use HTTPS"
        }
        val request = buildRequest(provider.protocol, model, conversation)
        val connection = requestUrl.openConnection() as HttpURLConnection

        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = CONNECT_TIMEOUT_MILLIS
            connection.readTimeout = READ_TIMEOUT_MILLIS
            connection.instanceFollowRedirects = false
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Accept", "application/json")
            setProviderHeaders(connection, provider.protocol, apiKey)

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
            return parseReply(provider.protocol, responseBody)
        } finally {
            connection.disconnect()
        }
    }

    private fun buildRequest(
        protocol: ApiProtocol,
        model: String,
        conversation: List<ChatMessage>
    ): JSONObject = when (protocol) {
        ApiProtocol.OPENAI_COMPATIBLE -> JSONObject()
            .put("model", model)
            .put("max_tokens", MAX_RESPONSE_TOKENS)
            .put("messages", openAiMessages(conversation))

        ApiProtocol.ANTHROPIC -> JSONObject()
            .put("model", model)
            .put("max_tokens", MAX_RESPONSE_TOKENS)
            .put("messages", openAiMessages(conversation))

        ApiProtocol.GEMINI -> JSONObject()
            .put("generationConfig", JSONObject().put("maxOutputTokens", MAX_RESPONSE_TOKENS))
            .put("contents", JSONArray().apply {
                conversation.filterNot(ChatMessage::isError).forEach { message ->
                    put(
                        JSONObject()
                            .put("role", if (message.role == MessageRole.USER) "user" else "model")
                            .put("parts", JSONArray().put(JSONObject().put("text", message.content)))
                    )
                }
            })
    }

    private fun openAiMessages(conversation: List<ChatMessage>) = JSONArray().apply {
        conversation.filterNot(ChatMessage::isError).forEach { message ->
            put(
                JSONObject()
                    .put("role", if (message.role == MessageRole.USER) "user" else "assistant")
                    .put("content", message.content)
            )
        }
    }

    private fun endpoint(provider: UserProvider, model: String): String {
        val baseUrl = provider.baseUrl.trim().trimEnd('/')
        return when (provider.protocol) {
            ApiProtocol.OPENAI_COMPATIBLE -> if (baseUrl.endsWith("/chat/completions")) {
                baseUrl
            } else {
                "$baseUrl/chat/completions"
            }

            ApiProtocol.ANTHROPIC -> if (baseUrl.endsWith("/messages")) {
                baseUrl
            } else {
                "$baseUrl/messages"
            }

            ApiProtocol.GEMINI -> if (baseUrl.contains("{model}")) {
                baseUrl.replace("{model}", Uri.encode(model))
            } else {
                "$baseUrl/models/${Uri.encode(model)}:generateContent"
            }
        }
    }

    private fun setProviderHeaders(
        connection: HttpURLConnection,
        protocol: ApiProtocol,
        apiKey: String?
    ) {
        when (protocol) {
            ApiProtocol.OPENAI_COMPATIBLE -> apiKey?.let {
                connection.setRequestProperty("Authorization", "Bearer $it")
            }
            ApiProtocol.ANTHROPIC -> {
                apiKey?.let { connection.setRequestProperty("x-api-key", it) }
                connection.setRequestProperty("anthropic-version", ANTHROPIC_API_VERSION)
            }
            ApiProtocol.GEMINI -> apiKey?.let { connection.setRequestProperty("x-goog-api-key", it) }
        }
    }

    private fun parseReply(protocol: ApiProtocol, body: String): String {
        val response = JSONObject(body)
        val text = when (protocol) {
            ApiProtocol.OPENAI_COMPATIBLE -> response
                .getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .optString("content")

            ApiProtocol.ANTHROPIC -> response
                .getJSONArray("content")
                .let { blocks ->
                    (0 until blocks.length()).mapNotNull { index ->
                        blocks.getJSONObject(index)
                            .takeIf { it.optString("type") == "text" }
                            ?.optString("text")
                            ?.takeIf(String::isNotBlank)
                    }.joinToString("\n")
                }

            ApiProtocol.GEMINI -> response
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
    private const val MAX_MODEL_PAGES = 100
    private const val ANTHROPIC_API_VERSION = "2023-06-01"
}
