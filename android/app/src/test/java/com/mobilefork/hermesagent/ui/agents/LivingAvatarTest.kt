package com.mobilefork.hermesagent.ui.agents

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.mobilefork.hermesagent.data.AgentProfile
import com.mobilefork.hermesagent.data.AvatarPreset
import com.mobilefork.hermesagent.voice.MouthShape
import com.mobilefork.hermesagent.voice.VoiceMood
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The living characters: how they move, that each of them shows it, and choosing one. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "en-w393dp-h852dp-xxhdpi")
class LivingAvatarTest {
    @get:Rule val compose = createComposeRule()

    private fun FacePuppet.live(seconds: Float, presence: AgentPresence, mouth: MouthShape? = null, mood: VoiceMood = VoiceMood.Calm, still: Boolean = false, each: (FacePose) -> Unit = {}) =
        repeat((seconds * 60).toInt()) {
            step(1f / 60f, presence, mouth, mood, still = still)
            each(pose)
        }

    private fun draw(character: AvatarPreset, pose: FacePose): ImageBitmap {
        val image = ImageBitmap(160, 160)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(160f, 160f)) {
            drawCharacter(character, character.ownColor, pose, PlushArt.of(org.robolectric.RuntimeEnvironment.getApplication(), character))
        }
        return image
    }

    private fun differs(a: ImageBitmap, b: ImageBitmap): Int {
        val one = a.toPixelMap()
        val two = b.toPixelMap()
        return (0 until 160).sumOf { y -> (0 until 160).count { x -> one[x, y] != two[x, y] } }
    }

    @Test
    fun theMouthFollowsTheVoiceAndShutsWhenItStops() {
        val face = FacePuppet()
        face.live(0.2f, AgentPresence.Speaking, MouthShape(1f, 0.4f, 0f, 0f))
        assertTrue(face.pose.mouth.open > 0.9f)
        face.live(0.3f, AgentPresence.Idle)
        assertTrue(face.pose.mouth.open < 0.05f)
    }

    @Test
    fun theHeadTurnsAndTheEyesBlinkWithoutJumping() {
        val face = FacePuppet()
        var shut = 0
        var turned = 0f
        var before = 0f
        face.live(12f, AgentPresence.Idle) { pose ->
            if (pose.eyeLeft < 0.1f) shut++
            turned = maxOf(turned, kotlin.math.abs(pose.yaw))
            assertTrue(kotlin.math.abs(pose.yaw - before) < 0.05f)
            before = pose.yaw
        }
        assertTrue("$shut", shut in 2..120)
        assertTrue("$turned", turned > 0.08f)
    }

    @Test
    fun theExpressionFitsWhatIsSaid() {
        val open = MouthShape(0.5f, 0.3f, 0f, 0f)
        val glad = FacePuppet().apply { live(1.5f, AgentPresence.Speaking, open, VoiceMood(1f, 0f, 0f)) }.pose
        val sorry = FacePuppet().apply { live(1.5f, AgentPresence.Speaking, open, VoiceMood(0f, 1f, 0f)) }.pose
        assertTrue(glad.smile > 0.7f && glad.joy > 0.7f)
        assertTrue(sorry.smile < 0f && sorry.browTilt > 0.7f)
    }

    @Test
    fun withAnimationsOffOnlyTheFaceMoves() {
        val face = FacePuppet()
        face.live(5f, AgentPresence.Speaking, MouthShape(1f, 0f, 0f, 0f), still = true)
        assertEquals(0f, face.pose.yaw, 0.001f)
        assertEquals(0f, face.pose.roll, 0.001f)
        assertTrue(face.pose.mouth.open > 0.9f)
    }

    @Test
    fun lipsMeetOnAShortMEvenInFastSpeech() {
        val face = FacePuppet()
        val vowel = MouthShape(1f, 0.4f, 0f, 0f)
        face.live(0.25f, AgentPresence.Speaking, vowel)
        // An "m" between two vowels lasts some 60 ms.
        face.live(0.07f, AgentPresence.Speaking, MouthShape.Closed)
        assertTrue("${face.pose.mouth.open}", face.pose.mouth.open < 0.12f)
    }

    /** How far the eyes wandered each way, and how often they jumped. */
    private fun eyes(task: AgentTask): Triple<Float, Float, Int> {
        val face = FacePuppet(4)
        repeat(90) { face.step(1f / 60f, AgentPresence.Working, null, VoiceMood.Calm, task = task) }
        var low = 0f
        var wide = 0f
        var jumps = 0
        var before = face.pose.gazeX
        repeat(600) {
            face.step(1f / 60f, AgentPresence.Working, null, VoiceMood.Calm, task = task)
            low += face.pose.gazeY / 600f
            wide = maxOf(wide, kotlin.math.abs(face.pose.gazeX))
            if (kotlin.math.abs(face.pose.gazeX - before) > 0.10f) jumps++
            before = face.pose.gazeX
        }
        return Triple(wide, low, jumps)
    }

    @Test
    fun theEyesDoWhatTheWorkNeeds() {
        val (searchWide, _, searchJumps) = eyes(AgentTask.Searching)
        val (_, typingLow, _) = eyes(AgentTask.Typing)
        val (_, recallLow, _) = eyes(AgentTask.Recalling)
        assertTrue("search $searchWide $searchJumps", searchWide > 0.45f && searchJumps > 10)
        assertTrue("typing $typingLow, recalling $recallLow", typingLow > 0.15f && recallLow < -0.25f)
    }

    @Test
    fun aFailedStepAndAFinishedTaskShowOnTheFace() {
        fun FacePuppet.work(seconds: Float, presence: AgentPresence, setbacks: Int, each: (FacePose) -> Unit = {}) =
            repeat((seconds * 60).toInt()) { step(1f / 60f, presence, null, VoiceMood.Calm, setbacks = setbacks); each(pose) }
        val face = FacePuppet(4)
        face.work(3f, AgentPresence.Working, 0)
        val calm = face.pose.smile
        var left = 0f
        var right = 0f
        face.work(0.9f, AgentPresence.Working, 1) { left = minOf(left, it.yaw); right = maxOf(right, it.yaw) }
        assertTrue("it shakes its head: $left..$right", right - left > 0.12f)
        assertTrue("${face.pose.smile} after $calm", face.pose.smile < calm - 0.2f)
        val done = FacePuppet(4)
        done.work(3f, AgentPresence.Writing, 0)
        done.work(0.6f, AgentPresence.Idle, 0)
        assertTrue("${done.pose.smile}", done.pose.smile > 0.7f)
    }

    @Test
    fun theArmsAnswerToWhatIsGoingOn() {
        fun arms(presence: AgentPresence, mouth: MouthShape? = null) = FacePuppet(4).apply { live(2f, presence, mouth) }.pose.let { it.armLeft to it.armRight }
        val (_, rest) = arms(AgentPresence.Idle)
        fun elbow(presence: AgentPresence) = FacePuppet(4).apply { live(1.2f, presence) }.pose.elbowRight
        assertTrue("at rest it hangs: $rest", rest in 5f..25f && kotlin.math.abs(elbow(AgentPresence.Idle)) < 25f)
        assertTrue("hands together while it listens", elbow(AgentPresence.Listening) in -100f..-60f)
        assertTrue("chin on the hand", elbow(AgentPresence.Thinking) < -120f)
        val cheer = FacePuppet(4).apply { live(2f, AgentPresence.Writing); live(0.35f, AgentPresence.Idle) }.pose
        assertTrue("arms up: ${cheer.armLeft}", cheer.armLeft > 70f && cheer.armRight > 70f)
    }

    /** Pictures of the plush characters doing things, for looking at. */
    @Test
    fun plushSheet() {
        val dir = System.getenv("HERMES_SHOTS") ?: return
        val moments = listOf<Pair<String, FacePuppet.() -> Unit>>(
            "rest" to { live(1f, AgentPresence.Idle) },
            "a" to { live(1.2f, AgentPresence.Speaking, com.mobilefork.hermesagent.voice.mouthShapeOf('a')) },
            "o" to { live(1.4f, AgentPresence.Speaking, com.mobilefork.hermesagent.voice.mouthShapeOf('o')) },
            "e glad" to { live(1.6f, AgentPresence.Speaking, com.mobilefork.hermesagent.voice.mouthShapeOf('e'), VoiceMood(1f, 0f, 0f)) },
            "think" to { live(2f, AgentPresence.Thinking) },
            "listen" to { live(2f, AgentPresence.Listening) },
            "type" to { repeat(120) { step(1f / 60f, AgentPresence.Working, null, VoiceMood.Calm, task = AgentTask.Typing) } },
            "done" to { live(2f, AgentPresence.Writing); live(0.45f, AgentPresence.Idle) },
        )
        val side = 420
        val image = ImageBitmap(side * 4, side * 4)
        val canvas = Canvas(image)
        listOf(AvatarPreset.Nox, AvatarPreset.Puf).forEachIndexed { row, character ->
            moments.forEachIndexed { i, (_, act) ->
                val pose = FacePuppet(4).apply(act).pose
                CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, canvas, Size(side * 4f, side * 4f)) {
                    val at = androidx.compose.ui.geometry.Offset(i % 4 * side.toFloat(), (row * 2 + i / 4) * side.toFloat())
                    drawRect(androidx.compose.ui.graphics.Color(0xFFE3E4EC), at, Size(side.toFloat(), side.toFloat()))
                    drawContext.transform.translate(at.x, at.y)
                    drawContext.size = Size(side.toFloat(), side.toFloat())
                    drawCharacter(character, character.ownColor, pose, PlushArt.of(org.robolectric.RuntimeEnvironment.getApplication(), character))
                }
            }
        }
        java.io.File(dir, "plush.png").outputStream().use { image.asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 90, it) }
    }

    /** Everyone whole, in the postures and gestures of a conversation, for looking at. */
    @Test
    fun figureSheet() {
        val dir = System.getenv("HERMES_SHOTS") ?: return
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        val open = com.mobilefork.hermesagent.voice.mouthShapeOf('a')
        fun FacePuppet.talk(seconds: Float, mood: VoiceMood = VoiceMood.Calm) = repeat((seconds * 60).toInt()) { i ->
            step(1f / 60f, AgentPresence.Speaking, if (i / 9 % 2 == 0) open else MouthShape(0.12f, 0.3f, 0f, 0f), mood)
        }
        val moments = listOf<FacePuppet.() -> Unit>(
            { live(3f, AgentPresence.Idle) },
            { live(1f, AgentPresence.Idle); greet(); live(0.8f, AgentPresence.Idle) },
            { live(2f, AgentPresence.Listening) },
            { live(2f, AgentPresence.Thinking) },
            { talk(1.1f) },
            { talk(3.6f) },
            { talk(6.3f) },
            { talk(9.1f) },
            { talk(1.2f, VoiceMood(1f, 0f, 0f)) },
            { talk(1.2f, VoiceMood(0f, 0f, 1f)) },
            { repeat(120) { step(1f / 60f, AgentPresence.Working, null, VoiceMood.Calm, task = AgentTask.Searching) } },
            { live(2f, AgentPresence.Writing); live(0.5f, AgentPresence.Idle) },
        )
        val w = 400
        val h = 560
        AvatarPreset.entries.forEach { character ->
            val image = ImageBitmap(w * 6, h * 2)
            val canvas = Canvas(image)
            moments.forEachIndexed { i, act ->
                val pose = FacePuppet(4 + i).apply(act).pose
                CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, canvas, Size(w * 6f, h * 2f)) {
                    val at = androidx.compose.ui.geometry.Offset(i % 6 * w.toFloat(), i / 6 * h.toFloat())
                    drawRect(androidx.compose.ui.graphics.Color(if (i % 2 == 0) 0xFFECECEF else 0xFFF6F6F8), at, Size(w.toFloat(), h.toFloat()))
                    drawContext.transform.translate(at.x, at.y)
                    val stage = Size(w.toFloat(), h.toFloat())
                    drawCharacter(character, character.ownColor, pose, PlushArt.of(app, character, large = true), standing(character, stage, 2f, 10f, 20f), whole = 1f)
                }
            }
            java.io.File(dir, "figure-${character.id}.png").outputStream().use { image.asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 90, it) }
        }
    }

    /** Some seconds of a conversation, frame by frame, for looking at how it moves. */
    @Test
    fun figureFilm() {
        val dir = System.getenv("HERMES_FILM") ?: return
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        val who = AvatarPreset.fromId(System.getenv("HERMES_WHO") ?: "puf")!!
        val line = com.mobilefork.hermesagent.voice.SpokenLine("Salut! Mă bucur să te aud. Mâine ai două întâlniri, una la zece și alta la patru. Vrei să îți amintesc cu o oră înainte?", 0L)
        val puppet = FacePuppet(7)
        val stage = Size(480f, 560f)
        for (i in 0 until 780) {
            val t = i / 60f
            if (i == 30) puppet.greet()
            val at = ((t - 3f) * 1000).toLong()
            when {
                t < 3f -> puppet.step(1f / 60f, AgentPresence.Listening, null, VoiceMood.Calm, listening = if (i % 90 < 50) 0.6f else 0f)
                t < 11.2f -> puppet.step(1f / 60f, AgentPresence.Speaking, line.shapeAt(at), line.moodAt(at))
                else -> puppet.step(1f / 60f, AgentPresence.Listening, null, VoiceMood.Calm)
            }
            if (i % 3 != 0) continue
            val image = ImageBitmap(480, 560)
            CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), stage) {
                drawRect(androidx.compose.ui.graphics.Color(0xFFF4F4F6))
                drawCharacter(who, who.ownColor, puppet.pose, PlushArt.of(app, who, large = true), standing(who, stage, 2f, 10f, 20f), whole = 1f)
            }
            java.io.File(dir, "f%04d.png".format(i / 3)).outputStream().use { image.asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 90, it) }
        }
    }

    @Test
    fun everyCharacterShowsItsMouthItsEyesAndItsTurnedHead() {
        AvatarPreset.entries.forEach { character ->
            val rest = draw(character, FacePose())
            assertTrue("$character is drawn", differs(rest, ImageBitmap(160, 160)) > 6_000)
            val changes = mapOf<String, FacePose.() -> Unit>(
                "mouth" to { mouth = MouthShape(1f, 0.4f, 0f, 0f) },
                "eyes" to { eyeLeft = 0f; eyeRight = 0f },
                "head" to { yaw = 0.35f },
                "smile" to { smile = -0.4f },
            )
            changes.forEach { (what, change) ->
                val changed = differs(rest, draw(character, FacePose().apply(change)))
                assertTrue("$character $what: $changed", changed > 40)
            }
        }
    }

    @Test
    fun choosingACharacterAppliesIt() {
        compose.mainClock.autoAdvance = false
        var chosen = ""
        compose.setContent {
            AvatarPickerSheet(AgentProfile(id = "a", name = "Ana", avatarPath = AvatarPreset.Nox.storedValue), onChoose = { chosen = it }, onPickPhoto = null, onDismiss = {})
        }
        repeat(8) { compose.mainClock.advanceTimeBy(200); compose.waitForIdle() }
        System.getenv("HERMES_SHOTS")?.let { dir ->
            val image = compose.onNodeWithTag("AvatarPickerSheet").captureToImage().asAndroidBitmap()
            java.io.File(dir, "picker.png").outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, it) }
        }
        compose.onNodeWithTag("AvatarPreset_nox").assertIsSelected()
        compose.onNodeWithTag("AvatarPreset_puf").performClick()
        assertEquals(AvatarPreset.Puf.storedValue, chosen)
    }
}
