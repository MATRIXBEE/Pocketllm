package com.pocketllm.app

import com.pocketllm.app.models.GgufFormatException
import com.pocketllm.app.models.GgufHeader
import com.pocketllm.app.models.MemoryEstimator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Builds synthetic GGUF headers byte-by-byte following the GGUF v3 specification. */
class GgufHeaderTest {
    private class W {
        val out = ByteArrayOutputStream()
        private fun le(n: Int) = ByteBuffer.allocate(n).order(ByteOrder.LITTLE_ENDIAN)
        fun u32(v: Int) = apply { out.write(le(4).putInt(v).array()) }
        fun u64(v: Long) = apply { out.write(le(8).putLong(v).array()) }
        fun str(s: String) = apply { val b = s.toByteArray(); u64(b.size.toLong()); out.write(b) }
        fun kvStr(k: String, v: String) = apply { str(k); u32(8); str(v) }
        fun kvU32(k: String, v: Int) = apply { str(k); u32(4); u32(v) }
        fun kvStrArray(k: String, items: List<String>) = apply { str(k); u32(9); u32(8); u64(items.size.toLong()); items.forEach { str(it) } }
        fun kvF32Array(k: String, n: Int) = apply { str(k); u32(9); u32(6); u64(n.toLong()); repeat(n) { u32(0) } }
        fun bytes() = out.toByteArray()
    }

    private fun qwenLike(): ByteArray = W().u32(0x46554747).u32(3).u64(311).u64(9)
        .kvStr("general.architecture", "qwen3")
        .kvStr("general.name", "Qwen3 1.7B")
        .kvU32("general.file_type", 15)
        .kvU32("qwen3.context_length", 40960)
        .kvU32("qwen3.block_count", 28)
        .kvU32("qwen3.attention.head_count", 16)
        .kvU32("qwen3.attention.head_count_kv", 8)
        .kvStrArray("tokenizer.ggml.tokens", List(1000) { "tok$it" })
        .kvF32Array("tokenizer.ggml.scores", 1000)
        .bytes()

    @Test fun parsesMetadataAndSkipsArrays() {
        val info = GgufHeader.read(ByteArrayInputStream(qwenLike()))
        assertEquals(3, info.version)
        assertEquals(311L, info.tensorCount)
        assertEquals("qwen3", info.architecture)
        assertEquals("Qwen3 1.7B", info.name)
        assertEquals("Q4_K_M", info.quantization)
        assertEquals(40960L, info.contextLength)
        assertEquals(28L, info.blockCount)
        assertEquals(8L, info.headCountKv)
    }

    @Test fun rejectsNonGguf() {
        expectFormatError("Not a GGUF") { GgufHeader.read(ByteArrayInputStream("PK\u0003\u0004 zip file".toByteArray())) }
    }

    @Test fun rejectsEmpty() {
        expectFormatError("empty") { GgufHeader.read(ByteArrayInputStream(ByteArray(0))) }
    }

    @Test fun rejectsUnsupportedVersion() {
        expectFormatError("version 1") { GgufHeader.read(ByteArrayInputStream(W().u32(0x46554747).u32(1).u64(0).u64(0).bytes())) }
    }

    @Test fun rejectsTruncatedFile() {
        val full = qwenLike()
        expectFormatError("truncated") { GgufHeader.read(ByteArrayInputStream(full.copyOf(full.size / 2))) }
    }

    @Test fun rejectsFileWithoutArchitecture() {
        val b = W().u32(0x46554747).u32(3).u64(0).u64(1).kvStr("general.name", "x").bytes()
        expectFormatError("architecture") { GgufHeader.read(ByteArrayInputStream(b)) }
    }

    @Test fun kvCacheEstimateForQwen3_1_7B() {
        val info = GgufHeader.read(ByteArrayInputStream(qwenLike()))
        // 28 layers * 8 kv heads * (128 + 128) dims * 2 bytes * 2048 ctx = 234,881,024 bytes
        // head dim falls back to embedding/heads; embedding is absent here so key_length is needed.
        assertEquals(null, MemoryEstimator.kvCacheBytes(info, 2048))
        val withDims = GgufHeader.read(ByteArrayInputStream(W().u32(0x46554747).u32(3).u64(1).u64(5)
            .kvStr("general.architecture", "qwen3").kvU32("qwen3.block_count", 28)
            .kvU32("qwen3.attention.head_count", 16).kvU32("qwen3.attention.head_count_kv", 8)
            .kvU32("qwen3.attention.key_length", 128).bytes()))
        assertEquals(234_881_024L, MemoryEstimator.kvCacheBytes(withDims, 2048))
    }

    @Test fun riskAssessment() {
        assertEquals(MemoryEstimator.Risk.OK, MemoryEstimator.assess(1_000, 4_000))
        assertEquals(MemoryEstimator.Risk.TIGHT, MemoryEstimator.assess(3_500, 4_000))
        assertEquals(MemoryEstimator.Risk.TOO_LARGE, MemoryEstimator.assess(5_000, 4_000))
    }

    private fun expectFormatError(fragment: String, block: () -> Unit) {
        try { block(); fail("expected GgufFormatException") }
        catch (e: GgufFormatException) { assertTrue("'${e.message}' should mention '$fragment'", e.message!!.contains(fragment, ignoreCase = true)) }
    }
}
