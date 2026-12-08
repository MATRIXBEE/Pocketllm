package com.pocketllm.app.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pocketllm.app.data.settings.AppSettings
import com.pocketllm.app.data.settings.ThemeMode
import com.pocketllm.app.ui.appViewModel
import com.pocketllm.app.ui.components.Banner
import com.pocketllm.app.ui.components.InfoRow
import com.pocketllm.app.ui.components.PocketScaffold
import com.pocketllm.app.ui.components.SectionCard
import com.pocketllm.app.ui.components.SectionTitle
import com.pocketllm.app.ui.theme.Warning
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onOpenStorage: () -> Unit, onOpenPrivacy: () -> Unit) {
    val vm = appViewModel { SettingsViewModel(it) }
    val s by vm.settings.collectAsStateWithLifecycle()
    val installed by vm.installed.collectAsStateWithLifecycle()

    PocketScaffold(title = "Settings", subtitle = "PocketLLM ${vm.appVersion}") {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
        ) {
            SectionTitle("Model")
            SectionCard {
                var menu by remember { mutableStateOf(false) }
                val current = installed.firstOrNull { it.id == s.defaultModelId }
                Row(
                    Modifier.fillMaxWidth().clickable { menu = true }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Default model", style = MaterialTheme.typography.titleSmall)
                        Text(current?.displayName ?: "Most recently used", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null)
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Most recently used") }, onClick = { menu = false; vm.update { it.copy(defaultModelId = null) } })
                        installed.forEach { m ->
                            DropdownMenuItem(text = { Text(m.displayName) }, onClick = { menu = false; vm.update { it.copy(defaultModelId = m.id) } })
                        }
                    }
                }
                SwitchRow("Load model on launch", "Loads the default model when the app opens, if enough memory is free.",
                    s.autoLoadModel) { v -> vm.update { it.copy(autoLoadModel = v) } }
            }

            SectionTitle("Generation")
            SectionCard {
                SliderRow("Temperature", s.temperature, 0f..2f, format = { "%.2f".format(Locale.US, it) },
                    help = "Lower is more focused, higher is more creative.") { v -> vm.update { it.copy(temperature = v) } }
                SliderRow("Top-p", s.topP, 0.1f..1f, format = { "%.2f".format(Locale.US, it) }) { v -> vm.update { it.copy(topP = v) } }
                SliderRow("Repeat penalty", s.repeatPenalty, 1f..1.5f, format = { "%.2f".format(Locale.US, it) }) { v ->
                    vm.update { it.copy(repeatPenalty = v) }
                }
                SliderRow("Maximum output tokens", s.maxTokens.toFloat(), 64f..4096f, format = { it.toInt().toString() },
                    snap = 64f) { v -> vm.update { it.copy(maxTokens = v.toInt()) } }
                SwitchRow("Thinking mode (Qwen3)", "Shows step-by-step reasoning before the answer. Better for hard questions, much slower on a phone.",
                    s.thinkingEnabled) { v -> vm.update { it.copy(thinkingEnabled = v) } }
                var prompt by remember(s.systemPrompt) { mutableStateOf(s.systemPrompt) }
                Text("System prompt", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
                OutlinedTextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    minLines = 2,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                )
                Row {
                    TextButton(onClick = { vm.update { it.copy(systemPrompt = prompt) } }, enabled = prompt != s.systemPrompt) { Text("Save prompt") }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { vm.resetGeneration() }) { Text("Reset all to defaults") }
                }
            }

            SectionTitle("Performance")
            SectionCard {
                Text("Context length (tokens)", style = MaterialTheme.typography.titleSmall)
                Text("How much conversation the model can see. Larger uses more memory. Applies on next load.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    AppSettings.CONTEXT_CHOICES.forEach { c ->
                        FilterChip(selected = s.contextLength == c, onClick = { vm.update { it.copy(contextLength = c) } }, label = { Text("$c") })
                    }
                }
                if (s.contextLength >= 4096) {
                    Banner(Icons.Outlined.Warning,
                        "A ${s.contextLength}-token context adds roughly ${s.contextLength / 1024 * 115} MB (Qwen3 1.7B) to " +
                            "${s.contextLength / 1024 * 150} MB (Qwen3 4B) of memory. On 8 GB phones keep 2048 for the 4B model.",
                        Warning, Modifier.padding(top = 8.dp))
                }
                Spacer(Modifier.height(12.dp))
                SliderRow("CPU threads", s.threads.toFloat(), 1f..vm.cpuCores.coerceAtLeast(2).toFloat(),
                    format = { it.toInt().toString() }, snap = 1f,
                    help = "4 suits the Snapdragon 7s Gen 2 (4 performance cores). More threads can be slower and hotter.") { v ->
                    vm.update { it.copy(threads = v.toInt()) }
                }
                SwitchRow("Stop when overheating", "Stops generation if Android reports severe thermal throttling.",
                    s.stopWhenHot) { v -> vm.update { it.copy(stopWhenHot = v) } }
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
                Text("GPU acceleration", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Off. This build runs on the CPU only. GPU offload (Vulkan/OpenCL) will be enabled only after it has " +
                        "been validated on real devices, because unvalidated GPU drivers can crash or produce wrong output.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SectionTitle("Appearance")
            SectionCard {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = s.themeMode == ThemeMode.DARK, onClick = { vm.update { it.copy(themeMode = ThemeMode.DARK) } },
                        label = { Text("Charcoal") })
                    FilterChip(selected = s.themeMode == ThemeMode.BLACK, onClick = { vm.update { it.copy(themeMode = ThemeMode.BLACK) } },
                        label = { Text("Pure black (OLED)") })
                }
            }

            SectionTitle("Data")
            SectionCard {
                NavRow("Storage", "Model files, free space and cleanup", onOpenStorage)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                NavRow("Privacy", "What works offline and what uses the internet", onOpenPrivacy)
            }

            SectionTitle("About")
            SectionCard {
                InfoRow("App version", vm.appVersion)
                InfoRow("Inference engine", "llama.cpp ${vm.llamaVersion}")
                InfoRow("Device", vm.deviceName)
                InfoRow("CPU cores", vm.cpuCores.toString())
                Text("Native backend", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp))
                Text(vm.nativeInfo, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
                Banner(Icons.Outlined.Info,
                    "PocketLLM is open source (MIT). Models are third-party and keep their own licenses, shown in the Models tab.",
                    MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun SliderRow(
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    format: (Float) -> String,
    help: String? = null,
    snap: Float = 0f,
    onCommit: (Float) -> Unit,
) {
    var local by remember { mutableFloatStateOf(value) }
    LaunchedEffect(value) { local = value }
    Column(Modifier.padding(vertical = 4.dp)) {
        Row {
            Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text(format(local), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        if (help != null) Text(help, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(
            value = local,
            onValueChange = { v -> local = if (snap > 0f) (Math.round(v / snap) * snap).coerceIn(range) else v },
            onValueChangeFinished = { onCommit(local) },
            valueRange = range,
        )
    }
}

@Composable
private fun NavRow(title: String, subtitle: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null)
    }
}
