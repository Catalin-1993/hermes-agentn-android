package com.mobilefork.hermesagent.ui.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.first
import kotlin.math.ceil

/** How many letters are still coming up at the end of text that is being written. */
internal const val REVEAL_SOFT_CHARS = 18

private const val REVEAL_MIN_SPEED = 42f
private const val REVEAL_MAX_SPEED = 600f

/** The share of what is waiting that is written each second, so a long reply does not fall behind. */
private const val REVEAL_CATCH_UP = 1.3f

/** How quickly the pace itself changes: a burst of text speeds the writing up, it does not jerk it. */
private const val REVEAL_PACE_CHANGE = 5f

/** Where the writing is, in letters, and how fast it goes, in letters per second. */
internal data class RevealPace(val shown: Float, val speed: Float)

/**
 * The next moment of text being written, [seconds] after [now]. It runs [REVEAL_SOFT_CHARS] past the end,
 * so the last letters come up fully as well.
 */
internal fun nextReveal(now: RevealPace, length: Int, seconds: Float): RevealPace {
    val wanted = ((length - now.shown) * REVEAL_CATCH_UP).coerceIn(REVEAL_MIN_SPEED, REVEAL_MAX_SPEED)
    val speed = now.speed + (wanted - now.speed) * (REVEAL_PACE_CHANGE * seconds).coerceAtMost(1f)
    val end = (length + REVEAL_SOFT_CHARS).toFloat()
    return RevealPace((now.shown + speed * seconds).coerceAtMost(end), speed)
}

/**
 * How much of a text of [length] letters is written. Replies arrive in bursts, or all at once; the screen
 * writes them at a steady pace. Text that was there from the start ([arriving] false) is whole at once,
 * and so is everything when the phone's animations are off.
 */
@Composable
internal fun rememberRevealedChars(length: Int, arriving: Boolean): Float {
    val target by rememberUpdatedState(length)
    var shown by remember { mutableFloatStateOf(if (arriving) 0f else (length + REVEAL_SOFT_CHARS).toFloat()) }
    LaunchedEffect(Unit) {
        val still = currentCoroutineContext()[MotionDurationScale]?.scaleFactor == 0f
        while (true) {
            snapshotFlow { shown != (target + REVEAL_SOFT_CHARS).toFloat() }.first { it }
            if (still || shown > target + REVEAL_SOFT_CHARS) {
                shown = (target + REVEAL_SOFT_CHARS).toFloat()
                continue
            }
            // Only new letters come up; those already on screen stay as they are.
            var pace = RevealPace(shown.coerceAtLeast(0f), REVEAL_MIN_SPEED)
            var last = withFrameNanos { it }
            while (pace.shown < target + REVEAL_SOFT_CHARS) {
                val frame = withFrameNanos { it }
                pace = nextReveal(pace, target, ((frame - last) / 1_000_000_000f).coerceIn(0f, 0.1f))
                last = frame
                shown = pace.shown
            }
        }
    }
    return shown
}

/**
 * [text] up to [shown] letters, the last ones fading in one after another. The word being written is laid
 * out whole, its unwritten letters invisible, so it does not jump to the next line halfway through.
 */
internal fun softlyRevealed(text: AnnotatedString, shown: Float, color: Color): AnnotatedString {
    val length = text.length
    if (shown >= length + REVEAL_SOFT_CHARS) return text
    val written = ceil(shown).toInt().coerceIn(0, length)
    var end = written
    while (end < length && !text[end].isWhitespace()) end++
    return buildAnnotatedString {
        append(text.subSequence(0, end))
        for (index in (written - REVEAL_SOFT_CHARS).coerceAtLeast(0) until end) {
            val part = ((shown - index) / REVEAL_SOFT_CHARS).coerceIn(0f, 1f)
            addStyle(SpanStyle(color = color.copy(alpha = color.alpha * part * (2f - part))), index, index + 1)
        }
    }
}
