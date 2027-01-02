package com.mobilefork.hermesagent.ui.agents

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private const val TAU = 2f * PI.toFloat()

/** The gestures that need single fingers, feet or the whole body at once; the plainer ones are in [perform]. [there] is 0..1: how far the act has the body. */
internal fun Ask.gesture(act: AvatarAct, t: Float, length: Float, there: Float, body: Landmarks, beat: Float) {
    val ahead = V3(-0.1f, 0.10f, 1f)
    val toBody = V3(0f, 0f, -1f)
    fun both(pose: ArmPose, other: ArmPose = pose) {
        near = pose; far = other; nearPart = there; farPart = there
    }
    fun one(pose: ArmPose) {
        near = pose; nearPart = there
    }
    /** Arms folded, one hand on the other arm. */
    fun folded() = both(
        ArmPose(V3(-0.17f, 0.84f, 0.52f), elbow = V3(1f, -0.55f, 0.1f), palm = V3(0f, 0.2f, -1f), index = 0.25f, fingers = 0.32f, thumb = -0.1f),
        ArmPose(V3(-0.15f, 0.73f, 0.55f), elbow = V3(1f, -0.55f, 0.1f), palm = V3(0f, 0.2f, -1f), index = 0.3f, fingers = 0.38f, thumb = 0f),
    )
    when (act) {
        AvatarAct.Count -> {
            // One, two, three: each finger comes up with a small beat of the hand.
            val step = length * 0.24f
            val n = ((t - 0.25f) / step).toInt().coerceIn(0, 2)
            val snap = keys((t - 0.25f - n * step).coerceAtLeast(0f), 0f, 0f, 0.10f, 1f, 0.28f, 0f)
            one(
                ArmPose(
                    body.free(0.30f, 0.16f + 0.07f * snap, 0.62f), elbow = V3(0.7f, -0.8f, -0.1f), palm = V3(-0.25f, 0f, 1f),
                    index = 0f, fingers = if (n >= 1) 0f else 1f, outer = if (n >= 2) 0f else 1f, thumb = 1f,
                ),
            )
            headPitch = 0.07f * snap
            headRoll = 0.07f * (n - 1) * there
            brow = 0.35f * there
        }
        AvatarAct.Size -> {
            // So small, and then that big.
            val wide = keys(t, 0.2f, 0f, 0.55f, 0.05f, length * 0.42f, 0.05f, length * 0.62f, 1f)
            both(ArmPose(body.free(-0.36f + 0.95f * wide, -0.10f + 0.16f * wide, 0.76f - 0.20f * wide), palm = V3(-1f, 0.05f, 0.15f), index = 0.05f, fingers = 0.10f, thumb = -0.35f))
            brow = (0.2f + 0.8f * wide) * there
            lids = 1f - (0.22f - 0.34f * wide) * there
            chestPitch = (0.08f - 0.14f * wide) * there
            open = 0.30f * wide * there
        }
        AvatarAct.Chop -> {
            // The edge of one hand into the palm of the other, on the word that matters.
            both(
                ArmPose(body.free(-0.34f, -0.06f - 0.20f * beat, 0.78f), elbow = V3(0.8f, -0.6f, -0.1f), palm = V3(-1f, 0f, 0f), index = 0.02f, fingers = 0.03f, thumb = 0f),
                ArmPose(body.free(-0.30f, -0.44f, 0.72f), palm = V3(-0.1f, 1f, 0f), flex = -0.1f, index = 0.06f, fingers = 0.10f, thumb = -0.3f),
            )
            chestPitch = 0.05f * there + 0.05f * beat
            browTilt = -0.25f * there
        }
        AvatarAct.Little -> {
            // Only this much, between finger and thumb.
            val s = 0.5f + 0.5f * sin(t * 5f)
            one(ArmPose(body.free(0.20f, 0.20f, 0.66f), elbow = V3(0.7f, -0.8f, -0.1f), palm = V3(-1f, 0.1f, 0.35f), index = 0.42f + 0.14f * s, fingers = 0.95f, thumb = 0.25f))
            lids = 1f - 0.34f * there
            headRoll = 0.13f * there
            headPitch = 0.05f * there
            smile = 0.25f * there
        }
        AvatarAct.Fine -> {
            // Finger and thumb make a ring.
            val push = keys(t, 0f, 0f, 0.30f, 0.7f, 0.45f, 1.08f, 0.62f, 1f)
            one(ArmPose(body.free(0.26f, 0.10f + 0.10f * push, 0.50f + 0.24f * push), elbow = V3(0.7f, -0.8f, -0.1f), palm = ahead, index = 0.68f, fingers = 0.10f, outer = 0f, thumb = 0.75f))
            headPitch = 0.10f * keys(t, 0.4f, 0f, 0.6f, 1f, 0.9f, 0f)
            joy = 0.45f * there
            smile = 0.4f * there
        }
        AvatarAct.Beckon -> {
            val s = 0.5f + 0.5f * sin((t - 0.3f) * 9f)
            one(ArmPose(body.free(0.22f, 0.02f, 0.78f - 0.10f * s), elbow = V3(0.6f, -0.9f, 0f), palm = V3(-0.2f, 1f, -0.35f), flex = 0.35f * s, index = 0.10f + 0.65f * s, fingers = 0.20f + 0.60f * s, outer = 0.25f + 0.50f * s, thumb = -0.2f))
            headPitch = -0.07f * there
            headRoll = -0.10f * there
            brow = 0.5f * there
            smile = 0.3f * there
            quick = true
        }
        AvatarAct.Nod -> {
            val s = sin((t * 8.5f).coerceAtMost(TAU * 2f)) * there
            headPitch = 0.16f * s + 0.03f * there
            chestPitch = 0.03f * s
            brow = 0.25f * there
            smile = 0.25f * there
        }
        AvatarAct.Salute -> {
            // Up to the brow, held, and off it with a flick.
            val off = glide((t - length * 0.55f) / 0.16f)
            val high = ArmPose(body.temple + V3(-0.06f, 0.08f, 0.08f), onHead = 1f, elbow = V3(1f, -0.25f, 0f), palm = V3(-0.35f, -0.9f, 0.2f), index = 0f, fingers = 0f, thumb = 0.2f)
            one(high.toward(ArmPose(body.free(0.50f, 0.66f, 0.62f), elbow = V3(1f, -0.4f, 0f), palm = V3(-0.2f, -0.4f, 1f), index = 0f, fingers = 0f, thumb = 0.1f), off))
            chestPitch = -0.08f * there
            headPitch = -0.05f * there + 0.08f * off * there
            hips = V3(0f, 0.015f * there, 0f)
            smile = 0.35f * there
        }
        AvatarAct.Kiss -> {
            val blow = glide((t - 0.85f) / 0.28f)
            val lips = ArmPose(body.lips, onHead = 0.95f, elbow = V3(0.8f, -0.8f, 0.1f), palm = V3(-0.1f, 0.2f, -1f), index = 0.12f, fingers = 0.16f, thumb = 0f)
            one(lips.toward(ArmPose(body.free(0.26f, 0.20f, 0.86f), elbow = V3(0.7f, -0.8f, 0f), palm = V3(-0.1f, 0.9f, 0.5f), flex = -0.3f, index = 0f, fingers = 0.03f, thumb = -0.5f), blow))
            pucker = keys(t, 0.30f, 0f, 0.55f, 1f, 1.20f, 1f, 1.50f, 0f)
            lids = 1f - keys(t, 0.35f, 0f, 0.55f, 1f, 0.85f, 1f, 1.00f, 0f)
            chestPitch = 0.10f * blow * there
            headRoll = 0.12f * there
            joy = 0.7f * there
            smile = 0.4f * there
        }
        AvatarAct.HighFive -> {
            val slap = keys(t, 0f, 0f, 0.55f, -0.25f, 0.70f, 1f, 0.95f, 0.75f)
            one(ArmPose(body.free(0.24f, 0.56f, 0.44f + 0.38f * slap), elbow = V3(0.6f, -0.8f, 0f), palm = ahead, flex = -0.1f + 0.2f * slap, index = 0f, fingers = 0.02f, outer = 0f, thumb = -0.7f))
            hips = V3(0f, 0.02f * slap, 0.05f * slap) * there
            chestPitch = 0.07f * slap * there
            joy = there
            smile = 0.6f * there
            open = 0.35f * there
            quick = true
        }
        AvatarAct.HeartHands -> {
            // Two hands, one heart.
            val s = sin(t * 6f)
            both(ArmPose(body.free(-0.455f, 0.06f + 0.02f * s, 0.78f), elbow = V3(1f, -0.35f, 0f), palm = V3(-0.9f, -0.25f, 0.1f), flex = 0.25f, index = 0.48f, fingers = 0.52f, outer = 0.55f, thumb = -0.35f))
            headRoll = 0.14f * there
            chestPitch = 0.05f * there
            joy = there
            smile = 0.6f * there
            browTilt = 0.25f * there
        }
        AvatarAct.Peace -> {
            one(ArmPose(body.free(0.50f, 0.42f, 0.50f), elbow = V3(0.6f, -0.9f, 0f), palm = ahead, index = 0f, fingers = 0.02f, outer = 1f, thumb = 1f))
            headRoll = -0.16f * there
            chestRoll = -0.05f * there
            joy = 0.8f * there
            smile = 0.6f * there
            hips = V3(-0.03f * there, 0f, 0f)
        }
        AvatarAct.FistPump -> {
            // Yes! Drawn in hard, twice.
            val pull = keys(t, 0f, 0f, 0.22f, 0f, 0.36f, 1f, 0.58f, 0.35f, 0.72f, 1f, length - 0.5f, 0.9f)
            one(ArmPose(body.free(0.20f, 0.42f - 0.52f * pull, 0.60f - 0.14f * pull), elbow = V3(0.5f, -1f, -0.3f), palm = V3(-0.6f, 0.1f, -0.8f), index = 1f, fingers = 1f, thumb = 1f))
            hips = V3(0f, -0.05f * pull * there, 0f)
            chestPitch = 0.10f * pull * there
            chestYaw = -0.14f * pull * there
            joy = 0.9f * there
            lids = 1f - 0.5f * pull * there
            smile = 0.5f * there
            open = 0.35f * pull * there
            quick = true
        }
        AvatarAct.Whisper -> {
            one(ArmPose(body.lips + V3(0.17f, 0.02f, -0.02f), onHead = 1f, elbow = V3(0.9f, -0.7f, 0f), palm = V3(-1f, 0f, -0.15f), index = 0.04f, fingers = 0.06f, outer = 0.08f, thumb = 0f))
            hipPitch = 0.10f * there
            chestPitch = 0.10f * there
            hips = V3(0f, 0f, 0.07f * there)
            headPitch = -0.08f * there
            headYaw = 0.16f * there
            lids = 1f - 0.20f * there
            // A look to each side first: nobody listening?
            away = held(t, 1.1f, 0.15f, 0.3f)
            lookX = keys(t, 0.1f, 0f, 0.25f, -1f, 0.55f, -1f, 0.70f, 1f, 0.95f, 1f)
        }
        AvatarAct.Facepalm -> {
            one(ArmPose(body.brow, onHead = 1f, elbow = V3(1f, -0.5f, 0.1f), palm = V3(-0.1f, 0f, -1f), index = 0.06f, fingers = 0.08f, thumb = -0.1f))
            headPitch = 0.20f * there
            headYaw = 0.10f * sin(t * 5f) * there * glide((t - 0.7f) / 0.3f)
            chestPitch = 0.08f * there
            lids = 1f - there
            smile = -0.25f * there
            shrug = -0.2f * there
        }
        AvatarAct.Sigh -> {
            val full = keys(t, 0f, 0f, 0.80f, 1f, 1.00f, 1f, 1.75f, -0.7f, length, 0f)
            shrug = 0.7f * full
            chestPitch = -0.09f * full
            headPitch = -0.08f * full
            hips = V3(0f, 0.018f * full, 0f)
            lids = 1f - 0.55f * there
            open = 0.22f * keys(t, 0.95f, 0f, 1.15f, 1f, 1.7f, 0f)
            pucker = 0.5f * keys(t, 0.95f, 0f, 1.15f, 1f, 1.8f, 0f)
            browTilt = 0.35f * there
        }
        AvatarAct.Proud -> {
            // Hands on its hips, chest out.
            both(ArmPose(V3(0.415f, 0.56f, 0.17f), elbow = V3(1f, 0.05f, -0.45f), palm = V3(-1f, 0f, -0.1f), flex = 0.45f, index = 0.30f, fingers = 0.35f, outer = 0.4f, thumb = -0.3f))
            chestPitch = -0.11f * there
            headPitch = -0.05f * there
            hips = V3(0.04f * there, 0.01f * there, 0f)
            smile = 0.5f * there
            joy = 0.35f * there
            brow = 0.3f * there
        }
        AvatarAct.Folded -> {
            folded()
            chestPitch = -0.05f * there
            headRoll = 0.08f * there
            nearToes = 0.55f * there * glide(sin(t * 9f) * 1.5f)
        }
        AvatarAct.RubHands -> {
            val s = sin(t * 12f)
            both(
                ArmPose(body.free(-0.47f, -0.16f + 0.07f * s, 0.72f), elbow = V3(1f, -0.5f, -0.1f), palm = V3(-1f, 0.1f, 0f), index = 0.06f, fingers = 0.10f, thumb = 0f),
                ArmPose(body.free(-0.47f, -0.16f - 0.07f * s, 0.72f), elbow = V3(1f, -0.5f, -0.1f), palm = V3(-1f, 0.1f, 0f), index = 0.06f, fingers = 0.10f, thumb = 0f),
            )
            shrug = 0.35f * there
            chestPitch = 0.07f * there
            joy = 0.5f * there
            smile = 0.5f * there
            quick = true
        }
        AvatarAct.Dance -> {
            // On the beat: hips one way, arms the other, and a foot up each time.
            val soft = held(t, length, 0.4f, 0.6f)
            val a = t * TAU / 1.04f
            val s = sin(a)
            val bob = abs(sin(a))
            hips = V3(0.075f * s, -0.040f * (1f - bob), 0f) * soft
            hipRoll = -0.09f * s * soft
            hipYaw = 0.16f * s * soft
            chestRoll = 0.13f * s * soft
            chestYaw = -0.18f * s * soft
            headRoll = -0.12f * sin(a - 0.5f) * soft
            headPitch = 0.05f * cos(a * 2f) * soft
            near = ArmPose(body.free(0.50f, -0.10f + 0.34f * s, 0.46f), elbow = V3(0.9f, -0.6f, -0.2f), palm = V3(-0.5f, 0f, 0.8f), index = 0.70f, fingers = 0.80f, thumb = 0.5f)
            far = ArmPose(body.free(0.50f, -0.10f - 0.34f * s, 0.46f), elbow = V3(0.9f, -0.6f, -0.2f), palm = V3(-0.5f, 0f, 0.8f), index = 0.70f, fingers = 0.80f, thumb = 0.5f)
            nearPart = soft
            farPart = soft
            nearFoot = V3(0.01f, 0.075f * (-s - 0.25f).coerceAtLeast(0f), 0f) * soft
            farFoot = V3(0.01f, 0.075f * (s - 0.25f).coerceAtLeast(0f), 0f) * soft
            joy = soft
            smile = 0.5f * soft
            open = 0.25f * bob * soft
            quick = true
        }
        AvatarAct.Yawn -> {
            val wide = keys(t, 0.25f, 0f, 1.05f, 1f, 1.90f, 1f, 2.45f, 0f)
            one(ArmPose(body.lips + V3(0.02f, 0.01f, 0.10f + 0.05f * wide), onHead = 1f, elbow = V3(0.9f, -0.7f, 0f), palm = V3(-0.2f, 0.1f, -1f), index = 0.08f, fingers = 0.12f, thumb = 0f))
            open = 0.95f * wide
            lids = 1f - 0.97f * glide(wide * 1.6f)
            headPitch = -0.13f * wide
            headRoll = 0.07f * wide
            chestPitch = -0.10f * wide
            shrug = 0.55f * wide
            brow = 0.6f * wide
        }
        AvatarAct.RubEyes -> {
            val a = t * 9f
            val spot = body.lids
            both(
                ArmPose(spot + V3(0.022f * cos(a), 0.022f * sin(a), 0f), onHead = 1f, elbow = V3(0.9f, -0.7f, 0.1f), palm = V3(-0.3f, 0f, -1f), index = 0.85f, fingers = 0.95f, thumb = 0.6f),
                ArmPose(spot + V3(0.022f * cos(a + 1f), 0.022f * sin(a + 1f), 0f), onHead = 1f, elbow = V3(0.9f, -0.7f, 0.1f), palm = V3(-0.3f, 0f, -1f), index = 0.85f, fingers = 0.95f, thumb = 0.6f),
            )
            lids = 1f - there
            headPitch = 0.10f * there
            smile = -0.15f * there
        }
        AvatarAct.Shake -> {
            // All of it, from the nose down, as a wet animal does; then it stands there a little surprised.
            val on = keys(t, 0.30f, 0f, 0.50f, 1f, 1.25f, 1f, 1.55f, 0f)
            val a = t * 27f
            shake = V3(0.26f * sin(a), 0.15f * sin(a - 0.9f), 0.10f * sin(a - 1.7f)) * on
            val low = keys(t, 0f, 0f, 0.30f, 1f, 1.30f, 1f, 1.65f, 0f)
            hips = V3(0f, -0.045f * low, 0f)
            chestPitch = 0.12f * low
            headPitch = 0.08f * low
            both(ArmPose(body.free(0.50f, -0.74f, 0.26f), palm = V3(-0.3f, -1f, 0f), index = 0.05f, fingers = 0.08f, thumb = -0.4f))
            lids = 1f - on
            brow = 0.8f * keys(t, 1.5f, 0f, 1.7f, 1f, length, 0f)
        }
        AvatarAct.Tiptoe -> {
            // Something up there. What is it?
            val high = keys(t, 0.1f, 0f, 0.55f, 1f, length - 0.75f, 1f, length - 0.2f, 0f)
            heels = high
            hips = V3(0.012f * sin(t * 7f) * high, 0.085f * high, 0.02f * high)
            headPitch = -0.14f * high
            chestPitch = -0.04f * high
            both(ArmPose(body.free(0.42f + 0.02f * sin(t * 7f), -0.72f, 0.06f), palm = V3(0f, -1f, 0f), flex = -0.7f, index = 0.02f, fingers = 0.04f, thumb = -0.3f))
            away = high
            lookX = 0.5f * sin(t * 2.2f)
            lookY = -0.95f
            brow = 0.7f * high
            open = 0.14f * high
        }
        AvatarAct.Balance -> {
            // On one leg, arms out, and very nearly over.
            val up = keys(t, 0.15f, 0f, 0.65f, 1f, length - 0.8f, 1f, length - 0.35f, 0f)
            val sway = (sin(t * 3.1f) + 0.5f * sin(t * 7.3f)) * up
            nearFoot = V3(0.05f, 0.155f, 0.05f) * up
            nearHeel = 0.35f * up
            hips = V3(-0.105f * up, -0.01f * up, 0f)
            hipRoll = 0.09f * up + 0.03f * sway
            chestRoll = -0.10f * up - 0.07f * sway
            headRoll = -0.05f * up + 0.06f * sway
            both(
                ArmPose(body.free(0.86f, 0.06f + 0.18f * sway, 0.26f), palm = V3(0f, -1f, 0.1f), index = 0.02f, fingers = 0.05f, thumb = -0.5f),
                ArmPose(body.free(0.86f, 0.06f - 0.18f * sway, 0.26f), palm = V3(0f, -1f, 0.1f), index = 0.02f, fingers = 0.05f, thumb = -0.5f),
            )
            away = 0.6f * up
            lookY = 0.55f
            brow = 0.5f * up
            open = 0.10f * up
            smile = 0.15f * there
        }
        AvatarAct.Kick -> {
            // A pebble only it can see.
            val back = keys(t, 0.35f, 0f, 0.80f, 1f, 0.95f, 0f)
            val hit = keys(t, 0.84f, 0f, 1.00f, 1f, 1.25f, 0.8f, 1.60f, 0f)
            nearFoot = V3(0f, 0.065f * back + 0.085f * hit, -0.14f * back + 0.20f * hit)
            nearHeel = 0.45f * back - 0.40f * hit
            hips = V3(-0.085f * there, 0f, 0.03f * back - 0.03f * hit)
            chestYaw = -0.12f * back + 0.16f * hit
            chestPitch = 0.07f * there
            near = ArmPose(body.free(0.34f, -0.84f, 0.10f - 0.26f * hit + 0.18f * back))
            far = ArmPose(body.free(0.34f, -0.84f, 0.10f + 0.34f * hit - 0.18f * back))
            nearPart = there
            farPart = there
            away = held(t, length, 0.25f, 0.5f)
            lookX = 0.3f + 0.6f * glide((t - 1.0f) / 0.3f)
            lookY = 0.85f - 0.9f * glide((t - 1.0f) / 0.5f)
            headPitch = 0.16f * keys(t, 0f, 0f, 0.3f, 1f, 1.0f, 1f, 1.4f, 0f)
        }
        else -> Unit
    }
}
