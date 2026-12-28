package com.mobilefork.hermesagent.approval

import android.content.Context
import com.mobilefork.hermesagent.ui.brain.BrainDataStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** A payment or an order: money leaves, so it also asks for the fingerprint or the phone's PIN. */
internal const val PAYMENT_KIND = "pay"

/** Tools whose changes only touch the app's own notes, calendar and memory. */
private val APP_DATA_TOOLS = setOf("brain_library", "brain_calendar", "brain_goals", "memory")

/** How much a change weighs: it decides what its card shows and what Accept asks for. */
enum class ApprovalLevel { Light, Important, Money }

/** A change the agent wants to make, as the approval card shows it. */
data class PendingChange(
    val id: String,
    val tool: String,
    /** create, update, delete, write or run: decides the card's accent. */
    val kind: String,
    val title: String,
    val target: String,
    val note: String,
    /** What will be saved, in the order the agent gave it. */
    val fields: List<Pair<String, String>>,
    /** The fields the person may change before accepting. */
    val editable: Set<String>,
    /** Fields shown shortened; their full text is what runs. */
    val truncated: Set<String>,
    /** The conversation it is asked in; blank until one shows it, for work that has no conversation of its own. */
    val conversationId: String = "",
    val askedAtMs: Long = System.currentTimeMillis(),
) {
    val level: ApprovalLevel
        get() = when {
            kind == PAYMENT_KIND -> ApprovalLevel.Money
            tool in APP_DATA_TOOLS && kind != "delete" -> ApprovalLevel.Light
            else -> ApprovalLevel.Important
        }
}

/** A question that was answered, as its conversation and the approvals page keep it. */
data class AnsweredChange(
    val id: String,
    val title: String,
    val target: String,
    val accepted: Boolean,
    val atEpochMs: Long,
    val conversationId: String = "",
    val askedAtMs: Long = atEpochMs,
    val tool: String = "",
    val kind: String = "",
    /** Nobody answered in time. */
    val expired: Boolean = false,
    /** What tells it from others of its kind: how much was paid, to whom it was sent. */
    val about: String = "",
)

/**
 * Where the agent's changes wait for the person. The agent's call blocks in [request] until the
 * card is answered, so nothing is saved, changed or deleted before Accept, every single time. No answer
 * within [TIMEOUT_MS] counts as Reject. The answers are kept, so a conversation shows them later too.
 */
object ChangeApprovalCenter {
    const val TIMEOUT_MS = 10 * 60 * 1000L

    private const val MAX_ANSWERED = 200
    private const val PREFERENCES = "brain_change_answers"
    private const val KEY = "answers"

    private class Waiting(@Volatile var change: PendingChange) {
        val latch = CountDownLatch(1)
        @Volatile var answer: JSONObject? = null
    }

    private val lock = Any()
    private val waiting = mutableListOf<Waiting>()
    private val _pending = MutableStateFlow<List<PendingChange>>(emptyList())

    /** Oldest first: the card shows the first one. */
    val pending: StateFlow<List<PendingChange>> = _pending.asStateFlow()

    private val _answered = MutableStateFlow<List<AnsweredChange>>(emptyList())

    /** What was answered, newest first. */
    val answered: StateFlow<List<AnsweredChange>> = _answered.asStateFlow()

    /** The conversation whose turn is running, so that what its agent asks shows there. */
    @Volatile
    var turnConversation = ""

    private var app: Context? = null

    /** Reads the answers of earlier days; called when the app starts. */
    @Synchronized
    fun load(context: Context) {
        if (app != null) return
        app = context.applicationContext
        val saved = runCatching {
            val json = JSONArray(context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).getString(KEY, "[]"))
            (0 until json.length()).map { json.getJSONObject(it).answer() }
        }.getOrDefault(emptyList())
        _answered.update { now -> (now + saved).distinctBy { it.id }.take(MAX_ANSWERED) }
    }

    /** Keeps an answer, also one given to an automation or the browser. */
    fun record(answer: AnsweredChange) {
        _answered.update { (listOf(answer) + it).take(MAX_ANSWERED) }
        save()
    }

    /** The conversation is gone, and with it what was answered there. */
    fun forget(conversationId: String) {
        _answered.update { old -> old.filterNot { it.conversationId == conversationId } }
        save()
    }

    private fun save() {
        val json = JSONArray().apply { _answered.value.forEach { put(it.json()) } }.toString()
        runCatching { app?.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)?.edit()?.putString(KEY, json)?.apply() }
    }

    /** The first conversation that shows a question without one keeps it, and its answer. */
    fun claim(id: String, conversationId: String) = synchronized(lock) {
        val entry = waiting.firstOrNull { it.change.id == id && it.change.conversationId.isBlank() } ?: return@synchronized
        entry.change = entry.change.copy(conversationId = conversationId)
        publish()
    }

    /** Blocks the calling (agent) thread until the person answers; returns the decision as JSON. */
    fun request(proposalJson: String, timeoutMs: Long = TIMEOUT_MS): String {
        val change = parse(proposalJson)?.copy(conversationId = turnConversation)?.withNames() ?: return rejection("The change could not be read.").toString()
        val entry = Waiting(change)
        synchronized(lock) {
            waiting += entry
            publish()
        }
        val answered = try {
            entry.latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        }
        synchronized(lock) {
            waiting -= entry
            publish()
        }
        val answer = entry.answer
        if (answer == null) record(entry.change.answered(accepted = false, expired = true))
        return (if (answered && answer != null) answer else rejection("No answer came in time.")).toString()
    }

    /**
     * Accept, with the person's edits to editable fields only. Unchanged fields are not sent back. A payment
     * goes through only after the phone itself has [checked] who is holding it, wherever Accept was pressed.
     */
    fun accept(id: String, edits: Map<String, String> = emptyMap(), checked: Boolean = false) {
        val change = find(id) ?: return
        if (change.level == ApprovalLevel.Money && !checked) return
        val arguments = JSONObject()
        edits.forEach { (key, value) ->
            val original = change.fields.firstOrNull { it.first == key }?.second
            if (key in change.editable && key !in change.truncated && value != original) arguments.put(key, value)
        }
        answer(id, JSONObject().put("decision", "accept").put("arguments", arguments))
    }

    fun reject(id: String) = answer(id, rejection(""))

    /** The person stopped the work: what it was still asking for is off. */
    fun rejectAll(conversationId: String) =
        synchronized(lock) { waiting.map { it.change } }.filter { it.conversationId == conversationId }.forEach { reject(it.id) }

    private fun find(id: String): PendingChange? = synchronized(lock) { waiting.firstOrNull { it.change.id == id }?.change }

    private fun answer(id: String, decision: JSONObject) {
        val entry = synchronized(lock) { waiting.firstOrNull { it.change.id == id } } ?: return
        // A second tap on a card that is already answered changes nothing.
        if (entry.answer != null) return
        entry.answer = decision
        record(entry.change.answered(accepted = decision.optString("decision") == "accept"))
        entry.latch.countDown()
    }

    private fun PendingChange.answered(accepted: Boolean, expired: Boolean = false) =
        AnsweredChange(id, title, target, accepted, System.currentTimeMillis(), conversationId, askedAtMs, tool, kind, expired,
            fields.firstOrNull { it.first == if (kind == PAYMENT_KIND) "amount" else "to" }?.second.orEmpty().take(80))

    private fun AnsweredChange.json() = JSONObject().put("id", id).put("title", title).put("target", target).put("accepted", accepted).put("at", atEpochMs)
        .put("conversation", conversationId).put("asked", askedAtMs).put("tool", tool).put("kind", kind).put("expired", expired).put("about", about)

    private fun JSONObject.answer() = AnsweredChange(
        getString("id"), optString("title"), optString("target"), optBoolean("accepted"), optLong("at"),
        optString("conversation"), optLong("asked"), optString("tool"), optString("kind"), optBoolean("expired"), optString("about"),
    )

    private fun publish() {
        _pending.value = waiting.map { it.change }
    }

    /** The agent points at pages and events by their ids; the person reads their names. */
    private fun PendingChange.withNames(): PendingChange {
        val context = app ?: return this
        if (tool != "brain_library" && tool != "brain_calendar") return this
        val pages = BrainDataStore.library(context)
        fun page(id: String) = (pages.firstOrNull { it.id == id } ?: BrainDataStore.trash(context).firstOrNull { it.item.id == id }?.item)?.title?.takeIf { it.isNotBlank() }
        val name = when {
            target.isBlank() || target != field("id") -> null
            tool == "brain_library" -> page(target)
            else -> BrainDataStore.calendar(context).firstOrNull { it.id == target }?.title
        }
        return copy(target = name ?: target, fields = fields.map { (key, value) -> key to if (key == "parent_id" || key == "page_id") page(value) ?: value else value })
    }

    private fun rejection(reason: String): JSONObject = JSONObject().put("decision", "reject").put("reason", reason)

    internal fun parse(proposalJson: String): PendingChange? {
        val json = runCatching { JSONObject(proposalJson) }.getOrNull() ?: return null
        val fieldsJson = json.optJSONObject("fields") ?: JSONObject()
        val fields = fieldsJson.keys().asSequence().map { it to fieldsJson.optString(it) }.toList()
        return PendingChange(
            id = UUID.randomUUID().toString(),
            tool = json.optString("tool"),
            kind = json.optString("kind").ifBlank { "update" },
            title = json.optString("title").ifBlank { "Approve a change" },
            target = json.optString("target"),
            note = json.optString("note"),
            fields = fields,
            editable = json.optJSONArray("editable").strings(),
            truncated = json.optJSONArray("truncated").strings(),
        )
    }

    private fun JSONArray?.strings(): Set<String> =
        if (this == null) emptySet() else (0 until length()).map { optString(it) }.filter { it.isNotBlank() }.toSet()
}

/** What the agent's Python gate (hermes_android/change_approval.py) calls into. */
object ChangeApprovalBridge {
    @JvmStatic
    fun requestJson(proposalJson: String): String = ChangeApprovalCenter.request(proposalJson)
}
