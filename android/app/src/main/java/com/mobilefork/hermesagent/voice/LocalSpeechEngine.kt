package com.mobilefork.hermesagent.voice

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import java.io.File
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

internal const val SPEECH_SAMPLE_RATE = 16_000

/**
 * The loaded Parakeet recognizer. It holds about 700 MB of memory while loaded, so it is loaded when
 * the person starts to speak and released after a quiet minute.
 */
object LocalSpeechEngine {
    private const val IDLE_RELEASE_MS = 60_000L

    private val lock = Any()
    /** One decode at a time: the live partials and the final pass share the same recognizer. */
    private val decodeLock = Any()
    private var recognizer: OfflineRecognizer? = null
    private val main = Handler(Looper.getMainLooper())
    private val releaseLater = Runnable { unload() }

    /** True when the model is on the phone. Loading it can still fail; [transcribe] then throws. */
    fun isAvailable(context: Context): Boolean = LocalSpeechModelStore.isReady(context)

    private fun recognizerFor(context: Context): OfflineRecognizer = synchronized(lock) {
        recognizer?.let { return it }
        val dir = LocalSpeechModelStore.directory(context)
        val path = { name: String -> File(dir, name).absolutePath }
        val threads = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 4)
        val model = OfflineModelConfig(
            transducer = OfflineTransducerModelConfig(
                encoder = path("encoder.int8.onnx"),
                decoder = path("decoder.int8.onnx"),
                joiner = path("joiner.int8.onnx"),
            ),
            tokens = path("tokens.txt"),
            numThreads = threads,
            debug = false,
            provider = "cpu",
            modelType = "nemo_transducer",
        )
        OfflineRecognizer(
            config = OfflineRecognizerConfig(
                featConfig = FeatureConfig(sampleRate = SPEECH_SAMPLE_RATE, featureDim = 80),
                modelConfig = model,
                decodingMethod = "greedy_search",
            ),
        ).also { recognizer = it }
    }

    /** Recognizes one stretch of speech (16 kHz, mono, -1..1). Blocking: call it off the main thread. */
    fun transcribe(context: Context, samples: FloatArray): String {
        if (samples.isEmpty()) return ""
        main.removeCallbacks(releaseLater)
        try {
            val engine = recognizerFor(context.applicationContext)
            return synchronized(decodeLock) {
                val stream = engine.createStream()
                try {
                    stream.acceptWaveform(samples, SPEECH_SAMPLE_RATE)
                    engine.decode(stream)
                    inKnownLetters(engine.getResult(stream).text.trim()) { SpokenLanguages.of(context) }
                } finally {
                    stream.release()
                }
            }
        } finally {
            main.postDelayed(releaseLater, IDLE_RELEASE_MS)
        }
    }

    /** Warms the model up, so the first words after a tap are not delayed by loading it. */
    fun preload(context: Context) {
        runCatching { recognizerFor(context.applicationContext) }
        main.removeCallbacks(releaseLater)
        main.postDelayed(releaseLater, IDLE_RELEASE_MS)
    }

    fun unload() {
        main.removeCallbacks(releaseLater)
        synchronized(lock) {
            recognizer?.release()
            recognizer = null
        }
    }
}

/** What a voice session reports, always on the main thread. */
interface LocalVoiceListener {
    /** How loud the voice is right now, 0..1, about ten times a second. */
    fun onLevel(level: Float) = Unit

    /** What has been said so far, refreshed while the person is still speaking. */
    fun onPartial(text: String) = Unit

    /**
     * The words of one stretch of speech (what is said between two pauses), numbered from 0. It is read
     * again as it goes on; the [final] reading is the last one, and is blank when there was nothing in it.
     */
    fun onStretch(index: Int, text: String, final: Boolean) = Unit

    /** The language that is being spoken, once it is clear. */
    fun onLanguage(tag: String) = Unit

    fun onListening()
    fun onTranscribing()
    fun onResult(text: String)
    fun onFailed(message: String)
}

/** A running dictation, whichever recognizer hears it: the chat's recording bar drives it through this. */
interface DictationSession {
    fun start()

    /** Stops listening and still delivers everything said so far through the listener's onResult. */
    fun finish()

    /** Stops listening and throws away what was said; nothing more is reported. */
    fun cancel()
}

/**
 * One spoken message. It listens, notices when the person has finished (a pause after speech), then
 * recognizes everything said in one go. [finish] ends the listening at once and still recognizes what
 * was said; [cancel] throws it away. The caller has already checked the microphone permission.
 *
 * With [continuous] (dictation in the chat) a pause does not end it: each stretch of speech is
 * recognized in the background while the person keeps talking, and the listening only ends when the
 * person stops it, or after [CONTINUOUS_SILENCE_FRAMES] of silence (one minute).
 */
class LocalVoiceSession(
    context: Context,
    private val listener: LocalVoiceListener,
    /** Sound heard just before the session started (the first words of someone who interrupted). */
    private val preRoll: FloatArray? = null,
    private val continuous: Boolean = false,
) : DictationSession {
    private val context = context.applicationContext
    private val main = Handler(Looper.getMainLooper())

    @Volatile private var finishRequested = false
    @Volatile private var cancelled = false
    @Volatile private var closed = false
    private var thread: Thread? = null
    private val partialBusy = java.util.concurrent.atomic.AtomicBoolean(false)
    private val partialWorker = java.util.concurrent.Executors.newSingleThreadExecutor { Thread(it, "hermes-local-partials") }
    /** Finished stretches of a continuous dictation, recognized one after another, in order. */
    private val segmentWorker = java.util.concurrent.Executors.newSingleThreadExecutor { Thread(it, "hermes-local-segments") }
    private val segments = mutableListOf<java.util.concurrent.Future<String>>()
    /** The words of every finished stretch so far, shown in front of the live reading. */
    @Volatile private var committedText = ""
    /** The stretch being spoken now. Only the listening loop changes it. */
    private var stretch = 0

    val isRunning: Boolean get() = thread?.isAlive == true

    @SuppressLint("MissingPermission")
    override fun start() {
        if (isRunning) return
        finishRequested = false
        cancelled = false
        closed = false
        thread = Thread(
            {
                try {
                    // A fault in the microphone or the model ends this listening, never the app.
                    runCatching { run() }.onFailure { error ->
                        closed = true
                        if (!cancelled) post { listener.onFailed(error.message ?: "The speech model could not run.") }
                    }
                } finally {
                    partialWorker.shutdown()
                    segmentWorker.shutdown()
                }
            },
            "hermes-local-voice",
        ).also { it.start() }
    }

    override fun finish() {
        finishRequested = true
    }

    /** A live reading of the speech so far, off the loop so listening never waits for it. */
    private fun requestPartial(heard: SampleBuffer) {
        if (heard.size < MIN_SPEECH_SAMPLES * 2 || !partialBusy.compareAndSet(false, true)) return
        // Only the last 30 s are re-read each time, so a long message does not slow the live text down.
        val window = heard.tail(PARTIAL_WINDOW_SECONDS * SPEECH_SAMPLE_RATE)
        val clipped = heard.size > window.size
        val index = stretch
        runCatching {
            partialWorker.execute {
                try {
                    val text = runCatching { LocalSpeechEngine.transcribe(context, window) }.getOrDefault("")
                    if (text.isNotBlank() && !closed) {
                        val live = if (clipped) "… $text" else text
                        val shown = joinWords(committedText, live)
                        post {
                            if (!closed) {
                                listener.onPartial(shown)
                                listener.onStretch(index, live, false)
                            }
                        }
                    }
                } finally {
                    partialBusy.set(false)
                }
            }
        }.onFailure { partialBusy.set(false) }
    }

    override fun cancel() {
        cancelled = true
        finishRequested = true
    }

    /**
     * Hands a finished stretch of speech to the background recognizer and empties [heard] for the next
     * one, so a long dictation never has to be recognized in one heavy pass at the end.
     */
    private fun commitSegment(heard: SampleBuffer) {
        if (heard.size < MIN_SPEECH_SAMPLES) {
            heard.clear()
            return
        }
        val samples = heard.toArray()
        heard.clear()
        val index = stretch++
        val future = segmentWorker.submit<String> {
            val text = runCatching { LocalSpeechEngine.transcribe(context, samples) }.getOrDefault("").trim()
            if (text.isNotBlank()) {
                committedText = joinWords(committedText, text)
                val shown = committedText
                if (!closed) post { if (!closed) listener.onPartial(shown) }
            }
            // Also after the person has stopped: the stretches still being read belong to the message.
            post { if (!cancelled) listener.onStretch(index, text, true) }
            text
        }
        synchronized(segments) { segments += future }
    }

    /** Everything the finished stretches said, in order, waiting for any still being recognized. */
    private fun committedWords(): String {
        val pending = synchronized(segments) { segments.toList() }
        return pending.map { runCatching { it.get() }.getOrDefault("") }
            .filter { it.isNotBlank() }
            .joinToString(" ")
    }

    @SuppressLint("MissingPermission")
    private fun run() {
        val minimum = AudioRecord.getMinBufferSize(SPEECH_SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        val record = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SPEECH_SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_FLOAT,
                max(minimum, FRAME_SAMPLES * 8 * 4),
            )
        }.getOrNull()
        if (record == null || record.state != AudioRecord.STATE_INITIALIZED) {
            record?.release()
            post { listener.onFailed("The microphone could not start. Close other apps that use it and try again.") }
            return
        }
        val heard = SampleBuffer()
        // The speech detector the person downloaded, when there is one; otherwise the volume check below.
        val detector = runCatching {
            com.mobilefork.hermesagent.ui.chat.VoiceSettings(context).speechDetector
                .takeIf { it.isNotBlank() }
                ?.let { LocalVad.open(context, it) }
        }.getOrNull()
        try {
            // Loading the model while the person starts to speak hides most of its start-up time.
            Thread { LocalSpeechEngine.preload(context) }.start()
            record.startRecording()
            post { listener.onListening() }
            val frame = FloatArray(FRAME_SAMPLES)
            var noiseDb = Double.POSITIVE_INFINITY
            var spoke = false
            var loudFrames = 0
            if (preRoll != null && preRoll.isNotEmpty()) {
                heard.append(preRoll)
                spoke = true
                loudFrames = SPEECH_START_FRAMES
            }
            var quietAfterSpeech = 0
            var waitingFrames = 0
            var partialClock = 0
            // Frames since anything was last said: a minute of it ends a continuous dictation.
            var silentFrames = 0
            while (!finishRequested) {
                var filled = 0
                while (filled < FRAME_SAMPLES && !finishRequested) {
                    val read = record.read(frame, filled, FRAME_SAMPLES - filled, AudioRecord.READ_BLOCKING)
                    if (read <= 0) throw IllegalStateException("The microphone stopped.")
                    filled += read
                }
                if (filled < FRAME_SAMPLES) break
                heard.append(frame)
                val db = decibels(frame)
                val level = ((db + 55.0) / 45.0).coerceIn(0.0, 1.0).toFloat()
                post { listener.onLevel(level) }
                // The room noise is the quietest level seen, creeping up slowly so a noisy room adapts.
                noiseDb = if (db < noiseDb) db else min(db, noiseDb + 0.2)
                val loud = db > max(NOISE_FLOOR_DB, noiseDb + SPEECH_ABOVE_NOISE_DB)
                val speaking = detector?.isSpeech(frame) ?: loud
                if (speaking) {
                    loudFrames += 1
                    if (loudFrames >= SPEECH_START_FRAMES) spoke = true
                    quietAfterSpeech = 0
                    silentFrames = 0
                } else {
                    loudFrames = 0
                    silentFrames += 1
                    if (spoke) quietAfterSpeech += 1 else waitingFrames += 1
                }
                if (spoke) {
                    partialClock += 1
                    if (partialClock % PARTIAL_EVERY_FRAMES == 0) requestPartial(heard)
                }
                if (continuous) {
                    // A pause closes the stretch, not the dictation: it is recognized while listening goes on.
                    val pauseEnded = spoke && quietAfterSpeech >= if (heard.size >= LONG_STRETCH_SAMPLES) SHORT_PAUSE_FRAMES else PAUSE_FRAMES
                    // Never longer than what a live reading covers, so the first words stay in it.
                    val stretchFull = heard.size >= PARTIAL_WINDOW_SECONDS * SPEECH_SAMPLE_RATE
                    if (pauseEnded || stretchFull) {
                        commitSegment(heard)
                        spoke = false
                        loudFrames = 0
                        quietAfterSpeech = 0
                        partialClock = 0
                    } else if (!spoke && heard.size > SILENCE_KEEP_SAMPLES) {
                        // Silence before anything is said is not kept: only a short lead-in stays.
                        heard.keepTail(SILENCE_KEEP_SAMPLES)
                    }
                    if (silentFrames >= CONTINUOUS_SILENCE_FRAMES) break
                    continue
                }
                if (spoke && quietAfterSpeech >= PAUSE_FRAMES) break
                if (!spoke && waitingFrames >= WAIT_FOR_SPEECH_FRAMES) break
                if (heard.size >= MAX_SECONDS * SPEECH_SAMPLE_RATE) break
            }
        } catch (error: Throwable) {
            closed = true
            detector?.close()
            record.release()
            if (!cancelled) post { listener.onFailed(error.message ?: "The microphone stopped.") }
            return
        }
        closed = true
        detector?.close()
        runCatching { record.stop() }
        record.release()
        if (cancelled) return
        if (continuous) {
            post { listener.onLevel(0f); listener.onTranscribing() }
            val earlier = committedWords()
            val last = if (heard.size >= MIN_SPEECH_SAMPLES) {
                runCatching { LocalSpeechEngine.transcribe(context, heard.toArray()) }.getOrDefault("").trim()
            } else {
                ""
            }
            val text = joinWords(earlier, last)
            if (!cancelled) post {
                listener.onStretch(stretch, last, true)
                listener.onResult(text)
            }
            return
        }
        if (heard.size < MIN_SPEECH_SAMPLES) {
            post { listener.onResult("") }
            return
        }
        post { listener.onLevel(0f); listener.onTranscribing() }
        val text = try {
            LocalSpeechEngine.transcribe(context, heard.toArray())
        } catch (error: Throwable) {
            post { listener.onFailed(error.message ?: "The speech model could not run.") }
            return
        }
        if (!cancelled) post { listener.onResult(text) }
    }

    private fun post(block: () -> Unit) {
        main.post { block() }
    }

    private fun decibels(frame: FloatArray): Double {
        var sum = 0.0
        for (sample in frame) sum += sample.toDouble() * sample
        return 20 * log10(max(sqrt(sum / frame.size), 1e-5))
    }

    /** The samples heard so far, in one array that grows as needed. */
    private class SampleBuffer {
        private var samples = FloatArray(SPEECH_SAMPLE_RATE * 4)
        var size = 0
            private set

        fun append(frame: FloatArray) {
            if (size + frame.size > samples.size) samples = samples.copyOf(max(samples.size * 2, size + frame.size))
            frame.copyInto(samples, size)
            size += frame.size
        }

        fun toArray(): FloatArray = samples.copyOf(size)

        fun tail(count: Int): FloatArray = samples.copyOfRange(max(0, size - count), size)

        fun clear() {
            size = 0
        }

        /** Keeps only the last [count] samples. */
        fun keepTail(count: Int) {
            if (size <= count) return
            samples.copyInto(samples, 0, size - count, size)
            size = count
        }
    }

    private companion object {
        /** 100 ms per frame. */
        const val FRAME_SAMPLES = SPEECH_SAMPLE_RATE / 10
        const val NOISE_FLOOR_DB = -52.0
        const val SPEECH_ABOVE_NOISE_DB = 11.0
        /** Speech has started after this many loud frames in a row. */
        const val SPEECH_START_FRAMES = 2
        /** A pause of 1.4 s after speech ends the message. */
        const val PAUSE_FRAMES = 14
        /** Nothing said for 9 s ends the listening. */
        const val WAIT_FOR_SPEECH_FRAMES = 90
        const val MAX_SECONDS = 60
        /** A new live reading of the speech about every 0.7 s. */
        const val PARTIAL_EVERY_FRAMES = 7
        const val PARTIAL_WINDOW_SECONDS = 30
        /** Someone who speaks for 20 s without a pause is cut at the next short one (0.4 s), not inside a word. */
        const val LONG_STRETCH_SAMPLES = 20 * SPEECH_SAMPLE_RATE
        const val SHORT_PAUSE_FRAMES = 4
        /** Less than a third of a second of sound is not speech. */
        const val MIN_SPEECH_SAMPLES = SPEECH_SAMPLE_RATE / 3
        /** A continuous dictation ends by itself after one minute in which nothing is said. */
        const val CONTINUOUS_SILENCE_FRAMES = 600
        /** Half a second of sound before speech is kept, so the first syllable is never cut. */
        const val SILENCE_KEEP_SAMPLES = SPEECH_SAMPLE_RATE / 2
    }
}

/** Two pieces of dictated text as one, with a single space between them. */
internal fun joinWords(first: String, second: String): String =
    listOf(first.trim(), second.trim()).filter { it.isNotEmpty() }.joinToString(" ")
