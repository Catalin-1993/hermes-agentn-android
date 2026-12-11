package com.mobilefork.hermesagent.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties

/** Starts quickly and settles slowly: the curve everything in the app that opens or slides follows. */
internal val HermesEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

private const val MENU_OPEN_MS = 280
private const val MENU_CLOSE_MS = 170

/**
 * The app's menu. Material's opens in a tenth of a second, which reads as appearing at once; this one
 * grows out of the place that was touched and folds back into it.
 */
@Composable
internal fun DropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    offset: DpOffset = DpOffset.Zero,
    shape: Shape = RoundedCornerShape(20.dp),
    containerColor: Color = MaterialTheme.colorScheme.surface,
    content: @Composable ColumnScope.() -> Unit,
) {
    val state = remember { MutableTransitionState(false) }
    state.targetState = expanded
    if (!state.currentState && !state.targetState) return
    var origin by remember { mutableStateOf(TransformOrigin(0f, 0f)) }
    val density = LocalDensity.current
    val position = remember(offset, density) { MenuPosition(offset, density) { anchor, menu -> origin = menuOrigin(anchor, menu) } }
    Popup(popupPositionProvider = position, onDismissRequest = onDismissRequest, properties = PopupProperties(focusable = true)) {
        val transition = rememberTransition(state, label = "menu")
        val shown by transition.animateFloat(
            transitionSpec = { tween(if (targetState) MENU_OPEN_MS else MENU_CLOSE_MS, easing = HermesEasing) },
            label = "menuShown",
        ) { if (it) 1f else 0f }
        Surface(
            modifier = Modifier
                // Room for the shadow, which the popup's window would otherwise cut.
                .padding(MENU_SHADOW_ROOM)
                .graphicsLayer {
                    alpha = shown
                    scaleX = 0.82f + 0.18f * shown
                    scaleY = 0.72f + 0.28f * shown
                    transformOrigin = origin
                },
            shape = shape,
            color = containerColor,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shadowElevation = 10.dp,
        ) {
            Column(
                modifier = modifier
                    .width(IntrinsicSize.Max)
                    .widthIn(min = 160.dp, max = 300.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 8.dp),
                content = content,
            )
        }
    }
}

private val MENU_SHADOW_ROOM = 12.dp

/** Below the anchor and level with its start; above it, or level with its end, where there is no room. */
private class MenuPosition(
    private val offset: DpOffset,
    private val density: Density,
    private val onPlaced: (anchor: IntRect, menu: IntRect) -> Unit,
) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val room = with(density) { MENU_SHADOW_ROOM.roundToPx() }
        val shiftX = with(density) { offset.x.roundToPx() }
        val shiftY = with(density) { offset.y.roundToPx() }
        val placed = menuPlace(anchorBounds, windowSize, popupContentSize, room, shiftX, shiftY)
        onPlaced(
            IntRect(anchorBounds.left + shiftX, anchorBounds.bottom + shiftY, anchorBounds.right + shiftX, anchorBounds.bottom + shiftY),
            IntRect(placed, popupContentSize),
        )
        return placed
    }
}

internal fun menuPlace(anchor: IntRect, window: IntSize, menu: IntSize, room: Int, shiftX: Int, shiftY: Int): IntOffset {
    val fromStart = anchor.left + shiftX - room
    val x = if (fromStart + menu.width <= window.width + room) fromStart else anchor.right + shiftX + room - menu.width
    val below = anchor.bottom + shiftY - room
    val y = if (below + menu.height <= window.height) below else anchor.top + minOf(shiftY, 0) + room - menu.height
    return IntOffset(
        x.coerceIn(-room, (window.width + room - menu.width).coerceAtLeast(-room)),
        y.coerceIn(0, (window.height - menu.height).coerceAtLeast(0)),
    )
}

/** The point of the menu nearest to what opened it, as a fraction of its size. */
private fun menuOrigin(anchor: IntRect, menu: IntRect): TransformOrigin {
    fun part(at: Int, from: Int, size: Int) = if (size <= 0) 0f else ((at - from) / size.toFloat()).coerceIn(0f, 1f)
    return TransformOrigin(part(anchor.center.x, menu.left, menu.width), part(anchor.bottom, menu.top, menu.height))
}
