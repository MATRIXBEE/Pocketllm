package com.pocketllm.app.ui.markdown

/**
 * Small, dependency-free Markdown parser for chat messages. It is tolerant of partial
 * input because it runs on every streamed token: an unterminated code fence is rendered
 * as an open code block instead of breaking the layout.
 */
sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class Code(val language: String, val code: String, val closed: Boolean) : MdBlock
    data class ListBlock(val ordered: Boolean, val start: Int, val items: List<String>) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class Table(val header: List<String>, val rows: List<List<String>>) : MdBlock
    data object Rule : MdBlock
}

data class InlineSpan(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val code: Boolean = false,
    val strike: Boolean = false,
    val url: String? = null,
)

object MarkdownParser {

    private val fence = Regex("^\\s{0,3}(```+|~~~+)\\s*([\\w#+.\\-]*)\\s*$")
    private val heading = Regex("^\\s{0,3}(#{1,6})\\s+(.*?)\\s*#*\\s*$")
    private val bullet = Regex("^\\s{0,3}[-*+]\\s+(.*)$")
    private val ordered = Regex("^\\s{0,3}(\\d{1,9})[.)]\\s+(.*)$")
    private val rule = Regex("^\\s{0,3}([-*_])(\\s*\\1){2,}\\s*$")
    private val tableSep = Regex("^\\s*\\|?\\s*:?-{2,}:?\\s*(\\|\\s*:?-{2,}:?\\s*)*\\|?\\s*$")

    fun parse(source: String): List<MdBlock> {
        val lines = source.replace("\r\n", "\n").split('\n')
        val out = mutableListOf<MdBlock>()
        val para = StringBuilder()

        fun flushPara() {
            if (para.isNotBlank()) out += MdBlock.Paragraph(para.toString().trim())
            para.setLength(0)
        }

        var i = 0
        while (i < lines.size) {
            val line = lines[i]

            val f = fence.matchEntire(line)
            if (f != null) {
                flushPara()
                val marker = f.groupValues[1]
                val lang = f.groupValues[2]
                val code = StringBuilder()
                var j = i + 1
                var closed = false
                while (j < lines.size) {
                    val l = lines[j]
                    if (l.trim().startsWith(marker.substring(0, 3)) && l.trim().all { it == marker[0] }) {
                        closed = true
                        break
                    }
                    if (code.isNotEmpty()) code.append('\n')
                    code.append(l)
                    j++
                }
                out += MdBlock.Code(lang, code.toString(), closed)
                i = if (closed) j + 1 else j
                continue
            }

            if (line.isBlank()) { flushPara(); i++; continue }

            val h = heading.matchEntire(line)
            if (h != null) {
                flushPara()
                out += MdBlock.Heading(h.groupValues[1].length, h.groupValues[2])
                i++; continue
            }

            if (rule.matches(line)) { flushPara(); out += MdBlock.Rule; i++; continue }

            if (line.trimStart().startsWith("|") && i + 1 < lines.size && tableSep.matches(lines[i + 1])) {
                flushPara()
                val header = splitRow(line)
                val rows = mutableListOf<List<String>>()
                var j = i + 2
                while (j < lines.size && lines[j].trimStart().startsWith("|")) {
                    rows += splitRow(lines[j]); j++
                }
                out += MdBlock.Table(header, rows)
                i = j; continue
            }

            if (line.trimStart().startsWith(">")) {
                flushPara()
                val q = StringBuilder()
                var j = i
                while (j < lines.size && lines[j].trimStart().startsWith(">")) {
                    if (q.isNotEmpty()) q.append('\n')
                    q.append(lines[j].trimStart().removePrefix(">").removePrefix(" "))
                    j++
                }
                out += MdBlock.Quote(q.toString())
                i = j; continue
            }

            val b = bullet.matchEntire(line)
            val o = ordered.matchEntire(line)
            if (b != null || o != null) {
                flushPara()
                val isOrdered = o != null
                val start = o?.groupValues?.get(1)?.toIntOrNull() ?: 1
                val items = mutableListOf<String>()
                var j = i
                while (j < lines.size) {
                    val l = lines[j]
                    val mb = bullet.matchEntire(l)
                    val mo = ordered.matchEntire(l)
                    when {
                        !isOrdered && mb != null -> { items += mb.groupValues[1]; j++ }
                        isOrdered && mo != null -> { items += mo.groupValues[2]; j++ }
                        l.isNotBlank() && l.startsWith("  ") && items.isNotEmpty() -> {
                            items[items.lastIndex] = items.last() + "\n" + l.trim(); j++
                        }
                        else -> break
                    }
                }
                out += MdBlock.ListBlock(isOrdered, start, items)
                i = j; continue
            }

            if (para.isNotEmpty()) para.append('\n')
            para.append(line)
            i++
        }
        flushPara()
        return out
    }

    private fun splitRow(line: String): List<String> =
        line.trim().removePrefix("|").removeSuffix("|").split('|').map { it.trim() }

    /** Parses inline emphasis, code spans, strikethrough and links. */
    fun parseInline(text: String): List<InlineSpan> {
        val out = mutableListOf<InlineSpan>()
        val sb = StringBuilder()
        var bold = false
        var italic = false
        var strike = false

        fun flush() {
            if (sb.isNotEmpty()) {
                out += InlineSpan(sb.toString(), bold = bold, italic = italic, strike = strike)
                sb.setLength(0)
            }
        }

        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                c == '\\' && i + 1 < text.length && text[i + 1] in "\\`*_~[]()#+-.!|" -> {
                    sb.append(text[i + 1]); i += 2
                }
                c == '`' -> {
                    val ticks = text.drop(i).takeWhile { it == '`' }.length
                    val close = text.indexOf("`".repeat(ticks), i + ticks)
                    if (close > 0) {
                        flush()
                        out += InlineSpan(text.substring(i + ticks, close).trim(), code = true)
                        i = close + ticks
                    } else {
                        sb.append(text, i, i + ticks); i += ticks
                    }
                }
                (c == '*' || c == '_') && i + 1 < text.length && text[i + 1] == c -> {
                    flush(); bold = !bold; i += 2
                }
                (c == '*' && (italic || (i + 1 < text.length && !text[i + 1].isWhitespace()))) ||
                    (c == '_' && !italic && (i == 0 || !text[i - 1].isLetterOrDigit()) &&
                        i + 1 < text.length && !text[i + 1].isWhitespace()) ||
                    (c == '_' && italic && (i + 1 >= text.length || !text[i + 1].isLetterOrDigit())) -> {
                    flush(); italic = !italic; i += 1
                }
                c == '~' && i + 1 < text.length && text[i + 1] == '~' -> {
                    flush(); strike = !strike; i += 2
                }
                c == '[' -> {
                    val closeBracket = text.indexOf(']', i + 1)
                    if (closeBracket > 0 && closeBracket + 1 < text.length && text[closeBracket + 1] == '(') {
                        val closeParen = text.indexOf(')', closeBracket + 2)
                        if (closeParen > 0) {
                            flush()
                            val label = text.substring(i + 1, closeBracket)
                            val url = text.substring(closeBracket + 2, closeParen).trim()
                            out += InlineSpan(label, bold = bold, italic = italic, url = url)
                            i = closeParen + 1
                            continue
                        }
                    }
                    sb.append(c); i++
                }
                else -> { sb.append(c); i++ }
            }
        }
        flush()
        return out
    }
}
