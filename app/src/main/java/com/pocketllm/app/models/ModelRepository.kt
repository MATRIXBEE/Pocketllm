package com.pocketllm.app.models

import android.content.Context
import com.pocketllm.app.data.db.ModelDao
import com.pocketllm.app.data.db.ModelEntity
import com.pocketllm.app.data.db.ModelSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

/** Installed models live in app-private storage: <filesDir>/models. Nothing is world-readable. */
class ModelRepository(context: Context, private val dao: ModelDao) {

    val modelsDir: File = File(context.filesDir, "models").apply { mkdirs() }

    val installed: Flow<List<ModelEntity>> = dao.observeAll()

    suspend fun all(): List<ModelEntity> = dao.all()

    suspend fun get(id: String): ModelEntity? = dao.get(id)

    suspend fun findBySha(sha: String): ModelEntity? = dao.findBySha(sha)

    suspend fun rename(id: String, name: String) = dao.rename(id, name.trim().ifEmpty { "Untitled model" })

    suspend fun markUsed(id: String) = dao.markUsed(id, System.currentTimeMillis())

    suspend fun setOverrides(id: String, context: Int?, temperature: Float?, maxTokens: Int?) =
        dao.setOverrides(id, context, temperature, maxTokens)

    fun partialFile(catalog: CatalogModel) = File(modelsDir, catalog.fileName + ".part")

    fun finalFile(catalog: CatalogModel) = File(modelsDir, catalog.fileName)

    suspend fun registerCatalogDownload(catalog: CatalogModel, file: File, sha256: String, info: GgufInfo?) {
        dao.upsert(
            ModelEntity(
                id = catalog.id,
                displayName = catalog.displayName,
                fileName = file.name,
                path = file.absolutePath,
                sizeBytes = file.length(),
                sha256 = sha256,
                source = ModelSource.CATALOG,
                catalogId = catalog.id,
                architecture = info?.architecture ?: catalog.architecture,
                quantization = info?.quantization ?: catalog.quantization,
                parameterLabel = catalog.parameterLabel,
                trainedContext = info?.contextLength?.toInt(),
                addedAt = System.currentTimeMillis(),
            )
        )
    }

    suspend fun registerImport(id: String, displayName: String, file: File, sha256: String, info: GgufInfo) {
        dao.upsert(
            ModelEntity(
                id = id,
                displayName = displayName,
                fileName = file.name,
                path = file.absolutePath,
                sizeBytes = file.length(),
                sha256 = sha256,
                source = ModelSource.IMPORT,
                catalogId = null,
                architecture = info.architecture,
                quantization = info.quantization,
                parameterLabel = null,
                trainedContext = info.contextLength?.toInt(),
                addedAt = System.currentTimeMillis(),
            )
        )
    }

    /** Deletes the file and the database row. The caller must unload the model first. */
    suspend fun delete(model: ModelEntity) = withContext(Dispatchers.IO) {
        val f = File(model.path)
        if (f.exists() && f.canonicalPath.startsWith(modelsDir.canonicalPath)) f.delete()
        dao.delete(model.id)
    }

    /** Files in the models folder that no database row refers to (failed imports, stray parts). */
    suspend fun orphanFiles(): List<File> = withContext(Dispatchers.IO) {
        val known = dao.all().map { File(it.path).name }.toSet()
        modelsDir.listFiles()?.filter { it.isFile && it.name !in known }.orEmpty()
    }

    /** Drops rows whose file has disappeared (for example after "Clear storage"). */
    suspend fun pruneMissing(): Int = withContext(Dispatchers.IO) {
        var n = 0
        for (m in dao.all()) if (!File(m.path).isFile) { dao.delete(m.id); n++ }
        n
    }

    companion object {
        fun sha256(file: File, onProgress: (Long) -> Unit = {}): String {
            val md = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(1 shl 20)
            var total = 0L
            FileInputStream(file).use { input ->
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    md.update(buf, 0, n)
                    total += n
                    onProgress(total)
                }
            }
            return md.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
