package com.mobilefork.hermesagent.ui.chat

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.mobilefork.hermesagent.ui.i18n.HermesStrings

internal const val CHAT_BOLD_START = '\u0001'
internal const val CHAT_BOLD_END = '\u0002'
private const val CHAT_HEADING_START = '\u0003'
internal const val CHAT_CODE_START = '\u0004'

private val HEADING = Regex("""^\s{0,3}#{1,6}\s+(.*?)\s*#*\s*$""")
private val BULLET = Regex("""^(\s*)[-*+•]\s+(.*)$""")
private val RULE = Regex("""^\s*([-*_])(\s*\1){2,}\s*$""")
private val QUOTE = Regex("""^\s*>\s?(.*)$""")

/** The dot of a list, as every one of them starts. */
private const val DOT = "•  "

/**
 * An agent's reply as the chat draws it: Markdown's symbols become what they mean. Headings turn
 * into larger lines, `-`/`*` lists into bullets, rules and quote marks go, `**bold**` is drawn bold, and
 * runs of blank lines shrink to one. Everything [sanitizeChatDisplayText] already cleans stays clean.
 */
internal fun chatReplyAnnotated(
    raw: String,
    strings: HermesStrings? = null,
    /** What a web address in the reply becomes; null leaves the addresses as they are written. */
    link: ((address: String) -> LinkAnnotation)? = null,
): AnnotatedString {
    val cleaned = sanitizeChatDisplayText(raw, strings, keepBold = true)
    val lines = cleaned.lines().mapNotNull { line ->
        when {
            RULE.matches(line) -> null
            HEADING.matches(line) -> HEADING.find(line)!!.groupValues[1].let { title ->
                CHAT_HEADING_START + title.withoutBoldMarks() + CHAT_BOLD_END
            }
            BULLET.matches(line) -> BULLET.find(line)!!.let { m ->
                "  ".repeat(m.groupValues[1].length / 2) + DOT + m.groupValues[2]
            }
            QUOTE.matches(line) -> QUOTE.find(line)!!.groupValues[1]
            else -> line
        }
    }
    val text = lines.joinToString("\n").replace(Regex("\n{3,}"), "\n\n").trim('\n')
    val drawn = boldMarksToSpans(text)
    return withParagraphs(if (link == null) drawn else withLinks(drawn, link))
}

/** Drops the marks and draws what was between them bold, a heading also larger, code as code. An unclosed mark changes nothing. */
internal fun boldMarksToSpans(text: String): AnnotatedString = buildAnnotatedString {
    var cursor = 0
    while (cursor < text.length) {
        val start = text.indexOfAny(STARTS, cursor)
        if (start < 0) {
            append(text.substring(cursor).withoutBoldMarks())
            break
        }
        val end = text.indexOf(CHAT_BOLD_END, start + 1)
        append(text.substring(cursor, start).withoutBoldMarks())
        if (end < 0) {
            append(text.substring(start + 1).withoutBoldMarks())
            break
        }
        val from = length
        append(text.substring(start + 1, end).withoutBoldMarks())
        val style = when (text[start]) {
            CHAT_HEADING_START -> HeadingStyle
            CHAT_CODE_START -> CodeStyle
            else -> BoldStyle
        }
        addStyle(style, from, length)
        cursor = end + 1
    }
}

private val STARTS = charArrayOf(CHAT_BOLD_START, CHAT_HEADING_START, CHAT_CODE_START)
private val BoldStyle = SpanStyle(fontWeight = FontWeight.SemiBold)
private val HeadingStyle = SpanStyle(fontWeight = FontWeight.SemiBold, fontSize = 1.2.em, letterSpacing = (-0.01).em)

private val CodeStyle = SpanStyle(fontFamily = FontFamily.Monospace, fontSize = 0.9.em)

private fun String.withoutBoldMarks(): String = filter { it != CHAT_BOLD_END && it !in STARTS }

private val LINK = Regex("""\[([^\]\n]+)]\(<?(https?://[^\s)>]+)>?(?:\s+"[^"\n]*")?\)|https?://[^\s<>()\[\]"]*[^\s<>()\[\]".,;:!?'*_]""")

/** `[words](address)` becomes the words alone, and they and every bare address open the page. */
private fun withLinks(text: AnnotatedString, link: (String) -> LinkAnnotation): AnnotatedString {
    val found = LINK.findAll(text.text).toList()
    if (found.isEmpty()) return text
    return buildAnnotatedString {
        var from = 0
        found.forEach { match ->
            append(text.subSequence(from, match.range.first))
            val named = match.groups[1]
            val words = named?.range ?: match.range
            withLink(link(match.groups[2]?.value ?: match.value)) { append(text.subSequence(words.first, words.last + 1)) }
            from = match.range.last + 1
        }
        append(text.subSequence(from, text.length))
    }
}

private enum class LineKind { Words, Heading, List, Numbers }

private val NUMBERED = Regex("""^\s*\d{1,2}[.)]\s.*""")

/**
 * The room between the parts of a reply: half a line instead of a whole empty one, more above a heading and
 * less under it. The lines of a list hang after its dot. The text itself stays as it was, line ends included.
 */
private fun withParagraphs(text: AnnotatedString): AnnotatedString {
    if ('\n' !in text.text) return text
    class Part(val kind: LineKind, val from: Int, var to: Int)
    val parts = mutableListOf<Part>()
    var at = 0
    for (line in text.text.split('\n')) {
        val end = at + line.length
        if (line.isNotBlank()) {
            val kind = when {
                line.trimStart().startsWith(DOT) -> LineKind.List
                NUMBERED.matches(line) -> LineKind.Numbers
                text.spanStyles.any { it.item === HeadingStyle && it.start == at && it.end == end } -> LineKind.Heading
                else -> LineKind.Words
            }
            val last = parts.lastOrNull()
            // Lines that follow each other and are of one kind are one paragraph.
            if (last != null && last.kind == kind && kind != LineKind.Heading && last.to == at - 1) last.to = end else parts += Part(kind, at, end)
        }
        at = end + 1
    }
    return buildAnnotatedString {
        append(text)
        parts.forEachIndexed { index, part ->
            when (part.kind) {
                LineKind.List -> addStyle(HangingList, part.from, part.to)
                LineKind.Numbers -> addStyle(HangingNumbers, part.from, part.to)
                else -> Unit
            }
            val next = parts.getOrNull(index + 1) ?: return@forEachIndexed
            val ends = next.from - part.to
            val room = when {
                next.kind == LineKind.Heading -> 20f
                part.kind == LineKind.Heading -> 6f
                ends > 1 -> 12f
                else -> 6f
            }
            // The line ends between two parts become empty lines, one more than there are ends, of the height the room needs.
            addStyle(ParagraphStyle(lineHeight = (room / (ends + 1)).sp), part.to, next.from)
        }
    }
}

private val HangingList = ParagraphStyle(textIndent = TextIndent(restLine = 14.sp))
private val HangingNumbers = ParagraphStyle(textIndent = TextIndent(restLine = 18.sp))

/** A reply cut at its code fences: its words, and code as it was written. */
internal sealed interface ReplyPart {
    data class Words(val text: String) : ReplyPart
    data class Code(val language: String, val code: String) : ReplyPart
}

private val FENCE = Regex("""^\s{0,3}(`{3,}|~{3,})\s*([\w+#.-]*).*$""")

/** Code that is still being written counts as code from its first line. */
internal fun replyParts(text: String): List<ReplyPart> {
    if ("```" !in text && "~~~" !in text) return listOf(ReplyPart.Words(text))
    val parts = mutableListOf<ReplyPart>()
    val lines = mutableListOf<String>()
    var fence: String? = null
    var language = ""
    fun close() {
        val body = lines.joinToString("\n").trim('\n')
        if (body.isNotBlank()) parts += if (fence == null) ReplyPart.Words(body) else ReplyPart.Code(language, body)
        lines.clear()
    }
    text.replace("\r\n", "\n").split('\n').forEach { line ->
        val mark = FENCE.find(line)
        val open = fence
        when {
            mark != null && open == null -> {
                close()
                fence = mark.groupValues[1]
                language = mark.groupValues[2]
            }
            mark != null && open != null && line.trim().startsWith(open) && line.trim().all { it == open[0] } -> {
                close()
                fence = null
            }
            else -> lines += line
        }
    }
    close()
    return parts.ifEmpty { listOf(ReplyPart.Words(text)) }
}
