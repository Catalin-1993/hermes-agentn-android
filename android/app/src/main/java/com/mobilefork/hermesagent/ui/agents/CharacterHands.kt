package com.mobilefork.hermesagent.ui.agents

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import kotlin.math.cos
import kotlin.math.sin

/**
 * Orbi and Volt have no arms: their hands float beside them where a hand would be at the end of an arm, so the
 * same gestures move them. [glass] hands are Orbi's, the others are porcelain, as Volt is.
 */
internal fun Stage.hands(color: Color, glass: Boolean, shown: Float) {
    val unit = half * 2f / PlushArt.SPAN
    for (side in listOf(-1f, 1f)) {
        val upper = if (side < 0f) pose.armLeft else pose.armRight
        val elbow = if (side < 0f) pose.elbowLeft else pose.elbowRight
        val lag = if (side < 0f) pose.handLeft else pose.handRight
        val first = Math.toRadians(upper.toDouble()).toFloat()
        val second = Math.toRadians((upper + elbow).toDouble()).toFloat()
        val shoulder = Offset(if (glass) 0.92f else 0.74f, if (glass) 0.12f else 0.62f)
        val out = shoulder.x + 0.42f * sin(first) + 0.42f * sin(second)
        val down = shoulder.y + 0.42f * cos(first) + 0.42f * cos(second) - 0.10f * pose.shoulders
        // Each floats on its own breath.
        val drift = 0.022f * sin(pose.time * 1.3f + side)
        val at = Offset(c.x + side * out * unit, c.y + (down + drift) * unit)
        on.withTransform({
            translate(at.x, at.y)
            scale(side * shown, shown, Offset.Zero)
            rotate(-(upper + elbow + lag), Offset.Zero)
        }) {
            val r = unit * (if (glass) 0.165f else 0.155f)
            val shape = handShape(r)
            val box = shape.getBounds()
            if (glass) {
                drawPath(shape, Brush.radialGradient(0f to color.lighter(0.62f), 0.45f to color.lighter(0.12f), 1f to color.darker(0.45f), center = Offset(-r * 0.4f, -r * 0.5f), radius = r * 3.1f))
                clipPath(shape) {
                    drawCircle(Brush.radialGradient(0f to color.lighter(0.55f).copy(alpha = 0.55f + 0.35f * pose.glow), 1f to Color.Transparent, center = Offset(r * 0.3f, box.bottom), radius = r * 1.6f), r * 1.6f, Offset(r * 0.3f, box.bottom))
                }
                drawPath(shape, color.lighter(0.70f).copy(alpha = 0.65f), style = Stroke(r * 0.07f))
            } else {
                drawPath(shape, Brush.linearGradient(0f to Color.White, 0.5f to Color(0xFFE9EDF4), 1f to Color(0xFFA5B0C4), start = Offset(-r, -r), end = Offset(r, box.bottom)))
                drawPath(shape, Color(0xFF7C8AA3).copy(alpha = 0.45f), style = Stroke(r * 0.05f))
                // The cuff: a ring of light where the arm would begin.
                drawRoundRect(Color(0xFF2A3346), Offset(-r * 0.62f, -r * 1.12f), Size(r * 1.24f, r * 0.34f), CornerRadius(r * 0.17f))
                drawRoundRect(color.copy(alpha = 0.6f + 0.4f * pose.glow), Offset(-r * 0.46f, -r * 1.01f), Size(r * 0.92f, r * 0.12f), CornerRadius(r * 0.06f))
            }
            // The shine on the back of the hand.
            drawOval(Brush.radialGradient(0f to Color.White.copy(alpha = 0.75f), 1f to Color.Transparent, center = Offset(-r * 0.32f, -r * 0.34f), radius = r * 0.42f), Offset(-r * 0.74f, -r * 0.62f), Size(r * 0.84f, r * 0.56f))
        }
    }
}

/** A soft hand hanging down: a palm, three full fingers a little apart, and a thumb on the inner side. */
private fun handShape(r: Float): Path {
    fun finger(from: Offset, to: Offset, w: Float): Path {
        val length = (to - from).getDistance()
        return Path().apply {
            addRoundRect(RoundRect(Rect(-w, -w, w, length + w), CornerRadius(w)))
            transform(androidx.compose.ui.graphics.Matrix().apply {
                translate(from.x, from.y)
                rotateZ(Math.toDegrees(kotlin.math.atan2(-(to.x - from.x), to.y - from.y).toDouble()).toFloat())
            })
        }
    }
    var hand = Path().apply { addRoundRect(RoundRect(Rect(-r * 0.86f, -r * 0.95f, r * 0.86f, r * 0.80f), CornerRadius(r * 0.72f))) }
    listOf(
        finger(Offset(-r * 0.48f, r * 0.35f), Offset(-r * 0.62f, r * 1.12f), r * 0.27f),
        finger(Offset(0f, r * 0.45f), Offset(0f, r * 1.32f), r * 0.28f),
        finger(Offset(r * 0.48f, r * 0.35f), Offset(r * 0.62f, r * 1.12f), r * 0.27f),
        finger(Offset(-r * 0.55f, -r * 0.30f), Offset(-r * 1.18f, r * 0.30f), r * 0.27f),
    ).forEach { hand = Path.combine(PathOperation.Union, hand, it) }
    return hand
}

/** Volt's body under its head: a porcelain egg with a light in its chest, held up by the light below it. */
internal fun Stage.voltBody(color: Color, shown: Float) {
    val w = half * 0.40f
    val top = c.y + half * 0.66f
    val low = c.y + half * 1.58f * shown + half * 0.70f * (1f - shown)
    val x = c.x - pose.yaw * half * 0.05f - pose.sway * half * 0.25f
    val jet = Offset(x, low + half * 0.05f)
    on.withTransform({ scale(1f, 0.38f, jet) }) {
        drawCircle(Brush.radialGradient(0f to color.copy(alpha = (0.75f + 0.12f * sin(pose.time * 9f)) * shown), 1f to Color.Transparent, center = jet, radius = half * 0.34f), half * 0.34f, jet)
    }
    // The neck, dark and ribbed.
    on.drawRoundRect(Brush.horizontalGradient(listOf(Color(0xFF1B2230), Color(0xFF4A566C), Color(0xFF1B2230)), x - w * 0.4f, x + w * 0.4f), Offset(x - w * 0.36f, top - half * 0.04f), Size(w * 0.72f, half * 0.24f), CornerRadius(half * 0.05f))
    for (i in 0..1) on.drawLine(Color.Black.copy(alpha = 0.45f), Offset(x - w * 0.34f, top + half * (0.09f + 0.035f * i)), Offset(x + w * 0.34f, top + half * (0.09f + 0.035f * i)), half * 0.010f, StrokeCap.Round)
    val shell = Path().apply {
        val y = top + half * 0.13f
        moveTo(x, y)
        cubicTo(x + w * 1.05f, y, x + w * 1.22f, y + (low - y) * 0.52f, x + w * 0.42f, low - half * 0.03f)
        quadraticTo(x, low + half * 0.05f, x - w * 0.42f, low - half * 0.03f)
        cubicTo(x - w * 1.22f, y + (low - y) * 0.52f, x - w * 1.05f, y, x, y)
        close()
    }
    on.drawPath(shell, Brush.linearGradient(0f to Color.White, 0.45f to Color(0xFFEDF1F7), 1f to Color(0xFF97A3B9), start = Offset(x - w * 0.7f, top), end = Offset(x + w * 0.8f, low)))
    on.clipPath(shell) {
        drawPath(shell, Brush.verticalGradient(0f to Color(0xFF55637E).copy(alpha = 0.55f), 0.24f to Color.Transparent, startY = top + half * 0.10f, endY = low))
        drawCircle(Brush.radialGradient(0f to color.copy(alpha = 0.45f), 1f to Color.Transparent, center = Offset(x, low), radius = w), w, Offset(x, low))
        drawPath(shell, Color(0xFF6E7C96).copy(alpha = 0.35f), style = Stroke(half * 0.03f))
    }
    val heart = Offset(x - pose.yaw * w * 0.2f, top + half * 0.40f)
    on.drawCircle(Color(0xFF10151F), half * 0.075f, heart)
    on.drawCircle(Brush.radialGradient(0f to color.lighter(0.7f), 0.6f to color.copy(alpha = 0.55f + 0.45f * pose.glow), 1f to color.copy(alpha = 0.15f), center = heart, radius = half * 0.058f), half * 0.058f, heart)
}
