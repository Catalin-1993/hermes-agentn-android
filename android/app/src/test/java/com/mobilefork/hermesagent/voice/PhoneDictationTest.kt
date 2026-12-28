package com.mobilefork.hermesagent.voice

import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class PhoneDictationTest {
    private val mic = SpokenSound()
    private var result: String? = null
    private var failure: String? = null
    private var language: String? = null
    private var listenings = 0
    private val partials = mutableListOf<String>()
    private val stretches = mutableListOf<String>()

    private val listener = object : LocalVoiceListener {
        override fun onPartial(text: String) { partials += text }
        override fun onStretch(index: Int, text: String, final: Boolean) { if (final) stretches += text }
        override fun onLanguage(tag: String) { language = tag }
        override fun onListening() { listenings += 1 }
        override fun onTranscribing() = Unit
        override fun onResult(text: String) { result = text }
        override fun onFailed(message: String) { failure = message }
    }

    private fun dictation(ears: Recognizers, languages: List<String> = listOf("en-US", "ro-RO", "de-DE"), untilPause: Boolean = false, online: Boolean = true) =
        PhoneDictation(listener, languages, ears, mic, untilPause, null, { online }).also { it.start() }

    private fun PhoneDictation.end(): String {
        finish()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(6))
        return requireNotNull(result) { "nothing came: $failure" }
    }

    /** The words of [text] that are of a language, by the two letters the test's recognizers write them with. */
    private fun lettersOf(code: String, text: String) = Regex(code).findAll(text).count() * 2

    @Test
    fun pausesDoNotInterruptIt() {
        val ears = Recognizers()
        val dictation = dictation(ears)
        repeat(3) {
            mic.hear(3_000, "en-US")
            mic.hear(8_000)
        }
        assertEquals("the microphone stays open from the first word to the last", 1, mic.starts)
        assertEquals("it says once that it listens", 1, listenings)
        assertTrue("no recognizer is started again at a pause: ${ears.opened}", ears.opened.size <= 3)
        assertEquals(3, stretches.size)
        val text = dictation.end()
        assertEquals(3 * 24 * 2, lettersOf("en", text))
        assertEquals(null, failure)
    }

    @Test
    fun aRecognizerThatEndsAtEveryPauseIsRenewedUnseen() {
        val dictation = dictation(Recognizers(endAtPause = true))
        repeat(4) {
            mic.hear(2_500, "en-US")
            mic.hear(3_000)
        }
        assertEquals(1, mic.starts)
        assertEquals(1, listenings)
        assertEquals(4, stretches.size)
        assertEquals(4 * 20 * 2, lettersOf("en", dictation.end()))
    }

    @Test
    fun itWritesTheLanguageThatIsSpokenNotThePhones() {
        val dictation = dictation(Recognizers())
        mic.hear(4_000, "ro-RO")
        mic.hear(3_000)
        assertEquals("ro-RO", language)
        val text = dictation.end()
        assertEquals("nothing said before the language was found is lost", 32 * 2, lettersOf("ro", text))
        assertFalse(text, text.contains("x"))
    }

    @Test
    fun aLanguageFurtherDownTheListIsFoundFromTheSameRecording() {
        val ears = Recognizers()
        val dictation = dictation(ears)
        mic.hear(5_000, "de-DE")
        mic.hear(3_000)
        assertEquals("de-DE", language)
        assertEquals(listOf("de-DE"), ears.listening.map { it.language })
        assertEquals(40 * 2, lettersOf("de", dictation.end()))
    }

    @Test
    fun whenOnlyOneMayListenAtATimeTheLanguagesTakeTurns() {
        val dictation = dictation(Recognizers(together = 1))
        mic.hear(5_000, "ro-RO")
        mic.hear(3_000)
        mic.hear(3_000, "ro-RO")
        mic.hear(3_000)
        val text = dictation.end()
        assertTrue(text, lettersOf("ro", text) >= 24 * 2)
        assertEquals("ro-RO", language)
    }

    @Test
    fun aFaultInTheMiddleLosesNoWord() {
        val ears = Recognizers()
        val dictation = dictation(ears)
        mic.hear(4_000, "en-US")
        ears.listening.toList().forEach { it.fail(EarProblem.Fault) }
        mic.hear(3_000, "en-US")
        mic.hear(3_000)
        assertEquals(1, mic.starts)
        assertTrue(lettersOf("en", dictation.end()) >= 50 * 2)
    }

    @Test
    fun withoutInternetItSaysSoInsteadOfGuessing() {
        dictation(Recognizers(known = setOf("en-US")), listOf("ro-RO", "en-US"), online = false)
        mic.hear(2_000, "ro-RO")
        assertEquals(NO_INTERNET, failure)
        assertEquals(emptyList<String>(), stretches)
    }

    @Test
    fun aLanguageThePhoneDoesNotKnowIsPassedOver() {
        val dictation = dictation(Recognizers(known = setOf("en-US")), listOf("ro-RO", "en-US"))
        mic.hear(3_000, "en-US")
        mic.hear(3_000)
        assertEquals(24 * 2, lettersOf("en", dictation.end()))
    }

    @Test
    fun inAConversationThePauseEndsIt() {
        dictation(Recognizers(), untilPause = true)
        mic.hear(3_000)
        assertEquals("silence before the first word ends nothing", null, result)
        mic.hear(2_500, "ro-RO")
        mic.hear(6_000)
        assertEquals(20 * 2, lettersOf("ro", requireNotNull(result)))
        assertEquals("ro-RO", language)
    }

    @Test
    fun aMinuteWithoutAWordEndsIt() {
        dictation(Recognizers())
        mic.hear(3_000, "en-US")
        mic.hear(50_000)
        assertEquals(null, result)
        mic.hear(16_000)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3))
        assertEquals(24 * 2, lettersOf("en", requireNotNull(result)))
    }

    @Test
    fun aMicrophoneTakenByAnotherAppIsReportedAndWhatWasSaidIsKept() {
        dictation(Recognizers())
        mic.hear(2_500, "en-US")
        mic.onLost()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(6))
        assertEquals(20 * 2, lettersOf("en", requireNotNull(result)))
    }
}
