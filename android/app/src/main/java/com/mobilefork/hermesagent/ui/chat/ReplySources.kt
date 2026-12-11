package com.mobilefork.hermesagent.ui.chat

import com.mobilefork.hermesagent.ui.i18n.ConversationStrings
import org.json.JSONArray
import org.json.JSONObject

/** One thing a reply drew on: a web page ([url] is set), or something the agent looked at in the app or on the phone. */
internal data class ReplySource(val title: String, val detail: String = "", val url: String = "")

/** The app's own data an agent can read, by the tool that reads it. */
private val APP_SOURCES: Map<String, (ConversationStrings) -> String> = mapOf(
    "brain_library" to ConversationStrings::sourceLibrary,
    "brain_calendar" to ConversationStrings::sourceCalendar,
    "brain_goals" to ConversationStrings::sourceGoals,
    "read_file" to ConversationStrings::sourceFile,
    "android_shared_folder_read" to ConversationStrings::sourceFile,
    "web_search" to ConversationStrings::sourceSearch,
)

/** Only reading makes a source: what an agent created or changed did not inform its reply. */
private val READING_ACTIONS = setOf("", "list", "read", "open", "click", "back", "forward", "scroll")

private const val MAX_SOURCES = 20
private val MARKDOWN_LINK = Regex("""\[([^\]\n]{1,160})]\((https?://[^\s)]+)\)""")
private val BARE_URL = Regex("""https?://[^\s<>"'\\)\]}|]+""")

/**
 * What the reply [messageId] rests on, from its own links and from what the agent looked at in that turn.
 * Links in the reply come first, then pages it opened, then what else it read.
 */
internal fun replySources(messages: List<ChatUiMessage>, messageId: String, words: ConversationStrings): List<ReplySource> {
    val replyIndex = messages.indexOfFirst { it.id == messageId }
    if (replyIndex < 0) return emptyList()
    val turnStart = messages.take(replyIndex).indexOfLast { it.role == "user" } + 1
    val found = mutableListOf<ReplySource>()
    val reply = messages[replyIndex].content
    MARKDOWN_LINK.findAll(reply).forEach { found += page(it.groupValues[2], it.groupValues[1]) }
    BARE_URL.findAll(reply).forEach { found += page(it.value) }
    val steps = messages.subList(turnStart, replyIndex).filter { it.eventType != AgentEventType.FinalAnswer && it.eventType != null }
    steps.forEach { step ->
        val tool = step.content.substringBefore('\n').trim()
        val detail = step.content.substringAfter('\n', "").trim()
        val json = runCatching { JSONObject(detail) }.getOrNull()
        val action = json?.optString("action").orEmpty().lowercase()
        val label = APP_SOURCES.entries.firstOrNull { tool.startsWith(it.key) }?.value
        when {
            // The page a browser or fetch step ended on, with its title.
            json != null && json.optString("url").startsWith("http") -> found += page(json.optString("url"), json.optString("title"))
            step.eventType == AgentEventType.ToolCall && label != null && action in READING_ACTIONS -> {
                val what = listOf("title", "query", "path", "relative_path", "date", "from").firstNotNullOfOrNull { key ->
                    json?.optString(key)?.takeIf { it.isNotBlank() }
                }
                found += ReplySource(title = what ?: label(words), detail = if (what == null) "" else label(words))
            }
            tool.startsWith("web_") && json != null -> found += searchResults(json)
        }
    }
    return found.distinctBy { source -> source.url.ifBlank { source.title + source.detail } }.take(MAX_SOURCES)
}

private fun page(rawUrl: String, title: String = ""): ReplySource {
    val url = rawUrl.trimEnd('.', ',', ';', ':', '!', '?')
    val site = url.substringAfter("://").removePrefix("www.").substringBefore('/')
    return ReplySource(title = title.trim().ifBlank { site }, detail = site, url = url)
}

/** A search answers with a list somewhere in its JSON; each entry that has a url is a page it found. */
private fun searchResults(json: JSONObject): List<ReplySource> = buildList {
    fun visit(value: Any?) {
        when (value) {
            is JSONObject -> {
                val url = value.optString("url")
                if (url.startsWith("http")) add(page(url, value.optString("title"))) else value.keys().forEach { visit(value.opt(it)) }
            }
            is JSONArray -> for (index in 0 until value.length()) visit(value.opt(index))
        }
    }
    visit(json)
}
