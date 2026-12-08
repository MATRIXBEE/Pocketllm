package com.pocketllm.app.ui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pocketllm.app.ui.components.PocketScaffold
import com.pocketllm.app.ui.theme.PocketShapes

@Composable
fun ChatScreen() {
    PocketScaffold(title = "PocketLLM", subtitle = "No model loaded") {
        var draft by rememberSaveable { mutableStateOf("") }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Card(
                shape = PocketShapes.large,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            ) {
                Column(Modifier.padding(20.dp)) {
                    Text(
                        text = "Welcome to PocketLLM",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = "This is the Milestone 1 scaffold. Chat runs entirely on-device once a GGUF model is downloaded in Milestone 2. Inference is intentionally not wired yet: the native bridge raises an explicit not-implemented error so nothing is ever faked.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }

            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                label = { Text("Message") },
                placeholder = { Text("Load a model first (Milestone 2)") },
                enabled = false,
                shape = PocketShapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 96.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Button(
                    onClick = {},
                    enabled = false,
                    shape = PocketShapes.medium
                ) {
                    Text("Send")
                }
            }
        }
    }
}
