package com.mobilefork.hermesagent.ui.agents

import android.content.Context
import android.opengl.GLES30
import androidx.annotation.RawRes
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.data.AvatarBody
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** Everything one picture of a character is drawn from. Filled on the main thread, drawn on the studio's. */
internal class AvatarFrame {
    var body = AvatarBody.Puf
    var finish = AvatarFinish.Cream
    val bones = FloatArray(Bone.COUNT * 12)
    val blocks = FloatArray(64)
    val flow = FloatArray(Bone.COUNT * 3)

    /** The face as the shaders take it: see avatar_common.glsl. */
    val mouth = FloatArray(8)
    val lids = FloatArray(4)
    val look = FloatArray(4)
    val belly = FloatArray(3)
    var breath = 0f
    val feet = FloatArray(12)

    /** The camera: how much of the height it sees at the character, what height it looks at, and the shape of the picture. */
    var tall = 2.7f
    var level = 1.12f
    var aspect = 1f

    /** The light the room throws back, in linear light: 1 is a white room. */
    val room = floatArrayOf(1f, 1f, 1f)

    fun pose(motion: AvatarMotion) {
        motion.rig.bones.copyInto(bones)
        motion.rig.blocks.copyInto(blocks)
        motion.flow.copyInto(flow)
        val m = motion.mouth
        mouth[0] = m.open; mouth[1] = m.wide; mouth[2] = m.round; mouth[3] = m.teeth
        mouth[4] = m.tongue; mouth[5] = motion.smile; mouth[6] = motion.face.pose.skew; mouth[7] = motion.face.pose.glow
        lids[0] = motion.lidLeft; lids[1] = motion.lidRight; lids[2] = motion.joy; lids[3] = motion.brow
        look[0] = motion.browTilt; look[1] = motion.gazeX; look[2] = motion.gazeY
        belly[0] = motion.belly.x; belly[1] = motion.belly.y; belly[2] = motion.belly.z
        breath = motion.breath * 0.012f
        val build = motion.build
        val hips = motion.rig.carried(Bone.HIPS, build.joints[Bone.HIPS])
        fun shade(slot: Int, at: V3, size: Float, height: Float) {
            feet[slot * 4] = at.x; feet[slot * 4 + 1] = at.z; feet[slot * 4 + 2] = size; feet[slot * 4 + 3] = height
        }
        if (build.plush) {
            for (side in 0..1) {
                val ankle = build.joints[Bone.FOOT + side * 2]
                val foot = motion.rig.carried(Bone.FOOT + side * 2, ankle)
                shade(side, foot + V3(0f, 0f, 0.08f), 0.26f, foot.y - ankle.y)
            }
            shade(2, hips, build.shadow, 0f)
        } else {
            // It touches nothing: one soft shade under it, and the light it throws down.
            for (side in 0..1) shade(side, V3.Zero, 0.01f, 9f)
            shade(2, hips, build.shadow, 0.1f)
        }
    }
}

/**
 * Draws the characters in OpenGL ES 3: a skinned body lit as in a studio, with the shadows its parts throw on one
 * another and on the floor, fur grown in layers from its skin, and wet eyes under real lids. Belongs to the one thread whose context it was made in.
 */
internal class AvatarRenderer(private val context: Context) {
    private class Program(val id: Int) {
        private val places = HashMap<String, Int>()
        fun at(name: String): Int = places.getOrPut(name) { GLES30.glGetUniformLocation(id, name) }
    }

    /** [array]: the body as it was built. [coat] and [kept]: its furry points as the present picture needs them. */
    private class Model(val mesh: AvatarMesh, val array: Int, val coat: Int, val kept: Int) {
        val fur = mesh.parts.filter { it.material == AvatarMesh.FUR }
        val solid = mesh.parts.filter { it.material != AvatarMesh.FUR && it.material != AvatarMesh.GLASS }
        val glass = mesh.parts.filter { it.material == AvatarMesh.GLASS }
    }

    private val skin: Program
    private val shade: Program
    private val furry: Program
    private val solid: Program
    private val eye: Program
    private val floor: Program
    private val strands: Int
    private val ball: Int
    private val ballCount: Int
    private val nothing: Int
    private val models = HashMap<AvatarBody, Model>()
    private val camera = FloatArray(16)
    private val from = FloatArray(3)
    private val sun = FloatArray(16)
    private val sunMap: Int
    private val sunSheet: Int
    private val whole = IntArray(1)

    init {
        val common = text(R.raw.avatar_common)
        val face = common + text(R.raw.avatar_face)
        val body = face + text(R.raw.avatar_body)
        val nothingMore = common + text(R.raw.avatar_nothing_fragment)
        skin = program(body + text(R.raw.avatar_skin_vertex), nothingMore, "oFirst", "oLast")
        shade = program(body + text(R.raw.avatar_shade_vertex), nothingMore)
        furry = program(common + text(R.raw.avatar_fur_vertex), face + text(R.raw.avatar_fur_fragment))
        solid = program(body + text(R.raw.avatar_solid_vertex), face + text(R.raw.avatar_solid_fragment))
        eye = program(common + text(R.raw.avatar_eye_vertex), common + text(R.raw.avatar_eye_fragment))
        floor = program(common + text(R.raw.avatar_floor_vertex), common + text(R.raw.avatar_floor_fragment))
        strands = strands()
        nothing = one { GLES30.glGenVertexArrays(1, it, 0) }
        val (array, count) = ball()
        ball = array
        ballCount = count
        sunMap = one { GLES30.glGenTextures(1, it, 0) }
        sunSheet = one { GLES30.glGenFramebuffers(1, it, 0) }
        sunSheet()
    }

    /** What the key light sees goes on a sheet of its own; asked about a place on it, it answers lit or not. */
    private fun sunSheet() {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + SUN_SLOT)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, sunMap)
        GLES30.glTexStorage2D(GLES30.GL_TEXTURE_2D, 1, GLES30.GL_DEPTH_COMPONENT16, SUN_SIZE, SUN_SIZE)
        for ((name, value) in listOf(
            GLES30.GL_TEXTURE_MIN_FILTER to GLES30.GL_LINEAR, GLES30.GL_TEXTURE_MAG_FILTER to GLES30.GL_LINEAR,
            GLES30.GL_TEXTURE_WRAP_S to GLES30.GL_CLAMP_TO_EDGE, GLES30.GL_TEXTURE_WRAP_T to GLES30.GL_CLAMP_TO_EDGE,
            GLES30.GL_TEXTURE_COMPARE_MODE to GLES30.GL_COMPARE_REF_TO_TEXTURE, GLES30.GL_TEXTURE_COMPARE_FUNC to GLES30.GL_LEQUAL,
        )) GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, name, value)
        GLES30.glGetIntegerv(GLES30.GL_FRAMEBUFFER_BINDING, whole, 0)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, sunSheet)
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT, GLES30.GL_TEXTURE_2D, sunMap, 0)
        GLES30.glDrawBuffers(1, intArrayOf(GLES30.GL_NONE), 0)
        check(GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE) { "No sheet for shadows" }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, whole[0])
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
    }

    /** Draws [frame] over the whole of the current surface, [width] by [height]. No more than [layers] of fur. */
    fun draw(frame: AvatarFrame, width: Int, height: Int, layers: Int) {
        val model = models.getOrPut(frame.body) { load(AvatarMesh.of(context, frame.body)) }
        val dense = height / frame.tall
        // Shorter fur on the screen needs fewer layers, and its hairs are drawn thicker so they do not shimmer.
        val build = model.mesh.build
        val shells = (dense * build.coat[0].coerceAtLeast(0.08f)).toInt().coerceIn(10, layers)
        val grain = (dense / 30f).coerceIn(3f, build.grain)
        look(frame)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glDepthMask(true)
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)
        light(model, frame)
        if (model.fur.isNotEmpty()) comb(model, frame)
        GLES30.glViewport(0, 0, width, height)
        GLES30.glClearColor(0f, 0f, 0f, 0f)
        GLES30.glDepthMask(true)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)

        // The shade on the floor lies under everything.
        begin(floor, frame, model.mesh.build)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glUniform4fv(floor.at("uFeet"), 3, frame.feet, 0)
        val light = frame.finish.color
        if (!build.plush) GLES30.glUniform4f(floor.at("uFloorLight"), light[0] * 0.4f, light[1] * 0.4f, light[2] * 0.4f, 0.45f)
        else GLES30.glUniform4f(floor.at("uFloorLight"), 0f, 0f, 0f, 0f)
        GLES30.glBindVertexArray(nothing)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)

        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glDisable(GLES30.GL_BLEND)
        if (model.solid.isNotEmpty()) {
            begin(solid, frame, model.mesh.build)
            GLES30.glBindVertexArray(model.array)
            for (part in model.solid) {
                GLES30.glUniform1i(solid.at("uMaterial"), part.material)
                GLES30.glDrawElements(GLES30.GL_TRIANGLES, part.count, GLES30.GL_UNSIGNED_SHORT, part.first * 2)
            }
        }
        if (model.fur.isNotEmpty()) {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, strands)
            // The skin first, then the eyes set in it, and the hair over both.
            begin(furry, frame, model.mesh.build)
            GLES30.glUniform1i(furry.at("uStrands"), 0)
            GLES30.glUniform1f(furry.at("uShells"), shells.toFloat())
            GLES30.glUniform2f(furry.at("uGrain"), grain, 0.50f)
            GLES30.glBindVertexArray(model.coat)
            hair(model, 1)

            begin(eye, frame, build)
            GLES30.glUniform1i(eye.at("uStrands"), 0)
            GLES30.glUniform2f(eye.at("uGrain"), grain, 0.50f)
            GLES30.glBindVertexArray(ball)
            GLES30.glUniform1f(eye.at("uLidsPass"), 0f)
            GLES30.glDrawElementsInstanced(GLES30.GL_TRIANGLES, ballCount, GLES30.GL_UNSIGNED_SHORT, 0, 2)
            GLES30.glDisable(GLES30.GL_CULL_FACE)
            GLES30.glUniform1f(eye.at("uLidsPass"), 1f)
            GLES30.glDrawElementsInstanced(GLES30.GL_TRIANGLES, ballCount, GLES30.GL_UNSIGNED_SHORT, 0, 2)
            GLES30.glEnable(GLES30.GL_CULL_FACE)

            GLES30.glUseProgram(furry.id)
            GLES30.glBindVertexArray(model.coat)
            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFuncSeparate(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA, GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
            hair(model, shells)
            GLES30.glDisable(GLES30.GL_BLEND)
        }
        if (model.glass.isNotEmpty()) {
            // Glass comes last, over all that is seen through it.
            begin(solid, frame, build)
            GLES30.glBindVertexArray(model.array)
            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
            GLES30.glDepthMask(false)
            GLES30.glUniform1i(solid.at("uMaterial"), AvatarMesh.GLASS)
            for (part in model.glass) GLES30.glDrawElements(GLES30.GL_TRIANGLES, part.count, GLES30.GL_UNSIGNED_SHORT, part.first * 2)
            GLES30.glDepthMask(true)
            GLES30.glDisable(GLES30.GL_BLEND)
        }
        GLES30.glBindVertexArray(0)
    }

    /** Draws the body from where the key light stands, for the shadows its parts throw. */
    private fun light(model: Model, frame: AvatarFrame) {
        // Looking along the light, [SUN_SPAN] to each side of the middle of the body.
        val k = V3(KEY_X, KEY_Y, KEY_Z).unit
        val side = (V3(0f, 1f, 0f) cross k).unit
        val up = k cross side
        val middle = V3(frame.feet[8], 1.12f, frame.feet[9])
        val s = 1f / SUN_SPAN
        sun.fill(0f)
        for ((row, axis) in arrayOf(side * s, up * s, k * -s).withIndex()) {
            sun[row] = axis.x; sun[4 + row] = axis.y; sun[8 + row] = axis.z
            sun[12 + row] = -(axis dot middle)
        }
        sun[15] = 1f
        GLES30.glGetIntegerv(GLES30.GL_FRAMEBUFFER_BINDING, whole, 0)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, sunSheet)
        GLES30.glViewport(0, 0, SUN_SIZE, SUN_SIZE)
        GLES30.glClear(GLES30.GL_DEPTH_BUFFER_BIT)
        begin(shade, frame, model.mesh.build)
        GLES30.glBindVertexArray(model.array)
        for (part in model.fur + model.solid) GLES30.glDrawElements(GLES30.GL_TRIANGLES, part.count, GLES30.GL_UNSIGNED_SHORT, part.first * 2)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, whole[0])
    }

    /** Moves and lights every furry point once, and keeps the answers for all the layers of hair to come. */
    private fun comb(model: Model, frame: AvatarFrame) {
        begin(skin, frame, model.mesh.build)
        GLES30.glUniform3fv(skin.at("uFlow"), Bone.COUNT, frame.flow, 0)
        GLES30.glBindVertexArray(model.array)
        GLES30.glEnable(GLES30.GL_RASTERIZER_DISCARD)
        GLES30.glBindBufferBase(GLES30.GL_TRANSFORM_FEEDBACK_BUFFER, 0, model.kept)
        GLES30.glBeginTransformFeedback(GLES30.GL_POINTS)
        GLES30.glDrawArrays(GLES30.GL_POINTS, 0, model.mesh.furry)
        GLES30.glEndTransformFeedback()
        GLES30.glBindBufferBase(GLES30.GL_TRANSFORM_FEEDBACK_BUFFER, 0, 0)
        GLES30.glDisable(GLES30.GL_RASTERIZER_DISCARD)
    }

    private fun hair(model: Model, layers: Int) {
        for (part in model.fur) GLES30.glDrawElementsInstanced(GLES30.GL_TRIANGLES, part.count, GLES30.GL_UNSIGNED_SHORT, part.first * 2, layers)
    }

    /** Turns to [program] with all that the shaders have in common. A name one of them does not use is no harm. */
    private fun begin(program: Program, frame: AvatarFrame, build: AvatarBuild) {
        GLES30.glUseProgram(program.id)
        GLES30.glUniformMatrix4fv(program.at("uCamera"), 1, false, camera, 0)
        GLES30.glUniform3fv(program.at("uEye"), 1, from, 0)
        GLES30.glUniform4fv(program.at("uBones"), Bone.COUNT * 3, frame.bones, 0)
        GLES30.glUniform4fv(program.at("uBlocks"), 16, frame.blocks, 0)
        GLES30.glUniform1i(program.at("uShadow"), SUN_SLOT)
        GLES30.glUniformMatrix4fv(program.at("uSun"), 1, false, sun, 0)
        GLES30.glUniform4fv(program.at("uEyeAt"), 1, build.eye, 0)
        GLES30.glUniform4fv(program.at("uMouthAt"), 1, build.mouth, 0)
        GLES30.glUniform4fv(program.at("uMouth"), 2, frame.mouth, 0)
        GLES30.glUniform4fv(program.at("uLids"), 1, frame.lids, 0)
        GLES30.glUniform4fv(program.at("uLook"), 1, frame.look, 0)
        GLES30.glUniform3fv(program.at("uColor"), 1, frame.finish.color, 0)
        GLES30.glUniform3fv(program.at("uSecond"), 1, frame.finish.second, 0)
        GLES30.glUniform3fv(program.at("uIris"), 1, frame.finish.iris, 0)
        GLES30.glUniform3fv(program.at("uRoot"), 1, frame.finish.root, 0)
        GLES30.glUniform3fv(program.at("uPale"), 1, frame.finish.pale, 0)
        GLES30.glUniform3fv(program.at("uSkin"), 1, frame.finish.skin, 0)
        GLES30.glUniform3fv(program.at("uCloth"), 1, frame.finish.cloth, 0)
        GLES30.glUniform3fv(program.at("uTrim"), 1, frame.finish.trim, 0)
        GLES30.glUniform3fv(program.at("uRoom"), 1, frame.room, 0)
        GLES30.glUniform4fv(program.at("uCoat"), 1, build.coat, 0)
        GLES30.glUniform1f(program.at("uFlesh"), if (build.plush) 1f else 0f)
        GLES30.glUniform1f(program.at("uSpan"), AvatarMesh.SPAN)
        GLES30.glUniform2f(program.at("uBreath"), frame.breath, frame.mouth[0] * build.jaw)
        GLES30.glUniform3fv(program.at("uBelly"), 1, frame.belly, 0)
    }

    /** The camera stands a little above, in front, as far as it takes to see [AvatarFrame.tall] through a long lens. */
    private fun look(frame: AvatarFrame) {
        val lens = tan(LENS / 2f)
        val far = frame.tall / 2f / lens
        val c = cos(PITCH)
        val s = sin(PITCH)
        from[0] = 0f
        from[1] = frame.level + s * far
        from[2] = c * far
        val f = 1f / lens
        val near = far - 3f
        val end = far + 3f
        val a = (end + near) / (near - end)
        val b = 2f * end * near / (near - end)
        // Rows of the view: right, up, and away from the character; written out because the camera only ever tilts.
        val up = -(c * from[1] - s * from[2])
        val back = -(s * from[1] + c * from[2])
        camera.fill(0f)
        camera[0] = f / frame.aspect
        camera[5] = f * c; camera[6] = a * s; camera[7] = -s
        camera[9] = -f * s; camera[10] = a * c; camera[11] = -c
        camera[13] = f * up; camera[14] = a * back + b; camera[15] = -back
    }

    private fun load(mesh: AvatarMesh): Model {
        val array = one { GLES30.glGenVertexArrays(1, it, 0) }
        GLES30.glBindVertexArray(array)
        fill(GLES30.GL_ARRAY_BUFFER, mesh.points)
        val triangles = fill(GLES30.GL_ELEMENT_ARRAY_BUFFER, mesh.triangles)
        val stride = AvatarMesh.STRIDE
        GLES30.glVertexAttribPointer(0, 4, GLES30.GL_SHORT, true, stride, 0)
        GLES30.glVertexAttribPointer(1, 4, GLES30.GL_BYTE, true, stride, 8)
        GLES30.glVertexAttribPointer(2, 4, GLES30.GL_BYTE, true, stride, 12)
        GLES30.glVertexAttribIPointer(3, 4, GLES30.GL_UNSIGNED_BYTE, stride, 16)
        GLES30.glVertexAttribPointer(4, 4, GLES30.GL_UNSIGNED_BYTE, true, stride, 20)
        GLES30.glVertexAttribPointer(5, 4, GLES30.GL_UNSIGNED_BYTE, true, stride, 24)
        for (i in 0..5) GLES30.glEnableVertexAttribArray(i)
        // The coat as it is in each picture, with the same triangles over it.
        val coat = one { GLES30.glGenVertexArrays(1, it, 0) }
        val kept = one { GLES30.glGenBuffers(1, it, 0) }
        GLES30.glBindVertexArray(coat)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, kept)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, mesh.furry.coerceAtLeast(1) * KEPT, null, GLES30.GL_DYNAMIC_COPY)
        for (i in 0..3) {
            GLES30.glVertexAttribPointer(i, 4, GLES30.GL_SHORT, true, KEPT, i * 8)
            GLES30.glEnableVertexAttribArray(i)
        }
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, triangles)
        GLES30.glBindVertexArray(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        return Model(mesh, array, coat, kept)
    }

    private fun ball(): Pair<Int, Int> {
        val around = 40
        val down = 26
        val points = direct((around + 1) * (down + 1) * 12)
        for (i in 0..down) for (j in 0..around) {
            val a = i * PI.toFloat() / down
            val b = j * 2f * PI.toFloat() / around
            points.putFloat(sin(a) * cos(b)).putFloat(sin(a) * sin(b)).putFloat(cos(a))
        }
        val count = around * down * 6
        val triangles = direct(count * 2)
        for (i in 0 until down) for (j in 0 until around) {
            val p = i * (around + 1) + j
            for (corner in intArrayOf(p, p + around + 1, p + 1, p + 1, p + around + 1, p + around + 2)) triangles.putShort(corner.toShort())
        }
        points.flip()
        triangles.flip()
        val array = one { GLES30.glGenVertexArrays(1, it, 0) }
        GLES30.glBindVertexArray(array)
        fill(GLES30.GL_ARRAY_BUFFER, points)
        fill(GLES30.GL_ELEMENT_ARRAY_BUFFER, triangles)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 12, 0)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glBindVertexArray(0)
        return array to count
    }

    /** Hairs seen from above, as a block of space that repeats: how far the nearest one is, and which one it is. */
    private fun strands(): Int {
        val size = 64
        val cells = 16
        val random = kotlin.random.Random(12_345)
        val hairs = FloatArray(cells * cells * cells * 4) { random.nextFloat() }
        val block = direct(size * size * size * 2)
        val wrap = cells - 1
        for (z in 0 until size) for (y in 0 until size) for (x in 0 until size) {
            val px = (x + 0.5f) / size * cells
            val py = (y + 0.5f) / size * cells
            val pz = (z + 0.5f) / size * cells
            var best = 9f
            var who = 0f
            for (k in pz.toInt() - 1..pz.toInt() + 1) for (j in py.toInt() - 1..py.toInt() + 1) for (i in px.toInt() - 1..px.toInt() + 1) {
                val at = (((k and wrap) * cells + (j and wrap)) * cells + (i and wrap)) * 4
                val dx = i + hairs[at] - px
                val dy = j + hairs[at + 1] - py
                val dz = k + hairs[at + 2] - pz
                val far = dx * dx + dy * dy + dz * dz
                if (far < best) {
                    best = far
                    who = hairs[at + 3]
                }
            }
            block.put((sqrt(best) * 255f).toInt().coerceAtMost(255).toByte()).put((who * 255f).toInt().toByte())
        }
        block.flip()
        val texture = one { GLES30.glGenTextures(1, it, 0) }
        GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, texture)
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        GLES30.glTexImage3D(GLES30.GL_TEXTURE_3D, 0, GLES30.GL_RG8, size, size, size, 0, GLES30.GL_RG, GLES30.GL_UNSIGNED_BYTE, block)
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_3D)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        return texture
    }

    private fun fill(target: Int, data: ByteBuffer): Int {
        val buffer = one { GLES30.glGenBuffers(1, it, 0) }
        GLES30.glBindBuffer(target, buffer)
        GLES30.glBufferData(target, data.remaining(), data, GLES30.GL_STATIC_DRAW)
        return buffer
    }

    private fun direct(size: Int): ByteBuffer = ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder())

    private inline fun one(make: (IntArray) -> Unit): Int = IntArray(1).also(make)[0]

    private fun text(@RawRes id: Int): String = context.resources.openRawResource(id).bufferedReader().use { it.readText() }

    /** [kept] are the results of [vertex] that are written down instead of drawn. */
    private fun program(vertex: String, fragment: String, vararg kept: String): Program {
        fun shader(kind: Int, source: String): Int {
            val id = GLES30.glCreateShader(kind)
            GLES30.glShaderSource(id, source)
            GLES30.glCompileShader(id)
            val state = IntArray(1).also { GLES30.glGetShaderiv(id, GLES30.GL_COMPILE_STATUS, it, 0) }
            check(state[0] != 0) { "Avatar shader: ${GLES30.glGetShaderInfoLog(id)}" }
            return id
        }
        val parts = intArrayOf(shader(GLES30.GL_VERTEX_SHADER, vertex), shader(GLES30.GL_FRAGMENT_SHADER, fragment))
        val id = GLES30.glCreateProgram()
        parts.forEach { GLES30.glAttachShader(id, it) }
        if (kept.isNotEmpty()) GLES30.glTransformFeedbackVaryings(id, kept, GLES30.GL_INTERLEAVED_ATTRIBS)
        GLES30.glLinkProgram(id)
        val state = IntArray(1).also { GLES30.glGetProgramiv(id, GLES30.GL_LINK_STATUS, it, 0) }
        check(state[0] != 0) { "Avatar program: ${GLES30.glGetProgramInfoLog(id)}" }
        parts.forEach { GLES30.glDeleteShader(it) }
        return Program(id)
    }

    private companion object {
        const val LENS = 27f * PI.toFloat() / 180f

        /** The key light of avatar_common.glsl, and the sheet of shadows it throws: its size, how much it holds, and where it is bound. */
        const val KEY_X = -0.408f
        const val KEY_Y = 0.726f
        const val KEY_Z = 0.553f
        const val SUN_SIZE = 1024
        const val SUN_SPAN = 1.75f
        const val SUN_SLOT = 1

        /** Bytes of one furry point as avatar_skin_vertex.glsl writes it. */
        const val KEPT = 32
        const val PITCH = 4f * PI.toFloat() / 180f
    }
}
