package com.mobilefork.hermesagent.ui.chat

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatRevealTest {
    private val frame = 1 / 60f

    private fun secondsToWrite(length: Int): Float {
        var pace = RevealPace(0f, 0f)
        var frames = 0
        while (pace.shown < length + REVEAL_SOFT_CHARS) {
            val next = nextReveal(pace, length, frame)
            assertTrue("the writing never goes back", next.shown >= pace.shown)
            assertTrue("and never drops a block of text at once", next.shown - pace.shown <= 16f)
            pace = next
            frames++
            assertTrue("it must end", frames < 60 * 60)
        }
        return frames * frame
    }

    @Test
    fun aShortReplyIsWrittenUnhurriedAndALongOneStillCatchesUp() {
        assertTrue(secondsToWrite(20) in 0.5f..2f)
        assertTrue(secondsToWrite(400) in 1.5f..5f)
        assertTrue(secondsToWrite(4_000) < 11f)
    }

    @Test
    fun theLastLettersComeUpOneAfterAnotherAndTheWordKeepsItsPlace() {
        val text = AnnotatedString("The quick brownish fox")
        val shown = softlyRevealed(text, 12f, Color.Black)
        assertEquals("the word being written is laid out whole", "The quick brownish", shown.text)
        val alpha = shown.spanStyles.sortedBy { it.start }.map { it.item.color.alpha }
        assertEquals(alpha.sortedDescending(), alpha)
        assertEquals("what is not written yet is invisible", 0f, alpha.last())
        assertTrue(alpha.first() > 0.5f)
        assertEquals("a finished text is left as it was", text, softlyRevealed(text, (text.length + REVEAL_SOFT_CHARS).toFloat(), Color.Black))
    }
}
