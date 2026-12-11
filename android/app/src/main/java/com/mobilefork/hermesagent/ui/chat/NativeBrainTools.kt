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

    private val LIBRARY_KEYS = setOf("action", "id", "title", "content", "tags", "favorite", "query", "section", "limit", "max_chars")
    private val CALENDAR_KEYS = setOf(
        "action", "id", "title", "date", "from", "to", "start_time", "end_time", "location", "description", "category", "query", "limit",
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
                description = "Read and change the person's Library in this app: their notes and pages. " +
                    "Actions: list (optional query, section, limit), read (id or exact title), " +
                    "create (title, content in Markdown, optional tags and favorite), " +
                    "update (id or title, then any of title, content, tags, favorite), delete (id or title). " +
                    "To create a page, call create with a title and Markdown content. List first to find an item's id before changing it.",
                properties = JSONObject()
                    .put("action", JSONObject().put("type", "string").put("enum", JSONArray(listOf("list", "read", "create", "update", "delete", "status"))))
                    .put("id", string("The item's id, from a list."))
                    .put("title", string("A new page's title, or the exact title of an existing one."))
                    .put("content", string("The page's text in Markdown."))
                    .put("tags", JSONObject().put("type", "array").put("items", JSONObject().put("type", "string")))
                    .put("favorite", JSONObject().put("type", "boolean"))
                    .put("query", string("Text to look for in titles, tags and content."))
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
                    "create (title and date YYYY-MM-DD; optional start_time and end_time as HH:MM, location, description, category), " +
                    "update (id, then any field), delete (id). Without a start_time the event is all day.",
                properties = JSONObject()
                    .put("action", JSONObject().put("type", "string").put("enum", JSONArray(listOf("list", "create", "update", "delete", "status"))))
                    .put("id", string("The event's id, from a list."))
                    .put("title", string("The event's title."))
                    .put("date", string("YYYY-MM-DD"))
                    .put("from", string("First day of a list, YYYY-MM-DD"))
                    .put("to", string("Last day of a list, YYYY-MM-DD"))
                    .put("start_time", string("HH:MM, 24-hour"))
                    .put("end_time", string("HH:MM, 24-hour"))
                    .put("location", string("Where it happens."))
                    .put("description", string("Notes about the event."))
                    .put("category", string("The event's category."))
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
        if (action in setOf("create", "update", "delete")) {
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
        }
        val truncated = JSONArray()
        args.keys().forEach { key -> if (args.optString(key).length > PREVIEW_CHARS) truncated.put(key) }
        val editableNames = when {
            action == "delete" -> emptyList()
            library -> listOf("title", "content", "tags")
            else -> listOf("title", "date", "start_time", "end_time", "location", "description")
        }
        val editable = JSONArray(editableNames.filter { fields.has(it) && args.optString(it).length <= PREVIEW_CHARS })
        return JSONObject()
            .put("tool", name)
            .put("kind", action)
            .put("title", title)
            .put("target", args.optString("title").ifBlank { args.optString("id") })
            .put("note", if (library && action == "delete") "Pages inside this note are deleted with it." else "")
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

    private const val PREVIEW_CHARS = 4_000
}
