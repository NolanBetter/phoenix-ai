package io.github.nolanbetter.phoenix.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.nolanbetter.phoenix.ui.theme.Phoenix
import io.github.nolanbetter.phoenix.ui.theme.PhoenixColors
import kotlinx.coroutines.delay

// A small Markdown renderer for answers: paragraphs, headings, lists,
// quotes, tables, code blocks (with a copy button) and inline styles.
// It copes with half-written Markdown while an answer streams in.

sealed interface MdBlock {
    data class Paragraph(val text: String) : MdBlock
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Code(val lang: String, val code: String) : MdBlock
    data class Items(val ordered: Boolean, val items: List<Item>) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class Table(val header: List<String>, val rows: List<List<String>>) : MdBlock
    data object Rule : MdBlock
}

data class Item(val level: Int, val marker: String, val text: String)

object Markdown {
    private val heading = Regex("""^\s{0,3}(#{1,6})\s+(.*?)\s*#*\s*$""")
    private val rule = Regex("""^\s{0,3}([-*_])(\s*\1){2,}\s*$""")
    private val item = Regex("""^(\s*)([-*+]|\d{1,3}[.)])\s+(.*)$""")
    private val fence = Regex("""^\s{0,3}(```+|~~~+)\s*([\w+#.-]*).*$""")
    private val tableSep = Regex("""^\s*\|?\s*:?-{2,}:?\s*(\|\s*:?-{2,}:?\s*)*\|?\s*$""")

    fun parse(src: String): List<MdBlock> {
        val lines = src.replace("\r\n", "\n").split('\n')
        val out = mutableListOf<MdBlock>()
        val para = mutableListOf<String>()
        fun flush() {
            if (para.isNotEmpty()) out += MdBlock.Paragraph(para.joinToString("\n").trim())
            para.clear()
        }
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val f = fence.matchEntire(line)
            when {
                f != null -> {
                    flush()
                    val marker = f.groupValues[1]
                    val code = mutableListOf<String>()
                    i++
                    while (i < lines.size && !lines[i].trimStart().startsWith(marker)) code += lines[i++]
                    out += MdBlock.Code(f.groupValues[2], code.joinToString("\n").trimEnd())
                }
                line.isBlank() -> flush()
                heading.matchEntire(line) != null -> {
                    flush()
                    val m = heading.matchEntire(line)!!
                    out += MdBlock.Heading(m.groupValues[1].length, m.groupValues[2])
                }
                rule.matches(line) -> {
                    flush()
                    out += MdBlock.Rule
                }
                line.contains('|') && i + 1 < lines.size && tableSep.matches(lines[i + 1]) -> {
                    flush()
                    val header = cells(line)
                    i += 2
                    val rows = mutableListOf<List<String>>()
                    while (i < lines.size && lines[i].contains('|') && lines[i].isNotBlank()) rows += cells(lines[i++])
                    out += MdBlock.Table(header, rows)
                    continue
                }
                item.matches(line) -> {
                    flush()
                    val items = mutableListOf<Item>()
                    val ordered = item.matchEntire(line)!!.groupValues[2].first().isDigit()
                    while (i < lines.size) {
                        val m = item.matchEntire(lines[i])
                        // A top-level item of the other kind (1. after -) starts a new list.
                        if (m != null && m.groupValues[1].length < 2 && m.groupValues[2].first().isDigit() != ordered) break
                        if (m != null) {
                            items += Item(m.groupValues[1].length / 2, m.groupValues[2], m.groupValues[3])
                        } else if (lines[i].isNotBlank() && lines[i].startsWith("  ") && items.isNotEmpty()) {
                            val last = items.removeAt(items.lastIndex)
                            items += last.copy(text = last.text + "\n" + lines[i].trim())
                        } else {
                            break
                        }
                        i++
                    }
                    out += MdBlock.Items(ordered, items)
                    continue
                }
                line.trimStart().startsWith(">") -> {
                    flush()
                    val quote = mutableListOf<String>()
                    while (i < lines.size && lines[i].trimStart().startsWith(">")) {
                        quote += lines[i].trimStart().removePrefix(">").removePrefix(" ")
                        i++
                    }
                    out += MdBlock.Quote(quote.joinToString("\n"))
                    continue
                }
                else -> para += line
            }
            i++
        }
        flush()
        return out
    }

    private fun cells(line: String): List<String> =
        line.trim().removePrefix("|").removeSuffix("|").split('|').map { it.trim() }

    /** Inline Markdown (bold, italic, code, strikethrough, links) as styled text. */
    fun inline(text: String, colors: PhoenixColors): AnnotatedString = buildAnnotatedString { appendInline(text, colors, 0) }

    private fun AnnotatedString.Builder.appendInline(s: String, c: PhoenixColors, depth: Int) {
        var i = 0
        val plain = StringBuilder()
        fun flushPlain() {
            if (plain.isNotEmpty()) append(plain.toString())
            plain.clear()
        }
        while (i < s.length) {
            val ch = s[i]
            // `code`
            if (ch == '`') {
                val end = s.indexOf('`', i + 1)
                if (end > i) {
                    flushPlain()
                    withStyle(SpanStyle(fontFamily = FontFamily.Monospace, fontSize = 0.92.em, background = c.raise2, color = c.text)) {
                        append("\u2009" + s.substring(i + 1, end) + "\u2009")
                    }
                    i = end + 1
                    continue
                }
            }
            if (depth < 4) {
                // **bold** / __bold__
                if ((s.startsWith("**", i) || s.startsWith("__", i))) {
                    val mark = s.substring(i, i + 2)
                    val end = s.indexOf(mark, i + 2)
                    if (end > i + 2) {
                        flushPlain()
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { appendInline(s.substring(i + 2, end), c, depth + 1) }
                        i = end + 2
                        continue
                    }
                }
                // ~~strike~~
                if (s.startsWith("~~", i)) {
                    val end = s.indexOf("~~", i + 2)
                    if (end > i + 2) {
                        flushPlain()
                        withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { appendInline(s.substring(i + 2, end), c, depth + 1) }
                        i = end + 2
                        continue
                    }
                }
                // *italic* / _italic_ (not "2 * 3" or snake_case)
                if ((ch == '*' || ch == '_') && i + 1 < s.length && !s[i + 1].isWhitespace() &&
                    (i == 0 || !s[i - 1].isLetterOrDigit())
                ) {
                    var end = s.indexOf(ch, i + 1)
                    while (end > 0 && end + 1 < s.length && s[end + 1].isLetterOrDigit()) end = s.indexOf(ch, end + 1)
                    if (end > i + 1 && !s[end - 1].isWhitespace()) {
                        flushPlain()
                        withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { appendInline(s.substring(i + 1, end), c, depth + 1) }
                        i = end + 1
                        continue
                    }
                }
                // [text](https://…)
                if (ch == '[') {
                    val close = s.indexOf("](", i + 1)
                    val end = if (close > 0) s.indexOf(')', close + 2) else -1
                    if (close > 0 && end > close) {
                        val url = s.substring(close + 2, end).trim()
                        if (url.startsWith("http://") || url.startsWith("https://")) {
                            flushPlain()
                            withLink(LinkAnnotation.Url(url, TextLinkStyles(SpanStyle(color = c.ember, textDecoration = TextDecoration.Underline)))) {
                                appendInline(s.substring(i + 1, close), c, depth + 1)
                            }
                            i = end + 1
                            continue
                        }
                    }
                }
            }
            plain.append(ch)
            i++
        }
        flushPlain()
    }
}

@Composable
fun MarkdownText(
    text: String,
    modifier: Modifier = Modifier,
    onCopy: (String) -> Unit = {},
) {
    val c = Phoenix.colors
    val blocks = remember(text) { Markdown.parse(text) }
    val body = MaterialTheme.typography.bodyLarge.copy(color = c.text)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (b in blocks) {
            when (b) {
                is MdBlock.Paragraph -> SelectionContainer {
                    Text(remember(b.text, c) { Markdown.inline(b.text, c) }, style = body)
                }
                is MdBlock.Heading -> Text(
                    remember(b.text, c) { Markdown.inline(b.text, c) },
                    style = when (b.level) {
                        1 -> MaterialTheme.typography.headlineSmall
                        2 -> MaterialTheme.typography.titleLarge
                        else -> MaterialTheme.typography.titleMedium
                    },
                    color = c.text,
                    modifier = Modifier.padding(top = 4.dp),
                )
                is MdBlock.Code -> CodeBlock(b.lang, b.code, onCopy)
                is MdBlock.Items -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    var n = 0
                    for (it in b.items) {
                        val number = if (b.ordered) (it.marker.takeWhile(Char::isDigit).toIntOrNull() ?: ++n).also { v -> n = v } else 0
                        Row(Modifier.padding(start = (it.level * 18).dp)) {
                            Text(
                                if (b.ordered) "$number." else if (it.level == 0) "•" else "◦",
                                style = body.copy(color = if (b.ordered) c.muted else c.ember),
                                modifier = Modifier.width(if (b.ordered) 26.dp else 18.dp),
                            )
                            SelectionContainer { Text(remember(it.text, c) { Markdown.inline(it.text, c) }, style = body) }
                        }
                    }
                }
                is MdBlock.Quote -> Row(Modifier.height(IntrinsicSize.Min)) {
                    Box(Modifier.width(3.dp).fillMaxHeight().background(c.ember.copy(alpha = 0.6f), RoundedCornerShape(2.dp)))
                    Spacer(Modifier.width(12.dp))
                    Text(remember(b.text, c) { Markdown.inline(b.text, c) }, style = body.copy(color = c.muted))
                }
                is MdBlock.Table -> TableBlock(b, body)
                MdBlock.Rule -> Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
            }
        }
    }
}

@Composable
private fun CodeBlock(lang: String, code: String, onCopy: (String) -> Unit) {
    val c = Phoenix.colors
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1600)
            copied = false
        }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (c.dark) Color0D else c.panel)
            .border(1.dp, c.line, RoundedCornerShape(14.dp)),
    ) {
        Row(
            Modifier.fillMaxWidth().background(c.raise.copy(alpha = 0.55f)).padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(lang.ifBlank { "code" }, style = MaterialTheme.typography.labelMedium, color = c.faint, modifier = Modifier.weight(1f))
            Row(
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onCopy(code); copied = true }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AnimatedContent(copied, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "copy") { done ->
                    Icon(if (done) PhoenixIcons.Check else PhoenixIcons.ContentCopy, null, Modifier.size(16.dp), tint = if (done) c.ember else c.muted)
                }
                Spacer(Modifier.width(6.dp))
                Text(if (copied) "Copied" else "Copy", style = MaterialTheme.typography.labelMedium, color = c.muted)
            }
        }
        SelectionContainer {
            Text(
                code,
                style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 19.sp, color = c.text),
                softWrap = false,
                modifier = Modifier.horizontalScroll(rememberScrollState()).padding(14.dp),
            )
        }
    }
}

private val Color0D = androidx.compose.ui.graphics.Color(0xFF160C0E)

@Composable
private fun TableBlock(t: MdBlock.Table, body: TextStyle) {
    val c = Phoenix.colors
    val rows = listOf(t.header) + t.rows
    val cols = rows.maxOf { it.size }.coerceAtLeast(1)
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, c.line, RoundedCornerShape(12.dp)),
    ) {
        val fullWidth = maxWidth
        Box(Modifier.horizontalScroll(rememberScrollState())) {
            // Columns as wide as their widest cell (within limits), stretched to fill the width.
            Layout(
                content = {
                    rows.forEachIndexed { r, row ->
                        val bg = when {
                            r == 0 -> c.raise
                            r % 2 == 0 -> c.panel.copy(alpha = 0.5f)
                            else -> androidx.compose.ui.graphics.Color.Transparent
                        }
                        for (col in 0 until cols) {
                            Text(
                                Markdown.inline(row.getOrElse(col) { "" }, c),
                                style = body.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = if (r == 0) FontWeight.SemiBold else null),
                                modifier = Modifier.background(bg).padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                    }
                },
                modifier = Modifier.widthIn(min = fullWidth),
            ) { cells, constraints ->
                val minCell = 56.dp.roundToPx()
                val maxCell = 240.dp.roundToPx()
                val widths = IntArray(cols) { col ->
                    rows.indices.maxOf { r -> cells[r * cols + col].maxIntrinsicWidth(Constraints.Infinity).coerceIn(minCell, maxCell) }
                }
                val extra = constraints.minWidth - widths.sum()
                if (extra > 0) {
                    val total = widths.sum().toFloat()
                    var given = 0
                    for (i in widths.indices) {
                        val add = if (i == widths.lastIndex) extra - given else (extra * widths[i] / total).toInt()
                        widths[i] += add
                        given += add
                    }
                }
                val heights = IntArray(rows.size) { r ->
                    (0 until cols).maxOf { col -> cells[r * cols + col].minIntrinsicHeight(widths[col]) }
                }
                val placeables = cells.mapIndexed { i, m -> m.measure(Constraints.fixed(widths[i % cols], heights[i / cols])) }
                layout(widths.sum(), heights.sum()) {
                    var y = 0
                    for (r in rows.indices) {
                        var x = 0
                        for (col in 0 until cols) {
                            placeables[r * cols + col].place(x, y)
                            x += widths[col]
                        }
                        y += heights[r]
                    }
                }
            }
        }
    }
}
