package com.pocketllm.app.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pocketllm.app.chat.StreamingMessage
import com.pocketllm.app.data.db.MessageEntity
import com.pocketllm.app.data.db.MessageStatus
import com.pocketllm.app.data.db.ModelEntity
import com.pocketllm.app.inference.ChatFormat
import com.pocketllm.app.inference.ModelFamily
import com.pocketllm.app.inference.ModelState
import com.pocketllm.app.inference.Role
import com.pocketllm.app.models.MemoryCheck
import com.pocketllm.app.models.MemoryEstimator
import com.pocketllm.app.ui.appViewModel
import com.pocketllm.app.ui.components.StatusDot
import com.pocketllm.app.ui.components.TextInputDialog
import com.pocketllm.app.ui.markdown.MarkdownView
import com.pocketllm.app.ui.theme.Danger
import com.pocketllm.app.ui.theme.Success
import com.pocketllm.app.ui.theme.Warning
import com.pocketllm.app.util.Format
import kotlinx.coroutines.launch

private val Suggestions = listOf(
    "Explain how a rainbow forms",
    "Write a short poem about monsoon rain",
    "Give me a 3-day study plan for exams",
    "Write a Kotlin function to reverse a string",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(onOpenModels: () -> Unit) {
    val vm = appViewModel { ChatViewModel(it) }
    val modelState by vm.modelState.collectAsStateWithLifecycle()
    val streaming by vm.streaming.collectAsStateWithLifecycle()
    val messages by vm.messages.collectAsStateWithLifecycle()
    val conversation by vm.conversation.collectAsStateWithLifecycle()
    val installed by vm.installed.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()

    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.events.collect { snackbar.showSnackbar(it) } }

    var showModelSheet by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<MessageEntity?>(null) }
    var draft by rememberSaveable { mutableStateOf("") }

    val loaded = (modelState as? ModelState.Loaded)?.info
    val busy = streaming != null

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {
                    Column(Modifier.clickable { showModelSheet = true }) {
                        Text(
                            conversation?.title ?: "New chat",
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        ModelStatusLine(modelState)
                    }
                },
                actions = {
                    IconButton(onClick = { showModelSheet = true }) {
                        Icon(Icons.Outlined.SwapHoriz, contentDescription = "Switch model")
                    }
                    IconButton(onClick = { vm.newChat(); draft = "" }, enabled = !busy) {
                        Icon(Icons.Outlined.Add, contentDescription = "New chat")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding(),
        ) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (messages.isEmpty()) {
                    EmptyChat(
                        modelState = modelState,
                        installed = installed,
                        onOpenModels = onOpenModels,
                        onLoad = { vm.load(it) },
                        onCancelLoad = vm::cancelLoading,
                        onSuggestion = { vm.send(it) },
                    )
                } else {
                    MessageList(
                        messages = messages,
                        streaming = streaming,
                        busy = busy,
                        onRegenerate = vm::regenerate,
                        onEdit = { editing = it },
                    )
                }
            }
            if (loaded?.family == ModelFamily.QWEN3) {
                ThinkingToggle(checked = settings.thinkingEnabled, enabled = !busy, onChange = vm::setThinking)
            }
            Composer(
                value = draft,
                onValueChange = { draft = it },
                enabled = loaded != null,
                busy = busy,
                placeholder = when {
                    loaded != null -> "Message ${loaded.displayName}"
                    modelState is ModelState.Loading -> "Loading model…"
                    else -> "Load a model to start chatting"
                },
                onSend = { vm.send(draft); draft = "" },
                onStop = vm::stop,
            )
        }
    }

    if (showModelSheet) {
        ModelSwitcherSheet(
            installed = installed,
            state = modelState,
            busy = busy,
            onDismiss = { showModelSheet = false },
            onLoad = { vm.load(it); showModelSheet = false },
            onUnload = { vm.unload(); showModelSheet = false },
            onManage = { showModelSheet = false; onOpenModels() },
            memoryCheck = vm::memoryCheck,
        )
    }

    editing?.let { msg ->
        TextInputDialog(
            title = "Edit message",
            initial = msg.content,
            confirmLabel = "Send",
            singleLine = false,
            onConfirm = { vm.edit(msg.id, it) },
            onDismiss = { editing = null },
        )
    }
}

@Composable
private fun ModelStatusLine(state: ModelState) {
    val (color, text) = when (state) {
        is ModelState.Loaded -> Success to "${state.info.displayName} · on-device"
        is ModelState.Loading -> Warning to "Loading ${state.displayName} ${(state.progress * 100).toInt()}%"
        is ModelState.Failed -> Danger to "Load failed"
        ModelState.NotLoaded -> MaterialTheme.colorScheme.onSurfaceVariant to "No model loaded"
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        StatusDot(color)
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun MessageList(
    messages: List<MessageEntity>,
    streaming: StreamingMessage?,
    busy: Boolean,
    onRegenerate: () -> Unit,
    onEdit: (MessageEntity) -> Unit,
) {
    val listState = rememberLazyListState()
    val reversed = remember(messages) { messages.asReversed() }
    val lastAssistantId = remember(messages) { messages.lastOrNull { it.role == Role.ASSISTANT.wire }?.id }
    LaunchedEffect(messages.size) { if (messages.isNotEmpty()) listState.animateScrollToItem(0) }

    // reverseLayout keeps the newest message pinned to the bottom while it streams.
    LazyColumn(
        state = listState,
        reverseLayout = true,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        items(reversed, key = { it.id }) { msg ->
            val live = streaming?.takeIf { it.messageId == msg.id }
            if (msg.role == Role.USER.wire) {
                UserMessage(msg, canEdit = !busy, onEdit = { onEdit(msg) })
            } else {
                AssistantMessage(
                    msg = msg,
                    liveText = live?.text,
                    livePhase = live?.phase,
                    canRegenerate = !busy && msg.id == lastAssistantId,
                    onRegenerate = onRegenerate,
                )
            }
        }
    }
}

@Composable
private fun UserMessage(msg: MessageEntity, canEdit: Boolean, onEdit: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp),
            modifier = Modifier.widthIn(max = 320.dp),
        ) {
            Text(
                msg.content,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
        Row {
            SmallAction(Icons.Outlined.ContentCopy, "Copy") { clipboard.setText(AnnotatedString(msg.content)) }
            if (canEdit) SmallAction(Icons.Outlined.Edit, "Edit and resend", onEdit)
        }
    }
}

@Composable
private fun AssistantMessage(
    msg: MessageEntity,
    liveText: String?,
    livePhase: StreamingMessage.Phase?,
    canRegenerate: Boolean,
    onRegenerate: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    val text = liveText ?: msg.content
    val split = remember(text) { ChatFormat.split(text) }
    val isLive = liveText != null || msg.status == MessageStatus.STREAMING

    Row(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .padding(top = 2.dp)
                .size(28.dp)
                .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).animateContentSize()) {
            if (split.reasoning != null) {
                ReasoningBlock(split.reasoning, complete = split.reasoningComplete)
                Spacer(Modifier.height(8.dp))
            }
            when {
                split.answer.isNotEmpty() -> MarkdownView(split.answer)
                isLive && split.reasoning == null -> TypingIndicator(
                    if (livePhase == StreamingMessage.Phase.GENERATING) "Writing…" else "Reading your message…"
                )
                isLive -> TypingIndicator("Thinking…")
            }
            if (msg.status == MessageStatus.ERROR) {
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.ErrorOutline, contentDescription = null, tint = Danger, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(msg.errorMessage ?: "Generation failed", style = MaterialTheme.typography.bodySmall, color = Danger)
                }
            }
            if (!isLive) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SmallAction(Icons.Outlined.ContentCopy, "Copy") {
                        clipboard.setText(AnnotatedString(split.answer.ifEmpty { text }))
                    }
                    if (canRegenerate) SmallAction(Icons.Outlined.Refresh, "Regenerate", onRegenerate)
                    Spacer(Modifier.width(4.dp))
                    val meta = buildList {
                        if (msg.status == MessageStatus.STOPPED) add(msg.stopReason ?: "Stopped")
                        msg.tokensPerSecond?.takeIf { it > 0 }?.let { add(Format.tokensPerSecond(it)) }
                        msg.generatedTokens?.let { add("$it tokens") }
                    }.joinToString(" · ")
                    if (meta.isNotEmpty()) {
                        Text(meta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun ReasoningBlock(reasoning: String, complete: Boolean) {
    var expanded by rememberSaveable { mutableStateOf(!complete) }
    Column(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp))
            .clickable { expanded = !expanded }
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Psychology, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (complete) "Reasoning" else "Reasoning…", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, contentDescription = null, modifier = Modifier.size(18.dp))
        }
        AnimatedVisibility(expanded) {
            Text(
                reasoning,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun TypingIndicator(label: String) {
    val t = rememberInfiniteTransition(label = "typing")
    val alpha by t.animateFloat(0.3f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "alpha")
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
        repeat(3) {
            Box(Modifier.padding(end = 4.dp).size(7.dp).background(MaterialTheme.colorScheme.primary.copy(alpha = alpha), CircleShape))
        }
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SmallAction(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(36.dp)) {
        Icon(icon, contentDescription = description, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ThinkingToggle(checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Psychology, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            if (checked) "Thinking mode on (slower, more careful)" else "Thinking mode off",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled, modifier = Modifier.padding(vertical = 0.dp))
    }
}

@Composable
private fun Composer(
    value: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean,
    busy: Boolean,
    placeholder: String,
    onSend: () -> Unit,
    onStop: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(start = 4.dp, end = 8.dp, top = 4.dp, bottom = 4.dp)) {
            TextField(
                value = value,
                onValueChange = onValueChange,
                enabled = enabled,
                placeholder = { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                maxLines = 6,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    disabledContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent,
                ),
                modifier = Modifier.weight(1f),
            )
            if (busy) {
                FilledIconButton(
                    onClick = onStop,
                    modifier = Modifier.padding(bottom = 6.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = MaterialTheme.colorScheme.onSurface),
                ) {
                    Icon(Icons.Filled.Stop, contentDescription = "Stop generating", tint = MaterialTheme.colorScheme.surface)
                }
            } else {
                FilledIconButton(
                    onClick = onSend,
                    enabled = enabled && value.isNotBlank(),
                    modifier = Modifier.padding(bottom = 6.dp),
                ) {
                    Icon(Icons.Filled.ArrowUpward, contentDescription = "Send")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmptyChat(
    modelState: ModelState,
    installed: List<ModelEntity>,
    onOpenModels: () -> Unit,
    onLoad: (ModelEntity) -> Unit,
    onCancelLoad: () -> Unit,
    onSuggestion: (String) -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier.size(64.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
        }
        Spacer(Modifier.height(20.dp))
        when (modelState) {
            is ModelState.Loaded -> {
                Text("How can I help?", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.WifiOff, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "${modelState.info.displayName} runs on this phone. Works offline.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(24.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Suggestions.forEach { s ->
                        AssistChip(
                            onClick = { onSuggestion(s) },
                            label = { Text(s) },
                            colors = AssistChipDefaults.assistChipColors(containerColor = MaterialTheme.colorScheme.surface),
                        )
                    }
                }
            }
            is ModelState.Loading -> {
                Text("Loading ${modelState.displayName}", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                LinearProgressIndicator(progress = { modelState.progress }, modifier = Modifier.fillMaxWidth(0.7f))
                Spacer(Modifier.height(8.dp))
                Text("${(modelState.progress * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = onCancelLoad) { Text("Cancel") }
            }
            is ModelState.Failed, ModelState.NotLoaded -> {
                if (modelState is ModelState.Failed) {
                    Text(modelState.message, style = MaterialTheme.typography.bodyMedium, color = Danger, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(16.dp))
                }
                if (installed.isEmpty()) {
                    Text("No model on this phone yet", style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Download a model once (Wi-Fi recommended), then chat completely offline. " +
                            "Qwen3 1.7B is the recommended start.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(20.dp))
                    Button(onClick = onOpenModels) { Text("Browse models") }
                } else {
                    Text("Load a model to start", style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(16.dp))
                    installed.take(3).forEach { m ->
                        OutlinedButton(onClick = { onLoad(m) }, modifier = Modifier.fillMaxWidth(0.85f).padding(vertical = 4.dp)) {
                            Icon(Icons.Outlined.Memory, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Load ${m.displayName}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    TextButton(onClick = onOpenModels) { Text("Manage models") }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelSwitcherSheet(
    installed: List<ModelEntity>,
    state: ModelState,
    busy: Boolean,
    onDismiss: () -> Unit,
    onLoad: (ModelEntity) -> Unit,
    onUnload: () -> Unit,
    onManage: () -> Unit,
    memoryCheck: suspend (ModelEntity) -> MemoryCheck,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var warn by remember { mutableStateOf<Pair<ModelEntity, MemoryCheck>?>(null) }
    val loadedId = (state as? ModelState.Loaded)?.info?.modelId

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text("Models on this phone", style = MaterialTheme.typography.titleLarge)
            Text(
                "Only one model is kept in memory. Switching stops the current reply and frees the old model first.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
            )
            if (installed.isEmpty()) {
                Text("No models installed.", style = MaterialTheme.typography.bodyMedium)
            }
            installed.forEach { m ->
                val isLoaded = m.id == loadedId
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !isLoaded) {
                            scope.launch {
                                val check = memoryCheck(m)
                                if (check.risk == MemoryEstimator.Risk.TOO_LARGE) warn = m to check else onLoad(m)
                            }
                        }
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusDot(if (isLoaded) Success else MaterialTheme.colorScheme.outline)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(m.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                        Text(
                            listOfNotNull(m.quantization, Format.bytes(m.sizeBytes)).joinToString(" · "),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (isLoaded) {
                        TextButton(onClick = onUnload) { Text("Unload") }
                    } else {
                        Text("Load", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            if (busy) {
                Text(
                    "A reply is being generated. Loading another model will stop it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Warning,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            TextButton(onClick = onManage, modifier = Modifier.padding(top = 8.dp)) { Text("Download or import models") }
        }
    }

    warn?.let { (m, check) ->
        MemoryWarningDialog(m.displayName, check, onConfirm = { onLoad(m) }, onDismiss = { warn = null })
    }
}

@Composable
fun MemoryWarningDialog(name: String, check: MemoryCheck, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Not enough free memory") },
        text = {
            Text(
                "$name needs about ${Format.bytes(check.requiredBytes)} with a ${check.contextLength}-token context, " +
                    "but only ${Format.bytes(check.availableBytes)} is free right now. Android may close PocketLLM " +
                    "or the load may fail. Close other apps or lower the context length in Settings."
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(); onDismiss() }) { Text("Load anyway", color = Danger) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    )
}
