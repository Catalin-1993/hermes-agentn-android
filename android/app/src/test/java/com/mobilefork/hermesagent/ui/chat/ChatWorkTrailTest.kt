package com.mobilefork.hermesagent.ui.chat

import com.mobilefork.hermesagent.ui.i18n.shellStringsFor
import com.mobilefork.hermesagent.ui.i18n.workStageStringsFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ChatWorkTrailTest {
    private val shell = shellStringsFor("ro")
    private val stages = workStageStringsFor("ro")
    private val call = AgentEventType.ToolCall.persistedRole
    private val result = AgentEventType.ToolResult.persistedRole

    private fun message(role: String, content: String, id: String, at: Long) =
        ChatUiMessage(id = id, role = role, content = content, createdAtEpochMs = at)

    @Test
    fun theLiveLineFollowsTheStepInHandAndEachReplyKeepsItsOwnTimedSteps() {
        val earlier = listOf(
            message("user", "first question", "u1", 0L),
            message(call, "web_search\n{\"query\":\"x\"}", "c1", 1_000L),
            message(result, "web_search result\nfound", "r1", 3_400L),
            message("assistant", "first answer", "a1", 4_000L),
            message("user", "second question", "u2", 10_000L),
            message(call, "terminal\n{\"command\":\"ls\"}", "c2", 11_000L),
        )
        val running = workStepsByReply(earlier + message("assistant", "", "a2", 10_500L))
        // The first reply keeps its finished search, with the time it took.
        assertEquals(listOf("web_search"), running.getValue("a1").map { it.tool })
        assertEquals(2_400L, running.getValue("a1").single().durationMs)
        // While the command runs, the live line names it; the step has no length yet.
        val live = running.getValue("a2")
        assertEquals(shell.extra.stepTerminal, liveWorkLabel(live, shell, stages))
        assertEquals(null, live.single().durationMs)

        // Its result comes back failed: the step ends, keeps the failure, and the line goes back to thinking.
        val finished = workStepsByReply(
            earlier + message(result, "terminal failed\n{\"exit_code\":2}", "r2", 12_500L) +
                message("assistant", "", "a2", 10_500L),
        ).getValue("a2")
        assertFalse(finished.single().running)
        assertTrue(finished.single().failed)
        assertEquals(1_500L, finished.single().durationMs)
        assertEquals(shell.extra.stepThinking, liveWorkLabel(finished, shell, stages))
    }

    @Test
    fun stepsInARowWithTheSameLabelGroupButAFailureStandsAloneAndTheSummaryCountsThem() {
        fun step(id: String, tool: String, failed: Boolean = false) =
            ChatWorkStep(id, tool, "{}", running = false, failed = failed)
        val steps = listOf(
            step("1", "terminal"),
            step("2", "terminal"),
            step("3", "terminal", failed = true),
            step("4", "web_search"),
            step("5", "todo_list"),
            step("6", "brain_calendar"),
        )
        val groups = groupWorkSteps(steps) { workStepLabel(it, shell, stages) }
        assertEquals(listOf(2, 1, 1, 1), groups.map { it.steps.size })
        assertEquals(listOf(false, true, false, false), groups.map { it.failed })
        // The plan's own calls are drawn as the plan, never as a step.
        assertFalse(groups.any { group -> group.steps.any(::isPlanStep) })
        assertEquals(
            "A rulat 3 comenzi, a căutat pe web, a folosit un instrument",
            workSummary(steps, shell.extra),
        )
    }

    @Test
    fun theFaceWorksOnWhatTheStepIs() {
        fun task(tool: String) = workStepKind(ChatWorkStep("x", tool, "{}", running = true)).task()
        assertEquals(com.mobilefork.hermesagent.ui.agents.AgentTask.Searching, task("web_search"))
        assertEquals(com.mobilefork.hermesagent.ui.agents.AgentTask.Typing, task("terminal"))
        assertEquals(com.mobilefork.hermesagent.ui.agents.AgentTask.Reading, task("read_file"))
        assertEquals(com.mobilefork.hermesagent.ui.agents.AgentTask.Phone, task("android_system_tool"))
    }
}
