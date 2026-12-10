package com.supervision.assistant.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.supervision.assistant.data.ApiProtocol
import com.supervision.assistant.data.ModelFetchStatus
import com.supervision.assistant.data.ProviderApiKey
import com.supervision.assistant.data.ProviderSettings
import com.supervision.assistant.data.UserModel
import com.supervision.assistant.data.UserProvider
import com.supervision.assistant.data.UserSkill
import java.net.URI
import java.util.UUID

const val SETTINGS_PROVIDER_TAB = 0
const val SETTINGS_MODELS_TAB = 1

private val SETTINGS_TABS = listOf("Provider", "Models", "Skills", "Tools")

@Composable
fun SettingsScreen(
    contentPadding: PaddingValues,
    settings: ProviderSettings,
    initialTab: Int,
    isLoaded: Boolean,
    canEdit: Boolean,
    modelFetchStatus: ModelFetchStatus?,
    onTabSelected: (Int) -> Unit,
    onFetchModels: (String) -> Unit,
    onSettingsChange: (ProviderSettings) -> Unit,
    skills: List<UserSkill>,
    canEditSkills: Boolean,
    onSaveSkill: (UserSkill) -> Unit,
    onDeleteSkill: (UserSkill) -> Unit,
    onSelectSkill: (String) -> Unit
) {
    var selectedTab by rememberSaveable { mutableStateOf(initialTab.coerceIn(0, SETTINGS_TABS.lastIndex)) }

    LaunchedEffect(initialTab) {
        selectedTab = initialTab.coerceIn(0, SETTINGS_TABS.lastIndex)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding)
            .navigationBarsPadding()
    ) {
        TabRow(selectedTabIndex = selectedTab) {
            SETTINGS_TABS.forEachIndexed { index, title ->
                Tab(
                    selected = selectedTab == index,
                    onClick = {
                        selectedTab = index
                        onTabSelected(index)
                    },
                    text = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                )
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (selectedTab) {
                0 -> ProviderTab(settings, canEdit, onSettingsChange)
                1 -> ModelsTab(settings, canEdit, modelFetchStatus, onFetchModels, onSettingsChange)
                2 -> SkillsScreen(
                    skills = skills,
                    canEdit = canEditSkills,
                    onSelectSkill = onSelectSkill,
                    onSaveSkill = onSaveSkill,
                    onDeleteSkill = onDeleteSkill
                )
                else -> ToolsTab()
            }
            if (!isLoaded) {
                Text(
                    text = "Loading saved settings…",
                    modifier = Modifier.align(Alignment.TopCenter).padding(20.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else if (!canEdit) {
                Surface(
                    modifier = Modifier.align(Alignment.TopCenter).padding(12.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        text = "Saved settings could not be opened. Editing is disabled to protect your keys.",
                        modifier = Modifier.padding(12.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun ProviderTab(
    settings: ProviderSettings,
    canEdit: Boolean,
    onSettingsChange: (ProviderSettings) -> Unit
) {
    var showProviderDialog by remember { mutableStateOf(false) }
    var editingProvider by remember { mutableStateOf<UserProvider?>(null) }
    var deletingProvider by remember { mutableStateOf<UserProvider?>(null) }
    var addingKeyToProvider by remember { mutableStateOf<UserProvider?>(null) }
    var deletingKey by remember { mutableStateOf<Pair<String, ProviderApiKey>?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Your providers",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Add an API endpoint and one or more keys.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Button(
                    onClick = { showProviderDialog = true },
                    enabled = canEdit,
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Add")
                }
            }
        }

        if (settings.providers.isEmpty()) {
            item {
                EmptySettingsCard(
                    title = "No providers added",
                    body = "Add a provider endpoint and your API keys to start chatting."
                )
            }
        } else {
            items(settings.providers, key = UserProvider::id) { provider ->
                ProviderCard(
                    provider = provider,
                    selected = settings.selectedProviderId == provider.id,
                    canEdit = canEdit,
                    onSelect = {
                        val selectedModel = settings.models.firstOrNull {
                            it.id == settings.selectedModelId && it.providerId == provider.id && it.isFavorite
                        } ?: settings.models.firstOrNull { it.providerId == provider.id && it.isFavorite }
                        onSettingsChange(
                            settings.copy(
                                selectedProviderId = provider.id,
                                selectedModelId = selectedModel?.id
                            )
                        )
                    },
                    onEdit = { editingProvider = provider },
                    onDelete = { deletingProvider = provider },
                    onAddKey = { addingKeyToProvider = provider },
                    onDeleteKey = { key -> deletingKey = provider.id to key }
                )
            }
        }
    }

    if (showProviderDialog || editingProvider != null) {
        ProviderDialog(
            existing = editingProvider,
            onDismiss = {
                showProviderDialog = false
                editingProvider = null
            },
            onSave = { provider ->
                val updatedProviders = if (editingProvider == null) {
                    settings.providers + provider
                } else {
                    settings.providers.map { if (it.id == provider.id) provider else it }
                }
                onSettingsChange(
                    settings.copy(
                        providers = updatedProviders,
                        selectedProviderId = settings.selectedProviderId ?: provider.id
                    )
                )
                showProviderDialog = false
                editingProvider = null
            }
        )
    }

    addingKeyToProvider?.let { provider ->
        ApiKeyDialog(
            providerName = provider.name,
            nextKeyNumber = provider.apiKeys.size + 1,
            onDismiss = { addingKeyToProvider = null },
            onSave = { label, value ->
                val updatedProviders = settings.providers.map { current ->
                    if (current.id == provider.id) {
                        current.copy(
                            apiKeys = current.apiKeys + ProviderApiKey(
                                id = UUID.randomUUID().toString(),
                                label = label,
                                value = value
                            )
                        )
                    } else {
                        current
                    }
                }
                onSettingsChange(settings.copy(providers = updatedProviders))
                addingKeyToProvider = null
            }
        )
    }

    deletingProvider?.let { provider ->
        AlertDialog(
            onDismissRequest = { deletingProvider = null },
            title = { Text("Remove ${provider.name}?") },
            text = { Text("This also removes its saved keys and models from this device.") },
            confirmButton = {
                TextButton(onClick = {
                    val remainingProviders = settings.providers.filterNot { it.id == provider.id }
                    val remainingModels = settings.models.filterNot { it.providerId == provider.id }
                    val nextProviderId = if (settings.selectedProviderId == provider.id) {
                        remainingProviders.firstOrNull()?.id
                    } else {
                        settings.selectedProviderId
                    }
                    val nextModelId = settings.selectedModelId
                        ?.takeIf { id -> remainingModels.any { it.id == id } }
                        ?: remainingModels.firstOrNull { it.providerId == nextProviderId }?.id
                    onSettingsChange(
                        settings.copy(
                            providers = remainingProviders,
                            models = remainingModels,
                            selectedProviderId = nextProviderId,
                            selectedModelId = nextModelId
                        )
                    )
                    deletingProvider = null
                }) { Text("Remove") }
            },
            dismissButton = {
                TextButton(onClick = { deletingProvider = null }) { Text("Cancel") }
            }
        )
    }

    deletingKey?.let { (providerId, key) ->
        AlertDialog(
            onDismissRequest = { deletingKey = null },
            title = { Text("Remove API key?") },
            text = { Text("${key.label} will be deleted from this device.") },
            confirmButton = {
                TextButton(onClick = {
                    val updatedProviders = settings.providers.map { provider ->
                        if (provider.id == providerId) {
                            provider.copy(
                                apiKeys = provider.apiKeys.filterNot { it.id == key.id },
                                lastSuccessfulApiKeyId = provider.lastSuccessfulApiKeyId
                                    .takeUnless { it == key.id }
                            )
                        } else {
                            provider
                        }
                    }
                    onSettingsChange(settings.copy(providers = updatedProviders))
                    deletingKey = null
                }) { Text("Remove") }
            },
            dismissButton = {
                TextButton(onClick = { deletingKey = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ProviderCard(
    provider: UserProvider,
    selected: Boolean,
    canEdit: Boolean,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onAddKey: () -> Unit,
    onDeleteKey: (ProviderApiKey) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
                    .padding(start = 4.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = provider.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = provider.protocol.displayName,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                RadioButton(selected = selected, onClick = null, enabled = canEdit)
                IconButton(onClick = onEdit, enabled = canEdit) {
                    Icon(Icons.Filled.Edit, contentDescription = "Edit ${provider.name}")
                }
                IconButton(onClick = onDelete, enabled = canEdit) {
                    Icon(Icons.Filled.DeleteOutline, contentDescription = "Remove ${provider.name}")
                }
            }
            Text(
                text = provider.baseUrl,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "API keys (${provider.apiKeys.size})",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium
                )
                TextButton(onClick = onAddKey, enabled = canEdit) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Add key")
                }
            }
            if (provider.apiKeys.isEmpty()) {
                Text(
                    text = "Add a key before chatting. Public model lists can load without one.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                provider.apiKeys.forEach { key ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Key,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = key.label,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = "Encrypted",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        IconButton(onClick = { onDeleteKey(key) }, enabled = canEdit) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = "Remove ${key.label}")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProviderDialog(
    existing: UserProvider?,
    onDismiss: () -> Unit,
    onSave: (UserProvider) -> Unit
) {
    var name by remember(existing?.id) { mutableStateOf(existing?.name.orEmpty()) }
    var baseUrl by remember(existing?.id) { mutableStateOf(existing?.baseUrl.orEmpty()) }
    var protocol by remember(existing?.id) { mutableStateOf(existing?.protocol ?: ApiProtocol.OPENAI_COMPATIBLE) }
    val normalizedUrl = normalizeHttpsBaseUrl(baseUrl)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add provider" else "Edit provider") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Provider name") }
                )
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("HTTPS base URL") },
                    placeholder = { Text("https://api.example.com/v1") },
                    supportingText = { Text("Use the API's base URL. Super Vision adds the request path.") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
                )
                Text("API format", style = MaterialTheme.typography.labelLarge)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ApiProtocol.entries.forEach { option ->
                        FilterChip(
                            selected = protocol == option,
                            onClick = { protocol = option },
                            label = { Text(option.displayName) },
                            leadingIcon = if (protocol == option) {
                                {
                                    Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                            } else {
                                null
                            }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && normalizedUrl != null,
                onClick = {
                    val url = normalizedUrl ?: return@TextButton
                    onSave(
                        UserProvider(
                            id = existing?.id ?: UUID.randomUUID().toString(),
                            name = name.trim(),
                            baseUrl = url,
                            protocol = protocol,
                            apiKeys = existing?.apiKeys.orEmpty(),
                            lastSuccessfulApiKeyId = existing?.lastSuccessfulApiKeyId
                        )
                    )
                }
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun ApiKeyDialog(
    providerName: String,
    nextKeyNumber: Int,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var label by remember { mutableStateOf("API key $nextKeyNumber") }
    var value by remember { mutableStateOf("") }
    var keyVisible by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add key for $providerName") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Key label") }
                )
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("API key") },
                    visualTransformation = if (keyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { keyVisible = !keyVisible }) {
                            Icon(
                                imageVector = if (keyVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = if (keyVisible) "Hide API key" else "Show API key"
                            )
                        }
                    }
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = label.isNotBlank() && value.isNotBlank(),
                onClick = { onSave(label.trim(), value.trim()) }
            ) { Text("Save key") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun ModelsTab(
    settings: ProviderSettings,
    canEdit: Boolean,
    fetchStatus: ModelFetchStatus?,
    onFetchModels: (String) -> Unit,
    onSettingsChange: (ProviderSettings) -> Unit
) {
    var filteredProviderId by rememberSaveable {
        mutableStateOf(settings.selectedProviderId ?: settings.providers.firstOrNull()?.id)
    }
    var showAddModel by remember { mutableStateOf(false) }
    var modelToDelete by remember { mutableStateOf<UserModel?>(null) }
    var modelQuery by rememberSaveable { mutableStateOf("") }
    val provider = settings.providers.firstOrNull { it.id == filteredProviderId }
        ?: settings.providers.firstOrNull()
    val providerModels = settings.models.filter { it.providerId == provider?.id }
    val visibleModels = providerModels.filter { model ->
        modelQuery.isBlank() || model.name.contains(modelQuery.trim(), ignoreCase = true)
    }
    val currentFetchStatus = fetchStatus?.takeIf { it.providerId == provider?.id }

    val providerIds = settings.providers.map(UserProvider::id)
    LaunchedEffect(settings.selectedProviderId, providerIds) {
        if (filteredProviderId == null || providerIds.none { it == filteredProviderId }) {
            filteredProviderId = settings.selectedProviderId
                ?.takeIf { selectedId -> providerIds.any { it == selectedId } }
                ?: providerIds.firstOrNull()
        }
    }

    LaunchedEffect(provider?.id) {
        modelQuery = ""
    }

    LaunchedEffect(provider?.id, fetchStatus?.providerId) {
        if (provider != null && providerModels.none { !it.isManual } && fetchStatus?.providerId != provider.id) {
            onFetchModels(provider.id)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Your models", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(
                    "Add model IDs available through your provider.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (settings.providers.isEmpty()) {
            item { EmptySettingsCard("Add a provider first", "Provider connections are managed in the Provider tab.") }
        } else {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    settings.providers.forEach { option ->
                        FilterChip(
                            selected = option.id == provider?.id,
                            onClick = { filteredProviderId = option.id },
                            enabled = fetchStatus?.isLoading != true,
                            label = { Text(option.name) },
                            leadingIcon = if (option.id == provider?.id) {
                                { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else {
                                null
                            }
                        )
                    }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = provider?.name.orEmpty(),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = { provider?.id?.let(onFetchModels) },
                            enabled = canEdit && fetchStatus?.isLoading != true
                        ) {
                            if (currentFetchStatus?.isLoading == true) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(17.dp))
                            }
                            Spacer(Modifier.width(5.dp))
                            Text(if (providerModels.any { !it.isManual }) "Refresh" else "Fetch")
                        }
                        Button(onClick = { showAddModel = true }, enabled = canEdit, shape = RoundedCornerShape(14.dp)) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Add ID")
                        }
                    }
                }
            }
            currentFetchStatus?.message?.let { message ->
                item {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (currentFetchStatus.isError) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (providerModels.isEmpty()) {
                item {
                    EmptySettingsCard(
                        title = when {
                            currentFetchStatus?.isLoading == true -> "Fetching models"
                            currentFetchStatus?.isError == true -> "Could not load models"
                            else -> "No models loaded"
                        },
                        body = when {
                            currentFetchStatus?.isLoading == true -> "Reading the model list from ${provider?.name}."
                            provider?.apiKeys.isNullOrEmpty() -> "Tap Fetch to read the model list from ${provider?.name}."
                            else -> "Fetch available model IDs or add one manually."
                        }
                    )
                }
            } else {
                item {
                    OutlinedTextField(
                        value = modelQuery,
                        onValueChange = { modelQuery = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Search models") },
                        placeholder = { Text("Find a model ID to mark") },
                        leadingIcon = {
                            Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(20.dp))
                        },
                        shape = RoundedCornerShape(14.dp)
                    )
                }
                item {
                    Text(
                        text = "Mark the models you want in the chat picker. Showing ${visibleModels.size} of ${providerModels.size}.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (visibleModels.isEmpty()) {
                    item {
                        EmptySettingsCard(
                            title = "No matching models",
                            body = "Try a different search for ${provider?.name}."
                        )
                    }
                }
                items(visibleModels, key = UserModel::id) { model ->
                    ModelRow(
                        model = model,
                        selected = settings.selectedModelId == model.id,
                        canEdit = canEdit,
                        onSelect = {
                            if (model.isFavorite) {
                                onSettingsChange(settings.copy(selectedProviderId = model.providerId, selectedModelId = model.id))
                            }
                        },
                        onFavoriteChange = { isFavorite ->
                            val updatedModels = settings.models.map { current ->
                                if (current.id == model.id) current.copy(isFavorite = isFavorite) else current
                            }
                            val currentSelection = updatedModels.firstOrNull {
                                it.id == settings.selectedModelId && it.isFavorite
                            }
                            val selectedModel = when {
                                !isFavorite && settings.selectedModelId == model.id ->
                                    updatedModels.firstOrNull { it.providerId == model.providerId && it.isFavorite }
                                currentSelection != null -> currentSelection
                                isFavorite -> updatedModels.firstOrNull { it.id == model.id }
                                else -> null
                            }
                            onSettingsChange(
                                settings.copy(
                                    models = updatedModels,
                                    selectedProviderId = selectedModel?.providerId ?: settings.selectedProviderId,
                                    selectedModelId = selectedModel?.id
                                )
                            )
                        },
                        onDelete = { modelToDelete = model }
                    )
                }
            }
        }
    }

    if (showAddModel && provider != null) {
        AddModelDialog(
            providerName = provider.name,
            existingNames = providerModels.map(UserModel::name),
            onDismiss = { showAddModel = false },
            onSave = { modelName ->
                val model = UserModel(
                    id = UUID.randomUUID().toString(),
                    providerId = provider.id,
                    name = modelName,
                    isFavorite = true,
                    isManual = true
                )
                onSettingsChange(
                    settings.copy(
                        models = settings.models + model,
                        selectedProviderId = provider.id,
                        selectedModelId = model.id
                    )
                )
                showAddModel = false
            }
        )
    }

    modelToDelete?.let { model ->
        AlertDialog(
            onDismissRequest = { modelToDelete = null },
            title = { Text("Remove ${model.name}?") },
            text = { Text("This model will be removed from your saved model list.") },
            confirmButton = {
                TextButton(onClick = {
                    val remaining = settings.models.filterNot { it.id == model.id }
                    val nextModel = if (settings.selectedModelId == model.id) {
                        remaining.firstOrNull { it.isFavorite }
                    } else {
                        remaining.firstOrNull { it.id == settings.selectedModelId && it.isFavorite }
                    }
                    onSettingsChange(
                        settings.copy(
                            models = remaining,
                            selectedProviderId = nextModel?.providerId ?: settings.selectedProviderId,
                            selectedModelId = nextModel?.id
                        )
                    )
                    modelToDelete = null
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { modelToDelete = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun ModelRow(
    model: UserModel,
    selected: Boolean,
    canEdit: Boolean,
    onSelect: () -> Unit,
    onFavoriteChange: (Boolean) -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadioButton(
                selected = selected,
                onClick = onSelect,
                enabled = canEdit && model.isFavorite
            )
            Text(
                text = model.name,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Checkbox(
                checked = model.isFavorite,
                onCheckedChange = onFavoriteChange,
                enabled = canEdit,
                modifier = Modifier.semantics {
                    contentDescription = "Show ${model.name} in chat model picker"
                }
            )
            IconButton(onClick = onDelete, enabled = canEdit) {
                Icon(Icons.Filled.DeleteOutline, contentDescription = "Remove ${model.name}")
            }
        }
    }
}

@Composable
private fun AddModelDialog(
    providerName: String,
    existingNames: List<String>,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    val duplicate = existingNames.any { it.equals(name.trim(), ignoreCase = true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add model for $providerName") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Model ID") },
                supportingText = if (duplicate) {{ Text("This model is already in your list.") }} else null
            )
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && !duplicate,
                onClick = { onSave(name.trim()) }
            ) { Text("Add model") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun ToolsTab() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 22.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text("Tools", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Text(
            "Built-in skill tools are available when your provider and model support function calling.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))
        Text("read_skills", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Text("Read saved skill names, descriptions, and content.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("create_skill", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Text("Create a skill with all three required fields.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("edit_skill", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Text("Edit an existing skill by its ID.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun EmptySettingsCard(title: String, body: String) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun normalizeHttpsBaseUrl(value: String): String? {
    val url = value.trim().trimEnd('/')
    val uri = runCatching { URI(url) }.getOrNull() ?: return null
    val validHttpsEndpoint = uri.scheme.equals("https", ignoreCase = true) &&
        !uri.host.isNullOrBlank() &&
        uri.userInfo == null &&
        uri.query == null &&
        uri.fragment == null
    return url.takeIf { validHttpsEndpoint }
}
