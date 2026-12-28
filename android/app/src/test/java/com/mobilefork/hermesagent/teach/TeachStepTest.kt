package com.mobilefork.hermesagent.teach

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TeachStepTest {
    private val page = "https://www.shop.test/orders"
    private fun event(json: String, on: String = page) = parseTeachEvent(json, on)!!
    private fun click(selector: String, on: String = page) = TeachStep(TeachAct.Click, label = selector, selector = selector, url = on)
    private fun type(selector: String, value: String, on: String = page) = TeachStep(TeachAct.Type, label = selector, selector = selector, value = value, url = on)
    private fun open(url: String) = TeachStep(TeachAct.Open, url = url)

    @Test
    fun everyKindOfStepIsReadFromThePage() {
        assertEquals(
            TeachStep(TeachAct.Click, "Search", "button", "#go", sure = true, search = true, url = page),
            event("""{"type":"click","selector":"#go","sure":true,"kind":"button","search":true,"label":"  Search \n "}"""),
        )
        assertEquals("me@example.com", event("""{"type":"input","selector":"#mail","label":"Email","value":"me@example.com"}""").value)
        val kinds = mapOf("choose" to TeachAct.Choose, "check" to TeachAct.Check, "key" to TeachAct.Press, "scroll" to TeachAct.Scroll, "file" to TeachAct.File, "frame" to TeachAct.Frame)
        kinds.forEach { (type, act) -> assertEquals(act, event("""{"type":"$type","label":"x","value":"on"}""").act) }
    }

    @Test
    fun aSecretIsNeverWrittenDown() {
        val step = event("""{"type":"input","selector":"#p","label":"Password","value":"hunter2","secret":true}""")
        assertTrue(step.secret)
        assertFalse("hunter2" in step.toJson().toString() + step.describe())
    }

    @Test
    fun whatIsNotAStepIsLeftOut() {
        assertNull(parseTeachEvent("not json"))
        assertNull(parseTeachEvent("""{"type":"click"}"""))
        assertNull(parseTeachEvent("""{"type":"hover","selector":"#a"}"""))
    }

    @Test
    fun aRecordingComesBackAsItWas() {
        val steps = listOf(
            open("https://a.test/"),
            TeachStep(TeachAct.Click, "Send", "button", "#s", true, "", false, true, false, false, page, "https://a.test/done"),
            TeachStep(TeachAct.Type, "Code", "text", "#c", secret = true, url = page),
            TeachStep(TeachAct.Choose, "City", "select", "#city", value = "Cluj", url = page),
        )
        assertEquals(steps, stepsFrom(steps.stepsJson()))
    }

    @Test
    fun onlyTheLastWordingOfAFieldIsKeptAndTheTapIntoItIsNotAStep() {
        val steps = listOf(open(page)).plusStep(click("#q")).plusStep(type("#q", "he")).plusStep(type("#q", "hello"))
        assertEquals(listOf(open(page), type("#q", "hello")), steps)
        // Another field, and the same one after something else was done, are steps of their own.
        assertEquals(4, steps.plusStep(type("#b", "x")).plusStep(type("#q", "again")).size)
    }

    @Test
    fun aChatBoxThatEmptiesItselfAfterEnterDoesNotEraseTheMessage() {
        val enter = TeachStep(TeachAct.Press, "#q", selector = "#q", url = page)
        val steps = listOf(type("#q", "hello")).plusStep(enter).plusStep(type("#q", ""))
        assertEquals(listOf(type("#q", "hello"), enter), steps)
    }

    @Test
    fun aPageLedToByATapIsNoStepOfItsOwn() {
        val steps = listOf(open("https://a.test/")).plusStep(click("#go", "https://a.test/")).landedOn("https://a.test/next?utm_source=x&id=4")
        assertEquals(2, steps.size)
        assertEquals("https://a.test/next?id=4", steps.last().opens)
        // What the page answers with after a redirect is where it led in the end.
        assertEquals("https://a.test/final", steps.landedOn("https://a.test/final").last().opens)
        assertEquals("the same page again changes nothing", steps, steps.landedOn("https://a.test/next?id=4"))
        assertEquals(listOf(open("https://b.test/")), emptyList<TeachStep>().landedOn("https://b.test/"))
        assertEquals(steps, steps.landedOn("about:blank"))
    }

    @Test
    fun anAddressTypedOverAPageNothingWasDoneOnReplacesIt() {
        assertEquals(listOf(open("https://b.test/")), listOf(open("https://www.google.com/")).plusStep(open("https://b.test/")))
        assertEquals(3, listOf(open("https://a.test/"), click("#x")).plusStep(open("https://b.test/")).size)
    }

    @Test
    fun aRecordingNeverGrowsWithoutLimit() {
        var steps = emptyList<TeachStep>()
        repeat(MAX_TEACH_STEPS + 20) { steps = steps.plusStep(click("#b$it")) }
        assertEquals(MAX_TEACH_STEPS, steps.size)
    }

    @Test
    fun whatFollowsTheVisitorAroundIsNotPartOfTheAddress() {
        assertEquals("https://www.google.com/search?q=meteo+cluj&hl=ro", tidyAddress("https://www.google.com/search?q=meteo+cluj&sca_esv=1&ei=abc&hl=ro&ved=2&sclient=mobile"))
        assertEquals("https://a.test/p#part", tidyAddress("https://a.test/p?gclid=9#part"))
    }
}
