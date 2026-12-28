package com.mobilefork.hermesagent.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet as MaterialModalBottomSheet
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch

/** The ground of a sheet and of the side menu. They are the frame: what they hold stands on it with none of its own. */
@Composable
internal fun sheetCanvas(): Color =
    if (LocalHermesGlassTokens.current.lightCanvas) MaterialTheme.colorScheme.surfaceContainerLowest else MaterialTheme.colorScheme.surfaceContainerLow

/** True in a sheet and in a dialog, where what can be written in is a soft field instead of a line. */
internal val LocalOnSheet = staticCompositionLocalOf { false }

/** Slides the sheet around it away, as a pull on its handle does. */
internal val LocalSheetClose = staticCompositionLocalOf<(() -> Unit)?> { null }

/** The ground of what is written in on a sheet: a touch darker than the sheet, with no line around it. */
@Composable
internal fun sheetFieldGround(): Color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (LocalHermesGlassTokens.current.lightCanvas) 0.045f else 0.075f)

/** The corners of what is written in on a sheet. */
internal val SheetFieldShape = RoundedCornerShape(18.dp)

/**
 * The app's bottom sheet: one ground, one corner and one small handle, whatever it holds. [partly] lets a
 * long one open at half the height first.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ModalBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    partly: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = !partly)
    val scope = rememberCoroutineScope()
    MaterialModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = state,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
        containerColor = sheetCanvas(),
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 0.dp,
        dragHandle = {
            Box(
                Modifier
                    .padding(top = 10.dp, bottom = 10.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f), CircleShape),
            )
        },
    ) {
        CompositionLocalProvider(
            LocalOnSheet provides true,
            LocalSheetClose provides { scope.launch { state.hide() }.invokeOnCompletion { onDismissRequest() } },
        ) { content() }
    }
}

/** What a button does in the row at the end of a dialog, which gives both the same size. */
internal enum class DialogButton { Leave, Do }

/** Set around the two buttons of a dialog, so that the plain ones called there take their place in its row. */
internal val LocalDialogButton = compositionLocalOf<DialogButton?> { null }

/**
 * The app's dialog, for one short question: what it is about, a line or two, and two buttons of one size, the
 * one that does it at the end. With large text, or long words on them, the buttons stand under each other.
 */
@Composable
internal fun AlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    /** Two long answers, one under the other. */
    stacked: Boolean = false,
    properties: DialogProperties = DialogProperties(),
) {
    val scheme = MaterialTheme.colorScheme
    val under = stacked || LocalConfiguration.current.fontScale > 1.25f
    Dialog(onDismissRequest = onDismissRequest, properties = properties) {
        Surface(
            modifier = modifier.widthIn(max = 380.dp).fillMaxWidth(),
            shape = RoundedCornerShape(30.dp),
            color = sheetCanvas(),
            contentColor = scheme.onSurface,
            shadowElevation = 0.dp,
        ) {
            CompositionLocalProvider(LocalOnSheet provides true, LocalSheetClose provides null) {
                Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 26.dp, bottom = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (icon != null) Box(Modifier.padding(bottom = 14.dp)) { icon() }
                    if (title != null) {
                        Box(Modifier.padding(horizontal = 8.dp).semantics { heading() }) {
                            ProvideTextStyle(MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center), title)
                        }
                    }
                    if (text != null) {
                        Box(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(start = 8.dp, end = 8.dp, top = 10.dp)) {
                            CompositionLocalProvider(LocalContentColor provides LocalHermesGlassTokens.current.mutedText) {
                                ProvideTextStyle(MaterialTheme.typography.bodyLarge.copy(textAlign = TextAlign.Center), text)
                            }
                        }
                    }
                    val leave: (@Composable () -> Unit)? = dismissButton?.let { { CompositionLocalProvider(LocalDialogButton provides DialogButton.Leave, content = it) } }
                    val act: @Composable () -> Unit = { CompositionLocalProvider(LocalDialogButton provides DialogButton.Do, content = confirmButton) }
                    if (under) {
                        Column(Modifier.fillMaxWidth().padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            act()
                            leave?.invoke()
                        }
                    } else {
                        Row(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (leave != null) Box(Modifier.weight(1f)) { leave() }
                            Box(Modifier.weight(1f)) { act() }
                        }
                    }
                }
            }
        }
    }
}
