package com.mobilefork.hermesagent.ui.theme

import android.os.Build
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button as MaterialButton
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonElevation
import androidx.compose.material3.IconButton as MaterialIconButton
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton as MaterialOutlinedButton
import androidx.compose.material3.Switch as MaterialSwitch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.TextButton as MaterialTextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The app's glass surface: a translucent vertical fill, a bright rim and a discreet shadow
 * drawn only outside the shape. Android's elevation shadow would show through a translucent
 * fill as a dark patch, so the shadow is painted here and clipped out of the interior.
 */
fun Modifier.hermesGlass(
    shape: Shape,
    fillTop: Color,
    fillBottom: Color,
    rimTop: Color,
    rimBottom: Color,
    shadowColor: Color,
    shadowRadius: Dp = 16.dp,
    shadowOffsetY: Dp = 4.dp,
): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val path = Path().apply { addOutline(outline) }
    val fill = Brush.verticalGradient(listOf(fillTop, fillBottom))
    val rim = Brush.verticalGradient(listOf(rimTop, rimBottom))
    val rimStroke = Stroke(width = 1.dp.toPx())
    val shadowPaint = glassShadowPaint(shadowRadius.toPx(), shadowOffsetY.toPx(), shadowColor)
    onDrawBehind {
        if (shadowPaint != null) {
            clipPath(path, clipOp = ClipOp.Difference) {
                drawIntoCanvas { it.nativeCanvas.drawPath(path.asAndroidPath(), shadowPaint) }
            }
        }
        drawPath(path, fill)
        drawPath(path, rim, style = rimStroke)
    }
}

/** Null below Android 9, where a shadow under a path is not hardware-accelerated. */
private fun glassShadowPaint(radius: Float, offsetY: Float, color: Color): android.graphics.Paint? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P && Build.FINGERPRINT != "robolectric") return null
    return android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        this.color = android.graphics.Color.WHITE
        setShadowLayer(radius, 0f, offsetY, color.toArgb())
    }
}

/** The glass surface in the current theme's colours. */
@Composable
fun Modifier.hermesGlassSurface(
    shape: Shape,
    shadowRadius: Dp = 16.dp,
): Modifier {
    val glass = LocalHermesGlassTokens.current
    return hermesGlass(
        shape = shape,
        fillTop = glass.glassFillTop,
        fillBottom = glass.glassFillBottom,
        rimTop = glass.glassRimTop,
        rimBottom = glass.glassRimBottom,
        shadowColor = glass.softShadow,
        shadowRadius = shadowRadius,
    )
}

/**
 * One row of a long list that reads as one glass card: the [first] row has the card's top corners, the [last]
 * its bottom ones. Each row paints only its own stretch of the card, so the list can stay lazy.
 */
@Composable
fun Modifier.hermesGlassRow(first: Boolean, last: Boolean, radius: Dp, shadowRadius: Dp = 16.dp): Modifier {
    val glass = LocalHermesGlassTokens.current
    val top = if (first) radius else 0.dp
    val bottom = if (last) radius else 0.dp
    return drawWithCache {
        val corner = radius.toPx()
        val around = shadowRadius.toPx() * 2
        // Past an edge that is not the card's own the card goes on, and the clip below hides that part.
        val card = Rect(0f, if (first) 0f else -(corner + around), size.width, size.height + if (last) 0f else corner + around)
        val path = Path().apply { addRoundRect(RoundRect(card, CornerRadius(corner))) }
        val fill = lerp(glass.glassFillTop, glass.glassFillBottom, 0.5f)
        val rim = Brush.verticalGradient(listOf(if (first) glass.glassRimTop else glass.glassRimBottom, glass.glassRimBottom), startY = 0f, endY = size.height)
        val rimStroke = Stroke(width = 1.dp.toPx())
        val shadowPaint = glassShadowPaint(shadowRadius.toPx(), 4.dp.toPx(), glass.softShadow)
        onDrawBehind {
            clipRect(-around, if (first) -around else 0f, size.width + around, size.height + if (last) around else 0f) {
                if (shadowPaint != null) {
                    clipPath(path, clipOp = ClipOp.Difference) {
                        drawIntoCanvas { it.nativeCanvas.drawPath(path.asAndroidPath(), shadowPaint) }
                    }
                }
                drawPath(path, fill)
                drawPath(path, rim, style = rimStroke)
            }
        }
    }.clip(RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom))
}

/** What scrolls under the lower edge fades out over [length] instead of being cut. */
fun Modifier.hermesFadingEdge(length: Dp = 28.dp): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    drawRect(Brush.verticalGradient(listOf(Color.Black, Color.Transparent), startY = size.height - length.toPx(), endY = size.height), blendMode = BlendMode.DstIn)
}

/** A row that scrolls sideways fades out over [length] at the side it goes on past, instead of being cut there. */
fun Modifier.hermesFadingSides(scroll: ScrollState, length: Dp = 28.dp): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    val reach = length.toPx()
    // The fade grows with what is hidden on its side, so it comes and goes with the scroll.
    val before = (scroll.value / reach).coerceIn(0f, 1f)
    val after = ((scroll.maxValue - scroll.value) / reach).coerceIn(0f, 1f)
    if (before > 0f) {
        drawRect(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 1f - before), Color.Black), endX = reach), size = Size(reach, size.height), blendMode = BlendMode.DstIn)
    }
    if (after > 0f) {
        val from = size.width - reach
        drawRect(
            Brush.horizontalGradient(listOf(Color.Black, Color.Black.copy(alpha = 1f - after)), startX = from, endX = size.width),
            topLeft = Offset(from, 0f), size = Size(reach, size.height), blendMode = BlendMode.DstIn,
        )
    }
}

/** The same glass for what floats over a page: solid, so that nothing under it reads through. */
@Composable
fun Modifier.hermesFloatingSurface(
    shape: Shape,
    shadowRadius: Dp = 22.dp,
): Modifier {
    val glass = LocalHermesGlassTokens.current
    return hermesGlass(
        shape = shape,
        fillTop = glass.glassFillTop.copy(alpha = 1f),
        fillBottom = glass.glassFillBottom.copy(alpha = 1f),
        rimTop = glass.glassRimTop,
        rimBottom = glass.glassRimBottom,
        shadowColor = glass.softShadow,
        shadowRadius = shadowRadius,
        shadowOffsetY = 6.dp,
    )
}

/** A press settles the control slightly inward and springs back, on every control alike. */
@Composable
fun Modifier.hermesPressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.96f,
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow),
        label = "pressScale",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/** The two buttons of a dialog fill their half of its row. */
private fun Modifier.dialogButton(): Modifier = fillMaxWidth().heightIn(min = 50.dp)

private val DialogButtonPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)

@Composable
fun Button(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.shape,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    elevation: ButtonElevation? = null,
    border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val inDialog = LocalDialogButton.current != null
    val interaction = interactionSource ?: remember { MutableInteractionSource() }
    val glass = LocalHermesGlassTokens.current
    val base = if (enabled) colors.containerColor else colors.disabledContainerColor
    val top = if (base.alpha >= 0.99f) base.copy(alpha = 0.96f) else base
    val bottom = if (base.alpha >= 0.99f) base.copy(alpha = 0.84f) else base
    MaterialButton(
        onClick = onClick,
        modifier = (if (inDialog) modifier.dialogButton() else modifier)
            .hermesPressScale(interaction)
            .hermesGlass(
                shape = shape,
                fillTop = top,
                fillBottom = bottom,
                rimTop = glass.glassRimTop.copy(alpha = 0.45f),
                rimBottom = glass.glassRimBottom,
                shadowColor = if (enabled) glass.softShadow else Color.Transparent,
                shadowRadius = 10.dp,
            ),
        enabled = enabled,
        shape = shape,
        colors = colors.copy(containerColor = Color.Transparent, disabledContainerColor = Color.Transparent),
        elevation = elevation,
        border = border,
        contentPadding = if (inDialog) DialogButtonPadding else contentPadding,
        interactionSource = interaction,
        content = content,
    )
}

@Composable
fun OutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.outlinedShape,
    colors: ButtonColors = ButtonDefaults.outlinedButtonColors(),
    elevation: ButtonElevation? = null,
    border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val interaction = interactionSource ?: remember { MutableInteractionSource() }
    MaterialOutlinedButton(
        onClick = onClick,
        modifier = modifier
            .hermesPressScale(interaction)
            .hermesGlassSurface(shape, shadowRadius = 10.dp),
        enabled = enabled,
        shape = shape,
        colors = colors,
        elevation = elevation,
        border = border,
        contentPadding = contentPadding,
        interactionSource = interaction,
        content = content,
    )
}

/**
 * The quiet button: a wash in place of a fill. A card has one [Button], for its main action, and these for
 * the rest; [destructive] takes the error colour.
 */
@Composable
fun TonalButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    destructive: Boolean = false,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val scheme = MaterialTheme.colorScheme
    val tone = if (destructive) scheme.error else scheme.onSurface
    val wash = if (LocalHermesGlassTokens.current.lightCanvas) 0.07f else 0.12f
    MaterialTextButton(
        onClick = onClick,
        modifier = modifier.hermesPressScale(interaction),
        enabled = enabled,
        shape = ButtonDefaults.shape,
        colors = ButtonDefaults.textButtonColors(
            containerColor = tone.copy(alpha = if (destructive) 0.10f else wash),
            contentColor = tone,
            disabledContainerColor = scheme.onSurface.copy(alpha = wash / 2),
            disabledContentColor = scheme.onSurface.copy(alpha = 0.34f),
        ),
        contentPadding = contentPadding,
        interactionSource = interaction,
        content = content,
    )
}

@Composable
fun TextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.textShape,
    colors: ButtonColors = ButtonDefaults.textButtonColors(contentColor = chosenInk()),
    elevation: ButtonElevation? = null,
    border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonDefaults.TextButtonContentPadding,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) {
    when (LocalDialogButton.current) {
        DialogButton.Leave -> return TonalButton(onClick, modifier.dialogButton(), enabled, contentPadding = DialogButtonPadding, content = content)
        DialogButton.Do -> return Button(onClick, modifier, enabled, content = content)
        null -> Unit
    }
    val interaction = interactionSource ?: remember { MutableInteractionSource() }
    MaterialTextButton(
        onClick = onClick,
        modifier = modifier.hermesPressScale(interaction),
        enabled = enabled,
        shape = shape,
        colors = colors,
        elevation = elevation,
        border = border,
        contentPadding = contentPadding,
        interactionSource = interaction,
        content = content,
    )
}

@Composable
fun IconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: IconButtonColors = IconButtonDefaults.iconButtonColors(),
    interactionSource: MutableInteractionSource? = null,
    content: @Composable () -> Unit,
) {
    val interaction = interactionSource ?: remember { MutableInteractionSource() }
    MaterialIconButton(
        onClick = onClick,
        modifier = modifier.hermesPressScale(interaction, pressedScale = 0.9f),
        enabled = enabled,
        colors = colors,
        interactionSource = interaction,
        content = content,
    )
}

/**
 * The app's switch: a filled track in the accent when on, a quiet tinted track with no outline when off,
 * and the same white thumb in both states, so a row of switches reads by colour alone.
 */
@Composable
fun Switch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val glass = LocalHermesGlassTokens.current
    val offTrack = scheme.onSurface.copy(alpha = if (glass.lightCanvas) 0.12f else 0.22f)
    MaterialSwitch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        interactionSource = interactionSource,
        thumbContent = null,
        colors = SwitchDefaults.colors(
            checkedThumbColor = Color.White,
            checkedTrackColor = scheme.primary,
            checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = Color.White,
            uncheckedTrackColor = offTrack,
            uncheckedBorderColor = Color.Transparent,
            disabledCheckedTrackColor = scheme.primary.copy(alpha = 0.38f),
            disabledCheckedThumbColor = Color.White.copy(alpha = 0.9f),
            disabledCheckedBorderColor = Color.Transparent,
            disabledUncheckedTrackColor = offTrack.copy(alpha = offTrack.alpha * 0.5f),
            disabledUncheckedThumbColor = Color.White.copy(alpha = 0.9f),
            disabledUncheckedBorderColor = Color.Transparent,
        ),
    )
}
