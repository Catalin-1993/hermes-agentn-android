package com.mobilefork.hermesagent.library

import com.example.data.model.LibraryItem
import com.example.data.model.NotionBlock
import com.example.data.model.NotionBlockType
import java.io.File
import java.util.UUID

/** The parts of the library. An item's [LibraryItem.category] keeps the words the app has always saved. */
enum class Shelf(val category: String) { Notes("Notițe"), Documents("Documente"), Images("Imagini"), Videos("Videoclipuri") }

val LibraryItem.shelf: Shelf
    get() {
        val kind = category.lowercase()
        return when {
            category == Shelf.Notes.category -> Shelf.Notes
            kind.startsWith("imag") || kind == "foto" || mimeType.startsWith("image/") -> Shelf.Images
            kind.startsWith("video") || mimeType.startsWith("video/") -> Shelf.Videos
            // What has neither a file nor an address is something written, whatever it was called.
            filePath.isBlank() && mediaUrl.isNullOrBlank() -> Shelf.Notes
            else -> Shelf.Documents
        }
    }

val LibraryItem.isNote: Boolean get() = shelf == Shelf.Notes

val LibraryItem.starred: Boolean get() = isFavorite || section.equals(FAVORITES, ignoreCase = true)

fun LibraryItem.starred(on: Boolean): LibraryItem = copy(isFavorite = on, section = if (on) FAVORITES else PRIVATE)

/** When it was last written in, or made if nobody has since. */
val LibraryItem.edited: Long get() = lastModified.takeIf { it > 0 } ?: dateAdded

/** A picture's address on top of the page: one of the phone or of the web. */
val LibraryItem.coverPicture: String? get() = customCoverUri?.takeIf { it.isNotBlank() } ?: mediaUrl?.takeIf { isNote && it.isNotBlank() }

fun LibraryItem.file(): File? = filePath.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.isFile }

private const val FAVORITES = "Favorite"
private const val PRIVATE = "Privat"

fun newItemId(): String = "l-" + UUID.randomUUID().toString().take(8)

fun newPage(title: String, markdown: String = "", parentId: String? = null, now: Long = System.currentTimeMillis()): LibraryItem =
    LibraryItem(id = newItemId(), title = title, category = Shelf.Notes.category, dateAdded = now, lastModified = now, isRecent = true, section = PRIVATE, iconEmoji = "", parentId = parentId)
        .withText(markdown)

/** The page with this content, written as Markdown; the text stays exactly as it was given. */
fun LibraryItem.withText(markdown: String): LibraryItem {
    val parsed = PageMarkdown.read(markdown)
    return copy(fullContent = markdown, blocks = parsed, snippet = snippetOf(parsed))
}

fun LibraryItem.withBlocks(blocks: List<NotionBlock>): LibraryItem =
    copy(blocks = blocks, fullContent = PageMarkdown.write(blocks), snippet = snippetOf(blocks))

/** Pages saved before blocks were kept have only their text. */
fun LibraryItem.pageBlocks(): List<NotionBlock> = blocks.ifEmpty { PageMarkdown.read(fullContent) }

private fun snippetOf(blocks: List<NotionBlock>): String = PageMarkdown.plain(blocks).replace(Regex("\\s+"), " ").trim().take(160)

fun List<LibraryItem>.childrenOf(id: String): List<LibraryItem> = filter { it.parentId == id }

/** Every page inside [id], however deep. */
fun List<LibraryItem>.insideOf(id: String): Set<String> {
    val found = linkedSetOf<String>()
    var next = setOf(id)
    while (next.isNotEmpty()) {
        next = filter { it.parentId in next && it.id != id && it.id !in found }.map { it.id }.toSet()
        found += next
    }
    return found
}

/** The way down to [id], from the page that lies in no other. */
fun List<LibraryItem>.pathTo(id: String): List<LibraryItem> {
    val byId = associateBy { it.id }
    val path = ArrayDeque<LibraryItem>()
    var at = byId[id]
    while (at != null && path.none { it.id == at?.id }) {
        path.addFirst(at)
        at = at.parentId?.let(byId::get)
    }
    return path
}

/** A copy of the page and of the pages inside it, which point at each other as the first ones do. */
fun List<LibraryItem>.duplicate(id: String, title: (String) -> String, now: Long = System.currentTimeMillis()): List<LibraryItem> {
    val page = firstOrNull { it.id == id } ?: return emptyList()
    val all = listOf(page) + insideOf(id).mapNotNull { inner -> firstOrNull { it.id == inner } }
    val ids = all.associate { it.id to newItemId() }
    return all.map { item ->
        val copy = item.copy(
            id = ids.getValue(item.id),
            title = if (item.id == id) title(item.title) else item.title,
            parentId = item.parentId?.let { ids[it] ?: it },
            dateAdded = now,
            lastModified = now,
            // The copy gets its own text file; the first one's stays with it.
            filePath = if (item.isNote) "" else item.filePath,
        )
        if (item.isNote) copy.withBlocks(item.pageBlocks().map { block -> block.copy(id = UUID.randomUUID().toString(), subPageId = block.subPageId?.let { ids[it] ?: it }) }) else copy
    }
}

/** The library's tags with how often each is used, the most used first. */
fun List<LibraryItem>.tagCounts(): List<Pair<String, Int>> =
    flatMap { it.tags.distinct() }.groupingBy { it.lowercase() }.eachCount().entries
        .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
        .map { (key, count) -> first { item -> item.tags.any { it.lowercase() == key } }.tags.first { it.lowercase() == key } to count }

/** A place where the words searched for stand, with some of the text around it. */
data class LibraryFind(val item: LibraryItem, val around: String)

/**
 * Pages and files that hold every word of [query]. Those named so come first; an accent left out still finds
 * its word, as people type on a phone.
 */
fun searchLibrary(items: List<LibraryItem>, query: String): List<LibraryFind> {
    val words = plainLetters(query).split(' ').filter { it.isNotBlank() }
    if (words.isEmpty()) return emptyList()
    return items.mapNotNull { item ->
        val title = plainLetters(item.title)
        val tags = plainLetters(item.tags.joinToString(" "))
        val text = if (item.isNote) PageMarkdown.plain(item.pageBlocks()) else item.fullContent
        val plain = plainLetters(text)
        if (!words.all { it in title || it in tags || it in plain }) return@mapNotNull null
        val rank = when {
            title.startsWith(words.first()) -> 0
            words.all { it in title } -> 1
            words.any { it in title } || words.all { it in tags } -> 2
            else -> 3
        }
        Triple(rank, item, aroundOf(text, plain, words))
    }.sortedWith(compareBy<Triple<Int, LibraryItem, String>> { it.first }.thenByDescending { it.second.edited }).map { LibraryFind(it.second, it.third) }
}

private fun aroundOf(text: String, plain: String, words: List<String>): String {
    val at = words.map { plain.indexOf(it) }.filter { it >= 0 }.minOrNull() ?: return text.replace('\n', ' ').trim().take(120)
    val from = if (at <= 30) 0 else text.lastIndexOf(' ', at - 24).coerceAtLeast(0)
    val part = text.substring(from, (from + 140).coerceAtMost(text.length)).replace(Regex("\\s+"), " ").trim()
    return if (from > 0) "…$part" else part
}

/** Small letters without accents, one for each letter of [text], so a place in one is the same place in the other. */
internal fun plainLetters(text: String): String = buildString(text.length) {
    text.forEach { letter ->
        val base = if (letter.code < 128) letter else java.text.Normalizer.normalize(letter.toString(), java.text.Normalizer.Form.NFD).first()
        append(base.lowercaseChar())
    }
}

/** How far to the right a line of a list stands. The saved block has no place of its own for it, so it lies in one lists never used. */
val NotionBlock.indent: Int get() = if (isList) coverGradientIndex.coerceIn(0, MAX_INDENT) else 0

fun NotionBlock.indented(level: Int): NotionBlock = copy(coverGradientIndex = level.coerceIn(0, MAX_INDENT))

const val MAX_INDENT = 4

val NotionBlock.isList: Boolean get() = type == NotionBlockType.BULLET_LIST_ITEM || type == NotionBlockType.NUMBERED_LIST_ITEM || type == NotionBlockType.TODO

/** A picture, file or address standing in the page. */
val NotionBlock.isPicture: Boolean get() = type == NotionBlockType.LINK_BOOKMARK && language == PICTURE

internal const val PICTURE = "image"

fun pictureBlock(address: String, caption: String = ""): NotionBlock =
    NotionBlock(type = NotionBlockType.LINK_BOOKMARK, content = caption, mediaUrl = address, language = PICTURE)

fun linkBlock(address: String, name: String = ""): NotionBlock = NotionBlock(type = NotionBlockType.LINK_BOOKMARK, content = name, mediaUrl = address)

fun pageBlock(page: LibraryItem): NotionBlock = NotionBlock(type = NotionBlockType.PAGE, content = page.title, subPageId = page.id)

/** The same kind of block has had more than one name; from here on there is one for each. */
val NotionBlockType.settled: NotionBlockType
    get() = when (this) {
        NotionBlockType.BULLET_LIST -> NotionBlockType.BULLET_LIST_ITEM
        NotionBlockType.NUMBERED_LIST -> NotionBlockType.NUMBERED_LIST_ITEM
        NotionBlockType.CHECKLIST, NotionBlockType.TO_DO -> NotionBlockType.TODO
        else -> this
    }

/** The number in front of a line of a numbered list: it counts from the last line that was not part of it. */
fun List<NotionBlock>.numberAt(index: Int): Int {
    val level = this[index].indent
    var number = 1
    for (at in index - 1 downTo 0) {
        val before = this[at]
        if (!before.isList || before.indent < level) break
        if (before.indent > level) continue
        if (before.type != NotionBlockType.NUMBERED_LIST_ITEM) break
        number++
    }
    return number
}
