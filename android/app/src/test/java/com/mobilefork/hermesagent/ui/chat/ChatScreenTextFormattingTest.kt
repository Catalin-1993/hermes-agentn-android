package com.mobilefork.hermesagent.ui.chat

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatScreenTextFormattingTest {
    @Test
    fun aReplyDrawsHeadingsListsAndBoldWithoutTheirSymbols() {
        val reply = chatReplyAnnotated(
            """
            ## **Ce am găsit**
            Librăria e **gata**.

            ---


            - primul punct
            * al doilea
            > o notă
            """.trimIndent(),
        )
        assertEquals("Ce am găsit\nLibrăria e gata.\n\n•  primul punct\n•  al doilea\no notă", reply.text)
        val bold = reply.spanStyles.map { reply.text.substring(it.start, it.end) }
        assertEquals(listOf("Ce am găsit", "gata"), bold)
        assertFalse(reply.text.any { it == CHAT_BOLD_START || it == CHAT_BOLD_END })
    }

    @Test
    fun aHeadingIsLargerThanTheWordsUnderItAndCodeIsWrittenAsCode() {
        val reply = chatReplyAnnotated("## Titlu\nRulează `python total.py` acum")
        assertEquals("Titlu\nRulează python total.py acum", reply.text)
        val spans = reply.spanStyles.associate { reply.text.substring(it.start, it.end) to it.item }
        assertEquals(setOf("Titlu", "python total.py"), spans.keys)
        assertTrue(spans.getValue("Titlu").fontSize.value > 1f)
        assertEquals(FontFamily.Monospace, spans.getValue("python total.py").fontFamily)
    }

    @Test
    fun addressesInAReplyOpenAndTheirMarkupIsNotShown() {
        val reply = chatReplyAnnotated("Vezi [**ghidul** Python](https://docs.python.org/3/) sau https://a.example/x?y=1.") { LinkAnnotation.Url(it) }
        assertEquals("Vezi ghidul Python sau https://a.example/x?y=1.", reply.text)
        val links = reply.getLinkAnnotations(0, reply.length).associate { reply.text.substring(it.start, it.end) to (it.item as LinkAnnotation.Url).url }
        assertEquals(mapOf("ghidul Python" to "https://docs.python.org/3/", "https://a.example/x?y=1" to "https://a.example/x?y=1"), links)
    }

    @Test
    fun codeBetweenFencesStandsApartAsItWasWritten() {
        val parts = replyParts("Iată:\n\n```python\nif x:\n    print(\"**a**\")\n```\nGata.")
        assertEquals(
            listOf(ReplyPart.Words("Iată:"), ReplyPart.Code("python", "if x:\n    print(\"**a**\")"), ReplyPart.Words("Gata.")),
            parts,
        )
        // While it is still being written there is no closing fence yet.
        assertEquals(listOf(ReplyPart.Words("Iată:"), ReplyPart.Code("", "ls -la")), replyParts("Iată:\n```\nls -la"))
        assertEquals(listOf(ReplyPart.Words("fără cod")), replyParts("fără cod"))
    }

    @Test
    fun aReplyCanBeDrawnAtEveryMomentOfItsWriting() {
        val reply = """
            # Unu
            ## Doi

            Cuvinte **groase** și `cod`.
            - un punct cu [pagină](https://a.example)
              - altul, mai adânc

            1. întâi
            2. apoi
            ### Trei


            - ultimul
            Gata.
        """.trimIndent()
        for (end in 0..reply.length) {
            val drawn = chatReplyAnnotated(reply.take(end)) { LinkAnnotation.Url(it) }
            for (shown in 0..drawn.length + REVEAL_SOFT_CHARS step 7) assertTrue(softlyRevealed(drawn, shown.toFloat(), Color.Black).length <= drawn.length)
        }
    }

    @Test
    fun aConversationSaysTheHourForTodayAndTheDayForOlderOnes() {
        val before = Locale.getDefault()
        Locale.setDefault(Locale.ENGLISH)
        try {
            fun at(year: Int, month: Int, day: Int, hour: Int) = LocalDateTime.of(year, month, day, hour, 5).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val now = at(2026, 1, 2, 18)
            assertEquals("09:05", conversationMoment(at(2026, 1, 2, 9), now))
            assertEquals("Jan 1", conversationMoment(at(2026, 1, 1, 23), now))
            assertEquals("Dec 31, 2025", conversationMoment(at(2025, 12, 31, 23), now))
        } finally {
            Locale.setDefault(before)
        }
    }

    @Test
    fun anUnclosedBoldMarkLeavesNoStrayCharacter() {
        val text = boldMarksToSpans("a${CHAT_BOLD_START}b")
        assertEquals("ab", text.text)
        assertTrue(text.spanStyles.isEmpty())
    }

    @Test
    fun chatDisplayTextCleansMarkdownTablesAndEmphasis() {
        val rendered = sanitizeChatDisplayText(
            """
            **Agent self-test**
            | Tool | Result | Detail |
            | --- | --- | --- |
            | terminal_tool | ready | bridge returned output |
            """.trimIndent(),
        )

        assertTrue(rendered.contains("Agent self-test"))
        assertTrue(rendered.contains("Tool  Result  Detail"))
        assertTrue(rendered.contains("terminal_tool  ready  bridge returned output"))
        assertFalse(rendered.contains("**Agent self-test**"))
        assertFalse(rendered.contains("| --- | --- | --- |"))
    }

    @Test
    fun chatDisplayTextCleansCollapsedInlineDiagnosticTable() {
        val rendered = sanitizeChatDisplayText(
            "**Full feature test results** | Tool | Status | Detail || --- | --- | --- || **Terminal** | X error | `env_var_enabled` not defined || **Android UI** | needs service | `HermesAccessibilityUiBridge` gated",
        )

        assertTrue(rendered.contains("Full feature test results  Tool  Status  Detail"))
        assertTrue(rendered.contains("Terminal  X error  env_var_enabled not defined"))
        assertTrue(rendered.contains("Android UI  needs service  HermesAccessibilityUiBridge gated"))
        assertFalse(rendered.contains("**"))
        assertFalse(rendered.contains("`"))
        assertFalse(rendered.contains("| --- |"))
    }

    @Test
    fun chatDisplayTextCleansTranslatedChineseFileDiagnostics() {
        val rendered = sanitizeChatDisplayText(
            "**看不到1.txt文件。 **经过搜索，目前环境中没有找到任何`.txt`文件。具体情况： | 位置 | 结果 || ----- | ----- || 当前目录 `/` | 无文件 || 用户家目录 | 无文件 || 全局搜索 `*.txt` | 0个结果 || Android共享文件夹 | 访问错误 **建议： **-请告诉我1.txt的**完整路径**，我直接尝试读取。",
        )

        assertTrue(rendered.contains("看不到1.txt文件。 经过搜索"))
        assertTrue(rendered.contains("当前目录 /  无文件"))
        assertTrue(rendered.contains("Android共享文件夹  访问错误 建议： -请告诉我1.txt的完整路径"))
        assertFalse(rendered.contains("**"))
        assertFalse(rendered.contains("`"))
        assertFalse(rendered.contains("||"))
        assertFalse(rendered.contains("-----"))
    }

    @Test
    fun chatDisplayTextCleansInlineLatexWrappers() {
        val rendered = sanitizeChatDisplayText("""Area is \(a^2 + b^2\), display \[E = mc^2\], and ${'$'}${'$'}x = y + z${'$'}${'$'}.""")

        assertTrue(rendered.contains("a^2 + b^2"))
        assertTrue(rendered.contains("E = mc^2"))
        assertTrue(rendered.contains("x = y + z"))
        assertFalse(rendered.contains("\\("))
        assertFalse(rendered.contains("\\["))
        assertFalse(rendered.contains("$$"))
    }

    @Test
    fun chatDisplayTextFormatsXmlToolCalls() {
        val rendered = sanitizeChatDisplayText(
            """<terminal_tool>{"command":"pwd"}</terminal_tool>""",
        )

        assertTrue(rendered.contains("Tool call: terminal_tool"))
        assertTrue(rendered.contains("""Arguments: {"command":"pwd"}"""))
        assertFalse(rendered.contains("<terminal_tool>"))
    }

    @Test
    fun chatDisplayTextFormatsLinuxSandboxAndMcpToolCalls() {
        val rendered = sanitizeChatDisplayText(
            """
            <linux_sandbox_tool>{"action":"deploy","distro_id":"alpine-3-21"}</linux_sandbox_tool>
            <mcp_run_in_proot>{"command":"uname -a"}</mcp_run_in_proot>
            <mcp_send_terminal_input>{"command":"echo ok"}</mcp_send_terminal_input>
            """.trimIndent(),
        )

        assertTrue(rendered.contains("Tool call: linux_sandbox_tool"))
        assertTrue(rendered.contains("""Arguments: {"action":"deploy","distro_id":"alpine-3-21"}"""))
        assertTrue(rendered.contains("Tool call: mcp_run_in_proot"))
        assertTrue(rendered.contains("""Arguments: {"command":"uname -a"}"""))
        assertTrue(rendered.contains("Tool call: mcp_send_terminal_input"))
        assertFalse(rendered.contains("<linux_sandbox_tool>"))
        assertFalse(rendered.contains("<mcp_run_in_proot>"))
    }

    @Test
    fun chatDisplayTextFormatsMemoryToolAliases() {
        val rendered = sanitizeChatDisplayText(
            """
            <memory_search>{"query":"sandbox notes"}</memory_search>
            <memory_add>{"content":"alpine deploy ok"}</memory_add>
            <memory_delete>{"id":"mem-1"}</memory_delete>
            <memory_list>{}</memory_list>
            """.trimIndent(),
        )

        assertTrue(rendered.contains("Tool call: memory_search"))
        assertTrue(rendered.contains("Tool call: memory_add"))
        assertTrue(rendered.contains("Tool call: memory_delete"))
        assertTrue(rendered.contains("Tool call: memory_list"))
        assertFalse(rendered.contains("<memory_search>"))
        assertFalse(rendered.contains("<memory_add>"))
    }

    @Test
    fun chatDisplayTextRemovesMarkdownCodeFenceMarkers() {
        val rendered = sanitizeChatDisplayText(
            """
            ```json
            {"ok":true}
            ```
            """.trimIndent(),
        )

        assertTrue(rendered.contains("""{"ok":true}"""))
        assertFalse(rendered.contains("```"))
    }

    @Test
    fun chatDisplayTextPreservesParagraphBreaksAndIntentionalLineBreaks() {
        val rendered = sanitizeChatDisplayText(
            "First paragraph.\n\nSecond paragraph.\nSecond line.",
        )

        assertTrue(rendered.contains("First paragraph.\n\nSecond paragraph."))
        assertTrue(rendered.endsWith("Second paragraph.\nSecond line."))
    }

    @Test
    fun composerStatusCollapsesWhenKeyboardIsVisible() {
        assertTrue(shouldShowComposerStatus(tinyRuntimeViewport = false, imeVisible = false))
        assertFalse(shouldShowComposerStatus(tinyRuntimeViewport = true, imeVisible = false))
        assertFalse(shouldShowComposerStatus(tinyRuntimeViewport = false, imeVisible = true))
    }

    @Test
    fun generationElapsedFormattingIsStableAndNeverNegative() {
        assertEquals("0s", formatGenerationElapsed(-1L))
        assertEquals("9s", formatGenerationElapsed(9L))
        assertEquals("1m 00s", formatGenerationElapsed(60L))
        assertEquals("6m 16s", formatGenerationElapsed(376L))
    }
}
