package com.switchtowork.claudify.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.switchtowork.claudify.ui.pebble.PebbleDim
import com.switchtowork.claudify.ui.pebble.PebblePal
import com.switchtowork.claudify.ui.pebble.PebbleType
import com.switchtowork.claudify.ui.pebble.PebblifyIcons
import com.switchtowork.claudify.ui.pebble.pebble

/** The block types the renderer understands. */
sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock

    data class Paragraph(val text: String) : MdBlock

    data class Code(val lang: String, val code: String) : MdBlock

    data class Bullets(val items: List<String>) : MdBlock

    data class Numbers(val items: List<String>) : MdBlock

    data class Quote(val text: String) : MdBlock

    data object Rule : MdBlock
}

private val orderedItem = Regex("^\\s*\\d+[.)]\\s+")
private val bulletItem = Regex("^\\s*[-*+]\\s+")

/** A small, forgiving Markdown reader: headings, paragraphs, code fences, lists, quotes and rules. */
fun parseMarkdown(source: String): List<MdBlock> {
    val lines = source.replace("\r\n", "\n").split("\n")
    val out = mutableListOf<MdBlock>()
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()
        when {
            trimmed.isEmpty() -> i++
            trimmed.startsWith("```") -> {
                val lang = trimmed.removePrefix("```").trim()
                val code = StringBuilder()
                i++
                while (i < lines.size && !lines[i].trim().startsWith("```")) {
                    code.append(lines[i]).append('\n')
                    i++
                }
                i++ // closing fence
                out += MdBlock.Code(lang, code.toString().trimEnd('\n'))
            }
            trimmed.startsWith("#") -> {
                val level = trimmed.takeWhile { it == '#' }.length.coerceIn(1, 6)
                val text = trimmed.drop(level).trim()
                if (text.isNotEmpty()) out += MdBlock.Heading(level, text)
                i++
            }
            trimmed == "---" || trimmed == "***" || trimmed == "___" -> {
                out += MdBlock.Rule
                i++
            }
            trimmed.startsWith(">") -> {
                val quote = StringBuilder()
                while (i < lines.size && lines[i].trim().startsWith(">")) {
                    if (quote.isNotEmpty()) quote.append('\n')
                    quote.append(lines[i].trim().removePrefix(">").trim())
                    i++
                }
                out += MdBlock.Quote(quote.toString())
            }
            bulletItem.containsMatchIn(line) -> {
                val items = mutableListOf<String>()
                while (i < lines.size && bulletItem.containsMatchIn(lines[i])) {
                    items += lines[i].trim().replace(bulletItem, "")
                    i++
                }
                out += MdBlock.Bullets(items)
            }
            orderedItem.containsMatchIn(line) -> {
                val items = mutableListOf<String>()
                while (i < lines.size && orderedItem.containsMatchIn(lines[i])) {
                    items += lines[i].trim().replace(orderedItem, "")
                    i++
                }
                out += MdBlock.Numbers(items)
            }
            else -> {
                val para = StringBuilder()
                while (
                    i < lines.size &&
                    lines[i].trim().isNotEmpty() &&
                    !lines[i].trim().startsWith("```") &&
                    !lines[i].trim().startsWith("#") &&
                    !bulletItem.containsMatchIn(lines[i]) &&
                    !orderedItem.containsMatchIn(lines[i]) &&
                    !lines[i].trim().startsWith(">")
                ) {
                    if (para.isNotEmpty()) para.append('\n')
                    para.append(lines[i].trim())
                    i++
                }
                out += MdBlock.Paragraph(para.toString())
            }
        }
    }
    return out
}

/** Inline Markdown: bold, italic, strikethrough, inline code and links, as one styled string. */
@Composable
fun inlineMarkdown(text: String): AnnotatedString {
    val pal = pebble
    return remember(text, pal.ink, pal.panel, pal.accent) { buildInline(text, pal) }
}

private fun buildInline(text: String, pal: PebblePal): AnnotatedString {
    val builder = AnnotatedString.Builder()
    val n = text.length
    var i = 0
    while (i < n) {
        val c = text[i]
        when {
            c == '`' -> {
                val end = text.indexOf('`', i + 1)
                if (end > i) {
                    builder.pushStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            background = pal.panel,
                            color = pal.ink,
                            fontSize = 13.sp,
                        ),
                    )
                    builder.append(text.substring(i + 1, end))
                    builder.pop()
                    i = end + 1
                } else {
                    builder.append(c)
                    i++
                }
            }
            c == '*' && i + 1 < n && text[i + 1] == '*' -> {
                val end = text.indexOf("**", i + 2)
                if (end > i + 1) {
                    builder.pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                    builder.append(text.substring(i + 2, end))
                    builder.pop()
                    i = end + 2
                } else {
                    builder.append(c)
                    i++
                }
            }
            c == '~' && i + 1 < n && text[i + 1] == '~' -> {
                val end = text.indexOf("~~", i + 2)
                if (end > i + 1) {
                    builder.pushStyle(SpanStyle(textDecoration = TextDecoration.LineThrough))
                    builder.append(text.substring(i + 2, end))
                    builder.pop()
                    i = end + 2
                } else {
                    builder.append(c)
                    i++
                }
            }
            (c == '*' || c == '_') && i + 1 < n && !text[i + 1].isWhitespace() -> {
                val end = text.indexOf(c, i + 1)
                if (end > i + 1 && !text[end - 1].isWhitespace()) {
                    builder.pushStyle(SpanStyle(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic))
                    builder.append(text.substring(i + 1, end))
                    builder.pop()
                    i = end + 1
                } else {
                    builder.append(c)
                    i++
                }
            }
            c == '[' -> {
                val close = text.indexOf(']', i + 1)
                if (close > i && close + 1 < n && text[close + 1] == '(') {
                    val end = text.indexOf(')', close + 2)
                    if (end > close) {
                        builder.pushStyle(
                            SpanStyle(
                                color = pal.accentDeep,
                                textDecoration = TextDecoration.Underline,
                            ),
                        )
                        builder.append(text.substring(i + 1, close))
                        builder.pop()
                        i = end + 1
                    } else {
                        builder.append(c)
                        i++
                    }
                } else {
                    builder.append(c)
                    i++
                }
            }
            else -> {
                builder.append(c)
                i++
            }
        }
    }
    return builder.toAnnotatedString()
}

/** Renders Markdown text in Pebble's type, with code blocks as their own panels. */
@Composable
fun MarkdownText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = PebbleType.body,
    color: Color = pebble.ink,
) {
    val blocks = remember(text) { parseMarkdown(text) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Heading -> {
                    val headingStyle =
                        when (block.level) {
                            1 -> PebbleType.sheetTitle
                            2 -> PebbleType.title.copy(fontSize = 20.sp, lineHeight = 26.sp)
                            else -> PebbleType.row
                        }
                    Text(inlineMarkdown(block.text), style = headingStyle, color = color)
                }
                is MdBlock.Paragraph -> Text(inlineMarkdown(block.text), style = style, color = color)
                is MdBlock.Code -> CodeBlock(block.lang, block.code)
                is MdBlock.Bullets ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        block.items.forEach { item ->
                            Row {
                                Text("•", style = style, color = pebble.muted, modifier = Modifier.width(16.dp))
                                Text(inlineMarkdown(item), style = style, color = color, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                is MdBlock.Numbers ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        block.items.forEachIndexed { index, item ->
                            Row {
                                Text("${index + 1}.", style = style, color = pebble.muted, modifier = Modifier.width(24.dp))
                                Text(inlineMarkdown(item), style = style, color = color, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                is MdBlock.Quote ->
                    Row(Modifier.height(IntrinsicSize.Min)) {
                        Box(
                            Modifier
                                .width(3.dp)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(2.dp))
                                .background(pebble.accent.copy(alpha = 0.45f)),
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(inlineMarkdown(block.text), style = style, color = pebble.muted, modifier = Modifier.weight(1f))
                    }
                MdBlock.Rule -> Box(Modifier.fillMaxWidth().height(1.dp).background(pebble.hair))
            }
        }
    }
}

/** A fenced code block: a panel with the language on top, a copy button, and the code scrolling sideways. */
@Composable
fun CodeBlock(
    lang: String,
    code: String,
    modifier: Modifier = Modifier,
) {
    val pal = pebble
    val clipboard = LocalClipboardManager.current
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(PebbleDim.tile))
            .background(pal.panel),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 0.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                lang.ifBlank { "code" },
                style = PebbleType.label,
                color = pal.muted,
                modifier = Modifier.weight(1f),
            )
            Row(
                Modifier
                    .clip(RoundedCornerShape(PebbleDim.pill))
                    .clickable { clipboard.setText(AnnotatedString(code)) }
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(PebblifyIcons.ContentCopy, null, tint = pal.muted, modifier = Modifier.size(14.dp))
                Text("Copy", style = PebbleType.label, color = pal.muted)
            }
        }
        Box(
            Modifier
                .horizontalScroll(rememberScrollState())
                .padding(start = 14.dp, end = 14.dp, top = 2.dp, bottom = 12.dp),
        ) {
            Text(
                code,
                style = PebbleType.body.copy(fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 19.sp),
                color = pal.ink,
            )
        }
    }
}
