package com.mobilefork.hermesagent.ui.shell

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.ui.theme.TextButton
import kotlinx.coroutines.delay

/** What was just done, and the way back from it. */
@Stable
internal class ShellUndoState {
    internal class Done(val text: String, val undo: (() -> Unit)?)

    internal var done by mutableStateOf<Done?>(null)
        private set

    fun show(text: String, undo: (() -> Unit)? = null) {
        done = Done(text, undo)
    }

    fun clear() {
        done = null
    }
}

@Composable
internal fun rememberShellUndoState(): ShellUndoState = remember { ShellUndoState() }

/** A line that says what happened and takes it back; it leaves by itself. */
@Composable
internal fun ShellUndoBar(state: ShellUndoState, undoLabel: String, modifier: Modifier = Modifier) {
    val done = state.done
    // What it said stays readable while it leaves.
    var last by remember { mutableStateOf(done) }
    if (done != null) last = done
    LaunchedEffect(done) {
        if (done != null) {
            delay(if (done.undo == null) 2_600 else 6_000)
            state.clear()
        }
    }
    AnimatedVisibility(
        visible = done != null,
        modifier = modifier,
        enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 2 },
        exit = fadeOut(tween(140)) + slideOutVertically(tween(180)) { it / 2 },
    ) {
        Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            shadowElevation = 6.dp,
            modifier = Modifier.widthIn(max = 480.dp).semantics { liveRegion = LiveRegionMode.Polite }.testTag("HermesUndoBar"),
        ) {
            Row(
                Modifier.heightIn(min = 48.dp).padding(start = 20.dp, end = if (last?.undo == null) 20.dp else 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(last?.text.orEmpty(), modifier = Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                last?.undo?.let { undo ->
                    TextButton(
                        onClick = { state.clear(); undo() },
                        colors = androidx.compose.material3.ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.inversePrimary),
                        modifier = Modifier.testTag("HermesUndo"),
                    ) { Text(undoLabel) }
                }
            }
        }
    }
}
