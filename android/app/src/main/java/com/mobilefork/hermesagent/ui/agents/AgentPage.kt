package com.mobilefork.hermesagent.ui.agents

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.approval.ChangeApprovalCenter
import com.mobilefork.hermesagent.data.AgentProfile
import com.mobilefork.hermesagent.ui.i18n.AgentHubStrings
import com.mobilefork.hermesagent.ui.i18n.LocalAgentHubStrings
import com.mobilefork.hermesagent.ui.i18n.LocalShellStrings
import com.mobilefork.hermesagent.ui.shell.ShellBottomClearance
import com.mobilefork.hermesagent.ui.shell.ShellEntryArea
import com.mobilefork.hermesagent.ui.shell.ShellEntryField
import com.mobilefork.hermesagent.ui.shell.ShellEntrySheet
import com.mobilefork.hermesagent.ui.shell.ShellMainButton
import com.mobilefork.hermesagent.ui.shell.ShellPageMargin
import com.mobilefork.hermesagent.ui.shell.ShellRoundButton
import com.mobilefork.hermesagent.ui.shell.ShellTabContent
import com.mobilefork.hermesagent.ui.theme.Button
import com.mobilefork.hermesagent.ui.theme.DropdownMenu
import com.mobilefork.hermesagent.ui.theme.HermesBackdrop
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens

/** The parts of the agent's page, in the order of its bar. */
enum class AgentPageTab(@DrawableRes val iconRes: Int, val title: (AgentHubStrings) -> String) {
    Approvals(R.drawable.ic_set_shield, AgentHubStrings::tabApprovals),
    Browser(R.drawable.ic_agent_monitor, AgentHubStrings::tabBrowser),
    Automations(R.drawable.ic_agent_automation, AgentHubStrings::tabAutomations),
    Setup(R.drawable.ic_agent_fingerprint, AgentHubStrings::tabSetup),
}

/**
 * The agent's own page, opened by a tap on its picture: the picture and name on top, then a bar with
 * approvals, the browser, automations and the agent's set-up.
 */
@Composable
internal fun AgentPage(
    agentId: String,
    viewModel: AgentsViewModel,
    working: Boolean,
    tab: AgentPageTab,
    onTabChange: (AgentPageTab) -> Unit,
    onTakeBrowserControl: () -> Unit,
    onOpenModels: () -> Unit,
    onOpenAutomation: (target: String) -> Unit,
    onClose: () -> Unit,
) {
    val agents by viewModel.agents.collectAsState()
    val agent = agents.firstOrNull { it.id == agentId }
    if (agent == null) {
        // The agent was deleted from its set-up page.
        LaunchedEffect(Unit) { onClose() }
        return
    }
    BackHandler(onBack = onClose)
    val words = LocalAgentHubStrings.current
    val context = LocalContext.current
    HermesBackdrop(modifier = Modifier.fillMaxSize().testTag("HermesAgentPage")) {
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Box(modifier = Modifier.fillMaxWidth().padding(horizontal = ShellPageMargin, vertical = 8.dp)) {
                ShellRoundButton(
                    iconRes = R.drawable.ic_action_close,
                    contentDescription = words.close,
                    onClick = onClose,
                    modifier = Modifier.align(Alignment.TopStart),
                    size = 46.dp,
                    testTag = "HermesAgentPageClose",
                )
                AgentPageIdentity(
                    agent = agent,
                    viewModel = viewModel,
                    working = working,
                    modifier = Modifier.align(Alignment.TopCenter),
                )
                ShellRoundButton(
                    iconRes = R.drawable.ic_agent_share,
                    contentDescription = words.share,
                    onClick = { shareAgent(context, agent, words.share) },
                    modifier = Modifier.align(Alignment.TopEnd),
                    size = 46.dp,
                    testTag = "HermesAgentPageShare",
                )
            }
            AgentPageBar(selected = tab, onSelect = onTabChange, modifier = Modifier.padding(horizontal = ShellPageMargin, vertical = 10.dp))
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                ShellTabContent(selectedIndex = tab.ordinal, modifier = Modifier.fillMaxSize()) { shownTab ->
                when (AgentPageTab.entries[shownTab]) {
                    AgentPageTab.Approvals -> AgentApprovalsTab()
                    AgentPageTab.Browser -> AgentBrowserTab(agent = agent, onTakeControl = onTakeBrowserControl)
                    AgentPageTab.Automations -> AgentAutomationsTab(agent = agent, onOpen = onOpenAutomation)
                    AgentPageTab.Setup -> AgentSetupTab(agent = agent, viewModel = viewModel, onOpenModels = onOpenModels)
                }
                }
            }
        }
    }
}

/** The picture with its pencil, the name and whether the agent is at work. A tap offers a new name or picture. */
@Composable
private fun AgentPageIdentity(
    agent: AgentProfile,
    viewModel: AgentsViewModel,
    working: Boolean,
    modifier: Modifier = Modifier,
) {
    val words = LocalAgentHubStrings.current
    val shell = LocalShellStrings.current
    val glass = LocalHermesGlassTokens.current
    var menuOpen by remember { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    var choosingAvatar by rememberSaveable { mutableStateOf(false) }
    var errorText by remember(agent.id) { mutableStateOf("") }
    fun saveAvatar(avatar: String) {
        viewModel.saveAvatar(agent, avatar)
            .onSuccess { errorText = "" }
            .onFailure { errorText = shell.agentSaveFailed }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            viewModel.importAvatar(agent.id, uri) { path -> if (path == null) errorText = shell.agentPhotoFailed else saveAvatar(path) }
        }
    }
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box {
            AnimatedAgentAvatar(
                agent = agent,
                presence = if (working) AgentPresence.Thinking else AgentPresence.Idle,
                size = 84.dp,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClickLabel = words.editName) { menuOpen = true }
                    .semantics { contentDescription = agent.name }
                    .testTag("HermesAgentPageAvatar"),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 2.dp, y = 2.dp)
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_ui_edit),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(14.dp),
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }, shape = RoundedCornerShape(18.dp)) {
                DropdownMenuItem(
                    text = { Text(words.editName) },
                    leadingIcon = { MenuIcon(R.drawable.ic_ui_edit) },
                    onClick = { menuOpen = false; renaming = true },
                    modifier = Modifier.testTag("HermesAgentEditName"),
                )
                DropdownMenuItem(
                    text = { Text(words.changeAvatar) },
                    leadingIcon = { MenuIcon(R.drawable.ic_action_image) },
                    onClick = { menuOpen = false; choosingAvatar = true },
                    modifier = Modifier.testTag("HermesAgentChangeAvatar"),
                )
            }
        }
        Text(
            text = agent.name,
            modifier = Modifier.padding(top = 10.dp).semantics { heading() },
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = errorText.ifBlank { if (working) words.working else words.online },
            style = MaterialTheme.typography.bodyMedium,
            color = if (errorText.isNotBlank()) MaterialTheme.colorScheme.error else glass.mutedText,
            textAlign = TextAlign.Center,
        )
    }
    if (renaming) {
        RenameAgentSheet(agent = agent, viewModel = viewModel, onDismiss = { renaming = false })
    }
    if (choosingAvatar) {
        AvatarPickerSheet(
            agent = agent,
            onChoose = ::saveAvatar,
            onPickPhoto = { picker.launch(arrayOf("image/*")) },
            onDismiss = { choosingAvatar = false },
        )
    }
}

@Composable
private fun MenuIcon(@DrawableRes iconRes: Int) {
    Icon(painterResource(iconRes), contentDescription = null, modifier = Modifier.size(20.dp))
}

@Composable
private fun RenameAgentSheet(agent: AgentProfile, viewModel: AgentsViewModel, onDismiss: () -> Unit) {
    val words = LocalAgentHubStrings.current
    val shell = LocalShellStrings.current
    var name by rememberSaveable(agent.id) { mutableStateOf(agent.name) }
    var failed by remember { mutableStateOf(false) }
    val free = name.isBlank() || viewModel.isNameAvailable(name, agent.id)
    ShellEntrySheet(title = words.editName, onDismiss = onDismiss, testTag = "HermesAgentRenameSheet", footer = {
        ShellMainButton(shell.save, Modifier.testTag("HermesAgentRenameSave"), enabled = name.isNotBlank() && free) {
            viewModel.rename(agent, name).onSuccess { onDismiss() }.onFailure { failed = true }
        }
    }) {
        ShellEntryArea {
            ShellEntryField(
                value = name,
                onValueChange = { name = it.take(AgentProfile.MAX_NAME_CHARS); failed = false },
                placeholder = shell.agentNameField,
                testTag = "HermesAgentRenameInput",
                primary = true,
                autoFocus = true,
            )
        }
        if (!free || failed) {
            Text(
                text = if (!free) shell.agentNameTaken else shell.agentSaveFailed,
                modifier = Modifier.padding(horizontal = 4.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

/** The page's bar: one icon per part, the open one on a lighter pill. Approvals carries a dot while one waits. */
@Composable
private fun AgentPageBar(selected: AgentPageTab, onSelect: (AgentPageTab) -> Unit, modifier: Modifier = Modifier) {
    val words = LocalAgentHubStrings.current
    val pending by ChangeApprovalCenter.pending.collectAsState()
    val pill = RoundedCornerShape(50)
    val onSurface = MaterialTheme.colorScheme.onSurface
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
            .clip(pill)
            .background(onSurface.copy(alpha = 0.08f))
            .padding(5.dp),
    ) {
        AgentPageTab.entries.forEach { tab ->
            val isSelected = tab == selected
            val fill by animateColorAsState(if (isSelected) onSurface.copy(alpha = 0.1f) else Color.Transparent, label = "agentTab")
            val title = tab.title(words)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(pill)
                    .background(fill)
                    .clickable(role = Role.Tab, onClickLabel = title) { onSelect(tab) }
                    .semantics { this.selected = isSelected; contentDescription = title }
                    .testTag("HermesAgentTab_${tab.name}"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(tab.iconRes), contentDescription = null, tint = onSurface, modifier = Modifier.size(24.dp))
                if (tab == AgentPageTab.Approvals && pending.isNotEmpty()) {
                    Box(
                        Modifier
                            .align(Alignment.Center)
                            .offset(x = 13.dp, y = (-11).dp)
                            .size(8.dp)
                            .background(MaterialTheme.colorScheme.error, CircleShape),
                    )
                }
            }
        }
    }
}

/** The name, role and description as text. The instructions stay private. */
private fun shareAgent(context: Context, agent: AgentProfile, title: String) {
    val text = listOf(agent.name, agent.title, agent.description).filter { it.isNotBlank() }.joinToString("\n")
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** The middle of a part that has nothing yet: what it is, and the state it is in. */
@Composable
internal fun AgentPageEmpty(title: String, note: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 32.dp).padding(bottom = ShellBottomClearance),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center)
        Text(note, style = MaterialTheme.typography.bodyLarge, color = LocalHermesGlassTokens.current.mutedText, textAlign = TextAlign.Center)
    }
}
