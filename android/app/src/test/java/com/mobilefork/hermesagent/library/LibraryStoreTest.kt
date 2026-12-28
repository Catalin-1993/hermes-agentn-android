package com.mobilefork.hermesagent.library

import com.example.data.model.LibraryItem
import com.example.data.model.NotionBlockType
import com.mobilefork.hermesagent.ui.brain.BrainDataStore
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class LibraryStoreTest {
    private val context = RuntimeEnvironment.getApplication()
    private val root = File(context.filesDir, "hermes_library")

    @Before
    fun startEmpty() {
        root.deleteRecursively()
        File(context.filesDir, "notes").deleteRecursively()
        File(context.filesDir, "hermes_library_index.json").delete()
        BrainDataStore.forget()
    }

    /** What a restarted app finds on the phone. */
    private fun restarted() = LibraryStore(context)

    private fun page(id: String, title: String, text: String = "", parent: String? = null, at: Long = 1_000) = newPage(title, text, parent, at).copy(id = id)

    @Test
    fun aPageComesBackAfterARestartWithEveryBlock() {
        val text = "# Plan\n\n- [x] gata\n  - sub\n\n| a | b |\n| --- | --- |\n| 1 | 2 |\n\n![poza](/data/p.jpg)"
        val saved = page("l-1", "Plan", text).copy(iconEmoji = "🚀", tags = listOf("munca"), coverGradientIndex = 2)
        restarted().save(listOf(saved))
        val back = restarted().pages().single()
        assertEquals(saved.blocks.map { it.copy(id = "") }, back.blocks.map { it.copy(id = "") })
        assertEquals(listOf("🚀", "munca", 2), listOf(back.iconEmoji, back.tags.single(), back.coverGradientIndex))
        assertEquals("the page is a real file as well", text, File(back.filePath).readText())
        assertEquals("Plan.md", File(back.filePath).name)
    }

    @Test
    fun theOlderLibraryComesOverOnceWithItsWords() {
        val note = File(context.filesDir, "notes").apply { mkdirs() }.resolve("Idei.md").apply { writeText("## Idei\n- una") }
        val list = JSONArray()
            .put(JSONObject().put("id", "l-a").put("title", "Idei").put("category", "Notițe").put("date", "03 Mar 2026").put("fullContent", "").put("section", "Favorite").put("filePath", note.path).put("tags", JSONArray(listOf("x"))))
            .put(JSONObject().put("id", "l-b").put("title", "Contract").put("category", "Documente").put("fullContent", "").put("filePath", "/sdcard/c.pdf").put("mimeType", "application/pdf"))
        File(context.filesDir, "hermes_library_index.json").writeText(list.toString())
        val pages = restarted().pages()
        val idea = pages.first { it.id == "l-a" }
        assertEquals("its words were only in its file, and are there again", listOf(NotionBlockType.HEADING_2, NotionBlockType.BULLET_LIST_ITEM), idea.blocks.map { it.type })
        assertTrue(idea.starred)
        assertEquals(Shelf.Documents, pages.first { it.id == "l-b" }.shelf)
        restarted().let { store -> store.save(store.pages().filter { it.id != "l-b" }) }
        assertEquals("what was deleted since does not come back from the old list", listOf("l-a"), restarted().pages().map { it.id })
    }

    @Test
    fun whatIsDeletedWaitsInTheTrashWithThePagesInside() {
        val store = restarted()
        store.save(listOf(page("l-1", "Sus"), page("l-2", "Mijloc", parent = "l-1"), page("l-3", "Jos", "text", parent = "l-2"), page("l-4", "Alta")))
        val file = File(store.pages().first { it.id == "l-3" }.filePath)
        store.save(store.pages().filter { it.id != "l-1" }, now = 5_000)
        assertEquals(listOf("l-4"), restarted().pages().map { it.id })
        assertFalse(file.exists())
        val trash = restarted().trash(now = 6_000)
        assertEquals(setOf("l-1", "l-2", "l-3"), trash.map { it.item.id }.toSet())
        assertEquals("all three belong to the page that was deleted", setOf("l-1"), trash.map { it.group }.toSet())
    }

    @Test
    fun aRestoredPageIsAsItWas() {
        val store = restarted()
        val now = System.currentTimeMillis()
        store.save(listOf(page("l-1", "Sus"), page("l-2", "Jos", "text", parent = "l-1")), now = now)
        store.save(emptyList(), now = now)
        // Meanwhile another page took the name.
        store.save(listOf(page("l-9", "Jos", "altul")), now = now)
        assertEquals(setOf("l-1", "l-2"), store.restore("l-1").map { it.id }.toSet())
        val back = restarted().pages().first { it.id == "l-2" }
        assertEquals("text", File(back.filePath).readText())
        assertEquals("altul", File(restarted().pages().first { it.id == "l-9" }.filePath).readText())
        assertEquals("l-1", back.parentId)
        assertEquals(0, restarted().trash().size)
    }

    @Test
    fun aPageWhoseParentIsGoneForGoodComesBackOnItsOwn() {
        val store = restarted()
        val now = System.currentTimeMillis()
        store.save(listOf(page("l-1", "Sus"), page("l-2", "Jos", parent = "l-1")), now = now)
        store.save(store.pages().filter { it.id != "l-2" }, now = now)
        store.save(emptyList(), now = now)
        store.emptyTrash(listOf("l-1"))
        store.restore("l-2")
        assertNull(restarted().pages().single().parentId)
    }

    @Test
    fun theTrashEmptiesItselfAfterThirtyDaysAndNeverTouchesOtherApps() {
        val own = File(context.filesDir, "library_imports").apply { mkdirs() }.resolve("a.pdf").apply { writeText("pdf") }
        val outside = File.createTempFile("other", ".pdf").apply { writeText("keep") }
        val store = restarted()
        store.save(listOf(LibraryItem(id = "l-own", title = "a", category = "Documente", filePath = own.path), LibraryItem(id = "l-out", title = "b", category = "Documente", filePath = outside.path)))
        store.save(emptyList(), now = 1_000)
        assertTrue("a file waits with its page", own.exists())
        val day = 24 * 60 * 60_000L
        assertEquals(2, store.trash(now = 1_000 + 29 * day).size)
        assertEquals(0, store.trash(now = 1_000 + 31 * day).size)
        assertFalse(own.exists())
        assertTrue(outside.exists())
        outside.delete()
    }

    @Test
    fun aPageKeepsHowItWasBefore() {
        val store = restarted()
        val minute = 60_000L
        fun write(text: String, after: Long, important: Boolean = false) = (1_800_000_000_000L + after).let { at ->
            store.save(listOf((store.pages().firstOrNull() ?: page("l-1", "Jurnal")).withText(text).copy(lastModified = at)), important, now = at)
        }
        write("unu", 0)
        write("doi", minute)
        write("trei", 2 * minute)
        write("patru", 15 * minute)
        assertEquals("letters typed close together are one version", listOf("trei", "unu"), store.versions("l-1").map { it.item.fullContent })
        write("agent", 16 * minute, important = true)
        assertEquals("patru", store.versions("l-1").first().item.fullContent)
        repeat(40) { write("x$it", (100 + it * 20) * minute) }
        assertEquals(20, store.versions("l-1").size)
    }

    @Test
    fun aDamagedFileHarmsOnlyItsOwnPage() {
        restarted().save(listOf(page("l-1", "Bun"), page("l-2", "Stricat")))
        File(root, "pages/l-2.json").writeText("{ nu e")
        assertEquals(listOf("l-1"), restarted().pages().map { it.id })
        assertTrue("it is set aside, not thrown away", File(root, "pages/l-2.json.damaged").isFile)
    }

    @Test
    fun aCopyHasItsOwnPagesInside() {
        val list = listOf(page("l-1", "Proiect", "[Buget](page:l-2)"), page("l-2", "Buget", "100", parent = "l-1"))
        val copy = list.duplicate("l-1", { "$it (copy)" })
        assertEquals(listOf("Proiect (copy)", "Buget"), copy.map { it.title })
        assertEquals(copy[0].id, copy[1].parentId)
        assertEquals("its link leads to its own page", copy[1].id, copy[0].blocks.single().subPageId)
        restarted().save(list + copy)
        assertEquals(4, restarted().pages().map { it.filePath }.toSet().size)
    }

    @Test
    fun aSearchLooksInsideAndForgivesMissingAccents() {
        val list = listOf(page("l-1", "Întâlnire", "despre buget"), page("l-2", "Alta", "O frază lungă și încă una în care stă **întâlnirea** de marți cu echipa."), page("l-3", "Nimic", "gol"))
        val found = searchLibrary(list, "intalnire")
        assertEquals(listOf("l-1", "l-2"), found.map { it.item.id })
        assertTrue(found[1].around, "întâlnirea" in found[1].around && "**" !in found[1].around)
        assertEquals(listOf("l-1"), searchLibrary(list, "intalnire BUGET").map { it.item.id })
        assertEquals(0, searchLibrary(list, "  ").size)
    }
}
