package com.mobilefork.hermesagent.ui.chat

import androidx.compose.ui.text.TextRange

/**
 * The text of a message box while it is dictated into and typed in at the same time. Speech comes in
 * stretches (what is said between two pauses); each is read again and again until its reading is final,
 * and takes the place of its earlier reading. Words the person has touched are theirs: a later reading
 * only adds what was said after them.
 */
internal class DictationDraft(text: String) {
    private class Stretch(val index: Int, var start: Int) {
        var end = start
        var reading = emptyList<String>()
        /** The part of the reading that belongs to the person now, and is not written again. */
        var settled = emptyList<String>()
        var final = false
    }

    var text = text
        private set
    private val stretches = mutableListOf<Stretch>()

    /** Where the words stand that may still be read differently. */
    val provisional: List<TextRange>
        get() = stretches.filter { !it.final && it.end > it.start }.map { TextRange(it.start, it.end) }

    /** What was last read of the stretch [index]. */
    fun reading(index: Int): List<String> = stretches.find { it.index == index }?.reading.orEmpty()

    fun hear(index: Int, words: List<String>, final: Boolean) {
        val stretch = stretches.find { it.index == index } ?: Stretch(index, text.length).also { stretches += it }
        if (stretch.final) return
        stretch.final = final
        if (words.isEmpty()) return
        stretch.reading = words
        val said = words.drop(wordsAlreadyIn(stretch.settled, words)).joinToString(" ")
        val before = text.getOrNull(stretch.start - 1)
        val after = text.getOrNull(stretch.end)
        val written = buildString {
            if (said.isEmpty()) return@buildString
            if (before != null && !before.isWhitespace()) append(' ')
            append(said)
            if (after != null && after.isLetterOrDigit()) append(' ')
        }
        val grown = written.length - (stretch.end - stretch.start)
        text = text.replaceRange(stretch.start, stretch.end, written)
        stretch.end = stretch.start + written.length
        stretches.filter { it.index > index }.forEach {
            it.start += grown
            it.end += grown
        }
    }

    /** The person changed the field from [from] to [to]; words may have been heard since [from] was drawn. */
    fun type(from: String, to: String) {
        val drawn = TextChange.between(from, to)
        val change = if (text.startsWith(from.take(drawn.end))) drawn else TextChange.between(text, to)
        if (change.start == change.end && change.inserted.isEmpty()) return
        text = text.replaceRange(change.start, change.end, change.inserted)
        for (stretch in stretches) {
            val empty = stretch.start == stretch.end
            when {
                change.end <= stretch.start -> {
                    stretch.start += change.grown
                    stretch.end += change.grown
                }
                change.start > stretch.end || (empty && change.start == stretch.end) -> Unit
                else -> {
                    stretch.settled = stretch.reading
                    stretch.start = maxOf(stretch.end, change.end) + change.grown
                    stretch.end = stretch.start
                }
            }
        }
    }

    /** The app itself put another text in the box: it stays, and what is said next follows it. */
    fun replaceWith(other: String) {
        text = other
        stretches.forEach {
            it.settled = it.reading
            it.start = other.length
            it.end = other.length
        }
    }
}

/** One change that turns a text into another: [start]..[end] of the old one became [inserted]. */
internal data class TextChange(val start: Int, val end: Int, val inserted: String) {
    val grown: Int get() = inserted.length - (end - start)

    /** Where a cursor at [offset] of a text [length] long stands after the change; at the end it stays at the end. */
    fun moved(offset: Int, length: Int): Int = when {
        offset >= length -> length + grown
        offset <= start -> offset
        offset >= end -> offset + grown
        else -> start + inserted.length
    }

    companion object {
        fun between(from: String, to: String): TextChange {
            val start = from.commonPrefixWith(to).length
            val tail = from.substring(start).commonSuffixWith(to.substring(start)).length
            return TextChange(start, from.length - tail, to.substring(start, to.length - tail))
        }
    }
}

/**
 * How many of the first words of [reading] say what [settled] said. A newer reading may hear earlier words
 * differently, so this is the closest match, not an equal one.
 */
private fun wordsAlreadyIn(settled: List<String>, reading: List<String>): Int {
    if (settled.isEmpty()) return 0
    val known = settled.map(::plain)
    val read = reading.map(::plain)
    // The edit distance between all of the settled words and each beginning of the reading.
    var row = IntArray(read.size + 1) { it }
    for (i in known.indices) {
        val next = IntArray(read.size + 1)
        next[0] = i + 1
        for (j in read.indices) {
            next[j + 1] = minOf(row[j + 1] + 1, next[j] + 1, row[j] + if (known[i] == read[j]) 0 else 1)
        }
        row = next
    }
    return row.indices.minWith(compareBy({ row[it] }, { kotlin.math.abs(it - known.size) }))
}

private fun plain(word: String): String = word.lowercase().filter { it.isLetterOrDigit() }
