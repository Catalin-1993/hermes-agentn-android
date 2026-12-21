package com.mobilefork.hermesagent.automations

import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.util.UUID
import kotlin.math.floor

/**
 * The workflow document: what the canvas saves and the engine runs. It is the same document Brain on the
 * Mac keeps (`plugins/workflows/core/model.py`), so a workflow exported on one opens on the other.
 *
 * [normalizeFlow] is the one door a document comes in through: unknown kinds and fields are dropped, every
 * value takes its type, and links that touch a visual item, repeat another or close a loop are removed.
 */
enum class NodeKind(val key: String, val visual: Boolean = false) {
    Trigger("trigger"),
    Agent("agent"),
    Llm("llm"),
    Image("image"),
    Video("video"),
    Condition("condition"),
    Approval("approval"),
    Answer("answer"),
    Output("output"),
    Text("text", visual = true),
    Note("note", visual = true),
    Shape("shape", visual = true);

    companion object {
        fun of(key: Any?): NodeKind? = entries.firstOrNull { it.key == key }
        val Steps = listOf(Agent, Llm, Image, Video, Condition, Approval, Answer, Output)
        val Visuals = listOf(Text, Note, Shape)
    }
}

object FlowChoices {
    val triggers = listOf("manual", "schedule", "webhook", "github", "discord", "telegram", "slack", "workflow")

    /** What can start a workflow on the phone; the others need Brain's gateway, which runs on a computer. */
    val phoneTriggers = setOf("manual", "schedule", "workflow")
    val outcomes = listOf("succeeded", "failed", "finished")
    val scheduleModes = listOf("daily", "weekdays", "weekly", "hourly", "cron")
    val fieldTypes = listOf("text", "number", "boolean", "list")
    val channels = listOf("notification", "chat", "github", "discord", "telegram", "slack")
    val shapes = listOf("rectangle", "ellipse", "diamond")
    val colors = listOf("default", "yellow", "green", "blue", "purple", "red", "orange")
    val imageAspects = listOf("landscape", "square", "portrait")
    val videoAspects = listOf("16:9", "9:16", "1:1", "4:3", "3:4", "3:2", "2:3", "21:9")
    val resolutions = listOf("480p", "540p", "720p", "768p", "1080p")
}

data class FlowNode(
    val id: String,
    val kind: NodeKind,
    val title: String = "",
    val x: Float = 0f,
    val y: Float = 0f,
    /** Visual items only; a step's card always has one size. */
    val w: Float = 0f,
    val h: Float = 0f,
    val config: Map<String, Any?> = emptyMap(),
) {
    val width: Float get() = if (kind.visual) w else CARD_W
    val height: Float get() = if (kind.visual) h else CARD_H

    fun text(key: String): String = config[key] as? String ?: ""
    fun int(key: String): Int = (config[key] as? Number)?.toInt() ?: 0
    fun flag(key: String): Boolean = config[key] == true

    @Suppress("UNCHECKED_CAST")
    val schedule: Map<String, Any?> get() = config["schedule"] as? Map<String, Any?> ?: emptyMap()

    val fields: List<AnswerField>
        get() = (config["fields"] as? List<*>).orEmpty().mapNotNull { (it as? Map<*, *>)?.let(AnswerField::from) }

    val events: List<String> get() = (config["events"] as? List<*>).orEmpty().filterIsInstance<String>()

    companion object {
        const val CARD_W = 264f
        const val CARD_H = 104f
    }
}

data class AnswerField(
    val key: String,
    val label: String,
    val type: String = "text",
    val required: Boolean = true,
    val options: List<String> = emptyList(),
) {
    fun toMap(): Map<String, Any?> =
        mapOf("key" to key, "label" to label, "type" to type, "required" to required, "options" to options)

    companion object {
        fun from(map: Map<*, *>) = AnswerField(
            key = map["key"] as? String ?: "",
            label = map["label"] as? String ?: "",
            type = map["type"] as? String ?: "text",
            required = map["required"] != false,
            options = (map["options"] as? List<*>).orEmpty().filterIsInstance<String>(),
        )
    }
}

/** A link from one step to another; [branch] is "yes" or "no" when it leaves a condition. */
data class FlowEdge(val id: String, val source: String, val target: String, val branch: String? = null)

data class FlowViewport(val x: Float = 0f, val y: Float = 0f, val zoom: Float = 1f)

data class FlowDoc(
    val name: String,
    val description: String = "",
    val nodes: List<FlowNode>,
    val edges: List<FlowEdge> = emptyList(),
    val viewport: FlowViewport = FlowViewport(),
) {
    val trigger: FlowNode get() = nodes.first { it.kind == NodeKind.Trigger }
    val steps: List<FlowNode> get() = nodes.filter { !it.kind.visual && it.kind != NodeKind.Trigger }

    fun node(id: String?): FlowNode? = nodes.firstOrNull { it.id == id }
}

internal const val MAX_NODES = 200
private const val MAX_TEXT = 20_000
private val TIME = Regex("^([01]\\d|2[0-3]):([0-5]\\d)$")
private val ID = Regex("^[A-Za-z0-9_-]{1,64}$")
private val EVENT = Regex("^[a-z_]{1,40}(\\.[a-z_]{1,40})?$")

fun newFlowId(prefix: String): String = "${prefix}_" + UUID.randomUUID().toString().replace("-", "").take(10)

private fun Map<*, *>.str(key: String, limit: Int = MAX_TEXT): String = (this[key] as? String).orEmpty().take(limit)

private fun Map<*, *>.choice(key: String, options: List<String>, default: String): String =
    (this[key] as? String)?.takeIf { it in options } ?: default

private fun Map<*, *>.num(key: String, default: Double, low: Double, high: Double): Double {
    val raw = this[key]
    val number = (raw as? Number)?.toDouble() ?: (raw as? String)?.trim()?.toDoubleOrNull() ?: return default
    return if (number.isNaN()) default else number.coerceIn(low, high)
}

private fun Map<*, *>.whole(key: String, default: Int, low: Int, high: Int): Int =
    num(key, default.toDouble(), low.toDouble(), high.toDouble()).toInt()

private fun scheduleConfig(raw: Any?): Map<String, Any?> {
    val map = raw as? Map<*, *> ?: emptyMap<String, Any?>()
    return mapOf(
        "mode" to map.choice("mode", FlowChoices.scheduleModes, "daily"),
        "time" to ((map["time"] as? String)?.takeIf(TIME::matches) ?: "09:00"),
        // 0 = Monday … 6 = Sunday, the order the week is shown in.
        "weekday" to map.whole("weekday", 0, 0, 6),
        "minute" to map.whole("minute", 0, 0, 59),
        "cron" to map.str("cron", 120).trim(),
    )
}

/** Lower case without diacritics: "Număr" and "numar" name the same field. */
fun fold(text: String): String =
    Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

fun answerFieldKey(label: String, index: Int): String =
    fold(label.trim()).replace(Regex("[^a-z0-9_]+"), "_").trim('_').take(40).ifEmpty { "field_${index + 1}" }

private fun answerFields(raw: Any?): List<Map<String, Any?>> {
    val seen = mutableSetOf<String>()
    return (raw as? List<*>).orEmpty().take(30).mapIndexedNotNull { index, item ->
        val map = item as? Map<*, *> ?: return@mapIndexedNotNull null
        val label = map.str("label", 120).trim().ifEmpty { "Câmp ${index + 1}" }
        val key = answerFieldKey(map.str("key", 40).trim().ifEmpty { label }, index)
        if (!seen.add(key)) return@mapIndexedNotNull null
        AnswerField(
            key = key,
            label = label,
            type = map.choice("type", FlowChoices.fieldTypes, "text"),
            required = map["required"] != false,
            options = (map["options"] as? List<*>).orEmpty().filterIsInstance<String>()
                .map { it.trim().take(120) }.filter { it.isNotEmpty() }.take(50),
        ).toMap()
    }
}

private fun configFor(kind: NodeKind, raw: Any?): Map<String, Any?> {
    val map = raw as? Map<*, *> ?: emptyMap<String, Any?>()
    return when (kind) {
        NodeKind.Trigger -> mapOf(
            "type" to map.choice("type", FlowChoices.triggers, "manual"),
            "schedule" to scheduleConfig(map["schedule"]),
            "filter" to map.str("filter", 400),
            "repository" to map.str("repository", 200).trim(),
            "events" to (map["events"] as? List<*>).orEmpty().filterIsInstance<String>()
                .map { it.trim().lowercase() }.filter(EVENT::matches).distinct().take(20),
            "channel" to map.str("channel", 200).trim(),
            "pass_through" to (map["pass_through"] == true),
            "source" to map.str("source", 64).trim(),
            "when" to map.choice("when", FlowChoices.outcomes, "succeeded"),
        )
        NodeKind.Agent -> mapOf(
            "agent" to map.str("agent", 64),
            "task" to map.str("task"),
            "timeout_min" to map.whole("timeout_min", 30, 1, 240),
        )
        NodeKind.Llm -> mapOf(
            "prompt" to map.str("prompt"),
            "system" to map.str("system"),
            "model" to map.str("model", 200),
            "json" to (map["json"] == true),
        )
        NodeKind.Image -> mapOf(
            "prompt" to map.str("prompt"),
            "source" to map.str("source", 2_000),
            "aspect_ratio" to map.choice("aspect_ratio", FlowChoices.imageAspects, "landscape"),
        )
        NodeKind.Video -> mapOf(
            "prompt" to map.str("prompt"),
            "source" to map.str("source", 2_000),
            "aspect_ratio" to map.choice("aspect_ratio", FlowChoices.videoAspects, "16:9"),
            "resolution" to map.choice("resolution", FlowChoices.resolutions, "720p"),
            "duration" to map.whole("duration", 0, 0, 60),
        )
        NodeKind.Condition -> mapOf("rule" to map.str("rule", 2_000))
        NodeKind.Approval -> mapOf("message" to map.str("message", 4_000))
        NodeKind.Answer -> mapOf("message" to map.str("message", 4_000), "fields" to answerFields(map["fields"]))
        NodeKind.Output -> mapOf(
            "channel" to map.choice("channel", FlowChoices.channels, "notification"),
            "message" to map.str("message"),
            "target" to map.str("target", 300),
        )
        NodeKind.Text -> mapOf("text" to map.str("text", 4_000), "size" to map.whole("size", 20, 10, 96))
        NodeKind.Note -> mapOf("text" to map.str("text", 4_000), "color" to map.choice("color", FlowChoices.colors, "yellow"))
        NodeKind.Shape -> mapOf(
            "shape" to map.choice("shape", FlowChoices.shapes, "rectangle"),
            "color" to map.choice("color", FlowChoices.colors, "default"),
            "label" to map.str("label", 200),
        )
    }
}

private fun nodeFrom(raw: Any?): FlowNode? {
    val map = raw as? Map<*, *> ?: return null
    val kind = NodeKind.of(map["kind"]) ?: return null
    val (width, height) = when (kind) {
        NodeKind.Text -> 240.0 to 48.0
        NodeKind.Note -> 220.0 to 160.0
        else -> 200.0 to 140.0
    }
    return FlowNode(
        id = (map["id"] as? String)?.takeIf(ID::matches) ?: newFlowId("n"),
        kind = kind,
        title = map.str("title", 120),
        x = map.num("x", 0.0, -1e5, 1e5).toFloat(),
        y = map.num("y", 0.0, -1e5, 1e5).toFloat(),
        w = if (kind.visual) map.num("w", width, 40.0, 4_000.0).toFloat() else 0f,
        h = if (kind.visual) map.num("h", height, 24.0, 4_000.0).toFloat() else 0f,
        config = configFor(kind, map["config"]),
    )
}

/** True when [target] already reaches [source]: a new link from source to target would close a loop. */
internal fun createsLoop(edges: List<FlowEdge>, source: String, target: String): Boolean {
    val outgoing = edges.groupBy({ it.source }, { it.target })
    val stack = ArrayDeque(listOf(target))
    val seen = mutableSetOf<String>()
    while (stack.isNotEmpty()) {
        val current = stack.removeLast()
        if (current == source) return true
        if (seen.add(current)) stack.addAll(outgoing[current].orEmpty())
    }
    return false
}

/** Why a link cannot be made, as false; a visual item, the trigger as a target and a loop are refused. */
fun canConnect(doc: FlowDoc, source: String, target: String): Boolean {
    val from = doc.node(source) ?: return false
    val to = doc.node(target) ?: return false
    return from.id != to.id && !from.kind.visual && !to.kind.visual && to.kind != NodeKind.Trigger &&
        !createsLoop(doc.edges, source, target)
}

private fun edgesFrom(raw: Any?, nodes: List<FlowNode>): List<FlowEdge> {
    val edges = mutableListOf<FlowEdge>()
    (raw as? List<*>).orEmpty().forEach { item ->
        val map = item as? Map<*, *> ?: return@forEach
        val doc = FlowDoc(name = "", nodes = nodes, edges = edges)
        val source = doc.node(map["source"] as? String) ?: return@forEach
        val target = doc.node(map["target"] as? String) ?: return@forEach
        if (!canConnect(doc, source.id, target.id)) return@forEach
        val branch = if (source.kind == NodeKind.Condition) map.choice("branch", listOf("yes", "no"), "yes") else null
        if (edges.any { it.source == source.id && it.target == target.id && it.branch == branch }) return@forEach
        edges += FlowEdge((map["id"] as? String)?.takeIf(ID::matches) ?: newFlowId("e"), source.id, target.id, branch)
    }
    return edges
}

/** The stored, runnable form of a document. It always has exactly one trigger. */
fun normalizeFlow(raw: Map<*, *>, fallbackName: String = "Workflow"): FlowDoc {
    val nodes = mutableListOf<FlowNode>()
    (raw["nodes"] as? List<*>).orEmpty().forEach { item ->
        val node = nodeFrom(item) ?: return@forEach
        val duplicate = nodes.any { it.id == node.id || (node.kind == NodeKind.Trigger && it.kind == NodeKind.Trigger) }
        if (!duplicate && nodes.size < MAX_NODES) nodes += node
    }
    if (nodes.none { it.kind == NodeKind.Trigger }) {
        nodes.add(0, FlowNode(newFlowId("n"), NodeKind.Trigger, config = configFor(NodeKind.Trigger, null)))
    }
    val view = raw["viewport"] as? Map<*, *> ?: emptyMap<String, Any?>()
    return FlowDoc(
        name = raw.str("name", 120).trim().ifEmpty { fallbackName },
        description = raw.str("description", 2_000),
        nodes = nodes,
        edges = edgesFrom(raw["edges"], nodes),
        viewport = FlowViewport(
            view.num("x", 0.0, -1e6, 1e6).toFloat(),
            view.num("y", 0.0, -1e6, 1e6).toFloat(),
            view.num("zoom", 1.0, 0.2, 2.5).toFloat(),
        ),
    )
}

fun newNode(kind: NodeKind, x: Float, y: Float, words: FlowStarterWords, id: String = newFlowId("n")): FlowNode {
    val config: Map<String, Any?> = when (kind) {
        NodeKind.Answer -> mapOf("fields" to listOf(AnswerField("", words.answerLabel).toMap()))
        NodeKind.Text -> mapOf("text" to words.textTitle, "size" to 22)
        else -> emptyMap()
    }
    val (w, h) = when (kind) {
        NodeKind.Note -> 220f to 160f
        NodeKind.Shape -> 320f to 200f
        NodeKind.Text -> 260f to 48f
        else -> 0f to 0f
    }
    return FlowNode(id, kind, x = x, y = y, w = w, h = h, config = configFor(kind, config))
}

/** The few words a new step starts with, in the person's language. */
data class FlowStarterWords(val answerLabel: String, val textTitle: String)

/** A new workflow: a manual trigger and one agent step after it. */
fun starterFlow(name: String, agent: String = "", task: String = ""): FlowDoc {
    val trigger = FlowNode(newFlowId("n"), NodeKind.Trigger, config = configFor(NodeKind.Trigger, null))
    val step = FlowNode(
        newFlowId("n"), NodeKind.Agent, x = 340f,
        config = configFor(NodeKind.Agent, mapOf("agent" to agent, "task" to task)),
    )
    return FlowDoc(name, nodes = listOf(trigger, step), edges = listOf(FlowEdge(newFlowId("e"), trigger.id, step.id)))
}

// ---- Edits of the open document. Each returns a new document; the editor keeps the old ones for undo. ----

fun FlowDoc.updateNode(id: String, change: (FlowNode) -> FlowNode): FlowDoc =
    copy(nodes = nodes.map { if (it.id == id) change(it) else it })

/** Changes settings of one step; what results goes through the same checks as a document that comes in. */
fun FlowDoc.patchConfig(id: String, patch: Map<String, Any?>): FlowDoc =
    updateNode(id) { it.copy(config = configFor(it.kind, it.config + patch)) }

fun FlowDoc.removeNode(id: String): FlowDoc =
    if (node(id)?.kind == NodeKind.Trigger) this
    else copy(nodes = nodes.filterNot { it.id == id }, edges = edges.filterNot { it.source == id || it.target == id })

fun FlowDoc.connect(source: String, target: String, branch: String?): FlowDoc {
    if (!canConnect(this, source, target)) return this
    val out = if (node(source)?.kind == NodeKind.Condition) branch ?: "yes" else null
    if (edges.any { it.source == source && it.target == target && it.branch == out }) return this
    return copy(edges = edges + FlowEdge(newFlowId("e"), source, target, out))
}

/** Puts a step on the canvas; with [after], to the right of that step and linked to it, below what is there. */
fun FlowDoc.addNode(node: FlowNode, after: String? = null, branch: String? = null): FlowDoc {
    if (nodes.size >= MAX_NODES) return this
    val source = node(after)?.takeIf { !node.kind.visual && !it.kind.visual } ?: return copy(nodes = nodes + node)
    val x = source.x + source.width + 96f
    var y = source.y + if (source.kind == NodeKind.Condition && branch == "no") FlowNode.CARD_H + 32f else 0f
    while (nodes.any { !it.kind.visual && kotlin.math.abs(it.x - x) < FlowNode.CARD_W && kotlin.math.abs(it.y - y) < FlowNode.CARD_H + 16f }) {
        y += FlowNode.CARD_H + 32f
    }
    return copy(nodes = nodes + node.copy(x = x, y = y)).connect(source.id, node.id, branch)
}

fun FlowDoc.duplicateNode(id: String, newId: String): FlowDoc {
    val node = node(id)?.takeIf { it.kind != NodeKind.Trigger } ?: return this
    return copy(nodes = nodes + node.copy(id = newId, x = node.x + 32f, y = node.y + node.height + 32f))
}

/** Links that cannot be made or the workflow's shape without where things stand: what makes a new version. */
private fun FlowNode.content() = copy(x = 0f, y = 0f, w = 0f, h = 0f)

private fun FlowDoc.links() = edges.map { Triple(it.source, it.target, it.branch) }.toSet()

fun sameFlow(a: FlowDoc, b: FlowDoc): Boolean =
    a.name == b.name && a.description == b.description && a.links() == b.links() &&
        a.nodes.associate { it.id to it.content() } == b.nodes.associate { it.id to it.content() }

/** What a version changed against the one before it. Steps are carried whole, so each can be named in any language. */
data class FlowDiff(
    val first: Boolean = false,
    val added: List<FlowNode> = emptyList(),
    val removed: List<FlowNode> = emptyList(),
    val changed: List<FlowNode> = emptyList(),
    val linksAdded: Int = 0,
    val linksRemoved: Int = 0,
    val renamed: Boolean = false,
    val described: Boolean = false,
)

fun diffFlows(before: FlowDoc?, after: FlowDoc): FlowDiff {
    if (before == null) return FlowDiff(first = true)
    val old = before.nodes.associateBy { it.id }
    val new = after.nodes.associateBy { it.id }
    return FlowDiff(
        added = after.nodes.filter { it.id !in old },
        removed = before.nodes.filter { it.id !in new },
        changed = after.nodes.filter { node -> old[node.id]?.let { it.content() != node.content() } == true },
        linksAdded = (after.links() - before.links()).size,
        linksRemoved = (before.links() - after.links()).size,
        renamed = before.name != after.name,
        described = before.description != after.description,
    )
}

// ---- JSON ----

/** A JSON value as plain Kotlin: maps, lists, text, numbers, true/false, null. */
fun plainJson(value: Any?): Any? = when (value) {
    null, JSONObject.NULL -> null
    is JSONObject -> linkedMapOf<String, Any?>().apply { value.keys().forEach { put(it, plainJson(value.opt(it))) } }
    is JSONArray -> List(value.length()) { plainJson(value.opt(it)) }
    else -> value
}

fun jsonOf(value: Any?): Any = when (value) {
    null -> JSONObject.NULL
    is Map<*, *> -> JSONObject().apply { value.forEach { (key, item) -> put(key.toString(), jsonOf(item)) } }
    is List<*> -> JSONArray().apply { value.forEach { put(jsonOf(it)) } }
    is Float -> value.toDouble().let { if (it == floor(it)) it.toLong() else it }
    else -> value
}

fun FlowDoc.toMap(): Map<String, Any?> = mapOf(
    "name" to name,
    "description" to description,
    "nodes" to nodes.map { node ->
        buildMap<String, Any?> {
            put("id", node.id); put("kind", node.kind.key); put("title", node.title)
            put("x", node.x); put("y", node.y); put("config", node.config)
            if (node.kind.visual) { put("w", node.w); put("h", node.h) }
        }
    },
    "edges" to edges.map { mapOf("id" to it.id, "source" to it.source, "target" to it.target, "branch" to it.branch) },
    "viewport" to mapOf("x" to viewport.x, "y" to viewport.y, "zoom" to viewport.zoom),
)

fun FlowDoc.toJson(): String = jsonOf(toMap()).toString()

fun flowFromJson(json: String): FlowDoc = normalizeFlow(plainJson(JSONObject(json)) as Map<*, *>)

private const val EXPORT_FORMAT = "brain-workflow"

/** A workflow as a file another Brain can import: the document only, without its runs and versions. */
fun exportFlow(doc: FlowDoc): String =
    (jsonOf(mapOf("format" to EXPORT_FORMAT, "version" to 1, "workflow" to doc.toMap())) as JSONObject).toString(2)

/** The document inside an exported file (or a bare document), or null when it is neither. */
fun importFlow(text: String): FlowDoc? {
    val map = runCatching { plainJson(JSONObject(text)) as Map<*, *> }.getOrNull() ?: return null
    val doc = if (map["format"] == EXPORT_FORMAT) map["workflow"] as? Map<*, *> ?: return null else map
    return if (doc["nodes"] is List<*>) normalizeFlow(doc) else null
}

// ---- What a step still needs before it can do its work ----

data class FlowProblem(val nodeId: String, val code: String, val arg: String = "")

fun flowProblems(doc: FlowDoc): List<FlowProblem> = doc.nodes.mapNotNull { node ->
    fun found(code: String, arg: String = "") = FlowProblem(node.id, code, arg)
    when (node.kind) {
        NodeKind.Trigger -> when (node.text("type")) {
            "schedule" -> Cron.problem(Cron.expression(node.schedule))?.let { found(it, node.schedule["cron"] as? String ?: "") }
            in FlowChoices.phoneTriggers -> null
            else -> found("trigger_computer", node.text("type"))
        }
        NodeKind.Agent -> found("agent_task").takeIf { node.text("task").isBlank() }
        NodeKind.Llm -> found("llm_prompt").takeIf { node.text("prompt").isBlank() }
        NodeKind.Condition -> when {
            node.text("rule").isBlank() -> found("rule_missing")
            else -> FlowRules.problem(node.text("rule"))?.let { found(it.code, it.arg) }
        }
        NodeKind.Answer -> found("answer_fields").takeIf { node.fields.isEmpty() }
        NodeKind.Output -> found("channel_computer", node.text("channel")).takeIf { node.text("channel") != "notification" }
        else -> null
    }
}
