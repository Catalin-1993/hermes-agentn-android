package com.mobilefork.hermesagent.automations

import com.mobilefork.hermesagent.ui.i18n.AutomationWords
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONObject

/** What a run asks of the rest of the app: the models, the agents and the notifications. */
interface AutomationWorker {
    /** One turn of an agent (by its name; blank is the main agent), with its tools; returns its reply. */
    suspend fun agent(agentName: String, task: String, timeoutMinutes: Int, sessionId: String? = null, model: String = ""): String

    /** Does again what the person showed once in the browser ([shownTask]), then lets the agent finish it and say what came of it. */
    suspend fun shown(shownTask: String, agentName: String, task: String, timeoutMinutes: Int, sessionId: String? = null, model: String = ""): String =
        agent(agentName, task, timeoutMinutes, sessionId, model)

    /** One completion on the active model (or the one named), without tools; [images] are data URLs shown with the prompt. */
    suspend fun complete(system: String, prompt: String, model: String, images: List<String> = emptyList()): String

    /** An image or a video made by the main agent's tools; returns where it is. */
    suspend fun media(kind: String, args: Map<String, Any?>): String

    fun notify(title: String, text: String, ownerId: String, routine: Boolean)
}

/** A step's own failure: its message belongs on the step. */
class StepFailed(message: String) : Exception(message)

class RunRefused(message: String) : IllegalStateException(message)

private data class Outcome(val status: StepStatus, val output: String = "", val data: Map<String, Any?>? = null, val error: String = "")

/**
 * One run, from its start to its end or to a step that waits for the person. A failed step ends the run as
 * failed; an Approval or Answer step parks it as waiting, and the reply ([reply]) lets it carry on with every
 * earlier output intact. The run keeps a copy of the workflow as it was when it began.
 */
class AutomationEngine(
    private val store: AutomationStore,
    private val worker: AutomationWorker,
    private val words: () -> AutomationWords,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    fun start(ownerId: String, routine: Boolean, doc: FlowDoc, version: Int, mode: String = "all", nodeId: String? = null, trigger: Map<String, Any?> = emptyMap()): String {
        val start = if (mode == "all") doc.trigger.id else {
            val node = doc.node(nodeId) ?: throw RunRefused(words().errStepGone)
            if (node.kind.visual) throw RunRefused(words().errStepGone)
            node.id
        }
        return store.createRun(ownerId, routine, doc, version, mode, start, mapOf("type" to "manual") + trigger, clock())
    }

    /** Runs (or carries on with) a queued run. Returns how it stopped. */
    suspend fun execute(runId: String): RunStatus {
        val run = store.run(runId) ?: return RunStatus.failed
        if (run.status != RunStatus.queued) return run.status
        store.updateRun(runId, status = RunStatus.running, startedAt = run.startedAt.takeIf { it > 0 } ?: clock())
        val plan = FlowPlan(run.doc, run.mode, run.startNode)
        val states = run.steps.associateBy { it.nodeId }.toMutableMap()
        plan.order.filter { it !in states }.forEach { id -> set(runId, states, StepState(id)) }
        val outputs = (if (run.mode != "all") store.lastOutputs(run.ownerId, runId) else emptyMap()).toMutableMap()
        states.values.filter { it.status == StepStatus.succeeded }.forEach { outputs[it.nodeId] = it }
        try {
            while (true) {
                currentCoroutineContext().ensureActive()
                if (store.run(runId)?.cancel == true) throw CancellationException()
                val (ready, skipped) = plan.next(states)
                skipped.forEach { set(runId, states, states.getValue(it).copy(status = StepStatus.skipped, finishedAt = clock())) }
                if (ready.isEmpty()) {
                    if (skipped.isNotEmpty()) continue
                    break
                }
                for (id in ready) {
                    val node = run.doc.node(id)!!
                    val input = plan.inputOf(id, outputs)
                    val values = FlowTemplates.context(input, outputs, run.trigger, runId)
                    set(runId, states, states.getValue(id).copy(status = StepStatus.running, startedAt = clock(), error = ""))
                    val outcome = try {
                        step(node, values, input, run)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        Outcome(StepStatus.failed, error = (error.message ?: error.javaClass.simpleName).take(2_000))
                    }
                    val state = states.getValue(id).copy(
                        status = outcome.status, output = outcome.output, data = outcome.data, error = outcome.error,
                        finishedAt = if (outcome.status == StepStatus.waiting) 0L else clock(),
                    )
                    set(runId, states, state)
                    if (state.status == StepStatus.succeeded) outputs[id] = state
                    if (outcome.status == StepStatus.waiting) {
                        store.updateRun(runId, status = RunStatus.waiting, waitingNode = id)
                        notifyEnd(run, RunStatus.waiting)
                        return RunStatus.waiting
                    }
                    if (outcome.status == StepStatus.failed) {
                        finish(runId, RunStatus.failed, "${label(node)}: ${outcome.error}")
                        notifyEnd(run, RunStatus.failed)
                        return RunStatus.failed
                    }
                }
            }
        } catch (error: CancellationException) {
            finish(runId, RunStatus.cancelled, words().errStoppedByYou)
            throw error
        }
        finish(runId, RunStatus.succeeded)
        notifyEnd(run, RunStatus.succeeded)
        return RunStatus.succeeded
    }

    private fun set(runId: String, states: MutableMap<String, StepState>, state: StepState) {
        states[state.nodeId] = state
        store.setStep(runId, state)
    }

    fun finish(runId: String, status: RunStatus, error: String = "") {
        store.run(runId)?.steps?.filter { it.status in setOf(StepStatus.pending, StepStatus.running, StepStatus.waiting) }?.forEach {
            store.setStep(runId, it.copy(status = StepStatus.skipped, finishedAt = clock()))
        }
        store.updateRun(runId, status = status, finishedAt = clock(), error = error, waitingNode = "")
    }

    private fun label(node: FlowNode) = node.title.ifBlank { words().kind(node.kind) }

    private fun notifyEnd(run: RunRecord, status: RunStatus) {
        val name = run.doc.name
        val w = words()
        when (status) {
            RunStatus.waiting -> worker.notify(w.notifyWaiting(name), store.run(run.id)?.let { r -> r.step(r.waitingNode)?.output }.orEmpty(), run.ownerId, run.routine)
            RunStatus.failed -> worker.notify(w.notifyFailed(name), store.run(run.id)?.error.orEmpty(), run.ownerId, run.routine)
            else -> Unit
        }
    }

    private suspend fun step(node: FlowNode, values: Map<String, Any?>, input: String, run: RunRecord): Outcome {
        val w = words()
        fun withInput(text: String, template: String) =
            if (input.isNotEmpty() && !FlowTemplates.hasReference(template)) "$text\n\n---\n${w.fromPreviousStep}:\n$input" else text
        return when (node.kind) {
            NodeKind.Trigger -> when (val body = run.trigger["body"]) {
                is String -> Outcome(StepStatus.succeeded, body, run.trigger - "body")
                null -> Outcome(StepStatus.succeeded, "", run.trigger)
                is Map<*, *> -> Outcome(StepStatus.succeeded, FlowTemplates.show(body), body.entries.associate { it.key.toString() to it.value })
                else -> Outcome(StepStatus.succeeded, FlowTemplates.show(body), mapOf("items" to body))
            }
            NodeKind.Agent -> {
                val template = node.text("task")
                val task = FlowTemplates.render(template, values).trim()
                if (task.isEmpty()) return Outcome(StepStatus.failed, error = w.errAgentTask)
                val session = run.trigger["session"] as? String
                val shown = run.trigger["shown"] as? String
                val model = run.trigger["model"] as? String ?: ""
                val minutes = node.int("timeout_min").coerceAtLeast(1)
                val reply = if (shown.isNullOrBlank()) worker.agent(node.text("agent"), withInput(task, template), minutes, session, model)
                else worker.shown(shown, node.text("agent"), withInput(task, template), minutes, session, model)
                Outcome(StepStatus.succeeded, reply, FlowTemplates.dataMap(reply))
            }
            NodeKind.Llm -> {
                val template = node.text("prompt")
                val prompt = FlowTemplates.render(template, values).trim()
                if (prompt.isEmpty()) return Outcome(StepStatus.failed, error = w.errLlmPrompt)
                var system = FlowTemplates.render(node.text("system"), values).trim()
                if (node.flag("json")) system = listOf(system, w.jsonOnly).filter { it.isNotEmpty() }.joinToString("\n\n")
                val reply = worker.complete(system, withInput(prompt, template), node.text("model")).trim()
                Outcome(StepStatus.succeeded, reply, FlowTemplates.dataMap(reply))
            }
            NodeKind.Image, NodeKind.Video -> {
                val prompt = FlowTemplates.render(node.text("prompt"), values).trim().ifEmpty { input.trim() }
                if (prompt.isEmpty()) return Outcome(StepStatus.failed, error = w.errMediaPrompt)
                val args = buildMap<String, Any?> {
                    put("prompt", prompt.take(4_000)); put("aspect_ratio", node.text("aspect_ratio"))
                    FlowTemplates.render(node.text("source"), values).trim().takeIf { it.isNotEmpty() }?.let { put("image_url", it) }
                    if (node.kind == NodeKind.Video) {
                        put("resolution", node.text("resolution"))
                        node.int("duration").takeIf { it > 0 }?.let { put("duration", it) }
                    }
                }
                val location = worker.media(node.kind.key, args)
                Outcome(StepStatus.succeeded, location, mapOf(node.kind.key to location, "media" to location, "prompt" to prompt))
            }
            NodeKind.Condition -> {
                val rule = node.text("rule").trim()
                if (rule.isEmpty()) return Outcome(StepStatus.failed, error = w.errConditionRule)
                val passed = try {
                    FlowRules.evaluate(rule, values)
                } catch (error: RuleError) {
                    return Outcome(StepStatus.failed, error = w.problem(error.code, error.arg))
                }
                Outcome(StepStatus.succeeded, input, mapOf("branch" to if (passed) "yes" else "no", "result" to passed))
            }
            NodeKind.Approval -> Outcome(StepStatus.waiting, FlowTemplates.render(node.text("message"), values).trim(), mapOf("waiting" to "approval"))
            NodeKind.Answer -> if (node.fields.isEmpty()) Outcome(StepStatus.failed, error = w.errAnswerFields)
                else Outcome(StepStatus.waiting, FlowTemplates.render(node.text("message"), values).trim(), mapOf("waiting" to "answer"))
            NodeKind.Output -> {
                val message = FlowTemplates.render(node.text("message"), values).trim().ifEmpty { input.trim() }
                if (message.isEmpty()) return Outcome(StepStatus.failed, error = w.errOutputEmpty)
                if (node.text("channel") != "notification") {
                    return Outcome(StepStatus.failed, message, error = w.problem("channel_computer", node.text("channel")))
                }
                worker.notify(run.doc.name, message, run.ownerId, run.routine)
                Outcome(StepStatus.succeeded, message, mapOf("notify" to true, "channel" to "notification"))
            }
            else -> Outcome(StepStatus.skipped)
        }
    }

    /**
     * Records the person's reply to the step the run waits on. Returns the run's next status: queued to carry
     * on, rejected when an approval was refused.
     */
    fun reply(runId: String, nodeId: String, approved: Boolean? = null, note: String = "", values: Map<String, Any?>? = null): RunStatus {
        val w = words()
        val run = store.run(runId)
        if (run == null || run.status != RunStatus.waiting || run.waitingNode != nodeId) throw RunRefused(w.errNotWaiting)
        val node = run.doc.node(nodeId) ?: throw RunRefused(w.errStepGone)
        val state = run.step(nodeId) ?: StepState(nodeId)
        when (node.kind) {
            NodeKind.Approval -> {
                val decision = mapOf("approved" to (approved == true), "note" to note.take(2_000), "branch" to if (approved == true) "yes" else "no")
                if (approved != true) {
                    store.setStep(runId, state.copy(status = StepStatus.failed, data = decision, error = w.rejected + if (note.isNotBlank()) ": $note" else "", finishedAt = clock()))
                    finish(runId, RunStatus.rejected, "${label(node)}: ${w.rejected}")
                    return RunStatus.rejected
                }
                store.setStep(runId, state.copy(status = StepStatus.succeeded, data = decision, output = note.ifBlank { state.output.ifBlank { w.approved } }, finishedAt = clock()))
            }
            NodeKind.Answer -> {
                val clean = validateAnswer(node, values ?: throw RunRefused(w.errAnswerObject), w)
                store.setStep(runId, state.copy(status = StepStatus.succeeded, data = clean, output = (jsonOf(clean) as JSONObject).toString(2), finishedAt = clock()))
            }
            else -> throw RunRefused(w.errNotWaiting)
        }
        store.updateRun(runId, status = RunStatus.queued, waitingNode = "")
        return RunStatus.queued
    }

    /** Asks the run to stop: at once when it waits or is queued, between steps when it works. */
    fun cancel(runId: String): Boolean {
        val run = store.run(runId) ?: return false
        if (!run.status.active) return false
        if (run.status == RunStatus.running) {
            store.updateRun(runId, cancel = true)
            return true
        }
        finish(runId, RunStatus.cancelled, words().errStoppedByYou)
        return false
    }

    companion object {
        /** The person's answer, each field in its own type, or the reason it cannot be taken. */
        fun validateAnswer(node: FlowNode, values: Map<String, Any?>, w: AutomationWords): Map<String, Any?> {
            val byName = values.entries.associate { fold(it.key) to it.value }
            return node.fields.associate { field ->
                val raw = values[field.key] ?: byName[fold(field.label)] ?: byName[fold(field.key)]
                val empty = raw == null || (raw is String && raw.isBlank())
                if (empty) {
                    if (field.required) throw RunRefused(w.errFieldMissing(field.label))
                    return@associate field.key to null
                }
                field.key to when (field.type) {
                    "number" -> {
                        val number = raw.toString().replace(',', '.').trim().toDoubleOrNull() ?: throw RunRefused(w.errFieldNumber(field.label))
                        if (number % 1.0 == 0.0) number.toLong() else number
                    }
                    "boolean" -> when (raw) {
                        is Boolean -> raw
                        else -> when (raw.toString().trim().lowercase()) {
                            "true", "da", "yes", "1", "ja" -> true
                            "false", "nu", "no", "0", "nein" -> false
                            else -> throw RunRefused(w.errFieldBoolean(field.label))
                        }
                    }
                    "list" -> if (field.options.isNotEmpty()) {
                        raw.toString().takeIf { it in field.options } ?: throw RunRefused(w.errFieldOption(field.label, field.options.joinToString(", ")))
                    } else {
                        (raw as? List<*> ?: raw.toString().replace('\n', ',').split(',')).map { it.toString().trim() }.filter { it.isNotEmpty() }.take(200)
                    }
                    else -> raw.toString().take(20_000)
                }
            }
        }
    }
}
