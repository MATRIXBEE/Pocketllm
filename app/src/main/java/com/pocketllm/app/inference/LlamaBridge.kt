package com.pocketllm.app.inference

object LlamaBridge {

    @Volatile
    private var nativeAvailable: Boolean = false

    init {
        nativeAvailable = try {
            System.loadLibrary("pocketllm")
            true
        } catch (_: UnsatisfiedLinkError) {
            false
        }
    }

    fun isNativeLoaded(): Boolean = nativeAvailable

    external fun nativeBuildId(): String

    fun nativeBuildIdOrNull(): String? =
        if (nativeAvailable) runCatching { nativeBuildId() }.getOrNull() else null

    fun loadModel(path: String): Nothing = throw NotYetImplementedException("loadModel")

    fun unloadModel(): Nothing = throw NotYetImplementedException("unloadModel")

    fun generate(prompt: String): Nothing = throw NotYetImplementedException("generate")

    fun stopGeneration(): Nothing = throw NotYetImplementedException("stopGeneration")
}
