package com.mobilefork.hermesagent.ui.brain

import android.content.Context
import com.example.data.model.LibraryItem
import com.mobilefork.hermesagent.library.DocumentText
import com.mobilefork.hermesagent.library.LibraryStore
import com.mobilefork.hermesagent.library.PageMarkdown
import com.mobilefork.hermesagent.library.Shelf
import com.mobilefork.hermesagent.library.childrenOf
import com.mobilefork.hermesagent.library.edited
import com.mobilefork.hermesagent.library.insideOf
import com.mobilefork.hermesagent.library.isNote
import com.mobilefork.hermesagent.library.newPage
import com.mobilefork.hermesagent.library.pageBlocks
import com.mobilefork.hermesagent.library.searchLibrary
import com.mobilefork.hermesagent.library.shelf
import com.mobilefork.hermesagent.library.starred
import com.mobilefork.hermesagent.library.withText
import java.text.SimpleDateFormat
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/** The person's pages and files, as the agent reads and changes them. */
internal class LibraryAgentTool(private val context: Context) {

    fun run(args: JSONObject): JSONObject = toolAnswer {
        when (val action = args.text("action").lowercase()) {
            "list", "search" -> list(args)
            "read" -> read(args)
            "create" -> create(args)
            "update" -> update(args)
            "append" -> append(args)
            "move" -> move(args)
            "delete" -> delete(args)
            "trash" -> trash()
            "restore" -> restore(args)
            else -> toolError("Unknown action '$action'. Use list, read, create, update, append, move, delete, trash or restore.")
        }
    }

    private fun list(args: JSONObject): JSONObject {
        val all = BrainDataStore.library(context)
        val section = args.text("section")
        val tag = args.text("tag").removePrefix("#")
        val kind = args.text("kind").lowercase()
        val shelf = if (kind.isEmpty()) null else KINDS[kind] ?: toolError("Unknown kind '$kind'. Use ${KINDS.keys.joinToString(", ")}.")
        val limit = args.optInt("limit", DEFAULT_LIMIT).coerceIn(1, MAX_LIMIT)
        val asked = all.filter { item ->
            (section.isEmpty() || item.section.equals(section, ignoreCase = true)) &&
                (tag.isEmpty() || item.tags.any { it.equals(tag, ignoreCase = true) }) &&
                (shelf == null || item.shelf == shelf) &&
                (!args.has("parent_id") || item.parentId.orEmpty() == parentOf(args, all).orEmpty())
        }
        val query = args.text("query")
        val found = if (query.isEmpty()) asked.map { summaryOf(it) } else searchLibrary(asked, query).map { summaryOf(it.item).put("snippet", it.around.take(SNIPPET_CHARS)) }
        return JSONObject().put("count", found.size).put("items", JSONArray(found.take(limit)))
    }

    private fun read(args: JSONObject): JSONObject {
        val all = BrainDataStore.library(context)
        val item = find(all, args)
        val most = args.optInt("max_chars", DEFAULT_READ_CHARS).coerceIn(1, MAX_READ_CHARS)
        val content = wordsOf(item)
        val answer = summaryOf(item).put("content", content.take(most)).put("truncated", content.length > most)
        if (content.isBlank() && !item.isNote) answer.put("note", "This file holds no words that can be read here. Say so; do not guess what is in it.")
        val inside = all.childrenOf(item.id)
        if (inside.isNotEmpty()) answer.put("pages_inside", JSONArray(inside.map { JSONObject().put("id", it.id).put("title", it.title) }))
        val events = BrainDataStore.calendar(context).filter { it.pageId == item.id }
        if (events.isNotEmpty()) answer.put("events", JSONArray(events.map { JSONObject().put("id", it.id).put("title", it.title).put("date", it.firstDay.toString()).put("time", it.clock()) }))
        return answer
    }

    private fun create(args: JSONObject): JSONObject {
        val title = args.text("title").ifEmpty { toolError("A title is required to create a page.") }
        val page = newPage(title, args.optString("content"), parentOf(args, BrainDataStore.library(context)))
        val saved = BrainDataStore.addNote(context, page.copy(tags = tagsOf(args)).starred(args.optBoolean("favorite", false)))
        return summaryOf(saved).put("created", true)
    }

    private fun update(args: JSONObject): JSONObject = changed(args) { list, item ->
        var next = item
        if (args.has("title") && args.text("id").isNotEmpty()) next = next.copy(title = args.text("title").ifEmpty { toolError("The title cannot be empty.") })
        if (args.has("content")) {
            onlyPages(item)
            next = next.withText(args.optString("content"))
        }
        if (args.has("tags")) next = next.copy(tags = tagsOf(args))
        if (args.has("favorite")) next = next.starred(args.optBoolean("favorite"))
        if (args.has("parent_id")) next = moved(list, next, args)
        next
    }

    /** Adds at the end and leaves the rest as it is, so nothing has to be written again to add a line. */
    private fun append(args: JSONObject): JSONObject = changed(args) { _, item ->
        onlyPages(item)
        val more = args.optString("content").trimEnd().ifBlank { toolError("Say what to add, as content.") }
        val before = wordsOf(item).trimEnd()
        // A line added to a list goes on with it.
        val together = LIST_LINE.containsMatchIn(before.substringAfterLast('\n')) && LIST_LINE.containsMatchIn(more.trimStart('\n').substringBefore('\n'))
        item.withText(if (before.isEmpty()) more else before + (if (together) "\n" else "\n\n") + more.trimStart('\n'))
    }

    private fun move(args: JSONObject): JSONObject {
        if (!args.has("parent_id")) toolError("Say where to, as parent_id: the page to move into, or empty for no page.")
        return changed(args) { list, item -> onlyPages(item); moved(list, item, args) }
    }

    /** What the agent changes can be taken back: the page as it was is among its earlier versions. */
    private fun changed(args: JSONObject, how: (List<LibraryItem>, LibraryItem) -> LibraryItem): JSONObject {
        val next = BrainDataStore.withLibrary(context, important = true) { list ->
            val item = find(list, args)
            how(list, item).copy(lastModified = System.currentTimeMillis()).also { list[list.indexOf(item)] = it }
        }
        return summaryOf(next).put("updated", true)
    }

    private fun moved(list: List<LibraryItem>, item: LibraryItem, args: JSONObject): LibraryItem {
        val parent = parentOf(args, list)
        if (parent == item.id || (parent != null && parent in list.insideOf(item.id))) toolError("A page cannot go into itself or into a page inside it.")
        return item.copy(parentId = parent)
    }

    private fun delete(args: JSONObject): JSONObject {
        val gone = BrainDataStore.withLibrary(context) { list ->
            val item = find(list, args)
            // What lies inside goes with it, so no page is left hanging on one that is gone.
            (list.insideOf(item.id) + item.id).also { ids -> list.removeAll { it.id in ids } }
        }
        return JSONObject().put("deleted", gone.size).put("ids", JSONArray(gone.toList())).put("in_trash_for_days", LibraryStore.TRASH_DAYS)
    }

    private fun trash(): JSONObject {
        val waiting = BrainDataStore.trash(context)
        return JSONObject().put("count", waiting.size).put("items", JSONArray(waiting.map { summaryOf(it.item).put("deleted_on", timeText(it.deletedAt)) }))
    }

    private fun restore(args: JSONObject): JSONObject {
        val item = find(BrainDataStore.trash(context).map { it.item }, args, where = "in the trash")
        val back = BrainDataStore.restoreFromTrash(context, item.id)
        return JSONObject().put("restored", back.size).put("ids", JSONArray(back.map { it.id }))
    }

    private fun find(list: List<LibraryItem>, args: JSONObject, where: String = "in the library"): LibraryItem {
        val id = args.text("id")
        if (id.isNotEmpty()) return list.firstOrNull { it.id == id } ?: toolError("Nothing $where has the id '$id'.")
        val title = args.text("title").ifEmpty { toolError("Give the item's id (from a list) or its exact title.") }
        val named = list.filter { it.title.equals(title, ignoreCase = true) }
        return when (named.size) {
            0 -> toolError("Nothing $where is titled '$title'. List it to find the id.")
            1 -> named.single()
            else -> toolError("${named.size} items are titled '$title'. Use the id from a list.")
        }
    }

    /** The page [args] say to go into; null for none, at the top of the library. */
    private fun parentOf(args: JSONObject, list: List<LibraryItem>): String? {
        val id = args.text("parent_id").takeIf { it.isNotEmpty() && !it.equals("none", ignoreCase = true) } ?: return null
        val parent = list.firstOrNull { it.id == id } ?: toolError("No library page has the id '$id'.")
        onlyPages(parent)
        return parent.id
    }

    private fun onlyPages(item: LibraryItem) {
        if (!item.isNote) toolError("'${item.title}' is a file, not a page: its words cannot be changed and nothing goes inside it. Create a page instead.")
    }

    private fun wordsOf(item: LibraryItem): String = when {
        !item.isNote -> DocumentText.of(item).ifBlank { item.fullContent }
        else -> item.fullContent.ifBlank { PageMarkdown.write(item.pageBlocks()) }
    }

    private fun tagsOf(args: JSONObject): List<String> =
        args.words("tags").map { it.removePrefix("#").trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.take(MAX_TAGS)

    private fun summaryOf(item: LibraryItem): JSONObject = JSONObject()
        .put("id", item.id)
        .put("title", item.title)
        .put("category", item.category)
        .put("section", item.section)
        .put("tags", JSONArray(item.tags))
        .put("favorite", item.starred)
        .put("snippet", item.snippet.take(SNIPPET_CHARS))
        .put("is_file", !item.isNote)
        .put("updated", timeText(item.edited))
        .also { json ->
            item.parentId?.let { json.put("parent_id", it) }
            if (!item.isNote) json.put("file", item.originalFileName.ifBlank { item.mediaUrl.orEmpty() })
        }

    private fun timeText(at: Long): String = SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.ROOT).format(at)

    private companion object {
        val KINDS = mapOf("notes" to Shelf.Notes, "documents" to Shelf.Documents, "images" to Shelf.Images, "videos" to Shelf.Videos)
        val LIST_LINE = Regex("^\\s*([-*+]|\\d+[.)])\\s")
        const val DEFAULT_LIMIT = 50
        const val MAX_LIMIT = 200
        const val DEFAULT_READ_CHARS = 20_000
        const val MAX_READ_CHARS = 100_000
        const val SNIPPET_CHARS = 160
        const val MAX_TAGS = 12
    }
}
