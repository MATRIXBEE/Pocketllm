package com.pocketllm.app.nav

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.graphics.vector.ImageVector

enum class Destination(
    val route: String,
    val label: String,
    val icon: ImageVector,
) {
    Chat("chat", "Chat", Icons.Outlined.ChatBubbleOutline),
    Models("models", "Models", Icons.Outlined.Memory),
    History("history", "History", Icons.Outlined.History),
    Benchmarks("benchmarks", "Benchmarks", Icons.Outlined.Analytics),
    Settings("settings", "Settings", Icons.Outlined.Settings);

    companion object {
        val Start: Destination = Chat
        val All: List<Destination> = entries
    }
}

/** Secondary screens reached from Settings. */
object SubRoute {
    const val STORAGE = "settings/storage"
    const val PRIVACY = "settings/privacy"
    val All = listOf(STORAGE, PRIVACY)
}
