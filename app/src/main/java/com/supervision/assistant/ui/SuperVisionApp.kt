package com.supervision.assistant.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.supervision.assistant.data.ChatConversation
import com.supervision.assistant.data.ChatMessage
import com.supervision.assistant.data.LegacyEncryptedApiKeyStore
import com.supervision.assistant.data.EncryptedConversationStore
import com.supervision.assistant.data.EncryptedProviderSettingsStore
import com.supervision.assistant.data.MessageRole
import com.supervision.assistant.data.ModelChoice
import com.supervision.assistant.data.ModelFetchStatus
import com.supervision.assistant.data.ProviderChatClient
import com.supervision.assistant.data.ProviderSettings
import com.supervision.assistant.data.SkillRepository
import com.supervision.assistant.data.SkillToolExecutor
import com.supervision.assistant.data.UserModel
import com.supervision.assistant.data.UserSkill
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

private enum class AppDestination {
    ASSISTANT,
    SETTINGS
}

@Composable
fun SuperVisionApp() {
    val context = LocalContext.current.applicationContext
    val legacyApiKeyStore = remember { LegacyEncryptedApiKeyStore(context) }
    val providerSettingsStore = remember { EncryptedProviderSettingsStore(context) }
    val conversationStore = remember { EncryptedConversationStore(context) }
    val skillRepository = remember { SkillRepository(context) }
    val skillToolExecutor = remember { SkillToolExecutor(skillRepository) }
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val providerSettingsWrites = remember { Channel<ProviderSettings>(Channel.CONFLATED) }
    val providerSettingsState = remember { mutableStateOf(ProviderSettings()) }
    val conversationHistoryLoaded = remember { CompletableDeferred<Unit>() }
    val providerSettingsLoaded = remember { CompletableDeferred<Unit>() }
    val skillLibraryLoaded = remember { CompletableDeferred<Unit>() }

    var destination by rememberSaveable { mutableStateOf(AppDestination.ASSISTANT) }
    var selectedSettingsTab by rememberSaveable { mutableStateOf(SETTINGS_PROVIDER_TAB) }
    var draft by rememberSaveable { mutableStateOf("") }
    var messages by remember { mutableStateOf(emptyList<ChatMessage>()) }
    var isSending by remember { mutableStateOf(false) }
    var conversations by remember { mutableStateOf(emptyList<ChatConversation>()) }
    var activeConversationId by remember { mutableStateOf<String?>(null) }
    var greeting by remember { mutableStateOf(greetingForCurrentTime()) }
    var canPersistConversationHistory by remember { mutableStateOf(true) }
    var canPersistProviderSettings by remember { mutableStateOf(false) }
    var isProviderSettingsLoaded by remember { mutableStateOf(false) }
    var modelFetchStatus by remember { mutableStateOf<ModelFetchStatus?>(null) }
    var skills by remember { mutableStateOf(emptyList<UserSkill>()) }
    var canPersistSkills by remember { mutableStateOf(false) }
    var isSkillsLoaded by remember { mutableStateOf(false) }

    val providerSettings by providerSettingsState

    LaunchedEffect(Unit) {
        val result = try {
            Result.success(
                withContext(Dispatchers.IO) {
                    providerSettingsStore.loadOrMigrate(legacyApiKeyStore)
                }
            )
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            Result.failure(exception)
        }
        result.onSuccess { providerSettingsState.value = it }
        canPersistProviderSettings = result.isSuccess
        isProviderSettingsLoaded = true
        providerSettingsLoaded.complete(Unit)
        if (result.isFailure) {
            snackbarHostState.showSnackbar("Saved provider settings could not be loaded")
        }
    }

    LaunchedEffect(providerSettingsWrites) {
        for (settings in providerSettingsWrites) {
            try {
                withContext(Dispatchers.IO) { providerSettingsStore.save(settings) }
            } catch (exception: CancellationException) {
                throw exception
            } catch (_: Exception) {
                canPersistProviderSettings = false
                snackbarHostState.showSnackbar("Provider settings could not be saved")
            }
        }
    }

    LaunchedEffect(Unit) {
        val result = try {
            Result.success(withContext(Dispatchers.IO) { skillRepository.load() })
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            Result.failure(exception)
        }
        result.onSuccess { skills = it }
        canPersistSkills = result.isSuccess
        isSkillsLoaded = true
        skillLibraryLoaded.complete(Unit)
        if (result.isFailure) snackbarHostState.showSnackbar("Saved skills could not be loaded")
    }

    LaunchedEffect(Unit) {
        val result = try {
            Result.success(withContext(Dispatchers.IO) { conversationStore.load() })
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            Result.failure(exception)
        }
        conversations = result.getOrDefault(emptyList())
        canPersistConversationHistory = result.isSuccess
        conversationHistoryLoaded.complete(Unit)
        if (result.isFailure) {
            snackbarHostState.showSnackbar("Chat history could not be loaded")
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(GREETING_REFRESH_INTERVAL_MILLIS)
            greeting = greetingForCurrentTime()
        }
    }

    fun updateProviderSettings(updated: ProviderSettings) {
        if (!isProviderSettingsLoaded || !canPersistProviderSettings) {
            coroutineScope.launch {
                snackbarHostState.showSnackbar("Provider settings are not ready to edit")
            }
            return
        }
        providerSettingsState.value = updated
        providerSettingsWrites.trySend(updated)
    }

    fun fetchProviderModels(providerId: String) {
        if (modelFetchStatus?.isLoading == true) return
        val settings = providerSettingsState.value
        val provider = settings.providers.firstOrNull { it.id == providerId } ?: return

        modelFetchStatus = ModelFetchStatus(providerId, isLoading = true)
        coroutineScope.launch {
            try {
                val fetched = withContext(Dispatchers.IO) {
                    ProviderChatClient.fetchModels(provider)
                }
                val currentSettings = providerSettingsState.value
                val currentProvider = currentSettings.providers.firstOrNull { it.id == providerId }
                if (currentProvider == null || currentProvider.baseUrl != provider.baseUrl ||
                    currentProvider.protocol != provider.protocol
                ) {
                    modelFetchStatus = ModelFetchStatus(
                        providerId = providerId,
                        isLoading = false,
                        message = "Provider settings changed before model loading finished. Fetch again.",
                        isError = true
                    )
                    return@launch
                }
                val existingModels = currentSettings.models.filter { it.providerId == providerId }
                val existingByName = existingModels.associateBy { it.name.trim().lowercase(Locale.ROOT) }
                val fetchedNames = fetched.models.map(String::trim)
                    .filter(String::isNotBlank)
                    .distinctBy { it.lowercase(Locale.ROOT) }
                val fetchedNameSet = fetchedNames.map { it.lowercase(Locale.ROOT) }.toSet()
                val fetchedModels = fetchedNames.map { name ->
                    val existing = existingByName[name.lowercase(Locale.ROOT)]
                    com.supervision.assistant.data.UserModel(
                        id = existing?.id ?: UUID.randomUUID().toString(),
                        providerId = providerId,
                        name = name,
                        isFavorite = existing?.isFavorite ?: false,
                        isManual = false
                    )
                }
                val manualModels = existingModels.filter {
                    it.isManual && it.name.trim().lowercase(Locale.ROOT) !in fetchedNameSet
                }
                val updatedModels = currentSettings.models.filterNot { it.providerId == providerId } +
                    fetchedModels + manualModels
                val selectedStillAvailable = updatedModels.firstOrNull {
                    it.id == currentSettings.selectedModelId && it.isFavorite
                }
                val nextSelectedModel = if (currentSettings.selectedProviderId == providerId) {
                    selectedStillAvailable?.takeIf { it.providerId == providerId }
                        ?: updatedModels.firstOrNull { it.providerId == providerId && it.isFavorite }
                } else {
                    selectedStillAvailable
                }
                updateProviderSettings(
                    currentSettings.copy(
                        providers = currentSettings.providers.map { savedProvider ->
                            if (savedProvider.id == providerId && fetched.apiKeyId.isNotBlank()) {
                                savedProvider.copy(
                                    lastSuccessfulApiKeyId = fetched.apiKeyId.takeIf { keyId ->
                                        savedProvider.apiKeys.any { it.id == keyId }
                                    } ?: savedProvider.lastSuccessfulApiKeyId
                                )
                            } else {
                                savedProvider
                            }
                        },
                        models = updatedModels,
                        selectedProviderId = nextSelectedModel?.providerId
                            ?: currentSettings.selectedProviderId,
                        selectedModelId = nextSelectedModel?.id
                            ?: currentSettings.selectedModelId.takeIf {
                                currentSettings.selectedProviderId != providerId
                            }
                    )
                )
                val unstarred = fetchedModels.count { !it.isFavorite }
                modelFetchStatus = ModelFetchStatus(
                    providerId = providerId,
                    isLoading = false,
                    message = if (unstarred > 0) {
                        "Loaded ${fetchedModels.size} models. Tick the ones you want in the chat picker."
                    } else {
                        "Loaded ${fetchedModels.size} models."
                    }
                )
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                modelFetchStatus = ModelFetchStatus(
                    providerId = providerId,
                    isLoading = false,
                    message = exception.localizedMessage
                        ?.takeIf(String::isNotBlank)
                        ?: "Could not load models. Check the endpoint and API key.",
                    isError = true
                )
            }
        }
    }

    val availableModels = remember(providerSettings.providers, providerSettings.models) {
        providerSettings.models.filter { it.isFavorite }.mapNotNull { model ->
            providerSettings.providers.firstOrNull { it.id == model.providerId }?.let { provider ->
                ModelChoice(
                    providerId = provider.id,
                    providerName = provider.name,
                    modelId = model.id,
                    modelName = model.name
                )
            }
        }
    }
    val activeProvider = providerSettings.providers.firstOrNull {
        it.id == providerSettings.selectedProviderId
    }
    val activeModel = providerSettings.models.firstOrNull {
        it.id == providerSettings.selectedModelId && it.providerId == activeProvider?.id
    }

    suspend fun persistConversation(
        updatedMessages: List<ChatMessage>,
        providerId: String,
        model: String
    ) {
        if (updatedMessages.isEmpty()) return
        val now = System.currentTimeMillis()
        val existing = conversations.firstOrNull { it.id == activeConversationId }
        val firstUserText = updatedMessages
            .firstOrNull { it.role == MessageRole.USER }
            ?.content
            ?.replace('\n', ' ')
            ?.trim()
            ?.take(MAX_TITLE_LENGTH)
            .orEmpty()
        val conversation = ChatConversation(
            id = existing?.id ?: UUID.randomUUID().toString(),
            title = firstUserText.ifEmpty { "New chat" },
            providerId = providerId,
            model = model,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
            messages = updatedMessages
        )
        activeConversationId = conversation.id
        val updated = (conversations.filterNot { it.id == conversation.id } + conversation)
            .sortedByDescending(ChatConversation::updatedAt)
        conversations = updated
        if (!canPersistConversationHistory) return
        try {
            withContext(Dispatchers.IO) { conversationStore.save(updated) }
        } catch (exception: CancellationException) {
            throw exception
        } catch (_: Exception) {
            snackbarHostState.showSnackbar("Chat history could not be saved")
        }
    }

    fun saveSkill(skill: UserSkill) {
        if (!isSkillsLoaded || !canPersistSkills || isSending) {
            coroutineScope.launch { snackbarHostState.showSnackbar("Skills are not ready to edit") }
            return
        }
        coroutineScope.launch {
            try {
                skills = withContext(Dispatchers.IO) { skillRepository.saveSkill(skill) }
            } catch (exception: Exception) {
                snackbarHostState.showSnackbar(exception.localizedMessage ?: "Skill could not be saved")
            }
        }
    }

    fun deleteSkill(skill: UserSkill) {
        if (!isSkillsLoaded || !canPersistSkills || isSending) return
        coroutineScope.launch {
            try {
                skills = withContext(Dispatchers.IO) { skillRepository.deleteSkill(skill.id) }
            } catch (exception: Exception) {
                snackbarHostState.showSnackbar(exception.localizedMessage ?: "Skill could not be deleted")
            }
        }
    }

    fun sendPrompt(prompt: String) {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isEmpty() || isSending) return
        isSending = true

        coroutineScope.launch {
            var requestProviderId: String? = null
            var requestModel: String? = null
            try {
                providerSettingsLoaded.await()
                conversationHistoryLoaded.await()
                skillLibraryLoaded.await()
                val settings = providerSettingsState.value
                val provider = settings.providers.firstOrNull { it.id == settings.selectedProviderId }
                val model = settings.models.firstOrNull {
                    it.id == settings.selectedModelId && it.providerId == provider?.id
                }
                if (provider == null) {
                    destination = AppDestination.SETTINGS
                    selectedSettingsTab = SETTINGS_PROVIDER_TAB
                    snackbarHostState.showSnackbar("Add a provider in Settings before sending a message")
                    return@launch
                }
                if (model == null) {
                    destination = AppDestination.SETTINGS
                    selectedSettingsTab = SETTINGS_MODELS_TAB
                    snackbarHostState.showSnackbar("Add or select a model in Settings before sending a message")
                    return@launch
                }
                if (provider.apiKeys.isEmpty()) {
                    destination = AppDestination.SETTINGS
                    selectedSettingsTab = SETTINGS_PROVIDER_TAB
                    snackbarHostState.showSnackbar("Add an API key for ${provider.name} in Settings")
                    return@launch
                }
                requestProviderId = provider.id
                requestModel = model.name

                val requestConversation = messages + ChatMessage(MessageRole.USER, cleanPrompt)
                messages = requestConversation
                draft = ""
                persistConversation(requestConversation, provider.id, model.name)

                val reply = withContext(Dispatchers.IO) {
                    ProviderChatClient.reply(
                        provider = provider,
                        apiKeys = provider.apiKeys,
                        model = model.name,
                        conversation = requestConversation,
                        skillToolExecutor = skillToolExecutor.takeIf { canPersistSkills }
                    )
                }
                val withReply = requestConversation + ChatMessage(MessageRole.ASSISTANT, reply.text)
                messages = withReply
                persistConversation(withReply, provider.id, model.name)

                val latestSettings = providerSettingsState.value
                updateProviderSettings(
                    latestSettings.copy(
                        providers = latestSettings.providers.map { currentProvider ->
                            if (currentProvider.id == provider.id) {
                                currentProvider.copy(lastSuccessfulApiKeyId = reply.apiKeyId)
                            } else {
                                currentProvider
                            }
                        }
                    )
                )
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                val errorMessage = exception.localizedMessage
                    ?.takeIf(String::isNotBlank)
                    ?: "The request could not be completed. Check your connection and provider settings."
                val errorMessages = messages + ChatMessage(MessageRole.ASSISTANT, errorMessage, isError = true)
                messages = errorMessages
                val providerId = requestProviderId
                val model = requestModel
                if (providerId != null && model != null) {
                    persistConversation(errorMessages, providerId, model)
                }
            } finally {
                skills = skillRepository.current()
                isSending = false
            }
        }
    }

    fun startNewConversation() {
        if (isSending) return
        messages = emptyList()
        draft = ""
        activeConversationId = null
        destination = AppDestination.ASSISTANT
    }

    fun openConversation(conversation: ChatConversation) {
        if (isSending) return
        coroutineScope.launch {
            providerSettingsLoaded.await()
            messages = conversation.messages
            draft = ""
            activeConversationId = conversation.id
            val settings = providerSettingsState.value
            val providerExists = settings.providers.any { it.id == conversation.providerId }
            val model = settings.models.firstOrNull {
                it.providerId == conversation.providerId && it.name == conversation.model
            }
            if (providerExists) {
                updateProviderSettings(
                    settings.copy(
                        selectedProviderId = conversation.providerId,
                        selectedModelId = model?.id
                    )
                )
                if (model == null) {
                    selectedSettingsTab = SETTINGS_MODELS_TAB
                    snackbarHostState.showSnackbar("This chat's model was removed. Select a model in Settings to continue.")
                }
            } else {
                updateProviderSettings(
                    settings.copy(selectedProviderId = null, selectedModelId = null)
                )
                selectedSettingsTab = SETTINGS_PROVIDER_TAB
                snackbarHostState.showSnackbar("This chat's provider was removed. Add it again in Settings to continue.")
            }
            destination = AppDestination.ASSISTANT
        }
    }

    BackHandler(enabled = drawerState.isOpen) {
        coroutineScope.launch { drawerState.close() }
    }
    BackHandler(enabled = destination == AppDestination.SETTINGS && !drawerState.isOpen) {
        destination = AppDestination.ASSISTANT
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = destination == AppDestination.ASSISTANT,
        drawerContent = {
            HistoryDrawer(
                conversations = conversations,
                activeConversationId = activeConversationId,
                onOpenConversation = { conversation ->
                    openConversation(conversation)
                    coroutineScope.launch { drawerState.close() }
                },
                onOpenSettings = {
                    destination = AppDestination.SETTINGS
                    selectedSettingsTab = SETTINGS_PROVIDER_TAB
                    coroutineScope.launch { drawerState.close() }
                }
            )
        }
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                AppTopBar(
                    destination = destination,
                    isSending = isSending,
                    onOpenDrawer = { coroutineScope.launch { drawerState.open() } },
                    onNewChat = { startNewConversation() },
                    onBack = { destination = AppDestination.ASSISTANT }
                )
            }
        ) { contentPadding ->
            when (destination) {
                AppDestination.ASSISTANT -> AssistantScreen(
                    greeting = greeting,
                    providerId = activeProvider?.id,
                    modelId = activeModel?.id,
                    providerName = activeProvider?.name.orEmpty(),
                    modelName = activeModel?.name.orEmpty(),
                    models = availableModels,
                    messages = messages,
                    draft = draft,
                    isSending = isSending,
                    onDraftChange = { draft = it },
                    onModelSelected = { choice ->
                        updateProviderSettings(
                            providerSettingsState.value.copy(
                                selectedProviderId = choice.providerId,
                                selectedModelId = choice.modelId
                            )
                        )
                    },
                    onSend = { sendPrompt(draft) },
                    onOpenSettings = {
                        destination = AppDestination.SETTINGS
                        selectedSettingsTab = SETTINGS_PROVIDER_TAB
                    },
                    contentPadding = contentPadding
                )

                AppDestination.SETTINGS -> SettingsScreen(
                    contentPadding = contentPadding,
                    settings = providerSettings,
                    initialTab = selectedSettingsTab,
                    isLoaded = isProviderSettingsLoaded,
                    canEdit = canPersistProviderSettings && isProviderSettingsLoaded,
                    modelFetchStatus = modelFetchStatus,
                    onTabSelected = { selectedSettingsTab = it },
                    onFetchModels = ::fetchProviderModels,
                    onSettingsChange = ::updateProviderSettings,
                    skills = skills,
                    canEditSkills = isSkillsLoaded && canPersistSkills && !isSending,
                    onSaveSkill = ::saveSkill,
                    onDeleteSkill = ::deleteSkill,
                    onSelectSkill = { prompt ->
                        if (!isSending) {
                            messages = emptyList()
                            activeConversationId = null
                            draft = prompt
                            destination = AppDestination.ASSISTANT
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun HistoryDrawer(
    conversations: List<ChatConversation>,
    activeConversationId: String?,
    onOpenConversation: (ChatConversation) -> Unit,
    onOpenSettings: () -> Unit
) {
    ModalDrawerSheet(
        drawerContainerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth(0.84f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp)
                .padding(top = 16.dp, bottom = 8.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BrandMark(size = 48.dp)
                Spacer(Modifier.width(14.dp))
                Text(
                    text = "Super Vision",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Text(
                text = "Chat history",
                modifier = Modifier.padding(start = 10.dp, top = 14.dp, bottom = 6.dp),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (conversations.isEmpty()) {
                Text(
                    text = "No chats yet",
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.weight(1f))
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    contentPadding = PaddingValues(bottom = 10.dp)
                ) {
                    items(conversations, key = { it.id }) { conversation ->
                        HistoryRow(
                            conversation = conversation,
                            selected = conversation.id == activeConversationId,
                            onClick = { onOpenConversation(conversation) }
                        )
                    }
                }
            }

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Settings",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                FilledTonalIconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.size(48.dp),
                    shape = CircleShape
                ) {
                    Icon(
                        imageVector = Icons.Filled.Settings,
                        contentDescription = "Open settings",
                        modifier = Modifier.size(23.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun HistoryRow(
    conversation: ChatConversation,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
            )
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Filled.ChatBubbleOutline,
            contentDescription = null,
            tint = if (selected) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(11.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = conversation.title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
            )
            Text(
                text = formatTimestamp(conversation.updatedAt),
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
    }
}

@Composable
private fun AppTopBar(
    destination: AppDestination,
    isSending: Boolean,
    onOpenDrawer: () -> Unit,
    onNewChat: () -> Unit,
    onBack: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .height(64.dp)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (destination == AppDestination.ASSISTANT) {
            FilledTonalIconButton(
                onClick = onOpenDrawer,
                modifier = Modifier.size(48.dp),
                shape = CircleShape
            ) {
                Icon(
                    imageVector = Icons.Filled.Menu,
                    contentDescription = "Open chat history and menu",
                    modifier = Modifier.size(26.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Text(
                text = "Super Vision",
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface
            )
            FilledTonalIconButton(
                onClick = onNewChat,
                enabled = !isSending,
                modifier = Modifier.size(48.dp),
                shape = CircleShape
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = "Start a new chat",
                    modifier = Modifier.size(26.dp)
                )
            }
        } else {
            FilledTonalIconButton(
                onClick = onBack,
                modifier = Modifier.size(40.dp),
                shape = CircleShape
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back to chat",
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Text(
                text = "Settings",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

private fun greetingForCurrentTime(): String {
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    return when (hour) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        in 17..20 -> "Good evening"
        else -> "Good night"
    }
}

private fun formatTimestamp(millis: Long): String {
    if (millis <= 0L) return ""
    val now = Calendar.getInstance()
    val then = Calendar.getInstance().apply { timeInMillis = millis }
    val sameDay = now.get(Calendar.YEAR) == then.get(Calendar.YEAR) &&
        now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR)
    val pattern = if (sameDay) "h:mm a" else "MMM d"
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(millis))
}

private const val MAX_TITLE_LENGTH = 60
private const val GREETING_REFRESH_INTERVAL_MILLIS = 60_000L
