package com.pocketllm.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pocketllm.app.ui.components.PocketScaffold
import com.pocketllm.app.ui.theme.PocketShapes

@Composable
fun SettingsScreen() {
    PocketScaffold(title = "Settings", subtitle = "v0.1.0-m1") {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(top = 8.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SettingsCard(
                title = "Privacy",
                body = "All chats, models and inference stay on your device. The app uses the internet only when you explicitly download a model."
            )
            SettingsCard(
                title = "Defaults (planned)",
                body = "Default model, context length, temperature, maximum output tokens and CPU threads become editable from Milestone 5."
            )
            SettingsCard(
                title = "Storage (planned)",
                body = "A storage dashboard will list installed model sizes and allow deletion with explicit confirmation."
            )
            SettingsCard(
                title = "About",
                body = "PocketLLM is a private, offline-first Android AI assistant built on llama.cpp. This build is the Milestone 1 scaffold."
            )
        }
    }
}

@Composable
private fun SettingsCard(title: String, body: String) {
    Card(
        shape = PocketShapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    ) {
        Column(Modifier.padding(20.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}
