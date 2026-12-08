package com.pocketllm.app.ui.models

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pocketllm.app.AppContainer
import com.pocketllm.app.data.db.DownloadEntity
import com.pocketllm.app.data.db.ModelEntity
import com.pocketllm.app.data.settings.AppSettings
import com.pocketllm.app.inference.ModelState
import com.pocketllm.app.models.CatalogModel
import com.pocketllm.app.models.ImportState
import com.pocketllm.app.models.MemoryCheck
import com.pocketllm.app.models.MemoryEstimator
import com.pocketllm.app.models.ModelCatalog
import com.pocketllm.app.system.MemorySnapshot
import com.pocketllm.app.system.StorageSnapshot
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class ModelsViewModel(private val c: AppContainer) : ViewModel() {

    val catalog: List<CatalogModel> = ModelCatalog.models
    val modelState: StateFlow<ModelState> = c.engine.state
    val importState: StateFlow<ImportState> = c.importer.state

    val installed: StateFlow<List<ModelEntity>> =
        c.models.installed.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val downloads: StateFlow<Map<String, DownloadEntity>> = c.downloads.downloads
        .map { list -> list.associateBy { it.catalogId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val settings: StateFlow<AppSettings> =
        c.settings.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    private val _memory = MutableStateFlow(c.device.memory())
    val memory: StateFlow<MemorySnapshot> = _memory.asStateFlow()

    private val _storage = MutableStateFlow(c.device.storage(c.models.modelsDir))
    val storage: StateFlow<StorageSnapshot> = _storage.asStateFlow()

    private var importJob: Job? = null

    init {
        viewModelScope.launch {
            while (isActive) {
                _memory.value = c.device.memory()
                _storage.value = c.device.storage(c.models.modelsDir)
                delay(3_000)
            }
        }
    }

    /** Estimated RAM requirement vs total device RAM, for catalog compatibility badges. */
    fun catalogFit(model: CatalogModel, contextLength: Int): MemoryEstimator.Risk {
        val required = MemoryEstimator.estimateBytes(model.sizeBytes, contextLength)
        // Compare with what is realistically free on a phone, not the total.
        val usable = maxOf(_memory.value.availableBytes, (_memory.value.totalBytes * 0.45).toLong())
        return MemoryEstimator.assess(required, usable)
    }

    fun download(model: CatalogModel) = viewModelScope.launch { c.downloads.start(model) }
    fun pause(model: CatalogModel) = viewModelScope.launch { c.downloads.pause(model) }
    fun cancel(model: CatalogModel) = viewModelScope.launch { c.downloads.cancel(model) }

    suspend fun memoryCheck(model: ModelEntity): MemoryCheck = c.loader.memoryCheck(model)
    fun load(model: ModelEntity) = c.loader.load(model)
    fun unload() = c.loader.unload()

    fun rename(model: ModelEntity, name: String) = viewModelScope.launch { c.models.rename(model.id, name) }

    fun setDefault(model: ModelEntity?) = viewModelScope.launch {
        c.settings.update { it.copy(defaultModelId = model?.id) }
    }

    fun saveOverrides(model: ModelEntity, context: Int?, temperature: Float?, maxTokens: Int?) =
        viewModelScope.launch { c.models.setOverrides(model.id, context, temperature, maxTokens) }

    fun delete(model: ModelEntity) = viewModelScope.launch {
        if (c.engine.loadedInfo?.modelId == model.id) {
            c.chat.stopAndJoin()
            c.engine.unload()
        }
        c.models.delete(model)
        if (c.settings.current().defaultModelId == model.id) c.settings.update { it.copy(defaultModelId = null) }
        _storage.value = c.device.storage(c.models.modelsDir)
    }

    fun import(uri: Uri) {
        importJob?.cancel()
        importJob = viewModelScope.launch { c.importer.import(uri) }
    }

    fun cancelImport() {
        importJob?.cancel()
        c.importer.reset()
    }

    fun dismissImport() = c.importer.reset()
}
