package com.mobilefork.hermesagent.ui.chat

import com.mobilefork.hermesagent.approval.ChangeApprovalCenter
import com.mobilefork.hermesagent.approval.PendingChange
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** An on-device model is offered the Library and the Calendar when the message is about them. */
class NativeBrainToolsTest {
    @Test
    fun aRomanianRequestForANewLibraryPageOffersTheLibrary() {
        val names = NativeBrainTools.requestedFor("Poți te rog să creezi o pagină la librărie nouă?")
        assertEquals(setOf(NativeBrainTools.LIBRARY), names)
    }

    @Test
    fun calendarRequestsOfferTheCalendarInEachLanguage() {
        listOf(
            "Adaugă o întâlnire mâine la 10 în calendar",
            "Add an event to my calendar on Friday",
            "Trag einen Termin in den Kalender ein",
        ).forEach { text ->
            assertTrue(text, NativeBrainTools.CALENDAR in NativeBrainTools.requestedFor(text))
        }
    }

    @Test
    fun anUnrelatedMessageOffersNeither() {
        assertTrue(NativeBrainTools.requestedFor("Care e capitala Franței?").isEmpty())
    }

    @Test
    fun aShortAnswerKeepsTheToolOfWhatWasJustSaid() {
        val recent = "Adaugă un eveniment în calendar mâine\nLa ce oră?"
        assertEquals(setOf(NativeBrainTools.CALENDAR), NativeBrainTools.requestedFor("la 10", recent))
        assertTrue("a subject of its own is not an answer", NativeBrainTools.requestedFor("Scrie un eseu ".repeat(20), recent).isEmpty())
        assertEquals(setOf(NativeBrainTools.LIBRARY), NativeBrainTools.requestedFor("Pune asta în librărie", recent))
    }

    /** A phone model is offered exactly what a call may hold, and nothing that changes something runs unasked. */
    @Test
    fun everyActionOfferedIsAskedAboutWhenItChangesSomething() {
        val specs = NativeBrainTools.specs()
        for (at in 0 until specs.length()) {
            val function = specs.getJSONObject(at).getJSONObject("function")
            val name = function.getString("name")
            val properties = function.getJSONObject("parameters").getJSONObject("properties")
            assertEquals(name, NativeBrainTools.allowedKeys(name), properties.keys().asSequence().toSet())
            val actions = properties.getJSONObject("action").getJSONArray("enum").let { all -> (0 until all.length()).map { all.getString(it) } }
            (actions - setOf("list", "read", "free", "trash", "status")).forEach { action ->
                assertEquals("$name $action", listOf(name to action), asked { NativeBrainTools.execute(name, JSONObject().put("action", action).put("id", "x").put("parent_id", "")) }.map { it.tool to it.kind })
            }
        }
    }

    @Test
    fun whatACallTakesAwayIsSaidOnTheCard() {
        val change = asked { NativeBrainTools.execute(NativeBrainTools.CALENDAR, JSONObject().put("action", "update").put("id", "e-1").put("location", "").put("start_time", "10:00")) }.single()
        assertEquals(mapOf("location" to "none", "start_time" to "10:00"), change.fields.toMap() - setOf("action", "id"))
        assertEquals("a value that is not there cannot be edited", setOf("start_time"), change.editable)
    }

    /** What the person is asked while [call] runs; every question is refused. */
    private fun asked(call: () -> String): List<PendingChange> {
        val seen = mutableListOf<PendingChange>()
        val answer = java.util.concurrent.CompletableFuture.supplyAsync(call)
        val end = System.currentTimeMillis() + 5_000
        while (!answer.isDone && System.currentTimeMillis() < end) {
            ChangeApprovalCenter.pending.value.filter { change -> seen.none { it.id == change.id } }.forEach { seen += it; ChangeApprovalCenter.reject(it.id) }
            Thread.sleep(2)
        }
        assertTrue(answer.get(), JSONObject(answer.get()).optBoolean("rejected"))
        return seen
    }

    private fun pinnedRoute(text: String, chatCompletions: Boolean = true, deviceTools: Boolean = false, playEdition: Boolean = false) =
        pinnedAgentAppToolsRoute(
            directProvider = true,
            nativeToolCalling = false,
            chatCompletions = chatCompletions,
            deviceToolsAllowed = deviceTools,
            isMain = false,
            text = text,
            playEdition = playEdition,
        )

    @Test
    fun anAgentOnItsOwnProviderReachesTheLibraryOnlyWhenAskedAboutIt() {
        assertTrue(pinnedRoute("Creează o pagină nouă în librărie despre rețete"))
        assertFalse(pinnedRoute("Scrie-mi o poezie"))
        // The Responses protocol is not the tool-calling client's, the Play edition has no such tools,
        // and an agent with device tools already has them in the Hermes loop.
        assertFalse(pinnedRoute("Creează o pagină în librărie", chatCompletions = false))
        assertFalse(pinnedRoute("Creează o pagină în librărie", playEdition = true))
        assertFalse(pinnedRoute("Creează o pagină în librărie", deviceTools = true))
    }
}
