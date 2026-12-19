package com.mobilefork.hermesagent.ui.chat.rich

/** The fenced blocks a reply can draw instead of printing, as the desktop app's chat does. */
internal enum class RichLanguage(val fence: String, val aliases: Set<String> = emptySet()) {
    Widget("widget"),
    Html("html"),
    Chart("chart"),
    Mermaid("mermaid"),
    Svg("svg"),

    /** Structured JSON drawn with the app's own components: cards, steps, flows, comparisons. */
    Ui("ui", setOf("visual", "a2ui"));

    companion object {
        fun fromFence(name: String): RichLanguage? {
            val wanted = name.lowercase()
            return entries.firstOrNull { it.fence == wanted || wanted in it.aliases }
        }
    }
}

/** A picture the reply shows: only https addresses are ever loaded. */
internal data class RichImage(val url: String, val alt: String)

internal sealed interface RichSegment {
    data class Text(val text: String) : RichSegment

    /** [closed] is false while the block is still being written; it is only drawn once closed. */
    data class Block(val language: RichLanguage, val code: String, val closed: Boolean) : RichSegment

    /** One or more `![caption](https://…)` lines in a row: one picture, or a grid of them. */
    data class Images(val images: List<RichImage>) : RichSegment

    /** A Markdown table, drawn as a real table instead of pipes. */
    data class Table(val columns: List<String>, val rows: List<List<String>>) : RichSegment
}

private val FENCE_OPEN = Regex("""^ {0,3}(`{3,})\s*([A-Za-z0-9_-]*)\s*$""")
private val WHOLE_PAGE_START = Regex("""^\s*(<!doctype\s+html|<html[\s>])""", RegexOption.IGNORE_CASE)
private val WHOLE_PAGE_END = Regex("""</html\s*>\s*$""", RegexOption.IGNORE_CASE)

/**
 * Splits a reply into text and drawable blocks. Other code fences stay in the text, and a drawable
 * fence quoted inside one of them stays code. A reply that is nothing but an HTML page counts as a
 * block too, because models often answer "show me a page" without a fence.
 */
internal fun parseRichSegments(content: String): List<RichSegment> {
    if ("```" !in content) return wholePageOrText(content)
    val segments = mutableListOf<RichSegment>()
    val text = StringBuilder()
    val code = StringBuilder()
    var open: RichLanguage? = null
    var openTicks = 0
    var plainFenceTicks = 0

    fun flushText() {
        if (text.isNotBlank()) segments += splitTextSegment(text.toString().trim('\n'))
        text.clear()
    }

    for (line in content.replace("\r\n", "\n").split('\n')) {
        val fence = FENCE_OPEN.find(line)
        val ticks = fence?.groupValues?.get(1)?.length ?: 0
        val name = fence?.groupValues?.get(2).orEmpty()
        when {
            open != null -> {
                if (fence != null && name.isEmpty() && ticks >= openTicks) {
                    flushText()
                    segments += RichSegment.Block(open!!, code.toString().trim('\n'), closed = true)
                    code.clear()
                    open = null
                } else {
                    code.append(line).append('\n')
                }
            }
            plainFenceTicks > 0 -> {
                text.append(line).append('\n')
                if (fence != null && name.isEmpty() && ticks >= plainFenceTicks) plainFenceTicks = 0
            }
            fence != null -> {
                val language = RichLanguage.fromFence(name)
                if (language != null) {
                    open = language
                    openTicks = ticks
                } else {
                    plainFenceTicks = ticks
                    text.append(line).append('\n')
                }
            }
            else -> text.append(line).append('\n')
        }
    }
    flushText()
    open?.let { segments += RichSegment.Block(it, code.toString().trim('\n'), closed = false) }
    return segments.ifEmpty { listOf(RichSegment.Text(content)) }
}

private fun wholePageOrText(content: String): List<RichSegment> =
    if (WHOLE_PAGE_START.containsMatchIn(content) && WHOLE_PAGE_END.containsMatchIn(content)) {
        listOf(RichSegment.Block(RichLanguage.Html, content.trim(), closed = true))
    } else {
        splitTextSegment(content).ifEmpty { listOf(RichSegment.Text(content)) }
    }

private val IMAGE = Regex("""!\[([^\]\n]*)]\(\s*<?([^)\s>]+)>?(?:\s+"[^"\n]*")?\s*\)""")
private val TABLE_SEPARATOR = Regex("""^\s*\|?\s*:?-{3,}:?\s*(\|\s*:?-{3,}:?\s*)*\|?\s*$""")
private val ANY_FENCE = Regex("""^ {0,3}(`{3,}|~{3,})""")

internal const val RICH_IMAGES_PER_GROUP = 12

/**
 * Lifts the parts of prose the chat can draw better out of it: lines that hold nothing but https
 * pictures, and Markdown tables. Anything inside a code fence stays text, and so does a picture
 * that is not https or sits in the middle of a sentence.
 */
internal fun splitTextSegment(text: String): List<RichSegment> {
    val lines = text.split('\n')
    val out = mutableListOf<RichSegment>()
    val prose = StringBuilder()
    var fenceTicks = 0
    var index = 0

    fun flushProse() {
        val chunk = prose.toString().trim('\n')
        if (chunk.isNotBlank()) out += RichSegment.Text(chunk)
        prose.clear()
    }

    while (index < lines.size) {
        val line = lines[index]
        val fence = ANY_FENCE.find(line)
        if (fence != null) {
            val ticks = fence.groupValues[1].length
            val bare = line.trim().all { it == '`' || it == '~' }
            if (fenceTicks == 0) fenceTicks = ticks else if (bare && ticks >= fenceTicks) fenceTicks = -1
        }
        val inFence = fenceTicks != 0
        if (fenceTicks == -1) fenceTicks = 0
        if (!inFence) {
            val pictures = imageOnlyLine(line)
            if (pictures != null) {
                flushProse()
                val previous = out.lastOrNull() as? RichSegment.Images
                if (previous != null && previous.images.size < RICH_IMAGES_PER_GROUP) {
                    out[out.lastIndex] = RichSegment.Images((previous.images + pictures).take(RICH_IMAGES_PER_GROUP))
                } else {
                    out += RichSegment.Images(pictures.take(RICH_IMAGES_PER_GROUP))
                }
                index++
                continue
            }
            val table = tableAt(lines, index)
            if (table != null) {
                flushProse()
                out += table.first
                index = table.second
                continue
            }
        }
        // A blank line between two picture lines keeps them in one grid.
        if (line.isBlank() && out.lastOrNull() is RichSegment.Images && prose.isEmpty()) {
            index++
            continue
        }
        prose.append(line).append('\n')
        index++
    }
    flushProse()
    return out
}

/** The pictures on a line that holds nothing else, or null. */
private fun imageOnlyLine(line: String): List<RichImage>? {
    if ("![" !in line) return null
    val matches = IMAGE.findAll(line).toList()
    if (matches.isEmpty()) return null
    if (IMAGE.replace(line, "").isNotBlank()) return null
    val images = matches.map { RichImage(url = it.groupValues[2].trim(), alt = it.groupValues[1].trim().take(200)) }
    return if (images.all { isDrawableImageUrl(it.url) }) images else null
}

internal fun isDrawableImageUrl(url: String): Boolean =
    url.length in 12..2048 && url.startsWith("https://", ignoreCase = true) && url.none { it.isWhitespace() }

/** A table starting at [start] and the line after it, or null when there is none there. */
private fun tableAt(lines: List<String>, start: Int): Pair<RichSegment.Table, Int>? {
    val header = lines[start]
    if ('|' !in header || start + 1 >= lines.size || !TABLE_SEPARATOR.matches(lines[start + 1])) return null
    val columns = tableCells(header)
    if (columns.size < 2 || columns.all { it.isBlank() }) return null
    // A rule under a sentence that happens to hold a pipe is not a table: the columns must line up.
    if (tableCells(lines[start + 1]).size != columns.size) return null
    val rows = mutableListOf<List<String>>()
    var next = start + 2
    while (next < lines.size && '|' in lines[next] && lines[next].isNotBlank()) {
        val cells = tableCells(lines[next])
        rows += List(columns.size) { cells.getOrElse(it) { "" } }
        next++
    }
    return RichSegment.Table(columns, rows) to next
}

private fun tableCells(line: String): List<String> {
    var row = line.trim()
    if (row.startsWith("|")) row = row.substring(1)
    if (row.endsWith("|") && !row.endsWith("\\|")) row = row.dropLast(1)
    return row.split(Regex("""(?<!\\)\|""")).map { cell ->
        cell.trim()
            .replace("\\|", "|")
            .replace("**", "")
            .replace("__", "")
            .replace("`", "")
    }
}

/**
 * The reply without its drawn blocks, for a list preview, the Library and sharing. Tables and
 * pictures stay as the Markdown they came from, so nothing written is lost.
 */
internal fun textWithoutRichBlocks(content: String): String =
    parseRichSegments(content)
        .mapNotNull { segment ->
            when (segment) {
                is RichSegment.Text -> segment.text
                is RichSegment.Table -> tableAsMarkdown(segment)
                is RichSegment.Images -> segment.images.joinToString("\n") { "![${it.alt}](${it.url})" }
                is RichSegment.Block -> null
            }
        }
        .joinToString("\n\n")
        .trim()

/** What a voice reads aloud: the prose only, never pipes or addresses. */
internal fun speakableReplyText(content: String): String =
    parseRichSegments(content)
        .filterIsInstance<RichSegment.Text>()
        .joinToString("\n\n") { it.text }
        .trim()

private fun tableAsMarkdown(table: RichSegment.Table): String = buildString {
    append("| ").append(table.columns.joinToString(" | ")).append(" |\n")
    append("|").append(table.columns.joinToString("|") { " --- " }).append("|")
    table.rows.forEach { row -> append("\n| ").append(row.joinToString(" | ")).append(" |") }
}
