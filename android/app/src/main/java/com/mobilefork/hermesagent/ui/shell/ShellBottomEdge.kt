package com.mobilefork.hermesagent.ui.shell

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.ui.chat.CHAT_COMPOSER_HEIGHT
import com.mobilefork.hermesagent.ui.chat.CHAT_COMPOSER_LOWER_BY
import com.mobilefork.hermesagent.ui.theme.canvasVeil

/** Where a page starts to dissolve over the tab bar, and where it is gone: just above the open page's circle. */
internal val ShellVeilTop = 100.dp
internal val ShellVeilSolid = 67.dp

/**
 * Who fades a page out at the bottom. The shell does it just above its tab bar, over everything; a page
 * with a box floating there (a message box, a search bar) fades behind that box itself, because the
 * shell's veil would lie on top of it.
 */
@Stable
internal class ShellBottomEdge {
    var floatingBoxes by mutableIntStateOf(0)
}

internal val LocalShellBottomEdge = staticCompositionLocalOf { ShellBottomEdge() }

/** Says that the page now has a box of its own floating over the tab bar, for as long as [shown]. */
@Composable
internal fun ShellFloatingBox(shown: Boolean = true) {
    val edge = LocalShellBottomEdge.current
    if (shown) {
        DisposableEffect(edge) {
            edge.floatingBoxes++
            onDispose { edge.floatingBoxes-- }
        }
    }
}

/** The shell's own veil, down to the very bottom of the screen: nothing shows between or under the buttons. */
@Composable
internal fun ShellBarVeil(modifier: Modifier = Modifier, edge: ShellBottomEdge = LocalShellBottomEdge.current) {
    val presence by animateFloatAsState(if (edge.floatingBoxes > 0) 0f else 1f, tween(180), label = "barVeil")
    val system = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    ShellVeil(height = ShellVeilTop + system, solid = ShellVeilSolid + system, modifier = modifier.graphicsLayer { alpha = presence })
}

/** Where a box that floats over the tab bar has its lower edge: the chat's message box, a search bar. */
private val BoxBottom = ShellBottomClearance - CHAT_COMPOSER_LOWER_BY + 4.dp

/** The page dissolving behind such a box, gone by its middle. [system] is the navigation bar's height, on a page that draws under it. */
@Composable
internal fun ShellBoxVeil(modifier: Modifier = Modifier, system: Dp = 0.dp) {
    val below = BoxBottom + system
    ShellVeil(height = below + CHAT_COMPOSER_HEIGHT + 24.dp, solid = below + CHAT_COMPOSER_HEIGHT / 2, modifier = modifier)
}

/** The bottom space content leaves when such a box floats over it. */
@Composable
internal fun shellBoxClearance(): Dp = ShellBottomClearance - CHAT_COMPOSER_LOWER_BY + CHAT_COMPOSER_HEIGHT + 20.dp

/** A page dissolving into the canvas: clear at the top, gone [solid] above the bottom, along one smooth curve. */
@Composable
internal fun ShellVeil(height: Dp, solid: Dp, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(height).canvasVeil { veilStops((height - solid) / height) })
}

/** What scrolls under the head of a page dissolves there instead of being cut; it shows only while something is hidden. */
@Composable
internal fun ShellTopVeil(scrolled: Boolean, modifier: Modifier = Modifier) {
    val presence by animateFloatAsState(if (scrolled) 1f else 0f, tween(180), label = "topVeil")
    Box(modifier.fillMaxWidth().height(28.dp).graphicsLayer { alpha = presence }.canvasVeil { veilStops(1f).map { (at, cover) -> at to 1f - cover } })
}

/** How opaque the veil is at each height: nothing at the top, everything from [end] down. */
internal fun veilStops(end: Float): List<Pair<Float, Float>> = List(VEIL_STEPS + 2) { i ->
    val t = (i / VEIL_STEPS.toFloat()).coerceAtMost(1f)
    (if (i > VEIL_STEPS) 1f else t * end) to t * t * (3f - 2f * t)
}

private const val VEIL_STEPS = 8
