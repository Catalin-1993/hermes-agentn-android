package com.mobilefork.hermesagent.ui.library

import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.example.data.model.LibraryItem
import com.example.data.model.NotionBlockType
import com.mobilefork.hermesagent.calendar.CalendarChange
import com.mobilefork.hermesagent.calendar.CalendarEvent
import com.mobilefork.hermesagent.library.LibraryDesk
import com.mobilefork.hermesagent.library.Shelf
import com.mobilefork.hermesagent.library.newPage
import com.mobilefork.hermesagent.library.shelf
import com.mobilefork.hermesagent.library.withText
import com.mobilefork.hermesagent.ui.brain.AgentDoor
import com.mobilefork.hermesagent.ui.brain.BrainAgentTools
import com.mobilefork.hermesagent.ui.brain.BrainDataStore
import com.mobilefork.hermesagent.ui.theme.HermesTheme
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-xhdpi")
class LibraryPageTest {
    @get:Rule val compose = createComposeRule()
    private val context = RuntimeEnvironment.getApplication()
    private val work = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val planned = mutableListOf<CalendarChange>()
    private val openedEvents = mutableListOf<Pair<String, String>>()
    private val asked = mutableListOf<Pair<String, String?>>()
    private var left = 0

    @Before fun startEmpty() {
        listOf("hermes_library", "notes", "library_imports").forEach { File(context.filesDir, it).deleteRecursively() }
        BrainDataStore.forget()
    }

    @After fun stop() = work.cancel()

    private fun open(vararg first: LibraryItem, events: List<CalendarEvent> = emptyList(), start: String? = null) {
        if (first.isNotEmpty()) BrainDataStore.withLibrary(context) { it.addAll(first) }
        val desk = LibraryDesk(context, work)
        compose.setContent {
            HermesTheme {
                LibraryPage(
                    desk, events, onCalendar = { planned += it }, onOpenEvent = { event, page -> openedEvents += event.id to page },
                    door = AgentDoor(onAsk = { prompt, item -> asked += prompt to item }, onWrite = { _, _ -> }),
                    templates = {}, onBack = { left++ }, startItemId = start, returnsFromStart = start != null,
                )
            }
        }
        compose.waitUntil(5_000) { desk.items.value != null }
        compose.waitForIdle()
    }

    private fun page(id: String, title: String, text: String = "", parent: String? = null) = newPage(title, text, parent).copy(id = id)

    private fun shown(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    private fun tap(tag: String, index: Int = 0) {
        compose.waitUntil(5_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().size > index }
        compose.onAllNodesWithTag(tag)[index].performClick()
        compose.mainClock.advanceTimeBy(700)
        compose.waitForIdle()
    }

    private fun openRow(title: String) {
        compose.onAllNodes(hasTestTag("HermesLibraryRow") and hasText(title)).onFirst().performClick()
        compose.mainClock.advanceTimeBy(700)
        compose.waitForIdle()
    }

    /** What the phone holds, read as a restarted app reads it. */
    private fun kept(): List<LibraryItem> {
        BrainDataStore.forget()
        return BrainDataStore.library(context)
    }

    private fun waitFor(what: (List<LibraryItem>) -> Boolean) = compose.waitUntil(5_000) { what(BrainDataStore.library(context)) }

    @Test fun whatIsWrittenIsKeptWithoutASaveButton() {
        open()
        tap("HermesLibraryAdd")
        compose.onNodeWithTag("HermesPageTitle").performTextInput("Weekend")
        tap("HermesPageLine")
        compose.onAllNodesWithTag("HermesPageLine").onFirst().performTextInput("Call the hotel")
        // Nothing is pressed: a moment later it is saved, so a phone that closes the app takes nothing away.
        waitFor { list -> list.any { it.title == "Weekend" && it.fullContent == "Call the hotel" } }
        assertEquals(listOf("Call the hotel"), kept().single().blocks.map { it.content })
    }

    @Test fun aPageOpenedAgainShowsItsWordsAndLeavingItChangesNothing() {
        open(page("p", "Trip", "# Plan\n\nTickets"))
        openRow("Trip")
        compose.onNode(hasTestTag("HermesPageLine") and hasText("Tickets", substring = true)).assertIsDisplayed()
        tap("HermesPageBack")
        assertEquals("# Plan\n\nTickets", kept().single().fullContent)
    }

    @Test fun aPageWithNothingInItIsNotKept() {
        open()
        tap("HermesLibraryAdd")
        tap("HermesPageBack")
        assertTrue(shown("HermesLibraryShelf0"))
        assertTrue(kept().isEmpty())
    }

    @Test fun aNewPageCanStartAsAListOfThingsToDo() {
        open()
        tap("HermesLibraryAdd")
        compose.onNodeWithTag("HermesPageTitle").performTextInput("Shopping")
        tap("HermesPageStart_To-do list")
        tap("HermesPageBack")
        waitFor { it.isNotEmpty() }
        assertTrue(kept().single().blocks.any { it.type == NotionBlockType.TODO })
    }

    @Test fun aDeletedPageWaitsInTheTrashWithItsPagesAndComesBackWhole() {
        open(page("p", "Trip", "Tickets"), page("c", "Packing", "Passport", parent = "p"))
        tap("HermesLibraryRowMenu")
        compose.onNodeWithTag("HermesLibraryDelete").performScrollTo()
        tap("HermesLibraryDelete")
        waitFor { it.isEmpty() }
        tap("HermesUndo")
        waitFor { it.size == 2 }
        assertEquals("p", kept().first { it.id == "c" }.parentId)

        tap("HermesLibraryRowMenu")
        compose.onNodeWithTag("HermesLibraryDelete").performScrollTo()
        tap("HermesLibraryDelete")
        waitFor { it.isEmpty() }
        tap("HermesLibraryShelf4")
        tap("HermesLibraryTrashed")
        tap("HermesLibraryRestore")
        waitFor { it.size == 2 }
    }

    @Test fun aPageIsMovedIntoAnother() {
        open(page("p", "Trip"), page("c", "Packing"))
        compose.onAllNodesWithTag("HermesLibraryRowMenu")[1].performClick()
        compose.mainClock.advanceTimeBy(700)
        tap("HermesLibraryMove")
        tap("HermesLibraryPick")
        waitFor { list -> list.count { it.parentId != null } == 1 }
    }

    @Test fun aSearchLooksInsidePagesAndComesBackToWhatItFound() {
        open(page("p", "Trip", "The hotel is near the river"), page("q", "Work", "Budget"))
        tap("HermesLibrarySearchOpen")
        compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput("hotel")
        compose.waitUntil(5_000) { shown("HermesLibraryFound") }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("HermesLibraryRow").fetchSemanticsNodes().size == 1 }
        openRow("Trip")
        assertTrue(shown("HermesPage"))
        tap("HermesPageBack")
        assertTrue("the search is still there", shown("HermesLibraryFound"))
    }

    @Test fun aLineOfAPageBecomesAnEventThatKnowsItsPage() {
        open(page("p", "Trip", "Dentist tomorrow at 15:00"))
        openRow("Trip")
        tap("HermesPageLine")
        tap("HermesPageLineMenu")
        tap("HermesPageLineEvent")
        compose.onNodeWithTag("HermesEventSave").performClick()
        compose.waitForIdle()
        val event = mutableListOf<CalendarEvent>().also(planned.single()::applyTo).single()
        assertEquals("Dentist", event.title)
        assertEquals(LocalDate.now().plusDays(1).atTime(15, 0), event.start)
        assertEquals("p", event.pageId)
    }

    @Test fun aPageShowsItsEventsAndOpensThem() {
        val day = LocalDate.now().plusDays(2)
        open(page("p", "Trip"), events = listOf(CalendarEvent(id = "e", title = "Flight", start = day.atTime(7, 40), end = day.atTime(9, 0), pageId = "p")))
        openRow("Trip")
        tap("HermesPageEvent")
        assertEquals(listOf("e" to "p"), openedEvents)
    }

    @Test fun aPageOpenedFromTheCalendarGoesBackThere() {
        open(page("p", "Trip", "Tickets"), start = "p")
        compose.onNodeWithTag("HermesPageTitle").assertTextContains("Trip")
        tap("HermesPageBack")
        assertEquals(1, left)
    }

    @Test fun anEarlierVersionIsBroughtBack() {
        val before = System.currentTimeMillis() - 3_600_000
        BrainDataStore.withLibrary(context) { it.add(newPage("Trip", "first words", now = before).copy(id = "p")) }
        BrainDataStore.withLibrary(context, important = true) { it[0] = it[0].withText("second words").copy(lastModified = System.currentTimeMillis()) }
        open()
        openRow("Trip")
        tap("HermesPageMenu")
        compose.onNodeWithTag("HermesLibraryHistory").performScrollTo()
        tap("HermesLibraryHistory")
        tap("HermesLibraryVersion")
        tap("HermesLibraryVersionBack")
        waitFor { it.single().fullContent == "first words" }
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("first words", substring = true)).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun theAgentIsAskedAboutThePageThatIsOpen() {
        open(page("p", "Trip", "Tickets"))
        openRow("Trip")
        tap("HermesAskAgent")
        compose.onNodeWithText("Sum it up").performClick()
        compose.waitForIdle()
        assertTrue(asked.single().first, "Trip" in asked.single().first)
    }

    @Test fun whatTheAgentAddsShowsOnThePageThatIsOpen() {
        open(page("p", "Shopping", "- [ ] milk"))
        openRow("Shopping")
        BrainAgentTools(context).library(JSONObject().put("action", "append").put("id", "p").put("content", "- [ ] eggs"))
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("eggs", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        tap("HermesPageBack")
        assertEquals("closing the page does not write the older words over it", "- [ ] milk\n- [ ] eggs", kept().single().fullContent)
    }

    @Test fun aChartTheAgentWroteIsDrawnAndItsSourceCanStillBeChanged() {
        open(page("p", "Costs", "```chart\n{\"type\":\"bar\",\"title\":\"Trip\",\"labels\":[\"a\",\"b\"],\"series\":[{\"name\":\"x\",\"data\":[1,2]}]}\n```"))
        openRow("Costs")
        assertTrue(shown("HermesPageDrawing"))
        tap("HermesPageBlockMenu")
        tap("HermesPageLineSource")
        compose.waitUntil(5_000) { !shown("HermesPageDrawing") }
        compose.onNodeWithTag("HermesPageLine").assertTextContains("labels", substring = true)
    }

    @Test fun aFileBroughtInIsTheAppsOwnAndIsRead() {
        open()
        val uri = Uri.parse("content://files/budget.csv")
        shadowOf(context.contentResolver).registerInputStreamSupplier(uri) { "Month,Spent\nJanuary,5100\n".byteInputStream() }
        val desk = LibraryDesk(context, work)
        val made = runBlocking { desk.bringIn(listOf(uri)) }.single()
        assertEquals(Shelf.Documents, made.shelf)
        assertTrue(File(made.filePath).path.startsWith(context.filesDir.path))
        compose.waitUntil(5_000) { desk.items.value.orEmpty().any { it.id == made.id } }
        tap("HermesLibraryShelf1")
        tap("HermesLibraryRow")
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("5100")).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun aFileThatCannotBeReadSaysSoInsteadOfInventingWords() {
        val file = File(context.filesDir, "library_imports/broken.pdf").apply { parentFile!!.mkdirs(); writeText("not a pdf") }
        open(LibraryItem(id = "f", title = "Contract", category = Shelf.Documents.category, filePath = file.path, originalFileName = file.name, fileExtension = "pdf", mimeType = "application/pdf", iconEmoji = ""))
        tap("HermesLibraryShelf1")
        openRow("Contract")
        compose.waitUntil(5_000) { shown("HermesLibraryUnreadable") }
        assertNull(kept().single().blocks.firstOrNull())
    }
}
