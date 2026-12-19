package com.mobilefork.hermesagent.ui.chat

import com.mobilefork.hermesagent.ui.i18n.ShellExtraStrings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.data.AgentProfile
import com.mobilefork.hermesagent.ui.agents.AgentAvatar
import com.mobilefork.hermesagent.ui.i18n.LocalShellStrings
import com.mobilefork.hermesagent.ui.i18n.ShellStrings
import com.mobilefork.hermesagent.ui.i18n.WorkStageStrings
import com.mobilefork.hermesagent.ui.i18n.workStageStringsFor
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.hermesGlassSurface

/** The room kept under the header for the work line, so nothing moves when it appears. */
internal val ChatWorkLineHeight = 36.dp

internal data class ChatWorkStep(
    val id: String,
    /** The tool's own name; blank for the agent's reasoning. */
    val tool: String,
    val detail: String,
    val running: Boolean,
    /** What the tool answered, once it has; the plan reads its list from here. */
    val result: String = "",
    /** When the step began and ended, from its messages; 0 when unknown. */
    val startedAtMs: Long = 0L,
    val endedAtMs: Long = 0L,
    /** The tool reported that it did not succeed. */
    val failed: Boolean = false,
) {
    /** How long the step took, once it is over and both ends are known. */
    val durationMs: Long?
        get() = if (!running && startedAtMs > 0L && endedAtMs >= startedAtMs) endedAtMs - startedAtMs else null
}

/** The suffix a failed tool's result carries in its title (see [toTimelineEvent]). */
internal const val FAILED_STEP_SUFFIX = " failed"

/** What the agent did since the person's last message: each tool call joined to its result. */
internal fun workStepsOfLastTurn(messages: List<ChatUiMessage>): List<ChatWorkStep> =
    workStepsOf(messages.subList(messages.indexOfLast { it.role == "user" } + 1, messages.size))

/**
 * The steps of each finished or running turn, keyed by the reply they lead to (the last answer of the
 * turn). A turn without steps has no entry.
 */
internal fun workStepsByReply(messages: List<ChatUiMessage>): Map<String, List<ChatWorkStep>> {
    val byReply = mutableMapOf<String, List<ChatWorkStep>>()
    var start = 0
    fun close(end: Int) {
        if (end <= start) return
        val turn = messages.subList(start, end)
        val reply = turn.lastOrNull { it.eventType == AgentEventType.FinalAnswer } ?: return
        val steps = workStepsOf(turn)
        if (steps.isNotEmpty()) byReply[reply.id] = steps
    }
    messages.forEachIndexed { index, message ->
        if (message.role == "user") {
            close(index)
            start = index + 1
        }
    }
    close(messages.size)
    return byReply
}

/** One turn's messages read as steps. A step ends when its result comes; a thought ends when the next event does. */
internal fun workStepsOf(turn: List<ChatUiMessage>): List<ChatWorkStep> {
    val steps = mutableListOf<ChatWorkStep>()
    fun closeOpenThought(at: Long) {
        val last = steps.lastOrNull() ?: return
        if (last.tool.isBlank() && last.endedAtMs == 0L) steps[steps.lastIndex] = last.copy(endedAtMs = at)
    }
    for (message in turn) {
        val title = message.content.substringBefore('\n').trim()
        val body = message.content.substringAfter('\n', "").trim()
        val at = message.createdAtEpochMs
        when (message.eventType) {
            AgentEventType.Thought -> {
                val previous = steps.lastOrNull()
                if (previous != null && previous.tool.isBlank()) {
                    steps[steps.lastIndex] = previous.copy(detail = body)
                } else {
                    steps += ChatWorkStep(message.id, "", body, running = false, startedAtMs = at)
                }
            }
            AgentEventType.ToolCall -> {
                closeOpenThought(at)
                steps += ChatWorkStep(message.id, title, body, running = true, startedAtMs = at)
            }
            AgentEventType.ToolResult, AgentEventType.FileAccess, AgentEventType.ProcessLog -> {
                closeOpenThought(at)
                val failedTitle = title.endsWith(FAILED_STEP_SUFFIX)
                val name = title.removeSuffix(FAILED_STEP_SUFFIX).removeSuffix(" result").trim()
                val failed = failedTitle || workResultFailed(title, body)
                val index = steps.indexOfLast { it.running && it.tool == name }
                    .takeIf { it >= 0 }
                    ?: steps.indexOfLast { it.running }
                if (index >= 0) {
                    val call = steps[index]
                    steps[index] = call.copy(
                        running = false,
                        detail = call.detail.ifBlank { body },
                        result = body,
                        endedAtMs = at,
                        failed = failed,
                    )
                } else {
                    steps += ChatWorkStep(message.id, name, body, running = false, startedAtMs = at, endedAtMs = at, failed = failed)
                }
            }
            AgentEventType.FinalAnswer -> if (message.content.isNotBlank()) closeOpenThought(at)
            else -> Unit
        }
    }
    return steps
}

/** A tool's answer that says it did not succeed: a blocked action, or JSON that reports an error. */
internal fun workResultFailed(title: String, body: String): Boolean {
    if (title.startsWith("Blocked ", ignoreCase = true)) return true
    val text = body.trim()
    if (!text.startsWith("{")) return false
    val json = runCatching { org.json.JSONObject(text) }.getOrNull() ?: return false
    if (json.has("success") && !json.optBoolean("success", true)) return true
    if (json.has("ok") && !json.optBoolean("ok", true)) return true
    val error = json.opt("error")
    if (error != null && error != org.json.JSONObject.NULL && error.toString().isNotBlank() && error != false) return true
    return json.has("exit_code") && json.optInt("exit_code", 0) != 0
}


/** One line of the agent's plan, as it wrote it with its to-do tool. */
internal enum class PlanState { Pending, Active, Done, Cancelled }

internal data class PlanItem(val text: String, val state: PlanState)

internal data class WorkPlan(val items: List<PlanItem>) {
    /** Cancelled items no longer count towards the whole. */
    val total: Int get() = items.count { it.state != PlanState.Cancelled }
    val done: Int get() = items.count { it.state == PlanState.Done }
    val current: PlanItem? get() = items.firstOrNull { it.state == PlanState.Active } ?: items.firstOrNull { it.state == PlanState.Pending }
    val fraction: Float get() = if (total == 0) 0f else done.toFloat() / total
}

/** The agent's to-do tool: it keeps the plan, so its calls are drawn as the plan and not as activity. */
internal fun isPlanStep(step: ChatWorkStep): Boolean = step.tool.removeSuffix("_tool").equals("todo_list", ignoreCase = true)

/** The newest plan the agent wrote: its latest answer lists every item, so that is read before the call. */
internal fun workPlanOf(steps: List<ChatWorkStep>): WorkPlan? {
    for (step in steps.asReversed()) {
        if (!isPlanStep(step)) continue
        for (text in listOf(step.result, step.detail)) {
            parsePlan(text)?.let { return it }
        }
    }
    return null
}

internal fun parsePlan(text: String): WorkPlan? {
    val json = text.trim().takeIf { it.startsWith("{") } ?: return null
    val list = runCatching { org.json.JSONObject(json).optJSONArray("todos") }.getOrNull() ?: return null
    val items = buildList {
        for (index in 0 until list.length()) {
            val item = list.optJSONObject(index) ?: continue
            val content = item.optString("content").trim()
            if (content.isBlank()) continue
            val state = when (item.optString("status").lowercase()) {
                "in_progress" -> PlanState.Active
                "completed" -> PlanState.Done
                "cancelled", "canceled" -> PlanState.Cancelled
                else -> PlanState.Pending
            }
            add(PlanItem(content, state))
        }
    }
    return items.takeIf { it.isNotEmpty() }?.let(::WorkPlan)
}

private val WORK_STEP_LABELS: List<Pair<String, (ShellExtraStrings) -> String>> = listOf(
    "terminal" to ShellExtraStrings::stepTerminal,
    "mcp_run_in_proot" to ShellExtraStrings::stepTerminal,
    "linux_" to ShellExtraStrings::stepTerminal,
    "file_write" to ShellExtraStrings::stepWriteFile,
    "write_file" to ShellExtraStrings::stepWriteFile,
    "patch" to ShellExtraStrings::stepWriteFile,
    "read_file" to ShellExtraStrings::stepReadFile,
    "file_read" to ShellExtraStrings::stepReadFile,
    "search_files" to ShellExtraStrings::stepReadFile,
    "web_search" to ShellExtraStrings::stepSearchWeb,
    "web_" to ShellExtraStrings::stepBrowse,
    "browser" to ShellExtraStrings::stepBrowse,
    "android_device_diagnostics" to ShellExtraStrings::stepCheckPhone,
    "android_" to ShellExtraStrings::stepUsePhone,
    "open_gui" to ShellExtraStrings::stepUsePhone,
    "Native action" to ShellExtraStrings::stepUsePhone,
    "hy_memory" to ShellExtraStrings::stepMemory,
    "memory" to ShellExtraStrings::stepMemory,
    "skill" to ShellExtraStrings::stepSkills,
    "delegate" to ShellExtraStrings::stepDelegate,
    "schedule_" to ShellExtraStrings::stepSchedule,
    "list_tasks" to ShellExtraStrings::stepSchedule,
    "cancel_task" to ShellExtraStrings::stepSchedule,
)

internal fun workStepLabel(
    step: ChatWorkStep,
    shell: ShellStrings,
    stages: WorkStageStrings = workStageStringsFor(null),
): String {
    if (step.tool.isBlank()) return shell.extra.stepThinking
    appWorkStepLabel(step, stages)?.let { return it }
    WORK_STEP_LABELS.firstOrNull { (prefix, _) -> step.tool.startsWith(prefix, ignoreCase = true) }
        ?.let { (_, label) -> return label(shell.extra) }
    return step.tool
        .removeSuffix("_tool")
        .replace('_', ' ')
        .trim()
        .replaceFirstChar { it.uppercase() }
}

/** The app's own tools (its Library, Calendar, Goals, browser and the plan) named by what the call does. */
private fun appWorkStepLabel(step: ChatWorkStep, stages: WorkStageStrings): String? {
    val tool = step.tool.lowercase()
    val action = workStepArgument(step.detail, "action").lowercase()
    return when {
        tool.startsWith("brain_library") -> when (action) {
            "create" -> stages.libraryCreate
            "update" -> stages.libraryUpdate
            "delete" -> stages.libraryDelete
            else -> stages.libraryRead
        }
        tool.startsWith("brain_calendar") -> when (action) {
            "create" -> stages.calendarCreate
            "update" -> stages.calendarUpdate
            "delete" -> stages.calendarDelete
            else -> stages.calendarRead
        }
        tool.startsWith("brain_goals") -> if (action == "list" || action == "read") stages.goalsRead else stages.goalsChange
        tool.startsWith("brain_browser") -> if (action == "ask_person") stages.askingYou else stages.browsing
        tool.startsWith("todo") -> stages.planning
        tool.startsWith("session_search") -> stages.pastChats
        tool.startsWith("clarify") -> stages.askingYou
        tool.startsWith("android_ui_snapshot") -> stages.readingScreen
        else -> null
    }
}

/** One argument of a step's JSON arguments, or blank. */
private fun workStepArgument(detail: String, key: String): String {
    val text = detail.trim()
    if (!text.startsWith("{")) return ""
    return runCatching { org.json.JSONObject(text).optString(key) }.getOrDefault("").trim()
}

/** The arguments that say best what a step is about, in the order they are looked for. */
private val WORK_STEP_DETAIL_KEYS = listOf(
    "title", "query", "q", "url", "path", "command", "file", "name", "task", "date", "content", "text",
)

/**
 * A step's arguments or result as one quiet line. For a tool's JSON arguments it is the one value that
 * says what the step is about (a page's title, a search, a command); otherwise the text without JSON
 * punctuation.
 */
internal fun workStepDetailLine(detail: String): String {
    val text = detail.trim()
    if (text.startsWith("{")) {
        val json = runCatching { org.json.JSONObject(text) }.getOrNull()
        if (json != null) {
            WORK_STEP_DETAIL_KEYS.firstNotNullOfOrNull { key ->
                json.optString(key).trim().takeIf { it.isNotEmpty() && it != "null" }
            }?.let { value ->
                return value.replace(Regex("""\s+"""), " ").take(140)
            }
        }
    }
    return text.replace(Regex("""[{}\[\]"]"""), "")
        .replace(Regex("""\s+"""), " ")
        .trim()
        .take(140)
}

/**
 * The line under the header in a group chat: who is writing right now. In a one-to-one chat the work
 * shows on the reply itself instead (see [WorkTrailLine]).
 */
@Composable
internal fun ChatWorkIndicator(
    isSending: Boolean,
    speaker: AgentProfile?,
    modifier: Modifier = Modifier,
) {
    val shell = LocalShellStrings.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(ChatWorkLineHeight)
            .wrapContentHeight(align = Alignment.Top, unbounded = true),
        contentAlignment = Alignment.TopCenter,
    ) {
        AnimatedVisibility(
            visible = speaker != null && isSending,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(140)),
        ) {
            if (speaker == null) return@AnimatedVisibility
            Row(
                modifier = Modifier
                    .hermesGlassSurface(RoundedCornerShape(50), shadowRadius = 6.dp)
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .testTag("HermesGenerationProgress"),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AgentAvatar(agent = speaker, size = 18.dp)
                Text(shell.agentTyping(speaker.name), style = MaterialTheme.typography.labelMedium)
                TypingDots(dotSize = 5.dp)
            }
        }
    }
}

/** A plan item: done is a ticked circle, the one in progress a ring that breathes, the rest an empty ring. */
@Composable
internal fun PlanRow(item: PlanItem) {
    val glass = LocalHermesGlassTokens.current
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
        Box(modifier = Modifier.padding(top = 2.dp).size(16.dp), contentAlignment = Alignment.Center) {
            when (item.state) {
                PlanState.Done -> Icon(
                    painter = painterResource(R.drawable.ic_ui_check),
                    contentDescription = null,
                    tint = glass.success,
                    modifier = Modifier.size(16.dp),
                )
                PlanState.Active -> CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 1.5.dp,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                else -> {
                    // An empty ring drawn as dashes: not started.
                    val ring = glass.mutedText.copy(alpha = if (item.state == PlanState.Cancelled) 0.3f else 0.6f)
                    Box(
                        Modifier
                            .size(14.dp)
                            .drawBehind {
                                drawCircle(
                                    color = ring,
                                    style = androidx.compose.ui.graphics.drawscope.Stroke(
                                        width = 1.5.dp.toPx(),
                                        pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(5f, 4f)),
                                    ),
                                )
                            },
                    )
                }
            }
        }
        Text(
            text = item.text,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (item.state == PlanState.Active) FontWeight.SemiBold else FontWeight.Normal,
            color = when (item.state) {
                PlanState.Active -> MaterialTheme.colorScheme.onSurface
                PlanState.Done -> glass.mutedText
                PlanState.Cancelled -> glass.mutedText.copy(alpha = 0.6f)
                PlanState.Pending -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
            },
            textDecoration = if (item.state == PlanState.Cancelled) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
            modifier = Modifier.weight(1f),
        )
    }
}
