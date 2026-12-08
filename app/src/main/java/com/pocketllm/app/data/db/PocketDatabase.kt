package com.pocketllm.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ConversationEntity::class,
        MessageEntity::class,
        ModelEntity::class,
        BenchmarkEntity::class,
        DownloadEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class PocketDatabase : RoomDatabase() {
    abstract fun conversations(): ConversationDao
    abstract fun messages(): MessageDao
    abstract fun models(): ModelDao
    abstract fun benchmarks(): BenchmarkDao
    abstract fun downloads(): DownloadDao

    companion object {
        const val NAME = "pocketllm.db"

        fun create(context: Context): PocketDatabase =
            Room.databaseBuilder(context.applicationContext, PocketDatabase::class.java, NAME)
                .build()

        fun inMemory(context: Context): PocketDatabase =
            Room.inMemoryDatabaseBuilder(context.applicationContext, PocketDatabase::class.java)
                .build()
    }
}
