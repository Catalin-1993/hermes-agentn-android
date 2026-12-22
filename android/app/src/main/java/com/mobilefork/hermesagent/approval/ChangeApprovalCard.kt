package com.mobilefork.hermesagent.approval

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.ui.chat.ChatWorkStep
import com.mobilefork.hermesagent.ui.chat.WorkStepKind
import com.mobilefork.hermesagent.ui.chat.workStepKind
import com.mobilefork.hermesagent.ui.i18n.LocalAgentHubStrings
import com.mobilefork.hermesagent.ui.shell.ShellRowIcon
import com.mobilefork.hermesagent.ui.theme.Button
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.TextButton
import com.mobilefork.hermesagent.ui.theme.chosenInk
import com.mobilefork.hermesagent.ui.theme.hermesFloatingSurface

/** What the person has typed into a change before accepting it. It outlives the card, which can be folded away. */
@Stable
internal class ChangeDraft(private val change: PendingChange) {
    val values = mutableStateMapOf<String, String>().apply { putAll(change.fields) }
    var editing by mutableStateOf(false)
        private set

    /** The field whose text was tapped, to put the cursor there. */
    var tapped by mutableStateOf("")

    val editable: Set<String> = change.editable.filter { key -> key !in change.truncated && change.fields.any { it.first == key } }.toSet()

    fun edit(field: String = editable.firstOrNull().orEmpty()) {
        tapped = field
        editing = true
    }

    fun undo() {
        values.putAll(change.fields)
        tapped = ""
        editing = false
    }
}

/**
 * The question over a sheet or a dialog, which would cover the one above the tab bar: the same card, at the
 * same place. It waits for an explicit Accept, Reject or Later.
 */
@Composable
internal fun ChangeApprovalHost(change: PendingChange?, draft: (PendingChange) -> ChangeDraft, waitingAfter: Int = 0) {
    if (change == null) return
    key(change.id) {
        Dialog(
            onDismissRequest = {},
            properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        ) {
            Box(
                modifier = Modifier.fillMaxSize().imePadding().statusBarsPadding().navigationBarsPadding().padding(16.dp),
                contentAlignment = Alignment.BottomCenter,
            ) {
                ChangeApprovalCard(
                    change = change,
                    draft = draft(change),
                    waitingAfter = waitingAfter,
                    onAccept = { edits -> ChangeApprovalCenter.accept(change.id, edits) },
                    onReject = { ChangeApprovalCenter.reject(change.id) },
                    onLater = { ChangeApprovalCenter.postpone(change.id) },
                    modifier = Modifier.widthIn(max = 480.dp),
                )
            }
        }
    }
}

/** One change as a card of its own: over a sheet, and on the agent's approvals page. */
@Composable
internal fun ChangeApprovalCard(
    change: PendingChange,
    waitingAfter: Int,
    onAccept: (Map<String, String>) -> Unit,
    onReject: () -> Unit,
    modifier: Modifier = Modifier,
    draft: ChangeDraft = remember(change.id) { ChangeDraft(change) },
    /** Null where the change is already on the page it would be put off to. */
    onLater: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(ConfirmRadius)
    ChangeQuestion(
        change, draft, waitingAfter, onAccept, onReject, onLater,
        modifier.fillMaxWidth().hermesFloatingSurface(shape).clip(shape),
    )
}

internal val ConfirmRadius = 28.dp

/**
 * The one place where the agent's change is read, edited and answered: what it touches, each part of it, and
 * the answer. A part the person may change turns into a field where it stands, so nothing jumps.
 */
@Composable
internal fun ChangeQuestion(
    change: PendingChange,
    draft: ChangeDraft,
    waitingAfter: Int,
    onAccept: (Map<String, String>) -> Unit,
    onReject: () -> Unit,
    onLater: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val words = LocalAgentHubStrings.current
    val scheme = MaterialTheme.colorScheme
    val destructive = change.kind == "delete"
    val shown = change.fields.filter { (key, value) -> key !in HIDDEN_FIELDS && (value.isNotBlank() || key in draft.editable) }
    ConfirmFrame(
        label = if (waitingAfter > 0) "${words.approvalNeeds} · ${words.approvalMoreWaiting(waitingAfter)}" else words.approvalNeeds,
        title = change.title,
        destructive = destructive,
        leading = { ShellRowIcon(iconOf(change.tool)) },
        onLater = onLater,
        modifier = modifier.testTag("HermesChangeApprovalCard"),
    ) {
        // What it is about, unless one of the parts below already says it.
        if (change.target.isNotBlank() && shown.none { it.second == change.target }) {
            Text(change.target, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = scheme.onSurface, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        if (shown.isNotEmpty()) {
            ConfirmParts(Modifier.weight(1f, fill = false)) { shown.forEach { (key, _) -> ChangeField(key, change, draft) } }
        }
        if (change.note.isNotBlank()) Text(change.note, style = MaterialTheme.typography.bodySmall, color = if (destructive) scheme.error else LocalHermesGlassTokens.current.mutedText)
        AnimatedContent(
            targetState = draft.editing,
            transitionSpec = { fadeIn(tween(180, delayMillis = 60)) togetherWith fadeOut(tween(90)) },
            label = "confirmButtons",
        ) { editing ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (editing) {
                    ConfirmButton(words.approvalUndoEdits, Modifier.weight(1f).testTag("HermesChangeApprovalEdit"), onClick = draft::undo)
                } else {
                    ConfirmButton(words.approvalReject, Modifier.weight(1f).testTag("HermesChangeApprovalReject"), onClick = onReject)
                    if (draft.editable.isNotEmpty()) ConfirmButton(words.approvalEdit, Modifier.weight(1f).testTag("HermesChangeApprovalEdit")) { draft.edit() }
                }
                ConfirmButton(
                    if (editing) words.approvalSaveAccept else words.approvalAccept,
                    Modifier.weight(1.25f).testTag("HermesChangeApprovalAccept"),
                    main = true, destructive = destructive,
                ) { onAccept(draft.values.toMap()) }
            }
        }
    }
}

/** The frame every question shares: who or what it is about, the question, and Later at its end. */
@Composable
internal fun ConfirmFrame(
    label: String,
    title: String,
    destructive: Boolean,
    leading: @Composable () -> Unit,
    onLater: (() -> Unit)?,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val words = LocalAgentHubStrings.current
    Column(modifier = modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            leading()
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite; heading() }, verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = if (destructive) scheme.error else waitingTone(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = scheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (onLater != null) {
                TextButton(
                    onClick = onLater,
                    colors = ButtonDefaults.textButtonColors(contentColor = LocalHermesGlassTokens.current.mutedText),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier.offset(x = 12.dp).testTag("HermesChangeApprovalLater"),
                ) { Text(words.approvalLater, maxLines = 1) }
            }
        }
        content()
    }
}

/** The colour of something that waits for the person, readable on either canvas. */
@Composable
internal fun waitingTone(): Color = if (LocalHermesGlassTokens.current.lightCanvas) Color(0xFF9A6200) else Color(0xFFFFB648)

/** The parts of a question, one under the other, straight on the card; they scroll when they are long. */
@Composable
internal fun ConfirmParts(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Column(
    modifier = modifier.fillMaxWidth().heightIn(max = 330.dp).verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(14.dp),
    content = content,
)

/** An answer: the [main] one is a button, the others are their words alone. */
@Composable
internal fun ConfirmButton(label: String, modifier: Modifier = Modifier, main: Boolean = false, destructive: Boolean = false, onClick: () -> Unit) {
    val padding = PaddingValues(horizontal = 10.dp)
    val text: @Composable () -> Unit = { Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    if (main) {
        val scheme = MaterialTheme.colorScheme
        Button(
            onClick = onClick,
            modifier = modifier.height(48.dp),
            colors = if (destructive) ButtonDefaults.buttonColors(containerColor = scheme.error, contentColor = Color.White) else ButtonDefaults.buttonColors(),
            contentPadding = padding,
        ) { text() }
    } else {
        TextButton(onClick = onClick, modifier = modifier.height(48.dp), contentPadding = padding, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)) { text() }
    }
}

@Composable
private fun ChangeField(key: String, change: PendingChange, draft: ChangeDraft) {
    val glass = LocalHermesGlassTokens.current
    val scheme = MaterialTheme.colorScheme
    val words = LocalAgentHubStrings.current
    val mayEdit = key in draft.editable
    val open = mayEdit && draft.editing
    val label = fieldLabel(key)
    val style = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface, fontFamily = if (key in CODE_FIELDS) FontFamily.Monospace else null)
    // While it is edited, a line stands under the text, as under every field of the app.
    val line by animateColorAsState(if (open) scheme.primary else scheme.primary.copy(alpha = 0f), tween(180), label = "fieldLine")
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (mayEdit && !open) Modifier.clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = words.approvalEdit) { draft.edit(key) } else Modifier)
            .drawBehind { drawRect(line, Offset(0f, size.height - 1.5.dp.toPx()), Size(size.width, 1.5.dp.toPx())) }
            .padding(bottom = 6.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            text = label + if (key in change.truncated) words.approvalShortened else "",
            style = MaterialTheme.typography.labelMedium,
            color = if (open) chosenInk() else glass.mutedText,
        )
        if (open) {
            val focus = remember { FocusRequester() }
            BasicTextField(
                value = draft.values[key].orEmpty(),
                onValueChange = { draft.values[key] = it },
                singleLine = key !in MULTILINE_FIELDS,
                textStyle = style,
                cursorBrush = SolidColor(scheme.primary),
                modifier = Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = label }.testTag("HermesChangeApprovalField_$key"),
            )
            LaunchedEffect(draft.tapped) { if (draft.tapped == key) runCatching { focus.requestFocus() } }
        } else {
            Text(draft.values[key].orEmpty().ifBlank { "–" }, style = style)
        }
    }
}

/** The sign of what a change touches: the one its page has everywhere in the app. */
private fun iconOf(tool: String): Int = when {
    tool == "brain_goals" -> R.drawable.ic_tab_goals
    tool == "browser" || tool.startsWith("brain_browser") -> R.drawable.ic_set_globe
    else -> when (workStepKind(ChatWorkStep(id = "", tool = tool, detail = "", running = false))) {
        WorkStepKind.Library -> R.drawable.ic_tab_library
        WorkStepKind.Calendar -> R.drawable.ic_tab_calendar
        WorkStepKind.Memory -> R.drawable.ic_set_memory
        WorkStepKind.Terminal -> R.drawable.ic_app_terminal
        WorkStepKind.WriteFile, WorkStepKind.ReadFile -> R.drawable.ic_action_file
        WorkStepKind.Phone -> R.drawable.ic_app_phone
        WorkStepKind.Skill -> R.drawable.ic_set_bolt
        WorkStepKind.Browse, WorkStepKind.WebSearch -> R.drawable.ic_set_globe
        else -> R.drawable.ic_set_plug
    }
}

private val HIDDEN_FIELDS = setOf("action", "id", "mode")
private val CODE_FIELDS = setOf("command", "patch", "old_string", "new_string")
private val MULTILINE_FIELDS = setOf("content", "description", "file_content", "new_string", "patch", "command", "details", "steps")

private fun fieldLabel(key: String): String = when (key) {
    "title" -> "Title"
    "content", "file_content" -> "Content"
    "date" -> "Date"
    "start_time" -> "Starts"
    "end_time" -> "Ends"
    "location" -> "Location"
    "description" -> "Description"
    "tags" -> "Tags"
    "path", "relative_path" -> "File"
    "command" -> "Command"
    "old_string", "old_text" -> "Replaces"
    "new_string", "new_text" -> "With"
    "target" -> "Where"
    else -> key.replace('_', ' ').replaceFirstChar { it.uppercase() }
}
