package com.pocketllm.app.ui.models

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pocketllm.app.ui.components.PocketScaffold
import com.pocketllm.app.ui.theme.PocketShapes

private data class ModelCard(
    val name: String,
    val developer: String,
    val params: String,
    val quant: String,
    val notes: String
)

private val PlaceholderCatalog = listOf(
    ModelCard(
        name = "Qwen3 1.7B",
        developer = "Alibaba Qwen team",
        params = "1.7B",
        quant = "Q4_K_M",
        notes = "Planned default for 8 GB RAM devices."
    ),
    ModelCard(
        name = "Qwen3 4B",
        developer = "Alibaba Qwen team",
        params = "4B",
        quant = "Q4_K_M",
        notes = "Larger option. RAM headroom must be checked before loading."
    ),
    ModelCard(
        name = "Gemma 3 1B",
        developer = "Google",
        params = "1B",
        quant = "Q4_K_M",
        notes = "Compact alternative for low-memory conditions."
    )
)

@Composable
fun ModelsScreen() {
    PocketScaffold(title = "Models", subtitle = "Catalog preview") {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 16.dp)
        ) {
            items(PlaceholderCatalog) { model ->
                Card(
                    shape = PocketShapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                ) {
                    Column(Modifier.padding(20.dp)) {
                        Text(
                            text = model.name,
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = "${model.developer}  ·  ${model.params}  ·  ${model.quant}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        Text(
                            text = model.notes,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                        Text(
                            text = "Download, import and load arrive in Milestone 4. No URLs ship until they are verified.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                }
            }
        }
    }
}
