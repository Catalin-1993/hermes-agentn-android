package com.mobilefork.hermesagent.ui.automations

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.automations.AnswerField
import com.mobilefork.hermesagent.automations.Automations
import com.mobilefork.hermesagent.automations.Cron
import com.mobilefork.hermesagent.automations.FlowChoices
import com.mobilefork.hermesagent.automations.FlowDoc
import com.mobilefork.hermesagent.automations.FlowNode
import com.mobilefork.hermesagent.automations.FlowProblem
import com.mobilefork.hermesagent.automations.FlowRules
import com.mobilefork.hermesagent.automations.NodeKind
import com.mobilefork.hermesagent.data.AgentProfile
import com.mobilefork.hermesagent.ui.i18n.LocalAutomationWords
import com.mobilefork.hermesagent.ui.shell.ShellClockSheet
import com.mobilefork.hermesagent.ui.theme.IconButton
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import java.time.LocalTime

/** The selected step's settings. [onPatch] changes its config; [record] false keeps typing one undo. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NodeInspector(
    workflowId: String,
    node: FlowNode,
    problems: List<FlowProblem>,
    agents: List<AgentProfile>,
    onPatch: (Map<String, Any?>, Boolean) -> Unit,
    onTitle: (String) -> Unit,
    onRun: (String) -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
) {
    val words = LocalAutomationWords.current
    val muted = LocalHermesGlassTokens.current.mutedText
    Column(Modifier.fillMaxWidth().testTag("HermesWorkflowInspector"), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            KindTile(node.icon(), 42.dp)
            Column(Modifier.weight(1f)) {
                Text(words.kind(node.kind), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
                Text(words.kindHint(node.kind), style = MaterialTheme.typography.bodySmall, color = muted)
            }
        }
        problems.filter { it.nodeId == node.id }.forEach { ProblemNote(words.problem(it.code, it.arg)) }
        if (!node.kind.visual) FormField(words.stepTitle) { FormInput(node.title, onTitle, "HermesNodeTitle", placeholder = words.kind(node.kind)) }
        when (node.kind) {
            NodeKind.Trigger -> TriggerFields(workflowId, node, onPatch)
            NodeKind.Agent -> {
                FormField(words.agent) {
                    val selected = agents.firstOrNull { !it.isMain && it.name.equals(node.text("agent"), true) } ?: agents.first { it.isMain }
                    ChoiceRow(agents, selected, { it.name }, { onPatch(mapOf("agent" to if (it.isMain) "" else it.name), true) }, "HermesNodeAgent")
                }
                FormField(words.task) { FormInput(node.text("task"), { onPatch(mapOf("task" to it), false) }, "HermesNodeTask", placeholder = words.taskPlaceholder, lines = 5) }
                FormField(words.timeout) { FormInput(node.int("timeout_min").toString(), { onPatch(mapOf("timeout_min" to (it.toIntOrNull() ?: 30)), false) }, "HermesNodeTimeout", number = true) }
            }
            NodeKind.Llm -> {
                FormField(words.prompt) { FormInput(node.text("prompt"), { onPatch(mapOf("prompt" to it), false) }, "HermesNodePrompt", placeholder = words.promptPlaceholder, lines = 5) }
                FormField(words.system) { FormInput(node.text("system"), { onPatch(mapOf("system" to it), false) }, "HermesNodeSystem", placeholder = words.systemPlaceholder, lines = 2) }
                FormField(words.model) { FormInput(node.text("model"), { onPatch(mapOf("model" to it), false) }, "HermesNodeModel", placeholder = words.modelPlaceholder, mono = true) }
                SwitchRow(words.jsonOut, words.jsonHint, node.flag("json"), { onPatch(mapOf("json" to it), true) }, "HermesNodeJson")
            }
            NodeKind.Image, NodeKind.Video -> {
                FormField(words.mediaPrompt, hint = words.mediaHint) { FormInput(node.text("prompt"), { onPatch(mapOf("prompt" to it), false) }, "HermesNodeMedia", placeholder = words.mediaPlaceholder, lines = 4) }
                FormField(words.mediaSource) { FormInput(node.text("source"), { onPatch(mapOf("source" to it), false) }, "HermesNodeSource", placeholder = words.mediaSourcePlaceholder, mono = true) }
                FormField(words.aspect) {
                    val aspects = if (node.kind == NodeKind.Image) FlowChoices.imageAspects else FlowChoices.videoAspects
                    ChoiceRow(aspects, node.text("aspect_ratio"), words::aspectName, { onPatch(mapOf("aspect_ratio" to it), true) }, "HermesNodeAspect")
                }
                if (node.kind == NodeKind.Video) {
                    FormField(words.resolution) { ChoiceRow(FlowChoices.resolutions, node.text("resolution"), { it }, { onPatch(mapOf("resolution" to it), true) }, "HermesNodeResolution") }
                    FormField(words.duration) { FormInput(node.int("duration").toString(), { onPatch(mapOf("duration" to (it.toIntOrNull() ?: 0)), false) }, "HermesNodeDuration", number = true) }
                }
            }
            NodeKind.Condition -> {
                FormField(words.rule, hint = words.ruleHelp) { FormInput(node.text("rule"), { onPatch(mapOf("rule" to it), false) }, "HermesNodeRule", placeholder = words.rulePlaceholder, lines = 2, mono = true) }
                if (node.text("rule").isNotBlank() && FlowRules.problem(node.text("rule")) == null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = statusTone("succeeded"), modifier = Modifier.size(16.dp))
                        Text(words.ruleOk, style = MaterialTheme.typography.bodySmall, color = statusTone("succeeded"))
                    }
                }
                Text(words.branches, style = MaterialTheme.typography.bodySmall, color = muted)
            }
            NodeKind.Approval -> FormField(words.message) { FormInput(node.text("message"), { onPatch(mapOf("message" to it), false) }, "HermesNodeMessage", placeholder = words.approvalPlaceholder, lines = 3) }
            NodeKind.Answer -> AnswerFields(node, onPatch)
            NodeKind.Output -> {
                FormField(words.channel) {
                    ChoiceRow(FlowChoices.channels, node.text("channel"), words::channelName, { onPatch(mapOf("channel" to it, "target" to ""), true) }, "HermesNodeChannel")
                }
                if (node.text("channel") != "notification") {
                    Text(words.channelComputer, style = MaterialTheme.typography.bodySmall, color = muted)
                    FormField(words.target) { FormInput(node.text("target"), { onPatch(mapOf("target" to it), false) }, "HermesNodeTarget", mono = true) }
                }
                FormField(words.message) { FormInput(node.text("message"), { onPatch(mapOf("message" to it), false) }, "HermesNodeMessage", placeholder = words.outputPlaceholder, lines = 4) }
            }
            NodeKind.Text -> {
                FormField(words.text) { FormInput(node.text("text"), { onPatch(mapOf("text" to it), false) }, "HermesNodeText", lines = 2) }
                FormField(words.size) { FormInput(node.int("size").toString(), { onPatch(mapOf("size" to (it.toIntOrNull() ?: 22)), false) }, "HermesNodeSize", number = true) }
            }
            NodeKind.Note -> {
                FormField(words.text) { FormInput(node.text("text"), { onPatch(mapOf("text" to it), false) }, "HermesNodeText", lines = 4) }
                FormField(words.color) { ChoiceRow(FlowChoices.colors, node.text("color"), words::colorName, { onPatch(mapOf("color" to it), true) }, "HermesNodeColor") }
            }
            NodeKind.Shape -> {
                FormField(words.label) { FormInput(node.text("label"), { onPatch(mapOf("label" to it), false) }, "HermesNodeLabel") }
                FormField(words.shape) { ChoiceRow(FlowChoices.shapes, node.text("shape"), words::shapeName, { onPatch(mapOf("shape" to it), true) }, "HermesNodeShape") }
                FormField(words.color) { ChoiceRow(FlowChoices.colors, node.text("color"), words::colorName, { onPatch(mapOf("color" to it), true) }, "HermesNodeColor") }
            }
        }
        if (!node.kind.visual) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(words.references, style = MaterialTheme.typography.labelLarge, color = muted)
                Text(words.refsHelp, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = muted)
                Text(words.stepId(node.id), style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = muted)
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!node.kind.visual) {
                PillButton(words.runFrom, { onRun("from") }, "HermesNodeRunFrom", Icons.Outlined.PlayArrow)
                if (node.kind != NodeKind.Trigger) PillButton(words.runOnly, { onRun("step") }, "HermesNodeRunOnly", Icons.Outlined.SkipNext)
            }
            if (node.kind != NodeKind.Trigger) {
                PillButton(words.duplicateStep, onDuplicate, "HermesNodeDuplicate", Icons.Outlined.ContentCopy)
                PillButton(words.deleteStep, onDelete, "HermesNodeDelete", Icons.Outlined.DeleteOutline, tone = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
internal fun ProblemNote(text: String) {
    Surface(shape = RoundedCornerShape(12.dp), color = Color(0xFFE0A526).copy(alpha = 0.14f), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = Color(0xFFE0A526), modifier = Modifier.size(17.dp))
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun TriggerFields(workflowId: String, node: FlowNode, onPatch: (Map<String, Any?>, Boolean) -> Unit) {
    val words = LocalAutomationWords.current
    val context = LocalContext.current
    val muted = LocalHermesGlassTokens.current.mutedText
    val type = node.text("type")
    listOf(
        words.triggerStart to listOf("manual", "schedule"),
        words.triggerEvent to listOf("workflow", "webhook", "github"),
        words.triggerMessage to listOf("telegram", "discord", "slack"),
    ).forEach { (title, types) ->
        FormField(title) { ChoiceRow(types, type, words::trigger, { onPatch(mapOf("type" to it), true) }, "HermesTriggerType_${types.first()}") }
    }
    when {
        type == "schedule" -> {
            val s = node.schedule
            val mode = s["mode"] as? String ?: "daily"
            fun set(vararg pairs: Pair<String, Any?>) = onPatch(mapOf("schedule" to s + pairs), true)
            FormField(words.repeat) { ChoiceRow(FlowChoices.scheduleModes, mode, words::scheduleMode, { set("mode" to it) }, "HermesTriggerMode") }
            if (mode == "weekly") FormField(words.day) { ChoiceRow((0..6).toList(), (s["weekday"] as? Number)?.toInt() ?: 0, { words.weekdays[it] }, { set("weekday" to it) }, "HermesTriggerDay") }
            if (mode in setOf("daily", "weekdays", "weekly")) {
                val time = s["time"] as? String ?: "09:00"
                FormField(words.time) {
                    var picking by remember { mutableStateOf(false) }
                    PillButton(time, { picking = true }, "HermesTriggerTime")
                    if (picking) ShellClockSheet(words.time, LocalTime.of(time.take(2).toInt(), time.takeLast(2).toInt()), true, { set("time" to "%02d:%02d".format(it.hour, it.minute)) }) { picking = false }
                }
            }
            if (mode == "hourly") FormField(words.minute) { FormInput(((s["minute"] as? Number)?.toInt() ?: 0).toString(), { onPatch(mapOf("schedule" to s + ("minute" to (it.toIntOrNull() ?: 0))), false) }, "HermesTriggerMinute", number = true) }
            if (mode == "cron") FormField(words.cron, hint = words.cronHint) { FormInput(s["cron"] as? String ?: "", { onPatch(mapOf("schedule" to s + ("cron" to it)), false) }, "HermesTriggerCron", placeholder = "0 9 * * 1-5", mono = true) }
            val next = remember(s) { Cron.nextRoutineRun(Cron.expression(s), System.currentTimeMillis(), System.currentTimeMillis()) }
            if (next != null) Text(words.nextRun(whenText(next, words)), style = MaterialTheme.typography.bodySmall, color = muted)
        }
        type == "workflow" -> {
            val others = remember { Automations.store(context).workflows().filter { it.id != workflowId } }
            FormField(words.afterSource) {
                ChoiceRow(listOf("") + others.map { it.id }, node.text("source"), { id -> others.firstOrNull { it.id == id }?.doc?.name ?: words.afterAny }, { onPatch(mapOf("source" to it), true) }, "HermesTriggerSource")
            }
            FormField(words.afterWhen, hint = words.afterHint) { ChoiceRow(FlowChoices.outcomes, node.text("when"), words::outcome, { onPatch(mapOf("when" to it), true) }, "HermesTriggerWhen") }
        }
        type != "manual" -> Text(words.onComputer, style = MaterialTheme.typography.bodySmall, color = muted)
    }
}

@Composable
private fun AnswerFields(node: FlowNode, onPatch: (Map<String, Any?>, Boolean) -> Unit) {
    val words = LocalAutomationWords.current
    val fields = node.fields
    fun set(next: List<AnswerField>, record: Boolean) = onPatch(mapOf("fields" to next.mapIndexed { i, f -> f.copy(key = com.mobilefork.hermesagent.automations.answerFieldKey(f.label, i)).toMap() }), record)
    FormField(words.message) { FormInput(node.text("message"), { onPatch(mapOf("message" to it), false) }, "HermesNodeMessage", placeholder = words.answerPlaceholder, lines = 3) }
    Text(words.fields, style = MaterialTheme.typography.labelLarge)
    fields.forEachIndexed { index, field ->
        Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.04f), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FormInput(field.label, { set(fields.toMutableList().also { l -> l[index] = field.copy(label = it) }, false) }, "HermesFieldLabel$index", placeholder = words.fieldLabel, modifier = Modifier.weight(1f))
                    IconButton(onClick = { set(fields.filterIndexed { i, _ -> i != index }, true) }) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = words.removeField, tint = LocalHermesGlassTokens.current.mutedText)
                    }
                }
                ChoiceRow(FlowChoices.fieldTypes, field.type, words::fieldType, { set(fields.toMutableList().also { l -> l[index] = field.copy(type = it) }, true) }, "HermesFieldType$index")
                if (field.type == "list") FormInput(field.options.joinToString(", "), { text -> set(fields.toMutableList().also { l -> l[index] = field.copy(options = text.split(',').map { it.trimStart() }) }, false) }, "HermesFieldOptions$index", placeholder = words.fieldOptions)
                SwitchRow(words.required, "", field.required, { set(fields.toMutableList().also { l -> l[index] = field.copy(required = it) }, true) }, "HermesFieldRequired$index")
            }
        }
    }
    PillButton(words.addField, { set(fields + AnswerField("", words.newField(fields.size + 1)), true) }, "HermesFieldAdd", Icons.Outlined.Add)
}

/** The workflow's own settings, shown when no step is selected: its name, its description and what is left to fix. */
@Composable
internal fun WorkflowInspector(doc: FlowDoc, problems: List<FlowProblem>, onEdit: (FlowDoc, Boolean) -> Unit, onPickNode: (String) -> Unit) {
    val words = LocalAutomationWords.current
    val muted = LocalHermesGlassTokens.current.mutedText
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        FormField(words.name) { FormInput(doc.name, { onEdit(doc.copy(name = it.take(120)), false) }, "HermesWorkflowName") }
        FormField(words.description) { FormInput(doc.description, { onEdit(doc.copy(description = it.take(2_000)), false) }, "HermesWorkflowDescription", placeholder = words.descriptionPlaceholder, lines = 2) }
        if (problems.isNotEmpty()) FormSection(words.problems) {
            problems.forEach { problem ->
                val node = doc.node(problem.nodeId) ?: return@forEach
                Surface(onClick = { onPickNode(node.id) }, shape = RoundedCornerShape(12.dp), color = Color(0xFFE0A526).copy(alpha = 0.12f), modifier = Modifier.fillMaxWidth()) {
                    Text("${words.label(node)} · ${words.problem(problem.code, problem.arg)}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
                }
            }
        }
        FormSection(words.whenTitle) { words.whenLines.forEach { Text("•  $it", style = MaterialTheme.typography.bodySmall, color = muted) } }
    }
}
