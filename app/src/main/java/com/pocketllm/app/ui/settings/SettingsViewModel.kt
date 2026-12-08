package com.pocketllm.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pocketllm.app.AppContainer
import com.pocketllm.app.BuildConfig
import com.pocketllm.app.data.db.DownloadEntity
import com.pocketllm.app.data.db.ModelEntity
import com.pocketllm.app.data.settings.AppSettings
import com.pocketllm.app.models.ModelCatalog
import com.pocketllm.app.system.MemorySnapshot
import com.pocketllm.app.system.StorageSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

class SettingsViewModel(private val c: AppContainer) : ViewModel() {
    val settings: StateFlow<AppSettings> =
        c.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())
    val installed: StateFlow<List<ModelEntity>> =
        c.models.installed.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val downloads: StateFlow<List<DownloadEntity>> =
        c.downloads.downloads.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _storage = MutableStateFlow(c.device.storage(c.models.modelsDir))
    val storage: StateFlow<StorageSnapshot> = _storage.asStateFlow()
    private val _orphans = MutableStateFlow<List<File>>(emptyList())
    val orphans: StateFlow<List<File>> = _orphans.asStateFlow()

    val cpuCores: Int = c.device.cpuCores
    val deviceName: String = c.device.deviceName
    val memory: MemorySnapshot get() = c.device.memory()
    val modelsDir: String = c.models.modelsDir.absolutePath
    val appVersion: String = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
    val llamaVersion: String = "${BuildConfig.LLAMA_CPP_TAG} (${BuildConfig.LLAMA_CPP_COMMIT.take(10)})"
    val nativeInfo: String by lazy { if (c.engine.isNativeAvailable) c.engine.systemInfo() else "Native library not loaded" }

    fun update(transform: (AppSettings) -> AppSettings) = viewModelScope.launch { c.settings.update(transform) }
    fun resetGeneration() = viewModelScope.launch { c.settings.resetGeneration() }

    fun refreshStorage() = viewModelScope.launch {
        _storage.value = c.device.storage(c.models.modelsDir)
        // Partial downloads are listed separately; everything else unknown counts as orphaned.
        val activeParts = downloads.value
            .mapNotNull { ModelCatalog.byId(it.catalogId)?.fileName?.plus(".part") }
            .toSet()
        _orphans.value = c.models.orphanFiles().filterNot { it.name in activeParts }
    }

    fun deleteOrphans() = viewModelScope.launch {
        _orphans.value.forEach { it.delete() }
        refreshStorage()
    }

    fun deleteModel(model: ModelEntity) = viewModelScope.launch {
        if (c.engine.loadedInfo?.modelId == model.id) {
            c.chat.stopAndJoin(); c.engine.unload()
        }
        c.models.delete(model)
        refreshStorage()
    }
}
