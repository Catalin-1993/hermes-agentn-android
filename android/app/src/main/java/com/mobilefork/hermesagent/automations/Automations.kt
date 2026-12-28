package com.mobilefork.hermesagent.automations

import android.content.Context
import com.mobilefork.hermesagent.data.AgentStore
import com.mobilefork.hermesagent.data.AppSettingsStore
import com.mobilefork.hermesagent.teach.TaughtTasks
import com.mobilefork.hermesagent.ui.i18n.AutomationWords
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * Everything Automations does, in one place the pages, the scheduler and the notifications share: making and
 * changing routines and workflows, starting runs, the replies a run waits for, and when each runs next.
 * Runs go on in the app's own process, kept alive by [AutomationService] while any is working.
 */
object Automations {
    const val ACTION_OPEN = "com.mobilefork.hermesagent.OPEN_AUTOMATION"
    const val EXTRA_OWNER = "automation_owner"
    const val EXTRA_ROUTINE = "automation_routine"

    /** A follow-up workflow can start another, at most this deep. */
    private const val MAX_CHAIN = 5

    /** A slot missed by less than this still runs, whatever the routine says about missed runs. */
    private const val GRACE_MS = 15 * 60_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val jobs = ConcurrentHashMap<String, Job>()
    private val _working = MutableStateFlow(0)

    /** How many runs are working right now in this process. */
    val working: StateFlow<Int> = _working.asStateFlow()

    /** What opens a page from a notification: the automation's id and whether it is a routine. */
    val openRequests = MutableStateFlow<Pair<String, Boolean>?>(null)

    /** Replaced in tests, to run steps without a model. */
    @Volatile
    var workerFor: (Context, () -> AutomationWords) -> AutomationWorker = { context, words -> AppAutomationWorker(context, words) }

    @Volatile
    private var recovered: Context? = null

    fun words(context: Context) = AutomationWords(AppSettingsStore(context).load().languageTag)

    fun store(context: Context): AutomationStore {
        val store = AutomationStore.get(context)
        recoverOnce(context.applicationContext, store)
        return store
    }

    private fun engine(context: Context): AutomationEngine {
        val app = context.applicationContext
        val words = { words(app) }
        return AutomationEngine(AutomationStore.get(app), workerFor(app, words), words)
    }

    /** After the process was killed: a run that was working cannot go on; one that was queued starts again. */
    @Synchronized
    private fun recoverOnce(context: Context, store: AutomationStore) {
        if (recovered === context) return
        recovered = context
        TaughtTasks.tidy(context, store.routines().map { it.shownTask }.toSet())
        val engine = engine(context)
        store.activeRuns().forEach { run ->
            when (run.status) {
                RunStatus.running -> if (!jobs.containsKey(run.id)) engine.finish(run.id, RunStatus.failed, words(context).errInterrupted)
                RunStatus.queued -> launch(context, run.id)
                else -> Unit
            }
        }
    }

    // ---- Workflows ----

    fun createWorkflow(context: Context, doc: FlowDoc): WorkflowRecord {
        val record = store(context).createWorkflow(doc)
        reschedule(context)
        return record
    }

    fun saveWorkflow(context: Context, id: String, doc: FlowDoc): WorkflowRecord? {
        val before = store(context).workflow(id)?.doc?.trigger
        val record = store(context).saveWorkflow(id, doc)
        if (before != doc.trigger) {
            store(context).setNextRun(id, 0L)
            reschedule(context)
        }
        return record
    }

    fun deleteWorkflow(context: Context, id: String) {
        store(context).runs(id).filter { it.status.active }.forEach { cancel(context, it.id) }
        store(context).deleteWorkflow(id)
        reschedule(context)
    }

    fun duplicateWorkflow(context: Context, id: String, suffix: String): WorkflowRecord? {
        val doc = store(context).workflow(id)?.doc ?: return null
        return createWorkflow(context, doc.copy(name = "${doc.name} $suffix".trim()))
    }

    fun runWorkflow(context: Context, id: String, mode: String = "all", nodeId: String? = null, trigger: Map<String, Any?> = emptyMap()): String {
        val record = store(context).workflow(id) ?: throw RunRefused(words(context).errStepGone)
        val runId = engine(context).start(id, routine = false, doc = record.doc, version = record.version, mode = mode, nodeId = nodeId, trigger = trigger)
        launch(context, runId)
        return runId
    }

    // ---- Routines ----

    fun saveRoutine(context: Context, routine: Routine, now: Long = System.currentTimeMillis()): Routine {
        val old = store(context).routine(routine.id)
        val rescheduled = old == null || old.schedule != routine.schedule || old.paused != routine.paused
        val next = routine.copy(
            createdAt = routine.createdAt.takeIf { it > 0 } ?: now,
            updatedAt = now,
            anchorAt = if (old == null || old.schedule != routine.schedule) now else routine.anchorAt,
            nextRunAt = if (rescheduled) 0L else routine.nextRunAt,
        )
        val saved = store(context).saveRoutine(next)
        if (rescheduled) reschedule(context, now)
        return store(context).routine(saved.id) ?: saved
    }

    fun deleteRoutine(context: Context, id: String) {
        store(context).runs(id).filter { it.status.active }.forEach { cancel(context, it.id) }
        store(context).routine(id)?.let { TaughtTasks.delete(context, it.shownTask) }
        store(context).deleteRoutine(id)
        reschedule(context)
    }

    /** The two steps a routine is, as a workflow the engine can run: start, then the agent's task. */
    private fun routineDoc(context: Context, routine: Routine): FlowDoc {
        val agent = AgentStore(context).get(routine.agentId)
        val words = words(context)
        val task = if (routine.rememberLast && routine.lastOutput.isNotBlank()) {
            "${routine.task}\n\n---\n${words.lastRan}:\n${routine.lastOutput.take(4_000)}"
        } else routine.task
        return normalizeFlow(
            mapOf(
                "name" to routine.name.ifBlank { words.routine },
                "nodes" to listOf(
                    mapOf("id" to "when", "kind" to "trigger", "config" to mapOf("type" to "schedule")),
                    mapOf("id" to "task", "kind" to "agent", "x" to 340, "config" to mapOf("agent" to if (agent.isMain) "" else agent.name, "task" to task, "timeout_min" to 30)),
                ),
                "edges" to listOf(mapOf("source" to "when", "target" to "task")),
            ),
        )
    }

    fun runRoutine(context: Context, id: String, reason: String = "manual"): String? {
        val routine = store(context).routine(id) ?: return null
        if (store(context).runs(id, 1).firstOrNull()?.status?.active == true) return null
        val trigger = buildMap<String, Any?> {
            put("type", reason)
            if (routine.conversation == "same") put("session", routine.conversationId)
            if (routine.model.isNotBlank()) put("model", routine.model)
            if (routine.shownTask.isNotBlank()) put("shown", routine.shownTask)
        }
        val runId = engine(context).start(id, routine = true, doc = routineDoc(context, routine), version = 1, trigger = trigger)
        store(context).saveRoutine(routine.copy(lastStatus = RunStatus.running.name))
        launch(context, runId)
        return runId
    }

    // ---- Runs ----

    fun reply(context: Context, runId: String, nodeId: String, approved: Boolean? = null, note: String = "", values: Map<String, Any?>? = null) {
        if (engine(context).reply(runId, nodeId, approved, note, values) == RunStatus.queued) launch(context, runId)
        else store(context).run(runId)?.let { afterRun(context.applicationContext, it) }
    }

    fun cancel(context: Context, runId: String) {
        if (engine(context).cancel(runId)) jobs[runId]?.cancel()
        else store(context).run(runId)?.let { afterRun(context.applicationContext, it) }
    }

    private fun launch(context: Context, runId: String) {
        val app = context.applicationContext
        if (jobs.containsKey(runId)) return
        _working.update { it + 1 }
        AutomationService.keepAlive(app)
        val job = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            try {
                engine(app).execute(runId)
            } finally {
                jobs.remove(runId)
                _working.update { it - 1 }
                store(app).run(runId)?.let {
                    afterRun(app, it)
                    // Answered in the very moment it stopped to wait: it carries on.
                    if (it.status == RunStatus.queued) launch(app, runId)
                }
            }
        }
        jobs[runId] = job
        job.start()
    }

    /** Waits until no run is working. */
    suspend fun awaitIdle() {
        working.first { it == 0 }
    }

    private fun afterRun(context: Context, run: RunRecord) {
        if (run.status == RunStatus.waiting || run.status == RunStatus.queued) return
        if (run.routine) finishRoutine(context, run) else startFollowers(context, run)
    }

    private fun finishRoutine(context: Context, run: RunRecord) {
        val store = store(context)
        val routine = store.routine(run.ownerId) ?: return
        val output = run.step("task")?.output.orEmpty()
        val done = routine.copy(
            runCount = routine.runCount + if (run.status == RunStatus.succeeded) 1 else 0,
            lastRunAt = run.createdAt,
            lastStatus = run.status.name,
            lastOutput = if (run.status == RunStatus.succeeded) output else routine.lastOutput,
        )
        store.saveRoutine(done)
        if (run.status == RunStatus.succeeded) {
            val words = words(context)
            val agent = AgentStore(context).get(routine.agentId)
            store.addDelivery(
                conversationId = if (routine.conversation == "same") routine.conversationId else "${routine.conversationId}-${run.id}",
                title = routine.name.ifBlank { words.routine },
                agentId = agent.id,
                prompt = routine.task,
                reply = output,
            )
            if (routine.notify) workerFor(context) { words }.notify(routine.name.ifBlank { words.routine }, output, routine.id, true)
        }
        if (done.finished) reschedule(context)
    }

    private fun startFollowers(context: Context, run: RunRecord) {
        val depth = (run.trigger["depth"] as? Number)?.toInt() ?: 0
        if (depth >= MAX_CHAIN) return
        val outcome = when (run.status) {
            RunStatus.succeeded -> "succeeded"
            RunStatus.failed -> "failed"
            else -> return
        }
        val body = run.doc.nodes.mapNotNull(FlowNode::id).asReversed().firstNotNullOfOrNull { id ->
            run.step(id)?.takeIf { it.status == StepStatus.succeeded && it.output.isNotBlank() }?.output
        }.orEmpty()
        store(context).workflows().filter { it.id != run.ownerId }.forEach { follower ->
            val trigger = follower.doc.trigger
            val wanted = trigger.text("when")
            if (trigger.text("type") != "workflow" || (trigger.text("source").isNotBlank() && trigger.text("source") != run.ownerId)) return@forEach
            if (wanted != "finished" && wanted != outcome) return@forEach
            runCatching {
                runWorkflow(
                    context, follower.id,
                    trigger = mapOf(
                        "type" to "workflow", "source_id" to run.ownerId, "source_name" to run.doc.name,
                        "status" to outcome, "body" to body, "text" to body, "depth" to depth + 1,
                    ),
                )
            }
        }
    }

    // ---- The clock ----

    /** Works out when each routine and scheduled workflow runs next, and sets the one alarm for the earliest. */
    fun reschedule(context: Context, now: Long = System.currentTimeMillis()) {
        val store = AutomationStore.get(context)
        store.routines().forEach { routine ->
            val wanted = if (routine.paused || routine.finished || routine.schedule.isBlank()) 0L
            else if (routine.nextRunAt > 0) routine.nextRunAt
            else Cron.nextRoutineRun(routine.schedule, now, routine.anchorAt.takeIf { it > 0 } ?: now) ?: 0L
            if (wanted != routine.nextRunAt) store.saveRoutine(routine.copy(nextRunAt = wanted))
        }
        store.workflows().forEach { workflow ->
            val trigger = workflow.doc.trigger
            val expression = Cron.expression(trigger.schedule)
            val wanted = if (trigger.text("type") != "schedule" || Cron.problem(expression) != null) 0L
            else if (workflow.nextRunAt > 0) workflow.nextRunAt
            else Cron.nextRoutineRun(expression, now, now) ?: 0L
            if (wanted != workflow.nextRunAt) store.setNextRun(workflow.id, wanted)
        }
        val earliest = (store.routines().map { it.nextRunAt } + store.workflows().map { it.nextRunAt }).filter { it > 0 }.minOrNull()
        AutomationAlarm.set(context, earliest)
    }

    /** Starts what is due by [now] and works out the next times. */
    fun runDue(context: Context, now: Long = System.currentTimeMillis()) {
        val store = store(context)
        store.routines().filter { it.nextRunAt in 1..now && !it.paused && !it.finished }.forEach { routine ->
            if (routine.catchUp || now - routine.nextRunAt < GRACE_MS) runRoutine(context, routine.id, "schedule")
            val next = Cron.nextRoutineRun(routine.schedule, now, routine.anchorAt.takeIf { it > 0 } ?: now) ?: 0L
            store.routine(routine.id)?.let { store.saveRoutine(it.copy(nextRunAt = next)) }
        }
        store.workflows().filter { it.nextRunAt in 1..now }.forEach { workflow ->
            runCatching { runWorkflow(context, workflow.id, trigger = mapOf("type" to "schedule")) }
            store.setNextRun(workflow.id, Cron.nextRoutineRun(Cron.expression(workflow.doc.trigger.schedule), now, now) ?: 0L)
        }
        reschedule(context, now)
    }
}
