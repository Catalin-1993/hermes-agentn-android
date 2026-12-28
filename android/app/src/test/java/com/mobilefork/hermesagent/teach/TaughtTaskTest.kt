package com.mobilefork.hermesagent.teach

import android.app.Application
import com.mobilefork.hermesagent.automations.Routine
import com.mobilefork.hermesagent.automations.StepFailed
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** From a recording to a plan, a routine, and a run with nobody watching. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TaughtTaskTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val page = "https://shop.test/orders"
    private val steps = listOf(
        TeachStep(TeachAct.Open, url = page),
        TeachStep(TeachAct.Type, "Day", "text", "#day", value = "01.12.2026", url = page),
        TeachStep(TeachAct.Type, "Password", "password", "#p", secret = true, url = page),
        TeachStep(TeachAct.Click, "Send", "button", "#send", submits = true, url = page),
        TeachStep(TeachAct.Click, "Pay now", "button", "#pay", submits = true, url = page),
        TeachStep(TeachAct.Click, "Delete", "button", "#del", url = page),
        TeachStep(TeachAct.Click, "Next", "button", "#next", url = page),
    )
    private val answer = """Sure:
        {"name":"Raport zilnic","goal":"Trimite comenzile zilei.","steps":["Deschid comenzile","Pun data","Trimit"],
         "changes":[{"step":2,"what":"data de azi"},{"step":3,"what":"parola"},{"step":99,"what":"x"},{"step":4,"what":""}],"result":"Câte comenzi au fost trimise."}"""

    @Test
    fun theAgentsPlanIsReadAndOnlyWhatCanChangeChanges() {
        val task = TeachPlan.read(answer, steps)!!
        assertEquals("Raport zilnic", task.name)
        assertEquals(listOf("Deschid comenzile", "Pun data", "Trimit"), task.plan)
        assertEquals("a password is never the agent's to fill in", mapOf(2 to "data de azi"), task.changes)
        assertEquals(steps, task.steps)
        assertNull(TeachPlan.read("I cannot do that", steps))
        assertNull(TeachPlan.read("""{"name":"x","steps":[]}""", steps))
    }

    @Test
    fun theAgentReadsTheStepsAndThePageButNoSecret() {
        val input = TeachPlan.input(steps, "Orders", "12 orders today")
        assertTrue("Type \"01.12.2026\" into \"Day\"" in input && "12 orders today" in input)
        assertTrue("only the person can" in input)
    }

    @Test
    fun withoutAModelTheStepsAreThePlan() {
        val task = TeachPlan.plain(steps) { it.label.ifBlank { it.url } }
        assertEquals("shop.test", task.name)
        assertEquals(steps.size, task.plan.size)
    }

    @Test
    fun todaysValuesAreReadOnlyForTheStepsThatChange() {
        val task = TeachPlan.read(answer, steps)!!
        assertEquals(mapOf(2 to "27.12.2026"), TeachPlan.values("""{"2":"27.12.2026","4":"x","a":"b"}""", task))
        assertEquals(emptyMap<Int, String>(), TeachPlan.values("no", task))
    }

    @Test
    fun aTaskIsKeptWithEverythingAndItsRoutineKnowsIt() {
        val kept = TaughtTasks.save(app, TeachPlan.read(answer, steps)!!.copy(mayPress = true))
        assertEquals(kept, TaughtTasks.get(app, kept.id))
        val routine = Routine.fromJson(kept.asRoutine("doar comenzile noi").toJson())
        assertEquals(kept.id, routine.shownTask)
        assertTrue("1. Deschid comenzile" in routine.task && "doar comenzile noi" in routine.task)
        assertTrue("it can be saved as it is", routine.schedule.isNotBlank())
        TaughtTasks.delete(app, kept.id)
        assertNull(TaughtTasks.get(app, kept.id))
    }

    @Test
    fun aRecordingWithoutARoutineIsLetGoAfterADay() {
        val day = 24 * 60 * 60_000L
        val used = TaughtTasks.save(app, TaughtTask(name = "used", steps = steps))
        val loose = TaughtTasks.save(app, TaughtTask(name = "loose", steps = steps))
        val skill = TaughtTasks.save(app, TaughtTask(name = "skill", steps = steps, learned = true))
        TaughtTasks.tidy(app, setOf(used.id))
        assertEquals("its form may still be open", 3, TaughtTasks.all(app).size)
        TaughtTasks.tidy(app, setOf(used.id), System.currentTimeMillis() + 2 * day)
        assertEquals(setOf(used.id, skill.id), TaughtTasks.all(app).map { it.id }.toSet())
        assertFalse(loose.id in TaughtTasks.all(app).map { it.id })
    }

    @Test
    fun itPressesOnlyWhatWasShownAndNeverPaysOrDeletes() = runBlocking {
        val task = TaughtTask(id = "t", steps = steps, mayPress = true)
        assertEquals(listOf("shop.test" to "Send"), task.presses)
        TaughtTasks.doing(task) {
            assertFalse("another site", TaughtTasks.mayPress("other.test", "Send"))
            assertFalse(TaughtTasks.mayPress("shop.test", "Pay now"))
            assertTrue(TaughtTasks.mayPress("shop.test", "Send"))
            assertFalse("once, as it was shown", TaughtTasks.mayPress("shop.test", "Send"))
        }
        assertFalse("only while the task runs", TaughtTasks.mayPress("shop.test", "Send"))
        TaughtTasks.doing(task.copy(mayPress = false)) { assertFalse(TaughtTasks.mayPress("shop.test", "Send")) }
    }

    private fun run(
        task: TaughtTask,
        browser: (JSONObject) -> JSONObject,
        complete: (String, String) -> String = { _, _ -> error("not asked") },
        agent: ((String) -> String)? = null,
    ) = runBlocking { ShownTaskRun(task, "Trimite comenzile zilei.", { browser(it) }, { s, p -> complete(s, p) }, agent?.let { ask -> { text: String -> ask(text) } }).go() }

    private fun page(done: Boolean, stoppedAt: Int = 0) = JSONObject().put("ok", true).put("text", "3 comenzi trimise").put(
        "play", JSONObject().put("done", done).apply { if (!done) put("stopped_at", stoppedAt).put("why", "It is not on the page.") },
    )

    @Test
    fun aRunRepeatsTheStepsWithTodaysValuesThenTheAgentTellsWhatCameOfIt() {
        val task = TeachPlan.read(answer, steps)!!.copy(id = "t")
        val calls = mutableListOf<JSONObject>()
        var told = ""
        val said = run(task, { calls += it; page(done = true) }, { _, _ -> """{"2":"27.12.2026"}""" }, { told = it; "Gata: 3 comenzi." })
        assertEquals("Gata: 3 comenzi.", said)
        assertEquals("play", calls.single().getString("action"))
        assertEquals("27.12.2026", calls.single().getJSONObject("values").getString("2"))
        assertTrue("3 comenzi trimise" in told && "Do not do the steps a second time" in told)
    }

    @Test
    fun aRunThatStoppedIsFinishedByTheAgent() {
        var told = ""
        run(TaughtTask(id = "t", steps = steps), { page(done = false, stoppedAt = 4) }, agent = { told = it; "ok" })
        assertTrue("from 5" in told && "It is not on the page." in told)
    }

    @Test
    fun aModelWithoutToolsFinishesActionByAction() {
        val did = mutableListOf<String>()
        val answers = ArrayDeque(listOf("""{"action":"click","ref":7}""", """```json
            {"action":"play","from":5}```""", """{"action":"done","result":"Am trimis 3 comenzi."}"""))
        val said = run(
            TaughtTask(id = "t", steps = steps),
            { did += it.getString("action") + it.opt("ref").let { ref -> if (ref == null) "" else " $ref" } + it.optString("task"); page(done = did.size > 2, stoppedAt = 4) },
            { _, _ -> answers.removeFirst() },
        )
        assertEquals("Am trimis 3 comenzi.", said)
        assertEquals(listOf("playt", "click 7", "playt"), did)
    }

    @Test
    fun aRunThatCannotBeDoneSaysWhy() {
        fun failure(work: () -> Unit) = try { work(); fail("it should have failed"); "" } catch (e: StepFailed) { e.message.orEmpty() }
        val task = TaughtTask(id = "t", steps = steps)
        assertEquals("Offline.", failure { run(task, { JSONObject().put("error", "Offline.") }) })
        assertEquals("Site închis.", failure { run(task, { page(false, 2) }, { _, _ -> """{"action":"give_up","result":"Site închis."}""" }) })
        assertTrue(failure { run(task, { page(false, 2) }, { _, _ -> "hm" }) }.isNotBlank())
    }
}
