package com.mobilefork.hermesagent.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** The agent's mouth makes the sounds that are being said. */
class VoiceMouthTest {
    private val rate = 24_000

    /** A tenth of a second of a voice at [pitch] Hz whose energy lies around [formants]. */
    private fun vowel(vararg formants: Pair<Double, Double>): FloatArray = FloatArray(rate / 10) { i ->
        (formants.sumOf { (hertz, strength) -> strength * sin(2 * PI * hertz * i / rate) }).toFloat() * 0.25f
    }

    private fun hear(samples: FloatArray) = MouthEar(rate).also { ear -> samples.forEach(ear::add) }.take()

    @Test
    fun theSoundItselfTellsTheVowelsApart() {
        val ee = hear(vowel(280.0 to 0.7, 2300.0 to 0.6))
        val oo = hear(vowel(320.0 to 0.8, 750.0 to 0.5))
        val ah = hear(vowel(750.0 to 0.8, 1250.0 to 0.6, 2500.0 to 0.12))
        assertTrue("$ee $oo", ee.wide > 0.6f && oo.wide < 0.2f)
        assertTrue("$ee $oo", oo.round > 0.6f && ee.round < 0.2f)
        assertTrue("$ah $oo", ah.open > 0.4f && ah.round < oo.round)
    }

    @Test
    fun hissShowsTheTeethAndSilenceShutsTheMouth() {
        val random = Random(1)
        var last = 0f
        // The difference of one sample to the next leaves only the high part of the noise.
        val hiss = hear(FloatArray(rate / 10) { val now = random.nextFloat() - 0.5f; (now - last).also { last = now } * 0.4f })
        assertTrue("$hiss", hiss.teeth > 0.35f && hiss.open < hiss.teeth + 0.3f)
        assertEquals(MouthShape.Closed, hear(FloatArray(rate / 10)))
    }

    @Test
    fun lettersShapeTheLips() {
        assertEquals(MouthShape.Closed, mouthShapeOf('m'))
        assertTrue(mouthShapeOf('a').open > mouthShapeOf('i').open)
        assertTrue(mouthShapeOf('O').round > 0.5f && mouthShapeOf('ü').round > 0.5f)
        assertTrue(mouthShapeOf('ș').teeth > 0.5f)
        assertEquals(mouthShapeOf('a'), mouthShapeOf('ă'))
    }

    @Test
    fun aTextIsReadAsSoundsAndTheStrongSyllableOpensWidest() {
        assertEquals(listOf("sh", "e"), soundsOf("she").map { "she".substring(it.at, it.at + it.letters) })
        assertTrue(soundsOf("școală").first().let { it.shape.teeth > 0.8f && it.shape.round > 0.3f })
        val a = soundsOf("banana").filter { it.shape.open > 0.5f }
        assertEquals(3, a.size)
        // ba-NA-na: the middle one carries the word and lasts longest.
        assertTrue(a[1].shape.open > a[0].shape.open && a[1].shape.open > a[2].shape.open && a[1].length > a[2].length)
        assertTrue(mouthShapeOf('l').tongue > 0.5f)
    }

    @Test
    fun aHummedMShutsTheLips() {
        // The voice goes out through the nose: strong and low, with next to nothing above.
        val hum = hear(vowel(240.0 to 1.0))
        assertTrue("$hum", hum.open < 0.1f)
    }

    @Test
    fun theVoicesOwnWordMarksPutTheMouthOnTheRightWord() {
        val text = "mmmmmmmm aaaaaaaa"
        val line = SpokenLine(text, startedAt = 0)
        assertTrue(line.shapeAt(50).open < 0.1f)
        // The voice is faster than expected and is already at the second word.
        line.word(9, 17, now = 200)
        assertTrue(line.shapeAt(260).open > 0.8f)
        // It waits at the end of that word for the next mark instead of running ahead.
        assertEquals(MouthShape.Closed, line.shapeAt(60_000))
    }

    @Test
    fun aRecordingIsFollowedByHowMuchOfItHasPlayed() {
        var played = 0f
        val line = SpokenLine("aaaa uuuu", startedAt = 0).also { it.follow { played } }
        assertTrue(line.shapeAt(0).round < 0.2f)
        played = 0.85f
        assertTrue(line.shapeAt(0).round > 0.7f)
        played = 1f
        assertEquals(MouthShape.Closed, line.shapeAt(0))
    }

    @Test
    fun theFaceMeansEachSentenceAsItIsSaid() {
        var played = 0.05f
        val line = SpokenLine("Din păcate nu am găsit nimic. Vrei să caut altceva? Perfect!", startedAt = 0).also { it.follow { played } }
        assertEquals(1f, line.moodAt(0).concern)
        played = 0.65f
        assertEquals(VoiceMood(joy = 0f, concern = 0f, curious = 1f), line.moodAt(0))
        played = 0.98f
        assertEquals(1f, line.moodAt(0).joy)
    }

    /** The widest and the most rounded the mouth gets while [text] stands on the screen for [seconds]. */
    private fun written(mouth: WritingMouth, text: String, seconds: Float): List<MouthShape?> =
        List((seconds * 60).toInt()) { mouth.step(text, 1f / 60f) }

    @Test
    fun aWrittenReplyIsMouthedWithItsOwnSounds() {
        val said = written(WritingMouth(), "mama", 1f).filterNotNull()
        assertTrue("the lips open on a", said.maxOf { it.open } > 0.8f)
        assertTrue("and meet on m", said.dropWhile { it.open < 0.5f }.any { it.open < 0.1f })
        assertTrue("u is round", written(WritingMouth(), "uuu", 1f).filterNotNull().maxOf { it.round } > 0.9f)
    }

    @Test
    fun theMouthKeepsUpWithTheTextAndRestsWhenItStops() {
        val mouth = WritingMouth()
        // A whole paragraph at once: it goes to the end instead of saying all of it afterwards.
        val said = written(mouth, "ana are mere ".repeat(60).trim(), 4f)
        assertTrue(said.first()!!.let { it.open >= 0f })
        assertEquals(null, said.last())
        // More text wakes it again.
        assertTrue(written(mouth, "ana are mere ".repeat(60).trim() + " aaaa", 1f).filterNotNull().maxOf { it.open } > 0.5f)
    }

    @Test
    fun aRecordingsMouthIsShutInItsSilencesAndOpenWhenItSounds() {
        val rate = 16_000
        val sound = sequence {
            repeat(rate / 2) { yield(0f) }
            repeat(rate / 2) { i -> yield(0.5f * kotlin.math.sin(2 * Math.PI * 850 * i / rate).toFloat()) }
            repeat(rate / 2) { yield(0f) }
        }
        val track = MouthTrack.of(sound, rate)
        assertTrue(track.at(200).open < 0.05f)
        assertTrue(track.at(750).open > 0.4f)
        assertTrue(track.at(1_300).open < 0.05f)
        assertEquals(MouthShape.Closed, track.at(60_000))
    }
}
