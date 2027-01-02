package com.mobilefork.hermesagent.ui.brain

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class BrainAgentToolsTest {
    private val context = RuntimeEnvironment.getApplication()
    private val tools = BrainAgentTools(context)

    @org.junit.Before
    fun startEmpty() {
        // The test application's storage outlives a test, so each starts from an empty library and calendar.
        BrainDataStore.withLibrary(context) { it.clear() }
        BrainDataStore.withCalendar(context) { it.clear() }
    }

    private fun library(vararg pairs: Pair<String, Any>) = tools.library(JSONObject(mapOf(*pairs)))
    private fun calendar(vararg pairs: Pair<String, Any>) = tools.calendar(JSONObject(mapOf(*pairs)))

    @Test
    fun aNoteCanBeCreatedFoundReadChangedAndDeleted() {
        val created = library("action" to "create", "title" to "Idei lansare", "content" to "# Plan\n- primul pas\nText liber", "tags" to listOf("lansare", "#plan"))
        assertTrue(created.toString(), created.optBoolean("created"))
        val id = created.getString("id")

        val found = library("action" to "list", "query" to "lansare")
        assertEquals(1, found.getInt("count"))
        assertEquals(id, found.getJSONArray("items").getJSONObject(0).getString("id"))

        val read = library("action" to "read", "id" to id)
        assertEquals("# Plan\n- primul pas\nText liber", read.getString("content"))
        assertEquals(listOf("lansare", "plan"), (0 until 2).map { read.getJSONArray("tags").getString(it) })

        val updated = library("action" to "update", "title" to "Idei lansare v2", "content" to "Doar atât", "favorite" to true)
        assertTrue(updated.toString(), updated.has("error"))   // an exact title that no longer exists is refused
        val changed = library("action" to "update", "id" to id, "title" to "Idei lansare v2", "content" to "Doar atât", "favorite" to true)
        assertEquals("Idei lansare v2", changed.getString("title"))
        assertEquals("Favorite", changed.getString("section"))
        assertEquals("Doar atât", library("action" to "read", "title" to "Idei lansare v2").getString("content"))

        val deleted = library("action" to "delete", "id" to id)
        assertEquals(1, deleted.getInt("deleted"))
        assertEquals(0, library("action" to "list", "query" to "lansare").getInt("count"))
    }

    private fun check(tool: String, vararg pairs: Pair<String, Any>) = tools.check(tool, JSONObject(mapOf(*pairs)))

    /** The person is asked once, about something that can be done; what cannot goes back to the agent. */
    @Test
    fun aChangeIsLookedAtBeforeThePersonIsAsked() {
        val list = "# Listă\n- [ ] Paste\n- [ ] Pâine"
        // As it happened: a page was to be changed, and the call did not say which.
        val lost = check("brain_library", "action" to "update", "content" to list)
        assertTrue(lost.toString(), lost.getString("error").contains("use create"))
        assertTrue(check("brain_library", "action" to "append", "title" to "Cumpărături", "content" to "- [ ] Lapte").getString("error").contains("use create"))
        assertTrue(check("brain_library", "action" to "create", "content" to list).has("error"))
        assertTrue(check("brain_library", "action" to "delete", "id" to "nu-exista").has("error"))

        val id = library("action" to "create", "title" to "Cumpărături", "content" to "gol").getString("id")
        val change = arrayOf<Pair<String, Any>>("action" to "update", "id" to id, "content" to list)
        assertEquals("theirs to decide", 0, check("brain_library", *change).length())
        assertEquals("looking saves nothing", "gol", library("action" to "read", "id" to id).getString("content"))
        library(*change)
        assertTrue("made already, so not asked again", check("brain_library", *change).getBoolean("unchanged"))
        assertEquals(0, check("brain_library", "action" to "append", "id" to id, "content" to "- [ ] Lapte").length())
        assertTrue(check("brain_library", "action" to "move", "id" to id, "parent_id" to id).has("error"))
        assertEquals(0, check("brain_library", "action" to "delete", "id" to id).length())
    }

    @Test
    fun eventsAndGoalsAreLookedAtTheSameWay() {
        assertTrue(check("brain_calendar", "action" to "create", "title" to "Dentist").has("error"))
        assertTrue(check("brain_calendar", "action" to "update", "title" to "Dentist").has("error"))
        assertEquals(0, check("brain_calendar", "action" to "create", "title" to "Dentist", "date" to "2027-02-01", "start_time" to "10:00").length())
        assertEquals("looking saves nothing", 0, BrainDataStore.calendar(context).size)
        val id = calendar("action" to "create", "title" to "Dentist", "date" to "2027-02-01", "start_time" to "10:00").getString("id")
        assertEquals(0, check("brain_calendar", "action" to "update", "id" to id, "start_time" to "11:00").length())
        assertTrue(check("brain_calendar", "action" to "update", "id" to id, "start_time" to "10:00").getBoolean("unchanged"))
        assertEquals(0, check("brain_calendar", "action" to "delete", "id" to id).length())

        assertTrue(check("brain_goals", "action" to "create").has("error"))
        assertTrue(check("brain_goals", "action" to "update", "id" to "nu-exista", "title" to "x").has("error"))
        assertEquals(0, check("brain_goals", "action" to "create", "title" to "Alerg 5 km").length())
    }

    @Test
    fun theLibraryRefusesWhatItCannotDoInsteadOfGuessing() {
        assertTrue(library("action" to "create", "content" to "fără titlu").has("error"))
        assertTrue(library("action" to "read", "id" to "nu-exista").has("error"))
        assertTrue(library("action" to "frobnicate").getString("error").contains("Unknown action"))
        assertTrue(library("action" to "delete").has("error"))
    }

    @Test
    fun twoNotesWithTheSameTitleAreNotConfusedByTitle() {
        library("action" to "create", "title" to "Dublura", "content" to "unu")
        library("action" to "create", "title" to "Dublura", "content" to "doi")
        val answer = library("action" to "read", "title" to "Dublura")
        assertTrue(answer.getString("error").contains("2 items"))
        // Each keeps its own text: the second does not overwrite the first's file.
        val ids = library("action" to "list", "query" to "Dublura").getJSONArray("items").let { a -> (0 until a.length()).map { a.getJSONObject(it).getString("id") } }
        assertEquals(setOf("unu", "doi"), ids.map { library("action" to "read", "id" to it).getString("content") }.toSet())
        val files = BrainDataStore.library(context).map { it.filePath }
        assertEquals(2, files.toSet().size)
    }

    @Test
    fun deletingANoteRemovesItsFileButNeverAFileOutsideTheApp() {
        val created = library("action" to "create", "title" to "Cu fișier", "content" to "text")
        val file = java.io.File(
            BrainDataStore.library(context).first { it.id == created.getString("id") }.filePath,
        )
        assertTrue(file.isFile)
        library("action" to "delete", "id" to created.getString("id"))
        assertFalse(file.exists())

        val outside = java.io.File.createTempFile("not-the-apps", ".txt").apply { writeText("keep") }
        val item = com.example.data.model.LibraryItem(id = "l-out", title = "Extern", filePath = outside.absolutePath)
        BrainDataStore.withLibrary(context) { it.add(item) }
        library("action" to "delete", "id" to "l-out")
        assertTrue("a file outside the app's storage must stay", outside.exists())
        outside.delete()
    }

    @Test
    fun addingToAPageKeepsWhatIsThereAndAListGoesOn() {
        val id = library("action" to "create", "title" to "Cumpărături", "content" to "Pentru duminică\n\n- [x] pâine\n- [ ] lapte").getString("id")
        library("action" to "append", "id" to id, "content" to "- [ ] ouă")
        library("action" to "append", "title" to "Cumpărături", "content" to "Plătesc cu cardul.")
        assertEquals("Pentru duminică\n\n- [x] pâine\n- [ ] lapte\n- [ ] ouă\n\nPlătesc cu cardul.", library("action" to "read", "id" to id).getString("content"))
        assertTrue(library("action" to "append", "id" to id, "content" to " ").has("error"))
        assertTrue("what the agent changes can be taken back", BrainDataStore.versions(context, id).any { "ouă" !in it.item.fullContent })
    }

    @Test
    fun aPageGoesInsideAnotherAndIsFoundThere() {
        val trip = library("action" to "create", "title" to "Lisabona").getString("id")
        val food = library("action" to "create", "title" to "Restaurante", "content" to "Ramiro", "parent_id" to trip).getString("id")
        val bag = library("action" to "create", "title" to "Bagaj").getString("id")
        library("action" to "move", "id" to bag, "parent_id" to trip)
        val inside = library("action" to "read", "id" to trip).getJSONArray("pages_inside")
        assertEquals(setOf(food, bag), (0 until inside.length()).map { inside.getJSONObject(it).getString("id") }.toSet())
        assertEquals(2, library("action" to "list", "parent_id" to trip).getInt("count"))
        assertTrue("not into itself", library("action" to "move", "id" to trip, "parent_id" to food).has("error"))
        library("action" to "move", "id" to bag, "parent_id" to "")
        assertFalse(library("action" to "read", "id" to bag).has("parent_id"))
        assertTrue(library("action" to "create", "title" to "x", "parent_id" to "nu-exista").has("error"))
    }

    @Test
    fun whatTheAgentDeletesCanBeBroughtBackWithItsPages() {
        val trip = library("action" to "create", "title" to "Lisabona", "content" to "Zbor la 7:40").getString("id")
        library("action" to "create", "title" to "Restaurante", "parent_id" to trip)
        assertEquals(2, library("action" to "delete", "id" to trip).getInt("deleted"))
        assertEquals(2, library("action" to "trash").getInt("count"))
        assertEquals(2, library("action" to "restore", "title" to "Lisabona").getInt("restored"))
        assertEquals("Zbor la 7:40", library("action" to "read", "id" to trip).getString("content"))
        assertEquals(0, library("action" to "trash").getInt("count"))
    }

    @Test
    fun aFileIsReadAsItsWordsAndNeverWrittenOver() {
        val file = java.io.File(context.filesDir, "library_imports/scan.pdf").apply { parentFile!!.mkdirs(); writeBytes(byteArrayOf(37, 80, 68, 70, 0, 1, 2)) }
        BrainDataStore.withLibrary(context) { it.add(com.example.data.model.LibraryItem(id = "l-pdf", title = "Scan", category = "Documente", filePath = file.path, originalFileName = "scan.pdf", mimeType = "application/pdf")) }
        val read = library("action" to "read", "id" to "l-pdf")
        assertEquals("", read.getString("content"))
        assertTrue("the agent is told not to guess", read.getString("note").contains("do not guess"))
        assertTrue(library("action" to "update", "id" to "l-pdf", "content" to "altceva").has("error"))
        assertTrue(library("action" to "append", "id" to "l-pdf", "content" to "altceva").has("error"))
        assertEquals("the file is as it was", 7, file.readBytes().size)
        assertEquals("Contract", library("action" to "update", "id" to "l-pdf", "title" to "Contract").getString("title"))
        assertEquals(1, library("action" to "list", "kind" to "documents").getInt("count"))
        assertEquals(0, library("action" to "list", "kind" to "notes").getInt("count"))
    }

    @Test
    fun thePersonReadsNamesOnTheCardWhereTheAgentGaveIds() {
        com.mobilefork.hermesagent.approval.ChangeApprovalCenter.load(context)
        val trip = library("action" to "create", "title" to "Lisabona").getString("id")
        val food = library("action" to "create", "title" to "Restaurante").getString("id")
        val proposal = JSONObject().put("tool", "brain_library").put("kind", "move").put("title", "Move a Library page").put("target", food)
            .put("fields", JSONObject().put("action", "move").put("id", food).put("parent_id", trip))
        val answer = java.util.concurrent.CompletableFuture.supplyAsync { com.mobilefork.hermesagent.approval.ChangeApprovalCenter.request(proposal.toString(), 5_000) }
        val pending = com.mobilefork.hermesagent.approval.ChangeApprovalCenter.pending
        while (pending.value.isEmpty() && !answer.isDone) Thread.sleep(2)
        val change = pending.value.single()
        assertEquals("Restaurante", change.target)
        assertEquals("Lisabona", change.fields.toMap()["parent_id"])
        com.mobilefork.hermesagent.approval.ChangeApprovalCenter.accept(change.id, mapOf("parent_id" to "Lisabona"))
        assertEquals("the name never takes the id's place in the call", 0, JSONObject(answer.get()).getJSONObject("arguments").length())
    }

    @Test
    fun aPageKnowsItsEvents() {
        val page = library("action" to "create", "title" to "Lisabona").getString("id")
        calendar("action" to "create", "title" to "Zbor", "date" to "2027-03-04", "start_time" to "07:40", "page_id" to page)
        assertEquals("Zbor", library("action" to "read", "id" to page).getJSONArray("events").getJSONObject(0).getString("title"))
    }

    @Test
    fun anEventCanBeCreatedListedChangedAndDeleted() {
        val created = calendar("action" to "create", "title" to "Doctor", "date" to "2026-11-20", "start_time" to "09:30", "location" to "Clinica")
        assertTrue(created.toString(), created.optBoolean("created"))
        assertEquals("09:30 - 10:30", created.getString("time"))
        val id = created.getString("id")

        val listed = calendar("action" to "list", "from" to "2026-11-01", "to" to "2026-11-30")
        assertEquals(1, listed.getInt("count"))
        assertEquals(0, calendar("action" to "list", "date" to "2026-11-21").getInt("count"))

        val moved = calendar("action" to "update", "id" to id, "date" to "2026-11-21", "start_time" to "14:00", "end_time" to "15:15")
        assertEquals("2026-11-21", moved.getString("date"))
        assertEquals("14:00 - 15:15", moved.getString("time"))
        assertEquals("Clinica", moved.getString("location"))

        assertEquals(1, calendar("action" to "delete", "id" to id).getInt("deleted"))
        assertEquals(0, calendar("action" to "list").getInt("count"))
    }

    @Test
    fun anEventWithoutATimeIsAllDayAndBadInputIsRefused() {
        assertEquals("All day", calendar("action" to "create", "title" to "Concediu", "date" to "2026-12-24").getString("time"))
        assertTrue(calendar("action" to "create", "title" to "x", "date" to "24.12.2026").has("error"))
        assertTrue(calendar("action" to "create", "title" to "x", "date" to "2026-02-30").has("error"))
        assertTrue(calendar("action" to "create", "title" to "x", "date" to "2026-12-24", "start_time" to "25:00").has("error"))
        assertTrue(calendar("action" to "create", "date" to "2026-12-24").has("error"))
        assertTrue(calendar("action" to "update", "id" to "nu-exista", "title" to "y").has("error"))
        assertTrue(calendar("action" to "delete", "id" to "nu-exista").has("error"))
    }

    @Test
    fun aRepeatingEventIsListedOnItsDaysAndOneOfThemCanBeChangedOrDropped() {
        val id = calendar("action" to "create", "title" to "Sală", "date" to "2027-02-01", "start_time" to "18:00", "repeat" to "weekly", "reminders" to listOf(30)).getString("id")
        fun days() = calendar("action" to "list", "from" to "2027-02-01", "to" to "2027-02-28").getJSONArray("events")
            .let { a -> (0 until a.length()).map { a.getJSONObject(it) } }.map { it.getString("date") + " " + it.getString("time") }
        assertEquals(4, days().size)
        val moved = calendar("action" to "update", "id" to id, "on_date" to "2027-02-08", "start_time" to "20:00")
        assertEquals("2027-02-08", moved.getString("date"))
        assertEquals("30", moved.getJSONArray("reminders").getString(0))
        assertEquals(listOf("2027-02-01 18:00 - 19:00", "2027-02-08 20:00 - 21:00", "2027-02-15 18:00 - 19:00", "2027-02-22 18:00 - 19:00"), days())
        calendar("action" to "delete", "id" to id, "on_date" to "2027-02-15", "scope" to "following")
        assertEquals(2, days().size)
        assertTrue(calendar("action" to "update", "id" to id, "on_date" to "2027-02-02", "title" to "x").getString("error").contains("does not happen"))
        assertTrue(calendar("action" to "create", "title" to "x", "date" to "2027-02-01", "repeat" to "sometimes").has("error"))
    }

    @Test
    fun theAgentFindsFreeTimeAndIsToldOfAClash() {
        calendar("action" to "create", "title" to "Echipă", "date" to "2027-03-01", "start_time" to "10:00", "end_time" to "12:00")
        val free = calendar("action" to "free", "date" to "2027-03-01", "minutes" to 60).getJSONArray("free")
        assertEquals(listOf("09:00-10:00", "12:00-18:00"), (0 until free.length()).map { free.getJSONObject(it).run { getString("start_time") + "-" + getString("end_time") } })
        val clash = calendar("action" to "create", "title" to "Doctor", "date" to "2027-03-01", "start_time" to "11:30")
        assertTrue(clash.getJSONArray("same_time_as").getString(0).startsWith("Echipă"))
        val night = calendar("action" to "create", "title" to "Petrecere", "date" to "2027-03-05", "start_time" to "22:00", "end_time" to "02:00")
        assertEquals("2027-03-06", night.getString("end_date"))
        val trip = calendar("action" to "create", "title" to "Lisabona", "date" to "2027-03-10", "end_date" to "2027-03-14")
        assertTrue(trip.getBoolean("all_day"))
        assertEquals(1, calendar("action" to "list", "date" to "2027-03-12").getInt("count"))
    }

    @Test
    fun thePageSeesWhatTheAgentChanged() {
        val before = BrainDataStore.revision.value
        calendar("action" to "create", "title" to "Vizibil", "date" to "2026-11-25")
        assertTrue(BrainDataStore.revision.value > before)
        assertEquals("Vizibil", BrainDataStore.calendar(context).single().title)
    }

    @Test
    fun theBridgeAnswersInJsonEvenForBrokenInput() {
        assertTrue(JSONObject(BrainAgentBridgeForTest.run("{nu e json", false)).has("error"))
        val ok = JSONObject(BrainAgentBridgeForTest.run("""{"action":"list"}""", true))
        assertEquals(0, ok.getInt("count"))
    }
}

/** The bridge uses the application's own context, which is the test application here. */
private object BrainAgentBridgeForTest {
    fun run(json: String, calendar: Boolean): String =
        if (calendar) BrainAgentBridge.calendarJson(json) else BrainAgentBridge.libraryJson(json)
}
