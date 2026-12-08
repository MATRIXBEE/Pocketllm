// HOST TEST ONLY. Runs the real LlamaBridge.kt against the real pocketllm_jni.cpp
// linked with fake_llama.cpp (scripted output, no model). Verifies JNI signatures,
// UTF-8 streaming, KV prefix reuse, cancellation and native object cleanup.
import com.pocketllm.app.inference.LlamaBridge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

object HostProbe {
    init { check(LlamaBridge.isNativeLoaded()) }  // the probes live in the same .so
    @JvmStatic external fun liveObjects(): Int
    @JvmStatic external fun decodedTokens(): Long
    @JvmStatic external fun setDecodeDelayMs(ms: Int)
}

class HostBridgeTest {
    private val expectedReply = "Hello 👋 नमस्ते!"
    private val modelFile = File.createTempFile("fake", ".gguf").apply { writeText("GGUF"); deleteOnExit() }

    private fun load(): Long {
        LlamaBridge.ensureInitialised()
        val progress = mutableListOf<Float>()
        val h = LlamaBridge.nativeLoadModel(modelFile.absolutePath, 2048, 4, 256, 0, true) { progress += it; true }
        assertTrue(h != 0L)
        assertEquals(listOf(0.5f, 1.0f), progress)
        return h
    }

    private fun template(h: Long, vararg msgs: Pair<String, String>): ByteArray =
        LlamaBridge.nativeApplyTemplate(h, msgs.map { it.first }.toTypedArray(),
            msgs.map { it.second.toByteArray(Charsets.UTF_8) }.toTypedArray(), true)

    private fun generate(h: Long, prompt: ByteArray, onChunk: (String) -> Boolean = { true }): Pair<String, LongArray> {
        val sb = StringBuilder()
        val stats = LlamaBridge.nativeGenerate(h, prompt, 256, 0.7f, 40, 0.95f, 0.05f, 1.1f, 64, 42) { bytes ->
            val s = String(bytes, Charsets.UTF_8)
            assertTrue("chunk must be valid UTF-8: $s", !s.contains('�'))
            sb.append(s); onChunk(s)
        }
        return sb.toString() to stats
    }

    @Test fun nativeLibraryLoads() {
        assertTrue(LlamaBridge.nativeLoadError() ?: "", LlamaBridge.isNativeLoaded())
        LlamaBridge.ensureInitialised()
        assertEquals("FAKE HOST BACKEND", LlamaBridge.nativeSystemInfo())
    }

    @Test fun loadInfoGenerateUnload() {
        val before = HostProbe.liveObjects()
        val h = load()
        val info = LlamaBridge.pairsToMap(LlamaBridge.nativeModelInfo(h))
        assertEquals("qwen3", info["architecture"])
        assertEquals("2048", info["n_ctx"])
        assertEquals("Fake ? Model", info["name"])   // 4-byte UTF-8 is replaced for jstring safety
        assertEquals(2048, LlamaBridge.nativeContextLength(h))

        val prompt = template(h, "system" to "Be brief.", "user" to "Say hi 😀")
        assertTrue(String(prompt, Charsets.UTF_8).endsWith("<|im_start|>assistant\n"))
        assertEquals(prompt.size + 1, LlamaBridge.nativeCountTokens(h, prompt))  // byte tokens + BOS

        val (text, stats) = generate(h, prompt)
        assertEquals(expectedReply, text)
        assertEquals(6, stats.size)
        assertEquals((prompt.size + 1).toLong(), stats[0])
        assertEquals(0L, stats[1])                                   // nothing cached yet
        assertEquals(expectedReply.toByteArray(Charsets.UTF_8).size.toLong(), stats[3])
        assertEquals(0L, stats[5])                                   // EOS
        LlamaBridge.nativeFreeModel(h)
        assertEquals(before, HostProbe.liveObjects())
    }

    @Test fun secondTurnReusesKvPrefix() {
        val h = load()
        val p1 = template(h, "user" to "first question")
        val (a1, _) = generate(h, p1)
        val p2 = template(h, "user" to "first question", "assistant" to a1, "user" to "second")
        val decodedBefore = HostProbe.decodedTokens()
        val (_, stats) = generate(h, p2)
        val promptDecoded = HostProbe.decodedTokens() - decodedBefore - stats[3]
        assertTrue("prefix should be reused, reused=${stats[1]}", stats[1] > p1.size)
        assertEquals(stats[0] - stats[1], promptDecoded)
        LlamaBridge.nativeFreeModel(h)
    }

    @Test fun listenerCanStopGeneration() {
        val h = load()
        var chunks = 0
        val (text, stats) = generate(h, template(h, "user" to "x")) { chunks++; chunks < 3 }
        assertEquals(3, chunks)
        assertEquals("Hel", text)
        assertEquals(2L, stats[5])  // STOP_USER
        // The session stays usable after a stop.
        val (again, _) = generate(h, template(h, "user" to "y"))
        assertEquals(expectedReply, again)
        LlamaBridge.nativeFreeModel(h)
    }

    @Test fun requestStopFromAnotherThread() {
        val h = load()
        HostProbe.setDecodeDelayMs(20)
        try {
            val started = AtomicBoolean(false)
            val stopper = thread { while (!started.get()) Thread.sleep(1); Thread.sleep(60); LlamaBridge.nativeRequestStop(h) }
            val (text, stats) = generate(h, template(h, "user" to "z")) { started.set(true); true }
            stopper.join()
            assertEquals(2L, stats[5])
            assertTrue(text.length < expectedReply.length)
        } finally { HostProbe.setDecodeDelayMs(0) }
        LlamaBridge.nativeFreeModel(h)
    }

    @Test fun listenerExceptionPropagatesAndSessionSurvives() {
        val h = load()
        try {
            generate(h, template(h, "user" to "boom")) { throw IllegalArgumentException("from listener") }
            fail("expected exception")
        } catch (e: IllegalArgumentException) { assertEquals("from listener", e.message) }
        assertEquals(expectedReply, generate(h, template(h, "user" to "ok")).first)
        LlamaBridge.nativeFreeModel(h)
    }

    @Test fun promptLargerThanContextIsRejected() {
        val h = load()
        val big = "a".repeat(3000).toByteArray()
        try { generate(h, big); fail("expected IllegalStateException") }
        catch (e: IllegalStateException) { assertTrue(e.message!!.contains("context window")) }
        LlamaBridge.nativeFreeModel(h)
    }

    @Test fun loadFailuresThrowInsteadOfCrashing() {
        LlamaBridge.ensureInitialised()
        try { LlamaBridge.nativeLoadModel("/nonexistent/fail.gguf", 2048, 4, 256, 0, true, null); fail() }
        catch (e: IllegalStateException) { assertTrue(e.message!!.contains("could not load")) }
        try { LlamaBridge.nativeLoadModel(modelFile.absolutePath, 2048, 4, 256, 0, true) { false }; fail() }
        catch (e: IllegalStateException) { }
        try { LlamaBridge.nativeLoadModel("", 2048, 4, 256, 0, true, null); fail() }
        catch (e: IllegalArgumentException) { }
    }

    @Test fun repeatedLoadUnloadDoesNotLeak() {
        val before = HostProbe.liveObjects()
        repeat(50) { val h = load(); generate(h, template(h, "user" to "q$it")); LlamaBridge.nativeFreeModel(h) }
        assertEquals(before, HostProbe.liveObjects())
    }

    @Test fun validateModel() {
        LlamaBridge.ensureInitialised()
        val v = LlamaBridge.pairsToMap(LlamaBridge.nativeValidateModel(modelFile.absolutePath))
        assertEquals("qwen3", v["architecture"])
        assertEquals("true", v["has_chat_template"])
        try { LlamaBridge.nativeValidateModel("/x/fail.gguf"); fail() } catch (e: IllegalStateException) { }
    }
}
