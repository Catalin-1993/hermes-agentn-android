package com.mobilefork.hermesagent.ui.agents

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** Things a character does with its whole body, for [seconds] each. */
internal enum class AvatarAct(val seconds: Float) {
    // While it speaks.
    Open(2.2f), OneHand(2.0f), Explain(2.6f), Weigh(2.8f), Point(1.9f), Heart(2.3f), Shrug(1.8f), No(1.8f), Together(2.4f),
    Count(3.0f), Size(2.8f), Chop(2.2f), Little(2.0f), Fine(1.9f), Nod(1.6f),

    // To the person.
    Wave(2.6f), ThumbsUp(2.0f), Clap(2.2f), Bow(2.2f), Hug(2.6f), Laugh(2.2f),
    Salute(1.9f), Kiss(2.3f), HighFive(2.0f), HeartHands(2.5f), Peace(2.1f), Beckon(2.0f), Whisper(2.8f),

    // When something went well, or not.
    Cheer(2.3f), Spin(1.9f), Droop(2.2f), Startle(1.3f), FistPump(1.9f), Facepalm(2.3f), Sigh(2.6f), Proud(2.6f),

    // With time on its hands.
    LookAround(4.2f), Stretch(3.4f), Scratch(2.4f), Hum(5.0f), Pat(2.4f), Peek(3.0f),
    Folded(3.6f), RubHands(2.0f), Dance(5.2f), Yawn(3.0f), RubEyes(2.2f), Shake(2.2f),

    // For those with feet.
    Tiptoe(3.0f), Balance(3.6f), Kick(2.4f),

    // While it listens.
    Chin(3.4f), Ear(2.6f),
}

/** What an act asks of the body at one moment, on top of how it stands. */
internal class Ask {
    /** 0..1: how far each arm is taken from what it was doing, and where to. */
    var near: ArmPose? = null
    var nearPart = 0f
    var far: ArmPose? = null
    var farPart = 0f

    var hop = 0f
    var heading = 0f
    var hips = V3.Zero
    var hipYaw = 0f
    var hipRoll = 0f
    var hipPitch = 0f
    var chestYaw = 0f
    var chestPitch = 0f
    var chestRoll = 0f
    var headYaw = 0f
    var headPitch = 0f
    var headRoll = 0f
    var shrug = 0f

    /** Each foot taken from where it stands, its heel and its toes up; and both heels up at once, 0..1. */
    var nearFoot = V3.Zero
    var farFoot = V3.Zero
    var nearHeel = 0f
    var nearToes = 0f
    var farHeel = 0f
    var farToes = 0f
    var heels = 0f

    /** Head, chest and hips rolled by this much at once, without the weight that slows everything else. */
    var shake = V3.Zero

    var joy = 0f
    var smile = 0f
    var brow = 0f
    var browTilt = 0f
    var lids = 1f
    var open = 0f

    /** Lips drawn together, 0..1. */
    var pucker = 0f

    /** Eyes taken from the person to somewhere else, by this much. */
    var away = 0f
    var lookX = 0f
    var lookY = 0f

    /** Its arms swing by themselves here, so they are followed closely. */
    var quick = false
}

/** Places on a body that hands go to. Those of the right side; the left mirrors them. */
internal class Landmarks(private val build: AvatarBuild) {
    private val shoulder = build.shoulder
    private val reach = build.reach

    /** Free in the air: out to the side, up and forward from the shoulder, in arm's lengths. */
    fun free(out: Float, up: Float, ahead: Float) = shoulder + V3(out, up, ahead) * reach

    val heart = if (build.plush) V3(0.05f, 0.80f, 0.42f) else V3(0.04f, 0.80f, 0.42f)
    val belly = if (build.plush) V3(0.085f, 0.58f, 0.50f) else V3(0.09f, 0.62f, 0.40f)
    val chin = if (build.plush) V3(0.20f, 1.02f, 0.50f) else V3(0.12f, 1.05f, 0.50f)
    val ear = if (build.plush) V3(0.66f, 1.52f, 0.10f) else V3(0.72f, 1.50f, 0.10f)
    val temple = if (build.plush) V3(0.58f, 1.50f, 0.34f) else V3(0.70f, 1.46f, 0.36f)
    val brow = V3(0.10f, 1.60f, build.eye[2] + 0.28f)
    val lids = V3(build.eye[0] + 0.02f, build.eye[1], build.eye[2] + 0.24f)
    val lips = V3(0.07f, build.mouth[1] - 0.03f, build.mouth[2] + 0.14f)
    val elbowUnder = V3(-0.10f, 0.72f, 0.46f)
}

private const val TWO_PI = 2f * PI.toFloat()

internal fun glide(x: Float): Float = x.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

/** A curve through moments and values, one after the other, resting at each. */
internal fun keys(t: Float, vararg points: Float): Float {
    if (t <= points[0]) return points[1]
    for (i in 2 until points.size step 2) {
        if (t < points[i]) return points[i - 1] + (points[i + 1] - points[i - 1]) * glide((t - points[i - 2]) / (points[i] - points[i - 2]))
    }
    return points[points.size - 1]
}

/** Up quickly, held, and down more slowly. */
internal fun held(t: Float, length: Float, up: Float = 0.30f, down: Float = 0.55f) = glide(t / up) * glide((length - t) / down)

/** One leap: down first, off the floor, and a soft landing. [t] from its start; the leap is [air] seconds long and [high]. */
private fun Ask.leap(t: Float, high: Float, air: Float = 0.42f, crouch: Float = 0.16f) {
    val up = (t - crouch) / air
    if (up in 0f..1f) hop += high * 4f * up * (1f - up)
    val down = keys(t, 0f, 0f, crouch * 0.75f, -0.085f, crouch + 0.05f, 0.03f, crouch + air, 0.01f, crouch + air + 0.10f, -0.080f, crouch + air + 0.42f, 0f)
    hips += V3(0f, down, 0f)
    chestPitch += -down * 1.6f
}

/**
 * What [act] looks like [t] seconds after it began. [beat] is the stress of the word being said, 0..1, with
 * [turn] changing from one strong syllable to the next, so hands and voice go together. Right is the near side.
 */
internal fun Ask.perform(act: AvatarAct, t: Float, length: Float, body: Landmarks, plush: Boolean, beat: Float, turn: Int) {
    val there = held(t, length)
    val up = V3(0.10f, 0.95f, 0.30f)
    val ahead = V3(-0.1f, 0.15f, 1f)
    val inward = V3(-1f, 0.1f, 0.1f)
    val odd = turn % 2 == 0
    fun both(pose: ArmPose, other: ArmPose = pose) {
        near = pose; far = other; nearPart = there; farPart = there
    }
    when (act) {
        AvatarAct.Open -> {
            val wide = 0.60f + 0.16f * beat
            both(
                ArmPose(body.free(wide, -0.36f + 0.20f * beat, 0.58f), palm = up, flex = -0.25f, index = 0.05f, fingers = 0.12f, thumb = -0.4f),
                ArmPose(body.free(wide - 0.06f, -0.42f + 0.18f * beat, 0.58f), palm = up, flex = -0.25f, index = 0.05f, fingers = 0.12f, thumb = -0.4f),
            )
            chestPitch = 0.05f * beat
        }
        AvatarAct.OneHand -> {
            near = ArmPose(body.free(0.58f + 0.10f * beat, -0.20f + 0.22f * beat, 0.66f), palm = up.toward(ahead, 0.35f), flex = -0.2f, index = 0.05f, fingers = 0.18f, thumb = -0.3f)
            nearPart = there
            chestYaw = 0.10f * there
            hipRoll = 0.02f * there
        }
        AvatarAct.Explain -> {
            // The hands hold the thing it speaks of and set it down again with each strong word, in turn.
            val one = if (odd) beat else beat * 0.25f
            val two = if (odd) beat * 0.25f else beat
            both(
                ArmPose(body.free(0.16f, -0.10f - 0.26f * one, 0.86f), palm = inward, index = 0.08f, fingers = 0.18f, thumb = -0.25f),
                ArmPose(body.free(0.16f, -0.10f - 0.26f * two, 0.86f), palm = inward, index = 0.08f, fingers = 0.18f, thumb = -0.25f),
            )
            chestPitch = 0.05f * there + 0.04f * beat
            chestYaw = 0.05f * (one - two)
        }
        AvatarAct.Weigh -> {
            // This, or that.
            val s = sin(t * TWO_PI / length * 1.5f)
            both(
                ArmPose(body.free(0.42f, -0.36f + 0.24f * s, 0.66f), palm = up, flex = -0.2f, index = 0.12f, fingers = 0.22f, thumb = -0.3f),
                ArmPose(body.free(0.42f, -0.36f - 0.24f * s, 0.66f), palm = up, flex = -0.2f, index = 0.12f, fingers = 0.22f, thumb = -0.3f),
            )
            headRoll = 0.10f * s * there
            hips = V3(-0.02f * s * there, 0f, 0f)
        }
        AvatarAct.Point -> {
            near = ArmPose(body.free(0.26f, 0.20f + 0.16f * beat, 0.66f), elbow = V3(0.7f, -0.7f, -0.2f), palm = V3(-0.5f, 0f, 1f), index = 0f, fingers = 0.95f, thumb = 0.7f)
            nearPart = there
            brow = 0.5f * there
            chestPitch = -0.04f * there
        }
        AvatarAct.Heart -> {
            near = ArmPose(body.heart, elbow = V3(1f, -0.35f, 0f), palm = V3(0f, 0f, -1f), index = 0.1f, fingers = 0.15f, thumb = 0f)
            nearPart = there
            headRoll = -0.10f * there
            chestPitch = 0.07f * there
            browTilt = 0.3f * there
        }
        AvatarAct.Shrug -> {
            val pose = ArmPose(body.free(0.70f, -0.34f, 0.44f), elbow = V3(0.3f, -1f, -0.3f), palm = up, flex = -0.35f, index = 0.1f, fingers = 0.15f, thumb = -0.4f)
            both(pose)
            shrug = there
            headRoll = 0.17f * there
            headPitch = -0.03f * there
            brow = 0.9f * there
            smile = -0.35f * there
        }
        AvatarAct.No -> {
            val s = sin(t * 11f) * there
            both(ArmPose(body.free(0.22f + 0.08f * s, 0.02f, 0.72f), palm = ahead, index = 0.05f, fingers = 0.08f), ArmPose(body.free(0.22f - 0.08f * s, 0.02f, 0.72f), palm = ahead, index = 0.05f, fingers = 0.08f))
            headYaw = 0.22f * sin(t * 9f) * there
            chestPitch = -0.05f * there
        }
        AvatarAct.Together -> {
            val pose = ArmPose(body.free(-0.40f, -0.22f - 0.10f * beat, 0.70f), elbow = V3(1f, -0.6f, -0.1f), palm = V3(-1f, 0.2f, -0.1f), index = 0.12f, fingers = 0.18f, thumb = 0f)
            both(pose)
            chestPitch = 0.05f * there
        }
        AvatarAct.Wave -> {
            val s = sin((t - 0.30f) * 11.5f)
            val swing = there * glide((t - 0.15f) / 0.25f)
            near = ArmPose(body.free(0.66f + 0.13f * s * swing, 0.62f - 0.05f * abs(s), 0.36f), elbow = V3(0.55f, -0.8f, 0.05f), palm = V3(-0.25f * s, 0.05f, 1f), index = 0.02f, fingers = 0.04f, thumb = -0.6f)
            nearPart = there
            headRoll = -0.13f * there
            chestRoll = -0.05f * there + 0.015f * s * swing
            hips = V3(-0.03f * there, 0f, 0f)
            joy = 0.75f * there
            brow = 0.4f * there
            smile = 0.4f * there
            quick = true
        }
        AvatarAct.ThumbsUp -> {
            val push = keys(t, 0f, 0f, 0.28f, 0.75f, 0.42f, 1.06f, 0.60f, 1f)
            near = ArmPose(body.free(0.16f, -0.18f + 0.06f * push, 0.56f + 0.30f * push), elbow = V3(0.7f, -0.8f, -0.3f), palm = V3(-1f, 0f, 0f), index = 1f, fingers = 1f, thumb = -1f)
            nearPart = there
            headPitch = 0.12f * keys(t, 0.35f, 0f, 0.55f, 1f, 0.85f, 0f)
            headRoll = 0.10f * there
            joy = 0.55f * there
            smile = 0.45f * there
        }
        AvatarAct.Clap -> {
            val s = abs(sin(t * 9.5f))
            val gap = 0.06f + 0.34f * s
            val pose = ArmPose(body.free(gap - 0.50f, 0.02f, 0.66f), elbow = V3(1f, -0.5f, -0.2f), palm = V3(-1f, 0f, 0.1f), index = 0.02f, fingers = 0.05f, thumb = -0.4f)
            both(pose)
            joy = 0.85f * there
            smile = 0.5f * there
            hips = V3(0f, 0.02f * (1f - s) * there, 0f)
            headPitch = -0.05f * there
            quick = true
        }
        AvatarAct.Bow -> {
            val low = keys(t, 0f, 0f, 0.70f, 1f, 1.20f, 1f, length, 0f)
            near = ArmPose(body.heart, elbow = V3(1f, -0.35f, 0f), palm = V3(0f, 0f, -1f), index = 0.1f, fingers = 0.15f)
            nearPart = there
            hipPitch = 0.30f * low
            chestPitch = 0.26f * low
            headPitch = 0.22f * low
            hips = V3(0f, -0.02f * low, -0.10f * low)
            lids = 1f - 0.85f * glide((low - 0.4f) / 0.5f)
            smile = 0.2f * there
        }
        AvatarAct.Hug -> {
            // Arms wide, then around itself, with a sway.
            val round = glide((t - 0.55f) / 0.40f)
            val wide = ArmPose(body.free(0.86f, 0.10f, 0.46f), palm = V3(-0.3f, 0.2f, 1f), index = 0.05f, fingers = 0.08f, thumb = -0.4f)
            val held = ArmPose(V3(-0.20f, 0.86f, 0.40f), elbow = V3(1f, -0.3f, 0.2f), palm = V3(0.1f, 0f, -1f), index = 0.2f, fingers = 0.25f)
            both(wide.toward(held, round), wide.toward(held.moved(V3(0f, -0.13f, 0.03f)), round))
            val s = sin((t - 0.8f) * 4.4f) * round * there
            hipRoll = 0.05f * s
            chestRoll = 0.05f * s
            headRoll = 0.12f * s
            headPitch = 0.10f * round * there
            joy = there
            lids = 1f - round * there
            smile = 0.5f * there
        }
        AvatarAct.Laugh -> {
            val s = abs(sin(t * 13f)) * there
            near = ArmPose(body.belly, elbow = V3(1f, -0.4f, -0.1f), palm = V3(0f, 0f, -1f), index = 0.15f, fingers = 0.2f)
            nearPart = there
            chestPitch = (-0.10f + 0.05f * s) * there
            headPitch = (-0.16f + 0.05f * s) * there
            shrug = 0.45f * s
            hips = V3(0f, -0.018f * s, 0f)
            joy = there
            smile = 0.7f * there
            open = (0.45f + 0.35f * s) * there
            quick = true
        }
        AvatarAct.Cheer -> {
            leap(t, 0.24f)
            leap(t - 0.74f, 0.17f)
            val s = sin(t * 12f)
            val pose = ArmPose(body.free(0.50f + 0.05f * s, 0.84f, 0.16f), elbow = V3(1f, -0.1f, 0f), palm = ahead, index = 0.85f, fingers = 0.9f, thumb = 0.6f)
            both(pose, ArmPose(body.free(0.50f - 0.05f * s, 0.84f, 0.16f), elbow = V3(1f, -0.1f, 0f), palm = ahead, index = 0.85f, fingers = 0.9f, thumb = 0.6f))
            headPitch = -0.12f * there
            joy = there
            smile = 0.6f * there
            open = 0.55f * there
            quick = true
        }
        AvatarAct.Spin -> {
            // Wound up a little the other way, then all the way round on one leap, and caught.
            heading = keys(t, 0f, 0f, 0.26f, -0.30f, 1.02f, TWO_PI + 0.12f, 1.35f, TWO_PI)
            leap(t - 0.14f, 0.16f, air = 0.56f, crouch = 0.14f)
            val wide = 0.78f - 0.30f * glide((t - 0.25f) / 0.2f) * (1f - glide((t - 0.85f) / 0.25f))
            both(ArmPose(body.free(wide, -0.10f, 0.30f), palm = V3(0f, -1f, 0.2f), index = 0.05f, fingers = 0.08f))
            joy = there
            smile = 0.6f * there
            quick = true
        }
        AvatarAct.Droop -> {
            // A step went wrong: the air goes out of it, and it gathers itself again.
            val low = keys(t, 0f, 0f, 0.35f, -0.15f, 0.95f, 1f, 1.55f, 1f, length, 0f)
            chestPitch = 0.16f * low
            headPitch = 0.24f * low
            hips = V3(0f, -0.045f * low, 0f)
            shrug = -0.35f * low
            smile = -0.7f * there
            browTilt = 0.8f * there
            lids = 1f - 0.35f * low.coerceAtLeast(0f)
        }
        AvatarAct.Startle -> {
            val start = keys(t, 0f, 0f, 0.10f, 1f, 0.45f, 0.8f, length, 0f)
            leap(t, 0.10f, air = 0.26f, crouch = 0.05f)
            both(ArmPose(body.free(0.52f, 0.10f, 0.56f), palm = ahead, index = 0f, fingers = 0.02f, thumb = -0.6f))
            nearPart = start
            farPart = start
            hips += V3(0f, 0f, -0.07f * start)
            chestPitch += -0.12f * start
            lids = 1f + 0.22f * start
            brow = 1.1f * start
            open = 0.30f * start
            smile = -0.3f * start
            shrug = 0.5f * start
            quick = true
        }
        AvatarAct.LookAround -> {
            // One side, the other, and back to the person; the eyes lead, the head follows, the body comes last.
            val eyes = keys(t, 0f, 0f, 0.25f, 1f, 1.55f, 1f, 1.90f, -1f, 3.30f, -1f, 3.60f, 0f)
            val head = keys(t, 0.10f, 0f, 0.70f, 1f, 1.65f, 1f, 2.35f, -1f, 3.40f, -1f, 3.95f, 0f)
            val trunk = keys(t, 0.30f, 0f, 1.05f, 1f, 1.80f, 1f, 2.65f, -1f, 3.45f, -1f, length, 0f)
            away = held(t, length, 0.2f, 0.5f)
            lookX = 1.25f * eyes
            lookY = -0.12f + 0.2f * sin(t * 2.1f)
            headYaw = 0.40f * head
            headRoll = 0.05f * head
            heading = 0.42f * trunk
            brow = 0.35f * there
        }
        AvatarAct.Stretch -> {
            val high = keys(t, 0f, 0f, 0.95f, 1f, 1.95f, 1.06f, 2.55f, 0f)
            val pose = ArmPose(body.free(0.34f, -0.90f, 0.14f)).toward(ArmPose(body.free(0.30f, 0.92f, -0.02f), elbow = V3(1f, 0.1f, -0.2f), palm = V3(0f, 0.6f, 0.8f), index = 0.7f, fingers = 0.75f, thumb = 0.4f), high.coerceIn(0f, 1f))
            both(pose)
            nearPart = glide(t / 0.3f) * glide((length - t) / 0.6f)
            farPart = nearPart
            hips = V3(0f, 0.045f * high, 0f)
            chestPitch = -0.17f * high
            headPitch = -0.20f * high
            chestRoll = 0.06f * sin(t * 2.6f) * high
            lids = 1f - glide((high - 0.25f) / 0.5f)
            open = 0.75f * glide((high - 0.35f) / 0.5f)
            brow = 0.5f * high
            smile = -0.2f * high
        }
        AvatarAct.Scratch -> {
            // The head comes to the hand as much as the hand to the head.
            val s = sin(t * 17f) * there * glide((t - 0.35f) / 0.2f)
            near = ArmPose(body.ear + V3(0f, 0.05f * s, 0.03f * s), onHead = 1f, elbow = V3(0.9f, -0.5f, 0.1f), palm = V3(-1f, 0.2f, -0.2f), index = 0.45f, fingers = 0.5f, thumb = 0.1f)
            nearPart = there
            headRoll = -0.20f * there
            headPitch = 0.05f * there
            away = 0.8f * there
            lookX = -0.5f
            lookY = -0.55f
            brow = 0.25f * there
            smile = -0.15f * there
            quick = true
        }
        AvatarAct.Hum -> {
            // A tune in its head: it rocks from one foot to the other with its eyes shut.
            val s = sin(t * TWO_PI / 1.25f)
            val soft = held(t, length, 0.7f, 0.8f)
            hips = V3(0.060f * s, -0.012f * abs(s), 0f) * soft
            hipRoll = -0.05f * s * soft
            chestRoll = 0.10f * s * soft
            headRoll = 0.15f * sin(t * TWO_PI / 1.25f - 0.5f) * soft
            val pose = ArmPose(body.free(0.42f + 0.10f * s, -0.82f, 0.22f), palm = V3(-0.4f, -1f, 0f), flex = -0.4f, index = 0.05f, fingers = 0.1f, thumb = -0.2f)
            near = pose
            far = ArmPose(body.free(0.42f - 0.10f * s, -0.82f, 0.22f), palm = V3(-0.4f, -1f, 0f), flex = -0.4f, index = 0.05f, fingers = 0.1f, thumb = -0.2f)
            nearPart = soft
            farPart = soft
            joy = soft
            lids = 1f - soft
            smile = 0.35f * soft
        }
        AvatarAct.Pat -> {
            val s = abs(sin(t * 7f))
            val pose = ArmPose(body.belly + V3(0.03f, 0f, 0.10f * s), elbow = V3(1f, -0.3f, -0.1f), palm = V3(0f, 0f, -1f), index = 0.1f, fingers = 0.14f)
            both(pose, ArmPose(body.belly + V3(0.03f, -0.02f, 0.10f * (1f - s)), elbow = V3(1f, -0.3f, -0.1f), palm = V3(0f, 0f, -1f), index = 0.1f, fingers = 0.14f))
            headPitch = 0.14f * there
            away = 0.6f * there
            lookY = 0.7f
            smile = 0.3f * there
            quick = true
        }
        AvatarAct.Peek -> {
            // Up close, to see who is there.
            val close = held(t, length, 0.55f, 0.7f)
            hips = V3(0.03f * close, -0.02f * close, 0.10f * close)
            hipPitch = 0.10f * close
            chestPitch = 0.12f * close
            headPitch = -0.16f * close
            headRoll = 0.16f * keys(t, 0.5f, 0f, 0.9f, 1f, 1.5f, 1f, 1.95f, -1f, length, 0f)
            lids = 1f + 0.14f * close
            brow = 0.6f * close
            val pose = ArmPose(body.free(0.30f, -0.88f, -0.24f), palm = V3(-0.2f, 0f, -1f), index = 0.2f, fingers = 0.3f)
            both(pose)
        }
        AvatarAct.Chin -> {
            val s = sin(t * 5f)
            near = ArmPose(body.chin + V3(0f, 0.006f * s, 0f), onHead = 0.85f, elbow = V3(0.4f, -1f, 0.2f), palm = V3(-0.35f, 0.75f, -0.6f), index = 0.25f, fingers = 0.75f, thumb = -0.3f)
            far = ArmPose(body.elbowUnder, elbow = V3(1f, -0.6f, 0f), palm = V3(0f, 0.5f, -1f), index = 0.25f, fingers = 0.3f)
            nearPart = there
            farPart = there
            headRoll = 0.09f * there
        }
        AvatarAct.Ear -> {
            near = ArmPose(body.ear + V3(0.03f, -0.02f, 0.05f), onHead = 1f, elbow = V3(1f, -0.6f, 0f), palm = V3(-0.35f, 0f, 1f), index = 0.18f, fingers = 0.18f, thumb = 0f)
            nearPart = there
            headYaw = -0.26f * there
            headRoll = -0.13f * there
            chestPitch = 0.09f * there
            chestYaw = -0.12f * there
            hips = V3(0.03f * there, 0f, 0.03f * there)
            brow = 0.5f * there
        }
        else -> gesture(act, t, length, there, body, beat)
    }
    if (!plush) {
        // It has no feet to stand on: it leans further and leaps higher instead.
        hop *= 1.25f
        hipPitch *= 0.8f
    }
}
