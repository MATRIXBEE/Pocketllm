package com.pocketllm.app.data.export

import com.pocketllm.app.util.Format

data class ExportMessage(val role: String, val content: String, val createdAt: Long, val modelName: String? = null)

data class ExportConversation(
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val messages: List<ExportMessage>,
)

/** Builds export files locally. Nothing is uploaded; the user chooses where to save them. */
object ConversationExporter {

    fun toMarkdown(c: ExportConversation): String = buildString {
        append("# ").append(c.title).append("\n\n")
        append("_Exported from PocketLLM · created ").append(Format.isoTimestamp(c.createdAt)).append("_\n\n")
        for (m in c.messages) {
            val who = when (m.role) {
                "user" -> "You"
                "assistant" -> "Assistant" + (m.modelName?.let { " ($it)" } ?: "")
                "system" -> "System"
                else -> m.role
            }
            append("### ").append(who).append("\n\n")
            append(m.content.trim()).append("\n\n")
        }
    }

    fun toJson(conversations: List<ExportConversation>): String = buildString {
        append("{\n  \"format\": \"pocketllm-export\",\n  \"version\": 1,\n  \"conversations\": [")
        conversations.forEachIndexed { ci, c ->
            if (ci > 0) append(',')
            append("\n    {\n")
            append("      \"title\": ").append(quote(c.title)).append(",\n")
            append("      \"createdAt\": ").append(quote(Format.isoTimestamp(c.createdAt))).append(",\n")
            append("      \"updatedAt\": ").append(quote(Format.isoTimestamp(c.updatedAt))).append(",\n")
            append("      \"messages\": [")
            c.messages.forEachIndexed { mi, m ->
                if (mi > 0) append(',')
                append("\n        {\"role\": ").append(quote(m.role))
                append(", \"createdAt\": ").append(quote(Format.isoTimestamp(m.createdAt)))
                if (m.modelName != null) append(", \"model\": ").append(quote(m.modelName))
                append(", \"content\": ").append(quote(m.content)).append('}')
            }
            if (c.messages.isNotEmpty()) append("\n      ")
            append("]\n    }")
        }
        if (conversations.isNotEmpty()) append("\n  ")
        append("]\n}\n")
    }

    /** RFC 8259 string escaping. */
    fun quote(s: String): String {
        val sb = StringBuilder(s.length + 2)
        sb.append('"')
        for (ch in s) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                else -> if (ch < ' ') sb.append(String.format("\\u%04x", ch.code)) else sb.append(ch)
            }
        }
        sb.append('"')
        return sb.toString()
    }
}
