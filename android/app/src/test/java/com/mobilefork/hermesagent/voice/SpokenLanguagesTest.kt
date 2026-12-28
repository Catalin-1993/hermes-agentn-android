package com.mobilefork.hermesagent.voice

import com.mobilefork.hermesagent.data.AppSettingsStore
import com.mobilefork.hermesagent.ui.chat.VoiceSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class SpokenLanguagesTest {
    private val app get() = RuntimeEnvironment.getApplication()

    @Test
    fun theLastOneUnderstoodComesFirstAndEachLanguageOnce() {
        assertEquals(listOf("ro-RO", "en-GB", "de-DE"), SpokenLanguages.likeliest(listOf("ro-RO", "", "ro", "en-GB", "en", "de"), phone = listOf("en-GB")))
        assertEquals("more than four cannot be told apart in time", 4, SpokenLanguages.likeliest(listOf("ro", "en", "de", "fr", "it"), emptyList()).size)
    }

    @Test
    fun aPhoneInEnglishStillListensForRomanian() {
        AppSettingsStore(app).update { it.copy(languageTag = "en") }
        val languages = SpokenLanguages.of(app)
        assertTrue(languages.toString(), "ro-RO" in languages && languages.first().startsWith("en"))
        VoiceSettings(app).lastSpokenLanguage = "ro-RO"
        assertEquals("ro-RO", SpokenLanguages.of(app).first())
    }

    @Test
    fun aChosenLanguageIsTheOnlyOne() {
        VoiceSettings(app).spokenLanguage = "ro"
        assertEquals(listOf("ro-RO"), SpokenLanguages.of(app))
        assertTrue(SpokenLanguages.offered(app).map { it.substringBefore('-') }.containsAll(listOf("ro", "en", "de", "fr", "es")))
    }

    @Test
    fun lettersNobodyHereReadsBecomeLatinOnes() {
        assertEquals("Da, Sigur.", inKnownLetters("Да, Сигур.") { listOf("en-US", "ro-RO") })
        assertEquals("Да, конечно.", inKnownLetters("Да, конечно.") { listOf("ru-RU", "en-US") })
        assertEquals("Bună dimineața!", inKnownLetters("Bună dimineața!") { listOf("ro-RO") })
    }
}
