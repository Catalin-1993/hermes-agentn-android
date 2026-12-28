package com.mobilefork.hermesagent.library

import com.example.data.model.NotionBlock
import com.example.data.model.NotionBlockType

/** A page as Markdown and back: the form in which the agent reads and writes it, and in which it leaves the app. */
object PageMarkdown {
    /** What stands in front of a link to another page of the library. */
    const val PAGE_ADDRESS = "page:"

    private val PICTURE_LINE = Regex("^!\\[([^\\]]*)]\\(([^)\\s]+)\\)$")
    private val LINK_LINE = Regex("^\\[([^\\]]+)]\\(([^)\\s]+)\\)$")
    private val TODO_LINE = Regex("^[-*+] \\[([ xX])](?: (.*))?$")
    private val BULLET_LINE = Regex("^[-*+•](?: (.*))?$")
    private val NUMBER_LINE = Regex("^\\d{1,3}[.)](?: (.*))?$")
    private val HEADING_LINE = Regex("^(#{1,6})(?: (.*))?$")
    private val DIVIDER_LINE = Regex("^(-{3,}|\\*{3,}|_{3,})$")
    private val TABLE_RULE = Regex("^\\|?\\s*:?-{2,}:?\\s*(\\|\\s*:?-{2,}:?\\s*)*\\|?$")

    fun read(text: String): List<NotionBlock> {
        val lines = text.replace("\r\n", "\n").split('\n')
        val blocks = ArrayList<NotionBlock>()
        var at = 0
        while (at < lines.size) {
            val line = lines[at].trimEnd()
            val bare = line.trimStart()
            at++
            when {
                bare.isEmpty() -> Unit
                bare.startsWith("```") -> {
                    val end = (at until lines.size).firstOrNull { lines[it].trim() == "```" } ?: lines.size
                    blocks += NotionBlock(type = NotionBlockType.CODE, content = lines.subList(at, end).joinToString("\n"), codeLanguage = bare.drop(3).trim().ifBlank { null })
                    at = end + 1
                }
                bare.startsWith("<details>") -> {
                    val end = (at until lines.size).firstOrNull { lines[it].trim() == "</details>" } ?: lines.size
                    val inside = lines.subList(at, end).joinToString("\n")
                    val name = Regex("<summary>(.*?)</summary>").find(bare + inside)?.groupValues?.get(1).orEmpty()
                    val body = inside.replace(Regex("<summary>.*?</summary>"), "").trim()
                    blocks += NotionBlock(type = NotionBlockType.TOGGLE, content = name, subPageBlocks = read(body).takeIf { body.isNotEmpty() }.orEmpty(), isExpanded = false)
                    at = end + 1
                }
                bare.startsWith("|") && at < lines.size && TABLE_RULE.matches(lines[at].trim()) -> {
                    val rows = mutableListOf(cells(bare))
                    at++
                    while (at < lines.size && lines[at].trimStart().startsWith("|")) rows += cells(lines[at++].trim())
                    val width = rows.maxOf { it.size }
                    blocks += NotionBlock(type = NotionBlockType.TABLE, tableRows = rows.map { row -> List(width) { row.getOrElse(it) { "" } } })
                }
                else -> blocks += lineBlock(bare, level = line.indexOf(bare).coerceAtLeast(0).let { lead -> if (line.startsWith("\t")) line.takeWhile { it == '\t' }.length else (lead + 1) / 2 })
            }
        }
        return blocks
    }

    private fun lineBlock(line: String, level: Int): NotionBlock {
        HEADING_LINE.find(line)?.let { (marks, words) ->
            val type = when (marks.length) { 1 -> NotionBlockType.HEADING_1; 2 -> NotionBlockType.HEADING_2; else -> NotionBlockType.HEADING_3 }
            return NotionBlock(type = type, content = words.trim())
        }
        TODO_LINE.find(line)?.let { (mark, words) -> return NotionBlock(type = NotionBlockType.TODO, content = words, isChecked = mark != " ").indented(level) }
        BULLET_LINE.find(line)?.let { (words) -> return NotionBlock(type = NotionBlockType.BULLET_LIST_ITEM, content = words).indented(level) }
        NUMBER_LINE.find(line)?.let { (words) -> return NotionBlock(type = NotionBlockType.NUMBERED_LIST_ITEM, content = words).indented(level) }
        if (DIVIDER_LINE.matches(line)) return NotionBlock(type = NotionBlockType.DIVIDER)
        if (line.startsWith(">")) {
            val words = line.drop(1).trim()
            val sign = words.substringBefore(' ')
            return if (sign.length in 1..8 && ' ' in words && isEmoji(sign)) NotionBlock(type = NotionBlockType.CALLOUT, calloutEmoji = sign, content = words.substringAfter(' '))
            else NotionBlock(type = NotionBlockType.QUOTE, content = words)
        }
        PICTURE_LINE.find(line)?.let { (name, address) -> return pictureBlock(address, name) }
        LINK_LINE.find(line)?.let { (name, address) ->
            return if (address.startsWith(PAGE_ADDRESS)) NotionBlock(type = NotionBlockType.PAGE, content = name, subPageId = address.removePrefix(PAGE_ADDRESS)) else linkBlock(address, name)
        }
        loneAddress(line)?.let { return linkBlock(it) }
        return NotionBlock(type = NotionBlockType.PARAGRAPH, content = line)
    }

    private operator fun MatchResult.component1() = groupValues[1]
    private operator fun MatchResult.component2() = groupValues[2]

    private fun cells(line: String): List<String> =
        line.trim().removePrefix("|").removeSuffix("|").split(Regex("(?<!\\\\)\\|")).map { it.trim().replace("\\|", "|") }

    private fun isEmoji(text: String): Boolean = text.codePointAt(0).let { it >= 0x2190 && !Character.isLetterOrDigit(it) }

    fun write(blocks: List<NotionBlock>): String = buildString {
        blocks.forEachIndexed { index, block ->
            val text = line(blocks, index)
            if (index > 0) append(if (block.isList && blocks[index - 1].isList) "\n" else "\n\n")
            append(text)
        }
    }.trim('\n')

    private fun line(blocks: List<NotionBlock>, index: Int): String {
        val block = blocks[index]
        val lead = "  ".repeat(block.indent)
        val words = block.content
        return when (block.type.settled) {
            NotionBlockType.HEADING_1 -> "# $words"
            NotionBlockType.HEADING_2 -> "## $words"
            NotionBlockType.HEADING_3 -> "### $words"
            NotionBlockType.BULLET_LIST_ITEM -> "$lead- $words"
            NotionBlockType.NUMBERED_LIST_ITEM -> "$lead${blocks.numberAt(index)}. $words"
            NotionBlockType.TODO -> "$lead- [${if (block.isChecked) "x" else " "}] $words"
            NotionBlockType.QUOTE -> "> $words"
            NotionBlockType.CALLOUT -> "> ${block.calloutEmoji.ifBlank { CALLOUT_SIGN }} $words"
            NotionBlockType.CODE -> "```${block.codeLanguage.orEmpty()}\n$words\n```"
            NotionBlockType.DIVIDER -> "---"
            NotionBlockType.TABLE -> table(block.tableRows)
            NotionBlockType.TOGGLE -> "<details><summary>$words</summary>\n\n${write(block.subPageBlocks)}\n\n</details>"
            NotionBlockType.PAGE -> "[${words.ifBlank { "Untitled" }}]($PAGE_ADDRESS${block.subPageId.orEmpty()})"
            NotionBlockType.LINK_BOOKMARK -> {
                val address = block.mediaUrl.orEmpty()
                if (block.isPicture) "![$words]($address)" else if (address.isBlank()) words else if (words.isBlank()) address else "[$words]($address)"
            }
            else -> words
        }
    }

    private fun table(rows: List<List<String>>): String {
        if (rows.isEmpty()) return ""
        fun row(cells: List<String>) = cells.joinToString(" | ", "| ", " |") { it.replace("|", "\\|").replace('\n', ' ') }
        return (listOf(row(rows.first()), rows.first().joinToString(" | ", "| ", " |") { "---" }) + rows.drop(1).map(::row)).joinToString("\n")
    }

    /** The words alone, as they are read, searched and counted. */
    fun plain(blocks: List<NotionBlock>): String = blocks.map { block ->
        val words = if (block.type == NotionBlockType.CODE) block.content else InlineText.read(block.content).text
        when (block.type.settled) {
            NotionBlockType.TABLE -> block.tableRows.joinToString("\n") { it.joinToString(" ") }
            NotionBlockType.TOGGLE -> listOf(words, plain(block.subPageBlocks)).filter { it.isNotBlank() }.joinToString("\n")
            NotionBlockType.LINK_BOOKMARK -> words.ifBlank { if (block.isPicture) "" else block.mediaUrl.orEmpty() }
            else -> words
        }
    }.filter { it.isNotBlank() }.joinToString("\n")

    /** The page as a small web page, which the phone can print or keep as a PDF. */
    fun html(title: String, blocks: List<NotionBlock>): String = buildString {
        append("<!DOCTYPE html><html><head><meta charset=\"utf-8\"><title>${safe(title)}</title><style>")
        append("body{font:15px/1.55 sans-serif;color:#111;margin:0}h1{font-size:26px;line-height:1.25}h2{font-size:20px}h3{font-size:17px}")
        append("pre{background:#f3f3f5;padding:12px;border-radius:8px;white-space:pre-wrap}code{font-family:monospace}blockquote{border-left:3px solid #999;margin-left:0;padding-left:12px}")
        append("table{border-collapse:collapse}td,th{border:1px solid #ccc;padding:6px 10px;text-align:left}img{max-width:100%}p,li{margin:6px 0}.in{padding-left:20px}</style></head><body>")
        append("<h1>${safe(title)}</h1>")
        append(htmlOf(blocks))
        append("</body></html>")
    }

    private fun htmlOf(blocks: List<NotionBlock>): String = blocks.mapIndexed { index, block ->
        val words = inlineHtml(block.content)
        val lead = "<p style=\"margin-left:${block.indent * 20}px\">"
        when (block.type.settled) {
            NotionBlockType.HEADING_1 -> "<h1>$words</h1>"
            NotionBlockType.HEADING_2 -> "<h2>$words</h2>"
            NotionBlockType.HEADING_3 -> "<h3>$words</h3>"
            NotionBlockType.BULLET_LIST_ITEM -> "$lead• $words</p>"
            NotionBlockType.NUMBERED_LIST_ITEM -> "$lead${blocks.numberAt(index)}. $words</p>"
            NotionBlockType.TODO -> "$lead${if (block.isChecked) "☑" else "☐"} $words</p>"
            NotionBlockType.QUOTE -> "<blockquote>$words</blockquote>"
            NotionBlockType.CALLOUT -> "<blockquote>${block.calloutEmoji.ifBlank { CALLOUT_SIGN }} $words</blockquote>"
            NotionBlockType.CODE -> "<pre><code>${safe(block.content)}</code></pre>"
            NotionBlockType.DIVIDER -> "<hr>"
            NotionBlockType.TABLE -> block.tableRows.mapIndexed { row, cells ->
                val cell = if (row == 0) "th" else "td"
                cells.joinToString("", "<tr>", "</tr>") { "<$cell>${inlineHtml(it)}</$cell>" }
            }.joinToString("", "<table>", "</table>")
            NotionBlockType.TOGGLE -> "<p><b>$words</b></p><div class=\"in\">${htmlOf(block.subPageBlocks)}</div>"
            NotionBlockType.LINK_BOOKMARK -> {
                val address = safe(block.mediaUrl.orEmpty())
                if (block.isPicture) "<p><img src=\"${if (address.startsWith("/")) "file://$address" else address}\"></p>" + (if (words.isBlank()) "" else "<p>$words</p>")
                else "<p><a href=\"$address\">${words.ifBlank { address }}</a></p>"
            }
            else -> if (words.isBlank()) "" else "<p>$words</p>"
        }
    }.joinToString("\n")

    private fun inlineHtml(raw: String): String {
        val line = InlineText.read(raw)
        fun tags(span: InlineText.Span) = when (span.mark) {
            Mark.Bold -> "<b>" to "</b>"
            Mark.Italic -> "<i>" to "</i>"
            Mark.Strike -> "<s>" to "</s>"
            Mark.Code -> "<code>" to "</code>"
            Mark.Link -> "<a href=\"${safe(span.address)}\">" to "</a>"
        }
        return buildString {
            for (at in 0..line.text.length) {
                // What opened last closes first; the spans of a line lie inside one another.
                line.spans.filter { it.to == at && it.from < at }.sortedByDescending { it.from }.forEach { append(tags(it).second) }
                line.spans.filter { it.from == at && it.to > at }.sortedByDescending { it.to }.forEach { append(tags(it).first) }
                if (at < line.text.length) append(safe(line.text[at].toString()))
            }
        }
    }

    private fun safe(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    internal const val CALLOUT_SIGN = "💡"
}
