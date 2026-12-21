package com.mobilefork.hermesagent.ui.automations

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.automations.AutomationAssist
import com.mobilefork.hermesagent.automations.Automations
import com.mobilefork.hermesagent.automations.FlowDoc
import com.mobilefork.hermesagent.automations.Routine
import com.mobilefork.hermesagent.data.AgentStore
import com.mobilefork.hermesagent.data.AppSettingsStore
import com.mobilefork.hermesagent.ui.chat.CHAT_COMPOSER_HEIGHT
import com.mobilefork.hermesagent.ui.i18n.LocalAutomationWords
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.hermesGlass
import com.mobilefork.hermesagent.ui.theme.hermesGlassSurface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The bar's last answer, over it until it is dismissed or something new is asked. */
@Composable
internal fun AssistReply(memory: AssistMemory) {
    val words = LocalAutomationWords.current
    val glass = LocalHermesGlassTokens.current
    val reply = memory.reply
    if (!memory.busy && reply == null) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .hermesGlassSurface(RoundedCornerShape(18.dp), shadowRadius = 10.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("HermesAutomationsReply"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (memory.busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
        Text(
            text = if (memory.busy) words.assistWorking + "…" else reply?.first.orEmpty(),
            style = MaterialTheme.typography.bodyMedium,
            color = if (reply?.second == true && !memory.busy) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (!memory.busy) {
            Text(
                words.dismiss,
                style = MaterialTheme.typography.labelMedium,
                color = glass.mutedText,
                modifier = Modifier.clip(RoundedCornerShape(50)).clickable { memory.reply = null }.padding(6.dp),
            )
        }
    }
}

@Composable
internal fun AssistInput(
    memory: AssistMemory,
    current: FlowDoc?,
    routine: Routine?,
    onOpen: (String) -> Unit,
    onUpdatedWorkflow: (FlowDoc) -> Unit,
    onUpdatedRoutine: (Routine) -> Unit,
) {
    val words = LocalAutomationWords.current
    val context = LocalContext.current
    val glass = LocalHermesGlassTokens.current
    val fill = MaterialTheme.colorScheme.surface.compositeOver(glass.canvasDeep)
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    var draft by rememberSaveable { mutableStateOf("") }
    fun send() {
        val text = draft.trim()
        if (text.isEmpty() || memory.busy) return
        keyboard?.hide()
        draft = ""
        memory.busy = true
        memory.reply = null
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val agents = AgentStore(context).list()
                    val request = AutomationAssist.Request(
                        message = text, current = current, routine = routine,
                        agents = agents.filterNot { it.isMain }.map { it.name },
                        history = memory.turns.toList(),
                        language = AppSettingsStore(context).load().languageTag,
                    )
                    val worker = Automations.workerFor(context.applicationContext) { words }
                    val answer = worker.complete(AutomationAssist.instructions(request), AutomationAssist.input(request), "")
                    AutomationAssist.outcome(answer, request, agents.associate { it.name.lowercase() to it.id })
                }
            }
            memory.busy = false
            memory.turns += AutomationAssist.Turn(owner = true, text)
            result.onFailure { memory.reply = (it.message?.takeIf(String::isNotBlank) ?: words.assistFailed) to true }
            result.onSuccess { made ->
                val said = when {
                    made.routine != null && made.action == "update" -> made.reply.ifBlank { words.assistUpdated(made.routine.name) }
                    made.routine != null -> made.reply.ifBlank { words.assistCreated(made.routine.name) }
                    made.workflow != null && made.action == "update" -> made.reply.ifBlank { words.assistUpdated(made.workflow.name) }
                    made.workflow != null -> made.reply.ifBlank { words.assistCreated(made.workflow.name) }
                    else -> made.reply.ifBlank { words.assistNoAnswer }
                }
                memory.turns += AutomationAssist.Turn(owner = false, said)
                memory.reply = said to false
                made.routine?.let { if (made.action == "update") onUpdatedRoutine(it) else onOpen(AutomationTarget.routine(Automations.saveRoutine(context, it).id)) }
                made.workflow?.let { if (made.action == "update") onUpdatedWorkflow(it) else onOpen(AutomationTarget.workflow(Automations.createWorkflow(context, it).id)) }
            }
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = CHAT_COMPOSER_HEIGHT)
            // Solid, as the chat's box is: what passes behind it must not show through the words.
            .hermesGlass(RoundedCornerShape(CHAT_COMPOSER_HEIGHT / 2), fill, fill, glass.glassRimTop, glass.glassRimBottom, glass.softShadow, 20.dp)
            .padding(start = 18.dp, end = 5.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BasicTextField(
            value = draft,
            onValueChange = { draft = it },
            modifier = Modifier.weight(1f).testTag("HermesAutomationsAssist"),
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            maxLines = 5,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Default),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart, modifier = Modifier.padding(vertical = 6.dp)) {
                    if (draft.isEmpty()) Text(words.assistPlaceholder, style = MaterialTheme.typography.bodyLarge, color = glass.mutedText, maxLines = 1)
                    inner()
                }
            },
        )
        val ready = draft.isNotBlank() && !memory.busy
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(if (ready) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                .clickable(enabled = ready) { send() }
                .semantics { contentDescription = words.submit }
                .testTag("HermesAutomationsAssistSend"),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.ic_ui_arrow_up), contentDescription = null, tint = if (ready) MaterialTheme.colorScheme.onPrimary else glass.mutedText, modifier = Modifier.size(19.dp))
        }
    }
}
