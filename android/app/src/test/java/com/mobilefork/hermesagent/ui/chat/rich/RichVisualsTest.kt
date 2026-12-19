package com.mobilefork.hermesagent.ui.chat.rich

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RichVisualsTest {
    @Test
    fun picturesOnTheirOwnLinesBecomeOneGalleryAndTheProseAroundThemStays() {
        val segments = parseRichSegments(
            "Two dishes:\n![Pasta](https://a.example/p.jpg)\n\n![Soup](https://b.example/s.jpg)\nEnjoy.",
        )
        assertEquals(RichSegment.Text("Two dishes:"), segments[0])
        val gallery = segments[1] as RichSegment.Images
        assertEquals(listOf("Pasta", "Soup"), gallery.images.map { it.alt })
        assertEquals(RichSegment.Text("Enjoy."), segments[2])
    }

    @Test
    fun aPictureThatIsNotHttpsOrSitsInASentenceStaysText() {
        listOf(
            "![x](http://a.example/p.jpg)",
            "See ![x](https://a.example/p.jpg) here",
            "![x](javascript:alert(1))",
        ).forEach { content ->
            assertTrue(content, parseRichSegments(content).none { it is RichSegment.Images })
        }
    }

    @Test
    fun aMarkdownTableIsDrawnAndItsCellsLineUpWithTheHeader() {
        val table = parseRichSegments("Plans:\n| Plan | Price |\n|---|:---:|\n| **Pro** | 10 |\n| Free |\nAfter")
            .filterIsInstance<RichSegment.Table>()
            .single()
        assertEquals(listOf("Plan", "Price"), table.columns)
        assertEquals(listOf(listOf("Pro", "10"), listOf("Free", "")), table.rows)
        assertTrue(table.rows.all { it.size == table.columns.size })
    }

    @Test
    fun aSentenceWithAPipeAboveARuleIsNotATable() {
        assertTrue(parseRichSegments("Pick a | b\n---\nDone").none { it is RichSegment.Table })
    }

    @Test
    fun picturesAndTablesInsideCodeStayCode() {
        val content = "```\n![x](https://a.example/p.jpg)\n| a | b |\n|---|---|\n```"
        assertTrue(parseRichSegments(content).all { it is RichSegment.Text })
    }

    @Test
    fun savedTextKeepsTablesAndPicturesButAVoiceReadsOnlyTheProse() {
        val content = "Intro\n| a | b |\n|---|---|\n| 1 | 2 |\n![Cat](https://a.example/c.jpg)\n```chart\n{}\n```\nEnd"
        val saved = textWithoutRichBlocks(content)
        val reparsed = parseRichSegments(saved)
        assertEquals(1, reparsed.filterIsInstance<RichSegment.Table>().size)
        assertEquals(1, reparsed.filterIsInstance<RichSegment.Images>().size)
        assertFalse(saved.contains("```"))
        val spoken = speakableReplyText(content)
        assertTrue(spoken.contains("Intro") && spoken.contains("End"))
        assertFalse(spoken.contains("|") || spoken.contains("https://"))
    }

    @Test
    fun aPictureCornerNamesTheSiteNotTheWholeAddress() {
        assertEquals("bbc", imageSourceLabel("https://www.bbc.co.uk/news/a.jpg"))
        assertEquals("example", imageSourceLabel("https://images.example.com/a.jpg"))
        assertEquals("", imageSourceLabel("not a url"))
    }

    @Test
    fun aUiFenceAndItsAliasesAreDrawnNatively() {
        listOf("ui", "visual", "a2ui").forEach { fence ->
            val block = parseRichSegments("```$fence\n{\"type\":\"steps\",\"items\":[\"a\"]}\n```").single() as RichSegment.Block
            assertEquals(RichLanguage.Ui, block.language)
        }
    }

    @Test
    fun aUiDocumentKeepsWhatItCanDrawAndSkipsTheRest() {
        val parsed = parseUiSpec(
            """
            {"title":"Pasta","blocks":[
              {"type":"hologram","items":["x"]},
              {"type":"facts","items":[{"icon":"clock","title":"Time","value":45}]},
              {"type":"steps","items":[]},
              {"type":"gallery","items":[{"title":"no picture"},{"title":"ok","image":"https://a.example/p.jpg"}]},
              {"type":"chart","chart":{"type":"bar","labels":["a"],"data":[1]}}
            ]}
            """.trimIndent(),
        ) as UiParse.Ok
        assertEquals("Pasta", parsed.document.title)
        assertEquals(listOf(UiKind.Facts, UiKind.Gallery, UiKind.Chart), parsed.document.nodes.map { it.kind })
        assertEquals("45", parsed.document.nodes[0].items.single().value)
        assertEquals(listOf("ok"), parsed.document.nodes[1].items.map { it.title })
        assertNotNull(parsed.document.nodes[2].chart)
    }

    @Test
    fun aUiBlockWithNothingToDrawIsRefusedSoItsSourceShows() {
        assertTrue(parseUiSpec("not json") is UiParse.Refused)
        assertTrue(parseUiSpec("""{"blocks":[{"type":"cards","items":[]}]}""") is UiParse.Refused)
        assertTrue(parseUiSpec("""[{"type":"callout","tone":"warning","text":"Careful"}]""") is UiParse.Ok)
    }

    @Test
    fun picturesInAUiBlockLoadOnlyOverHttps() {
        val parsed = parseUiSpec("""{"type":"list","items":[{"title":"a","image":"http://a.example/p.jpg"}]}""") as UiParse.Ok
        assertEquals("", parsed.document.nodes.single().items.single().image)
    }

    @Test
    fun aFilledInFormSendsOneLinePerAnsweredQuestionAndStaysShort() {
        val parsed = parseUiSpec(
            """
            {"type":"choices","questions":[
              {"label":"Diet?","options":["Vegan","Any"],"selected":"Any"},
              {"label":"Extras","options":["Salad","Bread","Wine"],"multiple":true},
              {"label":"Only one option","options":["x"]}
            ]}
            """.trimIndent(),
        ) as UiParse.Ok
        val questions = parsed.document.nodes.single().questions
        assertEquals(2, questions.size)
        assertEquals(listOf(1), questions[0].selected)
        val answer = choicesAnswerText(questions, mapOf(0 to setOf(1), 1 to setOf(2, 0)))
        assertEquals("Diet: Any\nExtras: Salad, Wine", answer)
        assertEquals("", choicesAnswerText(questions, emptyMap()))
        val long = questions.map { it.copy(options = listOf("o".repeat(400), "p")) }
        assertTrue(choicesAnswerText(long, mapOf(0 to setOf(0), 1 to setOf(0))).length <= WidgetIntentGate.MAX_LENGTH)
    }

    @Test
    fun aComparisonNeedsTwoThingsOrRowsToCompare() {
        assertTrue(parseUiSpec("""{"type":"compare","items":[{"title":"Only one"}]}""") is UiParse.Refused)
        val parsed = parseUiSpec(
            """{"type":"compare","items":[{"title":"A"},{"title":"B"}],"rows":[{"label":"Price","values":["1","2"]}]}""",
        ) as UiParse.Ok
        val node = parsed.document.nodes.single()
        assertEquals(listOf("A", "B"), node.headers)
        assertEquals(listOf("1", "2"), node.rows.single().values)
    }

    @Test
    fun anIconNameIsForgivingAndAnUnknownOneDrawsNothing() {
        assertNotNull(uiIcon("Trending Up"))
        assertNotNull(uiIcon("chef"))
        assertNull(uiIcon("definitely-not-an-icon"))
        assertNull(uiIcon(""))
    }
}
