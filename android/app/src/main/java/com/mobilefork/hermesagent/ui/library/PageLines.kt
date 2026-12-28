package com.mobilefork.hermesagent.ui.library

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import com.example.data.model.NotionBlock
import com.example.data.model.NotionBlockType
import com.mobilefork.hermesagent.library.InlineText
import com.mobilefork.hermesagent.library.Mark
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.chosenInk

/** The colours the marks of a line are drawn in. */
internal class LineInk(val link: Color, val code: Color, val faint: Color)

@Composable
internal fun lineInk() = LineInk(link = chosenInk(), code = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), faint = LocalHermesGlassTokens.current.mutedText.copy(alpha = 0.55f))

private fun LineInk.style(mark: Mark): SpanStyle = when (mark) {
    Mark.Bold -> SpanStyle(fontWeight = FontWeight.Bold)
    Mark.Italic -> SpanStyle(fontStyle = FontStyle.Italic)
    Mark.Strike -> SpanStyle(textDecoration = TextDecoration.LineThrough)
    Mark.Code -> SpanStyle(fontFamily = FontFamily.Monospace, background = code)
    Mark.Link -> SpanStyle(color = link, textDecoration = TextDecoration.Underline)
}

/** The line as it is read: its marks drawn, their signs gone. */
internal fun InlineText.shown(ink: LineInk): AnnotatedString = buildAnnotatedString {
    append(text)
    spans.forEach { addStyle(ink.style(it.mark), it.from, it.to) }
}

/** The line as it is written: the same, with the signs still there, faint. */
private fun InlineText.typed(raw: String, ink: LineInk): AnnotatedString = buildAnnotatedString {
    append(raw)
    rawSpans.forEach { addStyle(ink.style(it.mark), it.from, it.to) }
    signs.forEach { if (it.first <= it.last) addStyle(SpanStyle(color = ink.faint), it.first, it.last + 1) }
}

/**
 * Stands before the first letter of every line, unseen. Phones do not tell of a Backspace with nothing before
 * the cursor; with this sign there is always something, and when it goes, that key was pressed. To the
 * keyboard it is the end of the line above, so a line still begins with a capital letter.
 */
private const val START = "\n"

/** Draws a line read or [writing], and knows which letter on screen is which letter of the text. */
private class LineLook(private val line: InlineText?, private val writing: Boolean, private val ink: LineInk) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val lead = if (text.text.startsWith(START)) 1 else 0
        val raw = text.text.substring(lead)
        if (line == null || writing) {
            val shown = line?.typed(raw, ink) ?: AnnotatedString(raw)
            return TransformedText(shown, object : OffsetMapping {
                override fun originalToTransformed(offset: Int) = (offset - lead).coerceIn(0, raw.length)
                override fun transformedToOriginal(offset: Int) = offset + lead
            })
        }
        return TransformedText(line.shown(ink), object : OffsetMapping {
            override fun originalToTransformed(offset: Int) = line.shownOffset((offset - lead).coerceIn(0, raw.length))
            override fun transformedToOriginal(offset: Int) = line.rawOffset(offset) + lead
        })
    }
}

/**
 * One line of the page to write in. While nobody writes in it, it is shown as it reads, and a touch on a link
 * opens the link.
 */
@Composable
internal fun PageLine(
    editor: PageEditor,
    block: NotionBlock,
    style: TextStyle,
    hint: String,
    onLink: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ink = lineInk()
    val writing = editor.writing == block.id
    val code = block.type == NotionBlockType.CODE
    val line = remember(block.content, code) { if (code) null else InlineText.read(block.content) }
    val focus = remember { FocusRequester() }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val wanted = editor.wanted
    LaunchedEffect(wanted) {
        if (wanted?.id == block.id) {
            focus.requestFocus()
            // Where the line was already written in, no change of focus tells of it.
            editor.arrived(block.id)
        }
    }
    val value = editor.valueOf(block)
    BasicTextField(
        value = TextFieldValue(START + value.text, value.selection.by(1), value.composition?.by(1)),
        onValueChange = { next ->
            when {
                next.text.startsWith(START) -> editor.type(block.id, TextFieldValue(next.text.drop(1), next.selection.by(-1), next.composition?.by(-1)))
                next.text == editor.block(block.id)?.content -> editor.backspace(block.id)
                // Everything was chosen and written over.
                else -> editor.type(block.id, next)
            }
        },
        modifier = modifier
            .focusRequester(focus)
            .onFocusChanged { if (it.isFocused) editor.arrived(block.id) else editor.left(block.id) }
            .pointerInput(line, writing) {
                if (writing || line == null || line.spans.none { it.mark == Mark.Link }) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val link = layout?.linkAt(line, down.position) ?: return@awaitEachGesture
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                        // A finger that moves scrolls, and one that rests chooses words.
                        if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop || change.uptimeMillis - down.uptimeMillis > viewConfiguration.longPressTimeoutMillis) break
                        if (!change.pressed) {
                            change.consume()
                            onLink(link)
                            break
                        }
                    }
                }
            }
            .testTag("HermesPageLine"),
        textStyle = style,
        cursorBrush = SolidColor(chosenInk()),
        keyboardOptions = KeyboardOptions(capitalization = if (code) KeyboardCapitalization.None else KeyboardCapitalization.Sentences, autoCorrectEnabled = !code),
        visualTransformation = LineLook(line, writing, ink),
        onTextLayout = { layout = it },
        decorationBox = { inner ->
            if (block.content.isEmpty() && hint.isNotEmpty()) Text(hint, style = style.copy(color = LocalHermesGlassTokens.current.mutedText.copy(alpha = 0.7f)), maxLines = 1)
            inner()
        },
    )
}

private fun TextRange.by(steps: Int) = TextRange((start + steps).coerceAtLeast(0), (end + steps).coerceAtLeast(0))

internal fun TextLayoutResult.linkAt(line: InlineText, position: androidx.compose.ui.geometry.Offset): String? {
    val row = getLineForVerticalPosition(position.y)
    if (position.x > getLineRight(row) || position.x < getLineLeft(row) || position.y > getLineBottom(row)) return null
    val at = getOffsetForPosition(position)
    return line.spans.firstOrNull { it.mark == Mark.Link && at >= it.from && at <= it.to }?.address
}
