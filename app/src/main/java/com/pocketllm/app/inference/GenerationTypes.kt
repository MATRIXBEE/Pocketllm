package com.pocketllm.app.inference

data class GenerationParams(
    val maxTokens: Int = 1024,
    val temperature: Float = 0.7f,
    val topK: Int = 40,
    val topP: Float = 0.95f,
    val minP: Float = 0.05f,
    val repeatPenalty: Float = 1.1f,
    val repeatLastN: Int = 64,
    val seed: Int = -1,
)

data class LoadParams(
    val contextLength: Int = 2048,
    val threads: Int = 4,
    val batchSize: Int = 256,
    val gpuLayers: Int = 0,
    val useMmap: Boolean = true,
)

enum class StopReason(val code: Long, val label: String) {
    EOS(0, "Finished"),
    MAX_TOKENS(1, "Reached the output limit"),
    USER(2, "Stopped"),
    CONTEXT_FULL(3, "Context window is full");

    companion object {
        fun fromCode(code: Long): StopReason = entries.firstOrNull { it.code == code } ?: EOS
    }
}

data class GenerationStats(
    val promptTokens: Int,
    val reusedTokens: Int,
    val promptMillis: Double,
    val generatedTokens: Int,
    val generationMillis: Double,
    val stopReason: StopReason,
) {
    /** Tokens actually evaluated during prompt processing (excludes the reused KV prefix). */
    val evaluatedPromptTokens: Int get() = (promptTokens - reusedTokens).coerceAtLeast(0)

    val promptTokensPerSecond: Double
        get() = if (promptMillis > 0) evaluatedPromptTokens * 1000.0 / promptMillis else 0.0

    val generationTokensPerSecond: Double
        get() = if (generationMillis > 0) generatedTokens * 1000.0 / generationMillis else 0.0

    companion object {
        fun fromNative(raw: LongArray): GenerationStats {
            require(raw.size >= 6) { "native stats array too short: ${raw.size}" }
            return GenerationStats(
                promptTokens = raw[0].toInt(),
                reusedTokens = raw[1].toInt(),
                promptMillis = raw[2] / 1000.0,
                generatedTokens = raw[3].toInt(),
                generationMillis = raw[4] / 1000.0,
                stopReason = StopReason.fromCode(raw[5]),
            )
        }
    }
}

/** What the loaded model reports about itself (from llama.cpp, not from our catalog). */
data class LoadedModelInfo(
    val modelId: String,
    val displayName: String,
    val path: String,
    val architecture: String,
    val family: ModelFamily,
    val description: String,
    val parameterCount: Long,
    val sizeBytes: Long,
    val contextLength: Int,
    val trainedContextLength: Int,
    val hasChatTemplate: Boolean,
    val loadMillis: Long,
    val threads: Int,
)
