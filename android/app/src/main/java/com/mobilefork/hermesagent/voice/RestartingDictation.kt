package com.mobilefork.hermesagent.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Dictation on a phone whose recognizer listens only to the microphone itself (before Android 13, or made
 * so by the phone's maker). It stops after every pause, so it is started again at once and each stretch is
 * added to what was already heard. One language at a time can be asked for: when speech was heard and no
 * word understood, the next stretch is listened to in the next one. Everything runs on the main thread.
 */
internal class RestartingDictation(
    context: Context,
    private val listener: LocalVoiceListener,
    private val languages: List<String>,
    /** A pause after speech ends it, as in a conversation. */
    private val untilPause: Boolean = false,
) : DictationSession {
    private val context = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var committed = ""
    private var live = ""
    private var stretch = 0
    private var lastSpeechAt = 0L
    private var language = 0
    /** How often the recognizer reported a voice since the stretch began. */
    private var loud = 0
    private val refused = mutableSetOf<String>()
    private var started = false
    private var finishing = false
    private var done = false

    private val silenceCheck = object : Runnable {
        override fun run() {
            if (done || finishing) return
            if (SystemClock.elapsedRealtime() - lastSpeechAt >= SILENCE_LIMIT_MS) {
                finish()
            } else {
                main.postDelayed(this, 1_000L)
            }
        }
    }

    /** When the recognizer does not answer a stop, what was heard is still delivered. */
    private val finishFallback = Runnable { deliver() }

    override fun start() {
        if (started) return
        started = true
        lastSpeechAt = SystemClock.elapsedRealtime()
        listener.onListening()
        listen()
        main.postDelayed(silenceCheck, 1_000L)
    }

    override fun finish() {
        if (done || finishing) return
        finishing = true
        main.removeCallbacks(silenceCheck)
        listener.onLevel(0f)
        listener.onTranscribing()
        val active = recognizer
        if (active == null) {
            deliver()
            return
        }
        // The recognizer answers a stop with its last result; if it does not, the fallback delivers.
        runCatching { active.stopListening() }.onFailure { deliver() }
        main.postDelayed(finishFallback, FINISH_WAIT_MS)
    }

    override fun cancel() {
        if (done) return
        done = true
        main.removeCallbacksAndMessages(null)
        release()
    }

    private fun listen() {
        if (done || finishing) return
        val active = recognizer ?: runCatching { SpeechRecognizer.createSpeechRecognizer(context) }.getOrNull()?.also {
            it.setRecognitionListener(callbacks)
            recognizer = it
        }
        if (active == null) {
            fail("Speech recognition is not available on this phone.")
            return
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, languages[language])
            .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        if (!untilPause) {
            // Asked for long pauses; recognizers that ignore it are simply started again.
            intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 6_000L)
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 6_000L)
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 60_000L)
        }
        loud = 0
        runCatching { active.startListening(intent) }.onFailure { fail("The microphone could not start.") }
    }

    private fun listenSoon(afterMs: Long = 120L) {
        main.postDelayed({ if (!done && !finishing) listen() }, afterMs)
    }

    private fun commit(text: String) {
        val clean = text.trim()
        if (clean.isEmpty() && loud >= A_VOICE) language = (language + 1) % languages.size
        if (clean.isNotEmpty()) {
            if (lettersIn(clean) >= 12) listener.onLanguage(languages[language])
            committed = joinWords(committed, clean)
            listener.onStretch(stretch++, clean, true)
        }
        live = ""
    }

    private fun deliver() {
        if (done) return
        done = true
        main.removeCallbacksAndMessages(null)
        commit(live)
        val text = committed
        release()
        listener.onResult(text)
    }

    private fun fail(message: String) {
        if (done) return
        done = true
        main.removeCallbacksAndMessages(null)
        release()
        listener.onFailed(message)
    }

    private fun release() {
        recognizer?.let { runCatching { it.cancel() }; runCatching { it.destroy() } }
        recognizer = null
    }

    private val callbacks = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = Unit

        override fun onBeginningOfSpeech() {
            lastSpeechAt = SystemClock.elapsedRealtime()
        }

        override fun onRmsChanged(rmsdB: Float) {
            if (done || finishing) return
            // The recognizer reports roughly -2..10 dB.
            listener.onLevel(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
            if (rmsdB > 4f) loud += 1
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() = Unit

        override fun onPartialResults(partialResults: Bundle?) {
            if (done) return
            val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty().trim()
            if (text.isNotEmpty() && text != live) {
                live = text
                lastSpeechAt = SystemClock.elapsedRealtime()
                listener.onPartial(joinWords(committed, live))
                listener.onStretch(stretch, live, false)
            }
        }

        override fun onResults(results: Bundle?) {
            if (done) return
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            commit(text.ifBlank { live })
            if (committed.isNotEmpty()) listener.onPartial(committed)
            if (finishing || (untilPause && committed.isNotEmpty())) deliver() else listenSoon()
        }

        override fun onError(error: Int) {
            if (done) return
            if (finishing) {
                deliver()
                return
            }
            when (error) {
                // A pause with nothing new, or a stretch that ended: keep listening.
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                    commit(live)
                    if (untilPause && committed.isNotEmpty()) deliver() else listenSoon()
                }
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                    runCatching { recognizer?.cancel() }
                    listenSoon(400L)
                }
                SpeechRecognizer.ERROR_CLIENT -> listenSoon(250L)
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> {
                    refused += languages[language]
                    if (refused.containsAll(languages)) fail(NO_LANGUAGE) else {
                        while (languages[language] in refused) language = (language + 1) % languages.size
                        listenSoon()
                    }
                }
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> fail("Allow the microphone to speak to the agent.")
                else -> {
                    // A network or audio fault: what was heard so far is kept and delivered.
                    if (committed.isNotEmpty() || live.isNotEmpty()) deliver() else fail("Speech recognition stopped. Try again.")
                }
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private companion object {
        /** One minute without speech ends the dictation by itself. */
        const val SILENCE_LIMIT_MS = 60_000L
        const val FINISH_WAIT_MS = 2_500L
        const val A_VOICE = 8
    }
}
