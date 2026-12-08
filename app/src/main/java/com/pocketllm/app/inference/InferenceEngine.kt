package com.pocketllm.app.inference

import android.util.Log
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors
import kotlin.coroutines.coroutineContext

sealed interface ModelState {
    data object NotLoaded : ModelState
    data class Loading(val modelId: String, val displayName: String, val progress: Float) : ModelState
    data class Loaded(val info: LoadedModelInfo) : ModelState
    data class Failed(val modelId: String?, val message: String) : ModelState
}

/**
 * Owns the native llama.cpp session. Exactly one model is resident at a time, and every
 * native call runs on one dedicated thread, never on the main thread. Calls are serialised
 * by [mutex]; [stop] is the only method that is safe to call concurrently with generation.
 */
class InferenceEngine(
    private val dispatcher: CoroutineDispatcher = Executors.newSingleThreadExecutor { r ->
        Thread(r, "pocketllm-inference").apply { isDaemon = true }
    }.asCoroutineDispatcher(),
) {
    private val mutex = Mutex()

    @Volatile
    private var handle: Long = 0L

    @Volatile
    private var cancelLoad = false

    private val _state = MutableStateFlow<ModelState>(ModelState.NotLoaded)
    val state: StateFlow<ModelState> = _state.asStateFlow()

    private val _generating = MutableStateFlow(false)
    val generating: StateFlow<Boolean> = _generating.asStateFlow()

    val loadedInfo: LoadedModelInfo? get() = (_state.value as? ModelState.Loaded)?.info

    val isNativeAvailable: Boolean get() = LlamaBridge.isNativeLoaded()

    fun systemInfo(): String = runCatching {
        LlamaBridge.ensureInitialised(); LlamaBridge.nativeSystemInfo()
    }.getOrElse { "unavailable: ${it.message}" }

    /**
     * Stops generation, releases the previous model and context, then loads [path].
     * Never leaves two models resident.
     */
    suspend fun load(
        modelId: String,
        displayName: String,
        path: String,
        params: LoadParams,
    ): Result<LoadedModelInfo> {
        stop()
        cancelLoad = false
        return mutex.withLock {
            withContext(dispatcher) {
                runCatching {
                    LlamaBridge.ensureInitialised()
                    releaseLocked()
                    require(File(path).isFile) { "Model file is missing: $path" }
                    _state.value = ModelState.Loading(modelId, displayName, 0f)
                    val t0 = System.nanoTime()
                    val h = LlamaBridge.nativeLoadModel(
                        path, params.contextLength, params.threads, params.batchSize,
                        params.gpuLayers, params.useMmap,
                    ) { p ->
                        _state.value = ModelState.Loading(modelId, displayName, p.coerceIn(0f, 1f))
                        !cancelLoad
                    }
                    val loadMillis = (System.nanoTime() - t0) / 1_000_000
                    handle = h
                    val kv = LlamaBridge.pairsToMap(LlamaBridge.nativeModelInfo(h))
                    val arch = kv["architecture"].orEmpty()
                    LoadedModelInfo(
                        modelId = modelId,
                        displayName = displayName,
                        path = path,
                        architecture = arch,
                        family = ModelFamily.fromArchitecture(arch),
                        description = kv["description"].orEmpty(),
                        parameterCount = kv["n_params"]?.toLongOrNull() ?: 0L,
                        sizeBytes = kv["size_bytes"]?.toLongOrNull() ?: 0L,
                        contextLength = kv["n_ctx"]?.toIntOrNull() ?: params.contextLength,
                        trainedContextLength = kv["n_ctx_train"]?.toIntOrNull() ?: 0,
                        hasChatTemplate = kv["has_chat_template"] == "true",
                        loadMillis = loadMillis,
                        threads = params.threads,
                    )
                }.onSuccess { info ->
                    Log.i(TAG, "Loaded ${info.displayName} in ${info.loadMillis} ms, ctx=${info.contextLength}")
                    _state.value = ModelState.Loaded(info)
                }.onFailure { e ->
                    Log.e(TAG, "Load failed", e)
                    releaseLocked()
                    _state.value = if (cancelLoad) ModelState.NotLoaded
                    else ModelState.Failed(modelId, friendlyError(e))
                }
            }
        }
    }

    fun cancelLoading() {
        cancelLoad = true
    }

    /** Stops generation and frees model + context memory. */
    suspend fun unload() {
        stop()
        cancelLoad = true
        mutex.withLock {
            withContext(dispatcher) { releaseLocked() }
        }
        _state.value = ModelState.NotLoaded
    }

    /** Thread-safe. Interrupts prompt processing or token generation within one token. */
    fun stop() {
        val h = handle
        if (h != 0L) LlamaBridge.nativeRequestStop(h)
    }

    /** Runs [block] on the inference thread with exclusive access to the native handle. */
    suspend fun <T> withSession(block: (handle: Long) -> T): T = mutex.withLock {
        withContext(dispatcher) {
            val h = handle
            check(h != 0L) { "No model is loaded" }
            block(h)
        }
    }

    /** Applies the GGUF chat template (plus the Qwen3 no-think suffix when required). */
    fun buildPromptLocked(handle: Long, turns: List<ChatTurn>, family: ModelFamily, thinking: Boolean): String {
        val roles = turns.map { it.role.wire }.toTypedArray()
        val contents = turns.map { it.content.toByteArray(Charsets.UTF_8) }.toTypedArray()
        val templated = String(LlamaBridge.nativeApplyTemplate(handle, roles, contents, true), Charsets.UTF_8)
        return templated + ChatFormat.generationSuffix(family, thinking)
    }

    fun countTokensLocked(handle: Long, text: String): Int =
        LlamaBridge.nativeCountTokens(handle, text.toByteArray(Charsets.UTF_8))

    /**
     * Generates a completion for an already-templated [prompt]. [onText] receives valid
     * UTF-8 text chunks on the inference thread. Returns real measured statistics.
     */
    suspend fun generate(prompt: String, params: GenerationParams, onText: (String) -> Unit): GenerationStats =
        mutex.withLock {
            withContext(dispatcher) {
                val h = handle
                check(h != 0L) { "No model is loaded" }
                val job = coroutineContext.job
                _generating.value = true
                try {
                    val raw = LlamaBridge.nativeGenerate(
                        h, prompt.toByteArray(Charsets.UTF_8), params.maxTokens, params.temperature,
                        params.topK, params.topP, params.minP, params.repeatPenalty, params.repeatLastN,
                        params.seed,
                    ) { bytes ->
                        if (!job.isActive) {
                            false
                        } else {
                            onText(String(bytes, Charsets.UTF_8))
                            true
                        }
                    }
                    GenerationStats.fromNative(raw)
                } finally {
                    _generating.value = false
                }
            }
        }

    /** Vocabulary-only load to let llama.cpp itself validate a GGUF file. */
    suspend fun validate(path: String): Map<String, String> = withContext(dispatcher) {
        LlamaBridge.ensureInitialised()
        LlamaBridge.pairsToMap(LlamaBridge.nativeValidateModel(path))
    }

    private fun releaseLocked() {
        val h = handle
        if (h != 0L) {
            handle = 0L
            LlamaBridge.nativeFreeModel(h)
            Log.i(TAG, "Released native model and context")
        }
    }

    companion object {
        private const val TAG = "InferenceEngine"

        fun friendlyError(e: Throwable): String = when (e) {
            is OutOfMemoryError -> "Not enough memory to load this model. Close other apps, " +
                "lower the context length, or choose a smaller model."
            is UnsatisfiedLinkError -> "The native inference library is missing from this build."
            else -> e.message ?: e.javaClass.simpleName
        }
    }
}
