package com.mobilefork.hermesagent.ui.chat

import com.mobilefork.hermesagent.ui.i18n.conversationStringsFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReplySourcesTest {
    private val words = conversationStringsFor("en")
    private var next = 0
    private fun message(role: String, content: String) = ChatUiMessage("m${next++}", role, content, next.toLong())
    private fun sources(vararg messages: ChatUiMessage) = replySources(messages.toList(), messages.last().id, words)

    @Test
    fun linksPagesAndAppDataOfThatTurnAreItsSources() {
        val found = sources(
            message("user", "older question"),
            message("tool_call", "brain_calendar\n{\"action\":\"list\",\"date\":\"2026-01-01\"}"),
            message("assistant", "older answer"),
            message("user", "What does my note say?"),
            message("tool_call", "brain_library\n{\"action\":\"read\",\"title\":\"Trip\"}"),
            message("tool_result", "brain_browser\n{\"url\":\"https://www.example.com/a\",\"title\":\"Example page\"}"),
            message("assistant", "See [the guide](https://guide.org/x) and https://news.net/today."),
        )
        assertEquals(listOf("https://guide.org/x", "https://news.net/today", "", "https://www.example.com/a"), found.map { it.url })
        assertEquals("the guide", found[0].title)
        assertEquals("a full stop after a link is not part of it", "news.net", found[1].title)
        assertEquals("Trip" to "Library", found[2].title to found[2].detail)
        assertEquals("Example page", found[3].title)
    }

    @Test
    fun whatTheAgentOnlyChangedIsNotASource() {
        val found = sources(
            message("user", "Add it"),
            message("tool_call", "brain_calendar\n{\"action\":\"create\",\"title\":\"Dentist\"}"),
            message("assistant", "Done."),
        )
        assertTrue(found.isEmpty())
    }

    @Test
    fun aSearchListsThePagesItFoundOnce() {
        val result = """{"data":{"web":[{"title":"A","url":"https://a.com/1"},{"title":"A again","url":"https://a.com/1"},{"title":"B","url":"https://b.com"}]}}"""
        val found = sources(message("user", "q"), message("tool_result", "web_search\n$result"), message("assistant", "ok"))
        assertEquals(listOf("A", "B"), found.map { it.title })
    }
}
