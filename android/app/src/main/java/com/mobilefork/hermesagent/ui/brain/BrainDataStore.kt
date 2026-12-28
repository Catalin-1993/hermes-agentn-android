package com.mobilefork.hermesagent.ui.brain

import android.content.Context
import com.example.data.model.LibraryItem
import com.mobilefork.hermesagent.calendar.CalendarEvent
import com.mobilefork.hermesagent.calendar.CalendarStore
import com.mobilefork.hermesagent.calendar.EventReminders
import com.mobilefork.hermesagent.library.LibraryStore
import com.mobilefork.hermesagent.library.PageVersion
import com.mobilefork.hermesagent.library.TrashedItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The one place the library and the calendar are read and changed, for the pages on screen and for
 * the agent alike. Every change reads the saved list, applies itself and writes it back under one
 * lock, so what the agent adds is never lost to a screen holding an older copy, and the other way
 * round. [revision] moves after each change so open pages reload.
 */
object BrainDataStore {
    private val lock = Any()
    private val _revision = MutableStateFlow(0L)
    val revision: StateFlow<Long> = _revision.asStateFlow()

    fun library(context: Context): List<LibraryItem> = synchronized(lock) { runCatching { libraryStore(context).pages() }.getOrDefault(emptyList()) }

    fun calendar(context: Context): List<CalendarEvent> = synchronized(lock) { loadCalendar(context) }

    /**
     * Runs [change] on the saved library and saves the result. A change that throws saves nothing. What it takes
     * out goes to the trash. [important] keeps how a changed page was, even a moment after it was last kept.
     */
    fun <T> withLibrary(context: Context, important: Boolean = false, change: (MutableList<LibraryItem>) -> T): T = synchronized(lock) {
        val store = libraryStore(context)
        val list = store.pages().toMutableList()
        val result = change(list)
        store.save(list, important)
        _revision.value += 1
        result
    }

    /** What is deleted waits here for [LibraryStore.TRASH_DAYS] days. */
    fun trash(context: Context): List<TrashedItem> = synchronized(lock) { runCatching { libraryStore(context).trash() }.getOrDefault(emptyList()) }

    fun restoreFromTrash(context: Context, id: String): List<LibraryItem> = synchronized(lock) {
        libraryStore(context).restore(id).also { _revision.value += 1 }
    }

    /** Deletes for good what was deleted together with [ids], or everything in the trash. */
    fun emptyTrash(context: Context, ids: Collection<String>? = null) = synchronized(lock) {
        libraryStore(context).emptyTrash(ids)
        _revision.value += 1
    }

    fun versions(context: Context, id: String): List<PageVersion> = synchronized(lock) { runCatching { libraryStore(context).versions(id) }.getOrDefault(emptyList()) }

    fun <T> withCalendar(context: Context, change: (MutableList<CalendarEvent>) -> T): T {
        val result = synchronized(lock) {
            val list = loadCalendar(context).toMutableList()
            val result = change(list)
            CalendarStore.save(context, list)
            _revision.value += 1
            result
        }
        // Whoever changed it, a page or the agent, the next reminder may be another one now.
        EventReminders.reschedule(context)
        return result
    }

    /** Adds a page and answers with it as it was saved, with the text file it was given. */
    fun addNote(context: Context, note: LibraryItem): LibraryItem = synchronized(lock) {
        withLibrary(context) { it.add(0, note) }
        library(context).first { it.id == note.id }
    }

    // One for the app's storage it was made for; it keeps the pages it has read.
    private var store: Pair<String, LibraryStore>? = null

    private fun libraryStore(context: Context): LibraryStore {
        val place = context.filesDir.path
        return store?.takeIf { it.first == place }?.second ?: LibraryStore(context.applicationContext).also { store = place to it }
    }

    /** Reads everything from the phone again, as after a restart. */
    internal fun forget() = synchronized(lock) { store = null }

    private fun loadCalendar(context: Context): List<CalendarEvent> =
        runCatching { CalendarStore.load(context) }.getOrDefault(emptyList())
}
