package com.pocketllm.app.inference

/**
 * Raw JNI surface of libpocketllm.so (see app/src/main/cpp/pocketllm_jni.cpp).
 *
 * Do not call these directly from UI code: [InferenceEngine] owns the single inference
 * thread and the native handle, and guarantees the threading contract documented in the
 * C++ file. Text crosses the boundary as UTF-8 byte arrays because JNI's modified UTF-8
 * cannot carry 4-byte sequences such as emoji.
 */
object LlamaBridge {

    /** Receives generated text. Return false to stop generation. Called on the inference thread. */
    fun interface TokenListener {
        fun onToken(utf8: ByteArray): Boolean
    }

    /** Receives model-load progress in [0, 1]. Return false to cancel loading. */
    fun interface LoadProgressListener {
        fun onProgress(progress: Float): Boolean
    }

    @Volatile
    private var loadError: Throwable? = null

    @Volatile
    private var initialised = false

    private val nativeLoaded: Boolean = try {
        System.loadLibrary("pocketllm")
        true
    } catch (t: UnsatisfiedLinkError) {
        loadError = t
        false
    }

    fun isNativeLoaded(): Boolean = nativeLoaded

    fun nativeLoadError(): String? = loadError?.message

    /** Initialises the llama.cpp backend once per process. Safe to call repeatedly. */
    @Synchronized
    fun ensureInitialised() {
        check(nativeLoaded) { "Native library failed to load: ${loadError?.message}" }
        if (!initialised) {
            nativeInit()
            initialised = true
        }
    }

    // ---- JNI ---------------------------------------------------------------------------

    @JvmStatic external fun nativeInit()

    @JvmStatic external fun nativeSystemInfo(): String

    @JvmStatic external fun nativeLoadModel(
        path: String,
        nCtx: Int,
        nThreads: Int,
        nBatch: Int,
        nGpuLayers: Int,
        useMmap: Boolean,
        progress: LoadProgressListener?,
    ): Long

    @JvmStatic external fun nativeFreeModel(handle: Long)

    @JvmStatic external fun nativeRequestStop(handle: Long)

    @JvmStatic external fun nativeModelInfo(handle: Long): Array<String>

    @JvmStatic external fun nativeApplyTemplate(
        handle: Long,
        roles: Array<String>,
        contents: Array<ByteArray>,
        addAssistant: Boolean,
    ): ByteArray

    @JvmStatic external fun nativeCountTokens(handle: Long, text: ByteArray): Int

    @JvmStatic external fun nativeContextLength(handle: Long): Int

    /**
     * @return [promptTokens, reusedTokens, promptMicros, generatedTokens, generationMicros, stopReason]
     */
    @JvmStatic external fun nativeGenerate(
        handle: Long,
        prompt: ByteArray,
        maxTokens: Int,
        temperature: Float,
        topK: Int,
        topP: Float,
        minP: Float,
        repeatPenalty: Float,
        repeatLastN: Int,
        seed: Int,
        listener: TokenListener,
    ): LongArray

    @JvmStatic external fun nativeValidateModel(path: String): Array<String>

    /** Turns the flattened [k0, v0, k1, v1, ...] arrays returned by native code into a map. */
    fun pairsToMap(flat: Array<String>): Map<String, String> {
        val out = LinkedHashMap<String, String>(flat.size / 2)
        var i = 0
        while (i + 1 < flat.size) {
            out[flat[i]] = flat[i + 1]
            i += 2
        }
        return out
    }
}
