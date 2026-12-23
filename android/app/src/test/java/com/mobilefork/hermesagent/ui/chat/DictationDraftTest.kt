package com.mobilefork.hermesagent.ui.chat

import androidx.compose.ui.text.TextRange
import org.junit.Assert.assertEquals
import org.junit.Test

/** Speech and typing in one text: what is heard never undoes what the person wrote. */
class DictationDraftTest {
    private fun DictationDraft.hear(index: Int, text: String, final: Boolean = false) = hear(index, text.split(" ").filter { it.isNotBlank() }, final)
    private fun DictationDraft.type(to: String) = type(text, to)

    @Test
    fun aNewerReadingTakesThePlaceOfTheEarlierOneAfterWhatWasThere() {
        val draft = DictationDraft("Salut.")
        draft.hear(0, "vreau")
        draft.hear(0, "vreau o casă")
        assertEquals("Salut. vreau o casă", draft.text)
        assertEquals(listOf(TextRange(6, 19)), draft.provisional)
        draft.hear(0, "Vreau o masă.", final = true)
        assertEquals("Salut. Vreau o masă.", draft.text)
        assertEquals(emptyList<TextRange>(), draft.provisional)
        draft.hear(0, "târziu")
        assertEquals("Salut. Vreau o masă.", draft.text)
    }

    @Test
    fun aStretchReadLateGoesBeforeTheNextOne() {
        val draft = DictationDraft("")
        draft.hear(0, "")
        draft.hear(1, "doi")
        draft.hear(0, "unu", final = true)
        assertEquals("unu doi", draft.text)
        draft.hear(1, "doi trei", final = true)
        assertEquals("unu doi trei", draft.text)
    }

    @Test
    fun aCorrectedWordStaysWhileMoreIsSaid() {
        val draft = DictationDraft("")
        draft.hear(0, "scrie lui Andre")
        draft.type("scrie lui Andrei")
        draft.hear(0, "Scrie lui Andre mâine dimineață")
        assertEquals("scrie lui Andrei mâine dimineață", draft.text)
        draft.type("scrie lui Andrei dimineață")
        draft.hear(0, "Scrie-i lui Andre mâine dimineață la opt.", final = true)
        assertEquals("scrie lui Andrei dimineață la opt.", draft.text)
    }

    @Test
    fun deletedWordsDoNotComeBack() {
        val draft = DictationDraft("Notă:")
        draft.hear(0, "unu doi trei")
        draft.type("Notă:")
        draft.hear(0, "unu doi trei patru", final = true)
        assertEquals("Notă: patru", draft.text)
    }

    @Test
    fun aChangeInTheOlderTextLeavesTheSpokenWordsAlone() {
        val draft = DictationDraft("Bun ziua")
        draft.hear(0, "ce mai")
        draft.type("Bună ziua ce mai")
        draft.hear(0, "ce mai faci", final = true)
        assertEquals("Bună ziua ce mai faci", draft.text)
    }

    @Test
    fun wordsHeardWhileAKeyWasPressedAreKept() {
        val draft = DictationDraft("Bun ziua")
        draft.hear(0, "ce")
        val drawn = draft.text
        draft.hear(0, "ce mai faci")
        draft.type(drawn, "Bună ziua ce")
        assertEquals("Bună ziua ce mai faci", draft.text)
    }

    @Test
    fun theCursorStaysAtItsWordAndAtTheEnd() {
        val change = TextChange.between("unu doi", "unu doi trei")
        assertEquals(3, change.moved(3, 7))
        assertEquals(12, change.moved(7, 7))
        assertEquals(8, TextChange.between("un doi", "unu doi").moved(7, 9))
    }
}
