package com.mobilefork.hermesagent.ui.automations

import android.app.Application
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.automations.AutomationAssist
import com.mobilefork.hermesagent.automations.Automations
import com.mobilefork.hermesagent.automations.FlowDoc
import com.mobilefork.hermesagent.automations.Routine
import com.mobilefork.hermesagent.data.AgentStore
import com.mobilefork.hermesagent.data.AppSettingsStore
import com.mobilefork.hermesagent.ui.chat.ChatAttachment
import com.mobilefork.hermesagent.ui.chat.ChatComposer
import com.mobilefork.hermesagent.ui.chat.ChatOptions
import com.mobilefork.hermesagent.ui.chat.ChatQuickMenu
import com.mobilefork.hermesagent.ui.chat.ContextPage
import com.mobilefork.hermesagent.ui.chat.VoiceNotice
import com.mobilefork.hermesagent.ui.chat.attachmentDataUrl
import com.mobilefork.hermesagent.ui.chat.chatDirectives
import com.mobilefork.hermesagent.ui.chat.inlineTextAttachments
import com.mobilefork.hermesagent.ui.chat.optionBadges
import com.mobilefork.hermesagent.ui.chat.pickedFile
import com.mobilefork.hermesagent.ui.chat.pickedImage
import com.mobilefork.hermesagent.ui.chat.rememberAttachmentPickers
import com.mobilefork.hermesagent.ui.chat.rememberChatDictation
import com.mobilefork.hermesagent.ui.chat.withPicked
import com.mobilefork.hermesagent.ui.i18n.LocalAutomationWords
import com.mobilefork.hermesagent.ui.i18n.LocalChatStrings
import com.mobilefork.hermesagent.ui.settings.SettingsPage
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.hermesGlassSurface
import kotlinx.coroutines.CancellationException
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

/** What only pictures or files say, when they were sent without a word. */
private const val FROM_ATTACHMENTS = "Make the automation from what is attached."

private val AttachmentsSaver = listSaver<List<ChatAttachment>, Any>(
    save = { list -> list.flatMap { listOf(it.uri, it.displayName, it.mimeType, it.sizeBytes) } },
    restore = { flat -> flat.chunked(4) { ChatAttachment(it[0] as String, it[1] as String, it[2] as String, it[3] as Long) } },
)

/** The chat's own message box, with its plus menu and microphone; what is sent becomes an automation, or changes the open one. */
@Composable
internal fun AssistInput(
    memory: AssistMemory,
    current: FlowDoc?,
    routine: Routine?,
    host: AssistHost,
    onOpen: (String) -> Unit,
    onUpdatedWorkflow: (FlowDoc) -> Unit,
    onUpdatedRoutine: (Routine) -> Unit,
) {
    val words = LocalAutomationWords.current
    val chatWords = LocalChatStrings.current
    val context = LocalContext.current
    val app = context.applicationContext as Application
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    var draft by rememberSaveable { mutableStateOf("") }
    var attachments by rememberSaveable(stateSaver = AttachmentsSaver) { mutableStateOf(emptyList<ChatAttachment>()) }
    var menuOpen by rememberSaveable { mutableStateOf(false) }
    var sheetPage by rememberSaveable { mutableStateOf<ContextPage?>(null) }
    fun send() {
        val text = draft.trim()
        val attached = attachments
        if ((text.isEmpty() && attached.isEmpty()) || memory.busy) return
        keyboard?.hide()
        draft = ""
        attachments = emptyList()
        memory.busy = true
        memory.reply = null
        memory.work = scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val (message, pictures) = inlineTextAttachments(app, text.ifEmpty { FROM_ATTACHMENTS }, attached)
                    val agents = AgentStore(context).list()
                    val request = AutomationAssist.Request(
                        message = message, current = current, routine = routine,
                        agents = agents.filterNot { it.isMain }.map { it.name },
                        history = memory.turns.toList(),
                        language = AppSettingsStore(context).load().languageTag,
                        research = memory.options.research,
                        untilDone = memory.options.workUntilDone,
                    )
                    val thinking = chatDirectives(ChatOptions(thinkingLevel = memory.options.thinkingLevel))
                    val answer = Automations.workerFor(app) { words }.complete(
                        system = listOf(AutomationAssist.instructions(request), thinking).filter { it.isNotBlank() }.joinToString("\n\n"),
                        prompt = AutomationAssist.input(request),
                        model = "",
                        images = pictures.map { attachmentDataUrl(app, it) },
                    )
                    AutomationAssist.outcome(answer, request, agents.associate { it.name.lowercase() to it.id })
                }
            }
            memory.busy = false
            result.onFailure {
                // Nothing came of it: what was written is back in the box, to be sent again or changed.
                if (draft.isBlank()) draft = text
                if (attachments.isEmpty()) attachments = attached
                if (it !is CancellationException) memory.reply = (it.message?.takeIf(String::isNotBlank) ?: words.assistFailed) to true
            }
            result.onSuccess { made ->
                val said = when {
                    made.routine != null && made.action == "update" -> made.reply.ifBlank { words.assistUpdated(made.routine.name) }
                    made.routine != null -> made.reply.ifBlank { words.assistCreated(made.routine.name) }
                    made.workflow != null && made.action == "update" -> made.reply.ifBlank { words.assistUpdated(made.workflow.name) }
                    made.workflow != null -> made.reply.ifBlank { words.assistCreated(made.workflow.name) }
                    else -> made.reply.ifBlank { words.assistNoAnswer }
                }
                memory.turns += AutomationAssist.Turn(owner = true, listOf(text, attached.joinToString(", ") { "[${it.displayName}]" }).filter(String::isNotBlank).joinToString(" "))
                memory.turns += AutomationAssist.Turn(owner = false, said)
                memory.reply = said to false
                made.routine?.let { if (made.action == "update") onUpdatedRoutine(it) else onOpen(AutomationTarget.routine(Automations.saveRoutine(context, it).id)) }
                made.workflow?.let { if (made.action == "update") onUpdatedWorkflow(it) else onOpen(AutomationTarget.workflow(Automations.createWorkflow(context, it).id)) }
            }
        }
    }
    val dictation = rememberChatDictation(
        onOpenVoiceModels = { host.onOpenSettingsPage(SettingsPage.Models) },
        shown = draft,
        text = { draft },
        onText = { draft = it },
        onSend = ::send,
    )
    fun attach(uri: String) {
        val picked = pickedFile(app, uri, chatWords)
        attachments = attachments.withPicked(picked.attachments)
        if (picked.problem.isNotBlank()) dictation.notice = VoiceNotice(picked.problem)
    }
    val pickers = rememberAttachmentPickers(
        onImage = { attachments = attachments.withPicked(listOf(pickedImage(app, it))) },
        onFile = ::attach,
        onProblem = { dictation.notice = VoiceNotice(it) },
    )
    Box(Modifier.testTag("HermesAutomationsAssist")) {
        ChatComposer(
            input = draft,
            hint = if (current == null && routine == null) words.assistPlaceholder else words.assistChangePlaceholder,
            attachments = attachments,
            notice = dictation.notice,
            onNoticeDone = { dictation.notice = null },
            isSending = memory.busy,
            isListening = dictation.bar != null,
            optionBadges = optionBadges(memory.options, chatWords),
            onInputChange = dictation::type,
            contextOpen = menuOpen || sheetPage != null,
            onOpenContext = { menuOpen = true },
            contextMenu = {
                ChatQuickMenu(
                    expanded = menuOpen,
                    isGroup = false,
                    onDismiss = { menuOpen = false },
                    onCamera = pickers.camera,
                    onPhotos = pickers.photos,
                    onFiles = pickers.files,
                    onOpenSheet = { sheetPage = it },
                )
            },
            onRemoveAttachment = { uri -> attachments = attachments.filterNot { it.uri == uri } },
            onMic = dictation::start,
            voice = dictation.bar,
            voiceLevel = { dictation.level },
            onVoiceCancel = dictation::cancel,
            onVoiceConfirm = { dictation.finish() },
            onVoiceSend = { dictation.finish(send = true) },
            onSend = ::send,
            onStop = { memory.work?.cancel() },
        )
    }
    sheetPage?.let { page ->
        AssistAttachSheet(
            page = page,
            options = memory.options,
            onOptions = { memory.options = it },
            draftEmpty = draft.isBlank() && attachments.isEmpty() && !memory.busy,
            pickers = pickers,
            host = host,
            onAttach = ::attach,
            onWrite = { draft = listOf(draft.trim(), it).filter(String::isNotBlank).joinToString(" ") },
            onDismiss = { sheetPage = null },
        )
    }
}
