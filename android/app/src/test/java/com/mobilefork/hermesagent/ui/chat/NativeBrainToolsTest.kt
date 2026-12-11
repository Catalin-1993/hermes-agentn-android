package com.mobilefork.hermesagent.ui.chat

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
