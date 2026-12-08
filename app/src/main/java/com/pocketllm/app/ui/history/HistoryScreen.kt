package com.pocketllm.app.ui.history

import androidx.compose.runtime.Composable
import com.pocketllm.app.ui.components.EmptyState
import com.pocketllm.app.ui.components.PocketScaffold

@Composable
fun HistoryScreen() {
    PocketScaffold(title = "History") {
        EmptyState(
            title = "No conversations yet",
            body = "Chats appear here once Milestone 2 enables on-device inference. History is stored locally in a Room database and never leaves the device."
        )
    }
}
