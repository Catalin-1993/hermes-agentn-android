package com.mobilefork.hermesagent.teach

import android.content.Context
import com.mobilefork.hermesagent.automations.Routine
import com.mobilefork.hermesagent.automations.RoutineTime
import com.mobilefork.hermesagent.browser.browserPressKind
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** A task the person showed once in the browser: what they did, and the plan the agent made of it. */
data class TaughtTask(
    val id: String = "",
    val name: String = "",
    val goal: String = "",
    /** What the agent will do, in plain words. */
    val plan: List<String> = emptyList(),
    /** What it tells the person at the end. */
    val result: String = "",
    /** The steps, by their number from 1, that are different on another day, and what to put there. */
    val changes: Map<Int, String> = emptyMap(),
    val steps: List<TeachStep> = emptyList(),
    /** The person let it press what they pressed, without a card for each one. */
    val mayPress: Boolean = false,
    /** Kept as a skill to ask for, not only for a routine. */
    val learned: Boolean = false,
    val createdAt: Long = 0L,
) {
    /** The buttons they pressed that send something, by site and name. Payments and deletions are never among them. */
    val presses: List<Pair<String, String>>
        get() = steps.filter { it.act == TeachAct.Click || (it.act == TeachAct.Press && !it.search) }
            .filter { browserPressKind(it.label, it.submits || it.act == TeachAct.Press) == "run" }
            .map { siteOf(it.url) to it.label.ifBlank { SUBMIT } }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name).put("goal", goal).put("plan", JSONArray(plan)).put("result", result)
        .put("changes", JSONObject().also { all -> changes.forEach { (step, what) -> all.put(step.toString(), what) } })
        .put("steps", steps.stepsJson()).put("mayPress", mayPress).put("learned", learned).put("createdAt", createdAt)

    /** What the person reads as the routine's task, and may reword. */
    fun words(note: String = ""): String = buildString {
        if (goal.isNotBlank()) appendLine(goal).appendLine()
        plan.forEachIndexed { index, step -> appendLine("${index + 1}. $step") }
        if (result.isNotBlank()) appendLine().appendLine(result)
        if (note.isNotBlank()) appendLine().appendLine(note.trim())
    }.trim()

    /** The routine that does it, proposed for every morning, so it can be saved as it is. */
    fun asRoutine(note: String = ""): Routine =
        Routine(id = "", name = name, task = words(note), schedule = RoutineTime().schedule(), template = Routine.TAUGHT, shownTask = id)

    /** How the agent does it by itself, when it is asked to in a conversation. */
    fun guide(note: String = ""): String = buildString {
        appendLine("The person showed this once in the app's browser. Do it for them from start to finish:")
        append("1. Call brain_browser with action play and task \"$id\". It does the steps they showed on the live page and answers with the page it ended on.")
        if (changes.isNotEmpty()) append(" These steps change from run to run, so send them in values: " + changes.entries.joinToString("; ") { (step, what) -> "\"$step\" = $what" } + ".")
        appendLine()
        appendLine("2. If it stops early it says at which step and why. Do that step yourself on the page (read, click, type, open), then call play again with from set to the step after it.")
        appendLine("3. Read the page it ended on, scrolling if you need more, and tell the person${if (result.isBlank()) " the result in a sentence or two" else ": $result"}")
        appendLine("Use ask_person only for a sign-in, a code, a captcha or a payment. If their words differ from the steps, their words win.")
        if (note.isNotBlank()) appendLine("They added: ${note.trim()}")
        appendLine()
        appendLine("What they showed:")
        steps.forEachIndexed { index, step -> appendLine("${index + 1}. ${step.describe()}") }
    }.trim()

    companion object {
        /** What a button without a name is called on the card that asks about it. */
        const val SUBMIT = "Submit"

        fun fromJson(o: JSONObject): TaughtTask = TaughtTask(
            id = o.optString("id"), name = o.optString("name"), goal = o.optString("goal"),
            plan = o.optJSONArray("plan").let { all -> (0 until (all?.length() ?: 0)).map { all!!.optString(it) } },
            result = o.optString("result"),
            changes = o.optJSONObject("changes")?.let { all -> all.keys().asSequence().mapNotNull { key -> key.toIntOrNull()?.let { it to all.optString(key) } }.toMap().toSortedMap() }.orEmpty(),
            steps = stepsFrom(o.optJSONArray("steps")), mayPress = o.optBoolean("mayPress"), learned = o.optBoolean("learned"), createdAt = o.optLong("createdAt"),
        )
    }
}

/** The tasks that were shown, kept on the phone, and the one that is being done right now. */
object TaughtTasks {
    private const val PREFERENCES = "hermes_taught_tasks"

    /** The form of its routine may still be open, also after the phone closed the app in the background. */
    private const val KEPT_UNUSED_MS = 24 * 60 * 60_000L

    private fun kept(context: Context) = context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    fun save(context: Context, task: TaughtTask): TaughtTask {
        val stored = task.copy(id = task.id.ifBlank { "shown-" + UUID.randomUUID().toString().take(8) }, createdAt = task.createdAt.takeIf { it > 0 } ?: System.currentTimeMillis())
        kept(context).edit().putString(stored.id, stored.toJson().toString()).commit()
        return stored
    }

    fun get(context: Context, id: String): TaughtTask? =
        kept(context).getString(id, null)?.let { text -> runCatching { TaughtTask.fromJson(JSONObject(text)) }.getOrNull() }

    fun all(context: Context): List<TaughtTask> =
        kept(context).all.keys.mapNotNull { get(context, it) }.sortedByDescending { it.createdAt }

    fun delete(context: Context, id: String) {
        if (id.isNotBlank()) kept(context).edit().remove(id).apply()
    }

    /** Lets go of old recordings whose routine was never made; [used] are the ones routines still do. */
    fun tidy(context: Context, used: Set<String>, now: Long = System.currentTimeMillis()) =
        all(context).filter { !it.learned && it.id !in used && now - it.createdAt > KEPT_UNUSED_MS }.forEach { delete(context, it.id) }

    // There is one browser, so the tasks shown in it are done one after the other.
    private val browser = Mutex()
    private val allowed = mutableListOf<Pair<String, String>>()

    /** Runs [work] with the presses the person allowed for [task], each as often as they showed it. */
    suspend fun <T> doing(task: TaughtTask, work: suspend () -> T): T = browser.withLock {
        synchronized(allowed) { allowed.clear(); if (task.mayPress) allowed += task.presses }
        try {
            work()
        } finally {
            synchronized(allowed) { allowed.clear() }
        }
    }

    /** True once for every press the person allowed the task that is being done. */
    internal fun mayPress(site: String, label: String): Boolean =
        synchronized(allowed) { allowed.remove(site to label.ifBlank { TaughtTask.SUBMIT }) }
}
