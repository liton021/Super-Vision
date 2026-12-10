package com.supervision.assistant.data

import android.net.Uri
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

object ProviderChatClient {
    fun reply(
        provider: UserProvider,
        apiKeys: List<ProviderApiKey>,
        model: String,
        conversation: List<ChatMessage>,
        skillToolExecutor: SkillToolExecutor? = null
    ): ProviderReply {
        require(model.isNotBlank()) { "Choose a model before sending a message" }
        if (apiKeys.isEmpty()) throw IOException("Add an API key for ${provider.name} in Settings")

        val orderedKeys = apiKeys.sortedBy { if (it.id == provider.lastSuccessfulApiKeyId) 0 else 1 }
        val messages = conversation.filterNot(ChatMessage::isError).map { message ->
            ApiMessage(
                role = if (message.role == MessageRole.USER) ApiRole.USER else ApiRole.ASSISTANT,
                content = message.content
            )
        }.toMutableList()
        var currentKeyId = orderedKeys.first().id
        var lastException: Exception? = null
        var round = 0

        while (round <= MAX_TOOL_ROUNDS) {
            var outcome: TurnOutcome? = null
            val attemptKeys = orderedKeys.sortedBy { if (it.id == currentKeyId) 0 else 1 }
            for (apiKey in attemptKeys) {
                try {
                    val turn = requestWithToolFallback(
                        provider = provider,
                        apiKey = apiKey.value,
                        model = model,
                        messages = messages,
                        includeTools = skillToolExecutor != null
                    )
                    outcome = TurnOutcome(turn, apiKey.id)
                    currentKeyId = apiKey.id
                    break
                } catch (exception: CancellationException) {
                    throw exception
                } catch (exception: Exception) {
                    lastException = exception
                }
            }

            val result = outcome ?: throw failedRequest(provider, orderedKeys, lastException)
            if (result.turn.toolCalls.isEmpty()) {
                val text = result.turn.text.trim()
                if (text.isEmpty()) throw IOException("The provider returned an empty response")
                return ProviderReply(text = text, apiKeyId = result.apiKeyId)
            }

            val executor = skillToolExecutor
                ?: throw IOException("The provider requested an unavailable tool")
            if (round >= MAX_TOOL_ROUNDS) throw IOException("The assistant used too many skill tool steps")

            messages += ApiMessage(
                role = ApiRole.ASSISTANT,
                content = result.turn.text,
                toolCalls = result.turn.toolCalls
            )
            result.turn.toolCalls.forEach { call ->
                val toolResult = executor.execute(call)
                messages += ApiMessage(
                    role = ApiRole.TOOL,
                    content = toolResult,
                    toolCallId = call.id,
                    toolName = call.name
                )
            }
            round += 1
        }
        throw IOException("The assistant could not finish its skill tool request")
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

    private fun failedRequest(
        provider: UserProvider,
        orderedKeys: List<ProviderApiKey>,
        lastException: Exception?
    ): IOException {
        val detail = lastException?.localizedMessage?.takeIf(String::isNotBlank)
            ?: "Check the endpoint, model, and saved API keys."
        val sensitiveValues = orderedKeys.map(ProviderApiKey::value) + provider.baseUrl
        val redactedDetail = sensitiveValues
            .filter(String::isNotBlank)
            .fold(detail) { message, value -> message.replace(value, "[redacted]") }
        return IOException(
            "All ${orderedKeys.size} API keys for ${provider.name} failed. $redactedDetail",
            lastException
        )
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
            if (pageNumber >= MAX_MODEL_PAGES) throw IOException("The provider returned too many model pages")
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
            if (statusCode !in 200..299) throw ProviderHttpException(errorMessage(responseBody, statusCode), statusCode)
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
                    model.optString("name").takeIf(String::isNotBlank)?.substringAfterLast('/')
                }
                ModelPage(models, response.optString("nextPageToken").takeIf(String::isNotBlank))
            }
        }
    }

    private fun requestWithToolFallback(
        provider: UserProvider,
        apiKey: String,
        model: String,
        messages: List<ApiMessage>,
        includeTools: Boolean
    ): ProviderTurn {
        if (!includeTools) return request(provider, apiKey, model, messages, includeTools = false)
        return try {
            request(provider, apiKey, model, messages, includeTools = true)
        } catch (exception: ProviderHttpException) {
            val detail = exception.message.orEmpty().lowercase(Locale.ROOT)
            val unsupportedTools = exception.statusCode in TOOL_FALLBACK_STATUS_CODES &&
                (detail.contains("tool") || detail.contains("function"))
            if (!unsupportedTools) throw exception
            request(provider, apiKey, model, messages, includeTools = false)
        }
    }

    private fun request(
        provider: UserProvider,
        apiKey: String,
        model: String,
        messages: List<ApiMessage>,
        includeTools: Boolean
    ): ProviderTurn {
        val requestUrl = URL(endpoint(provider, model))
        require(requestUrl.protocol.equals("https", ignoreCase = true)) { "Provider endpoints must use HTTPS" }
        val request = buildRequest(provider.protocol, model, messages, includeTools)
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
            val responseStream = if (statusCode in 200..299) connection.inputStream else connection.errorStream
            val responseBody = responseStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (statusCode !in 200..299) {
                throw ProviderHttpException(errorMessage(responseBody, statusCode), statusCode)
            }
            return parseTurn(provider.protocol, responseBody)
        } finally {
            connection.disconnect()
        }
    }

    private fun buildRequest(
        protocol: ApiProtocol,
        model: String,
        messages: List<ApiMessage>,
        includeTools: Boolean
    ): JSONObject = when (protocol) {
        ApiProtocol.OPENAI_COMPATIBLE -> JSONObject()
            .put("model", model)
            .put("max_tokens", MAX_RESPONSE_TOKENS)
            .put("messages", openAiMessages(messages, includeTools))
            .apply {
                if (includeTools) {
                    put("tools", JSONArray().apply {
                        SkillTools.definitions.forEach { definition ->
                            put(
                                JSONObject()
                                    .put("type", "function")
                                    .put(
                                        "function",
                                        JSONObject()
                                            .put("name", definition.name)
                                            .put("description", definition.description)
                                            .put("parameters", definition.parameters)
                                    )
                            )
                        }
                    })
                    put("tool_choice", "auto")
                }
            }

        ApiProtocol.ANTHROPIC -> JSONObject()
            .put("model", model)
            .put("max_tokens", MAX_RESPONSE_TOKENS)
            .put("messages", anthropicMessages(messages))
            .apply {
                if (includeTools) {
                    put("system", SkillTools.SYSTEM_INSTRUCTION)
                    put("tools", JSONArray().apply {
                        SkillTools.definitions.forEach { definition ->
                            put(
                                JSONObject()
                                    .put("name", definition.name)
                                    .put("description", definition.description)
                                    .put("input_schema", definition.parameters)
                            )
                        }
                    })
                }
            }

        ApiProtocol.GEMINI -> JSONObject()
            .put("generationConfig", JSONObject().put("maxOutputTokens", MAX_RESPONSE_TOKENS))
            .put("contents", geminiMessages(messages))
            .apply {
                if (includeTools) {
                    put(
                        "systemInstruction",
                        JSONObject().put("parts", JSONArray().put(JSONObject().put("text", SkillTools.SYSTEM_INSTRUCTION)))
                    )
                    put("tools", JSONArray().put(
                        JSONObject().put("functionDeclarations", JSONArray().apply {
                            SkillTools.definitions.forEach { definition ->
                                put(
                                    JSONObject()
                                        .put("name", definition.name)
                                        .put("description", definition.description)
                                        .put("parameters", definition.parameters)
                                )
                            }
                        })
                    ))
                }
            }
    }

    private fun openAiMessages(messages: List<ApiMessage>, includeTools: Boolean): JSONArray = JSONArray().apply {
        if (includeTools) {
            put(JSONObject().put("role", "system").put("content", SkillTools.SYSTEM_INSTRUCTION))
        }
        messages.forEach { message ->
            when (message.role) {
                ApiRole.USER -> put(
                    JSONObject().put("role", "user").put("content", message.content)
                )
                ApiRole.ASSISTANT -> put(
                    JSONObject()
                        .put("role", "assistant")
                        .put("content", message.content)
                        .apply {
                            if (message.toolCalls.isNotEmpty()) {
                                put("tool_calls", JSONArray().apply {
                                    message.toolCalls.forEach { call ->
                                        put(
                                            JSONObject()
                                                .put("id", call.id)
                                                .put("type", "function")
                                                .put(
                                                    "function",
                                                    JSONObject()
                                                        .put("name", call.name)
                                                        .put("arguments", call.arguments.toString())
                                                )
                                        )
                                    }
                                })
                            }
                        }
                )
                ApiRole.TOOL -> put(
                    JSONObject()
                        .put("role", "tool")
                        .put("tool_call_id", message.toolCallId)
                        .put("content", message.content)
                )
            }
        }
    }

    private fun anthropicMessages(messages: List<ApiMessage>): JSONArray = JSONArray().apply {
        var index = 0
        while (index < messages.size) {
            val message = messages[index]
            when (message.role) {
                ApiRole.USER -> put(JSONObject().put("role", "user").put("content", message.content))
                ApiRole.ASSISTANT -> {
                    if (message.toolCalls.isEmpty()) {
                        put(JSONObject().put("role", "assistant").put("content", message.content))
                    } else {
                        put(
                            JSONObject().put("role", "assistant").put("content", JSONArray().apply {
                                if (message.content.isNotBlank()) {
                                    put(JSONObject().put("type", "text").put("text", message.content))
                                }
                                message.toolCalls.forEach { call ->
                                    put(
                                        JSONObject()
                                            .put("type", "tool_use")
                                            .put("id", call.id)
                                            .put("name", call.name)
                                            .put("input", call.arguments)
                                    )
                                }
                            })
                        )
                    }
                }
                ApiRole.TOOL -> {
                    val results = JSONArray()
                    while (index < messages.size && messages[index].role == ApiRole.TOOL) {
                        val toolMessage = messages[index]
                        results.put(
                            JSONObject()
                                .put("type", "tool_result")
                                .put("tool_use_id", toolMessage.toolCallId)
                                .put("content", toolMessage.content)
                        )
                        index += 1
                    }
                    put(JSONObject().put("role", "user").put("content", results))
                    continue
                }
            }
            index += 1
        }
    }

    private fun geminiMessages(messages: List<ApiMessage>): JSONArray = JSONArray().apply {
        var index = 0
        while (index < messages.size) {
            val message = messages[index]
            if (message.role == ApiRole.TOOL) {
                val parts = JSONArray()
                while (index < messages.size && messages[index].role == ApiRole.TOOL) {
                    val toolMessage = messages[index]
                    val response = runCatching { JSONObject(toolMessage.content) }.getOrElse {
                        JSONObject().put("result", toolMessage.content)
                    }
                    parts.put(
                        JSONObject().put(
                            "functionResponse",
                            JSONObject().put("name", toolMessage.toolName).put("response", response)
                        )
                    )
                    index += 1
                }
                put(JSONObject().put("role", "user").put("parts", parts))
                continue
            }

            val parts = JSONArray()
            if (message.content.isNotBlank()) parts.put(JSONObject().put("text", message.content))
            message.toolCalls.forEach { call ->
                parts.put(
                    JSONObject().put(
                        "functionCall",
                        JSONObject().put("name", call.name).put("args", call.arguments)
                    )
                )
            }
            put(
                JSONObject()
                    .put("role", if (message.role == ApiRole.USER) "user" else "model")
                    .put("parts", parts)
            )
            index += 1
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
            ApiProtocol.ANTHROPIC -> if (baseUrl.endsWith("/messages")) baseUrl else "$baseUrl/messages"
            ApiProtocol.GEMINI -> if (baseUrl.contains("{model}")) {
                baseUrl.replace("{model}", Uri.encode(model))
            } else {
                "$baseUrl/models/${Uri.encode(model)}:generateContent"
            }
        }
    }

    private fun setProviderHeaders(connection: HttpURLConnection, protocol: ApiProtocol, apiKey: String?) {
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

    private fun parseTurn(protocol: ApiProtocol, body: String): ProviderTurn {
        val response = JSONObject(body)
        return when (protocol) {
            ApiProtocol.OPENAI_COMPATIBLE -> {
                val message = response.getJSONArray("choices").getJSONObject(0).getJSONObject("message")
                val calls = message.optJSONArray("tool_calls")?.let { json ->
                    (0 until json.length()).mapNotNull { index ->
                        val call = json.optJSONObject(index) ?: return@mapNotNull null
                        val function = call.optJSONObject("function") ?: return@mapNotNull null
                        ProviderToolCall(
                            id = call.optString("id").ifBlank { "call-$index" },
                            name = function.getString("name"),
                            arguments = parseArguments(function.optString("arguments"))
                        )
                    }
                }.orEmpty()
                val text = if (message.isNull("content")) "" else message.optString("content")
                ProviderTurn(text, calls)
            }
            ApiProtocol.ANTHROPIC -> {
                val content = response.getJSONArray("content")
                val text = mutableListOf<String>()
                val calls = mutableListOf<ProviderToolCall>()
                (0 until content.length()).forEach { index ->
                    val block = content.getJSONObject(index)
                    when (block.optString("type")) {
                        "text" -> block.optString("text").takeIf(String::isNotBlank)?.let { text += it }
                        "tool_use" -> calls += ProviderToolCall(
                            id = block.getString("id"),
                            name = block.getString("name"),
                            arguments = block.optJSONObject("input") ?: JSONObject()
                        )
                    }
                }
                ProviderTurn(text.joinToString("\n"), calls)
            }
            ApiProtocol.GEMINI -> {
                val parts = response.getJSONArray("candidates")
                    .getJSONObject(0).getJSONObject("content").getJSONArray("parts")
                val text = mutableListOf<String>()
                val calls = mutableListOf<ProviderToolCall>()
                (0 until parts.length()).forEach { index ->
                    val part = parts.getJSONObject(index)
                    if (!part.optBoolean("thought", false)) {
                        part.optString("text").takeIf(String::isNotBlank)?.let { text += it }
                    }
                    part.optJSONObject("functionCall")?.let { call ->
                        calls += ProviderToolCall(
                            id = call.optString("id").ifBlank { "gemini-$index-${call.getString("name")}" },
                            name = call.getString("name"),
                            arguments = call.optJSONObject("args") ?: JSONObject()
                        )
                    }
                }
                ProviderTurn(text.joinToString("\n"), calls)
            }
        }
    }

    private fun parseArguments(raw: String): JSONObject =
        if (raw.isBlank()) JSONObject() else runCatching { JSONObject(raw) }.getOrElse { JSONObject() }

    private fun errorMessage(body: String, statusCode: Int): String {
        val providerMessage = runCatching {
            val error = JSONObject(body).optJSONObject("error")
            error?.optString("message")?.takeIf(String::isNotBlank)
                ?: error?.optString("status")?.takeIf(String::isNotBlank)
        }.getOrNull()
        return providerMessage?.take(MAX_ERROR_MESSAGE_LENGTH)
            ?: "The provider request failed with status $statusCode"
    }

    private enum class ApiRole { USER, ASSISTANT, TOOL }

    private data class ApiMessage(
        val role: ApiRole,
        val content: String,
        val toolCalls: List<ProviderToolCall> = emptyList(),
        val toolCallId: String = "",
        val toolName: String = ""
    )

    private data class ProviderTurn(val text: String, val toolCalls: List<ProviderToolCall>)
    private data class TurnOutcome(val turn: ProviderTurn, val apiKeyId: String)
    private data class ModelPage(val models: List<String>, val nextCursor: String?)
    private class ProviderHttpException(message: String, val statusCode: Int) : IOException(message)

    private val TOOL_FALLBACK_STATUS_CODES = setOf(400, 404, 409, 422)
    private const val CONNECT_TIMEOUT_MILLIS = 20_000
    private const val READ_TIMEOUT_MILLIS = 90_000
    private const val MAX_RESPONSE_TOKENS = 2048
    private const val MAX_ERROR_MESSAGE_LENGTH = 500
    private const val MAX_MODEL_PAGES = 100
    private const val MAX_TOOL_ROUNDS = 6
    private const val ANTHROPIC_API_VERSION = "2023-06-01"
}
