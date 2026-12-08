package com.pocketllm.app.ui.history

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pocketllm.app.AppContainer
import com.pocketllm.app.data.db.ConversationEntity
import com.pocketllm.app.data.db.ConversationSummary
import com.pocketllm.app.data.export.ConversationExporter
import com.pocketllm.app.data.export.ExportConversation
import com.pocketllm.app.data.export.ExportMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class HistoryViewModel(private val c: AppContainer) : ViewModel() {
    private val dao = c.database.conversations()

    val query = MutableStateFlow("")

    val conversations: StateFlow<List<ConversationSummary>> = query
        .debounce(200)
        .flatMapLatest { q -> if (q.isBlank()) dao.observeSummaries() else dao.searchSummaries(q.trim()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    fun open(id: Long) = c.chat.openConversation(id)

    fun rename(id: Long, title: String) = viewModelScope.launch { dao.rename(id, title.trim()) }

    fun delete(id: Long) = viewModelScope.launch { c.chat.deleteConversation(id) }

    fun deleteAll() = viewModelScope.launch { c.chat.deleteAllConversations() }

    private suspend fun export(conv: ConversationEntity): ExportConversation {
        val msgs = c.database.messages().list(conv.id)
            .filter { it.content.isNotBlank() }
            .map { ExportMessage(it.role, it.content, it.createdAt, it.modelName) }
        return ExportConversation(conv.title, conv.createdAt, conv.updatedAt, msgs)
    }

    fun exportMarkdown(context: Context, id: Long, uri: Uri) = viewModelScope.launch {
        val conv = dao.get(id) ?: return@launch
        val text = ConversationExporter.toMarkdown(export(conv))
        write(context, uri, text)
    }

    fun exportAll(context: Context, uri: Uri) = viewModelScope.launch {
        val all = dao.all().map { export(it) }
        write(context, uri, ConversationExporter.toJson(all))
    }

    private suspend fun write(context: Context, uri: Uri, text: String) {
        val ok = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                    ?: error("Could not open destination")
            }.isSuccess
        }
        _messages.tryEmit(if (ok) "Exported" else "Export failed")
    }

    suspend fun titleOf(id: Long): String = dao.get(id)?.title ?: "conversation"
}
