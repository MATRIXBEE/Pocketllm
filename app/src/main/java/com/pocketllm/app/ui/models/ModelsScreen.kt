package com.pocketllm.app.ui.models

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pocketllm.app.data.db.DownloadEntity
import com.pocketllm.app.data.db.DownloadStatus
import com.pocketllm.app.data.db.ModelEntity
import com.pocketllm.app.data.db.ModelSource
import com.pocketllm.app.data.settings.AppSettings
import com.pocketllm.app.inference.ModelState
import com.pocketllm.app.models.CatalogModel
import com.pocketllm.app.models.ImportState
import com.pocketllm.app.models.MemoryCheck
import com.pocketllm.app.models.MemoryEstimator
import com.pocketllm.app.ui.appViewModel
import com.pocketllm.app.ui.chat.MemoryWarningDialog
import com.pocketllm.app.ui.components.Banner
import com.pocketllm.app.ui.components.ConfirmDialog
import com.pocketllm.app.ui.components.InfoRow
import com.pocketllm.app.ui.components.Pill
import com.pocketllm.app.ui.components.PocketScaffold
import com.pocketllm.app.ui.components.SectionCard
import com.pocketllm.app.ui.components.TextInputDialog
import com.pocketllm.app.ui.theme.Danger
import com.pocketllm.app.ui.theme.Success
import com.pocketllm.app.ui.theme.Warning
import com.pocketllm.app.util.Format
import kotlinx.coroutines.launch

@Composable
fun ModelsScreen() {
    val vm = appViewModel { ModelsViewModel(it) }
    val installed by vm.installed.collectAsStateWithLifecycle()
    val downloads by vm.downloads.collectAsStateWithLifecycle()
    val modelState by vm.modelState.collectAsStateWithLifecycle()
    val memory by vm.memory.collectAsStateWithLifecycle()
    val storage by vm.storage.collectAsStateWithLifecycle()
    val importState by vm.importState.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var tab by rememberSaveable { mutableIntStateOf(if (installed.isEmpty()) 1 else 0) }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.import(uri)
    }
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    PocketScaffold(
        title = "Models",
        subtitle = "RAM free ${Format.bytes(memory.availableBytes)} of ${Format.bytes(memory.totalBytes)} · " +
            "Storage free ${Format.bytes(storage.availableBytes)}",
        actions = {
            IconButton(onClick = { importLauncher.launch(arrayOf("*/*")) }) {
                Icon(Icons.Outlined.FolderOpen, contentDescription = "Import GGUF file")
            }
        },
    ) {
        TabRow(selectedTabIndex = tab, containerColor = MaterialTheme.colorScheme.background) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("On this phone (${installed.size})") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Download") })
        }
        ImportStatus(importState, onCancel = vm::cancelImport, onDismiss = vm::dismissImport)
        if (tab == 0) {
            InstalledList(
                installed = installed,
                modelState = modelState,
                settings = settings,
                vm = vm,
                onImport = { importLauncher.launch(arrayOf("*/*")) },
                onBrowse = { tab = 1 },
            )
        } else {
            CatalogList(
                vm = vm,
                installed = installed,
                downloads = downloads,
                settings = settings,
                onDownload = { ensureNotificationPermission(); vm.download(it) },
            )
        }
    }
}

@Composable
private fun ImportStatus(state: ImportState, onCancel: () -> Unit, onDismiss: () -> Unit) {
    when (state) {
        ImportState.Idle -> Unit
        is ImportState.Copying -> SectionCard(Modifier.padding(16.dp)) {
            Text("Importing ${state.name}", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            if (state.total > 0) {
                LinearProgressIndicator(progress = { state.copied.toFloat() / state.total }, modifier = Modifier.fillMaxWidth())
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${Format.bytes(state.copied)}${if (state.total > 0) " of " + Format.bytes(state.total) else ""}",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onCancel) { Text("Cancel") }
            }
        }
        is ImportState.Validating -> SectionCard(Modifier.padding(16.dp)) {
            Text("Checking ${state.name} with llama.cpp…", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        is ImportState.Done -> {
            Banner(Icons.Outlined.CheckCircle, "Imported ${state.modelName}. Tap Load to use it.", Success, Modifier.padding(16.dp))
            DismissLater(onDismiss)
        }
        is ImportState.Failed -> Column(Modifier.padding(16.dp)) {
            Banner(Icons.Outlined.Warning, state.message, Danger)
            TextButton(onClick = onDismiss) { Text("Dismiss") }
        }
    }
}

@Composable
private fun DismissLater(onDismiss: () -> Unit) {
    androidx.compose.runtime.LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(5_000)
        onDismiss()
    }
}

@Composable
private fun InstalledList(
    installed: List<ModelEntity>,
    modelState: ModelState,
    settings: AppSettings,
    vm: ModelsViewModel,
    onImport: () -> Unit,
    onBrowse: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var warn by remember { mutableStateOf<Pair<ModelEntity, MemoryCheck>?>(null) }
    var renaming by remember { mutableStateOf<ModelEntity?>(null) }
    var deleting by remember { mutableStateOf<ModelEntity?>(null) }
    var details by remember { mutableStateOf<ModelEntity?>(null) }

    if (installed.isEmpty()) {
        Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(Icons.Outlined.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp))
            Spacer(Modifier.height(16.dp))
            Text("No models yet", style = MaterialTheme.typography.headlineMedium)
            Text(
                "Download a verified model, or import a .gguf file you already have.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
            Spacer(Modifier.height(20.dp))
            Button(onClick = onBrowse) { Text("Browse models") }
            TextButton(onClick = onImport) { Text("Import .gguf file") }
        }
        return
    }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items(installed, key = { it.id }) { m ->
            val loadedId = (modelState as? ModelState.Loaded)?.info?.modelId
            val loading = (modelState as? ModelState.Loading)?.takeIf { it.modelId == m.id }
            val failed = (modelState as? ModelState.Failed)?.takeIf { it.modelId == m.id }
            InstalledCard(
                model = m,
                isLoaded = m.id == loadedId,
                loadingProgress = loading?.progress,
                error = failed?.message,
                isDefault = settings.defaultModelId == m.id,
                onLoad = {
                    scope.launch {
                        val check = vm.memoryCheck(m)
                        if (check.risk == MemoryEstimator.Risk.TOO_LARGE) warn = m to check else vm.load(m)
                    }
                },
                onUnload = vm::unload,
                onRename = { renaming = m },
                onDelete = { deleting = m },
                onDetails = { details = m },
                onSetDefault = { vm.setDefault(if (settings.defaultModelId == m.id) null else m) },
            )
        }
        item {
            OutlinedButton(onClick = onImport, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Import .gguf file")
            }
        }
    }

    warn?.let { (m, check) -> MemoryWarningDialog(m.displayName, check, onConfirm = { vm.load(m) }, onDismiss = { warn = null }) }
    renaming?.let { m ->
        TextInputDialog("Rename model", m.displayName, onConfirm = { vm.rename(m, it) }, onDismiss = { renaming = null })
    }
    deleting?.let { m ->
        ConfirmDialog(
            title = "Delete ${m.displayName}?",
            text = "This removes the ${Format.bytes(m.sizeBytes)} model file from your phone. Your chats are kept. " +
                "You will need to download or import it again to use it.",
            confirmLabel = "Delete",
            destructive = true,
            onConfirm = { vm.delete(m) },
            onDismiss = { deleting = null },
        )
    }
    details?.let { m -> ModelDetailsSheet(m, settings, onSave = { c, t, mt -> vm.saveOverrides(m, c, t, mt) }, onDismiss = { details = null }) }
}

@Composable
private fun InstalledCard(
    model: ModelEntity,
    isLoaded: Boolean,
    loadingProgress: Float?,
    error: String?,
    isDefault: Boolean,
    onLoad: () -> Unit,
    onUnload: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onDetails: () -> Unit,
    onSetDefault: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    SectionCard {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(model.displayName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false))
                    if (isDefault) {
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.Outlined.Star, contentDescription = "Default model", tint = Warning, modifier = Modifier.size(16.dp))
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    model.architecture?.let { Pill(it) }
                    model.quantization?.let { Pill(it) }
                    Pill(Format.bytes(model.sizeBytes))
                    if (model.source == ModelSource.IMPORT) Pill("Imported")
                }
            }
            Column {
                IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, contentDescription = "More") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Details & settings") }, onClick = { menu = false; onDetails() })
                    DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; onRename() })
                    DropdownMenuItem(text = { Text(if (isDefault) "Remove as default" else "Set as default") }, onClick = { menu = false; onSetDefault() })
                    DropdownMenuItem(text = { Text("Delete", color = Danger) }, onClick = { menu = false; onDelete() })
                }
            }
        }
        if (error != null) {
            Spacer(Modifier.height(8.dp))
            Banner(Icons.Outlined.Warning, error, Danger)
        }
        Spacer(Modifier.height(12.dp))
        when {
            loadingProgress != null -> {
                LinearProgressIndicator(progress = { loadingProgress }, modifier = Modifier.fillMaxWidth())
                Text("Loading ${(loadingProgress * 100).toInt()}%", style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(top = 6.dp))
            }
            isLoaded -> Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = Success, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Loaded and ready", style = MaterialTheme.typography.labelLarge, color = Success, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = onUnload) { Text("Unload") }
            }
            else -> Button(onClick = onLoad, modifier = Modifier.fillMaxWidth()) { Text("Load") }
        }
    }
}

@Composable
private fun CatalogList(
    vm: ModelsViewModel,
    installed: List<ModelEntity>,
    downloads: Map<String, DownloadEntity>,
    settings: AppSettings,
    onDownload: (CatalogModel) -> Unit,
) {
    val uri = LocalUriHandler.current
    var confirmCancel by remember { mutableStateOf<CatalogModel?>(null) }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Banner(
                Icons.Outlined.Info,
                "Models download once from Hugging Face over the internet. After that, everything runs offline. " +
                    "Each file is checked against its published SHA-256.",
                MaterialTheme.colorScheme.primary,
            )
        }
        items(vm.catalog, key = { it.id }) { m ->
            val isInstalled = installed.any { it.catalogId == m.id }
            val dl = downloads[m.id]
            val fit = vm.catalogFit(m, settings.contextLength)
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(m.displayName, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    if (m.recommended) Pill("Recommended", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.primary)
                }
                Text("${m.creator} · quantized by ${m.quantizedBy}", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill("${m.parameterLabel} params")
                    Pill(m.quantization)
                    Pill(Format.bytes(m.sizeBytes))
                }
                Text(m.summary, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 10.dp))
                Spacer(Modifier.height(8.dp))
                val (fitColor, fitText) = when (fit) {
                    MemoryEstimator.Risk.OK -> Success to "Fits this phone comfortably at ${settings.contextLength} context"
                    MemoryEstimator.Risk.TIGHT -> Warning to "Tight on memory: close other apps before loading"
                    MemoryEstimator.Risk.TOO_LARGE -> Danger to "Likely too large for this phone's free memory"
                }
                Text(fitText, style = MaterialTheme.typography.labelMedium, color = fitColor)
                m.warning?.let { Banner(Icons.Outlined.Warning, it, Warning, Modifier.padding(top = 8.dp)) }
                Spacer(Modifier.height(6.dp))
                InfoRow("License", m.license)
                InfoRow("Repository", m.repo)
                Row {
                    TextButton(onClick = { uri.openUri(m.repoUrl) }) { Text("View on Hugging Face") }
                    TextButton(onClick = { uri.openUri(m.licenseUrl) }) { Text("License") }
                }
                Spacer(Modifier.height(4.dp))
                DownloadControls(
                    installed = isInstalled,
                    download = dl,
                    onStart = { onDownload(m) },
                    onPause = { vm.pause(m) },
                    onCancel = { confirmCancel = m },
                )
            }
        }
        item {
            Text(
                "Only models verified to work with the bundled llama.cpp engine are listed. " +
                    "You can also import any compatible .gguf file.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(8.dp),
            )
        }
    }
    confirmCancel?.let { m ->
        ConfirmDialog(
            title = "Cancel download?",
            text = "The partially downloaded file for ${m.displayName} will be deleted. Use Pause instead to resume later.",
            confirmLabel = "Cancel download",
            destructive = true,
            onConfirm = { vm.cancel(m) },
            onDismiss = { confirmCancel = null },
        )
    }
}

@Composable
private fun DownloadControls(
    installed: Boolean,
    download: DownloadEntity?,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onCancel: () -> Unit,
) {
    if (installed) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = Success, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Installed", color = Success, style = MaterialTheme.typography.labelLarge)
        }
        return
    }
    if (download == null || download.status == DownloadStatus.CANCELLED) {
        Button(onClick = onStart, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Download")
        }
        return
    }
    when (download.status) {
        DownloadStatus.QUEUED, DownloadStatus.RUNNING, DownloadStatus.VERIFYING -> {
            val total = download.totalBytes.coerceAtLeast(1)
            val fraction = (download.bytesDownloaded.toFloat() / total).coerceIn(0f, 1f)
            if (download.status == DownloadStatus.RUNNING) {
                LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                Column(Modifier.weight(1f)) {
                    val label = when (download.status) {
                        DownloadStatus.QUEUED -> download.error ?: "Waiting for network…"
                        DownloadStatus.VERIFYING -> "Verifying SHA-256…"
                        else -> "${(fraction * 100).toInt()}% · ${Format.rate(download.bytesPerSecond)}"
                    }
                    Text(label, style = MaterialTheme.typography.labelMedium)
                    if (download.status == DownloadStatus.RUNNING) {
                        val remaining = download.totalBytes - download.bytesDownloaded
                        val eta = if (download.bytesPerSecond > 1) (remaining / download.bytesPerSecond).toLong() * 1000 else -1
                        Text(
                            "${Format.bytes(remaining)} left" + if (eta > 0) " · about ${Format.duration(eta)}" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (download.status != DownloadStatus.VERIFYING) {
                    IconButton(onClick = onPause) { Icon(Icons.Outlined.Pause, contentDescription = "Pause") }
                    IconButton(onClick = onCancel) { Icon(Icons.Outlined.Close, contentDescription = "Cancel") }
                }
            }
        }
        else -> {
            val total = download.totalBytes.coerceAtLeast(1)
            LinearProgressIndicator(progress = { download.bytesDownloaded.toFloat() / total }, modifier = Modifier.fillMaxWidth())
            val err = download.error
            if (download.status == DownloadStatus.FAILED && err != null) {
                Text(err, style = MaterialTheme.typography.bodySmall, color = Danger, modifier = Modifier.padding(top = 6.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                Text(
                    "${if (download.status == DownloadStatus.PAUSED) "Paused" else "Failed"} at ${Format.bytes(download.bytesDownloaded)}",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onStart) {
                    Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Resume")
                }
                IconButton(onClick = onCancel) { Icon(Icons.Outlined.Close, contentDescription = "Cancel") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModelDetailsSheet(
    model: ModelEntity,
    settings: AppSettings,
    onSave: (Int?, Float?, Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var ctx by remember { mutableStateOf(model.contextOverride) }
    var temp by remember { mutableStateOf(model.temperatureOverride) }
    var maxTok by remember { mutableStateOf(model.maxTokensOverride) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
        ) {
            Text(model.displayName, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(12.dp))
            InfoRow("Architecture", model.architecture ?: "—")
            InfoRow("Quantization", model.quantization ?: "—")
            InfoRow("File size", Format.bytes(model.sizeBytes))
            InfoRow("Trained context", model.trainedContext?.toString() ?: "—")
            InfoRow("Source", if (model.source == ModelSource.IMPORT) "Imported file" else "Verified catalog")
            InfoRow("Added", Format.timestamp(model.addedAt))
            Text("File", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
            Text(model.path, style = MaterialTheme.typography.bodySmall)
            Text("SHA-256", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
            Text(model.sha256 ?: "—", style = MaterialTheme.typography.bodySmall)

            Text("Per-model settings", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 20.dp))
            Text("Leave on \"Default\" to use the values from Settings.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)

            Text("Context length: ${ctx ?: "Default (${settings.contextLength})"}", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = ctx == null, onClick = { ctx = null }, label = { Text("Default") })
                AppSettings.CONTEXT_CHOICES.filter { it <= (model.trainedContext ?: 32768) }.take(4).forEach { c ->
                    FilterChip(selected = ctx == c, onClick = { ctx = c }, label = { Text("$c") })
                }
            }
            Text("Temperature: ${temp?.let { "%.2f".format(it) } ?: "Default (${"%.2f".format(settings.temperature)})"}",
                style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp))
            Slider(value = temp ?: settings.temperature, onValueChange = { temp = it }, valueRange = 0f..1.5f)
            Text("Max output tokens: ${maxTok ?: "Default (${settings.maxTokens})"}", style = MaterialTheme.typography.labelLarge)
            Slider(
                value = (maxTok ?: settings.maxTokens).toFloat(),
                onValueChange = { maxTok = (it / 64).toInt() * 64 },
                valueRange = 64f..4096f,
            )
            Row {
                TextButton(onClick = { ctx = null; temp = null; maxTok = null }) { Text("Reset to defaults") }
                Spacer(Modifier.weight(1f))
                Button(onClick = { onSave(ctx, temp, maxTok); onDismiss() }) { Text("Save") }
            }
            Text("Context changes apply the next time this model is loaded.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
