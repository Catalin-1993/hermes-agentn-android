package com.mobilefork.hermesagent.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

/** How far a field's words, and the line under them, stand in from its edges: in line with the titles of a page. */
private val FieldInset = 4.dp

/**
 * The app's text field: its name and its words. On a page it stands on one thin line, which takes the accent
 * while it is written in and the error colour when something is wrong, since the card around it is a box
 * already. On a sheet or in a dialog it is a soft field instead, so where to write is plain at a glance.
 */
@Composable
fun OutlinedTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = LocalTextStyle.current,
    label: @Composable (() -> Unit)? = null,
    placeholder: @Composable (() -> Unit)? = null,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    prefix: @Composable (() -> Unit)? = null,
    suffix: @Composable (() -> Unit)? = null,
    supportingText: @Composable (() -> Unit)? = null,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    interactionSource: MutableInteractionSource? = null,
) {
    val interaction = interactionSource ?: remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val scheme = MaterialTheme.colorScheme
    val glass = LocalHermesGlassTokens.current
    val soft = LocalOnSheet.current
    val inset = if (soft) 16.dp else FieldInset
    val ground by animateColorAsState(
        targetValue = when {
            isError -> scheme.error.copy(alpha = 0.08f)
            focused -> scheme.primary.copy(alpha = if (glass.lightCanvas) 0.07f else 0.16f)
            else -> sheetFieldGround()
        },
        animationSpec = tween(160),
        label = "fieldGround",
    )
    val line by animateColorAsState(
        targetValue = when {
            isError -> scheme.error
            focused -> scheme.primary
            else -> scheme.onSurface.copy(alpha = if (glass.lightCanvas) 0.16f else 0.24f)
        },
        animationSpec = tween(160),
        label = "fieldLine",
    )
    val weight by animateDpAsState(if (focused || isError) 2.dp else 1.dp, tween(160), label = "fieldLineWeight")
    // The stock field sets this line further in than its own words.
    val under: @Composable (() -> Unit)? = supportingText?.let { { Box(Modifier.offset(x = inset - 16.dp)) { it() } } }
    val colors = TextFieldDefaults.colors(
        focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
        disabledContainerColor = Color.Transparent, errorContainerColor = Color.Transparent,
        focusedLabelColor = scheme.primary, unfocusedLabelColor = glass.mutedText,
        focusedPlaceholderColor = glass.mutedText.copy(alpha = 0.8f), unfocusedPlaceholderColor = glass.mutedText.copy(alpha = 0.8f),
        focusedSupportingTextColor = glass.mutedText, unfocusedSupportingTextColor = glass.mutedText,
        focusedLeadingIconColor = glass.mutedText, unfocusedLeadingIconColor = glass.mutedText,
        focusedTrailingIconColor = glass.mutedText, unfocusedTrailingIconColor = glass.mutedText,
    )
    val ink = textStyle.color.takeIf { it != Color.Unspecified } ?: scheme.onSurface
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier
            .then(if (label != null) Modifier.semantics(mergeDescendants = true) {} else Modifier)
            .defaultMinSize(minWidth = TextFieldDefaults.MinWidth, minHeight = TextFieldDefaults.MinHeight),
        enabled = enabled,
        readOnly = readOnly,
        textStyle = textStyle.merge(TextStyle(color = if (enabled) ink else ink.copy(alpha = 0.45f))),
        cursorBrush = SolidColor(if (isError) scheme.error else scheme.primary),
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        interactionSource = interaction,
        singleLine = singleLine,
        maxLines = maxLines,
        minLines = minLines,
        decorationBox = { inner ->
            TextFieldDefaults.DecorationBox(
                value = value,
                innerTextField = inner,
                enabled = enabled,
                singleLine = singleLine,
                visualTransformation = visualTransformation,
                interactionSource = interaction,
                isError = isError,
                label = label,
                placeholder = placeholder,
                leadingIcon = leadingIcon,
                trailingIcon = trailingIcon,
                prefix = prefix,
                suffix = suffix,
                supportingText = under,
                colors = colors,
                contentPadding = if (label != null) {
                    TextFieldDefaults.contentPaddingWithLabel(start = inset, end = inset)
                } else {
                    TextFieldDefaults.contentPaddingWithoutLabel(start = inset, end = inset)
                },
                container = {
                    if (soft) Box(Modifier.background(ground, SheetFieldShape))
                    else Box(
                        Modifier.drawBehind {
                            val stroke = weight.toPx()
                            val y = size.height - stroke / 2
                            drawLine(line, Offset(FieldInset.toPx(), y), Offset(size.width - FieldInset.toPx(), y), stroke, StrokeCap.Round)
                        },
                    )
                },
            )
        },
    )
}
