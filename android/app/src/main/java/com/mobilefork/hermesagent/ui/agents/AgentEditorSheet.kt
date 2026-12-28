package com.mobilefork.hermesagent.ui.agents

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.data.AgentProfile
import com.mobilefork.hermesagent.data.ProviderPresets
import com.mobilefork.hermesagent.ui.chat.freeFirst
import com.mobilefork.hermesagent.ui.chat.usesDirectOpenAiCompatibleTransport
import com.mobilefork.hermesagent.ui.i18n.LocalShellStrings
import com.mobilefork.hermesagent.ui.settings.SettingsDisclosure
import com.mobilefork.hermesagent.ui.shell.ShellActionRow
import com.mobilefork.hermesagent.ui.shell.ShellChevron
import com.mobilefork.hermesagent.ui.shell.ShellConfirm
import com.mobilefork.hermesagent.ui.shell.ShellGroup
import com.mobilefork.hermesagent.ui.shell.ShellGroupCard
import com.mobilefork.hermesagent.ui.shell.ShellListRow
import com.mobilefork.hermesagent.ui.shell.ShellMainButton
import com.mobilefork.hermesagent.ui.shell.ShellNotice
import com.mobilefork.hermesagent.ui.shell.ShellPageMargin
import com.mobilefork.hermesagent.ui.shell.ShellRowDivider
import com.mobilefork.hermesagent.ui.shell.ShellSheetBody
import com.mobilefork.hermesagent.ui.shell.ShellSheetHeader
import com.mobilefork.hermesagent.ui.shell.ShellSwitchRow
import com.mobilefork.hermesagent.ui.theme.DropdownMenu
import com.mobilefork.hermesagent.ui.theme.ModalBottomSheet
import com.mobilefork.hermesagent.ui.theme.OutlinedTextField
import com.mobilefork.hermesagent.ui.theme.TonalButton
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The fields the editor edits, separate from saving so the form can be shown on its own. */
internal data class AgentDraft(
    val id: String,
    val name: String = "",
    val title: String = "",
    val description: String = "",
    val persona: String = "",
    val provider: String = "",
    val model: String = "",
    val toolsEnabled: Boolean = true,
    val avatarPath: String = "",
    val createdAtEpochMs: Long = 0L,
) {
    fun toProfile() = AgentProfile(
        id = id,
        name = name,
        title = title,
        description = description,
        persona = persona,
        provider = provider,
        model = model,
        toolsEnabled = toolsEnabled,
        avatarPath = avatarPath,
        createdAtEpochMs = createdAtEpochMs,
    )
}

internal fun AgentProfile.toDraft() = AgentDraft(
    id, name, title, description, persona, provider, model, toolsEnabled, avatarPath, createdAtEpochMs,
)

/** [agentId] blank creates a new agent; the main agent edits only its instructions. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AgentEditorSheet(
    agentId: String,
    viewModel: AgentsViewModel,
    onDismiss: () -> Unit,
    onSaved: (AgentProfile, Boolean) -> Unit,
    /** Opens the app's model settings; the main agent's model is chosen there. */
    onOpenModels: (() -> Unit)? = null,
) {
    val isNew = agentId.isBlank()
    val isMain = agentId == AgentProfile.MAIN_ID
    val original = remember(agentId) { viewModel.agents.value.firstOrNull { it.id == agentId } }
    val newId = rememberSaveable(agentId) { UUID.randomUUID().toString() }
    // Saved, so rotation or the system reclaiming the app behind the photo picker loses nothing.
    var draft by rememberSaveable(agentId, stateSaver = AgentDraftSaver) {
        mutableStateOf(
            when {
                isMain -> (original ?: AgentProfile.Main).toDraft().copy(persona = viewModel.mainPersona())
                original != null -> original.toDraft()
                else -> AgentDraft(id = newId)
            },
        )
    }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var errorText by rememberSaveable { mutableStateOf("") }
    var importingPhoto by remember { mutableStateOf(false) }
    var choosingAvatar by rememberSaveable { mutableStateOf(false) }
    val sheetOpen = remember { booleanArrayOf(true) }
    DisposableEffect(Unit) { onDispose { sheetOpen[0] = false } }
    val shell = LocalShellStrings.current
    fun discardUnsavedPhoto(path: String) {
        if (path != original?.avatarPath) viewModel.discardAvatar(path)
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            importingPhoto = true
            errorText = ""
            viewModel.importAvatar(draft.id, uri) { path ->
                importingPhoto = false
                when {
                    path == null -> errorText = shell.agentPhotoFailed
                    // The sheet closed while the picture was being prepared.
                    !sheetOpen[0] -> viewModel.discardAvatar(path)
                    else -> {
                        discardUnsavedPhoto(draft.avatarPath)
                        draft = draft.copy(avatarPath = path)
                    }
                }
            }
        }
    }
    val close = {
        // A picture picked here and not saved must not stay behind in app storage.
        discardUnsavedPhoto(draft.avatarPath)
        onDismiss()
    }
    ModalBottomSheet(onDismissRequest = close) {
        AgentEditorForm(
            draft = draft,
            isMain = isMain,
            isNew = isNew,
            nameAvailable = viewModel.isNameAvailable(draft.name, draft.id),
            saveEnabled = !importingPhoto,
            mainModelLine = if (isMain) viewModel.mainModelLine() else "",
            onOpenModels = onOpenModels?.let { open -> { close(); open() } },
            errorText = errorText,
            onChange = { draft = it },
            onChangeAvatar = { choosingAvatar = true },
            onDelete = { confirmDelete = true },
            onSave = {
                errorText = ""
                if (isMain) {
                    viewModel.saveMainPersona(draft.persona)
                        .mapCatching { viewModel.saveMainProfile(draft.name, draft.title, draft.description).getOrThrow() }
                        .mapCatching { viewModel.saveMainAvatar(draft.avatarPath).getOrThrow() }
                        .onSuccess {
                            original?.avatarPath?.takeIf { it != draft.avatarPath }?.let(viewModel::discardAvatar)
                            onDismiss()
                        }
                        .onFailure { errorText = shell.agentSaveFailed }
                } else {
                    viewModel.save(draft.toProfile())
                        .onSuccess { saved ->
                            original?.avatarPath?.takeIf { it != saved.avatarPath }?.let(viewModel::discardAvatar)
                            onSaved(saved, isNew)
                        }
                        .onFailure { errorText = shell.agentSaveFailed }
                }
            },
        )
    }
    if (choosingAvatar) {
        AvatarPickerSheet(
            agent = draft.toProfile(),
            onChoose = { avatar ->
                discardUnsavedPhoto(draft.avatarPath)
                draft = draft.copy(avatarPath = avatar)
            },
            onPickPhoto = { picker.launch(arrayOf("image/*")) },
            onDismiss = { choosingAvatar = false },
        )
    }
    if (confirmDelete) {
        ShellConfirm(
            shell.deleteAgent, shell.delete,
            onConfirm = {
                confirmDelete = false
                viewModel.delete(draft.id)
                    .onSuccess {
                        discardUnsavedPhoto(draft.avatarPath)
                        onDismiss()
                    }
                    .onFailure { errorText = shell.agentSaveFailed }
            },
            onDismiss = { confirmDelete = false }, text = shell.deleteAgentConfirm(draft.name), destructive = true, confirmTag = "AgentDeleteConfirm",
        )
    }
}

internal val AgentDraftSaver = listSaver<AgentDraft, Any>(
    save = {
        listOf(
            it.id, it.name, it.title, it.description, it.persona, it.provider, it.model,
            it.toolsEnabled, it.avatarPath, it.createdAtEpochMs,
        )
    },
    restore = {
        AgentDraft(
            id = it[0] as String,
            name = it[1] as String,
            title = it[2] as String,
            description = it[3] as String,
            persona = it[4] as String,
            provider = it[5] as String,
            model = it[6] as String,
            toolsEnabled = it[7] as Boolean,
            avatarPath = it[8] as String,
            createdAtEpochMs = it[9] as Long,
        )
    },
)

@Composable
internal fun AgentEditorForm(
    draft: AgentDraft,
    isMain: Boolean,
    isNew: Boolean,
    nameAvailable: Boolean,
    saveEnabled: Boolean = true,
    errorText: String = "",
    /** The main agent's provider and model as the app has them, shown read-only. */
    mainModelLine: String = "",
    onOpenModels: (() -> Unit)? = null,
    onChange: (AgentDraft) -> Unit,
    onChangeAvatar: () -> Unit,
    onDelete: () -> Unit,
    onSave: () -> Unit,
    /** False on the agent's own page, where the picture is already above the form. */
    showAvatar: Boolean = true,
    /** The form stays open after saving on the agent's page, so the button says it was done. */
    savedNow: Boolean = false,
    /** What the form leaves free at its end. */
    bottomClearance: Dp = 28.dp,
) {
    val shell = LocalShellStrings.current
    val nameTaken = !nameAvailable && draft.name.isNotBlank()
    val saveButton: @Composable ColumnScope.() -> Unit = {
        ShellMainButton(
            if (isNew) shell.agentCreate else shell.save,
            Modifier.testTag("AgentSave"),
            enabled = saveEnabled && draft.name.isNotBlank() && nameAvailable,
            done = savedNow,
            onClick = onSave,
        )
    }
    val fields: @Composable ColumnScope.() -> Unit = {
        if (showAvatar) Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AgentAvatar(
                agent = draft.toProfile(),
                size = 88.dp,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClickLabel = shell.extra.avatarChange, onClick = onChangeAvatar)
                    .testTag("AgentAvatarButton"),
            )
            TonalButton(onClick = onChangeAvatar, modifier = Modifier.testTag("AgentChangeAvatar")) { Text(shell.extra.avatarChange) }
        }
        OutlinedTextField(
            value = draft.name,
            onValueChange = { onChange(draft.copy(name = it.take(AgentProfile.MAX_NAME_CHARS))) },
            modifier = Modifier.fillMaxWidth().testTag("AgentNameInput"),
            singleLine = true,
            label = { Text(shell.agentNameField) },
            isError = nameTaken,
            supportingText = if (nameTaken) ({ Text(shell.agentNameTaken) }) else null,
        )
        OutlinedTextField(
            value = draft.title,
            onValueChange = { onChange(draft.copy(title = it.take(AgentProfile.MAX_TITLE_CHARS))) },
            modifier = Modifier.fillMaxWidth().testTag("AgentTitleInput"),
            singleLine = true,
            label = { Text(shell.agentRoleField) },
        )
        OutlinedTextField(
            value = draft.description,
            onValueChange = { onChange(draft.copy(description = it.take(AgentProfile.MAX_DESCRIPTION_CHARS))) },
            modifier = Modifier.fillMaxWidth().testTag("AgentDescriptionInput"),
            minLines = 2,
            maxLines = 3,
            label = { Text(shell.agentDescriptionField) },
        )
        OutlinedTextField(
            value = draft.persona,
            onValueChange = {
                onChange(draft.copy(persona = if (isMain) it else it.take(AgentProfile.MAX_PERSONA_CHARS)))
            },
            modifier = Modifier.fillMaxWidth().testTag("AgentPersonaInput"),
            minLines = 3,
            maxLines = 8,
            label = { Text(shell.agentInstructionsField) },
            supportingText = if (isMain) null else {
                { Text("${draft.persona.length} / ${AgentProfile.MAX_PERSONA_CHARS}") }
            },
        )
        SettingsDisclosure(
            "AgentAdvancedToggle",
            shell.agentAdvanced,
            if (isMain) mainModelLine else ProviderPresets.find(draft.provider)?.label ?: shell.agentSameAsMain,
            initiallyExpanded = draft.provider.isNotBlank() || draft.toolsEnabled,
        ) {
            ShellGroupCard {
                if (isMain) MainAdvancedFields(modelLine = mainModelLine, onOpenModels = onOpenModels)
                else AgentAdvancedFields(draft = draft, onChange = onChange)
            }
        }
        if (errorText.isNotBlank()) ShellNotice(errorText, Modifier.testTag("AgentEditorError"), tone = MaterialTheme.colorScheme.error)
        if (!isMain && !isNew) {
            ShellGroup { ShellActionRow(shell.deleteAgent, R.drawable.ic_action_trash, Modifier.testTag("AgentDelete"), destructive = true, onClick = onDelete) }
        }
    }
    if (showAvatar) {
        ShellSheetBody("AgentEditor", footer = saveButton) {
            ShellSheetHeader(if (isNew) shell.newAgent else draft.name)
            fields()
        }
        return
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = ShellPageMargin)
            .padding(bottom = bottomClearance)
            .testTag("AgentEditor"),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        fields()
        saveButton()
    }
}

/** The main agent's model and tools: it follows the app's settings, so they are shown here and changed there. */
@Composable
private fun MainAdvancedFields(modelLine: String, onOpenModels: (() -> Unit)?) {
    val shell = LocalShellStrings.current
    ShellListRow(
        title = shell.agentModelField,
        subtitle = modelLine,
        modifier = Modifier.testTag("AgentMainModelRow"),
        onClick = onOpenModels,
        trailing = if (onOpenModels != null) ({ ShellChevron() }) else null,
    )
    ShellRowDivider(startInset = 16.dp)
    // The main agent always has the phone's tools.
    ShellSwitchRow(shell.agentToolsTitle, checked = true, onChange = {}, subtitle = shell.agentToolsBody, enabled = false, switchTag = "AgentMainToolsSwitch")
}

@Composable
private fun AgentAdvancedFields(
    draft: AgentDraft,
    onChange: (AgentDraft) -> Unit,
) {
    val shell = LocalShellStrings.current
    val context = LocalContext.current
    val providers = remember {
        ProviderPresets.defaults.filter { usesDirectOpenAiCompatibleTransport(it.id) }.freeFirst(shell.extra.mkLanguage)
    }
    val selected = providers.firstOrNull { it.id == draft.provider }
    var menuOpen by remember { mutableStateOf(false) }
    // Reading the encrypted key store is slow and can fail, so it stays off the main thread.
    var keyMissing by remember(draft.provider) { mutableStateOf(false) }
    LaunchedEffect(draft.provider) {
        if (draft.provider.isBlank()) return@LaunchedEffect
        keyMissing = withContext(Dispatchers.IO) {
            runCatching { !com.mobilefork.hermesagent.freemodels.FreeModels.ready(context, draft.provider) }.getOrDefault(false)
        }
    }
    Box {
        ShellListRow(
            title = shell.agentProviderField,
            subtitle = selected?.label ?: shell.agentSameAsMain,
            modifier = Modifier.testTag("AgentProviderPicker"),
            onClick = { menuOpen = true },
            trailing = { ShellChevron() },
        )
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(
                text = { Text(shell.agentSameAsMain) },
                onClick = {
                    menuOpen = false
                    // Back on the app's own route the app's tools come back with it.
                    onChange(draft.copy(provider = "", model = "", toolsEnabled = true))
                },
            )
            providers.forEach { provider ->
                DropdownMenuItem(
                    text = { Text(provider.label) },
                    onClick = {
                        menuOpen = false
                        onChange(draft.copy(provider = provider.id, model = provider.modelHint, toolsEnabled = false))
                    },
                )
            }
        }
    }
    if (keyMissing && selected != null) {
        Text(
            shell.agentKeyMissing(selected.label),
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
    if (draft.provider.isNotBlank() && draft.provider != com.mobilefork.hermesagent.freemodels.FreeModels.PROVIDER) {
        OutlinedTextField(
            value = draft.model,
            onValueChange = { onChange(draft.copy(model = it)) },
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp).testTag("AgentModelInput"),
            singleLine = true,
            label = { Text(shell.agentModelField) },
        )
    }
    ShellRowDivider(startInset = 16.dp)
    ShellSwitchRow(
        shell.agentToolsTitle,
        checked = draft.toolsEnabled && draft.provider.isBlank(),
        onChange = { onChange(draft.copy(toolsEnabled = it)) },
        subtitle = if (draft.provider.isNotBlank()) shell.agentToolsPinnedNote else shell.agentToolsBody,
        enabled = draft.provider.isBlank(),
        switchTag = "AgentToolsSwitch",
    )
}
