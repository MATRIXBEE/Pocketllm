package com.pocketllm.app.inference

enum class Role(val wire: String) {
    SYSTEM("system"),
    USER("user"),
    ASSISTANT("assistant");

    companion object {
        fun fromWire(value: String): Role = entries.firstOrNull { it.wire == value } ?: USER
    }
}

data class ChatTurn(val role: Role, val content: String)

/**
 * Model families that need special handling on top of the GGUF's own chat template.
 * The template itself is always the one embedded in the GGUF and applied by llama.cpp
 * (Qwen3 is detected as ChatML, Gemma 3 as Gemma); this only covers the extras.
 */
enum class ModelFamily {
    QWEN3,
    GEMMA,
    OTHER;

    companion object {
        fun fromArchitecture(arch: String?): ModelFamily {
            val a = arch?.lowercase().orEmpty()
            return when {
                a.startsWith("qwen3") -> QWEN3
                a.startsWith("gemma") -> GEMMA
                else -> OTHER
            }
        }
    }
}

object ChatFormat {
    const val THINK_OPEN = "<think>"
    const val THINK_CLOSE = "</think>"

    /**
     * Qwen3's official template, rendered with enable_thinking=false, appends an empty
     * reasoning block after "<|im_start|>assistant\n". llama.cpp's built-in ChatML
     * formatter does not know that flag, so PocketLLM appends the same text itself.
     */
    const val QWEN3_NO_THINK_SUFFIX = "<think>\n\n</think>\n\n"

    fun generationSuffix(family: ModelFamily, thinkingEnabled: Boolean): String =
        if (family == ModelFamily.QWEN3 && !thinkingEnabled) QWEN3_NO_THINK_SUFFIX else ""

    /** Gemma's template has no system turn; llama.cpp merges a system message into the next user turn. */
    fun supportsSystemRole(family: ModelFamily): Boolean = family != ModelFamily.GEMMA

    data class Split(
        val reasoning: String?,
        val answer: String,
        val reasoningComplete: Boolean,
    )

    /** Separates a leading `<think>…</think>` block from the visible answer. Works on partial text. */
    fun split(text: String): Split {
        val open = text.indexOf(THINK_OPEN)
        if (open < 0 || text.substring(0, open).isNotBlank()) {
            // Some Qwen3 builds start directly inside the reasoning and only emit the closing tag.
            val close = text.indexOf(THINK_CLOSE)
            if (close >= 0 && !text.substring(0, close).contains(THINK_OPEN)) {
                return Split(
                    reasoning = text.substring(0, close).trim().ifEmpty { null },
                    answer = text.substring(close + THINK_CLOSE.length).trimStart(),
                    reasoningComplete = true,
                )
            }
            return Split(null, text, true)
        }
        val bodyStart = open + THINK_OPEN.length
        val close = text.indexOf(THINK_CLOSE, bodyStart)
        return if (close < 0) {
            Split(text.substring(bodyStart).trim(), "", false)
        } else {
            Split(
                reasoning = text.substring(bodyStart, close).trim().ifEmpty { null },
                answer = text.substring(close + THINK_CLOSE.length).trimStart(),
                reasoningComplete = true,
            )
        }
    }

    /** Removes reasoning from an assistant message before it is sent back as history. */
    fun stripReasoning(text: String): String = split(text).answer.trim()

    /**
     * Drops the oldest turns until the conversation fits [budgetTokens]. The system prompt
     * and the most recent user turn are always kept; if those alone do not fit, they are
     * returned anyway and the native layer reports a clear context error.
     *
     * [countTokens] must return the token count of the fully templated prompt.
     */
    fun fitHistory(
        system: ChatTurn?,
        turns: List<ChatTurn>,
        budgetTokens: Int,
        countTokens: (List<ChatTurn>) -> Int,
    ): List<ChatTurn> {
        if (turns.isEmpty()) return listOfNotNull(system)
        var start = 0
        while (true) {
            val candidate = listOfNotNull(system) + turns.subList(start, turns.size)
            if (start >= turns.size - 1 || countTokens(candidate) <= budgetTokens) {
                return candidate
            }
            start++
            // Never start the window on an assistant turn.
            while (start < turns.size - 1 && turns[start].role != Role.USER) start++
        }
    }
}
