package com.mobilefork.hermesagent.ui.agents

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Dp
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** One point of the mark, in a square from -1 to 1. */
private data class Point(val x: Float, val y: Float)

/**
 * The mark of Brain: a brain seen from above, drawn as a small constellation of eleven points and their links,
 * two lobes with a line between them. It is the whole picture, so it stays readable from 18 dp upwards.
 */
private val POINTS = listOf(
    // left lobe
    Point(-0.50f, -0.34f), Point(-0.20f, -0.56f), Point(-0.60f, 0.06f), Point(-0.28f, 0.10f), Point(-0.38f, 0.50f),
    // right lobe, mirrored
    Point(0.50f, -0.34f), Point(0.20f, -0.56f), Point(0.60f, 0.06f), Point(0.28f, 0.10f), Point(0.38f, 0.50f),
    // the fissure between them
    Point(0f, -0.28f), Point(0f, 0.34f),
)

private val LINKS = listOf(
    0 to 1, 0 to 2, 0 to 3, 2 to 3, 2 to 4, 3 to 4, 1 to 10, 3 to 10, 3 to 11, 4 to 11,
    5 to 6, 5 to 7, 5 to 8, 7 to 8, 7 to 9, 8 to 9, 6 to 10, 8 to 10, 8 to 11, 9 to 11,
    10 to 11,
)

/**
 * Brain's picture, alive: a small glass sphere in the theme's colour with the constellation inside it,
 * lit from the top left. At rest it breathes and the constellation turns gently in depth. While the agent
 * thinks, a ring of light circles the sphere and light travels along the links; while it uses a tool, a
 * second ring turns the other way and the light runs faster, both ways; while it writes, soft ripples
 * leave the sphere. Every state fades into the next, and every loop is a whole number of cycles of one
 * 12 s clock, so nothing steps or jumps. [animated] false draws the same mark still, filling its size,
 * for lists.
 */
@Composable
fun BrainMark(
    presence: AgentPresence,
    size: Dp,
    modifier: Modifier = Modifier,
    animated: Boolean = true,
) {
    val color = MaterialTheme.colorScheme.primary
    val ease = tween<Float>(durationMillis = 560, easing = FastOutSlowInEasing)
    val thinking by animateFloatAsState(if (presence == AgentPresence.Thinking) 1f else 0f, ease, label = "markThinking")
    val working by animateFloatAsState(if (presence == AgentPresence.Working) 1f else 0f, ease, label = "markWorking")
    val writing by animateFloatAsState(if (presence == AgentPresence.Writing) 1f else 0f, ease, label = "markWriting")
    val loop = rememberInfiniteTransition(label = "brainMark")
    // One turn of the clock is 12 s; each motion uses a whole number of cycles per turn.
    val clock by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(12_000, easing = LinearEasing)), label = "markClock")

    Canvas(modifier = modifier.size(size)) {
        val t = if (animated) clock else 0f
        drawMark(t, thinking, working, writing, color, halo = animated)
    }
}

private fun DrawScope.drawMark(
    t: Float,
    thinking: Float,
    working: Float,
    writing: Float,
    color: Color,
    halo: Boolean,
) {
    val half = this.size.minDimension / 2f
    if (half <= 0f) return
    val centre = Offset(half, half)
    val active = max(thinking, max(working, writing))
    val tau = (2 * PI).toFloat()
    val breath = 0.5f + 0.5f * sin(tau * t * 3f)
    // The sphere leaves room for its light when it moves; a still mark fills its place.
    val radius = if (halo) half * 0.80f else half
    val deep = mixColor(color, Color.Black, 0.50f)
    val bright = mixColor(color, Color.White, 0.42f)

    if (halo) {
        // The light around the sphere: faint at rest, warmer while the agent is busy.
        val glow = 0.14f + 0.26f * active + 0.06f * breath
        drawCircle(
            brush = Brush.radialGradient(
                0f to color.copy(alpha = glow),
                0.55f to color.copy(alpha = glow * 0.55f),
                1f to Color.Transparent,
                center = centre,
                radius = half,
            ),
            radius = half,
            center = centre,
        )
        // Writing: ripples leave the sphere, one after another.
        if (writing > 0.01f) {
            for (offset in listOf(0f, 0.5f)) {
                val progress = (t * 8f + offset) % 1f
                drawCircle(
                    color = bright.copy(alpha = 0.55f * (1f - progress) * writing),
                    radius = radius + (half - radius) * progress,
                    center = centre,
                    style = Stroke(width = max(half * 0.03f, 1f)),
                )
            }
        }
    }

    // The sphere: lit from the top left, darker towards its edge.
    drawCircle(
        brush = Brush.radialGradient(
            0f to bright,
            0.5f to color,
            1f to deep,
            center = Offset(centre.x - radius * 0.35f, centre.y - radius * 0.42f),
            radius = radius * 1.6f,
        ),
        radius = radius,
        center = centre,
    )
    drawCircle(
        brush = Brush.radialGradient(
            0.72f to Color.Transparent,
            1f to deep.copy(alpha = 0.45f),
            center = centre,
            radius = radius,
        ),
        radius = radius,
        center = centre,
    )

    // The constellation inside, on a shallow dome that turns slowly from side to side.
    val yaw = 0.38f * sin(tau * t * 2f) + 0.10f * working * sin(tau * t * 6f)
    val cosYaw = cos(yaw)
    val sinYaw = sin(yaw)
    val bob = radius * 0.025f * sin(tau * t * 3f)
    val scale = radius * 0.64f
    val depths = FloatArray(POINTS.size)
    val places = Array(POINTS.size) { index ->
        val point = POINTS[index]
        val dome = sqrt(max(0f, 1f - point.x * point.x - point.y * point.y)) * 0.55f
        val x = point.x * cosYaw + dome * sinYaw
        val z = -point.x * sinYaw + dome * cosYaw
        depths[index] = z
        val perspective = 1f + 0.18f * z
        Offset(centre.x + x * scale * perspective, centre.y + point.y * scale * perspective + bob)
    }
    val ink = Color.White
    val lineWidth = max(radius * 0.045f, 1.1f)

    LINKS.forEachIndexed { index, (from, to) ->
        val a = places[from]
        val b = places[to]
        val near = 0.70f + 0.30f * ((depths[from] + depths[to]) / 2f).coerceIn(-1f, 1f)
        drawLine(ink.copy(alpha = (0.26f + 0.10f * breath) * near), a, b, lineWidth, StrokeCap.Round)
        if (thinking > 0.01f) pulse(a, b, (t * 5f + index * 0.13f) % 1f, thinking, bright, ink, lineWidth)
        if (working > 0.01f) {
            val forward = (t * 10f + index * 0.21f) % 1f
            pulse(a, b, if (index % 2 == 0) forward else 1f - forward, working, bright, ink, lineWidth)
        }
    }

    POINTS.forEachIndexed { index, point ->
        var level = 0.34f + 0.16f * breath
        level += thinking * 0.40f * (0.5f + 0.5f * sin(tau * (t * 5f - index * 0.17f)))
        level += working * 0.55f * (0.5f + 0.5f * sin(tau * (t * 10f + index * 0.30f)))
        level += writing * 0.60f * (0.5f + 0.5f * sin(tau * (t * 11f - (point.x + 1f) * 0.5f)))
        level = level.coerceIn(0f, 1f)
        val near = 0.75f + 0.25f * depths[index].coerceIn(-1f, 1f)
        val place = places[index]
        if (level > 0.5f) {
            drawCircle(ink.copy(alpha = 0.30f * (level - 0.5f) / 0.5f * near), radius * (0.11f + 0.06f * level), place)
        }
        drawCircle(ink.copy(alpha = (0.70f + 0.30f * level) * near), radius * (0.050f + 0.030f * level) * (0.9f + 0.2f * near), place)
    }

    if (halo) {
        // The ring of light: one comet turning while it thinks, a second turning back while it uses a tool.
        val ringRadius = radius + (half - radius) * 0.35f
        val ringWidth = max(half * 0.045f, 1.2f)
        val restRing = 0.18f * (1f - active)
        drawCircle(color = bright.copy(alpha = restRing + 0.10f), radius = ringRadius, center = centre, style = Stroke(width = ringWidth * 0.5f))
        val first = max(thinking, max(working, writing * 0.6f))
        if (first > 0.01f) comet(centre, ringRadius, ringWidth, 360f * t * 2f, first, bright)
        if (working > 0.01f) comet(centre, ringRadius, ringWidth, -360f * t * 3f + 180f, working, ink)
    }

    // The glass: a soft highlight at the top left and a fine bright rim.
    val shine = Offset(centre.x - radius * 0.32f, centre.y - radius * 0.44f)
    drawOval(
        brush = Brush.radialGradient(
            0f to Color.White.copy(alpha = 0.42f),
            1f to Color.Transparent,
            center = shine,
            radius = radius * 0.46f,
        ),
        topLeft = Offset(shine.x - radius * 0.46f, shine.y - radius * 0.28f),
        size = Size(radius * 0.92f, radius * 0.56f),
    )
    drawCircle(color = Color.White.copy(alpha = 0.20f), radius = radius - 0.5f, center = centre, style = Stroke(width = 1f))
}

/** A bright arc that fades out behind its head, turned to [degrees] around [centre]. */
private fun DrawScope.comet(centre: Offset, radius: Float, width: Float, degrees: Float, weight: Float, head: Color) {
    rotate(degrees = degrees, pivot = centre) {
        drawCircle(
            brush = Brush.sweepGradient(
                0f to Color.Transparent,
                0.55f to Color.Transparent,
                0.92f to head.copy(alpha = 0.55f * weight),
                1f to head.copy(alpha = 0.95f * weight),
                center = centre,
            ),
            radius = radius,
            center = centre,
            style = Stroke(width = width, cap = StrokeCap.Round),
        )
    }
}

/** A short bright stretch of a link, with a head, at [position] (0 at the start, 1 at the end). */
private fun DrawScope.pulse(a: Offset, b: Offset, position: Float, weight: Float, color: Color, light: Color, width: Float) {
    val tail = (position - 0.30f).coerceAtLeast(0f)
    val head = Offset(a.x + (b.x - a.x) * position, a.y + (b.y - a.y) * position)
    val back = Offset(a.x + (b.x - a.x) * tail, a.y + (b.y - a.y) * tail)
    drawLine(color.copy(alpha = 0.55f * weight), back, head, width * 1.15f, StrokeCap.Round)
    drawCircle(light.copy(alpha = 0.95f * weight), width * 1.5f, head)
}

private fun mixColor(from: Color, to: Color, fraction: Float) = Color(
    red = from.red + (to.red - from.red) * fraction,
    green = from.green + (to.green - from.green) * fraction,
    blue = from.blue + (to.blue - from.blue) * fraction,
    alpha = from.alpha + (to.alpha - from.alpha) * fraction,
)
