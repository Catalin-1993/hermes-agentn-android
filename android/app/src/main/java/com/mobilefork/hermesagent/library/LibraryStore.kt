package com.mobilefork.hermesagent.library

import android.content.Context
import com.example.data.model.LibraryItem
import com.mobilefork.hermesagent.calendar.replaceFile
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/** A page in the trash. [group] is the page that was deleted; those inside it went along. */
data class TrashedItem(val item: LibraryItem, val deletedAt: Long, val group: String)

/** How a page was at some time. */
data class PageVersion(val at: Long, val item: LibraryItem)

/**
 * The library on the phone: one file for each page, so writing in one never touches the others and a damaged
 * file harms only itself. What is deleted waits in the trash, and a page keeps how it was before.
 *
 * Reads and writes come from [com.mobilefork.hermesagent.ui.brain.BrainDataStore], one at a time.
 */
internal class LibraryStore(private val context: Context) {
    private val root = File(context.filesDir, "hermes_library")
    private val pagesDir = File(root, "pages")
    private val trashDir = File(root, "trash")
    private val versionsDir = File(root, "versions")
    private val notes = File(context.filesDir, "notes")
    private var pages: List<LibraryItem>? = null

    fun pages(): List<LibraryItem> = pages ?: (if (pagesDir.isDirectory) readAll(pagesDir).mapNotNull(LibraryJson::readItem) else fromOlderLibrary()).newestFirst().also { pages = it }

    /**
     * Saves what changed between the library as it was and [after]. A page that is no longer there is in the
     * trash from now on, with the pages inside it. [important] keeps how a page was even when it was kept a moment ago.
     */
    fun save(after: List<LibraryItem>, important: Boolean = false, now: Long = System.currentTimeMillis()): List<LibraryItem> {
        val before = pages().associateBy { it.id }
        val kept = after.distinctBy { it.id }
        val gone = before.keys - kept.map { it.id }.toSet()
        // The pages inside a deleted page would hang on nothing.
        val everything = kept + gone.map(before::getValue)
        val along = gone.associateWith(everything::insideOf)
        val alongIds = along.values.flatten().toSet()
        val next = kept.filter { it.id !in alongIds }.map { item -> before[item.id].let { old -> if (old === item) item else withNoteFile(item, old) } }
        pagesDir.mkdirs()
        next.forEach { item ->
            val old = before[item.id]
            if (old === item || old == item) return@forEach
            if (old != null && old.isNote && (old.title != item.title || old.fullContent != item.fullContent || old.blocks != item.blocks)) keepVersion(old, important, now)
            if (old == null) File(trashDir, nameOf(item.id)).delete()
            replaceFile(File(pagesDir, nameOf(item.id)), LibraryJson.write(item).toString())
        }
        gone.filter { it !in alongIds }.forEach { group ->
            (listOf(group) + along.getValue(group)).forEach { id ->
                everything.firstOrNull { it.id == id }?.let { toTrash(TrashedItem(it, now, group)) }
            }
        }
        return next.newestFirst().also { pages = it }
    }

    // ------------------------------------------------------------------ trash

    fun trash(now: Long = System.currentTimeMillis()): List<TrashedItem> {
        val all = readAll(trashDir).mapNotNull { json ->
            val item = json.optJSONObject("page")?.let(LibraryJson::readItem) ?: return@mapNotNull null
            TrashedItem(item, json.optLong("deleted"), json.optString("group").ifBlank { item.id })
        }
        val (old, waiting) = all.partition { now - it.deletedAt > TRASH_DAYS * DAY }
        if (old.isNotEmpty()) purge(old, waiting)
        return waiting.sortedByDescending { it.deletedAt }
    }

    /** Brings back what was deleted together with [id], and says what. */
    fun restore(id: String): List<LibraryItem> {
        val group = trash().let { all -> all.firstOrNull { it.item.id == id }?.group?.let { group -> all.filter { it.group == group } } }.orEmpty()
        if (group.isEmpty()) return emptyList()
        val here = pages()
        val known = (here + group.map { it.item }).map { it.id }.toSet()
        val back = group.map { (item) -> if (item.parentId != null && item.parentId !in known) item.copy(parentId = null) else item }
        save(here + back)
        return back
    }

    fun emptyTrash(ids: Collection<String>? = null) {
        val all = trash()
        val groups = if (ids == null) all.map { it.group }.toSet() else all.filter { it.item.id in ids }.map { it.group }.toSet()
        val (gone, waiting) = all.partition { it.group in groups }
        purge(gone, waiting)
    }

    private fun toTrash(trashed: TrashedItem) {
        trashDir.mkdirs()
        replaceFile(File(trashDir, nameOf(trashed.item.id)), JSONObject().put("deleted", trashed.deletedAt).put("group", trashed.group).put("page", LibraryJson.write(trashed.item)).toString())
        File(pagesDir, nameOf(trashed.item.id)).delete()
        // A note's text file is only a copy of it; a restored note writes it again.
        if (trashed.item.isNote) ownFile(trashed.item.filePath)?.delete()
    }

    /** From here nothing comes back. Files outside the app are never touched. */
    private fun purge(gone: List<TrashedItem>, waiting: List<TrashedItem>) {
        val used = (pages() + waiting.map { it.item }).flatMap(::filesOf).toSet()
        gone.forEach { (item) ->
            File(trashDir, nameOf(item.id)).delete()
            File(versionsDir, nameOf(item.id).removeSuffix(".json")).deleteRecursively()
            filesOf(item).filter { it !in used }.forEach { ownFile(it)?.delete() }
        }
    }

    private fun filesOf(item: LibraryItem): List<String> =
        (listOf(item.filePath, item.customCoverUri, item.mediaUrl) + item.blocks.map { it.mediaUrl }).filterNotNull().map { it.removePrefix("file://") }.filter { it.startsWith("/") }

    // --------------------------------------------------------------- versions

    fun versions(id: String): List<PageVersion> = versionFiles(id).mapNotNull { file ->
        val at = file.nameWithoutExtension.toLongOrNull() ?: return@mapNotNull null
        runCatching { LibraryJson.readItem(JSONObject(file.readText())) }.getOrNull()?.let { PageVersion(at, it) }
    }

    /** Newest first. */
    private fun versionFiles(id: String): List<File> =
        File(versionsDir, nameOf(id).removeSuffix(".json")).listFiles { file -> file.name.endsWith(".json") }?.sortedByDescending { it.nameWithoutExtension.toLongOrNull() ?: 0 }.orEmpty()

    private fun keepVersion(old: LibraryItem, important: Boolean, now: Long) {
        if (old.fullContent.isBlank() && old.blocks.all { it.content.isBlank() && it.tableRows.isEmpty() }) return
        val files = versionFiles(old.id)
        val last = files.firstOrNull()?.lastModified() ?: 0L
        if (!important && now - last < VERSION_MINUTES * 60_000) return
        File(File(versionsDir, nameOf(old.id).removeSuffix(".json")), "${old.edited}.json").let { file ->
            replaceFile(file, LibraryJson.write(old).toString())
            file.setLastModified(now)
        }
        files.drop(MAX_VERSIONS - 1).forEach { it.delete() }
    }

    // ------------------------------------------------------------------ files

    /** Only files the app keeps in its own storage are ever written or deleted. */
    private fun ownFile(path: String): File? {
        if (path.isBlank()) return null
        val file = File(path)
        return file.takeIf { it.canonicalPath.startsWith(context.filesDir.canonicalPath + File.separator) }
    }

    /**
     * A note is also a real Markdown file, which the agent's terminal and other apps can read. It is named
     * after the page when it is first written; two pages of one name get two files.
     */
    private fun withNoteFile(item: LibraryItem, old: LibraryItem?): LibraryItem {
        if (!item.isNote) return item
        val given = item.filePath.takeIf { it.isNotBlank() }?.let(::File)
        // A file that is not the app's, or belongs to another kind of item, is not this note's to write.
        if (given != null && ownFile(given.path)?.canonicalFile?.parentFile != notes.canonicalFile) return item
        if (given != null && old != null && old.fullContent == item.fullContent && given.isFile) return item
        return runCatching {
            // While a page was in the trash another one may have taken its file's name.
            val file = given?.takeUnless { old == null && it.exists() } ?: freeName(notes.apply { mkdirs() }, fileNameOf(item.title), "md")
            file.parentFile?.mkdirs()
            file.writeText(item.fullContent)
            item.copy(filePath = file.absolutePath, originalFileName = file.name, fileExtension = "md", mimeType = "text/markdown", fileSize = file.length())
        }.getOrDefault(item)
    }

    private fun readAll(dir: File): List<JSONObject> = dir.listFiles { file -> file.name.endsWith(".json") }.orEmpty().mapNotNull { file ->
        runCatching { JSONObject(file.readText()) }.onFailure { file.renameTo(File(dir, file.name + ".damaged")) }.getOrNull()
    }

    private fun nameOf(id: String): String =
        if (SAFE_ID.matches(id)) "$id.json" else MessageDigest.getInstance("SHA-1").digest(id.toByteArray()).joinToString("", "x-") { "%02x".format(it) } + ".json"

    // ---------------------------------------------------- the library as it was

    /**
     * The older library kept only each page's plain words in one list. Its pages come over once, with their
     * words read as Markdown; the old list stays where it was.
     */
    private fun fromOlderLibrary(): List<LibraryItem> {
        val list = runCatching { JSONArray(File(context.filesDir, "hermes_library_index.json").takeIf { it.isFile }?.readText() ?: return emptyList()) }.getOrNull() ?: return emptyList()
        var before = System.currentTimeMillis()
        val items = (0 until list.length()).mapNotNull { index ->
            val json = list.optJSONObject(index) ?: return@mapNotNull null
            val path = json.optString("filePath")
            val file = File(path).takeIf { path.isNotBlank() && it.isFile }
            val day = runCatching { SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).parse(json.optString("date"))?.time }.getOrNull()
            // The list was kept newest first; that order holds where the days say nothing.
            val created = (day ?: file?.lastModified() ?: before).coerceAtMost(before - 1000)
            before = created
            val text = json.optString("fullContent").ifBlank { file?.takeIf { it.extension.lowercase() == "md" && it.length() < 2_000_000 }?.readText().orEmpty() }
            val item = LibraryItem(
                id = json.optString("id").ifBlank { return@mapNotNull null },
                title = json.optString("title"),
                category = json.optString("category").ifBlank { Shelf.Notes.category },
                dateAdded = created,
                lastModified = file?.lastModified() ?: created,
                iconEmoji = "",
                fullContent = text,
                snippet = json.optString("summary"),
                tags = json.optJSONArray("tags").let { tags -> (0 until (tags?.length() ?: 0)).map { tags!!.optString(it) } },
                section = json.optString("section").ifBlank { "Privat" },
                isFavorite = json.optString("section").equals("Favorite", ignoreCase = true),
                isRecent = true,
                filePath = path,
                originalFileName = json.optString("originalFileName"),
                fileSize = json.optLong("fileSize"),
                fileExtension = json.optString("fileExtension"),
                mimeType = json.optString("mimeType"),
                parentId = json.optString("parentId").takeIf { it.isNotBlank() && it != "null" },
            )
            if (item.isNote) item.withText(text) else item
        }.distinctBy { it.id }
        // All of it or nothing: a phone that dies half way starts over from the old list.
        val coming = File(root, "pages.new").apply { deleteRecursively(); mkdirs() }
        items.forEach { File(coming, nameOf(it.id)).writeText(LibraryJson.write(it).toString()) }
        coming.renameTo(pagesDir)
        return items
    }

    private fun List<LibraryItem>.newestFirst() = sortedByDescending { it.dateAdded }

    companion object {
        const val TRASH_DAYS = 30
        private const val DAY = 24 * 60 * 60_000L
        private const val MAX_VERSIONS = 20
        private const val VERSION_MINUTES = 10
        private val SAFE_ID = Regex("[A-Za-z0-9_-]{1,80}")
    }
}

/** [title] as the name of a file, in letters every phone and computer takes. */
internal fun fileNameOf(title: String): String = title.replace(Regex("[^\\p{L}\\p{N} _.-]"), "_").trim().trim('.').take(60).ifBlank { "page" }

/** A name in [dir] nobody has yet. */
internal fun freeName(dir: File, name: String, extension: String): File {
    val end = if (extension.isBlank()) "" else ".$extension"
    return generateSequence(1) { it + 1 }.map { File(dir, if (it == 1) "$name$end" else "$name ($it)$end") }.first { !it.exists() }
}
