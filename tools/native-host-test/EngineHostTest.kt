// HOST TEST ONLY: real InferenceEngine.kt + real JNI bridge + fake llama backend.
import com.pocketllm.app.inference.ChatTurn
import com.pocketllm.app.inference.GenerationParams
import com.pocketllm.app.inference.InferenceEngine
import com.pocketllm.app.inference.LoadParams
import com.pocketllm.app.inference.ModelFamily
import com.pocketllm.app.inference.ModelState
import com.pocketllm.app.inference.Role
import com.pocketllm.app.inference.StopReason
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class EngineHostTest {
    private val file = File.createTempFile("fake", ".gguf").apply { writeText("GGUF"); deleteOnExit() }

    @Test fun loadGenerateSwitchUnload() = runBlocking {
        val e = InferenceEngine()
        val before = HostProbe.liveObjects()
        val info = e.load("m1", "Fake", file.absolutePath, LoadParams(contextLength = 1024)).getOrThrow()
        assertEquals(ModelFamily.QWEN3, info.family)
        assertTrue(e.state.value is ModelState.Loaded)
        val prompt = e.withSession { h -> e.buildPromptLocked(h, listOf(ChatTurn(Role.USER, "hi")), info.family, false) }
        assertTrue(prompt.endsWith("<|im_start|>assistant\n<think>\n\n</think>\n\n"))
        val sb = StringBuilder()
        val stats = e.generate(prompt, GenerationParams()) { sb.append(it) }
        assertTrue(sb.startsWith("Hello"))
        assertEquals(StopReason.EOS, stats.stopReason)
        assertTrue(!e.generating.value)
        // Switching loads a second model after releasing the first: live objects stay at one model+context.
        e.load("m2", "Fake2", file.absolutePath, LoadParams()).getOrThrow()
        assertEquals(before + 2, HostProbe.liveObjects())
        e.unload()
        assertEquals(before, HostProbe.liveObjects())
        assertTrue(e.state.value is ModelState.NotLoaded)
    }

    @Test fun stopFromAnotherCoroutine() = runBlocking {
        val e = InferenceEngine()
        e.load("m", "Fake", file.absolutePath, LoadParams()).getOrThrow()
        HostProbe.setDecodeDelayMs(15)
        try {
            val job = async { e.generate("<|im_start|>user\nx<|im_end|>\n", GenerationParams()) { } }
            delay(120); e.stop()
            assertEquals(StopReason.USER, job.await().stopReason)
        } finally { HostProbe.setDecodeDelayMs(0) }
        e.unload()
    }

    @Test fun unloadDuringGenerationWaitsAndFrees() = runBlocking {
        val e = InferenceEngine()
        val before = HostProbe.liveObjects()
        e.load("m", "Fake", file.absolutePath, LoadParams()).getOrThrow()
        HostProbe.setDecodeDelayMs(15)
        try {
            val job = async { e.generate("x", GenerationParams()) { } }
            delay(80)
            e.unload()            // must stop generation, then free
            job.await()
        } finally { HostProbe.setDecodeDelayMs(0) }
        assertEquals(before, HostProbe.liveObjects())
    }

    @Test fun missingFileFailsCleanly() = runBlocking {
        val e = InferenceEngine()
        val r = e.load("x", "X", "/no/such/file.gguf", LoadParams())
        assertTrue(r.isFailure)
        assertTrue(e.state.value is ModelState.Failed)
    }
}
