package com.mobilefork.hermesagent.voice

import android.os.SystemClock
import java.text.Normalizer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The shape of a speaking mouth, each part 0..1: how far open, how wide, how rounded, teeth together as in
 * "s", and the tip of the tongue up behind the teeth as in "l" and "t".
 */
data class MouthShape(val open: Float, val wide: Float, val round: Float, val teeth: Float, val tongue: Float = 0f) {
    fun toward(other: MouthShape, part: Float) = MouthShape(
        open + (other.open - open) * part,
        wide + (other.wide - wide) * part,
        round + (other.round - round) * part,
        teeth + (other.teeth - teeth) * part,
        tongue + (other.tongue - tongue) * part,
    )

    companion object {
        val Closed = MouthShape(0f, 0f, 0f, 0f)
    }
}

/** How a sentence is meant, read from its words: it colours the face that says it. Each part 0..1. */
data class VoiceMood(val joy: Float, val concern: Float, val curious: Float) {
    companion object {
        val Calm = VoiceMood(0f, 0f, 0f)
    }
}

/**
 * What the voice is doing with its mouth right now, whoever is speaking: a live conversation or a reply
 * read aloud. Faces ask it once per frame. A voice made on this phone is heard directly; the phone's own
 * voice and the online one are followed through the words they are saying.
 */
object VoiceMouth {
    /** Lips are on their way a moment before the sound is heard. */
    private const val LIP_LEAD_MS = 45L

    private class Words(val line: SpokenLine, val loudness: (() -> Float)?) {
        /** The mouth read from the recording itself, once it has been listened through. */
        @Volatile var heard: (() -> MouthShape?)? = null
    }

    @Volatile private var words: Words? = null
    @Volatile private var localMood = VoiceMood.Calm

    /** A voice started on [text]; [loudness] is how loud it is, where that can be measured. */
    fun begin(text: String, loudness: (() -> Float)? = null): SpokenLine =
        SpokenLine(text, SystemClock.elapsedRealtime()).also { words = Words(it, loudness) }

    /** From now on [line]'s mouth comes from its own sound: [mouth] says what is heard at this moment. */
    internal fun hear(line: SpokenLine, mouth: () -> MouthShape?) {
        words?.takeIf { it.line === line }?.heard = mouth
    }

    fun end(line: SpokenLine? = null) {
        if (line == null || words?.line === line) words = null
    }

    internal fun beginLocal(text: String) {
        words = null
        localMood = moodOf(text.take(240))
    }

    /** The mouth at this moment, or null when nobody is speaking. */
    fun now(): MouthShape? {
        LocalTtsEngine.outputMouth()?.let { return it }
        val current = words ?: return null
        current.heard?.invoke()?.let { return it }
        val shape = current.line.shapeAt(SystemClock.elapsedRealtime() + LIP_LEAD_MS)
        val loud = current.loudness?.invoke() ?: return shape
        // The words give the shape, the sound how strongly it is made.
        val strength = 0.35f + 0.65f * (loud * 1.5f).coerceIn(0f, 1f)
        return shape.copy(open = shape.open * strength)
    }

    /** The sentence being said, to be read along with the voice; empty where only the sound is known. */
    fun sentence(): String = words?.line?.sentenceAt(SystemClock.elapsedRealtime()).orEmpty()

    fun mood(): VoiceMood = words?.line?.moodAt(SystemClock.elapsedRealtime()) ?: localMood
}

/**
 * One stretch of speech and where the voice is in it. The text is read as sounds, each with its own share
 * of the time (a vowel is held, a full stop is a pause). The voice's own word marks, when it sends them,
 * put it exactly right; between them, and without them, it goes on at the pace heard so far.
 */
class SpokenLine(private val text: String, startedAt: Long) {
    private val sounds = soundsOf(text)
    /** When each sound begins, in letters of ordinary length. */
    private val begins = FloatArray(sounds.size + 1).also { begins ->
        sounds.forEachIndexed { i, sound -> begins[i + 1] = begins[i] + sound.length }
    }
    /** The same for each letter of the text, so a word mark finds its place. */
    private val marks = FloatArray(text.length + 1).also { marks ->
        sounds.forEachIndexed { i, sound ->
            for (letter in 0 until sound.letters) marks[sound.at + letter] = begins[i] + sound.length * letter / sound.letters
        }
        marks[text.length] = begins.last()
    }
    private var anchorPlace = 0f
    private var anchorTime = startedAt
    private var pace = START_PACE
    private var limit = begins.last()
    private var progress: (() -> Float)? = null

    /** The voice says it is now starting the word from [start] to [end]. */
    @Synchronized
    fun word(start: Int, end: Int, now: Long) {
        val place = marks[start.coerceIn(0, text.length)]
        val seconds = (now - anchorTime) / 1000f
        if (seconds > 0.08f && place > anchorPlace) {
            val heard = ((place - anchorPlace) / seconds).coerceIn(START_PACE * 0.4f, START_PACE * 2.5f)
            pace += (heard - pace) * 0.35f
        }
        anchorPlace = place
        anchorTime = now
        limit = marks[end.coerceIn(0, text.length)]
    }

    /** For a recording: how much of it has been played, 0..1, places the words. */
    @Synchronized
    fun follow(played: () -> Float) {
        progress = played
    }

    @Synchronized
    private fun place(now: Long): Float {
        progress?.let { return it().coerceIn(0f, 1f) * begins.last() }
        return (anchorPlace + pace * (now - anchorTime) / 1000f).coerceAtMost(limit)
    }

    fun shapeAt(now: Long): MouthShape {
        val at = place(now)
        if (sounds.isEmpty() || at >= limit) return MouthShape.Closed
        val index = soundAt(at)
        val here = sounds[index].shape
        val next = sounds.getOrNull(index + 1)?.shape ?: MouthShape.Closed
        val into = (at - begins[index]) / (begins[index + 1] - begins[index])
        // The mouth is already on its way to the next sound in the last part of this one. Lips that must
        // meet ("m", "b", "p") are not talked out of it by the vowel that follows.
        val leaving = ((into - 0.45f) / 0.55f).coerceIn(0f, 1f)
        return here.toward(next, leaving * leaving * (if (here == MouthShape.Closed) 0.35f else 0.75f))
    }

    fun moodAt(now: Long): VoiceMood = if (sounds.isEmpty()) VoiceMood.Calm else moodOf(sentenceAt(now))

    fun sentenceAt(now: Long): String {
        if (sounds.isEmpty()) return ""
        val index = sounds[soundAt(place(now))].at
        val from = text.lastIndexOfAny(SENTENCE_ENDS, (index - 1).coerceAtLeast(0)).let { if (it < 0 || index == 0) 0 else it + 1 }
        val to = text.indexOfAny(SENTENCE_ENDS, index).let { if (it < 0) text.length else it + 1 }
        return text.substring(minOf(from, to), to).trim()
    }

    private fun soundAt(at: Float): Int {
        val found = begins.binarySearch(at)
        return (if (found >= 0) found else -found - 2).coerceIn(0, sounds.lastIndex)
    }

    private companion object {
        /** Letters of ordinary length per second, until the voice shows its own pace. */
        const val START_PACE = 15f
        val SENTENCE_ENDS = charArrayOf('.', '!', '?', '\n', '…')
    }
}

/**
 * The mouth of a reply that is only written. It says the words as they appear, at the pace they come: a
 * little behind the last letter, faster when much arrives at once, and it leaves words out rather than fall
 * behind what is on the screen.
 */
internal class WritingMouth {
    private var at = 0f
    private var quiet = 0f
    private var sounds: List<Sound> = emptyList()
    private var from = 0
    private var to = 0
    var mood = VoiceMood.Calm
        private set

    fun rest() {
        at = 0f
        quiet = 0f
        from = 0
        to = 0
    }

    /** The mouth [dt] seconds later with [text] on the screen, or null once nothing new has come for a while. */
    fun step(text: String, dt: Float): MouthShape? {
        if (at > text.length) at = 0f
        val behind = text.length - at
        if (behind < 1f) {
            quiet += dt
            return if (quiet > 0.7f) null else MouthShape.Closed
        }
        quiet = 0f
        if (behind > 60f) at = wordStart(text, text.length - 30).toFloat()
        val index = at.toInt().coerceAtMost(text.length - 1)
        if (index !in from until to || to > text.length) {
            from = wordStart(text, index)
            to = index + 1
            while (to < text.length && text[to].isLetter()) to++
            sounds = soundsOf(text.substring(from, to))
            mood = moodOf(text.substring((from - 120).coerceAtLeast(0), to).substringAfterLast('\n'))
        } else if (to < text.length && text[to].isLetter()) {
            // The word was still coming when it was begun.
            to = index
        }
        at += (12f + behind * 0.9f).coerceAtMost(30f) * dt
        val place = index - from
        val here = sounds.indexOfLast { it.at <= place }.takeIf { it >= 0 } ?: return MouthShape.Closed
        val next = sounds.getOrNull(here + 1)?.shape ?: MouthShape.Closed
        return sounds[here].shape.toward(next, ((at - from - sounds[here].at) / sounds[here].letters - 0.5f).coerceIn(0f, 0.6f))
    }

    private fun wordStart(text: String, index: Int): Int {
        var start = index.coerceIn(0, text.length)
        while (start > 0 && start < text.length && text[start].isLetter() && text[start - 1].isLetter()) start--
        return start
    }
}

/** One sound of a text: the letters that write it, the mouth that makes it and how long it lasts. */
internal class Sound(val at: Int, val letters: Int, val shape: MouthShape, val length: Float)

private const val VOWELS = "aeiouy"

private val HUSH = MouthShape(0.24f, 0f, 0.45f, 0.95f)
private val LISP = MouthShape(0.26f, 0.35f, 0f, 0.35f, tongue = 0.9f)

/** Letters that together write one sound, in the languages the app speaks. */
private val PAIRS: Map<String, Pair<MouthShape, Float>> = mapOf(
    "sch" to (HUSH to 1.1f),
    "sh" to (HUSH to 1.1f),
    "ch" to (HUSH to 1.0f),
    "th" to (LISP to 0.9f),
    "ph" to (MouthShape(0.14f, 0.25f, 0f, 0.8f) to 0.9f),
    "oo" to (MouthShape(0.34f, 0f, 1f, 0f) to 1.5f),
    "ou" to (MouthShape(0.5f, 0f, 0.9f, 0f) to 1.5f),
    "ee" to (MouthShape(0.3f, 1f, 0f, 0.3f) to 1.5f),
    "ie" to (MouthShape(0.36f, 0.95f, 0f, 0.25f) to 1.5f),
    "qu" to (MouthShape(0.3f, 0f, 0.8f, 0f) to 1.1f),
    "ck" to (MouthShape(0.42f, 0.3f, 0.1f, 0.1f) to 0.8f),
)

/**
 * Reads a text as the sounds it is made of. Not every syllable is said with the same strength: the one
 * that carries the word opens the mouth fully, the others and the little words less, as in real speech.
 */
internal fun soundsOf(text: String): List<Sound> {
    val sounds = ArrayList<Sound>(text.length)
    var i = 0
    while (i < text.length) {
        if (!text[i].isLetter()) {
            val letter = text[i]
            val length = when {
                letter in ".!?…\n" -> 5f
                letter in ",;:–—" -> 3f
                letter.isWhitespace() -> 0.35f
                letter.isDigit() -> 4f
                else -> 0.2f
            }
            sounds += Sound(i, 1, mouthShapeOf(letter), length)
            i++
            continue
        }
        var end = i
        while (end < text.length && text[end].isLetter()) end++
        val stressed = stressedVowel(text, i, end)
        while (i < end) {
            val pair = PAIRS.entries.firstOrNull { (letters, _) -> i + letters.length <= end && text.startsWith(letters, i, ignoreCase = true) }
            val letters = pair?.key?.length ?: 1
            val shape = pair?.value?.first ?: mouthShapeOf(text[i])
            val vowel = plain(text[i]) in VOWELS
            val strong = stressed in i until i + letters
            val strength = if (!vowel || strong) 1f else 0.68f
            val length = pair?.value?.second ?: if (vowel) 1.15f else 0.85f
            sounds += Sound(i, letters, if (strength == 1f) shape else shape.copy(open = shape.open * strength, wide = shape.wide * 0.85f), if (vowel && strong) length * 1.3f else length)
            i += letters
        }
    }
    return sounds
}

/** Where the weight of a word falls, near enough: the last syllable but one, or the last when it ends closed. */
private fun stressedVowel(text: String, from: Int, to: Int): Int {
    if (to - from <= 2) return -1
    val vowels = (from until to).filter { plain(text[it]) in VOWELS && (it == from || plain(text[it - 1]) !in VOWELS) }
    return when {
        vowels.isEmpty() -> -1
        vowels.size == 1 || plain(text[to - 1]) !in VOWELS -> vowels.last()
        else -> vowels[vowels.size - 2]
    }
}

/** Places the words of a recording by how much of it [player] has played. */
internal fun SpokenLine.followPlayer(player: android.media.MediaPlayer) {
    val length = runCatching { player.duration }.getOrDefault(0)
    // A released player no longer answers; the voice is over then.
    if (length > 0) follow { runCatching { player.currentPosition.toFloat() / length }.getOrDefault(1f) }
}

private fun plain(letter: Char): Char = when (letter) {
    'ă', 'â', 'Ă', 'Â' -> 'a'
    else -> Normalizer.normalize(letter.toString(), Normalizer.Form.NFD).first().lowercaseChar()
}

/** The mouth that makes a letter, close enough for Romanian, English and the other languages the app speaks. */
internal fun mouthShapeOf(letter: Char): MouthShape {
    if (letter == 'î' || letter == 'Î' || letter == 'â' || letter == 'Â') return MouthShape(0.28f, 0.45f, 0f, 0.2f)
    if (letter in "șşȘŞ") return HUSH
    return when (plain(letter)) {
        'a' -> MouthShape(1f, 0.45f, 0f, 0f)
        'e' -> MouthShape(0.6f, 0.75f, 0f, 0.1f)
        'i', 'y' -> MouthShape(0.3f, 1f, 0f, 0.35f)
        'o' -> MouthShape(0.72f, 0f, 0.8f, 0f)
        'u', 'w' -> MouthShape(0.34f, 0f, 1f, 0f)
        'm', 'b', 'p' -> MouthShape.Closed
        'f', 'v' -> MouthShape(0.14f, 0.25f, 0f, 0.8f)
        's', 'z', 'c', 'x' -> MouthShape(0.2f, 0.5f, 0f, 1f)
        'j' -> HUSH
        't', 'd', 'n' -> MouthShape(0.28f, 0.4f, 0f, 0.5f, tongue = 0.8f)
        'l', 'r' -> MouthShape(0.4f, 0.4f, 0f, 0.3f, tongue = 1f)
        'g', 'k', 'h', 'q' -> MouthShape(0.42f, 0.3f, 0.1f, 0.1f)
        else -> when {
            letter.isDigit() -> MouthShape(0.55f, 0.4f, 0.2f, 0.1f)
            letter.isLetter() -> if (letter.code % 2 == 0) MouthShape(0.6f, 0.4f, 0f, 0f) else MouthShape(0.4f, 0f, 0.6f, 0f)
            else -> MouthShape.Closed
        }
    }
}

private val JOYFUL = Regex(
    "\\b(great|perfect|awesome|congrat\\w*|wonderful|happy|glad|love|excellent|thank\\w*|welcome|super|bravo|felicit\\w*|minunat\\w*|bucur\\w*|grozav\\w*|excelent\\w*|mul[tț]umesc|salut|bun[aă]|hallo|toll|prima|freu\\w*|danke)\\b",
    RegexOption.IGNORE_CASE,
)
private val SORRY = Regex(
    "\\b(sorry|unfortunately|error|failed|problem\\w*|can't|cannot|couldn't|sad|din p[aă]cate|[iî]mi pare r[aă]u|scuze|eroare|e[sș]uat|nu (pot|am putut|s-a putut)|leider|entschuldig\\w*|fehler)\\b",
    RegexOption.IGNORE_CASE,
)

internal fun moodOf(sentence: String): VoiceMood {
    val sorry = SORRY.containsMatchIn(sentence)
    val joyful = JOYFUL.containsMatchIn(sentence)
    return VoiceMood(
        joy = when {
            sorry -> 0f
            joyful -> 1f
            '!' in sentence -> 0.6f
            else -> 0f
        },
        concern = if (sorry) 1f else 0f,
        curious = if ('?' in sentence) 1f else 0f,
    )
}

/**
 * Reads the mouth from the sound itself. An open mouth puts the voice's strength around 850 Hz; spread
 * lips add brightness above 2 kHz, rounded ones take it away; hiss, higher still, is teeth. The limits
 * were measured on recorded syllables of a Romanian and an English voice.
 */
internal class MouthEar(sampleRate: Int) {
    private val middle = Band(850.0, 1.1, sampleRate)
    // Twice in a row: once lets too much of the strong low sounds through to tell "i" from "u".
    private val brightFirst = Band(2400.0, 1.2, sampleRate)
    private val bright = Band(2400.0, 1.2, sampleRate)
    private val hiss = Band(minOf(6000.0, sampleRate * 0.40), 0.9, sampleRate)
    private var total = 0.0
    private var count = 0

    fun add(sample: Float) {
        val x = sample.toDouble()
        total += x * x
        count++
        middle.add(x)
        bright.add(brightFirst.add(x))
        hiss.add(x)
    }

    /** The mouth of everything heard since the last call. */
    fun take(): MouthShape {
        if (count == 0) return MouthShape.Closed
        val loud = (sqrt(total / count) * 6.0).toFloat().coerceIn(0f, 1f)
        val all = total + 1e-12
        val m = middle.take()
        val b = bright.take()
        val h = hiss.take()
        total = 0.0
        count = 0
        if (loud < 0.03f) return MouthShape.Closed
        val sharp = smooth((h / (m + b + h + 1e-12)).toFloat(), 0.30f, 0.80f)
        val brightness = (b / (m + 1e-12)).toFloat()
        val jaw = 0.28f + 0.72f * smooth((m / all).toFloat(), 0.08f, 0.50f)
        // Through the nose: sound, but hardly any of it from the mouth, so the lips are shut.
        val shut = (1f - smooth((m / all).toFloat(), 0.070f, 0.095f)) * (1f - smooth(brightness, 0.022f, 0.040f)) * (1f - sharp)
        return MouthShape(
            open = loud * jaw * (1f - 0.6f * sharp) * (1f - 0.92f * shut),
            wide = smooth(brightness, 0.020f, 0.070f) * (1f - 0.4f * sharp),
            round = (1f - smooth(brightness, 0.007f, 0.016f)) * (1f - sharp) * (1f - shut),
            teeth = sharp * minOf(1f, loud * 4f),
        )
    }

    private fun smooth(x: Float, from: Float, to: Float): Float {
        val t = ((x - from) / (to - from)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /** A band-pass filter and the energy that came through it. */
    private class Band(hertz: Double, q: Double, sampleRate: Int) {
        private val w = 2.0 * PI * hertz / sampleRate
        private val alpha = sin(w) / (2.0 * q)
        private val b0 = alpha / (1.0 + alpha)
        private val a1 = -2.0 * cos(w) / (1.0 + alpha)
        private val a2 = (1.0 - alpha) / (1.0 + alpha)
        private var x1 = 0.0
        private var x2 = 0.0
        private var y1 = 0.0
        private var y2 = 0.0
        private var energy = 0.0

        fun add(x: Double): Double {
            val y = b0 * (x - x2) - a1 * y1 - a2 * y2
            x2 = x1
            x1 = x
            y2 = y1
            y1 = y
            energy += y * y
            return y
        }

        fun take(): Double = energy.also { energy = 0.0 }
    }
}
