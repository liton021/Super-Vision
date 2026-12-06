package com.supervision.assistant.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import com.supervision.assistant.data.AiProvider
import com.supervision.assistant.data.ChatMessage
import com.supervision.assistant.data.EncryptedApiKeyStore
import com.supervision.assistant.data.MessageRole
import com.supervision.assistant.data.ProviderChatClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class AppDestination {
    ASSISTANT,
    SKILLS,
    SETTINGS
}

@Composable
fun SuperVisionApp() {
    val context = LocalContext.current
    val apiKeyStore = remember { EncryptedApiKeyStore(context.applicationContext) }
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    var destination by rememberSaveable { mutableStateOf(AppDestination.ASSISTANT) }
    var selectedProvider by rememberSaveable { mutableStateOf(apiKeyStore.getSelectedProvider()) }
    var hasApiKey by remember(selectedProvider) {
        mutableStateOf(apiKeyStore.hasApiKey(selectedProvider))
    }
    var modelName by remember(selectedProvider) {
        mutableStateOf(apiKeyStore.getModel(selectedProvider))
    }
    var draft by rememberSaveable { mutableStateOf("") }
    var messages by remember { mutableStateOf(emptyList<ChatMessage>()) }
    var isSending by remember { mutableStateOf(false) }

    fun sendPrompt(prompt: String) {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isEmpty() || isSending) return
        if (modelName.isBlank()) {
            coroutineScope.launch {
                snackbarHostState.showSnackbar("Enter a model ID in Settings before sending")
            }
            destination = AppDestination.SETTINGS
            return
        }

        val requestProvider = selectedProvider
        val requestModel = modelName
        isSending = true

        coroutineScope.launch {
            try {
                val apiKey = withContext(Dispatchers.IO) {
                    apiKeyStore.getApiKey(requestProvider)
                }
                if (apiKey.isNullOrBlank()) {
                    destination = AppDestination.SETTINGS
                    snackbarHostState.showSnackbar(
                        "Add a ${requestProvider.displayName} API key to start chatting"
                    )
                    return@launch
                }

                val conversation = messages + ChatMessage(MessageRole.USER, cleanPrompt)
                messages = conversation
                draft = ""
                val reply = withContext(Dispatchers.IO) {
                    ProviderChatClient.reply(
                        provider = requestProvider,
                        apiKey = apiKey,
                        model = requestModel,
                        conversation = conversation
                    )
                }
                messages = messages + ChatMessage(MessageRole.ASSISTANT, reply)
            } catch (exception: Exception) {
                val message = exception.localizedMessage
                    ?.takeIf(String::isNotBlank)
                    ?: "The request could not be completed. Check your connection and provider settings."
                messages = messages + ChatMessage(MessageRole.ASSISTANT, message, isError = true)
            } finally {
                isSending = false
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = destination == AppDestination.ASSISTANT,
                    onClick = { destination = AppDestination.ASSISTANT },
                    icon = { Icon(Icons.Filled.ChatBubbleOutline, contentDescription = null) },
                    label = { Text("Assistant") }
                )
                NavigationBarItem(
                    selected = destination == AppDestination.SKILLS,
                    onClick = { destination = AppDestination.SKILLS },
                    icon = { Icon(Icons.Filled.AutoAwesome, contentDescription = null) },
                    label = { Text("Skills") }
                )
                NavigationBarItem(
                    selected = destination == AppDestination.SETTINGS,
                    onClick = { destination = AppDestination.SETTINGS },
                    icon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                    label = { Text("Settings") }
                )
            }
        }
    ) { contentPadding ->
        when (destination) {
            AppDestination.ASSISTANT -> AssistantScreen(
                provider = selectedProvider,
                modelName = modelName,
                hasApiKey = hasApiKey,
                messages = messages,
                draft = draft,
                isSending = isSending,
                onDraftChange = { draft = it },
                onOpenSettings = { destination = AppDestination.SETTINGS },
                onOpenSkills = { destination = AppDestination.SKILLS },
                onNewConversation = {
                    if (!isSending) messages = emptyList()
                    if (!isSending) draft = ""
                },
                onSend = { sendPrompt(draft) },
                contentPadding = contentPadding
            )

            AppDestination.SKILLS -> SkillsScreen(
                contentPadding = contentPadding,
                onSelectSkill = { prompt ->
                    draft = prompt
                    destination = AppDestination.ASSISTANT
                }
            )

            AppDestination.SETTINGS -> SettingsScreen(
                contentPadding = contentPadding,
                provider = selectedProvider,
                modelName = modelName,
                hasApiKey = hasApiKey,
                onProviderSelected = { provider ->
                    selectedProvider = provider
                    apiKeyStore.saveSelectedProvider(provider)
                },
                onModelChanged = { model ->
                    modelName = model
                    apiKeyStore.saveModel(selectedProvider, model)
                },
                onSaveApiKey = { apiKey ->
                    try {
                        apiKeyStore.saveApiKey(selectedProvider, apiKey.trim())
                        hasApiKey = true
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar("${selectedProvider.displayName} key saved on this device")
                        }
                        true
                    } catch (exception: Exception) {
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar(
                                exception.localizedMessage ?: "The API key could not be saved"
                            )
                        }
                        false
                    }
                },
                onRemoveApiKey = {
                    apiKeyStore.removeApiKey(selectedProvider)
                    hasApiKey = false
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar("API key removed")
                    }
                }
            )
        }
    }
}
