package com.mobilefork.hermesagent.voice

import android.content.Context
import android.content.res.Resources
import android.icu.text.Transliterator
import android.icu.util.ULocale
import android.os.Build
import android.view.inputmethod.InputMethodManager
import com.mobilefork.hermesagent.data.AppSettingsStore
import com.mobilefork.hermesagent.ui.chat.VoiceSettings
import java.util.Locale

/**
 * The languages the person may be speaking. The phone's recognizer has to be told one, and the language of
 * the phone is only a guess: many people keep it in English and speak another one.
 */
object SpokenLanguages {
    /** The languages the app itself speaks, tried after everything that is known about the person. */
    private val ofTheApp = listOf("en", "ro", "de")
    private const val MOST = 4

    /** The one the person chose, or every likely one with the likeliest first. */
    fun of(context: Context): List<String> {
        val settings = VoiceSettings(context)
        settings.spokenLanguage.takeIf { it.isNotBlank() }?.let { return listOf(withRegion(it, emptyList())) }
        val phone = phoneLanguages()
        val app = runCatching { AppSettingsStore(context).load().languageTag }.getOrDefault("")
        return likeliest(listOf(settings.lastSpokenLanguage, app) + phone + keyboardLanguages(context) + ofTheApp, phone)
    }

    /** Each language once, in the region the person has it in. */
    internal fun likeliest(tags: List<String>, phone: List<String>): List<String> =
        tags.filter { it.isNotBlank() }
            .map { withRegion(it, phone) }
            .distinctBy { Locale.forLanguageTag(it).language }
            .take(MOST)

    /** What Settings offers: what is likely for this person first, then the most spoken ones. */
    fun offered(context: Context): List<String> =
        (likeliest(listOf(runCatching { AppSettingsStore(context).load().languageTag }.getOrDefault("")) + phoneLanguages() + keyboardLanguages(context) + ofTheApp, phoneLanguages()) + common)
            .distinctBy { Locale.forLanguageTag(it).language }

    private val common = listOf("es-ES", "fr-FR", "it-IT", "pt-BR", "nl-NL", "pl-PL", "hu-HU", "uk-UA", "ru-RU", "tr-TR", "el-GR", "bg-BG", "cs-CZ", "sv-SE", "ar-EG", "hi-IN", "zh-CN", "ja-JP", "ko-KR")

    private fun phoneLanguages(): List<String> {
        val list = Resources.getSystem().configuration.locales
        return (0 until list.size()).map { list[it].toLanguageTag() }
    }

    /** Someone who writes a language on this phone probably speaks it too. */
    private fun keyboardLanguages(context: Context): List<String> = runCatching {
        val keyboards = context.getSystemService(InputMethodManager::class.java)
        keyboards.enabledInputMethodList.flatMap { keyboards.getEnabledInputMethodSubtypeList(it, true) }
            .filter { it.mode == "keyboard" }
            .mapNotNull { type -> type.languageTag.ifBlank { @Suppress("DEPRECATION") type.locale.replace('_', '-') }.takeIf { Locale.forLanguageTag(it).language.isNotBlank() } }
    }.getOrDefault(emptyList())

    /** Recognizers want a region as well: the phone's own for that language, or the most usual one. */
    private fun withRegion(tag: String, phone: List<String>): String {
        val asked = Locale.forLanguageTag(tag)
        if (asked.country.isNotBlank()) return "${asked.language}-${asked.country}"
        phone.map(Locale::forLanguageTag).firstOrNull { it.language == asked.language && it.country.isNotBlank() }?.let { return "${it.language}-${it.country}" }
        val region = runCatching { ULocale.addLikelySubtags(ULocale.forLanguageTag(asked.language)).country }.getOrDefault("")
        return if (region.isBlank()) asked.language else "${asked.language}-$region"
    }
}

/**
 * The on-phone model finds the language by itself, but from one or two words it may take Romanian for a
 * Slavic language and write "Да, сигур". The sounds are right, so when none of the person's languages is
 * written in those letters they are put into Latin ones.
 */
internal fun inKnownLetters(text: String, languages: () -> List<String>): String {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return text
    val foreign = mapOf(Character.UnicodeScript.CYRILLIC to "Cyrl", Character.UnicodeScript.GREEK to "Grek")
        .filterKeys { script -> text.any { Character.UnicodeScript.of(it.code) == script } }
    if (foreign.isEmpty()) return text
    val known = languages().map { ULocale.addLikelySubtags(ULocale.forLanguageTag(it)).script }
    return foreign.values.filter { it !in known }.fold(text) { said, script ->
        runCatching { Transliterator.getInstance(if (script == "Cyrl") "Cyrillic-Latin" else "Greek-Latin").transliterate(said) }.getOrDefault(said)
    }
}
