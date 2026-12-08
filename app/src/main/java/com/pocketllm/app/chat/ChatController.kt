package com.pocketllm.app.chat

import android.util.Log
import com.pocketllm.app.data.db.ConversationEntity
import com.pocketllm.app.data.db.MessageEntity
import com.pocketllm.app.data.db.MessageStatus
import com.pocketllm.app.data.db.PocketDatabase
import com.pocketllm.app.data.settings.SettingsRepository
import com.pocketllm.app.inference.ChatFormat
import com.pocketllm.app.inference.ChatTurn
import com.pocketllm.app.inference.InferenceEngine
import com.pocketllm.app.inference.ModelState
import com.pocketllm.app.inference.Role
import com.pocketllm.app.inference.StopReason
import com.pocketllm.app.models.ModelRepository
import com.pocketllm.app.system.DeviceMonitor
import com.pocketllm.app.util.Format
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class StreamingMessage(
    val conversationId: Long,
    val messageId: Long,
    val text: String,
    val phase: Phase,
) {
    enum class Phase { READING_PROMPT, GENERATING }
}

/**
 * Application-scoped owner of chat generation. Lives outside any screen so a reply keeps
 * streaming (and is saved) while the user switches tabs. All text shown as an assistant
 * reply comes from the native engine; nothing is synthesised here.
 */
class ChatController(
    private val scope: CoroutineScope,
    private val db: PocketDatabase,
    private val engine: InferenceEngine,
    private val settings: SettingsRepository,
    private val models: ModelRepository,
    private val device: DeviceMonitor,
) {
    private val conversations = db.conversations()
    private val messages = db.messages()

    private val _streaming = MutableStateFlow<StreamingMessage?>(null)
    val streaming: StateFlow<StreamingMessage?> = _streaming.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events.asSharedFlow()

    /** Conversation shown on the Chat tab; null = a fresh, unsaved chat. */
    private val _activeConversation = MutableStateFlow<Long?>(null)
    val activeConversation: StateFlow<Long?> = _activeConversation.asStateFlow()

    private var job: Job? = null

    @Volatile
    private var stoppedForHeat = false

    init {
        scope.launch {
            device.thermalStatus.collect { status ->
                if (status >= DeviceMonitor.THERMAL_SEVERE && _streaming.value != null &&
                    settings.current().stopWhenHot
                ) {
                    stoppedForHeat = true
                    engine.stop()
                }
            }
        }
    }

    fun openConversation(id: Long?) { _activeConversation.value = id }

    fun newChat() { _activeConversation.value = null }

    val isBusy: Boolean get() = _streaming.value != null

    fun send(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || isBusy) return
        val loaded = engine.loadedInfo
        if (loaded == null) {
            _events.tryEmit("Load a model first: open Models and tap Load, or download one.")
            return
        }
        scope.launch {
            val now = System.currentTimeMillis()
            val convId = _activeConversation.value ?: conversations.insert(
                ConversationEntity(title = Format.conversationTitle(trimmed), createdAt = now, updatedAt = now, modelId = loaded.modelId)
            ).also { _activeConversation.value = it }
            messages.insert(MessageEntity(conversationId = convId, role = Role.USER.wire, content = trimmed, createdAt = now))
            startReply(convId)
        }
    }

    fun stop() {
        engine.stop()
    }

    /** Replaces the last assistant reply with a new generation. */
    fun regenerate(conversationId: Long) {
        if (isBusy) return
        scope.launch {
            val list = messages.list(conversationId)
            val lastUser = list.lastOrNull { it.role == Role.USER.wire } ?: return@launch
            messages.deleteAfter(conversationId, lastUser.id)
            startReply(conversationId)
        }
    }

    /** Edits a previous user message, discards everything after it and answers again. */
    fun editAndResend(messageId: Long, newText: String) {
        val trimmed = newText.trim()
        if (trimmed.isEmpty() || isBusy) return
        scope.launch {
            val msg = messages.get(messageId) ?: return@launch
            if (msg.role != Role.USER.wire) return@launch
            messages.updateContent(messageId, trimmed)
            messages.deleteAfter(msg.conversationId, messageId)
            startReply(msg.conversationId)
        }
    }

    private suspend fun startReply(conversationId: Long) {
        val info = engine.loadedInfo
        if (info == null) {
            _events.tryEmit("No model is loaded.")
            return
        }
        if (device.currentThermalStatus() >= DeviceMonitor.THERMAL_SEVERE && settings.current().stopWhenHot) {
            _events.tryEmit("Your phone is too hot (${DeviceMonitor.thermalLabel(device.currentThermalStatus())}). " +
                "Let it cool down before generating.")
            return
        }
        val assistantId = messages.insert(
            MessageEntity(
                conversationId = conversationId, role = Role.ASSISTANT.wire, content = "",
                createdAt = System.currentTimeMillis(), status = MessageStatus.STREAMING, modelName = info.displayName,
            )
        )
        _streaming.value = StreamingMessage(conversationId, assistantId, "", StreamingMessage.Phase.READING_PROMPT)
        job = scope.launch { runGeneration(conversationId, assistantId) }
    }

    private suspend fun runGeneration(conversationId: Long, assistantId: Long) {
        val info = engine.loadedInfo ?: return finishWithError(assistantId, "No model is loaded.")
        val cfg = settings.current()
        val modelRow = models.get(info.modelId)
        val params = cfg.generationParams(modelRow?.maxTokensOverride, modelRow?.temperatureOverride)
        stoppedForHeat = false

        val history = messages.list(conversationId)
            .filter { it.id != assistantId && it.status != MessageStatus.ERROR && it.content.isNotBlank() }
            .map { m ->
                val role = Role.fromWire(m.role)
                ChatTurn(role, if (role == Role.ASSISTANT) ChatFormat.stripReasoning(m.content) else m.content)
            }
        val system = cfg.systemPrompt.trim().takeIf { it.isNotEmpty() }?.let { ChatTurn(Role.SYSTEM, it) }

        val text = StringBuilder()
        var lastSave = System.currentTimeMillis()
        try {
            val prompt = engine.withSession { h ->
                val reserve = minOf(params.maxTokens, info.contextLength / 2)
                val budget = info.contextLength - reserve
                val fitted = ChatFormat.fitHistory(system, history, budget) { turns ->
                    engine.countTokensLocked(h, engine.buildPromptLocked(h, turns, info.family, cfg.thinkingEnabled))
                }
                engine.buildPromptLocked(h, fitted, info.family, cfg.thinkingEnabled)
            }
            val stats = engine.generate(prompt, params) { chunk ->
                val snapshot: String
                synchronized(text) { text.append(chunk); snapshot = text.toString() }
                _streaming.value = StreamingMessage(conversationId, assistantId, snapshot, StreamingMessage.Phase.GENERATING)
                val now = System.currentTimeMillis()
                if (now - lastSave > 2000) {
                    lastSave = now
                    scope.launch { messages.updateContent(assistantId, snapshot) }
                }
            }
            val final = synchronized(text) { text.toString() }
            val reason = if (stoppedForHeat) "Stopped because the phone is overheating" else stats.stopReason.label
            withContext(NonCancellable) {
                val current = messages.get(assistantId) ?: return@withContext
                messages.update(
                    current.copy(
                        content = final,
                        status = if (stats.stopReason == StopReason.USER) MessageStatus.STOPPED else MessageStatus.COMPLETE,
                        promptTokens = stats.promptTokens,
                        generatedTokens = stats.generatedTokens,
                        tokensPerSecond = stats.generationTokensPerSecond,
                        stopReason = reason,
                    )
                )
                conversations.touch(conversationId, System.currentTimeMillis(), info.modelId)
                models.markUsed(info.modelId)
            }
            if (stats.stopReason == StopReason.CONTEXT_FULL) {
                _events.tryEmit("The context window is full. Start a new chat or increase the context length in Settings.")
            }
        } catch (e: CancellationException) {
            withContext(NonCancellable) {
                val current = messages.get(assistantId)
                if (current != null) {
                    messages.update(current.copy(content = synchronized(text) { text.toString() },
                        status = MessageStatus.STOPPED, stopReason = "Stopped"))
                }
            }
            throw e
        } catch (e: Throwable) {
            Log.e(TAG, "Generation failed", e)
            finishWithError(assistantId, InferenceEngine.friendlyError(e), synchronized(text) { text.toString() })
            if (engine.state.value !is ModelState.Loaded) _events.tryEmit("The model was unloaded.")
        } finally {
            _streaming.value = null
        }
    }

    private suspend fun finishWithError(assistantId: Long, message: String, partial: String = "") {
        withContext(NonCancellable) {
            val current = messages.get(assistantId) ?: return@withContext
            messages.update(current.copy(content = partial, status = MessageStatus.ERROR, errorMessage = message))
        }
        _streaming.value = null
        _events.tryEmit(message)
    }

    /** Stops generation and waits for it to finish (used before unloading or switching models). */
    suspend fun stopAndJoin() {
        engine.stop()
        job?.join()
    }

    suspend fun deleteConversation(id: Long) {
        if (_streaming.value?.conversationId == id) stopAndJoin()
        conversations.delete(id)
        if (_activeConversation.value == id) _activeConversation.value = null
    }

    suspend fun deleteAllConversations() {
        stopAndJoin()
        conversations.deleteAll()
        _activeConversation.value = null
    }

    companion object {
        private const val TAG = "ChatController"
    }
}
