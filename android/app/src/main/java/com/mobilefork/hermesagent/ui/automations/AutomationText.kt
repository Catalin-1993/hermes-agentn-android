package com.mobilefork.hermesagent.ui.automations

import com.mobilefork.hermesagent.automations.Cron
import com.mobilefork.hermesagent.automations.FlowNode
import com.mobilefork.hermesagent.automations.NodeKind
import com.mobilefork.hermesagent.automations.Routine
import com.mobilefork.hermesagent.automations.RoutineTime
import com.mobilefork.hermesagent.ui.i18n.AutomationWords

private fun clip(text: String, max: Int = 90): String {
    val flat = text.replace(Regex("\\s+"), " ").trim()
    return if (flat.length > max) flat.take(max - 1) + "…" else flat
}

internal fun AutomationWords.label(node: FlowNode) = node.title.trim().ifEmpty { kind(node.kind) }

internal fun AutomationWords.scheduleSummary(schedule: Map<String, Any?>): String {
    val time = schedule["time"] as? String ?: "09:00"
    val weekday = (schedule["weekday"] as? Number)?.toInt() ?: 0
    return when (schedule["mode"]) {
        "weekdays" -> summaryWeekdays(time)
        "weekly" -> summaryWeekly(weekdays.getOrElse(weekday) { "" }, time)
        "hourly" -> summaryHourly("%02d".format((schedule["minute"] as? Number)?.toInt() ?: 0))
        "cron" -> (schedule["cron"] as? String).orEmpty().ifBlank { "—" }.let { "cron $it" }
        else -> summaryDaily(time)
    }
}

/** One line under a card's title: what the step will do, or what it still needs. */
internal fun AutomationWords.summary(node: FlowNode, agentLabel: (String) -> String, workflowName: (String) -> String): String = when (node.kind) {
    NodeKind.Trigger -> when (val type = node.text("type")) {
        "schedule" -> scheduleSummary(node.schedule)
        "workflow" -> summaryAfter(node.text("source").takeIf { it.isNotBlank() }?.let(workflowName) ?: anyWorkflow, outcome(node.text("when")))
        else -> trigger(type)
    }
    NodeKind.Agent -> "${agentLabel(node.text("agent"))} · " + (node.text("task").takeIf { it.isNotBlank() }?.let { clip(it, 70) } ?: noTask)
    NodeKind.Llm -> (node.text("model").ifBlank { activeModel }) + " · " + (node.text("prompt").takeIf { it.isNotBlank() }?.let { clip(it, 70) } ?: noPrompt)
    NodeKind.Image, NodeKind.Video -> node.text("prompt").takeIf { it.isNotBlank() }?.let { clip(it) } ?: fromPrevious
    NodeKind.Condition -> node.text("rule").takeIf { it.isNotBlank() }?.let { clip(it) } ?: noRule
    NodeKind.Approval -> node.text("message").takeIf { it.isNotBlank() }?.let { clip(it) } ?: awaitingConfirmation
    NodeKind.Answer -> node.fields.joinToString(", ") { it.label }.ifBlank { noFields }
    NodeKind.Output -> channelName(node.text("channel")) + " · " + (node.text("message").takeIf { it.isNotBlank() }?.let { clip(it, 60) } ?: fromPrevious)
    NodeKind.Text, NodeKind.Note -> clip(node.text("text"))
    NodeKind.Shape -> node.text("label")
}

/** A routine's schedule in words: "Every day at 09:00". */
internal fun AutomationWords.routineSchedule(schedule: String): String {
    if (schedule.isBlank()) return notScheduled
    Cron.intervalOf(schedule)?.let { (count, unit) -> return scheduleEvery(count, unit) }
    val time = RoutineTime.of(schedule)
    val days = weekdays
    return when (time.frequency) {
        "once" -> scheduleOnce(time.date, time.time)
        "hourly" -> if (time.minute == 0) scheduleHourly else scheduleHourlyAt("%02d".format(time.minute))
        "daily" -> scheduleDaily(time.time)
        "weekdays" -> scheduleWeekdays(time.time)
        "weekly" -> scheduleWeekly(days[(time.weekday + 6) % 7].lowercase(locale), time.time)
        "monthly" -> scheduleMonthly(time.dayOfMonth.toString(), time.time)
        else -> scheduleCustom + " · " + schedule
    }
}

internal fun routineState(routine: Routine): String = when {
    routine.lastStatus == "running" || routine.lastStatus == "queued" -> "running"
    routine.finished -> "finished"
    routine.paused -> "paused"
    routine.lastStatus == "failed" -> "failed"
    else -> "on"
}
