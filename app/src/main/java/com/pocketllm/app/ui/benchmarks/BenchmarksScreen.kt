package com.pocketllm.app.ui.benchmarks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.pocketllm.app.AppContainer
import com.pocketllm.app.benchmarks.BenchmarkState
import com.pocketllm.app.data.db.BenchmarkEntity
import com.pocketllm.app.inference.ModelState
import com.pocketllm.app.system.DeviceMonitor
import com.pocketllm.app.ui.appViewModel
import com.pocketllm.app.ui.components.Banner
import com.pocketllm.app.ui.components.ConfirmDialog
import com.pocketllm.app.ui.components.InfoRow
import com.pocketllm.app.ui.components.PocketScaffold
import com.pocketllm.app.ui.components.SectionCard
import com.pocketllm.app.ui.theme.Danger
import com.pocketllm.app.util.Format
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class BenchmarksViewModel(private val c: AppContainer) : ViewModel() {
    val state = c.benchmarks.state
    val modelState = c.engine.state
    val results = c.benchmarks.results.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val busy = c.chat.streaming

    fun run() = c.appScope.launch { c.benchmarks.run() }
    fun stop() = c.benchmarks.stop()
    fun delete(id: Long) = viewModelScope.launch { c.benchmarks.delete(id) }
    fun clear() = viewModelScope.launch { c.benchmarks.clear() }
}

@Composable
fun BenchmarksScreen() {
    val vm = appViewModel { BenchmarksViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    val modelState by vm.modelState.collectAsStateWithLifecycle()
    val results by vm.results.collectAsStateWithLifecycle()
    val chatBusy by vm.busy.collectAsStateWithLifecycle()
    var confirmClear by remember { mutableStateOf(false) }
    val loaded = (modelState as? ModelState.Loaded)?.info
    val running = state is BenchmarkState.Running

    PocketScaffold(
        title = "Benchmarks",
        subtitle = "Measured on this device",
        actions = {
            if (results.isNotEmpty()) IconButton(onClick = { confirmClear = true }) {
                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Clear results")
            }
        },
    ) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                SectionCard {
                    Text("Run a benchmark", style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (loaded != null) "Model: ${loaded.displayName} · context ${loaded.contextLength} · ${loaded.threads} threads"
                        else "Load a model first (Models tab).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    Text(
                        "Processes a fixed ~200-token prompt and generates up to 128 tokens with greedy sampling. " +
                            "Results come from llama.cpp's own timers and /proc memory readings.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    when (val s = state) {
                        is BenchmarkState.Running -> {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                                Text("${s.phase}… ${if (s.generated > 0) "${s.generated} tokens" else ""}",
                                    style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                                OutlinedButton(onClick = vm::stop) { Text("Stop") }
                            }
                        }
                        else -> {
                            if (s is BenchmarkState.Failed) Banner(Icons.Outlined.Warning, s.message, Danger, Modifier.padding(bottom = 8.dp))
                            Button(onClick = { vm.run() }, enabled = loaded != null && !running && chatBusy == null, modifier = Modifier.fillMaxWidth()) {
                                Text("Run benchmark")
                            }
                            if (chatBusy != null) {
                                Text("Wait for the current chat reply to finish.", style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(top = 6.dp))
                            }
                        }
                    }
                }
            }
            if (results.isEmpty()) {
                item {
                    Banner(Icons.Outlined.Info, "No measurements yet. Nothing here is estimated: results appear only after a real run.",
                        MaterialTheme.colorScheme.primary)
                }
            }
            items(results, key = { it.id }) { r -> ResultCard(r, onDelete = { vm.delete(r.id) }) }
        }
    }
    if (confirmClear) {
        ConfirmDialog("Clear all results?", "All saved benchmark measurements will be deleted.", "Clear", true,
            onConfirm = { vm.clear() }, onDismiss = { confirmClear = false })
    }
}

@Composable
private fun ResultCard(r: BenchmarkEntity, onDelete: () -> Unit) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(r.modelName, style = MaterialTheme.typography.titleMedium)
                Text("${Format.timestamp(r.createdAt)} · ${r.deviceModel}", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onDelete) { Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete result") }
        }
        val pp = if (r.promptMillis > 0) r.promptTokens * 1000.0 / r.promptMillis else 0.0
        val tg = if (r.generationMillis > 0) r.generatedTokens * 1000.0 / r.generationMillis else 0.0
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
            Metric("Generation", Format.tokensPerSecond(tg), Modifier.weight(1f))
            Metric("Prompt", Format.tokensPerSecond(pp), Modifier.weight(1f))
            Metric("Load", Format.duration(r.loadMillis), Modifier.weight(1f))
        }
        InfoRow("Prompt tokens / time", "${r.promptTokens} / ${Format.duration(r.promptMillis.toLong())}")
        InfoRow("Generated tokens / time", "${r.generatedTokens} / ${Format.duration(r.generationMillis.toLong())}")
        InfoRow("Memory (RSS) before / peak / after",
            "${r.rssBeforeBytes?.let(Format::bytes) ?: "n/a"} / ${r.rssPeakBytes?.let(Format::bytes) ?: "n/a"} / ${r.rssAfterBytes?.let(Format::bytes) ?: "n/a"}")
        InfoRow("Free RAM after", r.availRamBytes?.let(Format::bytes) ?: "n/a")
        InfoRow("Context / threads", "${r.contextLength} / ${r.threads}")
        InfoRow("Model size", Format.bytes(r.modelSizeBytes))
        InfoRow("Thermal status", r.thermalStatus?.let { DeviceMonitor.thermalLabel(it) } ?: "n/a")
        InfoRow("llama.cpp", r.llamaTag)
    }
}

@Composable
private fun Metric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(value, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
