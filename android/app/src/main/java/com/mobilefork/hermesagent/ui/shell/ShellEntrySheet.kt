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
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.ui.chat.rememberReducedMotion
import com.mobilefork.hermesagent.ui.i18n.LocalShellStrings
import com.mobilefork.hermesagent.ui.theme.FilterChip
import com.mobilefork.hermesagent.ui.theme.HermesEasing
import com.mobilefork.hermesagent.ui.theme.IconButton
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.LocalSheetClose
import com.mobilefork.hermesagent.ui.theme.ModalBottomSheet
import com.mobilefork.hermesagent.ui.theme.SheetFieldShape
import com.mobilefork.hermesagent.ui.theme.hermesFadingSides
import com.mobilefork.hermesagent.ui.theme.sheetFieldGround

/**
 * A bottom sheet laid out as a page is: the page margin, one gap between its groups, and room for the
 * keyboard and the phone's own bar. [footer] is the sheet's one action, which stays in sight under what scrolls.
 */
@Composable
internal fun ShellSheet(
    onDismiss: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
    footer: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) { ShellSheetBody(testTag, modifier, footer, content) }
}

/** What stands in a [ShellSheet], apart from it so that a page can also be drawn on its own. */
@Composable
internal fun ShellSheetBody(
    testTag: String,
    modifier: Modifier = Modifier,
    footer: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth().imePadding().navigationBarsPadding().testTag(testTag)) {
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = ShellPageMargin, end = ShellPageMargin, bottom = if (footer == null) 20.dp else 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content,
        )
        if (footer != null) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(start = ShellPageMargin, end = ShellPageMargin, top = 8.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                content = footer,
            )
        }
    }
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

/**
 * The name of a sheet, or of a page inside one, with the way back where there is one. At its end stands
 * [trailing], or the button that closes the sheet.
 */
@Composable
internal fun ShellSheetHeader(
    title: String,
    modifier: Modifier = Modifier,
    note: String = "",
    onBack: (() -> Unit)? = null,
    backTag: String = "HermesSheetBack",
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            // The arrow itself, not the room around it, stands in line with the title and the rows.
            IconButton(onClick = onBack, modifier = Modifier.offset(x = (-10).dp).size(44.dp).testTag(backTag)) {
                Icon(painterResource(R.drawable.ic_ui_back), contentDescription = LocalShellStrings.current.back, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(24.dp))
            }
        }
        if (leading != null) Box(Modifier.padding(end = 14.dp)) { leading() }
        Column(modifier = Modifier.weight(1f).padding(start = if (onBack == null && leading == null) 4.dp else 0.dp, end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                title, modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (note.isNotBlank()) Text(note, style = MaterialTheme.typography.bodyMedium, color = LocalHermesGlassTokens.current.mutedText)
        }
        if (trailing != null) trailing() else LocalSheetClose.current?.let { ShellSheetClose(it) }
    }
}

/** The small round button that closes a sheet. */
@Composable
internal fun ShellSheetClose(onClose: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onClose, modifier = modifier.offset(x = 6.dp).size(44.dp).testTag("HermesSheetClose")) {
        Box(Modifier.size(32.dp).background(sheetFieldGround(), CircleShape), contentAlignment = Alignment.Center) {
            Icon(
                painterResource(R.drawable.ic_action_close), contentDescription = LocalShellStrings.current.extra.widgetClose,
                tint = LocalHermesGlassTokens.current.mutedText, modifier = Modifier.size(17.dp),
            )
        }
    }
}

/** The sheet that adds or changes one thing: its name, what there is to fill in, and one action that stays in sight. */
@Composable
internal fun ShellEntrySheet(
    title: String,
    onDismiss: () -> Unit,
    testTag: String,
    note: String = "",
    footer: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) = ShellSheet(onDismiss, testTag, footer = footer) {
    ShellSheetHeader(title, note = note)
    content()
}

/** The soft field that what is written stands in: a name, and what there is to say about it right under it. */
@Composable
internal fun ShellEntryArea(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().background(sheetFieldGround(), SheetFieldShape).padding(vertical = 4.dp), content = content)

/** One line, or a few, of a [ShellEntryArea]; [primary] is the name of the thing. */
@Composable
internal fun ShellEntryField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    testTag: String,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    autoFocus: Boolean = false,
    minLines: Int = if (primary) 1 else 2,
    maxLines: Int = if (primary) 1 else 6,
    /** For a one-line field: what the keyboard's Done key does. */
    onDone: (() -> Unit)? = null,
) {
    val glass = LocalHermesGlassTokens.current
    val base = if (primary) MaterialTheme.typography.titleLarge.let { it.copy(fontSize = it.fontSize * 0.9f) } else MaterialTheme.typography.bodyLarge
    val style: TextStyle = base.copy(
        color = MaterialTheme.colorScheme.onSurface,
        fontWeight = if (primary) FontWeight.SemiBold else base.fontWeight,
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
        singleLine = maxLines == 1,
        minLines = minLines,
        maxLines = maxLines,
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Sentences,
            imeAction = if (onDone != null) ImeAction.Done else ImeAction.Default,
        ),
        keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }),
        decorationBox = { inner ->
            Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = if (primary) 13.dp else 11.dp)) {
                if (value.isEmpty()) {
                    Text(placeholder, style = style.copy(color = glass.mutedText.copy(alpha = 0.85f), fontWeight = if (primary) FontWeight.Medium else style.fontWeight))
                }
                inner()
            }
        },
    )
}

/** What the choices under it are about. */
@Composable
internal fun ShellFormLabel(text: String, modifier: Modifier = Modifier) = Text(
    text, modifier.padding(start = 4.dp, top = 4.dp).semantics { heading() },
    style = MaterialTheme.typography.labelLarge, color = LocalHermesGlassTokens.current.mutedText,
)

/** A few short choices in one line, which runs to the sheet's edges and scrolls when there are more. */
@Composable
internal fun ShellChipRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val scroll = rememberScrollState()
    Row(
        modifier.bleed(ShellPageMargin).hermesFadingSides(scroll).horizontalScroll(scroll).padding(horizontal = ShellPageMargin),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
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
