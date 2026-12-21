package com.mobilefork.hermesagent.island

import com.mobilefork.hermesagent.approval.PendingChange
import com.mobilefork.hermesagent.automations.NodeKind
import com.mobilefork.hermesagent.automations.RunRecord
import com.mobilefork.hermesagent.automations.RunStatus
import com.mobilefork.hermesagent.automations.StepStatus
import com.mobilefork.hermesagent.data.AgentProfile
import com.mobilefork.hermesagent.ui.agents.AgentTask
import com.mobilefork.hermesagent.ui.i18n.IslandWords

/** What a card says, most pressing first: the island shows the first one while it is folded. */
enum class IslandMood { NeedsYou, Failed, Done, Working }

/** What a tap on a card opens. */
sealed interface IslandTarget {
    data class Chat(val conversationId: String) : IslandTarget
    data class Automation(val ownerId: String, val routine: Boolean) : IslandTarget
    data object Approval : IslandTarget
}

/** What Accept, Reject and Stop on a card answer. */
sealed interface IslandHandle {
    data class Change(val changeId: String) : IslandHandle
    data class RunStep(val runId: String, val nodeId: String, val yesOrNo: Boolean) : IslandHandle
    data class Run(val runId: String) : IslandHandle
    data object ChatTurn : IslandHandle
}

data class IslandCard(
    val id: String,
    val mood: IslandMood,
    val title: String,
    val line: String,
    val target: IslandTarget,
    val sinceMs: Long,
    val agentId: String = AgentProfile.MAIN_ID,
    /** What it will do or what it said, in a few lines. */
    val detail: String = "",
    /** What a change is about: a file, an event, the terminal. */
    val subject: String = "",
    /** The tool that asks, for its sign; and whether [detail] is code. */
    val tool: String = "",
    val code: Boolean = false,
    val handle: IslandHandle? = null,
    val destructive: Boolean = false,
    val task: AgentTask = AgentTask.General,
    val writing: Boolean = false,
) {
    val live: Boolean get() = mood == IslandMood.Working || mood == IslandMood.NeedsYou

    /** Yes or No is enough to answer it. */
    val answerable: Boolean get() = handle is IslandHandle.Change || (handle as? IslandHandle.RunStep)?.yesOrNo == true
}

/** The turn a chat is on, or how it ended. */
data class ChatTurnNews(
    val conversationId: String,
    val title: String,
    val agentId: String,
    val line: String,
    val startedAtMs: Long,
    val task: AgentTask = AgentTask.General,
    val writing: Boolean = false,
) {
    fun card() = IslandCard(
        id = "chat-$conversationId", mood = IslandMood.Working, title = title, line = line, target = IslandTarget.Chat(conversationId),
        sinceMs = startedAtMs, agentId = agentId, handle = IslandHandle.ChatTurn, task = task, writing = writing,
    )
}

internal fun approvalCard(change: PendingChange, words: IslandWords, sinceMs: Long, agentId: String) = IslandCard(
    id = "change-${change.id}",
    mood = IslandMood.NeedsYou,
    title = change.title,
    line = words.asks,
    target = IslandTarget.Approval,
    sinceMs = sinceMs,
    agentId = agentId,
    detail = change.telling()?.second.orEmpty().take(400),
    subject = change.target,
    tool = change.tool,
    code = change.telling()?.first in CODE_FIELDS,
    handle = IslandHandle.Change(change.id),
    destructive = change.kind == "delete",
)

private fun PendingChange.telling() = fields.firstOrNull { (key, value) -> key in TELLING_FIELDS && value.isNotBlank() && value != target }

private val CODE_FIELDS = setOf("command", "new_string", "file_content")

/** The field that says best what a change does. */
private val TELLING_FIELDS = setOf("command", "content", "file_content", "description", "new_string", "new_text", "date")

/** Null for a run that ended without news: stopped, or refused by the person. */
internal fun runCard(run: RunRecord, words: IslandWords): IslandCard? {
    val target = IslandTarget.Automation(run.ownerId, run.routine)
    fun card(mood: IslandMood, line: String, detail: String = "", handle: IslandHandle? = null, since: Long = run.startedAt.takeIf { it > 0 } ?: run.createdAt) =
        IslandCard("run-${run.id}", mood, run.doc.name, line, target, since, detail = detail, handle = handle)
    return when (run.status) {
        RunStatus.queued, RunStatus.running -> {
            val step = run.steps.firstOrNull { it.status == StepStatus.running }?.let { run.doc.node(it.nodeId)?.title }.orEmpty()
            card(IslandMood.Working, if (run.routine || step.isBlank()) words.running else "${words.running} · $step", handle = IslandHandle.Run(run.id))
        }
        RunStatus.waiting -> {
            val node = run.doc.node(run.waitingNode)
            val yesOrNo = node?.kind == NodeKind.Approval
            card(
                IslandMood.NeedsYou,
                if (yesOrNo) words.asks else words.asksAnswer,
                detail = run.step(run.waitingNode)?.output.orEmpty().take(400),
                handle = IslandHandle.RunStep(run.id, run.waitingNode, yesOrNo),
            )
        }
        RunStatus.succeeded -> card(IslandMood.Done, words.done, since = run.finishedAt)
        RunStatus.failed -> card(IslandMood.Failed, words.failed, detail = run.error.take(200), since = run.finishedAt)
        RunStatus.cancelled, RunStatus.rejected -> null
    }
}

/** One card per thing, the most pressing first; within a mood the oldest question and the newest news lead. */
internal fun arrangeCards(cards: List<IslandCard>): List<IslandCard> =
    cards.distinctBy { it.id }.sortedWith(
        compareBy<IslandCard> { it.mood.ordinal }.thenBy { if (it.mood == IslandMood.NeedsYou) it.sinceMs else -it.sinceMs },
    )

/** 0:07, 12:40, 1:02:03. */
internal fun islandClock(millis: Long): String {
    val seconds = (millis / 1_000).coerceAtLeast(0)
    val hours = seconds / 3_600
    val rest = "%d:%02d".format(java.util.Locale.ROOT, seconds / 60 % 60, seconds % 60)
    return if (hours > 0) "%d:%02d:%02d".format(java.util.Locale.ROOT, hours, seconds / 60 % 60, seconds % 60) else rest
}
