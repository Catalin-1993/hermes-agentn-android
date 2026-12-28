package com.mobilefork.hermesagent.ui.library

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.example.data.model.LibraryItem
import com.example.data.model.NotionBlock
import com.example.data.model.NotionBlockType
import com.mobilefork.hermesagent.library.Mark
import com.mobilefork.hermesagent.library.PageMarkdown
import com.mobilefork.hermesagent.library.edited
import com.mobilefork.hermesagent.library.indent
import com.mobilefork.hermesagent.library.indented
import com.mobilefork.hermesagent.library.isList
import com.mobilefork.hermesagent.library.isPicture
import com.mobilefork.hermesagent.library.pageBlocks
import com.mobilefork.hermesagent.library.settled
import java.util.UUID

/** Where the person is to write next: a block, and the place in it. */
internal data class Place(val id: String, val cursor: Int)

/**
 * A page while it is written in: its lines, the place of the cursor, and the way back from every change.
 * It knows nothing of the screen, which only tells it what was typed and touched.
 */
@Stable
internal class PageEditor(page: LibraryItem, private val clock: () -> Long = System::currentTimeMillis) {
    var title by mutableStateOf(page.title)
        private set
    val blocks = mutableStateListOf<NotionBlock>()

    /** The block being written in; its marks show their signs. */
    var writing by mutableStateOf<String?>(null)
        private set

    /** Asked for by a change (Enter, a new block); the screen moves there and answers with [arrived]. */
    var wanted by mutableStateOf<Place?>(null)
        private set

    /** The cursor or the chosen words in the block being written in. */
    var selection by mutableStateOf(TextRange.Zero)
        private set

    /** The word the keyboard is still working on; without it, it would lose its suggestions at every letter. */
    private var composing by mutableStateOf<TextRange?>(null)

    /** Grows with every change the person makes, and never for what came from the library. */
    var edits by mutableIntStateOf(0)
        private set
    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set

    private class Moment(val title: String, val blocks: List<NotionBlock>, val place: Place?)

    private val back = ArrayDeque<Moment>()
    private val forward = ArrayDeque<Moment>()
    private var typingIn: String? = null
    private var typedAt = 0L

    /** The times this page was saved from here, by which it knows its own changes from those of others. */
    private val saves = hashSetOf(page.edited)
    private var savedEdits = 0

    init {
        blocks += linesOf(page)
    }

    val unsaved: Boolean get() = edits != savedEdits

    /** Says that the page is being saved as it is now, and answers with the time to save it under. */
    fun saving(): Long {
        savedEdits = edits
        val at = clock().coerceAtLeast((saves.maxOrNull() ?: 0L) + 1)
        saves += at
        return at
    }

    private fun linesOf(page: LibraryItem): List<NotionBlock> {
        val seen = HashSet<String>()
        return page.pageBlocks().map { block ->
            // A copied or damaged page may give two lines one name, and a list on screen needs one for each.
            val id = block.id.ifBlank { newId() }.let { if (seen.add(it)) it else newId().also(seen::add) }
            block.copy(id = id, type = block.type.settled)
        }.ifEmpty { listOf(line()) }
    }

    private fun newId() = UUID.randomUUID().toString()

    private fun line(type: NotionBlockType = NotionBlockType.PARAGRAPH, content: String = "", indent: Int = 0): NotionBlock =
        NotionBlock(id = newId(), type = type, content = content).let { if (it.isList) it.indented(indent) else it }

    fun indexOf(id: String?): Int = blocks.indexOfFirst { it.id == id }

    fun block(id: String?): NotionBlock? = blocks.firstOrNull { it.id == id }

    val isBlank: Boolean get() = title.isBlank() && blocks.all { it.hasWords && it.content.isBlank() }

    // -------------------------------------------------------------- the way back

    private fun now() = Moment(title, blocks.toList(), writing?.let { Place(it, selection.end) })

    /** Letters typed one after another in one line are taken back together. */
    private fun remember(typing: String? = null) {
        val time = clock()
        val goesOn = typing != null && typing == typingIn && time - typedAt < TYPING_PAUSE
        typingIn = typing
        typedAt = time
        if (!goesOn) {
            back.addLast(now())
            if (back.size > MAX_STEPS) back.removeFirst()
        }
        forward.clear()
        canUndo = true
        canRedo = false
        edits++
    }

    fun undo() = step(back, forward)

    fun redo() = step(forward, back)

    private fun step(from: ArrayDeque<Moment>, to: ArrayDeque<Moment>) {
        val moment = from.removeLastOrNull() ?: return
        to.addLast(now())
        typingIn = null
        title = moment.title
        blocks.clear()
        blocks += moment.blocks
        moment.place?.takeIf { block(it.id) != null }?.let { go(it.id, it.cursor) }
        canUndo = back.isNotEmpty()
        canRedo = forward.isNotEmpty()
        edits++
    }

    /** The page was changed elsewhere, by the agent for one; what stood here can still be brought back. */
    fun follow(page: LibraryItem) {
        if (!saves.add(page.edited)) return
        val lines = linesOf(page)
        if (page.title == title && lines.map { it.copy(id = "") } == blocks.map { it.copy(id = "") }) return
        back.addLast(now())
        forward.clear()
        typingIn = null
        title = page.title
        blocks.clear()
        blocks += lines
        if (block(writing) == null) writing = null
        composing = null
        savedEdits = edits
        canUndo = true
        canRedo = false
    }

    // ----------------------------------------------------------------- the cursor

    fun go(id: String, cursor: Int = Int.MAX_VALUE) {
        val length = block(id)?.content?.length ?: return
        wanted = Place(id, cursor.coerceIn(0, length))
    }

    fun arrived(id: String) {
        val place = wanted
        if (place?.id == id) {
            selection = TextRange(place.cursor)
            composing = null
            wanted = null
        } else if (writing != id) {
            // A touch says right after this where in the line it was.
            selection = TextRange(block(id)?.content?.length ?: 0)
            composing = null
        }
        writing = id
    }

    fun left(id: String) {
        if (writing == id) writing = null
    }

    fun valueOf(block: NotionBlock): TextFieldValue {
        val length = block.content.length
        val at = if (writing == block.id) selection else TextRange(wanted?.takeIf { it.id == block.id }?.cursor ?: length)
        val working = composing?.takeIf { writing == block.id && wanted == null && it.max <= length }
        return TextFieldValue(block.content, TextRange(at.start.coerceIn(0, length), at.end.coerceIn(0, length)), working)
    }

    // --------------------------------------------------------------------- typing

    fun name(text: String) {
        if (text == title) return
        remember("title")
        title = text.replace('\n', ' ')
    }

    /** Enter in the title goes on in the page. */
    fun leaveTitle() {
        val first = blocks.firstOrNull()
        if (first != null && first.hasWords && first.content.isBlank()) go(first.id)
        else line().let { blocks.add(0, it); go(it.id) }
    }

    fun type(id: String, value: TextFieldValue) {
        val at = indexOf(id)
        if (at < 0) return
        val old = blocks[at]
        if (value.text == old.content) {
            // A line that is being left says its last word too; the cursor is already in another one.
            if (writing == id) {
                selection = value.selection
                composing = value.composition
            }
            return
        }
        if ('\n' in value.text && old.type != NotionBlockType.CODE) return broken(at, old, value)
        remember(id)
        shortcut(old, value.text)?.let { (made, rest) ->
            // The signs that made it are gone; the cursor stands where they stood.
            blocks[at] = made.copy(id = id, content = rest)
            selection = TextRange((value.selection.end - (value.text.length - rest.length)).coerceAtLeast(0))
            composing = null
            typingIn = null
            if (made.type == NotionBlockType.DIVIDER) line().let { blocks.add(at + 1, it); go(it.id, 0) }
            return
        }
        blocks[at] = old.copy(content = value.text)
        selection = value.selection
        composing = value.composition
    }

    /** Signs typed at the start of a line turn it into what they stand for. */
    private fun shortcut(old: NotionBlock, text: String): Pair<NotionBlock, String>? {
        if (old.type != NotionBlockType.PARAGRAPH) {
            // A line of a list may still become a thing to do.
            if (old.type == NotionBlockType.BULLET_LIST_ITEM && !old.content.startsWith("[")) return null
            if (old.type != NotionBlockType.BULLET_LIST_ITEM) return null
        }
        return SHORTCUTS.firstNotNullOfOrNull { (sign, type) ->
            if (!text.startsWith(sign) || old.content.startsWith(sign)) return@firstNotNullOfOrNull null
            if (old.type == NotionBlockType.BULLET_LIST_ITEM && type != NotionBlockType.TODO) return@firstNotNullOfOrNull null
            old.copy(type = type, isChecked = sign == "[x] ") to text.removePrefix(sign)
        } ?: if (old.type == NotionBlockType.PARAGRAPH && text == "---") old.copy(type = NotionBlockType.DIVIDER) to "" else null
    }

    /** Enter, or a text of several lines put in at once. */
    private fun broken(at: Int, old: NotionBlock, value: TextFieldValue) {
        remember()
        val text = value.text
        val after = text.substring(value.selection.end.coerceIn(0, text.length))
        val onlyEnter = text.length == old.content.length + 1 && text.count { it == '\n' } == 1
        if (onlyEnter) return enter(at, old, text.substringBefore('\n'), text.substringAfter('\n'))
        val before = text.substringBefore('\n')
        val made = if (old.content.isBlank()) PageMarkdown.read(text) else listOf(old.copy(content = before)) + PageMarkdown.read(text.substringAfter('\n'))
        if (made.isEmpty()) return
        blocks.removeAt(at)
        blocks.addAll(at, made.mapIndexed { index, block -> if (index == 0) block.copy(id = old.id) else block.copy(id = newId()) })
        val last = blocks[at + made.size - 1]
        go(last.id, (last.content.length - after.length).coerceAtLeast(0))
    }

    private fun enter(at: Int, old: NotionBlock, before: String, after: String) {
        if (old.isList && before.isBlank() && after.isBlank()) {
            // An empty line ends the list, one step at a time.
            blocks[at] = if (old.indent > 0) old.indented(old.indent - 1) else old.copy(type = NotionBlockType.PARAGRAPH, isChecked = false, coverGradientIndex = 0)
            return go(old.id, 0)
        }
        val next = if (old.isList) line(old.type, after, old.indent) else line(content = after)
        if (before.isEmpty() && after.isNotEmpty()) {
            // Enter in front of a line makes room above it and leaves the line what it is.
            blocks.add(at, if (old.isList) line(old.type, indent = old.indent) else line())
            return go(old.id, 0)
        }
        blocks[at] = old.copy(content = before)
        blocks.add(at + 1, next)
        go(next.id, 0)
    }

    /** Backspace in front of the first letter: the line first becomes plain, then joins the one above it. */
    fun backspace(id: String) {
        val at = indexOf(id)
        if (at < 0) return
        val block = blocks[at]
        val above = blocks.getOrNull(at - 1)
        when {
            block.indent > 0 -> { remember(); blocks[at] = block.indented(block.indent - 1) }
            block.type != NotionBlockType.PARAGRAPH -> { remember(); blocks[at] = block.copy(type = NotionBlockType.PARAGRAPH, isChecked = false, coverGradientIndex = 0) }
            above == null -> return
            above.type == NotionBlockType.DIVIDER -> { remember(); blocks.removeAt(at - 1) }
            above.hasWords -> {
                remember()
                blocks[at - 1] = above.copy(content = above.content + block.content)
                blocks.removeAt(at)
                go(above.id, above.content.length)
            }
            block.content.isBlank() && blocks.size > 1 -> { remember(); blocks.removeAt(at) }
        }
    }

    /** Puts the signs of [mark] around the chosen words, or takes them away. */
    fun mark(mark: Mark) {
        val at = indexOf(writing)
        val block = blocks.getOrNull(at)?.takeIf { it.hasWords && it.type != NotionBlockType.CODE } ?: return
        val sign = mark.sign
        val text = block.content
        val from = selection.min.coerceIn(0, text.length)
        val to = selection.max.coerceIn(0, text.length)
        remember()
        composing = null
        val inside = text.substring(from, to)
        // Bold and italic share a letter: one star is italic, two are bold, three are both.
        val stars = minOf(text.substring(0, from).takeLastWhile { it == '*' }.length, text.substring(to).takeWhile { it == '*' }.length)
        val around = when (mark) {
            Mark.Bold -> stars >= 2
            Mark.Italic -> stars % 2 == 1
            else -> from >= sign.length && text.startsWith(sign, to) && text.startsWith(sign, from - sign.length)
        }
        if (around) {
            blocks[at] = block.copy(content = text.removeRange(to, to + sign.length).removeRange(from - sign.length, from))
            selection = TextRange(from - sign.length, to - sign.length)
        } else {
            blocks[at] = block.copy(content = text.substring(0, from) + sign + inside + sign + text.substring(to))
            selection = TextRange(from + sign.length, to + sign.length)
        }
    }

    // --------------------------------------------------------------------- blocks

    /** Changes one block without words, such as a table or a tick. */
    fun change(id: String, typing: Boolean = false, how: (NotionBlock) -> NotionBlock) {
        val at = indexOf(id)
        if (at < 0) return
        val made = how(blocks[at])
        if (made == blocks[at]) return
        remember(if (typing) id else null)
        blocks[at] = made
    }

    fun turnInto(id: String, type: NotionBlockType) {
        val at = indexOf(id)
        val old = blocks.getOrNull(at) ?: return
        if (old.type == type) return
        remember()
        val words = when (old.type) {
            NotionBlockType.TABLE -> old.tableRows.joinToString("\n") { it.joinToString(" ") }
            else -> old.content
        }
        blocks[at] = NotionBlock(id = old.id, type = type, content = words, calloutEmoji = if (type == NotionBlockType.CALLOUT) PageMarkdown.CALLOUT_SIGN else "", isExpanded = type == NotionBlockType.TOGGLE)
            .let { if (it.isList) it.indented(old.indent) else it }
        if (blocks[at].hasWords) go(id, selection.end)
    }

    /** Adds [block] after the line written in, or in its place when that line is empty. */
    fun add(block: NotionBlock, after: String? = writing) {
        remember()
        val made = if (block.id.isBlank() || block(block.id) != null) block.copy(id = newId()) else block
        val at = indexOf(after)
        val here = blocks.getOrNull(at)
        val place = when {
            here == null -> blocks.size.also { size -> if (size == 1 && blocks[0].type == NotionBlockType.PARAGRAPH && blocks[0].content.isBlank()) blocks.clear() }.coerceAtMost(blocks.size)
            here.type == NotionBlockType.PARAGRAPH && here.content.isBlank() -> { blocks.removeAt(at); at }
            else -> at + 1
        }
        blocks.add(place, made)
        if (made.hasWords) go(made.id)
        else if (place == blocks.lastIndex) line().let { blocks.add(it); go(it.id) }
        else blocks[place + 1].let { if (it.hasWords) go(it.id, 0) }
    }

    /** Fills an empty page with the parts of a kind of page. */
    fun fill(markdown: String) {
        remember()
        blocks.clear()
        blocks += PageMarkdown.read(markdown).map { it.copy(id = newId()) }
    }

    /** A new empty line at the end, for a touch below the page's last line. */
    fun writeAtEnd() {
        val last = blocks.lastOrNull()
        if (last != null && last.type == NotionBlockType.PARAGRAPH && last.content.isBlank()) return go(last.id)
        remember()
        line().let { blocks.add(it); go(it.id) }
    }

    fun indent(id: String, by: Int) = change(id) { if (it.isList) it.indented(it.indent + by) else it }

    fun move(id: String, by: Int) {
        val at = indexOf(id)
        if (at >= 0) moveTo(at, at + by)
    }

    /** [first] opens a drag; the steps after it belong to the same change. */
    fun moveTo(from: Int, to: Int, first: Boolean = true) {
        if (from !in blocks.indices || to !in blocks.indices || from == to) return
        if (first) remember() else edits++
        blocks.add(to, blocks.removeAt(from))
    }

    fun duplicate(id: String) {
        val at = indexOf(id)
        if (at < 0) return
        remember()
        blocks.add(at + 1, blocks[at].copy(id = newId()))
    }

    fun remove(id: String) {
        val at = indexOf(id)
        if (at < 0) return
        remember()
        blocks.removeAt(at)
        if (blocks.isEmpty()) blocks += line()
        if (writing == id) writing = null
        blocks.getOrNull((at - 1).coerceAtLeast(0))?.takeIf { it.hasWords }?.let { go(it.id) }
    }

    companion object {
        private const val TYPING_PAUSE = 1_200L
        private const val MAX_STEPS = 120
        private val SHORTCUTS = listOf(
            "# " to NotionBlockType.HEADING_1, "## " to NotionBlockType.HEADING_2, "### " to NotionBlockType.HEADING_3,
            "[] " to NotionBlockType.TODO, "[ ] " to NotionBlockType.TODO, "[x] " to NotionBlockType.TODO, "- [ ] " to NotionBlockType.TODO,
            "- " to NotionBlockType.BULLET_LIST_ITEM, "* " to NotionBlockType.BULLET_LIST_ITEM, "1. " to NotionBlockType.NUMBERED_LIST_ITEM,
            "> " to NotionBlockType.QUOTE, "``` " to NotionBlockType.CODE,
        )
    }
}

/** Blocks a person writes in, as against tables, pictures, lines and links to pages. */
internal val NotionBlock.hasWords: Boolean
    get() = when (type) {
        NotionBlockType.TABLE, NotionBlockType.DIVIDER, NotionBlockType.PAGE, NotionBlockType.LINK_BOOKMARK -> false
        else -> !isPicture
    }
