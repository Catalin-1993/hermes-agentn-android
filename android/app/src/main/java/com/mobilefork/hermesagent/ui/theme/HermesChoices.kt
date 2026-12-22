package com.mobilefork.hermesagent.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator as MaterialLinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Slider as MaterialSlider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.R

/** One choice of a few: a quiet pill that takes the accent while it is the chosen one, with nothing around it moving. */
@Composable
fun FilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: @Composable (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val light = LocalHermesGlassTokens.current.lightCanvas
    val fill by animateColorAsState(
        if (selected) scheme.primary.copy(alpha = if (light) 0.12f else 0.24f) else scheme.onSurface.copy(alpha = if (light) 0.055f else 0.10f),
        tween(180), label = "chipFill",
    )
    val ink by animateColorAsState(if (selected) chosenInk() else scheme.onSurface, tween(180), label = "chipInk")
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.4f)
            .hermesPressScale(interaction)
            .heightIn(min = 38.dp)
            .clip(CircleShape)
            .background(fill)
            .selectable(selected = selected, interactionSource = interaction, indication = rememberHermesWash(), enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 15.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalContentColor provides ink) {
            leadingIcon?.invoke()
            ProvideTextStyle(MaterialTheme.typography.labelLarge.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium), label)
        }
    }
}

/** The accent as text, which on the dark canvas needs more light than as a fill. */
@Composable
internal fun chosenInk(): Color {
    val scheme = MaterialTheme.colorScheme
    return if (LocalHermesGlassTokens.current.lightCanvas) scheme.primary else androidx.compose.ui.graphics.lerp(scheme.primary, Color.White, 0.45f)
}

/** Several can be chosen: a round mark that fills with the accent and shows its tick. */
@Composable
fun Checkbox(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val fill by animateColorAsState(if (checked) scheme.primary else Color.Transparent, tween(160), label = "checkFill")
    val rim by animateColorAsState(if (checked) scheme.primary else scheme.onSurface.copy(alpha = 0.28f), tween(160), label = "checkRim")
    val tick by animateFloatAsState(if (checked) 1f else 0f, spring(0.6f, 520f), label = "checkTick")
    Box(
        modifier = modifier
            .then(
                if (onCheckedChange == null) Modifier
                else Modifier.clip(CircleShape).toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onCheckedChange),
            )
            .padding(6.dp)
            .size(24.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .background(fill, CircleShape)
            .border(1.5.dp, rim, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(R.drawable.ic_ui_check), contentDescription = null, tint = scheme.onPrimary,
            modifier = Modifier.size(14.dp).graphicsLayer { alpha = tick.coerceIn(0f, 1f); scaleX = 0.4f + 0.6f * tick; scaleY = 0.4f + 0.6f * tick },
        )
    }
}

/** The app's slider: a slim track and a round white thumb, like its switches. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Slider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val colors = SliderDefaults.colors(
        activeTrackColor = scheme.primary, inactiveTrackColor = scheme.onSurface.copy(alpha = 0.10f),
        activeTickColor = scheme.onPrimary.copy(alpha = 0.8f), inactiveTickColor = scheme.onSurface.copy(alpha = 0.30f),
    )
    MaterialSlider(
        value = value, onValueChange = onValueChange, modifier = modifier, enabled = enabled, valueRange = valueRange, steps = steps,
        onValueChangeFinished = onValueChangeFinished, colors = colors,
        track = { SliderDefaults.Track(sliderState = it, modifier = Modifier.height(6.dp), enabled = enabled, colors = colors, drawStopIndicator = null, thumbTrackGapSize = 0.dp) },
        thumb = {
            Box(
                Modifier.size(24.dp).hermesGlass(
                    shape = CircleShape, fillTop = Color.White, fillBottom = Color.White, rimTop = Color.White, rimBottom = scheme.onSurface.copy(alpha = 0.10f),
                    shadowColor = Color.Black.copy(alpha = 0.18f), shadowRadius = 6.dp, shadowOffsetY = 2.dp,
                ),
            )
        },
    )
}

/** How far something has come: one slim rounded line, without the gap and the dot the stock one has. */
@Composable
fun LinearProgressIndicator(
    progress: () -> Float,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f),
) = MaterialLinearProgressIndicator(progress = progress, modifier = modifier, color = color, trackColor = trackColor, strokeCap = StrokeCap.Round, gapSize = 0.dp, drawStopIndicator = {})

@Composable
fun LinearProgressIndicator(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f),
) = MaterialLinearProgressIndicator(modifier = modifier, color = color, trackColor = trackColor, strokeCap = StrokeCap.Round, gapSize = 0.dp)
