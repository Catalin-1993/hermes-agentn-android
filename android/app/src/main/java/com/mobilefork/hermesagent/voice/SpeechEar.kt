package com.mobilefork.hermesagent.voice

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.annotation.RequiresApi
import java.util.concurrent.LinkedBlockingQueue

/** One recognizer that listens in one language to the sound it is given. Everything is on the main thread. */
internal interface SpeechEar {
    fun feed(sound: ByteArray)

    /** Nothing more is coming: what was said is read to its end. */
    fun endOfSound()
    fun close()
}

/** What an ear hears. */
internal interface EarReport {
    /** The words since the last pause; [final] when the pause has come and they will not be read again. */
    fun words(text: String, final: Boolean)

    /** It has read everything it was given, or it gave up: it hears nothing more. */
    fun ended()
    fun failed(problem: EarProblem)
}

internal enum class EarProblem {
    /** This phone cannot listen in that language. */
    Language,
    /** The phone's recognizer takes no sound from an app, only from the microphone. */
    Deaf,
    /** Another recognizer is still listening. */
    Busy,
    Permission,
    /** The network, the service, or anything else that may pass. */
    Fault,
}

internal fun interface SpeechEars {
    fun open(language: String, report: EarReport): SpeechEar?
}

/**
 * The phone's own recognizers, given the app's recording instead of the microphone. A recognizer that cannot
 * do that, or not in the language asked for, is passed over for the next one on the phone.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class PhoneEars(context: Context) : SpeechEars {
    private val context = context.applicationContext
    private val services = services(this.context)
    /** The services that cannot listen in a language just now; without internet that may be most of them. */
    private val lacking = mutableMapOf<String, MutableSet<Service>>()

    private fun serviceFor(language: String): Service? = services.firstOrNull { it !in deaf && it !in lacking[language].orEmpty() }

    override fun open(language: String, report: EarReport): SpeechEar? = PhoneEar(language, report).takeIf { it.start() }

    /** The way the recording reaches one recognizer: a pipe that is filled from its own thread. */
    private class Line(private val end: ParcelFileDescriptor) {
        private val sound = LinkedBlockingQueue<ByteArray>()
        @Volatile private var waitingSince = 0L
        @Volatile private var written = 0

        /** More went through than fits in the pipe, so somebody reads it. */
        val isRead: Boolean get() = written > PIPE_HOLDS
        val isStuck: Boolean get() = waitingSince.let { it != 0L && System.nanoTime() - it > DEAF_AFTER_NANOS }

        private val writer = Thread({
            runCatching {
                ParcelFileDescriptor.AutoCloseOutputStream(end).use { out ->
                    while (true) {
                        val next = sound.take()
                        if (next.isEmpty()) break
                        waitingSince = System.nanoTime()
                        out.write(next)
                        waitingSince = 0L
                        written += 1
                        // Sound kept from before is caught up with quickly, but not faster than the service can read it.
                        if (sound.isNotEmpty()) Thread.sleep(SOUND_MS / CATCH_UP)
                    }
                }
            }
            waitingSince = 0L
        }, "hermes-speech-ear").also { it.start() }

        fun send(next: ByteArray) {
            sound += next
        }

        fun end() = send(ByteArray(0))

        fun drop() {
            sound.clear()
            end()
            writer.interrupt()
        }
    }

    private inner class PhoneEar(private val language: String, private val report: EarReport) : SpeechEar, RecognitionListener {
        private val main = Handler(Looper.getMainLooper())
        /** Everything it was given until it shows that it hears, for the next service if it does not. */
        private val given = mutableListOf<ByteArray>()
        private var ending = false
        private var closed = false
        private var recognizer: SpeechRecognizer? = null
        private var reading: ParcelFileDescriptor? = null
        private var line: Line? = null
        private var service: Service? = null

        private val deafCheck = object : Runnable {
            override fun run() {
                val line = line
                when {
                    closed || line == null || line.isRead -> given.clear()
                    line.isStuck -> passOver(EarProblem.Deaf)
                    else -> main.postDelayed(this, 500L)
                }
            }
        }

        fun start(): Boolean {
            val service = serviceFor(language).also { service = it } ?: return false
            val made = runCatching {
                if (service.component == null) SpeechRecognizer.createSpeechRecognizer(context) else SpeechRecognizer.createSpeechRecognizer(context, service.component)
            }.getOrNull() ?: return false
            val pipe = runCatching { ParcelFileDescriptor.createPipe() }.getOrElse {
                made.destroy()
                return false
            }
            recognizer = made
            reading = pipe[0]
            made.setRecognitionListener(this)
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
                .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
                .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, pipe[0])
                .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, SPEECH_SAMPLE_RATE)
                .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
                // It goes on through every pause, until the sound itself ends.
                .putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_AUDIO_SOURCE)
            if (runCatching { made.startListening(intent) }.isFailure) {
                pipe[1].close()
                release()
                return false
            }
            line = Line(pipe[1])
            main.postDelayed(deafCheck, 500L)
            return true
        }

        override fun feed(sound: ByteArray) {
            if (closed || ending) return
            if (line?.isRead == false) given += sound
            line?.send(sound)
        }

        override fun endOfSound() {
            if (closed || ending) return
            ending = true
            line?.end()
        }

        override fun close() {
            if (closed) return
            closed = true
            release()
        }

        private fun release() {
            main.removeCallbacksAndMessages(null)
            line?.drop()
            line = null
            // With this end closed as well, a write nobody reads comes back instead of waiting for ever.
            runCatching { reading?.close() }
            reading = null
            recognizer?.let { runCatching { it.cancel() }; runCatching { it.destroy() } }
            recognizer = null
        }

        /** This service cannot do it: the next one gets everything said so far. */
        private fun passOver(problem: EarProblem) {
            service?.let { if (problem == EarProblem.Deaf) deaf += it else lacking.getOrPut(language) { mutableSetOf() } += it }
            release()
            if (!start()) {
                closed = true
                report.failed(if (services.all { it in deaf }) EarProblem.Deaf else EarProblem.Language)
                return
            }
            given.forEach { line?.send(it) }
            if (ending) line?.end()
        }

        private fun words(results: Bundle?, final: Boolean) {
            if (closed) return
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty().trim()
            if (text.isNotEmpty() || final) report.words(text, final)
        }

        private fun end() {
            if (closed) return
            close()
            report.ended()
        }

        override fun onReadyForSpeech(params: Bundle?) {
            // The service holds its own copy now.
            runCatching { reading?.close() }
            reading = null
        }

        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
        override fun onPartialResults(partialResults: Bundle?) = words(partialResults, final = false)
        override fun onSegmentResults(segmentResults: Bundle) = words(segmentResults, final = true)
        override fun onEndOfSegmentedSession() = end()

        override fun onResults(results: Bundle?) {
            words(results, final = true)
            end()
        }

        override fun onError(error: Int) {
            if (closed) return
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> end()
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> passOver(EarProblem.Language)
                else -> {
                    close()
                    report.failed(
                        when (error) {
                            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> EarProblem.Busy
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> EarProblem.Permission
                            else -> EarProblem.Fault
                        },
                    )
                }
            }
        }
    }

    private data class Service(val component: ComponentName?)

    companion object {
        /** How many times faster than speech a kept recording is given. */
        const val CATCH_UP = 4
        private const val DEAF_AFTER_NANOS = 2_000_000_000L
        /** A pipe holds 64 KB, two seconds of sound. */
        private const val PIPE_HOLDS = 24
        /** The services that turned out to take no sound from an app; known until the app closes. */
        private val deaf = mutableSetOf<Service>()
        /** Google's recognizers, which take sound from an app and know most languages. */
        private val KNOWN = listOf("com.google.android.tts", "com.google.android.googlequicksearchbox")

        /** The phone's chosen recognizer, then Google's where they are installed beside it. */
        private fun services(context: Context): List<Service> {
            val chosen = runCatching { Settings.Secure.getString(context.contentResolver, "voice_recognition_service") }.getOrNull()
                ?.let(ComponentName::unflattenFromString)
            val others = runCatching { context.packageManager.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0) }.getOrDefault(emptyList())
                .map { ComponentName(it.serviceInfo.packageName, it.serviceInfo.name) }
                .filter { it.packageName in KNOWN && it != chosen }
                .sortedBy { KNOWN.indexOf(it.packageName) }
            return listOf(Service(null)) + others.map(::Service)
        }
    }
}
