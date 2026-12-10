package com.mobilefork.hermesagent.goals

import android.content.Context
import androidx.annotation.DrawableRes
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.data.KanbanTask
import com.mobilefork.hermesagent.ui.i18n.AgentHubStrings
import com.mobilefork.hermesagent.ui.i18n.GoalCategoryWords
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** The parts of life a goal can belong to, in the order the page lists them. */
enum class GoalCategory(val key: String, @DrawableRes val iconRes: Int, val words: (AgentHubStrings) -> GoalCategoryWords) {
    Health("health", R.drawable.ic_goal_health, AgentHubStrings::goalHealth),
    Relationships("relationships", R.drawable.ic_goal_people, AgentHubStrings::goalRelationships),
    Finance("finance", R.drawable.ic_goal_finance, AgentHubStrings::goalFinance),
    Career("career", R.drawable.ic_goal_career, AgentHubStrings::goalCareer),
    Interests("interests", R.drawable.ic_set_palette, AgentHubStrings::goalInterests),
    Productivity("productivity", R.drawable.ic_goal_productivity, AgentHubStrings::goalProductivity),
    Other("other", R.drawable.ic_goal_other, AgentHubStrings::goalOther);

    companion object {
        fun fromKey(key: String?): GoalCategory = entries.firstOrNull { it.key == key?.trim()?.lowercase() } ?: Other
    }
}

data class GoalStep(val text: String, val done: Boolean = false)

data class Goal(
    val id: String,
    val category: GoalCategory,
    val title: String,
    val details: String = "",
    /** YYYY-MM-DD, or blank for no date. */
    val deadline: String = "",
    val steps: List<GoalStep> = emptyList(),
    val createdAtEpochMs: Long = 0L,
    /** When it was finished; 0 while it is being tracked. */
    val doneAtEpochMs: Long = 0L,
) {
    val isDone: Boolean get() = doneAtEpochMs > 0L
    val stepsDone: Int get() = steps.count { it.done }
}

/** The person's goals and their plans, kept on the phone. The goals page and the agent change the same list. */
object GoalStore {
    private const val PREFERENCES = "brain_goals"
    private const val KEY_GOALS = "goals"
    private const val KEY_BOARD_IMPORTED = "board_imported"
    const val MAX_STEPS = 20
    const val MAX_TITLE_CHARS = 120

    private val lock = Any()
    private var loaded = false
    private val _goals = MutableStateFlow<List<Goal>>(emptyList())

    /** Newest first. Empty until [load] ran once. */
    val goals: StateFlow<List<Goal>> = _goals.asStateFlow()

    fun load(context: Context): List<Goal> = synchronized(lock) {
        if (!loaded) {
            loaded = true
            _goals.value = parse(preferences(context).getString(KEY_GOALS, null))
        }
        _goals.value
    }

    fun add(context: Context, goal: Goal): Goal {
        val clean = goal.copy(
            id = goal.id.ifBlank { "g-" + UUID.randomUUID().toString().take(8) },
            title = goal.title.trim().take(MAX_TITLE_CHARS),
            createdAtEpochMs = goal.createdAtEpochMs.takeIf { it > 0 } ?: System.currentTimeMillis(),
            steps = goal.steps.take(MAX_STEPS),
        )
        require(clean.title.isNotBlank()) { "A goal needs a title" }
        change(context) { listOf(clean) + it }
        return clean
    }

    /** The goal after the change, or null when it is not there any more. */
    fun update(context: Context, id: String, transform: (Goal) -> Goal): Goal? {
        change(context) { goals -> goals.map { if (it.id == id) transform(it).copy(id = id) else it } }
        return _goals.value.firstOrNull { it.id == id }
    }

    fun delete(context: Context, id: String) = change(context) { goals -> goals.filterNot { it.id == id } }

    // The goals page used to show the agent's task board; what was on it comes along once.
    fun isBoardImported(context: Context): Boolean = preferences(context).getBoolean(KEY_BOARD_IMPORTED, false)

    fun importBoard(context: Context, tasks: List<KanbanTask>) = synchronized(lock) {
        if (isBoardImported(context)) return@synchronized
        change(context) { goals ->
            val known = goals.map { it.id }.toSet()
            goals + tasks.filter { it.status != "archived" && it.title.isNotBlank() && "board-${it.id}" !in known }.map(::goalOfTask)
        }
        preferences(context).edit().putBoolean(KEY_BOARD_IMPORTED, true).apply()
    }

    internal fun goalOfTask(task: KanbanTask): Goal {
        val created = task.createdAtEpochSec.coerceAtLeast(0L) * 1000L
        return Goal(
            id = "board-${task.id}",
            category = GoalCategory.Other,
            title = task.title.trim().take(MAX_TITLE_CHARS),
            details = task.body.trim(),
            createdAtEpochMs = created,
            doneAtEpochMs = if (task.status == "done") created.coerceAtLeast(1L) else 0L,
        )
    }

    private fun change(context: Context, transform: (List<Goal>) -> List<Goal>) = synchronized(lock) {
        val updated = transform(load(context))
        preferences(context).edit().putString(KEY_GOALS, serialize(updated)).apply()
        _goals.value = updated
    }

    private fun preferences(context: Context) = context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    internal fun serialize(goals: List<Goal>): String = JSONArray(goals.map { goal ->
        JSONObject()
            .put("id", goal.id)
            .put("category", goal.category.key)
            .put("title", goal.title)
            .put("details", goal.details)
            .put("deadline", goal.deadline)
            .put("steps", JSONArray(goal.steps.map { JSONObject().put("text", it.text).put("done", it.done) }))
            .put("created", goal.createdAtEpochMs)
            .put("finished", goal.doneAtEpochMs)
    }).toString()

    internal fun parse(raw: String?): List<Goal> {
        val array = raw?.let { runCatching { JSONArray(it) }.getOrNull() } ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val steps = item.optJSONArray("steps") ?: JSONArray()
            Goal(
                id = item.optString("id"),
                category = GoalCategory.fromKey(item.optString("category")),
                title = item.optString("title"),
                details = item.optString("details"),
                deadline = item.optString("deadline"),
                steps = (0 until steps.length()).mapNotNull { i ->
                    steps.optJSONObject(i)?.let { GoalStep(it.optString("text"), it.optBoolean("done")) }?.takeIf { it.text.isNotBlank() }
                },
                createdAtEpochMs = item.optLong("created"),
                doneAtEpochMs = item.optLong("finished"),
            ).takeIf { it.id.isNotBlank() && it.title.isNotBlank() }
        }
    }

    /** For tests: forget what is in memory, so the next [load] reads storage again. */
    internal fun resetForTest() = synchronized(lock) {
        loaded = false
        _goals.value = emptyList()
    }
}
