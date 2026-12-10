package com.mobilefork.hermesagent.goals

import com.mobilefork.hermesagent.data.KanbanTask
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GoalStoreTest {
    private val context = RuntimeEnvironment.getApplication()

    @After
    fun forget() = GoalStore.resetForTest()

    private fun tool(vararg args: Pair<String, Any>) = GoalAgentTools(context).run(JSONObject(args.toMap()))

    @Test
    fun aGoalWithItsPlanIsStillThereAfterARestart() {
        val goal = GoalStore.add(
            context,
            Goal(id = "", category = GoalCategory.Health, title = " Run 5 km ", deadline = "2026-12-31", steps = listOf(GoalStep("Buy shoes", true), GoalStep("Run 1 km"))),
        )
        GoalStore.resetForTest()
        val loaded = GoalStore.load(context).single()
        assertEquals(goal, loaded)
        assertEquals("Run 5 km", loaded.title)
        assertEquals(1, loaded.stepsDone)
    }

    @Test
    fun theAgentWritesAPlanAndKeepsWhatItDoesNotMention() {
        val id = tool("action" to "create", "title" to "Save money", "category" to "finance").getString("id")
        val planned = tool("action" to "update", "id" to id, "steps" to "1. [x] List my costs\n- [ ] Open an account\n\n3) Save 10% a month")
        assertEquals("[x] List my costs\n[ ] Open an account\n[ ] Save 10% a month", planned.getString("steps"))
        assertEquals("finance", planned.getString("category"))
        val finished = tool("action" to "update", "id" to id, "done" to true)
        assertTrue(finished.getBoolean("done"))
        assertEquals(planned.getString("steps"), finished.getString("steps"))
        assertTrue(tool("action" to "update", "id" to id, "deadline" to "31.12.2026").has("error"))
        assertTrue(tool("action" to "read", "id" to "nope").has("error"))
        tool("action" to "delete", "id" to id)
        assertEquals(0, tool("action" to "list").getInt("count"))
    }

    @Test
    fun aStepKeepsTheNumberItStartsWith() {
        assertEquals(listOf("5 km on Sunday", "1.5 l of water a day"), parseGoalSteps("5 km on Sunday\n1.5 l of water a day").map { it.text })
    }

    @Test
    fun tasksOfTheOldBoardComeOverOnce() {
        fun task(id: String, status: String) = KanbanTask(id, "Task $id", "body", "", status, 0, "", 1_700_000_000L)
        GoalStore.importBoard(context, listOf(task("a", "ready"), task("b", "done"), task("c", "archived")))
        assertEquals(listOf("Task a", "Task b"), GoalStore.load(context).map { it.title })
        assertEquals(listOf(false, true), GoalStore.load(context).map { it.isDone })
        GoalStore.delete(context, "board-a")
        GoalStore.importBoard(context, listOf(task("a", "ready")))
        assertFalse("a deleted goal does not come back", GoalStore.load(context).any { it.title == "Task a" })
    }
}
