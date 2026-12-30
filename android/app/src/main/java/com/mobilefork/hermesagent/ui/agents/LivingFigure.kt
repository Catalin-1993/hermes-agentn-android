package com.mobilefork.hermesagent.ui.agents

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.toSize

/**
 * A living character on a stage larger than its face. [open] is how large the stage is: 0 a small circle with its
 * head and shoulders, 1 a panel with its upper body, 2 the whole screen with all of it. [headroom] and [footroom]
 * are what is written over the stage at its top and bottom, in pixels. [largest] is the size of the stage fully
 * open: the picture is that large from the start, so only the camera moves while the stage grows.
 */
@Composable
internal fun LivingFigure(
    look: LivingLook,
    life: Life,
    open: () -> Float,
    headroom: () -> Float,
    footroom: () -> Float,
    light: Color,
    largest: DpSize,
    modifier: Modifier = Modifier,
) {
    val body = look.character.body
    var room by remember { mutableStateOf(Size.Zero) }
    fun shot(): AvatarShot = shotOf(body, room.width.coerceAtLeast(1f), room.height.coerceAtLeast(1f), open(), headroom(), footroom())
    Box(modifier.onSizeChanged { room = it.toSize() }) {
        Canvas(Modifier.fillMaxSize()) {
            // The light of the room behind it, so dark fur stands out from a dark page.
            val at = shot()
            val around = minOf(at.unit * 2f, size.maxDimension / 2f)
            val glow = Offset(size.width / 2f, at.floor - at.unit * 1.35f)
            drawCircle(Brush.radialGradient(0f to light, 1f to Color.Transparent, center = glow, radius = around), around, glow)
        }
        AvatarScene(look, life, Modifier.wrapContentSize(Alignment.TopCenter, unbounded = true).requiredSize(largest)) { shot() }
    }
}
