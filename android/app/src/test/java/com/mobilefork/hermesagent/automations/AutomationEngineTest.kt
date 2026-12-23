package com.mobilefork.hermesagent.automations

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.mobilefork.hermesagent.ui.i18n.AutomationWords
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AutomationEngineTest {
    private class Worker : AutomationWorker {
        val asked = mutableListOf<String>()
        val notes = mutableListOf<String>()
        var reply: (String) -> String = { "done: $it" }
        override suspend fun agent(agentName: String, task: String, timeoutMinutes: Int, sessionId: String?, model: String) = reply(task).also { asked += task }
        override suspend fun complete(system: String, prompt: String, model: String, images: List<String>) = reply(prompt).also { asked += "$system|$prompt" }
        override suspend fun media(kind: String, args: Map<String, Any?>) = "https://x/$kind.png"
        override fun notify(title: String, text: String, ownerId: String, routine: Boolean) { notes += "$title: $text" }
    }

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val store = AutomationStore.get(context)
    private val worker = Worker()
    private val engine = AutomationEngine(store, worker, { AutomationWords("ro") })

    private fun doc(vararg nodes: Map<String, Any?>, edges: List<Pair<String, String>>) = normalizeFlow(
        mapOf("name" to "Flux", "nodes" to listOf(mapOf("id" to "t", "kind" to "trigger")) + nodes,
            "edges" to edges.map { (s, t) -> mapOf("source" to s, "target" to t, "branch" to if (s == "c") t.removePrefix("c_") else null) }),
    )

    @Test
    fun stepsPassTheirOutputOnAndAConditionPicksOneBranch() = runBlocking {
        worker.reply = { if ("JSON" in it || "Count" in it) "{\"count\": 3}" else "ok" }
        val flow = doc(
            mapOf("id" to "l", "kind" to "llm", "x" to 300, "config" to mapOf("prompt" to "Count", "json" to true)),
            mapOf("id" to "c", "kind" to "condition", "x" to 600, "config" to mapOf("rule" to "count > 2")),
            mapOf("id" to "c_yes", "kind" to "output", "x" to 900, "config" to mapOf("message" to "Many: {{steps.l.count}}")),
            mapOf("id" to "c_no", "kind" to "agent", "x" to 900, "y" to 200, "config" to mapOf("task" to "never")),
            edges = listOf("t" to "l", "l" to "c", "c" to "c_yes", "c" to "c_no"),
        )
        val record = store.createWorkflow(flow)
        val run = engine.start(record.id, false, flow, 1)
        assertEquals(RunStatus.succeeded, engine.execute(run))
        val steps = store.run(run)!!.steps.associateBy { it.nodeId }
        assertEquals(StepStatus.skipped, steps.getValue("c_no").status)
        assertEquals("Many: 3", steps.getValue("c_yes").output)
        assertTrue(worker.asked.single().startsWith("Răspunde doar cu un obiect JSON"))
        assertEquals(listOf("Flux: Many: 3"), worker.notes)
    }

    @Test
    fun anApprovalWaitsAndTheReplyCarriesTheRunOnOrRejectsIt() = runBlocking {
        val flow = doc(
            mapOf("id" to "a", "kind" to "approval", "x" to 300, "config" to mapOf("message" to "Send it?")),
            mapOf("id" to "g", "kind" to "agent", "x" to 600, "config" to mapOf("task" to "Send")),
            edges = listOf("t" to "a", "a" to "g"),
        )
        val record = store.createWorkflow(flow)
        val first = engine.start(record.id, false, flow, 1)
        assertEquals(RunStatus.waiting, engine.execute(first))
        assertEquals("a", store.run(first)!!.waitingNode)
        assertEquals(RunStatus.queued, engine.reply(first, "a", approved = true, note = "go"))
        assertEquals(RunStatus.succeeded, engine.execute(first))
        assertEquals("Send\n\n---\nDin pasul anterior:\ngo", worker.asked.single())

        val second = engine.start(record.id, false, flow, 1)
        engine.execute(second)
        assertEquals(RunStatus.rejected, engine.reply(second, "a", approved = false))
        assertEquals(StepStatus.skipped, store.run(second)!!.step("g")!!.status)
    }

    @Test
    fun anAnswerIsCheckedAgainstItsFieldsTypes() = runBlocking {
        val flow = doc(
            mapOf("id" to "q", "kind" to "answer", "x" to 300, "config" to mapOf("fields" to listOf(
                mapOf("label" to "Sumă", "type" to "number"), mapOf("label" to "Urgent", "type" to "boolean"),
            ))),
            edges = listOf("t" to "q"),
        )
        val record = store.createWorkflow(flow)
        val run = engine.start(record.id, false, flow, 1)
        engine.execute(run)
        val refused = runCatching { engine.reply(run, "q", values = mapOf("suma" to "abc", "urgent" to "da")) }.exceptionOrNull()
        assertEquals("„Sumă” trebuie să fie un număr.", refused?.message)
        assertEquals(RunStatus.queued, engine.reply(run, "q", values = mapOf("Sumă" to "12,5", "urgent" to "da")))
        assertEquals(RunStatus.succeeded, engine.execute(run))
        assertEquals(mapOf("suma" to 12.5, "urgent" to true), store.run(run)!!.step("q")!!.data)
    }

    @Test
    fun aFailedStepEndsTheRunWithItsReason() = runBlocking {
        worker.reply = { throw StepFailed("Niciun model") }
        val flow = doc(mapOf("id" to "g", "kind" to "agent", "x" to 300, "config" to mapOf("task" to "x")), edges = listOf("t" to "g"))
        val record = store.createWorkflow(flow)
        val run = engine.start(record.id, false, flow, 1)
        assertEquals(RunStatus.failed, engine.execute(run))
        assertEquals("Agent: Niciun model", store.run(run)!!.error)
    }

    @Test
    fun savingAChangedShapeKeepsAVersionThatCanBeRestored() {
        val flow = starterFlow("Unu", task = "A")
        val record = store.createWorkflow(flow)
        store.saveWorkflow(record.id, flow.copy(viewport = FlowViewport(5f, 5f, 1f)))
        assertEquals(1, store.workflow(record.id)!!.version)
        store.saveWorkflow(record.id, flow.copy(name = "Doi"))
        assertEquals(listOf(2, 1), store.versions(record.id).map { it.version })
        assertTrue(store.versions(record.id).first().diff.renamed)
        assertEquals("Unu", store.restoreVersion(record.id, 1)!!.doc.name)
        assertEquals(3, store.workflow(record.id)!!.version)
    }
}
