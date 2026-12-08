package com.pocketllm.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "conversations", indices = [Index("updatedAt")])
data class ConversationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val modelId: String? = null,
)

object MessageStatus {
    const val COMPLETE = "complete"
    const val STREAMING = "streaming"
    const val STOPPED = "stopped"
    const val ERROR = "error"
}

@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("conversationId")],
)
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val conversationId: Long,
    val role: String,
    val content: String,
    val createdAt: Long,
    val status: String = MessageStatus.COMPLETE,
    val modelName: String? = null,
    val promptTokens: Int? = null,
    val generatedTokens: Int? = null,
    val tokensPerSecond: Double? = null,
    val stopReason: String? = null,
    val errorMessage: String? = null,
)

object ModelSource {
    const val CATALOG = "catalog"
    const val IMPORT = "import"
}

@Entity(tableName = "models")
data class ModelEntity(
    @PrimaryKey val id: String,
    val displayName: String,
    val fileName: String,
    val path: String,
    val sizeBytes: Long,
    val sha256: String?,
    val source: String,
    val catalogId: String?,
    val architecture: String?,
    val quantization: String?,
    val parameterLabel: String?,
    val trainedContext: Int?,
    val addedAt: Long,
    val lastUsedAt: Long? = null,
    val contextOverride: Int? = null,
    val temperatureOverride: Float? = null,
    val maxTokensOverride: Int? = null,
)

@Entity(tableName = "benchmarks", indices = [Index("createdAt")])
data class BenchmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val modelId: String,
    val modelName: String,
    val createdAt: Long,
    val loadMillis: Long,
    val contextLength: Int,
    val threads: Int,
    val modelSizeBytes: Long,
    val promptTokens: Int,
    val promptMillis: Double,
    val generatedTokens: Int,
    val generationMillis: Double,
    val rssBeforeBytes: Long?,
    val rssPeakBytes: Long?,
    val rssAfterBytes: Long?,
    val availRamBytes: Long?,
    val thermalStatus: Int?,
    val deviceModel: String,
    val llamaTag: String,
)

object DownloadStatus {
    const val QUEUED = "queued"
    const val RUNNING = "running"
    const val VERIFYING = "verifying"
    const val PAUSED = "paused"
    const val FAILED = "failed"
    const val CANCELLED = "cancelled"
}

@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey val catalogId: String,
    val status: String,
    val bytesDownloaded: Long,
    val totalBytes: Long,
    val bytesPerSecond: Double = 0.0,
    val expectedSha256: String? = null,
    val error: String? = null,
    val updatedAt: Long,
)

/** Projection used by the History list. */
data class ConversationSummary(
    val id: Long,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val modelId: String?,
    @ColumnInfo(name = "messageCount") val messageCount: Int,
    @ColumnInfo(name = "preview") val preview: String?,
)
