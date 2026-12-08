package com.pocketllm.app.downloads

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.pocketllm.app.PocketLLMApp
import com.pocketllm.app.R
import com.pocketllm.app.data.db.DownloadEntity
import com.pocketllm.app.data.db.DownloadStatus
import com.pocketllm.app.models.GgufFormatException
import com.pocketllm.app.models.GgufHeader
import com.pocketllm.app.models.ModelCatalog
import com.pocketllm.app.models.ModelRepository
import com.pocketllm.app.util.Format
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Downloads one catalog model into app-private storage.
 *
 * - Resumable: bytes go to "<file>.part" and an HTTP Range request continues from its length.
 * - Verified: the final size must match, and the SHA-256 must equal the digest Hugging Face
 *   publishes for the LFS object (X-Linked-Etag). The GGUF header is checked last.
 * - Pause keeps the partial file; cancel deletes it (see DownloadManager).
 */
class DownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    private val container get() = (applicationContext as PocketLLMApp).container
    private val dao get() = container.database.downloads()

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val catalogId = inputData.getString(KEY_CATALOG_ID) ?: return@withContext Result.failure()
        val model = ModelCatalog.byId(catalogId) ?: return@withContext Result.failure()
        val repo = container.models
        val part = repo.partialFile(model)
        val dest = repo.finalFile(model)

        try {
            setForeground(foregroundInfo(model.displayName, 0, 0))
        } catch (e: Exception) {
            // Background start restrictions (Android 12+) can refuse this; the download still runs.
            Log.w(TAG, "Foreground not available: ${e.message}")
        }

        try {
            update(catalogId, DownloadStatus.RUNNING, part.length(), model.sizeBytes, 0.0, null, null)

            // 1. Resolve: read size and SHA-256 from Hugging Face without following the redirect.
            val resolved = resolve(model.downloadUrl)
            val total = resolved.size ?: model.sizeBytes
            val expectedSha = resolved.sha256

            if (part.length() > total) part.delete()
            val storage = container.device.storage(repo.modelsDir)
            if (!StorageMath.hasRoom(storage.availableBytes, total - part.length())) {
                return@withContext fail(catalogId, total, "Not enough free storage. Needs " +
                    "${Format.bytes(total - part.length())} plus 500 MB headroom; " +
                    "${Format.bytes(storage.availableBytes)} available.")
            }

            // 2. Transfer with resume.
            transfer(catalogId, resolved.location, part, total, expectedSha, model.displayName)
            if (isStopped) return@withContext Result.success()

            // 3. Verify.
            if (part.length() != total) {
                part.delete()
                return@withContext fail(catalogId, total, "Downloaded size ${part.length()} does not match expected $total bytes")
            }
            update(catalogId, DownloadStatus.VERIFYING, total, total, 0.0, expectedSha, null)
            setProgress(workDataOf(KEY_PHASE to "verifying"))
            val actualSha = ModelRepository.sha256(part)
            if (expectedSha != null && actualSha != expectedSha) {
                part.delete()
                return@withContext fail(catalogId, total, "Integrity check failed (SHA-256 mismatch). The partial file was removed; please retry.")
            }
            val info = try {
                part.inputStream().buffered().use { GgufHeader.read(it) }
            } catch (e: GgufFormatException) {
                part.delete()
                return@withContext fail(catalogId, total, "Downloaded file is not a valid GGUF model: ${e.message}")
            }

            if (dest.exists()) dest.delete()
            if (!part.renameTo(dest)) throw IOException("Could not move the finished download into place")
            repo.registerCatalogDownload(model, dest, actualSha, info)
            dao.delete(catalogId)
            Log.i(TAG, "Downloaded ${model.fileName} ($total bytes, sha256 ${if (expectedSha != null) "verified" else "recorded"})")
            Result.success()
        } catch (e: IOException) {
            Log.w(TAG, "Download error for $catalogId", e)
            val current = dao.get(catalogId)
            if (isStopped || current?.status == DownloadStatus.PAUSED || current?.status == DownloadStatus.CANCELLED) {
                return@withContext Result.success()
            }
            if (runAttemptCount < MAX_RETRIES) {
                update(catalogId, DownloadStatus.QUEUED, part.length(), model.sizeBytes, 0.0, null,
                    "Connection problem, retrying: ${e.message}")
                Result.retry()
            } else {
                fail(catalogId, model.sizeBytes, "Download failed: ${e.message ?: "network error"}. Tap Resume to continue.")
            }
        }
    }

    private data class Resolved(val location: String, val size: Long?, val sha256: String?)

    private fun resolve(url: String): Resolved {
        var current = url
        var size: Long? = null
        var sha: String? = null
        // Follow redirects manually (max 5) so the Hugging Face headers on the first hop are kept.
        repeat(5) {
            val c = open(current, "HEAD")
            try {
                val code = c.responseCode
                if (sha == null) sha = HfHeaders.sha256FromEtag(c.getHeaderField("X-Linked-Etag"))
                if (size == null) size = c.getHeaderField("X-Linked-Size")?.toLongOrNull()
                when (code) {
                    in 300..399 -> {
                        val loc = c.getHeaderField("Location") ?: throw IOException("Redirect without location")
                        current = URL(URL(current), loc).toString()
                        // The CDN target is a pre-signed GET URL that may reject HEAD. Once Hugging
                        // Face has told us the LFS size and hash, download from the redirect directly.
                        if (sha != null && size != null) return Resolved(current, size, sha)
                    }
                    in 200..299 -> {
                        if (size == null) size = c.contentLengthLong.takeIf { it > 0 }
                        return Resolved(current, size, sha)
                    }
                    401, 403 -> throw IOException("The model host refused access (HTTP $code)")
                    404 -> throw IOException("Model file not found on Hugging Face (HTTP 404)")
                    else -> throw IOException("HTTP $code from model host")
                }
            } finally {
                c.disconnect()
            }
        }
        throw IOException("Too many redirects")
    }

    private suspend fun transfer(
        catalogId: String, url: String, part: File, total: Long, sha: String?, name: String,
    ) {
        var offset = part.length()
        if (offset >= total) return
        val c = open(url, "GET")
        c.setRequestProperty("Range", "bytes=$offset-")
        try {
            val code = c.responseCode
            when (code) {
                HttpURLConnection.HTTP_PARTIAL -> Unit
                HttpURLConnection.HTTP_OK -> { offset = 0; part.delete() }  // server ignored Range
                416 -> return
                else -> throw IOException("HTTP $code while downloading")
            }
            val meter = SpeedMeter()
            meter.update(offset, System.currentTimeMillis())
            var lastReport = 0L
            c.inputStream.use { input ->
                FileOutputStream(part, offset > 0).use { out ->
                    val buf = ByteArray(256 * 1024)
                    var written = offset
                    while (!isStopped) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        written += n
                        val now = System.currentTimeMillis()
                        if (now - lastReport >= 500) {
                            lastReport = now
                            val speed = meter.update(written, now)
                            update(catalogId, DownloadStatus.RUNNING, written, total, speed, sha, null)
                            setProgress(workDataOf(KEY_BYTES to written, KEY_TOTAL to total, KEY_SPEED to speed))
                            notifyProgress(name, written, total)
                        }
                    }
                    out.fd.sync()
                }
            }
        } finally {
            c.disconnect()
        }
    }

    private fun open(url: String, method: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            instanceFollowRedirects = method != "HEAD"
            connectTimeout = 20_000
            readTimeout = 60_000
            setRequestProperty("User-Agent", "PocketLLM/1.0 (Android; on-device inference)")
            setRequestProperty("Accept-Encoding", "identity")
        }

    private suspend fun update(
        id: String, status: String, bytes: Long, total: Long, speed: Double, sha: String?, error: String?,
    ) {
        val existing = dao.get(id)
        // Do not overwrite a pause/cancel requested by the user while this worker is finishing.
        if (status == DownloadStatus.RUNNING &&
            (existing?.status == DownloadStatus.PAUSED || existing?.status == DownloadStatus.CANCELLED)
        ) return
        dao.upsert(
            DownloadEntity(
                catalogId = id, status = status, bytesDownloaded = bytes, totalBytes = total,
                bytesPerSecond = speed, expectedSha256 = sha ?: existing?.expectedSha256, error = error,
                updatedAt = System.currentTimeMillis(),
            )
        )
    }

    private suspend fun fail(id: String, total: Long, message: String): Result {
        val existing = dao.get(id)
        dao.upsert(
            DownloadEntity(
                catalogId = id, status = DownloadStatus.FAILED,
                bytesDownloaded = existing?.bytesDownloaded ?: 0, totalBytes = total,
                error = message, updatedAt = System.currentTimeMillis(),
            )
        )
        return Result.failure(workDataOf(KEY_ERROR to message))
    }

    private fun notifyProgress(name: String, written: Long, total: Long) {
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        try {
            nm.notify(id.hashCode(), buildNotification(name, written, total))
        } catch (_: SecurityException) {
            // Notification permission not granted; progress is still shown inside the app.
        }
    }

    private fun buildNotification(name: String, written: Long, total: Long) =
        NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle("Downloading $name")
            .setContentText(if (total > 0) "${Format.bytes(written)} of ${Format.bytes(total)}" else "Starting…")
            .setProgress(100, if (total > 0) (written * 100 / total).toInt() else 0, total <= 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .build()

    private fun foregroundInfo(name: String, written: Long, total: Long): ForegroundInfo {
        val n = buildNotification(name, written, total)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(id.hashCode(), n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(id.hashCode(), n)
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val model = ModelCatalog.byId(inputData.getString(KEY_CATALOG_ID))
        return foregroundInfo(model?.displayName ?: "model", 0, 0)
    }

    companion object {
        private const val TAG = "DownloadWorker"
        const val KEY_CATALOG_ID = "catalog_id"
        const val KEY_BYTES = "bytes"
        const val KEY_TOTAL = "total"
        const val KEY_SPEED = "speed"
        const val KEY_PHASE = "phase"
        const val KEY_ERROR = "error"
        const val CHANNEL_ID = "downloads"
        private const val MAX_RETRIES = 3

        fun createChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, "Model downloads", NotificationManager.IMPORTANCE_LOW).apply {
                        description = "Progress of AI model downloads"
                    }
                )
            }
        }
    }
}
