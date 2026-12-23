package com.mobilefork.hermesagent.ui.automations

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.mobilefork.hermesagent.automations.Automations
import com.mobilefork.hermesagent.automations.FlowNode
import com.mobilefork.hermesagent.automations.FlowPlan
import com.mobilefork.hermesagent.automations.NodeKind
import com.mobilefork.hermesagent.automations.RunRecord
import com.mobilefork.hermesagent.automations.RunStatus
import com.mobilefork.hermesagent.automations.StepState
import com.mobilefork.hermesagent.automations.StepStatus
import com.mobilefork.hermesagent.automations.plainJson
import com.mobilefork.hermesagent.ui.i18n.LocalAutomationWords
import com.mobilefork.hermesagent.ui.shell.ShellGroupCard
import com.mobilefork.hermesagent.ui.shell.ShellRowDivider
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import org.json.JSONObject

/**
 * Every run, newest first, and one of them opened: each step's status, output and error in the order the run
 * reached them. A run that waits for the person shows its question here.
 */
@Composable
internal fun RunsPanel(ownerId: String, routine: Boolean, onOpenRun: (String?) -> Unit, openRun: String?, onRun: () -> Unit) {
    val words = LocalAutomationWords.current
    val context = LocalContext.current
    val store = remember { Automations.store(context) }
    val revision by store.revision.collectAsState()
    val runs = remember(revision, ownerId) { store.runs(ownerId) }
    var opened by rememberSaveable(ownerId) { mutableStateOf(openRun) }
    val run = opened?.let { id -> runs.firstOrNull { it.id == id } ?: remember(revision, id) { store.run(id) } }
    if (run != null) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                "‹ " + words.allRuns, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clip(RoundedCornerShape(50)).clickable { opened = null; onOpenRun(null) }.padding(vertical = 6.dp, horizontal = 4.dp).testTag("HermesRunsBack"),
            )
            RunView(run, routine)
        }
        return
    }
    if (runs.isEmpty()) {
        Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(words.runsEmpty, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
            Text(words.runsEmptyHint, style = MaterialTheme.typography.bodyMedium, color = LocalHermesGlassTokens.current.mutedText, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            if (!routine) PillButton(words.run, onRun, "HermesRunsEmptyRun", Icons.Outlined.PlayArrow, tone = MaterialTheme.colorScheme.primary, filled = true)
        }
        return
    }
    ShellGroupCard(Modifier.testTag("HermesRunsList")) {
        runs.forEachIndexed { index, item ->
            if (index > 0) ShellRowDivider(startInset = 48.dp)
            Row(
                modifier = Modifier.fillMaxWidth().clickable { opened = item.id; onOpenRun(item.id) }.padding(horizontal = 14.dp, vertical = 11.dp).testTag("HermesRunRow$index"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                StatusMark(item.status.name)
                Column(Modifier.weight(1f)) {
                    Text(words.runStatus(item.status.name) + if (routine) "" else " · " + words.runMode(item.mode), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = MaterialTheme.colorScheme.onSurface)
                    val length = if (item.finishedAt > 0 && item.startedAt > 0) " · " + words.durationText((item.finishedAt - item.startedAt) / 1000) else ""
                    Text(ago(item.createdAt, words) + length + if (routine) "" else " · ${words.trigger(item.trigger["type"] as? String ?: "manual").lowercase()} · v${item.version}", style = MaterialTheme.typography.bodySmall, color = LocalHermesGlassTokens.current.mutedText)
                }
            }
        }
    }
}

@Composable
private fun RunView(run: RunRecord, routine: Boolean) {
    val words = LocalAutomationWords.current
    val context = LocalContext.current
    val order = remember(run.id) { FlowPlan(run.doc, run.mode, run.startNode).order }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            StatusPill(words.runStatus(run.status.name), run.status.name)
            val length = if (run.finishedAt > 0 && run.startedAt > 0) " · " + words.durationText((run.finishedAt - run.startedAt) / 1000) else ""
            Text(ago(run.createdAt, words) + length, style = MaterialTheme.typography.bodySmall, color = LocalHermesGlassTokens.current.mutedText)
        }
        if (run.status.active) PillButton(words.stop, { Automations.cancel(context, run.id) }, "HermesRunStop", Icons.Outlined.Stop, tone = MaterialTheme.colorScheme.error)
    }
    if (run.error.isNotBlank() && run.status != RunStatus.cancelled) {
        Text(run.error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
    run.steps.sortedBy { order.indexOf(it.nodeId).let { i -> if (i < 0) Int.MAX_VALUE else i } }.forEach { step ->
        val node = run.doc.node(step.nodeId) ?: return@forEach
        if (routine && node.kind == NodeKind.Trigger) return@forEach
        StepBlock(run, node, step)
    }
}

@Composable
private fun StepBlock(run: RunRecord, node: FlowNode, step: StepState) {
    val words = LocalAutomationWords.current
    val waiting = run.status == RunStatus.waiting && run.waitingNode == node.id
    var open by rememberSaveable(run.id, node.id) { mutableStateOf(step.status != StepStatus.skipped && step.status != StepStatus.pending) }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
        border = BorderStroke(1.dp, if (waiting) statusTone("waiting") else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
        modifier = Modifier.fillMaxWidth().testTag("HermesRunStep_${node.id}"),
    ) {
        Column {
            Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KindTile(node.icon(), 28.dp)
                Text(words.label(node), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (node.kind == NodeKind.Condition && step.data != null) Text(if (step.data["branch"] == "yes") words.yes else words.no, style = MaterialTheme.typography.labelMedium, color = LocalHermesGlassTokens.current.mutedText)
                StatusPill(words.stepStatus(step.status.name), step.status.name)
            }
            if ((open || waiting) && (step.output.isNotBlank() || step.error.isNotBlank() || waiting)) {
                Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (step.error.isNotBlank()) Text(step.error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    if (step.output.isNotBlank() && node.kind == NodeKind.Image) {
                        AsyncImage(model = step.output, contentDescription = words.kind(node.kind), modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)))
                    }
                    if (step.output.isNotBlank()) StepOutput(step.output)
                    if (waiting && node.kind == NodeKind.Approval) ApprovalReply(run.id, node.id)
                    if (waiting && node.kind == NodeKind.Answer) AnswerReply(run.id, node)
                }
            }
        }
    }
}

@Composable
private fun StepOutput(text: String) {
    val words = LocalAutomationWords.current
    val context = LocalContext.current
    var copied by remember(text) { mutableStateOf(false) }
    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f)) {
        Column {
            SelectionContainer {
                Text(
                    text, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp).verticalScroll(rememberScrollState()).padding(12.dp),
                )
            }
            Row(Modifier.fillMaxWidth().padding(end = 8.dp, bottom = 6.dp), horizontalArrangement = Arrangement.End) {
                PillButton(if (copied) words.copied else words.copy, {
                    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("automation", text))
                    copied = true
                }, "HermesRunCopy", Icons.Outlined.ContentCopy)
            }
        }
    }
}

@Composable
private fun ApprovalReply(runId: String, nodeId: String) {
    val words = LocalAutomationWords.current
    val context = LocalContext.current
    var note by rememberSaveable(runId, nodeId) { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    fun send(approved: Boolean) {
        runCatching { Automations.reply(context, runId, nodeId, approved = approved, note = note.trim()) }.onFailure { error = it.message.orEmpty() }
    }
    FormInput(note, { note = it }, "HermesRunNote", placeholder = words.note)
    if (error.isNotBlank()) Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PillButton(words.approve, { send(true) }, "HermesRunApprove", Icons.Outlined.Check, tone = statusTone("succeeded"), filled = true)
        PillButton(words.reject, { send(false) }, "HermesRunReject", Icons.Outlined.Close, tone = MaterialTheme.colorScheme.error)
    }
}

@Composable
internal fun AnswerReply(runId: String, node: FlowNode, onSent: () -> Unit = {}) {
    val words = LocalAutomationWords.current
    val context = LocalContext.current
    val values = remember(runId, node.id) { mutableStateMapOf<String, Any?>().apply { node.fields.forEach { put(it.key, if (it.type == "boolean") false else "") } } }
    var raw by rememberSaveable(runId, node.id) { mutableStateOf("") }
    var json by rememberSaveable(runId, node.id) { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    fun send() {
        error = ""
        val payload = if (json) {
            runCatching { plainJson(JSONObject(raw.ifBlank { "{}" })) as? Map<*, *> }.getOrNull()?.entries?.associate { it.key.toString() to it.value }
        } else values.toMap()
        if (payload == null) { error = words.badJson; return }
        runCatching { Automations.reply(context, runId, node.id, values = payload) }.onSuccess { onSent() }.onFailure { error = it.message.orEmpty() }
    }
    ChoiceRow(listOf(false, true), json, { if (it) "JSON" else words.form }, { json = it }, "HermesAnswerMode")
    if (json) {
        FormInput(raw, { raw = it }, "HermesAnswerJson", lines = 5, mono = true, placeholder = "{\n}")
    } else node.fields.forEach { field ->
        if (field.type == "boolean") {
            SwitchRow(field.label, "", values[field.key] == true, { values[field.key] = it }, "HermesAnswer_${field.key}")
        } else FormField(field.label + if (field.required) " *" else "") {
            if (field.type == "list" && field.options.isNotEmpty()) {
                ChoiceRow(field.options, values[field.key] as? String ?: "", { it }, { values[field.key] = it }, "HermesAnswer_${field.key}")
            } else {
                FormInput(values[field.key]?.toString().orEmpty(), { values[field.key] = it }, "HermesAnswer_${field.key}", number = field.type == "number", lines = if (field.type == "list") 2 else 1, placeholder = if (field.type == "list") words.listPlaceholder else "")
            }
        }
    }
    if (error.isNotBlank()) Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    PillButton(words.submit, ::send, "HermesAnswerSend", Icons.Outlined.Send, tone = MaterialTheme.colorScheme.primary, filled = true)
}
