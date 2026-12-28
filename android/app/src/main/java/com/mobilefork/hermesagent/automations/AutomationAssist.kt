package com.mobilefork.hermesagent.automations

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.json.JSONObject

/**
 * The Automations chat bar: what the person asks for in words, made into a routine or a workflow by the active
 * model, with the same instructions Brain's bar uses on the Mac. What comes back is checked like anything
 * else that enters, so a careless answer can never store a broken automation.
 */
object AutomationAssist {
    data class Turn(val owner: Boolean, val text: String)

    data class Request(
        val message: String,
        val current: FlowDoc? = null,
        val routine: Routine? = null,
        val agents: List<String> = emptyList(),
        val history: List<Turn> = emptyList(),
        val language: String = "en",
        /** Switched on beside the message: what the automation does researches, or goes on until it is finished. */
        val research: Boolean = false,
        val untilDone: Boolean = false,
    )

    data class Result(val action: String, val reply: String, val workflow: FlowDoc? = null, val routine: Routine? = null)

    private const val ROUTINE_SHAPE = """A ROUTINE is one agent task done on a schedule. It is JSON:
  {"name": str, "task": what the agent does, "schedule": str, "agent": str, "deliver": [str], "conversation": str}
  schedule:     one of  "m h dom mon dow"      a five-field cron line (weekdays: 0 = Sunday, "1-5" = Monday to Friday)
                        "every 30m" | "every 2h" | "every 3d"          an interval
                        "YYYY-MM-DDTHH:MM"     once, at that local time
  agent:        "" (the default agent) or an agent name from the list
  deliver:      ["notification"] to notify the owner's phone, [] keeps the results in the app only
  conversation: "new" (each run is a conversation of its own) or "same" (every run continues one conversation)"""

    private const val WORKFLOW_SHAPE = """A workflow is JSON: {"name": str, "description": str, "nodes": [...], "edges": [...]}.
Every node: {"id": short id like "n1", "kind": str, "title": str (may be ""), "config": {...}}.
Exactly ONE node has kind "trigger"; its config:
  {"type": "manual"|"schedule"|"workflow",
   "schedule": {"mode": "daily"|"weekdays"|"weekly"|"hourly"|"cron", "time": "HH:MM",
                "weekday": 0-6 (0 = Monday), "minute": 0-59, "cron": "m h dom mon dow"},
   "source": str (workflow trigger: the other workflow's id), "when": "succeeded"|"failed"|"finished"}
Step kinds and their config:
  agent:     {"agent": "" (the default agent) or an agent name from the list, "task": what to do, in full sentences,
              "timeout_min": 1-240}
  llm:       {"prompt": str, "system": str, "json": bool}            one model call, no tools
  condition: {"rule": str}  edges out of it carry "branch": "yes"|"no". The rule names values by path, WITHOUT
             braces: "output > 1000", "steps.n2.output contains \"urgent\"", "count > 2";
             a step that feeds a condition should end its output with just the value the rule compares
  approval:  {"message": what the owner approves}                      the run waits for the owner
  answer:    {"message": str, "fields": [{"key": str, "label": str, "type": "text"|"number"|"boolean"|"list",
              "options": [str], "required": bool}]}                    the run waits for the owner's answer
  output:    {"channel": "notification", "message": str}               a notification on the owner's phone
Edges: {"source": node id, "target": node id, "branch": "yes"|"no" only out of a condition, else null}.
Text fields may use {{input}} (the previous step's output), {{steps.<id>.output}}, {{trigger.body}}, {{date}}."""

    fun instructions(request: Request, now: LocalDateTime = LocalDateTime.now()): String {
        val open = when {
            request.current != null -> "The workflow open on the page: " + jsonOf(brief(request.current)).toString()
            request.routine != null -> "Open on the page is a routine: " + JSONObject(request.routine.let {
                mapOf("name" to it.name, "task" to it.task, "schedule" to it.schedule, "agent" to request.agentName(it.agentId), "conversation" to it.conversation)
            }).toString()
            else -> "Nothing is open on the page."
        }
        return """You build automations in Hermes, the owner's AI agent app on their phone. Turn what the owner asks for into a routine or a workflow.

$ROUTINE_SHAPE

$WORKFLOW_SHAPE

Choose the smallest thing that does the job: a routine when the owner asks for a routine, or wants one task done on a schedule (again and again, or once at a set time); a workflow when they ask for one, or when it needs several steps, a check, an approval, or a trigger other than a schedule.

Now it is ${now.format(DateTimeFormatter.ofPattern("EEEE yyyy-MM-dd HH:mm", Locale.ENGLISH))}, the owner's local time.
The owner's agents: ${request.agents.joinToString(", ").ifBlank { "(only the default agent)" }}.
$open

Answer with ONE JSON object and nothing else:
{"action": "create"|"update"|"answer", "reply": str, "routine": {...} or null, "workflow": {...} or null}
- "create": a new automation, as "routine" OR "workflow", never both. "update": the open one changed as asked; send
  the WHOLE of it, and keep the ids of the workflow nodes you keep. "answer": neither (a question, or a request too
  unclear to build: ask what is missing).
- Prefer "update" when the owner asks to change, extend, finish or fix what is open; "create" when they describe
  something new.
- "reply": one or two short sentences in the owner's language (${request.language}) saying what you made and when
  it runs, or your question. Plain text, no markdown, and never the names of JSON fields: speak as to a person.
- Write names, titles, tasks and messages in the owner's language. Give it a short, specific name.
- An agent's task is a complete instruction an agent can follow alone: what to look at, what to produce.
- A routine needs a time: when the owner gave none and none follows from their words, ask for it.${request.wishes()}"""
    }

    private fun Request.wishes() = buildString {
        if (research) append("\n- The owner wants research: have its tasks search several independent sources, compare them and give the links.")
        if (untilDone) append("\n- The owner wants it carried through: have its tasks go on until everything is finished.")
    }

    private fun Request.agentName(id: String) = if (id.isBlank()) "" else agents.firstOrNull { it == id } ?: id

    fun input(request: Request): String =
        (request.history.takeLast(8).map { (if (it.owner) "Owner: " else "You: ") + it.text } + "Owner: ${request.message}").joinToString("\n\n")

    private fun brief(doc: FlowDoc): Map<String, Any?> = mapOf(
        "name" to doc.name,
        "description" to doc.description,
        "nodes" to doc.nodes.filterNot { it.kind.visual }.map { mapOf("id" to it.id, "kind" to it.kind.key, "title" to it.title, "config" to it.config) },
        "edges" to doc.edges.map { mapOf("source" to it.source, "target" to it.target, "branch" to it.branch) },
    )

    /** Columns by step order, a row per branch; a node the open workflow already had keeps its place. */
    fun layOut(raw: Map<*, *>, keep: FlowDoc?): Map<String, Any?> {
        val nodes = (raw["nodes"] as? List<*>).orEmpty().filterIsInstance<Map<*, *>>().filter { it["id"] is String }
        val edges = (raw["edges"] as? List<*>).orEmpty().filterIsInstance<Map<*, *>>()
        val depth = nodes.associate { it["id"] as String to 0 }.toMutableMap()
        repeat(nodes.size) {
            edges.forEach { edge ->
                val source = depth[edge["source"]] ?: return@forEach
                val target = edge["target"] as? String ?: return@forEach
                if (target in depth && depth.getValue(target) < source + 1) depth[target] = source + 1
            }
        }
        val rows = mutableMapOf<Int, Int>()
        val placed = nodes.sortedBy { depth[it["id"]] }.map { node ->
            val id = node["id"] as String
            val old = keep?.node(id)
            val column = depth[id] ?: 0
            val (x, y) = if (old != null) old.x to old.y else {
                val row = rows.getOrDefault(column, 0).also { rows[column] = it + 1 }
                column * 340f to row * 160f
            }
            node.entries.associate { it.key.toString() to it.value } + mapOf("x" to x, "y" to y)
        }
        return raw.entries.associate { it.key.toString() to it.value } + ("nodes" to placed)
    }

    /** The JSON object in a model's answer, also when it wrapped it in words. */
    internal fun json(text: String): Map<*, *>? {
        val bare = text.trim().let { Regex("^```(?:json)?\\s*(.*?)\\s*```$", RegexOption.DOT_MATCHES_ALL).find(it)?.groupValues?.get(1) ?: it }
        val start = bare.indexOf('{')
        val end = bare.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return runCatching { plainJson(JSONObject(bare.substring(start, end + 1))) as Map<*, *> }.getOrNull()
    }

    /** The model's answer as something the page can act on; anything unusable becomes a plain reply. */
    fun outcome(text: String, request: Request, agentIds: Map<String, String>): Result {
        val raw = json(text) ?: return Result("answer", "")
        var action = (raw["action"] as? String)?.takeIf { it in setOf("create", "update", "answer") } ?: "answer"
        val reply = (raw["reply"] as? String).orEmpty().trim().take(1_000)
        if (action == "answer") return Result("answer", reply)
        val routineRaw = raw["routine"] as? Map<*, *>
        if (action == "update" && (if (routineRaw != null) request.routine else request.current) == null) action = "create"
        if (routineRaw != null) {
            val keep = request.routine.takeIf { action == "update" }
            val task = ((routineRaw["task"] as? String) ?: keep?.task).orEmpty().trim().take(20_000)
            val schedule = Cron.scheduleText((routineRaw["schedule"] as? String) ?: keep?.schedule.orEmpty())
            if (task.isEmpty() || schedule.isEmpty()) return Result("answer", "")
            val agentName = (routineRaw["agent"] as? String).orEmpty()
            val deliver = (routineRaw["deliver"] as? List<*>)
            val base = keep ?: Routine(id = "")
            return Result(
                action, reply,
                routine = base.copy(
                    name = ((routineRaw["name"] as? String) ?: base.name).trim().take(200),
                    task = task,
                    schedule = schedule,
                    agentId = agentIds[agentName.lowercase()] ?: base.agentId,
                    notify = deliver?.contains("notification") ?: base.notify,
                    conversation = if ((routineRaw["conversation"] ?: base.conversation) == "same") "same" else "new",
                ),
            )
        }
        val doc = raw["workflow"] as? Map<*, *> ?: return Result("answer", reply)
        val keep = request.current.takeIf { action == "update" }
        var built = normalizeFlow(layOut(doc, keep))
        if (keep != null) built = built.copy(viewport = keep.viewport, nodes = built.nodes + keep.nodes.filter { it.kind.visual })
        return Result(action, reply, workflow = built)
    }
}
