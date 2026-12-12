package com.emrys.mikan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emrys.mikan.R
import androidx.compose.ui.res.stringResource

// ------------------------------------------------------------------ parsing

private sealed interface Block
private data class Para(val text: String) : Block
private data class Head(val level: Int, val text: String) : Block
private data class CodeBlk(val lang: String, val code: String) : Block
private data class ListItem(
    val level: Int,
    val ordered: Boolean,
    val number: Int,
    val text: String
)

private data class ListBlk(val items: List<ListItem>) : Block
private data class Quote(val text: String) : Block
private object Rule : Block

private val FENCE = Regex("^```(.*)$")
// Leading whitespace is captured so nesting depth can be derived from the real indent
// instead of assuming a two-space step (models use 2, 3 or 4 spaces interchangeably).
private val LIST_ITEM =
    Regex("^([ \\t]*)([-*+•·]|(\\d{1,3})[.)、．])[ \\t]+(\\S.*)$")
private val RULE = Regex("^([-*_])\\1{2,}$")

private fun parseBlocks(src: String): List<Block> {
    val lines = src.replace("\r\n", "\n").split('\n')
    val out = ArrayList<Block>()
    val para = StringBuilder()

    fun flush() {
        if (para.isNotBlank()) out.add(Para(para.toString().trim()))
        para.setLength(0)
    }

    var i = 0
    while (i < lines.size) {
        val raw = lines[i]
        val t = raw.trim()
        val fm = FENCE.find(t)
        if (fm != null) {
            flush()
            val lang = fm.groupValues[1].trim()
            val sb = StringBuilder()
            i++
            while (i < lines.size && !lines[i].trim().startsWith("```")) {
                sb.append(lines[i]).append('\n')
                i++
            }
            i++
            out.add(CodeBlk(lang, sb.toString().trimEnd('\n')))
            continue
        }
        when {
            t.isEmpty() -> {
                flush(); i++
            }
            t.startsWith("#") -> {
                flush()
                val level = t.takeWhile { it == '#' }.length.coerceIn(1, 4)
                out.add(Head(level, t.dropWhile { it == '#' }.trim()))
                i++
            }
            RULE.matches(t) -> {
                flush(); out.add(Rule); i++
            }
            t.startsWith(">") -> {
                flush()
                out.add(Quote(t.removePrefix(">").trim()))
                i++
            }
            LIST_ITEM.containsMatchIn(raw) -> {
                flush()
                val rawItems = ArrayList<ListItem>()
                var lastIdx = -1
                while (i < lines.size) {
                    val line = lines[i]
                    val m = LIST_ITEM.find(line)
                    if (m != null) {
                        val indent = m.groupValues[1].replace("\t", "    ").length
                        val marker = m.groupValues[2]
                        val ordered = marker.first().isDigit()
                        val number = if (ordered) marker.filter { it.isDigit() }.toIntOrNull() ?: 0 else 0
                        // `level` temporarily carries the raw indent until levels are mapped.
                        rawItems.add(ListItem(indent, ordered, number, m.groupValues[4].trim()))
                        lastIdx = rawItems.size - 1
                        i++
                        continue
                    }
                    if (line.isBlank()) {
                        // Models routinely put a blank line between items; it must not end the
                        // list (that restarts numbering at 1), so look ahead for the next item.
                        var j = i + 1
                        while (j < lines.size && lines[j].isBlank()) j++
                        if (j < lines.size && LIST_ITEM.containsMatchIn(lines[j])) {
                            i = j
                            continue
                        }
                        break
                    }
                    val indented = line.startsWith(" ") || line.startsWith("\t")
                    if (lastIdx >= 0 && indented) {
                        // Wrapped / continuation line of the item above.
                        rawItems[lastIdx] =
                            rawItems[lastIdx].copy(text = rawItems[lastIdx].text + " " + line.trim())
                        i++
                        continue
                    }
                    break
                }
                // Map the distinct indents actually used onto nesting levels, so a model that
                // indents children by 3 or 4 spaces still yields exactly one level per step.
                val indents = rawItems.map { it.level }.distinct().sorted()
                val items = rawItems.map { it.copy(level = indents.indexOf(it.level).coerceIn(0, 4)) }
                out.add(ListBlk(items))
            }
            else -> {
                para.append(t).append('\n'); i++
            }
        }
    }
    flush()
    return out
}

// ------------------------------------------------------------------- inline

private fun inlineMd(
    src: String,
    accent: Color,
    codeColor: Color,
    codeBg: Color
): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < src.length) {
        when {
            src.startsWith("**", i) -> {
                val end = src.indexOf("**", i + 2)
                if (end > i + 2) {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                        append(src.substring(i + 2, end))
                    }
                    i = end + 2
                } else {
                    append(src[i]); i++
                }
            }
            src.startsWith("~~", i) -> {
                val end = src.indexOf("~~", i + 2)
                if (end > i + 2) {
                    withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                        append(src.substring(i + 2, end))
                    }
                    i = end + 2
                } else {
                    append(src[i]); i++
                }
            }
            src[i] == '`' -> {
                val end = src.indexOf('`', i + 1)
                if (end > i + 1) {
                    withStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            background = codeBg,
                            color = codeColor,
                            fontSize = 13.5.sp
                        )
                    ) { append(" " + src.substring(i + 1, end) + " ") }
                    i = end + 1
                } else {
                    append(src[i]); i++
                }
            }
            src[i] == '*' && i + 1 < src.length && src[i + 1] != ' ' -> {
                val end = src.indexOf('*', i + 1)
                if (end > i + 1) {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        append(src.substring(i + 1, end))
                    }
                    i = end + 1
                } else {
                    append(src[i]); i++
                }
            }
            src[i] == '[' -> {
                val close = src.indexOf(']', i)
                val open = if (close > 0) src.indexOf('(', close) else -1
                val end = if (open == close + 1) src.indexOf(')', open) else -1
                if (close > 0 && open > 0 && end > 0) {
                    withStyle(
                        SpanStyle(color = accent, textDecoration = TextDecoration.Underline)
                    ) { append(src.substring(i + 1, close)) }
                    i = end + 1
                } else {
                    append(src[i]); i++
                }
            }
            else -> {
                append(src[i]); i++
            }
        }
    }
}

// ------------------------------------------------------------------ render

@Composable
fun MarkdownText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
    fontSize: TextUnit = 15.sp,
    onCopy: (String) -> Unit = {}
) {
    val blocks = remember(text) { parseBlocks(text) }
    val scheme = MaterialTheme.colorScheme
    val codeBg = scheme.surfaceVariant

    // Carries the ordered-list counter across blocks of one message (reset per message).
    var orderedSeq = 0
    Column(modifier, verticalArrangement = Arrangement.spacedBy(9.dp)) {
        blocks.forEach { b ->
            when (b) {
                is Para -> Text(
                    inlineMd(b.text, scheme.primary, scheme.onSurface, codeBg),
                    color = color,
                    fontSize = fontSize,
                    lineHeight = (fontSize.value * 1.62f).sp
                )

                is Head -> Text(
                    inlineMd(b.text, scheme.primary, scheme.onSurface, codeBg),
                    color = color,
                    fontSize = when (b.level) {
                        1 -> 21.sp
                        2 -> 19.sp
                        3 -> 17.sp
                        else -> 16.sp
                    },
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 28.sp,
                    modifier = Modifier.padding(top = 2.dp)
                )

                is CodeBlk -> Surface(
                    color = codeBg,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Row(
                            Modifier.fillMaxWidth().padding(start = 12.dp, end = 6.dp, top = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                b.lang.ifBlank { "code" },
                                style = MaterialTheme.typography.labelMedium,
                                color = scheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            CopyIcon(onClick = { onCopy(b.code) })
                        }
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(start = 12.dp, end = 12.dp, bottom = 12.dp, top = 2.dp)
                        ) {
                            Text(
                                b.code,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.5.sp,
                                lineHeight = 19.sp,
                                color = color
                            )
                        }
                    }
                }

                is ListBlk -> {
                    // A reply often contains several numbered sections ("1. 2." + prose +
                    // "1. 2."). Rendering each from 1 looks like duplicated content, so a
                    // top-level ordered list that restarts at 1 continues the previous count.
                    val topLevelOrdered = b.items.isNotEmpty() &&
                        b.items.all { it.level == 0 && it.ordered }
                    val offset = if (topLevelOrdered && orderedSeq > 0 &&
                        b.items.first().number == 1
                    ) orderedSeq else 0
                    var lastShown = orderedSeq
                    // Numbering is counted per nesting level and never shared with children,
                    // and an explicit number written by the model wins over our counter, so
                    // "1. 2. 3." followed by nested "1) 2)" stays consistent instead of
                    // repeating 3. 4. 5. 6. in one flat sequence.
                    val counters = IntArray(5)
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        b.items.forEach { item ->
                            for (k in item.level + 1..4) counters[k] = 0
                            val marker = when {
                                item.ordered -> {
                                    val n = if (item.number > 0) item.number + offset
                                    else (counters[item.level] + 1 + offset)
                                    counters[item.level] = n
                                    lastShown = n
                                    "$n."
                                }
                                item.level == 0 -> "•"
                                item.level == 1 -> "◦"
                                else -> "▪"
                            }
                            Row(Modifier.padding(start = (item.level * 18).dp)) {
                                Text(
                                    marker,
                                    color = scheme.primary,
                                    fontSize = fontSize,
                                    lineHeight = (fontSize.value * 1.62f).sp,
                                    modifier = Modifier.width(if (item.ordered) 26.dp else 16.dp)
                                )
                                Text(
                                    inlineMd(item.text, scheme.primary, scheme.onSurface, codeBg),
                                    color = color,
                                    fontSize = fontSize,
                                    lineHeight = (fontSize.value * 1.62f).sp,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                    if (topLevelOrdered) orderedSeq = lastShown
                }

                is Quote -> Row {
                    Box(
                        Modifier
                            .width(3.dp)
                            .height(18.dp)
                            .background(scheme.primary, RoundedCornerShape(2.dp))
                    )
                    Text(
                        inlineMd(b.text, scheme.primary, scheme.onSurface, codeBg),
                        color = scheme.onSurfaceVariant,
                        fontSize = (fontSize.value - 0.5f).sp,
                        lineHeight = (fontSize.value * 1.6f).sp,
                        modifier = Modifier.padding(start = 10.dp)
                    )
                }

                Rule -> Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(scheme.outlineVariant)
                )
            }
        }
    }
}

@Composable
private fun CopyIcon(onClick: () -> Unit) {
    Box(
        Modifier
            .size(30.dp)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painterResource(R.drawable.ic_copy),
            contentDescription = stringResource(R.string.action_copy),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(15.dp)
        )
    }
}
