package com.mobilefork.hermesagent.voice

import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/**
 * Dictation with the phone's own recognizer, in the language that is spoken.
 *
 * The app holds the microphone itself, from the first word to the last, and hands the sound on. A recognizer
 * that ends after a pause, or fails, is replaced by a fresh one that goes on from the same recording: the
 * person sees and hears nothing of it, and no word falls between the two.
 *
 * A recognizer has to be told a language, and one that is told the wrong one still finds something that sounds
 * alike, only less of it. So two of them listen at once in the two likeliest languages; the better one then
 * meets the next language, which is given the same recording from its start, and the one that has understood
 * most when all were heard goes on alone. The same happens later, when much is said and little understood.
 */
internal class PhoneDictation(
    private val listener: LocalVoiceListener,
    languages: List<String>,
    private val ears: SpeechEars,
    private val mic: SpeechSound = SpeechMic(),
    /** A pause after speech ends it, as in a conversation. */
    private val untilPause: Boolean = false,
    /** Sound heard just before it started. */
    private val before: FloatArray? = null,
    private val online: () -> Boolean = { true },
    /** The recognizers of this phone listen only to the microphone: another way has to be found. */
    private val onDeaf: () -> Unit = {},
) : DictationSession {
    private val main = Handler(Looper.getMainLooper())
    private val languages = languages.toMutableList()
    private val loudness = Loudness()

    /** One recognizer and what it has understood of the open stretch. */
    private inner class Listening(val language: String) : EarReport {
        var ear: SpeechEar? = null
        val since = SystemClock.elapsedRealtime()
        var done = ""
        var live = ""
        /** It has come to the pause that ends the stretch. */
        var paused = false
        val text: String get() = joinWords(done, live)
        val letters: Int get() = lettersIn(text)

        override fun words(text: String, final: Boolean) {
            if (this !in open) return
            if (text.isNotEmpty()) {
                lastWordsAt = SystemClock.elapsedRealtime()
                faults = 0
            }
            if (final) {
                done = joinWords(done, text.ifEmpty { live })
                live = ""
                paused = true
            } else {
                live = text
                paused = false
            }
            show()
            judge()
        }

        override fun ended() = lost(this, null)
        override fun failed(problem: EarProblem) = lost(this, problem)

        fun startOver() {
            done = ""
            live = ""
            paused = false
        }
    }

    private val open = mutableListOf<Listening>()
    /** Languages that were heard as well and made room, how many letters they understood, and of how long a speech. */
    private class Heard(val letters: Int, val spokenMs: Long)
    private val tried = mutableMapOf<String, Heard>()
    /** One of those was asked again in this stretch. */
    private var wentBack = false
    /** One language has understood more than all the others. */
    private var sure = false
    /** The other languages have been asked again in this stretch. */
    private var doubted = false
    /** How many recognizers the phone lets listen at once. */
    private var together = 2
    /** The sound of the open stretch, for a recognizer that joins later. */
    private val sound = ArrayDeque<ByteArray>()
    /** Sounds since the person last began to speak after a pause, and how often they did in this stretch. */
    private var sinceBreath = 0
    private var breaths = 0
    private var spokenMs = 0L
    private var quietMs = 0L

    private var committed = ""
    private var stretch = 0
    private var shown = ""
    private var leader: Listening? = null
    private var told = ""

    private var lastWordsAt = 0L
    /** A recognizer that joined late is still catching up until then. */
    private var catchingUpUntil = 0L
    private var faults = 0
    private var busy = 0
    private var started = false
    private var finishing = false
    private var done = false
    private val giveUpWaiting = Runnable { deliver() }

    override fun start() {
        if (started) return
        started = true
        lastWordsAt = SystemClock.elapsedRealtime()
        before?.toSound()?.let { kept ->
            sound += kept
            sinceBreath = kept.size
            spokenMs = kept.size * SOUND_MS / 2
        }
        listen()
        if (done) return
        listener.onListening()
        mic.start(::hear) { if (committed.isNotEmpty() || shown.isNotEmpty()) finish() else fail("The microphone could not start. Close other apps that use it and try again.") }
    }

    override fun finish() {
        if (done || finishing) return
        finishing = true
        mic.stop()
        listener.onLevel(0f)
        listener.onTranscribing()
        // In a conversation the answer waits for this: with everything read and nothing new it need not.
        if (open.isEmpty() || (untilPause && committed.isNotEmpty() && open.all { it.letters == 0 })) return deliver()
        open.toList().forEach { it.ear?.endOfSound() }
        main.postDelayed(giveUpWaiting, FINISH_WAIT_MS)
    }

    override fun cancel() {
        if (done) return
        stop()
    }

    // ---- the sound ----

    private fun hear(next: ByteArray) {
        if (done || finishing) return
        val speaking = loudness.isSpeech(next)
        listener.onLevel(loudness.level)
        sound += next
        sinceBreath += 1
        if (speaking) {
            if (quietMs >= BREATH_MS) {
                sinceBreath = LEAD_IN
                if (spokenMs > 0) breaths += 1
            }
            spokenMs += SOUND_MS
            quietMs = 0
        } else {
            quietMs += SOUND_MS
        }
        // Silence before anything is said is not kept, only a short lead-in; and never more than half a minute.
        val most = if (spokenMs == 0L) LEAD_IN else MOST_KEPT
        while (sound.size > most) sound.removeFirst()
        open.toList().forEach { it.ear?.feed(next) }
        judge()
        when {
            done || finishing -> Unit
            untilPause && quietMs >= END_PAUSE_MS && SystemClock.elapsedRealtime() >= catchingUpUntil && (committed.isNotEmpty() || open.any { it.letters > 0 }) -> finish()
            !untilPause && SystemClock.elapsedRealtime() - lastWordsAt >= SILENCE_LIMIT_MS -> finish()
        }
    }

    // ---- which language ----

    /** Opens recognizers for the likeliest languages, as many as may listen at once. */
    private fun listen() {
        if (done || finishing) return
        for (language in languages.toList()) {
            if (open.size >= (if (sure) 1 else together) || done) return
            if (language !in tried && open.none { it.language == language }) join(language)
        }
        if (open.isEmpty() && !done) fault(EarProblem.Fault)
    }

    private fun join(language: String) {
        val listening = Listening(language)
        open += listening
        val ear = ears.open(language, listening)
        if (listening !in open) return
        if (ear == null) {
            if (open.remove(listening)) forget(language)
            return
        }
        listening.ear = ear
        sound.forEach(ear::feed)
        if (spokenMs > 0) catchingUpUntil = SystemClock.elapsedRealtime() + sound.size * SOUND_MS / PhoneEars.CATCH_UP + ANSWER_MS
        if (finishing) ear.endOfSound()
    }

    private fun leave(listening: Listening) {
        open.remove(listening)
        if (leader === listening) leader = null
        listening.ear?.close()
    }

    /** A language that has not heard this recording yet and may understand more. */
    private fun unheard(): String? = languages.firstOrNull { language -> language !in tried && open.none { it.language == language } }

    private fun judge() {
        if (done || finishing || SystemClock.elapsedRealtime() < catchingUpUntil) return
        val best = best() ?: return
        val next = unheard()
        // The pause has come for everyone, or it is long enough.
        val paused = open.all { it.paused } || (best.paused && best.letters > 0 && quietMs >= LONG_PAUSE_MS)
        val enough = best.letters >= SURE_LETTERS && isClear(best) && spokenMs >= SURE_MS
        // In a conversation the answer waits for this, so it does not wait for the whole pause.
        val breath = untilPause && quietMs >= BREATH_MS
        when {
            sure && next != null && !doubted && !understood(best) -> {
                doubted = true
                meet(next)
            }
            sure -> if (paused) endStretch(best)
            next != null -> if (enough || !understood(best) || (best.letters > 0 && (paused || breath))) meet(next)
            goBack(best) -> Unit
            enough || (paused && (isWinner(best) || (isClear(best) && best.letters >= SOME_LETTERS))) -> settle(best)
            paused -> endStretch(best)
        }
    }

    /** It has understood more than every other language that heard the same. */
    private fun isWinner(best: Listening): Boolean =
        best.letters >= SURE_LETTERS && (isClear(best) || (best.letters >= MANY_LETTERS && best.letters >= mostOfOthers(best) * CLOSE))

    private fun mostOfOthers(best: Listening): Int = maxOf(open.filter { it !== best }.maxOfOrNull { it.letters } ?: 0, tried.values.maxOfOrNull { it.letters } ?: 0)

    private fun isClear(best: Listening): Boolean = best.letters >= (open.filter { it !== best }.maxOfOrNull { it.letters } ?: 0) * CLEARLY_MORE

    /** A language that made room earlier although it had understood far more, for as long as it listened. */
    private fun missed(best: Listening): String? = tried.entries
        .filter { (_, heard) -> heard.letters >= SOME_LETTERS && heard.letters * maxOf(spokenMs, 1L) >= best.letters * maxOf(heard.spokenMs, 1L) * FAR_MORE }
        .maxByOrNull { (_, heard) -> heard.letters * 1_000L / maxOf(heard.spokenMs, 1L) }?.key

    /** Where only one may listen at a time, the right language has often made room for a wrong one: it is called back. */
    private fun goBack(best: Listening): Boolean {
        val missed = missed(best)?.takeIf { !sure && !wentBack } ?: return false
        wentBack = true
        meet(missed)
        tried.remove(missed)
        return true
    }

    /** Whether the words found fit how long was spoken; those of the last second may still be on their way. */
    private fun understood(best: Listening): Boolean = when {
        best.paused && best.letters == 0 -> spokenMs < A_WORD_MS
        spokenMs < DOUBT_MS -> true
        else -> best.letters * 1_000L >= LETTERS_A_SECOND * (spokenMs - 1_000L)
    }

    /** The one that understood most. The text does not jump to another language for the sake of a letter. */
    private fun best(): Listening? {
        val most = open.maxWithOrNull(compareBy({ it.letters }, { -languages.indexOf(it.language) })) ?: return null
        val now = leader?.takeIf { it in open } ?: return most
        return if (most.letters > now.letters * CLOSE) most else now
    }

    /** The others stop listening, and next time this is the language to begin with. */
    private fun settle(best: Listening) {
        open.filter { it !== best }.forEach(::leave)
        tried.clear()
        sure = true
        languages.remove(best.language)
        languages.add(0, best.language)
        tell(best)
        show()
        if (best.paused) endStretch(best)
    }

    private fun tell(best: Listening) {
        if (told == best.language || best.letters < SURE_LETTERS) return
        told = best.language
        listener.onLanguage(best.language)
    }

    /** The [next] language hears the same recording; the one that understood least makes room for it. */
    private fun meet(next: String) {
        if (open.size >= together) open.minWith(compareBy({ it.letters }, { -languages.indexOf(it.language) })).let {
            tried[it.language] = Heard(it.letters, spokenMs)
            leave(it)
        }
        sure = false
        join(next)
    }

    // ---- the words ----

    private fun show() {
        val best = best()?.takeIf { it.letters > 0 && (sure || missed(it) == null) } ?: return
        leader = best
        val text = best.text
        if (text == shown) return
        shown = text
        listener.onPartial(joinWords(committed, text))
        listener.onStretch(stretch, text, false)
    }

    /** What was said up to this pause is final, and the next stretch begins. */
    private fun endStretch(best: Listening) {
        commit(best.text)
        open.forEach { it.startOver() }
        // Who lost against a cough or a single word may still be right about the next sentence.
        if (sure || best.letters < SURE_LETTERS) tried.clear()
        doubted = false
        wentBack = false
        val keep = when {
            quietMs >= BREATH_MS -> LEAD_IN
            // They already speak again: that belongs to the next stretch.
            breaths > 0 && sinceBreath <= NEW_BREATH -> sinceBreath
            else -> LEAD_IN
        }
        breaths = 0
        while (sound.size > keep) sound.removeFirst()
        spokenMs = if (quietMs >= BREATH_MS) 0L else minOf(spokenMs, sound.size * SOUND_MS)
        if (!sure) listen()
    }

    private fun commit(text: String) {
        shown = ""
        leader = null
        val clean = text.trim()
        if (clean.isEmpty()) return
        committed = joinWords(committed, clean)
        listener.onStretch(stretch++, clean, true)
        listener.onPartial(committed)
    }

    // ---- a recognizer that stops ----

    private fun lost(listening: Listening, problem: EarProblem?) {
        if (done || listening !in open) return
        val refused = problem == EarProblem.Busy || (problem == EarProblem.Fault && SystemClock.elapsedRealtime() - listening.since < JUST_NOW_MS)
        if (refused && open.size > 1 && busy < MOST_BUSY) {
            // The one that made room for it is not quite gone yet.
            busy += 1
            leave(listening)
            catchingUpUntil = SystemClock.elapsedRealtime() + 1_000L
            main.postDelayed({ if (!done && open.size < together && open.none { it.language == listening.language }) join(listening.language) }, 300L)
            return
        }
        if (finishing) {
            // It has read everything; the answer is there once nobody is left who may still find more.
            listening.done = listening.text
            listening.live = ""
            listening.paused = true
            listening.ear = null
            val best = best() ?: return deliver()
            val next = unheard()
            when {
                next == null && best.ear == null && goBack(best) -> {
                    main.removeCallbacks(giveUpWaiting)
                    main.postDelayed(giveUpWaiting, FINISH_WAIT_MS)
                }
                (sure || next == null) && best.ear == null && best.letters >= SURE_LETTERS && isClear(best) -> deliver()
                open.any { it.ear != null } -> Unit
                sure || next == null || spokenMs < A_WORD_MS -> deliver()
                else -> {
                    main.removeCallbacks(giveUpWaiting)
                    main.postDelayed(giveUpWaiting, FINISH_WAIT_MS)
                    meet(next)
                }
            }
            return
        }
        when (problem) {
            null -> {
                val said = listening.text
                if (said.isNotEmpty() && (open.size == 1 || listening === best())) {
                    open.filter { it !== listening }.forEach(::leave)
                    endStretch(listening)
                }
                leave(listening)
                listenSoon()
            }
            EarProblem.Language -> {
                leave(listening)
                forget(listening.language)
            }
            EarProblem.Deaf -> {
                stop()
                onDeaf()
            }
            EarProblem.Busy -> {
                leave(listening)
                catchingUpUntil = 0L
                // The phone lets only one listen at a time: the languages take turns.
                if (open.isEmpty()) fault(problem) else together = 1
            }
            EarProblem.Permission -> fail("Allow the microphone to speak to the agent.")
            EarProblem.Fault -> {
                // What this one had not finished is read again from the recording by the next one, if it is all there.
                if (sound.size >= MOST_KEPT && listening === best()) endStretch(listening)
                leave(listening)
                if (open.isEmpty()) fault(problem)
            }
        }
    }

    private fun forget(language: String) {
        val wasFirst = languages.firstOrNull() == language
        languages.remove(language)
        when {
            // Guessing in another language would only write nonsense.
            wasFirst && !online() -> if (committed.isNotEmpty()) deliver() else fail(NO_INTERNET)
            languages.isEmpty() -> if (committed.isNotEmpty()) deliver() else fail(NO_LANGUAGE)
            open.isEmpty() -> listen()
        }
    }

    private fun fault(problem: EarProblem) {
        if (done) return
        faults += 1
        if (faults <= MOST_FAULTS) return listenSoon(if (problem == EarProblem.Busy) 500L else 300L * faults)
        // A network or service fault that stays: what was heard so far is kept and delivered.
        if (committed.isNotEmpty() || shown.isNotEmpty()) deliver() else fail("Speech recognition stopped. Check the internet connection and try again.")
    }

    private fun listenSoon(afterMs: Long = 0L) {
        main.postDelayed({ if (!done && !finishing && open.isEmpty()) listen() }, afterMs)
    }

    // ---- the end ----

    private fun deliver() {
        if (done) return
        val best = best()
        if (best != null && isWinner(best)) tell(best)
        commit(best?.text?.ifEmpty { shown } ?: shown)
        val text = committed
        stop()
        listener.onResult(text)
    }

    private fun fail(message: String) {
        if (done) return
        stop()
        listener.onFailed(message)
    }

    private fun stop() {
        done = true
        main.removeCallbacksAndMessages(null)
        mic.stop()
        open.toList().forEach { it.ear?.close() }
        open.clear()
    }

    private companion object {
        /** One minute without a word ends a dictation by itself. */
        const val SILENCE_LIMIT_MS = 60_000L
        const val FINISH_WAIT_MS = 2_500L
        /** A pause of 1.4 s ends what is said in a conversation. */
        const val END_PAUSE_MS = 1_400L
        const val LONG_PAUSE_MS = 2_500L
        const val BREATH_MS = 500L
        /** Half a second before speech is kept, so the first syllable is never cut. */
        const val LEAD_IN = 5
        const val MOST_KEPT = 300
        const val NEW_BREATH = 25
        /** A recognizer answers about this long after the sound. */
        const val ANSWER_MS = 800L
        const val SOME_LETTERS = 3
        const val SURE_LETTERS = 12
        const val MANY_LETTERS = 20
        const val SURE_MS = 1_200L
        const val CLEARLY_MORE = 2.5
        const val CLOSE = 1.2
        const val FAR_MORE = 1.8
        /** Speech has some twelve letters a second. */
        const val LETTERS_A_SECOND = 5
        const val DOUBT_MS = 3_000L
        const val A_WORD_MS = 600L
        const val MOST_FAULTS = 5
        const val MOST_BUSY = 4
        const val JUST_NOW_MS = 500L
    }
}

/** How much a text says: a sign of Chinese, Japanese or Korean stands for a whole syllable. */
internal fun lettersIn(text: String): Int = text.sumOf { sign -> if (!sign.isLetterOrDigit()) 0 else if (sign.code >= 0x2E80) 3 else 1 as Int }

internal const val NO_INTERNET = "Without internet this phone does not understand your language. Get \"Understand you offline\" in Models, under Voice."
internal const val NO_LANGUAGE = "This phone's speech service does not know that language. Choose another one in Models, under Voice."
