package com.mobilefork.hermesagent.library

/** How a part of a line is written: `**bold**`, `*italic*`, `~~struck~~`, `` `code` ``, `[a link](address)`. */
enum class Mark(val sign: String) { Bold("**"), Italic("*"), Strike("~~"), Code("`"), Link("") }

/**
 * A line of a page read for its marks. [text] is what a reader sees; [spans] say where in it a mark holds.
 * [rawSpans] and [signs] say the same of the line as it is typed, where the signs themselves stay visible.
 */
class InlineText(val text: String, val spans: List<Span>, val rawSpans: List<Span>, val signs: List<IntRange>, private val rawAt: IntArray) {
    data class Span(val from: Int, val to: Int, val mark: Mark, val address: String = "")

    /** Where in the typed line the letter at [offset] of [text] stands. */
    fun rawOffset(offset: Int): Int = rawAt[offset.coerceIn(0, rawAt.lastIndex)]

    /** Where in [text] the letter at [offset] of the typed line stands; a sign has the place of the letter after it. */
    fun shownOffset(offset: Int): Int = rawAt.binarySearch(offset).let { if (it >= 0) it else -it - 1 }.coerceAtMost(text.length)

    companion object {
        fun read(raw: String): InlineText = Reader(raw).read()
    }

    private class Reader(private val raw: String) {
        private val out = StringBuilder()
        private val places = ArrayList<Int>()
        private val spans = ArrayList<Span>()
        private val rawSpans = ArrayList<Span>()
        private val signs = ArrayList<IntRange>()

        fun read(): InlineText {
            part(0, raw.length)
            places += raw.length
            return InlineText(out.toString(), spans.sortedBy { it.from }, rawSpans.sortedBy { it.from }, signs, places.toIntArray())
        }

        private fun put(at: Int) {
            out.append(raw[at])
            places += at
        }

        private fun part(from: Int, to: Int) {
            var at = from
            while (at < to) {
                at = code(at, to) ?: link(at, to) ?: pair(at, to, "**", Mark.Bold) ?: pair(at, to, "~~", Mark.Strike)
                    ?: pair(at, to, "*", Mark.Italic) ?: pair(at, to, "_", Mark.Italic) ?: address(at, to) ?: run { put(at); at + 1 }
            }
        }

        private fun marked(at: Int, sign: Int, inner: IntRange, end: Int, mark: Mark, address: String = "", body: () -> Unit): Int {
            val start = out.length
            body()
            spans += Span(start, out.length, mark, address)
            rawSpans += Span(inner.first, inner.last + 1, mark, address)
            if (sign > 0) {
                signs += at until at + sign
                signs += inner.last + 1 until end
            }
            return end
        }

        private fun code(at: Int, to: Int): Int? {
            if (raw[at] != '`') return null
            val close = raw.indexOf('`', at + 1).takeIf { it in at + 2 until to } ?: return null
            return marked(at, 1, at + 1 until close, close + 1, Mark.Code) { for (i in at + 1 until close) put(i) }
        }

        private fun link(at: Int, to: Int): Int? {
            if (raw[at] != '[') return null
            val middle = raw.indexOf("](", at + 1).takeIf { it in at + 2 until to } ?: return null
            val close = raw.indexOf(')', middle + 2).takeIf { it in middle + 3 until to } ?: return null
            val address = raw.substring(middle + 2, close)
            if (address.any { it.isWhitespace() } || raw.substring(at + 1, middle).contains('[')) return null
            return marked(at, 1, at + 1 until middle, close + 1, Mark.Link, address) { part(at + 1, middle) }
        }

        private fun pair(at: Int, to: Int, sign: String, mark: Mark): Int? {
            if (!raw.startsWith(sign, at)) return null
            val from = at + sign.length
            // A sign with a space after it, or in the middle of a word_like_this, is only a letter.
            if (from >= to || raw[from].isWhitespace() || raw.startsWith(sign, from)) return null
            if (sign == "_" && at > 0 && raw[at - 1].isLetterOrDigit()) return null
            var close = raw.indexOf(sign, from)
            while (close in from until to) {
                val after = close + sign.length
                val whole = !raw[close - 1].isWhitespace() && close > from &&
                    (sign != "_" || after >= raw.length || !raw[after].isLetterOrDigit()) &&
                    (sign != "*" || (after >= raw.length || raw[after] != '*') && raw[close - 1] != '*')
                if (whole && after <= to) return marked(at, sign.length, from until close, after, mark) { part(from, close) }
                close = raw.indexOf(sign, close + sign.length)
            }
            return null
        }

        private fun address(at: Int, to: Int): Int? {
            if (raw[at] != 'h' || at > 0 && raw[at - 1].isLetterOrDigit()) return null
            val found = ADDRESS.find(raw.substring(at, to))?.takeIf { it.range.first == 0 }?.value?.trimEnd('.', ',', ')', ';', ':', '!', '?') ?: return null
            return marked(at, 0, at until at + found.length, at + found.length, Mark.Link, found) { for (i in at until at + found.length) put(i) }
        }
    }
}

private val ADDRESS = Regex("https?://[^\\s<>\"]{3,}")

/** An address alone on its line, which a page shows as a thing to open and not as words. */
internal fun loneAddress(line: String): String? = line.trim().takeIf { ADDRESS.matches(it) }
