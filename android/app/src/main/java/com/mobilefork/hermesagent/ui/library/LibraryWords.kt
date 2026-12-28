package com.mobilefork.hermesagent.ui.library

import com.example.data.model.LibraryItem
import com.mobilefork.hermesagent.library.LibraryFiles
import com.mobilefork.hermesagent.library.LibraryStore
import com.mobilefork.hermesagent.library.PageMarkdown
import com.mobilefork.hermesagent.library.edited
import com.mobilefork.hermesagent.library.pageBlocks
import com.mobilefork.hermesagent.ui.calendar.CalendarWords
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Everything the library's pages say, and how they write days and sizes. */
internal object LibraryWords {
    const val title = "Library"
    val shelves = listOf("Notes", "Documents", "Images", "Videos", "Trash")
    const val search = "Search the library"
    const val searchHint = "Titles, tags and every word inside"
    const val nothingFound = "Nothing matches"
    const val close = "Close"
    const val back = "Back"
    const val more = "More"
    const val undo = "Undo"
    const val untitled = "Untitled"

    // The shelves
    const val newPage = "New page"
    const val addFile = "Add files"
    const val recents = "Recent"
    const val favorites = "Favorites"
    const val pages = "Pages"
    const val noPages = "No pages yet"
    const val noPagesNote = "Write one, or ask the agent to write it"
    const val noDocuments = "No documents yet"
    const val noDocumentsNote = "PDF, Word, Excel, text and any other file"
    const val noImages = "No images yet"
    const val noVideos = "No videos yet"
    const val trashEmpty = "The trash is empty"
    const val trashNote = "What is deleted waits here for ${LibraryStore.TRASH_DAYS} days"
    const val emptyTrash = "Empty the trash"
    const val empty = "Empty"
    const val emptyTrashAsk = "Delete everything in the trash for good?"
    const val restore = "Restore"
    const val deleteForGood = "Delete for good"
    const val open = "Show what is inside"
    const val shut = "Hide what is inside"
    fun inside(count: Int) = if (count == 1) "1 page inside" else "$count pages inside"

    // Sorting and tags
    const val options = "Sort and filter"
    const val sort = "Sort by"
    val sorts = listOf("Last edited", "Name", "Date added")
    const val tags = "Tags"
    const val allTags = "All"

    // Adding files
    const val chooseFiles = "Choose files"
    const val chooseImages = "Choose images"
    const val chooseVideos = "Choose videos"
    const val takePhoto = "Take a photo"
    const val fromLink = "From a link"
    const val linkHint = "https://…"
    const val nameHint = "Name"
    const val add = "Add"
    fun filesAdded(count: Int) = if (count == 1) "1 file added" else "$count files added"
    const val fileFailed = "That file could not be read"

    // What can be done with a page or a file
    const val favorite = "Add to favorites"
    const val unfavorite = "Remove from favorites"
    const val pageInside = "New page inside"
    const val moveTo = "Move to"
    const val moveTitle = "Move into"
    const val topOfLibrary = "On its own"
    const val duplicate = "Duplicate"
    const val look = "Cover, icon and tags"
    const val share = "Share"
    const val shareWords = "As text"
    const val shareMarkdown = "As a Markdown file"
    const val sharePdf = "Print or save as PDF"
    const val toCalendar = "Add to the calendar"
    const val history = "Earlier versions"
    const val historyNone = "No earlier versions yet"
    const val historyNote = "The page is kept as it was from time to time while you write, and before the agent changes it"
    const val historyRestore = "Restore this version"
    const val delete = "Move to trash"
    const val ask = "Ask"
    const val askAboutPage = "Ask about this page"
    const val askAboutFile = "Ask about this file"
    const val askAboutLibrary = "Ask about your library"
    const val askHint = "Find, write, sum up…"
    const val rename = "Name and tags"
    const val save = "Save"
    const val openElsewhere = "Open in another app"
    const val noApp = "No app on this phone opens this file"
    const val shareFailed = "It could not be shared"
    const val fileGone = "The file is no longer on the phone"
    const val copyTitle = "Copy"

    const val deleted = "Moved to the trash"
    const val restored = "Restored"
    const val moved = "Moved"
    const val duplicated = "Duplicated"
    fun copyOf(title: String) = if (title.isBlank()) "" else "$title (copy)"
    const val versionBack = "The earlier version is back"
    const val eventAdded = "Added to the calendar"
    const val pageGone = "This page is in the trash"

    // Writing
    const val titleHint = "Untitled"
    const val lineHint = "Write something"
    const val startWith = "Start with"
    const val picture = "Picture"
    const val photo = "Photo"
    const val table = "Table"
    const val line = "Line across"
    const val link = "Link"
    const val file = "File"
    const val moveLine = "Drag to move this line"
    const val addLook = "Add cover, icon or tags"
    const val addBlock = "Add a block"
    const val turnInto = "Turn into"
    const val editSource = "Edit what it is drawn from"
    const val thisLine = "This line"
    const val up = "Move up"
    const val down = "Move down"
    const val deleteLine = "Delete"
    const val lineDeleted = "Line deleted"
    const val redo = "Redo"
    const val bold = "Bold"
    const val italic = "Italic"
    const val todo = "To-do"
    const val indent = "Move to the right"
    const val outdent = "Move to the left"
    const val hideKeyboard = "Hide the keyboard"
    const val pagesInside = "Pages inside"
    const val caption = "Caption"
    const val toggleBody = "Hidden until opened"
    const val addRow = "Row"
    const val addColumn = "Column"
    const val removeRow = "Remove last row"
    const val removeColumn = "Remove last column"
    const val copyCode = "Copy the code"
    const val existingPage = "Link to a page"

    // Cover, icon and tags
    const val cover = "Cover"
    const val icon = "Icon"
    const val fromPhone = "From the phone"
    const val noCover = "No cover"
    const val noIcon = "No icon"
    const val tagHint = "Add a tag"
    const val removeTag = "Remove the tag"

    fun words(page: LibraryItem): Int = PageMarkdown.plain(page.pageBlocks()).split(Regex("\\s+")).count { it.isNotBlank() }

    fun wordCount(count: Int) = if (count == 1) "1 word" else "$count words"

    /** "Today, 10:20", "Yesterday, 9:00" or the day alone further back. */
    fun time(at: Long, twentyFour: Boolean, today: LocalDate = LocalDate.now()): String {
        val moment = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
        val clock = CalendarWords.clock(moment.toLocalTime(), twentyFour)
        return when (val day = moment.toLocalDate()) {
            today -> "Today, $clock"
            today.minusDays(1) -> "Yesterday, $clock"
            else -> CalendarWords.shortDay(day, today)
        }
    }

    fun day(at: Long, today: LocalDate = LocalDate.now()): String = when (val day = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate()) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> CalendarWords.shortDay(day, today)
    }

    /** "PDF · 1.2 MB · Today" */
    fun fileLine(item: LibraryItem): String = listOf(
        item.fileExtension.ifBlank { item.originalFileName.substringAfterLast('.', "") }.uppercase().take(5),
        item.fileSize.takeIf { it > 0 }?.let(LibraryFiles::size).orEmpty(),
        item.mediaUrl.orEmpty().takeIf { item.filePath.isBlank() }.orEmpty().substringAfter("://").removePrefix("www.").substringBefore('/'),
        day(item.edited),
    ).filter { it.isNotBlank() }.joinToString(" · ")

    /** How long a page still waits in the trash. */
    fun daysLeft(deletedAt: Long, now: Long = System.currentTimeMillis()): String {
        val left = LibraryStore.TRASH_DAYS - ((now - deletedAt) / 86_400_000L).toInt()
        return if (left <= 1) "Goes for good today" else "Goes for good in $left days"
    }
}
