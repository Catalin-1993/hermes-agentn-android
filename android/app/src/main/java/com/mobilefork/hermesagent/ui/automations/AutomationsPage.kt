package com.mobilefork.hermesagent.ui.automations

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.automations.AutomationAssist
import com.mobilefork.hermesagent.automations.Automations
import com.mobilefork.hermesagent.automations.NodeKind
import com.mobilefork.hermesagent.automations.Routine
import com.mobilefork.hermesagent.automations.WorkflowRecord
import com.mobilefork.hermesagent.automations.importFlow
import com.mobilefork.hermesagent.automations.starterFlow
import com.mobilefork.hermesagent.data.AgentProfile
import com.mobilefork.hermesagent.data.AgentStore
import com.mobilefork.hermesagent.data.AppSettingsStore
import com.mobilefork.hermesagent.ui.chat.CHAT_COMPOSER_LOWER_BY
import com.mobilefork.hermesagent.ui.i18n.AutomationWords
import com.mobilefork.hermesagent.ui.i18n.LocalAutomationWords
import com.mobilefork.hermesagent.ui.shell.ShellBoxVeil
import com.mobilefork.hermesagent.ui.shell.ShellChoiceChip
import com.mobilefork.hermesagent.ui.shell.ShellFloatingBox
import com.mobilefork.hermesagent.ui.shell.ShellGroupCard
import com.mobilefork.hermesagent.ui.shell.ShellPageMargin
import com.mobilefork.hermesagent.ui.shell.ShellRowDivider
import com.mobilefork.hermesagent.ui.shell.ShellRowIcon
import com.mobilefork.hermesagent.ui.shell.ShellSearchField
import com.mobilefork.hermesagent.ui.shell.ShellSubpageHeader
import com.mobilefork.hermesagent.ui.shell.shellAboveBarAndKeyboardInsideSystemBars
import com.mobilefork.hermesagent.ui.shell.shellBoxClearance
import com.mobilefork.hermesagent.ui.theme.AlertDialog
import com.mobilefork.hermesagent.ui.theme.DropdownMenu
import com.mobilefork.hermesagent.ui.theme.HermesBackdrop
import com.mobilefork.hermesagent.ui.theme.IconButton
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.TextButton

/**
 * Where an Automations page stands: its list, one routine (a new one carries the agent it is for), or one workflow.
 * Kept as text so the shell can save it across a turn of the phone.
 */
object AutomationTarget {
    const val HOME = "home"
    fun routine(id: String) = "routine:$id"
    fun newRoutine(agentId: String = "") = "newroutine:$agentId"
    fun workflow(id: String) = "workflow:$id"
}

/** What the chat bar said and was told, while the page is open, so "make it 8 instead" follows what came before. */
internal class AssistMemory {
    val turns = mutableStateListOf<AutomationAssist.Turn>()
    var reply by mutableStateOf<Pair<String, Boolean>?>(null)
    var busy by mutableStateOf(false)
}

/**
 * Automations, as on the Mac: routines (one agent task on a schedule) and workflows (linked steps on a canvas),
 * their runs and versions, and a chat bar that makes or changes them from words.
 */
@Composable
fun AutomationsPage(
    target: String,
    onTarget: (String) -> Unit,
    onClose: () -> Unit,
    onOpenConversation: (String) -> Unit,
) {
    val context = LocalContext.current
    val language = remember { AppSettingsStore(context).load().languageTag }
    val words = remember(language) { AutomationWords(language) }
    val memory = remember { AssistMemory() }
    BackHandler { if (target == AutomationTarget.HOME) onClose() else onTarget(AutomationTarget.HOME) }
    CompositionLocalProvider(LocalAutomationWords provides words) {
        HermesBackdrop(modifier = Modifier.fillMaxSize().testTag("HermesAutomationsPage")) {
            Box(Modifier.fillMaxSize().statusBarsPadding()) {
                val kind = target.substringBefore(':')
                val id = target.substringAfter(':', "")
                when (kind) {
                    "routine", "newroutine" -> androidx.compose.runtime.key(target) {
                        RoutineScreen(
                            routineId = id.takeIf { kind == "routine" },
                            newAgentId = id.takeIf { kind == "newroutine" }.orEmpty(),
                            memory = memory,
                            onBack = { onTarget(AutomationTarget.HOME) },
                            onOpen = onTarget,
                            onOpenConversation = onOpenConversation,
                        )
                    }
                    "workflow" -> androidx.compose.runtime.key(id) {
                        WorkflowEditor(workflowId = id, memory = memory, onBack = { onTarget(AutomationTarget.HOME) }, onOpen = onTarget)
                    }
                    else -> AutomationsHome(memory = memory, onClose = onClose, onOpen = onTarget)
                }
            }
        }
    }
}

internal data class AutomationItem(
    val key: String,
    val name: String,
    val detail: String,
    val icon: ImageVector,
    val status: String,
    val recency: Long,
    val routine: Boolean,
    val agentIds: Set<String>,
)

/** Every routine and workflow, as one list: what the switcher on the Mac lists. */
@Composable
internal fun rememberAutomationItems(words: AutomationWords): List<AutomationItem> {
    val context = LocalContext.current
    val store = remember { Automations.store(context) }
    val revision by store.revision.collectAsState()
    return remember(revision, words) {
        val agents = AgentStore(context).list()
        fun idOfName(name: String) = if (name.isBlank()) AgentProfile.MAIN_ID else agents.firstOrNull { it.name.equals(name, true) }?.id ?: name
        val routines = store.routines().map { routine ->
            val state = routineState(routine)
            AutomationItem(
                key = AutomationTarget.routine(routine.id),
                name = routine.name.ifBlank { words.untitled },
                detail = words.routineSchedule(routine.schedule) + " · " + if (routine.paused) words.routineStatus("paused") else ago(routine.lastRunAt, words),
                icon = Icons.Outlined.Schedule,
                status = when (state) { "failed" -> "failed"; "running" -> "running"; else -> "" },
                recency = maxOf(routine.lastRunAt, routine.updatedAt), routine = true,
                agentIds = setOf(routine.agentId.ifBlank { AgentProfile.MAIN_ID }),
            )
        }
        val workflows = store.workflows().map { record: WorkflowRecord ->
            val last = store.lastRun(record.id)
            AutomationItem(
                key = AutomationTarget.workflow(record.id),
                name = record.doc.name.ifBlank { words.untitled },
                detail = words.steps(record.doc.steps.size) + " · " + ago(last?.createdAt ?: 0L, words),
                icon = kindIcon(NodeKind.Trigger, record.doc.trigger.text("type")),
                status = last?.status?.name.orEmpty(),
                recency = maxOf(record.updatedAt, last?.createdAt ?: 0L), routine = false,
                agentIds = record.doc.nodes.filter { it.kind == NodeKind.Agent }.map { idOfName(it.text("agent")) }.toSet(),
            )
        }
        routines + workflows
    }
}

@Composable
private fun AutomationsHome(memory: AssistMemory, onClose: () -> Unit, onOpen: (String) -> Unit) {
    val words = LocalAutomationWords.current
    val context = LocalContext.current
    val items = rememberAutomationItems(words)
    var query by rememberSaveable { mutableStateOf("") }
    var byName by rememberSaveable { mutableStateOf(false) }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = runCatching { context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } }.getOrNull()
        val doc = text?.let(::importFlow)
        if (doc == null) {
            Toast.makeText(context, words.importFailed, Toast.LENGTH_LONG).show()
        } else {
            val record = Automations.createWorkflow(context, doc)
            Toast.makeText(context, words.imported(doc.name), Toast.LENGTH_SHORT).show()
            onOpen(AutomationTarget.workflow(record.id))
        }
    }
    fun newWorkflow() {
        val record = Automations.createWorkflow(context, starterFlow(words.newWorkflow))
        onOpen(AutomationTarget.workflow(record.id))
    }
    Column(Modifier.fillMaxSize()) {
        ShellSubpageHeader(title = words.title, onBack = onClose) {
            IconButton(onClick = { importer.launch(arrayOf("application/json", "text/plain", "*/*")) }, modifier = Modifier.testTag("HermesAutomationsImport")) {
                Icon(Icons.Outlined.CloudUpload, contentDescription = words.import, tint = MaterialTheme.colorScheme.onSurface)
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = ShellPageMargin, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NewButton(words.newRoutine, Icons.Outlined.Schedule, "HermesAutomationsNewRoutine", Modifier.weight(1f)) { onOpen(AutomationTarget.newRoutine()) }
            NewButton(words.newWorkflow, Icons.Outlined.AccountTree, "HermesAutomationsNewWorkflow", Modifier.weight(1f), ::newWorkflow)
        }
        if (items.isEmpty()) {
            StartChoices(words, onRoutine = { onOpen(AutomationTarget.newRoutine()) }, onWorkflow = ::newWorkflow, modifier = Modifier.weight(1f))
        } else {
            val shown = items.filter { it.name.contains(query.trim(), ignoreCase = true) }
                .let { list -> if (byName) list.sortedBy { it.name.lowercase() } else list.sortedByDescending { it.recency } }
            Column(Modifier.padding(horizontal = ShellPageMargin, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ShellSearchField(query = query, onQuery = { query = it }, placeholder = words.search, testTag = "HermesAutomationsSearch")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ShellChoiceChip(words.sortRecent, !byName, { byName = false }, "HermesAutomationsSortRecent")
                    ShellChoiceChip(words.sortName, byName, { byName = true }, "HermesAutomationsSortName")
                }
            }
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth().testTag("HermesAutomationsList"),
                contentPadding = PaddingValues(start = ShellPageMargin, end = ShellPageMargin, bottom = assistClearance()),
            ) {
                if (shown.isEmpty()) item { Text(words.noMatch, style = MaterialTheme.typography.bodyMedium, color = LocalHermesGlassTokens.current.mutedText, modifier = Modifier.padding(16.dp)) }
                item {
                    if (shown.isNotEmpty()) ShellGroupCard {
                        shown.forEachIndexed { index, item ->
                            if (index > 0) ShellRowDivider(startInset = 64.dp)
                            AutomationRow(item, onOpen = { onOpen(item.key) })
                        }
                    }
                }
            }
        }
    }
    AssistBar(memory = memory, current = null, routine = null, onOpen = onOpen, modifier = Modifier.fillMaxSize())
}

@Composable
private fun NewButton(text: String, icon: ImageVector, tag: String, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
        modifier = modifier.testTag(tag),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp))
            Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The empty page: what the person can start from, a routine (recommended) or a full workflow. */
@Composable
private fun StartChoices(words: AutomationWords, onRoutine: () -> Unit, onWorkflow: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = ShellPageMargin).padding(top = 24.dp, bottom = assistClearance()).testTag("HermesAutomationsStart"),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(words.startTitle, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center)
        Text(words.startHint, style = MaterialTheme.typography.bodyMedium, color = LocalHermesGlassTokens.current.mutedText, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        StartCard(words.routine, words.routineHint, Icons.Outlined.Schedule, words.recommended, "HermesAutomationsStartRoutine", onRoutine)
        StartCard(words.fullWorkflow, words.fullWorkflowHint, Icons.Outlined.AccountTree, "", "HermesAutomationsStartWorkflow", onWorkflow)
    }
}

@Composable
private fun StartCard(title: String, hint: String, icon: ImageVector, badge: String, tag: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.75f),
        border = BorderStroke(1.dp, if (badge.isNotEmpty()) MaterialTheme.colorScheme.primary.copy(alpha = 0.4f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
        modifier = Modifier.fillMaxWidth().testTag(tag),
    ) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(24.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.onSurface)
                    if (badge.isNotEmpty()) Text(badge, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 1.dp))
                }
                Text(hint, style = MaterialTheme.typography.bodySmall, color = LocalHermesGlassTokens.current.mutedText)
            }
        }
    }
}

@Composable
internal fun AutomationRow(item: AutomationItem, onOpen: () -> Unit) {
    val words = LocalAutomationWords.current
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    val id = item.key.substringAfter(':')
    com.mobilefork.hermesagent.ui.shell.ShellListRow(
        title = item.name,
        subtitle = item.detail,
        onClick = onOpen,
        modifier = Modifier.testTag("HermesAutomationRow_${item.name}"),
        leading = { ShellRowIcon(rememberVectorPainter(item.icon)) },
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (item.status.isNotEmpty()) StatusMark(item.status, 16.dp)
                Box {
                    IconButton(onClick = { menu = true }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Outlined.MoreHoriz, contentDescription = words.more, tint = LocalHermesGlassTokens.current.mutedText)
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, shape = RoundedCornerShape(16.dp)) {
                        if (!item.routine) {
                            DropdownMenuItem(text = { Text(words.duplicateWorkflow) }, onClick = {
                                menu = false
                                Automations.duplicateWorkflow(context, id, "(2)")
                            })
                        }
                        DropdownMenuItem(text = { Text(words.delete, color = MaterialTheme.colorScheme.error) }, onClick = { menu = false; confirm = true })
                    }
                }
            }
        },
    )
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(if (item.routine) words.deleteRoutineConfirm else words.confirmDelete(item.name)) },
            text = { Text(if (item.routine) words.deleteRoutineHint else words.confirmDeleteHint) },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    if (item.routine) Automations.deleteRoutine(context, id) else Automations.deleteWorkflow(context, id)
                }, modifier = Modifier.testTag("HermesAutomationDeleteConfirm")) { Text(words.delete, color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(words.cancel) } },
        )
    }
}

/** The bottom space these pages leave: they draw to the screen's edge, under the message box and the tab bar. */
@Composable
internal fun assistClearance(): Dp = shellBoxClearance() + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

/** The page's message box, where the chat has its own: it makes a routine or a workflow, or changes the open one. */
@Composable
internal fun AssistBar(
    memory: AssistMemory,
    current: com.mobilefork.hermesagent.automations.FlowDoc?,
    routine: Routine?,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
    onUpdatedWorkflow: (com.mobilefork.hermesagent.automations.FlowDoc) -> Unit = {},
    onUpdatedRoutine: (Routine) -> Unit = {},
) {
    ShellFloatingBox()
    Box(modifier, contentAlignment = Alignment.BottomCenter) {
        // What is under it dissolves behind the box, and is gone before the tab bar.
        ShellBoxVeil(system = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding())
        Column(
            Modifier.fillMaxWidth().shellAboveBarAndKeyboardInsideSystemBars(lowerBy = CHAT_COMPOSER_LOWER_BY).padding(horizontal = ShellPageMargin).padding(bottom = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AssistReply(memory)
            AssistInput(memory, current, routine, onOpen, onUpdatedWorkflow, onUpdatedRoutine)
        }
    }
}
