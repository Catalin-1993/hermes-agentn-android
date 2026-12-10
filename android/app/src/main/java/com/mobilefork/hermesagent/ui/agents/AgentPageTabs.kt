package com.mobilefork.hermesagent.ui.agents

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.mobilefork.hermesagent.data.AgentProfile
import com.mobilefork.hermesagent.ui.i18n.LocalAgentHubStrings
import com.mobilefork.hermesagent.ui.i18n.LocalShellStrings
import com.mobilefork.hermesagent.ui.shell.ShellGroupCard
import com.mobilefork.hermesagent.ui.shell.ShellListRow
import com.mobilefork.hermesagent.ui.shell.ShellPageMargin
import com.mobilefork.hermesagent.ui.shell.ShellRowDivider
import com.mobilefork.hermesagent.ui.shell.ShellSectionLabel
import com.mobilefork.hermesagent.ui.shell.ShellSegmentedTabs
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
        contentPadding = PaddingValues(start = ShellPageMargin, end = ShellPageMargin, top = 6.dp, bottom = 24.dp),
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

/** Routines and workflows have their places; what goes in them is built later. */
@Composable
internal fun AgentAutomationsTab() {
    val words = LocalAgentHubStrings.current
    var part by rememberSaveable { mutableIntStateOf(0) }
    Column(modifier = Modifier.fillMaxSize()) {
        ShellSegmentedTabs(
            options = listOf(words.automationsRoutines, words.automationsWorkflows),
            selectedIndex = part,
            onSelect = { part = it },
            modifier = Modifier.padding(horizontal = ShellPageMargin, vertical = 6.dp),
            testTagPrefix = "HermesAutomationsTab",
        )
        AgentPageEmpty(if (part == 0) words.automationsRoutinesEmpty else words.automationsWorkflowsEmpty, words.automationsSoon)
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
