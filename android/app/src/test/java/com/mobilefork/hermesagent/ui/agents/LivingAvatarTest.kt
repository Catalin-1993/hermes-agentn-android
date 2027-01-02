package com.mobilefork.hermesagent.ui.agents

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.mobilefork.hermesagent.data.AgentProfile
import com.mobilefork.hermesagent.data.AvatarBody
import com.mobilefork.hermesagent.data.AvatarPreset
import com.mobilefork.hermesagent.voice.MouthShape
import com.mobilefork.hermesagent.voice.VoiceMood
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The living characters: how their faces and bodies move, and choosing one. */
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

    private fun moving(body: AvatarBody, seed: Int = 4) = AvatarMotion(AvatarMesh.buildOf(RuntimeEnvironment.getApplication(), body), seed)

    private fun AvatarMotion.live(
        seconds: Float,
        presence: AgentPresence = AgentPresence.Idle,
        task: AgentTask = AgentTask.General,
        still: Boolean = false,
        mouth: (Int) -> MouthShape? = { null },
        each: () -> Unit = {},
    ) = repeat((seconds * 60).toInt()) { i ->
        step(1f / 60f, presence, mouth(i), VoiceMood.Calm, still = still, task = task)
        each()
    }

    /** Where the wrist of the right hand is, or of the left one. */
    private fun AvatarMotion.hand(left: Boolean = false) = rig.of(if (left) Bone.HAND else Bone.HAND + 3).place(V3.Zero)
    private fun AvatarMotion.facing(bone: Int) = rig.of(bone).turn(V3(0f, 0f, 1f)).z

    /** Speech as the arms hear it: open and nearly shut, some six times a second. */
    private val speech = { i: Int -> if (i / 9 % 2 == 0) MouthShape(1f, 0.4f, 0f, 0f) else MouthShape(0.12f, 0.3f, 0f, 0f) }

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
        var before = face.pose.lookX
        repeat(600) {
            face.step(1f / 60f, AgentPresence.Working, null, VoiceMood.Calm, task = task)
            low += face.pose.lookY / 600f
            wide = maxOf(wide, kotlin.math.abs(face.pose.lookX))
            if (kotlin.math.abs(face.pose.lookX - before) > 0.10f) jumps++
            before = face.pose.lookX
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
    fun theHandsAnswerToWhatIsGoingOn() {
        AvatarBody.entries.forEach { body ->
            fun hands(presence: AgentPresence) = moving(body).apply { live(1.6f, presence) }
            val rest = hands(AgentPresence.Idle)
            val shoulder = rest.build.shoulder.y
            assertTrue("$body: at rest they hang", rest.hand().y < shoulder - 0.3f && rest.hand(left = true).y < shoulder - 0.3f)
            val listening = hands(AgentPresence.Listening)
            assertTrue("$body: hands together while it listens", (listening.hand() - listening.hand(left = true)).length < (rest.hand() - rest.hand(left = true)).length * 0.7f)
            assertTrue("$body: chin on the hand", hands(AgentPresence.Thinking).hand().y > rest.hand().y + 0.3f)
            assertTrue("$body: it waves for an answer", hands(AgentPresence.Waiting).hand().y > shoulder)
        }
    }

    @Test
    fun theHandsSpeakWithTheVoice() {
        AvatarBody.entries.forEach { body ->
            fun way(presence: AgentPresence, mouth: (Int) -> MouthShape?): Float {
                val one = moving(body)
                one.live(1f, presence, mouth = mouth)
                var before = one.hand()
                var sum = 0f
                one.live(6f, presence, mouth = mouth) { sum += (one.hand() - before).length; before = one.hand() }
                return sum
            }
            val silent = way(AgentPresence.Listening) { null }
            val talking = way(AgentPresence.Speaking, speech)
            assertTrue("$body: $talking against $silent", talking > silent * 2f)
        }
    }

    @Test
    fun noActJumpsOrPutsAHandThroughTheBody() {
        AvatarBody.entries.forEach { body ->
            val one = moving(body)
            one.live(1f)
            var before = one.hand() to one.hand(left = true)
            var act = AvatarAct.Wave
            fun inside(p: V3, bone: Int, low: V3, high: V3, round: Float): Float {
                val a = one.rig.carried(bone, low)
                val b = one.rig.carried(bone, high)
                val along = (((p - a) dot (b - a)) / ((b - a) dot (b - a)).coerceAtLeast(1e-6f)).coerceIn(0f, 1f)
                return round - (p - a.toward(b, along)).length
            }
            fun look() {
                val now = one.hand() to one.hand(left = true)
                val stride = maxOf((now.first - before.first).length, (now.second - before.second).length)
                assertTrue("$body, $act: a hand moved $stride in one picture", stride < 0.16f)
                before = now
                for (p in listOf(now.first, now.second)) {
                    val deep = maxOf(
                        inside(p, Bone.HEAD, one.build.headLow, one.build.headHigh, one.build.headRound),
                        inside(p, Bone.CHEST, one.build.trunkLow, one.build.trunkHigh, one.build.trunkRound),
                    )
                    assertTrue("$body, $act: a hand is $deep inside", deep < 0.08f)
                }
            }
            for (each in AvatarAct.entries) {
                act = each
                one.perform(each)
                // The next one begins while this one is still going on.
                one.live(each.seconds * 0.7f) { look() }
            }
        }
    }

    @Test
    fun everyActDoesSomethingOfItsOwn() {
        val marks = Landmarks(moving(AvatarBody.Kit).build)
        fun told(act: AvatarAct): String {
            val ask = Ask()
            ask.perform(act, act.seconds * 0.4f, act.seconds, marks, plush = true, beat = 0.5f, turn = 1)
            return listOf(ask.nearPart, ask.near?.at, ask.near?.index, ask.near?.outer, ask.hips, ask.headPitch, ask.headYaw, ask.chestPitch, ask.nearFoot, ask.shake, ask.hop).toString()
        }
        val still = Ask().run { listOf(nearPart, near?.at, near?.index, near?.outer, hips, headPitch, headYaw, chestPitch, nearFoot, shake, hop).toString() }
        val all = AvatarAct.entries.map(::told)
        assertTrue("one of them is empty", still !in all)
        assertEquals(all.size, all.toSet().size)
    }

    /** An ear, a tail and a scarf must neither come off nor fly round, however it is thrown about. */
    @Test
    fun whatSwingsOnABodyStaysOnIt() {
        AvatarBody.entries.forEach { body ->
            val one = moving(body)
            val parents = mapOf(Bone.EAR_TIP to Bone.EAR, Bone.EAR_TIP + 1 to Bone.EAR + 1, Bone.TAIL_MIDDLE to Bone.TAIL, Bone.TAIL_END to Bone.TAIL_MIDDLE, Bone.HANGING to Bone.CHEST, Bone.HANGING + 1 to Bone.CHEST, Bone.LOCK to Bone.HEAD)
            for (act in listOf(AvatarAct.Shake, AvatarAct.Spin, AvatarAct.Cheer, AvatarAct.Dance, AvatarAct.Startle)) {
                one.perform(act)
                one.live(act.seconds) {
                    for ((bone, parent) in parents) {
                        val at = one.build.joints[bone]
                        assertTrue("$body, $act: bone $bone came off", (one.rig.carried(parent, at) - one.rig.carried(bone, at)).length < 1e-3f)
                        assertTrue("$body, $act: its tail is in the floor", one.rig.of(Bone.TAIL_END).place(V3.Zero).y > 0.12f)
                        val turn = one.rig.of(parent).turn(V3(0f, 1f, 0f)) dot one.rig.of(bone).turn(V3(0f, 1f, 0f))
                        assertTrue("$body, $act: bone $bone is bent back on itself", turn > 0.2f)
                    }
                }
            }
        }
    }

    @Test
    fun aFootOnTheFloorStaysWhereItIsPut() {
        val puf = moving(AvatarBody.Puf)
        puf.live(1f, AgentPresence.Speaking, mouth = speech)
        val floor = puf.build.joints[Bone.FOOT].y
        val before = arrayOf(puf.rig.of(Bone.FOOT).place(V3.Zero), puf.rig.of(Bone.FOOT + 2).place(V3.Zero))
        var steps = 0
        fun look() = before.forEachIndexed { side, was ->
            val now = puf.rig.of(Bone.FOOT + side * 2).place(V3.Zero)
            if (now.y < floor + 1e-3f && was.y < floor + 1e-3f) {
                assertTrue("it slid: $was to $now", kotlin.math.hypot(now.x - was.x, now.z - was.z) < 1e-4f)
            } else if (was.y < floor + 1e-3f) {
                steps++
            }
            before[side] = now
        }
        puf.live(14f, AgentPresence.Speaking, mouth = speech) { look() }
        puf.live(6f, AgentPresence.Working, AgentTask.Searching) { look() }
        assertTrue("it takes steps as it turns", steps > 1)
    }

    @Test
    fun turnedByAFingerItLooksBackAndComesRoundByItself() {
        AvatarBody.entries.forEach { body ->
            val one = moving(body)
            one.live(1f)
            repeat(40) {
                one.turn(1.3f / 40f, 1f / 60f)
                one.live(1f / 60f)
            }
            one.live(0.8f)
            assertTrue("$body is turned", one.facing(Bone.HIPS) < 0.45f)
            assertTrue("$body keeps its eyes on the person", one.facing(Bone.HEAD) > one.facing(Bone.HIPS) + 0.3f)
            one.letGo()
            one.live(5f)
            assertTrue("$body is back: ${one.facing(Bone.HIPS)}", one.facing(Bone.HIPS) > 0.93f)
        }
    }

    @Test
    fun leftAloneItNodsOffAndATouchWakesIt() {
        AvatarBody.entries.forEach { body ->
            val one = moving(body)
            one.live(90f)
            assertTrue("$body: ${one.lidLeft}", one.lidLeft < 0.1f && one.lidRight < 0.1f)
            one.touched()
            one.live(0.6f, AgentPresence.Listening)
            assertTrue("$body: ${one.lidLeft}", maxOf(one.lidLeft, one.lidRight) > 0.8f)
        }
    }

    @Test
    fun withAnimationsOffTheBodyStandsStillAndOnlyTheMouthSpeaks() {
        AvatarBody.entries.forEach { body ->
            val one = moving(body)
            one.live(0.1f, still = true)
            val bones = one.rig.bones.copyOf()
            one.live(3f, AgentPresence.Speaking, still = true, mouth = { MouthShape(1f, 0f, 0f, 0f) })
            assertArrayEquals(bones, one.rig.bones, 1e-4f)
            assertTrue(one.mouth.open > 0.9f)
        }
    }

    @Test
    fun aTapPutsACharacterOnAndTheSheetStaysToTryOthers() {
        compose.mainClock.autoAdvance = false
        var chosen by mutableStateOf(AvatarPreset.Nox.storedValue)
        var closed = 0
        compose.setContent {
            AvatarPickerSheet(AgentProfile(id = "a", name = "Ana", avatarPath = chosen), onChoose = { chosen = it }, onPickPhoto = null, onDismiss = { closed++ })
        }
        fun settle() = repeat(8) { compose.mainClock.advanceTimeBy(200); compose.waitForIdle() }
        settle()
        System.getenv("HERMES_SHOTS")?.let { dir ->
            val image = compose.onNodeWithTag("AvatarPickerSheet").captureToImage().asAndroidBitmap()
            java.io.File(dir, "picker.png").outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, it) }
        }
        compose.onNodeWithTag("AvatarPreset_nox").assertIsSelected()
        compose.onNodeWithTag("AvatarFinish_nox").assertIsSelected()
        compose.onNodeWithTag("AvatarFinish_puf").performClick()
        settle()
        assertEquals(AvatarPreset.Puf.storedValue, chosen)
        assertEquals("it stays open to look at it", 0, closed)
        compose.onNodeWithTag("AvatarPreset_puf").assertIsSelected()
        compose.onNodeWithTag("AvatarPreset_volt").performClick()
        settle()
        assertEquals(AvatarPreset.Volt.storedValue, chosen)
        compose.onNodeWithTag("AvatarPreset_volt").assertIsSelected()
        compose.onNodeWithTag("AvatarPreset_kit").performClick()
        settle()
        assertEquals(AvatarPreset.Kit.storedValue, chosen)
        compose.onNodeWithTag("AvatarFinish_kit").assertIsSelected()
        assertEquals(0, closed)
    }
}
