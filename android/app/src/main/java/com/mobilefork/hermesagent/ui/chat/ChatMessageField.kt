package com.mobilefork.hermesagent.ui.chat

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens

/**
 * The text of the message box. It can be written by the person and by dictation at once: the cursor stays
 * at its word while other words change, and at the end while words are added there.
 */
@Composable
internal fun ChatMessageField(
    text: String,
    onTextChange: (String) -> Unit,
    onSend: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    maxLines: Int = 4,
    /** Words just heard that may still be read differently: quieter, in italics, until they are certain. */
    provisional: List<TextRange> = emptyList(),
    placeholder: @Composable () -> Unit,
) {
    var field by remember { mutableStateOf(TextFieldValue(text, TextRange(text.length))) }
    var typed by remember { mutableStateOf(field) }
    val value = when (text) {
        field.text -> field
        typed.text -> typed
        else -> {
            val change = TextChange.between(field.text, text)
            val length = field.text.length
            TextFieldValue(text, TextRange(change.moved(field.selection.start, length), change.moved(field.selection.end, length)))
        }
    }
    SideEffect { if (field != value) field = value }
    val quiet = LocalHermesGlassTokens.current.mutedText
    val look = remember(provisional, quiet) { if (provisional.isEmpty()) VisualTransformation.None else ProvisionalWords(provisional, quiet) }
    BasicTextField(
        value = value,
        onValueChange = { new ->
            val before = value.text
            field = new
            typed = new
            if (new.text != before) onTextChange(new.text)
        },
        enabled = enabled,
        modifier = modifier,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        maxLines = maxLines,
        visualTransformation = look,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
        keyboardActions = KeyboardActions(onSend = { onSend() }),
        decorationBox = { innerTextField ->
            Box(contentAlignment = Alignment.CenterStart) {
                if (text.isEmpty()) placeholder()
                innerTextField()
            }
        },
    )
}

private data class ProvisionalWords(val ranges: List<TextRange>, val color: Color) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val styled = AnnotatedString.Builder(text)
        for (range in ranges) {
            val end = range.end.coerceAtMost(text.length)
            if (range.start < end) styled.addStyle(SpanStyle(color = color, fontStyle = FontStyle.Italic), range.start, end)
        }
        return TransformedText(styled.toAnnotatedString(), OffsetMapping.Identity)
    }
}

/**
 * The parts of the message box. Its buttons are always along the bottom, in the same places. The words
 * stand between them, or with [wordsAbove] over them across the whole box, and then [between] is what the
 * buttons have between them. The field is one and the same either way, so it keeps its cursor and keyboard.
 */
@Composable
internal fun ComposerLayout(
    wordsAbove: Boolean,
    start: @Composable () -> Unit,
    words: @Composable () -> Unit,
    between: @Composable () -> Unit,
    end: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Layout(
        content = {
            Box { start() }
            Box { words() }
            Box { between() }
            Row(verticalAlignment = Alignment.CenterVertically) { end() }
        },
        modifier = modifier,
    ) { parts, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val width = constraints.maxWidth
        val first = parts[0].measure(loose)
        val last = parts[3].measure(loose)
        val left = (width - first.width - last.width).coerceAtLeast(0)
        val middle = loose.copy(minWidth = left, maxWidth = left)
        val field = parts[1].measure(if (wordsAbove) loose.copy(minWidth = width) else middle)
        val inside = parts[2].measure(middle)
        val row = maxOf(first.height, last.height, if (wordsAbove) inside.height else field.height)
        val above = if (wordsAbove) field.height else 0
        val height = (above + row).coerceIn(constraints.minHeight, constraints.maxHeight)
        layout(width, height) {
            val rowTop = height - row
            fun centred(part: Int) = rowTop + (row - part) / 2
            first.placeRelative(0, centred(first.height))
            last.placeRelative(width - last.width, centred(last.height))
            field.placeRelative(if (wordsAbove) 0 else first.width, if (wordsAbove) rowTop - field.height else centred(field.height))
            inside.placeRelative(first.width, centred(inside.height))
        }
    }
}
