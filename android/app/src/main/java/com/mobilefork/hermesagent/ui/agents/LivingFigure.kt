package com.mobilefork.hermesagent.ui.agents

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.mobilefork.hermesagent.data.AvatarPreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A living character on a stage larger than its face. [open] is how large the stage is: 0 a small circle with its
 * head and shoulders, 1 a panel with its upper body, 2 the whole screen with all of it. [headroom] and [footroom]
 * are what is written over the stage at its top and bottom, in pixels.
 */
@Composable
internal fun LivingFigure(
    look: LivingLook,
    life: Life,
    open: () -> Float,
    headroom: () -> Float,
    footroom: () -> Float,
    light: Color,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val small = rememberPlushArt(look.character)
    // The large pictures take a moment to open; until then the small ones stand in.
    val large by produceState<PlushArt?>(null, look.character) {
        value = withContext(Dispatchers.IO) { PlushArt.of(context, look.character, large = true) }
    }
    DisposableEffect(Unit) { onDispose { PlushArt.forgetLarge() } }
    Canvas(modifier) {
        life.frame.let {
            val stage = open()
            val stands = standing(look.character, size, stage, headroom(), footroom())
            // The light of the room behind it, so dark fur stands out from a dark page.
            val glow = Offset(stands.centre.x, stands.centre.y - stands.half * 0.15f)
            drawCircle(Brush.radialGradient(0f to light, 1f to Color.Transparent, center = glow, radius = stands.half * 1.5f), stands.half * 1.5f, glow)
            drawCharacter(look.character, look.color, life.puppet.pose, large ?: small, stands, whole = stage.coerceIn(0f, 1f))
        }
    }
}

/** What of a character a stage shows, in halves of its picture around its middle: from [top] down to [low], [wide] to each side. */
private class Shot(val top: Float, val low: Float, val wide: Float)

private fun shots(character: AvatarPreset): List<Shot> = when (character) {
    // Head and shoulders; down to the belly with room for raised hands; all of it, down to the feet.
    AvatarPreset.Nox, AvatarPreset.Puf -> listOf(Shot(-1.15f, 0.62f, 0.86f), Shot(-0.98f, 0.62f, 1.10f), Shot(-1.02f, 1.24f, 1.28f))
    AvatarPreset.Orbi -> listOf(Shot(-1.02f, 1.02f, 1.02f), Shot(-0.92f, 1.10f, 1.30f), Shot(-0.95f, 1.30f, 1.34f))
    AvatarPreset.Volt -> listOf(Shot(-1.16f, 1.10f, 1.10f), Shot(-0.98f, 1.02f, 1.22f), Shot(-1.00f, 1.86f, 1.20f))
}

/** The camera: it goes from one shot to the next as the stage opens. */
internal fun standing(character: AvatarPreset, size: Size, open: Float, headroom: Float, footroom: Float): Standing {
    val shots = shots(character)
    fun of(index: Int): Standing {
        val shot = shots[index]
        val top = if (index == 0) 0f else headroom
        val room = (size.height - top - (if (index == 2) footroom else 0f)).coerceAtLeast(1f)
        val half = minOf(room / (shot.low - shot.top), size.width / (2f * shot.wide))
        // Standing on the lower edge of its room, or cut by it; in the middle of what is left over on a tall screen.
        val spare = room - half * (shot.low - shot.top)
        val y = top + spare * (if (index == 2) 0.55f else if (index == 1) 1f else 0.5f) - shot.top * half
        return Standing(Offset(size.width / 2f, y), half)
    }
    val from = open.toInt().coerceIn(0, 1)
    val part = (open - from).coerceIn(0f, 1f)
    val a = of(from)
    val b = of(from + 1)
    return Standing(a.centre + (b.centre - a.centre) * part, a.half + (b.half - a.half) * part)
}
