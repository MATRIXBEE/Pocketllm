package com.pocketllm.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pocketllm.app.data.db.ConversationEntity
import com.pocketllm.app.data.db.MessageEntity
import com.pocketllm.app.data.db.MessageStatus
import com.pocketllm.app.data.db.PocketDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DatabaseTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun conversationsSurviveReopen() = runBlocking {
        val name = "test-persist.db"
        ctx.deleteDatabase(name)
        var db = Room.databaseBuilder(ctx, PocketDatabase::class.java, name).build()
        val id = db.conversations().insert(ConversationEntity(title = "Hello", createdAt = 1, updatedAt = 1))
        db.messages().insert(MessageEntity(conversationId = id, role = "user", content = "Hi there", createdAt = 1))
        db.messages().insert(MessageEntity(conversationId = id, role = "assistant", content = "Hello!", createdAt = 2))
        db.close()

        db = Room.databaseBuilder(ctx, PocketDatabase::class.java, name).build()
        val msgs = db.messages().list(id)
        assertEquals(listOf("Hi there", "Hello!"), msgs.map { it.content })
        assertEquals(1, db.conversations().observeSummaries().first().size)
        db.close()
        ctx.deleteDatabase(name)
    }

    @Test
    fun searchCascadeAndRecovery() = runBlocking {
        val db = PocketDatabase.inMemory(ctx)
        val a = db.conversations().insert(ConversationEntity(title = "Recipes", createdAt = 1, updatedAt = 2))
        val b = db.conversations().insert(ConversationEntity(title = "Physics", createdAt = 1, updatedAt = 3))
        db.messages().insert(MessageEntity(conversationId = a, role = "user", content = "paneer tikka", createdAt = 1))
        db.messages().insert(MessageEntity(conversationId = b, role = "assistant", content = "", createdAt = 1, status = MessageStatus.STREAMING))

        assertEquals(listOf(a), db.conversations().searchSummaries("paneer").first().map { it.id })
        assertEquals(listOf(b), db.conversations().searchSummaries("phys").first().map { it.id })

        assertEquals(1, db.messages().recoverInterrupted())
        assertEquals(MessageStatus.STOPPED, db.messages().list(b).single().status)

        db.conversations().delete(a)
        assertEquals(0, db.messages().list(a).size)   // ON DELETE CASCADE
        db.close()
    }
}
