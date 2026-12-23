package com.mobilefork.hermesagent.ui.automations

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.mobilefork.hermesagent.BuildConfig
import com.mobilefork.hermesagent.data.AgentProfile
import com.mobilefork.hermesagent.data.AgentStore
import com.mobilefork.hermesagent.data.AppSettingsStore
import com.mobilefork.hermesagent.ui.chat.AgentPickWords
import com.mobilefork.hermesagent.ui.chat.AttachmentPickers
import com.mobilefork.hermesagent.ui.chat.ChatContextActions
import com.mobilefork.hermesagent.ui.chat.ChatContextSheet
import com.mobilefork.hermesagent.ui.chat.ChatContextState
import com.mobilefork.hermesagent.ui.chat.ChatOptions
import com.mobilefork.hermesagent.ui.chat.ContextPage
import com.mobilefork.hermesagent.ui.chat.attachLibraryPick
import com.mobilefork.hermesagent.ui.chat.libraryPicksFor
import com.mobilefork.hermesagent.ui.i18n.LocalAutomationWords
import com.mobilefork.hermesagent.ui.settings.SettingsPage

/** What the message box of these pages asks of the app around them. */
class AssistHost(
    /** Makes a provider and model the main agent's: the one that builds automations. */
    val onPickModel: (provider: String, model: String) -> Unit = { _, _ -> },
    val onOpenSettingsPage: (SettingsPage) -> Unit = {},
    val onOpenAccounts: () -> Unit = {},
)

/**
 * The chat's whole attach sheet, for an automation: thinking is for the building of it, Research and Work until
 * done are for the work it will do, and the agents and quick actions picked are written into the message.
 */
@Composable
internal fun AssistAttachSheet(
    page: ContextPage,
    options: ChatOptions,
    onOptions: (ChatOptions) -> Unit,
    draftEmpty: Boolean,
    pickers: AttachmentPickers,
    host: AssistHost,
    onAttach: (String) -> Unit,
    onWrite: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val words = LocalAutomationWords.current
    val settings = remember { AppSettingsStore(context).load() }
    val agents = remember { AgentStore(context).list() }
    val main = agents.firstOrNull { it.isMain } ?: AgentProfile.Main
    ChatContextSheet(
        state = ChatContextState(
            agent = main,
            isGroup = false,
            globalProvider = settings.provider,
            globalModel = settings.model,
            skillsActive = if (BuildConfig.HERMES_PLAY_EDITION) null else 0,
            quickActionsEnabled = draftEmpty,
            // Chat commands belong to the chat.
            showCommandsTip = false,
            isListening = false,
            workUntilDone = options.workUntilDone,
            research = options.research,
            thinkingLevel = options.thinkingLevel,
            agents = agents,
            agentPick = AgentPickWords(words.assistAgents, words.assistAgentsUse),
            libraryPicks = remember { libraryPicksFor(context) },
        ),
        actions = ChatContextActions(
            onCamera = pickers.camera,
            onPhotos = pickers.photos,
            onFiles = pickers.files,
            onPickFromLibrary = { pick -> attachLibraryPick(context, pick)?.let(onAttach) },
            onSetResearch = { onOptions(options.copy(research = it)) },
            onSetWorkUntilDone = { onOptions(options.copy(workUntilDone = it)) },
            onSetThinking = { onOptions(options.copy(thinkingLevel = it)) },
            onInviteAgents = { ids -> onWrite(words.assistWithAgents(agents.filter { it.id in ids }.map { it.name })) },
            onPickModel = host.onPickModel,
            onUseMainModel = null,
            onOpenSkills = { host.onOpenSettingsPage(SettingsPage.Tools) },
            onOpenModels = { host.onOpenSettingsPage(SettingsPage.Models) },
            onOpenConnectors = host.onOpenAccounts,
            onSignalQuickAction = { onWrite(it.prompt) },
            onDismiss = onDismiss,
        ),
        startPage = page,
    )
}
