package com.mobilefork.hermesagent.ui.library

import com.example.data.model.LibraryItem
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.library.Shelf
import com.mobilefork.hermesagent.library.isNote
import com.mobilefork.hermesagent.library.shelf
import com.mobilefork.hermesagent.ui.brain.AgentSuggestion

/** How the agent is asked about the library, a page or a file of it. */
internal class LibraryAsk(
    val title: String,
    /** Stands in front of what the person types, so the agent knows what "this" is. */
    val context: String,
    val suggestions: List<AgentSuggestion>,
    /** The item that goes along with the message, so that the agent sees it: a picture, or the pages of a PDF. */
    val attach: String? = null,
)

internal fun libraryAsk(item: LibraryItem?): LibraryAsk {
    if (item == null) return LibraryAsk(
        LibraryWords.askAboutLibrary, "About the Library of this app (brain_library):",
        listOf(
            AgentSuggestion("What is still to do", R.drawable.ic_page_todo, "Go through the pages of my Library with brain_library, collect every to-do that is not ticked and list them by page, the most urgent first. Ask me before you change anything."),
            AgentSuggestion("Sum up my latest pages", R.drawable.ic_page_text, "Read the pages of my Library I changed most recently with brain_library and tell me in a few lines what they are about and what is still open in them."),
            AgentSuggestion("Put my pages in order", R.drawable.ic_page_tag, "Look at the titles, tags and places of the pages in my Library with brain_library, and suggest a clearer order: which pages belong inside others and which tags would help. Ask me before you change anything."),
        ),
    )
    val name = item.title.ifBlank { LibraryWords.untitled }
    if (item.isNote) {
        val which = "the page “$name” in my Library (id ${item.id})"
        return LibraryAsk(
            LibraryWords.askAboutPage, "About $which:",
            listOf(
                AgentSuggestion("Sum it up", R.drawable.ic_page_text, "Read $which and sum it up in a few clear lines."),
                AgentSuggestion("Improve the writing", R.drawable.ic_ui_edit, "Read $which and improve its wording and structure. Keep its language, its meaning and every fact, then save it with brain_library."),
                AgentSuggestion("Find tasks and dates", R.drawable.ic_tab_calendar, "Read $which. Add the things to do as to-dos at its end with brain_library, and suggest calendar events for the dates in it."),
            ),
        )
    }
    val which = "the file “$name” in my Library (id ${item.id})"
    val picture = item.shelf == Shelf.Images
    return LibraryAsk(
        LibraryWords.askAboutFile, "About $which:",
        listOf(
            if (picture) AgentSuggestion("What is in it", R.drawable.ic_action_image, "Tell me what $which shows.") else AgentSuggestion("Sum it up", R.drawable.ic_page_text, "Read $which and sum it up in a few clear lines."),
            if (picture) AgentSuggestion("Read the text in it", R.drawable.ic_page_text, "Write out all the text that can be read in $which.") else AgentSuggestion("Find tasks and dates", R.drawable.ic_tab_calendar, "Find the things to do and the dates in $which, and suggest calendar events for them."),
            AgentSuggestion("Make a page from it", R.drawable.ic_tab_note, "Make a page in my Library with the main points of $which."),
        ),
        attach = item.id.takeIf { (picture || item.fileExtension.equals("pdf", ignoreCase = true)) && item.filePath.isNotBlank() },
    )
}
