package com.mobilefork.hermesagent.ui.chat

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.BuildConfig
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.approval.ChangePermissions
import com.mobilefork.hermesagent.approval.PermissionMode
import com.mobilefork.hermesagent.data.AgentProfile
import com.mobilefork.hermesagent.data.ProviderPreset
import com.mobilefork.hermesagent.data.ProviderPresets
import com.mobilefork.hermesagent.freemodels.FreeModels
import com.mobilefork.hermesagent.ui.i18n.FreeWords
import com.mobilefork.hermesagent.ui.i18n.LocalChatStrings
import com.mobilefork.hermesagent.ui.i18n.LocalHermesStrings
import com.mobilefork.hermesagent.ui.i18n.LocalShellStrings
import com.mobilefork.hermesagent.ui.shell.ShellChevron
import com.mobilefork.hermesagent.ui.shell.ShellChoiceRow
import com.mobilefork.hermesagent.ui.shell.ShellEmptyState
import com.mobilefork.hermesagent.ui.shell.ShellGroup
import com.mobilefork.hermesagent.ui.shell.ShellGroupCard
import com.mobilefork.hermesagent.ui.shell.ShellListRow
import com.mobilefork.hermesagent.ui.shell.ShellMainButton
import com.mobilefork.hermesagent.ui.shell.ShellRowBleed
import com.mobilefork.hermesagent.ui.shell.ShellRowDividerInset
import com.mobilefork.hermesagent.ui.shell.ShellRowIcon
import com.mobilefork.hermesagent.ui.shell.ShellRowRadius
import com.mobilefork.hermesagent.ui.shell.ShellRowValue
import com.mobilefork.hermesagent.ui.shell.ShellSheetBody
import com.mobilefork.hermesagent.ui.shell.ShellSheetHeader
import com.mobilefork.hermesagent.ui.shell.ShellSheetPages
import com.mobilefork.hermesagent.ui.shell.ShellSwitchRow
import com.mobilefork.hermesagent.ui.shell.ShellTextTabs
import com.mobilefork.hermesagent.ui.shell.bleed
import com.mobilefork.hermesagent.ui.theme.Button
import com.mobilefork.hermesagent.ui.theme.Checkbox
import com.mobilefork.hermesagent.ui.theme.DropdownMenu
import com.mobilefork.hermesagent.ui.theme.LinearProgressIndicator
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.ModalBottomSheet
import com.mobilefork.hermesagent.ui.theme.OutlinedTextField
import com.mobilefork.hermesagent.ui.theme.Switch
import com.mobilefork.hermesagent.ui.theme.TextButton
import com.mobilefork.hermesagent.ui.theme.chosenInk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What the "+" sheet needs to know about the conversation it was opened from. */
internal data class ChatContextState(
    val agent: AgentProfile,
    val isGroup: Boolean,
    val globalProvider: String,
    val globalModel: String,
    /** Null hides the Skills row: the agent has no device tools, or the edition has none. */
    val skillsActive: Int?,
    val skillsTotal: Int,
    val connectedCount: Int,
    val quickActionsEnabled: Boolean,
    val showCommandsTip: Boolean,
    val isListening: Boolean,
    val workUntilDone: Boolean = false,
    /** The open conversation, so the desktop row can say where it is answered. */
    val conversationId: String = "",
    val research: Boolean = false,
    val thinkingLevel: Int = 0,
    /** Every agent the person made, for inviting into a group. */
    val agents: List<AgentProfile> = emptyList(),
    /** The members of the open group chat; empty in a one-to-one chat. */
    val groupMemberIds: List<String> = emptyList(),
    val libraryPicks: List<LibraryPick> = emptyList(),
)

/** What the library offers to attach: a note's text, or a file already in the app. */
internal data class LibraryPick(val id: String, val title: String, val kind: LibraryPickKind)

internal enum class LibraryPickKind { Note, Document, Image }

internal data class ChatContextActions(
    val onCamera: () -> Unit,
    val onPhotos: () -> Unit,
    val onFiles: () -> Unit = {},
    val onPickFromLibrary: (LibraryPick) -> Unit = {},
    val onSetResearch: (Boolean) -> Unit = {},
    val onSetWorkUntilDone: (Boolean) -> Unit = {},
    /** Starts a talk with the agent that ends in a saved routine. */
    val onTeachByTalking: () -> Unit = {},
    /** Opens the browser where the person shows a task once. */
    val onTeachInBrowser: () -> Unit = {},
    val onSetThinking: (Int) -> Unit = {},
    /** Starts a group with the open agent and these agents, or adds them to the open group. */
    val onInviteAgents: (List<String>) -> Unit = {},
    /** Applies a provider and model to the agent the sheet was opened from. */
    val onPickModel: (provider: String, model: String) -> Unit,
    /** Null for the main agent, which has no "own" model to go back from. */
    val onUseMainModel: (() -> Unit)?,
    val onOpenSkills: () -> Unit,
    /** Opens the page of installed and downloadable AI models. */
    val onOpenModels: () -> Unit = {},
    val onOpenConnectors: () -> Unit,
    val onSignalQuickAction: (SignalIntelligenceQuickAction) -> Unit,
    val onDismiss: () -> Unit,
)

internal enum class ContextPage { Home, Model, Quick, Agents, Library, Permissions, Teach }

/** The free models lead the list, under their name in the app's language. */
internal fun List<com.mobilefork.hermesagent.data.ProviderPreset>.freeFirst(languageTag: String) =
    filter { it.id == FreeModels.PROVIDER }.map { it.copy(label = FreeWords(languageTag).title) } + filter { it.id != FreeModels.PROVIDER }

/** The label shown for the model an agent will answer with, as "Provider · model". */
internal fun contextModelSummary(provider: String, model: String): String {
    val label = ProviderPresets.find(provider)?.label ?: provider
    return listOf(label, model).filter { it.isNotBlank() }.joinToString(" · ")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChatContextSheet(
    state: ChatContextState,
    actions: ChatContextActions,
    startPage: ContextPage = ContextPage.Home,
) {
    ModalBottomSheet(
        onDismissRequest = actions.onDismiss,
    ) {
        ChatContextContent(state, actions, startPage)
    }
}

/** What the sheet shows; apart from the sheet so it can be drawn and tested on its own. */
@Composable
internal fun ChatContextContent(
    state: ChatContextState,
    actions: ChatContextActions,
    startPage: ContextPage = ContextPage.Home,
) {
    var page by rememberSaveable { mutableStateOf(startPage) }
    val home = { page = ContextPage.Home }
    ShellSheetBody(testTag = "HermesChatContextSheet") {
        ShellSheetPages(page, depth = { if (it == ContextPage.Home) 0 else 1 }) { open ->
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                when (open) {
                    ContextPage.Home -> ContextHome(state, actions, onOpen = { page = it })
                    ContextPage.Teach -> ContextTeach(actions, home)
                    ContextPage.Permissions -> ContextPermissions(home)
                    ContextPage.Agents -> ContextAgents(state, actions, home)
                    ContextPage.Library -> ContextLibrary(state, actions, home)
                    ContextPage.Quick -> ContextQuickActions(state, actions, home)
                    ContextPage.Model -> ContextModelPicker(state, actions, LocalShellStrings.current.modelPickerTitle, home)
                }
            }
        }
    }
}

/** The small menu at the plus button: what is used most, and More, which opens the whole sheet. */
@Composable
internal fun ChatQuickMenu(
    expanded: Boolean,
    isGroup: Boolean,
    onDismiss: () -> Unit,
    onCamera: () -> Unit,
    onPhotos: () -> Unit,
    onFiles: () -> Unit,
    onOpenSheet: (ContextPage) -> Unit,
) {
    val shell = LocalShellStrings.current
    val words = LocalChatStrings.current
    fun leaving(act: () -> Unit): () -> Unit = { onDismiss(); act() }
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss, modifier = Modifier.testTag("HermesChatQuickMenu")) {
        MenuRow(shell.tileCamera, R.drawable.ic_action_camera, "HermesChatQuickCamera", onClick = leaving(onCamera))
        MenuRow(shell.tilePhotos, R.drawable.ic_action_image, "HermesChatQuickPhotos", onClick = leaving(onPhotos))
        MenuRow(words.tileFiles, R.drawable.ic_action_file, "HermesChatQuickFiles", onClick = leaving(onFiles))
        MenuRow(words.tileLibrary, R.drawable.ic_tab_library, "HermesChatQuickLibrary", onClick = leaving { onOpenSheet(ContextPage.Library) })
        if (!isGroup) MenuRow(shell.contextModel, R.drawable.ic_set_model, "HermesChatQuickModel", onClick = leaving { onOpenSheet(ContextPage.Model) })
        MenuDivider()
        MenuRow(shell.more, R.drawable.ic_ui_more_horiz, "HermesChatQuickMore", onClick = leaving { onOpenSheet(ContextPage.Home) })
    }
}

/**
 * The first page: what can be sent with the message, then how it is answered, then what the agent may and
 * can do. The sheet is the only frame; space sets the three apart, and each notion keeps the icon of its own page.
 */
@Composable
private fun ContextHome(
    state: ChatContextState,
    actions: ChatContextActions,
    onOpen: (ContextPage) -> Unit,
) {
    val shell = LocalShellStrings.current
    val words = LocalChatStrings.current
    val permissionMode by ChangePermissions.mode.collectAsState()
    val appContext = LocalContext.current
    LaunchedEffect(Unit) { ChangePermissions.load(appContext) }
    fun leaving(act: () -> Unit): () -> Unit = { actions.onDismiss(); act() }
    Row(Modifier.bleed(ShellRowBleed).fillMaxWidth()) {
        ContextThing(R.drawable.ic_action_camera, shell.tileCamera, "HermesChatCameraButton", Modifier.weight(1f), leaving(actions.onCamera))
        ContextThing(R.drawable.ic_action_image, shell.tilePhotos, "HermesChatAttachImageButton", Modifier.weight(1f), leaving(actions.onPhotos))
        ContextThing(R.drawable.ic_action_file, words.tileFiles, "HermesChatAttachFileButton", Modifier.weight(1f), leaving(actions.onFiles))
        ContextThing(R.drawable.ic_tab_library, words.tileLibrary, "HermesChatAttachLibraryButton", Modifier.weight(1f)) { onOpen(ContextPage.Library) }
    }
    Column(modifier = Modifier.testTag("HermesChatComposerActions"), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        ShellGroup {
            if (!state.isGroup) ContextRow(shell.contextModel, R.drawable.ic_set_model, "HermesChatModelRow", value = modelInUse(state)) { onOpen(ContextPage.Model) }
            ThinkingRow(level = state.thinkingLevel, onChange = actions.onSetThinking)
            ShellSwitchRow(
                title = words.researchTitle, subtitle = words.researchBody, checked = state.research, onChange = actions.onSetResearch,
                modifier = Modifier.testTag("HermesChatResearchRow"), switchTag = "HermesChatResearchSwitch", contentPadding = ContextRowPadding,
                leading = { ShellRowIcon(R.drawable.ic_action_research) },
            )
            ShellSwitchRow(
                title = words.workUntilDoneTitle, subtitle = words.workUntilDoneBody, checked = state.workUntilDone, onChange = actions.onSetWorkUntilDone,
                modifier = Modifier.testTag("HermesChatWorkUntilDoneRow"), switchTag = "HermesChatWorkUntilDoneSwitch", contentPadding = ContextRowPadding,
                leading = { ShellRowIcon(R.drawable.ic_ui_check) },
            )
            if (!state.isGroup) DesktopModeRow(sessionId = state.conversationId)
        }
        ShellGroup {
            ContextRow(
                words.permissionsTitle, R.drawable.ic_set_shield, "HermesChatPermissionsRow",
                value = permissionLabel(permissionMode, words), valueTag = "HermesChatPermissionsValue",
            ) { onOpen(ContextPage.Permissions) }
            ContextRow(words.agentsTitle, R.drawable.ic_app_people, "HermesChatAgentsRow") { onOpen(ContextPage.Agents) }
            ContextRow(words.teachTitle, R.drawable.ic_action_teach, "HermesChatTeachRow") { onOpen(ContextPage.Teach) }
            if (!state.isGroup && state.skillsActive != null) ContextRow(shell.extra.capTitle, R.drawable.ic_set_bolt, "HermesChatSkillsRow", onClick = leaving(actions.onOpenSkills))
            if (!BuildConfig.HERMES_PLAY_EDITION) ContextRow(shell.contextQuickActions, R.drawable.ic_set_sliders, "HermesChatQuickActionsRow") { onOpen(ContextPage.Quick) }
        }
    }
}

private val ContextRowPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)

/** One line of the first page that opens something, with what it is set to now. */
@Composable
private fun ContextRow(
    title: String,
    @DrawableRes iconRes: Int,
    testTag: String,
    value: String = "",
    valueTag: String = "",
    onClick: () -> Unit,
) = ShellListRow(
    title = title,
    modifier = Modifier.testTag(testTag),
    contentPadding = ContextRowPadding,
    onClick = onClick,
    leading = { ShellRowIcon(iconRes) },
    trailing = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (value.isNotBlank()) Box(Modifier.testTag(valueTag)) { ShellRowValue(value) }
            ShellChevron()
        }
    },
)

/** The model that will answer, by its own short name: "claude-sonnet-4.6" for "anthropic/claude-sonnet-4.6". */
@Composable
private fun modelInUse(state: ChatContextState): String {
    val own = state.agent.provider.isNotBlank()
    val provider = if (own) state.agent.provider else state.globalProvider
    if (provider == FreeModels.PROVIDER) return FreeWords(LocalShellStrings.current.extra.mkLanguage).title
    return (if (own) state.agent.model else state.globalModel).substringAfterLast('/').ifBlank { ProviderPresets.find(provider)?.label.orEmpty() }
}

/** The short name of a permission mode, as the row shows it. */
internal fun permissionLabel(mode: PermissionMode, words: com.mobilefork.hermesagent.ui.i18n.ChatStrings): String = when (mode) {
    PermissionMode.Full -> words.permissionFullTitle
    PermissionMode.Auto -> words.permissionAutoTitle
    PermissionMode.Ask -> words.permissionAskTitle
}

/** Picks how much the agent may change without asking; the choice applies to its very next change. */
@Composable
private fun ContextPermissions(onBack: () -> Unit) {
    val words = LocalChatStrings.current
    val context = LocalContext.current
    val mode by ChangePermissions.mode.collectAsState()
    LaunchedEffect(Unit) { ChangePermissions.load(context) }
    ShellSheetHeader(words.permissionsTitle, note = words.permissionsNote, onBack = onBack, backTag = CONTEXT_BACK)
    ShellGroup(modifier = Modifier.testTag("HermesChatPermissionList")) {
        listOf(PermissionMode.Ask, PermissionMode.Auto, PermissionMode.Full).forEach { option ->
            ShellChoiceRow(
                title = permissionLabel(option, words),
                subtitle = when (option) {
                    PermissionMode.Full -> words.permissionFullBody
                    PermissionMode.Auto -> words.permissionAutoBody
                    PermissionMode.Ask -> words.permissionAskBody
                },
                selected = option == mode,
                onSelect = { ChangePermissions.set(context, option) },
                modifier = Modifier.testTag("HermesChatPermission-${option.key}"),
                selectedTag = "HermesChatPermissionSelected",
                leading = {
                    ShellRowIcon(
                        when (option) {
                            PermissionMode.Full -> R.drawable.ic_set_bolt
                            PermissionMode.Auto -> R.drawable.ic_agent_automation
                            PermissionMode.Ask -> R.drawable.ic_set_shield
                        },
                    )
                },
            )
        }
    }
}

/** How hard the agent should think, from the provider's own default to the most. */
@Composable
private fun ThinkingRow(level: Int, onChange: (Int) -> Unit) {
    val words = LocalChatStrings.current
    Column(modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp).testTag("HermesChatThinkingCard")) {
        ShellListRow(
            title = words.thinkingTitle,
            modifier = Modifier.heightIn(max = 44.dp),
            contentPadding = ContextRowPadding,
            leading = { ShellRowIcon(R.drawable.ic_action_brain) },
        )
        ShellTextTabs(
            options = words.thinkingLevels,
            selectedIndex = level.coerceIn(0, words.thinkingLevels.lastIndex),
            onSelect = onChange,
            // The words start under the row's title.
            modifier = Modifier.padding(start = ShellRowDividerInset - 4.dp, end = ShellRowBleed).testTag("HermesChatThinkingLevels"),
            testTagPrefix = "HermesChatThinking",
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun ContextAgents(
    state: ChatContextState,
    actions: ChatContextActions,
    onBack: () -> Unit,
) {
    val words = LocalChatStrings.current
    // The agents already in the conversation are not offered again.
    val open = remember(state.agents, state.groupMemberIds, state.agent) {
        val inChat = if (state.isGroup) state.groupMemberIds.toSet() else setOf(state.agent.id)
        state.agents.filter { it.id !in inChat }
    }
    var picked by rememberSaveable { mutableStateOf(setOf<String>()) }
    ShellSheetHeader(words.agentsTitle, note = if (open.isEmpty()) "" else words.agentsPick, onBack = onBack, backTag = CONTEXT_BACK)
    if (open.isEmpty()) return ShellEmptyState(R.drawable.ic_app_people, words.agentsNone)
    ShellGroup(modifier = Modifier.testTag("HermesChatAgentList")) {
        open.forEach { agent ->
            val on = agent.id in picked
            ShellListRow(
                title = agent.name,
                subtitle = agent.title,
                modifier = Modifier.testTag("HermesChatInvite-${agent.id}"),
                contentPadding = PaddingValues(start = 16.dp, end = 10.dp, top = 9.dp, bottom = 9.dp),
                onClick = { picked = if (on) picked - agent.id else picked + agent.id },
                leading = { com.mobilefork.hermesagent.ui.agents.AgentAvatar(agent = agent, size = 40.dp) },
                trailing = { Checkbox(checked = on, onCheckedChange = { picked = if (it) picked + agent.id else picked - agent.id }) },
            )
        }
    }
    ShellMainButton(if (state.isGroup) words.agentsAddToGroup else words.agentsStartGroup, Modifier.testTag("HermesChatInviteApply"), enabled = picked.isNotEmpty()) {
        actions.onInviteAgents(picked.toList())
        actions.onDismiss()
    }
}

@Composable
private fun ContextLibrary(
    state: ChatContextState,
    actions: ChatContextActions,
    onBack: () -> Unit,
) {
    val words = LocalChatStrings.current
    ShellSheetHeader(words.libraryPickTitle, onBack = onBack, backTag = CONTEXT_BACK)
    if (state.libraryPicks.isEmpty()) return ShellEmptyState(R.drawable.ic_tab_library, words.libraryEmpty)
    ShellGroup(modifier = Modifier.testTag("HermesChatLibraryList")) {
        state.libraryPicks.take(60).forEach { pick ->
            ShellListRow(
                title = pick.title,
                subtitle = when (pick.kind) {
                    LibraryPickKind.Note -> words.libraryKindNote
                    LibraryPickKind.Document -> words.libraryKindDocument
                    LibraryPickKind.Image -> words.libraryKindImage
                },
                modifier = Modifier.testTag("HermesChatLibraryPick-${pick.id}"),
                contentPadding = ContextRowPadding,
                onClick = {
                    actions.onDismiss()
                    actions.onPickFromLibrary(pick)
                },
                leading = {
                    ShellRowIcon(
                        when (pick.kind) {
                            LibraryPickKind.Note -> R.drawable.ic_tab_note
                            LibraryPickKind.Document -> R.drawable.ic_action_file
                            LibraryPickKind.Image -> R.drawable.ic_action_image
                        },
                    )
                },
            )
        }
    }
}

@Composable
private fun ContextQuickActions(
    state: ChatContextState,
    actions: ChatContextActions,
    onBack: () -> Unit,
) {
    ShellSheetHeader(LocalShellStrings.current.contextQuickActions, onBack = onBack, backTag = CONTEXT_BACK)
    SignalIntelligenceQuickActionGrid(
        enabled = state.quickActionsEnabled,
        onSignalQuickAction = { action ->
            actions.onDismiss()
            actions.onSignalQuickAction(action)
        },
    )
    if (state.showCommandsTip) {
        val strings = LocalHermesStrings.current
        Box(Modifier.padding(horizontal = 4.dp)) {
            QuietMetaText(text = strings.chatCommandsTip(state.isListening), color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

private const val CONTEXT_BACK = "HermesChatContextBack"

/** One thing to send with the message: its icon over its name. */
@Composable
private fun ContextThing(@DrawableRes iconRes: Int, label: String, testTag: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(ShellRowRadius))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 14.dp)
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(painterResource(iconRes), contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(28.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ContextModelPicker(
    state: ChatContextState,
    actions: ChatContextActions,
    title: String,
    onBack: () -> Unit,
) {
    val shell = LocalShellStrings.current
    val glass = LocalHermesGlassTokens.current
    val context = LocalContext.current
    val agent = state.agent
    // Other agents can only use providers the chat client talks to directly, as in the agent editor.
    val providers = remember(agent.isMain) {
        ProviderPresets.defaults.filter {
            (agent.isMain || usesDirectOpenAiCompatibleTransport(it.id)) &&
                (!BuildConfig.HERMES_PLAY_EDITION ||
                    com.mobilefork.hermesagent.play.PlayNetworkPolicy.supportsProvider(it.id))
        }.freeFirst(shell.extra.mkLanguage)
    }
    val ownModel = agent.provider.isNotBlank()
    var provider by rememberSaveable { mutableStateOf(if (ownModel) agent.provider else state.globalProvider) }
    var model by rememberSaveable { mutableStateOf(if (ownModel) agent.model else state.globalModel) }
    var keyReady by remember(provider) { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(provider) {
        keyReady = withContext(Dispatchers.IO) {
            runCatching { FreeModels.ready(context, provider) }.getOrDefault(false)
        }
    }
    val preset = ProviderPresets.find(provider)

    ShellSheetHeader(
        title = title,
        note = if (agent.isMain) shell.contextModelGlobalNote else shell.contextModelAgentNote(agent.name),
        onBack = onBack,
        backTag = CONTEXT_BACK,
    )
    // The names run to the sheet's edges, so one that is cut there says there are more.
    ShellTextTabs(
        options = providers.map { it.label },
        selectedIndex = providers.indexOfFirst { it.id == provider }.coerceAtLeast(0),
        onSelect = {
            val item = providers[it]
            if (item.id != provider) {
                provider = item.id
                model = item.modelHint
            }
        },
        modifier = Modifier.testTag("HermesChatProviderChips"),
        testTagPrefix = "HermesChatProvider_",
        style = MaterialTheme.typography.bodyLarge,
    )
    if (provider == FreeModels.PROVIDER) {
        val free by FreeModels.state.collectAsState()
        Text(
            FreeWords(shell.extra.mkLanguage).automatic(free.lastAnswer?.let { "${it.model} · ${it.service.label}" }),
            style = MaterialTheme.typography.bodyMedium, color = glass.mutedText, modifier = Modifier.padding(horizontal = 4.dp),
        )
    } else {
        OutlinedTextField(
            value = model,
            onValueChange = { model = it },
            modifier = Modifier.fillMaxWidth().testTag("HermesChatModelInput"),
            singleLine = true,
            label = { Text(shell.modelNameField) },
            placeholder = { Text(preset?.modelHint.orEmpty()) },
            trailingIcon = when (keyReady) {
                true -> {
                    {
                        Icon(
                            painter = painterResource(R.drawable.ic_ui_check),
                            contentDescription = shell.modelKeyReady,
                            tint = glass.success,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                else -> null
            },
        )
        val hint = preset?.modelHint.orEmpty()
        if (hint.isNotBlank() && hint != model.trim()) {
            // The provider's suggested model, one tap to use it.
            TextButton(onClick = { model = hint }, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)) {
                Text("${shell.modelSuggested}  ", color = glass.mutedText)
                Text(hint, color = chosenInk(), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    if (keyReady == false) {
        ShellGroup {
            ShellListRow(
                title = shell.modelKeyMissing,
                modifier = Modifier.testTag("HermesChatModelAddKey"),
                contentPadding = ContextRowPadding,
                onClick = {
                    actions.onDismiss()
                    if (provider == FreeModels.PROVIDER) actions.onOpenModels() else actions.onOpenConnectors()
                },
                leading = { ShellRowIcon(R.drawable.ic_ui_lock) },
                trailing = {
                    Text(shell.modelAddKey, style = MaterialTheme.typography.labelLarge, color = chosenInk())
                },
            )
        }
    }
    ShellMainButton(shell.modelUseThis, Modifier.testTag("HermesChatModelApply"), enabled = model.isNotBlank() && provider.isNotBlank()) {
        actions.onPickModel(provider, model.trim())
        actions.onDismiss()
    }
    ShellGroup {
        if (actions.onUseMainModel != null && ownModel) {
            ShellListRow(
                title = shell.modelUseMain,
                modifier = Modifier.testTag("HermesChatModelUseMain"),
                contentPadding = ContextRowPadding,
                onClick = {
                    actions.onUseMainModel.invoke()
                    actions.onDismiss()
                },
                leading = { ShellRowIcon(R.drawable.ic_action_refresh) },
            )
        }
        // The models that run on this phone live on their own page, one tap from here.
        ShellListRow(
            title = LocalChatStrings.current.modelsTitle,
            modifier = Modifier.testTag("HermesChatLocalModelsRow"),
            contentPadding = ContextRowPadding,
            onClick = {
                actions.onDismiss()
                actions.onOpenModels()
            },
            leading = { ShellRowIcon(R.drawable.ic_set_model) },
            trailing = { ShellChevron() },
        )
    }
}

/**
 * Picks the voice that reads replies and the speech model that hears the person: the phone's own, an
 * online voice with a key, or voices and models downloaded to this phone. It lives in Settings, under Models.
 */
@Composable
internal fun VoiceSettingsContent(onSaved: () -> Unit = {}) {
    val words = LocalChatStrings.current
    val context = LocalContext.current
    val settings = remember { VoiceSettings(context) }
    var provider by rememberSaveable { mutableStateOf(settings.provider) }
    var key by rememberSaveable { mutableStateOf("") }
    var voice by rememberSaveable { mutableStateOf(settings.elevenLabsVoiceId) }
    val hasKey = remember { settings.elevenLabsKey.isNotBlank() }
    Text(words.voiceNote, style = MaterialTheme.typography.bodyMedium, color = LocalHermesGlassTokens.current.mutedText)
    if (!BuildConfig.HERMES_PLAY_EDITION) LocalSpeechCard(settings)
    ShellTextTabs(
        options = if (BuildConfig.HERMES_PLAY_EDITION) {
            listOf(words.voiceSystem, "ElevenLabs")
        } else {
            listOf(words.voiceSystem, "ElevenLabs", "On this phone")
        },
        selectedIndex = when (provider) {
            VoiceSettings.ELEVENLABS -> 1
            VoiceSettings.LOCAL -> 2
            else -> 0
        },
        onSelect = {
            provider = when (it) {
                1 -> VoiceSettings.ELEVENLABS
                2 -> VoiceSettings.LOCAL
                else -> VoiceSettings.SYSTEM
            }
            settings.provider = provider
        },
        testTagPrefix = "HermesVoiceProvider",
    )
    if (provider == VoiceSettings.LOCAL && !BuildConfig.HERMES_PLAY_EDITION) {
        VoiceModelsCard(settings)
    }
    if (provider == VoiceSettings.ELEVENLABS) {
        OutlinedTextField(
            value = key,
            onValueChange = { key = it },
            modifier = Modifier.fillMaxWidth().testTag("HermesVoiceKey"),
            singleLine = true,
            label = { Text(if (hasKey) words.voiceKeySaved else "API key") },
        )
        OutlinedTextField(
            value = voice,
            onValueChange = { voice = it },
            modifier = Modifier.fillMaxWidth().testTag("HermesVoiceId"),
            singleLine = true,
            label = { Text(words.voiceId) },
        )
        Button(
            onClick = {
                if (key.isNotBlank()) settings.elevenLabsKey = key
                settings.elevenLabsVoiceId = voice
                onSaved()
            },
            modifier = Modifier.fillMaxWidth().testTag("HermesVoiceSave"),
        ) { Text(words.voiceSave) }
    }
}

/** Download, switch and remove for the speech model that runs on this phone. */
@Composable
private fun LocalSpeechCard(settings: VoiceSettings) {
    val words = LocalChatStrings.current
    val glass = LocalHermesGlassTokens.current
    val context = LocalContext.current
    val status by com.mobilefork.hermesagent.voice.LocalSpeechModelStore.status.collectAsState()
    var useLocal by rememberSaveable { mutableStateOf(settings.useLocalRecognition) }
    LaunchedEffect(Unit) { com.mobilefork.hermesagent.voice.LocalSpeechModelStore.refresh(context) }
    val phase = status.phase
    ShellGroupCard(modifier = Modifier.testTag("HermesLocalSpeechCard")) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(words.localSpeechTitle, style = MaterialTheme.typography.titleMedium)
            Text(words.localSpeechNote, style = MaterialTheme.typography.bodySmall, color = glass.mutedText)
            when (phase) {
                com.mobilefork.hermesagent.voice.SpeechModelPhase.Ready -> {
                    Text(words.localSpeechReady, style = MaterialTheme.typography.bodyMedium, color = glass.success)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(words.localSpeechUse, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = useLocal,
                            onCheckedChange = {
                                useLocal = it
                                settings.useLocalRecognition = it
                            },
                            modifier = Modifier.testTag("HermesLocalSpeechSwitch"),
                        )
                    }
                    TextButton(
                        onClick = { com.mobilefork.hermesagent.voice.LocalSpeechModelStore.remove(context) },
                        modifier = Modifier.testTag("HermesLocalSpeechRemove"),
                    ) { Text(words.localSpeechRemove) }
                }
                com.mobilefork.hermesagent.voice.SpeechModelPhase.Downloading -> {
                    LinearProgressIndicator(
                        progress = { status.progress / 100f },
                        modifier = Modifier.fillMaxWidth().testTag("HermesLocalSpeechProgress"),
                    )
                    Text("${status.progress}%", style = MaterialTheme.typography.bodySmall, color = glass.mutedText)
                    TextButton(
                        onClick = { com.mobilefork.hermesagent.voice.LocalSpeechModelStore.cancel() },
                        modifier = Modifier.testTag("HermesLocalSpeechCancel"),
                    ) { Text(words.localSpeechCancel) }
                }
                else -> {
                    if (phase == com.mobilefork.hermesagent.voice.SpeechModelPhase.Error && status.message.isNotBlank()) {
                        Text(status.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    Text(
                        words.localSpeechSize.format(com.mobilefork.hermesagent.voice.LocalSpeechModelStore.sizeMegabytes),
                        style = MaterialTheme.typography.bodySmall,
                        color = glass.mutedText,
                    )
                    Button(
                        onClick = { com.mobilefork.hermesagent.voice.LocalSpeechModelStore.download(context) },
                        modifier = Modifier.fillMaxWidth().testTag("HermesLocalSpeechDownload"),
                    ) { Text(words.localSpeechDownload) }
                }
            }
            Text(com.mobilefork.hermesagent.voice.LocalSpeechModelStore.CREDIT, style = MaterialTheme.typography.labelSmall, color = glass.mutedText)
        }
    }
}

/** Turns this conversation to the linked desktop's agent, or back to the one on the phone. Hidden with no desktop linked. */
@Composable
private fun DesktopModeRow(sessionId: String) {
    val context = LocalContext.current
    val words = LocalChatStrings.current
    val store = remember { com.mobilefork.hermesagent.desktop.DesktopLinkStore(context) }
    val link = remember { store.link() }
    if (sessionId.isBlank() || link == null) return
    var onDesktop by remember(sessionId) {
        mutableStateOf(store.modeOf(sessionId) == com.mobilefork.hermesagent.desktop.ConversationMode.Desktop)
    }
    ShellSwitchRow(
        title = words.desktopModeTitle,
        subtitle = if (onDesktop) link.name.ifBlank { link.url } else words.desktopModeLocal,
        checked = onDesktop,
        onChange = {
            onDesktop = it
            store.setMode(
                sessionId,
                if (it) com.mobilefork.hermesagent.desktop.ConversationMode.Desktop else com.mobilefork.hermesagent.desktop.ConversationMode.Local,
            )
        },
        modifier = Modifier.testTag("HermesChatDesktopRow"),
        switchTag = "HermesChatDesktopSwitch",
        contentPadding = ContextRowPadding,
        leading = { ShellRowIcon(R.drawable.ic_agent_monitor) },
    )
}

/** Two ways to teach the agent something: talk it through, or do it once in a browser. */
@Composable
private fun ContextTeach(actions: ChatContextActions, onBack: () -> Unit) {
    val words = LocalChatStrings.current
    ShellSheetHeader(words.teachTitle, note = words.teachNote, onBack = onBack, backTag = CONTEXT_BACK)
    ShellGroup(modifier = Modifier.testTag("HermesChatTeachList")) {
        ShellListRow(
            title = words.teachTalkTitle,
            subtitle = words.teachTalkBody,
            modifier = Modifier.testTag("HermesChatTeachTalk"),
            onClick = {
                actions.onDismiss()
                actions.onTeachByTalking()
            },
            leading = { ShellRowIcon(R.drawable.ic_tab_chat) },
            trailing = { ShellChevron() },
        )
        ShellListRow(
            title = words.teachRecordTitle,
            subtitle = words.teachRecordBody,
            modifier = Modifier.testTag("HermesChatTeachRecord"),
            onClick = {
                actions.onDismiss()
                actions.onTeachInBrowser()
            },
            leading = { ShellRowIcon(R.drawable.ic_set_globe) },
            trailing = { ShellChevron() },
        )
    }
}
