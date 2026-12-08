package com.pocketllm.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pocketllm.app.data.db.ModelEntity
import com.pocketllm.app.models.ModelCatalog
import com.pocketllm.app.ui.appViewModel
import com.pocketllm.app.ui.components.ConfirmDialog
import com.pocketllm.app.ui.components.InfoRow
import com.pocketllm.app.ui.components.PocketScaffold
import com.pocketllm.app.ui.components.SectionCard
import com.pocketllm.app.ui.components.SectionTitle
import com.pocketllm.app.util.Format

@Composable
fun StorageScreen(onBack: () -> Unit) {
    val vm = appViewModel { SettingsViewModel(it) }
    val installed by vm.installed.collectAsStateWithLifecycle()
    val downloads by vm.downloads.collectAsStateWithLifecycle()
    val storage by vm.storage.collectAsStateWithLifecycle()
    val orphans by vm.orphans.collectAsStateWithLifecycle()
    var deleting by remember { mutableStateOf<ModelEntity?>(null) }
    LaunchedEffect(installed.size, downloads.size) { vm.refreshStorage() }

    val modelsTotal = installed.sumOf { it.sizeBytes }
    val partialTotal = downloads.sumOf { it.bytesDownloaded }

    PocketScaffold(title = "Storage", onBack = onBack) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                SectionCard {
                    val used = (storage.totalBytes - storage.availableBytes).coerceAtLeast(0)
                    Text("Device storage", style = MaterialTheme.typography.titleMedium)
                    LinearProgressIndicator(
                        progress = { if (storage.totalBytes > 0) used.toFloat() / storage.totalBytes else 0f },
                        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                    )
                    InfoRow("Free", Format.bytes(storage.availableBytes))
                    InfoRow("Total", Format.bytes(storage.totalBytes))
                    InfoRow("Installed models", "${installed.size} · ${Format.bytes(modelsTotal)}")
                    InfoRow("Partial downloads", Format.bytes(partialTotal))
                    Text("Model folder (app-private)", style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                    Text(vm.modelsDir, style = MaterialTheme.typography.bodySmall)
                }
            }
            item { SectionTitle("Models") }
            if (installed.isEmpty()) item { Text("No models installed.", style = MaterialTheme.typography.bodyMedium) }
            items(installed, key = { it.id }) { m ->
                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(m.displayName, style = MaterialTheme.typography.titleSmall)
                            Text("${Format.bytes(m.sizeBytes)} · ${m.fileName}", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { deleting = m }) { Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete ${m.displayName}") }
                    }
                }
            }
            if (downloads.isNotEmpty()) {
                item { SectionTitle("Downloads in progress") }
                items(downloads, key = { it.catalogId }) { d ->
                    SectionCard {
                        Text(ModelCatalog.byId(d.catalogId)?.displayName ?: d.catalogId, style = MaterialTheme.typography.titleSmall)
                        Text("${d.status} · ${Format.bytes(d.bytesDownloaded)} of ${Format.bytes(d.totalBytes)}",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Manage from the Models tab.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (orphans.isNotEmpty()) {
                item {
                    SectionTitle("Leftover files")
                    SectionCard {
                        Text("${orphans.size} file(s), ${Format.bytes(orphans.sumOf { it.length() })}, not linked to any model " +
                            "(for example an interrupted import).", style = MaterialTheme.typography.bodySmall)
                        OutlinedButton(onClick = { vm.deleteOrphans() }, modifier = Modifier.padding(top = 8.dp)) { Text("Delete leftover files") }
                    }
                }
            }
        }
    }
    deleting?.let { m ->
        ConfirmDialog("Delete ${m.displayName}?", "Frees ${Format.bytes(m.sizeBytes)}. Chats are kept.", "Delete", true,
            onConfirm = { vm.deleteModel(m) }, onDismiss = { deleting = null })
    }
}
