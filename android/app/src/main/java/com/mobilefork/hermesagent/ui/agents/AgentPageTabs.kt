package com.mobilefork.hermesagent.ui.agents

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.approval.ChangeApprovalCard
import com.mobilefork.hermesagent.approval.ChangeApprovalCenter
import com.mobilefork.hermesagent.automations.Automations
import com.mobilefork.hermesagent.automations.starterFlow
import com.mobilefork.hermesagent.data.AgentProfile
import com.mobilefork.hermesagent.data.AppSettingsStore
import com.mobilefork.hermesagent.ui.automations.AutomationRow
import com.mobilefork.hermesagent.ui.automations.AutomationTarget
import com.mobilefork.hermesagent.ui.automations.PillButton
import com.mobilefork.hermesagent.ui.automations.rememberAutomationItems
import com.mobilefork.hermesagent.ui.i18n.AutomationWords
import com.mobilefork.hermesagent.ui.i18n.LocalAgentHubStrings
import com.mobilefork.hermesagent.ui.i18n.LocalAutomationWords
import com.mobilefork.hermesagent.ui.i18n.LocalShellStrings
import com.mobilefork.hermesagent.ui.shell.ShellGroupCard
import com.mobilefork.hermesagent.ui.shell.ShellListRow
import com.mobilefork.hermesagent.ui.shell.ShellPageMargin
import com.mobilefork.hermesagent.ui.shell.ShellRowDivider
import com.mobilefork.hermesagent.ui.shell.ShellSectionLabel
import com.mobilefork.hermesagent.ui.shell.ShellTextTabs
import com.mobilefork.hermesagent.ui.shell.shellBottomClearance
import com.mobilefork.hermesagent.ui.theme.AlertDialog
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.TextButton
import kotlinx.coroutines.delay

/** Everything the agent wants to change and is waiting about, then what was already answered. */
@Composable
internal fun AgentApprovalsTab() {
    val words = LocalAgentHubStrings.current
    val pending by ChangeApprovalCenter.pending.collectAsState()
    val answered by ChangeApprovalCenter.answered.collectAsState()
    if (pending.isEmpty() && answered.isEmpty()) {
        AgentPageEmpty(words.tabApprovals, words.approvalsEmpty, Modifier.testTag("HermesApprovalsEmpty"))
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("HermesApprovalsList"),
        contentPadding = PaddingValues(start = ShellPageMargin, end = ShellPageMargin, top = 6.dp, bottom = shellBottomClearance() + 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(pending, key = { it.id }) { change ->
            ChangeApprovalCard(
                change = change,
                waitingAfter = 0,
                onAccept = { edits -> ChangeApprovalCenter.accept(change.id, edits) },
                onReject = { ChangeApprovalCenter.reject(change.id) },
            )
        }
        if (answered.isNotEmpty()) {
            item(key = "answered") {
                Column {
                    ShellSectionLabel(words.approvalsAnswered)
                    ShellGroupCard(modifier = Modifier.padding(top = 8.dp)) {
                        answered.forEachIndexed { index, change ->
                            if (index > 0) ShellRowDivider(startInset = 16.dp)
                            ShellListRow(
                                title = change.title,
                                subtitle = listOf(
                                    change.target,
                                    DateUtils.formatDateTime(LocalContext.current, change.atEpochMs, DateUtils.FORMAT_SHOW_TIME),
                                ).filter { it.isNotBlank() }.joinToString(" · "),
                                trailing = { AnswerMark(change.accepted) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AnswerMark(accepted: Boolean) {
    val words = LocalAgentHubStrings.current
    val color = if (accepted) LocalHermesGlassTokens.current.success else MaterialTheme.colorScheme.error
    Box(
        modifier = Modifier
            .size(26.dp)
            .background(color.copy(alpha = 0.14f), CircleShape)
            .semantics { contentDescription = if (accepted) words.approvalAccepted else words.approvalRejected },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(if (accepted) R.drawable.ic_ui_check else R.drawable.ic_action_close),
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(14.dp),
        )
    }
}

/** This agent's routines and the workflows it works in; each opens on the Automations page, where new ones are made too. */
@Composable
internal fun AgentAutomationsTab(agent: AgentProfile, onOpen: (target: String) -> Unit) {
    val context = LocalContext.current
    val languageTag = remember { AppSettingsStore(context).load().languageTag }
    val words = remember(languageTag) { AutomationWords(languageTag) }
    var part by rememberSaveable { mutableIntStateOf(0) }
    val items = rememberAutomationItems(words).filter { it.routine == (part == 0) && agent.id in it.agentIds }.sortedByDescending { it.recency }
    fun new() {
        if (part == 0) onOpen(AutomationTarget.newRoutine(if (agent.isMain) "" else agent.id))
        else onOpen(AutomationTarget.workflow(Automations.createWorkflow(context, starterFlow(words.newWorkflow, agent = if (agent.isMain) "" else agent.name)).id))
    }
    CompositionLocalProvider(LocalAutomationWords provides words) {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = ShellPageMargin)) {
            ShellTextTabs(
                options = listOf(words.routines, words.workflows),
                selectedIndex = part,
                onSelect = { part = it },
                modifier = Modifier.padding(vertical = 6.dp),
                testTagPrefix = "HermesAutomationsTab",
            )
            Row(modifier = Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton(if (part == 0) words.newRoutine else words.newWorkflow, ::new, "HermesAgentNewAutomation", Icons.Outlined.Add, tone = MaterialTheme.colorScheme.primary, filled = true)
                PillButton(words.openAll, { onOpen(AutomationTarget.HOME) }, "HermesAgentAllAutomations")
            }
            if (items.isEmpty()) {
                AgentPageEmpty(if (part == 0) words.agentRoutinesEmpty else words.agentWorkflowsEmpty, if (part == 0) words.routineHint else words.fullWorkflowHint)
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = shellBottomClearance() + 8.dp)) {
                    item {
                        ShellGroupCard {
                            items.forEachIndexed { index, item ->
                                if (index > 0) ShellRowDivider(startInset = 64.dp)
                                AutomationRow(item, onOpen = { onOpen(item.key) })
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The agent's name, role, description, instructions and model: the same form the editor sheet shows. */
@Composable
internal fun AgentSetupTab(agent: AgentProfile, viewModel: AgentsViewModel, onOpenModels: () -> Unit) {
    val shell = LocalShellStrings.current
    var draft by rememberSaveable(agent.id, stateSaver = AgentDraftSaver) {
        mutableStateOf(if (agent.isMain) agent.toDraft().copy(persona = viewModel.mainPersona()) else agent.toDraft())
    }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var errorText by rememberSaveable { mutableStateOf("") }
    var saved by remember { mutableStateOf(false) }
    // The picture and the name can change above the form while it is open; saving must not undo that.
    LaunchedEffect(agent.name) { draft = draft.copy(name = agent.name) }
    LaunchedEffect(saved) {
        if (saved) {
            delay(2_000)
            saved = false
        }
    }
    AgentEditorForm(
        draft = draft,
        isMain = agent.isMain,
        isNew = false,
        showAvatar = false,
        bottomClearance = shellBottomClearance() + 8.dp,
        savedNow = saved,
        nameAvailable = viewModel.isNameAvailable(draft.name, draft.id),
        mainModelLine = if (agent.isMain) viewModel.mainModelLine() else "",
        onOpenModels = onOpenModels,
        errorText = errorText,
        onChange = { draft = it; saved = false },
        onChangeAvatar = {},
        onDelete = { confirmDelete = true },
        onSave = {
            errorText = ""
            val result = if (agent.isMain) {
                viewModel.saveMainPersona(draft.persona)
                    .mapCatching { viewModel.saveMainProfile(draft.name, draft.title, draft.description).getOrThrow() }
            } else {
                viewModel.save(draft.toProfile().copy(avatarPath = agent.avatarPath)).map { }
            }
            result.onSuccess { saved = true }.onFailure { errorText = shell.agentSaveFailed }
        },
    )
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(shell.deleteAgent) },
            text = { Text(shell.deleteAgentConfirm(agent.name)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        viewModel.delete(agent.id).onFailure { errorText = shell.agentSaveFailed }
                    },
                    modifier = Modifier.testTag("AgentDeleteConfirm"),
                ) { Text(shell.delete, color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(shell.cancel) } },
        )
    }
}
