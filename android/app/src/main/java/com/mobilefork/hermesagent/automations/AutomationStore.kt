package com.mobilefork.hermesagent.automations

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject

data class WorkflowRecord(
    val id: String,
    val doc: FlowDoc,
    val version: Int,
    val createdAt: Long,
    val updatedAt: Long,
    /** When its schedule runs next; 0 when it has none. */
    val nextRunAt: Long = 0L,
)

data class VersionRecord(val version: Int, val doc: FlowDoc, val createdAt: Long, val diff: FlowDiff)

data class RunRecord(
    val id: String,
    /** A workflow's id or a routine's id; [routine] tells which. */
    val ownerId: String,
    val routine: Boolean,
    val mode: String,
    val startNode: String,
    val status: RunStatus,
    val trigger: Map<String, Any?>,
    /** The workflow as it was when the run began; a routine's run keeps a two-step copy of itself. */
    val doc: FlowDoc,
    val version: Int,
    val createdAt: Long,
    val startedAt: Long = 0L,
    val finishedAt: Long = 0L,
    val error: String = "",
    val waitingNode: String = "",
    val cancel: Boolean = false,
    val steps: List<StepState> = emptyList(),
) {
    fun step(nodeId: String): StepState? = steps.firstOrNull { it.nodeId == nodeId }
}

/** A routine's result waiting to be written into its conversation by the chat, the one owner of conversations. */
data class ChatDelivery(
    val id: Long,
    val conversationId: String,
    val title: String,
    val agentId: String,
    val prompt: String,
    val reply: String,
    val createdAt: Long,
)

/**
 * Where workflows, their versions, routines and every run are kept: one SQLite file. Every change raises
 * [revision], so the pages follow it without asking again.
 */
class AutomationStore private constructor(context: Context) {
    private val helper = object : SQLiteOpenHelper(context.applicationContext, DB_NAME, null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE workflows (id TEXT PRIMARY KEY, doc TEXT NOT NULL, version INTEGER NOT NULL, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, next_run_at INTEGER NOT NULL DEFAULT 0)")
            db.execSQL("CREATE TABLE versions (workflow_id TEXT NOT NULL, version INTEGER NOT NULL, doc TEXT NOT NULL, created_at INTEGER NOT NULL, PRIMARY KEY (workflow_id, version))")
            db.execSQL("CREATE TABLE routines (id TEXT PRIMARY KEY, data TEXT NOT NULL)")
            db.execSQL("CREATE TABLE runs (id TEXT PRIMARY KEY, owner_id TEXT NOT NULL, routine INTEGER NOT NULL, mode TEXT NOT NULL, start_node TEXT NOT NULL, status TEXT NOT NULL, trigger TEXT NOT NULL, doc TEXT NOT NULL, version INTEGER NOT NULL, created_at INTEGER NOT NULL, started_at INTEGER NOT NULL DEFAULT 0, finished_at INTEGER NOT NULL DEFAULT 0, error TEXT NOT NULL DEFAULT '', waiting_node TEXT NOT NULL DEFAULT '', cancel INTEGER NOT NULL DEFAULT 0)")
            db.execSQL("CREATE INDEX runs_owner ON runs (owner_id, created_at)")
            db.execSQL("CREATE TABLE steps (run_id TEXT NOT NULL, node_id TEXT NOT NULL, status TEXT NOT NULL, output TEXT NOT NULL DEFAULT '', data TEXT, error TEXT NOT NULL DEFAULT '', started_at INTEGER NOT NULL DEFAULT 0, finished_at INTEGER NOT NULL DEFAULT 0, PRIMARY KEY (run_id, node_id))")
            db.execSQL("CREATE TABLE deliveries (id INTEGER PRIMARY KEY AUTOINCREMENT, conversation_id TEXT NOT NULL, title TEXT NOT NULL, agent_id TEXT NOT NULL, prompt TEXT NOT NULL, reply TEXT NOT NULL, created_at INTEGER NOT NULL)")
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }
    private val db: SQLiteDatabase get() = helper.writableDatabase
    private val _revision = MutableStateFlow(0L)
    val revision: StateFlow<Long> = _revision.asStateFlow()

    private fun changed() = _revision.update { it + 1 }

    private inline fun <T> Cursor.all(read: (Cursor) -> T): List<T> = use { buildList { while (it.moveToNext()) add(read(it)) } }

    private fun Cursor.str(column: String) = getString(getColumnIndexOrThrow(column)) ?: ""
    private fun Cursor.long(column: String) = getLong(getColumnIndexOrThrow(column))

    // ---- Workflows ----

    private fun workflowOf(c: Cursor) = WorkflowRecord(
        c.str("id"), flowFromJson(c.str("doc")), c.long("version").toInt(), c.long("created_at"), c.long("updated_at"), c.long("next_run_at"),
    )

    @Synchronized
    fun workflows(): List<WorkflowRecord> = db.rawQuery("SELECT * FROM workflows ORDER BY updated_at DESC", null).all(::workflowOf)

    @Synchronized
    fun workflow(id: String): WorkflowRecord? =
        db.rawQuery("SELECT * FROM workflows WHERE id = ?", arrayOf(id)).all(::workflowOf).firstOrNull()

    @Synchronized
    fun createWorkflow(doc: FlowDoc, now: Long = System.currentTimeMillis()): WorkflowRecord {
        val id = newFlowId("wf")
        db.insertOrThrow("workflows", null, ContentValues().apply {
            put("id", id); put("doc", doc.toJson()); put("version", 1); put("created_at", now); put("updated_at", now)
        })
        addVersion(id, 1, doc, now)
        changed()
        return workflow(id)!!
    }

    /** Saves the document; a change of its shape (not of where things stand) makes a new version. */
    @Synchronized
    fun saveWorkflow(id: String, doc: FlowDoc, now: Long = System.currentTimeMillis()): WorkflowRecord? {
        val current = workflow(id) ?: return null
        val newVersion = !sameFlow(current.doc, doc)
        val version = if (newVersion) current.version + 1 else current.version
        db.update("workflows", ContentValues().apply {
            put("doc", doc.toJson()); put("version", version); put("updated_at", now)
        }, "id = ?", arrayOf(id))
        if (newVersion) addVersion(id, version, doc, now)
        changed()
        return workflow(id)
    }

    @Synchronized
    fun setNextRun(id: String, at: Long) {
        db.update("workflows", ContentValues().apply { put("next_run_at", at) }, "id = ?", arrayOf(id))
    }

    private fun addVersion(id: String, version: Int, doc: FlowDoc, now: Long) {
        db.insertWithOnConflict("versions", null, ContentValues().apply {
            put("workflow_id", id); put("version", version); put("doc", doc.toJson()); put("created_at", now)
        }, SQLiteDatabase.CONFLICT_REPLACE)
        db.delete("versions", "workflow_id = ? AND version <= ?", arrayOf(id, (version - MAX_VERSIONS).toString()))
    }

    @Synchronized
    fun versions(id: String): List<VersionRecord> {
        val rows = db.rawQuery("SELECT * FROM versions WHERE workflow_id = ? ORDER BY version ASC", arrayOf(id))
            .all { Triple(it.long("version").toInt(), flowFromJson(it.str("doc")), it.long("created_at")) }
        return rows.mapIndexed { index, (version, doc, at) ->
            VersionRecord(version, doc, at, diffFlows(rows.getOrNull(index - 1)?.second, doc))
        }.reversed()
    }

    @Synchronized
    fun restoreVersion(id: String, version: Int): WorkflowRecord? {
        val old = versions(id).firstOrNull { it.version == version } ?: return null
        val current = workflow(id) ?: return null
        return saveWorkflow(id, old.doc.copy(viewport = current.doc.viewport))
    }

    @Synchronized
    fun deleteWorkflow(id: String) {
        db.delete("workflows", "id = ?", arrayOf(id))
        db.delete("versions", "workflow_id = ?", arrayOf(id))
        deleteRunsOf(id)
        changed()
    }

    // ---- Routines ----

    @Synchronized
    fun routines(): List<Routine> =
        db.rawQuery("SELECT data FROM routines", null).all { Routine.fromJson(it.getString(0)) }.sortedByDescending { it.updatedAt }

    @Synchronized
    fun routine(id: String): Routine? =
        db.rawQuery("SELECT data FROM routines WHERE id = ?", arrayOf(id)).all { Routine.fromJson(it.getString(0)) }.firstOrNull()

    @Synchronized
    fun saveRoutine(routine: Routine): Routine {
        val stored = routine.copy(id = routine.id.ifBlank { newFlowId("rt") })
        db.insertWithOnConflict("routines", null, ContentValues().apply {
            put("id", stored.id); put("data", stored.toJson())
        }, SQLiteDatabase.CONFLICT_REPLACE)
        changed()
        return stored
    }

    @Synchronized
    fun deleteRoutine(id: String) {
        db.delete("routines", "id = ?", arrayOf(id))
        deleteRunsOf(id)
        changed()
    }

    // ---- Runs ----

    private fun runOf(c: Cursor) = RunRecord(
        id = c.str("id"), ownerId = c.str("owner_id"), routine = c.long("routine") == 1L, mode = c.str("mode"),
        startNode = c.str("start_node"), status = RunStatus.valueOf(c.str("status")),
        trigger = plainJson(JSONObject(c.str("trigger"))) as Map<String, Any?>, doc = flowFromJson(c.str("doc")),
        version = c.long("version").toInt(), createdAt = c.long("created_at"), startedAt = c.long("started_at"),
        finishedAt = c.long("finished_at"), error = c.str("error"), waitingNode = c.str("waiting_node"),
        cancel = c.long("cancel") == 1L,
    )

    private fun stepOf(c: Cursor) = StepState(
        nodeId = c.str("node_id"), status = StepStatus.valueOf(c.str("status")), output = c.str("output"),
        data = c.getString(c.getColumnIndexOrThrow("data"))?.let { plainJson(JSONObject(it)) as? Map<String, Any?> },
        error = c.str("error"), startedAt = c.long("started_at"), finishedAt = c.long("finished_at"),
    )

    @Synchronized
    fun createRun(ownerId: String, routine: Boolean, doc: FlowDoc, version: Int, mode: String, startNode: String, trigger: Map<String, Any?>, now: Long = System.currentTimeMillis()): String {
        val id = "run_" + UUID.randomUUID().toString().replace("-", "").take(12)
        db.insertOrThrow("runs", null, ContentValues().apply {
            put("id", id); put("owner_id", ownerId); put("routine", if (routine) 1 else 0); put("mode", mode)
            put("start_node", startNode); put("status", RunStatus.queued.name); put("trigger", jsonOf(trigger).toString())
            put("doc", doc.toJson()); put("version", version); put("created_at", now)
        })
        val stale = db.rawQuery("SELECT id FROM runs WHERE owner_id = ? ORDER BY created_at DESC LIMIT -1 OFFSET ?", arrayOf(ownerId, MAX_RUNS.toString())).all { it.getString(0) }
        stale.forEach(::deleteRun)
        changed()
        return id
    }

    @Synchronized
    fun run(id: String): RunRecord? {
        val run = db.rawQuery("SELECT * FROM runs WHERE id = ?", arrayOf(id)).all(::runOf).firstOrNull() ?: return null
        return run.copy(steps = db.rawQuery("SELECT * FROM steps WHERE run_id = ? ORDER BY started_at, rowid", arrayOf(id)).all(::stepOf))
    }

    @Synchronized
    fun runs(ownerId: String, limit: Int = 50): List<RunRecord> =
        db.rawQuery("SELECT * FROM runs WHERE owner_id = ? ORDER BY created_at DESC LIMIT ?", arrayOf(ownerId, limit.toString())).all(::runOf)
            .map { run -> run.copy(steps = db.rawQuery("SELECT * FROM steps WHERE run_id = ?", arrayOf(run.id)).all(::stepOf)) }

    @Synchronized
    fun activeRuns(): List<RunRecord> =
        db.rawQuery("SELECT * FROM runs WHERE status IN ('queued', 'running', 'waiting') ORDER BY created_at", null).all(::runOf)

    @Synchronized
    fun lastRun(ownerId: String): RunRecord? =
        db.rawQuery("SELECT * FROM runs WHERE owner_id = ? ORDER BY created_at DESC LIMIT 1", arrayOf(ownerId)).all(::runOf).firstOrNull()

    @Synchronized
    fun updateRun(id: String, status: RunStatus? = null, startedAt: Long? = null, finishedAt: Long? = null, error: String? = null, waitingNode: String? = null, cancel: Boolean? = null) {
        val values = ContentValues().apply {
            status?.let { put("status", it.name) }
            startedAt?.let { put("started_at", it) }
            finishedAt?.let { put("finished_at", it) }
            error?.let { put("error", it) }
            waitingNode?.let { put("waiting_node", it) }
            cancel?.let { put("cancel", if (it) 1 else 0) }
        }
        if (values.size() > 0) db.update("runs", values, "id = ?", arrayOf(id))
        changed()
    }

    @Synchronized
    fun setStep(runId: String, step: StepState) {
        db.insertWithOnConflict("steps", null, ContentValues().apply {
            put("run_id", runId); put("node_id", step.nodeId); put("status", step.status.name); put("output", step.output)
            put("data", step.data?.let { jsonOf(it).toString() }); put("error", step.error)
            put("started_at", step.startedAt); put("finished_at", step.finishedAt)
        }, SQLiteDatabase.CONFLICT_REPLACE)
        changed()
    }

    /** The newest output of each step from earlier runs, for a run that starts in the middle. */
    @Synchronized
    fun lastOutputs(ownerId: String, beforeRun: String): Map<String, StepState> {
        val found = linkedMapOf<String, StepState>()
        db.rawQuery(
            "SELECT steps.* FROM steps JOIN runs ON runs.id = steps.run_id WHERE runs.owner_id = ? AND runs.id != ? AND steps.status = 'succeeded' ORDER BY runs.created_at DESC",
            arrayOf(ownerId, beforeRun),
        ).all(::stepOf).forEach { found.putIfAbsent(it.nodeId, it) }
        return found
    }

    private fun deleteRun(id: String) {
        db.delete("steps", "run_id = ?", arrayOf(id))
        db.delete("runs", "id = ?", arrayOf(id))
    }

    private fun deleteRunsOf(ownerId: String) {
        db.rawQuery("SELECT id FROM runs WHERE owner_id = ?", arrayOf(ownerId)).all { it.getString(0) }.forEach(::deleteRun)
    }

    // ---- Results for the chat ----

    @Synchronized
    fun addDelivery(conversationId: String, title: String, agentId: String, prompt: String, reply: String, now: Long = System.currentTimeMillis()) {
        db.insertOrThrow("deliveries", null, ContentValues().apply {
            put("conversation_id", conversationId); put("title", title); put("agent_id", agentId)
            put("prompt", prompt); put("reply", reply); put("created_at", now)
        })
        changed()
    }

    @Synchronized
    fun deliveries(): List<ChatDelivery> = db.rawQuery("SELECT * FROM deliveries ORDER BY id", null).all {
        ChatDelivery(it.long("id"), it.str("conversation_id"), it.str("title"), it.str("agent_id"), it.str("prompt"), it.str("reply"), it.long("created_at"))
    }

    @Synchronized
    fun removeDelivery(id: Long) {
        db.delete("deliveries", "id = ?", arrayOf(id.toString()))
    }

    companion object {
        private const val DB_NAME = "automations.db"
        const val MAX_VERSIONS = 50
        const val MAX_RUNS = 200

        @Volatile
        private var instance: AutomationStore? = null

        /** One store per process: the scheduler, the runs and the pages share it, and its revision. */
        fun get(context: Context): AutomationStore =
            // Asked again inside the lock: two that ask at once would each make its own, and both create the tables.
            made(context) ?: synchronized(this) { made(context) ?: AutomationStore(context).also { instance = it } }

        private fun made(context: Context): AutomationStore? = instance?.takeIf { it.owner === context.applicationContext }
    }

    private val owner: Context = context.applicationContext
}
