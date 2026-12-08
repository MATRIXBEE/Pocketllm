package com.pocketllm.app.models

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.pocketllm.app.downloads.StorageMath
import com.pocketllm.app.inference.InferenceEngine
import com.pocketllm.app.system.DeviceMonitor
import com.pocketllm.app.util.Format
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

sealed interface ImportState {
    data object Idle : ImportState
    data class Copying(val name: String, val copied: Long, val total: Long) : ImportState
    data class Validating(val name: String) : ImportState
    data class Done(val modelName: String) : ImportState
    data class Failed(val message: String) : ImportState
}

/**
 * Imports a user-selected .gguf (Storage Access Framework) into app-private storage.
 * The file is copied (SAF URIs cannot be memory-mapped reliably), hashed while copying,
 * checked against existing models for duplicates, and validated twice: by the GGUF header
 * parser and by llama.cpp itself (vocabulary-only load).
 */
class ModelImporter(
    private val context: Context,
    private val repo: ModelRepository,
    private val engine: InferenceEngine,
    private val device: DeviceMonitor,
) {
    private val _state = MutableStateFlow<ImportState>(ImportState.Idle)
    val state: StateFlow<ImportState> = _state.asStateFlow()

    fun reset() { _state.value = ImportState.Idle }

    suspend fun import(uri: Uri): ImportState = withContext(Dispatchers.IO) {
        var target: File? = null
        val result: ImportState = try {
            val (name, size) = queryNameAndSize(uri)
            // 1. Header check before copying gigabytes.
            val info = context.contentResolver.openInputStream(uri)?.buffered()?.use { GgufHeader.read(it) }
                ?: throw IOException("Could not open the selected file")
            if (size > 0) {
                val storage = device.storage(repo.modelsDir)
                if (!StorageMath.hasRoom(storage.availableBytes, size)) {
                    throw IOException("Not enough free storage to import ${Format.bytes(size)} " +
                        "(${Format.bytes(storage.availableBytes)} available, 500 MB is kept free).")
                }
            }

            // 2. Copy + hash.
            val safe = Format.safeFileName(name, "model.gguf").let { if (it.endsWith(".gguf", true)) it else "$it.gguf" }
            val dest = uniqueFile(safe)
            val tmp = File(repo.modelsDir, dest.name + ".importing")
            target = tmp
            val md = MessageDigest.getInstance("SHA-256")
            var copied = 0L
            context.contentResolver.openInputStream(uri).use { input ->
                input ?: throw IOException("Could not open the selected file")
                FileOutputStream(tmp).use { out ->
                    val buf = ByteArray(1 shl 20)
                    var last = 0L
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        md.update(buf, 0, n)
                        copied += n
                        val now = System.currentTimeMillis()
                        if (now - last > 200) { last = now; _state.value = ImportState.Copying(name, copied, size) }
                    }
                    out.fd.sync()
                }
            }
            if (size > 0 && copied != size) throw IOException("Copied $copied bytes but the file reports $size bytes")
            val sha = md.digest().joinToString("") { "%02x".format(it) }

            // 3. Duplicate detection.
            repo.findBySha(sha)?.let { existing ->
                tmp.delete(); target = null
                throw IOException("This model is already installed as \"${existing.displayName}\".")
            }

            // 4. llama.cpp validation.
            _state.value = ImportState.Validating(name)
            val v = try { engine.validate(tmp.absolutePath) } catch (e: Exception) {
                throw IOException(e.message ?: "llama.cpp rejected this file")
            }
            if (v["has_encoder"] == "true") throw IOException("Encoder-decoder models are not supported for chat.")

            if (!tmp.renameTo(dest)) throw IOException("Could not move the imported file into place")
            target = null
            val display = info.name?.takeIf { it.isNotBlank() } ?: name.removeSuffix(".gguf")
            repo.registerImport("import-$sha".take(40), display, dest, sha, info)
            ImportState.Done(display)
        } catch (e: GgufFormatException) {
            ImportState.Failed("Not a valid GGUF model: ${e.message}")
        } catch (e: kotlinx.coroutines.CancellationException) {
            target?.delete()
            throw e
        } catch (e: Exception) {
            ImportState.Failed(e.message ?: "Import failed")
        } finally {
            target?.delete()
        }
        _state.value = result
        result
    }

    private fun queryNameAndSize(uri: Uri): Pair<String, Long> {
        var name = "model.gguf"
        var size = -1L
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
            ?.use { c ->
                if (c.moveToFirst()) {
                    val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val si = c.getColumnIndex(OpenableColumns.SIZE)
                    if (ni >= 0 && !c.isNull(ni)) name = c.getString(ni)
                    if (si >= 0 && !c.isNull(si)) size = c.getLong(si)
                }
            }
        return name to size
    }

    private fun uniqueFile(name: String): File {
        var f = File(repo.modelsDir, name)
        var i = 1
        while (f.exists()) {
            f = File(repo.modelsDir, name.removeSuffix(".gguf") + "-$i.gguf"); i++
        }
        return f
    }
}
