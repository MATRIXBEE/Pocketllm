package com.pocketllm.app.ui.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pocketllm.app.AppContainer
import com.pocketllm.app.chat.StreamingMessage
import com.pocketllm.app.data.db.ConversationEntity
import com.pocketllm.app.data.db.MessageEntity
import com.pocketllm.app.data.db.ModelEntity
import com.pocketllm.app.data.settings.AppSettings
import com.pocketllm.app.inference.ModelState
import com.pocketllm.app.models.MemoryCheck
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel(private val c: AppContainer) : ViewModel() {

    val modelState: StateFlow<ModelState> = c.engine.state
    val streaming: StateFlow<StreamingMessage?> = c.chat.streaming
    val activeConversation: StateFlow<Long?> = c.chat.activeConversation
    val events: Flow<String> = c.chat.events

    val installed: StateFlow<List<ModelEntity>> =
        c.models.installed.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val settings: StateFlow<AppSettings> =
        c.settings.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    val messages: StateFlow<List<MessageEntity>> = activeConversation
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else c.database.messages().observe(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val conversation: StateFlow<ConversationEntity?> = activeConversation
        .flatMapLatest { id -> if (id == null) flowOf(null) else c.database.conversations().observe(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun send(text: String) = c.chat.send(text)
    fun stop() = c.chat.stop()
    fun newChat() = c.chat.newChat()
    fun regenerate() { activeConversation.value?.let { c.chat.regenerate(it) } }
    fun edit(messageId: Long, text: String) = c.chat.editAndResend(messageId, text)

    suspend fun memoryCheck(model: ModelEntity): MemoryCheck = c.loader.memoryCheck(model)
    fun load(model: ModelEntity) = c.loader.load(model)
    fun unload() = c.loader.unload()
    fun cancelLoading() = c.engine.cancelLoading()

    fun setThinking(enabled: Boolean) {
        viewModelScope.launch { c.settings.update { it.copy(thinkingEnabled = enabled) } }
    }
}
