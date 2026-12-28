package com.mobilefork.hermesagent.library

import android.content.Context
import android.net.Uri
import com.example.data.model.LibraryItem
import com.example.data.model.NotionBlock
import com.mobilefork.hermesagent.ui.brain.BrainDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * What the library's page does with the library. Everything is done off the screen's thread, one thing after
 * another in the order it was asked for, so a page being saved never meets itself.
 */
internal class LibraryDesk(private val context: Context, private val scope: CoroutineScope) {
    private val line = Dispatchers.IO.limitedParallelism(1)
    private val _items = MutableStateFlow<List<LibraryItem>?>(null)

    /** Null until it was read once. */
    val items: StateFlow<List<LibraryItem>?> = _items.asStateFlow()
    private val _trash = MutableStateFlow<List<TrashedItem>>(emptyList())
    val trash: StateFlow<List<TrashedItem>> = _trash.asStateFlow()

    init {
        // Collecting also delivers the current value, which is the first load; after that every change, by a
        // page or by the agent, is shown.
        scope.launch(Dispatchers.IO) {
            BrainDataStore.revision.collect {
                _items.value = BrainDataStore.library(context)
                _trash.value = BrainDataStore.trash(context)
            }
        }
    }

    private fun change(important: Boolean = false, how: (MutableList<LibraryItem>) -> Unit) {
        scope.launch(line) { BrainDataStore.withLibrary(context, important, how) }
    }

    fun add(vararg pages: LibraryItem) = change { list -> pages.forEach { page -> if (list.none { it.id == page.id }) list.add(0, page) } }

    /** Changes one item where it stands, whatever else was changed about it meanwhile. */
    fun edit(id: String, touch: Boolean = true, how: (LibraryItem) -> LibraryItem) = change { list ->
        val at = list.indexOfFirst { it.id == id }
        if (at >= 0) list[at] = how(list[at]).let { if (touch) it.copy(lastModified = System.currentTimeMillis()) else it }
    }

    /** What was written in a page at [time]; [draft] is a page that is saved here for the first time. */
    fun write(id: String, title: String, blocks: List<NotionBlock>, time: Long, draft: LibraryItem?) = change { list ->
        val at = list.indexOfFirst { it.id == id }
        val page = list.getOrNull(at) ?: draft ?: return@change
        val written = page.copy(title = title, lastModified = time).withBlocks(blocks)
        if (at >= 0) list[at] = written else list.add(0, written)
    }

    fun delete(id: String) = change { list -> list.removeAll { it.id == id } }

    fun restore(id: String) {
        scope.launch(line) { BrainDataStore.restoreFromTrash(context, id) }
    }

    fun emptyTrash(ids: Collection<String>? = null) {
        scope.launch(line) { BrainDataStore.emptyTrash(context, ids) }
    }

    fun duplicate(id: String, title: (String) -> String) = change { list -> list.addAll(0, list.duplicate(id, title)) }

    fun moveInto(id: String, parentId: String?) = edit(id, touch = false) { it.copy(parentId = parentId) }

    suspend fun versions(id: String): List<PageVersion> = withContext(line) { BrainDataStore.versions(context, id) }

    /** The page as it was; how it is now stays among its versions. */
    fun goBackTo(id: String, version: PageVersion) = change(important = true) { list ->
        val at = list.indexOfFirst { it.id == id }
        if (at >= 0) list[at] = list[at].copy(title = version.item.title, lastModified = System.currentTimeMillis()).withBlocks(version.item.pageBlocks())
    }

    /** Copies files into the library and answers with those that could be read. */
    suspend fun bringIn(uris: List<Uri>): List<LibraryItem> = withContext(line) {
        uris.mapNotNull { LibraryFiles.bringIn(context, it) }.also { found -> if (found.isNotEmpty()) BrainDataStore.withLibrary(context) { it.addAll(0, found) } }
    }

    suspend fun keepPicture(uri: Uri): String? = withContext(line) { LibraryFiles.keepPicture(context, uri) }
}
