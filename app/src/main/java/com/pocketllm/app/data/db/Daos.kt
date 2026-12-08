package com.pocketllm.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ConversationDao {
    @Insert
    suspend fun insert(conversation: ConversationEntity): Long

    @Query("SELECT * FROM conversations WHERE id = :id")
    suspend fun get(id: Long): ConversationEntity?

    @Query("SELECT * FROM conversations WHERE id = :id")
    fun observe(id: Long): Flow<ConversationEntity?>

    @Query("UPDATE conversations SET title = :title WHERE id = :id")
    suspend fun rename(id: Long, title: String)

    @Query("UPDATE conversations SET updatedAt = :time, modelId = COALESCE(:modelId, modelId) WHERE id = :id")
    suspend fun touch(id: Long, time: Long, modelId: String?)

    @Query("DELETE FROM conversations WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM conversations")
    suspend fun deleteAll()

    @Query("SELECT * FROM conversations ORDER BY updatedAt DESC")
    suspend fun all(): List<ConversationEntity>

    @Query(
        """
        SELECT c.id, c.title, c.createdAt, c.updatedAt, c.modelId,
               (SELECT COUNT(*) FROM messages m WHERE m.conversationId = c.id) AS messageCount,
               (SELECT substr(m2.content, 1, 160) FROM messages m2
                 WHERE m2.conversationId = c.id ORDER BY m2.id DESC LIMIT 1) AS preview
        FROM conversations c
        ORDER BY c.updatedAt DESC
        """
    )
    fun observeSummaries(): Flow<List<ConversationSummary>>

    @Query(
        """
        SELECT c.id, c.title, c.createdAt, c.updatedAt, c.modelId,
               (SELECT COUNT(*) FROM messages m WHERE m.conversationId = c.id) AS messageCount,
               (SELECT substr(m2.content, 1, 160) FROM messages m2
                 WHERE m2.conversationId = c.id ORDER BY m2.id DESC LIMIT 1) AS preview
        FROM conversations c
        WHERE c.title LIKE '%' || :query || '%'
           OR EXISTS (SELECT 1 FROM messages s WHERE s.conversationId = c.id
                      AND s.content LIKE '%' || :query || '%')
        ORDER BY c.updatedAt DESC
        """
    )
    fun searchSummaries(query: String): Flow<List<ConversationSummary>>
}

@Dao
interface MessageDao {
    @Insert
    suspend fun insert(message: MessageEntity): Long

    @Update
    suspend fun update(message: MessageEntity)

    @Query("SELECT * FROM messages WHERE id = :id")
    suspend fun get(id: Long): MessageEntity?

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY id ASC")
    fun observe(conversationId: Long): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY id ASC")
    suspend fun list(conversationId: Long): List<MessageEntity>

    @Query("UPDATE messages SET content = :content WHERE id = :id")
    suspend fun updateContent(id: Long, content: String)

    @Query("DELETE FROM messages WHERE conversationId = :conversationId AND id > :afterId")
    suspend fun deleteAfter(conversationId: Long, afterId: Long)

    @Query("DELETE FROM messages WHERE id = :id")
    suspend fun delete(id: Long)

    /** Generation that was running when the process died is marked as stopped on next launch. */
    @Query("UPDATE messages SET status = 'stopped', stopReason = 'Interrupted' WHERE status = 'streaming'")
    suspend fun recoverInterrupted(): Int
}

@Dao
interface ModelDao {
    @Query("SELECT * FROM models ORDER BY COALESCE(lastUsedAt, addedAt) DESC")
    fun observeAll(): Flow<List<ModelEntity>>

    @Query("SELECT * FROM models")
    suspend fun all(): List<ModelEntity>

    @Query("SELECT * FROM models WHERE id = :id")
    suspend fun get(id: String): ModelEntity?

    @Query("SELECT * FROM models WHERE sha256 = :sha LIMIT 1")
    suspend fun findBySha(sha: String): ModelEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(model: ModelEntity)

    @Query("UPDATE models SET displayName = :name WHERE id = :id")
    suspend fun rename(id: String, name: String)

    @Query("UPDATE models SET lastUsedAt = :time WHERE id = :id")
    suspend fun markUsed(id: String, time: Long)

    @Query(
        "UPDATE models SET contextOverride = :context, temperatureOverride = :temperature, " +
            "maxTokensOverride = :maxTokens WHERE id = :id"
    )
    suspend fun setOverrides(id: String, context: Int?, temperature: Float?, maxTokens: Int?)

    @Query("DELETE FROM models WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface BenchmarkDao {
    @Insert
    suspend fun insert(result: BenchmarkEntity): Long

    @Query("SELECT * FROM benchmarks ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<BenchmarkEntity>>

    @Query("DELETE FROM benchmarks WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM benchmarks")
    suspend fun deleteAll()
}

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloads")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE catalogId = :id")
    suspend fun get(id: String): DownloadEntity?

    @Upsert
    suspend fun upsert(download: DownloadEntity)

    @Query("UPDATE downloads SET status = :status, error = :error, updatedAt = :time WHERE catalogId = :id")
    suspend fun setStatus(id: String, status: String, error: String?, time: Long)

    @Query("DELETE FROM downloads WHERE catalogId = :id")
    suspend fun delete(id: String)
}
