package com.pocketllm.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pocketllm.app.inference.ChatTurn
import com.pocketllm.app.inference.GenerationParams
import com.pocketllm.app.inference.InferenceEngine
import com.pocketllm.app.inference.LlamaBridge
import com.pocketllm.app.inference.LoadParams
import com.pocketllm.app.inference.Role
import com.pocketllm.app.inference.StopReason
import com.pocketllm.app.system.DeviceMonitor
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Real llama.cpp inference on the device. Needs a GGUF model copied to the app's external
 * files directory first (no network is used by these tests):
 *
 *   adb push Qwen3-1.7B-Q4_K_M.gguf /sdcard/Android/data/com.pocketllm.app.debug/files/test-model.gguf
 *   ./gradlew connectedDebugAndroidTest
 *
 * Without the file, the model tests are skipped (reported as "assumption failed").
 */
@RunWith(AndroidJUnit4::class)
class RealInferenceTest {
    private lateinit var model: File

    @Before
    fun setUp() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val arg = InstrumentationRegistry.getArguments().getString("modelPath")
        model = arg?.let(::File) ?: File(ctx.getExternalFilesDir(null), "test-model.gguf")
    }

    @Test
    fun nativeLibraryLoads() {
        assertTrue(LlamaBridge.nativeLoadError() ?: "", LlamaBridge.isNativeLoaded())
        LlamaBridge.ensureInitialised()
        val info = LlamaBridge.nativeSystemInfo()
        assertTrue(info, info.contains("CPU"))
    }

    @Test
    fun loadTemplateGenerateUnload() = runBlocking {
        assumeTrue("Push a model to ${model.path}", model.isFile)
        val engine = InferenceEngine()
        val info = engine.load("test", "test", model.path, LoadParams(contextLength = 2048, threads = 4)).getOrThrow()
        assertTrue(info.loadMillis > 0)
        assertTrue(info.hasChatTemplate)

        val prompt = engine.withSession { h ->
            engine.buildPromptLocked(h, listOf(ChatTurn(Role.USER, "What is the capital of France? Answer in one word.")), info.family, false)
        }
        val tokens = engine.withSession { h -> engine.countTokensLocked(h, prompt) }
        assertTrue("tokenizer returned $tokens", tokens in 8..200)

        val out = StringBuilder()
        var chunks = 0
        val stats = engine.generate(prompt, GenerationParams(maxTokens = 48, temperature = 0f)) { chunks++; out.append(it) }
        android.util.Log.i("RealInferenceTest", "reply='$out' stats=$stats")
        assertTrue("streamed $chunks chunks", chunks > 1)
        assertTrue(out.toString(), out.contains("Paris", ignoreCase = true))
        assertTrue(stats.generationTokensPerSecond > 0.5)

        engine.unload()
    }

    @Test
    fun stopInterruptsGeneration() = runBlocking {
        assumeTrue(model.isFile)
        val engine = InferenceEngine()
        val info = engine.load("test", "test", model.path, LoadParams()).getOrThrow()
        val prompt = engine.withSession { h ->
            engine.buildPromptLocked(h, listOf(ChatTurn(Role.USER, "Write a very long story about the sea.")), info.family, false)
        }
        val job = async { engine.generate(prompt, GenerationParams(maxTokens = 1000)) { } }
        delay(2_000)
        engine.stop()
        val stats = job.await()
        assertEquals(StopReason.USER, stats.stopReason)
        assertTrue(stats.generatedTokens < 1000)
        engine.unload()
    }

    @Test
    fun repeatedLoadUnloadDoesNotLeak() = runBlocking {
        assumeTrue(model.isFile)
        val engine = InferenceEngine()
        engine.load("t", "t", model.path, LoadParams()).getOrThrow()
        engine.unload()
        val baseline = DeviceMonitor.processRssBytes() ?: return@runBlocking
        repeat(3) {
            engine.load("t", "t", model.path, LoadParams()).getOrThrow()
            engine.unload()
        }
        val after = DeviceMonitor.processRssBytes() ?: return@runBlocking
        android.util.Log.i("RealInferenceTest", "RSS baseline=$baseline after=$after")
        assertTrue("RSS grew from $baseline to $after", after - baseline < 150L * 1024 * 1024)
    }
}
