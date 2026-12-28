package com.mobilefork.hermesagent.teach

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A repeat of a recording on pages that are not quite the ones it was made on. */
class TaughtPlayerTest {
    private val home = "https://a.test/"

    /** Pages by address; an element that is pressed may open another page or bring others in. */
    private inner class Site(vararg pages: Pair<String, MutableSet<String>>) : ShownPage {
        val pages = pages.toMap().toMutableMap()
        var at = ""
        val did = mutableListOf<String>()
        val leads = mutableMapOf<String, String>()
        /** Elements that come only after a while. */
        val late = mutableMapOf<String, Long>()
        var clock = 0L
        var person = false
        var personAnswer: String? = null

        override fun address() = at
        override fun myTurn() = !person
        override fun has(step: TeachStep) = pages[at]?.contains(step.label) == true && clock >= (late[step.label] ?: 0L)
        override fun open(url: String): String? {
            did += "open $url"
            if (url !in pages) return "The page did not open."
            at = url
            return null
        }
        override fun act(step: TeachStep, value: String): String? {
            did += "${step.act} ${step.label}" + if (value.isBlank()) "" else "=$value"
            leads[step.label]?.let { at = it }
            return null
        }
        override fun scroll(up: Boolean) { did += if (up) "up" else "down" }
        override fun back() { did += "back" }
        override fun askPerson(step: TeachStep): String? { did += "person ${step.label}"; return personAnswer }
        override fun pause(ms: Long) { clock += ms }
    }

    private fun open(url: String = home) = TeachStep(TeachAct.Open, url = url)
    private fun click(label: String, url: String = home, submits: Boolean = false, link: Boolean = false, opens: String = "") =
        TeachStep(TeachAct.Click, label, "button", "#$label", url = url, submits = submits, link = link, opens = opens)
    private fun type(label: String, value: String, secret: Boolean = false) = TeachStep(TeachAct.Type, label, "text", "#$label", value = value, secret = secret, url = home)
    private fun play(site: Site, vararg steps: TeachStep, changes: Map<Int, String> = emptyMap(), values: Map<Int, String> = emptyMap(), from: Int = 1) =
        TaughtPlayer(TaughtTask(steps = steps.toList(), changes = changes), site).play(from, values)

    @Test
    fun everyStepIsDoneInItsOrderWithItsOwnText() {
        val site = Site(home to mutableSetOf("From", "City", "Terms", "Go"))
        val played = play(
            site, open(), type("From", "Cluj"), TeachStep(TeachAct.Choose, "City", value = "Iași", url = home),
            TeachStep(TeachAct.Check, "Terms", value = "on", url = home), TeachStep(TeachAct.Press, "From", url = home),
            TeachStep(TeachAct.Scroll, value = "down"), TeachStep(TeachAct.Back), click("Go"),
        )
        assertTrue(played.done)
        assertEquals(listOf("open $home", "Type From=Cluj", "Choose City=Iași", "Check Terms=on", "Press From", "down", "back", "Click Go"), site.did)
    }

    @Test
    fun aSlowPageIsWaitedFor() {
        val site = Site(home to mutableSetOf("Go")).apply { late["Go"] = 7_000 }
        assertTrue(play(site, open(), click("Go")).done)
        assertEquals("Click Go", site.did.last())
    }

    @Test
    fun aCookieBannerThatDoesNotComeThisTimeIsPassedOver() {
        val site = Site(home to mutableSetOf("Search"))
        val played = play(site, open(), click("Accept all"), type("Search", "x"))
        assertTrue(played.done)
        assertEquals(listOf(2), played.skipped)
    }

    @Test
    fun aSignInThatStillHoldsIsPassedOverAndANewOneIsThePersons() {
        val steps = arrayOf(open(), type("User", "me"), type("Password", "", secret = true), click("Sign in", submits = true), click("Orders"))
        val signedIn = Site(home to mutableSetOf("Orders"))
        assertEquals(listOf(2, 3, 4), play(signedIn, *steps).also { assertTrue(it.why, it.done) }.skipped)

        val signedOut = Site(home to mutableSetOf("User", "Password", "Sign in", "Orders"))
        assertTrue(play(signedOut, *steps).done)
        assertTrue("the password is asked from the person, never typed", "person Password" in signedOut.did && signedOut.did.none { it.startsWith("Type Password") })

        val refused = Site(home to mutableSetOf("User", "Password")).apply { personAnswer = "The person declined." }
        assertEquals(3, play(refused, *steps).stoppedAt)
    }

    @Test
    fun aLinkThatIsNotThereAnyMoreIsOpenedByItsAddress() {
        val next = "https://a.test/orders"
        val site = Site(home to mutableSetOf(), next to mutableSetOf("Export"))
        assertTrue(play(site, open(), click("Orders", link = true, opens = next), click("Export", next)).done)
        assertEquals(listOf("open $home", "open $next", "Click Export"), site.did)
    }

    @Test
    fun aWrongPageIsLeftForTheOneTheStepWasDoneOn() {
        val orders = "https://a.test/orders"
        val elsewhere = "https://a.test/news"
        val site = Site(home to mutableSetOf("Menu"), elsewhere to mutableSetOf(), orders to mutableSetOf("Export")).apply { leads["Menu"] = elsewhere }
        assertTrue(play(site, open(), click("Menu"), click("Export", orders)).done)
        assertEquals("Click Export", site.did.last())
    }

    @Test
    fun whatSendsSomethingIsNeverPassedOver() {
        val site = Site(home to mutableSetOf("After"))
        val played = play(site, open(), click("Send", submits = true), click("After"))
        assertEquals(2, played.stoppedAt)
        assertTrue(site.did.none { it.startsWith("Click") })
        // Nor a text that could not be typed.
        assertEquals(2, play(Site(home to mutableSetOf("After")), open(), type("Message", "hi"), click("After")).stoppedAt)
    }

    @Test
    fun whatIsDifferentEachTimeNeedsItsNewValue() {
        val steps = arrayOf(open(), type("Date", "01.12.2026"), click("Go"))
        val site = Site(home to mutableSetOf("Date", "Go"))
        assertEquals(2, play(site, *steps, changes = mapOf(2 to "today")).stoppedAt)
        assertTrue(play(site, *steps, changes = mapOf(2 to "today"), values = mapOf(2 to "27.12.2026")).done)
        assertTrue("Type Date=27.12.2026" in site.did && "Type Date=01.12.2026" !in site.did)
    }

    @Test
    fun itGoesOnFromTheStepTheAgentFinishedByHand() {
        val site = Site(home to mutableSetOf("Go")).apply { at = home }
        assertTrue(play(site, open(), type("Gone", "x"), click("Go"), from = 3).done)
        assertEquals(listOf("Click Go"), site.did)
    }

    @Test
    fun nothingIsPressedWhileThePersonHasTheBrowser() {
        val site = Site(home to mutableSetOf("Go")).apply { person = true }
        assertEquals(1, play(site, open(), click("Go")).stoppedAt)
        assertEquals(emptyList<String>(), site.did)
    }
}
