package com.pocketllm.app

import com.pocketllm.app.ui.markdown.CodeHighlighter
import com.pocketllm.app.ui.markdown.MarkdownParser
import com.pocketllm.app.ui.markdown.MdBlock
import com.pocketllm.app.ui.markdown.TokenKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownTest {
    @Test fun blocks() {
        val md = "# Title\n\nSome **bold** text.\n\n- a\n- b\n\n1. one\n2. two\n\n> quote\n\n---\n\n```kotlin\nval x = 1\n```\n"
        val b = MarkdownParser.parse(md)
        assertEquals(MdBlock.Heading(1, "Title"), b[0])
        assertEquals(MdBlock.Paragraph("Some **bold** text."), b[1])
        assertEquals(MdBlock.ListBlock(false, 1, listOf("a", "b")), b[2])
        assertEquals(MdBlock.ListBlock(true, 1, listOf("one", "two")), b[3])
        assertEquals(MdBlock.Quote("quote"), b[4])
        assertEquals(MdBlock.Rule, b[5])
        assertEquals(MdBlock.Code("kotlin", "val x = 1", true), b[6])
    }

    @Test fun unterminatedFenceWhileStreaming() {
        val b = MarkdownParser.parse("Here:\n```python\nprint('hi')")
        assertEquals(MdBlock.Code("python", "print('hi')", false), b[1])
    }

    @Test fun table() {
        val b = MarkdownParser.parse("| a | b |\n|---|---|\n| 1 | 2 |\n| 3 | 4 |")
        assertEquals(MdBlock.Table(listOf("a", "b"), listOf(listOf("1", "2"), listOf("3", "4"))), b[0])
    }

    @Test fun inline() {
        val s = MarkdownParser.parseInline("a **b** *c* `d` ~~e~~ [f](https://x.y) snake_case_word")
        assertTrue(s.any { it.text == "b" && it.bold })
        assertTrue(s.any { it.text == "c" && it.italic })
        assertTrue(s.any { it.text == "d" && it.code })
        assertTrue(s.any { it.text == "e" && it.strike })
        assertTrue(s.any { it.text == "f" && it.url == "https://x.y" })
        assertTrue(s.any { it.text.contains("snake_case_word") && !it.italic })
    }

    @Test fun arithmeticAsteriskIsNotItalic() {
        val s = MarkdownParser.parseInline("5 * 3 = 15")
        assertEquals(1, s.size)
        assertFalse(s[0].italic)
    }

    @Test fun highlighter() {
        val code = "fun main() {\n  // hi\n  val s = \"str\" + 42\n}"
        val t = CodeHighlighter.tokenize(code, "kotlin")
        fun kindOf(sub: String) = t.first { code.substring(it.start, it.end) == sub }.kind
        assertEquals(TokenKind.KEYWORD, kindOf("fun"))
        assertEquals(TokenKind.KEYWORD, kindOf("val"))
        assertEquals(TokenKind.COMMENT, kindOf("// hi"))
        assertEquals(TokenKind.STRING, kindOf("\"str\""))
        assertEquals(TokenKind.NUMBER, kindOf("42"))
    }

    @Test fun highlighterIsSafeOnPartialInput() {
        for (lang in listOf("python", "js", "cpp", "sql", "unknown")) {
            CodeHighlighter.tokenize("x = \"unterminated /* open ''' ", lang).forEach {
                assertTrue(it.start in 0..it.end)
            }
        }
        val py = CodeHighlighter.tokenize("# c\ndef f(): return None", "python")
        assertEquals(TokenKind.COMMENT, py[0].kind)
    }
}
