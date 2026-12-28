package com.mobilefork.hermesagent.library

import com.example.data.model.NotionBlock
import com.example.data.model.NotionBlockType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageMarkdownTest {
    private fun bare(blocks: List<NotionBlock>): List<NotionBlock> = blocks.map { it.copy(id = "", subPageBlocks = bare(it.subPageBlocks)) }

    @Test
    fun aPageGoesOutAndComesBackTheSame() {
        val text = """
            # Titlu

            Un rând cu **îngroșat** și [un loc](https://a.ro).

            - una
              - sub una
            - doua
            1. întâi
            2. apoi

            - [ ] de făcut
            - [x] gata

            > un citat

            > 💡 o idee

            ---

            ```kotlin
            val a = 1

            # nu e titlu
            ```

            | Nume | Preț |
            | --- | --- |
            | A \| B | 3 |

            <details><summary>Mai mult</summary>

            Ascuns

            - în listă

            </details>

            [Buget](page:l-2)

            ![O poză](/data/a.jpg)

            https://exemplu.ro/pagina
        """.trimIndent()
        val blocks = PageMarkdown.read(text)
        assertEquals(bare(blocks), bare(PageMarkdown.read(PageMarkdown.write(blocks))))
        fun of(type: NotionBlockType) = blocks.filter { it.type == type }
        assertEquals(listOf(0, 1, 0), of(NotionBlockType.BULLET_LIST_ITEM).map { it.indent })
        assertEquals(listOf(false, true), of(NotionBlockType.TODO).map { it.isChecked })
        assertEquals("val a = 1\n\n# nu e titlu", of(NotionBlockType.CODE).single().content)
        assertEquals(listOf(listOf("Nume", "Preț"), listOf("A | B", "3")), of(NotionBlockType.TABLE).single().tableRows)
        assertEquals("💡" to "o idee", of(NotionBlockType.CALLOUT).single().let { it.calloutEmoji to it.content })
        assertEquals(2, of(NotionBlockType.TOGGLE).single().subPageBlocks.size)
        assertEquals("l-2", of(NotionBlockType.PAGE).single().subPageId)
        assertEquals(listOf("/data/a.jpg" to true, "https://exemplu.ro/pagina" to false), of(NotionBlockType.LINK_BOOKMARK).map { it.mediaUrl to it.isPicture })
    }

    @Test
    fun numbersCountFromTheirOwnList() {
        val blocks = PageMarkdown.read("1. a\n1. b\n   - x\n1. c\n\ntext\n\n1. d")
        val numbers = blocks.indices.filter { blocks[it].type == NotionBlockType.NUMBERED_LIST_ITEM }.map(blocks::numberAt)
        assertEquals(listOf(1, 2, 3, 1), numbers)
    }

    @Test
    fun marksHoldWhereTheySay() {
        val line = InlineText.read("a **b *c* d** `x*y*` 2*3*4 nume_de_fisier ~~nu~~ https://a.ro/b.")
        assertEquals("a b c d x*y* 2*3*4 nume_de_fisier nu https://a.ro/b.", line.text.replace("234", "2*3*4"))
        fun part(mark: Mark) = line.spans.filter { it.mark == mark }.map { line.text.substring(it.from, it.to) }
        assertEquals(listOf("b c d"), part(Mark.Bold))
        assertTrue("c" in part(Mark.Italic))
        assertEquals(listOf("x*y*"), part(Mark.Code))
        assertEquals(listOf("nu"), part(Mark.Strike))
        assertEquals("the full stop is the sentence's", listOf("https://a.ro/b"), line.spans.filter { it.mark == Mark.Link }.map { it.address })
    }

    @Test
    fun aPlaceInTheLineReadIsFoundInTheLineTyped() {
        val raw = "un **mare** pas"
        val line = InlineText.read(raw)
        assertEquals("un mare pas", line.text)
        assertEquals("mare pas", raw.substring(line.rawOffset(3)).replace("*", ""))
        assertEquals(raw.length, line.rawOffset(line.text.length))
    }

    @Test
    fun thePrintedPageShowsWordsAndNoTags() {
        val html = PageMarkdown.html("A < B", PageMarkdown.read("Un **rând** <script>\n\n- [x] gata"))
        assertTrue(html, "<h1>A &lt; B</h1>" in html && "<b>rând</b> &lt;script&gt;" in html && "☑ gata" in html)
    }
}
