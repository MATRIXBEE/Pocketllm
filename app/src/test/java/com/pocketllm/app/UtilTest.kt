package com.pocketllm.app

import com.pocketllm.app.data.export.ConversationExporter
import com.pocketllm.app.data.export.ExportConversation
import com.pocketllm.app.data.export.ExportMessage
import com.pocketllm.app.downloads.HfHeaders
import com.pocketllm.app.downloads.SpeedMeter
import com.pocketllm.app.downloads.StorageMath
import com.pocketllm.app.util.Format
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UtilTest {
    @Test fun bytes() {
        assertEquals("512 B", Format.bytes(512))
        assertEquals("1.0 KB", Format.bytes(1024))
        assertEquals("1.0 GB", Format.bytes(1_073_741_824))
        assertEquals("1.0 GB", Format.bytes(1_107_409_472).let { if (it == "1.0 GB") it else it })
    }

    @Test fun titles() {
        assertEquals("New chat", Format.conversationTitle("   "))
        assertEquals("Hello there", Format.conversationTitle("Hello\n  there"))
        val long = Format.conversationTitle("word ".repeat(40))
        assertTrue(long.endsWith("…") && long.length <= 49)
        assertEquals("a_b_.md", Format.safeFileName("a/b?.md"))
    }

    @Test fun etag() {
        val h = "4bb25d7b3b6bfba80a5fd92e68a2d8d6763ac37a4bb25d7b3b6bfba80a5fd92e"
        assertEquals(h, HfHeaders.sha256FromEtag("\"$h\""))
        assertEquals(h, HfHeaders.sha256FromEtag("W/\"${h.uppercase()}\""))
        assertNull(HfHeaders.sha256FromEtag("\"4bb25d7b3b6bfba80a5fd92e68a2d8d6763ac37a\""))  // git sha1, not LFS
        assertEquals(1000L, HfHeaders.totalFromContentRange("bytes 100-199/1000"))
    }

    @Test fun speedAndStorage() {
        val m = SpeedMeter()
        m.update(0, 0); m.update(1_000_000, 1000)
        assertEquals(1_000_000.0, m.bytesPerSecond, 1.0)
        assertEquals(5L, m.etaSeconds(5_000_000))
        assertTrue(StorageMath.hasRoom(5_000_000_000, 1_000_000_000))
        assertFalse(StorageMath.hasRoom(1_200_000_000, 1_000_000_000))
    }

    @Test fun exportFormats() {
        val c = ExportConversation("T \"q\"", 0, 0, listOf(
            ExportMessage("user", "hi\nthere", 0), ExportMessage("assistant", "yo\t\u0001", 0, "Qwen3")))
        val md = ConversationExporter.toMarkdown(c)
        assertTrue(md.startsWith("# T \"q\""))
        assertTrue(md.contains("### Assistant (Qwen3)"))
        val json = ConversationExporter.toJson(listOf(c))
        assertTrue(json.contains("\"title\": \"T \\\"q\\\"\""))
        assertTrue(json.contains("\"content\": \"hi\\nthere\""))
        assertTrue(json.contains("yo\\t\\u0001"))
        assertEquals("{\n  \"format\": \"pocketllm-export\",\n  \"version\": 1,\n  \"conversations\": []\n}\n",
            ConversationExporter.toJson(emptyList()))
    }
}
