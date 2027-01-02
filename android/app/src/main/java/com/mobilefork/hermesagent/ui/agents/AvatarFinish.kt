package com.mobilefork.hermesagent.ui.agents

import com.mobilefork.hermesagent.data.AvatarPreset
import kotlin.math.pow

/** What a body is made of, in linear light. */
internal class AvatarFinish(
    /** Its fur, or its light. */
    val color: FloatArray,
    /** The second colour: stripes, socks, the tips of its ears; or its shell. */
    val second: FloatArray,
    val iris: FloatArray,
    /** What shines through deep fur. */
    val root: FloatArray,
    /** What the fur pales to on its belly and around its nose. */
    val pale: FloatArray = light(color),
    /** Bare skin: inside its ears, and its nose. */
    val skin: FloatArray = second,
    /** What it wears, and the other colour of that, which is also its horns or its beak. */
    val cloth: FloatArray = white,
    val trim: FloatArray = white,
) {
    companion object {
        private val white = floatArrayOf(1f, 1f, 1f)
        private fun rgb(r: Float, g: Float, b: Float) = floatArrayOf(r, g, b)

        /** The pale side of a coat that has no second pigment: the same hair with less of it. */
        private fun light(c: FloatArray) = floatArrayOf((c[0] * 0.38f + 0.62f) * 1.04f, (c[1] * 0.38f + 0.589f) * 1.04f, (c[2] * 0.38f + 0.546f) * 1.04f)

        /** What [preset] is made of; [light] is the colour of its light, for those that have one. */
        fun of(preset: AvatarPreset, light: FloatArray): AvatarFinish = when (preset) {
            AvatarPreset.Puf -> Cream
            AvatarPreset.Nox -> Charcoal
            AvatarPreset.Volt -> AvatarFinish(light, rgb(0.80f, 0.815f, 0.84f), white, white)
            AvatarPreset.Orbi -> AvatarFinish(light, rgb(0.03f, 0.033f, 0.044f), white, white)
            AvatarPreset.Miri -> Silver
            AvatarPreset.Smoke -> Smoke
            AvatarPreset.Kit -> Red
            AvatarPreset.Slate -> Slate
            AvatarPreset.Sage -> Tawny
            AvatarPreset.Dusk -> Dusk
            AvatarPreset.Bo -> Ginger
            AvatarPreset.Peat -> Peat
            AvatarPreset.Pico -> Street
            AvatarPreset.Onyx -> Onyx
            AvatarPreset.Tex -> Ranch
            AvatarPreset.Dusty -> Dusty
            AvatarPreset.Fulg -> Ice
            AvatarPreset.Storm -> Storm
            AvatarPreset.Dawn -> Dawn
            AvatarPreset.Luno -> Night
        }

        val Cream = AvatarFinish(rgb(0.98f, 0.86f, 0.70f), rgb(0.88f, 0.52f, 0.40f), rgb(0.26f, 0.11f, 0.045f), rgb(0.80f, 0.62f, 0.48f))
        private val Charcoal = AvatarFinish(
            rgb(0.055f, 0.056f, 0.066f), rgb(0.20f, 0.20f, 0.235f), rgb(0.42f, 0.30f, 0.10f), rgb(0.8f, 0.75f, 0.8f),
            pale = rgb(0.165f, 0.165f, 0.185f),
        )

        private val Silver = AvatarFinish(
            paint(0xCFD0D6), paint(0x6B6C78), paint(0x5FA36A), rgb(0.70f, 0.66f, 0.70f), pale = paint(0xFAF7F2), skin = paint(0xE8A2A0),
            cloth = paint(0xD99A2B), trim = paint(0xF4E3C1),
        )
        private val Smoke = AvatarFinish(
            paint(0x4A4C58), paint(0x26272F), paint(0xD9A93A), rgb(0.75f, 0.72f, 0.78f), pale = paint(0xA9AAB6), skin = paint(0xB77F86),
            cloth = paint(0xB8404A), trim = paint(0xF0D9CF),
        )
        private val Red = AvatarFinish(
            paint(0xE0762E), paint(0x3A2620), paint(0x8A5A1E), rgb(0.85f, 0.55f, 0.40f), pale = paint(0xFBF1E2), skin = paint(0xB9746A),
            cloth = paint(0x2F7D6B), trim = paint(0xF3E6C8),
        )
        private val Slate = AvatarFinish(
            paint(0x66707F), paint(0x262B36), paint(0x4F9BC8), rgb(0.74f, 0.74f, 0.80f), pale = paint(0xE3E8EF), skin = paint(0x93808A),
            cloth = paint(0xE0A33C), trim = paint(0x3B2F2A),
        )
        private val Tawny = AvatarFinish(
            paint(0xC29A6B), paint(0x6E4A2C), paint(0xE0942A), rgb(0.78f, 0.62f, 0.50f), pale = paint(0xF8EEDC), skin = paint(0xC89A78),
            cloth = paint(0x7A2E3A), trim = paint(0xF0A63A),
        )
        private val Dusk = AvatarFinish(
            paint(0x55607E), paint(0x2B3149), paint(0xF0C048), rgb(0.72f, 0.72f, 0.82f), pale = paint(0xD5DAE8), skin = paint(0x8E88A0),
            cloth = paint(0xD9824A), trim = paint(0xE8B25A),
        )
        private val Ginger = AvatarFinish(
            paint(0xCB7A3A), paint(0x5A3A26), paint(0x4A2A16), rgb(0.82f, 0.58f, 0.42f), pale = paint(0xF0C896), skin = paint(0xE2A58C),
            cloth = paint(0x7C3B2A), trim = paint(0xEADBBE),
        )
        private val Peat = AvatarFinish(
            paint(0x4B3A33), paint(0x211915), paint(0x7A4A20), rgb(0.78f, 0.66f, 0.60f), pale = paint(0x8E7566), skin = paint(0x9C7568),
            cloth = paint(0x3E6E8E), trim = paint(0xD8C6A6),
        )
        private val Street = AvatarFinish(
            paint(0xCDD1DA), paint(0x5A5F70), paint(0xD98A2A), rgb(0.74f, 0.72f, 0.78f), pale = paint(0x4F9A8A), skin = paint(0x84588C),
            cloth = paint(0x9A6236), trim = paint(0xF08A32),
        )
        private val Onyx = AvatarFinish(
            paint(0x454A58), paint(0x1F222C), paint(0xE0983A), rgb(0.74f, 0.74f, 0.82f), pale = paint(0x3C8F8A), skin = paint(0x7A5496),
            cloth = paint(0xB98A4E), trim = paint(0xEE8E3A),
        )
        private val Ranch = AvatarFinish(
            paint(0xFFEBC8), paint(0x6E3C20), paint(0x3A2416), rgb(0.90f, 0.75f, 0.62f), pale = paint(0xFFF0D2), skin = paint(0x3F5A78),
            cloth = paint(0xB4282C), trim = paint(0xF5E6CC),
        )
        private val Dusty = AvatarFinish(
            paint(0xA87650), paint(0x26211F), paint(0x2E1C12), rgb(0.80f, 0.62f, 0.50f), pale = paint(0xDDB48C), skin = paint(0x7E3A2A),
            cloth = paint(0x2F7480), trim = paint(0xF0DFC0),
        )
        private val Ice = AvatarFinish(
            paint(0xCBE2EA), paint(0x7AA3B8), paint(0x2B3440), rgb(0.76f, 0.84f, 0.88f), pale = paint(0xF7FCFD), skin = paint(0xCFE2E8),
            cloth = paint(0xE58CA4), trim = paint(0xF6E6EA),
        )
        private val Storm = AvatarFinish(
            paint(0x4C6484), paint(0x2E4060), paint(0x1E2836), rgb(0.70f, 0.78f, 0.86f), pale = paint(0x9DB4CC), skin = paint(0x7F95B0),
            cloth = paint(0xE0A245), trim = paint(0xF4E8D0),
        )
        private val Dawn = AvatarFinish(
            paint(0xFFFBF4), paint(0xCFC4B4), paint(0x3A2A20), rgb(0.88f, 0.76f, 0.64f), pale = paint(0x8FA6D8), skin = paint(0xF8E6DA),
            cloth = paint(0xC0C0C0), trim = paint(0xF0F0F0),
        )
        private val Night = AvatarFinish(
            paint(0x34363E), paint(0x111216), paint(0x14151A), rgb(0.76f, 0.74f, 0.78f), pale = paint(0xE8DCA8), skin = paint(0x41444C),
            cloth = paint(0xC0C0C0), trim = paint(0xF0F0F0),
        )

        /** A colour as it is written for a screen, in linear light. */
        private fun paint(hex: Int) = FloatArray(3) { i -> ((hex shr (16 - 8 * i) and 0xFF) / 255f).let { if (it <= 0.04045f) it / 12.92f else ((it + 0.055f) / 1.055f).pow(2.4f) } }
    }
}
