package com.supervision.assistant.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mikepenz.markdown.m3.Markdown
import com.mikepenz.markdown.m3.markdownColor
import com.mikepenz.markdown.model.markdownAnimations
import com.supervision.assistant.data.ChatMessage
import com.supervision.assistant.data.MessageRole
import com.supervision.assistant.data.ModelChoice

@Composable
fun AssistantScreen(
    modifier: Modifier = Modifier,
    greeting: String,
    providerId: String?,
    modelId: String?,
    providerName: String,
    modelName: String,
    models: List<ModelChoice>,
    messages: List<ChatMessage>,
    draft: String,
    isSending: Boolean,
    onDraftChange: (String) -> Unit,
    onModelSelected: (ModelChoice) -> Unit,
    onSend: () -> Unit,
    onOpenSettings: () -> Unit,
    contentPadding: PaddingValues
) {
    var showModelSheet by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(contentPadding)
            .background(MaterialTheme.colorScheme.background)
    ) {
        if (messages.isEmpty()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 30.dp),
                horizontalAlignment = Alignment.Start,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = greeting,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "What's on your vibe right now?",
                    style = MaterialTheme.typography.displaySmall.copy(lineHeight = 42.sp),
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Start,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
        } else {
            val conversationListState = rememberLazyListState()
            LaunchedEffect(messages.size, isSending) {
                val lastIndex = messages.lastIndex + if (isSending) 1 else 0
                if (lastIndex >= 0) conversationListState.animateScrollToItem(lastIndex)
            }
            LazyColumn(
                state = conversationListState,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 22.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                itemsIndexed(messages) { _, message ->
                    ConversationMessage(message)
                }
                if (isSending) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.Start,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "Thinking",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        PromptComposer(
            draft = draft,
            modelName = modelName,
            providerName = providerName,
            isSending = isSending,
            onDraftChange = onDraftChange,
            onOpenModels = { showModelSheet = true },
            onSend = onSend
        )
    }

    if (showModelSheet) {
        ModelSheet(
            currentProviderId = providerId,
            currentModelId = modelId,
            models = models,
            onModelSelected = onModelSelected,
            onOpenSettings = onOpenSettings,
            onDismiss = { showModelSheet = false }
        )
    }
}

@Composable
fun BrandMark(modifier: Modifier = Modifier, size: Dp = 42.dp) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.34f))
            .background(MaterialTheme.colorScheme.primary),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Filled.AutoAwesome,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(size * 0.48f)
        )
    }
}

@Composable
private fun PromptComposer(
    draft: String,
    modelName: String,
    providerName: String,
    isSending: Boolean,
    onDraftChange: (String) -> Unit,
    onOpenModels: () -> Unit,
    onSend: () -> Unit
) {
    var promptFocused by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val modelActionDescription = if (providerName.isBlank()) {
        "Choose a provider and model in Settings"
    } else {
        "Choose a model from ${providerName}. Current model ${modelName.ifBlank { "none selected" }}"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.background)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = colors.surface,
            border = BorderStroke(
                width = if (promptFocused) 2.dp else 1.dp,
                color = if (promptFocused) colors.primary else colors.outlineVariant
            )
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = onDraftChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { promptFocused = it.isFocused },
                    placeholder = { Text("Ask anything") },
                    minLines = 2,
                    maxLines = 5,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedBorderColor = Color.Transparent,
                        focusedBorderColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedContainerColor = Color.Transparent
                    )
                )
                HorizontalDivider(color = colors.outlineVariant)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onOpenModels,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(colors.primary),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Tune,
                                contentDescription = modelActionDescription,
                                tint = colors.onPrimary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    FilledIconButton(
                        onClick = onSend,
                        enabled = draft.isNotBlank() && !isSending,
                        modifier = Modifier.size(48.dp),
                        shape = CircleShape
                    ) {
                        if (isSending) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = colors.onPrimary
                            )
                        } else {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = "Send message",
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModelSheet(
    currentProviderId: String?,
    currentModelId: String?,
    models: List<ModelChoice>,
    onModelSelected: (ModelChoice) -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp)
                .padding(bottom = 16.dp)
        ) {
            Text(
                text = "Choose a model",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(5.dp))
            Text(
                text = "Select the provider and model for this chat.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            if (models.isEmpty()) {
                Text(
                    text = "Mark a model as a favorite in Settings > Models to show it here.",
                    modifier = Modifier.padding(vertical = 12.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextButton(onClick = {
                    onDismiss()
                    onOpenSettings()
                }) {
                    Text("Open Settings")
                }
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    contentPadding = PaddingValues(bottom = 8.dp)
                ) {
                    models.groupBy { it.providerId }.forEach { (providerId, choices) ->
                        item(key = "provider-$providerId") {
                            Text(
                                text = choices.firstOrNull()?.providerName.orEmpty(),
                                modifier = Modifier.padding(start = 4.dp, top = 14.dp, bottom = 5.dp),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        items(
                            items = choices,
                            key = { it.modelId }
                        ) { choice ->
                            val selected = choice.providerId == currentProviderId && choice.modelId == currentModelId
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        if (selected) MaterialTheme.colorScheme.primaryContainer
                                        else Color.Transparent
                                    )
                                    .selectable(
                                        selected = selected,
                                        role = Role.RadioButton,
                                        onClick = {
                                            onModelSelected(choice)
                                            onDismiss()
                                        }
                                    )
                                    .padding(horizontal = 14.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = choice.modelName,
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConversationMessage(message: ChatMessage) {
    if (message.role == MessageRole.ASSISTANT && !message.isError) {
        val scheme = MaterialTheme.colorScheme
        val codeBackground = if (scheme.background == Color.Black) {
            Color(0xFF202020)
        } else {
            Color(0xFFF1F1F1)
        }
        Markdown(
            content = message.content,
            modifier = Modifier.fillMaxWidth(),
            colors = markdownColor(
                text = scheme.onBackground,
                codeText = scheme.onBackground,
                inlineCodeText = scheme.onBackground,
                linkText = scheme.onBackground,
                codeBackground = codeBackground,
                inlineCodeBackground = codeBackground,
                dividerColor = scheme.outlineVariant,
                tableText = scheme.onBackground,
                tableBackground = codeBackground
            ),
            animations = markdownAnimations(animateTextSize = { this })
        )
        return
    }

    val isUser = message.role == MessageRole.USER
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(if (isUser) 0.88f else 1f),
            shape = RoundedCornerShape(18.dp),
            color = if (isUser) scheme.primary else scheme.surface,
            border = if (isUser) null else BorderStroke(1.dp, scheme.outlineVariant)
        ) {
            Text(
                text = message.content,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
                style = MaterialTheme.typography.bodyLarge,
                color = if (isUser) scheme.onPrimary else scheme.onSurface
            )
        }
    }
}
