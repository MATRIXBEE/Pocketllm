package com.pocketllm.app.models

import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class GgufFormatException(message: String) : IOException(message)

/**
 * Metadata read from a GGUF header. Only scalar and string values are kept; arrays (for
 * example the tokenizer vocabulary) are skipped and recorded by length.
 */
data class GgufInfo(
    val version: Int,
    val tensorCount: Long,
    val metadata: Map<String, Any>,
) {
    val architecture: String? get() = metadata["general.architecture"] as? String
    val name: String? get() = metadata["general.name"] as? String
    val fileType: Long? get() = (metadata["general.file_type"] as? Number)?.toLong()
    val hasChatTemplate: Boolean get() = metadata.containsKey("tokenizer.chat_template")

    private fun archLong(suffix: String): Long? =
        architecture?.let { (metadata["$it.$suffix"] as? Number)?.toLong() }

    val contextLength: Long? get() = archLong("context_length")
    val blockCount: Long? get() = archLong("block_count")
    val embeddingLength: Long? get() = archLong("embedding_length")
    val headCount: Long? get() = archLong("attention.head_count")
    val headCountKv: Long? get() = archLong("attention.head_count_kv") ?: headCount
    val keyLength: Long? get() = archLong("attention.key_length")
    val valueLength: Long? get() = archLong("attention.value_length")

    /** Human readable quantisation from general.file_type (llama_ftype enum values). */
    val quantization: String? get() = fileType?.let { FILE_TYPES[it.toInt()] }

    companion object {
        // Subset of llama_ftype in llama.h (stable numbering).
        val FILE_TYPES = mapOf(
            0 to "F32", 1 to "F16", 2 to "Q4_0", 3 to "Q4_1", 7 to "Q8_0", 8 to "Q5_0", 9 to "Q5_1",
            10 to "Q2_K", 11 to "Q3_K_S", 12 to "Q3_K_M", 13 to "Q3_K_L", 14 to "Q4_K_S", 15 to "Q4_K_M",
            16 to "Q5_K_S", 17 to "Q5_K_M", 18 to "Q6_K", 19 to "IQ2_XXS", 20 to "IQ2_XS", 21 to "Q2_K_S",
            22 to "IQ3_XS", 23 to "IQ3_XXS", 24 to "IQ1_S", 25 to "IQ4_NL", 26 to "IQ3_S", 27 to "IQ3_M",
            28 to "IQ2_S", 29 to "IQ2_M", 30 to "IQ4_XS", 31 to "IQ1_M", 32 to "BF16",
        )
    }
}

/**
 * Streaming GGUF header reader (spec: github.com/ggml-org/ggml/blob/master/docs/gguf.md).
 * Reads only the header and key/value section, never tensor data.
 */
object GgufHeader {
    private const val MAGIC = 0x46554747 // "GGUF" little-endian
    private const val MAX_KV = 100_000L
    private const val MAX_STRING = 64L * 1024 * 1024
    private const val KEEP_STRING = 4096

    private const val T_UINT8 = 0
    private const val T_INT8 = 1
    private const val T_UINT16 = 2
    private const val T_INT16 = 3
    private const val T_UINT32 = 4
    private const val T_INT32 = 5
    private const val T_FLOAT32 = 6
    private const val T_BOOL = 7
    private const val T_STRING = 8
    private const val T_ARRAY = 9
    private const val T_UINT64 = 10
    private const val T_INT64 = 11
    private const val T_FLOAT64 = 12

    fun read(input: InputStream): GgufInfo {
        val r = LeReader(input)
        val magic = try { r.int32() } catch (e: EOFException) { throw GgufFormatException("File is empty or too short to be a GGUF model") }
        if (magic != MAGIC) throw GgufFormatException("Not a GGUF file (missing 'GGUF' signature)")
        val version = r.int32()
        if (version < 2 || version > 3) {
            throw GgufFormatException("Unsupported GGUF version $version (supported: 2 and 3)")
        }
        val tensorCount = r.int64()
        val kvCount = r.int64()
        if (tensorCount < 0 || tensorCount > 1_000_000) throw GgufFormatException("Corrupted header: tensor count $tensorCount")
        if (kvCount < 0 || kvCount > MAX_KV) throw GgufFormatException("Corrupted header: metadata count $kvCount")

        val meta = LinkedHashMap<String, Any>()
        try {
            for (i in 0 until kvCount) {
                val key = r.string(keep = 1024)
                val type = r.int32()
                val value = readValue(r, type, key) ?: continue
                meta[key] = value
            }
        } catch (e: EOFException) {
            throw GgufFormatException("File is truncated: metadata ends early")
        }
        if (meta["general.architecture"] !is String) {
            throw GgufFormatException("GGUF file has no general.architecture; it is not a language model")
        }
        return GgufInfo(version, tensorCount, meta)
    }

    private fun readValue(r: LeReader, type: Int, key: String): Any? = when (type) {
        T_UINT8 -> r.u8().toLong()
        T_INT8 -> r.u8().toByte().toLong()
        T_UINT16 -> r.u16().toLong()
        T_INT16 -> r.u16().toShort().toLong()
        T_UINT32 -> r.int32().toLong() and 0xFFFFFFFFL
        T_INT32 -> r.int32().toLong()
        T_FLOAT32 -> Float.fromBits(r.int32()).toDouble()
        T_BOOL -> r.u8() != 0
        T_STRING -> r.string(keep = if (key == "tokenizer.chat_template") 0 else KEEP_STRING)
        T_UINT64, T_INT64 -> r.int64()
        T_FLOAT64 -> Double.fromBits(r.int64())
        T_ARRAY -> {
            val elemType = r.int32()
            val count = r.int64()
            if (count < 0 || count > 50_000_000) throw GgufFormatException("Corrupted array length for '$key'")
            skipArray(r, elemType, count)
            ArrayValue(elemType, count)
        }
        else -> throw GgufFormatException("Unknown metadata type $type for key '$key'")
    }

    data class ArrayValue(val elementType: Int, val count: Long)

    private fun skipArray(r: LeReader, elemType: Int, count: Long) {
        val fixed = when (elemType) {
            T_UINT8, T_INT8, T_BOOL -> 1L
            T_UINT16, T_INT16 -> 2L
            T_UINT32, T_INT32, T_FLOAT32 -> 4L
            T_UINT64, T_INT64, T_FLOAT64 -> 8L
            else -> -1L
        }
        when {
            fixed > 0 -> r.skip(fixed * count)
            elemType == T_STRING -> repeat(count.toInt()) { r.string(keep = 0) }
            elemType == T_ARRAY -> repeat(count.toInt()) {
                val inner = r.int32()
                val n = r.int64()
                skipArray(r, inner, n)
            }
            else -> throw GgufFormatException("Unknown array element type $elemType")
        }
    }

    private class LeReader(private val input: InputStream) {
        private val buf = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
        private val skipBuf = ByteArray(64 * 1024)

        private fun fill(n: Int) {
            buf.clear()
            var off = 0
            while (off < n) {
                val got = input.read(buf.array(), off, n - off)
                if (got < 0) throw EOFException()
                off += got
            }
            buf.limit(n)
        }

        fun u8(): Int { fill(1); return buf.get(0).toInt() and 0xFF }
        fun u16(): Int { fill(2); return buf.getShort(0).toInt() and 0xFFFF }
        fun int32(): Int { fill(4); return buf.getInt(0) }
        fun int64(): Long { fill(8); return buf.getLong(0) }

        fun skip(n: Long) {
            var left = n
            while (left > 0) {
                val chunk = minOf(left, skipBuf.size.toLong()).toInt()
                val got = input.read(skipBuf, 0, chunk)
                if (got < 0) throw EOFException()
                left -= got
            }
        }

        /** Reads a GGUF string; keeps at most [keep] bytes of it. */
        fun string(keep: Int): String {
            val len = int64()
            if (len < 0 || len > MAX_STRING) throw GgufFormatException("Corrupted string length $len")
            val keepLen = minOf(len, keep.toLong()).toInt()
            val bytes = ByteArray(keepLen)
            var off = 0
            while (off < keepLen) {
                val got = input.read(bytes, off, keepLen - off)
                if (got < 0) throw EOFException()
                off += got
            }
            skip(len - keepLen)
            return String(bytes, Charsets.UTF_8)
        }
    }
}

/**
 * Conservative RAM estimate for running a model with llama.cpp on the CPU.
 * Weights are memory-mapped, so under pressure Android can page them out, but they must
 * fit in RAM for usable speed.
 */
object MemoryEstimator {
    private const val COMPUTE_AND_RUNTIME_OVERHEAD = 350L * 1024 * 1024

    fun kvCacheBytes(info: GgufInfo, contextLength: Int): Long? {
        val layers = info.blockCount ?: return null
        val kvHeads = info.headCountKv ?: return null
        val keyDim = info.keyLength ?: run {
            val emb = info.embeddingLength ?: return null
            val heads = info.headCount ?: return null
            if (heads == 0L) return null
            emb / heads
        }
        val valueDim = info.valueLength ?: keyDim
        // F16 cache: 2 bytes per element, K and V.
        return layers * kvHeads * (keyDim + valueDim) * 2L * contextLength
    }

    /** Fallback when metadata is unavailable: ~120 KB per context token for small models. */
    fun estimateBytes(fileSizeBytes: Long, contextLength: Int, info: GgufInfo? = null): Long {
        val kv = info?.let { kvCacheBytes(it, contextLength) } ?: (contextLength * 120_000L)
        return fileSizeBytes + kv + COMPUTE_AND_RUNTIME_OVERHEAD
    }

    enum class Risk { OK, TIGHT, TOO_LARGE }

    fun assess(requiredBytes: Long, availableBytes: Long): Risk = when {
        availableBytes <= 0 -> Risk.TIGHT
        requiredBytes <= availableBytes * 0.75 -> Risk.OK
        requiredBytes <= availableBytes -> Risk.TIGHT
        else -> Risk.TOO_LARGE
    }
}
