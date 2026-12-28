package com.mobilefork.hermesagent.voice

import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import android.speech.SpeechRecognizer
import com.mobilefork.hermesagent.BuildConfig
import com.mobilefork.hermesagent.ui.chat.VoiceSettings

/**
 * Dictation with the phone's own recognizer, inside the app instead of the system pop-up and in the language
 * that is spoken (see [SpokenLanguages]). Where the phone allows it the app holds the microphone and the
 * listening never breaks off ([PhoneDictation]); elsewhere the recognizer is started again after every pause.
 *
 * It ends when the person ends it, after a minute without a word, or with [untilPause] when they pause.
 * [before] is sound heard just before it started. The caller has already checked the microphone permission.
 */
class SystemDictationSession(
    context: Context,
    private val listener: LocalVoiceListener,
    private val untilPause: Boolean = false,
    private val before: FloatArray? = null,
) : DictationSession {
    private val context = context.applicationContext
    private val settings = VoiceSettings(context)
    private var running: DictationSession? = null

    /** The language that was understood is where the next listening begins. */
    private val remembering = object : LocalVoiceListener by listener {
        override fun onLanguage(tag: String) {
            settings.lastSpokenLanguage = tag
            listener.onLanguage(tag)
        }
    }

    override fun start() {
        if (running != null) return
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            listener.onFailed("Speech recognition is not available on this phone.")
            return
        }
        val languages = SpokenLanguages.of(context)
        val session = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && settings.deafRecognizer != thisPhone) {
            PhoneDictation(remembering, languages, PhoneEars(context), microphone(), untilPause, before, online = { isOnline() }) {
                settings.deafRecognizer = thisPhone
                running = RestartingDictation(context, remembering, languages, untilPause).also { it.start() }
            }
        } else {
            RestartingDictation(context, remembering, languages, untilPause)
        }
        running = session
        session.start()
    }

    private fun isOnline(): Boolean = runCatching { context.getSystemService(ConnectivityManager::class.java).activeNetwork != null }.getOrDefault(true)

    override fun finish() {
        running?.finish()
    }

    override fun cancel() {
        running?.cancel()
    }

    internal companion object {
        /** Tests speak through this instead of the microphone. */
        var microphone: () -> SpeechSound = ::SpeechMic

        /** What was learnt about the recognizer holds until the phone or the app is updated. */
        private val thisPhone = "${Build.FINGERPRINT}/${BuildConfig.VERSION_CODE}"
    }
}
