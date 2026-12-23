package com.mobilefork.hermesagent.ui.agents

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import com.mobilefork.hermesagent.data.AvatarPreset
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

private const val TAU = (2 * PI).toFloat()

/** The colour a character wears when nobody picked another. */
internal val AvatarPreset.ownColor: Color
    get() = when (this) {
        AvatarPreset.Orbi -> Color(0xFF2F6BFF)
        AvatarPreset.Nox -> Color(0xFF8E94A6)
        AvatarPreset.Volt -> Color(0xFF35E0F2)
        AvatarPreset.Puf -> Color(0xFFE9A063)
    }

/** Where a character stands on a canvas: [centre] is the middle of its picture and [half] half of that picture's side. */
internal data class Standing(val centre: Offset, val half: Float) {
    /** One unit of the measure the plush characters were modelled in. */
    val unit: Float get() = half * 2f / PlushArt.SPAN
}

/**
 * Draws a character, filling the canvas unless [at] says where it stands. The face lies on a ball that turns:
 * eyes, mouth and cheeks move across it and narrow towards its edge, and what stands behind or in front of it
 * moves by its own depth. [plush] holds the pictures of the two plush characters; the others are drawn whole.
 * [whole] brings in what a small picture has no room for, 0..1: legs under the plush characters, a body under
 * Volt, hands for Orbi and Volt, and their shadow on the floor.
 */
internal fun DrawScope.drawCharacter(character: AvatarPreset, color: Color, pose: FacePose, plush: PlushArt? = null, at: Standing? = null, whole: Float = 0f) {
    val stands = at ?: Standing(Offset(size.width / 2f, size.height / 2f), size.minDimension / 2f)
    val half = stands.half
    if (half <= 0f) return
    val feet = stands.centre
    val centre = Offset(feet.x + pose.sway * stands.unit, feet.y + pose.lift * -half)
    val furry = character == AvatarPreset.Nox || character == AvatarPreset.Puf
    if (whole > 0f) floorShadow(character, feet, half, pose, whole)
    if (whole > 0f && furry && plush != null) legs(plush, feet, centre, stands.unit)
    withTransform({
        // A plush one tips a little over its feet and bends the rest of the way in its neck; the others are all head.
        val tipped = if (furry) 0.35f * pose.roll + pose.hips else pose.roll + 0.5f * pose.hips
        rotate(Math.toDegrees(tipped.toDouble()).toFloat(), Offset(centre.x, centre.y + half * (if (furry) 0.85f else 0.6f)))
        scale(1f + pose.squash, 1f - pose.squash, Offset(centre.x, centre.y + half * 0.7f))
        val near = 1f + 0.035f * pose.lean
        scale(near, near, Offset(centre.x, centre.y + half * 0.5f))
    }) {
        val stage = Stage(this, centre, half, pose)
        when (character) {
            AvatarPreset.Orbi -> stage.orbi(color)
            AvatarPreset.Nox, AvatarPreset.Puf -> if (plush != null) stage.plush(plush)
            AvatarPreset.Volt -> { if (whole > 0f) stage.voltBody(color, whole); stage.volt(color) }
        }
        if (whole > 0f && !furry) stage.hands(color, glass = character == AvatarPreset.Orbi, shown = whole)
    }
}

/** The floor under it, felt more than seen; it grows fainter as the character lifts off. */
private fun DrawScope.floorShadow(character: AvatarPreset, feet: Offset, half: Float, pose: FacePose, whole: Float) {
    val (down, wide) = when (character) {
        AvatarPreset.Orbi -> 1.24f to 0.62f
        AvatarPreset.Volt -> 1.78f to 0.52f
        else -> 1.20f to 0.80f
    }
    val at = Offset(feet.x + pose.sway * half * 0.5f, feet.y + down * half)
    val r = wide * half * (1f - 1.5f * pose.lift)
    withTransform({ scale(1f, 0.13f, at) }) {
        drawCircle(Brush.radialGradient(0f to Color.Black.copy(alpha = 0.22f * whole), 0.6f to Color.Black.copy(alpha = 0.09f * whole), 1f to Color.Transparent, center = at, radius = r), r, at)
    }
}

internal fun Color.lighter(part: Float) = lerp(this, Color.White, part)
internal fun Color.darker(part: Float) = lerp(this, Color(0xFF05060F), part)

internal class Stage(val on: DrawScope, val c: Offset, val half: Float, val pose: FacePose) {
    /** Where a spot of the face is after the head has turned: [x] and [y] are in radii of a ball of [r]. */
    fun spot(x: Float, y: Float, r: Float, z: Float = kotlin.math.sqrt(max(0f, 1f - x * x - y * y))): Triple<Offset, Float, Float> {
        val cy = cos(pose.yaw)
        val sy = sin(pose.yaw)
        val x1 = x * cy + z * sy
        val z1 = -x * sy + z * cy
        val cp = cos(pose.pitch)
        val sp = sin(pose.pitch)
        val y1 = y * cp + z1 * sp
        val z2 = -y * sp + z1 * cp
        val near = 1f + 0.06f * z2
        return Triple(Offset(c.x + x1 * r * near, c.y + y1 * r * near), (0.45f + 0.55f * z2).coerceIn(0.2f, 1f), z2)
    }

    /** Draws [block] around the origin, placed on the face at [x], [y]. */
    inline fun at(x: Float, y: Float, r: Float, crossinline block: DrawScope.() -> Unit) {
        val (place, width, _) = spot(x, y, r)
        on.withTransform({
            translate(place.x, place.y)
            scale(width, 1f - abs(pose.pitch) * 0.12f, Offset.Zero)
        }) { block() }
    }

    // ---- shared parts ----

    /** An eye's outline: the upper lid comes down to shut it, a smile pushes the lower lid up into a crescent. */
    fun eyePath(w: Float, h: Float, open: Float, joy: Float): Path {
        val top = -h * open * (1f - 0.12f * joy)
        val bottom = h * open * (1f - 1.62f * joy)
        val k = 1.32f
        return Path().apply {
            moveTo(-w, 0f)
            cubicTo(-w, top * k * 0.62f, -w * 0.62f, top, 0f, top)
            cubicTo(w * 0.62f, top, w, top * k * 0.62f, w, 0f)
            cubicTo(w, bottom * k * 0.62f, w * 0.62f, bottom, 0f, bottom)
            cubicTo(-w * 0.62f, bottom, -w, bottom * k * 0.62f, -w, 0f)
            close()
        }
    }

    /** An eye made of light. */
    fun DrawScope.lightEye(w: Float, h: Float, open: Float, light: Color, halo: Color) {
        drawOval(
            Brush.radialGradient(0f to halo.copy(alpha = 0.55f), 1f to Color.Transparent, center = Offset.Zero, radius = h * 2f),
            Offset(-h * 2f, -h * 2f),
            Size(h * 4f, h * 4f),
        )
        drawPath(eyePath(w, h, max(open, 0.09f), pose.joy), light)
        drawPath(eyePath(w, h, max(open, 0.09f), pose.joy), light, style = Stroke(w * 0.22f, join = StrokeJoin.Round))
    }

    /** The lips as one closed line: shut it is a smile, open it makes the sound being said. */
    fun mouthPath(w: Float): Path {
        val m = pose.mouth
        val reach = w * (0.86f + 0.30f * m.wide - 0.46f * m.round + 0.14f * pose.smile - 0.12f * pose.busy)
        val corner = -w * 0.20f * pose.smile * (1f - 0.5f * m.round)
        val lopsided = w * 0.16f * pose.skew * (1f - m.open)
        val left = corner - lopsided.coerceAtLeast(0f)
        val right = corner + lopsided.coerceAtMost(0f)
        val sag = w * 0.46f * pose.smile * (1f - 0.6f * m.round)
        val open = m.open * w * 0.86f
        val top = sag * (1f - 0.75f * m.open) - open * (0.42f + 0.25f * m.round)
        val bottom = sag + open * 1.75f
        val soft = 0.50f + 0.14f * m.round
        return Path().apply {
            moveTo(-reach, left)
            cubicTo(-reach * soft, top, reach * soft, top, reach, right)
            cubicTo(reach * (soft + 0.38f), bottom, -reach * (soft + 0.38f), bottom, -reach, left)
            close()
        }
    }

    /** A mouth of flesh: dark inside, with a tongue, and teeth where the sound shows them. */
    fun DrawScope.softMouth(w: Float, line: Color, inside: Color = Color(0xFF5A1230)) {
        val m = pose.mouth
        val path = mouthPath(w)
        if (m.open > 0.02f) {
            val box = path.getBounds()
            drawPath(path, Brush.verticalGradient(listOf(inside.darker(0.45f), inside), box.top, box.bottom))
            clipPath(path) {
                // The tongue lies low, and its tip goes up behind the teeth for "l" and "t".
                val raised = box.height * (0.42f - 0.12f * m.round + 0.34f * m.tongue)
                drawOval(
                    Brush.verticalGradient(listOf(Color(0xFFFF9DAC), Color(0xFFE85D78)), box.bottom - raised, box.bottom),
                    Offset(-box.width * (0.30f - 0.06f * m.tongue), box.bottom - raised),
                    Size(box.width * (0.60f - 0.12f * m.tongue), box.height * 0.9f),
                )
                val teeth = max(m.teeth * 0.9f, (m.open - 0.35f) * 0.9f) * (1f - m.round)
                if (teeth > 0.05f) {
                    val deep = w * 0.26f * teeth.coerceAtMost(1f)
                    drawRoundRect(
                        Color(0xFFFFFBF5),
                        Offset(-box.width * 0.36f, box.top - w * 0.05f),
                        Size(box.width * 0.72f, deep + w * 0.14f),
                        CornerRadius(w * 0.10f),
                    )
                }
            }
        }
        drawPath(path, line, style = Stroke(w * 0.17f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        // The cheeks fold at the corners when it smiles or says "ee".
        val fold = ((pose.smile - 0.55f) * 1.6f + m.wide * 0.35f * m.open).coerceIn(0f, 1f)
        if (fold > 0.05f) {
            val box = path.getBounds()
            for (side in listOf(-1f, 1f)) {
                val x = if (side < 0) box.left - w * 0.10f else box.right + w * 0.10f
                val y = -w * 0.20f * pose.smile
                drawPath(
                    Path().apply {
                        moveTo(x - side * w * 0.02f, y - w * 0.16f)
                        quadraticTo(x + side * w * 0.14f, y, x - side * w * 0.02f, y + w * 0.18f)
                    },
                    line.copy(alpha = 0.45f * fold),
                    style = Stroke(w * 0.09f, cap = StrokeCap.Round),
                )
            }
        }
    }

    /** A mouth of light on glass. */
    fun DrawScope.lightMouth(w: Float, light: Color, halo: Color) {
        val m = pose.mouth
        val path = mouthPath(w)
        drawPath(path, halo.copy(alpha = 0.22f), style = Stroke(w * 0.62f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        if (m.open > 0.02f) {
            drawPath(path, lerp(halo, Color(0xFF04060E), 0.70f))
            clipPath(path) {
                val box = path.getBounds()
                drawOval(halo.copy(alpha = 0.75f), Offset(-box.width * 0.32f, box.bottom - box.height * 0.36f), Size(box.width * 0.64f, box.height * 0.7f))
            }
        }
        drawPath(path, light, style = Stroke(w * 0.19f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }

    /** One brow; [side] is -1 for the one on the left of the picture. */
    fun DrawScope.brow(w: Float, side: Float, color: Color, thick: Float) {
        val inner = -pose.browTilt * w * 0.55f
        val outer = pose.browTilt * w * 0.30f
        val rise = -pose.brow * w * 0.50f
        drawPath(
            Path().apply {
                moveTo(-side * w, rise + inner)
                quadraticTo(side * w * 0.1f, rise - w * 0.34f, side * w, rise + outer)
            },
            color,
            style = Stroke(thick, cap = StrokeCap.Round),
        )
    }

    /** Sparks circling below the face while it works something out; [front] draws the near half of their way. */
    fun sparks(front: Boolean, r: Float, color: Color) {
        if (pose.busy < 0.02f) return
        for (i in 0 until 3) {
            for (trail in 0 until 7) {
                val angle = pose.time * 2.1f + i * TAU / 3f - trail * 0.11f
                val depth = sin(angle)
                if ((depth > 0f) != front) continue
                val place = Offset(c.x + cos(angle) * r, c.y + half * 0.52f + depth * r * 0.17f)
                val fade = pose.busy * (1f - trail / 7f) * (0.65f + 0.35f * depth)
                val dot = half * (0.034f + 0.016f * depth) * (1f - trail * 0.09f)
                if (trail == 0) on.drawCircle(Brush.radialGradient(0f to color.copy(alpha = 0.55f * fade), 1f to color.copy(alpha = 0f), center = place, radius = dot * 2.4f), dot * 2.4f, place)
                on.drawCircle((if (trail == 0) color.lighter(0.7f) else color).copy(alpha = fade), dot, place)
            }
        }
    }

    /** The shine of the room on a smooth surface. */
    fun shine(x: Float, y: Float, w: Float, h: Float, tilt: Float, strength: Float) {
        val place = Offset(c.x + x * half - pose.yaw * half * 0.10f, c.y + y * half)
        on.rotate(tilt, place) {
            drawOval(
                Brush.radialGradient(0f to Color.White.copy(alpha = strength), 0.6f to Color.White.copy(alpha = strength * 0.45f), 1f to Color.White.copy(alpha = 0f), center = place, radius = w * half),
                Offset(place.x - w * half, place.y - h * half),
                Size(w * half * 2f, h * half * 2f),
            )
        }
    }

    // ---- Orbi: a ball of living glass, stars inside and a ring around ----

    fun orbi(color: Color) {
        val r = half * 0.74f
        on.drawCircle(
            Brush.radialGradient(0.55f to color.copy(alpha = 0.30f + 0.35f * pose.glow), 1f to color.copy(alpha = 0f), center = c, radius = half),
            half,
            c,
        )
        ring(color, front = false)
        on.drawCircle(
            Brush.radialGradient(
                0f to color.lighter(0.62f),
                0.30f to color.lighter(0.18f),
                0.62f to color.darker(0.18f),
                1f to color.darker(0.62f),
                center = Offset(c.x - r * 0.38f, c.y - r * 0.50f),
                radius = r * 1.85f,
            ),
            r,
            c,
        )
        val ball = Path().apply { addOval(Rect(c, r)) }
        on.clipPath(ball) {
            // Light gathered at the bottom, as glass does, warmer with the voice.
            drawCircle(
                Brush.radialGradient(
                    0f to lerp(color, Color(0xFF7DF3FF), 0.65f).copy(alpha = 0.60f + 0.35f * pose.glow),
                    1f to Color.Transparent,
                    center = Offset(c.x + r * 0.25f, c.y + r * 1.02f),
                    radius = r * 1.05f,
                ),
                r * 1.05f,
                Offset(c.x + r * 0.25f, c.y + r * 1.02f),
            )
            // A violet drift across the far side gives the glass its depth.
            val drift = Offset(c.x + r * (0.75f + 0.1f * sin(pose.time * 0.5f)), c.y - r * 0.25f)
            drawCircle(Brush.radialGradient(0f to lerp(color, Color(0xFFB14DFF), 0.75f).copy(alpha = 0.50f), 1f to Color.Transparent, center = drift, radius = r * 0.9f), r * 0.9f, drift)
            // Clouds turning slowly inside, each band at its own depth.
            for (i in 0 until 6) {
                val turn = pose.time * (0.10f + 0.02f * i) + i * 1.9f
                val y = c.y + r * (-0.62f + 0.25f * i) - pose.pitch * r * 0.3f
                val x = c.x + r * 0.42f * sin(turn) - pose.yaw * r * 0.45f
                val wide = r * (0.80f - 0.07f * abs(i - 2.5f))
                val tint = if (i % 2 == 0) lerp(color, Color(0xFFA9F0FF), 0.60f) else lerp(color, Color(0xFFC79BFF), 0.55f)
                withTransform({ translate(x, y); rotate(-16f + 5f * sin(turn * 0.7f), Offset.Zero); scale(1f, 0.20f + 0.03f * (i % 3), Offset.Zero) }) {
                    drawCircle(Brush.radialGradient(0f to tint.copy(alpha = 0.30f), 0.55f to tint.copy(alpha = 0.13f), 1f to tint.copy(alpha = 0f), center = Offset.Zero, radius = wide), wide, Offset.Zero)
                }
            }
            // Stars, deeper than the face, so they slide the other way when it turns.
            for (i in 0 until 34) {
                val angle = chance(i, 7f) * TAU
                val far = 0.94f * kotlin.math.sqrt(chance(i, 8f))
                val twinkle = 0.35f + 0.65f * abs(sin(pose.time * (0.7f + i % 4 * 0.25f) + i))
                drawCircle(
                    Color.White.copy(alpha = 0.55f * twinkle),
                    r * (0.005f + 0.013f * chance(i, 9f) * chance(i, 10f)),
                    Offset(c.x + r * (cos(angle) * far - pose.yaw * 0.25f), c.y + r * (sin(angle) * far - pose.pitch * 0.25f)),
                )
            }
        }
        on.drawCircle(Brush.radialGradient(0.80f to Color.Transparent, 1f to lerp(color, Color.White, 0.55f).copy(alpha = 0.55f), center = c, radius = r), r, c)

        // The thickness of the glass: a second, fainter edge inside the first, bright where the light leaves.
        on.drawCircle(Brush.sweepGradient(0f to Color.White.copy(alpha = 0.38f), 0.22f to Color.White.copy(alpha = 0.10f), 0.5f to Color.White.copy(alpha = 0.04f), 0.68f to Color.White.copy(alpha = 0.30f), 1f to Color.White.copy(alpha = 0.38f), center = c), r * 0.945f, c, style = Stroke(r * 0.018f))
        on.drawArc(
            lerp(color, Color(0xFFC8FBFF), 0.80f).copy(alpha = 0.55f + 0.35f * pose.glow), 38f, 74f, false,
            Offset(c.x - r * 0.90f, c.y - r * 0.90f), Size(r * 1.80f, r * 1.80f), style = Stroke(r * 0.030f, cap = StrokeCap.Round),
        )
        // Under the face: the near side of the ring passes below the chin, and a wide open mouth covers it.
        ring(color, front = true)
        val light = Color.White
        val gx = pose.gazeX * 0.15f
        val gy = pose.gazeY * 0.13f
        at(-0.36f + gx, -0.17f + gy, r) { rotate(-pose.browTilt * 14f, Offset.Zero) { lightEye(r * 0.115f, r * 0.235f, pose.eyeLeft, light, color.lighter(0.5f)) } }
        at(0.36f + gx, -0.17f + gy, r) { rotate(pose.browTilt * 14f, Offset.Zero) { lightEye(r * 0.115f, r * 0.235f, pose.eyeRight, light, color.lighter(0.5f)) } }
        at(gx * 0.25f, 0.32f + gy * 0.2f, r) { lightMouth(r * 0.23f, light, color.lighter(0.35f)) }
        // The window of the room, bent by the ball.
        val pane = Offset(c.x - r * 0.42f - pose.yaw * r * 0.12f, c.y - r * 0.62f)
        on.rotate(-30f, pane) {
            drawPath(
                Path().apply {
                    moveTo(pane.x - r * 0.26f, pane.y + r * 0.07f)
                    quadraticTo(pane.x, pane.y - r * 0.20f, pane.x + r * 0.28f, pane.y + r * 0.04f)
                    quadraticTo(pane.x + r * 0.25f, pane.y + r * 0.13f, pane.x + r * 0.20f, pane.y + r * 0.15f)
                    quadraticTo(pane.x, pane.y, pane.x - r * 0.20f, pane.y + r * 0.17f)
                    close()
                },
                Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.92f), Color.White.copy(alpha = 0.30f)), pane.y - r * 0.1f, pane.y + r * 0.17f),
            )
        }
        shine(-0.58f, -0.22f, 0.045f, 0.045f, 0f, 0.65f)
    }

    private fun ring(color: Color, front: Boolean) {
        val rx = half * 0.90f
        val ry = half * 0.25f
        val place = Offset(c.x, c.y + half * 0.30f)
        on.rotate(-15f + pose.yaw * 10f, place) {
            val box = Rect(place.x - rx, place.y - ry, place.x + rx, place.y + ry)
            // The far half passes behind the ball, the near half in front, below the mouth.
            val from = if (front) 0f else 180f
            val bright = color.lighter(0.65f)
            drawArc(bright.copy(alpha = if (front) 0.30f else 0.22f), from, 180f, false, box.topLeft, box.size, style = Stroke(half * 0.075f))
            drawArc(bright.copy(alpha = if (front) 0.95f else 0.55f), from, 180f, false, box.topLeft, box.size, style = Stroke(half * 0.026f))
            val angle = (pose.time * (0.8f + 2.2f * pose.busy)) % TAU
            for (trail in 0 until 28) {
                val a = angle - trail * 0.025f
                if ((sin(a) > 0f) != front) continue
                val spot = Offset(place.x + cos(a) * rx, place.y + sin(a) * ry)
                if (trail == 0) drawCircle(bright.copy(alpha = 0.40f), half * 0.085f, spot)
                drawCircle(Color.White.copy(alpha = if (trail == 0) 1f else 0.5f * (1f - trail / 28f)), half * (0.042f - trail * 0.0011f), spot)
            }
        }
    }

    // ---- Volt: a small robot of white porcelain with a face of light ----

    fun volt(color: Color) {
        val w = half * 0.80f
        val h = half * 0.66f
        val cx = c.x
        val cy = c.y + half * 0.10f
        sparks(front = false, r = half * 0.89f, color = color)
        // The aerial bends back when the head moves and lights up with the voice.
        val foot = Offset(cx - pose.yaw * half * 0.10f, cy - h * 0.96f)
        val tip = Offset(foot.x - pose.yaw * half * 0.22f + half * 0.03f * sin(pose.time * 2.2f), cy - h - half * 0.26f + pose.pitch * half * 0.10f)
        on.drawPath(Path().apply { moveTo(foot.x, foot.y); quadraticTo(foot.x, (foot.y + tip.y) / 2f, tip.x, tip.y) }, Color(0xFF9AA6B8), style = Stroke(half * 0.045f, cap = StrokeCap.Round))
        on.drawCircle(Brush.radialGradient(0f to color.copy(alpha = 0.35f + 0.6f * pose.glow), 1f to Color.Transparent, center = tip, radius = half * 0.16f), half * 0.16f, tip)
        on.drawCircle(Brush.radialGradient(listOf(Color.White, color), Offset(tip.x - half * 0.02f, tip.y - half * 0.025f), half * 0.075f), half * 0.068f, tip)
        // Ears: the one it turns towards us comes forward.
        for (side in listOf(-1f, 1f)) {
            val near = (1f - side * pose.yaw * 1.1f).coerceIn(0.55f, 1.45f)
            val ew = half * 0.11f * near
            val eh = half * 0.22f
            val ex = cx + side * (w + ew * 0.15f)
            on.drawRoundRect(
                Brush.verticalGradient(listOf(Color(0xFFE8EDF5), Color(0xFF8D99AE)), cy - eh, cy + eh),
                Offset(ex - ew, cy - eh),
                Size(ew * 2f, eh * 2f),
                CornerRadius(ew),
            )
            on.drawRoundRect(color.copy(alpha = 0.55f + 0.45f * pose.glow), Offset(ex - ew * 0.28f + side * ew * 0.25f, cy - eh * 0.5f), Size(ew * 0.56f, eh), CornerRadius(ew * 0.28f))
        }
        val shell = RoundRect(Rect(cx - w, cy - h, cx + w, cy + h), CornerRadius(h * 0.82f))
        val shellPath = Path().apply { addRoundRect(shell) }
        on.drawPath(shellPath, Brush.linearGradient(0f to Color.White, 0.45f to Color(0xFFEDF1F7), 1f to Color(0xFFA9B4C8), start = Offset(cx - w * 0.6f, cy - h), end = Offset(cx + w * 0.5f, cy + h)))
        on.clipPath(shellPath) {
            drawOval(Brush.radialGradient(0f to color.copy(alpha = 0.28f + 0.25f * pose.glow), 1f to Color.Transparent, center = Offset(cx, cy + h * 1.15f), radius = w), Offset(cx - w, cy), Size(w * 2f, h * 2.2f))
            drawPath(shellPath, Color(0xFF6E7C96).copy(alpha = 0.30f), style = Stroke(half * 0.05f))
        }
        on.clipPath(shellPath) {
            // Soft shade where the shell curves away below, and the seam where its two halves meet.
            drawPath(shellPath, Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color(0xFF55637E).copy(alpha = 0.34f), startY = cy - h, endY = cy + h))
            val seam = -pose.yaw * w * 0.20f
            val groove = Path().apply { moveTo(cx + seam, cy - h); quadraticTo(cx + seam * 1.3f, cy - h * 0.86f, cx + seam * 1.5f, cy - h * 0.68f) }
            drawPath(groove, Color(0xFF7C8AA3).copy(alpha = 0.65f), style = Stroke(half * 0.014f, cap = StrokeCap.Round))
            drawPath(groove, Color.White.copy(alpha = 0.85f), style = Stroke(half * 0.006f, cap = StrokeCap.Round))
            // Four small screws, each with its slot turned its own way.
            for ((i, spot) in listOf(Offset(-0.74f, -0.60f), Offset(0.74f, -0.60f), Offset(-0.76f, 0.62f), Offset(0.76f, 0.62f)).withIndex()) {
                val place = Offset(cx + spot.x * w - pose.yaw * w * 0.10f, cy + spot.y * h)
                val size = half * 0.026f
                drawCircle(Brush.verticalGradient(listOf(Color(0xFF8A96AB), Color(0xFFDDE4EE)), place.y - size, place.y + size), size, place)
                rotate(35f + 47f * i, place) { drawLine(Color(0xFF5B6880), place - Offset(size * 0.62f, 0f), place + Offset(size * 0.62f, 0f), size * 0.34f) }
            }
            // The grille its voice comes through.
            for (i in -2..2) {
                val x = cx + i * half * 0.052f - pose.yaw * w * 0.16f
                drawRoundRect(Color(0xFF66748D).copy(alpha = 0.75f), Offset(x - half * 0.011f, cy + h * 0.815f), Size(half * 0.022f, half * 0.058f), CornerRadius(half * 0.011f))
                drawRoundRect(color.copy(alpha = 0.85f * pose.mouth.open), Offset(x - half * 0.006f, cy + h * 0.825f), Size(half * 0.012f, half * 0.046f), CornerRadius(half * 0.006f))
            }
        }
        shine(-0.30f, -0.45f, 0.34f, 0.06f, -8f, 0.95f)
        shine(0.46f, -0.36f, 0.10f, 0.03f, 22f, 0.75f)
        // The glass of its face slides across the shell as it turns.
        val dx = sin(pose.yaw) * w * 0.26f
        val dy = sin(pose.pitch) * h * 0.30f
        val gw = w * 0.80f * (1f - abs(pose.yaw) * 0.10f)
        val gh = h * 0.72f
        val gc = Offset(cx + dx, cy + dy + h * 0.03f)
        val glass = Path().apply { addRoundRect(RoundRect(Rect(gc.x - gw, gc.y - gh, gc.x + gw, gc.y + gh), CornerRadius(gh * 0.80f))) }
        // The rubber seal around the glass: dark above, catching the light below.
        on.drawPath(glass, Brush.verticalGradient(listOf(Color(0xFF3B465C), Color(0xFFA3AFC4)), gc.y - gh, gc.y + gh), style = Stroke(half * 0.060f))
        on.drawPath(glass, Color(0xFF10151F), style = Stroke(half * 0.030f))
        on.drawPath(glass, Brush.radialGradient(0f to Color(0xFF1D2740), 1f to Color(0xFF070A14), center = Offset(gc.x, gc.y - gh * 0.3f), radius = gw * 1.2f))
        on.clipPath(glass) {
            drawOval(Brush.radialGradient(0f to color.copy(alpha = 0.20f + 0.22f * pose.glow), 1f to Color.Transparent, center = Offset(gc.x, gc.y + gh), radius = gw), Offset(gc.x - gw, gc.y - gh * 0.2f), Size(gw * 2f, gh * 2.4f))
            // The panel behind the glass: fine lines of light, seen only up close.
            if (half >= 55f) {
                var y = gc.y - gh
                while (y < gc.y + gh) {
                    drawLine(color.copy(alpha = 0.045f), Offset(gc.x - gw, y), Offset(gc.x + gw, y), half * 0.006f)
                    y += half * 0.020f
                }
            }
            // A soft reflection falling across the glass.
            val slide = -pose.yaw * gw * 0.5f
            drawPath(
                Path().apply {
                    moveTo(gc.x - gw * 0.95f + slide, gc.y - gh)
                    lineTo(gc.x - gw * 0.30f + slide, gc.y - gh)
                    lineTo(gc.x - gw * 0.75f + slide, gc.y + gh)
                    lineTo(gc.x - gw * 1.40f + slide, gc.y + gh)
                    close()
                },
                Color.White.copy(alpha = 0.065f),
            )
            drawPath(
                Path().apply {
                    moveTo(gc.x + gw * 0.10f + slide, gc.y - gh)
                    lineTo(gc.x + gw * 0.22f + slide, gc.y - gh)
                    lineTo(gc.x - gw * 0.23f + slide, gc.y + gh)
                    lineTo(gc.x - gw * 0.35f + slide, gc.y + gh)
                    close()
                },
                Color.White.copy(alpha = 0.045f),
            )
            // The glass is thick: its edge takes the light of the room above.
            drawPath(glass, Brush.verticalGradient(0f to Color.White.copy(alpha = 0.42f), 0.22f to Color.Transparent, startY = gc.y - gh, endY = gc.y + gh), style = Stroke(half * 0.030f))
        }
        val light = color.lighter(0.55f)
        val ex = gw * 0.43f
        val ox = gc.x + dx * 0.35f + pose.gazeX * gw * 0.17f
        val oy = gc.y - gh * 0.17f + dy * 0.3f + pose.gazeY * gh * 0.20f
        for (side in listOf(-1f, 1f)) {
            on.withTransform({ translate(ox + side * ex, oy) }) {
                rotate(side * pose.browTilt * 16f, Offset.Zero) {
                    lightEye(half * 0.092f, half * 0.135f, if (side < 0) pose.eyeLeft else pose.eyeRight, light, color)
                }
                drawRoundRect(color.copy(alpha = 0.22f + 0.4f * pose.joy), Offset(-half * 0.065f + side * half * 0.06f, gh * 0.44f), Size(half * 0.13f, half * 0.035f), CornerRadius(half * 0.02f))
            }
        }
        on.withTransform({ translate(gc.x + dx * 0.35f + pose.gazeX * gw * 0.03f, gc.y + gh * 0.36f + dy * 0.3f) }) { lightMouth(half * 0.135f, light, color) }
        sparks(front = true, r = half * 0.89f, color = color)
    }
}

private fun chance(i: Int, salt: Float): Float = (sin(i * 12.9898f + salt * 78.233f) * 43758.547f).let { it - kotlin.math.floor(it) }
