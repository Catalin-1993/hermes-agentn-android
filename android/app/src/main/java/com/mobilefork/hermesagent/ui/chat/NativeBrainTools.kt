package com.mobilefork.hermesagent.ui.chat

import com.mobilefork.hermesagent.api.ChatMessage
import com.mobilefork.hermesagent.approval.ChangeApprovalCenter
import com.mobilefork.hermesagent.ui.brain.BrainAgentBridge
import org.json.JSONArray
import org.json.JSONObject

/**
 * The app's Library and Calendar for an on-device model. The Hermes loop has had `brain_library` and
 * `brain_calendar` all along; the on-device route had neither, so a phone model asked to "create a page
 * in the Library" truthfully answered that it had no such tool. These are the same two tools, offered
 * when the message is about the Library or the Calendar, and every change still waits for the person's
 * approval card exactly as it does in the Hermes loop.
 */
internal object NativeBrainTools {
    const val LIBRARY = "brain_library"
    const val CALENDAR = "brain_calendar"
    val NAMES = setOf(LIBRARY, CALENDAR)

    /** A request about the Library may list, read and then change: a few calls, not one. */
    const val CALLS_PER_REQUEST = 4

    private val LIBRARY_KEYS = setOf("action", "id", "title", "content", "tags", "favorite", "parent_id", "query", "kind", "tag", "section", "limit", "max_chars")
    private val CALENDAR_KEYS = setOf(
        "action", "id", "title", "date", "end_date", "from", "to", "start_time", "end_time", "all_day", "location", "description", "category",
        "repeat", "repeat_every", "repeat_until", "reminders", "page_id", "on_date", "scope", "minutes", "query", "limit",
    )

    private val LIBRARY_WORDS = Regex(
        "libr[aă]r|bibliotec|biblioth|caiet|noti[tț]|\\bnot[aă]\\b|\\bnotes?\\b|pagin|\\bpages?\\b|document|seite|notiz",
        RegexOption.IGNORE_CASE,
    )
    private val CALENDAR_WORDS = Regex(
        "calendar|kalender|eveniment|\\bevents?\\b|termin|[iî]nt[aâ]lnire|programare|meeting|appointment|agend",
        RegexOption.IGNORE_CASE,
    )

    fun allowedKeys(name: String): Set<String> = if (name == LIBRARY) LIBRARY_KEYS else CALENDAR_KEYS

    /** Longest message that can be an answer to what was just said rather than a subject of its own. */
    private const val FOLLOW_UP_CHARS = 160

    /**
     * Which of the two tools a message is about; empty when it is about neither. A short message such as
     * "yes, add it" names nothing itself, so it is read with [recent], the last things said.
     */
    fun requestedFor(userText: String, recent: String = ""): Set<String> {
        val named = namedIn(userText)
        return if (named.isEmpty() && userText.length <= FOLLOW_UP_CHARS) namedIn(recent) else named
    }

    /** The last question and answer of a conversation, for [requestedFor]. */
    fun recentOf(messages: List<ChatMessage>): String = messages.takeLast(2).joinToString("\n") { it.content }

    private fun namedIn(text: String): Set<String> = buildSet {
        if (LIBRARY_WORDS.containsMatchIn(text)) add(LIBRARY)
        if (CALENDAR_WORDS.containsMatchIn(text)) add(CALENDAR)
    }

    fun specs(): JSONArray = JSONArray()
        .put(
            spec(
                name = LIBRARY,
                description = "Read and change the person's Library in this app: their pages, notes and files. " +
                    "Actions: list (optional query, kind, tag, limit), read (id or exact title), " +
                    "create (title, content in Markdown, optional tags, favorite, parent_id), " +
                    "append (id or title, content: adds at the end and keeps the rest), " +
                    "update (id, then any of title, content, tags, favorite; content replaces the whole page), " +
                    "move (id, parent_id), delete (id or title: to the trash), trash (what is there), restore (id). " +
                    "To create a page, call create with a title and Markdown content. List first to find an item's id before changing it.",
                properties = JSONObject()
                    .put("action", JSONObject().put("type", "string").put("enum", JSONArray(listOf("list", "read", "create", "append", "update", "move", "delete", "trash", "restore", "status"))))
                    .put("id", string("The item's id, from a list."))
                    .put("title", string("A new page's title, or the exact title of an existing one."))
                    .put("content", string("The page's text in Markdown; - [ ] is a thing to do."))
                    .put("tags", JSONObject().put("type", "array").put("items", JSONObject().put("type", "string")))
                    .put("favorite", JSONObject().put("type", "boolean"))
                    .put("parent_id", string("The page it lies in; empty for none."))
                    .put("query", string("Text to look for in titles, tags and content."))
                    .put("kind", JSONObject().put("type", "string").put("enum", JSONArray(listOf("notes", "documents", "images", "videos"))))
                    .put("tag", string("Filter a list by tag."))
                    .put("section", string("Filter a list by section."))
                    .put("limit", JSONObject().put("type", "integer"))
                    .put("max_chars", JSONObject().put("type", "integer")),
            ),
        )
        .put(
            spec(
                name = CALENDAR,
                description = "Read and change the person's Calendar in this app. " +
                    "Actions: list (a date, or from and to, optional query and limit), " +
                    "free (when there is room: a date, or from and to, optional minutes, start_time, end_time), " +
                    "create (title and date YYYY-MM-DD; optional start_time and end_time as HH:MM, end_date, location, description, category, " +
                    "repeat, reminders, page_id), update (id, then any field), delete (id). Without a start_time the event is all day. " +
                    "For one day of a repeating event give on_date; scope says whether only that day (this), it and the later ones (following) or all.",
                properties = JSONObject()
                    .put("action", JSONObject().put("type", "string").put("enum", JSONArray(listOf("list", "free", "create", "update", "delete", "status"))))
                    .put("id", string("The event's id, from a list."))
                    .put("title", string("The event's title."))
                    .put("date", string("YYYY-MM-DD"))
                    .put("end_date", string("Last day of an event over several days, YYYY-MM-DD"))
                    .put("from", string("First day of a list, YYYY-MM-DD"))
                    .put("to", string("Last day of a list, YYYY-MM-DD"))
                    .put("start_time", string("HH:MM, 24-hour"))
                    .put("end_time", string("HH:MM, 24-hour"))
                    .put("location", string("Where it happens."))
                    .put("description", string("Notes about the event."))
                    .put("category", string("The event's category."))
                    .put("all_day", JSONObject().put("type", "boolean"))
                    .put("repeat", JSONObject().put("type", "string").put("enum", JSONArray(listOf("none", "daily", "weekdays", "weekly", "monthly", "yearly"))))
                    .put("repeat_every", JSONObject().put("type", "integer").put("description", "2 with weekly is every two weeks."))
                    .put("repeat_until", string("Last day it repeats, YYYY-MM-DD"))
                    .put("reminders", JSONObject().put("type", "array").put("items", JSONObject().put("type", "integer")).put("description", "Minutes before the event; empty for none."))
                    .put("page_id", string("A Library page about the event."))
                    .put("on_date", string("Which day of a repeating event, YYYY-MM-DD"))
                    .put("scope", JSONObject().put("type", "string").put("enum", JSONArray(listOf("this", "following", "all"))))
                    .put("minutes", JSONObject().put("type", "integer").put("description", "How long the free time has to be."))
                    .put("query", string("Text to look for."))
                    .put("limit", JSONObject().put("type", "integer")),
            ),
        )

    /** Runs one call. A change asks the person first, through the same card as the Hermes loop. */
    fun execute(name: String, arguments: JSONObject): String {
        val args = JSONObject(arguments.toString())
        val action = args.optString("action").trim().lowercase()
        if (action.isEmpty()) {
            return JSONObject().put("error", "action is required").toString()
        }
        if (action == "status") return BrainAgentBridge.statusJson()
        if (action in CHANGES) {
            // What cannot be done, or is done already, goes back to the model; the person is asked only about the rest.
            val look = runCatching { JSONObject(BrainAgentBridge.checkJson(name, args.toString())) }.getOrElse { JSONObject() }
            if (look.has("error")) return look.toString()
            if (look.optBoolean("unchanged")) return look.put("note", ALREADY_SO).toString()
            val decision = runCatching { JSONObject(ChangeApprovalCenter.request(proposal(name, action, args).toString())) }
                .getOrElse { JSONObject().put("decision", "reject").put("reason", it.message.orEmpty()) }
            if (decision.optString("decision") != "accept") {
                val reason = decision.optString("reason").ifBlank { "The person rejected this change." }
                return JSONObject().put("error", "Not saved: $reason").put("rejected", true).toString()
            }
            // The person may have edited the fields on the card before accepting.
            decision.optJSONObject("arguments")?.let { edits ->
                edits.keys().forEach { key -> args.put(key, edits.get(key)) }
            }
        }
        return if (name == LIBRARY) BrainAgentBridge.libraryJson(args.toString()) else BrainAgentBridge.calendarJson(args.toString())
    }

    /** The approval card for a change, in the shape the Hermes loop's gate sends (change_approval.py). */
    private fun proposal(name: String, action: String, args: JSONObject): JSONObject {
        val library = name == LIBRARY
        val title = when (action) {
            "append" -> "Add to a Library page"
            "move" -> "Move a Library page"
            "restore" -> "Bring back from the trash"
            "create" -> if (library) "Add to Library" else "Add a calendar event"
            "update" -> if (library) "Change a Library note" else "Change a calendar event"
            else -> if (library) "Delete from Library" else "Delete a calendar event"
        }
        val fields = JSONObject()
        args.keys().forEach { key ->
            val value = args.opt(key)
            val text = when (value) {
                null, JSONObject.NULL -> ""
                is JSONArray -> (0 until value.length()).joinToString(", ") { value.optString(it) }
                else -> value.toString()
            }
            if (text.isNotBlank()) fields.put(key, text.take(PREVIEW_CHARS))
            // What the call takes away is said on the card as well, or the person would accept it unseen.
            else if (key == "parent_id" || (action == "update" && key in CLEARED)) fields.put(key, "none")
        }
        val truncated = JSONArray()
        args.keys().forEach { key -> if (args.optString(key).length > PREVIEW_CHARS) truncated.put(key) }
        val editableNames = when {
            action in setOf("delete", "move", "restore") -> emptyList()
            action == "append" -> listOf("content")
            library -> listOf("title", "content", "tags")
            else -> listOf("title", "date", "start_time", "end_time", "location", "description")
        }
        val editable = JSONArray(editableNames.filter { fields.has(it) && args.optString(it).let { text -> text.isNotBlank() && text.length <= PREVIEW_CHARS } })
        return JSONObject()
            .put("tool", name)
            .put("kind", action)
            .put("title", title)
            .put("target", args.optString("title").ifBlank { args.optString("id") })
            .put("note", if (library && action == "delete") "Pages inside this one go to the trash with it, for 30 days." else "")
            .put("fields", fields)
            .put("editable", editable)
            .put("truncated", truncated)
    }

    private fun spec(name: String, description: String, properties: JSONObject): JSONObject =
        JSONObject()
            .put("type", "function")
            .put(
                "function",
                JSONObject()
                    .put("name", name)
                    .put("description", description)
                    .put(
                        "parameters",
                        JSONObject()
                            .put("type", "object")
                            .put("properties", properties)
                            .put("required", JSONArray().put("action")),
                    ),
            )

    private fun string(description: String): JSONObject = JSONObject().put("type", "string").put("description", description)

    /** What asks the person first. */
    private val CHANGES = setOf("create", "update", "append", "move", "delete", "restore")
    private val CLEARED = setOf("location", "description", "repeat", "repeat_until", "reminders", "page_id")
    private const val ALREADY_SO = "It is like this already: there is nothing left to change. Tell the person it is done."
    private const val PREVIEW_CHARS = 4_000
}
