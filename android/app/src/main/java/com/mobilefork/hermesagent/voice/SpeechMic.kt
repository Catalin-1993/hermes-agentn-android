package com.mobilefork.hermesagent.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** A tenth of a second of sound, 16 kHz, mono, 16 bit, as the phone's recognizers take it. */
internal const val SOUND_MS = 100L
internal const val SOUND_BYTES = SPEECH_SAMPLE_RATE / 10 * 2

/** Where dictated sound comes from. */
internal interface SpeechSound {
    /** Reports on the main thread: [onSound] every [SOUND_MS], [onLost] when the microphone went away. */
    fun start(onSound: (ByteArray) -> Unit, onLost: () -> Unit)
    fun stop()
}

/** The microphone, held open from the first word to the last, whatever the recognizer behind it does. */
internal class SpeechMic : SpeechSound {
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var stopped = false

    @SuppressLint("MissingPermission")
    override fun start(onSound: (ByteArray) -> Unit, onLost: () -> Unit) {
        val waiting = Semaphore(MOST_WAITING)
        Thread({
            val record = runCatching {
                val minimum = AudioRecord.getMinBufferSize(SPEECH_SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION, SPEECH_SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                    max(minimum, SOUND_BYTES * 20),
                )
            }.getOrNull()
            try {
                check(record?.state == AudioRecord.STATE_INITIALIZED)
                record!!.startRecording()
                while (!stopped) {
                    val sound = ByteArray(SOUND_BYTES)
                    var filled = 0
                    while (filled < sound.size && !stopped) {
                        val read = record.read(sound, filled, sound.size - filled)
                        check(read > 0)
                        filled += read
                    }
                    if (stopped) break
                    // The main thread may be busy for a moment; the recording waits for it instead of piling up.
                    if (!waiting.tryAcquire(2, TimeUnit.SECONDS)) continue
                    main.post {
                        waiting.release()
                        if (!stopped) onSound(sound)
                    }
                }
            } catch (_: Throwable) {
                main.post { if (!stopped) onLost() }
            } finally {
                runCatching { record?.stop() }
                record?.release()
            }
        }, "hermes-speech-mic").start()
    }

    override fun stop() {
        stopped = true
    }

    private companion object {
        const val MOST_WAITING = 20
    }
}

/** Tells speech from the room by its loudness: the room is the quietest that was heard lately. */
internal class Loudness {
    // Someone may speak from the first moment on; until the room was heard it is taken for a noisy one.
    private var room = -40.0
    private var decibels = -100.0

    /** For the moving line in the message box, 0..1. */
    val level: Float get() = ((decibels + 55.0) / 45.0).coerceIn(0.0, 1.0).toFloat()

    fun isSpeech(sound: ByteArray): Boolean {
        var sum = 0.0
        for (at in 0 until sound.size - 1 step 2) {
            val sample = ((sound[at + 1].toInt() shl 8) or (sound[at].toInt() and 0xFF)) / 32768.0
            sum += sample * sample
        }
        decibels = 20 * log10(max(sqrt(sum / (sound.size / 2)), 1e-5))
        room = if (decibels < room) decibels else min(decibels, room + 0.2)
        return decibels > max(-52.0, room + 11.0)
    }
}

/** Sound kept as -1..1, the way the on-phone model takes it, for a recognizer that takes 16 bit. */
internal fun FloatArray.toSound(): List<ByteArray> = toList().chunked(SOUND_BYTES / 2) { part ->
    ByteArray(part.size * 2).also { bytes ->
        part.forEachIndexed { at, value ->
            val sample = (value.coerceIn(-1f, 1f) * 32767).toInt()
            bytes[at * 2] = sample.toByte()
            bytes[at * 2 + 1] = (sample shr 8).toByte()
        }
    }
}
