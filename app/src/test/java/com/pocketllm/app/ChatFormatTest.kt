package com.pocketllm.app

import com.pocketllm.app.inference.ChatFormat
import com.pocketllm.app.inference.ChatTurn
import com.pocketllm.app.inference.GenerationStats
import com.pocketllm.app.inference.ModelFamily
import com.pocketllm.app.inference.Role
import com.pocketllm.app.inference.StopReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatFormatTest {
    @Test fun familyDetection() {
        assertEquals(ModelFamily.QWEN3, ModelFamily.fromArchitecture("qwen3"))
        assertEquals(ModelFamily.QWEN3, ModelFamily.fromArchitecture("qwen3moe"))
        assertEquals(ModelFamily.GEMMA, ModelFamily.fromArchitecture("gemma3"))
        assertEquals(ModelFamily.OTHER, ModelFamily.fromArchitecture("llama"))
        assertEquals(ModelFamily.OTHER, ModelFamily.fromArchitecture(null))
    }

    @Test fun qwen3NoThinkSuffixMatchesOfficialTemplate() {
        assertEquals("<think>\n\n</think>\n\n", ChatFormat.generationSuffix(ModelFamily.QWEN3, false))
        assertEquals("", ChatFormat.generationSuffix(ModelFamily.QWEN3, true))
        assertEquals("", ChatFormat.generationSuffix(ModelFamily.GEMMA, false))
    }

    @Test fun splitCompleteReasoning() {
        val s = ChatFormat.split("<think>\nstep 1\n</think>\n\nThe answer is 4.")
        assertEquals("step 1", s.reasoning)
        assertEquals("The answer is 4.", s.answer)
        assertTrue(s.reasoningComplete)
    }

    @Test fun splitStreamingReasoning() {
        val s = ChatFormat.split("<think>\nstill thinking")
        assertEquals("still thinking", s.reasoning)
        assertEquals("", s.answer)
        assertFalse(s.reasoningComplete)
    }

    @Test fun splitEmptyThinkBlockFromNoThinkMode() {
        val s = ChatFormat.split("<think>\n\n</think>\n\nHello!")
        assertNull(s.reasoning)
        assertEquals("Hello!", s.answer)
    }

    @Test fun splitWithoutReasoning() {
        val s = ChatFormat.split("Plain answer with <think> later")
        assertNull(s.reasoning)
        assertEquals("Plain answer with <think> later", s.answer)
    }

    @Test fun splitClosingTagOnly() {
        val s = ChatFormat.split("reasoning text</think>answer")
        assertEquals("reasoning text", s.reasoning)
        assertEquals("answer", s.answer)
    }

    @Test fun stripReasoningForHistory() {
        assertEquals("Final.", ChatFormat.stripReasoning("<think>a\nb</think>\nFinal."))
    }

    @Test fun fitHistoryDropsOldestAndKeepsSystemAndLastUser() {
        val sys = ChatTurn(Role.SYSTEM, "sys")
        val turns = (1..6).flatMap { listOf(ChatTurn(Role.USER, "u$it"), ChatTurn(Role.ASSISTANT, "a$it")) } +
            ChatTurn(Role.USER, "last")
        // Pretend every turn costs 10 tokens.
        val fitted = ChatFormat.fitHistory(sys, turns, 45) { it.size * 10 }
        assertEquals(sys, fitted.first())
        assertEquals("last", fitted.last().content)
        assertTrue(fitted.size * 10 <= 45)
        assertEquals(Role.USER, fitted[1].role)  // window never starts on an assistant turn
    }

    @Test fun fitHistoryReturnsMinimumWhenNothingFits() {
        val turns = listOf(ChatTurn(Role.USER, "a"), ChatTurn(Role.ASSISTANT, "b"), ChatTurn(Role.USER, "c"))
        val fitted = ChatFormat.fitHistory(null, turns, 1) { 1000 }
        assertEquals(listOf(ChatTurn(Role.USER, "c")), fitted)
    }

    @Test fun fitHistoryKeepsEverythingWhenItFits() {
        val turns = listOf(ChatTurn(Role.USER, "a"), ChatTurn(Role.ASSISTANT, "b"), ChatTurn(Role.USER, "c"))
        assertEquals(turns, ChatFormat.fitHistory(null, turns, 1000) { it.size })
    }

    @Test fun statsFromNative() {
        val s = GenerationStats.fromNative(longArrayOf(120, 100, 400_000, 50, 2_500_000, 0))
        assertEquals(20, s.evaluatedPromptTokens)
        assertEquals(50.0, s.promptTokensPerSecond, 0.001)
        assertEquals(20.0, s.generationTokensPerSecond, 0.001)
        assertEquals(StopReason.EOS, s.stopReason)
        assertEquals(StopReason.USER, StopReason.fromCode(2))
        assertEquals(StopReason.CONTEXT_FULL, StopReason.fromCode(3))
    }
}
