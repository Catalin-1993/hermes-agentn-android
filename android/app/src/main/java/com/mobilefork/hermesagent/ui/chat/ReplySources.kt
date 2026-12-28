package com.mobilefork.hermesagent.ui.chat

import androidx.annotation.DrawableRes
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.ui.i18n.ConversationStrings
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder

/**
 * One thing a reply drew on: a web page ([url] is set), or something the agent looked at in the app or on
 * the phone. [icon] stands for it where a website would show its own.
 */
internal data class ReplySource(
    val title: String,
    val detail: String = "",
    val url: String = "",
    @DrawableRes val icon: Int = R.drawable.ic_set_globe,
) {
    /** The website a page is on, as people write it. */
    val site: String get() = siteOf(url)
}

private class AppSource(@DrawableRes val icon: Int, val name: (ConversationStrings) -> String)

/** The app's own data an agent can read, by the tool that reads it. */
private val APP_SOURCES: Map<String, AppSource> = mapOf(
    "brain_library" to AppSource(R.drawable.ic_tab_library, ConversationStrings::sourceLibrary),
    "brain_calendar" to AppSource(R.drawable.ic_tab_calendar, ConversationStrings::sourceCalendar),
    "brain_goals" to AppSource(R.drawable.ic_tab_goals, ConversationStrings::sourceGoals),
    "read_file" to AppSource(R.drawable.ic_action_file, ConversationStrings::sourceFile),
    "android_shared_folder_read" to AppSource(R.drawable.ic_action_file, ConversationStrings::sourceFile),
)

/** Only reading makes a source: what an agent created or changed did not inform its reply. */
private val READING_ACTIONS = setOf("", "list", "read", "open", "click", "back", "forward", "scroll")

/** Tools that answer with pages: a search, a fetch, or a connected service that does either. */
private val PAGE_TOOL = Regex("web|search|fetch|extract|crawl|browse")

private const val BROWSER = "brain_browser"
private const val MAX_SOURCES = 100
private val PICTURE = Regex("""!\[[^\]\n]*]\([^)\n]*\)""")
private val PICTURE_FILE = Regex("""\.(png|jpe?g|gif|webp|svg|avif|bmp)([?#].*)?$""", RegexOption.IGNORE_CASE)
private val MARKDOWN_LINK = Regex("""\[([^\]\n]{1,160})]\((https?://[^\s)]+)\)""")
private val BARE_URL = Regex("""https?://[^\s<>"'\\)\]}|]+""")
private val PAGE_FIELD = Regex(""""(url|title)"\s*+:\s*+"([^"\\]*+(?:\\.[^"\\]*+)*+)"""")
private val SEARCH_SITE = Regex("""(^|\.)(duckduckgo|google|bing|ecosia|startpage|qwant|yahoo|yandex)\.[a-z.]+$|^search\.brave\.com$""")
private val SEARCH_WORDS = Regex("""[?&](?:q|p|query|text)=([^&#]+)""")

/**
 * What the reply [messageId] rests on, from its own links and from what the agent looked at in that turn.
 * Links in the reply come first, since those are the ones it stands on, then the pages it opened, in order.
 */
internal fun replySources(messages: List<ChatUiMessage>, messageId: String, words: ConversationStrings): List<ReplySource> {
    val replyIndex = messages.indexOfFirst { it.id == messageId }
    if (replyIndex < 0) return emptyList()
    val turnStart = messages.take(replyIndex).indexOfLast { it.role == "user" } + 1
    val found = mutableListOf<ReplySource>()
    val searches = mutableListOf<ReplySource>()
    fun addPage(page: ReplySource) {
        // A list of results led to the pages; it is not one itself.
        if (SEARCH_SITE.containsMatchIn(page.site) && SEARCH_WORDS.containsMatchIn(page.url)) {
            val query = SEARCH_WORDS.find(page.url)!!.groupValues[1]
            searches += page.copy(title = runCatching { URLDecoder.decode(query, "UTF-8") }.getOrDefault(query), detail = words.sourceSearch)
        } else {
            found += page
        }
    }
    val reply = messages[replyIndex].content.replace(PICTURE, "")
    MARKDOWN_LINK.findAll(reply).forEach { addPage(page(it.groupValues[2], it.groupValues[1])) }
    BARE_URL.findAll(reply).filterNot { PICTURE_FILE.containsMatchIn(it.value) }.forEach { addPage(page(it.value)) }
    val cited = found.toSet()
    val steps = messages.subList(turnStart, replyIndex).filter { it.eventType != AgentEventType.FinalAnswer && it.eventType != null }
    steps.forEach { step ->
        val tool = step.content.substringBefore('\n').trim()
        val detail = step.content.substringAfter('\n', "").trim()
        val isCall = step.eventType == AgentEventType.ToolCall
        if (!isCall && tool.endsWith(FAILED_STEP_SUFFIX)) return@forEach
        val json = runCatching { JSONObject(detail) }.getOrNull()
        val action = json?.optString("action").orEmpty().lowercase()
        val own = APP_SOURCES.entries.firstOrNull { tool.startsWith(it.key) }?.value
        when {
            // The browser answers with the page it ended on, which says more than the address it was given.
            tool.startsWith(BROWSER) -> if (!isCall) pagesIn(json, detail).firstOrNull()?.let(::addPage)
            own != null -> if (isCall && action in READING_ACTIONS) {
                val what = listOf("title", "query", "path", "relative_path", "date", "from").firstNotNullOfOrNull { key ->
                    json?.optString(key)?.takeIf { it.isNotBlank() }
                }
                found += ReplySource(title = what ?: own.name(words), detail = if (what == null) "" else own.name(words), icon = own.icon)
            }
            json != null && json.optString("url").startsWith("http") -> addPage(page(json.optString("url"), json.optString("title")))
            !isCall && PAGE_TOOL.containsMatchIn(tool) -> pagesIn(json, detail).forEach(::addPage)
            isCall && tool.startsWith("web_search") -> json?.optString("query")?.takeIf { it.isNotBlank() }?.let { searches += ReplySource(it, words.sourceSearch) }
        }
    }
    // Only when no page was opened did the answer come from the results themselves.
    return (if (found.any { it.url.isNotBlank() }) found else found + searches)
        .groupBy { source -> if (source.url.isBlank()) source.title + '\n' + source.detail else source.url.substringAfter("://").substringBefore('#').removePrefix("www.").trimEnd('/') }
        // A page's own title says more than the words the reply linked it with.
        .values.map { same -> same.firstOrNull { it !in cited && it.title != it.site } ?: same.firstOrNull { it.title != it.site } ?: same.first() }
        .take(MAX_SOURCES)
}

/** The websites, and the parts of the app, that matter most to a reply: one of each, the most important first. */
internal fun mainSources(sources: List<ReplySource>): List<ReplySource> =
    sources.filter { it.url.isNotBlank() }.distinctBy { it.site } + sources.filter { it.url.isBlank() }.distinctBy { it.icon }

internal fun siteOf(url: String): String =
    url.substringAfter("://", "").substringBefore('/').substringBefore('?').substringBefore('#').substringAfter('@').removePrefix("www.").lowercase()

private fun page(rawUrl: String, title: String = ""): ReplySource {
    val url = rawUrl.trimEnd('.', ',', ';', ':', '!', '?')
    val site = siteOf(url)
    return ReplySource(title = title.trim().ifBlank { site }, detail = site, url = url)
}

/**
 * The pages a tool answered with: the one it opened, or each result of a search. A long answer is cut short
 * on its way here and is no JSON any more; what it holds up to there is read all the same.
 */
private fun pagesIn(json: JSONObject?, detail: String): List<ReplySource> {
    val pages = mutableListOf<ReplySource>()
    fun visit(value: Any?) {
        when (value) {
            is JSONObject -> {
                val url = value.optString("url")
                if (url.startsWith("http")) pages += page(url, value.optString("title")) else value.keys().forEach { visit(value.opt(it)) }
            }
            is JSONArray -> for (index in 0 until value.length()) visit(value.opt(index))
        }
    }
    if (json != null) {
        visit(json)
        return pages
    }
    if (!detail.startsWith("{") && !detail.startsWith("[")) return pages
    var titleAhead = ""
    PAGE_FIELD.findAll(detail).forEach { field ->
        val value = runCatching { JSONObject("{\"v\":\"${field.groupValues[2]}\"}").getString("v") }.getOrDefault("")
        val last = pages.lastOrNull()
        when {
            field.groupValues[1] == "url" -> if (value.startsWith("http")) {
                pages += page(value, titleAhead)
                titleAhead = ""
            }
            last != null && last.title == last.site -> pages[pages.lastIndex] = last.copy(title = value.trim().ifBlank { last.site })
            else -> titleAhead = value
        }
    }
    return pages
}
