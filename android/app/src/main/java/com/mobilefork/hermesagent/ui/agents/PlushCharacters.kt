package com.mobilefork.hermesagent.ui.agents

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.data.AvatarPreset
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A plush character's pictures: its body, whose smooth face is empty, and one arm. They were rendered in 3D
 * hair by hair; the face is drawn live over them, and the body is bent as it turns. Lengths below are in the
 * units it was modelled in: the body's picture is [SPAN] of them across.
 */
class PlushArt internal constructor(internal val body: Bitmap, internal val arm: Bitmap, internal val dark: Boolean) {
    companion object {
        internal const val SPAN = 2.6f

        /** The height, in the model, of the middle of the body's picture. */
        internal const val MIDDLE = -0.06f
        internal const val ARM_SPAN = 1.3f

        /** How far down its picture the arm's shoulder is. */
        internal const val SHOULDER = 0.5f - 0.36f / 1.3f
        private val loaded = ConcurrentHashMap<AvatarPreset, PlushArt>()

        fun of(context: Context, character: AvatarPreset): PlushArt? {
            val (body, arm) = when (character) {
                AvatarPreset.Nox -> R.drawable.plush_nox_body to R.drawable.plush_nox_arm
                AvatarPreset.Puf -> R.drawable.plush_puf_body to R.drawable.plush_puf_arm
                else -> return null
            }
            return loaded.getOrPut(character) {
                // Small copies are kept beside the large one, so fur does not shimmer in a list.
                fun picture(id: Int) = BitmapFactory.decodeResource(context.resources, id, BitmapFactory.Options().apply { inScaled = false }).apply { setHasMipMap(true) }
                PlushArt(picture(body), picture(arm), dark = character == AvatarPreset.Nox)
            }
        }
    }
}

@Composable
internal fun rememberPlushArt(character: AvatarPreset): PlushArt? {
    val context = LocalContext.current
    return remember(character) { PlushArt.of(context, character) }
}

private val PicturePaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
private const val COLUMNS = 14
private const val ROWS = 16

/** How far the front of the body stands out at [x], [z]: most in the middle, nothing at its outline. */
private fun depthAt(x: Float, z: Float): Float {
    val across = x / 0.80f
    val up = (z - 1.05f + 0.86f).coerceAtLeast(0f) / 0.86f
    return 0.76f * sqrt((1f - across * across - up * up).coerceAtLeast(0f))
}

/** The head turns more than the feet, which stay where they stand. */
private fun turnAt(z: Float): Float = ((z + 1.15f) / 1.1f).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

internal fun Stage.plush(art: PlushArt) {
    val unit = half * 2f / PlushArt.SPAN
    /** A spot of the model on the screen, after the head has turned and bowed. */
    fun place(x: Float, z: Float): Offset {
        val out = depthAt(x, z) * turnAt(z)
        return Offset(c.x + (x + out * sin(pose.yaw)) * unit, c.y + (PlushArt.MIDDLE - z + out * sin(pose.pitch)) * unit)
    }
    val mesh = FloatArray((COLUMNS + 1) * (ROWS + 1) * 2)
    for (row in 0..ROWS) for (column in 0..COLUMNS) {
        val at = place((column / COLUMNS.toFloat() - 0.5f) * PlushArt.SPAN, PlushArt.MIDDLE + (0.5f - row / ROWS.toFloat()) * PlushArt.SPAN)
        val i = (row * (COLUMNS + 1) + column) * 2
        mesh[i] = at.x
        mesh[i + 1] = at.y
    }
    on.drawIntoCanvas { it.nativeCanvas.drawBitmapMesh(art.body, COLUMNS, ROWS, mesh, 0, null, 0, PicturePaint) }
    face(art, unit, ::place)
    arm(art, unit, side = -1f, degrees = pose.armLeft)
    arm(art, unit, side = 1f, degrees = pose.armRight)
}

/** One arm, turned about its shoulder; the left one is the right one's mirror image. */
private fun Stage.arm(art: PlushArt, unit: Float, side: Float, degrees: Float) {
    val shoulder = Offset(c.x + side * (0.71f - 0.10f * pose.yaw * side) * unit, c.y + (PlushArt.MIDDLE + 0.10f) * unit)
    val wide = PlushArt.ARM_SPAN * unit
    on.withTransform({
        translate(shoulder.x, shoulder.y)
        scale(side, 1f, Offset.Zero)
        rotate(-degrees, Offset.Zero)
    }) {
        drawIntoCanvas {
            it.nativeCanvas.drawBitmap(art.arm, null, android.graphics.RectF(-wide / 2f, -wide * PlushArt.SHOULDER, wide / 2f, wide * (1f - PlushArt.SHOULDER)), PicturePaint)
        }
    }
}

private fun Stage.face(art: PlushArt, unit: Float, place: (Float, Float) -> Offset) {
    val line = if (art.dark) Color(0xFF08090B) else Color(0xFF55291C)
    // What is near the edge of a turned face is seen from the side.
    fun narrow(x: Float) = (1f - 0.55f * (x * pose.yaw).coerceAtLeast(0f) - 0.10f * kotlin.math.abs(pose.yaw)).coerceIn(0.5f, 1f)
    fun DrawScope.spotAt(x: Float, z: Float, block: DrawScope.() -> Unit) {
        val at = place(x, z)
        withTransform({
            translate(at.x, at.y)
            scale(narrow(x), 1f - 0.18f * kotlin.math.abs(pose.pitch), Offset.Zero)
        }) { block() }
    }
    on.run {
        for (side in listOf(-1f, 1f)) {
            spotAt(side * 0.415f, 0.215f - 0.02f * pose.joy) { cheek(unit * 0.088f, unit * 0.062f, art.dark) }
            spotAt(side * 0.265f, 0.385f) {
                plushEye(unit * 0.150f, if (side < 0) pose.eyeLeft else pose.eyeRight, line, art.dark, this@face)
            }
            spotAt(side * 0.265f, 0.605f + 0.02f * pose.brow) { with(this@face) { brow(unit * 0.075f, side, line.copy(alpha = 0.85f), unit * 0.030f) } }
        }
        spotAt(0f, 0.205f) {
            with(this@face) {
                // A small mouth at rest; it grows with the sound it makes.
                softMouth(unit * (0.110f + 0.032f * pose.mouth.open), line, inside = Color(0xFF5B1526))
            }
        }
    }
}

private fun DrawScope.cheek(w: Float, h: Float, dark: Boolean) {
    val pink = if (dark) Color(0xFFF08C8C) else Color(0xFFF2685C)
    withTransform({ scale(1f, h / w, Offset.Zero) }) {
        drawCircle(Brush.radialGradient(0f to pink.copy(alpha = if (dark) 0.95f else 0.75f), 0.62f to pink.copy(alpha = if (dark) 0.82f else 0.5f), 1f to pink.copy(alpha = 0f), center = Offset.Zero, radius = w), w, Offset.Zero)
        drawCircle(Brush.radialGradient(0f to Color.White.copy(alpha = 0.35f), 1f to Color.Transparent, center = Offset(-w * 0.25f, -w * 0.35f), radius = w * 0.45f), w * 0.45f, Offset(-w * 0.25f, -w * 0.35f))
    }
}

/**
 * A large bead of black glass in a pale rim. The bead looks about inside its rim, so the rim shows as a
 * crescent on the side it looks away from; the lamp, the window and the floor are caught in the glass.
 */
private fun DrawScope.plushEye(r: Float, open: Float, line: Color, dark: Boolean, stage: Stage) {
    val pose = stage.pose
    val joy = pose.joy
    val glad = joy > 0.55f
    if (open < 0.16f || glad) {
        // Shut: the soft arc of a lid, turned up when it is glad.
        val bow = r * (if (glad) -0.46f else 0.30f)
        drawPath(
            Path().apply { moveTo(-r * 0.80f, -bow * 0.35f); quadraticTo(0f, bow * 1.45f, r * 0.80f, -bow * 0.35f) },
            line, style = Stroke(r * 0.17f, cap = StrokeCap.Round),
        )
        return
    }
    // The hollow it sits in.
    drawCircle(Brush.radialGradient(0.70f to Color.Black.copy(alpha = (if (dark) 0.45f else 0.24f) * open.coerceIn(0f, 1f) * (1f - joy)), 1f to Color.Transparent, center = Offset(0f, r * 0.06f), radius = r * 1.32f), r * 1.32f, Offset(0f, r * 0.06f))
    val shape = stage.eyePath(r, r, open.coerceAtMost(1.08f), joy)
    drawPath(shape, Brush.verticalGradient(listOf(Color(0xFFC9CED8), Color.White, Color(0xFFE3E7EE)), -r, r))
    clipPath(shape) {
        val look = Offset(pose.gazeX * r * 0.17f, pose.gazeY * r * 0.15f)
        val bead = r * 0.885f
        drawCircle(
            Brush.radialGradient(0f to Color(0xFF474D59), 0.45f to Color(0xFF1B1E25), 1f to Color(0xFF020203), center = look + Offset(bead * 0.10f, bead * 0.72f), radius = bead * 1.25f),
            bead, look,
        )
        val pupil = bead * (0.60f + 0.06f * pose.brow.coerceIn(-1f, 1f))
        drawCircle(Brush.radialGradient(0.72f to Color.Black, 1f to Color.Transparent, center = look * 1.25f, radius = pupil), pupil, look * 1.25f)
        // The shadow of the lid, then the light in the glass.
        val top = -r * open
        drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.45f), Color.Transparent), top, top + r * 0.55f), Offset(-r, top), Size(r * 2f, r * 0.55f))
        val lit = (1f - (joy - 0.5f) * 3f).coerceIn(0f, 1f)
        val lamp = look * 0.55f + Offset(-bead * 0.34f, -bead * 0.38f)
        drawCircle(Brush.radialGradient(0.72f to Color.White.copy(alpha = lit), 1f to Color.White.copy(alpha = 0f), center = lamp, radius = bead * 0.29f), bead * 0.29f, lamp)
        val second = look * 0.55f + Offset(bead * 0.36f, bead * 0.30f)
        drawCircle(Color.White.copy(alpha = 0.80f * lit), bead * 0.095f, second)
        drawArc(
            Brush.sweepGradient(0f to Color.White.copy(alpha = 0f), 0.25f to Color.White.copy(alpha = 0.34f * lit), 0.5f to Color.White.copy(alpha = 0f), center = look),
            15f, 150f, false, look - Offset(bead * 0.80f, bead * 0.80f), Size(bead * 1.60f, bead * 1.60f), style = Stroke(bead * 0.10f, cap = StrokeCap.Round),
        )
    }
    // The edge of the lids over it.
    val upper = -r * open.coerceAtMost(1.08f) * (1f - 0.12f * joy)
    val shut = (1f - open).coerceIn(0f, 1f)
    if (shut > 0.12f || joy > 0.2f) {
        drawPath(
            Path().apply { moveTo(-r, 0f); cubicTo(-r, upper * 0.82f, -r * 0.62f, upper, 0f, upper); cubicTo(r * 0.62f, upper, r, upper * 0.82f, r, 0f) },
            line, style = Stroke(r * 0.12f, cap = StrokeCap.Round),
        )
    }
}
