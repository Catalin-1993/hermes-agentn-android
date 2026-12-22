package com.mobilefork.hermesagent.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RippleConfiguration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The answer everything tappable gives to a finger: it settles a little inward and takes a soft wash that
 * leaves more slowly than it came. Material's own controls keep their ripple, made as quiet as the wash, and
 * those that already move on their own add nothing here.
 *
 * MaterialTheme sets its own ripple each time it is used, so a page that nests one wraps its content again.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HermesTouch(content: @Composable () -> Unit) {
    val ink = MaterialTheme.colorScheme.onSurface
    val strength = if (LocalHermesGlassTokens.current.lightCanvas) 0.06f else 0.10f
    val touch = remember(ink, strength) { HermesTouchIndication(ink.copy(alpha = strength), settles = true) }
    val ripple = remember(ink, strength) {
        RippleConfiguration(
            color = ink,
            rippleAlpha = RippleAlpha(draggedAlpha = strength, focusedAlpha = 0.10f, hoveredAlpha = 0.04f, pressedAlpha = strength),
        )
    }
    CompositionLocalProvider(LocalIndication provides touch, LocalRippleConfiguration provides ripple, content = content)
}

/** The same wash without the settling, for a control that already scales under the finger. */
@Composable
internal fun rememberHermesWash(color: Color = MaterialTheme.colorScheme.onSurface): IndicationNodeFactory {
    val strength = if (LocalHermesGlassTokens.current.lightCanvas) 0.06f else 0.10f
    return remember(color, strength) { HermesTouchIndication(color.copy(alpha = strength), settles = false) }
}

private data class HermesTouchIndication(val wash: Color, val settles: Boolean) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = HermesTouchNode(interactionSource, wash, settles)
}

/** A pressed element draws in by this much on each side, so a wide row and a small chip move alike. */
private val PressInset = 4.dp
private const val SMALLEST_PRESSED = 0.94f

/** Anything taller is a part of the page rather than a control, and stays still. */
private val TallestSettling = 220.dp

private class HermesTouchNode(
    private val interactions: InteractionSource,
    private val wash: Color,
    private val settles: Boolean,
) : Modifier.Node(), DrawModifierNode {
    private val pressed = Animatable(0f)
    private val rested = Animatable(0f)

    override fun onAttach() {
        coroutineScope.launch {
            var moving: Job? = null
            interactions.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> {
                        moving?.cancel()
                        moving = launch { pressed.animateTo(1f, tween(90, easing = LinearOutSlowInEasing)) }
                    }
                    // A quick tap still shows the whole press before it lets go.
                    is PressInteraction.Release -> {
                        val going = moving
                        moving = launch { going?.join(); pressed.animateTo(0f, tween(340, easing = HermesEasing)) }
                    }
                    is PressInteraction.Cancel -> {
                        moving?.cancel()
                        moving = launch { pressed.animateTo(0f, tween(200, easing = HermesEasing)) }
                    }
                    is FocusInteraction.Focus -> launch { rested.animateTo(1f, tween(120)) }
                    is FocusInteraction.Unfocus -> launch { rested.animateTo(0f, tween(180)) }
                    is HoverInteraction.Enter -> launch { rested.animateTo(0.6f, tween(120)) }
                    is HoverInteraction.Exit -> launch { rested.animateTo(0f, tween(180)) }
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        val press = pressed.value
        if (settles && press > 0f && size.height <= TallestSettling.toPx() && size.width > 0f) {
            val deepest = (1f - 2f * PressInset.toPx() / size.width).coerceAtLeast(SMALLEST_PRESSED)
            scale(1f - (1f - deepest) * press) { this@draw.drawContent() }
        } else {
            drawContent()
        }
        val shade = maxOf(press, rested.value)
        if (shade > 0f) drawRect(wash.copy(alpha = wash.alpha * shade))
    }
}
