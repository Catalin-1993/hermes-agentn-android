package com.mobilefork.hermesagent.ui.agents

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** A place or a direction: x to the viewer's right, y up, z towards the viewer. */
internal data class V3(val x: Float, val y: Float, val z: Float) {
    operator fun plus(o: V3) = V3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: V3) = V3(x - o.x, y - o.y, z - o.z)
    operator fun times(k: Float) = V3(x * k, y * k, z * k)
    infix fun dot(o: V3) = x * o.x + y * o.y + z * o.z
    infix fun cross(o: V3) = V3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    val length: Float get() = sqrt(this dot this)
    val unit: V3 get() = length.let { if (it < 1e-6f) V3(0f, 0f, 1f) else this * (1f / it) }
    fun toward(o: V3, part: Float) = this + (o - this) * part

    /** This without what of it goes along [axis], a unit vector. */
    fun across(axis: V3) = this - axis * (this dot axis)

    companion object {
        val Zero = V3(0f, 0f, 0f)
    }
}

/** A turn and a place: the three rows of a matrix, one after the other. */
internal class Frame(val m: FloatArray) {
    operator fun times(o: Frame): Frame {
        val r = FloatArray(12)
        for (i in 0..2) for (j in 0..3) {
            r[i * 4 + j] = m[i * 4] * o.m[j] + m[i * 4 + 1] * o.m[4 + j] + m[i * 4 + 2] * o.m[8 + j] + if (j == 3) m[i * 4 + 3] else 0f
        }
        return Frame(r)
    }

    fun place(p: V3) = V3(
        m[0] * p.x + m[1] * p.y + m[2] * p.z + m[3],
        m[4] * p.x + m[5] * p.y + m[6] * p.z + m[7],
        m[8] * p.x + m[9] * p.y + m[10] * p.z + m[11],
    )

    fun turn(d: V3) = V3(m[0] * d.x + m[1] * d.y + m[2] * d.z, m[4] * d.x + m[5] * d.y + m[6] * d.z, m[8] * d.x + m[9] * d.y + m[10] * d.z)

    /** [d], given in the world, as it is in here. */
    fun into(d: V3) = V3(m[0] * d.x + m[4] * d.y + m[8] * d.z, m[1] * d.x + m[5] * d.y + m[9] * d.z, m[2] * d.x + m[6] * d.y + m[10] * d.z)

    /** The same with left and right exchanged. */
    fun mirrored() = Frame(floatArrayOf(m[0], -m[1], -m[2], -m[3], -m[4], m[5], m[6], m[7], -m[8], m[9], m[10], m[11]))

    companion object {
        fun at(p: V3) = Frame(floatArrayOf(1f, 0f, 0f, p.x, 0f, 1f, 0f, p.y, 0f, 0f, 1f, p.z))

        /** Turned to its left (+), then bent forward (+), then tipped. */
        fun turned(yaw: Float, pitch: Float = 0f, roll: Float = 0f): Frame {
            val cy = cos(yaw); val sy = sin(yaw); val cx = cos(pitch); val sx = sin(pitch); val cz = cos(roll); val sz = sin(roll)
            return Frame(
                floatArrayOf(
                    cy * cz + sy * sx * sz, -cy * sz + sy * sx * cz, sy * cx, 0f,
                    cx * sz, cx * cz, -sx, 0f,
                    -sy * cz + cy * sx * sz, sy * sz + cy * sx * cz, cy * cx, 0f,
                ),
            )
        }

        /** Turned by [angle] about a unit [axis]. */
        fun about(axis: V3, angle: Float): Frame {
            val c = cos(angle); val s = sin(angle); val k = 1f - c
            val (x, y, z) = axis
            return Frame(
                floatArrayOf(
                    c + x * x * k, x * y * k - z * s, x * z * k + y * s, 0f,
                    y * x * k + z * s, c + y * y * k, y * z * k - x * s, 0f,
                    z * x * k - y * s, z * y * k + x * s, c + z * z * k, 0f,
                ),
            )
        }

        /** Its first axis along [a], its second along [b]; both unit vectors at a right angle. */
        fun axes(a: V3, b: V3): Frame {
            val c = a cross b
            return Frame(floatArrayOf(a.x, b.x, c.x, 0f, a.y, b.y, c.y, 0f, a.z, b.z, c.z, 0f))
        }

        /** What turns one pair of axes into another. */
        fun between(fromA: V3, fromB: V3, toA: V3, toB: V3): Frame {
            val f = axes(fromA, fromB).m
            return axes(toA, toB) * Frame(floatArrayOf(f[0], f[4], f[8], 0f, f[1], f[5], f[9], 0f, f[2], f[6], f[10], 0f))
        }
    }
}

/** The bones of every body, in the order the meshes number them (android/tools/avatars/build.py). */
internal object Bone {
    const val HIPS = 0
    const val CHEST = 1
    const val HEAD = 2
    /** The left side of the picture; the same bones of the other side follow, three further on. */
    const val UPPER = 3
    const val FORE = 4
    const val HAND = 5
    const val LEG = 9
    const val FOOT = 10
    const val EAR = 13
    const val TAIL = 15
    const val INDEX = 16

    /** Between the hips and the chest, and between the chest and the head: a trunk and a neck that curve instead of folding. */
    const val SPINE = 22
    const val NECK = 23

    /** The upper half of an ear, the other one after it; the two further parts of a tail. */
    const val EAR_TIP = 24
    const val TAIL_MIDDLE = 26
    const val TAIL_END = 27

    /** The front of a foot, and the outermost finger; the other side after each. */
    const val TOES = 28
    const val OUTER = 30

    /** What swings on it: a tuft or a fringe on its head, and the two ends of what it wears. */
    const val LOCK = 32
    const val HANGING = 33
    const val COUNT = 35
}

/** How a character is built: where its bones begin when it stands with its arms held out, and the measures of its parts. */
internal class AvatarBuild(val joints: List<V3>, private val facts: FloatArray) {
    val shoulder = joints[Bone.UPPER + 3]
    val elbow = joints[Bone.FORE + 3]
    val wrist = joints[Bone.HAND + 3]

    /** From the shoulder to the middle of the palm. */
    val reach = (elbow - shoulder).length + (wrist - elbow).length + PALM

    /** Middle and radius of the right eye; middle and half width of the mouth. */
    val eye = facts.copyOfRange(0, 4)
    val mouth = facts.copyOfRange(4, 8)

    /** How far the chin drops with the mouth wide open. */
    val jaw = facts[8]
    val shadow = facts[9]

    val headLow = V3(0f, facts[12], facts[13])
    val headHigh = V3(0f, facts[14], facts[13])
    val headRound = facts[15]
    val trunkHigh = V3(0f, facts[16], 0f)
    val trunkLow = V3(0f, facts[17], 0f)
    val trunkRound = facts[18]
    val upperRound = facts[19]
    val foreRound = facts[20]

    /** Soft, with feet on the floor; otherwise hard, and it hovers. */
    val plush = facts[21] > 0f

    /** The coat: its longest hair, how much that hangs, how it gathers in locks, how those curl; and the finest hair it may have. */
    val coat = facts.copyOfRange(22, 26)
    val grain = facts[26]

    companion object {
        const val PALM = 0.13f
    }
}

/** Where one arm is wanted. Places and directions are those of the right arm; the left one mirrors them. */
internal class ArmPose(
    /** The middle of the palm, in the body's own measure as it stands at rest. */
    val at: V3,
    /** 1 when that place goes with the head, 0 when it goes with the chest. */
    val onHead: Float = 0f,
    /** Which way the elbow points, and the palm looks. */
    val elbow: V3 = V3(0.55f, -0.55f, -0.60f),
    val palm: V3 = V3(-1f, -0.1f, 0.1f),
    /** The hand bent towards its palm, the fingers curled (0 straight, 1 a fist), the thumb folded in (+) or held out. */
    val flex: Float = 0f,
    val index: Float = 0.22f,
    val fingers: Float = 0.30f,
    val thumb: Float = 0.10f,
    /** The outermost finger, when it does not go with the others. */
    val outer: Float = fingers,
) {
    fun toward(o: ArmPose, part: Float): ArmPose {
        if (part <= 0f) return this
        if (part >= 1f) return o
        fun mix(a: Float, b: Float) = a + (b - a) * part
        return ArmPose(
            at.toward(o.at, part), mix(onHead, o.onHead), elbow.toward(o.elbow, part), palm.toward(o.palm, part),
            mix(flex, o.flex), mix(index, o.index), mix(fingers, o.fingers), mix(thumb, o.thumb), mix(outer, o.outer),
        )
    }

    fun moved(by: V3) = ArmPose(at + by, onHead, elbow, palm, flex, index, fingers, thumb, outer)
}

/** A foot on the floor: where its ankle is, which way it points, and its heel lifted (+). */
internal class FootPose(var at: V3, var yaw: Float, var pitch: Float = 0f, /** The toes bent up. */ var toes: Float = 0f)

/** A whole body at one moment. Turns are in radians, lengths in the measure the bodies are modelled in. */
internal class BodyPose(build: AvatarBuild) {
    /** Where it stands, how high it is off the floor, and which way it faces: 0 is the viewer. */
    var x = 0f
    var z = 0f
    var hop = 0f
    var heading = 0f

    var hips = V3.Zero
    var hipYaw = 0f
    var hipPitch = 0f
    var hipRoll = 0f
    var chestYaw = 0f
    var chestPitch = 0f
    var chestRoll = 0f
    var headYaw = 0f
    var headPitch = 0f
    var headRoll = 0f

    /** The shoulders pulled up, 0..1. */
    var shrug = 0f
    var left = ArmPose(build.wrist)
    var right = ArmPose(build.wrist)
    val leftFoot = FootPose(build.joints[Bone.FOOT], 0f)
    val rightFoot = FootPose(build.joints[Bone.FOOT + 2], 0f)

    /** Ears bent back (+) and tipped out (+); the tail, or the aerial, bent back and to a side. */
    var leftEar = V3.Zero
    var rightEar = V3.Zero
    var tail = V3.Zero

    /** How much further each next part of an ear and of the tail bends, as the one before it has. */
    var leftEarTip = V3.Zero
    var rightEarTip = V3.Zero
    var tailMiddle = V3.Zero
    var tailEnd = V3.Zero

    /** The tuft on its head, and the ends of what it wears: back (+), out (+), and to a side. */
    var lock = V3.Zero
    var leftHanging = V3.Zero
    var rightHanging = V3.Zero
}

/** Turns a [BodyPose] into the matrices that carry the points of the mesh. */
internal class AvatarRig(private val build: AvatarBuild) {
    /** Three rows for each bone, from its place at rest to its place now. */
    val bones = FloatArray(Bone.COUNT * 12)

    /** Head, trunk, the two parts of each arm and the legs as thick lines, for the sky they keep from one another. */
    val blocks = FloatArray(64)

    private val world = arrayOfNulls<Frame>(Bone.COUNT)

    /** A bone's own frame, as solved last. */
    fun of(bone: Int): Frame = world[bone]!!

    /** Where a point of the body at rest is now, going with [bone]. */
    fun carried(bone: Int, p: V3): V3 = of(bone).place(p - build.joints[bone])

    fun solve(pose: BodyPose) {
        val j = build.joints
        val root = Frame.at(V3(pose.x, pose.hop, pose.z)) * Frame.turned(pose.heading)
        val hips = root * Frame.at(j[Bone.HIPS] + pose.hips) * Frame.turned(pose.hipYaw, pose.hipPitch, pose.hipRoll)
        // The back bends along its length and so does the neck, each joint taking its part of the turn.
        val spine = hips * Frame.at(j[Bone.SPINE] - j[Bone.HIPS]) * Frame.turned(pose.chestYaw * 0.45f, pose.chestPitch * 0.45f, pose.chestRoll * 0.45f)
        val chest = spine * Frame.at(j[Bone.CHEST] - j[Bone.SPINE]) * Frame.turned(pose.chestYaw * 0.55f, pose.chestPitch * 0.55f, pose.chestRoll * 0.55f)
        val neck = chest * Frame.at(j[Bone.NECK] - j[Bone.CHEST]) * Frame.turned(pose.headYaw * 0.35f, pose.headPitch * 0.35f, pose.headRoll * 0.40f)
        val head = neck * Frame.at(j[Bone.HEAD] - j[Bone.NECK]) * Frame.turned(pose.headYaw * 0.65f, pose.headPitch * 0.65f, pose.headRoll * 0.60f)
        world[Bone.HIPS] = hips
        world[Bone.SPINE] = spine
        world[Bone.CHEST] = chest
        world[Bone.NECK] = neck
        world[Bone.HEAD] = head
        fun hung(from: Frame, parent: Int, bone: Int, bend: V3, out: Float): Frame {
            val at = from * Frame.at(j[bone] - j[parent]) * Frame.turned(out * bend.z, -bend.x, out * bend.y)
            world[bone] = at
            return at
        }
        for (side in 0..1) {
            val out = if (side == 0) 1f else -1f
            val ear = hung(head, Bone.HEAD, Bone.EAR + side, if (side == 0) pose.leftEar else pose.rightEar, out)
            hung(ear, Bone.EAR + side, Bone.EAR_TIP + side, if (side == 0) pose.leftEarTip else pose.rightEarTip, out)
            hung(chest, Bone.CHEST, Bone.HANGING + side, if (side == 0) pose.leftHanging else pose.rightHanging, out)
        }
        hung(head, Bone.HEAD, Bone.LOCK, pose.lock, 1f)
        val onHead = !build.plush
        world[Bone.TAIL] = (if (onHead) head * Frame.at(j[Bone.TAIL] - j[Bone.HEAD]) else hips * Frame.at(j[Bone.TAIL] - j[Bone.HIPS])) *
            Frame.turned(pose.tail.y, -pose.tail.x, pose.tail.z)
        val middle = of(Bone.TAIL) * Frame.at(j[Bone.TAIL_MIDDLE] - j[Bone.TAIL]) * Frame.turned(pose.tailMiddle.y, -pose.tailMiddle.x, pose.tailMiddle.z)
        world[Bone.TAIL_MIDDLE] = middle
        world[Bone.TAIL_END] = middle * Frame.at(j[Bone.TAIL_END] - j[Bone.TAIL_MIDDLE]) * Frame.turned(pose.tailEnd.y, -pose.tailEnd.x, pose.tailEnd.z)

        val chestAtRest = chest * Frame.at(j[Bone.CHEST] * -1f)
        val headAtRest = head * Frame.at(j[Bone.HEAD] * -1f)
        arm(chestAtRest, headAtRest, pose.right, pose.shrug, 3, false)
        arm(chestAtRest.mirrored(), headAtRest.mirrored(), pose.left, pose.shrug, 0, true)
        leg(hips, pose.leftFoot, 0)
        leg(hips, pose.rightFoot, 2)

        for (i in 0 until Bone.COUNT) (of(i) * Frame.at(j[i] * -1f)).m.copyInto(bones, i * 12)
        cast()
    }

    /** One arm, always as the right one; [flip] puts it on the other side. */
    private fun arm(chest: Frame, head: Frame, pose: ArmPose, shrug: Float, first: Int, flip: Boolean) {
        val upperAtRest = (build.elbow - build.shoulder)
        val foreAtRest = (build.wrist - build.elbow)
        val restHinge = (V3(0f, 0f, -1f) cross upperAtRest.unit).unit
        val from = chest.place(build.shoulder + V3(-0.02f, 0.075f, 0f) * shrug)
        val target = chest.place(pose.at).toward(head.place(pose.at), pose.onHead).let { clear(chest, head, it) }
        val pole = chest.turn(pose.elbow)

        var fore = (target - from).unit
        var upper = fore
        var bend = from
        var hinge = restHinge
        var scale = 1f
        // The wrist is where the palm is not, so the first answer is only good enough to say which way the hand lies.
        repeat(3) {
            val to = target - fore * AvatarBuild.PALM - from
            val a0 = upperAtRest.length
            val b0 = foreAtRest.length
            val far = to.length
            // An arm that is asked for a little too much gives a little, as soft things do.
            scale = (far / ((a0 + b0) * 0.985f)).coerceIn(1f, if (build.plush) 1.12f else 1.05f)
            val a = a0 * scale
            val b = b0 * scale
            val d = far.coerceIn(abs(a - b) + 0.12f, (a + b) * 0.995f)
            val way = to.unit
            val side = pole.across(way).unit
            val c = ((a * a + d * d - b * b) / (2f * a * d)).coerceIn(-1f, 1f)
            bend = from + way * (a * c) + side * (a * sqrt(1f - c * c))
            upper = (bend - from).unit
            fore = (from + way * d - bend).unit
            hinge = (side cross way).unit
        }
        val up = Frame.between(upperAtRest.unit, restHinge, upper, hinge.across(upper).unit)
        val along = Frame.between(foreAtRest.unit, restHinge.across(foreAtRest.unit).unit, fore, hinge.across(fore).unit)

        // The forearm turns half of the way the palm does, the hand all of it.
        val palmNow = hinge.across(fore).unit
        val wanted = chest.turn(pose.palm).across(fore)
        val sure = (wanted.length * 1.6f).coerceIn(0f, 1f)
        val twist = atan2((palmNow cross wanted) dot fore, palmNow dot wanted).coerceIn(-2.3f, 2.3f) * sure
        val lower = Frame.about(fore, twist * 0.5f) * along
        val palm = Frame.about(fore, twist).turn(palmNow)
        val hand = Frame.about((fore cross palm).unit, pose.flex) * Frame.about(fore, twist) * along

        val wristAt = bend + fore * (foreAtRest.length * scale)
        val frames = arrayOf(Frame.at(from) * up, Frame.at(bend) * lower, Frame.at(wristAt) * hand)
        frames.forEachIndexed { i, frame -> world[Bone.UPPER + first + i] = if (flip) frame.mirrored() else frame }

        val lie = foreAtRest.unit
        val inside = restHinge.across(lie).unit
        val curl = (lie cross inside).unit
        fun finger(which: Int, turn: Frame) {
            val at = build.joints[Bone.INDEX + 3 + which] - build.wrist
            val frame = frames[2] * Frame.at(at) * turn
            world[Bone.INDEX + first + which] = if (flip) frame.mirrored() else frame
        }
        finger(0, Frame.about(curl, 1.45f * pose.index))
        finger(1, Frame.about(curl, 1.45f * pose.fingers))
        val outer = frames[2] * Frame.at(build.joints[Bone.OUTER + 1] - build.wrist) * Frame.about(curl, 1.45f * pose.outer)
        world[Bone.OUTER + first / 3] = if (flip) outer.mirrored() else outer
        finger(2, Frame.about(inside, 0.75f * (-pose.thumb).coerceAtLeast(0f)) * Frame.about(lie, 0.9f * pose.thumb.coerceAtLeast(0f)))
    }

    /** [p] moved out of the head and the trunk, for a hand lies on them and not in them. */
    private fun clear(chest: Frame, head: Frame, p: V3): V3 {
        fun out(p: V3, a: V3, b: V3, r: Float): V3 {
            val ba = b - a
            val h = (((p - a) dot ba) / (ba dot ba).coerceAtLeast(1e-6f)).coerceIn(0f, 1f)
            val away = p - (a + ba * h)
            val far = away.length
            return if (far >= r) p else p + away.unit * (r - far)
        }
        val margin = if (build.plush) 0.055f else 0.075f
        return out(
            out(p, chest.place(build.trunkLow), chest.place(build.trunkHigh), build.trunkRound + margin),
            head.place(build.headLow), head.place(build.headHigh), build.headRound + margin,
        )
    }

    /** From the hip to where the foot stands. Short plush legs grow and shrink a little as they bear weight. */
    private fun leg(hips: Frame, foot: FootPose, first: Int) {
        val hipJoint = build.joints[Bone.LEG + first]
        val ankle = build.joints[Bone.FOOT + first]
        if (!build.plush) {
            world[Bone.LEG + first] = hips * Frame.at(hipJoint - build.joints[Bone.HIPS])
            world[Bone.FOOT + first] = hips * Frame.at(ankle - build.joints[Bone.HIPS])
            world[Bone.TOES + first / 2] = hips * Frame.at(build.joints[Bone.TOES + first / 2] - build.joints[Bone.HIPS])
            return
        }
        val from = hips.place(hipJoint - build.joints[Bone.HIPS])
        val rest = ankle - hipJoint
        val now = foot.at - from
        val grown = (now.length / rest.length).coerceIn(0.55f, 1.35f)
        val yaw = Frame.turned(foot.yaw)
        val front = yaw.turn(V3(0f, 0f, 1f))
        val way = now.unit
        val turn = Frame.between(rest.unit, V3(0f, 0f, 1f).across(rest.unit).unit, way, front.across(way).unit)
        // Longer only along itself.
        val r = rest.unit
        val k = grown - 1f
        val stretch = Frame(
            floatArrayOf(
                1f + k * r.x * r.x, k * r.x * r.y, k * r.x * r.z, 0f,
                k * r.y * r.x, 1f + k * r.y * r.y, k * r.y * r.z, 0f,
                k * r.z * r.x, k * r.z * r.y, 1f + k * r.z * r.z, 0f,
            ),
        )
        world[Bone.LEG + first] = Frame.at(from) * turn * stretch
        val sole = Frame.at(foot.at) * Frame.turned(foot.yaw, foot.pitch)
        world[Bone.FOOT + first] = sole
        // Toes stay on the floor while the heel leaves it.
        world[Bone.TOES + first / 2] = sole * Frame.at(build.joints[Bone.TOES + first / 2] - ankle) * Frame.turned(0f, -foot.toes - 0.8f * foot.pitch.coerceAtLeast(0f))
    }

    private fun cast() {
        val j = build.joints
        fun line(i: Int, a: V3, b: V3, r: Float) {
            floatArrayOf(a.x, a.y, a.z, r, b.x, b.y, b.z, 0f).copyInto(blocks, i * 8)
        }
        line(0, carried(Bone.HEAD, build.headLow), carried(Bone.HEAD, build.headHigh), build.headRound)
        line(1, carried(Bone.CHEST, build.trunkHigh), carried(Bone.HIPS, build.trunkLow), build.trunkRound)
        for (side in 0..1) {
            val first = side * 3
            val elbow = j[Bone.FORE + first]
            val wrist = j[Bone.HAND + first]
            line(2 + side * 2, carried(Bone.UPPER + first, j[Bone.UPPER + first]), carried(Bone.UPPER + first, elbow), build.upperRound)
            line(3 + side * 2, carried(Bone.FORE + first, elbow), carried(Bone.HAND + first, wrist + (wrist - elbow) * 0.55f), build.foreRound)
            val leg = Bone.LEG + side * 2
            line(6 + side, carried(leg, j[leg]), carried(leg + 1, j[leg + 1]), if (build.plush) build.upperRound * 1.1f else 0f)
        }
    }
}
