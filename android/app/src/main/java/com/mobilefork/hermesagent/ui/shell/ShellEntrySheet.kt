package com.mobilefork.hermesagent.ui.shell

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.ui.chat.rememberReducedMotion
import com.mobilefork.hermesagent.ui.i18n.LocalShellStrings
import com.mobilefork.hermesagent.ui.theme.FilterChip
import com.mobilefork.hermesagent.ui.theme.HermesEasing
import com.mobilefork.hermesagent.ui.theme.IconButton
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.ModalBottomSheet

/**
 * A bottom sheet laid out as a page is: the page margin, one gap between its groups, and room for the
 * keyboard and the phone's own bar.
 */
@Composable
internal fun ShellSheet(onDismiss: () -> Unit, testTag: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) { ShellSheetBody(testTag, modifier, content) }
}

/** What stands in a [ShellSheet], apart from it so that a page can also be drawn on its own. */
@Composable
internal fun ShellSheetBody(testTag: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .imePadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(start = ShellPageMargin, end = ShellPageMargin, top = 2.dp, bottom = 20.dp)
            .testTag(testTag),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        content = content,
    )
}

/**
 * The pages inside one sheet. A deeper page comes in from the end and the one before it from the start, and
 * the sheet grows or shrinks to it on the way. [depth] says how deep a page lies, [key] when it is another one.
 */
@Composable
internal fun <T> ShellSheetPages(page: T, depth: (T) -> Int, modifier: Modifier = Modifier, key: (T) -> Any? = { it }, content: @Composable (T) -> Unit) {
    val still = rememberReducedMotion()
    AnimatedContent(
        targetState = page,
        modifier = modifier,
        transitionSpec = {
            if (still) {
                EnterTransition.None togetherWith ExitTransition.None
            } else {
                val towards = if (depth(targetState) < depth(initialState)) -1 else 1
                (slideInHorizontally(tween(320, easing = HermesEasing)) { towards * it / 5 } + fadeIn(tween(220, delayMillis = 60))) togetherWith
                    (slideOutHorizontally(tween(240, easing = HermesEasing)) { -towards * it / 8 } + fadeOut(tween(110))) using
                    SizeTransform(clip = false) { _, _ -> tween(320, easing = HermesEasing) }
            }
        },
        contentKey = key,
        label = "sheetPage",
    ) { content(it) }
}

/** The name of a sheet, or of a page inside one, with the way back where there is one and at most one action. */
@Composable
internal fun ShellSheetHeader(
    title: String,
    modifier: Modifier = Modifier,
    note: String = "",
    onBack: (() -> Unit)? = null,
    backTag: String = "HermesSheetBack",
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            // The arrow itself, not the room around it, stands in line with the title and the rows.
            IconButton(onClick = onBack, modifier = Modifier.offset(x = (-10).dp).size(44.dp).testTag(backTag)) {
                Icon(painterResource(R.drawable.ic_ui_back), contentDescription = LocalShellStrings.current.back, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(24.dp))
            }
        }
        Column(modifier = Modifier.weight(1f).padding(start = if (onBack == null) 4.dp else 0.dp, end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, modifier = Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
            if (note.isNotBlank()) Text(note, style = MaterialTheme.typography.bodySmall, color = LocalHermesGlassTokens.current.mutedText)
        }
        trailing?.invoke()
    }
}

/** The quiet sheet that adds one thing: a title, its fields, and one action. */
@Composable
internal fun ShellEntrySheet(
    title: String,
    onDismiss: () -> Unit,
    testTag: String,
    note: String = "",
    content: @Composable ColumnScope.() -> Unit,
) = ShellSheet(onDismiss, testTag) {
    ShellSheetHeader(title, note = note)
    content()
}

/** A field with no box of its own, for a sheet that adds one thing. */
@Composable
internal fun ShellEntryField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    testTag: String,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    autoFocus: Boolean = false,
    /** For a one-line field: what the keyboard's Done key does. */
    onDone: (() -> Unit)? = null,
) {
    val glass = LocalHermesGlassTokens.current
    val base = if (primary) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium
    val style: TextStyle = base.copy(
        color = MaterialTheme.colorScheme.onSurface,
        fontWeight = if (primary) FontWeight.Medium else base.fontWeight,
    )
    val focus = remember { FocusRequester() }
    if (autoFocus) {
        LaunchedEffect(Unit) { focus.requestFocus() }
    }
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier
            .fillMaxWidth()
            .focusRequester(focus)
            .testTag(testTag),
        textStyle = style,
        singleLine = primary,
        minLines = if (primary) 1 else 2,
        maxLines = if (primary) 1 else 5,
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Sentences,
            imeAction = if (onDone != null) ImeAction.Done else ImeAction.Default,
        ),
        keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }),
        decorationBox = { inner ->
            Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = if (primary) 16.dp else 14.dp)) {
                if (value.isEmpty()) {
                    Text(placeholder, style = style.copy(color = glass.mutedText))
                }
                inner()
            }
        },
    )
}

/** One choice among a few short ones. */
@Composable
internal fun ShellChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
) = FilterChip(selected = selected, onClick = onClick, label = { Text(label, maxLines = 1) }, modifier = Modifier.testTag(testTag))
