package com.pocketllm.app.benchmarks

import android.os.Build
import com.pocketllm.app.BuildConfig
import com.pocketllm.app.data.db.BenchmarkDao
import com.pocketllm.app.data.db.BenchmarkEntity
import com.pocketllm.app.inference.ChatTurn
import com.pocketllm.app.inference.GenerationParams
import com.pocketllm.app.inference.InferenceEngine
import com.pocketllm.app.inference.Role
import com.pocketllm.app.system.DeviceMonitor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

sealed interface BenchmarkState {
    data object Idle : BenchmarkState
    data class Running(val phase: String, val generated: Int) : BenchmarkState
    data class Failed(val message: String) : BenchmarkState
}

/**
 * Measures the currently loaded model on this device. Every number stored comes from a
 * real run: llama.cpp prompt/generation timings, the measured load time, and /proc RSS.
 */
class BenchmarkRunner(
    private val scope: CoroutineScope,
    private val engine: InferenceEngine,
    private val device: DeviceMonitor,
    private val dao: BenchmarkDao,
) {
    private val _state = MutableStateFlow<BenchmarkState>(BenchmarkState.Idle)
    val state: StateFlow<BenchmarkState> = _state.asStateFlow()

    val results = dao.observeAll()

    suspend fun run(generateTokens: Int = 128): Result<BenchmarkEntity> {
        val info = engine.loadedInfo ?: return Result.failure(IllegalStateException("Load a model first"))
        _state.value = BenchmarkState.Running("Processing prompt", 0)
        val rssBefore = DeviceMonitor.processRssBytes()
        var peak = rssBefore ?: 0L
        val sampler = scope.launch {
            while (isActive) {
                DeviceMonitor.processRssBytes()?.let { if (it > peak) peak = it }
                delay(200)
            }
        }
        return try {
            // A unique prefix forces full prompt evaluation instead of reusing cached tokens.
            val nonce = System.nanoTime()
            val prompt = engine.withSession { h ->
                engine.buildPromptLocked(
                    h,
                    listOf(ChatTurn(Role.USER, "Benchmark run $nonce. $PROMPT")),
                    info.family,
                    thinking = false,
                )
            }
            var count = 0
            val stats = engine.generate(
                prompt,
                GenerationParams(maxTokens = generateTokens, temperature = 0f, repeatPenalty = 1f),
            ) {
                count++
                _state.value = BenchmarkState.Running("Generating", count)
            }
            sampler.cancel()
            val mem = device.memory()
            val entity = BenchmarkEntity(
                modelId = info.modelId,
                modelName = info.displayName,
                createdAt = System.currentTimeMillis(),
                loadMillis = info.loadMillis,
                contextLength = info.contextLength,
                threads = info.threads,
                modelSizeBytes = info.sizeBytes,
                promptTokens = stats.evaluatedPromptTokens,
                promptMillis = stats.promptMillis,
                generatedTokens = stats.generatedTokens,
                generationMillis = stats.generationMillis,
                rssBeforeBytes = rssBefore,
                rssPeakBytes = peak.takeIf { it > 0 },
                rssAfterBytes = mem.processRssBytes,
                availRamBytes = mem.availableBytes,
                thermalStatus = device.currentThermalStatus().takeIf { it >= 0 },
                deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}",
                llamaTag = BuildConfig.LLAMA_CPP_TAG,
            )
            dao.insert(entity)
            _state.value = BenchmarkState.Idle
            Result.success(entity)
        } catch (e: Throwable) {
            sampler.cancel()
            _state.value = BenchmarkState.Failed(InferenceEngine.friendlyError(e))
            if (e is kotlinx.coroutines.CancellationException) throw e
            Result.failure(e)
        }
    }

    fun stop() = engine.stop()

    suspend fun delete(id: Long) = dao.delete(id)

    suspend fun clear() = dao.deleteAll()

    companion object {
        /** Fixed prompt (~200 tokens) so results are comparable between runs and models. */
        const val PROMPT =
            "Read the following passage and then write a detailed, well structured explanation " +
                "of it for a curious high-school student. Passage: The history of computing spans " +
                "mechanical calculators, the analytical engine designed by Charles Babbage, the " +
                "programmable electronic computers built during the Second World War, the invention " +
                "of the transistor in 1947, integrated circuits in the late 1950s, and the " +
                "microprocessor in 1971. Each step reduced the size and cost of computation while " +
                "increasing its speed by many orders of magnitude, which eventually made personal " +
                "computers and smartphones possible. Today, phones contain processors with billions " +
                "of transistors and can even run language models locally. Explain each stage, why it " +
                "mattered, and how the stages connect to one another."
    }
}
