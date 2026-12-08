package com.pocketllm.app.ui.history

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pocketllm.app.data.db.ConversationSummary
import com.pocketllm.app.ui.appViewModel
import com.pocketllm.app.ui.components.ConfirmDialog
import com.pocketllm.app.ui.components.EmptyState
import com.pocketllm.app.ui.components.PocketScaffold
import com.pocketllm.app.ui.components.SectionCard
import com.pocketllm.app.ui.components.TextInputDialog
import com.pocketllm.app.ui.theme.Danger
import com.pocketllm.app.util.Format

@Composable
fun HistoryScreen(onOpenChat: () -> Unit) {
    val vm = appViewModel { HistoryViewModel(it) }
    val items by vm.conversations.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }

    var renaming by remember { mutableStateOf<ConversationSummary?>(null) }
    var deleting by remember { mutableStateOf<ConversationSummary?>(null) }
    var deletingAll by remember { mutableStateOf(false) }
    var topMenu by remember { mutableStateOf(false) }
    var exportId by remember { mutableLongStateOf(-1L) }

    val exportOne = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { uri ->
        if (uri != null && exportId >= 0) vm.exportMarkdown(context, exportId, uri)
    }
    val exportAll = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) vm.exportAll(context, uri)
    }

    PocketScaffold(
        title = "History",
        subtitle = "${items.size} conversation${if (items.size == 1) "" else "s"} · stored only on this phone",
        snackbarHostState = snackbar,
        actions = {
            IconButton(onClick = { topMenu = true }) { Icon(Icons.Outlined.MoreVert, contentDescription = "More") }
            DropdownMenu(expanded = topMenu, onDismissRequest = { topMenu = false }) {
                DropdownMenuItem(text = { Text("Export all (JSON)") }, onClick = { topMenu = false; exportAll.launch("pocketllm-chats.json") })
                DropdownMenuItem(text = { Text("Delete all conversations", color = Danger) }, onClick = { topMenu = false; deletingAll = true })
            }
        },
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = { vm.query.value = it },
            placeholder = { Text("Search titles and messages") },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) IconButton(onClick = { vm.query.value = "" }) { Icon(Icons.Outlined.Close, contentDescription = "Clear") }
            },
            singleLine = true,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        )
        if (items.isEmpty()) {
            EmptyState(
                title = if (query.isBlank()) "No conversations yet" else "No matches",
                body = if (query.isBlank()) "Your chats are saved here automatically and never leave this phone." else "Try a different search.",
                icon = Icons.Outlined.History,
            )
        } else {
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(items, key = { it.id }) { conv ->
                    var menu by remember { mutableStateOf(false) }
                    SectionCard(Modifier.clickable { vm.open(conv.id); onOpenChat() }) {
                        Row(verticalAlignment = Alignment.Top) {
                            Column(Modifier.weight(1f)) {
                                Text(conv.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                conv.preview?.let {
                                    Text(
                                        it.replace('\n', ' '),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(top = 4.dp),
                                    )
                                }
                                Text(
                                    "${Format.timestamp(conv.updatedAt)} · ${conv.messageCount} messages",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 6.dp),
                                )
                            }
                            Column {
                                IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, contentDescription = "Conversation options") }
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; renaming = conv })
                                    DropdownMenuItem(
                                        text = { Text("Export as Markdown") },
                                        leadingIcon = { Icon(Icons.Outlined.Share, contentDescription = null) },
                                        onClick = {
                                            menu = false
                                            exportId = conv.id
                                            exportOne.launch(Format.safeFileName(conv.title, "conversation") + ".md")
                                        },
                                    )
                                    DropdownMenuItem(text = { Text("Delete", color = Danger) }, onClick = { menu = false; deleting = conv })
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    renaming?.let { c -> TextInputDialog("Rename conversation", c.title, onConfirm = { vm.rename(c.id, it) }, onDismiss = { renaming = null }) }
    deleting?.let { c ->
        ConfirmDialog("Delete conversation?", "\"${c.title}\" and all its messages will be permanently deleted.", "Delete", true,
            onConfirm = { vm.delete(c.id) }, onDismiss = { deleting = null })
    }
    if (deletingAll) {
        ConfirmDialog("Delete all conversations?", "Every saved chat on this phone will be permanently deleted. Models are not affected.",
            "Delete all", true, onConfirm = { vm.deleteAll() }, onDismiss = { deletingAll = false })
    }
}
