package com.mobilefork.hermesagent.ui.agents

import com.mobilefork.hermesagent.voice.MouthShape
import com.mobilefork.hermesagent.voice.VoiceMood
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Moves a whole body the way a living one moves. The [FacePuppet] says what the character feels and where it
 * looks; from that the body follows: the head turns after the eyes, the chest after the head and the feet
 * last, with a step when the turn is large. Its weight goes from one foot to the other, its hands speak with
 * the voice and do its work, and whatever is soft on it, ears, belly, fur, comes after. Turned by the person's
 * finger, it keeps looking at them and steps back round by itself.
 */
internal class AvatarMotion(val build: AvatarBuild, seed: Int = 1) {
    val face = FacePuppet(seed)
    val rig = AvatarRig(build)

    /** What the renderer needs besides the bones. */
    val flow = FloatArray(Bone.COUNT * 3)
    var breath = 0f
        private set
    var belly = V3.Zero
        private set

    /** Where the eyes are turned inside the head, -1..1 each way. */
    var gazeX = 0f
        private set
    var gazeY = 0f
        private set

    /** The face with what the present act adds to it. */
    var joy = 0f
        private set
    var smile = 0f
        private set
    var brow = 0f
        private set
    var browTilt = 0f
        private set
    var lidLeft = 1f
        private set
    var lidRight = 1f
        private set
    var mouth = MouthShape.Closed
        private set

    private val random = Random(seed * 31 + 7)
    private val phase = (seed and 0xFF) * 0.53f
    private val body = BodyPose(build)
    private val marks = Landmarks(build)
    private var time = 0f

    /** An act under way. [side] is 1 when the right hand leads. */
    private class Going(val act: AvatarAct, val length: Float, val side: Float) {
        var age = 0f
    }

    private val going = ArrayList<Going>()
    private var nextIn = 4f + random.nextFloat() * 4f
    private var lastSide = 1f
    private val lately = ArrayList<AvatarAct>()
    private var before = AgentPresence.Idle
    private var setbacksBefore = 0
    private var drowsy = 0f

    // Turned by a finger: how fast, and whether it is still held.
    private var held = false
    private var spin = 0f
    private var turnedAway = 0f
    private var letGoFor = 9f

    private val heading = Spring(26f, 0.92f)
    private val hipsX = Spring(30f, 0.80f)
    private val hipsY = Spring(150f, 0.62f)
    private val hipsZ = Spring(40f, 0.85f)
    private val hipYaw = Spring(38f, 0.85f)
    private val hipPitch = Spring(48f, 0.80f)
    private val hipRoll = Spring(34f, 0.78f)
    private val chestYaw = Spring(34f, 0.85f)
    private val chestPitch = Spring(62f, 0.75f)
    private val chestRoll = Spring(40f, 0.75f)
    private val headYaw = Spring(64f, 0.88f)
    private val headPitch = Spring(88f, 0.80f)
    private val headRoll = Spring(46f, 0.80f)
    private val shrug = Spring(80f, 0.75f)
    private val eyeX = Spring(1_500f)
    private val eyeY = Spring(1_500f)
    private val rightArm = ArmSpring(build)
    private val leftArm = ArmSpring(build)
    private val soft = Triple(Spring(150f, 0.24f), Spring(170f, 0.24f), Spring(150f, 0.24f))
    private val ears = Array(4) { Spring(190f, 0.30f) }
    private val tail = Array(2) { Spring(if (build.plush) 120f else 210f, 0.20f) }
    private val earTips = Array(4) { Spring(105f, 0.20f) }
    private val tailRest = Array(4) { Spring(if (it < 2) 62f else 40f, 0.24f) }
    private val lock = Array(2) { Spring(95f, 0.18f) }
    private val hanging = Array(4) { Spring(58f, 0.14f) }
    private val longTail = build.plush && (build.joints[Bone.TAIL_END] - build.joints[Bone.TAIL]).length > 0.3f
    private var chestBefore: V3? = null
    private var headBefore: Frame? = null
    private var hipsBefore: V3? = null
    private var flickIn = 2f + random.nextFloat() * 4f
    private var flick = 0f
    private var flickSide = 0
    private val probesBefore = arrayOfNulls<V3>(Bone.COUNT)

    // On which foot it stands, and the step it is taking.
    private var weight = if (random.nextBoolean()) 1f else -1f
    private var weightIn = 2f + random.nextFloat() * 3f
    private var stepping = -1
    private var stepAge = 0f
    private var stepFrom = V3.Zero
    private var stepYaw = 0f
    private var standing = 0f

    /** Where each foot is put down; an act may lift it from there for a while. */
    private val planted = arrayOf(build.joints[Bone.FOOT], build.joints[Bone.FOOT + 2])

    /** What it does when nobody asks anything of it, in turn. */
    private val pastimes = listOf(AvatarAct.LookAround, AvatarAct.Stretch, AvatarAct.Scratch, AvatarAct.Hum, AvatarAct.Pat, AvatarAct.Peek,
        AvatarAct.Folded, AvatarAct.RubHands, AvatarAct.Dance, AvatarAct.Yawn, AvatarAct.RubEyes, AvatarAct.Shake, AvatarAct.Proud, AvatarAct.Sigh) +
        if (build.plush) listOf(AvatarAct.Tiptoe, AvatarAct.Balance, AvatarAct.Kick) else emptyList()

    init {
        rest()
        rig.solve(body)
    }

    /** Asks it to do something now. */
    fun perform(act: AvatarAct, side: Float = if (act == AvatarAct.Wave) 1f else -lastSide) {
        going.lastOrNull()?.let { if (it.act == act && it.age < it.length * 0.6f) return }
        // What it was doing is let go of from where it is.
        going.forEach { it.age = maxOf(it.age, it.length - 0.45f) }
        if (going.size > 2) going.removeAt(0)
        going += Going(act, act.seconds, side)
        lastSide = side
        lately.remove(act)
        lately.add(act)
        if (lately.size > 5) lately.removeAt(0)
    }

    /** One of [acts], and none it has only just done if there is another. */
    private fun fresh(acts: List<AvatarAct>): AvatarAct = acts.filter { it !in lately }.ifEmpty { acts }.random(random)

    /** Raises a hand to the person: at the start of a conversation. */
    fun greet() {
        perform(AvatarAct.Wave)
        face.gladden(0.8f)
    }

    /** Touched: it reacts, each time a little differently. */
    fun touched() {
        val ways = listOf(AvatarAct.Startle, AvatarAct.Laugh, AvatarAct.Wave, AvatarAct.Hug, AvatarAct.ThumbsUp, AvatarAct.Spin, AvatarAct.Bow,
            AvatarAct.HighFive, AvatarAct.HeartHands, AvatarAct.Kiss, AvatarAct.Peace, AvatarAct.Salute, AvatarAct.Shake, AvatarAct.Dance)
        perform(if (drowsy > 0.5f) AvatarAct.Startle else fresh(ways))
        face.gladden(0.6f)
    }

    /** Turned by a finger, by [angle]. */
    fun turn(angle: Float, dt: Float) {
        held = true
        turnedAway += angle
        spin = if (dt > 0f) spin * 0.6f + angle / dt * 0.4f else 0f
    }

    fun letGo() {
        if (!held) return
        held = false
        letGoFor = 0f
        spin = spin.coerceIn(-9f, 9f)
    }

    private fun rest() {
        planted[0] = build.joints[Bone.FOOT]
        planted[1] = build.joints[Bone.FOOT + 2]
        body.leftFoot.at = build.joints[Bone.FOOT]
        body.rightFoot.at = build.joints[Bone.FOOT + 2]
        body.leftFoot.yaw = -TOES_OUT
        body.rightFoot.yaw = TOES_OUT
        val hanging = ArmPose(marks.free(0.30f, -0.90f, 0.14f))
        body.left = hanging
        body.right = hanging
        leftArm.start(hanging)
        rightArm.start(hanging)
        // Turned a little aside and looking at the person: at ease, not on parade.
        body.heading = 0.16f
        body.headYaw = -0.18f
        body.headRoll = -0.04f
    }

    /** Moves on by [dt] seconds; the rest as in [FacePuppet.step]. */
    fun step(
        dt: Float,
        presence: AgentPresence,
        mouth: MouthShape?,
        mood: VoiceMood,
        listening: Float = 0f,
        still: Boolean = false,
        task: AgentTask = AgentTask.General,
        setbacks: Int = 0,
    ) {
        val step = dt.coerceIn(0f, 0.05f)
        face.step(step, presence, mouth, mood, listening, still, task, setbacks)
        val pose = face.pose
        this.mouth = pose.mouth
        if (still) {
            rest()
            rig.solve(body)
            gazeX = 0f
            gazeY = 0f
            wear(Ask())
            return
        }
        time += step
        val act = if (mouth != null) AgentPresence.Speaking else presence
        choose(act, mood, setbacks, step)
        val ask = asked()
        val t = time + phase
        sleepiness(act, step)

        // Which way it faces. A finger turns it; let go, it turns on for a moment and then comes back to the person.
        if (held) {
            letGoFor = 0f
        } else if (turnedAway != 0f || spin != 0f) {
            letGoFor += step
            turnedAway += spin * step
            spin *= 1f - ease(3.2f, step)
            if (letGoFor > 0.9f) {
                turnedAway = nearest(turnedAway)
                turnedAway *= 1f - ease(1.7f * glide((letGoFor - 0.9f) / 0.8f), step)
                if (abs(turnedAway) < 0.01f) turnedAway = 0f
            }
        }
        val bearing = bearing(act, task, t) + ask.heading
        val spinning = going.any { it.act == AvatarAct.Spin }
        body.heading = (if (spinning) heading.jump(bearing) else heading.to(bearing, step)) + turnedAway

        stance(act, t, step, ask)
        val nod = pose.pitch
        val drowse = 0.34f * drowsy

        // Trunk: it leans to what it cares about, and each part gives a little against the one below.
        val lean = pose.lean * 0.055f
        val yawToPerson = pose.yaw * 1.25f + ask.headYaw
        val facing = nearest(body.heading)
        val back = lookBack(facing)
        body.hipYaw = hipYaw.to(0.07f * weight + ask.hipYaw + 0.12f * back, step)
        body.hipPitch = hipPitch.to(lean * 0.5f + ask.hipPitch + 0.10f * drowsy, step)
        body.chestYaw = chestYaw.to(0.26f * (yawToPerson + back) + ask.chestYaw - 0.05f * weight, step)
        body.chestPitch = chestPitch.to(lean + 0.05f * face.accent + ask.chestPitch + 0.25f * drowse, step)
        body.chestRoll = chestRoll.to(0.055f * weight + 0.3f * pose.roll + ask.chestRoll, step)
        body.headYaw = headYaw.to((yawToPerson + back - body.chestYaw - body.hipYaw).coerceIn(-1.05f, 1.05f), step)
        body.headPitch = headPitch.to(nod * 1.15f + ask.headPitch - (body.hipPitch + body.chestPitch) * 0.72f + drowse, step)
        body.headRoll = headRoll.to(pose.roll * 1.15f + ask.headRoll - (body.hipRoll + body.chestRoll) * 0.6f, step)
        val lungs = sin(t * (if (drowsy > 0.5f) 1.0f else 1.65f))
        breath = 0.5f + 0.5f * lungs
        body.shrug = shrug.to(ask.shrug + 0.06f * breath + 0.12f * face.glad, step)

        arms(act, task, t, step, ask)
        // A shake is quicker than anything with weight can be asked to go, so it comes on top.
        body.headRoll += ask.shake.x
        body.chestRoll += ask.shake.y
        body.hipRoll += ask.shake.z
        rig.solve(body)
        eyes(ask, step)
        softness(ask, step)
        // The soft parts are carried by what the hard ones have just done.
        rig.solve(body)
        wear(ask)
    }

    /** The nearest way of saying the same turn. */
    private fun nearest(angle: Float): Float {
        val whole = 2f * PI.toFloat()
        return angle - whole * kotlin.math.round(angle / whole)
    }

    /** How far the head and chest go back to the person when the body faces elsewhere; with its back to them it gives up. */
    private fun lookBack(facing: Float): Float = -facing * (1f - glide((abs(facing) - 1.75f) / 0.75f))

    /** Which way the body stands to its task: to the person in a conversation, half aside at its work. */
    private fun bearing(act: AgentPresence, task: AgentTask, t: Float): Float = when (act) {
        AgentPresence.Speaking -> 0.17f * posture
        AgentPresence.Thinking -> 0.30f
        AgentPresence.Writing -> 0.24f
        AgentPresence.Working -> when (task) {
            AgentTask.Searching -> 0.45f * sin(t * 0.9f)
            AgentTask.Typing, AgentTask.Phone -> 0.36f
            AgentTask.Reading -> 0.28f
            else -> -0.24f
        }
        else -> 0.05f * sin(t * 0.31f)
    }

    private var posture = 1f
    private var phrasesBefore = 0

    /** Feet, weight and height. */
    private fun stance(act: AgentPresence, t: Float, step: Float, ask: Ask) {
        val speaking = act == AgentPresence.Speaking
        weightIn -= step
        if (face.phrases != phrasesBefore) {
            // A new phrase, a new way of standing.
            phrasesBefore = face.phrases
            if (random.nextFloat() < 0.55f) weightIn = 0f
        }
        if (weightIn <= 0f && stepping < 0) {
            weight = -(if (weight < 0f) -1f else 1f) * (0.55f + 0.45f * random.nextFloat())
            posture = if (random.nextFloat() < 0.75f) weight else -weight
            weightIn = if (speaking) 1.6f + random.nextFloat() * 2.6f else 3.5f + random.nextFloat() * 4.5f
        }
        body.hop = ask.hop
        if (!build.plush) {
            // It hangs in the air: a slow drift, and it leans into wherever it goes.
            body.hop += 0.030f * sin(t * 1.35f) + 0.012f * sin(t * 2.3f)
            body.x = 0.020f * sin(t * 0.47f)
            val sway = 0.035f * weight + ask.hips.x
            val now = hipsX.to(sway, step)
            body.hipRoll = hipRoll.to(-(sway - now) * 3.2f + 0.018f * sin(t * 0.9f) + ask.hipRoll, step)
            body.hips = V3(now, hipsY.to(ask.hips.y + 0.03f * face.accent * 0.4f, step), hipsZ.to(ask.hips.z, step))
            return
        }
        val lively = if (speaking) 1f else 0.8f
        val sway = 0.052f * weight * lively + 0.006f * sin(t * 0.9f) + ask.hips.x
        val dip = -0.012f * abs(weight) - 0.016f * face.accent + ask.hips.y - 0.02f * drowsy
        body.hips = V3(hipsX.to(sway, step), hipsY.to(dip, step), hipsZ.to(ask.hips.z, step))
        body.hipRoll = hipRoll.to(-0.048f * weight * lively + ask.hipRoll, step)
        feet(step, airborne = ask.hop > 0.012f || held || abs(spin) > 0.6f, ask)
    }

    /** Each foot stays where it stands until the body has turned too far away from it; then it takes a step. */
    private fun feet(step: Float, airborne: Boolean, ask: Ask) {
        val turn = Frame.turned(body.heading)
        fun home(side: Int): V3 = turn.place(build.joints[Bone.FOOT + side * 2])
        fun toes(side: Int) = body.heading + if (side == 0) -TOES_OUT else TOES_OUT
        val feet = arrayOf(body.leftFoot, body.rightFoot)
        if (airborne) {
            stepping = -1
            feet.forEachIndexed { side, foot ->
                planted[side] = home(side)
                foot.at = planted[side] + V3(0f, body.hop, 0f)
                foot.toes = 0f
                foot.yaw = toes(side)
                foot.pitch = (body.hop * 2.4f).coerceIn(0f, 0.5f)
            }
            return
        }
        val lifted = ask.nearFoot.y > 0f || ask.farFoot.y > 0f || ask.heels > 0f
        if (stepping < 0 && !lifted) {
            val off = feet.mapIndexed { side, foot -> abs(foot.yaw - toes(side)) + (planted[side] - home(side)).length * 2.2f }
            standing = if (off.max() > 0.12f) standing + step else 0f
            val side = if (off[0] > off[1]) 0 else 1
            if (off[side] > 0.42f || (standing > 0.9f && off[side] > 0.12f)) {
                stepping = side
                stepAge = 0f
                stepFrom = planted[side]
                stepYaw = feet[side].yaw
                weight = if (side == 0) 0.9f else -0.9f
                weightIn = maxOf(weightIn, 0.8f)
            }
        }
        feet.forEachIndexed { side, foot ->
            if (side == stepping) {
                stepAge += step / STEP_SECONDS
                val on = glide(stepAge)
                val arc = sin(stepAge.coerceIn(0f, 1f) * PI.toFloat())
                planted[side] = stepFrom.toward(home(side), on)
                foot.at = planted[side] + V3(0f, 0.075f * arc, 0f)
                foot.yaw = stepYaw + (toes(side) - stepYaw) * on
                foot.pitch = 0.42f * arc * (1f - stepAge.coerceIn(0f, 1f))
                if (stepAge >= 1f) {
                    stepping = -1
                    foot.at = planted[side]
                    foot.pitch = 0f
                }
                foot.toes = 0f
            } else {
                // The leg that carries less now and then gives its toes a stretch.
                val out = if (side == 0) ask.farFoot else ask.nearFoot
                val heel = (if (side == 1) ask.nearHeel else ask.farHeel) + 0.55f * ask.heels
                foot.at = planted[side] + turn.turn(V3(if (side == 0) -out.x else out.x, out.y, out.z)) + V3(0f, 0.19f * sin(0.55f * ask.heels), 0f)
                foot.pitch = heel
                foot.toes = (if (side == 1) ask.nearToes else ask.farToes) + 0.30f * flick * (if (side == flickSide && weight * (side - 0.5f) < 0f) 1f else 0f)
            }
        }
    }

    /** What the arms do by themselves at each kind of work, before any act takes them. */
    private fun arms(act: AgentPresence, task: AgentTask, t: Float, step: Float, ask: Ask) {
        val m = marks
        val lag = -body.hips.x * 0.9f
        fun hang(side: Float) = ArmPose(m.free(0.30f + lag * side, -0.90f, 0.14f + 0.02f * sin(t * 0.8f + side)), index = 0.25f, fingers = 0.34f)
        var right = hang(1f)
        var left = hang(-1f)
        val down = V3(0f, -1f, 0.1f)
        val toBody = V3(0f, 0f, -1f)
        when (act) {
            AgentPresence.Idle -> Unit
            AgentPresence.Speaking -> {
                // Ready in front of it, moving a little with every stress.
                val beat = 0.10f * face.accent
                right = ArmPose(m.free(0.16f, -0.60f - beat, 0.60f), palm = V3(-0.9f, 0.4f, 0f), index = 0.15f, fingers = 0.28f)
                left = ArmPose(m.free(0.16f, -0.62f + beat, 0.58f), palm = V3(-0.9f, 0.4f, 0f), index = 0.15f, fingers = 0.28f)
            }
            AgentPresence.Listening -> {
                // One hand in the other, as someone who has time.
                right = ArmPose(m.belly + V3(-0.03f, 0.03f, 0.03f), elbow = V3(0.9f, -0.7f, -0.2f), palm = toBody, index = 0.2f, fingers = 0.3f)
                left = ArmPose(m.belly + V3(-0.02f, -0.02f, 0f), elbow = V3(0.9f, -0.7f, -0.2f), palm = toBody, index = 0.2f, fingers = 0.3f)
            }
            AgentPresence.Waiting -> {
                val wave = sin(t * 8f) * glide(sin(t * 0.9f))
                right = ArmPose(m.free(0.44f + 0.08f * wave, 0.52f, 0.42f), elbow = V3(0.5f, -0.9f, 0f), palm = V3(0f, 0.1f, 1f), index = 0.03f, fingers = 0.05f, thumb = -0.4f)
            }
            AgentPresence.Thinking -> {
                right = ArmPose(m.chin + V3(0f, 0.008f * sin(t * 4.2f), 0f), onHead = 0.85f, elbow = V3(0.4f, -1f, 0.2f), palm = V3(-0.35f, 0.75f, -0.6f), index = 0.12f + 0.14f * glide(sin(t * 4.2f)), fingers = 0.75f, thumb = -0.3f)
                left = ArmPose(m.elbowUnder, elbow = V3(1f, -0.6f, 0f), palm = V3(0f, 0.5f, -1f), index = 0.25f, fingers = 0.3f)
            }
            AgentPresence.Writing -> {
                // A line in the air, back, and the next one.
                val line = (t * 0.62f) % 1f
                val x = if (line < 0.8f) line / 0.8f else 1f - (line - 0.8f) / 0.2f
                right = ArmPose(m.free(-0.34f + 0.42f * x, -0.34f + 0.035f * sin(t * 23f), 0.76f), elbow = V3(0.7f, -0.8f, -0.2f), palm = down, flex = 0.2f, index = 0.12f, fingers = 0.7f, thumb = 0.3f)
                left = ArmPose(m.free(-0.10f, -0.52f, 0.66f), palm = V3(-0.2f, 1f, -0.1f), flex = -0.1f, index = 0.1f, fingers = 0.16f, thumb = -0.3f)
            }
            AgentPresence.Working -> when (task) {
                AgentTask.Typing -> {
                    val a = keyStroke(t, 0f)
                    val b = keyStroke(t, 0.5f)
                    right = ArmPose(m.free(-0.02f + 0.10f * sin(t * 1.7f), -0.42f - 0.07f * a, 0.72f), elbow = V3(0.8f, -0.6f, -0.4f), palm = down, flex = -0.15f, index = 0.2f + 0.25f * a, fingers = 0.32f)
                    left = ArmPose(m.free(-0.02f + 0.10f * sin(t * 1.3f), -0.42f - 0.07f * b, 0.72f), elbow = V3(0.8f, -0.6f, -0.4f), palm = down, flex = -0.15f, index = 0.32f, fingers = 0.2f + 0.25f * b)
                }
                AgentTask.Phone -> {
                    val tap = glide(sin(t * 7f))
                    left = ArmPose(m.free(-0.26f, -0.20f, 0.66f), elbow = V3(0.8f, -0.8f, -0.2f), palm = V3(-0.2f, 0.8f, -0.7f), index = 0.4f, fingers = 0.45f, thumb = 0.2f)
                    right = ArmPose(m.free(-0.34f, -0.12f - 0.05f * tap, 0.78f), elbow = V3(0.9f, -0.5f, -0.1f), palm = down, flex = 0.15f, index = 0.04f, fingers = 0.85f, thumb = 0.5f)
                }
                AgentTask.Searching -> {
                    // A hand at its brow, to see further.
                    right = ArmPose(m.temple + V3(-0.03f, 0.04f, 0.06f), onHead = 1f, elbow = V3(1f, -0.4f, 0f), palm = V3(-0.4f, -0.9f, 0f), index = 0.04f, fingers = 0.06f, thumb = 0.2f)
                    left = ArmPose(m.free(0.22f, -0.86f, 0.10f), elbow = V3(1f, -0.2f, -0.4f), palm = toBody)
                }
                AgentTask.Reading -> {
                    // Holding a page; one finger goes along the lines.
                    val line = (t * 0.55f) % 1f
                    left = ArmPose(m.free(-0.14f, -0.40f, 0.66f), palm = V3(-0.3f, 0.9f, -0.4f), flex = -0.1f, index = 0.15f, fingers = 0.2f, thumb = -0.2f)
                    right = ArmPose(m.free(-0.40f + 0.30f * line, -0.30f, 0.76f), elbow = V3(0.8f, -0.8f, -0.1f), palm = down, flex = 0.1f, index = 0.02f, fingers = 0.8f, thumb = 0.4f)
                }
                AgentTask.Recalling -> {
                    // A finger taps the side of its head.
                    val tap = glide(sin(t * 6.4f) * 1.6f - 0.4f)
                    right = ArmPose(m.temple + V3(0.05f * (1f - tap), 0f, 0f), onHead = 1f, elbow = V3(1f, -0.6f, 0f), palm = V3(-1f, 0f, 0f), index = 0.05f, fingers = 0.9f, thumb = 0.5f)
                    left = ArmPose(m.elbowUnder, elbow = V3(1f, -0.6f, 0f), palm = toBody)
                }
                AgentTask.Planning -> {
                    // Point after point, set down one under the other.
                    val point = (t * 0.55f) % 1f
                    val row = (t * 0.55f).toInt() % 3
                    val set = keys(point, 0f, 0f, 0.35f, 1f, 0.75f, 1f, 1f, 0f)
                    right = ArmPose(m.free(0.10f, 0.12f - 0.22f * row, 0.62f + 0.16f * set), elbow = V3(0.7f, -0.8f, -0.1f), palm = V3(-0.6f, -0.3f, 0.6f), index = 0.02f, fingers = 0.88f, thumb = 0.5f)
                    left = ArmPose(m.free(0f, -0.52f, 0.62f), palm = V3(-0.2f, 1f, 0f), index = 0.12f, fingers = 0.2f)
                }
                AgentTask.General -> {
                    // Something small being put together between its hands.
                    val a = t * 4.6f
                    right = ArmPose(m.free(-0.34f + 0.05f * cos(a), -0.30f + 0.08f * sin(a), 0.70f), elbow = V3(1f, -0.6f, -0.2f), palm = V3(-0.8f, -0.4f, -0.2f), index = 0.35f, fingers = 0.45f, thumb = 0.3f)
                    left = ArmPose(m.free(-0.34f - 0.05f * cos(a), -0.30f - 0.08f * sin(a), 0.68f), elbow = V3(1f, -0.6f, -0.2f), palm = V3(-0.8f, 0.4f, -0.2f), index = 0.35f, fingers = 0.45f, thumb = 0.3f)
                }
            }
        }
        // The gladness of a finished task lifts them, a failed step lets them hang.
        ask.near?.let { right = right.toward(it, ask.nearPart) }
        ask.far?.let { left = left.toward(it, ask.farPart) }
        body.right = rightArm.to(right.alive(t), step, ask.quick)
        body.left = leftArm.to(left.alive(t + 2.3f), step, ask.quick)
    }

    /** Fingers are never quite still: each goes its own slow way by a little, more when the hand is at ease. */
    private fun ArmPose.alive(t: Float): ArmPose {
        fun ease(curl: Float, at: Float) = curl + 0.055f * sin(at) * (4f * curl * (1f - curl)).coerceIn(0.15f, 1f)
        return ArmPose(this.at, onHead, elbow, palm, flex + 0.03f * sin(t * 0.9f), ease(index, t * 1.15f), ease(fingers, t * 1.15f - 0.7f), thumb + 0.04f * sin(t * 0.8f), ease(outer, t * 1.15f - 1.4f))
    }

    /** One finger after another on the keys, with short rests between words. */
    private fun keyStroke(t: Float, shift: Float): Float {
        val word = sin(t * 1.9f + 1f) > -0.75f
        return if (word) glide(sin((t * 3.1f + shift) * 2f * PI.toFloat())) else 0f
    }

    /** The acts under way, added together, each on its own side. */
    private fun asked(): Ask {
        val sum = Ask()
        for (one in going) {
            val ask = Ask()
            ask.perform(one.act, one.age, one.length, marks, build.plush, face.accent, face.beats)
            val s = one.side
            val nearRight = s > 0f
            fun blend(pose: ArmPose?, part: Float, right: Boolean) {
                if (pose == null || part <= 0f) return
                // The later act has the arm as far as it has begun; before that the earlier one keeps it.
                val had = if (right) sum.near else sum.far
                val hadPart = if (right) sum.nearPart else sum.farPart
                val now = if (had == null || hadPart <= 0f) pose else had.toward(pose, part / (part + hadPart * (1f - part)).coerceAtLeast(1e-4f))
                val whole = part + hadPart * (1f - part)
                if (right) { sum.near = now; sum.nearPart = whole } else { sum.far = now; sum.farPart = whole }
            }
            blend(ask.near, ask.nearPart, nearRight)
            blend(ask.far, ask.farPart, !nearRight)
            sum.hop = maxOf(sum.hop, ask.hop)
            sum.heading += ask.heading * s
            sum.hips += V3(ask.hips.x * s, ask.hips.y, ask.hips.z)
            sum.hipYaw += ask.hipYaw * s
            sum.hipRoll += ask.hipRoll * s
            sum.hipPitch += ask.hipPitch
            sum.chestYaw += ask.chestYaw * s
            sum.chestPitch += ask.chestPitch
            sum.chestRoll += ask.chestRoll * s
            sum.headYaw += ask.headYaw * s
            sum.headPitch += ask.headPitch
            sum.headRoll += ask.headRoll * s
            sum.shrug += ask.shrug
            // Near is the right foot here, as it is the right hand.
            sum.nearFoot += if (nearRight) ask.nearFoot else ask.farFoot
            sum.farFoot += if (nearRight) ask.farFoot else ask.nearFoot
            if (nearRight) { sum.nearHeel += ask.nearHeel; sum.nearToes += ask.nearToes } else { sum.farHeel += ask.nearHeel; sum.farToes += ask.nearToes }
            sum.heels = maxOf(sum.heels, ask.heels)
            sum.shake += ask.shake
            sum.pucker = maxOf(sum.pucker, ask.pucker)
            sum.joy = maxOf(sum.joy, ask.joy)
            sum.smile += ask.smile
            sum.brow += ask.brow
            sum.browTilt += ask.browTilt
            sum.lids *= ask.lids
            sum.open = maxOf(sum.open, ask.open)
            if (ask.away > sum.away) {
                sum.away = ask.away
                sum.lookX = ask.lookX * s
                sum.lookY = ask.lookY
            }
            sum.quick = sum.quick || ask.quick
        }
        return sum
    }

    /** What it does next. Words bring their gestures; with nothing to do it finds something, now and then. */
    private fun choose(act: AgentPresence, mood: VoiceMood, setbacks: Int, step: Float) {
        going.forEach { it.age += step }
        going.removeAll { it.age >= it.length }
        nextIn -= step
        val working = act == AgentPresence.Thinking || act == AgentPresence.Working || act == AgentPresence.Writing
        val wasWorking = before == AgentPresence.Thinking || before == AgentPresence.Working || before == AgentPresence.Writing
        if (setbacks > setbacksBefore) {
            perform(fresh(listOf(AvatarAct.Droop, AvatarAct.Facepalm, AvatarAct.Sigh)))
        } else if (wasWorking && act == AgentPresence.Idle) {
            val pick = random.nextFloat()
            perform(if (setbacks > 0) AvatarAct.ThumbsUp else if (pick < 0.25f) AvatarAct.Cheer else fresh(listOf(AvatarAct.Spin, AvatarAct.ThumbsUp, AvatarAct.Clap, AvatarAct.FistPump, AvatarAct.Proud, AvatarAct.HighFive, AvatarAct.Dance, AvatarAct.Fine)))
        } else if (act != before) {
            nextIn = if (act == AgentPresence.Speaking) 0.1f else 1.8f + random.nextFloat() * 3f
            // A pastime ends when there is something to do.
            going.forEach { if (it.act in pastimes) it.age = maxOf(it.age, it.length - 0.4f) }
        }
        before = act
        setbacksBefore = setbacks
        if (nextIn > 0f) return
        if (going.any { it.age < it.length * 0.72f }) return
        when {
            act == AgentPresence.Speaking -> if (face.accent > 0.3f) {
                val pick = random.nextFloat()
                fun some(vararg acts: AvatarAct) = fresh(acts.asList())
                perform(
                    when {
                        mood.joy > 0.6f && pick < 0.45f -> some(AvatarAct.Clap, AvatarAct.Open, AvatarAct.ThumbsUp, AvatarAct.Fine, AvatarAct.HeartHands, AvatarAct.FistPump)
                        mood.concern > 0.4f && pick < 0.75f -> some(AvatarAct.Heart, AvatarAct.Together, AvatarAct.No, AvatarAct.Nod)
                        mood.curious > 0.4f && pick < 0.65f -> some(AvatarAct.Shrug, AvatarAct.Weigh, AvatarAct.OneHand, AvatarAct.Little)
                        else -> some(AvatarAct.Open, AvatarAct.OneHand, AvatarAct.Explain, AvatarAct.Weigh, AvatarAct.Point, AvatarAct.Together, AvatarAct.Heart,
                            AvatarAct.Count, AvatarAct.Size, AvatarAct.Chop, AvatarAct.Little, AvatarAct.Nod, AvatarAct.Whisper)
                    },
                )
                nextIn = 1.2f + random.nextFloat() * 1.3f
            }
            act == AgentPresence.Listening -> {
                perform(if (face.heard > 0.2f && random.nextFloat() < 0.6f) fresh(listOf(AvatarAct.Ear, AvatarAct.Nod, AvatarAct.Nod)) else AvatarAct.Chin)
                nextIn = 7f + random.nextFloat() * 6f
            }
            act == AgentPresence.Idle && drowsy < 0.2f -> {
                perform(fresh(pastimes))
                nextIn = 8f + random.nextFloat() * 8f
            }
            working -> nextIn = 3f
        }
    }

    /** Left alone for long, it nods off; anything that happens wakes it. */
    private fun sleepiness(act: AgentPresence, step: Float) {
        alone = if (act == AgentPresence.Idle && !held) alone + step else 0f
        val asleep = alone > NODS_OFF_AFTER
        if (!asleep && drowsy > 0.6f) perform(AvatarAct.Startle)
        drowsy += ((if (asleep) 1f else 0f) - drowsy) * ease(if (asleep) 0.5f else 6f, step)
    }

    private var alone = 0f

    /** The eyes stay on what they look at while the head moves under them. */
    private fun eyes(ask: Ask, step: Float) {
        val lookX = face.pose.lookX * (1f - ask.away) + ask.lookX * ask.away
        val lookY = face.pose.lookY * (1f - ask.away) + ask.lookY * ask.away
        // Straight at the viewer is no turn at all; a glance goes about thirty degrees.
        val aim = Frame.turned(lookX * 0.55f, lookY * 0.40f).turn(V3(0f, 0f, 1f))
        val inside = rig.of(Bone.HEAD).into(aim)
        val seen = glide((inside.z + 0.15f) / 0.5f)
        val yaw = kotlin.math.atan2(inside.x, maxOf(inside.z, 0.2f))
        val pitch = kotlin.math.atan2(-inside.y, maxOf(inside.z, 0.2f))
        gazeX = eyeX.to((yaw / 0.42f).coerceIn(-1f, 1f) * seen, step)
        gazeY = eyeY.to((pitch / 0.36f).coerceIn(-1f, 1f) * seen, step)
    }

    /** What hangs and swings: ears, tail or aerial, belly and the ends of the fur. */
    private fun softness(ask: Ask, step: Float) {
        if (step <= 0f) return
        val head = rig.of(Bone.HEAD)
        val was = headBefore ?: head
        headBefore = head
        // How fast the top of the head goes, seen from the head itself.
        val top = V3(0f, 0.75f, 0f)
        val rush = head.into((head.place(top) - was.place(top)) * (1f / step))
        flickIn -= step
        if (flickIn <= 0f) {
            flick = 1f
            flickSide = random.nextInt(2)
            flickIn = 2.5f + random.nextFloat() * 6f
        }
        flick *= 1f - ease(9f, step)
        if (build.plush) {
            val perk = 0.16f * face.heard + 0.10f * ask.brow - 0.35f * face.sorry - 0.25f * drowsy
            for (side in 0..1) {
                val out = if (side == 0) -1f else 1f
                val twitch = if (side == flickSide) flick * sin(flick * 14f) * 0.35f else 0f
                val back = ears[side * 2].to((rush.z * 0.16f - rush.y * 0.10f).coerceIn(-0.6f, 0.6f) - perk + twitch, step)
                val tip = ears[side * 2 + 1].to((rush.x * out * 0.16f + rush.y * 0.12f).coerceIn(-0.6f, 0.6f), step)
                // The upper half comes after the lower one, and goes further.
                val further = V3(
                    earTips[side * 2].to((rush.z * 0.20f - rush.y * 0.10f).coerceIn(-0.7f, 0.7f) + back * 0.55f - 0.10f * perk + 0.6f * twitch, step),
                    earTips[side * 2 + 1].to((rush.x * out * 0.20f + rush.y * 0.10f).coerceIn(-0.6f, 0.6f) + tip * 0.5f, step),
                    0f,
                )
                if (side == 0) { body.leftEar = V3(back, tip, 0f); body.leftEarTip = further } else { body.rightEar = V3(back, tip, 0f); body.rightEarTip = further }
            }
        }
        // A long tail is never idle: it thinks aloud, slowly, and beats when its owner is glad.
        val glad = maxOf(ask.joy, face.glad)
        fun beat(late: Float) = when {
            longTail -> 0.30f * glad * sin(time * 9.5f - late) + (0.13f + 0.05f * sin(time * 0.37f)) * (1f - 0.7f * drowsy) * sin(time * 1.25f + phase - late)
            build.plush -> 0.45f * glad * sin(time * 15f - late)
            else -> 0f
        }
        // It sweeps more than it tips, for tipped far enough it would go through the floor.
        val tips = if (longTail) 0.45f else 1f
        val wag = beat(0f) * tips
        val carried = if (build.plush) rig.of(Bone.HIPS).into((rig.of(Bone.HIPS).place(V3.Zero) - (hipsBefore ?: rig.of(Bone.HIPS).place(V3.Zero))) * (1f / step)) else rush
        body.tail = V3(tail[0].to((carried.z * 0.30f).coerceIn(-0.7f, 0.7f), step), if (longTail) beat(0f) else 0f, tail[1].to((carried.x * 0.30f).coerceIn(-0.7f, 0.7f) * tips + wag, step))
        // Each next part of it does what the one before has just done.
        body.tailMiddle = V3(tailRest[0].to(body.tail.x * 0.8f, step), 0.35f * beat(0.9f), tailRest[1].to(body.tail.z * 0.5f + 0.9f * tips * beat(0.9f), step))
        body.tailEnd = V3(tailRest[2].to(body.tailMiddle.x * 0.9f, step), 0.45f * beat(1.8f), tailRest[3].to(body.tailMiddle.z * 0.6f + 1.1f * tips * beat(1.8f), step))

        body.lock = V3(lock[0].to((rush.z * 0.13f - rush.y * 0.12f).coerceIn(-0.45f, 0.45f), step), 0f, 0f) + V3(0f, lock[1].to((rush.x * 0.14f).coerceIn(-0.4f, 0.4f), step), 0f)

        // What it wears hangs straight down whatever the chest does, and swings; it cannot swing into the chest.
        val chest = rig.of(Bone.CHEST)
        val front = chest.place(V3(0f, 0f, 0.4f))
        val drift = chest.into((front - (chestBefore ?: front)) * (1f / step))
        chestBefore = front
        val leaning = body.hipPitch + body.chestPitch
        val tipped = body.hipRoll + body.chestRoll
        fun hang(side: Int): V3 {
            val out = if (side == 0) 1f else -1f
            val own = 1f + 0.18f * out
            val away = hanging[side * 2].to((leaning - drift.z * 0.30f * own - drift.y * 0.34f).coerceIn(-0.25f, 0.9f), step)
            val across = hanging[side * 2 + 1].to((-tipped - drift.x * 0.42f * own).coerceIn(-0.7f, 0.7f), step)
            return V3(away.coerceAtLeast(-0.05f), across * out, 0f)
        }
        body.leftHanging = hang(0)
        body.rightHanging = hang(1)

        val hips = rig.of(Bone.HIPS).place(V3.Zero)
        val speed = rig.of(Bone.HIPS).into((hips - (hipsBefore ?: hips)) * (1f / step))
        hipsBefore = hips
        fun swing(v: Float, spring: Spring) = spring.to((-v * 0.10f).coerceIn(-0.055f, 0.055f), step)
        belly = if (build.plush) V3(swing(speed.x, soft.first), swing(speed.y, soft.second), swing(speed.z, soft.third) * 0.6f) else V3.Zero

        for (bone in 0 until Bone.COUNT) {
            val probe = rig.carried(bone, build.joints[bone] + (if (bone == Bone.HEAD) top else V3.Zero))
            val from = probesBefore[bone] ?: probe
            probesBefore[bone] = probe
            val wind = (probe - from) * (-1f / step)
            val much = wind.length
            val push = wind * (if (much > 1e-4f) (0.36f * much).coerceAtMost(0.85f) / much else 0f)
            val k = ease(11f, step)
            flow[bone * 3] += (push.x - flow[bone * 3]) * k
            flow[bone * 3 + 1] += (push.y - flow[bone * 3 + 1]) * k
            flow[bone * 3 + 2] += (push.z - flow[bone * 3 + 2]) * k
        }
    }

    private fun wear(ask: Ask) {
        val pose = face.pose
        joy = maxOf(pose.joy, ask.joy).coerceIn(0f, 1f)
        smile = (pose.smile + ask.smile).coerceIn(-1f, 1.15f)
        brow = (pose.brow + ask.brow).coerceIn(-1f, 1.4f)
        browTilt = (pose.browTilt + ask.browTilt).coerceIn(-1f, 1f)
        val shut = ask.lids * (1f - drowsy)
        lidLeft = pose.eyeLeft * shut
        lidRight = pose.eyeRight * shut
        if (ask.pucker > 0f) {
            val p = ask.pucker
            mouth = MouthShape(mouth.open + (0.16f - mouth.open) * p, mouth.wide * (1f - p), mouth.round + (1f - mouth.round) * p, mouth.teeth * (1f - p), 0f)
        }
        if (ask.open > mouth.open) mouth = MouthShape(ask.open, maxOf(mouth.wide, 0.25f), mouth.round * 0.3f, maxOf(mouth.teeth, 0.35f), 0.35f)
    }

    private fun ease(rate: Float, dt: Float) = 1f - kotlin.math.exp(-rate * dt)

    /** An arm with weight in it: the hand goes to its place like something heavy on a spring, and its wrist trails. */
    private class ArmSpring(private val build: AvatarBuild) {
        private val at = Array(3) { Spring(92f, 0.80f) }
        private val rest = Array(12) { i -> Spring(if (i < 8) 70f else FINGERS[i - 8], if (i < 8) 0.95f else 0.72f) }
        private val trail = Spring(150f, 0.42f)
        private var before = V3.Zero

        fun start(pose: ArmPose) {
            at[0].jump(pose.at.x); at[1].jump(pose.at.y); at[2].jump(pose.at.z)
            values(pose).forEachIndexed { i, v -> rest[i].jump(v) }
            before = pose.at
        }

        private fun values(p: ArmPose) = floatArrayOf(p.onHead, p.elbow.x, p.elbow.y, p.elbow.z, p.palm.x, p.palm.y, p.palm.z, p.flex, p.index, p.fingers, p.thumb, p.outer)

        fun to(pose: ArmPose, dt: Float, quick: Boolean): ArmPose {
            val pull = if (quick) 3.2f else 1f
            var now = V3(at[0].to(pose.at.x, dt, pull), at[1].to(pose.at.y, dt, pull), at[2].to(pose.at.z, dt, pull))
            // The way from one side of the belly to the other leads around it, not through.
            val inside = 0.30f - now.z
            if (inside > 0f && now.x < build.shoulder.x * 0.6f && now.y < build.shoulder.y) now = V3(now.x, now.y, now.z + inside * 0.8f)
            val speed = if (dt > 0f) (now - before) * (1f / dt) else V3.Zero
            before = now
            val w = values(pose)
            val v = FloatArray(w.size) { rest[it].to(w[it], dt, pull) }
            val palm = V3(v[4], v[5], v[6])
            val drag = trail.to((-(speed dot palm.unit) * 0.13f).coerceIn(-0.55f, 0.55f), dt)
            return ArmPose(now, v[0], V3(v[1], v[2], v[3]), palm, v[7] + drag, v[8], v[9], v[10], v[11])
        }
    }

    private companion object {
        /** How quick index, middle, thumb and last finger are: a hand opens and shuts like a fan, not like a flap. */
        val FINGERS = floatArrayOf(230f, 175f, 210f, 130f)
        const val TOES_OUT = 0.16f
        const val STEP_SECONDS = 0.34f
        const val NODS_OFF_AFTER = 75f
    }
}

/** A value drawn to its target like a weight on a spring; [damping] under 1 lets it go a little too far first. */
internal class Spring(private val stiffness: Float, private val damping: Float = 1f, start: Float = 0f) {
    private var value = start
    private var speed = 0f

    /** [pull] makes the spring stronger for as long as something quick is going on. */
    fun to(target: Float, dt: Float, pull: Float = 1f): Float {
        // Small steps keep a stiff spring steady when a frame is late.
        val k = stiffness * pull
        val brake = 2f * damping * kotlin.math.sqrt(k)
        var left = dt
        while (left > 0f) {
            val h = minOf(left, 0.005f)
            speed += ((target - value) * k - speed * brake) * h
            value += speed * h
            left -= h
        }
        return value
    }

    fun jump(to: Float): Float {
        value = to
        speed = 0f
        return to
    }
}
