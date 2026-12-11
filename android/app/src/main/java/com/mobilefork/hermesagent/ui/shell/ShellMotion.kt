package com.mobilefork.hermesagent.ui.shell

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.mobilefork.hermesagent.ui.theme.HermesEasing

private const val PAGE_SLIDE_MS = 460
private const val TAB_SLIDE_MS = 360
private const val OVERLAY_OPEN_MS = 420
private const val OVERLAY_CLOSE_MS = 280

/**
 * One page moves out as the next moves in, side by side, as when scrolling from one to the other.
 * [forward] is a page further right in the bar, or one opened from the page that is leaving.
 */
internal fun shellPageSlide(forward: Boolean): ContentTransform {
    val direction = if (forward) 1 else -1
    return ContentTransform(
        targetContentEnter = slideInHorizontally(tween(PAGE_SLIDE_MS, easing = HermesEasing)) { width -> direction * width } +
            fadeIn(tween(PAGE_SLIDE_MS / 2, easing = HermesEasing), initialAlpha = 0.4f),
        initialContentExit = slideOutHorizontally(tween(PAGE_SLIDE_MS, easing = HermesEasing)) { width -> -direction * width } +
            fadeOut(tween(PAGE_SLIDE_MS / 2, easing = HermesEasing), targetAlpha = 0.4f),
        sizeTransform = SizeTransform(clip = false),
    )
}

/** The parts of one page: the same motion over a shorter way, since the page itself stays. */
@Composable
internal fun ShellTabContent(
    selectedIndex: Int,
    modifier: Modifier = Modifier,
    content: @Composable (Int) -> Unit,
) {
    AnimatedContent(
        targetState = selectedIndex,
        modifier = modifier,
        transitionSpec = {
            val direction = if (targetState > initialState) 1 else -1
            (
                slideInHorizontally(tween(TAB_SLIDE_MS, easing = HermesEasing)) { width -> direction * width / 4 } +
                    fadeIn(tween(TAB_SLIDE_MS, easing = HermesEasing))
                ) togetherWith (
                slideOutHorizontally(tween(TAB_SLIDE_MS, easing = HermesEasing)) { width -> -direction * width / 4 } +
                    fadeOut(tween(TAB_SLIDE_MS / 2, easing = HermesEasing))
                ) using SizeTransform(clip = false)
        },
        label = "shellTab",
    ) { index -> content(index) }
}

/**
 * A page over the whole app, shown while [value] is not null. It rises into place and sinks back; the
 * value it was opened with stays until it is gone, so it never empties on its way out.
 */
@Composable
internal fun <T : Any> ShellOverlay(value: T?, content: @Composable (T) -> Unit) {
    var last by remember { mutableStateOf(value) }
    if (value != null) last = value
    AnimatedVisibility(
        visible = value != null,
        enter = slideInVertically(tween(OVERLAY_OPEN_MS, easing = HermesEasing)) { height -> height / 8 } +
            scaleIn(tween(OVERLAY_OPEN_MS, easing = HermesEasing), initialScale = 0.96f) +
            fadeIn(tween(OVERLAY_OPEN_MS * 2 / 3, easing = HermesEasing)),
        exit = slideOutVertically(tween(OVERLAY_CLOSE_MS, easing = HermesEasing)) { height -> height / 8 } +
            scaleOut(tween(OVERLAY_CLOSE_MS, easing = HermesEasing), targetScale = 0.97f) +
            fadeOut(tween(OVERLAY_CLOSE_MS, easing = HermesEasing)),
        label = "shellOverlay",
    ) {
        last?.let { content(it) }
    }
}
