package com.mobilefork.hermesagent.goals

import android.content.Context
import com.mobilefork.hermesagent.HermesApplication
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale

/** What the agent can do with the person's goals: list, read, create, update (the plan included) and delete. */
internal class GoalAgentTools(private val context: Context) {

    fun run(args: JSONObject): JSONObject = runCatching {
        when (val action = args.optString("action").trim().lowercase()) {
            "list" -> {
                val goals = GoalStore.load(context)
                JSONObject().put("count", goals.size).put("goals", JSONArray(goals.map(::describe)))
            }
            "read" -> describe(find(args))
            "create" -> {
                val title = titleOf(args)
                describe(
                    GoalStore.add(
                        context,
                        Goal(
                            id = "",
                            category = GoalCategory.fromKey(args.optString("category")),
                            title = title,
                            details = args.optString("details").trim(),
                            deadline = dateOf(args),
                            steps = parseGoalSteps(args.optString("steps")),
                        ),
                    ),
                )
            }
            "update" -> {
                val goal = find(args)
                val deadline = if (args.has("deadline")) dateOf(args) else goal.deadline
                val changed = GoalStore.update(context, goal.id) { now ->
                    now.copy(
                        title = args.optString("title").trim().take(GoalStore.MAX_TITLE_CHARS).ifBlank { now.title },
                        category = if (args.has("category")) GoalCategory.fromKey(args.optString("category")) else now.category,
                        details = if (args.has("details")) args.optString("details").trim() else now.details,
                        deadline = deadline,
                        steps = if (args.has("steps")) parseGoalSteps(args.optString("steps")) else now.steps,
                        doneAtEpochMs = when {
                            !args.has("done") -> now.doneAtEpochMs
                            args.optBoolean("done") -> now.doneAtEpochMs.takeIf { it > 0 } ?: System.currentTimeMillis()
                            else -> 0L
                        },
                    )
                }
                describe(requireNotNull(changed) { "That goal is not there any more." })
            }
            "delete" -> {
                val goal = find(args)
                GoalStore.delete(context, goal.id)
                JSONObject().put("deleted", goal.id).put("title", goal.title)
            }
            else -> throw IllegalArgumentException("Unknown action '$action'. Use list, read, create, update or delete.")
        }
    }.getOrElse { JSONObject().put("error", it.message ?: it.javaClass.simpleName) }

    /** Whether a change can be made at all, looked at before the person is asked. */
    fun check(args: JSONObject): JSONObject = runCatching {
        when (args.optString("action").trim().lowercase()) {
            "create" -> { titleOf(args); dateOf(args) }
            "update" -> { find(args); dateOf(args) }
            "delete" -> find(args)
        }
        JSONObject()
    }.getOrElse { JSONObject().put("error", it.message ?: it.javaClass.simpleName) }

    private fun titleOf(args: JSONObject): String =
        args.optString("title").trim().also { require(it.isNotEmpty()) { "A title is required to create a goal." } }

    private fun find(args: JSONObject): Goal {
        val id = args.optString("id").trim()
        val title = args.optString("title").trim()
        val goals = GoalStore.load(context)
        return goals.firstOrNull { it.id == id }
            ?: goals.firstOrNull { id.isEmpty() && title.isNotEmpty() && it.title.equals(title, ignoreCase = true) }
            ?: throw IllegalArgumentException("No goal with that id. List the goals to find it.")
    }

    private fun dateOf(args: JSONObject): String {
        val text = args.optString("deadline").trim()
        if (text.isEmpty()) return ""
        val format = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }
        require(Regex("\\d{4}-\\d{2}-\\d{2}").matches(text) && runCatching { format.parse(text) }.getOrNull() != null) {
            "deadline must be a date like 2026-12-31."
        }
        return text
    }

    private fun describe(goal: Goal): JSONObject = JSONObject()
        .put("id", goal.id)
        .put("category", goal.category.key)
        .put("title", goal.title)
        .put("details", goal.details)
        .put("deadline", goal.deadline)
        .put("done", goal.isDone)
        .put("steps", goal.steps.joinToString("\n") { (if (it.done) "[x] " else "[ ] ") + it.text })
}

/** One step per line; "[x]" in front marks a finished one. List marks and numbers in front are dropped. */
internal fun parseGoalSteps(text: String): List<GoalStep> = text.lines().mapNotNull { line ->
    val match = STEP_LINE.matchEntire(line.trim()) ?: return@mapNotNull null
    val words = match.groupValues[2].trim()
    if (words.isEmpty()) null else GoalStep(words, done = match.groupValues[1].equals("x", ignoreCase = true))
}.take(GoalStore.MAX_STEPS)

private val STEP_LINE = Regex("(?:(?:[-*•]|\\d+[.)])\\s+)?(?:\\[([ xX]?)]\\s*)?(.*)")

/** What the agent's Python tool calls into. */
object GoalAgentBridge {
    @JvmStatic
    fun goalsJson(argsJson: String): String {
        val args = runCatching { JSONObject(argsJson) }.getOrNull()
            ?: return JSONObject().put("error", "The tool's arguments were not valid JSON.").toString()
        return GoalAgentTools(HermesApplication.instance.applicationContext).run(args).toString()
    }
}
