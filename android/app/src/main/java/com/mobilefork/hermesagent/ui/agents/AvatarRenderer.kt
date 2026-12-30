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
    val blocks = FloatArray(48)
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

/** What a body is made of, in linear light: its fur or its light, its second colour, its eyes, and what shines through deep fur. */
internal class AvatarFinish(val color: FloatArray, val second: FloatArray, val iris: FloatArray, val root: FloatArray) {
    companion object {
        private val none = floatArrayOf(1f, 1f, 1f)
        val Cream = AvatarFinish(floatArrayOf(0.98f, 0.86f, 0.70f), floatArrayOf(0.88f, 0.52f, 0.40f), floatArrayOf(0.26f, 0.11f, 0.045f), floatArrayOf(0.80f, 0.62f, 0.48f))
        val Charcoal = AvatarFinish(floatArrayOf(0.055f, 0.056f, 0.066f), floatArrayOf(0.20f, 0.20f, 0.235f), floatArrayOf(0.42f, 0.30f, 0.10f), floatArrayOf(0.8f, 0.75f, 0.8f))

        fun porcelain(light: FloatArray) = AvatarFinish(light, floatArrayOf(0.80f, 0.815f, 0.84f), none, none)
        fun graphite(light: FloatArray) = AvatarFinish(light, floatArrayOf(0.030f, 0.033f, 0.044f), none, none)
    }
}

/**
 * Draws the characters in OpenGL ES 3: a skinned body lit as in a studio, fur grown in layers from its skin,
 * wet eyes under real lids, and a soft shade on the floor. Belongs to the one thread whose context it was made in.
 */
internal class AvatarRenderer(private val context: Context) {
    private class Program(val id: Int) {
        private val places = HashMap<String, Int>()
        fun at(name: String): Int = places.getOrPut(name) { GLES30.glGetUniformLocation(id, name) }
    }

    private class Model(val mesh: AvatarMesh, val array: Int) {
        val fur = mesh.parts.filter { it.material == AvatarMesh.FUR }
        val solid = mesh.parts.filter { it.material != AvatarMesh.FUR }
    }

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

    init {
        val common = text(R.raw.avatar_common)
        val body = common + text(R.raw.avatar_body)
        val face = common + text(R.raw.avatar_face)
        furry = program(body + text(R.raw.avatar_fur_vertex), face + text(R.raw.avatar_fur_fragment))
        solid = program(body + text(R.raw.avatar_solid_vertex), face + text(R.raw.avatar_solid_fragment))
        eye = program(common + text(R.raw.avatar_eye_vertex), common + text(R.raw.avatar_eye_fragment))
        floor = program(common + text(R.raw.avatar_floor_vertex), common + text(R.raw.avatar_floor_fragment))
        strands = strands()
        nothing = one { GLES30.glGenVertexArrays(1, it, 0) }
        val (array, count) = ball()
        ball = array
        ballCount = count
    }

    /** Draws [frame] over the whole of the current surface, [width] by [height]. No more than [layers] of fur. */
    fun draw(frame: AvatarFrame, width: Int, height: Int, layers: Int) {
        val model = models.getOrPut(frame.body) { load(AvatarMesh.of(context, frame.body)) }
        val dense = height / frame.tall
        // Shorter fur on the screen needs fewer layers, and its hairs are drawn thicker so they do not shimmer.
        val shells = (dense * FUR).toInt().coerceIn(10, layers)
        val grain = (dense / 34f).coerceIn(3f, 6f)
        look(frame)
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
        if (frame.body == AvatarBody.Volt) GLES30.glUniform4f(floor.at("uFloorLight"), light[0] * 0.4f, light[1] * 0.4f, light[2] * 0.4f, 0.45f)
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
            GLES30.glUniform1f(furry.at("uFur"), FUR)
            GLES30.glUniform2f(furry.at("uGrain"), grain, 0.50f)
            GLES30.glUniform3fv(furry.at("uFlow"), Bone.COUNT, frame.flow, 0)
            GLES30.glBindVertexArray(model.array)
            hair(model, 1)

            begin(eye, frame, model.mesh.build)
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
            GLES30.glBindVertexArray(model.array)
            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFuncSeparate(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA, GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
            hair(model, shells)
            GLES30.glDisable(GLES30.GL_BLEND)
        }
        GLES30.glBindVertexArray(0)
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
        GLES30.glUniform4fv(program.at("uBlocks"), 12, frame.blocks, 0)
        GLES30.glUniform4fv(program.at("uEyeAt"), 1, build.eye, 0)
        GLES30.glUniform4fv(program.at("uMouthAt"), 1, build.mouth, 0)
        GLES30.glUniform4fv(program.at("uMouth"), 2, frame.mouth, 0)
        GLES30.glUniform4fv(program.at("uLids"), 1, frame.lids, 0)
        GLES30.glUniform4fv(program.at("uLook"), 1, frame.look, 0)
        GLES30.glUniform3fv(program.at("uColor"), 1, frame.finish.color, 0)
        GLES30.glUniform3fv(program.at("uSecond"), 1, frame.finish.second, 0)
        GLES30.glUniform3fv(program.at("uIris"), 1, frame.finish.iris, 0)
        GLES30.glUniform3fv(program.at("uRoot"), 1, frame.finish.root, 0)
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
        fill(GLES30.GL_ELEMENT_ARRAY_BUFFER, mesh.triangles)
        val stride = AvatarMesh.STRIDE
        GLES30.glVertexAttribPointer(0, 4, GLES30.GL_SHORT, true, stride, 0)
        GLES30.glVertexAttribPointer(1, 4, GLES30.GL_BYTE, true, stride, 8)
        GLES30.glVertexAttribPointer(2, 4, GLES30.GL_BYTE, true, stride, 12)
        GLES30.glVertexAttribIPointer(3, 4, GLES30.GL_UNSIGNED_BYTE, stride, 16)
        GLES30.glVertexAttribPointer(4, 4, GLES30.GL_UNSIGNED_BYTE, true, stride, 20)
        GLES30.glVertexAttribPointer(5, 4, GLES30.GL_UNSIGNED_BYTE, true, stride, 24)
        for (i in 0..5) GLES30.glEnableVertexAttribArray(i)
        GLES30.glBindVertexArray(0)
        return Model(mesh, array)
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

    private fun fill(target: Int, data: ByteBuffer) {
        GLES30.glBindBuffer(target, one { GLES30.glGenBuffers(1, it, 0) })
        GLES30.glBufferData(target, data.remaining(), data, GLES30.GL_STATIC_DRAW)
    }

    private fun direct(size: Int): ByteBuffer = ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder())

    private inline fun one(make: (IntArray) -> Unit): Int = IntArray(1).also(make)[0]

    private fun text(@RawRes id: Int): String = context.resources.openRawResource(id).bufferedReader().use { it.readText() }

    private fun program(vertex: String, fragment: String): Program {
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
        GLES30.glLinkProgram(id)
        val state = IntArray(1).also { GLES30.glGetProgramiv(id, GLES30.GL_LINK_STATUS, it, 0) }
        check(state[0] != 0) { "Avatar program: ${GLES30.glGetProgramInfoLog(id)}" }
        parts.forEach { GLES30.glDeleteShader(it) }
        return Program(id)
    }

    private companion object {
        /** The longest fur, in the measure the bodies are built in. */
        const val FUR = 0.105f
        const val LENS = 20f * PI.toFloat() / 180f
        const val PITCH = 4f * PI.toFloat() / 180f
    }
}
