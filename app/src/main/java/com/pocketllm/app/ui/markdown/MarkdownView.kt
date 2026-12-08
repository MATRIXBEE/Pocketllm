package com.pocketllm.app.ui.markdown

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocketllm.app.ui.theme.CodeBackground
import com.pocketllm.app.ui.theme.CodeFont
import com.pocketllm.app.ui.theme.CodeHeader
import com.pocketllm.app.ui.theme.SyntaxAnnotation
import com.pocketllm.app.ui.theme.SyntaxComment
import com.pocketllm.app.ui.theme.SyntaxKeyword
import com.pocketllm.app.ui.theme.SyntaxNumber
import com.pocketllm.app.ui.theme.SyntaxString
import com.pocketllm.app.ui.theme.SyntaxType
import kotlinx.coroutines.delay

/** Renders chat Markdown: headings, lists, quotes, tables, rules, inline styles and highlighted code. */
@Composable
fun MarkdownView(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurface) {
    val blocks = remember(text) { MarkdownParser.parse(text) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (block in blocks) {
            when (block) {
                is MdBlock.Heading -> Text(
                    inline(block.text),
                    style = when (block.level) {
                        1 -> MaterialTheme.typography.headlineSmall
                        2 -> MaterialTheme.typography.titleLarge
                        else -> MaterialTheme.typography.titleMedium
                    },
                    color = color,
                )
                is MdBlock.Paragraph -> SelectionContainer {
                    Text(inline(block.text), style = MaterialTheme.typography.bodyLarge, color = color)
                }
                is MdBlock.Code -> CodeBlock(block)
                is MdBlock.ListBlock -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    block.items.forEachIndexed { i, item ->
                        Row {
                            Text(
                                if (block.ordered) "${block.start + i}." else "•",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.widthIn(min = 22.dp),
                            )
                            Text(inline(item), style = MaterialTheme.typography.bodyLarge, color = color)
                        }
                    }
                }
                is MdBlock.Quote -> Row(Modifier.height(IntrinsicSize.Min)) {
                    Box(
                        Modifier
                            .width(3.dp)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp)),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        inline(block.text),
                        style = MaterialTheme.typography.bodyLarge.copy(fontStyle = FontStyle.Italic),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                is MdBlock.Table -> TableView(block)
                MdBlock.Rule -> HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}

@Composable
private fun inline(text: String): AnnotatedString {
    val codeBg = MaterialTheme.colorScheme.surfaceVariant
    val link = MaterialTheme.colorScheme.primary
    return remember(text, codeBg, link) {
        buildAnnotatedString {
            for (span in MarkdownParser.parseInline(text)) {
                val style = SpanStyle(
                    fontWeight = if (span.bold) FontWeight.SemiBold else null,
                    fontStyle = if (span.italic) FontStyle.Italic else null,
                    textDecoration = if (span.strike) TextDecoration.LineThrough else null,
                    fontFamily = if (span.code) CodeFont else null,
                    background = if (span.code) codeBg else Color.Unspecified,
                    fontSize = if (span.code) 14.sp else androidx.compose.ui.unit.TextUnit.Unspecified,
                )
                if (span.url != null && (span.url.startsWith("http://") || span.url.startsWith("https://"))) {
                    withLink(
                        LinkAnnotation.Url(
                            span.url,
                            TextLinkStyles(style = SpanStyle(color = link, textDecoration = TextDecoration.Underline)),
                        )
                    ) { withStyle(style) { append(span.text) } }
                } else {
                    withStyle(style) { append(if (span.code) " ${span.text} " else span.text) }
                }
            }
        }
    }
}

@Composable
private fun CodeBlock(block: MdBlock.Code) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { delay(1500); copied = false } }
    val highlighted = remember(block.code, block.language) { highlight(block.code, block.language) }

    Column(
        Modifier
            .fillMaxWidth()
            .background(CodeBackground, RoundedCornerShape(14.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(CodeHeader, RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                .padding(start = 14.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                block.language.ifBlank { "code" },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            IconButton(onClick = { clipboard.setText(AnnotatedString(block.code)); copied = true }) {
                Icon(
                    if (copied) Icons.Outlined.Check else Icons.Outlined.ContentCopy,
                    contentDescription = if (copied) "Copied" else "Copy code",
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        SelectionContainer {
            Text(
                highlighted,
                fontFamily = CodeFont,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = Color(0xFFD8DEE9),
                softWrap = false,
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(14.dp),
            )
        }
    }
}

private fun highlight(code: String, language: String): AnnotatedString = buildAnnotatedString {
    append(code)
    for (t in CodeHighlighter.tokenize(code, language)) {
        val color = when (t.kind) {
            TokenKind.KEYWORD -> SyntaxKeyword
            TokenKind.STRING -> SyntaxString
            TokenKind.COMMENT -> SyntaxComment
            TokenKind.NUMBER -> SyntaxNumber
            TokenKind.TYPE -> SyntaxType
            TokenKind.ANNOTATION -> SyntaxAnnotation
        }
        addStyle(
            SpanStyle(color = color, fontStyle = if (t.kind == TokenKind.COMMENT) FontStyle.Italic else null),
            t.start, t.end,
        )
    }
}

@Composable
private fun TableView(table: MdBlock.Table) {
    Column(
        Modifier
            .horizontalScroll(rememberScrollState())
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp)),
    ) {
        val cols = maxOf(table.header.size, table.rows.maxOfOrNull { it.size } ?: 0)
        val all = listOf(table.header) + table.rows
        all.forEachIndexed { r, row ->
            Row(
                Modifier.background(
                    if (r == 0) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent,
                ),
            ) {
                for (c in 0 until cols) {
                    Text(
                        inline(row.getOrElse(c) { "" }),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = if (r == 0) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                        modifier = Modifier
                            .widthIn(min = 80.dp, max = 220.dp)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                }
            }
            if (r < all.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}
