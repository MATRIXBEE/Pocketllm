package com.pocketllm.app.downloads

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.pocketllm.app.data.db.DownloadDao
import com.pocketllm.app.data.db.DownloadEntity
import com.pocketllm.app.data.db.DownloadStatus
import com.pocketllm.app.models.CatalogModel
import com.pocketllm.app.models.ModelRepository
import kotlinx.coroutines.flow.Flow
import java.util.concurrent.TimeUnit

class DownloadManager(
    context: Context,
    private val dao: DownloadDao,
    private val models: ModelRepository,
) {
    private val workManager = WorkManager.getInstance(context)

    val downloads: Flow<List<DownloadEntity>> = dao.observeAll()

    private fun workName(id: String) = "download-$id"

    suspend fun start(model: CatalogModel) {
        val partial = models.partialFile(model).length()
        dao.upsert(
            DownloadEntity(
                catalogId = model.id, status = DownloadStatus.QUEUED, bytesDownloaded = partial,
                totalBytes = model.sizeBytes, updatedAt = System.currentTimeMillis(),
            )
        )
        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(workDataOf(DownloadWorker.KEY_CATALOG_ID to model.id))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .addTag(TAG)
            .build()
        workManager.enqueueUniqueWork(workName(model.id), ExistingWorkPolicy.REPLACE, request)
    }

    /** Keeps the partial file so the download can resume from the same byte. */
    suspend fun pause(model: CatalogModel) {
        dao.setStatus(model.id, DownloadStatus.PAUSED, null, System.currentTimeMillis())
        workManager.cancelUniqueWork(workName(model.id))
    }

    suspend fun cancel(model: CatalogModel) {
        dao.setStatus(model.id, DownloadStatus.CANCELLED, null, System.currentTimeMillis())
        workManager.cancelUniqueWork(workName(model.id))
        models.partialFile(model).delete()
        dao.delete(model.id)
    }

    companion object {
        const val TAG = "model-download"
    }
}
