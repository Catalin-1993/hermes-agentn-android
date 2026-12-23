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
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A plush character's pictures: its body, whose smooth face is empty, one arm with its hand, and one leg, which
 * only the large pictures have. They were rendered in 3D hair by hair (tools/plush-avatars); the face is drawn live over them, and the body is bent as it turns. Lengths below are in the
 * units it was modelled in: the body's picture is [SPAN] of them across.
 */
class PlushArt internal constructor(internal val body: Bitmap, internal val arm: Bitmap, internal val leg: Bitmap?, internal val dark: Boolean) {
    companion object {
        internal const val SPAN = 2.6f

        /** The height, in the model, of the middle of the body's picture. */
        internal const val MIDDLE = -0.06f
        internal const val ARM_SPAN = 1.4f

        /** How far above its shoulder the arm's picture begins, and above its hip the leg's. */
        internal const val ARM_TOP = 0.25f
        internal const val LEG_SPAN = 0.95f
        internal const val LEG_TOP = 0.415f
        private val loaded = ConcurrentHashMap<Pair<AvatarPreset, Boolean>, PlushArt>()

        /** [large] for a character that fills much of the screen; elsewhere half the size is plenty. */
        fun of(context: Context, character: AvatarPreset, large: Boolean = false): PlushArt? {
            val (body, arm, leg) = when (character) {
                AvatarPreset.Nox -> Triple(R.drawable.plush_nox_body, R.drawable.plush_nox_arm, R.drawable.plush_nox_leg)
                AvatarPreset.Puf -> Triple(R.drawable.plush_puf_body, R.drawable.plush_puf_arm, R.drawable.plush_puf_leg)
                else -> return null
            }
            return loaded.getOrPut(character to large) {
                // Small copies are kept beside the large one, so fur does not shimmer in a list.
                fun picture(id: Int) = BitmapFactory.decodeResource(
                    context.resources, id,
                    BitmapFactory.Options().apply { inScaled = false; inSampleSize = if (large) 1 else 2 },
                ).apply { setHasMipMap(true) }
                PlushArt(picture(body), picture(arm), if (large) picture(leg) else null, dark = character == AvatarPreset.Nox)
            }
        }

        /** Lets go of the large pictures once nobody is on the big stage any more. */
        fun forgetLarge() { loaded.keys.removeAll { it.second } }
    }
}

@Composable
internal fun rememberPlushArt(character: AvatarPreset, large: Boolean = false): PlushArt? {
    val context = LocalContext.current
    return remember(character, large) { PlushArt.of(context, character, large) }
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

private fun ease(x: Float): Float = x.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

/** How much of the head's tilt a height of the body takes: none at the belly, all of it at the eyes. */
private fun neckAt(z: Float): Float = ease((z + 0.45f) / 0.80f)
private const val NECK = -0.20f

/** How far the head is bent in its neck, in radians; the rest of [FacePose.roll] tips the whole body. */
private val FacePose.neck: Float get() = 0.75f * roll

internal fun Stage.plush(art: PlushArt) {
    val unit = half * 2f / PlushArt.SPAN
    /** A spot of the model on the screen, after it has breathed in and the head has bent, turned and bowed. */
    fun place(x0: Float, z0: Float): Offset {
        val belly = 1f - ((z0 + 0.50f) / 0.62f).let { it * it }.coerceAtMost(1f)
        val x1 = x0 * (1f + 0.016f * pose.chest * belly)
        val bend = pose.neck * neckAt(z0)
        val x = x1 * cos(bend) + (z0 - NECK) * sin(bend)
        val z = NECK + (z0 - NECK) * cos(bend) - x1 * sin(bend)
        val out = depthAt(x0, z0) * turnAt(z0)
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
    arm(art, unit, side = -1f, pose.armLeft, pose.elbowLeft, pose.handLeft)
    arm(art, unit, side = 1f, pose.armRight, pose.elbowRight, pose.handRight)
}

private const val ARM_COLUMNS = 6
private const val ARM_ROWS = 26

/** How long the arm is against how it was modelled. */
private const val ARM_LENGTH = 1.0f
private val ShadePaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
    colorFilter = android.graphics.PorterDuffColorFilter(android.graphics.Color.BLACK, android.graphics.PorterDuff.Mode.SRC_IN)
}

/** The bend of a limb from the shoulder down, [s] units along it: the elbow, then the wrist, each over a soft length. */
private fun armAngle(s: Float, upper: Float, elbow: Float, hand: Float): Float =
    Math.toRadians((upper + elbow * ease((s - 0.22f) / 0.30f) + hand * ease((s - 0.58f) / 0.22f)).toDouble()).toFloat()

/**
 * One arm, bent at its elbow and its wrist; the left one is the right one's mirror image. Across the body it
 * throws a soft shade on the fur behind it.
 */
private fun Stage.arm(art: PlushArt, unit: Float, side: Float, upper: Float, elbow: Float, hand: Float) {
    val raised = ease(upper / 110f)
    val at = Offset(
        c.x + side * (0.71f - 0.10f * pose.yaw * side - 0.05f * raised) * unit,
        c.y + (PlushArt.MIDDLE + 0.06f - 0.07f * raised - 0.09f * pose.shoulders) * unit,
    )
    val mesh = FloatArray((ARM_COLUMNS + 1) * (ARM_ROWS + 1) * 2)
    val length = PlushArt.ARM_SPAN / ARM_ROWS
    // Along the middle of the arm, out from the body and down.
    var s = -PlushArt.ARM_TOP
    val start = armAngle(0f, upper, elbow, hand)
    var out = sin(start) * s
    var down = cos(start) * s
    for (row in 0..ARM_ROWS) {
        val turn = armAngle(s, upper, elbow, hand)
        val curve = (armAngle(s + 0.02f, upper, elbow, hand) - armAngle(s - 0.02f, upper, elbow, hand)) / 0.04f
        for (column in 0..ARM_COLUMNS) {
            var u = (column / ARM_COLUMNS.toFloat() - 0.5f) * PlushArt.ARM_SPAN
            // Inside a bend the fur is pressed together instead of folding over itself.
            if (u * curve > 0f) u = kotlin.math.tanh(u * curve * 0.8f) / (curve * 0.8f)
            val i = (row * (ARM_COLUMNS + 1) + column) * 2
            mesh[i] = at.x + side * (out + cos(turn) * u) * ARM_LENGTH * unit
            mesh[i + 1] = at.y + (down - sin(turn) * u) * ARM_LENGTH * unit
        }
        val ahead = armAngle(s + length / 2f, upper, elbow, hand)
        out += sin(ahead) * length
        down += cos(ahead) * length
        s += length
    }
    on.drawIntoCanvas {
        val across = ease(-elbow / 60f)
        if (across > 0f) {
            for (step in 1..3) {
                it.nativeCanvas.save()
                it.nativeCanvas.translate(0f, unit * 0.022f * step)
                ShadePaint.alpha = (255 * 0.10f * across).toInt()
                it.nativeCanvas.drawBitmapMesh(art.arm, ARM_COLUMNS, ARM_ROWS, mesh, 0, null, 0, ShadePaint)
                it.nativeCanvas.restore()
            }
        }
        it.nativeCanvas.drawBitmapMesh(art.arm, ARM_COLUMNS, ARM_ROWS, mesh, 0, null, 0, PicturePaint)
    }
}

/** The legs: the feet stay where they stand while the hips go with the body, whose picture then covers them. */
internal fun DrawScope.legs(art: PlushArt, feet: Offset, body: Offset, unit: Float) {
    val picture = art.leg ?: return
    val rows = 8
    for (side in listOf(-1f, 1f)) {
        val mesh = FloatArray((rows + 1) * 4)
        for (row in 0..rows) {
            val z = PlushArt.LEG_TOP - row / rows.toFloat() * PlushArt.LEG_SPAN
            // 1 at the hip, 0 at the foot.
            val high = ease((z + 0.36f) / 0.50f)
            val x = feet.x + side * 0.37f * unit + (body.x - feet.x) * high
            val y = feet.y + (PlushArt.MIDDLE + 1.24f - z) * unit + (body.y - feet.y) * high
            for (edge in 0..1) {
                mesh[(row * 2 + edge) * 2] = x + side * (edge - 0.5f) * PlushArt.LEG_SPAN * unit
                mesh[(row * 2 + edge) * 2 + 1] = y
            }
        }
        drawIntoCanvas { it.nativeCanvas.drawBitmapMesh(picture, 1, rows, mesh, 0, null, 0, PicturePaint) }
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
            rotate(Math.toDegrees((pose.neck * neckAt(z)).toDouble()).toFloat(), Offset.Zero)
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
