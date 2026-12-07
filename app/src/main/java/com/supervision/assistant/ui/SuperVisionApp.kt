package com.supervision.assistant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.supervision.assistant.data.AiProvider
import com.supervision.assistant.data.ChatMessage
import com.supervision.assistant.data.EncryptedApiKeyStore
import com.supervision.assistant.data.MessageRole
import com.supervision.assistant.data.ModelChoice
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

    val availableModels = remember(selectedProvider, modelName) {
        AiProvider.entries.flatMap { provider ->
            (listOf(apiKeyStore.getModel(provider)) + provider.suggestedModels)
                .distinct()
                .map { model -> ModelChoice(provider, model) }
        }
    }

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
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            AppTopBar(
                destination = destination,
                hasMessages = messages.isNotEmpty(),
                isSending = isSending,
                onNavigate = { destination = it },
                onNewConversation = {
                    if (!isSending) {
                        messages = emptyList()
                        draft = ""
                    }
                }
            )
        }
    ) { contentPadding ->
        when (destination) {
            AppDestination.ASSISTANT -> AssistantScreen(
                provider = selectedProvider,
                modelName = modelName,
                models = availableModels,
                hasApiKey = hasApiKey,
                messages = messages,
                draft = draft,
                isSending = isSending,
                onDraftChange = { draft = it },
                onModelSelected = { choice ->
                    selectedProvider = choice.provider
                    apiKeyStore.saveSelectedProvider(choice.provider)
                    modelName = choice.model
                    apiKeyStore.saveModel(choice.provider, choice.model)
                },
                onOpenSettings = { destination = AppDestination.SETTINGS },
                onOpenSkills = { destination = AppDestination.SKILLS },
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
                    modelName = apiKeyStore.getModel(provider)
                },
                onModelChanged = { model ->
                    modelName = model
                    apiKeyStore.saveModel(selectedProvider, model)
                },
                onUseSuggestedModel = { model ->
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

@Composable
private fun AppTopBar(
    destination: AppDestination,
    hasMessages: Boolean,
    isSending: Boolean,
    onNavigate: (AppDestination) -> Unit,
    onNewConversation: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .padding(start = 20.dp, end = 10.dp, top = 10.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = { onNavigate(AppDestination.ASSISTANT) }) {
            BrandMark()
        }
        Spacer(Modifier.width(6.dp))
        Text(
            text = "Super Vision",
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (destination == AppDestination.ASSISTANT && hasMessages) {
            IconButton(onClick = onNewConversation, enabled = !isSending) {
                Icon(Icons.Filled.Add, contentDescription = "New conversation")
            }
        }
        TopBarAction(
            destination = AppDestination.SKILLS,
            current = destination,
            icon = Icons.Filled.AutoAwesome,
            label = "Skills",
            onNavigate = onNavigate
        )
        TopBarAction(
            destination = AppDestination.SETTINGS,
            current = destination,
            icon = Icons.Filled.Settings,
            label = "Settings",
            onNavigate = onNavigate
        )
    }
}

@Composable
private fun TopBarAction(
    destination: AppDestination,
    current: AppDestination,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onNavigate: (AppDestination) -> Unit
) {
    val selected = destination == current
    IconButton(
        onClick = { onNavigate(destination) },
        modifier = Modifier
            .padding(start = 2.dp)
            .size(48.dp)
            .clip(CircleShape)
            .background(
                if (selected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    androidx.compose.ui.graphics.Color.Transparent
                }
            )
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.size(21.dp)
        )
    }
}
