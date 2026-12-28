package com.mobilefork.hermesagent.voice

import android.os.Handler
import android.os.Looper
import org.robolectric.Shadows.shadowOf
import java.time.Duration
import java.util.IdentityHashMap
import kotlin.math.sin

/** A microphone that hears only what the test says into it. */
internal class SpokenSound : SpeechSound {
    var starts = 0
    private var onSound: ((ByteArray) -> Unit)? = null
    var onLost: () -> Unit = {}

    override fun start(onSound: (ByteArray) -> Unit, onLost: () -> Unit) {
        starts += 1
        this.onSound = onSound
        this.onLost = onLost
    }

    override fun stop() {
        onSound = null
    }

    /** [ms] of someone speaking [language], or of a quiet room. */
    fun hear(ms: Int, language: String? = null) = repeat(ms / SOUND_MS.toInt()) {
        val sound = ByteArray(SOUND_BYTES)
        val loud = if (language == null) 20 else 9_000
        for (at in 0 until SOUND_BYTES / 2) {
            val sample = (sin(at / 5.0) * loud).toInt()
            sound[at * 2] = sample.toByte()
            sound[at * 2 + 1] = (sample shr 8).toByte()
        }
        if (language != null) spoken[sound] = language
        onSound?.invoke(sound)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(SOUND_MS))
    }

    companion object {
        /** What is being spoken in a piece of sound. */
        val spoken = IdentityHashMap<ByteArray, String>()
    }
}

/**
 * Recognizers as phones have them: each knows one language, writes its words down fully and finds only a few
 * alike in any other, and calls it a pause after a second of quiet.
 */
internal class Recognizers(
    private val known: Set<String> = setOf("en-US", "ro-RO", "de-DE", "fr-FR"),
    /** Many end for good at a pause, whatever they were asked for. */
    private val endAtPause: Boolean = false,
    private val together: Int = 2,
) : SpeechEars {
    val opened = mutableListOf<String>()
    val listening = mutableListOf<Ear>()
    private val main = Handler(Looper.getMainLooper())

    override fun open(language: String, report: EarReport): SpeechEar {
        opened += language
        val ear = Ear(language, report)
        when {
            language !in known -> ear.fail(EarProblem.Language)
            listening.size >= together -> ear.fail(EarProblem.Busy)
            else -> listening += ear
        }
        return ear
    }

    inner class Ear(val language: String, private val report: EarReport) : SpeechEar {
        private var said = StringBuilder()
        private var tenths = 0
        private var quiet = 0
        private var closed = false

        private fun tell(act: EarReport.() -> Unit) = main.post { if (!closed) report.act() }

        fun fail(problem: EarProblem) {
            tell { failed(problem) }
            main.post { listening -= this }
        }

        override fun feed(sound: ByteArray) {
            val spoken = SpokenSound.spoken[sound]
            if (spoken == null) {
                quiet += 1
                if (quiet == 10 && tenths > 0) pause()
                return
            }
            quiet = 0
            tenths += 1
            // Sixteen letters a second in its own language, three in another one.
            if (spoken == language) said.append(if (tenths % 5 == 0) " " else language.take(2))
            else if (tenths % 7 == 0) said.append('x').append(language.first())
            val text = said.toString().trim()
            if (text.isNotEmpty()) tell { words(text, false) }
        }

        private fun pause() {
            val text = said.toString().trim()
            said = StringBuilder()
            tenths = 0
            tell { words(text, true) }
            if (endAtPause) over()
        }

        private fun over() {
            tell { ended() }
            main.post { listening -= this }
        }

        override fun endOfSound() {
            if (tenths > 0) pause()
            if (!endAtPause) over()
        }

        override fun close() {
            closed = true
            listening -= this
        }
    }
}

/** For screens: nobody speaks into the microphone, and one recognizer listens, so a test can say what it heard. */
internal fun listenThroughOneRecognizer(context: android.content.Context) {
    SystemDictationSession.microphone = ::QuietRoom
    com.mobilefork.hermesagent.ui.chat.VoiceSettings(context).spokenLanguage = "en"
}

/** A microphone in a room where nobody speaks, in step with the main thread's clock. */
internal class QuietRoom : SpeechSound {
    private val main = Handler(Looper.getMainLooper())

    override fun start(onSound: (ByteArray) -> Unit, onLost: () -> Unit) {
        main.postDelayed(object : Runnable {
            override fun run() {
                main.postDelayed(this, SOUND_MS)
                onSound(ByteArray(SOUND_BYTES))
            }
        }, SOUND_MS)
    }

    override fun stop() = main.removeCallbacksAndMessages(null)
}
