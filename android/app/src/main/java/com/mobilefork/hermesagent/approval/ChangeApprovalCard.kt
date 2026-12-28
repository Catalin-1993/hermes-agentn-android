package com.mobilefork.hermesagent.approval

import android.text.format.DateUtils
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.browser.AgentBrowserTools
import com.mobilefork.hermesagent.data.AppSettingsStore
import com.mobilefork.hermesagent.island.islandClock
import com.mobilefork.hermesagent.ui.chat.ChatWorkStep
import com.mobilefork.hermesagent.ui.chat.WorkStepKind
import com.mobilefork.hermesagent.ui.chat.workStepKind
import com.mobilefork.hermesagent.ui.i18n.ApprovalWords
import com.mobilefork.hermesagent.ui.i18n.LocalAgentHubStrings
import com.mobilefork.hermesagent.ui.shell.ShellRowIcon
import com.mobilefork.hermesagent.ui.theme.Button
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.TextButton
import com.mobilefork.hermesagent.ui.theme.chosenInk
import com.mobilefork.hermesagent.ui.theme.hermesFloatingSurface
import kotlinx.coroutines.delay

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

/** What is being typed into each waiting question. It outlives the card, which scrolls away and comes back. */
internal object ChangeDrafts {
    private val drafts = mutableMapOf<String, ChangeDraft>()

    fun of(change: PendingChange): ChangeDraft {
        drafts.keys.retainAll(ChangeApprovalCenter.pending.value.map { it.id }.toSet() + change.id)
        return drafts.getOrPut(change.id) { ChangeDraft(change) }
    }
}

@Composable
internal fun rememberApprovalWords(): ApprovalWords {
    val context = LocalContext.current
    val language = LocalAgentHubStrings.current
    return remember(language) { ApprovalWords(AppSettingsStore(context).load().languageTag) }
}

/** One change as a card of its own: under the agent's message in the chat, and on the agent's approvals page. */
@Composable
internal fun ChangeApprovalCard(change: PendingChange, modifier: Modifier = Modifier) {
    val words = rememberApprovalWords()
    val draft = remember(change.id) { ChangeDrafts.of(change) }
    var refused by remember(change.id) { mutableStateOf("") }
    val checkPerson = rememberPersonCheck(listOf(words.payConfirm, change.field("amount")).filter { it.isNotBlank() }.joinToString(" · ")) { check ->
        refused = if (check == PersonCheck.NoLock) words.payNoLock else ""
        if (check == PersonCheck.Passed) ChangeApprovalCenter.accept(change.id, draft.values.toMap(), checked = true)
    }
    ConfirmCard(modifier) {
        ChangeQuestion(
            change, draft, words, refused,
            onAccept = { if (change.level == ApprovalLevel.Money) checkPerson() else ChangeApprovalCenter.accept(change.id, draft.values.toMap()) },
            onReject = { ChangeApprovalCenter.reject(change.id) },
        )
    }
}

/** The one surface of a question. */
@Composable
internal fun ConfirmCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(ConfirmRadius)
    Box(modifier.fillMaxWidth().widthIn(max = 480.dp).hermesFloatingSurface(shape).clip(shape)) { content() }
}

internal fun PendingChange.field(key: String): String = fields.firstOrNull { it.first == key }?.second.orEmpty()

internal val ConfirmRadius = 28.dp

/**
 * The one place where the agent's change is read, edited and answered: what it touches, each part of it, and
 * the answer. A part the person may change turns into a field where it stands, so nothing jumps. A payment
 * shows its sum first, then who gets it and which card pays.
 */
@Composable
private fun ChangeQuestion(
    change: PendingChange,
    draft: ChangeDraft,
    words: ApprovalWords,
    refused: String,
    onAccept: () -> Unit,
    onReject: () -> Unit,
) {
    val hub = LocalAgentHubStrings.current
    val scheme = MaterialTheme.colorScheme
    val muted = LocalHermesGlassTokens.current.mutedText
    val destructive = change.kind == "delete"
    val money = change.level == ApprovalLevel.Money
    val onPage = change.tool == AgentBrowserTools.TOOL
    val shown = change.fields.filter { (key, value) -> key !in HIDDEN_FIELDS && !(money && onPage && key == "amount") && (value.isNotBlank() || key in draft.editable) }
    val action = words.service(change.title, change.target)
    ConfirmFrame(
        label = hub.approvalNeeds,
        title = words.title(change.tool, change.kind, change.title, change.target),
        destructive = destructive,
        leading = { ShellRowIcon(iconOf(change.tool)) },
        onLater = null,
        modifier = Modifier.testTag("HermesChangeApprovalCard"),
    ) {
        if (money && onPage) {
            val amount = change.field("amount")
            Text(
                amount.ifBlank { words.payUnknown },
                style = if (amount.isBlank()) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
                color = if (amount.isBlank()) scheme.error else scheme.onSurface,
                modifier = Modifier.testTag("HermesChangeApprovalAmount"),
            )
        }
        // "Send with Gmail" already says it; anything less plain is shown in the service's own words.
        if (action != null) { if (action !in PLAIN_SENDS) FactRow(words.action, action) }
        // What it is about, unless the title or one of the parts below already says it.
        else if (change.target.isNotBlank() && !onPage && shown.none { it.second == change.target } && change.tool != "desktop") {
            Text(change.target, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = scheme.onSurface, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        if (shown.isNotEmpty()) {
            if (onPage) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { shown.forEach { (key, value) -> FactRow(words.field(key), value) } }
            } else {
                ConfirmParts { shown.forEach { (key, _) -> ChangeField(key, change, draft, words) } }
            }
        }
        val note = words.note(change.note)
        if (note.isNotBlank()) Text(note, style = MaterialTheme.typography.bodySmall, color = if (destructive) scheme.error else muted)
        if (money) Text(refused.ifBlank { words.payCheck }, style = MaterialTheme.typography.bodySmall, color = if (refused.isBlank()) muted else scheme.error)
        TimeLeft(change.askedAtMs, always = money, words)
        AnimatedContent(
            targetState = draft.editing,
            transitionSpec = { fadeIn(tween(180, delayMillis = 60)) togetherWith fadeOut(tween(90)) },
            label = "confirmButtons",
        ) { editing ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (editing) {
                    ConfirmButton(hub.approvalUndoEdits, Modifier.weight(1f).testTag("HermesChangeApprovalEdit"), onClick = draft::undo)
                } else {
                    ConfirmButton(hub.approvalReject, Modifier.weight(1f).testTag("HermesChangeApprovalReject"), onClick = onReject)
                    if (draft.editable.isNotEmpty()) ConfirmButton(hub.approvalEdit, Modifier.weight(1f).testTag("HermesChangeApprovalEdit")) { draft.edit() }
                }
                ConfirmButton(
                    if (editing) hub.approvalSaveAccept else words.accept(change.tool, change.kind),
                    Modifier.weight(1.25f).testTag("HermesChangeApprovalAccept"),
                    main = true, destructive = destructive, onClick = onAccept,
                )
            }
        }
    }
}

/** One fact in one line: what it is, and at the end what it says. */
@Composable
private fun FactRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = LocalHermesGlassTokens.current.mutedText)
        Text(
            value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
    }
}

/** How long the question still waits: always said for a payment, otherwise only when little is left. */
@Composable
private fun TimeLeft(sinceMs: Long, always: Boolean, words: ApprovalWords) {
    val left by produceState(ChangeApprovalCenter.TIMEOUT_MS - (System.currentTimeMillis() - sinceMs), sinceMs) {
        while (true) {
            value = ChangeApprovalCenter.TIMEOUT_MS - (System.currentTimeMillis() - sinceMs)
            delay(1_000)
        }
    }
    if (always || left < HURRY_MS) {
        Text(
            words.cancelsIn(islandClock(left)),
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
            color = if (left < HURRY_MS) waitingTone() else LocalHermesGlassTokens.current.mutedText,
        )
    }
}

private const val HURRY_MS = 120_000L

/** What came of a question, in one quiet line without a frame: it stays in the conversation. */
@Composable
internal fun AnsweredLine(answer: AnsweredChange, modifier: Modifier = Modifier) {
    val hub = LocalAgentHubStrings.current
    val words = rememberApprovalWords()
    val muted = LocalHermesGlassTokens.current.mutedText
    val said = when {
        answer.expired -> words.expired
        answer.accepted -> hub.approvalAccepted
        else -> hub.approvalRejected
    }
    val title = words.title(answer.tool, answer.kind, answer.title, answer.target)
    val about = answer.target.takeIf { it.isNotBlank() && it !in title }
    Row(
        modifier.fillMaxWidth().padding(vertical = 4.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }.testTag("HermesApprovalAnswered"),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            painterResource(if (answer.accepted) R.drawable.ic_ui_check else R.drawable.ic_action_close), contentDescription = null,
            tint = if (answer.accepted) LocalHermesGlassTokens.current.success else muted, modifier = Modifier.padding(top = 2.dp).size(16.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(
                "$said · ${DateUtils.formatDateTime(LocalContext.current, answer.atEpochMs, DateUtils.FORMAT_SHOW_TIME)}",
                style = MaterialTheme.typography.labelMedium, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOfNotNull(title, answer.about.takeIf { it.isNotBlank() }, about).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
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
                ) { Text(rememberApprovalWords().later, maxLines = 1) }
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
private fun ChangeField(key: String, change: PendingChange, draft: ChangeDraft, approval: ApprovalWords) {
    val glass = LocalHermesGlassTokens.current
    val scheme = MaterialTheme.colorScheme
    val words = LocalAgentHubStrings.current
    val mayEdit = key in draft.editable
    val open = mayEdit && draft.editing
    val label = approval.field(key)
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
            Text(draft.values[key].orEmpty().let { if (mayEdit) it else approval.value(key, it) }.ifBlank { "–" }, style = style)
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

private val PLAIN_SENDS = setOf("send email", "send mail", "send message")

internal val HIDDEN_FIELDS = setOf("action", "id", "mode")
private val CODE_FIELDS = setOf("command", "patch", "old_string", "new_string")
private val MULTILINE_FIELDS = setOf("content", "description", "file_content", "new_string", "patch", "command", "details", "steps", "body", "message", "text")
