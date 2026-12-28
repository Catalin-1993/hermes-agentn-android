package com.mobilefork.hermesagent.ui.library

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.example.data.model.NotionBlockType
import com.example.data.model.NotionBlockType.BULLET_LIST_ITEM
import com.example.data.model.NotionBlockType.DIVIDER
import com.example.data.model.NotionBlockType.HEADING_1
import com.example.data.model.NotionBlockType.PARAGRAPH
import com.example.data.model.NotionBlockType.TODO
import com.mobilefork.hermesagent.library.Mark
import com.mobilefork.hermesagent.library.PageMarkdown
import com.mobilefork.hermesagent.library.indent
import com.mobilefork.hermesagent.library.newPage
import com.mobilefork.hermesagent.library.withText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageEditorTest {
    private var time = 1_000L
    private fun editor(text: String) = PageEditor(newPage("Pagina", text, now = time), clock = { time })
    private fun PageEditor.text() = PageMarkdown.write(blocks)
    private fun PageEditor.put(index: Int, text: String, cursor: Int = text.length) = blocks[index].id.let { id ->
        arrived(id)
        type(id, TextFieldValue(text, TextRange(cursor)))
        wanted?.let { arrived(it.id) }
    }

    @Test
    fun enterSplitsALineAndGoesOnWithAList() {
        val editor = editor("- unu doi")
        editor.put(0, "unu\n doi", cursor = 4)
        assertEquals(listOf(BULLET_LIST_ITEM to "unu", BULLET_LIST_ITEM to " doi"), editor.blocks.map { it.type to it.content })
        assertEquals("the cursor stands in the new line, before its first letter", editor.blocks[1].id to TextRange(0), editor.writing to editor.selection)
        editor.put(1, "\n", cursor = 1)
        // An empty line of a list ends it when Enter is pressed there again.
        val end = editor("- unu\n- ")
        end.put(1, "\n", cursor = 1)
        assertEquals(listOf(BULLET_LIST_ITEM, PARAGRAPH), end.blocks.map { it.type })
    }

    @Test
    fun enterAfterAHeadingWritesText() {
        val editor = editor("# Titlu")
        editor.put(0, "Titlu\n")
        assertEquals(listOf(HEADING_1, PARAGRAPH), editor.blocks.map { it.type })
        editor.put(0, "\nTitlu", cursor = 1)
        assertEquals("Enter in front of it makes room above", listOf(PARAGRAPH, HEADING_1, PARAGRAPH), editor.blocks.map { it.type })
    }

    @Test
    fun backspaceInFrontOfALineUndoesWhatItIsThenJoinsIt() {
        val editor = editor("primul\n\n- a\n  - al doilea")
        val id = editor.blocks[2].id
        editor.backspace(id)
        assertEquals(0, editor.blocks[2].indent)
        editor.backspace(id)
        assertEquals(PARAGRAPH, editor.blocks[2].type)
        editor.backspace(id)
        assertEquals(listOf("primul", "aal doilea"), editor.blocks.map { it.content })
        assertEquals("the cursor is where the two met", 1, editor.wanted?.cursor)
    }

    @Test
    fun signsAtTheStartOfALineTurnItIntoWhatTheyStandFor() {
        val editor = editor("")
        editor.put(0, "#")
        editor.put(0, "# ")
        assertEquals(HEADING_1 to "", editor.blocks[0].let { it.type to it.content })
        val list = editor("")
        list.put(0, "- ")
        list.put(0, "[]")
        list.put(0, "[] ")
        assertEquals(TODO, list.blocks[0].type)
        val line = editor("")
        line.put(0, "---")
        assertEquals(listOf(DIVIDER, PARAGRAPH), line.blocks.map { it.type })
    }

    @Test
    fun aPastedTextBecomesItsBlocks() {
        val editor = editor("")
        editor.put(0, "# Plan\n- [ ] unu\n- [x] doi\n\nGata")
        assertEquals("# Plan\n\n- [ ] unu\n- [x] doi\n\nGata", editor.text())
        assertEquals(editor.blocks.last().id, editor.writing)
        val inside = editor("abc")
        inside.put(0, "abX\n# Y\nZc", cursor = 9)
        assertEquals("abX\n\n# Y\n\nZc", inside.text())
        assertEquals(TextRange(1), inside.selection)
    }

    @Test
    fun aWordTypedIsTakenBackAtOnceAndComesAgain() {
        val editor = editor("")
        "abc".indices.forEach { time += 100; editor.put(0, "abc".take(it + 1)) }
        time += 5_000
        editor.put(0, "abcd")
        editor.undo()
        assertEquals("abc", editor.text())
        editor.undo()
        assertEquals("", editor.text())
        assertFalse(editor.canUndo)
        editor.redo()
        assertEquals("abc", editor.text())
        assertTrue(editor.canRedo)
        editor.put(0, "abcx")
        assertFalse("something new was written instead", editor.canRedo)
    }

    @Test
    fun boldGoesAroundTheChosenWordsAndAwayAgain() {
        val editor = editor("un pas mare")
        val id = editor.blocks[0].id
        editor.arrived(id)
        editor.type(id, TextFieldValue("un pas mare", TextRange(3, 6)))
        editor.mark(Mark.Bold)
        assertEquals("un **pas** mare", editor.text())
        assertEquals(TextRange(5, 8), editor.selection)
        editor.mark(Mark.Italic)
        assertEquals("un ***pas*** mare", editor.text())
        editor.mark(Mark.Italic)
        editor.mark(Mark.Bold)
        assertEquals("un pas mare", editor.text())
    }

    @Test
    fun theKeyboardKeepsTheWordItIsWorkingOn() {
        val editor = editor("")
        val id = editor.blocks[0].id
        editor.arrived(id)
        editor.type(id, TextFieldValue("Bun", TextRange(3), TextRange(0, 3)))
        assertEquals(TextRange(0, 3), editor.valueOf(editor.blocks[0]).composition)
        editor.type(id, TextFieldValue("Bun\n", TextRange(4)))
        assertEquals(null, editor.valueOf(editor.blocks[0]).composition)
    }

    @Test
    fun itsOwnSavesComeBackUnnoticedAndThoseOfTheAgentAreShown() {
        val page = newPage("Pagina", "unu", now = time)
        val editor = PageEditor(page, clock = { time })
        editor.put(0, "unu doi")
        assertTrue(editor.unsaved)
        val at = editor.saving()
        assertFalse(editor.unsaved)
        editor.put(0, "unu doi trei")
        editor.follow(page.withText("unu doi").copy(lastModified = at))
        assertEquals("what was typed since stays", "unu doi trei", editor.text())
        editor.follow(page.withText("de la agent").copy(lastModified = at + 500))
        assertEquals("de la agent", editor.text())
        assertFalse(editor.unsaved)
        editor.undo()
        assertEquals("unu doi trei", editor.text())
    }

    @Test
    fun linesMoveAndCopyWithTheirNames() {
        val editor = editor("a\n\nb\n\nc")
        val (a, b) = editor.blocks.map { it.id }
        editor.move(a, 1)
        editor.move(a, 5)
        assertEquals("a line does not leave the page", listOf("b", "a", "c"), editor.blocks.map { it.content })
        editor.duplicate(b)
        assertEquals(4, editor.blocks.map { it.id }.toSet().size)
        editor.remove(b)
        editor.undo()
        assertEquals(listOf("b", "b", "a", "c"), editor.blocks.map { it.content })
    }

    @Test
    fun aNewBlockTakesThePlaceOfAnEmptyLine() {
        val editor = editor("text")
        editor.put(0, "text\n")
        editor.add(com.example.data.model.NotionBlock(type = NotionBlockType.TABLE, tableRows = listOf(listOf("", ""))))
        assertEquals(listOf(PARAGRAPH, NotionBlockType.TABLE, PARAGRAPH), editor.blocks.map { it.type })
        assertEquals("and writing goes on under it", editor.blocks.last().id, editor.wanted?.id)
    }
}
