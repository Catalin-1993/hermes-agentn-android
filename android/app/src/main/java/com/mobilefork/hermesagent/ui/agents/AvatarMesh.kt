package com.mobilefork.hermesagent.ui.agents

import android.content.Context
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.data.AvatarBody
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap

/** One body as android/tools/avatars/build.py writes it: how it is built, and its points and triangles ready for the graphics chip. */
internal class AvatarMesh private constructor(val build: AvatarBuild, val parts: List<Part>, val points: ByteBuffer, val triangles: ByteBuffer, /** How many of the points, the first ones, carry fur. */ val furry: Int) {
    /** A stretch of triangles made of one [material]. */
    class Part(val material: Int, val first: Int, val count: Int)

    companion object {
        /** Bytes of one point: place, normal, lie of the fur, bones, their shares, and what covers it. */
        const val STRIDE = 28

        /** The largest place a point can have; they are stored as parts of it. */
        const val SPAN = 4f
        const val FUR = 0
        const val GLASS = 11

        private const val MARK = 0x32564148 // "HAV2"
        private const val HEADER = 28
        private val builds = ConcurrentHashMap<AvatarBody, AvatarBuild>()

        private fun open(context: Context, body: AvatarBody) =
            context.resources.openRawResource(
                when (body) {
                    AvatarBody.Puf -> R.raw.avatar_puf
                    AvatarBody.Volt -> R.raw.avatar_volt
                    AvatarBody.Miri -> R.raw.avatar_miri
                    AvatarBody.Kit -> R.raw.avatar_kit
                    AvatarBody.Sage -> R.raw.avatar_sage
                    AvatarBody.Bo -> R.raw.avatar_bo
                    AvatarBody.Pico -> R.raw.avatar_pico
                    AvatarBody.Tex -> R.raw.avatar_tex
                    AvatarBody.Fulg -> R.raw.avatar_fulg
                    AvatarBody.Luno -> R.raw.avatar_luno
                },
            )

        /** Only how the body is built, from the first lines of its file: all that moving it takes. */
        fun buildOf(context: Context, body: AvatarBody): AvatarBuild = builds.getOrPut(body) {
            open(context, body).use { file ->
                val head = ByteArray(HEADER).also { read(file, it) }
                val counts = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN)
                val rest = ByteArray((counts.getInt(20) + counts.getInt(16) * 3) * 4).also { read(file, it) }
                buildFrom(ByteBuffer.wrap(rest).order(ByteOrder.LITTLE_ENDIAN), counts.getInt(16), counts.getInt(20))
            }
        }

        fun of(context: Context, body: AvatarBody): AvatarMesh = open(context, body).use { read(it.readBytes()) }

        fun read(bytes: ByteArray): AvatarMesh {
            // Direct memory, because the graphics driver reads it.
            val data = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.LITTLE_ENDIAN)
            data.put(bytes).flip()
            require(data.getInt() == MARK) { "Not an avatar" }
            val points = data.getInt()
            val indices = data.getInt()
            val partCount = data.getInt()
            val jointCount = data.getInt()
            val factCount = data.getInt()
            val furry = data.getInt()
            val build = buildFrom(data, jointCount, factCount)
            val parts = List(partCount) { Part(data.getInt(), data.getInt(), data.getInt()) }
            fun next(size: Int): ByteBuffer {
                val from = data.position()
                data.position(from + size)
                return data.duplicate().apply { position(from); limit(from + size) }.slice().order(ByteOrder.LITTLE_ENDIAN)
            }
            return AvatarMesh(build, parts, next(points * STRIDE), next(indices * 2), furry)
        }

        private fun buildFrom(data: ByteBuffer, joints: Int, facts: Int): AvatarBuild {
            val known = FloatArray(facts) { data.getFloat() }
            return AvatarBuild(List(joints) { V3(data.getFloat(), data.getFloat(), data.getFloat()) }, known)
        }

        private fun read(file: java.io.InputStream, into: ByteArray) {
            var at = 0
            while (at < into.size) {
                val got = file.read(into, at, into.size - at)
                require(got > 0) { "Not an avatar" }
                at += got
            }
        }
    }
}
