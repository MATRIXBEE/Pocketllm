package com.pocketllm.app.models

import android.util.Log
import com.pocketllm.app.chat.ChatController
import com.pocketllm.app.data.db.ModelEntity
import com.pocketllm.app.data.settings.SettingsRepository
import com.pocketllm.app.inference.InferenceEngine
import com.pocketllm.app.inference.LoadedModelInfo
import com.pocketllm.app.inference.ModelState
import com.pocketllm.app.system.DeviceMonitor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class MemoryCheck(
    val requiredBytes: Long,
    val availableBytes: Long,
    val totalBytes: Long,
    val contextLength: Int,
    val risk: MemoryEstimator.Risk,
)

/**
 * Switching models always follows: stop generation -> release context -> free model ->
 * verify release -> load the next model. Only one model is ever resident.
 */
class ModelLoader(
    private val scope: CoroutineScope,
    private val engine: InferenceEngine,
    private val chat: ChatController,
    private val settings: SettingsRepository,
    private val repo: ModelRepository,
    private val device: DeviceMonitor,
) {
    suspend fun memoryCheck(model: ModelEntity): MemoryCheck = withContext(Dispatchers.IO) {
        val cfg = settings.current()
        val ctx = model.contextOverride ?: cfg.contextLength
        val info = runCatching { File(model.path).inputStream().buffered().use { GgufHeader.read(it) } }.getOrNull()
        val required = MemoryEstimator.estimateBytes(model.sizeBytes, ctx, info)
        val mem = device.memory()
        // If this model (or another) is already resident, its memory is returned on unload.
        val reclaimable = if (engine.loadedInfo != null) (mem.processRssBytes ?: 0L) else 0L
        val available = mem.availableBytes + reclaimable
        MemoryCheck(required, available, mem.totalBytes, ctx, MemoryEstimator.assess(required, available))
    }

    fun load(model: ModelEntity) {
        scope.launch { loadNow(model) }
    }

    suspend fun loadNow(model: ModelEntity): Result<LoadedModelInfo> {
        chat.stopAndJoin()
        val rssBefore = DeviceMonitor.processRssBytes()
        if (engine.loadedInfo != null) {
            engine.unload()
            Log.i(TAG, "Unloaded previous model; RSS ${rssBefore} -> ${DeviceMonitor.processRssBytes()}")
        }
        val cfg = settings.current()
        val result = engine.load(model.id, model.displayName, model.path, cfg.loadParams(model.contextOverride))
        if (result.isSuccess) repo.markUsed(model.id)
        return result
    }

    fun unload() {
        scope.launch {
            chat.stopAndJoin()
            engine.unload()
        }
    }

    /** Called once at startup: loads the default (or most recently used) model if enabled and safe. */
    suspend fun autoLoad() {
        val cfg = settings.current()
        if (!cfg.autoLoadModel || engine.state.value !is ModelState.NotLoaded) return
        val all = repo.all().filter { File(it.path).isFile }
        val model = all.firstOrNull { it.id == cfg.defaultModelId }
            ?: all.maxByOrNull { it.lastUsedAt ?: 0L }?.takeIf { it.lastUsedAt != null }
            ?: return
        val check = memoryCheck(model)
        if (check.risk == MemoryEstimator.Risk.TOO_LARGE) {
            Log.w(TAG, "Skipping auto-load of ${model.displayName}: not enough free memory")
            return
        }
        loadNow(model)
    }

    companion object {
        private const val TAG = "ModelLoader"
    }
}
