package com.mobilefork.hermesagent.automations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

class FlowCoreTest {
    private val zone = ZoneId.of("Europe/Bucharest")

    @Test
    fun aDocumentAlwaysHasOneTriggerAndDropsLinksThatCannotBe() {
        val doc = normalizeFlow(
            mapOf(
                "name" to "Test",
                "nodes" to listOf(
                    mapOf("id" to "a", "kind" to "agent", "config" to mapOf("task" to "x", "timeout_min" to 999)),
                    mapOf("id" to "b", "kind" to "llm"),
                    mapOf("id" to "n", "kind" to "note"),
                    mapOf("id" to "z", "kind" to "unknown"),
                ),
                "edges" to listOf(
                    mapOf("source" to "a", "target" to "b"),
                    mapOf("source" to "b", "target" to "a"),
                    mapOf("source" to "a", "target" to "n"),
                    mapOf("source" to "a", "target" to "b"),
                ),
            ),
        )
        assertEquals(1, doc.nodes.count { it.kind == NodeKind.Trigger })
        assertEquals(listOf("a", "b", "n"), doc.nodes.filter { it.kind != NodeKind.Trigger }.map { it.id })
        assertEquals(240, doc.node("a")!!.int("timeout_min"))
        assertEquals(listOf("a" to "b"), doc.edges.map { it.source to it.target })
    }

    @Test
    fun aWorkflowExportedOnTheMacOpensOnThePhoneAndBack() {
        val mac = """{"format":"brain-workflow","version":1,"workflow":{"name":"Digest","nodes":[
            {"id":"t","kind":"trigger","x":0,"y":0,"config":{"type":"schedule","schedule":{"mode":"weekly","time":"08:30","weekday":2}}},
            {"id":"c","kind":"condition","x":340,"y":0,"config":{"rule":"count > 2"}},
            {"id":"o","kind":"output","x":680,"y":0,"config":{"channel":"notification","message":"{{input}}"}}],
            "edges":[{"id":"e1","source":"t","target":"c"},{"id":"e2","source":"c","target":"o","branch":"no"}]}}"""
        val doc = importFlow(mac)!!
        assertEquals("30 8 * * 3", Cron.expression(doc.trigger.schedule))
        assertEquals("no", doc.edges.last().branch)
        assertEquals(doc, importFlow(exportFlow(doc)))
        assertNull(importFlow("""{"hello": 1}"""))
    }

    @Test
    fun movingAStepIsNotANewVersionButChangingItIs() {
        val doc = starterFlow("A", task = "Do it")
        val moved = doc.updateNode(doc.steps.first().id) { it.copy(x = 999f) }
        assertTrue(sameFlow(doc, moved))
        val edited = doc.patchConfig(doc.steps.first().id, mapOf("task" to "Do more"))
        assertFalse(sameFlow(doc, edited))
        assertEquals(1, diffFlows(doc, edited).changed.size)
    }

    @Test
    fun rulesReadEnglishAndRomanianAndSayWhyTheyCannotBeRead() {
        val values = mapOf("prioritate" to "Ridicată", "număr" to 3, "tags" to listOf("a", "urgent"))
        assertTrue(FlowRules.evaluate("prioritate = ridicată și numar > 2", values))
        assertTrue(FlowRules.evaluate("not (numar < 1) or x", values))
        assertTrue(FlowRules.evaluate("tags conține urgent", values))
        assertFalse(FlowRules.evaluate("numar >= 10 && prioritate = ridicata", values))
        assertEquals("rule_paren", FlowRules.problem("(a = 1")?.code)
        assertEquals("rule_value", FlowRules.problem("a =")?.code)
        assertEquals("rule_empty", FlowRules.problem("  ")?.code)
        assertNull(FlowRules.problem("score > 0.5 and name contains \"Ana\""))
    }

    @Test
    fun templatesFillInStepsFieldsAndJsonAnswers() {
        val steps = mapOf("n2" to StepState("n2", StepStatus.succeeded, output = "```json\n{\"Scor\": 7}\n```", data = mapOf("Scor" to 7)))
        val values = FlowTemplates.context("{\"city\":\"Cluj\"}", steps, mapOf("type" to "manual"), "run_1", LocalDateTime.of(2026, 3, 4, 9, 5))
        assertEquals("Cluj · 7 · manual · 2026-03-04 09:05 · ", FlowTemplates.render("{{input.city}} · {{steps.n2.scor}} · {{trigger.type}} · {{date}} {{time}} · {{nothing.here}}", values))
        assertEquals(mapOf("Scor" to 7), FlowTemplates.dataMap(steps.getValue("n2").output))
        assertNull(FlowTemplates.data("{not json} and more"))
    }

    @Test
    fun cronFindsTheNextSlotAndRefusesOnesThatNeverCome() {
        val from = ZonedDateTime.of(2026, 1, 30, 10, 0, 0, 0, zone) // a Friday
        assertEquals(ZonedDateTime.of(2026, 2, 2, 9, 0, 0, 0, zone), Cron.next("0 9 * * 1-5", from))
        assertEquals(ZonedDateTime.of(2026, 1, 30, 10, 15, 0, 0, zone), Cron.next("*/15 * * * *", from))
        assertEquals(ZonedDateTime.of(2026, 3, 31, 8, 0, 0, 0, zone), Cron.next("0 8 31 * *", from.withMonth(3).withDayOfMonth(1)))
        assertEquals("cron_invalid", Cron.problem("0 9 30 2 *"))
        assertEquals("cron_invalid", Cron.problem("61 * * * *"))
        assertEquals("cron_missing", Cron.problem(""))
    }

    @Test
    fun routineSchedulesKeepTheirFormsAndComeRound() {
        assertEquals("every 2h", Cron.scheduleText("every 2 hours"))
        assertEquals("2026-05-01T07:30", Cron.scheduleText("2026-05-01T07:30"))
        assertEquals("", Cron.scheduleText("whenever"))
        val anchor = ZonedDateTime.of(2026, 1, 1, 8, 0, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals(anchor + 3 * 2 * 3_600_000L, Cron.nextRoutineRun("every 2h", anchor + 5 * 3_600_000L, anchor, zone))
        assertNull(Cron.nextRoutineRun("2025-01-01T09:00", anchor, anchor, zone))
        val weekly = RoutineTime("weekly", "07:45", weekday = 0)
        assertEquals("45 7 * * 0", weekly.schedule())
        assertEquals(weekly, RoutineTime.of(weekly.schedule()))
        assertEquals("custom", RoutineTime.of("0 */3 * * *").frequency)
    }

    @Test
    fun aPlanSkipsTheBranchNotTakenAndWaitsForEveryWayIn() {
        val doc = normalizeFlow(
            mapOf(
                "nodes" to listOf(
                    mapOf("id" to "t", "kind" to "trigger"),
                    mapOf("id" to "c", "kind" to "condition", "x" to 300),
                    mapOf("id" to "y", "kind" to "output", "x" to 600),
                    mapOf("id" to "n", "kind" to "output", "x" to 600, "y" to 200),
                    mapOf("id" to "j", "kind" to "output", "x" to 900),
                ),
                "edges" to listOf(
                    mapOf("source" to "t", "target" to "c"),
                    mapOf("source" to "c", "target" to "y", "branch" to "yes"),
                    mapOf("source" to "c", "target" to "n", "branch" to "no"),
                    mapOf("source" to "y", "target" to "j"),
                    mapOf("source" to "n", "target" to "j"),
                ),
            ),
        )
        val plan = FlowPlan(doc, "all", "t")
        val states = mutableMapOf(
            "t" to StepState("t", StepStatus.succeeded),
            "c" to StepState("c", StepStatus.succeeded, data = mapOf("branch" to "no")),
        )
        assertEquals(listOf("n") to listOf("y"), plan.next(states))
        states["y"] = StepState("y", StepStatus.skipped)
        assertEquals(listOf("n") to emptyList<String>(), plan.next(states))
        states["n"] = StepState("n", StepStatus.succeeded)
        assertEquals(listOf("j"), plan.next(states).first)
        assertEquals(setOf("c"), FlowPlan(doc, "step", "c").covered)
    }

    @Test
    fun theChatBarsAnswerBecomesACheckedRoutineOrWorkflow() {
        val request = AutomationAssist.Request("every weekday at 8 summarize news", agents = listOf("Ana"))
        val routine = AutomationAssist.outcome(
            """Sure: {"action":"create","reply":"Done.","routine":{"name":"News","task":"Summarize the news","schedule":"0 8 * * 1-5","agent":"Ana","deliver":["notification"],"conversation":"same"}}""",
            request, mapOf("ana" to "id-ana"),
        )
        assertEquals("id-ana", routine.routine!!.agentId)
        assertEquals("same", routine.routine!!.conversation)
        assertEquals("answer", AutomationAssist.outcome("""{"action":"create","routine":{"task":"x","schedule":"sometimes"}}""", request, emptyMap()).action)
        val flow = AutomationAssist.outcome(
            """{"action":"create","reply":"ok","workflow":{"name":"W","nodes":[{"id":"t","kind":"trigger"},{"id":"a","kind":"agent","config":{"task":"x"}}],"edges":[{"source":"t","target":"a"}]}}""",
            request, emptyMap(),
        ).workflow
        assertNotNull(flow)
        assertEquals(340f, flow!!.node("a")!!.x)
    }
}
