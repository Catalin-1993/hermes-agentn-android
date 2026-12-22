package com.mobilefork.hermesagent.ui.shell

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.ui.theme.Button
import com.mobilefork.hermesagent.ui.theme.HermesEasing
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.TextButton
import com.mobilefork.hermesagent.ui.theme.chosenInk

private val WideButtonHeight = 50.dp

/**
 * The main action of a sheet or a form, as wide as its cards. While [busy] it keeps its place and shows it is
 * at work; [done] shows a tick, for a form that stays open once it is saved.
 */
@Composable
internal fun ShellMainButton(
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    busy: Boolean = false,
    done: Boolean = false,
    @DrawableRes iconRes: Int? = null,
    onClick: () -> Unit,
) {
    Button(onClick = { if (!busy) onClick() }, enabled = enabled, modifier = modifier.fillMaxWidth().heightIn(min = WideButtonHeight)) {
        AnimatedContent(
            targetState = if (busy) MainButtonFace.Busy else if (done) MainButtonFace.Done else MainButtonFace.Label,
            transitionSpec = { (fadeIn(tween(180, delayMillis = 60)) + scaleIn(tween(240, easing = HermesEasing), initialScale = 0.8f)) togetherWith fadeOut(tween(90)) },
            contentAlignment = Alignment.Center,
            label = "mainButton",
        ) { face ->
            when (face) {
                MainButtonFace.Label -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (iconRes != null) Icon(painterResource(iconRes), contentDescription = null, modifier = Modifier.size(20.dp))
                    WideLabel(label)
                }
                MainButtonFace.Busy -> CircularProgressIndicator(Modifier.size(20.dp), color = LocalContentColor.current, strokeWidth = 2.dp)
                MainButtonFace.Done -> Icon(painterResource(R.drawable.ic_ui_check), contentDescription = label, modifier = Modifier.size(22.dp))
            }
        }
    }
}

private enum class MainButtonFace { Label, Busy, Done }

/** Another action, under or beside the main one: its words alone; [destructive] writes them in the error colour. */
@Composable
internal fun ShellQuietButton(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, destructive: Boolean = false, onClick: () -> Unit) {
    val ink = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    TextButton(
        onClick = onClick, enabled = enabled, modifier = modifier.fillMaxWidth().heightIn(min = WideButtonHeight), shape = ButtonDefaults.shape,
        colors = ButtonDefaults.textButtonColors(contentColor = ink),
    ) { WideLabel(label) }
}

@Composable
private fun WideLabel(label: String) =
    Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)

/**
 * What is going on: a sign, a line, what there is to know about it, and what can be done now, straight on the
 * page. [tone] is the colour of the sign; without it something is still at work.
 */
@Composable
internal fun ShellNotice(
    title: String,
    modifier: Modifier = Modifier,
    note: String = "",
    tone: Color? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    Column(modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp)) {
        Row(
            Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = if (note.isBlank()) Alignment.CenterVertically else Alignment.Top,
        ) {
            if (tone == null) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else ShellStatusDot(tone)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                if (note.isNotBlank()) Text(note, style = MaterialTheme.typography.bodyMedium, color = LocalHermesGlassTokens.current.mutedText)
            }
        }
        // The words of the actions stand under the line, past its sign.
        if (actions != null) Row(Modifier.fillMaxWidth().padding(start = 20.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), content = actions)
    }
}

@Composable
internal fun ShellStatusDot(tone: Color) = Box(Modifier.padding(5.dp).size(10.dp).background(tone, CircleShape))

/** One thing to do: its icon and its name, in the error colour when it takes something away. */
@Composable
internal fun ShellActionRow(
    label: String,
    @DrawableRes iconRes: Int,
    modifier: Modifier = Modifier,
    subtitle: String = "",
    destructive: Boolean = false,
    onClick: () -> Unit,
) = ShellListRow(
    title = label,
    subtitle = subtitle,
    titleColor = if (destructive) MaterialTheme.colorScheme.error else null,
    modifier = modifier,
    onClick = onClick,
    leading = { ShellRowIcon(iconRes, destructive = destructive) },
)

/** The end of a row that adds what it names: a plus, which turns to a tick once it is added. */
@Composable
internal fun ShellAddMark(added: Boolean = false) {
    val ink = if (added) LocalHermesGlassTokens.current.mutedText else chosenInk()
    Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
        AnimatedContent(
            targetState = added,
            transitionSpec = { (fadeIn(tween(140)) + scaleIn(tween(240, easing = HermesEasing), initialScale = 0.4f)) togetherWith fadeOut(tween(90)) },
            contentAlignment = Alignment.Center,
            label = "addMark",
        ) { Icon(painterResource(if (it) R.drawable.ic_ui_check else R.drawable.ic_ui_plus), contentDescription = null, tint = ink, modifier = Modifier.size(22.dp)) }
    }
}

/**
 * A page or a list with nothing in it yet: its icon, a line that says so, one that says what brings
 * something here, and the way to do it.
 */
@Composable
internal fun ShellEmptyState(
    @DrawableRes iconRes: Int,
    title: String,
    modifier: Modifier = Modifier,
    note: String = "",
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(painterResource(iconRes), contentDescription = null, tint = LocalHermesGlassTokens.current.mutedText, modifier = Modifier.size(40.dp))
        Text(title, modifier = Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
        if (note.isNotBlank()) {
            Text(note, modifier = Modifier.widthIn(max = 300.dp), style = MaterialTheme.typography.bodyMedium, color = LocalHermesGlassTokens.current.mutedText, textAlign = TextAlign.Center)
        }
        if (action != null) Column(Modifier.padding(top = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) { action() }
    }
}
