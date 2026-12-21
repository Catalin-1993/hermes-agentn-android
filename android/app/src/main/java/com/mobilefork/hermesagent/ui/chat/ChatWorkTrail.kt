package com.mobilefork.hermesagent.ui.chat

import com.mobilefork.hermesagent.ui.agents.AgentTask
import com.mobilefork.hermesagent.ui.i18n.ShellExtraStrings
import com.mobilefork.hermesagent.ui.i18n.ShellStrings
import com.mobilefork.hermesagent.ui.i18n.WorkStageStrings
import java.util.Locale

/** What a step is, for its icon in the steps list and for the turn's summary. */
internal enum class WorkStepKind { Thinking, Terminal, WebSearch, Browse, ReadFile, WriteFile, Memory, Phone, Skill, Delegate, Schedule, Plan, Library, Calendar, Tool }

/** Tool-name prefixes in the order they are looked for; the first that matches decides. */
private val WORK_STEP_KINDS: List<Pair<String, WorkStepKind>> = listOf(
    "todo" to WorkStepKind.Plan,
    "terminal" to WorkStepKind.Terminal,
    "shell" to WorkStepKind.Terminal,
    "mcp_run_in_proot" to WorkStepKind.Terminal,
    "mcp_send_terminal_input" to WorkStepKind.Terminal,
    "linux_" to WorkStepKind.Terminal,
    "proot" to WorkStepKind.Terminal,
    "file_write" to WorkStepKind.WriteFile,
    "write_file" to WorkStepKind.WriteFile,
    "patch" to WorkStepKind.WriteFile,
    "read_file" to WorkStepKind.ReadFile,
    "file_read" to WorkStepKind.ReadFile,
    "search_files" to WorkStepKind.ReadFile,
    "web_search" to WorkStepKind.WebSearch,
    "web_" to WorkStepKind.Browse,
    "browser" to WorkStepKind.Browse,
    "brain_browser" to WorkStepKind.Browse,
    "brain_library" to WorkStepKind.Library,
    "brain_calendar" to WorkStepKind.Calendar,
    "android_" to WorkStepKind.Phone,
    "open_gui" to WorkStepKind.Phone,
    "Native action" to WorkStepKind.Phone,
    "hy_memory" to WorkStepKind.Memory,
    "memory" to WorkStepKind.Memory,
    "session_search" to WorkStepKind.Memory,
    "skill" to WorkStepKind.Skill,
    "delegate" to WorkStepKind.Delegate,
    "schedule_" to WorkStepKind.Schedule,
    "list_tasks" to WorkStepKind.Schedule,
    "cancel_task" to WorkStepKind.Schedule,
)

internal fun workStepKind(step: ChatWorkStep): WorkStepKind {
    if (step.tool.isBlank()) return WorkStepKind.Thinking
    return WORK_STEP_KINDS.firstOrNull { (prefix, _) -> step.tool.startsWith(prefix, ignoreCase = true) }?.second
        ?: WorkStepKind.Tool
}

/** What a face does while a step of this kind runs. */
internal fun WorkStepKind.task(): AgentTask = when (this) {
    WorkStepKind.WebSearch, WorkStepKind.Browse -> AgentTask.Searching
    WorkStepKind.ReadFile, WorkStepKind.Library, WorkStepKind.Skill -> AgentTask.Reading
    WorkStepKind.Terminal, WorkStepKind.WriteFile -> AgentTask.Typing
    WorkStepKind.Phone -> AgentTask.Phone
    WorkStepKind.Memory -> AgentTask.Recalling
    WorkStepKind.Plan, WorkStepKind.Schedule, WorkStepKind.Calendar, WorkStepKind.Delegate -> AgentTask.Planning
    WorkStepKind.Thinking, WorkStepKind.Tool -> AgentTask.General
}

/** Steps in a row that read the same (three web searches, five commands), shown as one line of the list. */
internal data class WorkStepGroup(val kind: WorkStepKind, val label: String, val steps: List<ChatWorkStep>) {
    val id: String get() = steps.first().id
    val running: Boolean get() = steps.any { it.running }
    val failed: Boolean get() = steps.any { it.failed }
    /** The time all its finished steps took together; null while none has a known length. */
    val durationMs: Long? get() = steps.mapNotNull { it.durationMs }.takeIf { it.isNotEmpty() }?.sum()
}

/**
 * The steps as the list shows them: the plan's own calls left out (the plan is drawn apart), and steps
 * in a row with the same label joined into one group. A failed step is never hidden inside a group of
 * successes: it ends the group it would have joined and stands on its own.
 */
internal fun groupWorkSteps(steps: List<ChatWorkStep>, labelOf: (ChatWorkStep) -> String): List<WorkStepGroup> {
    val groups = mutableListOf<WorkStepGroup>()
    for (step in steps) {
        if (isPlanStep(step)) continue
        val kind = workStepKind(step)
        val label = labelOf(step)
        val last = groups.lastOrNull()
        val joins = last != null && last.label == label && last.kind == kind &&
            kind != WorkStepKind.Thinking && !step.failed && !last.failed
        if (joins) {
            groups[groups.lastIndex] = last!!.copy(steps = last.steps + step)
        } else {
            groups += WorkStepGroup(kind, label, listOf(step))
        }
    }
    return groups
}

/**
 * The words on the live line while the agent works: the step it is on, or that it is thinking between
 * steps. [shown] is what has been paced onto the screen so far.
 */
internal fun liveWorkLabel(shown: List<ChatWorkStep>, shell: ShellStrings, stages: WorkStageStrings): String {
    val latest = shown.lastOrNull() ?: return shell.extra.stepThinking
    return if (latest.running) workStepLabel(latest, shell, stages) else shell.extra.stepThinking
}

/**
 * The turn told in one line once it is over: "Ran 5 commands, used a tool". Thinking alone is not
 * counted; a turn of only thinking falls back to the number of steps.
 */
internal fun workSummary(steps: List<ChatWorkStep>, extra: ShellExtraStrings): String {
    val counted = steps.filterNot(::isPlanStep).map(::workStepKind).filter { it != WorkStepKind.Thinking }
    if (counted.isEmpty()) return extra.stepsCount(steps.size).replaceFirstChar { it.uppercase() }
    val commands = counted.count { it == WorkStepKind.Terminal }
    val searches = counted.count { it == WorkStepKind.WebSearch }
    val reads = counted.count { it == WorkStepKind.ReadFile }
    val writes = counted.count { it == WorkStepKind.WriteFile }
    val others = counted.size - commands - searches - reads - writes
    val parts = buildList {
        if (commands > 0) add(extra.stepsSummaryCommands(commands))
        if (searches > 0) add(extra.stepsSummarySearches(searches))
        if (reads > 0) add(extra.stepsSummaryFilesRead(reads))
        if (writes > 0) add(extra.stepsSummaryFilesWritten(writes))
        if (others > 0) add(extra.stepsSummaryTools(others))
    }
    return parts.joinToString(", ").replaceFirstChar { it.uppercase() }
}

/** A step's length, quietly: "840 ms", "2.4 s" (or "2,4 s"), "1 min 5 s". */
internal fun formatStepDuration(millis: Long, decimalComma: Boolean): String {
    val ms = millis.coerceAtLeast(0L)
    return when {
        ms < 1_000L -> "$ms ms"
        ms < 60_000L -> String.format(Locale.ROOT, "%.1f s", ms / 1_000.0).let { if (decimalComma) it.replace('.', ',') else it }
        else -> {
            val seconds = ms / 1_000L
            if (seconds % 60L == 0L) "${seconds / 60L} min" else "${seconds / 60L} min ${seconds % 60L} s"
        }
    }
}

/** Long text cut where a person would expect it: whole lines, then a count of what was left out. */
internal data class TrimmedText(val text: String, val hiddenChars: Int)

internal fun trimStepText(text: String, maxChars: Int = 1_600, maxLines: Int = 40): TrimmedText {
    val clean = text.trim()
    var kept = clean.lineSequence().take(maxLines).joinToString("\n")
    if (kept.length > maxChars) {
        val cut = kept.lastIndexOf('\n', maxChars).takeIf { it > maxChars / 2 } ?: maxChars
        kept = kept.take(cut)
    }
    kept = kept.trimEnd()
    return TrimmedText(kept, (clean.length - kept.length).coerceAtLeast(0))
}

/** A step's arguments made readable: JSON shown as "key: value" lines, a terminal command as itself. */
internal fun readableStepInput(step: ChatWorkStep): String {
    val text = step.detail.trim()
    if (!text.startsWith("{")) return text
    val json = runCatching { org.json.JSONObject(text) }.getOrNull() ?: return text
    if (workStepKind(step) == WorkStepKind.Terminal) {
        json.optString("command").takeIf { it.isNotBlank() }?.let { return it }
    }
    return json.keys().asSequence().joinToString("\n") { key ->
        val value = json.opt(key)
        "$key: ${if (value is String) value else value.toString()}"
    }
}

/** A tool's answer made readable: pretty JSON for objects, the text as it came otherwise. */
internal fun readableStepResult(result: String): String {
    val text = result.trim()
    if (text.startsWith("{")) {
        runCatching { org.json.JSONObject(text) }.getOrNull()?.let { json ->
            // A terminal's answer is mostly its output; show that first when it is there.
            val output = json.optString("output").ifBlank { json.optString("stdout") }
            if (output.isNotBlank()) {
                val error = json.optString("stderr").ifBlank { json.optString("error") }
                return listOf(output.trimEnd(), error.trim()).filter { it.isNotBlank() }.joinToString("\n\n")
            }
            return json.toString(2)
        }
    }
    return text
}
